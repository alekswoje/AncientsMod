package com.aleks.ancientsmod.client.map;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What sits on top of the map picture, drawn in GUI space so it stays sharp at any zoom: item icons
 * for places (a mine shows its ore, a shop NPC what it sells), faces for players and gang members,
 * stars for live events, and small name tags under them. Name tags that would overlap one already
 * drawn are skipped, and so is a name already on the map (a post of guards), so a crowded spawn stays
 * readable. Used by the minimap and the
 * full-screen map.
 */
final class MapOverlay {
    /** One thing to draw at GUI (x, y). {@code priority}: lower draws its name first. */
    record Pin(float x, float y, ItemStack icon, UUID face, String faceName, int starColor, String label,
               int labelColor, int priority, float size) {}

    private static final Map<String, ItemStack> ICONS = new HashMap<>();

    private MapOverlay() {}

    static ItemStack icon(String id, ItemStack fallback) {
        if (id == null || id.isEmpty()) return fallback;
        return ICONS.computeIfAbsent(id, k -> {
            Identifier ident = Identifier.tryParse(k);
            if (ident == null || !Registries.ITEM.containsId(ident)) return fallback;
            Item item = Registries.ITEM.get(ident);
            return new ItemStack(item);
        });
    }

    static final ItemStack WARP = new ItemStack(Items.ENDER_PEARL);
    static final ItemStack NPC = new ItemStack(Items.BOOK);
    static final ItemStack MINE = new ItemStack(Items.IRON_PICKAXE);

    /**
     * Draws the pins. {@code iconPx}: icon size in GUI px. {@code labelScale}: text scale for name tags
     * (0 hides them). {@code clip}: keep only pins inside the circle (cx, cy, r), or null.
     */
    static void draw(DrawContext ctx, TextRenderer fr, List<Pin> pins, float iconPx, float labelScale, float[] clip,
                     float pxPerGui) {
        MinecraftClient mc = MinecraftClient.getInstance();
        List<Pin> shown = new ArrayList<>();
        // Snap every pin to the screen's pixel grid, the same grid the map picture moves on, so icons
        // never shimmer against the map while you walk.
        float g = Math.max(1f, pxPerGui);
        List<Pin> snapped = new ArrayList<>(pins.size());
        for (Pin p : pins) snapped.add(new Pin(Math.round(p.x() * g) / g, Math.round(p.y() * g) / g, p.icon(), p.face(),
                p.faceName(), p.starColor(), p.label(), p.labelColor(), p.priority(), p.size()));
        for (Pin p : snapped) {
            if (clip != null) {
                float dx = p.x() - clip[0], dy = p.y() - clip[1];
                float half = iconPx * p.size() / 2;
                if (dx * dx + dy * dy > (clip[2] - half) * (clip[2] - half)) continue;
            }
            shown.add(p);
        }
        // icons and faces
        for (Pin p : shown) {
            if (p.face() != null || p.faceName() != null) {
                drawFace(ctx, mc, p, iconPx * p.size());
            } else if (p.icon() != null) {
                // whole screen pixels for the icon's size and corner, so its texels never crawl
                float px = Math.max(1f, Math.round(iconPx * p.size() * g)) / g;
                float s = px / 16f;
                float left = Math.round((p.x() - px / 2f) * g) / g, top = Math.round((p.y() - px / 2f) * g) / g;
                ctx.getMatrices().pushMatrix();
                ctx.getMatrices().translate(left, top);
                ctx.getMatrices().scale(s, s);
                ctx.drawItem(p.icon(), 0, 0);
                ctx.getMatrices().popMatrix();
            } else {
                star(ctx, p.x(), p.y(), iconPx * p.size(), 0xFF000000 | p.starColor());
            }
        }
        if (labelScale <= 0) return;
        // a whole number of screen pixels per font pixel, or the letters come out uneven
        labelScale = Math.max(1, Math.round(labelScale * g)) / g;
        java.util.Set<String> named = new java.util.HashSet<>();
        // name tags, best first, skipping overlaps
        shown.sort((a, b) -> Integer.compare(a.priority(), b.priority()));
        List<float[]> taken = new ArrayList<>();
        for (Pin p : shown) {
            if (p.label() == null || p.label().isEmpty() || named.contains(p.label())) continue;
            float w = fr.getWidth(p.label()) * labelScale, h = fr.fontHeight * labelScale;
            float x0 = Math.round((p.x() - w / 2f - 1) * g) / g, y0 = Math.round((p.y() + iconPx * p.size() / 2f + 0.5f) * g) / g;
            float x1 = x0 + w + 2, y1 = y0 + h + 1;
            if (clip != null) {
                float dx = Math.max(Math.abs(x0 - clip[0]), Math.abs(x1 - clip[0]));
                float dy = Math.max(Math.abs(y0 - clip[1]), Math.abs(y1 - clip[1]));
                if (dx * dx + dy * dy > clip[2] * clip[2]) continue;
            }
            boolean overlaps = false;
            for (float[] t : taken) if (x0 < t[2] && x1 > t[0] && y0 < t[3] && y1 > t[1]) { overlaps = true; break; }
            if (overlaps) continue;
            taken.add(new float[]{x0, y0, x1, y1});
            named.add(p.label());
            ctx.getMatrices().pushMatrix();
            ctx.getMatrices().translate(x0, y0);
            ctx.getMatrices().scale(labelScale, labelScale);
            int bw = Math.round((x1 - x0) / labelScale), bh = Math.round((y1 - y0) / labelScale);
            ctx.fill(0, 0, bw, bh, WorldMinimapHud.PLATE);
            ctx.drawText(fr, p.label(), Math.round(1 / labelScale), Math.round(0.5f / labelScale), p.labelColor(), false);
            ctx.getMatrices().popMatrix();
        }
    }

    private static void drawFace(DrawContext ctx, MinecraftClient mc, Pin p, float px) {
        PlayerListEntry e = null;
        if (mc.getNetworkHandler() != null) {
            if (p.face() != null) e = mc.getNetworkHandler().getPlayerListEntry(p.face());
            if (e == null && p.faceName() != null) e = mc.getNetworkHandler().getPlayerListEntry(p.faceName());
        }
        int size = Math.max(4, Math.round(px * 0.8f));
        int x = Math.round(p.x() - size / 2f), y = Math.round(p.y() - size / 2f);
        ctx.fill(x - 1, y - 1, x + size + 1, y + size + 1, 0xFF000000 | p.labelColor());
        if (e != null) {
            PlayerSkinDrawer.draw(ctx, e.getSkinTextures(), x, y, size);
        } else {
            ctx.fill(x, y, x + size, y + size, 0xFF6B5A48);
        }
    }

    private static void star(DrawContext ctx, float fx, float fy, float px, int color) {
        int x = Math.round(fx), y = Math.round(fy);
        int r = Math.max(3, Math.round(px / 2f));
        ctx.fill(x - 1, y - r - 1, x + 2, y + r + 2, 0xFF120E0B);
        ctx.fill(x - r - 1, y - 1, x + r + 2, y + 2, 0xFF120E0B);
        ctx.fill(x, y - r, x + 1, y + r + 1, color);
        ctx.fill(x - r, y, x + r + 1, y + 1, color);
        ctx.fill(x - 1, y - 1, x + 2, y + 2, 0xFFFFFFFF);
    }
}
