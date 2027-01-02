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

    /**
     * [doors492] Three doors nobody could get in at: a cottage's in a terrace round a corner, an empty barrel before it on the lot's own earth; one over a
     * strip of wheat three down; and one with a bridge's railing across it, which the next bridge leaves out. And a box of earth on a wall is no field.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "dw01g_three_doors")
    public static void dw01g_three_doors(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 588000, z = 60000;
        Kit.hold(level, x, z, 56);
        Kit.prepare(level, x, z, 56);
        BlockPos heart = Kit.surface(level, x, z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        Villages.Village v = Villages.get(f.ownerId());
        BlockPos chest = heart.offset(3, 0, -3);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, chest);
        ((Container) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIRT, 64));
        ((Container) level.getBlockEntity(chest)).setItem(1, new ItemStack(Items.COBBLESTONE, 64));
        int g = heart.getY();
        DoorWays.resetForTests();
        for (String d : ("academy allotments amphitheatre apiary aqueduct arena armoury auction auction_grand auction_large auction_old bakery "
            + "bakery_grand bakery_large bakery_old bank bank_grand bank_large bank_old barn barracks belfry belltower brewery "
            + "brewery_grand brewery_large brewery_old cafe cafe_grand cafe_large cafe_old cathedral chapel clocktower clockworkgate colossus "
            + "court courthouse divershed enchanter firestation flats flats4 flats4_old flats_old fletcher foundry fountain "
            + "garden gateway golemyard granary grandbazaar grandlibrary graveyard greatforge greatlighthouse guesthouse hall harbour "
            + "house house2 huntlodge infirmary inn inn_grand inn_large inn_old jailhouse knighthall knightmanor library "
            + "lighthouse lodge manor maproom market market_grand market_large market_old minster monument museum observatory "
            + "orchard park pitch playhouse postoffice postoffice_grand postoffice_large postoffice_old powderhut range redstoneworks restaurant "
            + "restaurant_grand restaurant_large restaurant_old school seamark shelter shop shop_grand shop_large shop_old skygarden smeltery "
            + "smithy smithy_grand smithy_large smithy_old stable station statue stockade storage store store_grand store_large "
            + "store_old storehouse tavern tavern_grand tavern_large tavern_old terrace terrace2 terrace3 terrace4 terrace5 theatre "
            + "townhall townlibrary tradingpost tradingpost_grand tradingpost_large tradingpost_old trainingyard villa watchhouse watchtower watermill well "
            + "wheelwright windmill workshop workshop_grand workshop_large workshop_old").split(" ")) {
            if (!com.jrpetty.mcassistant.entity.goal.Blueprints.has(d)) continue;
            List<String> turned = DoorWays.sidesForTests(d).stream().filter(s -> s.contains("was")).toList();
            if (!turned.isEmpty()) Kit.log("dw01g sides of " + d + ": " + turned);
        }

        // The terrace round a corner.
        BlockPos at = heart.offset(28, 0, -28);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "terrace4", at, Direction.EAST, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        Ledger.built(v.id(), "terrace4", at, Direction.EAST);
        // A house with a strip of wheat three down between its door and the ground beyond.
        BlockPos on = heart.offset(-22, 0, 20);
        for (int dx = -7; dx <= 7; dx++) for (int dz = -2; dz <= 12; dz++) for (int h = 0; h < 4; h++)
            level.setBlock(on.offset(dx, h, dz), Blocks.DIRT.defaultBlockState(), 2);
        BlockPos high = house(level, on, g + 4);
        for (int k = 1; k <= 2; k++) for (int dx = -5; dx <= 5; dx++) {
            for (int dy = -3; dy <= -1; dy++) level.setBlock(high.offset(dx, dy, k), Blocks.AIR.defaultBlockState(), 2 | 16);
            level.setBlock(high.offset(dx, -4, k), Blocks.FARMLAND.defaultBlockState(), 2 | 16);
            level.setBlock(high.offset(dx, -3, k), Blocks.WHEAT.defaultBlockState(), 2 | 16);
        }
        Ledger.built(v.id(), "house", on.atY(g + 4), Direction.SOUTH);
        // A library by the water, a bridge along its front.
        BlockPos by = heart.offset(-28, 0, -28);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "library", by, Direction.WEST, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        Ledger.built(v.id(), "library", by, Direction.WEST);
        com.jrpetty.mcassistant.entity.TownBlocks.invalidate(v.id());

        List<DoorWays.Door> rows = DoorWays.doorsOf(level, new Ledger.Building("terrace4", at, Direction.EAST));
        DoorWays.Door cottage = null;
        int wrong = 0;
        for (DoorWays.Door d : rows) {
            int open = under(level, d.pos(), d.out()), back = under(level, d.pos(), d.out().getOpposite());
            if (open > back) wrong++;
            if (d.out() == Direction.NORTH && d.pos().getX() > at.getX() && open <= 2) cottage = d;
        }
        Kit.log("dw01g the terrace's doors: " + rows);
        helper.assertTrue(!rows.isEmpty() && wrong == 0, wrong + " of the terrace's doors with the kitchen for the street");
        helper.assertTrue(cottage != null, "a cottage's door on the second street");
        BlockPos step = cottage.pos().relative(cottage.out());
        level.setBlock(step, Blocks.DIRT.defaultBlockState(), 2);
        level.setBlock(step.above(), Blocks.BARREL.defaultBlockState(), 2);

        DoorWays.Door wheat = DoorWays.doorsOf(level, new Ledger.Building("house", on.atY(g + 4), Direction.SOUTH)).get(0);

        DoorWays.Door bank = null;
        for (DoorWays.Door d : DoorWays.doorsOf(level, new Ledger.Building("library", by, Direction.WEST))) {
            Kit.log("dw01g the library's door " + d);
            if (d.pos().getY() == g && under(level, d.pos(), d.out()) <= 2 && bank == null) bank = d;
        }
        helper.assertTrue(bank != null, "the library's door");
        Direction side = bank.out().getClockWise();
        java.util.List<BlockPos> deck = new java.util.ArrayList<>();
        for (int c = -4; c <= 4; c++) for (int k = 1; k <= 4; k++) {
            BlockPos p = bank.pos().relative(bank.out(), k).relative(side, c).below();
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
            level.setBlock(p.below(), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
            if (k == 1) deck.add(p.below());
        }
        BlockPos rail = bank.pos().relative(bank.out()).below();
        boolean wanting = com.jrpetty.mcassistant.entity.BridgeKit.railedForTests(level, v.id(), "street/test", deck);
        boolean leftOut = !level.getBlockState(rail).is(Blocks.SPRUCE_FENCE), beside = level.getBlockState(rail.relative(side, 2)).is(Blocks.SPRUCE_FENCE);
        level.setBlock(rail, Blocks.SPRUCE_FENCE.defaultBlockState(), 2);               // (as the old ones had it)

        boolean[] before = new boolean[3], after = new boolean[3];
        DoorWays.Door[] all = { cottage, wheat, bank };
        for (int i = 0; i < 3; i++) {
            before[i] = DoorWays.walkable(level, all[i]);
            for (int n = 0; n < 8; n++) DoorWays.mend(level, v, all[i], 8);
            after[i] = DoorWays.walkable(level, all[i]);
            if (!after[i]) for (int k = 0; k <= 5; k++) {
                StringBuilder col = new StringBuilder();
                for (int dy = -5; dy <= 2; dy++) col.append(' ').append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(all[i].pos().relative(all[i].out(), k).above(dy)).getBlock()).getPath());
                Kit.log("dw01g door " + i + " out " + k + ":" + col + (k == 0 ? "; next " + DoorWays.next(level, all[i]) : ""));
            }
        }
        Kit.log("dw01g open before " + java.util.Arrays.toString(before) + ", after " + java.util.Arrays.toString(after) + "; the railing left out " + leftOut + ", beside the door "
            + beside + ", the bridge wanting " + wanting + "; now " + level.getBlockState(rail) + "; the barrel " + level.getBlockState(step.above()));
        helper.assertTrue(leftOut && beside && !wanting, "a bridge laid with no railing across a door, and none wanted there");
        for (int i = 0; i < 3; i++) helper.assertTrue(!before[i] && after[i], "door " + i + " shut, then open");
        helper.assertTrue(!level.getBlockState(rail).is(Blocks.SPRUCE_FENCE) && level.getBlockState(rail.relative(side, 2)).is(Blocks.SPRUCE_FENCE), "only the railing at the door gone");

        BlockPos box = heart.offset(22, 3, 22);
        level.setBlock(box, Blocks.DIRT.defaultBlockState(), 2);
        helper.assertTrue(!com.jrpetty.mcassistant.entity.TownBlocks.fieldGround(level, box), "a box of earth in the air is no field");
        helper.assertTrue(com.jrpetty.mcassistant.entity.TownBlocks.fieldGround(level, heart.offset(22, -1, 22)), "the ground under it is");
        helper.succeed();
    }

    /**
     * [doors493] A shop whose roof comes out over its doorstep, with a strip of wheat two wide and three down between its door and the ground beyond: built up
     * across, in front of the door only.
     */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "dw01h_shop_over_the_wheat")
    public static void dw01h_shop_over_the_wheat(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 592000, z = 60000;
        Kit.hold(level, x, z, 48);
        Kit.prepare(level, x, z, 48);
        BlockPos heart = Kit.surface(level, x, z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        Villages.Village v = Villages.get(f.ownerId());
        BlockPos chest = heart.offset(3, 0, -3);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, chest);
        ((Container) level.getBlockEntity(chest)).setItem(0, new ItemStack(Items.DIRT, 64));
        ((Container) level.getBlockEntity(chest)).setItem(1, new ItemStack(Items.COBBLESTONE, 64));
        int g = heart.getY();
        DoorWays.resetForTests();
        BlockPos on = heart.offset(-22, 0, 20);
        for (int dx = -12; dx <= 12; dx++) for (int dz = -12; dz <= 16; dz++) for (int h = 0; h < 4; h++)
            level.setBlock(on.offset(dx, h, dz), Blocks.DIRT.defaultBlockState(), 2);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "shop", on.atY(g + 4), Direction.SOUTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        Ledger.built(v.id(), "shop", on.atY(g + 4), Direction.SOUTH);
        com.jrpetty.mcassistant.entity.TownBlocks.invalidate(v.id());
        DoorWays.Door door = null;
        for (DoorWays.Door d : DoorWays.doorsOf(level, new Ledger.Building("shop", on.atY(g + 4), Direction.SOUTH))) if (d.pos().getY() == g + 4 && door == null) door = d;
        helper.assertTrue(door != null, "the shop's door");
        Direction side = door.out().getClockWise();
        java.util.List<BlockPos> strip = new java.util.ArrayList<>();
        for (int k = 1; k <= 2; k++) for (int c = -6; c <= 6; c++) {
            BlockPos p = door.pos().relative(door.out(), k).relative(side, c);
            for (int dy = -3; dy <= 0; dy++) level.setBlock(p.above(dy), Blocks.AIR.defaultBlockState(), 2 | 16);
            level.setBlock(p.below(4), (k == 1 ? Blocks.FARMLAND : Blocks.DIRT_PATH).defaultBlockState(), 2 | 16);
            if (k == 1) { level.setBlock(p.below(3), Blocks.WHEAT.defaultBlockState(), 2 | 16); strip.add(p.below(4)); }
        }
        int over = under(level, door.pos(), door.out());
        boolean before = DoorWays.walkable(level, door);
        for (int n = 0; n < 8; n++) DoorWays.mend(level, v, door, 8);
        boolean after = DoorWays.walkable(level, door);
        int left = 0;
        for (BlockPos p : strip) if (level.getBlockState(p).is(Blocks.FARMLAND)) left++;        // (the wheat itself goes, set down all at once in the dark)
        for (int k = 0; k <= 4; k++) {
            StringBuilder col = new StringBuilder();
            for (int dy = -5; dy <= 3; dy++) col.append(' ').append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(door.pos().relative(door.out(), k).above(dy)).getBlock()).getPath());
            Kit.log("dw01h out " + k + ":" + col);
        }
        Kit.log("dw01h the shop's door, " + over + " out from under its roof, open before " + before + ", after " + after + "; " + left + " of " + strip.size() + " of the strip left; next " + DoorWays.next(level, door));
        helper.assertTrue(!before && after, "the door shut, then open");
        helper.assertTrue(left >= strip.size() - 2, "the rest of the strip left: " + left);
        helper.succeed();
    }

    /** How many steps this way from a door until the sky is overhead. */
    private static int under(ServerLevel level, BlockPos door, Direction d) {
        for (int k = 1; k <= 12; k++) {
            boolean under = false;
            for (int up = 2; up <= 14 && !under; up++) under = !level.getBlockState(door.relative(d, k).above(up)).isAir();
            if (!under) return k;
        }
        return 13;
    }
}
