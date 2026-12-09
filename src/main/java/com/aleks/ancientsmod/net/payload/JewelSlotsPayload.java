package com.aleks.ancientsmod.net.payload;

import com.aleks.ancientsmod.net.Protocol;
import net.minecraft.network.PacketByteBuf;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The player's jewel sockets (server → mod), for the jewel-slot HUD.
 *
 * <p>Wire: {@code count}, then per slot {@code state, requiredPrestige,
 * rarityOrdinal, familyName, displayName, modelPath, statCount, statLines[],
 * loreCount, loreLines[]}. Every field is written for every slot regardless of
 * state, so the decode never branches on the wire — unused fields arrive as
 * 0 / "".
 *
 * <p>{@code count} is the server's to state: it sends as many sockets as it
 * believes this client reads, so everything downstream sizes itself off
 * {@link #slots()} rather than off {@link Protocol#MAX_JEWEL_SLOTS}. A count
 * above that cap is clamped and the surplus left in the buffer, which
 * {@code NetworkHandler} discards.
 *
 * <p>{@code displayName} and {@code modelPath} are server-authored on purpose.
 * This class used to carry only the parts (rarity ordinal + type name) and let
 * the client reassemble the label and pick the texture, which cannot express a
 * unique: Gravecall came out as "Divine Aetheric Jewel" wearing the generic
 * gem, and its effect text never arrived at all because a unique has no stats.
 */
public record JewelSlotsPayload(List<Slot> slots) {

    public static JewelSlotsPayload decode(PacketByteBuf buf) {
        int count = Math.min(buf.readByte() & 0xFF, Protocol.MAX_JEWEL_SLOTS);
        List<Slot> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int state = buf.readByte() & 0xFF;
            int requiredPrestige = buf.readByte() & 0xFF;
            int rarityOrdinal = buf.readByte() & 0xFF;
            String familyName = buf.readString(Protocol.JEWEL_MAX_FAMILY_CHARS);
            String displayName = buf.readString(Protocol.JEWEL_MAX_NAME_CHARS);
            String modelPath = buf.readString(Protocol.JEWEL_MAX_MODEL_CHARS);
            // statCount is on the wire ahead of the lines it counts, unlike the
            // outer socket count above: a server gated on Protocol.PROTOCOL_MINOR
            // never sends more than this client's own MAX_JEWEL_STATS ceiling, so
            // clamping here is a safety net, not something expected to trigger.
            int statCount = Math.min(buf.readByte() & 0xFF, Protocol.MAX_JEWEL_STATS);
            List<String> stats = new ArrayList<>(statCount);
            for (int s = 0; s < statCount; s++) {
                stats.add(buf.readString(Protocol.JEWEL_MAX_STAT_CHARS));
            }
            int loreCount = Math.min(buf.readByte() & 0xFF, Protocol.MAX_JEWEL_LORE);
            List<String> lore = new ArrayList<>(loreCount);
            for (int s = 0; s < loreCount; s++) {
                lore.add(buf.readString(Protocol.JEWEL_MAX_STAT_CHARS));
            }
            if (state > Protocol.JEWEL_STATE_FILLED) state = Protocol.JEWEL_STATE_EMPTY;
            if (rarityOrdinal > 7) rarityOrdinal = 7;
            out.add(new Slot(state, requiredPrestige, rarityOrdinal, familyName,
                    displayName, modelPath,
                    Collections.unmodifiableList(stats),
                    Collections.unmodifiableList(lore)));
        }
        return new JewelSlotsPayload(Collections.unmodifiableList(out));
    }

    public record Slot(int state, int requiredPrestige, int rarityOrdinal,
                       String familyName, String displayName, String modelPath,
                       List<String> statLines, List<String> loreLines) {

        public boolean isLocked() { return state == Protocol.JEWEL_STATE_LOCKED; }
        public boolean isFilled() { return state == Protocol.JEWEL_STATE_FILLED; }

        /**
         * A filled socket whose jewel does nothing right now: its socket's source is gone (Plouton's
         * Girdle taken off) or it is a second copy past a unique's limit. The server marks both by
         * putting a red "Inactive: ..." line first, so no protocol field is needed.
         */
        public boolean isInactive() {
            if (!isFilled() || statLines.isEmpty()) return false;
            return statLines.get(0).replaceAll("§.", "").startsWith("Inactive:");
        }
    }
}
