package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [social] Why people want to live here: the town as word of it goes about on the road, reckoned each morning from what is
 * really so (StreetAmenities's round), and what it does to the town's growth.
 *
 * <p><b>The reckoning</b> starts at 50 and adds what the town has and takes off what it lacks:
 * <ul>
 * <li><b>food</b>: plenty +8, steady +3, short -10, famine -20 (Leader.plan);</li>
 * <li><b>work</b>: nobody idle +5, a crowd idle -8; openings going +3;</li>
 * <li><b>homes</b>: three beds or more to spare +5, none -6;</li>
 * <li><b>happiness</b>: (contentment - 50) / 3, so -16 to +16;</li>
 * <li><b>safety</b>: the safety reading (Contentment: the wall, the watch, no deaths, no alarm) -6 to +4;</li>
 * <li><b>crime</b>: no case these four weeks +2; up to one for every ten folk 0; up to two and a half -4; more -8 (Crime);</li>
 * <li><b>cleanliness</b>: little lying in the streets +4, a mess -6; the bins +1 each to +3; the streets well funded +2;</li>
 * <li><b>amenities</b>: seats out of doors (benches, picnic and café tables) to +8 for a seat for every two folk; parks +3
 *     each to +8; the café, the tavern, a diner +3, +3, +2 when open; drinking fountains +2 each to +4; a football pitch +3;
 *     planters +1 for every four to +3; a notice pillar +1;</li>
 * <li><b>social life</b>: friends, two or more a head +5, one +2, none -2; folk out on outings yesterday, one for every
 *     two folk or more +3.</li>
 * </ul>
 * Kept between 0 and 100.
 *
 * <p><b>What it does.</b> The gap between one household drawn here and the next (Settlers.drawGap) is multiplied by
 * {@link #drawScale}: 1.0 at 50, down to 0.35 at 100 (nearly three times as fast), up to 2.5 at 0. The gap between births
 * (Villages.mayBirth) by {@link #birthScale}: 1.0 at 50, 0.5 at 100, 2.0 at 0. A town fed, in work, housed and content
 * reckons over 50 before it has a bench to its name, so a healthy town is never slowed; a great habitat booms. Until a
 * town's first morning is reckoned, both are 1.0.
 *
 * <p>The board's Living page shows the reckoning part by part ({@link #report}).
 */
public final class Attractiveness {

    private Attractiveness() {}

    /** One part of the reckoning: its name, its points, and why. */
    public record Part(String name, int points, String why) {}

    /** A town's reckoning: its score, its parts, and the day it was made. */
    public record Reading(int score, List<Part> parts, long day) {}

    private static final Map<UUID, Reading> BOOK = new ConcurrentHashMap<>();

    public static void resetForTests() {
        BOOK.clear();
    }

    /** The town's last reckoning, or null before its first morning. */
    @Nullable
    public static Reading of(@Nullable UUID village) {
        return village == null ? null : BOOK.get(village);
    }

    /** The multiplier on the gap between households drawn here (Settlers.drawGap). */
    public static double drawScale(@Nullable UUID village) {
        Reading r = of(village);
        return r == null ? 1.0 : drawScaleAt(r.score());
    }

    /** The multiplier on the gap between births (Villages.mayBirth). */
    public static double birthScale(@Nullable UUID village) {
        Reading r = of(village);
        return r == null ? 1.0 : birthScaleAt(r.score());
    }

    public static double drawScaleAt(int score) {
        int s = Math.max(0, Math.min(100, score));
        return s >= 50 ? 1.0 - (s - 50) / 50.0 * 0.65 : 1.0 + (50 - s) / 50.0 * 1.5;
    }

    public static double birthScaleAt(int score) {
        int s = Math.max(0, Math.min(100, score));
        return s >= 50 ? 1.0 - (s - 50) / 50.0 * 0.5 : 1.0 + (50 - s) / 50.0;
    }

    /** Reckoned now, and kept as the town's reading till the next. */
    public static Reading reckon(ServerLevel level, Villages.Village v) {
        Reading r = read(level, v);
        BOOK.put(v.id(), r);
        return r;
    }

    /** The town's habitat as it stands, part by part (not kept). */
    public static Reading read(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        List<Part> parts = new ArrayList<>();
        // Food.
        Leader.Plan plan = Leader.plan(id);
        switch (plan) {
            case PLENTY -> parts.add(new Part("Food", 8, "food to spare"));
            case STEADY -> parts.add(new Part("Food", 3, "fed, steadily"));
            case SHORT -> parts.add(new Part("Food", -10, "on short commons"));
            case FAMINE -> parts.add(new Part("Food", -20, "a famine"));
            default -> parts.add(new Part("Food", 0, "the larder kept for a siege"));
        }
        // Work and homes.
        int grown = 0, idle = 0;
        for (AssistantEntity a : Villages.folkOf(id)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || f.isShowcase()) continue;
            grown++;
            if (f.stationTask() == AssistantEntity.StationTask.NONE && !f.isHired() && !f.lines().retired()) idle++;
        }
        if (grown > 0 && idle == 0) parts.add(new Part("Work", 5, "everybody in work"));
        else if (idle > Math.max(2, grown / 8)) parts.add(new Part("Work", -8, idle + " standing idle"));
        else parts.add(new Part("Work", 2, "work for nearly all"));
        int open = 0;
        for (JobMarket.Opening o : JobMarket.openings(id)) if (o.state == JobMarket.State.OPEN) open++;
        if (open > 0) parts.add(new Part("Jobs going", 3, open + (open == 1 ? " opening" : " openings") + " on the job board"));
        int heads = Villages.headcount(id), spare = Villages.housing(id) - heads;
        if (spare >= 3) parts.add(new Part("Homes", 5, spare + " beds to spare"));
        else if (spare <= 0) parts.add(new Part("Homes", -6, "no room for one more"));
        else parts.add(new Part("Homes", 1, "a bed or two to spare"));
        // Happiness and safety.
        Contentment.View view = Contentment.of(level, id);
        parts.add(new Part("Happiness", Math.round((view.score() - 50) / 3.0f), "contentment " + view.score() + " (" + view.word() + ")"));
        int safe = view.safety();
        parts.add(new Part("Safety", safe >= 8 ? 4 : safe >= 5 ? 1 : safe >= 3 ? -2 : -6, "safety " + safe + " of 10"));
        // Crime: the town's cases these four weeks (Crime.month: the watch's and the detective's), for its size.
        int crimes = Crime.month(id, level.getDayTime() / 24000L)[0];
        double crimeRate = crimes * 10.0 / Math.max(1, heads);
        if (crimes == 0) parts.add(new Part("Crime", 2, "none these four weeks"));
        else parts.add(new Part("Crime", crimeRate <= 1.0 ? 0 : crimeRate <= 2.5 ? -4 : -8,
            crimes + (crimes == 1 ? " case" : " cases") + " these four weeks"));
        // Cleanliness.
        CompoundTag sweep = new CompoundTag();
        try {
            Sweepers.report(level, v, sweep);
        } catch (RuntimeException ignored) {
            // the sweepers' look could not run (an unloaded street): counted as tidy enough
        }
        int lying = sweep.getInt("lying");
        parts.add(new Part("Clean streets", lying <= 10 ? 4 : lying <= 40 ? 0 : -6, lying + " things lying about"));
        int bins = StreetAmenities.count(id, StreetAmenities.BIN);
        if (bins > 0) parts.add(new Part("Litter bins", Math.min(3, bins), bins + (bins == 1 ? " bin" : " bins")));
        double streets = Appropriations.level(id, Appropriations.Dept.STREETS);
        if (streets >= 1.0) parts.add(new Part("Streets funded", 2, Math.round(streets * 100) + "% of need"));
        // Amenities.
        int seats = StreetAmenities.seats(id);
        if (seats > 0) parts.add(new Part("Seats out of doors", Math.min(8, (int) Math.round(seats * 16.0 / Math.max(10, heads))), seats + " benches and chairs"));
        int parks = Park.parks(id).size();
        if (parks > 0) parts.add(new Part("Parks", Math.min(8, parks * 3), parks + (parks == 1 ? " park" : " parks")));
        if (Villages.builtAt(id, "cafe") != null && Cafe.open(id, "cafe")) parts.add(new Part("The café", 3, "open"));
        if (Tavern.of(id) != null && !LawBook.dry(id)) parts.add(new Part("The tavern", 3, "open of an evening"));
        if (Villages.builtAt(id, "restaurant") != null) parts.add(new Part("A diner", 2, "a restaurant to eat out at"));
        int fountains = StreetAmenities.count(id, StreetAmenities.FOUNTAIN) + (Villages.builtAt(id, "fountain") != null ? 1 : 0);
        if (fountains > 0) parts.add(new Part("Fountains", Math.min(4, fountains * 2), fountains + (fountains == 1 ? " fountain" : " fountains")));
        if (Villages.builtAt(id, "pitch") != null) parts.add(new Part("Football pitch", 3, "matches every rest day"));
        int planters = StreetAmenities.count(id, StreetAmenities.PLANTER);
        if (planters >= 4) parts.add(new Part("Flowers", Math.min(3, planters / 4), planters + " planters"));
        if (StreetAmenities.count(id, StreetAmenities.PILLAR) > 0) parts.add(new Part("Notice pillar", 1, "the bills to read"));
        // Social life.
        int friends = 0;
        for (AssistantEntity a : Villages.folkOf(id)) if (a instanceof VillageFolkEntity f && !f.isBaby()) friends += f.life().friends().size();
        double each = grown == 0 ? 0 : friends / (double) grown;
        parts.add(new Part("Friendships", each >= 2 ? 5 : each >= 1 ? 2 : each > 0 ? 0 : -2, String.format(java.util.Locale.ROOT, "%.1f friends a head", each)));
        int out = 0;
        for (int n : Outings.yesterday(id).values()) out += n;
        if (grown > 0 && out * 2 >= grown) parts.add(new Part("Out and about", 3, out + " outings yesterday"));
        int score = 50;
        for (Part p : parts) score += p.points();
        score = Math.max(0, Math.min(100, score));
        return new Reading(score, List.copyOf(parts), level.getDayTime() / 24000L);
    }

    /** "a great place to live" and so on, by the score. */
    public static String word(int score) {
        return score >= 85 ? "a great place to live" : score >= 70 ? "a good place to live" : score >= 50 ? "a fair place to live"
            : score >= 30 ? "a hard place to live" : "a place folk leave";
    }

    /** The Living page: the reckoning part by part, what it does to the newcomers and the births, and the streets. */
    public static CompoundTag report(ServerLevel level, Villages.Village v) {
        CompoundTag out = new CompoundTag();
        Reading now = read(level, v);
        Reading kept = of(v.id());
        out.putInt("score", now.score());
        out.putString("word", word(now.score()));
        out.putInt("kept", kept == null ? -1 : kept.score());
        out.putLong("keptDay", kept == null ? -1 : kept.day());
        ListTag parts = new ListTag();
        for (Part p : now.parts()) {
            CompoundTag t = new CompoundTag();
            t.putString("name", p.name());
            t.putInt("points", p.points());
            t.putString("why", p.why());
            parts.add(t);
        }
        out.put("parts", parts);
        out.putInt("drawPct", (int) Math.round(drawScale(v.id()) * 100));
        out.putInt("birthPct", (int) Math.round(birthScale(v.id()) * 100));
        out.putLong("gap", Settlers.drawGap(v.id()));
        String gate = Settlers.drawGate(level, v);
        out.putString("gate", gate == null ? "" : gate);
        ListTag outings = new ListTag();
        for (Map.Entry<Outings.Kind, Integer> e : Outings.yesterday(v.id()).entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putString("kind", e.getKey().doing);
            t.putInt("n", e.getValue());
            outings.add(t);
        }
        out.put("outings", outings);
        out.putInt("spent", Outings.spentToday(v.id()));
        out.put("streets", StreetAmenities.report(level, v));
        out.putInt("folk", Villages.headcount(v.id()));
        return out;
    }

    // ------------------------------------------------------------------ the tests

    /** For the tests: the town's reading set to this score (or forgotten, with -1). */
    public static void scoreForTests(UUID village, int score) {
        if (score < 0) BOOK.remove(village);
        else BOOK.put(village, new Reading(score, List.of(new Part("Test", score - 50, "for the test")), 0));
    }
}
