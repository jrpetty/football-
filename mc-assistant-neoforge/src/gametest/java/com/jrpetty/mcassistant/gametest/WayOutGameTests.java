package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.TerraceRows;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * [way91] Nobody shut in upstairs: a folk stood anywhere it can get to in a home (the middle of a room, the very edge of a
 * stairwell, against a banister, up on a chest) finds its way back out to the street. A cave dweller stood a minute and
 * three quarters at the head of its own stairs, a post of the banister in the cell its feet were in.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class WayOutGameTests {

    private static final String EMPTY = "empty";
    private static final int X = 9700000, Z = 91000;
    private static final double[] AT = { 0.02, 0.31, 0.5, 0.69, 0.98 };

    /** The homes a town's folk live in, and the rest of the buildings with a floor over the first. (Not the town hall: its roof can be dropped
     *  down onto from its tower, and is counted as a place got to.) */
    private static final String[] HOMES = { "house", "house2", "terrace", "terrace2", "terrace3", "terrace4", "terrace5", "flats", "manor", "villa",
        "guesthouse", "inn", "hall", "library", "tavern", "barracks", "school", "bank", "storehouse" };

    @GameTest(template = EMPTY, timeoutTicks = 4000, batch = "wo01_out_of_every_home")
    public static void wo01_out_of_every_home(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 3 + 5000);
        Kit.hold(level, X, Z, 48);
        Kit.prepare(level, X, Z, 48);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, X, Z), 0.0F);
        helper.assertTrue(f != null, "a folk");
        f.setNoAi(true);
        Kit.Expect ok = new Kit.Expect();
        int[] k = { 0 };
        helper.onEachTick(() -> {
            if (k[0] >= HOMES.length) {
                if (ok.clean()) helper.succeed();
                else helper.fail(ok.summary());
                return;
            }
            if (helper.getTick() < 10 || helper.getTick() % 3 != 0) return;
            String s = HOMES[k[0]++];
            int y = Kit.surface(level, X, Z).getY();
            TerraceGameTests.flat(level, X - 26, X + 26, Z - 26, Z + 26, y);
            BlockPos a = new BlockPos(X, y, Z);
            if (s.startsWith("terrace")) TerraceRows.stampForTests(level, s, a, Direction.NORTH, new int[0], null);
            else BuildGoal.stamp(level, s, a, Direction.NORTH, 13, com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
            List<String> shut = shutIn(level, f, s, a);
            ok.that(shut.isEmpty(), s + ": " + shut.size() + " places a folk can stand and not get out of, first " + (shut.isEmpty() ? "" : shut.get(0)));
        });
    }

    /**
     * The chest upstairs in a terrace: walked up to, never climbed on; and a folk found up on it, pressed against the post of the
     * banister beside it, gets down and out to the street.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "wo02_chest_by_the_banister")
    public static void wo02_chest_by_the_banister(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = X + 4000;
        Kit.reset(level);
        level.setDayTime(24000L * 3 + 5000);
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x, Z), 0.0F);
        helper.assertTrue(f != null, "a folk");
        f.goalsForTests().removeAllGoals(g -> true);
        int y = Kit.surface(level, x, Z).getY();
        TerraceGameTests.flat(level, x - 26, x + 26, Z - 26, Z + 26, y);
        BlockPos a = new BlockPos(x, y, Z);
        TerraceRows.stampForTests(level, "terrace", a, Direction.NORTH, new int[0], null);
        List<BlockPos> chests = new ArrayList<>();
        for (BuildGoal.Placement p : BuildGoal.plan("terrace", a, Direction.NORTH, 13)) {
            if (p.pos().getY() != y + 4 || !(level.getBlockState(p.pos()).getBlock() instanceof net.minecraft.world.level.block.ChestBlock)) continue;
            for (Direction d : Direction.Plane.HORIZONTAL)
                if (level.getBlockState(p.pos().relative(d)).is(net.minecraft.tags.BlockTags.FENCES)) { chests.add(p.pos()); break; }
        }
        helper.assertTrue(!chests.isEmpty(), "a chest beside a banister post upstairs");
        BlockPos chest = chests.get(0);
        Direction post = Direction.NORTH;
        for (Direction d : Direction.Plane.HORIZONTAL) if (level.getBlockState(chest.relative(d)).is(net.minecraft.tags.BlockTags.FENCES)) post = d;
        Direction toPost = post;
        BlockPos street = new BlockPos(x, y, Z + 8);
        int[] step = { 0 }, at = { 0 };
        double[] highest = { -100 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 10) return;
            if (step[0] == 0) { stand(f, street.getX() + 0.5, y, street.getZ() + 0.5); step[0] = 1; at[0] = (int) t; return; }
            if (step[0] == 1) {                                        // to the chest
                if (f.blockPosition().distManhattan(chest) <= 1) {
                    if (f.getNavigation().isDone()) { Kit.log("wo02 at its chest " + chest.subtract(a) + " stood at " + f.position().subtract(a.getX(), a.getY(), a.getZ()) + " after " + (t - at[0]) + " ticks"); step[0] = 2; at[0] = (int) t; }
                } else if (f.getNavigation().isDone()) f.getNavigation().moveTo(chest.getX() + 0.5, chest.getY(), chest.getZ() + 0.5, 1.0);
                if (f.getX() > chest.getX() - 0.2 && f.getX() < chest.getX() + 1.2 && f.getZ() > chest.getZ() - 0.2 && f.getZ() < chest.getZ() + 1.2) highest[0] = Math.max(highest[0], f.getY() - chest.getY());
                if (t - at[0] > 900) helper.fail("never got to its chest: at " + f.position().subtract(a.getX(), a.getY(), a.getZ()));
                return;
            }
            if (step[0] == 2) {
                helper.assertTrue(highest[0] < 0.5, "it got up on its chest: " + highest[0]);
                stand(f, chest.getX() + 0.5 + toPost.getStepX() * 0.575, chest.getY() + 0.875, chest.getZ() + 0.5 + toPost.getStepZ() * 0.575);
                step[0] = 3;
                at[0] = (int) t;
                return;
            }
            if (f.distanceToSqr(street.getCenter()) < 6) { Kit.log("wo02 off its chest and out in the street after " + (t - at[0]) + " ticks"); helper.succeed(); return; }
            if (t % 20 == 0 && f.getNavigation().isDone()) f.getNavigation().moveTo(street.getX() + 0.5, street.getY(), street.getZ() + 0.5, 1.0);
            if (t - at[0] > 900) helper.fail("never got off its chest: at " + f.position().subtract(a.getX(), a.getY(), a.getZ()));
        });
    }

    /**
     * [nook92] A nook in a house with no way out of it (a miner of a live town was set down in one, under the stairs, and brought
     * out on the roof, turn about, for days): out of it into the street, not onto the roof, and nobody is set down in it to begin with.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "wo03_nook_in_a_house")
    public static void wo03_nook_in_a_house(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = MineSiteGameTests.town(level, X + 8000, 64, 2, AssistantEntity.StationTask.MINE);
        helper.assertTrue(folk.size() == 2, "the town");
        level.setDayTime(24000L * 3 + 5000);
        VillageFolkEntity f = folk.get(0);
        for (VillageFolkEntity o : folk) o.goalsForTests().removeAllGoals(g -> true);
        java.util.UUID id = f.ownerId();
        BlockPos heart = com.jrpetty.mcassistant.entity.Villages.get(id).centre();
        BlockPos a = new BlockPos(heart.getX() + 33, heart.getY(), heart.getZ() + 8);
        BuildGoal.stamp(level, "house", a, Direction.NORTH, 13, com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        com.jrpetty.mcassistant.village.Ledger.built(id, "house", a, Direction.NORTH);
        BlockPos nook = a.above();
        for (int h = 0; h <= 1; h++) {
            level.setBlock(nook.above(h), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            for (Direction d : Direction.Plane.HORIZONTAL) level.setBlock(nook.above(h).relative(d), net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState(), 3);
        }
        level.setBlock(nook.above(2), net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState(), 3);
        level.setBlock(nook.below(), net.minecraft.world.level.block.Blocks.COBBLESTONE.defaultBlockState(), 3);
        int[] at = { 0 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 20) return;
            if (at[0] == 0) {
                boolean moved = f.putBeside(nook.above());
                Kit.log("wo03 put beside the nook: " + moved + ", at " + f.blockPosition().subtract(nook).toShortString() + " of it");
                helper.assertTrue(!f.blockPosition().equals(nook), "set down in the nook");
                stand(f, nook.getX() + 0.5, nook.getY(), nook.getZ() + 0.5);
                at[0] = (int) t;
                return;
            }
            if (f.blockPosition().closerThan(nook, 1.5)) {
                if (t - at[0] > 600) helper.fail("still in the nook");
                return;
            }
            BlockPos b = f.blockPosition();
            int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, a.getX() + 12, b.getZ());
            Kit.log("wo03 out of the nook after " + (t - at[0]) + " ticks, " + b.subtract(heart).toShortString() + " from the heart, the ground there at " + (top - heart.getY()));
            helper.assertTrue(b.getY() <= heart.getY() + 1, "out in the street, not on the roof: " + (b.getY() - heart.getY()) + " up");
            helper.succeed();
        });
    }

    /** Every place in this building a folk can get to from the street and not get back out of. */
    private static List<String> shutIn(ServerLevel level, VillageFolkEntity f, String s, BlockPos a) {
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = x0, z1 = x1, top = a.getY();
        for (BuildGoal.Placement p : BuildGoal.plan(s, a, Direction.NORTH, 13)) {
            x0 = Math.min(x0, p.pos().getX()); x1 = Math.max(x1, p.pos().getX());
            z0 = Math.min(z0, p.pos().getZ()); z1 = Math.max(z1, p.pos().getZ());
            top = Math.max(top, p.pos().getY());
        }
        BlockPos street = new BlockPos(a.getX(), a.getY(), z1 + 3);
        List<BlockPos> cells = new ArrayList<>();
        stand(f, street.getX() + 0.5, street.getY(), street.getZ() + 0.5);
        int in = 0;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = a.getY(); y <= top; y++) {
            BlockPos p = new BlockPos(x, y, z);
            if (!level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) continue;
            if (level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty() && level.getBlockState(p).getCollisionShape(level, p).isEmpty()) continue;
            if (level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) <= y + 2) continue;   // (the roof is the roof's business; the light has not settled yet)
            stand(f, street.getX() + 0.5, street.getY(), street.getZ() + 0.5);
            Path way = f.getNavigation().createPath(p, 0);
            f.getNavigation().stop();
            if (way != null && way.canReach()) { cells.add(p); in++; }
        }
        List<String> shut = new ArrayList<>();
        Map<String, Integer> kinds = new TreeMap<>();
        int stood = 0;
        for (BlockPos p : cells) for (double dx : AT) for (double dz : AT) {
            double y = Double.NaN;
            for (int h = -8; h <= 24 && Double.isNaN(y); h++) {        // its feet: the first height in the cell with room for it and something under it
                AABB box = f.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(p.getX() + dx, p.getY() + h / 16.0, p.getZ() + dz);
                if (level.noCollision(f, box.deflate(1.0E-4)) && !level.noCollision(f, box.deflate(1.0E-4).move(0, -0.01, 0))) y = p.getY() + h / 16.0;
            }
            if (Double.isNaN(y)) continue;
            stood++;
            stand(f, p.getX() + dx, y, p.getZ() + dz);
            Path way = f.getNavigation().createPath(street, 1);
            f.getNavigation().stop();
            if (way != null && way.canReach()) continue;
            String in1 = name(level, f.blockPosition()), under = name(level, f.blockPosition().below());
            kinds.merge(in1 + " over " + under, 1, Integer::sum);
            shut.add(String.format("%.2f %.2f %.2f (cell %d,%d,%d) in %s over %s, %s", p.getX() + dx - a.getX(), y - a.getY(), p.getZ() + dz - a.getZ(),
                f.getBlockX() - a.getX(), f.getBlockY() - a.getY(), f.getBlockZ() - a.getZ(), in1, under, way == null ? "no way at all" : "a way of " + way.getNodeCount() + " ending "
                    + way.getEndNode().asBlockPos().subtract(a).toShortString()));
        }
        Kit.log("wo01 " + s + ": " + in + " cells to stand in, " + stood + " places stood, " + shut.size() + " shut in " + kinds);
        for (int i = 0; i < Math.min(8, shut.size()); i++) Kit.log("wo01   " + shut.get(i));
        return shut;
    }

    private static String name(ServerLevel level, BlockPos p) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()).getPath();
    }

    private static void stand(AssistantEntity f, double x, double y, double z) {
        f.moveTo(x, y, z, 0.0F, 0.0F);
        f.setOnGround(true);
        f.getNavigation().stop();
    }
}
