package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * [organic] Where a thing comes from, said once: the one door every thing that is not a drop out of the world goes
 * through when the town's code makes it, and the tally of every block the town sets down against what paid for it.
 *
 * <p>The house rule (Makers: "nothing is from nothing") is that a folk, a workshop, the stores or a building only
 * ever hold what was
 * <ul>
 * <li>gathered out of the world ({@link Reason#HARVEST}: dug, felled, reaped, fished, shorn) or dropped by it
 *     ({@link Reason#DROP}: a mob's or an animal's drop, a leaf's sapling);</li>
 * <li>made out of real makings, used up as it was made ({@link Reason#CRAFT_FROM_INPUTS});</li>
 * <li>bought of somebody who had it ({@link Reason#BOUGHT}: a player, another town's stores, a merchant's pack);</li>
 * <li>a job's starting gear or the founders' stock, given once ({@link Reason#STARTING_GEAR}), or what an outsider
 *     walks in carrying (a merchant's pack, a settler's kit, a newborn: {@link Reason#VISITOR});</li>
 * <li>or an operator's staging, a game test, a creative player ({@link Reason#OPERATOR}, {@link Reason#TEST},
 *     {@link Reason#CREATIVE}).</li>
 * </ul>
 * Anything else is {@link Reason#CONJURED}: counted, and logged the first few times, so a soak (OrganicGameTests og01)
 * can say there was none. The source scan (unit test OrganicSourceTest) keeps new code honest: a {@code new ItemStack}
 * handed straight to a folk, the stores or a container must come through here, or be on its reviewed list.
 *
 * <p>Blocks: each block a town's works lay is {@link #placed} as paid (its makings taken out of a pack or the stores)
 * or not; the soak checks the unpaid count stays nought.
 */
public final class Mint {

    private Mint() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** Why a thing came into being. */
    public enum Reason {
        /** Made of makings taken out of a pack, a workshop or the stores, used up as it was made. */
        CRAFT_FROM_INPUTS,
        /** Gathered out of the world: dug, felled, reaped, fished, shorn, milked, picked. */
        HARVEST,
        /** Dropped by the world: a mob's or animal's drop, the sapling a leaf lets fall. */
        DROP,
        /** A job's starting gear, given once at the hire; the founders' stock, once at the founding. */
        STARTING_GEAR,
        /** Bought of somebody who had it in stock (a player, another town's stores, a merchant's pack). */
        BOUGHT,
        /** What an outsider walks in carrying (a merchant's pack from afar, a settler's kit), or a birth. */
        VISITOR,
        /** An operator's staging command. */
        OPERATOR,
        /** A game test's setting up. */
        TEST,
        /** A creative player's. */
        CREATIVE,
        /** Coin out of a purse or the treasury's books paid out as coin in hand (no goods made). */
        COIN,
        /** A record token: a sealed evidence bag, a paper of the court's (a note of what was found, not a good). */
        RECORD,
        /** Out of nothing: never meant to happen. */
        CONJURED
    }

    private static final Map<Reason, AtomicLong> MADE = new EnumMap<>(Reason.class);
    private static final Map<String, AtomicLong> CONJURED_AT = new ConcurrentHashMap<>();
    private static final AtomicLong PLACED_PAID = new AtomicLong(), PLACED_UNPAID = new AtomicLong();
    private static final Map<String, AtomicLong> UNPAID_AT = new ConcurrentHashMap<>();
    private static final int LOG_FIRST = 20;

    static {
        for (Reason r : Reason.values()) MADE.put(r, new AtomicLong());
    }

    /** A thing made, and why: counted, and the same stack handed back. */
    public static ItemStack make(Reason why, ItemStack stack) {
        return make(why, stack, null);
    }

    /** As make, saying where (for the log if it was conjured). */
    public static ItemStack make(Reason why, ItemStack stack, @javax.annotation.Nullable String where) {
        if (stack == null || stack.isEmpty()) return stack == null ? ItemStack.EMPTY : stack;
        MADE.get(why).addAndGet(stack.getCount());
        if (why == Reason.CONJURED) conjured(where == null ? "?" : where, stack);
        return stack;
    }

    /** A list of things made, all for the same reason. */
    public static List<ItemStack> make(Reason why, List<ItemStack> stacks) {
        for (ItemStack s : stacks) make(why, s);
        return stacks;
    }

    private static void conjured(String where, ItemStack stack) {
        long n = CONJURED_AT.computeIfAbsent(where, k -> new AtomicLong()).incrementAndGet();
        if (n <= LOG_FIRST) LOG.warn("[MCA-ORGANIC] conjured at {}: {} x{} (nothing paid for it)", where,
            net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()), stack.getCount());
    }

    /** A block set down by a town's works: paid for (its makings taken) or not. */
    public static void placed(String where, boolean paid) {
        placed(where, paid, 1);
    }

    public static void placed(String where, boolean paid, int n) {
        if (n <= 0) return;
        if (paid) {
            PLACED_PAID.addAndGet(n);
            return;
        }
        PLACED_UNPAID.addAndGet(n);
        long k = UNPAID_AT.computeIfAbsent(where, x -> new AtomicLong()).addAndGet(n);
        if (k <= LOG_FIRST) LOG.warn("[MCA-ORGANIC] a block laid unpaid at {}", where);
    }

    // ------------------------------------------------------------------ the starting pack, capped

    /** [organic3] The most of any one tool a pack holds, of vessels (buckets, bottles) all told, and of anything else. */
    public static final int PACK_TOOLS = 1, PACK_VESSELS = 2, PACK_MOST = 6;

    /** A bucket, full or empty, or a bottle: the vessels a pack holds two of at most, all kinds together. */
    public static boolean vessel(ItemStack s) {
        return s.getItem() instanceof net.minecraft.world.item.BucketItem || s.getItem() instanceof net.minecraft.world.item.MilkBucketItem
            || s.is(net.minecraft.world.item.Items.BUCKET) || s.is(net.minecraft.world.item.Items.GLASS_BOTTLE)
            || s.is(net.minecraft.world.item.Items.POTION) || s.is(net.minecraft.world.item.Items.HONEY_BOTTLE);
    }

    /** A tool, a weapon, a vessel's like: anything that wears (one of each to a pack). */
    public static boolean tool(ItemStack s) {
        return s.isDamageableItem();
    }

    /** How many of this a pack may hold. */
    public static int packCap(ItemStack s) {
        return vessel(s) ? PACK_VESSELS : tool(s) ? PACK_TOOLS : PACK_MOST;
    }

    /**
     * [organic3] A starting pack's piece, cut to what a pack may hold, counting what this folk carries already: one of
     * each tool, two vessels all told, six of anything else. The one door every starting kit goes through (the
     * founder's kit, a trade's kit, a farmer's buckets), so no pack can grow back past a survival party's first day.
     * Counted as STARTING_GEAR; empty if the folk has its share already.
     */
    public static ItemStack pack(VillageFolkEntity f, ItemStack s) {
        if (s.isEmpty()) return ItemStack.EMPTY;
        boolean vessel = vessel(s);
        int held = f.countCarried(x -> vessel ? vessel(x) : ItemStack.isSameItem(x, s));
        int n = Math.min(s.getCount(), Math.max(0, packCap(s) - held));
        return n <= 0 ? ItemStack.EMPTY : make(Reason.STARTING_GEAR, s.copyWithCount(n));
    }

    /** As pack, and put into its pack (what does not fit is dropped from the kit, never stored). */
    public static void kit(VillageFolkEntity f, ItemStack s) {
        ItemStack p = pack(f, s);
        if (!p.isEmpty()) f.insertGiven(p);
    }

    // ------------------------------------------------------------------ the founders' stock

    /** The ledger's note of what the founders brought (shown on the board's news and the town's books). */
    public static final String FOUNDERS_NOTE = "founders.brought";

    /** The founders' stock, given once at the founding, as STARTING_GEAR: counted, and written into the town's books. */
    public static void founders(ServerLevel level, UUID village, List<ItemStack> brought) {
        Map<String, Integer> by = new LinkedHashMap<>();
        for (ItemStack s : brought) {
            if (s.isEmpty()) continue;
            make(Reason.STARTING_GEAR, s);
            by.merge(s.getHoverName().getString().toLowerCase(java.util.Locale.ROOT), s.getCount(), Integer::sum);
        }
        if (by.isEmpty() || village == null) return;
        List<String> words = new ArrayList<>();
        for (Map.Entry<String, Integer> e : by.entrySet()) words.add(e.getValue() + " " + e.getKey());
        String line = String.join(", ", words);
        String was = Ledger.note(village, FOUNDERS_NOTE);
        Ledger.note(village, FOUNDERS_NOTE, was == null || was.isEmpty() ? line : was + "; " + line);
        Villages.tell(village, level.getDayTime() / 24000L, "what the founders brought: " + line);
    }

    /** What the founders brought, in words, or "" if nothing is noted. */
    public static String founders(UUID village) {
        String n = Ledger.note(village, FOUNDERS_NOTE);
        return n == null ? "" : n;
    }

    // ------------------------------------------------------------------ [eras] coin, struck of metal

    /**
     * [eras] The one door new money comes through: so many of a metal (gold: an ingot fifty coins, a nugget five, a block
     * four hundred and fifty) out of the town's stores, struck at its coin press into its treasury and booked in the census as struck
     * (CoinCensus.Flow.MINT). A town that keeps its eras must have its press standing. Returns the coins struck (0: no
     * press, not a metal the press takes, or the stores short of it). See CoinPress.
     */
    public static int strike(ServerLevel level, UUID village, net.minecraft.world.item.Item metal, int count) {
        return CoinPress.strike(level, village, metal, count);
    }

    // ------------------------------------------------------------------ the tally

    public static long count(Reason why) {
        return MADE.get(why).get();
    }

    public static long conjured() {
        return count(Reason.CONJURED);
    }

    public static Map<String, Long> conjuredAt() {
        Map<String, Long> out = new LinkedHashMap<>();
        for (Map.Entry<String, AtomicLong> e : CONJURED_AT.entrySet()) out.put(e.getKey(), e.getValue().get());
        return out;
    }

    public static long placedPaid() {
        return PLACED_PAID.get();
    }

    public static long placedUnpaid() {
        return PLACED_UNPAID.get();
    }

    public static Map<String, Long> unpaidAt() {
        Map<String, Long> out = new LinkedHashMap<>();
        for (Map.Entry<String, AtomicLong> e : UNPAID_AT.entrySet()) out.put(e.getKey(), e.getValue().get());
        return out;
    }

    /** "made 12 craft_from_inputs, 40 harvest, ...; placed 300 paid, 0 unpaid": the tally in a line (logs, tests). */
    public static String summary() {
        StringBuilder sb = new StringBuilder("made");
        for (Reason r : Reason.values()) {
            long n = count(r);
            if (n > 0) sb.append(' ').append(n).append(' ').append(r.name().toLowerCase(java.util.Locale.ROOT)).append(',');
        }
        sb.append(" placed ").append(placedPaid()).append(" paid, ").append(placedUnpaid()).append(" unpaid");
        if (!CONJURED_AT.isEmpty()) sb.append("; conjured at ").append(conjuredAt());
        if (!UNPAID_AT.isEmpty()) sb.append("; unpaid at ").append(unpaidAt());
        return sb.toString();
    }

    public static void resetForTests() {
        for (AtomicLong a : MADE.values()) a.set(0);
        CONJURED_AT.clear();
        UNPAID_AT.clear();
        PLACED_PAID.set(0);
        PLACED_UNPAID.set(0);
    }
}
