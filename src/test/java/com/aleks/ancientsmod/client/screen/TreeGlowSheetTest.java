package com.aleks.ancientsmod.client.screen;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.File;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The search and hover rings come from a second sheet with one row per icon (scripts/node_glow.py). New icon rows without
 * a regenerated ring sheet stretched every ring on the mining tree off its node (2026-12-12).
 */
class TreeGlowSheetTest {
    @Test void everyIconRowHasARing() throws Exception {
        for (String tree : new String[]{"mining", "hunter"}) {
            String dir = "src/main/resources/assets/ancientsmod/textures/gui/" + tree + "/";
            var icons = ImageIO.read(new File(dir + "nodes.png"));
            var rings = ImageIO.read(new File(dir + "nodes_glow.png"));
            assertEquals(0, icons.getHeight() % 17, tree);
            assertEquals(25, rings.getWidth(), tree);
            assertEquals(icons.getHeight() / 17 * 21, rings.getHeight(), tree + ": run scripts/node_glow.py");
        }
    }

    @Test void theMiningScreenReadsEveryRow() throws Exception {
        var rows = MiningTreeScreen.class.getDeclaredField("ROWS");
        rows.setAccessible(true);
        var icons = ImageIO.read(new File("src/main/resources/assets/ancientsmod/textures/gui/mining/nodes.png"));
        assertEquals(icons.getHeight() / 17, rows.getInt(null));
    }
}
