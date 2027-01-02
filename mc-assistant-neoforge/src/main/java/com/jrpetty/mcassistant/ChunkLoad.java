package com.jrpetty.mcassistant;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

/**
 * Station chunk loading. A stationed assistant keeps a small square of chunks
 * around its post force-loaded and fully ticking, so crops grow, furnaces
 * burn, saplings regrow, and the specialist keeps working while the player is
 * hundreds of blocks away. Tickets are owned by the assistant's UUID, persist
 * with the world save (the station resumes ticking after a reload before the
 * player ever comes back), and are released when the bot stands down or dies.
 *
 * <h2>Why forcing is queued</h2>
 * NeoForge's {@code forceChunk} loads the chunk <em>on the calling thread</em>
 * the moment a ticket is added (it copies vanilla's {@code setChunkForced}).
 * A village keeps a ring of up to seventeen by seventeen chunks awake, and asked
 * for all of it in one call, that is two hundred and eighty-nine chunks of
 * world generation on the server thread — measured on a real terrain server at
 * fourteen seconds with the whole game frozen, on the first settler placed. It
 * happened again every time the village grew a ring.
 *
 * <p>So a request here only writes down what it wants. Each tick the queue does
 * two cheap things: chunks that are already loaded are forced at once (a chunk
 * on hand costs nothing to force), and a few that are not are <em>asked for</em>
 * the vanilla way — a plain ticket, which the world generator answers on its
 * own threads while the game carries on. When one arrives it is forced, and the
 * plain ticket is dropped. Nearest the centre first, so a village is awake at
 * its heart within a moment and fully awake within a minute.
 */
public final class ChunkLoad {

    public static final TicketController CONTROLLER = new TicketController(
        ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "stations"), ChunkLoad::reloaded);

    /** [scale] The tickets the world came back with (saved forced, from before a restart), till the first tick puts
     *  them in FORCED (they come back while the levels load, before the session's books are open to them). Kept so a town
     *  that sleeps after a restart lets go of the chunks it forced in the last session too (TownLod). */
    private static final List<Key> RELOADED = new ArrayList<>();

    private static void reloaded(ServerLevel level, net.neoforged.neoforge.common.world.chunk.TicketHelper tickets) {
        synchronized (RELOADED) {
            tickets.getEntityTickets().forEach((owner, set) -> {
                for (long chunk : set.ticking()) RELOADED.add(new Key(level.dimension(), owner, chunk));
            });
        }
    }

    private static final Logger LOG = LogUtils.getLogger();

    /** How long the world may be kept from opening for its towns' ground, at most. */
    private static final long BEFORE_OPENING_NANOS = 25_000_000_000L;

    /**
     * [open469] The towns' ground is there before anybody is let loose on it. The world comes back with its towns' chunks asked for and
     * none of them come, and the first tick began all the same: the first folk to look in a far chest, wonder at the rain or think of its bed
     * stopped the whole game till that ground was there, and the next one on the next (up to fourteen seconds of it, with the world already on
     * the player's screen). The same wait, taken here, is behind the loading screen; and shorter, for they all come in side by side.
     */
    @SubscribeEvent
    public static void onServerStarted(net.neoforged.neoforge.event.server.ServerStartedEvent event) {
        com.jrpetty.mcassistant.Guard.run("the ground at opening", () -> beforeOpening(event.getServer(), BEFORE_OPENING_NANOS));
    }

    /** Waits for the ground the world came back with, and what lies right round it. Returns how many chunks are there. */
    static int beforeOpening(net.minecraft.server.MinecraftServer server, long most) {
        java.util.Map<ResourceKey<Level>, java.util.LinkedHashSet<Long>> ground = new java.util.LinkedHashMap<>();
        synchronized (RELOADED) {
            for (Key k : RELOADED) ground.computeIfAbsent(k.dimension(), d -> new java.util.LinkedHashSet<>()).add(k.chunk());
        }
        if (ground.isEmpty()) return 0;
        long t0 = System.nanoTime();
        int there = 0, of = 0;
        for (java.util.Map.Entry<ResourceKey<Level>, java.util.LinkedHashSet<Long>> e : ground.entrySet()) {
            ServerLevel level = server.getLevel(e.getKey());
            if (level == null) continue;
            // (A chunk that ticks brings the ones beside it too, and a house over the edge is read there as well.)
            java.util.LinkedHashSet<Long> all = new java.util.LinkedHashSet<>(e.getValue());
            for (long c : e.getValue()) {
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) all.add(ChunkPos.asLong(ChunkPos.getX(c) + dx, ChunkPos.getZ(c) + dz));
            }
            of += all.size();
            for (long c : all) {
                if (System.nanoTime() - t0 > most) break;
                level.getChunk(ChunkPos.getX(c), ChunkPos.getZ(c));
                there++;
            }
        }
        // And the drawings of what stands on it, which were all read in the first tick or two (three seconds of it).
        long t1 = System.nanoTime();
        int drawn = 0;
        for (String s : com.jrpetty.mcassistant.village.Ledger.structures()) {
            if (System.nanoTime() - t0 > most) break;
            com.jrpetty.mcassistant.entity.goal.BuildGoal.span(s, true);
            com.jrpetty.mcassistant.entity.goal.BuildGoal.span(s, false);
            drawn++;
        }
        LOG.info("[MCA-CHUNKS] the towns' ground before the world opens: {} of {} chunks there in {} ms; {} drawings read in {} ms", there, of,
            (t1 - t0) / 1_000_000L, drawn, (System.nanoTime() - t1) / 1_000_000L);
        return there;
    }

    /** Tests: the world opened with this one chunk kept from before. How many chunks were there by the time it opened. */
    public static int openedForTests(ServerLevel level, int cx, int cz) {
        Key k = new Key(level.dimension(), new UUID(469L, 469L), ChunkPos.asLong(cx, cz));
        synchronized (RELOADED) { RELOADED.add(k); }
        try {
            return beforeOpening(level.getServer(), BEFORE_OPENING_NANOS);
        } finally {
            synchronized (RELOADED) { RELOADED.remove(k); }
        }
    }

    /** How many chunks may be being generated on our behalf at once. */
    private static final int IN_FLIGHT = 4;
    /** Chunks already on hand are forced this many a tick: it costs microseconds. */
    private static final int FORCED_PER_TICK = 64;
    /** How much of the queue one tick looks at. */
    private static final int SCAN_PER_TICK = 600;
    /** A chunk that has not come in this long is forced the hard way, one a tick. */
    private static final int PATIENCE_TICKS = 2400;

    /** A plain ticket that asks the world to load one chunk, without waiting for it. */
    private static final TicketType<ChunkPos> ASK = TicketType.create(
        McAssistantMod.MODID + ":ask", Comparator.comparingLong(ChunkPos::toLong));

    private record Key(ResourceKey<Level> dimension, UUID owner, long chunk) {}

    private static final class Want {
        final ServerLevel level;
        final UUID owner;
        final int cx;
        final int cz;
        final long since;
        boolean asked;

        Want(ServerLevel level, UUID owner, int cx, int cz) {
            this.level = level;
            this.owner = owner;
            this.cx = cx;
            this.cz = cz;
            this.since = level.getGameTime();
        }

        ChunkPos pos() { return new ChunkPos(cx, cz); }
    }

    /** What is still to be forced, nearest the centre first (insertion order). */
    private static final LinkedHashMap<Key, Want> WANTED = new LinkedHashMap<>();
    /** What has been forced already. A village asks for its whole ring again every
     *  time it grows, and every folk asks for its own patch every time it changes
     *  its mind; without this each ask queued the whole square afresh. */
    private static final java.util.HashSet<Key> FORCED = new java.util.HashSet<>();
    private static int asking;
    private static long lastReport;

    private ChunkLoad() {}

    public static void onRegisterControllers(RegisterTicketControllersEvent event) {
        event.register(CONTROLLER);
    }

    /** How many chunks the mod holds forced right now (for the perf probes and the status line). */
    /** [growth24] Tests: who holds (forced) or asks for (waiting) this chunk in this level: "owner+" forced, "owner?" waiting. */
    public static List<String> ownersForTests(ServerLevel level, long chunk) {
        List<String> out = new ArrayList<>();
        for (Key k : FORCED) if (k.chunk() == chunk && k.dimension().equals(level.dimension())) out.add(k.owner() + "+");
        for (Key k : WANTED.keySet()) if (k.chunk() == chunk && k.dimension().equals(level.dimension())) out.add(k.owner() + "?");
        return out;
    }

    public static int forcedCount() {
        return FORCED.size();
    }

    /** Forget everything queued (the world is closing or another is opening). */
    public static void reset() {
        WANTED.clear();
        FORCED.clear();
        asking = 0;
        lastReport = 0;
    }

    /** Force (on=true) or release (on=false) a (2r+1)x(2r+1) square of fully
     *  ticking chunks around {@code center}, owned by {@code owner}. Forcing is
     *  queued and happens over the next few seconds; releasing is at once. */
    public static void setLoaded(ServerLevel level, UUID owner, BlockPos center, int radius, boolean on) {
        // Releasing always goes through, even with the feature switched off —
        // otherwise flipping the config mid-world would strand live tickets.
        if (on && !AssistantConfig.chunkLoading()) return;
        int cx = center.getX() >> 4;
        int cz = center.getZ() >> 4;
        if (!on) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    Key key = new Key(level.dimension(), owner, ChunkPos.asLong(cx + dx, cz + dz));
                    FORCED.remove(key);
                    com.jrpetty.mcassistant.entity.TownLod.unpark(owner, key.chunk());   // [soak40] nor kept for a sleeping town's waking
                    Want w = WANTED.remove(key);
                    if (w != null) dropAsk(w);
                    CONTROLLER.forceChunk(level, owner, cx + dx, cz + dz, false, true);
                }
            }
            return;
        }
        com.jrpetty.mcassistant.entity.SleepClaims.asking(owner);   // [soak40] whose folk asks, for a sleeping town's sorting
        // The centre first, then outward: the heart of a village is awake in a
        // moment and its far fields follow.
        List<int[]> cells = new ArrayList<>((2 * radius + 1) * (2 * radius + 1));
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) cells.add(new int[] {dx, dz});
        }
        cells.sort(Comparator.comparingInt(c -> c[0] * c[0] + c[1] * c[1]));
        for (int[] c : cells) {
            Key key = new Key(level.dimension(), owner, ChunkPos.asLong(cx + c[0], cz + c[1]));
            if (FORCED.contains(key) || WANTED.containsKey(key)) continue;
            // [scale] On a sleeping town's ground: kept for its waking, not forced (TownLod).
            if (com.jrpetty.mcassistant.entity.TownLod.park(level, owner, cx + c[0], cz + c[1])) continue;
            WANTED.put(key, new Want(level, owner, cx + c[0], cz + c[1]));
        }
    }

    /** [pa33g] Force (queued, as setLoaded) or release (at once) one chunk for this owner: a window that moves lets go
     *  of only the chunks it has left, never one it is still standing in. */
    public static void forceOne(ServerLevel level, UUID owner, int cx, int cz, boolean on) {
        Key key = new Key(level.dimension(), owner, ChunkPos.asLong(cx, cz));
        if (!on) {
            FORCED.remove(key);
            com.jrpetty.mcassistant.entity.TownLod.unpark(owner, key.chunk());   // [soak40]
            Want w = WANTED.remove(key);
            if (w != null) dropAsk(w);
            CONTROLLER.forceChunk(level, owner, cx, cz, false, true);
            return;
        }
        if (!AssistantConfig.chunkLoading() || FORCED.contains(key) || WANTED.containsKey(key)) return;
        WANTED.put(key, new Want(level, owner, cx, cz));
    }

    /** [pa33g] Is this chunk forced (or queued to be) for this owner? */
    public static boolean holds(ServerLevel level, UUID owner, int cx, int cz) {
        Key key = new Key(level.dimension(), owner, ChunkPos.asLong(cx, cz));
        return FORCED.contains(key) || WANTED.containsKey(key);
    }

    /** [pa33g] Let go of everything held for owners that match (in any world): tickets left from an earlier session. */
    public static int releaseOwners(net.minecraft.server.MinecraftServer server, java.util.function.Predicate<UUID> which) {
        int n = 0;
        com.jrpetty.mcassistant.entity.TownLod.unparkOwners(which);   // [soak40]
        for (Iterator<Key> it = FORCED.iterator(); it.hasNext(); ) {
            Key k = it.next();
            if (!which.test(k.owner())) continue;
            it.remove();
            ServerLevel level = server.getLevel(k.dimension());
            if (level != null) CONTROLLER.forceChunk(level, k.owner(), ChunkPos.getX(k.chunk()), ChunkPos.getZ(k.chunk()), false, true);
            n++;
        }
        for (Iterator<java.util.Map.Entry<Key, Want>> it = WANTED.entrySet().iterator(); it.hasNext(); ) {
            java.util.Map.Entry<Key, Want> e = it.next();
            if (!which.test(e.getKey().owner())) continue;
            it.remove();
            dropAsk(e.getValue());
            n++;
        }
        return n;
    }

    /**
     * [scale] Let go of every chunk forced, or waiting to be, in this box of chunks in this level, where {@code let}
     * agrees (given who asked for it and which chunk); returns what was let go, so it can be asked for again (a town going to sleep,
     * TownLod). Its chunks then unload as any chunk nobody holds, and its folk are saved with them.
     */
    public static List<com.jrpetty.mcassistant.entity.TownLod.Parked> releaseWithin(ServerLevel level, int minX, int minZ,
            int maxX, int maxZ, java.util.function.BiPredicate<UUID, Long> let) {
        List<com.jrpetty.mcassistant.entity.TownLod.Parked> out = new ArrayList<>();
        java.util.function.Predicate<Key> inside = k -> {
            if (!k.dimension().equals(level.dimension())) return false;
            int x = ChunkPos.getX(k.chunk()), z = ChunkPos.getZ(k.chunk());
            return x >= minX && x <= maxX && z >= minZ && z <= maxZ && let.test(k.owner(), k.chunk());
        };
        for (Iterator<Key> it = FORCED.iterator(); it.hasNext(); ) {
            Key k = it.next();
            if (!inside.test(k)) continue;
            it.remove();
            CONTROLLER.forceChunk(level, k.owner(), ChunkPos.getX(k.chunk()), ChunkPos.getZ(k.chunk()), false, true);
            out.add(new com.jrpetty.mcassistant.entity.TownLod.Parked(k.owner(), k.chunk()));
        }
        for (Iterator<java.util.Map.Entry<Key, Want>> it = WANTED.entrySet().iterator(); it.hasNext(); ) {
            java.util.Map.Entry<Key, Want> e = it.next();
            if (!inside.test(e.getKey())) continue;
            it.remove();
            dropAsk(e.getValue());
            out.add(new com.jrpetty.mcassistant.entity.TownLod.Parked(e.getKey().owner(), e.getKey().chunk()));
        }
        return out;
    }

    private static void dropAsk(Want w) {
        if (!w.asked) return;
        w.asked = false;
        asking = Math.max(0, asking - 1);
        ChunkPos pos = w.pos();
        w.level.getChunkSource().removeRegionTicket(ASK, pos, 0, pos);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        com.jrpetty.mcassistant.Guard.run("the chunk queue", () -> onServerTickGuarded(event));
    }

    private static void onServerTickGuarded(ServerTickEvent.Post event) {
        if (!RELOADED.isEmpty()) {
            synchronized (RELOADED) {
                FORCED.addAll(RELOADED);
                RELOADED.clear();
            }
        }
        if (WANTED.isEmpty()) return;
        int forced = 0;
        boolean hard = false;
        int waiting = 0;
        int scanned = 0;
        List<Key> done = new ArrayList<>();
        for (java.util.Map.Entry<Key, Want> e : WANTED.entrySet()) {
            if (forced >= FORCED_PER_TICK || scanned++ >= SCAN_PER_TICK) break;
            Want w = e.getValue();
            boolean loaded = w.level.getChunkSource().getChunkNow(w.cx, w.cz) != null;
            boolean overdue = !loaded && w.level.getGameTime() - w.since > PATIENCE_TICKS;
            if (loaded || (overdue && !hard)) {
                long t0 = System.nanoTime();
                CONTROLLER.forceChunk(w.level, w.owner, w.cx, w.cz, true, true);
                // Only now let go of the plain ticket: the forced one holds the chunk.
                dropAsk(w);
                long ms = (System.nanoTime() - t0) / 1_000_000L;
                if (ms > 200) {
                    LOG.warn("[MCA-STALL] forcing chunk {},{} took {} ms{}", w.cx, w.cz, ms,
                        loaded ? "" : " (it never arrived; loaded the hard way)");
                }
                done.add(e.getKey());
                forced++;
                if (!loaded) hard = true;
            } else {
                waiting++;
                if (!w.asked && asking < IN_FLIGHT) {
                    w.asked = true;
                    asking++;
                    ChunkPos pos = w.pos();
                    w.level.getChunkSource().addRegionTicket(ASK, pos, 0, pos);
                }
            }
        }
        for (Key k : done) {
            WANTED.remove(k);
            FORCED.add(k);
        }
        long now = event.getServer().getTickCount();
        if (!WANTED.isEmpty() && now - lastReport >= 1200) {
            lastReport = now;
            Want first = WANTED.values().iterator().next();
            LOG.info("[MCA-CHUNKS] {} chunks waiting ({} of them not yet loaded), {} being generated, {} forced so far;"
                    + " oldest waiting {},{} for {} ticks (loaded={}, asked={})",
                WANTED.size(), waiting, asking, FORCED.size(), first.cx, first.cz,
                first.level.getGameTime() - first.since,
                first.level.getChunkSource().getChunkNow(first.cx, first.cz) != null, first.asked);
        }
    }
}
