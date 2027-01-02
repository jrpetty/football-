package com.jrpetty.mcassistant.detective;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * [detective] How much a crime leaves behind, and of what kind: rolled per crime when it is done.
 * <ul>
 * <li><b>SINGLE</b> one kind of evidence only (only a witness, or only footprints, or only the goods at the fence);
 *     it still shortlists a handful, and the guilty one's tell on a light question closes it.</li>
 * <li><b>MEDIUM</b> two or three kinds, each partial; together a short list.</li>
 * <li><b>OBVIOUS</b> lots, and one of them names the culprit outright (the trail of blood to the door, the goods in
 *     their own chest, a witness who knew them).</li>
 * <li><b>SUBTLE</b> nothing points straight at anybody, but the weak clues intersect: boot prints heading towards the
 *     farms, a fleck of red dye on the fence; the farmers who wear red, and then a light question.</li>
 * </ul>
 * Weighted by the culprit (a careful or clever one leaves less, a careless one more), the crime (a murder leaves more
 * than a lifted purse), the hour and the weather (fewer witnesses at night; rain takes the prints) and luck. Every case
 * stays solvable: the planner only accepts a set of clues that leaves the culprit among a few, and every clue is read
 * off the culprit's own facts, so none is false.
 *
 * <p>Pure: no Minecraft types.
 */
public final class EvidencePlan {

    private EvidencePlan() {}

    public enum Profile {
        SINGLE("one lead"), MEDIUM("a few leads"), OBVIOUS("plenty of leads"), SUBTLE("faint leads");

        public final String words;

        Profile(String words) { this.words = words; }
    }

    /** The configured mix, out of any total (25 / 45 / 15 / 15 by default). */
    public record Weights(double single, double medium, double obvious, double subtle) {
        public static final Weights DEFAULT = new Weights(25, 45, 15, 15);
    }

    /**
     * What tips the mix. {@code careful}: -1 careless .. 1 careful and clever. {@code severity}: 0 a lifted purse .. 1 a
     * murder (0.5 leaves the mix as configured). {@code night}, {@code rain}: the hour and the weather. {@link #NEUTRAL}
     * changes nothing.
     */
    public record Mods(double careful, double severity, boolean night, boolean rain) {
        public static final Mods NEUTRAL = new Mods(0, 0.5, false, false);
    }

    /** The weights after the mods (the four in Profile order). */
    public static double[] weigh(Weights w, Mods m) {
        double c = Math.max(-1, Math.min(1, m.careful())), s = Math.max(0, Math.min(1, m.severity())) - 0.5;
        double single = w.single() * (1 + 0.5 * c) * (1 - 1.2 * s);
        double medium = w.medium() * (1 + 0.4 * s);
        double obvious = w.obvious() * (1 - 0.6 * c) * (1 + 1.4 * s);
        double subtle = w.subtle() * (1 + 0.9 * c);
        if (m.night()) { obvious *= 0.8; subtle *= 1.15; }
        if (m.rain()) { single *= 1.1; obvious *= 0.9; }
        return new double[]{ Math.max(0, single), Math.max(0, medium), Math.max(0, obvious), Math.max(0, subtle) };
    }

    public static Profile roll(Random r, Weights w, Mods m) {
        double[] x = weigh(w, m);
        double total = x[0] + x[1] + x[2] + x[3];
        if (total <= 0) return Profile.MEDIUM;
        double pick = r.nextDouble() * total;
        for (int i = 0; i < 4; i++) {
            pick -= x[i];
            if (pick < 0) return Profile.values()[i];
        }
        return Profile.MEDIUM;
    }

    /**
     * One clue that could be laid: its kind ("witness", "footprints", "cloth", "goods_home"...), what it tells, whether it
     * names the culprit outright, and whether it must be in (a folk really saw it: it cannot be unseen).
     */
    public record Option(String kind, List<Lead> leads, boolean strong, boolean forced) {}

    /** What was chosen, the profile it came to, and the suspects it leaves. */
    public record Plan(Profile profile, List<Option> chosen, List<Facts> left) {
        public Set<String> kinds() {
            Set<String> k = new LinkedHashSet<>();
            for (Option o : chosen) k.add(o.kind());
            return k;
        }
    }

    /** The most suspects a profile may leave. */
    public static int cap(Profile p) {
        return switch (p) {
            case SINGLE -> 6;
            case MEDIUM -> 4;
            case OBVIOUS -> 1;
            case SUBTLE -> 5;
        };
    }

    /**
     * Choose the clues for this profile from those that could be laid. Never returns a plan that leaves the culprit out
     * (every option's leads admit it, or it is dropped) or leaves more than a short list (it falls back to more clues,
     * and to a strong one, rather than an unsolvable case).
     */
    public static Plan plan(Profile want, List<Option> options, List<Facts> universe, Facts culprit, Random r) {
        List<Option> ok = new ArrayList<>();
        for (Option o : options) if (Lead.allAdmit(o.leads(), culprit)) ok.add(o);
        List<Option> forced = new ArrayList<>(), free = new ArrayList<>();
        for (Option o : ok) (o.forced() ? forced : free).add(o);
        Collections.shuffle(free, r);
        int cap = cap(want);
        int most = switch (want) {
            case SINGLE -> 1;
            case MEDIUM -> 3;
            case SUBTLE -> 3;
            case OBVIOUS -> 6;
        };
        if (want == Profile.OBVIOUS) {
            List<Option> pick = new ArrayList<>(forced);
            Option strong = null;
            for (Option o : free) if (o.strong()) { strong = o; break; }
            if (strong != null) pick.add(strong);
            for (Option o : free) if (o != strong && pick.size() < 5 && kinds(pick).size() < most && !kinds(pick).contains(o.kind())) pick.add(o);
            List<Facts> left = Lead.narrow(universe, leads(pick));
            if (left.size() <= cap && strong != null) return new Plan(want, pick, left);
            return fallback(want, forced, free, universe, culprit);
        }
        // Small, then larger: the first combination (in a random order) that meets the profile.
        List<Option> weak = new ArrayList<>();
        for (Option o : free) if (!o.strong()) weak.add(o);
        int forcedKinds = kinds(forced).size();
        int subtleFloor = Math.min(6, Math.max(2, universe.size() / 3));
        for (int extra = 0; extra <= most; extra++) {
            if (forcedKinds + extra > most && !(forcedKinds > 0 && extra == 0)) break;
            if (forcedKinds == 0 && extra == 0) continue;
            for (List<Option> combo : combos(want == Profile.MEDIUM ? free : weak, extra)) {
                List<Option> pick = new ArrayList<>(forced);
                pick.addAll(combo);
                Set<String> k = kinds(pick);
                if (k.size() != pick.stream().map(Option::kind).distinct().count()) continue;
                if (want == Profile.SINGLE && k.size() != 1) continue;
                if (want == Profile.MEDIUM && k.size() < 2) continue;
                if (want == Profile.SUBTLE && k.size() < 2) continue;
                List<Facts> left = Lead.narrow(universe, leads(pick));
                if (left.size() > cap) continue;
                if (want == Profile.SUBTLE) {
                    boolean faint = true;
                    for (Option o : pick) if (o.strong() || Lead.narrow(universe, o.leads()).size() < Math.min(subtleFloor, left.size() + 1)) faint = false;
                    if (!faint) continue;
                }
                return new Plan(want, pick, left);
            }
        }
        // Subtle, in a small town where any one clue says a lot: the faintest pair or three that still cross at a few, none
        // of them naming anybody, each leaving more than the two together do.
        if (want == Profile.SUBTLE) {
            Plan best = null;
            for (int extra = Math.max(0, 2 - forcedKinds); extra <= 3 - Math.min(forcedKinds, 1); extra++) {
                for (List<Option> combo : combos(weak, extra)) {
                    List<Option> pick = new ArrayList<>(forced);
                    pick.addAll(combo);
                    if (kinds(pick).size() < 2 || kinds(pick).size() != pick.stream().map(Option::kind).distinct().count()) continue;
                    List<Facts> left = Lead.narrow(universe, leads(pick));
                    if (left.size() > cap) continue;
                    boolean faint = true;
                    int least = Integer.MAX_VALUE;
                    for (Option o : pick) {
                        int alone = Lead.narrow(universe, o.leads()).size();
                        least = Math.min(least, alone);
                        if (o.strong() || alone <= left.size()) faint = false;
                    }
                    if (!faint) continue;
                    if (best == null || least > minAlone(best, universe)) best = new Plan(want, pick, left);
                }
            }
            if (best != null) return best;
        }
        return fallback(want, forced, free, universe, culprit);
    }

    private static int minAlone(Plan p, List<Facts> universe) {
        int least = Integer.MAX_VALUE;
        for (Option o : p.chosen()) least = Math.min(least, Lead.narrow(universe, o.leads()).size());
        return least;
    }

    /** More clues till the list is short: the most telling first, a strong one last of all. */
    static Plan fallback(Profile want, List<Option> forced, List<Option> free, List<Facts> universe, Facts culprit) {
        List<Option> pick = new ArrayList<>(forced);
        List<Option> rest = new ArrayList<>(free);
        rest.sort(Comparator.comparingInt((Option o) -> o.strong() ? 1 : 0).thenComparingInt(o -> Lead.narrow(universe, o.leads()).size()));
        int cap = Math.max(cap(want), want == Profile.OBVIOUS ? 1 : 4);
        for (Option o : rest) {
            if (Lead.narrow(universe, leads(pick)).size() <= cap && !pick.isEmpty()) break;
            pick.add(o);
        }
        Profile came = kinds(pick).size() <= 1 ? Profile.SINGLE : want == Profile.OBVIOUS ? Profile.OBVIOUS : Profile.MEDIUM;
        return new Plan(came, pick, Lead.narrow(universe, leads(pick)));
    }

    static Set<String> kinds(List<Option> os) {
        Set<String> k = new LinkedHashSet<>();
        for (Option o : os) k.add(o.kind());
        return k;
    }

    public static List<Lead> leads(List<Option> os) {
        List<Lead> out = new ArrayList<>();
        for (Option o : os) out.addAll(o.leads());
        return out;
    }

    /** Every way of choosing n of these, in their order. */
    static List<List<Option>> combos(List<Option> from, int n) {
        List<List<Option>> out = new ArrayList<>();
        combos(from, n, 0, new ArrayList<>(), out);
        return out;
    }

    private static void combos(List<Option> from, int n, int start, List<Option> cur, List<List<Option>> out) {
        if (cur.size() == n) { out.add(new ArrayList<>(cur)); return; }
        if (out.size() > 400) return;
        for (int i = start; i < from.size(); i++) {
            cur.add(from.get(i));
            combos(from, n, i + 1, cur, out);
            cur.remove(cur.size() - 1);
        }
    }

    // ------------------------------------------------------------------ the board's word for it

    /** How strong the leads found so far are, without giving the answer away. */
    public static String strength(int found, int left, boolean named) {
        if (found == 0) return "Cold trail";
        if (named || left <= 2) return "Strong leads";
        if (left <= 8) return "A few leads";
        return "Cold trail";
    }
}
