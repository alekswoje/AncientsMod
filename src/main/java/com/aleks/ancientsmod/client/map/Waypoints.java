package com.aleks.ancientsmod.client.map;

import com.aleks.ancientsmod.AncientsMod;
import com.aleks.ancientsmod.client.ConfigPaths;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * One waypoint per world, set by clicking the full-screen map. It shows as a gold beam in the world,
 * a flag on the map and an arrow on the minimap's edge with the distance. Saved to
 * {@code config/ancientsmod-waypoints.properties} as {@code world=x,y,z,label}.
 */
public final class Waypoints {
    public static final int COLOR = 0xFFD54A;

    public record Waypoint(int x, int y, int z, String label) {}

    private static final Properties props = new Properties();
    private static boolean loaded;

    private Waypoints() {}

    private static Path file() {
        return ConfigPaths.resolve("ancientsmod-waypoints.properties");
    }

    private static void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        Path f = file();
        if (!Files.isRegularFile(f)) return;
        try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
            props.load(r);
        } catch (IOException e) {
            AncientsMod.LOGGER.warn("[WorldMap] waypoints: {}", e.toString());
        }
    }

    private static void save() {
        try (Writer w = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
            props.store(w, "AncientsMod waypoints: world=x,y,z,label");
        } catch (IOException e) {
            AncientsMod.LOGGER.warn("[WorldMap] waypoints save: {}", e.toString());
        }
    }

    /** The waypoint in the current world, or null. */
    public static Waypoint active() {
        String world = WorldMapStore.world();
        if (world == null) return null;
        ensureLoaded();
        String v = props.getProperty(world);
        if (v == null) return null;
        String[] p = v.split(",", 4);
        if (p.length < 3) return null;
        try {
            return new Waypoint(Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim()),
                    p.length > 3 ? p[3] : "Waypoint");
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static void set(int x, int y, int z, String label) {
        String world = WorldMapStore.world();
        if (world == null) return;
        ensureLoaded();
        String clean = label == null ? "Waypoint" : label.replace(',', ' ').replace('\n', ' ');
        props.setProperty(world, x + "," + y + "," + z + "," + clean);
        save();
    }

    public static void clear() {
        String world = WorldMapStore.world();
        if (world == null) return;
        ensureLoaded();
        if (props.remove(world) != null) save();
    }
}
