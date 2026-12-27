package com.aleks.ancientsmod.client.map;

import com.aleks.ancientsmod.AncientsMod;
import com.aleks.ancientsmod.client.FeatureToggles;
import com.aleks.ancientsmod.client.hud.ExpeditionMapState;
import com.aleks.ancientsmod.client.hud.ExpeditionMinimapHud.Raster;
import com.aleks.ancientsmod.client.hud.HudElement;
import com.aleks.ancientsmod.client.hud.HudPositions;
import com.aleks.ancientsmod.client.hud.HudSettings;
import com.aleks.ancientsmod.client.hud.HudStyle;
import com.aleks.ancientsmod.client.hud.WidgetSettingsScreen;
import com.aleks.ancientsmod.net.Protocol;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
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
 * minimap is up.
 *
 * <p>Moving and turning paint next to nothing: the ground is a {@link SlidingPicture} the graphics card
 * slides and turns, the slice underground is a texture with one texel a block, and the frame, arrow and
 * flag are painted once per size. Never repaint the whole picture from the player's position: that cost
 * 4 to 9 ms a frame (v6.0.0 to v6.0.2).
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
    private static final Identifier TEXTURE_SLICE = Identifier.of("ancientsmod", "dynamic/world_minimap_slice");
    /** Drawn after the icons: your arrow, the waypoint flag and the frame always sit on top. */
    private static final Identifier TEXTURE_FRAME = Identifier.of("ancientsmod", "dynamic/world_minimap_frame");
    private static final Identifier TEXTURE_SPRITES = Identifier.of("ancientsmod", "dynamic/world_minimap_sprites");
    /** The slice's texture has an empty texel all around, so past its edge the ground shows. */
    private static final int SLICE_SIDE = CaveSlice.RADIUS * 2 + 3;
    private static final int ARROW = 0, FLAG = 1, FLAG_OFF = 2, POINT = 3, POINT_NORTH = 4, SPRITES = 5;
    /** GUI px one sprite's cell covers. */
    private static final int SPRITE_BOX = 16;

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

    private NativeImageBackedTexture texture, textureSlice, textureFrame, textureSprites;
    private SlidingPicture picture;
    private int textureRes, textureSize;
    /** GUI px one sprite cell is drawn at: {@link #SPRITE_BOX} rounded to whole pixels. */
    private float spriteSize;
    private String lastWorld;
    private int lastRev, lastLook, lastSliceRev;
    private int sliceX, sliceZ;
    private boolean sliceThere;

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
        if (texture == null) return;
        texture = textureSlice = textureFrame = textureSprites = null;
        picture = null;
        textureRes = 0;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null) {
            for (Identifier id : new Identifier[]{TEXTURE, TEXTURE_SLICE, TEXTURE_FRAME, TEXTURE_SPRITES})
                mc.getTextureManager().destroyTexture(id);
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
        if (!ensureTextures(mc, res, s, k)) return;
        double theta = rot ? Math.toRadians(180.0 - yaw) : 0;
        float cos = (float) Math.cos(theta), sin = (float) Math.sin(theta);
        float zoomGui = blocksPerPx();
        float c = s / 2f;
        updateGround(px, pz, zoomGui / k);
        updateSlice();

        // the disc ends under the middle of the dark ring, which hides its edge
        float rad = c - 1.5f;
        boolean smooth = WorldMapStore.Sampler.cellFor(zoomGui / k) > 1;
        boolean snap = !smooth && !rot;
        MapQuads.disc(ctx, texture, smooth, true, c, rad,
                snap ? picture.snappedCoord(px, res) : picture.coord(px),
                snap ? picture.snappedCoord(pz, res) : picture.coord(pz), k / picture.n, cos, sin);
        if (sliceThere && (CaveSlice.closeView() || CaveSlice.underground())) {
            MapQuads.disc(ctx, textureSlice, false, false, c, rad,
                    (float) ((px - sliceX) / SLICE_SIDE), (float) ((pz - sliceZ) / SLICE_SIDE), zoomGui / SLICE_SIDE, cos, sin);
        }

        // places, events, players: icons, faces and names drawn sharp over the picture
        {
            final double fpx = px, fpz = pz;
            java.util.List<MapOverlay.Pin> pins = MapPins.collect(mc, (wx, wz) -> {
                float[] at = toLocal(wx, wz, fpx, fpz, zoomGui, cos, sin);
                return new float[]{s / 2f + at[0], s / 2f + at[1]};
            }, showPlaces(), showPlayers(), true, s / 2f - 6, s / 2f, s / 2f);
            MapOverlay.draw(ctx, fr, pins, Math.max(7f, Math.min(11f, s / 12f)), showNames() ? 0.5f : 0f,
                    new float[]{s / 2f, s / 2f, s / 2f - 3}, pxPerGui);
        }
        Waypoints.Waypoint wp = Waypoints.active();
        if (wp != null) {
            float[] at = toLocal(wp.x() + 0.5, wp.z() + 0.5, px, pz, zoomGui, cos, sin);
            boolean off = pin(at, c - 0.5f / k - 6);
            MapQuads.sprite(ctx, textureSprites, off ? FLAG_OFF : FLAG, SPRITES, c + at[0], c + at[1], spriteSize, 0f);
        }
        MapQuads.sprite(ctx, textureSprites, ARROW, SPRITES, c, c, spriteSize, rot ? 0f : (float) Math.toRadians(yaw + 180.0));
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, TEXTURE_FRAME, 0, 0, 0f, 0f, s, s, res, res, res, res);

        // N, E, S, W on the rim (they turn with the map when it turns), coordinates under it.
        float rN = s / 2f - RIM;
        String[] dirs = {"N", "E", "S", "W"};
        for (int d = 0; d < 4; d++) {
            double a = theta + d * Math.PI / 2;
            float lx = s / 2f + (float) Math.sin(a) * rN, ly = s / 2f - (float) Math.cos(a) * rN;
            MapQuads.sprite(ctx, textureSprites, d == 0 ? POINT_NORTH : POINT, SPRITES, lx, ly, spriteSize, 0f);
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

    /** Paints the ground that came into view, and repaints it over a few frames when its data changed. */
    private void updateGround(double px, double pz, float zoom) {
        boolean under = !CaveSlice.closeView() && CaveSlice.underground();
        int bg = (Math.round((0.55f + 0.4f * HudStyle.bgOpacity(id()) / 100f) * 255) << 24) | (BG & 0xFFFFFF);
        int look = bg * 2 + (under ? 1 : 0);
        int rev = WorldMapStore.revision();
        String world = WorldMapStore.world();
        if (!java.util.Objects.equals(world, lastWorld)) picture.invalidate();
        else if (rev != lastRev || look != lastLook) picture.refresh();
        lastWorld = world;
        lastRev = rev;
        lastLook = look;
        NativeImage image = texture.getImage();
        if (image == null) return;
        picture.update(px, pz, zoom, ground(zoom, under, bg), new SlidingPicture.Target() {
            @Override public void set(int x, int y, int argb) { image.setColorArgb(x, y, argb); }
            @Override public void dirty(int x, int y, int w, int h) {
                RenderSystem.getDevice().createCommandEncoder()
                        .writeToTexture(texture.getGlTexture(), image, 0, 0, x, y, w, h, x, y);
            }
        });
    }

    /** The surface map; underground it is a dimmer guide around the slice. */
    static SlidingPicture.Source ground(float zoom, boolean under, int bg) {
        WorldMapStore.Sampler map = new WorldMapStore.Sampler(zoom);
        return (wx, wz) -> {
            int col = map.at(wx, wz);
            if (col == 0) return bg;
            return under ? 0xFF000000 | MapPainter.scale(col & 0xFFFFFF, 0.72f) : col;
        };
    }

    private void updateSlice() {
        int rev = CaveSlice.revision();
        if (rev == lastSliceRev) return;
        lastSliceRev = rev;
        sliceThere = CaveSlice.built();
        NativeImage image = textureSlice.getImage();
        if (!sliceThere || image == null) return;
        // block position of the texture's corner
        sliceX = CaveSlice.originX() - CaveSlice.RADIUS - 1;
        sliceZ = CaveSlice.originZ() - CaveSlice.RADIUS - 1;
        for (int z = 0; z < SLICE_SIDE; z++)
            for (int x = 0; x < SLICE_SIDE; x++) image.setColorArgb(x, z, CaveSlice.color(sliceX + x, sliceZ + z));
        textureSlice.upload();
    }

    private boolean ensureTextures(MinecraftClient mc, int res, int s, float k) {
        if (texture != null && textureRes == res && textureSize == s) return true;
        release();
        try {
            picture = new SlidingPicture((res + 1) / 2);
            texture = register(mc, TEXTURE, picture.n, picture.n);
            textureSlice = register(mc, TEXTURE_SLICE, SLICE_SIDE, SLICE_SIDE);
            textureFrame = register(mc, TEXTURE_FRAME, res, res);
            copy(paintFrame(res, k), textureFrame, 0);
            textureFrame.upload();
            // whole pixels, odd or even like the map, so a sprite in the middle sits on the pixel grid
            int cell = Math.round(SPRITE_BOX * k);
            if ((cell & 1) != (res & 1)) cell++;
            spriteSize = cell / k;
            // painted at twice the size: they turn and move by less than a pixel
            int side = cell * 2;
            textureSprites = register(mc, TEXTURE_SPRITES, side * SPRITES, side);
            for (int i = 0; i < SPRITES; i++) copy(paintSprite(i, side, k * 2), textureSprites, i * side);
            textureSprites.upload();
            textureRes = res;
            textureSize = s;
            lastWorld = null;
            lastSliceRev = CaveSlice.revision() - 1;
            return true;
        } catch (Throwable t) {
            release();
            AncientsMod.LOGGER.warn("[WorldMap] texture create failed: {}", t.toString());
            return false;
        }
    }

    private static NativeImageBackedTexture register(MinecraftClient mc, Identifier id, int w, int h) {
        NativeImageBackedTexture t = new NativeImageBackedTexture(id::toString, new NativeImage(NativeImage.Format.RGBA, w, h, true));
        mc.getTextureManager().registerTexture(id, t);
        return t;
    }

    private static void copy(Raster from, NativeImageBackedTexture to, int x0) {
        NativeImage image = to.getImage();
        if (image == null) return;
        for (int y = 0; y < from.n; y++)
            for (int x = 0; x < from.n; x++) image.setColorArgb(x0 + x, y, from.argb(y * from.n + x));
    }

    /** A plain dark ring with a thin gold line. */
    static Raster paintFrame(int res, float k) {
        Raster r = new Raster(res);
        float c = res / 2f, rad = c - 0.5f;
        r.ring(c, c, rad - 1.5f * k, 3f * k, FRAME, 1f);
        r.ring(c, c, rad - 2.9f * k, 0.5f * k, GOLD, 0.75f);
        r.mask(c, c, rad);
        return r;
    }

    /** You, the waypoint (on the map, on the rim) and the small plate behind each compass point. */
    static Raster paintSprite(int kind, int side, float k) {
        Raster r = new Raster(side);
        float c = side / 2f;
        switch (kind) {
            case ARROW -> MapIcons.arrow(r, c, c, k, 0f);
            case FLAG, FLAG_OFF -> MapIcons.flag(r, c, c, k, kind == FLAG_OFF);
            default -> {
                r.disc(c, c, 5f * k, FRAME, 1f);
                if (kind == POINT_NORTH) r.ring(c, c, 4.6f * k, 0.5f * k, GOLD, 0.75f);
            }
        }
        return r;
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
