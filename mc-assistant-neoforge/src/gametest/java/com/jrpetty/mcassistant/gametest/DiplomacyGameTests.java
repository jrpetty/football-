package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.Accords;
import com.jrpetty.mcassistant.entity.EconRegion;
import com.jrpetty.mcassistant.entity.Letters;
import com.jrpetty.mcassistant.entity.Parley;
import com.jrpetty.mcassistant.entity.ParleyLines;
import com.jrpetty.mcassistant.entity.Treaties;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.WarAndPeace;
import com.jrpetty.mcassistant.entity.Wars;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * [diplomacy] Treaties that bite (entity/Accords, Parley, Letters): a defensive pact draws the ally into a war; a pact of
 * non-aggression stops the forays; a trade agreement cuts the gate toll on the route; a broken treaty costs the breaker
 * its name and its relations, and can bring a war; a proud leader throws out a threat a timid one yields to; a near miss
 * gets a counter-offer; two folk leaders with a common enemy sign a pact of their own accord; a letter arrives only after
 * the ride; and a talk at the table never says the same thing twice.
 *
 * <p>Each on its own ground in x 1900000-1915999, z 71500, towns 300 blocks apart.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class DiplomacyGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 71500;

    private static Villages.Village town(ServerLevel level, int x, int n) {
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkSpawnerBlock.raiseParty(level, heart, 0.0F, n);
        return Villages.nearest(level, heart, Villages.VILLAGE_RANGE);
    }

    private static void stock(ServerLevel level, UUID v, ItemStack... goods) {
        List<BlockPos> stores = Villages.storeChests(level, v);
        if (stores.isEmpty()) return;
        Container c = (Container) level.getBlockEntity(stores.get(0));
        int slot = 0;
        for (ItemStack s : goods) {
            while (slot < c.getContainerSize() && !c.getItem(slot).isEmpty()) slot++;
            if (slot >= c.getContainerSize()) break;
            c.setItem(slot, s);
        }
        c.setChanged();
    }

    private static void start(ServerLevel level) {
        Kit.reset(level);
        WarAndPeace.resetForTests();
        Parley.resetForTests();
        level.setDayTime(40L * 24000L + 6000L);
    }

    private static void meet(UUID a, UUID b, int relation) {
        Ledger.relate(a, b, relation - Ledger.relation(a, b));
    }

    private static long day(ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    // ------------------------------------------------------------------ dp01

    /** A defensive pact: when the one is attacked, the other joins it, its guards pledged to the walls. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dp01_pact")
    public static void dp01_pact(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 1900000;
        Villages.Village a = town(level, x, 8), b = town(level, x + 300, 6), c = town(level, x + 600, 6);
        helper.assertTrue(a != null && b != null && c != null, "three towns");
        helper.runAtTickTime(20, () -> {
            long day = day(level);
            meet(a.id(), b.id(), -60);
            meet(b.id(), c.id(), 40);
            meet(a.id(), c.id(), 0);
            Parley.characterForTests(c.id(), ParleyLines.Character.HONOURABLE);
            Accords.recordForTests(new Accords.Clause(Accords.Kind.DEFENSIVE_PACT, b.id(), c.id(), 0, 0, "-", null), day);
            helper.assertTrue(Accords.defends(c.id(), b.id()), "the pact is in force");
            helper.assertTrue(WarAndPeace.declare(level, a.id(), b.id(), day, WarAndPeace.Goal.REVENGE, 0, "the tests' war"), "war declared on the pact's partner");
            String pledge = Ledger.note(c.id(), "wp.pledge/" + b.id());
            Kit.log("dp01 allies of " + Villages.name(b.id()) + ": " + WarAndPeace.alliesOf(b.id()) + "; pledge " + pledge);
            helper.assertTrue(WarAndPeace.alliesOf(b.id()).contains(c.id()), "the pact partner stands with the attacked town");
            helper.assertTrue(pledge != null && !pledge.isEmpty(), "its guards are pledged to the walls");
            helper.assertTrue(Ledger.relation(c.id(), a.id()) < 0, "and it thinks the worse of the attacker");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ dp02

    /** Hotheads raid a neighbour's stores over the boundary; under a pact of non-aggression, they do not. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dp02_nap")
    public static void dp02_nap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 1901600;
        Villages.Village a = town(level, x, 8), b = town(level, x + 300, 6);
        helper.assertTrue(a != null && b != null, "two towns");
        helper.runAtTickTime(20, () -> {
            long day = day(level);
            meet(a.id(), b.id(), -35);
            Parley.characterForTests(a.id(), ParleyLines.Character.PROUD);
            stock(level, b.id(), new ItemStack(Items.BREAD, 48), new ItemStack(Items.OAK_LOG, 48));
            boolean raided = Accords.foray(level, a.id(), b.id(), day, new Random(3));
            Kit.log("dp02 without a pact: raided " + raided);
            helper.assertTrue(raided, "with nothing to stop them, the hotheads raid");
            meet(a.id(), b.id(), -35);
            stock(level, b.id(), new ItemStack(Items.BREAD, 48));
            Accords.recordForTests(new Accords.Clause(Accords.Kind.NON_AGGRESSION, a.id(), b.id(), 0, 0, "-", null), day);
            boolean again = Accords.foray(level, a.id(), b.id(), day, new Random(3));
            Kit.log("dp02 under the pact: raided " + again);
            helper.assertTrue(!again, "under a pact of non-aggression, no raid");
            helper.assertTrue(Accords.nonAggression(b.id(), a.id()), "the pact binds both ways");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ dp03

    /** A trade agreement cuts the gate toll on the route to nothing. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dp03_trade")
    public static void dp03_trade(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 1903200;
        Villages.Village a = town(level, x, 8), b = town(level, x + 300, 6);
        helper.assertTrue(a != null && b != null, "two towns");
        helper.runAtTickTime(20, () -> {
            long day = day(level);
            meet(a.id(), b.id(), 10);
            int before = EconRegion.tollFor(a.id(), b.id());
            String done = Accords.sign(level, a.id(), b.id(), List.of(new Accords.Clause(Accords.Kind.TRADE, a.id(), b.id(), 0, 0, "-", null)), day, null, false);
            int after = EconRegion.tollFor(a.id(), b.id()), back = EconRegion.tollFor(b.id(), a.id());
            Kit.log("dp03 toll " + before + " -> " + after + " (back " + back + "); " + done);
            helper.assertTrue(!done.startsWith("!"), "signed: " + done);
            helper.assertTrue(before > 0 && after == 0 && back == 0, "the toll cut both ways: " + before + " -> " + after);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ dp04

    /** Breaking a treaty: perfidy known, relations crashed with the injured and soured with others, and the injured may go to war. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dp04_breach")
    public static void dp04_breach(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 1904800;
        Villages.Village a = town(level, x, 5), b = town(level, x + 300, 14), c = town(level, x + 600, 6);
        helper.assertTrue(a != null && b != null && c != null, "three towns");
        helper.runAtTickTime(20, () -> {
            long day = day(level);
            meet(a.id(), b.id(), 10);
            meet(a.id(), c.id(), 10);
            Parley.characterForTests(b.id(), ParleyLines.Character.PROUD);
            Accords.Accord pact = Accords.recordForTests(new Accords.Clause(Accords.Kind.NON_AGGRESSION, a.id(), b.id(), 0, 0, "-", null), day);
            int relB = Ledger.relation(b.id(), a.id()), relC = Ledger.relation(c.id(), a.id());
            Accords.breach(level, a.id(), b.id(), pact, day, "it tore the pact up for the tests");
            int perf = Accords.perfidy(a.id(), day);
            Kit.log("dp04 relation b " + relB + " -> " + Ledger.relation(b.id(), a.id()) + ", c " + relC + " -> " + Ledger.relation(c.id(), a.id())
                + "; perfidy " + perf + "; war " + Wars.atWar(a.id(), b.id()));
            helper.assertTrue(perf > 0, "the breaker's name for perfidy");
            helper.assertTrue(Ledger.relation(b.id(), a.id()) <= relB - 40, "relations with the injured crashed");
            helper.assertTrue(Ledger.relation(c.id(), a.id()) < relC, "and soured with every town that heard");
            helper.assertTrue(!Accords.nonAggression(a.id(), b.id()), "the pact is no more");
            helper.assertTrue(Wars.atWar(a.id(), b.id()), "a proud, stronger injured party went to war over it");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ dp05

    /** A threat from the stronger town: the timid leader yields to its demands, the proud one throws them out. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dp05_threat")
    public static void dp05_threat(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 1906400;
        Villages.Village big = town(level, x, 16), proud = town(level, x + 300, 4), timid = town(level, x + 600, 4);
        helper.assertTrue(big != null && proud != null && timid != null, "three towns");
        helper.runAtTickTime(20, () -> {
            meet(big.id(), proud.id(), 0);
            meet(big.id(), timid.id(), 0);
            Ledger.addCoins(proud.id(), 200);
            Ledger.addCoins(timid.id(), 200);
            Parley.characterForTests(proud.id(), ParleyLines.Character.PROUD);
            Parley.characterForTests(timid.id(), ParleyLines.Character.TIMID);
            Parley.Mood mp = Parley.moodAfterForTests(level, proud.id(), big.id(), Parley.Tone.THREAT);
            Parley.Mood mt = Parley.moodAfterForTests(level, timid.id(), big.id(), Parley.Tone.THREAT);
            Parley.Read rp = Parley.evaluate(level, proud.id(), big.id(),
                List.of(new Accords.Clause(Accords.Kind.ULTIMATUM, proud.id(), big.id(), 20, 0, "-", null)), mp);
            Parley.Read rt = Parley.evaluate(level, timid.id(), big.id(),
                List.of(new Accords.Clause(Accords.Kind.ULTIMATUM, timid.id(), big.id(), 20, 0, "-", null)), mt);
            Kit.log("dp05 proud " + mp + " score " + rp.score() + "; timid " + mt + " score " + rt.score());
            helper.assertTrue(mp.warmth() <= -20 && mp.fear() == 0, "the threat backfires on the proud");
            helper.assertTrue(mt.fear() > 0, "it frightens the timid");
            helper.assertTrue(!rp.yes(), "the proud leader refuses the demands");
            helper.assertTrue(rt.yes(), "the timid one yields");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ dp06

    /** Terms a little too dear: the leader answers with a counter it would sign. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dp06_counter")
    public static void dp06_counter(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 1908000;
        Villages.Village a = town(level, x, 8), b = town(level, x + 300, 8);
        helper.assertTrue(a != null && b != null, "two towns");
        helper.runAtTickTime(20, () -> {
            meet(a.id(), b.id(), 25);
            Ledger.addCoins(a.id(), 300);
            Ledger.addCoins(b.id(), 120);
            Parley.characterForTests(b.id(), ParleyLines.Character.GREEDY);
            List<Accords.Clause> ask = List.of(new Accords.Clause(Accords.Kind.COINS, b.id(), a.id(), 40, 0, "-", null),
                new Accords.Clause(Accords.Kind.TRADE, a.id(), b.id(), 0, 0, "-", null));
            Parley.Read r = Parley.evaluate(level, b.id(), a.id(), ask, Parley.Mood.NONE);
            Parley.Counter c = Parley.counter(level, b.id(), a.id(), ask, Parley.Mood.NONE);
            Kit.log("dp06 score " + r.score() + "; counter " + (c == null ? "none" : c.why()));
            helper.assertTrue(!r.yes(), "the terms as asked are refused");
            helper.assertTrue(c != null, "a counter-offer is made");
            helper.assertTrue(Parley.evaluate(level, b.id(), a.id(), c.clauses(), Parley.Mood.NONE).yes(), "and the leader would sign its own counter");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ dp07

    /** Two folk leaders with a common enemy sign a pact of their own accord, and the world hears of it. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dp07_folk")
    public static void dp07_folk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 1909600;
        Villages.Village a = town(level, x, 7), b = town(level, x + 300, 7), foe = town(level, x + 600, 10);
        helper.assertTrue(a != null && b != null && foe != null, "three towns");
        helper.runAtTickTime(20, () -> {
            long day = day(level);
            meet(a.id(), b.id(), 30);
            meet(a.id(), foe.id(), -70);
            meet(b.id(), foe.id(), -70);
            Parley.characterForTests(a.id(), ParleyLines.Character.GENIAL);
            Parley.characterForTests(b.id(), ParleyLines.Character.HONOURABLE);
            boolean signed = Parley.betweenFolkNow(level, a.id(), b.id(), day, new Random(5));
            Kit.log("dp07 signed " + signed + ": " + Accords.lines(a.id()) + "; news " + Accords.news());
            helper.assertTrue(signed, "the leaders signed");
            helper.assertTrue(Accords.defends(a.id(), b.id()), "a pact against the common enemy");
            helper.assertTrue(!Accords.news().isEmpty(), "and the news went round");
            meet(a.id(), foe.id(), 30);
            meet(b.id(), foe.id(), 30);
            helper.assertTrue(!Parley.betweenFolkNow(level, a.id(), foe.id(), day, new Random(5)) || !Accords.defends(a.id(), foe.id()),
                "no pact where there is no common cause");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ dp08

    /** A letter goes by the town's rider: still on the road before the ride's time, read and answered after it. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dp08_letter")
    public static void dp08_letter(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 1911200;
        Villages.Village a = town(level, x, 7), b = town(level, x + 300, 7);
        helper.assertTrue(a != null && b != null, "two towns");
        helper.runAtTickTime(20, () -> {
            meet(a.id(), b.id(), 20);
            long now = level.getGameTime(), ride = Letters.travel(a.id(), b.id());
            String id = Letters.postForTests(level, a.id(), b.id(), List.of(new Accords.Clause(Accords.Kind.NON_AGGRESSION, a.id(), b.id(), 0, 0, "-", null)));
            Letters.tick(level, now + ride / 2);
            String half = Letters.stateForTests(a.id(), id);
            Letters.tick(level, now + ride + 1);
            String after = Letters.stateForTests(a.id(), id);
            Kit.log("dp08 ride " + ride + " ticks: halfway " + half + "; after " + after + "; replies " + Letters.repliesForTests(a.id()));
            helper.assertTrue(ride >= 1200, "a ride takes time");
            helper.assertTrue(half.startsWith("ROAD"), "still on the road halfway");
            helper.assertTrue(after.startsWith("READ"), "read once the ride is done");
            helper.assertTrue(!Letters.repliesForTests(a.id()).isEmpty(), "and the answer is on its way back");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ dp09

    /** A talk at the table: a greeting, remarks, answers to each tone; never the same line twice in it. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dp09_talk")
    public static void dp09_talk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 1912800;
        Villages.Village a = town(level, x, 7), b = town(level, x + 300, 7);
        helper.assertTrue(a != null && b != null, "two towns");
        helper.runAtTickTime(20, () -> {
            meet(a.id(), b.id(), 5);
            Parley.characterForTests(b.id(), ParleyLines.Character.GENIAL);
            List<String> talk = Parley.talkForTests(level, UUID.randomUUID(), b.id(), a.id(), "tone:COURTEOUS", "small", "tone:FLATTER", "tone:FLATTER",
                "tone:FLATTER", "small", "tone:BLUNT", "tone:COURTEOUS");
            Set<String> seen = new HashSet<>();
            List<String> dup = new ArrayList<>();
            for (String l : talk) if (!l.startsWith("warmth") && !seen.add(l)) dup.add(l);
            Kit.log("dp09 the talk: " + String.join(" / ", talk));
            helper.assertTrue(talk.size() >= 17, "every turn answered: " + talk.size());
            helper.assertTrue(dup.isEmpty(), "never the same line twice: " + dup);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ dp10

    /** The war bar's seam: terms written, a ceasefire offered, a surrender signed; and a war over that peace a breach. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dp10_peace")
    public static void dp10_peace(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        start(level);
        int x = 1914400;
        Villages.Village a = town(level, x, 12), b = town(level, x + 300, 5);
        helper.assertTrue(a != null && b != null, "two towns");
        helper.runAtTickTime(20, () -> {
            long day = day(level);
            meet(a.id(), b.id(), -60);
            Ledger.addCoins(b.id(), 200);
            helper.assertTrue(WarAndPeace.declare(level, a.id(), b.id(), day, WarAndPeace.Goal.TRIBUTE, 10, "the tests' war"), "war");
            Treaties.Treaty terms = Treaties.talksTerms(level, a.id(), b.id(), false);
            Treaties.Offer cease = Treaties.offerCeasefire(level, b.id(), a.id(), 2);
            Kit.log("dp10 terms " + terms.words() + "; ceasefire " + cease.accepted() + " — " + cease.said());
            helper.assertTrue(!terms.terms().isEmpty(), "the winner writes terms");
            helper.assertTrue(!cease.said().isEmpty(), "the ceasefire is answered in the leader's words");
            if (Wars.atWar(a.id(), b.id())) {
                Treaties.Treaty t = Treaties.surrender(level, b.id(), a.id());
                Kit.log("dp10 surrender: " + t.words());
            }
            helper.assertTrue(!Wars.atWar(a.id(), b.id()), "the war is over");
            helper.assertTrue(Accords.nonAggression(a.id(), b.id()), "the peace stands in the books");
            WarAndPeace.declare(level, a.id(), b.id(), day + 1, WarAndPeace.Goal.TRIBUTE, 10, "again");
            helper.assertTrue(Accords.perfidy(a.id(), day + 1) > 0, "a war over a signed peace is a breach");
            helper.succeed();
        });
    }
}
