package com.aleks.ancientsmod.client.map;

/**
 * The map's painted look: block colours pulled toward a winter ink-and-wash palette, hill shading
 * from the north-west, ink lines on contours and cliffs, washed water that darkens with depth and a
 * pale shoreline, and a faint paper grain. Used for the server's regions and for the live slice
 * drawn underground, so both read as one map.
 */
public final class MapPainter {
    /** Vanilla {@code MapColor.WATER}. */
    public static final int WATER = 0x4040FF;
    /** Paper the map is painted on. */
    static final int PAPER = 0xEFE4CC;
    static final int INK = 0x2B2118;
    private static final int WATER_SHALLOW = 0x6FB3C9;
    private static final int WATER_DEEP = 0x1E4F74;
    private static final int FOAM = 0xE6F3F2;

    private MapPainter() {}

    static void paintRegion(MapRegion r) {
        int side = MapRegion.SIDE;
        int baseX = r.rx * side, baseZ = r.rz * side;
        for (int z = 0; z < side; z++) {
            for (int x = 0; x < side; x++) {
                int i = z * side + x;
                int idx = r.index[i] & 0xFFFF;
                if (idx == 0) { r.painted[i] = 0; continue; }
                int h = r.height[i] & 0xFFFF;
                int hw = x > 0 && (r.index[i - 1] != 0) ? r.height[i - 1] & 0xFFFF : h;
                int hn = z > 0 && (r.index[i - side] != 0) ? r.height[i - side] & 0xFFFF : h;
                int depth = r.water[i] & 0xFF;
                boolean shore = false;
                if (depth > 0) {
                    shore = (x > 0 && r.water[i - 1] == 0 && r.index[i - 1] != 0)
                            || (z > 0 && r.water[i - side] == 0 && r.index[i - side] != 0)
                            || (x < side - 1 && r.water[i + 1] == 0 && r.index[i + 1] != 0)
                            || (z < side - 1 && r.water[i + side] == 0 && r.index[i + side] != 0);
                }
                r.painted[i] = paint(r.palette[idx], h, hw, hn, depth, shore, baseX + x, baseZ + z, 0f);
            }
        }
    }

    /**
     * One painted column.
     * @param rgb   vanilla map colour of the top block
     * @param h     its height (any consistent unit, blocks)
     * @param hw    height of the column to the west, {@code hn} to the north
     * @param depth water depth over it, 0 on land
     * @param shore water that touches land
     * @param dim   0..1 how far to fade toward ink (used for the floors far below you underground)
     */
    public static int paint(int rgb, int h, int hw, int hn, int depth, boolean shore, int wx, int wz, float dim) {
        int c;
        if (depth > 0 || rgb == WATER) {
            float t = Math.min(1f, Math.max(depth, 1) / 12f);
            c = lerp(WATER_SHALLOW, WATER_DEEP, t);
            // soft ripple hatching on open water
            if (depth > 2 && ((wx + wz * 3) & 15) == 0) c = lerp(c, FOAM, 0.18f);
            if (shore) c = lerp(c, FOAM, 0.55f);
        } else {
            c = winterize(rgb);
            int slope = (h - hw) + (h - hn);
            float shade = 1f + Math.max(-0.35f, Math.min(0.3f, slope * 0.07f));
            c = scale(c, shade);
            boolean cliff = Math.abs(h - hw) >= 3 || Math.abs(h - hn) >= 3;
            boolean contour = !cliff && (Math.floorDiv(h, 10) != Math.floorDiv(hw, 10) || Math.floorDiv(h, 10) != Math.floorDiv(hn, 10));
            if (cliff) c = lerp(c, INK, 0.45f);
            else if (contour) c = lerp(c, INK, 0.16f);
        }
        // wash toward the paper and add grain, so flat ground never looks like a solid block of colour
        c = lerp(c, PAPER, 0.12f);
        int n = grain(wx, wz);
        c = scale(c, 1f + (n - 128) / 128f * 0.035f);
        if (dim > 0) c = lerp(c, 0x1A1512, Math.min(0.8f, dim));
        return 0xFF000000 | c;
    }

    /** Pull vanilla map colours toward the Christmas map: crisp snow, deep pine, warm wood, cold stone. */
    static int winterize(int rgb) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        if (min > 200) return lerp(rgb, 0xF7F5F0, 0.6f);                       // snow, quartz, white
        if (b > r + 40 && b > g + 30) return lerp(rgb, 0xBFE3EE, 0.65f);       // ice: pale glacier blue
        if (g > r + 12 && g > b + 12) return lerp(rgb, 0x2F6B3A, 0.45f);       // grass, leaves: pine
        if (r > g + 20 && g > b + 8 && max < 200) return lerp(rgb, 0x8A5A36, 0.3f); // wood, dirt
        if (max - min < 18) return lerp(rgb, 0x8D93A0, 0.25f);                 // stone, gravel: cold grey
        return rgb;
    }

    static int grain(int x, int z) {
        int h = x * 374761393 + z * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return (h ^ (h >>> 16)) & 0xFF;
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
