package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.FolkAction;
import com.jrpetty.mcassistant.entity.Outings;
import com.jrpetty.mcassistant.entity.SeenForTests;
import com.jrpetty.mcassistant.entity.Settlers;
import com.jrpetty.mcassistant.entity.TownPlain;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [seen415] What a town looked wrong in when it was looked at.
 * <ul>
 * <li><b>sn01</b>: the high, holed, patched wall round the square taken down to the low one of the drawing, whole and of one
 *     stone, its gates and their arches kept, its stone in the stores and none of it from nowhere.</li>
 * <li><b>sn02</b>: bare rock in the town's ground turned to earth out of the stores, the cobble and the ore into them; and not
 *     the square's, a street's or under a building.</li>
 * <li><b>sn03</b>: beds at the edge laid in rows off one another, a tent pitched over each and paid for, kept from the tidy
 *     crew, and everything back in the stores when it is struck.</li>
 * </ul>
 * x 6,160,000 and on, z 98,000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class SeenGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 98000;

    private static void stores(ServerLevel level, UUID id, BlockPos heart, Item... what) {
        for (int k = 0; k < what.length + 2; k++) {
            BlockPos at = heart.offset(16, 0, 5 + 2 * k);
            level.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
            ZoneChests.mark(level, at);
            if (k < what.length && level.getBlockEntity(at) instanceof Container c) {
                for (int i = 0; i < 12; i++) c.setItem(i, new ItemStack(what[k], what[k].getDefaultMaxStackSize()));
                c.setChanged();
            }
        }
        Villages.forgetStores(id);
    }

    /** What the town's stores hold of it. */
    private static int held(ServerLevel level, PropertyKit.T t, java.util.function.Predicate<ItemStack> what) {
        Villages.forgetStores(t.id());
        return com.jrpetty.mcassistant.entity.Market.stock(level, t.id(), what);
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sn01_low_wall")
    public static void sn01_low_wall(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 6160000, Z, 8, 40);
        BlockPos h = t.heart();
        int r = TownPlan.PLAZA, stone = 0;
        Villages.gotSoFarForTests(level, t.id(), h, Villages.Age.STONE, List.of("fortify"), 8);
        Villages.Village v = Villages.get(t.id());
        com.jrpetty.mcassistant.village.Ledger.built(t.id(), "fortify", h, Direction.NORTH);
        stores(level, t.id(), h, Items.STONE_BRICKS, Items.COBBLESTONE, Items.LANTERN);
        int before = held(level, t, s -> s.is(Items.COBBLESTONE)), bricksBefore = held(level, t, s -> s.is(Items.STONE_BRICKS) || s.is(Items.STONE_BRICK_SLAB));
        // The old wall, three high, cobble here and brick there, with holes in it, and one stretch a player built.
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
            int along = Math.abs(dx) == r ? dz : dx;
            if (Math.abs(along) <= TownPlan.AVENUE || Math.floorMod(dx * 3 + dz * 5, 7) == 0) continue;
            for (int y = 0; y < 3; y++) {
                BlockState st = Math.floorMod(dx + dz, 3) == 0 ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState();
                level.setBlock(h.offset(dx, y, dz), st, 2);
                if (st.is(Blocks.COBBLESTONE)) stone++;
            }
        }
        // And one side of it as it was found: patched in rough stone and boards, and a pillar gone up on top of the last one.
        for (int dz = 4; dz <= 11; dz++) {
            for (int y = 0; y < 3; y++) level.setBlock(h.offset(r, y, dz), Blocks.AIR.defaultBlockState(), 2);
            level.setBlock(h.offset(r, 0, dz), Blocks.STONE_BRICKS.defaultBlockState(), 2);
            level.setBlock(h.offset(r, 1, dz), (dz % 2 == 0 ? Blocks.STONE : Blocks.ANDESITE).defaultBlockState(), 2);
            level.setBlock(h.offset(r, 2, dz), Blocks.OAK_PLANKS.defaultBlockState(), 2);
        }
        for (int y = 3; y < 12; y++) level.setBlock(h.offset(r, y, 3), (y == 5 ? Blocks.ANDESITE : Blocks.STONE_BRICKS).defaultBlockState(), 2);
        stone = 0;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) for (int y = 0; y < 4; y++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) == r && level.getBlockState(h.offset(dx, y, dz)).is(Blocks.COBBLESTONE)) stone++;
        }
        BlockPos theirs = h.offset(9, 2, -r);
        level.setBlock(theirs, Blocks.COBBLESTONE.defaultBlockState(), 2);
        com.jrpetty.mcassistant.entity.PlayerBlocks.markForTests(level, theirs, true);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        int[] done;
        try { done = SeenForTests.wall(level, v, 200); }
        finally { com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false); }
        Kit.Expect ok = new Kit.Expect();
        int gaps = 0, high = 0, cobble = 0, slabs = 0, piers = 0;
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
            int along = Math.abs(dx) == r ? dz : dx, a = Math.abs(along);
            if (a <= TownPlan.AVENUE) { if (level.getBlockState(h.offset(dx, 4, dz)).isAir()) gaps++; continue; }
            if (dz == -r && dx == 9) continue;
            for (int y = 0; y < 5; y++) if (level.getBlockState(h.offset(dx, y, dz)).is(Blocks.COBBLESTONE)) cobble++;
            if (!level.getBlockState(h.offset(dx, 0, dz)).is(Blocks.STONE_BRICKS)) gaps++;
            if (a == r || a == TownPlan.AVENUE + 1) continue;
            if (a == 7) { if (level.getBlockState(h.offset(dx, 2, dz)).is(Blocks.STONE_BRICKS)) piers++; continue; }
            if (level.getBlockState(h.offset(dx, 1, dz)).is(Blocks.STONE_BRICK_SLAB)) slabs++;
            if (!level.getBlockState(h.offset(dx, 2, dz)).isAir()) high++;
        }
        // And looked over again and again, with a gate hung in it, it stays as it is.
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        int[] again = done;
        try { for (int i = 0; i < 4; i++) again = SeenForTests.wall(level, v, 200); }
        finally { com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false); }
        ok.that(again[0] == 0 && again[1] == 0 && again[2] == 0, "and four looks later nothing more is done to it: " + java.util.Arrays.toString(again));
        int after = held(level, t, s -> s.is(Items.COBBLESTONE));
        Kit.log("[SEEN] sn01 to do " + done[0] + ", down " + done[1] + ", laid " + done[2] + "; gaps " + gaps + ", high " + high + ", cobble " + cobble + ", coping " + slabs + ", piers "
            + piers + "; cobble in the stores " + before + " -> " + after + " with " + stone + " in the wall; brick " + bricksBefore + " -> " + held(level, t, s -> s.is(Items.STONE_BRICKS)));
        ok.that(done[0] == 0, "nothing of it left to do: " + done[0]);
        ok.that(gaps == 0, "no gaps, and an arch over each gate: " + gaps);
        ok.that(high == 0, "low between the gates and the towers: " + high + " blocks over");
        ok.that(cobble == 0, "of one stone: " + cobble + " cobbles in it");
        ok.that(slabs == 4 * (2 * (r - 1) + 1 - 2 * TownPlan.AVENUE - 1 - 2 - 2) - 1, "its coping all round: " + slabs);
        ok.that(piers == 8, "a pier each side of each gate for the watch: " + piers);
        ok.that(level.getBlockState(theirs).is(Blocks.COBBLESTONE), "the player's stone where they put it");
        // (The one column with a player's stone on it is left as it is, its own three with it.)
        int kept = 0;
        for (int y = 0; y < 3; y++) if (!h.offset(9, y, -r).equals(theirs) && level.getBlockState(h.offset(9, y, -r)).is(Blocks.COBBLESTONE)) kept++;
        ok.that(after <= before + stone - kept && after >= before + stone - kept - 13, "every cobble that came down in the stores: " + after + " of " + (before + stone - kept));
        ok.that(level.getBlockState(h.offset(r, 8, 3)).isAir() && level.getBlockState(h.offset(r, 6, 3)).isAir(), "the pillar on the pillar down to its own height");
        if (ok.clean()) helper.succeed();
        else helper.fail(ok.summary());
    }

    /**
     * sn14: [tower470] The square's wall with the town's notice board on its line, a log filled into the ground under it, and a pond across it. Walls gone up
     * on top of each other over all three come down; on the log and over the pond it is a low wall again, on the board none; and there it stays.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sn14_no_wall_on_a_wall")
    public static void sn14_no_wall_on_a_wall(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 6156000, Z, 8, 40);
        BlockPos h = t.heart();
        int r = TownPlan.PLAZA;
        Villages.gotSoFarForTests(level, t.id(), h, Villages.Age.STONE, List.of("fortify"), 8);
        Villages.Village v = Villages.get(t.id());
        com.jrpetty.mcassistant.village.Ledger.built(t.id(), "fortify", h, Direction.NORTH);
        stores(level, t.id(), h, Items.STONE_BRICKS, Items.COBBLESTONE, Items.LANTERN);
        // The board at z 5, the log at z 8, the pond at z 9 to 11 (and two either side of the line), on the east side.
        for (int y = 0; y < 5; y++) level.setBlock(h.offset(r, y, 5), com.jrpetty.mcassistant.McAssistantMod.VILLAGE_BOARD.get().defaultBlockState()
            .setValue(com.jrpetty.mcassistant.block.VillageBoardBlock.ROW, y), 2 | 16);
        level.setBlock(h.offset(r, -1, 8), Blocks.OAK_LOG.defaultBlockState(), 2);
        for (int dx = -2; dx <= 2; dx++) for (int dz = 9; dz <= 11; dz++) for (int y = -2; y <= -1; y++) level.setBlock(h.offset(r + dx, y, dz), Blocks.WATER.defaultBlockState(), 2 | 16);
        for (int dz : new int[]{ 5, 8, 9, 10 }) {
            int from = dz == 5 ? 5 : 0;
            for (int y = from; y < from + 24; y++) level.setBlock(h.offset(r, y, dz), (y - from) % 2 == 0 ? Blocks.COBBLESTONE.defaultBlockState()
                : Blocks.COBBLESTONE_SLAB.defaultBlockState(), 2 | 16);
        }
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        int[] done = new int[3], again = new int[3];
        try {
            for (int i = 0; i < 3; i++) done = SeenForTests.wall(level, v, 200);
            for (int i = 0; i < 4; i++) again = SeenForTests.wall(level, v, 200);
        } finally { com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false); }
        Kit.Expect ok = new Kit.Expect();
        StringBuilder cols = new StringBuilder();
        for (int dz : new int[]{ 5, 8, 9, 10, 11 }) {
            int n = 0, top = -9;
            for (int y = 0; y < 40; y++) {
                BlockState s = level.getBlockState(h.offset(r, y, dz));
                if (s.isAir() || s.getBlock() instanceof com.jrpetty.mcassistant.block.VillageBoardBlock) continue;
                n++;
                top = y;
            }
            cols.append(" z").append(dz).append(": ").append(n).append(" to ").append(top);
            if (dz == 5) ok.that(n == 0, "nothing on the board: " + n);
            else ok.that(n >= 1 && top <= 3, "a low wall at " + dz + ": " + n + " blocks, the top one at " + top);
            if (dz >= 9) ok.that(level.getFluidState(h.offset(r, -1, dz)).isEmpty() && level.getFluidState(h.offset(r, -2, dz)).isEmpty(), "on a footing up from the bed at " + dz);
        }
        Kit.log("[SEEN] sn14" + cols + "; the last look " + java.util.Arrays.toString(done) + ", four looks later " + java.util.Arrays.toString(again));
        ok.that(again[0] == 0 && again[1] == 0 && again[2] == 0, "and looked at again and again nothing more is done: " + java.util.Arrays.toString(again));
        if (ok.clean()) helper.succeed();
        else helper.fail(ok.summary());
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sn02_turf")
    public static void sn02_turf(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 6164000, Z, 8, 50);
        BlockPos h = t.heart();
        TownPlain.madeForTests(level, t.v(), 45);
        stores(level, t.id(), h, Items.DIRT);
        int dirt = held(level, t, s -> s.is(Items.DIRT)), rock = 0;
        // A hillside cut away: a sheet of stone with coal in it, some of it in the square, some of it under the tower.
        for (int dx = 5; dx <= 30; dx++) for (int dz = -30; dz <= -5; dz++) {
            level.setBlock(h.offset(dx, -1, dz), (dx * 7 + dz * 3) % 11 == 0 ? Blocks.COAL_ORE.defaultBlockState() : Blocks.STONE.defaultBlockState(), 2);
        }
        int todo = SeenForTests.bare(level, t.v()), coal = 0;
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        int done = 0;
        try { for (int i = 0; i < 400; i++) done += SeenForTests.turf(level, t.v()); }
        finally { com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false); }
        for (int dx = 5; dx <= 30; dx++) for (int dz = -30; dz <= -5; dz++) {
            BlockState st = level.getBlockState(h.offset(dx, -1, dz));
            if (!st.is(BlockTags.DIRT)) { rock++; if (!TownPlan.isSquare(dx, dz)) coal++; }
        }
        Kit.log("[SEEN] sn02 " + todo + " bare, " + done + " turfed, " + SeenForTests.bare(level, t.v()) + " left; rock " + rock + " (" + coal + " of it off the square); dirt " + dirt + " -> "
            + held(level, t, s -> s.is(Items.DIRT)) + ", cobble " + held(level, t, s -> s.is(Items.COBBLESTONE)) + ", coal " + held(level, t, s -> s.is(Items.COAL)));
        Kit.Expect ok = new Kit.Expect();
        ok.that(todo > 300 && done == todo && SeenForTests.bare(level, t.v()) == 0, "all the bare rock seen to: " + done + " of " + todo);
        ok.that(level.getBlockState(h.offset(7, -1, -7)).is(Blocks.STONE) || level.getBlockState(h.offset(7, -1, -7)).is(Blocks.COAL_ORE), "and the square's left for the paving");
        ok.that(held(level, t, s -> s.is(Items.DIRT)) == dirt - done, "each block of earth out of the stores");
        ok.that(held(level, t, s -> s.is(Items.COBBLESTONE)) > 200 && held(level, t, s -> s.is(Items.COAL)) > 10, "the cobble and the coal into them");
        if (ok.clean()) helper.succeed();
        else helper.fail(ok.summary());
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sn03_tents")
    public static void sn03_tents(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 6168000, Z, 8, 90);
        BlockPos h = t.heart(), edge = h.offset(60, 0, 0);
        stores(level, t.id(), h, Items.OAK_LOG, Items.OAK_FENCE, Items.OAK_STAIRS, Items.OAK_SLAB, Items.OAK_PLANKS);
        List<BlockPos> heads = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            BlockPos at = SeenForTests.lay(level, t.v(), edge, i % 2 == 0 ? Blocks.RED_BED : Blocks.BLUE_BED);
            if (at != null) heads.add(at);
        }
        // Two beds thrown down against each other, as they used to lie: one of them has somebody's name on it.
        for (int i = 0; i < 2; i++) {
            BlockPos head = h.offset(66 + i, 0, 30);
            BlockState bed = Blocks.WHITE_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
            level.setBlock(head.south(), bed.setValue(BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT), 2 | 16);
            level.setBlock(head, bed.setValue(BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD), 2 | 16);
            Settlers.tentForTests(t.id(), head);
        }
        t.folk().get(0).takeBedForTests(h.offset(67, 0, 30));
        java.util.function.Predicate<ItemStack> wood = s -> s.is(Items.OAK_FENCE) || s.is(Items.OAK_STAIRS) || s.is(Items.OAK_SLAB);
        int before = held(level, t, wood);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        try { for (int i = 0; i < 60; i++) SeenForTests.pitch(level, t.v()); }
        finally { com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false); }
        int[] camp = SeenForTests.tents(level, t.v());
        int during = held(level, t, wood);
        BlockPos hers = t.folk().get(0).bedPos();
        Kit.Expect ok = new Kit.Expect();
        ok.that(heads.size() == 6, "six beds laid in the rows: " + heads);
        for (BlockPos a : heads) for (BlockPos b : heads) if (a != b && a.distManhattan(b) < 4) ok.that(false, "two tents on top of each other: " + a.toShortString() + " " + b.toShortString());
        ok.that(camp[0] == 8 && camp[1] == 8, "eight beds, a tent over every one: " + camp[1] + " of " + camp[0]);
        ok.that(before - during == 80, "four posts and six boards each out of the stores: " + (before - during));
        ok.that(hers != null && level.getBlockState(hers).getBlock() instanceof BedBlock, "whoever's bed was moved has it still: " + hers);
        ok.that(!heads.isEmpty() && SeenForTests.holds(t.v(), heads.get(0).above(2)), "the ridge over the first is its own");
        int struck = 0;
        for (int i = 0; i < 12; i++) struck += Settlers.strikeForTests(level, t.id());
        int[] left = SeenForTests.tents(level, t.v());
        int after = held(level, t, wood);
        Kit.log("[SEEN] sn03 beds " + heads + "; " + camp[1] + " of " + camp[0] + " under a tent; struck " + struck + ", left " + left[0] + "/" + left[1] + "; wood " + before + " -> " + during + " -> " + after
            + "; beds in the stores " + held(level, t, s -> s.is(net.minecraft.tags.ItemTags.BEDS)) + "; hers " + hers);
        ok.that(left[0] == left[1] && after == before - 10 * left[0], "and all of a struck one back in them: " + after + " with " + left[0] + " standing");
        ok.that(left[0] >= 1 && left[0] < 8, "the empty ones struck and the slept-in one not: " + left[0]);
        if (ok.clean()) helper.succeed();
        else helper.fail(ok.summary());
    }

    /** [slope422] Tents on a hillside with no level ground on it but a bridge's deck: none on the deck, and a place dug for each. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "sn08_tents_on_a_hill")
    public static void sn08_tents_on_a_hill(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 6184000, Z, 8, 90);
        BlockPos h = t.heart(), edge = h.offset(60, 14, 0);
        stores(level, t.id(), h, Items.OAK_LOG, Items.OAK_FENCE, Items.OAK_STAIRS, Items.OAK_SLAB, Items.OAK_PLANKS);
        for (int dx = 30; dx <= 92; dx++) for (int dz = -34; dz <= 34; dz++) {
            int up = 14 + Math.floorDiv(dx - 60, 2) + Math.floorMod(dx, 2) * Math.floorMod(dz, 2) + Math.floorDiv(dz, 3);   // rough, and climbing two ways
            for (int y = 0; y < up; y++) level.setBlock(h.offset(dx, y, dz), (y == up - 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), 2);
        }
        for (int dx = 48; dx <= 72; dx++) for (int dz = -1; dz <= 1; dz++) {                                                // the deck, level all the way
            for (int y = 8; y < 24; y++) level.setBlock(h.offset(dx, y, dz), Blocks.AIR.defaultBlockState(), 2);   // and nothing under it
            level.setBlock(h.offset(dx, 13, dz), Blocks.STONE.defaultBlockState(), 2);
        }
        Kit.Expect ok = new Kit.Expect();
        List<BlockPos> laid = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            BlockPos at = SeenForTests.lay(level, t.v(), edge, i % 2 == 0 ? Blocks.RED_BED : Blocks.BLUE_BED);
            if (at == null) continue;
            laid.add(at);
            ok.that(!level.getBlockState(at.below()).is(Blocks.STONE), "a bed on the bridge's deck at " + at.subtract(h).toShortString());
        }
        // One from before, on the deck already.
        BlockPos old = h.offset(56, 14, 0);
        BlockState bed = Blocks.WHITE_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
        level.setBlock(old.west(), bed.setValue(BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT), 2 | 16);
        level.setBlock(old, bed.setValue(BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD), 2 | 16);
        Settlers.tentForTests(t.id(), old);
        for (int dz = -1; dz <= 1; dz += 2) for (int dx = 55; dx <= 56; dx++) level.setBlock(h.offset(dx, 14, dz), Blocks.OAK_FENCE.defaultBlockState(), 2 | 16);
        SeenForTests.clothForTests(t.v(), old, Direction.EAST);                 // with its tent begun over it, as one was
        int earth = held(level, t, s -> s.is(Items.DIRT));
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        try { for (int i = 0; i < 60; i++) SeenForTests.pitch(level, t.v()); }
        finally { com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false); }
        int[] camp = SeenForTests.tents(level, t.v());
        int dug = held(level, t, s -> s.is(Items.DIRT)) - earth;
        Kit.log("[SEEN] sn08 laid " + laid + "; " + camp[1] + " of " + camp[0] + " under a tent; " + dug + " earth dug");
        ok.that(!(level.getBlockState(old).getBlock() instanceof BedBlock), "the one on the deck is off it");
        ok.that(camp[0] == laid.size() + 1 && camp[1] == camp[0], "a tent over every one: " + camp[1] + " of " + camp[0] + " (" + laid.size() + " laid and one there)");
        ok.that(dug > 0, "their places dug, and the earth in the stores: " + dug);
        if (ok.clean()) helper.succeed();
        else helper.fail(ok.summary());
    }

    /** A camp fire laid by the tents out of the stores, two folk who sleep out there sat round it of an evening, and taken up again when the tents are gone. */
    @GameTest(template = EMPTY, timeoutTicks = 1800, batch = "sn04_camp_fire")
    public static void sn04_camp_fire(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 6176000, Z, 8, 90);
        BlockPos h = t.heart(), edge = h.offset(60, 0, 0);
        stores(level, t.id(), h, Items.OAK_LOG, Items.OAK_FENCE, Items.OAK_STAIRS, Items.OAK_SLAB, Items.COAL);
        List<BlockPos> heads = new ArrayList<>();
        for (int i = 0; i < 3; i++) heads.add(SeenForTests.lay(level, t.v(), edge, Blocks.RED_BED));
        int coal = held(level, t, s -> s.is(Items.COAL));
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        try { for (int i = 0; i < 12; i++) SeenForTests.pitch(level, t.v()); }
        finally { com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false); }
        BlockPos fire = SeenForTests.fire(level, t.v());
        int burnt = coal - held(level, t, s -> s.is(Items.COAL));
        Kit.log("[SEEN] sn04 tents " + heads + ", the fire " + fire + ", coal " + burnt);
        helper.assertTrue(fire != null && burnt == 1, "a fire by the tents, one coal spent: " + fire + " " + burnt);
        helper.assertTrue(SeenForTests.holds(t.v(), fire) && SeenForTests.holds(t.v(), fire.north(2)), "nobody builds on it or round it");
        level.setDayTime(level.getDayTime() / 24000L * 24000L + 12600L);
        level.setWeatherParameters(100000, 0, false, false);
        com.jrpetty.mcassistant.entity.VillageFolkEntity a = t.folk().get(2), b = t.folk().get(3);
        Outings.standDownForTests(false);
        com.jrpetty.mcassistant.entity.Diners.staysInForTests(a);
        com.jrpetty.mcassistant.entity.Diners.staysInForTests(b);
        a.takeBedForTests(heads.get(0));
        b.takeBedForTests(heads.get(1));
        a.moveTo(fire.getX() + 5.5, fire.getY(), fire.getZ() + 0.5);
        b.moveTo(fire.getX() - 4.5, fire.getY(), fire.getZ() + 0.5);
        Outings.forceForTests(a, Outings.Kind.FIRESIDE);
        Outings.forceForTests(b, Outings.Kind.FIRESIDE);
        int[] sat = { 0 };
        helper.onEachTick(() -> {
            Outings.goForTests(a);
            Outings.goForTests(b);
            boolean both = true;
            for (var f : List.of(a, b)) {
                both &= FolkAction.now(f) == FolkAction.Act.SIT_GROUND && f.position().distanceTo(fire.getCenter()) < 3.6 && f.position().distanceTo(fire.getCenter()) > 1.4;
            }
            if (both) sat[0]++;
            if (helper.getTick() % 40 == 1 && helper.getTick() < 700) Kit.log("[SEEN] sn04 @" + level.getDayTime() % 24000L + " " + Outings.now(a) + " " + a.hobbyNow() + " " + FolkAction.now(a) + " " + a.blockPosition().toShortString()
                + " | " + Outings.now(b) + " " + b.hobbyNow() + " " + FolkAction.now(b) + " " + b.blockPosition().toShortString() + " | " + Outings.whyNotForTests());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(sat[0] >= 200, "the two of them sat by it: " + sat[0] + " ticks; " + a.hobbyNow() + " at " + a.position() + ", " + b.hobbyNow() + " at " + b.position());
            helper.assertTrue(a.isAlive() && a.getHealth() >= a.getMaxHealth() - 0.1F, "and not burnt: " + a.getHealth());
            Kit.log("[SEEN] sn04 sat " + sat[0] + ": " + a.hobbyNow() + "; " + b.hobbyNow());
        });
    }

    /**
     * [camp419] The founders' own fire: with their beds out round the heart, one is lit out of the stores clear of the beds, with room for
     * sixteen; those with no bed yet and those who sleep out there may sit by it, and nobody with a house does; and it is taken up again
     * when the last of the beds is gone.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "sn05_founders_fire")
    public static void sn05_founders_fire(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 6180000, Z, 8, 90);
        BlockPos h = t.heart();
        stores(level, t.id(), h.offset(2, 0, 0), Items.OAK_LOG, Items.COAL);
        int beds = com.jrpetty.mcassistant.VillageSpawner.pitchCamp(level, h, 12);
        int coal = held(level, t, s -> s.is(Items.COAL));
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        try { for (int i = 0; i < 4; i++) SeenForTests.pitch(level, t.v()); }
        finally { com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false); }
        BlockPos fire = SeenForTests.fire(level, t.v());
        int burnt = coal - held(level, t, s -> s.is(Items.COAL));
        helper.assertTrue(beds >= 8, "a camp of beds: " + beds);
        helper.assertTrue(fire != null && burnt == 1, "a fire at the camp, one coal spent: " + fire + " " + burnt + "; coal " + coal + ", "
            + com.jrpetty.mcassistant.VillageSpawner.campBeds(level, h).size() + " beds out, a place " + SeenForTests.campPlace(level, t.v()));
        int off = Math.max(Math.abs(fire.getX() - h.getX()), Math.abs(fire.getZ() - h.getZ()));
        java.util.Set<BlockPos> seats = new java.util.HashSet<>();
        for (int i = 0; i < 20; i++) { BlockPos p = SeenForTests.seat(level, fire, seats, 3); if (p == null) break; seats.add(p); }
        List<BlockPos> camp = com.jrpetty.mcassistant.VillageSpawner.campBeds(level, h);
        com.jrpetty.mcassistant.entity.VillageFolkEntity a = t.folk().get(2), b = t.folk().get(3), c = t.folk().get(4);
        a.takeBedForTests(camp.get(0));
        b.forgetBed();
        c.takeBedForTests(h.offset(40, 0, 0));
        Kit.log("[SEEN] sn05 " + beds + " beds, the fire " + fire + " (" + off + " from the heart), " + seats.size() + " places by it");
        helper.assertTrue(off >= 6 && off <= 18 && seats.size() >= 12, "by the beds, with room round it: " + off + ", " + seats.size());
        helper.assertTrue(SeenForTests.fireside(level, t.v(), a) && SeenForTests.fireside(level, t.v(), b) && !SeenForTests.fireside(level, t.v(), c),
            "for those who sleep at the camp or nowhere yet, not for one with a house");
        helper.assertTrue(SeenForTests.holds(t.v(), fire), "nobody builds on it");
        // The last of the beds carried off into the houses.
        for (BlockPos p : BlockPos.betweenClosed(h.offset(-14, -3, -14), h.offset(14, 3, 14)))
            if (level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.BedBlock) level.setBlock(p.immutable(), Blocks.AIR.defaultBlockState(), 2 | 16);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        try { SeenForTests.pitch(level, t.v()); }
        finally { com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false); }
        helper.assertTrue(SeenForTests.fire(level, t.v()) == null && level.getBlockState(fire).isAir(), "taken up with the last of the beds");
        helper.assertTrue(held(level, t, s -> s.is(Items.CAMPFIRE)) == 1, "and put by in the stores");
        // The next lot of beds, and the evening come before anybody saw to the fire: whoever is by lights it, though the town's works are over.
        com.jrpetty.mcassistant.VillageSpawner.pitchCamp(level, h, 12);
        level.setDayTime(level.getDayTime() / 24000L * 24000L + 13000L);
        level.setWeatherParameters(100000, 0, false, false);
        int[] visits = { 0 };
        helper.onEachTick(() -> {
            if (helper.getTick() % 60 != 0 || SeenForTests.fire(level, t.v()) != null) return;
            visits[0]++;
            SeenForTests.pitch(level, t.v());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(SeenForTests.fire(level, t.v()) != null, "lit after dark by whoever was near: not after " + visits[0] + " visits");
            Kit.log("[SEEN] sn05 lit at " + level.getDayTime() % 24000L + " after " + visits[0] + " visits");
        });
    }

    /** sn06: logs in the stores and not one coal, and the smelter off for its evening with the charcoal it burned in its pack: it brings some to the fire. */
    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "sn06_coal_in_a_pocket")
    public static void sn06_coal_in_a_pocket(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 6200000, Z, 8, 90);
        BlockPos h = t.heart();
        stores(level, t.id(), h.offset(2, 0, 0), Items.OAK_LOG);
        com.jrpetty.mcassistant.VillageSpawner.pitchCamp(level, h, 12);
        level.setDayTime(level.getDayTime() / 24000L * 24000L + 13000L);
        level.setWeatherParameters(100000, 0, false, false);
        com.jrpetty.mcassistant.entity.VillageFolkEntity smelter = t.folk().get(1);
        for (var f : t.folk()) f.removeMatching(s -> s.is(net.minecraft.tags.ItemTags.COALS), 999);
        helper.assertTrue(held(level, t, s -> s.is(net.minecraft.tags.ItemTags.COALS)) == 0, "no coal in the stores");
        SeenForTests.pitch(level, t.v());
        helper.assertTrue(SeenForTests.fire(level, t.v()) == null, "no fire without any");
        smelter.insertItem(new ItemStack(Items.CHARCOAL, 4));
        int[] visits = { 0 };
        helper.onEachTick(() -> {
            if (helper.getTick() % 60 != 0 || SeenForTests.fire(level, t.v()) != null) return;
            visits[0]++;
            SeenForTests.pitch(level, t.v());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(SeenForTests.fire(level, t.v()) != null, "lit with the smelter's own: not after " + visits[0] + " visits; " + smelter.debugLine());
            int left = smelter.countMatching(s -> s.is(Items.CHARCOAL)), stored = held(level, t, s -> s.is(Items.CHARCOAL));
            Kit.log("[SEEN] sn06 lit at " + level.getDayTime() % 24000L + " after " + visits[0] + " visits; it holds " + left + ", the stores " + stored);
            helper.assertTrue(left + stored == 3, "one of the four burnt, the others where they were: " + left + " + " + stored);
        });
    }

    /** sn07: an evening at the founders' camp, nobody told to do anything: most of them end up sat round the fire. */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "sn07_round_the_fire")
    public static void sn07_round_the_fire(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 6220000, Z, 12, 90);
        BlockPos h = t.heart();
        stores(level, t.id(), h.offset(2, 0, 0), Items.OAK_LOG, Items.COAL, Items.BREAD);
        com.jrpetty.mcassistant.VillageSpawner.pitchCamp(level, h, 12);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        try { for (int i = 0; i < 4; i++) SeenForTests.pitch(level, t.v()); }
        finally { com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false); }
        BlockPos fire = SeenForTests.fire(level, t.v());
        helper.assertTrue(fire != null, "a fire at the camp");
        level.setDayTime(level.getDayTime() / 24000L * 24000L + 12600L);
        level.setWeatherParameters(100000, 0, false, false);
        Outings.standDownForTests(false);
        for (var f : t.folk()) {
            com.jrpetty.mcassistant.entity.Diners.staysInForTests(f);
            f.insertItem(new ItemStack(Items.BREAD, 6));
        }
        int[] most = { 0 };
        helper.onEachTick(() -> {
            int sat = 0;
            StringBuilder what = new StringBuilder();
            for (var f : t.folk()) {
                if (FolkAction.now(f) == FolkAction.Act.SIT_GROUND && f.position().distanceTo(fire.getCenter()) < 7.0) sat++;
                else what.append(' ').append(f.clientName()).append(':').append(f.hobbyNow() == null || f.hobbyNow().isEmpty() ? f.offWorkWhy() : f.hobbyNow());
            }
            most[0] = Math.max(most[0], sat);
            if (helper.getTick() % 200 == 1) Kit.log("[SEEN] sn07 @" + level.getDayTime() % 24000L + " " + sat + " of " + t.folk().size() + " round the fire; else" + what);
        });
        helper.succeedWhen(() -> helper.assertTrue(most[0] >= 7, "most of the camp sat round the fire of an evening: at most " + most[0] + " of " + t.folk().size()));
    }
}
