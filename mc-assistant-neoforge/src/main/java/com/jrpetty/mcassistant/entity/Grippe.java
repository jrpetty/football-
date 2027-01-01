package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [services] The winter sickness: a grippe, once or twice a winter (Seasons), brought in off the road by somebody back from
 * a neighbour's market. It runs the course of a cold (Health: half pace, laid up, the healer's round), only longer (two to
 * four days) and more catching, and it goes by contact, reckoned each morning for every folk not yet had it this time:
 * <ul>
 * <li><b>home</b>: whoever is sick under the same roof;</li>
 * <li><b>school</b>: the sick pupils, while the school is open (Appropriations: the leader may shut it);</li>
 * <li><b>the tavern</b>: the sick who are up and about of an evening, while it is open (likewise);</li>
 * <li><b>work</b>: the sick at the same trade who are at their work, not in bed (sick pay keeps them in bed);</li>
 * <li><b>the well</b>: the sick who draw from the same well or fountain (the nearest to home), less where the streets'
 *     department keeps the wells clean;</li>
 * <li><b>the market</b>: a little, from anybody sick and about.</li>
 * </ul>
 * Crowding (more folk than beds) makes it worse; the health department's level makes it both less catching and shorter
 * (ServicesMath). The very frail (eighty and over, or seventy and over on a poor diet) run a small risk of not getting over
 * it, smaller with the healer at their bedside and with health well paid for; never a child. Such a death goes in the
 * books and the chronicle plainly (Mishap.GRIPPE), and the folk are sorry. An outbreak is over when nobody has had it two
 * mornings running; the chronicle has its count. Kept with the town's civic books (Civics, "grippe").
 */
public final class Grippe {

    private Grippe() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** Its length, in ticks of its own: two to four days. */
    static final int LEAST = 48000, MOST = 96000;
    /** Laid up for the first half-day of it. */
    static final long LAID_UP = 12000L;
    /**
     * Contact weights: each sick contact, by where. [grippe448] Half what they were: each of the sick gave it to four others before it was over its own,
     * and on the fourth day of an outbreak ninety-four of Willowplain's three hundred were in bed at once, the mine and the streets empty. Now it is
     * one or two others: some sneezing neighbours for a fortnight, most of a family in bed, and the town at its work round them.
     */
    static final double HOME = 0.28, SCHOOL = 0.07, TAVERN = 0.022, WORK = 0.035, WELL = 0.017, MARKET = 0.0035;
    /** The odds a frail folk does not pull through, before the health level and the healer. */
    static final double FRAIL_RISK = 0.05;

    static CompoundTag book(UUID village) {
        return Civics.sub(Civics.town(village), "grippe");
    }

    /** Is the sickness going round the town now? */
    public static boolean active(@Nullable UUID village) {
        return village != null && book(village).getBoolean("on");
    }

    public static int outbreaksThisYear(UUID village, long day) {
        CompoundTag b = book(village);
        return b.getInt("year") == Seasons.year(village, day) ? b.getInt("n") : 0;
    }

    public static boolean has(VillageFolkEntity f) {
        Health.State s = f.health();
        return s != null && s.ill() && s.grippe;
    }

    /** The share of the town's folk down with it now. */
    public static double sickShare(UUID village) {
        int all = 0, sick = 0;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || f.isShowcase()) continue;
            all++;
            if (has(f)) sick++;
        }
        return all == 0 ? 0 : sick / (double) all;
    }

    public static int sickNow(UUID village) {
        int n = 0;
        for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity f && has(f)) n++;
        return n;
    }

    /** Cases caught in the last seven days. */
    public static int casesThisWeek(UUID village, long day) {
        int n = 0;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (a instanceof VillageFolkEntity f && f.health() != null && f.health().grippe && day - f.health().caughtDay < 7) n++;
        }
        return n;
    }

    // ------------------------------------------------------------------ the morning

    /** Once a morning (Health.tick): it arrives, or it goes round, or it is over; and the frail it was too much for. */
    static void daily(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (!Health.coldsHere(id, day) && arriveForTests == null) return;
        CompoundTag b = book(id);
        if (!b.getBoolean("on")) {
            if (mayArrive(level, id, day)) arrive(level, v, day, null);
            return;
        }
        spread(level, v, day);
        frail(level, v, day);
        if (sickNow(id) == 0) {
            int quiet = b.getInt("quiet") + 1;
            b.putInt("quiet", quiet);
            if (quiet >= 2) over(level, v, day);
        } else {
            b.putInt("quiet", 0);
        }
        Civics.changed();
    }

    /** Tests: always arrive (true), never (false), or as the winter has it (null). */
    private static volatile Boolean arriveForTests;

    public static void arriveForTests(@Nullable Boolean on) { arriveForTests = on; }

    /** Winter, the town settled, and not twice already this year: likely in the first days, rarer for a second. */
    static boolean mayArrive(ServerLevel level, UUID village, long day) {
        if (arriveForTests != null) return arriveForTests;
        if (Seasons.season(village, day) != Seasons.Season.WINTER) return false;
        int n = outbreaksThisYear(village, day);
        if (n >= 2) return false;
        return level.getRandom().nextDouble() < (n == 0 ? 0.22 : 0.05);
    }

    /** It comes in with somebody back from the road (the tests may name who). */
    static void arrive(ServerLevel level, Villages.Village v, long day, @Nullable VillageFolkEntity carrier) {
        UUID id = v.id();
        CompoundTag b = book(id);
        int year = Seasons.year(id, day);
        if (b.getInt("year") != year) { b.putInt("year", year); b.putInt("n", 0); }
        b.putInt("n", b.getInt("n") + 1);
        b.putBoolean("on", true);
        b.putLong("from", day);
        b.putInt("cases", 0);
        b.putInt("deaths", 0);
        b.putInt("quiet", 0);
        b.putString("had", "");
        if (carrier == null) {
            List<VillageFolkEntity> grown = Civics.grown(id);
            grown.removeIf(f -> f.isElder() || f.health() == null || f.health().ill());
            if (grown.isEmpty()) return;
            grown.sort((x, y) -> Integer.compare(road(y), road(x)));
            carrier = grown.get(level.getRandom().nextInt(Math.min(3, grown.size())));
        }
        Villages.Village there = DutyBook.neighbour(v);
        String from = there != null ? "back from " + Villages.name(there.id()) + "'s market" : "back off the road";
        fallIll(level, carrier, "brought it home " + from, day);
        Villages.tell(id, day, "The winter grippe has come to town, " + carrier.displayNameCap() + " " + from + " with it");
        Civics.changed();
    }

    /** How much a folk is on the road (the haulers, the traders, the scouts first). */
    static int road(VillageFolkEntity f) {
        StationTask t = f.stationTask();
        return (t == StationTask.HAUL || t == StationTask.SCOUT ? 3 : 0) + (t == StationTask.SHOP || t == StationTask.STORE ? 2 : 0)
            + Math.floorMod(f.getUUID().hashCode(), 2);
    }

    /** It goes round: each folk not yet had it, by its contacts with the sick this morning. Returns how many caught it. */
    static int spread(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        RandomSource r = level.getRandom();
        List<VillageFolkEntity> all = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(id)) if (a instanceof VillageFolkEntity f && !f.isShowcase() && f.isAlive() && f.health() != null) all.add(f);
        List<VillageFolkEntity> sick = new ArrayList<>();
        for (VillageFolkEntity f : all) if (has(f)) sick.add(f);
        if (sick.isEmpty()) return 0;
        // Where each is: its home, its well, its trade, at school.
        Map<VillageFolkEntity, Object> home = new HashMap<>();
        Map<VillageFolkEntity, BlockPos> well = new HashMap<>();
        List<Ledger.Building> wells = new ArrayList<>();
        for (Ledger.Building b : Ledger.buildings(id)) if (b.structure().equals("well") || b.structure().equals("fountain")) wells.add(b);
        for (VillageFolkEntity f : all) {
            Homes.Home h = Homes.homeOf(id, f.getUUID());
            BlockPos at = h != null ? h.anchor : f.bedPos() != null ? f.bedPos() : f.blockPosition();
            home.put(f, h != null ? h.anchor : new BlockPos(at.getX() >> 3, 0, at.getZ() >> 3));
            BlockPos best = null;
            for (Ledger.Building b : wells) if (best == null || b.anchor().distSqr(at) < best.distSqr(at)) best = b.anchor();
            well.put(f, best);
        }
        boolean school = School.stands(id) && !Appropriations.noLessons(id, day) && !SchoolDays.noSchool(id, day);
        boolean tavern = Tavern.of(id) != null && !Appropriations.tavernShut(id, day);
        double health = Appropriations.level(id, Appropriations.Dept.HEALTH);
        double streets = Appropriations.level(id, Appropriations.Dept.STREETS);
        double wellW = WELL * Math.max(0.3, Math.min(1.2, 1.5 - 0.8 * streets));
        int beds = Math.max(1, Villages.housing(id));
        double crowd = Math.max(1.0, Math.min(1.6, Villages.headcount(id) / (double) beds));
        double scale = ServicesMath.spreadFactor(health) * crowd * spreadForTests;
        String had = book(id).getString("had");
        int caught = 0, year = Seasons.year(id, day);
        // [grippe428] How many go to each place, and how many of them are sick and about: one meets a few of them, not all.
        Map<Object, int[]> places = new HashMap<>();
        for (VillageFolkEntity f : all) {
            boolean about = has(f) && !Health.laidUp(f);
            for (Object p : goes(f, well.get(f), school, tavern, day)) {
                int[] n = places.computeIfAbsent(p, k -> new int[3]);
                n[0]++;
                if (about) n[1]++;
                if (has(f)) n[2]++;
            }
        }
        for (VillageFolkEntity f : all) {
            if (has(f) || had.contains(f.getUUID().toString().substring(0, 8))) continue;
            if (!ServicesMath.takes(f.getUUID().getLeastSignificantBits(), year, all.size())) continue;
            double x = 0;
            for (VillageFolkEntity s : sick) if (home.get(s).equals(home.get(f))) x += HOME;
            for (Object p : goes(f, well.get(f), school, tavern, day)) {
                int[] n = places.getOrDefault(p, new int[3]);
                if (p.equals("school")) x += ServicesMath.contact(SCHOOL, n[2], n[0], 8);
                else if (p.equals("tavern")) x += ServicesMath.contact(TAVERN, n[1], n[0], 8);
                else if (p.equals("market")) x += ServicesMath.contact(MARKET, n[1], n[0], 30);
                else if (p instanceof StationTask) x += ServicesMath.contact(WORK, n[1], n[0], 5);
                else x += ServicesMath.contact(wells.isEmpty() ? WELL * 0.5 : wellW, n[2], n[0], 8);
            }
            if (r.nextDouble() >= ServicesMath.catchChance(x, scale)) continue;
            VillageFolkEntity from = sick.get(r.nextInt(sick.size()));
            fallIll(level, f, home.get(from).equals(home.get(f)) ? "from " + from.displayNameCap() + " at home" : "going round the town", day);
            caught++;
        }
        return caught;
    }

    /** The places a folk goes among others of a day: its trade, the school or the tavern, its well, the market. */
    private static List<Object> goes(VillageFolkEntity f, @Nullable BlockPos well, boolean school, boolean tavern, long day) {
        List<Object> out = new ArrayList<>();
        out.add("market");
        out.add(well == null ? "no well" : well);
        if (f.isBaby()) {
            if (school && School.schoolAge(f, day)) out.add("school");
            return out;
        }
        if (tavern) out.add("tavern");
        if (f.stationTask() != StationTask.NONE) out.add(f.stationTask());
        return out;
    }

    /** Down with it: the cold's course, longer, the first half-day in bed; the frail's risk weighed now. */
    static void fallIll(ServerLevel level, VillageFolkEntity f, String how, long day) {
        Health.State s = f.health();
        RandomSource r = f.getRandom();
        UUID id = f.ownerId();
        s.cold = Appropriations.illLength(id, LEAST + r.nextInt(MOST - LEAST + 1));
        s.grippe = true;
        s.caughtDay = day;
        s.how = how;
        s.tended = 0L;
        s.tendedBy = "";
        s.tendedWith = "";
        if (!(f.stationTask() == StationTask.GUARD && f.onWatch())) {
            s.laidUntil = level.getGameTime() + LAID_UP;
            s.laidFor = "cold";
        }
        int age = f.ageYears();
        boolean frailNow = !f.isBaby() && (age >= 80 || age >= 70 && f.dietPercent() < 50);
        double risk = FRAIL_RISK * Math.max(0.3, Math.min(1.5, 1.5 - 0.8 * Appropriations.level(id, Appropriations.Dept.HEALTH))) * frailForTests;
        s.grave = frailNow && r.nextDouble() < risk;
        f.persona().remember(day, "I came down with the winter grippe, " + how, -3);
        if (!f.isSleeping()) {
            Health.sneeze(level, f);
            Health.say(f, FolkTalk.pick(r, "Oh, this isn't a cold. This is the grippe.", "Everything aches. Even my hair.",
                "I'm going to bed and I may be some time.", "Shivering in front of the fire. That's how you know.",
                "My head weighs more than the rest of me.", "If anybody needs me, don't."));
        }
        if (id != null) {
            Health.book(id, day).caught++;
            CompoundTag b = book(id);
            b.putInt("cases", b.getInt("cases") + 1);
            String had = b.getString("had");
            if (had.length() < 4000) b.putString("had", had + f.getUUID().toString().substring(0, 8) + ";");
        }
        f.refreshMood();
        LOG.info("[MCA-GRIPPE] {} of {} has the grippe ({}){}", f.displayNameCap(), Villages.name(id), how, s.grave ? ", gravely" : "");
    }

    /** The frail it was too much for: two days in, unless the healer's care has pulled them through. */
    static void frail(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        for (AssistantEntity a : new ArrayList<>(Villages.folkOf(id))) {
            if (!(a instanceof VillageFolkEntity f) || !has(f) || !f.health().grave || day - f.health().caughtDay < 2) continue;
            Health.State s = f.health();
            if (s.tendedTimes > 0 && level.getRandom().nextBoolean()) {
                s.grave = false;
                f.persona().remember(day, "I pulled through the grippe, with " + (s.tendedBy.isEmpty() ? "somebody" : s.tendedBy) + " sitting up with me", 4);
                continue;
            }
            CompoundTag b = book(id);
            b.putInt("deaths", b.getInt("deaths") + 1);
            LOG.info("[MCA-GRIPPE] {} of {} did not get over the grippe, aged {}", f.displayNameCap(), Villages.name(id), f.ageYears());
            f.passAway(Mishap.GRIPPE);
        }
    }

    static void over(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        CompoundTag b = book(id);
        b.putBoolean("on", false);
        b.putLong("last", day);
        int cases = b.getInt("cases"), deaths = b.getInt("deaths");
        Villages.tell(id, day, "The winter grippe has run its course: " + cases + (cases == 1 ? " case" : " cases")
            + (deaths > 0 ? ", and " + deaths + " of the old it was too much for" : ", and everybody got over it"));
        Civics.changed();
    }

    /** The outbreak's count for the Services page: {on, since, cases, deaths, sick now}. */
    public static long[] summary(UUID village) {
        CompoundTag b = book(village);
        return new long[]{ b.getBoolean("on") ? 1 : 0, b.getLong("from"), b.getInt("cases"), b.getInt("deaths"), sickNow(village) };
    }

    // ------------------------------------------------------------------ the tests

    private static volatile double spreadForTests = 1.0, frailForTests = 1.0;

    public static void resetForTests() {
        arriveForTests = null;
        spreadForTests = 1.0;
        frailForTests = 1.0;
    }

    /** Tests: the contact model scaled (1 as the game has it). */
    public static void spreadScaleForTests(double s) { spreadForTests = s; }

    /** Tests: the frail's risk scaled (0 for none, a large number for certain). */
    public static void frailScaleForTests(double s) { frailForTests = s; }

    public static void arriveNowForTests(ServerLevel level, Villages.Village v, VillageFolkEntity carrier) {
        arrive(level, v, Civics.day(level), carrier);
    }

    public static void fallIllForTests(ServerLevel level, VillageFolkEntity f) {
        fallIll(level, f, "in a test", Civics.day(level));
    }

    public static int spreadForTests(ServerLevel level, Villages.Village v) {
        return spread(level, v, Civics.day(level));
    }

    public static void frailForTests(ServerLevel level, Villages.Village v, long day) {
        frail(level, v, day);
    }

    /** Tests: everybody well again, and nobody counted as having had it. */
    public static void cureAllForTests(UUID village) {
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (a instanceof VillageFolkEntity f && f.health() != null) {
                f.health().cold = 0;
                f.health().grippe = false;
                f.health().grave = false;
                f.health().laidUntil = 0L;
            }
        }
        book(village).putString("had", "");
    }

    public static boolean graveForTests(VillageFolkEntity f) {
        return f.health() != null && f.health().grave;
    }

    public static void endForTests(UUID village) {
        book(village).putBoolean("on", false);
        book(village).putString("had", "");
    }
}
