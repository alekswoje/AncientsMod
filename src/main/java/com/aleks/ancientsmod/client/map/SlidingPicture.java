package com.aleks.ancientsmod.client.map;

/**
 * A square picture of the world that wraps around like a torus. World pixel (gx, gz), which covers the
 * blocks from {@code gx * zoom} to {@code (gx + 1) * zoom}, always lives at texel (gx mod n, gz mod n),
 * so moving never shifts what is already painted: only the strip that came into view is painted and
 * sent to the graphics card. The minimap slides over it with texture coordinates.
 *
 * <p>No Minecraft classes in here, so a test can check it.
 */
final class SlidingPicture {
    interface Source { int at(double wx, double wz); }

    interface Target {
        void set(int x, int y, int argb);
        /** The rectangle changed and has to reach the texture. */
        void dirty(int x, int y, int w, int h);
    }

    /** Pixels kept painted past what is needed, so a strip is painted every few pixels of travel. */
    static final int SLACK = 16;
    /** Rows repainted per frame when the map data changed: spread out, so it is never one long frame. */
    static final int SWEEP_ROWS = 48;

    /** Texture side. */
    final int n;
    private final int reach;
    private double zoom;
    private int x0, z0;
    private boolean painted;
    private int sweepRow, sweepLeft;

    /** @param radius pixels that must be there on every side of the centre */
    SlidingPicture(int radius) {
        reach = radius + 2;
        n = reach * 2 + SLACK;
    }

    /** Forget everything: the next update paints the whole picture. */
    void invalidate() { painted = false; }

    /** The data behind the picture changed: repaint it a band per frame. */
    void refresh() { sweepLeft = n; }

    boolean sweeping() { return sweepLeft > 0; }

    /** Paints what is missing around (px, pz). {@code zoom} is in blocks per pixel. */
    void update(double px, double pz, double zoom, Source src, Target out) {
        int cx = (int) Math.floor(px / zoom), cz = (int) Math.floor(pz / zoom);
        boolean full = !painted || zoom != this.zoom;
        this.zoom = zoom;
        if (!full && inside(cx, x0) && inside(cz, z0)) {
            sweep(src, out);
            return;
        }
        int nx = cx - n / 2, nz = cz - n / 2;
        long dx = (long) nx - x0, dz = (long) nz - z0;
        full |= Math.abs(dx) >= n || Math.abs(dz) >= n;
        x0 = nx;
        z0 = nz;
        if (full) {
            painted = true;
            sweepLeft = 0;
            paint(nx, nz, n, n, src, out);
            return;
        }
        if (dx > 0) paint((int) (nx + n - dx), nz, (int) dx, n, src, out);
        else if (dx < 0) paint(nx, nz, (int) -dx, n, src, out);
        if (dz > 0) paint(nx, (int) (nz + n - dz), n, (int) dz, src, out);
        else if (dz < 0) paint(nx, nz, n, (int) -dz, src, out);
        sweep(src, out);
    }

    private boolean inside(int c, int origin) {
        return c - reach >= origin && c + reach < origin + n;
    }

    private void sweep(Source src, Target out) {
        if (sweepLeft <= 0) return;
        int rows = Math.min(SWEEP_ROWS, Math.min(sweepLeft, n - sweepRow));
        // texture row -> the world row that lives there
        paint(x0, z0 + Math.floorMod(sweepRow - z0, n), n, rows, src, out);
        sweepRow = (sweepRow + rows) % n;
        sweepLeft -= rows;
    }

    /** Paints w x h world pixels from (gx, gz); each lands inside the window, wherever it wraps to. */
    private void paint(int gx, int gz, int w, int h, Source src, Target out) {
        for (int j = 0; j < h; j++) {
            // a sweep band can run past the window's far edge: that texture row holds the near edge
            int z = z0 + Math.floorMod(gz + j - z0, n), ty = Math.floorMod(z, n);
            double wz = (z + 0.5) * zoom;
            for (int i = 0; i < w; i++) {
                int x = gx + i;
                out.set(Math.floorMod(x, n), ty, src.at((x + 0.5) * zoom, wz));
            }
        }
        int tx = Math.floorMod(gx, n), ty = Math.floorMod(gz, n);
        int w1 = Math.min(w, n - tx), h1 = Math.min(h, n - ty);
        out.dirty(tx, ty, w1, h1);
        if (w1 < w) out.dirty(0, ty, w - w1, h1);
        if (h1 < h) out.dirty(tx, 0, w1, h - h1);
        if (w1 < w && h1 < h) out.dirty(0, 0, w - w1, h - h1);
    }

    /** Texture coordinate (0 to 1) of a world position along one axis. */
    float coord(double world) {
        double g = world / zoom / n;
        return (float) (g - Math.floor(g));
    }

    /** {@link #coord} of the centre, moved so a {@code res} px wide view of it lands on whole texels. */
    float snappedCoord(double world, int res) {
        double half = res / 2.0;
        double g = (Math.round(world / zoom - half) + half) / n;
        return (float) (g - Math.floor(g));
    }
}
