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

    /**
     * [upbank422] A town on a height, its bank a drop of three here and three there: four of its folk are down at the foot of it and there is no
     * way up. The town cuts them a stair, sets its steps in stone out of the stores, and one of them can walk home. (Fifty of the ninety-three
     * folk of a town over a lake were down at the water's edge.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "wo04_up_the_bank")
    public static void wo04_up_the_bank(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 3 + 3000);
        final int x = X + 2000;
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        int low = Kit.surface(level, x, Z).getY();
        // The height: twelve blocks up, its top thirty across the middle; round it ledges three high and two deep.
        for (int dx = -48; dx <= 48; dx++) for (int dz = -48; dz <= 48; dz++) {
            int out = Math.max(Math.abs(dx), Math.abs(dz));
            int up = out <= 30 ? 12 : out <= 32 ? 9 : out <= 34 ? 6 : out <= 36 ? 3 : 0;
            for (int dy = 0; dy < 14; dy++) {
                BlockPos p = new BlockPos(x + dx, low + dy, Z + dz);
                level.setBlock(p, dy < up - 1 ? net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState()
                    : dy == up - 1 ? net.minecraft.world.level.block.Blocks.GRASS_BLOCK.defaultBlockState()
                    : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16);
            }
        }
        BlockPos heart = new BlockPos(x, low + 12, Z);
        VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(first != null, "a folk");
        List<VillageFolkEntity> down = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart.offset(2 + i, 0, 2), 0.0F);
            helper.assertTrue(f != null, "a folk more");
            down.add(f);
        }
        java.util.UUID id = first.ownerId();
        com.jrpetty.mcassistant.entity.Villages.Village v = com.jrpetty.mcassistant.entity.Villages.get(id);
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
        first.setNoAi(true);
        com.jrpetty.mcassistant.entity.BankStair.lookEveryForTests(20);
        // [claims439] A box of ground claimed for a stair as they used to be, with no step in it.
        com.jrpetty.mcassistant.entity.SiteClaims.claim(id, "bank stair " + x + "," + Z, x - 20, Z - 20, x + 20, Z + 20);
        for (VillageFolkEntity f : down) f.setNoAi(true);
        boolean[] was = { true };
        BlockPos[] top = { null };
        helper.runAtTickTime(5, () -> {
            // Down on a side of the hill the town's mine is not to be in: that ground is its miners'.
            Direction side = null;
            for (Direction d : new Direction[]{ Direction.WEST, Direction.SOUTH, Direction.NORTH, Direction.EAST }) {
                BlockPos ledge = new BlockPos(x, low + 5, Z).relative(d, 33);
                String may = com.jrpetty.mcassistant.entity.BankStair.mayCutForTests(level, id, ledge);
                Kit.log("[VT] wo04 " + d + " of the hill: " + may);
                if (side == null && !may.contains("mine")) side = d;
            }
            helper.assertTrue(side != null, "a side of the hill without the mine in it");
            BlockPos foot = new BlockPos(x, low, Z).relative(side, 39).relative(side.getClockWise(), 4);
            for (int i = 0; i < 4; i++) down.get(i).moveTo(foot.getX() + 0.5 + i % 2, low, foot.getZ() + 0.5 + i / 2, 0.0F, 0.0F);
            top[0] = new BlockPos(x, low + 12, Z).relative(side, 28).relative(side.getClockWise(), 4);
            down.get(0).setOnGround(true);
            Path p = down.get(0).getNavigation().createPath(top[0], 1);
            was[0] = p != null && p.canReach();
        });
        helper.onEachTick(() -> {
            if (com.jrpetty.mcassistant.entity.BankStair.cutForTests(id) == 0) return;
            List<BlockPos> way = com.jrpetty.mcassistant.entity.BankStair.pathForTests(id);
            int stone = 0, shut = 0, jumps = 0;
            for (int i = 0; i < way.size(); i++) {
                BlockPos p = way.get(i);
                if (level.getBlockState(p.below()).is(net.minecraft.world.level.block.Blocks.COBBLESTONE_STAIRS)) stone++;
                if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty() || !level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) shut++;
                if (i > 0 && Math.abs(p.getY() - way.get(i - 1).getY()) > 1) jumps++;
            }
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < way.size(); i++) b.append(way.get(i).getX() - x).append(',').append(way.get(i).getY() - low).append(',').append(way.get(i).getZ() - Z).append(' ');
            Kit.log("[VT] wo04 the way: " + b);
            down.get(0).setOnGround(true);
            Path home = down.get(0).getNavigation().createPath(top[0], 1);
            StringBuilder w = new StringBuilder();
            for (int i = 0; home != null && i < home.getNodeCount(); i++) w.append(home.getNodePos(i).getX() - x).append(',').append(home.getNodePos(i).getY() - low).append(',').append(home.getNodePos(i).getZ() - Z).append(' ');
            Kit.log("[VT] wo04 home for " + (top[0].getX() - x) + "," + (top[0].getY() - low) + "," + (top[0].getZ() - Z) + ": " + w);
            Kit.log("[VT] wo04 at tick " + helper.getTick() + " a way of " + way.size() + " steps, " + stone + " of them stone stairs, " + shut + " shut, " + jumps
                + " too high; home on foot before " + was[0] + ", now " + (home != null && home.canReach()));
            helper.assertTrue(!was[0], "no way up at the start");
            helper.assertTrue(stone >= 5 && shut == 0 && jumps == 0, "a stair a folk can walk: " + stone + " stone, " + shut + " shut, " + jumps + " too high");
            helper.assertTrue(way.size() <= 75, "and near where they are, not round the hill: " + way.size() + " steps");
            helper.assertTrue(home != null && home.canReach(), "one down there can walk home");
            int claimed = 0, off = 0;
            for (com.jrpetty.mcassistant.entity.SiteClaims.Claim c : com.jrpetty.mcassistant.entity.SiteClaims.own(id)) {
                if (!c.kind().startsWith("bank stair")) continue;
                for (int cx = c.x0(); cx <= c.x1(); cx++) for (int cz = c.z0(); cz <= c.z1(); cz++) {
                    final int fx = cx, fz = cz;
                    claimed++;
                    if (way.stream().noneMatch(q -> q.getX() == fx && q.getZ() == fz)) off++;
                }
            }
            Kit.log("[VT] wo04 ground claimed for the stair: " + claimed + " blocks, " + off + " of them off it");
            // (Gone over a second time, it may come out a step or two to the side: the steps first cut are kept as well.)
            helper.assertTrue(claimed >= stone && claimed <= 3 * stone + 10 && off <= stone, "the stair's own ground kept, and no more: " + claimed + " blocks, " + off + " off it");
            helper.succeed();
        });
    }

    /**
     * [streetup423] A town whose streets on one side stop at a cliff nine blocks high, with room for houses all along on top of it. A stair is
     * cut round it, and its streets are walked to: the lots up there are the town's to build on.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "wo05_streets_past_a_cliff")
    public static void wo05_streets_past_a_cliff(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 3 + 2000);
        final int x = X + 2600, up = 9;
        Kit.hold(level, x, Z, 112);
        Kit.prepare(level, x, Z, 112);
        int low = Kit.surface(level, x, Z).getY();
        // Everything from thirty-six blocks west of the heart on, nine blocks up, its face sheer.
        for (int dx = -108; dx <= -36; dx++) for (int dz = -108; dz <= 108; dz++) for (int dy = 0; dy < up; dy++)
            level.setBlock(new BlockPos(x + dx, low + dy, Z + dz), (dy < up - 1 ? net.minecraft.world.level.block.Blocks.DIRT
                : net.minecraft.world.level.block.Blocks.GRASS_BLOCK).defaultBlockState(), 2 | 16);
        BlockPos heart = new BlockPos(x, low, Z);
        VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(first != null, "a folk");
        for (int i = 0; i < 3; i++) VillageFolkSpawnerBlock.raise(level, heart.offset(2 + i, 0, 2), 0.0F);
        java.util.UUID id = first.ownerId();
        com.jrpetty.mcassistant.entity.Villages.Village v = com.jrpetty.mcassistant.entity.Villages.get(id);
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
        com.jrpetty.mcassistant.entity.BankStair.lookEveryForTests(20);
        int[] before = com.jrpetty.mcassistant.entity.BankStair.lotsForTests(level, id);
        Kit.log("[VT] wo05 lots for a house: " + before[0] + " walked to, " + before[1] + " not");
        com.jrpetty.mcassistant.entity.BankStair.streetsForTests(id, 40);
        helper.onEachTick(() -> {
            if (com.jrpetty.mcassistant.entity.BankStair.cutForTests(id) == 0) return;
            int[] now = com.jrpetty.mcassistant.entity.BankStair.lotsForTests(level, id);
            List<BlockPos> way = com.jrpetty.mcassistant.entity.BankStair.pathForTests(id);
            BlockPos end = way.get(way.size() - 1);
            first.setOnGround(true);
            Path p = first.getNavigation().createPath(end, 1);
            Kit.log("[VT] wo05 at tick " + helper.getTick() + " a way of " + way.size() + " steps to " + end.subtract(heart).toShortString() + "; lots for a house now "
                + now[0] + " walked to, " + now[1] + " not; on foot " + (p == null ? "no path" : p.canReach() + " from " + first.blockPosition().subtract(heart).toShortString()));
            helper.assertTrue(before[1] >= 4, "lots past the cliff at the start: " + before[1]);
            helper.assertTrue(end.getY() == low + up, "its far end up on top: " + end.getY());
            // (Fewer lots in all by now: its fields have been laid out over some.)
            helper.assertTrue(now[1] == 0 && now[0] > before[0], "the lots up there walked to: " + now[0] + " after " + before[0] + ", " + now[1] + " not");
            helper.assertTrue(way.size() <= 90, "and by the near end of the cliff: " + way.size() + " steps");
            helper.succeed();
        });
    }

    /**
     * [home431] A house on a ledge three blocks over the ground, and no way up to it. The town looks at its doors in turn, sees that nobody can walk
     * to this one, and a hand builds steps up to it. (A household lived ten days in a house whose way in ended in the air.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "wo06_steps_to_a_door")
    public static void wo06_steps_to_a_door(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 3 + 2000);
        final int x = X + 3300;
        Kit.hold(level, x, Z, 80);
        Kit.prepare(level, x, Z, 80);
        int low = Kit.surface(level, x, Z).getY();
        BlockPos heart = new BlockPos(x, low, Z), house = new BlockPos(x + 62, low + 3, Z + 10);
        for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) for (int dy = 0; dy < 3; dy++)
            level.setBlock(new BlockPos(house.getX() + dx, low + dy, house.getZ() + dz), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2 | 16);
        VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(first != null, "a folk");
        for (int i = 0; i < 3; i++) VillageFolkSpawnerBlock.raise(level, heart.offset(2 + i, 0, 2), 0.0F);
        java.util.UUID id = first.ownerId();
        com.jrpetty.mcassistant.entity.Villages.Village v = com.jrpetty.mcassistant.entity.Villages.get(id);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", house, Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        com.jrpetty.mcassistant.village.Ledger.built(id, "house", house, Direction.NORTH);
        com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
        com.jrpetty.mcassistant.entity.BankStair.lookEveryForTests(20);
        com.jrpetty.mcassistant.entity.BankStair.homeForTests(house);
        List<BlockPos> doors = new ArrayList<>();
        for (com.jrpetty.mcassistant.entity.DoorWays.Door d : com.jrpetty.mcassistant.entity.DoorWays.doorsOf(level, new com.jrpetty.mcassistant.village.Ledger.Building("house", house, Direction.NORTH)))
            doors.add(d.pos().relative(d.out()));
        first.setNoAi(true);
        BlockPos out = heart.offset(40, 0, 8);
        java.util.function.BooleanSupplier walks = () -> {
            BlockPos was = first.blockPosition();
            first.moveTo(out.getX() + 0.5, low, out.getZ() + 0.5, 0.0F, 0.0F);
            first.setOnGround(true);
            boolean yes = false;
            for (BlockPos d : doors) { Path p = first.getNavigation().createPath(d, 0); yes |= p != null && p.canReach(); }
            first.moveTo(was.getX() + 0.5, was.getY(), was.getZ() + 0.5, 0.0F, 0.0F);
            return yes;
        };
        boolean before = walks.getAsBoolean();
        Kit.log("[VT] wo06 doorsteps " + doors.stream().map(d -> d.subtract(house).toShortString()).toList() + "; walked to at the start " + before);
        helper.onEachTick(() -> {
            if (com.jrpetty.mcassistant.entity.BankStair.cutForTests(id) == 0) return;
            List<BlockPos> way = com.jrpetty.mcassistant.entity.BankStair.pathForTests(id);
            boolean now = walks.getAsBoolean();
            Kit.log("[VT] wo06 at tick " + helper.getTick() + " a way of " + way.size() + " steps, its last ones " + way.subList(Math.max(0, way.size() - 8), way.size()).stream()
                .map(p -> p.subtract(house).toShortString()).toList() + "; walked to now " + now);
            helper.assertTrue(!before, "no way up to it at the start");
            helper.assertTrue(now, "a folk can walk to its door");
            helper.succeed();
        });
    }
}
