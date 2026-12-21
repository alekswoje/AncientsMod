package com.aleks.ancientsmod.client.hud;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The minimap is on the screen and off the scoreboard at every window size (owner 2026-12-21). */
class HudPlacementTest {

    @Test void aMapPlacedOn1440pStaysOnThe1080pScreen() {
        assertEquals(529, HudPlacement.x(742, 853, 640, 105), "keeps its 6 px to the right edge");
        assertEquals(535, HudPlacement.x(742, 0, 640, 105), "saved by an older version");
        assertEquals(10, HudPlacement.x(10, 853, 640, 105), "a widget on the left stays put");
    }

    @Test void neverOffScreenAndNeverOverTheTallestBoard() {
        int[][] windows = {{2560, 1440}, {2560, 1369}, {1920, 1080}, {1920, 1009}, {1366, 768}, {1280, 720}, {3840, 2160}, {3440, 1440}};
        for (int[] win : windows) for (int gui = 1; gui <= 6; gui++) {
            int w = (win[0] + gui - 1) / gui, h = (win[1] + gui - 1) / gui;
            if (w < 427 || h < 240) continue;   // the client does not offer that GUI scale
            for (float scale : new float[]{0.5f, 0.7f, 1f, 1.5f}) for (int size : new int[]{60, 150, 240}) for (int text : new int[]{90, 140, 212}) {
                int sw = Math.round(size * scale), sh = Math.round((size + 11) * scale);
                int x = HudPlacement.x(w - sw - 5, w, w, sw), y = HudPlacement.fit(5, h, sh);
                HudPlacement.Box board = HudPlacement.board(w, h, text, true);
                HudPlacement.Spot s = HudPlacement.map(x, y, size, 11, scale, w, h, board);
                HudPlacement.Box b = HudPlacement.box(s, 11, scale);
                String at = win[0] + "x" + win[1] + " gui " + gui + " scale " + scale + " size " + size + " board " + text + " -> " + s;
                assertFalse(b.hits(board), at);
                if (sh > h) continue;           // bigger than the window whatever we do
                assertTrue(b.left() >= 0 && b.top() >= 0 && b.right() <= w && b.bottom() <= h, at);
                assertTrue(s.size() > 0 && b.right() - b.left() >= Math.min(sw * 0.65, 38), at);
            }
        }
    }

    @Test void theOwnersTwoMonitors() {
        for (int[] win : new int[][]{{2560, 1440}, {2560, 1369}, {1920, 1080}, {1920, 1009}}) {
            int w = (win[0] + 2) / 3, h = (win[1] + 2) / 3;
            HudPlacement.Spot s = HudPlacement.map(HudPlacement.x(742, 853, w, 105), 5, 150, 11, 0.7f, w, h, HudPlacement.board(w, h, 140, true));
            System.out.println(win[0] + "x" + win[1] + " " + s + " " + HudPlacement.board(w, h, 140, true));
            assertTrue(s.size() * 0.7f >= 56, "still readable: " + s);
        }
    }

    @Test void aMapPutElsewhereIsLeftAlone() {
        HudPlacement.Box board = HudPlacement.board(853, 480, 140, true);
        assertEquals(new HudPlacement.Spot(10, 200, 150), HudPlacement.map(10, 200, 150, 11, 1f, 853, 480, board));
        assertEquals(new HudPlacement.Spot(742, 5, 150), HudPlacement.map(742, 5, 150, 11, 0.7f, 853, 480, null));
    }
}
