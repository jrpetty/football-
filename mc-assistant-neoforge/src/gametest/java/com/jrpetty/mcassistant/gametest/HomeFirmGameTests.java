package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.Business;
import com.jrpetty.mcassistant.entity.BusinessBooks;
import com.jrpetty.mcassistant.entity.Businesses;
import com.jrpetty.mcassistant.entity.Enterprise;
import com.jrpetty.mcassistant.entity.FirmHands;
import com.jrpetty.mcassistant.entity.Homes;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.OwnHomes;
import com.jrpetty.mcassistant.entity.PlayerFamily;
import com.jrpetty.mcassistant.entity.PlayerShops;
import com.jrpetty.mcassistant.entity.Premises;
import com.jrpetty.mcassistant.entity.ShopKeepers;
import com.jrpetty.mcassistant.entity.Showcase;
import com.jrpetty.mcassistant.entity.Stockroom;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Witness;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * [home95] [firm95] A player's home and a player's firm: theirs, and left theirs by the town.
 *
 * <ul>
 * <li><b>hf01</b>: wed to a folk, the player's house is where the family lives: on its books, no rent, never let over their heads.</li>
 * <li><b>hf02</b>: a house the player built goes on the town's books once it is one (walls, a roof, a door, a bed), and once only.</li>
 * <li><b>hf03</b>: two shops of one owner's, each with its own keeper.</li>
 * <li><b>hf04</b>: a slow firm of a player's is not shut and not repriced: its owner is told what is wrong.</li>
 * <li><b>hf05</b>: an owner with a partner puts coin and goods into their own firm, the shares left alone.</li>
 * <li><b>hf06</b>: a firm moved into premises trades from there, and pays the town no rent besides.</li>
 * <li><b>hf07</b>: a folk given a job knows who gave it; one asked about trade by an owner speaks of the owner's.</li>
 * </ul>
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class HomeFirmGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 78000;

    private static Business firm(ServerLevel level, PropertyKit.T t, String kind, ServerPlayer p) {
        Business b = Enterprise.foundForTests(level, t.v(), kind, null);
        b.owners.clear();
        b.owners.add(new Business.Stake(Business.Holder.PLAYER, p.getUUID(), p.getGameProfile().getName(), Business.WHOLE));
        return b;
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "hf01_family_home")
    public static void hf01_family_home(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 8952000, Z, 4, 40);
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            BlockPos mine = PropertyKit.house(level, t.id(), t.heart().offset(20, 0, 0)), theirs = PropertyKit.house(level, t.id(), t.heart().offset(-20, 0, 0));
            ServerPlayer p = PropertyKit.player(helper, t.heart(), 40);
            PropertyKit.citizen(t, p);
            VillageFolkEntity f = t.folk().get(1);
            Homes.liveForTests(t.id(), theirs, List.of(f), Homes.Tenure.RENTED, null, "");
            Homes.liveForTests(t.id(), mine, List.of(), Homes.Tenure.PLAYER, p.getUUID(), p.getGameProfile().getName());
            f.life().partnerWith(p.getUUID(), p.getGameProfile().getName());
            PlayerFamily.wed(level, t.id(), f.getUUID(), p.getUUID());
            PlayerFamily.roofForTests(level, t.v(), p);
            ok.that(Homes.membersForTests(t.id(), mine).contains(f.getUUID()), "the spouse lives in the player's house");
            ok.that(!Homes.membersForTests(t.id(), theirs).contains(f.getUUID()), "and no more in their old one");
            String let = Homes.playerLets(level, p, 3);
            ok.that(let.contains("family"), "it can't be let over their heads: " + let);
            for (int i = 0; i < 3; i++) { Homes.tickForTests(level, t.v()); Homes.paydayForTests(level, t.v()); }
            int[] terms = Homes.termsForTests(t.id(), mine);
            ok.that(Homes.membersForTests(t.id(), mine).contains(f.getUUID()), "still there after three paydays");
            ok.that(terms != null && terms[0] == 0 && terms[1] == 0, "no rent asked of them: " + java.util.Arrays.toString(terms));
            PropertyKit.finish(helper, ok);
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "hf02_own_house")
    public static void hf02_own_house(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 8956000, Z, 3, 40);
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            BlockPos c = t.heart().offset(24, 0, 4);
            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int y = 0; y <= 3; y++) {
                boolean wall = Math.abs(dx) == 3 || Math.abs(dz) == 3 || y == 3;
                if (wall) level.setBlock(c.offset(dx, y, dz), Blocks.OAK_PLANKS.defaultBlockState(), 2);
            }
            ServerPlayer p = PropertyKit.player(helper, c, 0);
            PropertyKit.citizen(t, p);
            String shut = OwnHomes.registerForTests(p, t.v());
            ok.that(shut.startsWith("!") && shut.contains("door"), "no door: " + shut);
            BlockPos d = c.offset(0, 0, 3);
            BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
            level.setBlock(d, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 2);
            level.setBlock(d.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
            String bare = OwnHomes.registerForTests(p, t.v());
            ok.that(bare.startsWith("!") && bare.contains("bed"), "no bed: " + bare);
            BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
            level.setBlock(c.offset(-2, 0, -1), bed.setValue(BedBlock.PART, BedPart.FOOT), 2);
            level.setBlock(c.offset(-2, 0, -2), bed.setValue(BedBlock.PART, BedPart.HEAD), 2);
            level.setBlock(c.offset(2, 0, -1), bed.setValue(BedBlock.PART, BedPart.FOOT), 2);
            level.setBlock(c.offset(2, 0, -2), bed.setValue(BedBlock.PART, BedPart.HEAD), 2);
            String said = OwnHomes.registerForTests(p, t.v());
            Kit.log("[VT] hf02 " + said);
            ok.that(!said.startsWith("!") && said.contains("2 beds"), "on the books: " + said);
            ok.that("PLAYER".equals(Homes.tenureForTests(t.id(), d)), "the player's: " + Homes.tenureForTests(t.id(), d));
            String again = OwnHomes.registerForTests(p, t.v());
            ok.that(again.startsWith("!") && again.contains("already"), "once only: " + again);
            for (int i = 0; i < 2; i++) { Homes.tickForTests(level, t.v()); Homes.paydayForTests(level, t.v()); }
            ok.that("PLAYER".equals(Homes.tenureForTests(t.id(), d)), "still on them two paydays on");
            VillageFolkEntity f = t.folk().get(1);
            f.life().partnerWith(p.getUUID(), p.getGameProfile().getName());
            PlayerFamily.wed(level, t.id(), f.getUUID(), p.getUUID());
            PlayerFamily.roofForTests(level, t.v(), p);
            ok.that(Homes.membersForTests(t.id(), d).contains(f.getUUID()), "and the spouse moves into it");
            PropertyKit.finish(helper, ok);
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "hf03_two_shops")
    public static void hf03_two_shops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 8960000, Z, 4, 40);
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            PlayerShops.resetForTests();
            ServerPlayer p = PropertyKit.player(helper, t.heart(), 40);
            PropertyKit.citizen(t, p);
            BlockPos a = t.heart().offset(16, 0, 0), b = t.heart().offset(-16, 0, 0);
            for (BlockPos at : new BlockPos[]{ a, b }) {
                level.setBlock(at, McAssistantMod.SHOP_COUNTER.get().defaultBlockState(), 3);
                PlayerShops.placed(level, at, p, true);
            }
            List<PlayerShops.Shop> all = PlayerShops.ofAll(t.id(), p.getUUID());
            ok.that(all.size() == 2, "two counters far apart, two shops: " + all.size());
            if (all.size() == 2) {
                VillageFolkEntity f = t.folk().get(1), g = t.folk().get(2);
                ShopKeepers.hireForTests(level, all.get(0), f);
                ShopKeepers.hireForTests(level, all.get(1), g);
                ok.that(FirmHands.keepsForTests(f).equals(all.get(0).key()), "the first keeps the first");
                ok.that(FirmHands.keepsForTests(g).equals(all.get(1).key()), "the second keeps the second");
                ok.that(Witness.knownForTests(g, p.getUUID()).contains("EMPLOYED"), "and knows who took them on");
            }
            PropertyKit.finish(helper, ok);
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "hf04_not_shut")
    public static void hf04_not_shut(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 8964000, Z, 4, 40);
        level.setDayTime(24000L * 60 + 7000);
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            Enterprise.autoForTests(false);
            try {
                ServerPlayer p = PropertyKit.player(helper, t.heart(), 40);
                PropertyKit.citizen(t, p);
                Business b = firm(level, t, "greengrocer", p);
                b.opened = Businesses.todayForTests(level) - 40;
                b.till = 20000;
                CompoundTag r = Enterprise.recordForTests(t.id(), b);
                r.putInt("poor", 27);
                boolean shut = Enterprise.fortunesForTests(level, t.v(), b);
                ok.that(!shut && b.open, "four poor weeks and it is still open");
                String told = FirmHands.adviceForTests(level, t.id(), b);
                ok.that(told.contains("bank"), "its owner is told: " + told);
                double was = b.markup;
                r.putInt("lowShare", 20);
                r.putInt("outs", 0);
                Enterprise.shareForTests(level, t.id(), b);
                b.lossDays = 2;
                Businesses.reviewForTests(level, t.id(), b);
                ok.that(b.markup == was, "its prices are left as they were set: " + was + " -> " + b.markup);
                b.lossDays = 9;
                b.today(Businesses.todayForTests(level) - 1).wages += 5000;
                Businesses.reviewForTests(level, t.id(), b);
                ok.that(b.dropped.isEmpty() && b.shortTime.isEmpty() && b.markup == was, "nothing dropped, nobody put on short time");
                PropertyKit.finish(helper, ok);
            } finally {
                Enterprise.autoForTests(true);
            }
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "hf05_capital")
    public static void hf05_capital(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 8968000, Z, 4, 40);
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            Enterprise.autoForTests(false);
            try {
                ServerPlayer p = PropertyKit.player(helper, t.heart(), 40);
                PropertyKit.citizen(t, p);
                level.setBlock(t.heart().offset(6, 0, 6), Blocks.CHEST.defaultBlockState(), 3);
                Ledger.built(t.id(), "storage", t.heart().offset(6, 0, 6), Direction.NORTH);
                com.jrpetty.mcassistant.entity.Villages.forgetStores(t.id());
                Business b = firm(level, t, "greengrocer", p);
                b.owners.clear();
                b.owners.add(new Business.Stake(Business.Holder.PLAYER, p.getUUID(), p.getGameProfile().getName(), 6000));
                b.owners.add(new Business.Stake(Business.Holder.FOLK, t.folk().get(1).getUUID(), t.folk().get(1).displayNameCap(), Business.WHOLE - 6000));
                long till = b.till;
                int coins = Market.coinsHeld(p);
                String said = Businesses.invest(level, t.id(), b, p, 12);
                ok.that(b.till == till + 1200 && Market.coinsHeld(p) == coins - 12, "twelve coins into the till: " + said);
                ok.that(b.owners.size() == 2 && b.owners.get(0).parts() == 6000, "the shares as they were");
                String key = Enterprise.kindOf(t.id(), b).wares().get(0);
                ItemStack one = Stockroom.sampleOf(key);
                p.getInventory().add(one.copyWithCount(10));
                long had = b.stock.containsKey(key) ? b.stock.get(key).qty : 0;
                String put = FirmHands.putInForTests(p, t.v(), b, key);
                Kit.log("[VT] hf05 " + said + " | " + put);
                ok.that(!put.startsWith("!") && b.stock.get(key).qty == had + 10, "ten of their own on its shelves: " + put);
                ok.that(p.getInventory().countItem(one.getItem()) == 0, "out of the pack");
                ok.that(FirmHands.putInForTests(p, t.v(), b, key).startsWith("!"), "and no more than that");
                PropertyKit.finish(helper, ok);
            } finally {
                Enterprise.autoForTests(true);
            }
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "hf06_premises")
    public static void hf06_premises(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 8972000, Z, 4, 40);
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            Enterprise.autoForTests(false);
            try {
                BlockPos at = t.heart().offset(0, 0, -24);
                BuildGoal.stamp(level, "shop", at, Direction.SOUTH, 13, Showcase.painter(Showcase.OAK));
                Ledger.built(t.id(), "shop", at, Direction.SOUTH);
                ServerPlayer p = PropertyKit.player(helper, t.heart(), 200);
                PropertyKit.citizen(t, p);
                Business b = firm(level, t, "greengrocer", p);
                b.till = 20000;
                long rent = Businesses.rentForTests(t.id(), b);
                List<String> free = Premises.freeForTests(level, t.v());
                ok.that(!free.isEmpty(), "the empty shop is listed");
                String id = free.isEmpty() ? "" : free.get(0).split("\\|")[0];
                String said = Premises.takeForTests(p, id, false, "");
                ok.that(!said.startsWith("!"), "leased in the player's own name: " + said);
                ok.that(Businesses.rentForTests(t.id(), b) == rent, "the firm still in its let room");
                String moved = FirmHands.moveInForTests(p, t.id(), id, b.id);
                Kit.log("[VT] hf06 rent " + rent + " -> " + Businesses.rentForTests(t.id(), b) + ": " + moved);
                ok.that(!moved.startsWith("!") && b.at != null && b.at.distManhattan(at) <= 1, "the firm trades from there: " + moved + " " + b.at);
                ok.that(rent > 0 && Businesses.rentForTests(t.id(), b) == 0, "and pays the town no rent besides");
                ServerPlayer q = PropertyKit.player(helper, t.heart(), 0);
                ok.that(FirmHands.moveInForTests(q, t.id(), id, b.id).startsWith("!"), "nobody else moves it");
                PropertyKit.finish(helper, ok);
            } finally {
                Enterprise.autoForTests(true);
            }
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "hf07_folk_say")
    public static void hf07_folk_say(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 8976000, Z, 4, 40);
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            Enterprise.autoForTests(false);
            try {
                ServerPlayer p = PropertyKit.player(helper, t.heart(), 0);
                PropertyKit.citizen(t, p);
                Business b = firm(level, t, "greengrocer", p);
                VillageFolkEntity hand = t.folk().get(1), other = t.folk().get(2);
                UUID me = p.getUUID();
                Enterprise.staffForTests(t.id(), b, hand);
                ok.that(Witness.knownForTests(hand, me).contains("EMPLOYED"), "taken on, and knows by whom: " + Witness.knownForTests(hand, me));
                ok.that(!Witness.knownForTests(other, me).contains("EMPLOYED"), "nobody else says so");
                String said = BusinessBooks.talk(other, p, "How's business?");
                Kit.log("[VT] hf07 " + said);
                ok.that(said != null && !said.contains("I don't keep one. You'd want"), "asked by an owner, they speak of the owner's: " + said);
                PropertyKit.finish(helper, ok);
            } finally {
                Enterprise.autoForTests(true);
            }
        });
    }
}
