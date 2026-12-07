package com.aleks.ancientsmod.net;

import com.aleks.ancientsmod.AncientsMod;
import com.aleks.ancientsmod.client.DuelState;
import com.aleks.ancientsmod.client.GangRoster;
import com.aleks.ancientsmod.client.RiftTexturePackManager;
import com.aleks.ancientsmod.client.ServerAllowlist;
import com.aleks.ancientsmod.client.bugreport.BugReportClient;
import com.aleks.ancientsmod.client.cellterm.CellTermClient;
import com.aleks.ancientsmod.client.pv.PvClient;
import com.aleks.ancientsmod.client.suggest.SuggestClient;
import com.aleks.ancientsmod.client.nametag.NametagClient;
import com.aleks.ancientsmod.client.gangping.GangPingManager;
import com.aleks.ancientsmod.client.hud.BoosterState;
import com.aleks.ancientsmod.client.hud.CooldownState;
import com.aleks.ancientsmod.client.hud.EventState;
import com.aleks.ancientsmod.client.hud.RiftBudgetState;
import com.aleks.ancientsmod.client.hud.MeteoriteState;
import com.aleks.ancientsmod.client.hud.MiningStatsState;
import com.aleks.ancientsmod.client.hud.OutpostState;
import com.aleks.ancientsmod.client.hud.PveStatsState;
import com.aleks.ancientsmod.net.payload.OutpostStatePayload;
import com.aleks.ancientsmod.net.payload.BoosterUpdatePayload;
import com.aleks.ancientsmod.net.payload.BugReportAiReplyPayload;
import com.aleks.ancientsmod.net.payload.BugReportErrorPayload;
import com.aleks.ancientsmod.net.payload.BugReportFiledPayload;
import com.aleks.ancientsmod.net.payload.BugReportOpenPayload;
import com.aleks.ancientsmod.net.payload.SuggestErrorPayload;
import com.aleks.ancientsmod.net.payload.SuggestFiledPayload;
import com.aleks.ancientsmod.net.payload.SuggestOpenPayload;
import com.aleks.ancientsmod.net.payload.NametagAppliedPayload;
import com.aleks.ancientsmod.net.payload.NametagErrorPayload;
import com.aleks.ancientsmod.net.payload.NametagOpenPayload;
import com.aleks.ancientsmod.net.payload.CooldownsPayload;
import com.aleks.ancientsmod.net.payload.EventTimersPayload;
import com.aleks.ancientsmod.net.payload.RiftBudgetPayload;
import com.aleks.ancientsmod.net.payload.MeteoriteHudPayload;
import com.aleks.ancientsmod.net.payload.MiningStatsPayload;
import com.aleks.ancientsmod.net.payload.PveStatsPayload;
import com.aleks.ancientsmod.net.payload.DuelStatePayload;
import com.aleks.ancientsmod.net.payload.GangPingPayload;
import com.aleks.ancientsmod.net.payload.GangRosterPayload;
import com.aleks.ancientsmod.net.payload.HudUpdatePayload;
import com.aleks.ancientsmod.net.payload.MeteorPingPayload;
import com.aleks.ancientsmod.net.payload.MiningRushPingPayload;
import com.aleks.ancientsmod.net.payload.MiningRushPingClearPayload;
import com.aleks.ancientsmod.net.payload.CellTermBundlePayload;
import com.aleks.ancientsmod.net.payload.PointGainPayload;
import com.aleks.ancientsmod.net.payload.PvBundlePayload;
import com.aleks.ancientsmod.render.FloatingNumberRenderer;
import com.aleks.ancientsmod.render.PowerballRenderer;
import com.aleks.ancientsmod.render.RiftHud;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.PacketByteBuf;

/**
 * Dispatches inbound server packets on {@link Protocol#CHANNEL_V1} to renderers.
 *
 * <p>The handler is paranoid on purpose — every step (size check, type id,
 * rate limit, payload decode) can abort the packet. Nothing throws out to the
 * Minecraft netty pipeline; anything malformed is dropped silently.
 */
public final class NetworkHandler {

    private static final RateLimiter RATE_LIMITER = new RateLimiter();

    /** Register with Fabric's client networking API. Call once from client init. */
    public static void register() {
        PayloadTypeRegistry.playS2C().register(RawPayload.ID, RawPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(RawPayload.ID, RawPayload.CODEC);

        ClientPlayNetworking.registerGlobalReceiver(RawPayload.ID, (payload, context) -> {
            // Server allowlist is the first gate — if we're not on RooPrisons, do nothing.
            if (!ServerAllowlist.isAllowed()) return;
            // Dispatch on the render thread. Fabric already invokes the handler on
            // the client thread, so we can call straight through.
            onPayload(payload.data());
        });

        AncientsMod.LOGGER.info("AncientsMod receivers registered on channel {}", Protocol.CHANNEL_V1);
    }

    /**
     * Entry point from the Fabric client networking receiver. Bounds-checks,
     * rate-limits, decodes, dispatches. Never throws to the caller.
     */
    public static void onPayload(byte[] raw) {
        try {
            // Snapshot packets can be larger than cosmetic packets, so use the
            // largest known cap (PV bundle) as the outer bound — type-specific
            // decoders enforce their own bounds further in.
            int outerCap = Math.max(Protocol.MAX_SNAPSHOT_PAYLOAD_BYTES, Protocol.MAX_PV_BUNDLE_BYTES);
            if (raw == null || raw.length == 0 || raw.length > outerCap) {
                if (raw != null) AncientsMod.LOGGER.info("onPayload: dropped len={}", raw.length);
                return; // drop oversized or empty
            }
            PacketByteBuf buf = new PacketByteBuf(Unpooled.wrappedBuffer(raw));
            byte typeId = buf.readByte();
            // Trace snapshot only — cosmetic packets are spammy.
            if (typeId == Protocol.PKT_BUFF_SNAPSHOT) {
                AncientsMod.LOGGER.info("onPayload: type=PKT_BUFF_SNAPSHOT raw len={}", raw.length);
            }
            switch (typeId) {
                case Protocol.PKT_POINT_GAIN -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.POINT_GAIN)) return;
                    PointGainPayload p = PointGainPayload.decode(buf);
                    FloatingNumberRenderer.enqueue(p);
                }
                case Protocol.PKT_HUD_UPDATE -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.HUD_UPDATE)) return;
                    HudUpdatePayload p = HudUpdatePayload.decode(buf);
                    RiftHud.update(p);
                }
                case Protocol.PKT_MINE_START, Protocol.PKT_MINE_CANCEL,
                     Protocol.PKT_MINE_SPEEDS, Protocol.PKT_CLICKLOCK_STATE -> {
                    // Retired with low-ping mine prediction (ANCT-489). Servers from
                    // before the removal still send these, up to one per mined block;
                    // drop them without decoding or logging.
                }
                case Protocol.PKT_GANG_PING -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.GANG_PING)) return;
                    GangPingPayload p = GangPingPayload.decode(buf);
                    GangPingManager.onPing(p);
                }
                case Protocol.PKT_METEOR_PING -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.METEOR_PING)) return;
                    // Meteor beams are gone (owner, 2026-11-10). Still decode so the
                    // frame is consumed, then drop it; older plugins keep sending it.
                    MeteorPingPayload.decode(buf);
                }
                case Protocol.PKT_MINING_RUSH_PING -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.MINING_RUSH_PING)) return;
                    MiningRushPingPayload p = MiningRushPingPayload.decode(buf);
                    GangPingManager.onMiningRushPing(p);
                }
                case Protocol.PKT_MINING_RUSH_PING_CLEAR -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.MINING_RUSH_PING_CLEAR)) return;
                    MiningRushPingClearPayload p = MiningRushPingClearPayload.decode(buf);
                    GangPingManager.clearMiningRushPing(p);
                }
                case Protocol.PKT_METEORITE_SHOWER_PING -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.METEORITE_SHOWER_PING)) return;
                    // Shower beams are gone too (owner, 2026-11-10): decode and drop.
                    com.aleks.ancientsmod.net.payload.MeteoriteShowerPingPayload.decode(buf);
                }
                case Protocol.PKT_TEAR_PING -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.TEAR_PING)) return;
                    com.aleks.ancientsmod.net.payload.TearPingPayload p =
                            com.aleks.ancientsmod.net.payload.TearPingPayload.decode(buf);
                    GangPingManager.onTearPing(p);
                }
                case Protocol.PKT_TEAR_PING_CLEAR -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.TEAR_PING_CLEAR)) return;
                    com.aleks.ancientsmod.net.payload.TearPingClearPayload p =
                            com.aleks.ancientsmod.net.payload.TearPingClearPayload.decode(buf);
                    GangPingManager.clearTearPing(p);
                }
                case Protocol.PKT_GANG_ROSTER -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.GANG_ROSTER)) return;
                    GangRosterPayload p = GangRosterPayload.decode(buf);
                    GangRoster.update(p);
                }
                case Protocol.PKT_XP_BAR_STYLE -> {
                    // Not rate-limited: one byte, last write wins, like PKT_JEWEL_SLOTS.
                    if (buf.readableBytes() < 1) return;
                    com.aleks.ancientsmod.client.hud.XpBarStyle.set(buf.readByte() == 1);
                }
                case Protocol.PKT_DUEL_STATE -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.DUEL_STATE)) return;
                    DuelStatePayload p = DuelStatePayload.decode(buf);
                    DuelState.set(p.inDuel());
                }
                case Protocol.PKT_BOOSTER_UPDATE -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.BOOSTER_UPDATE)) return;
                    BoosterUpdatePayload p = BoosterUpdatePayload.decode(buf);
                    BoosterState.update(p);
                }
                case Protocol.PKT_EVENT_TIMERS -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.EVENT_TIMERS)) return;
                    EventTimersPayload p = EventTimersPayload.decode(buf);
                    EventState.update(p);
                }
                case Protocol.PKT_RIFT_BUDGET -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.RIFT_BUDGET)) return;
                    RiftBudgetPayload p = RiftBudgetPayload.decode(buf);
                    RiftBudgetState.update(p);
                }
                case Protocol.PKT_RIFT_PRELOAD -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.RIFT_BUDGET)) return;
                    int requestId = buf.readInt();
                    RiftTexturePackManager.onPreloadRequested(requestId);
                }
                case Protocol.PKT_METEORITE_HUD -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.METEORITE_HUD)) return;
                    MeteoriteHudPayload p = MeteoriteHudPayload.decode(buf);
                    MeteoriteState.update(p);
                }
                case Protocol.PKT_COOLDOWNS -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.COOLDOWNS)) return;
                    CooldownsPayload p = CooldownsPayload.decode(buf);
                    CooldownState.update(p);
                }
                case Protocol.PKT_PVE_STATS -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.PVE_STATS)) return;
                    PveStatsPayload p = PveStatsPayload.decode(buf);
                    PveStatsState.update(p);
                }
                case Protocol.PKT_MINING_STATS -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.MINING_STATS)) return;
                    MiningStatsPayload p = MiningStatsPayload.decode(buf);
                    MiningStatsState.update(p);
                }
                case Protocol.PKT_MINING_BLOCKS -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.MINING_BLOCKS)) return;
                    com.aleks.ancientsmod.net.payload.MiningBlocksPayload p =
                            com.aleks.ancientsmod.net.payload.MiningBlocksPayload.decode(buf);
                    com.aleks.ancientsmod.client.hud.MiningBlocksState.update(p);
                }
                case Protocol.PKT_MININGSIM_SNAPSHOT -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.MININGSIM)) return;
                    com.aleks.ancientsmod.net.payload.MiningSimPayload p =
                            com.aleks.ancientsmod.net.payload.MiningSimPayload.decode(buf);
                    com.aleks.ancientsmod.client.hud.MiningSimState.update(p);
                    // The final snapshot IS the session summary on a modded client — the
                    // server suppressed the chat wall for us, so surface the screen. Only
                    // when nothing else is open; stealing focus mid-inventory would be worse
                    // than making the player type /simstats.
                    if (p.isFinal()) {
                        net.minecraft.client.MinecraftClient mc =
                                net.minecraft.client.MinecraftClient.getInstance();
                        if (mc != null && mc.currentScreen == null) {
                            com.aleks.ancientsmod.client.screen.MiningSimScreen.openNow(null);
                        }
                    }
                }
                case Protocol.PKT_MININGSIM_SHARED -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.MININGSIM)) return;
                    com.aleks.ancientsmod.net.payload.MiningSimSharedPayload p =
                            com.aleks.ancientsmod.net.payload.MiningSimSharedPayload.decode(buf);
                    com.aleks.ancientsmod.client.hud.MiningSimState.setShared(p);
                    // The player clicked a chat link to get here, so opening over whatever
                    // is up is what they asked for — same reasoning as PKT_MININGSIM_OPEN.
                    com.aleks.ancientsmod.client.screen.MiningSimScreen.openShared();
                }
                case Protocol.PKT_MININGSIM_SHARE_ACK -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.MININGSIM)) return;
                    byte status = buf.readByte();
                    // The [sim:<id>] link for the run just uploaded. An older server sends
                    // no token; the empty string makes the screen type a bare [sim], which
                    // resolves to the same run there.
                    String token = buf.readableBytes() > 0
                            ? buf.readString(Protocol.MAX_MININGSIM_SHARE_NAME_CHARS) : "";
                    com.aleks.ancientsmod.client.screen.MiningSimScreen.onShareAck(status, token);
                }
                case Protocol.PKT_MININGSIM_OPEN -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.MININGSIM)) return;
                    // The player asked for this by running /miningsim, so open even if
                    // another screen is up — unlike the auto-open on session end.
                    com.aleks.ancientsmod.client.screen.MiningSimScreen.openNow(null);
                }
                case Protocol.PKT_MINING_SESSION -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.MINING_SESSION)) return;
                    com.aleks.ancientsmod.net.payload.MiningSessionPayload p =
                            com.aleks.ancientsmod.net.payload.MiningSessionPayload.decode(buf);
                    com.aleks.ancientsmod.client.hud.MiningSessionState.update(p);
                }
                case Protocol.PKT_BUFF_SNAPSHOT -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.BUFF_SNAPSHOT)) {
                        AncientsMod.LOGGER.info("BUFF_SNAPSHOT rate-limited");
                        return;
                    }
                    com.aleks.ancientsmod.net.payload.BuffSnapshotPayload p =
                            com.aleks.ancientsmod.net.payload.BuffSnapshotPayload.decode(buf);
                    AncientsMod.LOGGER.info("BUFF_SNAPSHOT received: {} channels", p.channels.size());
                    com.aleks.ancientsmod.client.buffs.BuffSnapshotState.update(p);
                    // If the screen isn't open yet, open it; if it is, refresh it.
                    com.aleks.ancientsmod.client.screen.BuffBreakdownScreen.openNow(null);
                }
                case Protocol.PKT_BUGREPORT_OPEN -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.BUGREPORT)) return;
                    BugReportOpenPayload p = BugReportOpenPayload.decode(buf);
                    BugReportClient.onOpen(p);
                }
                case Protocol.PKT_BUGREPORT_AI_REPLY -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.BUGREPORT)) return;
                    BugReportAiReplyPayload p = BugReportAiReplyPayload.decode(buf);
                    BugReportClient.onAiReply(p);
                }
                case Protocol.PKT_BUGREPORT_FILED -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.BUGREPORT)) return;
                    BugReportFiledPayload p = BugReportFiledPayload.decode(buf);
                    BugReportClient.onFiled(p);
                }
                case Protocol.PKT_BUGREPORT_ERROR -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.BUGREPORT)) return;
                    BugReportErrorPayload p = BugReportErrorPayload.decode(buf);
                    BugReportClient.onError(p);
                }
                case Protocol.PKT_SUGGEST_OPEN -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.SUGGEST)) return;
                    SuggestOpenPayload p = SuggestOpenPayload.decode(buf);
                    SuggestClient.onOpen(p);
                }
                case Protocol.PKT_SUGGEST_FILED -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.SUGGEST)) return;
                    SuggestFiledPayload p = SuggestFiledPayload.decode(buf);
                    SuggestClient.onFiled(p);
                }
                case Protocol.PKT_SUGGEST_ERROR -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.SUGGEST)) return;
                    SuggestErrorPayload p = SuggestErrorPayload.decode(buf);
                    SuggestClient.onError(p);
                }
                case Protocol.PKT_NAMETAG_OPEN -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.NAMETAG)) return;
                    NametagOpenPayload p = NametagOpenPayload.decode(buf);
                    NametagClient.onOpen(p);
                }
                case Protocol.PKT_NAMETAG_APPLIED -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.NAMETAG)) return;
                    NametagAppliedPayload p = NametagAppliedPayload.decode(buf);
                    NametagClient.onApplied(p);
                }
                case Protocol.PKT_NAMETAG_ERROR -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.NAMETAG)) return;
                    NametagErrorPayload p = NametagErrorPayload.decode(buf);
                    NametagClient.onError(p);
                }
                case Protocol.PKT_PV_BUNDLE -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.PV_BUNDLE)) return;
                    PvBundlePayload p = PvBundlePayload.decode(buf);
                    PvClient.onBundle(p);
                }
                case Protocol.PKT_PV_BUNDLE_CHUNK -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.PV_CHUNK)) return;
                    int version = buf.readInt();
                    int chunkIndex = buf.readVarInt();
                    int chunkCount = buf.readVarInt();
                    int len = buf.readVarInt();
                    if (chunkCount < 1 || chunkCount > Protocol.PV_BUNDLE_MAX_CHUNKS) return;
                    if (chunkIndex < 0 || chunkIndex >= chunkCount) return;
                    if (len < 0 || len > Protocol.MAX_PV_BUNDLE_CHUNK_BYTES) return;
                    if (buf.readableBytes() < len) return;
                    byte[] chunk = new byte[len];
                    buf.readBytes(chunk);
                    PvClient.onBundleChunk(version, chunkIndex, chunkCount, chunk);
                }
                case Protocol.PKT_PV_OPEN_TERMINAL -> {
                    // Server-initiated (admin /pvsee). Not client-spammable, so
                    // no rate-limit gate — the target bundle follows immediately.
                    String tName = buf.readString(Protocol.PV_OPEN_TERMINAL_MAX_NAME_CHARS);
                    boolean editable = buf.readByte() != 0;
                    PvClient.onOpenTerminal(tName, editable);
                }
                case Protocol.PKT_CELLTERM_OPEN -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.CELLTERM_OPEN)) return;
                    String cellLabel = buf.readString(Protocol.CELLTERM_MAX_CELL_LABEL_CHARS);
                    byte flags = buf.readByte();
                    CellTermClient.onOpen(cellLabel, (flags & 0x01) != 0);
                }
                case Protocol.PKT_CELLTERM_BUNDLE -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.CELLTERM_BUNDLE)) return;
                    CellTermBundlePayload p = CellTermBundlePayload.decode(buf);
                    CellTermClient.onBundle(p);
                }
                case Protocol.PKT_CELLTERM_BUNDLE_CHUNK -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.CELLTERM_CHUNK)) return;
                    int version = buf.readInt();
                    int chunkIndex = buf.readVarInt();
                    int chunkCount = buf.readVarInt();
                    int len = buf.readVarInt();
                    if (chunkCount < 1 || chunkCount > Protocol.PV_BUNDLE_MAX_CHUNKS) return;
                    if (chunkIndex < 0 || chunkIndex >= chunkCount) return;
                    if (len < 0 || len > Protocol.MAX_PV_BUNDLE_CHUNK_BYTES) return;
                    if (buf.readableBytes() < len) return;
                    byte[] chunk = new byte[len];
                    buf.readBytes(chunk);
                    CellTermClient.onBundleChunk(version, chunkIndex, chunkCount, chunk);
                }
                case Protocol.PKT_CELLTERM_CLOSE -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.CELLTERM_OPEN)) return;
                    String reason = buf.readString(Protocol.CELLTERM_MAX_CLOSE_REASON_CHARS);
                    CellTermClient.onForceClose(reason);
                }
                case Protocol.PKT_MINING_COMP -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.MINING_COMP)) return;
                    com.aleks.ancientsmod.client.hud.MiningCompState.update(
                            com.aleks.ancientsmod.net.payload.MiningCompPayload.decode(buf));
                }
                case Protocol.PKT_EXPEDITION_MAP_CHUNK -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.EXPEDITION_MAP_CHUNK)) return;
                    int version = buf.readInt();
                    int chunkIndex = buf.readVarInt();
                    int chunkCount = buf.readVarInt();
                    int len = buf.readVarInt();
                    if (chunkCount < 1 || chunkCount > Protocol.EXPEDITION_MAP_MAX_CHUNKS) return;
                    if (chunkIndex < 0 || chunkIndex >= chunkCount) return;
                    if (len < 0 || len > Protocol.MAX_EXPEDITION_MAP_CHUNK_BYTES) return;
                    if (buf.readableBytes() < len) return;
                    byte[] chunk = new byte[len];
                    buf.readBytes(chunk);
                    com.aleks.ancientsmod.client.hud.ExpeditionMapState.onChunk(version, chunkIndex, chunkCount, chunk);
                }
                case Protocol.PKT_WORLDMAP_MANIFEST -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.WORLDMAP_MANIFEST)) return;
                    String world = buf.readString(64);
                    int minY = buf.readShort();
                    int flags = buf.readUnsignedByte();
                    int n = buf.readVarInt();
                    if (n < 0 || n > Protocol.MAX_WORLDMAP_REGIONS) return;
                    java.util.List<com.aleks.ancientsmod.client.map.WorldMapStore.RegionInfo> regions = new java.util.ArrayList<>(n);
                    for (int i = 0; i < n; i++) {
                        int rx = buf.readInt(), rz = buf.readInt();
                        long hash = buf.readLong();
                        int size = buf.readVarInt();
                        if (size < 0 || size > Protocol.MAX_WORLDMAP_REGION_BYTES) return;
                        regions.add(new com.aleks.ancientsmod.client.map.WorldMapStore.RegionInfo(rx, rz, hash, size));
                    }
                    int pc = buf.readVarInt();
                    if (pc < 0 || pc > Protocol.MAX_WORLDMAP_POIS) return;
                    java.util.List<com.aleks.ancientsmod.client.map.WorldMapStore.Poi> pois = new java.util.ArrayList<>(pc);
                    for (int i = 0; i < pc; i++) {
                        int kind = buf.readUnsignedByte();
                        int x = buf.readInt();
                        int y = buf.readShort();
                        int z = buf.readInt();
                        String label = buf.readString(Protocol.WORLDMAP_MAX_LABEL * 4);
                        String icon = buf.readString(256);
                        pois.add(new com.aleks.ancientsmod.client.map.WorldMapStore.Poi(kind, x, y, z, label, icon));
                    }
                    com.aleks.ancientsmod.client.map.WorldMapStore.onManifest(world, minY, flags, regions, pois);
                }
                case Protocol.PKT_WORLDMAP_REGION_CHUNK -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.WORLDMAP_CHUNK)) return;
                    String world = buf.readString(64);
                    int rx = buf.readInt(), rz = buf.readInt();
                    long hash = buf.readLong();
                    int index = buf.readVarInt(), count = buf.readVarInt(), len = buf.readVarInt();
                    if (len < 0 || len > Protocol.MAX_WORLDMAP_CHUNK_BYTES || buf.readableBytes() < len) return;
                    byte[] data = new byte[len];
                    buf.readBytes(data);
                    com.aleks.ancientsmod.client.map.WorldMapStore.onRegionChunk(world, rx, rz, hash, index, count, data);
                }
                case Protocol.PKT_WORLDMAP_MARKERS -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.WORLDMAP_MARKERS)) return;
                    String world = buf.readString(64);
                    int n = buf.readVarInt();
                    if (n < 0 || n > Protocol.MAX_WORLDMAP_MARKERS) return;
                    java.util.List<com.aleks.ancientsmod.client.map.WorldMapStore.Marker> list = new java.util.ArrayList<>(n);
                    for (int i = 0; i < n; i++) {
                        int kind = buf.readUnsignedByte();
                        int x = buf.readInt(), z = buf.readInt(), rgb = buf.readInt();
                        String label = buf.readString(Protocol.WORLDMAP_MAX_LABEL * 4);
                        String icon = buf.readString(256);
                        list.add(new com.aleks.ancientsmod.client.map.WorldMapStore.Marker(kind, x, z, rgb, label, icon));
                    }
                    com.aleks.ancientsmod.client.map.WorldMapStore.onMarkers(world, list);
                }
                case Protocol.PKT_EXPEDITION_MARKERS -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.EXPEDITION_MARKERS)) return;
                    com.aleks.ancientsmod.client.hud.ExpeditionMapState.onMarkers(
                            com.aleks.ancientsmod.net.payload.ExpeditionMarkersPayload.decode(buf));
                }
                case Protocol.PKT_MINING_TREE_LAYOUT_CHUNK -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.HUNTER_TREE_CHUNK)) return;
                    int version = buf.readInt();
                    int chunkIndex = buf.readVarInt();
                    int chunkCount = buf.readVarInt();
                    int len = buf.readVarInt();
                    if (chunkCount < 1 || chunkCount > Protocol.HUNTER_TREE_MAX_CHUNKS) return;
                    if (chunkIndex < 0 || chunkIndex >= chunkCount) return;
                    if (len < 0 || len > Protocol.MAX_HUNTER_TREE_CHUNK_BYTES) return;
                    if (buf.readableBytes() < len) return;
                    byte[] chunk = new byte[len];
                    buf.readBytes(chunk);
                    com.aleks.ancientsmod.client.mining.MiningTreeClient.onChunk(version, chunkIndex, chunkCount, chunk);
                }
                case Protocol.PKT_MINING_TREE_STATE -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.HUNTER_TREE_STATE)) return;
                    var miningState = com.aleks.ancientsmod.net.payload.HunterTreeStatePayload.decode(buf);
                    // Servers from 2026-11-04 add the auto-spend preset (-1 off, 0..3) after the shared
                    // Hunter body; older servers send nothing more, and older mods ignore the byte.
                    int auto = buf.readableBytes() > 0 ? buf.readByte() : com.aleks.ancientsmod.client.mining.MiningTreeClient.AUTO_UNKNOWN;
                    // Servers from 2026-11-09 then send the saved builds (ANCT-927); older ones stop here.
                    com.aleks.ancientsmod.client.mining.MiningTreeClient.Builds builds = null;
                    if (buf.readableBytes() >= 3) {
                        try {
                            int active = buf.readByte(), unlocked = buf.readByte();
                            int count = Math.max(0, Math.min(8, buf.readByte()));
                            int[] spent = new int[count], autos = new int[count];
                            for (int b = 0; b < count; b++) { spent[b] = buf.readVarInt(); autos[b] = buf.readByte(); }
                            String hint = buf.readString(256);
                            // Servers from 2026-11-20 then send each build's name ("" = default).
                            String[] names = new String[count];
                            for (int b = 0; b < count; b++) names[b] = buf.readableBytes() > 0 ? buf.readString(64) : "";
                            builds = new com.aleks.ancientsmod.client.mining.MiningTreeClient.Builds(active, unlocked, spent, autos, hint, names);
                        } catch (Throwable t) {
                            builds = null;
                        }
                    }
                    // Servers from 2026-11-29 then send both point pools and the class, on every view.
                    com.aleks.ancientsmod.client.mining.MiningTreeClient.Pools pools = null;
                    if (builds != null && buf.readableBytes() > 0) {
                        try {
                            int mf = buf.readVarInt(), me = buf.readVarInt(), mc = buf.readVarInt();
                            int af = buf.readVarInt(), ae = buf.readVarInt(), as = buf.readVarInt();
                            int ch = buf.readByte();
                            pools = new com.aleks.ancientsmod.client.mining.MiningTreeClient.Pools(mf, me, mc, af, ae, as, ch < 0 || ch > 5 ? -1 : ch);
                        } catch (Throwable t) {
                            pools = null;
                        }
                    }
                    com.aleks.ancientsmod.client.mining.MiningTreeClient.onState(miningState, auto, builds, pools);
                }                case Protocol.PKT_HUNTER_TREE_LAYOUT_CHUNK -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.HUNTER_TREE_CHUNK)) return;
                    int version = buf.readInt();
                    int chunkIndex = buf.readVarInt();
                    int chunkCount = buf.readVarInt();
                    int len = buf.readVarInt();
                    if (chunkCount < 1 || chunkCount > Protocol.HUNTER_TREE_MAX_CHUNKS) return;
                    if (chunkIndex < 0 || chunkIndex >= chunkCount) return;
                    if (len < 0 || len > Protocol.MAX_HUNTER_TREE_CHUNK_BYTES) return;
                    if (buf.readableBytes() < len) return;
                    byte[] chunk = new byte[len];
                    buf.readBytes(chunk);
                    com.aleks.ancientsmod.client.hunter.HunterTreeClient.onChunk(version, chunkIndex, chunkCount, chunk);
                }
                case Protocol.PKT_HUNTER_TREE_STATE -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.HUNTER_TREE_STATE)) return;
                    var hunterState = com.aleks.ancientsmod.net.payload.HunterTreeStatePayload.decode(buf);
                    // Servers from 2026-11-15 add the auto-spend plan (-1 off, 0..3) and each preset's
                    // plan after the body; older servers send nothing more, and older mods ignore it.
                    int hunterAuto = com.aleks.ancientsmod.client.hunter.HunterTreeClient.AUTO_UNKNOWN;
                    int[] hunterAutos = new int[0];
                    if (buf.readableBytes() > 0) {
                        hunterAuto = buf.readByte();
                        if (buf.readableBytes() > 0) {
                            int count = Math.max(0, Math.min(8, buf.readByte()));
                            if (buf.readableBytes() >= count) {
                                hunterAutos = new int[count];
                                for (int b = 0; b < count; b++) hunterAutos[b] = buf.readByte();
                            }
                        }
                    }
                    // Servers from 2026-11-20 then send each preset's name ("" = default).
                    String[] hunterNames = new String[hunterState.presetSpent().length];
                    try {
                        for (int b = 0; b < hunterNames.length; b++) hunterNames[b] = buf.readableBytes() > 0 ? buf.readString(64) : "";
                    } catch (Throwable t) {
                        java.util.Arrays.fill(hunterNames, "");
                    }
                    com.aleks.ancientsmod.client.hunter.HunterTreeClient.onState(hunterState, hunterAuto, hunterAutos, hunterNames);
                }
                case Protocol.PKT_EXPEDITION_MAP_CLEAR -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.EXPEDITION_MARKERS)) return;
                    com.aleks.ancientsmod.client.hud.ExpeditionMapState.clear();
                }
                case Protocol.PKT_OUTPOST_STATE -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.OUTPOST_STATE)) return;
                    OutpostStatePayload p = OutpostStatePayload.decode(buf);
                    OutpostState.update(p);
                }
                case Protocol.PKT_JEWEL_SLOTS -> {
                    // Deliberately NOT rate-limited. This is a last-write-wins
                    // snapshot of every socket, so dropping one doesn't
                    // shed load in any useful way — it freezes the display on
                    // stale data until some later push happens through, which
                    // showed up as a jewel still drawn in a socket the server
                    // had already emptied. Shift-clicking in and out beats
                    // 5/sec easily. The payload is tiny and its reads are
                    // bounded, so decoding every one is the cheap option.
                    com.aleks.ancientsmod.net.payload.JewelSlotsPayload p =
                            com.aleks.ancientsmod.net.payload.JewelSlotsPayload.decode(buf);
                    com.aleks.ancientsmod.client.hud.JewelState.update(p);
                }
                case Protocol.PKT_JEWEL_LOADOUTS -> {
                    // Not rate-limited, same reasoning as PKT_JEWEL_SLOTS: a
                    // last-write-wins snapshot, so a dropped push only leaves
                    // the tabs showing a loadout that is no longer equipped.
                    com.aleks.ancientsmod.net.payload.JewelLoadoutsPayload p =
                            com.aleks.ancientsmod.net.payload.JewelLoadoutsPayload.decode(buf);
                    com.aleks.ancientsmod.client.hud.JewelLoadoutState.update(p);
                }
                case Protocol.PKT_ENERGY_REFERENCE -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.ENERGY_REFERENCE)) return;
                    com.aleks.ancientsmod.net.payload.EnergyReferencePayload p =
                            com.aleks.ancientsmod.net.payload.EnergyReferencePayload.decode(buf);
                    com.aleks.ancientsmod.client.energycalc.EnergyReferenceState.update(p);
                }
                case Protocol.PKT_POWERBALL -> {
                    if (!RATE_LIMITER.tryAcquire(RateLimiter.Kind.POWERBALL)) return;
                    byte op = buf.readByte();
                    long now = System.currentTimeMillis();
                    switch (op) {
                        case Protocol.POWERBALL_OP_SPAWN -> {
                            int id = buf.readVarInt();
                            double x = buf.readDouble(), y = buf.readDouble(), z = buf.readDouble();
                            float vx = buf.readFloat(), vy = buf.readFloat(), vz = buf.readFloat();
                            int life = buf.readVarInt();
                            PowerballRenderer.onSpawn(id, x, y, z, vx, vy, vz, life, now);
                        }
                        case Protocol.POWERBALL_OP_BOUNCE -> {
                            int id = buf.readVarInt();
                            double x = buf.readDouble(), y = buf.readDouble(), z = buf.readDouble();
                            float vx = buf.readFloat(), vy = buf.readFloat(), vz = buf.readFloat();
                            PowerballRenderer.onBounce(id, x, y, z, vx, vy, vz);
                        }
                        case Protocol.POWERBALL_OP_DESPAWN -> {
                            int id = buf.readVarInt();
                            boolean fizzle = buf.readByte() != 0;
                            PowerballRenderer.onDespawn(id, fizzle);
                        }
                        default -> { /* unknown sub-op — ignore */ }
                    }
                }
                case Protocol.PKT_DISABLED_TEXTURES -> {
                    com.aleks.ancientsmod.net.payload.DisabledTexturesPayload p =
                            com.aleks.ancientsmod.net.payload.DisabledTexturesPayload.decode(buf);
                    com.aleks.ancientsmod.client.DisabledTextures.update(p.keys());
                }
                default -> {
                    // Unknown type — silently ignore. A future server may emit
                    // newer packet types that older clients don't recognize; we
                    // never want that to be fatal.
                }
            }
            // Any bytes we didn't consume are discarded; we don't care if the
            // server appended fields we don't know about yet.
        } catch (IllegalArgumentException bounds) {
            // Validation failure — drop the packet. In debug builds we could log.
        } catch (Throwable unexpected) {
            // Catch-all: we never want a malformed packet to crash the client.
            AncientsMod.LOGGER.debug("dropped malformed packet", unexpected);
        }
    }

    /**
     * Send the one-shot mod-presence handshake. Called on
     * {@code ClientPlayConnectionEvents.JOIN} once the server is allowlisted,
     * so the server can flag this player as modded and route
     * {@code /pickbuffs} to the rich snapshot path.
     */
    public static void sendHandshake() {
        if (!ServerAllowlist.isAllowed()) {
            AncientsMod.LOGGER.info("sendHandshake: server not allowlisted, skipping");
            return;
        }
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) {
            AncientsMod.LOGGER.info("sendHandshake: channel not registered server-side, skipping");
            return;
        }
        try {
            // Trailing minor-version byte lets the server gate same-major feature additions
            // (e.g. chunked PV bundles). Older servers stop at the type byte and ignore it.
            ClientPlayNetworking.send(new RawPayload(new byte[] { Protocol.PKT_HANDSHAKE, (byte) Protocol.PROTOCOL_MINOR }));
            AncientsMod.LOGGER.info("sendHandshake: sent");
        } catch (Throwable t) {
            AncientsMod.LOGGER.warn("send handshake failed", t);
        }
    }

    /**
     * Report whether the client-side booster HUD is enabled. Server uses this
     * to default the action-bar booster line off while the widget is rendering
     * the same info; players can still flip it back on via {@code /toggles}.
     * Sent right after the handshake on join and on every toggle change.
     */
    public static void sendBoosterHudState(boolean on) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] {
                    Protocol.PKT_BOOSTER_HUD_STATE, (byte) (on ? 1 : 0)
            }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send booster hud state failed", t);
        }
    }

    /**
     * Report whether the Stats HUD mining section is enabled. Server uses this
     * to default the action-bar XP/h / Energy/h / $/h rates off while the
     * widget is rendering the same info; players can still flip them back on
     * via {@code /toggles} → Action Bar → Show Rates.
     * Sent right after the handshake on join and on every toggle change.
     */
    public static void sendMiningHudState(boolean on) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] {
                    Protocol.PKT_MINING_HUD_STATE, (byte) (on ? 1 : 0)
            }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send mining hud state failed", t);
        }
    }

    /**
     * Report whether the mod renders Powerball client-side. When on, the server
     * stops spawning the server-side ItemDisplay + trail for this player's balls
     * and sends {@link Protocol#PKT_POWERBALL} hints instead — eliminating the
     * per-tick entity-move packet flood. Sent after the handshake on join and on
     * every toggle change.
     */
    public static void sendPowerballState(boolean on) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] {
                    Protocol.PKT_POWERBALL_STATE, (byte) (on ? 1 : 0)
            }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send powerball state failed", t);
        }
    }

    /**
     * Ask the server to socket the cursor stack into a jewel slot, or to take
     * the jewel in one back out. Fired by the inventory-screen sockets; the
     * server re-validates everything and answers with a fresh
     * {@link Protocol#PKT_JEWEL_SLOTS} either way, so a refused click resyncs.
     */
    public static void sendJewelSocketRequest(byte op, int slot) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] {
                    Protocol.PKT_JEWEL_SOCKET_REQ, op, (byte) (slot & 0xFF)
            }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send jewel socket request failed", t);
        }
    }

    /**
     * Ask the server to make a loadout page active, swapping every socket at
     * once. Fired by the loadout tabs; the server re-runs every gate (combat
     * tag, safe zone, page unlocked) and answers with fresh socket and loadout
     * pushes either way, so a refused tab click resyncs.
     */
    /** A Hunter tree screen click (see {@link Protocol#PKT_HUNTER_TREE_ACTION}). */
    public static void sendHunterTreeAction(int action, int arg) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(8));
            buf.writeByte(Protocol.PKT_HUNTER_TREE_ACTION);
            buf.writeByte(action & 0xFF);
            buf.writeVarInt(Math.max(0, arg));
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send hunter tree action failed", t);
        }
    }

    /** Attack key held or let go with a sword or axe out (see {@link Protocol#PKT_MELEE_HOLD}). */
    /** Asks for world map regions we have no copy of (see {@link Protocol#PKT_WORLDMAP_REQ}). */
    public static void sendWorldMapRequest(String world, java.util.List<com.aleks.ancientsmod.client.map.WorldMapStore.RegionInfo> regions) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        if (world == null || regions.isEmpty()) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(16 + regions.size() * 8));
            buf.writeByte(Protocol.PKT_WORLDMAP_REQ);
            buf.writeString(clamp(world, 64));
            int n = Math.min(256, regions.size());
            buf.writeVarInt(n);
            for (int i = 0; i < n; i++) {
                buf.writeInt(regions.get(i).rx());
                buf.writeInt(regions.get(i).rz());
            }
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send world map request failed", t);
        }
    }

    public static void sendMeleeHold(boolean held) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] {
                    Protocol.PKT_MELEE_HOLD, (byte) (held ? 1 : 0)
            }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send melee hold failed", t);
        }
    }

    public static void sendMiningTreeAction(int action, int arg) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        var state = com.aleks.ancientsmod.client.mining.MiningTreeClient.state();
        if (state == null) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(8));
            buf.writeByte(Protocol.PKT_MINING_TREE_ACTION);
            buf.writeByte(action & 0xFF);
            buf.writeVarInt(state.activePreset());
            buf.writeVarInt(Math.max(0, arg));
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send mining tree action failed", t);
        }
    }

    public static void sendJewelLoadoutSwitch(int page) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] {
                    Protocol.PKT_JEWEL_LOADOUT_REQ, (byte) (page & 0xFF)
            }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send jewel loadout switch failed", t);
        }
    }

    /**
     * Ask the server to pause, resume, stop or resend the {@code /miningsim} session.
     * Fired by the mining-sim screen's buttons. The server re-checks that a session
     * exists and answers with a fresh snapshot, so a refused click just resyncs.
     */
    public static void sendMiningSimCommand(byte action) {
        sendMiningSimCommand(action, 0);
    }

    /** {@code autoStopMinutes} is read by the server only for the START action. */
    public static void sendMiningSimCommand(byte action, int autoStopMinutes) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] {
                    Protocol.PKT_MININGSIM_CMD, action,
                    (byte) Math.max(0, Math.min(255, autoStopMinutes))
            }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send miningsim command failed", t);
        }
    }

    /**
     * Upload one archived mining-sim session so it can be shared with {@code [sim]} in
     * chat. See {@link Protocol#PKT_MININGSIM_SHARE_REQ}.
     *
     * <p>Rows and graph points are capped here as well as server-side: the packet has to
     * fit the server's share ceiling, and a session with dozens of proc chains plus a long
     * curve would otherwise be dropped whole rather than trimmed.
     */
    public static void sendMiningSimShare(com.aleks.ancientsmod.client.hud.MiningSimState.ArchivedSession session) {
        if (session == null) return;
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            com.aleks.ancientsmod.net.payload.MiningSimPayload s = session.finalSnapshot();

            // Charge rows against a byte budget, sources first: the server drops an
            // over-size upload whole, and losing the tail of a proc table beats losing
            // the session. Rows are already stored in value order.
            int budget = Protocol.MAX_MININGSIM_SHARE_ROW_BYTES;
            java.util.List<com.aleks.ancientsmod.net.payload.MiningSimPayload.Row> sources = new java.util.ArrayList<>();
            for (var r : s.sources()) {
                if (sources.size() >= Protocol.MAX_MININGSIM_ROWS) break;
                int cost = Protocol.miningSimRowCost(r.source());
                if (cost > budget) break;
                budget -= cost;
                sources.add(r);
            }
            java.util.List<com.aleks.ancientsmod.net.payload.MiningSimPayload.ProcRow> procs = new java.util.ArrayList<>();
            for (var r : s.procs()) {
                if (procs.size() >= Protocol.MAX_MININGSIM_ROWS) break;
                int cost = Protocol.miningSimRowCost(r.name());
                if (cost > budget) break;
                budget -= cost;
                procs.add(r);
            }
            java.util.List<com.aleks.ancientsmod.client.hud.MiningSimState.RatePoint> points =
                    thinTo(session.history(), Protocol.MAX_MININGSIM_SHARE_POINTS);

            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(2048));
            buf.writeByte(Protocol.PKT_MININGSIM_SHARE_REQ);
            buf.writeString(clamp(session.label(), Protocol.MAX_MININGSIM_SHARE_NAME_CHARS));
            buf.writeVarLong(Math.max(0L, s.elapsedMs()));
            buf.writeVarLong(Math.max(1L, s.miningElapsedMs()));
            buf.writeVarLong(Math.max(0L, s.totalXp()));
            buf.writeVarLong(Math.max(0L, s.totalEnergy()));
            buf.writeVarLong(millis(s.totalMoney()));
            buf.writeVarInt(sources.size());
            for (var r : sources) {
                buf.writeString(clamp(r.source(), Protocol.MAX_MININGSIM_LABEL_CHARS));
                buf.writeVarLong(Math.max(0L, r.xp()));
                buf.writeVarLong(Math.max(0L, r.energy()));
                buf.writeVarLong(millis(r.money()));
            }
            buf.writeVarInt(procs.size());
            for (var r : procs) {
                buf.writeString(clamp(r.name(), Protocol.MAX_MININGSIM_LABEL_CHARS));
                buf.writeVarInt(Math.max(0, r.count()));
            }
            buf.writeVarInt(points.size());
            long prev = 0L;
            for (var p : points) {
                // Deltas, so a 200-point curve stays one byte per timestamp.
                long at = Math.max(prev, p.atMs());
                buf.writeVarLong(at - prev);
                prev = at;
                buf.writeVarLong(Math.max(0L, p.xpPerHour()));
                buf.writeVarLong(Math.max(0L, p.energyPerHour()));
                buf.writeVarLong(millis(p.moneyPerHour()));
            }
            // Blocks tail, positional against the source table. A session archived before
            // block tracking existed uploads zeroes, which is what it actually knows.
            buf.writeVarLong(millis(s.totalBlocks()));
            buf.writeVarInt(sources.size());
            for (var r : sources) {
                buf.writeVarLong(millis(r.blocks()));
            }
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send miningsim share failed", t);
        }
    }

    /** Money travels as thousandths so a small $/hr doesn't round to zero on the wire. */
    private static long millis(double v) {
        if (v <= 0 || Double.isNaN(v) || Double.isInfinite(v)) return 0L;
        double scaled = v * 1000.0;
        return scaled >= Long.MAX_VALUE ? Long.MAX_VALUE : Math.round(scaled);
    }

    /** Evenly thin a point list to at most {@code max}, keeping the first and last. */
    private static java.util.List<com.aleks.ancientsmod.client.hud.MiningSimState.RatePoint> thinTo(
            java.util.List<com.aleks.ancientsmod.client.hud.MiningSimState.RatePoint> src, int max) {
        int n = src.size();
        if (n <= max) return src;
        java.util.List<com.aleks.ancientsmod.client.hud.MiningSimState.RatePoint> out = new java.util.ArrayList<>(max);
        for (int i = 0; i < max; i++) {
            out.add(src.get((int) ((long) i * (n - 1) / (max - 1))));
        }
        return out;
    }

    /**
     * Reply to {@link Protocol#PKT_RIFT_PRELOAD}: the rift texture pack is loaded
     * (or wasn't needed), so the server can drop us into the rift now. Echoes the
     * request id so a stale reply from a superseded request is ignored server-side.
     */
    public static void sendRiftReady(int requestId) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(8));
            buf.writeByte(Protocol.PKT_RIFT_READY);
            buf.writeInt(requestId);
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send rift ready failed", t);
        }
    }

    /**
     * Buff-screen refresh request. Single-byte payload — server identifies the
     * sender from the channel connection. Server enforces a 1Hz rate limit.
     */
    public static void sendBuffRefreshRequest() {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] { Protocol.PKT_BUFF_REFRESH_REQ }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send buff refresh failed", t);
        }
    }

    /**
     * Ask for the gear/pickaxe energy reference table. Intent only — the server prices the
     * table itself and rate-limits the request to 1Hz. Sent when the energy calculator
     * screen opens.
     */
    public static void sendEnergyReferenceRequest() {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] { Protocol.PKT_ENERGY_REFERENCE_REQ }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send energy reference request failed", t);
        }
    }

    /**
     * Send a gang-ping request to the server. Payload contains only target
     * coordinates + hold-flag — the server authenticates the sender from the
     * connection itself and ignores any identity fields a malicious client
     * could try to forge.
     */
    public static void sendGangPingRequest(double x, double y, double z, boolean isHeld) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            io.netty.buffer.ByteBuf buf = Unpooled.buffer(26);
            buf.writeByte(Protocol.PKT_GANG_PING_REQ);
            buf.writeDouble(x);
            buf.writeDouble(y);
            buf.writeDouble(z);
            buf.writeByte(isHeld ? 1 : 0);
            byte[] data = new byte[buf.readableBytes()];
            buf.readBytes(data);
            ClientPlayNetworking.send(new RawPayload(data));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send gang ping failed", t);
        }
    }

    // ── Bug-report sends ─────────────────────────────────────────────────────

    /**
     * "Player ran /bugreport — open the UI." Server replies with
     * {@link Protocol#PKT_BUGREPORT_OPEN} (token + sanitized snapshot) on
     * success, or with {@link Protocol#PKT_BUGREPORT_ERROR} if rate-limited.
     */
    public static void sendBugReportIntent(String prefillDescription) {
        sendString(Protocol.PKT_BUGREPORT_INTENT,
                clamp(prefillDescription, Protocol.BUGREPORT_MAX_PREFILL_CHARS));
    }

    /**
     * "Submit the report." Server validates token + persists the report +
     * fires AI investigation. Categories is the OR'd BR_CAT_* bitmask.
     */
    public static void sendBugReportSubmit(String token, int categoryMask, String description) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(32));
            buf.writeByte(Protocol.PKT_BUGREPORT_SUBMIT);
            buf.writeString(clamp(token, Protocol.BUGREPORT_MAX_TOKEN_CHARS));
            buf.writeVarInt(categoryMask & 0x1FF);
            buf.writeString(clamp(description, Protocol.BUGREPORT_MAX_DESCRIPTION_CHARS));
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send bugreport submit failed", t);
        }
    }

    /** Send a player follow-up in the AI chat thread. */
    public static void sendBugReportFollowup(String token, String message) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(32));
            buf.writeByte(Protocol.PKT_BUGREPORT_FOLLOWUP);
            buf.writeString(clamp(token, Protocol.BUGREPORT_MAX_TOKEN_CHARS));
            buf.writeString(clamp(message, Protocol.BUGREPORT_MAX_FOLLOWUP_CHARS));
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send bugreport followup failed", t);
        }
    }

    /** Player clicked "Talk to staff": ask server to open a Discord ticket. */
    public static void sendBugReportEscalate(String token) {
        sendString(Protocol.PKT_BUGREPORT_ESCALATE, clamp(token, Protocol.BUGREPORT_MAX_TOKEN_CHARS));
    }

    /** Player closed the UI; tell server to free the preview / mark resolved. */
    public static void sendBugReportClose(String token, boolean resolved) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(32));
            buf.writeByte(Protocol.PKT_BUGREPORT_CLOSE);
            buf.writeString(clamp(token, Protocol.BUGREPORT_MAX_TOKEN_CHARS));
            buf.writeByte(resolved ? 1 : 0);
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send bugreport close failed", t);
        }
    }

    // ── Suggest sends ────────────────────────────────────────────────────────

    /** "Player ran /suggest — open the GUI." Server replies with PKT_SUGGEST_OPEN. */
    public static void sendSuggestIntent() {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] { Protocol.PKT_SUGGEST_INTENT }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send suggest intent failed", t);
        }
    }

    /** "Submit this suggestion." Server validates the token and forwards to Discord. */
    public static void sendSuggestSubmit(String token, byte category, String body) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(32));
            buf.writeByte(Protocol.PKT_SUGGEST_SUBMIT);
            buf.writeString(clamp(token, Protocol.SUGGEST_MAX_TOKEN_CHARS));
            buf.writeByte(category);
            buf.writeString(clamp(body, Protocol.SUGGEST_MAX_BODY_CHARS));
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send suggest submit failed", t);
        }
    }

    /** Player dismissed the suggest UI; tell server to free the session. */
    public static void sendSuggestClose(String token) {
        sendString(Protocol.PKT_SUGGEST_CLOSE, clamp(token, Protocol.SUGGEST_MAX_TOKEN_CHARS));
    }

    // ── Item-nametag sends ────────────────────────────────────────────────

    /**
     * "Rename the item this token was issued for to this string." The name is
     * legacy '&'-form; the server re-validates its visible length and ownership of
     * the pending rename, so this cannot touch an item the player did not stage.
     */
    public static void sendNametagSubmit(String token, String name) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(32));
            buf.writeByte(Protocol.PKT_NAMETAG_SUBMIT);
            buf.writeString(clamp(token, Protocol.NAMETAG_MAX_TOKEN_CHARS));
            buf.writeString(clamp(name, Protocol.NAMETAG_MAX_INPUT_CHARS));
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send nametag submit failed", t);
        }
    }

    /** Player dismissed the rename GUI; server drops the session and refunds the nametag. */
    public static void sendNametagCancel(String token) {
        sendString(Protocol.PKT_NAMETAG_CANCEL, clamp(token, Protocol.NAMETAG_MAX_TOKEN_CHARS));
    }

    // ── PV overview sends ────────────────────────────────────────────────────

    /**
     * "Player ran /pv — bundle all 7 PVs for me." Single-byte payload. Server
     * identifies the sender from the connection and rate-limits (2s per player).
     */
    public static void sendPvBundleRequest() {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] { Protocol.PKT_PV_BUNDLE_REQ }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send pv bundle req failed", t);
        }
    }

    /**
     * "Open this vault for me — and reopen the menu on close." Server
     * responds with the standard chest GUI; close returns to the
     * PersonalVaultMenu chest GUI, which the mod intercepts and replaces
     * with a fresh overview.
     */
    public static void sendPvOpenRequest(int vaultNumber) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        if (vaultNumber < 1 || vaultNumber > Protocol.PV_MAX_VAULTS) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] {
                    Protocol.PKT_PV_OPEN_REQ, (byte) (vaultNumber & 0xFF) }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send pv open req failed", t);
        }
    }

    /** "I closed the /pvsee terminal — end my admin session." Tells the server
     *  to stop treating my PV packets as acting on the inspected player's
     *  vaults. No payload. */
    public static void sendPvSeeClose() {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] { Protocol.PKT_PV_PVSEE_CLOSE }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send pvsee close failed", t);
        }
    }

    /** "Swap PV from ↔ PV to." Triggered by drag-drop in the overview. Server
     *  validates accessibility + slot capacity, swaps contents atomically, then
     *  pushes a fresh PKT_PV_BUNDLE. */
    public static void sendPvSwapRequest(int from, int to) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        if (from < 1 || from > Protocol.PV_MAX_VAULTS) return;
        if (to < 1 || to > Protocol.PV_MAX_VAULTS) return;
        if (from == to) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] {
                    Protocol.PKT_PV_SWAP_REQ, (byte) (from & 0xFF), (byte) (to & 0xFF) }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send pv swap req failed", t);
        }
    }

    /** "Extract from PV terminal." Server pulls (mode-determined amount) from
     *  vault N slot M into the player's inventory and pushes a fresh bundle.
     *  {@code mode} is one of {@link Protocol#PV_EXTRACT_ONE},
     *  {@link Protocol#PV_EXTRACT_HALF}, {@link Protocol#PV_EXTRACT_ALL}. */
    public static void sendPvExtract(int vaultNumber, int slotIndex, byte mode, byte target) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        if (vaultNumber < 1 || vaultNumber > Protocol.PV_MAX_VAULTS) return;
        if (slotIndex < 0 || slotIndex >= Protocol.PV_MAX_SLOTS) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(8));
            buf.writeByte(Protocol.PKT_PV_EXTRACT_REQ);
            buf.writeByte(vaultNumber & 0xFF);
            buf.writeShort(slotIndex & 0xFFFF);
            buf.writeByte(mode);
            buf.writeByte(target);
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send pv extract failed", t);
        }
    }

    /** "Extract this item across all my PVs." For an aggregated terminal tile
     *  (the same item summed across several PV slots): the server pulls the
     *  mode-determined amount from every matching slot in one transaction and
     *  pushes a single fresh bundle. {@code refVault}/{@code refSlot} only name
     *  which item to match (one of the tile's source slots). */
    public static void sendPvExtractItem(int refVault, int refSlot, byte mode, byte target) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        if (refVault < 1 || refVault > Protocol.PV_MAX_VAULTS) return;
        if (refSlot < 0 || refSlot >= Protocol.PV_MAX_SLOTS) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(8));
            buf.writeByte(Protocol.PKT_PV_EXTRACT_ITEM);
            buf.writeByte(refVault & 0xFF);
            buf.writeShort(refSlot & 0xFFFF);
            buf.writeByte(mode);
            buf.writeByte(target);
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send pv extract item failed", t);
        }
    }

    /** "Place my cursor stack into player-inventory slot N." Server swaps /
     *  merges as appropriate and syncs the cursor + slot back. */
    public static void sendPvCursorPlaceInv(int playerInvSlot) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        if (playerInvSlot < 0 || playerInvSlot > 35) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(4));
            buf.writeByte(Protocol.PKT_PV_CURSOR_PLACE_INV);
            buf.writeByte(playerInvSlot & 0xFF);
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send pv cursor place failed", t);
        }
    }

    /** "Return my cursor stack to a PV/inv." Sent on terminal close so a
     *  picked-up stack is never left dangling. */
    public static void sendPvCursorReturn() {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] { Protocol.PKT_PV_CURSOR_RETURN }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send pv cursor return failed", t);
        }
    }

    /** Terminal deposit: shift-clicking a player-inventory slot while the PV
     *  terminal is open asks the server to push that stack into the first vault
     *  with space (merge-then-fill, no affinity). During a /pvsee session the
     *  items land in the inspected player's vaults. */
    public static void sendPvShiftClick(int playerInvSlot) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(8));
            buf.writeByte(Protocol.PKT_PV_SHIFT_CLICK_REQ);
            buf.writeInt(playerInvSlot);
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send pv shift-click failed", t);
        }
    }

    // ── Cell-terminal sends ──────────────────────────────────────────────────

    /** "Extract from this cell container slot." Server pulls the mode-determined
     *  amount from container N slot M (cursor or inventory target) and pushes a
     *  fresh {@link Protocol#PKT_CELLTERM_BUNDLE}. Mode/target bytes share the
     *  PV values ({@link Protocol#PV_EXTRACT_ONE} etc.). */
    public static void sendCellTermExtract(int containerId, int slotIndex, byte mode, byte target) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        if (containerId < 0 || containerId > 0xFFFF) return;
        if (slotIndex < 0 || slotIndex >= Protocol.CELLTERM_MAX_SLOTS_PER_CONTAINER) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(8));
            buf.writeByte(Protocol.PKT_CELLTERM_EXTRACT);
            buf.writeVarInt(containerId);
            buf.writeShort(slotIndex & 0xFFFF);
            buf.writeByte(mode);
            buf.writeByte(target);
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send cellterm extract failed", t);
        }
    }

    /** "Extract this item across all my cell containers." The reference
     *  {@code (containerId, slot)} only names which item to match — the server
     *  matches all isSimilar stacks across the session's containers, caps by
     *  destination space before mutating, drains ascending (containerId, slot)
     *  in one tick, then pushes a single fresh bundle. */
    public static void sendCellTermExtractItem(int refContainerId, int refSlot, byte mode, byte target) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        if (refContainerId < 0 || refContainerId > 0xFFFF) return;
        if (refSlot < 0 || refSlot >= Protocol.CELLTERM_MAX_SLOTS_PER_CONTAINER) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(8));
            buf.writeByte(Protocol.PKT_CELLTERM_EXTRACT_ITEM);
            buf.writeVarInt(refContainerId);
            buf.writeShort(refSlot & 0xFFFF);
            buf.writeByte(mode);
            buf.writeByte(target);
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send cellterm extract item failed", t);
        }
    }

    /** Cell-terminal deposit: push the given player-inventory stack into the
     *  cell — vault (container 0) first, then other containers in id order;
     *  merge-into-similar then empty slots. Server replies with a fresh bundle. */
    public static void sendCellTermDeposit(int playerInvSlot) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        if (playerInvSlot < 0 || playerInvSlot > 35) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(8));
            buf.writeByte(Protocol.PKT_CELLTERM_DEPOSIT);
            buf.writeInt(playerInvSlot);
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send cellterm deposit failed", t);
        }
    }

    /** "Place my cursor stack into player-inventory slot N" (cell-terminal
     *  session). Vanilla click semantics — server swaps / merges and syncs back. */
    public static void sendCellTermCursorPlaceInv(int playerInvSlot) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        if (playerInvSlot < 0 || playerInvSlot > 35) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(4));
            buf.writeByte(Protocol.PKT_CELLTERM_CURSOR_PLACE_INV);
            buf.writeByte(playerInvSlot & 0xFF);
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send cellterm cursor place failed", t);
        }
    }

    /** "Return my cursor stack" — cell containers first, then player inventory,
     *  then drop at feet. Sent on cell-terminal close so a picked-up stack is
     *  never left dangling. No payload. */
    public static void sendCellTermCursorReturn() {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] { Protocol.PKT_CELLTERM_CURSOR_RETURN }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send cellterm cursor return failed", t);
        }
    }

    /** "I closed the cell terminal — end my session." No payload. Not sent when
     *  the close was server-initiated (S2C {@link Protocol#PKT_CELLTERM_CLOSE}). */
    public static void sendCellTermClose() {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] { Protocol.PKT_CELLTERM_CLOSE_C2S }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send cellterm close failed", t);
        }
    }

    /** Ask the server for a fresh cell-terminal bundle (server enforces a
     *  ~500ms cooldown). No payload. */
    public static void sendCellTermRefreshRequest() {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] { Protocol.PKT_CELLTERM_REFRESH_REQ }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send cellterm refresh failed", t);
        }
    }

    /**
     * Report the cell-terminal feature-toggle state. When disabled, the server
     * must NOT intercept vault-chest opens for this client (the vanilla chest
     * opens instead). Sent once after the handshake on join and on every toggle
     * flip — mirror of the {@link Protocol#PKT_MINING_HUD_STATE} pattern.
     */
    public static void sendCellTermState(boolean on) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            ClientPlayNetworking.send(new RawPayload(new byte[] {
                    Protocol.PKT_CELLTERM_STATE, (byte) (on ? 1 : 0)
            }));
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send cellterm state failed", t);
        }
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    /**
     * Report this client's local timezone to the server so it renders all
     * player-facing clock times in the player's own zone. Sent once on join after
     * the handshake. The server validates the IANA id and ignores anything it can't
     * parse, falling back to its default display zone.
     */
    public static void sendClientTimezone() {
        String zoneId;
        try {
            zoneId = java.time.ZoneId.systemDefault().getId();
        } catch (Throwable t) {
            return; // no resolvable zone → leave the server on its default
        }
        sendString(Protocol.PKT_CLIENT_TIMEZONE, clamp(zoneId, Protocol.CLIENT_TIMEZONE_MAX_CHARS));
    }

    private static void sendString(byte typeId, String s) {
        if (!ServerAllowlist.isAllowed()) return;
        if (!ClientPlayNetworking.canSend(RawPayload.ID)) return;
        try {
            PacketByteBuf buf = new PacketByteBuf(Unpooled.buffer(32));
            buf.writeByte(typeId);
            buf.writeString(s == null ? "" : s);
            sendBuf(buf);
        } catch (Throwable t) {
            AncientsMod.LOGGER.debug("send string packet failed", t);
        }
    }

    private static void sendBuf(PacketByteBuf buf) {
        byte[] data = new byte[buf.readableBytes()];
        buf.readBytes(data);
        ClientPlayNetworking.send(new RawPayload(data));
    }

    private static String clamp(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        return s.substring(0, max);
    }

    private NetworkHandler() {}
}
