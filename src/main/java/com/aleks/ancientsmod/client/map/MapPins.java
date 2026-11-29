package com.aleks.ancientsmod.client.map;

import com.aleks.ancientsmod.client.gangping.GangPing;
import com.aleks.ancientsmod.client.gangping.GangPingManager;
import com.aleks.ancientsmod.net.Protocol;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Gathers everything the maps mark (places, live events, gang, nearby players) as screen pins. */
final class MapPins {
    /** World (x, z) to GUI (x, y), or null when off screen. */
    interface Projector { float[] at(double wx, double wz); }

    static final int GOLD = 0xFFE2B048, GANG = 0xFF6BE36B, PLAYER = 0xFFF2EEE6, PLACE = 0xFFF2EEE6, MINE = 0xFFFFD27A;

    private MapPins() {}

    /**
     * @param pinEvents keep live events on the rim of the circle ({@code cx, cy, rim}) when they are off it
     */
    static List<MapOverlay.Pin> collect(MinecraftClient mc, Projector proj, boolean places, boolean players,
                                        boolean pinEvents, float rim, float cx, float cy) {
        List<MapOverlay.Pin> out = new ArrayList<>();
        if (places) {
            for (WorldMapStore.Poi p : WorldMapStore.pois()) {
                float[] at = proj.at(p.x() + 0.5, p.z() + 0.5);
                if (at == null) continue;
                boolean mine = p.kind() == Protocol.WORLDMAP_POI_MINE;
                var fallback = mine ? MapOverlay.MINE : p.kind() == Protocol.WORLDMAP_POI_WARP ? MapOverlay.WARP : MapOverlay.NPC;
                out.add(new MapOverlay.Pin(at[0], at[1], MapOverlay.icon(p.icon(), fallback), null, null, 0,
                        p.label(), mine ? MINE : PLACE, mine ? 2 : p.kind() == Protocol.WORLDMAP_POI_NPC ? 3 : 4,
                        mine ? 1.0f : 0.6f));
            }
        }
        String world = WorldMapStore.world();
        for (GangPing g : GangPingManager.snapshot()) {
            if (world != null && g.worldName != null && !g.worldName.isEmpty() && !WorldMinimapHud.matchesWorld(g.worldName, world)) continue;
            float[] at = edge(proj.at(g.x, g.z), proj, g.x, g.z, pinEvents, rim, cx, cy);
            if (at == null) continue;
            out.add(new MapOverlay.Pin(at[0], at[1], null, null, null, g.colorRgb, g.senderName, 0xFF000000 | g.colorRgb, 0, 0.9f));
        }
        Set<String> gangNames = new HashSet<>();
        for (WorldMapStore.Marker m : WorldMapStore.markers()) {
            if (m.kind() == Protocol.WORLDMAP_MARKER_EVENT) {
                float[] at = edge(proj.at(m.x() + 0.5, m.z() + 0.5), proj, m.x() + 0.5, m.z() + 0.5, pinEvents, rim, cx, cy);
                if (at == null) continue;
                var icon = m.icon() == null || m.icon().isEmpty() ? null : MapOverlay.icon(m.icon(), null);
                out.add(new MapOverlay.Pin(at[0], at[1], icon, null, null, m.rgb(), m.label(), 0xFF000000 | m.rgb(), 0, 0.9f));
            } else if (players) {
                float[] at = edge(proj.at(m.x() + 0.5, m.z() + 0.5), proj, m.x() + 0.5, m.z() + 0.5, pinEvents, rim, cx, cy);
                if (at == null) continue;
                gangNames.add(m.label());
                out.add(new MapOverlay.Pin(at[0], at[1], null, null, m.label(), 0, m.label(), GANG, 1, 0.8f));
            }
        }
        if (players && mc.world != null) {
            for (AbstractClientPlayerEntity p : mc.world.getPlayers()) {
                if (p == mc.player || p.isInvisible()) continue;
                String name = p.getName().getString();
                if (gangNames.contains(name)) continue;
                float[] at = proj.at(p.getX(), p.getZ());
                if (at == null) continue;
                out.add(new MapOverlay.Pin(at[0], at[1], null, p.getUuid(), name, 0, name, PLAYER, 5, 0.7f));
            }
        }
        return out;
    }

    /** Moves a point onto the rim when it lies outside it (only when {@code pin}). */
    private static float[] edge(float[] at, Projector proj, double wx, double wz, boolean pin, float rim, float cx, float cy) {
        if (!pin) return at;
        if (at == null) return null;
        float dx = at[0] - cx, dy = at[1] - cy;
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        if (d <= rim || d == 0) return at;
        return new float[]{cx + dx * rim / d, cy + dy * rim / d};
    }
}
