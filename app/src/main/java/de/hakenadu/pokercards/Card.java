package de.hakenadu.pokercards;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A single playing card. Jokers have rank {@link #JOKER}. */
public final class Card {

    public static final int JOKER = 0;

    public static final String[] SUITS = {"♠", "♥", "♦", "♣"}; // ♠ ♥ ♦ ♣
    private static final String[] RANKS =
            {"", "A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K"};

    /** 0..3 for normal cards; for jokers 0 = black joker, 1 = red joker. */
    public final int suit;
    /** 1 (ace) .. 13 (king), or {@link #JOKER}. */
    public final int rank;

    public Card(int suit, int rank) {
        this.suit = suit;
        this.rank = rank;
    }

    public boolean isJoker() {
        return rank == JOKER;
    }

    public boolean isRed() {
        return isJoker() ? suit == 1 : (suit == 1 || suit == 2);
    }

    public String rankLabel() {
        return RANKS[rank];
    }

    /** File name stem for optional artwork in assets/cards/, e.g. "H12" or "JR". */
    public String id() {
        if (isJoker()) {
            return suit == 1 ? "JR" : "JB";
        }
        return "SHDC".charAt(suit) + String.valueOf(rank);
    }

    public String suitSymbol() {
        return SUITS[suit];
    }

    /** 52 standard cards plus two jokers, freshly shuffled. */
    public static List<Card> newShuffledDeck() {
        List<Card> deck = new ArrayList<>(54);
        for (int s = 0; s < 4; s++) {
            for (int r = 1; r <= 13; r++) {
                deck.add(new Card(s, r));
            }
        }
        deck.add(new Card(0, JOKER));
        deck.add(new Card(1, JOKER));
        Collections.shuffle(deck, new SecureRandom());
        return deck;
    }
}
