package com.jrpetty.mcassistant.client;

/**
 * [battle] Where the war HUD's parts go on a screen of a given size (in GUI pixels), full or slim: plain numbers, so the
 * unit tests can check it fits at every GUI size (ScreenFitTest) without a game.
 *
 * <p>Full: a panel at the top centre, as wide as the screen allows up to {@link #MOST} (never under {@link #LEAST}), its
 * header row (the objective, the time, the food), the two sides' columns (crest and name; the commander's face and name;
 * the troops bar; killed, wounded, taken; morale and worth), and the ticker row at its foot. Slim: one bar
 * {@link #SLIM_H} high, each side's colour, standing and morale at its ends and the objective between.
 */
public final class WarHudLayout {

    private WarHudLayout() {}

    public static final int MOST = 460, LEAST = 300, TOP = 2;
    public static final int HEADER = 12, ROW = 11, ROWS = 6, TICKER = 11, PAD = 4, SLIM_H = 14, FACE = 20;

    /** The panel: {x, y, w, h}. */
    public static int[] panel(int screenW, int screenH, boolean slim) {
        int w = Math.max(Math.min(LEAST, screenW - 8), Math.min(MOST, screenW - 8));
        int h = slim ? SLIM_H : height();
        return new int[]{ (screenW - w) / 2, TOP, w, h };
    }

    /** The full panel's height. */
    public static int height() {
        return PAD + HEADER + ROWS * ROW + TICKER + PAD;
    }

    /** A side's column inside the panel: {x, y, w, h}; side 0 the left. */
    public static int[] column(int[] panel, int side) {
        int half = (panel[2] - 3 * PAD) / 2;
        int x = side == 0 ? panel[0] + PAD : panel[0] + 2 * PAD + half;
        return new int[]{ x, panel[1] + PAD + HEADER, half, ROWS * ROW };
    }

    /** The ticker row: {x, y, w, h}. */
    public static int[] ticker(int[] panel) {
        return new int[]{ panel[0] + PAD, panel[1] + PAD + HEADER + ROWS * ROW, panel[2] - 2 * PAD, TICKER };
    }

    /** How many characters of the game's font (six pixels at most) fit in this many pixels. */
    public static int chars(int px) {
        return Math.max(0, px / 6);
    }
}
