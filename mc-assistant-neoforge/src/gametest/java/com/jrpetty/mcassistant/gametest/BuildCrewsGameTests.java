package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.HomeSites;
import com.jrpetty.mcassistant.entity.Leader;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A thriving town builds faster (Villages.thriving, crewsAllowed, projectFor): with food to spare and a
 * bed for nearly everyone, a town of sixteen has two crews raising two different buildings at once, and
 * a short wait between one project and the next; short of food, it is back to one crew and the old pace.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class BuildCrewsGameTests {

    private static final String EMPTY = "empty";

    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "bc01_crews")
    public static void bc01_crews(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 550000, z = 60000;
        Kit.hold(level, x, z, 24);
        Kit.prepare(level, x, z, 24);
        BlockPos at = Kit.surface(level, x, z);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, at, 0.0F);
            helper.assertTrue(f != null, "a folk");
            folk.add(f);
        }
        UUID v = folk.get(0).ownerId();
        long now = level.getGameTime();

        Leader.booksForTests(v, new Leader.Books(2000, 120, 50, 120.0, 50.0, 40.0, Leader.Plan.STEADY, 0L));
        Kit.log("bc01 steady: thriving " + Villages.thriving(v) + ", crews " + Villages.crewsAllowed(v) + ", housing " + Villages.housing(v));
        helper.assertTrue(Villages.crewsAllowed(v) == 1, "a town getting by builds one thing at a time");

        Leader.booksForTests(v, new Leader.Books(4000, 200, 50, 200.0, 50.0, 80.0, Leader.Plan.PLENTY, 0L));
        Villages.bedsForTests(v, now, 14);          // a bed for all but two
        helper.assertTrue(Villages.thriving(v), "food to spare and a bed for nearly all: a thriving town");
        helper.assertTrue(Villages.crewsAllowed(v) == 2, "a thriving town of sixteen has two crews: " + Villages.crewsAllowed(v));

        UUID a = folk.get(1).getUUID(), b = folk.get(2).getUUID(), c = folk.get(3).getUUID();
        helper.assertTrue(Villages.isLead(v, a, now), "the first hand takes a crew");
        String pa = Villages.projectFor(v, a);
        Villages.leadOn(v, a, pa);
        helper.assertTrue(Villages.isLead(v, b, now), "a second hand takes the second crew");
        String pb = Villages.projectFor(v, b);
        Villages.leadOn(v, b, pb);
        boolean third = Villages.isLead(v, c, now);
        Kit.log("bc01 thriving: wanted " + Villages.projectsWanted(v) + "; crews " + Villages.crewsReport(v, now) + "; a third hand leads " + third);
        helper.assertTrue(pa != null && pb != null && !pa.equals(pb), "two crews raise two different buildings: " + pa + ", " + pb);
        helper.assertTrue(!third, "no third crew in a town of sixteen");
        helper.assertTrue(Villages.ledByAnother(v, c, now), "the third hand sees both crews in other hands");
        helper.assertTrue(pa.equals(Villages.projectFor(v, a)), "a crew keeps to its building");
        helper.succeed();
    }

    private static long houses(UUID v) {
        return com.jrpetty.mcassistant.village.Ledger.buildings(v).stream().filter(b -> b.structure().equals("house")).count();
    }

    /**
     * [homes97] A town of forty-four with thirty in tents and its stores full: houses side by side, each its own crew and its own
     * lot, all of them houses in the town's books; one half laid before a restart taken up on the same ground; with bare
     * stores one at a time again, those begun still finished.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "bc02_houses_side_by_side")
    public static void bc02_houses_side_by_side(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 553000, z = 60000;
        Kit.hold(level, x, z, 112);
        Kit.prepare(level, x, z, 112);
        BlockPos at = Kit.surface(level, x, z);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < 44; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, at, 0.0F);
            helper.assertTrue(f != null, "a folk");
            folk.add(f);
        }
        UUID v = folk.get(0).ownerId();
        long now = level.getGameTime();
        Kit.Expect ok = new Kit.Expect();
        for (String done : new String[]{ "storage", "shelter", "storehouse" }) Villages.noteProject(v, done, now);   // (what comes before any house)
        Villages.tentedForTests(v, 30);
        HomeSites.stockForTests(v, now, 0);
        ok.that(Villages.homesFirst(v) && HomeSites.atOnce(v) == 1, "bare stores: one house at a time, " + HomeSites.atOnce(v));
        HomeSites.stockForTests(v, now, 20000);
        int may = HomeSites.atOnce(v), crews = Villages.crewsAllowed(v);
        ok.that(may == 4 && crews >= 5 && crews <= 6, "full stores: four houses and a crew over, " + may + " and " + crews);

        List<String> keys = new ArrayList<>();
        List<Villages.Site> lots = new ArrayList<>();
        List<UUID> leads = new ArrayList<>();
        for (int i = 0; i < crews; i++) {
            UUID me = folk.get(i).getUUID();
            if (!Villages.isLead(v, me, now)) { ok.that(false, "crew " + (i + 1) + " taken"); continue; }
            String p = Villages.projectFor(v, me);
            if (p == null) continue;
            Villages.leadOn(v, me, p);
            if (!HomeSites.isHouse(p)) continue;
            Villages.Site s = Villages.siteFor(level, v, p);
            ok.that(s != null, "a lot for the " + p + ": " + Villages.lotReport(v));
            if (s == null) continue;
            keys.add(p);
            lots.add(s);
            leads.add(me);
        }
        Kit.log("bc02 crews " + Villages.crewsReport(v, now) + "; houses " + keys + " at " + lots.stream().map(s -> s.anchor().toShortString()).toList());
        ok.that(keys.size() == 4 && new java.util.HashSet<>(keys).size() == 4, "four crews on four houses: " + keys);
        for (int i = 0; i < lots.size(); i++) for (int j = i + 1; j < lots.size(); j++) {
            int[] a = BuildGoal.footprint("house");
            BlockPos p = lots.get(i).anchor(), q = lots.get(j).anchor();
            ok.that(Math.max(Math.abs(p.getX() - q.getX()), Math.abs(p.getZ() - q.getZ())) > 2 * Math.min(a[0], a[1]), "apart: " + p.toShortString() + ", " + q.toShortString());
        }
        for (UUID me : leads) ok.that(Villages.projectFor(v, me) != null && keys.contains(Villages.projectFor(v, me)), "each crew keeps to its house");
        helper.assertTrue(keys.size() >= 3, "houses to go on with: " + keys);

        // One of them up: a house in the books, whatever it was held under, and the others still going.
        String done = keys.get(1);
        long had = houses(v);
        Villages.noteProject(v, done, now);
        ok.that(houses(v) == had + 1, "a house more in the books: " + had + " to " + houses(v));
        ok.that(com.jrpetty.mcassistant.village.Ledger.buildings(v).stream().anyMatch(b -> b.structure().equals("house") && b.anchor().equals(lots.get(1).anchor())), "on its own lot");
        ok.that(com.jrpetty.mcassistant.village.Ledger.buildings(v).stream().noneMatch(b -> b.structure().indexOf('+') >= 0), "no house+2 in the books");
        ok.that(!Villages.sitesOf(v).containsKey(done) && Villages.sitesOf(v).containsKey(keys.get(0)) && Villages.sitesOf(v).containsKey(keys.get(2)), "the others still going up: " + Villages.sitesOf(v).keySet());

        // A restart with one of them half laid and another not begun.
        String half = keys.get(2), bare = keys.get(0);
        Villages.Site hs = lots.get(2);
        int laid = 0;
        for (BuildGoal.Placement pl : BuildGoal.plan("house", hs.anchor(), hs.facing(), 13)) {
            if (pl.part() != BuildGoal.Part.BLOCK || pl.pos().getY() > hs.anchor().getY()) continue;
            level.setBlock(pl.pos(), net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState(), 2);
            laid++;
        }
        Villages.forgetSitesForTests(v);
        HomeSites.stockForTests(v, now, 0);                                          // (and the stores run down since)
        ok.that(HomeSites.atOnce(v) == 1, "one at a time again");
        ok.that(half.equals("house") || Villages.projectFor(v, leads.get(2)) != null && Villages.projectFor(v, leads.get(2)).equals(half), "the begun one still wanted: " + Villages.projectFor(v, leads.get(2)));
        Villages.Site again = Villages.siteFor(level, v, half);
        ok.that(laid > 0 && again != null && again.anchor().equals(hs.anchor()) && again.facing() == hs.facing(), "taken up on its own ground: " + again + " for " + hs);
        Villages.Site first = Villages.siteFor(level, v, bare);
        ok.that(first != null && !first.anchor().equals(hs.anchor()), "one not begun: a lot found for it afresh: " + first);

        // After another restart something else is asked for before the half-laid house is: never on its ground, nor against it.
        Villages.forgetSitesForTests(v);
        int[] had2 = com.jrpetty.mcassistant.entity.Footways.footprint("house", hs.anchor(), hs.facing(), true);
        for (String other : new String[]{ "hall", "terrace", "smeltery", "workshop" }) {
            Villages.Site s = Villages.siteFor(level, v, other);
            if (s == null) { Kit.log("bc02 no lot for the " + other + " here"); continue; }
            int gap = com.jrpetty.mcassistant.entity.Footways.gap(had2, com.jrpetty.mcassistant.entity.Footways.footprint(other, s.anchor(), s.facing(), true));
            ok.that(gap >= 1, "the " + other + " clear of the house a restart left half laid: " + gap + " between");
        }
        ok.that(com.jrpetty.mcassistant.entity.goal.Blueprints.cells("house+3") == com.jrpetty.mcassistant.entity.goal.Blueprints.cells("house"), "drawn as a house");
        ok.that(!Villages.spoken("house+2").contains("+"), "spoken of as a house: " + Villages.spoken("house+2"));
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }
}
