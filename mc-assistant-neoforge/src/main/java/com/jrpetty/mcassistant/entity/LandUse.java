package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * [econ51] The town's land planned so its fields never box it in.
 *
 * <p>The farmland was planned (one side of the town, a wedge of fields side by side: Villages.fieldSquares), but everything
 * else out of doors was not. A field the farmland had no room for, a pen, a wood, the hives and the hunting grounds went
 * "just outside the town as it stands", and a young town stands one ring of blocks out: they ringed it at sixty blocks, on
 * the very lots its plan would want once it grew, and every one of them was kept off for good (Villages.lotKeptOff). A long
 * run's town ran out of lots at seventy-seven folk with its fields and pastures all round it.
 *
 * <p>So, three rules:
 * <ul>
 * <li><b>Growth room.</b> Out-of-doors work is never set up inside the town's growth line: the plan's reach one ring of
 * blocks past the town as it stands ({@link #growthReach}). The fields on the farmland's own squares are the exception, out
 * past the town's first block.</li>
 * <li><b>The farmland moves out as the town grows.</b> Once the plan has five rings laid out, the farmland's rows inside the
 * plan's third-from-last ring are the town's ({@link #farmFrom}): its fields go on further out along the same wedge, which
 * reaches nine rows now, not six.</li>
 * <li><b>Bought out, not swept away.</b> A field, pen, wood or hive the growth line has come up to is bought out by the
 * council, a farm or two a day ({@link #tick}): its keeper paid out of the treasury (what it holds; the books show it), told,
 * and sent to find ground past the line, as a miner in the town's ground goes to a face of the mine. Nothing is swapped
 * or cleared: the old field stands until the builders build over it, the crops on it taken down as any growth is.</li>
 * </ul>
 */
public final class LandUse {

    private LandUse() {}

    /** Rings of the plan kept free past the town as it stands. */
    static final int BELT_RINGS = 1;
    /** The plan's rings from which the farmland's inner rows are given over to the town. */
    static final int RELEASE_FROM = 5;
    /** The farms bought out in a day at most. */
    static final int MOVES_A_DAY = 2;
    /** What the council pays a keeper for its ground, coins: so many, and one more each five levels at its trade. */
    static final int BUYOUT = 2;

    private static final java.util.Map<UUID, Integer> BUILT_RINGS_FOR_TESTS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Tests: the town taken to stand this many rings out (null: as it is). */
    public static void builtRingsForTests(UUID town, @Nullable Integer rings) {
        if (rings == null) BUILT_RINGS_FOR_TESTS.remove(town); else BUILT_RINGS_FOR_TESTS.put(town, rings);
    }

    /** How many rings of the plan the town stands out to (as Villages.townReach reckons it). */
    public static int builtRings(UUID town) {
        Integer forced = BUILT_RINGS_FOR_TESTS.get(town);
        if (forced != null) return forced;
        int b = 0;
        for (String s : Villages.builtList(town)) if (!"colony".equals(s)) b++;
        return b <= 14 ? 1 : b <= 44 ? 2 : stands(town, b);
    }

    /** The rings a grown town stands out to: {its buildings, its rings laid out, the ring that holds four in five of them, and half}. */
    private static final java.util.Map<UUID, int[]> STANDS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * [land100] The ring four in five of a grown town's buildings stand inside, not the last one its plan was ever run out to. A
     * town of sixty-two buildings, forty-eight of them within ninety blocks of the square, laid out its seventh ring for want of
     * a lot for one row of houses; its growth line went from there to two hundred and fifteen blocks out, the council bought every
     * field inside it (all of them), and no farmer had ground again: three hundred folk, and nothing brought in.
     */
    private static int stands(UUID town, int buildings) {
        int laid = CityGrowth.rings(town);
        int[] was = STANDS.get(town);
        if (was != null && was[0] == buildings && was[1] == laid) return was[2];
        Villages.Village v = Villages.get(town);
        if (v == null) return Math.min(laid, TownPlan.RINGS);
        java.util.List<Integer> at = new java.util.ArrayList<>();
        for (Ledger.Building b : Ledger.buildings(town)) if (!"colony".equals(b.structure())) at.add(distance(v.centre(), b.anchor()));
        java.util.Collections.sort(at);
        int far = at.isEmpty() ? 0 : at.get(Math.min(at.size() - 1, at.size() * 4 / 5)), mid = at.isEmpty() ? 0 : at.get(at.size() / 2);
        int ring = 2, half = 2;
        while (ring < laid && TownPlan.reach(ring) < far) ring++;
        while (half < ring && TownPlan.reach(half) < mid) half++;
        STANDS.put(town, new int[]{ buildings, laid, ring, half });
        return ring;
    }

    public static void resetForTests() {
        STANDS.clear();
        WANTED.clear();
        SPARE.clear();
        SPARE_DAY.clear();
        TANGLE_DAY.clear();
    }

    /** [land100] The last day a building of each town's looked for a lot and there was none (CityGrowth.looked). */
    private static final java.util.Map<UUID, Long> WANTED = new java.util.concurrent.ConcurrentHashMap<>();
    /** A field is asked for so many days after a building went without a lot. */
    static final int WANTED_DAYS = 2;

    /** [land100] A building of this town's found no lot to stand on: the ground under its near fields is wanted. */
    public static void noLot(UUID town, long day) {
        WANTED.put(town, day);
    }

    /** The day each town last said it kept its near fields for the food's sake (the log). */
    private static final java.util.Map<UUID, Long> KEPT_FOR_FOOD = new java.util.concurrent.ConcurrentHashMap<>();

    static boolean wanted(UUID town, long day) {
        Long d = WANTED.get(town);
        return d != null && day - d <= WANTED_DAYS && day >= d;
    }

    /** The town's growth line, blocks from the heart: the plan's reach a ring past the town as it stands. */
    public static int growthReach(@Nullable UUID town) {
        if (town == null) return TownPlan.reach(2) + 2;
        return TownPlan.reach(Math.min(TownPlan.MAX_RINGS, builtRings(town) + BELT_RINGS)) + 2;
    }

    /** [near78] Buildings from which a young town's fields begin to make way for its second ring (that wants its first at fifteen). */
    static final int MAKE_WAY_FROM = 9;

    /**
     * [near78] The line fields, pens, hives and hunting grounds keep past. A hamlet of a few buildings farms at its own edge
     * and is bought out as it grows ({@link #tick}); it kept to the line of the town it might be, and on the first day of an
     * awake town a dozen farmers of twenty-four folk had their fields eighty to a hundred and twenty blocks out, and spent a
     * fifth to a half of the day walking to them and back.
     */
    public static int fieldLine(@Nullable UUID town) {
        if (town == null || BUILT_RINGS_FOR_TESTS.get(town) != null) return growthReach(town);
        int b = 0;
        for (String s : Villages.builtList(town)) if (!"colony".equals(s)) b++;
        if (b < MAKE_WAY_FROM) return TownPlan.reach(1) + 2;
        if (b <= 44) return growthReach(town);
        // [land100] A grown town's: past the ring half its buildings stand inside. Beyond that a field goes wherever no building is
        // near it (builtOver, buildingNear), and is bought out, with other ground in hand, when a building wants the lot (buyOut):
        // kept a whole ring past the furthest houses, its farmers walked a hundred and ninety blocks to work.
        stands(town, b);
        int[] at = STANDS.get(town);
        return TownPlan.reach(at == null ? TownPlan.RINGS : at[3]) + 2;
    }

    /** [near78] Is this plot of one of the outdoor trades ({@link #outdoor}) inside the line it keeps past ({@link #fieldLine})? */
    static boolean inFieldRoom(@Nullable UUID town, BlockPos heart, BlockPos spot, int radius) {
        return town != null && distance(heart, spot) - radius <= fieldLine(town);
    }

    /** Is a plot this big round this spot inside the town's growth line (no place for a field, pen, wood or hive)? */
    public static boolean inGrowthRoom(@Nullable UUID town, BlockPos heart, BlockPos spot, int radius) {
        if (town == null) return false;
        int d = Math.max(Math.abs(spot.getX() - heart.getX()), Math.abs(spot.getZ() - heart.getZ()));
        return d - radius <= growthReach(town);
    }

    /**
     * How far out the farmland begins, along its side (0: where it always did, past the town's first block): once five rings
     * of the plan are laid out, past the plan's third-from-last ring, its rows inside that given over to the town.
     */
    public static int farmFrom(@Nullable UUID town) {
        if (town == null) return 0;
        int rings = Math.min(CityGrowth.rings(town), builtRings(town));   // [land100] as it stands, not as it is planned
        return rings < RELEASE_FROM ? 0 : TownPlan.reach(rings - 3);
    }

    /** Is this field square (its middle, along its side) one the town has taken back from the farmland? */
    public static boolean released(@Nullable UUID town, int along) {
        return released(farmFrom(town), along);
    }

    /** [patches490] The same, with the farmland's beginning in hand (farmFrom): reckoned once for all its squares. */
    private static boolean released(int from, int along) {
        return from > 0 && along - VillageFolkEntity.FIELD_MOST <= from;
    }

    // ------------------------------------------------------------------ [spare441] farmland nobody farms

    /** Buildings from which a town may take up farmland nobody farms. */
    static final int SPARE_FROM = 40;
    /** Farming's share cut to this for a glut of its goods (Villages.weighGluts) before any of its ground is given up. */
    static final double SPARE_GLUT = 0.5;
    /** The squares given over in a day, and in all: past that the rest is kept, however full the barns. */
    static final int SPARE_A_DAY = 4, SPARE_MOST = 20;

    /** A town's spare squares as read from its note (kept beside the note they were read from). */
    private record Spare(String note, java.util.Set<Long> squares) {}

    private static final java.util.Map<UUID, Spare> SPARE = new java.util.concurrent.ConcurrentHashMap<>();
    /** The day each town last looked for farmland to give over. */
    private static final java.util.Map<UUID, Long> SPARE_DAY = new java.util.concurrent.ConcurrentHashMap<>();

    private static long square(int dx, int dz) {
        return ((long) dx << 32) ^ (dz & 0xffffffffL);
    }

    private static java.util.Set<Long> spare(UUID town) {
        String n = Ledger.note(town, "land.spare");
        if (n == null || n.isEmpty()) return java.util.Set.of();
        Spare was = SPARE.get(town);
        if (was != null && was.note().equals(n)) return was.squares();
        java.util.Set<Long> out = new java.util.HashSet<>();
        for (String one : n.split(";")) {
            int c = one.indexOf(',');
            if (c <= 0) continue;
            try {
                out.add(square(Integer.parseInt(one.substring(0, c).trim()), Integer.parseInt(one.substring(c + 1).trim())));
            } catch (NumberFormatException e) {
                // a word nobody can read: that square is farmland still
            }
        }
        SPARE.put(town, new Spare(n, out));
        return out;
    }

    /** Is this field square (an offset from the heart, of Villages.fieldSquares) the town's to build on now: inside its rings
     *  ({@link #released}), or given over because nobody farmed it and the barns were full? */
    public static boolean given(@Nullable UUID town, int side, int[] f) {
        if (town == null) return false;
        return given(town, side, f, farmFrom(town));
    }

    static boolean given(UUID town, int side, int[] f, int from) {
        return released(from, Villages.along(side, f[0], f[1])) || spare(town).contains(square(f[0], f[1]));
    }

    /**
     * [spare441] A city with more grown than it can eat, and a building with nowhere to stand, takes up the farmland nobody farms:
     * the nearest squares first, a couple a day. Willowplain had seventy thousand carrots in its stores and two hundred and thirty of its
     * lots kept for fields nobody was going to sow, and its general store went without a plot for three weeks; and what was kept for
     * a field was nobody's to tidy either (a pool of lava lay open beside the inn). Not one with anything sown on it, anybody's plot
     * on it or a player's land; and all that has not been built on goes back to the farmers the day the town is short of food.
     */
    static int giveOver(ServerLevel level, Villages.Village v, int most, String why) {
        UUID id = v.id();
        int side = Villages.fieldsSide(id);
        if (side < 0) return 0;
        java.util.Set<Long> already = spare(id);
        java.util.List<String> now = new java.util.ArrayList<>();
        for (int[] f : Villages.fieldSquares(side)) {
            if (now.size() >= most || already.size() + now.size() >= SPARE_MOST) break;
            if (given(id, side, f) || !idle(level, v, f)) continue;
            now.add(f[0] + "," + f[1]);
        }
        if (now.isEmpty()) return 0;
        String was = Ledger.note(id, "land.spare");
        Ledger.note(id, "land.spare", (was == null || was.isEmpty() ? "" : was + ";") + String.join(";", now));
        com.mojang.logging.LogUtils.getLogger().info("[MCA-LAND] {} gives {} of its farmland nobody farms over to the town ({}): {}",
            Villages.name(id), now.size() == 1 ? "a square" : now.size() + " squares", String.join("; ", now), why);
        return now.size();
    }

    /** Is nobody farming this square: no plot of anybody's on it, no player's land, and next to nothing sown? (Not till it has been seen.) */
    private static boolean idle(ServerLevel level, Villages.Village v, int[] f) {
        int r = VillageFolkEntity.FIELD_MOST, x = v.centre().getX() + f[0], z = v.centre().getZ() + f[1];
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            WorkZone w = a.workZone();
            if (w != null && outdoor(a.stationTask()) && Villages.boxesMeet(x, z, r, r, w.center().getX(), w.center().getZ(), w.radius(), w.radius(), 0)) return false;
        }
        int sown = 0;
        for (int i = -r; i <= r; i += 3) {
            for (int k = -r; k <= r; k += 3) {
                if (!Arrived.here(level, x + i >> 4, z + k >> 4) || LandPlots.at(v.id(), x + i, z + k) != null) return false;
                int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + i, z + k) - 1;
                if (level.getBlockState(new BlockPos(x + i, y, z + k)).is(net.minecraft.world.level.block.Blocks.FARMLAND) && ++sown > 4) return false;
            }
        }
        return true;
    }

    /** The day's look at the farmland nobody farms: some of it given over, or, with food short, what is left of it given back. */
    private static void spareRound(ServerLevel level, UUID id, Villages.Village v, long day) {
        Long last = SPARE_DAY.get(id);
        if (last != null && last == day) return;
        boolean some = !spare(id).isEmpty();
        if (some && Leader.foodFactor(id, StationTask.FARM) > 1.0 && Villages.glut(id, StationTask.FARM) >= 1.0) {
            SPARE_DAY.put(id, day);
            Ledger.note(id, "land.spare", "");
            com.mojang.logging.LogUtils.getLogger().info("[MCA-LAND] {} is short of food: its farmland is farmland again", Villages.name(id));
            return;
        }
        long hour = level.getDayTime() % 24000L;
        if (hour < 1500 || hour > 11000) return;                 // by day, when the ground out there is loaded
        // [homeland490] Or folk in tents, not a lot left to build them a house on, and nobody going short: a town on a headland, a hundred and thirty-three
        // folk, had a hundred of its lots on flat dry ground under fields nobody had ever sown, and put no house up for weeks.
        boolean homes = Villages.homesFirst(id) && CityGrowth.noRoomForHomes(id) && Leader.foodFactor(id, StationTask.FARM) <= 1.0;
        if (!wanted(id, day) || !homes && (Villages.glut(id, StationTask.FARM) > SPARE_GLUT || Ledger.buildings(id).size() < SPARE_FROM)) return;
        SPARE_DAY.put(id, day);
        giveOver(level, v, SPARE_A_DAY, homes ? "folk are in tents, and there is no other ground for a house" : "the barns are full, and a building wants a lot");
    }

    /**
     * [tangle441] Two plots laid over one another: a field grown full while the next one's keeper was away at other work, a pen set down by
     * it, and there were sheep standing in the wheat beside Willowplain's school. One a day is put right: the farmer with the less standing
     * takes clear ground elsewhere, once there is some to be had. A pen or a hive never moves for a field (its animals are there), and hands
     * who share one field (a farm's) are left to it. Returns how many moved.
     */
    static int untangle(ServerLevel level, Villages.Village v, int most) {
        java.util.List<VillageFolkEntity> keepers = new java.util.ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (a instanceof VillageFolkEntity f && !f.isBaby() && f.isAlive() && f.workZone() != null
                && (f.stationTask() == StationTask.FARM || f.stationTask() == StationTask.RANCH || f.stationTask() == StationTask.BEEKEEP)) keepers.add(f);
        }
        keepers.sort(java.util.Comparator.comparingInt((VillageFolkEntity f) -> f.tradeLevel(f.stationTask())).thenComparing(VillageFolkEntity::getUUID));
        int moved = 0, looks = 0;
        for (VillageFolkEntity f : keepers) {
            if (moved >= most || looks >= 2) break;               // (a look for new ground is a long one)
            if (f.stationTask() != StationTask.FARM) continue;
            VillageFolkEntity by = null;
            boolean shares = false;
            for (VillageFolkEntity o : keepers) {
                if (o == f) continue;
                int apart = distance(f.workZone().center(), o.workZone().center());
                if (o.stationTask() == StationTask.FARM && apart <= 2) { shares = true; break; }
                if (by == null && deep(f.workZone(), o.workZone())) by = o;
            }
            if (shares || by == null) continue;
            looks++;
            WorkZone next = f.elsewhere();
            if (next == null || deep(next, by.workZone())) {
                if (giveUpFarming(level, v, f, by)) moved++;
                continue;
            }
            BlockPos at = f.workZone().center();
            f.dropPlotKeepTrade();
            f.takeGround(next);
            f.brain("my field ran into " + by.displayNameCap() + "'s: I've taken clear ground instead");
            FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), "Turns out " + by.displayNameCap() + " and I were working the same ground. I'll start again elsewhere.",
                "My furrows were half in " + by.displayNameCap() + "'s plot. I've found some of my own.",
                "Two of us on one patch was never going to last. " + by.displayNameCap() + " can have it."));
            com.mojang.logging.LogUtils.getLogger().info("[MCA-LAND] {}: {}'s field at {} lay over {}'s at {}; moved to {}", Villages.name(v.id()), f.displayNameCap(),
                at.toShortString(), by.displayNameCap(), by.workZone().center().toShortString(), next.center().toShortString());
            moved++;
        }
        return moved;
    }

    /**
     * [tangle441] No clear ground to be had, and the town with twice the farmers it needs: the one with the less standing leaves the field to
     * the other and looks for other work. Not a firm's owner or hand, nor one a player has hired.
     */
    private static boolean giveUpFarming(ServerLevel level, Villages.Village v, VillageFolkEntity f, VillageFolkEntity by) {
        UUID id = v.id();
        if (Villages.glut(id, StationTask.FARM) > SPARE_GLUT || foodFirst(id) || f.isHired() || Enterprise.keepsTrade(f)) return false;
        long day = level.getDayTime() / 24000L;
        f.clearQueue();
        f.setJob(StationTask.NONE);
        f.setWorkZone(null);
        String line = f.displayNameCap() + " has left the field to " + by.displayNameCap() + " and is looking for other work: there are farmers enough";
        Villages.tell(id, day, line);
        f.persona().remember(day, "I gave up farming: my field ran into " + by.displayNameCap() + "'s, and the town had farmers enough", -1);
        f.brain("no clear ground for a field, and farmers enough: looking for other work");
        FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), "There's more wheat than mouths in this town. " + by.displayNameCap() + " can have the field.",
            "One field, two farmers, and a barn that won't shut. I'll find something else.", "I've hung up the hoe. The town's not short of turnips.",
            "No ground left worth the walk. Time I learned another trade.", "I'd sooner be useful than be the fortieth farmer.",
            "The field's " + by.displayNameCap() + "'s now. I'm open to offers."));
        com.mojang.logging.LogUtils.getLogger().info("[MCA-LAND] {}: {}", Villages.name(id), line);
        return true;
    }

    /** Do these two plots share more than an edge: three blocks and more each way? */
    private static boolean deep(WorkZone a, WorkZone b) {
        int x = Math.min(a.max().getX(), b.max().getX()) - Math.max(a.min().getX(), b.min().getX()) + 1;
        int z = Math.min(a.max().getZ(), b.max().getZ()) - Math.max(a.min().getZ(), b.min().getZ()) + 1;
        return x >= 3 && z >= 3;
    }

    /** The day each town last looked for plots laid over one another. */
    private static final java.util.Map<UUID, Long> TANGLE_DAY = new java.util.concurrent.ConcurrentHashMap<>();

    /** Tests: plots laid over one another put right now. */
    public static int untangleForTests(ServerLevel level, Villages.Village v, int most) {
        return untangle(level, v, most);
    }

    /** Tests: up to so many squares nobody farms given over now. */
    public static int giveOverForTests(ServerLevel level, Villages.Village v, int most) {
        return giveOver(level, v, most, "asked for");
    }

    /** The out-of-doors trades whose ground the town keeps its growth room clear of. [fix4] Not a woodlot: felling wild wood
     *  inside the line clears it for the town (and a woodlot keeps no lot off the plan: Villages.lotKeptOff). */
    static boolean outdoor(StationTask t) {
        return t == StationTask.FARM || t == StationTask.RANCH || t == StationTask.BEEKEEP || t == StationTask.HUNT;
    }

    /** Is this folk's ground in the town's way: inside the growth line, and not a field on the farmland still farmed? */
    static boolean inTheWay(UUID town, BlockPos heart, VillageFolkEntity f) {
        WorkZone z = f.workZone();
        return z != null && inTheWay(town, heart, f.stationTask(), z.center(), z.radius());
    }

    /** [fix78] Would a plot of this trade, this big round this spot, be in the town's way? */
    static boolean inTheWay(UUID town, BlockPos heart, StationTask trade, BlockPos centre, int radius) {
        if (!outdoor(trade)) return false;
        if (TownMine.inMine(town, centre)) return false;
        if (!inFieldRoom(town, heart, centre, radius)) return false;   // [near78]
        int dx = centre.getX() - heart.getX(), dz = centre.getZ() - heart.getZ();
        // A field on the farmland's own squares, not yet given over to the town, stays where it is planned to be.
        return !(trade == StationTask.FARM && Villages.onFarmland(town, dx, dz, 0, 0));
    }

    /** [homes426] Days of food put by with which a town short of homes gives up a near field though it brings in less than it eats. */
    static final double PUT_BY = 7.0;

    /**
     * [fix78] Is the town in no state to give up food ground: no books made up yet (it has grown and eaten nothing to go by),
     * or its leader calling more hands to food (short commons, and the few days after)? A keeper sent off to break new ground
     * brings nothing in for a day or two: a hungry town, or one just founded, had its fields bought out from under the crops.
     */
    static boolean foodFirst(UUID town) {
        Leader.Books b = Leader.books(town);
        // [land100] Nor while it brings in less than it eats, however much is in the stores: that is the week it eats them down.
        if (b == null || Leader.foodFactor(town, StationTask.FARM) > 1.0) return true;
        // [homes426] But with folk waiting for homes and a week's food put by, a field a day may go: a town of three hundred with
        // eight thousand meals in store had a hundred and thirty households waiting and fifty lots under its farmers' near fields,
        // and brought in a little less than it ate.
        if (b.days() >= PUT_BY && Villages.homesFirst(town)) return false;
        return b.inAvg() < b.useAvg();
    }

    /**
     * Once a day (the town's rounds): the farms, pens, woods and hives inside the growth line bought out, the nearest the
     * heart first, a couple a day: each keeper paid what the treasury has of its price, told why, and off to find ground
     * past the line. [land100] And only when a building has gone without a lot in the last two days ({@link #noLot}), the keeper has
     * other ground to go to, and the treasury can pay. Returns how many were bought out. [fix78] None while the town is short of food ({@link #foodFirst}): it
     * asks again at its next rounds, and buys on the day it is fed.
     */
    public static int tick(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        long day = level.getDayTime() / 24000L;
        long hour = level.getDayTime() % 24000L;
        Long looked = TANGLE_DAY.get(id);
        if ((looked == null || looked != day) && hour >= 1500 && hour <= 9000) {
            TANGLE_DAY.put(id, day);
            untangle(level, v, 1);                              // [tangle441]
        }
        spareRound(level, id, v, day);                          // [spare441]
        String was = Ledger.note(id, "land.day");
        if (Long.toString(day).equals(was) || !wanted(id, day)) return 0;
        if (foodFirst(id)) {
            Long said = KEPT_FOR_FOOD.put(id, day);
            Leader.Books b = Leader.books(id);
            if (said == null || said != day) com.mojang.logging.LogUtils.getLogger().info("[MCA-LAND] {} keeps its near fields though a building found no lot: food first ({})",
                Villages.name(id), b == null ? "no books yet" : Math.round(b.inAvg()) + " in, " + Math.round(b.useAvg()) + " eaten a day, " + Math.round(b.days()) + " days put by");
            return 0;
        }
        Ledger.note(id, "land.day", Long.toString(day));
        return buyOut(level, v, day, builtRings(id) <= 1 || builtRings(id) > 2 ? 1 : MOVES_A_DAY);   // [near78] a young town's farms one at a time: it eats off them
    }

    /** [land100] Ground of a grown town's farmers inside its growth line, off the farmland's own squares and the mine's. */
    private static boolean grownInto(UUID town, BlockPos heart, StationTask trade, WorkZone z) {
        return inGrowthRoom(town, heart, z.center(), z.radius()) && !TownMine.inMine(town, z.center())
            && !(trade == StationTask.FARM && Villages.onFarmland(town, z.center().getX() - heart.getX(), z.center().getZ() - heart.getZ(), 0, 0));
    }

    /** Up to so many farms in the town's way bought out now. */
    static int buyOut(ServerLevel level, Villages.Village v, long day, int most) {
        UUID id = v.id();
        BlockPos heart = v.centre();
        java.util.List<VillageFolkEntity> inWay = new java.util.ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(id)) {
            // [land100] Any inside the growth line: a grown town's fields come nearer in than that till the ground is wanted.
            if (a instanceof VillageFolkEntity f && !f.isBaby() && f.isAlive() && f.workZone() != null && outdoor(f.stationTask())
                && (inTheWay(id, heart, f) || grownInto(id, heart, f.stationTask(), f.workZone()))) inWay.add(f);
        }
        inWay.sort(java.util.Comparator.comparingInt((VillageFolkEntity f) -> distance(heart, f.workZone().center())).thenComparing(VillageFolkEntity::getUUID));
        int moved = 0;
        for (VillageFolkEntity f : inWay) {
            if (moved >= most) break;
            BlockPos at = f.workZone().center();
            String what = switch (f.stationTask()) {
                case FARM -> "field";
                case RANCH -> "pens";
                case BEEKEEP -> "hives";
                case WOOD -> "woodlot";
                default -> "hunting ground";
            };
            int price = BUYOUT + f.tradeLevel(f.stationTask()) / 5;
            // [land100] Somewhere to go before it goes, and paid for in full: a keeper sent off with nothing in its hand to look for
            // ground that was not there was a farmer the town no longer had.
            if (Ledger.coins(id) < price) break;
            WorkZone next = f.elsewhere();
            // (a square of the farmland, or ground past the line; from one past the line already, only further out)
            if (next == null || !inTheWay(id, heart, f) && distance(heart, next.center()) <= distance(heart, at)) continue;
            int paid = Ledger.takeCoins(id, price);
            if (paid > 0) f.earn(paid);
            f.dropPlotKeepTrade();
            f.takeGround(next);
            f.brain("the council bought out my " + what + " for the town's houses; my new ground's further out");
            FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), "The council's bought my " + what + " for houses. I'll start again further out.",
                "Houses where my " + what + " was. Progress, they call it. I'll be further out.",
                "Fair price for my " + what + ", I'll give them that. Further out it is."));
            Villages.tell(id, day, "the council bought out " + f.displayNameCap() + "'s " + what + " " + distance(heart, at) + " blocks from the square"
                + " for " + paid + (paid == 1 ? " coin" : " coins") + ", for a building with nowhere to stand; the " + what
                + " is " + distance(heart, next.center()) + " blocks out now");
            Ledger.note(id, "land.moved", Integer.toString(movedAll(id) + 1));
            com.mojang.logging.LogUtils.getLogger().info("[MCA-LAND] {} bought out {}'s {} at {} ({} blocks out, growth line {}), paid {}",
                Villages.name(id), f.displayNameCap(), what, at.toShortString(), distance(heart, at), growthReach(id), paid);
            moved++;
        }
        return moved;
    }

    /** Tests: up to so many farms in the town's way bought out now, whatever the day. */
    public static int buyOutForTests(ServerLevel level, Villages.Village v, int most) {
        return buyOut(level, v, level.getDayTime() / 24000L, most);
    }

    /** Tests: is this folk's ground in the town's way now? */
    public static boolean inTheWayForTests(UUID town, BlockPos heart, VillageFolkEntity f) {
        return inTheWay(town, heart, f);
    }

    /** The farms the council has bought out in all. */
    public static int movedAll(UUID town) {
        try {
            String n = Ledger.note(town, "land.moved");
            return n == null || n.isEmpty() ? 0 : Integer.parseInt(n.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static int distance(BlockPos heart, BlockPos p) {
        return Math.max(Math.abs(p.getX() - heart.getX()), Math.abs(p.getZ() - heart.getZ()));
    }

    /**
     * The town's land in numbers, over the rings it has laid out: {lots built or spoken for, lots under fields, pens, woods,
     * hives or the mine, lots free to build on (not over water or up a cliff: only the plan's own reasons), the laid-out
     * lots in all}.
     */
    public static int[] numbers(UUID town) {
        Villages.Village v = Villages.get(town);
        int[] out = new int[4];
        if (v == null) return out;
        for (TownPlan.Lot lot : Layouts.lots(town)) {
            if (lot.kind() == TownPlan.Kind.SQUARE || !CityGrowth.laidOut(town, lot)) continue;
            out[3]++;
            if (Villages.lotTaken(town, lot)) out[0]++;
            else if (Villages.lotKeptOff(town, v.centre(), lot)) out[1]++;
            else out[2]++;
        }
        return out;
    }

    /** The town's land in a line, for the board and the logs. */
    public static String line(UUID town) {
        int[] n = numbers(town);
        return "Land: " + n[0] + " lots built on, " + n[1] + " under fields, pens, woods or the mine, " + n[2] + " free, of " + n[3]
            + " laid out; growth room kept clear to " + growthReach(town) + " blocks" + (farmFrom(town) > 0 ? ", the farmland from " + farmFrom(town) : "")
            + "; " + movedAll(town) + " farms bought out and moved further out";
    }
}
