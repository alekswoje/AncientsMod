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
    private static final int DEFAULT_SIZE = 150;
    /** Blocks per GUI pixel at zoom 100: far out on the surface, close underground so the slice fills it. */
    private static final float BASE_BLOCKS_PER_PX = 10.0f;
    private static final float CAVE_BLOCKS_PER_PX = 1.0f;
    /** Boss Hub and boss arenas are small builds in a void: at the surface zoom they are a few pixels wide. */
    private static final float SMALL_WORLD_BLOCKS_PER_PX = 1.25f;
    public static final String KEY_NAMES = "names";
    private static final int MAX_RES = 384;
    private static final Identifier TEXTURE = Identifier.of("ancientsmod", "dynamic/world_minimap");
    /** Drawn after the icons: your arrow, the waypoint flag and the frame always sit on top. */
    private static final Identifier TEXTURE_TOP = Identifier.of("ancientsmod", "dynamic/world_minimap_top");

    static final int GOLD = 0xFFE2B048;
    static final int FRAME = 0xFF1A1D23;
    static final int TEXT = 0xFFF2F4F7;
    static final int DARK = 0xFF0E1014;
    /** Where nothing is known: the void around a world. */
    static final int BG = 0xFF14171C;
    /** Behind text that sits on the picture or the world. */
    static final int PLATE = 0xB014171C;
    /** The compass points' distance in from the edge, GUI px. */
    private static final float RIM = 5f;

    static final int MINE = 0xFFE7C15A, WARP = 0xFF7FD3FF, NPC = 0xFFFFE08A, GANG = 0xFF6BE36B, PLAYER = 0xFFFFFFFF;

    private NativeImageBackedTexture texture;
    private int textureRes;
    private Raster raster;
    private NativeImageBackedTexture textureTop;
    private Raster rasterTop;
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
    /** The map plus a line for your coordinates under it. */
    @Override public int height() { return size() + FOOT; }
    @Override public int defaultX(int screenWidth) { return screenWidth - size() - 5; }
    @Override public int defaultY(int screenHeight) { return 5; }

    /** The coordinates line under the map. */
    public static final int FOOT = 11;
    /** The size this frame is drawn at when the scoreboard leaves less room, or 0. */
    private int drawSize;
    public void drawAt(int size) { drawSize = size; }

    public int size() { return drawSize > 0 ? drawSize : Math.max(60, Math.min(240, HudSettings.getInt(id(), KEY_SIZE, DEFAULT_SIZE))); }
    boolean rotates() { return HudSettings.getBoolean(id(), KEY_ROTATE, false); }
    boolean showPlayers() { return HudSettings.getBoolean(id(), KEY_PLAYERS, true); }
    boolean showPlaces() { return HudSettings.getBoolean(id(), KEY_PLACES, true); }

    boolean showNames() { return HudSettings.getBoolean(id(), KEY_NAMES, true); }

    /** Worlds that are one small build (the Boss Hub and every boss arena), drawn close up. */
    public static boolean smallWorld() {
        String w = WorldMapStore.world();
        if (w == null) return false;
        int slash = w.lastIndexOf('/');
        if (slash >= 0) w = w.substring(slash + 1);
        return w.startsWith("boss_");
    }

    public float blocksPerPx() {
        int pct = Math.max(25, Math.min(400, HudSettings.getInt(id(), KEY_ZOOM, 100)));
        float base = CaveSlice.closeView() ? CAVE_BLOCKS_PER_PX : smallWorld() ? SMALL_WORLD_BLOCKS_PER_PX : BASE_BLOCKS_PER_PX;
        return base * 100f / pct;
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
                addToggle("Show names", WorldMinimapHud.this::showNames, v -> HudSettings.setBoolean(id(), KEY_NAMES, v));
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
        textureTop = null;
        rasterTop = null;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null) {
            mc.getTextureManager().destroyTexture(TEXTURE);
            mc.getTextureManager().destroyTexture(TEXTURE_TOP);
        }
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
                + (rot ? 1 : 0) * 13 + (showPlayers() ? 1 : 0) * 17 + (showPlaces() ? 1 : 0) * 19
                + Float.floatToIntBits(blocksPerPx());
        int rev = WorldMapStore.revision() * 7 + CaveSlice.revision() * 3 + (CaveSlice.closeView() ? 1 : 0) + (CaveSlice.underground() ? 2 : 0);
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

        // places, events, players: icons, faces and names drawn sharp over the picture
        {
            double th = rot ? Math.toRadians(180.0 - yaw) : 0;
            float cs = (float) Math.cos(th), sn = (float) Math.sin(th);
            float zoomGui = blocksPerPx();
            final double fpx = px, fpz = pz;
            java.util.List<MapOverlay.Pin> pins = MapPins.collect(mc, (wx, wz) -> {
                float[] at = toLocal(wx, wz, fpx, fpz, zoomGui, cs, sn);
                return new float[]{s / 2f + at[0], s / 2f + at[1]};
            }, showPlaces(), showPlayers(), true, s / 2f - 6, s / 2f, s / 2f);
            MapOverlay.draw(ctx, fr, pins, Math.max(7f, Math.min(11f, s / 12f)), showNames() ? 0.5f : 0f,
                    new float[]{s / 2f, s / 2f, s / 2f - 3}, pxPerGui);
        }
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, TEXTURE_TOP, 0, 0, 0f, 0f, s, s, res, res, res, res);

        // N, E, S, W on the rim (they turn with the map when it turns), coordinates under it.
        double theta = rot ? Math.toRadians(180.0 - yaw) : 0;
        float rN = s / 2f - RIM;
        String[] dirs = {"N", "E", "S", "W"};
        for (int d = 0; d < 4; d++) {
            double a = theta + d * Math.PI / 2;
            float lx = s / 2f + (float) Math.sin(a) * rN, ly = s / 2f - (float) Math.cos(a) * rN;
            // glyphs are 5 x 7 in a 6 px advance: centre the ink, not the advance
            ctx.getMatrices().pushMatrix();
            ctx.getMatrices().translate(lx - (fr.getWidth(dirs[d]) - 1) / 2f, ly - 3.5f);
            ctx.drawText(fr, dirs[d], 0, 0, d == 0 ? GOLD : TEXT, false);
            ctx.getMatrices().popMatrix();
        }
        if (player != null) {
            String xyz = player.getBlockX() + ", " + player.getBlockY() + ", " + player.getBlockZ();
            int tw = fr.getWidth(xyz);
            int tx = (s - tw) / 2;
            ctx.fill(tx - 3, s + 1, tx + tw + 2, s + 11, PLATE);
            ctx.drawText(fr, xyz, tx, s + 2, TEXT, false);
        }
        Waypoints.Waypoint wp = Waypoints.active();
        if (wp != null && player != null) {
            int dist = (int) Math.round(Math.hypot(wp.x() + 0.5 - px, wp.z() + 0.5 - pz));
            String label = dist + "m";
            ctx.drawText(fr, label, (s - fr.getWidth(label)) / 2, s - 13, GOLD, true);
        }
        if (WorldMapStore.downloading() > 0 && !CaveSlice.closeView()) {
            String label = "Loading map";
            ctx.drawText(fr, label, (s - fr.getWidth(label)) / 2, s / 2 + 12, TEXT, true);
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
            textureTop = new NativeImageBackedTexture(() -> "ancientsmod world minimap top",
                    new NativeImage(NativeImage.Format.RGBA, res, res, false));
            mc.getTextureManager().registerTexture(TEXTURE_TOP, textureTop);
            rasterTop = new Raster(res);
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
        NativeImage top = textureTop.getImage();
        if (top == null) return;
        for (int y = 0; y < rasterTop.n; y++)
            for (int x = 0; x < rasterTop.n; x++) top.setColorArgb(x, y, rasterTop.argb(y * rasterTop.n + x));
        textureTop.upload();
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
        boolean slice = CaveSlice.closeView();
        boolean under = !slice && CaveSlice.underground();

        WorldMapStore.Sampler map = new WorldMapStore.Sampler(zoom);
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                float dx = i + 0.5f - c, dy = j + 0.5f - c;
                if (dx * dx + dy * dy > (rad + 1) * (rad + 1)) continue;
                int idx = j * n + i;
                double wx = px + zoom * (cos * dx + sin * dy);
                double wz = pz + zoom * (-sin * dx + cos * dy);
                int col = slice || under ? CaveSlice.color((int) Math.floor(wx), (int) Math.floor(wz)) : 0;
                if (col == 0 && !slice) {
                    col = map.at(wx, wz);
                    // underground, the surface above you is a dimmer guide around the slice
                    if (col != 0 && under) col = 0xFF000000 | MapPainter.scale(col & 0xFFFFFF, 0.72f);
                }
                if (col != 0) r.blend(idx, col, 1f);
                else r.blend(idx, BG, bgAlpha);
            }
        }

        r.mask(c, c, rad);

        // top layer (drawn after the icons): waypoint, you, the frame
        r = rasterTop;
        r.clear();
        Waypoints.Waypoint wp = Waypoints.active();
        if (wp != null) {
            float[] at = toLocal(wp.x() + 0.5, wp.z() + 0.5, px, pz, zoom, cos, sin);
            boolean off = pin(at, rad - 6 * k);
            MapIcons.flag(r, c + at[0], c + at[1], k, off);
        }
        // you
        float heading = rot ? 0f : (float) Math.toRadians(yaw + 180.0);
        MapIcons.arrow(r, c, c, k, heading);

        // a plain dark ring with a thin gold line, and a small plate for each compass point
        r.ring(c, c, rad - 1.5f * k, 3f * k, FRAME, 1f);
        r.ring(c, c, rad - 2.9f * k, 0.5f * k, GOLD, 0.75f);
        float rN = c - RIM * k;
        for (int d = 0; d < 4; d++) {
            double a = theta + d * Math.PI / 2;
            float hx = c + (float) Math.sin(a) * rN, hy = c - (float) Math.cos(a) * rN;
            r.disc(hx, hy, 5f * k, FRAME, 1f);
            if (d == 0) r.ring(hx, hy, 4.6f * k, 0.5f * k, GOLD, 0.75f);
        }
        r.mask(c, c, rad);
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

}
