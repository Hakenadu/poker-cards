package de.hakenadu.pokercards;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import java.io.IOException;
import java.io.InputStream;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shows the shuffled deck as a face-down stack. Drag (or tap) the top card to draw it:
 * it flies to the discard pile below and is revealed with a flip.
 */
public class DeckView extends View {

    private static final int RED = Color.rgb(0xC6, 0x28, 0x28);
    private static final int BLACK = Color.rgb(0x21, 0x21, 0x21);

    private final List<Card> stack = new ArrayList<>();
    private final List<Card> drawn = new ArrayList<>();
    private final SecureRandom random = new SecureRandom();

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final float dp;

    private float cardW, cardH, radius;
    private float stackX, stackY, pileX, pileY;

    // Dragging state
    private boolean dragging;
    private float downX, downY, dragDx, dragDy;
    private VelocityTracker velocity;

    // Flying card state (card currently animating from the stack to the pile)
    private Card flyCard;
    private float flyX, flyY, flyRot, flyScaleX = 1f;
    private boolean flyFaceUp;
    private ValueAnimator anim;

    // Optional artwork from assets/cards/<id>.jpg (null value = no artwork for that card)
    private final Map<String, Bitmap> art = new HashMap<>();
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF artRect = new RectF();
    private final android.graphics.Rect srcRect = new android.graphics.Rect();

    // Small shake offset used by the shuffle animation
    private float shake;

    public DeckView(Context context) {
        super(context);
        dp = context.getResources().getDisplayMetrics().density;
        stroke.setStyle(Paint.Style.STROKE);
        text.setTextAlign(Paint.Align.CENTER);
        reset();
    }

    // ---------------------------------------------------------------- public actions

    /** Puts all 54 cards back and shuffles them. */
    public void reset() {
        cancelAnimation();
        stack.clear();
        drawn.clear();
        stack.addAll(Card.newShuffledDeck());
        shakeAnimation();
    }

    /** Shuffles the cards that are still on the stack. */
    public void shuffleRemaining() {
        cancelAnimation();
        Collections.shuffle(stack, random);
        shakeAnimation();
    }

    // ---------------------------------------------------------------- layout

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        cardW = Math.min(w * 0.46f, (h * 0.40f) / 1.4f);
        cardH = cardW * 1.4f;
        radius = cardW * 0.07f;
        stackX = w / 2f;
        stackY = h * 0.26f;
        pileX = w / 2f;
        pileY = h * 0.72f;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        fill.setShader(new RadialGradient(w / 2f, h * 0.45f, Math.max(w, h) * 0.8f,
                Color.rgb(0x2E, 0x8B, 0x57), Color.rgb(0x0B, 0x3D, 0x22), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, fill);
        fill.setShader(null);

        // Counter
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setColor(Color.argb(200, 255, 255, 255));
        text.setTextSize(15 * dp);
        c.drawText("Stapel: " + stack.size() + "   ·   Gezogen: " + drawn.size(),
                w / 2f, 28 * dp, text);

        // Stack
        if (stack.isEmpty()) {
            drawPlaceholder(c, stackX, stackY, "Leer – Reset");
        } else {
            int n = stack.size();
            boolean topLifted = dragging;
            int visible = topLifted ? n - 1 : n;
            int layers = Math.min(visible, 1 + visible / 4);
            for (int i = 0; i < layers; i++) {
                float off = (layers - 1 - i) * 1.6f * dp;
                float sx = (i % 2 == 0 ? shake : -shake) * (i + 1) / layers;
                drawCard(c, null, stackX - off * 0.4f + sx, stackY + off, 0, 1f, false, i == 0);
            }
        }

        // Drawn pile (show the last few, most recent on top)
        if (drawn.isEmpty() && flyCard == null) {
            drawPlaceholder(c, pileX, pileY, "Karte ziehen");
        }
        int start = Math.max(0, drawn.size() - 6);
        for (int i = start; i < drawn.size(); i++) {
            Card card = drawn.get(i);
            drawCard(c, card, pileX, pileY, pileAngle(card), 1f, true, i == start);
        }

        // Flying card
        if (flyCard != null) {
            drawCard(c, flyCard, flyX, flyY, flyRot, flyScaleX, flyFaceUp, true);
        }

        // Dragged card
        if (dragging && !stack.isEmpty()) {
            float rot = dragDx / cardW * 18f;
            drawCard(c, null, stackX + dragDx, stackY + dragDy, rot, 1f, false, true);
        }
    }

    private float pileAngle(Card card) {
        // Stable pseudo-random tilt per card so the pile looks natural.
        int seed = card.suit * 31 + card.rank * 7 + 3;
        return ((seed * 37) % 13 - 6) * 1.2f;
    }

    private void drawPlaceholder(Canvas c, float cx, float cy, String label) {
        rect.set(cx - cardW / 2, cy - cardH / 2, cx + cardW / 2, cy + cardH / 2);
        stroke.setColor(Color.argb(110, 255, 255, 255));
        stroke.setStrokeWidth(2 * dp);
        stroke.setPathEffect(new android.graphics.DashPathEffect(new float[]{8 * dp, 6 * dp}, 0));
        c.drawRoundRect(rect, radius, radius, stroke);
        stroke.setPathEffect(null);
        text.setTypeface(Typeface.DEFAULT);
        text.setColor(Color.argb(150, 255, 255, 255));
        text.setTextSize(cardW * 0.1f);
        c.drawText(label, cx, cy + text.getTextSize() / 3, text);
    }

    private void drawCard(Canvas c, Card card, float cx, float cy, float rot, float scaleX,
                          boolean faceUp, boolean shadow) {
        c.save();
        c.translate(cx, cy);
        c.rotate(rot);
        c.scale(Math.max(scaleX, 0.001f), 1f);
        rect.set(-cardW / 2, -cardH / 2, cardW / 2, cardH / 2);

        if (shadow) {
            fill.setColor(Color.argb(70, 0, 0, 0));
            rect.offset(2 * dp, 4 * dp);
            c.drawRoundRect(rect, radius, radius, fill);
            rect.offset(-2 * dp, -4 * dp);
        }

        fill.setColor(Color.WHITE);
        c.drawRoundRect(rect, radius, radius, fill);
        stroke.setColor(Color.rgb(0xBB, 0xBB, 0xBB));
        stroke.setStrokeWidth(1 * dp);
        c.drawRoundRect(rect, radius, radius, stroke);

        if (faceUp && card != null) {
            drawFace(c, card);
        } else {
            drawBack(c);
        }
        c.restore();
    }

    private Bitmap artFor(String id) {
        if (art.containsKey(id)) {
            return art.get(id);
        }
        Bitmap bmp = null;
        InputStream in = null;
        try {
            in = getContext().getAssets().open("cards/" + id + ".jpg");
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.RGB_565; // 54 images must fit in memory
            bmp = BitmapFactory.decodeStream(in, null, opts);
        } catch (IOException ignored) {
            // no artwork for this card -> classic look
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
        }
        art.put(id, bmp);
        return bmp;
    }

    /** Draws bmp center-cropped into dst, clipped to rounded corners. */
    private void drawArt(Canvas c, Bitmap bmp, RectF dst, float r) {
        float dstRatio = dst.width() / dst.height();
        int bw = bmp.getWidth(), bh = bmp.getHeight();
        if ((float) bw / bh > dstRatio) {
            int w = (int) (bh * dstRatio);
            srcRect.set((bw - w) / 2, 0, (bw + w) / 2, bh);
        } else {
            int h = (int) (bw / dstRatio);
            srcRect.set(0, (bh - h) / 2, bw, (bh + h) / 2);
        }
        c.save();
        path.reset();
        path.addRoundRect(dst, r, r, Path.Direction.CW);
        c.clipPath(path);
        c.drawBitmap(bmp, srcRect, dst, bitmapPaint);
        c.restore();
    }

    private void drawBack(Canvas c) {
        float inset = cardW * 0.06f;
        Bitmap backArt = artFor("back");
        if (backArt != null) {
            RectF inner = new RectF(rect.left + inset, rect.top + inset,
                    rect.right - inset, rect.bottom - inset);
            drawArt(c, backArt, inner, radius * 0.6f);
            return;
        }
        RectF inner = new RectF(rect.left + inset, rect.top + inset,
                rect.right - inset, rect.bottom - inset);
        fill.setShader(new LinearGradient(inner.left, inner.top, inner.right, inner.bottom,
                Color.rgb(0x1E, 0x4D, 0x9B), Color.rgb(0x0D, 0x24, 0x52), Shader.TileMode.CLAMP));
        c.drawRoundRect(inner, radius * 0.6f, radius * 0.6f, fill);
        fill.setShader(null);

        // Diamond lattice
        c.save();
        path.reset();
        path.addRoundRect(inner, radius * 0.6f, radius * 0.6f, Path.Direction.CW);
        c.clipPath(path);
        stroke.setColor(Color.argb(70, 255, 255, 255));
        stroke.setStrokeWidth(1.2f * dp);
        float step = cardW * 0.11f;
        float span = cardW + cardH;
        for (float d = -span; d < span; d += step) {
            c.drawLine(inner.left + d, inner.top, inner.left + d + cardH, inner.bottom, stroke);
            c.drawLine(inner.left + d, inner.bottom, inner.left + d + cardH, inner.top, stroke);
        }
        c.restore();

        stroke.setColor(Color.argb(200, 255, 255, 255));
        stroke.setStrokeWidth(1.5f * dp);
        RectF frame = new RectF(inner.left + inset * 0.6f, inner.top + inset * 0.6f,
                inner.right - inset * 0.6f, inner.bottom - inset * 0.6f);
        c.drawRoundRect(frame, radius * 0.4f, radius * 0.4f, stroke);

        // Center emblem
        fill.setColor(Color.rgb(0x0D, 0x24, 0x52));
        c.drawCircle(0, 0, cardW * 0.17f, fill);
        stroke.setColor(Color.rgb(0xE8, 0xC5, 0x47));
        stroke.setStrokeWidth(2 * dp);
        c.drawCircle(0, 0, cardW * 0.17f, stroke);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setColor(Color.rgb(0xE8, 0xC5, 0x47));
        text.setTextSize(cardW * 0.2f);
        c.drawText("♠", 0, text.getTextSize() * 0.35f, text);
    }

    private void drawFace(Canvas c, Card card) {
        int color = card.isRed() ? RED : BLACK;
        text.setColor(color);
        float left = rect.left, top = rect.top;

        Bitmap cardArt = artFor(card.id());
        if (cardArt != null) {
            String rank = card.isJoker() ? "J\nO\nK\nE\nR" : card.rankLabel();
            String suit = card.isJoker() ? "\u2605" : card.suitSymbol();
            drawCorner(c, rank, suit, color, left, top, card.isJoker());
            c.save();
            c.rotate(180);
            drawCorner(c, rank, suit, color, left, top, card.isJoker());
            c.restore();
            artRect.set(-cardW * 0.31f, -cardH * 0.39f, cardW * 0.31f, cardH * 0.39f);
            drawArt(c, cardArt, artRect, radius * 0.5f);
            stroke.setColor(color);
            stroke.setStrokeWidth(1.5f * dp);
            c.drawRoundRect(artRect, radius * 0.5f, radius * 0.5f, stroke);
            return;
        }

        if (card.isJoker()) {
            drawCorner(c, "J\nO\nK\nE\nR", "★", color, left, top, true);
            c.save();
            c.rotate(180);
            drawCorner(c, "J\nO\nK\nE\nR", "★", color, left, top, true);
            c.restore();
            text.setTypeface(Typeface.DEFAULT_BOLD);
            text.setTextSize(cardW * 0.5f);
            c.drawText("★", 0, cardH * 0.03f, text);
            text.setTextSize(cardW * 0.15f);
            c.drawText("JOKER", 0, cardH * 0.25f, text);
            return;
        }

        drawCorner(c, card.rankLabel(), card.suitSymbol(), color, left, top, false);
        c.save();
        c.rotate(180);
        drawCorner(c, card.rankLabel(), card.suitSymbol(), color, left, top, false);
        c.restore();

        text.setTypeface(Typeface.DEFAULT_BOLD);
        if (card.rank >= 11) {
            // Face cards: framed big letter with suit
            stroke.setColor(color);
            stroke.setStrokeWidth(1.5f * dp);
            RectF frame = new RectF(-cardW * 0.28f, -cardH * 0.3f, cardW * 0.28f, cardH * 0.3f);
            c.drawRoundRect(frame, radius * 0.5f, radius * 0.5f, stroke);
            text.setTextSize(cardW * 0.42f);
            c.drawText(card.rankLabel(), 0, -cardH * 0.01f, text);
            text.setTextSize(cardW * 0.3f);
            c.drawText(card.suitSymbol(), 0, cardH * 0.22f, text);
        } else {
            text.setTextSize(card.rank == 1 ? cardW * 0.6f : cardW * 0.45f);
            c.drawText(card.suitSymbol(), 0, text.getTextSize() * 0.33f, text);
        }
    }

    private void drawCorner(Canvas c, String rank, String suit, int color,
                            float left, float top, boolean joker) {
        text.setColor(color);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        float x = left + cardW * 0.11f;
        float y = top + cardW * 0.17f;
        if (joker) {
            text.setTextSize(cardW * 0.09f);
            for (String ch : rank.split("\n")) {
                c.drawText(ch, x, y, text);
                y += text.getTextSize() * 1.05f;
            }
            return;
        }
        text.setTextSize(cardW * (rank.length() > 1 ? 0.14f : 0.16f));
        c.drawText(rank, x, y, text);
        text.setTextSize(cardW * 0.14f);
        c.drawText(suit, x, y + cardW * 0.15f, text);
    }

    // ---------------------------------------------------------------- touch

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (stack.isEmpty() || !hitsStack(e.getX(), e.getY())) {
                    return false;
                }
                finishFlyImmediately();
                dragging = true;
                downX = e.getX();
                downY = e.getY();
                dragDx = dragDy = 0;
                velocity = VelocityTracker.obtain();
                velocity.addMovement(e);
                getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging) return false;
                velocity.addMovement(e);
                dragDx = e.getX() - downX;
                dragDy = e.getY() - downY;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!dragging) return false;
                velocity.addMovement(e);
                velocity.computeCurrentVelocity(1000);
                float v = (float) Math.hypot(velocity.getXVelocity(), velocity.getYVelocity());
                velocity.recycle();
                velocity = null;
                float dist = (float) Math.hypot(dragDx, dragDy);
                boolean tap = dist < 8 * dp;
                boolean cancel = e.getActionMasked() == MotionEvent.ACTION_CANCEL;
                if (!cancel && (tap || dist > cardH * 0.3f || v > 1200 * dp)) {
                    drawTopCard();
                } else {
                    snapBack();
                }
                return true;
            default:
                return dragging;
        }
    }

    private boolean hitsStack(float x, float y) {
        float slop = 12 * dp;
        return x > stackX - cardW / 2 - slop && x < stackX + cardW / 2 + slop
                && y > stackY - cardH / 2 - slop && y < stackY + cardH / 2 + slop;
    }

    private void drawTopCard() {
        final Card card = stack.remove(stack.size() - 1);
        final float startX = stackX + dragDx;
        final float startY = stackY + dragDy;
        final float startRot = dragDx / cardW * 18f;
        final float endRot = pileAngle(card);
        dragging = false;
        flyCard = card;
        flyFaceUp = false;
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);

        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(420);
        anim.setInterpolator(new DecelerateInterpolator(1.6f));
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                float t = (float) a.getAnimatedValue();
                flyX = startX + (pileX - startX) * t;
                flyY = startY + (pileY - startY) * t;
                flyRot = startRot + (endRot - startRot) * t;
                flyScaleX = Math.abs((float) Math.cos(Math.PI * t));
                flyFaceUp = t >= 0.5f;
                invalidate();
            }
        });
        anim.addListener(new AnimatorListenerAdapter() {
            private boolean done;

            @Override
            public void onAnimationEnd(Animator a) {
                if (done) return;
                done = true;
                drawn.add(card);
                flyCard = null;
                anim = null;
                invalidate();
            }
        });
        anim.start();
    }

    private void snapBack() {
        final float sx = dragDx, sy = dragDy;
        anim = ValueAnimator.ofFloat(1f, 0f);
        anim.setDuration(260);
        anim.setInterpolator(new OvershootInterpolator(1.5f));
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                float t = (float) a.getAnimatedValue();
                dragDx = sx * t;
                dragDy = sy * t;
                invalidate();
            }
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator a) {
                dragging = false;
                dragDx = dragDy = 0;
                anim = null;
                invalidate();
            }
        });
        anim.start();
    }

    private void shakeAnimation() {
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(450);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator va) {
                float t = (float) va.getAnimatedValue();
                shake = (float) Math.sin(t * Math.PI * 6) * (1 - t) * 10 * dp;
                invalidate();
            }
        });
        a.start();
    }

    private void finishFlyImmediately() {
        if (anim != null) {
            anim.end();
        }
    }

    private void cancelAnimation() {
        finishFlyImmediately();
        dragging = false;
        dragDx = dragDy = 0;
        flyCard = null;
        invalidate();
    }
}
