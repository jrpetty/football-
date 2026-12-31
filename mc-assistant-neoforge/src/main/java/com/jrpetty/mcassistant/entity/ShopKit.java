package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * [irontools] The kit folk move up with, and the shops that sell it.
 *
 * <p>A town's miners wore out stone picks for ever: a pick was changed only when it broke, and then for whatever the rack
 * held, so a soak's thirty-odd miners had two to seven iron picks among them and nobody bought better while a stone one
 * still cut. Now:
 * <ul>
 * <li><b>The ladder.</b> Each tool of the trades goes stone, iron, diamond, netherite (pick, axe, shovel, hoe and blade);
 *     the armour iron, then diamond; and the gear a town lives by besides: buckets, shears, flint and steel, rods. The
 *     town's age says how far up a shop may stock (Tiers: nothing of an age the town has not come to).</li>
 * <li><b>What a trade needs.</b> A miner wants an iron pick from the Stone Age (iron, gold and the deep ores break for
 *     nothing under a stone one) and a diamond pick from the Diamond Age (the obsidian for the Nether's gate breaks only to
 *     diamond); a woodcutter, a farmer and a hunter an iron tool from the Iron Age, diamond in the Nether Age. The watch's
 *     blades and armour stay the town's issue (WatchKit): a guard never pays for its kit.</li>
 * <li><b>Buying up.</b> A hand whose tool is below what its work needs, and whose purse runs to the better one with three
 *     days' living kept back, buys it (Purchases: at the counter or the shop it would go to, a firm's if a firm has it). Its
 *     old one is handed in for the rack, and the new one goes in its hand. Never on the slate: a tool that still cuts can wait.</li>
 * <li><b>A shop's stock.</b> A shop that buys in to sell on (the general store) stocks the ladder's next steps as folk want
 *     them, bought of the stores at the stores' price out of its till (Enterprise.restock; Businesses.order); a shop in the
 *     town's hands (the town's own counter) draws them from the stores on the town's account and its sales are the town's
 *     (StockKeeper; Businesses.sale).</li>
 * <li><b>Short.</b> Nothing is conjured. What the stores cannot spare, the shop asks for: the word goes down as wanted
 *     (InputWants), and the smith (Crafts.forge) and the shop's workshop (Workshop) make it up out of the stores' iron and
 *     diamonds, as far as the age's own saving allows, till the stores can spare what was asked.</li>
 * </ul>
 */
public final class ShopKit {

    private ShopKit() {}

    /** The tools, by kind, stone up to netherite. */
    static final Item[][] TOOLS = {
        { Items.STONE_PICKAXE, Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE },
        { Items.STONE_AXE, Items.IRON_AXE, Items.DIAMOND_AXE, Items.NETHERITE_AXE },
        { Items.STONE_SHOVEL, Items.IRON_SHOVEL, Items.DIAMOND_SHOVEL, Items.NETHERITE_SHOVEL },
        { Items.STONE_HOE, Items.IRON_HOE, Items.DIAMOND_HOE, Items.NETHERITE_HOE },
        { Items.STONE_SWORD, Items.IRON_SWORD, Items.DIAMOND_SWORD, Items.NETHERITE_SWORD } };
    /** The armour, iron then diamond, head to foot. */
    static final Item[][] ARMOUR = {
        { Items.IRON_HELMET, Items.DIAMOND_HELMET },
        { Items.IRON_CHESTPLATE, Items.DIAMOND_CHESTPLATE },
        { Items.IRON_LEGGINGS, Items.DIAMOND_LEGGINGS },
        { Items.IRON_BOOTS, Items.DIAMOND_BOOTS } };
    /** The gear besides. */
    static final Item[] GEAR = { Items.BUCKET, Items.SHEARS, Items.FLINT_AND_STEEL, Items.FISHING_ROD };

    /** Every piece of the kit, as the books name it. */
    private static final List<String> KEYS;
    private static final Set<Item> ITEMS = new LinkedHashSet<>();

    static {
        for (Item[] kind : TOOLS) for (Item it : kind) ITEMS.add(it);
        for (Item[] slot : ARMOUR) for (Item it : slot) ITEMS.add(it);
        for (Item it : GEAR) ITEMS.add(it);
        List<String> keys = new ArrayList<>();
        for (Item it : ITEMS) keys.add(Stockroom.key(new ItemStack(it)));
        KEYS = List.copyOf(keys);
    }

    /** The kit's wares by their names in the books, the tools first. */
    public static List<String> keys() {
        return KEYS;
    }

    /** Is this ware (a book's name) a piece of the kit? */
    public static boolean kit(String key) {
        return KEYS.contains(key);
    }

    /** Is this item a piece of the kit? */
    public static boolean kit(Item it) {
        return ITEMS.contains(it);
    }

    /** May a shop of this town stock it: the town has come to its age (Tiers); an iron pick from the Stone Age, as the rack
     *  makes them (Toolrack.tierFor: the mine's own iron back to it, and iron ore breaks for nothing under a stone pick). */
    static boolean allowed(ServerLevel level, UUID village, Item it) {
        Villages.Age age = Villages.ageOf(village);
        if (it == Items.IRON_PICKAXE && age.ordinal() >= Villages.Age.STONE.ordinal()) return true;
        return Tiers.allows(level, age, it);
    }

    // ------------------------------------------------------------------ what a trade needs

    /** The ladder of a trade's tool (stone up), or null for one with none (a rod, shears). */
    @Nullable
    static Item[] ladder(Toolrack.Tool tool) {
        return switch (tool) {
            case PICKAXE -> TOOLS[0];
            case AXE -> TOOLS[1];
            case HOE -> TOOLS[3];
            case SWORD -> TOOLS[4];
            default -> null;
        };
    }

    /** The trade's tool of this metal (2 stone, 3 iron, 4 diamond, 5 netherite), or null. */
    @Nullable
    static Item itemFor(Toolrack.Tool tool, int metal) {
        Item[] l = ladder(tool);
        int i = metal - 2;
        return l == null || i < 0 || i >= l.length ? null : l[i];
    }

    /** The metal this trade's work needs in this town now: 0 for a trade with no ladder or whose tool the town issues. */
    static int needTier(ServerLevel level, UUID village, StationTask task) {
        Toolrack.Tool tool = Toolrack.of(task);
        if (tool == null || ladder(tool) == null || task == StationTask.GUARD) return 0;
        Villages.Age age = Villages.ageOf(village);
        int need;
        if (task == StationTask.MINE) need = age.ordinal() >= Villages.Age.DIAMOND.ordinal() ? 4 : age.ordinal() >= Villages.Age.STONE.ordinal() ? 3 : 2;
        else need = age.ordinal() >= Villages.Age.NETHER.ordinal() ? 4 : age.ordinal() >= Villages.Age.IRON.ordinal() ? 3 : 2;
        // Nothing of an age the town has not come to: the best the age allows.
        while (need > 2) {
            Item it = itemFor(tool, need);
            if (it != null && allowed(level, village, it)) break;
            need--;
        }
        return need;
    }

    /** The best metal of this kind of tool it carries with its wear still in it (0 none). */
    static int carriedTier(VillageFolkEntity f, Toolrack.Tool tool) {
        int best = 0;
        ItemStack held = f.getMainHandItem();
        if (Toolrack.is(tool, held) && !Toolrack.worn(held)) best = Toolrack.metal(held);
        for (ItemStack s : f.getInventoryItems()) if (Toolrack.is(tool, s) && !Toolrack.worn(s)) best = Math.max(best, Toolrack.metal(s));
        return best;
    }

    /** What a hand keeps back of its purse when it buys a tool that can wait: three days' living, four coins at the least. */
    static double reserve(ServerLevel level, UUID village) {
        long now = level.getGameTime();
        Living l = LIVING.get(village);
        if (l == null || now < l.at() || now - l.at() >= LIVING_FOR) {
            l = new Living(now, Purchases.costOfLiving(level, village));
            LIVING.put(village, l);
        }
        return Math.max(4.0, Math.ceil(3 * l.cost()));
    }

    /** [lag442] A town's cost of living as last reckoned: every home's rent and every food's price gone through, for every folk that looked at a
     *  tool on the rack. It does not change while they stand there. */
    private record Living(long at, double cost) {}

    private static final Map<UUID, Living> LIVING = new java.util.concurrent.ConcurrentHashMap<>();
    /** How long it holds: ten seconds. */
    private static final int LIVING_FOR = 200;

    /** What this tool would cost this buyer at the seller it would go to (the counter, or a firm that has it). */
    static double priceAt(ServerLevel level, Villages.Village v, ItemStack one, VillageFolkEntity buyer) {
        double p = Purchases.priceEach(level, v.id(), one, buyer);
        return Math.min(p, Sellers.best(level, v, one, buyer, p, 1, true).price());
    }

    /** The most a firm may ask for one of this (Sellers.priceOf's cap: three fifths over the going price), coin. */
    static double mostItSells(ServerLevel level, UUID village, ItemStack one) {
        double going = Math.min(Market.askEach(level, village, one), Purchases.priceEach(level, village, one, null));
        return going * Businesses.MOST_OVER_GOING;
    }

    /** By the town, the kit its folk want and can pay for: {tick, wants}. Looked at once a minute. */
    private static final Map<UUID, Object[]> WANTS = new ConcurrentHashMap<>();

    /**
     * The kit the town's hands want now, by the ware: every hand whose tool is below what its work needs and whose purse runs
     * to the better one (three days' living kept back), once the town's folk buy their own. The shops' stock follows it.
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Integer> wants(ServerLevel level, UUID village) {
        if (village == null || !Purchases.open(village)) return Map.of();
        long now = level.getGameTime();
        Object[] c = WANTS.get(village);
        if (c != null && now >= (long) c[0] && now - (long) c[0] < 1200) return (Map<String, Integer>) c[1];
        Map<String, Integer> out = new HashMap<>();
        double reserve = reserve(level, village);
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || !f.isAlive()) continue;
            Toolrack.Tool tool = Toolrack.of(f.stationTask());
            int need = needTier(level, village, f.stationTask());
            if (tool == null || need <= 0 || carriedTier(f, tool) >= need) continue;
            Item it = itemFor(tool, need);
            if (it == null) continue;
            ItemStack one = new ItemStack(it);
            if (!f.mayUseTier(one) || !Purchases.canPay(f, Market.askEach(level, village, one) + reserve)) continue;
            out.merge(Stockroom.key(one), 1, Integer::sum);
        }
        Map<String, Integer> done = Map.copyOf(out);
        WANTS.put(village, new Object[]{ now, done });
        return done;
    }

    // ------------------------------------------------------------------ buying up

    /** When each hand last looked at buying up (ticks). */
    private static final Map<UUID, Long> LOOKED = new ConcurrentHashMap<>();
    /** How often a hand looks (ticks): once a minute. */
    static final long EVERY = 1200L;
    /** Bought up, by town: the books, the soak's tally and the tests. */
    private static final Map<UUID, Integer> BOUGHT = new ConcurrentHashMap<>();

    /** A block the tool is for, to put the best of it in hand. */
    private static BlockState workOf(Toolrack.Tool tool) {
        return switch (tool) {
            case AXE -> Blocks.OAK_LOG.defaultBlockState();
            case HOE -> Blocks.HAY_BLOCK.defaultBlockState();
            case SWORD -> Blocks.COBWEB.defaultBlockState();
            default -> Blocks.STONE.defaultBlockState();
        };
    }

    /**
     * A hand with a good tool of its trade, looked at once a minute (VillageFolkEntity.toolFromTheRack): its tool below what
     * its work needs and the better one on offer within its means, it buys it (Purchases: the counter or the firm it would
     * go to, its purse to the till), hands its old one in for the rack and works with the new. What it bought, or empty.
     */
    public static ItemStack upgrade(ServerLevel level, VillageFolkEntity f) {
        UUID village = f.ownerId();
        Toolrack.Tool tool = Toolrack.of(f.stationTask());
        if (village == null || tool == null || f.isBaby()) return ItemStack.EMPTY;
        long now = level.getGameTime();
        Long last = LOOKED.get(f.getUUID());
        if (last != null && now - last < EVERY && now >= last) return ItemStack.EMPTY;
        LOOKED.put(f.getUUID(), now);
        return buyUp(level, f, tool);
    }

    /** The buying up itself, whenever it is asked (tests call it straight). */
    static ItemStack buyUp(ServerLevel level, VillageFolkEntity f, Toolrack.Tool tool) {
        UUID village = f.ownerId();
        Villages.Village v = village == null ? null : Villages.get(village);
        if (v == null || !Purchases.pays(village, f, Purchases.Need.TOOL) || f.isPackFull()) return ItemStack.EMPTY;
        int need = needTier(level, village, f.stationTask());
        int have = carriedTier(f, tool);
        if (need <= 0 || have >= need) return ItemStack.EMPTY;
        double reserve = reserve(level, village);
        Predicate<ItemStack> ok = s -> Toolrack.is(tool, s) && !Toolrack.worn(s) && Toolrack.metal(s) > have && Toolrack.metal(s) <= need
            && f.mayUseTier(s)
            && Purchases.canPay(f, priceAt(level, v, s.copyWithCount(1), f) + reserve);
        if (Purchases.onOffer(level, village, ok).isEmpty()) return ItemStack.EMPTY;
        int purse = f.purse();
        int got = Purchases.get(level, f, ok, 1, Purchases.Need.TOOL);
        if (got <= 0) return ItemStack.EMPTY;
        ItemStack bought = Purchases.lastGot();
        int metal = Toolrack.metal(bought);
        // The old one handed in for the rack: the best of its kind under the new one's metal.
        ItemStack held = f.getMainHandItem();
        ItemStack old = ItemStack.EMPTY;
        if (Toolrack.is(tool, held) && Toolrack.metal(held) < metal) {
            old = held.copy();
            f.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        } else {
            ItemStack worst = ItemStack.EMPTY;
            for (ItemStack s : f.getInventoryItems()) {
                if (Toolrack.is(tool, s) && Toolrack.metal(s) < metal && (worst.isEmpty() || Toolrack.metal(s) > Toolrack.metal(worst))) worst = s;
            }
            final ItemStack w = worst;
            if (!w.isEmpty() && f.removeMatching(s -> s == w, 1) > 0) old = w.copy();
        }
        if (!old.isEmpty() && Toolrack.left(old) > 0) Crafts.store(level, v, old);
        f.equipBestTool(workOf(tool));
        BOUGHT.merge(village, 1, Integer::sum);
        String name = bought.getHoverName().getString().toLowerCase(java.util.Locale.ROOT);
        f.brain("bought " + (name.startsWith("a") || name.startsWith("i") ? "an " : "a ") + name + " for its work, out of its own purse ("
            + (purse - f.purse()) + " coins)" + (old.isEmpty() ? "" : "; its old one handed in for the rack"));
        com.mojang.logging.LogUtils.getLogger().info("[MCA-KIT] {}: {} the {} bought {} ({} coins; had metal {})", Villages.name(village), f.displayNameCap(),
            f.stationTask().label, name, purse - f.purse(), have);
        if (level.getRandom().nextInt(3) == 0) FolkTalk.speak(f, line(level, name));
        return bought;
    }

    /** What a hand says of its new tool: dry, a few ways. */
    static String line(ServerLevel level, String name) {
        return FolkTalk.pick(level.getRandom(),
            "New " + name + ". The old one had opinions about rock.",
            "Paid for a " + name + ". My purse is lighter and so, I'm told, will the work be.",
            "A " + name + ". It cost what it cost. It cuts.",
            "Bought a " + name + ". The stone one is someone else's problem now.",
            "There goes a week's coin on a " + name + ". It had better earn it.",
            "A " + name + " at last. I'll stop pretending the old one was fine.",
            "Spent good coin on a " + name + ". Don't tell me it was a bargain; I know.");
    }

    /** Bought up in this town since the start. */
    public static int boughtUp(UUID village) {
        return BOUGHT.getOrDefault(village, 0);
    }

    // ------------------------------------------------------------------ the shops' asks

    /** village -> item -> {the day it was last asked for, how many, who asked}. */
    private static final Map<UUID, Map<Item, Object[]>> ASKS = new ConcurrentHashMap<>();

    /**
     * A shop wanted so many of a piece of kit and the stores could not spare them: the word goes down as wanted (InputWants),
     * and the smith and the shop's workshop make them up out of the stores (Crafts.forge, the workshop's book) while it stands.
     */
    static void ask(ServerLevel level, UUID village, String who, Item it, int n) {
        if (village == null || it == null || n <= 0) return;
        demandOnce();
        long day = Accounts.dayNow();
        Map<Item, Object[]> m = ASKS.computeIfAbsent(village, k -> new ConcurrentHashMap<>());
        Object[] a = m.get(it);
        boolean fresh = a == null || (long) a[0] < day;
        int was = a == null || (long) a[0] < day - 1 ? 0 : (int) a[1];
        m.put(it, new Object[]{ day, Math.max(was, Math.min(16, n)), who });
        InputWants.want(village, it, n);
        if (fresh) com.mojang.logging.LogUtils.getLogger().info("[MCA-KIT] {}: {} asks for {} {}: the stores have none to spare",
            Villages.name(village), who, n, Stockroom.key(new ItemStack(it)).replace("minecraft:", ""));
    }

    /** How many of this the shops have asked for in the last two days and not had. */
    public static int asked(@Nullable UUID village, Item it) {
        Map<Item, Object[]> m = village == null ? null : ASKS.get(village);
        Object[] a = m == null ? null : m.get(it);
        if (a == null || (long) a[0] < Accounts.dayNow() - 1) return 0;
        return (int) a[1];
    }

    /** Who asked for it last ("Wren's Store"), or null. */
    @Nullable
    public static String askedBy(@Nullable UUID village, Item it) {
        Map<Item, Object[]> m = village == null ? null : ASKS.get(village);
        Object[] a = m == null ? null : m.get(it);
        return a == null || asked(village, it) <= 0 ? null : (String) a[2];
    }

    /** So many of an asked-for piece had: off the ask. */
    static void met(@Nullable UUID village, Item it, long n) {
        Map<Item, Object[]> m = village == null ? null : ASKS.get(village);
        Object[] a = m == null ? null : m.get(it);
        if (a == null) return;
        int left = (int) Math.max(0, (int) a[1] - n);
        if (left <= 0) m.remove(it);
        else m.put(it, new Object[]{ a[0], left, a[2] });
    }

    /** What the stores are short of what the shops asked for: the ask, less what they can spare now. */
    static int shortOf(ServerLevel level, UUID village, Item it) {
        int n = asked(village, it);
        if (n <= 0) return 0;
        return Math.max(0, n - Businesses.spareFor(level, village, new ItemStack(it)));
    }

    /** Everything asked for now, for the shop's workshop's book: item to how many more the stores should hold. */
    static Map<Item, Integer> shortages(ServerLevel level, UUID village) {
        Map<Item, Integer> out = new HashMap<>();
        Map<Item, Object[]> m = ASKS.get(village);
        if (m == null) return out;
        for (Item it : m.keySet()) {
            int s = shortOf(level, village, it);
            if (s > 0) out.put(it, s);
        }
        return out;
    }

    private static volatile boolean demanded;

    /** The shops' asks on the shop's workshop's book (Workshop.demand): so many more in the stores than they hold now. */
    static void demandOnce() {
        if (demanded) return;
        demanded = true;
        Workshop.demand("the shops' asks for kit", (level, v, want) -> {
            for (Map.Entry<Item, Integer> e : shortages(level, v.id()).entrySet()) {
                want.accept(e.getKey(), Market.stock(level, v.id(), s -> s.is(e.getKey())) + e.getValue());
            }
        });
    }

    // ------------------------------------------------------------------ tests

    public static void resetForTests() {
        WANTS.clear();
        LOOKED.clear();
        BOUGHT.clear();
        ASKS.clear();
    }

    /** Tests: the buying up, now, whatever the minute. */
    public static ItemStack buyUpForTests(ServerLevel level, VillageFolkEntity f) {
        Toolrack.Tool tool = Toolrack.of(f.stationTask());
        WANTS.clear();
        return tool == null ? ItemStack.EMPTY : buyUp(level, f, tool);
    }

    /** Tests: the wants afresh. */
    public static Map<String, Integer> wantsForTests(ServerLevel level, UUID village) {
        WANTS.remove(village);
        return wants(level, village);
    }

    /** Tests: the metal a trade needs here now. */
    public static int needForTests(ServerLevel level, UUID village, StationTask task) {
        return needTier(level, village, task);
    }

    /** Tests: what the market holds of a ware of its own (the stores' count past what the firms hold bonded in them). */
    public static long marketOwnForTests(ServerLevel level, UUID village, Item it) {
        Villages.forgetStock();
        return Bonded.marketOwn(level, village, Stockroom.key(new ItemStack(it)));
    }
}
