package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.CargoCraneBlockEntity;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.Blink;
import com.jrpetty.mcassistant.entity.Docks;
import com.jrpetty.mcassistant.entity.HarbourConfig;
import com.jrpetty.mcassistant.entity.Harbours;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.Port;
import com.jrpetty.mcassistant.entity.ShipClass;
import com.jrpetty.mcassistant.entity.ShipDesign;
import com.jrpetty.mcassistant.entity.ShipEntity;
import com.jrpetty.mcassistant.entity.ShipPlace;
import com.jrpetty.mcassistant.entity.Shipments;
import com.jrpetty.mcassistant.entity.Ships;
import com.jrpetty.mcassistant.entity.Shipyard;
import com.jrpetty.mcassistant.entity.TownJobs;
import com.jrpetty.mcassistant.entity.TradeWorld;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.Visitors;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.item.HarbourItems;
import com.jrpetty.mcassistant.village.Chronicle;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [harbour] The harbour's tiers, the ships and their voyages (Port, Ships, ShipDesign, ShipPlace, ShipEntity, Voyages, Docks,
 * ShipCrew, Shipyard).
 *
 * <ul>
 * <li><b>hb01</b>: a coastal town of twenty with a pier finds room for a port, the council funds the stone quay, and the
 *     works lay it piece by piece out of the stores and the fund: the quay, the wharf on pilings, the warehouse with the town's
 *     chests, the crane, the slip, the berth dredged; the deep-water port then wants a town of thirty-six, and built it has two
 *     berths, the second wharf, the customs house and the chandlery. No water runs loose anywhere about it.</li>
 * <li><b>hb02</b>: a merchantman set down at the deep berth stands whole: an upper deck, a lower deck, a hold of twenty-two
 *     chests and barrels, the wheel on the quarterdeck, the captain's bed in his cabin; her hold dry below the waterline.</li>
 * <li><b>hb03</b>: a player stands on her upper deck and walks along it, goes down to the lower deck and walks it, and down
 *     into the hold, each time standing on her planks.</li>
 * <li><b>hb04</b>: cargo loaded by the crane goes into her hold's chests (the crane's lift under way), and landed comes out of
 *     them into the warehouse and the town's stores.</li>
 * <li><b>hb05</b>: a deal's shipment from one port to another goes by sea: carried by a brig of the sender's, loaded, she casts
 *     off (her anchor weighed, her gangplank up, her blocks given back to the sea), is at sea, comes into the other port, makes
 *     fast at its berth and lands the load into its stores, the deal settled; dues and customs paid.</li>
 * <li><b>hb06</b>: a fishing smack goes out at first light and comes home with cod and salmon, landed into the town's fish.</li>
 * <li><b>hb07</b>: under sail where a player can see: a brig casts off as a moving ship with a player on her deck aboard, is
 *     warped out stern first and sets her canvas; the player rides with her.</li>
 * <li><b>hb08</b>: a ship comes in under sail in sight of a player with her company aboard, and makes fast; nobody blinks
 *     from one place to another, her company standing on her deck where they rode in.</li>
 * <li><b>hb09</b>: the water is kept: a ship taken up leaves still water where her hull was, set down again her hold stays dry,
 *     and no water flows anywhere about the berth.</li>
 * <li><b>hb10</b>: the yard: a cutter ordered goes up on the slip keel first, then her frames, then her planking; finished, she
 *     is launched and brought round to a berth.</li>
 * <li><b>hb11</b>: walking her decks under way (DeckWalk), at any heading: standing still she holds him, he walks her deck,
 *     her bulwark keeps him aboard, he goes down the companion to her lower deck and up again, never through a deck; the
 *     server refuses a place inside her planks.</li>
 * <li><b>hb12</b>: a passage sailed with a player aboard: a brig out of one port for another round an island, in the world
 *     (her course laid off round the land), her hold kept dry while he is aboard and the sea given back, nobody blinking,
 *     made fast at the other port with him on her deck.</li>
 * <li><b>hb13</b>: a player's own ship is his business: her books open, her freight her takings, her wages and keep her
 *     costs, on the town's books.</li>
 * <li><b>hb14</b>: signed on as a deckhand: the shift on the jobs board, jobs about her deck done by hand, counted and paid.</li>
 * </ul>
 * Band x 15,600,000 to 15,699,999, z 90,000; a batch each.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class HarbourGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 90000;
    private static final long DAY = 24000L * 4;

    // ------------------------------------------------------------------ the ground

    private static void flat(ServerLevel level, int x0, int x1, int z0, int z1, int y) {
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                for (int dy = -14; dy < 0; dy++) {
                    level.setBlock(new BlockPos(x, y + dy, z), dy == -1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState(), 2 | 16);
                }
                for (int dy = 0; dy < 26; dy++) {
                    BlockPos p = new BlockPos(x, y + dy, z);
                    if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                }
            }
        }
    }

    /** The sea: seven deep over sand (a brig wants her draught and a block), its surface a block under the grass. */
    private static void sea(ServerLevel level, int x0, int x1, int z0, int z1, int y) {
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                for (int dy = -14; dy < 34; dy++) {
                    BlockPos p = new BlockPos(x, y + dy, z);
                    BlockState want = dy < -11 ? Blocks.DIRT.defaultBlockState() : dy < -7 ? Blocks.SAND.defaultBlockState() : dy < 0 ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
                    if (!level.getBlockState(p).equals(want)) level.setBlock(p, want, 2 | 16);
                }
            }
        }
    }

    private static List<VillageFolkEntity> town(GameTestHelper helper, int x, int z, int y, int folk) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> out = new ArrayList<>();
        VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, new BlockPos(x, y, z), 0.0F);
        helper.assertTrue(first != null && first.ownerId() != null, "a village at " + x);
        out.add(first);
        for (int i = 1; i < folk; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, new BlockPos(x - 4 - (i % 6), y, z - 6 + i / 6), 0.0F);
            helper.assertTrue(f != null && first.ownerId().equals(f.ownerId()), "folk " + i);
            f.setAgeForTests(26 + i);
            f.insertItem(new ItemStack(Items.COOKED_BEEF, 16));
            out.add(f);
        }
        return out;
    }

    private static void fresh(GameTestHelper helper, long time) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Kit.noLeftoverPlayers(level);
        TradeWorld.resetForTests();
        Visitors.resetForTests();
        Harbours.resetForTests();
        Ships.resetForTests(level);
        Docks.resetForTests();
        com.jrpetty.mcassistant.entity.Voyages.resetForTests();
        com.jrpetty.mcassistant.entity.Wagons.registerCarrier();     // [fix78] the server's own carrier, as at its start: the market's tests end with none
        com.jrpetty.mcassistant.entity.Voyages.FITS_FOR_TESTS = (a, b) -> true;   // the ways by sea sounded fit unless a test says otherwise
        HarbourConfig.movementForTests(false);
        HarbourConfig.wreckForTests(0);
        TownJobs.instantForTests(true);
        level.setDayTime(time);
        level.setWeatherParameters(24000, 0, false, false);
    }

    private static void done() {
        com.jrpetty.mcassistant.entity.Voyages.FITS_FOR_TESTS = null;
        com.jrpetty.mcassistant.entity.Voyages.KIND_FITS_FOR_TESTS = null;
        com.jrpetty.mcassistant.entity.Voyages.FORCE_BOOKS = false;
        HarbourConfig.movementForTests(null);
        HarbourConfig.wreckForTests(null);
        TownJobs.instantForTests(false);
        Docks.quickForTests(false);
    }

    private static Container chestAt(ServerLevel level, BlockPos at, ItemStack... goods) {
        level.setBlock(at, Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, at);
        Container box = (Container) level.getBlockEntity(at);
        for (int i = 0; i < goods.length; i++) box.setItem(i, goods[i]);
        box.setChanged();
        Villages.forgetStock();
        return box;
    }

    private static int stock(ServerLevel level, UUID village, java.util.function.Predicate<ItemStack> what) {
        Villages.forgetStock();
        return Market.stock(level, village, what);
    }

    private static boolean told(UUID village, String words) {
        for (Chronicle.Entry e : Chronicle.of(village)) if (e.text().contains(words)) return true;
        return false;
    }

    private static String history(UUID village) {
        StringBuilder sb = new StringBuilder();
        for (Chronicle.Entry e : Chronicle.of(village)) sb.append(" | ").append(e.text());
        return sb.toString();
    }

    /**
     * A harbour town at x: flat land with the sea to its east from x + 30, its shore found, the office stamped and its pier
     * laid; then its port built to this tier (none: only the pier).
     */
    private static UUID harbourTown(GameTestHelper helper, int x, int folk, Port.Tier tier) {
        return harbourTownAt(helper, x, Z, folk, tier);
    }

    private static UUID harbourTownAt(GameTestHelper helper, int x, int z, int folk, Port.Tier tier) {
        ServerLevel level = helper.getLevel();
        Kit.hold(level, x + 90, z, 160);
        Kit.prepare(level, x + 90, z, 160);
        int y = Kit.surface(level, x, z).getY() + 12;                      // well over the test world's floor: a keel goes down five
        flat(level, x - 30, x + 29, z - 80, z + 80, y);
        sea(level, x + 30, x + 240, z - 80, z + 80, y);                     // wide: a ship is first seen coming in from out of sight
        List<VillageFolkEntity> f = town(helper, x - 8, z, y, folk);
        UUID id = f.get(0).ownerId();
        Villages.ageForTests(id, Villages.Age.IRON);
        Villages.Village v = Villages.get(id);
        helper.assertTrue(Harbours.surveyForTests(level, v) != null, "a shore found: " + Ledger.note(id, "tw.shore"));
        Harbours.officeForTests(level, v);
        chestAt(level, new BlockPos(x - 14, y, z + 8), new ItemStack(Items.STONE_BRICKS, 64), new ItemStack(Items.STONE_BRICKS, 64),
            new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.TORCH, 8));
        for (int i = 0; i < 20 && !Harbours.pierDone(id); i++) Harbours.layPierForTests(level, v, 40);
        helper.assertTrue(Harbours.pierDone(id), "the pier laid");
        if (tier.ordinal() >= Port.Tier.QUAY.ordinal()) {
            helper.assertTrue(Port.surveyForTests(level, id) != null, "room for a port: " + Ledger.note(id, "hb.why"));
            Port.buildNowForTests(level, v, Port.Tier.QUAY);
        }
        if (tier == Port.Tier.PORT) Port.buildNowForTests(level, v, Port.Tier.PORT);
        return id;
    }

    /** A works' makings in the town's stores, by the chestful (stone, timber, fences, lamps, chests, barrels, iron, glass, wool). */
    private static void makings(ServerLevel level, int x, int y, int z, int chests) {
        for (int c = 0; c < chests; c++) {
            ItemStack[] g = new ItemStack[27];
            for (int i = 0; i < 27; i++) {
                g[i] = switch (i) {
                    case 18, 19 -> new ItemStack(Items.OAK_PLANKS, 64);
                    case 14, 15, 16, 17, 20 -> new ItemStack(Items.OAK_LOG, 64);   // the wharf's piles: a log a block, down to the bottom
                    case 21 -> new ItemStack(Items.OAK_FENCE, 64);
                    case 22 -> new ItemStack(Items.LANTERN, 32);
                    case 23 -> new ItemStack(Items.CHEST, 16);
                    case 24 -> new ItemStack(Items.BARREL, 16);
                    case 25 -> new ItemStack(Items.IRON_INGOT, 64);
                    case 26 -> new ItemStack(c % 2 == 0 ? Items.GLASS : Items.WHITE_WOOL, 64);
                    default -> new ItemStack(Items.STONE_BRICKS, 64);
                };
            }
            chestAt(level, new BlockPos(x + c * 2, y, z), g);
        }
    }

    /** Is this place one of her blocks where she lies? */
    private static boolean inPlan(Ships.Ship s, BlockPos q) {
        for (ShipDesign.Cell c : s.plan().cells) if (ShipPlace.at(s.origin, s.bow, c.a(), c.b(), c.y()).equals(q)) return true;
        return false;
    }

    /** Flowing (not still) water about this box: how many blocks of it. */
    private static int flowing(ServerLevel level, BlockPos a, BlockPos b) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(a, b)) {
            var fs = level.getFluidState(p);
            if (!fs.isEmpty() && !fs.isSource()) n++;
        }
        return n;
    }

    // ============================================================ hb01: the port's tiers

    @GameTest(template = EMPTY, timeoutTicks = 900, batch = "hb01_port")
    public static void hb01_port(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15600000;
        fresh(helper, DAY + 2000);
        UUID id = harbourTown(helper, x, 20, Port.Tier.PIER);
        Villages.Village v = Villages.get(id);
        helper.runAtTickTime(5, () -> {
            helper.assertTrue(Port.tier(id) == Port.Tier.PIER, "a pier and a harbourmaster: tier 2: " + Port.tier(id));
            Port.Layout l = Port.surveyForTests(level, id);
            helper.assertTrue(l != null, "room for a port beside the pier: " + Ledger.note(id, "hb.why"));
            Kit.log("hb01 layout " + l);
            String why = Port.cannot(level, id, Port.Tier.QUAY);
            helper.assertTrue(why.isEmpty(), "a town of twenty may build its quay: " + why);
            Ledger.addCoins(id, Port.cost(Port.Tier.QUAY) * 3);
            int coins0 = Ledger.coins(id);
            helper.assertTrue(Port.fund(level, id, Port.Tier.QUAY, null, true).isEmpty(), "the council funds the quay");
            helper.assertTrue(coins0 - Ledger.coins(id) == Port.cost(Port.Tier.QUAY), "out of the treasury");
            helper.assertTrue(told(id, "works on a stone quay"), "the chronicle: " + history(id));
            int y = Kit.surface(level, x - 20, Z).getY();
            chestAt(level, new BlockPos(x - 14, y, Z + 10), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.OAK_PLANKS, 64),
                new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.STONE_BRICKS, 64), new ItemStack(Items.STONE_BRICKS, 64),
                new ItemStack(Items.OAK_FENCE, 32), new ItemStack(Items.LANTERN, 16), new ItemStack(Items.CHEST, 8), new ItemStack(Items.IRON_INGOT, 8),
                new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.OAK_PLANKS, 64), new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.STONE_BRICKS, 64),
                new ItemStack(Items.STONE_BRICKS, 64), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.GLASS_PANE, 16));
            makings(level, x - 2, y, Z - 12, 6);                                // the quay's stone and timber: real makings, a good deal of them
            int planks0 = stock(level, id, s -> s.is(net.minecraft.tags.ItemTags.PLANKS));
            int laid = 0;
            for (int i = 0; i < 400 && Port.tier(id) != Port.Tier.QUAY; i++) laid += Port.works(level, v, Port.Tier.QUAY, 60);
            int planks1 = stock(level, id, s -> s.is(net.minecraft.tags.ItemTags.PLANKS));
            Kit.log("hb01 quay: " + laid + " pieces; planks " + planks0 + " -> " + planks1 + "; fund left " + Ledger.note(id, "hb.fund"));
            helper.assertTrue(Port.tier(id) == Port.Tier.QUAY, "the stone quay is built: " + Port.tier(id) + " (" + Port.leftForTests(level, id, Port.Tier.QUAY) + " left)");
            helper.assertTrue(planks0 > planks1, "its timber out of the stores");
            BlockPos crane = Port.crane(level, id);
            helper.assertTrue(level.getBlockState(crane).is(HarbourItems.CARGO_CRANE.get()), "the crane on the wharf: " + level.getBlockState(crane));
            List<BlockPos> chests = Port.warehouseChests(level, id);
            helper.assertTrue(chests.size() == 7 && level.getBlockState(chests.get(0)).is(Blocks.CHEST), "the warehouse's chests along its back wall");
            helper.assertTrue(Port.slip(level, id, ShipClass.BRIG) != null, "a slip");
            helper.assertTrue(Port.berths(level, id).size() == 1, "one berth at the quay: " + Port.berths(level, id));
            helper.assertTrue(told(id, "became a stone quay"), "the chronicle has it: " + history(id));
            // The deep-water port wants a town of thirty-six; built, it has two berths and a merchantman's.
            String no = Port.cannot(level, id, Port.Tier.PORT);
            helper.assertTrue(no.contains("36"), "the deep-water port wants a bigger town: " + no);
            Port.buildNowForTests(level, v, Port.Tier.PORT);
            helper.assertTrue(Port.tier(id) == Port.Tier.PORT, "a deep-water port");
            String walked = quayWalk(helper, x, y, id);                           // [fix78]
            helper.assertTrue(walked.isEmpty(), "the port walked onto and into its houses, never a jump: " + walked);
            List<Port.Berth> berths = Port.berths(level, id);
            helper.assertTrue(berths.size() == 2 && berths.get(0).biggest() == ShipClass.MERCHANTMAN, "two berths, the first a merchantman's: " + berths);
            Harbours.Shore s = Harbours.shore(id);
            BlockPos a = Harbours.atForTests(s, -12, -60, -6), b = Harbours.atForTests(s, 80, 60, 6);
            int loose = flowing(level, a, b);
            Kit.log("hb01 flowing water about the port: " + loose);
            helper.assertTrue(loose == 0, "no water runs loose about the port: " + loose);
            List<String> page = Harbours.lines(level, v);
            Kit.log("hb01 page: " + String.join(" / ", page));
            helper.assertTrue(String.join(" ", page).contains("Tier 4 of 4"), "the Harbour page has the port's tier");
            done();
            helper.succeed();
        });
    }

    // ============================================================ hb02: the merchantman, her decks and her hold

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "hb02_merchantman")
    public static void hb02_merchantman(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15610000;
        fresh(helper, DAY + 2000);
        UUID id = harbourTown(helper, x, 12, Port.Tier.PORT);
        helper.runAtTickTime(5, () -> {
            Ships.Ship s = Ships.mooredForTests(level, id, ShipClass.MERCHANTMAN, 0);
            helper.assertTrue(s != null, "a merchantman at the deep berth");
            ShipDesign.Plan p = s.plan();
            int stands = ShipPlace.standing(level, p, s.origin, s.bow);
            Kit.log("hb02 " + s.name + " at " + s.origin.toShortString() + " bow " + s.bow + ": " + stands + " of " + p.solid() + " blocks; length "
                + p.length() + ", holds " + p.holds.size());
            StringBuilder off = new StringBuilder();
            int shown = 0;
            for (ShipDesign.Cell c : p.cells) {
                if (c.role() == ShipDesign.Role.AIR) continue;
                BlockState now = level.getBlockState(Ships.place(s, c.a(), c.b(), c.y()));
                if (now.getBlock() != c.state().getBlock() && shown++ < 30) off.append(" ").append(c.a()).append(",").append(c.b()).append(",").append(c.y())
                    .append(" want ").append(c.state().getBlock()).append(" got ").append(now.getBlock()).append(";");
            }
            Kit.log("hb02 not standing:" + off);
            helper.assertTrue(stands == p.solid(), "she stands whole: " + stands + "/" + p.solid() + off);
            helper.assertTrue(p.length() >= 30 && p.length() <= 36, "a big ship: " + p.length() + " long");
            int[] d = p.stands.get("deck"), lo = p.stands.get("lower"), h = p.stands.get("hold");
            helper.assertTrue(level.getBlockState(Ships.place(s, d[0], d[1], p.mainDeck)).is(net.minecraft.tags.BlockTags.PLANKS), "an upper deck of planks");
            helper.assertTrue(level.getBlockState(Ships.place(s, lo[0], lo[1], p.lowerDeck)).is(net.minecraft.tags.BlockTags.PLANKS), "a lower deck");
            helper.assertTrue(level.getBlockState(Ships.place(s, h[0], h[1], h[2])).isAir(), "room to stand in the hold");
            int holds = 0;
            for (BlockPos hp : Ships.holdPlaces(s)) if (level.getBlockEntity(hp) instanceof Container) holds++;
            helper.assertTrue(holds == ShipClass.MERCHANTMAN.holds, "a hold of chests and barrels: " + holds);
            helper.assertTrue(level.getBlockState(Ships.place(s, p.wheel[0], p.wheel[1], p.wheel[2])).is(HarbourItems.SHIP_WHEEL.get()), "the wheel");
            helper.assertTrue(level.getBlockState(Ships.place(s, 1, -3, p.mainDeck + 1)).is(Blocks.RED_BED), "the captain's bed in his cabin");
            int masts = 0;
            for (ShipDesign.Cell c : p.cells) if (c.state().is(HarbourItems.MASTHEAD.get())) masts++;
            helper.assertTrue(masts == 3, "three masts: " + masts);
            BlockPos leak = ShipPlace.leak(level, p, s.origin, s.bow, s.surface);
            helper.assertTrue(leak == null, "her hold is dry: " + leak);
        });
        helper.runAtTickTime(80, () -> {
            Ships.Ship s = Ships.of(level, id).get(0);
            BlockPos leak = ShipPlace.leak(level, s.plan(), s.origin, s.bow, s.surface);
            helper.assertTrue(leak == null, "still dry after a while: " + leak);
            done();
            helper.succeed();
        });
    }

    // ============================================================ hb03: walking her decks

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "hb03_decks")
    public static void hb03_decks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15620000;
        fresh(helper, DAY + 2000);
        UUID id = harbourTown(helper, x, 12, Port.Tier.PORT);
        helper.runAtTickTime(5, () -> {
            Ships.Ship s = Ships.mooredForTests(level, id, ShipClass.MERCHANTMAN, 0);
            helper.assertTrue(s != null, "a merchantman");
            ShipDesign.Plan p = s.plan();
            ServerPlayer you = helper.makeMockServerPlayerInLevel();
            for (String deck : new String[]{ "deck", "lower", "hold", "cabin" }) {
                int[] at = p.stands.get(deck);
                helper.assertTrue(at != null, "a place to stand: " + deck);
                BlockPos foot = Ships.place(s, at[0], at[1], at[2]);
                you.teleportTo(level, foot.getX() + 0.5, foot.getY() + 0.6, foot.getZ() + 0.5, 0, 0);
                for (int i = 0; i < 10; i++) you.move(MoverType.SELF, new Vec3(0, -0.2, 0));
                double y0 = you.getY();
                helper.assertTrue(Math.abs(y0 - foot.getY()) < 0.2 && you.onGround(), deck + ": standing on her planks at " + foot.getY() + ": " + y0);
                // Walk a few steps along her (forward or aft, whichever way is open).
                Vec3 along = Vec3.atLowerCornerOf(Ships.place(s, at[0] + 1, at[1], at[2]).subtract(foot)).scale(0.25);
                if (deck.equals("hold")) along = along.reverse();                // aft, away from the foot of her hold stair (up which he would walk)
                Vec3 start = you.position();
                for (int i = 0; i < 8; i++) {
                    you.move(MoverType.SELF, along);
                    you.move(MoverType.SELF, new Vec3(0, -0.2, 0));
                }
                double walked = you.position().distanceTo(start);
                if (walked < 0.5) {
                    for (int i = 0; i < 8; i++) {
                        you.move(MoverType.SELF, along.reverse());
                        you.move(MoverType.SELF, new Vec3(0, -0.2, 0));
                    }
                    walked = you.position().distanceTo(start);
                }
                Kit.log("hb03 " + deck + ": stood at " + y0 + " over " + foot.toShortString() + "; walked " + walked + " to y " + you.getY());
                helper.assertTrue(walked >= 0.9, deck + ": walked along her: " + walked);
                helper.assertTrue(Math.abs(you.getY() - y0) < 1.01, deck + ": still on her planks: " + you.getY());
            }
            done();
            helper.succeed();
        });
    }

    // ============================================================ hb04: the hold and the warehouse

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "hb04_cargo")
    public static void hb04_cargo(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15630000;
        fresh(helper, DAY + 2000);
        UUID id = harbourTown(helper, x, 12, Port.Tier.QUAY);
        helper.runAtTickTime(5, () -> {
            Ships.Ship s = Ships.mooredForTests(level, id, ShipClass.BRIG, 0);
            helper.assertTrue(s != null, "a brig at the berth");
            UUID elsewhere = UUID.randomUUID();
            int yy = Kit.surface(level, x - 20, Z).getY();
            chestAt(level, new BlockPos(x - 18, yy, Z - 12), new ItemStack(Items.IRON_INGOT, 48), new ItemStack(Items.WHEAT, 64));
            Docks.lotForTests(s, new ItemStack(Items.IRON_INGOT, 48), elsewhere, 60);
            Docks.lotForTests(s, new ItemStack(Items.WHEAT, 64), elsewhere, 20);
            int moved = Docks.workNowForTests(level, s, 10);
            int inHold = Ships.holdCount(level, s);
            CargoCraneBlockEntity crane = (CargoCraneBlockEntity) level.getBlockEntity(Port.crane(level, id));
            Kit.log("hb04 loaded " + moved + " lots; " + inHold + " in her hold; the crane's lift from " + java.util.Arrays.toString(crane.from())
                + " to " + java.util.Arrays.toString(crane.to()));
            helper.assertTrue(inHold == 112, "the cargo in her hold's chests: " + inHold);
            helper.assertTrue(crane.busy(level.getGameTime()) && !crane.load().isEmpty(), "the crane swung it aboard");
            // Arrived here with it (as if from over the sea): landed into the warehouse and the stores.
            for (Ships.Lot l : s.cargo) l.to = id;
            int iron0 = stock(level, id, st -> st.is(Items.IRON_INGOT));
            Ledger.addCoins(id, 200);
            moved = Docks.workNowForTests(level, s, 10);
            int iron1 = stock(level, id, st -> st.is(Items.IRON_INGOT));
            Kit.log("hb04 landed " + moved + " lots; iron " + iron0 + " -> " + iron1 + "; her hold now " + Ships.holdCount(level, s));
            helper.assertTrue(Ships.holdCount(level, s) == 0, "her hold emptied");
            helper.assertTrue(iron1 - iron0 == 48, "into the town's stores: " + (iron1 - iron0));
            int inWarehouse = 0;
            for (BlockPos c : Port.warehouseChests(level, id)) {
                if (level.getBlockEntity(c) instanceof Container box) for (int i = 0; i < box.getContainerSize(); i++) inWarehouse += box.getItem(i).getCount();
            }
            Kit.log("hb04 in the warehouse: " + inWarehouse);
            helper.assertTrue(inWarehouse >= 48, "the warehouse holds what came ashore: " + inWarehouse);
            done();
            helper.succeed();
        });
    }

    // ============================================================ hb05: a merchant voyage

    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "hb05_voyage")
    public static void hb05_voyage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15640000, x2 = 15640400;
        fresh(helper, DAY + 2000);
        UUID a = harbourTown(helper, x, 12, Port.Tier.QUAY);
        UUID b = harbourTown(helper, x2, 12, Port.Tier.QUAY);
        helper.runAtTickTime(10, () -> {
            Ships.Ship s = Ships.mooredForTests(level, a, ShipClass.BRIG, 0);
            helper.assertTrue(s != null, "a brig of the sender's at its berth");
            int y = Kit.surface(level, x - 20, Z).getY();
            chestAt(level, new BlockPos(x - 16, y, Z - 12), new ItemStack(Items.IRON_INGOT, 32));
            Ledger.addCoins(b, 300);
            Shipments.Shipment sh = Shipments.dispatch(level, a, b, "deal/test", List.of(new ItemStack(Items.IRON_INGOT, 32)), 40);
            helper.assertTrue(sh != null, "a deal's load dispatched");
            helper.assertTrue(!s.cargo.isEmpty() && b.equals(s.dest), "the brig carries it, bound for the other port: " + Ships.manifest(s) + " dest " + s.dest);
            int moved = Docks.workNowForTests(level, s, 6);
            helper.assertTrue(Ships.holdCount(level, s) == 32, "loaded into her hold: " + Ships.holdCount(level, s) + " (" + moved + " lots)");
            BlockPos at = s.origin;
            s.departAt = level.getGameTime();
            for (int i = 0; i < 40 && s.state == Ships.State.MOORED; i++) Ships.tickForTests(level);
            for (int i = 0; i < 40 && s.state == Ships.State.CASTING_OFF; i++) Ships.tickForTests(level);
            Kit.log("hb05 " + s.name + " now " + s.state + "; stowed " + s.stowed.size() + " keeping blocks; at " + at.toShortString());
            helper.assertTrue(s.state == Ships.State.AT_SEA, "she sailed: " + s.state);
            helper.assertTrue(level.getBlockState(at).is(Blocks.WATER) && level.getBlockState(at.above(2)).isAir(), "her berth is sea again");
            helper.assertTrue(Ships.holdCount(level, s) == 32, "her cargo goes with her: " + Ships.holdCount(level, s));
            s.arriveAt = level.getGameTime();
            Ships.tickForTests(level);
            Kit.log("hb05 arrived: " + s.state + " at " + (s.port == null ? "-" : Villages.name(s.port)) + " berth " + s.berth + "; log " + s.log);
            helper.assertTrue(s.state == Ships.State.MOORED && b.equals(s.port), "made fast at the other port: " + s.state);
            helper.assertTrue(ShipPlace.standing(level, s.plan(), s.origin, s.bow) == s.plan().solid(), "set down whole at its berth");
            helper.assertTrue(told(b, "is in from"), "its chronicle has her in: " + history(b));
            int iron0 = stock(level, b, st -> st.is(Items.IRON_INGOT));
            int coinsA = Ledger.coins(a);
            Docks.workNowForTests(level, s, 6);
            int iron1 = stock(level, b, st -> st.is(Items.IRON_INGOT));
            Kit.log("hb05 landed: iron at the other port " + iron0 + " -> " + iron1 + "; the sender's treasury " + coinsA + " -> " + Ledger.coins(a));
            helper.assertTrue(iron1 - iron0 == 32, "the load into its stores: " + (iron1 - iron0));
            helper.assertTrue(Ledger.coins(a) > coinsA, "the deal paid on delivery");
            helper.assertTrue(Shipments.get(sh.id()) == null, "the shipment settled");
            done();
            helper.succeed();
        });
    }

    // ============================================================ hb06: the fishing smack

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "hb06_smack")
    public static void hb06_smack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15650000;
        fresh(helper, DAY + 22000);
        UUID id = harbourTown(helper, x, 12, Port.Tier.QUAY);
        helper.runAtTickTime(5, () -> {
            Ships.Ship s = Ships.mooredForTests(level, id, ShipClass.SMACK, 0);
            helper.assertTrue(s != null, "a smack at the berth");
            for (int i = 0; i < 20 && s.dest == null; i++) Ships.tickForTests(level);
            long wait = s.departAt - level.getGameTime();
            Kit.log("hb06 out at " + (level.getDayTime() % 24000 + wait) % 24000 + " (in " + wait + " ticks)");
            helper.assertTrue(s.dest != null && (level.getDayTime() + wait) % 24000 >= 22900, "she goes out at first light: " + wait);
            s.departAt = level.getGameTime();
            for (int i = 0; i < 40 && s.state != Ships.State.AT_SEA; i++) Ships.tickForTests(level);
            helper.assertTrue(s.state == Ships.State.AT_SEA, "out on the banks: " + s.state);
            int cod0 = stock(level, id, st -> st.is(Items.COD) || st.is(Items.SALMON));
            s.arriveAt = level.getGameTime();
            Ships.tickForTests(level);
            helper.assertTrue(s.state == Ships.State.MOORED, "home: " + s.state);
            helper.assertTrue(Ships.holdCount(level, s) > 0, "with a catch in her hold: " + Ships.holdCount(level, s));
            Docks.workNowForTests(level, s, 6);
            int cod1 = stock(level, id, st -> st.is(Items.COD) || st.is(Items.SALMON));
            Kit.log("hb06 the catch: fish in the stores " + cod0 + " -> " + cod1);
            helper.assertTrue(cod1 - cod0 >= 10, "the catch landed: " + (cod1 - cod0));
            done();
            helper.succeed();
        });
    }

    // ============================================================ hb07: under sail, a player aboard

    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "hb07_under_sail")
    public static void hb07_under_sail(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15660000, x2 = 15660400;
        fresh(helper, DAY + 2000);
        UUID a = harbourTown(helper, x, 12, Port.Tier.QUAY);
        UUID b = harbourTown(helper, x2, 12, Port.Tier.QUAY);
        Ships.Ship[] ship = new Ships.Ship[1];
        ServerPlayer[] you = new ServerPlayer[1];
        double[] from = new double[3];
        helper.runAtTickTime(10, () -> {
            HarbourConfig.movementForTests(true);
            Ships.Ship s = Ships.mooredForTests(level, a, ShipClass.BRIG, 0);
            helper.assertTrue(s != null, "a brig");
            ship[0] = s;
            int[] d = s.plan().stands.get("deck");
            BlockPos foot = Ships.place(s, d[0], d[1], d[2]);
            you[0] = BlinkGameTests.watcher(helper, level, foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5);
            s.dest = b;
            s.departAt = level.getGameTime();
            for (int i = 0; i < 40 && s.state == Ships.State.MOORED; i++) Ships.tickForTests(level);
            for (int i = 0; i < 40 && s.state == Ships.State.CASTING_OFF; i++) Ships.tickForTests(level);
            helper.assertTrue(s.state == Ships.State.OUTBOUND, "she sails as a moving ship in sight: " + s.state);
            ShipEntity e = (ShipEntity) level.getEntity(s.entity);
            helper.assertTrue(e != null && you[0].getVehicle() == e, "the player on her deck is aboard: " + you[0].getVehicle());
            from[0] = e.getX();
            from[1] = e.getZ();
        });
        helper.runAtTickTime(500, () -> {
            ShipEntity e = (ShipEntity) level.getEntity(ship[0].entity);
            helper.assertTrue(e != null, "still under way");
            double moved = Math.hypot(e.getX() - from[0], e.getZ() - from[1]);
            Kit.log("hb07 after 490 ticks: moved " + moved + ", heading " + e.heading() + ", canvas " + e.sail() + ", legs left " + e.legsLeft()
                + "; the player at " + you[0].position() + " riding " + you[0].getVehicle());
            helper.assertTrue(moved > 20, "warped out from her berth: " + moved);
            helper.assertTrue(you[0].getVehicle() == e, "the player rides with her");
            helper.assertTrue(Math.abs(you[0].getY() - (e.getY() + ship[0].plan().mainDeck + 1)) < 0.6, "standing on her deck: " + you[0].getY());
        });
        helper.runAtTickTime(900, () -> {
            ShipEntity e = (ShipEntity) level.getEntity(ship[0].entity);
            helper.assertTrue(e != null && e.sail() > 0.5F, "her canvas set: " + (e == null ? "gone" : e.sail()));
            Kit.log("hb07 at 900: canvas " + e.sail() + ", speed " + e.speedNow() + ", heading " + e.heading());
            Blink.unwatchForTests(you[0]);
            e.discard();
            done();
            helper.succeed();
        });
    }

    // ============================================================ hb08: in under sail, nobody blinking

    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "hb08_no_blink")
    public static void hb08_no_blink(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15670000;
        fresh(helper, DAY + 2000);
        UUID id = harbourTown(helper, x, 12, Port.Tier.QUAY);
        Ships.Ship[] ship = new Ships.Ship[1];
        ServerPlayer[] you = new ServerPlayer[1];
        helper.runAtTickTime(10, () -> {
            HarbourConfig.movementForTests(true);
            Blink.reset();
            Blink.setOn(true);
            Harbours.Shore s = Harbours.shore(id);
            BlockPos look = Harbours.atForTests(s, -2, 0, 3);
            you[0] = BlinkGameTests.watcher(helper, level, look.getX() + 0.5, look.getY(), look.getZ() + 0.5);
            Ships.Ship sh = Ships.mooredForTests(level, id, ShipClass.BRIG, 0);
            helper.assertTrue(sh != null, "a brig");
            ship[0] = sh;
            // Take her up and send her to sea, then bring her in under sail in the player's sight.
            sh.dest = id;
            sh.state = Ships.State.CASTING_OFF;
            sh.castStep = 3;
            Blink.unwatchForTests(you[0]);                                      // nobody looking: she is taken up into the books
            Ships.tickForTests(level);
            Blink.watchForTests(you[0]);
            helper.assertTrue(sh.state == Ships.State.AT_SEA, "at sea: " + sh.state);
            sh.castStep = 0;
            sh.dest = id;
            sh.arriveAt = level.getGameTime();
            Ships.tickForTests(level);
            helper.assertTrue(sh.state == Ships.State.INBOUND && sh.entity != null, "sighted and coming in under sail: " + sh.state);
            ShipEntity e = (ShipEntity) level.getEntity(sh.entity);
            helper.assertTrue(e != null && e.getPassengers().size() >= 4, "her company aboard: " + (e == null ? 0 : e.getPassengers().size()));
        });
        helper.onEachTick(() -> {
            if (ship[0] != null && helper.getTick() > 20 && helper.getTick() % 20 == 0) Ships.tickForTests(level);
        });
        helper.runAtTickTime(2300, () -> {
            Ships.Ship sh = ship[0];
            Kit.log("hb08 at 2300: " + sh.state + "; seen jumps " + Blink.seenJumps() + "; " + String.join(" / ", Blink.seenLines()));
            helper.assertTrue(sh.state == Ships.State.MOORED, "made fast at her berth: " + sh.state);
            int aboard = 0;
            for (UUID u : sh.crew) if (level.getEntity(u) instanceof VillageFolkEntity f && Ships.place(sh, 0, 0, 0).distSqr(f.blockPosition()) < 40 * 40) aboard++;
            helper.assertTrue(aboard >= 4, "her company standing aboard: " + aboard);
            helper.assertTrue(Blink.seenJumps() == 0, "nobody blinked in sight: " + Blink.seenLines());
            Blink.setOn(false);
            Blink.unwatchForTests(you[0]);
            done();
            helper.succeed();
        });
    }

    // ============================================================ hb09: the water kept

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "hb09_water")
    public static void hb09_water(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15680000;
        fresh(helper, DAY + 2000);
        UUID id = harbourTown(helper, x, 12, Port.Tier.PORT);
        Ships.Ship[] ship = new Ships.Ship[1];
        helper.runAtTickTime(5, () -> {
            Ships.Ship s = Ships.mooredForTests(level, id, ShipClass.MERCHANTMAN, 0);
            helper.assertTrue(s != null, "a merchantman");
            Ships.Ship brig = Ships.mooredForTests(level, id, ShipClass.BRIG, 1);
            helper.assertTrue(brig != null, "a brig at the next berth");
            ship[0] = s;
            ShipDesign.Plan p = s.plan();
            BlockPos lo = ShipPlace.at(s.origin, s.bow, p.minA - 2, p.minB - 3, p.minY - 1), hi = ShipPlace.at(s.origin, s.bow, p.maxA + 2, p.maxB + 3, 2);
            // Taken up: still water where her hull was, under the waterline; air over it.
            s.dest = id;
            s.state = Ships.State.CASTING_OFF;
            s.castStep = 3;
            Ships.tickForTests(level);
            int notSea = 0;
            for (ShipDesign.Cell c : p.cells) {
                BlockPos q = ShipPlace.at(s.origin, s.bow, c.a(), c.b(), c.y());
                BlockState st = level.getBlockState(q);
                if (q.getY() <= s.surface ? !(st.is(Blocks.WATER) && st.getFluidState().isSource()) : !st.isAir()) notSea++;
            }
            Kit.log("hb09 taken up: " + notSea + " of her places not sea or air; flowing " + flowing(level, lo, hi));
            helper.assertTrue(notSea == 0, "the sea put back where she lay: " + notSea);
            // No rigging left hanging where she lay; the brig beside her keeps all of hers.
            int left = 0;
            BlockPos top = ShipPlace.at(s.origin, s.bow, p.maxA + 2, p.maxB + 7, p.maxY + 2), bottom = ShipPlace.at(s.origin, s.bow, p.minA - 2, p.minB - 7, p.minY);
            for (BlockPos q : BlockPos.betweenClosed(bottom, top)) {
                if (level.getBlockState(q).is(HarbourItems.MASTHEAD.get()) || level.getBlockEntity(q) instanceof com.jrpetty.mcassistant.block.MastheadBlockEntity) {
                    if (ShipPlace.at(brig.origin, brig.bow, 0, 0, 0).distSqr(q) > 40 * 40 || !inPlan(brig, q)) left++;
                }
            }
            int brigRigged = 0, ropes = 0, loose = 0;
            for (ShipDesign.Cell c : brig.plan().cells) {
                if (c.state().is(HarbourItems.MASTHEAD.get()) && level.getBlockEntity(ShipPlace.at(brig.origin, brig.bow, c.a(), c.b(), c.y()))
                    instanceof com.jrpetty.mcassistant.block.MastheadBlockEntity mh && mh.ropes().length > 0) {
                    brigRigged++;
                    for (int i = 0; i < mh.ropes().length / com.jrpetty.mcassistant.block.MastheadBlockEntity.STRIDE; i++, ropes++) if (!mh.made(i)) loose++;
                }
            }
            Kit.log("hb09 mastheads left where she lay: " + left + "; the brig's rigged mastheads " + brigRigged + ", ropes " + ropes + ", not made fast " + loose);
            helper.assertTrue(loose == 0, "every rope of the brig made fast at both ends (so all of it is drawn): " + loose + " of " + ropes);
            helper.assertTrue(left == 0, "no rigging left hanging where she lay: " + left);
            helper.assertTrue(brigRigged == 2, "the brig beside her keeps her rigging: " + brigRigged);
            // Set down again.
            s.castStep = 0;
            s.arriveAt = level.getGameTime();
            Ships.tickForTests(level);
            helper.assertTrue(s.state == Ships.State.MOORED, "set down again: " + s.state);
        });
        helper.runAtTickTime(120, () -> {
            Ships.Ship s = ship[0];
            ShipDesign.Plan p = s.plan();
            BlockPos lo = ShipPlace.at(s.origin, s.bow, p.minA - 2, p.minB - 3, p.minY - 1), hi = ShipPlace.at(s.origin, s.bow, p.maxA + 2, p.maxB + 3, 2);
            BlockPos leak = ShipPlace.leak(level, p, s.origin, s.bow, s.surface);
            int loose = flowing(level, lo.below(2), hi);
            Kit.log("hb09 after 115 ticks: leak " + leak + ", flowing " + loose);
            helper.assertTrue(leak == null, "her hold dry: " + leak);
            helper.assertTrue(loose == 0, "no water flowing about her: " + loose);
            done();
            helper.succeed();
        });
    }

    // ============================================================ hb10: the yard

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "hb10_yard")
    public static void hb10_yard(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15690000;
        fresh(helper, DAY + 2000);
        UUID id = harbourTown(helper, x, 12, Port.Tier.QUAY);
        helper.runAtTickTime(5, () -> {
            Ledger.addCoins(id, 500);
            String[] why = new String[1];
            Ships.Ship s = Shipyard.order(level, id, ShipClass.CUTTER, null, why);
            helper.assertTrue(s != null, "a cutter ordered: " + why[0]);
            helper.assertTrue(told(id, "keel of " + s.name), "the chronicle has her keel laid: " + history(id));
            // [organic] Her makings in the stores (the fund buys only what a seller has, and there is no other town here).
            Villages.Village yardTown = Villages.get(id);
            Object[][] makings = { { net.minecraft.world.item.Items.DARK_OAK_LOG, 384 }, { net.minecraft.world.item.Items.SPRUCE_PLANKS, 640 },
                { net.minecraft.world.item.Items.WHITE_WOOL, 64 }, { net.minecraft.world.item.Items.IRON_INGOT, 64 },
                { net.minecraft.world.item.Items.COPPER_INGOT, 32 }, { net.minecraft.world.item.Items.GLASS, 32 } };
            for (Object[] m : makings) {
                for (int left = (Integer) m[1]; left > 0; left -= 64) {
                    com.jrpetty.mcassistant.entity.Homes.storeForTests(level, yardTown,
                        new net.minecraft.world.item.ItemStack((net.minecraft.world.item.Item) m[0], Math.min(64, left)));
                }
            }
            ShipDesign.Plan p = s.plan();
            int keel = 0;
            for (ShipDesign.Cell c : p.cells) if (c.role() == ShipDesign.Role.KEEL) keel++;
            Shipyard.workForTests(level, s, keel);
            BlockPos k = Ships.place(s, 5, 0, p.bottom - 1);
            helper.assertTrue(level.getBlockState(k).is(net.minecraft.tags.BlockTags.LOGS), "her keel laid first: " + level.getBlockState(k));
            Shipyard.workForTests(level, s, 30);
            int frames = 0;
            for (ShipDesign.Cell c : p.cells) {
                if (c.role() == ShipDesign.Role.HULL && Math.floorMod(c.a(), 3) == 1
                    && level.getBlockState(Ships.place(s, c.a(), c.b(), c.y())).is(Blocks.STRIPPED_SPRUCE_LOG)) frames++;
            }
            Kit.log("hb10 keel " + keel + "; frames up " + frames + "; " + Shipyard.stepsForTests(s) + " steps in all");
            helper.assertTrue(frames > 10, "her frames raised: " + frames);
            Shipyard.buildNowForTests(level, s);
            Kit.log("hb10 launched: " + s.state + "; " + history(id));
            helper.assertTrue(s.state == Ships.State.AT_SEA || s.state == Ships.State.INBOUND, "launched: " + s.state);
            helper.assertTrue(told(id, "was launched"), "the chronicle has the launch");
            s.arriveAt = level.getGameTime();
            Ships.tickForTests(level);
            helper.assertTrue(s.state == Ships.State.MOORED && s.berth == 0, "brought round to her berth: " + s.state + " " + s.berth);
            helper.assertTrue(ShipPlace.standing(level, p, s.origin, s.bow) == p.solid(), "whole at her berth");
            done();
            helper.succeed();
        });
    }

    // ============================================================ hb11: walking her decks under way

    /** Steer a walker toward (u, w) in her frame for so many ticks (her heading as given): where he ends. */
    private static com.jrpetty.mcassistant.entity.DeckWalk.Walk walkTo(com.jrpetty.mcassistant.entity.DeckWalk.Hull h,
                                                                         com.jrpetty.mcassistant.entity.DeckWalk.Walk w, double u, double ww,
                                                                         float heading, int ticks, double[] lowest) {
        for (int i = 0; i < ticks; i++) {
            double du = u - w.u(), dw = ww - w.w();
            if (du * du + dw * dw < 0.04) break;
            // Her frame to the world's, then the yaw that faces it (yaw 0 faces south, -90 east).
            double hr = Math.toRadians(heading);
            double wx = du * Math.cos(hr) - dw * Math.sin(hr), wz = du * Math.sin(hr) + dw * Math.cos(hr);
            float yaw = (float) Math.toDegrees(Math.atan2(-wx, wz));
            w = com.jrpetty.mcassistant.entity.DeckWalk.step(h, w, 0F, 1F, false, false, false, yaw, heading, 0.1);
            lowest[0] = Math.min(lowest[0], w.v());
        }
        return w;
    }

    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "hb11_deckwalk")
    public static void hb11_deckwalk(GameTestHelper helper) {
        com.jrpetty.mcassistant.entity.DeckWalk.Hull h = com.jrpetty.mcassistant.entity.DeckWalk.hull(ShipClass.MERCHANTMAN);
        ShipDesign.Plan p = ShipDesign.of(ShipClass.MERCHANTMAN, net.minecraft.world.item.DyeColor.WHITE);
        float heading = 37F;                                                    // any heading: her frame is her own
        com.jrpetty.mcassistant.entity.DeckWalk.Walk w = com.jrpetty.mcassistant.entity.DeckWalk.Walk.standing(h.deck());
        double deckY = p.mainDeck + 1;
        // Standing still: stays on her deck.
        for (int i = 0; i < 40; i++) w = com.jrpetty.mcassistant.entity.DeckWalk.step(h, w, 0F, 0F, false, false, false, 0F, heading, 0.1);
        helper.assertTrue(w.onGround() && Math.abs(w.v() - deckY) < 0.01, "stands on her main deck: " + w);
        // Forward along her deck (to starboard of her masts and hatch).
        double[] low = { 99 };
        w = walkTo(h, w, w.u(), 2, heading, 40, low);
        double u0 = w.u();
        w = walkTo(h, w, u0 + 6, 2, heading, 80, low);
        helper.assertTrue(w.u() > u0 + 5 && Math.abs(w.v() - deckY) < 0.01 && low[0] > deckY - 0.01, "walked forward along her deck: " + w + " lowest " + low[0]);
        // Over the side: her bulwark stops him.
        com.jrpetty.mcassistant.entity.DeckWalk.Walk side = walkTo(h, w, w.u(), 30, heading, 120, low);
        Kit.log("hb11 at the rail: " + side);
        helper.assertTrue(side.w() < p.maxB + 0.5 && Math.abs(side.v() - deckY) < 0.6, "kept aboard by her bulwark: " + side);
        // Below by the companion stairs: down to the lower deck.
        int[] lower = p.stands.get("lower");
        helper.assertTrue(lower != null, "she has a lower deck");
        low[0] = 99;
        w = walkTo(h, w, 21, -2, heading, 120, low);
        w = walkTo(h, w, 15, -2, heading, 160, low);
        Kit.log("hb11 below: " + w + " (lower deck stands at " + (p.lowerDeck + 1) + ")");
        helper.assertTrue(Math.abs(w.v() - (p.lowerDeck + 1)) < 0.01 && w.onGround(), "down the companion to her lower deck: " + w);
        helper.assertTrue(low[0] > p.lowerDeck + 0.99, "never through a deck: lowest " + low[0]);
        // And up again.
        w = walkTo(h, w, 21, -2, heading, 200, low);
        helper.assertTrue(Math.abs(w.v() - deckY) < 0.01, "up the companion to her main deck again: " + w);
        // The server's check: a place in her planking is refused, her deck is not.
        helper.assertTrue(!com.jrpetty.mcassistant.entity.DeckWalk.clear(h, new Vec3(h.deck().x, p.mainDeck + 0.2, 0)), "inside her deck's planks is no place to stand");
        helper.assertTrue(com.jrpetty.mcassistant.entity.DeckWalk.clear(h, h.deck()), "her deck is");
        helper.succeed();
    }

    // ============================================================ hb12: a passage sailed with a player aboard

    @GameTest(template = EMPTY, timeoutTicks = 12000, batch = "hb12_passage")
    public static void hb12_passage(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15692000, z2 = Z + 240;
        fresh(helper, DAY + 2000);
        UUID a = harbourTownAt(helper, x, Z, 12, Port.Tier.QUAY);
        UUID b = harbourTownAt(helper, x, z2, 12, Port.Tier.QUAY);
        sea(level, x + 30, x + 160, Z + 81, z2 - 81, Harbours.shore(a).surface() + 1);   // the two ports' water joined
        // An island in the way: the course goes round it.
        flat(level, x + 60, x + 150, Z + 100, Z + 140, Harbours.shore(a).surface() + 1);
        // The chart: the joined water (and the open sea she stands out into, past the test's own), the island not.
        com.jrpetty.mcassistant.entity.SeaRoute.SOUNDER_FOR_TESTS = (xx, zz) -> xx >= x + 34 && xx <= x + 300 && zz >= Z - 76 && zz <= z2 + 76
            && !(xx >= x + 56 && xx <= x + 154 && zz >= Z + 96 && zz <= Z + 144);
        Kit.hold(level, x + 200, Z + 120, 220);
        Kit.prepare(level, x + 200, Z + 120, 220);
        HarbourConfig.passageScaleForTests(6.0);
        Ships.Ship[] ship = new Ships.Ship[1];
        ServerPlayer[] you = new ServerPlayer[1];
        double[] last = new double[3];
        double[] worst = { 0 };
        int[] seen = new int[3];
        helper.runAtTickTime(10, () -> {
            HarbourConfig.movementForTests(true);
            Ships.Ship s = Ships.mooredForTests(level, a, ShipClass.BRIG, 0);
            helper.assertTrue(s != null, "a brig");
            ship[0] = s;
            int[] d = s.plan().stands.get("deck");
            BlockPos foot = Ships.place(s, d[0], d[1], d[2]);
            you[0] = BlinkGameTests.watcher(helper, level, foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5);
            s.dest = b;
            s.departAt = level.getGameTime();
            for (int i = 0; i < 40 && s.state == Ships.State.MOORED; i++) Ships.tickForTests(level);
            for (int i = 0; i < 40 && s.state == Ships.State.CASTING_OFF; i++) Ships.tickForTests(level);
            helper.assertTrue(s.state == Ships.State.OUTBOUND && you[0].getVehicle() instanceof ShipEntity, "under way with the player aboard: " + s.state);
            last[0] = you[0].getX();
            last[1] = you[0].getY();
            last[2] = you[0].getZ();
        });
        helper.onEachTick(() -> {
            if (you[0] == null || ship[0] == null) return;
            Ships.Ship s = ship[0];
            double step = Math.sqrt(you[0].distanceToSqr(last[0], last[1], last[2]));
            if (step > worst[0]) {
                worst[0] = step;
                Kit.log("hb12 the player's biggest step yet: " + step + " at tick " + level.getGameTime() + ", " + s.state + ", riding " + you[0].getVehicle());
            }
            last[0] = you[0].getX();
            last[1] = you[0].getY();
            last[2] = you[0].getZ();
            if (!s.bilge.isEmpty()) seen[0]++;
            if (s.state == Ships.State.OUTBOUND && level.getEntity(s.entity) instanceof ShipEntity e && Math.abs(e.getZ() - (Z + 120)) < 40) seen[1]++;
            if (s.state == Ships.State.MOORED && b.equals(s.port) && seen[2] == 0) {
                seen[2] = (int) level.getGameTime();
                Kit.log("hb12 made fast at the other port at tick " + seen[2] + "; worst step " + worst[0] + "; bilge kept " + seen[0] + " ticks; passing the island "
                    + seen[1] + " ticks; the player at " + you[0].position() + " riding " + you[0].getVehicle());
                helper.assertTrue(worst[0] < 2.5, "nobody blinked: the most the player moved in a tick was " + worst[0]);
                helper.assertTrue(seen[0] > 100, "her hold kept dry under way with a player aboard: " + seen[0]);
                helper.assertTrue(seen[1] > 20, "she sailed past the island in the world: " + seen[1]);
                helper.assertTrue(s.bilge.isEmpty(), "the sea given back: " + s.bilge.size());
                helper.assertTrue(you[0].getVehicle() == null && you[0].getY() > s.origin.getY(), "the player standing on her deck at her new berth: " + you[0].position());
                BlockPos leak = ShipPlace.leak(level, s.plan(), s.origin, s.bow, s.surface);
                helper.assertTrue(leak == null, "her hold dry at her berth: " + leak);
                Blink.unwatchForTests(you[0]);
                com.jrpetty.mcassistant.entity.SeaRoute.SOUNDER_FOR_TESTS = null;
                HarbourConfig.passageScaleForTests(null);
                done();
                helper.succeed();
            }
        });
    }

    // ============================================================ hb13: a player's own ship is his business

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "hb13_books")
    public static void hb13_books(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15695000;
        fresh(helper, DAY + 2000);
        UUID id = harbourTown(helper, x, 12, Port.Tier.QUAY);
        helper.runAtTickTime(10, () -> {
            ServerPlayer you = helper.makeMockServerPlayerInLevel();
            Ships.Ship s = Ships.mooredForTests(level, id, ShipClass.BRIG, 0);
            helper.assertTrue(s != null, "a brig");
            s.owner = you.getUUID();
            s.ownerName = you.getName().getString();
            com.jrpetty.mcassistant.entity.Business book = com.jrpetty.mcassistant.entity.ShipBooks.book(level, s);
            helper.assertTrue(book != null && book.type == com.jrpetty.mcassistant.entity.Business.Type.SHIP && book.ownedBy(you.getUUID()), "her books open as his business");
            long till0 = book.till;
            com.jrpetty.mcassistant.entity.ShipBooks.earnForTests(level, s, 30);
            helper.assertTrue(book.till - till0 == 3000 && book.allTime.revenue >= 3000, "her freight is her takings: till " + (book.till - till0) + ", revenue " + book.allTime.revenue);
            helper.assertTrue(com.jrpetty.mcassistant.entity.ShipShares.owed(level, you.getUUID()) == 0, "not paid aside at the Harbour page: it is the business's");
            s.port = s.home;
            com.jrpetty.mcassistant.entity.ShipBooks.arrivedForTests(level, s);
            Kit.log("hb13 books: " + com.jrpetty.mcassistant.entity.ShipBooks.words(level, s) + "; wages " + book.allTime.wages + ", other " + book.allTime.other);
            helper.assertTrue(book.allTime.wages >= ShipClass.BRIG.crew * 2 * 100L, "her company's wages out of her books: " + book.allTime.wages);
            helper.assertTrue(book.allTime.other >= ShipClass.BRIG.upkeep() * 100L, "her keep out of her books: " + book.allTime.other);
            helper.assertTrue(com.jrpetty.mcassistant.entity.Businesses.of(id, book.id) == book, "on the town's books' Businesses page");
            done();
            helper.succeed();
        });
    }

    // ============================================================ hb14: signed on as a deckhand

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "hb14_deckhand")
    public static void hb14_deckhand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15698000;
        fresh(helper, DAY + 2000);
        UUID id = harbourTown(helper, x, 12, Port.Tier.QUAY);
        helper.runAtTickTime(10, () -> {
            com.jrpetty.mcassistant.village.Ledger.addCoins(id, 500);
            Ships.Ship s = Ships.mooredForTests(level, id, ShipClass.BRIG, 0);
            helper.assertTrue(s != null, "a brig at her berth");
            int[] d = s.plan().stands.get("deck");
            BlockPos foot = Ships.place(s, d[0], d[1], d[2]);
            ServerPlayer you = helper.makeMockServerPlayerInLevel();
            you.teleportTo(level, foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5, 0, 0);
            Villages.Village v = Villages.get(id);
            boolean offered = false;
            for (com.jrpetty.mcassistant.entity.Shifts.Offer o : com.jrpetty.mcassistant.entity.Shifts.offers(level, v, you)) {
                if (o.role() == com.jrpetty.mcassistant.entity.ShiftRole.DECK) offered = true;
            }
            helper.assertTrue(offered, "a deckhand's shift on the jobs board");
            String took = com.jrpetty.mcassistant.entity.Shifts.take(you, id, "deck", false);
            Kit.log("hb14 take: " + took);
            helper.assertTrue(com.jrpetty.mcassistant.entity.Shifts.onShift(you), "signed on as a hand: " + took);
            int jobs = 0;
            for (int i = 0; i < 3; i++) {
                com.jrpetty.mcassistant.entity.Shifts.secondForTests(level, you);
                BlockPos at = com.jrpetty.mcassistant.entity.Shifts.targetForTests(you);
                String what = com.jrpetty.mcassistant.entity.Shifts.taskForTests(you);
                helper.assertTrue(at != null && what != null, "a job about her deck: " + what);
                you.teleportTo(level, at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 0, 0);
                helper.assertTrue(com.jrpetty.mcassistant.entity.Shifts.useForTests(level, you, at), "done by hand: " + what);
                jobs++;
            }
            int[] st = com.jrpetty.mcassistant.entity.Shifts.stateForTests(you);
            Kit.log("hb14 shift: " + java.util.Arrays.toString(st) + "; last " + com.jrpetty.mcassistant.entity.Shifts.lastForTests(you));
            helper.assertTrue(st != null && st[0] >= jobs && st[1] > 0, "the jobs counted and paid: " + java.util.Arrays.toString(st));
            com.jrpetty.mcassistant.entity.Shifts.endForTests(level, you);
            done();
            helper.succeed();
        });
    }

    // ============================================================ hb15: smooth way under sail (a boat's physics)

    @GameTest(template = EMPTY, timeoutTicks = 1400, batch = "hb15_smooth")
    public static void hb15_smooth(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15686000;
        fresh(helper, DAY + 2000);
        UUID id = harbourTown(helper, x, 12, Port.Tier.PORT);
        Ships.Ship[] ship = new Ships.Ship[1];
        ServerPlayer[] you = new ServerPlayer[1];
        List<double[]> track = new ArrayList<>();
        helper.runAtTickTime(10, () -> {
            HarbourConfig.movementForTests(true);
            Ships.Ship s = Ships.mooredForTests(level, id, ShipClass.MERCHANTMAN, 0);
            helper.assertTrue(s != null, "a merchantman");
            ship[0] = s;
            BlockPos foot = Ships.place(s, s.plan().stands.get("deck")[0], s.plan().stands.get("deck")[1], s.plan().stands.get("deck")[2]);
            you[0] = BlinkGameTests.watcher(helper, level, foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5);
            s.dest = id;
            s.cruise = true;
            s.departAt = level.getGameTime();
            s.castStep = 1;
            s.state = Ships.State.CASTING_OFF;
            for (int i = 0; i < 40 && s.state == Ships.State.CASTING_OFF; i++) Ships.tickForTests(level);
            helper.assertTrue(s.state == Ships.State.OUTBOUND, "under way: " + s.state);
        });
        helper.onEachTick(() -> {
            if (ship[0] == null || ship[0].entity == null || !(level.getEntity(ship[0].entity) instanceof ShipEntity e)) return;
            track.add(new double[]{ e.getX(), e.getZ(), e.heading(), you[0].getX(), you[0].getZ() });
        });
        helper.runAtTickTime(1300, () -> {
            helper.assertTrue(track.size() > 1000, "tracked her under way: " + track.size());
            double most = 0, jerk = 0, sum = 0, sum2 = 0, turn = 0, rider = 0;
            int n = 0;
            for (int i = 2; i < track.size(); i++) {
                double[] a = track.get(i - 2), b = track.get(i - 1), c = track.get(i);
                double d1 = Math.hypot(b[0] - a[0], b[1] - a[1]), d2 = Math.hypot(c[0] - b[0], c[1] - b[1]);
                most = Math.max(most, d2);
                jerk = Math.max(jerk, Math.abs(d2 - d1));
                turn = Math.max(turn, Math.abs(net.minecraft.util.Mth.wrapDegrees((float) (c[2] - b[2]))));
                rider = Math.max(rider, Math.hypot(c[3] - b[3], c[4] - b[4]));
                sum += d2;
                sum2 += d2 * d2;
                n++;
            }
            double mean = sum / n, var = sum2 / n - mean * mean;
            Kit.log("hb15 under way " + n + " ticks: largest step " + most + ", mean " + mean + ", variance " + var + ", largest change of step " + jerk
                + ", largest turn " + turn + " deg, the rider's largest step " + rider);
            helper.assertTrue(most <= ShipClass.MERCHANTMAN.speed * 1.3 + 0.02, "no step bigger than her speed allows: " + most);
            helper.assertTrue(jerk < 0.03, "her way changes smoothly, no faster than a boat gathers way (no block-to-block stepping): " + jerk);
            helper.assertTrue(turn <= 1.25, "she turns no faster than her rudder allows: " + turn);
            helper.assertTrue(rider < 0.6, "the rider carried smoothly with her: " + rider);
            Blink.unwatchForTests(you[0]);
            if (level.getEntity(ship[0].entity) instanceof ShipEntity e) e.discard();
            done();
            helper.succeed();
        });
    }

    // ============================================================ hb16: the helm steered with a boat's keys

    @GameTest(template = EMPTY, timeoutTicks = 800, batch = "hb16_helm")
    public static void hb16_helm(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15688000;
        fresh(helper, DAY + 2000);
        UUID id = harbourTown(helper, x, 12, Port.Tier.QUAY);
        ShipEntity[] ship = new ShipEntity[1];
        ServerPlayer[] you = new ServerPlayer[1];
        double[] at = new double[4];
        helper.runAtTickTime(10, () -> {
            HarbourConfig.movementForTests(true);
            Ships.Ship s = Ships.mooredForTests(level, id, ShipClass.BRIG, 0);
            helper.assertTrue(s != null, "a brig");
            BlockPos foot = Ships.place(s, s.plan().stands.get("deck")[0], s.plan().stands.get("deck")[1], s.plan().stands.get("deck")[2]);
            you[0] = BlinkGameTests.watcher(helper, level, foot.getX() + 0.5, foot.getY(), foot.getZ() + 0.5);
            s.owner = you[0].getUUID();
            s.ownerName = you[0].getName().getString();
            ShipEntity e = Ships.takeUpForTests(level, s);
            helper.assertTrue(e != null && you[0].getVehicle() == e, "aboard her under sail");
            // Out in the open water off her berth, her head to the sea (warped out), before the helm is taken.
            net.minecraft.core.Direction out = s.bow.getOpposite();
            BlockPos off = s.origin.relative(out, 45);
            e.clearOrders();
            e.moveTo(off.getX() + 0.5, e.getY(), off.getZ() + 0.5, 0, 0);
            e.setHeading(ShipEntity.degrees(out));
            e.takeHelm(you[0]);
            helper.assertTrue(you[0].getUUID().equals(e.helmsman()), "the helm is his");
            ship[0] = e;
            at[0] = e.getX();
            at[1] = e.getZ();
            at[2] = e.heading();
            e.helmKeys(you[0], 1F, 0F);                                           // forward: canvas set, way on
        });
        helper.runAtTickTime(130, () -> {
            ShipEntity e = ship[0];
            double moved = Math.hypot(e.getX() - at[0], e.getZ() - at[1]);
            Kit.log("hb16 ahead: moved " + moved + ", canvas " + e.sail() + ", speed " + e.speedNow());
            helper.assertTrue(moved > 8 && e.sail() > 0.5F, "forward on the keys set her canvas and gave her way: " + moved);
            at[3] = e.heading();
            e.helmKeys(you[0], 1F, 1F);                                           // and left: the rudder over
        });
        float[] swung = new float[2];                                             // her heading's turn summed tick by tick (she may come right round)
        helper.onEachTick(() -> {
            ShipEntity e = ship[0];
            if (e == null || helper.getTick() <= 131 || helper.getTick() > 330) return;
            swung[0] += net.minecraft.util.Mth.wrapDegrees(e.heading() - swung[1]);
            swung[1] = e.heading();
        });
        helper.runAtTickTime(131, () -> swung[1] = ship[0].heading());
        helper.runAtTickTime(330, () -> {
            ShipEntity e = ship[0];
            float turned = swung[0];
            Kit.log("hb16 helm over: turned " + turned + " degrees");
            helper.assertTrue(Math.abs(turned) > 30, "left on the keys brought her round: " + turned);
            e.helmKeys(you[0], -1F, 0F);                                          // back: canvas in, way off
        });
        helper.runAtTickTime(600, () -> {
            ShipEntity e = ship[0];
            Kit.log("hb16 back: canvas " + e.sail() + ", speed " + e.speedNow());
            helper.assertTrue(e.sail() < 0.2F && e.speedNow() < 0.08F, "back on the keys took her canvas in and her way off: " + e.speedNow());
            Blink.unwatchForTests(you[0]);
            e.discard();
            done();
            helper.succeed();
        });
    }

    // ============================================================ hb17: what her people put aboard sails with her

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "hb17_fitted")
    public static void hb17_fitted(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15689000;
        fresh(helper, DAY + 2000);
        UUID id = harbourTown(helper, x, 12, Port.Tier.QUAY);
        helper.runAtTickTime(10, () -> {
            HarbourConfig.movementForTests(true);
            Ships.Ship s = Ships.mooredForTests(level, id, ShipClass.BRIG, 0);
            helper.assertTrue(s != null, "a brig");
            ShipDesign.Plan p = s.plan();
            int[] d = p.stands.get("deck");
            // At her berth: a chest with goods and a torch set on her deck by hand.
            BlockPos chestAt = Ships.place(s, d[0] + 1, d[1] + 1, d[2]), torchAt = Ships.place(s, d[0] - 1, d[1] + 1, d[2]);
            level.setBlock(chestAt, Blocks.CHEST.defaultBlockState(), 3);
            ((Container) level.getBlockEntity(chestAt)).setItem(0, new ItemStack(Items.DIAMOND, 7));
            level.setBlock(torchAt, Blocks.TORCH.defaultBlockState(), 3);
            ShipEntity e = Ships.takeUpForTests(level, s);
            helper.assertTrue(e != null, "under sail");
            long ck = ShipDesign.pack(d[0] + 1, d[1] + 1, d[2]), tk = ShipDesign.pack(d[0] - 1, d[1] + 1, d[2]);
            helper.assertTrue(e.plan().byKey().get(ck) != null && e.plan().byKey().get(ck).state().is(Blocks.CHEST), "the chest sails with her");
            helper.assertTrue(e.plan().byKey().get(tk) != null && e.plan().byKey().get(tk).state().is(Blocks.TORCH), "the torch sails with her");
            helper.assertTrue(level.getBlockState(chestAt).isAir() || level.getBlockState(chestAt).is(Blocks.WATER), "nothing left at the berth");
            List<ItemStack> kept = com.jrpetty.mcassistant.entity.ShipFit.storeForTests(level, s, d[0] + 1, d[1] + 1, d[2]);
            helper.assertTrue(kept.get(0).is(Items.DIAMOND) && kept.get(0).getCount() == 7, "the chest's goods kept: " + kept.get(0));
            // Under way: a lantern put aboard, and the chest used.
            helper.assertTrue(com.jrpetty.mcassistant.entity.ShipFit.putForTests(level, s, d[0], d[1] + 1, d[2], Blocks.LANTERN.defaultBlockState()), "a lantern put aboard");
            com.jrpetty.mcassistant.entity.ShipFit.stowForTests(level, s, d[0] + 1, d[1] + 1, d[2], new ItemStack(Items.BREAD, 5));
            helper.assertTrue(e.plan().byKey().get(ShipDesign.pack(d[0], d[1] + 1, d[2])).state().is(Blocks.LANTERN), "her ship under sail carries it");
            // Collision: the chest is solid to a walker on her deck.
            helper.assertTrue(!com.jrpetty.mcassistant.entity.DeckWalk.clear(com.jrpetty.mcassistant.entity.DeckWalk.hull(e.plan()), new Vec3(d[0] + 1, d[2] + 0.2, d[1] + 1)),
                "a walker cannot stand in the chest");
            // Saved and read again (a restart): the same fitting and stowage.
            net.minecraft.nbt.CompoundTag saved = Ships.saveForTests(s, level.registryAccess());
            Ships.Ship again = Ships.loadForTests(saved, level.registryAccess());
            helper.assertTrue(again.built.size() == s.built.size() && again.built.get(ck) != null && again.built.get(ck).is(Blocks.CHEST), "her fitting outlasts a restart");
            helper.assertTrue(again.stowed.containsKey(ck), "and her chest's goods");
            // Made fast again: set down as blocks at her berth with what she carries.
            e.discard();
            s.entity = null;
            helper.assertTrue(Ships.mooredAgainForTests(level, s), "set down again");
            Container box = level.getBlockEntity(chestAt) instanceof Container c ? c : null;
            Kit.log("hb17 at her berth again: " + level.getBlockState(chestAt) + " " + (box == null ? "-" : box.getItem(0) + "," + box.getItem(1)));
            helper.assertTrue(box != null && level.getBlockState(Ships.place(s, d[0], d[1] + 1, d[2])).is(Blocks.LANTERN), "the chest and the lantern set down with her");
            boolean bread = false, diamonds = false;
            for (int i = 0; i < box.getContainerSize(); i++) {
                if (box.getItem(i).is(Items.BREAD)) bread = true;
                if (box.getItem(i).is(Items.DIAMOND) && box.getItem(i).getCount() == 7) diamonds = true;
            }
            helper.assertTrue(bread, "the bread stowed at sea is in the chest");
            helper.assertTrue(diamonds, "and the diamonds it held at her berth");
            done();
            helper.succeed();
        });
    }
    // ============================================================ [round 4] trade by sea, as the towns do it

    private static int itemsAboard(Ships.Ship s, net.minecraft.world.item.Item it) {
        int n = 0;
        for (Ships.Lot l : s.cargo) if (l.stage != Ships.Lot.PLANNED && l.stack.is(it)) n += l.stack.getCount();
        return n;
    }

    private static int lotsAboard(Ships.Ship s) {
        int n = 0;
        for (Ships.Lot l : s.cargo) if (l.stage == Ships.Lot.ABOARD) n += l.stack.getCount();
        return n;
    }

    /** Two ports trade by sea over several voyages, every call made in the books (nobody near either): goods and coin all accounted for. */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "hb18_trade")
    public static void hb18_trade(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15700000, x2 = 15700400;
        fresh(helper, DAY + 2000);
        UUID a = harbourTown(helper, x, 12, Port.Tier.QUAY);
        UUID b = harbourTown(helper, x2, 12, Port.Tier.QUAY);
        helper.runAtTickTime(10, () -> {
            Ships.Ship s = Ships.mooredForTests(level, a, ShipClass.BRIG, 0);
            helper.assertTrue(s != null, "a brig of the first port's");
            s.insured = false;
            int ya = Kit.surface(level, x - 20, Z).getY(), yb = Kit.surface(level, x2 - 20, Z).getY();
            ItemStack w = new ItemStack(Items.WHEAT, 64), fe = new ItemStack(Items.IRON_INGOT, 64);
            chestAt(level, new BlockPos(x - 16, ya, Z - 12), w.copy(), w.copy(), w.copy(), w.copy(), w.copy(), w.copy());
            chestAt(level, new BlockPos(x2 - 16, yb, Z - 12), fe.copy(), fe.copy(), fe.copy(), fe.copy(), fe.copy(), fe.copy());
            Ledger.addCoins(a, 500);
            Ledger.addCoins(b, 500);
            int coins0 = Ledger.coins(a) + Ledger.coins(b);
            int wa0 = stock(level, a, st -> st.is(Items.WHEAT)), wb0 = stock(level, b, st -> st.is(Items.WHEAT));
            int ia0 = stock(level, a, st -> st.is(Items.IRON_INGOT)), ib0 = stock(level, b, st -> st.is(Items.IRON_INGOT));
            com.jrpetty.mcassistant.entity.Voyages.FORCE_BOOKS = true;
            int arrivals = 0, home = 0;
            for (int i = 0; i < 600 && arrivals < 5; i++) {
                boolean atSea = s.state == Ships.State.AT_SEA && !s.calling;
                Ships.tickForTests(level);
                if (atSea && s.calling) {
                    arrivals++;
                    if (a.equals(s.port)) home++;
                    int wNow = stock(level, a, st -> st.is(Items.WHEAT)) + stock(level, b, st -> st.is(Items.WHEAT)) + itemsAboard(s, Items.WHEAT);
                    int iNow = stock(level, a, st -> st.is(Items.IRON_INGOT)) + stock(level, b, st -> st.is(Items.IRON_INGOT)) + itemsAboard(s, Items.IRON_INGOT);
                    helper.assertTrue(wNow == wa0 + wb0 && iNow == ia0 + ib0, "nothing made or lost at call " + arrivals + ": wheat " + wNow + " of " + (wa0 + wb0)
                        + ", iron " + iNow + " of " + (ia0 + ib0));
                    helper.assertTrue(Ships.holdCount(level, s) == lotsAboard(s), "her hold as her manifest says: " + Ships.holdCount(level, s) + " / " + lotsAboard(s));
                }
                if (s.state == Ships.State.AT_SEA && !s.calling) s.arriveAt = level.getGameTime();
                if (s.calling && s.dest != null) s.departAt = level.getGameTime();
            }
            int wa = stock(level, a, st -> st.is(Items.WHEAT)), wb = stock(level, b, st -> st.is(Items.WHEAT));
            int ia = stock(level, a, st -> st.is(Items.IRON_INGOT)), ib = stock(level, b, st -> st.is(Items.IRON_INGOT));
            int sink = arrivals * s.kind.crew * 2 + home * s.kind.upkeep();
            int coins1 = Ledger.coins(a) + Ledger.coins(b);
            Kit.log("hb18 " + s.name + ": " + s.voyages + " voyages, " + arrivals + " calls (" + home + " at home); wheat " + wa0 + "/" + wb0 + " -> " + wa + "/" + wb
                + ", iron " + ia0 + "/" + ib0 + " -> " + ia + "/" + ib + "; earned " + s.earned + "; coin " + coins0 + " -> " + coins1 + " (wages and keep " + sink
                + "); last in " + s.lastIn + "; last out " + s.lastOut + "; log " + s.log);
            helper.assertTrue(arrivals >= 4 && s.voyages >= 4, "several voyages: " + s.voyages);
            helper.assertTrue(wb > wb0 && wa < wa0, "wheat carried from the first port to the second: " + wa + "/" + wb);
            helper.assertTrue(ia > ia0 && ib < ib0, "iron carried home from the second: " + ia + "/" + ib);
            helper.assertTrue(s.earned >= 0, "she paid no more than she sold for: " + s.earned);
            helper.assertTrue(coins1 == coins0 - sink, "every coin accounted for: " + coins1 + " vs " + (coins0 - sink));
            helper.assertTrue(told(b, "is in from " + Villages.name(a)), "the second port's chronicle has her in from the first with her cargo: " + history(b));
            done();
            helper.succeed();
        });
    }

    /** A town with no quay sends its load by the road, though the other has a ship. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "hb19_road")
    public static void hb19_road(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15704000, x2 = 15704400;
        fresh(helper, DAY + 2000);
        UUID a = harbourTown(helper, x, 12, Port.Tier.QUAY);
        UUID b = harbourTown(helper, x2, 12, Port.Tier.PIER);
        helper.runAtTickTime(10, () -> {
            Ships.Ship s = Ships.mooredForTests(level, a, ShipClass.BRIG, 0);
            helper.assertTrue(s != null, "a brig");
            int y = Kit.surface(level, x - 20, Z).getY();
            chestAt(level, new BlockPos(x - 16, y, Z - 12), new ItemStack(Items.IRON_INGOT, 32));
            Shipments.Shipment sh = Shipments.dispatch(level, a, b, "deal/test", List.of(new ItemStack(Items.IRON_INGOT, 32)), 10);
            String why = com.jrpetty.mcassistant.entity.Voyages.choiceOf(a, b);
            Kit.log("hb19 " + why + "; her cargo " + Ships.manifest(s));
            helper.assertTrue(sh != null, "dispatched");
            helper.assertTrue(s.cargo.isEmpty(), "not by sea");
            helper.assertTrue(why.contains("road") && why.contains("no quay"), "by the road, the other having no quay: " + why);
            done();
            helper.succeed();
        });
    }

    /** [fix78] A stand-in player walks from the ground behind the port out onto its wharf, into its warehouse and its houses, and back: "" or what stopped it. */
    private static String quayWalk(GameTestHelper helper, int x, int y, UUID town) {
        ServerLevel level = helper.getLevel();
        BlockPos wharf = Port.landing(level, town);
        List<BlockPos> to = new ArrayList<>(List.of(wharf, Port.warehouseDoor(level, town)));
        to.addAll(Port.doorsForTests(level, town));
        net.minecraft.server.level.ServerPlayer foot = MineStairWalkGameTests.walker(helper);
        String out = "";
        for (BlockPos p : to) out += WalkCheck.between(level, foot, new BlockPos(x + 8, y, wharf.getZ()), p);
        MineStairWalkGameTests.letGo(level, foot);
        Kit.log("the port of " + Villages.name(town) + " (" + Port.tier(town) + ") walked to " + to.size() + " places: " + (out.isEmpty() ? "all of them" : out));
        return out;
    }

    /** The town builds its quay, and orders and builds a ship, of its own accord and out of real makings. */
    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "hb20_council")
    public static void hb20_council(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15708000, x2 = 15708400, x3 = 15708800;
        fresh(helper, DAY + 2000);
        UUID a = harbourTown(helper, x, 12, Port.Tier.QUAY);
        UUID b = harbourTown(helper, x2, 12, Port.Tier.QUAY);
        UUID c = harbourTown(helper, x3, 20, Port.Tier.PIER);
        helper.runAtTickTime(10, () -> {
            // The quay: voted by the council out of its treasury, built out of its stores.
            int yc = Kit.surface(level, x3 - 20, Z).getY();
            makings(level, x3 - 2, yc, Z - 12, 6);
            Ledger.addCoins(c, 700);
            Villages.Village vc = Villages.get(c);
            String vote = Port.voteForTests(level, vc);
            helper.assertTrue(vote.isEmpty(), "the council voted the quay: " + vote);
            int coinsC = Ledger.coins(c);
            for (int i = 0; i < 80 && Port.tier(c) != Port.Tier.QUAY; i++) Port.works(level, vc, Port.Tier.QUAY, 200);
            Kit.log("hb20 quay: tier " + Port.tier(c) + "; treasury " + coinsC + " -> " + Ledger.coins(c) + "; " + Ledger.note(c, "hb.done"));
            helper.assertTrue(Port.tier(c) == Port.Tier.QUAY, "the quay built: " + Port.tier(c) + " (" + Ledger.note(c, "hb.done") + ")");
            // [fix78] Walked onto from the ground behind it, out to where the crane sets its loads down, and into the warehouse.
            String walked = quayWalk(helper, x3, yc, c);
            helper.assertTrue(walked.isEmpty(), "the quay walked onto, never a jump: " + walked);
            // The ship: the council orders the biggest its water and its trade take, and the yard builds her of real makings.
            int ya = Kit.surface(level, x - 20, Z).getY(), yb = Kit.surface(level, x2 - 20, Z).getY();
            ItemStack pl = new ItemStack(Items.SPRUCE_PLANKS, 64);
            chestAt(level, new BlockPos(x - 16, ya, Z - 12), pl.copy(), pl.copy(), pl.copy(), pl.copy(), pl.copy(), pl.copy(), pl.copy(), pl.copy(), pl.copy(), pl.copy(),
                new ItemStack(Items.SPRUCE_LOG, 64), new ItemStack(Items.SPRUCE_LOG, 64), new ItemStack(Items.WHITE_WOOL, 32), new ItemStack(Items.IRON_INGOT, 32));
            chestAt(level, new BlockPos(x2 - 16, yb, Z - 12), new ItemStack(Items.WHITE_WOOL, 64), new ItemStack(Items.WHITE_WOOL, 64), new ItemStack(Items.GLASS, 64),
                new ItemStack(Items.GLASS_PANE, 64), new ItemStack(Items.SPRUCE_PLANKS, 64), new ItemStack(Items.IRON_INGOT, 64));
            Ledger.addCoins(a, 1000);
            helper.assertTrue(com.jrpetty.mcassistant.entity.Fleets.wantForTests(level, a) == ShipClass.BRIG, "a quay town with a port to trade with wants a brig: "
                + com.jrpetty.mcassistant.entity.Fleets.wantForTests(level, a));
            int coinsA = Ledger.coins(a), coinsB = Ledger.coins(b), woolB = stock(level, b, st -> st.is(Items.WHITE_WOOL)), planksA = stock(level, a, st -> st.is(Items.SPRUCE_PLANKS));
            Ships.Ship s = com.jrpetty.mcassistant.entity.Fleets.councilNowForTests(level, a);
            helper.assertTrue(s != null && s.kind == ShipClass.BRIG && s.state == Ships.State.YARD, "her keel laid: " + (s == null ? "-" : s.state));
            for (int i = 0; i < 400 && s.state == Ships.State.YARD; i++) Shipyard.workForTests(level, s, 40);
            int planksA1 = stock(level, a, st -> st.is(Items.SPRUCE_PLANKS)), woolB1 = stock(level, b, st -> st.is(Items.WHITE_WOOL));
            Kit.log("hb20 " + s.name + ": " + s.state + " after " + s.yard + " pieces; treasury " + coinsA + " -> " + Ledger.coins(a) + "; the other port " + coinsB + " -> "
                + Ledger.coins(b) + "; planks " + planksA + " -> " + planksA1 + "; its wool " + woolB + " -> " + woolB1 + "; " + Ledger.note(a, "hb.yardwait"));
            helper.assertTrue(s.state != Ships.State.YARD, "launched: " + s.state + " at piece " + s.yard + " of " + Shipyard.stepsForTests(s));
            helper.assertTrue(planksA1 < planksA, "built out of the town's stores");
            helper.assertTrue(woolB1 < woolB && Ledger.coins(b) > coinsB, "what the stores lacked bought out of another town's stores and paid for");
            done();
            helper.succeed();
        });
    }

    /** Loading and landing by the dockers: a trip a lot, the stores down only as a lot is carried, the hold as the manifest, paid at the port's price. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "hb21_dockers")
    public static void hb21_dockers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15712000, x2 = 15712400;
        fresh(helper, DAY + 2000);
        UUID a = harbourTown(helper, x, 12, Port.Tier.QUAY);
        UUID b = harbourTown(helper, x2, 12, Port.Tier.QUAY);
        helper.runAtTickTime(10, () -> {
            Ships.Ship s = Ships.mooredForTests(level, a, ShipClass.BRIG, 0);
            helper.assertTrue(s != null, "a brig");
            int y = Kit.surface(level, x - 20, Z).getY();
            ItemStack w = new ItemStack(Items.WHEAT, 64);
            chestAt(level, new BlockPos(x - 16, y, Z - 12), w.copy(), w.copy(), w.copy(), w.copy(), w.copy());
            int w0 = stock(level, a, st -> st.is(Items.WHEAT));
            for (int i = 0; i < 5; i++) Docks.lotForTests(s, new ItemStack(Items.WHEAT, 64), b, 30);
            helper.assertTrue(stock(level, a, st -> st.is(Items.WHEAT)) == w0, "on her manifest, still in the stores");
            int trips = 0;
            for (int turn = 0; turn < 40; turn++) {
                int t = Docks.tripsForTests(level, s, 1);
                trips += t;
                int now = stock(level, a, st -> st.is(Items.WHEAT)), handled = 0;
                for (Ships.Lot l : s.cargo) if (l.stage != Ships.Lot.PLANNED) handled += l.stack.getCount();
                helper.assertTrue(now + handled == w0, "the stores down only by what the dockers have taken: " + now + " + " + handled + " vs " + w0);
                boolean all = true;
                for (Ships.Lot l : s.cargo) if (l.stage != Ships.Lot.ABOARD) all = false;
                if (all) break;
            }
            Kit.log("hb21 loaded in " + trips + " trips; her hold " + Ships.holdCount(level, s) + "; the stores " + w0 + " -> " + stock(level, a, st -> st.is(Items.WHEAT)));
            helper.assertTrue(trips == 5, "a trip a lot: " + trips);
            helper.assertTrue(Ships.holdCount(level, s) == 320 && lotsAboard(s) == 320, "her hold as her manifest: " + Ships.holdCount(level, s));
            // Landed at a port as a ship of another town's: into its stores, paid for at its price.
            s.home = b;
            for (Ships.Lot l : s.cargo) l.to = a;
            Ledger.addCoins(a, 400);
            int ca = Ledger.coins(a), cb = Ledger.coins(b);
            int t2 = Docks.tripsForTests(level, s, 60);
            int w2 = stock(level, a, st -> st.is(Items.WHEAT));
            Kit.log("hb21 landed in " + t2 + " trips; the stores " + w2 + "; treasuries " + ca + " -> " + Ledger.coins(a) + ", " + cb + " -> " + Ledger.coins(b) + "; earned " + s.earned);
            helper.assertTrue(t2 == 5 && Ships.holdCount(level, s) == 0, "landed a trip a lot: " + t2);
            helper.assertTrue(w2 == w0, "every grain ashore again: " + w2);
            helper.assertTrue(ca - Ledger.coins(a) == 150 && Ledger.coins(b) - cb == 150 && s.earned == 150, "paid at the port's price into her purse");
            done();
            helper.succeed();
        });
    }

    /** A player's freight: handed to her company, loaded, carried, landed and kept for him at the other port. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "hb22_freight")
    public static void hb22_freight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15716000, x2 = 15716400;
        fresh(helper, DAY + 2000);
        UUID a = harbourTown(helper, x, 12, Port.Tier.QUAY);
        UUID b = harbourTown(helper, x2, 12, Port.Tier.QUAY);
        helper.runAtTickTime(10, () -> {
            Ships.Ship s = Ships.mooredForTests(level, a, ShipClass.BRIG, 0);
            helper.assertTrue(s != null, "a brig");
            s.dest = b;
            s.departAt = level.getGameTime() + 100000;
            int y = Kit.surface(level, x - 20, Z).getY();
            VillageFolkEntity mate = town(helper, x - 40, Z + 40, y, 1).get(0);
            s.crew.add(mate.getUUID());
            ServerPlayer p = helper.makeMockServerPlayerInLevel();
            p.getInventory().add(new ItemStack(com.jrpetty.mcassistant.McAssistantMod.VILLAGE_COIN.get(), 20));
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.AMETHYST_SHARD, 32));
            int coins0 = Market.coinsHeld(p);
            boolean booked = com.jrpetty.mcassistant.entity.Voyages.freightForTests(mate, p, p.getMainHandItem());
            helper.assertTrue(booked && p.getMainHandItem().isEmpty() && Market.coinsHeld(p) < coins0, "booked and paid: " + Market.coinsHeld(p));
            Docks.workNowForTests(level, s, 8);
            helper.assertTrue(Ships.holdCount(level, s) == 32, "loaded the same way: " + Ships.holdCount(level, s));
            com.jrpetty.mcassistant.entity.Voyages.FORCE_BOOKS = true;
            s.departAt = level.getGameTime();
            for (int i = 0; i < 40 && !(s.calling && b.equals(s.port)); i++) {
                Ships.tickForTests(level);
                if (s.state == Ships.State.AT_SEA && !s.calling) s.arriveAt = level.getGameTime();
                if (s.calling && a.equals(s.port)) s.departAt = level.getGameTime();
            }
            List<ItemStack> waiting = Ships.parcelsForTests(level, p.getUUID(), b);
            int n = 0;
            for (ItemStack st : waiting) if (st.is(Items.AMETHYST_SHARD)) n += st.getCount();
            Kit.log("hb22 her log " + s.log + "; waiting for him at the other port: " + n);
            helper.assertTrue(n == 32, "his freight landed and kept for him: " + n);
            done();
            helper.succeed();
        });
    }

    /** A neck of water too narrow for a brig (or a merchantman) is no way for her; a smack goes through. */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "hb23_neck")
    public static void hb23_neck(GameTestHelper helper) {
        com.jrpetty.mcassistant.entity.SeaRoute.Sounder neck = (xx, zz) -> xx < 0 || xx > 200 || zz >= -12 && zz <= 11;
        com.jrpetty.mcassistant.entity.SeaRoute.Sounder open = (xx, zz) -> true;
        java.util.Map<ShipClass, Boolean> through = new java.util.LinkedHashMap<>();
        for (ShipClass k : new ShipClass[]{ ShipClass.SMACK, ShipClass.CUTTER, ShipClass.BRIG, ShipClass.MERCHANTMAN }) {
            through.put(k, !com.jrpetty.mcassistant.entity.SeaRoute.plot(neck, -100, 0, 300, 0, 62, com.jrpetty.mcassistant.entity.Voyages.room(k)).isEmpty());
            helper.assertTrue(!com.jrpetty.mcassistant.entity.SeaRoute.plot(open, -100, 0, 300, 0, 62, com.jrpetty.mcassistant.entity.Voyages.room(k)).isEmpty(), "open water takes a " + k.label);
        }
        Kit.log("hb23 through a neck 24 wide: " + through);
        helper.assertTrue(through.get(ShipClass.SMACK) && through.get(ShipClass.CUTTER), "the small craft go through");
        helper.assertTrue(!through.get(ShipClass.BRIG) && !through.get(ShipClass.MERCHANTMAN), "the big ships do not");
        helper.succeed();
    }

    /** A town on narrow water builds only small craft, whatever its treasury; a wide-water town builds big ships; a big ship never goes into a creek. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "hb24_water")
    public static void hb24_water(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15720000, x2 = 15720400;
        fresh(helper, DAY + 2000);
        UUID a = harbourTown(helper, x, 12, Port.Tier.PORT);
        UUID b = harbourTown(helper, x2, 12, Port.Tier.QUAY);
        helper.runAtTickTime(10, () -> {
            Port.channelForTests(a, 8, 3);                                       // a river mouth: eight across, three deep
            Ships.clearYardForTests(level, a);                                     // whatever the council ordered while the towns were set up
            Ships.clearYardForTests(level, b);
            java.util.Set<ShipClass> wanted = new java.util.LinkedHashSet<>();
            java.util.Random r = new java.util.Random(4);
            for (int i = 0; i < 60; i++) {
                Ledger.addCoins(a, r.nextInt(400));
                ShipClass k = com.jrpetty.mcassistant.entity.Fleets.wantForTests(level, a);
                if (k != null) wanted.add(k);
            }
            String brig = Shipyard.cannot(level, a, ShipClass.BRIG), port = Port.cannot(level, a, Port.Tier.PORT);
            Kit.log("hb24 the river town would order " + wanted + "; a brig: " + brig);
            helper.assertTrue(!wanted.contains(ShipClass.BRIG) && !wanted.contains(ShipClass.MERCHANTMAN) && !wanted.contains(ShipClass.CUTTER), "only small craft: " + wanted);
            helper.assertTrue(brig.contains("ground"), "a player told why not: " + brig);
            // The wide-water town builds big.
            Port.channelForTests(b, 40, 9);
            Port.channelForTests(a, 40, 9);
            Ledger.addCoins(b, 2000);
            ShipClass wide = com.jrpetty.mcassistant.entity.Fleets.wantForTests(level, b);
            ShipClass deep = com.jrpetty.mcassistant.entity.Fleets.wantForTests(level, a);
            Kit.log("hb24 the wide-water quay town wants " + wide + "; the deep-water port " + deep);
            helper.assertTrue(wide == ShipClass.BRIG && deep == ShipClass.MERCHANTMAN, "big ships where the water is wide: " + wide + ", " + deep);
            // A merchantman bound for a creek turns back.
            Ships.Ship s = Ships.mooredForTests(level, a, ShipClass.MERCHANTMAN, 0);
            helper.assertTrue(s != null, "a merchantman");
            Port.channelForTests(b, 8, 3);
            com.jrpetty.mcassistant.entity.Voyages.FORCE_BOOKS = true;
            s.dest = b;
            s.departAt = level.getGameTime();
            for (int i = 0; i < 10 && s.state != Ships.State.AT_SEA; i++) Ships.tickForTests(level);
            if (s.calling) { s.dest = b; s.departAt = level.getGameTime(); Ships.tickForTests(level); }
            s.arriveAt = level.getGameTime();
            Ships.tickForTests(level);
            Kit.log("hb24 the merchantman: " + s.state + " bound for " + (s.dest == null ? "-" : Villages.name(s.dest)) + "; " + s.log);
            helper.assertTrue(!b.equals(s.port) && !b.equals(s.dest), "she never goes into the creek");
            done();
            helper.succeed();
        });
    }

    /** A town on a pond (no water a trading ship fits) sends its loads by the road. */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "hb25_pond")
    public static void hb25_pond(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15724000, x2 = 15724400;
        fresh(helper, DAY + 2000);
        UUID a = harbourTown(helper, x, 12, Port.Tier.QUAY);
        UUID b = harbourTown(helper, x2, 12, Port.Tier.QUAY);
        helper.runAtTickTime(10, () -> {
            Ships.Ship s = Ships.mooredForTests(level, a, ShipClass.CUTTER, 0);
            helper.assertTrue(s != null, "a cutter");
            Port.channelForTests(a, 6, 2);
            int y = Kit.surface(level, x - 20, Z).getY();
            chestAt(level, new BlockPos(x - 16, y, Z - 12), new ItemStack(Items.IRON_INGOT, 32));
            Shipments.dispatch(level, a, b, "deal/test", List.of(new ItemStack(Items.IRON_INGOT, 32)), 10);
            String why = com.jrpetty.mcassistant.entity.Voyages.choiceOf(a, b);
            Kit.log("hb25 " + why);
            helper.assertTrue(s.cargo.isEmpty() && why.contains("road"), "by the road: " + why);
            helper.assertTrue(com.jrpetty.mcassistant.entity.Fleets.wantForTests(level, a) == null, "orders no trading ship");
            done();
            helper.succeed();
        });
    }

    /** Out of one port in sight and into the other in sight: never put on or taken off the water in sight, no step bigger than her pace. */
    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "hb26_between")
    public static void hb26_between(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15728000, x2 = 15728400;
        fresh(helper, DAY + 2000);
        UUID a = harbourTown(helper, x, 12, Port.Tier.QUAY);
        UUID b = harbourTown(helper, x2, 12, Port.Tier.QUAY);
        Ships.Ship[] ship = new Ships.Ship[1];
        ServerPlayer[] eye = new ServerPlayer[2];
        List<double[]> track = new ArrayList<>();
        boolean[] phase = new boolean[3];
        String[] bad = { "" };
        helper.runAtTickTime(10, () -> {
            HarbourConfig.movementForTests(true);
            Ships.Ship s = Ships.mooredForTests(level, a, ShipClass.BRIG, 0);
            helper.assertTrue(s != null, "a brig");
            ship[0] = s;
            int y = Kit.surface(level, x - 20, Z).getY();
            eye[0] = BlinkGameTests.watcher(helper, level, x - 10, y, Z + 20);
            s.dest = b;
            s.departAt = level.getGameTime();
            s.castStep = 1;
            s.state = Ships.State.CASTING_OFF;
            for (int i = 0; i < 40 && s.state == Ships.State.CASTING_OFF; i++) Ships.tickForTests(level);
            helper.assertTrue(s.state == Ships.State.OUTBOUND, "out in sight: " + s.state);
        });
        helper.onEachTick(() -> {
            Ships.Ship s = ship[0];
            if (s == null) return;
            if (level.getGameTime() % 20 == 0) Ships.tickForTests(level);
            ShipEntity e = s.entity == null ? null : (ShipEntity) level.getEntity(s.entity);
            if (e != null) {
                track.add(new double[]{ e.getX(), e.getZ(), phase[1] ? 1 : 0 });
                if (track.size() == 1 || track.get(track.size() - 2)[2] != track.get(track.size() - 1)[2]) {
                    if (phase[1] && Blink.seenAt(level, e.getX(), e.getZ(), 0)) bad[0] += " put on the water in sight at " + e.blockPosition().toShortString();
                }
            }
            if (!phase[0] && s.state == Ships.State.OUTBOUND && track.size() > 400) {
                phase[0] = true;                                                 // the first eye goes home; she stands out of sight and is in the books
                Blink.unwatchForTests(eye[0]);
                eye[0].discard();
                int y2 = Kit.surface(level, x2 - 60, Z).getY();
                eye[1] = BlinkGameTests.watcher(helper, level, x2 - 60, y2, Z);
            }
            if (phase[0] && !phase[1] && s.state == Ships.State.AT_SEA) {
                phase[1] = true;
                track.clear();
                s.arriveAt = level.getGameTime();
            }
            if (phase[1] && s.state == Ships.State.MOORED && b.equals(s.port) && !phase[2]) {
                phase[2] = true;
                double most = 0;
                for (int i = 1; i < track.size(); i++) most = Math.max(most, Math.hypot(track.get(i)[0] - track.get(i - 1)[0], track.get(i)[1] - track.get(i - 1)[1]));
                Kit.log("hb26 in at the other port after " + track.size() + " ticks under sail; largest step " + most + bad[0] + "; " + s.log);
                helper.assertTrue(bad[0].isEmpty(), bad[0]);
                helper.assertTrue(track.size() > 100 && most <= ShipClass.BRIG.speed * 1.3 + 0.02, "sailed in at her pace: " + most + " over " + track.size());
                if (eye[1] != null) Blink.unwatchForTests(eye[1]);
                done();
                helper.succeed();
            }
        });
    }

    // ============================================================ [harbour5] the harbour asleep, and the deals' loads kept

    /** Everything a test held over the server put back (a failed assertion too): the towns' reckoning, the watchers, the flags. */
    private static void asleepDone(ServerLevel level) {
        com.jrpetty.mcassistant.entity.TownLod.forceForTests(level.getServer(), null);
        Blink.unwatchAll();
        Port.seenForCatchUp = null;
        done();
    }

    /** A works' makings with no glass and no wool (bought of another town's stores when it wants them). */
    private static void plainMakings(ServerLevel level, int x, int y, int z, int chests) {
        for (int c = 0; c < chests; c++) {
            ItemStack[] g = new ItemStack[27];
            for (int i = 0; i < 27; i++) {
                g[i] = switch (i) {
                    case 18, 19 -> new ItemStack(Items.OAK_PLANKS, 64);
                    case 14, 15, 16, 17, 20 -> new ItemStack(Items.OAK_LOG, 64);
                    case 21 -> new ItemStack(Items.OAK_FENCE, 64);
                    case 22 -> new ItemStack(Items.LANTERN, 32);
                    case 23 -> new ItemStack(Items.CHEST, 16);
                    case 24 -> new ItemStack(Items.BARREL, 16);
                    case 25 -> new ItemStack(Items.IRON_INGOT, 64);
                    default -> new ItemStack(Items.STONE_BRICKS, 64);
                };
            }
            chestAt(level, new BlockPos(x + c * 2, y, z), g);
        }
    }

    /**
     * A town nobody is near votes its quay, buys what its stores lack of another (sleeping) town's, builds the quay and orders and
     * builds a brig, all in the books with nothing set in the world; she is launched in the books and joins its fleet. Awake again,
     * watched: the quay goes up a few pieces a visit by its hands, and she never appears at her berth (she stands in from the roads
     * and waits off while she may not sail in); nobody watching: the rest of the quay is up at once and she is set down at her berth.
     * Nothing conjured; the works' account back to nothing.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "hb27_asleep")
    public static void hb27_asleep(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15732000, x2 = 15732400;
        fresh(helper, DAY + 2000);
        UUID a = harbourTown(helper, x, 20, Port.Tier.PIER);
        UUID b = harbourTown(helper, x2, 12, Port.Tier.QUAY);
        Ships.Ship[] ship = new Ships.Ship[1];
        long[] t0 = { 0, 0, 0 };
        int[] phase = { 0 };
        helper.runAtTickTime(10, () -> {
            try {
                Villages.Village va = Villages.get(a);
                helper.assertTrue(Port.surveyForTests(level, a) != null, "room for a port: " + Ledger.note(a, "hb.why"));
                int ya = Kit.surface(level, x - 20, Z).getY(), yb = Kit.surface(level, x2 - 20, Z).getY();
                plainMakings(level, x - 2, ya, Z - 12, 6);
                ItemStack pl = new ItemStack(Items.SPRUCE_PLANKS, 64);
                chestAt(level, new BlockPos(x - 16, ya, Z - 12), pl.copy(), pl.copy(), pl.copy(), pl.copy(), pl.copy(), pl.copy(), pl.copy(), pl.copy(),
                    pl.copy(), pl.copy(), pl.copy(), pl.copy(), new ItemStack(Items.SPRUCE_LOG, 64), new ItemStack(Items.SPRUCE_LOG, 64));
                ItemStack wool = new ItemStack(Items.WHITE_WOOL, 64), glass = new ItemStack(Items.GLASS, 64);
                chestAt(level, new BlockPos(x2 - 16, yb, Z - 12), wool.copy(), wool.copy(), wool.copy(), wool.copy(), glass.copy(), glass.copy(),
                    new ItemStack(Items.GLASS_PANE, 64));
                Ledger.addCoins(a, 1200);
                int quayLeft = Port.leftForTests(level, a, Port.Tier.QUAY);
                int coinsB = Ledger.coins(b), woolB = stock(level, b, st -> st.is(Items.WHITE_WOOL)), glassB = stock(level, b, st -> st.is(Items.GLASS));
                long conjured = com.jrpetty.mcassistant.entity.Mint.conjured();
                t0[2] = conjured;
                for (UUID id : new UUID[]{ a, b }) com.jrpetty.mcassistant.entity.TownLod.ratesForTests(id, new com.jrpetty.mcassistant.entity.TownLod.Rates(java.util.Map.of(), 0, 0, 5.0));
                com.jrpetty.mcassistant.entity.TownLod.forceForTests(level.getServer(), com.jrpetty.mcassistant.entity.TownLod.Lod.AWAY);
                helper.assertTrue(com.jrpetty.mcassistant.entity.TownLod.away(a) && com.jrpetty.mcassistant.entity.TownLod.away(b), "both towns asleep");
                com.jrpetty.mcassistant.entity.Voyages.FORCE_BOOKS = true;
                int planksA = stock(level, a, st -> st.is(Items.SPRUCE_PLANKS));
                Ships.Ship s = null;
                int days = 0;
                for (; days < 40 && (s == null || s.state == Ships.State.YARD); days++) {
                    com.jrpetty.mcassistant.entity.TownLod.stepForTests(a, 1.0);
                    Port.tickForTests(level, va);                                // asleep: nothing (its works are the books')
                    for (Ships.Ship o : Ships.of(level, a)) s = o;
                }
                helper.assertTrue(Port.tier(a) == Port.Tier.QUAY, "the quay built in the books: " + Port.tier(a) + " (" + Ledger.note(a, "hb.done") + ")");
                helper.assertTrue(told(a, "works on a stone quay for the harbour were begun") && told(a, "the harbour became a stone quay"), "voted and opened: " + history(a));
                helper.assertTrue(Port.leftForTests(level, a, Port.Tier.QUAY) == quayLeft, "nothing of it set in the world asleep: " + Port.leftForTests(level, a, Port.Tier.QUAY) + " of " + quayLeft);
                helper.assertTrue(s != null && s.state != Ships.State.YARD && s.launchedDay >= 0, "a ship ordered, built and launched in the books: " + (s == null ? "-" : s.state + " " + s.booked));
                helper.assertTrue(told(a, "was launched from the slip"), "her launch told");
                int coinsB1 = Ledger.coins(b), woolB1 = stock(level, b, st -> st.is(Items.WHITE_WOOL)), glassB1 = stock(level, b, st -> st.is(Items.GLASS));
                int planksA1 = stock(level, a, st -> st.is(Items.SPRUCE_PLANKS));
                Kit.log("hb27 asleep " + days + " days: tier " + Port.tier(a) + ", owed " + Port.owedForTests(a) + ", account "
                    + com.jrpetty.mcassistant.entity.HarbourBooks.heldForTests(a, "port") + "; " + s.name + " " + s.state + "; planks " + planksA + " -> " + planksA1
                    + "; the other town's coin " + coinsB + " -> " + coinsB1 + ", wool " + woolB + " -> " + woolB1 + ", glass " + glassB + " -> " + glassB1);
                helper.assertTrue(planksA1 < planksA, "built out of its own (sleeping) stores");
                helper.assertTrue(coinsB1 > coinsB && (woolB1 < woolB || glassB1 < glassB), "what it lacked bought of the other town's stores, paid for");
                for (int i = 0; i < 4 && !s.calling; i++) {
                    s.arriveAt = level.getGameTime();
                    Ships.tickForTests(level);
                }
                helper.assertTrue(s.calling && a.equals(s.port), "she is in her own port, in the books: " + s.state + " calling " + s.calling);
                helper.assertTrue(ShipPlace.standing(level, s.plan(), Port.originFor(Harbours.shore(a), Port.layout(level, a), Port.berths(level, a).get(0), s.kind),
                    Port.berths(level, a).get(0).bow()) < 10, "nothing of her in the world");
                ship[0] = s;
                // Awake again, the works watched.
                com.jrpetty.mcassistant.entity.Voyages.FORCE_BOOKS = false;
                BlockPos crane = Port.crane(level, a);
                Blink.watch(level, crane.getX(), crane.getZ());
                com.jrpetty.mcassistant.entity.TownLod.forceForTests(level.getServer(), com.jrpetty.mcassistant.entity.TownLod.Lod.FULL);
                t0[0] = level.getGameTime();
                phase[0] = 1;
            } catch (RuntimeException e) {
                asleepDone(level);
                throw e;
            }
        });
        helper.onEachTick(() -> {
            if (phase[0] != 1) return;
            try {
                Ships.Ship s = ship[0];
                if (!com.jrpetty.mcassistant.entity.TownLod.settledForTests(a)) {
                    helper.assertTrue(level.getGameTime() - t0[0] < 1500, "its stores brought up to the books");
                    return;
                }
                phase[0] = 2;
                Villages.Village va = Villages.get(a);
                int most = 0, sum = 0, before = Port.leftForTests(level, a, Port.Tier.QUAY);
                for (int visit = 0; visit < 5; visit++) {
                    int c0 = Port.caughtUp;
                    Port.tickForTests(level, va);
                    int d = Port.caughtUp - c0;
                    most = Math.max(most, d);
                    sum += d;
                }
                Kit.log("hb27 watched: " + sum + " pieces in 5 visits (most " + most + "); owed " + Port.owedForTests(a));
                helper.assertTrue(sum > 0 && most <= 10, "watched, its hands put it up a few pieces a visit: " + sum + ", most " + most);
                helper.assertTrue(!Port.owedForTests(a).isEmpty() && Port.leftForTests(level, a, Port.Tier.QUAY) > 0, "not popped up whole in sight: " + Port.leftForTests(level, a, Port.Tier.QUAY) + " of " + before);
                // Her port awake and watched: she stands in from the roads (never set down at her berth in sight), waits off while she may not sail in.
                HarbourConfig.movementForTests(true);
                Ships.tickForTests(level);
                helper.assertTrue(!s.calling && s.state == Ships.State.AT_SEA, "watched, she comes in from the roads: " + s.state + " calling " + s.calling);
                HarbourConfig.movementForTests(false);
                s.arriveAt = level.getGameTime();
                Ships.tickForTests(level);
                helper.assertTrue(s.state == Ships.State.AT_SEA && s.entity == null, "in sight and may not sail in: she waits off, never appears: " + s.state);
                // Nobody watching: the rest at once, and she is at her berth.
                Blink.unwatchAll();
                for (int i = 0; i < 4 && !Port.owedForTests(a).isEmpty(); i++) Port.tickForTests(level, va);
                int left = Port.leftForTests(level, a, Port.Tier.QUAY);
                int account = com.jrpetty.mcassistant.entity.HarbourBooks.heldForTests(a, "port");
                s.arriveAt = level.getGameTime();
                Ships.tickForTests(level);
                Kit.log("hb27 unwatched: quay pieces left " + left + "; account " + account + "; " + s.name + " " + s.state + " at " + (s.port == null ? "-" : Villages.name(s.port))
                    + "; log " + s.log + "; conjured " + t0[2] + " -> " + com.jrpetty.mcassistant.entity.Mint.conjured());
                helper.assertTrue(Port.owedForTests(a).isEmpty() && left == 0, "the quay stands whole: " + left + " left, owed " + Port.owedForTests(a));
                helper.assertTrue(account == 0, "the works' account back to nothing: " + account);
                helper.assertTrue(s.state == Ships.State.MOORED && a.equals(s.port) && ShipPlace.standing(level, s.plan(), s.origin, s.bow) == s.plan().solid(),
                    "she lies at her berth: " + s.state);
                helper.assertTrue(com.jrpetty.mcassistant.entity.Mint.conjured() == t0[2], "nothing out of nothing");
                asleepDone(level);
                helper.succeed();
            } catch (RuntimeException e) {
                phase[0] = 3;
                asleepDone(level);
                throw e;
            }
        });
    }

    /** Iron in a town's chests, all told (its kept stores too), counted as it lies. */
    private static int chestCount(Container box, net.minecraft.world.item.Item it) {
        int n = 0;
        for (int i = 0; i < box.getContainerSize(); i++) if (box.getItem(i).is(it)) n += box.getItem(i).getCount();
        return n;
    }

    /** Ticks a ship through her books till this holds (her waits cut short). */
    private static void sailBooks(ServerLevel level, Ships.Ship s, java.util.function.BooleanSupplier until, int most) {
        for (int i = 0; i < most && !until.getAsBoolean(); i++) {
            if (s.state == Ships.State.AT_SEA && !s.calling) s.arriveAt = level.getGameTime();
            if (s.calling && s.dest != null) s.departAt = level.getGameTime();
            if (s.state == Ships.State.MOORED && s.dest != null) s.departAt = level.getGameTime();
            Ships.tickForTests(level);
        }
    }

    /**
     * A deal's load carried by sea stays in the sender's stores, kept for her, till her dockers carry each lot aboard: the town
     * can neither spend nor sell it nor send it again meanwhile; each trip takes a lot out of the chests and into her hold; landed
     * at the other port and paid for. Iron and coin counted at every turn.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "hb28_kept")
    public static void hb28_kept(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15736000, x2 = 15736400;
        fresh(helper, DAY + 2000);
        UUID a = harbourTown(helper, x, 12, Port.Tier.QUAY);
        UUID b = harbourTown(helper, x2, 12, Port.Tier.QUAY);
        helper.runAtTickTime(10, () -> {
            com.jrpetty.mcassistant.entity.Wagons.registerCarrier();
            Ships.Ship s = Ships.mooredForTests(level, a, ShipClass.BRIG, 0);
            helper.assertTrue(s != null, "a brig");
            s.insured = false;
            int y = Kit.surface(level, x - 20, Z).getY();
            Container box = chestAt(level, new BlockPos(x - 16, y, Z - 12), new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.IRON_INGOT, 64));
            Ledger.addCoins(a, 300);
            Ledger.addCoins(b, 300);
            int ironB0 = stock(level, b, st -> st.is(Items.IRON_INGOT));
            Shipments.Shipment sh = Shipments.dispatch(level, a, b, "deal/test", List.of(new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.IRON_INGOT, 64)), 20);
            Kit.log("hb28 " + com.jrpetty.mcassistant.entity.Voyages.choiceOf(a, b) + "; " + Ships.manifestLines(s));
            helper.assertTrue(sh != null && Shipments.reserved(sh.id()), "dispatched by sea, kept in the stores");
            helper.assertTrue(s.cargo.size() == 2 && s.cargo.stream().allMatch(l -> l.reserved && l.stage == Ships.Lot.PLANNED), "two lots on her manifest, kept for her");
            helper.assertTrue(chestCount(box, Items.IRON_INGOT) == 128, "still in the chest: " + chestCount(box, Items.IRON_INGOT));
            helper.assertTrue(stock(level, a, st -> st.is(Items.IRON_INGOT)) == 0, "not the town's to use: " + stock(level, a, st -> st.is(Items.IRON_INGOT)));
            helper.assertTrue(!com.jrpetty.mcassistant.entity.TownWork.takeFromTown(level, a, st -> st.is(Items.IRON_INGOT), 1), "the works cannot spend it");
            helper.assertTrue(Shipments.dispatch(level, a, b, "deal/again", List.of(new ItemStack(Items.IRON_INGOT, 8)), 2) == null, "nor send it again");
            int coins0 = Ledger.coins(a) + Ledger.coins(b);
            int trips = 0;
            for (int turn = 0; turn < 30; turn++) {
                trips += Docks.tripsForTests(level, s, 1);
                int handled = 0;
                for (Ships.Lot l : s.cargo) if (l.stage != Ships.Lot.PLANNED) handled += l.stack.getCount();
                int inChest = chestCount(box, Items.IRON_INGOT);
                helper.assertTrue(inChest + handled == 128, "out of the chest only as a docker takes it: " + inChest + " + " + handled);
                if (s.cargo.stream().allMatch(l -> l.stage == Ships.Lot.ABOARD)) break;
            }
            helper.assertTrue(trips == 2 && chestCount(box, Items.IRON_INGOT) == 0 && Ships.holdCount(level, s) == 128, "a trip a lot, all aboard: " + trips + ", hold " + Ships.holdCount(level, s));
            com.jrpetty.mcassistant.entity.Voyages.FORCE_BOOKS = true;
            sailBooks(level, s, () -> Shipments.get(sh.id()) == null, 60);
            int ironB = stock(level, b, st -> st.is(Items.IRON_INGOT));
            int sink = s.kind.crew * 2;                                             // her company's wages at the other port
            int coins1 = Ledger.coins(a) + Ledger.coins(b);
            Kit.log("hb28 landed: iron at the other port " + ironB0 + " -> " + ironB + "; coin " + coins0 + " -> " + coins1 + " (wages " + sink + "); log " + s.log);
            helper.assertTrue(Shipments.get(sh.id()) == null && ironB - ironB0 == 128, "delivered whole: " + (ironB - ironB0));
            helper.assertTrue(chestCount(box, Items.IRON_INGOT) + (ironB - ironB0) + itemsAboard(s, Items.IRON_INGOT) == 128, "no iron made or lost");
            helper.assertTrue(coins1 == coins0 - sink, "every coin accounted for: " + coins1 + " vs " + (coins0 - sink));
            done();
            helper.succeed();
        });
    }

    /**
     * Short at loading, in the books (her port asleep): part of a kept load gone from the stores meanwhile, she takes on what is
     * left (logged) and the buyer pays for what came; a load all gone is struck off and settled lost, nothing delivered of it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "hb29_short")
    public static void hb29_short(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15740000, x2 = 15740400;
        fresh(helper, DAY + 2000);
        UUID a = harbourTown(helper, x, 12, Port.Tier.QUAY);
        UUID b = harbourTown(helper, x2, 12, Port.Tier.QUAY);
        helper.runAtTickTime(10, () -> {
            com.jrpetty.mcassistant.entity.Wagons.registerCarrier();
            Ships.Ship s = Ships.mooredForTests(level, a, ShipClass.BRIG, 0);
            helper.assertTrue(s != null, "a brig");
            s.insured = false;
            int y = Kit.surface(level, x - 20, Z).getY();
            Container box = chestAt(level, new BlockPos(x - 16, y, Z - 12), new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.IRON_INGOT, 64),
                new ItemStack(Items.GOLD_INGOT, 32));
            Ledger.addCoins(b, 300);
            int ironB0 = stock(level, b, st -> st.is(Items.IRON_INGOT)), goldB0 = stock(level, b, st -> st.is(Items.GOLD_INGOT));
            Shipments.Shipment iron = Shipments.dispatch(level, a, b, "deal/iron", List.of(new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.IRON_INGOT, 64)), 20);
            Shipments.Shipment gold = Shipments.dispatch(level, a, b, "deal/gold", List.of(new ItemStack(Items.GOLD_INGOT, 32)), 10);
            helper.assertTrue(iron != null && gold != null && Shipments.reserved(iron.id()) && Shipments.reserved(gold.id()), "both kept for her");
            // Meanwhile a hundred of the iron and all the gold go out of the chest by another hand.
            ItemStack gone1 = box.removeItem(0, 64), gone2 = box.removeItem(1, 36), gone3 = box.removeItem(2, 32);
            box.setChanged();
            int aside = gone1.getCount() + gone2.getCount();
            int coinsA = Ledger.coins(a), coinsB = Ledger.coins(b);
            com.jrpetty.mcassistant.entity.Voyages.FORCE_BOOKS = true;
            for (int i = 0; i < 4 && !s.calling; i++) Ships.tickForTests(level);
            sailBooks(level, s, () -> s.cargo.stream().allMatch(l -> l.stage == Ships.Lot.ABOARD) || !a.equals(s.port), 4);
            int aboard = itemsAboard(s, Items.IRON_INGOT);
            Kit.log("hb29 loaded in the books: iron aboard " + aboard + ", gold aboard " + itemsAboard(s, Items.GOLD_INGOT) + "; gold shipment "
                + (Shipments.get(gold.id()) == null ? "settled" : "open") + "; log " + s.log);
            helper.assertTrue(aboard == 28 && chestCount(box, Items.IRON_INGOT) == 0, "what was left of the iron taken on: " + aboard);
            helper.assertTrue(itemsAboard(s, Items.GOLD_INGOT) == 0 && Shipments.get(gold.id()) == null, "the gold struck off and settled");
            helper.assertTrue(s.log.stream().anyMatch(l -> l.contains("of the 64")) && s.log.stream().anyMatch(l -> l.contains("struck off")), "the books say so: " + s.log);
            sailBooks(level, s, () -> Shipments.get(iron.id()) == null, 60);
            int ironB = stock(level, b, st -> st.is(Items.IRON_INGOT)) - ironB0, goldB = stock(level, b, st -> st.is(Items.GOLD_INGOT)) - goldB0;
            int paid = Ledger.coins(a) - coinsA;
            Kit.log("hb29 landed: iron " + ironB + ", gold " + goldB + "; the sender paid " + paid + " (the buyer " + coinsB + " -> " + Ledger.coins(b) + ")");
            helper.assertTrue(ironB == 28 && goldB == 0, "28 iron delivered, no gold: " + ironB + ", " + goldB);
            helper.assertTrue(ironB + aside + chestCount(box, Items.IRON_INGOT) == 128 && gone3.getCount() == 32, "no iron made or lost");
            int due = (int) Math.round(20 * 28 / 128.0);
            helper.assertTrue(told(b, "came in from " + Villages.name(a) + ", paid " + due + " coin"), "the buyer paid for what came, " + due + " coin: " + history(b));
            helper.assertTrue(Ledger.coins(a) + Ledger.coins(b) == coinsA + coinsB - s.kind.crew * 2, "every coin accounted for: "
                + (Ledger.coins(a) + Ledger.coins(b)) + " vs " + (coinsA + coinsB - s.kind.crew * 2));
            done();
            helper.succeed();
        });
    }
}
