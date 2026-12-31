package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [homes79] The town's builders. While a sixth of a town or more sleeps in tents (Villages.homesFirst) it sets a hand to
 * building for each crew it may have, and that is their work until everybody is housed: the homes and the age's buildings
 * first, their own trade only while there is nothing they can raise.
 *
 * <p>A building used to be taken up by whoever stood idle within forty blocks of the heart. In the working day that is nobody
 * (they are at their fields and in the woods), so a town of thirty-one with sixteen in tents built at dawn and at dusk, and
 * its houses, seventy blocks out, were not gone back to by the hand that had left them until it happened by the heart again:
 * four houses in eleven days, with four hundred and sixty-nine logs and seven hundred and eighteen stone lying in the stores.
 */
public final class HomeBuilders {
    private HomeBuilders() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** Town -> its builders just now, and the tick each was set to it. */
    private static final Map<UUID, Map<UUID, Long>> ON = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LOOKED = new ConcurrentHashMap<>();
    /** How often a town looks to its builders. */
    static final long LOOK = 100L;
    /** A town smaller than this has no hand to set aside: whoever is free builds, as ever. */
    static final int LEAST_FOLK = 12;

    /** [0.381.0] Each builder, and when it was last at hand for a building (its shift, no break, no errand). */
    private static final Map<UUID, Long> ANSWERED = new ConcurrentHashMap<>();
    /** [0.381.0] A hand let go because it was not at hand, and till when it is not asked again. */
    private static final Map<UUID, Long> PASSED_OVER = new ConcurrentHashMap<>();
    /** [0.381.0] A builder not at hand this long in the working day gives its place to another. */
    static final long ABSENT = 1200L;
    /** [0.381.0] And is not asked again for half a day. */
    static final long PASS_OVER = 12000L;

    /** [0.381.0] This builder is at hand: it looks to the town's buildings now. */
    static void answers(UUID village, AssistantEntity f) {
        ANSWERED.put(f.getUUID(), f.level().getGameTime());
    }

    /**
     * [0.381.0] Is any of the town's builders at hand for its buildings? Only then does everybody else leave them be: a town of a
     * hundred and sixteen had one builder, who had nothing to eat and sat at home, and its hall stood half laid while every
     * other hand that came by was told "the town's builders have it".
     */
    public static boolean atHand(UUID village, long now) {
        Map<UUID, Long> m = ON.get(village);
        if (m == null) return false;
        for (Map.Entry<UUID, Long> e : m.entrySet()) if (now - ANSWERED.getOrDefault(e.getKey(), e.getValue()) < ABSENT / 2) return true;
        return false;
    }

    /** [0.381.0] Tests: this builder last looked in then. */
    public static void answeredForTests(VillageFolkEntity f, long at) {
        ANSWERED.put(f.getUUID(), at);
        Map<UUID, Long> m = ON.get(f.ownerId());
        if (m != null) m.computeIfPresent(f.getUUID(), (k, since) -> Math.min(since, at));
    }

    public static void resetForTests() {
        ANSWERED.clear();
        PASSED_OVER.clear();
        ON.clear();
        LOOKED.clear();
    }

    /** Tests: the town looks to its builders now, whenever it last did. */
    public static void lookForTests(ServerLevel level, UUID village) {
        LOOKED.remove(village);
        look(level, village);
    }

    /** Is this folk one of its town's builders just now? */
    public static boolean is(AssistantEntity f) {
        UUID id = f.ownerId();
        Map<UUID, Long> m = id == null ? null : ON.get(id);
        return m != null && m.containsKey(f.getUUID());
    }

    /** Has this town builders set to it just now? */
    public static boolean any(UUID village) {
        Map<UUID, Long> m = ON.get(village);
        return m != null && !m.isEmpty();
    }

    /** [builders439] A town of so many keeps builders whether anybody is in a tent or not, one for every so many of its folk. */
    static final int TOWN = 40, FOLK_A_BUILDER = 60;

    /**
     * Does the town want builders of its own: homes first, and folk enough to spare them. [builders439] Or a town of forty and more, all
     * of it housed: a city of three hundred had nobody at its library, its bank or its shop but whoever stood idle by the square (a
     * watchman off his shift, a farmer passing), who put it down again for a meal; one building in a week.
     */
    static boolean wanted(UUID village) {
        int folk = Villages.headcount(village);
        return folk >= LEAST_FOLK && (folk >= TOWN || Villages.homesFirst(village)) && !Raids.underAlarm(village);
    }

    /** [builders439] How many: a hand for every crew it may have while folk are in tents, else one for every sixty folk, no more than its crews. */
    static int wanting(UUID village) {
        int crews = Villages.crewsAllowed(village);
        return Villages.homesFirst(village) ? crews : Math.min(crews, Math.max(1, Villages.headcount(village) / FOLK_A_BUILDER));
    }

    /** The town's builders seen to: a hand for every crew it may have, let go when the homes are up. Asked by its folk as they work. */
    static void look(ServerLevel level, UUID village) {
        long now = level.getGameTime();
        Long last = LOOKED.get(village);
        if (last != null && now - last < LOOK && now >= last) return;
        LOOKED.put(village, now);
        if (!wanted(village)) {
            if (ON.remove(village) != null && !Raids.underAlarm(village)) {
                LOG.info("[MCA-BUILDERS] {}: its builders back to their own trades", Villages.name(village));
            }
            return;
        }
        long t = level.getDayTime() % 24000L;
        if (t >= 11000L && t < 23500L) return;                               // set to it in the working day; kept on overnight
        Map<UUID, Long> mine = ON.computeIfAbsent(village, k -> new ConcurrentHashMap<>());
        List<AssistantEntity> folk = Villages.folkOf(village);
        mine.keySet().removeIf(u -> {
            for (AssistantEntity a : folk) if (a.getUUID().equals(u)) return !(a instanceof VillageFolkEntity f) || !may(level, village, f);
            return true;
        });
        // [0.381.0] One that has not been at hand for a while (its break, its dinner, nothing to eat, an afternoon at home):
        // another in its place. Not one with a building begun and its load in its pack: that it finishes.
        if (t >= 2 * ABSENT) mine.entrySet().removeIf(e -> {
            if (now - Math.max(e.getValue(), ANSWERED.getOrDefault(e.getKey(), 0L)) < ABSENT || Villages.holdsTheLead(village, e.getKey(), now)) return false;
            PASSED_OVER.put(e.getKey(), now + PASS_OVER);
            ANSWERED.remove(e.getKey());
            return true;
        });
        PASSED_OVER.values().removeIf(till -> now >= till);
        // Somebody else's crew that is not at a building (a watchman who took it up in the night): its post to the builders.
        for (AssistantEntity a : folk) {
            if (mine.isEmpty() || mine.containsKey(a.getUUID()) || !Villages.holdsTheLead(village, a.getUUID(), now)) continue;
            if (a.peekJob() == null || a.peekJob().type() != Job.Type.BUILD) Villages.leaveTheLead(village, a.getUUID());
        }
        HomeSites.count(level, village);                                     // [homes97] what its stores could put up
        int want = wanting(village);
        boolean tents = Villages.homesFirst(village);
        // [builders439] Everybody housed: the hands over what the town's buildings want back to their own trades, whoever has none in hand.
        for (UUID u : List.copyOf(mine.keySet())) if (mine.size() > want && !Villages.holdsTheLead(village, u, now)) mine.remove(u);
        boolean hungry = Market.hungry(village);
        while (mine.size() < want) {
            VillageFolkEntity best = null;
            double bestScore = -Double.MAX_VALUE;
            for (AssistantEntity a : folk) {
                if (!(a instanceof VillageFolkEntity f) || mine.containsKey(f.getUUID()) || !may(level, village, f)) continue;
                if (PASSED_OVER.containsKey(f.getUUID()) || f.offWorkNow()) continue;             // [0.381.0]
                // [0.382.0] Nor one that feeds a hungry town: those stay at the food, and the homes are for the rest (or whoever has a
                // moment). A builder off at its dinner gives up its place, and a new town with five farmers had a dozen of them called
                // from their fields one after another: six homes by its fourth morning, nothing in the stores, and the Wood Age still.
                if (hungry && TownJobs.feeds(f.stationTask()) && !Villages.holdsTheLead(village, f.getUUID(), now)) continue;
                double s = score(village, f, now);
                if (s > bestScore) { bestScore = s; best = f; }
            }
            if (best == null) return;
            mine.put(best.getUUID(), now);
            LOG.info("[MCA-BUILDERS] {}: {} ({}) set to {} ({} of {})", Villages.name(village), best.displayNameCap(), best.stationTask().label,
                tents ? "building till the town is housed" : "the town's buildings", mine.size(), want);
            if (tents) Villages.tellTogether(village, level.getDayTime() / 24000L, best.displayNameCap(), "was set to building until everyone is out of the tents",
                "were set to building until everyone is out of the tents");
        }
    }

    /** May this folk be one of them: a grown hand of the town's own, whose trade can do without it. */
    private static boolean may(ServerLevel level, UUID village, VillageFolkEntity f) {
        if (!f.isAlive() || f.isBaby() || f.isHired() || Visitors.is(f) || Health.laidUp(f)) return false;
        if (f.trip() != null || f.expedition() != null || Nether.away(f) || Fleet.out(f)) return false;
        if (Enterprise.employerOf(village, f) != null || School.teaching(f)) return false;
        if (Orders.elderOf(village) == f) return false;                  // it speaks at the assemblies, and is called away to all of them
        AssistantEntity.StationTask trade = f.stationTask();
        switch (trade) {
            // Posts of one or two hands the town leans on, and the watch.
            case GUARD, STORE, HAUL, HEAL, SCOUT, CAVE, NETHER, FERRY, EMERALD, DIVER, REDSTONE, BANK, SHOP, COOK, SMITH -> { return false; }
            // The hands that bring in what the houses are made of.
            // [homes97] Not while the stores hold a street of houses waiting for hands: a city of thirty-six woodcutters and seventy
            // miners had two builders and four thousand logs.
            // [wood416] And never a woodcutter while the homes wait on logs: stores full of stone counted as houses to be raised, and four
            // of a town's fourteen were set to building with five logs in its chests.
            case WOOD -> { if (Villages.timberShort(village) || HomeSites.atOnce(village) < 3) return false; }
            case MINE -> { if (HomeSites.atOnce(village) < 3) return false; }
            default -> { }
        }
        if (SmelterFuel.kept(level, f)) return false;
        Leader.Plan plan = Leader.plan(village);
        return !(plan == Leader.Plan.FAMINE && TownJobs.feeds(trade));
    }

    /** Who first: a hand already at a building, then the trade with the most hands over its share. */
    private static double score(UUID village, VillageFolkEntity f, long now) {
        double s = 0;
        if (Villages.holdsTheLead(village, f.getUUID(), now) || f.hasABuildingInHand()) s += 100;   // [builders439] (or was at one when the world was closed)
        s += 12 * Math.max(-3, Math.min(3, Villages.share(village, f.stationTask())));
        if (TownJobs.feeds(f.stationTask()) && Market.hungry(village)) s -= 40;
        if (f.workedOut()) s += 10;
        if (f.workZone() == null) s += 10;
        else s += Math.min(10, farOut(f) / 16);                          // [work97] the one with the longest walk to its own plot
        return s;
    }

    /** [work97] Blocks its plot lies past a short walk from the town's heart. */
    private static int farOut(VillageFolkEntity f) {
        BlockPos heart = f.villageCentre();
        if (heart == null || f.workZone() == null) return 0;
        BlockPos c = f.workZone().center();
        return Math.max(0, Math.max(Math.abs(c.getX() - heart.getX()), Math.abs(c.getZ() - heart.getZ())) - 96);
    }

    /** Is this a job of its own trade (put down for a building), and not part of one: the load, what a chest or a furnace is made of, a meal? */
    static boolean ownTrade(Job j, boolean making) {
        return switch (j.type()) {
            case FARM, MINE, HUNT, SHEAR, BREED, HERD, FISH, CLEANUP, SMELT, SORT -> true;
            case GATHER -> !making;
            default -> false;
        };
    }
}
