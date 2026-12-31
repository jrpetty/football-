package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.PitchIn;
import com.jrpetty.mcassistant.entity.PlayerBlocks;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.WorkHours;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * [pitch110] A folk out with a player does what the player is doing, and hands over what it gets.
 * <ul>
 * <li><b>pi01</b>: felling. The tree beside the player's comes down whole, to its top, and its logs reach the player; a log cabin's wall the
 *     player put up between the trees is left; it does nothing at all till it is out with them.</li>
 * <li><b>pi02</b>: reaping. The ripe crops of that field are cut, resown from what came off them, and handed over; the young ones, and the
 *     next field over, are left.</li>
 * <li><b>pi03</b>: digging. The ore that shows is taken; the ore that doesn't, the ore its pick isn't up to, and the ore behind lava aren't.</li>
 * <li><b>pi04</b>: the town's own crops. It won't touch them.</li>
 * </ul>
 * x 6,010,000 to 6,040,000, z 97000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class PitchInGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 97000;

    private static final class Out {
        PropertyKit.T t;
        ServerPlayer p;
        VillageFolkEntity f;
        int stage, idle;
        long from;
    }

    /** A folk with these tools, a player beside it, out past the houses at so far from the heart. */
    private static Out out(GameTestHelper helper, int x, int dx, int dz, ItemStack... tools) {
        ServerLevel level = helper.getLevel();
        Out o = new Out();
        o.t = PropertyKit.town(helper, level, x, Z, 4, 60);
        WorkHours.forceForTests = true;
        WorkHours.cacheOff = true;
        o.f = o.t.folk().get(1);
        BlockPos at = o.t.heart().offset(dx, 0, dz);
        o.p = PropertyKit.player(helper, at, 0);
        o.f.teleportTo(at.getX() + 1.5, at.getY(), at.getZ() + 0.5);
        for (ItemStack s : tools) o.f.insertItem(s);
        return o;
    }

    private static int has(ServerPlayer p, net.minecraft.world.item.Item i) {
        return p.getInventory().countItem(i);
    }

    private static void trunk(ServerLevel level, BlockPos foot, int high) {
        for (int i = 0; i < high; i++) level.setBlock(foot.above(i), Blocks.OAK_LOG.defaultBlockState(), 3);
        BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState();
        for (int dy = -1; dy <= 1; dy++) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            BlockPos q = foot.offset(dx, high - 1 + dy, dz);
            if (level.getBlockState(q).isAir()) level.setBlock(q, leaves, 3);
        }
    }

    private static int logs(ServerLevel level, BlockPos foot, int high) {
        int n = 0;
        for (int i = 0; i < high; i++) if (level.getBlockState(foot.above(i)).is(Blocks.OAK_LOG)) n++;
        return n;
    }

    @GameTest(template = EMPTY, timeoutTicks = 4000, batch = "pi01_felling")
    public static void pi01_felling(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Out o = out(helper, 6010000, 40, 0, new ItemStack(Items.IRON_AXE));
        BlockPos at = o.p.blockPosition(), mine = at.offset(-3, 0, 0), next = at.offset(3, 0, 3), wall = at.offset(0, 0, 4);
        trunk(level, mine, 6);
        trunk(level, next, 11);                                                  // taller than anybody's arm
        for (int i = 0; i < 3; i++) {                                            // the player's own wall, under the leaves
            BlockPos q = wall.above(i);
            level.setBlock(q, Blocks.OAK_LOG.defaultBlockState(), 3);
            PlayerBlocks.markForTests(level, q, true);
        }
        o.from = level.getGameTime();
        helper.onEachTick(() -> {
            long now = level.getGameTime() - o.from;
            if (o.stage < 2 && now % 60 == 0) for (int i = 0; i < 2; i++) PitchIn.strokeForTests(level, o.p, mine.above(5), Blocks.OAK_LOG.defaultBlockState());   // still at it
            if (o.stage == 0 && now == 300) {
                o.idle = 11 - logs(level, next, 11);
                o.f.teleportTo(at.getX() + 1.5, at.getY(), at.getZ() + 0.5);     // (it may have gone off about its own business)
                o.f.startFollowing(o.p);
                o.stage = 1;
            }
            if (o.stage == 1 && logs(level, next, 11) == 0) o.stage = 2;          // the player stops too: it brings the lot
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(o.stage == 2, "the tall one down: " + logs(level, next, 11) + " of 11 left, done " + PitchIn.doneForTests(o.f) + "; it is at " + o.f.blockPosition().toShortString() + ", out with them " + (o.f.companionPlayer() != null) + "; " + PitchIn.handForTests(o.f));
            helper.assertTrue(o.idle == 0, "nothing done till it is out with them: " + o.idle);
            helper.assertTrue(has(o.p, Items.OAK_LOG) >= 11, "the logs in the player's hands: " + has(o.p, Items.OAK_LOG));
            helper.assertTrue(logs(level, wall, 3) == 3, "the player's wall left alone: " + logs(level, wall, 3) + " of 3");
            Kit.log("[VT] pi01 the player has " + has(o.p, Items.OAK_LOG) + " logs after " + (level.getGameTime() - o.from - 300) + " ticks; likes them " + o.f.persona().affinity(o.p.getUUID()));
            Kit.noLeftoverPlayers(level);
        });
    }

    private static void field(ServerLevel level, BlockPos corner, int wide, int deep) {
        for (int dx = 0; dx < wide; dx++) for (int dz = 0; dz < deep; dz++) {
            level.setBlock(corner.offset(dx, -1, dz), Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7), 2);
            level.setBlock(corner.offset(dx, 0, dz), ((CropBlock) Blocks.WHEAT).getStateForAge((dx + dz) % 4 == 3 ? 3 : 7), 2);
        }
    }

    private static int ripe(ServerLevel level, BlockPos corner, int wide, int deep) {
        int n = 0;
        for (int dx = 0; dx < wide; dx++) for (int dz = 0; dz < deep; dz++) {
            BlockState s = level.getBlockState(corner.offset(dx, 0, dz));
            if (s.is(Blocks.WHEAT) && ((CropBlock) Blocks.WHEAT).isMaxAge(s)) n++;
        }
        return n;
    }

    @GameTest(template = EMPTY, timeoutTicks = 4000, batch = "pi02_reaping")
    public static void pi02_reaping(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Out o = out(helper, 6020000, 0, 44);
        BlockPos at = o.p.blockPosition(), a = at.offset(2, 0, -2), b = at.offset(-7, 0, -2);
        field(level, a, 5, 5);
        field(level, b, 5, 5);                                                   // the next field over, a path between
        int was = ripe(level, a, 5, 5), other = ripe(level, b, 5, 5);
        o.f.startFollowing(o.p);
        o.from = level.getGameTime();
        helper.onEachTick(() -> {
            if (o.stage == 0 && (level.getGameTime() - o.from) % 60 == 0) {
                for (int i = 0; i < 2; i++) PitchIn.strokeForTests(level, o.p, a.offset(0, 0, 0), ((CropBlock) Blocks.WHEAT).getStateForAge(7));
            }
            if (o.stage == 0 && ripe(level, a, 5, 5) == 0) o.stage = 1;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(o.stage == 1, "the ripe ones cut: " + ripe(level, a, 5, 5) + " of " + was + " left, done " + PitchIn.doneForTests(o.f));
            helper.assertTrue(has(o.p, Items.WHEAT) >= was, "the wheat in the player's hands: " + has(o.p, Items.WHEAT) + " of " + was);
            int young = 0, bare = 0;
            for (int dx = 0; dx < 5; dx++) for (int dz = 0; dz < 5; dz++) if (level.getBlockState(a.offset(dx, 0, dz)).is(Blocks.WHEAT)) young++; else bare++;
            helper.assertTrue(bare <= 2, "sown again: " + young + " up, " + bare + " bare");   // (one plant in a great while gives no seed)
            helper.assertTrue(ripe(level, b, 5, 5) == other, "the next field left: " + ripe(level, b, 5, 5) + " of " + other);
            Kit.log("[VT] pi02 " + was + " ripe, the player has " + has(o.p, Items.WHEAT) + " wheat after " + (level.getGameTime() - o.from) + " ticks; " + young + " young, " + bare + " bare");
            Kit.noLeftoverPlayers(level);
        });
    }

    /** [storm445] A thunderstorm at midday darkens the game's sky to night: a folk out with a player stays out with them, and the day's shift is still the day's. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "pi09_noon_storm")
    public static void pi09_noon_storm(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Out o = out(helper, 6090000, 0, 44);
        o.f.startFollowing(o.p);
        level.setRainLevel(1.0F);
        level.setThunderLevel(1.0F);
        level.updateSkyBrightness();
        boolean dark = level.isNight(), night = com.jrpetty.mcassistant.entity.Clock.night(level);
        Player with = o.f.companionPlayer();
        level.setDayTime(24000L * 8 + 14000);
        boolean late = com.jrpetty.mcassistant.entity.Clock.night(level);
        level.setDayTime(24000L * 8 + 7000);
        level.setRainLevel(0.0F);
        level.setThunderLevel(0.0F);
        level.updateSkyBrightness();
        helper.assertTrue(dark, "the storm did not darken the sky: nothing tested");
        helper.assertTrue(!night && late, "night by the clock: at noon " + night + ", at eight in the evening " + late);
        helper.assertTrue(with == o.p, "still out with the player in the storm: " + with);
        Kit.noLeftoverPlayers(level);
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 4000, batch = "pi03_digging")
    public static void pi03_digging(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Out o = out(helper, 6030000, -40, 0, new ItemStack(Items.STONE_PICKAXE));
        BlockPos at = o.p.blockPosition();
        // A face of stone before them, five high: iron showing in it, coal showing, more iron a block behind, diamond showing, gold by lava.
        for (int dx = -5; dx <= 5; dx++) for (int dy = 0; dy < 4; dy++) for (int dz = 3; dz <= 7; dz++) level.setBlock(at.offset(dx, dy, dz), Blocks.STONE.defaultBlockState(), 2);
        BlockPos iron = at.offset(1, 1, 3), coal = at.offset(-1, 0, 3), hid = at.offset(3, 1, 5), gem = at.offset(3, 1, 3), hot = at.offset(-3, 1, 3);
        level.setBlock(iron, Blocks.IRON_ORE.defaultBlockState(), 2);
        level.setBlock(coal, Blocks.COAL_ORE.defaultBlockState(), 2);
        level.setBlock(hid, Blocks.IRON_ORE.defaultBlockState(), 2);
        level.setBlock(gem, Blocks.DIAMOND_ORE.defaultBlockState(), 2);
        level.setBlock(hot, Blocks.COAL_ORE.defaultBlockState(), 2);
        level.setBlock(hot.south(), Blocks.LAVA.defaultBlockState(), 2);
        o.f.startFollowing(o.p);
        o.from = level.getGameTime();
        helper.onEachTick(() -> {
            if (o.stage == 0 && (level.getGameTime() - o.from) % 60 == 0) {
                for (int i = 0; i < 2; i++) PitchIn.strokeForTests(level, o.p, at.offset(0, 1, 3), Blocks.STONE.defaultBlockState());
            }
            if (o.stage == 0 && level.getBlockState(iron).isAir() && level.getBlockState(coal).isAir()) {
                if (++o.idle > 200) o.stage = 1;                                 // (time enough to have gone for the rest)
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(o.stage == 1, "the ore that shows taken: iron " + level.getBlockState(iron).getBlock() + ", coal " + level.getBlockState(coal).getBlock() + ", done " + PitchIn.doneForTests(o.f));
            helper.assertTrue(has(o.p, Items.RAW_IRON) >= 1 && has(o.p, Items.COAL) >= 1, "handed over: " + has(o.p, Items.RAW_IRON) + " iron, " + has(o.p, Items.COAL) + " coal; " + PitchIn.handForTests(o.f) + "; with them " + (o.f.companionPlayer() != null) + " at " + o.f.blockPosition().toShortString() + ", they at " + o.p.blockPosition().toShortString());
            for (BlockPos q : new BlockPos[]{ hid, gem, hot }) helper.assertTrue(!level.getBlockState(q).isAir(), "left where it is: " + q.subtract(at).toShortString());
            Kit.log("[VT] pi03 " + has(o.p, Items.RAW_IRON) + " iron and " + has(o.p, Items.COAL) + " coal handed over after " + (level.getGameTime() - o.from) + " ticks");
            Kit.noLeftoverPlayers(level);
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "pi04_not_the_towns")
    public static void pi04_not_the_towns(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Out o = out(helper, 6040000, 0, 44);
        BlockPos at = o.p.blockPosition(), a = at.offset(2, 0, -2);
        field(level, a, 5, 5);
        Ledger.built(o.t.id(), "farm", a.offset(2, 0, 2), Direction.NORTH);
        int was = ripe(level, a, 5, 5);
        o.f.startFollowing(o.p);
        o.from = level.getGameTime();
        helper.onEachTick(() -> {
            if ((level.getGameTime() - o.from) % 60 == 0) for (int i = 0; i < 2; i++) PitchIn.strokeForTests(level, o.p, a, ((CropBlock) Blocks.WHEAT).getStateForAge(7));
        });
        helper.runAtTickTime(700, () -> {
            helper.assertTrue(o.f.companionPlayer() != null, "still out with them");
            helper.assertTrue(PitchIn.doneForTests(o.f) == 0 && ripe(level, a, 5, 5) == was, "the town's crops left: " + ripe(level, a, 5, 5) + " of " + was);
            helper.assertTrue(PitchIn.wouldntForTests(o.f), "and it said so");
            Kit.noLeftoverPlayers(level);
            helper.succeed();
        });
    }
}
