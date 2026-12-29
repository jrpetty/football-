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
        ServerLevel level = helper.getLevel();
        VillageFolkEntity first = CityLookGameTests.founder(helper, 9_870_000, Z);
        UUID id = first.ownerId();
        helper.runAtTickTime(5, () -> {
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
            try {
                Villages.Village v = town(level, id);
                int cx = v.centre().getX(), cz = v.centre().getZ(), y = v.centre().getY() - 1;
                int reach = Villages.townReach(id);
                // Three blocks up at 18, three more at 20, and level from there on.
                hill(level, cx, cz, y, 18, reach + 8, dx -> dx < 20 ? 3 : 6);
                String at = "";
                for (int k = 0; k < 6; k++) {
                    at = TownWork.gradesForTests(level, v, 400);
                    for (int n = 0; n < 40; n++) TownWork.pavingForTests(level, v);
                }
                Kit.log("[VT] sg01 reach " + reach + ": " + at);
                Kit.Expect expect = new Kit.Expect();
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
                Kit.log("[VT] sg01 heights from the square: " + line + "| " + stairs + " stairs, " + laid + " laid");
                expect.that(most <= 1, "no step of more than one along the street: " + most);
                expect.that(stairs >= 6 * 4, "a stair where it climbs: " + stairs);
                expect.that(laid >= (reach - TownPlan.PLAZA) * 5 * 9 / 10, "the street is laid: " + laid);
                int far = Math.min(reach - 1, 30);
                BlockPos end = new BlockPos(cx + far, ground(level, cx + far, cz) + 1, cz);
                boolean walked = Footways.reach(level, new BlockPos(cx + TownPlan.PLAZA, y + 1, cz), 40, 12, 20000).contains(end.asLong());
                expect.that(walked, "walked up to " + end.toShortString());
                if (expect.clean()) helper.succeed(); else helper.fail(expect.summary());
            } finally {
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
}
