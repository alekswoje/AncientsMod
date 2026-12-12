package com.aleks.ancientsmod.client.map;

import com.aleks.ancientsmod.client.hud.ExpeditionMinimapHud.Raster;
import com.aleks.ancientsmod.net.Protocol;

/** Marker icons for the minimap, drawn into the CPU raster (GUI px shapes scaled by {@code k}). */
final class MapIcons {
    private static final int DARK = WorldMinimapHud.DARK;

    private MapIcons() {}

    /** You: a blue arrowhead with a white edge (it has to show on snow and in the dark), turned {@code heading} radians clockwise from up. */
    static void arrow(Raster r, float cx, float cy, float k, float heading) {
        float[][] right = rot(new float[][]{{0, -4.4f}, {3.3f, 3.6f}, {0, 1.6f}}, heading);
        float[][] left = rot(new float[][]{{0, -4.4f}, {0, 1.6f}, {-3.3f, 3.6f}}, heading);
        r.polys(cx, cy, k, new float[][][]{right, left}, 1.7f, DARK, 0.9f);
        r.polys(cx, cy, k, new float[][][]{right, left}, 1.0f, 0xFFFFFFFF, 1f);
        r.polys(cx, cy, k, new float[][][]{right, left}, 0f, 0xFF2F7FE6, 1f);
    }

    private static float[][] rot(float[][] pts, float a) {
        float c = (float) Math.cos(a), s = (float) Math.sin(a);
        float[][] out = new float[pts.length][2];
        for (int i = 0; i < pts.length; i++) {
            float x = pts[i][0], y = pts[i][1];
            out[i][0] = x * c - y * s;
            out[i][1] = x * s + y * c;
        }
        return out;
    }

    static void dot(Raster r, float cx, float cy, float k, int color, float size) {
        r.disc(cx, cy, (size + 0.9f) * k, DARK, 0.85f);
        r.disc(cx, cy, size * k, color, 1f);
    }

    /** A mine (pickaxe head), a warp (diamond) or an NPC (small head). */
    static void poi(Raster r, float cx, float cy, float k, int kind) {
        switch (kind) {
            case Protocol.WORLDMAP_POI_MINE -> {
                float[][] handle = {{-0.6f, -2.0f}, {0.6f, -2.0f}, {0.6f, 3.4f}, {-0.6f, 3.4f}};
                float[][] headL = {{-3.4f, -1.2f}, {0f, -3.0f}, {0f, -1.8f}, {-3.0f, -0.4f}};
                float[][] headR = {{0f, -3.0f}, {3.4f, -1.2f}, {3.0f, -0.4f}, {0f, -1.8f}};
                r.polys(cx, cy, k, new float[][][]{headL, headR, handle}, 1.0f, DARK, 0.9f);
                r.polys(cx, cy, k, new float[][][]{handle}, 0f, 0xFF9C6B3C, 1f);
                r.polys(cx, cy, k, new float[][][]{headL, headR}, 0f, WorldMinimapHud.MINE, 1f);
            }
            case Protocol.WORLDMAP_POI_WARP -> {
                float[][] d = {{0f, -3.2f}, {2.6f, 0f}, {0f, 3.2f}, {-2.6f, 0f}};
                r.polys(cx, cy, k, new float[][][]{d}, 1.0f, DARK, 0.9f);
                r.polys(cx, cy, k, new float[][][]{d}, 0f, WorldMinimapHud.WARP, 1f);
            }
            default -> {
                r.disc(cx, cy, 2.8f * k, DARK, 0.85f);
                r.disc(cx, cy, 1.9f * k, WorldMinimapHud.NPC, 1f);
            }
        }
    }

    /** A live event: a four-point star in the event's colour. */
    static void event(Raster r, float cx, float cy, float k, int color) {
        float[][] v = {{0f, -4.2f}, {1.1f, 0f}, {0f, 4.2f}, {-1.1f, 0f}};
        float[][] h = {{-4.2f, 0f}, {0f, -1.1f}, {4.2f, 0f}, {0f, 1.1f}};
        r.polys(cx, cy, k, new float[][][]{v, h}, 1.0f, DARK, 0.9f);
        r.polys(cx, cy, k, new float[][][]{v, h}, 0f, color, 1f);
        r.disc(cx, cy, 1.2f * k, 0xFFFFFFFF, 0.9f);
    }

    /** The waypoint: a gold flag on a pole; dimmer while it sits on the rim. */
    static void flag(Raster r, float cx, float cy, float k, boolean offMap) {
        float a = offMap ? 0.85f : 1f;
        float[][] pole = {{-2.2f, -4.2f}, {-1.2f, -4.2f}, {-1.2f, 3.6f}, {-2.2f, 3.6f}};
        float[][] cloth = {{-1.2f, -4.2f}, {3.4f, -2.6f}, {-1.2f, -0.8f}};
        r.polys(cx, cy, k, new float[][][]{pole, cloth}, 1.0f, DARK, 0.9f * a);
        r.polys(cx, cy, k, new float[][][]{pole}, 0f, 0xFFEDE4D0, a);
        r.polys(cx, cy, k, new float[][][]{cloth}, 0f, 0xFF000000 | Waypoints.COLOR, a);
    }
}
