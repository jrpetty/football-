package com.jrpetty.mcassistant.entity;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The larder's reckoning of mouths: whether the village can feed one more, and what it will eat in a
 * day counting everybody it has now.
 *
 * <p>The hundred days' village, eight folk on the plains, had nearly fourteen days' food put by on its
 * twentieth day, a hundred and ten meals grown a day against fifty-seven eaten, and its larder said yes
 * to every child that asked: sixteen were born in a week, twins among them, and by the thirtieth day it
 * grew seventy-one meals a day against a hundred and thirty-seven eaten, the larder down from nine
 * hundred to under two hundred, and still it said yes. A full larder is not a fed village. What is in it
 * was grown for the folk there were, and a child is a mouth for good.
 *
 * <p>So a child is raised only when:
 * <ul>
 * <li>the leader has not got the village on short commons (Leader's plan), and</li>
 * <li>the fields, the waters and the hunt grow at least what the town eats in a day, counting every
 *     mouth it has now and the child's besides; or the gap is small (a fifth of what is eaten) and the
 *     larder could carry it for a fortnight while the new fields come in.</li>
 * </ul>
 * And the leader's forecast counts the mouths born since its books were last made up, so a boom turns
 * the plan to short commons (more hands to the fields, the fields widened) before the larder is gone.
 */
public final class Larder {

    private Larder() {}

    /** The least one folk eats in a day: two meals, child, elder or hand alike (Meals). */
    public static final double MEALS_A_HEAD = 2.0;
    /** The gap between grown and eaten the larder may carry, as a part of what is eaten... */
    public static final double CARRY_GAP = 0.2;
    /** ...and how many days of that gap it must hold to carry it. */
    public static final double CARRY_DAYS = 14.0;
    /** [births88] However wide the gap: a larder that will last this many days at the rate it is going down has room for a child. */
    public static final double CARRY_LONG = 28.0;

    /** How many heads the leader's books were last made up for (Leader.morning). */
    private static final Map<UUID, Integer> HEADS = new ConcurrentHashMap<>();

    public static void resetForTests() {
        HEADS.clear();
        IN_TODAY.clear();
        IN_YESTERDAY.clear();
    }

    /** [week100] Kept with the world (EconomyBooks): the food in by where it came from, tenths of a meal. */
    static net.minecraft.nbt.CompoundTag saved() {
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        for (boolean now : new boolean[]{ true, false }) {
            net.minecraft.nbt.CompoundTag all = new net.minecraft.nbt.CompoundTag();
            for (Map.Entry<UUID, double[]> e : (now ? IN_TODAY : IN_YESTERDAY).entrySet()) {
                int[] t = new int[e.getValue().length];
                for (int i = 0; i < t.length; i++) t[i] = (int) Math.round(e.getValue()[i] * 10);
                all.putIntArray(e.getKey().toString(), t);
            }
            tag.put(now ? "today" : "yesterday", all);
        }
        return tag;
    }

    static void takeUp(net.minecraft.nbt.CompoundTag tag) {
        for (boolean now : new boolean[]{ true, false }) {
            net.minecraft.nbt.CompoundTag all = tag.getCompound(now ? "today" : "yesterday");
            for (String k : all.getAllKeys()) {
                int[] t = all.getIntArray(k);
                if (t.length < SOURCES) continue;
                double[] d = new double[now ? SOURCES : SOURCES + 4];
                for (int i = 0; i < Math.min(d.length, t.length); i++) d[i] = t[i] / 10.0;
                try { (now ? IN_TODAY : IN_YESTERDAY).putIfAbsent(UUID.fromString(k), d); } catch (IllegalArgumentException ignored) { }
            }
        }
    }

    /** The morning's books are made up, for this many heads (Leader.morning); yesterday's food in is closed. */
    public static void booked(@Nullable UUID village, int heads) {
        if (village == null) return;
        EconomyBooks.ready();
        HEADS.put(village, Math.max(1, heads));
        double[] day = IN_TODAY.remove(village);
        double[] closed = new double[SOURCES + 4];
        if (day != null) System.arraycopy(day, 0, closed, 0, SOURCES);
        // The hands at each, this morning: farmers, fishers, hunters, ranchers.
        for (AssistantEntity a : Villages.folkOf(village)) {
            int i = source(a.stationTask());
            if (i >= 0 && i < 4 && !a.isBaby()) closed[SOURCES + i]++;
        }
        IN_YESTERDAY.put(village, closed);
    }

    // ------------------------------------------------------------------ food in, by where it came from

    /** Where the food came from: the fields, the water, the hunt, the pen, and the rest (the kitchens). */
    static final String[] SOURCE_WORDS = { "from the fields", "fish", "from the hunt", "from the pen", "from the kitchens" };
    static final int SOURCES = SOURCE_WORDS.length;
    private static final Map<UUID, double[]> IN_TODAY = new ConcurrentHashMap<>();
    private static final Map<UUID, double[]> IN_YESTERDAY = new ConcurrentHashMap<>();

    static int source(AssistantEntity.StationTask t) {
        return switch (t) {
            case FARM -> 0;
            case FISH -> 1;
            case HUNT -> 2;
            case RANCH -> 3;
            default -> 4;
        };
    }

    /** Food brought in by a hand of this trade (Economy.produced): in meals, wheat a third of one. */
    public static void broughtIn(@Nullable UUID village, AssistantEntity.StationTask trade, net.minecraft.world.item.ItemStack s) {
        if (village == null || s.isEmpty()) return;
        double meals = s.get(net.minecraft.core.component.DataComponents.FOOD) != null ? s.getCount()
            : s.is(net.minecraft.world.item.Items.WHEAT) ? s.getCount() / 3.0 : 0;
        if (meals <= 0) return;
        EconomyBooks.ready();
        IN_TODAY.computeIfAbsent(village, k -> new double[SOURCES])[source(trade)] += meals;
    }

    /** Today's so far, in words: "12 from the fields, 3 fish" (/village economy). */
    public static String todayLine(UUID village) {
        double[] d = todayIn(village);
        java.util.List<String> parts = new java.util.ArrayList<>();
        for (int i = 0; i < SOURCES; i++) if (d[i] >= 0.5) parts.add(Math.round(d[i]) + " " + SOURCE_WORDS[i]);
        return parts.isEmpty() ? "none yet" : String.join(", ", parts);
    }

    /** Today's so far, by source (tests and /village economy). */
    public static double[] todayIn(UUID village) {
        EconomyBooks.ready();
        double[] d = IN_TODAY.get(village);
        return d == null ? new double[SOURCES] : d.clone();
    }

    /** "+Food in yesterday: 34 from the fields (5 farmers, 7 a farmer), 18 fish (2 fishers, 9 each)...". */
    @Nullable
    public static String inLine(UUID village) {
        EconomyBooks.ready();
        double[] d = IN_YESTERDAY.get(village);
        if (d == null) return null;
        String[] hands = { "farmer", "fisher", "hunter", "rancher" };
        java.util.List<String> parts = new java.util.ArrayList<>();
        double all = 0;
        for (int i = 0; i < SOURCES; i++) {
            all += d[i];
            int n = i < 4 ? (int) d[SOURCES + i] : 0;
            if (d[i] < 0.5 && n == 0) continue;
            String part = Math.round(d[i]) + " " + SOURCE_WORDS[i];
            if (n > 0) part += " (" + n + " " + hands[i] + (n == 1 ? "" : "s") + ", " + Math.round(d[i] / n) + " each)";
            parts.add(part);
        }
        if (parts.isEmpty()) return "-Food in yesterday: none.";
        return (d[0] + d[1] + d[2] + d[3] > 0 ? "=" : "-") + "Food in yesterday: " + Math.round(all) + " meals: " + String.join(", ", parts) + ".";
    }

    /** What one folk eats in a day by the books: the town's day over the heads it had, never under two meals. */
    public static double perHead(UUID village, double useAvg) {
        Integer then = HEADS.get(village);
        int heads = then != null ? then : Math.max(1, Villages.headcount(village));
        return Math.max(MEALS_A_HEAD, useAvg / heads);
    }

    /** What the town will eat in a day, with every mouth it has now and {@code more} besides. */
    public static double eaten(UUID village, double useAvg, int more) {
        return Math.max(useAvg, perHead(village, useAvg) * (Villages.headcount(village) + more));
    }

    /**
     * What the leader's forecast takes as eaten a day (Leader.morning): the books' average, or what
     * every mouth here now eats by them, whichever is more. The books' average is three days long and
     * lags a run of births by as much: eight folk became sixteen in four days while it read fifty eaten.
     */
    public static double forecast(UUID village, double useAvg) {
        return eaten(village, useAvg, 0);
    }

    /** The larder's word on one more mouth: yes or no, and why, in a line a player can read. */
    public record Verdict(boolean yes, String why) {}

    /**
     * May this village raise a child now, as its food goes? {@code stock} is the food in its stores. With
     * no books kept yet (a village's first morning) the larder's stock alone decides, as it always did.
     */
    public static Verdict oneMore(@Nullable UUID village, int stock) {
        Leader.Books b = village == null ? null : Leader.books(village);
        if (b == null) return new Verdict(true, "no books kept yet");
        return judge(stock, b.inAvg(), eaten(village, b.useAvg(), 1), b.plan());
    }

    /** The rule itself, on the numbers: food in the stores, grown a day, eaten a day with the child, the plan. */
    public static Verdict judge(int stock, double grown, double eat, Leader.Plan plan) {
        if (plan == Leader.Plan.FAMINE || plan == Leader.Plan.SHORT) {
            return new Verdict(false, "the village is on short commons, and no child is raised till the fields catch up");
        }
        if (grown >= eat) {
            return new Verdict(true, Math.round(grown) + " meals grown a day against " + Math.round(eat) + " eaten, a child's included");
        }
        double gap = eat - grown;
        if (gap <= eat * CARRY_GAP && stock >= gap * CARRY_DAYS) {
            return new Verdict(true, "the larder can carry the gap (" + Math.round(grown) + " grown a day against "
                + Math.round(eat) + " eaten) for a fortnight");
        }
        // [births88] A town with a month and more put by eats into it because it means to: with the larder past eight times what it
        // wants, two farmers in three are sent to other work (Villages.weighGluts). The same larder then said "the fields first"
        // to every couple: a town of two hundred and fifty, twenty-six thousand meals in its stores, had no child for weeks.
        if (stock >= gap * CARRY_LONG && stock >= eat * CARRY_DAYS) {
            return new Verdict(true, "there is food put by for " + Math.round(Math.min(999, stock / gap)) + " days at this rate (" + Math.round(grown)
                + " grown a day against " + Math.round(eat) + " eaten)");
        }
        return new Verdict(false, Math.round(grown) + " meals grown a day against " + Math.round(eat)
            + " eaten with one more mouth: the fields first");
    }

    /**
     * Has the forecast turned (the leader on short commons, and more eaten than grown by a quarter)? Then a
     * miner or woodcutter whose stores are piled high is wanted in the fields before the larder runs low,
     * not after (VillageFolkEntity.turnedToTheFields).
     */
    public static boolean fieldsWanted(@Nullable UUID village) {
        Leader.Books b = village == null ? null : Leader.books(village);
        if (b == null || (b.plan() != Leader.Plan.SHORT && b.plan() != Leader.Plan.FAMINE)) return false;
        return forecast(village, b.useAvg()) > b.inAvg() * 1.25;
    }

    /** "yes — ..." or "no — ...": the larder's word on one more mouth, for the books (Annals). */
    public static String word(@Nullable UUID village, int stock) {
        Verdict v = oneMore(village, stock);
        return (v.yes() ? "yes" : "no") + " — " + v.why();
    }

    /** For the books and the elder: the forecast in words. */
    public static String line(@Nullable UUID village) {
        Leader.Books b = village == null ? null : Leader.books(village);
        if (b == null) return "";
        return String.format(Locale.ROOT, "%d grown a day against %d eaten by %d mouths",
            Math.round(b.inAvg()), Math.round(forecast(village, b.useAvg())), Villages.headcount(village));
    }
}
