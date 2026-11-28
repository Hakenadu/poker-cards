package de.hakenadu.pokercards;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;

public class MainActivity extends Activity {

    private DeckView deck;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(0x0B, 0x3D, 0x22));
        getWindow().setNavigationBarColor(Color.rgb(0x0B, 0x3D, 0x22));

        float dp = getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(0x0B, 0x3D, 0x22));

        deck = new DeckView(this);
        root.addView(deck, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER);
        int pad = (int) (16 * dp);
        buttons.setPadding(pad, pad / 2, pad, pad);

        Button shuffle = makeButton(getString(R.string.shuffle), Color.rgb(0x1E, 0x4D, 0x9B), dp);
        shuffle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                deck.shuffleRemaining();
            }
        });
        Button reset = makeButton(getString(R.string.reset), Color.rgb(0xC6, 0x28, 0x28), dp);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                deck.reset();
            }
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (52 * dp), 1f);
        lp.setMargins(pad / 2, 0, pad / 2, 0);
        buttons.addView(shuffle, lp);
        buttons.addView(reset, new LinearLayout.LayoutParams(lp));

        root.addView(buttons, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        setContentView(root);
    }

    private Button makeButton(String label, int color, float dp) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(17);
        b.setAllCaps(false);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(26 * dp);
        b.setBackground(bg);
        b.setStateListAnimator(null);
        return b;
    }
}
