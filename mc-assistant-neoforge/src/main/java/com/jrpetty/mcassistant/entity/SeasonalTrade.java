package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * [wpb] The year in the town's trade: what the seasons (Seasons) do to its prices and its hiring.
 *
 * <p><b>The season's want.</b> Each morning's prices (PriceIndex) head where the town's stock and its wants put them, and
 * the season moves the wants: the stoves want fuel in winter and the autumn lays it in (coal, charcoal and logs dearer), wool
 * and leather are wanted against the cold, fresh produce is scarce in winter and cheap the week after the harvest, the
 * baker's bread a little cheaper on the new grain, and seed wanted in the spring. About fifteen in the hundred either way at
 * most, through the same rule as every other price: a full store still makes coal cheap in winter, an empty one dear in
 * summer. The households' own fuel and larders already follow the year (Housekeeping), and the stores keep more coal back
 * for the winter (Fuel.low).
 *
 * <p><b>Harvest hands.</b> From the fifth day of summer to the fourth of autumn the fields post seasonal openings over their
 * usual (LabourMarket.post): half as many again as the town's farmers and one, three at most. Whoever is taken on to the
 * town's fields in that week and was not farming before it is a harvest hand, and the morning the harvest is in (the fifth
 * of autumn) every one still at it is let go, the chronicle told. The fields are not trimmed back to their share while the
 * harvest is on. The player's farm shifts pay a quarter more in the same week (ShiftRole.wageIn).
 *
 * <p><b>Winter work.</b> In winter the fields post no openings beyond what a famine makes essential, and the town posts one
 * at the indoor trade it is shortest of instead: the work goes inside with the folk.
 */
public final class SeasonalTrade {

    private SeasonalTrade() {}

    /** Harvest: the window's first day of the year (summer's fifth) and the morning it ends (autumn's fifth). */
    static final int HARVEST_FROM = Seasons.DAYS + 4, HARVEST_TO = Seasons.DAYS * 2 + 4;
    /** The most harvest hands taken on at once. */
    static final int MOST_HANDS = 3;
    /** The player's harvest rate on the farm shifts. */
    public static final double HARVEST_RATE = 1.25;

    private static final Map<UUID, Seasons.Season> FORCED = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<UUID, Integer> FORCED_DAY = new java.util.concurrent.ConcurrentHashMap<>();

    /** Tests: this town's day of the year taken as this (nought to twenty-seven), whatever its calendar says; -1 to let go. */
    public static void dayOfYearForTests(UUID village, int dayOfYear) {
        if (dayOfYear < 0) { FORCED_DAY.remove(village); FORCED.remove(village); return; }
        FORCED_DAY.put(village, dayOfYear);
        FORCED.put(village, Seasons.Season.values()[dayOfYear / Seasons.DAYS]);
    }

    public static void resetForTests() {
        FORCED.clear();
        FORCED_DAY.clear();
    }

    /** Does the year move this town's trade? Where the cycle is at work (in play: always; in the tests' plain towns when a test
     *  asks, or turns its calendar here). */
    static boolean active(@Nullable UUID village) {
        return village != null && (EconCycle.enabled() || FORCED_DAY.containsKey(village));
    }

    static int dayOfYear(UUID village, long day) {
        Integer f = FORCED_DAY.get(village);
        return f != null ? f : Seasons.dayOfYear(village, day);
    }

    public static Seasons.Season season(UUID village, long day) {
        return Seasons.Season.values()[dayOfYear(village, day) / Seasons.DAYS];
    }

    // ------------------------------------------------------------------ the season's want

    /** The kinds of ware the season moves. */
    enum Kind {
        FUEL("fuel", new double[]{ 0.95, 0.90, 1.07, 1.15 }),
        WARMTH("wool and leather", new double[]{ 0.97, 0.92, 1.03, 1.10 }),
        FRESH("fresh produce", new double[]{ 1.05, 0.96, 0.85, 1.15 }),
        BREAD("bread", new double[]{ 1.0, 1.0, 0.92, 1.05 }),
        SEED("seed", new double[]{ 1.12, 1.0, 0.95, 1.0 });

        final String words;
        /** The want against the usual, spring, summer, autumn, winter. */
        final double[] by;

        Kind(String words, double[] by) {
            this.words = words;
            this.by = by;
        }
    }

    /** What kind of ware this price's name is ("g:Coal"), or null if the season leaves it be. */
    @Nullable
    static Kind kindOf(String key) {
        return switch (key) {
            case "g:Coal", "g:Charcoal", "g:Logs" -> Kind.FUEL;
            case "g:Wool", "g:Leather" -> Kind.WARMTH;
            case "g:Carrots", "g:Potatoes", "g:Beetroot", "g:Apples", "g:Melon", "g:Berries", "g:Pumpkins", "g:Wheat", "g:Eggs" -> Kind.FRESH;
            case "g:Bread", "g:Baked potato" -> Kind.BREAD;
            default -> key.startsWith("w:") && key.contains("seeds") ? Kind.SEED : null;
        };
    }

    /** The season's weight on where this price heads (1: none): the want of it this season against the usual. */
    public static double weight(UUID village, long day, String key) {
        Kind k = kindOf(key);
        return k == null || !active(village) ? 1.0 : k.by[season(village, day).ordinal()];
    }

    /** Why the season moves it, for the price's "why": "winter: fuel for the stoves". */
    static String why(UUID village, long day, String key) {
        Kind k = kindOf(key);
        if (k == null) return "";
        Seasons.Season s = season(village, day);
        boolean up = k.by[s.ordinal()] > 1;
        return switch (k) {
            case FUEL -> up ? s.word + ": fuel for the stoves" : s.word + ": few stoves lit";
            case WARMTH -> up ? s.word + ": wanted against the cold" : s.word + ": little call for it";
            case FRESH -> up ? s.word + ": little growing" : s.word + ": the harvest in";
            case BREAD -> up ? s.word + ": last year's grain" : s.word + ": the new grain";
            case SEED -> up ? s.word + ": planting time" : s.word;
        };
    }

    /** The season's effects on the prices in words, dearer first: {"Fuel", "+15"}... */
    static List<String[]> effects(UUID village, long day) {
        List<String[]> out = new ArrayList<>();
        int s = season(village, day).ordinal();
        List<Kind> kinds = new ArrayList<>(List.of(Kind.values()));
        kinds.sort((a, b) -> Double.compare(b.by[s], a.by[s]));
        for (Kind k : kinds) {
            int pct = (int) Math.round((k.by[s] - 1) * 100);
            if (pct != 0) out.add(new String[]{ k.words, (pct > 0 ? "+" : "") + pct });
        }
        return out;
    }

    /** The stores' coal kept back against the season (Fuel.low): a half more in winter, a quarter more in the autumn. */
    public static double fuelFactor(@Nullable UUID village) {
        if (village == null || Villages.get(village) == null || !active(village)) return 1.0;
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return 1.0;
        Seasons.Season s = season(village, server.overworld().getDayTime() / 24000L);
        return s == Seasons.Season.WINTER ? 1.5 : s == Seasons.Season.AUTUMN ? 1.25 : 1.0;
    }

    // ------------------------------------------------------------------ harvest hands

    /** Is the harvest on (summer's fifth to autumn's fourth)? */
    public static boolean harvestNow(UUID village, long day) {
        if (!active(village)) return false;
        int d = dayOfYear(village, day);
        return d >= HARVEST_FROM && d < HARVEST_TO;
    }

    /** Is the harvest on now, by the server's clock (the player's shifts)? */
    public static boolean harvestNow(@Nullable UUID village) {
        var server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        return village != null && server != null && harvestNow(village, server.overworld().getDayTime() / 24000L);
    }

    /** The fields kept from being trimmed back to their share while the harvest is on (LabourMarket.layoffs). */
    static boolean keepsHands(UUID village, StationTask t, long day) {
        return t == StationTask.FARM && harvestNow(village, day);
    }

    static CompoundTag state(UUID village) {
        return Accounts.sub(EconRegion.data(village), "harvest");
    }

    /** The town's own farm hands just now (on its terms, at the fields). */
    static List<VillageFolkEntity> townFarmers(UUID id, LabourBook.Town tw, List<VillageFolkEntity> folk) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (VillageFolkEntity f : folk) {
            if (f.stationTask() != StationTask.FARM) continue;
            LabourBook.Contract c = tw.contracts.get(f.getUUID());
            if (c != null && c.employer.equals(LabourMarket.employerFor(StationTask.FARM)) && c.leaving < 0) out.add(f);
        }
        return out;
    }

    /**
     * The morning's look at the harvest hands (LabourMarket.layoffs, first): the harvest's regulars written down on its first
     * morning, every hand at the town's fields since who was not among them marked a harvest hand, and the morning the harvest
     * is in, every one still at it let go.
     */
    static void hands(ServerLevel level, Villages.Village v, LabourBook.Town tw, List<VillageFolkEntity> folk, long day) {
        UUID id = v.id();
        if (!active(id)) return;
        CompoundTag s = state(id);
        int year = Seasons.year(id, day);
        if (harvestNow(id, day)) {
            if (s.getInt("year") != year || !s.getBoolean("on")) {
                ListTag reg = new ListTag();
                for (VillageFolkEntity f : folk) if (f.stationTask() == StationTask.FARM) reg.add(StringTag.valueOf(f.getUUID().toString()));
                s.put("regulars", reg);
                s.put("hands", new ListTag());
                s.putInt("year", year);
                s.putBoolean("on", true);
                s.putInt("taken", 0);
                Accounts.dirty();
            }
            mark(id, tw, folk);
            return;
        }
        if (!s.getBoolean("on")) return;
        mark(id, tw, folk);                                        // anybody taken on since the last look
        s.putBoolean("on", false);
        Set<String> hands = new HashSet<>();
        for (Tag t : s.getList("hands", Tag.TAG_STRING)) hands.add(t.getAsString());
        int let = 0;
        for (VillageFolkEntity f : townFarmers(id, tw, folk)) {
            if (!hands.contains(f.getUUID().toString())) continue;
            LabourMarket.layOff(level, v, tw, f, LabourMarket.employerFor(StationTask.FARM), "the harvest is in, and the fields need no extra hands till next year", day);
            let++;
        }
        s.putInt("let", let);
        s.putLong("letDay", day);
        Accounts.add(s, "letAll", let);
        s.put("hands", new ListTag());
        Accounts.dirty();
        if (let > 0) Villages.tell(id, day, "the harvest is in: " + Confidence.count(let, "harvest hand").toLowerCase(Locale.ROOT) + " let go from the fields till next year");
    }

    private static void mark(UUID id, LabourBook.Town tw, List<VillageFolkEntity> folk) {
        CompoundTag s = state(id);
        Set<String> reg = new HashSet<>(), hands = new HashSet<>();
        for (Tag t : s.getList("regulars", Tag.TAG_STRING)) reg.add(t.getAsString());
        ListTag l = s.getList("hands", Tag.TAG_STRING);
        for (Tag t : l) hands.add(t.getAsString());
        for (VillageFolkEntity f : townFarmers(id, tw, folk)) {
            String k = f.getUUID().toString();
            if (reg.contains(k) || hands.contains(k)) continue;
            l.add(StringTag.valueOf(k));
            hands.add(k);
            Accounts.add(s, "taken", 1);
            Accounts.add(s, "takenAll", 1);
            f.brain("taken on as a harvest hand at the town's fields");
        }
        s.put("hands", l);
        Accounts.dirty();
    }

    /** The harvest hands at the fields now. */
    public static int handsNow(UUID village) {
        return state(village).getList("hands", Tag.TAG_STRING).size();
    }

    /**
     * The season's openings (LabourMarket.post, after the town's own): harvest hands over the fields' usual while the harvest
     * is on; in winter the fields' openings withdrawn (but what a famine makes essential) and one posted at the indoor trade
     * the town is shortest of.
     */
    static void openings(UUID id, List<VillageFolkEntity> folk, Map<String, Integer> want, Set<String> essential, long day) {
        if (!active(id)) return;
        String farm = LabourMarket.employerFor(StationTask.FARM) + "|" + StationTask.FARM.name();
        Seasons.Season season = season(id, day);
        if (harvestNow(id, day)) {
            int farmers = 0;
            for (VillageFolkEntity f : folk) if (f.stationTask() == StationTask.FARM) farmers++;
            if (farmers == 0 && !Villages.wants(id, StationTask.FARM)) return;
            // [harvest440] Not for a harvest nobody can eat: a city with a hundred and twenty thousand carrots and potatoes put by, and three times the
            // farmers its shape called for, took on two more every harvest, off the shop and the tailor's.
            if (farmers > 0 && Villages.glut(id, StationTask.FARM) <= 0.5) return;
            int target = Math.min(MOST_HANDS, (farmers + 1) / 2 + 1);
            int open = target - handsNow(id);
            if (open > 0) want.merge(farm, open, Integer::sum);
            return;
        }
        if (season != Seasons.Season.WINTER) return;
        if (!essential.contains(farm)) want.remove(farm);
        StationTask best = null;
        double shortest = 0;
        for (StationTask t : StationTask.values()) {
            if (!t.isCraft() || LabourMarket.APPOINTED.contains(t) || !Villages.wants(id, t) || !Villages.craftReady(id, t)) continue;
            double sh = Villages.share(id, t);
            if (best == null || sh < shortest) { best = t; shortest = sh; }
        }
        if (best != null && shortest < 1.0) {
            String key = LabourMarket.employerFor(best) + "|" + best.name();
            if (!want.containsKey(key)) want.put(key, 1);
        }
    }

    // ------------------------------------------------------------------ the dashboard

    /** The season's part of the Economy page. */
    static CompoundTag report(UUID id, long day) {
        CompoundTag t = new CompoundTag();
        Seasons.Season s = season(id, day);
        t.putString("season", s.cap());
        t.putInt("seasonN", s.ordinal());
        t.putInt("dayIn", dayOfYear(id, day) % Seasons.DAYS + 1);
        ListTag eff = new ListTag();
        for (String[] e : effects(id, day)) {
            CompoundTag r = new CompoundTag();
            r.putString("what", e[0]);
            r.putString("pct", e[1]);
            eff.add(r);
        }
        t.put("effects", eff);
        CompoundTag h = state(id);
        boolean on = harvestNow(id, day);
        t.putBoolean("harvest", on);
        t.putInt("hands", handsNow(id));
        t.putInt("taken", h.getInt("taken"));
        t.putInt("let", h.getInt("let"));
        int d = dayOfYear(id, day);
        String hiring;
        if (on) hiring = "The harvest is on: the fields are taking on hands (" + handsNow(id) + " at it now), till autumn's fifth day.";
        else if (d < HARVEST_FROM) hiring = "The harvest hands are taken on from summer's fifth day" + (d >= Seasons.DAYS ? " (in " + (HARVEST_FROM - d) + " days)." : ".");
        else if (s == Seasons.Season.WINTER) hiring = "Winter: the fields take nobody on, and the work goes indoors to the trades.";
        else hiring = "The harvest is in" + (h.getInt("let") > 0 ? ": " + Confidence.count(h.getInt("let"), "hand").toLowerCase(Locale.ROOT) + " let go from the fields." : ".");
        t.putString("hiring", hiring);
        t.putString("fuel", s == Seasons.Season.WINTER ? "The stores keep half as much coal again for the stoves."
            : s == Seasons.Season.AUTUMN ? "The stores lay in a quarter more coal for the winter." : "");
        return t;
    }

    // ------------------------------------------------------------------ tests

    /** Tests: the harvest's look at the hands now. */
    public static void handsForTests(ServerLevel level, Villages.Village v, long day) {
        LabourBook.Town tw = LabourBook.town(v.id());
        hands(level, v, tw, LabourMarket.grown(v.id()), day);
    }

    /** Tests: {taken this harvest, let go at its end, hands now}. */
    public static int[] countsForTests(UUID village) {
        CompoundTag s = state(village);
        return new int[]{ s.getInt("taken"), s.getInt("let"), handsNow(village) };
    }
}
