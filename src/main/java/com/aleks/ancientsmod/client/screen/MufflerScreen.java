package com.aleks.ancientsmod.client.screen;

import com.aleks.ancientsmod.client.muffler.MufflerCapture;
import com.aleks.ancientsmod.client.muffler.MufflerCatalog;
import com.aleks.ancientsmod.client.muffler.MufflerSettings;
import com.aleks.ancientsmod.client.glass.GlassButton;
import com.aleks.ancientsmod.client.glass.GlassRender;
import com.aleks.ancientsmod.client.glass.GlassScrollbar;
import com.aleks.ancientsmod.client.glass.GlassTextField;
import com.aleks.ancientsmod.client.glass.GlassTheme;
import com.aleks.ancientsmod.client.glass.GlassToggle;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Sound &amp; Particle Muffler screen. A tabbed, searchable, virtualized list:
 *
 * <ul>
 *   <li><b>Sounds</b> / <b>Particles</b> — curated game-system groups. Sounds get
 *       a 0–100% volume slider (0 = muted); particles get an ON/OFF pill.</li>
 *   <li><b>Server FX</b> — one-click bundles that mute the vanilla ids a given
 *       server event/ability emits.</li>
 *   <li><b>Recent</b> — everything that's played since the screen opened; click to
 *       mute whatever just annoyed you.</li>
 *   <li><b>Advanced</b> — every registered sound / particle id, for power users.</li>
 * </ul>
 *
 * <p>Rows are custom-drawn (not per-row widgets) and only the visible slice is
 * rendered/hit-tested, so the Advanced tab scales to the full ~1500-id registry
 * without lag. State lives in {@link MufflerSettings} and is read live by the
 * sound/particle mixins, so changes take effect the instant you drag a slider.
 *
 * <p>Layout follows the shared flat-glass look: left-aligned title with the muted counts
 * beside it and a bronze rule under the header, a tab strip with an ember plate on the active
 * tab, plain section labels with a hairline, and a footer with Done on the right.
 */
public final class MufflerScreen extends Screen {

    private enum Tab {
        SOUNDS("Sounds"), PARTICLES("Particles"), SERVER_FX("Server FX"),
        RECENT("Recent"), ADVANCED("Advanced");
        final String label;
        Tab(String label) { this.label = label; }
    }

    private enum Kind { HEADER, SOUND, PARTICLE, BUNDLE, RECENT_SOUND, RECENT_PARTICLE }

    private static final class Row {
        Kind kind;
        String label;
        String search;          // lowercased label + id, for filtering
        Identifier id;          // SOUND / PARTICLE / RECENT_*
        MufflerCatalog.Bundle bundle; // BUNDLE
        String note;            // optional hover note (bundle / advanced)
        int count;              // RECENT_* hit count
        Row(Kind kind) { this.kind = kind; }
    }

    private static final int ROW_H = 22;
    private static final int TRACK_W = 104;
    private static final int PILL_W = 54;
    private static final int BTN_W = 58;
    private static final int PAD = 10;
    /** Top edge of the glass panel; everything else hangs off it with {@link #PAD} insets. */
    private static final int PANEL_TOP = 6;
    private static final int TITLE_Y = PANEL_TOP + PAD;
    private static final int TAB_Y = TITLE_Y + 18;
    private static final int TAB_H = 16;
    private static final int HEADER_Y = TAB_Y + TAB_H + 6;
    private static final int FOOTER_H = 30;

    private static final int RED = GlassTheme.WARN;
    private static final int GREEN = GlassTheme.OK;

    private final Screen parent;

    private Tab activeTab = Tab.SOUNDS;
    private final List<Row> rows = new ArrayList<>();
    private GlassTextField search;
    private int scrollY;
    private long lastRecentRebuild;

    // Layout metrics (recomputed each frame / on init).
    private int contentW, cx, left, right, viewTop, viewBottom;

    // Active slider drag.
    private Identifier draggingSound;
    private final GlassScrollbar scrollbar = new GlassScrollbar();

    public MufflerScreen(Screen parent) {
        super(Text.literal("Sound & Particle Muffler"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        computeMetrics();
        MufflerCapture.setActive(true);

        // Master ON/OFF.
        addDrawableChild(new GlassToggle(left, HEADER_Y, 120, 20, "Muffler",
                MufflerSettings.isEnabled(), MufflerSettings::setEnabled));

        // Clear-all.
        addDrawableChild(new GlassButton(right - 80, HEADER_Y, 80, 20, Text.literal("Clear all"), () -> {
            MufflerSettings.clearAll();
            rebuildRows();
        }));

        // Search field (between master and clear).
        int searchX = left + 128;
        int searchW = (right - 84) - searchX;
        search = new GlassTextField(this.textRenderer, searchX, HEADER_Y, Math.max(60, searchW), 20,
                Text.literal("Search"));
        search.setPlaceholder(Text.literal("Search…"));
        search.setChangedListener(s -> { scrollY = 0; rebuildRows(); });
        addDrawableChild(search);

        // Done, bottom right of the footer.
        addDrawableChild(new GlassButton(right - 60, this.height - PANEL_TOP - PAD - 16, 60, 16,
                Text.translatable("gui.done"), this::close).primary());

        rebuildRows();
    }

    private void computeMetrics() {
        contentW = Math.min(440, this.width - 60);
        cx = this.width / 2;
        left = cx - contentW / 2;
        right = cx + contentW / 2;
        viewTop = HEADER_Y + 20 + 8;
        viewBottom = this.height - PANEL_TOP - FOOTER_H - 2;
    }

    // ── Row building ─────────────────────────────────────────────────────────

    private String query() {
        if (search == null) return "";
        String s = search.getText();
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }

    private void rebuildRows() {
        rows.clear();
        String q = query();
        switch (activeTab) {
            case SOUNDS -> {
                for (MufflerCatalog.SoundGroup g : MufflerCatalog.soundGroups()) {
                    addGroup(g.name(), () -> {
                        for (MufflerCatalog.SoundEntry e : g.entries()) {
                            addSoundRow(e.id(), e.friendly(), q);
                        }
                    }, q, hasSoundMatch(g, q));
                }
            }
            case PARTICLES -> {
                for (MufflerCatalog.ParticleGroup g : MufflerCatalog.particleGroups()) {
                    addGroup(g.name(), () -> {
                        for (MufflerCatalog.ParticleEntry e : g.entries()) {
                            addParticleRow(e.id(), e.friendly(), q);
                        }
                    }, q, hasParticleMatch(g, q));
                }
            }
            case SERVER_FX -> {
                addHeader("One click mutes the vanilla sounds & particles an event uses");
                for (MufflerCatalog.Bundle b : MufflerCatalog.serverFx()) {
                    String hay = (b.name() + " " + b.note()).toLowerCase(Locale.ROOT);
                    if (!q.isEmpty() && !hay.contains(q)) continue;
                    Row r = new Row(Kind.BUNDLE);
                    r.bundle = b;
                    r.label = b.name();
                    r.note = b.note();
                    rows.add(r);
                }
            }
            case RECENT -> buildRecentRows(q);
            case ADVANCED -> {
                addGroup("All sounds (" + MufflerCatalog.allSoundIds().size() + ")", () -> {
                    for (Identifier id : MufflerCatalog.allSoundIds()) {
                        addSoundRow(id, id.toString(), q);
                    }
                }, q, q.isEmpty() || MufflerCatalog.allSoundIds().stream().anyMatch(i -> matches(i.toString(), q)));
                addGroup("All particles (" + MufflerCatalog.allParticleIds().size() + ")", () -> {
                    for (Identifier id : MufflerCatalog.allParticleIds()) {
                        addParticleRow(id, id.toString(), q);
                    }
                }, q, q.isEmpty() || MufflerCatalog.allParticleIds().stream().anyMatch(i -> matches(i.toString(), q)));
            }
        }
        clampScroll();
    }

    private void buildRecentRows(String q) {
        lastRecentRebuild = System.currentTimeMillis();
        List<MufflerCapture.Entry> sounds = MufflerCapture.recentSounds();
        List<MufflerCapture.Entry> particles = MufflerCapture.recentParticles();
        if (sounds.isEmpty() && particles.isEmpty()) {
            addHeader("Nothing captured yet. Play the game with this open");
            return;
        }
        if (!sounds.isEmpty()) {
            addHeader("Recent sounds");
            for (MufflerCapture.Entry e : sounds) {
                if (!q.isEmpty() && !matches(e.id.toString(), q)) continue;
                Row r = new Row(Kind.RECENT_SOUND);
                r.id = e.id;
                r.label = e.id.toString();
                r.count = e.count;
                rows.add(r);
            }
        }
        if (!particles.isEmpty()) {
            addHeader("Recent particles");
            for (MufflerCapture.Entry e : particles) {
                if (!q.isEmpty() && !matches(e.id.toString(), q)) continue;
                Row r = new Row(Kind.RECENT_PARTICLE);
                r.id = e.id;
                r.label = e.id.toString();
                r.count = e.count;
                rows.add(r);
            }
        }
    }

    private interface RowAdder { void add(); }

    /** Add a header + its rows, but only if the group has at least one matching row. */
    private void addGroup(String name, RowAdder body, String q, boolean anyMatch) {
        if (!anyMatch) return;
        addHeader(name);
        body.add();
    }

    private void addHeader(String text) {
        Row r = new Row(Kind.HEADER);
        r.label = text;
        rows.add(r);
    }

    private void addSoundRow(Identifier id, String friendly, String q) {
        if (!q.isEmpty() && !matches(friendly + " " + id, q)) return;
        Row r = new Row(Kind.SOUND);
        r.id = id;
        r.label = friendly;
        r.note = id.toString();
        rows.add(r);
    }

    private void addParticleRow(Identifier id, String friendly, String q) {
        if (!q.isEmpty() && !matches(friendly + " " + id, q)) return;
        Row r = new Row(Kind.PARTICLE);
        r.id = id;
        r.label = friendly;
        r.note = id.toString();
        rows.add(r);
    }

    private static boolean matches(String hay, String q) {
        return hay.toLowerCase(Locale.ROOT).contains(q);
    }

    private boolean hasSoundMatch(MufflerCatalog.SoundGroup g, String q) {
        if (q.isEmpty()) return !g.entries().isEmpty();
        for (MufflerCatalog.SoundEntry e : g.entries()) {
            if (matches(e.friendly() + " " + e.id(), q)) return true;
        }
        return false;
    }

    private boolean hasParticleMatch(MufflerCatalog.ParticleGroup g, String q) {
        if (q.isEmpty()) return !g.entries().isEmpty();
        for (MufflerCatalog.ParticleEntry e : g.entries()) {
            if (matches(e.friendly() + " " + e.id(), q)) return true;
        }
        return false;
    }

    // ── Scroll ───────────────────────────────────────────────────────────────

    private int contentHeight() { return rows.size() * ROW_H; }

    private int maxScroll() { return Math.max(0, contentHeight() - (viewBottom - viewTop)); }

    private void clampScroll() {
        scrollY = Math.max(0, Math.min(scrollY, maxScroll()));
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horiz, double vert) {
        scrollY -= (int) Math.round(vert * ROW_H);
        clampScroll();
        return true;
    }

    // ── Rendering ────────────────────────────────────────────────────────────

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        computeMetrics();
        // Live-refresh the Recent tab a few times a second.
        if (activeTab == Tab.RECENT && System.currentTimeMillis() - lastRecentRebuild > 300) {
            int prev = scrollY;
            rebuildRows();
            scrollY = prev;
            clampScroll();
        }

        GlassRender.menuBackdrop(ctx, this.width, this.height);
        GlassRender.panel(ctx, left - PAD, PANEL_TOP, (right - left) + 2 * PAD, this.height - 2 * PANEL_TOP);

        super.render(ctx, mouseX, mouseY, delta);

        // Title with the muted counts as meta beside it, bronze rule under the header.
        ctx.drawText(this.textRenderer, this.title, left, TITLE_Y, GlassTheme.title(), !GlassTheme.isLight());
        String meta = "Muted: " + MufflerSettings.mutedSoundCount() + " sounds, "
                + MufflerSettings.mutedParticleCount() + " particles";
        int metaX = left + this.textRenderer.getWidth(this.title) + 8;
        ctx.drawText(this.textRenderer, Text.literal(this.textRenderer.trimToWidth(meta, right - metaX)),
                metaX, TITLE_Y, GlassTheme.textMuted(), false);
        GlassRender.rule(ctx, left - PAD + 1, right + PAD - 1, TITLE_Y + 12);

        // Footer: rule + hint on the left (Done is a drawable child on the right).
        int footY = this.height - PANEL_TOP - FOOTER_H;
        GlassRender.rule(ctx, left - PAD + 1, right + PAD - 1, footY);
        ctx.drawText(this.textRenderer, Text.literal("Changes save instantly"),
                left, footY + 7, GlassTheme.textMuted(), false);

        drawTabs(ctx, mouseX, mouseY);
        drawRows(ctx, mouseX, mouseY);
    }

    private void drawTabs(DrawContext ctx, int mouseX, int mouseY) {
        Tab[] tabs = Tab.values();
        int tabW = contentW / tabs.length;
        for (int i = 0; i < tabs.length; i++) {
            int tx = left + i * tabW;
            int tw = (i == tabs.length - 1) ? (right - tx) : tabW;
            boolean active = tabs[i] == activeTab;
            boolean hover = mouseX >= tx && mouseX < tx + tw && mouseY >= TAB_Y && mouseY < TAB_Y + TAB_H;
            if (active) GlassRender.selected(ctx, tx + 1, TAB_Y, tx + tw - 1, TAB_Y + TAB_H);
            else GlassRender.row(ctx, tx + 1, TAB_Y, tx + tw - 1, TAB_Y + TAB_H, hover);
            String label = tabs[i].label;
            int color = active ? GlassTheme.text() : hover ? GlassTheme.textDim() : GlassTheme.textMuted();
            ctx.drawText(this.textRenderer, Text.literal(label), tx + (tw - this.textRenderer.getWidth(label)) / 2,
                    TAB_Y + (TAB_H - this.textRenderer.fontHeight) / 2 + 1, color, false);
        }
    }

    private void drawRows(DrawContext ctx, int mouseX, int mouseY) {
        ctx.enableScissor(left - 4, viewTop, right + 4, viewBottom);
        int first = Math.max(0, scrollY / ROW_H);
        int last = Math.min(rows.size(), (scrollY + (viewBottom - viewTop)) / ROW_H + 1);
        Row hoverNoteRow = null;
        for (int i = first; i < last; i++) {
            Row r = rows.get(i);
            int rowTop = viewTop - scrollY + i * ROW_H;
            int midY = rowTop + (ROW_H - this.textRenderer.fontHeight) / 2;
            boolean hovered = mouseY >= rowTop && mouseY < rowTop + ROW_H
                    && mouseX >= left && mouseX <= right && r.kind != Kind.HEADER;
            if (hovered) {
                GlassRender.row(ctx, left, rowTop + 1, right, rowTop + ROW_H - 1, true);
                if (r.note != null) hoverNoteRow = r;
            }
            switch (r.kind) {
                case HEADER -> GlassRender.sectionDivider(ctx, this.textRenderer, (left + right) / 2,
                        rowTop, ROW_H, right - left, r.label);
                case SOUND -> drawSoundRow(ctx, r, rowTop, midY);
                case PARTICLE -> drawPillRow(ctx, r, rowTop, midY,
                        MufflerSettings.isParticleMutedGui(r.id));
                case BUNDLE -> drawPillRow(ctx, r, rowTop, midY,
                        MufflerCatalog.isBundleMuffled(r.bundle));
                case RECENT_SOUND -> drawRecentRow(ctx, r, rowTop, midY,
                        MufflerSettings.isSoundSilenced(r.id));
                case RECENT_PARTICLE -> drawRecentRow(ctx, r, rowTop, midY,
                        MufflerSettings.isParticleMutedGui(r.id));
            }
        }
        ctx.disableScissor();

        // Scrollbar.
        scrollbar.render(ctx, right + 6, viewTop, viewBottom, contentHeight(), scrollY);

        // Hover note tooltip (bundle description / exact id).
        if (hoverNoteRow != null) {
            ctx.drawTooltip(this.textRenderer, List.of(Text.literal(hoverNoteRow.note)), mouseX, mouseY);
        }
    }

    private void drawSoundRow(DrawContext ctx, Row r, int rowTop, int midY) {
        float factor = MufflerSettings.getSoundVolume(r.id);
        int trackRight = right - 8;
        int trackX = trackRight - TRACK_W;
        int pctRight = trackX - 6;
        int pctX = pctRight - 40;
        int trackMid = rowTop + ROW_H / 2;

        // Label (left), trimmed so it never runs under the % text.
        String label = this.textRenderer.trimToWidth(r.label, pctX - (left + 6) - 4);
        ctx.drawText(this.textRenderer, label, left + 6, midY, GlassTheme.text(), false);

        // Percent / Muted.
        boolean muted = factor <= 0f;
        String pct = muted ? "Muted" : (Math.round(factor * 100) + "%");
        int pctColor = muted ? RED : (factor < 1f ? GlassTheme.VALUE : GlassTheme.textDim());
        int pw = this.textRenderer.getWidth(pct);
        ctx.drawText(this.textRenderer, pct, pctRight - pw, midY, pctColor, false);

        // Track + fill + knob.
        GlassRender.sliderTrack(ctx, trackX, trackMid - 2, trackRight, trackMid + 2, factor);
        int knobX = trackX + Math.round(factor * TRACK_W);
        GlassRender.roundedRect(ctx, knobX - 2, trackMid - 5, knobX + 3, trackMid + 5, 1, GlassTheme.ACCENT_SOFT);
    }

    private void drawPillRow(DrawContext ctx, Row r, int rowTop, int midY, boolean muffled) {
        int pillRight = right - 8;
        int pillX = pillRight - PILL_W;
        String label = this.textRenderer.trimToWidth(r.label, pillX - (left + 6) - 6);
        ctx.drawText(this.textRenderer, label, left + 6, midY, GlassTheme.text(), false);

        int pillTop = rowTop + 3;
        int pillBot = rowTop + ROW_H - 3;
        statusPill(ctx, pillX, pillTop, pillRight, pillBot, muffled ? "OFF" : "ON", muffled ? RED : GREEN, midY);
    }

    private void drawRecentRow(DrawContext ctx, Row r, int rowTop, int midY, boolean muted) {
        int btnRight = right - 8;
        int btnX = btnRight - BTN_W;
        String suffix = r.count > 1 ? "x" + r.count : "";
        int suffixW = this.textRenderer.getWidth(suffix);
        ctx.drawText(this.textRenderer, suffix, btnX - 8 - suffixW, midY, GlassTheme.textMuted(), false);
        String label = this.textRenderer.trimToWidth(r.label, (btnX - 8 - suffixW) - (left + 6) - 4);
        ctx.drawText(this.textRenderer, label, left + 6, midY, GlassTheme.text(), false);

        int btnTop = rowTop + 3;
        int btnBot = rowTop + ROW_H - 3;
        statusPill(ctx, btnX, btnTop, btnRight, btnBot, muted ? "Unmute" : "Mute", muted ? GREEN : RED, midY);
    }

    /** Flat pill: faint tint of {@code color} with a matching rim, label in {@code color}. No shadow. */
    private void statusPill(DrawContext ctx, int x1, int y1, int x2, int y2, String txt, int color, int textY) {
        GlassRender.roundedRect(ctx, x1, y1, x2, y2, 1, GlassTheme.withAlpha(color, 0x26));
        GlassRender.roundedBorder(ctx, x1, y1, x2, y2, 1, GlassTheme.withAlpha(color, 0x80));
        int tw = this.textRenderer.getWidth(txt);
        ctx.drawText(this.textRenderer, Text.literal(txt), (x1 + x2 - tw) / 2, textY, color, false);
    }

    // ── Input ────────────────────────────────────────────────────────────────

    @Override
    public boolean mouseClicked(Click click, boolean doubleClick) {
        if (super.mouseClicked(click, doubleClick)) return true;
        if (click.button() != 0) return false;
        double mx = click.x();
        double my = click.y();

        if (scrollbar.mousePressed(mx, my)) {
            scrollY = scrollbar.scrollFor(my, contentHeight());
            clampScroll();
            return true;
        }

        // Tab strip.
        if (my >= TAB_Y && my < TAB_Y + TAB_H && mx >= left && mx <= right) {
            Tab[] tabs = Tab.values();
            int tabW = contentW / tabs.length;
            // Clamp to the last tab: drawTabs stretches the final tab to `right`
            // to fill the integer-division remainder, so the rightmost pixels
            // belong to it (mx is already known to be within [left,right]).
            int idx = Math.min(tabs.length - 1, (int) ((mx - left) / tabW));
            if (idx >= 0 && tabs[idx] != activeTab) {
                activeTab = tabs[idx];
                scrollY = 0;
                rebuildRows();
            }
            return true;
        }

        // Rows.
        if (my < viewTop || my >= viewBottom || mx < left || mx > right) return false;
        int idx = (int) ((my - viewTop + scrollY) / ROW_H);
        if (idx < 0 || idx >= rows.size()) return false;
        Row r = rows.get(idx);
        int rowTop = viewTop - scrollY + idx * ROW_H;
        switch (r.kind) {
            case SOUND -> handleSoundClick(r, mx, rowTop);
            case PARTICLE -> {
                if (inPill(mx)) { MufflerSettings.toggleParticle(r.id); }
            }
            case BUNDLE -> {
                if (inPill(mx)) { MufflerCatalog.setBundleMuffled(r.bundle, !MufflerCatalog.isBundleMuffled(r.bundle)); }
            }
            case RECENT_SOUND -> {
                if (inButton(mx)) {
                    MufflerSettings.setSoundVolume(r.id, MufflerSettings.isSoundSilenced(r.id) ? 1f : 0f);
                }
            }
            case RECENT_PARTICLE -> {
                if (inButton(mx)) { MufflerSettings.toggleParticle(r.id); }
            }
            default -> { return false; }
        }
        return true;
    }

    private void handleSoundClick(Row r, double mx, int rowTop) {
        int trackRight = right - 8;
        int trackX = trackRight - TRACK_W;
        int pctRight = trackX - 6;
        int pctX = pctRight - 40;
        if (mx >= trackX && mx <= trackRight) {
            draggingSound = r.id;
            setSoundFromMouse(r.id, mx);
        } else if (mx >= pctX && mx < trackX) {
            // Click the %/Muted label to toggle silence.
            MufflerSettings.setSoundVolume(r.id, MufflerSettings.isSoundSilenced(r.id) ? 1f : 0f);
        }
    }

    private void setSoundFromMouse(Identifier id, double mx) {
        int trackRight = right - 8;
        int trackX = trackRight - TRACK_W;
        double norm = (mx - trackX) / TRACK_W;
        // Snap to 5% steps; clamp. Persist=false — a drag can fire dozens of
        // times a second; mouseReleased() flushes once when the knob is let go.
        float f = (float) Math.max(0, Math.min(1, Math.round(norm * 20) / 20.0));
        MufflerSettings.setSoundVolume(id, f, false);
    }

    private boolean inPill(double mx) {
        int pillRight = right - 8;
        int pillX = pillRight - PILL_W;
        return mx >= pillX && mx <= pillRight;
    }

    private boolean inButton(double mx) {
        int btnRight = right - 8;
        int btnX = btnRight - BTN_W;
        return mx >= btnX && mx <= btnRight;
    }

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        if (scrollbar.isDragging()) {
            scrollY = scrollbar.scrollFor(click.y(), contentHeight());
            clampScroll();
            return true;
        }
        if (draggingSound != null && click.button() == 0) {
            setSoundFromMouse(draggingSound, click.x());
            return true;
        }
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (scrollbar.isDragging()) { scrollbar.release(); return true; }
        if (draggingSound != null && click.button() == 0) {
            draggingSound = null;
            MufflerSettings.save();
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public void close() {
        MufflerCapture.setActive(false);
        MufflerSettings.save();
        if (this.client != null) this.client.setScreen(parent);
    }
}
