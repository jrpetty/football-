package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.block.StorehouseBlock;
import com.jrpetty.mcassistant.block.StorehouseBlockEntity;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Belonging;
import com.jrpetty.mcassistant.entity.Business;
import com.jrpetty.mcassistant.entity.Businesses;
import com.jrpetty.mcassistant.entity.Careers;
import com.jrpetty.mcassistant.entity.Enterprise;
import com.jrpetty.mcassistant.entity.JobAdverts;
import com.jrpetty.mcassistant.entity.JobCards;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.PayTerms;
import com.jrpetty.mcassistant.entity.PlayerFarms;
import com.jrpetty.mcassistant.entity.PlayerHiring;
import com.jrpetty.mcassistant.entity.PlayerJobs;
import com.jrpetty.mcassistant.entity.PlayerLife;
import com.jrpetty.mcassistant.entity.Provenance;
import com.jrpetty.mcassistant.entity.ShiftRole;
import com.jrpetty.mcassistant.entity.Shifts;
import com.jrpetty.mcassistant.entity.Standing;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.WorkLife;
import com.jrpetty.mcassistant.entity.WorkShifts;
import com.jrpetty.mcassistant.entity.WorkWay;
import com.jrpetty.mcassistant.entity.WorkWorth;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.WorkMath;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * [worth93] A player's work: that it is told and remembered for what it did, and that nobody is out of pocket or out of a job
 * for want of any.
 *
 * <ul>
 * <li><b>ww01</b>: days with no work to be had are not missed days; days with work, and none done, still are.</li>
 * <li><b>ww02</b>: wages a firm can't find are written down, owed, and paid out of the first coin it has.</li>
 * <li><b>ww03</b>: makings lent on trust to a player with no coin; brought back, the deposit comes back too; not brought back,
 *     no more trust for a week.</li>
 * <li><b>ww04</b>: a farm shift told in goods and meals, in the town's record, and remembered by the folk who saw it.</li>
 * <li><b>ww05</b>: a minute with nothing to do ends the shift with no black mark.</li>
 * <li><b>ww06</b>: Clock off on the Jobs page, and it works.</li>
 * <li><b>ww07</b>: a daily job starts at its post, not across the town.</li>
 * <li><b>ww08</b>: the third step up can be reached, the first in a workshop pays more, and a good week wipes a strike.</li>
 * <li><b>ww09</b>: a hand with nothing at its own work is lent to the crops, and called back.</li>
 * <li><b>ww10</b>: the hand of the week, reckoned by the trade, a player's turn as well as a folk's.</li>
 * </ul>
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class WorkWorthGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 74000;

    private record Town(UUID id, Villages.Village v, BlockPos heart, StorehouseBlockEntity store, List<VillageFolkEntity> folk) {}

    private static Town town(GameTestHelper helper, int x, int n) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Kit.noLeftoverPlayers(level);
        Shifts.resetForTests();
        WorkShifts.resetForTests();
        PlayerFarms.resetForTests();
        PlayerHiring.resetForTests();
        level.setDayTime(2000L);
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        List<VillageFolkEntity> folk = new ArrayList<>();
        VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(first != null, "a village");
        first.ensurePersona();
        folk.add(first);
        UUID id = first.ownerId();
        for (int i = 1; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart.south(2 + (i % 5)).east(i / 5), 0.0F);
            helper.assertTrue(f != null && id.equals(f.ownerId()), "folk " + i);
            f.ensurePersona();
            f.setJob(StationTask.NONE);
            folk.add(f);
        }
        StorehouseBlockEntity store = storehouse(helper, level, heart, 8, 8);
        for (BlockPos p : Villages.storeChests(level, id)) {
            if (level.getBlockEntity(p) instanceof ChestBlockEntity c && c != (Object) store) {
                c.clearContent();
                level.removeBlock(p, false);
            }
        }
        Villages.forgetStores(id);
        Villages.ageForTests(id, Villages.Age.IRON);
        Ledger.addCoins(id, 400);
        return new Town(id, Villages.get(id), heart, store, folk);
    }

    private static StorehouseBlockEntity storehouse(GameTestHelper helper, ServerLevel level, BlockPos heart, int dx, int dz) {
        BlockPos origin = Kit.surface(level, heart.getX() + dx, heart.getZ() + dz);
        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-1, 0, -1), origin.offset(3, 4, 3))) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
        net.minecraft.world.level.block.state.BlockState unit = StorehouseBlock.loose();
        StorehouseBlock.hintFront(Direction.SOUTH);
        try {
            for (int y = 0; y < 3; y++) for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) level.setBlock(origin.offset(x, y, z), unit, 3);
        } finally {
            StorehouseBlock.hintFront(null);
        }
        BlockPos door = origin.offset(StorehouseBlock.doorOffset(Direction.SOUTH));
        helper.assertTrue(level.getBlockEntity(door) instanceof StorehouseBlockEntity s && s.isStore(), "a storehouse stands");
        return (StorehouseBlockEntity) level.getBlockEntity(door);
    }

    private static void fill(UUID id, StorehouseBlockEntity store, ItemStack... goods) {
        for (ItemStack g : goods) {
            ItemStack left = g.copy();
            while (!left.isEmpty()) {
                int slot = -1;
                for (int i = 0; i < store.getContainerSize(); i++) if (store.getItem(i).isEmpty()) { slot = i; break; }
                if (slot < 0) break;
                store.setItem(slot, left.split(left.getMaxStackSize()));
            }
        }
        store.setChanged();
        Villages.forgetStock();
        Villages.forgetStores(id);
        com.jrpetty.mcassistant.entity.Budget.forget(id);
    }

    private static ServerPlayer player(GameTestHelper helper, Town t, BlockPos at, int coins) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.getAbilities().instabuild = false;
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        p.getInventory().clearContent();
        if (coins > 0) p.getInventory().add(new ItemStack(McAssistantMod.VILLAGE_COIN.get(), coins));
        for (VillageFolkEntity f : t.folk()) f.persona().feelFor(p.getUUID(), p.getGameProfile().getName(), 60);
        Standing.stir(t.id(), p.getUUID());
        return p;
    }

    private static int carried(ServerPlayer p, Predicate<ItemStack> what) {
        int n = 0;
        for (ItemStack s : p.getInventory().items) if (!s.isEmpty() && what.test(s)) n += s.getCount();
        return n;
    }

    private static int coins(ServerPlayer p) {
        return carried(p, s -> s.is(McAssistantMod.VILLAGE_COIN.get()));
    }

    private static long day(ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    private static boolean pageHas(CompoundTag page, String t, String text) {
        ListTag bl = page.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < bl.size(); i++) {
            CompoundTag b = bl.getCompound(i);
            if (!b.getString("t").equals(t)) continue;
            String s = b.getString("text") + b.getString("title") + b.getString("l");
            if (s.contains(text)) return true;
        }
        return false;
    }

    private static void backdate(ServerPlayer p, long since) {
        CompoundTag root = p.getPersistentData().getCompound("mca_earning");
        CompoundTag j = root.getCompound("job");
        j.putLong("since", since);
        j.putLong("reviewed", since);
        root.put("job", j);
    }

    private static boolean button(CompoundTag page, String id) {
        return page.toString().contains("\"" + id + "\"");
    }

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "ww01_no_work_no_blame")
    public static void ww01_no_work_no_blame(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 8802000, 3);
        helper.runAtTickTime(5, () -> {
            ServerPlayer p = player(helper, t, t.heart(), 0);
            level.setDayTime(20 * 24000L + 2000L);
            long d0 = day(level) - 8;
            WorkLife.hireForTests(level, p, t.id(), "town:FARM", "The town's fields", "FARM", 8, false);
            for (long d = d0; d < day(level); d++) {
                WorkLife.dayForTests(p, d, 0, 7, true);
                WorkLife.workThereForTests(p, d, 300, 6000);                 // about all day, and nothing ripe
            }
            backdate(p, d0);
            String m1 = WorkLife.morningForTests(level, p, day(level));
            int stage1 = WorkLife.jobForTests(p).getInt("stage");
            for (long d = d0; d < day(level); d++) WorkLife.workThereForTests(p, d, 6000, 300);   // the same days, with work going
            backdate(p, d0);
            String m2 = WorkLife.morningForTests(level, p, day(level));
            int stage2 = WorkLife.jobForTests(p).getInt("stage");
            Kit.log("[VT] ww01 no work: '" + m1 + "' stage " + stage1 + "; work, and none done: '" + m2 + "' stage " + stage2);
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(stage1 == 0, "a week with no work to be had is nobody's fault: " + m1);
            helper.assertTrue(stage2 == 1, "a week of work left undone is still talked about: " + m2);
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "ww02_wages_owed")
    public static void ww02_wages_owed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 8806000, 4);
        helper.runAtTickTime(5, () -> {
            level.setDayTime(30 * 24000L + 2000L);
            Business b = Enterprise.foundForTests(level, t.v(), "greengrocer", t.folk().get(1));
            helper.assertTrue(b != null, "a firm");
            ServerPlayer p = player(helper, t, t.heart(), 0);
            WorkLife.hireForTests(level, p, t.id(), "firm:" + b.id, b.name, "FARM", 8, false);
            backdate(p, day(level) - 2);
            WorkLife.dayForTests(p, day(level) - 1, 9, 7, true);
            b.till = 0;
            b.account = -1_000_000;                                         // its trade credit used up, and nobody else to ask
            for (VillageFolkEntity f : t.folk()) f.spend(f.purse());
            Ledger.takeCoins(t.id(), Ledger.coins(t.id()));
            int treasury = Ledger.coins(t.id());
            int had = coins(p);
            String m1 = WorkLife.morningForTests(level, p, day(level));
            int got1 = coins(p) - had, owed1 = WorkLife.owedForTests(p);
            b.till = 100000;                                                // its luck turns
            String m2 = WorkLife.morningForTests(level, p, day(level) + 1);
            int got2 = coins(p) - had, owed2 = WorkLife.owedForTests(p);
            Kit.log("[VT] ww02 '" + m1 + "' got " + got1 + " owed " + owed1 + "; '" + m2 + "' got " + got2 + " owed " + owed2 + "; treasury " + treasury + " -> " + Ledger.coins(t.id()));
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(got1 + owed1 == 8, "every coin of the day's wage paid or owed: " + got1 + " + " + owed1);
            helper.assertTrue(owed1 > 0 && m1.contains("owed"), "what it couldn't find is said, and owed: " + m1);
            helper.assertTrue(got2 == 8 && owed2 == 0, "then paid in full: " + m2);
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "ww03_lent_on_trust")
    public static void ww03_lent_on_trust(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 8810000, 3);
        helper.runAtTickTime(5, () -> {
            fill(t.id(), t.store(), new ItemStack(Items.OAK_PLANKS, 64));
            com.jrpetty.mcassistant.entity.PriceIndex.setForTests(t.id(), new ItemStack(Items.OAK_LOG), 15.0);     // (planks are never dearer than the log they come from)
            com.jrpetty.mcassistant.entity.PriceIndex.setForTests(t.id(), new ItemStack(Items.OAK_PLANKS), 15.0);   // worth a coin or two, or there's nothing to put down
            ServerPlayer p = player(helper, t, t.store().getBlockPos().south(2), 0);      // not a coin on them
            String took = Shifts.take(p, t.id(), ShiftRole.CRAFT.id, false);
            Shifts.secondForTests(level, p);
            boolean loaded = Shifts.useForTests(level, p, t.store().getBlockPos());
            int planks = carried(p, s -> s.is(Items.OAK_PLANKS));
            Shifts.endForTests(level, p);                                   // the makings still in the pack: all back
            boolean blamed1 = Belonging.townForTests(p.getUUID(), t.id()).contains("untrusted");
            int back = carried(p, s -> s.is(Items.OAK_PLANKS));
            // With coin this time: the deposit down, the makings brought back, the deposit back.
            p.getInventory().add(new ItemStack(McAssistantMod.VILLAGE_COIN.get(), 20));
            Shifts.take(p, t.id(), ShiftRole.CRAFT.id, false);
            Shifts.secondForTests(level, p);
            Shifts.useForTests(level, p, t.store().getBlockPos());
            int mid = coins(p);
            Shifts.endForTests(level, p);
            int after = coins(p);
            // On trust again, and the makings gone.
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) p.getInventory().setItem(i, ItemStack.EMPTY);
            Shifts.take(p, t.id(), ShiftRole.CRAFT.id, false);
            Shifts.secondForTests(level, p);
            Shifts.useForTests(level, p, t.store().getBlockPos());
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) p.getInventory().setItem(i, ItemStack.EMPTY);
            Shifts.endForTests(level, p);
            boolean blamed2 = Belonging.townForTests(p.getUUID(), t.id()).contains("untrusted");
            Shifts.take(p, t.id(), ShiftRole.CRAFT.id, false);
            Shifts.secondForTests(level, p);
            Shifts.useForTests(level, p, t.store().getBlockPos());
            int none = carried(p, s -> s.is(Items.OAK_PLANKS));
            Shifts.endForTests(level, p);
            Kit.log("[VT] ww03 took '" + took + "' loaded " + loaded + " planks " + planks + " left " + back + " blamed " + blamed1 + "; coins 20 -> " + mid + " -> " + after
                + "; lost: blamed " + blamed2 + ", then lent " + none);
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(took.isEmpty() && loaded && planks == 8, "the makings lent with no coin down");
            helper.assertTrue(back == 0 && !blamed1, "brought back whole: no harm done");
            helper.assertTrue(mid < 20 && after == 20, "the deposit back with the makings: " + mid + " -> " + after);
            helper.assertTrue(blamed2 && none == 0, "a load never returned: no more on trust");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "ww04_what_it_did")
    public static void ww04_what_it_did(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 8814000, 5);
        helper.runAtTickTime(5, () -> {
            BlockPos farm = t.heart().east(14).south(14);
            Ledger.built(t.id(), "farm", farm, Direction.NORTH);
            List<BlockPos> plots = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                BlockPos plot = Kit.surface(level, farm.getX() + 2 + i, farm.getZ() + 2);
                level.setBlock(plot.below(), Blocks.FARMLAND.defaultBlockState(), 3);
                level.setBlock(plot, ((CropBlock) Blocks.WHEAT).getStateForAge(7), 3);
                plots.add(plot);
            }
            ServerPlayer p = player(helper, t, plots.get(1).north(2), 0);
            VillageFolkEntity mate = t.folk().get(2);
            mate.teleportTo(p.getX() + 2, p.getY(), p.getZ());
            String took = Shifts.take(p, t.id(), ShiftRole.FARM.id, false);
            Shifts.secondForTests(level, p);
            int cut = 0;
            for (BlockPos plot : plots) {
                if (Shifts.taskForTests(p) == null) Shifts.secondForTests(level, p);
                p.gameMode.destroyBlock(plot);
                level.setBlock(plot, Blocks.WHEAT.defaultBlockState(), 3);
                com.jrpetty.mcassistant.entity.ShiftTasks.onPlace(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                    net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, plot), level.getBlockState(plot.below()), p));
                cut++;
                Shifts.secondForTests(level, p);
            }
            int[] st = Shifts.stateForTests(p);
            List<String> lines = WorkWorth.linesForTests(level, p);
            int before = mate.persona().affinity(p.getUUID());
            Shifts.endForTests(level, p);
            List<String> record = WorkWorth.recordForTests(p.getUUID(), t.id());
            String knows = com.jrpetty.mcassistant.entity.Witness.knownForTests(mate, p.getUUID());
            Kit.log("[VT] ww04 took '" + took + "' cut " + cut + " state " + java.util.Arrays.toString(st) + " | " + lines + " | " + record + " | feeling " + before + " -> "
                + mate.persona().affinity(p.getUUID()) + " knows " + knows);
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(took.isEmpty() && st != null && st[0] >= 2, "plots harvested and planted again: " + java.util.Arrays.toString(st));
            helper.assertTrue(!lines.isEmpty() && lines.get(0).contains("Into the stores") && lines.get(0).toLowerCase().contains("wheat"), "told in goods: " + lines);
            helper.assertTrue(!record.isEmpty() && record.get(0).contains("1 shift"), "in the town's record: " + record);
            helper.assertTrue(knows.contains("WORKED"), "a neighbour who saw it remembers: " + knows);
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "ww05_nothing_to_do")
    public static void ww05_nothing_to_do(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 8818000, 3);
        helper.runAtTickTime(5, () -> {
            BlockPos farm = t.heart().east(14).south(14);
            Ledger.built(t.id(), "farm", farm, Direction.NORTH);
            BlockPos plot = Kit.surface(level, farm.getX() + 2, farm.getZ() + 2);
            level.setBlock(plot.below(), Blocks.FARMLAND.defaultBlockState(), 3);
            level.setBlock(plot, ((CropBlock) Blocks.WHEAT).getStateForAge(7), 3);
            ServerPlayer p = player(helper, t, plot.north(2), 0);
            int ends = 0;
            String took = "";
            for (int i = 0; i < 4; i++) {                                   // three dry shifts running used to be the sack
                level.setBlock(plot, ((CropBlock) Blocks.WHEAT).getStateForAge(7), 3);
                com.jrpetty.mcassistant.entity.ShiftTasks.resetForTests();
                took += Shifts.take(p, t.id(), ShiftRole.FARM.id, true) + ";";
                level.setBlock(plot, Blocks.AIR.defaultBlockState(), 3);
                com.jrpetty.mcassistant.entity.ShiftTasks.resetForTests();
                Shifts.dryForTests(p, 1300);
                Shifts.secondForTests(level, p);
                if (Shifts.stateForTests(p) == null) ends++;
            }
            String kept = Shifts.standingForTests(p);
            Kit.log("[VT] ww05 took '" + took + "' ended " + ends + " of 4, standing job " + kept);
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(ends == 4, "a shift with nothing to do is called off");
            helper.assertTrue(ShiftRole.FARM.id.equals(kept), "and nobody is let go for it: " + kept);
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "ww06_clock_off")
    public static void ww06_clock_off(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 8822000, 3);
        helper.runAtTickTime(5, () -> {
            fill(t.id(), t.store(), new ItemStack(Items.OAK_PLANKS, 64));
            ServerPlayer p = player(helper, t, t.store().getBlockPos().south(2), 5);
            PlayerLife.open(p, "jobs", null);
            boolean before = button(PlayerLife.pageForTests(p), "clockoff");
            Shifts.take(p, t.id(), ShiftRole.CRAFT.id, false);
            PlayerLife.open(p, "jobs", null);
            boolean during = button(PlayerLife.pageForTests(p), "clockoff");
            PlayerLife.act(p, "jobs", "clockoff", new CompoundTag());
            boolean off = Shifts.stateForTests(p) == null;
            Kit.log("[VT] ww06 clock-off button before " + before + ", on shift " + during + "; pressed: off " + off + " '" + PlayerLife.messageForTests(p) + "'");
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(!before && during, "a Clock off button while on shift, and only then");
            helper.assertTrue(off, "pressed, the shift ends");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "ww07_starts_at_the_post")
    public static void ww07_starts_at_the_post(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 8826000, 3);
        helper.runAtTickTime(5, () -> {
            fill(t.id(), t.store(), new ItemStack(Items.OAK_PLANKS, 64));
            BlockPos store = t.store().getBlockPos();
            ServerPlayer p = player(helper, t, store.south(2), 5);
            Shifts.take(p, t.id(), ShiftRole.CRAFT.id, true);
            Shifts.endForTests(level, p);
            level.setDayTime(level.getDayTime() + 24000L);
            BlockPos far = Kit.surface(level, store.getX() - 40, store.getZ());
            p.teleportTo(far.getX() + 0.5, far.getY(), far.getZ() + 0.5);
            Shifts.dueForTests(level, p);
            boolean away = Shifts.stateForTests(p) != null;
            p.teleportTo(store.getX() + 0.5, store.getY(), store.getZ() + 2.5);
            Shifts.dueForTests(level, p);
            boolean there = Shifts.stateForTests(p) != null;
            Kit.log("[VT] ww07 across the town on shift " + away + "; at the post on shift " + there + " standing " + Shifts.standingForTests(p));
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(!away, "not clocked on from across the town");
            helper.assertTrue(there, "clocked on at the post");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "ww08_steps_up")
    public static void ww08_steps_up(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 8830000, 3);
        helper.runAtTickTime(5, () -> {
            ServerPlayer p = player(helper, t, t.heart(), 0);
            level.setDayTime(40 * 24000L + 2000L);
            WorkLife.hireForTests(level, p, t.id(), "town:SMITH", "The town's smithy", "SMITH", 10, false);
            CompoundTag j = p.getPersistentData().getCompound("mca_earning").getCompound("job");
            j.putInt("rank", 2);
            Shifts.xpForTests(p, ShiftRole.CRAFT, 100000);                  // as good as a hand gets
            String need = Careers.skillNeedForTests(level, p, day(level));
            int w0, w1;
            j.putInt("rank", 0);
            w0 = WorkLife.wageForTests(p);
            j.putInt("rank", 1);
            w1 = WorkLife.wageForTests(p);
            WorkLife.strikesForTests(p, 1);
            backdate(p, day(level) - 9);
            for (long d = day(level) - 6; d < day(level); d++) WorkLife.dayForTests(p, d, 9, 7, true);
            WorkLife.morningForTests(level, p, day(level));
            int strikes = WorkLife.jobForTests(p).getInt("strikes");
            Kit.log("[VT] ww08 the third step's skill: " + need + "; wage " + w0 + " -> " + w1 + "; strikes after a good week " + strikes);
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(need.startsWith("met"), "the best there is meets the top step: " + need);
            helper.assertTrue(w1 > w0, "a first step up is worth something: " + w0 + " -> " + w1);
            helper.assertTrue(strikes == 0, "a good week wipes a strike");
            helper.succeed();
        });
    }

    /**
     * [work97] A workshop hand with no makings to be had: lent to the ripe crops on the same shift after ten seconds, not
     * before; the plot done is a task of the shift's, said at its end; and the makings in again, it is back at its own work.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "ww09_lent_a_hand")
    public static void ww09_lent_a_hand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 8834000, 3);
        helper.runAtTickTime(5, () -> {
            fill(t.id(), t.store(), new ItemStack(Items.OAK_PLANKS, 64));
            ServerPlayer p = player(helper, t, t.store().getBlockPos().south(2), 5);
            String took = Shifts.take(p, t.id(), ShiftRole.CRAFT.id, false);
            t.store().clearContent();
            fill(t.id(), t.store());
            BlockPos farm = t.heart().east(14).south(14);
            Ledger.built(t.id(), "farm", farm, Direction.NORTH);
            BlockPos plot = Kit.surface(level, farm.getX() + 2, farm.getZ() + 2);
            level.setBlock(plot.below(), Blocks.FARMLAND.defaultBlockState(), 3);
            level.setBlock(plot, ((CropBlock) Blocks.WHEAT).getStateForAge(7), 3);
            com.jrpetty.mcassistant.entity.ShiftTasks.resetForTests();
            Shifts.secondForTests(level, p);
            String early = Shifts.taskForTests(p);
            Shifts.dryForTests(p, 300);
            Shifts.secondForTests(level, p);
            String lent = Shifts.taskForTests(p);
            String aim = Shifts.hudForTests(p).getString("aim");
            p.teleportTo(plot.getX() + 0.5, plot.getY(), plot.getZ() - 1.5);
            p.gameMode.destroyBlock(plot);
            level.setBlock(plot, Blocks.WHEAT.defaultBlockState(), 3);
            com.jrpetty.mcassistant.entity.ShiftTasks.onPlace(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, plot), level.getBlockState(plot.below()), p));
            int[] st = Shifts.stateForTests(p);
            List<String> lines = WorkWorth.linesForTests(level, p);
            fill(t.id(), t.store(), new ItemStack(Items.OAK_PLANKS, 64));
            com.jrpetty.mcassistant.entity.ShiftTasks.resetForTests();
            Shifts.secondForTests(level, p);
            String own = Shifts.taskForTests(p);
            String after = Shifts.hudForTests(p).getString("aim");
            Shifts.endForTests(level, p);
            Kit.log("[VT] ww09 took '" + took + "'; at once: " + early + "; ten seconds on: " + lent + " (" + aim + "); state " + java.util.Arrays.toString(st) + " | " + lines
                + " | the planks in: " + own + " (" + after + ")");
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(took.isEmpty() && early == null, "nothing to make: not lent the same second: " + took + ", " + early);
            helper.assertTrue(lent != null && lent.contains("Harvest") && aim.startsWith("Lending a hand"), "lent to the crops: " + lent + " / " + aim);
            helper.assertTrue(st != null && st[0] == 1, "a task of the shift's: " + java.util.Arrays.toString(st));
            helper.assertTrue(lines.stream().anyMatch(l -> l.contains("lent a hand")), "said at the end: " + lines);
            helper.assertTrue(own != null && !own.contains("Harvest") && !after.startsWith("Lending"), "back at its own work: " + own);
            helper.succeed();
        });
    }

    /**
     * [work97] The hand of the week: on a Monday the farmer who did twice its mates' work is named, not the miner whose trade
     * earns more by the block; the week after it rests, and a player of the register with five good shifts is named, given the
     * purse and greeted for it. A town of three names nobody.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "ww10_hand_of_week")
    public static void ww10_hand_of_week(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, 8838000, 8);
        helper.runAtTickTime(5, () -> {
            for (int i = 0; i < 8; i++) t.folk().get(i).setJob(i < 4 ? StationTask.FARM : StationTask.MINE);
            level.setDayTime(8 * 24000L + 2000L);                           // the second week
            int[] did = { 40, 100, 45, 40, 400, 420, 380, 410 };
            for (int i = 0; i < 8; i++) com.jrpetty.mcassistant.entity.HandOfWeek.workedForTests(t.folk().get(i), did[i]);
            ServerPlayer p = player(helper, t, t.heart(), 0);
            String joined = Belonging.register(p, t.v());
            level.setDayTime(14 * 24000L + 200L);
            VillageFolkEntity best = t.folk().get(1);
            int purse = best.purse(), till = Ledger.coins(t.id());
            com.jrpetty.mcassistant.entity.HandOfWeek.morningForTests(level, t.v(), 14);
            com.jrpetty.mcassistant.entity.HandOfWeek.morningForTests(level, t.v(), 14);     // once only
            String first = com.jrpetty.mcassistant.entity.HandOfWeek.namedForTests(t.id());
            int purse1 = best.purse(), till1 = Ledger.coins(t.id());
            // The next week: the same farmer the best of the folk, and the player's five shifts.
            level.setDayTime(16 * 24000L + 2000L);
            for (int i = 0; i < 8; i++) com.jrpetty.mcassistant.entity.HandOfWeek.workedForTests(t.folk().get(i), did[i]);
            com.jrpetty.mcassistant.entity.HandOfWeek.shiftsForTests(p, t.id(), 16, 5, 4.5);
            level.setDayTime(21 * 24000L + 200L);
            int had = coins(p);                                             // (what a town gives a new neighbour is not the purse)
            com.jrpetty.mcassistant.entity.HandOfWeek.morningForTests(level, t.v(), 21);
            String second = com.jrpetty.mcassistant.entity.HandOfWeek.namedForTests(t.id());
            int got = coins(p) - had;
            // The week after, with nobody's shifts but the folk's: neither of the two again.
            level.setDayTime(23 * 24000L + 2000L);
            for (int i = 0; i < 8; i++) com.jrpetty.mcassistant.entity.HandOfWeek.workedForTests(t.folk().get(i), did[i]);
            level.setDayTime(28 * 24000L + 200L);
            com.jrpetty.mcassistant.entity.HandOfWeek.morningForTests(level, t.v(), 28);
            String third = com.jrpetty.mcassistant.entity.HandOfWeek.namedForTests(t.id());
            Kit.log("[VT] ww10 joined '" + joined + "'; week 1: " + first + ", purse " + purse + " -> " + purse1 + ", treasury " + till + " -> " + till1 + "; week 2: " + second
                + ", the player has " + got + "; week 3: " + third);
            Kit.noLeftoverPlayers(level);
            helper.assertTrue(first.startsWith(best.displayNameCap() + "|folk"), "the farmer with twice its mates' work: " + first);
            helper.assertTrue(purse1 == purse + 5 && till1 == till - 5, "five coins out of the treasury, once: " + purse + " -> " + purse1 + ", " + till + " -> " + till1);
            helper.assertTrue(second.contains("|player|5 good shifts"), "the player's week: " + second);
            helper.assertTrue(got == 5, "and the purse: " + got);
            helper.assertTrue(third.contains("|folk|") && !third.startsWith(best.displayNameCap() + "|"), "somebody else's turn: " + third);
            helper.succeed();
        });
    }
}
