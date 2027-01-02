package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Bank;
import com.jrpetty.mcassistant.entity.Businesses;
import com.jrpetty.mcassistant.entity.CoinCensus;
import com.jrpetty.mcassistant.entity.CommissionWants;
import com.jrpetty.mcassistant.entity.Commissions;
import com.jrpetty.mcassistant.entity.Makers;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.PlayerLife;
import com.jrpetty.mcassistant.entity.TownJobs;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * [commissions] Things made to order (entity/Commissions, CommissionWants, CommissionDesk): the catalogue covers every
 * Makers entry; a player's sword from a folk smith, quoted line by line (the total the sum of its lines), the deposit taken,
 * the iron bought out of the stores, worked over the hours, the balance paid, the money in the right purses (the smith's, the
 * stores', the town's fees); a battering ram for the war made part by part by two makers; a public commission out of the
 * treasury; a folk's own order for a chest; a cancellation and its refund, and a thing never paid for sold on; a player who
 * takes a folk's order off the board and is paid. The census drifts by nothing throughout.
 *
 * <p>At x 8,410,000-8,450,000, z 93000, each test on its own ground.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class CommissionsGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 93000;

    private record Town(UUID id, Villages.Village v, BlockPos heart, List<VillageFolkEntity> folk) {}

    private static Town town(GameTestHelper helper, ServerLevel level, int x, int folk) {
        Kit.reset(level);
        Kit.noLeftoverPlayers(level);
        Bank.resetForTests();
        Commissions.resetForTests();
        TownJobs.instantForTests(true);
        Commissions.FEES = new Commissions.FeePolicy() {
            @Override public int salesTaxPercent(UUID village) { return 0; }

            @Override public long licencePence(UUID village) { return 0; }
        };
        level.setDayTime(24000L * 8 + 1000);
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(first != null, "a village");
        UUID id = first.ownerId();
        Villages.Village v = Villages.get(id);
        List<VillageFolkEntity> all = new ArrayList<>();
        all.add(first);
        for (int i = 1; i < folk; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x + 2 * (i % 12), Z + 3 + 2 * (i / 12)), 0.0F);
            helper.assertTrue(f != null && id.equals(f.ownerId()), "folk " + i);
            all.add(f);
        }
        Villages.ageForTests(id, Villages.Age.STONE);
        for (VillageFolkEntity f : all) {
            f.spend(f.purse());
            f.setJob(StationTask.FARM);
        }
        return new Town(id, v, heart, all);
    }

    /** A store chest by the heart with these stacks. */
    private static void stores(ServerLevel level, Town t, int dx, ItemStack... stacks) {
        BlockPos chest = Kit.surface(level, t.heart().getX() + dx, t.heart().getZ() - 5);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, chest);
        Container box = (Container) level.getBlockEntity(chest);
        for (int k = 0; k < stacks.length && k < 27; k++) box.setItem(k, stacks[k]);
        box.setChanged();
        Villages.forgetStores(t.id());
    }

    private static ServerPlayer player(GameTestHelper helper, int coins) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        while (coins > 0) {
            int k = Math.min(64, coins);
            p.getInventory().add(new ItemStack(McAssistantMod.VILLAGE_COIN.get(), k));
            coins -= k;
        }
        return p;
    }

    private static long[] census(UUID id) {
        return new long[]{ CoinCensus.count(id), CoinCensus.netFlowPence(id) };
    }

    private static long drift(long[] before, long[] after) {
        return (after[0] - before[0]) - (after[1] - before[1]);
    }

    private static Item mod(String name) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, name));
    }

    /** Hours wound on until the job is past "open" (or the days run out). */
    private static void workOut(ServerLevel level, Town t, int n, int days) {
        for (int i = 0; i < days * 12; i++) {
            CompoundTag j = Commissions.job(t.id(), n);
            if (j == null || !j.getString("status").equals("open")) break;
            Commissions.hoursForTests(level, t.v(), 2);
        }
    }

    private static Commissions.Ask ask(Item it, int n) {
        Commissions.Ask a = new Commissions.Ask();
        a.item = it;
        a.count = n;
        return a;
    }

    // ------------------------------------------------------------------ the catalogue

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cm01_catalogue")
    public static void cm01_catalogue(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.Expect ok = new Kit.Expect();
        List<Commissions.Entry> all = Commissions.catalogue(level);
        Set<Item> in = new HashSet<>();
        for (Commissions.Entry e : all) in.add(e.item());
        int mod = 0, orderable = 0;
        for (String name : Makers.all().keySet()) {
            Item it = mod(name);
            if (it == Items.AIR) continue;
            mod++;
            Commissions.Entry e = Commissions.entry(level, it);
            ok.that(e != null && in.contains(it), "the catalogue has every Makers entry: " + name);
            if (e != null && !e.orderable()) ok.that(!e.why().isEmpty(), "one not to order says why: " + name);
            if (e != null && e.orderable()) orderable++;
        }
        Kit.log("[VT] cm01 catalogue " + all.size() + " things, " + mod + " of the mod's (" + orderable + " to order)");
        ok.that(orderable > mod * 3 / 4, "most of the mod's things can be ordered: " + orderable + " of " + mod);
        for (Item it : new Item[]{ Items.IRON_SWORD, Items.CHEST, Items.STONE_BRICKS, Items.BREAD, Items.ARROW, Items.WHITE_BANNER, Items.OAK_BOAT, mod("trebuchet"), mod("timber_frame") }) {
            Commissions.Entry e = Commissions.entry(level, it);
            ok.that(e != null && e.orderable(), "orderable: " + it);
        }
        ok.that(Commissions.entry(level, mod("memory_core")) == null || !Commissions.entry(level, mod("memory_core")).orderable(), "a memory core is made by nobody");
        ok.that(Commissions.tradeOf(Items.IRON_SWORD) == Commissions.Trade.SMITH && Commissions.tradeOf(Items.CHEST) == Commissions.Trade.CARPENTER
            && Commissions.tradeOf(Items.ARROW) == Commissions.Trade.FLETCHER && Commissions.tradeOf(Items.BREAD) == Commissions.Trade.COOK
            && Commissions.tradeOf(Items.STONE_BRICKS) == Commissions.Trade.MASON, "each to its trade");
        ok.that(Commissions.shelfOf(mod("trebuchet")) == Commissions.Shelf.SIEGE && Commissions.shelfOf(Items.IRON_HELMET) == Commissions.Shelf.ARMOUR, "each on its shelf");
        if (!ok.clean()) helper.fail(ok.summary());
        helper.succeed();
    }

    // ------------------------------------------------------------------ a player's sword from a folk smith

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "cm02_smith")
    public static void cm02_smith(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 8_410_000;
        Town t = town(helper, level, x, 6);
        UUID id = t.id();
        VillageFolkEntity smith = t.folk().get(1);
        smith.setJob(StationTask.SMITH);
        stores(level, t, 4, new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.STICK, 64), new ItemStack(Items.OAK_LOG, 64));
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            Commissions.FEES = new Commissions.FeePolicy() {
                @Override public int salesTaxPercent(UUID village) { return 10; }

                @Override public long licencePence(UUID village) { return 150; }
            };
            ServerPlayer p = player(helper, 200);
            Commissions.Ask a = ask(Items.IRON_SWORD, 2);
            a.payerId = p.getUUID().toString();
            a.payerName = "Tester";
            List<Commissions.Quote> qs = Commissions.quotes(level, id, a);
            Commissions.Quote q = null;
            for (Commissions.Quote x2 : qs) if (x2.maker.kind().equals("folk") && x2.maker.folk() == smith) q = x2;
            ok.that(q != null && q.ok, "the smith quotes: " + (q == null ? "none" : q.why));
            if (q == null) { helper.fail(ok.summary()); return; }
            for (String s : q.lines()) Kit.log("[VT] cm02 " + s);
            ok.that(qs.size() >= 2, "the town's crafters quote too, to compare: " + qs.size());
            long mat = 0;
            for (Commissions.Making m : q.makings) mat += m.total();
            ok.that(mat == q.materials && q.materials > 0, "the makings are their lines: " + mat + " = " + q.materials);
            ok.that(q.labour == Math.round(q.hours * q.rate), "the labour is its hours at the rate");
            ok.that(q.margin == Math.round((q.materials + q.labour) * q.marginPct / 100.0), "the margin on the makings and the labour");
            ok.that(q.tax == Math.round((q.materials + q.labour + q.margin + q.overhead + q.rush) * 10 / 100.0) && q.tax > 0, "the sales tax as the policy sets it");
            ok.that(q.licence == 150, "the licence fee");
            ok.that(q.sumPence() == q.total * 100L, "the total is the sum of its lines, to the penny: " + q.sumPence() + " = " + q.total * 100);
            ok.that(q.deposit + q.balance == q.total && q.deposit * 100L >= q.materials + q.tax + q.licence, "a deposit that covers the makings and the fees");
            long[] before = census(id);
            int coinsBefore = Market.coinsHeld(p);
            long treasuryBefore = Businesses.treasuryPence(id);
            int smithBefore = smith.purse();
            int ironBefore = Market.stock(level, id, s -> s.is(Items.IRON_INGOT));
            Commissions.Result r = Commissions.place(level, q, p);
            ok.that(r.ok(), "ordered: " + r.message());
            ok.that(Market.coinsHeld(p) == coinsBefore - q.deposit, "the deposit taken: " + (coinsBefore - Market.coinsHeld(p)));
            workOut(level, t, r.n(), 3);
            CompoundTag j = Commissions.job(id, r.n());
            ok.that(j.getString("status").equals("ready"), "made, awaiting its balance: " + j.getString("status") + " " + j.getString("waiting"));
            ok.that(Market.stock(level, id, s -> s.is(Items.IRON_INGOT)) == ironBefore - 4, "the iron bought out of the stores: " + ironBefore + " -> " + Market.stock(level, id, s -> s.is(Items.IRON_INGOT)));
            String said = Commissions.payAndCollect(level, p, id, r.n());
            ok.that(!said.startsWith("!"), "paid and collected: " + said);
            ok.that(p.getInventory().countItem(Items.IRON_SWORD) == 2, "two swords in hand: " + p.getInventory().countItem(Items.IRON_SWORD));
            ok.that(coinsBefore - Market.coinsHeld(p) == q.total, "the customer paid the total: " + (coinsBefore - Market.coinsHeld(p)) + " of " + q.total);
            long toSmith = (smith.purse() - smithBefore) * 100L;
            long expectSmith = q.labour + q.margin + q.overhead + q.rush + q.rounding;
            ok.that(Math.abs(toSmith - expectSmith) < 100, "the smith's purse has the labour and the margin: " + toSmith + " ~ " + expectSmith);
            long toTown = Businesses.treasuryPence(id) - treasuryBefore;
            ok.that(Math.abs(toTown - (q.materials + q.tax + q.licence + q.carriage) - (expectSmith - toSmith)) <= 1,
                "the stores (the treasury before its market) the makings, the town its fees: " + toTown);
            ok.that(j.getLong("escrow") == 0, "nothing left held: " + j.getLong("escrow"));
            long d = drift(before, census(id));
            ok.that(d == 0, "the census drifts by nothing: " + d);
            ItemStack sword = ItemStack.EMPTY;
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).is(Items.IRON_SWORD)) sword = p.getInventory().getItem(i);
            ok.that(com.jrpetty.mcassistant.entity.Craftsmanship.gradeOf(sword) != null, "the smith's mark on it");
            ok.that(Commissions.reputation(id, "folk:" + smith.getUUID()) > 50, "an on-time delivery: a name for its work");
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ a battering ram for the war, part by part

    @GameTest(template = EMPTY, timeoutTicks = 800, batch = "cm03_siege")
    public static void cm03_siege(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 8_415_000;
        Town t = town(helper, level, x, 7);
        UUID id = t.id();
        VillageFolkEntity carpenter = t.folk().get(1), smith = t.folk().get(2);
        carpenter.setJob(StationTask.SHOP);
        smith.setJob(StationTask.SMITH);
        stores(level, t, 4, new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.OAK_PLANKS, 64),
            new ItemStack(Items.STICK, 64), new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.IRON_NUGGET, 64), new ItemStack(Items.LEATHER, 32),
            new ItemStack(Items.STRING, 32), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.WHITE_WOOL, 16));
        Ledger.addCoins(id, 400);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            Item ram = mod("battering_ram");
            Commissions.Ask a = ask(ram, 1);
            a.payer = Commissions.Payer.WAR;
            a.payerId = id.toString();
            a.payerName = "the war council";
            a.delivery = Commissions.Delivery.STORES;
            a.rush = true;
            Commissions.Quote q = Commissions.quote(level, id, a, Commissions.makers(level, id, Commissions.Trade.CARPENTER).get(0));
            for (String s : q.lines()) Kit.log("[VT] cm03 " + s);
            ok.that(q.ok, "a ram can be had: " + q.why);
            ok.that(q.parts.size() >= 3, "made of its parts, each a job: " + q.parts.size());
            ok.that(q.priority == 2 && q.rush > 0, "a war order, rushed at a premium");
            ok.that(q.sumPence() == q.total * 100L, "the total is its lines");
            long[] before = census(id);
            long treasury = Businesses.treasuryPence(id);
            Commissions.Result r = Commissions.place(level, q, null);
            ok.that(r.ok(), "ordered for the war: " + r.message());
            ok.that(Businesses.treasuryPence(id) == treasury - q.deposit * 100L, "the deposit out of the treasury");
            ok.that(Commissions.onOrder(id, ram) == 1, "the siege works count it as coming");
            CompoundTag j = Commissions.job(id, r.n());
            Set<String> makers = new HashSet<>();
            for (Tag tg : j.getList("children", Tag.TAG_INT)) makers.add(Commissions.job(id, ((IntTag) tg).getAsInt()).getString("maker"));
            Kit.log("[VT] cm03 the parts' makers " + makers);
            ok.that(makers.contains("folk:" + carpenter.getUUID()) && makers.contains("folk:" + smith.getUUID()), "shared between the carpenter and the smith: " + makers);
            int stockBefore = Market.stock(level, id, s -> s.is(ram));
            workOut(level, t, r.n(), 8);
            j = Commissions.job(id, r.n());
            for (Tag tg : j.getList("history", Tag.TAG_STRING)) Kit.log("[VT] cm03 " + tg.getAsString());
            ok.that(j.getString("status").equals("delivered"), "built and delivered: " + j.getString("status") + " " + j.getString("waiting"));
            ok.that(Market.stock(level, id, s -> s.is(ram)) == stockBefore + 1, "the ram in the town's stores");
            for (Tag tg : j.getList("children", Tag.TAG_INT)) {
                CompoundTag c = Commissions.job(id, ((IntTag) tg).getAsInt());
                ok.that(c.getString("status").equals("delivered") && c.getLong("toMaker") > 0, "each part made and its maker paid: " + c.getString("item") + " " + c.getString("status"));
            }
            ok.that(j.getInt("paid") == q.total, "the war paid the full price: " + j.getInt("paid") + " of " + q.total);
            long d = drift(before, census(id));
            ok.that(d == 0, "the census drifts by nothing: " + d);
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ a public commission

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "cm04_public")
    public static void cm04_public(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 8_420_000;
        Town t = town(helper, level, x, 6);
        UUID id = t.id();
        t.folk().get(1).setJob(StationTask.SMITH);
        stores(level, t, 4, new ItemStack(Items.IRON_NUGGET, 64), new ItemStack(Items.TORCH, 64), new ItemStack(Items.COAL, 32));
        Ledger.addCoins(id, 300);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            Commissions.Ask a = ask(Items.LANTERN, 4);
            a.payer = Commissions.Payer.TOWN;
            a.payerId = id.toString();
            a.payerName = "the council";
            a.delivery = Commissions.Delivery.STORES;
            List<Commissions.Quote> qs = Commissions.quotes(level, id, a);
            Commissions.Quote q = qs.get(0);
            ok.that(q.ok, "lanterns can be had: " + q.why);
            long[] before = census(id);
            int lanterns = Market.stock(level, id, s -> s.is(Items.LANTERN));
            long treasury = Businesses.treasuryPence(id);
            Commissions.Result r = Commissions.place(level, q, null);
            ok.that(r.ok(), "the council ordered: " + r.message());
            workOut(level, t, r.n(), 4);
            CompoundTag j = Commissions.job(id, r.n());
            ok.that(j.getString("status").equals("delivered"), "delivered: " + j.getString("status") + " " + j.getString("waiting"));
            ok.that(j.getInt("paid") == q.total, "the treasury paid the full price: " + j.getInt("paid") + " of " + q.total);
            ok.that(Market.stock(level, id, s -> s.is(Items.LANTERN)) == lanterns + 4, "four lanterns in the stores");
            long spent = treasury - Businesses.treasuryPence(id);
            ok.that(spent > 0 && spent <= q.total * 100L, "the treasury is out the maker's share (the makings came back to it as the stores' price): " + spent);
            long d = drift(before, census(id));
            ok.that(d == 0, "the census drifts by nothing: " + d);
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ a folk orders furniture

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "cm05_folk")
    public static void cm05_folk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 8_425_000;
        Town t = town(helper, level, x, 6);
        UUID id = t.id();
        VillageFolkEntity carpenter = t.folk().get(1), buyer = t.folk().get(3);
        carpenter.setJob(StationTask.SHOP);
        buyer.earn(200);
        helper.runAtTickTime(5, () -> {
            // [fix78] As the order is placed: the town has no other timber, and its builder takes what it finds in the stores to its first house.
            stores(level, t, 4, new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.OAK_LOG, 64));
            Kit.Expect ok = new Kit.Expect();
            long[] before = census(id);
            int purse = buyer.purse(), carp = carpenter.purse();
            int n = CommissionWants.orderForTests(level, buyer, Items.CHEST, false);
            ok.that(n > 0, "the folk ordered a chest");
            CompoundTag j = Commissions.job(id, n);
            Kit.log("[VT] cm05 " + buyer.displayNameCap() + " ordered a chest from " + (j == null ? "?" : j.getString("makerName")) + " for " + (j == null ? 0 : j.getInt("total")) + "c");
            workOut(level, t, n, 4);
            j = Commissions.job(id, n);
            ok.that(j != null && j.getString("status").equals("delivered"), "made and delivered: " + (j == null ? "" : j.getString("status") + " " + j.getString("waiting")));
            ok.that(buyer.countCarried(s -> s.is(Items.CHEST)) >= 1 || Market.stock(level, id, s -> s.is(Items.CHEST)) >= 1, "the chest in its hands");
            ok.that(j != null && purse - buyer.purse() == j.getInt("total"), "out of its purse, the full price: " + (purse - buyer.purse()));
            ok.that(carpenter.purse() > carp || j != null && !j.getString("maker").contains(carpenter.getUUID().toString()), "the maker paid");
            long d = drift(before, census(id));
            ok.that(d == 0, "the census drifts by nothing: " + d);
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ the watch's iron before a private order's

    /**
     * [watch89] An Iron Age town with a guard in no armour and eight bars in its stores: a farmer's iron hoe waits, and on the eighth
     * day the farmer takes the money back, all of it. The smith makes the guard a chestplate of them, though it has a day's work of
     * its own. With iron to spare the next hoe is made.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "cm10_watch_iron")
    public static void cm10_watch_iron(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, 8_455_000, 6);
        UUID id = t.id();
        Villages.ageForTests(id, Villages.Age.IRON);
        VillageFolkEntity guard = t.folk().get(1), buyer = t.folk().get(3);
        guard.setJob(StationTask.GUARD);
        buyer.earn(200);
        helper.runAtTickTime(5, () -> {
            stores(level, t, 4, new ItemStack(Items.IRON_INGOT, 8), new ItemStack(Items.STICK, 64), new ItemStack(Items.OAK_PLANKS, 64));
            Kit.Expect ok = new Kit.Expect();
            long[] before = census(id);
            int purse = buyer.purse();
            int n = CommissionWants.orderForTests(level, buyer, Items.IRON_HOE, false);
            ok.that(n > 0, "the hoe ordered");
            workOut(level, t, n, 5);
            CompoundTag j = Commissions.job(id, n);
            ok.that(j != null && j.getString("status").equals("open") && Market.stock(level, id, s -> s.is(Items.IRON_INGOT)) == 8,
                "it waits, and the bars are there: " + (j == null ? "gone" : j.getString("status")) + ", " + Market.stock(level, id, s -> s.is(Items.IRON_INGOT)) + " bars");
            workOut(level, t, n, 5);
            j = Commissions.job(id, n);
            ok.that(j != null && j.getString("status").equals("cancelled") && buyer.purse() == purse, "given up, and the money back: "
                + (j == null ? "gone" : j.getString("status") + " " + j.getList("history", 8)) + "; purse " + purse + " -> " + buyer.purse());
            Container box = (Container) level.getBlockEntity(Kit.surface(level, t.heart().getX() + 4, t.heart().getZ() - 5).below());
            for (int k = 5; k < 8; k++) box.setItem(k, new ItemStack(Items.IRON_INGOT, 64));
            Villages.forgetStock();
            Villages.forgetStores(id);
            com.jrpetty.mcassistant.entity.Budget.forget(id);
            int m = CommissionWants.orderForTests(level, buyer, Items.IRON_HOE, false);
            workOut(level, t, m, 5);
            j = m <= 0 ? null : Commissions.job(id, m);
            ok.that(j != null && j.getString("status").equals("delivered"), "with iron to spare it is made: " + (j == null ? "not ordered" : j.getString("status") + " " + j.getString("waiting")));
            long d = drift(before, census(id));
            ok.that(d == 0, "the census drifts by nothing: " + d);
            Kit.log("[VT] cm10 " + ok.summary());
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ cancelled, and never paid for

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "cm06_cancel")
    public static void cm06_cancel(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 8_430_000;
        Town t = town(helper, level, x, 6);
        UUID id = t.id();
        VillageFolkEntity smith = t.folk().get(1);
        smith.setJob(StationTask.SMITH);
        smith.awardXp(20000);                                             // a hand that can work a breastplate (level ten work)
        stores(level, t, 4, new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.STICK, 64));
        Ledger.addCoins(id, 100);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            ServerPlayer p = player(helper, 300);
            long[] before = census(id);
            // Cancelled part way: the smith paid for its hours, the iron bought handed back, the rest of the money back.
            Commissions.Ask a = ask(Items.IRON_CHESTPLATE, 2);
            a.payerId = p.getUUID().toString();
            a.payerName = "Tester";
            Commissions.Quote q = Commissions.quote(level, id, a, Commissions.asked(level, id, "folk:" + smith.getUUID()));
            ok.that(q.ok, "a chestplate quoted: " + q.why);
            int coins = Market.coinsHeld(p);
            Commissions.Result r = Commissions.place(level, q, p);
            ok.that(r.ok(), "ordered: " + r.message());
            if (!r.ok()) { helper.fail(ok.summary()); return; }
            Commissions.hoursForTests(level, t.v(), 1);
            CompoundTag j = Commissions.job(id, r.n());
            ok.that(j.getDouble("worked") > 0 && j.getDouble("worked") < j.getDouble("hours"), "part worked: " + j.getDouble("worked") + " of " + j.getDouble("hours"));
            long[] terms = Commissions.cancelTerms(id, j);
            int smithBefore = smith.purse();
            String said = Commissions.cancel(level, id, r.n(), p);
            Kit.log("[VT] cm06 " + said);
            ok.that(!said.startsWith("!") && j.getString("status").equals("cancelled"), "cancelled: " + said);
            ok.that(p.getInventory().countItem(Items.IRON_INGOT) == 16, "the iron bought handed back: " + p.getInventory().countItem(Items.IRON_INGOT));
            ok.that(smith.purse() > smithBefore, "the smith paid for its hours");
            int back = Market.coinsHeld(p) - (coins - q.deposit);
            ok.that(back >= 0 && back < q.deposit && Math.abs(back - terms[0]) <= 1, "the rest of the deposit back, as the terms said: " + back + " (said " + terms[0] + ")");
            ok.that(terms[1] >= 100, "the hours begun: a coin at least to the smith: " + terms[1]);
            ok.that(Commissions.cancel(level, id, r.n(), p).startsWith("!"), "not cancelled twice");
            // Never paid for: the smith keeps it and the deposit, and sells it on.
            Commissions.Ask b = ask(Items.IRON_SWORD, 1);
            b.payerId = p.getUUID().toString();
            b.payerName = "Tester";
            Commissions.Quote q2 = Commissions.quote(level, id, b, Commissions.asked(level, id, "folk:" + smith.getUUID()));
            Commissions.Result r2 = Commissions.place(level, q2, p);
            workOut(level, t, r2.n(), 3);
            CompoundTag j2 = Commissions.job(id, r2.n());
            ok.that(j2.getString("status").equals("ready"), "made: " + j2.getString("status"));
            int swords = Market.stock(level, id, s -> s.is(Items.IRON_SWORD));
            int before2 = smith.purse();
            Commissions.hoursForTests(level, t.v(), 24 * 8);
            ok.that(j2.getString("status").equals("forfeit"), "never paid for: " + j2.getString("status"));
            ok.that(smith.purse() > before2 && Market.stock(level, id, s -> s.is(Items.IRON_SWORD)) == swords + 1, "the smith kept the deposit and sold it on to the stores");
            ok.that(p.getInventory().countItem(Items.IRON_SWORD) == 0, "nothing handed over unpaid");
            long d = drift(before, census(id));
            ok.that(d == 0, "the census drifts by nothing: " + d);
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ a player takes a folk's order off the board

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "cm07_board")
    public static void cm07_board(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 8_435_000;
        Town t = town(helper, level, x, 6);
        UUID id = t.id();
        VillageFolkEntity buyer = t.folk().get(2);
        t.folk().get(1).setJob(StationTask.SHOP);
        buyer.earn(200);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            long[] before = census(id);
            int purse = buyer.purse();
            int n = CommissionWants.orderForTests(level, buyer, Items.BARREL, true);
            ok.that(n > 0, "a folk's order on the board");
            ok.that(Commissions.boardJobs(id).size() == 1, "on the board: " + Commissions.boardJobs(id).size());
            ServerPlayer p = player(helper, 0);
            String took = Commissions.takeJob(level, p, id, n);
            ok.that(!took.startsWith("!"), "taken: " + took);
            ok.that(Commissions.handIn(level, p, id, n).startsWith("!"), "not handed over before it is made");
            p.getInventory().add(com.jrpetty.mcassistant.entity.Mint.make(com.jrpetty.mcassistant.entity.Mint.Reason.TEST, new ItemStack(Items.BARREL)));
            CompoundTag j = Commissions.job(id, n);
            int pays = Commissions.pays(j);
            String said = Commissions.handIn(level, p, id, n);
            Kit.log("[VT] cm07 " + said);
            ok.that(!said.startsWith("!"), "handed over: " + said);
            ok.that(Market.coinsHeld(p) == pays, "the player paid what the board said: " + Market.coinsHeld(p) + " of " + pays);
            ok.that(buyer.countCarried(s -> s.is(Items.BARREL)) == 1 || Market.stock(level, id, s -> s.is(Items.BARREL)) >= 1, "the barrel to the folk");
            ok.that(purse - buyer.purse() == j.getInt("total"), "the folk paid the full price: " + (purse - buyer.purse()));
            ok.that(j.getString("status").equals("delivered"), "delivered");
            long d = drift(before, census(id));
            ok.that(d == 0, "the census drifts by nothing: " + d);
            // The desk opens without a command.
            PlayerLife.open(p, "commission", null);
            CompoundTag page = PlayerLife.pageForTests(p);
            ok.that(page.getString("page").equals("commission"), "the commission desk opens");
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ the war council's own call, arrows in bulk

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "cm08_war")
    public static void cm08_war(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 8_440_000;
        Town t = town(helper, level, x, 6);
        UUID id = t.id();
        VillageFolkEntity fletcher = t.folk().get(2);
        fletcher.setJob(StationTask.FLETCHER);
        stores(level, t, 4, new ItemStack(Items.FLINT, 64), new ItemStack(Items.STICK, 64), new ItemStack(Items.FEATHER, 64));
        Ledger.addCoins(id, 500);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            long[] before = census(id);
            long treasury = Businesses.treasuryPence(id);
            int arrows = Market.stock(level, id, s -> s.is(Items.ARROW));
            Commissions.Result r = Commissions.orderForWar(level, id, Items.ARROW, 64, true);
            ok.that(r.ok(), "the war council ordered sixty-four arrows: " + r.message());
            if (!r.ok()) { helper.fail(ok.summary()); return; }
            CompoundTag j = Commissions.job(id, r.n());
            ok.that(j.getString("payer").equals("WAR") && j.getInt("priority") == 2, "a war order, first in the queue: " + j.getString("payer") + " " + j.getInt("priority"));
            ok.that(treasury - Businesses.treasuryPence(id) == j.getInt("deposit") * 100L, "the deposit out of the treasury: " + (treasury - Businesses.treasuryPence(id)));
            ok.that(Commissions.onOrder(id, Items.ARROW) == 64, "sixty-four on order");
            workOut(level, t, r.n(), 4);
            j = Commissions.job(id, r.n());
            ok.that(Commissions.delivered(id, r.n()), "delivered: " + j.getString("status") + " " + j.getString("waiting"));
            ok.that(j.getInt("paid") == j.getInt("total") - j.getInt("discount"), "paid in full (less any lateness): " + j.getInt("paid") + " of " + j.getInt("total"));
            ok.that(Market.stock(level, id, s -> s.is(Items.ARROW)) == arrows + 64, "the arrows in the stores for the army: " + Market.stock(level, id, s -> s.is(Items.ARROW)));
            Commissions.Result none = Commissions.orderForWar(level, id, Items.BEDROCK, 1, false);
            ok.that(!none.ok(), "nothing ordered that no trade makes: " + none.message());
            long d = drift(before, census(id));
            ok.that(d == 0, "the census drifts by nothing: " + d);
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ [benches490] the stores gone through a little at a time

    /** Orders for five things the stores have nothing for: one is looked for at a time when looking is slow, and the rest a couple of seconds on, not a round later each. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "cm11_bit_by_bit")
    public static void cm11_bit_by_bit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 8_450_000;
        Town t = town(helper, level, x, 6);
        UUID id = t.id();
        Ledger.addCoins(id, 2000);
        Kit.Expect ok = new Kit.Expect();
        int[] most = { 0 }, looked = { 0 };
        // (Every step is set down before the test begins: put in while the game goes through its list of them, two dozen at once brought the test server down.)
        helper.runAtTickTime(5, () -> {
            int placed = 0;
            for (net.minecraft.world.item.Item it : new net.minecraft.world.item.Item[]{ Items.ARROW, Items.BOW, Items.CROSSBOW, Items.SHIELD, Items.IRON_SWORD, Items.LEATHER_BOOTS }) {
                if (Commissions.orderForWar(level, id, it, 1, false).ok()) placed++;
            }
            ok.that(placed >= 4, "orders placed: " + placed);
            Commissions.askForTests(0L);
        });
        for (int k = 0; k < 24; k++) helper.runAtTickTime(7 + k * 10, () -> {
            Commissions.tick(level, t.v());
            most[0] = Math.max(most[0], Commissions.asksForTests());
            looked[0] = Math.max(looked[0], Commissions.noneHadForTests(id));
        });
        helper.runAtTickTime(250, () -> {
            Commissions.askForTests(-1L);
            Kit.log("[VT] cm11: " + looked[0] + " things looked for, " + most[0] + " at the most in a round");
            ok.that(most[0] == 1, "one at a time: " + most[0]);
            ok.that(looked[0] >= 3, "and the rest soon after, in less than one round: " + looked[0]);
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ a coffin for the dead, paid by the widow

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "cm09_coffin")
    public static void cm09_coffin(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 8_445_000;
        Town t = town(helper, level, x, 6);
        UUID id = t.id();
        VillageFolkEntity carpenter = t.folk().get(1), dead = t.folk().get(3), widow = t.folk().get(4);
        carpenter.setJob(StationTask.SHOP);
        dead.life().partnerWith(widow.getUUID(), widow.displayNameCap());
        widow.life().partnerWith(dead.getUUID(), dead.displayNameCap());
        widow.earn(200);
        helper.runAtTickTime(5, () -> {
            // [fix78] As the order is placed: the town has no other timber, and its builder takes what it finds in the stores to its first house.
            stores(level, t, 4, new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.OAK_LOG, 64));
            Kit.Expect ok = new Kit.Expect();
            long[] before = census(id);
            int purse = widow.purse(), chests = Market.stock(level, id, s -> s.is(Items.CHEST));
            CommissionWants.diedForTests(level, dead);
            CompoundTag j = null;
            for (CompoundTag x2 : Commissions.jobs(id)) if (x2.getString("deliver").equals("GRAVE")) j = x2;
            ok.that(j != null, "a coffin ordered for the dead");
            if (j == null) { helper.fail(ok.summary()); return; }
            ok.that(j.getString("payerId").equals(widow.getUUID().toString()), "the widow pays: " + j.getString("custName"));
            ok.that(j.getBoolean("rush"), "rushed for the funeral");
            int n = j.getInt("n");
            workOut(level, t, n, 4);
            j = Commissions.job(id, n);
            ok.that(j.getString("status").equals("delivered"), "made and laid in the ground: " + j.getString("status") + " " + j.getString("waiting"));
            ok.that(purse - widow.purse() == j.getInt("paid"), "out of the widow's purse, what was paid: " + (purse - widow.purse()) + " of " + j.getInt("paid"));
            ok.that(Market.stock(level, id, s -> s.is(Items.CHEST)) == chests, "no chest left over in the stores: it went into the ground");
            long d = drift(before, census(id));
            ok.that(d == 0, "the census drifts by nothing: " + d);
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }
}
