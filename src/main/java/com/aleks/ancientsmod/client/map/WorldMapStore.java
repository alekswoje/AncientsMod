package com.aleks.ancientsmod.client.map;

import com.aleks.ancientsmod.AncientsMod;
import com.aleks.ancientsmod.net.NetworkHandler;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The bundled world map's data. The server sends a manifest for the world we are in (its regions with
 * a hash each, and the fixed places on it); regions we already have on disk under that hash load from
 * there, the rest are asked for once and saved as they arrive, so a world downloads a single time.
 * Decoding and painting run on one background thread; the HUD and the map screen read whatever is
 * ready. Network callbacks and getters: client thread.
 */
public final class WorldMapStore {
    /** Regions kept painted in memory (about 1 MB each). */
    private static final int MAX_LOADED = 40;
    private static final long MARKERS_STALE_NS = 5_000_000_000L;
    private static final int MAX_CHUNKS_PER_REGION = 256;
    private static final int MAX_ASSEMBLIES = 96;

    public record RegionInfo(int rx, int rz, long hash, int size) {}
    public record Poi(int kind, int x, int y, int z, String label, String icon) {}
    public record Marker(int kind, int x, int z, int rgb, String label, String icon) {}

    private static String world;
    private static int minY;
    private static int flags;
    private static final Map<Long, RegionInfo> regions = new HashMap<>();
    private static List<Poi> pois = List.of();
    private static List<Marker> markers = List.of();
    private static long markersNs;

    /** Painted regions, keyed by (rx, rz); access order for the LRU. Client thread. */
    private static final LinkedHashMap<Long, MapRegion> loaded = new LinkedHashMap<>(64, 0.75f, true);
    /** Finished background loads waiting to be picked up. */
    private static final Map<Long, MapRegion> arrived = new ConcurrentHashMap<>();
    /** Keys with a background load or a download in flight. */
    private static final Map<Long, Long> inFlight = new ConcurrentHashMap<>();
    private static final Map<Long, Assembly> assemblies = new HashMap<>();
    private static int version;
    private static final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "AncientsMod-WorldMap");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });

    private static final class Assembly {
        final long hash;
        final byte[][] parts;
        int received, bytes;
        Assembly(long hash, int count) { this.hash = hash; this.parts = new byte[count][]; }
    }

    private WorldMapStore() {}

    public static long key(int rx, int rz) {
        return ((long) rx << 32) ^ (rz & 0xFFFFFFFFL);
    }

    private static Path cacheDir() {
        return FabricLoader.getInstance().getConfigDir().resolve("ancientsmod-worldmap");
    }

    private static Path cacheFile(long hash) {
        return cacheDir().resolve(String.format("%016x.bin", hash));
    }

    // ── network ─────────────────────────────────────────────────────────────────────────────

    public static void onManifest(String worldName, int worldMinY, int worldFlags, List<RegionInfo> list, List<Poi> places) {
        boolean sameWorld = worldName.equals(world);
        world = worldName;
        minY = worldMinY;
        flags = worldFlags;
        List<Poi> clean = new ArrayList<>(places.size());
        for (Poi p : places) clean.add(new Poi(p.kind(), p.x(), p.y(), p.z(), firstLine(p.label()), p.icon()));
        pois = Collections.unmodifiableList(clean);
        Map<Long, RegionInfo> next = new HashMap<>();
        for (RegionInfo r : list) next.put(key(r.rx(), r.rz()), r);
        if (!sameWorld) {
            loaded.clear();
            arrived.clear();
            inFlight.clear();
            assemblies.clear();
            markers = List.of();
        } else {
            // drop anything whose hash changed
            loaded.values().removeIf(m -> { RegionInfo r = next.get(key(m.rx, m.rz)); return r == null || r.hash() != m.hash; });
        }
        regions.clear();
        regions.putAll(next);
        version++;
        requestMissing();
    }

    /** Asks the server for every region that is not on disk, nearest first. */
    private static void requestMissing() {
        MinecraftClient mc = MinecraftClient.getInstance();
        double px = mc.player != null ? mc.player.getX() : 0, pz = mc.player != null ? mc.player.getZ() : 0;
        List<RegionInfo> missing = new ArrayList<>();
        for (RegionInfo r : regions.values()) {
            if (!Files.isRegularFile(cacheFile(r.hash()))) missing.add(r);
        }
        if (missing.isEmpty()) return;
        missing.sort((a, b) -> Double.compare(dist(a, px, pz), dist(b, px, pz)));
        for (int i = 0; i < missing.size(); i += 256) {
            List<RegionInfo> part = missing.subList(i, Math.min(missing.size(), i + 256));
            for (RegionInfo r : part) inFlight.put(key(r.rx(), r.rz()), r.hash());
            NetworkHandler.sendWorldMapRequest(world, part);
        }
        AncientsMod.LOGGER.info("[WorldMap] {}: downloading {} of {} regions", world, missing.size(), regions.size());
    }

    private static double dist(RegionInfo r, double px, double pz) {
        double cx = r.rx() * 512 + 256 - px, cz = r.rz() * 512 + 256 - pz;
        return cx * cx + cz * cz;
    }

    public static void onRegionChunk(String worldName, int rx, int rz, long hash, int index, int count, byte[] data) {
        if (!worldName.equals(world)) return;
        RegionInfo info = regions.get(key(rx, rz));
        if (info == null || info.hash() != hash) return;
        if (count < 1 || count > MAX_CHUNKS_PER_REGION || index < 0 || index >= count) return;
        long k = key(rx, rz);
        Assembly a = assemblies.get(k);
        if (a == null || a.hash != hash || a.parts.length != count) {
            if (assemblies.size() >= MAX_ASSEMBLIES && a == null) return;
            a = new Assembly(hash, count);
            assemblies.put(k, a);
        }
        if (a.parts[index] != null) return;
        a.parts[index] = data;
        a.received++;
        a.bytes += data.length;
        if (a.bytes > info.size() + 64) { assemblies.remove(k); return; }
        if (a.received < count) return;
        assemblies.remove(k);
        byte[] full = new byte[a.bytes];
        int off = 0;
        for (byte[] p : a.parts) { System.arraycopy(p, 0, full, off, p.length); off += p.length; }
        final int v = version;
        worker.execute(() -> {
            try {
                if (hashOf(full) != hash) {
                    AncientsMod.LOGGER.warn("[WorldMap] region {},{} failed its hash; dropped", rx, rz);
                    inFlight.remove(k);
                    return;
                }
                Path f = cacheFile(hash);
                Files.createDirectories(f.getParent());
                Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
                Files.write(tmp, full);
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                MapRegion m = MapRegion.decode(rx, rz, hash, full);
                if (v == version || worldName.equals(world)) arrived.put(k, m);
            } catch (Throwable t) {
                AncientsMod.LOGGER.warn("[WorldMap] region {},{}: {}", rx, rz, t.toString());
            } finally {
                inFlight.remove(k);
            }
        });
    }

    public static void onMarkers(String worldName, List<Marker> list) {
        if (!worldName.equals(world)) return;
        markers = Collections.unmodifiableList(new ArrayList<>(list));
        markersNs = System.nanoTime();
    }

    /** Disconnect: forget the world (files stay on disk). */
    public static void clear() {
        world = null;
        regions.clear();
        loaded.clear();
        arrived.clear();
        inFlight.clear();
        assemblies.clear();
        pois = List.of();
        markers = List.of();
        version++;
    }

    /** NPC names can carry a subtitle on a second line; the map tag shows only the name. */
    static String firstLine(String s) {
        if (s == null) return "";
        int nl = s.indexOf(10);
        return (nl >= 0 ? s.substring(0, nl) : s).trim();
    }

    static long hashOf(byte[] body) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(body);
            long h = 0;
            for (int i = 0; i < 8; i++) h = (h << 8) | (d[i] & 0xFF);
            return h;
        } catch (Exception e) {
            return java.util.Arrays.hashCode(body);
        }
    }

    // ── reading ─────────────────────────────────────────────────────────────────────────────

    /** The world the manifest is for, or null. */
    public static String world() { return world; }
    public static boolean hasData() { return world != null && !regions.isEmpty(); }
    public static boolean isRoofed() { return (flags & com.aleks.ancientsmod.net.Protocol.WORLDMAP_FLAG_ROOFED) != 0; }
    public static boolean isPending() { return (flags & com.aleks.ancientsmod.net.Protocol.WORLDMAP_FLAG_PENDING) != 0; }
    public static int minY() { return minY; }
    public static List<Poi> pois() { return pois; }
    public static List<Marker> markers() {
        return System.nanoTime() - markersNs <= MARKERS_STALE_NS ? markers : List.of();
    }
    public static int regionCount() { return regions.size(); }
    public static int downloading() { return inFlight.size(); }
    public static Iterable<RegionInfo> regionInfos() { return regions.values(); }

    /** Changes whenever the picture may have changed (a region arrived, a new manifest). */
    public static int revision() { return version * 31 + loaded.size(); }

    /** Moves finished background loads in. Call once per frame before sampling. */
    public static void pump() {
        if (arrived.isEmpty()) return;
        for (var it = arrived.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            it.remove();
            RegionInfo info = regions.get(e.getKey());
            if (info == null || info.hash() != e.getValue().hash) continue;
            loaded.put(e.getKey(), e.getValue());
        }
        while (loaded.size() > MAX_LOADED) {
            var first = loaded.keySet().iterator().next();
            loaded.remove(first);
        }
        version++;
    }

    /** The painted region at (rx, rz), or null while it loads (a load is started if needed). */
    public static MapRegion region(int rx, int rz) {
        long k = key(rx, rz);
        MapRegion m = loaded.get(k);
        if (m != null) return m;
        RegionInfo info = regions.get(k);
        if (info == null || inFlight.containsKey(k)) return null;
        Path f = cacheFile(info.hash());
        if (!Files.isRegularFile(f)) return null;
        inFlight.put(k, info.hash());
        worker.execute(() -> {
            try {
                byte[] body = Files.readAllBytes(f);
                if (hashOf(body) != info.hash()) { Files.deleteIfExists(f); return; }
                arrived.put(k, MapRegion.decode(info.rx(), info.rz(), info.hash(), body));
            } catch (IOException | RuntimeException t) {
                AncientsMod.LOGGER.debug("[WorldMap] load {}: {}", f, t.toString());
            } finally {
                inFlight.remove(k);
            }
        });
        return null;
    }

    /** Painted ARGB at block (x, z), 0 when unknown or still loading. */
    public static int color(int x, int z) {
        MapRegion m = region(Math.floorDiv(x, 512), Math.floorDiv(z, 512));
        if (m == null) return 0;
        return m.painted[Math.floorMod(z, 512) * 512 + Math.floorMod(x, 512)];
    }

    /**
     * Reads the map for a whole picture: single blocks up close, the averaged pictures blended smoothly
     * further out. Keeps the region it read last, so a frame does not look one up per pixel. Client
     * thread, one per picture.
     */
    public static final class Sampler {
        private final int cell;
        private int rx, rz;
        private MapRegion last;
        private boolean any;

        /** @param blocksPerPixel blocks covered by one pixel of the picture */
        public Sampler(float blocksPerPixel) {
            cell = cellFor(blocksPerPixel);
        }

        /** Blocks a side of the picture it reads: 1 is the sharp one, the others are blended. */
        static int cellFor(float blocksPerPixel) {
            return blocksPerPixel < 1.25f ? 1 : blocksPerPixel < 2.5f ? 2 : blocksPerPixel < 6f ? 4 : 8;
        }

        /** ARGB at a world position, 0 when unknown or still loading. */
        public int at(double wx, double wz) {
            if (cell == 1) return cellColor((int) Math.floor(wx), (int) Math.floor(wz));
            double u = wx / cell - 0.5, v = wz / cell - 0.5;
            int x0 = (int) Math.floor(u), z0 = (int) Math.floor(v);
            float fx = (float) (u - x0), fz = (float) (v - z0);
            float w = 0, r = 0, g = 0, b = 0;
            for (int i = 0; i < 4; i++) {
                int c = cellColor(x0 + (i & 1), z0 + (i >> 1));
                if (c == 0) continue;
                float t = ((i & 1) == 1 ? fx : 1 - fx) * ((i >> 1) == 1 ? fz : 1 - fz);
                w += t;
                r += t * ((c >> 16) & 0xFF);
                g += t * ((c >> 8) & 0xFF);
                b += t * (c & 0xFF);
            }
            if (w < 0.5f) return 0;
            return 0xFF000000 | (Math.round(r / w) << 16) | (Math.round(g / w) << 8) | Math.round(b / w);
        }

        private int cellColor(int cx, int cz) {
            int side = 512 / cell;
            int x = Math.floorDiv(cx, side), z = Math.floorDiv(cz, side);
            if (!any || x != rx || z != rz) {
                last = region(x, z);
                rx = x;
                rz = z;
                any = true;
            }
            return last == null ? 0 : last.picture(cell)[Math.floorMod(cz, side) * side + Math.floorMod(cx, side)];
        }
    }

    /** Block y of the surface the server saw at (x, z), or Integer.MIN_VALUE. */
    public static int topY(int x, int z) {
        MapRegion m = region(Math.floorDiv(x, 512), Math.floorDiv(z, 512));
        return m == null ? Integer.MIN_VALUE : m.topY(Math.floorMod(x, 512), Math.floorMod(z, 512));
    }

    /** Bounds of all regions in the manifest, in blocks: {minX, minZ, maxX, maxZ}, or null. */
    public static int[] bounds() {
        if (regions.isEmpty()) return null;
        int a = Integer.MAX_VALUE, b = Integer.MAX_VALUE, c = Integer.MIN_VALUE, d = Integer.MIN_VALUE;
        for (RegionInfo r : regions.values()) {
            a = Math.min(a, r.rx() * 512); b = Math.min(b, r.rz() * 512);
            c = Math.max(c, r.rx() * 512 + 512); d = Math.max(d, r.rz() * 512 + 512);
        }
        return new int[]{a, b, c, d};
    }
}
