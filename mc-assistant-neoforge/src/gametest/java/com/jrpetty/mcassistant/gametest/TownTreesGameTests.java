package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.Avenues;
import com.jrpetty.mcassistant.entity.CityGreen;
import com.jrpetty.mcassistant.entity.GreatParks;
import com.jrpetty.mcassistant.entity.GroundCrew;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.TownDigs;
import com.jrpetty.mcassistant.entity.TownTrees;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.goal.GatherGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * [trees3] The town's own trees: none of its own on its first morning, its plantings only out of saplings its own leaves
 * let fall, its woodcutters on wild timber only, and its seed and saplings only ever off the grass and the leaves.
 * <ul>
 * <li><b>tt01</b>: a fresh town, the founders' saplings in its stores: no tree and no sapling on its avenues' verges, its
 *     square's greens or its park's tree spots, and a park laid out with not a log or a leaf in it; a sapling gathered
 *     off its leaves, and the park's next spot gets a sapling (never a grown tree), spent off what was gathered.</li>
 * <li><b>tt02</b>: a woodcutter between a tree on an avenue's verge, a tree the town booked as its own and a wild tree
 *     further off: it goes for the wild one, and may cut neither of the others.</li>
 * <li><b>tt03</b>: nothing gives the town seed or saplings while it lives a while on bare ground; leaves broken give the
 *     town exactly the saplings they dropped, a crew's felling puts exactly its leaves' saplings in the stores (or back
 *     in the ground), and grass cut gives exactly the seed it dropped.</li>
 * </ul>
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class TownTreesGameTests {

    private static final String EMPTY = "empty";
    private static final long DAY = 24000L * 4;

    private static void flat(ServerLevel level, int cx, int cz, int r) {
        BlockPos mid = Kit.surface(level, cx, cz);
        int y = mid.getY();
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                for (int dy = -3; dy < 0; dy++) {
                    level.setBlock(new BlockPos(x, y + dy, z), dy == -1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState(), 2 | 16);
                }
                for (int dy = 0; dy < 24; dy++) {
                    BlockPos p = new BlockPos(x, y + dy, z);
                    if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                }
            }
        }
    }

    private static VillageFolkEntity founder(GameTestHelper helper, int x, int z) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(DAY + 3000);
        level.setWeatherParameters(24000, 0, false, false);
        Kit.hold(level, x, z, 64);
        Kit.prepare(level, x, z, 64);
        flat(level, x, z, 56);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x, z), 0.0F);
        helper.assertTrue(f != null && f.ownerId() != null, "a village");
        return f;
    }

    private static List<VillageFolkEntity> more(GameTestHelper helper, BlockPos at, UUID village, int n) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(helper.getLevel(), Kit.surface(helper.getLevel(), at.getX() + 2 * i, at.getZ()), 0.0F);
            helper.assertTrue(f != null && village.equals(f.ownerId()), "another folk of the village");
            out.add(f);
        }
        return out;
    }

    /** A tree as the world grows one (leaves not persistent), its trunk's foot here. Returns its leaves. */
    private static List<BlockPos> tree(ServerLevel level, BlockPos foot) {
        List<BlockPos> leaves = new ArrayList<>();
        for (int i = 0; i < 5; i++) level.setBlock(foot.above(i), Blocks.OAK_LOG.defaultBlockState(), 3);
        BlockState leaf = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, false).setValue(LeavesBlock.DISTANCE, 1);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 3; dy <= 6; dy++) {
            if (dx == 0 && dz == 0 && dy < 5) continue;
            if (dy == 6 && (Math.abs(dx) == 2 || Math.abs(dz) == 2)) continue;
            BlockPos p = foot.offset(dx, dy, dz);
            level.setBlock(p, leaf, 2 | 16);
            leaves.add(p);
        }
        return leaves;
    }

    /** All of a kind the town holds: its stores, its folk's packs, and what lies on the ground round its heart. */
    private static int held(ServerLevel level, UUID id, BlockPos heart, Predicate<ItemStack> what) {
        int n = Market.stock(level, id, what);
        AABB box = new AABB(heart).inflate(64, 32, 64);
        for (VillageFolkEntity f : level.getEntitiesOfClass(VillageFolkEntity.class, box, e -> id.equals(e.ownerId()))) n += f.countCarried(what);
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, box, e -> e.isAlive() && what.test(e.getItem()))) n += e.getItem().getCount();
        return n;
    }

    private static int lying(ServerLevel level, BlockPos at, int r, Predicate<ItemStack> what) {
        int n = 0;
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(r), e -> e.isAlive() && what.test(e.getItem()))) n += e.getItem().getCount();
        return n;
    }

    // ============================================================ tt01: no tree on the first morning

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "tt01_first_morning")
    public static void tt01_first_morning(GameTestHelper helper) {
        int x = 27_700_000, z = 50_000;
        VillageFolkEntity first = founder(helper, x, z);
        ServerLevel level = helper.getLevel();
        UUID id = first.ownerId();
        BlockPos heart = Kit.surface(level, x, z);
        more(helper, heart.offset(6, 0, 6), id, 5);
        helper.runAtTickTime(10, () -> {
            Villages.Village v = Villages.get(id);
            Villages.ageForTests(id, Villages.Age.STONE);
            Predicate<ItemStack> saplings = s -> s.is(ItemTags.SAPLINGS);
            int inStores = Market.stock(level, id, saplings);
            // A park a block across laid out on the ground south-east of the square, as the council would at forty folk.
            int gx = heart.getX() + 30, gz = heart.getZ() + 30, gy = heart.getY() - 1;
            GreatParks.Green g = new GreatParks.Green(GreatParks.MID, gx, gz, gx + 21, gz + 21, gy, Direction.NORTH);
            GreatParks.addForTests(id, g);
            GreatParks.layAllForTests(level, id);
            Avenues.roundsForTests(level, v, 30);
            CityGreen.roundsForTests(level, v, 30);
            boolean planted = GreatParks.plantOneForTests(level, v, g);
            int logs = 0, leaves = 0, young = 0;
            for (BlockPos p : BlockPos.betweenClosed(new BlockPos(gx, gy + 1, gz), new BlockPos(gx + 21, gy + 10, gz + 21))) {
                BlockState st = level.getBlockState(p);
                if (st.is(BlockTags.LOGS)) logs++;
                if (st.is(BlockTags.LEAVES)) leaves++;
                if (st.is(BlockTags.SAPLINGS)) young++;
            }
            int verge = 0;
            for (BlockPos p : Avenues.spotsForTests(level, v)) {
                BlockState st = level.getBlockState(p);
                if (st.getBlock() instanceof SaplingBlock || st.is(BlockTags.LOGS)) verge++;
            }
            int greens = CityGreen.trees(level, v);
            List<BlockPos> spots = GreatParks.layoutForTests(g).trees();
            Kit.log("[VT] tt01 day 0: " + inStores + " saplings in the stores (the founders'), gathered " + TownTrees.gathered(id)
                + "; verge trees " + verge + ", greens' trees " + greens + "; the park: " + spots.size() + " tree spots, logs " + logs
                + ", leaves " + leaves + ", saplings " + young + ", planted " + planted);
            helper.assertTrue(TownTrees.gathered(id) == 0, "nothing gathered on the first morning: " + TownTrees.gathered(id));
            helper.assertTrue(verge == 0, "no tree on the avenues' verges: " + verge);
            helper.assertTrue(greens == 0, "no tree on the square's greens: " + greens);
            helper.assertTrue(spots.size() >= 3, "the park has its tree spots: " + spots.size());
            helper.assertTrue(logs == 0 && leaves == 0, "not a log or a leaf set down in the park: " + logs + " logs, " + leaves + " leaves");
            helper.assertTrue(young == 0 && !planted, "and no sapling with none gathered: " + young);
            // Two saplings off its own leaves: the park's next spot gets one of them, as a sapling.
            TownTrees.creditForTests(id, 2);
            if (inStores == 0) com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new ItemStack(Items.BIRCH_SAPLING, 2));
            int before = Market.stock(level, id, saplings);
            boolean now = GreatParks.plantOneForTests(level, v, g);
            BlockState at = level.getBlockState(spots.get(0));
            int after = Market.stock(level, id, saplings);
            Kit.log("[VT] tt01 gathered 2: planted " + now + ", the first spot " + at + "; stores " + before + " -> " + after
                + "; spare " + TownTrees.spare(id));
            helper.assertTrue(now && at.getBlock() instanceof SaplingBlock, "a sapling on the park's first spot: " + at);
            helper.assertTrue(before - after == 1, "out of the stores: " + before + " -> " + after);
            helper.assertTrue(TownTrees.spare(id) == 1, "spent off what was gathered: " + TownTrees.spare(id) + " spare");
            helper.assertTrue(TownTrees.oursForTests(level, spots.get(0)), "booked as the town's");
            helper.succeed();
        });
    }

    // ============================================================ tt02: the woodcutter fells wild timber only

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "tt02_wild_only")
    public static void tt02_wild_only(GameTestHelper helper) {
        int x = 27_702_000, z = 50_000;
        VillageFolkEntity cutter = founder(helper, x, z);
        ServerLevel level = helper.getLevel();
        UUID id = cutter.ownerId();
        BlockPos heart = Kit.surface(level, x, z);
        helper.runAtTickTime(10, () -> {
            Villages.Village v = Villages.get(id);
            // A tree on the first verge spot of the avenues, one the town planted in a household's garden (booked), and a
            // wild one further out.
            BlockPos avenue = Avenues.spotsForTests(level, v).get(0);
            BlockPos garden = Kit.surface(level, heart.getX() - 20, heart.getZ() + 20);
            BlockPos wild = Kit.surface(level, heart.getX() + 26, heart.getZ() + 26);
            tree(level, avenue);
            tree(level, garden);
            tree(level, wild);
            TownTrees.set(id, garden, false);                               // booked as the town's, not for show
            // The cutter stands nearer the town's two than the wild one.
            BlockPos stand = Kit.surface(level, heart.getX() - 8, heart.getZ() + 12);
            cutter.moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
            cutter.setWorkZone(null);
            BlockPos hit = new GatherGoal(cutter).nearestForTests(GatherGoal.Kind.LOGS);
            boolean oursAvenue = TownTrees.oursForTests(level, avenue.above(2)), oursGarden = TownTrees.oursForTests(level, garden.above(2));
            boolean oursWild = TownTrees.oursForTests(level, wild.above(2));
            boolean cutAvenue = TownDigs.mayCut(cutter, GatherGoal.Kind.LOGS, avenue), cutGarden = TownDigs.mayCut(cutter, GatherGoal.Kind.LOGS, garden);
            boolean cutWild = TownDigs.mayCut(cutter, GatherGoal.Kind.LOGS, wild);
            Kit.log("[VT] tt02 avenue " + avenue.toShortString() + " ours " + oursAvenue + " cut " + cutAvenue + "; garden " + garden.toShortString()
                + " ours " + oursGarden + " cut " + cutGarden + "; wild " + wild.toShortString() + " ours " + oursWild + " cut " + cutWild
                + "; the cutter goes for " + (hit == null ? "nothing" : hit.toShortString()));
            helper.assertTrue(oursAvenue && oursGarden && !oursWild, "the avenue's and the garden's trees the town's, the wild one not");
            helper.assertTrue(!cutAvenue && !cutGarden && cutWild, "only the wild tree may be cut");
            helper.assertTrue(hit != null && Math.abs(hit.getX() - wild.getX()) <= 2 && Math.abs(hit.getZ() - wild.getZ()) <= 2,
                "the woodcutter goes for the wild tree: " + hit);
            helper.succeed();
        });
    }

    // ============================================================ tt03: seed and saplings only off grass and leaves

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "tt03_gathered_only")
    public static void tt03_gathered_only(GameTestHelper helper) {
        int x = 27_704_000, z = 50_000;
        VillageFolkEntity first = founder(helper, x, z);
        ServerLevel level = helper.getLevel();
        UUID id = first.ownerId();
        BlockPos heart = Kit.surface(level, x, z);
        more(helper, heart.offset(6, 0, 6), id, 3);
        Predicate<ItemStack> saplings = s -> s.is(ItemTags.SAPLINGS), seeds = s -> s.is(Items.WHEAT_SEEDS);
        int[] start = new int[2];
        helper.runAtTickTime(10, () -> {
            start[0] = held(level, id, heart, saplings);
            start[1] = held(level, id, heart, seeds);
        });
        // A quarter of a minute of the town's life on bare ground: nothing to cut, so nothing more to plant with.
        helper.runAtTickTime(310, () -> {
            Villages.Village v = Villages.get(id);
            int sap = held(level, id, heart, saplings), seed = held(level, id, heart, seeds);
            Kit.log("[VT] tt03 a while on bare ground: saplings " + start[0] + " -> " + sap + ", seed " + start[1] + " -> " + seed
                + ", gathered " + TownTrees.gathered(id));
            helper.assertTrue(sap <= start[0], "no sapling from nowhere: " + start[0] + " -> " + sap);
            helper.assertTrue(seed <= start[1], "no seed from nowhere: " + start[1] + " -> " + seed);
            helper.assertTrue(TownTrees.gathered(id) == 0, "nothing gathered with no leaf broken: " + TownTrees.gathered(id));
            // Leaves broken by a folk of the town: what they drop is the town's gathering, sapling for sapling.
            BlockPos at = Kit.surface(level, heart.getX() + 24, heart.getZ() - 24);
            List<BlockPos> leaves = tree(level, at);
            int lyingBefore = lying(level, at, 10, saplings);
            for (BlockPos p : leaves) level.destroyBlock(p, true, first);
            int dropped = lying(level, at, 10, saplings) - lyingBefore;
            int gathered = TownTrees.gathered(id);
            Kit.log("[VT] tt03 " + leaves.size() + " leaves broken: " + dropped + " saplings dropped, gathered " + gathered);
            helper.assertTrue(gathered == dropped, "the town's gathering is the leaves' own drop: " + gathered + " for " + dropped);
            // A crew's felling: the leaves' own loot, into the stores or set again in the ground.
            BlockPos foot = Kit.surface(level, heart.getX() - 24, heart.getZ() - 24);
            List<BlockPos> crown = tree(level, foot);
            int storesBefore = Market.stock(level, id, saplings);
            long replantedBefore = GroundCrew.replanted;
            int g0 = TownTrees.gathered(id);
            boolean felled = GroundCrew.fellForTests(level, v, foot);
            int storesAfter = Market.stock(level, id, saplings);
            long set = GroundCrew.replanted - replantedBefore;
            int g1 = TownTrees.gathered(id) - g0;
            Kit.log("[VT] tt03 the crew felled " + felled + " (" + crown.size() + " leaves): stores " + storesBefore + " -> " + storesAfter
                + ", set again " + set + ", gathered " + g1);
            helper.assertTrue(felled && level.getBlockState(foot).isAir(), "felled whole");
            helper.assertTrue(storesAfter - storesBefore + set == g1, "every sapling of it a leaf's: " + (storesAfter - storesBefore) + " + " + set + " for " + g1);
            // Grass cut: the seed it drops and no more.
            int seedBefore = held(level, id, heart, seeds);
            int cut = 0;
            for (int i = 0; i < 48; i++) {
                BlockPos p = Kit.surface(level, heart.getX() - 30 + (i % 8), heart.getZ() + 30 + i / 8);
                level.setBlock(p, Blocks.SHORT_GRASS.defaultBlockState(), 3);
                if (level.destroyBlock(p, true, first)) cut++;
            }
            int seedAfter = held(level, id, heart, seeds), seedLying = lying(level, heart.offset(-27, 0, 33), 8, seeds);
            Kit.log("[VT] tt03 " + cut + " tufts of grass cut: seed " + seedBefore + " -> " + seedAfter + " (" + seedLying + " lying where it fell)");
            helper.assertTrue(cut == 48, "the grass cut: " + cut);
            helper.assertTrue(seedAfter - seedBefore == seedLying, "the seed is the grass's own drop: " + (seedAfter - seedBefore) + " for " + seedLying);
            helper.succeed();
        });
    }
}
