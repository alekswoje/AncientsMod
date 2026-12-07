package com.aleks.ancientsmod.client.screen;

import com.aleks.ancientsmod.client.glass.GlassButton;
import com.aleks.ancientsmod.client.glass.GlassRender;
import com.aleks.ancientsmod.client.glass.GlassScrollbar;
import com.aleks.ancientsmod.client.glass.GlassTextField;
import com.aleks.ancientsmod.client.glass.GlassTheme;
import com.aleks.ancientsmod.client.pv.PvClient;
import com.aleks.ancientsmod.net.NetworkHandler;
import com.aleks.ancientsmod.net.payload.PvBundlePayload;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Mod-side overview of every accessible PV with item previews. Opens when the
 * player runs {@code /pv} (no args) and the server replies with a
 * {@link PvBundlePayload}. Left-click a card to open it, right-click to edit
 * affinities, or drag a card onto another to swap their contents.
 *
 * <p>Cards are arranged in a 4-wide grid with a vertical scroll viewport.
 * Hover state, drag-ghost rendering, drop-target highlights, and post-swap
 * flashes are all animated via per-tile state lerped each frame.
 *
 * <p>Flat Hearth glass: ember title with muted meta and a bronze rule under the
 * header, cards that are transparent at rest with a soft tint on hover, and a
 * footer with the control hint on the left and Done on the right.
 */
public final class PvOverviewScreen extends Screen {

    private static final int CARD_W = 144;
    private static final int CARD_H = 124;
    private static final int CARD_GAP = 8;
    private static final int CARDS_PER_ROW = 4;

    private static final int SLOT_PX = 14;
    private static final int GRID_COLS = 9;
    private static final int GRID_ROWS = 6;

    private static final int TITLE_BAR_H = 24;
    private static final int SEARCH_BAR_H = 26;
    private static final int FOOTER_H = 28;

    private static final int PANEL_PADDING = 10;
    private static final int SCROLLBAR_W = 6;
    private static final int SCROLLBAR_GAP = 4;

    private static final int MIN_VIEW_ROWS = 2;
    private static final int MAX_VIEW_ROWS = 4;

    /** Px the cursor must travel from press point before we treat it as a drag
     *  rather than a click. */
    private static final double DRAG_THRESHOLD_PX = 4.0;

    /** Hover anim speed: fraction of remaining distance closed per millisecond
     *  (so a value of 0.012 ≈ ~95% lerp in 250ms). */
    private static final float HOVER_LERP_PER_MS = 0.012f;

    /** Swap flash visual duration. */
    private static final long SWAP_FLASH_MS = 450L;

    private PvBundlePayload bundle;

    private Text hoverTooltip = null;
    private double scrollY = 0;
    private final GlassScrollbar scrollbar = new GlassScrollbar();

    private TextFieldWidget searchField;
    private String searchQuery = "";
    /** Recomputed every search-change / bundle update. Rows re-pack so PVs with
     *  zero matches don't leave gaps. */
    private final List<PvBundlePayload.Vault> visibleVaults = new ArrayList<>();

    // --- Press/drag state ---
    /** Vault number that has been left-pressed but not yet released. 0 = no press. */
    private int pressedVault = 0;
    private double pressStartX, pressStartY;
    private double currentMouseX, currentMouseY;
    private boolean dragging = false;

    // --- Animation state ---
    /** vault number → 0..1 hover progress. */
    private final Map<Integer, Float> hoverAnim = new HashMap<>();
    /** vault number → start time of the post-swap flash. */
    private final Map<Integer, Long> swapFlashAt = new HashMap<>();
    private long lastFrameMs = System.currentTimeMillis();

    public PvOverviewScreen(PvBundlePayload bundle) {
        super(Text.literal("Personal Vaults"));
        this.bundle = bundle;
    }

    public void onBundleUpdated(PvBundlePayload payload) {
        int prevLayoutCount = layoutVaultCount();
        this.bundle = payload;
        recomputeVisibleVaults();
        scrollY = Math.max(0, Math.min(scrollY, maxScroll()));
        // If the bundle's layout-card count changed (e.g. player unlocked the
        // next PV), the panel grows/shrinks and the search field + Sort button
        // need to follow. Re-init handles both at once.
        if (layoutVaultCount() != prevLayoutCount && this.client != null) {
            this.clearAndInit();
        }
    }

    @Override
    protected void init() {
        int panelW = panelWidth();
        int panelH = panelHeight();
        int panelX = (this.width - panelW) / 2;
        int panelY = (this.height - panelH) / 2;

        int searchW = panelW - PANEL_PADDING * 2 - SCROLLBAR_W - SCROLLBAR_GAP;
        int searchX = panelX + PANEL_PADDING;
        int searchY = panelY + TITLE_BAR_H + 4;
        this.searchField = new GlassTextField(this.textRenderer, searchX, searchY, searchW, 18,
                Text.literal("Search items…"));
        this.searchField.setMaxLength(64);
        this.searchField.setPlaceholder(Text.literal("Search items or material id…"));
        this.searchField.setText(searchQuery);
        this.searchField.setChangedListener(s -> {
            searchQuery = s == null ? "" : s;
            recomputeVisibleVaults();
            scrollY = Math.max(0, Math.min(scrollY, maxScroll()));
        });
        this.addDrawableChild(this.searchField);

        // Footer: Done on the right (closes, same as ESC).
        this.addDrawableChild(new GlassButton(panelX + panelW - PANEL_PADDING - 52,
                panelY + panelH - 20, 52, 14, Text.literal("Done"), this::close).primary());

        recomputeVisibleVaults();
    }

    private void recomputeVisibleVaults() {
        visibleVaults.clear();
        if (bundle == null || bundle.vaults.isEmpty()) return;
        String q = normalizedQuery();
        if (q.isEmpty()) {
            // Default mode: show every accessible vault plus a one-card preview
            // of the next locked vault (upsell). Mirrors the old displayCount().
            int lastAccessible = -1;
            for (int i = 0; i < bundle.vaults.size(); i++) {
                if (bundle.vaults.get(i).isAccessible()) lastAccessible = i;
            }
            if (lastAccessible < 0) {
                visibleVaults.add(bundle.vaults.get(0));
            } else {
                int withPreview = Math.min(lastAccessible + 2, bundle.vaults.size());
                for (int i = 0; i < withPreview; i++) visibleVaults.add(bundle.vaults.get(i));
            }
            return;
        }
        // Search mode: only accessible vaults that contain at least one match.
        // Locked-vault upsell is suppressed during search.
        for (PvBundlePayload.Vault vault : bundle.vaults) {
            if (!vault.isAccessible()) continue;
            for (PvBundlePayload.Slot slot : vault.slots) {
                if (slotMatches(slot, q)) {
                    visibleVaults.add(vault);
                    break;
                }
            }
        }
    }

    private String normalizedQuery() {
        if (searchQuery == null) return "";
        return searchQuery.trim().toLowerCase(Locale.ROOT);
    }

    private boolean slotMatches(PvBundlePayload.Slot slot, String q) {
        if (q.isEmpty()) return true;
        if (slot.displayName != null && !slot.displayName.isEmpty()
                && stripColor(slot.displayName).toLowerCase(Locale.ROOT).contains(q)) return true;
        if (slot.materialKey != null && slot.materialKey.toLowerCase(Locale.ROOT).contains(q)) return true;
        // Vanilla items have no custom displayName but should still be findable
        // by their localized name (e.g. "Diamond Sword"). resolveStack is cheap
        // — registry lookup + tiny stack alloc — and only runs while filtering.
        ItemStack stack = resolveStack(slot);
        if (!stack.isEmpty()) {
            String name = stack.getName().getString();
            if (name != null && name.toLowerCase(Locale.ROOT).contains(q)) return true;
        }
        return false;
    }

    /** Remove Bukkit/Minecraft §-prefixed colour codes so the user's search
     *  matches the human-readable string. */
    private static String stripColor(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '§' && i + 1 < s.length()) { i++; continue; }
            out.append(c);
        }
        return out.toString();
    }

    private int displayCount() {
        return visibleVaults.size();
    }

    /** Card count used for panel sizing — stays constant per bundle so the
     *  panel doesn't shrink when the user types in the search box and widgets
     *  positioned in init() (search field, Sort button) stay in the right spot. */
    private int layoutVaultCount() {
        if (bundle == null || bundle.vaults.isEmpty()) return 0;
        int lastAccessible = -1;
        for (int i = 0; i < bundle.vaults.size(); i++) {
            if (bundle.vaults.get(i).isAccessible()) lastAccessible = i;
        }
        if (lastAccessible < 0) return Math.min(1, bundle.vaults.size());
        return Math.min(lastAccessible + 2, bundle.vaults.size());
    }

    private int displayedRows() {
        int n = layoutVaultCount();
        return Math.max(1, (n + CARDS_PER_ROW - 1) / CARDS_PER_ROW);
    }

    private int rowStep() { return CARD_H + CARD_GAP; }

    private int contentHeight() {
        int rows = displayedRows();
        return rows * CARD_H + Math.max(0, rows - 1) * CARD_GAP;
    }

    private int viewRowsForWindow() {
        int avail = this.height - TITLE_BAR_H - SEARCH_BAR_H - FOOTER_H - PANEL_PADDING * 2 - 40;
        int fits = Math.max(MIN_VIEW_ROWS, (avail + CARD_GAP) / rowStep());
        return Math.min(MAX_VIEW_ROWS, fits);
    }

    private int viewportHeight() {
        int rows = Math.min(displayedRows(), viewRowsForWindow());
        return rows * CARD_H + Math.max(0, rows - 1) * CARD_GAP;
    }

    private int gridContentWidth() {
        return CARDS_PER_ROW * CARD_W + (CARDS_PER_ROW - 1) * CARD_GAP;
    }

    private int panelWidth() {
        return gridContentWidth() + PANEL_PADDING * 2 + SCROLLBAR_W + SCROLLBAR_GAP;
    }

    private int panelHeight() {
        return TITLE_BAR_H + SEARCH_BAR_H + PANEL_PADDING + viewportHeight() + PANEL_PADDING + FOOTER_H;
    }

    private double maxScroll() {
        return Math.max(0, contentHeight() - viewportHeight());
    }

    private int viewportX() {
        int panelX = (this.width - panelWidth()) / 2;
        return panelX + PANEL_PADDING;
    }

    private int viewportY() {
        int panelY = (this.height - panelHeight()) / 2;
        return panelY + TITLE_BAR_H + SEARCH_BAR_H + PANEL_PADDING;
    }

    /** Returns the vault number under (mx, my), or 0 if none. Accounts for
     *  scroll and viewport clipping. Both accessible and locked vaults count
     *  for hit-testing (caller decides whether to act on them). */
    private int vaultUnderCursor(double mx, double my) {
        int vpX = viewportX();
        int vpY = viewportY();
        int vpW = gridContentWidth();
        int vpH = viewportHeight();
        if (mx < vpX || mx >= vpX + vpW || my < vpY || my >= vpY + vpH) return 0;
        int limit = displayCount();
        for (int idx = 0; idx < limit; idx++) {
            int col = idx % CARDS_PER_ROW;
            int row = idx / CARDS_PER_ROW;
            int cx = vpX + col * (CARD_W + CARD_GAP);
            int cy = vpY + row * (CARD_H + CARD_GAP) - (int) scrollY;
            if (cy + CARD_H <= vpY || cy >= vpY + vpH) continue;
            if (mx < cx || mx >= cx + CARD_W) continue;
            if (my < cy || my >= cy + CARD_H) continue;
            return visibleVaults.get(idx).vaultNumber;
        }
        return 0;
    }

    private PvBundlePayload.Vault vaultByNumber(int vaultNumber) {
        if (bundle == null) return null;
        for (PvBundlePayload.Vault v : bundle.vaults) {
            if (v.vaultNumber == vaultNumber) return v;
        }
        return null;
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubleClick) {
        int button = click.button();
        double mouseX = click.x();
        double mouseY = click.y();
        currentMouseX = mouseX;
        currentMouseY = mouseY;

        if (button == 0 && scrollbar.mousePressed(mouseX, mouseY)) {
            // Grabbing the scrollbar (thumb drag or track jump) takes priority
            // over starting a card drag.
            scrollY = scrollbar.scrollFor(mouseY, contentHeight());
            scrollY = Math.max(0, Math.min(scrollY, maxScroll()));
            return true;
        }

        if (button == 0) {
            // Left-press starts a potential click or drag. Don't open the
            // vault yet — wait for mouseReleased to disambiguate.
            int v = vaultUnderCursor(mouseX, mouseY);
            if (v > 0) {
                PvBundlePayload.Vault vault = vaultByNumber(v);
                if (vault != null && vault.isAccessible()) {
                    defocusSearch();
                    pressedVault = v;
                    pressStartX = mouseX;
                    pressStartY = mouseY;
                    dragging = false;
                    return true;
                }
            }
        }
        return super.mouseClicked(click, doubleClick);
    }

    private void defocusSearch() {
        if (searchField != null && searchField.isFocused()) {
            searchField.setFocused(false);
            this.setFocused(null);
        }
    }

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        if (scrollbar.isDragging()) {
            scrollY = scrollbar.scrollFor(click.y(), contentHeight());
            scrollY = Math.max(0, Math.min(scrollY, maxScroll()));
            return true;
        }
        if (pressedVault > 0 && click.button() == 0) {
            currentMouseX = click.x();
            currentMouseY = click.y();
            if (!dragging) {
                double dx = currentMouseX - pressStartX;
                double dy = currentMouseY - pressStartY;
                if (dx * dx + dy * dy >= DRAG_THRESHOLD_PX * DRAG_THRESHOLD_PX) {
                    dragging = true;
                }
            }
            return true;
        }
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (scrollbar.isDragging()) {
            scrollbar.release();
            return true;
        }
        if (pressedVault > 0 && click.button() == 0) {
            double mouseX = click.x();
            double mouseY = click.y();
            int from = pressedVault;
            boolean wasDragging = dragging;
            pressedVault = 0;
            dragging = false;

            if (wasDragging) {
                int target = vaultUnderCursor(mouseX, mouseY);
                if (target > 0 && target != from) {
                    PvBundlePayload.Vault t = vaultByNumber(target);
                    if (t != null && t.isAccessible()) {
                        NetworkHandler.sendPvSwapRequest(from, target);
                        long now = System.currentTimeMillis();
                        swapFlashAt.put(from, now);
                        swapFlashAt.put(target, now);
                        return true;
                    }
                }
                // Drag released over invalid target — just cancel silently.
                return true;
            }

            // Not dragging → treat as click → open the vault.
            PvClient.openVault(from);
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (maxScroll() <= 0) return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        scrollY -= verticalAmount * rowStep();
        scrollY = Math.max(0, Math.min(scrollY, maxScroll()));
        return true;
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        hoverTooltip = null;
        currentMouseX = mouseX;
        currentMouseY = mouseY;

        long now = System.currentTimeMillis();
        long frameDeltaMs = Math.max(1L, now - lastFrameMs);
        lastFrameMs = now;

        int vpX = viewportX();
        int vpY = viewportY();
        int vpW = gridContentWidth();
        int vpH = viewportHeight();
        int hoveredVault = (!dragging && pressedVault == 0) ? vaultUnderCursor(mouseX, mouseY) : 0;
        int dropTarget = dragging ? vaultUnderCursor(mouseX, mouseY) : 0;

        ctx.enableScissor(vpX, vpY, vpX + vpW, vpY + vpH);
        try {
            int limit = displayCount();
            if (limit == 0 && !normalizedQuery().isEmpty()) {
                String msg = "No items match \"" + searchQuery + "\"";
                int msgW = this.textRenderer.getWidth(msg);
                ctx.drawText(this.textRenderer, Text.literal(msg),
                        vpX + (vpW - msgW) / 2, vpY + vpH / 2 - 4, GlassTheme.textMuted(), false);
            }
            for (int idx = 0; idx < limit; idx++) {
                PvBundlePayload.Vault vault = visibleVaults.get(idx);
                int col = idx % CARDS_PER_ROW;
                int row = idx / CARDS_PER_ROW;
                int cx = vpX + col * (CARD_W + CARD_GAP);
                int cy = vpY + row * (CARD_H + CARD_GAP) - (int) scrollY;
                if (cy + CARD_H <= vpY || cy >= vpY + vpH) continue;

                boolean isHover = vault.vaultNumber == hoveredVault;
                float hoverP = advanceHoverAnim(vault.vaultNumber, isHover, frameDeltaMs);
                boolean isDragSource = dragging && vault.vaultNumber == pressedVault;
                boolean isDropTarget = dropTarget > 0
                        && vault.vaultNumber == dropTarget
                        && vault.vaultNumber != pressedVault
                        && vault.isAccessible();
                float flashP = swapFlashProgress(vault.vaultNumber, now);

                renderCard(ctx, vault, cx, cy, hoverP, isDragSource, isDropTarget, flashP,
                        mouseX, mouseY);
            }
        } finally {
            ctx.disableScissor();
        }

        int sbX = vpX + vpW + SCROLLBAR_GAP;
        int sbY = vpY;
        int sbH = vpH;
        scrollbar.render(ctx, sbX, sbY, sbY + sbH, contentHeight(), (int) scrollY);

        // Render drag ghost on top of everything (outside scissor so it follows
        // the cursor anywhere on screen).
        if (dragging && pressedVault > 0) {
            PvBundlePayload.Vault src = vaultByNumber(pressedVault);
            if (src != null) {
                int ghostX = (int) (mouseX - CARD_W / 2.0);
                int ghostY = (int) (mouseY - CARD_H / 2.0);
                renderGhostCard(ctx, src, ghostX, ghostY);
            }
        }

        if (hoverTooltip != null && !dragging) {
            ctx.drawTooltip(this.textRenderer, hoverTooltip, mouseX, mouseY);
        }
    }

    private float advanceHoverAnim(int vaultNumber, boolean isHovered, long frameDeltaMs) {
        float current = hoverAnim.getOrDefault(vaultNumber, 0f);
        float target = isHovered ? 1f : 0f;
        float step = Math.min(1f, HOVER_LERP_PER_MS * frameDeltaMs);
        float next = current + (target - current) * step;
        if (Math.abs(next - target) < 0.002f) next = target;
        hoverAnim.put(vaultNumber, next);
        return next;
    }

    private float swapFlashProgress(int vaultNumber, long now) {
        Long start = swapFlashAt.get(vaultNumber);
        if (start == null) return 0f;
        long elapsed = now - start;
        if (elapsed >= SWAP_FLASH_MS) {
            swapFlashAt.remove(vaultNumber);
            return 0f;
        }
        float t = elapsed / (float) SWAP_FLASH_MS;
        // 1 → 0 ease-out for the highlight intensity.
        return 1f - (t * t);
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.renderBackground(ctx, mouseX, mouseY, delta);

        GlassRender.menuBackdrop(ctx, this.width, this.height);

        int panelW = panelWidth();
        int panelH = panelHeight();
        int panelX = (this.width - panelW) / 2;
        int panelY = (this.height - panelH) / 2;

        GlassRender.panel(ctx, panelX, panelY, panelW, panelH);

        // Header: title, muted meta, bronze rule underneath.
        int pad = PANEL_PADDING;
        int ty = panelY + 9;
        String title = "Personal Vaults";
        ctx.drawText(this.textRenderer, Text.literal(title), panelX + pad, ty, GlassTheme.title(), !GlassTheme.isLight());
        int unlocked = 0;
        if (bundle != null) {
            for (PvBundlePayload.Vault v : bundle.vaults) if (v.isAccessible()) unlocked++;
        }
        ctx.drawText(this.textRenderer, Text.literal(unlocked + (unlocked == 1 ? " vault" : " vaults")),
                panelX + pad + this.textRenderer.getWidth(title) + 8, ty, GlassTheme.textMuted(), false);
        GlassRender.rule(ctx, panelX + pad, panelX + panelW - pad, panelY + TITLE_BAR_H - 2);

        // Footer: bronze rule, control hint on the left (Done sits on the right).
        int footY = panelY + panelH - FOOTER_H + 2;
        GlassRender.rule(ctx, panelX + pad, panelX + panelW - pad, footY);
        drawHint(ctx, panelX + pad, panelY + panelH - 17,
                "LMB", "open", "RMB", "affinities", "Drag", "swap", "ESC", "close");
    }

    /** Footer hint as key/action pairs: key in body text, action muted. */
    private void drawHint(DrawContext ctx, int x, int y, String... pairs) {
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            ctx.drawText(this.textRenderer, Text.literal(pairs[i]), x, y, GlassTheme.textDim(), false);
            x += this.textRenderer.getWidth(pairs[i]) + 4;
            ctx.drawText(this.textRenderer, Text.literal(pairs[i + 1]), x, y, GlassTheme.textMuted(), false);
            x += this.textRenderer.getWidth(pairs[i + 1]) + 12;
        }
    }

    private void renderCard(DrawContext ctx, PvBundlePayload.Vault vault, int x, int y,
                            float hoverP, boolean isDragSource, boolean isDropTarget,
                            float flashP, int mouseX, int mouseY) {
        // Background: transparent at rest, soft row tint on hover (lerped via
        // hoverP). Locked cards carry a faint cinder tint. The drag source sinks
        // to a recessed slot fill.
        int hoverBg = GlassTheme.rowHover();
        int baseBg = vault.isAccessible() ? GlassTheme.withAlpha(hoverBg, 0) : GlassTheme.withAlpha(GlassTheme.WARN, 0x1A);
        int bg = vault.isAccessible() ? lerpColor(baseBg, hoverBg, hoverP) : baseBg;
        if (isDragSource) bg = GlassTheme.slot();

        // Border: soft rim to candle via hoverP. A drop target pulses between
        // ember and candle; the post-swap flash fades from candle back out.
        int baseBorder = vault.isAccessible() ? GlassTheme.rimSoft() : GlassTheme.withAlpha(GlassTheme.WARN, 0x66);
        int hoverBorder = GlassTheme.ACCENT_SOFT;
        int border = vault.isAccessible() ? lerpColor(baseBorder, hoverBorder, hoverP) : baseBorder;
        if (isDropTarget) {
            float pulse = 0.55f + 0.45f * (float) Math.sin(System.currentTimeMillis() / 110.0);
            border = lerpColor(GlassTheme.ACCENT, GlassTheme.ACCENT_SOFT, pulse);
        }
        if (flashP > 0f) {
            border = lerpColor(border, GlassTheme.ACCENT_SOFT, flashP);
        }

        GlassRender.roundedRect(ctx, x, y, x + CARD_W, y + CARD_H, 1, bg);
        GlassRender.roundedBorder(ctx, x, y, x + CARD_W, y + CARD_H, 1, border);

        if (!vault.isAccessible()) {
            ctx.drawText(this.textRenderer, Text.literal("PV " + vault.vaultNumber),
                    x + 6, y + 5, GlassTheme.WARN, false);
            ctx.drawText(this.textRenderer, Text.literal("Locked"),
                    x + 6, y + 17, GlassTheme.textMuted(), false);
            ctx.drawText(this.textRenderer, Text.literal("Use a PV"),
                    x + 6, y + 35, GlassTheme.textDim(), false);
            ctx.drawText(this.textRenderer, Text.literal("Expansion to"),
                    x + 6, y + 45, GlassTheme.textDim(), false);
            ctx.drawText(this.textRenderer, Text.literal("unlock."),
                    x + 6, y + 55, GlassTheme.textDim(), false);
            return;
        }

        renderCardBody(ctx, vault, x, y, mouseX, mouseY, isDragSource);
    }

    private void renderCardBody(DrawContext ctx, PvBundlePayload.Vault vault, int x, int y,
                                int mouseX, int mouseY, boolean dimmed) {
        int totalSlots = vault.slotCount;
        int usedSlots = vault.slots.size();
        ctx.drawText(this.textRenderer, Text.literal("PV " + vault.vaultNumber),
                x + 6, y + 5, GlassTheme.ACCENT_SOFT, false);
        // "used/total": the used count in flame, the capacity muted.
        String used = Integer.toString(usedSlots);
        String cap = "/" + totalSlots;
        int capW = this.textRenderer.getWidth(cap);
        int usedW = this.textRenderer.getWidth(used);
        int capX = x + CARD_W - capW - 6;
        ctx.drawText(this.textRenderer, Text.literal(used), capX - usedW, y + 5, GlassTheme.VALUE, false);
        ctx.drawText(this.textRenderer, Text.literal(cap), capX, y + 5, GlassTheme.textMuted(), false);

        int gridStartX = x + (CARD_W - GRID_COLS * SLOT_PX) / 2;
        int gridStartY = y + 18;

        for (int gx = 0; gx < GRID_COLS; gx++) {
            for (int gy = 0; gy < GRID_ROWS; gy++) {
                int sx = gridStartX + gx * SLOT_PX;
                int sy = gridStartY + gy * SLOT_PX;
                GlassRender.slot(ctx, sx, sy, sx + SLOT_PX - 1, sy + SLOT_PX - 1);
            }
        }

        String q = normalizedQuery();
        boolean filtering = !q.isEmpty();

        for (PvBundlePayload.Slot slot : vault.slots) {
            int gridSlot = slot.slotIndex;
            if (gridSlot >= GRID_COLS * GRID_ROWS) continue;
            int gx = gridSlot % GRID_COLS;
            int gy = gridSlot / GRID_COLS;
            int sx = gridStartX + gx * SLOT_PX;
            int sy = gridStartY + gy * SLOT_PX;

            ItemStack stack = resolveStack(slot);
            if (stack.isEmpty()) continue;

            ctx.drawItem(stack, sx - 1, sy - 1);
            if (slot.amount > 1) {
                ctx.drawStackOverlay(this.textRenderer, stack, sx - 1, sy - 1);
            }

            boolean dimNonMatch = filtering && !slotMatches(slot, q);
            if (dimNonMatch) {
                // Heavy panel-colored overlay over the slot to read as "filtered
                // out" while still showing the icon underneath.
                GlassRender.roundedRect(ctx, sx - 1, sy - 1, sx + SLOT_PX - 1, sy + SLOT_PX - 1, 1,
                        GlassTheme.withAlpha(GlassTheme.panelTop(), 0xC8));
            }

            if (!dimmed
                    && mouseX >= sx && mouseX < sx + SLOT_PX
                    && mouseY >= sy && mouseY < sy + SLOT_PX) {
                Text label;
                if (slot.displayName != null && !slot.displayName.isEmpty()) {
                    label = Text.literal(slot.displayName + " §7x" + slot.amount);
                } else {
                    label = Text.literal(stack.getName().getString() + " §7x" + slot.amount);
                }
                hoverTooltip = label;
            }
        }

        if (dimmed) {
            // Dim the source tile while dragging: panel-colored scrim overlay.
            GlassRender.roundedRect(ctx, x + 1, y + 1, x + CARD_W - 1, y + CARD_H - 1, 1,
                    GlassTheme.withAlpha(GlassTheme.panelTop(), 0x88));
        }
    }

    private void renderGhostCard(DrawContext ctx, PvBundlePayload.Vault vault, int x, int y) {
        // Translucent panel plate + candle border.
        GlassRender.roundedRect(ctx, x, y, x + CARD_W, y + CARD_H, 1,
                GlassTheme.withAlpha(GlassTheme.panelTop(), 0xE0));
        GlassRender.roundedBorder(ctx, x, y, x + CARD_W, y + CARD_H, 1, GlassTheme.ACCENT_SOFT);

        renderCardBody(ctx, vault, x, y, -1, -1, false);
    }

    private static int lerpColor(int colorA, int colorB, float t) {
        if (t <= 0f) return colorA;
        if (t >= 1f) return colorB;
        int aA = (colorA >>> 24) & 0xFF;
        int rA = (colorA >>> 16) & 0xFF;
        int gA = (colorA >>> 8) & 0xFF;
        int bA = colorA & 0xFF;
        int aB = (colorB >>> 24) & 0xFF;
        int rB = (colorB >>> 16) & 0xFF;
        int gB = (colorB >>> 8) & 0xFF;
        int bB = colorB & 0xFF;
        int a = (int) (aA + (aB - aA) * t);
        int r = (int) (rA + (rB - rA) * t);
        int g = (int) (gA + (gB - gA) * t);
        int b = (int) (bA + (bB - bA) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private ItemStack resolveStack(PvBundlePayload.Slot slot) {
        if (slot.materialKey == null || slot.materialKey.isEmpty()) {
            return ItemStack.EMPTY;
        }
        return com.aleks.ancientsmod.client.IconResolver.resolve(slot.materialKey, Items.BARRIER, slot.amount);
    }

    @Override
    public void close() {
        PvClient.onScreenClosed();
        super.close();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
