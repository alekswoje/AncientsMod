package com.aleks.ancientsmod.client.map;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The minimap must show the right ground everywhere, and walking must not repaint the whole picture. */
class SlidingPictureTest {
    private static final int RADIUS = 60;

    /** The texture as the graphics card has it: a pixel only arrives through dirty(). */
    private static final class Card implements SlidingPicture.Target {
        final int n;
        final int[] image, texture;
        int painted;
        Card(int n) { this.n = n; image = new int[n * n]; texture = new int[n * n]; }
        @Override public void set(int x, int y, int argb) { image[y * n + x] = argb; painted++; }
        @Override public void dirty(int x, int y, int w, int h) {
            assertTrue(x >= 0 && y >= 0 && w > 0 && h > 0 && x + w <= n && y + h <= n);
            for (int j = y; j < y + h; j++) System.arraycopy(image, j * n + x, texture, j * n + x, w);
        }
    }

    private static SlidingPicture.Source ground(int salt) {
        return (wx, wz) -> (int) (Math.round(wx * 8) * 73856093L ^ Math.round(wz * 8) * 19349663L ^ salt);
    }

    private static void check(SlidingPicture p, Card card, double px, double pz, double zoom, int salt) {
        for (int j = -RADIUS; j <= RADIUS; j += 3) for (int i = -RADIUS; i <= RADIUS; i += 3) {
            long gx = (long) Math.floor(px / zoom) + i, gz = (long) Math.floor(pz / zoom) + j;
            double wx = (gx + 0.5) * zoom, wz = (gz + 0.5) * zoom;
            int tx = Math.min(p.n - 1, (int) (p.coord(wx) * p.n)), ty = Math.min(p.n - 1, (int) (p.coord(wz) * p.n));
            assertEquals(ground(salt).at(wx, wz), card.texture[ty * p.n + tx], "at " + px + ", " + pz + " offset " + i + ", " + j);
        }
    }

    @Test void showsTheRightGroundWhereverYouGo() {
        for (double zoom : new double[]{0.5, 2, 3.90625}) {
            SlidingPicture p = new SlidingPicture(RADIUS);
            Card card = new Card(p.n);
            Random rnd = new Random(7);
            double x = -30, z = 12;
            int salt = 1;
            for (int step = 0; step < 600; step++) {
                double reach = step % 50 == 49 ? 5000 : step % 7 == 0 ? 40 * zoom : 3 * zoom;
                x += (rnd.nextDouble() - 0.5) * 2 * reach;
                z += (rnd.nextDouble() - 0.5) * 2 * reach;
                if (step % 90 == 60) { salt++; p.refresh(); }
                p.update(x, z, zoom, ground(salt), card);
                if (!p.sweeping()) check(p, card, x, z, zoom, salt);
            }
        }
    }

    @Test void walkingPaintsAlmostNothing() {
        SlidingPicture p = new SlidingPicture(RADIUS);
        Card card = new Card(p.n);
        p.update(0, 0, 2, ground(1), card);
        assertEquals(p.n * p.n, card.painted);
        card.painted = 0;
        int frames = 1000;
        for (int f = 1; f <= frames; f++) p.update(f * 0.05, f * 0.03, 2, ground(1), card);
        assertTrue(card.painted < p.n * 60, "painted " + card.painted + " pixels over " + frames + " frames of walking");
    }

    @Test void changedDataIsSpreadOverFrames() {
        SlidingPicture p = new SlidingPicture(RADIUS);
        Card card = new Card(p.n);
        p.update(0, 0, 2, ground(1), card);
        p.refresh();
        int frames = 0;
        while (p.sweeping()) {
            card.painted = 0;
            p.update(0, 0, 2, ground(2), card);
            assertTrue(card.painted <= SlidingPicture.SWEEP_ROWS * p.n);
            assertTrue(++frames < 20);
        }
        check(p, card, 0, 0, 2, 2);
    }
}
