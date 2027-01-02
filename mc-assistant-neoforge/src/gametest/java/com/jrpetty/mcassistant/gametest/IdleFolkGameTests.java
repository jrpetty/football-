package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Stranded;
import com.jrpetty.mcassistant.entity.TownJobs;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * [idle417] Folk who stood about all day, and what had them at it.
 * <ul>
 * <li><b>if01</b>: one stopped past the edge of the land that is kept going: the ground round it woken within a few seconds.</li>
 * <li><b>if02</b>: one called to a job the stores have nothing for: let go within a minute, and nobody called to it again for a while;
 *     one whose job has its goods is left at it.</li>
 * <li><b>if03</b>: one called time and again to a job nothing ever comes of: let go too; one whose wall goes up block by block kept at it.</li>
 * <li><b>if04</b>: a golem keeper with no golem to see to lends a hand.</li>
 * </ul>
 * x 6,100,000, z 98000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class IdleFolkGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 98000;

    private static UUID town(GameTestHelper helper, ServerLevel level, int x, int n) {
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        VillageFolkEntity first = null;
        for (int i = 0; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x - 6 + (i % 7) * 2, Z - 2 + (i / 7) * 4), 0.0F);
            helper.assertTrue(f != null, "a folk");
            f.setJob(StationTask.HAUL);
            if (first == null) first = f;
        }
        UUID id = first.ownerId();
        Villages.ageForTests(id, Villages.Age.STONE);
        return id;
    }

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "if01_woken")
    public static void if01_woken(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 6100000;
        UUID id = town(helper, level, x, 3);
        VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(0);
        BlockPos out = new BlockPos(x + 320, level.getMinBuildHeight() + 4, Z);
        ChunkPos c = new ChunkPos(out);
        int[] before = { -1 };
        long[] since = { -1 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t == 20) {
                level.getChunkSource().addRegionTicket(TicketType.PORTAL, c, 0, out);        // there, but not going
                level.getChunk(c.x, c.z);
            }
            if (t == 40) {
                helper.assertTrue(!level.isPositionEntityTicking(out), "the ground out there stands still");
                before[0] = Stranded.wokenForTests();
                f.teleportTo(out.getX() + 0.5, Kit.surface(level, out.getX(), out.getZ()).getY(), out.getZ() + 0.5);
                since[0] = f.tickCount;
            }
            if (t < 60) return;
            if (f.tickCount - since[0] > 20) {
                Kit.log("[VT] if01 going again by tick " + t + ", " + (Stranded.wokenForTests() - before[0]) + " woken");
                helper.assertTrue(Stranded.wokenForTests() > before[0], "woken by the look for such");
                helper.succeed();
            } else if (t > 400) {
                helper.fail("still stood there after " + (t - 40) + " ticks: " + f.debugLine());
            }
        });
    }

    /** [map447] The map of the town's ground goes out past the last thing the town has built, and no further than it must. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if22_the_map_grows")
    public static void if22_the_map_grows(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 13486000;
        UUID id = town(helper, level, x, 4);
        BlockPos heart = Villages.get(id).centre();
        helper.runAfterDelay(20, () -> {
            com.jrpetty.mcassistant.entity.Reach.reset();
            int small = com.jrpetty.mcassistant.entity.Reach.of(level, id, heart).out();
            com.jrpetty.mcassistant.village.Ledger.built(id, "tavern", heart.offset(204, 0, -60), net.minecraft.core.Direction.NORTH);
            com.jrpetty.mcassistant.entity.Reach.reset();
            com.jrpetty.mcassistant.entity.Reach now = com.jrpetty.mcassistant.entity.Reach.of(level, id, heart);
            Kit.log("[VT] if22 the map goes out " + small + " blocks, and with a tavern 204 off " + now.out());
            helper.assertTrue(small <= 200, "a small town's map: " + small);
            helper.assertTrue(now.out() >= 230 && now.covers(heart.getX() + 204, heart.getZ() - 60), "out past its tavern: " + now.out());
            helper.succeed();
        });
    }

    /** [way448] No house of the town's is furnished with a thing in the one way through a room, and one that stands there already is shifted, with all in it. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if24_a_way_to_the_beds")
    public static void if24_a_way_to_the_beds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 13494000;
        UUID id = town(helper, level, x, 4);
        Villages.Village v = Villages.get(id);
        BlockPos heart = v.centre();
        com.jrpetty.mcassistant.entity.ClearFloor.resetForTests();
        java.util.List<String> bad = new java.util.ArrayList<>();
        int shifted = 0, looked = 0, i = 0;
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        try {
            for (String house : new String[]{ "house", "house2", "villa", "manor" }) {
                for (net.minecraft.core.Direction d : new net.minecraft.core.Direction[]{ net.minecraft.core.Direction.NORTH, net.minecraft.core.Direction.EAST }) {
                    BlockPos on = Kit.surface(level, heart.getX() - 60 + 24 * (i % 4), heart.getZ() + 36 + 26 * (i / 4));
                    i++;
                    com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, house, on, d, 13,
                        com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
                    com.jrpetty.mcassistant.village.Ledger.built(id, house, on, d);
                    com.jrpetty.mcassistant.village.Ledger.Building b = null;
                    for (com.jrpetty.mcassistant.village.Ledger.Building o : com.jrpetty.mcassistant.village.Ledger.buildings(id)) if (o.anchor().equals(on)) b = o;
                    helper.assertTrue(b != null, "a " + house + " of the town's");
                    for (int tier = 1; tier <= 3; tier++) {
                        for (String s : com.jrpetty.mcassistant.entity.ClearFloor.shutForTests(level, id, b, tier)) bad.add(house + " " + d + " age " + tier + ": " + s);
                    }
                    java.util.List<BlockPos> gaps = com.jrpetty.mcassistant.entity.ClearFloor.gapsForTests(level, id, b);
                    if (gaps.isEmpty()) continue;
                    looked++;
                    BlockPos gap = gaps.get(gaps.size() - 1);
                    level.setBlock(gap, net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState(), 3);
                    ((net.minecraft.world.Container) level.getBlockEntity(gap)).setItem(4, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 7));
                    com.jrpetty.mcassistant.entity.ClearFloor.lookForTests(level, v, b);
                    BlockPos now = null;
                    for (BlockPos q : BlockPos.betweenClosed(on.offset(-9, 0, -9), on.offset(9, 9, 9))) {
                        if (level.getBlockEntity(q) instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity box
                            && box.getItem(4).is(net.minecraft.world.item.Items.BREAD) && box.getItem(4).getCount() == 7) now = q.immutable();
                    }
                    helper.assertTrue(now != null, house + " " + d + ": the barrel and its seven loaves are still in the house");
                    if (!now.equals(gap)) shifted++;
                    Kit.log("[VT] if24 " + house + " " + d + ": " + gaps.size() + " gaps; the barrel at " + gap.subtract(on).toShortString() + " -> " + now.subtract(on).toShortString());
                }
            }
        } finally {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        }
        Kit.log("[VT] if24 planned in the way: " + bad + "; shifted " + shifted + " of " + looked);
        helper.assertTrue(bad.isEmpty(), "nothing planned in the one way through a room: " + bad);
        helper.assertTrue(looked > 0 && shifted * 2 >= looked, "things in the way shifted: " + shifted + " of " + looked);
        helper.succeed();
    }

    /** [crate453] A hauler's crate is no brick: nothing that keeps something of its own is built with; and one laid in the storehouse's way in is taken up, goods and all. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if33_crates_are_no_bricks")
    public static void if33_crates_are_no_bricks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 13530000, 4);
        Villages.Village v = Villages.get(id);
        java.util.List<String> ours = new java.util.ArrayList<>(), bad = new java.util.ArrayList<>();
        for (net.minecraft.world.item.Item it : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
            if (!(it instanceof net.minecraft.world.item.BlockItem bi) || !com.jrpetty.mcassistant.entity.goal.BuildGoal.isBuildingBlock(it.getDefaultInstance())) continue;
            String name = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it).toString();
            if (bi.getBlock() instanceof net.minecraft.world.level.block.EntityBlock || it.getDefaultMaxStackSize() < 2) bad.add(name);
            if (name.startsWith("mc_assistant:")) ours.add(name);
        }
        Kit.log("[VT] if33 of the mod's own, built with: " + ours + "; of what keeps something: " + bad);
        helper.assertTrue(bad.isEmpty(), "nothing that keeps something of its own is built with: " + bad);
        helper.assertTrue(ours.equals(List.of("mc_assistant:thatch")), "of the mod's own only thatch: " + ours);
        BlockPos on = Kit.surface(level, v.centre().getX() + 30, v.centre().getZ() + 30);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "storage", on, net.minecraft.core.Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        com.jrpetty.mcassistant.village.Ledger.built(id, "storage", on, net.minecraft.core.Direction.NORTH);
        com.jrpetty.mcassistant.village.Ledger.Building b = null;
        for (com.jrpetty.mcassistant.village.Ledger.Building o : com.jrpetty.mcassistant.village.Ledger.buildings(id)) if (o.anchor().equals(on)) b = o;
        helper.assertTrue(b != null, "a storehouse of the town's");
        BlockPos door = null;
        for (BlockPos q : BlockPos.betweenClosed(on.offset(-4, 0, -4), on.offset(4, 0, 4))) {
            if (level.getBlockState(q).getBlock() instanceof net.minecraft.world.level.block.DoorBlock) door = q.immutable();
        }
        helper.assertTrue(door != null, "its door");
        net.minecraft.core.Direction in = level.getBlockState(door).getValue(net.minecraft.world.level.block.DoorBlock.FACING);
        BlockPos at = level.getBlockState(door.relative(in)).isAir() && door.relative(in).distSqr(on) < door.distSqr(on) ? door.relative(in) : door.relative(in.getOpposite());
        level.setBlock(at, com.jrpetty.mcassistant.item.WorkItems.SHIPPING_CRATE.get().defaultBlockState(), 3);
        ((net.minecraft.world.Container) level.getBlockEntity(at)).setItem(2, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 5));
        int bread = com.jrpetty.mcassistant.entity.Market.stockOfForTests(level, id, net.minecraft.world.item.Items.BREAD);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        try {
            com.jrpetty.mcassistant.entity.ClearFloor.cratesForTests(level, v, b);
        } finally {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        }
        int after = com.jrpetty.mcassistant.entity.Market.stockOfForTests(level, id, net.minecraft.world.item.Items.BREAD);
        Kit.log("[VT] if33 the crate at " + at.subtract(on).toShortString() + " behind the door at " + door.subtract(on).toShortString() + ": now "
            + level.getBlockState(at) + "; loaves in the stores " + bread + " -> " + after);
        helper.assertTrue(level.getBlockState(at).isAir(), "taken up");
        helper.assertTrue(after - bread == 5, "and the loaves in it put away: " + bread + " -> " + after);
        // [crate459] And in a home, where one stood inside the front door and nobody could walk in: by the town's own round of them.
        BlockPos home = Kit.surface(level, v.centre().getX() - 30, v.centre().getZ() + 30);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", home, net.minecraft.core.Direction.SOUTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        com.jrpetty.mcassistant.village.Ledger.built(id, "house", home, net.minecraft.core.Direction.SOUTH);
        com.jrpetty.mcassistant.entity.Homes.tickForTests(level, v);
        BlockPos front = null;
        for (BlockPos q : BlockPos.betweenClosed(home.offset(-5, 0, -5), home.offset(5, 1, 5))) {
            if (level.getBlockState(q).getBlock() instanceof net.minecraft.world.level.block.DoorBlock && level.getBlockState(q.above()).getBlock() instanceof net.minecraft.world.level.block.DoorBlock) front = q.immutable();
        }
        helper.assertTrue(front != null, "the house's door");
        BlockPos inside = null;
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            if (level.getBlockState(front.relative(d)).isAir() && front.relative(d).distSqr(home) < front.distSqr(home)) inside = front.relative(d);
        }
        helper.assertTrue(inside != null, "a floor inside the door");
        level.setBlock(inside, com.jrpetty.mcassistant.item.WorkItems.SHIPPING_CRATE.get().defaultBlockState(), 3);
        com.jrpetty.mcassistant.entity.ClearFloor.resetForTests();
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        int rounds = 0;
        try {
            for (; rounds < 12 && !level.getBlockState(inside).isAir(); rounds++) com.jrpetty.mcassistant.entity.ClearFloor.tickForTests(level, v);
        } finally {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        }
        Kit.log("[VT] if33 the crate inside the front door of a home: " + level.getBlockState(inside).getBlock().getName().getString() + " after " + rounds + " looks");
        helper.assertTrue(level.getBlockState(inside).isAir(), "taken up out of a home too");
        helper.succeed();
    }

    /** [rubble453] A grand terrace given up half way across a house that is lived in: its walls out of the rooms, the house as it was. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if34_given_up_walls")
    public static void if34_given_up_walls_out_of_the_house(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 13534000, 6);
        Villages.Village v = Villages.get(id);
        BlockPos home = Kit.surface(level, v.centre().getX() + 28, v.centre().getZ() + 24), row = home.offset(0, 0, 5);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", home, net.minecraft.core.Direction.SOUTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        com.jrpetty.mcassistant.village.Ledger.built(id, "house", home, net.minecraft.core.Direction.SOUTH);
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> drawn = new java.util.HashMap<>();
        for (var p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("house", home, net.minecraft.core.Direction.SOUTH, 13)) {
            if (p.part() != com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.CLEAR) drawn.put(p.pos(), level.getBlockState(p.pos()));
        }
        com.jrpetty.mcassistant.entity.TerraceRows.recordSteps(id, row, new int[]{ 0, 2, 0 });
        java.util.Set<BlockPos> walls = new java.util.HashSet<>();
        for (var p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("terrace3", row, net.minecraft.core.Direction.SOUTH, 13)) {
            if (p.part() != com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.BLOCK || p.pos().getY() < row.getY() || p.pos().getY() > row.getY() + 5) continue;
            if (drawn.containsKey(p.pos())) continue;
            level.setBlock(p.pos(), net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState(), 2);
            walls.add(p.pos());
        }
        int inside = 0;
        int[] box = com.jrpetty.mcassistant.entity.goal.BuildGoal.box("house", home, net.minecraft.core.Direction.SOUTH, false);
        for (BlockPos p : walls) if (p.getX() > box[0] && p.getX() < box[1] && p.getZ() > box[2] && p.getZ() < box[3]) inside++;
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        int before = com.jrpetty.mcassistant.entity.Market.stockOfForTests(level, id, net.minecraft.world.item.Items.COBBLESTONE), down = 0;
        try {
            for (int i = 0; i < 80; i++) {
                int n = com.jrpetty.mcassistant.entity.Restore.clearForTests(level, v, 64);
                down += n;
                if (n == 0 && i > 2) break;
            }
        } finally {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        }
        int left = 0, hurt = 0;
        for (BlockPos p : walls) if (level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.COBBLESTONE)) left++;
        for (var e : drawn.entrySet()) if (!level.getBlockState(e.getKey()).is(e.getValue().getBlock())) hurt++;
        int got = com.jrpetty.mcassistant.entity.Market.stockOfForTests(level, id, net.minecraft.world.item.Items.COBBLESTONE) - before;
        Kit.log("[VT] if34 " + walls.size() + " laid of the row, " + inside + " of them in the house; " + down + " taken down, " + left + " left, " + got
            + " cobblestone to the stores; " + hurt + " of the house's own blocks gone");
        helper.assertTrue(inside >= 10, "the row's walls stood in the rooms: " + inside);
        helper.assertTrue(left == 0, "all of it taken down: " + left + " left of " + walls.size());
        helper.assertTrue(hurt == 0, "the house as it was: " + hurt + " of its own blocks gone");
        helper.assertTrue(got > 0, "and the stone kept: " + got);
        helper.succeed();
    }

    /** [square479] Given-up buildings in a big town: what stands on the square comes down first, and with hands enough each takes one, or a side of the last. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if62_shells_down")
    public static void if62_shells_down(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6364000, 6);
        Villages.Village v = Villages.get(id);
        net.minecraft.core.Direction south = net.minecraft.core.Direction.SOUTH;
        BlockPos out = Kit.surface(level, v.centre().getX() + 30, v.centre().getZ() + 26), on = Kit.surface(level, v.centre().getX() + 6, v.centre().getZ() + 6);
        java.util.Map<BlockPos, java.util.Set<BlockPos>> walls = new java.util.HashMap<>();
        com.jrpetty.mcassistant.entity.Restore.standDownForTests(false);
        long now = level.getGameTime();
        for (BlockPos at : new BlockPos[]{ out, on }) {
            java.util.Set<BlockPos> w = new java.util.HashSet<>();
            for (var p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("house", at, south, 13)) {
                if (p.part() != com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.BLOCK || p.pos().getY() < at.getY() || p.pos().getY() > at.getY() + 3) continue;
                level.setBlock(p.pos(), net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState(), 2);
                w.add(p.pos());
            }
            walls.put(at, w);
            com.jrpetty.mcassistant.entity.Restore.abandoned(id, new com.jrpetty.mcassistant.village.Ledger.Building("house", at, south), now++);      // (the far one given up first)
        }
        java.util.function.ToIntFunction<BlockPos> left = at -> {
            int n = 0;
            for (BlockPos p : walls.get(at)) if (level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.COBBLESTONE)) n++;
            return n;
        };
        int outAll = left.applyAsInt(out), onAll = left.applyAsInt(on);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        try {
            int one = com.jrpetty.mcassistant.entity.Restore.clearForTests(level, v, 10);
            int outOne = left.applyAsInt(out), onOne = left.applyAsInt(on);
            com.jrpetty.mcassistant.entity.Restore.handsForTests = 3;
            int three = com.jrpetty.mcassistant.entity.Restore.clearForTests(level, v, 10);
            for (int i = 0; i < 60; i++) if (com.jrpetty.mcassistant.entity.Restore.clearForTests(level, v, 64) == 0 && i > 3) break;
            Kit.log("[VT] if62 one hand: " + one + " down, the square's " + onAll + " to " + onOne + ", the other's " + outAll + " to " + outOne
                + "; three hands: " + three + " down in one go; at the end " + left.applyAsInt(on) + " and " + left.applyAsInt(out) + " left");
            helper.assertTrue(one == 10 && onOne == onAll - 10 && outOne == outAll, "the square's first");
            helper.assertTrue(three == 30, "three hands, three shares: " + three);
            helper.assertTrue(left.applyAsInt(on) == 0 && left.applyAsInt(out) == 0, "both right down");
        } finally {
            com.jrpetty.mcassistant.entity.Restore.handsForTests = 0;
            com.jrpetty.mcassistant.entity.Restore.standDownForTests(true);
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        }
        helper.succeed();
    }

    /** [seed449] No seed is carried out to a farmer with a field's worth in its pack, only to one with none; and what its chest is full of goes in the composter. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if25_seed_in_circles")
    public static void if25_seed_in_circles(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 13498000, 4);
        Villages.Village v = Villages.get(id);
        net.minecraft.world.item.Item seed = net.minecraft.world.item.Items.WHEAT_SEEDS;
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(seed, 64));
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(seed, 64));
        VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(0);
        f.setJob(StationTask.FARM);
        BlockPos at = Kit.surface(level, v.centre().getX() + 24, v.centre().getZ() + 24);
        level.setBlock(at, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 3);
        level.setBlock(at.east(), net.minecraft.world.level.block.Blocks.COMPOSTER.defaultBlockState(), 3);
        net.minecraft.world.Container chest = (net.minecraft.world.Container) level.getBlockEntity(at);
        f.chestForTests(at);
        f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 2.5, 0.0F, 0.0F);
        f.removeMatching(s -> true, 9999);
        f.insertItem(new net.minecraft.world.item.ItemStack(seed, 16));
        Villages.forgetStock();
        int none = com.jrpetty.mcassistant.entity.WorkStock.sentForTests(level, v, f);
        f.removeMatching(s -> s.is(seed), 9999);
        int some = com.jrpetty.mcassistant.entity.WorkStock.sentForTests(level, v, f);
        Kit.log("[VT] if25 sent to a farmer with sixteen in its pack: " + none + "; with none: " + some);
        helper.assertTrue(none == 0, "none sent to one that has its seed: " + none);
        helper.assertTrue(some == 16, "sixteen sent to one that has none: " + some);
        for (int i = 0; i < 3; i++) chest.setItem(i, new net.minecraft.world.item.ItemStack(seed, 64));
        for (int i = 0; i < 60; i++) {
            com.jrpetty.mcassistant.entity.Fields.compostForTests(level, v, f);
            // (A full composter is a second turning to bone meal: all of this is in one tick, so it is turned here.)
            net.minecraft.world.level.block.state.BlockState st = level.getBlockState(at.east());
            if (st.getValue(net.minecraft.world.level.block.ComposterBlock.LEVEL) == 7) {
                level.setBlock(at.east(), st.setValue(net.minecraft.world.level.block.ComposterBlock.LEVEL, 8), 3);
            }
        }
        int left = chest.countItem(seed), meal = f.countCarried(s -> s.is(net.minecraft.world.item.Items.BONE_MEAL));
        Kit.log("[VT] if25 a chest of 192 seeds composted: " + left + " left, " + meal + " bone meal");
        helper.assertTrue(left == 48 && meal >= 4, "the seed past a field's worth composted: " + left + " left, " + meal + " bone meal");
        helper.succeed();
    }

    /** [edge449] A house a hundred and thirty blocks from the heart is as much the town's as one on the square: on a guard's beat, a monster at its
     *  door the watch's, a fire there the brigade's, what is dropped there swept up; and the open country between the two is nobody's. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if26_the_far_houses")
    public static void if26_the_far_houses(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 13502000, far = x + 130;
        UUID id = town(helper, level, x, 7);
        Kit.hold(level, far, Z, 32);
        Kit.prepare(level, far, Z, 32);
        Villages.Village v = Villages.get(id);
        for (int i = 0; i < 6; i++) ((VillageFolkEntity) Villages.folkOf(id).get(i)).setJob(StationTask.GUARD);
        BlockPos home = Kit.surface(level, far, Z), out = Kit.surface(level, x + 92, Z);
        helper.assertTrue(com.jrpetty.mcassistant.entity.TownSpread.edge(id) == Villages.townReach(id), "nothing built out there yet: " + com.jrpetty.mcassistant.entity.TownSpread.edge(id));
        helper.assertTrue(!com.jrpetty.mcassistant.entity.TownSpread.in(v, home, 0), "nor is it the town's");
        com.jrpetty.mcassistant.village.Ledger.built(id, "house", home, net.minecraft.core.Direction.NORTH);
        com.jrpetty.mcassistant.village.Ledger.built(id, "house", Kit.surface(level, far, Z + 22), net.minecraft.core.Direction.NORTH);
        helper.assertTrue(com.jrpetty.mcassistant.entity.TownSpread.in(v, home, 0) && !com.jrpetty.mcassistant.entity.TownSpread.in(v, out, 0), "the house's ground the town's, the open country on the way not");
        com.jrpetty.mcassistant.entity.Patrols.resetForTests();
        List<List<BlockPos>> beats = com.jrpetty.mcassistant.entity.Patrols.beatsForTests(level, id);
        long there = beats.stream().filter(b -> b.stream().anyMatch(p -> p.getX() > x + 110)).count(), mixed = beats.stream()
            .filter(b -> b.stream().anyMatch(p -> p.getX() > x + 110) && b.stream().anyMatch(p -> p.getX() < x + 60)).count();
        Kit.log("[VT] if26 " + beats.size() + " beats, " + there + " out at the far houses, " + mixed + " that go to both");
        helper.assertTrue(there >= 1 && mixed == 0 && beats.size() > there, "a beat of its own for the far houses: " + there + " of " + beats.size());
        net.minecraft.world.entity.monster.Zombie z = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        z.moveTo(far + 9.5, home.getY(), Z + 0.5, 0.0F, 0.0F);
        z.setNoAi(true);
        level.addFreshEntity(z);
        helper.assertTrue(com.jrpetty.mcassistant.entity.WatchClears.aboutForTests(level, id).contains(z), "the monster at that door is the watch's");
        BlockPos fire = home.offset(-9, 0, 0);
        level.setBlock(fire.below(), net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState(), 3);
        helper.assertTrue(com.jrpetty.mcassistant.entity.FireBrigade.oursForTests(level, id, fire), "a fire by it is the brigade's");
        net.minecraft.world.entity.item.ItemEntity e = new net.minecraft.world.entity.item.ItemEntity(level, far - 11.5, home.getY(), Z + 3.5,
            new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BONE, 2));
        level.addFreshEntity(e);
        for (int i = 0; i < 2400; i++) e.tick();
        helper.assertTrue(com.jrpetty.mcassistant.entity.Sweepers.mayTakeForTests(level, id, e), "what is dropped there is swept up");
        z.discard();
        e.discard();
        helper.succeed();
    }

    /** [fuel450] Winter, timber to spare and no charcoal: a smelter with no ore burns some for the town's stoves; not in summer, nor of the builders' logs. */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "if29_charcoal_for_the_stoves")
    public static void if29_charcoal_for_the_stoves(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        UUID id = town(helper, level, 13514000, 3);
        Villages.Village v = Villages.get(id);
        Villages.ageForTests(id, Villages.Age.STONE);
        // Coal enough for everything else the town wants it for.
        for (int i = 0; i < 4; i++) com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COAL, 64));
        try {
            com.jrpetty.mcassistant.entity.Housekeeping.seasonForTests(com.jrpetty.mcassistant.entity.Seasons.Season.WINTER);
            Villages.forgetStock();
            boolean few = com.jrpetty.mcassistant.entity.Fuel.hearthsWant(level, id);
            for (int i = 0; i < 10; i++) com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG, 64));
            Villages.forgetStock();
            boolean plenty = com.jrpetty.mcassistant.entity.Fuel.hearthsWant(level, id);
            com.jrpetty.mcassistant.entity.Housekeeping.seasonForTests(com.jrpetty.mcassistant.entity.Seasons.Season.SUMMER);
            boolean summer = com.jrpetty.mcassistant.entity.Fuel.hearthsWant(level, id);
            com.jrpetty.mcassistant.entity.Housekeeping.seasonForTests(com.jrpetty.mcassistant.entity.Seasons.Season.WINTER);
            VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(0);
            f.setJob(StationTask.SMELT);
            boolean burns = f.burnCharcoal();
            com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CHARCOAL, 16));
            Villages.forgetStock();
            boolean enough = com.jrpetty.mcassistant.entity.Fuel.hearthsWant(level, id);
            Kit.log("[VT] if29 no logs " + few + ", logs " + plenty + ", summer " + summer + ", the smelter burns some " + burns + ", with enough in " + enough + "; " + f.debugLine());
            helper.assertTrue(!few && plenty && !summer && !enough, "when it is wanted: " + few + " " + plenty + " " + summer + " " + enough);
            helper.assertTrue(burns, "and a smelter sees to it");
        } finally {
            com.jrpetty.mcassistant.entity.Housekeeping.seasonForTests(null);
        }
        helper.succeed();
    }

    /** [well450] A well its people asked for stands full to the brim, one dug before is topped up, and a folk sent across it walks round. */
    @GameTest(template = EMPTY, timeoutTicks = 500, batch = "if31_a_well_to_the_brim")
    public static void if31_a_well_to_the_brim(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 13522000;
        UUID id = town(helper, level, x, 3);
        Villages.Village v = Villages.get(id);
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WATER_BUCKET));
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WATER_BUCKET));
        BlockPos mid = Kit.surface(level, x + 20, Z + 20);
        helper.assertTrue(com.jrpetty.mcassistant.entity.Petitions.wellAtForTests(level, v, mid), "the well is built");
        helper.assertTrue(level.getFluidState(mid).isSource() && !level.getBlockState(mid.below()).isAir(), "its water to the brim, the ground under it whole");
        VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(0);
        f.moveTo(mid.getX() - 4.5, mid.getY(), mid.getZ() + 0.5, 0.0F, 0.0F);
        f.walkTo(mid.east(5), 0.8);
        int[] t = { 0 };
        boolean[] in = { false };
        helper.onEachTick(() -> {
            t[0]++;
            if (f.isInWater()) in[0] = true;
            if (t[0] % 40 == 0 && f.blockPosition().distSqr(mid.east(5)) > 6) f.walkTo(mid.east(5), 0.8);
            if (f.blockPosition().distSqr(mid.east(5)) <= 6 || t[0] == 400) {
                Kit.log("[VT] if31 over after " + t[0] + " ticks, at " + f.blockPosition().subtract(mid).toShortString() + " from the well, in the water: " + in[0]);
                helper.assertTrue(!in[0] && f.blockPosition().distSqr(mid.east(5)) <= 6, "round the well, and not into it: " + in[0] + " " + f.blockPosition().subtract(mid).toShortString());
                helper.succeed();
            }
        });
    }

    /** [worn450] Two houses out past the streets: a path in from the first, the second's running into it, worn only where feet go. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if30_a_path_worn_home")
    public static void if30_a_path_worn_home(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 13518000;
        UUID id = town(helper, level, x, 3);
        Villages.Village v = Villages.get(id);
        Kit.hold(level, x + 50, Z + 20, 96);
        Kit.prepare(level, x + 50, Z + 20, 96);
        com.jrpetty.mcassistant.entity.Reach.reset();
        com.jrpetty.mcassistant.entity.Trodden.resetForTests();
        int reach = Villages.townReach(id);
        BlockPos a = Kit.surface(level, x + reach + 30, Z + 50), b = Kit.surface(level, x + reach + 42, Z + 62);
        com.jrpetty.mcassistant.village.Ledger.built(id, "house", a, net.minecraft.core.Direction.NORTH);
        List<int[]> one = com.jrpetty.mcassistant.entity.Trodden.planForTests(level, v, 3);
        com.jrpetty.mcassistant.village.Ledger.built(id, "house", b, net.minecraft.core.Direction.NORTH);
        List<int[]> two = com.jrpetty.mcassistant.entity.Trodden.planForTests(level, v, 3);
        helper.assertTrue(one.size() >= 15, "a way in from the first: " + one.size());
        helper.assertTrue(two.size() > one.size() && two.size() - one.size() <= 45, "the second's joins it: " + one.size() + " then " + two.size());
        int nearest = one.stream().mapToInt(c -> Math.max(Math.abs(c[0] - a.getX()), Math.abs(c[1] - a.getZ()))).min().orElse(99);
        int in = one.stream().mapToInt(c -> c[0] - x).min().orElse(999);
        // A flat stone somebody set down in the way, and a walk ten blocks off it.
        int[] mid = one.get(one.size() / 2);
        BlockPos stone = Kit.surface(level, mid[0], mid[1]).below();
        com.jrpetty.mcassistant.entity.PlayerBlocks.markForTests(level, stone, true);
        for (int k = 0; k < 20; k++) com.jrpetty.mcassistant.entity.Trodden.wearForTests(level, id, Kit.surface(level, x + reach + 60, Z - 30));
        long before = two.stream().filter(c -> level.getBlockState(Kit.surface(level, c[0], c[1]).below()).is(net.minecraft.world.level.block.Blocks.DIRT_PATH)).count();
        for (int[] c : two) com.jrpetty.mcassistant.entity.Trodden.wearForTests(level, id, Kit.surface(level, c[0], c[1]));
        for (int[] c : two) com.jrpetty.mcassistant.entity.Trodden.wearForTests(level, id, Kit.surface(level, c[0], c[1]));
        long after = two.stream().filter(c -> level.getBlockState(Kit.surface(level, c[0], c[1]).below()).is(net.minecraft.world.level.block.Blocks.DIRT_PATH)).count();
        boolean kept = !level.getBlockState(stone).is(net.minecraft.world.level.block.Blocks.DIRT_PATH);
        com.jrpetty.mcassistant.entity.PlayerBlocks.markForTests(level, stone, false);
        // The same paths after a restart, out of the town's own book.
        com.jrpetty.mcassistant.entity.Trodden.resetForTests();
        int again = com.jrpetty.mcassistant.entity.Trodden.planForTests(level, v, 3).size();
        Kit.log("[VT] if30 " + one.size() + " blocks, then " + two.size() + " with the second; starts " + nearest + " from the house, comes in to " + in + " (streets to " + reach
            + "); worn " + before + " -> " + after + ", player's kept " + kept + "; after a restart " + again);
        helper.assertTrue(nearest <= 12 && in <= reach + 1, "from the house to the streets: " + nearest + ", " + in);
        helper.assertTrue(before == 0 && after >= two.size() * 3 / 4, "worn where they walk, and nowhere else: " + before + ", " + after + " of " + two.size());
        helper.assertTrue(kept, "a player's own block is left alone");
        helper.assertTrue(again == two.size(), "the same paths after a restart: " + again);
        helper.succeed();
    }

    /** [bees450] A beekeeper with no hive finds a wild nest in a garden tree, and one a hundred and fifty blocks out; a nest a player hung is the
     *  player's, and one it could not take is left alone while there is another to go to. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if28_wild_bees")
    public static void if28_wild_bees(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 13510000;
        UUID id = town(helper, level, x, 3);
        Villages.Village v = Villages.get(id);
        Kit.hold(level, x + 48, Z, 48);
        Kit.prepare(level, x + 48, Z, 48);
        Kit.hold(level, x + 150, Z, 16);
        Kit.prepare(level, x + 150, Z, 16);
        com.jrpetty.mcassistant.entity.Reach.reset();
        com.jrpetty.mcassistant.entity.Apiary.resetForTests();
        VillageFolkEntity k = (VillageFolkEntity) Villages.folkOf(id).get(0);
        k.setJob(StationTask.BEEKEEP);
        BlockPos players = nestOn(level, x + 24, Z + 6), garden = nestOn(level, x + 58, Z + 4), far = nestOn(level, x + 150, Z);
        com.jrpetty.mcassistant.entity.PlayerBlocks.markForTests(level, players, true);
        com.jrpetty.mcassistant.village.Ledger.built(id, "house", Kit.surface(level, x + 60, Z), net.minecraft.core.Direction.NORTH);
        com.jrpetty.mcassistant.entity.Apiary.INSTANT = true;
        try {
            BlockPos first = nextNest(level, v, k);
            for (int i = 0; i < 4 && com.jrpetty.mcassistant.entity.Apiary.errandForTests(k) != null; i++) com.jrpetty.mcassistant.entity.Apiary.errandStepForTests(k, level);
            boolean stands = level.getBlockState(garden).is(net.minecraft.world.level.block.Blocks.BEE_NEST);   // no shears in this town, and no bottle
            BlockPos second = nextNest(level, v, k);
            Kit.log("[VT] if28 first " + first + " (garden " + garden + "), still there " + stands + ", then " + second + " (far " + far + ")");
            helper.assertTrue(garden.equals(first), "the garden's nest first, never the player's: " + first);
            helper.assertTrue(stands, "nothing to take it with, so it stands");
            helper.assertTrue(far.equals(second), "then the far one, not the same again: " + second);
        } finally {
            com.jrpetty.mcassistant.entity.PlayerBlocks.markForTests(level, players, false);
            com.jrpetty.mcassistant.entity.Apiary.resetForTests();
        }
        helper.succeed();
    }

    /** [bees451] The same by its own legs and of its own accord: from home to the nest first thing, not walked back at the first step, and its bees set down in its meadow. */
    @GameTest(template = EMPTY, timeoutTicks = 5400, batch = "if32_a_nest_fetched")
    public static void if32_a_nest_fetched(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 2000);
        int x = 13526000;
        UUID id = town(helper, level, x, 3);
        Villages.Village v = Villages.get(id);
        Kit.hold(level, x + 48, Z, 48);
        Kit.prepare(level, x + 48, Z, 48);
        com.jrpetty.mcassistant.entity.Reach.reset();
        com.jrpetty.mcassistant.entity.Apiary.resetForTests();
        VillageFolkEntity k = (VillageFolkEntity) Villages.folkOf(id).get(0);
        k.setJob(StationTask.BEEKEEP);
        // (No campfire, no coal to make one of, no shears and no bottle: its own smoker is enough.)
        helper.assertTrue(k.insertItem(new net.minecraft.world.item.ItemStack(com.jrpetty.mcassistant.item.FieldItems.BEE_SMOKER.get())).isEmpty(), "a smoker in its pack");
        BlockPos plot = Kit.surface(level, x - 20, Z);
        k.removeMatching(q -> q.is(net.minecraft.world.item.Items.BEEHIVE) || q.is(net.minecraft.world.item.Items.BEE_NEST), 64);   // (a new keeper's own swarm, lost)
        k.assignPlot(new com.jrpetty.mcassistant.entity.WorkZone(plot.offset(-5, -4, -5), plot.offset(5, 6, 5), 0), "the bees");
        BlockPos nest = nestOn(level, x + 20, Z + 6);
        int[] t = { 0 }, took = { 0 }, out = { 0 };
        helper.onEachTick(() -> {
            t[0]++;
            boolean taken = !level.getBlockState(nest).is(net.minecraft.world.level.block.Blocks.BEE_NEST);
            if (taken && took[0] == 0) took[0] = t[0];
            if (out[0] == 0 && com.jrpetty.mcassistant.entity.Apiary.errandForTests(k) != null) out[0] = t[0];
            if (took[0] == 0) k.removeMatching(q -> q.is(net.minecraft.world.item.Items.BEEHIVE), 64);          // (and the one its trade gives it on its first day)
            int hives = com.jrpetty.mcassistant.entity.Apiary.hivesForTests(level, plot);
            if (hives > 0 || t[0] == 5200) {
                Kit.log("[VT] if32 over after " + t[0] + " ticks: set out at " + out[0] + ", nest taken at " + took[0] + ", hives in its meadow " + hives + ", keeper " + (int) Math.sqrt(k.blockPosition().distSqr(nest)) + " from it, " + k.brainNoteForBooks());
                helper.assertTrue(taken && hives > 0, "the nest fetched and set down at home: " + taken + ", " + hives + ", " + k.brainNoteForBooks());
                helper.succeed();
            }
        });
    }

    private static BlockPos nestOn(ServerLevel level, int x, int z) {
        BlockPos trunk = Kit.surface(level, x, z);
        for (int dy = 0; dy < 4; dy++) level.setBlock(trunk.above(dy), net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState(), 3);
        BlockPos nest = trunk.above(2).east();
        level.setBlock(nest, net.minecraft.world.level.block.Blocks.BEE_NEST.defaultBlockState(), 3);
        return nest;
    }

    private static BlockPos nextNest(ServerLevel level, Villages.Village v, VillageFolkEntity k) {
        for (int i = 0; i < 60 && com.jrpetty.mcassistant.entity.Apiary.errandForTests(k) == null; i++) com.jrpetty.mcassistant.entity.Apiary.noHivesForTests(level, v, k);
        return com.jrpetty.mcassistant.entity.Apiary.errandForTests(k);
    }

    /** [fuel449] A household asks for what there is to burn: charcoal while there is any, else logs the builders can spare, else coal. */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "if27_something_to_burn")
    public static void if27_something_to_burn(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        UUID id = town(helper, level, 13506000, 3);
        Villages.Village v = Villages.get(id);
        java.util.function.Supplier<String> ask = () -> {
            Villages.forgetStock();
            com.jrpetty.mcassistant.entity.Housekeeping.fuelForTests(id);
            return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(com.jrpetty.mcassistant.entity.Housekeeping.stoveFuel(level, id).getItem()).getPath();
        };
        String bare = ask.get();
        for (int i = 0; i < 3; i++) com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COAL, 64));
        String coal = ask.get();
        for (int i = 0; i < 6; i++) com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BIRCH_LOG, 64));
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG, 64));
        String logs = ask.get();
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CHARCOAL, 16));
        String charcoal = ask.get();
        Kit.log("[VT] if27 bare: " + bare + "; with coal: " + coal + "; with logs: " + logs + "; with charcoal: " + charcoal);
        helper.assertTrue(bare.equals("charcoal") && coal.equals("coal") && logs.equals("birch_log") && charcoal.equals("charcoal"),
            "what it asks for: " + bare + ", " + coal + ", " + logs + ", " + charcoal);
        helper.succeed();
    }

    /** [till447] The shop's week is kept with the town: what it took is still in its book when the world is opened again. */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "if23_the_shops_week")
    public static void if23_the_shops_week(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        UUID id = town(helper, level, 13490000, 3);
        long today = level.getDayTime() / 24000L;
        com.jrpetty.mcassistant.entity.ShopBusiness.tookForTests(id, today, 30);
        com.jrpetty.mcassistant.entity.ShopBusiness.tookForTests(id, today, 12);
        com.jrpetty.mcassistant.entity.ShopBusiness.forgetForTests(id);
        int took = com.jrpetty.mcassistant.entity.ShopBusiness.till(level, id, 7)[0];
        helper.assertTrue(took == 42, "the week's takings after the world was opened again: " + took);
        helper.succeed();
    }

    /** [cane447] A town with no sugar cane sends for some from where it grows wild, leaves the roots of it, and its farmer plants from the stores. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if21_first_cane")
    public static void if21_first_cane(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 13482000;
        UUID id = town(helper, level, x, 4);
        BlockPos heart = Villages.get(id).centre();
        net.minecraft.world.level.block.state.BlockState water = net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(),
            cane = net.minecraft.world.level.block.Blocks.SUGAR_CANE.defaultBlockState();
        BlockPos pond = Kit.surface(level, heart.getX() + 26, heart.getZ()).below(), ditch = Kit.surface(level, heart.getX() - 26, heart.getZ()).below();
        level.setBlockAndUpdate(pond, water);
        level.setBlockAndUpdate(ditch, water);
        for (BlockPos root : new BlockPos[]{ pond.east().above(), pond.south().above() }) for (int h = 0; h < 3; h++) level.setBlock(root.above(h), cane, 2);
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, Villages.get(id), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 4));
        helper.runAfterDelay(40, () -> {
            Villages.Village v = Villages.get(id);
            TownJobs.instantForTests(true);
            com.jrpetty.mcassistant.entity.Reach.reset();
            com.jrpetty.mcassistant.entity.WildCane.tickForTests(level, v);
            int got = com.jrpetty.mcassistant.entity.Market.stock(level, id, s -> s.is(net.minecraft.world.item.Items.SUGAR_CANE));
            helper.assertTrue(got == 4, "the tops of it into the stores: " + got);
            helper.assertTrue(level.getBlockState(pond.east().above()).is(net.minecraft.world.level.block.Blocks.SUGAR_CANE)
                && level.getBlockState(pond.south().above()).is(net.minecraft.world.level.block.Blocks.SUGAR_CANE), "the roots left");
            VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(0);
            f.setJob(StationTask.FARM);
            f.setWorkZone(new com.jrpetty.mcassistant.entity.WorkZone(ditch.offset(-6, 0, -6), ditch.offset(6, 0, 6), 4));
            String did = com.jrpetty.mcassistant.entity.Links.cane(f, level);
            int planted = 0;
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL)
                if (level.getBlockState(ditch.relative(d).above()).is(net.minecraft.world.level.block.Blocks.SUGAR_CANE)) planted++;
            Kit.log("[VT] if21 " + got + " cane into the stores; the farmer " + did + ", " + planted + " by its water");
            helper.assertTrue(planted == 1, "one planted by the field's water: " + did);
            helper.succeed();
        });
    }

    /** [map447] The town's map of its ground: drawn again soon when more of the world has come in, and what it has seen once it knows when that is gone from it. */
    @GameTest(template = EMPTY, timeoutTicks = 1800, batch = "if20_the_map_remembers")
    public static void if20_the_map_remembers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 13478000;
        UUID id = town(helper, level, x, 4);
        BlockPos heart = Villages.get(id).centre(), far = new BlockPos(heart.getX() + 44, heart.getY(), heart.getZ());
        int strip = heart.getX() + 26 >> 4;
        java.util.function.LongPredicate gone = c -> ChunkPos.getX(c) == strip;
        int[] steps = new int[3];
        helper.runAfterDelay(20, () -> {
            com.jrpetty.mcassistant.entity.Reach.reset();
            com.jrpetty.mcassistant.entity.Reach.awayForTests(gone);
            steps[0] = com.jrpetty.mcassistant.entity.Reach.of(level, id, heart).steps(far, 0);
            com.jrpetty.mcassistant.entity.Reach.awayForTests(null);
        });
        helper.runAfterDelay(640, () -> steps[1] = com.jrpetty.mcassistant.entity.Reach.of(level, id, heart).steps(far, 0));
        helper.runAfterDelay(1260, () -> {
            com.jrpetty.mcassistant.entity.Reach.awayForTests(gone);
            steps[2] = com.jrpetty.mcassistant.entity.Reach.of(level, id, heart).steps(far, 0);
            Kit.log("[VT] if20 steps over there: with the ground between not in " + steps[0] + ", in " + steps[1] + ", gone again " + steps[2]);
            com.jrpetty.mcassistant.entity.Reach again = com.jrpetty.mcassistant.entity.Reach.againForTests(level, id, heart);
            int still = again.steps(far, 0);
            com.jrpetty.mcassistant.entity.Reach.awayForTests(null);
            com.jrpetty.mcassistant.entity.Reach.reset();
            helper.assertTrue(steps[0] < 0, "nobody knows the way over ground nobody has seen: " + steps[0]);
            helper.assertTrue(steps[1] > 0, "known inside a minute of its coming in: " + steps[1]);
            helper.assertTrue(still > 0 && still <= steps[1] + 8, "and known still, drawn again with it gone: " + still);
            helper.succeed();
        });
    }

    /**
     * if43: [footing469] The footing of a gate tower at the foot of a drop of twenty-five, and the town's hands at the top of it with no way down: it is laid
     * from there. (Twenty was the most, and the hand of a gatehouse in a lake under a cliff stood over it all day.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 1500, batch = "if43_the_foot_of_the_tower")
    public static void if43_the_foot_of_the_tower(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 6336000;
        UUID id = town(helper, level, x, 12);
        BlockPos foot = Kit.surface(level, x + 20, Z);
        for (int dx = 2; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) level.setBlock(foot.offset(dx, 24, dz), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2);
        TownJobs.instantForTests(false);
        com.jrpetty.mcassistant.entity.Busywork.ENABLED = false;
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 10 || t % 10 != 0) return;
            if (t == 10) {
                int i = 0;
                for (com.jrpetty.mcassistant.entity.AssistantEntity f : Villages.folkOf(id)) {
                    f.moveTo(foot.getX() + 3.5 + i % 2, foot.getY() + 25, foot.getZ() - 4.5 + i * 0.75);
                    i++;
                }
            }
            boolean there = TownJobs.atWork(level, Villages.get(id), "the town wall", foot, "building the west gatehouse of the town wall");
            if (!there) {
                if (t >= 1400) { TownJobs.instantForTests(true); helper.fail("never laid from the top of the drop"); }
                return;
            }
            TownJobs.instantForTests(true);
            int low = 0;
            for (com.jrpetty.mcassistant.entity.AssistantEntity f : Villages.folkOf(id)) if (f.blockPosition().closerThan(foot, 8)) low++;
            Kit.log("[VT] if43 at its work by " + t + ", " + low + " of them at the foot of it");
            helper.assertTrue(low == 0, "from the top of the drop, and not from the foot: " + low);
            helper.succeed();
        });
    }

    /** [tidy446] The tidying is not shelved for the day because one spot of it had nothing in the stores for it: a hand is at the next soon after. */
    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "if19_tidy_goes_on")
    public static void if19_tidy_goes_on(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 13470000;
        UUID id = town(helper, level, x, 20);
        TownJobs.instantForTests(false);
        BlockPos hole = Kit.surface(level, x + 12, Z), torch = Kit.surface(level, x + 12, Z + 8);
        long[] at = { -1, -1, -1 };                                                        // at the hole, let go from it, at the torch
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 10 || t % 20 != 0 || at[2] >= 0) return;
            Villages.Village v = Villages.get(id);
            if (at[1] < 0) {
                if (TownJobs.atWork(level, v, "tidy", hole, "filling in a hole")) {
                    TownJobs.askedForTests(level, id, false);
                    if (at[0] < 0) at[0] = t;
                } else if (at[0] >= 0 && TownJobs.lackingForTests(level, id, "tidy")) at[1] = t;
                return;
            }
            if (!TownJobs.atWork(level, v, "tidy", torch, "seeing to a torch left on the ground")) return;
            at[2] = t;
            Kit.log("[VT] if19 at the hole from " + at[0] + ", let go at " + at[1] + ", at the torch at " + at[2]);
            TownJobs.instantForTests(true);
            helper.assertTrue(at[2] - at[1] <= 900, "on to the next within a minute: " + (at[2] - at[1]));
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "if02_nothing_for_it")
    public static void if02_nothing_for_it(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 6104000;
        UUID id = town(helper, level, x, 20);
        TownJobs.instantForTests(false);
        BlockPos lamp = Kit.surface(level, x + 12, Z), bench = Kit.surface(level, x - 12, Z + 6);
        long[] there = { -1, -1, -1 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 10 || t % 20 != 0) return;
            Villages.Village v = Villages.get(id);
            if (there[2] < 0) {
                if (TownJobs.atWork(level, v, "if02 lamp", lamp, "putting up a street lamp")) {
                    TownJobs.askedForTests(level, id, false);
                    if (there[0] < 0) there[0] = t;
                } else if (there[0] >= 0 && TownJobs.lackingForTests(level, id, "if02 lamp")) there[2] = t;
            }
            if (TownJobs.atWork(level, v, "if02 bench", bench, "mending a bench")) {
                TownJobs.askedForTests(level, id, false);                              // no stairs to be had,
                TownJobs.askedForTests(level, id, true);                               // but planks
                if (there[1] < 0) there[1] = t;
            }
            helper.assertTrue(!TownJobs.lackingForTests(level, id, "if02 bench"), "the job with its goods is not left");
            if (there[2] < 0 || there[1] < 0 || t - there[1] < 900 || t - there[2] < 200) return;
            Kit.log("[VT] if02 at the lamp from " + there[0] + ", let go at " + there[2] + "; at the bench from " + there[1] + " to " + t);
            helper.assertTrue(there[2] - there[0] <= 800, "let go inside a minute: " + (there[2] - there[0]));
            helper.assertTrue(TownJobs.handAt(level, id, "if02 lamp") == null, "nobody stood at the lamp");
            TownJobs.instantForTests(true);
            helper.succeed();
        });
    }

    /** [broke428] A town with no money for its small works today: nobody is called out to a bench or a lamp, and the trees that cost it nothing
     *  have their hand all the same. With money again the bench has one too. */
    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "if07_no_money_no_errand")
    public static void if07_no_money_no_errand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 6148000;
        UUID id = town(helper, level, x, 20);
        TownJobs.instantForTests(false);
        com.jrpetty.mcassistant.entity.TownBudget.smallWorksForTests(id, true);
        BlockPos bench = Kit.surface(level, x + 12, Z), tree = Kit.surface(level, x - 12, Z + 6);
        long[] there = { -1, -1 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 10 || t % 20 != 0) return;
            Villages.Village v = Villages.get(id);
            boolean broke = t < 600;
            if (t == 600) com.jrpetty.mcassistant.entity.TownBudget.smallWorksForTests(id, false);
            boolean at = TownJobs.atWork(level, v, "furniture", bench, "putting a bench out on the corner");
            if (broke) helper.assertTrue(!at && TownJobs.handAt(level, id, "furniture") == null, "nobody called to a bench there is no money for");
            else if (at && there[0] < 0) there[0] = t;
            if (TownJobs.atWork(level, v, "greens", tree, "planting a tree on the green") && there[1] < 0) there[1] = t;
            if (t > 2800) helper.fail("at the bench from " + there[0] + ", at the tree from " + there[1]);
            if (there[0] < 0 || there[1] < 0) return;
            Kit.log("[VT] if07 at the tree from " + there[1] + ", at the bench from " + there[0] + " (money from 600)");
            helper.assertTrue(there[1] < 600, "the tree's hand called for all that: " + there[1]);
            com.jrpetty.mcassistant.entity.TownBudget.smallWorksForTests(id, null);
            TownJobs.instantForTests(true);
            helper.succeed();
        });
    }

    /** [idle418] A job a round comes to every fifteen seconds and nothing ever comes of: let go; one that lays a block each time: kept on with. */
    @GameTest(template = EMPTY, timeoutTicks = 4000, batch = "if03_nothing_comes_of_it")
    public static void if03_nothing_comes_of_it(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 6108000;
        UUID id = town(helper, level, x, 20);
        TownJobs.instantForTests(false);
        BlockPos tree = Kit.surface(level, x + 14, Z), wall = Kit.surface(level, x - 14, Z + 6);
        long[] there = { -1, -1, -1 };
        int[] laid = { 0 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 10 || t % 150 != 0) return;
            Villages.Village v = Villages.get(id);
            if (there[2] < 0) {
                if (TownJobs.atWork(level, v, "if03 tree", tree, "planting a tree")) {
                    if (there[0] < 0) there[0] = t;
                } else if (there[0] >= 0 && TownJobs.lackingForTests(level, id, "if03 tree")) there[2] = t;
            }
            if (TownJobs.atWork(level, v, "if03 wall", wall, "laying a low wall")) {
                level.setBlockAndUpdate(wall.offset(laid[0] % 5, 0, laid[0] / 5), net.minecraft.world.level.block.Blocks.COBBLESTONE_WALL.defaultBlockState());
                laid[0]++;
                if (there[1] < 0) there[1] = t;
            }
            helper.assertTrue(!TownJobs.lackingForTests(level, id, "if03 wall"), "the wall that goes up is not left");
            if (t > 3600) helper.fail("at the tree from " + there[0] + ", let go " + there[2] + "; at the wall from " + there[1] + ", " + laid[0] + " laid");
            if (there[2] < 0 || laid[0] < 10) return;
            Kit.log("[VT] if03 at the tree from " + there[0] + ", let go at " + there[2] + "; " + laid[0] + " blocks of wall laid by " + t);
            helper.assertTrue(there[2] - there[0] <= 1200, "let go inside a minute: " + (there[2] - there[0]));
            TownJobs.instantForTests(true);
            helper.succeed();
        });
    }

    /** [idle419] A golem keeper with not a golem to see to, and off its few blocks of plot: free to lend a hand, and seen doing something for it. */
    @GameTest(template = EMPTY, timeoutTicks = 5200, batch = "if04_golem_keeper")
    public static void if04_golem_keeper(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 2000);
        int x = 6112000;
        UUID id = town(helper, level, x, 8);
        VillageFolkEntity k = (VillageFolkEntity) Villages.folkOf(id).get(3);
        k.setJob(StationTask.GOLEMS);
        ((VillageFolkEntity) Villages.folkOf(id).get(5)).setStation(Kit.surface(level, x + 30, Z), StationTask.WOOD);    // the woodcutter's ground
        List<BlockPos> wood = new java.util.ArrayList<>();                      // a stand of trees a little way off
        VillageFolkEntity cutter = (VillageFolkEntity) Villages.folkOf(id).get(5);
        Runnable grown = () -> {                                                // on the cutter's own plot, and never felled out: nobody is sent to a wood of stumps (0.425.0)
            if (cutter.workZone() == null) return;
            if (wood.isEmpty()) for (int i = 0; i < 6; i++) {
                wood.add(Kit.surface(level, cutter.workZone().center().getX() - 8 + (i % 3) * 4, cutter.workZone().center().getZ() - 9 + (i / 3) * 5));
            }
            for (BlockPos foot : wood) {
                if (level.getBlockState(foot).is(net.minecraft.tags.BlockTags.LOGS)) continue;
                for (int y = 0; y < 4; y++) level.setBlockAndUpdate(foot.above(y), net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState());
                for (BlockPos p : BlockPos.betweenClosed(foot.offset(-1, 3, -1), foot.offset(1, 5, 1))) {
                    if (level.getBlockState(p).isAir()) level.setBlockAndUpdate(p.immutable(), net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState());
                }
            }
        };
        long[] free = { -1, -1 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            level.setDayTime(24000L * 2 + 2000 + t % 3000);
            if (t % 200 == 1) grown.run();
            if (k.stationTask() != StationTask.GOLEMS) k.setJob(StationTask.GOLEMS);
            if (free[0] < 0 && k.workedOut()) free[0] = t;
            if (free[1] < 0 && k.lendingForTests()) free[1] = t;
            if (free[1] < 0 && t < 5000) return;
            Kit.log("[VT] if04 nothing to do from " + free[0] + ", lending a hand from " + free[1] + ": " + k.debugLine());
            helper.assertTrue(free[0] >= 0 && free[1] >= 0, "the golem keeper lends a hand: " + free[0] + ", " + free[1]);
            helper.succeed();
        });
    }

    /** [shore429] A lake under the town's bank, and a ledge the far side of it nobody can climb home from; a pond further off, level with the
     *  grass. The fishing club meets at the pond. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if08_a_shore_to_walk_home_from")
    public static void if08_a_shore_to_walk_home_from(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 6156000;
        UUID id = town(helper, level, x, 8);
        Villages.Village v = Villages.get(id);
        Kit.hold(level, v.centre().getX(), v.centre().getZ(), 72);
        int cx = v.centre().getX(), cz = v.centre().getZ();
        helper.runAfterDelay(40, () -> {
            int g = Kit.surface(level, cx + 30, cz).getY();                       // where feet stand on the grass
            net.minecraft.world.level.block.state.BlockState air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),
                water = net.minecraft.world.level.block.Blocks.WATER.defaultBlockState();
            for (int dx = 18; dx <= 27; dx++) for (int dz = -60; dz <= 60; dz++) {
                for (int y = g - 1; y >= g - 2; y--) level.setBlock(new BlockPos(cx + dx, y, cz + dz), air, 2);
                if (dx < 27) level.setBlock(new BlockPos(cx + dx, g - 3, cz + dz), water, 2);       // (the last row a ledge at the water's edge)
            }
            for (int dx = -44; dx <= -38; dx++) for (int dz = -4; dz <= 4; dz++) level.setBlock(new BlockPos(cx + dx, g - 1, cz + dz), water, 2);
            com.jrpetty.mcassistant.entity.Clubs.resetForTests();
            BlockPos at = com.jrpetty.mcassistant.entity.Clubs.place(level, v, com.jrpetty.mcassistant.entity.Clubs.Club.FISHING);
            Kit.log("[VT] if08 the club meets at " + (at == null ? null : at.toShortString()) + ", the heart " + v.centre().toShortString() + ", grass at " + g);
            helper.assertTrue(at != null, "a place to fish");
            helper.assertTrue(at.getX() < cx && at.getY() == g, "at the pond, not the ledge under the bank: " + at.toShortString());
            helper.succeed();
        });
    }

    /**
     * [way430] A bank twelve blocks high to the north of a town, its stair well to the east, and a house's ground a few blocks in from the edge,
     * straight up from where the folk stands: it goes round by the stair. (The walk map took the ground nearest the house to be the foot of the
     * bank under it, and fifty folk stood there of a Sunday morning, sent home.) And the map goes in at a gate, and not over a fence.
     */
    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "if09_home_up_the_bank")
    public static void if09_home_up_the_bank(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 6164000, up = 12;
        UUID id = town(helper, level, x, 8);
        Villages.Village v = Villages.get(id);
        int cx = v.centre().getX(), cz = v.centre().getZ();
        Kit.hold(level, cx, cz, 72);
        VillageFolkEntity[] f = { null };
        BlockPos[] to = { null };
        int[] best = { -64 };
        helper.runAfterDelay(40, () -> {
            int g = Kit.surface(level, cx + 50, cz).getY();
            net.minecraft.world.level.block.state.BlockState air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),
                stone = net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), fence = net.minecraft.world.level.block.Blocks.OAK_FENCE.defaultBlockState(),
                gate = net.minecraft.world.level.block.Blocks.OAK_FENCE_GATE.defaultBlockState();
            for (int dx = -60; dx <= 60; dx++) for (int dz = -70; dz <= -50; dz++) for (int y = 0; y < up; y++) level.setBlock(new BlockPos(cx + dx, g + y, cz + dz), stone, 2);
            for (int k = 0; k < up; k++) for (int w = 0; w < 3; w++) for (int y = k; y < up; y++) level.setBlock(new BlockPos(cx + 36 + w, g + y, cz - 50 - k), air, 2);
            BlockPos home = new BlockPos(cx, g + up, cz - 54), foot = new BlockPos(cx, g, cz - 48);
            // A fenced yard, its one gate on the side away from the town.
            int yx = cx + 50, yz = cz + 20;
            for (int d = -4; d <= 4; d++) {
                level.setBlock(new BlockPos(yx - 4, g, yz + d), fence, 2);
                level.setBlock(new BlockPos(yx + d, g, yz - 4), fence, 2);
                level.setBlock(new BlockPos(yx + d, g, yz + 4), fence, 2);
                level.setBlock(new BlockPos(yx + 4, g, yz + d), d == 0 ? gate : fence, 2);
            }
            com.jrpetty.mcassistant.entity.Reach.reset();
            com.jrpetty.mcassistant.entity.Reach walk = com.jrpetty.mcassistant.entity.Reach.of(level, id, v.centre());
            helper.assertTrue(walk != null, "a walk map");
            int in = walk.steps(new BlockPos(yx - 3, g, yz), 0), out = walk.steps(new BlockPos(yx - 5, g, yz), 0);
            BlockPos via = walk.waypoint(foot, home, 28);
            Kit.log("[VT] if09 inside the fence " + in + " steps off, outside it " + out + "; from under the house the next stop is " + (via == null ? "none" : via.toShortString()) + " of a heart at " + v.centre().toShortString());
            helper.assertTrue(out > 0 && in > out + 10, "in at the gate, not over the fence: " + in + " steps in, " + out + " outside");
            helper.assertTrue(via != null && via.getY() < g + up && walk.steps(home, 0) > walk.steps(foot, 0) + 40, "round by the stair, not up the face: " + via);
            f[0] = (VillageFolkEntity) Villages.folkOf(id).get(3);
            f[0].moveTo(foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5);
            f[0].setAutonomous(false);                                            // the walk's own test: no job, no pastime of its own
            f[0].clearQueue();
            to[0] = home;
        });
        helper.onEachTick(() -> {
            if (to[0] == null) return;
            if (helper.getTick() % 20 == 0) f[0].walkTo(to[0], 1.0D);
            best[0] = Math.max(best[0], f[0].blockPosition().getY());
            if (helper.getTick() % 200 == 0) {
                com.jrpetty.mcassistant.entity.Reach walk = com.jrpetty.mcassistant.entity.Reach.of(level, id, v.centre());
                BlockPos via = walk.waypoint(f[0].blockPosition(), to[0], 28);
                var p = via == null ? null : f[0].getNavigation().createPath(via, 1);
                StringBuilder steps = new StringBuilder();
                for (int k = 0; k <= 13; k++) steps.append(Kit.surface(level, cx + 37, cz - 50 - k).getY()).append(' ');
                Kit.log("[VT] if09 " + helper.getTick() + ": at " + f[0].blockPosition().toShortString() + " next " + via + " " + (p == null ? "no way" : p.canReach() + " in " + p.getNodeCount())
                    + ", " + walk.left(f[0].blockPosition(), to[0]) + " steps left, the stair " + steps + "| " + f[0].brainNoteForBooks());
            }
            if (f[0].distanceToSqr(to[0].getCenter()) <= 9) helper.succeed();
            else helper.assertTrue(helper.getTick() < 2900, "up on the bank by the stair: at " + f[0].blockPosition().toShortString() + ", bound for " + to[0].toShortString() + ", as high as " + best[0]);
        });
    }

    /** [pews430] Sunday's service in a town with no chapel: a place each, in rows, and nobody in anybody else's. */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "if10_a_place_each_at_the_service")
    public static void if10_a_place_each_at_the_service(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 6168000;
        UUID id = town(helper, level, x, 40);
        Kit.hold(level, x, Villages.get(id).centre().getZ(), 48);
        com.jrpetty.mcassistant.entity.Church.forceAll = true;
        long d = level.getDayTime() / 24000L;
        while (!com.jrpetty.mcassistant.entity.RestDay.today(id, d) || !com.jrpetty.mcassistant.entity.Calendar.isRestDay(d)) d++;
        final long sunday = d;
        helper.onEachTick(() -> {
            level.setDayTime(24000L * sunday + 1400);
            if (helper.getTick() % 50 != 0) return;
            var places = com.jrpetty.mcassistant.entity.Congregation.takenForTests(id);
            for (int i = 4; i < 40; i += 9) {
                VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(i);
                BlockPos p = places.get(f.getUUID()), to = f.getNavigation().getTargetPos();
                Kit.log("[VT] if10 " + helper.getTick() + " " + f.displayNameCap() + " at " + (f.getBlockX() - x) + "," + (f.getBlockZ() - 98000) + " place " + (p == null ? "none" : (p.getX() - x) + "," + (p.getZ() - 98000))
                    + " walking to " + (to == null || f.getNavigation().isDone() ? "nowhere" : (to.getX() - x) + "," + (to.getZ() - 98000)) + ", " + f.hobbyNow() + ", " + f.brainNoteForBooks());
            }
        });
        helper.runAfterDelay(1600, () -> {
            var places = com.jrpetty.mcassistant.entity.Congregation.takenForTests(id);
            java.util.Set<BlockPos> own = new java.util.HashSet<>(places.values());
            int there = 0;
            for (var a : Villages.folkOf(id)) if (places.containsKey(a.getUUID()) && a.blockPosition().distSqr(places.get(a.getUUID())) <= 6) there++;
            for (var a : Villages.folkOf(id)) if (!places.containsKey(a.getUUID()) || a.blockPosition().distSqr(places.get(a.getUUID())) > 6)
                Kit.log("[VT] if10 not in its place " + places.get(a.getUUID()) + ": " + a.debugLine());
            Kit.log("[VT] if10 " + places.size() + " at the service in " + own.size() + " places, " + there + " in their own");
            helper.assertTrue(places.size() >= 30, "most of the town at the service: " + places.size());
            helper.assertTrue(own.size() == places.size(), "a place each: " + own.size() + " for " + places.size());
            helper.assertTrue(there >= places.size() * 3 / 4, "and in it: " + there + " of " + places.size());
            com.jrpetty.mcassistant.entity.Church.forceAll = false;
            helper.succeed();
        });
    }

    /** [seed454] A farmer with a bare field and not a seed in town: out to the long grass by itself, and home to sow what it found. */
    @GameTest(template = EMPTY, timeoutTicks = 9700, batch = "if35_seed_out_of_the_grass")
    public static void if35_seed_out_of_the_grass(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 1500);
        int x = 13546000;
        UUID id = town(helper, level, x, 3);
        Kit.hold(level, x + 48, Z, 48);
        Kit.prepare(level, x + 48, Z, 48);
        com.jrpetty.mcassistant.entity.Reach.reset();
        com.jrpetty.mcassistant.entity.SeedRun.resetForTests();
        for (var a : Villages.folkOf(id)) a.removeMatching(com.jrpetty.mcassistant.entity.AssistantEntity.FARM_SEEDS, 640);
        VillageFolkEntity k = (VillageFolkEntity) Villages.folkOf(id).get(0);
        k.setJob(StationTask.FARM);
        k.removeMatching(com.jrpetty.mcassistant.entity.AssistantEntity.FARM_SEEDS, 640);
        k.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE_HOE));        // (no tree here to cut one from)
        BlockPos plot = Kit.surface(level, x + 20, Z);
        level.setBlock(plot.below(), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 3);
        k.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(plot, 4, 4), "the field");
        int meadow = 0;
        for (int dx = 0; dx < 20; dx++) {
            for (int dz = 0; dz < 20; dz++) {
                level.setBlock(Kit.surface(level, x + 56 + dx, Z - 10 + dz), net.minecraft.world.level.block.Blocks.SHORT_GRASS.defaultBlockState(), 2);
                meadow++;
            }
        }
        int grown = meadow;
        int[] t = { 0 }, out = { 0 }, most = { 0 };
        helper.onEachTick(() -> {
            t[0]++;
            if (out[0] == 0 && com.jrpetty.mcassistant.entity.SeedRun.outForTests(k)) out[0] = t[0];
            if (out[0] == 0) k.removeMatching(com.jrpetty.mcassistant.entity.AssistantEntity.FARM_SEEDS, 640);            // (its trade's first handful)
            most[0] = Math.max(most[0], com.jrpetty.mcassistant.entity.SeedRun.seedForTests(k));
            if (t[0] % 20 != 0 && t[0] < 9500) return;
            int sown = 0;
            for (BlockPos p : BlockPos.betweenClosed(plot.offset(-5, -2, -5), plot.offset(5, 2, 5)))
                if (level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.CropBlock) sown++;
            if (sown >= 4 || t[0] >= 9500) {
                int left = 0;
                for (int dx = 0; dx < 20; dx++) for (int dz = 0; dz < 20; dz++)
                    if (level.getBlockState(Kit.surface(level, x + 56 + dx, Z - 10 + dz)).is(net.minecraft.world.level.block.Blocks.SHORT_GRASS)) left++;
                Kit.log("[VT] if35 over after " + t[0] + " ticks: set out at " + out[0] + ", most seed " + most[0] + ", grass " + grown + " -> " + left + ", sown " + sown
                    + "; " + k.brainNoteForBooks() + "; " + k.debugLine());
                helper.assertTrue(out[0] > 0 && left < grown, "out cutting the long grass: " + out[0] + ", " + left + " left");
                helper.assertTrue(sown >= 4, "and home to sow it: " + sown + ", " + k.brainNoteForBooks());
                com.jrpetty.mcassistant.entity.SeedRun.resetForTests();
                helper.succeed();
            }
        });
    }

    /** [seed454] The potatoes in a hauler's pack go in the ground, all but its own bite; and a hunter of a hungry town moves its grounds to where the pigs are. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if36_food_first")
    public static void if36_food_first(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        int x = 13550000;
        UUID id = town(helper, level, x, 4);
        Kit.hold(level, x + 48, Z, 48);
        Kit.prepare(level, x + 48, Z, 48);
        com.jrpetty.mcassistant.entity.Reach.reset();
        com.jrpetty.mcassistant.entity.SeedRun.resetForTests();
        for (var a : Villages.folkOf(id)) a.removeMatching(s -> s.get(net.minecraft.core.component.DataComponents.FOOD) != null, 640);
        VillageFolkEntity farmer = (VillageFolkEntity) Villages.folkOf(id).get(0), hauler = (VillageFolkEntity) Villages.folkOf(id).get(1),
            hunter = (VillageFolkEntity) Villages.folkOf(id).get(2);
        farmer.setJob(StationTask.FARM);
        farmer.removeMatching(com.jrpetty.mcassistant.entity.AssistantEntity.FARM_SEEDS, 640);
        hauler.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.POTATO, 3));
        com.jrpetty.mcassistant.entity.SeedRun.askForTests(farmer, level);
        int got = com.jrpetty.mcassistant.entity.SeedRun.seedForTests(farmer), kept = hauler.countMatching(s -> s.is(net.minecraft.world.item.Items.POTATO));
        hunter.setJob(StationTask.HUNT);
        BlockPos empty = Kit.surface(level, x - 24, Z), pigs = Kit.surface(level, x + 70, Z + 8);
        hunter.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(empty, 20, 4), "Hunting Grounds");
        for (int i = 0; i < 4; i++) {
            var pig = net.minecraft.world.entity.EntityType.PIG.create(level);
            pig.moveTo(pigs.getX() + i, pigs.getY(), pigs.getZ(), 0, 0);
            level.addFreshEntity(pig);
        }
        com.jrpetty.mcassistant.entity.Leader.booksForTests(id, new com.jrpetty.mcassistant.entity.Leader.Books(90, 3, 12, 3, 12, 7.5, com.jrpetty.mcassistant.entity.Leader.Plan.STEADY, 2));
        boolean fed = hunter.toTheGameForTests();
        com.jrpetty.mcassistant.entity.Leader.booksForTests(id, new com.jrpetty.mcassistant.entity.Leader.Books(3, 3, 12, 3, 12, 0.3, com.jrpetty.mcassistant.entity.Leader.Plan.FAMINE, 2));
        boolean hungry = hunter.toTheGameForTests();
        BlockPos now = hunter.workZone().center();
        Kit.log("[VT] if36 farmer given " + got + ", the hauler kept " + kept + "; hunter moved in a fed town " + fed + ", in a hungry one " + hungry + ": " + empty + " -> " + now);
        // [lure454] A rancher's wheat in its hand is feed to hold out as much as wheat in its pack.
        hauler.removeMatching(s -> s.is(net.minecraft.world.item.Items.WHEAT), 640);
        hauler.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT, 3));
        var lure = com.jrpetty.mcassistant.entity.Drover.heldForTests(hauler, s -> s.is(net.minecraft.world.item.Items.WHEAT));
        helper.assertTrue(lure != null && lure.getCount() == 1, "the wheat in its hand held out: " + lure);
        // [escort454] A guard raising a house is left to it, not called off to walk behind the leader.
        VillageFolkEntity guard = (VillageFolkEntity) Villages.folkOf(id).get(3);
        guard.setJob(StationTask.GUARD);
        guard.clearQueue();
        boolean free = com.jrpetty.mcassistant.entity.Patrols.escortFreeForTests(guard);
        guard.enqueue(com.jrpetty.mcassistant.entity.Job.build("house"));
        boolean walls = com.jrpetty.mcassistant.entity.Patrols.escortFreeForTests(guard);
        guard.clearQueue();
        helper.assertTrue(free && !walls, "free to walk with the leader, and not with a house in hand: " + free + ", " + walls);
        helper.assertTrue(got == 2 && kept == 1, "two for the ground and one for itself: " + got + ", " + kept);
        helper.assertTrue(!fed && hungry, "its grounds moved when the town is hungry, not before: " + fed + ", " + hungry);
        helper.assertTrue(now.distSqr(pigs) < 12 * 12, "to where the pigs are: " + now);
        com.jrpetty.mcassistant.entity.Leader.booksForTests(id, null);
        com.jrpetty.mcassistant.entity.SeedRun.resetForTests();
        helper.succeed();
    }

    /** [left454] A sown field its farmer leaves is kept on the town's books: a farmer with nothing ripe of its own brings it in and sows it back, and the next to want ground takes it over. */
    @GameTest(template = EMPTY, timeoutTicks = 7700, batch = "if37_left_field")
    public static void if37_left_field(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 1500);
        int x = 13554000;
        UUID id = town(helper, level, x, 4);
        Kit.hold(level, x + 48, Z, 48);
        Kit.prepare(level, x + 48, Z, 48);
        com.jrpetty.mcassistant.entity.Reach.reset();
        com.jrpetty.mcassistant.entity.SeedRun.resetForTests();
        com.jrpetty.mcassistant.entity.LeftFields.resetForTests();
        for (var a : Villages.folkOf(id)) a.removeMatching(com.jrpetty.mcassistant.entity.AssistantEntity.FARM_SEEDS, 640);
        com.jrpetty.mcassistant.entity.Leader.booksForTests(id, new com.jrpetty.mcassistant.entity.Leader.Books(3, 3, 12, 3, 12, 0.3, com.jrpetty.mcassistant.entity.Leader.Plan.FAMINE, 2));
        VillageFolkEntity old = (VillageFolkEntity) Villages.folkOf(id).get(0), hand = (VillageFolkEntity) Villages.folkOf(id).get(1);
        hand.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE_HOE));
        BlockPos field = Kit.surface(level, x + 62, Z);
        net.minecraft.world.level.block.CropBlock wheat = (net.minecraft.world.level.block.CropBlock) net.minecraft.world.level.block.Blocks.WHEAT;
        int sown = 0;
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            if (dx == 0 && dz == 0) { level.setBlock(field.below(), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 3); continue; }
            level.setBlock(field.offset(dx, -1, dz), net.minecraft.world.level.block.Blocks.FARMLAND.defaultBlockState()
                .setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7), 2);
            level.setBlock(field.offset(dx, 0, dz), wheat.getStateForAge(dz < 0 ? 7 : 2), 2);
            sown++;
        }
        old.setJob(StationTask.FARM);
        old.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(field, 4, 4), "the field");
        int before = com.jrpetty.mcassistant.entity.LeftFields.freeForTests(level, id).size();
        old.setJob(StationTask.HAUL);
        old.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(Kit.surface(level, x, Z), 5, 4), "the yard");
        java.util.List<BlockPos> left = com.jrpetty.mcassistant.entity.LeftFields.freeForTests(level, id);
        helper.assertTrue(before == 0 && left.size() == 1, "on the books once it is left, and not before: " + before + ", " + left);
        int ripe = com.jrpetty.mcassistant.entity.LeftFields.ripeForTests(level, id, field);
        helper.assertTrue(ripe == 21, "what is ripe on it: " + ripe);
        hand.setJob(StationTask.FARM);
        BlockPos plot = Kit.surface(level, x + 20, Z);
        level.setBlock(plot.below(), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 3);
        hand.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(plot, 4, 4), "the near field");
        int all = sown;
        int[] t = { 0 };
        helper.onEachTick(() -> {
            t[0]++;
            // The other three kept at the yard: one of them has the field the moment it is left, otherwise, as it should.
            for (var o : Villages.folkOf(id)) {
                if (o == hand || o.stationTask() == StationTask.HAUL) continue;
                o.setJob(StationTask.HAUL);
                o.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(Kit.surface(level, x, Z), 5, 4), "the yard");
            }
            if (t[0] % 20 != 0) return;
            int still = com.jrpetty.mcassistant.entity.LeftFields.ripeForTests(level, id, field);
            if (still > 2 && t[0] < 7500) return;                       // (one is called to cry the news on the square now and then)
            int crops = 0;
            for (BlockPos p : BlockPos.betweenClosed(field.offset(-3, -1, -3), field.offset(3, 1, 3)))
                if (level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.CropBlock) crops++;
            int grain = hand.countCarried(s -> s.is(net.minecraft.world.item.Items.WHEAT) || s.is(net.minecraft.world.item.Items.BREAD));
            Kit.log("[VT] if37 over after " + t[0] + " ticks: ripe " + ripe + " -> " + still + ", crops " + all + " -> " + crops + ", carrying " + grain + "; "
                + hand.brainNoteForBooks() + "; " + hand.debugLine());
            helper.assertTrue(still <= ripe / 2, "the ripe wheat brought in, the most of it: " + still + " left, " + hand.brainNoteForBooks());   // (the rest when it is next let be: a town of four calls on it for everything)
            helper.assertTrue(crops >= all - 6, "and sown back: " + crops + " of " + all);
            // The next to want ground has this field, sown as it is, before any bare grass.
            VillageFolkEntity next = (VillageFolkEntity) Villages.folkOf(id).get(2);
            boolean took = next.takeUpTrade(StationTask.FARM);
            BlockPos at = next.workZone() == null ? null : next.workZone().center();
            helper.assertTrue(took && at != null && Math.abs(at.getX() - field.getX()) <= 1 && Math.abs(at.getZ() - field.getZ()) <= 1, "the next farmer took it over: " + took + ", " + at);
            helper.assertTrue(com.jrpetty.mcassistant.entity.LeftFields.freeForTests(level, id).isEmpty(), "and it is off the books");
            com.jrpetty.mcassistant.entity.Leader.booksForTests(id, null);
            com.jrpetty.mcassistant.entity.SeedRun.resetForTests();
            helper.succeed();
        });
    }

    /**
     * [gate455] A pig behind the back fence of the town's pen: the rancher brings it round to the gate and in by it, not in by the gate
     * itself to stand nose to nose with it through the rails.
     */
    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "if38_in_by_the_gate")
    public static void if38_in_by_the_gate(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(40L * 24000L + 2000L);
        int x = 13558000;
        UUID id = town(helper, level, x, 2);
        Villages.Village v = Villages.get(id);
        BlockPos at = Kit.surface(level, v.centre().getX() + 20, v.centre().getZ());
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "pen", at, net.minecraft.core.Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        com.jrpetty.mcassistant.village.Ledger.built(id, "pen", at, net.minecraft.core.Direction.NORTH);
        com.jrpetty.mcassistant.entity.Drover.Pen pen = com.jrpetty.mcassistant.entity.Drover.pen(id);
        helper.assertTrue(pen != null, "the town's pen");
        VillageFolkEntity f = null;
        for (var a : Villages.folkOf(id)) if (a instanceof VillageFolkEntity o && !o.isBaby()) { f = o; break; }
        final VillageFolkEntity rancher = f;
        rancher.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(pen.centre(), 4, com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH), "the pen");
        rancher.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.RANCH);
        rancher.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CARROT, 8));
        BlockPos gate = pen.gate(), c = pen.centre();
        int dx = Integer.signum(c.getX() - gate.getX()), dz = Integer.signum(c.getZ() - gate.getZ());
        for (net.minecraft.world.entity.animal.Animal a : level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,
                new net.minecraft.world.phys.AABB(c).inflate(64, 32, 64))) a.discard();
        BlockPos back = c.offset(dx * 5, 0, dz * 5), front = pen.mouth();
        net.minecraft.world.entity.animal.Pig pig = net.minecraft.world.entity.EntityType.PIG.create(level);
        pig.moveTo(back.getX() + 0.5, back.getY(), back.getZ() + 0.5, 0.0F, 0.0F);
        level.addFreshEntity(pig);
        BlockPos by = c.offset(dx * 8, 0, dz * 8);
        rancher.moveTo(by.getX() + 0.5, by.getY(), by.getZ() + 0.5, 0.0F, 0.0F);
        helper.assertTrue(!pen.atTheGate(back) && pen.atTheGate(front) && pen.atTheGate(gate) && !pen.inside(front) && !pen.inside(back),
            "the gate at " + gate.toShortString() + ", its mouth " + front.toShortString() + ", the back of the pen " + back.toShortString());
        final boolean[] set = { false };
        final java.util.List<String> trail = new java.util.ArrayList<>();
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (!set[0] && t > 5 && t % 20 == 0) set[0] = com.jrpetty.mcassistant.entity.Drover.fetchHome(rancher, level, pig);
            if (com.jrpetty.mcassistant.entity.Drover.busy(rancher) && t % 10 == 0) com.jrpetty.mcassistant.entity.Drover.drive(rancher, level);
            if (t % 200 == 0) trail.add(t + ": pig " + pig.blockPosition().toShortString() + ", rancher " + rancher.blockPosition().toShortString());
            if (set[0] && !com.jrpetty.mcassistant.entity.Drover.busy(rancher)) {
                Kit.log("if38 the pig home at " + t + ": " + pig.blockPosition().toShortString() + "; " + String.join(" | ", trail));
                helper.assertTrue(pen.inside(pig.blockPosition()), "the pig in the pen: " + pig.blockPosition().toShortString());
                helper.succeed();
            }
        });
        helper.runAtTickTime(2900, () -> {
            Kit.log("if38 not home: " + String.join(" | ", trail));
            helper.fail("the pig never came in by the gate");
        });
    }

    /**
     * [near460] A long garden wall out from the town's square, and two places either side of it, near its far end: the way from the one to the other
     * is round that end, forty steps, and not in to the square and out again.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if40_across_not_in_and_out")
    public static void if40_across_not_in_and_out(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6244000, 8);
        Villages.Village v = Villages.get(id);
        int cx = v.centre().getX(), cz = v.centre().getZ();
        Kit.hold(level, cx, cz, 110);
        helper.runAfterDelay(60, () -> {
            int g = Kit.surface(level, cx + 50, cz + 30).getY();
            for (int dx = 8; dx <= 80; dx++) for (int y = 0; y < 3; y++)
                level.setBlock(new BlockPos(cx + dx, g + y, cz), net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState(), 2);
            com.jrpetty.mcassistant.entity.Reach.reset();
            com.jrpetty.mcassistant.entity.Reach walk = com.jrpetty.mcassistant.entity.Reach.of(level, id, v.centre());
            helper.assertTrue(walk != null, "a walk map");
            BlockPos from = new BlockPos(cx + 70, g, cz + 8), to = new BlockPos(cx + 70, g, cz - 8), at = from;
            StringBuilder way = new StringBuilder();
            int walked = 0, least = 70, asks = 0;
            while (at.distManhattan(to) > 2 && asks++ < 12) {
                BlockPos next = walk.waypoint(at, to, 28);
                if (next == null) break;
                walked += next.distManhattan(at);
                least = Math.min(least, next.getX() - cx);
                way.append(next.getX() - cx).append(',').append(next.getZ() - cz).append("; ");
                at = next;
            }
            // (and somewhere with a way of its own straight out of the square goes as it always did)
            BlockPos out = walk.waypoint(new BlockPos(cx + 20, g, cz + 8), from, 28);
            Kit.log("[VT] if40 the way: " + way + "walked " + walked + ", left from the start " + walk.left(from, to) + "; out along it: " + out);
            helper.assertTrue(at.distManhattan(to) <= 2, "it gets there: " + way);
            helper.assertTrue(walked <= 60 && least >= 60, "round the near end: " + way + "walked " + walked);
            helper.assertTrue(walk.left(from, to) <= 60, "and knows how far it is");
            helper.assertTrue(out != null && out.getX() > cx + 30, "straight out: " + out);
            helper.succeed();
        });
    }

    /**
     * [dry461] A lake a block deep between a folk and its bed: the way home goes round it, and a place with water all round it is waded to. (Straight
     * over it, and nobody who was told so went: seven stood on the bank of one in the dark till they were fetched.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if42_round_the_lake")
    public static void if42_round_the_lake(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6252000, 8);
        Villages.Village v = Villages.get(id);
        int cx = v.centre().getX(), cz = v.centre().getZ();
        Kit.hold(level, cx, cz, 110);
        helper.runAfterDelay(60, () -> {
            int g = Kit.surface(level, cx + 50, cz + 40).getY();
            // The lake, forty by twenty-six, and an island in a lake of its own.
            for (int dx = 20; dx <= 60; dx++) for (int dz = -13; dz <= 13; dz++) lake(level, new BlockPos(cx + dx, g - 1, cz + dz));
            for (int dx = -70; dx <= -50; dx++) for (int dz = -10; dz <= 10; dz++)
                if (Math.abs(dx + 60) > 3 || Math.abs(dz) > 3) lake(level, new BlockPos(cx + dx, g - 1, cz + dz));
            com.jrpetty.mcassistant.entity.Reach.reset();
            com.jrpetty.mcassistant.entity.Reach walk = com.jrpetty.mcassistant.entity.Reach.of(level, id, v.centre());
            helper.assertTrue(walk != null, "a walk map");
            BlockPos from = new BlockPos(cx + 66, g, cz), home = new BlockPos(cx + 12, g, cz), isle = new BlockPos(cx - 60, g, cz), at = from;
            StringBuilder way = new StringBuilder();
            int asks = 0, wet = 0;
            while (at.distManhattan(home) > 2 && asks++ < 14) {
                BlockPos next = walk.waypoint(at, home, 28);
                if (next == null) break;
                way.append(next.getX() - cx).append(',').append(next.getZ() - cz).append("; ");
                if (!level.getFluidState(next.below()).isEmpty()) wet++;
                at = next;
            }
            BlockPos over = walk.waypoint(home, isle, 400);
            Kit.log("[VT] if42 the way round: " + way + "left from the start " + walk.left(from, home) + "; to the island: " + over);
            helper.assertTrue(at.distManhattan(home) <= 2 && wet == 0, "home, and dry: " + way);
            helper.assertTrue(walk.left(from, home) <= 110, "round this end or that, and no further: " + walk.left(from, home));
            helper.assertTrue(over != null && over.distManhattan(isle) <= 2, "the island is waded to: " + over);
            helper.succeed();
        });
    }

    /**
     * [low461] A row of low trees across the way home, their leaves a yard off the ground, and a gap in the row: the way goes by the gap, and not in
     * under the leaves, where nobody can walk.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if45_not_under_low_leaves")
    public static void if45_not_under_low_leaves(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6256000, 8);
        Villages.Village v = Villages.get(id);
        int cx = v.centre().getX(), cz = v.centre().getZ();
        Kit.hold(level, cx, cz, 90);
        helper.runAfterDelay(60, () -> {
            int g = Kit.surface(level, cx + 50, cz + 40).getY();
            var leaves = net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
            for (int dx = 30; dx <= 36; dx++) for (int dz = -24; dz <= 24; dz++)
                if (Math.abs(dz - 18) > 2) for (int up = 1; up <= 2; up++) level.setBlock(new BlockPos(cx + dx, g + up, cz + dz), leaves, 2 | 16);
            com.jrpetty.mcassistant.entity.Reach.reset();
            com.jrpetty.mcassistant.entity.Reach walk = com.jrpetty.mcassistant.entity.Reach.of(level, id, v.centre());
            helper.assertTrue(walk != null, "a walk map");
            BlockPos from = new BlockPos(cx + 50, g, cz), home = new BlockPos(cx + 12, g, cz), at = from;
            StringBuilder way = new StringBuilder();
            int under = 0, asks = 0;
            while (at.distManhattan(home) > 2 && asks++ < 40) {
                BlockPos next = walk.waypoint(at, home, 4);
                if (next == null) break;
                way.append(next.getX() - cx).append(',').append(next.getZ() - cz).append("; ");
                if (level.getBlockState(next.above()).is(leaves.getBlock())) under++;
                at = next;
            }
            Kit.log("[VT] if45 the way home: " + way + "left from the start " + walk.left(from, home));
            helper.assertTrue(at.distManhattan(home) <= 2 && under == 0, "home, and never under the leaves (" + under + "): " + way);
            helper.assertTrue(walk.left(from, home) >= 60, "round by the gap: " + walk.left(from, home));
            helper.succeed();
        });
    }

    /**
     * [over461] Two hundred blocks from its town, off the edge of the map: it is given a stage of the way at a time, each nearer than the last, on
     * firm ground, till the town's own map takes over.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if44_off_the_map")
    public static void if44_off_the_map(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6264000, 8);
        Villages.Village v = Villages.get(id);
        int cx = v.centre().getX(), cz = v.centre().getZ();
        Kit.hold(level, cx, cz, 48);
        Kit.hold(level, cx + 120, cz, 90);
        Kit.hold(level, cx + 260, cz, 60);
        helper.runAfterDelay(80, () -> {
            VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(3);
            f.setAutonomous(false);
            f.clearQueue();
            com.jrpetty.mcassistant.entity.Reach.reset();
            int out = com.jrpetty.mcassistant.entity.Reach.of(level, id, v.centre()).out();
            BlockPos at = Kit.surface(level, cx + 290, cz);
            // Water where the crow would set it down first.
            for (int dx = -50; dx <= -40; dx++) for (int dz = -4; dz <= 4; dz++) lake(level, at.offset(dx, -1, dz));
            StringBuilder way = new StringBuilder();
            int legs = 0;
            while (at.getX() - cx > out && legs++ < 12) {
                f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
                BlockPos next = f.wayForTests(v.centre());
                helper.assertTrue(next != null, "a stage from " + at.toShortString() + " after " + way);
                way.append(next.getX() - cx).append(',').append(next.getZ() - cz).append("; ");
                helper.assertTrue(next.distSqr(v.centre()) < at.distSqr(v.centre()) && level.getFluidState(next.below()).isEmpty(), "nearer, and dry: " + way);
                at = next;
            }
            BlockPos last = f.wayForTests(v.centre());
            Kit.log("[VT] if44 the map goes out " + out + "; stages: " + way + "then " + last);
            helper.assertTrue(legs >= 2 && at.getX() - cx <= out, "on its town's map in the end: " + way);
            helper.succeed();
        });
    }

    /**
     * [rails461] A hen with its beak to the back fence of the pen and the rancher in the pen on the other side of the rails: round to it, and round to
     * the gate with it, and in. (It stood waiting for the hen to come through the fence till it was let go, and then again, all day.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "if46_round_the_rails")
    public static void if46_round_the_rails(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(40L * 24000L + 2000L);
        UUID id = town(helper, level, 6268000, 2);
        com.jrpetty.mcassistant.village.Ledger.note(id, "kit.drove", "1");            // (no drover at the gate with a pair of hens meanwhile)
        com.jrpetty.mcassistant.entity.Drover.Pen pen = penOf(helper, level, id);
        VillageFolkEntity rancher = (VillageFolkEntity) Villages.folkOf(id).get(0);
        rancher.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(pen.centre(), 4, com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH), "the pen");
        rancher.setJob(StationTask.RANCH);
        rancher.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT_SEEDS, 8));
        BlockPos gate = pen.gate(), c = pen.centre();
        int dx = Integer.signum(c.getX() - gate.getX()), dz = Integer.signum(c.getZ() - gate.getZ());
        BlockPos in = c.offset(dx * 2 + (dz != 0 ? 1 : 0), 0, dz * 2 + (dx != 0 ? 1 : 0));
        net.minecraft.world.entity.animal.Chicken hen = net.minecraft.world.entity.EntityType.CHICKEN.create(level);
        hen.moveTo(c.getX() + 0.5 + dx * 3.45, c.getY(), c.getZ() + 0.5 + dz * 3.45, 0.0F, 0.0F);
        level.addFreshEntity(hen);
        rancher.moveTo(in.getX() + 0.5, in.getY(), in.getZ() + 0.5, 0.0F, 0.0F);
        final boolean[] set = { false };
        final java.util.List<String> trail = new java.util.ArrayList<>();
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (!set[0] && t > 5 && t % 20 == 0) set[0] = com.jrpetty.mcassistant.entity.Drover.fetchHome(rancher, level, hen);
            if (com.jrpetty.mcassistant.entity.Drover.busy(rancher) && t % 10 == 0) com.jrpetty.mcassistant.entity.Drover.drive(rancher, level);
            if (t % 100 == 0) trail.add(t + ": hen " + hen.blockPosition().toShortString() + ", rancher " + rancher.blockPosition().toShortString()
                + (com.jrpetty.mcassistant.entity.Drover.busy(rancher) ? " at it, " : " not at it, ") + rancher.brainNoteForBooks());
            if (set[0] && !com.jrpetty.mcassistant.entity.Drover.busy(rancher)) {
                Kit.log("[VT] if46 the gate " + gate.toShortString() + "; done at " + t + ": hen " + hen.blockPosition().toShortString() + "; " + String.join(" | ", trail));
                helper.assertTrue(pen.inside(hen.blockPosition()), "the hen in the pen: " + hen.blockPosition().toShortString());
                helper.succeed();
            }
            helper.assertTrue(t < 2900, "the hen never came in: " + String.join(" | ", trail));
        });
    }

    /** [pen461] A town with one pen and six ranchers: two of them keep it, and the others have pastures of their own, no two on the same ground. */
    @GameTest(template = EMPTY, timeoutTicks = 900, batch = "if47_two_to_a_pen")
    public static void if47_two_to_a_pen(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(40L * 24000L + 2000L);
        UUID id = town(helper, level, 6272000, 7);
        Villages.Village v = Villages.get(id);
        Kit.hold(level, v.centre().getX(), v.centre().getZ(), 90);
        com.jrpetty.mcassistant.entity.Drover.Pen pen = penOf(helper, level, id);
        java.util.List<VillageFolkEntity> hands = new java.util.ArrayList<>();
        for (int i = 0; i < 6; i++) {
            VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(i);
            f.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(pen.centre(), 3, com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH), "The Pen");
            f.setJob(StationTask.RANCH);
            f.keepTradeForTests();
            com.jrpetty.mcassistant.entity.Drover.keptForTests(f.getUUID(), true);
            hands.add(f);
        }
        int room = com.jrpetty.mcassistant.entity.Drover.room(id);                 // (now: in a moment they begin to move out)
        helper.runAfterDelay(60, () -> {
            for (int look = 0; look < 2; look++) for (VillageFolkEntity f : hands) f.penForTests();
            int at = 0;
            java.util.Set<BlockPos> own = new java.util.HashSet<>();
            StringBuilder where = new StringBuilder();
            for (VillageFolkEntity f : hands) {
                BlockPos z = f.workZone().center();
                where.append(z.getX() - v.centre().getX()).append(',').append(z.getZ() - v.centre().getZ()).append("; ");
                if (z.equals(pen.centre())) at++; else own.add(z);
            }
            Kit.log("[VT] if47 six hands at " + where + "the town's room for ranchers " + room);
            helper.assertTrue(room == 4, "two at the pen and two to start a herd, not every hand that stands about it: " + room);
            helper.assertTrue(at == 2, "two at the pen: " + at + " (" + where + ")");
            helper.assertTrue(own.size() == 4, "and four pastures for the other four: " + where);
            helper.succeed();
        });
    }

    /** The town's pen, stamped down twenty blocks from its heart, and no animal near it. */
    private static com.jrpetty.mcassistant.entity.Drover.Pen penOf(GameTestHelper helper, ServerLevel level, UUID id) {
        Villages.Village v = Villages.get(id);
        BlockPos at = Kit.surface(level, v.centre().getX() + 20, v.centre().getZ());
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "pen", at, net.minecraft.core.Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        com.jrpetty.mcassistant.village.Ledger.built(id, "pen", at, net.minecraft.core.Direction.NORTH);
        com.jrpetty.mcassistant.entity.Drover.Pen pen = com.jrpetty.mcassistant.entity.Drover.pen(id);
        helper.assertTrue(pen != null, "the town's pen");
        for (net.minecraft.world.entity.animal.Animal a : level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,
                new net.minecraft.world.phys.AABB(pen.centre()).inflate(64, 32, 64))) a.discard();
        return pen;
    }

    private static void lake(ServerLevel level, BlockPos at) {
        level.setBlock(at.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2);
        level.setBlock(at, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 2);
        level.setBlock(at.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
    }

    /**
     * [turn461] An evening when the looks for a way have used up the time there is for them, tick after tick: one that asks every second or so is
     * told to wait once, and the next time it asks it goes.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "if41_its_turn_comes")
    public static void if41_its_turn_comes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6248000, 8);
        com.jrpetty.mcassistant.entity.Busywork.ENABLED = false;              // (nothing of its own to be off to between the asks; Kit.reset has it back)
        com.jrpetty.mcassistant.entity.FolkLod.liveForTests(true);
        VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(3);
        int[] asked = { 0 }, went = { -1 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 60 || went[0] >= 0) return;
            f.setAutonomous(false);
            f.clearQueue();
            if (t % 20 != 0 || !f.onGround()) return;
            asked[0]++;
            com.jrpetty.mcassistant.entity.FolkNavigation.spendForTests(level.getServer());
            BlockPos to = f.blockPosition().offset(0, 0, 6);
            boolean way = f.getNavigation().createPath(to, 1) != null;
            boolean sent = way && f.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1.0D);
            Kit.log("[VT] if41 ask " + asked[0] + ": a way " + way + ", sent " + sent + "; put off in all " + com.jrpetty.mcassistant.entity.FolkNavigation.deferredInAll()
                + ", at " + f.blockPosition().toShortString() + " for " + level.getBlockState(to).getBlock() + " on " + level.getBlockState(to.below()).getBlock()
                + ", " + f.goalNow() + " / " + f.brainNoteForBooks() + (f.isPassenger() ? " riding" : "") + (f.isSleeping() ? " asleep" : ""));
            if (sent) went[0] = asked[0];
            if (sent || asked[0] >= 6) {
                com.jrpetty.mcassistant.entity.FolkLod.liveForTests(false);
                helper.assertTrue(went[0] == 2, "put off once, and away the next time it asks: it went at the " + went[0] + " ask of " + asked[0]);
                helper.succeed();
            }
        });
    }

    /**
     * [next467] The same evening, and a stroll of its own it finds a way to in the quiet ticks between: its place in the queue is kept for the walk it
     * was told to ask for again. (Each stroll put it at the back, and it was told to wait as often as it asked.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "if57_keeps_its_place")
    public static void if57_keeps_its_place(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6332000, 8);
        com.jrpetty.mcassistant.entity.Busywork.ENABLED = false;
        com.jrpetty.mcassistant.entity.FolkLod.liveForTests(true);
        VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(3);
        int[] asked = { 0 }, strolls = { 0 }, went = { -1 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 60 || went[0] >= 0) return;
            f.setAutonomous(false);
            f.clearQueue();
            if (!f.onGround()) return;
            if (t % 20 == 10 && asked[0] > 0) {
                if (f.getNavigation().createPath(f.blockPosition().offset(0, 0, -6), 1) != null) strolls[0]++;
                return;
            }
            if (t % 20 != 0) return;
            asked[0]++;
            com.jrpetty.mcassistant.entity.FolkNavigation.spendForTests(level.getServer());
            boolean way = f.getNavigation().createPath(f.blockPosition().offset(0, 0, 6), 1) != null;
            if (way) went[0] = asked[0];
            if (way || asked[0] >= 6) {
                com.jrpetty.mcassistant.entity.FolkLod.liveForTests(false);
                Kit.log("[VT] if57 a way at ask " + went[0] + " of " + asked[0] + ", " + strolls[0] + " strolls between");
                helper.assertTrue(strolls[0] > 0, "a stroll looked for between");
                helper.assertTrue(went[0] == 2, "its place kept: a way at ask " + went[0] + " of " + asked[0]);
                helper.succeed();
            }
        });
    }

    /**
     * [twice463] Two cafes of the town's: one stands full of its own beginnings (a second floor of planks over the first, earth in between), and is dug
     * clear by hand, its own furniture left where the drawing has it; the other is as it was drawn, and nobody touches it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if48_full_of_its_beginnings")
    public static void if48_full_of_its_beginnings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6276000, 4);
        Villages.Village v = Villages.get(id);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        java.util.List<com.jrpetty.mcassistant.village.Ledger.Building> both = new java.util.ArrayList<>();
        int spoilt = 0;
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> was = new java.util.HashMap<>();
        for (int i = 0; i < 2; i++) {
            BlockPos on = Kit.surface(level, v.centre().getX() - 24 + 48 * i, v.centre().getZ() + 30);
            com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "cafe", on, net.minecraft.core.Direction.NORTH, 13,
                com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
            com.jrpetty.mcassistant.village.Ledger.built(id, "cafe", on, net.minecraft.core.Direction.NORTH);
            for (com.jrpetty.mcassistant.village.Ledger.Building b : com.jrpetty.mcassistant.village.Ledger.buildings(id)) if (b.anchor().equals(on)) both.add(b);
            for (BlockPos q : BlockPos.betweenClosed(on.offset(-4, 0, -4), on.offset(4, 8, 4))) was.put(q.immutable(), level.getBlockState(q));
            if (i == 1) continue;
            for (BlockPos q : BlockPos.betweenClosed(on.offset(-2, 0, -2), on.offset(2, 1, 2))) {
                if (!level.getBlockState(q).isAir()) continue;
                level.setBlock(q, q.getY() == on.getY() ? net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState()
                    : net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 2);
                spoilt++;
            }
        }
        helper.assertTrue(both.size() == 2, "the two of them on the books: " + both.size());
        int laid = spoilt;
        // (At once: the town's own round would do some of the digging meanwhile, and open the cafe.)
        {
            int visits = 0;
            while (visits < 30 && com.jrpetty.mcassistant.entity.ClearFloor.twiceForTests(level, v, both.get(0))) visits++;
            boolean other = com.jrpetty.mcassistant.entity.ClearFloor.twiceForTests(level, v, both.get(1));
            StringBuilder off = new StringBuilder();
            int wrong = 0;
            for (java.util.Map.Entry<BlockPos, net.minecraft.world.level.block.state.BlockState> e : was.entrySet()) {
                if (level.getBlockState(e.getKey()).getBlock() == e.getValue().getBlock()) continue;
                if (wrong++ < 6) off.append(e.getKey().toShortString()).append(' ').append(level.getBlockState(e.getKey()).getBlock()).append(" for ").append(e.getValue().getBlock()).append("; ");
            }
            Kit.log("[VT] if48 " + laid + " blocks too many, clear in " + visits + " visits; off " + wrong + ": " + off);
            helper.assertTrue(laid >= 20 && visits >= 2 && visits < 30, "dug clear, a few blocks at a time: " + laid + " blocks, " + visits + " visits");
            helper.assertTrue(wrong == 0, "as it was drawn, and no more taken out of it: " + off);
            helper.assertTrue(!other, "the other is as it was drawn");
            helper.succeed();
        }
    }

    /**
     * [over463] A fence put up round a folk, in full view: asked for somewhere and with no way there, it climbs over. One in a yard with a gate to it
     * is not shut in, and nor is one with a paddock to walk about in: no climbing for them.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if49_over_the_fence")
    public static void if49_over_the_fence(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6280000, 3);
        BlockPos heart = Villages.get(id).centre();
        VillageFolkEntity[] f = new VillageFolkEntity[3];
        BlockPos[] yard = new BlockPos[3];
        for (int i = 0; i < 3; i++) {
            f[i] = (VillageFolkEntity) Villages.folkOf(id).get(i);
            f[i].setAutonomous(false);
            f[i].clearQueue();
            BlockPos c = Kit.surface(level, heart.getX() - 20 + 16 * i, heart.getZ() + 24);
            yard[i] = c;
            int r = i == 2 ? 4 : 2;
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                level.setBlock(c.offset(dx, 0, dz), i == 1 && dx == 0 && dz == 2 ? net.minecraft.world.level.block.Blocks.OAK_FENCE_GATE.defaultBlockState()
                    : net.minecraft.world.level.block.Blocks.OAK_FENCE.defaultBlockState(), 3);
            }
            f[i].moveTo(c.getX() + 0.5, c.getY(), c.getZ() + 0.5);
            f[i].getNavigation().stop();
        }
        helper.runAfterDelay(30, () -> {
            for (int i = 0; i < 3; i++) f[i].getNavigation().createPath(yard[i].offset(0, 0, 20), 0);
            boolean[] out = new boolean[3];
            for (int i = 0; i < 3; i++) out[i] = com.jrpetty.mcassistant.entity.StuckSpots.overForTests(level, f[i]);
            int[] far = new int[3];
            for (int i = 0; i < 3; i++) far[i] = Math.max(Math.abs(f[i].getBlockX() - yard[i].getX()), Math.abs(f[i].getBlockZ() - yard[i].getZ()));
            Kit.log("[VT] if49 over the fence: " + java.util.Arrays.toString(out) + ", now " + java.util.Arrays.toString(far) + " from the middle of their yards");
            helper.assertTrue(out[0] && far[0] == 3, "over the fence, and just the other side of it: " + out[0] + ", " + far[0]);
            helper.assertTrue(!out[1], "a yard with a gate is no trap (it may have walked out by it)");
            helper.assertTrue(!out[2] && far[2] <= 3, "nor is a paddock");
            helper.succeed();
        });
    }

    /** [twice463] Every drawing the towns have, put up as it is drawn, one after another: not one of them is taken for a building full of its own beginnings. */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "if50_nothing_taken_for_rubble")
    public static void if50_nothing_taken_for_rubble(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6284000, 3);
        Villages.Village v = Villages.get(id);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        java.util.TreeSet<String> names = new java.util.TreeSet<>();
        for (net.minecraft.resources.ResourceLocation r : level.getServer().getResourceManager().listResources("blueprints", p -> p.getNamespace().equals("mc_assistant")
                && p.getPath().endsWith(".txt")).keySet()) names.add(r.getPath().substring("blueprints/".length(), r.getPath().length() - 4));
        java.util.ArrayDeque<String> todo = new java.util.ArrayDeque<>(names);
        java.util.List<String> bad = new java.util.ArrayList<>();
        int[] seen = { 0 };
        BlockPos on = Kit.surface(level, v.centre().getX(), v.centre().getZ() + 24);
        helper.onEachTick(() -> {
            if (helper.getTick() < 10 || helper.getTick() % 2 != 0) return;
            String name = todo.poll();
            if (name == null) {
                com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
                Kit.log("[VT] if50 " + seen[0] + " drawings looked at, taken for rubble: " + bad);
                helper.assertTrue(seen[0] >= 100, "the drawings found: " + seen[0]);
                helper.assertTrue(bad.isEmpty(), "taken for a building full of its own beginnings: " + bad);
                helper.succeed();
                return;
            }
            for (BlockPos q : BlockPos.betweenClosed(on.offset(-16, 0, -16), on.offset(16, 24, 16))) {
                if (!level.getBlockState(q).isAir()) level.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
            }
            try {
                com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, name, on, net.minecraft.core.Direction.NORTH, 13,
                    com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
            } catch (RuntimeException e) {
                return;                                                     // (a part of a building, and no building)
            }
            seen[0]++;
            if (com.jrpetty.mcassistant.entity.ClearFloor.twiceForTests(level, v,
                new com.jrpetty.mcassistant.village.Ledger.Building(name, on, net.minecraft.core.Direction.NORTH))) bad.add(name);
        });
    }

    /**
     * [burn464] No coal, and not the timber its houses want: a town's smelters burn a small share of the logs for charcoal all the same, while there is
     * iron waiting on a fire; the day's share and no more, and never the last of them.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if51_a_share_for_the_furnaces")
    public static void if51_a_share_for_the_furnaces(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 3 + 3600);
        UUID id = town(helper, level, 6288000, 30);
        Villages.Village v = Villages.get(id);
        Villages.ageForTests(id, Villages.Age.STONE);
        java.util.function.Predicate<net.minecraft.world.item.ItemStack> logs = s -> s.is(net.minecraft.tags.ItemTags.LOGS);
        int keep = Math.max(64, com.jrpetty.mcassistant.village.VillageMath.timberWanted(Villages.headcount(id)) / 2);
        int had = com.jrpetty.mcassistant.entity.Market.stock(level, id, logs);
        for (int i = had; i < 160; i += 16) com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG, 16));
        Villages.forgetStock();
        int stored = com.jrpetty.mcassistant.entity.Market.stock(level, id, logs);
        java.util.List<VillageFolkEntity> smelters = new java.util.ArrayList<>();
        for (com.jrpetty.mcassistant.entity.AssistantEntity a : Villages.folkOf(id)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || smelters.size() == 5) continue;
            f.getInventoryItems().clear();
            f.setJob(StationTask.SMELT);
            smelters.add(f);
        }
        int lights = com.jrpetty.mcassistant.entity.Fuel.burnersShareForTests(level, id);                  // [light470] not a torch in the stores: a few for those
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TORCH, 32));
        Villages.forgetStock();
        int before = com.jrpetty.mcassistant.entity.Fuel.burnersShareForTests(level, id);
        boolean idle = smelters.get(0).burnCharcoal();
        com.jrpetty.mcassistant.entity.Restore.darkForTests(id, 100);                                     // [light473] the same, with a hundred lamp places dark
        int dark = com.jrpetty.mcassistant.entity.Fuel.burnersShareForTests(level, id);
        com.jrpetty.mcassistant.entity.Restore.darkForTests(id, 0);
        helper.assertTrue(dark > 0 && dark <= 41, "charcoal burnt for the dark houses, with thirty-two torches in the stores: " + dark);
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.RAW_IRON, 32));
        Villages.forgetStock();
        int share = com.jrpetty.mcassistant.entity.Fuel.burnersShareForTests(level, id);
        boolean first = smelters.get(1).burnCharcoal();
        for (int i = 2; i < 5; i++) smelters.get(i).burnCharcoal();
        Villages.forgetStock();
        int left = com.jrpetty.mcassistant.entity.Market.stock(level, id, logs);
        int over = com.jrpetty.mcassistant.entity.Fuel.burnersShareForTests(level, id);
        Kit.log("[VT] if51 " + Villages.headcount(id) + " folk, " + stored + " logs (the houses' half " + keep + "): share " + before + " with no iron, " + share
            + " with it; burning " + idle + ", " + first + "; logs left " + left + ", share left " + over + "; " + smelters.get(1).debugLine());
        helper.assertTrue(stored <= keep, "a town short of timber: " + stored + " of " + keep);
        helper.assertTrue(lights > 0 && lights <= 16, "a few for the lights, with no torches in the stores: " + lights);
        helper.assertTrue(before == 0 && !idle, "nothing burnt with no iron waiting: " + before);
        helper.assertTrue(share >= 10 && first, "a share with iron waiting: " + share);
        helper.assertTrue(stored - left == share && over == 0, "the day's share and no more: " + (stored - left) + " of " + share + ", " + over + " left");
        helper.assertTrue(left >= 128, "never the last of them: " + left);
        helper.succeed();
    }

    /** [soil464] A building put up on an old field: a few blocks of ploughland and the field's water on its floor are dug and baled out, and its furniture left. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if52_the_field_indoors")
    public static void if52_the_field_indoors(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6292000, 4);
        Villages.Village v = Villages.get(id);
        BlockPos on = Kit.surface(level, v.centre().getX(), v.centre().getZ() + 22);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "tavern", on, net.minecraft.core.Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        com.jrpetty.mcassistant.village.Ledger.built(id, "tavern", on, net.minecraft.core.Direction.NORTH);
        var b = new com.jrpetty.mcassistant.village.Ledger.Building("tavern", on, net.minecraft.core.Direction.NORTH);
        java.util.List<BlockPos> free = new java.util.ArrayList<>();
        for (BlockPos q : BlockPos.betweenClosed(on.offset(-4, 0, -4), on.offset(4, 0, 4))) {
            if (level.getBlockState(q).isAir() && level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, q.getX(), q.getZ()) > q.getY() + 2
                && level.getBlockState(q.below()).is(net.minecraft.tags.BlockTags.PLANKS)) free.add(q.immutable());
        }
        helper.assertTrue(free.size() >= 12, "open floor in it: " + free.size());
        boolean clean = com.jrpetty.mcassistant.entity.ClearFloor.twiceForTests(level, v, b);
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> was = new java.util.HashMap<>();
        for (BlockPos q : BlockPos.betweenClosed(on.offset(-5, 0, -5), on.offset(5, 5, 5))) was.put(q.immutable(), level.getBlockState(q));
        for (int i = 0; i < 5; i++) level.setBlock(free.get(i), net.minecraft.world.level.block.Blocks.FARMLAND.defaultBlockState(), 2 | 16);
        level.setBlock(free.get(free.size() - 1), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 2 | 16);
        // [wet478] And more of it where a cask of the tavern's own should stand.
        BlockPos cask = null;
        for (BlockPos q : BlockPos.betweenClosed(on.offset(-4, 0, -4), on.offset(4, 0, 4))) {
            if (cask == null && level.getBlockState(q).is(net.minecraft.world.level.block.Blocks.BARREL) && level.getBlockState(q.above()).isAir()) cask = q.immutable();
        }
        helper.assertTrue(cask != null, "a cask in the tavern");
        was.remove(cask);
        level.setBlock(cask, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 2 | 16);
        final BlockPos stood = cask;
        // [furnish480] And ploughland where another goes.
        BlockPos second = null;
        for (BlockPos q : BlockPos.betweenClosed(on.offset(-4, 0, -4), on.offset(4, 0, 4))) {
            if (second == null && level.getBlockState(q).is(net.minecraft.world.level.block.Blocks.BARREL) && level.getBlockState(q.above()).isAir()) second = q.immutable();
        }
        helper.assertTrue(second != null, "a second cask in the tavern");
        was.remove(second);
        level.setBlock(second, net.minecraft.world.level.block.Blocks.FARMLAND.defaultBlockState(), 2 | 16);
        final BlockPos ploughed = second;
        int rounds = 0;
        while (rounds < 6 && com.jrpetty.mcassistant.entity.ClearFloor.twiceForTests(level, v, b)) rounds++;
        final int went = rounds;
        helper.runAfterDelay(100, () -> {
            java.util.List<String> off = new java.util.ArrayList<>();
            for (var e : was.entrySet()) {
                var now = level.getBlockState(e.getKey());
                if (!now.is(e.getValue().getBlock())) off.add(e.getKey().toShortString() + " " + now.getBlock().getDescriptionId());
            }
            Kit.log("[VT] if52 as built, anything to dig: " + clean + "; then " + went + " more visits; not as it was: " + off);
            helper.assertTrue(level.getFluidState(stood).isEmpty(), "no water where the cask stood: " + level.getBlockState(stood));
            helper.assertTrue(!level.getBlockState(ploughed).is(net.minecraft.world.level.block.Blocks.FARMLAND), "nor ploughland where the other did: " + level.getBlockState(ploughed));
            helper.assertTrue(!clean, "nothing to dig in a sound one");
            helper.assertTrue(off.isEmpty(), "the field out of it and nothing else touched: " + off);
            helper.succeed();
        });
    }

    /** [ledge464] Nobody is set down for a town on a ledge: the top of a pillar or a strip half way up a cliff is no open ground, a meadow is. */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "if53_no_ledge_to_start_from")
    public static void if53_no_ledge_to_start_from(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 6296000;
        Kit.hold(level, x, Z, 32);
        Kit.prepare(level, x, Z, 32);
        BlockPos on = Kit.surface(level, x, Z);
        boolean meadow = com.jrpetty.mcassistant.entity.StuckSpots.openGroundForTests(level, on.offset(-20, 0, 0));
        // A strip ten long and two wide, five up, with a cliff behind it.
        for (int dx = 0; dx < 10; dx++) {
            for (int dy = 0; dy < 10; dy++) {
                level.setBlock(on.offset(dx, dy, 2), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2 | 16);
                if (dy < 5) for (int dz = 0; dz < 2; dz++) level.setBlock(on.offset(dx, dy, dz), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2 | 16);
            }
        }
        boolean ledge = com.jrpetty.mcassistant.entity.StuckSpots.openGroundForTests(level, on.offset(4, 5, 0));
        Kit.log("[VT] if53 a meadow is open ground " + meadow + ", a ledge " + ledge);
        helper.assertTrue(meadow, "a meadow is open ground");
        helper.assertTrue(!ledge, "a ledge is not");
        helper.succeed();
    }

    /**
     * [fire465] A town short of bars, its smelters with iron to run: kept to their furnaces while there is anything to burn (timber to spare, or fuel in
     * the smelter's own pack), and hands like any other with nothing to burn, or with bars enough in the stores.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if54_kept_at_the_furnace")
    public static void if54_kept_at_the_furnace(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 3 + 3600);
        UUID id = town(helper, level, 6304000, 6);
        Villages.Village v = Villages.get(id);
        VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(0);
        f.getInventoryItems().clear();
        f.setJob(StationTask.SMELT);
        f.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.RAW_IRON, 32));
        Villages.forgetStock();
        boolean cold = com.jrpetty.mcassistant.entity.SmelterFuel.fireForTests(level, f);
        f.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG, 4));
        boolean own = com.jrpetty.mcassistant.entity.SmelterFuel.fireForTests(level, f);
        f.emptyOfForTests(s -> s.is(net.minecraft.tags.ItemTags.LOGS));
        for (int i = 0; i < 4; i++) com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COAL, 64));
        Villages.forgetStock();
        boolean coal = com.jrpetty.mcassistant.entity.SmelterFuel.fireForTests(level, f);
        boolean kept = com.jrpetty.mcassistant.entity.SmelterFuel.kept(level, f);
        for (int i = 0; i < 3; i++) com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 64));
        Villages.forgetStock();
        boolean plenty = com.jrpetty.mcassistant.entity.SmelterFuel.fireForTests(level, f);
        Kit.log("[VT] if54 a fire to be had: nothing to burn " + cold + ", fuel of its own " + own + ", coal in the stores " + coal + " (kept " + kept + "), and with bars enough " + plenty);
        helper.assertTrue(!cold, "with nothing to burn it is a hand like any other");
        helper.assertTrue(own && coal && kept, "something to burn, and it is kept at its furnace: " + own + ", " + coal + ", " + kept);
        helper.assertTrue(!plenty, "and not with bars enough in the stores");
        helper.succeed();
    }

    /**
     * if55: [raise466] a builder taken to its bed with a house in its hands: the blocks it drew are in the stores and the post is free for
     * the next hand within a second (a new town's half-built house waited from ten in the morning till the next evening).
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if55_ill_builder_hands_on")
    public static void if55_ill_builder_hands_on(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 3 + 3600);
        UUID id = town(helper, level, 6308000, 6);
        VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(0);
        BlockPos bed = f.blockPosition().east(6);
        level.setBlock(bed, net.minecraft.world.level.block.Blocks.RED_BED.defaultBlockState()
            .setValue(net.minecraft.world.level.block.BedBlock.FACING, net.minecraft.core.Direction.EAST), 2);
        level.setBlock(bed.east(), net.minecraft.world.level.block.Blocks.RED_BED.defaultBlockState()
            .setValue(net.minecraft.world.level.block.BedBlock.FACING, net.minecraft.core.Direction.EAST)
            .setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD), 2);
        helper.assertTrue(f.claimBedNear(bed.east()), "a bed of its own");
        f.getInventoryItems().clear();
        f.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
        Villages.crewForTests(id, f.getUUID(), "house", level.getGameTime());
        Villages.forgetStock();
        int before = com.jrpetty.mcassistant.entity.Market.stock(level, id, s -> s.is(net.minecraft.world.item.Items.COBBLESTONE));
        com.jrpetty.mcassistant.entity.Health.catchForTests(f, "the damp");      // (a cold goes to its own bed; only the infirmary takes a wound)
        com.jrpetty.mcassistant.entity.Health.layUpForTests(f, 6000, "cold");
        helper.runAfterDelay(30, () -> {
            Villages.forgetStock();
            boolean lead = Villages.holdsTheLead(id, f.getUUID(), level.getGameTime());
            int after = com.jrpetty.mcassistant.entity.Market.stock(level, id, s -> s.is(net.minecraft.world.item.Items.COBBLESTONE));
            Kit.log("[VT] if55 the lead still its own " + lead + "; stone in the stores " + before + " then " + after + "; in its pack "
                + f.countCarried(s -> s.is(net.minecraft.world.item.Items.COBBLESTONE)) + "; its bed " + com.jrpetty.mcassistant.entity.Health.bedForTests(f));
            helper.assertTrue(!lead, "the post free for the next hand");
            helper.assertTrue(after - before == 64, "and its load in the stores: " + before + " then " + after);
            helper.succeed();
        });
    }

    /**
     * [raise466] Two askers pulling at one pair of legs out of everybody's sight: the works that called it sends it to its tree, and something else, a
     * moment after, to a stop ten blocks short of it, each stopping the other's walk. It gets there all the same. (Its journey began again with every
     * ask: it stood where it was the better part of an hour.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 900, batch = "if56_two_askers_one_road")
    public static void if56_two_askers_one_road(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6328000, 8);
        com.jrpetty.mcassistant.entity.Busywork.ENABLED = false;              // (two askers, not a third: a stroll of its own, as no hand at work has)
        com.jrpetty.mcassistant.entity.FolkLod.liveForTests(true);
        VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(3);
        BlockPos[] ends = { null, null };
        int[] out = { -1 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 40 || out[0] >= 0) return;
            f.setAutonomous(false);
            f.clearQueue();
            if (ends[0] == null) {
                if (!f.onGround()) return;
                ends[0] = f.blockPosition().offset(0, 0, 30);
                ends[1] = f.blockPosition().offset(3, 0, 20);
            }
            double left = Math.sqrt(f.blockPosition().distSqr(ends[0]));
            if (left <= 12.0 || t > 840) {
                out[0] = (int) t;
                com.jrpetty.mcassistant.entity.FolkLod.liveForTests(false);
                Kit.log("[VT] if56 " + Math.round(left) + " blocks short of it after " + (t - 40) + " ticks");
                helper.assertTrue(left <= 12.0, "it never got there, asked for by two: " + Math.round(left) + " blocks off");
                helper.succeed();
                return;
            }
            if (t % 10 == 0) {
                BlockPos to = ends[(int) (t / 10 % 2)];
                f.getNavigation().stop();
                f.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1.0D);
            }
        });
    }

    /** [doors474] The lower half of a stamped house's own front door. */
    private static BlockPos frontDoor(ServerLevel level, BlockPos home) {
        for (BlockPos q : BlockPos.betweenClosed(home.offset(-5, 0, -5), home.offset(5, 1, 5))) {
            if (level.getBlockState(q).getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                && level.getBlockState(q.above()).getBlock() instanceof net.minecraft.world.level.block.DoorBlock) return q.immutable();
        }
        return null;
    }

    /**
     * [doors474] A house put up on an old field: a row of the field's posts across its front room, one with the field's torch on it, ploughland with
     * carrots on it in a corner, and a bed of the household's right inside the door. All of it out, to the stores, and the house as it was built.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "if58_posts_out_of_the_house")
    public static void if58_posts_out_of_the_house(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6340000, 4);
        Villages.Village v = Villages.get(id);
        BlockPos home = Kit.surface(level, v.centre().getX() - 30, v.centre().getZ() + 30);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", home, net.minecraft.core.Direction.SOUTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        com.jrpetty.mcassistant.village.Ledger.built(id, "house", home, net.minecraft.core.Direction.SOUTH);
        com.jrpetty.mcassistant.entity.Homes.tickForTests(level, v);
        BlockPos door = frontDoor(level, home);
        helper.assertTrue(door != null, "the house's door");
        net.minecraft.core.Direction in = null;
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            if (level.getBlockState(door.relative(d)).isAir() && door.relative(d).distSqr(home) < door.distSqr(home)) in = d;
        }
        helper.assertTrue(in != null, "a floor inside the door");
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> was = new java.util.HashMap<>();
        for (BlockPos q : BlockPos.betweenClosed(home.offset(-4, 0, -4), home.offset(4, 3, 4))) was.put(q.immutable(), level.getBlockState(q));
        // A bed right inside the door, then the posts down the middle of the room, and the ploughland wherever there is floor left.
        BlockPos foot = door.relative(in), head = foot.relative(in);
        helper.assertTrue(level.getBlockState(head).isAir(), "room for a bed there");
        var bed = net.minecraft.world.level.block.Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING, in);
        level.setBlock(foot, bed, 2 | 16);
        level.setBlock(head, bed.setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD), 2 | 16);
        com.jrpetty.mcassistant.village.Ledger.note(id, "homebeds/" + home.asLong(), Long.toString(head.asLong()));
        int posts = 0, ploughed = 0;
        for (BlockPos q : was.keySet()) {
            if (q.getY() != home.getY() || !level.getBlockState(q).isAir() || Math.abs(q.getX() - home.getX()) > 2 || Math.abs(q.getZ() - home.getZ()) > 2) continue;
            if (!level.getBlockState(q.above()).isAir()) continue;
            if (posts < 4) {
                level.setBlock(q, net.minecraft.world.level.block.Blocks.OAK_FENCE.defaultBlockState(), 2 | 16);
                if (posts++ == 0) level.setBlock(q.above(), net.minecraft.world.level.block.Blocks.TORCH.defaultBlockState(), 2 | 16);
            } else if (ploughed++ < 2) {
                level.setBlock(q, (ploughed == 1 ? net.minecraft.world.level.block.Blocks.FARMLAND : net.minecraft.world.level.block.Blocks.RED_SAND).defaultBlockState(), 2 | 16);
                if (ploughed == 1) level.setBlock(q.above(), net.minecraft.world.level.block.Blocks.CARROTS.defaultBlockState(), 2 | 16);
            }
        }
        helper.assertTrue(posts == 4 && ploughed >= 2, "room for the field in it: " + posts + " posts, " + ploughed);
        int fences = com.jrpetty.mcassistant.entity.Market.stockOfForTests(level, id, net.minecraft.world.item.Items.OAK_FENCE);
        int beds = com.jrpetty.mcassistant.entity.Market.stockOfForTests(level, id, net.minecraft.world.item.Items.RED_BED);
        com.jrpetty.mcassistant.entity.ClearFloor.resetForTests();
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        for (int i = 0; i < 20; i++) com.jrpetty.mcassistant.entity.ClearFloor.tickForTests(level, v);
        int got = com.jrpetty.mcassistant.entity.Market.stockOfForTests(level, id, net.minecraft.world.item.Items.OAK_FENCE) - fences;
        int bedsIn = com.jrpetty.mcassistant.entity.Market.stockOfForTests(level, id, net.minecraft.world.item.Items.RED_BED) - beds;   // (at once: somebody in a tent has it by and by)
        helper.runAfterDelay(40, () -> {
            java.util.List<String> off = new java.util.ArrayList<>();
            for (var e : was.entrySet()) {
                var now = level.getBlockState(e.getKey());
                if (!now.is(e.getValue().getBlock())) off.add(e.getKey().subtract(home).toShortString() + " " + now.getBlock().getDescriptionId());
            }
            Kit.log("[VT] if58 fences back " + got + ", beds back " + bedsIn + "; not as it was: " + off);
            helper.assertTrue(off.isEmpty(), "the house as it was built: " + off);
            helper.assertTrue(got == 4 && bedsIn == 1, "what was in the way put in the stores: " + got + " fences, " + bedsIn + " beds");
            helper.succeed();
        });
    }

    /**
     * [doors474] A field laid up to an inn's door: its furrows across the way in and its water hole on the doorstep, water over the floor inside. The
     * hole is filled, the way dug, and folk walk in; and no farmer breaks ground or pours water there again, nor on the floor, nor on a street.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if59_a_field_at_the_door")
    public static void if59_a_field_at_the_door(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6344000, 4);
        Villages.Village v = Villages.get(id);
        BlockPos home = Kit.surface(level, v.centre().getX() - 30, v.centre().getZ() + 30);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", home, net.minecraft.core.Direction.SOUTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        com.jrpetty.mcassistant.village.Ledger.built(id, "house", home, net.minecraft.core.Direction.SOUTH);
        var b = new com.jrpetty.mcassistant.village.Ledger.Building("house", home, net.minecraft.core.Direction.SOUTH);
        com.jrpetty.mcassistant.entity.DoorWays.Door door = com.jrpetty.mcassistant.entity.DoorWays.doorsOf(level, b).get(0);
        BlockPos step = door.pos().relative(door.out());
        net.minecraft.core.Direction side = door.out().getClockWise();
        // The field's ground a block over the doorstep's, as on a slope: ploughed right up to the wall, its hole before the door.
        for (int k = 1; k <= 6; k++) {
            for (int a = -3; a <= 3; a++) {
                BlockPos q = door.pos().relative(door.out(), k).relative(side, a);
                level.setBlock(q, net.minecraft.world.level.block.Blocks.FARMLAND.defaultBlockState(), 2 | 16);
                level.setBlock(q.above(), net.minecraft.world.level.block.Blocks.WHEAT.defaultBlockState(), 2 | 16);
            }
        }
        level.setBlock(step.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
        level.setBlock(step, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 3);
        for (int i = 0; i < 64; i++) com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT));
        boolean before = com.jrpetty.mcassistant.entity.DoorWays.walkable(level, door) && level.getFluidState(step).isEmpty();
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        int[] visits = { 0 };
        for (int i = 0; i < 12 && com.jrpetty.mcassistant.entity.DoorWays.mend(level, v, door, 8) == 1; i++) visits[0]++;
        helper.runAfterDelay(200, () -> {
            boolean wet = false;
            for (BlockPos q : BlockPos.betweenClosed(door.pos().offset(-6, -1, -6), door.pos().offset(6, 3, 6))) if (!level.getFluidState(q).isEmpty()) wet = true;
            boolean walk = com.jrpetty.mcassistant.entity.DoorWays.walkable(level, door);
            BlockPos street = null, open = null;
            for (int o = -24; o <= 24 && street == null; o++) {
                BlockPos q = Kit.surface(level, v.centre().getX() + 15, v.centre().getZ() + o).below();
                if (com.jrpetty.mcassistant.entity.TownBlocks.zone(level, v, q.above()) == com.jrpetty.mcassistant.entity.TownBlocks.Zone.ROAD) street = q;
            }
            for (int o = 60; o <= 90 && open == null; o++) {
                BlockPos q = Kit.surface(level, v.centre().getX() + o, v.centre().getZ() + 33).below();
                if (com.jrpetty.mcassistant.entity.TownBlocks.zone(level, v, q.above()) == com.jrpetty.mcassistant.entity.TownBlocks.Zone.OPEN) open = q;
            }
            boolean floor = com.jrpetty.mcassistant.entity.TownBlocks.fieldGround(level, home.below());
            boolean doorstep = com.jrpetty.mcassistant.entity.TownBlocks.fieldGround(level, step.below());
            boolean pour = com.jrpetty.mcassistant.entity.TownBlocks.fieldWaterGround(level, step.relative(side).below());
            boolean road = street != null && com.jrpetty.mcassistant.entity.TownBlocks.fieldGround(level, street);
            boolean far = open != null && com.jrpetty.mcassistant.entity.TownBlocks.fieldWaterGround(level, open);
            Kit.log("[VT] if59 walkable before " + before + ", after " + visits[0] + " visits " + walk + ", wet " + wet + "; ground for a field: floor " + floor
                + ", doorstep " + doorstep + ", water beside it " + pour + ", street " + (street == null ? "none" : road) + ", open ground " + (open == null ? "none" : far));
            helper.assertTrue(!before, "shut at first");
            helper.assertTrue(walk && !wet, "the way in dug and dry: walkable " + walk + ", wet " + wet);
            helper.assertTrue(!floor && !doorstep && !pour, "no field indoors or at the door");
            helper.assertTrue(street != null && !road, "nor on a street");
            helper.assertTrue(open != null && far, "but out on open ground");
            helper.succeed();
        });
    }

    /** [street481] Ripe wheat on an old furrow across a street: reaped, and the ground given back, plain earth. Out on open ground: reaped and sown again. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if63_furrows_off_the_street")
    public static void if63_furrows_off_the_street(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6372000, 4);
        Villages.Village v = Villages.get(id);
        BlockPos street = null, open = null;
        for (int o = -24; o <= 24 && street == null; o++) {
            BlockPos q = Kit.surface(level, v.centre().getX() + 15, v.centre().getZ() + o).below();
            if (com.jrpetty.mcassistant.entity.TownBlocks.zone(level, v, q.above()) == com.jrpetty.mcassistant.entity.TownBlocks.Zone.ROAD) street = q;
        }
        for (int o = 60; o <= 90 && open == null; o++) {
            BlockPos q = Kit.surface(level, v.centre().getX() + o, v.centre().getZ() + 33).below();
            if (com.jrpetty.mcassistant.entity.TownBlocks.zone(level, v, q.above()) == com.jrpetty.mcassistant.entity.TownBlocks.Zone.OPEN) open = q;
        }
        helper.assertTrue(street != null && open != null, "a street and open ground: " + street + ", " + open);
        VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(0);
        var goal = new com.jrpetty.mcassistant.entity.goal.FarmGoal(f);
        var ripe = ((net.minecraft.world.level.block.CropBlock) net.minecraft.world.level.block.Blocks.WHEAT).getStateForAge(7);
        for (BlockPos q : new BlockPos[]{ street, open }) {
            level.setBlock(q, net.minecraft.world.level.block.Blocks.FARMLAND.defaultBlockState(), 2 | 16);
            level.setBlock(q.above(), ripe, 2 | 16);
            f.insertGiven(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT_SEEDS, 4));
            goal.reapForTests(q.above());
        }
        var road = level.getBlockState(street);
        var field = level.getBlockState(open);
        boolean sown = level.getBlockState(open.above()).is(net.minecraft.world.level.block.Blocks.WHEAT);
        Kit.log("[VT] if63 the street's furrow " + road + " under " + level.getBlockState(street.above()) + "; the field's " + field + ", sown again " + sown);
        helper.assertTrue(road.is(net.minecraft.world.level.block.Blocks.DIRT) && level.getBlockState(street.above()).isAir(), "the street given back");
        helper.assertTrue(field.is(net.minecraft.world.level.block.Blocks.FARMLAND) && sown, "the field sown again");
        helper.succeed();
    }

    /**
     * [rim482] A hand in a pit three deep with nothing but a tree's leaves over it is set up on the pit's rim. (The top of its column was the floor it
     * stood on, and it was "brought up" to where it was, again and again.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if64_rim")
    public static void if64_out_of_a_pit_under_leaves(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6380000, 4);
        Villages.Village v = Villages.get(id);
        BlockPos top = Kit.surface(level, v.centre().getX() + 70, v.centre().getZ() + 33);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            for (int dy = -4; dy <= 6; dy++) level.setBlock(top.offset(dx, dy, dz), (dy >= 0 || dy > -4 && dx == 0 && dz == 0
                ? net.minecraft.world.level.block.Blocks.AIR : net.minecraft.world.level.block.Blocks.DIRT).defaultBlockState(), 2);
            if (Math.abs(dx) < 2 && Math.abs(dz) < 2) level.setBlock(top.offset(dx, 0, dz), net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState()
                .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true), 2);
        }
        VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(0);
        f.getNavigation().stop();
        f.teleportTo(top.getX() + 0.5, top.getY() - 3, top.getZ() + 0.5);
        f.setOnGround(true);
        boolean out = com.jrpetty.mcassistant.entity.StuckSpots.outOfThePocketForTests(level, f);
        Kit.log("[VT] if64 the pit's floor at " + top.below(3).toShortString() + ", up at " + f.blockPosition().toShortString() + ": " + out);
        helper.assertTrue(out && f.blockPosition().getY() == top.getY(), "up on the rim: " + f.blockPosition().toShortString() + " from " + top.below(3).toShortString());
        helper.succeed();
    }

    /** [post483] On the chest at the foot of some steps, a rail over its head: set on the ground beside, not up on the rail (to fall off it on to the chest again). */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if66_post")
    public static void if66_not_up_on_a_post(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6396000, 4);
        Villages.Village v = Villages.get(id);
        BlockPos top = Kit.surface(level, v.centre().getX() + 70, v.centre().getZ() + 33);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = -4; dy <= 6; dy++)
            level.setBlock(top.offset(dx, dy, dz), (dy >= 0 ? net.minecraft.world.level.block.Blocks.AIR : net.minecraft.world.level.block.Blocks.DIRT).defaultBlockState(), 2);
        level.setBlock(top.below(2), net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 2);
        level.setBlock(top.below(), net.minecraft.world.level.block.Blocks.OAK_FENCE.defaultBlockState(), 2);
        VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(0);
        f.getNavigation().stop();
        f.teleportTo(top.getX() + 0.5, top.getY() - 2 + 0.875, top.getZ() + 0.5);
        f.setOnGround(true);
        boolean out = com.jrpetty.mcassistant.entity.StuckSpots.outOfThePocketForTests(level, f);
        Kit.log("[VT] if66 on the chest at " + top.below(2).toShortString() + ", set at " + f.blockPosition().toShortString() + ": " + out);
        helper.assertTrue(out && f.blockPosition().getY() == top.getY() && !f.blockPosition().equals(top), "on the ground beside: " + f.blockPosition().toShortString()
            + ", the rail's top " + top.toShortString());
        helper.succeed();
    }

    /**
     * [aside484] A park the town set out, and a building put down in the middle of it: the edge of the town is not looked for on ground set aside, the park
     * that was built on is let go, and the match is on open ground, not in the cells under the roof.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if68_park")
    public static void if68_a_jail_in_the_park(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6428000, 6);
        Villages.Village v = Villages.get(id);
        BlockPos c = v.centre();
        int y = Kit.surface(level, c.getX() + 31, c.getZ()).getY();
        var park = new com.jrpetty.mcassistant.entity.GreatParks.Green(com.jrpetty.mcassistant.entity.GreatParks.MID, c.getX() + 20, c.getZ() - 10, c.getX() + 41, c.getZ() + 11, y - 1,
            net.minecraft.core.Direction.WEST);
        com.jrpetty.mcassistant.entity.GreatParks.addForTests(id, park);
        com.jrpetty.mcassistant.entity.SiteClaims.claim(id, "park", park.x0(), park.z0(), park.x1(), park.z1());
        boolean aside = com.jrpetty.mcassistant.entity.AgeSites.setAside(id, c.getX() + 36, c.getZ() - 4, c.getX() + 46, c.getZ() + 6);
        boolean clear = com.jrpetty.mcassistant.entity.AgeSites.setAside(id, c.getX() - 46, c.getZ() - 4, c.getX() - 36, c.getZ() + 6);
        BlockPos jail = new BlockPos(c.getX() + 31, y, c.getZ() + 2);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "jailhouse", jail, net.minecraft.core.Direction.WEST, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        com.jrpetty.mcassistant.village.Ledger.built(id, "jailhouse", jail, net.minecraft.core.Direction.WEST);
        com.jrpetty.mcassistant.entity.GreatParks.builtUponForTests(level, v);
        int parks = com.jrpetty.mcassistant.entity.GreatParks.greens(id).size();
        boolean after = com.jrpetty.mcassistant.entity.AgeSites.setAside(id, c.getX() + 36, c.getZ() - 4, c.getX() + 46, c.getZ() + 6);
        BlockPos green = com.jrpetty.mcassistant.entity.Clubs.greenForTests(level, v);
        var in = com.jrpetty.mcassistant.entity.TownBlocks.buildingAt(level, v, green);
        Kit.log("[VT] if68 set aside " + aside + ", the other side " + clear + "; parks after the jail " + parks + ", still set aside " + after + "; the green at "
            + green.toShortString() + " in " + (in == null ? "nothing" : in.structure()) + ", heart " + c.toShortString());
        helper.assertTrue(aside, "a park's ground is set aside");
        helper.assertTrue(!clear, "and the other side of the town is not");
        helper.assertTrue(parks == 0 && !after, "a park built on is let go, and its ground with it: " + parks + " " + after);
        helper.assertTrue(in == null, "the match not in a building: " + green.toShortString());
        helper.succeed();
    }

    /** [refit484] A town with no money for its small works: a new look not begun waits for it, and one half on has a hand called to it all the same. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if70_refit")
    public static void if70_half_a_renovation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6468000, 16);
        Villages.Village v = Villages.get(id);
        BlockPos at = Kit.surface(level, v.centre().getX() + 20, v.centre().getZ() + 4);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", at, net.minecraft.core.Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        com.jrpetty.mcassistant.village.Ledger.built(id, "house", at, net.minecraft.core.Direction.NORTH);
        for (int dy = 1; dy <= 3; dy++) for (int d = -3; d <= 3; d++) level.setBlock(at.offset(d, dy, 0), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        for (int dy = 1; dy <= 3; dy++) for (int dx = -6; dx <= 6; dx++) level.setBlock(at.offset(dx, dy, 3), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        var house = new com.jrpetty.mcassistant.village.Ledger.Building("house", at, net.minecraft.core.Direction.NORTH);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        com.jrpetty.mcassistant.entity.TownBudget.smallWorksForTests(id, true);
        try {
            int cold = com.jrpetty.mcassistant.entity.Renovation.renovate(level, v, house, 12, false);
            BlockPos before = com.jrpetty.mcassistant.entity.Renovation.handForTests(level, id);
            com.jrpetty.mcassistant.village.Ledger.note(id, "renobegun/" + at.asLong(), "1");
            int warm = com.jrpetty.mcassistant.entity.Renovation.renovate(level, v, house, 12, false);
            BlockPos after = com.jrpetty.mcassistant.entity.Renovation.handForTests(level, id);
            Kit.log("[VT] if70 a wall out of the house at " + at.toShortString() + ": not begun " + cold + ", a hand to " + before + "; half on " + warm + ", a hand to " + after);
            helper.assertTrue(before == null, "nobody called to a new look with no money for it: " + before);
            helper.assertTrue(after != null && after.closerThan(at, 12), "a hand called to the one half on: " + after);
            helper.assertTrue(com.jrpetty.mcassistant.entity.Renovation.surveyForTests(level, v).contains(at), "and it is on the town's list till it is done");
        } finally {
            com.jrpetty.mcassistant.entity.TownBudget.smallWorksForTests(id, null);
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        }
        helper.succeed();
    }

    /**
     * [lamps484][smith486] The smith's turn for the lamps: with the watch wanting nothing, turn about with its own work, and only while the houses want
     * them; four at a time; and it is left at its anvil by the town's works while they wait.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if71_lamps")
    public static void if71_a_turn_for_the_lamps(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6488000, 4);
        Villages.Village v = Villages.get(id);
        Villages.ageForTests(id, Villages.Age.IRON);
        com.jrpetty.mcassistant.entity.Crafts.resetForTests();
        VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(0);
        f.setStation(v.centre(), com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.SMITH);
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 64));
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK, 16));
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TORCH, 64));
        Villages.forgetStock();
        java.util.function.IntSupplier lamps = () -> com.jrpetty.mcassistant.entity.Market.stock(level, id, s -> s.is(net.minecraft.world.item.Items.LANTERN));
        com.jrpetty.mcassistant.entity.Restore.darkForTests(id, 0);
        boolean free = !com.jrpetty.mcassistant.entity.Crafts.anvilWaitsForTests(level, f);
        com.jrpetty.mcassistant.entity.Crafts.now(f, level, v);
        int none = lamps.getAsInt();
        com.jrpetty.mcassistant.entity.Restore.darkForTests(id, 20);
        boolean waits = com.jrpetty.mcassistant.entity.Crafts.anvilWaitsForTests(level, f);
        String kept = com.jrpetty.mcassistant.entity.TownJobs.keptForTests(level, id, f, "wall");
        java.util.List<Integer> by = new java.util.ArrayList<>();
        for (int i = 0; i < 4; i++) { com.jrpetty.mcassistant.entity.Crafts.now(f, level, v); by.add(lamps.getAsInt()); }
        Kit.log("[VT] if71 lanterns with none wanted " + none + "; twenty wanted, after each of four turns " + by + "; kept from the wall: " + kept + "; waits " + free + "/" + waits);
        helper.assertTrue(none == 0 && free, "no lamps wanted, none made, and nothing keeps the smith: " + none);
        helper.assertTrue(by.get(0) == 4 && by.get(1) < 8 && by.get(2) >= 8, "four lanterns in every other turn: " + by);
        helper.assertTrue(waits && kept.equals("the anvil first"), "the smith left at the anvil while they wait: " + kept);
        // [lamp493] None dark, but twenty places that do with a torch: made for with iron in hand, and not with the last few bars.
        com.jrpetty.mcassistant.entity.Restore.darkForTests(id, 0);
        com.jrpetty.mcassistant.entity.Restore.torchlitForTests(id, 20);
        com.jrpetty.mcassistant.entity.Crafts.resetForTests();
        int before = lamps.getAsInt();
        com.jrpetty.mcassistant.entity.Crafts.now(f, level, v);
        int poor = lamps.getAsInt() - before;
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 64));
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 64));
        Villages.forgetStock();
        com.jrpetty.mcassistant.entity.Crafts.resetForTests();
        com.jrpetty.mcassistant.entity.Crafts.now(f, level, v);
        int rich = lamps.getAsInt() - before - poor;
        com.jrpetty.mcassistant.entity.Restore.torchlitForTests(id, 0);
        Kit.log("[VT] if71 twenty lamp places lit by a torch: " + poor + " lanterns made with few bars, " + rich + " with plenty");
        helper.assertTrue(poor == 0 && rich == 4, "lanterns for the places with a torch, when there is iron: " + poor + ", " + rich);
        helper.succeed();
    }

    /** [footing484] A bell tower set two blocks down at the side of a level square: the levelling crew leaves its footings to it. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "if72_footing")
    public static void if72_the_towers_own_footing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        UUID id = town(helper, level, 6508000, 4);
        Villages.Village v = Villages.get(id);
        com.jrpetty.mcassistant.entity.TownPlain.madeForTests(level, v, 30);
        BlockPos at = v.centre().offset(-8, -2, 0);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            for (int y = 0; y < 2; y++) level.setBlock(at.offset(dx, y, dz), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
            level.setBlock(at.offset(dx, -1, dz), net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState(), 2);
        }
        int open = com.jrpetty.mcassistant.entity.TownPlain.recheckForTests(level, id);
        com.jrpetty.mcassistant.entity.TownPlain.madeForTests(level, v, 30);
        com.jrpetty.mcassistant.village.Ledger.built(id, "belltower", at, net.minecraft.core.Direction.EAST);
        int built = com.jrpetty.mcassistant.entity.TownPlain.recheckForTests(level, id);
        Kit.log("[VT] if72 a pit five across by the square, two deep: " + open + " columns to fill; with the bell tower's footing in it, " + built);
        helper.assertTrue(open >= 20, "a pit in the square is the crew's to fill: " + open);
        helper.assertTrue(built == 0, "and a building's footing is not: " + built);
        helper.succeed();
    }

    /** [colony485] A board put up three blocks under the square on its low side: moved up onto it, and the courtyard laid at the square's level. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if73_sunk")
    public static void if73_a_board_under_the_square(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6528000, 4);
        Villages.Village v = Villages.get(id);
        BlockPos c = v.centre();
        int floor = Kit.surface(level, c.getX() + 5, c.getZ() + 9).getY();
        var air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        BlockPos old = com.jrpetty.mcassistant.entity.VillageBoards.boardOf(id);
        if (old != null) {
            for (int dx = -14; dx <= 14; dx++) for (int dz = -14; dz <= 14; dz++) for (int dy = 0; dy <= 7; dy++) {
                BlockPos q = old.offset(dx, dy, dz);
                if (level.getBlockState(q).getBlock() instanceof com.jrpetty.mcassistant.block.VillageBoardBlock) level.setBlock(q, air, 2);
            }
            com.jrpetty.mcassistant.entity.VillageBoards.gone(level, old);
        }
        // The low side: three down from ten blocks east of the heart.
        for (int x = c.getX() + 15; x <= c.getX() + 30; x++) for (int z = c.getZ() - 20; z <= c.getZ() + 20; z++) {
            for (int k = 1; k <= 3; k++) level.setBlock(new BlockPos(x, floor - k, z), air, 2);
            level.setBlock(new BlockPos(x, floor - 4, z), net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState(), 2);
        }
        BlockPos low = new BlockPos(c.getX() + 17, floor - 2, c.getZ() - 11);
        com.jrpetty.mcassistant.block.VillageBoardBlock.raise(level, low, net.minecraft.core.Direction.WEST, id);
        if (level.getBlockEntity(low) instanceof com.jrpetty.mcassistant.block.VillageBoardBlockEntity be) be.markRaised();
        com.jrpetty.mcassistant.entity.VillageBoards.known(level, low, id);
        com.jrpetty.mcassistant.village.Ledger.note(id, com.jrpetty.mcassistant.entity.SquareMend.LEVEL, Integer.toString(floor - 1));
        BlockPos sunk = low.offset(-4, 0, 5);                              // the courtyard laid down there before it
        com.jrpetty.mcassistant.village.Ledger.built(id, "court", sunk, net.minecraft.core.Direction.EAST);
        BlockPos[] court = { null };
        helper.succeedWhen(() -> {
            court[0] = Villages.courtSiteForTests(level, id);
            BlockPos board = com.jrpetty.mcassistant.entity.VillageBoards.boardOf(id);
            Kit.log("[VT] if73 the square stands at y=" + floor + "; the board was at " + low.toShortString() + ", is at " + board + "; the courtyard goes at " + court[0]);
            helper.assertTrue(court[0] != null, "the courtyard has its place once the board is up");
            helper.assertTrue(board != null && board.getY() >= floor, "the board is up on the square: " + board);
            helper.assertTrue(court[0].getY() == floor, "and the courtyard is level with it: " + court[0]);
            helper.assertTrue(!(level.getBlockState(low).getBlock() instanceof com.jrpetty.mcassistant.block.VillageBoardBlock), "the old one is down");
            helper.assertTrue(com.jrpetty.mcassistant.village.Ledger.buildings(id).stream().noneMatch(b -> b.anchor().equals(sunk)),
                "and the courtyard down there is given up, to be laid again");
        });
    }

    /** [hill484] The high ground the stargazers keep their vigil on is levelled for houses: another is found, one that is there. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if69_hill")
    public static void if69_the_hill_dug_away(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6448000, 4);
        Villages.Village v = Villages.get(id);
        BlockPos c = v.centre();
        var dirt = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
        BlockPos one = Kit.surface(level, c.getX() + 24, c.getZ() + 4), two = Kit.surface(level, c.getX() - 24, c.getZ() - 4);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            for (int dy = 0; dy < 6; dy++) level.setBlock(one.offset(dx, dy, dz), dirt, 2);
            for (int dy = 0; dy < 3; dy++) level.setBlock(two.offset(dx, dy, dz), dirt, 2);
        }
        BlockPos first = com.jrpetty.mcassistant.entity.Beliefs.hillForTests(level, v), kept = com.jrpetty.mcassistant.entity.Beliefs.hillForTests(level, v);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 0; dy < 6; dy++)
            level.setBlock(one.offset(dx, dy, dz), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        BlockPos then = com.jrpetty.mcassistant.entity.Beliefs.hillForTests(level, v);
        Kit.log("[VT] if69 the hill at " + first + ", kept " + kept + "; dug away, " + then);
        helper.assertTrue(first != null && first.getY() == one.getY() + 6, "the higher of the two: " + first);
        helper.assertTrue(first.equals(kept), "kept while it stands");
        helper.assertTrue(then != null && then.getY() == two.getY() + 3, "the other one when it is gone: " + then);
        helper.succeed();
    }

    /** [bank483] A fisher in a boat with the bank's earth all round it and over its head: out of the boat and onto the grass, not dead in it. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if67_bank")
    public static void if67_a_boat_in_the_bank(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6408000, 4);
        Villages.Village v = Villages.get(id);
        BlockPos top = Kit.surface(level, v.centre().getX() + 70, v.centre().getZ() + 33);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = -3; dy <= 6; dy++)
            level.setBlock(top.offset(dx, dy, dz), (dy >= 0 ? net.minecraft.world.level.block.Blocks.AIR : net.minecraft.world.level.block.Blocks.DIRT).defaultBlockState(), 2);
        VillageFolkEntity f = (VillageFolkEntity) Villages.folkOf(id).get(0);
        f.getNavigation().stop();
        f.setHealth(f.getMaxHealth());
        net.minecraft.world.entity.vehicle.Boat boat = new net.minecraft.world.entity.vehicle.Boat(level, top.getX() + 0.5, top.getY() - 2, top.getZ() + 0.5);
        level.addFreshEntity(boat);
        boolean aboard = f.startRiding(boat, true);
        float was = f.getHealth();
        helper.runAfterDelay(60, () -> {
            boat.discard();
            Kit.log("[VT] if67 aboard " + aboard + " in the earth at " + top.below(2).toShortString() + "; three seconds on alive " + f.isAlive() + ", health "
                + was + " and " + f.getHealth() + ", at " + f.blockPosition().toShortString());
            helper.assertTrue(aboard, "in the boat");
            helper.assertTrue(f.isAlive() && f.getHealth() > was * 0.7F, "out of it alive and well: " + f.getHealth() + " of " + was);
            helper.assertTrue(!f.isInWall(), "and not in the earth: " + f.blockPosition().toShortString());
            helper.succeed();
        });
    }

    /** [dip482] A folk that steps off a bank over deep water goes in, and is not set back on the bank to step off it again; one over a deadly drop is caught. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if65_dip")
    public static void if65_into_the_lake_not_back_on_the_bank(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6388000, 4);
        Villages.Village v = Villages.get(id);
        BlockPos at = Kit.surface(level, v.centre().getX() + 70, v.centre().getZ() + 33);
        for (int dx = -3; dx <= 12; dx++) for (int dz = -4; dz <= 4; dz++) for (int dy = 0; dy <= 24; dy++) {
            boolean bank = dx <= 0 && dy == 20, rim = dy <= 3 && (dx == -3 || dx == 6 || dx == 12 || Math.abs(dz) == 4);
            level.setBlock(at.offset(dx, dy, dz), (bank || rim ? net.minecraft.world.level.block.Blocks.STONE
                : dy <= 3 && dx < 6 ? net.minecraft.world.level.block.Blocks.WATER : net.minecraft.world.level.block.Blocks.AIR).defaultBlockState(), 2);
            if (dx == 12 && dy == 20 || dx >= 9 && dy == 20) level.setBlock(at.offset(dx, dy, dz), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2);
        }
        var wet = Villages.folkOf(id).get(0);
        var dry = Villages.folkOf(id).get(1);
        for (var f : java.util.List.of(wet, dry)) f.getNavigation().stop();
        wet.teleportTo(at.getX() + 0.5, at.getY() + 21, at.getZ() + 0.5);
        dry.teleportTo(at.getX() + 9.5, at.getY() + 21, at.getZ() + 0.5);
        int bank = at.getY() + 21;
        long[] off = { -1, 0 };                                               // when they were put over the edge; how long both have stood on the banks
        helper.onEachTick(() -> {
            long now = helper.getTick();
            if (off[0] < 0) {
                off[1] = wet.onGround() && dry.onGround() && wet.getY() > bank - 1 && dry.getY() > bank - 1 ? off[1] + 1 : 0;
                if (off[1] < 10) return;
                off[0] = now;
                wet.teleportTo(at.getX() + 2.5, bank - 0.1, at.getZ() + 0.5);
                dry.teleportTo(at.getX() + 7.5, bank - 0.1, at.getZ() + 0.5);
                return;
            }
            if (now < off[0] + 250 && !(wet.isInWater() && dry.onGround())) return;
            Kit.log("[VT] if65 after " + (now - off[0]) + ": over the water " + wet.blockPosition().toShortString() + ", in it " + wet.isInWater() + "; over the drop "
                + dry.blockPosition().toShortString() + " (the banks at y " + bank + ")");
            if (wet.isInWater() && dry.isAlive() && dry.getY() > bank - 2) helper.succeed();
            else helper.fail("in the water: " + wet.position() + "; back on the bank: " + dry.position());
        });
    }

    /** [club477] A hand of the town's gone to its club: somebody else is called to the job, and nobody at a club is. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if60_gone_to_the_club")
    public static void if60_gone_to_the_club(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6348000, 14);
        Villages.Village v = Villages.get(id);
        com.jrpetty.mcassistant.entity.Busywork.ENABLED = false;
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        BlockPos at = Kit.surface(level, v.centre().getX() + 40, v.centre().getZ());
        com.jrpetty.mcassistant.entity.TownJobs.atWork(level, v, "stores", at, "setting a chest");
        VillageFolkEntity first = com.jrpetty.mcassistant.entity.TownJobs.handAt(level, id, "stores");
        boolean wrong = false;
        VillageFolkEntity next = null;
        if (first != null) {
            com.jrpetty.mcassistant.entity.LifeTick.gatherForTests(first, true);
            for (int i = 0; i < 4; i++) {
                com.jrpetty.mcassistant.entity.TownJobs.atWork(level, v, "stores", at, "setting a chest");
                next = com.jrpetty.mcassistant.entity.TownJobs.handAt(level, id, "stores");
                wrong |= next == first;
            }
            com.jrpetty.mcassistant.entity.LifeTick.gatherForTests(first, false);
        }
        Kit.log("[VT] if60 called " + (first == null ? "nobody" : first.displayNameCap()) + ", then " + (next == null ? "nobody" : next.displayNameCap()));
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        com.jrpetty.mcassistant.entity.Busywork.ENABLED = true;
        helper.assertTrue(first != null, "a hand called to the stores");
        helper.assertTrue(!wrong && next != null, "the one at its club let go and another called");
        helper.succeed();
    }

    /** [club477] A job behind a wall with no way round it, too far over to reach: the hand stood at the wall is let go within the minute or so, not kept there all day. */
    @GameTest(template = EMPTY, timeoutTicks = 2600, batch = "if61_no_way_round")
    public static void if61_no_way_round(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6352000, 14);
        Villages.Village v = Villages.get(id);
        com.jrpetty.mcassistant.entity.Busywork.ENABLED = false;
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        BlockPos at = Kit.surface(level, v.centre().getX() + 42, v.centre().getZ());
        for (int dx = -18; dx <= 18; dx++) for (int dz = -18; dz <= 18; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != 18) continue;
            BlockPos q = Kit.surface(level, at.getX() + dx, at.getZ() + dz);
            for (int y = 0; y < 5; y++) level.setBlock(q.above(y), net.minecraft.world.level.block.Blocks.BEDROCK.defaultBlockState(), 2 | 16);
        }
        VillageFolkEntity[] first = { null };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t % 20 != 0) return;
            com.jrpetty.mcassistant.entity.TownJobs.atWork(level, v, "stores", at, "setting a chest");
            VillageFolkEntity now = com.jrpetty.mcassistant.entity.TownJobs.handAt(level, id, "stores");
            if (first[0] == null) { first[0] = now; return; }
            if (t % 200 == 0) Kit.log("[VT] if61 by tick " + t + ": " + (now == null ? "nobody" : now.displayNameCap() + " at " + now.blockPosition().toShortString()) + " for " + at.toShortString());
            if (now == first[0] && t < 2200) return;
            Kit.log("[VT] if61 " + first[0].displayNameCap() + (now == first[0] ? " still there" : " let go") + " at tick " + t);
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
            com.jrpetty.mcassistant.entity.Busywork.ENABLED = true;
            helper.assertTrue(now != first[0], "a hand with no way to its work is let go");
            helper.succeed();
        });
    }

    /** [guest486] Somebody of no town lies down at the inn, on a bed somebody else is in: an ordinary no, not a fault every tick of the night. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "if74_guest")
    public static void if74_a_guest_of_no_town(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        UUID id = town(helper, level, 6548000, 4);
        Kit.log("[VT] if74 no town is called '" + Villages.name(null) + "', this one '" + Villages.name(id) + "'");
        helper.assertTrue(Villages.name(null).equals("no town"), "a word for no town at all: " + Villages.name(null));
        helper.assertTrue(!Villages.name(id).isBlank() && !Villages.name(id).equals("no town"), "and a town's own name as ever");
        helper.succeed();
    }

    /** [stone486] The stores out of stone: one miner with a load of it comes up now, not all of them, and nobody once there is stone again. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "if75_stone")
    public static void if75_stone_sent_for(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        UUID id = town(helper, level, 6568000, 4);
        Villages.Village v = Villages.get(id);
        Villages.ageForTests(id, Villages.Age.STONE);
        Villages.forgetStock();
        com.jrpetty.mcassistant.entity.MineDemand.forgetStoneForTests(id);
        java.util.List<com.jrpetty.mcassistant.entity.AssistantEntity> folk = Villages.folkOf(id);
        VillageFolkEntity a = (VillageFolkEntity) folk.get(0), b = (VillageFolkEntity) folk.get(1);
        a.insertGiven(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 40));
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIORITE, 64));   // no use to a builder
        Villages.forgetStock();
        boolean few = com.jrpetty.mcassistant.entity.MineDemand.stoneWantedUp(level, a);
        a.insertGiven(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 40));
        b.insertGiven(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
        boolean load = com.jrpetty.mcassistant.entity.MineDemand.stoneWantedUp(level, a), second = com.jrpetty.mcassistant.entity.MineDemand.stoneWantedUp(level, b);
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
        Villages.forgetStock();
        com.jrpetty.mcassistant.entity.MineDemand.forgetStoneForTests(id);
        boolean after = com.jrpetty.mcassistant.entity.MineDemand.stoneWantedUp(level, b);
        Kit.log("[VT] if75 forty on its back " + few + ", eighty " + load + ", the next miner at once " + second + ", with two stacks in the stores " + after);
        helper.assertTrue(!few && load, "up with a load worth the walk: " + few + ", " + load);
        helper.assertTrue(!second && !after, "one at a time, and nobody with stone in the stores: " + second + ", " + after);
        helper.succeed();
    }

    /** [post486] A market under an oak's leaves: not one of its posts and beams is a tree to a woodcutter, and the oak beside it is. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "if76_posts")
    public static void if76_no_tree_of_a_markets_posts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        UUID id = town(helper, level, 6588000, 4);
        Villages.Village v = Villages.get(id);
        net.minecraft.world.level.block.state.BlockState leaf = net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState()
            .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, false).setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, 1);
        net.minecraft.world.level.block.state.BlockState log = net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState();
        BlockPos at = v.centre().offset(34, 0, 0);
        java.util.List<BlockPos> posts = new java.util.ArrayList<>();
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("market", at, net.minecraft.core.Direction.WEST, 13)) {
            if (p.style() != com.jrpetty.mcassistant.entity.goal.Blueprints.Style.POST) continue;
            level.setBlock(p.pos(), log, 2);
            posts.add(p.pos());
        }
        for (BlockPos p : posts) for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            if (level.getBlockState(p.relative(d)).isAir()) level.setBlock(p.relative(d), leaf, 2);
        }
        BlockPos oak = at.offset(20, 0, 0);
        for (int y = 0; y < 5; y++) level.setBlock(oak.above(y), log, 2);
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) level.setBlock(oak.above(4).relative(d), leaf, 2);
        int before = 0, after = 0;
        for (BlockPos p : posts) if (com.jrpetty.mcassistant.entity.goal.GatherGoal.tree(level, p)) before++;
        com.jrpetty.mcassistant.village.Ledger.built(id, "market", at, net.minecraft.core.Direction.WEST);
        for (BlockPos p : posts) if (com.jrpetty.mcassistant.entity.goal.GatherGoal.tree(level, p)) after++;
        boolean real = com.jrpetty.mcassistant.entity.goal.GatherGoal.tree(level, oak);
        Kit.log("[VT] if76 of " + posts.size() + " posts under leaves, trees to a woodcutter: " + before + " with no market in the town's books, " + after + " with it; the oak beside it: " + real);
        helper.assertTrue(posts.size() >= 8 && before > 0, "posts that pass for a tree by their looks: " + before + " of " + posts.size());
        helper.assertTrue(after == 0, "none of them a tree once the market is the town's: " + after);
        helper.assertTrue(real, "the oak beside it a tree all the same");
        helper.succeed();
    }

    /** [bare486] A raised house has six bedsteads, not the four of the paper count: a town with its bare ones up there sends for wool for them, for as many as have no bed and a few to come. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "if77_bare")
    public static void if77_the_bare_bedsteads_counted(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        UUID id = town(helper, level, 6608000, 6);
        Villages.Village v = Villages.get(id);
        int bare = 0;
        for (int i = 0; i < 2; i++) {
            BlockPos at = v.centre().offset(34, 0, -12 + 24 * i);
            com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house2", at, net.minecraft.core.Direction.WEST, 13, com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
            com.jrpetty.mcassistant.village.Ledger.built(id, "house", at, net.minecraft.core.Direction.WEST);
            com.jrpetty.mcassistant.village.Ledger.grow(id, at);
            for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("house2", at, net.minecraft.core.Direction.WEST, 13)) {
                if (p.part() != com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.BED) continue;
                bare++;
                for (BlockPos q : BlockPos.betweenClosed(p.pos().offset(-1, 0, -1), p.pos().offset(1, 0, 1))) {
                    if (level.getBlockState(q).is(net.minecraft.tags.BlockTags.BEDS)) level.setBlock(q, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
                }
            }
        }
        int noBed = 0;
        for (com.jrpetty.mcassistant.entity.AssistantEntity a : Villages.folkOf(id)) if (!a.isBaby() && a.bedPos() == null) noBed++;
        // As many beds on paper as the town was reckoned to hold (its houses at four each): nothing short by that count.
        Villages.bedsForTests(id, level.getGameTime(), 200);
        com.jrpetty.mcassistant.entity.Market.buyWool(level, v, 3);
        int wanted = com.jrpetty.mcassistant.entity.Market.bedsShort(id);
        String said = com.jrpetty.mcassistant.entity.Grow.bedPlaces(level, v);
        Kit.log("[VT] if77 " + bare + " bedsteads bare in two raised houses, " + noBed + " folk with no bed: " + wanted + " beds wanted; " + said);
        helper.assertTrue(bare > 8, "more bedsteads than four a house: " + bare);
        helper.assertTrue(noBed > 0 && wanted == Math.min(bare, noBed + 4), "beds wanted for those with none and four to come: " + wanted);
        helper.assertTrue(said.contains(" " + bare + " bare,"), "the status says so too: " + said);
        helper.succeed();
    }

    /** [treetop490] A caravan's next step lies on a tree: the ground beside it, not the top of its trunk in among the leaves (where traders were set down and shut in). */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "if78_treetop")
    public static void if78_no_trader_up_a_tree(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 6620000;
        Kit.hold(level, x, Z, 32);
        Kit.prepare(level, x, Z, 32);
        BlockPos at = Kit.surface(level, x, Z), open = Kit.surface(level, x + 12, Z);
        for (int dy = 2; dy <= 4; dy++) for (BlockPos p : BlockPos.betweenClosed(at.offset(-2, dy, -2), at.offset(2, dy, 2)))
            level.setBlock(p, net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true), 2);
        for (int dy = 0; dy < 3; dy++) level.setBlock(at.above(dy), net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState(), 2);
        BlockPos step = com.jrpetty.mcassistant.entity.Caravans.surfaceForTests(level, at);
        BlockPos plain = com.jrpetty.mcassistant.entity.Caravans.surfaceForTests(level, open);
        Kit.log("[VT] if78 a step on the tree at " + at.toShortString() + ": " + step.toShortString() + "; one in the open at " + open.toShortString() + ": " + plain.toShortString());
        helper.assertTrue(step.getY() == at.getY() && Math.max(Math.abs(step.getX() - at.getX()), Math.abs(step.getZ() - at.getZ())) <= 5 && !step.equals(at),
            "on the ground beside the tree: " + step.toShortString());
        helper.assertTrue(level.getBlockState(step).isAir() && level.getBlockState(step.above()).isAir(), "with room to stand");
        helper.assertTrue(plain.equals(open), "the open ground as it was: " + plain.toShortString());
        helper.succeed();
    }

    /** [fountain491] Water on the town's square is no river: no street is carried over it, and a bridge that stands there is taken up, its planks in the stores. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if79_square_bridge")
    public static void if79_no_bridge_on_the_square(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(3000);
        UUID id = town(helper, level, 6632000, 12);
        com.jrpetty.mcassistant.entity.Villages.Village v = com.jrpetty.mcassistant.entity.Villages.get(id);
        BlockPos heart = v.centre();
        int ground = Kit.surface(level, heart.getX() + 3, heart.getZ()).getY() - 1;
        for (BlockPos q : BlockPos.betweenClosed(heart.getX() + 4, ground, heart.getZ() - 3, heart.getX() + 8, ground, heart.getZ() + 3))
            level.setBlock(q, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 2);
        List<String> over = com.jrpetty.mcassistant.entity.CityCrossings.planForTests(level, v);
        int laid = com.jrpetty.mcassistant.entity.SquareBridges.laidForTests(level, id, 4, 8, 7, ground);
        int before = com.jrpetty.mcassistant.entity.Market.stock(level, id, t -> t.is(net.minecraft.world.item.Items.SPRUCE_PLANKS));
        // A spring left running over the paving, and a still basin of somebody's with a wall round it.
        BlockPos spring = new BlockPos(heart.getX() - 6, ground + 2, heart.getZ() + 7), basin = new BlockPos(heart.getX() - 6, ground + 2, heart.getZ() - 7);
        level.setBlock(spring, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 2);
        level.setBlock(spring.west(), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL, 1), 2);
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values())
            if (d != net.minecraft.core.Direction.UP) level.setBlock(basin.relative(d), net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState(), 2);
        level.setBlock(basin, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 2);
        // Running water hanging over the paving from a deck that has gone.
        BlockPos hung = new BlockPos(heart.getX() - 10, ground + 2, heart.getZ() - 2);
        for (int dz = 0; dz < 6; dz++)
            level.setBlock(hung.south(dz), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL, 3), 2);
        int visits = 0, left = laid;
        while (visits < 60 && (left > 0 || level.getFluidState(spring).isSource())) {
            com.jrpetty.mcassistant.entity.CityCrossings.work(level, v, level.getGameTime() + visits);
            left = com.jrpetty.mcassistant.entity.SquareBridges.standingForTests(level, id, 4, 8, 7);
            visits++;
        }
        com.jrpetty.mcassistant.entity.Villages.forgetStock();
        int after = com.jrpetty.mcassistant.entity.Market.stock(level, id, t -> t.is(net.minecraft.world.item.Items.SPRUCE_PLANKS));
        int again = com.jrpetty.mcassistant.entity.CityCrossings.planForTests(level, v).size();
        Kit.log("[VT] if79 streets to be carried over the square's water: " + over + "; a bridge of " + laid + " blocks on it, " + left + " left after " + visits
            + " visits; spruce planks in the stores " + before + " -> " + after + "; to be laid after " + again);
        helper.assertTrue(over.isEmpty() && again == 0, "no street is carried over the square's water: " + over);
        helper.assertTrue(laid > 20 && left == 0, "the bridge on the square is taken up: " + left + " of " + laid + " left");
        helper.assertTrue(after > before, "and its planks are in the stores: " + before + " -> " + after);
        helper.assertTrue(!level.getFluidState(spring).isSource(), "the spring left running there is stopped");
        helper.assertTrue(level.getFluidState(basin).isSource(), "and the still basin is left as it is");
        for (int dz = 0; dz < 6; dz++) helper.assertTrue(level.getFluidState(hung.south(dz)).isEmpty(), "the water hanging over the paving is bailed out: " + dz);
        helper.succeed();
    }

    /**
     * [odd492] A tower of cobble patched with andesite and granite while the stores were short, and three spruce stairs in its oak roof: put right once the
     * stores are full of cobble and oak, the odd ones back in the stores, and the town never called on to buy a thing. Not before.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "if80_odd_stones")
    public static void if80_the_odd_stones(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(3000);
        UUID id = town(helper, level, 6636000, 12);
        com.jrpetty.mcassistant.entity.Villages.Village v = com.jrpetty.mcassistant.entity.Villages.get(id);
        BlockPos at = Kit.surface(level, v.centre().getX() + 32, v.centre().getZ() + 8).below();
        net.minecraft.core.Direction way = net.minecraft.core.Direction.NORTH;
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "belltower", at, way, 13, com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        com.jrpetty.mcassistant.village.Ledger.built(id, "belltower", at, way);
        com.jrpetty.mcassistant.entity.TownBlocks.invalidate(id);
        var cobble = net.minecraft.world.level.block.Blocks.COBBLESTONE;
        List<BlockPos> stones = new java.util.ArrayList<>(), steps = new java.util.ArrayList<>();
        for (var p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("belltower", at, way, 13)) {
            if (p.part() != com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.BLOCK) continue;
            switch (p.style()) {
                case FOUNDATION, WALL_LOW, MASONRY -> { level.setBlock(p.pos(), cobble.defaultBlockState(), 2 | 16); stones.add(p.pos()); }
                case ROOF_STAIR -> { if (level.getBlockState(p.pos()).getBlock() instanceof net.minecraft.world.level.block.StairBlock) steps.add(p.pos()); }
                default -> {}
            }
        }
        net.minecraft.world.level.block.Block roof = steps.isEmpty() ? null : level.getBlockState(steps.get(0)).getBlock();
        List<BlockPos> odd = new java.util.ArrayList<>();
        for (int i = 0; i < 9; i++) {
            BlockPos p = stones.get(stones.size() / 2 + i * 5);
            level.setBlock(p, (i % 3 == 0 ? net.minecraft.world.level.block.Blocks.GRANITE : net.minecraft.world.level.block.Blocks.ANDESITE).defaultBlockState(), 2 | 16);
            odd.add(p);
        }
        java.util.function.ToIntFunction<net.minecraft.world.level.block.Block> stock = b -> {
            com.jrpetty.mcassistant.entity.Villages.forgetStock();
            return com.jrpetty.mcassistant.entity.Market.stock(level, id, t -> t.is(b.asItem()));
        };
        java.util.function.IntSupplier left = () -> { int n = 0; for (BlockPos p : odd) if (!level.getBlockState(p).is(cobble)) n++; return n; };
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        com.jrpetty.mcassistant.entity.Restore.resetForTests();
        com.jrpetty.mcassistant.entity.Restore.standDownForTests(false);
        int short0, short1, after, andesite0, andesite1;
        boolean said;
        try {
            com.jrpetty.mcassistant.entity.Restore.surveyAll(level, v);
            for (int i = 0; i < 20; i++) com.jrpetty.mcassistant.entity.Restore.work(level, v, 16, 1);
            short0 = left.getAsInt();
            short1 = stock.applyAsInt(cobble);
            andesite0 = stock.applyAsInt(net.minecraft.world.level.block.Blocks.ANDESITE) + stock.applyAsInt(net.minecraft.world.level.block.Blocks.GRANITE);
            BlockPos box = Kit.surface(level, v.centre().getX() + 2, v.centre().getZ() + 3);
            level.setBlockAndUpdate(box, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
            com.jrpetty.mcassistant.entity.ZoneChests.mark(level, box);
            for (int i = 0; i < 20; i++) ((net.minecraft.world.Container) level.getBlockEntity(box)).setItem(i, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
            com.jrpetty.mcassistant.entity.Villages.forgetStock();
            com.jrpetty.mcassistant.entity.Restore.resetForTests();
            com.jrpetty.mcassistant.entity.Restore.standDownForTests(false);
            com.jrpetty.mcassistant.entity.Restore.surveyAll(level, v);
            var job = com.jrpetty.mcassistant.entity.Restore.jobFor(id, at);
            said = job != null && job.fixes.stream().anyMatch(f -> f.kind() == com.jrpetty.mcassistant.entity.Restore.Kind.ODD);
            for (int i = 0; i < 20; i++) com.jrpetty.mcassistant.entity.Restore.work(level, v, 16, 1);
            after = left.getAsInt();
            andesite1 = stock.applyAsInt(net.minecraft.world.level.block.Blocks.ANDESITE) + stock.applyAsInt(net.minecraft.world.level.block.Blocks.GRANITE);
        } finally {
            com.jrpetty.mcassistant.entity.Restore.standDownForTests(true);
        }
        Kit.log("[VT] if80 a tower of " + stones.size() + " stones and " + steps.size() + " " + roof + ", " + odd.size() + " odd ones: " + short0 + " left with " + short1
            + " cobble in the stores; " + after + " left with plenty (listed " + said + "); andesite and granite in the stores " + andesite0 + " -> " + andesite1);
        helper.assertTrue(stones.size() >= 60, "a tower of stone: " + stones.size());
        helper.assertTrue(short1 >= 64 || short0 == odd.size(), "nothing changed while the stores are short: " + short0 + " of " + odd.size());
        helper.assertTrue(said && after == 0, "every odd stone changed for cobble: " + after + " left");
        helper.assertTrue(andesite1 - andesite0 == odd.size() || short0 < odd.size(), "and each of them back in the stores: " + andesite0 + " -> " + andesite1);
        helper.succeed();
    }

    /**
     * [worn493] A courier with a breastplate for the stores in its pack carries it and does not put it on; a guard with one does; one given the courier by a
     * player it wears; and a cook found in the watch's helmet and boots takes them off, into what it has for the stores.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "if81_armour")
    public static void if81_whose_armour(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 2 + 3600);
        UUID id = town(helper, level, 6648000, 4);
        java.util.List<com.jrpetty.mcassistant.entity.AssistantEntity> folk = Villages.folkOf(id);
        VillageFolkEntity courier = (VillageFolkEntity) folk.get(0), guard = (VillageFolkEntity) folk.get(1), cook = (VillageFolkEntity) folk.get(2), given = (VillageFolkEntity) folk.get(3);
        courier.setStation(courier.blockPosition(), com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.HAUL);
        given.setStation(given.blockPosition(), com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.HAUL);
        cook.setStation(cook.blockPosition(), com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.COOK);
        guard.setStation(guard.blockPosition(), com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.GUARD);
        java.util.function.Predicate<net.minecraft.world.item.ItemStack> plate = s -> s.is(net.minecraft.world.item.Items.IRON_CHESTPLATE);
        for (VillageFolkEntity f : java.util.List.of(courier, guard)) f.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE));
        net.minecraft.world.item.ItemStack present = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE);
        com.jrpetty.mcassistant.entity.Homes.keepsake(present, given, com.jrpetty.mcassistant.entity.Homes.Source.GIFT);
        given.insertItem(present);
        cook.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, com.jrpetty.mcassistant.entity.WatchKit.mark(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_HELMET)));
        cook.setItemSlot(net.minecraft.world.entity.EquipmentSlot.FEET, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_BOOTS));
        cook.setItemSlot(net.minecraft.world.entity.EquipmentSlot.LEGS, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_LEGGINGS));
        boolean couriers = com.jrpetty.mcassistant.entity.WatchKit.mayWearForTests(courier, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE));
        for (int i = 0; i < 3; i++) com.jrpetty.mcassistant.entity.WatchKit.notItsToWearForTests(cook);
        boolean bare = cook.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty() && cook.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET).isEmpty();
        boolean own = !cook.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.LEGS).isEmpty();
        int carried = cook.countCarried(s -> s.is(net.minecraft.world.item.Items.IRON_HELMET) || s.is(net.minecraft.world.item.Items.DIAMOND_BOOTS));
        com.jrpetty.mcassistant.entity.WatchKit.notItsToWearForTests(guard);
        helper.runAfterDelay(200, () -> {
            boolean c = plate.test(courier.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST)), g = plate.test(guard.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST)),
                p = plate.test(given.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST));
            Kit.log("[VT] if81 the breastplate on the courier " + c + ", on the guard " + g + ", on the one given it " + p + "; the cook's helmet and boots off " + bare
                + ", carried " + carried + ", its own leggings on " + own);
            helper.assertTrue(!c && !couriers, "a courier does not wear what it carries");
            helper.assertTrue(g, "a guard wears the breastplate in its pack");
            helper.assertTrue(p, "a present is worn");
            helper.assertTrue(bare && carried == 2 && own, "the cook hands in the watch's: " + bare + " " + carried + " " + own);
            helper.succeed();
        });
    }
}
