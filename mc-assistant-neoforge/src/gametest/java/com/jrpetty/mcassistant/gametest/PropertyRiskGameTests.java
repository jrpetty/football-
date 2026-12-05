package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.Showcase;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Business;
import com.jrpetty.mcassistant.entity.Businesses;
import com.jrpetty.mcassistant.entity.Disasters;
import com.jrpetty.mcassistant.entity.EconRegion;
import com.jrpetty.mcassistant.entity.Enterprise;
import com.jrpetty.mcassistant.entity.FireBrigade;
import com.jrpetty.mcassistant.entity.Homes;
import com.jrpetty.mcassistant.entity.HousingMarket;
import com.jrpetty.mcassistant.entity.Identity;
import com.jrpetty.mcassistant.entity.Insurance;
import com.jrpetty.mcassistant.entity.LandValue;
import com.jrpetty.mcassistant.entity.Landlords;
import com.jrpetty.mcassistant.entity.LawBook;
import com.jrpetty.mcassistant.entity.MarketMaker;
import com.jrpetty.mcassistant.entity.Rebuilding;
import com.jrpetty.mcassistant.entity.Shipments;
import com.jrpetty.mcassistant.entity.Values;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [wpc] Risk and property, cause to effect: a timber house by a forge priced dearer to insure than a stone one; a fire's
 * claim paid out of the insurer's till by its adjuster the next morning and the owner commissioning the builders with it;
 * an uninsured owner paying the builders out of its own purse, and a poor one left with a ruin; an insurer that cannot meet
 * its claims paying a share and going under; a well-off folk buying a house to let and its rent coming in weekly; a rent cap
 * holding the rent (and a grasping landlord selling up); land by the square dearer than at the edge, and a tannery taking
 * value off; a load lost on the road paid by the insurer, not refunded by the seller.
 *
 * <p>Each on its own ground, x 31100000 on (each test 6000 apart), z 103000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class PropertyRiskGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 103000, X0 = 31100000;

    private record Town(UUID id, Villages.Village v, BlockPos heart, List<VillageFolkEntity> folk) {}

    // ============================================================ the ground

    private static Town town(GameTestHelper helper, ServerLevel level, int x, int n, int purse) {
        Kit.reset(level);
        LandValue.resetForTests();
        Landlords.forceForTests(null);
        Enterprise.autoForTests(false);
        Businesses.spareAllForTests(true);
        HousingMarket.openForTests(true);
        level.setDayTime(24000L * 8 + 7000);                                // past the morning's business: only ours runs
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        List<VillageFolkEntity> folk = new ArrayList<>();
        UUID id = null;
        for (int i = 0; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x - 8 + (i % 8) * 2, Z - 6 + (i / 8) * 2), 0.0F);
            helper.assertTrue(f != null, "folk " + i + " raised at " + x);
            f.ensurePersona();
            f.setJob(StationTask.FARM);
            f.keepTradeForTests();
            f.rentFree(false);
            f.spend(f.purse());
            f.earn(purse);
            id = f.ownerId();
            folk.add(f);
        }
        helper.assertTrue(id != null, "a town at " + x);
        Villages.ageForTests(id, Villages.Age.STONE);
        Ledger.addCoins(id, 600);
        MarketMaker.openForTests(level, Villages.get(id));
        return new Town(id, Villages.get(id), heart, folk);
    }

    /** The stores: nothing but planks, stone and brick enough to rebuild with, in one chest by the heart. */
    private static void stores(ServerLevel level, Town t) {
        for (BlockPos p : Villages.storeChests(level, t.id())) {
            if (level.getBlockEntity(p) instanceof Container c) { c.clearContent(); c.setChanged(); }
        }
        BlockPos at = Kit.surface(level, t.heart().getX() + 10, t.heart().getZ() + 8);
        level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        ZoneChests.mark(level, at);
        Container c = (Container) level.getBlockEntity(at);
        for (int i = 0; i < 6; i++) c.setItem(i, new ItemStack(Items.OAK_PLANKS, 64));
        c.setItem(6, new ItemStack(Items.SPRUCE_LOG, 32));
        c.setItem(7, new ItemStack(Items.PAPER, 16));
        for (int i = 8; i < 12; i++) c.setItem(i, new ItemStack(Items.STONE_BRICKS, 64));
        for (int i = 12; i < 15; i++) c.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        c.setItem(15, new ItemStack(Items.BRICKS, 64));
        c.setItem(16, new ItemStack(Items.STONE, 64));
        c.setChanged();
        Villages.forgetStores(t.id());
        Villages.forgetStock();
    }

    private static final Showcase.Palette STONE = new Showcase.Palette(Blocks.STONE_BRICKS, Blocks.STONE_BRICKS, Blocks.STONE_BRICK_STAIRS,
        Blocks.STONE_BRICK_SLAB, Blocks.STONE_BRICKS, Blocks.STONE_BRICKS, Blocks.IRON_DOOR, Blocks.COBBLESTONE_WALL, Blocks.OAK_FENCE_GATE,
        Blocks.WHITE_BED, Blocks.WHITE_CARPET);

    /** A house stamped in a palette and put on the town's books. */
    private static BlockPos house(ServerLevel level, Town t, int dx, int dz, Showcase.Palette p) {
        BlockPos at = Kit.surface(level, t.heart().getX() + dx, t.heart().getZ() + dz);
        BuildGoal.stamp(level, "house", at, Direction.NORTH, 13, Showcase.painter(p));
        Ledger.built(t.id(), "house", at, Direction.NORTH);
        Homes.enrolForTests(t.id());
        return at;
    }

    private static long day(ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    private static void done() {
        Enterprise.autoForTests(true);
        Businesses.spareAllForTests(false);
        HousingMarket.openForTests(null);
        Landlords.forceForTests(null);
    }

    /** An insurer founded by this folk, its till so many coins. */
    private static Business insurer(GameTestHelper helper, ServerLevel level, Town t, VillageFolkEntity f, int coins) {
        Business b = Enterprise.foundForTests(level, t.v(), "insurer", f);
        helper.assertTrue(b != null, "the insurer opened");
        b.till = coins * 100L;
        return b;
    }

    /** Fire: a flame by the house, the brigade sees it; so many of its planks burnt; out. The burnt blocks, as they stood. */
    private static List<BlockPos> burn(GameTestHelper helper, ServerLevel level, UUID id, BlockPos anchor, int most) {
        GameRules.BooleanValue rule = level.getGameRules().getRule(GameRules.RULE_DOFIRETICK);
        boolean was = rule.get();
        rule.set(false, level.getServer());
        List<BlockPos> wall = new ArrayList<>();
        for (BuildGoal.Placement p : BuildGoal.plan("house", anchor, Direction.NORTH, 13)) {
            BlockState st = level.getBlockState(p.pos());
            if ((st.is(Blocks.OAK_PLANKS) || st.is(Blocks.STONE_BRICKS)) && p.pos().getY() > anchor.getY()) wall.add(p.pos());
        }
        helper.assertTrue(wall.size() >= most, "the house has " + most + " blocks of wall to burn: " + wall.size());
        BlockPos flame = wall.get(0).north().north();
        for (BlockPos q : wall) if (q.getZ() == anchor.getZ() - 3) { flame = q.north(); break; }
        level.setBlock(flame, BaseFireBlock.getState(level, flame), 3);
        FireBrigade.watchForTests(level, id);
        List<BlockPos> burnt = new ArrayList<>();
        for (int i = 0; i < most; i++) {
            burnt.add(wall.get(i));
            level.setBlock(wall.get(i), Blocks.AIR.defaultBlockState(), 3);
        }
        level.removeBlock(flame, false);
        FireBrigade.watchForTests(level, id);
        rule.set(was, level.getServer());
        return burnt;
    }

    // ============================================================ pr01: a premium priced from the real risk

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "pr01_premium")
    public static void pr01_premium(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, X0, 4, 60);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            BlockPos timber = house(level, t, 26, 20, Showcase.OAK), stone = house(level, t, -26, 20, STONE);
            // A forge against the timber house's east wall, lit, its planks right beside it.
            BlockPos forge = timber.offset(3, 1, 0);
            level.setBlock(forge, Blocks.FURNACE.defaultBlockState().setValue(AbstractFurnaceBlock.LIT, true), 3);
            Homes.liveForTests(t.id(), timber, List.of(t.folk().get(0)), Homes.Tenure.OWNED, null, "");
            Homes.liveForTests(t.id(), stone, List.of(t.folk().get(1)), Homes.Tenure.OWNED, null, "");
            Insurance.Quote qt = Insurance.quoteForTests(level, t.id(), timber, Insurance.Cover.BUILDING);
            Insurance.Quote qs = Insurance.quoteForTests(level, t.id(), stone, Insurance.Cover.BUILDING);
            Kit.log("pr01 timber by a forge: " + qt.premium() + "c a week on " + qt.sum() + " (rate " + qt.risk().rate() + ", timber " + qt.risk().timber()
                + ", forge " + qt.risk().forge() + ": " + qt.risk().why() + ") | stone: " + qs.premium() + "c on " + qs.sum() + " (rate " + qs.risk().rate()
                + ", timber " + qs.risk().timber() + ": " + qs.risk().why() + ")");
            ok.that(qt.risk().forge() && !qs.risk().forge(), "the forge beside the timber is seen, and none by the stone house");
            ok.that(qt.risk().timber() > qs.risk().timber() + 0.3, "the timber house burns, the stone one hardly: " + qt.risk().timber() + " / " + qs.risk().timber());
            ok.that(qt.risk().rate() > qs.risk().rate() * 2, "its rate more than twice the stone's: " + qt.risk().rate() + " / " + qs.risk().rate());
            ok.that(qt.premium() > qs.premium(), "and its premium dearer: " + qt.premium() + " / " + qs.premium());
            ok.that(qt.excess() == Math.max(1, qt.sum() / 10), "an excess of a tenth: " + qt.excess());
            // Past fires on that ground: dearer again.
            Insurance.historyForTests(t.id(), stone, 2);
            Insurance.Quote qs2 = Insurance.quoteForTests(level, t.id(), stone, Insurance.Cover.BUILDING);
            ok.that(qs2.risk().rate() > qs.risk().rate() * 1.4, "two fires on the stone house's ground put its rate up: " + qs.risk().rate() + " -> " + qs2.risk().rate());
            done();
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ pr02: a fire's claim, and the owner commissions the rebuild

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "pr02_fire_claim")
    public static void pr02_fire_claim(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, X0 + 6000, 4, 60);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            Disasters.onForTests(true);
            stores(level, t);
            BlockPos h = house(level, t, 26, 20, Showcase.OAK);
            VillageFolkEntity owner = t.folk().get(1);
            Homes.liveForTests(t.id(), h, List.of(owner), Homes.Tenure.OWNED, null, "");
            Business office = insurer(helper, level, t, t.folk().get(0), 400);
            CompoundTag pol = Insurance.folkBuysForTests(level, t.v(), owner, h, Insurance.Cover.BUILDING);
            ok.that(pol != null, "the owner insured its house with " + office.name);
            if (pol == null) { helper.fail(ok.summary()); return; }
            long till0 = office.till;
            int purse0 = owner.purse();
            List<BlockPos> burnt = burn(helper, level, t.id(), h, 30);
            long quote = Rebuilding.quoteForTests(t.id(), h);
            String state = Rebuilding.stateForTests(t.id(), h);
            int put0 = Rebuilding.workForTests(level, t.id());
            Kit.log("pr02 the fire: " + burnt.size() + " burnt; the builders' quote " + quote + "p, state " + state + ", claims pending "
                + Insurance.pendingForTests(t.id()) + "; worked before the money: " + put0);
            ok.that(quote > 0 && "waiting".equals(state), "an owner's house: quoted, waiting for its money: " + quote + ", " + state);
            ok.that(Insurance.pendingForTests(t.id()) == 1, "a claim lodged for the adjuster: " + Insurance.pendingForTests(t.id()));
            ok.that(put0 == 0, "the town's stores do not rebuild an owner's house for nothing: " + put0);
            // The next morning: the adjuster walks it, the claim is paid from the till, the owner commissions the builders.
            level.setDayTime(level.getDayTime() + 24000L);
            Insurance.morningForTests(level, t.v(), day(level));
            long paid = till0 - office.till;
            int covered = (int) Math.min(pol.getInt("sum"), (quote + 99) / 100);
            long owed = Math.max(0, covered - Insurance.excessOn(pol, covered)) * 100L;
            long escrow = Rebuilding.escrowPence(t.id());
            Kit.log("pr02 next morning: till " + till0 + " -> " + office.till + " (paid " + paid + ", owed " + owed + "); owner's purse " + purse0 + " -> "
                + owner.purse() + "; held for the builders " + escrow + "; state " + Rebuilding.stateForTests(t.id(), h) + "; claims " + Insurance.claimsOf(t.id(), null));
            ok.that(paid > 0 && paid == owed, "the claim paid out of the insurer's till, the quote less the excess: " + paid + " = " + owed);
            ok.that("funded".equals(Rebuilding.stateForTests(t.id(), h)) && escrow > 0, "the owner commissioned the builders: " + escrow);
            ok.that(owner.purse() == purse0 + paid / 100 - (quote + 99) / 100, "with the claim and its own coin: " + owner.purse());
            // The builders at it: every block back, paid for as it goes in.
            long cash0 = MarketMaker.cash(t.id());
            int put = Rebuilding.workForTests(level, t.id());
            int back = 0;
            for (BlockPos p : burnt) if (!level.getBlockState(p).isAir()) back++;
            Kit.log("pr02 rebuilt: " + put + " put back, " + back + " of " + burnt.size() + " standing; market cash " + cash0 + " -> " + MarketMaker.cash(t.id())
                + "; held " + Rebuilding.escrowPence(t.id()) + "; state '" + Rebuilding.stateForTests(t.id(), h) + "'");
            ok.that(back == burnt.size(), "the house stands again: " + back + " of " + burnt.size() + " (waits '" + Rebuilding.waitsForTests(t.id()) + "')");
            ok.that(MarketMaker.cash(t.id()) >= cash0, "its makings paid for to the market: " + cash0 + " -> " + MarketMaker.cash(t.id()));
            ok.that(Rebuilding.escrowPence(t.id()) == 0 && Rebuilding.stateForTests(t.id(), h).isEmpty(), "the commission settled: nothing held");
            done();
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ pr03: uninsured: its own purse, or a ruin

    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "pr03_uninsured")
    public static void pr03_uninsured(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, X0 + 12000, 4, 0);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            Disasters.onForTests(true);
            stores(level, t);
            BlockPos rich = house(level, t, 26, 20, Showcase.OAK), poor = house(level, t, -26, 20, Showcase.OAK);
            VillageFolkEntity a = t.folk().get(1), b = t.folk().get(2);
            a.earn(400);
            Homes.liveForTests(t.id(), rich, List.of(a), Homes.Tenure.OWNED, null, "");
            Homes.liveForTests(t.id(), poor, List.of(b), Homes.Tenure.OWNED, null, "");
            int purseA = a.purse();
            burn(helper, level, t.id(), rich, 20);
            long quoteA = Rebuilding.quoteForTests(t.id(), rich);
            String stateA = Rebuilding.stateForTests(t.id(), rich);
            Kit.log("pr03 the uninsured well-off owner: quote " + quoteA + "p, state " + stateA + ", purse " + purseA + " -> " + a.purse());
            ok.that("funded".equals(stateA) && a.purse() == purseA - (int) ((quoteA + 99) / 100), "paid the builders out of its own purse: " + a.purse());
            b.spend(b.purse());                                             // not a coin to its name
            burn(helper, level, t.id(), poor, 20);
            String stateB = Rebuilding.stateForTests(t.id(), poor);
            Kit.log("pr03 the uninsured poor owner: state " + stateB + ", purse " + b.purse() + ", waits '" + Rebuilding.waitsForTests(t.id()) + "'");
            ok.that("ruin".equals(stateB), "a poor owner with no cover is left with a ruin: " + stateB);
            int put = Rebuilding.workForTests(level, t.id());
            ok.that(put >= 20, "the builders put back the paid-for house: " + put);
            ok.that("ruin".equals(Rebuilding.stateForTests(t.id(), poor)), "the ruin waits for its owner's coin");
            // It earns, and the next morning it commissions the work after all.
            b.earn(400);
            level.setDayTime(level.getDayTime() + 24000L);
            Insurance.morningForTests(level, t.v(), day(level));
            ok.that("funded".equals(Rebuilding.stateForTests(t.id(), poor)), "with the coin, it commissions the builders: " + Rebuilding.stateForTests(t.id(), poor));
            done();
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ pr04: an insurer goes bust

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "pr04_bust")
    public static void pr04_bust(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, X0 + 18000, 5, 60);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            BlockPos h1 = house(level, t, 26, 20, Showcase.OAK), h2 = house(level, t, -26, 20, Showcase.OAK);
            VillageFolkEntity a = t.folk().get(1), b = t.folk().get(2);
            Homes.liveForTests(t.id(), h1, List.of(a), Homes.Tenure.OWNED, null, "");
            Homes.liveForTests(t.id(), h2, List.of(b), Homes.Tenure.OWNED, null, "");
            Business office = insurer(helper, level, t, t.folk().get(0), 0);
            CompoundTag p1 = Insurance.folkBuysForTests(level, t.v(), a, h1, Insurance.Cover.BUILDING);
            CompoundTag p2 = Insurance.folkBuysForTests(level, t.v(), b, h2, Insurance.Cover.BUILDING);
            ok.that(p1 != null && p2 != null, "both insured");
            if (p1 == null || p2 == null) { helper.fail(ok.summary()); return; }
            office.till = 20 * 100L;                                         // a thin reserve
            long d = day(level);
            int sum = p1.getInt("sum");
            Insurance.fire(level, t.id(), h1, sum, 40, "a test fire", d);   // both burnt to the ground, near enough
            Insurance.fire(level, t.id(), h2, sum, 40, "a test fire", d);
            int a0 = a.purse(), b0 = b.purse();
            long owedEach = (sum - Insurance.excessOn(p1, sum)) * 100L;
            Insurance.settleForTests(level, t.v(), d + 1);
            int gotA = a.purse() - a0, gotB = b.purse() - b0;
            Kit.log("pr04 claims of " + owedEach + "p each on a till of 2000p: paid " + gotA + "c and " + gotB + "c; till " + office.till + "; open " + office.open
                + "; policies lapsed " + p1.getBoolean("lapsed") + "/" + p2.getBoolean("lapsed") + "; " + Insurance.officeLines(level, t.id()));
            ok.that(gotA > 0 && gotB > 0 && gotA + gotB <= 20, "each claimant a share of the till, no more than it held: " + gotA + " + " + gotB);
            ok.that((gotA + gotB) * 100L < 2 * owedEach, "less than was owed: " + (gotA + gotB) + "c of " + 2 * owedEach / 100);
            ok.that(p1.getBoolean("lapsed") && p2.getBoolean("lapsed"), "its policies lapsed");
            ok.that(!office.open || Insurance.insurer(t.id(), d + 1) == null || Insurance.insurer(t.id(), d + 1).firm() != office, "the insurer is finished");
            done();
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ pr05: a folk buys a house to let, and rent comes in weekly

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "pr05_landlord")
    public static void pr05_landlord(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, X0 + 24000, 6, 30);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            Homes.saleForTests(true);
            List<BlockPos> hs = new ArrayList<>();
            for (int i = 0; i < 6; i++) hs.add(house(level, t, -40 + 16 * i, 30, Showcase.OAK));
            VillageFolkEntity lord = t.folk().get(0);
            for (Values.Value val : Values.Value.values()) Values.setForTests(lord, val, val == Values.Value.WEALTH ? 100 : 0);
            lord.earn(500);
            int lord0 = lord.purse(), treasury0 = Ledger.coins(t.id());
            Landlords.forceForTests(true);
            Landlords.morningForTests(level, t.v(), day(level));
            BlockPos let = null;
            for (BlockPos h : hs) if (lord.getUUID().equals(Landlords.landlordForTests(t.id(), h))) let = h;
            Kit.log("pr05 the merchant's purse " + lord0 + " -> " + lord.purse() + "; treasury " + treasury0 + " -> " + Ledger.coins(t.id()) + "; bought " + let);
            ok.that(let != null, "a well-off merchant bought a house to let");
            if (let == null) { Homes.saleForTests(null); done(); helper.fail(ok.summary()); return; }
            int price = lord0 - lord.purse();
            ok.that(price > 0 && Ledger.coins(t.id()) == treasury0 + price, "from the council, its price into the treasury: " + price);
            // A household moves in as its tenants; rent day comes round weekly.
            VillageFolkEntity tenant = t.folk().get(3);
            tenant.earn(200);
            Homes.liveForTests(t.id(), let, List.of(tenant), Homes.Tenure.RENTED, lord.getUUID(), lord.displayNameCap());
            Landlords.rentForTests(t.id(), let, Landlords.askingForTests(t.id(), let, lord));
            int rent = Landlords.rentForTests(t.id(), let);
            long d0 = day(level);
            Homes.paydayForTests(level, t.v());                              // the tenancy's first day
            int ten0 = tenant.purse(), l0 = lord.purse();
            for (int k = 1; k <= 6; k++) {
                level.setDayTime((d0 + k) * 24000L + 7000);
                Homes.paydayForTests(level, t.v());
            }
            int midTenant = tenant.purse(), midLord = lord.purse();
            level.setDayTime((d0 + 7) * 24000L + 7000);
            Homes.paydayForTests(level, t.v());
            Kit.log("pr05 rent " + rent + "c a day (going " + Landlords.goingForTests(t.id(), let) + "): tenant " + ten0 + " -> " + midTenant + " (six days) -> " + tenant.purse()
                + "; landlord " + l0 + " -> " + midLord + " -> " + lord.purse() + " | " + Landlords.lines(t.id()));
            ok.that(midTenant == ten0 && midLord == l0, "nothing between rent days: " + midTenant + ", " + midLord);
            ok.that(tenant.purse() == ten0 - 7 * rent && lord.purse() == l0 + 7 * rent, "a week's rent out of the tenant's purse into the landlord's: " + 7 * rent);
            ok.that(rent >= Landlords.goingForTests(t.id(), let), "a merchant asks the going rent or more: " + rent);
            Homes.saleForTests(null);
            done();
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ pr06: a rent cap

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "pr06_rent_cap")
    public static void pr06_rent_cap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, X0 + 30000, 5, 30);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            Identity.liveForTests();
            Identity.rec(t.id()).seeded = true;                              // the town's own law-book, read as it stands
            LawBook.setForTests(t.id(), LawBook.Law.RENT, 0);                 // no cap to begin with
            Homes.saleForTests(true);
            List<BlockPos> hs = new ArrayList<>();
            for (int i = 0; i < 5; i++) hs.add(house(level, t, -40 + 16 * i, 30, Showcase.OAK));
            VillageFolkEntity lord = t.folk().get(0);
            for (Values.Value val : Values.Value.values()) Values.setForTests(lord, val, val == Values.Value.WEALTH ? 100 : 0);
            lord.earn(500);
            BlockPos let = hs.get(2);
            ok.that(Landlords.buyForTests(level, t.v(), lord, let), "the merchant bought a house to let");
            VillageFolkEntity tenant = t.folk().get(2);
            tenant.earn(100);
            Homes.liveForTests(t.id(), let, List.of(tenant), Homes.Tenure.RENTED, lord.getUUID(), lord.displayNameCap());
            int going = Landlords.goingForTests(t.id(), let);
            int asked = Landlords.askingForTests(t.id(), let, lord);
            Landlords.rentForTests(t.id(), let, asked);
            LawBook.setForTests(t.id(), LawBook.Law.RENT, 1);
            int capped = Landlords.askingForTests(t.id(), let, lord);
            Homes.paydayForTests(level, t.v());
            int after = Landlords.rentForTests(t.id(), let);
            Kit.log("pr06 going " + going + ", the merchant asked " + asked + "; under the cap it asks " + capped + "; the rent on the house " + asked + " -> " + after
                + " | " + Landlords.capWords(t.id()));
            ok.that(asked > going, "a merchant asks over the going rent: " + asked + " > " + going);
            ok.that(capped == going && after == going, "the cap holds it to the going rent: " + capped + ", " + after);
            // The grasping landlord sells up to the council under the cap.
            int treasury0 = Ledger.coins(t.id()), lord0 = lord.purse();
            Landlords.forceForTests(true);
            Landlords.morningForTests(level, t.v(), day(level) + 1);
            Kit.log("pr06 sold up: landlord now " + Landlords.landlordForTests(t.id(), let) + "; treasury " + treasury0 + " -> " + Ledger.coins(t.id()) + "; purse "
                + lord0 + " -> " + lord.purse());
            String books = Landlords.lines(t.id()).get(0);
            ok.that(Landlords.landlordForTests(t.id(), let) == null && !books.contains(" 0 sold up"),
                "a grasping landlord sold the house back to the council under the cap: " + books);
            LawBook.setForTests(t.id(), LawBook.Law.RENT, 0);
            Homes.saleForTests(null);
            done();
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ pr07: land by the square, at the edge, beside a tannery

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "pr07_land_value")
    public static void pr07_land_value(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, X0 + 36000, 4, 30);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            BlockPos square = house(level, t, 20, 6, Showcase.OAK), mid = house(level, t, 6, 44, Showcase.OAK), edge = house(level, t, 62, 58, Showcase.OAK);
            double fs = LandValue.factor(t.id(), square), fm = LandValue.factor(t.id(), mid), fe = LandValue.factor(t.id(), edge);
            int ps = Homes.priceAtForTests(t.id(), square), pe = Homes.priceAtForTests(t.id(), edge);
            Kit.log("pr07 by the square " + LandValue.words(t.id(), square) + " | out " + LandValue.words(t.id(), mid) + " | the edge " + LandValue.words(t.id(), edge));
            ok.that(fs > fe + 0.15, "land by the square worth more than at the edge: " + fs + " / " + fe);
            ok.that(fs >= fm && fm >= fe, "and falling away between: " + fs + ", " + fm + ", " + fe);
            ok.that(ps > pe, "and the same house costs more by the square than at the edge: " + ps + " / " + pe);
            // A tannery goes up beside the middle house: its lot is worth less.
            Ledger.built(t.id(), "tannery", mid.offset(9, 0, 0), Direction.NORTH);
            double fm2 = LandValue.factor(t.id(), mid);
            Kit.log("pr07 a tannery beside it: " + fm + " -> " + fm2 + " | " + LandValue.words(t.id(), mid));
            ok.that(fm2 < fm - 0.03, "a nuisance lowers its value: " + fm + " -> " + fm2);
            CompoundTag rep = LandValue.report(level, t.id());
            ok.that(rep.getInt("side") > 0 && rep.getByteArray("grid").length == rep.getInt("side") * rep.getInt("side") && rep.getInt("hi") > rep.getInt("lo"),
                "the Property page's heat map: " + rep.getInt("side") + " a side, " + rep.getInt("lo") + "%-" + rep.getInt("hi") + "%");
            done();
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    // ============================================================ pr08: a load lost on the road, paid by the insurer

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "pr08_lost_load")
    public static void pr08_lost_load(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Town t = town(helper, level, X0 + 42000, 4, 30);
        helper.runAtTickTime(5, () -> {
            Kit.Expect ok = new Kit.Expect();
            Business office = insurer(helper, level, t, t.folk().get(0), 300);
            UUID seller = UUID.randomUUID(), ship = UUID.randomUUID();
            MarketMaker.cashIn(t.id(), 5000);
            long cash0 = MarketMaker.cash(t.id()), till0 = office.till;
            int premium = EconRegion.pendForTests(level, t.id(), seller, ship, 4000, 800);
            long cash1 = MarketMaker.cash(t.id()), till1 = office.till;
            Kit.log("pr08 a load of 48c insured: premium " + premium + "c; market cash " + cash0 + " -> " + cash1 + "; the office's till " + till0 + " -> " + till1);
            ok.that(premium > 0 && cash1 == cash0 - premium * 100L && till1 == till0 + premium * 100L, "the market insured the load, its premium to the office");
            Shipments.Shipment s = new Shipments.Shipment(ship, seller, t.id(), EconRegion.CONTRACT + t.id() + "/wheat", List.of(new ItemStack(Items.WHEAT, 16)), 0, day(level), day(level) + 1);
            EconRegion.lostForTests(level, s, "a river in flood");
            long cash2 = MarketMaker.cash(t.id()), till2 = office.till;
            Kit.log("pr08 lost: market cash " + cash1 + " -> " + cash2 + "; the office's till " + till1 + " -> " + till2 + "; claims " + Insurance.claimsOf(t.id(), null));
            ok.that(till2 < till1 && cash2 - cash1 == till1 - till2, "the insurer paid the market for the load, out of its till: " + (till1 - till2));
            ok.that(cash2 - cash1 == (48 - Math.max(1, 48 / 10)) * 100L, "the load's worth less the excess: " + (cash2 - cash1));
            done();
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }
}
