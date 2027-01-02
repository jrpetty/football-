package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * [eras] Barter: what a town does with a surplus before it has coin (EconomyEra's second stage), and how anybody deals
 * in a town with no coin.
 *
 * <ul>
 * <li><b>The keep.</b> Each morning a producer keeps a share of what it made yesterday as its own: goods of the kind its
 *     trade made, worth a sixth of its day's work at most, out of the stores into its pack (never while the town is short
 *     of them). The stores still feed the town's works and its larder.</li>
 * <li><b>The swaps.</b> Each morning folk with something over pair with folk who want it: food for a folk with none in its
 *     pack, the thing it loves to be given (flowers, a book, fish, wool, a sweet, a gold nugget), at what each is worth
 *     (the worth list: BaseWorth, made things by their recipes: Prices). A swap wants two folk who each want what the
 *     other has; where there is no such pair the want is counted as missed, the friction coin will take away. The
 *     market day is the barter fair: twice the round, and the chronicle has its tally.</li>
 * <li><b>The passing traders</b> deal in kind with a town that has no coin: on its market day they take some of its
 *     glut (timber, stone, food over a good reserve) and leave what it is short of (wool for its beds, first), at what
 *     each is worth less their margin.</li>
 * <li><b>The player.</b> At a stall's counter a player's goods are swapped for the counter's at what each is worth; in
 *     the commons what a player brings is a contribution to the stores, and a citizen who has given draws on them.</li>
 * </ul>
 * Nothing here is made: every good moves between the stores, packs and the traders' packs (Mint.Reason.BOUGHT).
 */
public final class Barter {

    private Barter() {}

    /** A sixth of a producer's day's work, at most, is its own. */
    static final int KEEP_ONE_IN = 6;
    /** The most of its own goods a folk keeps in its pack (it swaps or eats the rest before keeping more). */
    static final int KEEP_MOST = 12, KEEP_A_DAY = 6;
    /** The traders' margin: they give three quarters of what they take is worth. */
    static final double TRADERS_GIVE = 0.75;
    /** What a stall gives back of a player's goods' worth (the town's margin). */
    static final double STALL_GIVES = 0.9;

    /** The day's tally, by town: {swaps, missed, kept, day}. */
    private static final Map<UUID, long[]> TALLY = new ConcurrentHashMap<>();
    /** The day's best swaps, in words, by town (the gazette's). */
    private static final Map<UUID, List<String>> LINES = new ConcurrentHashMap<>();
    /** The day each folk last swapped, and the day it last went without. */
    private static final Map<UUID, Long> SWAPPED = new ConcurrentHashMap<>(), MISSED = new ConcurrentHashMap<>();

    static void resetForTests() {
        SHARED.clear();
        TALLY.clear();
        LINES.clear();
        SWAPPED.clear();
        MISSED.clear();
    }

    // ------------------------------------------------------------------ what a thing is worth

    /** What one of these is worth in a swap: the worth list's, never under a hundredth. */
    public static double worth(ItemStack s) {
        if (s.isEmpty()) return 0;
        return Math.max(0.01, Prices.each(s.getItem()));
    }

    /** What a whole stack is worth in a swap. */
    public static double worthOf(ItemStack s) {
        return worth(s) * s.getCount();
    }

    /** A good a folk may keep and swap: on the market's board, not a tool, not the works' timber, stone, coal and ore. */
    public static boolean swappable(ItemStack s) {
        if (s.isEmpty() || s.isDamageableItem() || Market.isCoin(s)) return false;
        Market.Good g = Market.goodFor(s);
        if (g == null) return false;
        return switch (g.need()) {
            case LOGS, STONE, COAL, IRON, DIAMOND, OBSIDIAN -> false;
            default -> true;
        };
    }

    // ------------------------------------------------------------------ the morning

    /** Barter's morning (EconomyEra.morning, in a barter town): the keep, then the swaps (twice on the fair). */
    static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        long[] t = new long[]{ 0, 0, 0, day };
        TALLY.put(id, t);
        LINES.put(id, new ArrayList<>());
        keep(level, v, day, t);
        boolean fair = Market.marketDay(id, day);
        swaps(level, v, day, t);
        if (fair) swaps(level, v, day, t);
        Ledger.note(id, "barter.day", day + "|" + t[0] + "|" + t[1] + "|" + t[2] + "|" + (fair ? 1 : 0));
        long all = parse(Ledger.note(id, "barter.all"));
        Ledger.note(id, "barter.all", Long.toString(all + t[0]));
        if (fair && t[0] > 0) Villages.tell(id, day, "the barter fair: " + t[0] + (t[0] == 1 ? " swap" : " swaps") + " struck on the square"
            + (t[1] > 0 ? ", and " + t[1] + " went home without what they came for" : ""));
    }

    /** The keep: each producer's share of yesterday's work, out of the stores into its pack. */
    static void keep(ServerLevel level, Villages.Village v, long day, long[] tally) {
        UUID id = v.id();
        Map<String, Map<AssistantEntity.StationTask, Integer>> made = Economy.yesterdayMakers(id);
        if (made.isEmpty()) return;
        java.util.Set<Villages.Task> short_ = java.util.EnumSet.noneOf(Villages.Task.class);
        for (Villages.Need n : Villages.needs(level, id)) short_.add(n.task());
        for (AssistantEntity a : Villages.folkOf(id)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby()) continue;
            int worth = Economy.madeYesterday(f);
            if (worth <= 0) continue;
            double share = worth / (double) KEEP_ONE_IN;
            for (Map.Entry<String, Map<AssistantEntity.StationTask, Integer>> e : made.entrySet()) {
                if (share <= 0.05) break;
                if (!e.getValue().containsKey(f.stationTask())) continue;
                Item it = item(e.getKey());
                if (it == null || it == Items.AIR) continue;
                ItemStack one = new ItemStack(it);
                if (!swappable(one)) continue;
                Market.Good g = Market.goodFor(one);
                if (g != null && g.need() != Villages.Task.NONE && short_.contains(g.need())) continue;   // the town short of it: none kept
                Predicate<ItemStack> same = s -> s.is(it);
                if (f.countCarried(same) >= KEEP_MOST) continue;
                int n = (int) Math.min(KEEP_A_DAY, Math.max(1, Math.floor(share / worth(one))));
                n = Math.min(n, Math.min(e.getValue().get(f.stationTask()), KEEP_MOST - f.countCarried(same)));
                if (n <= 0 || Market.stock(level, id, same) < n + 4) continue;
                int kept = 0;
                for (ItemStack s : fromStores(level, v, same, n)) {
                    ItemStack left = f.insertGiven(s);
                    kept += s.getCount() - left.getCount();
                    if (!left.isEmpty()) Market.intoStores(level, id, left);
                }
                tally[2] += kept;
                share -= kept * worth(one);
            }
        }
    }

    /** Up to n of a thing out of the stores, as the stacks themselves (a share, a swap, a draw): moved, never made. */
    static List<ItemStack> fromStores(ServerLevel level, Villages.Village v, Predicate<ItemStack> what, int n) {
        List<ItemStack> got = Services.take(level, v.id(), what, n);
        for (ItemStack s : got) Economy.storesOut(v.id(), s, s.getCount());
        Villages.forgetStock();
        Budget.forget(v.id());
        return got;
    }

    @Nullable
    static Item item(String id) {
        try {
            ResourceLocation k = id.contains(":") ? ResourceLocation.parse(id) : ResourceLocation.withDefaultNamespace(id);
            return BuiltInRegistries.ITEM.containsKey(k) ? BuiltInRegistries.ITEM.get(k) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** What a folk would swap for, most wanted first: food if it has none, then what it loves to be given. */
    static List<Predicate<ItemStack>> wants(VillageFolkEntity f) {
        List<Predicate<ItemStack>> out = new ArrayList<>();
        if (f.countFood() < 3) out.add(s -> s.get(net.minecraft.core.component.DataComponents.FOOD) != null && swappable(s));
        Predicate<ItemStack> loved = loved(f);
        if (loved != null && f.countCarried(loved) == 0) out.add(loved);
        return out;
    }

    /** What it loves to be given, as goods a folk might have (null: nothing a neighbour could have). */
    @Nullable
    static Predicate<ItemStack> loved(VillageFolkEntity f) {
        if (!f.persona().rolled()) return null;
        return switch (f.persona().loves()) {
            case FLOWERS -> s -> s.is(ItemTags.SMALL_FLOWERS);
            case SWEETS -> s -> s.is(Items.COOKIE) || s.is(Items.CAKE) || s.is(Items.PUMPKIN_PIE) || s.is(Items.HONEY_BOTTLE);
            case BOOKS -> s -> s.is(Items.BOOK) || s.is(Items.PAPER);
            case FISH -> s -> s.is(ItemTags.FISHES);
            case WOOL -> s -> s.is(ItemTags.WOOL);
            case GOLD -> s -> s.is(Items.GOLD_NUGGET);
            case GEMS -> s -> s.is(Items.EMERALD) || s.is(Items.AMETHYST_SHARD) || s.is(Items.LAPIS_LAZULI);
            default -> null;
        };
    }

    /** What it has over that a neighbour might take: its own goods, a few of its food kept back. */
    public static List<ItemStack> over(VillageFolkEntity f) {
        List<ItemStack> out = new ArrayList<>();
        Predicate<ItemStack> loved = loved(f);
        int food = 0;
        for (ItemStack s : f.getInventoryItems()) {
            if (!swappable(s) || (loved != null && loved.test(s))) continue;
            boolean isFood = s.get(net.minecraft.core.component.DataComponents.FOOD) != null;
            int spare = s.getCount();
            if (isFood) {
                int keepBack = Math.max(0, 3 - food);
                food += s.getCount();
                spare -= Math.min(spare, keepBack);
            }
            if (spare > 0) out.add(s.copyWithCount(spare));
        }
        return out;
    }

    /** The swaps: every folk that wants something looks for a neighbour who has it over and wants something it has over. */
    static void swaps(ServerLevel level, Villages.Village v, long day, long[] tally) {
        UUID id = v.id();
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(id)) if (a instanceof VillageFolkEntity f && !f.isBaby() && f.persona().rolled()) folk.add(f);
        if (folk.size() < 2) return;
        Collections.shuffle(folk, new java.util.Random(id.getLeastSignificantBits() ^ day * 7919L ^ tally[0]));
        for (VillageFolkEntity a : folk) {
            if (SWAPPED.getOrDefault(a.getUUID(), -1L) == day && tally[0] > 0 && a.getRandom().nextInt(2) == 0) continue;
            List<Predicate<ItemStack>> want = wants(a);
            if (want.isEmpty()) continue;
            boolean done = false;
            for (Predicate<ItemStack> w : want) {
                for (VillageFolkEntity b : folk) {
                    if (b == a) continue;
                    ItemStack theirs = first(over(b), w);
                    if (theirs.isEmpty()) continue;
                    // What b would take: something of a's it wants, or, wanting nothing, any of a's goods worth as much.
                    List<Predicate<ItemStack>> bWants = wants(b);
                    ItemStack mine = ItemStack.EMPTY;
                    for (Predicate<ItemStack> bw : bWants) {
                        mine = first(over(a), bw);
                        if (!mine.isEmpty()) break;
                    }
                    if (mine.isEmpty()) continue;
                    if (swap(a, mine, b, theirs)) {
                        tally[0]++;
                        SWAPPED.put(a.getUUID(), day);
                        SWAPPED.put(b.getUUID(), day);
                        List<String> lines = LINES.computeIfAbsent(id, k -> new ArrayList<>());
                        if (lines.size() < 6) lines.add(a.displayNameCap() + " swapped " + words(mine) + " for " + b.displayNameCap() + "'s " + words(theirs));
                        done = true;
                        break;
                    }
                }
                if (done) break;
            }
            if (!done) {
                tally[1]++;
                MISSED.put(a.getUUID(), day);
            }
        }
    }

    private static ItemStack first(List<ItemStack> goods, Predicate<ItemStack> w) {
        for (ItemStack s : goods) if (w.test(s)) return s;
        return ItemStack.EMPTY;
    }

    /**
     * One swap at what each is worth: a gives some of {@code mine}, b some of {@code theirs}, the two sides as near
     * equal as whole goods allow (the dearer side one piece, the cheaper as many as make it up). Out of their packs and
     * into each other's; what does not fit goes back. Returns whether anything changed hands.
     */
    public static boolean swap(VillageFolkEntity a, ItemStack mine, VillageFolkEntity b, ItemStack theirs) {
        double wa = worth(mine), wb = worth(theirs);
        int give, get;
        if (wb >= wa) {
            get = 1;
            give = (int) Math.max(1, Math.round(wb / wa));
        } else {
            give = 1;
            get = (int) Math.max(1, Math.round(wa / wb));
        }
        give = Math.min(give, mine.getCount());
        get = Math.min(get, theirs.getCount());
        if (give <= 0 || get <= 0) return false;
        // Fair to within half again: no folk gives three loaves for a seed.
        double gv = give * wa, tv = get * wb;
        if (gv > tv * 1.6 + 0.05 || tv > gv * 1.6 + 0.05) return false;
        int took = a.removeMatching(s -> ItemStack.isSameItemSameComponents(s, mine), give);
        int got = b.removeMatching(s -> ItemStack.isSameItemSameComponents(s, theirs), get);
        if (took != give || got != get) {
            if (took > 0) a.insertItem(mine.copyWithCount(took));
            if (got > 0) b.insertItem(theirs.copyWithCount(got));
            return false;
        }
        ItemStack backA = a.insertItem(theirs.copyWithCount(got));
        ItemStack backB = b.insertItem(mine.copyWithCount(took));
        if (!backA.isEmpty()) a.spawnAtLocation(backA);
        if (!backB.isEmpty()) b.spawnAtLocation(backB);
        return true;
    }

    static String words(ItemStack s) {
        return s.getCount() + " " + s.getHoverName().getString().toLowerCase(Locale.ROOT);
    }

    private static long parse(@Nullable String s) {
        try { return s == null || s.isEmpty() ? 0 : Long.parseLong(s); } catch (NumberFormatException e) { return 0; }
    }

    // ------------------------------------------------------------------ [econ7] the pedlar, in kind

    /** [econ7] What the pedlar asks over a thing's coin price, taking goods for it: its carriage and its trouble. */
    static final double PEDLAR_OVER = 1.25;

    /** [econ7] What the pedlar takes, in the order it takes it, and what the town keeps back of each (fixed, and a head). */
    private record Kind(Predicate<ItemStack> what, net.minecraft.world.item.Item like, int keep, int keepHead) {}

    private static final List<Kind> PEDLAR_TAKES = List.of(
        new Kind(s -> s.is(Items.LEATHER), Items.LEATHER, 0, 0),
        new Kind(s -> s.is(net.minecraft.tags.ItemTags.WOOL), Items.WHITE_WOOL, 8, 0),
        new Kind(s -> s.is(net.minecraft.tags.ItemTags.LOGS), Items.OAK_LOG, EconomyEra.TIMBER_BASE, 1),
        new Kind(s -> s.is(Items.COBBLESTONE), Items.COBBLESTONE, 32, 0),
        new Kind(s -> s.is(Items.STONE), Items.STONE, 32, 0));

    /**
     * [econ7] A town with no coin pays a pedlar in kind (a farmer's buckets, a trade's kit, the drover's pair): goods out of
     * its stores worth the coin price and a quarter over, hides and wool first, then timber over a small woodpile (two dozen
     * and a log a head), then stone over its heap; never food, which the town lives on. All or nothing. Returns what it gave, in words, or null
     * if its stores could not spare it. Before this a town founded in the commons could buy nothing a pedlar sells: its
     * farmers tilled their fields dry for want of a bucket, and its crops came up at a third of the pace.
     */
    @Nullable
    public static String payPedlar(ServerLevel level, Villages.Village v, double coins) {
        if (coins <= 0) return "";
        UUID id = v.id();
        int head = Math.max(1, Villages.headcount(id));
        double want = coins * PEDLAR_OVER, can = 0;
        int[] take = new int[PEDLAR_TAKES.size()];
        for (int i = 0; i < PEDLAR_TAKES.size() && can < want; i++) {
            Kind k = PEDLAR_TAKES.get(i);
            double each = worth(new ItemStack(k.like()));
            int spare = Market.stock(level, id, k.what()) - k.keep() - k.keepHead() * head;
            if (spare <= 0 || each <= 0) continue;
            int n = (int) Math.min(spare, Math.ceil((want - can) / each));
            take[i] = n;
            can += n * each;
        }
        if (can < want) return null;
        List<String> gave = new ArrayList<>();
        for (int i = 0; i < take.length; i++) {
            if (take[i] <= 0) continue;
            Kind k = PEDLAR_TAKES.get(i);
            if (!TownWork.take(level, v, k.what(), take[i])) return gave.isEmpty() ? null : String.join(", ", gave);
            gave.add(take[i] + " " + new ItemStack(k.like()).getHoverName().getString().toLowerCase(Locale.ROOT));
        }
        return String.join(", ", gave);
    }

    // ------------------------------------------------------------------ the passing traders, in kind

    /**
     * Market day in a town with no coin (Market.tick, in place of the traders' coin): the passing traders take some of its
     * glut (timber over a big woodpile, stone over a heap, food over a full larder) and leave wool for the beds that wait
     * for it, at what each is worth less their margin. Nothing taken that the town is short of; nothing given it has.
     * Returns what they left, in worth.
     */
    public static double traders(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        int beds = Market.bedsShort(id);
        if (beds <= 0) return 0;
        int head = Math.max(1, Villages.headcount(id));
        java.util.Set<Villages.Task> short_ = java.util.EnumSet.noneOf(Villages.Task.class);
        for (Villages.Need n : Villages.needs(level, id)) short_.add(n.task());
        int foodKeep = Math.max(256, 3 * Villages.larderForBirth(id));
        int foodStock = Villages.stock(level, v.centre(), Villages.Task.FOOD, Villages.storesRadius(id));
        double want = beds * 3 * worth(new ItemStack(Items.WHITE_WOOL));     // three wool to a bed
        double took = 0;
        List<String> gave = new ArrayList<>();
        for (Market.Good g : Market.GOODS) {
            if (took >= want / TRADERS_GIVE) break;
            int keep = switch (g.need()) {
                case LOGS -> g.name().equals("Logs") ? Math.max(256, 8 * head) : -1;
                case STONE -> g.name().equals("Cobblestone") ? Math.max(384, 12 * head) : -1;
                case FOOD -> foodStock > foodKeep ? 128 : -1;
                default -> -1;
            };
            if (keep < 0 || short_.contains(g.need())) continue;
            int have = Market.stock(level, id, g.what());
            int n = Math.min(128, have - keep);
            if (g.need() == Villages.Task.FOOD) n = Math.min(n, foodStock - foodKeep);
            double each = g.value();
            if (n < 16 || each <= 0) continue;
            n = (int) Math.min(n, Math.ceil((want / TRADERS_GIVE - took) / each));
            if (n <= 0 || !TownWork.take(level, v, g.what(), n)) continue;
            took += n * each;
            gave.add(n + " " + g.name().toLowerCase(Locale.ROOT));
        }
        if (took <= 0) return 0;
        int wool = (int) Math.floor(took * TRADERS_GIVE / worth(new ItemStack(Items.WHITE_WOOL)));
        wool = Math.min(wool, beds * 3);
        if (wool > 0) {
            ItemStack in = Mint.make(Mint.Reason.BOUGHT, new ItemStack(Items.WHITE_WOOL, wool), "Barter.traders");
            ItemStack left = Market.intoStores(level, id, in);
            if (!left.isEmpty()) net.minecraft.world.level.block.Block.popResource(level, v.centre().above(), left);
        }
        Villages.tell(id, day, "passing traders took " + String.join(", ", gave) + " and left " + wool + " wool for the beds, goods for goods");
        return wool * worth(new ItemStack(Items.WHITE_WOOL));
    }

    // ------------------------------------------------------------------ between towns, in kind

    /** The goods a town would part with in a swap with another: its timber, stone and food over a good reserve, worth. */
    public static double glutWorth(ServerLevel level, Villages.Village v) {
        double w = 0;
        for (Object[] g : glut(level, v)) w += (Integer) g[1] * ((Market.Good) g[0]).value();
        return w;
    }

    /** Its glut, good by good: {Good, how many over its reserve}. */
    static List<Object[]> glut(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        int head = Math.max(1, Villages.headcount(id));
        int foodKeep = Math.max(256, 3 * Villages.larderForBirth(id));
        int foodStock = Villages.stock(level, v.centre(), Villages.Task.FOOD, Villages.storesRadius(id));
        List<Object[]> out = new ArrayList<>();
        for (Market.Good g : Market.GOODS) {
            int keep = switch (g.need()) {
                case LOGS -> g.name().equals("Logs") ? Math.max(256, 8 * head) : -1;
                case STONE -> g.name().equals("Cobblestone") ? Math.max(384, 12 * head) : -1;
                case FOOD -> foodStock > foodKeep ? 128 : -1;
                default -> -1;
            };
            if (keep < 0 || g.value() <= 0) continue;
            int n = Math.min(256, Market.stock(level, id, g.what()) - keep);
            if (g.need() == Villages.Task.FOOD) n = Math.min(n, foodStock - foodKeep);
            if (n >= 16) out.add(new Object[]{ g, n });
        }
        // [swap486] And what a mining town has most of: its lapis, its copper, its redstone. (A young town with two hundred lapis and seventy copper
        // laid by had nothing it could offer for a strand of wool: only timber, cobble and food counted, and it was short of all three.)
        for (net.minecraft.world.item.Item it : new net.minecraft.world.item.Item[]{ Items.LAPIS_LAZULI, Items.COPPER_INGOT, Items.REDSTONE }) {
            Market.Good g = Market.goodFor(new ItemStack(it));
            if (g == null || g.value() <= 0) continue;
            int n = Math.min(256, Market.stock(level, id, g.what()) - MINERALS_KEPT);
            if (n >= 16) out.add(new Object[]{ g, n });
        }
        return out;
    }

    /** [swap486] What a town keeps of each of its minerals when it swaps with another. */
    private static final int MINERALS_KEPT = 48;

    /**
     * A town pays another in goods (TownImports, a town or its customer with no coin): off its glut, worth {@code worth}
     * at the worth list's prices, out of its stores into the other's. Returns the worth handed over.
     */
    public static double payInKind(ServerLevel level, Villages.Village from, ServerLevel toLevel, Villages.Village to, double worth) {
        double paid = 0;
        for (Object[] g : glut(level, from)) {
            if (paid >= worth) break;
            Market.Good good = (Market.Good) g[0];
            int n = (int) Math.min((Integer) g[1], Math.ceil((worth - paid) / good.value()));
            if (n <= 0) continue;
            List<ItemStack> taken = new ArrayList<>();
            int got = 0;
            for (int left = n; left > 0; ) {
                ItemStack one = firstOf(level, from, good.what());
                if (one.isEmpty()) break;
                int k = Math.min(left, one.getMaxStackSize());
                if (!TownWork.take(level, from, s -> ItemStack.isSameItemSameComponents(s, one), k)) break;
                taken.add(one.copyWithCount(k));
                got += k;
                left -= k;
            }
            for (ItemStack s : taken) {
                ItemStack rest = Market.intoStores(toLevel, to.id(), s);
                if (!rest.isEmpty()) net.minecraft.world.level.block.Block.popResource(toLevel, to.centre().above(), rest);
            }
            paid += got * good.value();
        }
        return paid;
    }

    /** One of whatever answers {@code what} in the town's stores, as a pattern (not taken). */
    private static ItemStack firstOf(ServerLevel level, Villages.Village v, Predicate<ItemStack> what) {
        for (net.minecraft.core.BlockPos p : Villages.storeChests(level, v.id())) {
            if (!(level.getBlockEntity(p) instanceof net.minecraft.world.Container c)) continue;
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (!s.isEmpty() && what.test(s)) return s.copyWithCount(1);
            }
        }
        return ItemStack.EMPTY;
    }

    // ------------------------------------------------------------------ the player

    /**
     * A player at a stall's counter in a town with no coin (Market.deal): goods in hand swapped for the counter's at what
     * each is worth, the town keeping a tenth; in the commons, goods given to the stores are the player's contribution,
     * and a citizen who has given draws on the stores up to what it gave. Empty-handed: what the counter's lot would cost.
     */
    public static String atStall(ServerLevel level, Villages.Village v, Player p, ItemStack shown) {
        UUID id = v.id();
        ItemStack hand = p.getMainHandItem();
        boolean commons = EconomyEra.commons(id);
        if (!hand.isEmpty() && Market.isCoin(hand)) return EconomyEra.refusesCoin(id);
        if (hand.isEmpty()) {
            if (shown.isEmpty()) return commons ? "The counter's bare. In the commons, bring what you can spare and draw what you need."
                : "Nothing on this counter today. Bring goods to swap.";
            Market.Good g = Budget.goodFor(shown);
            if (g == null) return "That's not to be had.";
            if (commons) return draw(level, v, p, shown, g);
            double lot = g.bundle() * worth(shown);
            return lot(g, shown) + " is worth " + String.format(Locale.ROOT, "%.1f", lot) + " in goods. Hold out something to swap for it.";
        }
        Market.Good mine = Market.goodFor(hand);
        if (mine == null || worth(hand) <= 0.01) return "Nobody here wants " + hand.getHoverName().getString() + " in a swap.";
        if (commons || shown.isEmpty()) return give(level, v, p, hand);
        Market.Good theirs = Budget.goodFor(shown);
        if (theirs == null) return "That's not to be had.";
        Predicate<ItemStack> same = s -> ItemStack.isSameItemSameComponents(s, shown);
        int spare = Math.min(Market.stock(level, id, same), Budget.spare(level, id, shown));
        double each = worth(shown);
        double offered = worthOf(hand) * STALL_GIVES;
        int n = (int) Math.min(Math.min(spare, theirs.bundle() * 4), Math.floor(offered / each));
        if (n <= 0) {
            return spare <= 0 ? "They can't spare " + shown.getHoverName().getString().toLowerCase(Locale.ROOT) + " just now."
                : "Your " + hand.getHoverName().getString().toLowerCase(Locale.ROOT) + " won't run to one " + shown.getHoverName().getString().toLowerCase(Locale.ROOT)
                    + ": it's worth " + String.format(Locale.ROOT, "%.2f", each) + ", and yours " + String.format(Locale.ROOT, "%.2f", worth(hand) * STALL_GIVES) + " each to the town.";
        }
        List<ItemStack> goods = fromStores(level, v, same, n);
        n = 0;
        for (ItemStack s : goods) n += s.getCount();
        if (n <= 0) return "They've not got that to spare just now.";
        int pay = (int) Math.min(hand.getCount(), Math.ceil(n * each / (worth(hand) * STALL_GIVES)));
        ItemStack paid = hand.split(pay);
        ItemStack left = Market.intoStores(level, id, paid);
        if (!left.isEmpty()) net.minecraft.world.level.block.Block.popResource(level, v.centre().above(), left);
        for (ItemStack s : goods) if (!p.getInventory().add(s)) p.drop(s, false);
        Villages.forgetStock();
        Budget.forget(id);
        tallyPlayer(id, p.getUUID(), 0);
        return "A swap: your " + pay + " " + paid.getHoverName().getString().toLowerCase(Locale.ROOT) + " for " + n + " "
            + shown.getHoverName().getString().toLowerCase(Locale.ROOT) + ", goods for goods.";
    }

    private static String lot(Market.Good g, ItemStack shown) {
        return g.bundle() + " " + shown.getHoverName().getString().toLowerCase(Locale.ROOT);
    }

    /** A player's goods into the stores: its contribution to the commons (or what the town takes, in barter). */
    static String give(ServerLevel level, Villages.Village v, Player p, ItemStack hand) {
        UUID id = v.id();
        double w = worthOf(hand);
        String what = words(hand);
        ItemStack in = hand.split(hand.getCount());
        ItemStack left = Market.intoStores(level, id, in);
        if (!left.isEmpty() && !p.getInventory().add(left)) p.drop(left, false);
        double given = w * (in.getCount() - left.getCount()) / Math.max(1, in.getCount());
        Villages.forgetStock();
        Budget.forget(id);
        tallyPlayer(id, p.getUUID(), given);
        Standing.stir(id, p.getUUID());
        double has = given(id, p.getUUID());
        return "Into the stores: " + what + ". The town thanks you: you have given " + String.format(Locale.ROOT, "%.1f", has)
            + " worth to the commons, and may draw on them up to it.";
    }

    /** A citizen draws on the commons: a lot off the counter, against what it has given (or, hungry, a day's food). */
    static String draw(ServerLevel level, Villages.Village v, Player p, ItemStack shown, Market.Good g) {
        UUID id = v.id();
        Predicate<ItemStack> same = s -> ItemStack.isSameItemSameComponents(s, shown);
        int n = g.bundle();
        if (Math.min(Market.stock(level, id, same), Budget.spare(level, id, shown)) < n) return "The town can't spare " + lot(g, shown) + " just now.";
        double cost = n * worth(shown);
        double has = given(id, p.getUUID());
        boolean citizen = Citizens.is(id, p.getUUID());
        boolean food = shown.get(net.minecraft.core.component.DataComponents.FOOD) != null;
        boolean hungry = food && citizen && p.getFoodData().getFoodLevel() < 14 && !drewFoodToday(id, p.getUUID(), level.getDayTime() / 24000L);
        if (!hungry && has + 0.001 < cost) {
            return "That's " + String.format(Locale.ROOT, "%.1f", cost) + " worth of the stores, and you've given " + String.format(Locale.ROOT, "%.1f", has)
                + ". Bring what you can spare first" + (citizen ? " (a hungry citizen gets a day's food regardless)." : ".");
        }
        List<ItemStack> goods = fromStores(level, v, same, n);
        if (goods.isEmpty()) return "They've not got that to spare just now.";
        for (ItemStack s : goods) if (!p.getInventory().add(s)) p.drop(s, false);
        if (hungry && has + 0.001 < cost) Ledger.note(id, "commons.fed/" + p.getUUID(), Long.toString(level.getDayTime() / 24000L));
        else tallyPlayer(id, p.getUUID(), -cost);
        Budget.forget(id);
        return "Drawn from the stores: " + lot(g, shown) + (hungry && has + 0.001 < cost ? ", a citizen's share for the day." : ".");
    }

    private static boolean drewFoodToday(UUID village, UUID player, long day) {
        return parse(Ledger.note(village, "commons.fed/" + player)) == day && Ledger.note(village, "commons.fed/" + player) != null;
    }

    /**
     * A player pays so many coins' worth in a town with no coin (a commission, a fee): in the commons out of what it has
     * given to the stores, in barter in goods out of its pack (its swappable goods, all or nothing, into the stores).
     * Returns "" if paid, else why not (a null player: nothing to pay with).
     */
    public static String inKind(ServerLevel level, Villages.Village v, @Nullable Player p, double worth, String what) {
        if (p == null) return "Nobody to pay for " + what + ".";
        UUID id = v.id();
        if (worth <= 0) return "";
        if (EconomyEra.commons(id)) {
            double has = given(id, p.getUUID());
            if (has + 0.001 < worth) return "In the commons " + what + " is made against what you have given the stores: "
                + String.format(Locale.ROOT, "%.1f", worth) + " worth, and you have given " + String.format(Locale.ROOT, "%.1f", has)
                + ". Bring goods to a stall's counter first.";
            tallyPlayer(id, p.getUUID(), -worth);
            return "";
        }
        double have = 0;
        for (ItemStack s : p.getInventory().items) if (swappable(s)) have += worthOf(s);
        if (have + 0.001 < worth) return "There's no coin here: " + what + " is " + String.format(Locale.ROOT, "%.1f", worth)
            + " worth of goods, and you carry " + String.format(Locale.ROOT, "%.1f", have) + " worth to swap.";
        double paid = 0;
        for (ItemStack s : p.getInventory().items) {
            if (paid >= worth) break;
            if (!swappable(s)) continue;
            double each = worth(s);
            int n = (int) Math.min(s.getCount(), Math.ceil((worth - paid) / each));
            ItemStack out = s.split(n);
            paid += n * each;
            ItemStack left = Market.intoStores(level, id, out);
            if (!left.isEmpty()) net.minecraft.world.level.block.Block.popResource(level, v.centre().above(), left);
        }
        return "";
    }

    /**
     * A reward of so many coins' worth where there is no coin (an errand, a quest): in the commons, credit to draw on the
     * stores; in barter, goods off the stores' glut into the player's pack. What was given, in words.
     */
    public static String rewardInKind(ServerLevel level, Villages.Village v, Player p, int coins) {
        UUID id = v.id();
        if (coins <= 0) return "";
        if (EconomyEra.commons(id)) {
            tallyPlayer(id, p.getUUID(), coins);
            return "There's no coin here: the stores are yours to draw on for " + coins + " worth of what they hold.";
        }
        double paid = 0;
        List<String> got = new ArrayList<>();
        for (Object[] g : glut(level, v)) {
            if (paid >= coins) break;
            Market.Good good = (Market.Good) g[0];
            int n = (int) Math.min((Integer) g[1], Math.ceil((coins - paid) / good.value()));
            if (n <= 0) continue;
            int k = 0;
            for (ItemStack s : fromStores(level, v, good.what(), n)) {
                k += s.getCount();
                if (!p.getInventory().add(s)) p.drop(s, false);
            }
            if (k > 0) got.add(k + " " + good.name().toLowerCase(Locale.ROOT));
            paid += k * good.value();
        }
        if (got.isEmpty()) {
            tallyPlayer(id, p.getUUID(), coins);
            return "There's no coin here and nothing over in the stores: the town owes you " + coins + " worth, to draw on later.";
        }
        return "There's no coin here, so take this instead: " + String.join(", ", got) + ".";
    }

    /** What a player has given to the commons, less what it has drawn (worth). */
    public static double given(UUID village, UUID player) {
        String n = Ledger.note(village, "commons.given/" + player);
        try { return n == null || n.isEmpty() ? 0 : Double.parseDouble(n); } catch (NumberFormatException e) { return 0; }
    }

    private static void tallyPlayer(UUID village, UUID player, double delta) {
        double now = Math.max(0, given(village, player) + delta);
        Ledger.note(village, "commons.given/" + player, String.format(Locale.ROOT, "%.2f", now));
    }

    /**
     * What a folk would take instead of coin for a deal in a town with no coin (Trade.offer's "or ..."): food if it has
     * none, else what it loves to be given, as the errands name goods ("food", "flowers", "fish", an item's id).
     */
    public static String altFor(VillageFolkEntity f) {
        if (f.countFood() < 3) return "food";
        if (!f.persona().rolled()) return "food";
        return switch (f.persona().loves()) {
            case FLOWERS -> "flowers";
            case FISH -> "fish";
            case BOOKS -> "book";
            case WOOL -> "white_wool";
            case GOLD -> "gold_nugget";
            case SWEETS -> "cookie";
            default -> "food";
        };
    }

    /** What one of an errand's goods is worth ("food" a loaf, "flowers" a poppy, "fish" a cod, else the item by its id). */
    public static double altEach(String alt) {
        Item it = switch (alt) {
            case "food" -> Items.BREAD;
            case "flowers" -> Items.POPPY;
            case "fish" -> Items.COD;
            default -> item(alt);
        };
        return it == null || it == Items.AIR ? 0.3 : Math.max(0.01, Prices.each(it));
    }

    /**
     * A talk topic that wants coin, asked in a town that has none (FolkTalk): the folk says so, and what does the work of
     * coin here (the stall's swaps, the stores, a contribution), in its own words. Null where there is coin, or the topic
     * is not one coin answers.
     */
    @Nullable
    public static String talk(VillageFolkEntity f, Player p, TalkTopic topic) {
        UUID id = f.ownerId();
        if (id == null || EconomyEra.coin(id)) return null;
        RandomSource r = f.getRandom();
        String town = Villages.name(id);
        boolean commons = EconomyEra.commons(id);
        String instead = commons ? "Bring what you can spare to the stores, and draw on them as a citizen does."
            : "Swap at the stalls, goods for goods, or hold out something I'd want.";
        return switch (topic) {
            case STALL, BANK, INVEST, BULK, CONTRACT, AUCTION, HOUSING, SHIFTS, BROKER, CHARTER, ESCORT, SPONSOR -> EconomyEra.pick(r,
                "Coin? There's none in " + town + ". " + instead,
                "That's a thing for a town with money. We haven't struck any. " + instead,
                "Nobody here would know what to do with a coin. " + instead,
                "Ask again when " + town + " has a mint. Till then: " + instead.toLowerCase(Locale.ROOT),
                "We don't deal in coin here. We deal in bread and boards. " + instead,
                "Money's a market town's business. Ours is the stores. " + instead);
            case HAGGLE -> EconomyEra.pick(r, "Haggle? It's a swap. Bring something better.", "There's no price to beat down. Just what it's worth.",
                "Cheaper than goods for goods? There's nothing cheaper.", "Make me a better offer in kind, then.",
                "It's worth what it's worth. Bring two of yours.", "I'm not knocking anything off a loaf of bread.");
            default -> null;
        };
    }

    /** The treats a folk looks for on market day, after its favourite (as the market's own list). */
    private static final List<Item> TREATS = List.of(Items.COOKIE, Items.APPLE, Items.BAKED_POTATO, Items.PUMPKIN_PIE, Items.BREAD,
        Items.HONEY_BOTTLE, Items.CAKE);

    /**
     * Market day at a stall where the market does not sell for coin (VillageFolkEntity.shopping): in barter a swap, one of
     * its own goods for a treat off the stall at what each is worth; in the commons its share, a treat the stores can spare;
     * on the collective road a ration drawn on its work points. What it came away with, in words, or null.
     */
    @Nullable
    public static String atMarket(ServerLevel level, Villages.Village v, VillageFolkEntity f) {
        UUID id = v.id();
        if (EconomyEra.collective(id)) {
            int[] got = Collective.extra(level, v, f);
            return got[0] > 0 ? "ration on my work points" : null;
        }
        List<Item> wants = new ArrayList<>();
        Item fav = item(f.persona().food());
        if (fav != null && fav != Items.AIR) wants.add(fav);
        for (Item t : TREATS) if (!wants.contains(t)) wants.add(t);
        for (Item it : wants) {
            ItemStack one = new ItemStack(it);
            Predicate<ItemStack> same = s -> s.is(it);
            if (treatSpare(level, v, it) < 1) continue;
            if (EconomyEra.commons(id)) {
                for (ItemStack s : fromStores(level, v, same, 1)) {
                    ItemStack left = f.insertGiven(s);
                    if (!left.isEmpty()) { Market.intoStores(level, id, left); return null; }
                    return "share of " + it.getDescription().getString().toLowerCase(Locale.ROOT);
                }
                continue;
            }
            // Barter: something of its own over, worth the treat, for the treat.
            double price = worth(one);
            for (ItemStack mine : over(f)) {
                if (mine.is(it)) continue;
                double each = worth(mine);
                int n = (int) Math.ceil(price / each);
                if (n > mine.getCount() || n * each > price * 1.6 + 0.05) continue;
                List<ItemStack> got = fromStores(level, v, same, 1);
                if (got.isEmpty()) break;
                int took = f.removeMatching(s -> ItemStack.isSameItemSameComponents(s, mine), n);
                ItemStack back = Market.intoStores(level, id, mine.copyWithCount(took));
                if (!back.isEmpty()) f.insertItem(back);
                for (ItemStack s : got) {
                    ItemStack left = f.insertItem(s);
                    if (!left.isEmpty()) Market.intoStores(level, id, left);
                }
                SWAPPED.put(f.getUUID(), level.getDayTime() / 24000L);
                return it.getDescription().getString().toLowerCase(Locale.ROOT) + ", swapped for " + took + " "
                    + mine.getHoverName().getString().toLowerCase(Locale.ROOT);
            }
        }
        return null;
    }

    /**
     * What the stores can share out of a treat on market day among the town's own folk: what is over two a head kept back,
     * and for food only with the larder over two days' meals. (Not Budget.spare, which is what the town lets go to outsiders:
     * a town short of anything keeps all but a glut from them, and would never share a loaf with its own.)
     */
    static int treatSpare(ServerLevel level, Villages.Village v, Item it) {
        UUID id = v.id();
        int head = Math.max(1, Villages.headcount(id));
        int over = Market.stock(level, id, s -> s.is(it)) - Math.max(4, 2 * head);
        if (over > 0 && it.components().get(net.minecraft.core.component.DataComponents.FOOD) != null
            && Villages.stock(level, v.centre(), Villages.Task.FOOD, Villages.storesRadius(id)) < EconomyEra.FOOD_A_DAY * head * 2) return 0;
        return Math.max(0, over);
    }

    /** The day each folk last had its share of a treat in the commons (payTreat: one a day). */
    private static final Map<UUID, Long> SHARED = new ConcurrentHashMap<>();

    /**
     * A treat had on an outing where coin does not change hands (Outings: a drink at the tavern, a bite at the café,
     * something off the shop's shelf), already out of the stores: the commons shares it (one a day to a folk), barter takes
     * one of its goods over, worth as much, into the stores (fair within half again), the collective draws it on its work
     * points. How it was had ("shared", "for 2 wheat", "on my work points"), or null: the caller puts the treat back.
     */
    @Nullable
    public static String payTreat(ServerLevel level, Villages.Village v, VillageFolkEntity f, ItemStack treat) {
        UUID id = v.id();
        long day = level.getDayTime() / 24000L;
        double price = Math.max(0.1, worthOf(treat));
        if (EconomyEra.collective(id)) {
            int cost = (int) Math.max(1, Math.ceil(price));
            if (Collective.points(id, f.getUUID()) < cost) return null;
            Collective.points(id, f.getUUID(), -cost);
            return "on my work points";
        }
        if (EconomyEra.commons(id)) {
            if (SHARED.getOrDefault(f.getUUID(), -1L) == day) return null;
            SHARED.put(f.getUUID(), day);
            return "shared";
        }
        for (ItemStack mine : over(f)) {
            if (ItemStack.isSameItemSameComponents(mine, treat)) continue;
            double each = worth(mine);
            int n = (int) Math.ceil(price / each);
            if (n > mine.getCount() || n * each > price * 1.6 + 0.05) continue;
            int took = f.removeMatching(s -> ItemStack.isSameItemSameComponents(s, mine), n);
            if (took < n) { if (took > 0) f.insertItem(mine.copyWithCount(took)); continue; }
            ItemStack back = Market.intoStores(level, id, mine.copyWithCount(took));
            if (!back.isEmpty()) f.insertItem(back);
            Villages.forgetStock();
            SWAPPED.put(f.getUUID(), day);
            return "for " + words(mine.copyWithCount(took));
        }
        return null;
    }

    /** What a folk says of a treat had without coin: shared, swapped for, drawn on its points. */
    public static String treatWords(RandomSource r, UUID village, String what) {
        if (EconomyEra.collective(village)) return EconomyEra.pick(r, what + ". On the points, fair and square.",
            "My " + what + ", signed for.", "The plan stretches to " + what + " tonight.", what + ". I worked for that.",
            "Rationed, but it's " + what + ".", "Points well spent: " + what + ".");
        if (EconomyEra.commons(village)) return EconomyEra.pick(r, what + ". Everybody's, so mine as well.",
            "My share today: " + what + ".", what + ". Nobody's counting.", "Out of the stores, " + what + ". Lovely.",
            "The commons stretches to " + what + ".", what + ". I'll put something back tomorrow.");
        return EconomyEra.pick(r, what + ". A fair swap.", "Swapped for it: " + what + ".", what + ". Worth what I gave.",
            "Goods for goods: " + what + ".", what + ". I'd have given more.", "Couldn't leave it there: " + what + ".");
    }

    /** What a folk says of its market day where coin does not change hands: a swap at the fair, a share, a ration. */
    public static String marketWords(RandomSource r, UUID village, String got) {
        if (EconomyEra.collective(village)) return EconomyEra.pick(r, "Market day: my ration, drawn on my work points.",
            "Points in, a treat out. That's the plan's market day.", "I drew my extra on my points. Earned it, too.",
            "The ration's in. The plan says I've worked for it, and I have.", "One treat on the points. Same as everybody's, near enough.",
            "Market day in a collective: you queue, you sign, you eat.");
        if (EconomyEra.commons(village)) return EconomyEra.pick(r, "Market day: my " + got + " out of the stores.",
            "The stores could spare it, so I had my " + got + ".", "A " + got.replace("share of ", "") + ", shared out. Everybody's turn.",
            "My " + got + ". Nobody pays, nobody goes without.", "The commons' market day: you take your share and say thank you.",
            "Took my " + got + ". There's plenty, the stores say.");
        return EconomyEra.pick(r, "The barter fair: " + got + ".", "Got my " + got + ". Fair swap, I'd say.",
            "Swapped at the stall: " + got + ".", "A good morning at the fair: " + got + ".",
            "They took my spares and I took my treat: " + got + ".", "Goods for goods: " + got + ". That's barter for you.");
    }

    // ------------------------------------------------------------------ the folk, the board, the press

    /** A good swap lifts a folk a little for the day; going without what it wanted, when others swapped, a little the other way. */
    static int mood(VillageFolkEntity f, long day, int m, List<Object[]> why) {
        UUID id = f.ownerId();
        if (id == null || !EconomyEra.barter(id)) return m;
        if (SWAPPED.getOrDefault(f.getUUID(), -10L) >= day - 1) { m += 3; why.add(new Object[]{"swapped", 3}); }
        else if (MISSED.getOrDefault(f.getUUID(), -10L) >= day - 1) { m -= 2; why.add(new Object[]{"noswap", 2}); }
        return m;
    }

    @Nullable
    static String reason(VillageFolkEntity f, String why, RandomSource r) {
        return switch (why) {
            case "swapped" -> EconomyEra.pick(r, "Got a good swap this morning. Fair's fair.",
                "I traded what I'd spare for what I wanted. Best way to start a day.",
                "Swapped a bit of my work for a bit of someone else's. Works out.",
                "A neighbour wanted what I had over. Doesn't always happen.",
                "We struck a deal over the fence. Everyone went home happy.",
                "I've something new in my pack, and they've something of mine.");
            case "noswap" -> EconomyEra.pick(r, "Nobody wanted what I had. Plenty wanted what I didn't.",
                "I went to swap and came back with the same things I went with.",
                "The one who had what I want wants nothing I've got. Typical.",
                "There ought to be a better way than all this haggling.",
                "I'd swap you a cheese for it, if you liked cheese. You don't.",
                "No match today. Somebody should invent something for this.");
            default -> null;
        };
    }

    /** The board's line in a barter town: yesterday's swaps, the misses, what was kept, and the swaps in all. */
    @Nullable
    public static String boardLine(UUID village) {
        String n = Ledger.note(village, "barter.day");
        long all = parse(Ledger.note(village, "barter.all"));
        if (n == null || n.isEmpty()) return "Barter: no swaps struck yet.";
        String[] p = n.split("\\|");
        if (p.length < 5) return null;
        long swaps = parse(p[1]), missed = parse(p[2]), kept = parse(p[3]);
        return "Barter: " + swaps + (swaps == 1 ? " swap" : " swaps") + (p[4].equals("1") ? " at the fair" : "") + " this morning, "
            + missed + " went without for want of a match; " + kept + " goods kept as folk's own; " + all + " swaps in all.";
    }

    /** The gazette's barter lines: the morning's swaps, in a few words each. */
    @Nullable
    static String gazette(UUID village, long day) {
        List<String> lines = LINES.get(village);
        String board = boardLine(village);
        if ((lines == null || lines.isEmpty()) && board == null) return null;
        StringBuilder sb = new StringBuilder(board == null ? "" : board);
        if (lines != null) for (String l : lines) sb.append("\n").append(l).append(".");
        return sb.toString();
    }

    /** Tests: the morning's tally, {swaps, missed, kept}. */
    public static long[] tallyForTests(UUID village) {
        long[] t = TALLY.get(village);
        return t == null ? new long[3] : new long[]{ t[0], t[1], t[2] };
    }

    /** Tests: what this folk loves to be given, set (its persona's own is rolled at random). */
    public static void lovesForTests(VillageFolkEntity f, Persona.Gift g) {
        f.persona().loves = g;
    }

    /** Tests: barter's morning, now. */
    public static void morningForTests(ServerLevel level, Villages.Village v, long day) {
        morning(level, v, day);
    }
}
