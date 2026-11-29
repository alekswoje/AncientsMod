package com.aleks.ancientsmod.client.map;

import com.aleks.ancientsmod.AncientsMod;
import com.aleks.ancientsmod.client.FeatureToggles;
import com.aleks.ancientsmod.client.gangping.GangPing;
import com.aleks.ancientsmod.client.gangping.GangPingManager;
import com.aleks.ancientsmod.client.hud.ExpeditionMapState;
import com.aleks.ancientsmod.client.hud.ExpeditionMinimapHud.Raster;
import com.aleks.ancientsmod.client.hud.HudElement;
import com.aleks.ancientsmod.client.hud.HudPositions;
import com.aleks.ancientsmod.client.hud.HudSettings;
import com.aleks.ancientsmod.client.hud.HudStyle;
import com.aleks.ancientsmod.client.hud.WidgetSettingsScreen;
import com.aleks.ancientsmod.net.Protocol;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

/**
 * The bundled minimap: a round map of the world around you, painted from the map the server sent
 * (preloaded, nothing to explore) or, underground and in worlds without one, from a live slice at your
 * height. Shows you, nearby players, gang members anywhere in the world, mines, warps, NPCs, live
 * events and your waypoint (pinned to the rim when it is off the map). Hidden while the Expedition
 * minimap is up. Drawn on the CPU into one texture like the Expedition map, redrawn only when
 * something moved.
 */
public final class WorldMinimapHud extends HudElement {
    public static final WorldMinimapHud INSTANCE = new WorldMinimapHud();

    public static final String KEY_SIZE = "size";
    public static final String KEY_ZOOM = "zoom";
    public static final String KEY_ROTATE = "rotate";
    public static final String KEY_PLAYERS = "players";
    public static final String KEY_PLACES = "places";
    private static final int DEFAULT_SIZE = 120;
    /** Blocks per GUI pixel at zoom 100. */
    private static final float BASE_BLOCKS_PER_PX = 1.0f;
    private static final int MAX_RES = 384;
    private static final Identifier TEXTURE = Identifier.of("ancientsmod", "dynamic/world_minimap");

    // Christmas frame
    static final int GOLD = 0xFFE2B048;
    static final int GOLD_DARK = 0xFF8C6420;
    static final int CRIMSON = 0xFFB3202A;
    static final int PINE = 0xFF1F5A34;
    static final int SNOW = 0xFFF7F5F0;
    static final int DARK = 0xFF120E0B;
    static final int BG = 0xFF1B2620;

    static final int MINE = 0xFFE7C15A, WARP = 0xFF7FD3FF, NPC = 0xFFFFE08A, GANG = 0xFF6BE36B, PLAYER = 0xFFFFFFFF;

    private NativeImageBackedTexture texture;
    private int textureRes;
    private Raster raster;
    private double lastX = Double.NaN, lastZ, lastYaw;
    private int lastRev, lastSettings, lastMarkers;

    private WorldMinimapHud() {}

    @Override public String id() { return "world_minimap"; }
    @Override public String displayName() { return "Minimap"; }

    @Override public boolean isVisible() {
        if (!FeatureToggles.isWorldMinimapEnabled()) return false;
        return ExpeditionMapState.layout() != null || WorldMapStore.world() != null;
    }
    @Override public String editorPlaceholder() { return "Minimap"; }
    @Override public int width() { return size(); }
    @Override public int height() { return size(); }
    @Override public int defaultX(int screenWidth) { return screenWidth - size() - 5; }
    @Override public int defaultY(int screenHeight) { return 5; }

    public int size() { return Math.max(60, Math.min(240, HudSettings.getInt(id(), KEY_SIZE, DEFAULT_SIZE))); }
    boolean rotates() { return HudSettings.getBoolean(id(), KEY_ROTATE, false); }
    boolean showPlayers() { return HudSettings.getBoolean(id(), KEY_PLAYERS, true); }
    boolean showPlaces() { return HudSettings.getBoolean(id(), KEY_PLACES, true); }

    public float blocksPerPx() {
        int pct = Math.max(25, Math.min(400, HudSettings.getInt(id(), KEY_ZOOM, 100)));
        return BASE_BLOCKS_PER_PX * 100f / pct;
    }

    @Override public Screen openSettings(Screen parent) {
        return new WidgetSettingsScreen(parent, this) {
            @Override protected void addRows() {
                addToggle("Show the minimap", FeatureToggles::isWorldMinimapEnabled, FeatureToggles::setWorldMinimap);
                addSlider("Size (px)", 60, 240, WorldMinimapHud.this::size, v -> HudSettings.setInt(id(), KEY_SIZE, v));
                addSlider("Zoom %", 25, 400, () -> HudSettings.getInt(id(), KEY_ZOOM, 100), v -> HudSettings.setInt(id(), KEY_ZOOM, v));
                addToggle("Turn with me", WorldMinimapHud.this::rotates, v -> HudSettings.setBoolean(id(), KEY_ROTATE, v));
                addToggle("Show players", WorldMinimapHud.this::showPlayers, v -> HudSettings.setBoolean(id(), KEY_PLAYERS, v));
                addToggle("Show mines, warps and NPCs", WorldMinimapHud.this::showPlaces, v -> HudSettings.setBoolean(id(), KEY_PLACES, v));
                addSlider("Background opacity %", 0, 100,
                        () -> HudSettings.getInt(id(), HudStyle.KEY_BG_OPACITY, HudStyle.DEFAULT_OPACITY),
                        v -> HudSettings.setInt(id(), HudStyle.KEY_BG_OPACITY, v));
            }
        };
    }

    public void release() {
        lastX = Double.NaN;
        if (texture == null) return;
        texture = null;
        textureRes = 0;
        raster = null;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null) mc.getTextureManager().destroyTexture(TEXTURE);
    }

    @Override public void render(DrawContext ctx, TextRenderer fr, float tickDelta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) return;
        if (ExpeditionMapState.layout() != null) {
            // in a run the same HUD slot shows the Expedition map (same size, zoom and place)
            com.aleks.ancientsmod.client.hud.ExpeditionMinimapHud.INSTANCE.render(ctx, fr, tickDelta);
            return;
        }
        WorldMapStore.pump();
        int s = size();
        float pxPerGui = (float) mc.getWindow().getScaleFactor() * HudPositions.getScale(this);
        int res = Math.max(32, Math.min(MAX_RES, Math.round(s * Math.max(1f, pxPerGui))));
        float k = res / (float) s;

        PlayerEntity player = mc.player;
        double px = 0, pz = 0, yaw = 180;
        if (player != null) {
            Vec3d pos = player.getLerpedPos(tickDelta);
            px = pos.x;
            pz = pos.z;
            yaw = player.getYaw(tickDelta);
        }
        boolean rot = rotates();
        int settings = s * 31 + HudSettings.getInt(id(), KEY_ZOOM, 100) * 7 + HudStyle.bgOpacity(id())
                + (rot ? 1 : 0) * 13 + (showPlayers() ? 1 : 0) * 17 + (showPlaces() ? 1 : 0) * 19;
        int rev = WorldMapStore.revision() * 7 + CaveSlice.revision() * 3 + (CaveSlice.active() ? 1 : 0);
        int markerHash = markerHash(mc);
        if (!ensureTexture(mc, res)) return;
        boolean moved = Double.isNaN(lastX) || Math.abs(px - lastX) > 0.05 || Math.abs(pz - lastZ) > 0.05
                || (rot && Math.abs(yaw - lastYaw) > 0.1) || (!rot && Math.abs(yaw - lastYaw) > 2);
        if (moved || rev != lastRev || settings != lastSettings || markerHash != lastMarkers) {
            lastX = px; lastZ = pz; lastYaw = yaw;
            lastRev = rev; lastSettings = settings; lastMarkers = markerHash;
            paint(mc, px, pz, yaw, rot, s, k);
            upload();
        }
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, TEXTURE, 0, 0, 0f, 0f, s, s, res, res, res, res);

        // North letter on the rim, and the waypoint's distance under the map.
        double theta = rot ? Math.toRadians(180.0 - yaw) : 0;
        float rN = s / 2f - 5.5f;
        float nx = s / 2f + (float) Math.sin(theta) * rN, ny = s / 2f - (float) Math.cos(theta) * rN;
        ctx.drawText(fr, "N", Math.round(nx - fr.getWidth("N") / 2f), Math.round(ny - 3.5f), SNOW, false);
        Waypoints.Waypoint wp = Waypoints.active();
        if (wp != null && player != null) {
            int dist = (int) Math.round(Math.hypot(wp.x() + 0.5 - px, wp.z() + 0.5 - pz));
            String label = dist + "m";
            ctx.drawText(fr, label, (s - fr.getWidth(label)) / 2, s - 13, GOLD, true);
        }
        if (WorldMapStore.downloading() > 0 && !CaveSlice.active()) {
            String label = "Loading map";
            ctx.drawText(fr, label, (s - fr.getWidth(label)) / 2, s / 2 + 12, 0xFFD8D0C0, true);
        }
    }

    private int markerHash(MinecraftClient mc) {
        int h = WorldMapStore.markers().hashCode() * 31 + GangPingManager.snapshot().size();
        Waypoints.Waypoint wp = Waypoints.active();
        if (wp != null) h = h * 31 + wp.hashCode();
        if (mc.world != null && showPlayers()) {
            for (AbstractClientPlayerEntity p : mc.world.getPlayers()) {
                if (p == mc.player) continue;
                h = h * 31 + p.getBlockX() * 7 + p.getBlockZ();
            }
        }
        return h;
    }

    private boolean ensureTexture(MinecraftClient mc, int res) {
        if (texture != null && textureRes == res) return true;
        release();
        try {
            NativeImage image = new NativeImage(NativeImage.Format.RGBA, res, res, false);
            texture = new NativeImageBackedTexture(() -> "ancientsmod world minimap", image);
            mc.getTextureManager().registerTexture(TEXTURE, texture);
            textureRes = res;
            raster = new Raster(res);
            return true;
        } catch (Throwable t) {
            texture = null;
            AncientsMod.LOGGER.warn("[WorldMap] texture create failed: {}", t.toString());
            return false;
        }
    }

    private void upload() {
        NativeImage image = texture.getImage();
        if (image == null) return;
        for (int y = 0; y < raster.n; y++)
            for (int x = 0; x < raster.n; x++) image.setColorArgb(x, y, raster.argb(y * raster.n + x));
        texture.upload();
    }

    private void paint(MinecraftClient mc, double px, double pz, double yaw, boolean rot, int s, float k) {
        Raster r = raster;
        r.clear();
        int n = r.n;
        float c = n / 2f;
        float rad = c - 0.5f;
        float zoom = blocksPerPx() / k;   // blocks per real px
        double theta = rot ? Math.toRadians(180.0 - yaw) : 0;
        float cos = (float) Math.cos(theta), sin = (float) Math.sin(theta);
        float bgAlpha = 0.55f + 0.4f * HudStyle.bgOpacity(id()) / 100f;
        boolean slice = CaveSlice.active();

        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                float dx = i + 0.5f - c, dy = j + 0.5f - c;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                if (dist > rad + 1) continue;
                int idx = j * n + i;
                r.blend(idx, BG, bgAlpha);
                double wx = px + zoom * (cos * dx + sin * dy);
                double wz = pz + zoom * (-sin * dx + cos * dy);
                int bx = (int) Math.floor(wx), bz = (int) Math.floor(wz);
                int col = slice ? CaveSlice.color(bx, bz) : 0;
                if (col == 0) col = slice && !WorldMapStore.isRoofed() ? 0 : WorldMapStore.color(bx, bz);
                if (col != 0) r.blend(idx, col, 0.96f);
                float edge = smooth(0.7f, 1.0f, dist / rad);
                r.darken(idx, edge * 0.35f);
            }
        }

        // places
        if (showPlaces()) {
            for (WorldMapStore.Poi p : WorldMapStore.pois()) {
                float[] at = toLocal(p.x() + 0.5, p.z() + 0.5, px, pz, zoom, cos, sin);
                if (Math.hypot(at[0], at[1]) > rad - 4 * k) continue;
                MapIcons.poi(r, c + at[0], c + at[1], k, p.kind());
            }
        }
        // live events: server markers and the pings the mod already gets (meteors, tears, rushes)
        String world = WorldMapStore.world();
        for (GangPing g : GangPingManager.snapshot()) {
            if (world != null && g.worldName != null && !g.worldName.isEmpty() && !matchesWorld(g.worldName, world)) continue;
            float[] at = toLocal(g.x, g.z, px, pz, zoom, cos, sin);
            pin(at, rad - 5 * k);
            MapIcons.event(r, c + at[0], c + at[1], k, 0xFF000000 | g.colorRgb);
        }
        for (WorldMapStore.Marker m : WorldMapStore.markers()) {
            float[] at = toLocal(m.x() + 0.5, m.z() + 0.5, px, pz, zoom, cos, sin);
            if (m.kind() == Protocol.WORLDMAP_MARKER_EVENT) {
                pin(at, rad - 5 * k);
                MapIcons.event(r, c + at[0], c + at[1], k, 0xFF000000 | m.rgb());
            } else if (showPlayers()) {
                if (Math.hypot(at[0], at[1]) > rad - 3 * k) pin(at, rad - 3 * k);
                MapIcons.dot(r, c + at[0], c + at[1], k, GANG, 2.2f);
            }
        }
        if (showPlayers() && mc.world != null) {
            for (AbstractClientPlayerEntity p : mc.world.getPlayers()) {
                if (p == mc.player || p.isInvisible()) continue;
                float[] at = toLocal(p.getX(), p.getZ(), px, pz, zoom, cos, sin);
                if (Math.hypot(at[0], at[1]) > rad - 3 * k) continue;
                MapIcons.dot(r, c + at[0], c + at[1], k, PLAYER, 1.8f);
            }
        }
        Waypoints.Waypoint wp = Waypoints.active();
        if (wp != null) {
            float[] at = toLocal(wp.x() + 0.5, wp.z() + 0.5, px, pz, zoom, cos, sin);
            boolean off = pin(at, rad - 6 * k);
            MapIcons.flag(r, c + at[0], c + at[1], k, off);
        }
        // you
        float heading = rot ? 0f : (float) Math.toRadians(yaw + 180.0);
        MapIcons.arrow(r, c, c, k, heading);

        // Christmas frame: dark groove, gold band, candy-cane ring, holly at north
        r.ring(c, c, rad - 3.2f * k, 0.8f * k, DARK, 0.5f);
        r.ring(c, c, rad - 1.4f * k, 2.6f * k, GOLD_DARK, 0.95f);
        candyCane(r, c, rad - 1.4f * k, 1.8f * k);
        float rN = c - 5.5f * k;
        float hx = c + sin * rN, hy = c - cos * rN;
        r.disc(hx, hy, 4.6f * k, PINE, 0.95f);
        r.ring(hx, hy, 4.6f * k, 0.8f * k, GOLD, 0.9f);
        r.disc(hx - 3.6f * k, hy + 3.2f * k, 1.1f * k, CRIMSON, 1f);
        r.disc(hx + 3.6f * k, hy + 3.2f * k, 1.1f * k, CRIMSON, 1f);
        r.mask(c, c, rad);
    }

    /** Red and white stripes around the ring. */
    private static void candyCane(Raster r, float c, float rad, float width) {
        int n = r.n;
        float out = rad + width / 2 + 1, in = rad - width / 2 - 1;
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            float dx = x + 0.5f - c, dy = y + 0.5f - c;
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            if (d < in || d > out) continue;
            float cov = Math.max(0, Math.min(1, width / 2 + 0.5f - Math.abs(d - rad)));
            if (cov <= 0) continue;
            double ang = Math.atan2(dy, dx) + (d - rad) * 0.15;
            boolean red = ((int) Math.floor((ang + Math.PI) / (Math.PI / 18))) % 2 == 0;
            r.blend(y * n + x, red ? CRIMSON : SNOW, cov);
        }
    }

    /** Ping world names may carry a backend prefix; compare on the bare world name. */
    static boolean matchesWorld(String pingWorld, String world) {
        return pingWorld.equals(world) || pingWorld.endsWith(":" + world) || pingWorld.endsWith("/" + world);
    }

    /** Clamps a local point onto a circle; true if it had to move. */
    static boolean pin(float[] at, float max) {
        float d = (float) Math.hypot(at[0], at[1]);
        if (d <= max) return false;
        at[0] *= max / d;
        at[1] *= max / d;
        return true;
    }

    static float[] toLocal(double wx, double wz, double px, double pz, float zoom, float cos, float sin) {
        float dx = (float) ((wx - px) / zoom), dz = (float) ((wz - pz) / zoom);
        return new float[]{cos * dx - sin * dz, sin * dx + cos * dz};
    }

    private static float smooth(float e0, float e1, float x) {
        float t = Math.max(0, Math.min(1, (x - e0) / (e1 - e0)));
        return t * t * (3 - 2 * t);
    }
}
