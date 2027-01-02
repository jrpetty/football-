package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.CastleWall;
import com.jrpetty.mcassistant.entity.Muster;
import com.jrpetty.mcassistant.entity.Raids;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import com.jrpetty.mcassistant.village.WallPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [defence] The town wall round the whole town (CastleWall, WallPlan) and the muster at the square in a raid (Muster).
 * A wall planned round a town encloses every lot it has built on and its square, and crosses no building, road, field
 * or water; a gatehouse on each avenue and a postern on a paved cross street; the walkway, the battlements, the towers,
 * their ladders and the steps up; the age's stone, paid out of the stores and refaced as the town comes of age; moved
 * out when the town grows past it, the old line taken down. And when the bell rings, every folk not of the watch
 * gathers in the middle of the square, the guards ring them round facing out (more than the ring wants go up on the
 * wall), the ring holds against what comes at it, and at the all-clear the folk go back to what they were doing.
 *
 * <p>Each test has its own batch and its own ground: x 1740000 to 1759999, z 66000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class DefenceGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 66000;

    // ------------------------------------------------------------------ helpers

    /** Level grass over earth, everything over it cleared, this far round. */
    private static BlockPos flat(ServerLevel level, int cx, int cz, int r) {
        int y = Kit.surface(level, cx, cz).getY();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                for (int dy = -4; dy < 0; dy++) {
                    level.setBlock(p.set(x, y + dy, z), dy == -1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState(), 2 | 16);
                }
                for (int dy = 0; dy < 24; dy++) {
                    if (!level.getBlockState(p.set(x, y + dy, z)).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                }
            }
        }
        return new BlockPos(cx, y, cz);
    }

    private static void ground(ServerLevel level, int cx, int cz, int r) {
        Kit.hold(level, cx, cz, r);
        Kit.prepare(level, cx, cz, r);
    }

    private static int[] box(TownPlan.Lot l) {
        boolean turned = l.back() == TownPlan.EAST || l.back() == TownPlan.WEST;
        return new int[]{ l.x(), l.z(), turned ? l.halfDeep() : l.halfAcross(), turned ? l.halfAcross() : l.halfDeep() };
    }

    /** The first ordinary lot of the plan whose box matches. */
    private static TownPlan.Lot lot(java.util.function.Predicate<int[]> where) {
        for (TownPlan.Lot l : TownPlan.lots()) if (l.kind() == TownPlan.Kind.LOT && where.test(box(l))) return l;
        throw new IllegalStateException("no such lot");
    }

    /** A house on the books on each of these lots (the ground left as it is: only the plan is under test). */
    static List<int[]> built(UUID village, BlockPos heart, List<TownPlan.Lot> lots) {
        List<int[]> out = new ArrayList<>();
        for (TownPlan.Lot l : lots) {
            Ledger.built(village, "house", heart.offset(l.x(), 0, l.z()), Villages.direction(l.back()).getOpposite());
            out.add(box(l));
        }
        return out;
    }

    /** Lots all round the first block, and these others. */
    static List<TownPlan.Lot> firstBlock() {
        List<TownPlan.Lot> out = new ArrayList<>();
        out.add(lot(b -> b[1] - b[3] <= -38 + 10 && b[1] - b[3] >= -38 && Math.abs(b[0]) < 30));   // out to the north edge
        out.add(lot(b -> b[0] + b[2] >= 28 && b[0] + b[2] <= 38 && Math.abs(b[1]) < 30));          // the east
        out.add(lot(b -> b[1] + b[3] >= 28 && b[1] + b[3] <= 38 && Math.abs(b[0]) < 30));          // the south
        out.add(lot(b -> b[0] - b[2] <= -28 && b[0] - b[2] >= -38 && Math.abs(b[1]) < 30));        // the west
        out.add(lot(b -> Math.max(Math.abs(b[0]) + b[2], Math.abs(b[1]) + b[3]) <= 27));            // by the square
        return out;
    }

    private static TownPlan.Lot ringOneEast() {
        return lot(b -> b[0] - b[2] >= 53 && b[0] + b[2] <= 63 && Math.abs(b[1]) < 20);
    }

    private static int count(ServerLevel level, BlockPos heart, WallPlan.Sides s, java.util.function.Predicate<BlockState> what) {
        int n = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        List<int[]> cols = new ArrayList<>(WallPlan.columns(s, WallPlan.towers(s)));
        // And the gates' dressing out in front of each arch (the sign, the lanterns' brackets).
        for (int side = 0; side < 4; side++) {
            for (int a = -WallPlan.GATE; a <= WallPlan.GATE; a++) cols.add(WallPlan.offset(side, s.of(side) + WallPlan.THICK, a));
        }
        for (int[] col : cols) {
            for (int dy = -4; dy <= 16; dy++) {
                if (what.test(level.getBlockState(p.set(heart.getX() + col[0], heart.getY() + dy, heart.getZ() + col[1])))) n++;
            }
        }
        return n;
    }

    /** A marked store chest by the heart, filled with these. */
    private static Container stores(ServerLevel level, BlockPos heart, int dx, int dz, ItemStack... goods) {
        BlockPos chest = Kit.surface(level, heart.getX() + dx, heart.getZ() + dz);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, chest);
        Container box = (Container) level.getBlockEntity(chest);
        for (int i = 0; i < goods.length; i++) box.setItem(i, goods[i]);
        return box;
    }

    private static ItemStack[] stacks(net.minecraft.world.item.Item item, int n) {
        List<ItemStack> out = new ArrayList<>();
        while (n > 0) {
            int k = Math.min(64, n);
            out.add(new ItemStack(item, k));
            n -= k;
        }
        return out.toArray(new ItemStack[0]);
    }

    private static int stock(ServerLevel level, UUID village, net.minecraft.world.item.Item item) {
        return com.jrpetty.mcassistant.entity.Market.stock(level, village, s -> s.is(item));
    }

    private static void emptyStores(ServerLevel level, UUID village) {
        for (BlockPos p : Villages.storeChests(level, village)) {
            if (level.getBlockEntity(p) instanceof Container c) {
                c.clearContent();
                c.setChanged();
            }
        }
    }

    private static VillageFolkEntity guard(ServerLevel level, BlockPos at) {
        VillageFolkEntity g = VillageFolkSpawnerBlock.raise(level, at, 0.0F);
        if (g == null) return null;
        if (!g.takeUpTrade(StationTask.GUARD)) g.setJob(StationTask.GUARD);
        g.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        g.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        g.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        g.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        g.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        g.insertItem(new ItemStack(Items.BREAD, 16));
        return g;
    }

    private static double flatDist(net.minecraft.world.entity.Entity e, BlockPos p) {
        double dx = e.getX() - (p.getX() + 0.5), dz = e.getZ() - (p.getZ() + 0.5);
        return Math.sqrt(dx * dx + dz * dz);
    }

    // ------------------------------------------------------------------ dw01: the wall planned and built

    /**
     * A Stone Age town with houses on its first block all round and one on the next ring out to the east. Its wall is
     * planned on the plan's lines (42 out, 67 to the east, with the street before it clear) and enclosing every lot
     * built and the square; a field and a pond on its line are built over (no gap), a lamp post (not the town's) is
     * gone round and left as it was, a paved cross street goes out through a postern with doors under an arch; a
     * gatehouse on each avenue; the
     * walkway capped, the battlements, a lantern on the merlons, torches on the inner face; the towers with their
     * ladders and crenels; the steps up from inside; all in cobblestone; the ring kept off the lots.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "dw01_the_wall")
    public static void dw01_the_wall(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1740000;
        ground(level, x, Z, 96);
        BlockPos heart = flat(level, x, Z, 84);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 6000L);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(a != null, "a town");
        UUID village = a.ownerId();
        Villages.Village v = Villages.get(village);
        Villages.ageForTests(village, Villages.Age.STONE);
        CastleWall.standDownForTests(false);
        CastleWall.readyForTests(true);
        List<TownPlan.Lot> lots = firstBlock();
        lots.add(ringOneEast());
        List<int[]> boxes = built(village, heart, lots);
        // On the wall's line: a lamp post (north), a field (west), a pond (south); a paved street out north.
        BlockPos post = heart.offset(-30, 0, -43);
        level.setBlock(post, Blocks.OAK_FENCE.defaultBlockState(), 3);
        level.setBlock(post.above(), Blocks.OAK_FENCE.defaultBlockState(), 3);
        level.setBlock(post.above(2), Blocks.LANTERN.defaultBlockState(), 3);
        BlockPos field = heart.offset(-43, -1, 20);
        level.setBlock(field, Blocks.FARMLAND.defaultBlockState(), 3);
        BlockPos pond = heart.offset(20, -1, 43);
        level.setBlock(pond, Blocks.WATER.defaultBlockState(), 3);
        for (int sx = 14; sx <= 16; sx++) {
            for (int sz = -30; sz >= -60; sz--) level.setBlock(heart.offset(sx, -1, sz), Blocks.COBBLESTONE.defaultBlockState(), 3);
        }
        WallPlan.Sides s = CastleWall.plannedForTests(level, v);
        Kit.log("dw01 the wall planned: " + s);
        helper.assertTrue(s != null, "the wall planned (its ground loaded)");
        helper.assertTrue(s.equals(new WallPlan.Sides(42, 67, 42, 42)), "on the plan's lines, the east out a ring: " + s);
        for (int[] b : boxes) helper.assertTrue(WallPlan.encloses(s, b[0], b[1], b[2], b[3]), "the lot at " + b[0] + "," + b[1] + " inside the wall");
        helper.assertTrue(WallPlan.encloses(s, 0, 0, TownPlan.PLAZA, TownPlan.PLAZA), "the square inside the wall");
        // The ring kept off: the next ring's inward lots on the north side are, the first block's are not.
        TownPlan.Lot onRing = lot(b -> b[1] - b[3] <= -42 && b[1] - b[3] >= -52 && Math.abs(b[0]) < 30);
        helper.assertTrue(CastleWall.keptOff(village, onRing), "a lot on the wall's ring kept off");
        helper.assertTrue(!CastleWall.keptOff(village, lots.get(0)), "a first-block lot not kept off");

        long t0 = System.nanoTime();
        int laid = CastleWall.buildNow(level, v, true);
        int[] counts = CastleWall.countsForTests(village);
        Kit.log("dw01 built " + laid + " blocks in " + (System.nanoTime() - t0) / 1_000_000L + " ms: " + counts[0] + " of " + counts[1]
            + " laid, " + counts[2] + " left out | " + String.join(" | ", CastleWall.lines(level, v)));
        helper.assertTrue(counts[1] > 6000 && counts[0] * 100 >= counts[1] * 97, "the wall laid: " + counts[0] + " of " + counts[1]);

        // The lamp post is not the town's: left as it was, the wall gone round it. No gap at the field and the pond.
        helper.assertTrue(level.getBlockState(post).is(Blocks.OAK_FENCE) && level.getBlockState(post.above(2)).is(Blocks.LANTERN), "the lamp post left be");
        helper.assertTrue(String.join(" ", CastleWall.lines(level, v)).contains("round an unknown build"), "the wall gone round the lamp post");
        for (BlockPos p : new BlockPos[]{ field.above(), pond }) {
            helper.assertTrue(level.getBlockState(p.above()).is(Blocks.COBBLESTONE) || level.getBlockState(p.above()).is(Blocks.MOSSY_COBBLESTONE),
                "the wall stands at " + p.toShortString() + ": " + level.getBlockState(p.above()));
        }
        // The street out north: a postern, open over the paving inside under its arch, doors in the outer face.
        for (int sx = 14; sx <= 16; sx++) {
            for (int h = 0; h <= 1; h++) {
                helper.assertTrue(level.getBlockState(heart.offset(sx, h, -42)).isAir(), "the postern open at " + sx + " h" + h);
            }
            BlockState arch = level.getBlockState(heart.offset(sx, 2, -42));
            helper.assertTrue(sx == 15 ? arch.isAir() : arch.is(Blocks.COBBLESTONE_STAIRS), "the postern's arch at " + sx + ": " + arch);
            helper.assertTrue(level.getBlockState(heart.offset(sx, 0, -44)).getBlock() instanceof DoorBlock, "a door in the postern at " + sx);
            helper.assertTrue(level.getBlockState(heart.offset(sx, 3, -42)).is(Blocks.COBBLESTONE), "the wall over the postern at " + sx);
            helper.assertTrue(level.getBlockState(heart.offset(sx, -1, -42)).is(Blocks.COBBLESTONE), "the street's paving under it");
        }
        // A gatehouse on each avenue: five doors in the gate, the flanking towers either side.
        int[] gateDoors = new int[4];
        for (BlockPos d : CastleWall.doorsForTests(village)) {
            int dx = d.getX() - heart.getX(), dz = d.getZ() - heart.getZ();
            for (int side = 0; side < 4; side++) {
                if (WallPlan.out(side, dx, dz) == s.of(side) + 2 && Math.abs(WallPlan.across(side, dx, dz)) <= 2) gateDoors[side]++;
            }
        }
        Kit.log("dw01 gate doors " + java.util.Arrays.toString(gateDoors) + ", all doors " + CastleWall.doorsForTests(village).size());
        for (int side = 0; side < 4; side++) helper.assertTrue(gateDoors[side] == 5, "a gate of five doors on side " + side + ": " + gateDoors[side]);
        for (BlockPos d : CastleWall.doorsForTests(village)) {
            helper.assertTrue(level.getBlockState(d).getBlock() instanceof DoorBlock, "a door hung at " + d.toShortString());
        }
        for (WallPlan.Tower t : WallPlan.towers(s)) {
            if (t.kind() != WallPlan.TowerKind.FLANK) continue;
            int[] m = t.middle();
            helper.assertTrue(level.getBlockState(heart.offset(m[0], 3, m[1])).is(Blocks.COBBLESTONE), "a gatehouse tower at " + m[0] + "," + m[1]);
        }
        // The walkway along the north: capped, clear over it, the battlements on its outer face.
        int top = CastleWall.topForTests(village, TownPlan.NORTH, -20);
        helper.assertTrue(top == heart.getY() + 5, "five high in the Stone Age: " + (top - heart.getY()));
        for (int ax = -21; ax <= -15; ax++) {                      // a plain run of curtain, between two towers
            for (int z = -42; z >= -43; z--) {
                helper.assertTrue(level.getBlockState(new BlockPos(heart.getX() + ax, top - 1, heart.getZ() + z)).is(Blocks.COBBLESTONE), "the walkway's cap at " + ax + "," + z);
                helper.assertTrue(level.getBlockState(new BlockPos(heart.getX() + ax, top, heart.getZ() + z)).isAir()
                    && level.getBlockState(new BlockPos(heart.getX() + ax, top + 1, heart.getZ() + z)).isAir(), "the walkway clear at " + ax + "," + z);
            }
            boolean merlon = Math.floorMod(ax, 2) == 0;
            BlockState b = level.getBlockState(new BlockPos(heart.getX() + ax, top, heart.getZ() - 44));
            helper.assertTrue(merlon ? b.is(Blocks.COBBLESTONE) : b.isAir(), "the battlements at " + ax + ": " + b);
        }
        helper.assertTrue(level.getBlockState(new BlockPos(heart.getX() - 16, top + 1, heart.getZ() - 44)).is(Blocks.LANTERN), "a lantern on a merlon");
        helper.assertTrue(level.getBlockState(new BlockPos(heart.getX() - 20, heart.getY() + 3, heart.getZ() - 41)).is(Blocks.WALL_TORCH), "a torch on the inner face");
        // The towers: a ladder up from the street inside each tower of a side, the corners crenellated.
        int ladders = count(level, heart, s, st -> st.is(Blocks.LADDER));
        int steps = count(level, heart, s, st -> st.is(Blocks.COBBLESTONE_STAIRS));
        Kit.log("dw01 ladders " + ladders + ", steps " + steps + ", towers " + WallPlan.towers(s).size());
        helper.assertTrue(ladders >= 6 * (WallPlan.towers(s).size() - 4), "ladders up the towers: " + ladders);
        helper.assertTrue(steps >= 8 * 5, "eight flights of five steps up: " + steps);
        WallPlan.Tower ne = WallPlan.towers(s).get(0);
        int cornerTop = top + 3;
        boolean crenel = false;
        for (int dy = -2; dy <= 3; dy++) {
            if (level.getBlockState(new BlockPos(heart.getX() + ne.x1(), cornerTop + dy, heart.getZ() + ne.z0())).is(Blocks.COBBLESTONE)
                && level.getBlockState(new BlockPos(heart.getX() + ne.x1(), cornerTop + dy + 1, heart.getZ() + ne.z0())).isAir()) crenel = true;
        }
        helper.assertTrue(crenel, "the north-east tower crenellated at its outer corner");
        // The Stone Age's stone, none of the other ages'.
        int cobble = count(level, heart, s, st -> st.is(Blocks.COBBLESTONE) || st.is(Blocks.MOSSY_COBBLESTONE));
        int other = count(level, heart, s, st -> st.is(Blocks.STONE_BRICKS) || st.is(Blocks.DEEPSLATE_BRICKS) || st.is(BlockTags.LOGS));
        Kit.log("dw01 cobblestone " + cobble + ", other ages' " + other);
        helper.assertTrue(cobble > 5000 && other == 0, "cobblestone, as the Stone Age builds: " + cobble + " (other " + other + ")");
        WallHeightGameTests.assertCaps(helper, level, village, heart, "dw01");
        CastleWall.standDownForTests(true);
        helper.succeed();
    }

    // ------------------------------------------------------------------ dw02: by age, out of the stores

    /**
     * A Wood Age palisade of logs, built for the pictures; then the town comes into the Iron Age with stone bricks and
     * smooth stone in its stores, and the wall is refaced and raised out of them, a block higher: every stone brick laid
     * came out of the stores, the stores kept back what the builders want, and the logs it took down went back in.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "dw02_by_age")
    public static void dw02_by_age(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1742000;
        ground(level, x, Z, 70);
        BlockPos heart = flat(level, x, Z, 60);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 6000L);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(a != null, "a town");
        UUID village = a.ownerId();
        Villages.Village v = Villages.get(village);
        Villages.ageForTests(village, Villages.Age.WOOD);
        CastleWall.standDownForTests(false);
        CastleWall.readyForTests(true);
        built(village, heart, firstBlock());
        WallPlan.Sides s = CastleWall.plannedForTests(level, v);
        helper.assertTrue(WallPlan.first().equals(s), "the first wall: " + s);
        CastleWall.buildNow(level, v, true);
        int logs = count(level, heart, s, st -> st.is(BlockTags.LOGS));
        int planks = count(level, heart, s, st -> st.is(BlockTags.PLANKS));
        int woodTop = CastleWall.topForTests(village, TownPlan.NORTH, -20);
        Kit.log("dw02 the palisade: " + logs + " logs, " + planks + " planks, the walk " + (woodTop - heart.getY()) + " up");
        helper.assertTrue(logs > 4000 && planks > 300, "a log palisade with plank walks: " + logs + " logs, " + planks + " planks");

        // The Iron Age, and the stone for it in the stores: two chests short of the whole wall.
        Villages.ageForTests(village, Villages.Age.IRON);
        emptyStores(level, village);
        for (int i = 0; i < 4; i++) stores(level, heart, -6 + 2 * i, -6, stacks(Items.STONE_BRICKS, 27 * 64));
        stores(level, heart, 4, -6, stacks(Items.SMOOTH_STONE, 27 * 64));
        stores(level, heart, 6, -6);
        stores(level, heart, 8, -6);
        stores(level, heart, 10, -6);
        int bricks0 = stock(level, village, Items.STONE_BRICKS), smooth0 = stock(level, village, Items.SMOOTH_STONE);
        int set = CastleWall.buildNow(level, v, false);
        int bricks1 = stock(level, village, Items.STONE_BRICKS), smooth1 = stock(level, village, Items.SMOOTH_STONE);
        int logsBack = com.jrpetty.mcassistant.entity.Market.stock(level, village, st -> st.is(net.minecraft.tags.ItemTags.LOGS));
        int laidBricks = count(level, heart, s, st -> st.is(Blocks.STONE_BRICKS));
        int laidSmooth = count(level, heart, s, st -> st.is(Blocks.SMOOTH_STONE));
        int stairs = count(level, heart, s, st -> st.is(Blocks.STONE_BRICK_STAIRS));
        int ironTop = CastleWall.topForTests(village, TownPlan.NORTH, -20);
        Kit.log("dw02 the Iron Age: " + set + " set; bricks " + bricks0 + " -> " + bricks1 + " (laid " + laidBricks + " + " + stairs
            + " steps), smooth " + smooth0 + " -> " + smooth1 + " (laid " + laidSmooth + "), logs back " + logsBack
            + ", the walk " + (ironTop - heart.getY()) + " up | " + String.join(" | ", CastleWall.lines(level, v)));
        helper.assertTrue(laidBricks > 1000, "the wall refaced in stone bricks: " + laidBricks);
        helper.assertTrue(bricks0 - bricks1 == laidBricks + stairs, "every brick out of the stores: " + (bricks0 - bricks1) + " taken, "
            + (laidBricks + stairs) + " laid");
        helper.assertTrue(smooth0 - smooth1 == laidSmooth && laidSmooth > 100, "smooth stone caps out of the stores: " + laidSmooth);
        helper.assertTrue(bricks1 >= 48 || smooth1 >= 48, "the stores kept something back for the builders");
        helper.assertTrue(logsBack > 500, "the palisade's logs back into the stores: " + logsBack);
        helper.assertTrue(ironTop == woodTop + 1, "a block higher in the Iron Age: " + (woodTop - heart.getY()) + " -> " + (ironTop - heart.getY()));
        // The north gatehouse (the first section) all of stone now, six high.
        int gateLogs = 0;
        for (int dz = -48; dz <= -42; dz++) {
            for (int dx = -9; dx <= 9; dx++) {
                for (int dy = 0; dy <= 10; dy++) if (level.getBlockState(heart.offset(dx, dy, dz)).is(BlockTags.LOGS)) gateLogs++;
            }
        }
        helper.assertTrue(gateLogs == 0, "no log left in the north gatehouse: " + gateLogs);
        WallHeightGameTests.assertCaps(helper, level, village, heart, "dw02");
        CastleWall.standDownForTests(true);
        helper.succeed();
    }

    // ------------------------------------------------------------------ dw03: moved out

    /**
     * A town with its wall up round its first block takes a lot past it to the east: the east line moves out a ring,
     * the new section goes up, the old east line comes down (its stone into the stores) and the lots on it are offered
     * again; the north and south walls run on out to the new corner.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "dw03_moved_out")
    public static void dw03_moved_out(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1744000;
        ground(level, x, Z, 96);
        BlockPos heart = flat(level, x, Z, 84);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 6000L);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(a != null, "a town");
        UUID village = a.ownerId();
        Villages.Village v = Villages.get(village);
        Villages.ageForTests(village, Villages.Age.STONE);
        CastleWall.standDownForTests(false);
        CastleWall.readyForTests(true);
        built(village, heart, firstBlock());
        CastleWall.buildNow(level, v, true);
        WallPlan.Sides first = CastleWall.sides(village);
        helper.assertTrue(first.equals(WallPlan.first()), "the first wall: " + first);
        BlockPos oldEast = heart.offset(43, 2, 20);
        helper.assertTrue(level.getBlockState(oldEast).is(Blocks.COBBLESTONE), "the east wall up at 43");
        TownPlan.Lot inward = lot(b -> b[0] - b[2] >= 42 && b[0] - b[2] <= 52 && Math.abs(b[1]) < 30);
        helper.assertTrue(CastleWall.keptOff(village, inward), "the lot on the east wall's ring kept off");
        // The town takes a lot past the wall.
        built(village, heart, List.of(ringOneEast()));
        CastleWall.buildNow(level, v, true);
        WallPlan.Sides now = CastleWall.sides(village);
        Kit.log("dw03 the wall moved: " + first + " -> " + now + " | " + String.join(" | ", CastleWall.lines(level, v)));
        helper.assertTrue(now.equals(new WallPlan.Sides(42, 67, 42, 42)), "the east line out a ring: " + now);
        helper.assertTrue(level.getBlockState(heart.offset(68, 2, 20)).is(Blocks.COBBLESTONE), "the new east wall up at 68");
        helper.assertTrue(level.getBlockState(heart.offset(60, 2, -43)).is(Blocks.COBBLESTONE), "the north wall run on out to the new corner");
        int left = 0;
        for (int dz = -30; dz <= 30; dz++) {
            for (int dx = 42; dx <= 48; dx++) {
                for (int dy = 0; dy <= 10; dy++) {
                    BlockState b = level.getBlockState(heart.offset(dx, dy, dz));
                    if (b.is(Blocks.COBBLESTONE) || b.is(Blocks.LADDER) || b.getBlock() instanceof DoorBlock || b.is(Blocks.COBBLESTONE_STAIRS)) left++;
                }
            }
        }
        helper.assertTrue(left == 0, "the old east line taken down: " + left + " blocks of it left");
        helper.assertTrue(!CastleWall.keptOff(village, inward), "its line given back to the lots");
        boolean told = false;
        for (Villages.News n : Villages.news(village)) if (n.text().contains("old wall was taken down")) told = true;
        helper.assertTrue(told, "the town's news has the old wall coming down");
        WallHeightGameTests.assertCaps(helper, level, village, heart, "dw03");
        CastleWall.standDownForTests(true);
        helper.succeed();
    }

    // ------------------------------------------------------------------ dw04: the muster

    /**
     * The bell rings on a town of seven folk (a child among them) and nine guards round a walled square. Every folk not
     * of the watch makes for the square and gathers in the middle of it, the child among the nearest the middle; as many
     * guards as the ring wants stand evenly round them, facing out, and those over go up on the wall with bows. Two
     * zombies come at the square: the ring steps out and kills them, and nobody of the town is hurt; the guards go back
     * to their places. At the all-clear the folk go back to what they were doing, and the history has the muster.
     */
    @GameTest(template = EMPTY, timeoutTicks = 3600, batch = "dw04_muster")
    public static void dw04_muster(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Kit.noLeftoverPlayers(level);
        final int x = 1746000;
        ground(level, x, Z, 64);
        BlockPos heart = flat(level, x, Z, 56);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 3000L);
        List<VillageFolkEntity> folk = new ArrayList<>();
        List<VillageFolkEntity> watch = new ArrayList<>();
        VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, heart.offset(30, 0, 0), 0.0F);
        helper.assertTrue(first != null, "a town");
        folk.add(first);
        UUID village = first.ownerId();
        Villages.Village v = Villages.get(village);
        Villages.ageForTests(village, Villages.Age.STONE);
        // The square's wall, as the builders leave it, and its gates and posts.
        BuildGoal.stamp(level, "fortify", v.centre(), Direction.NORTH, TownPlan.PLAZA,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        Villages.noteProject(village, "fortify", level.getGameTime());
        Villages.builtAtForTests(village, "fortify", v.centre());
        com.jrpetty.mcassistant.entity.Watch.keep(level, v, true);
        int[][] out = { { 24, 6 }, { -26, 8 }, { 6, 28 }, { -8, -27 }, { 30, -20 }, { -30, -24 } };
        for (int[] o : out) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, v.centre().offset(o[0], 0, o[1]), 0.0F);
            helper.assertTrue(f != null, "a folk");
            folk.add(f);
        }
        VillageFolkEntity child = folk.get(1);
        child.setChild(true);
        child.bornDaysAgo(1);
        for (int i = 0; i < 9; i++) {
            VillageFolkEntity g = guard(level, v.centre().offset(-6 + (i % 3) * 6, 0, -6 + (i / 3) * 6));
            helper.assertTrue(g != null, "a guard");
            g.insertItem(new ItemStack(Items.BOW));
            g.insertItem(new ItemStack(Items.ARROW, 48));
            watch.add(g);
        }
        for (VillageFolkEntity f : folk) if (!f.isBaby()) f.setJob(StationTask.FARM);
        Muster.forTests(true);
        // The bell, for something on the approach that has not come yet.
        Raids.warAlarm(level, v, "raiders sighted", Direction.EAST, 1400L);
        BlockPos at = Muster.pointForTests(village);
        double[] size = Muster.sizeForTests(village);
        Kit.log("dw04 the muster at " + (at == null ? "nowhere" : at.toShortString()) + " (heart " + v.centre().toShortString()
            + "), crowd " + String.format("%.1f", size[0]) + ", ring " + String.format("%.1f", size[1]) + ", ring wants " + (int) size[2]);
        helper.assertTrue(at != null, "a place on the square");
        helper.assertTrue(Math.max(Math.abs(at.getX() - v.centre().getX()), Math.abs(at.getZ() - v.centre().getZ())) < TownPlan.PLAZA, "on the square");
        final int[] phase = { 0 };
        final long[] since = { 0 };
        final List<Mob> zombies = new ArrayList<>();
        final Map<UUID, Float> health = new HashMap<>();
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t % 40 == 0) {
                StringBuilder sb = new StringBuilder("dw04 t" + t + " phase " + phase[0] + " alarm " + Raids.underAlarm(village) + ": folk");
                for (VillageFolkEntity f : folk) sb.append(String.format(" %.1f", flatDist(f, at)));
                sb.append("; guards");
                for (VillageFolkEntity g : watch) sb.append(String.format(" %.1f%s", flatDist(g, at), g.holdingAPost() ? "^" : ""));
                for (VillageFolkEntity g : watch) {
                    BlockPos m = Muster.markForTests(level, v, g);
                    if (m == null || Muster.onMarkForTests(level, v, g)) continue;
                    sb.append(" | off its mark: at ").append(g.blockPosition().subtract(at).toShortString()).append(" mark ").append(m.subtract(at).toShortString())
                        .append(" ").append(level.getBlockState(m)).append(" on ").append(level.getBlockState(m.below())).append(g.getNavigation().isDone() ? " (stopped)" : "");
                }
                if (phase[0] == 0 && t % 200 == 0) {
                    List<VillageFolkEntity> ring = Muster.ringForTests(level, v);
                    for (VillageFolkEntity g : watch) if (!ring.contains(g) && !g.holdingAPost()) sb.append(" | not up yet: ").append(g.debugLine());
                }
                Kit.log(sb.toString());
            }
            switch (phase[0]) {
                case 0 -> {
                    // Gathered: every folk in the crowd, every guard of the ring in its place, the two over on the wall.
                    boolean folkIn = true;
                    for (VillageFolkEntity f : folk) if (flatDist(f, at) > size[0] + 1.5) folkIn = false;
                    List<VillageFolkEntity> ring = Muster.ringForTests(level, v);
                    int wants = Math.min(watch.size(), (int) size[2]);
                    boolean ringed = ring.size() == wants;
                    // Each guard of the ring in its place: on the ring, and stood there (not walking round it to its mark).
                    for (VillageFolkEntity g : ring) if (Math.abs(flatDist(g, at) - size[1]) > 1.6 || !Muster.onMarkForTests(level, v, g)) ringed = false;
                    int up = 0;
                    for (VillageFolkEntity g : watch) if (!ring.contains(g) && g.holdingAPost()) up++;
                    if (folkIn && ringed && up >= watch.size() - wants) {
                        Kit.log("dw04 gathered at tick " + t + ": the child " + String.format("%.1f", flatDist(child, at))
                            + " from the middle, " + up + " guards up on the wall");
                        helper.assertTrue(flatDist(child, at) <= 1.8, "the child in the middle: " + flatDist(child, at));
                        // Evenly round: no two of the ring within a quarter of an even share of each other.
                        List<Double> angles = new ArrayList<>();
                        for (VillageFolkEntity g : ring) angles.add(Math.atan2(g.getZ() - at.getZ() - 0.5, g.getX() - at.getX() - 0.5));
                        angles.sort(Double::compare);
                        double least = Double.MAX_VALUE;
                        for (int i = 0; i < angles.size(); i++) {
                            double d = (i + 1 < angles.size() ? angles.get(i + 1) : angles.get(0) + 2 * Math.PI) - angles.get(i);
                            least = Math.min(least, d);
                        }
                        helper.assertTrue(least > 2 * Math.PI / ring.size() * 0.5, "the ring spaced evenly: least gap " + least);
                        for (VillageFolkEntity f : folk) health.put(f.getUUID(), f.getHealth());
                        // Two zombies come at the square from the east.
                        for (int i = 0; i < 2; i++) {
                            Mob m = EntityType.ZOMBIE.create(level);
                            BlockPos zat = Kit.surface(level, at.getX() + 12, at.getZ() - 2 + 4 * i);
                            m.moveTo(zat.getX() + 0.5, zat.getY(), zat.getZ() + 0.5, 90.0F, 0.0F);
                            m.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
                            m.setPersistenceRequired();
                            level.addFreshEntity(m);
                            m.setTarget(child);
                            zombies.add(m);
                        }
                        phase[0] = 1;
                        since[0] = t;
                    }
                    if (t > 1400) helper.fail("not gathered by tick 1400: folk in " + folkIn + ", ringed " + ringed + ", up " + up);
                }
                case 1 -> {
                    boolean dead = true;
                    for (Mob m : zombies) if (m.isAlive()) dead = false;
                    if (dead) {
                        for (VillageFolkEntity f : folk) {
                            helper.assertTrue(f.isAlive() && f.getHealth() >= Math.min(health.get(f.getUUID()), f.getMaxHealth()) - 0.01F,   // (a frail one has eight hearts)
                                "nobody of the town hurt: " + f.displayNameCap() + " " + f.getHealth());
                        }
                        Kit.log("dw04 the zombies down at tick " + t + " (" + (t - since[0]) + " ticks)");
                        phase[0] = 2;
                        since[0] = t;
                    } else if (t - since[0] > 600) helper.fail("the zombies still up after 600 ticks");
                }
                case 2 -> {
                    // Back to their places, and the ring holds till the bell stops.
                    if (t - since[0] == 160) {
                        int placed = 0;
                        for (VillageFolkEntity g : Muster.ringForTests(level, v)) if (Math.abs(flatDist(g, at) - size[1]) <= 2.0) placed++;
                        helper.assertTrue(placed >= 6, "the ring back in its places: " + placed);
                    }
                    if (!Raids.underAlarm(village)) {
                        Kit.log("dw04 the all-clear at tick " + t);
                        phase[0] = 3;
                        since[0] = t;
                    } else if (t > 3200) helper.fail("the bell still ringing at tick 3200");
                }
                case 3 -> {
                    if (t - since[0] >= 200) {
                        int away = 0;
                        for (VillageFolkEntity f : folk) if (f.isBaby() || f.onShift() || flatDist(f, at) > size[0] + 2) away++;
                        boolean told = false;
                        for (Villages.News n : Villages.news(village)) if (n.text().contains("gathered on the square")) told = true;
                        Kit.log("dw04 after the all-clear: " + away + " of " + folk.size() + " back to it; told " + told);
                        helper.assertTrue(away == folk.size(), "everybody back to what it was doing: " + away + " of " + folk.size());
                        helper.assertTrue(told, "the muster in the town's history");
                        Muster.forTests(null);
                        helper.succeed();
                    }
                }
                default -> { }
            }
        });
    }
    // ------------------------------------------------------------------ dw05: a full ring

    /** The world's own ground (or a field's earth): where a walk down a column of the wall ends. */
    private static boolean earth(BlockState b) {
        return b.is(BlockTags.DIRT) || b.is(Blocks.GRASS_BLOCK) || b.is(BlockTags.BASE_STONE_OVERWORLD) || b.is(Blocks.FARMLAND)
            || b.is(BlockTags.SAND) || b.is(Blocks.GRAVEL) || b.is(Blocks.DIRT_PATH);
    }

    /**
     * Walk the whole ring as the wall runs (CastleWall.ringForTests: every column of each side, its corner towers, and
     * round every jog), from the walkway down to the ground: at every level something stands across it (stone, a door,
     * a grate). Returns the gaps, as "dx,dz,dy" of the first cell across (empty: closed).
     */
    private static List<String> gaps(ServerLevel level, UUID village, BlockPos heart, WallPlan.Sides s) {
        List<String> out = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        List<int[]> ring = CastleWall.ringForTests(village);
        if (ring.isEmpty()) out.add("no ring");
        for (int[] e : ring) {
            int top = e[6];
            for (int y = top - 1; y > top - 64; y--) {
                boolean barrier = false, ground = true;
                for (int u = 0; u < WallPlan.THICK; u++) {
                    p.set(e[2 * u], y, e[2 * u + 1]);
                    BlockState b = level.getBlockState(p);
                    if (!b.getCollisionShape(level, p).isEmpty()) barrier = true;
                    if (!earth(b)) ground = false;
                }
                if (ground) break;
                if (!barrier) out.add((e[0] - heart.getX()) + "," + (e[1] - heart.getZ()) + "," + (y - heart.getY()));
            }
        }
        return out;
    }

    /**
     * A Stone Age town whose wall's line crosses a river, a field of wheat, a pen and a lamp post (neither the town's), a
     * paved cross street, a worn path and a ravine. The wall is one closed ring: walked column by column all round, from
     * its walkway to the ground, something stands across it at every level; its only ways through are its four gates
     * and the postern, and at night every one of their doors is shut. Over the river piers and grated arches (the water
     * still under them); the wheat harvested off the line, the field beyond it as it was; the pen and the lamp post
     * left as they were, the wall gone out round them; the ravine built down into. Every building inside. Each gate has the town's name over its arch and a
     * lantern either side; a wagon's wheels find its passage's floor; roads out leave by the gates; a guard of the watch
     * goes to keep a gate. Into the Iron Age, a portcullis over each gate: dropped at the bell, raised at the all-clear.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "dw05_full_ring")
    public static void dw05_full_ring(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1748000;
        ground(level, x, Z, 96);
        BlockPos heart = flat(level, x, Z, 84);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 6000L);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(a != null, "a town");
        UUID village = a.ownerId();
        Villages.Village v = Villages.get(village);
        Villages.ageForTests(village, Villages.Age.STONE);
        CastleWall.standDownForTests(false);
        CastleWall.readyForTests(true);
        built(village, heart, firstBlock());
        int y0 = heart.getY();
        // A river across the east line (three deep), a field of wheat across the west, a pen across the south.
        for (int dx = 30; dx <= 60; dx++) {
            for (int dz = 17; dz <= 21; dz++) {
                level.setBlock(heart.offset(dx, -4, dz), Blocks.DIRT.defaultBlockState(), 2 | 16);
                for (int dy = -3; dy <= -1; dy++) level.setBlock(heart.offset(dx, dy, dz), Blocks.WATER.defaultBlockState(), 2 | 16);
            }
        }
        for (int dx = -47; dx <= -38; dx++) {
            for (int dz = 18; dz <= 21; dz++) {
                level.setBlock(heart.offset(dx, -1, dz), Blocks.FARMLAND.defaultBlockState(), 2 | 16);
                level.setBlock(heart.offset(dx, 0, dz), Blocks.WHEAT.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.CropBlock.AGE, 7), 2 | 16);
            }
        }
        for (int dx = -18; dx <= -14; dx++) {
            for (int dz = 38; dz <= 48; dz++) {
                if (dx == -18 || dx == -14 || dz == 38 || dz == 48) level.setBlock(heart.offset(dx, 0, dz), Blocks.OAK_FENCE.defaultBlockState(), 3);
            }
        }
        // A paved cross street out north (a postern); a worn path out west (not a street of the plan: walled across).
        for (int sx = 14; sx <= 16; sx++) {
            for (int sz = -30; sz >= -60; sz--) level.setBlock(heart.offset(sx, -1, sz), Blocks.COBBLESTONE.defaultBlockState(), 3);
        }
        for (int dx = -30; dx >= -60; dx--) {
            for (int dz = -19; dz <= -18; dz++) level.setBlock(heart.offset(dx, -1, dz), Blocks.DIRT_PATH.defaultBlockState(), 3);
        }
        // A lamp post on the north line.
        BlockPos post = heart.offset(-15, 0, -43);
        level.setBlock(post, Blocks.OAK_FENCE.defaultBlockState(), 3);
        level.setBlock(post.above(), Blocks.OAK_FENCE.defaultBlockState(), 3);
        level.setBlock(post.above(2), Blocks.LANTERN.defaultBlockState(), 3);
        // A ravine across the south line, as deep as the test world's ground goes (three, on stone).
        for (int dx = 31; dx <= 33; dx++) {
            for (int dz = 36; dz <= 50; dz++) {
                level.setBlock(heart.offset(dx, -4, dz), Blocks.STONE.defaultBlockState(), 2 | 16);
                for (int dy = -3; dy <= -1; dy++) level.setBlock(heart.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 2 | 16);
            }
        }

        WallPlan.Sides s = CastleWall.plannedForTests(level, v);
        helper.assertTrue(WallPlan.first().equals(s), "the first wall: " + s);
        int laid = CastleWall.buildNow(level, v, true);
        int[] counts = CastleWall.countsForTests(village);
        Kit.log("dw05 built " + laid + " blocks: " + counts[0] + " laid, " + counts[2] + " kept of somebody's | "
            + String.join(" | ", CastleWall.lines(level, v)));
        // What each column was taken for.
        helper.assertTrue(CastleWall.kindForTests(village, TownPlan.EAST, 19) == 3, "the river's columns over water: " + CastleWall.kindForTests(village, TownPlan.EAST, 19));
        helper.assertTrue(CastleWall.kindForTests(village, TownPlan.NORTH, 15) == 2, "the street's a postern: " + CastleWall.kindForTests(village, TownPlan.NORTH, 15));

        // The whole ring closed, at night with every gate and postern shut.
        CastleWall.shutForTests(level, village, true);
        List<BlockPos> doors = CastleWall.doorsForTests(village);
        int open = 0;
        for (BlockPos d : doors) {
            BlockState b = level.getBlockState(d);
            if (!(b.getBlock() instanceof DoorBlock) || b.getValue(DoorBlock.OPEN)) open++;
        }
        List<String> gaps = gaps(level, village, heart, s);
        List<int[]> ways = CastleWall.openingsForTests(village);
        int gates = 0, posterns = 0;
        for (int[] w : ways) { if (w[2] == 1) gates++; else posterns++; }
        Kit.log("dw05 the ring at night: " + gaps.size() + " gaps" + (gaps.isEmpty() ? "" : " (" + String.join(" ", gaps.subList(0, Math.min(12, gaps.size()))) + ")")
            + "; " + gates + " gates, " + posterns + " posterns, " + doors.size() + " doors, " + open + " open");
        helper.assertTrue(gaps.isEmpty(), "the ring closed from the walkway to the ground: " + gaps.size() + " gaps, the first "
            + String.join(" ", gaps.subList(0, Math.min(6, gaps.size()))));
        helper.assertTrue(gates == 4 && posterns == 1, "the gates and the postern the only ways through: " + gates + " gates, " + posterns + " posterns");
        helper.assertTrue(open == 0 && doors.size() == 4 * 5 + 3, "every door hung and shut at night: " + open + " open of " + doors.size());
        CastleWall.shutForTests(level, village, false);
        int opened = 0;
        for (BlockPos d : doors) if (level.getBlockState(d).getBlock() instanceof DoorBlock && level.getBlockState(d).getValue(DoorBlock.OPEN)) opened++;
        helper.assertTrue(opened == doors.size(), "the doors open by day: " + opened + " of " + doors.size());

        // The river: piers and arches, a grate under each arch, the water still flowing under it.
        BlockState grate = level.getBlockState(heart.offset(43, -2, 19)), under = level.getBlockState(heart.offset(42, -2, 19));
        BlockState pier = level.getBlockState(heart.offset(43, -2, 20));
        helper.assertTrue(grate.is(Blocks.IRON_BARS), "a grate under the arch: " + grate);
        helper.assertTrue(under.is(Blocks.WATER), "the water under the arch: " + under);
        helper.assertTrue(pier.is(Blocks.COBBLESTONE) || pier.is(Blocks.MOSSY_COBBLESTONE), "a pier in the river: " + pier);
        // The field: the wheat off the line, the rest of the field as it was.
        helper.assertTrue(!level.getBlockState(heart.offset(-43, 0, 19)).is(Blocks.WHEAT) && level.getBlockState(heart.offset(-47, 0, 19)).is(Blocks.WHEAT)
            && level.getBlockState(heart.offset(-38, 0, 19)).is(Blocks.WHEAT), "the wheat harvested off the line only");
        // The pen and the lamp post: not the town's, left as they were, the wall gone out round them.
        for (int dz = 38; dz <= 48; dz++) {
            helper.assertTrue(level.getBlockState(heart.offset(-18, 0, dz)).is(Blocks.OAK_FENCE) && level.getBlockState(heart.offset(-16, 0, dz)).isAir() == (dz != 38 && dz != 48),
                "the pen as it was at " + dz);
        }
        helper.assertTrue(level.getBlockState(post).is(Blocks.OAK_FENCE) && level.getBlockState(post.above(2)).is(Blocks.LANTERN), "the lamp post left be");
        String said = String.join(" ", CastleWall.lines(level, v));
        helper.assertTrue(said.contains("south wall goes out round") && said.contains("north wall goes out round"), "the wall gone round them: " + said);
        // The ravine built down into, the path and the lamp post's place walled across.
        BlockState deep = level.getBlockState(heart.offset(32, -3, 43));
        helper.assertTrue(deep.is(Blocks.COBBLESTONE) || deep.is(Blocks.MOSSY_COBBLESTONE), "the wall down in the ravine: " + deep);
        helper.assertTrue(level.getBlockState(heart.offset(-43, 0, -19)).is(Blocks.COBBLESTONE) || level.getBlockState(heart.offset(-43, 0, -19)).is(Blocks.MOSSY_COBBLESTONE), "the path walled across");
        // Every building inside.
        int[] in = CastleWall.enclosed(village);
        Kit.log("dw05 inside the wall: " + in[0] + " of " + in[1] + " buildings");
        helper.assertTrue(in[1] > 0 && in[0] == in[1], "every building inside: " + in[0] + " of " + in[1]);
        // The south gate's dressing: the town's name over the arch, a lantern hung either side.
        BlockPos sign = heart.offset(0, 2, 45);
        helper.assertTrue(level.getBlockEntity(sign) instanceof net.minecraft.world.level.block.entity.SignBlockEntity sb
            && sb.getFrontText().getMessage(1, false).getString().equals(Villages.name(village)), "the town's name over the gate");
        for (int sx : new int[]{ -2, 2 }) {
            BlockState l = level.getBlockState(heart.offset(sx, 2, 45));
            helper.assertTrue(l.is(Blocks.LANTERN) && l.getValue(net.minecraft.world.level.block.LanternBlock.HANGING), "a lantern hung beside the gate at " + sx + ": " + l);
        }
        // Wagons: through the gate's passage on its floor; the road out leaves by the gate.
        helper.assertTrue(CastleWall.underArch(heart.getX(), heart.getZ() + 43) == y0, "a wagon's wheels on the gate's floor: " + CastleWall.underArch(heart.getX(), heart.getZ() + 43));
        BlockPos out = CastleWall.pastTheGate(v, heart.offset(41, 0, 0));
        helper.assertTrue(out.getX() - heart.getX() == 42 + WallPlan.BAND + 3 && out.getZ() == heart.getZ(), "the road out by the east gate: " + out.subtract(heart).toShortString());

        // The Iron Age: a portcullis over each gate, dropped at the bell and raised at the all-clear.
        Villages.ageForTests(village, Villages.Age.IRON);
        CastleWall.buildNow(level, v, true);
        helper.assertTrue(level.getBlockState(heart.offset(0, 2, 43)).is(Blocks.IRON_BARS), "the portcullis over the south gate, raised");
        Raids.warAlarm(level, v, "a drill", Direction.SOUTH, 400L);
        CastleWall.keep(level, v);
        boolean dropped = level.getBlockState(heart.offset(0, 0, 43)).is(Blocks.IRON_BARS) && level.getBlockState(heart.offset(1, 1, 43)).is(Blocks.IRON_BARS);
        Raids.allClear(level, v);
        CastleWall.keep(level, v);
        boolean raised = level.getBlockState(heart.offset(0, 0, 43)).isAir() && level.getBlockState(heart.offset(0, 2, 43)).is(Blocks.IRON_BARS);
        helper.assertTrue(dropped && raised, "the portcullis dropped at the bell (" + dropped + ") and raised at the all-clear (" + raised + ")");
        helper.assertTrue(gaps(level, village, heart, CastleWall.sides(village)).isEmpty(), "the ring still closed in the Iron Age's stone");

        // A guard of the watch goes to keep a gate.
        VillageFolkEntity g = guard(level, heart.offset(3, 0, 3));
        helper.assertTrue(g != null, "a guard");
        final long[] since = { helper.getTick() };
        helper.onEachTick(() -> {
            if (!g.isAlive()) helper.fail("the guard died");
            CastleWall.warden(g);
            double best = Double.MAX_VALUE;
            for (int[] w : CastleWall.openingsForTests(village)) {
                if (w[2] != 1) continue;
                int[] o = WallPlan.offset(w[0], s.of(w[0]), w[1]);
                best = Math.min(best, Math.sqrt(g.distanceToSqr(heart.getX() + o[0] + 0.5, g.getY(), heart.getZ() + o[1] + 0.5)));
            }
            if (best <= 7.0) {
                Kit.log("dw05 the guard at a gate after " + (helper.getTick() - since[0]) + " ticks");
                WallHeightGameTests.assertCaps(helper, level, village, heart, "dw05");
                CastleWall.standDownForTests(true);
                helper.succeed();
            } else if (helper.getTick() - since[0] > 900) helper.fail("the guard never went to keep a gate: " + String.format("%.1f", best) + " off");
        });
    }
    // ------------------------------------------------------------------ dw06: a player's build on the line

    /**
     * A player's hut (planks, a door, a chest inside) stands on the north line of a town's wall when it is planned; and
     * after it is planned, before it is built, a player sets a log down on the line further along. Not a block of either
     * is changed, no stone is laid in the hut, the wall goes out round both (clear of them by a block), and the ring is
     * still closed all round; /village wall says so.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "dw06_player_build")
    public static void dw06_player_build(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1750000;
        ground(level, x, Z, 96);
        BlockPos heart = flat(level, x, Z, 84);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 6000L);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(a != null, "a town");
        UUID village = a.ownerId();
        Villages.Village v = Villages.get(village);
        Villages.ageForTests(village, Villages.Age.STONE);
        CastleWall.standDownForTests(false);
        CastleWall.readyForTests(true);
        built(village, heart, firstBlock());
        // The player's hut across the north line: planks, a roof, a door on the town's side, a chest inside.
        Map<BlockPos, BlockState> hut = new HashMap<>();
        for (int dx = -18; dx <= -14; dx++) {
            for (int dz = -46; dz <= -40; dz++) {
                boolean wall = dx == -18 || dx == -14 || dz == -46 || dz == -40;
                for (int dy = 0; dy <= 3; dy++) {
                    BlockPos p = heart.offset(dx, dy, dz);
                    level.setBlock(p, wall || dy == 3 ? Blocks.OAK_PLANKS.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2 | 16);
                    if (wall || dy == 3) com.jrpetty.mcassistant.entity.PlayerBlocks.markForTests(level, p, true);
                }
            }
        }
        level.setBlock(heart.offset(-16, 0, -40), Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(heart.offset(-16, 1, -40), Blocks.AIR.defaultBlockState(), 3);
        com.jrpetty.mcassistant.entity.PlayerBlocks.markForTests(level, heart.offset(-16, 0, -40), false);
        com.jrpetty.mcassistant.entity.PlayerBlocks.markForTests(level, heart.offset(-16, 1, -40), false);
        level.setBlock(heart.offset(-16, 0, -44), Blocks.CHEST.defaultBlockState(), 3);
        com.jrpetty.mcassistant.entity.PlayerBlocks.markForTests(level, heart.offset(-16, 0, -44), true);
        for (int dx = -18; dx <= -14; dx++) {
            for (int dz = -46; dz <= -40; dz++) {
                for (int dy = 0; dy <= 3; dy++) hut.put(heart.offset(dx, dy, dz), level.getBlockState(heart.offset(dx, dy, dz)));
            }
        }
        WallPlan.Sides s = CastleWall.plannedForTests(level, v);
        helper.assertTrue(WallPlan.first().equals(s), "the first wall: " + s);
        // After the wall is planned: a player's log on the line, further along.
        BlockPos log = heart.offset(20, 0, -43);
        level.setBlock(log, Blocks.OAK_LOG.defaultBlockState(), 3);
        com.jrpetty.mcassistant.entity.PlayerBlocks.markForTests(level, log, true);
        CastleWall.buildNow(level, v, true);
        String said = String.join(" | ", CastleWall.lines(level, v));
        Kit.log("dw06 " + said);
        // Not a block of the hut changed: its planks, its door's place, its chest, the air in its rooms.
        int changed = 0;
        String first = null;
        for (Map.Entry<BlockPos, BlockState> e : hut.entrySet()) {
            if (!level.getBlockState(e.getKey()).equals(e.getValue())) {
                changed++;
                if (first == null) first = e.getKey().subtract(heart).toShortString() + " " + level.getBlockState(e.getKey());
            }
        }
        helper.assertTrue(changed == 0, "the hut as the player left it: " + changed + " blocks changed, the first " + first);
        helper.assertTrue(level.getBlockState(log).is(Blocks.OAK_LOG), "the player's log left be");
        // Clear of them by a block: nothing of the wall's next to the hut or the log.
        int near = 0;
        for (int dx = -19; dx <= -13; dx++) {
            for (int dz = -47; dz <= -39; dz++) {
                for (int dy = 0; dy <= 4; dy++) {
                    BlockState b = level.getBlockState(heart.offset(dx, dy, dz));
                    if (b.is(Blocks.COBBLESTONE) || b.is(Blocks.MOSSY_COBBLESTONE)) near++;
                }
            }
        }
        helper.assertTrue(near == 0, "no stone of the wall in or against the hut: " + near);
        // The ring closed all round, by going round.
        CastleWall.shutForTests(level, village, true);
        List<String> gaps = gaps(level, village, heart, s);
        Kit.log("dw06 the ring: " + gaps.size() + " gaps" + (gaps.isEmpty() ? "" : " (" + String.join(" ", gaps.subList(0, Math.min(12, gaps.size()))) + ")"));
        helper.assertTrue(gaps.isEmpty(), "the ring closed round the player's builds: " + gaps.size() + " gaps, the first "
            + String.join(" ", gaps.subList(0, Math.min(6, gaps.size()))));
        int posterns = 0;
        for (int[] w : CastleWall.openingsForTests(village)) if (w[2] == 0) posterns++;
        helper.assertTrue(posterns == 0, "no way through but the gates (fitted again over the wall begun): " + posterns + " posterns");
        helper.assertTrue(said.contains("north wall goes out round a player's build (-18 to -14") && said.contains("north wall goes out round a player's build (20 to 20"),
            "the book says it went round both: " + said);
        WallHeightGameTests.assertCaps(helper, level, village, heart, "dw06");
        CastleWall.standDownForTests(true);
        helper.succeed();
    }

    /** How far the river runs past the east wall's line each way in dw07 (its inner face at 42, the towers out to 48). */
    private static final int RIVER_IN = 36, RIVER_OUT = 54;

    /**
     * An avenue that meets the wall over a river (its water a block under the banks, as a river lies): the east gate's
     * passage stands on a causeway level with the banks, not at the water line, and the road goes on out of the gate
     * and in from it across the water to dry ground. Walked across the avenue's width from bank to bank, every column's
     * floor is solid and every step dry.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "dw07_gate_over_water")
    public static void dw07_gate_over_water(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1752000;
        ground(level, x, Z, 96);
        BlockPos heart = flat(level, x, Z, 84);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 6000L);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(a != null, "a town");
        UUID village = a.ownerId();
        Villages.Village v = Villages.get(village);
        Villages.ageForTests(village, Villages.Age.STONE);
        CastleWall.standDownForTests(false);
        CastleWall.readyForTests(true);
        built(village, heart, firstBlock());
        // A river two deep across the east avenue, through the wall's line, its water's top a block under the banks.
        for (int dx = RIVER_IN; dx <= RIVER_OUT; dx++) {
            for (int dz = -16; dz <= 16; dz++) {
                level.setBlock(heart.offset(dx, -1, dz), Blocks.AIR.defaultBlockState(), 2 | 16);
                for (int dy = -3; dy <= -2; dy++) level.setBlock(heart.offset(dx, dy, dz), Blocks.WATER.defaultBlockState(), 2 | 16);
            }
        }
        CastleWall.plannedForTests(level, v);
        CastleWall.buildNow(level, v, true);
        Kit.log("dw07 " + String.join(" | ", CastleWall.lines(level, v)));
        int y0 = heart.getY();
        List<String> wrong = new ArrayList<>();
        for (int dz = -WallPlan.GATE; dz <= WallPlan.GATE; dz++) {
            for (int dx = RIVER_IN - 1; dx <= RIVER_OUT + 1; dx++) {
                BlockPos at = heart.offset(dx, 0, dz);
                BlockState floor = level.getBlockState(at.below());
                boolean solid = floor.isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP) && floor.getFluidState().isEmpty();
                boolean dry = level.getBlockState(at).getFluidState().isEmpty() && level.getBlockState(at.above()).getFluidState().isEmpty();
                if (!solid || !dry) wrong.add(dx + "," + dz + (solid ? "" : " floor " + floor.getBlock()) + (dry ? "" : " wet"));
            }
        }
        BlockPos door = heart.offset(WallPlan.line(0) + WallPlan.THICK - 1, 0, 0);
        Kit.log("dw07 across the avenue at " + y0 + ": " + wrong.size() + " wrong " + wrong.subList(0, Math.min(12, wrong.size()))
            + "; the gate's middle door at the banks' level: " + level.getBlockState(door).getBlock());
        helper.assertTrue(level.getBlockState(door).getBlock() instanceof DoorBlock,
            "the gate's doors hang at the banks' level, not at the water line: " + level.getBlockState(door));
        helper.assertTrue(wrong.isEmpty(), "the passage and the road out of the gate and in from it solid and dry from bank to bank: "
            + wrong.size() + " not, the first " + wrong.subList(0, Math.min(6, wrong.size())));
        // The river still runs either side of the causeway.
        helper.assertTrue(level.getBlockState(heart.offset(RIVER_OUT - 2, -2, 10)).is(Blocks.WATER), "the river still runs beside the road");
        WallHeightGameTests.assertCaps(helper, level, village, heart, "dw07");
        CastleWall.standDownForTests(true);
        helper.succeed();
    }

    // ------------------------------------------------------------------ dw08: the crews at it

    /**
     * [wall456] A city of fifty odd in the last age, its stores full of rough stone and not one cut block of the age's: two crews at the wall at
     * once, each at a section of its own, the stone cut for them as they go, rough cobblestone in the middle of it, and every block paid for.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "dw08_crews")
    public static void dw08_crews(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1752000;
        ground(level, x, Z, 70);
        BlockPos heart = flat(level, x, Z, 60);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 1500L);
        level.updateSkyBrightness();
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(a != null, "a town");
        UUID village = a.ownerId();
        Villages.Village v = Villages.get(village);
        List<VillageFolkEntity> folk = new ArrayList<>();
        folk.add(a);
        for (int i = 1; i < 54; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart.offset(-16 + 4 * (i % 9), 0, 6 + 3 * (i / 9)), 0.0F);
            if (f != null) folk.add(f);
        }
        for (VillageFolkEntity f : folk) f.insertItem(new ItemStack(Items.BREAD, 32));
        Villages.Age[] ages = Villages.Age.values();
        Villages.ageForTests(village, ages[ages.length - 1]);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);      // with its hands, as in the game
        CastleWall.standDownForTests(false);
        CastleWall.readyForTests(true);
        built(village, heart, firstBlock());
        emptyStores(level, village);
        for (int i = 0; i < 3; i++) stores(level, heart, -6 + 2 * i, -6, stacks(Items.COBBLED_DEEPSLATE, 27 * 64));
        stores(level, heart, 0, -6, stacks(Items.COBBLESTONE, 27 * 64));
        CastleWall.plannedForTests(level, v);
        int deep0 = stock(level, village, Items.COBBLED_DEEPSLATE), cobble0 = stock(level, village, Items.COBBLESTONE);
        boolean[] both = { false };
        int[] hands = new int[2], byWall = new int[1];
        helper.onEachTick(() -> {
            int had = stock(level, village, Items.COBBLESTONE);
            CastleWall.keep(level, v);
            byWall[0] += had - stock(level, village, Items.COBBLESTONE);
            VillageFolkEntity one = com.jrpetty.mcassistant.entity.TownJobs.handAt(level, village, "the town wall");
            VillageFolkEntity two = com.jrpetty.mcassistant.entity.TownJobs.handAt(level, village, "the town wall/2");
            if (one != null) hands[0]++;
            if (two != null) hands[1]++;
            if (one != null && two != null && one != two) both[0] = true;
        });
        helper.runAfterDelay(5000, () -> {
            WallPlan.Sides s = CastleWall.sides(village);
            int tiles = count(level, heart, s, st -> st.is(Blocks.DEEPSLATE_TILES) || st.is(Blocks.DEEPSLATE_BRICKS) || st.is(Blocks.POLISHED_DEEPSLATE)
                || st.is(Blocks.CHISELED_DEEPSLATE) || st.is(Blocks.CRACKED_DEEPSLATE_TILES) || st.is(Blocks.DEEPSLATE_TILE_STAIRS) || st.is(Blocks.DEEPSLATE_TILE_SLAB));
            int core = count(level, heart, s, st -> st.is(Blocks.COBBLESTONE));
            int deep = deep0 - stock(level, village, Items.COBBLED_DEEPSLATE), cobble = cobble0 - stock(level, village, Items.COBBLESTONE);
            Kit.log("dw08 the crews: " + folk.size() + " folk, hands seen " + java.util.Arrays.toString(hands) + "; deepslate laid " + tiles + " for " + deep
                + " of the rough, cobblestone laid " + core + " for " + byWall[0] + " (the town took " + cobble + ") | " + String.join(" | ", CastleWall.lines(level, v)));
            CastleWall.standDownForTests(true);
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
            helper.assertTrue(both[0], "two crews out at the wall at once: " + java.util.Arrays.toString(hands));
            helper.assertTrue(tiles >= 200, "the age's own stone cut and laid: " + tiles);
            helper.assertTrue(core <= Math.max(0, byWall[0]), "no cobblestone in it that was not taken for it: " + core + " laid, " + byWall[0] + " taken");
            helper.assertTrue(deep >= tiles, "not a block laid that was not paid for: " + tiles + " laid of " + deep + " taken");
            // And with stone for all of it: the middle of the curtain of cobblestone, its faces of the age's own.
            for (int i = 0; i < 10; i++) stores(level, heart, -10 + 2 * i, -10, stacks(Items.COBBLED_DEEPSLATE, 27 * 64));
            int cobble1 = stock(level, village, Items.COBBLESTONE);
            CastleWall.standDownForTests(false);
            int set = CastleWall.buildNow(level, v, false);
            CastleWall.standDownForTests(true);
            int middle = count(level, heart, s, st -> st.is(Blocks.COBBLESTONE)) - core, paid = cobble1 - stock(level, village, Items.COBBLESTONE);
            Kit.log("dw08 and the rest: " + set + " set, its middle " + middle + " of cobblestone for " + paid + " | " + String.join(" | ", CastleWall.lines(level, v)));
            helper.assertTrue(middle > 100 && middle <= paid, "its middle of cobblestone, out of the stores: " + middle + " laid, " + paid + " taken");
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ dw10: up in rough stone first

    /** [wall457] The age's own stone in the stores and no more of the day's money for it: the wall goes up in the cobblestone they are choked with,
     *  every block of it out of the stores, and what was laid of the better stone is left as it is. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dw10_rough_first")
    public static void dw10_rough_first(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1758000;
        ground(level, x, Z, 70);
        BlockPos heart = flat(level, x, Z, 60);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(a != null, "a town");
        UUID village = a.ownerId();
        Villages.Village v = Villages.get(village);
        Villages.Age[] ages = Villages.Age.values();
        Villages.ageForTests(village, ages[ages.length - 1]);
        CastleWall.standDownForTests(false);
        CastleWall.readyForTests(true);
        built(village, heart, firstBlock());
        emptyStores(level, village);
        for (int i = 0; i < 2; i++) stores(level, heart, -6 + 2 * i, -6, stacks(Items.COBBLED_DEEPSLATE, 27 * 64));
        for (int i = 0; i < 2; i++) stores(level, heart, 2 + 2 * i, -6, stacks(Items.COBBLESTONE, 27 * 64));
        CastleWall.plannedForTests(level, v);
        int cobble0 = stock(level, village, Items.COBBLESTONE), deep0 = stock(level, village, Items.COBBLED_DEEPSLATE);
        int set;
        try {
            CastleWall.tooDearForTests(2);
            set = CastleWall.buildNow(level, v, false);
        } finally {
            CastleWall.tooDearForTests(Integer.MAX_VALUE);
            CastleWall.standDownForTests(true);
        }
        WallPlan.Sides s = CastleWall.sides(village);                       // (its line as it was laid: the building of it may fit it again)
        int rough = count(level, heart, s, st -> st.is(Blocks.COBBLESTONE) || st.is(Blocks.COBBLESTONE_STAIRS) || st.is(Blocks.MOSSY_COBBLESTONE));
        int better = count(level, heart, s, st -> st.is(Blocks.DEEPSLATE_TILES) || st.is(Blocks.CHISELED_DEEPSLATE) || st.is(Blocks.CRACKED_DEEPSLATE_TILES));
        int cobble = cobble0 - stock(level, village, Items.COBBLESTONE), deep = deep0 - stock(level, village, Items.COBBLED_DEEPSLATE);
        Kit.log("dw10 " + set + " set: " + rough + " of rough stone for " + cobble + " cobblestone, " + better + " of the better for " + deep + " | "
            + String.join(" | ", CastleWall.lines(level, v)));
        helper.assertTrue(rough >= 1000, "up in the rough stone: " + rough);
        helper.assertTrue(cobble >= rough - 64, "and paid for: " + rough + " laid, " + cobble + " taken");
        helper.assertTrue(better == 0 && deep == 0, "none of the better stone touched: " + better + ", " + deep);
        helper.succeed();
    }

    // ------------------------------------------------------------------ dw09: drawn closer in

    /**
     * [line456] A wall begun on a line much wider than the town (a lot somebody once meant to build on) and next to nothing of it up: it is drawn
     * in round the town as it stands, and what was up of the old one comes down, its stone into the stores.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "dw09_closer_in")
    public static void dw09_closer_in(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1755000;
        ground(level, x, Z, 110);
        BlockPos heart = flat(level, x, Z, 105);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 6000L);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(a != null, "a town");
        UUID village = a.ownerId();
        Villages.Village v = Villages.get(village);
        Villages.ageForTests(village, Villages.Age.IRON);
        CastleWall.standDownForTests(false);
        CastleWall.readyForTests(true);
        built(village, heart, firstBlock());
        Ledger.note(village, "castle.sides", "42,92,42,42");
        Ledger.note(village, "castle.begun", "1");
        emptyStores(level, village);
        stores(level, heart, -6, -6, stacks(Items.STONE_BRICKS, 27 * 64));
        WallPlan.Sides wide = new WallPlan.Sides(42, 92, 42, 42);
        int set = CastleWall.buildNow(level, v, false);
        int out0 = count(level, heart, wide, st -> st.is(Blocks.STONE_BRICKS));
        WallPlan.Sides s = CastleWall.sides(village);
        Kit.log("dw09 begun: " + set + " set, " + out0 + " up of the wide one; its line now " + s + " | " + String.join(" | ", CastleWall.lines(level, v)));
        helper.assertTrue(set > 400 && out0 > 400, "the wide wall begun: " + set + ", " + out0);
        helper.assertTrue(WallPlan.first().equals(s), "drawn in round the town: " + s);
        helper.assertTrue(CastleWall.onWall(village, heart, heart.offset(93, 0, 0)), "and the old line known, till it is down");
        for (int i = 0; i < 6; i++) stores(level, heart, -4 + 2 * i, -6, stacks(Items.STONE_BRICKS, 27 * 64));
        stores(level, heart, 8, -6);
        stores(level, heart, -6, -10, stacks(Items.SMOOTH_STONE, 27 * 64));
        stores(level, heart, -4, -10);
        CastleWall.buildNow(level, v, false);
        int left = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = 60; dx <= 104; dx++) {
            for (int dz = -60; dz <= 60; dz++) {
                for (int dy = 0; dy <= 16; dy++) if (level.getBlockState(p.set(heart.getX() + dx, heart.getY() + dy, heart.getZ() + dz)).is(Blocks.STONE_BRICKS)) left++;
            }
        }
        Kit.log("dw09 and after: " + left + " left of the old east line | " + String.join(" | ", CastleWall.lines(level, v)));
        helper.assertTrue(count(level, heart, s, st -> st.is(Blocks.STONE_BRICKS)) > 2000, "the closer wall up");
        helper.assertTrue(left == 0, "the old line down: " + left);
        helper.assertTrue(CastleWall.oldLine(village) == null, "and forgotten");
        CastleWall.standDownForTests(true);
        helper.succeed();
    }

    // ------------------------------------------------------------------ dw11: the next town's ground

    /**
     * [next458] Two towns a couple of hundred blocks apart, the bigger one's wall begun on a line through the other's square: a wall that stands is
     * left as it is, one still going up comes in clear of the other town, and the smaller draws its own clear of the bigger one's.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dw11_next_town")
    public static void dw11_next_town(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1761000;
        ground(level, x, Z, 60);
        ground(level, x + 100, Z - 190, 60);
        BlockPos heart = flat(level, x, Z, 50), there = flat(level, x + 100, Z - 190, 50);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 6000L);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F), b = VillageFolkSpawnerBlock.raise(level, there, 0.0F);
        helper.assertTrue(a != null && b != null && !a.ownerId().equals(b.ownerId()), "two towns");
        UUID big = a.ownerId(), small = b.ownerId();
        Villages.ageForTests(big, Villages.Age.IRON);
        Villages.ageForTests(small, Villages.Age.IRON);
        try {
            CastleWall.standDownForTests(false);
            CastleWall.readyForTests(true);
            built(big, heart, firstBlock());
            for (int i = 0; i < 6; i++) Ledger.built(big, "house", heart.offset(-25 + 10 * i, 0, 20), net.minecraft.core.Direction.NORTH);
            Ledger.note(big, "castle.sides", "167,92,42,42");
            Ledger.note(big, "castle.begun", "1");
            Ledger.note(small, "castle.sides", "42,42,192,42");
            built(small, there, firstBlock());
            for (int i = 0; i < 2; i++) Ledger.built(small, "house", heart.offset(20 + 15 * i, 0, -60), net.minecraft.core.Direction.NORTH);   // in the big one's lap
            Ledger.note(small, "castle.begun", "1");
            Ledger.note(big, "castle.closed", "1");
            CastleWall.plannedForTests(level, Villages.get(big));
            WallPlan.Sides stood = CastleWall.sides(big);
            Ledger.forget(big, "castle.closed");
            CastleWall.plannedForTests(level, Villages.get(big));
            CastleWall.plannedForTests(level, Villages.get(small));
            WallPlan.Sides one = CastleWall.sides(big), two = CastleWall.sides(small);
            Kit.log("dw11 stood " + stood + "; going up " + one + "; the smaller town's " + two);
            helper.assertTrue(stood.equals(new WallPlan.Sides(167, 92, 42, 42)), "a wall that stands is left: " + stood);
            helper.assertTrue(one.equals(new WallPlan.Sides(117, 92, 42, 42)), "its north side in, clear of the other town: " + one);
            int dx = there.getX() - heart.getX(), dz = there.getZ() - heart.getZ();
            int[] theirs = { dx + (two.e() - two.w()) / 2, dz + (two.s() - two.n()) / 2, (two.e() + two.w()) / 2 + WallPlan.BAND, (two.s() + two.n()) / 2 + WallPlan.BAND };
            helper.assertTrue(!WallPlan.meets(one, theirs), "the two walls clear of each other: " + one + ", " + two);
            helper.assertTrue(two.s() == 42, "the smaller one's south side in: " + two);
            // [walls463] A house of the smaller one's on the bigger one's line: the wall is laid round it, and no lot of the smaller one's is taken there.
            BlockPos on = heart.offset(30, 0, -95);
            Ledger.built(small, "house", on, net.minecraft.core.Direction.NORTH);
            boolean in = com.jrpetty.mcassistant.entity.TownBlocks.allows(level, Villages.get(big), on.above(), com.jrpetty.mcassistant.entity.TownBlocks.Why.WALL);
            boolean by = com.jrpetty.mcassistant.entity.TownBlocks.allows(level, Villages.get(big), on.offset(20, 1, 0), com.jrpetty.mcassistant.entity.TownBlocks.Why.WALL);
            boolean taken = CastleWall.nextDoorsForTests(small, on.getX() - there.getX(), on.getZ() - there.getZ(), 5, 5), free = !CastleWall.nextDoorsForTests(small, 20, -24, 5, 5);
            Kit.log("dw11 the bigger one's wall laid in the other's house " + in + ", twenty blocks along " + by + "; a lot on its line " + taken + ", one at home " + free);
            helper.assertTrue(!in && by, "the wall goes round the next town's house: in it " + in + ", beside it " + by);
            helper.assertTrue(taken && free, "the smaller town's lots keep off the wall: " + taken + ", and there are others: " + free);
        } finally {
            CastleWall.standDownForTests(true);
        }
        helper.succeed();
    }

    /**
     * [next467] A house of the smaller town's put up on the roof of one of the bigger one's. No lot of the smaller one's is taken by the other's
     * house any more; the one on the roof gives way, its household in another house of the town's first, and it comes down by hand with
     * not a block of the house below.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dw15_not_on_their_roof")
    public static void dw15_not_on_their_roof(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1784000;
        ground(level, x, Z, 60);
        ground(level, x + 100, Z - 190, 60);
        ground(level, x + 50, Z - 95, 40);
        BlockPos heart = flat(level, x, Z, 50), there = flat(level, x + 100, Z - 190, 50), under = flat(level, x + 50, Z - 95, 24);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 4000L);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F), b = VillageFolkSpawnerBlock.raise(level, there, 0.0F);
        helper.assertTrue(a != null && b != null && !a.ownerId().equals(b.ownerId()), "two towns");
        UUID big = a.ownerId(), small = b.ownerId();
        net.minecraft.core.Direction north = net.minecraft.core.Direction.NORTH;
        java.util.function.Function<BlockPos, Integer> raised = at -> com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", at, north, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        BlockPos over = under.offset(2, 7, 1), other = there.offset(-24, 0, 24);
        raised.apply(under);
        Ledger.built(big, "house", under, north);
        raised.apply(over);
        Ledger.built(small, "house", over, north);
        raised.apply(other);
        Ledger.built(small, "house", other, north);
        int bared = 0;                                                          // the only empty house: waiting for its beds
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("house", other, north, 13)) {
            if (!level.getBlockState(p.pos()).is(net.minecraft.tags.BlockTags.BEDS)) continue;
            level.setBlock(p.pos(), Blocks.AIR.defaultBlockState(), 2);
            bared++;
        }
        com.jrpetty.mcassistant.entity.Homes.enrolForTests(small);
        com.jrpetty.mcassistant.entity.Homes.liveForTests(small, over, java.util.List.of(b), com.jrpetty.mcassistant.entity.Homes.Tenure.RENTED, null, "");
        int[] on = com.jrpetty.mcassistant.entity.Footways.footprint("house", under.offset(5, 0, 5), north, true);
        int[] clear = com.jrpetty.mcassistant.entity.Footways.footprint("house", under.offset(-24, 0, 0), north, true);
        boolean taken = com.jrpetty.mcassistant.entity.NextTown.builtForTests(small, on), free = !com.jrpetty.mcassistant.entity.NextTown.builtForTests(small, clear);
        BlockPos theirs = com.jrpetty.mcassistant.entity.NextTown.inTheirsForTests(small), ours = com.jrpetty.mcassistant.entity.NextTown.inTheirsForTests(big);
        int whole = ofHouse(level, under);
        com.jrpetty.mcassistant.entity.NextTown.lookForTests(level, small);
        BlockPos moved = com.jrpetty.mcassistant.entity.Homes.homeOf(b);
        boolean still = Ledger.buildings(small).stream().anyMatch(h -> h.anchor().equals(over));
        // [next468] Empty, with its beds in it, and to be taken down: no house for the next household on the list.
        BlockPos letAgain = com.jrpetty.mcassistant.entity.Homes.vacancyForTests(level, small, java.util.List.of(b));
        com.jrpetty.mcassistant.entity.NextTown.lookForTests(level, small);
        boolean gone = Ledger.buildings(small).stream().noneMatch(h -> h.anchor().equals(over));
        com.jrpetty.mcassistant.entity.NextTown.lookForTests(level, big);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        int down = 0;
        for (int i = 0; i < 40 && !com.jrpetty.mcassistant.entity.Restore.scaffolds(small).isEmpty(); i++) {
            down += com.jrpetty.mcassistant.entity.Restore.clearForTests(level, Villages.get(small), 64);
        }
        java.util.Set<BlockPos> below = new java.util.HashSet<>();
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("house", under, north, 13)) below.add(p.pos());
        int left = 0;
        for (BlockPos p : BlockPos.betweenClosed(over.offset(-8, 0, -8), over.offset(8, 16, 8))) if (!level.getBlockState(p).isAir() && !below.contains(p)) {
            left++;
            Kit.log("[VT] dw15 left: " + level.getBlockState(p).getBlock() + " at " + p.subtract(over).toShortString() + " from its middle");
        }
        com.jrpetty.mcassistant.entity.Homes.tickForTests(level, Villages.get(small));
        boolean waits = com.jrpetty.mcassistant.entity.Homes.waitsForABedForTests(small, other);
        Villages.forgetStock();
        int had0 = com.jrpetty.mcassistant.entity.Market.stock(level, small, i -> i.is(net.minecraft.tags.ItemTags.BEDS));
        boolean made = com.jrpetty.mcassistant.entity.Grow.furnish(level, Villages.get(small));
        Kit.log("[VT] dw15 beds in the stores " + had0 + ", one made up " + made);
        int beds = 0;
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("house", other, north, 13)) {
            if (level.getBlockState(p.pos()).is(net.minecraft.tags.BlockTags.BEDS)) beds++;
        }
        // The only school the bigger one has, through a row of the smaller one's homes: the school, to be built again somewhere else.
        BlockPos desk = under.offset(-4, 0, 24), row = desk.offset(5, 0, 2);
        Ledger.built(big, "school", desk, north);
        Villages.upForTests(big, "school");
        Ledger.built(small, "terrace", row, north);
        BlockPos school = com.jrpetty.mcassistant.entity.NextTown.inTheirsForTests(big), homes = com.jrpetty.mcassistant.entity.NextTown.inTheirsForTests(small);
        boolean had = Villages.hasBuilt(big, "school");
        com.jrpetty.mcassistant.entity.NextTown.lookForTests(level, big);
        boolean wanted = !Villages.hasBuilt(big, "school");
        int after = ofHouse(level, under);
        Kit.log("[VT] dw15 a lot on their house turned down " + taken + ", one beside it free " + free + "; gives way " + theirs + " (the bigger one's: " + ours + "); "
            + b.getName().getString() + " moved to " + moved + " while it stood " + still + "; given up " + gone + ", " + down + " taken down, " + left
            + " left above; the house below " + whole + " blocks, then " + after + "; " + bared + " halves of beds taken out of the empty house, it waits for one " + waits
            + ", then " + beds + " in it; the school at " + school + " gives way (the row of homes: " + homes + "), had one " + had + ", wants one " + wanted);
        helper.assertTrue(taken && free, "their house is no lot of ours: " + taken + ", and there are others: " + free);
        helper.assertTrue(over.equals(theirs) && ours == null, "the one on the roof gives way, not the other: " + theirs + ", " + ours);
        helper.assertTrue(other.equals(moved) && still, "its household in the empty house first: " + moved + ", " + still);
        helper.assertTrue(letAgain == null, "and nobody else is let into it meanwhile: " + letAgain);
        helper.assertTrue(gone, "and then it is given up");
        helper.assertTrue(Ledger.buildings(big).stream().anyMatch(h -> h.anchor().equals(under)), "the house below is on its books");
        helper.assertTrue(down > 60 && left == 0, "taken down: " + down + ", left " + left);
        helper.assertTrue(after == whole, "and nothing of the house below: " + whole + ", then " + after);
        helper.assertTrue(bared > 0 && waits && beds > 0, "their bed made up in the new house: " + waits + ", " + beds);
        helper.assertTrue(desk.equals(school) && homes == null && had && wanted, "the school gives way to the homes: " + school + ", " + homes + ", " + had + ", " + wanted);
        helper.succeed();
    }

    /** The bell, with masonry hard by every guard's place on the ring: each stands clear of it, and is not shoved out of the wall and put back in, over and over. */
    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "dw16_clear_of_the_wall")
    public static void dw16_clear_of_the_wall(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Kit.noLeftoverPlayers(level);
        final int x = 1787000;
        ground(level, x, Z, 40);
        BlockPos heart = flat(level, x, Z, 36);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 3000L);
        VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(first != null, "a town");
        UUID village = first.ownerId();
        Villages.Village v = Villages.get(village);
        List<VillageFolkEntity> watch = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            VillageFolkEntity g = guard(level, v.centre().offset(-4 + i * 2, 0, 5));
            helper.assertTrue(g != null, "a guard");
            watch.add(g);
        }
        first.setJob(StationTask.FARM);
        Muster.forTests(true);
        Raids.warAlarm(level, v, "raiders sighted", Direction.EAST, 1400L);
        int walled = 0;
        for (VillageFolkEntity g : watch) {
            BlockPos m = Muster.markForTests(level, v, g);
            double[] at = Muster.pointForTests(level, v, g);
            if (m == null || at == null || !BlockPos.containing(at[0], m.getY(), at[1]).equals(m)) continue;
            double ox = at[0] - m.getX() - 0.5, oz = at[1] - m.getZ() - 0.5;
            if (Math.max(Math.abs(ox), Math.abs(oz)) <= 0.22) continue;
            BlockPos by = Math.abs(ox) >= Math.abs(oz) ? m.offset(ox > 0 ? 1 : -1, 0, 0) : m.offset(0, 0, oz > 0 ? 1 : -1);
            for (int y = 0; y < 3; y++) level.setBlock(by.above(y), Blocks.COBBLESTONE.defaultBlockState(), 2);
            walled++;
        }
        final int by = walled;
        helper.assertTrue(by > 0, "a place by a wall");
        helper.runAfterDelay(900, () -> {
            int on = 0, out = 0, most = 0;
            for (VillageFolkEntity g : watch) {
                if (Muster.onMarkForTests(level, v, g)) on++;
                int n = com.jrpetty.mcassistant.entity.StepOut.timesForTests(g.getUUID());
                out += n;
                most = Math.max(most, n);
            }
            Kit.log("[VT] dw16 " + by + " places by a wall; " + on + " of " + watch.size() + " guards at theirs; set out of a wall " + out + " times, one of them " + most);
            helper.assertTrue(on == watch.size(), "every guard at its place: " + on);
            helper.assertTrue(most <= 1, "and left there: " + most);
            helper.succeed();
        });
    }

    /** The blocks of a house's drawing that stand here, or stand in for one. */
    private static int ofHouse(ServerLevel level, BlockPos at) {
        int n = 0;
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p
                : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("house", at, net.minecraft.core.Direction.NORTH, 13)) {
            BlockState st = level.getBlockState(p.pos());
            if (st.is(net.minecraft.tags.BlockTags.BEDS) && p.pos().getY() > at.getY() + 4) continue;       // (a bed of the house on top, in the cell of a roof tile)
            if (p.part() != com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.CLEAR && !st.isAir()) n++;
        }
        return n;
    }

    /**
     * [held458] A stretch of a line given up, its two ends standing higher than the rest: its hand takes it down one place at a time. (The highest
     * block anywhere on it was next, and the hand ran the length of it, end to end, for a dozen blocks at each.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 5000, batch = "dw12_old_stretch")
    public static void dw12_old_stretch(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1764000;
        ground(level, x, Z, 80);
        BlockPos heart = flat(level, x, Z, 76);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 1500L);
        level.updateSkyBrightness();
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(a != null, "a town");
        UUID village = a.ownerId();
        Villages.Village v = Villages.get(village);
        List<VillageFolkEntity> folk = new ArrayList<>();
        folk.add(a);
        for (int i = 1; i < 30; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart.offset(-16 + 4 * (i % 9), 0, 6 + 3 * (i / 9)), 0.0F);
            if (f != null) folk.add(f);
        }
        for (VillageFolkEntity f : folk) f.insertItem(new ItemStack(Items.BREAD, 32));
        built(village, heart, firstBlock());
        emptyStores(level, village);
        stores(level, heart, 0, -6, stacks(Items.BREAD, 64));
        Ledger.note(village, "castle.sides", "42,42,42,42");
        Ledger.note(village, "castle.old", "~42,42,67,42");
        Ledger.note(village, "castle.begun", "1");
        List<BlockPos> up = new ArrayList<>();
        for (int dx = -40; dx <= 40; dx++) {
            if (Math.abs(dx) <= 8) continue;                                  // (no gatehouse in the middle of it)
            for (int h = 0; h < (Math.abs(dx) >= 34 ? 5 : 3); h++) {
                BlockPos p = new BlockPos(heart.getX() + dx, heart.getY() + h, heart.getZ() + 68);
                level.setBlock(p, Blocks.DEEPSLATE_TILES.defaultBlockState(), 2 | 16);
                up.add(p);
            }
        }
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);       // with its hands, as in the game
        CastleWall.standDownForTests(false);
        CastleWall.readyForTests(true);
        CastleWall.plannedForTests(level, v);
        int[] seen = { up.size(), Integer.MIN_VALUE, 0 };                      // standing; where the last came down; how often it went on far off
        helper.onEachTick(() -> {
            CastleWall.keep(level, v);
            if (level.getGameTime() % 10 != 0) return;
            long sum = 0;
            int n = 0;
            for (java.util.Iterator<BlockPos> it = up.iterator(); it.hasNext(); ) {
                BlockPos p = it.next();
                if (!level.getBlockState(p).isAir()) continue;
                it.remove();
                sum += p.getX();
                n++;
            }
            if (n == 0) return;
            int at = (int) (sum / n);
            if (seen[1] != Integer.MIN_VALUE && Math.abs(at - seen[1]) > 30) seen[2]++;
            seen[1] = at;
        });
        helper.runAfterDelay(4500, () -> {
            Kit.log("dw12 the old stretch: " + seen[0] + " stood, " + up.size() + " left, " + seen[2] + " times on to somewhere far off | "
                + String.join(" | ", CastleWall.lines(level, v)));
            CastleWall.standDownForTests(true);
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
            helper.assertTrue(up.size() * 2 < seen[0], "half of it down in the morning: " + up.size() + " left of " + seen[0]);
            helper.assertTrue(seen[2] <= 2, "one place at a time: " + seen[2] + " times on to the far end");
            helper.succeed();
        });
    }

    /**
     * [lake476] A pier of the wall eighteen blocks out in a lake: its hand works at it from the shore. (It stood there all day, out of reach by a step or
     * two, and was let go at dusk, and the next day another.) And the ferryman at the oars is not called to it at all.
     */
    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "dw19_a_pier_in_the_lake")
    public static void dw19_a_pier_in_the_lake(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1811000;
        ground(level, x, Z, 80);
        BlockPos heart = flat(level, x, Z, 40);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 1500L);
        level.updateSkyBrightness();
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(a != null, "a town");
        UUID village = a.ownerId();
        Villages.Village v = Villages.get(village);
        for (int i = 1; i < 16; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart.offset(-16 + 4 * (i % 9), 0, 6 + 3 * (i / 9)), 0.0F);
            if (f != null) f.insertItem(new ItemStack(Items.BREAD, 32));
        }
        for (int dx = 28; dx <= 70; dx++) for (int dz = -30; dz <= 30; dz++) for (int dy = -1; dy >= -3; dy--) {
            level.setBlock(heart.offset(dx, dy, dz), (dy == -3 ? Blocks.STONE : Blocks.WATER).defaultBlockState(), 2 | 16);
        }
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        BlockPos pier = heart.offset(28 + 17, 0, 0);
        // [foot478] A pier half up already: the foot of it is its own stone, three under, and its hand is called to the top of the water all the same.
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = -3; dy <= 1; dy++) {
            level.setBlock(pier.offset(dx, dy, dz), Blocks.DEEPSLATE_TILES.defaultBlockState(), 2 | 16);
        }
        BlockPos called = com.jrpetty.mcassistant.entity.CastleWall.overTheWaterForTests(level, pier.below(2));
        helper.assertTrue(called.equals(pier), "called to the top of the water: " + called + " for " + pier);
        BlockPos dry = heart.offset(6, -1, 0);
        helper.assertTrue(com.jrpetty.mcassistant.entity.CastleWall.overTheWaterForTests(level, dry).equals(dry), "on dry land, to the spot itself");
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t % 20 != 0 || t < 20) return;
            boolean at = com.jrpetty.mcassistant.entity.TownJobs.atWork(level, v, "the town wall", pier, "building a pier of the wall");
            if (!at) {
                if (t >= 2800) { com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true); helper.fail("nobody at the pier by " + t); }
                return;
            }
            VillageFolkEntity hand = com.jrpetty.mcassistant.entity.TownJobs.handAt(level, village, "the town wall");
            Kit.log("dw19 at the pier by " + t + ": " + (hand == null ? "nobody" : hand.blockPosition().subtract(pier).toShortString() + " from it, wet " + hand.isInWater()));
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
            helper.assertTrue(hand != null && !hand.isInWater(), "on dry land");
            helper.succeed();
        });
    }

    /**
     * [square475] Another town's square is nobody else's ground: no lot there nor facing it, a building set out on it goes to another lot, and one that
     * stands on it is given up and taken down. Its own town's buildings there stay.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dw18_not_on_their_square")
    public static void dw18_not_on_their_square(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1803000;
        ground(level, x, Z, 60);
        ground(level, x + 100, Z - 190, 60);
        ground(level, x + 50, Z - 95, 40);
        BlockPos heart = flat(level, x, Z, 50), there = flat(level, x + 100, Z - 190, 50);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 4000L);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F), b = VillageFolkSpawnerBlock.raise(level, there, 0.0F);
        helper.assertTrue(a != null && b != null && !a.ownerId().equals(b.ownerId()), "two towns");
        UUID big = a.ownerId(), small = b.ownerId();
        net.minecraft.core.Direction north = net.minecraft.core.Direction.NORTH;
        BlockPos on = there.offset(-9, 0, 7), facing = there.offset(22, 0, 0), out = there.offset(-40, 0, 40), own = heart.offset(9, 0, 8);
        boolean taken = com.jrpetty.mcassistant.entity.NextTown.builtForTests(big, com.jrpetty.mcassistant.entity.Footways.footprint("house", on, north, true));
        boolean fronts = com.jrpetty.mcassistant.entity.NextTown.builtForTests(big, com.jrpetty.mcassistant.entity.Footways.footprint("house", facing, north, true));
        boolean free = !com.jrpetty.mcassistant.entity.NextTown.builtForTests(big, com.jrpetty.mcassistant.entity.Footways.footprint("house", out, north, true));
        // One set out there before this was asked: another lot for it.
        Villages.holdPrivateSite(big, "library", new Villages.Site(there.offset(8, 0, -7), north, 0));
        Villages.Site site = Villages.siteFor(level, big, "library");
        boolean moved = site == null || !com.jrpetty.mcassistant.entity.NextTown.builtForTests(big, com.jrpetty.mcassistant.entity.Footways.footprint("library", site.anchor(), site.facing(), false));
        // One that stands there.
        java.util.Set<BlockPos> theirOwn = new java.util.HashSet<>();                 // (their notice board, their camp)
        for (BlockPos p : BlockPos.betweenClosed(on.offset(-8, 0, -8), on.offset(8, 14, 8))) if (!level.getBlockState(p).isAir()) theirOwn.add(p.immutable());
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", on, north, 13, com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        Ledger.built(big, "house", on, north);
        Ledger.built(big, "school", own, north);
        com.jrpetty.mcassistant.entity.Homes.enrolForTests(big);
        BlockPos gives = com.jrpetty.mcassistant.entity.NextTown.inTheirsForTests(big), others = com.jrpetty.mcassistant.entity.NextTown.inTheirsForTests(small);
        com.jrpetty.mcassistant.entity.NextTown.lookForTests(level, big);
        boolean gone = Ledger.buildings(big).stream().noneMatch(h -> h.anchor().equals(on));
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        int down = 0;
        for (int i = 0; i < 40 && !com.jrpetty.mcassistant.entity.Restore.scaffolds(big).isEmpty(); i++) {
            down += com.jrpetty.mcassistant.entity.Restore.clearForTests(level, Villages.get(big), 64);
        }
        int left = 0;
        java.util.Map<String, Integer> what = new java.util.TreeMap<>();
        for (BlockPos p : BlockPos.betweenClosed(on.offset(-8, 0, -8), on.offset(8, 14, 8))) if (!level.getBlockState(p).isAir() && !theirOwn.contains(p)) {
            left++;
            what.merge(level.getBlockState(p).getBlock().toString() + " " + (p.getY() - on.getY()), 1, Integer::sum);
        }
        Kit.log("[VT] dw18 over its floor still: " + what);
        BlockPos still = com.jrpetty.mcassistant.entity.NextTown.inTheirsForTests(big);
        Kit.log("[VT] dw18 a lot on their square turned down " + taken + ", one facing it " + fronts + ", one further out free " + free + "; the library's ground "
            + (site == null ? "none" : site.anchor().subtract(there).toShortString() + " from their heart") + "; gives way " + gives + " (theirs: " + others + "), given up " + gone
            + ", " + down + " taken down, " + left + " left; then " + still);
        helper.assertTrue(taken && fronts && free, "no lot on their square: " + taken + ", " + fronts + ", " + free);
        helper.assertTrue(moved, "another lot for the library: " + site);
        helper.assertTrue(on.equals(gives) && others == null && still == null, "the one on their square gives way, no other: " + gives + ", " + others + ", " + still);
        helper.assertTrue(gone && down > 60 && left == 0, "taken down: " + gone + ", " + down + ", left " + left);
        helper.assertTrue(Ledger.buildings(big).stream().anyMatch(h -> h.anchor().equals(own)), "the town's own by its own square stays");
        // The town's own bank there goes too, and its books with it to the next one it builds.
        BlockPos counter = there.offset(9, 0, -7), anew = heart.offset(-24, 0, 24);
        Ledger.built(big, "bank", counter, north);
        com.jrpetty.mcassistant.entity.Business bank = com.jrpetty.mcassistant.entity.Businesses.openForTests(level, big, com.jrpetty.mcassistant.entity.Business.Type.BANK, counter);
        BlockPos goes = com.jrpetty.mcassistant.entity.NextTown.inTheirsForTests(big);
        Ledger.unbuilt(big, counter, "bank");
        com.jrpetty.mcassistant.entity.Businesses.ensure(level, big);
        BlockPos before = bank.at;
        Ledger.built(big, "bank", anew, north);
        Villages.upForTests(big, "bank");
        com.jrpetty.mcassistant.entity.Businesses.ensure(level, big);
        Kit.log("[VT] dw18 the town's bank on their square gives way " + goes + "; its books at " + before + " while there is none, then at " + bank.at);
        helper.assertTrue(counter.equals(goes), "the town's own bank gives way too: " + goes);
        helper.assertTrue(anew.equals(bank.at), "its books go with it: " + bank.at);
        helper.succeed();
    }

    /**
     * [bend475] What is left of a line long since taken down: where it went round somebody's building, its bend, written nowhere but in how that line was
     * fitted. Its hand finds it and takes it down; a player's own cobblestone on the same ground is left as it was.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "dw17_the_bend_left_standing")
    public static void dw17_the_bend_left_standing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1795000;
        ground(level, x, Z, 80);
        BlockPos heart = flat(level, x, Z, 78);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 1500L);
        level.updateSkyBrightness();
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(a != null, "a town");
        UUID village = a.ownerId();
        Villages.Village v = Villages.get(village);
        List<VillageFolkEntity> folk = new ArrayList<>();
        folk.add(a);
        for (int i = 1; i < 30; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart.offset(-16 + 4 * (i % 9), 0, 6 + 3 * (i / 9)), 0.0F);
            if (f != null) folk.add(f);
        }
        for (VillageFolkEntity f : folk) f.insertItem(new ItemStack(Items.BREAD, 32));
        built(village, heart, firstBlock());
        emptyStores(level, village);
        stores(level, heart, 0, -6, stacks(Items.BREAD, 64));
        Ledger.note(village, "castle.sides", "42,42,42,42");
        Ledger.note(village, "castle.begun", "1");
        Ledger.note(village, "castle.fit4/2/67/-41/41", "-41,64:0:64:64:-2147483648;20:34:5:64:1:24:30:0");      // the south line, once, sixty-seven out
        List<BlockPos> up = new ArrayList<>(), theirs = new ArrayList<>();
        for (int dx = 20; dx <= 34; dx++) for (int dz = 70; dz <= 74; dz++) {
            if (dz < 72 && dx > 22 && dx < 32) continue;                         // (the yard it went round)
            for (int h = 0; h < 2; h++) {
                BlockPos p = heart.offset(dx, h, dz);
                boolean player = dz == 73 && dx >= 26 && dx <= 28;
                level.setBlock(p, (player ? Blocks.COBBLESTONE : Blocks.DEEPSLATE_TILES).defaultBlockState(), 2 | 16);
                if (player) com.jrpetty.mcassistant.entity.PlayerBlocks.markForTests(level, p, true);
                (player ? theirs : up).add(p);
            }
        }
        // [caps479] And the cap of a tower it had, left hanging when what was under it came down.
        for (int dx = 23; dx <= 25; dx++) for (int h = 23; h <= 24; h++) {
            BlockPos p = heart.offset(dx, h, 74);
            level.setBlock(p, Blocks.CHISELED_DEEPSLATE.defaultBlockState(), 2 | 16);
            up.add(p);
        }
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);       // with its hands, as in the game
        CastleWall.standDownForTests(false);
        CastleWall.readyForTests(true);
        CastleWall.plannedForTests(level, v);
        helper.onEachTick(() -> {
            CastleWall.keep(level, v);
            long t = helper.getTick();
            if (t % 20 != 0) return;
            long left = up.stream().filter(p -> !level.getBlockState(p).isAir()).count();
            boolean over = Ledger.note(village, "castle.unbent/2/67/-41/41") != null;
            if (t % 1000 == 0) Kit.log("dw17 by tick " + t + ": " + left + " of " + up.size() + " left" + (over ? ", gone over" : ""));
            if (left > 0 || !over) {
                if (t >= 5900) helper.fail("the bend: " + left + " of " + up.size() + " left, gone over " + over);
                return;
            }
            long kept = theirs.stream().filter(p -> level.getBlockState(p).is(Blocks.COBBLESTONE)).count();
            Kit.log("dw17 down by tick " + t + "; the player's own " + kept + " of " + theirs.size());
            CastleWall.standDownForTests(true);
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
            helper.assertTrue(kept == theirs.size(), "the player's left alone: " + kept + " of " + theirs.size());
            helper.succeed();
        });
    }

    /**
     * [door480] The same bend across the front of a house of the next town's, before its door: that piece of it goes first, and the rest after, the
     * house left as it was built. (The way in before the next town's doors counted as the next town's own, and the wall was left standing in it.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "dw20_before_their_door")
    public static void dw20_before_their_door(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1815000;
        ground(level, x, Z, 90);
        ground(level, x + 100, Z + 165, 60);
        BlockPos heart = flat(level, x, Z, 88), there = flat(level, x + 100, Z + 165, 50);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 1500L);
        level.updateSkyBrightness();
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F), b = VillageFolkSpawnerBlock.raise(level, there, 0.0F);
        helper.assertTrue(a != null && b != null && !a.ownerId().equals(b.ownerId()), "two towns");
        UUID village = a.ownerId(), next = b.ownerId();
        Villages.Village v = Villages.get(village);
        net.minecraft.core.Direction north = net.minecraft.core.Direction.NORTH;
        // Where a house of this kind has its door, by one at home; then one with its door looking onto the old line.
        java.util.function.Function<BlockPos, com.jrpetty.mcassistant.entity.DoorWays.Door> raised = at -> {
            com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", at, north, 13, com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
            Ledger.built(next, "house", at, north);
            for (Ledger.Building h : Ledger.buildings(next)) if (h.anchor().equals(at)) return com.jrpetty.mcassistant.entity.DoorWays.doorsOf(level, h).get(0);
            return null;
        };
        BlockPos home = there.offset(-24, 0, 24);
        com.jrpetty.mcassistant.entity.DoorWays.Door one = raised.apply(home);
        BlockPos step = one.pos().relative(one.out(), 2);
        BlockPos at = home.offset(heart.getX() + 27 - step.getX(), 0, heart.getZ() + 73 - step.getZ());
        com.jrpetty.mcassistant.entity.DoorWays.Door door = raised.apply(at);
        com.jrpetty.mcassistant.entity.TownBlocks.invalidate(next);
        int whole = ofHouse(level, at);
        Ledger.note(village, "castle.sides", "42,42,42,42");
        Ledger.note(village, "castle.begun", "1");
        Ledger.note(village, "castle.fit4/2/67/-41/41", "-41,64:0:64:64:-2147483648;20:34:5:64:1:24:30:0");
        List<BlockPos> up = new ArrayList<>(), before = new ArrayList<>();
        for (int dx = 20; dx <= 34; dx++) for (int dz = 72; dz <= 74; dz++) for (int h = 0; h < 2; h++) {
            BlockPos p = heart.offset(dx, h, dz);
            if (!level.getBlockState(p).isAir()) continue;                       // (the house's own front)
            level.setBlock(p, Blocks.DEEPSLATE_TILES.defaultBlockState(), 2 | 16);
            up.add(p);
            if (p.getX() == door.pos().getX() && p.distManhattan(door.pos()) <= 3) before.add(p);
        }
        boolean shut = !com.jrpetty.mcassistant.entity.DoorWays.walkable(level, door);
        helper.assertTrue(whole > 0 && !before.isEmpty() && shut, "a house of theirs shut in by it: " + whole + " blocks of it, " + before.size() + " before the door, shut " + shut);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        CastleWall.standDownForTests(false);
        CastleWall.readyForTests(true);
        CastleWall.plannedForTests(level, v);
        final long[] open = { -1, -1 };                                          // what was left of the rest when the door came free, and when
        helper.onEachTick(() -> {
            CastleWall.keep(level, v);
            long t = helper.getTick(), left = up.stream().filter(p -> !level.getBlockState(p).isAir()).count();
            if (open[0] < 0 && before.stream().allMatch(p -> level.getBlockState(p).isAir())) { open[0] = left; open[1] = t; }
            if (left > 0) {
                if (t >= 2900) helper.fail("the bend: " + left + " of " + up.size() + " left, free of it at the door at " + open[1]);
                return;
            }
            int now = ofHouse(level, at);
            Kit.log("dw20 free at the door by tick " + open[1] + " with " + open[0] + " of " + up.size() + " left, all down by " + t + "; the house " + now + " of " + whole);
            CastleWall.standDownForTests(true);
            helper.assertTrue(open[0] > 0, "the piece before the door first");
            helper.assertTrue(now == whole, "the house left as it was: " + now + " of " + whole);
            helper.assertTrue(com.jrpetty.mcassistant.entity.DoorWays.walkable(level, door), "and its door free");
            helper.succeed();
        });
    }

    /**
     * [line483] A block of flats going up on ground of its own, just past the town's third ring: a wall drawn round the town goes out round the whole of it,
     * not through its front half. And where the line has been moved over it all the same, a town opened again finds it where it was begun, its walls
     * being its own; one not begun there is let go.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "dw21_round_the_flats")
    public static void dw21_round_the_flats(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1822000;
        ground(level, x, Z, 110);
        BlockPos heart = flat(level, x, Z, 106);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 1500L);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(a != null, "a town");
        UUID village = a.ownerId();
        for (int i = 1; i < 12; i++) VillageFolkSpawnerBlock.raise(level, heart.offset(-16 + 4 * (i % 9), 0, 6 + 3 * (i / 9)), 0.0F);
        built(village, heart, firstBlock());
        com.jrpetty.mcassistant.village.WallPlan.Sides plain = CastleWall.sides(village);
        int[] half = com.jrpetty.mcassistant.entity.goal.BuildGoal.footprint("flats");
        net.minecraft.core.Direction back = net.minecraft.core.Direction.SOUTH;
        // Its front two blocks onto the band of the first line that goes round the rest, its middle well past it.
        int line = plain.s(), dz = line + 7 + half[1] - 2;
        BlockPos at = heart.offset(2, 0, dz);
        Ledger.note(village, "works.begun.flats", at.getX() + "," + at.getY() + "," + at.getZ() + "," + back.get3DDataValue() + ",0");
        com.jrpetty.mcassistant.village.WallPlan.Sides round = CastleWall.sides(village);
        boolean through = com.jrpetty.mcassistant.village.WallPlan.onRing(round, 2, dz, half[0], half[1]);
        Kit.log("dw21 the line " + plain.encode() + ", and with flats (" + half[0] + " by " + half[1] + ") begun " + dz + " to the south " + round.encode());
        helper.assertTrue(com.jrpetty.mcassistant.village.WallPlan.onRing(plain, 2, dz, half[0], half[1]), "the test's flats lie on the line as it was");
        helper.assertTrue(!through, "the wall's line clear of the flats: " + round.encode());
        // The line over it all the same (a world closed on 0.482.0), nothing of it up: let go. Its first courses up: kept.
        Ledger.note(village, "castle.sides", plain.encode());
        CastleWall.standDownForTests(false);
        Villages.Site none = com.jrpetty.mcassistant.entity.WorksBegun.keptForTests(level, village, "flats");
        boolean forgotten = Ledger.note(village, "works.begun.flats") == null;
        Ledger.note(village, "works.begun.flats", at.getX() + "," + at.getY() + "," + at.getZ() + "," + back.get3DDataValue() + ",0");
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement q : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("flats", at, back, 13)) {
            if (q.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.BLOCK && q.pos().getY() <= at.getY() + 2) level.setBlock(q.pos(), Blocks.OAK_PLANKS.defaultBlockState(), 2 | 16);
        }
        Villages.Site kept = com.jrpetty.mcassistant.entity.WorksBegun.keptForTests(level, village, "flats");
        CastleWall.standDownForTests(true);
        Kit.log("dw21 on the line with nothing up: " + none + " (" + (forgotten ? "let go" : "still noted") + "), with its first courses up: " + kept);
        helper.assertTrue(none == null && forgotten, "a plot on the wall's line with nothing on it let go: " + none);
        helper.assertTrue(kept != null && kept.anchor().equals(at), "and one with its walls begun taken up again: " + kept);
        helper.succeed();
    }

    /**
     * [line459] Two saplings planted at the corner of the line, a cocoa pod on a wild trunk and the chest a hand keeps at its plot are nobody's build:
     * the wall is planned straight on through them, and the hand brings its chest along. What somebody did build is still gone round.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "dw13_clear_line")
    public static void dw13_clear_line(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1772000;
        ground(level, x, Z, 80);
        BlockPos heart = flat(level, x, Z, 76);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 1500L);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(a != null, "a town");
        UUID village = a.ownerId();
        Villages.Village v = Villages.get(village);
        for (int i = 1; i < 12; i++) VillageFolkSpawnerBlock.raise(level, heart.offset(-16 + 4 * (i % 9), 0, 6 + 3 * (i / 9)), 0.0F);
        built(village, heart, firstBlock());
        emptyStores(level, village);
        stores(level, heart, 0, -6, stacks(Items.BREAD, 64));
        Ledger.note(village, "castle.sides", "42,42,42,42");
        Ledger.note(village, "castle.begun", "1");
        CastleWall.standDownForTests(false);
        CastleWall.readyForTests(true);
        for (int[] q : new int[][]{ { 45, -45 }, { 43, -43 } }) {
            level.setBlock(heart.offset(q[0], -1, q[1]), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            level.setBlock(heart.offset(q[0], 0, q[1]), Blocks.OAK_SAPLING.defaultBlockState(), 2);
        }
        BlockPos trunk = heart.offset(-44, 0, 20);
        level.setBlock(trunk.below(), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
        for (int h = 0; h < 6; h++) level.setBlock(trunk.above(h), Blocks.JUNGLE_LOG.defaultBlockState(), 2);
        for (BlockPos p : BlockPos.betweenClosed(trunk.offset(-2, 5, -2), trunk.offset(2, 6, 2))) {
            if (level.getBlockState(p).isAir()) level.setBlock(p, Blocks.JUNGLE_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, 2), 2);
        }
        level.setBlock(trunk.offset(0, 2, 1), Blocks.COCOA.defaultBlockState().setValue(net.minecraft.world.level.block.CocoaBlock.FACING, net.minecraft.core.Direction.NORTH), 2);
        BlockPos chest = heart.offset(20, 0, 43);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        com.jrpetty.mcassistant.entity.ZoneChests.mark(level, chest);
        a.chestForTests(chest);
        for (int h = 0; h < 3; h++) level.setBlock(heart.offset(-22, h, 43), Blocks.BRICKS.defaultBlockState(), 2);
        CastleWall.plannedForTests(level, v);
        List<String> round = new ArrayList<>();
        for (String l : CastleWall.lines(level, v)) if (l.contains(" build (")) round.add(l);
        for (int i = 0; i < 40; i++) CastleWall.workForTests(level, v);
        String said = a.debugLine();
        CastleWall.standDownForTests(true);
        Kit.log("dw13 gone round: " + round + " | the chest's owner: " + said);
        helper.assertTrue(round.size() == 1 && round.get(0).startsWith("The south wall"), "only the stranger's bricks gone round: " + round);
        helper.assertTrue(!com.jrpetty.mcassistant.entity.VillageFolkEntity.keepsForTests(a, chest), "its owner is bringing the chest along: " + said);
        helper.succeed();
    }

    /**
     * [ground460] A crew done with its stretch goes on to the one nearest to it, whichever side of the town that is; and ground nobody is near is
     * asked for, and is there a little later without anybody having waited for it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dw14_next_stretch")
    public static void dw14_next_stretch(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1776000;
        ground(level, x, Z, 80);
        BlockPos heart = flat(level, x, Z, 76);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 1500L);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(a != null, "a town");
        UUID village = a.ownerId();
        Villages.Village v = Villages.get(village);
        built(village, heart, firstBlock());
        Ledger.note(village, "castle.sides", "42,42,42,42");
        Ledger.note(village, "castle.begun", "1");
        CastleWall.standDownForTests(false);
        CastleWall.readyForTests(true);
        CastleWall.plannedForTests(level, v);
        StringBuilder said = new StringBuilder();
        boolean near = true;
        for (int[] q : new int[][]{ { 30, -43 }, { 43, 25 }, { -28, 43 }, { -43, -20 } }) {
            BlockPos from = heart.offset(q[0], 0, q[1]), next = CastleWall.nextForTests(level, v, from);
            double off = next == null ? 999 : Math.sqrt(next.distSqr(from));
            said.append(q[0]).append(',').append(q[1]).append(" -> ").append(next == null ? "nowhere" : next.subtract(heart).toShortString()).append("; ");
            if (off > 20) near = false;
        }
        CastleWall.standDownForTests(true);
        BlockPos far = heart.offset(0, 0, 3000);
        boolean before = CastleWall.arrivedForTests(level, far);
        Kit.log("dw14 next: " + said + "far ground there at once: " + before);
        helper.assertTrue(near, "the nearest stretch next: " + said);
        helper.assertTrue(!before, "nobody waited for the far ground");
        helper.succeedWhen(() -> helper.assertTrue(CastleWall.arrivedForTests(level, far), "the far ground came"));
    }

    /**
     * [through485] A chapel set down through the end of a row of homes of the same town: it goes, and the row stands as it was. Two houses side by side on
     * their own lots both stay.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dw22_through")
    public static void dw22_through_our_own(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        final int x = 1842000;
        ground(level, x, Z, 60);
        BlockPos heart = flat(level, x, Z, 50);
        level.setDayTime((level.getDayTime() / 24000L + 1) * 24000L + 4000L);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(a != null, "a town");
        UUID town = a.ownerId();
        net.minecraft.core.Direction north = net.minecraft.core.Direction.NORTH;
        BlockPos homes = heart.offset(-28, 0, 28), chapel = homes.offset(7, 1, 1), one = heart.offset(22, 0, -22), two = one.offset(11, 0, 0);
        java.util.Map<String, BlockPos> put = new java.util.LinkedHashMap<>();
        put.put("house", one);
        put.put("house2", two);
        put.put("chapel", chapel);
        put.put("terrace4", homes);
        for (var e : put.entrySet()) com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, e.getKey(), e.getValue(), north, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        Ledger.built(town, "house", one, north);
        Ledger.built(town, "house2", two, north);
        BlockPos fine = com.jrpetty.mcassistant.entity.NextTown.throughOursForTests(town);
        Ledger.built(town, "terrace4", homes, north);
        Ledger.built(town, "chapel", chapel, north);
        BlockPos goes = com.jrpetty.mcassistant.entity.NextTown.throughOursForTests(town);
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> row = new java.util.HashMap<>();
        java.util.Set<BlockPos> rows = new java.util.HashSet<>();
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("terrace4", homes, north, 13)) {
            rows.add(p.pos());
            if (p.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.BLOCK) row.put(p.pos(), level.getBlockState(p.pos()));
        }
        int before = 0;
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("chapel", chapel, north, 13))
            if (p.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.BLOCK && !rows.contains(p.pos()) && !level.getBlockState(p.pos()).isAir()) before++;
        com.jrpetty.mcassistant.entity.NextTown.lookForTests(level, town);
        boolean off = Ledger.buildings(town).stream().noneMatch(b -> b.structure().equals("chapel"));
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        int down = 0;
        for (int i = 0; i < 80 && !com.jrpetty.mcassistant.entity.Restore.scaffolds(town).isEmpty(); i++) {
            down += com.jrpetty.mcassistant.entity.Restore.clearForTests(level, Villages.get(town), 64);
        }
        int left = 0, lost = 0;
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("chapel", chapel, north, 13))
            if (p.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.BLOCK && p.pos().getY() > chapel.getY() && !rows.contains(p.pos())
                && !level.getBlockState(p.pos()).isAir()) left++;
        for (var e : row.entrySet()) if (!e.getValue().isAir() && level.getBlockState(e.getKey()).isAir()) lost++;
        Kit.log("[VT] dw22 of the houses side by side goes " + fine + "; of the row and the chapel, the one at " + goes + " (chapel " + chapel + "); off the books " + off
            + "; " + before + " blocks of it outside the row, " + down + " taken down, " + left + " left; the row lost " + lost + " of " + row.size());
        helper.assertTrue(fine == null, "two houses on their own lots both stay: " + fine);
        helper.assertTrue(chapel.equals(goes) && off, "the chapel gives way to the row of homes: " + goes);
        helper.assertTrue(before > 100 && left < 12, "and comes down: " + left + " of " + before + " left");
        helper.assertTrue(lost < 12, "and the row keeps its walls: " + lost + " lost");
        helper.succeed();
    }
}
