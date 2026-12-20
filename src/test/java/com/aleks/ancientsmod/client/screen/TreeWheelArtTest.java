package com.aleks.ancientsmod.client.screen;

import com.aleks.ancientsmod.net.payload.HunterTreeLayoutPayload;
import net.minecraft.util.Identifier;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TreeWheelArtTest {
    @Test void sheetsHoldEveryName() throws Exception {
        check("mining", MiningTreeScreen.ART);
        check("hunter", HunterTreeScreen.ART);
    }

    private static void check(String tree, List<String> names) throws Exception {
        var img = ImageIO.read(new File("src/main/resources/assets/ancientsmod/textures/gui/" + tree + "/wheel_art.png"));
        assertEquals(128 * 7, img.getWidth(), tree);
        assertEquals(128 * ((names.size() + 6) / 7), img.getHeight(), tree + ": run tools/draw_" + tree + "_wheel_art.py");
    }

    /** The server's live Map 6 Hunter layout (PrisonsCore HunterWheelArtTest writes it): every picture finds its wheel or fork. */
    @Test void everyHunterPictureIsPlaced() throws Exception {
        HunterTreeLayoutPayload l;
        try (var in = getClass().getResourceAsStream("/hunter-tree-layout-map6.bin")) {
            l = HunterTreeLayoutPayload.decode(in.readAllBytes());
        }
        var wheels = new TreeWheelArt(Identifier.of("ancientsmod", "x"), HunterTreeScreen.ART).wheels(l);
        assertEquals(l.labels().size(), wheels.size());
        assertEquals(60, wheels.size());
        int forks = 0;
        for (var w : wheels) {
            if (w.r() == TreeWheelArt.FORK_R) {
                forks++;
                assertEquals(5, w.members().length, "a fork's split and its two arms");
            } else {
                assertTrue(w.members().length >= 4, "wheel members " + w.members().length);
            }
        }
        assertEquals(4, forks);
    }
}
