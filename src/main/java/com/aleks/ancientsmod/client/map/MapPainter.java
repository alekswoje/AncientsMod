package com.aleks.ancientsmod.client.map;

/**
 * The map's look: the blocks' own colours, kept clear and saturated, with every step in the ground
 * shaded as if lit from the north-west, and flat blue water that darkens with depth. Nothing is drawn
 * over the terrain. Used for the server's regions and for the live slice drawn underground, so both
 * read as one map.
 */
public final class MapPainter {
    /** Vanilla {@code MapColor.WATER}. */
    public static final int WATER = 0x4040FF;
    private static final int WATER_SHALLOW = 0x4F8FD9;
    private static final int WATER_DEEP = 0x1E3F78;

    private MapPainter() {}

    static void paintRegion(MapRegion r) {
        int side = MapRegion.SIDE;
        int[] tones = new int[r.palette.length];
        for (int i = 0; i < tones.length; i++) tones[i] = tone(r.palette[i]);
        for (int z = 0; z < side; z++) {
            for (int x = 0; x < side; x++) {
                int i = z * side + x;
                int idx = r.index[i] & 0xFFFF;
                if (idx == 0) { r.painted[i] = 0; r.flat[i] = 0; continue; }
                int depth = r.water[i] & 0xFF;
                if (depth > 0 || r.palette[idx] == WATER) {
                    r.painted[i] = r.flat[i] = 0xFF000000 | water(depth);
                    continue;
                }
                int h = r.height[i] & 0xFFFF;
                int hw = x > 0 && r.index[i - 1] != 0 ? r.height[i - 1] & 0xFFFF : h;
                int hn = z > 0 && r.index[i - side] != 0 ? r.height[i - side] & 0xFFFF : h;
                r.flat[i] = 0xFF000000 | tones[idx];
                r.painted[i] = 0xFF000000 | light(tones[idx], step(h, hw, hn));
            }
        }
    }

    /**
     * One painted column.
     * @param rgb   vanilla map colour of the top block
     * @param h     its height (any consistent unit, blocks)
     * @param hw    height of the column to the west, {@code hn} to the north
     * @param depth water depth over it, 0 on land
     * @param dim   0..1 how far to fade toward black (the floors far below you underground)
     */
    public static int paint(int rgb, int h, int hw, int hn, int depth, float dim) {
        int c = depth > 0 || rgb == WATER ? water(depth) : light(tone(rgb), step(h, hw, hn));
        if (dim > 0) c = scale(c, 1f - Math.min(0.8f, dim));
        return 0xFF000000 | c;
    }

    private static int water(int depth) {
        return lerp(WATER_SHALLOW, WATER_DEEP, Math.min(1f, (Math.max(depth, 1) - 1) / 14f));
    }

    /** Light on a block from its step up from (positive) or down to its west and north neighbours. */
    private static float step(int h, int hw, int hn) {
        int d = Math.max(-4, Math.min(4, h - hw)) + Math.max(-4, Math.min(4, h - hn));
        if (d == 0) return 1f;
        return d > 0 ? 1f + Math.min(0.18f, 0.07f + 0.02f * d) : 1f - Math.min(0.42f, 0.14f + 0.045f * -d);
    }

    /** Lit or shaded colour; shade goes slightly blue, so snow and stone keep their depth. */
    static int light(int c, float f) {
        if (f >= 1f) return scale(c, f);
        float s = 1f - f;
        int r = Math.round(((c >> 16) & 0xFF) * (1f - s * 1.12f));
        int g = Math.round(((c >> 8) & 0xFF) * (1f - s * 1.02f));
        int b = Math.round((c & 0xFF) * (1f - s * 0.72f));
        return (r << 16) | (g << 8) | b;
    }

    /** Vanilla map colours are flat reference tints; the common ones become what the block looks like. */
    static int tone(int rgb) {
        return switch (rgb) {
            case 0xFFFFFF -> 0xF6FAFD;   // snow, quartz
            case 0xA0A0FF -> 0x9CC4F4;   // ice
            case 0x7FB238 -> 0x6A9440;   // grass
            case 0x007C00 -> 0x1B5428;   // leaves, plants
            case 0x707070 -> 0x83858A;   // stone
            case 0x646464 -> 0x55575E;   // deepslate
            case 0x976D4D -> 0x8C6444;   // dirt
            case 0x8F7748 -> 0xA58350;   // oak
            case 0xF7E9A3 -> 0xE3D6A0;   // sand
            case 0xA4A8B8 -> 0xA3A9B8;   // clay
            case 0x191919 -> 0x33353C;   // blackstone, coal
            case 0x4C4C4C -> 0x505259;   // dark stone
            default -> rgb;
        };
    }

    static int lerp(int a, int b, float t) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return (Math.round(ar + (br - ar) * t) << 16) | (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
    }

    static int scale(int c, float f) {
        int r = Math.min(255, Math.max(0, Math.round(((c >> 16) & 0xFF) * f)));
        int g = Math.min(255, Math.max(0, Math.round(((c >> 8) & 0xFF) * f)));
        int b = Math.min(255, Math.max(0, Math.round((c & 0xFF) * f)));
        return (r << 16) | (g << 8) | b;
    }
}
