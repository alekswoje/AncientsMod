package com.aleks.ancientsmod.net;

import java.util.EnumMap;

/**
 * Per-packet-type sliding-second rate limiter. Cheap and allocation-free on the
 * hot path. Each packet type has its own independent budget so an attacker
 * cannot starve one effect type by flooding another.
 *
 * <p>Usage: {@code if (rateLimiter.tryAcquire(Kind.POINT_GAIN)) { ... decode ... }}
 *
 * <p>Not thread-safe. All packet receivers dispatch on the Minecraft render
 * thread, so single-threaded access is guaranteed in practice.
 */
public final class RateLimiter {

    public enum Kind {
        POINT_GAIN(Protocol.RATE_POINT_GAIN_PER_SEC),
        HUD_UPDATE(Protocol.RATE_HUD_UPDATE_PER_SEC),
        GANG_PING(Protocol.RATE_GANG_PING_PER_SEC),
        METEOR_PING(Protocol.RATE_METEOR_PING_PER_SEC),
        MINING_RUSH_PING(Protocol.RATE_MINING_RUSH_PING_PER_SEC),
        MINING_RUSH_PING_CLEAR(Protocol.RATE_MINING_RUSH_PING_CLEAR_PER_SEC),
        METEORITE_SHOWER_PING(Protocol.RATE_METEORITE_SHOWER_PING_PER_SEC),
        TEAR_PING(Protocol.RATE_TEAR_PING_PER_SEC),
        TEAR_PING_CLEAR(Protocol.RATE_TEAR_PING_CLEAR_PER_SEC),
        GANG_ROSTER(Protocol.RATE_GANG_ROSTER_PER_SEC),
        DUEL_STATE(Protocol.RATE_DUEL_STATE_PER_SEC),
        BOOSTER_UPDATE(Protocol.RATE_BOOSTER_UPDATE_PER_SEC),
        EVENT_TIMERS(Protocol.RATE_EVENT_TIMERS_PER_SEC),
        RIFT_BUDGET(Protocol.RATE_RIFT_BUDGET_PER_SEC),
        METEORITE_HUD(Protocol.RATE_METEORITE_HUD_PER_SEC),
        COOLDOWNS(Protocol.RATE_COOLDOWNS_PER_SEC),
        BUFF_SNAPSHOT(Protocol.RATE_BUFF_SNAPSHOT_PER_SEC),
        PVE_STATS(Protocol.RATE_PVE_STATS_PER_SEC),
        MINING_STATS(Protocol.RATE_MINING_STATS_PER_SEC),
        MINING_BLOCKS(Protocol.RATE_MINING_BLOCKS_PER_SEC),
        MINING_SESSION(Protocol.RATE_MINING_SESSION_PER_SEC),
        MININGSIM(Protocol.RATE_MININGSIM_PER_SEC),
        BUGREPORT(Protocol.RATE_BUGREPORT_PER_SEC),
        SUGGEST(Protocol.RATE_SUGGEST_PER_SEC),
        NAMETAG(Protocol.RATE_NAMETAG_PER_SEC),
        PV_BUNDLE(Protocol.RATE_PV_BUNDLE_PER_SEC),
        PV_CHUNK(Protocol.RATE_PV_CHUNK_PER_SEC),
        CELLTERM_BUNDLE(Protocol.RATE_CELLTERM_BUNDLE_PER_SEC),
        CELLTERM_CHUNK(Protocol.RATE_CELLTERM_CHUNK_PER_SEC),
        CELLTERM_OPEN(Protocol.RATE_CELLTERM_OPEN_PER_SEC),
        POWERBALL(Protocol.RATE_POWERBALL_PER_SEC),
        MINING_COMP(4),
        EXPEDITION_MAP_CHUNK(Protocol.RATE_EXPEDITION_MAP_CHUNK_PER_SEC),
        EXPEDITION_MARKERS(Protocol.RATE_EXPEDITION_MARKERS_PER_SEC),
        WORLDMAP_MANIFEST(Protocol.RATE_WORLDMAP_MANIFEST_PER_SEC),
        WORLDMAP_CHUNK(Protocol.RATE_WORLDMAP_CHUNK_PER_SEC),
        WORLDMAP_MARKERS(Protocol.RATE_WORLDMAP_MARKERS_PER_SEC),
        HUNTER_TREE_CHUNK(Protocol.RATE_HUNTER_TREE_CHUNK_PER_SEC),
        HUNTER_TREE_STATE(Protocol.RATE_HUNTER_TREE_STATE_PER_SEC),
        OUTPOST_STATE(Protocol.RATE_OUTPOST_STATE_PER_SEC),
        ENERGY_REFERENCE(Protocol.RATE_ENERGY_REFERENCE_PER_SEC);

        final int perSecond;
        Kind(int perSecond) { this.perSecond = perSecond; }
    }

    private static final class Bucket {
        long windowStartMs;
        int countInWindow;
    }

    private final EnumMap<Kind, Bucket> buckets = new EnumMap<>(Kind.class);

    public RateLimiter() {
        for (Kind k : Kind.values()) buckets.put(k, new Bucket());
    }

    /**
     * @return {@code true} if the caller is within budget and may process the packet;
     *         {@code false} if the packet should be dropped.
     */
    public boolean tryAcquire(Kind kind) {
        Bucket b = buckets.get(kind);
        long now = System.currentTimeMillis();
        if (now - b.windowStartMs >= 1000L) {
            b.windowStartMs = now;
            b.countInWindow = 0;
        }
        if (b.countInWindow >= kind.perSecond) return false;
        b.countInWindow++;
        return true;
    }
}
