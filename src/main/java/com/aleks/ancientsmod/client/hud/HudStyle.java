package com.aleks.ancientsmod.client.hud;

import com.aleks.ancientsmod.client.glass.GlassRender;
import com.aleks.ancientsmod.client.glass.GlassTheme;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/**
 * Shared chrome rendering + per-widget look settings.
 *
 * <p>Used by {@link BoosterHud}, {@link EventsHud} and {@link CooldownsHud} so
 * background / border / header strip and the compact-mode geometry stay
 * identical across widgets. Each widget passes its {@code id} so the
 * background opacity, compact flag and hide-header flag read from
 * {@link HudSettings} can vary per widget.
 */
public final class HudStyle {

    // ── Setting keys ─────────────────────────────────────────────────────────
    public static final String KEY_HIDE_HEADER = "hide_header";
    public static final String KEY_HIDE_BORDER = "hide_border";
    public static final String KEY_BG_OPACITY  = "bg_opacity";
    public static final String KEY_COMPACT     = "compact";
    /** When ON, the HUD renders its chrome (header strip) even with no rows — useful for confirming it's wired. */
    public static final String KEY_ALWAYS_SHOW = "always_show";

    public static final int DEFAULT_OPACITY = 90; // percent of base alpha

    // ── Chrome colors ────────────────────────────────────────────────────────
    // The panel, rim, header band and header text come from GlassTheme at draw time (they
    // follow dark/light mode and the season). TIME_COLOR is fixed because a few callers draw it
    // straight over the world or the hotbar.
    /** Muted secondary text for timers and secondary values. */
    public static final int TIME_COLOR   = GlassTheme.LICHEN;

    // ── Layout constants (normal / compact) ──────────────────────────────────
    private static final int PADDING_X_NORMAL  = 6;
    private static final int PADDING_X_COMPACT = 3;
    private static final int PADDING_Y_NORMAL  = 4;
    private static final int PADDING_Y_COMPACT = 2;
    private static final int HEADER_H_NORMAL   = 13;
    private static final int HEADER_H_COMPACT  = 10;
    private static final int ROW_H_NORMAL      = 12;
    private static final int ROW_H_COMPACT     = 10;
    private static final int COLUMN_GAP_NORMAL = 10;
    private static final int COLUMN_GAP_COMPACT = 6;
    private static final int STRIP_W           = 1;
    private static final int STRIP_GAP_NORMAL  = 5;
    private static final int STRIP_GAP_COMPACT = 3;

    private HudStyle() {}

    // ── Setting accessors ────────────────────────────────────────────────────
    public static boolean isHeaderHidden(String widgetId) {
        return HudSettings.getBoolean(widgetId, KEY_HIDE_HEADER, false);
    }

    public static boolean isBorderHidden(String widgetId) {
        return HudSettings.getBoolean(widgetId, KEY_HIDE_BORDER, false);
    }

    public static int bgOpacity(String widgetId) {
        return Math.max(0, Math.min(100, HudSettings.getInt(widgetId, KEY_BG_OPACITY, DEFAULT_OPACITY)));
    }

    public static boolean isCompact(String widgetId) {
        return HudSettings.getBoolean(widgetId, KEY_COMPACT, false);
    }

    public static boolean isAlwaysShown(String widgetId) {
        return HudSettings.getBoolean(widgetId, KEY_ALWAYS_SHOW, false);
    }

    public static int padX(String widgetId)    { return isCompact(widgetId) ? PADDING_X_COMPACT : PADDING_X_NORMAL; }
    public static int padY(String widgetId)    { return isCompact(widgetId) ? PADDING_Y_COMPACT : PADDING_Y_NORMAL; }
    public static int headerH(String widgetId) { return isCompact(widgetId) ? HEADER_H_COMPACT : HEADER_H_NORMAL; }
    public static int rowH(String widgetId)    { return isCompact(widgetId) ? ROW_H_COMPACT : ROW_H_NORMAL; }
    public static int columnGap(String widgetId) { return isCompact(widgetId) ? COLUMN_GAP_COMPACT : COLUMN_GAP_NORMAL; }
    public static int stripW()                 { return STRIP_W; }
    public static int stripGap(String widgetId) { return isCompact(widgetId) ? STRIP_GAP_COMPACT : STRIP_GAP_NORMAL; }

    /** Effective height contribution of the header strip (0 if hidden). */
    public static int effectiveHeaderH(String widgetId) {
        return isHeaderHidden(widgetId) ? 0 : headerH(widgetId);
    }

    /**
     * Multiply the alpha channel of a base color by the widget's opacity
     * setting. RGB is preserved exactly.
     */
    public static int applyOpacity(int baseColor, String widgetId) {
        int op = bgOpacity(widgetId);
        int alpha = ((baseColor >>> 24) & 0xFF) * op / 100;
        return (alpha << 24) | (baseColor & 0x00FFFFFF);
    }

    /**
     * Draw the panel chrome (gradient background, hairline border, optional
     * header). Returns the y-coordinate at which the first content row should
     * be drawn.
     */
    public static int drawChrome(DrawContext ctx, TextRenderer fr, String widgetId,
                                 int w, int h, String headerLabel) {
        int op = bgOpacity(widgetId);
        int r = Math.min(GlassRender.RADIUS, Math.min(w, h) / 2);

        // Flat glass panel. No real backdrop blur: the always-on HUDs render every frame with
        // the world live, so the per-frame cost stays at plain fills.
        GlassRender.roundedRect(ctx, 0, 0, w, h, r, GlassTheme.scaleAlpha(GlassTheme.hudTop(), op));

        if (!isBorderHidden(widgetId)) {
            GlassRender.roundedBorder(ctx, 0, 0, w, h, r, GlassTheme.scaleAlpha(GlassTheme.rim(), op));
        }

        int contentY;
        if (!isHeaderHidden(widgetId)) {
            int hh = headerH(widgetId);
            // Crimson band behind the header, gold rule under it, title on top.
            ctx.fill(1, 1, w - 1, hh, GlassTheme.scaleAlpha(GlassTheme.headerWash(), op));
            ctx.fill(1, hh, w - 1, hh + 1, GlassTheme.scaleAlpha(GlassTheme.rule(), op));
            ctx.drawText(fr, Text.literal(headerLabel), padX(widgetId),
                    (hh - fr.fontHeight) / 2 + 1, GlassTheme.title(), true);
            contentY = hh + padY(widgetId);
        } else {
            // No header: content starts at the top with regular vertical padding.
            contentY = padY(widgetId);
        }
        // Static snow on the top edge (a few fills, nothing animated on the always-on HUDs).
        // Compact mode puts text one pixel under the edge, so it skips the drips there.
        GlassRender.snowCap(ctx, 0, 0, w, op, !isCompact(widgetId));
        return contentY;
    }
}
