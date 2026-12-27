package com.aleks.ancientsmod.client.map;

import net.minecraft.block.BlockState;
import net.minecraft.block.MapColor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.LightType;

/**
 * The map underground (mines, Calcite Caverns) and in worlds the server has no picture of: a slice of
 * the loaded world at the player's height. Each column shows the first floor at or below head height,
 * fading the further it drops below you; rock you cannot stand in is drawn as dark wall. Rebuilt a
 * few times a second while you move, from the chunks the client already has.
 */
public final class CaveSlice {
    /** Blocks from the player to the slice's edge. */
    public static final int RADIUS = 64;
    private static final int SIDE = RADIUS * 2 + 1;
    private static final int SCAN_DOWN = 16;
    private static final int WALL = 0xFF23262D, WALL_EDGE = 0xFF0E1014;

    private static final int[] argb = new int[SIDE * SIDE];
    private static int originX = Integer.MIN_VALUE, originZ, originY;
    private static long builtAt;
    private static int revision;

    private static boolean underground;
    private static int undergroundVotes;

    private CaveSlice() {}

    /** Whether the minimap should show the slice (underground, a roofed world, or no server picture). */
    public static boolean active() {
        return underground || WorldMapStore.isRoofed() || !WorldMapStore.hasData();
    }

    /** The minimap's close view: only a world the server sent no map of (owner 2026-11-29: same zoom
     *  everywhere else, mines and Calcite Caverns included). */
    public static boolean closeView() {
        return !WorldMapStore.hasData();
    }

    /** Under rock in a normal world: the minimap lays the slice over a dimmed surface map, same zoom. */
    public static boolean underground() {
        return underground && !WorldMapStore.isRoofed();
    }

    public static int revision() { return revision; }

    /** Whether there is a slice, and the block it was cut around. */
    static boolean built() { return originX != Integer.MIN_VALUE; }
    static int originX() { return originX; }
    static int originZ() { return originZ; }

    /** Client tick: decide underground or not (with a little hysteresis) and rebuild when needed. */
    public static void tick(MinecraftClient mc) {
        PlayerEntity p = mc.player;
        ClientWorld w = mc.world;
        if (p == null || w == null) return;
        BlockPos head = BlockPos.ofFloored(p.getX(), p.getEyeY(), p.getZ());
        boolean nowUnder = isUnder(w, head);
        undergroundVotes = Math.max(-10, Math.min(10, undergroundVotes + (nowUnder ? 1 : -1)));
        if (undergroundVotes >= 6) underground = true;
        else if (undergroundVotes <= -6) underground = false;
        if (!active()) return;
        int bx = p.getBlockX(), bz = p.getBlockZ(), by = p.getBlockY();
        long now = System.currentTimeMillis();
        boolean moved = Math.abs(bx - originX) >= 2 || Math.abs(bz - originZ) >= 2 || by != originY;
        if (!moved && now - builtAt < 1500) return;
        if (now - builtAt < 150) return;
        build(w, bx, by, bz);
        builtAt = now;
    }

    /** Under rock: no sky light reaches the head and there is a solid ceiling within 48 blocks. */
    private static boolean isUnder(ClientWorld w, BlockPos head) {
        if (w.getLightLevel(LightType.SKY, head) > 6) return false;
        BlockPos.Mutable m = head.mutableCopy();
        for (int i = 1; i <= 48; i++) {
            m.setY(head.getY() + i);
            BlockState s = w.getBlockState(m);
            if (s.isOpaqueFullCube()) return true;
        }
        return false;
    }

    private static void build(ClientWorld w, int px, int py, int pz) {
        originX = px; originZ = pz; originY = py;
        BlockPos.Mutable m = new BlockPos.Mutable();
        int[] heights = new int[SIDE * SIDE];
        int[] colors = new int[SIDE * SIDE];
        int top = py + 1;
        int floorMin = Math.max(w.getBottomY(), py - SCAN_DOWN);
        for (int dz = 0; dz < SIDE; dz++) {
            int z = pz - RADIUS + dz;
            for (int dx = 0; dx < SIDE; dx++) {
                int x = px - RADIUS + dx;
                int i = dz * SIDE + dx;
                if (!w.isChunkLoaded(x >> 4, z >> 4)) { colors[i] = 0; heights[i] = Integer.MIN_VALUE; continue; }
                m.set(x, top, z);
                BlockState head = w.getBlockState(m);
                m.setY(top - 1);
                BlockState feet = w.getBlockState(m);
                if (head.isOpaqueFullCube() && feet.isOpaqueFullCube()) {
                    colors[i] = -1;          // wall
                    heights[i] = top;
                    continue;
                }
                int found = Integer.MIN_VALUE, color = 0;
                for (int y = top; y >= floorMin; y--) {
                    m.setY(y);
                    BlockState s = w.getBlockState(m);
                    if (s.isAir()) continue;
                    MapColor mc = s.getMapColor(w, m);
                    if (mc == MapColor.CLEAR) continue;
                    found = y;
                    color = mc.color;
                    break;
                }
                colors[i] = color;
                heights[i] = found;
            }
        }
        for (int dz = 0; dz < SIDE; dz++) {
            for (int dx = 0; dx < SIDE; dx++) {
                int i = dz * SIDE + dx;
                int c = colors[i];
                int h = heights[i];
                if (h == Integer.MIN_VALUE) { argb[i] = 0; continue; }
                if (c == -1) {
                    boolean edge = (dx > 0 && colors[i - 1] != -1 && heights[i - 1] != Integer.MIN_VALUE)
                            || (dz > 0 && colors[i - SIDE] != -1 && heights[i - SIDE] != Integer.MIN_VALUE)
                            || (dx < SIDE - 1 && colors[i + 1] != -1 && heights[i + 1] != Integer.MIN_VALUE)
                            || (dz < SIDE - 1 && colors[i + SIDE] != -1 && heights[i + SIDE] != Integer.MIN_VALUE);
                    argb[i] = edge ? WALL_EDGE : WALL;
                    continue;
                }
                int hw = dx > 0 && colors[i - 1] > 0 ? heights[i - 1] : h;
                int hn = dz > 0 && colors[i - SIDE] > 0 ? heights[i - SIDE] : h;
                if (dx > 0 && colors[i - 1] == -1) hw = h + 3;
                float dim = Math.max(0, (py - h - 1) / (float) SCAN_DOWN) * 0.75f;
                boolean isWater = c == MapPainter.WATER;
                argb[i] = MapPainter.paint(c, h, hw, hn, isWater ? 2 : 0, dim);
            }
        }
        revision++;
    }

    /** Painted ARGB at block (x, z) from the last slice, 0 outside it. */
    public static int color(int x, int z) {
        int dx = x - originX + RADIUS, dz = z - originZ + RADIUS;
        if (originX == Integer.MIN_VALUE || dx < 0 || dz < 0 || dx >= SIDE || dz >= SIDE) return 0;
        return argb[dz * SIDE + dx];
    }

    public static void reset() {
        originX = Integer.MIN_VALUE;
        underground = false;
        undergroundVotes = 0;
        java.util.Arrays.fill(argb, 0);
        revision++;
    }
}
