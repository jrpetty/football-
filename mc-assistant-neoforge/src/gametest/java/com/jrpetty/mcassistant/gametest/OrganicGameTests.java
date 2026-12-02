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
}
