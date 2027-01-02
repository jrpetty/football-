package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Worth;
import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The village's money and its market.
 *
 * <ul>
 * <li><b>Coin.</b> A village is founded with a purse of coin in its treasury. From the
 *     Iron Age it mints more from the gold in its stores (fifty coins a bar) whenever the
 *     treasury runs low.</li>
 * <li><b>Wages.</b> Every morning the treasury pays every working folk a wage — more to
 *     an old hand — out of what it holds beyond what it is saving for (a trade's kit, the
 *     drover's pair). Short of coin, everybody gets the same share of its wage. Folk save
 *     what they earn, spend it in town, and once a week pay a tithe back.</li>
 * <li><b>Rent.</b> Straight after the wages, the village's tenants pay their rent into the
 *     treasury, and the households saving for a house of their own put part of their pay by
 *     (Homes.payday).</li>
 * <li><b>Selling.</b> Every morning passing traders buy enough of what the village has
 *     plenty of to meet the day's wages; on market day the traders take its surplus.</li>
 * <li><b>Buying.</b> A village short of wool for its beds buys it on market day.</li>
 * <li><b>Market day.</b> Once a week, a different day for every village, the bell rings
 *     in the morning, prices at the stalls are kinder, and folk spend some of their
 *     savings at the stalls on their break: their favourite treat if the stores have it.</li>
 * <li><b>Prices.</b> Everything has a worth, and its price moves with how much of it the
 *     stores hold: dear when it is scarce, cheap when there is plenty. A sign on each
 *     stall shows what is on its counter and what it costs; another shows what the
 *     village wants to buy.</li>
 * <li><b>Trading.</b> Right-click a stall's counter to buy what is on it, with coin in your
 *     pack; right-click it with goods in your hand to sell them to the village, if it
 *     buys them and has the coin.</li>
 * </ul>
 */
public final class Market {

    private Market() {}

    /** What a new village has in its treasury, at the least. */
    public static final int FOUNDING_PURSE = 32;
    /** What each founder brings to the treasury: four coins a head, a few days' wages for the party. */
    public static final int FOUNDING_PURSE_A_HEAD = 4;

    /**
     * The founders' savings for a party this size. It was thirty-two coins whoever came: enough for a
     * hamlet of eight, and for a charter's seventy a single morning's wages paid short from the first day.
     */
    public static int foundingPurse(int folk) {
        // [econ-1a] Where the town's goods change hands at a price, its founders bring the coin a town needs to trade with:
        // a dozen a head (the homesteads' grants among it), not the four of a town that paid out of nothing.
        if (MarketMaker.enabled()) return Math.max(FOUNDING_PURSE, FOUNDING_PURSE_TRADING * folk);
        return Math.max(FOUNDING_PURSE, FOUNDING_PURSE_A_HEAD * folk);
    }

    /** [econ-1a] What each founder brings where the market is at work. */
    public static final int FOUNDING_PURSE_TRADING = 12;

    /** Open a new village's treasury with its founders' savings (once: an open treasury is left alone). */
    public static void openTreasury(UUID village, int folk) {
        // [eras] A town founded in the commons brings no coin: its first coin is the mint's reserve, let out on Coin Day (TownMint).
        if (!EconomyEra.coin(village) || EconomyEra.how(village).equals("founded")) return;
        if (!Ledger.hasTreasury(village)) {
            int purse = foundingPurse(folk);
            Ledger.addCoins(village, purse);
            CoinCensus.flow(village, CoinCensus.Flow.FOUNDERS, purse);   // [econ-1a] the founders' own coin, brought with them
        }
    }
    /** Coins minted from one gold ingot. [econ7-mint] Fifty: a bar is a fortnight of a hamlet's wages, and the press the
     *  government's (TownMint). Gold's price on the board is the same fifty, so nobody gains by buying gold to strike it. */
    public static final int COINS_PER_GOLD = 50;

    /** One kind of thing the market deals in: what it is called, what it matches, the price the board names for one
     *  (its anchor), how many make a lot, and the village need it answers. */
    public record Good(String name, Predicate<ItemStack> what, double anchor, int bundle, Villages.Task need) {
        /** [market] What one is worth, in coin: the value engine's number for it (Prices.ofGood): the board's price for
         *  what is gathered, and for what is made never under its makings and the work. One number everywhere. */
        public double value() {
            return Prices.ofGood(this);
        }
    }

    private static Good good(String name, Item item, double value, int bundle, Villages.Task need) {
        return new Good(name, s -> s.is(item), value, bundle, need);
    }

    public static final List<Good> GOODS = List.of(
        good("Bread", Items.BREAD, 0.3, 8, Villages.Task.FOOD),
        good("Wheat", Items.WHEAT, 0.1, 16, Villages.Task.FOOD),
        good("Carrots", Items.CARROT, 0.15, 16, Villages.Task.FOOD),
        good("Potatoes", Items.POTATO, 0.15, 16, Villages.Task.FOOD),
        good("Baked potato", Items.BAKED_POTATO, 0.25, 8, Villages.Task.FOOD),
        good("Apples", Items.APPLE, 0.3, 8, Villages.Task.FOOD),
        good("Cookies", Items.COOKIE, 0.2, 8, Villages.Task.FOOD),
        good("Pumpkin pie", Items.PUMPKIN_PIE, 1.0, 2, Villages.Task.FOOD),
        good("Cake", Items.CAKE, 4.0, 1, Villages.Task.NONE),
        // [kitchen] The kitchen's, the cellar's and the healer's (KitchenItems): read lazily, the items being registered after this list is made.
        new Good("Packed lunch", s -> s.is(com.jrpetty.mcassistant.item.KitchenItems.PACKED_LUNCH.get()), 0.8, 2, Villages.Task.NONE),
        new Good("Cheese wheel", s -> s.is(com.jrpetty.mcassistant.item.KitchenItems.CHEESE_WHEEL_ITEM.get()), 4.0, 1, Villages.Task.NONE),
        new Good("Cheese", s -> s.is(com.jrpetty.mcassistant.item.KitchenItems.CHEESE_SLICE.get()), 1.0, 4, Villages.Task.FOOD),
        new Good("Honey cake", s -> s.is(com.jrpetty.mcassistant.item.KitchenItems.HONEY_CAKE.get()), 2.5, 1, Villages.Task.NONE),
        new Good("Mead", s -> s.is(com.jrpetty.mcassistant.item.KitchenItems.MEAD.get()), 1.8, 2, Villages.Task.NONE),
        new Good("Cider", s -> s.is(com.jrpetty.mcassistant.item.KitchenItems.CIDER.get()), 1.5, 2, Villages.Task.NONE),
        new Good("Fish pie", s -> s.is(com.jrpetty.mcassistant.item.KitchenItems.FISH_PIE.get()), 1.2, 4, Villages.Task.FOOD),
        new Good("Herbal tea", s -> s.is(com.jrpetty.mcassistant.item.KitchenItems.HERBAL_TEA.get()), 0.6, 2, Villages.Task.NONE),
        new Good("Bandages", s -> s.is(com.jrpetty.mcassistant.item.KitchenItems.BANDAGE.get()), 0.3, 4, Villages.Task.NONE),
        // [nether] The Nether runners' kit (NetherItems): the smith's gold charm (an ingot and a third of gold), the tailor's satchel.
        new Good("Gold charm", s -> s.is(com.jrpetty.mcassistant.item.NetherItems.GOLD_CHARM.get()), 13.0, 1, Villages.Task.NONE),
        new Good("Runner's satchel", s -> s.is(com.jrpetty.mcassistant.item.NetherItems.RUNNERS_SATCHEL.get()), 6.0, 1, Villages.Task.NONE),
        good("Beetroot", Items.BEETROOT, 0.1, 16, Villages.Task.FOOD),
        good("Melon", Items.MELON_SLICE, 0.1, 16, Villages.Task.FOOD),
        good("Berries", Items.SWEET_BERRIES, 0.1, 16, Villages.Task.FOOD),
        good("Pumpkins", Items.PUMPKIN, 0.4, 4, Villages.Task.NONE),
        good("Eggs", Items.EGG, 0.2, 8, Villages.Task.NONE),
        good("Beef", Items.COOKED_BEEF, 0.6, 4, Villages.Task.FOOD),
        good("Pork", Items.COOKED_PORKCHOP, 0.6, 4, Villages.Task.FOOD),
        good("Mutton", Items.COOKED_MUTTON, 0.5, 4, Villages.Task.FOOD),
        good("Chicken", Items.COOKED_CHICKEN, 0.4, 4, Villages.Task.FOOD),
        good("Cod", Items.COOKED_COD, 0.4, 4, Villages.Task.FOOD),
        good("Salmon", Items.COOKED_SALMON, 0.5, 4, Villages.Task.FOOD),
        good("Raw beef", Items.BEEF, 0.3, 4, Villages.Task.FOOD),
        good("Raw fish", Items.COD, 0.25, 4, Villages.Task.FOOD),
        good("Honey", Items.HONEY_BOTTLE, 1.0, 2, Villages.Task.NONE),
        good("Honeycomb", Items.HONEYCOMB, 0.6, 4, Villages.Task.NONE),
        good("Sugar cane", Items.SUGAR_CANE, 0.15, 16, Villages.Task.NONE),
        new Good("Wool", s -> s.is(ItemTags.WOOL), 0.4, 8, Villages.Task.NONE),
        good("Leather", Items.LEATHER, 0.6, 4, Villages.Task.NONE),
        good("String", Items.STRING, 0.2, 8, Villages.Task.NONE),
        good("Feathers", Items.FEATHER, 0.1, 16, Villages.Task.NONE),
        new Good("Logs", s -> s.is(ItemTags.LOGS), 0.25, 16, Villages.Task.LOGS),
        new Good("Planks", s -> s.is(ItemTags.PLANKS), 0.07, 32, Villages.Task.LOGS),
        good("Cobblestone", Items.COBBLESTONE, 0.04, 64, Villages.Task.STONE),
        good("Stone bricks", Items.STONE_BRICKS, 0.1, 32, Villages.Task.STONE),
        good("Coal", Items.COAL, 0.4, 8, Villages.Task.COAL),
        good("Charcoal", Items.CHARCOAL, 0.35, 8, Villages.Task.COAL),
        good("Raw iron", Items.RAW_IRON, 1.0, 4, Villages.Task.IRON),
        good("Iron", Items.IRON_INGOT, 1.5, 4, Villages.Task.IRON),
        good("Copper", Items.COPPER_INGOT, 0.4, 8, Villages.Task.NONE),
        // [fields] The tools of the fields and the pens (FieldItems): sold at the shop and bought of a player. Matched when
        // asked, not at load: the items are registered after this list is made.
        new Good("Watering can", s -> s.is(com.jrpetty.mcassistant.item.FieldItems.WATERING_CAN.get()), 2.6, 1, Villages.Task.NONE),
        new Good("Seed satchel", s -> s.is(com.jrpetty.mcassistant.item.FieldItems.SEED_SATCHEL.get()), 1.6, 1, Villages.Task.NONE),
        new Good("Copper sickle", s -> s.is(com.jrpetty.mcassistant.item.FieldItems.COPPER_SICKLE.get()), 1.6, 1, Villages.Task.NONE),
        new Good("Nesting box", s -> s.is(com.jrpetty.mcassistant.item.FieldItems.NESTING_BOX_ITEM.get()), 0.6, 1, Villages.Task.NONE),
        new Good("Feed trough", s -> s.is(com.jrpetty.mcassistant.item.FieldItems.FEED_TROUGH_ITEM.get()), 0.5, 1, Villages.Task.NONE),
        new Good("Fish trap", s -> s.is(com.jrpetty.mcassistant.item.FieldItems.FISH_TRAP_ITEM.get()), 0.8, 2, Villages.Task.NONE),
        new Good("Rain barrel", s -> s.is(com.jrpetty.mcassistant.item.FieldItems.RAIN_BARREL_ITEM.get()), 1.1, 1, Villages.Task.NONE),
        new Good("Bee smoker", s -> s.is(com.jrpetty.mcassistant.item.FieldItems.BEE_SMOKER.get()), 2.0, 1, Villages.Task.NONE),
        good("Gold", Items.GOLD_INGOT, COINS_PER_GOLD, 1, Villages.Task.NONE),
        good("Lapis", Items.LAPIS_LAZULI, 0.5, 8, Villages.Task.NONE),
        good("Redstone", Items.REDSTONE, 0.3, 8, Villages.Task.NONE),
        good("Diamond", Items.DIAMOND, 24.0, 1, Villages.Task.DIAMOND),
        good("Emerald", Items.EMERALD, 2.5, 1, Villages.Task.NONE),     // [market] the villagers' rate (BaseWorth)
        good("Obsidian", Items.OBSIDIAN, 3.0, 1, Villages.Task.OBSIDIAN),
        good("Glass", Items.GLASS, 0.2, 8, Villages.Task.NONE),
        good("Arrows", Items.ARROW, 0.1, 16, Villages.Task.NONE),
        good("Torches", Items.TORCH, 0.1, 16, Villages.Task.NONE),
        good("Books", Items.BOOK, 2.0, 1, Villages.Task.NONE),
        good("Glass bottles", Items.GLASS_BOTTLE, 0.15, 8, Villages.Task.NONE),
        good("Cocoa beans", Items.COCOA_BEANS, 0.3, 8, Villages.Task.NONE),
        good("Sugar", Items.SUGAR, 0.1, 16, Villages.Task.NONE),
        // What the trades need and the village can never make for itself (Trades.kit): a player
        // who brings it from the Nether, a swamp or a jungle is paid well for it.
        good("Blaze rod", Items.BLAZE_ROD, 4.0, 1, Villages.Task.NONE),
        good("Blaze powder", Items.BLAZE_POWDER, 2.0, 2, Villages.Task.NONE),
        good("Nether wart", Items.NETHER_WART, 0.5, 8, Villages.Task.NONE),
        good("Soul sand", Items.SOUL_SAND, 0.5, 4, Villages.Task.NONE),
        good("Slime balls", Items.SLIME_BALL, 1.5, 2, Villages.Task.NONE),
        good("Leads", Items.LEAD, 2.0, 1, Villages.Task.NONE),
        good("Flint", Items.FLINT, 0.2, 8, Villages.Task.NONE),
        good("Sand", Items.SAND, 0.05, 32, Villages.Task.NONE),
        good("Bones", Items.BONE, 0.1, 16, Villages.Task.NONE),
        // [workitems] The tools of the mine, the woods and the roads, and thatch (item/WorkItems): sold at the shop, bought of a
        // player. Matched when asked, not at load: the items are registered after this list is made.
        new Good("Pit props", s -> s.is(com.jrpetty.mcassistant.item.WorkItems.PIT_PROP_ITEM.get()), 0.25, 8, Villages.Task.NONE),
        new Good("Rope coil", s -> s.is(com.jrpetty.mcassistant.item.WorkItems.ROPE_COIL.get()), 1.6, 1, Villages.Task.NONE),
        new Good("Ore sack", s -> s.is(com.jrpetty.mcassistant.item.WorkItems.ORE_SACK.get()) && com.jrpetty.mcassistant.item.OreSackItem.count(s) == 0,
            2.5, 1, Villages.Task.NONE),
        new Good("Felling saw", s -> s.is(com.jrpetty.mcassistant.item.WorkItems.FELLING_SAW.get()), 4.0, 1, Villages.Task.NONE),
        new Good("Thatch", s -> s.is(com.jrpetty.mcassistant.item.WorkItems.THATCH_ITEM.get()), 0.18, 16, Villages.Task.NONE),
        new Good("Shipping crate", s -> s.is(com.jrpetty.mcassistant.item.WorkItems.SHIPPING_CRATE_ITEM.get())
            && com.jrpetty.mcassistant.block.ShippingCrateBlock.contents(s).isEmpty(), 1.4, 1, Villages.Task.NONE),
        new Good("Window box", s -> s.is(com.jrpetty.mcassistant.item.WorkItems.WINDOW_BOX_ITEM.get()), 0.6, 1, Villages.Task.NONE),
        // [diver] The diver's: kelp blocks for a player's furnace (two and a half coals' burning each), dried kelp for the
        // larder, clay off the bed, the turtles' scutes, and a turtle helmet.
        good("Dried kelp blocks", Items.DRIED_KELP_BLOCK, 0.9, 4, Villages.Task.NONE),
        good("Dried kelp", Items.DRIED_KELP, 0.08, 16, Villages.Task.FOOD),
        good("Clay", Items.CLAY_BALL, 0.05, 16, Villages.Task.NONE),
        good("Cobbled deepslate", Items.COBBLED_DEEPSLATE, 0.05, 32, Villages.Task.NONE),   // [house34c] dressed into slate
        good("Bricks", Items.BRICKS, 0.3, 16, Villages.Task.NONE),                          // [house34c] blocks of brick
        good("Turtle scutes", Items.TURTLE_SCUTE, 3.0, 1, Villages.Task.NONE),
        good("Turtle helmet", Items.TURTLE_HELMET, 18.0, 1, Villages.Task.NONE),
        // What the crafts make, sold one at a time at the shop and the café.
        good("Iron pickaxe", Items.IRON_PICKAXE, 6.0, 1, Villages.Task.NONE),
        good("Iron sword", Items.IRON_SWORD, 4.0, 1, Villages.Task.NONE),
        good("Iron axe", Items.IRON_AXE, 6.0, 1, Villages.Task.NONE),
        good("Iron shovel", Items.IRON_SHOVEL, 3.0, 1, Villages.Task.NONE),
        good("Iron hoe", Items.IRON_HOE, 4.0, 1, Villages.Task.NONE),
        good("Shears", Items.SHEARS, 4.0, 1, Villages.Task.NONE),
        good("Bow", Items.BOW, 3.0, 1, Villages.Task.NONE),
        good("Bucket", Items.BUCKET, 5.0, 1, Villages.Task.NONE),
        good("Iron helmet", Items.IRON_HELMET, 9.0, 1, Villages.Task.NONE),
        good("Iron chestplate", Items.IRON_CHESTPLATE, 14.0, 1, Villages.Task.NONE),
        good("Iron leggings", Items.IRON_LEGGINGS, 12.0, 1, Villages.Task.NONE),
        good("Iron boots", Items.IRON_BOOTS, 7.0, 1, Villages.Task.NONE),
        new Good("Bed", s -> s.is(ItemTags.BEDS), 4.0, 1, Villages.Task.NONE),
        new Good("Rugs", s -> s.is(ItemTags.WOOL_CARPETS), 0.3, 4, Villages.Task.NONE),
        new Good("Banner", s -> s.is(ItemTags.BANNERS), 2.5, 1, Villages.Task.NONE),
        // [leisure] Home and play (LeisureItems): read lazily, the items being registered after this list is made.
        new Good("Patchwork quilt", s -> s.is(com.jrpetty.mcassistant.item.LeisureItems.QUILT_ITEM.get()), 3.2, 1, Villages.Task.NONE),
        new Good("Lute", s -> s.is(com.jrpetty.mcassistant.item.LeisureItems.LUTE.get()), 2.6, 1, Villages.Task.NONE),
        new Good("Draughts board", s -> s.is(com.jrpetty.mcassistant.item.LeisureItems.DRAUGHTS_BOARD_ITEM.get()), 1.8, 1, Villages.Task.NONE),
        new Good("Kite", s -> s.is(com.jrpetty.mcassistant.item.LeisureItems.KITE.get()), 1.4, 1, Villages.Task.NONE),
        new Good("Leather football", s -> s.is(com.jrpetty.mcassistant.item.LeisureItems.LEATHER_FOOTBALL.get()), 3.0, 1, Villages.Task.NONE),
        new Good("Paper lanterns", com.jrpetty.mcassistant.item.LeisureItems::isLantern, 0.6, 4, Villages.Task.NONE),
        new Good("Slate and chalk", s -> s.is(com.jrpetty.mcassistant.item.LeisureItems.SLATE.get()), 1.0, 1, Villages.Task.NONE),
        // [pets] The cook's pet treats (Pets): sold at the shop, and bought of a player. Matched when asked, not at
        // load: the item is registered after this list is made.
        new Good("Pet treats", s -> s.is(McAssistantMod.PET_TREAT.get()), 0.15, 8, Villages.Task.NONE),
        // [player-civic] The masters' own (CivicItems): read lazily, the items being registered after this list is made.
        new Good("Reinforced pickaxe", s -> s.is(com.jrpetty.mcassistant.item.CivicItems.REINFORCED_PICKAXE.get()), 11.0, 1, Villages.Task.NONE),
        new Good("Brewer's stout", s -> s.is(com.jrpetty.mcassistant.item.CivicItems.BREWERS_STOUT.get()), 1.2, 4, Villages.Task.NONE),
        new Good("Farmhouse pie", s -> s.is(com.jrpetty.mcassistant.item.CivicItems.FARMHOUSE_PIE.get()), 1.2, 4, Villages.Task.NONE),
        // [culture2] The towns' own dishes (Cuisine): one at a time at the café's counter, the tavern's board and off a caravan.
        new Good("Fish stew", s -> s.is(com.jrpetty.mcassistant.item.DishItems.FISH_STEW.get()), 1.5, 1, Villages.Task.NONE),
        new Good("Game pie", s -> s.is(com.jrpetty.mcassistant.item.DishItems.GAME_PIE.get()), 1.3, 1, Villages.Task.NONE),
        new Good("Berry tart", s -> s.is(com.jrpetty.mcassistant.item.DishItems.BERRY_TART.get()), 1.0, 1, Villages.Task.NONE),
        new Good("Harvest loaf", s -> s.is(com.jrpetty.mcassistant.item.DishItems.HARVEST_LOAF.get()), 0.8, 1, Villages.Task.NONE),
        new Good("Miner's hotpot", s -> s.is(com.jrpetty.mcassistant.item.DishItems.HOTPOT.get()), 1.6, 1, Villages.Task.NONE),
        new Good("Spiced mutton", s -> s.is(com.jrpetty.mcassistant.item.DishItems.SPICED_MUTTON.get()), 1.4, 1, Villages.Task.NONE),
        new Good("Cocoa cake", s -> s.is(com.jrpetty.mcassistant.item.DishItems.COCOA_CAKE.get()), 1.0, 1, Villages.Task.NONE),
        new Good("Fen broth", s -> s.is(com.jrpetty.mcassistant.item.DishItems.FEN_BROTH.get()), 1.1, 1, Villages.Task.NONE),
        good("Rabbit stew", Items.RABBIT_STEW, 1.2, 1, Villages.Task.NONE),
        // [itemaudit] The pets' things a household buys at the shop (Pets, Purchases), on the board at their worth.
        new Good("Pet bowls", s -> s.is(McAssistantMod.PET_BOWL_ITEM.get()), 0.8, 1, Villages.Task.NONE),
        new Good("Dog beds", s -> s.is(McAssistantMod.DOG_BED_ITEM.get()), 1.6, 1, Villages.Task.NONE),
        new Good("Cat baskets", s -> s.is(McAssistantMod.CAT_BED_ITEM.get()), 1.2, 1, Villages.Task.NONE),
        new Good("Pet collars", s -> s.is(McAssistantMod.COLLAR.get()), 1.4, 1, Villages.Task.NONE),
        // [fireworks] The fireworks maker's elytra rockets (FireworksMaker), by the eight, dearer the longer they fly.
        new Good("Elytra rockets, flight 1", s -> FireworksMaker.elytra(s, 1), 0.2, 8, Villages.Task.NONE),
        new Good("Elytra rockets, flight 2", s -> FireworksMaker.elytra(s, 2), 0.35, 8, Villages.Task.NONE),
        new Good("Elytra rockets, flight 3", s -> FireworksMaker.elytra(s, 3), 0.5, 8, Villages.Task.NONE));

    /** The café's drinks, each its own good; then the brewer's potions. */
    private static final List<Good> DRINKS_AND_POTIONS = drinksAndPotions();

    private static List<Good> drinksAndPotions() {
        List<Good> out = new ArrayList<>();
        for (Cafe.Drink d : Cafe.DRINKS) {
            out.add(new Good(d.name(), s -> d.id().equals(Cafe.drinkOf(s)), 0.8, 1, Villages.Task.NONE));
        }
        out.add(new Good("Potion", s -> s.is(Items.POTION) && !Cafe.isDrink(s)
            && s.getOrDefault(net.minecraft.core.component.DataComponents.POTION_CONTENTS,
                net.minecraft.world.item.alchemy.PotionContents.EMPTY).hasEffects(), 4.0, 1, Villages.Task.NONE));
        return out;
    }

    /** [market] Every good on the board, the café's drinks and the brewer's potions with them. */
    public static List<Good> boardGoods() {
        List<Good> all = new ArrayList<>(GOODS);
        all.addAll(DRINKS_AND_POTIONS);
        return all;
    }

    /** What the market calls this thing, or null if it does not deal in it. */
    @Nullable
    public static Good goodFor(ItemStack s) {
        if (s.isEmpty() || isCoin(s)) return null;
        for (Good g : GOODS) if (g.what().test(s)) return g;
        for (Good g : DRINKS_AND_POTIONS) if (g.what().test(s)) return g;
        return null;
    }

    public static boolean isCoin(ItemStack s) {
        return s.is(McAssistantMod.VILLAGE_COIN.get());
    }

    // ------------------------------------------------------------------ days

    /** Is this the village's market day? Once a week: Saturday (Calendar). */
    public static boolean marketDay(UUID village, long day) {
        return Calendar.isMarketDay(day)                                 // [featlife] Saturday, by the week (Calendar)
            || Ethos.extraMarket(village, day)                           // [identity] a mercantile town's second market day
            || AdminTools.marketDecreed(village, day)                    // [admin] a market day by decree
            || MarketDays.declared(village, day);                         // [wpc] an extra or weekend market (MarketDays.open)
    }

    /** How many days until the next market day (0: today). */
    public static int daysToMarket(UUID village, long day) {
        for (int d = 0; d < 7; d++) if (marketDay(village, day + d)) return d;
        return 7;
    }

    // ------------------------------------------------------------------ prices

    /** How much of what matches the stores hold. */
    public static int stock(ServerLevel level, UUID village, Predicate<ItemStack> what) {
        int kept = Voyages.reserved(village, what);                          // [harbour5] a deal's load kept for its ship: not the town's to use
        if (TownLod.away(village)) return Math.max(0, TownLod.stock(village, what) - kept);   // [scale] a sleeping town's stores, kept
        return Math.max(0, rawStock(level, village, what) - kept);
    }

    // ---- [lag442] the stores counted once for a stretch of work

    /** What a town's stores hold of everything, counted in one go. */
    private record Tally(UUID town, Map<Item, Integer> n) {}

    /** The count kept while one stretch of work goes on (counting), put right as things go in and out; and how deep in such stretches we are. */
    @Nullable
    private static Tally tally;
    private static int counting;

    /**
     * [lag442] A stretch of work done in one tick that pays for block after block out of the stores, on one count of them: the mine's lift
     * paid for each block it laid by counting every chest in the town once for the thing itself and again for each thing it could be made
     * of, and a city of three hundred stood still for a quarter of a second. What the town's own takings and puttings do meanwhile is put
     * right in the count (tallied); what goes in or out by any other way is seen at the next stretch, and a thing found gone is not paid for.
     */
    static <T> T counting(java.util.function.Supplier<T> work) {
        counting++;
        try {
            return work.get();
        } finally {
            if (--counting <= 0) {
                counting = 0;
                tally = null;
            }
        }
    }

    /** So many of a thing just put into (or taken out of) a town's stores: the count kept put right. */
    static void tallied(UUID village, Item it, int more) {
        Tally t = tally;
        if (t != null && more != 0 && t.town().equals(village)) t.n().merge(it, more, (a, b) -> Math.max(0, a + b));
    }

    /** The count kept was wrong (a thing it had was gone): counted afresh when next asked. */
    static void recount() {
        tally = null;
    }

    private static Map<Item, Integer> tally(ServerLevel level, UUID village) {
        Tally t = tally;
        if (counting > 0 && t != null && t.town().equals(village)) return t.n();
        Map<Item, Integer> n = new java.util.IdentityHashMap<>();
        for (BlockPos p : Villages.storeChests(level, village)) {
            if (!(level.getBlockEntity(p) instanceof net.minecraft.world.Container c)) continue;
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (!s.isEmpty()) n.merge(s.getItem(), s.getCount(), Integer::sum);
            }
        }
        if (counting > 0) tally = new Tally(village, n);
        return n;
    }

    /** [lag442] As stock, for a want that goes by the kind of thing alone: many asked for off one count (counting). */
    static int stockOf(ServerLevel level, UUID village, Predicate<Item> kind) {
        Predicate<ItemStack> what = s -> kind.test(s.getItem());
        if (TownLod.away(village)) return stock(level, village, what);
        int n = WorkStock.own(what);
        for (Map.Entry<Item, Integer> e : tally(level, village).entrySet()) if (kind.test(e.getKey())) n += e.getValue();
        return Math.max(0, n - Voyages.reserved(village, what));
    }

    /** [lag442] As stock, of one thing. */
    static int stockOf(ServerLevel level, UUID village, Item it) {
        Predicate<ItemStack> what = s -> s.is(it);
        if (TownLod.away(village)) return stock(level, village, what);
        return Math.max(0, tally(level, village).getOrDefault(it, 0) + WorkStock.own(what) - Voyages.reserved(village, what));
    }

    /** Tests: a stretch of work on one count of the stores. */
    public static <T> T countingForTests(java.util.function.Supplier<T> work) {
        return counting(work);
    }

    /** Tests: what the count has of a thing. */
    public static int stockOfForTests(ServerLevel level, UUID village, Item it) {
        return stockOf(level, village, it);
    }

    /** [harbour5] What the stores hold of this, all of it (a ship's deal's load kept in them too). */
    static int rawStock(ServerLevel level, UUID village, Predicate<ItemStack> what) {
        if (TownLod.away(village)) return TownLod.stock(village, what);
        int n = WorkStock.own(what);                                    // [shops-homes] a maker at work counts its own chest
        for (BlockPos p : Villages.storeChests(level, village)) {
            if (!(level.getBlockEntity(p) instanceof net.minecraft.world.Container c)) continue;
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (!s.isEmpty() && what.test(s)) n += s.getCount();
            }
        }
        return n;
    }

    /** One of a thing's worth by the stores' count alone: dear when they hold little, cheap when they hold plenty.
     *  [econ-prices] The board's old reading, kept for what has no town to ask; in a town the price is the town's
     *  (PriceIndex, by supply and demand: each(level, village, g)), which heads for this for a thing little wanted. */
    static double each(Good g, int stock) {
        return g.value() * scarcity(g, stock);
    }

    /** The stores' count against four lots of a thing (the usual), as a factor of its worth (Worth.scarcity). */
    public static double scarcity(Good g, int stock) {
        return scarcity(g.bundle(), stock);
    }

    static double scarcity(int bundle, int stock) {
        return Worth.scarcity(bundle, stock);
    }

    /** What the village asks for a lot of this, by the stores' count alone (no town to ask: the tests of the curve). */
    public static int sellPrice(Good g, int stock, boolean marketDay) {
        return Worth.askLot(each(g, stock), g.bundle(), Worth.SELL, marketDay);
    }

    /** What the village pays for a lot of this, by the stores' count alone. Always less than it would ask for it back. */
    public static int buyPrice(Good g, int stock, boolean marketDay) {
        double each = each(g, stock);
        return Worth.bidLot(each, each, g.bundle(), marketDay);
    }

    /** [econ-prices] One of a good on the board, at this town's price today (PriceIndex). */
    public static double each(ServerLevel level, UUID village, Good g) {
        return PriceIndex.each(level, village, g);
    }

    // ------------------------------------------------------------------ [market] the price desk

    /*
     * One asking price, one paying price and one least price, for everybody at every counter (Worth): the town asks its
     * price today (PriceIndex) and the keeper's margin over it (about a tenth: StockKeeper), a little less on market
     * day; it pays four fifths of its price, never more than nine tenths of the cheapest it sells the thing or its
     * makings for (Prices.replacement); and whatever a buyer's discounts, a lot never goes for under nine tenths of the
     * price. Folk and players pay the same; nobody can buy of a town and sell back to it at a profit.
     */

    /** The keeper's margin on this thing today: the stock keeper's (raised when it sells out, lowered when it sits),
     *  within Worth's bounds; food never as dear. */
    public static double margin(UUID village, ItemStack one) {
        double m = StockKeeper.markup(village, Stockroom.key(one.copyWithCount(1)));
        double most = one.get(net.minecraft.core.component.DataComponents.FOOD) != null ? Worth.FOOD_MOST_MARGIN : Worth.MOST_MARGIN;
        return Math.max(Worth.LEAST_MARGIN, Math.min(most, m));
    }

    /** What the town asks for one of this today, to the hundredth: its price, the margin, market day. */
    public static double askEach(ServerLevel level, UUID village, ItemStack one) {
        if (one.isEmpty()) return 0;
        ItemStack single = one.copyWithCount(1);
        return PriceIndex.each(level, village, single) * margin(village, single)
            * (marketDay(village, level.getDayTime() / 24000L) ? Worth.MARKET_DAY_ASK : 1.0)
            * (MarketMaker.live(village) ? MarketMaker.priceLevel(village) : 1.0);   // [econ-1b] at the town's price level, as its market buys and sells
    }

    /** What the town asks for so many of this today, in whole coins (Worth.askLot). */
    public static int askLot(ServerLevel level, UUID village, ItemStack one, int n) {
        if (one.isEmpty()) return 0;
        ItemStack single = one.copyWithCount(1);
        return Worth.askLot(PriceIndex.each(level, village, single), n, margin(village, single),
            marketDay(village, level.getDayTime() / 24000L));
    }

    /** The least the town lets so many of this go for today, every discount taken: always more than it would pay for
     *  them (Worth.leastLot). An enchanted thing at its enchanted price, a master's piece at its mark's. */
    public static int leastLot(ServerLevel level, UUID village, ItemStack one, int n) {
        if (one.isEmpty()) return 0;
        ItemStack single = one.copyWithCount(1);
        double each = PriceIndex.each(level, village, single) * (single.isEnchanted() ? ENCHANTED_ASK : 1) * Craftsmanship.worth(single);
        return Worth.leastLot(each, n);
    }

    /** What the town pays for so many of this today, in whole coins, 0 if they are not worth a coin to it (Worth.bidLot):
     *  four fifths of its price, never more than nine tenths of the cheapest it sells it or its makings for. */
    public static int bidLot(ServerLevel level, UUID village, ItemStack one, int n) {
        if (one.isEmpty() || isCoin(one)) return 0;
        return Math.max(0, (int) Math.floor(bidEach(level, village, one) * Math.max(1, n) + 1e-9));
    }

    /** What the town pays for one of this today, to the hundredth (bidLot before the rounding down; the Prices page). An
     *  enchanted piece at twice its plain price, and not to be had from its makings. */
    public static double bidEach(ServerLevel level, UUID village, ItemStack one) {
        if (one.isEmpty() || isCoin(one)) return 0;
        ItemStack single = one.copyWithCount(1);
        double each = PriceIndex.each(level, village, single);
        double rep = Prices.replacement(level, village, single);
        if (single.isEnchanted()) {
            each *= ENCHANTED_BID;
            rep = each;
        }
        return Worth.bidEach(each, rep, marketDay(village, level.getDayTime() / 24000L));
    }

    /** An enchanted piece: asked at three times its plain price, bought at twice it. */
    static final int ENCHANTED_ASK = 3, ENCHANTED_BID = 2;

    /** [econ-prices] What this town asks for a lot of a good on the board today: its price (PriceIndex) and the margin,
     *  a little off on market day. */
    public static int sellPrice(ServerLevel level, UUID village, Good g, boolean marketDay) {
        ItemStack one = PriceIndex.sampleOfGood(g);
        double m = one.isEmpty() ? Worth.SELL : margin(village, one);
        return Worth.askLot(PriceIndex.each(level, village, g), g.bundle(), m, marketDay);
    }

    /** [econ-prices] As sellPrice, for a lot of this very thing (a ware the board does not name: Budget.goodFor). */
    public static int sellPrice(ServerLevel level, UUID village, Good g, ItemStack one, boolean marketDay) {
        ItemStack single = one.copyWithCount(1);
        return Worth.askLot(PriceIndex.each(level, village, single), g.bundle(), margin(village, single), marketDay);
    }

    /** [econ-prices] What this town pays for a lot of a good today (bidLot, for the good's own thing): the "We buy" sign. */
    public static int buyPrice(ServerLevel level, UUID village, Good g, boolean marketDay) {
        ItemStack one = PriceIndex.sampleOfGood(g);
        if (one.isEmpty()) return Worth.bidLot(PriceIndex.each(level, village, g), -1, g.bundle(), marketDay);
        return Worth.bidLot(PriceIndex.each(level, village, one), Prices.replacement(level, village, one), g.bundle(), marketDay);
    }

    /** What the village would buy, most wanted first: what it is short of, by what it needs now. */
    public static List<Good> wanted(ServerLevel level, UUID village) {
        Set<Villages.Task> short_ = EnumSet.noneOf(Villages.Task.class);
        for (Villages.Need n : Villages.needs(level, village)) short_.add(n.task());
        List<Good> out = new ArrayList<>();
        List<Integer> stock = new ArrayList<>();
        for (Good g : GOODS) {
            if (g.need() == Villages.Task.NONE || !short_.contains(g.need())) continue;
            int have = stock(level, village, g.what());
            if (have >= g.bundle() * 4) continue;
            out.add(g);
            stock.add(have);
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < out.size(); i++) order.add(i);
        order.sort(Comparator.comparingDouble(i -> -PriceIndex.each(level, village, out.get(i)) / out.get(i).value()));   // [econ-prices]
        List<Good> sorted = new ArrayList<>();
        for (int i : order) sorted.add(out.get(i));
        return sorted.size() > 3 ? sorted.subList(0, 3) : sorted;
    }

    /** The lines of a stall's price sign: each lot on its counter and its price. */
    public static String[] sellLines(ServerLevel level, UUID village, List<Item> goods) {
        boolean md = marketDay(village, level.getDayTime() / 24000L);
        if (!EconomyEra.coin(village)) {                                       // [eras] no coin: what is on the counter, to swap or to draw
            String[] swap = { "", "", "", EconomyEra.commons(village) ? "The commons" : md ? "Barter fair!" : "Goods for goods" };
            int k = 0;
            for (Item it : goods) {
                if (it == null || k >= 3) continue;
                Good g = goodFor(new ItemStack(it));
                if (g != null) swap[k++] = g.bundle() + " " + g.name();
            }
            return swap;
        }
        String[] lines = { "", "", "", md ? "Market day!" : "" };
        int k = 0;
        for (Item it : goods) {
            if (it == null || k >= 3) continue;
            ItemStack one = new ItemStack(it);
            Good g = goodFor(one);
            if (g == null) continue;
            int p = Stockroom.asked(level, village, one, sellPrice(level, village, g, one, md), g.bundle());   // [econ-prices] the town's price
            lines[k++] = g.bundle() + " " + g.name() + " " + p + "c";
        }
        return lines;
    }

    /** The lines of a stall's other sign: what the village is buying, and for how much. */
    public static String[] buyLines(ServerLevel level, UUID village) {
        boolean md = marketDay(village, level.getDayTime() / 24000L);
        String[] lines = { "We buy:", "", "", "" };
        if (!EconomyEra.coin(village)) {                                       // [eras] no coin: the stall takes goods in a swap
            return EconomyEra.commons(village) ? new String[]{ "The commons:", "bring what", "you can spare,", "draw what you need" }
                : new String[]{ "No coin here:", "swap goods", "for goods", "at their worth" };
        }
        if (Ledger.coins(village) <= 0) {
            lines[1] = "(no coin";
            lines[2] = "to pay)";
            return lines;
        }
        int k = 1;
        for (Good g : wanted(level, village)) {
            int p = buyPrice(level, village, g, md);                                       // [econ-prices]
            if (p <= 0) continue;                                                          // [market] not worth a coin a lot
            lines[k++] = g.bundle() + " " + g.name() + " " + p + "c";
            if (k > 3) break;
        }
        if (k == 1) lines[1] = "nothing today";
        return lines;
    }

    // ------------------------------------------------------------------ the treasury

    /**
     * [hands102] The world only just opened: its towns are still coming in off the disk, a chest and a hand at a time. The day's
     * business waits for the stores (Villages.storesBack), a couple of minutes at the most; it read a full storehouse as empty.
     */
    private static boolean opening(ServerLevel level, long t) {
        return t < 5000 && level.getServer().getTickCount() < 2400 && !(level.getServer() instanceof net.minecraft.gametest.framework.GameTestServer);
    }

    /** The morning's business, once a day: the treasury opened (a new village's purse),
     *  coin minted from gold, wages paid, and on market day the bell rung. The whole of it now. */
    public static void tick(ServerLevel level, Villages.Village v) {
        begin(level, v);
        while (goOn(level, v)) { }
    }

    /** [dawn445] The same from the town's beat (TownLife), a second apart: begun when it is due, and a part of it done at each beat. */
    static void beat(ServerLevel level, Villages.Village v, boolean due) {
        if (!FolkLod.scaling(level)) {
            if (due) tick(level, v);
            return;
        }
        if (due) begin(level, v);
        if (!morningUnderway(v.id())) return;
        if (opening(level, level.getDayTime() % 24000L) && (level.getServer().getTickCount() < 200 || !Villages.storesBack(level, v))) return;   // (a world closed on it, just opened again)
        long began = System.nanoTime();
        while (goOn(level, v) && System.nanoTime() - began < A_BEAT) { }
    }

    /** Tests: the morning begun if it is due, and so many parts of it done, as at the town's beats. How many were. */
    public static int partsForTests(ServerLevel level, Villages.Village v, int most) {
        begin(level, v);
        int n = 0;
        while (n < most && morningUnderway(v.id())) { n++; if (!goOn(level, v)) break; }
        return n;
    }

    /** What of a tick the morning's business takes before the rest of it waits for the next beat. */
    private static final long A_BEAT = 8_000_000L;

    /** The day begun, if it is due: from its first quarter of an hour. */
    private static void begin(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        if (!Ledger.hasTreasury(id)) openTreasury(id, Villages.headcount(id));
        long time = level.getDayTime();
        long day = time / 24000L, t = time % 24000L;
        // [econ-1c] Held late, whatever the hour, when the day was counted on by the world's time with the clock held (TownClock).
        if ((t < 500 || t > 6000) && !TownClock.lateMorning(level, day, Ledger.paidOn(id))) return;
        if (Ledger.paidOn(id) >= day) return;
        if (opening(level, t) && (level.getServer().getTickCount() < 200 || !Villages.storesBack(level, v))) return;       // [hands102]
        while (goOn(level, v)) { }                       // the day before's, if it was never got through
        Ledger.paid(id, day);
        Ledger.note(id, MORNING, day + ":0");
    }

    /**
     * [dawn445] Where the town is in its morning ("day:part", kept on the books: a world closed half way through its wages pays the rest of
     * them when it is opened again). Fifty things to see to, one after another, and in a town of three hundred all of them on the one tick
     * stopped the server for a second at the start of every day.
     */
    private static final String MORNING = "morning.at";

    /** Is the town still at its morning's business (what waits on its wages and its rents waits for it)? */
    static boolean morningUnderway(UUID village) {
        String at = Ledger.note(village, MORNING);
        return at != null && !at.isEmpty();
    }

    /** The next part of the morning's business done. Whether there is more to do. */
    private static boolean goOn(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        String s = Ledger.note(id, MORNING);
        if (s == null || s.isEmpty()) return false;
        long day;
        int at;
        try {
            int c = s.indexOf(':');
            day = Long.parseLong(s.substring(0, c));
            at = Integer.parseInt(s.substring(c + 1));
        } catch (RuntimeException e) {
            Ledger.forget(id, MORNING);
            return false;
        }
        if (at < 0 || at >= PARTS.size()) {
            Ledger.forget(id, MORNING);
            return false;
        }
        if (at + 1 < PARTS.size()) Ledger.note(id, MORNING, day + ":" + (at + 1));     // before it is done: one that goes wrong is not tried for ever
        else Ledger.forget(id, MORNING);
        Part p = PARTS.get(at);
        long began = System.nanoTime();
        p.what.at(level, v, day);
        long ms = (System.nanoTime() - began) / 1_000_000L;
        if (ms > 40 && FolkLod.scaling(level)) com.mojang.logging.LogUtils.getLogger().info("[MCA-SLOW] {}: the morning's business, {}: {} ms", Villages.name(id), p.name, ms);
        if (CoinCensus.probing()) CoinCensus.probe("the morning, after " + p.name);       // [econ-1a] the drift hunt (tests)
        return at + 1 < PARTS.size();
    }

    private interface Doing { void at(ServerLevel level, Villages.Village v, long day); }

    private record Part(String name, Doing what) {}

    /** The market's own staff at it, on its own account. */
    private static Accounts.Scope market() { return Accounts.as(Accounts.Dept.MARKET, Accounts.Purpose.WORK); }

    /** The morning's business, in the order it is done. [econ-1a] Each on the account of the department it is; the town's works for the rest. */
    private static final List<Part> PARTS = List.of(
        new Part("the land", (level, v, day) -> {
            Homeland.survey(level, v);                       // a village from before: its land, looked over now
            EconomyEra.morning(level, v, day);               // [eras] the town's economy: the commons, barter, coin, capital; its road
        }),
        new Part("Economy.closeTheDay", (level, v, day) -> {
            // [sf] The morning's count of the stores, steadied against one that missed the storehouse (Villages.steadyStock).
            Market.HUNGRY.put(v.id(), Villages.steadyStock(level, v, Villages.Task.FOOD, day) * 2 < Villages.larderForBirth(v.id()));
            Economy.closeTheDay(level, v, day);              // yesterday's output, and what the village is worth
        }),
        new Part("PriceIndex.morning", PriceIndex::morning),           // [econ-prices] the day's prices, by yesterday's supply and demand
        new Part("Annals.record", Annals::record),                     // and the morning written into the town's books
        new Part("Leader.morning", Leader::morning),                   // the leader's books, the plan and the day's pay
        new Part("WarFooting.morning", WarFooting::morning),           // [war-prep] the town on a war footing: the watch, the militia, the defences
        new Part("CityTree.morning", CityTree::morning),               // the day's research points, and the leader's next civic
        new Part("Inventions.morning", Inventions::morning),           // [tech-tree] the scholars' day's learning, and the next invention
        new Part("Identity.morning", Identity::morning),               // [identity] the town's character, government, laws, traits and fame looked at
        new Part("JobWorth.morning", JobWorth::morning),               // [econ-wages] the day's pay scale: what every job is worth
        new Part("LabourMarket.morning", LabourMarket::morning),       // [labour] the labour market: openings, offers, applications, hirings, lay-offs, relief
        new Part("Careers.morning", Careers::morning),                 // [careers] the ranks: the reviews, the posts filled, the teaching, the old retiring
        new Part("HandOfWeek.morning", HandOfWeek::morning),           // [work97] Mondays: whoever put in the best week, named
        new Part("mint", (level, v, day) -> { try (Accounts.Scope mint = Accounts.as(Accounts.Dept.MINT, Accounts.Purpose.WORK)) { mint(level, v); } }),
        new Part("trade", (level, v, day) -> {
            int sold;
            try (Accounts.Scope market = market()) { sold = trade(level, v); }
            Pedlars.morning(level, v, day);                  // [coin96] a town flush with coin: its folk spend a little of it on things from away
            takings(level, v, sold);                         // what the village made yesterday is its revenue
        }),
        new Part("buyWool", (level, v, day) -> { try (Accounts.Scope market = market()) { buyWool(level, v, day); } }),   // the beds, out of half of it at most
        new Part("buyGlass", (level, v, day) -> { try (Accounts.Scope market = market()) { buyGlass(level, v, day); } }),   // [swap486] and the glass for the windows
        new Part("the rows' imports", (level, v, day) -> {   // [house34c] the rows' brick and slate
            if (EconomyEra.coin(v.id())) try (Accounts.Scope works = Accounts.as(Accounts.Dept.WORKS, Accounts.Purpose.WORK)) { TerraceRows.buyForFinishing(level, v, day); }
        }),
        new Part("MarketMaker.morning", MarketMaker::morning),         // [econ-1a] the market's morning: Market Opening Day, store credit, its surplus, the privatisation
        new Part("Businesses.morning", Businesses::morning),           // [business-books] every business's morning: its stock, rent, credit, drawings, orders
        // [econ4] the statistics, the treasury's reserve, the merchants between towns, the cycle
        new Part("EconCycle.morning", (level, v, day) -> { if (EconomyEra.market(v.id())) EconCycle.morning(level, v, day); }),
        // [capital] the bonds the town needs sold: its IOUs funded, its essential wages found; and [eras] wages from the market switch (a
        // collective's rations and points instead: Collective)
        new Part("payWages", (level, v, day) -> {
            if (EconomyEra.capital(v.id())) CapitalBook.beforeWages(level, v, day);
            if (EconomyEra.market(v.id())) payWages(level, v);
        }),
        new Part("Appropriations.morning", Appropriations::morning),   // [services] what the taxes buy: the departments paid, their levels, the week's need
        // [eras] rents, the housing and property markets: the market's (a collective allots its homes)
        new Part("Homes.payday", (level, v, day) -> {
            if (EconomyEra.capital(v.id())) Bank.beforeRent(level, v, day);    // the bank: a saver short of the rent draws it out first (Bank)
            if (EconomyEra.market(v.id())) Homes.payday(level, v, day);        // the rent in, and what the households put by to buy their houses
        }),
        // [econ-housing] the housing market weighed; a house of its own commissioned
        new Part("HousingMarket.payday", (level, v, day) -> { if (EconomyEra.market(v.id())) HousingMarket.payday(level, v, day); }),
        // [orders17] offers on the property market, ground rents, premises' rents
        new Part("PropertyMarket.morning", (level, v, day) -> { if (EconomyEra.market(v.id())) PropertyMarket.morning(level, v, day); }),
        // [wpc] land and house rates, rents, premises, debts, the long absence
        new Part("PropertyDay.morning", (level, v, day) -> {
            if (!EconomyEra.market(v.id())) return;
            PropertyDay.morning(level, v, day);
            if (RestDay.today(v.id(), day)) tithe(level, v, day);
        }),
        new Part("Bank.morning", (level, v, day) -> { if (EconomyEra.capital(v.id())) Bank.morning(level, v, day); }),   // the bank: the day's savings in, and on its seventh day its round (Bank)
        // [capital] the savings club and the loans, the bourse, the land, the bonds' coupons
        new Part("CapitalBook.morning", (level, v, day) -> { if (EconomyEra.capital(v.id())) CapitalBook.morning(level, v, day); }),
        new Part("upkeep", (level, v, day) -> { if (EconomyEra.market(v.id())) upkeep(level, v, day); }),   // [market] the town's upkeep, out of what it holds over a fortnight's wages
        new Part("the news", (level, v, day) -> {
            Villages.checkRank(level, v, day);
            News.morning(level, v, day);
        }),
        new Part("market day", Market::marketDawn)
    );

    /** Market day: the market's glut sold, the bell, and word of it. */
    private static void marketDawn(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (!marketDay(id, day)) return;
        if (EconomyEra.coin(id)) {
            try (Accounts.Scope sell = market()) { sellSurplus(level, v, day); }   // [econ-1a] the market's glut
        } else {
            Barter.traders(level, v, day);           // [eras] no coin: the passing traders deal in kind
        }
        level.playSound(null, v.centre(), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 3.0F, 1.0F);
        for (ServerPlayer p : level.players()) {
            if (p.blockPosition().closerThan(v.centre(), 96)) {
                p.displayClientMessage(Component.literal("Market day in " + Villages.name(id) + "!"), true);
            }
        }
    }

    /**
     * Market day: the travelling traders buy what the village has far more of than it can use —
     * timber, stone and food over a good reserve — for coin into the treasury, which pays the
     * wages. The long game's village sat on 1,081 logs, 1,225 stone and 1,115 food with an empty
     * treasury and full chests. At most three stacks of each a market day. Returns the coin.
     */
    public static int sellSurplus(ServerLevel level, Villages.Village v, long day) {
        if (!EconomyEra.coin(v.id())) return 0;                             // [eras] none of this before coin
        UUID id = v.id();
        int head = Math.max(1, Villages.headcount(id));
        int foodStock = Villages.stock(level, v.centre(), Villages.Task.FOOD, Villages.storesRadius(id));
        int foodKeep = WarStores.foodKeep(id, Math.max(256, 3 * Villages.larderForBirth(id)));   // [war-prep] and a siege's food
        List<String> sold = new ArrayList<>();
        int coins = 0;
        boolean open = MarketMaker.live(id);
        long room = open ? TownMint.room(id) : Long.MAX_VALUE;              // [coin96] flush with coin already: the glut stays in the stores
        for (Good g : GOODS) {
            if (coins >= room) break;
            int keep = switch (g.need()) {
                case LOGS -> g.name().equals("Logs") ? Math.max(256, 8 * head) : -1;
                case STONE -> g.name().equals("Cobblestone") ? Math.max(384, 12 * head) : -1;
                case FOOD -> foodStock > foodKeep ? 128 : -1;
                default -> -1;
            };
            if (keep < 0) continue;
            keep = (int) Math.round(keep * Ethos.keepFactor(id));       // [identity] a self-sufficient town keeps more back
            int have = stock(level, id, g.what());
            have -= TradeDeals.spokenFor(id, g);           // [econ-trade] what a partner is promised goes to the partner, not off the map
            int n = Math.min(192, have - keep);
            if (g.need() == Villages.Task.FOOD) n = Math.min(n, foodStock - foodKeep);
            if (n < 32) continue;
            int paid = (int) Math.floor(n * abroad(level, id, g, open) * 0.5 * CityTree.takingsPercent(id) / 100.0   // the Market Charter
                * Fame.traderPremium(id, g)                           // [identity] a quarter more for what the town is famous for
                * (MarketMaker.live(id) ? MarketMaker.priceLevel(id) : 1.0));   // [econ-1a] at the town's price level, as its market buys
            if (paid < 1 || !TownWork.take(level, v, g.what(), n)) continue;
            if (g.need() == Villages.Task.FOOD) foodStock -= n;
            coins += paid;
            sold.add(n + " " + g.name().toLowerCase());
        }
        if (coins <= 0) return 0;
        if (MarketMaker.live(id)) MarketMaker.exported(id, coins);   // [econ-1a] the market's glut, its exports: its coin
        else Ledger.addCoins(id, coins);
        CoinCensus.flow(id, CoinCensus.Flow.EXPORT, coins);            // [business-books] coin into the town from the traders
        Economy.sold(id, coins);
        Villages.tell(id, day, "Traders came for market day and bought " + String.join(", ", sold) + " for " + coins + " coin");
        return coins;
    }

    /**
     * [coin96] What a trader from away gives for one of a good, before its cut: this town's price for it, but never more than it
     * is worth anywhere else. They paid Foxford's own prices, five times the usual by its sixty-eighth day, and the dearer it got
     * the more coin they left there. A dear town sells little abroad: that is what brings its prices down.
     */
    static double abroad(ServerLevel level, UUID village, Good g, boolean open) {
        double here = PriceIndex.each(level, village, g);
        return open ? Math.min(here, g.value()) : here;
    }

    /** [coin96] What the town keeps back of a good for itself before any of it goes to the traders, over {@code plenty}. */
    static int keptBack(ServerLevel level, UUID id, Good g, int plenty, int head) {
        int keep = plenty;
        // Its own building comes first: as on market day. (They carried off 512 cobblestone and two hundred stone bricks every
        // morning from a town whose masons were waiting on stone.)
        if (g.need() == Villages.Task.STONE) keep = Math.max(keep, 12 * head);
        else if (g.need() == Villages.Task.LOGS) keep = Math.max(keep, 8 * head);
        for (MineDemand.Ore o : MineDemand.Ore.values()) {
            String n = g.name().toLowerCase(java.util.Locale.ROOT);
            if (!n.equals(o.word) && !n.equals("raw " + o.word) && !(o == MineDemand.Ore.COAL && n.equals("charcoal"))) continue;
            MineDemand.Want w = MineDemand.wants(level, id).get(o);
            if (w != null) keep = Math.max(keep, w.need());                  // what its own smiths and trades want of it
        }
        return keep;
    }

    // ------------------------------------------------------------------ [market] the upkeep

    /** The days of wages the treasury holds before its upkeep bites, and the share of what it holds over that a day. */
    public static final int UPKEEP_OVER_DAYS = 14, UPKEEP_ONE_IN = 20;
    /** What the upkeep took on its last morning: {day, coin}, by the village. */
    private static final java.util.Map<UUID, long[]> UPKEEP = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The town's upkeep: its roads, lamps and wells, the tools it wears out, the guilds' and the road-wardens' dues
     * (coin that goes out of the town for good). A twentieth a day of what the treasury holds over a fortnight's wages and
     * what it is saving for; nothing from a treasury under that. The sink that keeps a busy town from hoarding coin the
     * world paid it for its work (takings, the traders), so its coin holds its value: a treasury settles at a few weeks'
     * wages, and what is over goes round as pay. Returns the coin.
     */
    public static int upkeep(ServerLevel level, Villages.Village v, long day) {
        if (!EconomyEra.market(v.id())) return 0;                             // [eras] none of this before the market
        UUID id = v.id();
        // [econ-1a] Retired where the market is open: coin no longer comes out of nothing (takings), so none need go out of
        // the town for nothing either; a fat treasury is the council's to spend or to cut taxes with. [soak6] Retired with the
        // takings wherever the market is at work at all (the tests' plain towns keep the old books).
        if (MarketMaker.enabled()) return 0;
        int keep = UPKEEP_OVER_DAYS * Math.max(1, wageBill(id)) + saved(id, level.getGameTime());
        int over = Ledger.coins(id) - keep;
        if (over <= 0) return 0;
        int took = Ledger.takeCoins(id, (over + UPKEEP_ONE_IN - 1) / UPKEEP_ONE_IN);
        CoinCensus.flow(id, CoinCensus.Flow.UPKEEP, took);             // [business-books] coin out of town for good
        if (took > 0) {
            Economy.spent(id, took);
            UPKEEP.put(id, new long[]{ day, took });
        }
        return took;
    }

    /** What the folk of a town hold in their purses, all told. */
    public static int purses(UUID village) {
        int n = 0;
        for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity f) n += f.purse();
        return n;
    }

    /** What the upkeep took on its last morning, and the day: {day, coin}, or null. */
    @Nullable
    public static long[] lastUpkeep(UUID village) {
        long[] u = UPKEEP.get(village);
        return u == null ? null : u.clone();
    }

    /** The coin in a town and where it is: the treasury, the folk's purses, the upkeep's last take (the Prices page). */
    public static String coinLine(UUID village) {
        int purses = purses(village), folk = 0;
        for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity) folk++;
        long[] u = UPKEEP.get(village);
        return "Coin: " + Ledger.coins(village) + " in the treasury, " + purses + " in " + folk + " folk's purses"
            + (u != null ? "; the upkeep took " + u[1] + " on day " + (u[0] + 1) + " (a twentieth of what the treasury held over a fortnight's wages)" : "")
            + ". The town asks a tenth over its prices and pays four fifths of them; nobody buys under nine tenths.";
    }

    /** From the Iron Age: gold from the stores into coin, while the treasury is low. Returns the coin minted. */
    public static int mint(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        // [econ7-mint] A town that keeps its eras strikes at its press, by its minter (TownMint); the rest from the Iron Age.
        if (EconomyEra.tracked(id) || Villages.ageOf(id).ordinal() < Villages.Age.IRON.ordinal()) return 0;
        int want = 12 * Math.max(1, Villages.headcount(id));
        int have = Ledger.coins(id);
        if (have >= want) return 0;
        int bars = (want - have + COINS_PER_GOLD - 1) / COINS_PER_GOLD;   // [econ7-mint] the cap in coin: what the treasury is short of
        int took = 0;
        // [econ-1a] Once the market is open the mint buys its gold of it at the ask (paid out of the treasury), as anybody would.
        try (Accounts.Scope bought = MarketMaker.live(id) ? Accounts.free("the mint's gold, bought below") : Accounts.as(Accounts.Dept.MINT, Accounts.Purpose.WORK)) {
            while (took < bars && TownWork.take(level, v, s -> s.is(Items.GOLD_INGOT), 1)) took++;
        }
        if (took <= 0) return 0;
        Ledger.addCoins(id, took * COINS_PER_GOLD);
        CoinCensus.flow(id, CoinCensus.Flow.MINT, took * COINS_PER_GOLD);   // [business-books]
        MarketMaker.mintBuys(level, id, took);                              // [econ7-mint] the market paid for its gold out of what was struck
        return took * COINS_PER_GOLD;
    }

    /**
     * Passing traders buy a little of what the village makes, every day, while its treasury is
     * low: a lot or two of whatever it has plenty of, at the going price — goods out, coin in.
     * (They used to leave the coin and take nothing: coin out of thin air.) Returns the coin.
     */
    public static int trade(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        if (!EconomyEra.coin(id)) return 0;                                   // [eras] no coin here: the traders deal in kind (Barter.traders)
        int head = Math.max(1, Villages.headcount(id));
        long now = level.getGameTime();
        // Enough to meet today's wages and what it is saving for: a town of sixty paid a hundred
        // and fifty coin a day in wages, and the traders brought in two dozen; the treasury stood
        // empty every morning, and nothing it had to buy (a hive, the drover's pair) was ever bought.
        int need = wageBill(id) + saved(id, now) - Ledger.coins(id);
        if (need <= 0) return 0;
        // [coin96] Once the market is open what the traders pay goes into its till, not the treasury, so the treasury never had
        // enough and they came every morning for as much as they could carry. Only till the town has the coin it has use for.
        boolean open = MarketMaker.live(id);
        if (open) {
            need = (int) Math.min(need, TownMint.room(id));
            if (need <= 0) return 0;
        }
        // The traders buy what the town makes: never more in a day than its output was worth
        // (yesterday's, or the week's average if that is more). A busy town meets its wages; an
        // idle one sells what it can and pays short.
        int base = Math.max(2, head / 3) + Villages.ageOf(id).ordinal();
        int makes = Math.max(Economy.yesterday(id), Economy.weekAverage(id));
        int want = Math.max(base, Math.min(need, makes));
        // Never what the village is short of itself (the stone for the hall it is raising, the food
        // for a lean larder), nor the wool while beds wait for it. They used to buy only what the
        // stores held ten lots of, at a third of its worth: a mining town of fifty sold three coin
        // of a day's hundred and sixteen, and paid its wages out of nothing.
        Set<Villages.Task> short_ = EnumSet.noneOf(Villages.Task.class);
        for (Villages.Need n : Villages.needs(level, id)) short_.add(n.task());
        boolean bedsWait = bedsShort(id) > 0;
        // Food only over a full larder (as on market day): a young village not yet "short of food"
        // with a hundred put by sold half of it in a morning, and starved.
        int foodSpare = Villages.stock(level, v.centre(), Villages.Task.FOOD, Villages.storesRadius(id))
            - Math.max(256, 3 * Villages.larderForBirth(id));
        int in = 0;
        List<String> sold = new ArrayList<>();
        for (Good g : GOODS) {
            if (in >= want) break;
            if (g.need() == Villages.Task.NONE && g.value() < 0.3) continue;
            if (open && g.name().equals("Gold")) continue;                    // [coin96] the mint's metal: eight bars a morning went, at twice the mint's price
            if (g.need() != Villages.Task.NONE && short_.contains(g.need())) continue;
            if (bedsWait && g.name().equals("Wool")) continue;
            boolean food = g.need() == Villages.Task.FOOD;
            if (food && foodSpare < g.bundle()) continue;
            int have = stock(level, id, g.what());
            have -= TradeDeals.spokenFor(id, g);           // [econ-trade] what a partner is promised goes to the partner, not off the map
            int plenty = (int) Math.round(g.bundle() * 4 * Ethos.keepFactor(id));   // [identity] kept back by its character
            if (g.need() == Villages.Task.DIAMOND) plenty = Math.max(plenty, AgeOres.diamondsKept(id));   // [econ32d] the next age's diamonds kept
            if (g.need() == Villages.Task.IRON) plenty += Math.min(256, WatchKit.ironOwed(level, id));   // [watch86] the watch's armour first
            // [econ32d] Counted as the age counts them (Villages.need): the market's count took in chests the age's did not, sold
            // six diamonds down to its own mark, and the age was four short again.
            if (g.need() == Villages.Task.DIAMOND && AgeOres.diamondsKept(id) > 0) have = Math.min(have, Villages.stock(level, v.centre(), Villages.Task.DIAMOND, Villages.storesRadius(id)));
            if (open) plenty = keptBack(level, id, g, plenty, head);          // [coin96]
            if (have < plenty + g.bundle()) continue;
            // As much as is wanted, from what it has to spare: up to eight lots of a thing.
            int lotWorth = Math.max(1, (int) Math.floor(g.bundle() * abroad(level, id, g, open) * 0.8));   // [econ-prices]
            int lots = Math.min(Math.min(8, (have - plenty) / g.bundle()), Math.max(1, (want - in + lotWorth - 1) / lotWorth));
            if (food) lots = Math.min(lots, foodSpare / g.bundle());
            if (lots <= 0) continue;
            int n = lots * g.bundle();
            int paid = (int) Math.floor(n * abroad(level, id, g, open) * 0.8 * Fame.traderPremium(id, g)   // [identity] fame, rank
                * (MarketMaker.live(id) ? MarketMaker.priceLevel(id) : 1.0));   // [econ-1a] at the town's price level, as its market buys
            if (paid < 1 || !TownWork.take(level, v, g.what(), n)) continue;
            in += paid;
            sold.add(n + " " + g.name().toLowerCase());
        }
        if (in <= 0) return 0;
        if (MarketMaker.live(id)) MarketMaker.exported(id, in);       // [econ-1a] the market's goods, its exports: its coin
        else Ledger.addCoins(id, in);
        CoinCensus.flow(id, CoinCensus.Flow.EXPORT, in);               // [business-books] the passing traders' coin
        Economy.sold(id, in);
        Villages.tell(id, level.getDayTime() / 24000L, "passing traders bought " + String.join(", ", sold) + " for " + in + " coin");
        return in;
    }

    /**
     * The day's work is the village's revenue: what it made yesterday (its fields, woods, mines,
     * pens and crafts, at the market's prices: Economy) comes into the treasury each morning, less
     * what the traders have just paid for. A village that used everything it made on its own walls
     * and bread sold nothing, earned nothing, and paid no wages for a month however hard it worked.
     * Returns the coin.
     */
    public static int takings(ServerLevel level, Villages.Village v, int sold) {
        UUID id = v.id();
        // [econ-1a] Once the market is open, output earns money only when the market buys it (MarketMaker.output): no more
        // coin out of nothing for what the town made. [soak6] Nor before it: a young town's commons drew sixty coin a morning
        // "from the world" for work nobody bought, and the census booked it as income. What the world pays for is what it
        // takes away (the passing traders, trade; market day, sellSurplus). The tests' plain towns (no market at work at all)
        // keep the old books.
        if (MarketMaker.enabled()) return 0;
        if (EconomyEra.noTakings(id)) return 0;                               // [eras] a town that strikes its coin is paid for its work only by trade
        // At the place's standing, as its wages are: a town's work fetches more than a hamlet's
        // (bigger markets for it), so what comes in and what is paid out grow together.
        // And a twentieth more under the town's Market Charter (CityTree).
        int worth = (int) Math.round(Economy.yesterday(id) * Wealth.standing(id) / 10.0 * CityTree.takingsPercent(id) / 100.0);
        int in = Math.max(0, worth - Math.max(0, sold));
        if (in <= 0) return 0;
        Ledger.addCoins(id, in);
        CoinCensus.flow(id, CoinCensus.Flow.OUTPUT, in);               // [business-books] the world's pay for the town's work
        Economy.takings(id, in);
        return in;
    }

    /** A folk's wage for a day's work: a coin, and one more at each of levels ten and twenty-five. */
    /** [biz30d] The part of a hand's wage that is the town's to pay whoever employs it: its offices, the elder's coin, the
     *  school's teaching (as JobWorth reckons them), never more than the wage itself. */
    static int civicPart(VillageFolkEntity f, int wage) {
        JobWorth.Pay pay = JobWorth.payOf(f);
        return Math.max(0, Math.min(wage, pay.teaching() + pay.elder() + pay.office()));
    }

    public static int wage(AssistantEntity a) {
        if (a instanceof VillageFolkEntity f) return Wealth.wage(f);       // by trade, level, office and the day's work
        int lv = a.veteranLevel();
        return 1 + (lv >= 10 ? 1 : 0) + (lv >= 25 ? 1 : 0);
    }

    /** The day's wages, all told. */
    public static int wageBill(UUID village) {
        int bill = 0;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (a instanceof VillageFolkEntity f && !f.isBaby() && f.stationTask() != AssistantEntity.StationTask.NONE) bill += wage(f);
        }
        return bill;
    }

    /** No tax is taken while the treasury (over what it is saving for) holds this many days' wages. */
    public static final int TAX_TILL_DAYS = 7;

    /** What each folk's tax has come to so far that is short of a whole coin, in hundredths (by the folk). */
    private static final java.util.Map<UUID, Integer> TAX_CARRY = new java.util.concurrent.ConcurrentHashMap<>();
    /** Whether the village's last payday took the tax (by the village). */
    private static final java.util.Map<UUID, Boolean> TAXING = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The tax on a wage of {@code wage}: a tenth of it, the part of a coin carried to the folk's next
     * payday, so a hand paid three a day pays a coin every third or fourth morning and a tenth in the end.
     * The poor pay none. Never more than the wage.
     */
    static int taxOn(VillageFolkEntity f, int wage) {
        if (wage <= 0 || Wealth.tierLately(f) == Wealth.Tier.POOR) return 0;   // [dawn445]
        if (TAX_CARRY.size() > 8192) TAX_CARRY.clear();               // folk long gone: under a coin each, let go
        int owed = TAX_CARRY.getOrDefault(f.getUUID(), 0) + (int) Policies.wageTaxHundredths(f, wage);   // [identity] the law's tithe; [policylab] or the Lab's schedule
        int tax = Math.min(wage, owed / 100);
        TAX_CARRY.put(f.getUUID(), owed - tax * 100);
        return tax;
    }

    /** Did the village's last payday take the tax (its treasury short of a week's wages)? True before the first. */
    public static boolean taxing(@Nullable UUID village) {
        return village == null || TAXING.getOrDefault(village, true);
    }

    /**
     * Every working folk paid, out of what the treasury holds beyond what it is saving for. Short
     * of coin, every folk gets the same share of its wage, and the odd coins go round, starting
     * with a different folk each day. (The coin used to go down the list until it ran out: the
     * first dozen were paid in full every day, and the rest never.) Returns the coin paid out.
     *
     * <p>A tenth of every wage is the village's tax and never leaves the treasury: a folk is paid the
     * rest. The wages are reckoned before it, out of what the treasury holds, so whatever it pays out
     * it keeps a tenth of, and it is never emptied by a payday. Once the treasury holds a week's wages
     * over what it is saving for, it takes no tax until it holds less again: it is a purse to pay the
     * wages out of, not a hoard. (Every coin of the wages used to go out of it every morning, the
     * treasury paid out whatever it held, and only the weekly tithe and what the folk spent came back:
     * a town of a hundred kept a few coins in its treasury and three thousand in its purses.)
     */
    public static int payWages(ServerLevel level, Villages.Village v) {
        if (!EconomyEra.market(v.id())) return 0;                             // [eras] none of this before the market
        UUID id = v.id();
        List<VillageFolkEntity> hands = new ArrayList<>();
        List<Integer> wages = new ArrayList<>();
        List<Boolean> civicOnly = new ArrayList<>();                      // [econ7] a firm's hand, owed only its offices' part
        int bill = 0;
        for (AssistantEntity a : Villages.folkOf(id)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || f.stationTask() == AssistantEntity.StationTask.NONE) continue;
            int w = wage(f);
            if (w <= 0) continue;
            // At the rate the leader set today (Leader.payRate): over the odds, or part held back.
            w = JobWorth.atLeadersRate(id, w);         // [econ-wages] never under the living wage
            int own = MarketMaker.paysHand(level, v, f, w); // [econ-1a] the market's staff (storekeepers, couriers) out of its cash
            // [biz30d] A firm pays its hand for its work, not for the town's offices it holds: the elder's coin, the school's
            // teaching and an office's allowance are the treasury's to pay, as for any hand. (A bakery whose one baker
            // taught the school and kept an office paid it ten coins a day at a trade worth four, and went to the court.)
            int civic = own < 0 ? civicPart(f, w) : 0;
            if (own < 0) own = Businesses.paysHand(level, v, f, w - civic);   // [business-books] a business's hand is paid out of its till
            if (own >= 0) {
                PAID.put(f.getUUID(), new long[]{ level.getDayTime() / 24000L, own });
                if (own > 0) Policies.withhold(level, id, f, own);           // [policylab] the income tax kept back by the firms, where it reaches every wage
                if (civic <= 0 || Businesses.employer(id, f) == null) continue;
                w = civic;                                                // the town's part, paid with the town's own hands below
            }
            if (own < 0) w = IndustryWages.payFor(id, f, w);              // [mayormind] the leader's pay for its trade
            hands.add(f);
            wages.add(w);
            civicOnly.add(own >= 0);
            bill += w;
        }
        int purse = Ledger.coins(id) - saved(id, level.getGameTime());
        long today = level.getDayTime() / 24000L;
        // [econ7] A market town pays its own hands out of what it takes in: as many whole wages as its budget buys, the rest
        // on the commons, fed from the stores (Payroll). Nobody is paid short.
        boolean budgeted = Payroll.budgeted(id);
        if (budgeted) {
            int budget = Payroll.budget(id, today, Math.max(0, purse));
            boolean[] keep = Payroll.choose(level, id, hands, wages, civicOnly, budget, today);
            List<VillageFolkEntity> posted = new ArrayList<>();
            List<Integer> postedWages = new ArrayList<>();
            List<VillageFolkEntity> commons = new ArrayList<>();
            bill = 0;
            for (int i = 0; i < keep.length; i++) {
                if (keep[i]) { posted.add(hands.get(i)); postedWages.add(wages.get(i)); bill += wages.get(i); }
                else if (!civicOnly.get(i)) commons.add(hands.get(i));
            }
            Payroll.spoken(level, v, posted, commons, today);
            hands = posted;
            wages = postedWages;
        }
        TownBonds.payday(id, bill, Math.max(0, purse));        // [capital] the wage bill on the treasury, for the bonds it sells
        if (bill <= 0) {
            if (budgeted) {
                payday(level, v, hands, wages, new int[0], 100);         // [econ7] nobody owed a coin it was not paid
                Payroll.after(id, today);
            }
            return 0;
        }
        if (purse <= 0) {
            // Nothing to pay with is a payday too: an empty treasury kept the last good morning's
            // "paid in full" on the books for days.
            for (int w : wages) Payroll.tally(id, level.getDayTime() / 24000L, Payroll.Payer.TREASURY, w, 0);   // [econ7]
            payday(level, v, hands, wages, new int[hands.size()], 0);
            return 0;
        }
        int[] due = new int[hands.size()];
        int given = 0;
        for (int i = 0; i < due.length; i++) {
            due[i] = bill <= purse ? wages.get(i) : (int) Math.floor(wages.get(i) * (double) purse / bill);
            given += due[i];
        }
        int start = (int) Math.floorMod(level.getDayTime() / 24000L, (long) due.length);
        for (int k = 0; k < due.length && given < Math.min(purse, bill); k++) {
            int i = (start + k) % due.length;
            if (due[i] < wages.get(i)) { due[i]++; given++; }
        }
        int paid = 0, taxed = 0;
        long day = level.getDayTime() / 24000L;
        boolean taxing = purse < TAX_TILL_DAYS * bill;
        TAXING.put(id, taxing);
        for (int i = 0; i < due.length; i++) {
            Payroll.tally(id, day, Payroll.Payer.TREASURY, wages.get(i), Math.max(0, due[i]));   // [econ7] owed, and paid
            if (due[i] <= 0) continue;
            int tax = taxing ? taxOn(hands.get(i), due[i]) : 0;
            int net = due[i] - tax;
            int got = net <= 0 ? 0 : Ledger.takeCoins(id, net);
            if (net > 0 && got <= 0) break;
            hands.get(i).paid(got);
            Purchases.payday(level, hands.get(i));     // [econ-prices] its slate at the counter paid back first
            Accounts.payday(level, hands.get(i));      // [econ-1a] and what it owes the market
            long[] was = PAID.get(hands.get(i).getUUID());                // [biz30d] a firm's hand: its firm's pay and the town's part
            PAID.put(hands.get(i).getUUID(), new long[]{ day, got + (was != null && was[0] == day ? was[1] : 0) });
            paid += got;
            taxed += tax;
        }
        // The town's Counting House (CityTree): wages cost a twentieth less. [soak6] The twentieth is kept back out of the
        // packets just paid, the fattest first: it used to come back into the treasury while the folk kept every coin, a
        // twentieth of every payday struck out of nothing.
        int owedBack = CityTree.countingHouse(id, paid), back = 0;
        if (owedBack > 0) {
            Integer[] order = new Integer[due.length];
            for (int i = 0; i < order.length; i++) order[i] = i;
            java.util.Arrays.sort(order, (a, b) -> Integer.compare(due[b], due[a]));
            for (int i : order) {
                if (back >= owedBack || due[i] <= 0) continue;
                int k = Math.min(owedBack - back, Math.max(1, due[i] / 20));
                if (hands.get(i).spend(k)) back += k;
            }
        }
        if (back > 0) Ledger.addCoins(id, back);
        Accounts.taxIn(id, taxed * 100L);                // [econ-1a] the town's IOUs to its market paid first out of the tax
        // In the books: the wages as earned (what the folk were paid and the tax on it), and the tax as money in.
        Economy.wages(id, paid + taxed - back);
        Economy.tax(id, taxed);
        payday(level, v, hands, wages, due, bill <= purse ? 100 : (int) Math.round(100.0 * Math.min(purse, bill) / bill));
        if (budgeted) {
            Payroll.after(id, today);                                     // [econ7] the treasury after its payday: tomorrow's takings from here
            Payroll.paidToday(id, today, paid + taxed - back);
        }
        return paid;
    }

    // ------------------------------------------------------------------ payday

    /** What each folk was paid at its last payday: {day, coin}. */
    private static final java.util.Map<UUID, long[]> PAID = new java.util.concurrent.ConcurrentHashMap<>();

    /** What this folk was paid on this day's payday (0 if nothing, or not that day): Homes puts a share of it by. */
    public static int paidOn(UUID folk, long day) {
        long[] p = PAID.get(folk);
        return p == null || p[0] != day ? 0 : (int) p[1];
    }

    /** The share of the wages the last payday paid, in the hundred (-1 before the first). */
    private static final java.util.Map<UUID, Integer> SHARE = new java.util.concurrent.ConcurrentHashMap<>();
    /** What the elder has to tell the morning assembly about the money (Assemblies). */
    private static final java.util.Map<UUID, List<String>> NEWS = new java.util.concurrent.ConcurrentHashMap<>();

    public static int lastShare(UUID village) {
        return SHARE.getOrDefault(village, -1);
    }

    /** Something the elder has to tell the morning assembly (the leader's calls: Leader). */
    public static void assemblyNews(UUID village, String line) {
        NEWS.computeIfAbsent(village, k -> new ArrayList<>()).add(line);
    }

    /** The money news for the morning assembly, once. */
    public static List<String> reports(UUID village) {
        List<String> out = NEWS.remove(village);
        return out == null ? List.of() : out;
    }

    /**
     * How the payday went down. A rise when the place has come up in the world (a village pays
     * half as much again as a hamlet, a town twice): it goes in the chronicle, the elder tells the
     * morning assembly, and folk are glad of it for a day or two. A short payday: they feel it,
     * and one or two of the grumpier ones say so — not everybody, every morning.
     */
    static void payday(ServerLevel level, Villages.Village v, List<VillageFolkEntity> hands, List<Integer> wages, int[] due, int share) {
        UUID id = v.id();
        long day = level.getDayTime() / 24000L;
        SHARE.put(id, share);
        int standing = Wealth.standing(id);
        int before = -1;
        try { before = Integer.parseInt(String.valueOf(Ledger.note(id, "pay.standing"))); } catch (NumberFormatException ignored) { }
        Ledger.note(id, "pay.standing", Integer.toString(standing));
        net.minecraft.util.RandomSource r = level.getRandom();
        if (before > 0 && standing > before) {
            String place = Villages.rank(id).label;
            Villages.tell(id, day, "wages rose: " + place + " pays " + Wealth.standingWords(standing));
            NEWS.computeIfAbsent(id, k -> new ArrayList<>()).add("Now that we're " + place + ", every wage goes up — "
                + Wealth.standingWords(standing) + ". You've earned every coin of it.");
            for (VillageFolkEntity f : hands) f.payRise(day);
            int said = 0;
            for (VillageFolkEntity f : hands) {
                if (said >= 2 || r.nextInt(4) != 0) continue;
                FolkTalk.speak(f, FolkTalk.pick(r, "A rise! I'll not say no to that.", "More pay — the town's doing well by us.",
                    "Did you hear? Wages are up!"));
                said++;
            }
        }
        if (share < 100 && !hands.isEmpty()) {
            for (VillageFolkEntity f : hands) f.shortPaid(day);
            if (share < 80) {
                // The grumpy first, and only a couple of them.
                List<VillageFolkEntity> by = new ArrayList<>(hands);
                by.sort(Comparator.comparingInt(f -> f.life().has(Social.Trait.GRUMPY) ? 0 : 1));
                int said = 0;
                for (VillageFolkEntity f : by) {
                    if (said >= 2) break;
                    if (!f.life().has(Social.Trait.GRUMPY) && r.nextInt(3) != 0) continue;
                    FolkTalk.speak(f, FolkTalk.pick(r, "Short again this morning. The treasury's thin.",
                        "Half a wage! We'd best make more than we eat.", "Paid short. Somebody tell the traders we're open.",
                        "That's not a day's pay. Still — it's a bad week, not a bad town."));
                    said++;
                }
            }
            String last = Ledger.note(id, "pay.shortnews");
            long lastDay = -10;
            try { lastDay = Long.parseLong(String.valueOf(last)); } catch (NumberFormatException ignored) { }
            if (share < 60 && day - lastDay >= 3) {
                Ledger.note(id, "pay.shortnews", Long.toString(day));
                NEWS.computeIfAbsent(id, k -> new ArrayList<>()).add("The treasury's low: this morning's wages were "
                    + share + " in the hundred. Make more and sell more, and it'll come right.");
            }
        }
    }

    // ------------------------------------------------------------------ saving up

    /** What a village is putting coin by for, and how much, till when (game time). */
    private static final java.util.Map<UUID, java.util.Map<String, long[]>> SAVING = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The village wants to buy this and has not the coin for it yet: for the next three days the
     * wages leave that much in the treasury, and the morning's traders buy enough to make it up.
     */
    public static void saveFor(UUID village, String what, int price, long now) {
        if (price <= 0) return;
        SAVING.computeIfAbsent(village, k -> new java.util.concurrent.ConcurrentHashMap<>()).put(what, new long[] { price, now + 72000L });
    }

    /** Bought (or no longer wanted): no more coin put by for it. */
    public static void bought(UUID village, String what) {
        java.util.Map<String, long[]> m = SAVING.get(village);
        if (m != null) m.remove(what);
    }

    /** The coin the treasury is keeping back. */
    public static int saved(UUID village, long now) {
        java.util.Map<String, long[]> m = SAVING.get(village);
        if (m == null) return 0;
        m.values().removeIf(e -> e[1] < now);
        long sum = 0;
        for (long[] e : m.values()) sum += e[0];
        return (int) Math.min(Integer.MAX_VALUE, sum);
    }

    /** What is being put by for this one thing. */
    static int savedFor(UUID village, String what, long now) {
        java.util.Map<String, long[]> m = SAVING.get(village);
        long[] e = m == null ? null : m.get(what);
        return e == null || e[1] < now ? 0 : (int) e[0];
    }

    /** Tests: the tax on this wage for this folk, as payday would take it (its odd part carried). */
    public static int taxOnForTests(VillageFolkEntity f, int wage) {
        return taxOn(f, wage);
    }

    public static void resetForTests() {
        UPKEEP.clear();
        BEDS_SHORT.clear();
        HOMES_SHORT.clear();
        HUNGRY.clear();
        SAVING.clear();
        SHARE.clear();
        NEWS.clear();
        PAID.clear();
        TAX_CARRY.clear();
        TAXING.clear();
    }

    // ------------------------------------------------------------------ the tithe

    /**
     * The day of rest: every folk with savings puts one coin in ten (of what it holds over a
     * dozen) into the treasury, which pays the wages. Without it the coin only went one way:
     * a town of sixty held 385 coins in its purses and two in its treasury.
     */
    public static int tithe(ServerLevel level, Villages.Village v, long day) {
        if (!EconomyEra.market(v.id())) return 0;                             // [eras] none of this before the market
        UUID id = v.id();
        if (Ledger.note(id, "tithe.day") != null && Ledger.note(id, "tithe.day").equals(Long.toString(day))) return 0;
        Ledger.note(id, "tithe.day", Long.toString(day));
        int in = 0, gave = 0;
        for (AssistantEntity a : Villages.folkOf(id)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby()) continue;
            int over = f.purse() - 12;
            int due = over >= 10 ? over / 10 : 0;
            due = PlayerLeader.tithe(id, over, due);                 // [player-civic] at the rate a player who leads set
            if (due <= 0 || !f.spend(due)) continue;
            in += due;
            gave++;
        }
        if (in <= 0) return 0;
        Ledger.addCoins(id, in);
        Economy.tithe(id, in);
        Villages.tell(id, day, gave + " folk gave the tithe, " + in + " coin, for the village's purse");
        return in;
    }

    // ------------------------------------------------------------------ buying in

    /** Villages whose larder was low this morning (under half what a birth wants put by). */
    private static final java.util.Map<UUID, Boolean> HUNGRY = new java.util.concurrent.ConcurrentHashMap<>();

    /** Tests: this village's morning count said hungry, or not. */
    public static void hungryForTests(UUID village, boolean hungry) {
        HUNGRY.put(village, hungry);
    }

    /** Is the village's larder low (this morning's count)? Its farms and waters take more hands. */
    public static boolean hungry(UUID village) {
        return HUNGRY.getOrDefault(village, false);
    }

    /** Beds the village's houses want and nobody has made up yet, as of this morning. */
    private static final java.util.Map<UUID, Integer> BEDS_SHORT = new java.util.concurrent.ConcurrentHashMap<>();
    /** [bare486] The same by the paper count alone: homes without beds, leaving out the upper bedsteads that only wait for wool. What the wall's masons wait for. */
    private static final Map<UUID, Integer> HOMES_SHORT = new java.util.concurrent.ConcurrentHashMap<>();

    static int homesShort(UUID village) { return HOMES_SHORT.getOrDefault(village, 0); }

    /** [flock465] Tests: so many beds short. */
    public static void bedsShortForTests(UUID village, int n) { BEDS_SHORT.put(village, n); HOMES_SHORT.put(village, n); }

    /** How many beds the village's houses are waiting on (this morning's count). */
    public static int bedsShort(UUID village) {
        return BEDS_SHORT.getOrDefault(village, 0);
    }

    /**
     * Every morning: a village with houses whose beds are not made up, and not the wool to make
     * them, buys wool from another town's stores ([organic] TownImports: only what a seller has; dear: it pays
     * what the traders would ask), a lot or two a day,
     * before the wages. Short of the coin, it puts it by: the wages leave it in the treasury and
     * the traders buy enough of the village's goods to make it up. (It bought only on market day,
     * out of what was left after a full day's wages, which never happened: a town of fifty-two had
     * thirty-six beds planned, eight made, and never bought a strand.) Returns the coin spent.
     */
    public static int buyWool(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        // [let465] Counted whether or not the town has coin yet: with none it came back before the count, and a young town never knew it was short of
        // a bed, so its wool was not kept for them and the passing traders, who bring wool for the beds that wait, were told of none waiting.
        int missing = Math.max(Homes.bedsToLet(id), Villages.bedsPlanned(id) - Villages.bedsMadeUp(level, id));
        HOMES_SHORT.put(id, missing);
        // [bare486] And the bare bedsteads there really are, for as many as have nowhere to sleep and a few more to come.
        int unbedded = 0;
        for (AssistantEntity a : Villages.folkOf(id)) if (!a.isBaby() && a.bedPos() == null) unbedded++;
        missing = Math.max(missing, Math.min(Grow.countBare(level, v), unbedded + 4));
        BEDS_SHORT.put(id, missing);
        // [swap486] No coin: by barter, of the passing traders on market day (Barter.traders), and of the next town any morning, in goods. (Only the
        // traders: two young towns had thirty houses' beds to make up and not a strand, a hundred and seventy wool lying in the next town's stores.)
        boolean coin = EconomyEra.coin(id);
        long now = level.getGameTime();
        // [colours471] A bed is three of one colour: two of this and one of that is no bed.
        int wool = 0;
        if (missing > 0) for (java.util.Map.Entry<Item, Integer> e : Bench.held(level, id).entrySet()) if (new ItemStack(e.getKey()).is(ItemTags.WOOL)) wool += e.getValue() / 3 * 3;
        int beds = stock(level, id, s -> s.is(ItemTags.BEDS));
        int short_ = 3 * Math.max(0, missing - beds) - wool;
        if (short_ < 3) { bought(id, "wool"); return 0; }
        Good g = goodFor(new ItemStack(Items.WHITE_WOOL));
        if (g == null) return 0;
        // [colours471] Six lots a morning in a town many beds short: two was five beds a day, for a town with sixty bare places and houses stood empty for want of one.
        int lots = Math.min(missing - beds >= 8 ? 6 : 2, (short_ + g.bundle() - 1) / g.bundle());
        int price = sellPrice(level, id, g, marketDay(id, day));                  // [econ-prices] the town's price
        int other = saved(id, now) - savedFor(id, "wool", now);
        // Half of what the treasury has free at most: the beds came before the wages and took all
        // of it, and nobody was paid for a fortnight.
        int can = Math.max(0, (Ledger.coins(id) - other) / 2) / Math.max(1, price);
        if (coin && can < lots) saveFor(id, "wool", price, now);  // a lot put by for tomorrow
        // [goods469] Not the coin for one lot: in goods off its glut, if it has them (TownImports).
        boolean goods = (!coin || Ledger.coins(id) < price) && Barter.glutWorth(level, v) >= price;
        if (!goods) lots = Math.min(lots, can);
        if (lots <= 0) return 0;
        // [organic] Bought of a town that has the wool in its stores (TownImports), never minted: nobody has it, nobody sells.
        TownImports.Bought b = TownImports.buyAny(level, v, ItemTags.WOOL, g.bundle(), price, lots, true);      // [colours471] of any colour
        if (b.lots() <= 0) return 0;
        int paid = b.coins();
        Businesses.storesIn(id, new ItemStack(Items.WHITE_WOOL), (long) b.items(), (paid > 0 ? paid : b.lots() * price) * 100L);   // [business-books] at what it cost
        if (b.items() >= short_) bought(id, "wool");
        Villages.tell(id, day, "bought " + b.items() + " wool from " + b.from() + " for " + (paid > 0 ? paid + " coin" : "goods out of the stores") + ", for the beds");
        com.mojang.logging.LogUtils.getLogger().info("[MCA-WORKS] {}: bought {} wool from {} for {}, for {} beds", Villages.name(id), b.items(), b.from(),
            paid > 0 ? paid + " coin" : "goods", missing);
        return paid;
    }

    /** [swap486] The blocks of glass the town's empty windows come to: six make sixteen panes. */
    static int glassForWindows(UUID village) {
        return (Restore.emptyWindows(village) * 6 + 15) / 16;
    }

    /**
     * [swap486] Every morning, after the beds: a town with a dozen windows and more standing empty and not the glass for them buys glass of another
     * town, or swaps goods for it (TownImports), up to five lots, out of a quarter of what its treasury has free. (A hill town eight days old had
     * two hundred empty windows, no beach anybody could walk to, and the town it came from had glass it had no use for.) Returns the coin spent.
     */
    public static int buyGlass(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (Restore.emptyWindows(id) < 12) return 0;
        int short_ = glassForWindows(id) - stock(level, id, s -> s.is(Items.GLASS)) - stock(level, id, s -> s.is(Items.GLASS_PANE)) * 6 / 16;
        Good g = goodFor(new ItemStack(Items.GLASS));
        if (short_ <= 0 || g == null) return 0;
        int lots = Math.min(5, (short_ + g.bundle() - 1) / g.bundle());
        int price = Math.max(1, sellPrice(level, id, g, marketDay(id, day)));
        boolean coin = EconomyEra.coin(id);
        boolean goods = (!coin || Ledger.coins(id) < price) && Barter.glutWorth(level, v) >= price;
        if (!goods) lots = coin ? Math.min(lots, Math.max(0, (Ledger.coins(id) - saved(id, level.getGameTime())) / 4) / price) : 0;
        if (lots <= 0) return 0;
        TownImports.Bought b = TownImports.buy(level, v, Items.GLASS, g.bundle(), price, lots, true);
        if (b.lots() <= 0) return 0;
        int paid = b.coins();
        Businesses.storesIn(id, new ItemStack(Items.GLASS), (long) b.items(), (paid > 0 ? paid : b.lots() * price) * 100L);
        Villages.tell(id, day, (paid > 0 ? "bought " : "swapped goods for ") + b.items() + " glass from " + b.from() + (paid > 0 ? " for " + paid + " coin" : "")
            + ", for the windows");
        com.mojang.logging.LogUtils.getLogger().info("[MCA-WORKS] {}: bought {} glass from {} for {}, for {} windows", Villages.name(id), b.items(), b.from(),
            paid > 0 ? paid + " coin" : "goods", Restore.emptyWindows(id));
        return paid;
    }

    /**
     * [house34c] As buyWool, for the town's works: up to four lots a day from the traders of a good its works are short of and
     * its own trades have not made (the rows' finishing: clay for the kiln's bricks, stone bricks, cobbled deepslate for the
     * mason's slate), at the town's price, out of a quarter of what the treasury has free at most (the beds and the wages
     * come first); never while the town is short (TownBudget: "its buildings plain"). Returns the coin spent.
     */
    public static int importFor(ServerLevel level, Villages.Village v, long day, Item item, int want, String forWhat) {
        return importFor(level, v, day, item, want, forWhat, true);
    }

    /** As importFor; {@code toStores} false: delivered to the works' site, not into the stores (returns how many came). */
    public static int importFor(ServerLevel level, Villages.Village v, long day, Item item, int want, String forWhat, boolean toStores) {
        UUID id = v.id();
        if (want <= 0 || TownBudget.pressure(id) >= 2) return 0;
        Good g = goodFor(new ItemStack(item));
        if (g == null) return 0;
        long now = level.getGameTime();
        int lots = Math.min(4, (want + g.bundle() - 1) / g.bundle());
        int price = sellPrice(level, id, g, marketDay(id, day));
        int can = Math.max(0, (Ledger.coins(id) - saved(id, now)) / 4) / Math.max(1, price);
        lots = Math.min(lots, can);
        if (lots <= 0) return 0;
        // [organic] Out of another town's stores (TownImports), never minted.
        TownImports.Bought b = TownImports.buy(level, v, item, g.bundle(), price, lots, toStores);
        if (b.lots() <= 0) return 0;
        int paid = b.coins();
        if (toStores) Businesses.storesIn(id, new ItemStack(item), (long) b.items(), paid * 100L);
        Villages.tell(id, day, "bought " + b.items() + " " + g.name().toLowerCase(java.util.Locale.ROOT) + " from " + b.from() + " for "
            + paid + " coin, for " + forWhat);
        com.mojang.logging.LogUtils.getLogger().info("[MCA-WORKS] {}: bought {} {} from {} for {} coin, for {}", Villages.name(id), b.items(), g.name(), b.from(), paid, forWhat);
        return toStores ? paid : b.items();
    }

    // ------------------------------------------------------------------ folk at the market

    /** The treats folk buy at the market, after their own favourite. */
    private static final List<Item> TREATS = List.of(Items.COOKIE, Items.APPLE, Items.BAKED_POTATO, Items.PUMPKIN_PIE,
        Items.SWEET_BERRIES, Items.MELON_SLICE, Items.BREAD, Items.COOKED_COD, Items.HONEY_BOTTLE);

    /**
     * A folk spends at the market: its favourite food if the stores have it, else some other
     * treat, paid for out of its savings into the treasury. Returns what it bought, or null.
     */
    @Nullable
    public static String folkBuys(ServerLevel level, Villages.Village v, VillageFolkEntity f) {
        if (!EconomyEra.market(v.id())) return Barter.atMarket(level, v, f);   // [eras] no coin to buy with: a swap, a share, a ration
        List<Item> wants = new ArrayList<>();
        Item fav = BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(f.persona().food()));
        if (fav != Items.AIR) wants.add(fav);
        for (Item t : TREATS) if (!wants.contains(t)) wants.add(t);
        for (Item it : wants) {
            // A player's stall on the square is a seller like any other: bought there if it has this at a
            // price this folk thinks fair, and no dearer than the village's own (PlayerStalls).
            String atStall = PlayerStalls.instead(level, v, f, s -> s.is(it), PlayerStalls.Use.TREAT, it == fav ? fav : null);
            if (atStall != null) return atStall;
            ItemStack one = new ItemStack(it);
            int have = stock(level, v.id(), s -> s.is(it));
            // Its favourite not to be had: the market's books count the sale it had not got (Stockroom).
            if (have <= 0) {
                if (it == fav) Stockroom.missed(level, v.id(), Stockroom.Seller.MARKET, one);
                continue;
            }
            // [econ-prices] At the town's price (one of it, a tenth off for the Thrifty: Purchases.priceEach), weighed
            // against what it expects to pay: too dear and it goes on to the next treat (the refusal in the town's
            // prices); cheap, and it has two.
            double each = Purchases.priceEach(level, v.id(), one, f);
            // [econ-1e] A firm of the town's folk with it on its shelf (a bakery's loaves on market day): the best of them, as at
            // any counter (TownImports); the sale its own. The town's market sold the firm's loaves as its own before.
            Sellers.Offer seller = Sellers.best(level, v, one, f, each, 1, false, true);   // [join21] players' shops too
            if (seller.firm() != null || seller.shop() != null) each = seller.price();
            int n = Math.min(have, Purchases.decide(level, f, one, each, Purchases.Need.TREAT, 1));
            if (n <= 0 || !Purchases.canPay(f, each * n)) continue;
            if (seller.shop() != null) {                                     // [join21] a player's shop's: off its shelves, into its till
                int sold = ShopCustomers.counterSale(level, f, f, seller.shop(), one, n, each);
                if (sold > 0) {
                    PriceIndex.bought(v.id(), one, sold);
                    return (sold > 1 ? sold + " " : "") + it.getDescription().getString().toLowerCase();
                }
                continue;
            }
            if (seller.firm() != null && Enterprise.held(seller.firm(), Stockroom.key(one)) < n) n = 1;
            if (!TownWork.take(level, v, s -> s.is(it), n)) continue;
            int paid = Purchases.charge(level, f, v.id(), each * n, false, one, n);
            if (seller.firm() != null && Enterprise.held(seller.firm(), Stockroom.key(one)) >= n) {
                Businesses.buyer(f.displayNameCap(), false);                // [biz30] who bought, for the firm's data
                Sellers.sold(level, v.id(), seller.firm(), one, n, Math.round(each * n * 100));   // [econ-1e] the firm's sale, into its till
            } else {
                Businesses.buyer(f.displayNameCap(), false);                // [biz30] the counter's buyer too
                Stockroom.sold(level, v.id(), Stockroom.Seller.MARKET, one, n, Math.max(0, paid));
            }
            Businesses.buyer(null, false);
            PriceIndex.bought(v.id(), one, n);
            ItemStack bought = new ItemStack(it, n);
            ItemStack left = f.insertItem(bought);
            if (!left.isEmpty()) net.minecraft.world.level.block.Block.popResource(level, f.blockPosition(), left);
            return (n > 1 ? n + " " : "") + it.getDescription().getString().toLowerCase();
        }
        return null;
    }

    // ------------------------------------------------------------------ players at the stalls

    /** The frame of goods on this stall counter, or null if it is not one. */
    @Nullable
    public static ItemFrame stallFrame(ServerLevel level, BlockPos counter) {
        for (ItemFrame f : level.getEntitiesOfClass(ItemFrame.class, new AABB(counter.above()))) {
            if (f.getTags().contains("mca_stall")) return f;
        }
        return null;
    }

    @SubscribeEvent
    public static void onUseBlock(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = e.getPos();
        if (!level.getBlockState(pos).is(Blocks.BARREL)) return;
        ItemFrame frame = stallFrame(level, pos);
        if (frame == null) return;
        // A stall's counter is not a barrel to rummage in.
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        if (e.getHand() != InteractionHand.MAIN_HAND) return;
        Villages.Village v = Villages.nearest(level, pos, 40);
        if (v == null) return;
        Player p = e.getEntity();
        if (!p.isShiftKeyDown() && p instanceof net.minecraft.server.level.ServerPlayer sp
                && ServicePoints.openAtCounterCask(sp, pos, frame)) return;   // [shops-homes] the counter's screen: one way to buy
        if (frame.getTags().contains(StoreFloor.FRAME_TAG)) {      // [econ-store] the shop's own counter (StoreFloor)
            p.displayClientMessage(Component.literal(StoreFloor.playerBuys(level, v, p, frame.getItem(), pos)), true);
            return;
        }
        // A shop's counter sells; only the market's stalls buy what you bring.
        String said = frame.getTags().contains("mca_counter") ? buy(level, v, p, frame.getItem()) : deal(level, v, p, frame.getItem());
        p.displayClientMessage(Component.literal(said), true);
    }

    /**
     * A player at a stall: with goods the village buys in their hand, they sell a lot of
     * them; otherwise they buy a lot of what is on the counter, with coin from their pack.
     * Returns what to tell them.
     */
    public static String deal(ServerLevel level, Villages.Village v, Player p, ItemStack shown) {
        UUID id = v.id();
        Standing.Title title = Standing.of(id, p.getUUID(), level.getGameTime()).title();
        if (title == Standing.Title.OUTCAST) return "Nobody here will trade with you.";
        if (!EconomyEra.coin(id)) return Barter.atStall(level, v, p, shown);   // [eras] no coin here yet: goods for goods, or the commons
        boolean md = marketDay(id, level.getDayTime() / 24000L);
        ItemStack hand = p.getMainHandItem();
        // [econ-1a] Gold at the counter is struck into coin at the town's mint (free coinage): coin is made nowhere else.
        if (hand.is(Items.GOLD_INGOT) && MarketMaker.enabled() && p instanceof net.minecraft.server.level.ServerPlayer sp) return MarketMaker.mintForPlayer(level, v, sp);
        if (!hand.isEmpty() && !isCoin(hand)) {
            Good g = goodFor(hand);
            if (g == null) return "The village doesn't buy " + hand.getHoverName().getString() + ".";
            return sell(level, v, p, hand, g, md);
        }
        return buy(level, v, p, shown, Stockroom.Seller.MARKET);
    }

    /** [pa33b] Asking the price without buying (a player's assistant keeping to its spending limit). */
    private static final ThreadLocal<Boolean> QUOTE = ThreadLocal.withInitial(() -> false);

    /** [pa33b] What a lot of this would cost this player now, or -1 when it can't be bought (none to spare, not sold). */
    public static int quoteFor(ServerLevel level, Villages.Village v, Player p, ItemStack shown) {
        QUOTE.set(true);
        try {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(": (\\d+) ").matcher(buy(level, v, p, shown));
            return m.find() ? Integer.parseInt(m.group(1)) : -1;
        } finally {
            QUOTE.set(false);
        }
    }

    /** A player buys a lot of what is on a counter, with coin from their pack. Returns what to tell them. */
    public static String buy(ServerLevel level, Villages.Village v, Player p, ItemStack shown) {
        return buy(level, v, p, shown, Stockroom.sellerFor(shown));
    }

    /** As buy, at this seller's counter (for its books: Stockroom). */
    public static String buy(ServerLevel level, Villages.Village v, Player p, ItemStack shown, Stockroom.Seller seller) {
        UUID id = v.id();
        Standing.Title title = Standing.of(id, p.getUUID(), level.getGameTime()).title();
        if (title == Standing.Title.OUTCAST) return "Nobody here will trade with you.";
        if (Laws.banished(id, p.getUUID(), level.getDayTime() / 24000L)) return "You're banished from " + Villages.name(id) + ". Nobody will serve you.";
        String noCoin = EconomyEra.refusesCoin(id);                            // [eras] a town with no coin takes none
        if (noCoin != null) return noCoin;
        boolean md = marketDay(id, level.getDayTime() / 24000L);
        if (shown.isEmpty()) return "Nothing on this counter today.";
        Good g = Budget.goodFor(shown);
        if (g == null) return "That's not for sale.";
        // The very thing on the counter: this potion, this drink, this enchanted pick.
        Predicate<ItemStack> same = s -> ItemStack.isSameItemSameComponents(s, shown);
        String lot = lotName(g, shown);
        int stock = stock(level, id, same);
        if (stock < g.bundle()) {
            if (!p.isShiftKeyDown() && !QUOTE.get()) Stockroom.missed(level, id, seller, shown);       // a sale the shelf had not got  [pa33b] not for a quote
            return "They've not got " + lot + " to spare just now.";
        }
        // Its own needs first: the guards' swords and the larder's bread are not for sale (Budget).
        if (Budget.spare(level, id, shown) < g.bundle()) return "They can't spare " + lot + " — the village needs it itself just now.";
        int price = price(level, id, g, shown, stock, md);
        if (title == Standing.Title.UNWELCOME) price *= 2;
        else if (title.atLeast(Standing.Title.FRIEND)) price = Math.max(1, price - price / 10);
        if (Citizens.is(id, p.getUUID())) price = Math.max(1, price - Math.max(1, price / 10));   // a citizen's ten off
        price = Dealings.haggled(id, p.getUUID(), level.getDayTime() / 24000L, price);           // talked down today
        price = Math.max(price, leastLot(level, id, shown, g.bundle()));   // [market] never under the least: no buying to sell back
        if (p.isShiftKeyDown() || QUOTE.get()) return lot + ": " + price + coinWord(price) + ". Right-click to buy.";   // [pa33b] or a quote
        int coins = coinsHeld(p);
        if (coins < price) {
            return lot + " for " + price + coinWord(price) + ". You have " + coins + ".";
        }
        if (!TownWork.take(level, v, same, g.bundle())) return "They've not got that to spare just now.";
        payOut(p, price);
        Ledger.addCoins(id, price);
        CoinCensus.playerIn(id, price, p, PlayerFinance.Cat.PURCHASES, "at the market");         // [business-books]
        Economy.sold(id, price);
        Budget.forget(id);
        Stockroom.sold(level, id, seller, shown, g.bundle(), price);
        ItemStack bought = shown.copyWithCount(g.bundle());
        if (!p.getInventory().add(bought)) p.drop(bought, false);
        thanks(level, v, p);
        return "Bought " + lot + " for " + price + coinWord(price) + ".";
    }

    /** What a lot of this is called: "8 bread", or the thing's own name when it is one thing. */
    private static String lotName(Good g, ItemStack shown) {
        return g.bundle() > 1 ? g.bundle() + " " + g.name().toLowerCase() : shown.getHoverName().getString();
    }

    /** As price, at this village's counters: at the town's price today (PriceIndex: [econ-prices]), what its sellers
     *  make marked down when it is slow, and never sold for less than it cost (Stockroom). */
    public static int price(ServerLevel level, UUID village, Good g, ItemStack shown, int stock, boolean marketDay) {
        int p = sellPrice(level, village, g, shown, marketDay);
        if (shown.isEnchanted()) p *= ENCHANTED_ASK;
        p = (int) Math.max(1, Math.round(p * Craftsmanship.worth(shown)));
        return Math.max(leastLot(level, village, shown, g.bundle()), Stockroom.asked(level, village, shown, p, g.bundle()));   // [market]
    }

    /** A counter's price tag: what is on it and what a lot costs. */
    public static String[] tagLines(ServerLevel level, UUID village, ItemStack shown) {
        if (shown.isEmpty()) return new String[]{ "", "Sold out", "", "" };
        Good g = Budget.goodFor(shown);
        if (g == null) return new String[]{ "", "", "", "" };
        boolean md = marketDay(village, level.getDayTime() / 24000L);
        int p = price(level, village, g, shown, stock(level, village, s -> ItemStack.isSameItemSameComponents(s, shown)), md);
        String name = g.bundle() > 1 ? g.bundle() + " " + g.name() : shown.getHoverName().getString();
        String one = name, two = "";
        if (name.length() > 15) {
            int cut = name.lastIndexOf(' ', 15);
            if (cut <= 0) cut = 15;
            one = name.substring(0, cut).trim();
            two = name.substring(cut).trim();
            if (two.length() > 15) two = two.substring(0, 15);
        }
        // [econ-prices] Which way the price is going, under it, unless it is market day.
        int trend = PriceIndex.trend(village, shown);
        return new String[]{ one, two, p + coinWord(p), md ? "Market day!" : trend > 0 ? "\u2191 dearer" : trend < 0 ? "\u2193 cheaper" : "" };
    }

    /** [pa33] A player's assistant sells a lot of this (out of its own pack) for its player, who is paid: the market's
     *  own sale, the same price and the same books as a player at the stall. */
    public static String sellFor(ServerLevel level, Villages.Village v, Player p, ItemStack lot) {
        Good g = goodFor(lot);
        if (g == null) return "The village doesn't buy " + lot.getHoverName().getString() + ".";
        return sell(level, v, p, lot, g, marketDay(v.id(), level.getDayTime() / 24000L));
    }

    private static String sell(ServerLevel level, Villages.Village v, Player p, ItemStack hand, Good g, boolean md) {
        UUID id = v.id();
        if (hand.getCount() < g.bundle()) return "The village buys " + g.name().toLowerCase() + " by the " + g.bundle() + ".";
        if (hand.isDamaged()) return "Nobody here wants a worn " + hand.getHoverName().getString().toLowerCase() + ".";
        if (Services.given(id, p.getUUID(), level.getDayTime() / 24000L, hand.getItem()) > 0) {
            return "We gave you that this morning, friend — keep it, it's yours.";                  // [market] no gift sold back
        }
        // [market] Its price today, four fifths of it (a little more on market day), never over what it sells the thing
        // or its makings for: the one paying price (bidLot).
        int price = bidLot(level, id, hand, g.bundle());
        if (price <= 0) return "A lot of " + g.bundle() + " " + g.name().toLowerCase() + " isn't worth a coin to the village just now.";
        if (p.isShiftKeyDown()) return "The village would pay " + price + coinWord(price) + " for " + lotName(g, hand) + ".";
        if (Ledger.coins(id) < price) return "The village hasn't the coin to pay for that.";
        ItemStack lot = hand.copyWithCount(g.bundle());
        ItemStack left = intoStores(level, id, lot);
        int stored = g.bundle() - left.getCount();
        if (stored < g.bundle()) {
            // Not room for the whole lot: what went in comes back out.
            if (stored > 0) TownWork.take(level, v, s -> ItemStack.isSameItemSameComponents(s, lot), stored);
            return "The stores are full — they can't take any more just now.";
        }
        WorkBecame.brought(p, id, hand.copyWithCount(g.bundle()));          // [became99]
        hand.shrink(g.bundle());
        int paid = Ledger.takeCoins(id, price);
        CoinCensus.playerOut(id, paid, p, PlayerFinance.Cat.SALES, "sold at the market");         // [business-books]
        Businesses.storesIn(id, lot, g.bundle(), paid * 100L);         // [business-books] the stores' cost: what they paid for it
        Economy.spent(id, paid);
        ItemStack coins = new ItemStack(McAssistantMod.VILLAGE_COIN.get(), paid);
        if (!p.getInventory().add(coins)) p.drop(coins, false);
        thanks(level, v, p);
        return "Sold " + g.bundle() + " " + g.name().toLowerCase() + " for " + paid + coinWord(paid) + ".";
    }

    private static String coinWord(int n) {
        return n == 1 ? " coin" : " coins";
    }

    /**
     * Put a lot into the village's stores, the storehouse first. Returns what would not fit. Onto
     * the part stacks of the same in every store first, then into empty slots (Stacking): this used
     * to drop a lot into the first empty slot it came to, before a half stack of the same further
     * along, and filled chest after chest without topping up the one before.
     */
    public static ItemStack intoStores(ServerLevel level, UUID village, ItemStack stack) {
        if (TownLod.away(village)) return TownLod.store(village, stack);      // [scale] kept for the town's waking
        Economy.storesIn(village, stack);                                       // a maker's work, item by item
        List<BlockPos> stores = new ArrayList<>(Villages.storeChests(level, village));
        List<net.minecraft.world.Container> boxes = new ArrayList<>();
        int storehouse = -1;
        for (BlockPos p : stores) {
            if (!(level.getBlockEntity(p) instanceof net.minecraft.world.Container c)) continue;
            if (c instanceof com.jrpetty.mcassistant.block.StorehouseBlockEntity) storehouse = boxes.size();
            boxes.add(c);
        }
        int[] took = new int[boxes.size()];
        ItemStack left = Stacking.insert(boxes, stack, took);
        // What went into the storehouse is in its books (the stores' own dealings: a sale, a
        // maker's work, a caravan home, a gift).
        if (storehouse >= 0 && took[storehouse] > 0) Storekeeping.bookIn(level, village, null, stack, took[storehouse], false);
        // Every store full: another chest for it (Villages.growStores), rather than the ground.
        if (!left.isEmpty()) {
            BlockPos more = Villages.growStores(level, village);
            if (more != null && level.getBlockEntity(more) instanceof net.minecraft.world.Container c) {
                left = Stacking.insert(c, left);
            }
        }
        if (stack.getCount() > left.getCount()) MarketMaker.given(level, village, stack, stack.getCount() - left.getCount());   // [econ-1a]
        tallied(village, stack.getItem(), stack.getCount() - left.getCount());   // [lag442]
        return left;
    }

    /** Tests: a lot into the stores as a maker's work would go ([market] the hundred days). */
    public static ItemStack intoStoresForTests(ServerLevel level, UUID village, ItemStack stack) {
        return intoStores(level, village, stack);
    }

    /** The coin a player carries. */
    public static int coinsHeld(Player p) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (isCoin(s)) n += s.getCount();
        }
        return n;
    }

    static void payOut(Player p, int n) {
        for (int i = 0; i < p.getInventory().getContainerSize() && n > 0; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!isCoin(s)) continue;
            int k = Math.min(n, s.getCount());
            s.shrink(k);
            n -= k;
        }
        p.getInventory().setChanged();
    }

    /** Whoever is nearest the stall says thank you. */
    private static void thanks(ServerLevel level, Villages.Village v, Player p) {
        level.playSound(null, p.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.8F, 1.0F);
        VillageFolkEntity near = null;
        double best = 12.0 * 12.0;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || f.isSleeping()) continue;
            double d = f.distanceToSqr(p);
            if (d < best) { best = d; near = f; }
        }
        if (near != null) {
            String[] lines = { "Thank you kindly!", "A pleasure doing business.", "Come again!", "Mind how you go!" };
            near.say(lines[level.getRandom().nextInt(lines.length)]);
        }
    }
}
