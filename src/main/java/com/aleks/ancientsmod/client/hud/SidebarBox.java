package com.aleks.ancientsmod.client.hud;

import net.minecraft.client.MinecraftClient;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardDisplaySlot;
import net.minecraft.scoreboard.ScoreboardEntry;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.Team;

/** The space the server's sidebar can take, or null when there is none. Measured a few times a second. */
final class SidebarBox {

    private static long readAt;
    private static int textW = -1;
    private static boolean drawn;

    private SidebarBox() {}

    static HudPlacement.Box of(MinecraftClient mc, int screenW, int screenH) {
        long now = System.currentTimeMillis();
        if (now - readAt > 250) {
            readAt = now;
            read(mc);
        }
        return textW < 0 ? null : HudPlacement.board(screenW, screenH, textW, drawn);
    }

    private static void read(MinecraftClient mc) {
        textW = -1;
        if (mc.world == null || mc.player == null) return;
        Scoreboard board = mc.world.getScoreboard();
        ScoreboardObjective o = null;
        Team own = board.getScoreHolderTeam(mc.player.getNameForScoreboard());
        if (own != null) {
            ScoreboardDisplaySlot slot = ScoreboardDisplaySlot.fromFormatting(own.getColor());
            if (slot != null) o = board.getObjectiveForSlot(slot);
        }
        if (o == null) o = board.getObjectiveForSlot(ScoreboardDisplaySlot.SIDEBAR);
        if (o == null) return;
        // The drawn board's title is glyphs from the pack, and it stands above the title line.
        drawn = o.getDisplayName().getString().codePoints().anyMatch(c -> c >= 0xE000 && c <= 0xF8FF);
        int w = mc.textRenderer.getWidth(o.getDisplayName());
        for (ScoreboardEntry e : board.getScoreboardEntries(o)) {
            if (e.hidden()) continue;
            w = Math.max(w, mc.textRenderer.getWidth(Team.decorateName(board.getScoreHolderTeam(e.owner()), e.name())));
        }
        textW = w;
    }
}
