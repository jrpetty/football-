package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.GroundCrew;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.Mint;
import com.jrpetty.mcassistant.entity.TownImports;
import com.jrpetty.mcassistant.entity.TownLod;
import com.jrpetty.mcassistant.entity.Trades;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * [organic] Nothing out of nothing: the town's things are gathered, made of real makings, bought of somebody who has them,
 * or a job's starting gear given once; and every block its works lay is paid for. On ground of its own: x 9,520,000 on.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class OrganicGameTests {

    private static final String EMPTY = "empty";

    private static void stock(ServerLevel level, Villages.Village v, net.minecraft.world.item.Item it, int n) {
        for (int left = n; left > 0; left -= 64) com.jrpetty.mcassistant.entity.Homes.storeForTests(level, v, new ItemStack(it, Math.min(64, left)));
    }

    /**
     * The soak: two towns founded on a meadow, given the makings to grow (the test's own setting up), then left to live
     * through several days (the clock jumped half a day at a time between stretches of real ticks, so the mornings' markets,
     * wages and buying all come round): not one thing made out of nothing (Mint: nothing CONJURED), every block the town's
     * works laid in that time paid for (none unpaid), and the paid ones many (the tally is live). And what the founders
     * brought is in each town's books.
     */
    @GameTest(template = EMPTY, timeoutTicks = 60000, batch = "organic_og01_soak")
    public static void og01_soak(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        com.jrpetty.mcassistant.entity.Founding.resetForTests(level.getServer());
        level.setDayTime(1000L);
        int[] xs = { 9_520_000, 9_520_000 + 220 };
        int cz = 52_000;
        BlockPos[] hearts = new BlockPos[2];
        for (int i = 0; i < 2; i++) {
            BuildAuditGameTests.shape(level, BuildAuditGameTests.Ground.MEADOW, xs[i], cz, com.jrpetty.mcassistant.village.TownPlan.reach() + 8, 4401 + i);
            hearts[i] = Kit.surface(level, xs[i], cz);
            Kit.log("og01 found: " + Kit.command(level, "village found 12 " + xs[i] + " " + cz));
        }
        UUID[] ids = new UUID[2];
        long[] began = { -1 };
        helper.onEachTick(() -> {
            if (began[0] == -2) return;
            if (began[0] < 0) {
                for (int i = 0; i < 2; i++) {
                    if (ids[i] != null) continue;
                    if (com.jrpetty.mcassistant.entity.Founding.near(level, hearts[i], 8)) return;
                    Villages.Village v = Villages.nearest(level, hearts[i], 96);
                    if (v == null) { began[0] = -2; helper.fail("no town at " + hearts[i]); return; }
                    ids[i] = v.id();
                }
                for (UUID id : ids) {
                    String brought = Mint.founders(id);
                    Kit.log("og01 " + Villages.name(id) + ": the founders brought " + brought);
                    helper.assertTrue(!brought.isEmpty(), "what the founders brought is in the books of " + Villages.name(id));
                    Kit.stockForGrowth(level, Villages.get(id));                // the test's own setting up (TEST)
                }
                Mint.resetForTests();                                          // from here on, the towns' own doing
                began[0] = level.getGameTime();
                return;
            }
            long ran = level.getGameTime() - began[0];
            if (ran > 0 && ran % 4000 == 0) {
                level.setDayTime(level.getDayTime() + 8000L);                  // half a day on, between stretches of work
                Kit.log("og01 at " + ran + " ticks (day " + level.getDayTime() / 24000L + "): " + Mint.summary());
            }
            if (ran < 48000) return;
            began[0] = -2;
            String sum = Mint.summary();
            Kit.log("og01 the soak: " + sum + "; folk " + Villages.headcount(ids[0]) + " and " + Villages.headcount(ids[1]));
            helper.assertTrue(Mint.conjured() == 0, "nothing made out of nothing: " + Mint.conjuredAt());
            helper.assertTrue(Mint.placedUnpaid() == 0, "every block the works laid was paid for: " + Mint.unpaidAt());
            helper.assertTrue(Mint.placedPaid() > 0, "the works laid blocks, and each was counted paid: " + sum);
            helper.succeed();
        });
    }

    /**
     * The groundwork's fill comes out of the plot's own cut, then the stores, then earth borrowed off the land: a plot half
     * on a mound and half in a pit is levelled with the mound's earth, a plot all pit with the stores' cobble; nothing is
     * laid unpaid; and a felled tree's sapling is one its leaves let fall.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "organic_og02_groundwork")
    public static void og02_groundwork(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        GroundCrew.resetForTests();
        Mint.resetForTests();
        int x = 9_524_000, z = 52_000;
        Kit.hold(level, x, z, 32);
        Kit.prepare(level, x, z, 32);
        BlockPos heart = Kit.surface(level, x, z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null && f.ownerId() != null, "a town");
        Villages.Village v = Villages.get(f.ownerId());
        int top = heart.getY() - 1;
        // A pad of 4x4 at +12: its west half a mound two high, its east half a pit two deep.
        Set<Long> pad = new HashSet<>();
        for (int dx = 0; dx < 4; dx++) for (int dz = 0; dz < 4; dz++) {
            int px = x + 12 + dx, pz = z + dz;
            pad.add(BlockPos.asLong(px, 0, pz));
            if (dx < 2) {
                level.setBlock(new BlockPos(px, top + 1, pz), Blocks.DIRT.defaultBlockState(), 3);
                level.setBlock(new BlockPos(px, top + 2, pz), Blocks.GRASS_BLOCK.defaultBlockState(), 3);
            } else {
                level.setBlock(new BlockPos(px, top, pz), Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(new BlockPos(px, top - 1, pz), Blocks.AIR.defaultBlockState(), 3);
            }
        }
        GroundCrew.Job j = GroundCrew.start(level, v, "og02-a", "a test plot", pad, top, 0, null);
        long spoil = GroundCrew.fromSpoil, stores = GroundCrew.fromStores, borrowed = GroundCrew.borrowed;
        Kit.log("og02 mound and pit: done " + j.done + ", fill from the cut " + spoil + ", from the stores " + stores + ", borrowed " + borrowed
            + ", unfilled " + GroundCrew.unfilled + "; " + Mint.summary());
        helper.assertTrue(j.done && spoil > 0, "the pit filled with the mound's own earth: " + spoil);
        // A plot all pit, the stores with cobble: filled out of the stores, the cobble gone from them.
        stock(level, v, Items.COBBLESTONE, 64);
        int cobble = Market.stock(level, v.id(), GroundCrew.FILL_STUFF);
        Set<Long> pit = new HashSet<>();
        for (int dx = 0; dx < 3; dx++) for (int dz = 0; dz < 3; dz++) {
            int px = x - 14 + dx, pz = z + dz;
            pit.add(BlockPos.asLong(px, 0, pz));
            level.setBlock(new BlockPos(px, top, pz), Blocks.AIR.defaultBlockState(), 3);
        }
        long storesBefore = GroundCrew.fromStores;
        GroundCrew.start(level, v, "og02-b", "a test pit", pit, top, 0, null);
        long took = GroundCrew.fromStores - storesBefore;
        int cobbleAfter = Market.stock(level, v.id(), GroundCrew.FILL_STUFF);
        Kit.log("og02 the pit: " + took + " out of the stores, earth and rubble " + cobble + " -> " + cobbleAfter + "; " + Mint.summary());
        helper.assertTrue(took > 0 && cobble - cobbleAfter == took, "the pit filled out of the stores, block for block: " + took
            + " taken, " + (cobble - cobbleAfter) + " gone");
        helper.assertTrue(Mint.placedUnpaid() == 0, "no fill laid unpaid: " + Mint.unpaidAt());
        // A tree felled: its logs into the stores; replanted only with a sapling its leaves let fall (so never more trees
        // set again than were felled, and each one counted as a drop).
        Kit.tree(level, x, z + 14);
        Kit.tree(level, x + 6, z + 14);
        Set<Long> grove = new HashSet<>();
        for (int dx = -1; dx <= 7; dx++) for (int dz = 13; dz <= 15; dz++) grove.add(BlockPos.asLong(x + dx, 0, z + dz));
        GroundCrew.start(level, v, "og02-c", "a grove", grove, Kit.surface(level, x, z + 14).getY() - 1, 0, null);
        Kit.log("og02 the grove: felled " + GroundCrew.felled + ", replanted " + GroundCrew.replanted + ", drops " + Mint.count(Mint.Reason.DROP)
            + ", harvest " + Mint.count(Mint.Reason.HARVEST));
        helper.assertTrue(GroundCrew.felled >= 1 && GroundCrew.replanted <= GroundCrew.felled, "felled, and set again no more than felled");
        helper.assertTrue(Mint.count(Mint.Reason.HARVEST) > 0, "the logs counted as gathered");
        helper.succeed();
    }

    /**
     * Coin buys only what a seller has: a town short of wool for its beds buys it out of another town's stores (the wool
     * leaves the seller's chests, the coin goes into its treasury); with no town to sell, nothing is bought and nothing
     * appears.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "organic_og03_imports")
    public static void og03_imports(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Mint.resetForTests();
        int ax = 9_528_000, bx = ax + 600, z = 52_000;
        Kit.hold(level, ax, z, 16);
        Kit.prepare(level, ax, z, 16);
        VillageFolkEntity a = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, ax, z), 0.0F);
        helper.assertTrue(a != null && a.ownerId() != null, "a buyer");
        Villages.Village buyer = Villages.get(a.ownerId());
        Ledger.addCoins(buyer.id(), 500);
        // Nobody to sell: nothing bought, nothing appears.
        int woolBefore = Market.stock(level, buyer.id(), s -> s.is(Items.WHITE_WOOL));
        TownImports.Bought none = TownImports.buy(level, buyer, Items.WHITE_WOOL, 8, 4, 2, true);
        helper.assertTrue(none.lots() == 0 && Market.stock(level, buyer.id(), s -> s.is(Items.WHITE_WOOL)) == woolBefore,
            "no seller, no wool: " + none);
        // A second town with wool to spare.
        Kit.hold(level, bx, z, 16);
        Kit.prepare(level, bx, z, 16);
        VillageFolkEntity b = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, bx, z), 0.0F);   // founded with its stores
        helper.assertTrue(b != null && b.ownerId() != null && !b.ownerId().equals(buyer.id()), "a seller");
        Villages.Village seller = Villages.get(b.ownerId());
        stock(level, seller, Items.WHITE_WOOL, 64);
        int sellerWool = Market.stock(level, seller.id(), s -> s.is(Items.WHITE_WOOL)), sellerCoin = Ledger.coins(seller.id());
        int buyerCoin = Ledger.coins(buyer.id());
        TownImports.Bought got = TownImports.buy(level, buyer, Items.WHITE_WOOL, 8, 4, 2, true);
        int sellerWoolAfter = Market.stock(level, seller.id(), s -> s.is(Items.WHITE_WOOL));
        int buyerWool = Market.stock(level, buyer.id(), s -> s.is(Items.WHITE_WOOL));
        Kit.log("og03 bought " + got + ": seller wool " + sellerWool + " -> " + sellerWoolAfter + ", coin " + sellerCoin + " -> " + Ledger.coins(seller.id())
            + "; buyer wool " + woolBefore + " -> " + buyerWool + ", coin " + buyerCoin + " -> " + Ledger.coins(buyer.id()));
        helper.assertTrue(got.items() == 16, "two lots of eight bought: " + got);
        helper.assertTrue(sellerWool - sellerWoolAfter == 16 && buyerWool - woolBefore == 16, "the wool moved from the seller to the buyer, no more");
        helper.assertTrue(Ledger.coins(seller.id()) - sellerCoin == got.coins() && buyerCoin - Ledger.coins(buyer.id()) == got.coins() && got.coins() == 8,
            "the coin moved from the buyer to the seller");
        helper.assertTrue(Mint.conjured() == 0 && Mint.count(Mint.Reason.BOUGHT) == 16, "counted as bought: " + Mint.summary());
        helper.succeed();
    }

    /** A trade's starting gear is given once: the brewer's kit, lost and days on, is not given again out of nothing. */
    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "organic_og04_kit_once")
    public static void og04_kit_once(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Trades.resetForTests();
        int x = 9_532_000, z = 52_000;
        Kit.hold(level, x, z, 16);
        Kit.prepare(level, x, z, 16);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x, z), 0.0F);
        helper.assertTrue(f != null && f.ownerId() != null, "a town");
        f.setJob(StationTask.BREW);
        Ledger.addCoins(f.ownerId(), 300);
        boolean first = Trades.kit(f);
        int stands = f.countCarried(s -> s.is(Items.BREWING_STAND));
        // Lost: the stand gone from its pack (nowhere in the town), and given ten days ago by the books.
        f.removeMatching(s -> s.is(Items.BREWING_STAND) || s.is(Items.BLAZE_POWDER) || s.is(Items.NETHER_WART) || s.is(Items.SOUL_SAND), 99);
        Trades.resetForTests();
        Ledger.note(f.ownerId(), "kit.BREW", Long.toString(level.getGameTime() / 24000L - 10));
        boolean again = Trades.kit(f);
        Kit.log("og04 the brewer's kit: first " + first + " (stands " + stands + "), lost and ten days on, again " + again
            + " (stands " + f.countCarried(s -> s.is(Items.BREWING_STAND)) + ")");
        helper.assertTrue(first && stands == 1, "the first brewer brings its stand");
        helper.assertTrue(!again && f.countCarried(s -> s.is(Items.BREWING_STAND)) == 0, "a lost kit is not given again");
        helper.succeed();
    }

    /**
     * A sleeping town makes nothing out of nothing: measured to bake bread of its wheat, with no wheat in its stores it bakes
     * none while it sleeps (and uses none it has not got); its gathering (logs) goes on; given wheat, it bakes.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "organic_og05_asleep")
    public static void og05_asleep(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 9_536_000, z = 52_000;
        Kit.hold(level, x, z, 16);
        Kit.prepare(level, x, z, 16);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x, z), 0.0F);
        helper.assertTrue(f != null && f.ownerId() != null, "a town");
        UUID id = f.ownerId();
        helper.runAfterDelay(20, () -> {
            int heads = Villages.headcount(id);
            int wheat = Market.stock(level, id, s -> s.is(Items.WHEAT));
            TownLod.ratesForTests(id, new TownLod.Rates(Map.of("bread", 1.0, "wheat", -3.0, "oak_log", 2.0), 0.0, 0.0, 5.0));
            TownLod.forceForTests(level.getServer(), TownLod.Lod.AWAY);
            helper.assertTrue(TownLod.away(id), "asleep");
            TownLod.stepForTests(id, 2.0);
            Map<String, Double> p = TownLod.pendingForTests(id);
            double bread = p.getOrDefault("bread", 0.0), logs = p.getOrDefault("oak_log", 0.0), used = p.getOrDefault("wheat", 0.0);
            Kit.log("og05 asleep two days, " + heads + " folk, wheat in store " + wheat + ": bread " + bread + ", logs " + logs + ", wheat " + used);
            helper.assertTrue(wheat > 0 || bread == 0.0, "no wheat, no bread baked asleep: " + bread);
            helper.assertTrue(-used <= wheat + 1e-6, "no more wheat used than it had: " + used + " of " + wheat);
            helper.assertTrue(logs >= 4.0 * heads - 1e-6, "its gathering goes on: " + logs);
            // Given plenty of wheat, it bakes.
            TownLod.store(id, new ItemStack(Items.WHEAT, 64));
            TownLod.store(id, new ItemStack(Items.WHEAT, 64));
            TownLod.stepForTests(id, 1.0);
            double bread2 = TownLod.pendingForTests(id).getOrDefault("bread", 0.0);
            Kit.log("og05 with 128 wheat a day on: bread " + bread2);
            helper.assertTrue(bread2 > bread, "with wheat, bread is baked asleep: " + bread + " -> " + bread2);
            TownLod.forceForTests(level.getServer(), null);
            helper.succeed();
        });
    }

    /**
     * A founding on hills (the rough ground that laid thousands of blocks of fill out of nothing): every block of its
     * earthworks paid for (its own cut, a borrow pit dug outside the town, the stores), none laid unpaid; any pit it opened
     * stands outside the town's worked ground, a dug hollow in the natural land. Then the town lives two days: still nothing
     * unpaid, nothing conjured.
     */
    @GameTest(template = EMPTY, timeoutTicks = 30000, batch = "organic_og06_hill_founding")
    public static void og06_hill_founding(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        com.jrpetty.mcassistant.entity.Founding.resetForTests(level.getServer());
        Mint.resetForTests();
        com.jrpetty.mcassistant.entity.Terraform.PITS.clear();
        level.setDayTime(1000L);
        int cx = 9_540_000, cz = 52_000;
        int reach = com.jrpetty.mcassistant.village.TownPlan.reach();
        BuildAuditGameTests.shape(level, BuildAuditGameTests.Ground.HILLS, cx, cz, reach + 40, 6607);
        BlockPos heart = Kit.surface(level, cx, cz);
        Kit.log("og06 found: " + Kit.command(level, "village found 24 " + cx + " " + cz));
        UUID[] id = { null };
        long[] began = { -1 };
        helper.onEachTick(() -> {
            if (began[0] == -2) return;
            if (id[0] == null) {
                if (com.jrpetty.mcassistant.entity.Founding.near(level, heart, 8)) return;
                Villages.Village v = Villages.nearest(level, heart, 96);
                if (v == null) { began[0] = -2; helper.fail("no town at " + heart); return; }
                id[0] = v.id();
                began[0] = level.getGameTime();
                java.util.List<BlockPos> pits = com.jrpetty.mcassistant.entity.Terraform.PITS;
                Kit.log("og06 " + Villages.name(v.id()) + " founded on the hills: " + Mint.summary() + "; borrow pits " + pits);
                helper.assertTrue(Mint.placedUnpaid() == 0, "the founding laid nothing unpaid: " + Mint.unpaidAt());
                helper.assertTrue(Mint.placedPaid() > 0, "the founding's earthworks were paid for and counted: " + Mint.summary());
                for (BlockPos p : pits) {
                    double d = Math.sqrt(Math.pow(p.getX() - heart.getX(), 2) + Math.pow(p.getZ() - heart.getZ(), 2));
                    int floor = com.jrpetty.mcassistant.entity.Terraform.groundY(level, p.getX(), p.getZ());
                    Kit.log("og06 pit at " + p.toShortString() + ", " + (int) d + " out, its floor at y=" + floor + " (opened at y=" + p.getY() + ")");
                    helper.assertTrue(d > 20, "the pit is outside the town's ground: " + (int) d + " out");
                }
                Kit.stockForGrowth(level, v);
                return;
            }
            long ran = level.getGameTime() - began[0];
            if (ran > 0 && ran % 4000 == 0) level.setDayTime(level.getDayTime() + 8000L);
            if (ran < 16000) return;
            began[0] = -2;
            Kit.log("og06 two days on: " + Mint.summary());
            helper.assertTrue(Mint.placedUnpaid() == 0, "nothing laid unpaid: " + Mint.unpaidAt());
            helper.assertTrue(Mint.conjured() == 0, "nothing conjured: " + Mint.conjuredAt());
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ [organic3] a survival party's first morning

    /** What a folk holds, item by item (its pack and its hands, armour and all). */
    private static Map<net.minecraft.world.item.Item, Integer> held(VillageFolkEntity f) {
        Map<net.minecraft.world.item.Item, Integer> n = new java.util.LinkedHashMap<>();
        for (ItemStack s : f.getInventoryItems()) if (!s.isEmpty()) n.merge(s.getItem(), s.getCount(), Integer::sum);
        for (net.minecraft.world.entity.EquipmentSlot slot : net.minecraft.world.entity.EquipmentSlot.values()) {
            ItemStack s = f.getItemBySlot(slot);
            if (!s.isEmpty()) n.merge(s.getItem(), s.getCount(), Integer::sum);
        }
        return n;
    }

    /**
     * The packs a founding starts with are a survival party's first morning: no folk holds more than two of any tool or
     * vessel (buckets and bottles all told), no blade, and a small pack (thirty things at most); the founding stores hold
     * no planks, cobble, saplings, seed or torches out of nothing; and a farmer's buckets are two, not ten.
     */
    @GameTest(template = EMPTY, timeoutTicks = 12000, batch = "organic_og07_packs")
    public static void og07_packs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        com.jrpetty.mcassistant.entity.Founding.resetForTests(level.getServer());
        Trades.resetForTests();
        level.setDayTime(1000L);
        int cx = 9_544_000, cz = 52_000;
        BuildAuditGameTests.shape(level, BuildAuditGameTests.Ground.MEADOW, cx, cz, com.jrpetty.mcassistant.village.TownPlan.reach() + 8, 7707);
        BlockPos heart = Kit.surface(level, cx, cz);
        Kit.log("og07 found: " + Kit.command(level, "village found 24 " + cx + " " + cz));
        boolean[] done = { false };
        helper.onEachTick(() -> {
            if (done[0] || com.jrpetty.mcassistant.entity.Founding.near(level, heart, 8)) return;
            Villages.Village v = Villages.nearest(level, heart, 96);
            if (v == null || Villages.headcount(v.id()) < 24) return;
            done[0] = true;
            Kit.Expect ok = new Kit.Expect();
            UUID id = v.id();
            int folk = 0, worst = 0;
            VillageFolkEntity farmer = null;
            for (com.jrpetty.mcassistant.entity.AssistantEntity a : Villages.folkOf(id)) {
                if (!(a instanceof VillageFolkEntity f)) continue;
                folk++;
                Map<net.minecraft.world.item.Item, Integer> n = held(f);
                int total = 0, vessels = 0;
                for (Map.Entry<net.minecraft.world.item.Item, Integer> e : n.entrySet()) {
                    ItemStack one = new ItemStack(e.getKey());
                    total += e.getValue();
                    if (Mint.vessel(one)) vessels += e.getValue();
                    if (Mint.tool(one) && e.getValue() > 2) ok.that(false, f.displayNameCap() + " holds " + e.getValue() + " " + e.getKey());
                    if (one.is(net.minecraft.tags.ItemTags.SWORDS)) ok.that(false, f.displayNameCap() + " has a blade: " + e.getKey());
                }
                worst = Math.max(worst, total);
                if (vessels > 2) ok.that(false, f.displayNameCap() + " holds " + vessels + " buckets and bottles");
                if (total > 30) ok.that(false, f.displayNameCap() + "'s pack is " + total + " things: " + n);
                if (farmer == null) farmer = f;
            }
            Kit.log("og07 " + folk + " founders, the biggest pack " + worst + " things; the founders brought " + Mint.founders(id));
            ok.that(folk >= 24, "the party came: " + folk);
            // What the founders brought into the stores (the books' note of it): the storehouse in pieces and bedding, no
            // building stuff, seed, saplings, light or food. (What is in the stores now may be the first morning's gathering.)
            String brought = Mint.founders(id).toLowerCase(java.util.Locale.ROOT);
            for (String no : new String[]{ "planks", "cobblestone", "sapling", "seeds", "torch", "bread", "string", "carrot", "potato" }) {
                ok.that(!brought.contains(no), "the founding stores brought no " + no + " out of nothing: " + brought);
            }
            // A farmer's buckets: two, whatever it held before.
            farmer.setJob(StationTask.FARM);
            Ledger.addCoins(id, 100);
            boolean got = Trades.buckets(farmer);
            int vessels = farmer.countCarried(Mint::vessel);
            Kit.log("og07 the farmer's buckets: bought " + got + ", vessels " + vessels);
            ok.that(vessels <= 2, "a farmer carries two buckets at most: " + vessels);
            Trades.buckets(farmer);
            ok.that(farmer.countCarried(Mint::vessel) <= 2, "and no more on asking again: " + farmer.countCarried(Mint::vessel));
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    /** A birch: a trunk of five and a crown of leaves. */
    /** The town's building nearest this spot, for the log: its drawing and how far. */
    private static String nearest(UUID town, BlockPos p) {
        String best = "nothing built near";
        double d = 1e9;
        for (Ledger.Building b : Ledger.buildings(town)) {
            double dd = Math.sqrt(b.anchor().distSqr(p));
            if (dd < d) { d = dd; best = b.structure() + " " + (int) dd + " off"; }
        }
        return best;
    }

    private static void birch(ServerLevel level, BlockPos foot) {
        for (int h = 0; h < 5; h++) level.setBlock(foot.above(h), Blocks.BIRCH_LOG.defaultBlockState(), 2 | 16);
        net.minecraft.world.level.block.state.BlockState leaf = Blocks.BIRCH_LEAVES.defaultBlockState()
            .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, false);
        for (int y = 3; y <= 5; y++) {
            int r = y == 5 ? 1 : 2;
            for (int a = -r; a <= r; a++) for (int b = -r; b <= r; b++) {
                BlockPos p = foot.offset(a, y, b);
                if (level.getBlockState(p).isAir()) level.setBlock(p, leaf, 2 | 16);
            }
        }
    }

    /**
     * A town founded in a birch wood with nothing but its packs builds in birch: after days of its works (done at once, the
     * test's speed) not one log, plank or wooden block of a wood that grows nowhere here stands in its ground, nor sits in
     * its stores (a wood is "here" if its trees stand in the town's ground: birch, and any the tree planting grew).
     */
    @GameTest(template = EMPTY, timeoutTicks = 30000, batch = "organic_og08_one_wood")
    public static void og08_one_wood(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        com.jrpetty.mcassistant.entity.Founding.resetForTests(level.getServer());
        Mint.resetForTests();
        com.jrpetty.mcassistant.entity.TownWood.resetForTests();
        level.setDayTime(1000L);
        int cx = 9_548_000, cz = 52_000;
        int reach = com.jrpetty.mcassistant.village.TownPlan.reach();
        int r = reach + 24;
        BuildAuditGameTests.shape(level, BuildAuditGameTests.Ground.MEADOW, cx, cz, r, 8808);
        // Only birch here: whatever else stands on the ground (a stray sapling of the shaping) taken away, and birches
        // planted in a ring round where the town will stand.
        // [organic4] The shaping's own wild oaks (Kit.wildTree: the ~110 oak logs every run found) made birches where they stand.
        int y0 = Kit.surface(level, cx, cz).getY();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            BlockPos top = Kit.surface(level, cx + dx, cz + dz);
            if (level.getBlockState(top).is(net.minecraft.tags.BlockTags.SAPLINGS)) level.setBlock(top, Blocks.AIR.defaultBlockState(), 2 | 16);
            for (int y = y0 - 12; y <= y0 + 24; y++) {
                net.minecraft.world.level.block.state.BlockState st = level.getBlockState(m.set(cx + dx, y, cz + dz));
                if (st.is(Blocks.OAK_LOG)) level.setBlock(m, Blocks.BIRCH_LOG.defaultBlockState(), 2 | 16);
                else if (st.is(Blocks.OAK_LEAVES)) level.setBlock(m, Blocks.BIRCH_LEAVES.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, false), 2 | 16);
            }
        }
        java.util.Random rnd = new java.util.Random(8808);
        for (int dx = -r + 2; dx <= r - 2; dx += 7) for (int dz = -r + 2; dz <= r - 2; dz += 7) {
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d < 30) continue;
            int x = cx + dx + rnd.nextInt(3) - 1, z = cz + dz + rnd.nextInt(3) - 1;
            BlockPos foot = Kit.surface(level, x, z);
            if (level.getBlockState(foot.below()).is(Blocks.GRASS_BLOCK)) birch(level, foot);
        }
        BlockPos heart = Kit.surface(level, cx, cz);
        Kit.log("og08 found: " + Kit.command(level, "village found 12 " + cx + " " + cz));
        UUID[] id = { null };
        long[] began = { -1 };
        helper.onEachTick(() -> {
            if (began[0] == -2) return;
            if (id[0] == null) {
                if (com.jrpetty.mcassistant.entity.Founding.near(level, heart, 8)) return;
                Villages.Village v = Villages.nearest(level, heart, 96);
                if (v == null) { began[0] = -2; helper.fail("no town at " + heart); return; }
                id[0] = v.id();
                began[0] = level.getGameTime();
                com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
                return;
            }
            long ran = level.getGameTime() - began[0];
            if (ran > 0 && ran % 3000 == 0) level.setDayTime(level.getDayTime() + 8000L);
            if (ran < 18000) return;
            began[0] = -2;
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
            // What was built (planks, stairs, fences, signs, a post or a beam) apart from what grew (a trunk under leaves:
            // the tree planting's, Grow and the woodcutters', counted and told but not this test's to judge).
            Map<String, Integer> woods = new java.util.TreeMap<>(), trees = new java.util.TreeMap<>();
            java.util.List<String> where = new java.util.ArrayList<>(), grew = new java.util.ArrayList<>();
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                for (int y = heart.getY() - 10; y <= heart.getY() + 24; y++) {
                    net.minecraft.world.level.block.state.BlockState st = level.getBlockState(p.set(cx + dx, y, cz + dz));
                    String w = com.jrpetty.mcassistant.entity.TownWood.of(st.getBlock());
                    if (w == null) continue;
                    boolean tree = false;
                    if (st.is(net.minecraft.tags.BlockTags.LOGS)) {
                        for (int up = 1; up <= 7 && !tree; up++) {
                            BlockPos q = p.above(up);
                            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                                if (level.getBlockState(q.relative(d)).getBlock() instanceof net.minecraft.world.level.block.LeavesBlock) { tree = true; break; }
                            }
                        }
                    }
                    (tree ? trees : woods).merge(w, 1, Integer::sum);
                    if (!"birch".equals(w)) {
                        java.util.List<String> to = tree ? grew : where;
                        if (to.size() < 12) to.add(st.getBlock() + " at " + p.toShortString() + " (" + nearest(id[0], p) + ")");
                    }
                }
            }
            Kit.log("og08 trees standing by wood " + trees + (grew.isEmpty() ? "" : "; trees of another wood (the tree planting's): " + grew));
            Map<String, Integer> stores = new java.util.TreeMap<>();
            for (String w : com.jrpetty.mcassistant.entity.TownWood.WOODS) {
                int n = Market.stock(level, id[0], s -> w.equals(com.jrpetty.mcassistant.entity.TownWood.of(s.getItem())));
                if (n > 0) stores.put(w, n);
                if (n > 0 && !"birch".equals(w)) for (net.minecraft.world.item.Item it : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
                    if (!w.equals(com.jrpetty.mcassistant.entity.TownWood.of(it))) continue;
                    int k = Market.stock(level, id[0], s -> s.is(it));
                    if (k > 0) Kit.log("og08 in the stores: " + k + " " + it);
                }
            }
            Kit.log("og08 after " + ran + " ticks, folk " + Villages.headcount(id[0]) + ": wooden blocks by wood " + woods + "; in the stores "
                + stores + "; " + Mint.summary());
            Kit.Expect ok = new Kit.Expect();
            // A wood the town could have felled here: birch, and any whose trees stand here now. A tree of another wood grown
            // in the town's ground is the tree planting's to answer for (Grow, the woodcutters' saplings), and what was felled
            // of it is the town's own; once no such tree grows, this is birch alone.
            // [organic4] Birch alone now: every planting sets only a sapling the town gathered, and a birch wood drops birch.
            Set<String> here = Set.of("birch");
            ok.that(here.containsAll(trees.keySet()), "no tree of another wood grown in a birch wood: " + trees + " " + grew);
            ok.that(here.containsAll(woods.keySet()), "nothing built of a wood that grows nowhere here: " + woods + " (here " + here + ") " + where);
            ok.that(here.containsAll(stores.keySet()), "nothing in its stores of a wood that grows nowhere here: " + stores);
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    /**
     * [organic4] A town gets going from nothing, as a survival party does: founded with only the trimmed packs on plain
     * ground and a wood beside it, after days of its works (done at once, the test's speed; the clock jumped on) it has
     * cut grass for seed and sown fields that grow, shaken saplings out of the leaves and set some, sawn planks and made
     * stone tools of its own, levelled its plain, begun a building of gathered blocks, and kept its folk fed. Each
     * milestone's first tick is logged: the timeline.
     */
    @GameTest(template = EMPTY, timeoutTicks = 70000, batch = "organic_og09_bootstrap")
    public static void og09_bootstrap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        com.jrpetty.mcassistant.entity.Founding.resetForTests(level.getServer());
        Mint.resetForTests();
        com.jrpetty.mcassistant.entity.TownWood.resetForTests();
        VillageFolkEntity.STONE_TOOLS_MADE.set(0);
        level.setDayTime(1000L);
        int cx = 9_644_000, cz = 52_000;
        int reach = com.jrpetty.mcassistant.village.TownPlan.reach();
        int r = reach + 24;
        // Ordinary rolling ground (stone under the turf of its rises), a wild wood (its leaves fall when felled) out past the
        // town's growth to the east and south, as a forest runs on past a clearing, and a stone hill with coal to the north.
        BuildAuditGameTests.shape(level, BuildAuditGameTests.Ground.HILLS, cx, cz, r, 9909);
        java.util.Random rnd = new java.util.Random(9909);
        for (int i = 0; i < 140; i++) {
            int x, z;
            if (i % 2 == 0) { x = cx + 50 + rnd.nextInt(Math.max(1, r - 54)); z = cz - r + 4 + rnd.nextInt(2 * r - 8); }
            else { x = cx - r + 4 + rnd.nextInt(2 * r - 8); z = cz + 50 + rnd.nextInt(Math.max(1, r - 54)); }
            if (level.getBlockState(Kit.surface(level, x, z).below()).is(Blocks.GRASS_BLOCK)) Kit.wildTree(level, x, z);
        }
        Kit.hill(level, cx - 10, cz - r + 18, 14, 10, 9909);
        BlockPos heart = Kit.surface(level, cx, cz);
        Kit.log("og09 found: " + Kit.command(level, "village found 12 " + cx + " " + cz));
        final long RUN = 54000;
        UUID[] id = { null };
        long[] began = { -1 };
        int[] start = { 0, 0 };
        Map<String, Long> first = new java.util.LinkedHashMap<>();
        helper.onEachTick(() -> {
            if (began[0] == -2) return;
            if (id[0] == null) {
                if (com.jrpetty.mcassistant.entity.Founding.near(level, heart, 8)) return;
                Villages.Village v = Villages.nearest(level, heart, 96);
                if (v == null) { began[0] = -2; helper.fail("no town at " + heart); return; }
                id[0] = v.id();
                began[0] = level.getGameTime();
                start[0] = Villages.headcount(id[0]);
                start[1] = stoneTools(level, id[0]);
                com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
                return;
            }
            long ran = level.getGameTime() - began[0];
            if (ran > 0 && ran % 3000 == 0) level.setDayTime(level.getDayTime() + 6000L);
            randomTicks(level, heart, r, rnd);                               // the game's own growth, as a player near would give it
            if (ran % 1000 != 0 && ran < RUN) return;
            Map<String, Integer> now = progress(level, id[0], heart, r, start[1]);
            for (Map.Entry<String, Integer> e : now.entrySet()) if (e.getValue() > 0) first.putIfAbsent(e.getKey(), ran);
            if (ran % 6000 == 0) Kit.log("og09 at " + ran + " ticks (day " + level.getDayTime() / 24000L + "), folk " + Villages.headcount(id[0]) + " " + jobs(id[0]) + ": " + now
                + "; plain " + com.jrpetty.mcassistant.entity.TownPlain.percent(id[0]) + "%; wants " + com.jrpetty.mcassistant.entity.InputWants.line(id[0])
                + "; mine " + com.jrpetty.mcassistant.entity.MineWorks.line(level, id[0]) + "; minds " + minds(id[0]));
            if (ran < RUN) return;
            began[0] = -2;
            com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
            Kit.log("og09 timeline (ticks of the first sign of each): " + first);
            Kit.log("og09 " + Mint.summary());
            Kit.Expect ok = new Kit.Expect();
            for (String m : new String[]{ "seed gathered", "crops sown", "crops growing", "saplings gathered", "saplings set", "planks sawn",
                    "stone tools made", "plain levelled", "building begun" }) {
                ok.that(now.getOrDefault(m, 0) > 0, "milestone reached: " + m + " " + now);
            }
            ok.that(Villages.headcount(id[0]) >= start[0], "nobody lost (no starving spiral): " + start[0] + " to " + Villages.headcount(id[0]));
            ok.that(now.getOrDefault("hungry", 0) * 2 <= Villages.headcount(id[0]), "most folk fed: " + now.get("hungry") + " of "
                + Villages.headcount(id[0]) + " with no food and low");
            if (!ok.clean()) helper.fail(ok.summary());
            helper.succeed();
        });
    }

    /**
     * The random ticks a player standing in the town would bring (a game test has nobody near, and the game gives none):
     * three a section a tick, the game's own rate, over the town's ground and its wood, in the sections round the surface.
     */
    private static void randomTicks(ServerLevel level, BlockPos heart, int r, java.util.Random rnd) {
        int c0x = (heart.getX() - r) >> 4, c1x = (heart.getX() + r) >> 4, c0z = (heart.getZ() - r) >> 4, c1z = (heart.getZ() + r) >> 4;
        int s0 = (heart.getY() - 8) >> 4, s1 = (heart.getY() + 16) >> 4;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int cx = c0x; cx <= c1x; cx++) for (int cz = c0z; cz <= c1z; cz++) {
            if (!level.hasChunk(cx, cz)) continue;
            for (int sy = s0; sy <= s1; sy++) for (int k = 0; k < 3; k++) {
                p.set((cx << 4) + rnd.nextInt(16), (sy << 4) + rnd.nextInt(16), (cz << 4) + rnd.nextInt(16));
                net.minecraft.world.level.block.state.BlockState st = level.getBlockState(p);
                if (st.isRandomlyTicking()) st.randomTick(level, p.immutable(), level.getRandom());
            }
        }
    }

    /** What each of the town's folk was last about, by trade, for the log. */
    private static String minds(UUID town) {
        StringBuilder sb = new StringBuilder();
        for (com.jrpetty.mcassistant.entity.AssistantEntity a : Villages.folkOf(town)) {
            if (!(a instanceof VillageFolkEntity f)) continue;
            sb.append(f.stationTask()).append(": ").append(f.brainNoteForBooks()).append(" | ");
        }
        return sb.toString();
    }

    /** The town's folk by trade, for the log. */
    private static Map<String, Integer> jobs(UUID town) {
        Map<String, Integer> out = new java.util.TreeMap<>();
        for (com.jrpetty.mcassistant.entity.AssistantEntity a : Villages.folkOf(town)) {
            String j = a instanceof VillageFolkEntity f ? String.valueOf(f.stationTask()) : "?";
            out.merge(j, 1, Integer::sum);
        }
        return out;
    }

    /** Stone tools held by the town's folk and in its stores. */
    private static int stoneTools(ServerLevel level, UUID town) {
        java.util.function.Predicate<ItemStack> stone = s -> s.is(Items.STONE_AXE) || s.is(Items.STONE_PICKAXE) || s.is(Items.STONE_SHOVEL)
            || s.is(Items.STONE_HOE) || s.is(Items.STONE_SWORD);
        int n = Market.stock(level, town, stone);
        for (com.jrpetty.mcassistant.entity.AssistantEntity a : Villages.folkOf(town)) n += a.countCarried(stone);
        return n;
    }

    /** og09's milestones as they stand: each a count (nought: not yet). */
    private static Map<String, Integer> progress(ServerLevel level, UUID town, BlockPos heart, int r, int toolsAtStart) {
        Map<String, Integer> m = new java.util.LinkedHashMap<>();
        int sown = 0, planted = 0, felled = 0, made = 0, built = 0, hungry = 0;
        for (com.jrpetty.mcassistant.entity.AssistantEntity a : Villages.folkOf(town)) {
            sown += a.deedCount(com.jrpetty.mcassistant.entity.AssistantEntity.Deed.CROPS_PLANTED);
            planted += a.deedCount(com.jrpetty.mcassistant.entity.AssistantEntity.Deed.SAPLINGS_PLANTED);
            felled += a.deedCount(com.jrpetty.mcassistant.entity.AssistantEntity.Deed.TREES_FELLED);
            made += a.deedCount(com.jrpetty.mcassistant.entity.AssistantEntity.Deed.THINGS_MADE);
            built += a.deedCount(com.jrpetty.mcassistant.entity.AssistantEntity.Deed.BLOCKS_BUILT);
            if (a.countFood() == 0 && a.getHealth() < a.getMaxHealth() * 0.6F) hungry++;
        }
        int seeds = Market.stock(level, town, s -> s.is(Items.WHEAT_SEEDS) || s.is(Items.BEETROOT_SEEDS));
        for (com.jrpetty.mcassistant.entity.AssistantEntity a : Villages.folkOf(town)) seeds += a.countCarried(s -> s.is(Items.WHEAT_SEEDS));
        int crops = 0, growing = 0, saplings = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx += 1) for (int dz = -r; dz <= r; dz += 1) {
            for (int y = heart.getY() - 6; y <= heart.getY() + 6; y++) {
                net.minecraft.world.level.block.state.BlockState st = level.getBlockState(p.set(heart.getX() + dx, y, heart.getZ() + dz));
                if (st.getBlock() instanceof net.minecraft.world.level.block.CropBlock c) {
                    crops++;
                    if (c.getAge(st) > 0) growing++;
                } else if (st.is(net.minecraft.tags.BlockTags.SAPLINGS)) saplings++;
            }
        }
        m.put("seed gathered", seeds + sown);
        m.put("crops sown", Math.max(sown, crops));
        m.put("crops growing", growing);
        m.put("saplings gathered", com.jrpetty.mcassistant.entity.TownTrees.gathered(town)
            + Market.stock(level, town, s -> s.is(net.minecraft.tags.ItemTags.SAPLINGS)) + planted);
        m.put("saplings set", planted);
        m.put("saplings standing", saplings);
        m.put("trees felled", felled);
        m.put("planks sawn", Market.stock(level, town, s -> s.is(net.minecraft.tags.ItemTags.PLANKS)) + (int) Mint.count(Mint.Reason.CRAFT_FROM_INPUTS));
        m.put("stone tools made", (int) VillageFolkEntity.STONE_TOOLS_MADE.get() + Math.max(0, stoneTools(level, town) - toolsAtStart));
        m.put("cobble in stores", Market.stock(level, town, s -> s.is(Items.COBBLESTONE)));
        int cobble = 0;
        for (com.jrpetty.mcassistant.entity.AssistantEntity a : Villages.folkOf(town)) cobble += a.countCarried(s -> s.is(Items.COBBLESTONE));
        m.put("cobble in packs", cobble);
        m.put("logs in stores", Market.stock(level, town, s -> s.is(net.minecraft.tags.ItemTags.LOGS)));
        m.put("saplings in stores", Market.stock(level, town, s -> s.is(net.minecraft.tags.ItemTags.SAPLINGS)));
        int packs = 0;
        for (com.jrpetty.mcassistant.entity.AssistantEntity a : Villages.folkOf(town)) packs += a.countCarried(s -> s.is(net.minecraft.tags.ItemTags.SAPLINGS));
        m.put("saplings in packs", packs);
        m.put("things made", made);
        m.put("plain levelled", com.jrpetty.mcassistant.entity.TownPlain.percent(town));
        m.put("building begun", built + (int) Mint.placedPaid());
        m.put("hungry", hungry);
        return m;
    }
}
