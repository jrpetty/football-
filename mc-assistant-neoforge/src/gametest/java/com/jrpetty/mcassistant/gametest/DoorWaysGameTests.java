package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.DoorWays;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * A way in at every door (entity/DoorWays): one house whose door opens onto a bank of earth a block
 * high, one whose door opens over a drop of three. On the town's rounds the bank in the doorway is
 * dug out and a step cut up onto it, and the drop gets a doorstep and steps down; the walls, the
 * porch and the town's fields are never touched.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class DoorWaysGameTests {

    private static final String EMPTY = "empty";

    /** A stone-brick box five across, its door in the middle of the south wall; its floor at `floor`. */
    private static BlockPos house(ServerLevel level, BlockPos centre, int floor) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                level.setBlock(new BlockPos(centre.getX() + dx, floor - 1, centre.getZ() + dz), Blocks.STONE_BRICKS.defaultBlockState(), 2);
                for (int h = 0; h <= 3; h++) {
                    boolean wall = Math.abs(dx) == 2 || Math.abs(dz) == 2 || h == 3;
                    level.setBlock(new BlockPos(centre.getX() + dx, floor + h, centre.getZ() + dz),
                        wall ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
        BlockPos door = new BlockPos(centre.getX(), floor, centre.getZ() + 2);
        BlockState d = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
        level.setBlock(door, d.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 2);
        level.setBlock(door.above(), d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
        return door;
    }

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "dw01_door_ways")
    public static void dw01_door_ways(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 540000, z = 60000;
        Kit.hold(level, x, z, 40);
        Kit.prepare(level, x, z, 40);
        BlockPos heart = Kit.surface(level, x, z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        Villages.Village v = Villages.get(f.ownerId());
        // The stores, with earth and stone for the steps.
        BlockPos chest = heart.offset(3, 0, -3);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, chest);
        Container stores = (Container) level.getBlockEntity(chest);
        stores.setItem(0, new ItemStack(Items.COBBLESTONE, 32));
        stores.setItem(1, new ItemStack(Items.DIRT, 32));
        int g = heart.getY();

        // A house sunk a block: the ground in front of its door is a bank a block high.
        BlockPos aCentre = heart.offset(-12, 0, 8);
        BlockPos aDoor = house(level, aCentre, g - 1);
        for (int k = 1; k <= 4; k++) {
            for (int dx = -1; dx <= 1; dx++) level.setBlock(aDoor.offset(dx, 0, k), Blocks.DIRT.defaultBlockState(), 2);
        }
        Ledger.built(v.id(), "house", aCentre.atY(g - 1), Direction.SOUTH);

        // A house on a plinth: a drop of three in front of its door.
        BlockPos bCentre = heart.offset(12, 0, 8);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int h = 0; h < 3; h++)
            level.setBlock(bCentre.offset(dx, h, dz), Blocks.STONE_BRICKS.defaultBlockState(), 2);
        BlockPos bDoor = house(level, bCentre, g + 3);
        Ledger.built(v.id(), "house", bCentre.atY(g + 3), Direction.SOUTH);

        List<DoorWays.Door> aDoors = DoorWays.doorsOf(level, new Ledger.Building("house", aCentre.atY(g - 1), Direction.SOUTH));
        List<DoorWays.Door> bDoors = DoorWays.doorsOf(level, new Ledger.Building("house", bCentre.atY(g + 3), Direction.SOUTH));
        Kit.log("dw01 doors: sunk " + aDoors + ", raised " + bDoors);
        helper.assertTrue(aDoors.size() == 1 && aDoors.get(0).out() == Direction.SOUTH, "the sunk house's door, facing out south: " + aDoors);
        helper.assertTrue(bDoors.size() == 1 && bDoors.get(0).out() == Direction.SOUTH, "the raised house's door, facing out south: " + bDoors);
        helper.assertTrue(!DoorWays.walkable(level, aDoors.get(0)), "the bank across the sunk house's door is in the way");
        helper.assertTrue(!DoorWays.walkable(level, bDoors.get(0)), "the drop before the raised house's door is too far to step");

        // The town's rounds, a few times over.
        for (int i = 0; i < 12; i++) DoorWays.tick(level, v);
        boolean aOk = DoorWays.walkable(level, aDoors.get(0)), bOk = DoorWays.walkable(level, bDoors.get(0));
        Kit.log("dw01 after the rounds: the sunk house's way in walkable " + aOk + " (doorway " + level.getBlockState(aDoor.south()).getBlock()
            + "/" + level.getBlockState(aDoor.south().above()).getBlock() + "), the raised house's " + bOk + " (doorstep under "
            + level.getBlockState(bDoor.south().below()).getBlock() + ")");
        helper.assertTrue(aOk, "the bank dug out of the sunk house's doorway and a step cut up onto it");
        helper.assertTrue(level.getBlockState(aDoor.south()).isAir() && level.getBlockState(aDoor.south().above()).isAir(),
            "the doorway of the sunk house is clear");
        helper.assertTrue(bOk, "the raised house has a doorstep and steps down to the ground");
        helper.assertTrue(!level.getBlockState(bDoor.south().below()).isAir(), "a doorstep laid level with the raised house's door");
        helper.assertTrue(level.getBlockState(aCentre.offset(2, 0, 0).atY(g)).is(Blocks.STONE_BRICKS)
            && level.getBlockState(bCentre.offset(-2, 0, 0).atY(g + 4)).is(Blocks.STONE_BRICKS), "the walls are untouched");
        helper.succeed();
    }

    /** [wet478] A field's water hole on the doorstep of one house among several: filled on the doors' own round, and a pond at another's left. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "dw01c_a_hole_at_the_door")
    public static void dw01c_a_hole_at_the_door(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 556000, z = 60000;
        Kit.hold(level, x, z, 48);
        Kit.prepare(level, x, z, 48);
        BlockPos heart = Kit.surface(level, x, z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        Villages.Village v = Villages.get(f.ownerId());
        BlockPos chest = heart.offset(3, 0, -3);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, chest);
        ((Container) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIRT, 32));
        int g = heart.getY();
        BlockPos[] doors = new BlockPos[3];
        for (int i = 0; i < 3; i++) {
            BlockPos at = heart.offset(-22 + 22 * i, 0, 14);
            doors[i] = house(level, at, g);
            Ledger.built(v.id(), "house", at.atY(g), Direction.SOUTH);
        }
        BlockPos hole = doors[2].south(1).below(), pond = doors[1].south(2).below();
        level.setBlock(hole, Blocks.WATER.defaultBlockState(), 2 | 16);
        level.setBlock(hole.south(), Blocks.FARMLAND.defaultBlockState(), 2 | 16);
        for (int dx = 0; dx < 3; dx++) level.setBlock(pond.offset(dx, 0, 0), Blocks.WATER.defaultBlockState(), 2 | 16);
        // And an old bit of street stood three high before the first one's door.
        for (int dy = 0; dy < 3; dy++) level.setBlock(doors[0].south(2).above(dy), (dy == 2 ? Blocks.DIRT_PATH : Blocks.DIRT).defaultBlockState(), 2 | 16);
        for (int dx = -1; dx <= 1; dx += 2) for (int dy = 0; dy < 3; dy++) level.setBlock(doors[0].south(1).east(dx).above(dy), Blocks.STONE_BRICKS.defaultBlockState(), 2 | 16);
        DoorWays.Door shut = DoorWays.doorsOf(level, new Ledger.Building("house", heart.offset(-22, 0, 14).atY(g), Direction.SOUTH)).get(0);
        boolean before = DoorWays.walkable(level, shut);
        DoorWays.openUpForTests(level, v, 12);
        helper.assertTrue(!before && DoorWays.walkable(level, shut), "the way in cut through it: open before " + before + ", after " + DoorWays.walkable(level, shut));
        Kit.log("dw01c the hole: " + level.getBlockState(hole) + ", the pond " + level.getBlockState(pond));
        helper.assertTrue(level.getBlockState(hole).is(Blocks.DIRT), "the hole at the door filled");
        helper.assertTrue(level.getBlockState(pond).is(Blocks.WATER), "the pond left");
        helper.succeed();
    }

    /** [shut478] Water running down a slope to a door out of a field's hole with a side gone: stopped where it leaves the hole, the field keeping its water. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dw01d_a_stream_at_the_door")
    public static void dw01d_a_stream_at_the_door(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 564000, z = 60000;
        Kit.hold(level, x, z, 48);
        Kit.prepare(level, x, z, 48);
        BlockPos heart = Kit.surface(level, x, z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        Villages.Village v = Villages.get(f.ownerId());
        BlockPos chest = heart.offset(3, 0, -3);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, chest);
        ((Container) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIRT, 32));
        int g = heart.getY();
        BlockPos at = heart.offset(0, 0, 14), door = house(level, at, g);
        Ledger.built(v.id(), "house", at.atY(g), Direction.SOUTH);
        // A field one block up from the third step out, its water five steps from the door, nothing on the near side of it.
        for (int dx = -3; dx <= 3; dx++) for (int k = 3; k <= 8; k++) level.setBlock(door.south(k).east(dx), (k > 4 ? Blocks.FARMLAND : Blocks.DIRT).defaultBlockState(), 2 | 16);
        BlockPos well = door.south(5), gap = door.south(4);
        level.setBlock(gap, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(door.south(3), Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(well, Blocks.WATER.defaultBlockState(), 3);
        helper.runAtTickTime(80, () -> {
            boolean wet = !level.getFluidState(door.south(1)).isEmpty();
            DoorWays.openUpForTests(level, v, 6);
            Kit.log("dw01d the stream at the door before: " + wet + "; the gap now " + level.getBlockState(gap) + ", the field's water " + level.getBlockState(well));
            helper.assertTrue(wet, "it ran to the door");
            helper.assertTrue(level.getBlockState(gap).is(Blocks.DIRT), "stopped where it left the hole");
            helper.assertTrue(level.getFluidState(well).isSource(), "the field's water left it");
        });
        helper.runAtTickTime(260, () -> {
            helper.assertTrue(level.getFluidState(door.south(1)).isEmpty(), "dry at the door");
            helper.succeed();
        });
    }

    /**
     * [doors474] A house set down inside a hill, a level porch dug out before its door with a bank three high all round it: steps are cut up out of
     * it. One with a yard walled in by its builder is left as it is.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "dw01b_out_of_a_pit")
    public static void dw01b_out_of_a_pit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 548000, z = 60000;
        Kit.hold(level, x, z, 48);
        Kit.prepare(level, x, z, 48);
        BlockPos heart = Kit.surface(level, x, z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        Villages.Village v = Villages.get(f.ownerId());
        BlockPos chest = heart.offset(3, 0, -3);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, chest);
        Container stores = (Container) level.getBlockEntity(chest);
        stores.setItem(0, new ItemStack(Items.COBBLESTONE, 32));
        stores.setItem(1, new ItemStack(Items.DIRT, 32));
        int g = heart.getY();

        BlockPos a = heart.offset(-22, 0, 14), b = heart.offset(22, 0, 14);
        for (int dx = -12; dx <= 12; dx++) for (int dz = -6; dz <= 16; dz++) for (int h = 0; h < 3; h++) {
            level.setBlock(a.offset(dx, h, dz), Blocks.TERRACOTTA.defaultBlockState(), 2);
        }
        BlockPos aDoor = house(level, a, g), bDoor = house(level, b, g);
        for (int dx = -2; dx <= 2; dx++) for (int dz = 1; dz <= 3; dz++) for (int h = 0; h < 3; h++) level.setBlock(aDoor.offset(dx, h, dz), Blocks.AIR.defaultBlockState(), 2);
        for (int dx = -3; dx <= 3; dx++) for (int dz = 1; dz <= 4; dz++) for (int h = 0; h < 2; h++) {
            if (Math.abs(dx) == 3 || dz == 4) level.setBlock(bDoor.offset(dx, h, dz), Blocks.STONE_BRICKS.defaultBlockState(), 2);
        }
        Ledger.built(v.id(), "house", a.atY(g), Direction.SOUTH);
        Ledger.built(v.id(), "house", b.atY(g), Direction.SOUTH);
        DoorWays.Door da = DoorWays.doorsOf(level, new Ledger.Building("house", a.atY(g), Direction.SOUTH)).get(0);
        DoorWays.Door db = DoorWays.doorsOf(level, new Ledger.Building("house", b.atY(g), Direction.SOUTH)).get(0);
        boolean pit = DoorWays.walkable(level, da), yard = DoorWays.walkable(level, db);
        for (int i = 0; i < 16; i++) DoorWays.tick(level, v);
        StringBuilder way = new StringBuilder();
        int feet = g;
        boolean steps = true;
        for (int k = 1; k <= 7; k++) {
            int y = feet + 1;
            while (y > feet - 2 && !(level.getBlockState(aDoor.south(k).atY(y)).getCollisionShape(level, aDoor.south(k).atY(y)).isEmpty()
                && level.getBlockState(aDoor.south(k).atY(y + 1)).isAir() && !level.getBlockState(aDoor.south(k).atY(y - 1)).isAir())) y--;
            if (y <= feet - 2) { steps = false; break; }
            feet = y;
            way.append(' ').append(y - g);
        }
        Kit.log("dw01b in the pit: open before " + pit + ", after " + DoorWays.walkable(level, da) + ", the way up:" + way + "; the walled yard: " + yard
            + ", after " + DoorWays.walkable(level, db));
        helper.assertTrue(!pit, "a porch in a pit is no way in");
        helper.assertTrue(DoorWays.walkable(level, da) && steps && feet == g + 3, "steps cut up out of the pit:" + way);
        helper.assertTrue(yard && DoorWays.walkable(level, db) && level.getBlockState(bDoor.south(4)).is(Blocks.STONE_BRICKS), "a walled yard left as it was");
        helper.succeed();
    }

    /** [near481] Three doors shut by earth, seen to from the heart outward: the nearest first, then the nearest to that one, whichever was built first. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "dw01e_the_nearest_door_next")
    public static void dw01e_the_nearest_door_next(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 572000, z = 60000;
        Kit.hold(level, x, z, 48);
        Kit.prepare(level, x, z, 48);
        BlockPos heart = Kit.surface(level, x, z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        Villages.Village v = Villages.get(f.ownerId());
        int g = heart.getY();
        BlockPos[] doors = new BlockPos[3];
        int[] east = { 22, -30, -10 };                                          // (in the order they were built)
        for (int k = 0; k < 3; k++) {
            BlockPos at = heart.offset(east[k], 0, 14);
            doors[k] = house(level, at, g);
            Ledger.built(v.id(), "house", at.atY(g), Direction.SOUTH);
            level.setBlock(doors[k].south(1), Blocks.DIRT.defaultBlockState(), 3);
            level.setBlock(doors[k].south(1).above(), Blocks.DIRT.defaultBlockState(), 3);
        }
        DoorWays.resetForTests();
        DoorWays.openUpForTests(level, v, 3);
        boolean[] open = new boolean[3];
        for (int k = 0; k < 3; k++) open[k] = level.getBlockState(doors[k].south(1).above()).isAir();
        Kit.log("dw01e open after three visits: the one 22 east " + open[0] + ", 30 west " + open[1] + ", 10 west " + open[2]);
        helper.assertTrue(open[2] && open[1] && !open[0], "the near one, then the one beyond it: " + java.util.Arrays.toString(open));
        DoorWays.openUpForTests(level, v, 4);
        helper.assertTrue(level.getBlockState(doors[0].south(1).above()).isAir(), "and the last of them");
        helper.succeed();
    }

    /** [inn481] A door under a hill ploughed in steps, a water hole in the way up to it: the hole filled and the steps cut through, and no water at the door, then or later. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "dw01f_a_hole_in_the_way_up")
    public static void dw01f_a_hole_in_the_way_up(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 580000, z = 60000;
        Kit.hold(level, x, z, 48);
        Kit.prepare(level, x, z, 48);
        BlockPos heart = Kit.surface(level, x, z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        Villages.Village v = Villages.get(f.ownerId());
        BlockPos chest = heart.offset(3, 0, -3);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, chest);
        ((Container) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIRT, 32));
        int g = heart.getY();
        BlockPos at = heart.offset(0, 0, 14), door = house(level, at, g);
        Ledger.built(v.id(), "house", at.atY(g), Direction.SOUTH);
        // The hill: three high from the third step out, then four; ploughed on top, its water in the face behind the first of it.
        for (int dx = -4; dx <= 4; dx++) for (int k = 1; k <= 9; k++) {
            if (k < 3 && dx == 0) continue;                                      // (the cut before the door)
            int high = k < 5 ? 3 : 4;
            for (int dy = 0; dy < high; dy++) level.setBlock(door.south(k).east(dx).above(dy), (dy == high - 1 ? Blocks.FARMLAND : Blocks.DIRT).defaultBlockState(), 2 | 16);
        }
        BlockPos well = door.south(4).above(2);
        level.setBlock(well, Blocks.WATER.defaultBlockState(), 3);
        DoorWays.Door d = DoorWays.doorsOf(level, new Ledger.Building("house", at.atY(g), Direction.SOUTH)).get(0);
        boolean before = DoorWays.walkable(level, d);
        DoorWays.resetForTests();
        for (int k = 0; k < 3; k++) helper.runAtTickTime(20 + 60 * k, () -> DoorWays.openUpForTests(level, v, 8));
        helper.runAtTickTime(320, () -> {
            boolean wet = false;
            for (int k = 0; k <= 3; k++) for (int dy = 0; dy < 3; dy++) wet |= !level.getFluidState(door.south(k).above(dy)).isEmpty();
            Kit.log("dw01f the way in open before " + before + ", after " + DoorWays.walkable(level, d) + "; the hole now " + level.getBlockState(well) + "; wet at the door " + wet);
            helper.assertTrue(!before && DoorWays.walkable(level, d), "steps up the hill from the door");
            helper.assertTrue(!wet, "and no water on them");
            helper.succeed();
        });
    }
}
