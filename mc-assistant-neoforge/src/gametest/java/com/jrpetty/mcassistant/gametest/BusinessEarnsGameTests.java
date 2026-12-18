package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.BizReckon;
import com.jrpetty.mcassistant.entity.Business;
import com.jrpetty.mcassistant.entity.BusinessBooks;
import com.jrpetty.mcassistant.entity.Businesses;
import com.jrpetty.mcassistant.entity.CoinCensus;
import com.jrpetty.mcassistant.entity.EconomyEra;
import com.jrpetty.mcassistant.entity.Hospitality;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.PlayerFinance;
import com.jrpetty.mcassistant.entity.PlayerShops;
import com.jrpetty.mcassistant.entity.Stockroom;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [biz7] How a business earns (BizMath, BizReckon): a town with a café, a shop and a tavern trades for nine days through
 * the game's own ways (counter sales by folk, a player's purchase booked in their books, a visitor's, the shop buying the
 * café's bread when its shelf is short, wages, rent, the toll); then each one's books carry the How it earns page, and its
 * numbers add up to the books: the takings by ware and by who paid come to the week's takings to the penny, each ware's
 * buyers to its takings, the fees to its costs, the hands' pay to its wages; break-even is its fixed costs over its share
 * kept; the café in profit says what carries it, the tavern at a loss says by how much a day; the town's list has a line
 * for each; and a town with no coin gets a note, not numbers. The screens' payloads and pages are written to biz-shots.
 *
 * <p>On its own ground (x 2531000 to 2535000, z 71000).
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class BusinessEarnsGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 71000;

    private static List<VillageFolkEntity> town(GameTestHelper helper, ServerLevel level, int x, int n) {
        Kit.reset(level);
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x - 3 + (i % 4) * 2, Z - 2 + (i / 4) * 2), 0.0F);
            helper.assertTrue(f != null, "folk " + i + " raised");
            f.ensurePersona();
            f.setJob(i == 0 ? StationTask.COOK : i == 1 ? StationTask.SHOP : i == 2 ? StationTask.COOK : StationTask.FARM);
            f.earn(i == 0 ? 60 : 50);
            folk.add(f);
        }
        return folk;
    }

    private static void stores(ServerLevel level, UUID village, int x, ItemStack... goods) {
        BlockPos at = Kit.surface(level, x + 6, Z + 6);
        level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        ZoneChests.mark(level, at);
        Container c = (Container) level.getBlockEntity(at);
        for (int i = 0; i < goods.length && i < c.getContainerSize(); i++) c.setItem(i, goods[i].copy());
        c.setChanged();
        Villages.forgetStores(village);
    }

    private static ItemStack[] lots(Item it, int stacks) {
        ItemStack[] out = new ItemStack[stacks];
        for (int i = 0; i < stacks; i++) out[i] = new ItemStack(it, it.getDefaultMaxStackSize());
        return out;
    }

    private static ItemStack[] join(ItemStack[]... parts) {
        List<ItemStack> all = new ArrayList<>();
        for (ItemStack[] p : parts) all.addAll(List.of(p));
        return all.toArray(new ItemStack[0]);
    }

    /** A counter's sale, as the counters make it: the buyer's coin into the treasury, then the books (Stockroom.sold). */
    private static void counterSale(ServerLevel level, UUID village, VillageFolkEntity buyer, Stockroom.Seller seller, ItemStack what, int coins) {
        if (buyer.spend(coins)) {
            Ledger.addCoins(village, coins);
            Stockroom.sold(level, village, seller, what, what.getCount(), coins);
        }
    }

    /** A player's purchase at a counter, as the counters make it: their coin taken and booked in their books, then the sale. */
    private static void playerSale(ServerLevel level, UUID village, ServerPlayer p, Stockroom.Seller seller, ItemStack what, int coins) {
        p.getInventory().clearOrCountMatchingItems(s -> s.is(McAssistantMod.VILLAGE_COIN.get()), coins, p.inventoryMenu.getCraftSlots());
        CoinCensus.playerIn(village, coins, p, PlayerFinance.Cat.PURCHASES, "at the counter");
        Ledger.addCoins(village, coins);
        Stockroom.sold(level, village, seller, what, what.getCount(), coins);
    }

    private static long sum(ListTag list, String key) {
        long n = 0;
        for (Tag t : list) n += ((CompoundTag) t).getLong(key);
        return n;
    }

    private static long payer(CompoundTag earn, Business.Payer who) {
        for (Tag t : earn.getList("from", Tag.TAG_COMPOUND)) if (((CompoundTag) t).getInt("k") == who.ordinal()) return ((CompoundTag) t).getLong("v");
        return 0;
    }

    // ============================================================ be01 the page adds up to the books

    @GameTest(template = EMPTY, timeoutTicks = 900, batch = "be01_how_it_earns")
    public static void be01_how_it_earns_adds_up(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 2531000;
        long day0 = 6;
        level.setDayTime(day0 * 24000L + 3000L);
        List<VillageFolkEntity> folk = town(helper, level, x, 9);
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        stores(level, id, x, join(lots(Items.WHEAT, 6), lots(Items.COOKIE, 2), lots(Items.TORCH, 2), lots(Items.COAL, 1)));
        Ledger.addCoins(id, 800);
        Villages.builtAtForTests(id, "cafe", Kit.surface(level, x + 10, Z));
        Villages.builtAtForTests(id, "shop", Kit.surface(level, x + 10, Z + 12));
        Villages.builtAtForTests(id, "tavern", Kit.surface(level, x - 30, Z + 30));
        Businesses.ensure(level, id);
        Hospitality.appointForTests(level, v, folk.get(2), Hospitality.Role.BARKEEP);
        Business cafe = Businesses.of(id, "cafe"), shop = Businesses.of(id, "shop"), tavern = Businesses.of(id, "tavern");
        helper.assertTrue(cafe != null && shop != null && tavern != null, "three businesses");
        Businesses.spareAllForTests(true);
        Businesses.storesPriceForTests(new ItemStack(Items.WHEAT), 0.05);
        @SuppressWarnings("removal")
        ServerPlayer you = helper.makeMockServerPlayerInLevel();
        you.getInventory().clearContent();
        you.getInventory().setItem(0, new ItemStack(McAssistantMod.VILLAGE_COIN.get(), 64));
        Map<String, ItemStack> samples = Map.of("minecraft:wheat", new ItemStack(Items.WHEAT), "minecraft:bread", new ItemStack(Items.BREAD));
        long playerTook = 0;
        for (int d = 0; d < 9; d++) {
            level.setDayTime((day0 + d) * 24000L + 3000L);
            Businesses.morningForTests(level, v);
            Market.payWages(level, v);
            for (int k = 0; k < 10; k++) Businesses.madeForTests(level, id, cafe, Map.of("minecraft:wheat", 3L), Map.of("minecraft:bread", 1L), samples);
            for (int k = 3; k < 9; k++) counterSale(level, id, folk.get(k), Stockroom.Seller.CAFE, new ItemStack(Items.BREAD), 2);
            long before = cafe.today(Businesses.todayForTests(level)).revenue;
            playerSale(level, id, you, Stockroom.Seller.CAFE, new ItemStack(Items.BREAD), 2);       // a player's loaf
            if (d >= 2) playerTook += cafe.today(Businesses.todayForTests(level)).revenue - before;   // the last seven days: the page's week
            counterSale(level, id, folk.get(4), Stockroom.Seller.CAFE, new ItemStack(Items.BREAD), 2);   // a folk's after it, the same tick
            Businesses.payerHint(level, id, Business.Payer.VISITOR, 200);                           // a visitor's, as Tourists books it
            counterSale(level, id, folk.get(5), Stockroom.Seller.CAFE, new ItemStack(Items.BREAD), 2);
            if (d % 2 == 0) counterSale(level, id, folk.get(6), Stockroom.Seller.SHOP, new ItemStack(Items.BREAD), 3);   // the shop has none: the café's
            counterSale(level, id, folk.get(7), Stockroom.Seller.SHOP, new ItemStack(Items.TORCH, 4), 1);
            if (d % 3 == 0) counterSale(level, id, folk.get(8), Stockroom.Seller.TAVERN, new ItemStack(Items.COOKIE), 1);
        }
        long today = Businesses.todayForTests(level);
        Path out = shots();
        StringBuilder log = new StringBuilder();
        for (Business b : List.of(cafe, shop, tavern)) {
            CompoundTag books = BusinessBooks.books(level, id, b, null);
            CompoundTag earn = books.getCompound("earn");
            Business.Day w = b.last(today, 7);
            helper.assertTrue(!earn.isEmpty() && !earn.contains("note"), b.name + " has its How it earns page");
            helper.assertTrue(earn.getLongArray("wk")[0] == w.revenue && books.getCompound("week").getLong("revenue") == w.revenue, b.name + ": the week's takings");
            helper.assertTrue(sum(earn.getList("from", Tag.TAG_COMPOUND), "v") == w.revenue,
                b.name + ": takings by who paid come to its takings, to the penny: " + earn.getList("from", Tag.TAG_COMPOUND) + " vs " + w.revenue);
            helper.assertTrue(sum(earn.getList("top", Tag.TAG_COMPOUND), "rev") == w.revenue, b.name + ": takings by ware come to its takings");
            helper.assertTrue(sum(earn.getList("top", Tag.TAG_COMPOUND), "gross") == w.revenue - w.cogs, b.name + ": the margin by ware comes to its margin");
            for (Tag t : earn.getList("wares", Tag.TAG_COMPOUND)) {
                CompoundTag r = (CompoundTag) t;
                long by = 0;
                for (long n : r.getLongArray("by")) by += n;
                helper.assertTrue(by == r.getLong("rev"), b.name + ": " + r.getString("n") + "'s buyers come to its takings: " + by + " vs " + r.getLong("rev"));
            }
            helper.assertTrue(sum(earn.getList("fees", Tag.TAG_COMPOUND), "v") == w.rent + w.other + w.taxes + w.losses + w.interest, b.name + ": the fees come to its costs");
            helper.assertTrue(sum(earn.getList("hands", Tag.TAG_COMPOUND), "pay") == w.wages, b.name + ": the hands' pay comes to its wages");
            CompoundTag be = earn.getCompound("be");
            if (be.getLong("need") > 0) helper.assertTrue(be.getLong("need") == Math.round(be.getLong("fixed") / be.getDouble("cm")), b.name + ": break-even is fixed costs over the share kept");
            helper.assertTrue(!earn.getList("v", Tag.TAG_STRING).isEmpty(), b.name + " has its verdicts");
            log.append(b.name).append(": took ").append(w.revenue).append(", net ").append(w.net()).append(", verdicts ").append(earn.getList("v", Tag.TAG_STRING)).append("; ");
            dump(out, b.id.replace(':', '_'), b.name, books);
        }
        Kit.log("be01 " + log);
        // who paid the café: the folk, the player (exactly what the player paid), a visitor, and the shop for its bread
        CompoundTag ce = BusinessBooks.books(level, id, cafe, null).getCompound("earn");
        helper.assertTrue(payer(ce, Business.Payer.PLAYER) == playerTook && playerTook == 7 * 200, "the player's loaves, and nothing else: " + payer(ce, Business.Payer.PLAYER)
            + " of " + playerTook);
        helper.assertTrue(payer(ce, Business.Payer.VISITOR) == 7 * 200, "the visitors' loaves: " + payer(ce, Business.Payer.VISITOR));
        helper.assertTrue(payer(ce, Business.Payer.FIRM) > 0, "the shop bought the café's bread: " + ce.getList("from", Tag.TAG_COMPOUND));
        helper.assertTrue(payer(ce, Business.Payer.FOLK) > payer(ce, Business.Payer.PLAYER), "folk the most");
        // the café in profit says what carries it; the tavern at a loss by how much a day
        Business.Day cw = cafe.last(today, 7), tw = tavern.last(today, 7);
        String cv = ce.getList("v", Tag.TAG_STRING).toString();
        helper.assertTrue(cw.net() > 0 && cv.toLowerCase().contains("bread"), "the café's profit, and its bread: " + cw.net() + " " + cv);
        CompoundTag te = BusinessBooks.books(level, id, tavern, null).getCompound("earn");
        String tv = te.getList("v", Tag.TAG_STRING).getString(0);
        helper.assertTrue(tw.net() < 0 && tv.contains(Businesses.pence(-tw.net() / 7)), "the tavern's loss a day: " + tw.net() + " " + tv);
        helper.assertTrue(te.getCompound("be").getDouble("safety") <= 0 || te.getCompound("be").getLong("need") < 0, "the tavern under break-even");
        // the town's list: each one's wares, margin, trend and why
        CompoundTag list = BusinessBooks.list(level, id);
        for (Tag t : list.getList("rows", Tag.TAG_COMPOUND)) {
            CompoundTag r = (CompoundTag) t;
            if (r.getString("id").equals("cafe")) {
                helper.assertTrue(r.getString("wares").contains("Bread") && r.getInt("margin") > 0 && !r.getString("line").isEmpty(), "the café's line: " + r);
            }
        }
        list.putBoolean("list", true);
        dumpJson(out, "list", list);
        // who paid and what each cost was for, kept through a save
        Business back = Business.loadForTests(cafe.saveForTests());
        Business.Day bw = back.last(today, 7);
        boolean same = bw.revenue == cw.revenue && bw.spent.equals(cw.spent);
        for (int i = 0; i < cw.from.length; i++) same &= bw.from[i] == cw.from[i];
        helper.assertTrue(same, "who paid and what for, through a save");
        // the shop's books as an owner's text, too
        try { Files.writeString(out.resolve("cafe.words.txt"), BusinessBooks.words(level, id, cafe), StandardCharsets.UTF_8); } catch (Exception ignored) { }
        helper.succeed();
    }

    // ============================================================ be02 a town with no coin

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "be02_no_coin")
    public static void be02_no_coin_no_numbers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 2533000;
        level.setDayTime(6 * 24000L + 3000L);
        List<VillageFolkEntity> folk = town(helper, level, x, 4);
        UUID id = folk.get(0).ownerId();
        Villages.builtAtForTests(id, "cafe", Kit.surface(level, x + 10, Z));
        Businesses.ensure(level, id);
        Business cafe = Businesses.of(id, "cafe");
        helper.assertTrue(cafe != null, "a café");
        Kit.era(id, EconomyEra.Stage.COMMONS, null);
        CompoundTag earn = BusinessBooks.books(level, id, cafe, null).getCompound("earn");
        Kit.log("be02 " + earn);
        helper.assertTrue(earn.contains("note") && earn.getString("note").contains("No coin") && !earn.contains("wk"), "the commons: a note, no numbers");
        Kit.era(id, EconomyEra.Stage.COIN, EconomyEra.Route.COLLECTIVE);
        earn = BusinessBooks.books(level, id, cafe, null).getCompound("earn");
        helper.assertTrue(earn.getString("note").contains("in common"), "the collective: a note: " + earn);
        dump(shots(), "collective_cafe", cafe.name, BusinessBooks.books(level, id, cafe, null));
        helper.succeed();
    }

    // ============================================================ be03 a player's shop

    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "be03_player_shop")
    public static void be03_player_shop_page(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 2535000;
        PlayerShops.resetForTests();
        List<VillageFolkEntity> folk = town(helper, level, x, 8);
        level.setDayTime(6 * 24000L + 1000L);
        helper.runAtTickTime(10, () -> {
            UUID village = folk.get(0).ownerId();
            BlockPos heart = Kit.surface(level, x, Z);
            room(level, heart);
            BlockPos counter = heart.offset(8, 0, 0), chestAt = heart.offset(10, 0, 2);
            level.setBlockAndUpdate(chestAt, Blocks.CHEST.defaultBlockState());
            Container shelf = (Container) level.getBlockEntity(chestAt);
            shelf.setItem(0, new ItemStack(Items.BREAD, 20));
            shelf.setItem(1, new ItemStack(Items.TORCH, 32));
            shelf.setItem(2, new ItemStack(Items.STONE_HOE, 2));
            shelf.setItem(3, new ItemStack(Items.WHITE_CANDLE, 6));
            level.setBlockAndUpdate(counter, McAssistantMod.SHOP_COUNTER.get().defaultBlockState().setValue(com.jrpetty.mcassistant.block.ShopCounterBlock.FACING, Direction.WEST));
            @SuppressWarnings("removal")
            ServerPlayer p = helper.makeMockServerPlayerInLevel();
            p.moveTo(counter.getX() - 1.5, counter.getY(), counter.getZ() + 0.5);
            PlayerShops.Shop s = PlayerShops.registerForTests(level, counter, p, "general");
            helper.assertTrue(s != null, "the player's shop");
            folk.get(1).setJob(StationTask.NONE);
            String hired = com.jrpetty.mcassistant.entity.ShopKeepers.hireForTests(level, s, folk.get(1));
            Kit.log("be03 keeper: " + hired + " -> " + s.keeperName);
            // eight days of its counter, booked as the shop books each sale (PlayerShops.booked: Businesses.shopSold): the
            // town's folk buying bread, torches and candles out of their purses into its till, a player a hoe; its keeper's wage
            for (int d = 0; d < 8; d++) {
                level.setDayTime((6 + d) * 24000L + 3000L);
                for (int k = 2; k < 8; k++) {
                    VillageFolkEntity f = folk.get(k);
                    if (!f.spend(2)) continue;
                    s.till += 2;
                    Businesses.shopSold(level, s, new ItemStack(Items.BREAD), 1, 2, 0, f.displayNameCap(), false);
                }
                if (folk.get(3).spend(3)) { s.till += 3; Businesses.shopSold(level, s, new ItemStack(Items.TORCH, 4), 4, 3, 0, folk.get(3).displayNameCap(), false); }
                if (d % 2 == 0 && folk.get(4).spend(2)) { s.till += 2; Businesses.shopSold(level, s, new ItemStack(Items.WHITE_CANDLE), 1, 2, 0, folk.get(4).displayNameCap(), false); }
                if (d % 3 == 0) { s.till += 6; Businesses.shopSold(level, s, new ItemStack(Items.STONE_HOE), 1, 6, 0, "Wren", true); }
                if (s.keeper != null && s.till >= 2) { s.till -= 2; Businesses.shopCost(level, s, "wage", 2); }
            }
            Business book = Businesses.shopBook(level, s);
            CompoundTag books = BusinessBooks.books(level, village, book, null);
            CompoundTag earn = books.getCompound("earn");
            Business.Day w = book.last(Businesses.todayForTests(level), 7);
            Kit.log("be03 " + book.name + ": took " + w.revenue + ", net " + w.net() + ", " + earn.getList("v", Tag.TAG_STRING));
            helper.assertTrue(w.revenue > 0 && sum(earn.getList("from", Tag.TAG_COMPOUND), "v") == w.revenue && sum(earn.getList("top", Tag.TAG_COMPOUND), "rev") == w.revenue,
                "the player's shop's page adds up: " + w.revenue + " " + earn.getList("from", Tag.TAG_COMPOUND));
            helper.assertTrue(payer(earn, Business.Payer.PLAYER) > 0 && payer(earn, Business.Payer.FOLK) > payer(earn, Business.Payer.PLAYER), "folk and a player bought there");
            helper.assertTrue(earn.getList("wares", Tag.TAG_COMPOUND).size() >= 4, "what it sells, and what stands on its shelves: " + earn.getList("wares", Tag.TAG_COMPOUND).size());
            helper.assertTrue(sum(earn.getList("hands", Tag.TAG_COMPOUND), "pay") == w.wages, "its keeper's pay");
            dump(shots(), "player_shop", book.name, books);
            helper.succeed();
        });
    }

    private static void room(ServerLevel level, BlockPos heart) {
        int x0 = heart.getX() + 5, x1 = heart.getX() + 11, z0 = heart.getZ() - 3, z1 = heart.getZ() + 3, y = heart.getY();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                level.setBlock(new BlockPos(x, y - 1, z), Blocks.OAK_PLANKS.defaultBlockState(), 2);
                level.setBlock(new BlockPos(x, y + 3, z), Blocks.OAK_PLANKS.defaultBlockState(), 2);
                boolean wall = x == x0 || x == x1 || z == z0 || z == z1;
                for (int h = 0; h < 3; h++) level.setBlock(new BlockPos(x, y + h, z), wall ? Blocks.OAK_PLANKS.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
            }
        }
        BlockPos door = new BlockPos(x0, y, heart.getZ());
        level.setBlock(door, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 2);
        level.setBlock(door.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
    }

    // ------------------------------------------------------------------ the screens' samples

    /** Where the samples go: BIZ_SHOTS, else biz-shots in the run folder. */
    private static Path shots() {
        String env = System.getenv("BIZ_SHOTS");
        Path p = Path.of(env == null || env.isEmpty() ? "biz-shots" : env);
        try { Files.createDirectories(p); } catch (Exception ignored) { }
        return p;
    }

    /** A business's payload (as the screen gets it) and its pages in words. */
    private static void dump(Path dir, String file, String name, CompoundTag books) {
        dumpJson(dir, file, books);
        CompoundTag e = books.getCompound("earn");
        String text = BizReckon.words(name, e) + (e.contains("note") ? "" : "\n" + BizReckon.costWords(e));
        try { Files.writeString(dir.resolve(file + ".txt"), text, StandardCharsets.UTF_8); } catch (Exception ignored) { }
        Kit.log("be dump " + file + ":\n" + text);
    }

    private static void dumpJson(Path dir, String file, CompoundTag t) {
        StringBuilder sb = new StringBuilder();
        json(t, sb);
        try { Files.writeString(dir.resolve(file + ".json"), sb.toString(), StandardCharsets.UTF_8); } catch (Exception ignored) { }
    }

    private static void json(Tag t, StringBuilder sb) {
        if (t instanceof CompoundTag c) {
            sb.append('{');
            boolean first = true;
            for (String k : c.getAllKeys()) {
                if (!first) sb.append(',');
                first = false;
                sb.append(quote(k)).append(':');
                json(c.get(k), sb);
            }
            sb.append('}');
        } else if (t instanceof ListTag l) {
            sb.append('[');
            for (int i = 0; i < l.size(); i++) { if (i > 0) sb.append(','); json(l.get(i), sb); }
            sb.append(']');
        } else if (t instanceof net.minecraft.nbt.LongArrayTag a) {
            sb.append(java.util.Arrays.toString(a.getAsLongArray()));
        } else if (t instanceof net.minecraft.nbt.IntArrayTag a) {
            sb.append(java.util.Arrays.toString(a.getAsIntArray()));
        } else if (t instanceof net.minecraft.nbt.ByteTag b) {
            sb.append(b.getAsByte() != 0);
        } else if (t instanceof NumericTag n) {
            sb.append(n.getAsNumber());
        } else if (t instanceof StringTag s) {
            sb.append(quote(s.getAsString()));
        } else sb.append("null");
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c == '\n') sb.append("\\n");
            else if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
            else sb.append(c);
        }
        return sb.append('"').toString();
    }
}
