package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.Footways;
import com.jrpetty.mcassistant.entity.TownWork;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * [grades85] The streets on a hill.
 * <ul>
 * <li><b>sg01</b>: an avenue over ground that climbs six blocks in two steps, a path painted up it: cut and banked to a slope
 *     with no step of more than one, a stair at each, paved, and walked from the square to the top.</li>
 * <li><b>sg02</b>: an avenue against a cliff twenty high: not cut into, nothing laid up it, the path on it gone back to grass;
 *     and the level street before it as it was.</li>
 * </ul>
 * x 9,870,000 and 9,880,000, z 90000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class StreetGradesGameTests {

    private static final int Z = 90000;

    /** The ground's top block here, below any stair, post or plant. */
    private static int ground(ServerLevel level, int x, int z) {
        BlockPos p = Kit.surface(level, x, z).below();
        while (level.getBlockState(p).getBlock() instanceof StairBlock || level.getBlockState(p).getCollisionShape(level, p).isEmpty()
            || level.getBlockState(p).is(net.minecraft.tags.BlockTags.FENCES) || level.getBlockState(p).is(Blocks.LANTERN)) p = p.below();
        return p.getY();
    }

    /** The ground raised by {@code h} from {@code from} east of the heart, a path painted along the avenue over it all. */
    private static void hill(ServerLevel level, int cx, int cz, int y, int from, int to, java.util.function.IntUnaryOperator h) {
        for (int dx = from; dx <= to; dx++) for (int dz = -14; dz <= 14; dz++) {
            int up = h.applyAsInt(dx);
            for (int k = 1; k <= up; k++) {
                level.setBlock(new BlockPos(cx + dx, y + k, cz + dz), (k == up ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), 2 | 16);
            }
            if (Math.abs(dz) <= TownPlan.AVENUE) level.setBlock(new BlockPos(cx + dx, y + up, cz + dz), Blocks.DIRT_PATH.defaultBlockState(), 2 | 16);
        }
    }

    private static Villages.Village town(ServerLevel level, UUID id) {
        Villages.ageForTests(id, Villages.Age.STONE);
        Villages.Village v = Villages.get(id);
        for (BlockPos p : Villages.storeChests(level, id)) if (level.getBlockEntity(p) instanceof Container c) { c.clearContent(); c.setChanged(); }
        BlockPos chest = Kit.surface(level, v.centre().getX() + 3, v.centre().getZ() - 3);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, chest);
        Container box = (Container) level.getBlockEntity(chest);
        for (int i = 0; i < 4; i++) box.setItem(i, new ItemStack(Items.DIRT, 64));
        for (int i = 4; i < 20; i++) box.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        for (int i = 20; i < 25; i++) box.setItem(i, new ItemStack(Items.GRAVEL, 64));
        Villages.forgetStores(id);
        return v;
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "sg01_street_up_a_hill")
    public static void sg01_street_up_a_hill(GameTestHelper helper) {
        upAHill(helper, "sg01", 9_870_000, 0);
    }

    /** [street421] The same hill with three more hands at it, each at its own patch: the same street comes of it. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "sg03_many_hands")
    public static void sg03_many_hands(GameTestHelper helper) {
        upAHill(helper, "sg03", 9_874_000, 3);
    }

    private static void upAHill(GameTestHelper helper, String name, int where, int beside) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity first = CityLookGameTests.founder(helper, where, Z);
        UUID id = first.ownerId();
        helper.runAtTickTime(5, () -> {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
            try {
                Villages.Village v = town(level, id);
                int cx = v.centre().getX(), cz = v.centre().getZ(), y = v.centre().getY() - 1;
                int reach = Villages.townReach(id);
                // Three blocks up at 18, three more at 20, and level from there on.
                hill(level, cx, cz, y, 18, reach + 8, dx -> dx < 20 ? 3 : 6);
                TownWork.gradeHandsForTests(beside > 0 ? beside : -1);
                String at = "";
                for (int k = 0; k < 6; k++) {
                    at = TownWork.gradesForTests(level, v, 400);
                    for (int n = 0; n < 40; n++) TownWork.pavingForTests(level, v);
                }
                Kit.log("[VT] " + name + " reach " + reach + ": " + at);
                int others = TownWork.gradeHandsForTests(-1);
                Kit.log("[VT] " + name + " " + others + " of it by the hands beside the first");
                Kit.Expect expect = new Kit.Expect();
                expect.that(beside > 0 == others > 0, "the hands beside the first: " + others + " pieces");
                StringBuilder line = new StringBuilder();
                int stairs = 0, laid = 0, most = 0;
                for (int dx = TownPlan.PLAZA; dx < reach; dx++) {
                    int h = ground(level, cx + dx, cz), n = ground(level, cx + dx + 1, cz);
                    line.append(h - y).append(' ');
                    most = Math.max(most, Math.abs(n - h));
                    for (int dz = -TownPlan.AVENUE; dz <= TownPlan.AVENUE; dz++) {
                        int g = ground(level, cx + dx, cz + dz);
                        if (g != h) expect.that(false, "level across at " + dx + "," + dz + ": " + (g - y) + " by " + (h - y));
                        BlockState over = level.getBlockState(new BlockPos(cx + dx, g + 1, cz + dz));
                        if (over.getBlock() instanceof StairBlock && over.getValue(StairBlock.FACING) == Direction.EAST) stairs++;
                        BlockState st = level.getBlockState(new BlockPos(cx + dx, g, cz + dz));
                        if (st.is(Blocks.GRAVEL) || st.is(Blocks.DIRT_PATH)) laid++;
                    }
                }
                Kit.log("[VT] " + name + " heights from the square: " + line + "| " + stairs + " stairs, " + laid + " laid");
                expect.that(most <= 1, "no step of more than one along the street: " + most);
                expect.that(stairs >= 6 * 4, "a stair where it climbs: " + stairs);
                expect.that(laid >= (reach - TownPlan.PLAZA) * 5 * 9 / 10, "the street is laid: " + laid);
                int far = Math.min(reach - 1, 30);
                BlockPos end = new BlockPos(cx + far, ground(level, cx + far, cz) + 1, cz);
                boolean walked = Footways.reach(level, new BlockPos(cx + TownPlan.PLAZA, y + 1, cz), 40, 12, 20000).contains(end.asLong());
                expect.that(walked, "walked up to " + end.toShortString());
                if (expect.clean()) helper.succeed(); else helper.fail(expect.summary());
            } finally {
                TownWork.gradeHandsForTests(-1);
                com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600, batch = "sg02_no_street_up_a_cliff")
    public static void sg02_no_street_up_a_cliff(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity first = CityLookGameTests.founder(helper, 9_880_000, Z);
        UUID id = first.ownerId();
        helper.runAtTickTime(5, () -> {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
            try {
                Villages.Village v = town(level, id);
                int cx = v.centre().getX(), cz = v.centre().getZ(), y = v.centre().getY() - 1;
                int reach = Villages.townReach(id);
                // A cliff in steps of five, twenty high over eight blocks: no cut of four makes a slope of it.
                hill(level, cx, cz, y, 20, reach + 8, dx -> Math.min(20, 5 * ((dx - 20) / 2 + 1)));
                for (int k = 0; k < 3; k++) TownWork.gradesForTests(level, v, 400);
                String at = TownWork.gradesForTests(level, v, 400);
                Kit.Expect expect = new Kit.Expect();
                int path = 0, deepest = 0;
                StringBuilder line = new StringBuilder();
                for (int dx = TownPlan.PLAZA; dx < Math.min(reach, 34); dx++) {
                    int was = dx < 20 ? 0 : Math.min(20, 5 * ((dx - 20) / 2 + 1)), h = ground(level, cx + dx, cz) - y;
                    deepest = Math.max(deepest, Math.abs(h - was));
                    line.append(h).append(level.getBlockState(new BlockPos(cx + dx, y + h, cz)).is(Blocks.DIRT_PATH) ? "p " : " ");
                }
                for (int dz = -TownPlan.AVENUE; dz <= TownPlan.AVENUE; dz++) for (int dx = 20; dx < 28; dx++) {
                    int g = ground(level, cx + dx, cz + dz);
                    if (Math.abs(ground(level, cx + dx + 1, cz + dz) - g) > 1 && Math.abs(ground(level, cx + dx - 1, cz + dz) - g) > 1
                        && level.getBlockState(new BlockPos(cx + dx, g, cz + dz)).is(Blocks.DIRT_PATH)) path++;
                }
                Kit.log("[VT] sg02 reach " + reach + ": " + at + " | " + line);
                expect.that(deepest == 0, "the cliff left as it stands: " + deepest);
                expect.that(path == 0, path + " bits of path left on the cliff's ledges");
                expect.that(at.contains("places too steep") && !at.contains(" 0 places too steep"), "found too steep: " + at);
                expect.that(level.getBlockState(new BlockPos(cx + TownPlan.PLAZA + 1, y, cz)).is(Blocks.DIRT_PATH)
                    || level.getBlockState(new BlockPos(cx + TownPlan.PLAZA + 1, y, cz)).is(Blocks.GRASS_BLOCK)
                    || level.getBlockState(new BlockPos(cx + TownPlan.PLAZA + 1, y, cz)).is(Blocks.GRAVEL), "the street by the square as it was");
                if (expect.clean()) helper.succeed(); else helper.fail(expect.summary());
            } finally {
                com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
            }
        });
    }

    /** [steps90] A street with its steps to set by the square and a bank to move further out: the steps do not wait for the bank, nor
     *  the paving for either, past noon. (Foxford: nine steps in sixty days, and its streets worn earth.) */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "sg90_steps_with_the_earth")
    public static void sg90_steps_with_the_earth(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity first = CityLookGameTests.founder(helper, 9_890_000, Z);
        UUID id = first.ownerId();
        helper.runAtTickTime(5, () -> {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
            long was = level.getDayTime();
            try {
                Villages.Village v = town(level, id);
                int cx = v.centre().getX(), cz = v.centre().getZ(), y = v.centre().getY() - 1;
                int reach = Villages.townReach(id), far = reach - 4;
                // Up a block at 16, 18 and 20 (a slope already), and a bank of three out at the end of the avenue.
                hill(level, cx, cz, y, 16, reach + 8, dx -> dx >= far ? 6 : Math.min(3, (dx - 16) / 2 + 1));
                String at = TownWork.gradesForTests(level, v, 6);
                int stairs = 0;
                for (int dx = TownPlan.PLAZA; dx < 24; dx++) for (int dz = -TownPlan.AVENUE; dz <= TownPlan.AVENUE; dz++) {
                    for (int k = 1; k <= 4; k++) if (level.getBlockState(new BlockPos(cx + dx, y + k, cz + dz)).getBlock() instanceof StairBlock) stairs++;
                }
                Kit.log("[VT] sg90 reach " + reach + ", six visits: " + at + " | " + stairs + " stairs by the square");
                Kit.Expect expect = new Kit.Expect();
                expect.that(stairs >= 10, "the steps by the square set before the far bank is moved: " + stairs);
                expect.that(!at.startsWith("0 blocks"), "with earth still to move: " + at);
                level.setDayTime(was - Math.floorMod(was, 24000L) + 24000L + 8000L);
                for (int n = 0; n < 6; n++) TownWork.pavingForTests(level, v);
                int gravel = 0;
                for (int dx = -reach; dx <= reach; dx++) for (int dz = -reach; dz <= reach; dz++) {
                    BlockPos p = new BlockPos(cx + dx, y, cz + dz);
                    if (level.getBlockState(p).is(Blocks.GRAVEL) || level.getBlockState(p).is(Blocks.COBBLESTONE)) gravel++;
                }
                Kit.log("[VT] sg90 the afternoon's paving: " + gravel + " laid");
                expect.that(gravel > 0, "the paving goes on of an afternoon: " + gravel);
                if (expect.clean()) helper.succeed(); else helper.fail(expect.summary());
            } finally {
                level.setDayTime(was);
                com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
            }
        });
    }

    /** A hole beside the square, its sides bare earth, and nine hundred plain stone in the stores. */
    private static void pit(ServerLevel level, UUID id, int cx, int cz, int y) {
        for (int dx = 19; dx <= 29; dx++) for (int dz = -15; dz <= 15; dz++) {
            boolean edge = dx == 19 || dx == 29 || Math.abs(dz) == 15;
            level.setBlock(new BlockPos(cx + dx, y - 6, cz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2 | 16);
            for (int k = -5; k <= 0; k++) level.setBlock(new BlockPos(cx + dx, y + k, cz + dz),
                (!edge ? Blocks.AIR : k == 0 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), 2 | 16);
            for (int k = 1; k <= 3; k++) level.setBlock(new BlockPos(cx + dx, y + k, cz + dz), Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        Container box = (Container) level.getBlockEntity(Villages.storeChests(level, id).get(0));
        for (int i = 4; i < 18; i++) box.setItem(i, new ItemStack(Items.STONE, 64));
        Villages.forgetStores(id);
    }

    /** [hang427] A lawn on a slab of cobble with nothing under it, the footing of a building given up: taken down whole into the stores. A
     *  ledge of rock the world made, a flat stone roof and a player's own slab are all left as they are. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "sg94_nothing_left_hanging")
    public static void sg94_nothing_left_hanging(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity first = CityLookGameTests.founder(helper, 9_920_000, Z);
        UUID id = first.ownerId();
        helper.runAtTickTime(5, () -> {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
            try {
                Villages.Village v = town(level, id);
                int cx = v.centre().getX(), cz = v.centre().getZ(), y = v.centre().getY() - 1;
                slab(level, cx + 19, cz - 14, y, Blocks.COBBLESTONE, Blocks.GRASS_BLOCK, false);
                slab(level, cx + 19, cz, y, Blocks.STONE, Blocks.GRASS_BLOCK, false);
                slab(level, cx - 26, cz - 14, y, Blocks.COBBLESTONE, Blocks.COBBLESTONE, false);
                slab(level, cx - 26, cz, y, Blocks.COBBLESTONE, Blocks.GRASS_BLOCK, true);
                int earth = com.jrpetty.mcassistant.entity.Market.stock(level, id, i -> i.is(Items.DIRT));
                String at = TownWork.hangingForTests(level, v, 200);
                Villages.forgetStores(id);
                int got = com.jrpetty.mcassistant.entity.Market.stock(level, id, i -> i.is(Items.DIRT)) - earth;
                int made = left(level, cx + 19, cz - 14, y), rock = left(level, cx + 19, cz, y), roof = left(level, cx - 26, cz - 14, y), theirs = left(level, cx - 26, cz, y);
                Kit.log("[VT] sg94 " + at + " | left: the footing " + made + ", the ledge " + rock + ", the roof " + roof + ", the player's " + theirs + " of 384; earth in the stores +" + got);
                Kit.Expect expect = new Kit.Expect();
                expect.that(made == 0, "the footing left in the air is down: " + made + " blocks left");
                expect.that(rock == 384, "a ledge of the world's own is left: " + rock);
                expect.that(roof == 384, "a flat stone roof is left: " + roof);
                expect.that(theirs == 384, "a player's slab is left: " + theirs);
                expect.that(got == 256, "its earth in the stores: " + got);
                if (expect.clean()) helper.succeed(); else helper.fail(expect.summary());
            } finally {
                com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
            }
        });
    }

    /** Eight by eight, six thick, its underside six up: two of stone, three of earth (or more of the stone, under a stone top), and its top. */
    private static void slab(ServerLevel level, int x0, int z0, int y, net.minecraft.world.level.block.Block under, net.minecraft.world.level.block.Block top, boolean players) {
        for (int x = x0; x < x0 + 8; x++) for (int z = z0; z < z0 + 8; z++) for (int k = 6; k <= 11; k++) {
            BlockPos p = new BlockPos(x, y + k, z);
            level.setBlock(p, (k == 11 ? top : k < 8 || top != Blocks.GRASS_BLOCK ? under : Blocks.DIRT).defaultBlockState(), 2 | 16);
            if (players) com.jrpetty.mcassistant.entity.PlayerBlocks.markForTests(level, p, true);
        }
    }

    private static int left(ServerLevel level, int x0, int z0, int y) {
        int n = 0;
        for (int x = x0; x < x0 + 8; x++) for (int z = z0; z < z0 + 8; z++) for (int k = 6; k <= 11; k++) if (!level.getBlockState(new BlockPos(x, y + k, z)).isAir()) n++;
        return n;
    }

    /** [steps90] The same in a town with nothing left to spend on its works today: two hundred of the stone lying by, and no more, and
     *  each one owed for. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "sg92_a_broke_towns_stone")
    public static void sg92_a_broke_towns_stone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity first = CityLookGameTests.founder(helper, 9_910_000, Z);
        UUID id = first.ownerId();
        helper.runAtTickTime(5, () -> {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
            try {
                Villages.Village v = town(level, id);
                int cx = v.centre().getX(), cz = v.centre().getZ(), y = v.centre().getY() - 1;
                pit(level, id, cx, cz, y);
                com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(true);
                com.jrpetty.mcassistant.village.Ledger.addCoins(id, 100);
                com.jrpetty.mcassistant.entity.MarketMaker.openForTests(level, v);
                com.jrpetty.mcassistant.village.Ledger.takeCoins(id, com.jrpetty.mcassistant.village.Ledger.coins(id));
                com.jrpetty.mcassistant.entity.TownBudget.roomForTests(id, 0L);
                int stone = com.jrpetty.mcassistant.entity.Market.stock(level, id, i -> i.is(Items.STONE));
                long owed = com.jrpetty.mcassistant.entity.Accounts.debts(id);
                String at;
                try (com.jrpetty.mcassistant.entity.Accounts.Scope works = com.jrpetty.mcassistant.entity.Accounts.as(     // (as the town's round is run)
                        com.jrpetty.mcassistant.entity.Accounts.Dept.WORKS, com.jrpetty.mcassistant.entity.Accounts.Purpose.WORK)) {
                    at = TownWork.faceForTests(level, v, 300);
                }
                Villages.forgetStores(id);
                int used = stone - com.jrpetty.mcassistant.entity.Market.stock(level, id, i -> i.is(Items.STONE));
                long owes = com.jrpetty.mcassistant.entity.Accounts.debts(id) - owed;
                Kit.log("[VT] sg92 " + at + " | " + used + " stone, " + owes + "p owed for it");
                Kit.Expect expect = new Kit.Expect();
                expect.that(used == 200, "two hundred of the stone lying by, and no more: " + used);
                expect.that(owes > 0, "owed for: " + owes);
                if (expect.clean()) helper.succeed(); else helper.fail(expect.summary());
            } finally {
                com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(false);
                com.jrpetty.mcassistant.entity.TownBudget.roomForTests(id, null);
                com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
            }
        });
    }

    /** [face479] The same with nothing dressed in the stores but rough stone to spare: faced in cobbles, and the builders' share of them left. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "sg95_bank_in_cobbles")
    public static void sg95_bank_in_cobbles(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity first = CityLookGameTests.founder(helper, 9_930_000, Z);
        UUID id = first.ownerId();
        helper.runAtTickTime(5, () -> {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
            try {
                Villages.Village v = town(level, id);
                int cx = v.centre().getX(), cz = v.centre().getZ(), y = v.centre().getY() - 1;
                pit(level, id, cx, cz, y);
                for (BlockPos p : Villages.storeChests(level, id)) if (level.getBlockEntity(p) instanceof Container c) {
                    for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(Items.STONE) || c.getItem(i).is(Items.STONE_BRICKS)) c.setItem(i, ItemStack.EMPTY);
                }
                Villages.forgetStores(id);
                int had = com.jrpetty.mcassistant.entity.Market.stock(level, id, i -> i.is(Items.COBBLESTONE));
                String at = TownWork.faceForTests(level, v, 400);
                Villages.forgetStores(id);
                int left = com.jrpetty.mcassistant.entity.Market.stock(level, id, i -> i.is(Items.COBBLESTONE)), faced = 0;
                for (int dx = 19; dx <= 29; dx++) for (int dz = -15; dz <= 15; dz++) for (int k = -6; k <= 1; k++) {
                    if (level.getBlockState(new BlockPos(cx + dx, y + k, cz + dz)).is(Blocks.COBBLESTONE)) faced++;
                }
                Kit.log("[VT] sg95 " + at + " | " + faced + " cobbles in the face; cobblestone " + had + " to " + left);
                Kit.Expect expect = new Kit.Expect();
                expect.that(faced >= 200, "faced in cobbles: " + faced);
                expect.that(had - left == faced, "each out of the stores: " + (had - left) + " for " + faced);
                expect.that(left >= 768, "the builders' share left: " + left);
                if (expect.clean()) helper.succeed(); else helper.fail(expect.summary());
            } finally {
                com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
            }
        });
    }

    /** [face479] And in a town with nothing left to spend on its works today: two hundred out of a heap of it, and each one owed for. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "sg96_a_broke_towns_cobbles")
    public static void sg96_a_broke_towns_cobbles(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity first = CityLookGameTests.founder(helper, 9_940_000, Z);
        UUID id = first.ownerId();
        helper.runAtTickTime(5, () -> {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
            try {
                Villages.Village v = town(level, id);
                int cx = v.centre().getX(), cz = v.centre().getZ(), y = v.centre().getY() - 1;
                pit(level, id, cx, cz, y);
                for (BlockPos p : Villages.storeChests(level, id)) if (level.getBlockEntity(p) instanceof Container c) {
                    for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(Items.STONE) || c.getItem(i).is(Items.STONE_BRICKS) || c.getItem(i).is(Items.GRAVEL)) {
                        c.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
                    }
                }
                Villages.forgetStores(id);
                com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(true);
                com.jrpetty.mcassistant.village.Ledger.addCoins(id, 100);
                com.jrpetty.mcassistant.entity.MarketMaker.openForTests(level, v);
                com.jrpetty.mcassistant.village.Ledger.takeCoins(id, com.jrpetty.mcassistant.village.Ledger.coins(id));
                com.jrpetty.mcassistant.entity.TownBudget.roomForTests(id, 0L);
                int had = com.jrpetty.mcassistant.entity.Market.stock(level, id, i -> i.is(Items.COBBLESTONE));
                long owed = com.jrpetty.mcassistant.entity.Accounts.debts(id);
                String at;
                try (com.jrpetty.mcassistant.entity.Accounts.Scope works = com.jrpetty.mcassistant.entity.Accounts.as(     // (as the town's round is run)
                        com.jrpetty.mcassistant.entity.Accounts.Dept.WORKS, com.jrpetty.mcassistant.entity.Accounts.Purpose.WORK)) {
                    at = TownWork.faceForTests(level, v, 300);
                }
                Villages.forgetStores(id);
                int used = had - com.jrpetty.mcassistant.entity.Market.stock(level, id, i -> i.is(Items.COBBLESTONE));
                long owes = com.jrpetty.mcassistant.entity.Accounts.debts(id) - owed;
                Kit.log("[VT] sg96 " + at + " | " + used + " of " + had + " cobbles, " + owes + "p owed for it");
                Kit.Expect expect = new Kit.Expect();
                expect.that(had > 1024, "a heap of it: " + had);
                expect.that(used == 200, "two hundred of the heap, and no more: " + used);
                expect.that(owes > 0, "owed for: " + owes);
                if (expect.clean()) helper.succeed(); else helper.fail(expect.summary());
            } finally {
                com.jrpetty.mcassistant.entity.MarketMaker.liveForTests(false);
                com.jrpetty.mcassistant.entity.TownBudget.roomForTests(id, null);
                com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
            }
        });
    }

    /** [face90] A square on a pad with a drop of six beside it: its bare earth faced with stone, each brick a stone out of the stores
     *  and its earth into them, the turf on top left and nothing taken below what the builders are kept. */
    @GameTest(template = "empty", timeoutTicks = 600, batch = "sg91_bank_faced")
    public static void sg91_bank_faced(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity first = CityLookGameTests.founder(helper, 9_900_000, Z);
        UUID id = first.ownerId();
        helper.runAtTickTime(5, () -> {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
            try {
                Villages.Village v = town(level, id);
                int cx = v.centre().getX(), cz = v.centre().getZ(), y = v.centre().getY() - 1;
                pit(level, id, cx, cz, y);
                int stone = com.jrpetty.mcassistant.entity.Market.stock(level, id, i -> i.is(Items.STONE));
                String at = TownWork.faceForTests(level, v, 300);
                int bricks = 0, earth = 0, turf = 0;
                for (int dx = 19; dx <= 29; dx++) for (int dz = -14; dz <= 14; dz++) {
                    if (dx != 19 && dx != 29) continue;
                    for (int k = -5; k < 0; k++) {
                        BlockState st = level.getBlockState(new BlockPos(cx + dx, y + k, cz + dz));
                        if (st.is(Blocks.DIRT)) earth++;
                    }
                    if (level.getBlockState(new BlockPos(cx + dx, y, cz + dz)).is(Blocks.GRASS_BLOCK)) turf++;
                }
                for (int dx = 19; dx <= 29; dx++) for (int dz = -15; dz <= 15; dz++) for (int k = -6; k <= 1; k++) {
                    if (level.getBlockState(new BlockPos(cx + dx, y + k, cz + dz)).is(Blocks.STONE_BRICKS)) bricks++;
                }
                Villages.forgetStores(id);
                int left = com.jrpetty.mcassistant.entity.Market.stock(level, id, i -> i.is(Items.STONE));
                Kit.log("[VT] sg91 " + at + " | " + bricks + " bricks, " + earth + " still earth, " + turf + " of 58 turfs on top; stone " + stone + " to " + left);
                Kit.Expect expect = new Kit.Expect();
                expect.that(earth == 0, "the pad's two long sides all faced: " + earth + " left");
                // (The test world is a few blocks deep: the drop is as deep as there is ground for.)
                int deep = Math.min(5, y - level.getMinBuildHeight());
                expect.that(deep >= 3 && bricks == 76 * deep, "all four sides faced with brick, " + deep + " deep: " + bricks);
                expect.that(turf == 58, "the turf on top as it was: " + turf);
                expect.that(stone - left == bricks, "each brick a stone of the stores': " + (stone - left) + " for " + bricks);
                if (expect.clean()) helper.succeed(); else helper.fail(expect.summary());
            } finally {
                com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
            }
        });
    }
}
