package com.aleks.ancientsmod.client.hud;

/**
 * Where a widget goes on this screen, as plain numbers (GUI pixels) so it can be tested.
 *
 * <p>Owner 2026-12-21: moving the game from a 1440p to a 1080p monitor pushed the minimap off the
 * right edge, and at 1440p it covered the top of the scoreboard.
 */
public final class HudPlacement {

    /** The client draws at most 15 sidebar lines, 9 px each. */
    static final int MAX_ROWS = 15, ROW_H = 9;
    /** Room for the widest everyday board, so taking out a pickaxe does not move the map. */
    static final int BOARD_MIN_W = 148;
    /** The drawn board's wordmark stands this far above the title line, its address plate below the last row. */
    static final int ART_ABOVE = 24, ART_BELOW = 12;
    static final int GAP = 3;
    /** Half a boss bar plus a gap: beside the board, the map stays right of it. */
    static final int BOSS_BAR_HALF = 94;

    private HudPlacement() {}

    public record Box(int left, int top, int right, int bottom) {
        boolean hits(Box o) { return left < o.right && o.left < right && top < o.bottom && o.top < bottom; }
    }

    /** The widget's corner and its map size, before its scale. */
    public record Spot(int x, int y, int size) {}

    /**
     * A stored x on a screen of another width. A widget that sat in the right third keeps its
     * distance to the right edge. {@code storedOn} is 0 when the width it was stored on is unknown.
     */
    public static int x(int stored, int storedOn, int screenW, int scaledW) {
        int x = stored;
        if (storedOn > 0 && storedOn != screenW && stored + scaledW / 2 > storedOn * 2 / 3) x += screenW - storedOn;
        return fit(x, screenW, scaledW);
    }

    /** All of it on the screen; a widget bigger than the screen starts at the edge. */
    public static int fit(int at, int screen, int scaled) {
        return Math.max(0, Math.min(screen - scaled, at));
    }

    /** The space the tallest board can take on this screen, whatever it shows right now. */
    public static Box board(int screenW, int screenH, int textW, boolean drawn) {
        int bottom = screenH / 2 + MAX_ROWS * ROW_H / 3;
        int top = bottom - MAX_ROWS * ROW_H - ROW_H;
        return new Box(screenW - 3 - Math.max(BOARD_MIN_W, textW) - 3, top - (drawn ? ART_ABOVE : 1),
                screenW, bottom + (drawn ? ART_BELOW : 1));
    }

    /**
     * The map clear of the board: where it was put when that is free, else above the board (a
     * little smaller if needed), else beside it, else below it. {@code foot} is the line under the map.
     */
    public static Spot map(int x, int y, int size, int foot, float scale, int screenW, int screenH, Box board) {
        Spot as = new Spot(x, y, size);
        if (board == null || !box(as, foot, scale).hits(board)) return as;
        int right = x + Math.round(size * scale);

        int topY = Math.min(y, 5);
        int above = Math.min(size, (int) ((board.top - GAP - topY) / scale) - foot);
        if (above >= size * 0.7f) return new Spot(right - Math.round(above * scale), topY, above);

        int edge = board.left - GAP;
        int beside = Math.min(size, (int) ((edge - screenW / 2 - BOSS_BAR_HALF) / scale));
        int below = Math.min(size, (int) ((screenH - GAP - board.bottom - GAP) / scale) - foot);
        if (beside * scale >= 56 || beside >= below) {
            beside = Math.max(beside, Math.min(size, (int) Math.ceil(40 / scale)));
            int w = Math.round(beside * scale);
            return new Spot(Math.max(0, edge - w), fit(Math.min(y, board.top), screenH, Math.round((beside + foot) * scale)), beside);
        }
        return new Spot(right - Math.round(below * scale), board.bottom + GAP, below);
    }

    static Box box(Spot s, int foot, float scale) {
        return new Box(s.x, s.y, s.x + Math.round(s.size * scale), s.y + Math.round((s.size + foot) * scale));
    }
}
