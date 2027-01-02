package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.Eyesores;
import com.jrpetty.mcassistant.entity.Floors;
import com.jrpetty.mcassistant.entity.Founding;
import com.jrpetty.mcassistant.entity.PlayerBlocks;
import com.jrpetty.mcassistant.entity.TidyAudit;
import com.jrpetty.mcassistant.entity.TownLooks;
import com.jrpetty.mcassistant.entity.Job;
import com.jrpetty.mcassistant.entity.Tidy;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.goal.Blueprints;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * [tidy] The town cares for its looks: no grass inside its buildings (Floors), the tidy crew (Tidy) and the town's
 * eyesores and looks.
 *
 * <p>Each on its own ground (x 1660000 to 1679999, z 66000), in a batch of its own.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class TidyGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 66000;

    private static String fixes(List<Floors.Fix> all) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < all.size() && i < 8; i++) {
            Floors.Fix f = all.get(i);
            sb.append(f.lay() ? "earth " : "plant ").append(f.pos().toShortString()).append(' ').append(f.style()).append("; ");
        }
        return all.size() + " [" + sb + "]";
    }

    /** Grass and flowers growing over this house's whole lot, as on a meadow. */
    private static void meadow(ServerLevel level, BlockPos at, int half) {
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                BlockPos g = Kit.surface(level, at.getX() + dx, at.getZ() + dz).below();
                if (!level.getBlockState(g).is(Blocks.GRASS_BLOCK)) level.setBlockAndUpdate(g, Blocks.GRASS_BLOCK.defaultBlockState());
                level.setBlockAndUpdate(g.above(), ((dx + dz) & 3) == 0 ? Blocks.POPPY.defaultBlockState() : Blocks.SHORT_GRASS.defaultBlockState());
            }
        }
    }

    // ============================================================ no grass inside

    /**
     * A house raised for real by a builder on a meadow (grass under its whole lot, grass and poppies standing on it):
     * its floor and footing are laid over the grass, so once it stands there is no grass block, earth or plant
     * anywhere its drawing lays a block or on its floor; and none comes back after a day of random ticks (fast).
     */
    @GameTest(template = EMPTY, timeoutTicks = 40000, batch = "tdy01_house_on_grass")
    public static void tdy01_house_on_grass(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1000);
        int x = 1660000;
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity builder = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(builder != null, "a village");
        BlockPos at = Kit.surface(level, x + 20, Z + 20);                    // on a lot, off the streets
        meadow(level, at, 6);
        helper.assertTrue(level.getBlockState(at.below()).is(Blocks.GRASS_BLOCK), "the house's lot is grass: " + level.getBlockState(at.below()));
        for (int i = 0; i < 4; i++) builder.insertItem(new ItemStack(Items.COBBLESTONE, 64));
        for (int i = 0; i < 3; i++) builder.insertItem(new ItemStack(Items.OAK_PLANKS, 64));
        builder.insertItem(new ItemStack(Items.OAK_LOG, 32));
        builder.insertItem(new ItemStack(Items.OAK_STAIRS, 64));
        builder.insertItem(new ItemStack(Items.OAK_STAIRS, 64));
        builder.insertItem(new ItemStack(Items.OAK_SLAB, 32));
        builder.insertItem(new ItemStack(Items.STONE_BRICKS, 32));
        builder.insertItem(new ItemStack(Items.CHEST, 2));
        builder.insertItem(new ItemStack(Items.FURNACE, 2));
        builder.insertItem(new ItemStack(Items.CRAFTING_TABLE, 2));
        builder.insertItem(new ItemStack(Items.OAK_DOOR, 2));
        builder.insertItem(new ItemStack(Items.GLASS_PANE, 32));
        builder.insertItem(new ItemStack(Items.TORCH, 8));
        builder.insertItem(new ItemStack(Items.RED_BED, 4));
        builder.enqueue(Job.buildAt("house", at, Direction.NORTH, 0));
        Ledger.Building house = new Ledger.Building("house", at, Direction.NORTH);
        long[] built = { -1 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (built[0] < 0) {
                if (level.getDayTime() % 24000 > 11000) level.setDayTime(1000);      // building is day work
                if (t % 1200 == 0) Kit.log("tdy01 @" + t + " built=" + Villages.builtList(builder.ownerId()) + " — " + builder.debugLine());
                if (Villages.builtList(builder.ownerId()).contains("house")) {
                    built[0] = t;
                    List<Floors.Fix> left = Floors.inside(level, "house", house);
                    Kit.log("tdy01 the house stands at tick " + t + "; inside it: " + fixes(left) + "; under the door "
                        + level.getBlockState(at.below()) + ", the floor at " + at.below().north(2).toShortString() + " "
                        + level.getBlockState(at.below().north(2)));
                    helper.assertTrue(left.isEmpty(), "no grass, earth or plant inside the house once built: " + fixes(left));
                    // A day of random ticks, fast: whatever grass could creep in or grow, would.
                    level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(60, level.getServer());
                    level.getServer().tickRateManager().setTickRate(10000.0F);
                } else if (t >= 15000) {
                    helper.fail("the house was not built in 15000 ticks: " + Villages.builtList(builder.ownerId()) + " — " + builder.debugLine());
                }
                return;
            }
            if (t - built[0] >= 24000) {
                level.getServer().tickRateManager().setTickRate(20.0F);
                level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(3, level.getServer());
                List<Floors.Fix> left = Floors.inside(level, "house", house);
                int grass = 0;
                int[] h = Blueprints.groundHalf("house");
                for (BlockPos p : BlockPos.betweenClosed(at.offset(-h[0] + 1, -1, -h[1] + 1), at.offset(h[0] - 1, 1, h[1] - 1))) {
                    BlockState st = level.getBlockState(p);
                    if (st.is(Blocks.GRASS_BLOCK) || st.is(Blocks.SHORT_GRASS) || st.is(Blocks.DIRT) || BuildGoal.isWildPlant(st)) grass++;
                }
                Kit.log("tdy01 a day of random ticks on: inside " + fixes(left) + "; grass, earth or plants within the walls " + grass);
                helper.assertTrue(left.isEmpty() && grass == 0, "still no grass inside the house after a day: " + fixes(left) + ", " + grass + " within the walls");
                helper.succeed();
            }
        });
    }

    /**
     * An old house, built before the builder laid its floor over the ground: half its floor still the meadow's grass,
     * grass and a poppy standing on it. The tidy crew's round finds it and puts it right: the earth floored with what
     * the rest of the floor is laid in (spruce boards, out of the stores), the plants taken up; nothing left inside.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "tdy02_old_house_floored")
    public static void tdy02_old_house_floored(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1000);
        int x = 1661000;
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        UUID village = f.ownerId();
        Villages.Village v = Villages.get(village);
        BlockPos at = Kit.surface(level, x + 20, Z + 20);                    // on a lot, off the streets
        BuildGoal.stamp(level, "house", at, Direction.NORTH, 13, p -> {
            if (p.part() == BuildGoal.Part.BLOCK) return p.style() == Blueprints.Style.FLOOR ? Blocks.SPRUCE_PLANKS.defaultBlockState()
                : Blocks.COBBLESTONE.defaultBlockState();
            if (p.part() == BuildGoal.Part.WINDOW) return Blocks.GLASS_PANE.defaultBlockState();
            if (p.part() == BuildGoal.Part.DOOR) return Blocks.OAK_DOOR.defaultBlockState();
            return null;
        });
        Ledger.built(village, "house", at, Direction.NORTH);
        // [fix78] The town's once-over of its buildings (BuildingMend) long done: this is the tidy crew's own round.
        Ledger.note(village, com.jrpetty.mcassistant.entity.BuildingMend.DONE, "mended long ago");
        // Back as it was before: half the floor's boards the meadow's grass, grass and a poppy on it.
        int turned = 0;
        for (BuildGoal.Placement p : BuildGoal.plan("house", at, Direction.NORTH, 13)) {
            if (p.part() != BuildGoal.Part.BLOCK || p.style() != Blueprints.Style.FLOOR) continue;
            if (((p.pos().getX() + p.pos().getZ()) & 1) != 0) continue;
            level.setBlockAndUpdate(p.pos(), Blocks.GRASS_BLOCK.defaultBlockState());
            if (level.getBlockState(p.pos().above()).isAir()) {
                level.setBlockAndUpdate(p.pos().above(), (turned % 3 == 0 ? Blocks.POPPY : Blocks.SHORT_GRASS).defaultBlockState());
            }
            turned++;
        }
        final int turnedUp = turned;
        List<Floors.Fix> before = Floors.inside(level, village, Ledger.buildings(village).get(0));
        Kit.log("tdy02 the old house: " + turned + " floor cells grass; inside it " + fixes(before));
        helper.assertTrue(turned >= 6 && before.size() >= turned, "the old house has grass inside: " + fixes(before));
        // Boards in the stores to floor it with.
        boolean stocked = false;
        for (BlockPos p : Villages.storeChests(level, village)) {
            if (level.getBlockEntity(p) instanceof Container c) {
                for (int i = 0; i < c.getContainerSize(); i++) {
                    if (c.getItem(i).isEmpty()) { c.setItem(i, new ItemStack(Items.SPRUCE_PLANKS, 64)); stocked = true; break; }
                }
            }
            if (stocked) break;
        }
        helper.assertTrue(stocked, "spruce boards in the stores");
        int[] n = { 0 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t % 20 != 0) return;
            Tidy.tickForTests(level, v);
            List<Floors.Fix> left = Floors.inside(level, village, Ledger.buildings(village).get(0));
            if (left.isEmpty()) {
                int spruce = 0, grass = 0;
                List<String> other = new java.util.ArrayList<>();
                for (BuildGoal.Placement p : BuildGoal.plan("house", at, Direction.NORTH, 13)) {
                    if (p.part() != BuildGoal.Part.BLOCK || p.style() != Blueprints.Style.FLOOR) continue;
                    BlockState st = level.getBlockState(p.pos());
                    if (st.is(Blocks.SPRUCE_PLANKS)) spruce++; else other.add(st + " at " + p.pos().toShortString());
                    if (BuildGoal.bareEarth(st)) grass++;
                }
                int[] done = Tidy.floorsForTests(level, village);
                Kit.log("tdy02 floored by tick " + t + ": " + done[0] + " cells floored, " + done[1] + " plants up; the floor " + spruce
                    + " spruce boards, " + grass + " earth, other " + other);
                helper.assertTrue(grass == 0 && done[0] >= turnedUp, "every grass cell floored: " + done[0] + " of " + turnedUp);
                helper.assertTrue(other.isEmpty() && spruce >= turnedUp, "in spruce boards, as the rest of the floor: " + spruce + ", other " + other);
                helper.succeed();
            } else if (t >= 2200) {
                helper.fail("the old house still has grass inside: " + fixes(left) + "; done " + java.util.Arrays.toString(Tidy.floorsForTests(level, village)));
            }
        });
    }

    // ============================================================ the long growth: every eyesore, and who left it

    /** The stores topped up with what building takes (and earth for the crew to fill with), each up to so much. */
    private static void stock(ServerLevel level, Villages.Village v) {
        Object[][] want = {
            { Items.OAK_LOG, 256 }, { Items.OAK_PLANKS, 384 }, { Items.COBBLESTONE, 512 }, { Items.STONE_BRICKS, 192 },
            { Items.OAK_STAIRS, 192 }, { Items.OAK_SLAB, 128 }, { Items.STONE_BRICK_STAIRS, 64 }, { Items.STONE_BRICK_SLAB, 64 },
            { Items.GLASS_PANE, 128 }, { Items.GLASS, 32 }, { Items.OAK_DOOR, 16 }, { Items.TORCH, 64 }, { Items.LANTERN, 32 },
            { Items.CHEST, 24 }, { Items.BARREL, 24 }, { Items.FURNACE, 8 }, { Items.CRAFTING_TABLE, 8 }, { Items.LADDER, 64 },
            { Items.OAK_FENCE, 64 }, { Items.OAK_FENCE_GATE, 8 }, { Items.WHITE_BED, 16 }, { Items.BRICKS, 128 },
            { Items.BREAD, 128 }, { Items.HAY_BLOCK, 16 }, { Items.BOOKSHELF, 16 }, { Items.LECTERN, 4 }, { Items.WHITE_CARPET, 32 },
            { Items.POPPY, 32 }, { Items.SMOOTH_STONE_SLAB, 64 }, { Items.SMOKER, 4 }, { Items.DIRT, 256 }, { Items.OAK_SAPLING, 16 },
        };
        for (Object[] w : want) {
            net.minecraft.world.item.Item it = (net.minecraft.world.item.Item) w[0];
            int need = (Integer) w[1] - com.jrpetty.mcassistant.entity.Market.stock(level, v.id(), s -> s.is(it));
            while (need > 0) {
                int k = Math.min(need, it.getDefaultMaxStackSize());
                com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new ItemStack(it, k));
                need -= k;
            }
        }
    }

    private static final double DAYS = Double.parseDouble(System.getProperty("tidy.days", "4"));
    private static final int FOLK = Integer.getInteger("tidy.folk", 40);

    /** The audit in the log, every eyesore with what most likely left it (the first so many of each kind). */
    private static void report(ServerLevel level, String label, TidyAudit.Report r) {
        for (String line : r.lines()) Kit.log("tdy10 " + label + " " + line);
        java.util.Map<Eyesores.Kind, Integer> shown = new java.util.EnumMap<>(Eyesores.Kind.class);
        for (Eyesores.Spot s : r.spots()) {
            int n = shown.merge(s.kind(), 1, Integer::sum);
            if (n > 6) continue;
            Kit.log("tdy10 " + label + "   " + s.kind() + " at " + s.pos().toShortString() + " (" + s.note() + "): " + Eyesores.cause(level, s));
        }
    }

    /**
     * A town founded and grown flat out for some days ({@code -Dtidy.days}, four by default) with everything live:
     * every day the town is audited (every eyesore, what most likely left it, the camp, the grass inside the
     * buildings, the looks), and at the end it must be cared for: no camp bed left out once everybody is housed, no
     * grass inside a building, nothing bad (a spill, a hole, a pillar) standing two audits running, few eyesores left
     * at all, and looks of tidy enough or better. As [integrity]'s growth test: generous ground, the Iron Age, the
     * stores topped up daily with what building takes (a test of how the town keeps itself, not of how it quarries).
     * Not required (it runs for minutes); it fails when the bar is not met.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400000, required = false, batch = "tdy10_long_growth")
    public static void tdy10_long_growth(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        net.minecraft.server.MinecraftServer server = level.getServer();
        Kit.reset(level);
        Founding.resetForTests(server);
        com.jrpetty.mcassistant.entity.Police.standDownForTests(false);
        com.jrpetty.mcassistant.entity.Identity.liveForTests();
        com.jrpetty.mcassistant.entity.Perks.liveForTests(true);
        com.jrpetty.mcassistant.entity.Interviews.liveForTests(true);
        com.jrpetty.mcassistant.entity.Weave.liveForTests(true);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        int cx = 1670000;
        int outer = com.jrpetty.mcassistant.village.FoundingPlan.coreRadius(FOLK) + com.jrpetty.mcassistant.village.FoundingPlan.BAND_MAX;
        Kit.hold(level, cx, Z, outer + 32);
        Kit.prepare(level, cx, Z, outer + 32);
        BlockPos heart = Kit.surface(level, cx, Z);
        Kit.generousTerrain(level, cx, Z);
        Kit.log("tdy10 found " + FOLK + ": " + Kit.command(level, "village found " + FOLK + " " + cx + " " + Z));
        server.tickRateManager().setTickRate(10000.0F);
        final long[] phase = { 0, 0 };
        final UUID[] id = { null };
        final TidyAudit.Report[] before = { null };
        final boolean[] over = { false };
        final String[] verdict = { null };
        // The verdict is given from the test's own sequence (an assertion thrown from a server tick listener is no test's).
        helper.startSequence()
            .thenWaitUntil(() -> {
                if (verdict[0] == null) throw new net.minecraft.gametest.framework.GameTestAssertException("the town is still growing");
            })
            .thenExecute(() -> {
                if (!verdict[0].isEmpty()) helper.fail(verdict[0]);
            })
            .thenSucceed();
        java.util.function.Consumer<net.neoforged.neoforge.event.tick.ServerTickEvent.Post> each = e -> {
            if (over[0]) return;
            try {
                long t = helper.getTick();
                if (phase[0] == 0) {
                    if (Founding.near(level, heart, 8)) {
                        if (t % 1000 == 0) Kit.log("tdy10 founding @" + t + " " + Founding.status(server));
                        return;
                    }
                    Villages.Village v = Villages.nearest(level, heart, 64);
                    if (v == null) { over[0] = true; verdict[0] = "no village at " + heart; return; }
                    id[0] = v.id();
                    Villages.ageForTests(v.id(), Villages.Age.IRON);
                    stock(level, v);
                    phase[0] = 1;
                    phase[1] = t;
                    Kit.log("tdy10 town " + Villages.name(v.id()) + " of " + Villages.headcount(v.id()) + " founded at tick " + t);
                    return;
                }
                long ran = t - phase[1];
                if (ran > 0 && ran % 24000 == 0) {
                    Villages.Village v = Villages.get(id[0]);
                    if (v == null) { over[0] = true; verdict[0] = "the village is gone"; return; }
                    stock(level, v);
                    TidyAudit.Report r = TidyAudit.check(level, id[0]);
                    Kit.log("tdy10 ---- day " + ran / 24000 + ": " + Villages.headcount(id[0]) + " folk, built " + Villages.builtList(id[0]).size()
                        + ", beds made up " + Villages.bedsMadeUp(level, id[0]) + ", camp " + com.jrpetty.mcassistant.VillageSpawner.campBeds(level, v.centre()).size()
                        + ", tidied today " + Tidy.doneForTests(level, id[0]) + " floors " + java.util.Arrays.toString(Tidy.floorsForTests(level, id[0]))
                        + " proud " + java.util.Arrays.toString(Tidy.proudForTests(level, id[0])));
                    if (r != null) report(level, "day " + ran / 24000, r);
                    if (ran >= (long) (DAYS * 24000L) && r != null) {
                        over[0] = true;
                        server.tickRateManager().setTickRate(20.0F);
                        java.util.Set<Long> bad = new java.util.HashSet<>();
                        if (before[0] != null) {
                            for (Eyesores.Spot s : before[0].spots()) {
                                if (s.kind().worst >= Eyesores.Kind.PILLAR.worst) bad.add(s.pos().asLong());
                            }
                        }
                        int standing = 0;
                        for (Eyesores.Spot s : r.spots()) if (bad.contains(s.pos().asLong())) standing++;
                        boolean housed = Villages.bedsMadeUp(level, id[0]) >= Villages.headcount(id[0]);
                        Kit.log("tdy10 END: standing bad eyesores " + standing + ", housed " + housed + ", looks " + r.looks().score());
                        List<String> wrong = new java.util.ArrayList<>();
                        if (!r.noGrassInside()) wrong.add("grass inside the buildings: " + r.earthInside() + " earth, " + r.plantsInside() + " plants");
                        if (housed && r.campBedsHoused() > 0) wrong.add("camp beds left out with everybody housed: " + r.campBedsHoused());
                        if (standing > 0) wrong.add("spills, holes or pillars standing a day: " + standing);
                        if (r.looks().score() < TownLooks.UNTIDY) wrong.add("the town not tidy enough: " + r.lines());
                        verdict[0] = String.join("; ", wrong);
                        return;
                    }
                    before[0] = r;
                }
            } catch (RuntimeException ex) {
                over[0] = true;
                server.tickRateManager().setTickRate(20.0F);
                verdict[0] = "thrown: " + ex;
                Kit.LOG.error("tdy10", ex);
            }
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(each);
    }

    // ============================================================ the crew

    /** A store chest of the village's by the heart, with these in it. */
    private static Container stores(ServerLevel level, BlockPos heart, int dx, ItemStack... goods) {
        BlockPos at = Kit.surface(level, heart.getX() + dx, heart.getZ() + 3);
        level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        com.jrpetty.mcassistant.entity.ZoneChests.mark(level, at);
        Container c = (Container) level.getBlockEntity(at);
        for (int i = 0; i < goods.length; i++) c.setItem(i, goods[i].copy());
        return c;
    }



    /** The ground's top block at this offset from the heart. */
    private static BlockPos ground(ServerLevel level, BlockPos heart, int dx, int dz) {
        return Kit.surface(level, heart.getX() + dx, heart.getZ() + dz).below();
    }

    private static String census(Eyesores.Walk w) {
        return w.total() + " " + w.counts;
    }

    /** [garden446] The water hole of a garden is not a puddle to be filled in, on the flat or on a terrace; water lying in the grass by itself is. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "tdy18_garden_water")
    public static void tdy18_garden_water(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 13474000;
        Kit.hold(level, x, Z, 32);
        Kit.prepare(level, x, Z, 32);
        BlockPos alone = Kit.surface(level, x, Z).below(), garden = Kit.surface(level, x + 16, Z).below(), terrace = Kit.surface(level, x - 16, Z).below();
        for (BlockPos p : new BlockPos[]{ alone, garden, terrace }) level.setBlockAndUpdate(p, Blocks.WATER.defaultBlockState());
        level.setBlockAndUpdate(garden.east(), Blocks.FARMLAND.defaultBlockState());
        level.setBlockAndUpdate(terrace.offset(2, 2, 0), Blocks.FARMLAND.defaultBlockState());
        helper.assertTrue(Eyesores.puddleForTests(level, alone), "a puddle in the grass is cleared up");
        helper.assertTrue(!Eyesores.puddleForTests(level, garden), "a garden's water is left alone");
        helper.assertTrue(!Eyesores.puddleForTests(level, terrace), "and a terraced field's");
        helper.succeed();
    }

    /**
     * The tidy crew puts every kind of eyesore right, out of the stores and into them: a cobble pillar a folk left,
     * a stray block, a three-deep hole, a scar of bare earth in the turf, a crownless trunk (finished, and a sapling
     * planted), a torch dropped on the ground, a puddle of lava, leaves hanging in the air with no trunk, a pothole in
     * the avenue. And it leaves alone what is not its to touch: a pillar a player built, and one on a house's lot.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "tdy03_crew_clears")
    public static void tdy03_crew_clears(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 1662000;
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        f.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.HAUL);     // no ground of its own staked over the eyesores
        UUID village = f.ownerId();
        Villages.Village v = Villages.get(village);
        // (Boards for the fence post the dropped torch is set on: with none, the post is made of one of the trunk's logs.)
        // [city9] Planks enough for the street lights' posts (the streets' hand puts them up now), so the logs are the trunk's.
        stores(level, heart, 2, new ItemStack(Items.DIRT, 32), new ItemStack(Items.OAK_SAPLING, 2), new ItemStack(Items.OAK_PLANKS, 32));
        java.util.function.ToIntFunction<java.util.function.Predicate<ItemStack>> stock =
            what -> com.jrpetty.mcassistant.entity.Market.stock(level, village, what);
        int cobbleBefore = stock.applyAsInt(it -> it.is(Items.COBBLESTONE));
        // The eyesores.
        BlockPos pillar = ground(level, heart, 6, -20);
        for (int h = 1; h <= 3; h++) level.setBlockAndUpdate(pillar.above(h), Blocks.COBBLESTONE.defaultBlockState());
        BlockPos stray = ground(level, heart, -6, -20).above();
        level.setBlockAndUpdate(stray, Blocks.COBBLESTONE.defaultBlockState());
        BlockPos hole = ground(level, heart, 8, 20);
        for (int h = 0; h < 3; h++) level.setBlockAndUpdate(hole.below(h), Blocks.AIR.defaultBlockState());
        BlockPos scar = ground(level, heart, -8, 20);
        level.setBlockAndUpdate(scar, Blocks.DIRT.defaultBlockState());
        BlockPos tree = ground(level, heart, 20, 6);
        for (int h = 1; h <= 3; h++) level.setBlockAndUpdate(tree.above(h), Blocks.OAK_LOG.defaultBlockState());
        BlockPos torch = ground(level, heart, 20, -6).above();
        level.setBlockAndUpdate(torch, Blocks.TORCH.defaultBlockState());
        BlockPos lava = ground(level, heart, -20, 8);
        level.setBlockAndUpdate(lava, Blocks.LAVA.defaultBlockState());
        BlockPos leaves = ground(level, heart, -20, -8).above(6);
        level.setBlock(leaves, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, 7), 2 | 16);
        BlockPos pothole = ground(level, heart, 0, 24);
        level.setBlockAndUpdate(pothole, Blocks.AIR.defaultBlockState());
        // Not the crew's: a player's pillar, and a pillar on a house's lot.
        BlockPos players = ground(level, heart, 12, -24);
        for (int h = 1; h <= 3; h++) {
            level.setBlockAndUpdate(players.above(h), Blocks.COBBLESTONE.defaultBlockState());
            PlayerBlocks.markForTests(level, players.above(h), true);
        }
        BlockPos lot = Kit.surface(level, x - 24, Z - 24);
        Ledger.built(village, "house", lot, Direction.NORTH);
        BlockPos lotPillar = ground(level, heart, -24, -24 + 6);
        for (int h = 1; h <= 3; h++) level.setBlockAndUpdate(lotPillar.above(h), Blocks.COBBLESTONE.defaultBlockState());

        // [hang427] And a crown left hanging on the last log of its trunk, over that same lot: the crew's, whoever's ground it hangs over.
        BlockPos crown = ground(level, heart, -24, -26).above(14);
        for (BlockPos p : BlockPos.betweenClosed(crown.offset(-1, 0, -1), crown.offset(1, 1, 1))) {
            level.setBlock(p, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, 1), 2 | 16);
        }
        level.setBlock(crown, Blocks.OAK_LOG.defaultBlockState(), 2 | 16);
        // [hang432] And an acacia whole, its slanting trunk standing on nothing.
        BlockPos slant = crown.offset(0, 3, -7);
        for (BlockPos p : BlockPos.betweenClosed(slant.offset(-1, 0, -1), slant.offset(1, 1, 1))) {
            level.setBlock(p, Blocks.ACACIA_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, 1), 2 | 16);
        }
        BlockPos[] trunk = { slant, slant.below(), slant.offset(-1, -2, 0), slant.offset(-1, -3, 0), slant.offset(-1, -4, 0) };
        for (BlockPos p : trunk) level.setBlock(p, Blocks.ACACIA_LOG.defaultBlockState(), 2 | 16);
        // [hang446] Seventeen blocks up over open ground, it is taken down from under it.
        BlockPos foot = Tidy.standForTests(level, v, slant);
        Kit.log("tdy03 the acacia at " + slant.toShortString() + " seen to from " + foot.toShortString());
        helper.assertTrue(slant.getY() - foot.getY() > 6 && !level.getBlockState(foot.below()).isAir() && !level.getBlockState(foot).blocksMotion(), "seen to from the ground under it: " + foot);

        // [crown449] And one past the town's first streets, twenty blocks up (on a hillside it was "up a mountain", and out there nobody's at all).
        BlockPos high = ground(level, heart, 44, 10).above(20);
        for (BlockPos p : BlockPos.betweenClosed(high.offset(-1, 0, -1), high.offset(1, 1, 1))) {
            level.setBlock(p, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, 1), 2 | 16);
        }
        level.setBlock(high, Blocks.OAK_LOG.defaultBlockState(), 2 | 16);
        TownLooks.measureNow(level, v);
        Eyesores.Walk w = Eyesores.last(village);
        Kit.log("tdy03 found: " + census(w));
        helper.assertTrue(w.spots.stream().anyMatch(sp -> sp.pos().equals(high)), "the crown high up past the first streets found: " + census(w));
        for (BlockPos p : BlockPos.betweenClosed(high.offset(-1, 0, -1), high.offset(1, 1, 1))) level.setBlock(p.immutable(), Blocks.AIR.defaultBlockState(), 2 | 16);
        for (Eyesores.Spot sp : w.spots) Kit.log("tdy03   " + sp.kind() + " at " + sp.pos().toShortString() + " (" + sp.note() + ")");
        Eyesores.Kind[] want = { Eyesores.Kind.PILLAR, Eyesores.Kind.STRAY, Eyesores.Kind.HOLE, Eyesores.Kind.SCAR, Eyesores.Kind.HALF_TREE,
            Eyesores.Kind.TORCH, Eyesores.Kind.SPILL, Eyesores.Kind.LEAVES, Eyesores.Kind.ROAD };
        for (Eyesores.Kind k : want) helper.assertTrue(w.count(k) >= 1, "found " + k + ": " + census(w));
        helper.assertTrue(w.spots.stream().anyMatch(sp -> sp.pos().equals(crown)), "the crown hanging over the lot found: " + census(w));
        helper.assertTrue(w.spots.stream().anyMatch(sp -> sp.pos().equals(slant)), "the acacia hanging whole found: " + census(w));
        for (Eyesores.Spot sp : w.spots) {
            helper.assertTrue(!sp.pos().equals(players.above(3)) && !sp.pos().equals(lotPillar.above(3)), "not a player's or a lot's: " + sp);
        }
        int[] timber = { 0, 0 }, most = { 0 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t % 10 != 0) return;
            // [fix80] A fence always there for the torch's post: the street lights and a floor to make good drew on the same boards,
            // and some runs had the last of them, the trunk's logs too, before the crew came to the torch.
            if (stock.applyAsInt(it -> it.is(net.minecraft.tags.ItemTags.WOODEN_FENCES)) == 0) {
                com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new ItemStack(Items.OAK_FENCE, 4));
            }
            int woodWas = stock.applyAsInt(it -> it.is(net.minecraft.tags.ItemTags.LOGS)), planksWas = stock.applyAsInt(it -> it.is(net.minecraft.tags.ItemTags.PLANKS));
            Tidy.tickForTests(level, v);
            int woodIs = stock.applyAsInt(it -> it.is(net.minecraft.tags.ItemTags.LOGS)), planksAre = stock.applyAsInt(it -> it.is(net.minecraft.tags.ItemTags.PLANKS));
            if (woodIs != timber[0] || planksAre != timber[1]) Kit.log("tdy03 tick " + t + ": logs " + timber[0] + " -> " + woodWas + " -> (the crew) " + woodIs
                + ", planks " + timber[1] + " -> " + planksWas + " -> " + planksAre);
            most[0] = Math.max(most[0], woodIs);
            timber[0] = woodIs;
            timber[1] = planksAre;
            Eyesores.Walk now = Eyesores.walkNow(level, v);
            int left = 0;
            for (Eyesores.Kind k : want) left += now.count(k);
            if (left == 0) {
                int cobbleIn = stock.applyAsInt(it -> it.is(Items.COBBLESTONE)) - cobbleBefore;
                int logs = stock.applyAsInt(it -> it.is(net.minecraft.tags.ItemTags.LOGS));
                int torches = stock.applyAsInt(it -> it.is(Items.TORCH));
                Kit.log("tdy03 tidy by tick " + t + ": done " + Tidy.doneForTests(level, village) + "; the stores: cobble "
                    + cobbleIn + " in, dirt " + stock.applyAsInt(it -> it.is(Items.DIRT)) + ", logs " + logs + ", torches " + torches);
                helper.assertTrue(level.getBlockState(pillar.above()).isAir() && level.getBlockState(stray).isAir(), "the pillar and the stray block taken up");
                helper.assertTrue(Eyesores.Kind.values().length > 0 && level.getBlockState(hole).isSolidRender(level, hole), "the hole filled: " + level.getBlockState(hole));
                helper.assertTrue(level.getBlockState(scar).is(Blocks.GRASS_BLOCK), "the scar grassed: " + level.getBlockState(scar));
                helper.assertTrue(!level.getBlockState(tree.above()).is(net.minecraft.tags.BlockTags.LOGS)
                    && level.getBlockState(tree.above()).is(net.minecraft.tags.BlockTags.SAPLINGS), "the trunk felled and a sapling planted: " + level.getBlockState(tree.above()));
                helper.assertTrue(level.getBlockState(lava).getFluidState().isEmpty() && !level.getBlockState(torch).is(Blocks.TORCH)
                    && level.getBlockState(leaves).isAir(), "the lava, the torch and the leaves gone");
                helper.assertTrue(level.getBlockState(pothole).isSolidRender(level, pothole), "the pothole mended: " + level.getBlockState(pothole));
                helper.assertTrue(level.getBlockState(crown).isAir(), "the log in the hanging crown taken down: " + level.getBlockState(crown));
                helper.assertTrue(level.getBlockState(players.above(3)).is(Blocks.COBBLESTONE) && level.getBlockState(lotPillar.above(3)).is(Blocks.COBBLESTONE),
                    "the player's pillar and the lot's left standing");
                // (The town's other works draw on the same stores, cobble and torches for its streets: the trunk's logs are
                // what only the crew puts in.)
                // [fix78] The most there were of them: the town saws them soon after (a house's floor is made good in boards now).
                helper.assertTrue(most[0] >= 3, "the felled trunk's logs went into the stores: " + most[0] + ", " + logs + " left");
                helper.succeed();
            } else if (t >= 2200) {
                StringBuilder sb = new StringBuilder();
                for (Eyesores.Spot sp : now.spots) sb.append(sp.kind()).append('@').append(sp.pos().toShortString()).append(' ');
                helper.fail("still untidy: " + census(now) + " " + sb + "; done " + Tidy.doneForTests(level, village));
            }
        });
    }

    /**
     * The founders' camp taken up once everybody has a bed in a house: the camp's beds go into the stores, one a
     * folk calls its own only once there is a house bed for it; none is taken from under a sleeper.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "tdy04_camp_taken_up")
    public static void tdy04_camp_taken_up(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 1663000;
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        VillageFolkEntity b = VillageFolkSpawnerBlock.raise(level, heart.east(), 0.0F);
        helper.assertTrue(a != null && b != null, "a village of two");
        UUID village = a.ownerId();
        Villages.Village v = Villages.get(village);
        int laid = com.jrpetty.mcassistant.VillageSpawner.pitchCamp(level, heart, 4);
        stores(level, heart, 2);
        int bedsBefore = com.jrpetty.mcassistant.entity.Market.stock(level, village, it -> it.is(net.minecraft.tags.ItemTags.BEDS));
        int campBefore = com.jrpetty.mcassistant.VillageSpawner.campBeds(level, heart).size();
        helper.assertTrue(laid >= 2 && campBefore >= 2, "a camp: " + laid);
        // A house with four beds, beyond the camp.
        BlockPos house = Kit.surface(level, x + 22, Z);
        BuildGoal.stamp(level, "house", house, Direction.NORTH, 13, p -> {
            if (p.part() == BuildGoal.Part.BLOCK) return p.style() == Blueprints.Style.FLOOR ? Blocks.OAK_PLANKS.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState();
            if (p.part() == BuildGoal.Part.BED) return Blocks.BLUE_BED.defaultBlockState();
            if (p.part() == BuildGoal.Part.DOOR) return Blocks.OAK_DOOR.defaultBlockState();
            return null;
        });
        Ledger.built(village, "house", house, Direction.NORTH);
        // One of them calls a camp bed its own.
        BlockPos campHead = com.jrpetty.mcassistant.VillageSpawner.campBeds(level, heart).get(0);
        a.forgetBed();
        a.takeBedForTests(campHead);
        helper.assertTrue(campHead.equals(a.bedPos()), "a sleeps at the camp: " + a.bedPos());
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t % 10 != 0) return;
            Tidy.tickForTests(level, v);
            int camp = com.jrpetty.mcassistant.VillageSpawner.campBeds(level, heart).size();
            if (camp == 0) {
                int beds = com.jrpetty.mcassistant.entity.Market.stock(level, village, it -> it.is(net.minecraft.tags.ItemTags.BEDS)) - bedsBefore;
                Kit.log("tdy04 the camp taken up by tick " + t + ": " + campBefore + " beds, " + beds + " into the stores; a's bed now " + a.bedPos()
                    + "; done " + Tidy.doneForTests(level, village));
                helper.assertTrue(beds >= campBefore, "the camp's beds into the stores: " + beds + " of " + campBefore);
                helper.assertTrue(!campHead.equals(a.bedPos()), "a let go of its camp bed for a house's");
                helper.succeed();
            } else if (t >= 2200) {
                helper.fail("the camp still out: " + camp + " beds; made up " + Villages.bedsMadeUp(level, village) + " for " + Villages.headcount(village)
                    + "; walk " + census(Eyesores.walkNow(level, v)));
            }
        });
    }

    /**
     * The town's looks: a town strewn with stray blocks measures a mess; the folk are put out (contentment), the
     * elder calls a clean-up day of a morning and the board says so; once the crew has been round, the looks are up.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "tdy05_looks_and_cleanup")
    public static void tdy05_looks_and_cleanup(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 3 + 1000);
        int x = 1664000;
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity f = null;
        for (int i = 0; i < 6; i++) {
            f = VillageFolkSpawnerBlock.raise(level, heart.offset(i % 3, 0, i / 3), 0.0F);
            if (f != null) f.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.HAUL);
        }
        helper.assertTrue(f != null, "a village of six");
        UUID village = f.ownerId();
        Villages.Village v = Villages.get(village);
        stores(level, heart, 2, new ItemStack(Items.DIRT, 64));
        for (int i = 0; i < 40; i++) {
            int dx = -30 + (i % 10) * 6 + 1, dz = -30 + (i / 10) * 15 + 2;
            if (TownPlanSquare.near(dx, dz)) continue;
            level.setBlockAndUpdate(ground(level, heart, dx, dz).above(), Blocks.COBBLESTONE.defaultBlockState());
        }
        TownLooks.Looks mess = TownLooks.measureNow(level, v);
        Kit.log("tdy05 the messy town: " + mess);
        helper.assertTrue(mess.score() < 50, "a town strewn with stray blocks looks untidy or worse: " + mess);
        TownLooks.cleanupForTests(level, village, false);
        final TownLooks.Looks[] first = { null };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t % 10 != 0) return;
            if (level.getDayTime() % 24000L > 5000L) level.setDayTime(24000L * 3 + 1000);     // of a morning, all the test
            Tidy.tickForTests(level, v);
            if (first[0] == null && TownLooks.cleanupDay(level, village)) {
                first[0] = TownLooks.looks(village);
                List<String> board = com.jrpetty.mcassistant.entity.VillageBoards.compose(level, village);
                String said = String.join(" | ", board);
                boolean news = false;
                for (Villages.News n : Villages.news(village)) news |= n.text().contains("clean-up day");
                Kit.log("tdy05 clean-up day called at tick " + t + "; the board: " + TownLooks.boardLine(level, village) + "; news " + news);
                helper.assertTrue(said.contains("Looks:") && said.contains("clean-up day"), "the board shows the looks and the clean-up day");
                helper.assertTrue(news, "the clean-up day is in the town's news");
                java.util.List<String> good = new java.util.ArrayList<>(), bad = new java.util.ArrayList<>();
                helper.assertTrue(TownLooks.contentment(village, good, bad) < 0 && !bad.isEmpty(), "the folk are put out by it: " + bad);
            }
            if (first[0] != null) {
                TownLooks.Looks now = TownLooks.measureNow(level, v);
                if (now.score() >= 50 && now.eyesores() == 0) {
                    Kit.log("tdy05 tidied by tick " + t + ": looks " + mess.score() + " -> " + now.score() + " " + now);
                    helper.succeed();
                }
            }
            if (t >= 2200) helper.fail("not tidied: clean-up " + TownLooks.cleanupDay(level, village) + ", looks " + TownLooks.looks(village));
        });
    }

    /**
     * [bench92] A hand that sets a crafting table down to make a thing takes it back into its pack when the thing is made;
     * one left on the grass by somebody else goes into the stores by the tidy crew; a player's own stays where it is.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "tdy06_bench_taken_up")
    public static void tdy06_bench_taken_up(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 1665000;
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        f.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.HAUL);
        UUID village = f.ownerId();
        Villages.Village v = Villages.get(village);
        StorehouseGameTests.storehouse(helper, level, heart, 8, 8);
        helper.assertTrue(com.jrpetty.mcassistant.entity.Storehouses.stands(village), "the town has its storehouse");
        BlockPos spot = ground(level, heart, -24, -22).above();
        f.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        f.insertItem(new ItemStack(Items.OAK_PLANKS, 12));
        f.insertItem(new ItemStack(Items.STICK, 8));
        f.enqueueFront(Job.craft("wooden_shovel", 1));
        BlockPos[] at = { null, null, null };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (at[1] == null) {
                if (at[0] == null) {
                    for (BlockPos p : BlockPos.betweenClosed(f.blockPosition().offset(-4, -2, -4), f.blockPosition().offset(4, 2, 4))) {
                        if (level.getBlockState(p).is(Blocks.CRAFTING_TABLE)) { at[0] = p.immutable(); Kit.log("tdy06 table set down at " + at[0].toShortString() + ", tick " + t); break; }
                    }
                }
                if (f.countMatching(s -> s.is(Items.WOODEN_SHOVEL)) > 0 && at[0] != null && level.getBlockState(at[0]).isAir()) {
                    Kit.log("tdy06 made, and the table back in the pack by tick " + t);
                    helper.assertTrue(f.countMatching(s -> s.is(Items.CRAFTING_TABLE)) == 1, "the table is in its pack");
                    at[1] = ground(level, heart, -6, -20).above();
                    at[2] = ground(level, heart, 12, -24).above();
                    level.setBlockAndUpdate(at[1], Blocks.CRAFTING_TABLE.defaultBlockState());
                    level.setBlockAndUpdate(at[2], Blocks.CRAFTING_TABLE.defaultBlockState());
                    PlayerBlocks.markForTests(level, at[2], true);
                    Eyesores.Walk w = Eyesores.walkNow(level, v);
                    boolean seen = false, players = false;
                    for (Eyesores.Spot sp : w.spots) { seen |= sp.pos().equals(at[1]); players |= sp.pos().equals(at[2]); }
                    helper.assertTrue(seen && !players, "the stray table is an eyesore, the player's is not: " + census(w));
                } else if (t > 1200) {
                    helper.fail("no table taken up: set down " + at[0] + ", " + (at[0] == null ? "" : level.getBlockState(at[0])) + ", shovel "
                        + f.countMatching(s -> s.is(Items.WOODEN_SHOVEL)) + " — " + f.debugLine());
                }
                return;
            }
            if (t % 10 == 0) Tidy.tickForTests(level, v);
            if (level.getBlockState(at[1]).isAir()) {
                helper.assertTrue(level.getBlockState(at[2]).is(Blocks.CRAFTING_TABLE), "the player's table stands");
                Kit.log("tdy06 the stray table taken up by tick " + t + ", in the stores: "
                    + com.jrpetty.mcassistant.entity.Market.stock(level, village, s -> s.is(Items.CRAFTING_TABLE)));
                helper.succeed();
            } else if (t >= 2300) helper.fail("the stray table still stands");
        });
    }

    /**
     * [far455] Lava open in the wild, a hundred blocks from the nearest house and inside the line the town may one day grow to, is nobody's
     * to clear yet; the same by a house is. And a folk who has to stand on hot stone is not hurt by it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "tdy19_lava_in_the_wild")
    public static void tdy19_lava_in_the_wild(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1500);
        int x = 3878000;
        Kit.hold(level, x, Z, 128);
        Kit.prepare(level, x, Z, 128);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        UUID village = f.ownerId();
        Villages.Village v = Villages.get(village);
        int built = Villages.townReach(village), out = 110;
        // A wall begun that far out to one side (a new town of thirty had its wall a hundred and ninety blocks off): all inside it was walked.
        Ledger.note(village, "castle.sides", new com.jrpetty.mcassistant.village.WallPlan.Sides(out + 4, 60, 60, 60).encode());
        Ledger.note(village, "castle.begun", "1");
        com.jrpetty.mcassistant.entity.CastleWall.standDownForTests(false);
        int line = com.jrpetty.mcassistant.entity.Quarry.growthReach(village);
        helper.assertTrue(out > built + 32 && line > out, "room between the town as it stands and its wall: " + built + ", " + line);
        Ledger.built(village, "house", Kit.surface(level, x, Z - out + 6), Direction.SOUTH);
        BlockPos wild = ground(level, heart, 0, out), near = ground(level, heart, 16, -out + 6);
        level.setBlock(wild, Blocks.LAVA.defaultBlockState(), 2 | 16);
        level.setBlock(near, Blocks.LAVA.defaultBlockState(), 2 | 16);
        Eyesores.Walk w = Eyesores.walkNow(level, v);
        com.jrpetty.mcassistant.entity.CastleWall.standDownForTests(true);
        boolean far = w.spots.stream().anyMatch(sp -> sp.pos().equals(wild)), by = w.spots.stream().anyMatch(sp -> sp.pos().equals(near));
        Kit.log("tdy19 built to " + built + ", the line " + line + "; the wild lava listed " + far + ", the lava by the house " + by);
        helper.assertTrue(by, "the lava by the house is the town's to clear");
        helper.assertTrue(!far, "the lava in the wild is not, till there is a house by it");
        for (int i = -2; i <= 2; i++) for (int k = -2; k <= 2; k++) level.setBlockAndUpdate(heart.offset(6 + i, 0, k), Blocks.MAGMA_BLOCK.defaultBlockState());
        float had = f.getMaxHealth();
        f.setHealth(had);
        int[] on = new int[1];
        helper.onEachTick(() -> {
            if (helper.getTick() < 160) {
                f.getNavigation().stop();
                if (!f.getBlockStateOn().is(Blocks.MAGMA_BLOCK)) f.moveTo(heart.getX() + 6.5, heart.getY() + 1, heart.getZ() + 0.5);
                else on[0]++;
            }
        });
        helper.runAfterDelay(170, () -> {
            Kit.log("tdy19 on the hot stone " + on[0] + " ticks, " + f.getHealth() + "/" + had);
            helper.assertTrue(on[0] > 100, "it stood on the hot stone: " + on[0]);
            helper.assertTrue(f.isAlive() && f.getHealth() >= had - 0.01F, "and is none the worse: " + f.getHealth());
            helper.succeed();
        });
    }

    /**
     * [out441] A building past the town's growth line has the ground round it looked after as well: a pool of lava open by the inn's
     * door is found, and filled in, though nobody walks the open country between; one a long way from anything of the town's is left.
     */
    @GameTest(template = EMPTY, timeoutTicks = 3600, batch = "tdy08_lava_by_the_inn")
    public static void tdy08_lava_by_the_inn(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1500);
        int x = 3874000;
        Kit.hold(level, x, Z, 176);
        Kit.prepare(level, x, Z, 176);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        f.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.HAUL);
        UUID village = f.ownerId();
        Villages.Village v = Villages.get(village);
        stores(level, heart, 2, new ItemStack(Items.DIRT, 64), new ItemStack(Items.COBBLESTONE, 32), new ItemStack(Items.BREAD, 16));
        int line = com.jrpetty.mcassistant.entity.LandUse.growthReach(village), out = line + 40;
        helper.assertTrue(out < 150, "the ground laid for the test goes far enough: " + out);
        BlockPos inn = Kit.surface(level, x, Z - out);
        Ledger.built(village, "house", inn, Direction.SOUTH);
        java.util.List<BlockPos> pool = new java.util.ArrayList<>();
        for (int i = 0; i < 3; i++) for (int k = 0; k < 2; k++) pool.add(ground(level, inn, 14 + i, k));
        BlockPos far = ground(level, heart, 100, -out);
        pool.forEach(p -> level.setBlock(p, Blocks.LAVA.defaultBlockState(), 2 | 16));
        level.setBlock(far, Blocks.LAVA.defaultBlockState(), 2 | 16);
        Eyesores.Walk w = Eyesores.walkNow(level, v);
        long found = w.spots.stream().filter(sp -> sp.kind() == Eyesores.Kind.SPILL && pool.contains(sp.pos())).count();
        Kit.log("tdy08 line " + line + ", the building " + out + " out; lava found " + found + " of " + pool.size() + "; in all " + w.spots.size());
        helper.assertTrue(found == pool.size(), "the pool by the building found: " + found);
        helper.assertTrue(w.spots.stream().noneMatch(sp -> sp.pos().equals(far)), "the one out in the open country is nobody's");
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t % 20 != 0) return;
            Tidy.tickForTests(level, v);
            if (t % 100 == 0) Eyesores.walkNow(level, v);
            long left = pool.stream().filter(p -> !level.getBlockState(p).getFluidState().isEmpty()).count();
            if (left == 0) {
                Kit.log("tdy08 filled in by tick " + t);
                helper.assertTrue(!level.getBlockState(far).getFluidState().isEmpty(), "the other left alone");
                helper.succeed();
            } else if (t >= 3400) helper.fail("lava still open by the building: " + left + ", the hand at " + f.blockPosition().subtract(heart).toShortString());
        });
    }

    /**
     * tdy21: [gap470] Two grounds built up three high with a strip two wide between them, twelve long: found, and filled up level, turf on top. A flight of
     * steps between two banks is left alone, and so is low ground five wide.
     */
    @GameTest(template = EMPTY, timeoutTicks = 3600, batch = "tdy21_the_gap_by_the_street")
    public static void tdy21_the_gap_by_the_street(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1500);
        int x = 3902000;
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        f.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.HAUL);
        Villages.Village v = Villages.get(f.ownerId());
        stores(level, heart, 2, new ItemStack(Items.DIRT, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.DIRT, 64), new ItemStack(Items.BREAD, 16));
        // The gap (x 22-23), the steps (x 32-33) and the low ground (x 42-46), each between banks three high, in the lots between two streets.
        BlockPos g = ground(level, heart, 17, 17);
        for (int dz = 0; dz < 11; dz++) for (int dx = 0; dx <= 36; dx++) {
            int wx = 17 + dx;
            boolean steps = wx == 32 || wx == 33, low = steps || wx == 22 || wx == 23 || wx == 27 || wx == 28 || wx >= 42 && wx <= 46;
            int high = low ? (steps ? Math.max(0, Math.min(3, dz - 2)) : 0) : 3;
            if (wx == 27 || wx == 28) for (int h = 1; h <= 3; h++) com.jrpetty.mcassistant.entity.PlayerBlocks.digForTests(level, g.offset(dx, h, dz));
            for (int h = 1; h <= high; h++) {
                level.setBlock(g.offset(dx, h, dz), (steps && h == high && dz < 6 ? Blocks.COBBLESTONE_STAIRS.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.StairBlock.FACING, net.minecraft.core.Direction.SOUTH) : h == high ? Blocks.GRASS_BLOCK.defaultBlockState()
                    : Blocks.DIRT.defaultBlockState()), 2 | 16);
            }
        }
        // And an alley two wide between two walls going up (x 50 and 53).
        for (int dz = 0; dz < 11; dz++) for (int wx : new int[]{ 50, 53 }) for (int h = 4; h <= 6; h++) level.setBlock(g.offset(wx - 17, h, dz), Blocks.COBBLESTONE.defaultBlockState(), 2 | 16);
        Eyesores.Walk w = Eyesores.walkNow(level, v);
        java.util.List<Eyesores.Spot> gaps = w.spots.stream().filter(sp -> sp.kind() == Eyesores.Kind.GAP).toList();
        java.util.Set<Integer> at = new java.util.TreeSet<>();
        for (Eyesores.Spot s : gaps) at.add(s.pos().getX() - heart.getX());
        Kit.log("tdy21 gaps: " + gaps.size() + " at x " + at + ", e.g. " + (gaps.isEmpty() ? "-" : gaps.get(0)));
        helper.assertTrue(gaps.stream().filter(s -> s.pos().getX() - heart.getX() == 22 || s.pos().getX() - heart.getX() == 23).count() == 22, "the whole of the strip: " + gaps.size());
        helper.assertTrue(at.stream().noneMatch(k -> k >= 42 && k <= 46), "not the low ground: " + at);
        helper.assertTrue(at.stream().noneMatch(k -> k >= 47), "nor an alley between two walls: " + at);
        helper.assertTrue(at.stream().noneMatch(k -> k == 27 || k == 28), "nor a moat a player dug: " + at);
        helper.assertTrue(at.stream().noneMatch(k -> k == 32 || k == 33), "nor the steps, and the foot of them: " + at);
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t % 20 != 0) return;
            Tidy.tickForTests(level, v);
            if (t % 100 == 0) Eyesores.walkNow(level, v);
            int full = 0, turf = 0;
            for (int dz = 0; dz < 11; dz++) for (int dx = 5; dx <= 6; dx++) {
                if (!level.getBlockState(g.offset(dx, 3, dz)).isAir() && level.getBlockState(g.offset(dx, 4, dz)).isAir()) full++;
                if (level.getBlockState(g.offset(dx, 3, dz)).is(Blocks.GRASS_BLOCK)) turf++;
            }
            if (t % 400 == 0) Kit.log("tdy21 by tick " + t + ": " + full + " of 22 filled, " + turf + " of them turf");
            if (full < 22) return;
            Kit.log("tdy21 filled by tick " + t + ", " + turf + " of them turf");
            helper.assertTrue(turf == 22, "grass on top: " + turf);
            helper.succeed();
        });
    }

    /**
     * tdy22: [strip475] A house on its own raised ground, its eaves a block over its walls, and a strip two wide left between that ground and the street's bank:
     * inside the margin kept off round every building, and filled all the same; the house itself as it was drawn.
     */
    @GameTest(template = EMPTY, timeoutTicks = 3600, batch = "tdy22_the_strip_by_the_house")
    public static void tdy22_the_strip_by_the_house(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1500);
        int x = 3910000;
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        f.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.HAUL);
        Villages.Village v = Villages.get(f.ownerId());
        stores(level, heart, 2, new ItemStack(Items.DIRT, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.DIRT, 64), new ItemStack(Items.BREAD, 16));
        BlockPos lot = ground(level, heart, 26, 24);
        int[] h = Eyesores.half("house", net.minecraft.core.Direction.NORTH);
        // The lot's ground, three high, out to the house's own edge; the strip; and the bank beyond it.
        for (int dz = -h[1] - 1; dz <= h[1] + 1; dz++) for (int dx = -h[0] - 1; dx <= h[0] + 6; dx++) {
            if (dx == h[0] + 1 || dx == h[0] + 2) continue;
            for (int up = 1; up <= 3; up++) level.setBlock(lot.offset(dx, up, dz), (up == 3 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), 2 | 16);
        }
        BlockPos on = lot.above(4);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", on, net.minecraft.core.Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        com.jrpetty.mcassistant.village.Ledger.built(v.id(), "house", on, net.minecraft.core.Direction.NORTH);
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> was = new java.util.HashMap<>();
        for (BlockPos q : BlockPos.betweenClosed(on.offset(-h[0], 0, -h[1]), on.offset(h[0], 9, h[1]))) was.put(q.immutable(), level.getBlockState(q));
        Eyesores.Walk w = Eyesores.walkNow(level, v);
        long seen = w.spots.stream().filter(s -> s.kind() == Eyesores.Kind.GAP || s.kind() == Eyesores.Kind.HOLE).count();
        int all = 2 * (2 * h[1] - 3);                                            // (its ends run out on to low ground, and are no strip)
        Kit.log("tdy22 house half " + h[0] + "x" + h[1] + "; " + seen + " of the strip's " + 2 * (2 * h[1] + 1) + " blocks seen");
        helper.assertTrue(seen >= all, "the strip by the house seen: " + seen + " of " + all);
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t % 20 != 0) return;
            Tidy.tickForTests(level, v);
            if (t % 100 == 0) Eyesores.walkNow(level, v);
            int full = 0;
            for (int dz = -h[1] + 2; dz <= h[1] - 2; dz++) for (int dx = h[0] + 1; dx <= h[0] + 2; dx++) if (!level.getBlockState(lot.offset(dx, 3, dz)).isAir()) full++;
            if (t % 400 == 0) Kit.log("tdy22 by tick " + t + ": " + full + " of " + all + " filled");
            if (full < all) return;
            int off = 0;
            for (java.util.Map.Entry<BlockPos, net.minecraft.world.level.block.state.BlockState> e : was.entrySet()) if (level.getBlockState(e.getKey()).getBlock() != e.getValue().getBlock()) off++;
            Kit.log("tdy22 filled by tick " + t + "; " + off + " of the house's blocks changed");
            helper.assertTrue(off == 0, "the house as it was drawn: " + off);
            helper.succeed();
        });
    }

    /**
     * [road461] A wild tree in the middle of the avenue, the street laid up to it on every side: seen to be in the way, felled whole and its wood put by.
     * The same tree off the street is left standing, and so is one in the road that the town set there itself.
     */
    @GameTest(template = EMPTY, timeoutTicks = 3600, batch = "tdy20_tree_in_the_street")
    public static void tdy20_tree_in_the_street(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1500);
        int x = 3898000;
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        f.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.HAUL);
        UUID village = f.ownerId();
        Villages.Village v = Villages.get(village);
        stores(level, heart, 2, new ItemStack(Items.DIRT, 32), new ItemStack(Items.BREAD, 16));
        for (int dz = 20; dz <= 44; dz++) for (int dx = -1; dx <= 1; dx++) {
            level.setBlock(ground(level, heart, dx, dz), Blocks.DIRT_PATH.defaultBlockState(), 2 | 16);
        }
        BlockPos road = ground(level, heart, 0, 27), own = ground(level, heart, 0, 39), off = ground(level, heart, 16, 27);
        for (BlockPos g : new BlockPos[]{ road, own, off }) {
            level.setBlock(g, Blocks.GRASS_BLOCK.defaultBlockState(), 2 | 16);
            for (BlockPos p : BlockPos.betweenClosed(g.offset(-2, 4, -2), g.offset(2, 6, 2))) {
                level.setBlock(p, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, 2), 2 | 16);
            }
            for (int h = 1; h <= 5; h++) level.setBlock(g.above(h), Blocks.OAK_LOG.defaultBlockState(), 2 | 16);
        }
        com.jrpetty.mcassistant.entity.TownTrees.set(village, own.above(), false);
        int dx = road.getX() - v.centre().getX(), dz = road.getZ() - v.centre().getZ();
        helper.assertTrue(com.jrpetty.mcassistant.entity.Layouts.street(v, dx, dz), "the tree stands in the street");
        Eyesores.Walk w = Eyesores.walkNow(level, v);
        java.util.List<Eyesores.Spot> trees = w.spots.stream().filter(sp -> sp.kind() == Eyesores.Kind.TREE).toList();
        Kit.log("tdy20 trees in the way: " + trees);
        helper.assertTrue(trees.size() == 1 && trees.get(0).pos().equals(road.above(5)), "the one in the road, and no other: " + trees);
        // [raise466] And its own tree's crown, up on its trunk, is not leaves over the street to be trimmed: nobody can get up to it.
        helper.assertTrue(w.overhang.stream().noneMatch(p -> p.getX() == own.getX() && p.getZ() == own.getZ()), "nobody is sent to trim a crown from the road: " + w.overhang);
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t % 20 != 0) return;
            Tidy.tickForTests(level, v);
            if (t % 100 == 0) Eyesores.walkNow(level, v);
            long left = java.util.stream.IntStream.rangeClosed(1, 5).filter(h -> level.getBlockState(road.above(h)).is(net.minecraft.tags.BlockTags.LOGS)).count();
            if (left == 0) {
                int wood = com.jrpetty.mcassistant.entity.Market.stock(level, village, it -> it.is(net.minecraft.tags.ItemTags.LOGS));
                Kit.log("tdy20 felled by tick " + t + ", logs in the stores " + wood);
                helper.assertTrue(level.getBlockState(off.above(3)).is(net.minecraft.tags.BlockTags.LOGS), "the one off the street still stands");
                helper.assertTrue(level.getBlockState(own.above(3)).is(net.minecraft.tags.BlockTags.LOGS), "and the town's own");
                helper.assertTrue(!level.getBlockState(road.above(5).east()).is(net.minecraft.tags.BlockTags.LEAVES), "its crown came down with it");
                helper.assertTrue(wood >= 5, "its wood in the stores: " + wood);
                helper.succeed();
            } else if (t >= 3400) helper.fail("the tree still stands in the road, the hand at " + f.blockPosition().subtract(heart).toShortString());
        });
    }

    /**
     * [foot92] A building's ground dug away from under its footing long after the town's one mend: three days on from the last
     * round the footing is propped again, down to the ground, out of the stores' stone; not a day before.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "tdy07_footings_again")
    public static void tdy07_footings_again(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 9 + 2000);
        int x = 1666000;
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        f.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.HAUL);
        UUID village = f.ownerId();
        Villages.Village v = Villages.get(village);
        stores(level, heart, 2, new ItemStack(Items.COBBLESTONE, 64));
        BlockPos at = Kit.surface(level, x + 20, Z + 20);
        BuildGoal.stamp(level, "house", at, Direction.NORTH, 13, p -> p.part() == BuildGoal.Part.BLOCK
            ? (p.style() == Blueprints.Style.FLOOR ? Blocks.OAK_PLANKS : Blocks.COBBLESTONE).defaultBlockState() : null);
        Ledger.built(village, "house", at, Direction.NORTH);
        int minY = Integer.MAX_VALUE;
        List<BuildGoal.Placement> plan = BuildGoal.plan("house", at, Direction.NORTH, 13);
        for (BuildGoal.Placement p : plan) if (p.part() != BuildGoal.Part.CLEAR) minY = Math.min(minY, p.pos().getY());
        java.util.List<BlockPos> dug = new java.util.ArrayList<>();
        for (BuildGoal.Placement p : plan) {
            if (p.part() != BuildGoal.Part.BLOCK || p.pos().getY() != minY || dug.size() >= 6) continue;
            for (int d = 1; d <= 2; d++) {
                level.setBlockAndUpdate(p.pos().below(d), Blocks.AIR.defaultBlockState());
                dug.add(p.pos().below(d));
            }
        }
        helper.assertTrue(dug.size() == 6, "three of its footing's cells over nothing");
        Ledger.note(village, com.jrpetty.mcassistant.entity.BuildingMend.DONE, "mended long ago");
        Ledger.note(village, "buildings.mended.day", "8");                                   // yesterday
        for (int i = 0; i < 6; i++) com.jrpetty.mcassistant.entity.BuildingMend.tick(level, v);
        int open = 0;
        for (BlockPos p : dug) if (level.getBlockState(p).isAir()) open++;
        helper.assertTrue(open == 6, "not looked at again the day after: " + open + " open");
        int had = com.jrpetty.mcassistant.entity.Market.stock(level, village, s -> s.is(Items.COBBLESTONE));
        Ledger.note(village, "buildings.mended.day", "6");                                   // three days ago
        for (int i = 0; i < 6; i++) com.jrpetty.mcassistant.entity.BuildingMend.tick(level, v);
        open = 0;
        for (BlockPos p : dug) if (level.getBlockState(p).isAir()) open++;
        int left = com.jrpetty.mcassistant.entity.Market.stock(level, village, s -> s.is(Items.COBBLESTONE));
        Kit.log("tdy07 footings propped: " + open + " of 6 still open, cobble " + had + " -> " + left + ", last round on day "
            + Ledger.note(village, "buildings.mended.day"));
        helper.assertTrue(open == 0 && had - left == 6, "propped out of the stores' stone: " + open + " open, " + (had - left) + " paid");
        helper.assertTrue("9".equals(Ledger.note(village, "buildings.mended.day")), "the round's day noted");
        helper.succeed();
    }

    /**
     * tdy23: [pool477] A square by a lake: a pool level with its paving in one corner, one to three deep, right up to the wall; a beach beside it; a
     * strip sunk a block or two along another side. Filled, rubble under and earth over, and paved with the rest. A pond the player dug stays a pond.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "tdy23_the_pool_in_the_square")
    public static void tdy23_the_pool_in_the_square(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1500);
        int x = 3922000;
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        Villages.Village v = Villages.get(f.ownerId());
        Villages.ageForTests(v.id(), Villages.Age.STONE);
        BlockPos c = v.centre().below();                                         // the floor's own block, under the heart
        java.util.List<BlockPos> wet = new java.util.ArrayList<>(), sand = new java.util.ArrayList<>(), low = new java.util.ArrayList<>(), pond = new java.util.ArrayList<>();
        for (int dx = -12; dx <= -4; dx++) for (int dz = -12; dz <= -10; dz++) {
            int deep = dx <= -10 ? 3 : dx <= -7 ? 2 : 1;
            for (int d = deep - 1; d >= 0; d--) level.setBlock(c.offset(dx, -d, dz), Blocks.WATER.defaultBlockState(), 2 | 16);
            wet.add(c.offset(dx, 0, dz));
        }
        for (int dx = -3; dx <= -1; dx++) for (int dz = -12; dz <= -11; dz++) {
            level.setBlock(c.offset(dx, 0, dz), Blocks.SAND.defaultBlockState(), 2 | 16);
            sand.add(c.offset(dx, 0, dz));
        }
        for (int dz = 6; dz <= 12; dz++) {
            level.setBlock(c.offset(12, 0, dz), Blocks.AIR.defaultBlockState(), 2 | 16);
            if (dz > 9) level.setBlock(c.offset(12, -1, dz), Blocks.AIR.defaultBlockState(), 2 | 16);
            low.add(c.offset(12, 0, dz));
        }
        for (int dx = 10; dx <= 11; dx++) for (int dz = -12; dz <= -11; dz++) {
            BlockPos p = c.offset(dx, 0, dz);
            level.setBlock(p, Blocks.WATER.defaultBlockState(), 2 | 16);
            com.jrpetty.mcassistant.entity.PlayerBlocks.digForTests(level, p);
            pond.add(p);
        }
        stores(level, heart, 2, new ItemStack(Items.DIRT, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64),
            new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64));
        stores(level, heart, 5, new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64),
            new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64));
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        int laid = 0;
        for (int i = 0; i < 4; i++) laid += com.jrpetty.mcassistant.entity.Land.level(level, v, 8000, 2000);
        int still = 0, sunk = 0, kept = 0, paved = 0;
        for (BlockPos p : wet) if (!level.getFluidState(p).isEmpty() || !level.getBlockState(p).isSolid()) still++;
        for (BlockPos p : low) if (!level.getBlockState(p).isSolid()) sunk++;
        for (BlockPos p : pond) if (!level.getFluidState(p).isEmpty()) kept++;
        level.setDayTime(7000);                                                  // (of a morning the streets' slopes come first)
        for (int i = 0; i < 60; i++) com.jrpetty.mcassistant.entity.TownWork.pavingForTests(level, v);
        for (java.util.List<BlockPos> l : java.util.List.of(wet, sand, low)) for (BlockPos p : l) if (level.getBlockState(p).is(Blocks.COBBLESTONE)) paved++;
        int all = wet.size() + sand.size() + low.size();
        Kit.log("tdy23 " + laid + " blocks laid; " + still + " of " + wet.size() + " still wet, " + sunk + " of " + low.size() + " still sunk, " + kept
            + " of the player's pond kept; " + paved + " of " + all + " paved; sand on the floor " + level.getBlockState(sand.get(0)));
        helper.assertTrue(still == 0, "the pool filled: " + still + " of " + wet.size() + " still wet");
        helper.assertTrue(sunk == 0, "the sunk strip brought up: " + sunk);
        helper.assertTrue(kept == pond.size(), "the player's own pond left: " + kept);
        helper.assertTrue(paved >= all - 2, "and paved with the rest: " + paved + " of " + all);
        helper.succeed();
    }

    /**
     * tdy26: [floor487] A square whose one end lies a step low, paved and all, in a town with cobbles in its stores and not a spit of earth: brought up
     * level with the rest in cobbles there and then. It waited for earth, a spit for every cell, which was dug out again for the paving.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "tdy26_the_low_end_of_the_square")
    public static void tdy26_the_low_end_of_the_square(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1500);
        int x = 3942000;
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        Villages.Village v = Villages.get(f.ownerId());
        Villages.ageForTests(v.id(), Villages.Age.STONE);
        BlockPos c = v.centre().below();
        java.util.List<BlockPos> low = new java.util.ArrayList<>();
        for (int dx = -11; dx <= 11; dx++) for (int dz = 8; dz <= 11; dz++) {
            BlockPos p = c.offset(dx, 0, dz);
            if (!level.getBlockState(p.above()).isAir()) continue;
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            level.setBlock(p.below(), Blocks.COBBLESTONE.defaultBlockState(), 2 | 16);
            low.add(p);
        }
        stores(level, heart, 2, new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64),
            new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64));
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        int earth = com.jrpetty.mcassistant.entity.Market.stock(level, v.id(), s -> s.is(Items.DIRT));
        for (int i = 0; i < 4; i++) com.jrpetty.mcassistant.entity.Land.level(level, v, 8000, 2000);
        int up = 0;
        for (BlockPos p : low) if (level.getBlockState(p).is(Blocks.COBBLESTONE)) up++;
        Kit.log("tdy26 " + up + " of " + low.size() + " cells of the low end brought up in cobbles, with " + earth + " earth in the stores");
        helper.assertTrue(low.size() >= 60 && earth == 0, "a low end, and no earth: " + low.size() + ", " + earth);
        helper.assertTrue(up >= low.size() - 12, "level with the rest (but for the green beds, which want earth): " + up + " of " + low.size());
        helper.succeed();
    }

    /**
     * tdy28: [square487] Three hundred humps to take down at the north edge of the town and nine holes in its square: the square first. (The levelling went
     * over the town row by row from its far corner, and began there again each time the world was opened.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "tdy28_the_square_before_the_edge")
    public static void tdy28_the_square_before_the_edge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1500);
        int x = 3950000;
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        Villages.Village v = Villages.get(f.ownerId());
        Villages.ageForTests(v.id(), Villages.Age.STONE);
        BlockPos c = v.centre().below();
        java.util.List<BlockPos> humps = new java.util.ArrayList<>(), holes = new java.util.ArrayList<>();
        for (int dx = -22; dx <= 22; dx++) for (int dz = -22; dz <= -15; dz++) {
            BlockPos p = c.offset(dx, 1, dz);
            if (!level.getBlockState(p).isAir() || !level.getBlockState(p.below()).is(Blocks.GRASS_BLOCK)) continue;
            level.setBlock(p, Blocks.DIRT.defaultBlockState(), 2 | 16);
            humps.add(p);
        }
        for (int dx = 6; dx <= 8; dx++) for (int dz = 9; dz <= 11; dz++) {
            BlockPos p = c.offset(dx, 0, dz);
            if (!level.getBlockState(p.above()).isAir()) continue;
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            holes.add(p);
        }
        stores(level, heart, 2, new ItemStack(Items.DIRT, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64));
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        for (int i = 0; i < 4; i++) com.jrpetty.mcassistant.entity.Land.level(level, v, 220, 10);
        int up = 0, cut = 0;
        for (BlockPos p : holes) if (!level.getBlockState(p).isAir()) up++;
        for (int i = 0; i < 40; i++) com.jrpetty.mcassistant.entity.Land.level(level, v, 220, 10);
        for (BlockPos p : humps) if (level.getBlockState(p).isAir()) cut++;
        Kit.log("tdy28 after four passes " + up + " of " + holes.size() + " holes in the square filled; after forty more " + cut + " of " + humps.size() + " humps at the edge down");
        helper.assertTrue(holes.size() >= 6 && humps.size() >= 150, "holes and humps: " + holes.size() + ", " + humps.size());
        helper.assertTrue(up == holes.size(), "the square first: " + up + " of " + holes.size());
        helper.assertTrue(cut >= 60, "and then the edge: " + cut);
        helper.succeed();
    }

    /**
     * tdy29: [next488] Two towns side by side, and a field of the one's lying round the other's pen: the farmer leaves the pen's fence where it is. And a full
     * field does not widen over the next town's pen; with the pen gone, it does.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "tdy29_the_next_towns_fence")
    public static void tdy29_the_next_towns_fence(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1500);
        int x = 3954000;
        Kit.hold(level, x, Z, 160);
        Kit.prepare(level, x, Z, 160);
        BlockPos here = Kit.surface(level, x - 105, Z), there = Kit.surface(level, x + 105, Z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, here, 0.0F), o = VillageFolkSpawnerBlock.raise(level, there, 0.0F);
        helper.assertTrue(f != null && o != null && !f.ownerId().equals(o.ownerId()), "two towns");
        Villages.Village v = Villages.get(f.ownerId());
        BlockPos pen = Kit.surface(level, x + 20, Z).below();
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "pen", pen, Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        com.jrpetty.mcassistant.village.Ledger.built(o.ownerId(), "pen", pen, Direction.NORTH);
        java.util.List<BlockPos> rails = new java.util.ArrayList<>();
        for (BlockPos q : BlockPos.betweenClosed(pen.offset(-5, -1, -5), pen.offset(5, 3, 5))) {
            if (level.getBlockState(q).is(net.minecraft.tags.BlockTags.WOODEN_FENCES)) rails.add(q.immutable());
        }
        helper.assertTrue(rails.size() >= 12, "a pen with a fence to it: " + rails.size());
        for (BlockPos r : rails) for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos g = r.below().relative(d);
            if (!rails.contains(g.above())) level.setBlock(g, Blocks.FARMLAND.defaultBlockState(), 2 | 16);
        }
        com.jrpetty.mcassistant.entity.WorkZone field = com.jrpetty.mcassistant.entity.WorkZone.of(pen.offset(-9, 0, -9), pen.offset(9, 0, 9), 1);
        for (int i = 0; i < 6; i++) com.jrpetty.mcassistant.entity.FieldEdge.keep(level, v, f, field);
        int left = 0;
        for (BlockPos r : rails) if (level.getBlockState(r).is(net.minecraft.tags.BlockTags.WOODEN_FENCES)) left++;
        // A first square this side of it, full of furrows, twenty blocks short of the pen.
        BlockPos site = Kit.surface(level, x, Z);
        f.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.FARM);
        f.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(site, 4, com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH), "Farm");
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) level.setBlockAndUpdate(site.offset(dx, -1, dz), Blocks.FARMLAND.defaultBlockState());
        f.growTheFieldForTests();
        int beside = f.workZone().radius();
        com.jrpetty.mcassistant.village.Ledger.unbuilt(o.ownerId(), pen, "pen");
        f.growTheFieldForTests();
        int clear = f.workZone().radius();
        Kit.log("tdy29 " + left + " of the next town's " + rails.size() + " rails standing; the field " + (2 * beside + 1) + " across beside the pen, "
            + (2 * clear + 1) + " with it gone");
        helper.assertTrue(left == rails.size(), "the next town's fence left alone: " + left + " of " + rails.size());
        helper.assertTrue(beside == 4, "no field widened over the next town's pen: " + beside);
        helper.assertTrue(clear == 13, "the pen gone, it widens: " + clear);
        helper.succeed();
    }

    /**
     * tdy27: [pen487] A field that has grown up to the town's pen: its farmer takes up the old post of the field's own that stands among the furrows, and
     * leaves the pen's fence alone. (It was up and in the stores every minute, as fast as the menders put it back.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "tdy27_the_pens_own_fence")
    public static void tdy27_the_pens_own_fence(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1500);
        int x = 3946000;
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        Villages.Village v = Villages.get(f.ownerId());
        BlockPos pen = heart.offset(34, -1, 6);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "pen", pen, Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        com.jrpetty.mcassistant.village.Ledger.built(v.id(), "pen", pen, Direction.NORTH);
        java.util.List<BlockPos> rails = new java.util.ArrayList<>();
        for (BlockPos q : BlockPos.betweenClosed(pen.offset(-5, -1, -5), pen.offset(5, 3, 5))) {
            if (level.getBlockState(q).is(net.minecraft.tags.BlockTags.WOODEN_FENCES)) rails.add(q.immutable());
        }
        helper.assertTrue(rails.size() >= 12, "a pen with a fence to it: " + rails.size());
        // Furrows all round it, close up to the rails, and one old post of the field's own out among them.
        for (int dx = -9; dx <= 9; dx++) for (int dz = -9; dz <= 9; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) < 5) continue;
            BlockPos g = new BlockPos(pen.getX() + dx, heart.getY() - 1, pen.getZ() + dz);
            level.setBlock(g, Blocks.FARMLAND.defaultBlockState(), 2 | 16);
            level.setBlock(g.above(), Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        for (BlockPos r : rails) for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos g = r.below().relative(d);
            if (!rails.contains(g.above()) && com.jrpetty.mcassistant.entity.TownBlocks.buildingAt(level, v, g.above()) == null) {
                level.setBlock(g, Blocks.FARMLAND.defaultBlockState(), 2 | 16);
            }
        }
        BlockPos old = new BlockPos(pen.getX() + 8, heart.getY(), pen.getZ() + 8);
        level.setBlock(old.below(), Blocks.DIRT.defaultBlockState(), 2 | 16);
        level.setBlock(old, Blocks.OAK_FENCE.defaultBlockState(), 2 | 16);
        com.jrpetty.mcassistant.entity.WorkZone field = com.jrpetty.mcassistant.entity.WorkZone.of(
            new BlockPos(pen.getX() - 9, heart.getY() - 1, pen.getZ() - 9), new BlockPos(pen.getX() + 9, heart.getY() - 1, pen.getZ() + 9), 1);
        for (int i = 0; i < 6; i++) com.jrpetty.mcassistant.entity.FieldEdge.keep(level, v, f, field);
        int left = 0;
        for (BlockPos r : rails) if (level.getBlockState(r).is(net.minecraft.tags.BlockTags.WOODEN_FENCES)) left++;
        boolean up = !level.getBlockState(old).is(Blocks.OAK_FENCE);
        Kit.log("tdy27 " + left + " of the pen's " + rails.size() + " rails standing; the field's old post " + (up ? "taken up" : "still there"));
        helper.assertTrue(left == rails.size(), "the pen's fence left alone: " + left + " of " + rails.size());
        helper.assertTrue(up, "the field's own old post taken up");
        helper.succeed();
    }

    // ------------------------------------------------------------------ tdy24

    /** [square479] The square is paved before the streets out past it, as soon as there is stone for it. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "tdy24_the_square_first")
    public static void tdy24_the_square_first(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1500);
        int x = 3934000;
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        Villages.Village v = Villages.get(f.ownerId());
        Villages.ageForTests(v.id(), Villages.Age.STONE);
        stores(level, heart, 2, new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64),
            new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64));
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        level.setDayTime(7000);
        BlockPos c = v.centre().below();
        for (int i = 0; i < 8; i++) com.jrpetty.mcassistant.entity.TownWork.pavingForTests(level, v);
        int paved = 0;
        for (int dx = -12; dx <= 12; dx++) for (int dz = -12; dz <= 12; dz++) if (level.getBlockState(c.offset(dx, 0, dz)).is(Blocks.COBBLESTONE)) paved++;
        Kit.log("tdy24 " + paved + " of the square's cells paved after eight rounds; " + com.jrpetty.mcassistant.entity.CityStreets.squareForTests(level, v));
        helper.assertTrue(paved >= 120, "the square first: " + paved);
        helper.succeed();
    }

    // ------------------------------------------------------------------ tdy25

    /** [square479] And in a town with nothing left to spend on its works today: two hundred cobbles of a heap nobody buys, in the square, each owed for. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "tdy25_a_broke_towns_square")
    public static void tdy25_a_broke_towns_square(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1500);
        int x = 3938000;
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        Villages.Village v = Villages.get(f.ownerId());
        Villages.ageForTests(v.id(), Villages.Age.STONE);
        ItemStack[] heap = new ItemStack[24];
        java.util.Arrays.setAll(heap, i -> new ItemStack(Items.COBBLESTONE, 64));
        stores(level, heart, 2, heap);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        level.setDayTime(7000);
        try {
            com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(true);
            com.jrpetty.mcassistant.village.Ledger.addCoins(v.id(), 100);
            com.jrpetty.mcassistant.entity.MarketMaker.openForTests(level, v);
            com.jrpetty.mcassistant.village.Ledger.takeCoins(v.id(), com.jrpetty.mcassistant.village.Ledger.coins(v.id()));
            com.jrpetty.mcassistant.entity.TownBudget.roomForTests(v.id(), 0L);
            Villages.forgetStores(v.id());
            int had = com.jrpetty.mcassistant.entity.Market.stock(level, v.id(), i -> i.is(Items.COBBLESTONE));
            long owed = com.jrpetty.mcassistant.entity.Accounts.debts(v.id());
            BlockPos c = v.centre().below();
            String before = com.jrpetty.mcassistant.entity.CityStreets.squareForTests(level, v);
            try (com.jrpetty.mcassistant.entity.Accounts.Scope works = com.jrpetty.mcassistant.entity.Accounts.as(
                    com.jrpetty.mcassistant.entity.Accounts.Dept.WORKS, com.jrpetty.mcassistant.entity.Accounts.Purpose.WORK)) {
                for (int i = 0; i < 14; i++) com.jrpetty.mcassistant.entity.TownWork.pavingForTests(level, v);
            }
            int paved = 0;
            for (int dx = -12; dx <= 12; dx++) for (int dz = -12; dz <= 12; dz++) if (level.getBlockState(c.offset(dx, 0, dz)).is(Blocks.COBBLESTONE)) paved++;
            Villages.forgetStores(v.id());
            int used = had - com.jrpetty.mcassistant.entity.Market.stock(level, v.id(), i -> i.is(Items.COBBLESTONE));
            long owes = com.jrpetty.mcassistant.entity.Accounts.debts(v.id()) - owed;
            Kit.log("tdy25 " + before + " | " + paved + " of the square's cells paved, " + used + " of " + had + " cobbles, " + owes + "p owed for them; "
                + com.jrpetty.mcassistant.entity.CityStreets.squareForTests(level, v));
            helper.assertTrue(paved >= 150 && paved <= 200, "the square paved out of the heap: " + paved);
            helper.assertTrue(used == paved, "each cobble in the square: " + used + " for " + paved);
            helper.assertTrue(owes > 0, "and owed for: " + owes);
        } finally {
            com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(false);
            com.jrpetty.mcassistant.entity.TownBudget.roomForTests(v.id(), null);
        }
        helper.succeed();
    }

    /** tdy30: [branch492] An acacia that forks, standing on its own trunk on the town's square: its branch, with nothing under it, is no trunk hanging in the air. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "tdy30_the_branch_of_a_tree")
    public static void tdy30_the_branch_of_a_tree(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1500);
        int x = 3958000;
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        Villages.Village v = Villages.get(f.ownerId());
        java.util.List<BlockPos> tips = new java.util.ArrayList<>();
        for (int side : new int[] { -1, 1 }) {
            BlockPos foot = ground(level, heart, 11 * side, 10).above();
            BlockPos[] logs = { foot, foot.above(), foot.above(2), foot.above(3), foot.offset(1, 4, 0), foot.offset(2, 5, 0), foot.offset(-1, 2, 0), foot.offset(-2, 3, 0) };
            BlockPos[] crowns = { foot.offset(2, 5, 0), foot.offset(-2, 3, 0) };
            for (BlockPos c : crowns) {
                for (BlockPos p : BlockPos.betweenClosed(c.offset(-1, 0, -1), c.offset(1, 1, 1))) {
                    level.setBlock(p, Blocks.ACACIA_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, 1), 2 | 16);
                }
                tips.add(c);
            }
            for (BlockPos p : logs) level.setBlock(p, Blocks.ACACIA_LOG.defaultBlockState(), 2 | 16);
        }
        // And one cut off its foot, out on the same square: still found.
        BlockPos cut = ground(level, heart, 0, 11).above(4);
        for (BlockPos p : BlockPos.betweenClosed(cut.offset(-1, 1, -1), cut.offset(1, 2, 1))) {
            level.setBlock(p, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, 1), 2 | 16);
        }
        for (int h = 0; h < 2; h++) level.setBlock(cut.above(h), Blocks.OAK_LOG.defaultBlockState(), 2 | 16);
        TownLooks.measureNow(level, v);
        Eyesores.Walk w = Eyesores.last(v.id());
        int held = 0, hung = 0;
        for (Eyesores.Spot sp : w.spots) {
            if (sp.kind() != Eyesores.Kind.HALF_TREE) continue;
            Kit.log("tdy30 " + sp.kind() + " at " + sp.pos().toShortString() + " (" + sp.note() + ")");
            for (BlockPos t : tips) if (t.getX() == sp.pos().getX() && t.getZ() == sp.pos().getZ()) held++;
            if (sp.pos().getX() == cut.getX() && sp.pos().getZ() == cut.getZ()) hung++;
        }
        Kit.log("tdy30 of " + tips.size() + " branches " + held + " listed to come down; the cut tree " + hung + "; " + census(w));
        helper.assertTrue(held == 0, "a standing tree's branches are left on it: " + held);
        helper.assertTrue(hung == 1, "and a trunk with no foot is still found: " + hung);
        helper.succeed();
    }

    /** Spots of the square kept clear in the tests (the well and monuments, the heart). */
    private static final class TownPlanSquare {
        static boolean near(int dx, int dz) {
            return Math.abs(dx) <= 3 && Math.abs(dz) <= 3 || Math.abs(dx) <= 5 && Math.abs(Math.abs(dz) - 8) <= 5
                || Math.abs(dz) <= 5 && Math.abs(Math.abs(dx) - 8) <= 5;
        }
    }
}
