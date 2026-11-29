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
    /** {@link #painted} averaged over 4 x 4 blocks (128 x 128), for far zoom. */
    public final int[] mip4;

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
        MapPainter.paintRegion(this);
        this.mip4 = downsample(painted);
    }

    /** Block y of the column's top (world coords inside this region), or Integer.MIN_VALUE when empty. */
    int topY(int lx, int lz) {
        int h = height[lz * SIDE + lx] & 0xFFFF;
        return h == 0 ? Integer.MIN_VALUE : h - 1 + minY;
    }

    /** Averages 4 x 4 blocks; a cell less than half known stays empty. */
    private static int[] downsample(int[] src) {
        int side = SIDE / 4;
        int[] out = new int[side * side];
        for (int cz = 0; cz < side; cz++) for (int cx = 0; cx < side; cx++) {
            int n = 0, r = 0, g = 0, b = 0;
            for (int dz = 0; dz < 4; dz++) for (int dx = 0; dx < 4; dx++) {
                int c = src[(cz * 4 + dz) * SIDE + cx * 4 + dx];
                if (c == 0) continue;
                n++;
                r += (c >> 16) & 0xFF; g += (c >> 8) & 0xFF; b += c & 0xFF;
            }
            if (n < 8) continue;
            out[cz * side + cx] = 0xFF000000 | ((r / n) << 16) | ((g / n) << 8) | (b / n);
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
