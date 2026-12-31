package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.AdminTools;
import com.jrpetty.mcassistant.entity.CityGrowth;
import com.jrpetty.mcassistant.entity.CityPlan;
import com.jrpetty.mcassistant.entity.Founding;
import com.jrpetty.mcassistant.entity.Layouts;
import com.jrpetty.mcassistant.entity.TownGreens;
import com.jrpetty.mcassistant.entity.TownLife;
import com.jrpetty.mcassistant.entity.TownTrees;
import com.jrpetty.mcassistant.entity.TownWork;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownLayout;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * [layout409] Towns laid out to their ground, on streets that bend.
 * <ul>
 * <li><b>ly01</b>: a founding walks the ground first (a lake to the east), draws its streets to it, and the town is built on them:
 *     every house on a lot of its own layout with no street under it, its street walked from the square, an address nobody else
 *     has; the bends paved; the corners signed; trees on the greens.</li>
 * <li><b>ly02</b>: an old town keeps the streets it has, and its fourth ring bends: its ground walked first, the lots it had all
 *     where they were, houses on the new ring's streets.</li>
 * </ul>
 * x 5,950,000 to 6,000,000, z 96000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class LayoutGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 96000;

    @GameTest(template = EMPTY, timeoutTicks = 20000, batch = "ly01_drawn_to_its_ground")
    public static void ly01_drawn_to_its_ground(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Founding.resetForTests(level.getServer());
        CityGrowth.resetForTests();
        Layouts.liveForTests(true);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        int x = 5950000, reach = TownPlan.reach(4) + 24;
        Kit.hold(level, x, Z, reach);
        Kit.prepare(level, x, Z, reach);
        BlockPos heart = Kit.surface(level, x, Z);
        // A lake to the east, from seventy blocks out to a hundred, thirty each way.
        int y = heart.getY() - 1;
        for (int dx = 70; dx <= 104; dx++) for (int dz = -30; dz <= 30; dz++) {
            level.setBlock(new BlockPos(x + dx, y, Z + dz), Blocks.WATER.defaultBlockState(), 2);
            level.setBlock(new BlockPos(x + dx, y - 1, Z + dz), Blocks.WATER.defaultBlockState(), 2);
        }
        Founding.Outcome o = Founding.foundNow(level, heart, 40, 0F, null);
        Kit.log("[VT] ly01 founding: " + o.message());
        final int[] stage = { 0 };
        helper.onEachTick(() -> {
            if (stage[0] != 0 || Founding.near(level, heart, 8) || Founding.settling(level, heart, 16)) return;
            stage[0] = 1;
            Villages.Village v = Villages.nearest(level, heart, 96);
            if (v == null) { helper.fail("no village"); return; }
            try {
                drawn(helper, level, v);
            } catch (RuntimeException e) {
                Kit.log("[VT] ly01 threw " + e);
                helper.fail("threw " + e);
            }
        });
    }

    private static void drawn(GameTestHelper helper, ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        BlockPos c = v.centre();
        TownLayout t = Layouts.of(id);
        Kit.log("[VT] ly01 layout " + t.seed + " from ring " + t.from + "; the survey: " + Ledger.note(id, Layouts.WORDS));
        helper.assertTrue(t.bent() && t.from == 0, "the town has streets of its own from its founding");
        helper.assertTrue(t.land.bad(86, 0) && !t.land.bad(0, 60), "the lake is on the survey, the meadow is not");
        helper.assertTrue(TownLayout.read(Ledger.note(id, Layouts.NOTE)).lots().size() == t.lots().size(), "its layout is written in its books");
        Villages.ageForTests(id, Villages.Age.IRON);
        Kit.stockForGrowth(level, v);
        int built = 0;
        List<String> why = new ArrayList<>();
        for (String s : new String[]{ "storehouse", "tavern", "smithy", "chapel", "school" }) {
            var r = AdminTools.buildProject(level, v, s, false);
            if (r.ok()) built++; else why.add(s + ": " + r.text());
        }
        for (int k = 0; k < 40; k++) {
            var r = AdminTools.buildProject(level, v, "house", false);
            if (r.ok()) built++; else why.add("house: " + r.text());
        }
        Kit.log("[VT] ly01 built " + built + "; not: " + why.stream().distinct().limit(4).toList() + "; " + Villages.lotReport(id));
        helper.assertTrue(built >= 30, "a town of some size on its bent streets: " + built);
        Set<String> had = new HashSet<>();
        int twice = 0, addressed = 0, bends = 0, unreached = 0;
        for (Ledger.Building b : Ledger.buildings(id)) {
            int[] box = BuildGoal.box(b.structure(), b.anchor(), b.facing(), false);
            int in = 0;
            for (int bx = box[0]; bx <= box[1]; bx++) for (int bz = box[2]; bz <= box[3]; bz++) {
                int dx = bx - c.getX(), dz = bz - c.getZ();
                if (t.isStreet(dx, dz) && !t.isPath(dx, dz)) in++;
            }
            helper.assertTrue(in == 0 || b.structure().equals("gate"), "no street under the " + b.structure() + " at "
                + (b.anchor().getX() - c.getX()) + "," + (b.anchor().getZ() - c.getZ()) + ": " + in);
            if (!b.structure().equals("house")) continue;
            int dx = b.anchor().getX() - c.getX(), dz = b.anchor().getZ() - c.getZ();
            TownPlan.Lot lot = CityPlan.lotOf(v, b);
            helper.assertTrue(lot != null, "the house at " + dx + "," + dz + " is on a lot of the town's own layout");
            if (!CityPlan.reaches(level, v, lot)) { unreached++; Kit.log("[VT] ly01 unreached: " + lot + " " + lot.x() + "," + lot.z()); }
            if (!t.old(dx, dz)) bends++;
            String[] a = TownLife.address(id, c, b);
            if (a == null) { Kit.log("[VT] ly01 no address at " + dx + "," + dz + " facing " + b.facing()); continue; }
            addressed++;
            if (!had.add(String.join(" ", a))) { twice++; Kit.log("[VT] ly01 twice: " + String.join(" ", a) + " at " + dx + "," + dz); }
        }
        Kit.log("[VT] ly01 addresses: " + had.stream().sorted().limit(14).toList() + " ... " + addressed + ", twice " + twice + "; past the old street " + bends);
        helper.assertTrue(unreached == 0, "every house's street is walked from the square: " + unreached + " not");
        helper.assertTrue(twice == 0, "no two houses with one address: " + twice);
        helper.assertTrue(bends >= 10, "houses out on the streets that bend: " + bends);
        // The bends paved.
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        for (int k = 0; k < 500; k++) {
            if (k % 60 == 0) Kit.stockForGrowth(level, v);
            TownWork.pavingForTests(level, v);
        }
        int curved = 0, laid = 0;
        for (TownLayout.Street s : t.streets()) {
            if (s.way() != TownLayout.Way.ROUND || s.ring() != 1) continue;
            for (int[] p : s.line()) {
                int d = Math.max(Math.abs(p[0]), Math.abs(p[1]));
                if (d > 38 || t.land.bad(p[0], p[1])) continue;                                  // (the corners' sweeps: in from the straight)
                curved++;
                BlockPos g = Kit.surface(level, c.getX() + p[0], c.getZ() + p[1]).below();
                BlockState st = level.getBlockState(g);
                if (!st.is(Blocks.GRASS_BLOCK) && !st.is(Blocks.DIRT)) laid++;
            }
        }
        Kit.log("[VT] ly01 the first street round: " + laid + " of " + curved + " blocks of its corners' sweeps laid");
        helper.assertTrue(curved > 0 && laid * 3 >= curved, "its corners are laid on the sweep: " + laid + " of " + curved);
        // One lamp to a post, however often the hand comes round.
        int lamps = 0, high = 0;
        for (int d = -96; d <= 96; d++) for (int w : new int[]{ -2, 2 }) for (int turn = 0; turn < 2; turn++) {
            BlockPos g = Kit.surface(level, c.getX() + (turn == 0 ? d : w), c.getZ() + (turn == 0 ? w : d));
            if (level.getBlockState(g).is(Blocks.LANTERN) || level.getBlockState(g.below()).is(Blocks.LANTERN) || level.getBlockState(g).is(Blocks.TORCH)) {
                lamps++;
                if (g.getY() > c.getY() + 4) high++;
            }
        }
        Kit.log("[VT] ly01 " + lamps + " lamps along its avenues, " + high + " of them on another's top");
        helper.assertTrue(lamps >= 8 && high == 0, "one lamp to a post: " + lamps + ", stacked " + high);
        // The corners signed.
        TownLife.dressNow(level, id, c, Ledger.buildings(id), List.of());
        int signs = 0;
        Set<String> names = new HashSet<>();
        for (TownLayout.Corner k : t.corners()) {
            if (Math.max(Math.abs(k.x()), Math.abs(k.z())) > 88) continue;
            BlockPos at = Kit.surface(level, c.getX() + k.px(), c.getZ() + k.pz());
            for (int dy = -4; dy <= 1; dy++) for (Direction d : Direction.Plane.HORIZONTAL) {
                if (level.getBlockEntity(at.offset(0, dy, 0).relative(d)) instanceof SignBlockEntity s) {
                    signs++;
                    names.add(s.getFrontText().getMessage(1, false).getString());
                }
            }
        }
        Kit.log("[VT] ly01 " + signs + " signs on its corners: " + names.stream().sorted().limit(20).toList());
        helper.assertTrue(signs >= 8 && names.size() >= 6, "the bent streets' corners are signed: " + signs + ", " + names);
        // Trees on its greens.
        Kit.stockForGrowth(level, v);
        for (int k = 0; k < 3; k++) com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_SAPLING, 32));
        TownTrees.creditForTests(id, 60);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        int did = TownGreens.roundsForTests(level, v, 60);
        int[] n = TownGreens.count(level, v);
        Kit.log("[VT] ly01 greens: " + did + " visits did something; " + n[0] + " of " + n[1] + " trees planted");
        helper.assertTrue(n[1] > 0 && n[0] > 0, "trees on the greens: " + n[0] + " of " + n[1]);
        Layouts.liveForTests(false);
        helper.succeed();
    }

    // ============================================================ ly02: an old town's next ring

    @GameTest(template = EMPTY, timeoutTicks = 20000, batch = "ly02_old_town_bends")
    public static void ly02_old_town_bends(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Founding.resetForTests(level.getServer());
        CityGrowth.resetForTests();
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        int x = 5975000, reach = TownPlan.reach(4) + 24;
        Kit.hold(level, x, Z, reach);
        Kit.prepare(level, x, Z, reach);
        BlockPos heart = Kit.surface(level, x, Z);
        Kit.log("[VT] ly02 founding: " + Founding.foundNow(level, heart, 40, 0F, null).message());
        final int[] stage = { 0, 0 };
        helper.onEachTick(() -> {
            if (stage[0] == 0) {
                if (Founding.near(level, heart, 8) || Founding.settling(level, heart, 16)) return;
                stage[0] = 1;
                Villages.Village v = Villages.nearest(level, heart, 96);
                if (v == null) { helper.fail("no village"); return; }
                UUID id = v.id();
                helper.assertTrue(!Layouts.of(id).bent(), "founded on the old grid");
                Villages.ageForTests(id, Villages.Age.IRON);
                Kit.stockForGrowth(level, v);
                int built = 0;
                for (int k = 0; k < 50 && built < 46; k++) if (AdminTools.buildProject(level, v, "house", false).ok()) built++;
                for (TownPlan.Lot l : TownPlan.lots()) {
                    if (TownPlan.ringOf(l) >= TownPlan.RINGS || l.kind() == TownPlan.Kind.SQUARE) continue;
                    Villages.holdLot(id, v.centre().offset(l.x(), 0, l.z()), 1, 1, Direction.NORTH);
                }
                Layouts.liveForTests(true);
                for (int k = 0; k < 3; k++) AdminTools.buildProject(level, v, "house", false);
                Kit.log("[VT] ly02 built " + built + ", full; rings " + CityGrowth.rings(id));
                helper.assertTrue(CityGrowth.rings(id) == TownPlan.RINGS, "the ground is walked before the ring is laid out");
                return;
            }
            if (stage[0] != 1) return;
            Villages.Village v = Villages.nearest(level, heart, 96);
            if (v == null) return;
            stage[1]++;
            if (CityGrowth.rings(v.id()) == TownPlan.RINGS) return;
            stage[0] = 2;
            UUID id = v.id();
            TownLayout t = Layouts.of(id);
            Kit.log("[VT] ly02 " + stage[1] + " ticks on: rings " + CityGrowth.rings(id) + ", bent from ring " + t.from + "; " + Ledger.note(id, Layouts.WORDS));
            helper.assertTrue(CityGrowth.rings(id) == 4 && t.bent() && t.from == 3, "the fourth ring laid out, and it bends: " + CityGrowth.rings(id) + ", " + t.from);
            Set<String> now = new HashSet<>();
            for (TownPlan.Lot l : t.lots()) now.add(l.x() + "," + l.z());
            for (TownPlan.Lot l : TownPlan.lots()) if (TownPlan.ringOf(l) < 3) helper.assertTrue(now.contains(l.x() + "," + l.z()), "an old lot still there: " + l.x() + "," + l.z());
            int out = 0, off = 0;
            for (int k = 0; k < 10; k++) {
                int before = Ledger.buildings(id).size();
                if (!AdminTools.buildProject(level, v, "house", false).ok()) break;
                List<Ledger.Building> all = Ledger.buildings(id);
                if (all.size() <= before) continue;
                Ledger.Building b = all.get(all.size() - 1);
                TownPlan.Lot lot = CityPlan.lotOf(v, b);
                int dx = b.anchor().getX() - v.centre().getX(), dz = b.anchor().getZ() - v.centre().getZ();
                String[] a = TownLife.address(id, v.centre(), b);
                Kit.log("[VT] ly02 a house at " + dx + "," + dz + " ring " + (lot == null ? -1 : TownPlan.ringOf(lot)) + ": " + (a == null ? "no address" : a[0] + " " + a[1]));
                helper.assertTrue(lot != null && TownPlan.ringOf(lot) == 3 && CityPlan.reaches(level, v, lot), "on the new ring, its street walked: " + dx + "," + dz);
                helper.assertTrue(a != null, "with an address");
                out++;
                boolean grid = false;
                for (TownPlan.Lot l : TownPlan.lots()) if (l.x() == dx && l.z() == dz) grid = true;
                if (!grid) off++;
            }
            Kit.log("[VT] ly02 " + out + " houses on the new ring, " + off + " of them where the old grid had no lot");
            helper.assertTrue(out >= 5 && off >= 1, "houses on the ring that bends: " + out + ", off the grid " + off);
            Layouts.liveForTests(false);
            helper.succeed();
        });
    }

    /** [trees427] A town of bent streets has its trees along them and not along the avenues alone: each on ground kept green, off every
     *  street and path, on no lot and no park's green, and none on top of another. A town of the old grid has the avenues' as ever. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "ly03_trees_along_the_lanes")
    public static void ly03_trees_along_the_lanes(GameTestHelper helper) {
        Kit.Expect expect = new Kit.Expect();
        int reach = TownPlan.reach(5), grid = com.jrpetty.mcassistant.entity.Avenues.spots(com.jrpetty.mcassistant.village.TownLayout.grid(), reach).size();
        for (long seed : new long[]{ 7L, 409L, 5150L }) {
            com.jrpetty.mcassistant.village.TownLayout plan = com.jrpetty.mcassistant.village.TownLayout.of(seed, 1);
            java.util.List<int[]> all = com.jrpetty.mcassistant.entity.Avenues.spots(plan, reach);
            int lanes = 0, bad = 0, close = 0;
            for (int i = 0; i < all.size(); i++) {
                int[] c = all.get(i);
                for (int k = 0; k < i; k++) if (Math.max(Math.abs(all.get(k)[0] - c[0]), Math.abs(all.get(k)[1] - c[1])) < 5) { close++; break; }
                if (Math.abs(c[0]) == TownPlan.AVENUE + 1 || Math.abs(c[1]) == TownPlan.AVENUE + 1) continue;      // the avenues' own
                lanes++;
                boolean by = false;
                for (int d = 1; d <= 3 && !by; d++) by = plan.isStreet(c[0] + d, c[1]) || plan.isStreet(c[0] - d, c[1]) || plan.isStreet(c[0], c[1] + d) || plan.isStreet(c[0], c[1] - d);
                if (plan.isStreet(c[0], c[1]) || !plan.isGreen(c[0], c[1]) || plan.isPark(c[0], c[1]) || !by) bad++;
            }
            Kit.log("[VT] ly03 seed " + seed + ": " + all.size() + " spots, " + lanes + " along the lanes (" + grid + " on the grid's avenues), " + bad + " out of place, " + close + " too close");
            expect.that(lanes >= 25, "trees along the lanes of town " + seed + ": " + lanes);
            expect.that(bad == 0, "every one on green ground beside its street, town " + seed + ": " + bad + " are not");
            expect.that(close == 0, "none on top of another, town " + seed + ": " + close);
        }
        if (expect.clean()) helper.succeed(); else helper.fail(expect.summary());
    }
}
