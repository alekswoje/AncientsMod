package com.aleks.ancientsmod.client.hud;

import com.aleks.ancientsmod.net.Protocol;
import com.aleks.ancientsmod.net.payload.JewelSlotsPayload;

import java.util.List;

/** Client-side jewel socket state, replaced wholesale by each server push. */
public final class JewelState {

    private static volatile List<JewelSlotsPayload.Slot> slots = List.of();

    private JewelState() {}

    public static void update(JewelSlotsPayload payload) {
        slots = payload.slots();
        // A server only pushes 4 sockets once it knows about the fourth one,
        // which landed alongside the ANCT-525 rarity-word rename — so the count
        // doubles as a signal for which vocabulary generation this server
        // speaks. See ServerVocabulary for how that's used and its failure mode.
        com.aleks.ancientsmod.client.loot.ServerVocabulary.noteJewelSlotCount(slots.size());
        // Pushes are rare (join, handshake, socket changes, prestige), so this
        // is a couple of lines a session and makes "is the HUD empty or is the
        // packet missing?" answerable straight from the client log.
        com.aleks.ancientsmod.AncientsMod.LOGGER.info("AncientsMod: jewel slots updated ({} slots)",
                slots.size());
    }

    /** Index of the socket an Empty Setting opens (the fifth). */
    private static final int SETTING_SLOT = 4;

    /**
     * Socket indexes in the order they are drawn, top to bottom. An open (or filled) setting
     * socket is drawn second, right under socket 1, so the sockets a player can use sit together
     * at the top; the rest follow by index (Map 6: 1, 2, 3, then the Ascension 2/3 sockets 5 and 6,
     * then a granted socket 7). Every locked socket goes to the bottom.
     */
    static List<Integer> drawOrder(List<JewelSlotsPayload.Slot> current) {
        List<Integer> order = new java.util.ArrayList<>(current.size());
        boolean settingOpen = current.size() > SETTING_SLOT && !current.get(SETTING_SLOT).isLocked();
        for (int i = 0; i < current.size(); i++) {
            if (i == SETTING_SLOT) continue;
            order.add(i);
            if (i == 0 && settingOpen) order.add(SETTING_SLOT);
        }
        if (current.size() > SETTING_SLOT && !settingOpen) order.add(SETTING_SLOT);
        // Every locked socket goes to the bottom (owner 2026-12-09): a Plouton's Girdle socket sat
        // under the Ascension 2/3 padlocks. Stable, so the open sockets keep the order above.
        List<Integer> open = new java.util.ArrayList<>(order.size());
        List<Integer> locked = new java.util.ArrayList<>();
        for (int i : order) (current.get(i).isLocked() ? locked : open).add(i);
        open.addAll(locked);
        return open;
    }

    /** Row of socket {@code index} on screen; see {@link #drawOrder}. */
    public static int rowOf(int index) {
        int row = drawOrder(slots).indexOf(index);
        return row < 0 ? index : row;
    }

    /** Socket index drawn at {@code row}; inverse of {@link #rowOf}. */
    public static int indexAtRow(int row) {
        List<Integer> order = drawOrder(slots);
        return row >= 0 && row < order.size() ? order.get(row) : row;
    }

    public static List<JewelSlotsPayload.Slot> slots() {
        return slots;
    }

    /**
     * Sockets actually drawn: every one that is not locked (owner 2026-12-10: locked sockets are
     * hidden everywhere, the padlock row read as "Ascension 1 opens three of these" and as clutter).
     * {@link #drawOrder} puts every locked socket last, so these are exactly rows 0 to n-1.
     */
    public static int visibleCount() {
        int n = 0;
        for (JewelSlotsPayload.Slot slot : slots) if (!slot.isLocked()) n++;
        return n;
    }

    /**
     * Sockets the server's last push carried — and therefore the number of
     * name/model pairs it is writing per page in the loadout packet, which has
     * no width field of its own.
     *
     * <p>Before anything has arrived this answers {@link
     * Protocol#PRESTIGE_JEWEL_SLOTS}: a server that knows this client's protocol
     * minor writes four for most accounts, five for one with the fifth socket,
     * and an older one always writes three. {@code JewelLoadoutsPayload} works
     * out which for itself rather than depending on the two packets arriving
     * in order.
     */
    public static int socketWireWidth() {
        List<JewelSlotsPayload.Slot> current = slots;
        return current.isEmpty() ? Protocol.PRESTIGE_JEWEL_SLOTS : current.size();
    }

    /** True until the server has pushed anything (vanilla-ish servers, pre-join). */
    public static boolean isEmpty() {
        return visibleCount() == 0;
    }

    public static void clear() {
        slots = List.of();
    }
}
