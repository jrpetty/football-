package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.SiegeSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.BedItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * [commissions] Anything a trade can make, made to order: a sword from the smith, sixty-four stone bricks from the mason, a
 * trebuchet for the war, a chest for a new house, by whoever wants one: a player (for itself, its firm, as leader for the
 * town, or for the war), the council out of the treasury, a folk out of its purse, a firm out of its till.
 *
 * <p><b>What can be had.</b> Everything some trade makes: every thing the game has a recipe for (worked at the bench or
 * fired), and every one of the mod's things with a maker (Makers) — new things are in the catalogue the day they have a
 * recipe. Each is set to the trade that makes it (the smith the metal, the carpenter the timber, the mason the stone, the
 * tailor the cloth and the leather, the cook the food, the fletcher the bows and arrows, the smelter the glass and the
 * brick) and a shelf to browse it on.
 *
 * <p><b>Who makes it.</b> A folk of the trade, in its own afternoons; a firm of the trade, its hands at it; the town's
 * crafters (an open tender: whoever of the trade has the shortest queue when it is taken, else the town's hands); or a
 * player who takes a folk's order off the board and makes it itself.
 *
 * <p><b>The price</b>, line by line, before anything is agreed: the makings of its recipe at the stores' price today (less
 * what the customer brings); the maker's hours at its wage (its trade's going rate on its own hand's curve: JobWorth, with
 * {@link #RANK_PAY} for the ranks being built), quicker the better its hand; its margin, as its character runs; a firm's
 * share of its overheads; the rush premium; the carriage to a chest or a home; the town's sales tax and licence fee where a
 * policy sets them ({@link #FEES}); and the odd pennies up to the coin. The total is the sum of the lines, to the penny. A
 * deposit down (never less than the makings and the fees, so no maker buys a customer's iron out of its own purse), the
 * balance on delivery. Everything held is in the town's books (CoinCensus counts it) until it is spent.
 *
 * <p><b>The making.</b> The makings come from what the customer brought, then the stores (made up from what they hold if
 * need be: Bench), paid for at the price quoted into the market; what the stores lack goes on the town's wants board
 * (InputWants) and is bought in from the towns round about (TownImports). Then the hours at the bench, in the maker's working
 * day after the jobs ahead of it. An engine goes part by part: each part to the trade that makes it (the carpenter the
 * frames and the arm, the smith the axle, the tailor the sling), each a job of its own, put together by the lead maker once
 * they are all in. Made, it is marked with its maker's hand (Craftsmanship), the balance is taken, and it goes where it was
 * asked: into the customer's hands, its chest, its home or the town's stores. Nothing is handed over unpaid: a customer who
 * cannot find the balance leaves it with the maker, who sells it on after a week and keeps the deposit for its work.
 *
 * <p><b>Late and cancelled.</b> A day late, a twenty-fifth off the balance, a fifth at most, out of the maker's share. A
 * cancelled order pays the maker for the hours worked and hands the customer back the makings bought and brought and the
 * rest of its money.
 *
 * <p><b>War.</b> War orders come before the town's other work by the leader's decree, and a rush goes at double hours for
 * half the labour again. A town under siege loses work in its workshops. A town at war orders its arms and arrows here, and
 * the engines its own siege works cannot run to.
 *
 * <p><b>Reputation.</b> A maker's deliveries on time, late, and how good its work is, kept, and read by the folk choosing whom
 * to order from; a folk kept waiting long takes the maker before the leader.
 */
public final class Commissions {

    private Commissions() {}

    static final String BOOK = "commissions";

    // ------------------------------------------------------------------ the numbers

    /** The deposit as a part of the total, in the hundred (never less than the makings and the fees). */
    static final int DEPOSIT = 30;
    /** The rush premium on the labour, in the hundred; a firm's overheads on its labour. */
    static final int RUSH = 50, OVERHEADS = 8;
    /** A day late, so much off the balance in the hundred; the most. */
    static final int LATE_PER_DAY = 4, LATE_MOST = 20;
    /** Days a made thing waits for its balance before the maker sells it on. */
    static final int HOLD_DAYS = 7;
    /** A maker's hours a day at commissions: in its afternoons; on a priority (a rush, the war), its whole day and over. */
    static final double HOURS = 4, PRIORITY_HOURS = 8, MOST_HOURS = 10;
    /** The working day: from six (day time 0) to four (10000); on a priority to eight (14000). */
    static final int DAY_END = 10, PRIORITY_END = 14;
    /** A player who took an order off the board has this long past its day before it goes back to the trade. */
    static final int PLAYER_GRACE = 3;
    /** The most of one thing in one order. */
    public static final int MOST = 512;

    /** [careers] A folk's pay against its trade's rate for its rank: [glue5] its rank's pay (Careers.payFactor, as JobWorth pays it),
     *  so an apprentice's hour comes cheaper than a journeyman's, and a master's or a foreman's dearer. */
    static final java.util.function.ToDoubleFunction<VillageFolkEntity> RANKS = Careers::payFactor;
    public static volatile java.util.function.ToDoubleFunction<VillageFolkEntity> RANK_PAY = RANKS;

    /** [policy] The town's fees on a commission: a sales tax in the hundred and a licence fee in pennies. Nought until a policy sets them. */
    public interface FeePolicy {
        int salesTaxPercent(UUID village);

        long licencePence(UUID village);
    }

    /**
     * [glue5] The fees as the town's book of policies has them (PolicyBook, Policies): the sales tax at its rate, as every private
     * counter charges it (Policies.salesTax), and the trade licence's day (a seventh of the week's licence every firm pays) for a
     * maker who holds none of its own; nothing where the Lab's taxes are not in force (CivicLand.live), as at the counters.
     */
    static final FeePolicy BOOK_FEES = new FeePolicy() {
        @Override public int salesTaxPercent(UUID village) { return CivicLand.live() ? Math.max(0, Math.min(50, Policies.v(village, "tax.sales"))) : 0; }

        @Override public long licencePence(UUID village) { return CivicLand.live() ? Math.max(0, Policies.v(village, "licence")) * 100L / 7 : 0; }
    };
    public static volatile FeePolicy FEES = BOOK_FEES;

    static long noteNum(UUID village, String key) {
        String s = com.jrpetty.mcassistant.village.Ledger.note(village, key);
        if (s == null || s.isEmpty()) return 0;
        try { return Long.parseLong(s.trim()); } catch (NumberFormatException e) { return 0; }
    }

    // ------------------------------------------------------------------ the trades

    /** The trades a thing is made by: who does it among the folk, and the firms of it. */
    public enum Trade {
        SMITH("the smith", "smith", AssistantEntity.StationTask.SMITH),
        CARPENTER("the carpenter", "carpenter", AssistantEntity.StationTask.SHOP, AssistantEntity.StationTask.WOOD),
        MASON("the mason", "mason", AssistantEntity.StationTask.MINE),
        TAILOR("the tailor", "tailor", AssistantEntity.StationTask.TAILOR),
        COOK("the cook", "cook", AssistantEntity.StationTask.COOK),
        FLETCHER("the fletcher", "fletcher", AssistantEntity.StationTask.FLETCHER),
        BREWER("the brewer", "brewer", AssistantEntity.StationTask.BREW),
        SMELTER("the smelter", "smelter", AssistantEntity.StationTask.SMELT),
        GENERAL("the shop's workshop", "joiner", AssistantEntity.StationTask.SHOP);

        public final String words, noun;
        public final AssistantEntity.StationTask[] tasks;

        Trade(String words, String noun, AssistantEntity.StationTask... tasks) {
            this.words = words;
            this.noun = noun;
            this.tasks = tasks;
        }

        public boolean is(AssistantEntity.StationTask t) {
            for (AssistantEntity.StationTask x : tasks) if (x == t) return true;
            return false;
        }

        /** The trade a Makers line names ("the smith (else the shop's workshop)"): its first trade word. */
        static Trade named(String who) {
            String w = who.toLowerCase(Locale.ROOT);
            int best = Integer.MAX_VALUE;
            Trade out = GENERAL;
            String[][] words = { { "smith", "SMITH" }, { "tailor", "TAILOR" }, { "healer", "TAILOR" }, { "cook", "COOK" }, { "kitchen", "COOK" },
                { "brewer", "BREWER" }, { "carpenter", "CARPENTER" }, { "joiner", "CARPENTER" }, { "woodcutter", "CARPENTER" },
                { "shipwright", "CARPENTER" }, { "builders", "CARPENTER" }, { "mason", "MASON" }, { "fletcher", "FLETCHER" },
                { "potter", "SMELTER" }, { "farmer", "GENERAL" } };
            for (String[] p : words) {
                int at = w.indexOf(p[0]);
                if (at >= 0 && at < best) { best = at; out = valueOf(p[1]); }
            }
            return out;
        }
    }

    /** The shelves of the catalogue. */
    public enum Shelf {
        TOOLS("Tools", Items.IRON_PICKAXE), ARMOUR("Armour", Items.IRON_CHESTPLATE), ARMS("Arms", Items.IRON_SWORD),
        SIEGE("Siege", Items.TNT), FURNITURE("Furniture", Items.CHEST), BUILDING("Building", Items.STONE_BRICKS),
        FOOD("Food", Items.BREAD), CLOTH("Cloth", Items.WHITE_BANNER), SHIPS("Ships", Items.OAK_BOAT),
        TOWN("The town's things", Items.WRITABLE_BOOK), OTHER("Other", Items.COMPARATOR);

        public final String words;
        public final Item icon;

        Shelf(String words, Item icon) {
            this.words = words;
            this.icon = icon;
        }
    }

    /** One thing in the catalogue: what, its trade and shelf, whether it can be ordered, and why not. */
    public record Entry(Item item, Trade trade, Shelf shelf, boolean orderable, String why) {
        public String name() {
            return new ItemStack(item).getHoverName().getString();
        }

        public String id() {
            return BuiltInRegistries.ITEM.getKey(item).toString();
        }
    }

    // ------------------------------------------------------------------ the catalogue

    @Nullable private static Object catalogueKey;
    private static List<Entry> catalogue = List.of();
    private static Map<Item, Entry> byItem = Map.of();

    /** Everything that can be had made, the mod's own first, then the game's, by name. Worked out once a recipe book. */
    public static synchronized List<Entry> catalogue(ServerLevel level) {
        Object key = level.getRecipeManager();
        if (key == catalogueKey) return catalogue;
        List<Entry> mod = new ArrayList<>(), game = new ArrayList<>();
        Map<Item, Entry> map = new LinkedHashMap<>();
        Set<String> said = new LinkedHashSet<>(Makers.all().keySet());
        for (String name : said) {
            Item it = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, name));
            if (it == Items.AIR || map.containsKey(it)) continue;
            Entry e = entryFor(level, it);
            map.put(it, e);
            mod.add(e);
        }
        for (Item it : BuiltInRegistries.ITEM) {
            if (map.containsKey(it) || it == Items.AIR) continue;
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(it);
            if (McAssistantMod.MODID.equals(id.getNamespace()) && Makers.of(it).isEmpty()) continue;   // nobody says who makes it
            if (way(level, it) == null) continue;
            Entry e = entryFor(level, it);
            map.put(it, e);
            game.add(e);
        }
        game.sort(Comparator.comparing(Entry::name));
        List<Entry> all = new ArrayList<>(mod);
        all.addAll(game);
        catalogue = List.copyOf(all);
        byItem = map;
        catalogueKey = key;
        return catalogue;
    }

    /** The catalogue's word on this thing, or null if no trade makes it. */
    @Nullable
    public static Entry entry(ServerLevel level, Item it) {
        catalogue(level);
        return byItem.get(it);
    }

    static Entry entryFor(ServerLevel level, Item it) {
        Trade t = tradeOf(it);
        Shelf s = shelfOf(it);
        String why = "";
        if (Makers.unmade(it) != null) why = "nobody makes it: " + Makers.unmade(it);
        else if (Makers.uncrafted(it) != null) why = "it isn't made at a bench: " + Makers.uncrafted(it);
        else if (way(level, it) == null) why = "there's no recipe anybody here could follow for it";
        return new Entry(it, t, s, why.isEmpty(), why);
    }

    static boolean armour(String p) {
        return p.endsWith("_helmet") || p.endsWith("_chestplate") || p.endsWith("_leggings") || p.endsWith("_boots");
    }

    /** The trade that makes it. */
    public static Trade tradeOf(Item it) {
        List<Makers.Maker> said = Makers.of(it);
        if (!said.isEmpty()) return Trade.named(said.get(0).who());
        String p = BuiltInRegistries.ITEM.getKey(it).getPath();
        if (it instanceof BowItem || it instanceof CrossbowItem || p.contains("arrow") || it == Items.FISHING_ROD) return Trade.FLETCHER;
        if (p.startsWith("leather_") || it instanceof BannerItem || it instanceof BedItem || p.contains("wool") || p.contains("carpet")
            || p.equals("book") || p.equals("item_frame") || p.equals("saddle") || p.equals("lead") || p.equals("string")) return Trade.TAILOR;
        if (it.components().has(net.minecraft.core.component.DataComponents.FOOD) || p.equals("cake") || p.equals("sugar")) return Trade.COOK;
        if (p.startsWith("iron_") || p.startsWith("golden_") || p.startsWith("diamond_") || p.startsWith("netherite_") || p.startsWith("chainmail_")
            || it instanceof ShieldItem || it instanceof ArmorItem || it instanceof SwordItem || it instanceof DiggerItem
            || p.equals("anvil") || p.equals("bucket") || p.equals("shears") || p.contains("rail") || p.equals("chain") || p.contains("lantern")
            || p.equals("cauldron") || p.equals("hopper") || p.contains("minecart") || p.equals("compass") || p.equals("clock")
            || p.endsWith("_ingot") || p.endsWith("_nugget") || p.equals("flint_and_steel") || p.equals("smithing_table")) return Trade.SMITH;
        if (it instanceof BlockItem bi) {
            Block b = bi.getBlock();
            if (b.defaultBlockState().is(net.minecraft.tags.BlockTags.PLANKS) || b.defaultBlockState().is(net.minecraft.tags.BlockTags.LOGS)
                || b.defaultBlockState().is(net.minecraft.tags.BlockTags.WOODEN_STAIRS) || b.defaultBlockState().is(net.minecraft.tags.BlockTags.WOODEN_SLABS)
                || b.defaultBlockState().is(net.minecraft.tags.BlockTags.WOODEN_FENCES) || b.defaultBlockState().is(net.minecraft.tags.BlockTags.WOODEN_DOORS)
                || b.defaultBlockState().is(net.minecraft.tags.BlockTags.FENCE_GATES) || b.defaultBlockState().is(net.minecraft.tags.BlockTags.WOODEN_TRAPDOORS)
                || p.contains("chest") || p.contains("barrel") || p.contains("bookshelf") || p.contains("crafting_table") || p.contains("ladder")
                || p.contains("sign") || p.contains("loom") || p.contains("lectern") || p.contains("composter")) return Trade.CARPENTER;
            if (p.contains("glass") || p.contains("terracotta") || p.equals("bricks") || p.contains("brick_") || p.equals("brick")) return Trade.SMELTER;
            if (p.contains("stone") || p.contains("deepslate") || p.contains("granite") || p.contains("diorite") || p.contains("andesite")
                || p.contains("brick") || p.contains("tuff") || p.contains("sandstone") || p.contains("quartz") || p.contains("prismarine")
                || p.contains("blackstone") || p.contains("basalt") || p.contains("furnace") || p.contains("smoker")) return Trade.MASON;
        }
        if (it instanceof BoatItem || p.contains("stick")) return Trade.CARPENTER;
        if (p.contains("glass") || p.equals("brick")) return Trade.SMELTER;
        return Trade.GENERAL;
    }

    /** The shelf it is on. */
    public static Shelf shelfOf(Item it) {
        String p = BuiltInRegistries.ITEM.getKey(it).getPath();
        boolean mod = McAssistantMod.MODID.equals(BuiltInRegistries.ITEM.getKey(it).getNamespace());
        for (SiegeSpec.Part part : SiegeSpec.Part.values()) if (part.id().equals(p)) return Shelf.SIEGE;
        if (mod && (p.equals("trebuchet") || p.equals("mangonel") || p.equals("ballista") || p.equals("battering_ram") || p.equals("cannon")
            || p.equals("siege_stone") || p.equals("ballista_bolt") || p.equals("cannonball") || p.equals("fire_pot"))) return Shelf.SIEGE;
        if (mod && (p.equals("ship_wheel") || p.equals("furled_sail") || p.equals("anchor") || p.equals("masthead") || p.equals("cargo_crane")
            || p.equals("harbour_lamp") || p.equals("fishing_net"))) return Shelf.SHIPS;
        if (it instanceof BoatItem) return Shelf.SHIPS;
        if (it instanceof ArmorItem || armour(p) || it instanceof ShieldItem || p.contains("horse_armor")) return Shelf.ARMOUR;
        if (it instanceof SwordItem || it instanceof BowItem || it instanceof CrossbowItem || p.contains("arrow") || p.equals("tnt")
            || p.equals("mace") || p.equals("war_horn") || p.equals("war_banner")) return Shelf.ARMS;
        if (it instanceof DiggerItem || p.equals("shears") || p.equals("fishing_rod") || p.equals("bucket") || p.equals("flint_and_steel")
            || p.equals("compass") || p.equals("clock") || p.equals("spyglass") || p.equals("brush") || p.equals("felling_saw")
            || p.equals("reinforced_pickaxe") || p.equals("rope_coil") || p.equals("ore_sack") || p.equals("pit_prop")) return Shelf.TOOLS;
        if (it.components().has(net.minecraft.core.component.DataComponents.FOOD) || p.equals("cake")) return Shelf.FOOD;
        if (it instanceof BannerItem || p.contains("wool") || p.contains("carpet") || p.startsWith("leather") || p.equals("string")
            || (mod && Trade.named(Makers.of(it).isEmpty() ? "" : Makers.of(it).get(0).who()) == Trade.TAILOR)) return Shelf.CLOTH;
        if (mod) return Shelf.TOWN;
        if (it instanceof BedItem || p.contains("chest") || p.contains("barrel") || p.contains("bookshelf") || p.contains("lantern")
            || p.contains("candle") || p.contains("flower_pot") || p.contains("painting") || p.contains("item_frame") || p.contains("lectern")
            || p.contains("crafting_table") || p.contains("furnace") || p.contains("smoker") || p.contains("anvil") || p.contains("loom")
            || p.contains("cauldron") || p.contains("campfire") || p.contains("torch") || p.contains("sign") || p.contains("armor_stand")
            || p.contains("jukebox") || p.contains("bell") || p.contains("cartography") || p.contains("grindstone") || p.contains("stonecutter")) return Shelf.FURNITURE;
        if (it instanceof BlockItem bi) {
            Block b = bi.getBlock();
            if (b instanceof StairBlock || b instanceof SlabBlock || b instanceof WallBlock || !(b instanceof EntityBlock)) return Shelf.BUILDING;
        }
        return Shelf.OTHER;
    }

    // ------------------------------------------------------------------ the recipe and its makings

    /** The way it is made: its own recipe if it has one, else the first; at the bench before the fire. */
    @Nullable
    static RecipeBook.Way way(ServerLevel level, Item it) {
        List<RecipeBook.Way> ways = RecipeBook.waysFor(level, it);
        if (ways.isEmpty()) return null;
        RecipeBook.Way best = null;
        for (RecipeBook.Way w : ways) {
            if (w.fire() == RecipeBook.Fire.SMITHING) continue;
            if (best == null || w.canonical() && !best.canonical() || w.canonical() == best.canonical() && best.fire() != RecipeBook.Fire.NONE && w.fire() == RecipeBook.Fire.NONE) best = w;
        }
        return best == null ? ways.get(0) : best;
    }

    /** One line of makings: what will do (the kinds), how many, at so many pennies each; a part made by another trade if {@code part}. */
    public record Making(List<Item> kinds, int need, long unit, String words, @Nullable SiegeSpec.Part part) {
        public long total() {
            return unit * need;
        }

        public Item sample() {
            return kinds.isEmpty() ? Items.AIR : kinds.get(0);
        }
    }

    /** The siege part this item is, or null. */
    @Nullable
    static SiegeSpec.Part partOf(Item it) {
        String p = BuiltInRegistries.ITEM.getKey(it).getPath();
        if (!McAssistantMod.MODID.equals(BuiltInRegistries.ITEM.getKey(it).getNamespace())) return null;
        for (SiegeSpec.Part part : SiegeSpec.Part.values()) if (part.id().equals(p)) return part;
        return null;
    }

    /** The pennies one of this costs at the stores today (the market's ask once it is open). */
    static long unitPence(ServerLevel level, UUID village, Item it) {
        return Math.max(1, Math.round(BuildOrders.unit(level, village, it) * 100.0));
    }

    /** What so many of this is made of, by its recipe: the makings for the makings needed (a recipe of four made four at a time). */
    static List<Making> makings(ServerLevel level, UUID village, Item it, int count) {
        RecipeBook.Way w = way(level, it);
        if (w == null) return List.of();
        int crafts = (int) Math.ceil(count / (double) Math.max(1, w.yield()));
        List<Making> out = new ArrayList<>();
        for (RecipeBook.Part p : w.parts()) {
            List<Item> kinds = new ArrayList<>();
            for (ItemStack s : p.ingredient().getItems()) if (!kinds.contains(s.getItem())) kinds.add(s.getItem());
            if (kinds.isEmpty()) continue;
            long unit = Long.MAX_VALUE;
            Item cheapest = kinds.get(0);
            for (int i = 0; i < Math.min(8, kinds.size()); i++) {
                long u = unitPence(level, village, kinds.get(i));
                if (u < unit) { unit = u; cheapest = kinds.get(i); }
            }
            kinds.remove(cheapest);
            kinds.add(0, cheapest);
            int need = p.count() * crafts;
            SiegeSpec.Part part = partOf(cheapest);
            out.add(new Making(List.copyOf(kinds), need, unit, Bench.words(cheapest, need), part));
        }
        if (w.fire() != RecipeBook.Fire.NONE && w.fire() != RecipeBook.Fire.CAMPFIRE) {
            int coal = (int) Math.ceil(crafts / 8.0);
            out.add(new Making(List.of(Items.COAL, Items.CHARCOAL), coal, unitPence(level, village, Items.COAL), Bench.words(Items.COAL, coal) + " (the fire)", null));
        }
        return out;
    }

    /** Minutes at the bench for so many, by a hand of the usual pace: the crafts it takes, each as many minutes as it has makings. */
    static double minutes(ServerLevel level, Item it, int count) {
        RecipeBook.Way w = way(level, it);
        if (w == null) return 30;
        int crafts = (int) Math.ceil(count / (double) Math.max(1, w.yield()));
        int pieces = 0;
        for (RecipeBook.Part p : w.parts()) pieces += p.count();
        double each = w.fire() == RecipeBook.Fire.NONE ? 6 + 3 * pieces + Craftsmanship.rung(it) / 2.0 : 2.5;
        if (partOf(it) != null) each += 30;
        if (SiegeSpec.Engine.values().length > 0 && engineOf(it) != null) each += 120;   // putting an engine together
        return crafts * each + (w.fire() == RecipeBook.Fire.NONE ? 0 : 10);
    }

    @Nullable
    static SiegeSpec.Engine engineOf(Item it) {
        for (SiegeSpec.Engine k : SiegeSpec.Engine.values()) {
            if (com.jrpetty.mcassistant.entity.siege.SiegeRegistry.engineItem(k) == it) return k;
        }
        return null;
    }

    /** A hand's pace against the usual: three fifths for a beginner, half as much again and more for a master. */
    static double pace(int skill) {
        return Math.min(1.6, 0.6 + Math.max(0, skill) / 50.0);
    }

    // ------------------------------------------------------------------ makers

    /** Who could make it: a folk, a firm, the town's crafters (a tender), or a player. Live, not saved. */
    public record Maker(String kind, String id, String name, Trade trade, int skill, double hoursADay, @Nullable VillageFolkEntity folk,
                        @Nullable Business firm) {
        public String key() {
            return kind + ":" + id;
        }

        public String words() {
            return switch (kind) {
                case "folk" -> name + ", " + trade.noun + ", level " + skill;
                case "firm" -> name + " (" + trade.noun + "s)";
                case "player" -> name + " (a player)";
                default -> "the town's crafters (whoever of the trade is freest)";
            };
        }
    }

    /** Every maker of this trade in the town: its folk of the trade, its firms of it, and the town's crafters. */
    public static List<Maker> makers(ServerLevel level, UUID village, Trade t) {
        List<Maker> out = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || !f.isAlive() || f.isBaby()) continue;
            if (!t.is(f.stationTask())) continue;
            out.add(folkMaker(f, t));
        }
        for (Business b : Businesses.all(village)) {
            if (!b.open || b.mirror() || b.town()) continue;
            if (!firmOf(village, b, t)) continue;
            List<VillageFolkEntity> staff = Businesses.staff(village, b);
            if (staff.isEmpty()) continue;
            int best = 0;
            for (VillageFolkEntity f : staff) best = Math.max(best, f.veteranLevel());
            out.add(new Maker("firm", b.id, b.name, t, best, HOURS * Math.min(3, staff.size()), null, b));
        }
        out.add(townMaker(level, village, t));
        return out;
    }

    static Maker folkMaker(VillageFolkEntity f, Trade t) {
        return new Maker("folk", f.getUUID().toString(), f.displayNameCap(), t, f.veteranLevel(), HOURS, f, null);
    }

    /** The town's crafters: priced at the best hand of the trade (else the town's hands, at a beginner's pace). */
    static Maker townMaker(ServerLevel level, UUID village, Trade t) {
        int best = 0;
        int n = 0;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (a instanceof VillageFolkEntity f && f.isAlive() && !f.isBaby() && t.is(f.stationTask())) { best = Math.max(best, f.veteranLevel()); n++; }
        }
        return new Maker("town", "crafters/" + t.name().toLowerCase(Locale.ROOT), "The town's crafters", t, best, HOURS * Math.max(1, Math.min(2, n)), null, null);
    }

    /** Is this firm a maker of this trade (its kind's work, or the town business of the trade)? */
    static boolean firmOf(UUID village, Business b, Trade t) {
        if (Enterprise.isFirm(b)) {
            BusinessTypes.BusinessType k = Enterprise.kindOf(village, b);
            return k != null && !k.resells() && t.is(k.work());
        }
        return switch (b.type) {
            case SMITHY -> t == Trade.SMITH;
            case TAILOR -> t == Trade.TAILOR;
            case FLETCHER -> t == Trade.FLETCHER;
            case BREWERY -> t == Trade.BREWER;
            case BAKERY, CAFE -> t == Trade.COOK;
            default -> false;
        };
    }

    /** The maker named by its key ("folk:uuid", "firm:id", "town:crafters", "player:uuid"), as it is now. */
    @Nullable
    static Maker maker(ServerLevel level, UUID village, String key, Trade t) {
        int c = key.indexOf(':');
        if (c < 0) return null;
        String kind = key.substring(0, c), id = key.substring(c + 1);
        switch (kind) {
            case "folk" -> {
                VillageFolkEntity f = findFolk(village, id);
                return f == null ? null : folkMaker(f, t);
            }
            case "firm" -> {
                Business b = Businesses.of(village, id);
                if (b == null || !b.open) return null;
                List<VillageFolkEntity> staff = Businesses.staff(village, b);
                int best = 0;
                for (VillageFolkEntity f : staff) best = Math.max(best, f.veteranLevel());
                return new Maker("firm", b.id, b.name, t, best, HOURS * Math.max(1, Math.min(3, staff.size())), null, b);
            }
            case "town" -> { return townMaker(level, village, t); }
            case "player" -> {
                ServerPlayer p = level.getServer() == null ? null : level.getServer().getPlayerList().getPlayer(UUID.fromString(id));
                return new Maker("player", id, p == null ? "a player" : p.getGameProfile().getName(), t, 0, 0, null, null);
            }
            default -> { return null; }
        }
    }

    /** A maker asked for by name (the talk menu, a firm's counter), with the trade it works. */
    @Nullable
    public static Maker asked(ServerLevel level, UUID village, String key) {
        Trade t = Trade.GENERAL;
        if (key.startsWith("folk:")) {
            VillageFolkEntity f = findFolk(village, key.substring(5));
            if (f != null) for (Trade x : Trade.values()) if (x != Trade.GENERAL && x.is(f.stationTask())) { t = x; break; }
        } else if (key.startsWith("firm:")) {
            Business b = Businesses.of(village, key.substring(5));
            if (b != null) for (Trade x : Trade.values()) if (firmOf(village, b, x)) { t = x; break; }
        }
        return maker(level, village, key, t);
    }

    @Nullable
    static VillageFolkEntity findFolk(UUID village, String id) {
        for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity f && f.getUUID().toString().equals(id) && f.isAlive()) return f;
        return null;
    }

    /** A maker's margin, in the hundred, as its character runs (a firm its own markup; the town a tenth). */
    static int marginPercent(UUID village, Maker m) {
        int pct = 12;
        if (m.folk() != null) {
            for (Temperament.Mark k : Temperament.marks(m.folk())) {
                pct += switch (k) {
                    case AMBITIOUS, SHREWD -> 4;
                    case SPENDTHRIFT, QUARRELSOME -> 2;
                    case THRIFTY -> 1;
                    case WELL_LIKED, EASYGOING -> -3;
                    case TIMID -> -2;
                    default -> 0;
                };
            }
        } else if (m.firm() != null) pct = (int) Math.round(Math.max(0.05, Math.min(0.6, m.firm().markup)) * 40);
        else if (m.kind().equals("town")) pct = 10;
        if (reputation(village, m.key()) >= 80) pct += 3;                 // a maker in demand knows it
        return Math.max(4, Math.min(30, pct));
    }

    /** A maker's hour, in pennies: its trade's going day over the working day, on its own hand's curve, at its rank. */
    static long hourPence(UUID village, Maker m) {
        AssistantEntity.StationTask t = m.trade().tasks[0];
        double day = Math.max(1, JobWorth.rate(t, village));
        double hand = JobWorth.skillCurve(m.skill());
        double rank = m.folk() == null ? 1.0 : Math.max(0.5, RANK_PAY.applyAsDouble(m.folk()));
        double paid = Math.max(day * hand * rank, LabourMarket.minimumWage(village));   // [glue5] never under the minimum wage's day
        return Math.max(5, Math.round(paid / DAY_END * 100.0));
    }

    // ------------------------------------------------------------------ the quote

    /** Who pays: a player, a folk, a firm, the town (public works), the war (the treasury on a war footing). */
    public enum Payer { PLAYER, FOLK, FIRM, TOWN, WAR }

    /** Where it goes: handed over (picked up), the chest by the customer, its home, the town's stores, into its own hands (a folk),
     *  into the ground with the dead it was made for (a coffin). */
    public enum Delivery { PICKUP, CHEST, HOME, STORES, SELF, GRAVE }

    /** What the customer asks for. */
    public static final class Ask {
        public Item item = Items.AIR;
        public int count = 1;
        public boolean bring;             // the customer brings what makings it carries
        public boolean rush;
        public Delivery delivery = Delivery.PICKUP;
        @Nullable public BlockPos chest;
        /** Whom it is for when that isn't the payer (a coffin's dead, a soldier's arms), in words; "" for the payer itself. */
        public String forWhom = "";
        public Payer payer = Payer.PLAYER;
        public String payerId = "", payerName = "";
        /** What the customer carries toward the makings (counted, not yet taken). */
        public Map<Item, Integer> carried = new LinkedHashMap<>();
    }

    /** A worked-out price from one maker, line by line, and when. */
    public static final class Quote {
        public UUID village;
        public Item item = Items.AIR;
        public int count;
        public Maker maker;
        public boolean ok = true;
        public String why = "";
        public List<Making> makings = new ArrayList<>();
        public Map<Item, Integer> supplied = new LinkedHashMap<>();
        public long materials, labour, margin, overhead, rush, carriage, tax, licence, rounding;
        /** Of the rounding, the pennies that go to the town (the rest bring the maker's share to the coin). */
        public long roundTown;
        public int marginPct, taxPct, grade;
        public double hours, rate, queueHours, waitDays, days;
        public int total, deposit, balance, priority, reputation;
        /** The parts (an engine): each its trade, maker and price; their totals are in the lines above. */
        public List<Quote> parts = new ArrayList<>();
        public Ask ask;

        public long sumPence() {
            return materials + labour + margin + overhead + rush + carriage + tax + licence + rounding;
        }

        public String gradeWords() {
            return Craftsmanship.Grade.values()[Math.max(0, Math.min(4, grade))].words;
        }

        /** The price, every line, as the screen shows it. */
        public List<String> lines() {
            List<String> out = new ArrayList<>();
            for (Making m : makings) {
                int brought = supplied.getOrDefault(m.sample(), 0);
                if (m.part() != null) { out.add("Part: " + m.words() + ", made by " + m.part().who + " (its makings, hours and margin in the lines below)"); continue; }
                out.add("Makings: " + m.words() + " at " + Businesses.pence(m.unit()) + " each" + (brought > 0 ? ", " + brought + " brought by you" : "")
                    + " = " + Businesses.pence(m.unit() * Math.max(0, m.need() - brought)));
            }
            out.add("Labour: " + String.format(Locale.ROOT, "%.1f", hours) + " h at " + Businesses.pence((long) rate) + " an hour = " + Businesses.pence(labour));
            if (!parts.isEmpty()) out.add("  (the parts' labour, margins and makings are in these lines: " + parts.size() + " jobs)");
            out.add("Margin: " + marginPct + "% = " + Businesses.pence(margin));
            if (overhead > 0) out.add("The firm's overheads: " + Businesses.pence(overhead));
            if (rush > 0) out.add("Rush: half the labour again = " + Businesses.pence(rush));
            if (carriage > 0) out.add("Carriage: " + Businesses.pence(carriage));
            if (tax > 0) out.add("Sales tax: " + taxPct + "% = " + Businesses.pence(tax));
            if (licence > 0) out.add("The town's licence fee: " + Businesses.pence(licence));
            if (rounding > 0) out.add("To the coin: " + Businesses.pence(rounding));
            out.add("Total: " + total + "c (" + deposit + "c down, " + balance + "c on delivery)");
            return out;
        }
    }

    /** The open jobs a maker has, the war's first, then the rushes, then as placed. */
    static List<CompoundTag> queue(UUID village, String makerKey) {
        List<CompoundTag> out = new ArrayList<>();
        for (CompoundTag j : jobs(village)) {
            if (!j.getString("status").equals("open") || !j.getString("maker").equals(makerKey)) continue;
            out.add(j);
        }
        out.sort(order(village));
        return out;
    }

    static Comparator<CompoundTag> order(UUID village) {
        boolean decree = warFirst(village);
        return Comparator.comparingInt((CompoundTag j) -> -(decree ? j.getInt("priority") : Math.min(1, j.getInt("priority")))).thenComparingInt(j -> j.getInt("n"));
    }

    /** Hours of work ahead of a new job of this priority on a maker's bench. */
    static double ahead(UUID village, String makerKey, int priority) {
        double h = 0;
        for (CompoundTag j : queue(village, makerKey)) if (j.getInt("priority") >= priority) h += Math.max(0, j.getDouble("hours") - j.getDouble("worked"));
        return h;
    }

    /** Price it: so many of this, from this maker, as the customer asks. */
    public static Quote quote(ServerLevel level, UUID village, Ask ask, Maker m) {
        Quote q = new Quote();
        q.village = village;
        q.item = ask.item;
        q.count = Math.max(1, Math.min(MOST, ask.count));
        q.maker = m;
        q.ask = ask;
        Entry e = entry(level, ask.item);
        if (e == null || !e.orderable()) {
            q.ok = false;
            q.why = e == null ? "nobody here makes that" : e.why();
            return q;
        }
        if (!m.kind().equals("player") && !m.kind().equals("town") && !Craftsmanship.canMake(m.skill(), ask.item)) {
            q.ok = false;
            q.why = "it's level " + Craftsmanship.rung(ask.item) + " work and " + m.name() + "'s hand is level " + m.skill();
        }
        q.priority = ask.payer == Payer.WAR ? 2 : ask.rush ? 1 : 0;
        q.grade = Craftsmanship.grade(m.skill()).ordinal();
        q.reputation = reputation(village, m.key());
        q.makings = makings(level, village, ask.item, q.count);
        q.rate = hourPence(village, m);
        q.hours = minutes(level, ask.item, q.count) / 60.0 / pace(m.skill());
        long mat = 0;
        Map<Item, Integer> left = new LinkedHashMap<>(ask.bring ? ask.carried : Map.of());
        double partDays = 0;
        for (Making mk : q.makings) {
            if (mk.part() != null) {
                // An engine's part: a job for its own trade, priced by its own maker.
                Ask pa = new Ask();
                pa.item = mk.sample();
                pa.count = mk.need();
                pa.payer = ask.payer;
                pa.rush = ask.rush;
                Trade pt = Trade.named(mk.part().who);
                Maker pm = pt == m.trade() ? m : best(level, village, pt);
                Quote pq = quote(level, village, pa, pm);
                q.parts.add(pq);
                mat += pq.materials;
                q.labour += pq.labour;
                q.margin += pq.margin;
                q.overhead += pq.overhead;
                q.rush += pq.rush;
                partDays = Math.max(partDays, pq.days);
                if (!pq.ok && q.ok) { q.ok = false; q.why = "the " + mk.part().title.toLowerCase(Locale.ROOT) + ": " + pq.why; }
                continue;
            }
            int brought = 0;
            for (Item k : mk.kinds()) {
                int have = left.getOrDefault(k, 0);
                int take = Math.min(have, mk.need() - brought);
                if (take > 0) { brought += take; left.put(k, have - take); }
            }
            if (brought > 0) q.supplied.merge(mk.sample(), brought, Integer::sum);
            mat += mk.unit() * (mk.need() - brought);
        }
        q.materials = mat;
        long ownLabour = Math.round(q.hours * q.rate);
        q.labour += ownLabour;
        q.marginPct = marginPercent(village, m);
        q.margin += Math.round((mat + ownLabour) * q.marginPct / 100.0);
        if (m.firm() != null) q.overhead += Math.round(ownLabour * OVERHEADS / 100.0);
        if (ask.rush) q.rush += Math.round(ownLabour * RUSH / 100.0);
        if (ask.delivery == Delivery.CHEST || ask.delivery == Delivery.HOME) q.carriage = 100 + 50L * (q.count / 64);
        boolean town = m.kind().equals("town");                          // [glue5] the town's own crews charge no tax on themselves
        q.taxPct = town ? 0 : FEES.salesTaxPercent(village);
        q.tax = Math.round((q.materials + q.labour + q.margin + q.overhead + q.rush) * q.taxPct / 100.0);
        q.licence = town || m.firm() != null ? 0 : FEES.licencePence(village);   // a firm pays its week's licence already
        long sum = q.materials + q.labour + q.margin + q.overhead + q.rush + q.carriage + q.tax + q.licence;
        // To the coin: a folk's purse (a player's pack) holds no pennies, so the maker's share goes up to the coin first, and
        // whatever then brings the total to the coin goes to the town with its fees (a firm's till takes pennies as they come).
        long share = q.labour + q.margin + q.overhead + q.rush;
        long toMaker = m.firm() == null ? Math.floorMod(-share, 100L) : 0;
        q.total = (int) ((sum + toMaker + 99) / 100);
        q.rounding = q.total * 100L - sum;
        q.roundTown = q.rounding - toMaker;
        // The deposit: the makings and the fees at the least, and a coin on account of the maker's time; but a coin at least
        // left for delivery, where the price runs to it, so there is a balance to hand the thing over against.
        long upFront = q.materials + q.tax + q.licence + q.carriage;
        long least = (upFront + 99) / 100;
        long wanted = Math.max((upFront + 100 + 99) / 100, (long) Math.ceil(q.total * DEPOSIT / 100.0));
        q.deposit = (int) Math.min(q.total, Math.max(least, Math.min(wanted, q.total - 1L)));
        q.balance = q.total - q.deposit;
        // When: the jobs ahead, its own hours, the makings the stores can't run to.
        double perDay = hoursADay(m, q.priority);
        q.queueHours = m.kind().equals("player") ? 0 : ahead(village, m.key(), q.priority);
        int shortLines = 0;
        for (Making mk : q.makings) {
            if (mk.part() != null) continue;
            int have = q.supplied.getOrDefault(mk.sample(), 0);
            int inStores = 0;
            for (Item k : mk.kinds()) inStores += Market.stock(level, village, s -> s.is(k));
            if (have + inStores < mk.need()) shortLines++;
        }
        q.waitDays = Math.min(4, shortLines);
        q.days = m.kind().equals("player") ? 3 : Math.max(partDays, q.waitDays) + (q.queueHours + q.hours) / Math.max(1, perDay);
        q.days = Math.round(q.days * 10) / 10.0;
        return q;
    }

    static double hoursADay(Maker m, int priority) {
        double h = Math.max(HOURS, m.hoursADay());
        return priority > 0 ? Math.min(MOST_HOURS * Math.max(1, m.hoursADay() / HOURS), h * 2) : h;
    }

    /** The best maker of a trade for a job: the folk or firm with the least work ahead, the better hand first; else the town's crafters. */
    static Maker best(ServerLevel level, UUID village, Trade t) {
        Maker pick = null;
        double bestScore = Double.MAX_VALUE;
        for (Maker m : makers(level, village, t)) {
            if (m.kind().equals("town")) continue;
            double score = ahead(village, m.key(), 0) - m.skill() * 0.2 - reputation(village, m.key()) * 0.05;
            if (score < bestScore) { bestScore = score; pick = m; }
        }
        return pick != null ? pick : townMaker(level, village, t);
    }

    /** Quotes from every maker of the thing's trade, the cheapest first. */
    public static List<Quote> quotes(ServerLevel level, UUID village, Ask ask) {
        Entry e = entry(level, ask.item);
        List<Quote> out = new ArrayList<>();
        if (e == null) return out;
        for (Maker m : makers(level, village, e.trade())) out.add(quote(level, village, ask, m));
        out.sort(Comparator.comparing((Quote q) -> !q.ok).thenComparingInt(q -> q.total));
        return out;
    }

    // ------------------------------------------------------------------ the books

    static CompoundTag book(UUID village) {
        return Accounts.sub(Accounts.town(village), BOOK);
    }

    static boolean hasBook(UUID village) {
        return Accounts.town(village).contains(BOOK, Tag.TAG_COMPOUND);
    }

    static CompoundTag jobsTag(UUID village) {
        return Accounts.sub(book(village), "jobs");
    }

    /** Every job in the town's book, done or not. */
    public static List<CompoundTag> jobs(UUID village) {
        List<CompoundTag> out = new ArrayList<>();
        if (!hasBook(village)) return out;
        CompoundTag all = jobsTag(village);
        for (String k : all.getAllKeys()) out.add(all.getCompound(k));
        out.sort(Comparator.comparingInt(j -> j.getInt("n")));
        return out;
    }

    @Nullable
    public static CompoundTag job(UUID village, int n) {
        if (!hasBook(village)) return null;
        CompoundTag all = jobsTag(village);
        String k = Integer.toString(n);
        return all.contains(k, Tag.TAG_COMPOUND) ? all.getCompound(k) : null;
    }

    /** The pennies held for commissions in this town, not yet spent (CoinCensus counts them). */
    public static long heldPence(UUID village) {
        if (!hasBook(village)) return 0;
        long n = 0;
        for (CompoundTag j : jobs(village)) n += j.getLong("escrow");
        return n;
    }

    /** Is the leader's decree on, that war orders come before the rest? (On unless the leader has said otherwise.) */
    public static boolean warFirst(UUID village) {
        return !hasBook(village) || !book(village).getBoolean("decreeOff");
    }

    public static void decree(UUID village, boolean warFirst) {
        book(village).putBoolean("decreeOff", !warFirst);
        Accounts.dirty();
    }

    /** How many of this thing are on order in the town and not yet made (SiegeWorks counts an engine on order as coming). */
    public static int onOrder(UUID village, Item it) {
        if (!hasBook(village)) return 0;
        String id = key(it);
        int n = 0;
        for (CompoundTag j : jobs(village)) {
            if (j.getInt("parent") != 0) continue;
            String s = j.getString("status");
            if ((s.equals("open") || s.equals("board")) && j.getString("item").equals(id)) n += j.getInt("count");
        }
        return n;
    }

    static String key(Item it) {
        return BuiltInRegistries.ITEM.getKey(it).toString();
    }

    static Item item(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl == null ? Items.AIR : BuiltInRegistries.ITEM.get(rl);
    }

    static long today(ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    static void note(CompoundTag j, long day, String line) {
        ListTag h = j.getList("history", Tag.TAG_STRING);
        h.add(StringTag.valueOf("Day " + (day + 1) + ": " + line));
        while (h.size() > 14) h.remove(0);
        j.put("history", h);
    }

    // ------------------------------------------------------------------ placing an order

    public record Result(boolean ok, int n, String message) {}

    /**
     * The order placed on a quote: the deposit taken from the payer, what the customer brings taken from it, the job written
     * on the maker's bench (and an engine's parts on theirs). {@code who} is the player placing it, if a player is.
     */
    public static Result place(ServerLevel level, Quote q, @Nullable ServerPlayer who) {
        if (!q.ok) return new Result(false, 0, "Not to be had: " + q.why + ".");
        UUID id = q.village;
        Villages.Village v = Villages.get(id);
        if (v == null) return new Result(false, 0, "There's no town for that.");
        Ask a = q.ask;
        // [eras] No coin in the town: the commons makes it against a citizen's contributions to the stores, a barter town
        // for its worth in the customer's goods; the town's own orders are its own work. Nothing is owed in coin after.
        if (!EconomyEra.coin(id)) {
            String inKind = a.payer == Payer.PLAYER ? Barter.inKind(level, v, who, q.total, "a commission") : null;
            if (inKind != null && !inKind.isEmpty()) return new Result(false, 0, inKind);
            q.deposit = 0;
            q.balance = 0;
            q.total = 0;
        }
        // The deposit, from the payer.
        String no = canPay(level, id, a.payer, a.payerId, who, q.deposit);
        if (!no.isEmpty()) return new Result(false, 0, no);
        Map<Item, Integer> brought = new LinkedHashMap<>();
        if (a.bring && who != null) {
            for (Map.Entry<Item, Integer> s : q.supplied.entrySet()) {
                Making mk = null;
                for (Making m : q.makings) if (m.sample() == s.getKey()) mk = m;
                int want = s.getValue();
                for (Item k : mk == null ? List.of(s.getKey()) : mk.kinds()) {
                    if (want <= 0) break;
                    int got = BuildOrders.takeCarried(who, k, want);
                    if (got > 0) { brought.merge(k, got, Integer::sum); want -= got; }
                }
            }
        }
        take(level, id, a.payer, a.payerId, who, q.deposit, "deposit on " + Bench.words(q.item, q.count));
        long day = dayOf(level, id);                                       // [watch89] (by the same clock as it is worked by)
        CompoundTag j = write(level, id, q, 0, day);
        j.putLong("escrow", q.deposit * 100L);
        j.putInt("paid", q.deposit);
        CompoundTag kept = new CompoundTag();
        for (Map.Entry<Item, Integer> b : brought.entrySet()) kept.putInt(key(b.getKey()), b.getValue());
        j.put("kept", kept);
        j.put("brought", kept.copy());
        // The parts, each a job of its own on its own maker's bench, paid out of the parent's money.
        ListTag kids = new ListTag();
        for (Quote pq : q.parts) {
            CompoundTag c = write(level, id, pq, j.getInt("n"), day);
            c.putInt("deposit", 0);
            c.putInt("total", 0);
            c.putInt("balance", 0);
            kids.add(IntTag.valueOf(c.getInt("n")));
        }
        j.put("children", kids);
        Accounts.dirty();
        String maker = q.maker.kind().equals("town") ? "the town's crafters" : q.maker.name();
        Villages.tell(id, day, j.getString("custName") + " commissioned " + Bench.words(q.item, q.count) + " from " + maker + ": " + q.total + "c");
        VillageFolkEntity mf = q.maker.folk();
        if (mf != null && who != null) mf.say(Lines.pick(level.getRandom(), Lines.TAKEN));
        return new Result(true, j.getInt("n"), "Commissioned: " + Bench.words(q.item, q.count) + " from " + maker + ", " + q.total + "c all told. "
            + q.deposit + "c down" + (brought.isEmpty() ? "" : ", and your makings handed over") + "; the balance of " + q.balance + "c on delivery. "
            + "Expect it in about " + daysWords(q.days) + ".");
    }

    // ------------------------------------------------------------------ for other systems

    /**
     * [war] One call to order, for another system (the war council arming its soldiers, a quartermaster, a firm's buyer):
     * so many of this, paid by whom, delivered where. Every maker of the trade quotes; the one taken is the cheapest that can
     * do it and the payer can put the deposit down for (on a war order or a rush, the soonest, the cheaper on a tie). The
     * deposit is taken now and the balance on delivery, as any order: nothing is handed over unpaid. A player payer needs
     * {@code who}; a folk payer is named by its uuid, a firm by its id, the town and the war by the town's id.
     */
    public static Result order(ServerLevel level, UUID village, Item it, int count, Payer payer, String payerId, String payerName,
                               Delivery delivery, boolean rush, @Nullable ServerPlayer who) {
        Ask a = new Ask();
        a.item = it;
        a.count = Math.max(1, Math.min(MOST, count));
        a.payer = payer;
        a.payerId = payerId == null || payerId.isEmpty() ? (payer == Payer.TOWN || payer == Payer.WAR ? village.toString() : "") : payerId;
        a.payerName = payerName == null || payerName.isEmpty() ? (payer == Payer.WAR ? "the war council" : payer == Payer.TOWN ? "the council" : "a customer") : payerName;
        a.delivery = delivery == null ? (payer == Payer.PLAYER ? Delivery.PICKUP : Delivery.STORES) : delivery;
        a.rush = rush;
        if (a.delivery == Delivery.CHEST && who != null) a.chest = chestNear(level, who.blockPosition(), 6);
        if (a.delivery == Delivery.CHEST && a.chest == null) a.delivery = payer == Payer.PLAYER ? Delivery.PICKUP : Delivery.STORES;
        Quote pick = pick(level, village, a, who);
        if (pick == null) {
            List<Quote> qs = quotes(level, village, a);
            String why = qs.isEmpty() ? "nobody here works that trade" : !qs.get(0).ok ? qs.get(0).why : canPay(level, village, payer, a.payerId, who, qs.get(0).deposit);
            return new Result(false, 0, "Not ordered: " + why + ".");
        }
        return place(level, pick, who);
    }

    /** [war] The war's order: so many of this for the army, out of the treasury on a war footing, to the stores, before the town's other work. */
    public static Result orderForWar(ServerLevel level, UUID village, Item it, int count, boolean rush) {
        return order(level, village, it, count, Payer.WAR, village.toString(), "the war council", Delivery.STORES, rush, null);
    }

    /** The quote another system's order takes (see {@link #order}), or null if none will do or the payer can't put the deposit down. */
    @Nullable
    public static Quote pick(ServerLevel level, UUID village, Ask a, @Nullable ServerPlayer who) {
        boolean soonest = a.payer == Payer.WAR || a.rush;
        Quote best = null;
        for (Quote q : quotes(level, village, a)) {
            if (!q.ok || !canPay(level, village, a.payer, a.payerId, who, q.deposit).isEmpty()) continue;
            if (best == null) { best = q; continue; }
            boolean better = soonest ? (q.days < best.days || (q.days == best.days && q.total < best.total))
                : (q.total < best.total || (q.total == best.total && q.days < best.days));
            if (better) best = q;
        }
        return best;
    }

    /** Is this job made and handed over? (For a caller of {@link #order} waiting on its goods.) */
    public static boolean delivered(UUID village, int n) {
        CompoundTag j = job(village, n);
        return j != null && j.getString("status").equals("delivered");
    }

    static String daysWords(double d) {
        if (d < 0.6) return "half a day";
        if (d < 1.4) return "a day";
        return Math.round(d) + " days";
    }

    /** The job written into the book from a quote. */
    static CompoundTag write(ServerLevel level, UUID id, Quote q, int parent, long day) {
        CompoundTag book = book(id);
        int n = book.getInt("next") + 1;
        book.putInt("next", n);
        Ask a = q.ask;
        CompoundTag j = new CompoundTag();
        j.putInt("n", n);
        j.putInt("parent", parent);
        j.putString("item", key(q.item));
        j.putInt("count", q.count);
        j.putString("status", "open");
        j.putString("payer", a.payer.name());
        j.putString("payerId", a.payerId);
        j.putString("custName", a.payerName);
        j.putString("maker", q.maker.key());
        j.putString("makerName", q.maker.kind().equals("town") ? "the town's crafters" : q.maker.name());
        j.putString("trade", q.maker.trade().name());
        j.putInt("priority", q.priority);
        j.putBoolean("rush", a.rush);
        j.putString("deliver", a.delivery.name());
        if (a.chest != null) j.putLong("chest", a.chest.asLong());
        if (!a.forWhom.isEmpty()) j.putString("forWhom", a.forWhom);
        j.putLong("placed", day);
        j.putLong("due", day + Math.max(1, (long) Math.ceil(q.days)));
        j.putDouble("days", q.days);
        j.putDouble("hours", q.hours);
        j.putDouble("worked", 0);
        j.putDouble("rate", q.rate);
        j.putInt("grade", q.grade);
        j.putLong("materials", q.materials);
        j.putLong("labour", q.labour);
        j.putLong("margin", q.margin);
        j.putLong("overhead", q.overhead);
        j.putLong("rushP", q.rush);
        j.putLong("carriage", q.carriage);
        j.putLong("tax", q.tax);
        j.putLong("licence", q.licence);
        j.putLong("rounding", q.rounding);
        j.putLong("roundTown", q.roundTown);
        j.putInt("total", q.total);
        j.putInt("deposit", q.deposit);
        j.putInt("balance", q.balance);
        ListTag lines = new ListTag();
        for (Making m : q.makings) {
            CompoundTag l = new CompoundTag();
            ListTag kinds = new ListTag();
            for (Item k : m.kinds()) kinds.add(StringTag.valueOf(key(k)));
            l.put("kinds", kinds);
            l.putInt("need", m.need());
            l.putInt("got", 0);
            l.putLong("unit", m.unit());
            l.putBoolean("part", m.part() != null);
            l.putInt("supplied", q.supplied.getOrDefault(m.sample(), 0));
            lines.add(l);
        }
        j.put("lines", lines);
        j.putDouble("clock", level.getDayTime() / 1000.0 + OFFSET.getOrDefault(id, 0.0));
        note(j, day, "ordered from " + j.getString("makerName") + " for " + q.total + "c");
        jobsTag(id).put(Integer.toString(n), j);
        return j;
    }

    // ------------------------------------------------------------------ money in and out

    /** Why the payer cannot find so many coins now, or "" if it can. */
    static String canPay(ServerLevel level, UUID village, Payer payer, String payerId, @Nullable ServerPlayer who, int coins) {
        if (coins <= 0) return "";
        return switch (payer) {
            case PLAYER -> who == null ? "Nobody to pay." : Market.coinsHeld(who) >= coins ? "" : coins + "c is due down; you carry " + Market.coinsHeld(who) + "c.";
            case FOLK -> {
                VillageFolkEntity f = findFolk(village, payerId);
                yield f != null && f.purse() >= coins ? "" : "Not enough in the purse.";
            }
            case FIRM -> {
                Business b = Businesses.of(village, payerId);
                yield b != null && b.till >= coins * 100L ? "" : "The firm's till hasn't " + coins + "c in it.";
            }
            case TOWN, WAR -> Businesses.treasuryPence(village) >= coins * 100L ? "" : "The treasury hasn't " + coins + "c.";
        };
    }

    /** So many coins from the payer into the job's money (the caller writes it): true if they came. */
    static boolean take(ServerLevel level, UUID village, Payer payer, String payerId, @Nullable ServerPlayer who, int coins, String what) {
        if (coins <= 0) return true;
        if (!canPay(level, village, payer, payerId, who, coins).isEmpty()) return false;
        switch (payer) {
            case PLAYER -> {
                Market.payOut(who, coins);
                CoinCensus.playerIn(village, coins, who, PlayerFinance.Cat.FEES, what);
            }
            case FOLK -> {
                VillageFolkEntity f = findFolk(village, payerId);
                if (f == null || !f.spend(coins)) return false;
            }
            case FIRM -> {
                Business b = Businesses.of(village, payerId);
                b.till -= coins * 100L;
                Businesses.dirty();
            }
            case TOWN, WAR -> {
                long got = Businesses.fromTreasury(village, coins * 100L);
                if (got < coins * 100L) { Businesses.toTreasury(village, got); return false; }
                Economy.spent(village, (int) (got / 100));                  // the town's spending, booked
            }
        }
        return true;
    }

    /** Pennies back to the payer out of the job's money (whole coins to a player or a folk; the odd pennies to the treasury). */
    static void refund(ServerLevel level, UUID village, CompoundTag j, long p, String what) {
        if (p <= 0) return;
        Payer payer = Payer.valueOf(j.getString("payer"));
        String id = j.getString("payerId");
        switch (payer) {
            case PLAYER -> {
                ServerPlayer pl = player(level, id);
                long coins = toCoins(village, p);
                if (pl != null && coins > 0) {
                    Earnings.giveCoins(pl, (int) coins);
                    CoinCensus.playerOut(village, coins, pl, PlayerFinance.Cat.FEES, what);
                } else if (coins > 0) {
                    Businesses.toTreasury(village, coins * 100);                // away: the town keeps it (a player cancels in person)
                    note(j, Accounts.dayNow(), "refund of " + coins + "c kept at the hall: nobody to hand it to");
                }
            }
            case FOLK -> {
                VillageFolkEntity f = findFolk(village, id);
                long coins = toCoins(village, p);
                if (f != null) f.earn((int) coins); else Businesses.toTreasury(village, coins * 100);
            }
            case FIRM -> {
                Business b = Businesses.of(village, id);
                if (b != null) { b.till += p; Businesses.dirty(); } else Businesses.toTreasury(village, p);
            }
            case TOWN, WAR -> Businesses.toTreasury(village, p);
        }
        j.putLong("escrow", j.getLong("escrow") - p);
    }

    @Nullable
    static ServerPlayer player(ServerLevel level, String id) {
        try {
            return level.getServer() == null ? null : level.getServer().getPlayerList().getPlayer(UUID.fromString(id));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Out of the job's money: a making's price to the market (or the treasury before it opens). */
    static void spendMaterials(UUID village, CompoundTag j, long p) {
        p = Math.min(p, j.getLong("escrow"));
        if (p <= 0) return;
        j.putLong("escrow", j.getLong("escrow") - p);
        if (MarketMaker.live(village)) MarketMaker.cashIn(village, p);
        else Businesses.toTreasury(village, p);
        j.putLong("spentMaterials", j.getLong("spentMaterials") + p);
        Economy.spentInTown(village, (int) (p / 100));
    }

    /** Out of the job's money to the maker: a folk's purse, a firm's till, a player's pack; the town's crafters' to whoever did it. */
    static long payMaker(ServerLevel level, UUID village, CompoundTag j, long p, String what) {
        p = Math.min(p, j.getLong("escrow"));
        if (p <= 0) return 0;
        j.putLong("escrow", j.getLong("escrow") - p);
        String key = j.getString("maker");
        String hand = j.getString("hand");                                // the town's crafters: the folk who did it
        if (key.startsWith("town:") && !hand.isEmpty()) key = "folk:" + hand;
        int c = key.indexOf(':');
        String kind = key.substring(0, c), id = key.substring(c + 1);
        switch (kind) {
            case "folk" -> {
                VillageFolkEntity f = findFolk(village, id);
                if (f == null) Businesses.toTreasury(village, p);
                else {
                    long coins = toCoins(village, p);
                    if (coins > 0) f.earn((int) coins);
                }
            }
            case "firm" -> {
                Business b = Businesses.of(village, id);
                if (b != null) {
                    b.till += p;
                    b.today(today(level)).revenue += p;
                    Businesses.took(b, b.today(today(level)), switch (Payer.valueOf(j.getString("payer"))) {   // [biz7] who commissioned it
                        case PLAYER -> Business.Payer.PLAYER;
                        case FOLK -> Business.Payer.FOLK;
                        case FIRM -> Business.Payer.FIRM;
                        default -> Business.Payer.TOWN;
                    });
                    Businesses.dirty();
                } else Businesses.toTreasury(village, p);
            }
            case "player" -> {
                ServerPlayer pl = player(level, id);
                if (pl == null) Businesses.toTreasury(village, p);
                else {
                    long coins = toCoins(village, p);
                    if (coins > 0) {
                        Earnings.giveCoins(pl, (int) coins);
                        CoinCensus.playerOut(village, coins, pl, PlayerFinance.Cat.CONTRACTS, what);
                    }
                }
            }
            default -> Businesses.toTreasury(village, p);               // the town's hands: the council's crews
        }
        j.putLong("toMaker", j.getLong("toMaker") + p);
        return p;
    }

    /** Out of the job's money to the town: its fees (the sales tax, the licence). */
    static void payTown(UUID village, CompoundTag j, long p) {
        p = Math.min(p, j.getLong("escrow"));
        if (p <= 0) return;
        j.putLong("escrow", j.getLong("escrow") - p);
        Businesses.toTreasury(village, p);
        TownBudget.in(village, "fees", p);
        j.putLong("toTown", j.getLong("toTown") + p);
    }

    /** [glue5] Out of the job's money to the town, its fees each on its own account: the sales tax with every other counter's
     *  (Policies.remitSales: the tax books, the treasurer's), the licence with the firms' licences (Policies.remitLicence). */
    static void payFees(UUID village, CompoundTag j, long day) {
        long tax = Math.min(j.getLong("tax"), j.getLong("escrow"));
        if (tax > 0) {
            j.putLong("escrow", j.getLong("escrow") - tax);
            Businesses.toTreasury(village, tax);
            Policies.remitSales(village, day, tax);
            j.putLong("toTown", j.getLong("toTown") + tax);
        }
        long lic = Math.min(j.getLong("licence"), j.getLong("escrow"));
        if (lic > 0) {
            j.putLong("escrow", j.getLong("escrow") - lic);
            Businesses.toTreasury(village, lic);
            Policies.remitLicence(village, lic);
            j.putLong("toTown", j.getLong("toTown") + lic);
        }
    }

    /** Out of the job's money to the carter who takes it: the town's hauler if it has one, else the treasury's carts. */
    static void payCarriage(ServerLevel level, UUID village, CompoundTag j, long p) {
        p = Math.min(p, j.getLong("escrow"));
        if (p <= 0) return;
        j.putLong("escrow", j.getLong("escrow") - p);
        VillageFolkEntity carter = null;
        for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity f && f.isAlive() && f.stationTask() == AssistantEntity.StationTask.HAUL) { carter = f; break; }
        if (carter != null && p >= 100) { carter.earn((int) (p / 100)); Businesses.toTreasury(village, p % 100); j.putString("carter", carter.displayNameCap()); }
        else Businesses.toTreasury(village, p);
        j.putLong("toCarter", j.getLong("toCarter") + p);
    }

    // ------------------------------------------------------------------ the work

    private static final Map<UUID, Double> OFFSET = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> TICKED = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> DAYS = new ConcurrentHashMap<>();

    static double hourNow(ServerLevel level, UUID village) {
        return level.getDayTime() / 1000.0 + OFFSET.getOrDefault(village, 0.0);
    }

    /** Every fifteen seconds or so (Grow.tick): the open jobs worked for the hours gone by; once a day, the town's own wants. */
    public static void tick(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        long now = level.getGameTime();
        Long last = TICKED.get(id);
        if (last != null && now - last < ROUND_EVERY && now >= last) return;
        TICKED.put(id, now);
        long day = today(level);
        if (!DAYS.getOrDefault(id, -1L).equals(day)) {
            DAYS.put(id, day);
            CommissionWants.begin(id);
        }
        long began = System.nanoTime();
        com.jrpetty.mcassistant.Guard.run("commissions' day", () -> CommissionWants.more(level, v, day));   // [work97] a part a round
        long wanted = System.nanoTime();
        if (wanted - began > 25_000_000L) com.mojang.logging.LogUtils.getLogger().info("[MCA-SLOW] {}: what is wanted made, {} ms", Villages.name(id), (wanted - began) / 1_000_000L);
        if (!hasBook(id)) return;
        onTheClock = now;                                                   // [lag88]
        empties = 0;
        asks = 0;
        asked = 0L;
        leftOver = false;
        try {
            ZoneChests.keeping(() -> { work(level, v, hourNow(level, id)); return null; });
        } finally {
            onTheClock = Long.MIN_VALUE;
        }
        if (leftOver) TICKED.put(id, now - ROUND_EVERY + LEFT_OVER_IN);      // [benches490] the rest of them in a second or two
        long worked = System.nanoTime();
        if (worked - wanted > 25_000_000L) com.mojang.logging.LogUtils.getLogger().info("[MCA-SLOW] {}: the makers' benches, {} ms ({} of it the stores gone through {} times)",
            Villages.name(id), (worked - wanted) / 1_000_000L, asked / 1_000_000L, asks);
    }

    /** [lag88] The game time of the round being worked (tick), or none: a test winding the clock on asks afresh every time. */
    private static long onTheClock = Long.MIN_VALUE;
    /** [lag88] What a town's stores could not make one of, when they were last asked: the town and the thing, and when. */
    private static final Map<String, Long> NONE_HAD = new java.util.concurrent.ConcurrentHashMap<>();
    /** ...and how long that is taken as read: two minutes. [lag91] And how many come up empty in a round before the rest are left for
     *  the next: every one of them asked again in the same tick was a tenth of a second in a town of two hundred, once a minute. */
    private static final long NONE_FOR = 2400L;
    private static final int EMPTY_A_ROUND = 4;
    private static int empties;
    /** Ticks between one round of the makers' benches and the next. */
    private static final long ROUND_EVERY = 300L;
    /** [benches490] So long a round goes through the stores for what its jobs want (four things not to be had were a twentieth of a second in a town
     *  of three hundred), then the rest are asked for {@link #LEFT_OVER_IN} ticks on, not a whole round later. */
    private static final long ASK_FOR = 8_000_000L;
    private static final long LEFT_OVER_IN = 40L;
    private static long askFor = ASK_FOR, asked;
    private static int asks;
    private static boolean leftOver;

    /** Tests: how long a round may go through the stores (nanoseconds), or the usual (below nought); and how often the last round did. */
    public static void askForTests(long nanos) { askFor = nanos < 0 ? ASK_FOR : nanos; }
    public static int asksForTests() { return asks; }
    /** Tests: how many kinds of thing this town's stores were last found to have none of, nor the makings. */
    public static int noneHadForTests(UUID village) {
        int n = 0;
        for (String k : NONE_HAD.keySet()) if (k.startsWith(village + "|")) n++;
        return n;
    }

    /** Tests: the town's clock wound on so many hours, every open job worked through them. */
    public static void hoursForTests(ServerLevel level, Villages.Village v, double hours) {
        double start = hourNow(level, v.id());
        for (double h = 0.5; h <= hours + 1e-9; h += 0.5) {
            OFFSET.merge(v.id(), 0.5, Double::sum);
            work(level, v, start + h);
        }
    }

    public static void resetForTests() {
        FEES = BOOK_FEES;
        RANK_PAY = RANKS;
        askFor = ASK_FOR;
        OFFSET.clear();
        NONE_HAD.clear();
        TICKED.clear();
        DAYS.clear();
        CommissionWants.resetForTests();
    }

    /** The day as the commissions' clock has it (the tests' hours added). */
    static long dayOf(ServerLevel level, UUID village) {
        return (long) Math.floor(hourNow(level, village) / 24.0);
    }

    /** Each maker's bench worked up to this hour: the makings got for every job, the hours to the first in its queue. */
    static void work(ServerLevel level, Villages.Village v, double hour) {
        UUID id = v.id();
        Map<String, List<CompoundTag>> benches = new LinkedHashMap<>();
        List<CompoundTag> all = jobs(id);
        for (CompoundTag j : all) {
            String s = j.getString("status");
            if (s.equals("open")) benches.computeIfAbsent(j.getString("maker"), k -> new ArrayList<>()).add(j);
            else if (s.equals("ready")) settle(level, v, j);
            else if (s.equals("board")) board(level, v, j);
        }
        for (Map.Entry<String, List<CompoundTag>> b : benches.entrySet()) {
            List<CompoundTag> q = b.getValue();
            q.sort(order(id));
            if (b.getKey().startsWith("player:")) { for (CompoundTag j : q) playerJob(level, v, j); continue; }
            boolean busy = false;
            for (CompoundTag j : q) {
                boolean have = gather(level, v, j);
                double clock = j.getDouble("clock");
                if (hour - clock > 48) clock = hour - 48;
                double done = 0;
                if (have && !busy) {
                    Maker m = maker(level, id, j.getString("maker"), Trade.valueOf(j.getString("trade")));
                    if (m == null) { reassign(level, v, j, "its maker is gone"); continue; }
                    double perDay = hoursADay(m, j.getInt("priority"));
                    int end = j.getInt("priority") > 0 ? PRIORITY_END : DAY_END;
                    double share = perDay / end;                         // its hours spread over the working day
                    for (double c = clock; c < hour - 1e-9; c += 0.5) {
                        double hod = ((c % 24) + 24) % 24;
                        if (hod < end) done += Math.min(0.5, hour - c) * share;
                    }
                    if (j.getString("maker").startsWith("town:") && j.getString("hand").isEmpty()) {
                        VillageFolkEntity f = handFor(level, id, Trade.valueOf(j.getString("trade")));
                        if (f != null) j.putString("hand", f.getUUID().toString());
                    }
                    busy = true;
                }
                j.putDouble("clock", Math.max(clock, hour));
                if (!have && givesUp(j, (long) Math.floor(hour / 24.0))) {   // [watch89]
                    cancel(level, id, j.getInt("n"), null);
                    note(j, dayOf(level, id), "waited " + PATIENCE + " days for " + (j.getString("waiting").isEmpty() ? "its makings" : j.getString("waiting")) + ", and took the money back");
                    VillageFolkEntity c = j.getString("payer").equals(Payer.FOLK.name()) ? findFolk(id, j.getString("payerId")) : null;
                    if (c != null) c.brain("gave up waiting for the " + item(j.getString("item")).getDescription().getString().toLowerCase(Locale.ROOT) + " it ordered");
                    continue;
                }
                if (done > 0) {
                    j.putDouble("worked", Math.min(j.getDouble("hours"), j.getDouble("worked") + done));
                    j.putString("waiting", "");
                    if (j.getDouble("worked") >= j.getDouble("hours") - 1e-6) finish(level, v, j);
                }
            }
        }
        Accounts.dirty();
    }

    /** [watch89] Days a folk or a firm waits for a thing nobody has the makings for before it asks for its money back. */
    static final int PATIENCE = 8;

    /** [watch89] Has a customer of the town waited long enough on an order not so much as started? (Twenty hoes stood on one town's books
     *  for want of iron, the oldest a month.) A player's, the council's and the war's stand till they are cancelled. */
    static boolean givesUp(CompoundTag j, long day) {
        String p = j.getString("payer");
        return j.getInt("parent") == 0 && (p.equals(Payer.FOLK.name()) || p.equals(Payer.FIRM.name())) && j.getDouble("worked") <= 0
            && !j.getString("deliver").equals(Delivery.GRAVE.name()) && day - j.getLong("placed") >= PATIENCE;
    }

    /** The town's crafters' hand for a job: the freest of the trade, else any grown folk off the watch. */
    @Nullable
    static VillageFolkEntity handFor(ServerLevel level, UUID village, Trade t) {
        VillageFolkEntity best = null, any = null;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || !f.isAlive() || f.isBaby()) continue;
            if (t.is(f.stationTask()) && (best == null || f.veteranLevel() > best.veteranLevel())) best = f;
            if (any == null && f.stationTask() != AssistantEntity.StationTask.GUARD) any = f;
        }
        return best != null ? best : any;
    }

    /** A job whose maker is gone (died, moved away, its firm shut): to the best of the trade now, the town's crafters if none. */
    static void reassign(ServerLevel level, Villages.Village v, CompoundTag j, String why) {
        Maker m = best(level, v.id(), Trade.valueOf(j.getString("trade")));
        j.putString("maker", m.key());
        j.putString("makerName", m.kind().equals("town") ? "the town's crafters" : m.name());
        j.putString("hand", "");
        note(j, dayOf(level, v.id()), why + ": " + j.getString("makerName") + " has it now");
    }

    /** The makings for a job got, as far as they can be now. True when every line is in. */
    static boolean gather(ServerLevel level, Villages.Village v, CompoundTag j) {
        UUID id = v.id();
        ListTag lines = j.getList("lines", Tag.TAG_COMPOUND);
        CompoundTag kept = Accounts.sub(j, "kept");
        CompoundTag money = moneyOf(id, j);
        boolean all = true;
        String waiting = "";
        long day = dayOf(level, id);
        for (int i = 0; i < lines.size(); i++) {
            CompoundTag l = lines.getCompound(i);
            int need = l.getInt("need"), got = l.getInt("got");
            if (got >= need) continue;
            List<Item> kinds = new ArrayList<>();
            for (Tag t : l.getList("kinds", Tag.TAG_STRING)) kinds.add(item(t.getAsString()));
            // [organic3] Any planks will do: the town's own wood first, so what it asks for and buys in is that, not oak.
            if (kinds.isEmpty()) continue;
            Item local = TownWood.item(level, v, kinds.get(0));
            if (local != kinds.get(0) && kinds.remove(local)) kinds.add(0, local);
            // What the customer brought (or the parts' jobs delivered), first.
            for (Item k : kinds) {
                int have = kept.getInt(key(k));
                int use = Math.min(have, need - got);
                if (use > 0) { got += use; kept.putInt(key(k), have - use); Accounts.sub(j, "used").putInt(key(k), Accounts.sub(j, "used").getInt(key(k)) + use); }
            }
            if (got < need && l.getBoolean("part")) {
                l.putInt("got", got);
                all = false;
                if (waiting.isEmpty()) waiting = "the " + kinds.get(0).getDescription().getString().toLowerCase(Locale.ROOT) + " from its maker";
                continue;
            }
            // Bought from the stores at the price quoted (made up from what they hold, as a maker's bench does).
            if (got < need) {
                int want = need - got;
                Predicate<ItemStack> what = s -> { for (Item k : kinds) if (s.is(k)) return true; return false; };
                int took = fromStores(level, v, what, kinds, want);
                if (took < 0) {                                             // [lag91] not looked for yet: next round
                    l.putInt("got", got);
                    all = false;
                    if (waiting.isEmpty()) waiting = Bench.words(kinds.get(0), need - got);
                    continue;
                }
                if (took > 0) {
                    got += took;
                    spendMaterials(id, money, l.getLong("unit") * took);
                    Accounts.sub(j, "bought").putInt(key(kinds.get(0)), Accounts.sub(j, "bought").getInt(key(kinds.get(0))) + took);
                }
            }
            if (got < need) {
                int shortBy = need - got;
                InputWants.want(id, kinds.get(0), shortBy);
                // Bought in from the towns round about, once a day a line, the treasury fronting it and paid back out of the job's money.
                String tried = "import/" + i;
                if (j.getLong(tried) != day + 1) {
                    j.putLong(tried, day + 1);
                    int price = (int) Math.max(1, (l.getLong("unit") * shortBy + 99) / 100);
                    if (money.getLong("escrow") >= price * 100L && com.jrpetty.mcassistant.village.Ledger.coins(id) >= price) {
                        TownImports.Bought b = TownImports.buy(level, v, kinds.get(0), shortBy, price, 1, true);
                        if (b.items() > 0) {
                            long back = Math.min(money.getLong("escrow"), b.coins() * 100L);
                            money.putLong("escrow", money.getLong("escrow") - back);
                            Businesses.toTreasury(id, back);
                            money.putLong("spentMaterials", money.getLong("spentMaterials") + back);
                            money.putLong("imported", money.getLong("imported") + back);
                            note(j, day, "bought " + b.items() + " " + kinds.get(0).getDescription().getString().toLowerCase(Locale.ROOT) + " in from " + b.from());
                            Villages.forgetStores(id);
                            NONE_HAD.remove(id + "|" + key(kinds.get(0)) + "|1");              // [lag88] (it is here now)
                            int took = fromStores(level, v, s -> s.is(kinds.get(0)), List.of(kinds.get(0)), shortBy);
                            if (took > 0) {
                                got += took;
                                Accounts.sub(j, "bought").putInt(key(kinds.get(0)), Accounts.sub(j, "bought").getInt(key(kinds.get(0))) + took);
                            }
                        }
                    }
                }
            }
            l.putInt("got", got);
            if (got < need) {
                all = false;
                if (waiting.isEmpty()) waiting = Bench.words(kinds.get(0), need - got) + " (on the town's wants board)";
            }
        }
        j.put("lines", lines);
        j.putString("waiting", all ? "" : waiting);
        return all;
    }

    /** Whose money a job spends: its own, or a part's, its engine's. */
    static CompoundTag moneyOf(UUID village, CompoundTag j) {
        if (j.getInt("parent") == 0) return j;
        CompoundTag p = job(village, j.getInt("parent"));
        return p == null ? j : p;
    }

    /** So many of these out of the stores (the bench makes them up out of what the stores spare, if it can): how many came. */
    static int fromStores(ServerLevel level, Villages.Village v, Predicate<ItemStack> what, List<Item> kinds, int want) {
        if (want <= 0) return 0;
        // [lag88] Not to be had a moment ago: not planned over again every quarter minute for every job that waits on it (thirty jobs
        // short of the same few things were an eighth of a second at a go, up to nine tenths, in a town of two hundred and fifty).
        String askedFor = v.id() + "|" + key(kinds.get(0)) + "|" + kinds.size();
        Long none = onTheClock == Long.MIN_VALUE ? null : NONE_HAD.get(askedFor);
        if (none != null && onTheClock >= none && onTheClock - none < NONE_FOR) return 0;
        if (onTheClock != Long.MIN_VALUE && (empties >= EMPTY_A_ROUND || asks > 0 && asked > askFor)) {
            leftOver = true;
            return -1;
        }
        long from = System.nanoTime();
        try {
            return lookedFor(level, v, what, kinds, want, askedFor);
        } finally {
            asks++;
            asked += System.nanoTime() - from;
        }
    }

    private static int lookedFor(ServerLevel level, Villages.Village v, Predicate<ItemStack> what, List<Item> kinds, int want, String asked) {
        Bench.Hand hand = new Bench.Hand(20, "", true, true, true, true, true);
        if (drawn(level, v, what, kinds, want, hand)) return want;
        if (want == 1) {
            if (onTheClock != Long.MIN_VALUE) {
                NONE_HAD.put(asked, onTheClock);
                empties++;
            }
            return 0;
        }
        // [tick84] Not one of them to be had: then not half of them either. (Every open job short of something planned its line four
        // times over every quarter minute, day and night: a tenth of a second at a go in a town of a hundred and fifty.)
        if (!planned(level, v, what, kinds, 1, hand).ok()) {
            if (onTheClock != Long.MIN_VALUE) {
                NONE_HAD.put(asked, onTheClock);
                empties++;
            }
            return 0;
        }
        for (int n : new int[]{ (want + 1) / 2, Math.min(want, 8), 1 }) if (n < want && drawn(level, v, what, kinds, n, hand)) return n;
        return 0;
    }

    private static Bench.Plan planned(ServerLevel level, Villages.Village v, Predicate<ItemStack> what, List<Item> kinds, int n, Bench.Hand hand) {
        return Bench.plan(level, v, List.of(new Bench.Want(s -> what.test(s) && s.getComponentsPatch().isEmpty(), kinds, n, Bench.words(kinds.get(0), n))), hand);
    }

    /** So many planned out of the stores, and taken: all or none. */
    private static boolean drawn(ServerLevel level, Villages.Village v, Predicate<ItemStack> what, List<Item> kinds, int n, Bench.Hand hand) {
        Bench.Plan p = planned(level, v, what, kinds, n, hand);
        return p.ok() && Bench.take(level, v, p, null);
    }

    /** Made: marked with its maker's hand, the parent told if it is a part, else the balance asked for. */
    static void finish(ServerLevel level, Villages.Village v, CompoundTag j) {
        UUID id = v.id();
        long day = dayOf(level, id);
        Item it = item(j.getString("item"));
        int count = j.getInt("count");
        j.putLong("madeDay", day);
        j.put("used", new CompoundTag());                                 // the makings are in it now
        j.put("bought", new CompoundTag());
        String makerKey = j.getString("maker");
        // The leftovers of the makings (what was brought and not wanted) go back with the thing.
        if (j.getInt("parent") != 0) {
            CompoundTag parent = job(id, j.getInt("parent"));
            payWork(level, id, j, parent);
            if (parent != null && parent.getString("status").equals("open")) {
                CompoundTag pk = Accounts.sub(parent, "kept");
                pk.putInt(key(it), pk.getInt(key(it)) + count);
                note(parent, day, j.getString("makerName") + " finished " + Bench.words(it, count));
            }
            j.putString("status", "delivered");
            j.putLong("delivered", day);
            reputation(id, makerKey, j, day);
            return;
        }
        j.putString("status", "ready");
        note(j, day, "made by " + j.getString("makerName"));
        VillageFolkEntity mf = makerKey.startsWith("folk:") ? findFolk(id, makerKey.substring(5)) : null;
        if (mf != null) mf.say(Lines.pick(level.getRandom(), Lines.DONE));
        settle(level, v, j);
    }

    /** The maker's share for a part's work, out of the parent's money (the part's own lines). */
    static void payWork(ServerLevel level, UUID village, CompoundTag part, @Nullable CompoundTag parent) {
        if (parent == null) return;
        long due = part.getLong("labour") + part.getLong("margin") + part.getLong("overhead") + part.getLong("rushP");
        long p = Math.min(due, parent.getLong("escrow"));
        part.putLong("owed", due - Math.max(0, p));                       // the rest when the engine's balance is in
        if (p <= 0) return;
        parent.putLong("escrow", parent.getLong("escrow") - p);
        part.putLong("escrow", part.getLong("escrow") + p);
        payMaker(level, village, part, p, "a part for " + parent.getString("custName"));
        // The part's makings were paid out of its own (the parent's) money as they were bought: the parent's spent tally keeps it.
        parent.putLong("partsPaid", parent.getLong("partsPaid") + p);
    }

    /** A made thing: the balance taken (less any lateness), the maker, the town and the carter paid, and it handed over. */
    static void settle(ServerLevel level, Villages.Village v, CompoundTag j) {
        UUID id = v.id();
        long day = dayOf(level, id);
        if (!j.getString("status").equals("ready")) return;
        int owed = owed(j, day);
        if (owed > 0) {
            Payer payer = Payer.valueOf(j.getString("payer"));
            ServerPlayer p = payer == Payer.PLAYER ? player(level, j.getString("payerId")) : null;
            boolean pickup = j.getString("deliver").equals(Delivery.PICKUP.name());
            if (payer == Payer.PLAYER && pickup) {
                // In person: the player pays at the screen when it collects. Past the hold, the maker sells it on.
                if (day - j.getLong("madeDay") >= HOLD_DAYS) forfeit(level, v, j);
                return;
            }
            if (!take(level, id, payer, j.getString("payerId"), p, owed, "the balance on " + Bench.words(item(j.getString("item")), j.getInt("count")))) {
                if (j.getLong("askedDay") != day + 1) {
                    j.putLong("askedDay", day + 1);
                    note(j, day, "made; waiting on the balance of " + owed + "c");
                }
                j.putString("waiting", "the balance of " + owed + "c");
                if (day - j.getLong("madeDay") >= HOLD_DAYS) forfeit(level, v, j);
                return;
            }
            received(j, owed);
        }
        if (j.getString("deliver").equals(Delivery.PICKUP.name()) && !j.getBoolean("collect")) {
            j.putString("waiting", "paid: waiting to be collected");
            return;
        }
        deliver(level, v, j, null);
    }

    /** What the customer owes now: the balance, less a twenty-fifth a day late (a fifth at most). */
    public static int owed(CompoundTag j, long day) {
        int balance = j.getInt("total") - j.getInt("paid");
        if (balance <= 0) return 0;
        return balance - lateDiscount(j, day);
    }

    /** The coins off for lateness (on the made day, or today if it isn't made). */
    public static int lateDiscount(CompoundTag j, long day) {
        long made = j.contains("madeDay") ? j.getLong("madeDay") : day;
        long late = made - j.getLong("due");
        if (late <= 0) return 0;
        int pct = (int) Math.min(LATE_MOST, late * LATE_PER_DAY);
        int balance = j.getInt("total") - j.getInt("paid");
        return (int) Math.min(balance, Math.floor(j.getInt("balance") * pct / 100.0));
    }

    static void received(CompoundTag j, int coins) {
        j.putLong("escrow", j.getLong("escrow") + coins * 100L);
        j.putInt("paid", j.getInt("paid") + coins);
        j.putInt("discount", j.getInt("total") - j.getInt("paid"));
        j.putInt("paidUp", 1);
    }

    /** Paid for: the maker, the town and the carter paid out of what is held, and the thing made and handed over. */
    static void deliver(ServerLevel level, Villages.Village v, CompoundTag j, @Nullable ServerPlayer collector) {
        UUID id = v.id();
        long day = dayOf(level, id);
        Item it = item(j.getString("item"));
        int count = j.getInt("count");
        // The money: the fees to the town, the carriage to the carter, the rest (the work, its margin, any odd pennies) to the maker.
        payFees(id, j, level.getDayTime() / 24000L);
        payTown(id, j, j.getLong("roundTown"));
        payCarriage(level, id, j, j.getLong("carriage"));
        for (CompoundTag x : family(id, j)) {                             // a part's maker still owed for its work, first
            if (x == j || x.getLong("owed") <= 0) continue;
            long p = Math.min(x.getLong("owed"), j.getLong("escrow"));
            j.putLong("escrow", j.getLong("escrow") - p);
            x.putLong("escrow", x.getLong("escrow") + p);
            x.putLong("owed", x.getLong("owed") - p);
            payMaker(level, id, x, p, "a part for " + j.getString("custName"));
        }
        payMaker(level, id, j, j.getLong("escrow"), "commission: " + Bench.words(it, count));
        // The thing itself: made of what was got, marked with the hand that made it.
        List<ItemStack> made = new ArrayList<>();
        int skill = 0;
        String by = j.getString("makerName");
        String mk = j.getString("maker");
        VillageFolkEntity f = mk.startsWith("folk:") ? findFolk(id, mk.substring(5)) : !j.getString("hand").isEmpty() ? findFolk(id, j.getString("hand")) : null;
        if (f != null) { skill = f.veteranLevel(); by = f.displayNameCap(); }
        else if (mk.startsWith("firm:")) {
            Business b = Businesses.of(id, mk.substring(5));
            if (b != null) for (VillageFolkEntity s : Businesses.staff(id, b)) if (s.veteranLevel() >= skill) { skill = s.veteranLevel(); by = s.displayNameCap(); }
        }
        if (!mk.startsWith("player:")) {
            int max = new ItemStack(it).getMaxStackSize();
            for (int left = count; left > 0; ) {
                int n = Math.min(left, max);
                ItemStack s = Mint.make(Mint.Reason.CRAFT_FROM_INPUTS, new ItemStack(it, n));
                if (max == 1) s = Craftsmanship.finish(level, s, skill, by);
                made.add(s);
                left -= n;
            }
        } else {
            for (ItemStack s : heldGoods(j)) made.add(s);
        }
        // Leftover makings brought and not used, back with it.
        CompoundTag kept = Accounts.sub(j, "kept");
        for (String k : kept.getAllKeys()) {
            int n = kept.getInt(k);
            if (n > 0) made.add(heldStack(item(k), n));
        }
        j.put("kept", new CompoundTag());
        String where = handOver(level, v, j, made, collector);
        j.putString("status", "delivered");
        j.putLong("delivered", day);
        j.putString("waiting", "");
        note(j, day, "delivered " + where + (j.getInt("discount") > 0 ? "; " + j.getInt("discount") + "c off for lateness" : ""));
        reputation(id, mk, j, day);
        dispute(level, v, j, day);
        Villages.tell(id, day, by + " delivered " + Bench.words(it, count) + " to " + j.getString("custName"));
    }

    /** Makings held on a job (taken from the customer or bought out of the stores, counted, not made) as a stack again. */
    static ItemStack heldStack(Item it, int n) {
        return new ItemStack(it, n);
    }

    /** The goods a player maker handed over, held on the job. */
    static List<ItemStack> heldGoods(CompoundTag j) {
        List<ItemStack> out = new ArrayList<>();
        HolderLookupHolder.read(j.getList("goods", Tag.TAG_COMPOUND), out);
        j.remove("goods");
        return out;
    }

    /** Stacks saved on a job and read back (a player's handed-over goods keep their marks). */
    static final class HolderLookupHolder {
        static void read(ListTag l, List<ItemStack> out) {
            net.minecraft.server.MinecraftServer s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
            if (s == null) return;
            for (Tag t : l) ItemStack.parse(s.registryAccess(), t).ifPresent(out::add);
        }

        static ListTag write(List<ItemStack> stacks) {
            ListTag l = new ListTag();
            net.minecraft.server.MinecraftServer s = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
            if (s == null) return l;
            for (ItemStack st : stacks) if (!st.isEmpty()) l.add(st.save(s.registryAccess()));
            return l;
        }
    }

    /** Where the goods go: the player's hands, its chest, its home; a folk's home or hands; the town's stores. Returns where. */
    static String handOver(ServerLevel level, Villages.Village v, CompoundTag j, List<ItemStack> goods, @Nullable ServerPlayer collector) {
        UUID id = v.id();
        Delivery d = Delivery.valueOf(j.getString("deliver"));
        Payer payer = Payer.valueOf(j.getString("payer"));
        List<ItemStack> left = new ArrayList<>(goods);
        String where;
        switch (d) {
            case PICKUP -> {
                ServerPlayer p = collector != null ? collector : player(level, j.getString("payerId"));
                if (p != null) for (ItemStack s : left) if (!p.getInventory().add(s)) p.drop(s, false);
                left.clear();
                where = "into " + (p == null ? "the customer's" : p.getGameProfile().getName() + "'s") + " hands";
            }
            case CHEST -> {
                BlockPos at = j.contains("chest") ? BlockPos.of(j.getLong("chest")) : null;
                putInto(level, at, left);
                where = "to the chest";
            }
            case HOME -> {
                BlockPos home = null;
                if (payer == Payer.FOLK) {
                    VillageFolkEntity f = findFolk(id, j.getString("payerId"));
                    home = f == null ? null : Homes.homeOf(f);
                } else if (payer == Payer.PLAYER) {
                    try {
                        List<PropertyMarket.Property> mine = PropertyMarket.ownedBy(id, UUID.fromString(j.getString("payerId")));
                        if (!mine.isEmpty()) home = mine.get(0).anchor();
                    } catch (IllegalArgumentException ignored) { }
                }
                putInto(level, home == null ? null : chestNear(level, home, 10), left);
                where = "to the house";
            }
            case SELF -> {
                VillageFolkEntity f = findFolk(id, j.getString("payerId"));
                if (f != null) {
                    List<ItemStack> rest = new ArrayList<>();
                    for (ItemStack s : left) { ItemStack r = f.insertItem(s); if (!r.isEmpty()) rest.add(r); }
                    left = rest;
                }
                where = "into " + j.getString("custName") + "'s hands";
            }
            case GRAVE -> {
                left.clear();                                               // laid in the ground with the one it was made for
                where = "to the graveyard" + (j.getString("forWhom").isEmpty() ? "" : ", for " + j.getString("forWhom"));
            }
            default -> where = "to the town's stores";
        }
        if (payer == Payer.FIRM) {
            Business b = Businesses.of(id, j.getString("payerId"));       // a firm's order: in its books, the goods kept at the stores for it
            if (b != null) { b.note(dayOf(level, id), Bench.words(item(j.getString("item")), j.getInt("count")) + " delivered by " + j.getString("makerName") + " (at the stores)"); Businesses.dirty(); }
        }
        // What would not go where it was asked: the town's stores keep it for the customer (a firm's into its own stock).
        for (ItemStack s : left) Crafts.store(level, v, s);
        if (!left.isEmpty() && d != Delivery.STORES) where += " (the rest to the town's stores)";
        return where;
    }

    static void putInto(ServerLevel level, @Nullable BlockPos at, List<ItemStack> goods) {
        if (at == null || !Arrived.at(level, at) || !(level.getBlockEntity(at) instanceof Container box)) return;
        List<ItemStack> rest = new ArrayList<>();
        for (ItemStack s : goods) {
            ItemStack r = s;
            for (int i = 0; i < box.getContainerSize() && !r.isEmpty(); i++) {
                ItemStack in = box.getItem(i);
                if (in.isEmpty()) { box.setItem(i, r); r = ItemStack.EMPTY; }
                else if (ItemStack.isSameItemSameComponents(in, r) && in.getCount() < in.getMaxStackSize()) {
                    int k = Math.min(r.getCount(), in.getMaxStackSize() - in.getCount());
                    in.grow(k);
                    r.shrink(k);
                }
            }
            if (!r.isEmpty()) rest.add(r);
        }
        box.setChanged();
        goods.clear();
        goods.addAll(rest);
    }

    /** The nearest chest (any container) within so many blocks, or null. */
    @Nullable
    public static BlockPos chestNear(ServerLevel level, BlockPos at, int r) {
        BlockPos best = null;
        double d = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -3, -r), at.offset(r, 4, r))) {
            if (!Arrived.at(level, p)) continue;
            if (level.getBlockEntity(p) instanceof Container && level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.ChestBlock
                || level.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity) {
                double dd = p.distSqr(at);
                if (dd < d) { d = dd; best = p.immutable(); }
            }
        }
        return best;
    }

    /** Left unpaid past the hold: the maker keeps it, sells it on to the stores at their price, and keeps the deposit for its work. */
    static void forfeit(ServerLevel level, Villages.Village v, CompoundTag j) {
        UUID id = v.id();
        long day = dayOf(level, id);
        Item it = item(j.getString("item"));
        int count = j.getInt("count");
        payFees(id, j, level.getDayTime() / 24000L);
        payMaker(level, id, j, j.getLong("escrow"), "the deposit kept on an unpaid commission");
        // Sold on: into the stores, the market paying the maker its bid.
        long bid = 0;
        int max = new ItemStack(it).getMaxStackSize();
        for (int left = count; left > 0; ) {
            int n = Math.min(left, max);
            ItemStack s = Mint.make(Mint.Reason.CRAFT_FROM_INPUTS, new ItemStack(it, n));
            bid += Math.round(Businesses.storesEach(level, id, s.copyWithCount(1)) * 100.0 * 0.8) * n;
            Crafts.store(level, v, s);
            left -= n;
        }
        long paid = Math.min(bid, Businesses.treasuryPence(id));
        if (paid > 0) {
            long got = Businesses.fromTreasury(id, paid);
            j.putLong("escrow", j.getLong("escrow") + got);
            payMaker(level, id, j, got, "sold on to the stores");
        }
        j.put("kept", new CompoundTag());
        j.putString("status", "forfeit");
        j.putString("waiting", "");
        note(j, day, "never paid for: " + j.getString("makerName") + " kept the deposit and sold it on to the stores");
        Villages.tell(id, day, j.getString("makerName") + " sold on " + Bench.words(it, count) + " that " + j.getString("custName") + " never paid for");
    }

    // ------------------------------------------------------------------ the customer's buttons

    /** The customer pays the balance (and, if it is to be handed over, takes it now). */
    public static String payAndCollect(ServerLevel level, ServerPlayer p, UUID village, int n) {
        CompoundTag j = job(village, n);
        Villages.Village v = Villages.get(village);
        if (j == null || v == null) return "!No such commission.";
        if (!mine(j, p)) return "!That commission isn't yours.";
        if (!j.getString("status").equals("ready")) return "!It isn't ready yet.";
        long day = dayOf(level, village);
        int owed = owed(j, day);
        if (owed > 0) {
            if (Market.coinsHeld(p) < owed) return "!" + owed + "c is due; you carry " + Market.coinsHeld(p) + "c.";
            take(level, village, Payer.PLAYER, p.getUUID().toString(), p, owed, "the balance on " + Bench.words(item(j.getString("item")), j.getInt("count")));
            received(j, owed);
        }
        j.putBoolean("collect", true);
        deliver(level, v, j, p);
        Accounts.dirty();
        return "Paid " + owed + "c and collected " + Bench.words(item(j.getString("item")), j.getInt("count")) + ".";
    }

    public static boolean mine(CompoundTag j, Player p) {
        return j.getString("payer").equals(Payer.PLAYER.name()) && j.getString("payerId").equals(p.getUUID().toString());
    }

    /** What cancelling would hand back now: {coins back, the maker's pay for the hours done}. */
    public static long[] cancelTerms(UUID village, CompoundTag j) {
        long work = 0;
        for (CompoundTag x : family(village, j)) {
            if (x != j && !x.getString("status").equals("open")) continue;
            work += workDone(x);
        }
        long escrow = j.getLong("escrow");
        work = Math.min(work, escrow);
        return new long[]{ (escrow - work + 50) / 100, work };
    }

    /** What a maker is owed for the hours put in on a job called off: the hours at its rate, a coin at least once begun. */
    static long workDone(CompoundTag x) {
        double h = Math.min(x.getDouble("worked"), x.getDouble("hours"));
        return h <= 0 ? 0 : Math.max(100, Math.round(h * x.getDouble("rate")));
    }

    /**
     * Pennies into a purse that holds only coins: the whole coins, and the odd pennies to the treasury, or, from half a coin
     * up, the treasury's change making them a coin (the hall keeps the town's small change). The coins to hand over.
     */
    static long toCoins(UUID village, long p) {
        long coins = p / 100, odd = p % 100;
        if (odd >= 50 && Businesses.treasuryPence(village) >= 100 - odd) {
            long got = Businesses.fromTreasury(village, 100 - odd);
            if (got == 100 - odd) return coins + 1;
            Businesses.toTreasury(village, got);
        }
        Businesses.toTreasury(village, odd);
        return coins;
    }

    /** A job and its parts. */
    static List<CompoundTag> family(UUID village, CompoundTag j) {
        List<CompoundTag> out = new ArrayList<>();
        out.add(j);
        for (Tag t : j.getList("children", Tag.TAG_INT)) {
            CompoundTag c = job(village, ((IntTag) t).getAsInt());
            if (c != null) out.add(c);
        }
        return out;
    }

    /** Cancelled: the maker paid for its hours, the makings bought and brought handed back, the rest of the money back. */
    public static String cancel(ServerLevel level, UUID village, int n, @Nullable ServerPlayer p) {
        CompoundTag j = job(village, n);
        Villages.Village v = Villages.get(village);
        if (j == null || v == null) return "!No such commission.";
        if (p != null && !mine(j, p)) return "!That commission isn't yours.";
        String s = j.getString("status");
        if (!s.equals("open") && !s.equals("board")) return "!It's past cancelling: " + (s.equals("ready") ? "it's made, and wants paying for." : "it's " + s + ".");
        long day = dayOf(level, village);
        long workPaid = 0;
        List<ItemStack> back = new ArrayList<>();
        for (CompoundTag x : family(village, j)) {
            if (x != j && !x.getString("status").equals("open")) continue;
            long work = workDone(x);
            if (work > 0) {
                long p0 = Math.min(work, j.getLong("escrow"));
                j.putLong("escrow", j.getLong("escrow") - p0);
                x.putLong("escrow", x.getLong("escrow") + p0);
                workPaid += payMaker(level, village, x, p0, "hours on a cancelled commission");
            }
            // The makings got (brought, bought, the parts made) go back to the customer: it paid for them.
            CompoundTag used = Accounts.sub(x, "used"), bought = Accounts.sub(x, "bought"), kept = Accounts.sub(x, "kept");
            for (CompoundTag c : new CompoundTag[]{ used, bought, kept }) {
                for (String k : c.getAllKeys()) {
                    int cnt = c.getInt(k);
                    Item it = item(k);
                    if (cnt <= 0 || it == Items.AIR) continue;
                    int max = new ItemStack(it).getMaxStackSize();
                    for (int left = cnt; left > 0; ) { int m = Math.min(left, max); back.add(heldStack(it, m)); left -= m; }
                }
            }
            x.put("used", new CompoundTag());
            x.put("bought", new CompoundTag());
            x.put("kept", new CompoundTag());
            x.putString("status", "cancelled");
            note(x, day, "cancelled by the customer");
        }
        long refund = j.getLong("escrow");
        refund(level, village, j, refund, "a cancelled commission");
        if (!back.isEmpty()) {
            CompoundTag tmp = j.copy();
            tmp.putString("deliver", p != null ? Delivery.PICKUP.name() : j.getString("deliver"));
            handOver(level, v, tmp, back, p);
        }
        Accounts.dirty();
        reputationCancelled(village, j);
        return "Cancelled. " + j.getString("makerName") + " keeps " + Businesses.pence(workPaid) + " for the hours done; " + Businesses.pence(refund)
            + " back to you" + (back.isEmpty() ? "" : ", with the makings got so far") + ".";
    }

    /** A made thing never to be paid for, walked away from: the maker keeps it and the deposit. */
    public static String walkAway(ServerLevel level, ServerPlayer p, UUID village, int n) {
        CompoundTag j = job(village, n);
        Villages.Village v = Villages.get(village);
        if (j == null || v == null || !mine(j, p)) return "!No such commission of yours.";
        if (!j.getString("status").equals("ready")) return "!Only a made thing can be left with its maker.";
        if (j.getInt("total") - j.getInt("paid") <= 0) return "!It's paid for: collect it.";
        forfeit(level, v, j);
        Accounts.dirty();
        return "Left with " + j.getString("makerName") + ", who keeps your deposit and sells it on.";
    }

    // ------------------------------------------------------------------ the board: folk's orders a player can take

    /** An order left open to tender a day, for a player crafter to take; then the town's best of the trade has it. */
    static void board(ServerLevel level, Villages.Village v, CompoundTag j) {
        long day = dayOf(level, v.id());
        if (day - j.getLong("placed") < 1) return;
        Maker m = best(level, v.id(), Trade.valueOf(j.getString("trade")));
        j.putString("maker", m.key());
        j.putString("makerName", m.kind().equals("town") ? "the town's crafters" : m.name());
        j.putString("status", "open");
        note(j, day, "nobody took it off the board: " + j.getString("makerName") + " has it");
    }

    /** The orders on the board a player could take. */
    public static List<CompoundTag> boardJobs(UUID village) {
        List<CompoundTag> out = new ArrayList<>();
        for (CompoundTag j : jobs(village)) if (j.getString("status").equals("board")) out.add(j);
        return out;
    }

    /** The jobs a player has taken and not yet handed over. */
    public static List<CompoundTag> taken(UUID village, UUID player) {
        List<CompoundTag> out = new ArrayList<>();
        for (CompoundTag j : jobs(village)) if (j.getString("status").equals("open") && j.getString("maker").equals("player:" + player)) out.add(j);
        return out;
    }

    /** What a player would be paid for a board job on handing it over: everything but the town's fees and the carriage. */
    public static int pays(CompoundTag j) {
        long p = j.getInt("total") * 100L - j.getLong("tax") - j.getLong("licence") - j.getLong("carriage") - j.getLong("roundTown");
        return (int) ((Math.max(0, p) + 50) / 100);                        // to the nearest coin, the hall's change making it up
    }

    /** A player takes an order off the board: its maker now, to make and hand over by the day. */
    public static String takeJob(ServerLevel level, ServerPlayer p, UUID village, int n) {
        CompoundTag j = job(village, n);
        if (j == null || !j.getString("status").equals("board")) return "!That order's gone off the board.";
        if (mine(j, p)) return "!You can't take your own order.";
        long day = dayOf(level, village);
        j.putString("maker", "player:" + p.getUUID());
        j.putString("makerName", p.getGameProfile().getName());
        j.putString("status", "open");
        j.putLong("due", day + Math.max(2, j.getLong("due") - j.getLong("placed")));
        note(j, day, p.getGameProfile().getName() + " took it off the board");
        Accounts.dirty();
        return "It's yours: " + Bench.words(item(j.getString("item")), j.getInt("count")) + " for " + j.getString("custName") + " by day "
            + (j.getLong("due") + 1) + ". Hand it over here for " + pays(j) + "c.";
    }

    /** A player hands over what it made for a board job: the customer pays the balance, the player is paid. */
    public static String handIn(ServerLevel level, ServerPlayer p, UUID village, int n) {
        CompoundTag j = job(village, n);
        Villages.Village v = Villages.get(village);
        if (j == null || v == null || !j.getString("maker").equals("player:" + p.getUUID()) || !j.getString("status").equals("open")) return "!No such job of yours.";
        Item it = item(j.getString("item"));
        int count = j.getInt("count");
        int have = BuildOrders.carried(p, it);
        if (have < count) return "!You carry " + have + " of the " + count + " " + it.getDescription().getString().toLowerCase(Locale.ROOT) + ".";
        long day = dayOf(level, village);
        int owed = owed(j, day);
        Payer payer = Payer.valueOf(j.getString("payer"));
        if (owed > 0 && !canPay(level, village, payer, j.getString("payerId"), null, owed).isEmpty())
            return "!" + j.getString("custName") + " can't find the balance just now; keep it till tomorrow.";
        // The goods, as made, out of the player's pack and onto the job.
        List<ItemStack> goods = new ArrayList<>();
        int want = count;
        for (int i = 0; i < p.getInventory().getContainerSize() && want > 0; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!s.is(it)) continue;
            int k = Math.min(want, s.getCount());
            goods.add(s.split(k));
            want -= k;
        }
        p.getInventory().setChanged();
        j.put("goods", HolderLookupHolder.write(goods));
        if (owed > 0) { take(level, village, payer, j.getString("payerId"), null, owed, "the balance"); received(j, owed); }
        j.putLong("madeDay", day);
        j.putString("status", "ready");
        long before = j.getLong("toMaker");
        j.putBoolean("collect", true);
        deliver(level, v, j, null);
        Accounts.dirty();
        long got = j.getLong("toMaker") - before;
        return "Handed over. " + j.getString("custName") + " paid; " + Businesses.pence(got) + " to you" + (j.getInt("discount") > 0 ? " (" + j.getInt("discount") + "c off: it was late)" : "") + ".";
    }

    /** A player's job: past its grace, back to the trade. */
    static void playerJob(ServerLevel level, Villages.Village v, CompoundTag j) {
        long day = dayOf(level, v.id());
        if (day <= j.getLong("due") + PLAYER_GRACE) return;
        reputationLate(v.id(), j.getString("maker"));
        reassign(level, v, j, j.getString("makerName") + " never brought it");
        j.putLong("due", day + 2);
    }

    // ------------------------------------------------------------------ reputation

    static CompoundTag rep(UUID village, String makerKey) {
        return Accounts.sub(Accounts.sub(book(village), "rep"), makerKey);
    }

    /** A maker's name for its work, 0 to 100 (fifty for one nobody has ordered from). */
    public static int reputation(UUID village, String makerKey) {
        if (!hasBook(village)) return 50;
        CompoundTag r = rep(village, makerKey);
        int jobs = r.getInt("jobs");
        if (jobs == 0) return 50;
        double onTime = r.getInt("ontime") / (double) jobs;
        double grade = r.getInt("grade") / (double) jobs;
        return (int) Math.max(0, Math.min(100, Math.round(25 + 55 * onTime + 5 * grade - 4 * r.getInt("dropped"))));
    }

    /** Stars out of five, for the screen. */
    public static String stars(int rep) {
        int s = Math.max(1, Math.min(5, (rep + 10) / 20));
        return "*".repeat(s) + "-".repeat(5 - s);
    }

    static void reputation(UUID village, String makerKey, CompoundTag j, long day) {
        String key = makerKey;
        if (key.startsWith("town:") && !j.getString("hand").isEmpty()) key = "folk:" + j.getString("hand");
        CompoundTag r = rep(village, key);
        r.putInt("jobs", r.getInt("jobs") + 1);
        long made = j.contains("madeDay") ? j.getLong("madeDay") : day;
        if (made <= j.getLong("due")) r.putInt("ontime", r.getInt("ontime") + 1);
        else r.putInt("late", r.getInt("late") + 1);
        r.putInt("grade", r.getInt("grade") + j.getInt("grade"));
    }

    static void reputationLate(UUID village, String makerKey) {
        CompoundTag r = rep(village, makerKey);
        r.putInt("dropped", r.getInt("dropped") + 1);
    }

    static void reputationCancelled(UUID village, CompoundTag j) {
        if (j.getLong("due") < Accounts.dayNow()) reputationLate(village, j.getString("maker"));   // cancelled because it was late
    }

    /** A folk kept waiting three days and more by a folk maker takes it to the leader (the order of the day). */
    static void dispute(ServerLevel level, Villages.Village v, CompoundTag j, long day) {
        if (!j.getString("payer").equals(Payer.FOLK.name()) || !j.getString("maker").startsWith("folk:")) return;
        long late = (j.contains("madeDay") ? j.getLong("madeDay") : day) - j.getLong("due");
        if (late < 3) return;
        VillageFolkEntity a = findFolk(v.id(), j.getString("payerId")), b = findFolk(v.id(), j.getString("maker").substring(5));
        if (a == null || b == null) return;
        String key = a.getUUID() + "|" + b.getUUID();
        if (Docket.has(v.id(), Docket.Kind.DISPUTE, key)) return;
        String what = Bench.words(item(j.getString("item")), j.getInt("count"));
        CompoundTag c = Docket.post(level, v.id(), Docket.Kind.DISPUTE, key, a.displayNameCap() + " and " + b.displayNameCap() + ": late work",
            a.displayNameCap() + " ordered " + what + " from " + b.displayNameCap() + " and waited " + late + " days past the day agreed. "
                + b.displayNameCap() + " says good work takes the time it takes.", 1);
        c.putString("a", a.getUUID().toString());
        c.putString("an", a.displayNameCap());
        c.putString("b", b.getUUID().toString());
        c.putString("bn", b.displayNameCap());
        c.putString("about", "late work");
    }

    // ------------------------------------------------------------------ sabotage

    /** A town under siege loses work in its workshops: a stone through a roof, a bench burnt. Once a day, a job in ten. */
    static void siegeDamage(ServerLevel level, Villages.Village v, long day) {
        if (!SiegeWorks.besieged(v.id())) return;
        for (CompoundTag j : jobs(v.id())) {
            if (!j.getString("status").equals("open") || j.getDouble("worked") <= 0) continue;
            if (level.getRandom().nextInt(10) != 0) continue;
            double lost = j.getDouble("worked") * 0.25;
            j.putDouble("worked", j.getDouble("worked") - lost);
            note(j, day, "the siege hit " + j.getString("makerName") + "'s workshop: " + String.format(Locale.ROOT, "%.1f", lost) + " hours of work lost");
        }
    }

    // ------------------------------------------------------------------ status, for the screen

    /** How far along a job is: {makings got, makings wanted, hours worked, hours wanted} over it and its parts. */
    public static double[] progress(UUID village, CompoundTag j) {
        double got = 0, need = 0, worked = 0, hours = 0;
        for (CompoundTag x : family(village, j)) {
            for (Tag t : x.getList("lines", Tag.TAG_COMPOUND)) {
                CompoundTag l = (CompoundTag) t;
                if (l.getBoolean("part")) continue;
                got += Math.min(l.getInt("got"), l.getInt("need"));
                need += l.getInt("need");
            }
            worked += x.getDouble("worked");
            hours += x.getDouble("hours");
        }
        return new double[]{ got, need, worked, hours };
    }

    /** In a line: where it is ("making it: 40%", "waiting on 2 iron ingots", "made: 29c to pay"). */
    public static String stage(ServerLevel level, UUID village, CompoundTag j) {
        String s = j.getString("status");
        long day = dayOf(level, village);
        return switch (s) {
            case "board" -> "on the board, for a crafter to take";
            case "ready" -> {
                int owed = owed(j, day);
                yield owed > 0 ? "made: " + owed + "c to pay" + (j.getInt("total") - j.getInt("paid") - owed > 0 ? " (" + lateDiscount(j, day) + "c off for lateness)" : "")
                    : "paid: waiting to be collected";
            }
            case "delivered" -> "delivered on day " + (j.getLong("delivered") + 1);
            case "cancelled" -> "cancelled";
            case "forfeit" -> "never paid for: sold on";
            default -> {
                double[] p = progress(village, j);
                String w = j.getString("waiting");
                if (p[0] < p[1]) yield "makings " + (int) p[0] + " of " + (int) p[1] + (w.isEmpty() ? "" : ": waiting on " + w);
                yield p[3] <= 0 ? "at the bench" : "at the bench: " + (int) Math.round(100 * p[2] / p[3]) + "%" + (w.isEmpty() ? "" : " (" + w + ")");
            }
        };
    }

    /** The jobs a player ordered (newest first). */
    public static List<CompoundTag> ordersOf(UUID village, UUID player) {
        List<CompoundTag> out = new ArrayList<>();
        for (CompoundTag j : jobs(village)) {
            if (j.getInt("parent") == 0 && j.getString("payer").equals(Payer.PLAYER.name()) && j.getString("payerId").equals(player.toString())) out.add(j);
        }
        out.sort(Comparator.comparingInt((CompoundTag j) -> -j.getInt("n")));
        return out;
    }

    // ------------------------------------------------------------------ talk

    /** The makers' lines: taking an order, finishing it. */
    static final class Lines {
        static final String[] TAKEN = {
            "I'll put it on the bench after what's ahead of it.",
            "Leave it with me. I'll send word when it's done.",
            "Good. That's honest work, and you'll get honest work.",
            "Deposit's in. I'll start when the makings are.",
            "I've written it down. I don't forget what's written down.",
            "That'll keep me out of the tavern for a bit.",
            "Fair price for fair work. You'll have it.",
        };
        static final String[] DONE = {
            "It's done. Come and look at it, it's worth looking at.",
            "Finished. The balance and it's yours.",
            "Done, and done properly.",
            "That's off my bench. Next.",
            "Made. I'd put my name to it, so I have.",
            "There. Tell your friends who made it.",
        };
        static final String[] SORRY = {
            "It's taking longer than I said. It'll be right when it's done.",
            "Late, I know. The makings came late too.",
            "I'll knock a bit off for the wait.",
            "Not yet. Good work doesn't hurry.",
            "Tomorrow, I hope. Don't hold me to it.",
            "I've had a run of orders. Yours is next.",
        };

        static String pick(net.minecraft.util.RandomSource r, String[] lines) {
            return lines[r.nextInt(lines.length)];
        }
    }
}
