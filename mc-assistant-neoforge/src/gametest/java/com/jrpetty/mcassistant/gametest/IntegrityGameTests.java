package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.Founding;
import com.jrpetty.mcassistant.entity.Restore;
import com.jrpetty.mcassistant.entity.TownAudit;
import com.jrpetty.mcassistant.entity.TownBlocks;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.village.FoundingPlan;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * [integrity] The town's buildings kept whole: the placement gate (TownBlocks), the survey and the repairs (Restore),
 * and the audit everyone's acceptance tests use (TownAudit).
 *
 * <p>Each on its own ground, x 1620000 to 1639999, z 66000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class IntegrityGameTests {

    private static final int Z = 66000;

    // ------------------------------------------------------------------ the long growth

    /** Days the long growth runs (-Dintegrity.days), folk it is founded with, and whether the repairs are on. */
    private static final double DAYS = Double.parseDouble(System.getProperty("integrity.days", "8"));
    private static final int FOLK = Integer.getInteger("integrity.folk", 30);
    private static final boolean REPAIRS = !Boolean.getBoolean("integrity.norepair");
    private static final boolean STRICT = Boolean.getBoolean("integrity.strict");
    /** The age the town is put in at its founding (-Dintegrity.age), so it wants the whole run of its buildings. */
    private static final String AGE = System.getProperty("integrity.age", "IRON");

    /**
     * A town founded and grown flat out for some in-game days with every feature live (the watch up, the town's
     * identities and perks live, the works done by hand), the audit taken every day and at the end, every building
     * compared block by block with its drawing and every mismatch logged with what put it there where that can be
     * told. Not required (it runs for minutes); -Dintegrity.strict=true makes the acceptance bar fail it.
     */
    @GameTest(template = "empty", timeoutTicks = 700000, required = false, batch = "ti01_long_growth")
    public static void ti01_long_growth(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Kit.reset(level);
        Founding.resetForTests(server);
        com.jrpetty.mcassistant.entity.Police.standDownForTests(false);
        com.jrpetty.mcassistant.entity.Identity.liveForTests();
        com.jrpetty.mcassistant.entity.Perks.liveForTests(true);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        Restore.standDownForTests(!REPAIRS);
        TownBlocks.traceForTests(true);
        int cx = 1620000, cz = Z;
        int outer = FoundingPlan.coreRadius(FOLK) + FoundingPlan.BAND_MAX;
        Kit.hold(level, cx, cz, outer + 32);
        Kit.prepare(level, cx, cz, outer + 32);
        BlockPos heart = Kit.surface(level, cx, cz);
        Kit.generousTerrain(level, cx, cz);
        Kit.log("ti01 found " + FOLK + ": " + Kit.command(level, "village found " + FOLK + " " + cx + " " + cz));
        server.tickRateManager().setTickRate(10000.0F);
        Growth g = new Growth(helper, level, heart);
        final boolean[] over = { false };
        java.util.function.Consumer<net.neoforged.neoforge.event.tick.ServerTickEvent.Post> each = e -> {
            if (over[0]) return;
            try {
                if (g.step()) over[0] = true;
            } catch (RuntimeException ex) {
                over[0] = true;
                server.tickRateManager().setTickRate(20.0F);
                g.end("the run threw " + ex);                // [health] through the test's own tick, not out of the listener
            }
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(each);
    }

    /** The long growth's state from tick to tick. */
    private static final class Growth {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos heart;
        UUID id;
        long began = -1;
        int lastDay = -1;
        /** Each building's cells wrong when it was first seen standing (by anchor): what was never built. */
        final Map<Long, Set<Long>> firstSeen = new HashMap<>();

        Growth(GameTestHelper helper, ServerLevel level, BlockPos heart) {
            this.helper = helper;
            this.level = level;
            this.heart = heart;
        }

        boolean step() {
            long t = helper.getTick();
            if (began < 0) {
                if (Founding.near(level, heart, 8)) {
                    if (t % 1000 == 0) Kit.log("ti01 founding @" + t + " " + Founding.status(level.getServer()));
                    return false;
                }
                Villages.Village v = Villages.nearest(level, heart, 64);
                if (v == null) {
                    level.getServer().tickRateManager().setTickRate(20.0F);
                    end("no village at " + heart);
                    return true;
                }
                id = v.id();
                began = t;
                Villages.ageForTests(id, Villages.Age.valueOf(AGE));
                stock(v);
                Kit.log("ti01 town " + Villages.name(id) + " of " + Villages.headcount(id) + " founded at tick " + t);
                return false;
            }
            long ran = t - began;
            Villages.Village v = Villages.get(id);
            if (v == null) {
                level.getServer().tickRateManager().setTickRate(20.0F);
                end("the village is gone");
                return true;
            }
            if (ran % 4000 == 0) baseline(v);
            int day = (int) (ran / 24000L);
            if (day != lastDay) {
                lastDay = day;
                stock(v);
                TownAudit.Report r = TownAudit.check(level, v);
                Kit.log("ti01 day " + day + " " + Villages.ageOf(id).label + ", " + Villages.headcount(id) + " folk, "
                    + Ledger.buildings(id).size() + " buildings: " + r.summary());
                Kit.log("ti01 day " + day + " refusals " + TownBlocks.refusalCount() + ", repairs " + java.util.Arrays.toString(Restore.tally(id))
                    + ", going up " + Villages.sitesOf(id).keySet());
            }
            if (ran >= (long) (DAYS * 24000L)) {
                level.getServer().tickRateManager().setTickRate(20.0F);
                finish(v);
                return true;
            }
            return false;
        }

        /**
         * The stores topped up with what building takes, so the town grows at speed (a test of how it builds, not of
         * how it fells and quarries): wood, stone, glass, the fittings, each up to so much.
         */
        void stock(Villages.Village v) {
            Kit.stockForGrowth(level, v);            // [paths] the one list, shared with the paths growth (PathsGameTests)
        }

        /** Note what was wrong with each building the first time it is seen in the register. */
        void baseline(Villages.Village v) {
            for (Ledger.Building b : Ledger.buildings(id)) {
                if (firstSeen.containsKey(b.anchor().asLong()) || b.structure().equals("fortify")) continue;
                Set<Long> bad = new HashSet<>();
                for (Restore.Fix f : Restore.diff(level, id, b)) if (f.want() != null) bad.add(f.pos().asLong());
                firstSeen.put(b.anchor().asLong(), bad);
                if (!bad.isEmpty()) Kit.log("ti01 first seen: the " + TownBlocks.designOf(id, b) + " at " + b.anchor().toShortString()
                    + " already " + bad.size() + " cells short of its drawing");
            }
        }

        void finish(Villages.Village v) {
            baseline(v);
            TownAudit.Report r = TownAudit.check(level, v);
            Kit.log("ti01 FINAL " + Villages.ageOf(id).label + ", " + Villages.headcount(id) + " folk: " + r.summary());
            // Every building, its fidelity and its status.
            for (TownAudit.BuildingReport b : r.buildings) {
                Map<String, Integer> kinds = new TreeMap<>();
                for (Restore.Fix f : b.fixes()) kinds.merge(f.kind().toString(), 1, Integer::sum);
                Kit.log(String.format("ti01   %-14s at %s %5.1f%% (%d/%d) %s %s", b.design(), b.building().anchor().toShortString(),
                    b.fidelity() * 100, b.serving(), b.cells(), kinds, b.status()));
            }
            // Every mismatch, with what put it there; and whether it was ever right (built and broken since) or never.
            Map<String, Integer> causes = new TreeMap<>();
            int never = 0, since = 0;
            for (TownAudit.BuildingReport b : r.buildings) {
                Set<Long> first = firstSeen.getOrDefault(b.building().anchor().asLong(), Set.of());
                for (Restore.Fix f : b.fixes()) {
                    boolean wasBad = first.contains(f.pos().asLong());
                    if (f.want() != null) { if (wasBad) never++; else since++; }
                    String cause = TownAudit.causeOf(level, f.pos(), f.found());
                    String part = f.want() == null ? "clear" : f.want().part() + (f.want().part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.BLOCK ? "/" + f.want().style() : "");
                    causes.merge(b.design() + " " + f.kind() + " " + part + " <- " + cause + (f.want() == null ? "" : wasBad ? " (never right)" : " (broken since)"), 1, Integer::sum);
                }
            }
            for (Map.Entry<String, Integer> e : causes.entrySet()) Kit.log("ti01 cause x" + e.getValue() + ": " + e.getKey());
            Kit.log("ti01 mismatches never right " + never + ", broken since first seen " + since);
            for (String line : r.lines(400)) Kit.log("ti01 finding " + line);
            Map<String, Integer> refused = new TreeMap<>();
            for (TownBlocks.Refusal f : TownBlocks.refusals()) refused.merge(f.why() + " in " + f.zone() + (f.building() == null ? "" : " of " + f.building()), 1, Integer::sum);
            Kit.log("ti01 refusals " + TownBlocks.refusalCount() + " (last 400 by kind: " + refused + ")");
            Kit.log("ti01 repairs " + java.util.Arrays.toString(Restore.tally(id)) + "; on the list: " + Restore.queue(id).size()
                + "; scaffolds " + Restore.scaffolds(id).size());
            Kit.dashboard(level, heart, "ti01 end");
            if (STRICT) {
                Kit.Expect expect = new Kit.Expect();
                int unsound = 0;
                for (TownAudit.BuildingReport b : r.buildings) {
                    if (b.fidelity() < 1.0 && Restore.jobFor(id, b.building().anchor()) == null) unsound++;
                }
                expect.that(unsound == 0, "every building at 100% or on the repair list (" + unsound + " not)");
                expect.that(r.count(TownAudit.FOREIGN) == 0, "nothing foreign in a doorway, a way in or a stair (" + r.count(TownAudit.FOREIGN) + ")");
                expect.that(r.measure("blocks_on_roads") == 0, "nothing on the roads (" + r.measure("blocks_on_roads") + ")");
                expect.that(r.count(TownAudit.HALF_BUILT) == 0, "nothing half built (" + r.count(TownAudit.HALF_BUILT) + ")");
                if (!expect.clean()) { end(expect.summary()); return; }
            }
            end(null);
        }

        /**
         * [health] The verdict, given in the test's own tick a tick on. This runs in a server tick listener, outside the
         * test's tick: a test marked done there is never reported to the runner (GameTestInfo.tick hears only an end it
         * saw happen), so the batch never closed and the shard ran on to its time limit with the town ticking.
         */
        void end(@javax.annotation.Nullable String why) {
            helper.runAfterDelay(1, () -> {
                if (why == null) helper.succeed(); else helper.fail(why);
            });
        }
    }

    // ------------------------------------------------------------------ the gate, the repairs, the scaffolds

    /** A village of one on flat ground, its stores a storehouse; and a shop stamped on a lot to the north, registered. */
    private record Town(UUID id, Villages.Village v, BlockPos heart, com.jrpetty.mcassistant.entity.VillageFolkEntity hand,
                        Ledger.Building shop) {}

    private static Town town(GameTestHelper helper, int x) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        com.jrpetty.mcassistant.entity.VillageFolkEntity hand = com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(hand != null, "a village");
        UUID id = hand.ownerId();
        storehouse(helper, level, heart.offset(6, 0, 6));
        // On the first lot north of the square, across the ring street, its door to the south (its back to the north).
        BlockPos at = Kit.surface(level, x + 8, Z - 22);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "shop", at, net.minecraft.core.Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        Ledger.built(id, "shop", at, net.minecraft.core.Direction.NORTH);
        TownBlocks.invalidate(id);
        Ledger.Building shop = null;
        for (Ledger.Building b : Ledger.buildings(id)) if (b.anchor().equals(at)) shop = b;
        return new Town(id, Villages.get(id), heart, hand, shop);
    }

    private static void storehouse(GameTestHelper helper, ServerLevel level, BlockPos near) {
        BlockPos origin = Kit.surface(level, near.getX(), near.getZ());
        net.minecraft.world.level.block.state.BlockState unit = com.jrpetty.mcassistant.block.StorehouseBlock.loose();
        com.jrpetty.mcassistant.block.StorehouseBlock.hintFront(net.minecraft.core.Direction.SOUTH);
        try {
            for (int y = 0; y < 3; y++) for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) {
                level.setBlock(origin.offset(x, y, z), unit, 3);
            }
        } finally {
            com.jrpetty.mcassistant.block.StorehouseBlock.hintFront(null);
        }
    }

    private static void give(ServerLevel level, Town t, net.minecraft.world.item.Item it, int n) {
        while (n > 0) {
            int k = Math.min(n, it.getDefaultMaxStackSize());
            com.jrpetty.mcassistant.entity.Homes.storeForTests(level, t.v(), new net.minecraft.world.item.ItemStack(it, k));
            n -= k;
        }
    }

    /** The door of a building, and its way out. */
    private static BlockPos[] door(Town t) {
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("shop",
                t.shop().anchor(), t.shop().facing(), 13)) {
            if (p.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.DOOR) {
                return new BlockPos[]{ p.pos(), p.pos().relative(t.shop().facing().getOpposite()) };
            }
        }
        return null;
    }

    /** The gate's zones round a stamped shop, and what it lets in where. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "ti02_gate_zones")
    public static void ti02_gate_zones(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1622000);
        helper.assertTrue(t.shop() != null, "the shop is registered");
        BlockPos[] d = door(t);
        helper.assertTrue(d != null, "the shop has a door");
        BlockPos door = d[0], step = d[1], step2 = step.relative(t.shop().facing().getOpposite());
        Kit.Expect e = new Kit.Expect();
        e.that(TownBlocks.zone(level, t.v(), door) == TownBlocks.Zone.DOORWAY, "the door's cell is a doorway: " + TownBlocks.zone(level, t.v(), door));
        e.that(TownBlocks.zone(level, t.v(), door.above()) == TownBlocks.Zone.DOORWAY, "and the cell over it");
        e.that(TownBlocks.zone(level, t.v(), step) == TownBlocks.Zone.APPROACH, "the step in front is the way in: " + TownBlocks.zone(level, t.v(), step));
        e.that(TownBlocks.zone(level, t.v(), step2) == TownBlocks.Zone.APPROACH, "and the one in front of that: " + TownBlocks.zone(level, t.v(), step2));
        e.that(!TownBlocks.mayPlace(level, t.v(), step, TownBlocks.Why.LAMP), "no lamp post on the step");
        e.that(!TownBlocks.mayPlace(level, t.v(), step2.above(), TownBlocks.Why.WINDOW_BOX), "no window box over the way in");
        e.that(!TownBlocks.mayPlace(level, t.v(), door, TownBlocks.Why.FURNISH), "nothing put in the doorway");
        e.that(TownBlocks.mayPlace(level, t.v(), step, TownBlocks.Why.DOORWAY), "the door-way works may cut a step there");
        BlockPos mid = t.shop().anchor().above(1);
        e.that(TownBlocks.zone(level, t.v(), mid) == TownBlocks.Zone.BUILDING, "the middle of the shop is the building's: " + TownBlocks.zone(level, t.v(), mid));
        e.that(!TownBlocks.mayPlace(level, t.v(), mid, TownBlocks.Why.LAMP), "no lamp post inside it");
        BlockPos wall = null;
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("shop",
                t.shop().anchor(), t.shop().facing(), 13)) {
            if (p.style() == com.jrpetty.mcassistant.entity.goal.Blueprints.Style.WALL) { wall = p.pos(); break; }
        }
        e.that(wall != null && !TownBlocks.mayPlace(level, t.v(), wall, TownBlocks.Why.FURNISH), "nothing furnished into a wall");
        e.that(wall != null && TownBlocks.mayBuild(level, t.v(), wall, t.shop().anchor(), TownBlocks.Why.REPAIR), "its own repairer may set its wall");
        e.that(wall != null && !TownBlocks.mayBuild(level, t.v(), wall, t.heart(), TownBlocks.Why.BUILD), "another building's builder may not");
        // A road: the avenue south of the square, in its middle and at its edge.
        BlockPos avenue = Kit.surface(level, t.heart().getX(), t.heart().getZ() + 30);
        e.that(TownBlocks.zone(level, t.v(), avenue) == TownBlocks.Zone.ROAD, "the avenue is road: " + TownBlocks.zone(level, t.v(), avenue));
        e.that(!TownBlocks.mayPlace(level, t.v(), avenue, TownBlocks.Why.LAMP), "no lamp in the middle of the avenue");
        BlockPos kerb = Kit.surface(level, t.heart().getX() + com.jrpetty.mcassistant.village.TownPlan.AVENUE, t.heart().getZ() + 30);
        e.that(TownBlocks.mayPlace(level, t.v(), kerb, TownBlocks.Why.LAMP), "a lamp at its edge");
        e.that(!TownBlocks.mayPlace(level, t.v(), avenue, TownBlocks.Why.FIELD), "no field on it");
        BlockPos open = Kit.surface(level, t.heart().getX() + 30, t.heart().getZ() + 30);
        e.that(TownBlocks.mayPlace(level, t.v(), open, TownBlocks.Why.FIELD), "open ground is open: " + TownBlocks.zone(level, t.v(), open));
        if (!e.clean()) { helper.fail(e.summary()); return; }
        helper.succeed();
    }

    /** A shop knocked about (holes in its walls, a roof stair gone, its door out, earth in its wall, a fence on its
     *  step) is found by the survey, listed, and mended by the town out of its stores to its drawing. */
    @GameTest(template = "empty", timeoutTicks = 2000, batch = "ti03_repairs")
    public static void ti03_repairs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1624000);
        helper.assertTrue(t.shop() != null, "the shop is registered");
        helper.assertTrue(Restore.fidelity(level, t.id(), t.shop()) >= 0.999, "the shop stands whole as stamped: "
            + Restore.diff(level, t.id(), t.shop()));
        java.util.List<com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement> plan = com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("shop",
            t.shop().anchor(), t.shop().facing(), 13);
        int walls = 0, stairs = 0;
        BlockPos dirtAt = null;
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : plan) {
            if (p.style() == com.jrpetty.mcassistant.entity.goal.Blueprints.Style.WALL && walls < 4) {
                level.setBlock(p.pos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                walls++;
            } else if (p.style() == com.jrpetty.mcassistant.entity.goal.Blueprints.Style.WALL && dirtAt == null) {
                dirtAt = p.pos();
                level.setBlock(p.pos(), net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 3);
            } else if (p.style() == com.jrpetty.mcassistant.entity.goal.Blueprints.Style.ROOF_STAIR && stairs < 2) {
                level.setBlock(p.pos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                stairs++;
            }
        }
        BlockPos[] d = door(t);
        level.destroyBlock(d[0], false);
        level.setBlock(d[1], net.minecraft.world.level.block.Blocks.OAK_FENCE.defaultBlockState(), 3);
        java.util.List<Restore.Fix> fixes = Restore.diff(level, t.id(), t.shop());
        Kit.log("ti03 knocked about: " + fixes.size() + " things wrong");
        helper.assertTrue(fixes.size() >= 9, "the diff sees what was done: " + fixes);
        give(level, t, net.minecraft.world.item.Items.OAK_PLANKS, 64);
        give(level, t, net.minecraft.world.item.Items.OAK_STAIRS, 16);
        give(level, t, net.minecraft.world.item.Items.OAK_DOOR, 2);
        // [health] The town fits the shop's counter in place of its cask out of these planks (ServicePoints, once a day, so
        // on CI's timing it did mid-test): a fitted counter serves the drawing's cask, not a wrong block to mend.
        com.jrpetty.mcassistant.entity.ServicePoints.fitOutForTests(level, t.v());
        Kit.log("ti03 the counter fitted: " + com.jrpetty.mcassistant.entity.ServicePoints.nearest(level, t.id(),
            com.jrpetty.mcassistant.entity.ServiceRole.SHOP, t.shop().anchor()));
        Restore.standDownForTests(false);
        final BlockPos dirt = dirtAt;
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            if (tick % 20 != 0) return;
            Restore.survey(level, t.v());
            Restore.work(level, t.v(), 8);
            TownAudit.Report r = TownAudit.check(level, t.v(), TownAudit.FIDELITY);
            if (tick % 200 == 0) Kit.log("ti03 @" + tick + " " + r.summary() + " queue " + Restore.queue(t.id()).size());
            if (r.measure("fidelity") >= 0.999 && r.count(TownAudit.FOREIGN) == 0) {
                Kit.Expect e = new Kit.Expect();
                e.that(Restore.status(t.id(), t.shop().anchor(), level.getDayTime() / 24000L).equals("repaired"), "the shop says it was repaired: "
                    + Restore.status(t.id(), t.shop().anchor(), level.getDayTime() / 24000L));
                e.that(level.getBlockState(d[0]).getBlock() instanceof net.minecraft.world.level.block.DoorBlock, "its door is back");
                e.that(level.getBlockState(d[1]).isAir(), "its step is clear");
                e.that(!level.getBlockState(dirt).is(net.minecraft.world.level.block.Blocks.DIRT), "no earth in its wall");
                e.that(Restore.tally(t.id())[0] >= 9, "the town counts what it mended: " + java.util.Arrays.toString(Restore.tally(t.id())));
                Restore.standDownForTests(true);
                if (!e.clean()) { helper.fail(e.summary()); return; }
                helper.succeed();
            } else if (tick > 1900) {
                Restore.standDownForTests(true);
                helper.fail("not mended: " + r.summary() + " " + r.lines(20));
            }
        });
    }

    /**
     * [mend456] Three houses with no glass in them, and none to be had: the shop after them on the list, half a block in its floor where a
     * whole one is drawn, is mended all the same out of the planks in the stores.
     */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "ti06_past_what_waits")
    public static void ti06_past_what_waits(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1627000);
        helper.assertTrue(t.shop() != null, "the shop is registered");
        int panes = 0;
        for (int k = 0; k < 3; k++) {
            BlockPos at = Kit.surface(level, t.shop().anchor().getX() - 24 * (k + 1), Z - 22);
            com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", at, net.minecraft.core.Direction.NORTH, 13,
                com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
            Ledger.built(t.id(), "house", at, net.minecraft.core.Direction.NORTH);
            for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("house", at,
                    net.minecraft.core.Direction.NORTH, 13)) {
                if (p.part() != com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.WINDOW) continue;
                level.setBlock(p.pos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
                panes++;
            }
        }
        TownBlocks.invalidate(t.id());
        helper.assertTrue(panes >= 6, "windows to miss: " + panes);
        BlockPos half = null;
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("shop",
                t.shop().anchor(), t.shop().facing(), 13)) {
            if (p.style() == com.jrpetty.mcassistant.entity.goal.Blueprints.Style.FLOOR) { half = p.pos(); break; }
        }
        helper.assertTrue(half != null, "the shop has a floor");
        // [mend456] A window box of a player's own in the shop's wall, and the town's board where a wall's block goes: neither is a fault.
        BlockPos theirs = null, board = null;
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("shop",
                t.shop().anchor(), t.shop().facing(), 13)) {
            if (p.style() != com.jrpetty.mcassistant.entity.goal.Blueprints.Style.WALL) continue;
            if (theirs == null) theirs = p.pos();
            else if (!p.pos().closerThan(theirs, 3.0)) { board = p.pos(); break; }
        }
        helper.assertTrue(theirs != null && board != null, "walls in the shop");
        int sound = Restore.diff(level, t.id(), t.shop()).size();
        level.setBlock(theirs, net.minecraft.world.level.block.Blocks.OAK_FENCE.defaultBlockState(), 2 | 16);
        level.setBlock(board, com.jrpetty.mcassistant.McAssistantMod.JOB_BOARD.get().defaultBlockState(), 2 | 16);
        int seen = Restore.diff(level, t.id(), t.shop()).size();
        com.jrpetty.mcassistant.entity.PlayerBlocks.markForTests(level, theirs, true);
        int left = Restore.diff(level, t.id(), t.shop()).size();
        Kit.log("ti06 wrong in the shop: " + sound + " sound, " + seen + " with a fence and a board in its walls, " + left + " once the fence is a player's");
        helper.assertTrue(seen == sound + 1, "a fence in a wall is a fault, the board is not: " + seen);
        helper.assertTrue(left == sound, "a player's own block and the town's board are left as they are: " + Restore.diff(level, t.id(), t.shop()));
        level.setBlock(half, net.minecraft.world.level.block.Blocks.COBBLESTONE_SLAB.defaultBlockState(), 3);
        give(level, t, net.minecraft.world.item.Items.OAK_PLANKS, 16);
        give(level, t, net.minecraft.world.item.Items.COBBLESTONE_SLAB, 16);
        Restore.standDownForTests(false);
        Restore.surveyAll(level, t.v());
        java.util.List<Restore.Job> jobs = Restore.queue(t.id());
        helper.assertTrue(jobs.size() == 4 && jobs.get(3).building.anchor().equals(t.shop().anchor()), "the three houses first, the shop last: " + jobs.size());
        final BlockPos at = half;
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            if (tick % 20 != 0) return;
            Restore.work(level, t.v(), 8);
            net.minecraft.world.level.block.state.BlockState now = level.getBlockState(at);
            if (now.is(net.minecraft.tags.BlockTags.PLANKS)) {
                Kit.log("ti06 mended at " + tick + " with " + panes(level, t) + " panes still out; on the list " + Restore.queue(t.id()).size());
                Restore.standDownForTests(true);
                helper.succeed();
            } else if (tick > 1100) {
                Restore.standDownForTests(true);
                StringBuilder list = new StringBuilder();
                for (Restore.Job j : Restore.queue(t.id())) list.append(j.building.structure()).append(' ').append(j.worth()).append("; ");
                helper.fail("the shop's floor never mended: " + now + "; the list: " + list);
            }
        });
    }

    /**
     * [glass456] Two houses with their windows empty, one of them built for the household that lives in it: the town knows how many it has to
     * glaze and wants the glass for them, and its hands cut panes of what there is and put them in, in both; the household's own things are left
     * as they are.
     */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "ti07_windows_glazed")
    public static void ti07_windows_glazed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1630000);
        BlockPos[] houses = new BlockPos[2];
        int empty = 0;
        BlockPos light = null;
        for (int k = 0; k < 2; k++) {
            BlockPos at = houses[k] = Kit.surface(level, t.shop().anchor().getX() - 24 * (k + 1), Z - 22);
            com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", at, net.minecraft.core.Direction.NORTH, 13, com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
            Ledger.built(t.id(), "house", at, net.minecraft.core.Direction.NORTH);
            for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("house", at, net.minecraft.core.Direction.NORTH, 13)) {
                boolean window = p.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.WINDOW;
                boolean lamp = k == 1 && light == null && (p.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.TORCH || p.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.LANTERN);
                if (!window && !lamp) continue;
                level.setBlock(p.pos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
                if (window) empty++;
                else light = p.pos();
            }
        }
        TownBlocks.invalidate(t.id());
        Ledger.note(t.id(), "hm.own/" + houses[1].asLong(), "COTTAGE|" + t.id() + "|40|0");      // the second one a household's own
        helper.assertTrue(com.jrpetty.mcassistant.entity.HousingMarket.isPrivate(t.id(), houses[1]), "the second house is a household's own");
        helper.assertTrue(empty >= 4, "windows to glaze: " + empty);
        int before = com.jrpetty.mcassistant.entity.Masonry.keepForTests(t.id(), net.minecraft.world.item.Items.GLASS);
        Restore.standDownForTests(false);
        Restore.surveyAll(level, t.v());
        int seen = Restore.emptyWindows(t.id()), wants = com.jrpetty.mcassistant.entity.Masonry.keepForTests(t.id(), net.minecraft.world.item.Items.GLASS);
        Kit.log("ti07 " + empty + " windows empty, " + seen + " counted; glass wanted " + before + " before, " + wants + " now; a lamp out at " + light);
        helper.assertTrue(seen == empty, "the town counts its empty windows, both houses': " + seen + " of " + empty);
        helper.assertTrue(wants >= before + empty * 6 / 16, "and wants the glass for them: " + wants);
        give(level, t, net.minecraft.world.item.Items.GLASS, 6 * ((empty + 15) / 16));
        give(level, t, net.minecraft.world.item.Items.TORCH, 8);
        give(level, t, net.minecraft.world.item.Items.LANTERN, 8);
        final int all = empty;
        final BlockPos lamp = light;
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            if (tick % 20 != 0) return;
            Restore.tick(level, t.v());
            int left = panes(level, t);
            if (left > 0 && tick <= 1100) return;
            Restore.standDownForTests(true);
            int whole = 0, glazed = 0;
            for (BlockPos at : houses) for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("house", at, net.minecraft.core.Direction.NORTH, 13)) {
                if (p.part() != com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.WINDOW) continue;
                if (level.getBlockState(p.pos()).is(net.minecraft.world.level.block.Blocks.GLASS)) whole++;
                else if (!level.getBlockState(p.pos()).isAir()) glazed++;
            }
            Kit.log("ti07 at " + tick + ": " + glazed + " panes in, " + whole + " whole blocks of glass, " + left + " windows empty; the town counts "
                + Restore.emptyWindows(t.id()));
            Kit.Expect e = new Kit.Expect();
            e.that(left == 0 && glazed == all && whole == 0, "every window has its pane, none a block of glass");
            e.that(Restore.emptyWindows(t.id()) == 0, "and the town wants no more glass than it did");
            e.that(lamp == null || level.getBlockState(lamp).isAir(), "the household's own lamp is the household's to see to");
            if (!e.clean()) { helper.fail(e.summary()); return; }
            helper.succeed();
        });
    }

    private static int panes(ServerLevel level, Town t) {
        int n = 0;
        for (Ledger.Building b : Ledger.buildings(t.id())) for (Restore.Fix f : Restore.diff(level, t.id(), b)) {
            if (f.want() != null && f.want().part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.WINDOW) n++;
        }
        return n;
    }

    /** A building given up half built (its lot given up) is taken down, its blocks into the stores. */
    @GameTest(template = "empty", timeoutTicks = 2000, batch = "ti04_scaffold_cleared")
    public static void ti04_scaffold_cleared(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1626000);
        BlockPos at = Kit.surface(level, t.heart().getX() - 30, t.heart().getZ() - 30);
        int laid = com.jrpetty.mcassistant.entity.goal.BuildGoal.stampOnly(level, "house", at, net.minecraft.core.Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK), p -> p.pos().getY() <= at.getY() + 1);
        helper.assertTrue(laid > 10, "half a house laid: " + laid);
        Restore.abandoned(t.id(), new Ledger.Building("house", at, net.minecraft.core.Direction.NORTH), level.getGameTime());
        int before = com.jrpetty.mcassistant.entity.Market.stock(level, t.id(), s -> true);
        Restore.standDownForTests(false);
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            if (tick % 20 != 0) return;
            Restore.tick(level, t.v());
            TownAudit.Report r = TownAudit.check(level, t.v(), TownAudit.HALF_BUILT);
            if (r.count(TownAudit.HALF_BUILT) == 0) {
                int after = com.jrpetty.mcassistant.entity.Market.stock(level, t.id(), s -> true);
                Restore.standDownForTests(true);
                Kit.log("ti04 cleared at tick " + tick + "; stores " + before + " -> " + after);
                if (after <= before) { helper.fail("what came down did not go into the stores: " + before + " -> " + after); return; }
                helper.succeed();
            } else if (tick > 1900) {
                Restore.standDownForTests(true);
                helper.fail("still half built: " + r.lines(10));
            }
        });
    }

    /** [down468] A town with a house to mend that keeps its menders busy, and a building given up on the other side of the square: both are worked at. */
    @GameTest(template = "empty", timeoutTicks = 7000, batch = "ti04c_mended_and_cleared")
    public static void ti04c_mended_and_cleared(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1642000);
        for (int i = 0; i < 16; i++) {
            helper.assertTrue(com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock.raise(level, t.heart().offset(-7 + i % 8 * 2, 0, 4 + i / 8 * 2), 0.0F) != null, "a folk");
        }
        net.minecraft.core.Direction north = net.minecraft.core.Direction.NORTH;
        BlockPos mend = Kit.surface(level, t.heart().getX() + 30, t.heart().getZ() + 30), down = Kit.surface(level, t.heart().getX() - 30, t.heart().getZ() - 30);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stampOnly(level, "house", mend, north, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK), p -> p.pos().getY() <= mend.getY());
        Ledger.built(t.id(), "house", mend, north);
        int laid = com.jrpetty.mcassistant.entity.goal.BuildGoal.stampOnly(level, "house", down, north, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK), p -> p.pos().getY() <= down.getY() + 1);
        for (net.minecraft.world.item.Item it : new net.minecraft.world.item.Item[]{ net.minecraft.world.item.Items.OAK_PLANKS, net.minecraft.world.item.Items.COBBLESTONE,
            net.minecraft.world.item.Items.OAK_LOG, net.minecraft.world.item.Items.DIRT, net.minecraft.world.item.Items.GLASS }) {
            for (int i = 0; i < 6; i++) com.jrpetty.mcassistant.entity.Homes.storeForTests(level, t.v(), new net.minecraft.world.item.ItemStack(it, 64));
        }
        TownBlocks.invalidate(t.id());
        Restore.abandoned(t.id(), new Ledger.Building("house", down, north), level.getGameTime());
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        Restore.standDownForTests(false);
        int missing = houseCells(level, mend, north), stood = houseCells(level, down, north);
        int[] mended = { 0 };
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            if (tick % 60 != 20) return;                                         // (as often as a town's round comes to it, and as the streets' does)
            if (tick % 300 == 20) Restore.tick(level, t.v());
            else Restore.betweenForTests(level, t.v());
            int up = houseCells(level, mend, north) - missing, off = stood - houseCells(level, down, north);
            mended[0] = Math.max(mended[0], up);
            if (tick % 300 == 20) {
                com.jrpetty.mcassistant.entity.VillageFolkEntity hand = com.jrpetty.mcassistant.entity.TownJobs.handAt(level, t.id(), "clearing");
                Kit.log("[VT] ti04c at " + tick + ": " + up + " mended, " + off + " down; at it " + (hand == null ? "nobody" : hand.debugLine()));
            }
            if (!(mended[0] >= 60 && off >= 40) && tick < 6600) return;       // ([472] the town's other works may have every hand it can spare for a minute or two first)
            Restore.standDownForTests(true);
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
            Kit.log("[VT] ti04c at tick " + tick + ": " + mended[0] + " blocks mended, " + off + " of " + laid + " taken down");
            if (mended[0] >= 60 && off >= 40) helper.succeed(); else helper.fail("mended " + mended[0] + ", taken down " + off);
        });
    }

    /** The blocks that stand in the cells of a house's drawing, above its floor. */
    private static int houseCells(ServerLevel level, BlockPos at, net.minecraft.core.Direction facing) {
        int n = 0;
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("house", at, facing, 13)) {
            if (p.pos().getY() >= at.getY() && p.part() != com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.CLEAR && !level.getBlockState(p.pos()).isAir()) n++;
        }
        return n;
    }

    /** [hang427] A building given up over ground since cut away from under it: its footing comes down with the rest, no earth and turf
     *  put back where it hung. */
    @GameTest(template = "empty", timeoutTicks = 2400, batch = "ti04b_no_lawn_in_the_air")
    public static void ti04b_no_lawn_in_the_air(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1636000);
        BlockPos at = Kit.surface(level, t.heart().getX() - 30, t.heart().getZ() - 30).above(8);
        int laid = com.jrpetty.mcassistant.entity.goal.BuildGoal.stampOnly(level, "house", at, net.minecraft.core.Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK), p -> p.pos().getY() <= at.getY() + 1);
        helper.assertTrue(laid > 10, "half a house laid: " + laid);
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, t.v(), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT, 64));
        Restore.abandoned(t.id(), new Ledger.Building("house", at, net.minecraft.core.Direction.NORTH), level.getGameTime());
        Restore.standDownForTests(false);
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            if (tick % 20 != 0) return;
            Restore.tick(level, t.v());
            if (!Restore.scaffolds(t.id()).isEmpty() && tick < 2300) return;
            Restore.standDownForTests(true);
            int left = 0;
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-9, -7, -9), at.offset(9, 6, 9))) if (!level.getBlockState(p).isAir()) left++;
            Kit.log("[VT] ti04b at tick " + tick + ": " + laid + " laid, " + left + " blocks left in the air");
            if (left == 0) helper.succeed(); else helper.fail(left + " blocks left in the air");
        });
    }

    /** A town's builder raises a well where a torch stands in one of its curb's cells and the ground is grass under
     *  its footing: the torch comes out and the curb's stone goes in, the footing is laid of stone, not left as grass. */
    @GameTest(template = "empty", timeoutTicks = 6000, batch = "ti05_builder_to_the_drawing")
    public static void ti05_builder_to_the_drawing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1000);
        int x = 1628000;
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        BlockPos heart = Kit.surface(level, x, Z);
        com.jrpetty.mcassistant.entity.VillageFolkEntity builder = com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(builder != null, "a village");
        UUID id = builder.ownerId();
        BlockPos at = Kit.surface(level, x - 30, Z + 30);
        java.util.List<com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement> plan =
            com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("well", at, net.minecraft.core.Direction.NORTH, 13);
        BlockPos curb = null;
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : plan) {
            if (p.style() == com.jrpetty.mcassistant.entity.goal.Blueprints.Style.MASONRY && p.pos().getY() == at.getY()) { curb = p.pos(); break; }
        }
        helper.assertTrue(curb != null, "the well has a curb");
        level.setBlock(curb, net.minecraft.world.level.block.Blocks.TORCH.defaultBlockState(), 3);
        for (int i = 0; i < 4; i++) builder.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
        builder.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE_BRICKS, 32));
        builder.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 32));
        builder.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG, 16));
        builder.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_STAIRS, 32));
        builder.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_FENCE, 8));
        builder.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LANTERN, 2));
        builder.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WATER_BUCKET, 1));
        builder.enqueue(com.jrpetty.mcassistant.entity.Job.buildAt("well", at, net.minecraft.core.Direction.NORTH, 0));
        final BlockPos torchAt = curb;
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (level.getDayTime() % 24000 > 11000) level.setDayTime(1000);
            if (!Villages.builtList(id).contains("well")) {
                if (t >= 5900) helper.fail("the well was not built: " + builder.debugLine());
                return;
            }
            Ledger.Building b = new Ledger.Building("well", at, net.minecraft.core.Direction.NORTH);
            java.util.List<Restore.Fix> fixes = Restore.diff(level, b, "well");
            Kit.log("ti05 the well stands at tick " + t + ": " + fixes);
            Kit.Expect e = new Kit.Expect();
            e.that(!level.getBlockState(torchAt).is(net.minecraft.world.level.block.Blocks.TORCH), "the torch in the curb came out: " + level.getBlockState(torchAt));
            int wrong = 0;
            for (Restore.Fix f : fixes) if (f.kind() == Restore.Kind.WRONG) wrong++;
            e.that(wrong == 0, "nothing of another kind left in its cells (the footing's grass included): " + wrong);
            if (!e.clean()) { helper.fail(e.summary()); return; }
            helper.succeed();
        });
    }

    /**
     * [mend457] Two at a city's mending: each at a house of its own, neither leaving it for the other's while there is anything to do there.
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "ti08_a_house_each")
    public static void ti08_a_house_each(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1633000);
        BlockPos[] at = new BlockPos[2];
        java.util.List<java.util.List<BlockPos>> out = java.util.List.of(new java.util.ArrayList<>(), new java.util.ArrayList<>());
        for (int k = 0; k < 2; k++) {
            at[k] = Kit.surface(level, t.shop().anchor().getX() - 24 * (k + 1), Z - 22);
            com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", at[k], net.minecraft.core.Direction.NORTH, 13,
                com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
            Ledger.built(t.id(), "house", at[k], net.minecraft.core.Direction.NORTH);
            for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("house", at[k],
                    net.minecraft.core.Direction.NORTH, 13)) {
                if (p.style() != com.jrpetty.mcassistant.entity.goal.Blueprints.Style.FLOOR || out.get(k).size() >= 12) continue;
                level.setBlock(p.pos(), net.minecraft.world.level.block.Blocks.COBBLESTONE_SLAB.defaultBlockState(), 2 | 16);
                out.get(k).add(p.pos());
            }
        }
        TownBlocks.invalidate(t.id());
        give(level, t, net.minecraft.world.item.Items.OAK_PLANKS, 64);
        Restore.standDownForTests(false);
        try {
            Restore.surveyAll(level, t.v());
            int[][] done = new int[3][2];
            for (int visit = 0; visit < 3; visit++) {
                Restore.work(level, t.v(), 4, 2);
                for (int k = 0; k < 2; k++) for (BlockPos p : out.get(k))
                    if (level.getBlockState(p).is(net.minecraft.tags.BlockTags.PLANKS)) done[visit][k]++;
            }
            Kit.log("ti08 floors mended after each visit: " + java.util.Arrays.deepToString(done));
            helper.assertTrue(done[0][0] == 4 && done[0][1] == 4, "one at each house: " + java.util.Arrays.deepToString(done));
            helper.assertTrue(done[2][0] == 12 && done[2][1] == 12, "and each kept to its own till it was done: " + java.util.Arrays.deepToString(done));
        } finally {
            Restore.standDownForTests(true);
        }
        helper.succeed();
    }

    /**
     * [glaze458] A town owing more than it can carry, glass in its stores and a let house with nothing in its windows: the menders put them in.
     * (They were held to what the town's debt let its works take, which was none: the glass lay there.)
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "ti09_glazed_in_debt")
    public static void ti09_glazed_in_debt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1639000);
        BlockPos at = Kit.surface(level, t.shop().anchor().getX() - 24, Z - 22);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", at, net.minecraft.core.Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        Ledger.built(t.id(), "house", at, net.minecraft.core.Direction.NORTH);
        java.util.List<BlockPos> panes = new java.util.ArrayList<>();
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("house", at, net.minecraft.core.Direction.NORTH, 13)) {
            if (p.part() != com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.WINDOW) continue;
            level.setBlock(p.pos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
            panes.add(p.pos());
        }
        helper.assertTrue(panes.size() >= 3, "a house with windows: " + panes.size());
        TownBlocks.invalidate(t.id());
        give(level, t, net.minecraft.world.item.Items.GLASS, 12);
        com.jrpetty.mcassistant.entity.MarketMaker.openForTests(level, t.v());
        com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(true);
        com.jrpetty.mcassistant.entity.TownBudget.pressureForTests(t.id(), 2);
        Restore.standDownForTests(false);
        int in = 0;
        try (com.jrpetty.mcassistant.entity.Accounts.Scope a = com.jrpetty.mcassistant.entity.Accounts.as(com.jrpetty.mcassistant.entity.Accounts.Dept.WORKS,
                com.jrpetty.mcassistant.entity.Accounts.Purpose.WORK)) {
            Restore.surveyAll(level, t.v());
            for (int visit = 0; visit < 6; visit++) Restore.work(level, t.v(), 12, 1);
            for (BlockPos p : panes) if (!level.getBlockState(p).isAir()) in++;
        } finally {
            Restore.standDownForTests(true);
            com.jrpetty.mcassistant.entity.TownBudget.pressureForTests(t.id(), null);
            com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(false);
        }
        Kit.log("ti09 " + in + " of " + panes.size() + " windows glazed by a town in debt");
        helper.assertTrue(in == panes.size(), "every window glazed: " + in + " of " + panes.size());
        helper.succeed();
    }

    /**
     * [plenty470] The same town with a meeting hall whose posts are gone. With a few logs in the stores it waits for better days; with five hundred and more
     * the menders set the posts, whatever the town owes.
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "ti10_posts_out_of_plenty")
    public static void ti10_posts_out_of_plenty(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1645000);
        BlockPos at = Kit.surface(level, t.shop().anchor().getX() - 30, Z - 26);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "hall", at, net.minecraft.core.Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        Ledger.built(t.id(), "hall", at, net.minecraft.core.Direction.NORTH);
        java.util.List<BlockPos> posts = new java.util.ArrayList<>();
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("hall", at, net.minecraft.core.Direction.NORTH, 13)) {
            if (p.style() != com.jrpetty.mcassistant.entity.goal.Blueprints.Style.POST || posts.size() >= 12 || !level.getBlockState(p.pos()).is(net.minecraft.tags.BlockTags.LOGS)) continue;
            posts.add(p.pos());
        }
        for (BlockPos p : posts) level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
        helper.assertTrue(posts.size() == 12, "a hall with posts: " + posts.size());
        TownBlocks.invalidate(t.id());
        give(level, t, net.minecraft.world.item.Items.OAK_LOG, 40);
        com.jrpetty.mcassistant.entity.MarketMaker.openForTests(level, t.v());
        com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(true);
        com.jrpetty.mcassistant.entity.TownBudget.pressureForTests(t.id(), 2);
        com.jrpetty.mcassistant.entity.TownBudget.roomForTests(t.id(), 0L);
        Restore.standDownForTests(false);
        int few = 0, many = 0;
        try (com.jrpetty.mcassistant.entity.Accounts.Scope a = com.jrpetty.mcassistant.entity.Accounts.as(com.jrpetty.mcassistant.entity.Accounts.Dept.WORKS,
                com.jrpetty.mcassistant.entity.Accounts.Purpose.WORK)) {
            Restore.surveyAll(level, t.v());
            for (int visit = 0; visit < 4; visit++) Restore.work(level, t.v(), 12, 1);
            for (BlockPos p : posts) if (!level.getBlockState(p).isAir()) few++;
            for (int k = 0; k < 10; k++) give(level, t, net.minecraft.world.item.Items.OAK_LOG, 64);
            Restore.resetForTests();
            Restore.standDownForTests(false);
            Restore.surveyAll(level, t.v());
            for (int visit = 0; visit < 6; visit++) Restore.work(level, t.v(), 12, 1);
            for (BlockPos p : posts) if (!level.getBlockState(p).isAir()) many++;
        } finally {
            Restore.standDownForTests(true);
            com.jrpetty.mcassistant.entity.TownBudget.roomForTests(t.id(), null);
            com.jrpetty.mcassistant.entity.TownBudget.pressureForTests(t.id(), null);
            com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(false);
        }
        Kit.log("ti10 posts set of " + posts.size() + ": " + few + " out of forty logs, " + many + " out of plenty");
        helper.assertTrue(few == 0, "the last of its timber kept: " + few);
        helper.assertTrue(many == posts.size(), "every post set out of plenty: " + many + " of " + posts.size());
        helper.succeed();
    }

    /**
     * ti15: [hay488] The same town, not a coin to spend, with a granary whose hay is gone. With a little wheat in its stores it waits (the ovens first); with
     * plenty there, hay is baled of it, nine wheat each.
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "ti15_hay_out_of_plenty")
    public static void ti15_hay_out_of_plenty(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1665000);
        BlockPos at = Kit.surface(level, t.shop().anchor().getX() - 30, Z - 26);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "granary", at, net.minecraft.core.Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        Ledger.built(t.id(), "granary", at, net.minecraft.core.Direction.NORTH);
        java.util.List<BlockPos> gone = new java.util.ArrayList<>();
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("granary", at, net.minecraft.core.Direction.NORTH, 13)) {
            if (p.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.HAY && level.getBlockState(p.pos()).is(net.minecraft.world.level.block.Blocks.HAY_BLOCK)) gone.add(p.pos());
        }
        for (BlockPos p : gone) level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
        TownBlocks.invalidate(t.id());
        give(level, t, net.minecraft.world.item.Items.WHEAT, 60);
        com.jrpetty.mcassistant.entity.MarketMaker.openForTests(level, t.v());
        com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(true);
        com.jrpetty.mcassistant.entity.TownBudget.pressureForTests(t.id(), 2);
        com.jrpetty.mcassistant.entity.TownBudget.roomForTests(t.id(), 0L);
        Restore.standDownForTests(false);
        int little = 0, up = 0, left = 0;
        try (com.jrpetty.mcassistant.entity.Accounts.Scope a = com.jrpetty.mcassistant.entity.Accounts.as(com.jrpetty.mcassistant.entity.Accounts.Dept.WORKS,
                com.jrpetty.mcassistant.entity.Accounts.Purpose.WORK)) {
            Restore.surveyAll(level, t.v());
            for (int visit = 0; visit < 4; visit++) Restore.work(level, t.v(), 12, 1);
            for (BlockPos p : gone) if (level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.HAY_BLOCK)) little++;
            for (int k = 0; k < 8; k++) give(level, t, net.minecraft.world.item.Items.WHEAT, 64);
            Restore.resetForTests();
            Restore.standDownForTests(false);
            Restore.surveyAll(level, t.v());
            for (int visit = 0; visit < 10; visit++) Restore.work(level, t.v(), 12, 1);
            for (BlockPos p : gone) if (level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.HAY_BLOCK)) up++;
            left = com.jrpetty.mcassistant.entity.Market.stock(level, t.id(), s -> s.is(net.minecraft.world.item.Items.WHEAT));
        } finally {
            Restore.standDownForTests(true);
            com.jrpetty.mcassistant.entity.TownBudget.roomForTests(t.id(), null);
            com.jrpetty.mcassistant.entity.TownBudget.pressureForTests(t.id(), null);
            com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(false);
        }
        Kit.log("ti15 " + gone.size() + " hay gone; with sixty wheat in the stores " + little + " put back, with five hundred more " + up + ", and " + left + " wheat left");
        helper.assertTrue(gone.size() >= 3, "a granary with hay in it: " + gone.size());
        helper.assertTrue(little == 0, "the ovens first: " + little);
        helper.assertTrue(up == gone.size(), "its hay back: " + up + " of " + gone.size());
        helper.assertTrue(left == 60 + 512 - 9 * up, "nine wheat to each: " + left);
        helper.succeed();
    }

    /**
     * ti16: [lying493] An infirmary of the same town, not a coin to spend, with its beds and its cauldron gone. With wool and iron in the stores they wait;
     * with two beds and a cauldron lying there made, the menders put them in.
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "ti16_the_bed_in_the_stores")
    public static void ti16_the_bed_in_the_stores(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1669000);
        BlockPos at = Kit.surface(level, t.shop().anchor().getX() - 30, Z - 26);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "infirmary", at, net.minecraft.core.Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        Ledger.built(t.id(), "infirmary", at, net.minecraft.core.Direction.NORTH);
        java.util.List<BlockPos> beds = new java.util.ArrayList<>(), pots = new java.util.ArrayList<>();
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("infirmary", at, net.minecraft.core.Direction.NORTH, 13)) {
            if (level.getBlockState(p.pos()).isAir()) continue;
            if (p.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.BED) beds.add(p.pos());
            if (p.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.CAULDRON) pots.add(p.pos());
        }
        helper.assertTrue(beds.size() >= 2 && !pots.isEmpty(), "an infirmary with beds and a cauldron: " + beds.size() + ", " + pots.size());
        java.util.List<BlockPos> all = new java.util.ArrayList<>(beds);
        all.addAll(pots);
        for (BlockPos p : all) level.destroyBlock(p, false);
        for (net.minecraft.world.entity.item.ItemEntity e : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(20))) e.discard();
        TownBlocks.invalidate(t.id());
        give(level, t, net.minecraft.world.item.Items.WHITE_WOOL, 20);
        give(level, t, net.minecraft.world.item.Items.IRON_INGOT, 20);
        com.jrpetty.mcassistant.entity.MarketMaker.openForTests(level, t.v());
        com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(true);
        com.jrpetty.mcassistant.entity.TownBudget.pressureForTests(t.id(), 2);
        com.jrpetty.mcassistant.entity.TownBudget.roomForTests(t.id(), 0L);
        Restore.standDownForTests(false);
        int none = 0, made = 0, set = 0;
        try (com.jrpetty.mcassistant.entity.Accounts.Scope a = com.jrpetty.mcassistant.entity.Accounts.as(com.jrpetty.mcassistant.entity.Accounts.Dept.WORKS,
                com.jrpetty.mcassistant.entity.Accounts.Purpose.WORK)) {
            Restore.surveyAll(level, t.v());
            for (int visit = 0; visit < 4; visit++) Restore.work(level, t.v(), 12, 1);
            for (BlockPos p : all) if (!level.getBlockState(p).isAir()) none++;
            give(level, t, net.minecraft.world.item.Items.BROWN_BED, 1);
            give(level, t, net.minecraft.world.item.Items.BROWN_BED, 1);
            give(level, t, net.minecraft.world.item.Items.CAULDRON, 1);
            Restore.resetForTests();
            Restore.standDownForTests(false);
            Restore.surveyAll(level, t.v());
            for (int visit = 0; visit < 8; visit++) Restore.work(level, t.v(), 12, 1);
            for (BlockPos p : beds) if (level.getBlockState(p).is(net.minecraft.tags.BlockTags.BEDS)) made++;
            for (BlockPos p : pots) if (level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.CAULDRON)) set++;
        } finally {
            Restore.standDownForTests(true);
            com.jrpetty.mcassistant.entity.TownBudget.roomForTests(t.id(), null);
            com.jrpetty.mcassistant.entity.TownBudget.pressureForTests(t.id(), null);
            com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(false);
        }
        Kit.log("ti16 " + beds.size() + " beds and " + pots.size() + " cauldrons gone; with wool and iron only " + none + " put back; with two beds and a cauldron in the stores "
            + made + " beds and " + set + " cauldrons");
        helper.assertTrue(none == 0, "nothing made for them by a town without a coin: " + none);
        helper.assertTrue(made == 2 && set == 1, "the beds and the cauldron in the stores put in: " + made + ", " + set);
        helper.succeed();
    }

    /**
     * ti14: [lying488] The same town, not a coin to spend, with a pen whose fence is gone along one side. With the fences lying in its stores the menders put
     * them up; with none there, and a few logs, it waits for better days.
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "ti14_the_fence_in_the_stores")
    public static void ti14_the_fence_in_the_stores(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1661000);
        BlockPos at = Kit.surface(level, t.shop().anchor().getX() - 30, Z - 26);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "pen", at, net.minecraft.core.Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        Ledger.built(t.id(), "pen", at, net.minecraft.core.Direction.NORTH);
        java.util.List<BlockPos> gone = new java.util.ArrayList<>();
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("pen", at, net.minecraft.core.Direction.NORTH, 13)) {
            if (p.part() != com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.FENCE || level.getBlockState(p.pos()).isAir() || gone.size() >= 12) continue;
            gone.add(p.pos());
        }
        for (BlockPos p : gone) level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
        TownBlocks.invalidate(t.id());
        give(level, t, net.minecraft.world.item.Items.OAK_LOG, 40);
        com.jrpetty.mcassistant.entity.MarketMaker.openForTests(level, t.v());
        com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(true);
        com.jrpetty.mcassistant.entity.TownBudget.pressureForTests(t.id(), 2);
        com.jrpetty.mcassistant.entity.TownBudget.roomForTests(t.id(), 0L);
        Restore.standDownForTests(false);
        int logsOnly = 0, up = 0;
        try (com.jrpetty.mcassistant.entity.Accounts.Scope a = com.jrpetty.mcassistant.entity.Accounts.as(com.jrpetty.mcassistant.entity.Accounts.Dept.WORKS,
                com.jrpetty.mcassistant.entity.Accounts.Purpose.WORK)) {
            Restore.surveyAll(level, t.v());
            for (int visit = 0; visit < 4; visit++) Restore.work(level, t.v(), 12, 1);
            for (BlockPos p : gone) if (!level.getBlockState(p).isAir()) logsOnly++;
            give(level, t, net.minecraft.world.item.Items.OAK_FENCE, 40);
            Restore.resetForTests();
            Restore.standDownForTests(false);
            Restore.surveyAll(level, t.v());
            for (int visit = 0; visit < 8; visit++) Restore.work(level, t.v(), 12, 1);
            for (BlockPos p : gone) if (!level.getBlockState(p).isAir()) up++;
        } finally {
            Restore.standDownForTests(true);
            com.jrpetty.mcassistant.entity.TownBudget.roomForTests(t.id(), null);
            com.jrpetty.mcassistant.entity.TownBudget.pressureForTests(t.id(), null);
            com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(false);
        }
        Kit.log("ti14 " + gone.size() + " fences gone; with forty logs in the stores " + logsOnly + " put back, with forty fences " + up);
        helper.assertTrue(gone.size() >= 8, "a pen with its fence gone: " + gone.size());
        helper.assertTrue(logsOnly == 0, "no logs cut up by a town without a coin: " + logsOnly);
        helper.assertTrue(up == gone.size(), "the fences in the stores put up: " + up + " of " + gone.size());
        helper.succeed();
    }

    /**
     * [furnish480] The same town with a tavern whose lamps, rugs and casks are gone. With a few torches and a little wool in the stores it waits; with plenty
     * of both lying there the menders furnish it, whatever the town owes. A lamp with no wall near it for a torch does not hold up the rest.
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "ti11_furnished_out_of_plenty")
    public static void ti11_furnished_out_of_plenty(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1649000);
        BlockPos at = Kit.surface(level, t.shop().anchor().getX() - 30, Z - 26);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "tavern", at, net.minecraft.core.Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        Ledger.built(t.id(), "tavern", at, net.minecraft.core.Direction.NORTH);
        java.util.List<BlockPos> lamps = new java.util.ArrayList<>(), rugs = new java.util.ArrayList<>(), casks = new java.util.ArrayList<>();
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("tavern", at, net.minecraft.core.Direction.NORTH, 13)) {
            if (level.getBlockState(p.pos()).isAir()) continue;
            switch (p.part()) {
                case LANTERN, TORCH -> lamps.add(p.pos());
                case CARPET -> rugs.add(p.pos());
                case BARREL -> casks.add(p.pos());
                default -> { }
            }
        }
        java.util.List<BlockPos> all = new java.util.ArrayList<>(lamps);
        all.addAll(rugs);
        all.addAll(casks);
        for (BlockPos p : all) level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
        helper.assertTrue(!lamps.isEmpty() && !casks.isEmpty(), "a tavern with lamps and casks: " + lamps.size() + ", " + casks.size() + ", rugs " + rugs.size());
        int hung = 0;
        for (BlockPos p : lamps) if (com.jrpetty.mcassistant.entity.Masonry.torchFor(level, p) == null) hung++;
        TownBlocks.invalidate(t.id());
        give(level, t, net.minecraft.world.item.Items.TORCH, 20);
        give(level, t, net.minecraft.world.item.Items.WHITE_WOOL, 10);
        com.jrpetty.mcassistant.entity.MarketMaker.openForTests(level, t.v());
        com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(true);
        com.jrpetty.mcassistant.entity.TownBudget.pressureForTests(t.id(), 2);
        com.jrpetty.mcassistant.entity.TownBudget.roomForTests(t.id(), 0L);
        Restore.standDownForTests(false);
        int few = 0, lit = 0, laid = 0, set = 0;
        long owes = 0;
        try (com.jrpetty.mcassistant.entity.Accounts.Scope a = com.jrpetty.mcassistant.entity.Accounts.as(com.jrpetty.mcassistant.entity.Accounts.Dept.WORKS,
                com.jrpetty.mcassistant.entity.Accounts.Purpose.WORK)) {
            Restore.surveyAll(level, t.v());
            for (int visit = 0; visit < 4; visit++) Restore.work(level, t.v(), 12, 1);
            for (BlockPos p : all) if (!level.getBlockState(p).isAir()) few++;
            for (int k = 0; k < 2; k++) give(level, t, net.minecraft.world.item.Items.TORCH, 64);
            for (int k = 0; k < 2; k++) give(level, t, net.minecraft.world.item.Items.WHITE_WOOL, 64);
            for (int k = 0; k < 10; k++) give(level, t, net.minecraft.world.item.Items.OAK_LOG, 64);
            Restore.resetForTests();
            Restore.standDownForTests(false);
            Restore.surveyAll(level, t.v());
            long before = com.jrpetty.mcassistant.entity.Accounts.debts(t.id());
            for (int visit = 0; visit < 8; visit++) Restore.work(level, t.v(), 12, 1);
            owes = com.jrpetty.mcassistant.entity.Accounts.debts(t.id()) - before;
            for (BlockPos p : lamps) if (!level.getBlockState(p).isAir()) lit++;
            for (BlockPos p : rugs) if (!level.getBlockState(p).isAir()) laid++;
            for (BlockPos p : casks) if (!level.getBlockState(p).isAir()) set++;
        } finally {
            Restore.standDownForTests(true);
            com.jrpetty.mcassistant.entity.TownBudget.roomForTests(t.id(), null);
            com.jrpetty.mcassistant.entity.TownBudget.pressureForTests(t.id(), null);
            com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(false);
        }
        Kit.log("ti11 of " + lamps.size() + " lamps (" + hung + " with no wall for a torch), " + rugs.size() + " rugs and " + casks.size() + " casks: " + few + " out of a few; "
            + lit + ", " + laid + " and " + set + " out of plenty, " + owes + "p owed for them");
        helper.assertTrue(few == 0, "the last of its torches and wool kept: " + few);
        helper.assertTrue(lit == lamps.size() - hung, "every lamp with a wall lit: " + lit + " of " + lamps.size() + ", " + hung + " hung");
        helper.assertTrue(laid == rugs.size() && set == casks.size(), "the rugs laid and the casks set: " + laid + " of " + rugs.size() + ", " + set + " of " + casks.size());
        helper.assertTrue(owes > 0, "and owed for: " + owes);
        helper.succeed();
    }

    /**
     * [lamp481] A smeltery whose lamps hung from its ceiling, none of them near a wall, and not a lantern in the stores: a torch goes on a wall near each, the
     * places are in the light, and they are off the list. With lanterns to go round they are wanted again.
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "ti12_a_torch_for_a_hanging_lamp")
    public static void ti12_a_torch_for_a_hanging_lamp(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1653000);
        BlockPos at = Kit.surface(level, t.shop().anchor().getX() - 30, Z - 26);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "smeltery", at, net.minecraft.core.Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        Ledger.built(t.id(), "smeltery", at, net.minecraft.core.Direction.NORTH);
        java.util.List<BlockPos> hung = new java.util.ArrayList<>();
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("smeltery", at, net.minecraft.core.Direction.NORTH, 13)) {
            if (p.part() != com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.LANTERN && p.part() != com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.TORCH) continue;
            level.setBlock(p.pos(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
            if (p.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.LANTERN && com.jrpetty.mcassistant.entity.Masonry.torchFor(level, p.pos()) == null) hung.add(p.pos());
        }
        helper.assertTrue(!hung.isEmpty(), "a smeltery with lamps hung clear of its walls: " + hung.size());
        TownBlocks.invalidate(t.id());
        for (int k = 0; k < 3; k++) give(level, t, net.minecraft.world.item.Items.TORCH, 64);
        Restore.standDownForTests(false);
        Restore.surveyAll(level, t.v());
        for (int visit = 0; visit < 6; visit++) Restore.work(level, t.v(), 12, 1);
        helper.runAfterDelay(40, () -> {
            int torches = 0;
            for (BlockPos q : BlockPos.betweenClosed(at.offset(-12, -1, -12), at.offset(12, 12, 12))) if (level.getBlockState(q).is(net.minecraft.world.level.block.Blocks.WALL_TORCH)) torches++;
            java.util.List<Integer> light = new java.util.ArrayList<>();
            for (BlockPos p : hung) light.add(level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, p));
            Restore.surveyAll(level, t.v());
            int after = Restore.darkPlaces(t.id());
            give(level, t, net.minecraft.world.item.Items.LANTERN, 40);
            Restore.surveyAll(level, t.v());
            int again = Restore.darkPlaces(t.id());
            for (int visit = 0; visit < 6; visit++) Restore.work(level, t.v(), 12, 1);
            int lanterns = 0;
            for (BlockPos p : hung) if (level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.LANTERN)) lanterns++;
            Restore.standDownForTests(true);
            Kit.log("ti12 " + hung.size() + " lamps hung clear of the walls: " + torches + " torches on the walls, the light at their places " + light + ", " + after
                + " still wanted; with lanterns to go round " + again + " wanted and " + lanterns + " hung");
            helper.assertTrue(light.stream().allMatch(l -> l >= 8), "every place in the light: " + light);
            helper.assertTrue(after == 0, "and off the list: " + after);
            helper.assertTrue(torches >= 1 && torches <= 2 * hung.size() + 4, "a torch or so for each: " + torches);
            helper.assertTrue(again == hung.size() && lanterns == hung.size(), "lanterns hung once there are some: " + again + " wanted, " + lanterns + " hung of " + hung.size());
            helper.succeed();
        });
    }

    /** [leaf486] An oak grown into a house's windows, and not a pane of glass in the stores: the menders clear the leaves out all the same, and glaze the windows once there is glass. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "ti13_leaves_out_of_the_windows")
    public static void ti13_leaves_out_of_the_windows(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 1657000);
        BlockPos at = Kit.surface(level, t.shop().anchor().getX() - 30, Z - 26);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", at, net.minecraft.core.Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        Ledger.built(t.id(), "house", at, net.minecraft.core.Direction.NORTH);
        java.util.List<BlockPos> windows = new java.util.ArrayList<>();
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("house", at, net.minecraft.core.Direction.NORTH, 13)) {
            if (p.part() != com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.WINDOW) continue;
            level.setBlock(p.pos(), net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState(), 2 | 16);
            windows.add(p.pos());
        }
        helper.assertTrue(windows.size() >= 2, "a house with windows: " + windows.size());
        TownBlocks.invalidate(t.id());
        Restore.standDownForTests(false);
        Restore.surveyAll(level, t.v());
        for (int visit = 0; visit < 6; visit++) Restore.work(level, t.v(), 12, 1);
        int leafy = 0, glazed = 0;
        for (BlockPos p : windows) if (level.getBlockState(p).is(net.minecraft.tags.BlockTags.LEAVES)) leafy++;
        give(level, t, net.minecraft.world.item.Items.GLASS_PANE, 64);
        give(level, t, net.minecraft.world.item.Items.GLASS, 64);
        Restore.resetForTests();                                    // (the menders' wait after finding none, over)
        Restore.standDownForTests(false);
        Restore.surveyAll(level, t.v());
        for (int visit = 0; visit < 6; visit++) Restore.work(level, t.v(), 12, 1);
        for (BlockPos p : windows) if (!level.getBlockState(p).isAir() && !level.getBlockState(p).is(net.minecraft.tags.BlockTags.LEAVES)) glazed++;
        Restore.standDownForTests(true);
        Kit.log("ti13 " + windows.size() + " windows with an oak grown through them: " + leafy + " still leafy with no glass in the stores, " + glazed + " glazed once there was some");
        helper.assertTrue(leafy == 0, "the leaves out of every window: " + leafy);
        helper.assertTrue(glazed == windows.size(), "and every one glazed: " + glazed + " of " + windows.size());
        helper.succeed();
    }
}
