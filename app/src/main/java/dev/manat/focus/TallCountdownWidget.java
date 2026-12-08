package dev.manat.focus;

/** Separate launcher entry for the one-column countdown. */
public class TallCountdownWidget extends CountdownWidget {
    @Override protected int layout() { return R.layout.countdown_tall; }
}
