package com.aleks.ancientsmod.client.screen;

import com.aleks.ancientsmod.client.mining.MiningTreeClient;
import com.aleks.ancientsmod.net.NetworkHandler;
import com.aleks.ancientsmod.net.payload.HunterTreeLayoutPayload;
import com.aleks.ancientsmod.net.payload.HunterTreeStatePayload;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.MutableText;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The mining web and six ascendancy trees on one screen, PoE style: drag to move, scroll to zoom. The server
 * sends where each node goes; links inside a wheel draw as arcs around it, the rest straight.
 * No names are drawn on the tree (owner 2026-10-15); each wheel shows what it gives as a large icon of its
 * stat inside the ring instead (owner 2026-12-18, {@link #drawWheelMarks}). Drawn with
 * the Hunter screen's shared frame art (dusk sky, bronze frame and gold links), exported by
 * {@code _draw_hunter_gui.py --mod-out}, so the two views look the same; the node icons are
 * {@code gui/mining/nodes.png} from {@code _draw_mining_mod_icons.py}, in the Hunter icon style. The server stays the
 * authority: clicks go out as {@link NetworkHandler#sendMiningTreeAction} and the screen
 * redraws from whatever state comes back.
 */
public final class MiningTreeScreen extends Screen {

    private static final Identifier NODES = Identifier.of("ancientsmod", "textures/gui/mining/nodes.png");
    private static final Identifier GLOW = Identifier.of("ancientsmod", "textures/gui/mining/nodes_glow.png");
    /** One 9x9 icon per MiningStat ordinal, drawn by tools/draw_mining_stat_icons.py. */
    private static final Identifier STAT_ICONS = Identifier.of("ancientsmod", "textures/gui/mining/stats.png");
    private static final Identifier SKY = tex("sky");
    private static final Identifier FRAME = tex("frame");
    private static final Identifier PLAQUES = tex("plaques");
    private static final Identifier TITLE = tex("title");

    /** nodes.png rows, drawn by {@code _draw_mining_mod_icons.py}: one per symbol, columns taken/available/locked. */
    private static final int ICON_W = 21, ICON_H = 17, ROWS = 106;
    /**
     * Rows 51..64: the Map 6 tree's own icons (PrisonsCore MiningModIcons). The server sends the row as the node's
     * icon byte; a Map 5 server never sends one this high. 51 Trail; 52/53, 54/55, 56/57 small and greater Shatter
     * Chance, Powerball Chance and Vault Key Find; 58..60 Wide Crater, Twin Cores, Dense Core; 61, 62, 64 the keystones
     * Great Crater, Bombard, Lodestar; 63 the Wellhead notable.
     * Rows 65..96: the notables picked 2026-11-28 and 2026-12-02 (PrisonsCore MiningModIcons.NOTABLE_ROWS), notable size.
     * Rows 97 and 98: small and greater Chart Find; 99..105 the Chart notables (MiningModIcons.CHART_ROWS).
     */
    private static final int ROW_MAP6 = 51;
    private static final int ROW_SEAM = 0, ROW_SMALL = 1, ROW_MAJOR = 12, ROW_EFFECT = 23, ROW_KEYSTONE = 28,
            ROW_CREST = 33, ROW_CLASS_MINOR = 39, ROW_CLASS_MAJOR = 45, STAT_COUNT = 11;
    /** The effect rows nodes.png draws, in order. */
    private static final String[] EFFECTS = {"Insight", "Ripple", "Ore Wisps", "Rockfall", "Echo Swing"};
    /**
     * Effects with no sprite of their own borrow the one the server's dialog draws
     * (PrisonsCore MiningEffect.artGlyph), so the mod, the dialog and the site agree.
     */
    private static final java.util.Map<String, String> EFFECT_ART = java.util.Map.of(
            "Hot Rubble", "Ripple", "Jewel Burst", "Ripple", "Lesson in the Rock", "Insight", "Shardfall", "Rockfall");
    /**
     * The keystone rows nodes.png draws, in order, then the generic row. Only Heavy Hand is still
     * on the tree; the other three rows are the removed Charged Core, Gem Seeker and Haste, so
     * Bottomless, Kiln Heart and Deep Cut draw the generic row until they get art of their own.
     */
    private static final String[] KEYSTONES = {"Heavy Hand", "Charged Core", "Gem Seeker", "Haste"};
    private static final int COL_W = 104, COL_X = 12, PLAQUE_W = 80, PLAQUE_H = 13;
    private static final int P_TAB = 0, P_TAB_SEL = 1, P_RESPEC = 2, P_RESPEC_ARMED = 3, P_OPEN = 4;
    private static final int ACTION_TAKE = 0, ACTION_REFUND = 1, ACTION_RESPEC = 2, ACTION_PRESET = 3, ACTION_CLOSED = 4, ACTION_AUTO = 6, ACTION_BUILD = 7;
    private static final float MIN_ZOOM = 0.3f, MAX_ZOOM = 3f;
    private static final long CONFIRM_MS = 5000;

    private static final int CREAM = 0xFFF2E6CE, DIM = 0xFF9C94A8, GOLD = 0xFFFFD06A, TITLE_TEXT = 0xFFFFE8C8;
    private static final int CU_LT = 0xFFD89848, CU_DK = 0xFF4A220C;
    private static final int[] EDGE_OUTER = {0x96FFA836, 0xAA0A0808, 0x8206070C};
    private static final int[] EDGE_CORE = {0xFFFFE286, 0xFFE8CCA4, 0xFF7A7690};

    /** Fit each selected tree initially; drag and zoom then remain local to this screen. */
    private float camX = 0, camY = 0, zoom = 0.6f;
    private static boolean statsOpen = true;
    /** The auto-spend choices are open in place of the stat rows: one click per preset, no cycling. */
    private boolean autoMenu;
    /** The saved build choices are open in place of the stat rows (ANCT-927). */
    private boolean buildMenu;

    private final @Nullable Screen parent;
    /** The search text survives closing and reopening within a session, like the view. */
    private static String lastQuery = "";
    private final TreeSearch search = new TreeSearch("The Seam");
    private final TreeRename rename = new TreeRename("miningtree rename");
    private HunterTreeLayoutPayload adjFor;
    private int[][] adj;
    private HunterTreeLayoutPayload rowsFor;
    private int rowsView = -1;
    private int[] rows;
    private HunterTreeLayoutPayload wheelsFor;
    private List<WheelMark> wheels = List.of();

    private boolean pressed, dragging;
    private double pressX, pressY;
    private float pressCamX, pressCamY;
    private int armedRefund = -1;
    private long armedRefundUntil, armedRespecUntil;

    public MiningTreeScreen(@Nullable Screen parent) {
        super(Text.literal("Mining & Ascendancy"));
        this.parent = parent instanceof ChatScreen ? null : parent;
    }

    private static final String[] VIEWS = {"Mining", "Kobaloi", "Horologist", "Telchine", "Prospector", "Reservoir", "Overdrive"};

    /**
     * View tabs to draw. The server sends 1 (Mining only) before Ascension 1, so the class tabs
     * don't exist until the player can put points in them; 7 once they can.
     */
    private static int viewCount(HunterTreeStatePayload s) {
        return Math.max(1, Math.min(VIEWS.length, s.presetsUnlocked()));
    }
    @Override protected void init() {
        resetView();
        addSearchField();
        this.addDrawableChild(rename.createField(this.textRenderer, COL_X, PLAQUE_W));
    }

    public void resetView() {
        camX = camY = 0;
        zoom = 1f;
        var layout = MiningTreeClient.layout();
        if (layout != null && !layout.nodes().isEmpty()) {
            float x0=Float.MAX_VALUE,y0=Float.MAX_VALUE,x1=-Float.MAX_VALUE,y1=-Float.MAX_VALUE;
            for (var n : layout.nodes()) { x0=Math.min(x0,n.px());y0=Math.min(y0,n.py());x1=Math.max(x1,n.px());y1=Math.max(y1,n.py()); }
            camX=(x0+x1)/2;camY=(y0+y1)/2;
            zoom=Math.max(MIN_ZOOM,Math.min(1.5f,Math.min((width-COL_W-reservedW()-24f)/(x1-x0+40),(height-48f)/(y1-y0+40))));
        }
        armedRefund = -1; armedRefundUntil = armedRespecUntil = 0;
        pressed = dragging = false;
    }

    private static Identifier tex(String name) {
        return Identifier.of("ancientsmod", "textures/gui/hunter/" + name + ".png");
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void close() {
        NetworkHandler.sendMiningTreeAction(ACTION_CLOSED, 0);
        if (this.client != null) this.client.setScreen(parent);
    }

    @Override
    public void removed() {
        NetworkHandler.sendMiningTreeAction(ACTION_CLOSED, 0);
        super.removed();
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // The sky covers the whole screen; no world blur behind it.
    }

    private void addSearchField() {
        this.addDrawableChild(search.createField(this.textRenderer, COL_X, this.height - 52, PLAQUE_W, lastQuery,
                q -> lastQuery = q));
    }

    // ── Geometry ───────────────────────────────────────────────────────────

    private float originX() { return COL_W + (this.width - COL_W - reservedW()) / 2f; }
    private float originY() { return this.height / 2f; }
    private float toWorldX(double mx) { return (float) ((mx - originX()) / zoom + camX); }
    private float toWorldY(double my) { return (float) ((my - originY()) / zoom + camY); }
    private boolean inTree(double mx, double my) {
        if (panelW() > 0 && mx >= this.width - panelW() && my >= PANEL_Y && my < panelBottom) return false;
        return mx > COL_W + 2 && mx < this.width - 6 && my > 6 && my < this.height - 6;
    }

    /** Half the drawn icon's width for a nodes.png row: small 11, major 13, notable 17, keystone 21. */
    private static int halfW(int row) {
        if (row >= ROW_MAP6) {
            if (row == 97) return 5;                    // small Chart Find
            if (row == 98) return 6;                    // greater Chart Find
            if (row >= 65) return 8;                    // the 2026-11-28 notables
            if (row >= 61) return row == 63 ? 8 : 10;   // 63 is the Wellhead notable
            if (row >= 58) return 8;
            return row == 53 || row == 55 || row == 57 ? 6 : 5;
        }
        if (row >= ROW_KEYSTONE && row < ROW_CREST) return 10;
        if (row == ROW_SEAM || row >= ROW_EFFECT && row < ROW_CLASS_MINOR) return 8;
        if (row >= ROW_MAJOR && row < ROW_EFFECT || row >= ROW_CLASS_MAJOR) return 6;
        return 5;
    }

    private static int halfH(int row) { return Math.min(8, halfW(row)); }

    /** Each node's nodes.png row for this view, worked out once per layout. */
    private int[] rows(HunterTreeLayoutPayload l, int view) {
        if (rowsFor == l && rowsView == view) return rows;
        int[] out = new int[l.nodes().size()];
        for (int i = 0; i < out.length; i++) {
            var n = l.nodes().get(i);
            String name = n.ability() >= 0 && n.ability() < l.abilities().size() ? l.abilities().get(n.ability()).name() : "";
            int stat = Math.max(0, Math.min(STAT_COUNT - 1, n.stat()));
            int cls = Math.max(0, Math.min(5, view - 1));
            out[i] = switch (n.kind()) {
                case 0 -> view == 0 ? ROW_SEAM : ROW_CREST + cls;
                case 1 -> ROW_SMALL + stat;
                case 2 -> ROW_MAJOR + stat;
                case 4 -> ROW_KEYSTONE + indexOf(KEYSTONES, name, KEYSTONES.length);
                default -> view > 0 ? (n.icon() == 1 ? ROW_CLASS_MINOR : ROW_CLASS_MAJOR) + cls
                        : ROW_EFFECT + Math.max(0, indexOf(EFFECTS, EFFECT_ART.getOrDefault(name, name), 0));
            };
            // The Map 6 tree's own icons come straight from the server.
            if (n.icon() >= ROW_MAP6 && n.icon() < ROWS) out[i] = n.icon();
            out[i] = Math.max(0, Math.min(ROWS - 1, out[i]));
        }
        rowsFor = l;
        rowsView = view;
        rows = out;
        return out;
    }

    private static int indexOf(String[] names, String name, int missing) {
        for (int i = 0; i < names.length; i++) if (names[i].equals(name)) return i;
        return missing;
    }

    // ── State ──────────────────────────────────────────────────────────────

    private int[][] adjacency(HunterTreeLayoutPayload l) {
        if (adjFor == l) return adj;
        int n = l.nodes().size();
        int[] deg = new int[n];
        for (int i = 0; i < l.edgeA().length; i++) { deg[l.edgeA()[i]]++; deg[l.edgeB()[i]]++; }
        int[][] out = new int[n][];
        for (int i = 0; i < n; i++) out[i] = new int[deg[i]];
        int[] fill = new int[n];
        for (int i = 0; i < l.edgeA().length; i++) {
            int a = l.edgeA()[i], b = l.edgeB()[i];
            out[a][fill[a]++] = b;
            out[b][fill[b]++] = a;
        }
        adjFor = l;
        adj = out;
        return out;
    }

    private static boolean taken(HunterTreeLayoutPayload l, HunterTreeStatePayload s, int i) {
        return l.nodes().get(i).kind() == 0 || s.taken().get(i);
    }

    /** 0 taken, 1 available, 2 locked: the column of nodes.png. */
    private int nodeState(HunterTreeLayoutPayload l, HunterTreeStatePayload s, int i) {
        if (taken(l, s, i)) return 0;
        for (int j : adjacency(l)[i]) if (taken(l, s, j)) return 1;
        return 2;
    }

    // ── Render ─────────────────────────────────────────────────────────────

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        HunterTreeLayoutPayload l = MiningTreeClient.layout();
        HunterTreeStatePayload s = MiningTreeClient.state();
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, SKY, 0, 0, 0f, 0f, this.width, this.height, 480, 270, 480, 270);
        if (l == null || s == null) {
            super.render(ctx, mouseX, mouseY, delta);
            return;
        }
        int[] rows = rows(l, s.activePreset());
        int hovered = inTree(mouseX, mouseY) && !dragging ? nodeAt(l, rows, toWorldX(mouseX), toWorldY(mouseY)) : -1;
        float vx0 = toWorldX(COL_W) - 12, vy0 = toWorldY(0) - 12, vx1 = toWorldX(this.width) + 12, vy1 = toWorldY(this.height) + 12;

        ctx.enableScissor(COL_W + 2, 6, this.width - 6, this.height - 6);
        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().translate(originX(), originY());
        ctx.getMatrices().scale(zoom, zoom);
        ctx.getMatrices().translate(-camX, -camY);
        try {
            drawEdges(ctx, l, s, vx0, vy0, vx1, vy1);
            if (s.activePreset() == 0) drawWheelMarks(ctx, l, s, rows, vx0, vy0, vx1, vy1);
            drawNodes(ctx, l, s, rows, hovered, vx0, vy0, vx1, vy1);
        } finally {
            ctx.getMatrices().popMatrix();
            ctx.disableScissor();
        }

        List<Text> tip = drawColumn(ctx, l, s, mouseX, mouseY);
        drawFrame(ctx);
        drawTitle(ctx, s);
        drawClassBanner(ctx, s);
        drawBuildPanel(ctx, l, s);
        if (hovered >= 0) tip = nodeTooltip(l, s, hovered);
        else if (tip == null && s.activePreset() == 0 && inTree(mouseX, mouseY) && !dragging)
            tip = wheelTooltip(l, rows, toWorldX(mouseX), toWorldY(mouseY));
        super.render(ctx, mouseX, mouseY, delta);
        if (tip != null && !tip.isEmpty()) ctx.drawTooltip(this.textRenderer, tip, mouseX, mouseY);
    }

    private void drawEdges(DrawContext ctx, HunterTreeLayoutPayload l, HunterTreeStatePayload s,
                           float vx0, float vy0, float vx1, float vy1) {
        boolean frontier = s.points() > 0 && !s.readOnly();
        for (int i = 0; i < l.edgeA().length; i++) {
            int a = l.edgeA()[i], b = l.edgeB()[i];
            boolean ta = taken(l, s, a), tb = taken(l, s, b);
            int st = ta && tb ? 0 : (ta || tb) && frontier ? 1 : 2;
            var na = l.nodes().get(a);
            var nb = l.nodes().get(b);
            boolean arc = na.wheel() && nb.wheel() && Math.abs(na.cx() - nb.cx()) < 0.5 && Math.abs(na.cy() - nb.cy()) < 0.5;
            // Off-screen links cost as much to draw as visible ones; an arc stays inside its wheel's circle.
            float r = arc ? (float) Math.hypot(na.px() - na.cx(), na.py() - na.cy()) : 0;
            float ex0 = arc ? na.cx() - r : Math.min(na.px(), nb.px()), ex1 = arc ? na.cx() + r : Math.max(na.px(), nb.px());
            float ey0 = arc ? na.cy() - r : Math.min(na.py(), nb.py()), ey1 = arc ? na.cy() + r : Math.max(na.py(), nb.py());
            if (ex1 < vx0 || ex0 > vx1 || ey1 < vy0 || ey0 > vy1) continue;
            if (arc) {
                // Same wheel: an arc around its centre, the short way.
                float cx = na.cx(), cy = na.cy();
                double ra = Math.hypot(na.px() - cx, na.py() - cy);
                double angA = Math.atan2(na.py() - cy, na.px() - cx), angB = Math.atan2(nb.py() - cy, nb.px() - cx);
                double dt = angB - angA;
                while (dt > Math.PI) dt -= 2 * Math.PI;
                while (dt < -Math.PI) dt += 2 * Math.PI;
                int steps = Math.max(1, (int) Math.ceil(Math.abs(dt) * ra / 6.0));
                float px = na.px(), py = na.py();
                for (int k = 1; k <= steps; k++) {
                    double t = angA + dt * k / steps;
                    float qx = (float) (cx + ra * Math.cos(t)), qy = (float) (cy + ra * Math.sin(t));
                    segment(ctx, px, py, qx, qy, st);
                    px = qx;
                    py = qy;
                }
            } else {
                segment(ctx, na.px(), na.py(), nb.px(), nb.py(), st);
            }
        }
    }

    /** A 3 px link from one point to another: a dark or glowing rim around a 1 px core. */
    private static void segment(DrawContext ctx, float x0, float y0, float x1, float y1, int st) {
        float dx = x1 - x0, dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 0.01f) return;
        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().translate(x0, y0);
        ctx.getMatrices().rotate((float) Math.atan2(dy, dx));
        int l = (int) Math.ceil(len) + 1;
        ctx.fill(0, -1, l, 2, EDGE_OUTER[st]);
        ctx.fill(0, 0, l, 1, EDGE_CORE[st]);
        ctx.getMatrices().popMatrix();
    }

    private void drawNodes(DrawContext ctx, HunterTreeLayoutPayload l, HunterTreeStatePayload s, int[] rows, int hovered,
                           float vx0, float vy0, float vx1, float vy1) {
        boolean[] found = search.active() ? search.matches(l) : null;
        for (int i = 0; i < l.nodes().size(); i++) {
            var n = l.nodes().get(i);
            if (n.px() < vx0 || n.px() > vx1 || n.py() < vy0 || n.py() > vy1) continue;
            int row = rows[i];
            int st = nodeState(l, s, i);
            int cx = Math.round(n.px()), cy = Math.round(n.py());
            int x = cx - ICON_W / 2, y = cy - ICON_H / 2;
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, NODES, x, y, st * ICON_W, row * ICON_H,
                    ICON_W, ICON_H, ICON_W * 3, ICON_H * ROWS);
            if (i == hovered) TreeSearch.glow(ctx, GLOW, ROWS, row, cx, cy, TreeSearch.HOVER);
            else if (found != null && i < found.length && found[i]) TreeSearch.glow(ctx, GLOW, ROWS, row, cx, cy, TreeSearch.matchColor());
            if (i == armedRefund && armedRefundUntil > System.currentTimeMillis()) {
                int hw = halfW(row) + 2;
                ctx.fill(cx - hw, cy + halfH(row) + 2, cx + hw + 1, cy + halfH(row) + 3, 0xFFFF6A5A);
            }
        }
    }

    // ── Wheel marks ────────────────────────────────────────────────────────

    /**
     * One wheel of the web: its centre and ring radius, the greater-stat icon rows of its one or two small-node stats
     * (most common first) with a node of each, and, when a notable sits in the middle, the unit direction across the
     * wheel that its links leave free.
     */
    private record WheelMark(float cx, float cy, float r, int[] icons, int[] samples, int[] members,
                             boolean middle, float ux, float uy) {}

    /** The greater icon row for a small node's row, or -1 when the row is not a small stat icon. */
    private static int greaterRow(int row) {
        if (row >= ROW_SMALL && row < ROW_SMALL + STAT_COUNT) return row - ROW_SMALL + ROW_MAJOR;
        return switch (row) {
            case 52, 54, 56, 97 -> row + 1;   // Shatter, Powerball, Vault Key and Chart: small then greater
            default -> -1;
        };
    }

    /** The mining view's wheels, worked out once per layout from the nodes the server marks as wheel nodes. */
    private List<WheelMark> wheels(HunterTreeLayoutPayload l, int[] rows) {
        if (wheelsFor == l) return wheels;
        java.util.Map<Long, List<Integer>> groups = new java.util.LinkedHashMap<>();
        for (int i = 0; i < l.nodes().size(); i++) {
            var n = l.nodes().get(i);
            if (!n.wheel()) continue;
            long key = ((long) Math.round(n.cx() * 2) << 32) ^ (Math.round(n.cy() * 2) & 0xFFFFFFFFL);
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(i);
        }
        int[][] adj = adjacency(l);
        List<WheelMark> out = new ArrayList<>();
        for (List<Integer> g : groups.values()) {
            var first = l.nodes().get(g.get(0));
            float cx = first.cx(), cy = first.cy();
            float r = (float) Math.hypot(first.px() - cx, first.py() - cy);
            // Count each small stat icon round the ring; the two most common name the wheel.
            java.util.Map<Integer, int[]> count = new java.util.LinkedHashMap<>();   // greater row -> {count, sample node}
            for (int i : g) {
                int gr = greaterRow(rows[i]);
                if (gr >= 0) count.computeIfAbsent(gr, k -> new int[] {0, i})[0]++;
            }
            if (count.isEmpty()) continue;
            List<java.util.Map.Entry<Integer, int[]>> top = new ArrayList<>(count.entrySet());
            top.sort((a, b) -> b.getValue()[0] - a.getValue()[0]);
            int k = Math.min(2, top.size());
            int[] icons = new int[k], samples = new int[k];
            for (int j = 0; j < k; j++) { icons[j] = top.get(j).getKey(); samples[j] = top.get(j).getValue()[1]; }
            // A notable in the middle (a node off the ring at the centre): the marks go either side of its links.
            boolean middle = false;
            float ux = 1, uy = 0;
            java.util.Set<Integer> ring = new java.util.HashSet<>(g);
            for (int i = 0; i < l.nodes().size() && !middle; i++) {
                var n = l.nodes().get(i);
                if (n.wheel() || Math.abs(n.px() - cx) > 1 || Math.abs(n.py() - cy) > 1) continue;
                middle = true;
                float dx = 0, dy = 0;
                for (int j : adj[i]) {
                    if (!ring.contains(j)) continue;
                    var m = l.nodes().get(j);
                    float ax = m.px() - cx, ay = m.py() - cy;
                    // Fold both links onto one direction so opposite spokes add up.
                    if (ax * dx + ay * dy < 0) { ax = -ax; ay = -ay; }
                    dx += ax;
                    dy += ay;
                }
                float len = (float) Math.hypot(dx, dy);
                if (len > 0.01f) { ux = -dy / len; uy = dx / len; }
            }
            int[] members = g.stream().mapToInt(Integer::intValue).toArray();
            out.add(new WheelMark(cx, cy, r, icons, samples, members, middle, ux, uy));
        }
        wheelsFor = l;
        wheels = out;
        return out;
    }

    /** Where each icon of a wheel's mark goes and how large: {x, y, scale} per icon. */
    private float[][] markSpots(WheelMark w) {
        // Zoomed out, the marks grow (up to what the ring's middle holds) so the tree can still be read.
        float extra = Math.max(1f, Math.min(1.6f, 0.8f / zoom));
        float[][] out = new float[w.icons().length == 1 && w.middle() ? 2 : w.icons().length][];
        if (w.middle()) {
            float sc = Math.min(1.2f * extra, 1.4f), d = 0.55f * w.r();
            for (int j = 0; j < out.length; j++) {
                float sgn = j == 0 ? -1 : 1;
                out[j] = new float[] {w.cx() + sgn * d * w.ux(), w.cy() + sgn * d * w.uy(), sc};
            }
        } else if (out.length == 1) {
            out[0] = new float[] {w.cx(), w.cy(), Math.min(2f * extra, 3.2f)};
        } else {
            float sc = Math.min(1.5f * extra, 1.9f), off = 6.5f * sc + 1;
            out[0] = new float[] {w.cx() - off, w.cy(), sc};
            out[1] = new float[] {w.cx() + off, w.cy(), sc};
        }
        return out;
    }

    /**
     * Each wheel's stat icon inside its ring, under the nodes and a little faded so it reads as a label rather than
     * a node: gold once the wheel has a node taken.
     */
    private void drawWheelMarks(DrawContext ctx, HunterTreeLayoutPayload l, HunterTreeStatePayload s, int[] rows,
                                float vx0, float vy0, float vx1, float vy1) {
        for (WheelMark w : wheels(l, rows)) {
            if (w.cx() + w.r() < vx0 || w.cx() - w.r() > vx1 || w.cy() + w.r() < vy0 || w.cy() - w.r() > vy1) continue;
            boolean any = false;
            for (int i : w.members()) if (taken(l, s, i)) { any = true; break; }
            int col = any ? 0 : 1;
            float[][] spots = markSpots(w);
            for (int j = 0; j < spots.length; j++) {
                int row = w.icons()[Math.min(j, w.icons().length - 1)];
                ctx.getMatrices().pushMatrix();
                ctx.getMatrices().translate(spots[j][0], spots[j][1]);
                ctx.getMatrices().scale(spots[j][2], spots[j][2]);
                ctx.drawTexture(RenderPipelines.GUI_TEXTURED, NODES, -ICON_W / 2, -ICON_H / 2, col * ICON_W, row * ICON_H,
                        ICON_W, ICON_H, ICON_W * 3, ICON_H * ROWS, 0xC8FFFFFF);
                ctx.getMatrices().popMatrix();
            }
        }
    }

    /** "Energy Gain" for a hovered wheel mark, or null. */
    private @Nullable List<Text> wheelTooltip(HunterTreeLayoutPayload l, int[] rows, float wx, float wy) {
        for (WheelMark w : wheels(l, rows)) {
            float[][] spots = markSpots(w);
            for (float[] p : spots) {
                if (Math.abs(wx - p[0]) > 7 * p[2] || Math.abs(wy - p[1]) > 7 * p[2]) continue;
                List<Text> tip = new ArrayList<>();
                for (int i : w.samples()) {
                    var n = l.nodes().get(i);
                    if (n.kind() == 1 && n.stat() >= 0 && n.stat() < l.stats().size()) {
                        var st = l.stats().get(n.stat());
                        tip.add(Text.literal(st.name()).styled(x -> x.withColor(st.rgb())));
                    } else if (n.ability() >= 0 && n.ability() < l.abilities().size()) {
                        tip.add(Text.literal(l.abilities().get(n.ability()).name()).formatted(Formatting.GOLD));
                    }
                }
                if (tip.isEmpty()) return null;
                tip.add(Text.literal("This wheel's small nodes.").formatted(Formatting.DARK_GRAY));
                return tip;
            }
        }
        return null;
    }

    private int nodeAt(HunterTreeLayoutPayload l, int[] rows, float wx, float wy) {
        for (int i = 0; i < l.nodes().size(); i++) {
            var n = l.nodes().get(i);
            if (Math.abs(wx - Math.round(n.px())) <= halfW(rows[i]) + 0.5f && Math.abs(wy - Math.round(n.py())) <= halfH(rows[i]) + 0.5f) return i;
        }
        return -1;
    }

    // ── Column ─────────────────────────────────────────────────────────────

    private static final int PRESET_Y = 62, STATS_Y = 174, RESPEC_Y = 190, AUTO_Y = 206, BUILD_Y = 222, STAT_ROWS_Y = 242;
    /** Auto-spend presets in server order (MiningTreeAutoSpend.Preset); the plaque cycles Off then these. */
    private static final String[] AUTO = {"Energy", "XP", "Money", "Mixed"};
    private static final String[] AUTO_BLURB = {"Most energy on your pickaxe.", "Level up faster.",
            "More ore to sell.", "A bit of everything: ore, energy and XP."};

    /** The Auto plaque shows on the mining view when the server sent a preset. */
    private static boolean autoShown(HunterTreeStatePayload s) {
        return !s.readOnly() && s.activePreset() == 0 && MiningTreeClient.autoPreset() != MiningTreeClient.AUTO_UNKNOWN;
    }

    /** The Build plaque shows on your own tree when the server sent builds. */
    private static boolean buildsShown(HunterTreeStatePayload s) {
        return !s.readOnly() && MiningTreeClient.builds() != null && MiningTreeClient.builds().count() > 0;
    }

    private static String buildLine(MiningTreeClient.Builds b, int i) {
        if (i >= b.unlocked()) return "Locked";
        int a = b.autos()[i];
        return b.spent()[i] + " nodes" + (a >= 0 && a < AUTO.length ? ", auto " + AUTO[a] : "");
    }

    /** Draws the left column; returns the tooltip for whatever in it is hovered. */
    private List<Text> drawColumn(DrawContext ctx, HunterTreeLayoutPayload l, HunterTreeStatePayload s, int mx, int my) {
        ctx.fill(4, 6, COL_W, this.height - 6, 0x480C0406);
        ctx.fill(COL_W, 6, COL_W + 1, this.height - 6, CU_LT);
        ctx.fill(COL_W + 1, 6, COL_W + 2, this.height - 6, CU_DK);
        List<Text> tip = null;

        boolean ro = s.readOnly();
        int view = s.activePreset(), chosen = chosenClass(s), mFree = miningFree(s), aFree = ascFree(s);
        var pools = MiningTreeClient.pools();
        boolean asc = viewCount(s) > 1;
        // Both pools on every view: what is left to spend, gold while points wait.
        poolLine(ctx, 10, "Mining: ", mFree);
        if (overRow(mx, my, 10)) {
            tip = new ArrayList<>();
            tip.add(Text.literal("Mining points").formatted(Formatting.AQUA));
            if (pools != null) tip.add(Text.literal(pools.miningFree() + " to spend. " + (pools.miningEarned() - pools.miningFree())
                    + " of " + pools.miningEarned() + " spent.").formatted(Formatting.GRAY));
            tip.add(Text.literal("One per mining level" + (pools != null ? ", up to " + pools.miningCap() : "") + ".").formatted(Formatting.GRAY));
        }
        if (asc) {
            poolLine(ctx, 21, "Ascendancy: ", aFree);
            if (overRow(mx, my, 21)) {
                tip = new ArrayList<>();
                tip.add(Text.literal("Ascendancy points").formatted(Formatting.AQUA));
                if (pools != null) tip.add(Text.literal(pools.ascFree() + " to spend. " + pools.ascSpent() + " of "
                        + pools.ascEarned() + " spent.").formatted(Formatting.GRAY));
                tip.add(Text.literal("2 per Ascension. They all go into one class.").formatted(Formatting.GRAY));
            }
        }
        ctx.drawText(this.textRenderer, "Level " + s.level(), COL_X + 2, asc ? 32 : 21, CREAM, true);
        if (ro) {
            int y = asc ? 44 : 33;
            for (OrderedText line : this.textRenderer.wrapLines(Text.literal(s.xpLine()), PLAQUE_W)) {
                if (y > PRESET_Y - 10) break;
                ctx.drawText(this.textRenderer, line, COL_X + 2, y, DIM, true);
                y += 10;
            }
        }

        // Two views: the mining tree and your class. The other classes are a grid of crests.
        plaque(ctx, PRESET_Y, view == 0 ? P_TAB_SEL : P_TAB, "Mining", view == 0 ? GOLD : CREAM);
        if (!ro) badge(ctx, PRESET_Y, mFree);
        if (over(mx, my, PRESET_Y)) tip = List.of(Text.literal("Mining tree").formatted(Formatting.AQUA),
                Text.literal("One connected tree. Uses mining points.").formatted(Formatting.GRAY));
        if (asc) {
            boolean mine = chosen >= 0 && view == chosen + 1;
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, PLAQUES, COL_X, CLASS_Y, 0, (mine ? P_TAB_SEL : P_TAB) * PLAQUE_H,
                    PLAQUE_W, PLAQUE_H, PLAQUE_W, PLAQUE_H * 5);
            String label = chosen >= 0 ? VIEWS[chosen + 1] : "Pick a class";
            ctx.drawText(this.textRenderer, label, COL_X + 5, CLASS_Y + 3, chosen >= 0 ? CLASS_RGB[chosen] : CREAM, true);
            if (!ro) badge(ctx, CLASS_Y, aFree);
            if (over(mx, my, CLASS_Y)) {
                tip = new ArrayList<>();
                if (chosen >= 0) {
                    int c = chosen;
                    tip.add(Text.literal(VIEWS[c + 1]).styled(st -> st.withColor(CLASS_RGB[c] & 0xFFFFFF)));
                    tip.add(Text.literal(CLASS_LINE[c]).formatted(Formatting.GRAY));
                    tip.add(Text.literal(ro ? "Their class." : "Your class.").formatted(Formatting.GREEN));
                } else {
                    tip.add(Text.literal("No class yet").formatted(Formatting.AQUA));
                    tip.add(Text.literal("Open a class below and take any node.").formatted(Formatting.GRAY));
                    tip.add(Text.literal("All your ascendancy points go into that class.").formatted(Formatting.GRAY));
                }
            }
            // One pip per ascendancy point: filled = spent, gold outline = waiting.
            if (pools != null && chosen >= 0 && pools.ascEarned() > 0) {
                int n = pools.ascEarned(), step = Math.max(3, Math.min(8, PLAQUE_W / n)), size = step - 1;
                for (int i = 0; i < n && (i + 1) * step <= PLAQUE_W; i++) {
                    int x = COL_X + i * step, y = PIPS_Y;
                    if (i < pools.ascSpent()) ctx.fill(x, y, x + size, y + size, CLASS_RGB[chosen]);
                    else {
                        ctx.fill(x, y, x + size, y + size, GOLD);
                        if (size > 3) ctx.fill(x + 1, y + 1, x + size - 1, y + size - 1, 0xFF1A0E08);
                    }
                }
            }
            ctx.drawText(this.textRenderer, chosen >= 0 ? "Other classes" : "Classes", COL_X + 2, OTHERS_Y, DIM, true);
            int[] others = otherClasses(chosen);
            for (int k = 0; k < others.length; k++) {
                int c = others[k], x = crestX(k), y = crestY(k);
                boolean viewed = view == c + 1;
                if (viewed) {
                    ctx.fill(x - 2, y - 2, x + ICON_W + 2, y + ICON_H + 2, CU_LT);
                    ctx.fill(x - 1, y - 1, x + ICON_W + 1, y + ICON_H + 1, 0xFF1A0E08);
                }
                int col = viewed ? 0 : chosen >= 0 ? 2 : 1;
                ctx.drawTexture(RenderPipelines.GUI_TEXTURED, NODES, x, y, col * ICON_W, (ROW_CREST + c) * ICON_H,
                        ICON_W, ICON_H, ICON_W * 3, ICON_H * ROWS);
                if (mx >= x && mx < x + ICON_W && my >= y && my < y + ICON_H) {
                    tip = new ArrayList<>();
                    tip.add(Text.literal(VIEWS[c + 1]).styled(st -> st.withColor(CLASS_RGB[c] & 0xFFFFFF)));
                    tip.add(Text.literal(CLASS_LINE[c]).formatted(Formatting.GRAY));
                    tip.add(chosen >= 0
                            ? Text.literal("Your points are in " + VIEWS[chosen + 1] + ". Click to look.").formatted(Formatting.DARK_GRAY)
                            : Text.literal("Click to look. Take a node to make it yours.").formatted(Formatting.YELLOW));
                }
            }
        }
        plaque(ctx, STATS_Y, statsOpen ? P_OPEN : P_TAB, statsOpen ? "Hide Stats" : "Show Stats", statsOpen ? 0xFFFFECCC : 0xFFB4A088);
        if (!ro) {
            boolean armed = armedRespecUntil > System.currentTimeMillis();
            plaque(ctx, RESPEC_Y, armed ? P_RESPEC_ARMED : P_RESPEC, armed ? "Confirm?" : "Respec", armed ? 0xFFFFFFFF : CREAM);
            if (over(mx, my, RESPEC_Y)) {
                String cost = s.respecCost() <= 0 ? "free" : "$" + money(s.respecCost());
                tip = armed
                        ? List.of(Text.literal("Click again to refund " + (s.activePreset() == 0 ? "ALL mining and ascendancy points (" : "your ascendancy points (") + cost + ").").formatted(Formatting.RED))
                        : List.of(Text.literal("Refund " + (s.activePreset() == 0 ? "ALL mining and ascendancy points (" : "your ascendancy points (") + cost + ").").formatted(Formatting.GOLD),
                                  Text.literal(s.activePreset() == 0 ? "To change class only, use Respec on a class page."
                                          : "Then you can pick a different class.").formatted(Formatting.GRAY));
            }
        }

        if (autoShown(s)) {
            int a = MiningTreeClient.autoPreset();
            boolean on = a >= 0 && a < AUTO.length;
            plaque(ctx, AUTO_Y, on || autoMenu ? P_TAB_SEL : P_TAB, "Auto: " + (on ? AUTO[a] : "Off"), on ? GOLD : CREAM);
            if (over(mx, my, AUTO_Y)) {
                tip = new ArrayList<>();
                tip.add(Text.literal("Auto-spend").formatted(Formatting.AQUA));
                tip.add(Text.literal(on ? AUTO[a] + ": " + AUTO_BLURB[a] : "Off. You spend every point yourself.").formatted(Formatting.GRAY));
                tip.add(Text.literal("Your points spend themselves on the preset's path, now and as you level.").formatted(Formatting.GRAY));
                tip.add(Text.literal(autoMenu ? "Click to close the choices." : "Click to choose.").formatted(Formatting.YELLOW));
                tip.add(Text.literal("Taking or refunding a node yourself turns it off.").formatted(Formatting.DARK_GRAY));
            }
            if (autoMenu) {
                for (int c = 0; c <= AUTO.length; c++) {
                    int cy = STAT_ROWS_Y + c * 16;
                    boolean cur = c == 0 ? !on : a == c - 1;
                    plaque(ctx, cy, cur ? P_TAB_SEL : P_TAB, c == 0 ? "Off" : AUTO[c - 1], cur ? GOLD : CREAM);
                    if (over(mx, my, cy)) {
                        tip = new ArrayList<>();
                        if (c == 0) {
                            tip.add(Text.literal("Off").formatted(Formatting.AQUA));
                            tip.add(Text.literal("Keep your nodes. New points wait for you.").formatted(Formatting.GRAY));
                        } else {
                            tip.add(Text.literal(AUTO[c - 1]).formatted(Formatting.AQUA));
                            tip.add(Text.literal(AUTO_BLURB[c - 1]).formatted(Formatting.GRAY));
                            tip.add(cur ? Text.literal("Your preset now.").formatted(Formatting.GREEN)
                                    : Text.literal("Rebuilds your mining tree on this path, free. Your class stays.").formatted(Formatting.YELLOW));
                        }
                    }
                }
            }
        }

        if (buildsShown(s)) {
            MiningTreeClient.Builds b = MiningTreeClient.builds();
            plaque(ctx, BUILD_Y, buildMenu ? P_TAB_SEL : P_TAB, b.label(b.active()), b.unlocked() > 1 ? GOLD : CREAM);
            if (over(mx, my, BUILD_Y)) {
                tip = new ArrayList<>();
                tip.add(Text.literal("Saved builds").formatted(Formatting.AQUA));
                tip.add(Text.literal("Each build keeps its own nodes, class and auto-spend.").formatted(Formatting.GRAY));
                if (!b.hint().isEmpty()) tip.add(Text.literal(b.hint()).formatted(Formatting.DARK_GRAY));
                tip.add(Text.literal(buildMenu ? "Click to close the builds." : "Click to choose.").formatted(Formatting.YELLOW));
                tip.add(Text.literal("Right-click to rename this build.").formatted(Formatting.YELLOW));
            }
            if (buildMenu) {
                for (int c = 0; c < b.count(); c++) {
                    int cy = STAT_ROWS_Y + c * 16;
                    boolean cur = c == b.active(), locked = c >= b.unlocked();
                    plaque(ctx, cy, cur ? P_TAB_SEL : P_TAB, b.label(c), cur ? GOLD : locked ? DIM : CREAM);
                    if (over(mx, my, cy)) {
                        tip = new ArrayList<>();
                        tip.add(Text.literal(b.label(c)).formatted(Formatting.AQUA));
                        tip.add(Text.literal(buildLine(b, c)).formatted(Formatting.GRAY));
                        tip.add(cur ? Text.literal("Your build now.").formatted(Formatting.GREEN)
                                : locked ? Text.literal(b.hint()).formatted(Formatting.DARK_GRAY)
                                : Text.literal("Click to switch. Free.").formatted(Formatting.YELLOW));
                        if (!locked) tip.add(Text.literal("Right-click to rename.").formatted(Formatting.YELLOW));
                    }
                }
            }
        }

        if (over(mx,my,STATS_Y)) {
            tip = new ArrayList<>();
            for (int i=0;i<l.stats().size() && i<s.statValue().length;i++)
                tip.add(Text.literal(l.stats().get(i).name() + ": " + percent(s.statValue()[i])).formatted(Formatting.GRAY));
        }
        if (statsOpen && !(autoMenu && autoShown(s)) && !(buildMenu && buildsShown(s))) {
            int ry = STAT_ROWS_Y;
            for (int i = 0; i < l.stats().size() && i < s.statValue().length; i++) {
                if (ry > this.height - 64) break;
                var stat = l.stats().get(i);
                float v = s.statValue()[i], cap = s.statCap()[i];
                if (i < STAT_COUNT) ctx.drawTexture(RenderPipelines.GUI_TEXTURED, STAT_ICONS, COL_X + 2, ry, i * 9, 0, 9, 9, 9 * STAT_COUNT, 9);
                else ctx.fill(COL_X + 3, ry + 2, COL_X + 10, ry + 9, 0xFF000000 | stat.rgb());
                // The server sends cap 0: the mining tree has no cap since 2026-11-03.
                boolean capped = cap > 0 && v >= cap - 1e-6f;
                int col = v <= 0 ? DIM : capped ? GOLD : CREAM;
                ctx.drawText(this.textRenderer, percent(v), COL_X + 14, ry + 1, col, true);
                if (mx >= COL_X && mx < COL_X + PLAQUE_W && my >= ry && my < ry + 11) {
                    tip = new ArrayList<>();
                    tip.add(Text.literal(stat.name()).styled(st -> st.withColor(stat.rgb())));
                    tip.add(Text.literal(percent(v) + " " + stat.description()).formatted(Formatting.GRAY));
                    if (cap > 0) tip.add(Text.literal("Base tree cap " + percent(cap) + (capped ? " (reached)" : ""))
                            .formatted(Formatting.DARK_GRAY));
                }
                ry += 11;
            }
        }
        if (search.active()) {
            int found = search.count(l);
            ctx.drawText(this.textRenderer, found == 0 ? "No matches" : found + (found == 1 ? " match" : " matches"),
                    COL_X + 2, this.height - 34, found == 0 ? 0xFFFF8A7A : 0xFF7CF0FF, true);
            if (found > 0) ctx.drawText(this.textRenderer, "Enter: next", COL_X + 2, this.height - 22, DIM, true);
        } else {
            ctx.drawText(this.textRenderer, "Drag to move", COL_X + 2, this.height - 34, DIM, true);
            ctx.drawText(this.textRenderer, "Scroll to zoom", COL_X + 2, this.height - 22, DIM, true);
        }
        return tip;
    }

    private static final int CLASS_Y = 78, PIPS_Y = 93, OTHERS_Y = 101, CREST_Y = 112, PANEL_W = 124, PANEL_Y = 34;
    private static final int[] CLASS_RGB = {0xFF7FD3C2, 0xFFE8C46A, 0xFFF2862B, 0xFF6AD8E0, 0xFFE8504A, 0xFFD8E6FF};
    private static final String[] CLASS_LINE = {
            "Tricksters of the mine. Call a sprite swarm, or bend how the ore pays you.",
            "Masters of the clock. Trade luck for a steady beat, or make time work for you.",
            "Smiths of the deep forge. Carry a pickaxe perk in your soul, or temper your tools.",
            "Readers of the rock. Crack geodes for jewels, or get more out of the ones you wear.",
            "Keepers of the flow. Pipe your energy straight to you, or make it surge.",
            "Engines of the mine. Turn speed that would go to waste into extra blocks."};
    private int panelBottom;

    /** The class the points are in, 0..5, or -1: from the server, or (older servers) the class page with nodes. */
    private static int chosenClass(HunterTreeStatePayload s) {
        var p = MiningTreeClient.pools();
        if (p != null) return p.chosen();
        int[] spent = s.presetSpent();
        for (int v = 1; v < spent.length && v <= 6; v++) if (spent[v] > 0) return v - 1;
        return -1;
    }

    /** Mining points left, or -1 when an older server sent only the open view's pool. */
    private static int miningFree(HunterTreeStatePayload s) {
        var p = MiningTreeClient.pools();
        return p != null ? p.miningFree() : s.activePreset() == 0 ? s.points() : -1;
    }

    private static int ascFree(HunterTreeStatePayload s) {
        var p = MiningTreeClient.pools();
        return p != null ? p.ascFree() : s.activePreset() > 0 && !classLocked(s) ? s.points() : -1;
    }

    /** The classes in the crest grid: all six before a class is chosen, else the other five. */
    private static int[] otherClasses(int chosen) {
        int[] out = new int[chosen >= 0 ? 5 : 6];
        for (int c = 0, k = 0; c < 6; c++) if (c != chosen) out[k++] = c;
        return out;
    }

    private static int crestX(int k) { return COL_X + (k % 3) * 28 + 1; }
    private static int crestY(int k) { return CREST_Y + (k / 3) * 21; }

    private int crestAt(HunterTreeStatePayload s, double mx, double my) {
        int[] others = otherClasses(chosenClass(s));
        for (int k = 0; k < others.length; k++) {
            int x = crestX(k), y = crestY(k);
            if (mx >= x && mx < x + ICON_W && my >= y && my < y + ICON_H) return others[k];
        }
        return -1;
    }

    private void poolLine(DrawContext ctx, int y, String label, int free) {
        ctx.drawText(this.textRenderer, label, COL_X + 2, y, CREAM, true);
        ctx.drawText(this.textRenderer, free < 0 ? "-" : String.valueOf(free), COL_X + 2 + this.textRenderer.getWidth(label), y,
                free > 0 ? GOLD : DIM, true);
    }

    private static boolean overRow(double mx, double my, int y) {
        return mx >= COL_X && mx < COL_W && my >= y - 1 && my < y + 10;
    }

    /** "+3" in gold at a plaque's right end while points wait. */
    private void badge(DrawContext ctx, int y, int free) {
        if (free <= 0) return;
        String t = "+" + free;
        ctx.drawText(this.textRenderer, t, COL_X + PLAQUE_W - 4 - this.textRenderer.getWidth(t), y + 3, GOLD, true);
    }

    /** Width kept free on the right for the build panel: every class page, when the screen has room. Kept on a
     *  class page before the panel shows, so taking the first node of a class does not move the tree. */
    private int reservedW() {
        HunterTreeStatePayload s = MiningTreeClient.state();
        if (s == null || s.activePreset() <= 0 || this.width - COL_W < 340) return 0;
        return PANEL_W + 8;
    }

    /** Width of the build panel itself: your own class page only, when the screen has room. */
    private int panelW() {
        HunterTreeStatePayload s = MiningTreeClient.state();
        if (reservedW() == 0) return 0;
        return chosenClass(s) == s.activePreset() - 1 ? PANEL_W + 8 : 0;
    }

    /** One line under the title on a class page: yours, a preview, or not picked yet. */
    private void drawClassBanner(DrawContext ctx, HunterTreeStatePayload s) {
        int view = s.activePreset();
        if (view <= 0 || s.readOnly()) return;
        int chosen = chosenClass(s), free = ascFree(s);
        String line, second = null;
        int color;
        if (chosen == view - 1) {
            line = "Your class" + (free > 0 ? ". " + free + (free == 1 ? " point" : " points") + " to spend." : "");
            color = free > 0 ? GOLD : 0xFF8AE08A;
        } else if (chosen < 0) {
            line = "Take any node to make this your class.";
            color = GOLD;
        } else {
            line = "Preview. Your points are in " + VIEWS[chosen + 1] + ".";
            second = "Respec on the " + VIEWS[chosen + 1] + " page to switch.";
            color = 0xFFFF8A7A;
        }
        int cx = (int) originX(), y = 31;
        int w = Math.max(this.textRenderer.getWidth(line), second == null ? 0 : this.textRenderer.getWidth(second));
        ctx.fill(cx - w / 2 - 4, y - 2, cx + w / 2 + 4, y + (second == null ? 10 : 21), 0xB80C0406);
        ctx.drawText(this.textRenderer, line, cx - this.textRenderer.getWidth(line) / 2, y, color, true);
        if (second != null) ctx.drawText(this.textRenderer, second, cx - this.textRenderer.getWidth(second) / 2, y + 11, DIM, true);
    }

    /** Your own class page: every node you took, with its text, so the build reads without hovering. */
    private void drawBuildPanel(DrawContext ctx, HunterTreeLayoutPayload l, HunterTreeStatePayload s) {
        panelBottom = 0;
        if (panelW() == 0) return;
        int c = s.activePreset() - 1, x0 = this.width - 8 - PANEL_W, y = PANEL_Y, wrap = PANEL_W - 10;
        // Majors first, then the small nodes.
        List<Integer> order = new ArrayList<>();
        for (int pass = 0; pass < 2; pass++)
            for (int i = 0; i < l.nodes().size(); i++) {
                var n = l.nodes().get(i);
                if (n.kind() == 0 || !s.taken().get(i)) continue;
                if ((pass == 0) != (n.icon() == 1)) order.add(i);
            }
        List<OrderedText> lines = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        for (int i : order) {
            var n = l.nodes().get(i);
            var ab = n.ability() >= 0 && n.ability() < l.abilities().size() ? l.abilities().get(n.ability()) : null;
            var st = n.stat() >= 0 && n.stat() < l.stats().size() ? l.stats().get(n.stat()) : null;
            String name = ab != null ? ab.name() : st != null ? st.name() : "?";
            String body = ab != null ? String.join(" ", ab.lines()) : st != null ? st.description() : "";
            for (OrderedText t : this.textRenderer.wrapLines(Text.literal(name), wrap)) { lines.add(t); colors.add(CLASS_RGB[c]); }
            for (OrderedText t : this.textRenderer.wrapLines(Text.literal(body), wrap)) { lines.add(t); colors.add(0xFFB8B0C4); }
            lines.add(null);
            colors.add(0);
        }
        int bottom = Math.min(this.height - 14, y + 16 + Math.max(10, lines.size() * 10));
        ctx.fill(x0, y, x0 + PANEL_W, bottom, 0xC80C0406);
        ctx.fill(x0, y, x0 + 1, bottom, CU_LT);
        ctx.drawText(this.textRenderer, s.readOnly() ? "Their build" : "Your build", x0 + 6, y + 3, GOLD, true);
        int ty = y + 15;
        if (order.isEmpty()) ctx.drawText(this.textRenderer, "Nothing taken yet.", x0 + 6, ty, DIM, true);
        for (int k = 0; k < lines.size(); k++) {
            if (ty > bottom - 10) {
                ctx.drawText(this.textRenderer, "...", x0 + 6, bottom - 10, DIM, true);
                break;
            }
            if (lines.get(k) != null) ctx.drawText(this.textRenderer, lines.get(k), x0 + 6, ty, colors.get(k), true);
            ty += lines.get(k) == null ? 4 : 10;
        }
        panelBottom = bottom;
    }

    private void plaque(DrawContext ctx, int y, int row, String label, int color) {
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, PLAQUES, COL_X, y, 0, row * PLAQUE_H, PLAQUE_W, PLAQUE_H,
                PLAQUE_W, PLAQUE_H * 5);
        // A long build or preset name is cut to fit the plaque.
        if (this.textRenderer.getWidth(label) > PLAQUE_W - 4) label = this.textRenderer.trimToWidth(label, PLAQUE_W - 10) + "..";
        ctx.drawText(this.textRenderer, label, COL_X + (PLAQUE_W - this.textRenderer.getWidth(label)) / 2, y + 3, color, true);
    }

    private static boolean over(double mx, double my, int y) {
        return mx >= COL_X && mx < COL_X + PLAQUE_W && my >= y && my < y + PLAQUE_H;
    }

    // ── Frame and title ────────────────────────────────────────────────────

    private void drawFrame(DrawContext ctx) {
        int w = this.width, h = this.height, c = 26;
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, FRAME, c, 0, 30, 0, w - 2 * c, 6, 1, 6, 64, 64);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, FRAME, c, h - 6, 30, 58, w - 2 * c, 6, 1, 6, 64, 64);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, FRAME, 0, c, 0, 40, 6, h - 2 * c, 6, 1, 64, 64);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, FRAME, w - 6, c, 58, 40, 6, h - 2 * c, 6, 1, 64, 64);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, FRAME, 0, 0, 0, 0, c, c, 64, 64);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, FRAME, w - c, 0, 64 - c, 0, c, c, 64, 64);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, FRAME, 0, h - c, 0, 64 - c, c, c, 64, 64);
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, FRAME, w - c, h - c, 64 - c, 64 - c, c, c, 64, 64);
    }

    private void drawTitle(DrawContext ctx, HunterTreeStatePayload s) {
        String label = s.owner();
        int pw = 112, x = (int) originX() - pw / 2, y = 4;
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, TITLE, x, y, 0, 0, pw, 24, pw, 24);
        String t = this.textRenderer.trimToWidth(label, 80);
        ctx.drawText(this.textRenderer, t, x + (pw - this.textRenderer.getWidth(t)) / 2, y + 8, TITLE_TEXT, true);
    }

    // ── Tooltips ───────────────────────────────────────────────────────────

    private List<Text> nodeTooltip(HunterTreeLayoutPayload l, HunterTreeStatePayload s, int i) {
        var n = l.nodes().get(i);
        List<Text> tip = new ArrayList<>();
        HunterTreeLayoutPayload.Stat stat = n.stat() >= 0 && n.stat() < l.stats().size() ? l.stats().get(n.stat()) : null;
        HunterTreeLayoutPayload.Ability ability = n.ability() >= 0 && n.ability() < l.abilities().size() ? l.abilities().get(n.ability()) : null;
        switch (n.kind()) {
            case 0 -> {
                tip.add(Text.literal(ability == null ? "The Seam" : ability.name()).styled(st -> st.withColor(0xF28C28)));
                if (ability != null) for (String line : ability.lines()) tip.add(Text.literal(line).formatted(Formatting.GRAY));
                return tip;
            }
            case 1, 2 -> {
                if (stat == null) return tip;
                tip.add(Text.literal((n.kind() == 2 ? "Greater " : "") + stat.name()).styled(st -> st.withColor(stat.rgb())));
                float v = n.kind() == 2 ? stat.major() : stat.small();
                MutableText line = Text.literal(percent(v) + " ").styled(st -> st.withColor(stat.rgb()));
                tip.add(line.append(Text.literal(stat.description()).formatted(Formatting.GRAY)));
            }
            default -> {
                if (ability == null) return tip;
                boolean key = n.kind() == 4;
                // A Map 6 Trail node comes as an ability (its four stat lines), but it is a plain path node.
                if (n.icon() == ROW_MAP6) tip.add(Text.literal(ability.name()).formatted(Formatting.WHITE));
                else tip.add(Text.literal(ability.name()).formatted(key ? Formatting.LIGHT_PURPLE : Formatting.GOLD, Formatting.BOLD));
                if (key) tip.add(Text.literal("Keystone").formatted(Formatting.LIGHT_PURPLE));
                for (String line : ability.lines()) tip.add(Text.literal(line).formatted(Formatting.GRAY));
            }
        }
        tip.add(Text.empty());
        int st = nodeState(l, s, i);
        if (s.readOnly()) {
            tip.add(st == 0 ? Text.literal("Taken").formatted(Formatting.GREEN) : Text.literal("Not taken").formatted(Formatting.GRAY));
        } else if (st == 0 && ability != null && "Soulforge".equals(ability.name())) {
            tip.add(Text.literal("Click to choose a perk or refund Soulforge.").formatted(Formatting.YELLOW));
        } else if (st == 0) {
            tip.add(Text.literal("Taken").formatted(Formatting.GREEN));
            String cost = s.refundCost() <= 0 ? "free" : "$" + money(s.refundCost());
            boolean armed = s.refundCost() > 0 && armedRefund == i && armedRefundUntil > System.currentTimeMillis();
            tip.add(Text.literal((armed ? "Click again to refund 1 point (" : "Click to refund 1 point (") + cost + ").")
                    .formatted(Formatting.YELLOW));
        } else if (classLocked(s)) {
            // Another class's page: the one-class rule locks it, not a missing path.
            String line = s.xpLine();
            String cls = line.substring("Refund ".length(), line.length() - " to switch class".length());
            tip.add(Text.literal("Your ascendancy points are in " + cls + ". Refund them to switch.").formatted(Formatting.DARK_GRAY));
        } else if (st == 1) {
            tip.add(s.points() > 0 ? Text.literal(s.activePreset() > 0 ? "Click to take (1 ascendancy point)" : "Click to take (1 point)")
                            .formatted(Formatting.YELLOW)
                    : Text.literal("No points left").formatted(Formatting.RED));
        } else {
            tip.add(Text.literal("Take a connected node first").formatted(Formatting.DARK_GRAY));
        }
        return tip;
    }

    /**
     * A class page whose class the player's points are not in. The server's header line for that
     * page reads "Refund &lt;class&gt; to switch class" (PrisonsCore MiningTreeModBridge.stateBody).
     */
    private static boolean classLocked(HunterTreeStatePayload s) {
        return s.activePreset() > 0 && s.xpLine() != null && s.xpLine().startsWith("Refund ")
                && s.xpLine().endsWith("to switch class");
    }

    static String percent(float fraction) {
        double pct = fraction * 100.0;
        // A literal chance far below 0.1% (Map 6) is written out in full, not rounded to 0%.
        if (pct > 1e-7 && pct < 0.05) {
            return java.math.BigDecimal.valueOf(pct).setScale(6, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%";
        }
        long whole = Math.round(pct);
        // No leading "+": "+N%" reads as adding to the base value, not an increased/more modifier.
        return Math.abs(pct - whole) < 0.05 ? whole + "%" : String.format(Locale.US, "%.1f%%", pct);
    }

    static String money(long v) {
        String[] units = {"", "k", "M", "B", "T"};
        double d = v;
        int u = 0;
        while (d >= 1000 && u < units.length - 1) { d /= 1000; u++; }
        String s = u == 0 ? String.valueOf(v) : String.format(Locale.US, "%.1f", d);
        if (s.endsWith(".0")) s = s.substring(0, s.length() - 2);
        return s + units[u];
    }

    // ── Input ──────────────────────────────────────────────────────────────

    @Override
    public boolean mouseClicked(Click click, boolean doubleClick) {
        HunterTreeStatePayload s = MiningTreeClient.state();
        double mx = click.x(), my = click.y();
        if (rename.active()) {
            if (rename.over(mx, my)) return super.mouseClicked(click, doubleClick);
            rename.cancel();
            this.setFocused(null);
        }
        if (click.button() == 1 && s != null && buildsShown(s)) {
            MiningTreeClient.Builds b = MiningTreeClient.builds();
            if (over(mx, my, BUILD_Y)) {
                rename.start(b.active(), BUILD_Y, b.custom(b.active()));
                this.setFocused(rename.field());
                return true;
            }
            if (buildMenu) {
                for (int k = 0; k < b.count() && k < b.unlocked(); k++) {
                    if (!over(mx, my, STAT_ROWS_Y + k * 16)) continue;
                    rename.start(k, STAT_ROWS_Y + k * 16, b.custom(k));
                    this.setFocused(rename.field());
                    return true;
                }
            }
        }
        if (click.button() == 0 && s != null) {
            if (over(mx, my, STATS_Y)) { statsOpen = !statsOpen; return true; }
            if (over(mx, my, PRESET_Y)) {
                if (s.activePreset() != 0) NetworkHandler.sendMiningTreeAction(ACTION_PRESET, 0);
                return true;
            }
            if (viewCount(s) > 1) {
                int target = -1;
                if (over(mx, my, CLASS_Y)) {
                    // Your class, or before you have one, the class page already open (else the first).
                    int c = chosenClass(s);
                    target = c >= 0 ? c + 1 : Math.max(1, s.activePreset());
                } else {
                    int c = crestAt(s, mx, my);
                    if (c >= 0) target = c + 1;
                }
                if (target > 0) {
                    if (target != s.activePreset()) NetworkHandler.sendMiningTreeAction(ACTION_PRESET, target);
                    return true;
                }
            }
            if (autoShown(s) && over(mx, my, AUTO_Y)) {
                autoMenu = !autoMenu;
                buildMenu = false;
                return true;
            }
            if (buildsShown(s) && over(mx, my, BUILD_Y)) {
                buildMenu = !buildMenu;
                autoMenu = false;
                return true;
            }
            if (buildsShown(s) && buildMenu) {
                MiningTreeClient.Builds b = MiningTreeClient.builds();
                for (int k = 0; k < b.count(); k++) {
                    if (!over(mx, my, STAT_ROWS_Y + k * 16)) continue;
                    // Locked builds still go to the server, which answers with how to unlock them.
                    if (k != b.active()) NetworkHandler.sendMiningTreeAction(ACTION_BUILD, k);
                    buildMenu = false;
                    return true;
                }
            }
            if (autoShown(s) && autoMenu) {
                for (int k = 0; k <= AUTO.length; k++) {
                    if (!over(mx, my, STAT_ROWS_Y + k * 16)) continue;
                    int a = MiningTreeClient.autoPreset();
                    int current = a >= 0 && a < AUTO.length ? a + 1 : 0;
                    // Server arg: 0 off, 1..4 a preset (the wire varint cannot be negative). One
                    // click is one rebuild: no stepping through every preset on the way.
                    if (k != current) NetworkHandler.sendMiningTreeAction(ACTION_AUTO, k);
                    autoMenu = false;
                    return true;
                }
            }
            if (!s.readOnly() && over(mx, my, RESPEC_Y)) {
                long now = System.currentTimeMillis();
                if (armedRespecUntil > now) {
                    armedRespecUntil = 0;
                    NetworkHandler.sendMiningTreeAction(ACTION_RESPEC, 0);
                } else {
                    armedRespecUntil = now + CONFIRM_MS;
                }
                return true;
            }
        }
        if (inTree(mx, my)) {
            if (search.focused()) {
                search.field.setFocused(false);
                this.setFocused(null);
            }
            pressed = true;
            dragging = false;
            pressX = mx;
            pressY = my;
            pressCamX = camX;
            pressCamY = camY;
            return true;
        }
        return super.mouseClicked(click, doubleClick);
    }

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        if (!pressed) return super.mouseDragged(click, offsetX, offsetY);
        double dx = click.x() - pressX, dy = click.y() - pressY;
        if (!dragging && dx * dx + dy * dy > 9) dragging = true;
        if (dragging) {
            camX = (float) (pressCamX - dx / zoom);
            camY = (float) (pressCamY - dy / zoom);
            clampCamera();
        }
        return true;
    }

    @Override
    public boolean mouseReleased(Click click) {
        if (!pressed) return super.mouseReleased(click);
        pressed = false;
        if (dragging) { dragging = false; return true; }
        if (click.button() != 0) return true;
        HunterTreeLayoutPayload l = MiningTreeClient.layout();
        HunterTreeStatePayload s = MiningTreeClient.state();
        if (l == null || s == null || s.readOnly()) return true;
        int i = nodeAt(l, rows(l, s.activePreset()), toWorldX(click.x()), toWorldY(click.y()));
        if (i < 0 || l.nodes().get(i).kind() == 0) return true;
        int st = nodeState(l, s, i);
        var node = l.nodes().get(i);
        if (st == 0 && node.ability() >= 0 && "Soulforge".equals(l.abilities().get(node.ability()).name())) {
            NetworkHandler.sendMiningTreeAction(5,i);
            return true;
        }
        long now = System.currentTimeMillis();
        if (st == 1 && s.points() > 0) {
            NetworkHandler.sendMiningTreeAction(ACTION_TAKE, i);
        } else if (st == 0) {
            // A free refund goes through on one click; a paid one still asks twice.
            if (s.refundCost() <= 0 || (armedRefund == i && armedRefundUntil > now)) {
                armedRefund = -1;
                NetworkHandler.sendMiningTreeAction(ACTION_REFUND, i);
            } else {
                armedRefund = i;
                armedRefundUntil = now + CONFIRM_MS;
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (!inTree(mouseX, mouseY) || verticalAmount == 0) return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        float wx = toWorldX(mouseX), wy = toWorldY(mouseY);
        zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, (float) (zoom * Math.pow(1.15, verticalAmount))));
        camX = (float) (wx - (mouseX - originX()) / zoom);
        camY = (float) (wy - (mouseY - originY()) / zoom);
        clampCamera();
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (rename.active()) {
            if (input.key() == GLFW.GLFW_KEY_ENTER || input.key() == GLFW.GLFW_KEY_KP_ENTER) {
                rename.commit();
                this.setFocused(null);
                return true;
            }
            if (input.key() == GLFW.GLFW_KEY_ESCAPE) {
                rename.cancel();
                this.setFocused(null);
                return true;
            }
            return super.keyPressed(input);
        }
        if (input.key() == GLFW.GLFW_KEY_F && input.hasCtrlOrCmd()) {
            focusSearch();
            search.field.setCursorToEnd(false);
            search.field.setSelectionStart(0);
            return true;
        }
        if ((input.key() == GLFW.GLFW_KEY_ENTER || input.key() == GLFW.GLFW_KEY_KP_ENTER) && search.active()) {
            jumpToNextMatch();
            return true;
        }
        if (search.focused()) {
            if (input.key() == GLFW.GLFW_KEY_ESCAPE && !search.field.getText().isEmpty()) {
                search.field.setText("");
                return true;
            }
            return super.keyPressed(input);
        }
        if (input.key() == GLFW.GLFW_KEY_SPACE || input.key() == GLFW.GLFW_KEY_HOME) {
            camX = 0;
            camY = 0;
            zoom = 1f;
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharInput input) {
        if (rename.active()) return super.charTyped(input);
        // Typing a letter anywhere on the screen starts a search, as in PoE.
        if (!search.focused() && Character.isLetterOrDigit(input.codepoint()) && (input.modifiers() & GLFW.GLFW_MOD_CONTROL) == 0) focusSearch();
        return super.charTyped(input);
    }

    private void focusSearch() {
        this.setFocused(search.field);
        search.field.setFocused(true);
    }

    /** Centre the view on the next node the search matches, zooming in if the view is far out. */
    private void jumpToNextMatch() {
        HunterTreeLayoutPayload l = MiningTreeClient.layout();
        if (l == null) return;
        int i = search.next(l);
        if (i < 0) return;
        var n = l.nodes().get(i);
        camX = n.px();
        camY = n.py();
        zoom = Math.max(zoom, 1f);
        clampCamera();
    }

    /** Keep at least part of the tree in view. */
    private void clampCamera() {
        HunterTreeLayoutPayload l = MiningTreeClient.layout();
        if (l == null) return;
        float minX = 0, maxX = 0, minY = 0, maxY = 0;
        for (var n : l.nodes()) {
            minX = Math.min(minX, n.px()); maxX = Math.max(maxX, n.px());
            minY = Math.min(minY, n.py()); maxY = Math.max(maxY, n.py());
        }
        camX = Math.max(minX, Math.min(maxX, camX));
        camY = Math.max(minY, Math.min(maxY, camY));
    }
}
