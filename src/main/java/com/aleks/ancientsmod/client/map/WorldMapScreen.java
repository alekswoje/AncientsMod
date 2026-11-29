package com.aleks.ancientsmod.client.map;

import com.aleks.ancientsmod.client.gangping.GangPing;
import com.aleks.ancientsmod.client.gangping.GangPingManager;
import com.aleks.ancientsmod.net.Protocol;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;

/**
 * The full-screen world map (default key J). Drag to move, scroll to zoom, click anywhere to set your
 * waypoint (clicking a mine, warp or NPC names it after the place), right click to clear it, Space to
 * centre on yourself. Underground the live slice around you is laid over the map.
 */
public final class WorldMapScreen extends Screen {
    private static final float MIN_BPP = 0.125f, MAX_BPP = 16f;
    private static final int MAX_TEXTURES = 48;
    private static final int FRAME = WorldMinimapHud.GOLD_DARK;

    private double camX, camZ;
    private float bpp = 1f;   // blocks per GUI px
    private double pressX, pressY;
    private boolean dragging;
    private String hoverLabel;

    private record RegionTex(Identifier id, NativeImageBackedTexture tex, long hash) {}
    private final LinkedHashMap<Long, RegionTex> textures = new LinkedHashMap<>(64, 0.75f, true);
    private NativeImageBackedTexture sliceTex;
    private Identifier sliceId;
    private int sliceRev = -1;
    private int sliceX, sliceZ;

    public WorldMapScreen() {
        super(Text.literal("World Map"));
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player != null) {
            camX = mc.player.getX();
            camZ = mc.player.getZ();
        }
    }

    @Override public boolean shouldPause() { return false; }

    @Override public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {}

    private double toWorldX(double mx) { return camX + (mx - width / 2.0) * bpp; }
    private double toWorldZ(double my) { return camZ + (my - height / 2.0) * bpp; }
    private float toScreenX(double wx) { return (float) (width / 2.0 + (wx - camX) / bpp); }
    private float toScreenY(double wz) { return (float) (height / 2.0 + (wz - camZ) / bpp); }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        WorldMapStore.pump();
        ctx.fill(0, 0, width, height, 0xFF141B17);

        // paper grid under the map
        int step = Math.max(8, Math.round(128 / bpp));
        int gx0 = (int) Math.floorMod(Math.round(toScreenX(0)), step), gy0 = (int) Math.floorMod(Math.round(toScreenY(0)), step);
        for (int x = gx0; x < width; x += step) ctx.fill(x, 0, x + 1, height, 0x14FFFFFF);
        for (int y = gy0; y < height; y += step) ctx.fill(0, y, width, y + 1, 0x14FFFFFF);

        // regions
        double wx0 = toWorldX(0), wz0 = toWorldZ(0), wx1 = toWorldX(width), wz1 = toWorldZ(height);
        int rx0 = (int) Math.floor(wx0 / 512), rz0 = (int) Math.floor(wz0 / 512);
        int rx1 = (int) Math.floor(wx1 / 512), rz1 = (int) Math.floor(wz1 / 512);
        for (int rz = rz0; rz <= rz1; rz++) for (int rx = rx0; rx <= rx1; rx++) {
            RegionTex t = texture(mc, rx, rz);
            if (t == null) continue;
            drawScaled(ctx, t.id(), rx * 512, rz * 512, 512);
        }
        // live slice underground
        if (CaveSlice.active() && mc.player != null) {
            updateSlice(mc);
            if (sliceId != null) {
                int side = CaveSlice.RADIUS * 2 + 1;
                drawScaled(ctx, sliceId, sliceX - CaveSlice.RADIUS, sliceZ - CaveSlice.RADIUS, side);
                float sx = toScreenX(sliceX - CaveSlice.RADIUS), sy = toScreenY(sliceZ - CaveSlice.RADIUS);
                float sw = side / bpp;
                outline(ctx, Math.round(sx), Math.round(sy), Math.round(sx + sw), Math.round(sy + sw), 0x88E2B048);
            }
        }

        hoverLabel = null;
        // places
        for (WorldMapStore.Poi p : WorldMapStore.pois()) {
            float x = toScreenX(p.x() + 0.5), y = toScreenY(p.z() + 0.5);
            if (x < -10 || y < -10 || x > width + 10 || y > height + 10) continue;
            int col = switch (p.kind()) {
                case Protocol.WORLDMAP_POI_MINE -> WorldMinimapHud.MINE;
                case Protocol.WORLDMAP_POI_WARP -> WorldMinimapHud.WARP;
                default -> WorldMinimapHud.NPC;
            };
            marker(ctx, x, y, col, p.kind() == Protocol.WORLDMAP_POI_MINE ? 3 : 2);
            boolean hover = Math.abs(mouseX - x) <= 5 && Math.abs(mouseY - y) <= 5;
            if (hover) hoverLabel = p.label();
            if (bpp <= 2f || p.kind() == Protocol.WORLDMAP_POI_MINE) label(ctx, p.label(), x, y + 5, col);
        }
        // events
        String world = WorldMapStore.world();
        for (GangPing g : GangPingManager.snapshot()) {
            if (world != null && g.worldName != null && !g.worldName.isEmpty() && !WorldMinimapHud.matchesWorld(g.worldName, world)) continue;
            float x = toScreenX(g.x), y = toScreenY(g.z);
            star(ctx, x, y, 0xFF000000 | g.colorRgb);
            if (Math.abs(mouseX - x) <= 5 && Math.abs(mouseY - y) <= 5) hoverLabel = g.senderName;
        }
        for (WorldMapStore.Marker m : WorldMapStore.markers()) {
            float x = toScreenX(m.x() + 0.5), y = toScreenY(m.z() + 0.5);
            if (m.kind() == Protocol.WORLDMAP_MARKER_EVENT) {
                star(ctx, x, y, 0xFF000000 | m.rgb());
                label(ctx, m.label(), x, y + 6, 0xFF000000 | m.rgb());
            } else {
                marker(ctx, x, y, WorldMinimapHud.GANG, 2);
                label(ctx, m.label(), x, y + 4, WorldMinimapHud.GANG);
            }
        }
        if (mc.world != null) {
            for (AbstractClientPlayerEntity p : mc.world.getPlayers()) {
                if (p == mc.player || p.isInvisible()) continue;
                float x = toScreenX(p.getX()), y = toScreenY(p.getZ());
                marker(ctx, x, y, WorldMinimapHud.PLAYER, 2);
                if (Math.abs(mouseX - x) <= 4 && Math.abs(mouseY - y) <= 4) hoverLabel = p.getName().getString();
            }
        }
        Waypoints.Waypoint wp = Waypoints.active();
        if (wp != null) {
            float x = toScreenX(wp.x() + 0.5), y = toScreenY(wp.z() + 0.5);
            ctx.fill(Math.round(x) - 1, Math.round(y) - 9, Math.round(x), Math.round(y) + 1, 0xFFEDE4D0);
            ctx.fill(Math.round(x), Math.round(y) - 9, Math.round(x) + 6, Math.round(y) - 5, 0xFF000000 | Waypoints.COLOR);
            label(ctx, wp.label(), x, y + 3, 0xFF000000 | Waypoints.COLOR);
        }
        if (mc.player != null) {
            float x = toScreenX(mc.player.getX()), y = toScreenY(mc.player.getZ());
            ctx.fill(Math.round(x) - 3, Math.round(y) - 3, Math.round(x) + 4, Math.round(y) + 4, 0xFF120E0B);
            ctx.fill(Math.round(x) - 2, Math.round(y) - 2, Math.round(x) + 3, Math.round(y) + 3, 0xFFFFFFFF);
            // facing tick
            double yaw = Math.toRadians(mc.player.getYaw() + 180.0);
            float fx = x + (float) Math.sin(yaw) * 7, fy = y - (float) Math.cos(yaw) * 7;
            ctx.fill(Math.round(fx) - 1, Math.round(fy) - 1, Math.round(fx) + 2, Math.round(fy) + 2, 0xFFB3202A);
        }

        drawFrame(ctx, mc);
        int bx = (int) Math.floor(toWorldX(mouseX)), bz = (int) Math.floor(toWorldZ(mouseY));
        String coords = bx + ", " + bz;
        ctx.drawText(textRenderer, coords, width - textRenderer.getWidth(coords) - 10, height - 18, 0xFFE8E2D6, true);
        super.render(ctx, mouseX, mouseY, delta);
        if (hoverLabel != null && !hoverLabel.isEmpty()) ctx.drawTooltip(textRenderer, Text.literal(hoverLabel), mouseX, mouseY);
    }

    private void drawFrame(DrawContext ctx, MinecraftClient mc) {
        // gold border with candy-cane corners and a pine title plate
        ctx.fill(0, 0, width, 3, FRAME);
        ctx.fill(0, height - 3, width, height, FRAME);
        ctx.fill(0, 0, 3, height, FRAME);
        ctx.fill(width - 3, 0, width, height, FRAME);
        for (int i = 0; i < width; i += 12) ctx.fill(i, 1, Math.min(width, i + 6), 2, WorldMinimapHud.CRIMSON);
        for (int i = 0; i < width; i += 12) ctx.fill(i, height - 2, Math.min(width, i + 6), height - 1, WorldMinimapHud.CRIMSON);
        String name = prettyWorld(WorldMapStore.world());
        String title = name == null ? "World Map" : name;
        int tw = textRenderer.getWidth(title) + 24;
        int tx = (width - tw) / 2;
        ctx.fill(tx, 3, tx + tw, 19, WorldMinimapHud.PINE);
        outline(ctx, tx, 3, tx + tw, 19, WorldMinimapHud.GOLD);
        ctx.fill(tx + 4, 9, tx + 7, 12, WorldMinimapHud.CRIMSON);
        ctx.fill(tx + tw - 7, 9, tx + tw - 4, 12, WorldMinimapHud.CRIMSON);
        ctx.drawText(textRenderer, title, tx + 12, 7, WorldMinimapHud.SNOW, true);
        String help = "Click: waypoint   Right click: clear   Scroll: zoom   Drag: move   Space: centre";
        ctx.drawText(textRenderer, help, 10, height - 18, 0xFFBFB6A6, true);
        int dl = WorldMapStore.downloading();
        if (dl > 0) {
            String s = "Downloading map: " + dl + " region" + (dl == 1 ? "" : "s") + " left";
            ctx.drawText(textRenderer, s, 10, 8, WorldMinimapHud.GOLD, true);
        } else if (WorldMapStore.isPending()) {
            ctx.drawText(textRenderer, "The server is still reading this world", 10, 8, WorldMinimapHud.GOLD, true);
        } else if (!WorldMapStore.hasData()) {
            ctx.drawText(textRenderer, "No map of this world: showing what is around you", 10, 8, 0xFFBFB6A6, true);
        }
    }

    static String prettyWorld(String raw) {
        if (raw == null) return null;
        String s = raw.replace('_', ' ');
        StringBuilder b = new StringBuilder();
        for (String part : s.split(" ")) {
            if (part.isEmpty()) continue;
            if (b.length() > 0) b.append(' ');
            b.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1).toLowerCase(Locale.ROOT));
        }
        return b.toString();
    }

    private void drawScaled(DrawContext ctx, Identifier id, int worldX, int worldZ, int side) {
        float sx = toScreenX(worldX), sy = toScreenY(worldZ);
        float scale = 1f / bpp;
        if (sx > width || sy > height || sx + side * scale < 0 || sy + side * scale < 0) return;
        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().translate(sx, sy);
        ctx.getMatrices().scale(scale, scale);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, id, 0, 0, 0f, 0f, side, side, side, side, side, side);
        ctx.getMatrices().popMatrix();
    }

    private RegionTex texture(MinecraftClient mc, int rx, int rz) {
        long key = WorldMapStore.key(rx, rz);
        MapRegion region = WorldMapStore.region(rx, rz);
        RegionTex t = textures.get(key);
        if (region == null) return t;
        if (t != null && t.hash() == region.hash) return t;
        if (t != null) destroy(mc, t);
        try {
            NativeImage img = new NativeImage(NativeImage.Format.RGBA, 512, 512, false);
            for (int z = 0; z < 512; z++) for (int x = 0; x < 512; x++) img.setColorArgb(x, z, region.painted[z * 512 + x]);
            NativeImageBackedTexture tex = new NativeImageBackedTexture(() -> "ancientsmod world map " + rx + "," + rz, img);
            Identifier id = Identifier.of("ancientsmod", "dynamic/worldmap_" + (rx & 0xFFFF) + "_" + (rz & 0xFFFF) + "_" + Long.toHexString(region.hash & 0xFFFFFF));
            mc.getTextureManager().registerTexture(id, tex);
            t = new RegionTex(id, tex, region.hash);
            textures.put(key, t);
            while (textures.size() > MAX_TEXTURES) {
                Iterator<Map.Entry<Long, RegionTex>> it = textures.entrySet().iterator();
                Map.Entry<Long, RegionTex> eldest = it.next();
                it.remove();
                destroy(mc, eldest.getValue());
            }
            return t;
        } catch (Throwable e) {
            return null;
        }
    }

    private void updateSlice(MinecraftClient mc) {
        int rev = CaveSlice.revision();
        if (rev == sliceRev && sliceTex != null) return;
        sliceRev = rev;
        int side = CaveSlice.RADIUS * 2 + 1;
        sliceX = mc.player.getBlockX();
        sliceZ = mc.player.getBlockZ();
        try {
            if (sliceTex == null) {
                sliceTex = new NativeImageBackedTexture(() -> "ancientsmod world map slice", new NativeImage(NativeImage.Format.RGBA, side, side, false));
                sliceId = Identifier.of("ancientsmod", "dynamic/worldmap_slice");
                mc.getTextureManager().registerTexture(sliceId, sliceTex);
            }
            NativeImage img = sliceTex.getImage();
            if (img == null) return;
            for (int z = 0; z < side; z++) for (int x = 0; x < side; x++)
                img.setColorArgb(x, z, CaveSlice.color(sliceX - CaveSlice.RADIUS + x, sliceZ - CaveSlice.RADIUS + z));
            sliceTex.upload();
        } catch (Throwable ignored) {
            sliceTex = null;
            sliceId = null;
        }
    }

    private static void destroy(MinecraftClient mc, RegionTex t) {
        mc.getTextureManager().destroyTexture(t.id());
    }

    @Override
    public void removed() {
        MinecraftClient mc = MinecraftClient.getInstance();
        for (RegionTex t : textures.values()) destroy(mc, t);
        textures.clear();
        if (sliceId != null) mc.getTextureManager().destroyTexture(sliceId);
        sliceTex = null;
        sliceId = null;
        super.removed();
    }

    private void marker(DrawContext ctx, float x, float y, int color, int r) {
        int ix = Math.round(x), iy = Math.round(y);
        ctx.fill(ix - r - 1, iy - r - 1, ix + r + 2, iy + r + 2, 0xFF120E0B);
        ctx.fill(ix - r, iy - r, ix + r + 1, iy + r + 1, color);
    }

    private void star(DrawContext ctx, float x, float y, int color) {
        int ix = Math.round(x), iy = Math.round(y);
        ctx.fill(ix - 1, iy - 6, ix + 2, iy + 7, 0xFF120E0B);
        ctx.fill(ix - 6, iy - 1, ix + 7, iy + 2, 0xFF120E0B);
        ctx.fill(ix, iy - 5, ix + 1, iy + 6, color);
        ctx.fill(ix - 5, iy, ix + 6, iy + 1, color);
        ctx.fill(ix - 1, iy - 1, ix + 2, iy + 2, 0xFFFFFFFF);
    }

    private void label(DrawContext ctx, String text, float x, float y, int color) {
        if (text == null || text.isEmpty()) return;
        int w = textRenderer.getWidth(text);
        ctx.drawText(textRenderer, text, Math.round(x - w / 2f), Math.round(y), color, true);
    }

    private static void outline(DrawContext ctx, int x0, int y0, int x1, int y1, int color) {
        ctx.fill(x0, y0, x1, y0 + 1, color);
        ctx.fill(x0, y1 - 1, x1, y1, color);
        ctx.fill(x0, y0, x0 + 1, y1, color);
        ctx.fill(x1 - 1, y0, x1, y1, color);
    }

    // ── input ───────────────────────────────────────────────────────────────────────────────

    @Override
    public boolean mouseClicked(Click click, boolean doubleClick) {
        pressX = click.x();
        pressY = click.y();
        dragging = false;
        if (click.button() == 1) {
            Waypoints.clear();
            return true;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        if (click.button() != 0) return true;
        if (!dragging && Math.hypot(click.x() - pressX, click.y() - pressY) > 3) dragging = true;
        if (dragging) {
            camX -= offsetX * bpp;
            camZ -= offsetY * bpp;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (click.button() == 0 && !dragging) setWaypointAt(click.x(), click.y());
        dragging = false;
        return true;
    }

    private void setWaypointAt(double mx, double my) {
        // a place under the cursor names the waypoint and snaps to it
        for (WorldMapStore.Poi p : WorldMapStore.pois()) {
            float x = toScreenX(p.x() + 0.5), y = toScreenY(p.z() + 0.5);
            if (Math.abs(mx - x) <= 5 && Math.abs(my - y) <= 5) {
                Waypoints.set(p.x(), p.y(), p.z(), p.label());
                return;
            }
        }
        int bx = (int) Math.floor(toWorldX(mx)), bz = (int) Math.floor(toWorldZ(my));
        int y = WorldMapStore.topY(bx, bz);
        MinecraftClient mc = MinecraftClient.getInstance();
        if (y == Integer.MIN_VALUE || CaveSlice.active()) y = mc.player != null ? mc.player.getBlockY() : 64;
        Waypoints.set(bx, y + 1, bz, "Waypoint");
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (verticalAmount == 0) return true;
        double wx = toWorldX(mouseX), wz = toWorldZ(mouseY);
        float next = (float) (bpp * Math.pow(0.8, verticalAmount));
        bpp = Math.max(MIN_BPP, Math.min(MAX_BPP, next));
        // keep the point under the cursor still
        camX = wx - (mouseX - width / 2.0) * bpp;
        camZ = wz - (mouseY - height / 2.0) * bpp;
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (input.key() == GLFW.GLFW_KEY_SPACE) {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.player != null) { camX = mc.player.getX(); camZ = mc.player.getZ(); }
            return true;
        }
        if (com.aleks.ancientsmod.client.KeyBinds.OPEN_WORLD_MAP.matchesKey(input)) {
            close();
            return true;
        }
        return super.keyPressed(input);
    }
}
