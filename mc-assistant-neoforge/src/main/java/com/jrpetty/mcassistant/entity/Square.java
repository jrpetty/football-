package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [square6] Is anything on in the square? A town's heart is busy when there is a reason to be there (the market open on
 * market day, a gathering of the town's under way, the alarm rung) and otherwise is a place folk cross on the way to
 * somewhere else.
 *
 * <p>A grown town of thirty, counted every twenty seconds through an ordinary Tuesday, had two folk in five standing
 * within twelve blocks of its heart on average, and two in three at one in the afternoon: everybody's break ended where
 * its lunch was had (the stores, by the heart), a folk with nothing better to do walked to the heart and wandered within
 * a few steps of it (the old fallback of the evening and the break: "together at the heart"), the pastimes looked for
 * their spot round about where the folk stood (the heart again) or walked it to the well on the square, the seats a
 * break sat on were the square's benches, and the whole town walked over for the morning assembly at dawn. Now:
 * <ul>
 * <li>With something on ({@link #eventWhy}), the square is where folk go, as before.</li>
 * <li>With nothing on, a folk standing about in the square with nothing of its own to do there moves on
 *     ({@link #elsewhere}): home, mostly; its own ground, by day; a friend's door, the park, the tavern or the café when
 *     open, a walk out along a street, the edge of the woods. Weighed by who it is (the sociable go visiting, the shy go
 *     home, the easygoing to the park, the hardworking back to their ground) and the hour (evenings, home). A few may
 *     stand about a little at a time ({@link #CAP}); nobody for long ({@link #LINGER}).</li>
 * <li>Folk with no home yet go to their own bed, or their ground, or the camp at the edge of town: never the square.</li>
 * </ul>
 */
public final class Square {

    private Square() {}

    /** How near the heart counts as the square, for this (blocks, flat). */
    public static final int NEAR = 12;
    /** How many may stand about in the square at once with nothing on. */
    public static final int CAP = 3;
    /** How long one may stand about in the square with nothing on before it moves on (ticks). */
    public static final int LINGER = 400;

    /** Flat distance (the larger of the two) from the heart, within so many blocks. */
    public static boolean within(BlockPos p, BlockPos heart, int blocks) {
        return Math.max(Math.abs(p.getX() - heart.getX()), Math.abs(p.getZ() - heart.getZ())) <= blocks;
    }

    /** Is this folk in its town's square? */
    public static boolean in(VillageFolkEntity f) {
        BlockPos heart = f.villageCentre();
        return heart != null && within(f.blockPosition(), heart, NEAR);
    }

    /** Is the market open today, now (market day, market hours)? */
    public static boolean marketOpen(ServerLevel level, UUID village) {
        long dt = level.getDayTime(), t = dt % 24000L;
        return Market.marketDay(village, dt / 24000L) && t >= Buskers.MARKET_FROM && t < Buskers.MARKET_TO;
    }

    /** Somewhere before one of the market place's stalls, the market open today, now; null when it is not (or there is none). */
    @Nullable
    public static BlockPos marketSpot(ServerLevel level, VillageFolkEntity f) {
        UUID id = f.ownerId();
        if (id == null || !marketOpen(level, id)) return null;
        List<MarketPlace.Stall> stalls = MarketPlace.stalls(id);
        if (stalls.isEmpty()) return null;
        MarketPlace.Stall st = stalls.get(f.getRandom().nextInt(stalls.size()));
        BlockPos front = st.counter().relative(st.front());
        return f.getRandom().nextBoolean() ? front : front.relative(st.front().getClockWise(), f.getRandom().nextBoolean() ? 1 : -1);
    }

    /** What is on in the square just now, in a few words, or null when nothing is. */
    @Nullable
    public static String eventWhy(ServerLevel level, UUID village) {
        if (Raids.underAlarm(village)) return "the alarm";
        String now = Assemblies.now(village);
        if (now != null) return now;
        if (marketOpen(level, village) && MarketPlace.site(village) == null) return "market day";   // (a market place of its own: there)
        if (Crier.reading(village)) return "the crier";
        if (Villages.builtAt(village, "chapel") == null && RestDay.serviceNow(village, level.getDayTime())) return "the Sunday service";   // [pews430] (they were sent off out of it, one after another)
        if (camping(level, village)) return "the founders' camp";
        return null;
    }

    /** Is anything on in the square just now? */
    public static boolean eventOn(ServerLevel level, @Nullable UUID village) {
        return village != null && eventWhy(level, village) != null;
    }

    // ------------------------------------------------------------------ who is standing about

    /** Folk standing about the square with nothing on, by town, counted every few seconds. */
    private static final Map<UUID, long[]> LOITER = new ConcurrentHashMap<>();
    /** Since when each folk has stood about the square with nothing on (its own tick count). */
    private static final Map<UUID, Integer> STANDING = new ConcurrentHashMap<>();
    /** Each folk's place to be instead, while it holds: {pos, until (game time)}. */
    /** [square450] Where each was standing when it was last sent off. */
    private static final Map<UUID, BlockPos> SENT_FROM = new ConcurrentHashMap<>();
    private static final Map<UUID, long[]> ELSEWHERE = new ConcurrentHashMap<>();

    public static void resetForTests() {
        LOITER.clear();
        LATE.clear();
        STANDING.clear();
        ELSEWHERE.clear();
        SENT_FROM.clear();
    }

    /** Is this folk standing about here with nothing of its own to do here (its legs still, no job, no work at hand)? */
    static boolean standingAbout(VillageFolkEntity f) {
        if (f.isBaby() || f.isSleeping() || f.isPassenger() || !f.isAlive()) return false;
        if (f.peekJob() != null || Busywork.working(f) || FolkAction.now(f).work()) return false;
        if (Assemblies.attending(f) || TownJobs.busy(f) || JobSeekers.busy(f) || Health.laidUp(f)) return false;
        if (f.stationTask() == AssistantEntity.StationTask.GUARD && f.onShift()) return false;
        return f.getNavigation().isDone();
    }

    /** How many stand about in this town's square just now (counted at most once a second). */
    public static int loiterers(ServerLevel level, UUID village) {
        long now = level.getGameTime();
        long[] c = LOITER.get(village);
        if (c != null && now - c[0] < 20) return (int) c[1];
        Villages.Village v = Villages.get(village);
        int n = 0;
        if (v != null) {
            for (AssistantEntity a : Villages.folkOf(village)) {
                if (a instanceof VillageFolkEntity f && f.level() == level && within(f.blockPosition(), v.centre(), NEAR) && standingAbout(f)) n++;
            }
        }
        LOITER.put(village, new long[]{ now, n });
        return n;
    }

    /**
     * Should this folk, about to fill a spare minute here, go elsewhere first? In the square with nothing on, and either
     * the square has its few already or it has stood about here long enough.
     */
    public static boolean moveOn(VillageFolkEntity f, ServerLevel level) {
        UUID id = f.ownerId();
        if (id == null || !in(f) || eventOn(level, id)) return false;
        if (worksHere(f)) return false;
        Integer since = STANDING.get(f.getUUID());
        return loiterers(level, id) > CAP || since != null && f.tickCount - since >= LINGER / 2 || f.getRandom().nextInt(3) != 0;
    }

    /** Is its own work in the square (the stores' smelter at the heart's furnace, a trade with no ground but the heart)? */
    static boolean worksHere(VillageFolkEntity f) {
        WorkZone z = f.workZone();
        BlockPos heart = f.villageCentre();
        return z != null && heart != null && within(z.center(), heart, NEAR) && f.onShift() && f.offWorkWhy().isEmpty();
    }

    /**
     * From the folk's tick, every couple of seconds: one stood about in the square with nothing on for {@link #LINGER},
     * or one too many there, walks off to somewhere of its own. True when it was sent.
     */
    public static boolean tick(VillageFolkEntity f) {
        if ((f.tickCount + f.getId()) % 40 != 0 || !(f.level() instanceof ServerLevel level)) return false;
        UUID id = f.ownerId();
        if (id == null || f.isShowcase() || f.isNoAi()) return false;
        if (!in(f) || !standingAbout(f) || eventOn(level, id) || worksHere(f)) {
            STANDING.remove(f.getUUID());
            return false;
        }
        long t = level.getDayTime() % 24000L;
        if (t >= f.bedtimeTick() && f.bedPos() != null && within(f.bedPos(), f.villageCentre(), NEAR)) return false;   // its bed is at the camp: bedtime
        int since = STANDING.computeIfAbsent(f.getUUID(), k -> f.tickCount);
        boolean crowded = loiterers(level, id) > CAP;
        if (f.tickCount - since < (crowded ? LINGER / 4 : LINGER)) return false;
        // [social] An outing first, if it fancies one (Outings): a bench with a friend, a stroll down the streets, a drink, a
        // bite; seen through from its socialising, which carries an outing under way before anything else.
        if (Outings.fromSquare(level, f)) {
            STANDING.remove(f.getUUID());
            Busywork.end(f);
            if (Seats.sitting(f)) Seats.stand(f, null);
            return true;
        }
        // [square450] Sent off before and still standing where it was: there is no way to that place. Somewhere else this time. (The place was
        // kept for a minute and a half, and it was sent to it over and over without moving a step.)
        BlockPos from = SENT_FROM.get(f.getUUID());
        if (from != null && from.distSqr(f.blockPosition()) <= 4 * 4) ELSEWHERE.remove(f.getUUID());
        BlockPos to = elsewhere(level, f);
        if (to == null) return false;
        STANDING.remove(f.getUUID());
        Busywork.end(f);
        if (Seats.sitting(f)) Seats.stand(f, null);
        f.walkTo(to, 0.7D);
        for (int i = 0; i < 2 && f.getNavigation().isDone(); i++) {           // not a step of a way there: another place, now
            ELSEWHERE.remove(f.getUUID());
            to = elsewhere(level, f);
            if (to == null) break;
            f.walkTo(to, 0.7D);
        }
        SENT_FROM.put(f.getUUID(), f.blockPosition());
        f.brain("off out of the square: nothing on");
        return true;
    }

    /**
     * [camp419] The founders of an evening, before there is a house to go home to: the square is their camp, their beds and their fire are in
     * it, and there is nowhere else. (A third of them were sent off up the hill in the dark, one after another, for standing about by their beds.)
     */
    static boolean camping(ServerLevel level, UUID village) {
        return level.getDayTime() % 24000L >= 11500L && !housed(village);
    }

    /** [camp419] Is there a founders' camp with its fire lit, looked at every ten seconds: {game time, 1 or 0}. */
    private static final Map<UUID, long[]> LATE = new ConcurrentHashMap<>();

    /**
     * [camp419] The founders sit up an hour longer round their fire: home from the fields at a quarter to eight and in bed by eight, there was
     * never more than one or two of the sixty by it.
     */
    static boolean upLate(net.minecraft.world.level.Level at, @Nullable UUID village) {
        if (village == null || !(at instanceof ServerLevel level)) return false;
        long now = level.getGameTime();
        long[] was = LATE.get(village);
        if (was == null || now - was[0] >= 200L || now < was[0]) {
            was = new long[] { now, !housed(village) && Tents.fire(level, village) != null ? 1L : 0L };
            LATE.put(village, was);
        }
        return was[1] == 1L;
    }

    /** Has this town houses of its own yet (its first families in, or a house standing)? The founders' camp is the camp till then. */
    public static boolean housed(UUID village) {
        if (!Homes.homes(village).isEmpty()) return true;
        for (Ledger.Building b : Ledger.buildings(village)) {
            String s = b.structure();
            if (s.startsWith("house") || s.startsWith("terrace") || s.startsWith("flats") || s.equals("manor")) return true;
        }
        return false;
    }

    /**
     * [square6] Where newcomers to a town with houses pitch their bedding: at the edge of town where they came in (the
     * first of them still standing out there), else out past the ring street on the side the plan grows least, never on
     * the square. Null: nowhere found (their bedding goes into the stores, as before).
     */
    @Nullable
    static BlockPos campEdge(ServerLevel level, Villages.Village v, List<VillageFolkEntity> party) {
        BlockPos heart = v.centre();
        for (VillageFolkEntity f : party) {
            if (!within(f.blockPosition(), heart, TownPlan.RING + TownPlan.STREET)) return f.blockPosition();
        }
        int out = Villages.townReach(v.id()) + 6;
        RandomSource r = level.getRandom();
        for (int side = 0; side < 4; side++) {
            BlockPos aim = heart.offset(side == 0 ? out : side == 1 ? -out : 0, 0, side == 2 ? out : side == 3 ? -out : 0);
            BlockPos at = groundNear(level, aim, heart, r);
            if (at != null) return at;
        }
        return null;
    }

    // ------------------------------------------------------------------ somewhere else

    /** Where this folk would rather be than standing about the square: kept for a while once chosen. Null: nowhere found. */
    @Nullable
    public static BlockPos elsewhere(ServerLevel level, VillageFolkEntity f) {
        long now = level.getGameTime();
        long[] kept = ELSEWHERE.get(f.getUUID());
        if (kept != null && now < kept[1]) {
            BlockPos p = BlockPos.of(kept[0]);
            boolean market = MarketPlace.within(f.ownerId(), p);
            if ((f.villageCentre() == null || !within(p, f.villageCentre(), NEAR)) && (!market || marketOpen(level, f.ownerId()))) return p;
        }
        BlockPos to = choose(level, f);
        if (to != null) ELSEWHERE.put(f.getUUID(), new long[]{ to.asLong(), now + 1000 + f.getRandom().nextInt(1000) });
        return to;
    }

    /** One place to be, weighed by who it is and the hour; ground to stand on near it, off the square. */
    @Nullable
    static BlockPos choose(ServerLevel level, VillageFolkEntity f) {
        UUID id = f.ownerId();
        BlockPos heart = f.villageCentre();
        if (id == null || heart == null) return null;
        RandomSource r = f.getRandom();
        long t = level.getDayTime() % 24000L;
        boolean evening = t >= 12000L;
        Social.Life life = f.life();
        // At work with its own ground off the square: back to it, nowhere else.
        WorkZone own = f.workZone();
        if (own != null && !evening && f.onShift() && f.offWorkWhy().isEmpty() && !within(own.center(), heart, NEAR)) {
            BlockPos g = groundNear(level, own.center(), heart, r);
            if (g != null) return g;
        }
        List<BlockPos> spots = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        BlockPos home = Homes.homeOf(f);
        BlockPos bed = f.bedPos();
        if (home != null) add(spots, weights, home, evening ? 60 : 35 + (life.has(Social.Trait.SHY) ? 20 : 0));
        else if (bed != null && !within(bed, heart, NEAR)) add(spots, weights, bed, 40);   // its tent, its camp spot
        WorkZone z = f.workZone();
        if (z != null && !evening && !within(z.center(), heart, NEAR))
            add(spots, weights, z.center(), 20 + (life.has(Social.Trait.HARDWORKING) ? 25 : 0) + (home == null ? 25 : 0));
        if (life.has(Social.Trait.SOCIABLE) || r.nextInt(3) == 0) {
            UUID fid = life.bestFriend();
            if (fid != null && level.getEntity(fid) instanceof VillageFolkEntity o) {
                BlockPos theirs = Homes.homeOf(o);
                if (theirs != null) add(spots, weights, theirs, life.has(Social.Trait.SOCIABLE) ? 20 : 8);
            }
        }
        BlockPos market = MarketPlace.middle(id);
        if (market != null && marketOpen(level, id) && !evening) add(spots, weights, market, 50 + (life.has(Social.Trait.CURIOUS) ? 15 : 0));   // a look round the stalls
        BlockPos game = SportVenues.touchline(level, id, r);           // [sports6] a match, a game on the court, a kickabout: to watch
        if (game != null) add(spots, weights, game, 30 + (life.has(Social.Trait.SOCIABLE) ? 15 : 0) + (evening ? 0 : 10));
        BlockPos park = Park.strollSpot(f);
        if (park != null) add(spots, weights, park, 10 + (life.has(Social.Trait.EASYGOING) ? 15 : 0));
        // [social] A seat of the town's to sit on a while: beside a friend sat out on one, a bench, a picnic table, a café chair
        // outside the café when it is open (Outings: gone to, sat on and talked from as an outing of its own).
        Outings.SeatOut seat = Outings.seatOut(level, f);
        if (seat != null) add(spots, weights, seat.at(), (seat.friend() != null ? 30 : 12) + (life.has(Social.Trait.SOCIABLE) ? 10 : 0) + (f.isOld() ? 10 : 0));
        for (ServiceRole role : new ServiceRole[]{ ServiceRole.TAVERN, ServiceRole.CAFE }) {
            if (!role.hours.isOpen(t)) continue;
            for (String s : role.structures) {
                Ledger.Building b = Villages.builtStructure(id, s);
                if (b != null) { add(spots, weights, b.anchor(), life.has(Social.Trait.SOCIABLE) ? 15 : 6); break; }
            }
        }
        // A walk out along a street (off the square, past the ring), or to the edge of the woods by day.
        int out = TownPlan.RING + 2 + r.nextInt(12);
        int along = r.nextInt(2 * out + 1) - out;
        int side = r.nextInt(4);
        int sx = side == 0 ? out : side == 1 ? -out : along, sz = side == 2 ? out : side == 3 ? -out : along;
        add(spots, weights, heart.offset(sx, 0, sz), 10 + (life.has(Social.Trait.CURIOUS) ? 10 : 0));
        if (!evening) {
            int edge = Villages.townReach(id) + 4;
            add(spots, weights, heart.offset(side < 2 ? (side == 0 ? edge : -edge) : along, 0, side >= 2 ? (side == 2 ? edge : -edge) : along), 4);
        }
        // Pick, and find ground near it; a few goes.
        for (int tries = 0; tries < 4 && !spots.isEmpty(); tries++) {
            int total = 0;
            for (int w : weights) total += w;
            int roll = r.nextInt(Math.max(1, total)), k = 0;
            for (; k < weights.size() - 1; k++) { roll -= weights.get(k); if (roll < 0) break; }
            BlockPos aim = spots.remove(k);
            weights.remove(k);
            if (seat != null && aim == seat.at() && !Outings.sitOut(level, f, seat)) continue;   // [social] taken since: another place
            BlockPos ground = groundNear(level, aim, heart, r);
            if (ground != null) return ground;
        }
        return null;
    }

    private static void add(List<BlockPos> spots, List<Integer> weights, BlockPos p, int w) {
        if (w <= 0) return;
        spots.add(p);
        weights.add(w);
    }

    /** Somewhere to stand by this spot (dry, room for a folk), off the square; null if none near. */
    @Nullable
    static BlockPos groundNear(ServerLevel level, BlockPos aim, BlockPos heart, RandomSource r) {
        for (int i = 0; i < 8; i++) {
            int x = aim.getX() + (i == 0 ? 0 : r.nextInt(7) - 3), z = aim.getZ() + (i == 0 ? 0 : r.nextInt(7) - 3);
            if (!Arrived.here(level, x >> 4, z >> 4)) continue;
            BlockPos at = Land.surface(level, x, z);
            if (at == null || within(at, heart, NEAR)) continue;
            if (!level.getFluidState(at).isEmpty() || !level.getFluidState(at.below()).isEmpty()) continue;
            if (!level.getBlockState(at).canBeReplaced() || !level.getBlockState(at.above()).isAir()) continue;
            return at;
        }
        return null;
    }
}
