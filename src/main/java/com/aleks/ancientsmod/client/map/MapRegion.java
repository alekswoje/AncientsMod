package com.aleks.ancientsmod.client.map;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.zip.InflaterInputStream;

/**
 * One 512 x 512 block region of the world as the server read it from its region files: the map
 * colour, height and water depth of every column (see the plugin's {@code worldmap.RegionScanner}),
 * plus the painted picture made from them, ready to sample.
 */
public final class MapRegion {
    public static final int SIDE = 512;
    public static final int COLUMNS = SIDE * SIDE;
    private static final int MAX_PALETTE = 65535;

    public final int rx, rz;
    public final long hash;
    final int minY;
    final int[] palette;
    final short[] index;
    final short[] height;
    final byte[] water;
    /** Painted ARGB per column, 0 where nothing is known. */
    public final int[] painted;
    /** The same colours without the shading; only needed while the far pictures are made. */
    int[] flat;
    /** The picture for far zoom: 2 x 2 (256 x 256), 4 x 4 (128 x 128) and 8 x 8 blocks (64 x 64) a pixel. */
    public final int[] mip2, mip4, mip8;

    private MapRegion(int rx, int rz, long hash, int minY, int[] palette, short[] index, short[] height, byte[] water) {
        this.rx = rx;
        this.rz = rz;
        this.hash = hash;
        this.minY = minY;
        this.palette = palette;
        this.index = index;
        this.height = height;
        this.water = water;
        this.painted = new int[COLUMNS];
        this.flat = new int[COLUMNS];
        MapPainter.paintRegion(this);
        this.mip2 = far(2);
        this.mip4 = far(4);
        this.mip8 = far(8);
        this.flat = null;
    }

    /** The picture with {@code cell} blocks (1, 2, 4 or 8) a pixel. */
    int[] picture(int cell) {
        return switch (cell) { case 1 -> painted; case 2 -> mip2; case 4 -> mip4; default -> mip8; };
    }

    /** Block y of the column's top (world coords inside this region), or Integer.MIN_VALUE when empty. */
    int topY(int lx, int lz) {
        int h = height[lz * SIDE + lx] & 0xFFFF;
        return h == 0 ? Integer.MIN_VALUE : h - 1 + minY;
    }

    /**
     * The region at {@code f} x {@code f} blocks a pixel. Block steps alone average out to grey noise, so
     * the averaged ground is lit as well: hills and cliffs stay readable from far out.
     * A cell less than half known stays empty.
     */
    private int[] far(int f) {
        int side = SIDE / f;
        int[] out = new int[side * side];
        float[] ground = new float[side * side];
        int[] lit = new int[side * side];
        for (int cz = 0; cz < side; cz++) for (int cx = 0; cx < side; cx++) {
            int n = 0;
            long h = 0;
            int r = 0, g = 0, b = 0, r2 = 0, g2 = 0, b2 = 0;
            for (int dz = 0; dz < f; dz++) for (int dx = 0; dx < f; dx++) {
                int i = (cz * f + dz) * SIDE + cx * f + dx;
                int c = flat[i], p = painted[i];
                if (c == 0) continue;
                n++;
                h += height[i] & 0xFFFF;
                r += (c >> 16) & 0xFF; g += (c >> 8) & 0xFF; b += c & 0xFF;
                r2 += (p >> 16) & 0xFF; g2 += (p >> 8) & 0xFF; b2 += p & 0xFF;
            }
            int cell = cz * side + cx;
            if (n * 2 < f * f) { ground[cell] = Float.NaN; continue; }
            ground[cell] = h / (float) n;
            out[cell] = ((r / n) << 16) | ((g / n) << 8) | (b / n);
            lit[cell] = ((r2 / n) << 16) | ((g2 / n) << 8) | (b2 / n);
        }
        ground = soften(ground, side);
        int[] res = new int[side * side];
        for (int cz = 0; cz < side; cz++) for (int cx = 0; cx < side; cx++) {
            int cell = cz * side + cx;
            float h = ground[cell];
            if (Float.isNaN(h)) continue;
            float w = cx > 0 && !Float.isNaN(ground[cell - 1]) ? ground[cell - 1] : h;
            float nn = cz > 0 && !Float.isNaN(ground[cell - side]) ? ground[cell - side] : h;
            float slope = ((h - w) + (h - nn)) / f;
            float light = 1f + Math.max(-0.34f, Math.min(0.14f, slope * 0.34f));
            res[cell] = 0xFF000000 | MapPainter.light(MapPainter.lerp(out[cell], lit[cell], 0.8f), light);
        }
        return res;
    }

    /** Each known cell averaged with its known neighbours, so single trees do not speckle the hills. */
    private static float[] soften(float[] src, int side) {
        float[] out = new float[src.length];
        for (int z = 0; z < side; z++) for (int x = 0; x < side; x++) {
            int cell = z * side + x;
            if (Float.isNaN(src[cell])) { out[cell] = Float.NaN; continue; }
            float sum = 0;
            int n = 0;
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                int xx = x + dx, zz = z + dz;
                if (xx < 0 || zz < 0 || xx >= side || zz >= side) continue;
                float h = src[zz * side + xx];
                if (Float.isNaN(h)) continue;
                sum += h;
                n++;
            }
            out[cell] = sum / n;
        }
        return out;
    }

    static MapRegion decode(int rx, int rz, long hash, byte[] deflated) throws IOException {
        try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(
                new InflaterInputStream(new ByteArrayInputStream(deflated)), 65536))) {
            int version = in.readUnsignedByte();
            if (version != 1) throw new IOException("unknown region version " + version);
            int minY = in.readShort();
            int n = readVarInt(in);
            if (n < 1 || n > MAX_PALETTE) throw new IOException("bad palette " + n);
            int[] palette = new int[n];
            for (int i = 0; i < n; i++) palette[i] = in.readInt() & 0xFFFFFF;
            short[] index = new short[COLUMNS];
            for (int i = 0; i < COLUMNS; i++) {
                int v = in.readUnsignedShort();
                index[i] = (short) (v < n ? v : 0);
            }
            short[] height = new short[COLUMNS];
            int prev = 0;
            for (int i = 0; i < COLUMNS; i++) {
                if (i % SIDE == 0) prev = 0;
                prev = (prev + in.readUnsignedShort()) & 0xFFFF;
                height[i] = (short) prev;
            }
            byte[] water = new byte[COLUMNS];
            in.readFully(water);
            return new MapRegion(rx, rz, hash, minY, palette, index, height, water);
        }
    }

    private static int readVarInt(DataInputStream in) throws IOException {
        int value = 0, shift = 0;
        while (true) {
            int b = in.readUnsignedByte();
            value |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return value;
            shift += 7;
            if (shift > 28) throw new IOException("varint too long");
        }
    }
}
