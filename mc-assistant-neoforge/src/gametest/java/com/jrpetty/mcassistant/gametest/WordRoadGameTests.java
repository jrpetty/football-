package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Business;
import com.jrpetty.mcassistant.entity.BusinessTypes;
import com.jrpetty.mcassistant.entity.Businesses;
import com.jrpetty.mcassistant.entity.Coaches;
import com.jrpetty.mcassistant.entity.CoinCensus;
import com.jrpetty.mcassistant.entity.Crime;
import com.jrpetty.mcassistant.entity.Enterprise;
import com.jrpetty.mcassistant.entity.Factions;
import com.jrpetty.mcassistant.entity.FeeFirms;
import com.jrpetty.mcassistant.entity.Fences;
import com.jrpetty.mcassistant.entity.Gazette;
import com.jrpetty.mcassistant.entity.Influence;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.MarketMaker;
import com.jrpetty.mcassistant.entity.PlayerFamily;
import com.jrpetty.mcassistant.entity.Press;
import com.jrpetty.mcassistant.entity.PressDesk;
import com.jrpetty.mcassistant.entity.PressLines;
import com.jrpetty.mcassistant.entity.PropertyBook;
import com.jrpetty.mcassistant.entity.Strain;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.item.CoachTicketItem;
import com.jrpetty.mcassistant.item.PressItems;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * [wpd] Word and road, cause to effect: a fee-earning firm's coin out of real purses into its till; the paper's press
 * bought and its issue printed and sold, its reporter printing only what it saw, its line drawing its readers (and two
 * opposite lines cancelling), letters and adverts; the coach built of real makings and the town's horses bought, its
 * commuters taking a post over the road and paid there, every coin booked both sides; fares to their operators; a
 * player's ticket and ride; the fence buying in at a third and selling on, the trail it leaves; a marriage strained by
 * want, rows heard next door, a parting and a mending; a player's marriage neglected and mended; the Gazette's sections.
 *
 * <p>Each on its own ground, x 26700000 on (each test 6000 apart; a second town 600 off), z 97000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class WordRoadGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 97000, X0 = 26700000;

    private record Town(UUID id, Villages.Village v, List<VillageFolkEntity> folk) {}

    // ============================================================ the ground

    private static Town town(GameTestHelper helper, ServerLevel level, int x, int n, int purse, StationTask trade, ItemStack... goods) {
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        UUID id = null;
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x - 8 + (i % 8) * 2, Z - 6 + (i / 8) * 2), 0.0F);
            helper.assertTrue(f != null, "folk " + i + " raised at " + x);
            f.ensurePersona();
            f.setJob(trade);
            f.keepTradeForTests();
            f.spend(f.purse());
            f.earn(purse);
            id = f.ownerId();
            folk.add(f);
        }
        helper.assertTrue(id != null, "a town at " + x);
        for (int k = 0; k < 2; k++) {
            BlockPos at = Kit.surface(level, x + 10 + k, Z + 8);
            level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
            ZoneChests.mark(level, at);
            Container c = (Container) level.getBlockEntity(at);
            if (k == 0) for (int i = 0; i < goods.length && i < c.getContainerSize(); i++) c.setItem(i, goods[i].copy());
            c.setChanged();
        }
        Villages.forgetStores(id);
        Ledger.addCoins(id, 600);
        MarketMaker.openForTests(level, Villages.get(id));
        return new Town(id, Villages.get(id), folk);
    }

    private static ItemStack[] pressStores() {
        return new ItemStack[]{ new ItemStack(Items.PAPER, 64), new ItemStack(Items.PAPER, 64), new ItemStack(Items.INK_SAC, 32), new ItemStack(Items.PISTON, 4),
            new ItemStack(Items.IRON_INGOT, 32), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.WHEAT, 64), new ItemStack(Items.LEATHER, 16) };
    }

    private static long day(ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    private static void at(ServerLevel level, long day) {
        level.setDayTime(day * 24000L + 1000L);
    }

    private static int stock(ServerLevel level, UUID id, Item it) {
        return Market.stock(level, id, s -> s.is(it));
    }

    private static void reset(ServerLevel level) {
        Kit.reset(level);
        Enterprise.autoForTests(false);
        Businesses.spareAllForTests(true);
        Press.resetForTests();
        PressDesk.resetForTests();
    }

    private static void done() {
        Enterprise.autoForTests(true);
        Businesses.spareAllForTests(false);
    }

    /** A paper founded by the first folk (at its trade), its first hand the reporter. */
    private static Business paper(GameTestHelper helper, ServerLevel level, Town t) {
        Business b = Enterprise.foundForTests(level, t.v(), "newspaper", t.folk().get(0));
        helper.assertTrue(b != null, "the paper opened");
        return b;
    }

    // ============================================================ wd01 a fee-earning firm

    /**
     * A newspaper is a kind that earns fees (no wares): the town's want of it weighed from its readers; a copy's coin out of
     * a reader's purse into the paper's till and onto its books as a fee, the census unmoved (coin moved, none made); a
     * player's fee out of its account into the till.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "wd01_fee_firm")
    public static void wd01_fee_firm(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        reset(level);
        at(level, 40);
        Town t = town(helper, level, X0, 22, 20, StationTask.SHOP, pressStores());
        helper.runAtTickTime(5, () -> {
            try {
                Kit.Expect ok = new Kit.Expect();
                BusinessTypes.BusinessType kind = BusinessTypes.of("newspaper");
                ok.that(kind != null && kind.earnsFees() && kind.wares().isEmpty(), "the newspaper earns fees and sells no wares");
                Enterprise.Opportunity o = Enterprise.weighForTests(level, t.v(), "newspaper");
                ok.that(o != null && o.demand() > 0 && o.startup() > 0, "the town's want of a paper weighed: " + (o == null ? "none" : o.words()));
                Business b = paper(helper, level, t);
                ok.that(b.name.contains(Villages.name(t.id())) && b.name.endsWith("Courier"), "named for its town: " + b.name);
                VillageFolkEntity reader = t.folk().get(5);
                long count = CoinCensus.count(t.id());
                int purse = reader.purse();
                long till = b.till;
                ok.that(FeeFirms.chargeFolk(level, b, reader, 1, "copy", 1), "a reader paid for a copy");
                ok.that(reader.purse() == purse - 1 && b.till == till + 100, "its coin out of the purse into the till: " + reader.purse() + ", " + b.till);
                ok.that(FeeFirms.units7(level, t.id(), b) == 1, "a copy on the books: " + FeeFirms.units7(level, t.id(), b));
                ok.that(CoinCensus.count(t.id()) == count, "the town's coin unmoved by it: " + count + " -> " + CoinCensus.count(t.id()));
                VillageFolkEntity broke = t.folk().get(6);
                broke.spend(broke.purse());
                ok.that(!FeeFirms.chargeFolk(level, b, broke, 1, "copy", 1), "no coin, no copy");
                ServerPlayer p = helper.makeMockServerPlayerInLevel();
                PropertyBook.putAccountForTests(t.id(), p.getUUID(), 10);
                long till2 = b.till;
                ok.that(FeeFirms.chargePlayer(level, b, p, 2, "advert", 1, "a test advert") == 2 && b.till == till2 + 200
                    && PropertyBook.accountForTests(t.id(), p.getUUID()) == 8, "a player's fee out of its account into the till");
                Kit.log("[VT] wd01 " + ok.summary());
                helper.assertTrue(ok.clean(), ok.summary());
                helper.succeed();
            } finally {
                done();
            }
        });
    }

    // ============================================================ wd02 the press and its issue

    /**
     * A paper's first morning: its press bought of the stores' makings in the firm's name and set up by its premises; the
     * day's issue composed (headline, columns, the editor's leader); copies sold to subscribers and on the street, each a
     * coin out of a purse; half a sheet of paper a copy used up out of the stores.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "wd02_press")
    public static void wd02_press(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        reset(level);
        at(level, 40);
        Town t = town(helper, level, X0 + 6000, 22, 20, StationTask.SHOP, pressStores());
        helper.runAtTickTime(5, () -> {
            try {
                Kit.Expect ok = new Kit.Expect();
                Business b = paper(helper, level, t);
                int paper0 = stock(level, t.id(), Items.PAPER), pistons0 = stock(level, t.id(), Items.PISTON);
                int purses0 = 0;
                for (VillageFolkEntity f : t.folk()) purses0 += f.purse();
                long till0 = b.till;
                Press.morningForTests(level, t.v(), b);
                CompoundTag r = FeeFirms.record(t.id(), b);
                ok.that(r != null && r.contains("press") && level.getBlockState(BlockPos.of(r.getLong("press"))).is(PressItems.PRINTING_PRESS.get()),
                    "a printing press set up: " + (r == null ? "" : r.getString("short")));
                ok.that(stock(level, t.id(), Items.PISTON) == pistons0 - 1, "its piston out of the stores: " + pistons0 + " -> " + stock(level, t.id(), Items.PISTON));
                CompoundTag issue = Press.issueForTests(t.id(), b);
                ok.that(!issue.getString("headline").isEmpty() && !issue.getString("leader").isEmpty() && issue.getList("cols", Tag.TAG_COMPOUND).size() > 0,
                    "the issue: \"" + issue.getString("headline") + "\", " + issue.getList("cols", Tag.TAG_COMPOUND).size() + " columns");
                int sold = Press.numbersForTests(t.id(), b).get("sold");
                int purses1 = 0;
                for (VillageFolkEntity f : t.folk()) purses1 += f.purse();
                ok.that(sold > 0, "copies sold: " + sold + " (" + Press.numbersForTests(t.id(), b) + ")");
                ok.that(purses0 - purses1 >= sold, "a coin a copy out of the purses: " + (purses0 - purses1) + " for " + sold);
                ok.that(b.last(day(level), 1).revenue >= sold * 100L, "the copies on its day's takings: " + b.last(day(level), 1).revenue);
                ok.that(stock(level, t.id(), Items.PAPER) < paper0, "paper used out of the stores: " + paper0 + " -> " + stock(level, t.id(), Items.PAPER));
                Kit.log("[VT] wd02 " + ok.summary() + "; till " + till0 + " -> " + b.till + "; " + issue);
                helper.assertTrue(ok.clean(), ok.summary());
                helper.succeed();
            } finally {
                done();
            }
        });
    }

    // ============================================================ wd14 no paper, no coach, where neither could ever run

    /**
     * [fit88] A town with no piston, nor the makings of one, and no horses: nobody opens a paper or a coach line in it, however many would
     * read or ride. One opened there all the same shuts on its fifth day and gives back what is left. With cobblestone, a redstone
     * and charcoal in the stores the paper is worth opening again: its press made of them, and the first issue printed in lampblack.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "wd14_fitted_out")
    public static void wd14_fitted_out(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        reset(level);
        at(level, 40);
        ItemStack[] bare = { new ItemStack(Items.PAPER, 64), new ItemStack(Items.IRON_INGOT, 32), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.WHEAT, 64), new ItemStack(Items.LEATHER, 16) };
        // (Plenty of planks and stone: twenty-two folk with no tools help themselves to both on their first morning.)
        ItemStack[] made = { new ItemStack(Items.PAPER, 64), new ItemStack(Items.IRON_INGOT, 32), new ItemStack(Items.REDSTONE, 8), new ItemStack(Items.CHARCOAL, 16),
            new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.OAK_PLANKS, 64),
            new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64) };
        Town poor = town(helper, level, X0 + 72000, 22, 20, StationTask.SHOP, bare);
        Town able = town(helper, level, X0 + 78000, 22, 20, StationTask.SHOP, made);
        helper.runAtTickTime(5, () -> {
            try {
                Kit.Expect ok = new Kit.Expect();
                String press = FeeFirms.lacksForTests(level, poor.v(), "newspaper"), coach = FeeFirms.lacksForTests(level, poor.v(), "coachline");
                Enterprise.Opportunity no = Enterprise.weighForTests(level, poor.v(), "newspaper"), yes = Enterprise.weighForTests(level, able.v(), "newspaper");
                ok.that(press != null && press.contains("piston"), "no piston to be had: " + press);
                ok.that(coach != null && coach.contains("horses"), "no horses for a coach: " + coach);
                ok.that(no != null && no.demand() > 0 && no.score() == 0, "readers, and no paper worth opening: " + (no == null ? "none" : no.words()));
                ok.that(yes != null && yes.score() > 0, "one worth opening where its press can be made: " + (yes == null ? "none" : yes.words()) + "; lacks " + FeeFirms.lacksForTests(level, able.v(), "newspaper"));
                Business b = paper(helper, level, poor);
                FeeFirms.morningForTests(level, poor.v(), b, day(level) + 4);
                ok.that(b.closedDay < 0, "four days in it still hopes");
                FeeFirms.morningForTests(level, poor.v(), b, day(level) + 5);
                ok.that(b.closedDay >= 0 && b.till == 0, "the fifth it shuts, what was left its owners': closed " + b.closedDay + ", till " + b.till);
                Business c = paper(helper, level, able);
                int stone = stock(level, able.id(), Items.COBBLESTONE), black = stock(level, able.id(), Items.CHARCOAL);
                Press.morningForTests(level, able.v(), c);
                CompoundTag r = FeeFirms.record(able.id(), c);
                ok.that(r.contains("press") && stock(level, able.id(), Items.COBBLESTONE) == stone - 4, "its press made of the stores' makings: " + r.getString("short"));
                ok.that(Press.numbersForTests(able.id(), c).get("sold") > 0 && stock(level, able.id(), Items.CHARCOAL) < black, "printed and sold in lampblack: " + Press.numbersForTests(able.id(), c));
                Kit.log("[VT] wd14 " + ok.summary());
                helper.assertTrue(ok.clean(), ok.summary());
                helper.succeed();
            } finally {
                done();
            }
        });
    }

    // ============================================================ wd03 the reporter prints what it saw

    /**
     * The reporter's notebook: something happening within its sight goes in the next issue's "Seen about town"; something
     * out of its sight does not, nor does anything it was only told.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "wd03_reporter")
    public static void wd03_reporter(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        reset(level);
        at(level, 40);
        Town t = town(helper, level, X0 + 12000, 22, 20, StationTask.SHOP, pressStores());
        helper.runAtTickTime(5, () -> {
            try {
                Kit.Expect ok = new Kit.Expect();
                Business b = paper(helper, level, t);
                Press.morningForTests(level, t.v(), b);
                CompoundTag r = FeeFirms.record(t.id(), b);
                ok.that(r != null && r.hasUUID("reporter"), "a reporter taken on: " + (r == null ? "" : r.getString("reporterName")));
                VillageFolkEntity rep = r == null || !r.hasUUID("reporter") ? null : (VillageFolkEntity) level.getEntity(r.getUUID("reporter"));
                ok.that(rep != null, "the reporter about");
                if (rep != null) {
                    Press.happened(level, t.id(), rep.blockPosition().east(3), "A cart lost a wheel by the well");
                    Press.happened(level, t.id(), rep.blockPosition().east(300), "A goat ate the mayor's hat");
                }
                at(level, 41);
                Press.morningForTests(level, t.v(), b);
                CompoundTag issue = Press.issueForTests(t.id(), b);
                String seen = issue.getList("seen", Tag.TAG_STRING).toString();
                ok.that(seen.contains("lost a wheel"), "what it saw is in the paper: " + seen);
                ok.that(!seen.contains("goat"), "what it did not see is not: " + seen);
                Kit.log("[VT] wd03 " + ok.summary());
                helper.assertTrue(ok.clean(), ok.summary());
                helper.succeed();
            } finally {
                done();
            }
        });
    }

    // ============================================================ wd04 the paper's line, felt

    /**
     * Readers drawn to the paper's line: after a week of mornings its subscribers carry a pull toward its party and a folk
     * too poor to read it carries none; a second paper of the opposite line, read by the same households, pulls them as
     * much the other way, so the two cancel.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "wd04_pull")
    public static void wd04_pull(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        reset(level);
        at(level, 40);
        Town t = town(helper, level, X0 + 18000, 22, 30, StationTask.SHOP, pressStores());
        helper.runAtTickTime(5, () -> {
            try {
                Kit.Expect ok = new Kit.Expect();
                Business a = paper(helper, level, t);
                CompoundTag ra = FeeFirms.record(t.id(), a);
                ra.putString("lean", Factions.Party.WATCH.name());
                ra.putBoolean("leanSet", true);
                VillageFolkEntity poor = t.folk().get(21);
                poor.spend(poor.purse());
                for (int d = 0; d < 6; d++) {
                    at(level, 41 + d);
                    for (VillageFolkEntity f : t.folk()) if (f != poor && f.purse() < 10) f.earn(10);
                    Press.morningForTests(level, t.v(), a);
                }
                int readers = 0;
                VillageFolkEntity one = null;
                for (VillageFolkEntity f : t.folk()) if (Press.pull(f, Factions.Party.WATCH) > 0) { readers++; one = f; }
                ok.that(readers >= 5, "its readers drawn to the Watch: " + readers);
                ok.that(Press.pull(poor, Factions.Party.WATCH) == 0, "one who cannot buy it is not: " + Press.pull(poor, Factions.Party.WATCH));
                // The opposite line, read as much.
                Business b = Enterprise.foundForTests(level, t.v(), "newspaper", t.folk().get(2));
                ok.that(b != null, "a second paper");
                if (b != null && one != null) {
                    CompoundTag rb = FeeFirms.record(t.id(), b);
                    rb.putString("lean", Factions.Party.GREENWOOD.name());
                    rb.putBoolean("leanSet", true);
                    java.util.Map<UUID, double[]> before = new java.util.HashMap<>();
                    for (VillageFolkEntity f : t.folk()) before.put(f.getUUID(), new double[]{ Press.pull(f, Factions.Party.WATCH), Press.pull(f, Factions.Party.GREENWOOD) });
                    // [health380] The letters printed draw their readers a little too, half a day's pull each to the side they take
                    // (Press.lettersRead), and how many a paper prints is chance: counted, and taken off what the two lines pulled.
                    double[] byLetters = new double[2];
                    Set<UUID> wrote = new HashSet<>();
                    for (int d = 0; d < 6; d++) {
                        at(level, 47 + d);
                        for (VillageFolkEntity f : t.folk()) if (f != poor && f.purse() < 25) f.earn(25 - f.purse());
                        Press.morningForTests(level, t.v(), a);
                        Press.morningForTests(level, t.v(), b);
                        for (CompoundTag r : List.of(ra, rb)) {
                            for (Tag x : r.getCompound("issue").getList("letters", Tag.TAG_COMPOUND)) {
                                CompoundTag l = (CompoundTag) x;
                                Factions.Party p = PressLines.Topic.of(l.getString("topic")).helps(l.getBoolean("for"));
                                if (p == Factions.Party.WATCH) byLetters[0] += 0.075;
                                if (p == Factions.Party.GREENWOOD) byLetters[1] += 0.075;
                                if (l.hasUUID("uuid")) wrote.add(l.getUUID("uuid"));   // (its own letter moves nobody's own mind)
                            }
                        }
                    }
                    // (Folk by folk it turned on which mornings each found both papers left to buy: the readers taken together.)
                    int both = 0, near = 0;
                    double sw = 0, sg = 0;
                    for (VillageFolkEntity f : t.folk()) {
                        double[] b0 = before.get(f.getUUID());
                        if (wrote.contains(f.getUUID())) continue;
                        double dw = Press.pull(f, Factions.Party.WATCH) - b0[0] - byLetters[0], dg = Press.pull(f, Factions.Party.GREENWOOD) - b0[1] - byLetters[1];
                        if (dg <= 0.1 || Press.pull(f, Factions.Party.WATCH) >= 3.0) continue;
                        both++;
                        sw += dw;
                        sg += dg;
                        if (Math.abs(dw - dg) < 0.1) near++;
                    }
                    if (both > 0) { sw /= both; sg /= both; }
                    Kit.log("[VT] wd04 " + both + " read both, pulled " + sw + " to the Watch and " + sg + " to the Greenwood on the whole, " + near + " just alike; by letters " + byLetters[0] + " to the Watch and " + byLetters[1] + " to the Greenwood");
                    // [test489] (One or two left to judge by, and which mornings each found a paper is most of it: twice the room.)
                    ok.that(both >= 1 && sg > 0.1 && Math.abs(sw - sg) < (both >= 3 ? 0.15 : 0.3), "two opposite lines read alike, pulling alike: " + both + " folk, " + sw + " and " + sg);
                }
                Kit.log("[VT] wd04 " + ok.summary());
                helper.assertTrue(ok.clean(), ok.summary());
                helper.succeed();
            } finally {
                done();
            }
        });
    }

    // ============================================================ wd05 letters and adverts

    /**
     * A player's letter agreeing with the paper's line is printed in the next issue, under its name, and counts toward its
     * influence; a firm making money buys a week's advert, its fee out of its till into the paper's, its name in the issue;
     * a player's shop advertised gets more callers.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "wd05_letters")
    public static void wd05_letters(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        reset(level);
        at(level, 40);
        Town t = town(helper, level, X0 + 24000, 22, 20, StationTask.SHOP, pressStores());
        helper.runAtTickTime(5, () -> {
            try {
                Kit.Expect ok = new Kit.Expect();
                Business b = paper(helper, level, t);
                CompoundTag r = FeeFirms.record(t.id(), b);
                r.putString("lean", Factions.Party.LANTERN.name());
                r.putBoolean("leanSet", true);
                Press.morningForTests(level, t.v(), b);
                ServerPlayer p = helper.makeMockServerPlayerInLevel();
                PropertyBook.putAccountForTests(t.id(), p.getUUID(), 20);
                int infl0 = Influence.score(level, t.id(), p.getUUID());
                String said = Press.writeLetter(level, p, t.id(), b, "schooling", true, "Sir, more schooling would do this town a power of good.");
                ok.that(!said.startsWith("!"), "the letter taken: " + said);
                // A firm doing well, to advertise.
                Business shop = Enterprise.foundForTests(level, t.v(), "greengrocer", t.folk().get(10));
                ok.that(shop != null, "a greengrocer opened");
                long shopTill = 0;
                if (shop != null) {
                    shop.opened = day(level) - 10;
                    shop.today(day(level)).revenue += 4000;
                    shop.till += 2000;
                    shopTill = shop.till;
                }
                at(level, 41);
                Press.morningForTests(level, t.v(), b);
                CompoundTag issue = Press.issueForTests(t.id(), b);
                boolean printed = false;
                for (Tag x : issue.getList("letters", Tag.TAG_COMPOUND)) if (((CompoundTag) x).getString("text").contains("power of good")) printed = true;
                ok.that(printed, "the letter in print: " + issue.getList("letters", Tag.TAG_COMPOUND));
                ok.that(Influence.score(level, t.id(), p.getUUID()) > infl0, "and in the player's influence: " + infl0 + " -> " + Influence.score(level, t.id(), p.getUUID()));
                if (shop != null) {
                    ok.that(issue.getList("ads", Tag.TAG_COMPOUND).toString().contains(shop.name), "the firm's advert in the issue: " + issue.getList("ads", Tag.TAG_COMPOUND));
                    ok.that(shop.till < shopTill, "its fee out of its till: " + shopTill + " -> " + shop.till);
                    Business.Line ad = b.last(day(level), 7).lines.get("fee/advert");
                    ok.that(ad != null && ad.units >= 1, "and on the paper's books");
                }
                String adv = Press.advertise(level, p, t.id(), b, "pshop:test", "Your Shop");
                ok.that(!adv.startsWith("!") && Press.footfall(t.id(), "pshop:test", p.getUUID()) > 1.0, "a player's shop advertised brings callers: " + adv);
                Kit.log("[VT] wd05 " + ok.summary());
                helper.assertTrue(ok.clean(), ok.summary());
                helper.succeed();
            } finally {
                done();
            }
        });
    }

    // ============================================================ the coach's ground

    private record Pair(Town a, Town b, Business line) {}

    private static Pair coachTowns(GameTestHelper helper, ServerLevel level, int x) {
        Town a = town(helper, level, x, 12, 20, StationTask.RANCH, pressStores());
        Town b = town(helper, level, x + 600, 8, 20, StationTask.FARM, new ItemStack(Items.COBBLESTONE, 8));
        for (int i = 0; i < 2; i++) {
            Horse h = EntityType.HORSE.create(level);
            BlockPos p = Kit.surface(level, x + 4 + i * 2, Z + 4);
            h.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
            h.setTamed(true);
            h.setOwnerUUID(a.id());
            level.addFreshEntity(h);
        }
        a.folk().get(10).setJob(StationTask.NONE);
        a.folk().get(11).setJob(StationTask.NONE);
        Business line = Enterprise.foundForTests(level, a.v(), "coachline", a.folk().get(0));
        helper.assertTrue(line != null, "the coach line opened");
        Coaches.routeForTests(a.id(), line, b.id());
        return new Pair(a, b, line);
    }

    // ============================================================ wd06 the coach, and a commuter

    /**
     * A coach line's first morning: its coach built of the stores' planks, iron and leather (used), the town's two horses
     * bought (the treasury paid, the horses its owner's now); a folk without work its town needs takes the post open over
     * the road (filled), and rides out and back at the fare. The next morning its wage for the day comes from the other
     * town's treasury, and every coin is booked both sides: each town's coin moved by exactly its booked flows.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "wd06_coach")
    public static void wd06_coach(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        reset(level);
        at(level, 40);
        int x = X0 + 30000;
        helper.runAtTickTime(5, () -> {
            try {
                Kit.Expect ok = new Kit.Expect();
                Pair pr = coachTowns(helper, level, x);
                Town a = pr.a(), b = pr.b();
                Business line = pr.line();
                Coaches.openPostForTests(b.id(), "town:farm", "the town", StationTask.FARM, 7, day(level));
                int leather0 = stock(level, a.id(), Items.LEATHER), wheat0 = stock(level, a.id(), Items.WHEAT);
                int treasury0 = Ledger.coins(a.id());
                Coaches.morningForTests(level, a.v(), line);
                String st = Coaches.stateForTests(a.id(), line);
                ok.that(st.startsWith("running"), "the coach runs: " + st);
                ok.that(stock(level, a.id(), Items.LEATHER) == leather0 - 2 && stock(level, a.id(), Items.WHEAT) < wheat0,
                    "built of the stores' leather, its horses fed: " + leather0 + " -> " + stock(level, a.id(), Items.LEATHER));
                int horses = 0;
                for (Horse h : level.getEntitiesOfClass(Horse.class, new net.minecraft.world.phys.AABB(a.v().centre()).inflate(64))) if (Coaches.owns(h)) horses++;
                ok.that(horses == 2, "two horses the line's: " + horses);
                ok.that(Ledger.coins(a.id()) > treasury0 - 1, "the town paid for them: " + treasury0 + " -> " + Ledger.coins(a.id()));
                List<String> com = Coaches.commutersForTests(a.id(), line);
                ok.that(com.size() == 1, "a commuter: " + com);
                ok.that(Coaches.postsForTests(b.id()).toString().contains("FILLED"), "the post over the road filled: " + Coaches.postsForTests(b.id()));
                long tillAfter1 = line.till;
                // The next morning: the wage paid there, the fares here, booked both sides.
                at(level, 41);
                long ca = CoinCensus.count(a.id()), cb = CoinCensus.count(b.id()), fa = CoinCensus.netFlowPence(a.id()), fb = CoinCensus.netFlowPence(b.id());
                Coaches.morningForTests(level, a.v(), line);
                long da = CoinCensus.count(a.id()) - ca, db = CoinCensus.count(b.id()) - cb;
                long ba = CoinCensus.netFlowPence(a.id()) - fa, bb = CoinCensus.netFlowPence(b.id()) - fb;
                List<String> com2 = Coaches.commutersForTests(a.id(), line);
                ok.that(!com2.isEmpty() && com2.get(0).endsWith("|7"), "its day's wage paid by the other town: " + com2);
                ok.that(da == ba && db == bb && da + db == 0 && da > 0, "every coin booked both sides: " + da + "=" + ba + ", " + db + "=" + bb);
                ok.that(line.till > tillAfter1, "the fares in the line's till: " + tillAfter1 + " -> " + line.till);
                Kit.log("[VT] wd06 " + ok.summary() + "; " + Coaches.stateForTests(a.id(), line));
                helper.assertTrue(ok.clean(), ok.summary());
                helper.succeed();
            } finally {
                done();
            }
        });
    }

    // ============================================================ wd07 fares to their operators

    /**
     * The railway's fare: a rider's coin to the town (its transport book); set free, the ride is the town's subsidy and no
     * coin moves. The council's fare: dearer while the treasury is short.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "wd07_fares")
    public static void wd07_fares(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        reset(level);
        at(level, 40);
        Town t = town(helper, level, X0 + 36000, 6, 10, StationTask.FARM, new ItemStack(Items.COBBLESTONE, 8));
        helper.runAtTickTime(5, () -> {
            try {
                Kit.Expect ok = new Kit.Expect();
                VillageFolkEntity f = t.folk().get(0);
                Coaches.fareForTests(t.id(), "rail", 1);
                int fare = Coaches.railFare(t.id());
                int purse = f.purse(), coins = Ledger.coins(t.id());
                ok.that(fare == 1, "a coin a ride: " + fare);
                ok.that(Coaches.railRide(level, t.id(), f) && f.purse() == purse - 1 && Ledger.coins(t.id()) == coins + 1,
                    "a rider's coin to the town: " + purse + " -> " + f.purse() + ", treasury " + coins + " -> " + Ledger.coins(t.id()));
                Coaches.fareForTests(t.id(), "rail", 0);
                ok.that(Coaches.railRide(level, t.id(), f) && f.purse() == purse - 1 && Coaches.fareBooksForTests(t.id())[2] == 1,
                    "free: the town's subsidy, no coin moved");
                Town poor = town(helper, level, X0 + 36600, 6, 10, StationTask.FARM, new ItemStack(Items.COBBLESTONE, 8));
                Ledger.takeCoins(poor.id(), Ledger.coins(poor.id()));
                Coaches.reckonFares(poor.id());
                ok.that(Coaches.railFare(poor.id()) == 2, "a short treasury, a dearer fare: " + Coaches.railFare(poor.id()));
                Kit.log("[VT] wd07 " + ok.summary());
                helper.assertTrue(ok.clean(), ok.summary());
                helper.succeed();
            } finally {
                done();
            }
        });
    }

    // ============================================================ wd08 a player's ticket and ride

    /** A player at the stop buys a ticket (its fare to the line's till) and takes a seat: carried to the other town, the ticket handed over. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "wd08_ride")
    public static void wd08_ride(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        reset(level);
        at(level, 40);
        int x = X0 + 42000;
        helper.runAtTickTime(5, () -> {
            try {
                Kit.Expect ok = new Kit.Expect();
                Pair pr = coachTowns(helper, level, x);
                Business line = pr.line();
                Coaches.morningForTests(level, pr.a().v(), line);
                CompoundTag r = FeeFirms.record(pr.a().id(), line);
                ok.that(r != null && r.contains("stop") && level.getBlockState(BlockPos.of(r.getLong("stop"))).is(PressItems.COACH_STOP.get()), "a coach stop put up");
                ServerPlayer p = helper.makeMockServerPlayerInLevel();
                BlockPos stop = r == null ? pr.a().v().centre() : BlockPos.of(r.getLong("stop"));
                p.teleportTo(level, stop.getX() + 1.5, stop.getY(), stop.getZ() + 0.5, 0, 0);
                PropertyBook.putAccountForTests(pr.a().id(), p.getUUID(), 10);
                PressDesk.sessionForTests(p, pr.a().id(), line, stop, true, true);
                long till = line.till;
                CompoundTag buy = new CompoundTag();
                buy.putString("act", "ticket");
                PressDesk.action(p, buy);
                int tickets = 0;
                for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).is(PressItems.COACH_TICKET.get())) tickets++;
                ok.that(tickets == 1 && line.till > till, "a ticket bought, its fare in the till: " + tickets + ", " + till + " -> " + line.till);
                CompoundTag board = new CompoundTag();
                board.putString("act", "board");
                PressDesk.action(p, board);
                double far = p.position().distanceTo(net.minecraft.world.phys.Vec3.atCenterOf(pr.b().v().centre()));
                ok.that(far < 40, "carried to the other town: " + (int) far + " blocks from its heart");
                int left = 0;
                for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).is(PressItems.COACH_TICKET.get())) left++;
                ok.that(left == 0, "the ticket handed over");
                Kit.log("[VT] wd08 " + ok.summary() + " " + PressDesk.lastForTests(p));
                helper.assertTrue(ok.clean(), ok.summary());
                helper.succeed();
            } finally {
                done();
            }
        });
    }

    // ============================================================ wd09 the fence

    /**
     * A thief's stolen goods: sold to the fence for a third of their worth (its coin into the thief's purse), sold on to a
     * folk of easy conscience at three fifths of the market; the ledger traces them back from the buyer to the thief, and
     * the fence is known to the watch. A player is offered nothing until it has seen the fence deal; then it is.
     */
    @GameTest(template = EMPTY, timeoutTicks = 500, batch = "wd09_fence")
    public static void wd09_fence(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        reset(level);
        at(level, 40);
        Town t = town(helper, level, X0 + 48000, 30, 20, StationTask.FARM, new ItemStack(Items.IRON_INGOT, 64));
        helper.runAtTickTime(5, () -> {
            try {
                Kit.Expect ok = new Kit.Expect();
                for (VillageFolkEntity f : t.folk()) Crime.honestyForTests(f, 80);
                VillageFolkEntity fence = t.folk().get(0), thief = t.folk().get(1), buyer = t.folk().get(2);
                Crime.honestyForTests(fence, 20);
                Crime.honestyForTests(thief, 25);
                Crime.honestyForTests(buyer, 30);
                Fences.fenceForTests(t.id(), fence);
                fence.earn(30);
                thief.insertItem(Fences.stolenForTests(new ItemStack(Items.IRON_INGOT, 6), 77));
                int thiefPurse = thief.purse(), buyerPurse = buyer.purse();
                Fences.morningForTests(level, t.v());          // bought in, and perhaps sold on the same morning
                ok.that(thief.purse() > thiefPurse && thief.countCarried(s -> s.is(Items.IRON_INGOT)) == 0, "the thief sold to the fence: " + thiefPurse + " -> " + thief.purse());
                ok.that(Fences.ledgerForTests(t.id()).stream().anyMatch(s -> s.startsWith("in|")), "on the fence's ledger: " + Fences.ledgerForTests(t.id()));
                for (int d = 1; d <= 8 && buyer.countCarried(s -> s.is(Items.IRON_INGOT)) == 0; d++) {
                    at(level, 40 + d);
                    Fences.morningForTests(level, t.v());
                }
                ok.that(buyer.countCarried(s -> s.is(Items.IRON_INGOT)) == 6 && buyer.purse() < buyerPurse, "sold on to a buyer of easy conscience: " + buyerPurse + " -> " + buyer.purse());
                List<String> trail = Fences.trace(t.id(), 77, buyer.getUUID());
                ok.that(trail.size() == 2 && trail.get(1).contains(thief.displayNameCap()), "the trail back to the thief: " + trail);
                ok.that(Fences.knownForTests(t.id()), "the fence known to the watch");
                // A player: nothing offered till it has seen how the fence deals.
                ServerPlayer p = helper.makeMockServerPlayerInLevel();
                fence.insertItem(Fences.stolenForTests(new ItemStack(Items.IRON_INGOT, 2), 78));
                String no = Fences.talk(fence, p, "anything going cheap?");
                ok.that(no != null && !no.contains("c."), "a stranger offered nothing: " + no);
                Fences.seenForTests(t.id(), p.getUUID(), day(level));
                String yes = Fences.talk(fence, p, "anything going cheap?");
                ok.that(yes != null && yes.contains("iron"), "one who has seen, offered: " + yes);
                PropertyBook.putAccountForTests(t.id(), p.getUUID(), 20);
                String took = Fences.talk(fence, p, "i'll take it");
                int got = 0;
                for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).is(Items.IRON_INGOT)) got += p.getInventory().getItem(i).getCount();
                ok.that(got == 2, "bought, no questions asked: " + took);
                Kit.log("[VT] wd09 " + ok.summary() + " " + Fences.ledgerForTests(t.id()));
                helper.assertTrue(ok.clean(), ok.summary());
                helper.succeed();
            } finally {
                for (VillageFolkEntity f : t.folk()) Crime.honestyForTests(f, null);
                done();
            }
        });
    }

    // ============================================================ wd10 a marriage strained, parted and mended

    /**
     * Two folk married, out of coin and one out of work: the strain rises day by day, while a comfortable couple's does
     * not; past sixty they have words, heard by the neighbours; past eighty-five for ten days they part (one moves out,
     * the purses split evenly); fond again and the strain gone, they mend.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "wd10_strain")
    public static void wd10_strain(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        reset(level);
        at(level, 40);
        Town t = town(helper, level, X0 + 54000, 8, 0, StationTask.FARM, new ItemStack(Items.COBBLESTONE, 8));
        helper.runAtTickTime(5, () -> {
            try {
                Kit.Expect ok = new Kit.Expect();
                // Grown folk of working age, not the elder (an elder without a post is not out of work).
                List<VillageFolkEntity> grown = new ArrayList<>();
                for (VillageFolkEntity f : t.folk()) if (!f.isElder() && f.ageYears() >= 16 && f.ageYears() < 66) grown.add(f);
                helper.assertTrue(grown.size() >= 4, "four grown folk: " + grown.size());
                VillageFolkEntity a = grown.get(0), b = grown.get(1), c = grown.get(2), d = grown.get(3);
                a.life().partnerWith(b.getUUID(), b.displayNameCap());
                b.life().partnerWith(a.getUUID(), a.displayNameCap());
                c.life().partnerWith(d.getUUID(), d.displayNameCap());
                d.life().partnerWith(c.getUUID(), c.displayNameCap());
                c.earn(20);
                d.earn(20);
                a.setJob(StationTask.NONE);
                a.spend(a.purse());                              // nothing in the house between them
                b.spend(b.purse());
                for (int k = 0; k < 8; k++) {
                    at(level, 41 + k);
                    Strain.morningForTests(level, t.v());
                }
                double sab = Strain.of(t.id(), a.getUUID(), b.getUUID()), scd = Strain.of(t.id(), c.getUUID(), d.getUUID());
                ok.that(sab > 15 && scd == 0, "want and idleness strain one marriage and not the other: " + sab + " / " + scd);
                Strain.setForTests(t.id(), a.getUUID(), b.getUUID(), 75, 0);
                for (int k = 0; k < 4; k++) {
                    at(level, 49 + k);
                    Strain.morningForTests(level, t.v());
                }
                CompoundTag rec = Strain.recordForTests(t.id(), a.getUUID(), b.getUUID());
                ok.that(rec.getInt("rows") >= 1 && rec.getInt("heard") >= 1, "words had, and heard next door: " + rec);
                a.earn(3);
                Strain.setForTests(t.id(), a.getUUID(), b.getUUID(), 95, 12);
                at(level, 54);
                Strain.morningForTests(level, t.v());
                rec = Strain.recordForTests(t.id(), a.getUUID(), b.getUUID());
                ok.that(rec.getBoolean("parted") && a.life().partner() == null && b.life().partner() == null, "they parted: " + rec);
                ok.that(Math.abs(a.purse() - b.purse()) <= 1, "their purses split evenly: " + a.purse() + " / " + b.purse());
                a.life().feel(b.getUUID(), b.displayNameCap(), 100);
                b.life().feel(a.getUUID(), a.displayNameCap(), 100);
                Strain.setForTests(t.id(), a.getUUID(), b.getUUID(), 10, 0);
                at(level, 55);
                Strain.morningForTests(level, t.v());
                ok.that(b.getUUID().equals(a.life().partner()) && a.getUUID().equals(b.life().partner()), "fond again, they mended");
                Kit.log("[VT] wd10 " + ok.summary());
                helper.assertTrue(ok.clean(), ok.summary());
                helper.succeed();
            } finally {
                done();
            }
        });
    }

    // ============================================================ wd11 a player's marriage

    /**
     * A player married to a folk and away for days: the strain at home rises and its spouse says why; an apology eases it;
     * left to go on past breaking, the spouse leaves and the marriage is over.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "wd11_player_marriage")
    public static void wd11_player_marriage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        reset(level);
        at(level, 40);
        Town t = town(helper, level, X0 + 60000, 6, 5, StationTask.FARM, new ItemStack(Items.COBBLESTONE, 8));
        helper.runAtTickTime(5, () -> {
            try {
                Kit.Expect ok = new Kit.Expect();
                ServerPlayer p = helper.makeMockServerPlayerInLevel();
                VillageFolkEntity f = t.folk().get(0);
                Strain.marryForTests(t.id(), f, p, 40);
                ok.that(PlayerFamily.isSpouse(f, p), "wed");
                for (int k = 1; k <= 13; k++) {
                    at(level, 40 + k);
                    Strain.morningForTests(level, t.v());
                }
                double s = Strain.of(t.id(), f.getUUID(), p.getUUID());
                ok.that(s > 20, "away for days, things strained at home: " + s);
                String how = Strain.talk(f, p, "How are things at home?");
                ok.that(how != null && how.toLowerCase().contains("away"), "and it says why: " + how);
                String sorry = Strain.talk(f, p, "I'm sorry. Let's mend this.");
                at(level, 54);
                Strain.morningForTests(level, t.v());
                ok.that(sorry != null && Strain.of(t.id(), f.getUUID(), p.getUUID()) < s, "an apology eases it: " + sorry + " " + Strain.of(t.id(), f.getUUID(), p.getUUID()));
                Strain.setForTests(t.id(), f.getUUID(), p.getUUID(), 95, 8);
                at(level, 55);
                Strain.morningForTests(level, t.v());
                ok.that(PlayerFamily.spouse(t.id(), p.getUUID()) == null && f.life().partner() == null, "past breaking, the spouse left");
                Kit.log("[VT] wd11 " + ok.summary());
                helper.assertTrue(ok.clean(), ok.summary());
                helper.succeed();
            } finally {
                done();
            }
        });
    }

    // ============================================================ wd12 the Gazette in sections

    private static volatile boolean extraOn;

    /** The Gazette's sections in their order, the chronicle's rest last; a section added by one line appears, and the same key again replaces it. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "wd12_gazette")
    public static void wd12_gazette(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        reset(level);
        at(level, 40);
        Town t = town(helper, level, X0 + 66000, 6, 5, StationTask.FARM, new ItemStack(Items.WHEAT, 64));
        helper.runAtTickTime(5, () -> {
            try {
                Kit.Expect ok = new Kit.Expect();
                List<String> keys = new ArrayList<>();
                for (Gazette.Story s : Gazette.stories(level, t.v(), day(level))) keys.add(s.key());
                ok.that(keys.indexOf("born") == 0 && keys.indexOf("died") == 1 && keys.indexOf("prices") > keys.indexOf("order"), "in order: " + keys);
                extraOn = true;
                Gazette.section("wpd_test", Gazette.Desk.CIVIC, e -> extraOn ? "§lA test§r\nIt works." : null);
                Gazette.section("wpd_test", Gazette.Desk.CIVIC, e -> extraOn ? "§lA test§r\nIt still works." : null);
                List<Gazette.Story> after = Gazette.stories(level, t.v(), day(level));
                long n = after.stream().filter(s -> s.key().equals("wpd_test")).count();
                ok.that(n == 1 && after.stream().anyMatch(s -> s.text().contains("still works")), "a section added, and replaced by its key: " + n);
                Kit.log("[VT] wd12 " + ok.summary());
                helper.assertTrue(ok.clean(), ok.summary());
                helper.succeed();
            } finally {
                extraOn = false;
                done();
            }
        });
    }

    /**
     * The paper's words (here, not a unit test: a party is a dye colour, and the unit tests have no game): six ways or more
     * to say each thing, every desk and every party framed; a headline cut at a word and never left with its full stop; a
     * name at the head of a fact keeps its capital; a party's paper warms to its own desk and reports the others plainly;
     * letters for and against each topic, pulling to the party the topic names.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "wd13_press_lines")
    public static void wd13_press_lines(GameTestHelper helper) {
        Kit.Expect ok = new Kit.Expect();
        ok.that(PressLines.FRAMES.length == Gazette.Desk.values().length, "a frame set for every desk");
        ok.that(PressLines.WARM.length == Factions.Party.values().length, "a warm set for every party");
        for (String[][] set : new String[][][]{PressLines.FRAMES, PressLines.WARM, PressLines.LEADERS, PressLines.MOTTOES})
            for (String[] f : set) ok.that(f.length >= 6, "six ways at least: " + f[0]);
        for (PressLines.Topic t : PressLines.Topic.values()) {
            Set<String> pro = new HashSet<>(), con = new HashSet<>();
            for (int i = 0; i < 200; i++) {
                pro.add(PressLines.folkLetter(t, true, new Random(i)));
                con.add(PressLines.folkLetter(t, false, new Random(i)));
            }
            ok.that(pro.size() >= 6 && con.size() >= 6, t + " letters: " + pro.size() + "/" + con.size());
            ok.that(t.helps(true) != t.helps(false), t + " pulls two ways");
        }
        String fact = "Wren Ashby opened Wren's Bakery on the square, a bakery of their own, and the whole town came to see it.";
        for (Factions.Party p : Factions.Party.values()) {
            for (int i = 0; i < 20; i++) {
                String h = PressLines.headline(p, Gazette.Desk.TRADE, fact, new Random(i));
                if (h.endsWith(".") || !h.contains("Wren") || h.length() >= 110) ok.that(false, "headline: " + h);
            }
        }
        Set<String> ledger = new HashSet<>(), watch = new HashSet<>();
        for (int i = 0; i < 50; i++) {
            ledger.add(PressLines.headline(Factions.Party.LEDGER, Gazette.Desk.TRADE, "Prices fell", new Random(i)));
            watch.add(PressLines.headline(Factions.Party.WATCH, Gazette.Desk.TRADE, "Prices fell", new Random(i)));
        }
        ok.that(!ledger.equals(watch), "the Ledger's paper and the Watch's frame trade differently");
        ok.that(PressLines.caresFor(Factions.Party.LEDGER) == Gazette.Desk.TRADE, "the Ledger cares for trade: " + PressLines.caresFor(Factions.Party.LEDGER));
        ok.that("Nothing".equals(PressLines.shorten("Nothing.", 40)), "a full stop cut");
        ok.that(PressLines.shorten("one two three four five six seven eight nine ten eleven twelve", 30).endsWith("\u2026"), "cut at a word");
        Kit.log("[VT] wd13 " + ok.summary());
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }
}
