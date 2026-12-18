package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.Showcase;
import com.jrpetty.mcassistant.entity.BigPremises;
import com.jrpetty.mcassistant.entity.BuildOrders;
import com.jrpetty.mcassistant.entity.Business;
import com.jrpetty.mcassistant.entity.BusinessBooks;
import com.jrpetty.mcassistant.entity.Businesses;
import com.jrpetty.mcassistant.entity.CoinCensus;
import com.jrpetty.mcassistant.entity.GrowthMath;
import com.jrpetty.mcassistant.entity.StoreStaff;
import com.jrpetty.mcassistant.entity.TownJobs;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.entity.goal.Blueprints;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.AdminSpec;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [biggrow] Businesses that outgrow their premises (entity/BigPremises): a busy shop turning customers away a fortnight
 * commissions a large shop, the builders put it up out of the stores, the money out of its till, and it moves in with more
 * counters and work for more hands; a struggling one, and a busy one with room to spare, stay put; a player expands its
 * own on its screen; the operator's "biz grow" puts a building up a size at once; and the tiers, the plans and the works
 * are kept over a save and a load. Each on its own ground, x 14,100,000 to 14,200,000, z 131,000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class BigGrowGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 131000;

    private record Setup(PropertyKit.T t, Business b, BlockPos shop) {}

    /** A Stone Age town with a little shop on a lot of its plan north-east of the square, its business a folk's, its books two
     *  weeks of trade ({@code good}: good weeks; else losing ones). */
    private static Setup shopTown(GameTestHelper helper, ServerLevel level, int x, boolean good) {
        PropertyKit.T t = PropertyKit.town(helper, level, x, Z, 4, 70);
        BigPremises.resetForTests();
        BuildOrders.resetForTests();
        TownJobs.instantForTests(true);
        Villages.ageForTests(t.id(), Villages.Age.STONE);
        BlockPos c = t.v().centre();                                    // a lot of the plan's first ring: its block free round it
        BlockPos at = Kit.surface(level, c.getX() + 22, c.getZ() - 22);
        BuildGoal.stamp(level, "shop", at, Direction.NORTH, 13, Showcase.painter(Showcase.OAK));
        Ledger.built(t.id(), "shop", at, Direction.NORTH);
        Businesses.ensure(level, t.id());
        Business b = Businesses.of(t.id(), "shop");
        helper.assertTrue(b != null, "the shop is a business");
        long day = Businesses.todayForTests(level);
        for (long d = day - 15; d < day; d++) {
            Business.Day bd = b.today(d);
            bd.revenue = good ? 9000 : 3000;
            bd.cogs = good ? 3000 : 2600;
            bd.wages = good ? 1500 : 2200;
            bd.trans = 12;
        }
        b.lossDays = good ? 0 : 6;
        return new Setup(t, b, at);
    }

    /** Coin into the treasury (staging) and so much of it into the business's till. */
    private static void fund(Setup s, long coins) {
        Ledger.addCoins(s.t().id(), (int) coins);
        Businesses.fundForTests(s.t().id(), s.b(), coins * 100L);
    }

    /** Store chests by the heart with everything a quote lists, and a quarter more. */
    private static void stock(ServerLevel level, PropertyKit.T t, BuildOrders.Quote q) {
        stock(level, t, q, 0);
    }

    private static void stock(ServerLevel level, PropertyKit.T t, BuildOrders.Quote q, int row) {
        List<ItemStack> stacks = new ArrayList<>();
        for (BuildOrders.Material m : q.materials) {
            int n = m.count() + m.count() / 4 + 8;
            int max = new ItemStack(m.item()).getMaxStackSize();
            while (n > 0) {
                int k = Math.min(n, max);
                stacks.add(new ItemStack(m.item(), k));
                n -= k;
            }
        }
        for (int c = 0; c * 27 < stacks.size(); c++) {
            BlockPos chest = Kit.surface(level, t.heart().getX() - 10 + 2 * (c % 10), t.heart().getZ() + 3 + 2 * (c / 10) + 5 * row);
            level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
            ZoneChests.mark(level, chest);
            Container box = (Container) level.getBlockEntity(chest);
            for (int k = 0; k < 27 && c * 27 + k < stacks.size(); k++) box.setItem(k, stacks.get(c * 27 + k));
            box.setChanged();
        }
        Villages.forgetStores(t.id());
    }

    private static long[] census(UUID id) {
        return new long[]{ CoinCensus.count(id), CoinCensus.netFlowPence(id) };
    }

    private static long drift(long[] before, long[] after) {
        return (after[0] - before[0]) - (after[1] - before[1]);
    }

    /** Barrels standing in a building's box: its counters and shelves. */
    private static int barrels(ServerLevel level, String drawing, BlockPos at, Direction f) {
        int[] box = BuildGoal.box(drawing, at, f, true);
        int n = 0;
        for (BlockPos q : BlockPos.betweenClosed(box[0], at.getY() - 1, box[2], box[1], at.getY() + 14, box[3])) {
            if (level.getBlockState(q).is(Blocks.BARREL)) n++;
        }
        return n;
    }

    /** A busy shop turning customers away a fortnight: it commissions a large shop, the builders put it up out of the stores,
     *  every coin out of its till (the census drifts by nothing), and it moves in with more counters and work for more hands. */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "bg01_grows")
    public static void bg01_grows(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Setup s = shopTown(helper, level, 14100000, true);
        helper.runAtTickTime(20, () -> {
            Kit.Expect ok = new Kit.Expect();
            UUID id = s.t().id();
            Business b = s.b();
            ok.that(Blueprints.has("shop_large"), "the large shop is drawn");
            BigPremises.evidenceForTests(id, b, Businesses.todayForTests(level), 14, 6);
            ok.that(BigPremises.shortDaysForTests(id, b, Businesses.todayForTests(level)) >= 12, "short of room most of the fortnight");
            GrowthMath.Capacity small = BigPremises.capacityOf(id, b);
            int handsBefore = StoreStaff.assistantsWanted(id);
            Kit.log("bg01 plan: " + BigPremises.planForTests(level, s.t().v(), b));
            BuildOrders.Quote q = BigPremises.bestQuoteForTests(level, s.t().v(), b);
            ok.that(q != null && q.ok, "a quote for the large shop: " + (q == null ? "none" : q.why));
            if (q == null) { PropertyKit.finish(helper, ok); return; }
            // The stores stocked for it; the style the builders choose follows what the stores hold, so stocked again for that.
            stock(level, s.t(), q);
            BuildOrders.Quote q2 = BigPremises.bestQuoteForTests(level, s.t().v(), b);
            if (q2 != null && !q2.style.equals(q.style)) stock(level, s.t(), q2, 1);
            if (q2 != null) q = q2;
            Kit.log("bg01 style " + q.style + ", " + q.total + " coins, " + q.cells + " blocks");
            fund(s, q.total + q.total / 3 + 50);
            long till0 = b.till;
            long[] c0 = census(id);
            String why = BigPremises.considerForTests(level, s.t().v(), b);
            Kit.log("bg01 decided: " + why);
            String oid = BigPremises.projectOrderForTests(id, b);
            ok.that(oid != null && !oid.isEmpty(), "it decided to grow and commissioned the builders: " + why);
            ok.that(b.till < till0, "the deposit out of its till: " + till0 + " -> " + b.till);
            if (oid == null || oid.isEmpty()) { PropertyKit.finish(helper, ok); return; }
            CompoundTag o = BuildOrders.orderForTests(oid);
            ok.that(o != null && o.getString("firm").equals(b.id), "the business's own order");
            for (int i = 0; i < 600; i++) {
                CompoundTag x = BuildOrders.orderForTests(oid);
                if (x == null || !x.getString("status").equals("open")) break;
                BuildOrders.hoursForTests(level, s.t().v(), 2);
            }
            o = BuildOrders.orderForTests(oid);
            Kit.log("bg01 order: " + (o == null ? "gone" : o.getString("status") + " laid " + BuildOrders.laidForTests(oid) + "/" + BuildOrders.cellsForTests(oid)
                + " waiting '" + o.getString("waiting") + "' paid " + o.getInt("paid") + " of " + o.getInt("total")));
            ok.that(o != null && o.getString("status").equals("done"), "built: " + (o == null ? "" : o.getString("status") + " " + o.getString("waiting")));
            Ledger.Building now = BigPremises.buildingOf(id, b);
            ok.that(now != null && BigPremises.tierAt(now) == BigPremises.Tier.LARGE, "it trades from large premises: " + (now == null ? "none" : BigPremises.drawingOf(now)));
            if (now != null) {
                ok.that(now.structure().equals("shop") && BigPremises.drawingOf(now).equals("shop_large"), "the register's shop, standing to shop_large");
                ok.that(barrels(level, "shop_large", now.anchor(), now.facing()) >= 10, "its counters and shelves stand: " + barrels(level, "shop_large", now.anchor(), now.facing()));
                ok.that(BuildGoal.plan("shop", now.anchor(), now.facing(), 13).size() == BuildGoal.plan("shop_large", now.anchor(), now.facing(), 13).size(),
                    "a look-up of the shop at its anchor reads the large one");
            }
            GrowthMath.Capacity big = BigPremises.capacityOf(id, b);
            ok.that(big != null && small != null && big.counters() > small.counters() && big.staff() > small.staff(),
                "more counters and work for more hands: " + small + " -> " + big);
            ok.that(StoreStaff.assistantsWanted(id) > handsBefore, "the shop wants more hands: " + handsBefore + " -> " + StoreStaff.assistantsWanted(id));
            ok.that(BigPremises.investedForTests(id, b) > 0, "its own money went into it: " + BigPremises.investedForTests(id, b));
            long d = drift(c0, census(id));
            ok.that(Math.abs(d) <= 100, "every coin from a real account: drift " + d);
            Kit.log("bg01 talk: " + BusinessBooks.books(level, id, b, null).getCompound("room").getString("words"));
            PropertyKit.finish(helper, ok);
        });
    }

    /** A struggling shop turning folk away stays put; a busy one with room to spare stays put too; turned-away customers
     *  are counted against its premises. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "bg02_stays")
    public static void bg02_stays(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Setup s = shopTown(helper, level, 14120000, false);
        helper.runAtTickTime(20, () -> {
            Kit.Expect ok = new Kit.Expect();
            UUID id = s.t().id();
            Business b = s.b();
            long today = Businesses.todayForTests(level);
            BigPremises.evidenceForTests(id, b, today, 14, 6);
            fund(s, 5000);
            String why = BigPremises.considerForTests(level, s.t().v(), b);
            Kit.log("bg02 losing: " + why);
            ok.that(BigPremises.projectOrderForTests(id, b) == null, "a business losing money never grows: " + why);
            ok.that(why.startsWith("not doing well") || why.startsWith("too thin"), "and says why: " + why);
            // The same shop doing well, with room to spare: no evidence, no move.
            for (long d = today - 15; d < today; d++) {
                Business.Day bd = b.today(d);
                bd.revenue = 9000;
                bd.cogs = 3000;
                bd.wages = 1500;
            }
            b.lossDays = 0;
            BigPremises.resetForTests();
            why = BigPremises.considerForTests(level, s.t().v(), b);
            Kit.log("bg02 roomy: " + why);
            ok.that(BigPremises.projectOrderForTests(id, b) == null && why.contains("fits the room"), "a busy business with room stays: " + why);
            // Customers turned away are written against its premises: today is a day short of room.
            BigPremises.turnedAway(level, id, b, 3);
            ok.that(BigPremises.shortDaysForTests(id, b, today + 1) == 1, "three turned away today: a day short of room");
            PropertyKit.finish(helper, ok);
        });
    }

    /** A player's shop: its Premises tab offers the next size up with its price, and the word on its screen commissions it, the
     *  player's coin making up what the till is short of; called off, the unspent comes back to the till. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "bg03_player")
    public static void bg03_player(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Setup s = shopTown(helper, level, 14140000, true);
        helper.runAtTickTime(20, () -> {
            Kit.Expect ok = new Kit.Expect();
            UUID id = s.t().id();
            Business b = s.b();
            ServerPlayer p = PropertyKit.player(helper, s.t().heart(), 0);
            PropertyKit.citizen(s.t(), p);
            b.owners.clear();
            b.owners.add(new Business.Stake(Business.Holder.PLAYER, p.getUUID(), p.getGameProfile().getName(), Business.WHOLE));
            CompoundTag room = BusinessBooks.books(level, id, b, p).getCompound("room");
            CompoundTag next = room.getCompound("next");
            Kit.log("bg03 room: " + room);
            ok.that(room.getBoolean("act"), "its owner may act on it");
            ok.that(next.contains("cost") && next.getLong("cost") > 0 && !next.getString("where").isEmpty() && !next.getString("time").isEmpty(),
                "the next size up: where, what it costs, how long: " + next);
            ok.that(next.getList("materials", 8).size() > 0, "the materials it wants: " + next.getList("materials", 8));
            long outlay = next.getLong("outlay");
            int coins = (int) Math.max(0, outlay - b.till / 100 + 20);
            for (int left = coins, i = 0; left > 0; left -= 64, i++) p.getInventory().setItem(i, new ItemStack(McAssistantMod.VILLAGE_COIN.get(), Math.min(64, left)));
            long[] c0 = census(id);
            String said = BigPremises.expand(p, id, b);
            Kit.log("bg03 expand: " + said);
            String oid = BigPremises.projectOrderForTests(id, b);
            ok.that(!said.startsWith("!") && oid != null && !oid.isEmpty(), "commissioned on the player's word: " + said);
            ok.that(PropertyKit.coins(p) < coins, "the player's coin made up the till: " + coins + " -> " + PropertyKit.coins(p));
            CompoundTag after = BusinessBooks.books(level, id, b, p).getCompound("room");
            ok.that(after.contains("project"), "the works on its page: " + after.getCompound("project"));
            long till = b.till;
            String off = BigPremises.cancel(p, id, b);
            Kit.log("bg03 cancel: " + off);
            ok.that(b.till > till && BigPremises.projectOrderForTests(id, b) == null, "called off, the unspent back in the till: " + till + " -> " + b.till);
            long d = drift(c0, census(id));
            ok.that(Math.abs(d) <= 100, "every coin accounted for: drift " + d);
            PropertyKit.finish(helper, ok);
        });
    }

    /** The operator's "biz grow": the shop's building put up a size at once (large, then grand), the old one's blocks into the
     *  stores, the register and the business moved with it. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "bg04_admin")
    public static void bg04_admin(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Setup s = shopTown(helper, level, 14160000, true);
        helper.runAtTickTime(20, () -> {
            Kit.Expect ok = new Kit.Expect();
            UUID id = s.t().id();
            Business b = s.b();
            AdminSpec.Action a = AdminSpec.byPath("biz grow");
            ok.that(a != null && a.path().split(" ").length == 2, "the operator's action, two words: " + (a == null ? "none" : a.usage()));
            String said = BigPremises.adminGrow(level, s.t().v(), b);
            Kit.log("bg04 large: " + said);
            Ledger.Building now = BigPremises.buildingOf(id, b);
            ok.that(!said.startsWith("!") && now != null && BigPremises.tierAt(now) == BigPremises.Tier.LARGE, "large at once: " + said);
            if (now != null) ok.that(barrels(level, "shop_large", now.anchor(), now.facing()) >= 10, "it stands");
            Villages.ageForTests(id, Villages.Age.IRON);
            String grand = BigPremises.adminGrow(level, s.t().v(), b);
            Kit.log("bg04 grand: " + grand);
            Ledger.Building g = BigPremises.buildingOf(id, b);
            ok.that(!grand.startsWith("!") && g != null && BigPremises.tierAt(g) == BigPremises.Tier.GRAND, "then grand: " + grand);
            if (g != null) {
                ok.that(barrels(level, "shop_grand", g.anchor(), g.facing()) >= 12, "the grand shop stands: " + barrels(level, "shop_grand", g.anchor(), g.facing()));
                ok.that(b.at != null && b.at.equals(g.anchor()), "the business trades from it");
            }
            int shops = 0;
            for (Ledger.Building x : Ledger.buildings(id)) if (x.structure().equals("shop")) shops++;
            ok.that(shops == 1, "one shop in the register (" + shops + "), the old place vacated or taken down");
            PropertyKit.finish(helper, ok);
        });
    }

    /** The works and the tiers kept over a save and a load. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "bg05_saved")
    public static void bg05_saved(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Setup s = shopTown(helper, level, 14180000, true);
        helper.runAtTickTime(20, () -> {
            Kit.Expect ok = new Kit.Expect();
            UUID id = s.t().id();
            Business b = s.b();
            // Its works under way: short of room a fortnight, the builders commissioned.
            BigPremises.evidenceForTests(id, b, Businesses.todayForTests(level), 14, 6);
            BuildOrders.Quote q = BigPremises.bestQuoteForTests(level, s.t().v(), b);
            ok.that(q != null, "a quote");
            if (q != null) fund(s, q.total * 2L + 100);
            BigPremises.considerForTests(level, s.t().v(), b);
            String oid = BigPremises.projectOrderForTests(id, b);
            Kit.log("bg05 works: " + oid + " " + BigPremises.whyForTests(id, b));
            ok.that(oid != null && !oid.isEmpty(), "the works commissioned");
            BigPremises.reloadForTests(level.registryAccess());
            Businesses.reloadForTests(level.registryAccess());
            Business back = Businesses.of(id, "shop");
            ok.that(back != null && oid != null && oid.equals(BigPremises.projectOrderForTests(id, back)), "the works are still the business's after a load");
            ok.that(back != null && BigPremises.investedForTests(id, back) > 0, "and what it put in");
            // Put up at once (the works called off, the unspent back in its till), and loaded again: still large.
            if (back != null) {
                String said = BigPremises.adminGrow(level, s.t().v(), back);
                Kit.log("bg05 grow: " + said);
                ok.that(!said.startsWith("!"), "large at once: " + said);
                ok.that(oid == null || !BuildOrders.orderForTests(oid).getString("status").equals("open"), "the open order called off");
                BigPremises.reloadForTests(level.registryAccess());
                Businesses.reloadForTests(level.registryAccess());
                Business b2 = Businesses.of(id, "shop");
                Ledger.Building again = b2 == null ? null : BigPremises.buildingOf(id, b2);
                ok.that(again != null && BigPremises.tierAt(again) == BigPremises.Tier.LARGE && BigPremises.drawingOf(again).equals("shop_large"),
                    "the large shop is large after a load: " + (again == null ? "none" : BigPremises.drawingOf(again)));
                if (again != null) ok.that(BuildGoal.plan("shop", again.anchor(), again.facing(), 13).size() == BuildGoal.plan("shop_large", again.anchor(), again.facing(), 13).size(),
                    "and every look-up by its anchor reads the large drawing");
                ok.that(b2 != null && BigPremises.projectOrderForTests(id, b2) == null, "no works left hanging");
            }
            PropertyKit.finish(helper, ok);
        });
    }
}
