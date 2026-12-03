package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.Quarry;
import com.jrpetty.mcassistant.entity.StoneYard;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * [quarrytidy] A quarry worked over several stages and days is tidy to look at: one fence round it (the old stages' rings
 * taken down, even when a stage grew twice before its fence came down), lanterns only where the ring wants them, no tree crown
 * left hanging over the pit, nothing dropped lying about, one sign for its yard; and when it closes, its yard goes too (its
 * sign back into the stores and put up again at the next yard, never a second). On ground of its own: x 8,340,000, z 70000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class QuarryTidyGameTests {

    private static final String EMPTY = "empty";
    private static final int X = 8_340_000, Z = 70000;

    @GameTest(template = EMPTY, timeoutTicks = 4000, batch = "qt01_tidy_quarry")
    public static void qt01_tidy_quarry(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Quarry.SHAFTS = true;
        Kit.hold(level, X, Z, 50);
        Kit.prepare(level, X, Z, 50);
        BlockPos heart = Kit.surface(level, X, Z);
        level.setDayTime((level.getDayTime() / 24000L + 2) * 24000L + 1500L);
        VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(first != null && first.ownerId() != null, "a town");
        UUID id = first.ownerId();
        Villages.Village v = Villages.get(id);
        Villages.ageForTests(id, Villages.Age.STONE);
        Villages.setFieldsSide(id, TownPlan.WEST);
        Quarry.standDownForTests(false);
        Quarry.readyForTests(true);
        Quarry.widestForTests(27);                                        // four stages wide, then the shaft: several stages soon
        // A hill of stone out past the town (the test world is flat), twenty-six deep, a tree standing on it in the pit's way.
        int cx = X + 113, cz = Z + 113;
        Kit.hold(level, cx, cz, 50);
        Kit.prepare(level, cx, cz, 50);
        int floor = level.getMinBuildHeight() + 1, rim = floor + 26;
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int x = cx - 30; x <= cx + 34; x++) {
            for (int z = cz - 20; z <= cz + 20; z++) {
                for (int y = floor; y <= rim; y++) level.setBlock(mp.set(x, y, z), Blocks.STONE.defaultBlockState(), 2 | 16);
                for (int y = rim + 1; y <= rim + 12; y++) level.setBlock(mp.set(x, y, z), Blocks.AIR.defaultBlockState(), 2 | 16);
            }
        }
        BlockPos c = new BlockPos(cx, rim, cz);
        BlockPos tree = c.offset(-3, 1, 3);
        for (int y = 0; y < 5; y++) level.setBlock(tree.above(y), Blocks.OAK_LOG.defaultBlockState(), 2 | 16);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 3; dy <= 5; dy++) {
            BlockPos p = tree.offset(dx, dy, dz);
            if (!level.getBlockState(p).isAir()) continue;
            int d = Math.max(1, Math.abs(dx) + Math.abs(dz) + Math.max(0, dy - 4));
            level.setBlock(p, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, Math.min(6, d)), 2 | 16);
        }
        level.setBlock(c.offset(2, 1, -2), Blocks.TORCH.defaultBlockState(), 3);   // a torch somebody stood on the rock
        // The stores: what the fence, the lights and the yard are made of.
        BlockPos chestAt = Kit.surface(level, heart.getX() + 4, heart.getZ() - 4);
        level.setBlock(chestAt, Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, chestAt);
        Container box = (Container) level.getBlockEntity(chestAt);
        ItemStack[] goods = { new ItemStack(Items.OAK_FENCE, 64), new ItemStack(Items.OAK_FENCE, 64), new ItemStack(Items.OAK_FENCE_GATE, 2),
            new ItemStack(Items.LANTERN, 32), new ItemStack(Items.TORCH, 64), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.COBBLESTONE, 64),
            new ItemStack(Items.IRON_INGOT, 4), new ItemStack(Items.STONE_PICKAXE, 2), new ItemStack(Items.BREAD, 16) };
        for (int i = 0; i < goods.length; i++) box.setItem(i, goods[i]);
        box.setChanged();
        Villages.forgetStores(id);
        Quarry.openForTests(level, v, new Quarry.Site(c, Quarry.START, true));
        Quarry.Site s1 = Quarry.site(id);
        helper.assertTrue(s1 != null && StoneYard.site(id) != null, "a quarry and its yard");
        int planks0 = Market.stock(level, id, s -> s.is(ItemTags.PLANKS));
        helper.assertTrue(StoneYard.layOutForTests(level, v, false), "the yard laid out by its hands");
        Kit.Expect ok = new Kit.Expect();
        ok.that(StoneYard.fittedForTests(level, v), "the yard fitted out of the stores");
        ok.that(Market.stock(level, id, s -> s.is(ItemTags.PLANKS)) < planks0, "the yard's fittings paid for: planks "
            + planks0 + " -> " + Market.stock(level, id, s -> s.is(ItemTags.PLANKS)));
        // Somebody standing where the second stage's fence wants a post, so that stage's fence is not all up when the pit grows
        // again: the case that left a ring behind for good.
        Quarry.Site s2 = Quarry.withForTests(s1, s1.size() + Quarry.WIDER, 2, 0, 0);
        BlockPos block = null;
        for (BlockPos p : Quarry.ringForTests(level, s2, false)) if (block == null || p.getX() > block.getX()) block = p;
        ArmorStand stand = new ArmorStand(EntityType.ARMOR_STAND, level);
        stand.moveTo(block.getX() + 0.5, block.getY(), block.getZ() + 0.5);
        level.addFreshEntity(stand);
        Kit.log("[VT] qt01 quarry " + c.toShortString() + ", a stand in the way of stage 2's fence at " + block.toShortString());

        List<String> stages = new ArrayList<>();
        int[] phase = { 0 };
        int[] tick = { 0 };
        long day0 = level.getDayTime() / 24000L;
        ItemEntity[] dropped = new ItemEntity[1];
        helper.onEachTick(() -> {
            tick[0]++;
            Quarry.Site s = Quarry.site(id);
            if (s == null) { phase[0] = -1; helper.fail("the quarry closed: " + Villages.news(id)); return; }
            if (phase[0] == 0) {
                // Days of work, a few hundred blocks a tick; a day goes by every other tick. Once the shaft is begun, that stage
                // cut out and no further (lengthened out past the test's hill, the pit would have nothing more to cut).
                boolean shaft = s.deep() > 0;
                int got = shaft ? Quarry.cutStageForTests(level, v, 250) : Quarry.cutForTests(level, v, 250);
                Quarry.Site n = Quarry.site(id);
                if (n == null) return;
                String st = n.stage() + ":" + n.size() + "/" + n.deep();
                if (stages.isEmpty() || !stages.get(stages.size() - 1).equals(st)) {
                    stages.add(st);
                    Kit.log("[VT] qt01 " + Quarry.stageWords(level, n) + " at tick " + tick[0] + "; old fences remembered " + Quarry.oldFencesForTests(id));
                }
                if (n.stage() >= 3 && stand.isAlive()) stand.discard();
                if (tick[0] % 2 == 0) level.setDayTime(level.getDayTime() + 24000L);
                if (shaft && got == 0 || tick[0] > 160) {
                    phase[0] = 1;
                    tick[0] = 0;
                    if (stand.isAlive()) stand.discard();
                    // The quarry's own rounds by day from here: something dropped in the pit, for its hands to pick up.
                    level.setDayTime((level.getDayTime() / 24000L) * 24000L + 2000L);
                    first.keepTradeForTests();
                    first.setJob(StationTask.MINE);
                    first.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
                    Ledger.note(id, "quarry.men", first.getStringUUID());
                    BlockPos in = new BlockPos(n.centre().getX() + 4, n.centre().getY() + 2, n.centre().getZ() - 4);
                    dropped[0] = new ItemEntity(level, in.getX() + 0.5, in.getY(), in.getZ() + 0.5, new ItemStack(Items.FLINT, 3));
                    level.addFreshEntity(dropped[0]);
                }
                return;
            }
            if (phase[0] == 1) {
                if (dropped[0].isAlive() && tick[0] < 900) return;
                phase[0] = 2;
                Quarry.fenceForTests(level, v);
                Kit.log("[VT] qt01 the dropped flint " + (dropped[0].isAlive() ? "still lying" : "picked up") + " after " + tick[0] + " ticks; stages " + stages);
                long days = level.getDayTime() / 24000L - day0;
                ok.that(s.stage() >= 4 && stages.size() >= 3, "worked over several stages: " + stages);
                ok.that(StoneYard.fittedForTests(level, v), "the yard fitted out of the stores");
                ok.that(days >= 3, "over several days: " + days);
                ok.that(!dropped[0].isAlive(), "what was dropped in the pit picked up into the stores");
                ok.that(Quarry.oldFencesForTests(id) == 0, "every old stage's fence taken down: " + Quarry.oldFencesForTests(id) + " left");
                check(level, v, s, ok, "worked");
                // Closed, as when the town grows out to it: its yard goes with it, its sign back into the stores.
                StoneYard.Site yard = StoneYard.site(id);
                BlockPos oldSign = new BlockPos(yard.centre().getX(), yard.centre().getY(), yard.centre().getZ());
                int signs0 = Market.stock(level, id, x -> x.is(ItemTags.SIGNS));
                Quarry.closeForTests(level, v, "the town has grown out to it");
                int signs1 = Market.stock(level, id, x -> x.is(ItemTags.SIGNS));
                ok.that(StoneYard.site(id) == null, "the yard forgotten with its quarry");
                ok.that(signs(level, oldSign, 12) == 0, "nothing of the old yard left standing: " + signs(level, oldSign, 12) + " signs by it");
                ok.that(signs1 == signs0 + 1, "its sign back in the stores: " + signs0 + " -> " + signs1);
                ok.that(Market.stock(level, id, x -> x.is(Items.FURNACE)) >= 1 && Market.stock(level, id, x -> x.is(ItemTags.WOODEN_FENCES)) >= 20,
                    "its fittings back in the stores");
                // The next quarry beside the old one: its yard laid, the same sign put up again, one only.
                BlockPos c2 = new BlockPos(cx + 2, rim, cz - 2);
                Quarry.openForTests(level, v, new Quarry.Site(c2, Quarry.START, true));
                StoneYard.layOutForTests(level, v, false);
                ok.that(Market.stock(level, id, x -> x.is(ItemTags.SIGNS)) == signs1 - 1, "the stores' sign put up at the new yard");
                ok.that(signs(level, c2, 40) == 1, "one sign by the quarry: " + signs(level, c2, 40));
                Quarry.standDownForTests(true);
                Quarry.widestForTests(Quarry.WIDEST);
                if (!ok.clean()) helper.fail(ok.summary());
                helper.succeed();
            }
        });
    }

    /** The signs within so far of a spot (any height near). */
    private static int signs(ServerLevel level, BlockPos at, int r) {
        int n = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = at.getX() - r; x <= at.getX() + r; x++) for (int z = at.getZ() - r; z <= at.getZ() + r; z++) for (int y = at.getY() - 6; y <= at.getY() + 10; y++) {
            if (level.getBlockEntity(p.set(x, y, z)) instanceof SignBlockEntity) n++;
        }
        return n;
    }

    /** Everything a tidy quarry is, in and round the pit (its box and twenty-four blocks round it). */
    static void check(ServerLevel level, Villages.Village v, Quarry.Site s, Kit.Expect ok, String when) {
        int[] b = Quarry.boxForTests(s);
        int rim = s.centre().getY(), bottom = Quarry.bottomForTests(level, s);
        Set<BlockPos> ring = Quarry.ringForTests(level, s, false), lights = Quarry.ringForTests(level, s, true);
        StoneYard.Site yard = StoneYard.site(v.id());
        int signs = 0, strayFence = 0, strayLight = 0, floating = 0, logs = 0;
        List<String> at = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int m = 24;
        for (int x = b[0] - m; x <= b[2] + m; x++) {
            for (int z = b[1] - m; z <= b[3] + m; z++) {
                boolean inYard = yard != null && Math.abs(x - yard.centre().getX()) <= StoneYard.HALF_W + 2 && Math.abs(z - yard.centre().getZ()) <= StoneYard.HALF_W + 2;
                boolean inPit = x >= b[0] - 2 && x <= b[2] + 2 && z >= b[1] - 2 && z <= b[3] + 2;
                for (int y = (inPit ? bottom - 1 : rim - 4); y <= rim + 12; y++) {
                    BlockState st = level.getBlockState(p.set(x, y, z));
                    if (st.isAir()) continue;
                    if (level.getBlockEntity(p) instanceof SignBlockEntity) signs++;
                    if ((st.is(net.minecraft.tags.BlockTags.WOODEN_FENCES) || st.is(net.minecraft.tags.BlockTags.FENCE_GATES)) && !ring.contains(p) && !inYard) {   // [organic3] the yard's own fence is of the town's wood
                        strayFence++;
                        if (at.size() < 8) at.add("fence " + p.toShortString());
                    }
                    if ((st.is(Blocks.LANTERN) || st.is(Blocks.TORCH)) && level.getBlockState(p.below()).is(BlockTags.FENCES) && !lights.contains(p) && !inYard) {
                        strayLight++;
                        if (at.size() < 8) at.add("light " + p.toShortString());
                    }
                    if (inPit && y > rim && (st.is(BlockTags.LOGS) || st.is(BlockTags.LEAVES))) logs++;
                    // Floating: a block with nothing round it at all.
                    if (inPit && !st.canBeReplaced()) {
                        boolean alone = true;
                        for (Direction d : Direction.values()) {
                            BlockState o = level.getBlockState(p.immutable().relative(d));
                            if (!o.isAir() && !o.canBeReplaced()) { alone = false; break; }
                        }
                        if (alone && !st.is(Blocks.TORCH) && !st.is(Blocks.WALL_TORCH)) {
                            floating++;
                            if (at.size() < 8) at.add("floating " + st.getBlock().getName().getString() + " " + p.toShortString());
                        }
                    }
                }
            }
        }
        AABB area = new AABB(b[0] - m, rim - 40, b[1] - m, b[2] + m + 1, rim + 16, b[3] + m + 1);
        List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, area, e -> e.isAlive());
        Kit.log("[VT] qt01 " + when + ": " + Quarry.stageWords(level, s) + "; ring " + ring.size() + " blocks, " + lights.size() + " lights; signs " + signs
            + ", stray fences " + strayFence + ", stray lights " + strayLight + ", floating " + floating + ", tree left " + logs + ", items " + items.size() + " " + at);
        ok.that(signs <= 1, when + ": no more than the yard's one sign in and round the quarry: " + signs);
        ok.that(strayFence == 0, when + ": no fence outside the stage's ring: " + strayFence + " " + at);
        ok.that(strayLight == 0, when + ": no lantern or torch on a post that is not one of the ring's lights: " + strayLight + " " + at);
        ok.that(floating == 0, when + ": nothing floating in the air over the pit: " + floating + " " + at);
        ok.that(logs == 0, when + ": the tree in the pit's way felled whole, not its crown left hanging: " + logs + " blocks of it");
        ok.that(items.isEmpty(), when + ": nothing dropped lying about: " + items.stream().map(e -> e.getItem().toString() + "@" + e.blockPosition().toShortString()).toList());
        // The lanterns evenly round the rim: never two lit posts side by side.
        int touching = 0;
        for (BlockPos l : lights) for (BlockPos o : lights) if (l != o && Math.abs(l.getX() - o.getX()) + Math.abs(l.getZ() - o.getZ()) == 1 && l.getY() == o.getY()) touching++;
        ok.that(touching == 0, when + ": the lanterns spaced along the fence, none side by side: " + touching / 2 + " pairs");
    }
}
