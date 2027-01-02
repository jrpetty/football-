package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [wpc-land] What a piece of ground is worth for where it is. Every lot of a town is read the same way, against what is
 * actually round it:
 * <ul>
 * <li><b>The heart.</b> A third more on the square, falling away to a seventh less at the plan's edge; a tenth more again on
 *     the square itself, a little for the market's door and for a lot on the high street (the avenues).</li>
 * <li><b>The water.</b> A lot that looks over open water, or stands by the harbour or the ferry, is the better for it.</li>
 * <li><b>What is about.</b> The school, the tavern, the chapel, the library, a fountain, the park (each in reach once) raise
 *     it; the tannery, the forge and the smeltery, a mine's head and its spoil, the graveyard, the jail and the gallows lower
 *     it. A forge already in the smoke the quarter feels (Quarters) is not counted twice.</li>
 * <li><b>The quarter's name.</b> The crimes the watch has had near it lately take it down; the standing of the folk who live
 *     round it (Wealth) moves it either way.</li>
 * </ul>
 * The reading is a percentage; the town's lots are averaged, and a lot's factor is its reading over that average (within
 * two thirds and three halves), so the town's houses cost what they cost on the whole and differ by where they are. It
 * drives what a house sells and lets for (Homes.price, Homes.rent), the plot a folk pays for (HousingMarket.plotFee), the
 * register's titles (LandTitles), the rates on a house (HomePage reads Homes.price) and what a folk's houses are worth to its
 * name (Homes.ownedShare). The Property page shows it as a map and a list.
 */
public final class LandValue {

    private LandValue() {}

    /** How far an amenity, a nuisance, a crime, a neighbour's standing, the water carry. */
    static final int AMENITY_REACH = 32, NUISANCE_REACH = 20, CRIME_REACH = 40, NEIGHBOUR_REACH = 32, WATER_REACH = 12;
    /** The factor's bounds against the town's average. */
    static final double LOW = 0.66, HIGH = 1.5;
    /** Days of crime counted against a quarter. */
    static final int CRIME_DAYS = 21;

    static final Set<String> AMENITIES = Set.of("school", "tavern", "chapel", "church", "library", "park", "greatpark", "fountain", "well",
        "cafe", "museum", "infirmary", "theatre", "bathhouse", "inn", "academy");
    /** The worst of the nuisances (the tannery's stink, the gallows, the dead) and the rest. */
    static final Set<String> FOUL = Set.of("tannery", "gallows", "graveyard", "dyeworks");
    static final Set<String> NUISANCES = Set.of("tannery", "gallows", "graveyard", "dyeworks", "smithy", "smeltery", "forge", "foundry", "kiln",
        "mine", "minehead", "quarry", "sawmill", "jail", "barracks", "workshop", "brewery");
    /** The ones Quarters already prices as smoke and din while they are at work. */
    static final Set<String> SMOKE = Set.of("smithy", "smeltery", "workshop", "brewery", "forge", "foundry", "mine", "minehead");
    static final Set<String> MARKET = Set.of("market", "auction", "marketplace");
    static final Set<String> WATERSIDE = Set.of("harbour", "seamark", "dock", "docks", "pier", "jetty", "ferry");

    /** A reading: the percentage, and why (each its points). */
    public record Reading(int percent, List<String> plus, List<String> minus) {
        public String words() {
            List<String> all = new ArrayList<>();
            all.addAll(plus);
            all.addAll(minus);
            return all.isEmpty() ? "nothing for it or against it" : String.join(", ", all);
        }
    }

    /** Each town's average reading over its lots, and on what it was reckoned (the day, the buildings). */
    private record Mean(long day, int buildings, double mean) {}

    private static final Map<UUID, Mean> MEANS = new ConcurrentHashMap<>();
    /** Readings kept for the day: town|anchor to its reading and the day and buildings it was read on. */
    private static final Map<String, Object[]> READ = new ConcurrentHashMap<>();
    /** Lots that look over water (anchor), as last looked: a scan of the ground once. */
    private static final Map<Long, Boolean> WATER = new ConcurrentHashMap<>();

    public static void resetForTests() {
        MEANS.clear();
        READ.clear();
        WATER.clear();
    }

    /** Forget a town's readings (a building raised or lost): read afresh. */
    public static void forget(UUID village) {
        MEANS.remove(village);
        String p = village + "|";
        READ.keySet().removeIf(k -> k.startsWith(p));
    }

    static long today() {
        net.minecraft.server.MinecraftServer s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        return s == null ? 0 : s.overworld().getDayTime() / 24000L;
    }

    @Nullable
    static ServerLevel level() {
        net.minecraft.server.MinecraftServer s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        return s == null ? null : s.overworld();
    }

    // ------------------------------------------------------------------ the reading

    /** What this spot reads, before the town's average: a percentage and its reasons. */
    public static Reading read(UUID village, BlockPos at) {
        long day = today();
        int n = Ledger.buildings(village).size();
        String key = village + "|" + at.asLong();
        Object[] had = READ.get(key);
        if (had != null && (long) had[1] == day && (int) had[2] == n) return (Reading) had[0];
        Reading r = reckon(village, at, day);
        READ.put(key, new Object[]{ r, day, n });
        return r;
    }

    private static Reading reckon(UUID village, BlockPos at, long day) {
        Villages.Village v = Villages.get(village);
        List<String> plus = new ArrayList<>(), minus = new ArrayList<>();
        if (v == null) return new Reading(100, plus, minus);
        BlockPos heart = v.centre();
        int dx = Math.abs(at.getX() - heart.getX()), dz = Math.abs(at.getZ() - heart.getZ());
        int d = Math.max(dx, dz);
        int p = 100;
        // The heart: +30 on the square, falling to -15 at the plan's edge (its laid-out rings, or its farthest building).
        int reach = Math.max(TownPlan.reach(), farthest(village, heart));
        int heartPts = (int) Math.round(30 - 45 * Math.min(1.0, d / (double) Math.max(1, reach)));
        p += heartPts;
        if (heartPts >= 8) plus.add("near the heart +" + heartPts);
        else if (heartPts <= -5) minus.add("out toward the edge " + heartPts);
        if (d <= TownPlan.RING + TownPlan.LOT + 3) { p += 10; plus.add("on the square +10"); }
        else if (Math.min(dx, dz) <= TownPlan.AVENUE + TownPlan.LOT + 2) { p += 6; plus.add("on the high street +6"); }
        // What stands about.
        boolean smokeCounted = Quarters.troubling(village, at, null) != null;
        java.util.Set<String> seenGood = new java.util.HashSet<>(), seenBad = new java.util.HashSet<>();
        int good = 0, bad = 0;
        boolean market = false, water = false;
        for (Ledger.Building b : Ledger.buildings(village)) {
            String s = b.structure();
            if (b.anchor().equals(at)) continue;
            double dist = Math.sqrt(b.anchor().distSqr(at));
            if (!market && MARKET.contains(s) && dist <= AMENITY_REACH) market = true;
            if (!water && WATERSIDE.contains(s) && dist <= AMENITY_REACH) water = true;
            if (AMENITIES.contains(s) && dist <= AMENITY_REACH && seenGood.add(s)) good += 4;
            if (NUISANCES.contains(s) && dist <= NUISANCE_REACH && !(smokeCounted && SMOKE.contains(s)) && seenBad.add(s)) bad += FOUL.contains(s) ? 9 : 7;
        }
        if (market && d > TownPlan.RING + TownPlan.LOT + 3) { p += 5; plus.add("by the market +5"); }
        good = Math.min(16, good);
        if (good > 0) { p += good; plus.add(String.join(", ", sorted(seenGood)) + " near +" + good); }
        bad = Math.min(28, bad);
        if (bad > 0) { p -= bad; minus.add(String.join(", ", sorted(seenBad)) + " close by -" + bad); }
        if (water || looksOverWater(at)) { p += 8; plus.add("over the water +8"); }
        // The quarter's name: its crimes lately, and its folk's standing.
        int crimes = 0;
        for (Crime.Case c : Crime.cases(village)) {
            if (day - c.day > CRIME_DAYS || c.day > day) continue;
            if (c.where.distSqr(at) <= (double) CRIME_REACH * CRIME_REACH) crimes++;
        }
        int crimePts = Math.min(15, crimes * 3);
        if (crimePts > 0) { p -= crimePts; minus.add(crimes + (crimes == 1 ? " crime" : " crimes") + " near lately -" + crimePts); }
        int stand = standing(village, at);
        if (stand > 0) plus.add("well-to-do neighbours +" + stand);
        else if (stand < 0) minus.add("poor neighbours " + stand);
        p += stand;
        return new Reading(Math.max(40, p), plus, minus);
    }

    private static List<String> sorted(java.util.Set<String> s) {
        List<String> out = new ArrayList<>(s);
        out.sort(String::compareTo);
        return out;
    }

    /** The farthest building from the heart (its plan's real reach). */
    static int farthest(UUID village, BlockPos heart) {
        int far = 0;
        for (Ledger.Building b : Ledger.buildings(village)) {
            int d = Math.max(Math.abs(b.anchor().getX() - heart.getX()), Math.abs(b.anchor().getZ() - heart.getZ()));
            if (d > far && d < 400) far = d;
        }
        return far;
    }

    /** The neighbours' standing: the folk living within reach, their mean tier against the middle, four points a step (ten at most). */
    static int standing(UUID village, BlockPos at) {
        int n = 0, sum = 0;
        for (Homes.Home h : Homes.homes(village).values()) {
            if (h.members.isEmpty() || h.anchor.distSqr(at) > (double) NEIGHBOUR_REACH * NEIGHBOUR_REACH) continue;
            for (VillageFolkEntity f : Homes.loadedMembers(village, h)) {
                if (f.isBaby()) continue;
                n++;
                sum += Wealth.tier(f.purse() + Math.max(0, Bank.balance(f))).ordinal();   // its coin and savings: not its house (that is what is being valued)
            }
        }
        if (n == 0) return 0;
        double mean = sum / (double) n;
        return (int) Math.max(-10, Math.min(10, Math.round((mean - 2.0) * 4)));
    }

    /** Does the ground about look over open water (a few points round it at the surface, water at two of them)? */
    static boolean looksOverWater(BlockPos at) {
        Boolean had = WATER.get(at.asLong());
        if (had != null) return had;
        ServerLevel level = level();
        if (level == null) return false;
        int wet = 0, looked = 0;
        for (int i = 0; i < 12; i++) {
            double a = Math.PI * 2 * i / 12;
            int r = i % 2 == 0 ? 7 : WATER_REACH;
            int x = at.getX() + (int) Math.round(Math.cos(a) * r), z = at.getZ() + (int) Math.round(Math.sin(a) * r);
            if (!Arrived.here(level, x >> 4, z >> 4)) continue;
            looked++;
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            if (!level.getFluidState(new BlockPos(x, y, z)).isEmpty() && level.getFluidState(new BlockPos(x, y, z)).is(net.minecraft.tags.FluidTags.WATER)) wet++;
        }
        if (looked < 6) return false;                                    // not loaded enough to say: ask again another time
        boolean yes = wet >= 2;
        WATER.put(at.asLong(), yes);
        return yes;
    }

    // ------------------------------------------------------------------ against the town

    /** The town's average reading over its homes and its firms' premises, reckoned once a day (or when it builds). */
    static double mean(UUID village) {
        long day = today();
        int n = Ledger.buildings(village).size();
        Mean m = MEANS.get(village);
        if (m != null && m.day == day && m.buildings == n) return m.mean;
        double sum = 0;
        int k = 0;
        for (Homes.Home h : Homes.homes(village).values()) {
            if (Flats.isFlat(h) || h.anchor.equals(BlockPos.ZERO)) continue;
            sum += read(village, h.anchor).percent();
            k++;
        }
        for (Ledger.Building b : Ledger.buildings(village)) {
            if (Homes.isHome(b.structure()) || Premises.kindOf(b.structure()) == null) continue;
            sum += read(village, b.anchor()).percent();
            k++;
        }
        double mean = k == 0 ? 100 : sum / k;
        MEANS.put(village, new Mean(day, n, mean));
        return mean;
    }

    /** What this spot is worth against the town's average lot: within two thirds and three halves; one for nowhere in particular. */
    public static double factor(@Nullable UUID village, @Nullable BlockPos at) {
        if (village == null || at == null || at.equals(BlockPos.ZERO) || Villages.get(village) == null) return 1.0;
        double f = read(village, at).percent() / Math.max(40.0, mean(village));
        return Math.max(LOW, Math.min(HIGH, f));
    }

    /** The factor as a percentage. */
    public static int percent(@Nullable UUID village, @Nullable BlockPos at) {
        return (int) Math.round(factor(village, at) * 100);
    }

    /** A sum moved by where it stands (a price, a plot, a title's worth). */
    public static long apply(@Nullable UUID village, @Nullable BlockPos at, long sum) {
        double f = factor(village, at);
        return f == 1.0 ? sum : Math.round(sum * f);
    }

    /** [wpc-land] The hook for a property tax: the rate on a lot, in the thousand of its worth, as where it stands has it. */
    public static int ratesPermille(@Nullable UUID village, @Nullable BlockPos at, int permille) {
        return (int) Math.max(1, Math.round(permille * factor(village, at)));
    }

    /** "dear: near the heart +24, on the square +10": the words for a lot. */
    public static String words(UUID village, BlockPos at) {
        int pc = percent(village, at);
        String band = pc >= 125 ? "dear" : pc >= 108 ? "sought after" : pc > 92 ? "middling" : pc > 78 ? "cheap" : "poor ground";
        return band + " (" + pc + " in the hundred of the town's average lot: " + read(village, at).words() + ")";
    }

    // ------------------------------------------------------------------ the map and the list

    /** Cells a side of the heat map. */
    static final int GRID = 25;

    /**
     * The Property page's map and list: a square of the town round its heart, a cell each GRID-th of it, each cell the factor
     * a lot there would have (in the hundred, nought where nothing could stand: off the map); the houses on it marked; the
     * quarters' dearest and cheapest lots and median rents.
     */
    public static CompoundTag report(ServerLevel level, UUID village) {
        CompoundTag t = new CompoundTag();
        Villages.Village v = Villages.get(village);
        if (v == null) return t;
        BlockPos heart = v.centre();
        int reach = Math.max(TownPlan.reach(), farthest(village, heart)) + 6;
        int cell = Math.max(2, (int) Math.ceil(2.0 * reach / GRID));
        int half = GRID / 2;
        byte[] grid = new byte[GRID * GRID];
        int hi = 0, lo = 1000;
        double mean = Math.max(40.0, mean(village));
        for (int gz = 0; gz < GRID; gz++) {
            for (int gx = 0; gx < GRID; gx++) {
                BlockPos at = new BlockPos(heart.getX() + (gx - half) * cell, heart.getY(), heart.getZ() + (gz - half) * cell);
                int pc = (int) Math.round(Math.max(LOW, Math.min(HIGH, reckon(village, at, today()).percent() / mean)) * 100);
                grid[gz * GRID + gx] = (byte) Math.max(1, Math.min(250, pc));
                hi = Math.max(hi, pc);
                lo = Math.min(lo, pc);
            }
        }
        t.putByteArray("grid", grid);
        t.putInt("side", GRID);
        t.putInt("cell", cell);
        t.putInt("hi", hi);
        t.putInt("lo", lo);
        // The houses on it: where, its factor, its rent and price, who holds it.
        ListTag homes = new ListTag();
        List<int[]> byRent = new ArrayList<>();
        Map<String, List<Integer>> quarterRents = new HashMap<>();
        Map<String, List<Integer>> quarterValue = new HashMap<>();
        List<Object[]> lots = new ArrayList<>();
        for (Homes.Home h : Homes.homes(village).values()) {
            if (Flats.isFlat(h) || Homes.seat(h)) continue;
            int gx = Math.floorDiv(h.anchor.getX() - heart.getX(), cell) + half, gz = Math.floorDiv(h.anchor.getZ() - heart.getZ(), cell) + half;
            int pc = percent(village, h.anchor);
            int rent = h.members.isEmpty() ? Homes.rent(village, h) : Math.max(h.rent, 0);
            int price = Homes.price(village, h);
            CompoundTag x = new CompoundTag();
            x.putInt("x", gx);
            x.putInt("z", gz);
            x.putInt("pc", pc);
            x.putString("tip", Homes.address(village, v, h) + ": " + pc + "% of the average lot; " + price + "c, lets at " + rent + "c a day"
                + (h.landlord != null && h.tenure == Homes.Tenure.RENTED ? "; let by " + h.landlordName : h.tenure == Homes.Tenure.PLAYER ? "; " + h.landlordName + "'s" : ""));
            x.putByte("kind", (byte) (h.tenure == Homes.Tenure.PLAYER ? 3 : Homes.folkLet(h) ? 2 : h.tenure == Homes.Tenure.OWNED ? 1 : 0));
            homes.add(x);
            String q = quarterOf(village, heart, h.anchor);
            if (rent > 0) quarterRents.computeIfAbsent(q, k -> new ArrayList<>()).add(rent);
            quarterValue.computeIfAbsent(q, k -> new ArrayList<>()).add(pc);
            lots.add(new Object[]{ Homes.address(village, v, h), pc, read(village, h.anchor).words() });
        }
        t.put("homes", homes);
        ListTag quarters = new ListTag();
        for (Map.Entry<String, List<Integer>> e : quarterValue.entrySet()) {
            CompoundTag q = new CompoundTag();
            q.putString("name", e.getKey());
            q.putInt("value", median(e.getValue()));
            q.putInt("rent", median(quarterRents.getOrDefault(e.getKey(), List.of())));
            q.putInt("homes", e.getValue().size());
            quarters.add(q);
        }
        t.put("quarters", quarters);
        lots.sort((a, b) -> Integer.compare((int) b[1], (int) a[1]));
        ListTag lines = new ListTag();
        for (int i = 0; i < lots.size(); i++) {
            if (i >= 3 && i < lots.size() - 3) continue;
            Object[] l = lots.get(i);
            lines.add(StringTag.valueOf((i < 3 ? "Dear: " : "Cheap: ") + l[0] + " " + l[1] + "% (" + l[2] + ")"));
        }
        t.put("lots", lines);
        t.putString("cap", Landlords.capWords(village));
        t.putInt("let", Landlords.letCount(village));
        t.putString("median", String.format(Locale.ROOT, "%d", median(allRents(quarterRents))));
        return t;
    }

    private static List<Integer> allRents(Map<String, List<Integer>> m) {
        List<Integer> out = new ArrayList<>();
        for (List<Integer> l : m.values()) out.addAll(l);
        return out;
    }

    static int median(List<Integer> l) {
        if (l.isEmpty()) return 0;
        List<Integer> s = new ArrayList<>(l);
        s.sort(Integer::compare);
        return s.get(s.size() / 2);
    }

    /** "the north quarter", "the square": which part of the town a spot is in, as a folk would say it. */
    static String quarterOf(UUID village, BlockPos heart, BlockPos at) {
        int dx = at.getX() - heart.getX(), dz = at.getZ() - heart.getZ();
        int d = Math.max(Math.abs(dx), Math.abs(dz));
        if (d <= TownPlan.RING + TownPlan.LOT + 3) return "the square";
        String side = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? "east" : "west") : (dz > 0 ? "south" : "north");
        return (d > TownPlan.reach(2) ? "the outer " : "the ") + side + (d > TownPlan.reach(2) ? "" : " quarter");
    }
}
