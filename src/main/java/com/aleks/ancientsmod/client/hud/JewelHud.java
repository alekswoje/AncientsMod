package com.aleks.ancientsmod.client.hud;

import com.aleks.ancientsmod.client.FeatureToggles;
import com.aleks.ancientsmod.client.glass.GlassTheme;
import com.aleks.ancientsmod.net.payload.JewelSlotsPayload;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.List;

/**
 * Jewel sockets rendered as extra hotbar-style slots — the client-side mirror
 * of the server's global jewel slots. However many the server sends is however
 * many are drawn: the count is not fixed, and an older server sends one fewer.
 *
 * <p>Slots are drawn from the vanilla hotbar's own sprites so they sit beside
 * it as if they belonged there, and restyle with whatever pack is loaded. A
 * socketed jewel shows its gem icon (the same per-rarity
 * item model the server sends for that jewel, so the pack art matches
 * exactly — a unique's bespoke art included); an unlocked empty slot is just the frame, like an
 * empty hotbar cell; a locked slot shows a padlock plus the prestige it wants.
 *
 * <p>Purely a display of server state — nothing here can equip or move a jewel.
 * Sockets are mutated with {@code /jewels} and validated server-side.
 */
public final class JewelHud extends HudElement {

    public static final JewelHud INSTANCE = new JewelHud();

    /** Draw the slots stacked vertically instead of in a row. */
    public static final String KEY_VERTICAL = "jewel_vertical";
    /** Show the "Ascension N" caption under locked slots. */
    public static final String KEY_SHOW_REQUIREMENT = "jewel_show_requirement";
    /** Show the stat lines of socketed jewels next to the slots. */
    public static final String KEY_SHOW_STATS = "jewel_show_stats";
    /** Keep rendering when every slot is empty. */
    public static final String KEY_SHOW_WHEN_EMPTY = "jewel_show_when_empty";

    /**
     * Vanilla hotbar chrome, so the sockets read as part of the hotbar instead
     * of a bolted-on overlay — and so they restyle with the player's pack.
     *
     * <p>Measured off the sprite rather than assumed: {@code hud/hotbar} is
     * 182x22, laid out as a 1px dark outline then nine 20px cells (a 19px cell
     * body plus the 1px outline that its neighbour shares), with one extra
     * outline doubled onto the right end.
     *
     * <p>So a self-contained n-cell bar is {@code 1 + n*20 + 1} — both of the
     * bar's end caps around the cell run. It deliberately sits CLEAR of the
     * hotbar rather than flush against it: drawn as one continuous strip the
     * jewel cells read as ordinary hotbar slots, which invites scrolling a
     * jewel into your hand, and they aren't that. The gap says "related, not
     * the same thing".
     */
    private static final Identifier HOTBAR_TEXTURE = Identifier.ofVanilla("hud/hotbar");
    private static final int HOTBAR_TEX_W = 182, HOTBAR_TEX_H = 22;
    /** The 1px outline that opens the bar and repeats between cells. */
    private static final int EDGE = 1;
    /** One cell, its shared closing outline included. */
    private static final int CELL = 20;
    /** Full bar height; the top/bottom frame runs the whole bar, so it stays. */
    private static final int SLOT = 22;
    /** Vanilla puts hotbar items at bar +3,+3, i.e. +2,+3 inside a cell. */
    private static final int ITEM_INSET_X = 2;
    private static final int ITEM_INSET_Y = 3;

    // Fixed (not mode-aware) colors: these draw on the vanilla hotbar sprite or
    // straight over the world, never on a themed panel, so a light-mode ink
    // would vanish. Ash for the lock and captions, Moss for the stat fallback.
    private static final int LOCK_COLOR     = HudStyle.TIME_COLOR;
    private static final int CAPTION_COLOR  = HudStyle.TIME_COLOR;
    private static final int STAT_COLOR     = GlassTheme.OK;
    /** Night pine behind a locked cell and inside the keyhole. */
    private static final int LOCK_SHADE     = GlassTheme.withAlpha(GlassTheme.PINE_DEEP, 0x99);
    private static final int KEYHOLE        = GlassTheme.PINE_DEEP;

    private JewelHud() {}

    @Override public String id() { return "jewels"; }
    @Override public String displayName() { return "Jewel Slots"; }

    @Override
    public boolean isVisible() {
        if (!FeatureToggles.isJewelHudEnabled()) return false;
        net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
        // The sockets are drawn as hotbar chrome, so they follow the hotbar: F1
        // takes the vanilla HUD away and must take these with it (screenshots,
        // cinematics), and a spectator has no hotbar to sit beside.
        if (mc == null) return false;
        if (mc.options != null && mc.options.hudHidden) return false;
        if (mc.player != null && mc.player.isSpectator()) return false;
        if (JewelState.isEmpty()) return false;
        if (showWhenEmpty()) return true;
        // Otherwise hide the widget entirely until there's something to show:
        // a socketed jewel, or a locked slot worth advertising.
        for (JewelSlotsPayload.Slot slot : JewelState.slots()) {
            if (slot.isFilled() || slot.isLocked()) return true;
        }
        return false;
    }

    @Override public String editorPlaceholder() { return "Jewel Slots"; }

    @Override
    public Screen openSettings(Screen parent) {
        return new JewelHudSettingsScreen(parent, this);
    }

    public boolean vertical()        { return HudSettings.getBoolean(id(), KEY_VERTICAL, false); }
    public boolean showRequirement() { return HudSettings.getBoolean(id(), KEY_SHOW_REQUIREMENT, true); }
    public boolean showStats()       { return HudSettings.getBoolean(id(), KEY_SHOW_STATS, false); }
    public boolean showWhenEmpty()   { return HudSettings.getBoolean(id(), KEY_SHOW_WHEN_EMPTY, false); }

    private static List<JewelSlotsPayload.Slot> slots() {
        return JewelState.slots();
    }

    private int slotsWidth() {
        int n = Math.max(1, slots().size());
        return (vertical() ? CELL : n * CELL) + 2 * EDGE;
    }

    private int slotsHeight() {
        int n = Math.max(1, slots().size());
        return vertical() ? n * SLOT : SLOT;
    }

    @Override
    public int width() {
        int w = slotsWidth();
        TextRenderer fr = textRenderer();
        if (fr == null) return w;
        for (String line : captionLines()) {
            w = Math.max(w, fr.getWidth(line));
        }
        return Math.max(SLOT, w);
    }

    @Override
    public int height() {
        int h = slotsHeight();
        int captions = captionLines().size();
        if (captions > 0) h += 2 + captions * 9;
        return h;
    }

    /** Requirement + stat lines drawn under the slot strip. */
    private List<String> captionLines() {
        List<String> out = new java.util.ArrayList<>(4);
        List<JewelSlotsPayload.Slot> slots = slots();
        for (int r = 0; r < slots.size(); r++) {
            int i = JewelState.indexAtRow(r);
            JewelSlotsPayload.Slot slot = slots.get(i);
            if (slot.isLocked() && showRequirement() && slot.requiredPrestige() > 0) {
                out.add("Slot " + (i + 1) + ": Ascension " + slot.requiredPrestige());
            } else if (slot.isFilled() && showStats()) {
                for (String line : slot.statLines()) out.add(line);
            }
        }
        return out;
    }

    /**
     * Clear of the hotbar's right edge (vanilla ends it at centre + 91), pulled
     * back when the bar would hang off the right of the screen.
     *
     * <p>The offset alone used to be enough, because a three-cell bar ended at
     * centre + 158 and Minecraft never scales the GUI below 320px wide. The
     * fourth socket takes it to centre + 178, which is past the edge at that
     * narrowest scale — so on a small window the run is nudged left instead of
     * starting with a socket the player cannot see. Any roomier screen gets the
     * same + 96 it always did.
     */
    @Override public int defaultX(int screenWidth) {
        return Math.max(0, Math.min(screenWidth / 2 + 96, screenWidth - slotsWidth()));
    }

    /**
     * Sits on the hotbar's own baseline: vanilla draws it 22px off the bottom.
     * Stacked vertically the cells run DOWNWARD from the top-left, so the
     * baseline has to allow for the whole column or the lower sockets start
     * below the bottom of the screen. Horizontally this is the same 22 as ever.
     */
    @Override public int defaultY(int screenHeight) { return screenHeight - slotsHeight(); }

    @Override
    public void render(DrawContext ctx, TextRenderer fr, float tickDelta) {
        List<JewelSlotsPayload.Slot> slots = slots();
        boolean vertical = vertical();

        int n = slots.size();
        // Chrome first, contents second. Horizontally the cells come out of the
        // sprite as one contiguous run, so the dividers land exactly where
        // vanilla puts them and no seam appears at the joins.
        if (vertical) {
            for (int i = 0; i < n; i++) drawBar(ctx, 0, i * SLOT, 1);
        } else {
            drawBar(ctx, 0, 0, n);
        }
        for (int r = 0; r < n; r++) {
            int x = EDGE + (vertical ? 0 : r * CELL) + ITEM_INSET_X;
            int y = (vertical ? r * SLOT : 0) + ITEM_INSET_Y;
            drawContents(ctx, fr, slots.get(JewelState.indexAtRow(r)), x, y);
        }

        List<String> captions = captionLines();
        if (captions.isEmpty()) return;
        int y = slotsHeight() + 2;
        for (String line : captions) {
            // Requirement captions are ours and plain; stat lines are the
            // server's lore, so they keep their own colours (tier badge
            // included) and STAT_COLOR is only the fallback.
            boolean requirement = line.startsWith("Slot ");
            ctx.drawText(fr, requirement ? Text.literal(line)
                            : com.aleks.ancientsmod.client.RollRanges.unlessAlt(
                                    com.aleks.ancientsmod.client.LegacyText.parse(line)),
                    0, y, requirement ? CAPTION_COLOR : STAT_COLOR, true);
            y += 9;
        }
    }

    /** {@code n} cells wrapped in both of the bar's end caps. */
    private static void drawBar(DrawContext ctx, int x, int y, int n) {
        int lead = EDGE + n * CELL;   // left cap + the cell run
        ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, HOTBAR_TEXTURE,
                HOTBAR_TEX_W, HOTBAR_TEX_H, 0, 0, x, y, lead, SLOT);
        ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, HOTBAR_TEXTURE,
                HOTBAR_TEX_W, HOTBAR_TEX_H, HOTBAR_TEX_W - EDGE, 0, x + lead, y, EDGE, SLOT);
    }

    /** Whatever goes inside a cell, drawn at its 16x16 content origin. */
    private void drawContents(DrawContext ctx, TextRenderer fr,
                              JewelSlotsPayload.Slot slot, int cx, int cy) {
        if (slot.isLocked()) {
            ctx.fill(cx, cy, cx + 16, cy + 16, LOCK_SHADE);
            drawPadlock(ctx, cx + 5, cy + 4);
            if (slot.requiredPrestige() > 0) {
                // "A2", never "P2": P# is pickaxe prestige (the gear overlay's badge),
                // and requiredPrestige is the player's Ascension.
                String tag = "A" + slot.requiredPrestige();
                ctx.drawText(fr, Text.literal(tag),
                        cx + 16 - fr.getWidth(tag), cy + 8, LOCK_COLOR, true);
            }
            return;
        }
        // An empty cell is just the frame, like an empty hotbar slot. A filled
        // one is only the gem: the rarity is already in the icon's colour, and
        // a ring around it read as "this slot is selected".
        // Shared with the inventory socket panel rather than copied: this icon
        // logic existed in both files, so a unique rendered as the generic gem
        // in two places and each had to be found separately.
        if (slot.isFilled()) {
            ctx.drawItem(com.aleks.ancientsmod.client.JewelSockets.gemFor(slot), cx, cy);
            if (slot.isInactive()) com.aleks.ancientsmod.client.JewelSockets.drawInactive(ctx, cx, cy);
        }
    }

    /** Tiny 7x9 padlock drawn from rectangles — no font glyph or texture needed. */
    private static void drawPadlock(DrawContext ctx, int x, int y) {
        // Shackle: two uprights + a top bar.
        ctx.fill(x + 1, y, x + 6, y + 1, LOCK_COLOR);
        ctx.fill(x + 1, y + 1, x + 2, y + 3, LOCK_COLOR);
        ctx.fill(x + 5, y + 1, x + 6, y + 3, LOCK_COLOR);
        // Body.
        ctx.fill(x, y + 3, x + 7, y + 9, LOCK_COLOR);
        // Keyhole.
        ctx.fill(x + 3, y + 5, x + 4, y + 7, KEYHOLE);
    }

    /**
     * An amethyst shard wearing the server's per-rarity jewel item-model, so
     * the HUD shows the exact pack art. Without the pack it degrades to a plain
     * amethyst shard rather than a missing-texture square.
     */
    private static TextRenderer textRenderer() {
        net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
        return mc != null ? mc.textRenderer : null;
    }
}
