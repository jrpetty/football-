package com.jrpetty.mcassistant.detective;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [detective] The detective game's pure rules: a witness is vague, never wrong; a clue never points away from the
 * culprit; the evidence mix comes out as configured; a subtle case's faint clues still cross at a few folk with the
 * culprit among them; a single-clue case still shortlists; and the guilty always show a readable tell.
 */
class DetectiveLogicTest {

    private static final String[][] TRADES = {
        {"FARM", "a farmer's smock"}, {"SMITH", "a smith's apron"}, {"MINE", "a miner's gear"}, {"COOK", "a cook's whites"},
        {"GUARD", "the watch's colours"}, {"FISH", "a fisher's oilskin"}, {"", "plain clothes"}, {"TAILOR", "a tailor's waistcoat"}};

    static Facts person(Random r, int i) {
        boolean male = r.nextBoolean();
        int h = r.nextInt(5), b = r.nextInt(3);
        String[] t = TRADES[r.nextInt(TRADES.length)];
        return new Facts(new UUID(42, i), "Folk" + i, male, 18 + r.nextInt(60), h, b, r.nextInt(10), r.nextInt(11), r.nextInt(7), t[0], t[1],
            r.nextInt(3) == 0 ? -1 : r.nextInt(16), r.nextInt(8) == 0, r.nextBoolean() ? "" : "a sack", r.nextInt(6) == 0,
            Facts.bootOf(male, h, b), r.nextInt(80) - 40, r.nextInt(80) - 40, r.nextInt(6) != 0, r.nextInt(4) == 0, 0L, 0);
    }

    @Test
    @DisplayName("a witness's recall never contradicts the culprit, in any light, at any distance, frightened or not")
    void witnessesAreVagueNeverWrong() {
        Random r = new Random(1);
        int seen = 0;
        for (int i = 0; i < 20000; i++) {
            Facts f = person(r, i);
            Recall rc = Recall.perceive(f, new Recall.Seeing(r.nextDouble() * 30, r.nextInt(16), r.nextDouble() * 5, r.nextBoolean(), r.nextBoolean(), r.nextBoolean()));
            if (rc == null) continue;
            seen++;
            assertTrue(rc.consistentWith(f), "recall contradicts the truth: " + rc.save() + " vs " + f);
            assertTrue(rc.fits(f), "the culprit doesn't fit its own description: " + rc.save());
            assertTrue(Lead.allAdmit(Lead.of(rc, f), f), "a witness's leads point away from the culprit");
            String said = rc.describe(new Random(i));
            assertFalse(said.isBlank(), "a witness says something");
            if (!rc.named) assertFalse(said.contains(f.name()), "an unrecognised culprit is never named: " + said);
        }
        assertTrue(seen > 5000, "witnesses saw something often enough: " + seen);
    }

    @Test
    @DisplayName("night and distance make a description vaguer, not different")
    void nightIsVaguer() {
        Random r = new Random(2);
        for (int i = 0; i < 500; i++) {
            Facts f = person(r, i);
            double d = 3 + r.nextDouble() * 10;
            Recall day = Recall.perceive(f, new Recall.Seeing(d, 15, 3, true, false, false));
            Recall night = Recall.perceive(f, new Recall.Seeing(d, 2, 3, true, false, false));
            assertNotNull(day);
            if (night == null) continue;
            assertTrue(night.detail() <= day.detail(), "the night saw more than the day: " + night.save() + " / " + day.save());
            assertEquals(Recall.NO, night.colour, "no colours by night");
        }
    }

    @Test
    @DisplayName("the evidence mix comes out as configured (25 / 45 / 15 / 15)")
    void profilesAsConfigured() {
        Random r = new Random(3);
        int[] n = new int[4];
        int total = 40000;
        for (int i = 0; i < total; i++) n[EvidencePlan.roll(r, EvidencePlan.Weights.DEFAULT, EvidencePlan.Mods.NEUTRAL).ordinal()]++;
        double[] want = {0.25, 0.45, 0.15, 0.15};
        for (int i = 0; i < 4; i++) assertEquals(want[i], n[i] / (double) total, 0.015, EvidencePlan.Profile.values()[i] + ": " + n[i]);
        // A careful culprit leaves fewer obvious cases; a murder more.
        double[] careful = EvidencePlan.weigh(EvidencePlan.Weights.DEFAULT, new EvidencePlan.Mods(1, 0.5, false, false));
        double[] murder = EvidencePlan.weigh(EvidencePlan.Weights.DEFAULT, new EvidencePlan.Mods(0, 1.0, false, false));
        assertTrue(careful[2] < 15 && careful[3] > 15, "careful: fewer obvious, more subtle");
        assertTrue(murder[2] > 15 && murder[0] < 25, "a murder leaves more");
    }

    /** A town of folk, a culprit among them, and the clues its truth could leave. */
    static List<EvidencePlan.Option> options(Facts c, List<Facts> town, Random r) {
        List<EvidencePlan.Option> o = new ArrayList<>();
        double heading = Lead.headingOf(0, 0, c.homeX(), c.homeZ());
        o.add(new EvidencePlan.Option("footprints", List.of(Lead.boot(c.boot() - 1, c.boot() + 1), Lead.heading(0, 0, heading, "east")), false, false));
        o.add(new EvidencePlan.Option("cloth", List.of(c.colour() >= 0 ? Lead.colour(c.colour()) : Lead.trade(c.trade(), c.outfit())), false, false));
        if (c.hair() >= 0) o.add(new EvidencePlan.Option("hair", List.of(Lead.hair(c.hair())), false, false));
        o.add(new EvidencePlan.Option("boast", List.of(Lead.sex(c.male()), Lead.height(c.heightCoarse())), false, false));
        o.add(new EvidencePlan.Option("fence", List.of(Lead.sex(c.male()), Lead.trade(c.trade(), c.outfit())), false, false));
        java.util.Set<UUID> motive = new java.util.HashSet<>();
        motive.add(c.id());
        for (Facts f : town) if (r.nextInt(3) == 0) motive.add(f.id());
        o.add(new EvidencePlan.Option("note", List.of(Lead.motive(motive, "had a reason")), false, false));
        o.add(new EvidencePlan.Option("goods_home", List.of(Lead.named(c.id(), c.name())), true, false));
        return o;
    }

    @Test
    @DisplayName("a subtle case's faint clues cross at five or fewer folk, the culprit among them; a single clue still shortlists")
    void subtleAndSingleAreSolvable() {
        Random r = new Random(4);
        for (int trial = 0; trial < 300; trial++) {
            List<Facts> town = new ArrayList<>();
            int size = 12 + r.nextInt(60);
            for (int i = 0; i < size; i++) town.add(person(r, trial * 1000 + i));
            Facts culprit = town.get(r.nextInt(size));
            for (EvidencePlan.Profile p : EvidencePlan.Profile.values()) {
                EvidencePlan.Plan plan = EvidencePlan.plan(p, options(culprit, town, r), town, culprit, r);
                assertTrue(plan.left().contains(culprit), p + ": the culprit is among those left");
                assertTrue(Lead.allAdmit(EvidencePlan.leads(plan.chosen()), culprit), p + ": no clue points away from the culprit");
                assertTrue(plan.left().size() <= 6, p + ": a short list: " + plan.left().size());
                if (plan.profile() == EvidencePlan.Profile.SUBTLE) {
                    assertTrue(plan.left().size() <= 5, "subtle: five or fewer: " + plan.left().size());
                    for (EvidencePlan.Option o : plan.chosen()) assertFalse(o.strong(), "subtle: nothing names the culprit outright");
                }
                if (plan.profile() == EvidencePlan.Profile.SINGLE) assertEquals(1, plan.kinds().size(), "single: one kind of evidence: " + plan.kinds());
                if (plan.profile() == EvidencePlan.Profile.OBVIOUS) assertEquals(1, plan.left().size(), "obvious: it points to one");
            }
        }
    }

    @Test
    @DisplayName("the guilty always show a tell you can read, spoken and seen, whatever they're asked")
    void tellsAreReadable() {
        Random r = new Random(5);
        for (int i = 0; i < 2000; i++) {
            for (Tells.Ask a : Tells.Ask.values()) {
                List<Tells.Tell> t = Tells.light(r, a, i % 3 == 0 ? "" : "the cleaver", i % 2 == 0 ? "" : "the woodshed");
                assertTrue(Tells.readable(t), a + ": not readable: " + t);
                assertFalse(Tells.say(t).isBlank());
            }
        }
    }

    @Test
    @DisplayName("lines come six ways or more, and a heading reads as the compass")
    void linesAndCompass() {
        for (String[] l : new String[][]{ Lines.SCREAM, Lines.BRAVE, Lines.THIEF, Lines.PARENT, Lines.REPORT, Lines.HIDE, Lines.HEARD, Lines.CHASE,
                Lines.SHAKEN, Lines.ONLOOKER, Lines.CRIER, Lines.ALIBI, Lines.ALIBI_ALONE, Lines.KNOW_NOTHING, Lines.NEVER_SEEN, Lines.CONFUSED,
                Lines.SLIP, Lines.GLANCE, Lines.QUICK, Lines.EYES, Lines.SWEAT, Lines.DODGE, Lines.CRACKING, Lines.CONFESS, Lines.BLAME, Lines.UPSET,
                Lines.HURT, Lines.STORM, Lines.APOLOGY_OK, Lines.APOLOGY_COLD, Lines.WRONG_ARREST, Lines.SEARCH_OK, Lines.SEARCH_ANNOYED,
                Lines.SEARCH_NOT_POLICE, Lines.WATCH_TAKES, Lines.WATCH_NOTHING }) {
            assertTrue(l.length >= 6, "six ways or more: " + l[0]);
        }
        assertEquals("east", Lead.compass(Lead.headingOf(0, 0, 10, 0)));
        assertEquals("north", Lead.compass(Lead.headingOf(0, 0, 0, -10)));
        assertEquals("south-west", Lead.compass(Lead.headingOf(0, 0, -10, 10)));
        assertTrue(Lead.within(0, 0, Lead.headingOf(0, 0, 10, 0), 20, 3));
        assertFalse(Lead.within(0, 0, Lead.headingOf(0, 0, 10, 0), -20, 3));
    }

    static final double[] T = {-0.9, -0.675, -0.45, -0.225, 0, 0.225, 0.45, 0.675, 0.9};

    static double[] ground(java.util.function.DoubleUnaryOperator f) {
        double[] g = new double[T.length];
        for (int i = 0; i < T.length; i++) g[i] = f.applyAsDouble(T[i]);
        return g;
    }

    static void clears(double[] g, double[] line) {
        for (int i = 0; i < T.length; i++) assertTrue(line[0] + line[1] * T[i] >= g[i] - 1.0E-9, "nothing pokes through at " + T[i]);
    }

    @Test
    @DisplayName("a body rests flat on flat ground, leans on a hillside, and never sinks or hovers needlessly")
    void bodiesRestOnTheGround() {
        double max = Math.tan(Math.toRadians(35));
        double[] flat = Rest.line(T, ground(t -> 5.0), max);
        assertEquals(5.0, flat[0], 1.0E-9);
        assertEquals(0.0, flat[1], 1.0E-9);
        // A staircase hillside, a block up for each block along: it leans, at the most a body lies at, on the corners.
        double[] stair = ground(t -> Math.floor(t + 0.5));
        double[] lean = Rest.line(T, stair, max);
        clears(stair, lean);
        assertEquals(max, lean[1], 1.0E-9);
        assertTrue(lean[0] - stair[4] < 0.6, "it lies close on the slope, not high above it");
        // A step under its head end: tilted up onto the step, the feet near their own ground.
        double[] step = ground(t -> t > 0.3 ? 1.0 : 0.0);
        double[] on = Rest.line(T, step, max);
        clears(step, on);
        assertTrue(on[1] > 0.3, "tilted toward the step");
        assertTrue(on[0] + on[1] * -0.9 < 0.3, "the feet are not hanging in the air");
        // A step under its feet end, its middle on the high ground: lies flat on the high ground, its feet over the edge.
        double[] edge = ground(t -> t < -0.3 ? 0.0 : 1.0);
        double[] over = Rest.line(T, edge, max);
        clears(edge, over);
        assertEquals(1.0, over[0], 1.0E-9);
        assertEquals(0.0, over[1], 1.0E-9);
        // A gentle slope: it follows it exactly.
        double[] gentle = ground(t -> 2.0 + 0.25 * t);
        double[] follow = Rest.line(T, gentle, max);
        assertEquals(2.0, follow[0], 1.0E-9);
        assertEquals(0.25, follow[1], 1.0E-9);
    }
}
