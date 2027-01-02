package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The town's own works, done by hand. Every street worn into a path, every square paved,
 * lamp post put up, garden fenced, house refaced or raised a storey, ground levelled, jetty
 * laid, gate hung, stall set out, sign nailed up and grave dug is paid for out of the
 * stores. With this, it is also done by somebody: a folk from the village walks to the spot,
 * and the work happens there in its hands. Until a folk has got there, the work waits.
 *
 * <p>Each piece of town work (the streets, the gardens, the road...) has a crew of one. The
 * crew is a hand the village can spare: one between trades, a carrier or a storekeeper, one
 * with nothing to work at, or the trade the work belongs to (a fisher for the jetty, a guard
 * for the gate). It is never the watch at night, never the builder leading a build, and
 * never more than one hand in eight at once. A crew hand downs its own tools while on it,
 * and goes back to them once the town's work has not called it for half a minute. Town work
 * is done by day.
 *
 * <p>Usage, in a town system, before it takes the materials and sets the blocks:
 * <pre>    if (!TownJobs.atWork(level, v, "streets", spot, "laying the streets")) return;</pre>
 */
public final class TownJobs {

    private TownJobs() {}

    /** How near the spot a hand must stand to work it. */
    static final int REACH = 6;
    /** How long a hand stays on the town's work after its last call. */
    static final long HOLD = 600;
    /**
     * A hand sticks to the spot it was sent to while it is still being called there: another spot
     * waits its turn. Otherwise every house in a round would pull it its way in turn and it would
     * get to none of them.
     */
    static final long STICKY = 100;
    /** [trip459] So often is a hand turned to another spot on its way, and no more till it has got to one; and how long that one walk may take it. */
    private static final int TURNS = 2;
    private static final long ONE_WALK = 1600L, WAITS = 600L;
    /**
     * A hand's turn on the town's work, and then its rest from it: it goes back to its own trade
     * (and, between trades, gets the chance to look for ground) while another takes its place.
     * The road out to a colony is a long walk, so its crew does a longer turn.
     */
    static final long SHIFT = 2400, ROAD_SHIFT = 6000, REST = 4800;
    /**
     * A village of fewer grown folk than this spares nobody for its finer works (the streets, the
     * lamps, the gardens, the signs): every hand it has is needed at its trade and on its first
     * buildings. Its beds are made up and its stores given room all the same.
     */
    static final int SETTLED = 5;

    static final class Crew {
        final UUID folk;
        BlockPos at;
        String what = "";
        long calledAt, spotCalledAt = -100000L, since;
        int walkTick = -1000;
        int pieces;
        /** [0.381.0] Ticks its way to the work may take, over and above its turn at it. */
        long walk;
        /** [share103] When it was first called out, the small works it was handed on from and all ({@link #handedOn}). */
        long out;
        /** [vision27] When it was sent to this spot (the walk there timed: a spot it cannot reach is worked from as near
         *  as it can get). */
        long sentAt;
        /** [vision27] Its way to the spot itself found not to get there (a bank, a wall): make for the near side. */
        boolean unreach;
        /** [trip459] How often it has been turned to another spot since it was last at one. */
        int turned;
        /** [trip459] Since when it has stood at its spot with its works asking for it elsewhere, or -1. */
        long thereAt = -1;
        /** [near476] The nearest it has been to where it is going, in blocks, and when it last got nearer. */
        double nearest = Double.MAX_VALUE;
        long nearerAt = -100000L;

        /** [0.381.0] When it last did a piece of the work. */
        long workedAt = -1;

        /** [idle417] What its last look at the work came to at the stores: things had, things not to be had, and any put back after. */
        int had, wanting;
        boolean putBack;
        /** [idle417] Since when look after look has come away from the stores with nothing, or -1. */
        long emptySince = -1;
        /** [idle418] What stood about the spot of its last look, before the piece was done, where and when: is anything any different since? */
        int stood;
        @Nullable BlockPos stoodAt;
        long stoodWhen;
        /** [idle418] How many looks one upon another; whether the place has still to be looked at again, has been, and was any different. */
        int quick;
        boolean toLook, known, changed;

        @Nullable BlockPos window;

        /** [laid418] Where about its spot it is at this moment, and since when: the block going in, or the other side of the job. */
        @Nullable BlockPos round;
        long roundAt = -1000L;

        /** [share103] The last few ways it was sent, for the log should it never get there. */
        final java.util.ArrayDeque<String> ways = new java.util.ArrayDeque<>();
        private long wayAt = -1000L;

        void way(VillageFolkEntity f, long now) {
            if (now - wayAt < 300L) return;
            wayAt = now;
            net.minecraft.world.level.pathfinder.Path p = f.getNavigation().getPath();
            ways.add((now - since) + (unreach ? "u" : "") + " " + f.blockPosition().toShortString() + (p == null ? " no way" : " to " + p.getTarget().toShortString()
                + (p.canReach() ? "" : " short") + " in " + p.getNodeCount()));
            while (ways.size() > 8) ways.poll();
        }

        Crew(UUID folk) { this.folk = folk; }
    }

    private static final org.slf4j.Logger LOG_LIFE = com.mojang.logging.LogUtils.getLogger();

    /** [0.381.0] A spot of these works hand after hand never got to: how many running, and till when nobody more is called to it. */
    private record Missed(BlockPos at, int times, long until) {}
    private static final Map<String, List<Missed>> MISSED = new ConcurrentHashMap<>();
    /** Within this of one another, two spots are the same ground. */
    private static final int SAME_GROUND = 12;
    /** Three hands running that never got there, and the spot is left for a day. */
    private static final int MISSES = 3;
    private static final long LEFT_FOR = 24000L;
    /** [far492] And each time it is missed again after that, twice as long, up to eight days (a gatehouse drawn on a mountainside took a hand from its trade every morning). */
    private static final int LEFT_LONGEST = 8;

    private static long leftFor(int times) { return LEFT_FOR * Math.min(LEFT_LONGEST, 1L << Math.min(10, Math.max(0, times - MISSES))); }

    /**
     * [0.381.0] Is this ground nobody gets to, left for now? A ruin across a lake had a hand called to it from its trade every turn
     * of every day, each to stand on the near shore till dusk, and the ruins after it on the list were never come to.
     */
    static boolean outOfTheWay(UUID village, String works, BlockPos at, long now) {
        List<Missed> l = MISSED.get(village + "/" + works);
        if (l == null) return false;
        for (Missed m : l) if (m.at.distSqr(at) <= SAME_GROUND * SAME_GROUND) return now < m.until && m.until - now <= leftFor(m.times);
        return false;
    }

    /** A hand's turn there over: it never got to it, or it did (then it is forgotten). */
    private static void noteMissed(String key, BlockPos at, boolean missed, long now) {
        List<Missed> l = MISSED.get(key);
        Missed was = null;
        if (l != null) for (Missed m : l) if (m.at.distSqr(at) <= SAME_GROUND * SAME_GROUND) { was = m; break; }
        if (was != null) l.remove(was);
        if (!missed) return;
        int times = was == null ? 1 : was.times + 1;
        if (l == null) MISSED.put(key, l = new java.util.concurrent.CopyOnWriteArrayList<>());
        l.add(new Missed(at.immutable(), times, times >= MISSES ? now + leftFor(times) : 0L));
        if (times >= MISSES) LOG_LIFE.info("[MCA-TOWNJOBS] {}: nobody gets to {}: left for {} day(s)", key, at.toShortString(), leftFor(times) / 24000L);
    }
    private static final Map<String, Crew> CREW = new ConcurrentHashMap<>();
    /** [idle417] The works a hand is doing a piece of at this very moment, by town: {works' key, tick} (what is asked of the stores is for them). */
    private static final Map<UUID, Map.Entry<String, Long>> AT_IT = new ConcurrentHashMap<>();
    /** [idle417] Works the stores had nothing for, and till when nobody is called to them. */
    private static final Map<String, Long> LACKING = new ConcurrentHashMap<>();
    /** [idle417] A hand stands this long at a job the stores have nothing for, and the job is then left this long. */
    static final long EMPTY_HANDED = 600L, LEFT_LACKING = 3600L;
    /** [broke428] How many times running nothing came of these works, and the longest they are left for it. */
    private static final Map<String, Integer> NOTHING = new ConcurrentHashMap<>();
    static final long LEFT_MOST = 24000L;
    /** [tidy446] And the tidying: no longer than it takes to pick another spot. */
    private static final long TIDY_BREAK = 200L;

    /** [idle417] The hand at the town's work now asked the stores for something, and had it or not (TownWork.take). */
    static void asked(ServerLevel level, UUID village, boolean got) {
        Crew c = atIt(level, village);
        if (c == null) return;
        if (got) c.had++; else c.wanting++;
    }

    /** [idle417] And put something back (TownWork.give): a torch had for a lamp there was no post for. */
    static void putBack(ServerLevel level, UUID village) {
        Crew c = atIt(level, village);
        if (c != null && c.wanting > 0) c.putBack = true;
    }

    @Nullable
    private static Crew atIt(ServerLevel level, UUID village) {
        Map.Entry<String, Long> now = AT_IT.get(village);
        return now == null || now.getValue() != level.getGameTime() ? null : CREW.get(now.getKey());
    }

    /**
     * [idle417] Its last look come to nothing for want of goods, and the one before, for half a minute: the job is left a while and its
     * hand let go. A town in debt, or with no lantern in its stores, had a hand stood at a lamp post all morning with its arms folded.
     */
    private static boolean nothingForIt(ServerLevel level, String key, Crew c, BlockPos at, long now) {
        look(level, c, now);
        boolean empty = c.wanting > 0 && (c.had == 0 || c.putBack), did = c.had > 0 && !empty;
        // [idle418] Nothing asked for, nothing had, and not a block of the place any different for it (a bench whose spot the town's own rules
        // will not have, a tree with no room for it): nothing came of it either. Work gone on with every tick or two (a thing made, a floor
        // swept) is not told by its blocks.
        c.quick = c.stoodAt != null && now - c.stoodWhen <= 20L ? c.quick + 1 : 0;
        if (!empty && !did && c.known) {
            if (c.changed || c.quick > 3) did = true; else empty = true;
        }
        if (did) { c.emptySince = -1; NOTHING.remove(key); }
        else if (empty && c.emptySince < 0) c.emptySince = c.stoodAt != null ? c.stoodWhen : now;
        c.had = c.wanting = 0;
        c.putBack = c.changed = c.known = false;
        c.stoodAt = at.immutable();
        c.stoodWhen = now;
        c.toLook = c.quick <= 3;
        if (c.toLook) c.stood = stands(level, at);
        if (c.emptySince < 0 || now - c.emptySince < EMPTY_HANDED) return false;
        // [broke428] Longer each time running that nothing came of it, up to a day: a spot the works cannot do had a hand sent to it all day long.
        // [tidy446] The tidying is a hundred little jobs, and keeps its own list of the ones to leave for now: three holes with no earth in the
        // stores to fill them shelved the whole of it for a day, and every torch, trunk and stray block in the city waited on them.
        LACKING.put(key, now + (key.contains("/tidy") ? TIDY_BREAK : Math.min(LEFT_MOST, LEFT_LACKING * NOTHING.merge(key, 1, Integer::sum))));
        return true;
    }

    /** [idle418] A tick or two after its piece: is a block of the place any different for it? (Looked at once, so that nobody else's work is taken for its own.) */
    private static void look(ServerLevel level, Crew c, long now) {
        if (!c.toLook || c.stoodAt == null || now <= c.stoodWhen) return;
        c.toLook = false;
        c.known = true;
        if (stands(level, c.stoodAt) != c.stood) c.changed = true;
    }

    /** [idle418] What stands about a spot, in one number (kinds of block, not how they are turned): a building round it, up to its roof. */
    private static int stands(ServerLevel level, BlockPos at) {
        int h = 1;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) {
            if (!Arrived.here(level, at.getX() + x >> 4, at.getZ() + z >> 4)) continue;
            for (int y = -3; y <= 14; y++) {
                h = h * 31 + System.identityHashCode(level.getBlockState(p.set(at.getX() + x, at.getY() + y, at.getZ() + z)).getBlock());
            }
        }
        return h;
    }

    /** [idle418] Something came off the stores' shelves for the works at hand (MarketMaker.taken: every way there is of taking it). */
    static void had(ServerLevel level, UUID village) {
        Crew c = atIt(level, village);
        if (c != null) c.had++;
    }

    /** [idle417] Tests: the works whose hand is at it this tick asked the stores for something, and had it or not. */
    public static void askedForTests(ServerLevel level, UUID village, boolean got) { asked(level, village, got); }

    /** [idle417] Tests: are these works left for now, the stores with nothing for them? */
    public static boolean lackingForTests(ServerLevel level, UUID village, String works) { return lacking(village, works, level.getGameTime()); }

    /** [idle417] Are these works left for now, the stores with nothing for them? */
    static boolean lacking(UUID village, String works, long now) {
        Long until = LACKING.get(village + "/" + works);
        if (until == null) return false;
        if (now < until && until - now <= LEFT_MOST) return true;
        LACKING.remove(village + "/" + works);
        return false;
    }
    private static final Map<UUID, String> ON = new ConcurrentHashMap<>();
    /** Hands resting from the town's work after a turn at it, till when. */
    private static final Map<UUID, Long> RESTING = new ConcurrentHashMap<>();
    /** [life28] The town's works that last asked for a hand and found none to spare, and when (the census, the tests). */
    private static final Map<String, Long> UNSTAFFED = new ConcurrentHashMap<>();

    /** [life28] Could the town's works call this folk, stood idle, now (fit, on no other works, not kept at its trade)? */
    static boolean callable(ServerLevel level, VillageFolkEntity f) {
        UUID id = f.ownerId();
        return id != null && fit(f, "") && !busy(f) && kept(level, id, f, "", true, hungry(id, ""), 0).isEmpty();
    }

    /** [raise466] The tests: why a folk stood idle is left at its own trade when these works ask for it, or "". */
    public static String keptForTests(ServerLevel level, UUID id, VillageFolkEntity f, String works) {
        return kept(level, id, f, works, true, false, Villages.headcount(id));
    }

    /**
     * [folk80] Why a folk fit to be called is left at its own trade all the same, in a word, or "" when these works may have
     * it. One rule for the works that ask (choose), its log and the census: the census counted the farmers a hungry town
     * keeps in its fields, and the woodcutters its homes wait on, as hands stood idle while the town's work waited.
     */
    private static String kept(ServerLevel level, UUID id, VillageFolkEntity f, String works, boolean idleHand, boolean hungry, int adults) {
        AssistantEntity.StationTask trade = f.stationTask();
        if (PostStints.busy(f)) return "post";                       // [roles-e] at its post's work: the wagon, the town's plans
        if (Seating.sitting(f) || Outings.underWay(f) || MarketDay.keeping(f) || MarketDay.shopping(f)) return "their own time";   // [lifefix] sat out, out for the evening, at the market
        // [ferry476] Sat at the oars till dusk, or on its way across: a town's ferryman was down for a tower of its wall all day, and never left the boat.
        if (Transport.busy(f)) return "at the ferry";
        if (SeedRun.sowing(f)) return "its own field first";                                         // [seed454]
        if (hungry && feeds(trade) && !(idleHand && f.workedOut())) return "the town's food first";   // [growth5] the fields first
        // [growth24] the age waits on the mine; [tp43] but its miners are the first hands for the bridge out to it
        if (trade == AssistantEntity.StationTask.MINE && MineHands.kept(level, id) && !MINEWAY.equals(works)
                && !(MineWay.cutOff(id) && !MineWay.farSide(f))) return "mine kept";   // [way85] (kept at home by the water: free for the town's other work)
        // [timber78] The homes wait on its logs: a town of eight or more has other hands for its levelling and its benches too.
        // (A new town's three woodcutters spent a quarter of their first day at those, and one part in sixteen felling.)
        if (trade == AssistantEntity.StationTask.WOOD && (adults >= 8 || !essential(works) && !paid(works)) && !MINEWAY.equals(works)
            && (Villages.timberShort(id) || !Villages.storesLookedAt(id))   // [wood416] (nor before the stores have been looked over: the first minute after a start)
            && !(idleHand && f.workedOut())) return "the homes' logs first";
        // [raise466] And the pits as the woods are: a town with its folk in tents and not a stone in its stores had a miner out putting up a scarecrow.
        if (trade == AssistantEntity.StationTask.MINE && !essential(works) && !MINEWAY.equals(works)
            && Villages.stoneForHomes(id) && !(idleHand && f.workedOut())) return "the homes' stone first";
        if (SmelterFuel.kept(level, f)) return "furnaces kept";      // [econ32] the age's iron raw at the smelters
        if (Crafts.anvilWaits(level, f)) return "the anvil first";   // [smith486]
        // [biz30d] A firm's hand whose firm's shelf is short is at its bench (Enterprise.benchFirst), not the town's works:
        // a bakery's two hands were called out to washing lines, rain barrels and the green on the square eight times in a
        // morning while its loaves ran out and the town's folk went without (the firm paying their wages all the while).
        if (Enterprise.benchFirst(f)) return "its firm's shelf short";
        // Not yet decided on a trade: it is about to, and that comes first. (Once decided, a
        // folk with no ground for it yet is just the hand to spare: choose.)
        return trade == AssistantEntity.StationTask.NONE && f.workZone() == null ? "no trade yet" : "";
    }

    /**
     * [growth5] A town short of food keeps the hands that feed it at it: no farmer, fisher, hunter or herder called off
     * to the town's rain barrels, quilts and streets unless it stands idle with nothing in its own line. A soak's town of
     * thirty went hungry for days with two hundred ripe crops in its fields, its farmers at the bench and the paving.
     * (Not the works everything else waits on: the plain, the beds, the stores, a lot's ground.)
     */
    private static boolean hungry(UUID id, String works) {
        Leader.Plan plan = Leader.plan(id);
        // [street421] A street nobody can walk up, with houses waiting on the lots along it: seen to all the same, short of a famine. (A town in
        // its first week is always a little short.)
        if (plan == Leader.Plan.SHORT && streetsWork(works) && SiteWhy.homesWaitOnStreets(id)) return false;
        return (plan == Leader.Plan.SHORT || plan == Leader.Plan.FAMINE) && !essential(works) && !MINEWAY.equals(works);
    }

    /** [folk80] Works the town puts off for now, its homes before them: they wait on its roofs and its logs, not on a hand. */
    private static boolean putOff(UUID id, String works) {
        // [timber78] A town with its first roofs still to go up has no hands for park benches, lutes and rain barrels: a founder
        // was called to a park bench in the town's first ten seconds, before there was a storehouse to make it out of.
        if (!essential(works) && !paid(works) && !MINEWAY.equals(works) && Villages.settingUp(id)) return true;
        // [homes79] Nor while its homes wait on logs: a town of thirty with seventeen in tents and not a log in its stores had a hand
        // at the bench making rain barrels, and another at the signs.
        // [seen415] But a sapling in the ground takes no timber (and gives some): a town had one tree of its hundred and sixty planted.
        return FOR_SHOW.contains(works) && !works.equals("greens") && !works.startsWith("avenues") && Villages.timberForHomes(id);
    }

    /** [plain86] Was there nobody to call for these works, when last asked just now? */
    static boolean nobodyFor(UUID village, String works, long now) {
        Long at = UNSTAFFED.get(village + "/" + works);
        return at != null && now - at <= 20 && now >= at;
    }

    /** [life28] The works of this town waiting on a hand just now (asked within the last ten seconds and none to spare). */
    public static java.util.List<String> unstaffed(UUID village, long now) {
        java.util.List<String> out = new java.util.ArrayList<>();
        String prefix = village + "/";
        for (Map.Entry<String, Long> e : UNSTAFFED.entrySet()) {
            if (e.getKey().startsWith(prefix) && now - e.getValue() <= 200) out.add(e.getKey().substring(prefix.length()));
        }
        return out;
    }
    /** The game tests that check what the works build (not who builds it) have them done at once. */
    private static volatile boolean instant;

    public static void resetForTests() {
        TIME.clear();
        OUT.clear();
        LAST_DONE.clear();
        CALLED_AGAIN.clear();
        TIME_DAY.clear();
        UNSTAFFED.clear();                                             // [life28]
        OWN.clear();
        CREW.clear();
        MISSED.clear();
        LACKING.clear();                                               // [idle417]
        NOTHING.clear();
        AT_IT.clear();
        ON.clear();
        RESTING.clear();
        HOMEWARD.clear();
    }

    /** Tests: the works done at once (true), or by hand (false, as in a real game). */
    public static void instantForTests(boolean on) {
        instant = on;
    }

    /** [war-peace] Whether the works are being done at once (so a command that turns it on can put it back as it was). */
    public static boolean instantNow() {
        return instant;
    }

    public static boolean atWork(ServerLevel level, Villages.Village v, String works, BlockPos at, String what) {
        return atWork(level, v, works, at, what, null);
    }

    /**
     * Is a hand at this spot to do this piece of the town's work, now? If not, one is sent and
     * the work waits for it. True once a hand stands within reach of the spot: it turns to the
     * work and swings, and the caller then takes the materials and sets the blocks.
     */
    public static boolean atWork(ServerLevel level, Villages.Village v, String works, BlockPos at, String what,
                                 @Nullable AssistantEntity.StationTask prefer) {
        boolean on = handAt(level, v, works, at, what, prefer);
        doing = on ? works : null;
        return on;
    }

    /** [purse431] The works a hand has just been found at: what is taken from the stores next is for it. Nought between the town's rounds. */
    @Nullable private static String doing;

    /** [purse431] Is it one of the small works (outOfPocket) that is being done now? */
    static boolean smallNow() { return doing != null && (doing.equals(SMALL) || outOfPocket(doing)); }

    /** [purse453] What {@link #asSmall} goes by. (It went by "dressing", which is on the list of works that cost nothing and so has no purse: no
     *  house's roof was ever paid for out of it, and a city in debt had fifty-five of its houses waiting for one.) */
    private static final String SMALL = "out of the small works' purse";

    static void nobodyAtWork() { doing = null; }

    /** [dress443] Asked, or taken, as one of the small works: a house's new roof is, though its hand is the gardens' own (who costs nothing). */
    static <T> T asSmall(java.util.function.Supplier<T> work) {
        String was = doing;
        doing = SMALL;
        try {
            return work.get();
        } finally {
            doing = was;
        }
    }

    private static boolean handAt(ServerLevel level, Villages.Village v, String works, BlockPos at, String what,
                                  @Nullable AssistantEntity.StationTask prefer) {
        if (instant) return true;
        long t = level.getDayTime() % 24000L;
        if (t >= CLOSE && t < 23500L) return false;                  // by day
        UUID id = v.id();
        if (Raids.underAlarm(id)) return false;
        if (Weather.stormy(level)) return false;                       // [wf] nobody up a ladder in a thunderstorm
        long now = level.getGameTime();
        String key = id + "/" + works;
        if (outOfTheWay(id, works, at, now)) return false;           // [0.381.0]
        if (lacking(id, works, now)) return false;                   // [idle417]
        if (small(works)) calledFor(key, works, at, now);            // [share103]
        Crew c = CREW.get(key);
        VillageFolkEntity f = c == null ? null : live(level, c.folk);
        if (f != null && least(works) && !key.equals(ON.get(f.getUUID()))) {
            CREW.remove(key);                                        // its hand taken for other works: these wait
            return false;
        }
        if (f == null || !fit(f, works)) {
            if (c != null) ON.remove(c.folk);
            if (outOfPocket(works) && TownBudget.smallWorksWait(level, id)) {        // [broke428]
                if (c != null) CREW.remove(key);
                return false;
            }
            f = prefer == null ? handedOn(level, id, works, at, now) : null;           // [share103]
            if (f == null) f = choose(level, v, works, at, prefer, now);
            if (f == null) {
                if (!putOff(id, works)) UNSTAFFED.put(key, now);         // [life28] the town's work waiting on a hand
                return false;
            }
            UNSTAFFED.remove(key);
            Crew back = HOMEWARD.remove(f.getUUID());          // called out again on its way home
            if (back != null) release(level, f, back);
            c = new Crew(f.getUUID());
            c.since = now;
            Long out = OUT.remove(f.getUUID());                      // [share103]
            c.out = out == null ? now : out;
            c.walk = walk(f, at);
            CREW.put(key, c);
            ON.put(f.getUUID(), key);
            f.clearQueue();
            f.getNavigation().stop();
            f.brain("called to the town's work: " + what);
            Business firm = Enterprise.employerOf(id, f);               // [biz30d] the log: a firm's hand called off its bench
            if (firm != null) LOG_LIFE.info("[MCA-TOWNJOBS] {}: {}, a hand of {}, called to the town's work: {}", Villages.name(id), f.displayNameCap(), firm.name, what);
        }
        // [tp46] The way to the mine keeps its hand till it is done, once it has got there (a fresh hand each turn spent its
        // turn on the walk out to the bank, and the bridge stood "waiting for a hand" half of every day); one that never gets
        // there in its turn is let go for another as ever.
        // [0.381.0] Its turn runs from when it gets there (c.since, below), its way there on top of it.
        if (!(MINEWAY.equals(works) && c.pieces > 0)
                // [stuck476] The long turn at a road or a wall is for the one that got there: a hand with no way to it stood in a pond from breakfast to dusk.
                && !(c.pieces == 0 && closing(f, c, now))                     // [near476]
                && now - c.since > (c.pieces > 0 && (works.startsWith("road/") || wall(works)) ? ROAD_SHIFT : SHIFT) + (c.pieces == 0 ? c.walk : 0L)) {
            // Its turn is done: back to its own work, and the next call sends somebody else.
            if (c.pieces == 0) LOG_LIFE.info("[MCA-TOWNJOBS] {}: {} never got to its work ({}) at {} in {} ticks: it is at {}, {}", Villages.name(id),
                f.displayNameCap(), c.what, at.toShortString(), now - c.since, f.blockPosition().toShortString(), Math.round(Math.sqrt(f.blockPosition().distSqr(at))) + " off, turned " + c.turned + " times; its way: " + c.ways);
            if (c.at != null) noteMissed(key, c.at, c.pieces == 0, now);                                                                   // [0.381.0]
            if (c.pieces == 0 && c.at != null && works.startsWith(GroundCrew.WORKS)) GroundCrew.neverGotThere(level, id, works, c.at);   // [0.381.0]
            CREW.remove(key);
            ON.remove(f.getUUID());
            OWN.remove(f.getUUID());
            RESTING.put(f.getUUID(), now + REST);
            sendHome(level, f, c);
            f.brain("its turn at the town's work done: " + c.what);
            return false;
        }
        boolean sameArea = c.at != null && c.at.distSqr(at) <= (double) (REACH * 2) * (REACH * 2);
        if (c.at != null && !sameArea && now - c.spotCalledAt < STICKY) return false;   // busy at another spot: this waits its turn
        // [trip459] Turned to another spot twice on its way and not at any of them yet: it goes to the one it is walking to, whatever else its works
        // would have it do meanwhile. (A list that is looked over afresh each time begins with another spot each time, and hands walked to and fro
        // between two of them from breakfast till their turn ran out.)
        if (c.at != null && !sameArea) {
            boolean there = near(f, c.at, REACH);
            if (there && c.thereAt < 0) c.thereAt = now;
            if (c.turned >= TURNS && (there ? now - c.thereAt < WAITS : now - c.sentAt < ONE_WALK)) {
                if (!there) onward(f, c, c.at, now);
                return false;                                        // (and once there it gives its works a moment to come round to that spot again)
            }
            c.turned = there ? 0 : c.turned + 1;
            c.thereAt = -1;
        }
        if (c.at == null || !sameArea) { c.sentAt = now; c.unreach = false; c.nearest = Double.MAX_VALUE; c.nearerAt = now; }   // [vision27]
        c.at = at.immutable();
        c.spotCalledAt = now;
        c.what = what;
        c.calledAt = now;
        f.hobbyNow = what;
        // [vision27] A spot it cannot get right up to (a plot raised over the street on its own bank, a wall's top): after
        // half a minute's trying, worked from the nearest it got, if that is near enough to reach up to. A villa paid for
        // and ordered sat all day at "waiting for a hand": its hands walked to the foot of its bank and stood there.
        // [0.381.0] Or from the edge over it, well above: the foot of a cliff filled from its top, the earth tipped down. (Five up or down
        // was all that counted, whatever this said, and hand after hand stood on a ledge seven over its work till its turn ran out.)
        double over = f.getY() - at.getY();
        // [lake476] A pier of the wall out in a lake, or the foot of one under its own deck: from the shore, or from as far along the deck as it goes. (It
        // stood fifteen blocks off it, one further than it could reach, from breakfast to dusk.) Nor does it go on looking for a way down off a
        // gatehouse's roof to the footing straight under it, once it has come no nearer for a while.
        boolean wet = wall(works) && inALake(level, at);
        boolean stuckNear = (c.unreach || now - c.sentAt > 600L) && (f.getNavigation().isDone() || now - c.nearerAt > NO_NEARER)
            && beside(f, at, wet ? LAKE_REACH : REACH * 2 + 2)
            && over >= (wall(works) ? -14 : -8) && over <= (wall(works) ? 30 : 20);              // [footing469] (the foot of a gate tower in a lake, twenty-one under its top)
        boolean round = sameArea && c.pieces > 0 && c.round != null && now - c.roundAt < 160L && beside(f, c.at, REACH * 2);   // [laid418] at the far side of the job
        if (near(f, at, REACH) || stuckNear || round) {
            // [idle418] And a bridge's hand, stood on the bank all morning for want of a plank for it.
            if ((small(works) || works.startsWith("bridge/")) && nothingForIt(level, key, c, at, now)) {         // [idle417]
                CREW.remove(key);
                ON.remove(f.getUUID());
                OWN.remove(f.getUUID());
                sendHome(level, f, c);
                f.brain("nothing to be done there for now: " + what);
                LOG_LIFE.info("[MCA-TOWNJOBS] {}: {} let go: nothing came of {} ({}) at {}", Villages.name(id), f.displayNameCap(), what, works, at.toShortString());
                return false;
            }
            AT_IT.put(id, Map.entry(key, now));
            c.turned = 0;
            c.thereAt = -1;
            f.getLookControl().setLookAt(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5);
            f.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            if (c.pieces == 0) c.since = now;                        // [0.381.0] there at last: its turn begins
            c.workedAt = now;
            timeOf(id, works)[2]++;                                  // [share103]
            if (c.pieces++ % 4 == 0) {
                level.playSound(null, at, SoundEvents.WOOD_PLACE, SoundSource.NEUTRAL, 0.6F, 0.9F + level.getRandom().nextFloat() * 0.2F);
            }
            f.note(AssistantEntity.Deed.BLOCKS_BUILT, 1);
            return true;
        }
        // [club477] No way there, and no nearer for a good while, stood still: another hand, from another side perhaps, or the spot left for the day.
        if (c.unreach && f.getNavigation().isDone() && now - c.nearerAt > NO_WAY && now - c.sentAt > NO_WAY) {
            LOG_LIFE.info("[MCA-TOWNJOBS] {}: {} let go: no way to its work ({}) at {} from {}", Villages.name(id), f.displayNameCap(), what, at.toShortString(),
                f.blockPosition().toShortString());
            noteMissed(key, at, true, now);
            CREW.remove(key);
            ON.remove(f.getUUID());
            OWN.remove(f.getUUID());
            RESTING.put(f.getUUID(), now + REST);
            sendHome(level, f, c);
            f.brain("no way to the town's work: " + what);
            return false;
        }
        onward(f, c, at, now);
        return false;
    }

    /** [club477] A hand stood with no way to its work, and come no nearer, is let go after this long. */
    private static final long NO_WAY = 600L;

    /** [lake476] How far off a hand at the wall works at what stands in a lake; and how long it comes no nearer before it works from where it is. */
    private static final int LAKE_REACH = 24;
    private static final long NO_NEARER = 300L;

    /** [lake476] Is this spot in deep water, or on the top of it? */
    private static boolean inALake(ServerLevel level, BlockPos at) {
        BlockPos beside = waterRound(level, at.below());                                                 // [foot478] a tower's own stone, the water round it
        if (beside != null && deep(level, beside.above())) return true;
        return deep(level, at);
    }

    /** [foot478] How far through its own stone the water round a tower's foot is looked for. */
    private static final int TOWER = 3;

    /** [foot478] The nearest water beside this block, through up to so much of a tower's stone; null on dry land. */
    @Nullable
    static BlockPos waterRound(ServerLevel level, BlockPos at) {
        for (int i = 1; i <= TOWER; i++) for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos q = at.relative(d, i);
            if (Arrived.at(level, q) && !level.getFluidState(q).isEmpty()) return q;
        }
        return null;
    }

    private static boolean deep(ServerLevel level, BlockPos at) {
        BlockPos.MutableBlockPos p = at.mutable();
        if (level.getFluidState(p).isEmpty()) p.move(net.minecraft.core.Direction.DOWN);
        return !level.getFluidState(p).isEmpty() && !level.getFluidState(p.move(net.minecraft.core.Direction.DOWN)).isEmpty();
    }

    /** [near476] A hand not at its work yet is still on its way while it has come nearer in so long, and no longer than so long in all. */
    private static final long GAINING = 500L, AT_MOST = 9000L;

    private static void gains(VillageFolkEntity f, Crew c, long now) {
        double d = Math.sqrt(f.blockPosition().distSqr(c.at));
        if (d > c.nearest - 2.0) return;
        c.nearest = d;
        c.nearerAt = now;
    }

    /**
     * [near476] Is it nearly there, or there already and waiting for its works to come round to it? Then its turn is not over. (A hand called from three
     * hundred blocks off was let go nine short of the street it had walked to, and another four off the tree it was to trim, and the next was called.)
     */
    private static boolean closing(VillageFolkEntity f, Crew c, long now) {
        return now - c.since < AT_MOST && now - c.nearerAt < GAINING;
    }

    /** A step further on its way there. */
    private static void onward(VillageFolkEntity f, Crew c, BlockPos at, long now) {
        if (atTheChest(f, c, now) || !f.getNavigation().isDone() && f.tickCount - c.walkTick <= 60) return;
        f.walkTo(approach(f, c, at, now), 1.0D);
        noteWay(f, c, at);
        c.way(f, now);
        c.walkTick = f.tickCount;
    }

    /**
     * [0.381.0] Off to the chest for its rations: it has them first, and its way to the work begins from there. (The errand walked it one
     * way and the work the other, a step each by turns, and a morning's hands stood half a minute in the road between the two.)
     */
    private static boolean atTheChest(VillageFolkEntity f, Crew c, long now) {
        Job j = f.peekJob();
        if (j == null || j.type() != Job.Type.WITHDRAW || c.pieces > 0) return false;
        c.sentAt = now;
        return true;
    }

    /**
     * [0.381.0] How long a hand's way to the work may take, in ticks: some seven to the block, there and round what is between,
     * and three minutes at the most. A turn of two minutes ran from the call, and a plot a hundred and fifty blocks from the stores
     * was a two minutes' walk: ten blocks of digging for a town's hall waited a day and a half, hand after hand sent home a few
     * steps from it.
     */
    private static long walk(VillageFolkEntity f, BlockPos at) {
        return Math.min(3600L, Math.round(7.0 * Math.sqrt(f.blockPosition().distSqr(at))));
    }

    /** [0.381.0] Hands at the ground of the building they lead themselves ({@link #takeUp}): the works each is at. */
    private static final Map<UUID, String> OWN = new ConcurrentHashMap<>();

    /** [0.381.0] A hand called to a building's ground has this long, from the call or its last piece of the work, before the builder takes it over. */
    private static final long ON_WITH_IT = 400L;

    /**
     * [0.381.0] The hand raising a building does the ground for it itself, when nobody is at it: it stood by with its load in its
     * pack while the works called some other hand over from its own trade, half the town away. False where somebody is there
     * already, or it cannot just now (the night, a storm, an alarm, other works of the town's in hand).
     */
    static boolean takeUp(ServerLevel level, Villages.Village v, String works, BlockPos at, String what, VillageFolkEntity f) {
        if (instant) return false;
        long t = level.getDayTime() % 24000L, now = level.getGameTime();
        if (t >= 12500L && t < 23500L || Raids.underAlarm(v.id()) || Weather.stormy(level)) return false;
        String key = v.id() + "/" + works, on = ON.get(f.getUUID());
        if (on != null && busy(f)) return on.equals(key);
        Crew c = CREW.get(key);
        VillageFolkEntity other = c == null ? null : live(level, c.folk);
        if (other != null && other != f && fit(other, works)) {
            // (Somebody there, or nearer to it: theirs, as long as they get on with it. One called and stuck twenty blocks short, on the
            // roof of a shed, had a builder stand two minutes with a house's load in its pack.)
            if (now - Math.max(c.since, c.workedAt) < ON_WITH_IT
                && (near(other, at, REACH * 2) || other.blockPosition().distSqr(at) <= f.blockPosition().distSqr(at))) return false;
        }
        String was = OWN.put(f.getUUID(), works);
        if (!fit(f, works)) {
            if (was == null) OWN.remove(f.getUUID()); else OWN.put(f.getUUID(), was);
            return false;
        }
        if (c != null) {
            CREW.remove(key);
            ON.remove(c.folk);
            if (other != null && other != f) {
                sendHome(level, other, c);
                other.brain("back to its own work: the builder has the ground in hand");
            }
        }
        Crew back = HOMEWARD.remove(f.getUUID());
        if (back != null) release(level, f, back);
        UNSTAFFED.remove(key);
        RESTING.remove(f.getUUID());
        Crew mine = new Crew(f.getUUID());
        mine.since = now;
        mine.calledAt = now;
        mine.walk = walk(f, at);
        CREW.put(key, mine);
        ON.put(f.getUUID(), key);
        f.getNavigation().stop();
        f.brain("off to see to the ground itself: " + what);
        return true;
    }

    /** [trade-world] The hand at these works just now (the road gang's, paid by the stretch: RoadWorks), or null. */
    @Nullable
    public static VillageFolkEntity handAt(ServerLevel level, UUID village, String works) {
        Crew c = CREW.get(village + "/" + works);
        return c == null ? null : live(level, c.folk);
    }

    /** [share103] A hand handed on from one small work to the next: when it was first called out. */
    private static final Map<UUID, Long> OUT = new ConcurrentHashMap<>();
    /** [share103] How long at the most a hand is out at the small works, one after another; and how far it goes for the next. */
    static final long OUT_MOST = 2 * SHIFT;
    static final int HANDED_ON = 128;

    /** [share103] Works done a piece now and a piece then, that one hand can go round: not the ground, the streets, the roads, what is paid for or waited on. */
    static final String WALL = "the town wall";

    /**
     * [wall456] The town wall's works (the first crew's, or "the town wall/2" and on): hands of its own who stay the day at it. As one of the
     * small works it had one hand for a dozen blocks, a walk of two hundred each way, and the first spot nothing came of put the whole of it
     * off till the day after: a city had two blocks in the hundred of its wall laid in ninety-seven days.
     */
    static boolean wall(String works) { return works != null && (works.startsWith(WALL) || works.contains("/" + WALL)); }

    /** [wall456] Is it the wall a hand has just been found at? */
    static boolean wallNow() { return doing != null && wall(doing); }

    static boolean small(String works) {
        return !essential(works) && !paid(works) && !streetsWork(works) && !MINEWAY.equals(works) && !TerraceRows.ROWS_WORK.equals(works)
            && !works.startsWith("road/") && !works.startsWith(TownPlain.WORKS) && !works.startsWith(GroundCrew.WORKS) && !works.endsWith("watch")
            && !wall(works);                                          // [wall456]
    }

    /** [share103] A hand off its trade for the town's trifles to so many grown folk (and whoever has nothing to do besides). */
    static final int FOLK_A_TRIFLER = 40;

    /** [share103] Works nobody would miss for a day: the benches, the signs, the games, the scarecrows, a house's new look. */
    static boolean trifle(String works) {
        return FOR_SHOW.contains(works) || FOR_SHOW.contains(root(works)) || works.equals("pastimes") || root(works).equals("fields");
    }

    /**
     * [share103] Hands at such just now. Each had one always on call, off its trade, for a few pieces a day: two dozen in a town of two hundred
     * and thirty, more than it had at its houses. A few go round them all now, and the next piece waits for one of those.
     */
    private static int atTrifles(ServerLevel level, UUID village) {
        String of = village + "/";
        int n = 0;
        for (Map.Entry<String, Crew> e : CREW.entrySet()) {
            if (!e.getKey().startsWith(of) || !trifle(e.getKey().substring(of.length()))) continue;
            VillageFolkEntity f = live(level, e.getValue().folk);
            if (f != null && busy(f)) n++;
        }
        return n;
    }

    /**
     * [share103] Too far off for a small work: nobody is called off a trade from the other side of the parish to hang a shop sign, and one with
     * nothing to do comes only so far. A town whose mine lay three hundred blocks out had a dozen of its miners fetched up the shaft for its
     * signs, its gate and its basketball court: the climb out and the walk were their whole turn, and the walk back the rest of their shift.
     */
    static boolean tooFar(String works, double off, double out, boolean idleHand) {
        double most = Math.max(HANDED_ON, out + HANDED_ON / 2);       // (a spot out past the houses: the town's hands go out to it)
        return small(works) && off > (idleHand ? most + HANDED_ON : most);
    }

    /**
     * [share103] A hand that has done its piece of some small work and stands there waiting for the next: it takes this one, the nearest such.
     * Each of the town's small works (its signs, benches, gardens, dressing, games) had a hand of its own called off its trade, for a
     * piece of work every half a minute or so: a dozen hands a town stood about all day with their arms folded, five ticks in six. Now a
     * hand or two goes round them.
     */
    @Nullable
    private static VillageFolkEntity handedOn(ServerLevel level, UUID village, String works, BlockPos at, long now) {
        if (!small(works) || putOff(village, works)) return null;
        String of = village + "/", from = null;
        VillageFolkEntity best = null;
        double near = (double) HANDED_ON * HANDED_ON;
        boolean hungry = hungry(village, works);
        int folk = Villages.headcount(village);
        for (Map.Entry<String, Crew> e : CREW.entrySet()) {
            if (!e.getKey().startsWith(of) || !small(e.getKey().substring(of.length()))) continue;
            Crew c = e.getValue();
            if (c.at == null || c.workedAt < c.sentAt || now - c.workedAt < IDLE_AFTER || now - c.spotCalledAt < IDLE_AFTER) continue;   // at it, or on its way
            if (now - c.out > OUT_MOST - 600L) continue;                                    // it has done its turn: home, and somebody else
            VillageFolkEntity f = live(level, c.folk);
            if (f == null || !e.getKey().equals(ON.get(f.getUUID())) || !fit(f, works)) continue;
            // [wood416] Kept at its own trade by now: back to it, not on to the next. A woodcutter called to the gazebo went from there
            // to a street lamp and a second storey, and the homes' logs waited on it the whole morning.
            if (!kept(level, village, f, works, false, hungry, folk).isEmpty()) continue;
            double d = f.blockPosition().distSqr(at);
            if (d < near) { near = d; best = f; from = e.getKey(); }
        }
        if (best == null) return null;
        Crew c = CREW.remove(from);
        ON.remove(best.getUUID());
        OUT.put(best.getUUID(), c.out);
        if (c.window != null) release(level, best, c);
        return best;
    }

    /** [share103] How long a hand stands by when its piece of a small work is done, before it goes back to its trade. */
    static final long STAND_BY = 200L;
    /** [share103] The spot each small work was last done at and when ({x, y, z, tick}), and how long the next call for the same spot has ever taken. */
    private static final Map<String, long[]> LAST_DONE = new ConcurrentHashMap<>();
    private static final Map<String, Long> CALLED_AGAIN = new ConcurrentHashMap<>();

    private static String root(String works) {
        int cut = works.indexOf('/');
        return cut > 0 ? works.substring(0, cut) : works;
    }

    /**
     * [share103] Has this hand done its piece of a small work, with nothing more called for it there? It goes back to its trade, where it
     * stood by for half a minute after every scarecrow and shop sign. A work that does call again for the same spot after a longer while
     * (a renovation, a few blocks every half a minute) is waited for: how long, each work shows for itself the first time.
     */
    private static boolean doneWith(String key, Crew c, long now) {
        String works = key.substring(key.indexOf('/') + 1);
        if (!small(works) || c.workedAt < c.sentAt) return false;
        long[] l = LAST_DONE.get(key);
        if (l == null || l[3] != c.workedAt) LAST_DONE.put(key, new long[]{ c.at.getX(), c.at.getY(), c.at.getZ(), c.workedAt });
        return now - Math.max(c.workedAt, c.spotCalledAt) > Math.max(STAND_BY, CALLED_AGAIN.getOrDefault(root(works), 0L) + 40L);
    }

    /** [share103] Called for a spot: how long since the last piece done there. */
    private static void calledFor(String key, String works, BlockPos at, long now) {
        long[] l = LAST_DONE.get(key);
        if (l == null || now - l[3] > HOLD || now < l[3] || at.distSqr(new BlockPos((int) l[0], (int) l[1], (int) l[2])) > REACH * REACH * 4) return;
        CALLED_AGAIN.merge(root(works), now - l[3], Math::max);
    }

    /** [share103] Is the hand of this work standing at its spot, ready for the next piece? */
    static boolean there(ServerLevel level, UUID village, String works) {
        Crew c = CREW.get(village + "/" + works);
        VillageFolkEntity f = c == null ? null : live(level, c.folk);
        return f != null && c.at != null && near(f, c.at, REACH);
    }

    /**
     * [share103] What the hands' time on the town's works went on today, by the works: ticks on the way, ticks at the spot with nothing to do
     * (no piece of it in the last five seconds), and pieces done. Logged when the day turns, the most wasted first.
     */
    private static final Map<UUID, Map<String, long[]>> TIME = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> TIME_DAY = new ConcurrentHashMap<>();
    static final long IDLE_AFTER = 100L;

    private static void time(ServerLevel level, VillageFolkEntity f, String key, Crew c, boolean there) {
        UUID id = f.ownerId();
        if (id == null) return;
        long day = level.getDayTime() / 24000L;
        Long was = TIME_DAY.put(id, day);
        if (was != null && was != day) {
            String line = timeLine(id, 12);
            if (line != null) LOG_LIFE.info("[MCA-TOWNJOBS] {}: the hands' time on day {} (walking/standing/pieces): {}", Villages.name(id), was, line);
            TIME.remove(id);
        }
        long[] t = timeOf(id, key.substring(key.indexOf('/') + 1));
        if (!there) t[0]++;
        else if (level.getGameTime() - c.workedAt > IDLE_AFTER) t[1]++;
    }

    private static long[] timeOf(UUID village, String works) {
        return TIME.computeIfAbsent(village, k -> new ConcurrentHashMap<>()).computeIfAbsent(root(works), k -> new long[3]);
    }

    /** [share103] The day so far, the most wasted first, or null: nobody was called. */
    @Nullable
    public static String timeLine(UUID village, int most) {
        Map<String, long[]> m = TIME.get(village);
        if (m == null || m.isEmpty()) return null;
        List<Map.Entry<String, long[]>> l = new java.util.ArrayList<>(m.entrySet());
        l.sort(java.util.Comparator.comparingLong(e -> -(e.getValue()[0] + e.getValue()[1])));
        List<String> out = new java.util.ArrayList<>();
        for (Map.Entry<String, long[]> e : l.subList(0, Math.min(most, l.size()))) out.add(e.getKey() + " " + e.getValue()[0] + "/" + e.getValue()[1] + "/" + e.getValue()[2]);
        return String.join(", ", out);
    }

    /** [tally460] The hand of this work in words, for the operator: who, where it is, where it is called to and how it is getting on. */
    static String crewLine(ServerLevel level, UUID village, String works) {
        Crew c = CREW.get(village + "/" + works);
        VillageFolkEntity f = c == null ? null : live(level, c.folk);
        if (f == null) return "nobody at it" + (lacking(village, works, level.getGameTime()) ? " (lacking)" : "");
        long now = level.getGameTime();
        return f.displayNameCap() + " at " + f.blockPosition().toShortString() + (c.at == null ? " sent nowhere yet"
            : " for " + c.at.toShortString() + ", " + Math.round(Math.sqrt(f.blockPosition().distSqr(c.at))) + " off") + "; called " + (now - c.out)
            + " ago, sent " + (now - c.sentAt) + " ago, asked " + (now - c.spotCalledAt) + " ago, pieces " + c.pieces + ", turned " + c.turned
            + (c.unreach ? ", no way" : "") + (f.getNavigation().isDone() ? ", standing" : ", walking");
    }

    /** When the town's works stop for the day. */
    static final long CLOSE = 12500L;

    /** [tick84] Where the hand of this work is called to just now, or null: nobody at it. */
    @Nullable
    static BlockPos calledTo(ServerLevel level, UUID village, String works) {
        Crew c = CREW.get(village + "/" + works);
        return c == null || live(level, c.folk) == null ? null : c.at;
    }

    /** [tick84] Could a hand be at the town's works at all at this hour: by day, with no storm and no alarm? */
    static boolean hours(ServerLevel level, UUID village) {
        if (instant) return true;
        long t = level.getDayTime() % 24000L;
        return !(t >= 12500L && t < 23500L) && !Raids.underAlarm(village) && !Weather.stormy(level);
    }

    /**
     * [0.381.0] Is a hand of the town's on its way to this building, and nothing done there yet? The round of the houses waits for it
     * (a minute and a quarter at the most). A house a visit, a visit every ten seconds: a hand sent to light one hearth was called on
     * to the next before it was half way there, and went to and fro between the houses its whole turn, and lit none.
     */
    static boolean comingTo(UUID village, BlockPos building, long now) {
        String of = village + "/";
        for (Map.Entry<String, Crew> e : CREW.entrySet()) {
            Crew c = e.getValue();
            if (!e.getKey().startsWith(of) || c.at == null || c.workedAt >= c.sentAt || now - c.sentAt > 1500L || now < c.sentAt) continue;
            if (now - c.spotCalledAt > HOLD) continue;                // the round has left it already
            int dx = c.at.getX() - building.getX(), dz = c.at.getZ() - building.getZ();
            if (dx * dx + dz * dz <= 12 * 12) return true;
        }
        return false;
    }

    /** Is this folk on the town's work just now (its own trade waits)? */
    /**
     * [townlife] The works that wait for all the others: a hand at them is a hand to spare for anything
     * else. (A town of eight had its one hand putting up the welcome sign while its streets waited.)
     */
    static final String LEAST = "signs";
    /**
     * [leisure] The town's bench (Pastimes: the lanterns, the lutes, the boards) waits with the signs: a town of eight
     * had a hand making a paper lantern at the storehouse while its streets went unlaid.
     */
    static final String BENCH = "pastimes";

    /** [homes79] The works that are for the look of the town or its leisure, and take its timber or its hands: after the homes. */
    private static final java.util.Set<String> FOR_SHOW = java.util.Set.of(LEAST, BENCH, "furniture", "street furniture", "festival", "park",
        "yards", "lanterns", "orchard", "greens", "gazette", "museum", "avenues", "avenues2", "avenues3", "gardens", "interiors", "paintings", "plaques", "bellframe",
        "shelves", "range", "pitch", "sportsground", "greatpark", "banners", "warroom", "fields/cooper", "dressing", "renovating", "dyeflowers", "interview table", "waterfront", "railway",
        BankFace.WORKS);

    /**
     * [broke428] The small works that are made of what the town buys: its lamps, benches, signs, rails, barrels, courts and jetties. On a
     * day whose money for them is gone nobody is called to them. A town in debt called a hand to one street lamp twenty-two times: it
     * walked out, the stores would not let the post go, and it was sent home with nothing done.
     */
    static boolean outOfPocket(String works) {
        return NO_COST.contains(works) ? false : FOR_SHOW.contains(works) || works.equals("dressing") || works.equals("wardens") || works.equals("rails") || works.equals("fields");
    }

    /** Works for the look of the town that cost it nothing: its own saplings and flowers, a tale written up, the stone it has to spare. */
    private static final java.util.Set<String> NO_COST = java.util.Set.of("greens", "avenues", "avenues2", "avenues3", "orchard", "gardens", "gazette", "dyeflowers", "festival",
        "dressing", BankFace.WORKS);

    /** [city9] The streets' works: the paving, and the doors' ways and lamps (a works key, or a crew's "village/works"). */
    static boolean streetsWork(String works) {
        return works != null && (works.equals("streets") || works.equals("paving") || works.endsWith("/streets") || works.endsWith("/paving")
            || works.startsWith("paving/") || works.contains("/paving/"));     // [street421] the hands beside the first
    }

    /** Works that wait for all the others. */
    static boolean least(String works) {
        return works.equals(LEAST) || works.equals(BENCH);
    }

    private static boolean onLeast(VillageFolkEntity f) {
        String k = ON.get(f.getUUID());
        return k != null && (k.endsWith("/" + LEAST) || k.endsWith("/" + BENCH));
    }

    /** Is a hand at this town's work anywhere but at these works, just now? */
    public static boolean busyElsewhere(ServerLevel level, UUID village, String works) {
        String prefix = village + "/", mine = prefix + works;
        for (Map.Entry<String, Crew> e : CREW.entrySet()) {
            if (!e.getKey().startsWith(prefix) || e.getKey().equals(mine)) continue;
            VillageFolkEntity f = live(level, e.getValue().folk);
            if (f != null && busy(f)) return true;
        }
        return false;
    }

    public static boolean busy(VillageFolkEntity f) {
        String key = ON.get(f.getUUID());
        if (key == null) return false;
        Crew c = CREW.get(key);
        if (c == null || !c.folk.equals(f.getUUID())) {
            ON.remove(f.getUUID());
            return false;
        }
        return f.level().getGameTime() - c.calledAt <= HOLD;
    }

    /**
     * From the folk's tick: while it is on the town's work, it goes to the spot and stays there,
     * at the work. True while it is busy with it.
     */
    public static boolean hold(VillageFolkEntity f, ServerLevel level) {
        String key = ON.get(f.getUUID());
        if (key == null) return homeward(level, f);
        Crew c = CREW.get(key);
        if (c == null || !c.folk.equals(f.getUUID()) || level.getGameTime() - c.calledAt > HOLD || !fit(f, key)) {
            ON.remove(f.getUUID());
            if (c != null && c.folk.equals(f.getUUID())) {
                CREW.remove(key);
                sendHome(level, f, c);
            }
            return false;
        }
        if (c.at == null) return false;
        look(level, c, level.getGameTime());                         // [idle418]
        if (doneWith(key, c, level.getGameTime())) {                 // [share103] its piece done, and nothing more for it: back to its own work
            ON.remove(f.getUUID());
            CREW.remove(key);
            sendHome(level, f, c);
            f.brain("back to its own work: " + c.what + " done");
            return false;
        }
        keepAwake(level, f, c);
        gains(f, c, level.getGameTime());
        if (atTheChest(f, c, level.getGameTime())) return true;      // [0.381.0]
        boolean there = near(f, c.at, REACH - 1);
        time(level, f, key, c, there || near(f, c.at, REACH) && f.getNavigation().isDone());
        if (goingRound(f, level, c, there)) {                        // [laid418]
            f.hobbyNow = c.what;
            f.lastLeisureTick = f.tickCount;
            return true;
        }
        if (!there) {
            if (f.getNavigation().isDone() || f.tickCount - c.walkTick > 60) {
                f.walkTo(approach(f, c, c.at, level.getGameTime()), 1.0D);   // [vision27] the near side, if the spot cannot be reached
                noteWay(f, c, c.at);
                c.way(f, level.getGameTime());
                c.walkTick = f.tickCount;
            }
        } else {
            f.getNavigation().stop();
            f.getLookControl().setLookAt(c.at.getX() + 0.5, c.at.getY() + 0.5, c.at.getZ() + 0.5);
        }
        f.hobbyNow = c.what;
        f.lastLeisureTick = f.tickCount;
        return true;
    }

    /** [laid418] A block of these works goes in here now, one of a batch (Laid): the hand at them goes round to it. The hand, or null. */
    @Nullable
    static VillageFolkEntity goesRound(ServerLevel level, UUID village, String works, BlockPos at) {
        Crew c = CREW.get(village + "/" + works);
        VillageFolkEntity f = c == null ? null : live(level, c.folk);
        if (f == null || c.at == null || !beside(f, c.at, REACH * 2)) return null;
        long now = level.getGameTime();
        c.workedAt = c.spotCalledAt = c.calledAt = now;
        c.round = new BlockPos(at.getX(), c.at.getY(), at.getZ());
        c.roundAt = now;
        c.changed = c.known = true;                                  // [idle418] a block gone in
        f.note(AssistantEntity.Deed.BLOCKS_BUILT, 1);
        return f;
    }

    /**
     * [laid418] About its job as somebody at work is, where a player can see it: round to the side the block is going in, or, between one
     * piece and the next, a knock at it now and then and a step along to another part of it. It stood on one spot with its arms folded.
     */
    private static boolean goingRound(VillageFolkEntity f, ServerLevel level, Crew c, boolean there) {
        long now = level.getGameTime();
        if (c.workedAt < c.sentAt || c.pieces == 0 || now - c.workedAt > 400L || !(there || beside(f, c.at, REACH * 2))) return false;
        if (instant || !Laid.watched(level, c.at)) return false;
        if (c.round == null || now - c.roundAt > 100L) {
            // Nothing going in just now: a turn about the job.
            c.round = c.at.offset(f.getRandom().nextInt(7) - 3, 0, f.getRandom().nextInt(7) - 3);
            c.roundAt = now;
        }
        if (!beside(f, c.round, 3)) {
            if (f.getNavigation().isDone() && now - c.roundAt < 60L) f.walkTo(c.round, 0.8D);
        } else {
            f.getNavigation().stop();
            if (now - c.workedAt > 20L) {
                f.getLookControl().setLookAt(c.round.getX() + 0.5, c.round.getY() + 0.6, c.round.getZ() + 0.5);
                if (f.getRandom().nextInt(6) == 0) f.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            }
        }
        return true;
    }

    /** [crews472] For the operator: every hand of the town's out at its works now, where it is sent, how far off it stands and what it has done there. */
    public static List<String> lines(ServerLevel level, UUID village) {
        List<String> out = new java.util.ArrayList<>();
        long now = level.getGameTime();
        for (Map.Entry<String, Crew> e : CREW.entrySet()) {
            if (!e.getKey().startsWith(village + "/") || !(live(level, e.getValue().folk) instanceof VillageFolkEntity f)) continue;
            Crew c = e.getValue();
            out.add(root(e.getKey().substring(e.getKey().indexOf('/') + 1)) + ": " + f.displayNameCap() + " at " + f.blockPosition().toShortString() + " for "
                + (c.at == null ? "nowhere yet" : c.at.toShortString() + " (" + Math.round(Math.sqrt(f.blockPosition().distSqr(c.at))) + " off"
                + (near(f, c.at, REACH) ? ", there" : beside(f, c.at, REACH * 2 + 2) ? ", beside" : "") + (c.unreach ? ", no way to it" : "") + ")")
                + ", sent " + (now - c.sentAt) + ", called " + (now - c.since) + " ago, turned " + c.turned + ", " + c.pieces + " done" + (c.pieces > 0 ? ", the last " + (now - c.workedAt) + " ago" : "")
                + (f.getNavigation().isDone() ? ", standing" : ", walking") + ": " + c.what);
        }
        java.util.Collections.sort(out);
        return out;
    }

    /** What this folk is doing for the town, or null. */
    @Nullable
    public static String doing(VillageFolkEntity f) {
        String key = ON.get(f.getUUID());
        Crew c = key == null ? null : CREW.get(key);
        return c == null || !busy(f) ? null : c.what;
    }

    // ------------------------------------------------------------------ who

    /** [harbour] The hand at these works now, if there is one (the docker with his cask on his shoulder). */
    @Nullable
    static VillageFolkEntity crewOf(ServerLevel level, Villages.Village v, String works) {
        Crew c = CREW.get(v.id() + "/" + works);
        return c == null ? null : live(level, c.folk);
    }

    @Nullable
    private static VillageFolkEntity live(ServerLevel level, UUID u) {
        return level.getEntity(u) instanceof VillageFolkEntity f && f.isAlive() ? f : null;
    }

    /** Free to be put on the town's work? */
    static boolean fit(VillageFolkEntity f, String works) {
        if (!f.isAlive() || f.isBaby() || f.isSleeping() || f.isHired() || f.getTarget() != null) return false;
        if (f.trip() != null || f.expedition() != null || Nether.away(f) || Drover.busy(f)) return false;
        if (Interviews.busy(f)) return false;                                   // [idle417] on a panel, or up for the post itself
        if (FriendVisits.away(f) || Visitors.is(f)) return false;               // [batchG] away at a friend's; or nobody's to call on
        if (f.talkPartner() != null || f.companionPlayer() != null || f.guidePlayer() != null) return false;
        if (!works.equals(OWN.get(f.getUUID())) && !essential(works) && Rising.leftAlone(f)) return false;   // [rise86] its day off
        if (Assemblies.attending(f) || Patrols.escorting(f)) return false;      // (or walking with the leader)
        if (LifeTick.gathered(f)) return false;                                  // [club477]
        if (FireBrigade.onIt(f) || Weather.sheltering(f)) return false;          // [wf] at a fire, or in out of a storm
        if (Sport.busy(f)) return false;                                         // [batchC] at a match, a contest, the butts, away
        if (Fleet.out(f) || Auctions.busy(f) || FishMarket.busy(f)) return false;   // [fleet] at sea, at the auction, at the fish market
        if (SeedRun.out(f) || f.afterGame()) return false;                       // [seed454] out for seed, or after game, in a town short of food
        if (Engineers.abroad(f)) return false;                                   // [redstone] at a machine, or sent to the gate's lever
        if (f.stationTask() == AssistantEntity.StationTask.GUARD && (Clock.night(f.level()) || f.onWatch()) && !works.endsWith("watch")) return false;
        // [minersdry] A miner whose way to the mine has just opened is back at the mine on its shift, not at the town's other works.
        if (!MINEWAY.equals(works) && f.onShift() && MineWay.justOpened(f)) return false;
        UUID id = f.ownerId();
        // [homes79] The town's builders are at its homes: called to nothing else, but to the ground for the next of them.
        if (HomeBuilders.is(f)) return works.contains(GroundCrew.WORKS) && (f.peekJob() == null || f.peekJob().type() != Job.Type.BUILD);
        if (TimberGang.is(f)) return false;                              // [gang112] nor one out for the homes' timber: the steps and the levelling wait on the logs, not the other way about
        return id == null || !Villages.holdsTheLead(id, f.getUUID(), f.level().getGameTime())
            || works.equals(OWN.get(f.getUUID()));                                // [0.381.0] at the ground of its own building
    }

    /** [homes79] Tests: may this folk be called to these works? */
    public static boolean fitForTests(VillageFolkEntity f, String works) {
        return fit(f, works);
    }

    /** Tests: the hand it would call for these works now, or null. */
    @Nullable
    public static VillageFolkEntity chooseForTests(ServerLevel level, Villages.Village v, String works, BlockPos at, long now) {
        return choose(level, v, works, at, null, now);
    }

    /** The hand the village can best spare for this work, near enough the spot; or null if it has none to spare. */
    @Nullable
    static VillageFolkEntity choose(ServerLevel level, Villages.Village v, String works, BlockPos at,
                                    @Nullable AssistantEntity.StationTask prefer, long now) {
        if (putOff(v.id(), works)) return null;
        int adults = 0, busy = 0;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (a.isBaby()) continue;
            adults++;
            if (a instanceof VillageFolkEntity f && ON.containsKey(f.getUUID()) && busy(f) && (least(works) || !onLeast(f))) {
                if (!streetsWork(works) && streetsWork(ON.get(f.getUUID()))) continue;   // [city9] the streets' hands are on top of the eighth
                if (!wall(works) && wall(ON.get(f.getUUID()))) continue;                 // [wall456] and the wall's
                busy++;
            }
        }
        int may = allowance(adults, busy, works);
        // [life28] Past the town's share of hands for its works, a hand with nothing at all to do (filling its time:
        // Busywork) is still a hand to spare, up to half the town: no folk stands idle while the town's work waits on a hand.
        boolean idleOnly = may == NONE_TO_SPARE;
        if (idleOnly && busy >= Math.max(1, adults / 2)) return null;
        java.util.Set<AssistantEntity.StationTask> over = null;
        if (may == IDLE_ONLY) {
            over = java.util.EnumSet.noneOf(AssistantEntity.StationTask.class);
            for (AssistantEntity.StationTask t : AssistantEntity.StationTask.values()) {
                if (Villages.overStaffed(v.id(), t)) over.add(t);
            }
        }
        double out = Math.sqrt(v.centre().distSqr(at));                       // [share103]
        boolean enough = trifle(works) && atTrifles(level, v.id()) >= Math.max(1, adults / FOLK_A_TRIFLER);
        RESTING.values().removeIf(until -> until <= now);
        boolean hungry = hungry(v.id(), works);                      // [growth5]
        boolean loads = !essential(works) && !MINEWAY.equals(works) && Couriers.neededAtRuns(level, v.id());   // [carry106]
        VillageFolkEntity best = null;
        double bestScore = -Double.MAX_VALUE;
        java.util.Map<String, Integer> passed = new java.util.TreeMap<>();   // [life28] why the idle hands were passed over (the log)
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (a instanceof VillageFolkEntity g && Busywork.spare(g)) {
                String why = !fit(g, works) ? "unfit" : ON.containsKey(g.getUUID()) && busy(g) ? "on other works"
                    : kept(level, v.id(), g, works, true, hungry, adults);
                if (!why.isEmpty()) passed.merge(why, 1, Integer::sum);
            }
            if (!(a instanceof VillageFolkEntity f) || !fit(f, works)
                || ON.containsKey(f.getUUID()) && busy(f) && (least(works) || !onLeast(f))) continue;
            boolean idleHand = Busywork.spare(f);                         // [life28] nothing at all to do just now
            if (RESTING.containsKey(f.getUUID()) && !idleHand) continue; // had its turn: somebody else's now (unless it stands idle)
            // [city9] The streets' hands, past the eighth, are never a post's holder (its stints would wait on the streets).
            if (streetsWork(works) && (f == Wheelwrights.holder(v.id()) || f == TownPlanner.holder(v.id()))) continue;
            if (idleOnly && !idleHand) continue;
            if (over != null && !spare(f, over) && !idleHand) continue;  // past the eighth: only a hand standing idle
            if (enough && !idleHand) continue;                           // [share103]
            if (!kept(level, v.id(), f, works, idleHand, hungry, adults).isEmpty()) continue;   // [folk80] left at its own trade
            AssistantEntity.StationTask trade = f.stationTask();
            if (trade == AssistantEntity.StationTask.HAUL && !essential(works) && !MINEWAY.equals(works) && (loads || Couriers.carrying(f))) continue;   // [carry106]
            double off = Math.sqrt(f.blockPosition().distSqr(at));
            if (tooFar(works, off, out, idleHand)) continue;                  // [share103]
            if (!MINEWAY.equals(works) && at.getY() - f.getY() > 24 && !f.level().canSeeSky(f.blockPosition())) continue;   // [share103] down the mine: its shift there
            double score = 0;
            if (prefer != null && trade == prefer) score += 60;
            if (MINEWAY.equals(works) && trade == AssistantEntity.StationTask.MINE) {
                if (MineWay.farSide(f)) continue;                        // [tp43] over the water at the mine: it cannot come over
                if (!f.level().canSeeSky(f.blockPosition()) && at.getY() - f.getY() > 24) continue;   // [way86] down an old working, a day's climb from it
                score += 80;                                             // [tp43] the miners build their own way out
                if (MineWay.cutOff(v.id())) score += 100;                // [way85] before any carrier called off its round, half the town away
            }
            if (f.workZone() == null && trade != AssistantEntity.StationTask.HAUL
                && trade != AssistantEntity.StationTask.STORE && trade != AssistantEntity.StationTask.GUARD) score += 40;   // between grounds
            switch (trade) {
                case NONE -> score += 50;
                case HAUL -> score += 35;
                case STORE -> score += 30;
                case GUARD -> score += works.endsWith("watch") ? 50 : -60;
                case SCOUT -> score -= 40;
                case CAVE -> score -= 40;                // [caves] its day is down the caves
                case FERRY -> score -= 40;               // [transport] its day is at the ferry
                case GOLEMS -> score += works.equals("golem") ? 40 : -20;   // [golems] the town's golem is its work
                case FIREWORKS -> score -= 15;           // [fireworks] its day is at the powder hut
                case CARTOGRAPHER -> score -= Cartographers.surveying(f) ? 60 : 15;   // [cartographer] out with its sheets, or at its table
                case EMERALD -> score -= 40;             // [emerald] its day is on the road to the villagers
                case DIVER -> score -= 40;               // [diver] its day is in the water (and it watches it)
                case NETHER -> score -= 60;              // [nether] its day is through the gateway, or resting from it
                case REDSTONE -> score -= 20;            // [redstone] its day is at the machines, and its one hand
                case HEAL -> score -= 40;                // [roles-a] its day is at the infirmary and the bedsides
                default -> { if (trade.isCraft()) score -= 10; }
            }
            if (f.workedOut()) score += 25;                              // nothing to work at in its own trade
            if (trade == AssistantEntity.StationTask.WOOD && Villages.timberShort(v.id())) score -= 40;   // [timber78] others first
            if (idleHand && (trade != AssistantEntity.StationTask.GUARD || works.endsWith("watch"))) score += 45;   // [life28] stood idle: the first to call ([watch87] a guard stood at its post is not idle)
            if (HomeBuilders.is(f)) score += 150;                        // [homes79] a builder digs its own footings
            score += Hospitality.townWorkLean(f, works);                 // [dining] the baker to the ovens; the floor kept at its post
            score += Sexton.lean(f, works);                              // [roles-a] the sexton to the graves and the chapel's candles
            score += Lamplighter.lean(f, works);                         // [roles-a] a quarter's warden to the street lamps
            score += Windmill.lean(f, works);                            // [roles-c] the miller to the mill
            if (!f.missingEssentials().isEmpty()) score += 20;            // short of its kit: its trade is idle anyway
            score -= off / 4.0 + Math.max(0.0, off - 96.0) / 4.0;        // [share103] (and the far side of the parish, twice over)
            if (score > bestScore) { bestScore = score; best = f; }
        }
        if (best == null && (essential(works) || wall(works)) && now - WHY_AT.getOrDefault(v.id(), -6000L) >= 1200L) {
            // [plain86] Why nobody at all, for the works everything waits on (the log, once a minute a town).
            WHY_AT.put(v.id(), now);
            java.util.Map<String, Integer> why = new java.util.TreeMap<>();
            for (AssistantEntity a : Villages.folkOf(v.id())) {
                if (!(a instanceof VillageFolkEntity f) || f.isBaby()) continue;
                String w = !fit(f, works) ? f.isSleeping() ? "asleep" : HomeBuilders.is(f) ? "a builder" : TimberGang.is(f) ? "out for timber" : f.talkPartner() != null ? "talking" : Assemblies.attending(f) ? "assembly"
                        : f.isHired() ? "hired" : f.trip() != null || f.expedition() != null ? "away" : Sport.busy(f) ? "sport" : f.stationTask() == AssistantEntity.StationTask.GUARD ? "watch" : "unfit"
                    : ON.containsKey(f.getUUID()) && busy(f) ? "at the town's work" : RESTING.containsKey(f.getUUID()) && !Busywork.spare(f) ? "had its turn"
                    : kept(level, v.id(), f, works, Busywork.spare(f), hungry, adults);
                why.merge(w.isEmpty() ? "could have come" : w, 1, Integer::sum);
            }
            LOG_LIFE.info("[MCA-TOWNJOBS] {}: nobody for {} (may {}, busy {} of {}): {}", Villages.name(v.id()), works, may, busy, adults, why);
        }
        if (best == null && !passed.isEmpty()) LOG_LIFE.info("[MCA-TOWNJOBS] {}: {} found no hand; idle hands passed over: {} (may {}, busy {} of {})",
            Villages.name(v.id()), works, passed, may, busy, adults);
        return best;
    }

    /** [plain86] When each town's log last said why nobody could be called. */
    private static final Map<UUID, Long> WHY_AT = new java.util.concurrent.ConcurrentHashMap<>();

    /** [growth5] The trades that put food in the stores. */
    static boolean feeds(AssistantEntity.StationTask t) {
        return t == AssistantEntity.StationTask.FARM || t == AssistantEntity.StationTask.FISH
            || t == AssistantEntity.StationTask.HUNT || t == AssistantEntity.StationTask.RANCH;
    }

    /**
     * A hand standing idle that its trade can spare: nothing done at its trade a while, and either a
     * trade with more hands than the village's shape wants of it (its goods piling up in the stores
     * as often as not), or none to work at it with (its kit still to come). Never a craft's one hand,
     * a courier or the storekeeper (the storehouse's staff), nor the watch.
     */
    static boolean spare(VillageFolkEntity f, java.util.Set<AssistantEntity.StationTask> over) {
        AssistantEntity.StationTask trade = f.stationTask();
        if (trade == AssistantEntity.StationTask.HAUL || trade == AssistantEntity.StationTask.STORE
            || trade == AssistantEntity.StationTask.GUARD || trade.isCraft()) return false;
        if (!f.workedOut()) return false;
        return trade == AssistantEntity.StationTask.NONE || !f.missingEssentials().isEmpty() || over.contains(trade);
    }

    /** [tidy] The tidy crew's works (Tidy): called only with an eyesore waiting, it may have the one hand past the eighth
     *  (a town of forty had its works' hands all at the streets and beds, and a dropped torch lay four days). */
    static final String TIDY = "tidy";

    /** The works a village has done even while it is young: its beds made up, room in its stores. */
    /** What a town of so many grown folk, so many already at its works, may call for these works: nobody, a hand
     *  standing idle in a trade with hands to spare only, or any hand. */
    public static final int NONE_TO_SPARE = 0, IDLE_ONLY = 1, ANY = 2;

    /** [tp43] The bridge on the way to a mine cut off by water (MineWay). */
    static final String MINEWAY = "mineway";

    public static int allowance(int adults, int busy, String works) {
        if (adults < SETTLED && !essential(works) && !paid(works) && !MINEWAY.equals(works)) return NONE_TO_SPARE;   // [tp43] (the mine's bridge: its miners wait on it)   // a young village: its trades first
        // Never more than one hand in eight — unless hands are standing idle in trades with more
        // hands than they want (or short of their kit): then up to one in four, and the hands past
        // the eighth only from those. The hundred had sixty standing about while its works waited,
        // its one hand in eight (ten or eleven) already at them.
        int cap = Math.max(1, adults / 8);
        // The beds made up and room in the stores may have one hand past the eighth: a town of eight had
        // one hand, always at the levelling on its hillside, and five houses stood a week with twelve beds
        // unmade and no child born for want of one.
        boolean extra = (essential(works) || works.equals(TIDY)) && busy < cap + 1;   // [tidy] the crew is never starved of its one hand
        // [city9] Nor the streets: a town of ninety had its hands all at its signs, beds and gardens, and four days on not a
        // yard of street laid. The paving's hand and the doors' ways' are on top of the eighth (and not counted against the
        // other works'), so the roads, the beds and the rest keep theirs.
        if (streetsWork(works) && busy < cap + 2) extra = true;
        // [house34b] Nor a row's finishing: the town's other works kept the eighth's hands for days while its new terraces
        // stood half in cobble and timber; their one hand is on top of the eighth, as the streets' are.
        // (A city's eighth and the streets' two are always out at something: up to a third of the town, then.)
        if (TerraceRows.ROWS_WORK.equals(works) && busy < Math.max(cap + 2, adults / 3)) extra = true;
        // [vision27] Nor a paid order (a player's commission, a household's own house): it was quoted a time and paid for,
        // and a villa ordered and paid for in a town of sixty sat all day at "waiting for a hand the town can spare",
        // its one hand in eight always taken by the town's beds, signs and gardens first.
        if (paid(works) && busy < Math.max(cap + 2, adults / 2)) extra = true;
        // [tp43] Nor the bridge on the way to the mine: the mine waits on it, its miners kept off it meanwhile.
        // [wall456] Nor the wall: its crews are on top of the eighth, up to a third of the town at all its works together.
        if (wall(works) && busy < Math.max(cap + 1, adults / 3)) extra = true;
        if (MINEWAY.equals(works) && busy < Math.max(cap + 3, adults / 2)) extra = true;   // [way85] (a dozen miners at home for want of the one)
        // [ground3] Nor the town's plain: a party of settlers all set to levelling their ground before they build (a third
        // of the grown folk, TownPlain.hands).
        if (works.startsWith(TownPlain.WORKS + "/") && busy < Math.max(cap + 2, adults / 3 + 1)) extra = true;
        // [homes79] Nor the ground for a building, whoever else is out at the plain and the streets: a house's lot waited "for a
        // hand" two and three hours at a time with half its town in tents.
        // [0.383.0] (A big plot's second hand and the ones after it only up to a third of the town.)
        if (works.startsWith(GroundCrew.WORKS) && busy < (GroundCrew.mateWorks(works) ? Math.max(cap + 2, adults / 3) : Math.max(cap + 3, adults / 2))) extra = true;
        if (busy < cap || extra) return ANY;
        return busy >= Math.max(1, adults / 4) ? NONE_TO_SPARE : IDLE_ONLY;
    }

    /** [vision27] Works somebody has paid for and been promised a time for: a commission (BuildOrders), a household's house. */
    static boolean paid(String works) {
        return works != null && (works.startsWith("commission") || works.equals("homebuild"));
    }

    static boolean essential(String works) {
        return works.equals("beds") || works.equals("stores") || works.equals("tents")               // [slope422] a roof over a bed, as a bed is
            || works.startsWith(GroundCrew.WORKS)                        // [convert] a plot waits on it
            || works.startsWith(TownPlain.WORKS + "/")                   // [ground3] the town's plain: everything waits on it
            || works.equals(Restore.DOWN_ROOMS)                          // [down468] what was given up, in the way of somebody's bed
            || works.equals("rebuild");                                  // [disasters] what a fire burnt put back
    }

    private static UUID owner(VillageFolkEntity f) {
        return UUID.nameUUIDFromBytes(("mca-townjob-" + f.getUUID()).getBytes());
    }

    /** Out beyond the town (the road's head): the ground round the hand kept awake as it goes. */
    private static void keepAwake(ServerLevel level, VillageFolkEntity f, Crew c) {
        UUID id = f.ownerId();
        Villages.Village v = id == null ? null : Villages.get(id);
        BlockPos here = f.blockPosition();
        boolean out = v != null && Math.max(Math.abs(here.getX() - v.centre().getX()), Math.abs(here.getZ() - v.centre().getZ()))
            > Villages.townReach(id) + 16;
        if (!out) {
            release(level, f, c);
            return;
        }
        if (c.window != null && c.window.distSqr(here) < 16 * 16) return;
        if (c.window != null) com.jrpetty.mcassistant.ChunkLoad.setLoaded(level, owner(f), c.window, 1, false);
        com.jrpetty.mcassistant.ChunkLoad.setLoaded(level, owner(f), here, 1, true);
        c.window = here.immutable();
    }

    /** Hands whose turn ended out beyond the town, on their way home: the ground round each kept
     *  awake till it is back. The ground used to be let go where the turn ended, and a farmer sent
     *  to level a road's end stood frozen a hundred blocks out for the rest of the game. */
    private static final Map<UUID, Crew> HOMEWARD = new ConcurrentHashMap<>();

    private static void sendHome(ServerLevel level, VillageFolkEntity f, Crew c) {
        if (c.window == null) return;                 // never left the town: nothing kept awake
        c.calledAt = level.getGameTime();
        HOMEWARD.put(f.getUUID(), c);
    }

    /** From the folk's tick: on its way home from the town's work, out beyond the town. */
    private static boolean homeward(ServerLevel level, VillageFolkEntity f) {
        Crew c = HOMEWARD.get(f.getUUID());
        if (c == null) return false;
        UUID id = f.ownerId();
        Villages.Village v = id == null ? null : Villages.get(id);
        if (v == null || level.getGameTime() - c.calledAt > 12000L) {
            release(level, f, c);
            HOMEWARD.remove(f.getUUID());
            return false;
        }
        keepAwake(level, f, c);                       // the window goes with it, and is let go at home
        if (c.window == null) {
            HOMEWARD.remove(f.getUUID());
            return false;
        }
        if (f.getNavigation().isDone() || f.tickCount - c.walkTick > 60) {
            f.walkTo(v.centre(), 1.0D);
            c.walkTick = f.tickCount;
        }
        f.brain("on the way home from the town's work");
        return true;
    }

    private static void release(ServerLevel level, VillageFolkEntity f, Crew c) {
        if (c.window != null) com.jrpetty.mcassistant.ChunkLoad.setLoaded(level, owner(f), c.window, 1, false);
        c.window = null;
    }

    /** [share103] How near a spot a hand must be before it looks for another side to come at it from (blocks). */
    private static final int CLOSE_BY = 48;

    /** [vision27] Where to walk for a spot: the spot; after a minute not there, its near side (the foot of its bank, the
     *  nearer end of a wall), from where it can reach. */
    private static BlockPos approach(VillageFolkEntity f, Crew c, BlockPos at, long now) {
        if (!c.unreach && now - c.sentAt <= 1200L) return at;
        double dx = f.getX() - at.getX(), dz = f.getZ() - at.getZ(), d = Math.sqrt(dx * dx + dz * dz);
        if (d <= REACH * 2) return at;
        // [share103] Its near side is a thing to try from close by: from across the parish it is the roads that get it there (a hand three
        // hundred blocks off stood a minute and a half on the bank, asked for a way to a place in the middle of a hill). And if that is no
        // good either (the near side of a field by a lake is the lake), straight for it again, turn about.
        if (d > CLOSE_BY || (now / 240L) % 2 == 0) return at;
        return at.offset((int) Math.round(dx / d * REACH * 1.5), 0, (int) Math.round(dz / d * REACH * 1.5));
    }

    /** [vision27] Its way laid straight for the spot does not get there (no way at all, or one that stops short). */
    private static void noteWay(VillageFolkEntity f, Crew c, BlockPos at) {
        if (c.unreach || !beside(f, at, CLOSE_BY)) return;                      // [share103]
        net.minecraft.world.level.pathfinder.Path way = f.getNavigation().getPath();
        if (way == null) {
            if (f.getNavigation().isDone() && !near(f, at, REACH)) c.unreach = true;
            return;
        }
        net.minecraft.core.BlockPos end = way.getTarget();
        if (!way.canReach() && end != null && end.distSqr(at) < 4.0) c.unreach = true;   // its own straight way, not a road's leg
    }

    private static boolean near(VillageFolkEntity f, BlockPos at, int reach) {
        return beside(f, at, reach) && Math.abs(f.getY() - at.getY()) <= 5;
    }

    /** Within {@code reach} of it over the ground, however high or low. */
    private static boolean beside(VillageFolkEntity f, BlockPos at, int reach) {
        double dx = f.getX() - (at.getX() + 0.5), dz = f.getZ() - (at.getZ() + 0.5);
        return dx * dx + dz * dz <= (double) reach * reach;
    }
}
