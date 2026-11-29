package com.aleks.ancientsmod.client.glass;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/**
 * Drawing primitives for the mod's glass GUI. {@link DrawContext} has no rounded-rect or blur
 * helper, so everything here is built from axis-aligned {@code fill}/{@code fillGradient} spans
 * plus the public {@link DrawContext#applyBlur()}.
 *
 * <p>Corners are a single notched pixel, not a stepped quarter-circle: at GUI scale a stepped
 * curve reads as jagged against the pixel font, while one missing corner pixel reads as a crisp,
 * deliberate edge. The {@code rounded*} names and {@code r} parameters are kept so existing call
 * sites compile; any {@code r > 0} draws the notch, {@code r == 0} draws a square box.
 *
 * <p>The surface is flat: no gloss bands, no inner shadows. Colors come from {@link GlassTheme}
 * so dark/light mode is automatic. The seasonal decorations ({@link #snowCap} on panel tops and
 * {@link #snowfall} behind menus) are switched by {@link GlassTheme#SNOW_CAPS} and
 * {@link GlassTheme#SNOWFALL}; both are a handful of plain fills, never a texture or a shader.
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

    // ── Composite glass surfaces ─────────────────────────────────────────────

    /**
     * Real blurred backdrop + scrim behind a full-screen menu. Call before drawing panels.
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

    /** Glass panel for a click-open menu (translucent, blur reads through), snow-capped. */
    public static void panel(DrawContext c, int x, int y, int w, int h) {
        panelBody(c, x, y, x + w, y + h, GlassTheme.panelTop(), GlassTheme.rim());
        snowCap(c, x, y, x + w, 100);
    }

    /**
     * Glass panel for an always-on HUD, alpha-scaled by {@code opacityPct} (0..100). Panels at
     * least 16px tall get a snow cap; small tags and chips stay plain.
     */
    public static void hudPanel(DrawContext c, int x, int y, int w, int h, int opacityPct) {
        panelBody(c, x, y, x + w, y + h,
                GlassTheme.scaleAlpha(GlassTheme.hudTop(), opacityPct),
                GlassTheme.scaleAlpha(GlassTheme.rim(), opacityPct));
        if (h >= 16) snowCap(c, x, y, x + w, Math.max(opacityPct, 60));
    }

    // ── Seasonal decorations ─────────────────────────────────────────────────

    /** Cheap integer hash: the same input always gives the same, well-scattered output. */
    private static int hash(int v) {
        v ^= v >>> 16; v *= 0x7FEB352D;
        v ^= v >>> 15; v *= 0x846CA68B;
        v ^= v >>> 16;
        return v;
    }

    /**
     * Snow resting on the top edge of a panel spanning {@code x1..x2} whose top row is
     * {@code y}: a two-pixel band over the top rim, soft mounds rising up to two pixels above it
     * and short drips hanging one or two pixels into the panel. The shape is keyed to the
     * panel's width, not the frame time, so it stays put; it costs about one fill per 5px of
     * width. {@code alphaPct} fades it with a HUD's background opacity (0 draws nothing).
     */
    public static void snowCap(DrawContext c, int x1, int y, int x2, int alphaPct) {
        snowCap(c, x1, y, x2, alphaPct, true);
    }

    /**
     * {@link #snowCap(DrawContext, int, int, int, int)} with the shaded lip and drips optional:
     * pass {@code drips = false} where text sits within two pixels of the top edge.
     */
    public static void snowCap(DrawContext c, int x1, int y, int x2, int alphaPct, boolean drips) {
        if (!GlassTheme.SNOW_CAPS || alphaPct <= 0 || x2 - x1 < 8) return;
        int snow = GlassTheme.scaleAlpha(GlassTheme.snow(), alphaPct);
        int shade = GlassTheme.scaleAlpha(GlassTheme.snowShade(), alphaPct);
        // Band: covers the top rim and the pixel above it.
        c.fill(x1 + 1, y - 1, x2 - 1, y + 1, snow);
        // Faint shaded lip under the band, so the snow reads as sitting on the frame.
        if (drips) c.fill(x1 + 1, y + 1, x2 - 1, y + 2, GlassTheme.scaleAlpha(shade, 45));
        int seed = (x2 - x1) * 31;
        int x = x1 + 2;
        int i = 0;
        while (x < x2 - 3) {
            int h = hash(seed + i++);
            int len = 3 + (h & 7);                    // mound 3..10 px
            int gap = 2 + ((h >>> 3) & 7);            // gap 2..9 px
            int end = Math.min(x + len, x2 - 2);
            c.fill(x, y - 2, end, y - 1, snow);
            if (((h >>> 6) & 3) == 0 && end - x >= 5) {
                c.fill(x + 1, y - 3, end - 1, y - 2, snow);   // a taller drift now and then
            }
            if (drips && ((h >>> 9) & 3) == 0) {
                int dx = x + ((h >>> 11) % Math.max(1, end - x));
                int depth = 1 + ((h >>> 14) & 1);
                c.fill(dx, y + 1, dx + 1 + ((h >>> 15) & 1), y + 1 + depth, shade);   // drip
            }
            x = end + gap;
        }
    }

    /**
     * Light snowfall over a full-screen menu backdrop: 20 to 90 one- and two-pixel flakes
     * drifting down. Each flake is one fill, placed from the clock and a fixed per-flake hash,
     * so there is no state to keep and nothing is allocated. Menus only: the always-on HUDs
     * never call this.
     */
    public static void snowfall(DrawContext c, int width, int height) {
        if (!GlassTheme.SNOWFALL || width <= 0 || height <= 0) return;
        float t = (System.nanoTime() / 1_000_000L % 3_600_000L) / 1000f;
        int count = Math.max(20, Math.min(90, width * height / 6000));
        int span = height + 8;
        for (int i = 0; i < count; i++) {
            int h = hash(0x5EED + i * 7919);
            int size = ((h >>> 5) & 3) == 0 ? 2 : 1;
            float speed = (size == 2 ? 14f : 9f) + (h & 15);
            float x0 = ((h >>> 8) & 0xFFFF) / 65535f * width;
            float y0 = ((h >>> 16) & 0x3FF) / 1023f * span;
            float phase = ((h >>> 24) & 0xFF) / 255f * 6.2832f;
            int fy = (int) ((y0 + t * speed) % span) - 4;
            int fx = (int) (x0 + Math.sin(t * 0.7f + phase) * 5f);
            int alpha = size == 2 ? 0xCC : 0x8C;
            c.fill(fx, fy, fx + size, fy + size, GlassTheme.withAlpha(GlassTheme.SNOW, alpha));
        }
    }

    private static void panelBody(DrawContext c, int x1, int y1, int x2, int y2, int body, int rim) {
        roundedRect(c, x1, y1, x2, y2, 1, body);
        roundedBorder(c, x1, y1, x2, y2, 1, rim);
    }

    /** Recessed slot (item cells, search fields, inner wells). */
    public static void slot(DrawContext c, int x1, int y1, int x2, int y2) {
        roundedRect(c, x1, y1, x2, y2, 1, GlassTheme.slot());
        roundedBorder(c, x1, y1, x2, y2, 1, GlassTheme.slotRim());
    }

    /** A list row plate. Transparent at rest, a soft tint when hovered. */
    public static void row(DrawContext c, int x1, int y1, int x2, int y2, boolean hover) {
        if (hover) roundedRect(c, x1, y1, x2, y2, 1, GlassTheme.rowHover());
    }

    /** Selected item in a list or sidebar: accent tint with an accent rim. */
    public static void selected(DrawContext c, int x1, int y1, int x2, int y2) {
        roundedRect(c, x1, y1, x2, y2, 1, GlassTheme.selected());
        roundedBorder(c, x1, y1, x2, y2, 1, GlassTheme.withAlpha(GlassTheme.ACCENT, 0x80));
    }

    /** Hairline horizontal rule in the theme's trim color. */
    public static void rule(DrawContext c, int x1, int x2, int y) {
        c.fill(x1, y, x2, y + 1, GlassTheme.rule());
    }

    /** Hairline vertical rule in the theme's trim color. */
    public static void vrule(DrawContext c, int x, int y1, int y2) {
        c.fill(x, y1, x + 1, y2, GlassTheme.rule());
    }

    /** Generic button body (no label; caller draws text centered via {@link #buttonText}). */
    public static void button(DrawContext c, int x1, int y1, int x2, int y2, boolean hover, boolean active, boolean primary) {
        if (!active) {
            roundedRect(c, x1, y1, x2, y2, 1, GlassTheme.slot());
            roundedBorder(c, x1, y1, x2, y2, 1, GlassTheme.rimSoft());
        } else if (primary) {
            roundedRect(c, x1, y1, x2, y2, 1, hover ? GlassTheme.accentHover() : GlassTheme.ACCENT);
            c.fill(x1 + 1, y1, x2 - 1, y1 + 1, GlassTheme.withAlpha(GlassTheme.GOLD, 0xB3));
        } else {
            roundedRect(c, x1, y1, x2, y2, 1, hover ? GlassTheme.rowHover() : GlassTheme.slot());
            roundedBorder(c, x1, y1, x2, y2, 1, hover ? GlassTheme.rim() : GlassTheme.rimSoft());
        }
    }

    /** Label color matching {@link #button}'s state. */
    public static int buttonText(boolean active, boolean primary) {
        if (!active) return GlassTheme.textMuted();
        return primary ? GlassTheme.INK : GlassTheme.text();
    }

    /** Text-field plate; highlight rim when focused. */
    public static void field(DrawContext c, int x1, int y1, int x2, int y2, boolean focused) {
        roundedRect(c, x1, y1, x2, y2, 1, GlassTheme.slot());
        roundedBorder(c, x1, y1, x2, y2, 1, focused ? GlassTheme.ACCENT_SOFT : GlassTheme.slotRim());
    }

    /** Switch: crimson track with a snow knob on the right when on, muted knob on the left when off. */
    public static void glassSwitch(DrawContext c, int x1, int y1, int x2, int y2, boolean on) {
        roundedRect(c, x1, y1, x2, y2, 1, on ? GlassTheme.ACCENT : GlassTheme.switchOff());
        int kd = (y2 - y1) - 2;
        int kw = Math.max(kd, (x2 - x1) / 2 - 2);
        int kx = on ? x2 - 1 - kw : x1 + 1;
        roundedRect(c, kx, y1 + 1, kx + kw, y2 - 1, 1,
                on ? GlassTheme.knobOn() : GlassTheme.knobOff());
    }

    /** Slider rail with accent fill up to {@code frac} (0..1). Caller draws the knob. */
    public static void sliderTrack(DrawContext c, int x1, int y1, int x2, int y2, float frac) {
        c.fill(x1, y1, x2, y2, GlassTheme.slot());
        int fillX2 = x1 + Math.round((x2 - x1) * Math.max(0f, Math.min(1f, frac)));
        if (fillX2 > x1) c.fill(x1, y1, fillX2, y2, GlassTheme.ACCENT);
    }

    /** One-pixel accent strip used at the left of HUD rows. */
    public static void accentStrip(DrawContext c, int x, int topY, int h, int tint) {
        c.fill(x, topY, x + 1, topY + h, tint);
    }

    /** Thin scrollbar (track + trim-colored thumb). */
    public static void scrollbar(DrawContext c, int x, int top, int bottom, int thumbTop, int thumbH) {
        c.fill(x + 1, top, x + 2, bottom, GlassTheme.rule());
        c.fill(x, thumbTop, x + 3, thumbTop + thumbH, GlassTheme.withAlpha(GlassTheme.BRONZE, 0xCC));
    }

    /**
     * Section heading inside a list: accent label on the left with a trim hairline running to
     * the right edge of the row. {@code centerX}/{@code rowW} describe the row's span.
     */
    public static void sectionDivider(DrawContext c, TextRenderer fr, int centerX, int rowTop, int rowH, int rowW, String label) {
        int x1 = centerX - rowW / 2, x2 = centerX + rowW / 2;
        int ty = rowTop + rowH - fr.fontHeight - 3;
        c.drawText(fr, Text.literal(label), x1 + 2, ty, GlassTheme.sectionLabel(), false);
        int lx = x1 + 2 + fr.getWidth(label) + 6;
        if (lx < x2) rule(c, lx, x2, ty + fr.fontHeight / 2);
    }
}
