package com.aleks.ancientsmod.client.glass;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/**
 * Drawing primitives for the mod's glass GUI. {@link DrawContext} has no rounded-rect or blur
 * helper, so everything here is built from axis-aligned {@code fill}/{@code fillGradient} spans,
 * the public {@link DrawContext#applyBlur()}, and one small sprite sheet for the snow.
 *
 * <p>Corners are a single notched pixel, not a stepped quarter-circle: at GUI scale a stepped
 * curve reads as jagged against the pixel font, while one missing corner pixel reads as a crisp,
 * deliberate edge. The {@code rounded*} names and {@code r} parameters are kept so existing call
 * sites compile; any {@code r > 0} draws the notch, {@code r == 0} draws a square box.
 *
 * <p>Surfaces are lit from the top left: panels shade from a lighter top to a darker bottom
 * inside a bevelled gold frame, wells (slots, fields, off switches) are recessed with a shadowed
 * top row, and crimson fills (primary buttons, switches on) are raised with a lit top row. Colors
 * come from {@link GlassTheme}, so dark/light mode and the season are automatic.
 *
 * <p>Seasonal decorations: {@link #snowCap} lays hand-drawn snow along a panel's top edge from
 * {@code textures/gui/christmas/snow.png} (made by {@code tools/christmas_gui_art.py}), and
 * {@link #snowfall} drifts flakes behind full-screen menus. {@link GlassTheme#SNOW_CAPS} and
 * {@link GlassTheme#SNOWFALL} switch them off.
 */
public final class GlassRender {

    private GlassRender() {}

    /** Default corner radius for panels (any value above 0 draws the notched corner). */
    public static final int RADIUS = 2;

    // ── Core notched primitives ──────────────────────────────────────────────

    public static void roundedRect(DrawContext c, int x1, int y1, int x2, int y2, int r, int color) {
        if (x2 <= x1 || y2 <= y1) return;
        if (r <= 0 || x2 - x1 < 3 || y2 - y1 < 3) { c.fill(x1, y1, x2, y2, color); return; }
        c.fill(x1 + 1, y1, x2 - 1, y2, color);
        c.fill(x1, y1 + 1, x1 + 1, y2 - 1, color);
        c.fill(x2 - 1, y1 + 1, x2, y2 - 1, color);
    }

    /** Notched body with a vertical gradient (top → bottom). Flat when {@code top == bot}. */
    public static void roundedRectGrad(DrawContext c, int x1, int y1, int x2, int y2, int r, int top, int bot) {
        if (top == bot) { roundedRect(c, x1, y1, x2, y2, r, top); return; }
        if (x2 <= x1 || y2 <= y1) return;
        if (r <= 0 || x2 - x1 < 3 || y2 - y1 < 3) { c.fillGradient(x1, y1, x2, y2, top, bot); return; }
        int h = y2 - y1;
        int t1 = GlassTheme.lerp(top, bot, 1f / h), b1 = GlassTheme.lerp(top, bot, (float) (h - 1) / h);
        c.fillGradient(x1 + 1, y1, x2 - 1, y2, top, bot);
        c.fillGradient(x1, y1 + 1, x1 + 1, y2 - 1, t1, b1);
        c.fillGradient(x2 - 1, y1 + 1, x2, y2 - 1, t1, b1);
    }

    public static void roundedBorder(DrawContext c, int x1, int y1, int x2, int y2, int r, int color) {
        if (x2 <= x1 || y2 <= y1) return;
        int n = (r > 0 && x2 - x1 >= 3 && y2 - y1 >= 3) ? 1 : 0;
        c.fill(x1 + n, y1, x2 - n, y1 + 1, color);
        c.fill(x1 + n, y2 - 1, x2 - n, y2, color);
        c.fill(x1, y1 + 1, x1 + 1, y2 - 1, color);
        c.fill(x2 - 1, y1 + 1, x2, y2 - 1, color);
    }

    /** One-pixel bevel ring: top and left in {@code lit}, bottom and right in {@code deep}. */
    public static void bevel(DrawContext c, int x1, int y1, int x2, int y2, int lit, int deep) {
        if (x2 - x1 < 3 || y2 - y1 < 3) return;
        c.fill(x1 + 1, y1, x2 - 1, y1 + 1, lit);
        c.fill(x1, y1 + 1, x1 + 1, y2 - 1, lit);
        c.fill(x1 + 1, y2 - 1, x2 - 1, y2, deep);
        c.fill(x2 - 1, y1 + 1, x2, y2 - 1, deep);
    }

    // ── Composite glass surfaces ─────────────────────────────────────────────

    /**
     * Real blurred backdrop + scrim behind a full-screen menu, then the snowfall. Call before
     * drawing panels.
     *
     * <p>Minecraft enforces at most ONE blur per frame ({@code DrawContext.applyBlur}
     * throws {@code IllegalStateException} otherwise). Vanilla {@code Screen.renderBackground}
     * already blurs when the player's menu-blur video setting is ≥1, so we attempt our own
     * blur and swallow the "already blurred" exception. Either way the backdrop ends up
     * blurred and we draw the scrim on top, so the frost shows even with menu blur off.
     */
    public static void menuBackdrop(DrawContext c, int width, int height) {
        try {
            c.applyBlur();
        } catch (IllegalStateException alreadyBlurredThisFrame) {
            // Vanilla renderBackground already blurred this frame; just add the scrim.
        }
        c.fill(0, 0, width, height, GlassTheme.scrim());
        snowfall(c, width, height);
    }

    /**
     * Glass panel for a click-open menu: shaded body, bevelled gold frame, gold studs on the
     * bottom corners and snow along the top. The frame takes the outer three pixels.
     */
    public static void panel(DrawContext c, int x, int y, int w, int h) {
        int x2 = x + w, y2 = y + h;
        if (w < 8 || h < 8) { roundedRect(c, x, y, x2, y2, 1, GlassTheme.panelTop()); return; }
        c.fillGradient(x + 1, y + 1, x2 - 1, y2 - 1, GlassTheme.panelTop(), GlassTheme.panelBot());
        roundedBorder(c, x, y, x2, y2, 1, GlassTheme.frameOuter());
        bevel(c, x + 1, y + 1, x2 - 1, y2 - 1, GlassTheme.frameLight(), GlassTheme.frameDark());
        roundedBorder(c, x + 2, y + 2, x2 - 2, y2 - 2, 0, GlassTheme.frameInner());
        c.fill(x + 3, y + 3, x2 - 3, y + 4, GlassTheme.frameSheen());
        stud(c, x + 2, y2 - 3);
        stud(c, x2 - 3, y2 - 3);
        snowCap(c, x, y, x2, 100, true);
    }

    /**
     * Glass panel for an always-on HUD, alpha-scaled by {@code opacityPct} (0..100): shaded body
     * and a quiet frame. Panels at least 16px tall get the HUD snow when
     * {@link GlassTheme#HUD_SNOW_PCT} is above 0; tags and chips stay plain.
     */
    public static void hudPanel(DrawContext c, int x, int y, int w, int h, int opacityPct) {
        hudFrame(c, x, y, x + w, y + h, opacityPct, true);
        if (h >= 16) hudSnow(c, x, y, x + w, opacityPct);
    }

    /** The HUD snow cap at {@link GlassTheme#HUD_SNOW_PCT} of the HUD's opacity (none at 0). */
    public static void hudSnow(DrawContext c, int x1, int y, int x2, int op) {
        if (GlassTheme.HUD_SNOW_PCT <= 0) return;
        snowCap(c, x1, y, x2, Math.max(op, 60) * GlassTheme.HUD_SNOW_PCT / 100, false);
    }

    /**
     * HUD body plus, when {@code border} is set, a quiet two-line frame: a dark outer line and a
     * faint gold line inside it. HUDs sit in view the whole time you play, so they stay much
     * calmer than menu panels: no bevel, no studs, no bright fills.
     */
    public static void hudFrame(DrawContext c, int x1, int y1, int x2, int y2, int op, boolean border) {
        if (x2 - x1 < 4 || y2 - y1 < 4) {
            roundedRect(c, x1, y1, x2, y2, 1, GlassTheme.scaleAlpha(GlassTheme.hudTop(), op));
            return;
        }
        c.fillGradient(x1 + 1, y1 + 1, x2 - 1, y2 - 1,
                GlassTheme.scaleAlpha(GlassTheme.hudTop(), op), GlassTheme.scaleAlpha(GlassTheme.hudBot(), op));
        if (!border) {
            roundedBorder(c, x1, y1, x2, y2, 1, GlassTheme.scaleAlpha(GlassTheme.hudBot(), op));
            return;
        }
        roundedBorder(c, x1, y1, x2, y2, 1, GlassTheme.scaleAlpha(GlassTheme.hudEdge(), op));
        roundedBorder(c, x1 + 1, y1 + 1, x2 - 1, y2 - 1, 0, GlassTheme.scaleAlpha(GlassTheme.hudTrim(), op));
    }

    /**
     * HUD header divider: an engraved gold rule under the title at {@code bandBottom}, inset
     * from both sides of the panel {@code x1..x2}. No fill behind the title.
     */
    public static void hudHeader(DrawContext c, int x1, int y1, int x2, int bandBottom, int op) {
        c.fill(x1 + 4, bandBottom, x2 - 4, bandBottom + 1, GlassTheme.scaleAlpha(GlassTheme.hudTrim(), op));
        c.fill(x1 + 4, bandBottom + 1, x2 - 4, bandBottom + 2, GlassTheme.scaleAlpha(GlassTheme.ruleShadow(), op));
    }

    /** Gold stud with a crimson berry, a five-pixel diamond centered on {@code (cx, cy)}. */
    private static void stud(DrawContext c, int cx, int cy) {
        c.fill(cx - 2, cy, cx + 3, cy + 1, GlassTheme.frameDark());
        c.fill(cx, cy - 2, cx + 1, cy + 3, GlassTheme.frameDark());
        c.fill(cx - 1, cy - 1, cx + 2, cy + 2, GlassTheme.frameLight());
        c.fill(cx, cy, cx + 1, cy + 1, GlassTheme.CRIMSON);
        c.fill(cx - 1, cy - 1, cx, cy, GlassTheme.studGlint());
    }

    // ── Seasonal decorations ─────────────────────────────────────────────────

    /** Snow sprite sheet; layout documented in tools/christmas_gui_art.py. */
    private static final Identifier SNOW_TEXTURE = Identifier.of("ancientsmod", "textures/gui/christmas/snow.png");
    private static final int SNOW_TEX_W = 128, SNOW_TEX_H = 24;
    private static final int SNOW_END_W = 8;
    private static final int SNOW_LEFT_U = 0, SNOW_RIGHT_U = 8, SNOW_FLAT_U = 16;
    /** Mound pieces: {u, width}. */
    private static final int[][] SNOW_MOUNDS = {{17, 16}, {33, 22}, {55, 28}, {83, 19}};
    /** Menu band: rows 0..15, the panel's top edge at row 6. HUD band: rows 16..23, edge at row 4. */
    private static final int SNOW_MENU_V = 0, SNOW_MENU_H = 16, SNOW_MENU_BASE = 6;
    private static final int SNOW_HUD_V = 16, SNOW_HUD_H = 8, SNOW_HUD_BASE = 4;

    /** Cheap integer hash: the same input always gives the same, well-scattered output. */
    private static int hash(int v) {
        v ^= v >>> 16; v *= 0x7FEB352D;
        v ^= v >>> 15; v *= 0x846CA68B;
        v ^= v >>> 16;
        return v;
    }

    private static void snowPiece(DrawContext c, int x, int y, int u, int v, int w, int h, int regionW, int color) {
        c.drawTexture(RenderPipelines.GUI_TEXTURED, SNOW_TEXTURE, x, y, u, v, w, h, regionW, h,
                SNOW_TEX_W, SNOW_TEX_H, color);
    }

    /**
     * Snow resting on the top edge of a panel spanning {@code x1..x2} whose top row is {@code y}.
     * Rounded end caps spill over both corners; between them, mounds from the sprite sheet are
     * laid with short flat stretches in between, chosen from the panel's width so the drift is
     * fixed for a panel and differs between panels. {@code big} picks the menu snow (taller, with
     * icicles); otherwise the low HUD snow. {@code alphaPct} fades it with a HUD's opacity.
     */
    public static void snowCap(DrawContext c, int x1, int y, int x2, int alphaPct, boolean big) {
        if (!GlassTheme.SNOW_CAPS || alphaPct <= 0 || x2 - x1 < 2 * SNOW_END_W) return;
        int v = big ? SNOW_MENU_V : SNOW_HUD_V;
        int h = big ? SNOW_MENU_H : SNOW_HUD_H;
        int top = y - (big ? SNOW_MENU_BASE : SNOW_HUD_BASE);
        int color = GlassTheme.withAlpha(0xFFFFFF, 255 * Math.min(100, alphaPct) / 100);

        // End caps: two columns hang past each side of the panel.
        snowPiece(c, x1 - 2, top, SNOW_LEFT_U, v, SNOW_END_W, h, SNOW_END_W, color);
        snowPiece(c, x2 - SNOW_END_W + 2, top, SNOW_RIGHT_U, v, SNOW_END_W, h, SNOW_END_W, color);

        int x = x1 + SNOW_END_W - 2, end = x2 - SNOW_END_W + 2;
        int seed = (x2 - x1) * 31;
        int prev = -1;
        for (int i = 0; ; i++) {
            int r = hash(seed + i);
            int gap = 1 + (r & 3) + ((r >>> 5) & 1) * 3;      // 1..7 px of flat snow
            int m = (r >>> 3) & 3;
            if (m == prev) m = (m + 1) & 3;                  // never the same mound twice in a row
            int mu = SNOW_MOUNDS[m][0], mw = SNOW_MOUNDS[m][1];
            if (x + gap + mw > end) break;
            snowPiece(c, x, top, SNOW_FLAT_U, v, gap, h, 1, color);
            snowPiece(c, x + gap, top, mu, v, mw, h, mw, color);
            x += gap + mw;
            prev = m;
        }
        if (end > x) snowPiece(c, x, top, SNOW_FLAT_U, v, end - x, h, 1, color);
    }

    /** {@link #snowCap(DrawContext, int, int, int, int, boolean)} with the menu snow. */
    public static void snowCap(DrawContext c, int x1, int y, int x2, int alphaPct) {
        snowCap(c, x1, y, x2, alphaPct, true);
    }

    /**
     * Light snowfall over a full-screen menu backdrop: 20 to 90 flakes drifting down, most a
     * single pixel, one in four a small plus-shaped crystal with a bright center. Placed from the
     * clock and a fixed per-flake hash, so there is no state and nothing is allocated. Menus
     * only: the always-on HUDs never call this.
     */
    public static void snowfall(DrawContext c, int width, int height) {
        if (!GlassTheme.SNOWFALL || width <= 0 || height <= 0) return;
        float t = (System.nanoTime() / 1_000_000L % 3_600_000L) / 1000f;
        int count = Math.max(20, Math.min(90, width * height / 6000));
        int span = height + 8;
        int dim = GlassTheme.withAlpha(GlassTheme.SNOW, 0x66);
        int bright = GlassTheme.withAlpha(GlassTheme.SNOW, 0xE6);
        int dot = GlassTheme.withAlpha(GlassTheme.SNOW, 0x99);
        for (int i = 0; i < count; i++) {
            int h = hash(0x5EED + i * 7919);
            boolean crystal = ((h >>> 5) & 3) == 0;
            float speed = (crystal ? 14f : 9f) + (h & 15);
            float x0 = ((h >>> 8) & 0xFFFF) / 65535f * width;
            float y0 = ((h >>> 16) & 0x3FF) / 1023f * span;
            float phase = ((h >>> 24) & 0xFF) / 255f * 6.2832f;
            int fy = (int) ((y0 + t * speed) % span) - 4;
            int fx = (int) (x0 + Math.sin(t * 0.7f + phase) * 5f);
            if (crystal) {
                c.fill(fx - 1, fy, fx + 2, fy + 1, dim);
                c.fill(fx, fy - 1, fx + 1, fy, dim);
                c.fill(fx, fy + 1, fx + 1, fy + 2, dim);
                c.fill(fx, fy, fx + 1, fy + 1, bright);
            } else {
                c.fill(fx, fy, fx + 1, fy + 1, dot);
            }
        }
    }

    // ── Wells, rows and rules ────────────────────────────────────────────────

    /** Recessed well: fill, shadowed top row, lit bottom lip, thin rim. */
    public static void inset(DrawContext c, int x1, int y1, int x2, int y2, int rim) {
        roundedRect(c, x1, y1, x2, y2, 1, GlassTheme.slot());
        if (y2 - y1 >= 4) {
            c.fill(x1 + 1, y1 + 1, x2 - 1, y1 + 2, GlassTheme.slotShadow());
            c.fill(x1 + 1, y2 - 2, x2 - 1, y2 - 1, GlassTheme.slotLip());
        }
        roundedBorder(c, x1, y1, x2, y2, 1, rim);
    }

    /** Recessed slot (item cells, search fields, inner wells). */
    public static void slot(DrawContext c, int x1, int y1, int x2, int y2) {
        inset(c, x1, y1, x2, y2, GlassTheme.slotRim());
    }

    /** A list row plate. Transparent at rest, a soft tint when hovered. */
    public static void row(DrawContext c, int x1, int y1, int x2, int y2, boolean hover) {
        if (hover) roundedRect(c, x1, y1, x2, y2, 1, GlassTheme.rowHover());
    }

    /** Selected item in a list or sidebar: crimson gradient, lit top row, gold marker on the left. */
    public static void selected(DrawContext c, int x1, int y1, int x2, int y2) {
        if (x2 - x1 < 6 || y2 - y1 < 5) { roundedRect(c, x1, y1, x2, y2, 1, GlassTheme.selected()); return; }
        c.fillGradient(x1 + 1, y1 + 1, x2 - 1, y2 - 1, GlassTheme.selected(), GlassTheme.selectedBot());
        roundedBorder(c, x1, y1, x2, y2, 1, GlassTheme.withAlpha(GlassTheme.ACCENT, 0xB3));
        c.fill(x1 + 1, y1 + 1, x2 - 1, y1 + 2, 0x33FFB4BC);
        c.fill(x1 + 1, y1 + 2, x1 + 2, y2 - 2, GlassTheme.frameLight());
        c.fill(x1 + 2, y1 + 2, x1 + 3, y2 - 2, GlassTheme.frameDark());
    }

    /**
     * Engraved horizontal rule: a gold line over a shadow line, fading at both ends. Takes two
     * rows, {@code y} and {@code y + 1}.
     */
    public static void rule(DrawContext c, int x1, int x2, int y) {
        if (x2 <= x1) return;
        int fade = Math.min(10, (x2 - x1) / 4);
        c.fill(x1 + fade, y, x2 - fade, y + 1, GlassTheme.rule());
        c.fill(x1 + fade, y + 1, x2 - fade, y + 2, GlassTheme.ruleShadow());
        if (fade > 0) {
            int soft = GlassTheme.scaleAlpha(GlassTheme.rule(), 45);
            c.fill(x1, y, x1 + fade, y + 1, soft);
            c.fill(x2 - fade, y, x2, y + 1, soft);
        }
    }

    /** Engraved vertical rule: gold line with a shadow line to its right. */
    public static void vrule(DrawContext c, int x, int y1, int y2) {
        c.fill(x, y1, x + 1, y2, GlassTheme.rule());
        c.fill(x + 1, y1, x + 2, y2, GlassTheme.ruleShadow());
    }

    // ── Controls ─────────────────────────────────────────────────────────────

    /** Raised crimson fill: dark outline, gradient, lit top row, shaded bottom row. */
    private static void crimsonFill(DrawContext c, int x1, int y1, int x2, int y2, boolean lit, int edge) {
        roundedRect(c, x1, y1, x2, y2, 1, edge);
        if (x2 - x1 < 3 || y2 - y1 < 3) return;
        c.fillGradient(x1 + 1, y1 + 1, x2 - 1, y2 - 1,
                lit ? GlassTheme.crimsonTopLit() : GlassTheme.crimsonTop(),
                lit ? GlassTheme.crimsonBotLit() : GlassTheme.crimsonBot());
        c.fill(x1 + 1, y1 + 1, x2 - 1, y1 + 2, lit ? GlassTheme.crimsonSheenLit() : GlassTheme.crimsonSheen());
        if (y2 - y1 >= 6) c.fill(x1 + 1, y2 - 2, x2 - 1, y2 - 1, GlassTheme.crimsonShade());
    }

    /** Generic button body (no label; caller draws text centered via {@link #buttonText}). */
    public static void button(DrawContext c, int x1, int y1, int x2, int y2, boolean hover, boolean active, boolean primary) {
        if (!active) {
            inset(c, x1, y1, x2, y2, GlassTheme.rimSoft());
        } else if (primary) {
            crimsonFill(c, x1, y1, x2, y2, hover, hover ? GlassTheme.GOLD : GlassTheme.crimsonEdge());
        } else {
            roundedRect(c, x1, y1, x2, y2, 1, GlassTheme.withAlpha(GlassTheme.isLight() ? GlassTheme.GOLD_DARK
                    : GlassTheme.GOLD, hover ? 0xB3 : 0x66));
            if (x2 - x1 < 3 || y2 - y1 < 3) return;
            c.fillGradient(x1 + 1, y1 + 1, x2 - 1, y2 - 1, GlassTheme.buttonTop(), GlassTheme.buttonBot());
            c.fill(x1 + 1, y1 + 1, x2 - 1, y1 + 2, GlassTheme.isLight() ? 0x80FFFFFF : 0x1FFFFFFF);
            if (y2 - y1 >= 6) c.fill(x1 + 1, y2 - 2, x2 - 1, y2 - 1, GlassTheme.isLight() ? 0x1A000000 : 0x40000000);
            if (hover) c.fill(x1 + 1, y1 + 2, x2 - 1, y2 - 2, GlassTheme.rowHover());
        }
    }

    /** Label color matching {@link #button}'s state. */
    public static int buttonText(boolean active, boolean primary) {
        if (!active) return GlassTheme.textMuted();
        return primary ? GlassTheme.INK : GlassTheme.text();
    }

    /** Text-field plate: a recessed well with a gold rim, a pale gold rim when focused. */
    public static void field(DrawContext c, int x1, int y1, int x2, int y2, boolean focused) {
        inset(c, x1, y1, x2, y2, focused ? GlassTheme.ACCENT_SOFT : GlassTheme.slotRim());
    }

    /**
     * A knob drawn as a little snowball: dark outline, snow body, shaded lower-right edge and a
     * glint in the upper-left. Muted grey when {@code on} is false.
     */
    public static void knob(DrawContext c, int x1, int y1, int x2, int y2, boolean on) {
        roundedRect(c, x1, y1, x2, y2, 1, GlassTheme.knobEdge());
        if (x2 - x1 < 4 || y2 - y1 < 4) return;
        roundedRect(c, x1 + 1, y1 + 1, x2 - 1, y2 - 1, 1, on ? GlassTheme.knobOn() : GlassTheme.knobOff());
        int shade = on ? GlassTheme.knobOnShade() : GlassTheme.knobOffShade();
        c.fill(x1 + 2, y2 - 2, x2 - 1, y2 - 1, shade);
        c.fill(x2 - 2, y1 + 2, x2 - 1, y2 - 1, shade);
        c.fill(x1 + 2, y1 + 2, x1 + 3, y1 + 3, 0xFFFFFFFF);
    }

    /** Switch: raised crimson track with the snowball on the right when on; recessed and grey when off. */
    public static void glassSwitch(DrawContext c, int x1, int y1, int x2, int y2, boolean on) {
        if (on) crimsonFill(c, x1, y1, x2, y2, false, GlassTheme.crimsonEdge());
        else inset(c, x1, y1, x2, y2, GlassTheme.slotRim());
        int kd = y2 - y1;
        int kx = on ? x2 - kd : x1;
        knob(c, kx, y1, kx + kd, y2, on);
    }

    /** Slider rail: a recessed groove with a raised crimson fill up to {@code frac} (0..1). Caller draws the knob. */
    public static void sliderTrack(DrawContext c, int x1, int y1, int x2, int y2, float frac) {
        c.fill(x1, y1 - 1, x2, y2 + 1, GlassTheme.slot());
        c.fill(x1, y1 - 1, x2, y1, GlassTheme.slotShadow());
        int fillX2 = x1 + Math.round((x2 - x1) * Math.max(0f, Math.min(1f, frac)));
        if (fillX2 > x1) {
            c.fill(x1, y1, fillX2, y2, GlassTheme.crimsonTop());
            c.fill(x1, y1, fillX2, y1 + 1, GlassTheme.crimsonSheen());
        }
    }

    /** One-pixel accent strip used at the left of HUD rows. */
    public static void accentStrip(DrawContext c, int x, int topY, int h, int tint) {
        c.fill(x, topY, x + 1, topY + h, tint);
    }

    /** Thin scrollbar: a shadow groove and a bevelled gold thumb. */
    public static void scrollbar(DrawContext c, int x, int top, int bottom, int thumbTop, int thumbH) {
        c.fill(x + 1, top, x + 2, bottom, GlassTheme.ruleShadow());
        c.fill(x, thumbTop, x + 1, thumbTop + thumbH, GlassTheme.frameLight());
        c.fill(x + 1, thumbTop, x + 2, thumbTop + thumbH, GlassTheme.GOLD);
        c.fill(x + 2, thumbTop, x + 3, thumbTop + thumbH, GlassTheme.frameDark());
    }

    /**
     * Section heading inside a list: accent label on the left with an engraved rule running to
     * the right edge of the row. {@code centerX}/{@code rowW} describe the row's span.
     */
    public static void sectionDivider(DrawContext c, TextRenderer fr, int centerX, int rowTop, int rowH, int rowW, String label) {
        int x1 = centerX - rowW / 2, x2 = centerX + rowW / 2;
        int ty = rowTop + rowH - fr.fontHeight - 3;
        c.drawText(fr, Text.literal(label), x1 + 2, ty, GlassTheme.sectionLabel(), false);
        int lx = x1 + 2 + fr.getWidth(label) + 6;
        if (lx < x2) rule(c, lx, x2, ty + fr.fontHeight / 2 - 1);
    }
}
