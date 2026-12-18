package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.Showcase;
import com.jrpetty.mcassistant.entity.BigPremises;
import com.jrpetty.mcassistant.entity.BuildingAudit;
import com.jrpetty.mcassistant.entity.Cafe;
import com.jrpetty.mcassistant.entity.Renovation;
import com.jrpetty.mcassistant.entity.Restore;
import com.jrpetty.mcassistant.entity.TownBlocks;
import com.jrpetty.mcassistant.entity.TownLife;
import com.jrpetty.mcassistant.entity.goal.Blueprints;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * [basedesign] The trades' small premises drawn afresh (tools/base_design.py), and the businesses already standing in a
 * saved world when the drawings changed:
 * <ul>
 * <li><b>bd01</b>: every trade's small premises stamped to the drawing of before (as the released game built them, kept as
 *     "&lt;trade&gt;_old"), on the town's register under its trade's name and stamped for renovation as the released game
 *     stamped it. With the new drawings and nothing done about it, every one of them would be queued: its repairs find it
 *     wrong against the new drawing, its renovation finds its design out of date. Then the world is opened with the new
 *     drawings (BigPremises.keepOldBases, what a world saved before them gets on its first opening): none is queued for
 *     repair or renovation, none has renovation work before it, none is flagged half built (its fidelity whole), the
 *     audit finds nothing of its bar in it, its door, its counters and its Iron Age storey are its own drawing's, and all
 *     of that holds over a save and a load. A roadside inn the town put up to the old drawing (off the register) keeps it
 *     too; a business built now stands to the new drawing and is never taken for an old one.</li>
 * <li><b>bd02</b>: the new small premises stood up as the showcase stamps them, each looked over as the large and grand
 *     tiers are (BigPremisesGameTests.lookOver): every block there, the audit's bar clear, every floor walked to from the
 *     front door and lit to eight, its working parts where they are drawn, its counters, tables and street door as the
 *     town reads them. (The open-fronted ones, with no street door to walk in by, get the audit and their parts.)</li>
 * </ul>
 * <p>On ground of their own: x 7,560,000 to 7,561,000, z 75,600.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class BaseDesignGameTests {

    private static final String EMPTY = "empty";
    private static final int X = 7560000, Z = 75600, GAP = 26;

    /** The trades that the Iron Age puts a storey on (Ages.TALL). */
    private static final Set<String> RAISED = Set.of("shop", "cafe", "tavern", "workshop", "brewery", "smithy");

    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "bd01_old_bases_kept")
    public static void bd01_standing_businesses_keep_their_drawing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, X, Z, 3, 40);
        UUID id = t.id();
        List<String> trades = new ArrayList<>(BigPremises.TRADES);
        trades.sort(null);
        int x1 = X + GAP * trades.size();
        int zr = Z + 70;
        Kit.hold(level, (X + x1) / 2, zr, (x1 - X) / 2 + 30);
        Kit.prepare(level, (X + x1) / 2, zr, (x1 - X) / 2 + 30);
        int y = t.heart().getY();
        BigPremisesGameTests.stage(level, X - 16, x1 + 16, zr - 16, zr + 16, y);
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            ok.that(Ledger.basesDrawn() == BigPremises.BASES, "a register begun now starts sorted to the new drawings ("
                + Ledger.basesDrawn() + ")");
            // ---- the old premises, as the released game built and stamped them
            List<Ledger.Building> old = new ArrayList<>();
            for (int i = 0; i < trades.size(); i++) {
                String trade = trades.get(i), was = BigPremises.oldOf(trade);
                ok.that(Blueprints.has(was) && Blueprints.version(was) != Blueprints.version(trade),
                    trade + ": its old drawing kept, and not the new one");
                BlockPos at = new BlockPos(X + GAP * i, y, zr);
                BuildGoal.stamp(level, was, at, Direction.NORTH, 13, Showcase.painter(Showcase.OAK));
                Ledger.built(id, trade, at, Direction.NORTH);
                Renovation.Stamp s = Renovation.stamp(id, at);
                if (s != null) {
                    Renovation.stampForTests(id, at, new Renovation.Stamp(Blueprints.version(was), trade, s.theme(), s.age(), s.style(), s.day()));
                }
                old.add(new Ledger.Building(trade, at, Direction.NORTH));
            }
            // ---- and a roadside inn the town put up on a road (off the register: Roadside), to the old drawing
            BlockPos road = new BlockPos(X - GAP, y, zr);
            BuildGoal.stamp(level, BigPremises.oldOf("inn"), road, Direction.NORTH, 13, Showcase.painter(Showcase.OAK));
            Ledger.note(id, "tw.inn." + UUID.randomUUID(), road.getX() + "," + road.getY() + "," + road.getZ() + "," + Direction.NORTH.get2DDataValue()
                + ",open,1,-,-1,0,0,0,0,0,");
            Ledger.Building roadInn = new Ledger.Building("inn", road, Direction.NORTH);
            ok.that(!Restore.diff(level, roadInn, "inn").isEmpty(), "unsorted, the roadside inn reads wrong against the new drawing");
            // ---- the hazard: the new drawings read over the old buildings, with nothing done about it
            List<BlockPos> wouldRenovate = Renovation.surveyForTests(level, t.v());
            int wouldRepair = 0;
            for (Ledger.Building b : old) {
                int fixes = Restore.diff(level, id, b).size();
                ok.that(fixes > 0, b.structure() + ": the new drawing differs from the old building (" + fixes + " cells)");
                if (fixes > 0) wouldRepair++;
            }
            ok.that(wouldRenovate.size() == old.size(), "unsorted, every old business is queued for renovation ("
                + wouldRenovate.size() + " of " + old.size() + ")");
            Kit.log("[VT] bd01 unsorted: " + wouldRepair + " would be repaired, " + wouldRenovate.size() + " renovated");
            // ---- the world opened with the new drawings
            int kept = BigPremises.keepOldBases(id);
            ok.that(kept == old.size() + 1, "every old business kept to its drawing, the roadside inn too (" + kept + " of " + (old.size() + 1) + ")");
            ok.that(BigPremises.standing("inn", road).equals(BigPremises.oldOf("inn")) && Restore.diff(level, roadInn, "inn").isEmpty(),
                "the roadside inn stands to its old drawing and is whole against it");
            ok.that(BigPremises.keepOldBases(id) == 0, "sorted once: a second look keeps nothing more");
            lookedOver(level, t, old, ok, "opened");
            // ---- over a save and a load
            BigPremises.reloadForTests(level.registryAccess());
            Ledger.reloadForTests();
            lookedOver(level, t, old, ok, "reloaded");
            // ---- the world's flag: a register saved before the new drawings reads unsorted, and is sorted once
            Ledger.basesDrawn(0);
            Ledger.reloadForTests();
            ok.that(Ledger.basesDrawn() == 0, "the register keeps which drawings it is sorted to over a save and a load");
            Ledger.basesDrawn(BigPremises.BASES);
            // ---- built now: today's drawing
            BlockPos fresh = new BlockPos(x1, y, zr);
            BuildGoal.stamp(level, "shop", fresh, Direction.NORTH, 13, Showcase.painter(Showcase.OAK));
            Ledger.built(id, "shop", fresh, Direction.NORTH);
            Ledger.Building nb = new Ledger.Building("shop", fresh, Direction.NORTH);
            ok.that(BigPremises.drawingOf(nb).equals("shop"), "a shop built now stands to the new drawing: " + BigPremises.drawingOf(nb));
            ok.that(Restore.diff(level, id, nb).isEmpty(), "a shop built now is whole against the new drawing");
            List<BlockPos> q = Renovation.surveyForTests(level, t.v());
            ok.that(!q.contains(fresh), "a shop built now is not queued for renovation: " + q);
            BigPremises.sortBases(level.getServer());                    // the world opened again: sorted already, nothing done
            ok.that(BigPremises.drawingOf(nb).equals("shop"), "nor is it taken for an old one when the world is next opened: "
                + BigPremises.drawingOf(nb));
            if (ok.clean()) helper.succeed(); else helper.fail(ok.summary());
        });
    }

    /** Every old business as the world opened with the new drawings has it: nothing queued, nothing out of place. */
    private static void lookedOver(ServerLevel level, PropertyKit.T t, List<Ledger.Building> old, Kit.Expect ok, String when) {
        UUID id = t.id();
        List<BlockPos> renovate = Renovation.surveyForTests(level, t.v());
        Restore.surveyAll(level, t.v());
        for (Ledger.Building b : old) {
            String trade = b.structure(), was = BigPremises.oldOf(trade), tag = trade + " (" + when + ")";
            ok.that(BigPremises.drawingOf(b).equals(was), tag + ": stands to its old drawing (" + BigPremises.drawingOf(b) + ")");
            ok.that(BuildGoal.plan(trade, b.anchor(), b.facing(), 13).size() == BuildGoal.plan(was, b.anchor(), b.facing(), 13).size(),
                tag + ": its plan is its old drawing's");
            List<Restore.Fix> fixes = Restore.diff(level, id, b);
            ok.that(fixes.isEmpty(), tag + ": nothing for the repairs (" + fixes.size() + (fixes.isEmpty() ? "" : ", first " + fixes.get(0).kind()
                + " at " + fixes.get(0).pos().subtract(b.anchor()).toShortString()) + ")");
            ok.that(Restore.jobFor(id, b.anchor()) == null, tag + ": not on the repair list");
            ok.that(!renovate.contains(b.anchor()), tag + ": not on the renovation list");
            Map<Renovation.Kind, Integer> work = Renovation.workForTests(level, t.v(), b);
            ok.that(work.isEmpty(), tag + ": no renovation work before it " + work);
            Renovation.Stamp s = Renovation.stamp(id, b.anchor());
            ok.that(s != null && s.drawing().equals(was) && s.version() == Blueprints.version(was),
                tag + ": its renovation stamp is its old drawing's: " + s);
            double fidelity = Restore.fidelity(level, id, b);
            ok.that(fidelity >= 0.999, tag + ": whole, not half built (" + Math.round(fidelity * 1000) / 10.0 + "%)");
            BuildingAudit.Report r = new BuildingAudit.Report();
            BuildingAudit.building(level, t.v(), trade, TownBlocks.designOf(id, b), b.anchor(), b.facing(), r);
            List<String> bar = new ArrayList<>();
            for (String k : BuildingAudit.BAR) if (r.count(k) > 0) bar.add(k + " " + r.count(k) + " " + r.examples.getOrDefault(k, List.of()));
            ok.that(bar.isEmpty(), tag + ": the audit finds nothing of its bar " + bar);
            BlockPos door = TownLife.fittings(b).door(), oldDoor = null;
            for (BuildGoal.Placement p : BuildGoal.plan(was, b.anchor(), b.facing(), 13)) {
                if (p.part() == BuildGoal.Part.DOOR && (oldDoor == null || p.pos().getY() < oldDoor.getY())) oldDoor = p.pos();
            }
            ok.that(java.util.Objects.equals(door, oldDoor), tag + ": its street door is the one that stands (" + door + ")");
            if (trade.equals("shop")) {
                int casks = 0;
                for (Blueprints.Cell c : Blueprints.cells(was)) {
                    if (c.key().part() == BuildGoal.Part.BARREL && !hasAbove(was, c)) casks++;
                }
                ok.that(Cafe.counters(b).size() == casks, tag + ": its counters are its own casks (" + Cafe.counters(b).size() + " of " + casks + ")");
            }
            if (RAISED.contains(trade)) {
                String up = BigPremises.standing(trade + Blueprints.TALL, b.anchor());
                ok.that(up.equals(was + Blueprints.TALL) && Blueprints.has(up), tag + ": the Iron Age's storey goes on its own drawing (" + up + ")");
            }
        }
        Kit.log("[VT] bd01 " + when + ": " + old.size() + " old businesses, renovation list " + renovate + ", repair list " + Restore.queue(id).size());
    }

    private static boolean hasAbove(String drawing, Blueprints.Cell c) {
        for (Blueprints.Cell o : Blueprints.cells(drawing)) if (o.dx() == c.dx() && o.dz() == c.dz() && o.h() == c.h() + 1) return true;
        return false;
    }

    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "bd02_new_bases_stand")
    public static void bd02_the_new_small_premises_stand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        List<String> trades = new ArrayList<>(BigPremises.TRADES);
        trades.sort(null);
        int z = Z + 160, x1 = X + GAP * trades.size();
        Kit.hold(level, (X + x1) / 2, z, (x1 - X) / 2 + 30);
        Kit.prepare(level, (X + x1) / 2, z, (x1 - X) / 2 + 30);
        int y = Kit.surface(level, X, z).getY();
        BigPremisesGameTests.stage(level, X - 20, x1 + 20, z - 20, z + 20, y);
        List<BlockPos> anchors = new ArrayList<>();
        for (int i = 0; i < trades.size(); i++) {
            BlockPos at = new BlockPos(X + GAP * i, y, z);
            BuildGoal.stamp(level, trades.get(i), at, Direction.NORTH, 13, Showcase.painter(Showcase.OAK));
            anchors.add(at);
        }
        helper.runAfterDelay(100, () -> {
            Kit.Expect ok = new Kit.Expect();
            for (int i = 0; i < trades.size(); i++) {
                String name = trades.get(i);
                BlockPos at = anchors.get(i);
                boolean door = false;
                for (Blueprints.Cell c : Blueprints.cells(name)) if (c.key().part() == BuildGoal.Part.DOOR) door = true;
                if (door) {
                    BigPremisesGameTests.lookOver(level, name, at, ok);
                    continue;
                }
                BuildingAudit.Report r = new BuildingAudit.Report();
                BuildingAudit.building(level, null, name, name, at, Direction.NORTH, r);
                List<String> bar = new ArrayList<>();
                for (String k : BuildingAudit.BAR) if (r.count(k) > 0) bar.add(k + " " + r.count(k) + " " + r.examples.getOrDefault(k, List.of()));
                ok.that(bar.isEmpty(), name + ": the audit finds nothing of its bar (" + bar + ")");
                int missing = 0;
                for (BuildGoal.Placement p : BuildGoal.plan(name, at, Direction.NORTH, 13)) {
                    if (p.part() == BuildGoal.Part.CLEAR || p.part() == BuildGoal.Part.FLOWER || p.part() == BuildGoal.Part.CARPET) continue;
                    if (level.getBlockState(p.pos()).isAir()) missing++;
                }
                ok.that(missing == 0, name + ": every block drawn is there (" + missing + " missing)");
                Kit.log("[VT] basedesign " + name + ": open-fronted, audit " + r.line());
            }
            if (ok.clean()) helper.succeed(); else helper.fail(ok.summary());
        });
    }
}
