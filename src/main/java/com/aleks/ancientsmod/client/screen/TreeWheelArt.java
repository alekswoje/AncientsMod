package com.aleks.ancientsmod.client.screen;

import com.aleks.ancientsmod.net.payload.HunterTreeLayoutPayload;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

/**
 * The faint picture of what each wheel gives, behind its ring on the mining and Hunter trees (owner 2026-12-18 and
 * 12-19, PoE style, "soft glow"): a blurred shape in the theme's colour, a little brighter once the wheel has a node
 * taken. The server sends each as a label "art:&lt;name&gt;" at the wheel's centre; a server that sends none gets no
 * pictures. A label with no wheel round it is a fork (Hunter tree) and its picture sits between the two arms.
 */
final class TreeWheelArt {
    private static final int CELL = 128, PER_ROW = 7;
    /** A fork's picture is drawn as if for a wheel this large, and lights up with any node this near its middle. */
    static final float FORK_R = 30f, FORK_REACH = 50f;

    /** One picture: its centre, ring radius, sheet cell and the nodes that light it up. */
    record Wheel(float cx, float cy, float r, int cell, int[] members) {}

    private final Identifier sheet;
    private final List<String> names;
    private HunterTreeLayoutPayload wheelsFor;
    private List<Wheel> wheels = List.of();

    /** {@code names} are the sheet's cells in order, {@value #PER_ROW} to a row. */
    TreeWheelArt(Identifier sheet, List<String> names) {
        this.sheet = sheet;
        this.names = names;
    }

    /** The layout's pictures, worked out once per layout. */
    List<Wheel> wheels(HunterTreeLayoutPayload l) {
        if (wheelsFor == l) return wheels;
        Map<Long, List<Integer>> groups = new HashMap<>();
        for (int i = 0; i < l.nodes().size(); i++) {
            var n = l.nodes().get(i);
            if (n.wheel()) groups.computeIfAbsent(centreKey(n.cx(), n.cy()), k -> new ArrayList<>()).add(i);
        }
        List<Wheel> out = new ArrayList<>();
        for (var label : l.labels()) {
            if (!label.name().startsWith("art:")) continue;
            int cell = names.indexOf(label.name().substring(4));
            if (cell < 0) continue;
            float cx = label.px(), cy = label.py(), r = FORK_R;
            List<Integer> g = groups.get(centreKey(cx, cy));
            boolean ring = g != null;
            if (ring) {
                var first = l.nodes().get(g.get(0));
                r = (float) Math.hypot(first.px() - cx, first.py() - cy);
            } else {
                g = new ArrayList<>();
            }
            // A fork's nodes, or a notable in the middle of a ring.
            float reach = ring ? 1f : FORK_REACH;
            for (int i = 0; i < l.nodes().size(); i++) {
                var n = l.nodes().get(i);
                if (!n.wheel() && Math.hypot(n.px() - cx, n.py() - cy) <= reach) g.add(i);
            }
            if (g.isEmpty()) continue;
            out.add(new Wheel(cx, cy, r, cell, g.stream().mapToInt(Integer::intValue).toArray()));
        }
        wheelsFor = l;
        wheels = out;
        return out;
    }

    private static long centreKey(float x, float y) {
        return ((long) Math.round(x * 2) << 32) ^ (Math.round(y * 2) & 0xFFFFFFFFL);
    }

    /** Draws every picture in the given world rectangle; call it before the links and nodes. */
    void draw(DrawContext ctx, HunterTreeLayoutPayload l, IntPredicate taken, float x0, float y0, float x1, float y1) {
        int rows = (names.size() + PER_ROW - 1) / PER_ROW;
        for (Wheel w : wheels(l)) {
            float half = 1.5f * w.r();
            if (w.cx() + half < x0 || w.cx() - half > x1 || w.cy() + half < y0 || w.cy() - half > y1) continue;
            boolean any = false;
            for (int i : w.members()) if (taken.test(i)) { any = true; break; }
            ctx.getMatrices().pushMatrix();
            ctx.getMatrices().translate(w.cx(), w.cy());
            ctx.getMatrices().scale(2 * half / CELL, 2 * half / CELL);
            ctx.drawTexture(RenderPipelines.GUI_TEXTURED, sheet, -CELL / 2, -CELL / 2,
                    (w.cell() % PER_ROW) * CELL, (w.cell() / PER_ROW) * CELL, CELL, CELL,
                    CELL * PER_ROW, CELL * rows, any ? 0xFFFFFFFF : 0xB4FFFFFF);
            ctx.getMatrices().popMatrix();
        }
    }
}
