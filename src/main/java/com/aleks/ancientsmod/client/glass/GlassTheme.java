package com.aleks.ancientsmod.client.glass;

import com.aleks.ancientsmod.client.FeatureToggles;

/**
 * Single source of truth for the mod's GUI theme: the palette, the per-mode (dark / light)
 * chrome colors and the seasonal decorations every mod screen and HUD draws through.
 *
 * <p><b>Current season: Christmas</b> (map 6). Deep pine panels, crimson fills (primary
 * buttons, switches, selections, HUD header bands), gold trim and rules, gold titles, snow
 * caps along the top edge of every panel, and light snowfall behind full-screen menus. Item
 * rarity keeps the <em>vanilla</em> chat-code colors.
 *
 * <p><b>Swapping seasons.</b> Everything seasonal lives in this class: the named palette
 * ({@link #PINE}, {@link #CRIMSON}, {@link #GOLD}, {@link #SNOW} ...), the role tokens mapped
 * onto it ({@link #ACCENT}, {@link #BRONZE}, ...), the per-mode chrome methods, and the
 * decoration switches {@link #SNOW_CAPS} / {@link #SNOWFALL}. The previous map-4 "Hearth"
 * values are kept in {@link Hearth}, so going back means re-pointing the role tokens and the
 * chrome methods and turning the decorations off. The dark/light split is driven by
 * {@link FeatureToggles#isGlassLightThemeEnabled()} (dark by default).
 *
 * <p>All colors are packed ARGB ({@code 0xAARRGGBB}) and public, so other client code (the
 * expedition minimap, for one) can match the theme. Drawing primitives live in
 * {@link GlassRender}; the custom widgets ({@link GlassButton}, {@link GlassToggle},
 * {@link GlassSlider}, {@link GlassTextField}) build on both.
 */
public final class GlassTheme {

    private GlassTheme() {}

    // ── Christmas palette (named colors, mode-independent) ──────────────────
    /** Night pine: the RGB of the dark panel body. */
    public static final int PINE_DEEP   = 0xFF0B1F15;
    /** Pine: mid green for wells, tracks and quiet fills. */
    public static final int PINE        = 0xFF1F5A3A;
    /** Holly: bright leaf green, used for success and gains. */
    public static final int HOLLY       = 0xFF7FD66B;
    /** Crimson: fills (primary buttons, switches on, selections, header bands). */
    public static final int CRIMSON     = 0xFFD12F40;
    /** Crimson, lit: hover state of a crimson fill. */
    public static final int CRIMSON_LIT = 0xFFE5485A;
    /** Berry: crimson tuned to read as text on the dark pine panel. */
    public static final int BERRY       = 0xFFF2606B;
    /** Wine: dark crimson for text on the light (snow) panel. */
    public static final int WINE        = 0xFF9E1626;
    /** Gold: trim, frames, rules, scrollbar thumbs. */
    public static final int GOLD        = 0xFFE3B53E;
    /** Gold, pale: clickable text, focus rings, highlights. */
    public static final int GOLD_PALE   = 0xFFFFE6A3;
    /** Gold, warm: numbers, values and titles. */
    public static final int GOLD_WARM   = 0xFFFFCB57;
    /** Gold, dark: trim on the light (snow) panel. */
    public static final int GOLD_DARK   = 0xFF8A6512;
    /** Snow: body text on dark panels, snow caps, snowflakes. */
    public static final int SNOW        = 0xFFF5FAFF;
    /** Ice: the shaded underside of a snow cap. */
    public static final int ICE         = 0xFFC9DDEA;
    /** Frost: secondary text on dark panels. */
    public static final int FROST       = 0xFFD9E8DF;
    /** Lichen: muted text on dark panels. */
    public static final int LICHEN      = 0xFF9DB5A7;
    /** Alarm: errors, destructive actions, warnings. */
    public static final int ALARM       = 0xFFFF6B5E;

    // ── Seasonal decoration switches ─────────────────────────────────────────
    /** Draw a snow cap along the top edge of menu panels and HUD panels. */
    public static final boolean SNOW_CAPS = true;
    /** Draw light snowfall behind full-screen menus (never on the always-on HUDs). */
    public static final boolean SNOWFALL  = true;

    // ── Role tokens (what the screens use) ───────────────────────────────────
    /** Primary brand color: selected items, switches on, primary buttons, checkboxes. */
    public static final int ACCENT      = CRIMSON;
    /** Clickable text, focus rings, highlights. */
    public static final int ACCENT_SOFT = GOLD_PALE;
    /** Frames, rules, separators (the name comes from the Hearth palette; it is gold now). */
    public static final int BRONZE      = GOLD;
    /** Numbers and values only. */
    public static final int VALUE       = GOLD_WARM;
    /** Errors, destructive actions, warnings. */
    public static final int WARN        = ALARM;
    /** Success, gains, "held". */
    public static final int OK          = HOLLY;
    /** Text drawn on an {@link #ACCENT} fill. */
    public static final int INK         = SNOW;

    /**
     * The map-4 "Hearth" palette this theme replaced, kept for the next season swap:
     * Ember primary, Bronze frames, Candle clickable text, Flame numbers, warm charcoal glass
     * (dark panel {@code 0xB81E140F}, HUD {@code 0xA61E140F}; light panel {@code 0xE6E6D3AE}).
     */
    public static final class Hearth {
        private Hearth() {}
        public static final int EMBER  = 0xFFF2862B;
        public static final int CANDLE = 0xFFFFD27A;
        public static final int BRONZE = 0xFFC98A4B;
        public static final int FLAME  = 0xFFFFA552;
        public static final int CINDER = 0xFFFF6B4F;
        public static final int MOSS   = 0xFFB5D65E;
        public static final int INK    = 0xFF24130A;
    }

    /** True when the player has flipped the glass to its light (snow) variant. */
    public static boolean isLight() { return FeatureToggles.isGlassLightThemeEnabled(); }

    // ── Per-mode chrome ──────────────────────────────────────────────────────
    // Menu panels sit over a real blurred backdrop, so they stay translucent. HUD panels float
    // over the live world with no blur, so they are a little more opaque for legibility.
    // The surface is flat: panelTop == panelBot and gloss is fully transparent, so older call
    // sites that still draw a gradient or gloss band render as a plain flat panel.
    public static int panelTop()   { return isLight() ? 0xE8E9F1EC : withAlpha(PINE_DEEP, 0xC4); }
    public static int panelBot()   { return panelTop(); }
    public static int hudTop()     { return isLight() ? 0xE0E9F1EC : withAlpha(PINE_DEEP, 0xB0); }
    public static int hudBot()     { return hudTop(); }
    /** Panel frame: gold trim. */
    public static int rim()        { return isLight() ? withAlpha(GOLD_DARK, 0x99) : withAlpha(GOLD, 0x8C); }
    public static int rimSoft()    { return isLight() ? withAlpha(GOLD_DARK, 0x4D) : withAlpha(GOLD, 0x40); }
    public static int gloss()      { return 0x00FFFFFF; }
    public static int glossLine()  { return 0x00FFFFFF; }
    public static int innerShadow(){ return 0x00000000; }
    public static int text()       { return isLight() ? 0xFF0E2618 : SNOW; }
    public static int textDim()    { return isLight() ? 0xFF2C4A38 : FROST; }
    public static int textMuted()  { return isLight() ? 0xFF5A7364 : LICHEN; }
    public static int slot()       { return isLight() ? 0x1F0E2618 : 0x4D000000; }
    public static int slotRim()    { return isLight() ? withAlpha(GOLD_DARK, 0x40) : withAlpha(GOLD, 0x33); }
    public static int rowHover()   { return isLight() ? 0x1F0E2618 : 0x1AF5FAFF; }
    /** Hairline rule between groups (gold, translucent). */
    public static int rule()       { return isLight() ? withAlpha(GOLD_DARK, 0x59) : withAlpha(GOLD, 0x4D); }
    /** Fill behind the selected item in a list or sidebar. */
    public static int selected()   { return withAlpha(ACCENT, isLight() ? 0x40 : 0x59); }
    /** Full-screen tint drawn over the blurred backdrop behind a menu. */
    public static int scrim()      { return isLight() ? 0x33E9F1EC : 0x4D04140C; }
    /** Section headings inside lists. */
    public static int sectionLabel() { return isLight() ? WINE : BERRY; }
    /** Accent-colored text (a highlighted name or pick): crimson tuned to read on the panel. */
    public static int accentText() { return isLight() ? WINE : BERRY; }
    /** Screen, panel and HUD titles. */
    public static int title()      { return isLight() ? WINE : GOLD_WARM; }
    /** Translucent crimson wash for header strips (HUD header bands). */
    public static int headerWash() { return withAlpha(ACCENT, isLight() ? 0x2E : 0x4D); }
    /** Darker side column (the settings sidebar) inside a panel. */
    public static int sidebar()    { return isLight() ? 0x1A0E2618 : 0x40000000; }
    /** Primary (accent) button fill on hover. */
    public static int accentHover(){ return CRIMSON_LIT; }
    /** Switch track when off. */
    public static int switchOff()  { return isLight() ? 0x330E2618 : 0x40D9E8DF; }
    /** Switch knob when on / off, and the slider knob. */
    public static int knobOn()     { return SNOW; }
    public static int knobOff()    { return isLight() ? 0xFF7A8C80 : 0xFFA9BCB0; }
    /** Snow cap fill and its shaded underside. */
    public static int snow()       { return isLight() ? 0xFFFFFFFF : SNOW; }
    public static int snowShade()  { return isLight() ? 0xFFB7CCDA : ICE; }

    // ── Helpers ──────────────────────────────────────────────────────────────
    public static int withAlpha(int color, int alpha) {
        return ((alpha & 0xFF) << 24) | (color & 0x00FFFFFF);
    }

    /** Scale a color's existing alpha by a 0..100 percentage (RGB preserved). */
    public static int scaleAlpha(int color, int percent) {
        int p = percent < 0 ? 0 : percent > 100 ? 100 : percent;
        int a = ((color >>> 24) & 0xFF) * p / 100;
        return (a << 24) | (color & 0x00FFFFFF);
    }

    /** Per-channel ARGB interpolation, t clamped to [0,1]. */
    public static int lerp(int a, int b, float t) {
        t = t < 0 ? 0 : t > 1 ? 1 : t;
        int aa = (a >>> 24) & 0xFF, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int ra = Math.round(aa + (ba - aa) * t);
        int rr = Math.round(ar + (br - ar) * t);
        int rg = Math.round(ag + (bg - ag) * t);
        int rb = Math.round(ab + (bb - ab) * t);
        return (ra << 24) | (rr << 16) | (rg << 8) | rb;
    }

    /**
     * Map a rarity name (ShardRarity / LootRarity, any case) to its <em>vanilla</em>
     * chat-code color so the mod matches the server exactly. Unknown → light gray.
     */
    public static int rarityColor(String name) {
        if (name == null) return 0xFFAAAAAA;
        switch (name.trim().toLowerCase()) {
            case "common": case "simple":      return 0xFFAAAAAA; // §7
            case "uncommon":                   return 0xFF55FF55; // §a
            case "elite":                      return 0xFF5555FF; // §9
            case "rare": case "divine":        return 0xFF55FFFF; // §b
            case "ultimate":                   return 0xFFFFFF55; // §e
            case "legendary":                  return 0xFFFFAA00; // §6
            case "godly":                      return 0xFFFF5555; // §c
            case "epic": case "mythic":        return 0xFFFF55FF; // §d
            case "exceptional":                return 0xFFFFFFFF; // §f
            default:                           return 0xFFAAAAAA;
        }
    }
}
