package com.jrpetty.mcassistant.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [organic3] The town's own wood, and a block laid out of its stores.
 *
 * <p>A town built in the woods it has: a drawing's "spruce fence" or "oak stairs" is the shape, not the tree. Laid in
 * the wood the stores hold (most first), made there and then out of that wood's planks or logs if need be (Masonry),
 * never in a wood that grows nowhere near the town: a dark-oak forest's town once stood a stripped-oak headframe over
 * its mine and a spruce boardwalk round its pond. Anything else (stone, a lantern, a flower, a lily pad) is taken out
 * of the stores as it is, or made there of its makings. What the stores cannot give is wanted (InputWants) and the
 * work waits: nothing is laid out of nothing.
 */
public final class TownWood {

    private TownWood() {}

    /** The woods there are, longest name first (dark_oak before oak). */
    public static final String[] WOODS = { "dark_oak", "mangrove", "crimson", "warped", "spruce", "jungle", "acacia", "cherry",
        "bamboo", "birch", "pale_oak", "oak" };

    /** The wood of a block or an item ("spruce" of spruce_fence, stripped_spruce_log), or null if it is not wood. */
    @Nullable
    public static String of(ResourceLocation id) {
        if (!"minecraft".equals(id.getNamespace())) return null;
        String path = id.getPath();
        if (path.startsWith("stripped_")) path = path.substring(9);
        if (path.startsWith("potted_")) return null;
        for (String w : WOODS) {
            if (!path.startsWith(w + "_")) continue;
            String rest = path.substring(w.length());
            // A sapling, leaves, a propagule or a boat is a tree's or a craft's, not a builder's wood.
            if (rest.contains("sapling") || rest.contains("leaves") || rest.contains("boat") || rest.contains("raft")
                || rest.contains("propagule") || rest.contains("roots") || rest.contains("fungus") || rest.contains("wart")
                || rest.contains("nylium")) return null;
            return w;
        }
        return null;
    }

    @Nullable
    public static String of(Block b) {
        return of(BuiltInRegistries.BLOCK.getKey(b));
    }

    @Nullable
    public static String of(Item it) {
        return of(BuiltInRegistries.ITEM.getKey(it));
    }

    /** Is this block a builder's wood (planks, a log, stairs, a slab, a fence, a sign, a door...)? */
    public static boolean wooden(BlockState st) {
        return of(st.getBlock()) != null;
    }

    /** The same block in another wood (its shape and facing kept), or null if that wood has no such block. */
    @Nullable
    public static BlockState as(BlockState want, String wood) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(want.getBlock());
        String from = of(id);
        if (from == null) return want;
        if (from.equals(wood)) return want;
        String path = id.getPath().replace(from + "_", wood + "_");
        ResourceLocation to = ResourceLocation.withDefaultNamespace(path);
        if (!BuiltInRegistries.BLOCK.containsKey(to)) {
            // Logs are stems in the nether woods, blocks in bamboo.
            String alt = path.endsWith("_log") ? path.replace("_log", "_stem") : path.endsWith("_wood") ? path.replace("_wood", "_hyphae") : null;
            if (alt == null || !BuiltInRegistries.BLOCK.containsKey(ResourceLocation.withDefaultNamespace(alt))) return null;
            to = ResourceLocation.withDefaultNamespace(alt);
        }
        return CityDress.copy(want, BuiltInRegistries.BLOCK.get(to).defaultBlockState());
    }

    /** The planks of a wood, or null. */
    @Nullable
    public static Item planks(String wood) {
        ResourceLocation id = ResourceLocation.withDefaultNamespace(wood + "_planks");
        return BuiltInRegistries.ITEM.containsKey(id) ? BuiltInRegistries.ITEM.get(id) : null;
    }

    private record Held(long at, List<String> woods) {}

    private static final Map<UUID, Held> HELD = new ConcurrentHashMap<>();

    /** The woods the town's stores hold (planks and logs, a log counted four), most first; empty if none. Looked at once a
     *  second at most. */
    public static List<String> held(ServerLevel level, UUID town) {
        long now = level.getGameTime();
        Held h = HELD.get(town);
        if (h != null && now - h.at() < 20L && now >= h.at()) return h.woods();
        Map<String, Integer> n = new LinkedHashMap<>();
        Market.counting(() -> {                                             // [lag442] one count of the stores for all eleven
            for (String w : WOODS) {
                int k = Market.stockOf(level, town, it -> (in(it, ItemTags.PLANKS) || in(it, ItemTags.LOGS)) && w.equals(of(it)));
                if (k <= 0) continue;
                int logs = Market.stockOf(level, town, it -> in(it, ItemTags.LOGS) && w.equals(of(it)));
                n.put(w, k + 3 * logs);
            }
            return null;
        });
        List<String> out = new ArrayList<>(n.keySet());
        out.sort((a, b) -> Integer.compare(n.get(b), n.get(a)));
        HELD.put(town, new Held(now, List.copyOf(out)));
        return out;
    }

    public static void resetForTests() {
        HELD.clear();
        LAST.clear();
        last = null;
    }

    /** Every wood, the town's own (most first) before the rest. */
    static List<String> order(ServerLevel level, UUID town) {
        List<String> out = new ArrayList<>(held(level, town));
        for (String w : WOODS) if (!out.contains(w)) out.add(w);
        return out;
    }

    private record Used(String wood, long at) {}

    /** The wood of the last wooden thing or planks taken out of a town's stores (this tick). */
    @Nullable
    private static volatile Used last;

    /** Each town's wood last paid with (for a wooden thing laid or handed back when its stores hold no wood just then). */
    private static final Map<UUID, String> LAST = new ConcurrentHashMap<>();

    /** A wooden thing or planks of this wood just taken out of the stores, to be laid. */
    static void used(ServerLevel level, String wood) {
        last = new Used(wood, level.getGameTime());
    }

    static void used(ServerLevel level, @Nullable Villages.Village v, String wood) {
        used(level, wood);
        if (v != null) LAST.put(v.id(), wood);
    }

    /**
     * [organic3] A wooden block of a drawing in the wood just paid for (Crafts.wooden, Crafts.usePlanks: this tick), else
     * the wood the town's stores hold most of; as it is if neither (or it is not wood). For a builder that pays for "a
     * fence" or "a sign" or "planks" in whatever wood the stores hold and lays it: laid in that wood, not the drawing's.
     */
    public static BlockState local(ServerLevel level, @Nullable Villages.Village v, BlockState want) {
        if (!wooden(want)) return want;
        Used u = last;
        String w = u != null && u.at() == level.getGameTime() ? u.wood() : null;
        if (w == null && v != null) {
            List<String> held = held(level, v.id());
            w = !held.isEmpty() ? held.get(0) : LAST.get(v.id());
        }
        if (w == null) return want;
        BlockState c = as(want, w);
        return c == null ? want : c;
    }

    /**
     * Pay for a block of this out of the town's stores, in the town's own wood if it is wood: what is to be laid, or null
     * (nothing taken, the want noted) if the stores cannot give it. Counted in the Mint's tally of blocks laid.
     */
    @Nullable
    public static BlockState pay(ServerLevel level, @Nullable Villages.Village v, BlockState want, String where) {
        return v == null ? null : Market.counting(() -> paid(level, v, want, where));   // [lag442] on one count of the stores, whatever wood it comes in
    }

    @SuppressWarnings("deprecation")
    private static boolean in(Item it, net.minecraft.tags.TagKey<Item> tag) {
        return it.builtInRegistryHolder().is(tag);
    }

    @Nullable
    private static BlockState paid(ServerLevel level, Villages.Village v, BlockState want, String where) {
        if (wooden(want)) {
            // The town's own woods first (most first), then whatever else of the kind it holds put by (bought, or given).
            for (String w : order(level, v.id())) {
                BlockState c = as(want, w);
                if (c == null) continue;
                Item it = c.getBlock().asItem();
                if (it != Items.AIR && (Masonry.take(level, v, it, 1) || takeUnstripped(level, v, c))) {
                    HELD.remove(v.id());
                    used(level, v, w);
                    Mint.placed(where, true);
                    return c;
                }
            }
            List<String> woods = held(level, v.id());
            BlockState c = woods.isEmpty() ? null : as(want, woods.get(0));
            InputWants.want(v.id(), (c == null ? want : c).getBlock().asItem(), 1);
            return null;
        }
        Item it = want.getBlock().asItem();
        if (it == Items.AIR) return null;
        if (Masonry.take(level, v, it, 1)) {
            Mint.placed(where, true);
            return want;
        }
        InputWants.want(v.id(), it, 1);
        return null;
    }

    /** A stripped log or wood paid as the log it is stripped from (an axe takes the bark off on the spot). */
    private static boolean takeUnstripped(ServerLevel level, Villages.Village v, BlockState c) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(c.getBlock());
        if (!id.getPath().startsWith("stripped_")) return false;
        ResourceLocation raw = ResourceLocation.withDefaultNamespace(id.getPath().substring(9));
        if (!BuiltInRegistries.ITEM.containsKey(raw)) return false;
        Item it = BuiltInRegistries.ITEM.get(raw);
        return it != Items.AIR && Masonry.take(level, v, it, 1);
    }

    /** As pay, for a block's own kind: could the stores pay for one now (nothing taken)? */
    public static boolean can(ServerLevel level, @Nullable Villages.Village v, BlockState want) {
        return v != null && Market.counting(() -> canPay(level, v, want));     // [lag442]
    }

    private static boolean canPay(ServerLevel level, Villages.Village v, BlockState want) {
        if (wooden(want)) {
            for (String w : order(level, v.id())) {
                BlockState c = as(want, w);
                if (c != null && c.getBlock().asItem() != Items.AIR && Masonry.can(level, v, c.getBlock().asItem(), 1)) return true;
            }
            return false;
        }
        Item it = want.getBlock().asItem();
        return it != Items.AIR && Masonry.can(level, v, it, 1);
    }

    /** Pay for this and set it down here (flags 3); false (nothing laid, nothing taken) if the stores cannot give it. */
    public static boolean lay(ServerLevel level, @Nullable Villages.Village v, net.minecraft.core.BlockPos at, BlockState want, String where) {
        BlockState st = pay(level, v, want, where);
        if (st == null) return false;
        level.setBlock(at, st, 3);
        return true;
    }

    /**
     * [organic3] A wooden thing handed back or left over (a sign or a fence paid for and not put up, the planks over a cut,
     * the logs of a fire not lit) as the wood it was paid in (this tick), else the wood the town holds most of: never turned
     * into oak or spruce by being given back. As it is if it is not wood, or the town holds no wood.
     */
    public static Item item(ServerLevel level, @Nullable Villages.Village v, Item it) {
        if (of(it) == null || !(it instanceof net.minecraft.world.item.BlockItem bi)) return it;
        Item out = local(level, v, bi.getBlock().defaultBlockState()).getBlock().asItem();
        return out == Items.AIR ? it : out;
    }

    /** [organic3] The wood of the first planks or log this folk carries (what it is about to work), or null. */
    @Nullable
    public static String packWood(AssistantEntity a) {
        for (ItemStack st : a.getInventoryItems()) {
            if (st.isEmpty() || !(st.is(ItemTags.PLANKS) || st.is(ItemTags.LOGS))) continue;
            String w = of(st.getItem());
            if (w != null) return w;
        }
        return null;
    }

    /** The same item in this wood (an oak fence as a birch fence), or as it is. */
    public static Item item(Item it, @Nullable String wood) {
        if (wood == null || of(it) == null || !(it instanceof net.minecraft.world.item.BlockItem bi)) return it;
        BlockState c = as(bi.getBlock().defaultBlockState(), wood);
        Item out = c == null ? Items.AIR : c.getBlock().asItem();
        return out == Items.AIR ? it : out;
    }

    /** Planks sawn from so many logs out of the stores, each log into its own wood's planks (four a log). False (nothing
     *  taken) if the stores hold too few logs. */
    static boolean saw(ServerLevel level, Villages.Village v, int logs) {
        // [lag447] One count of the stores for all the woods, not one each: six tenths of a second over a length of fence in a city.
        return logs <= 0 || Market.counting(() -> sawOnce(level, v, logs));
    }

    private static boolean sawOnce(ServerLevel level, Villages.Village v, int logs) {
        if (Crafts.stock(level, v, s -> s.is(ItemTags.LOGS)) < logs) return false;
        int left = logs;
        for (String w : WOODS) {
            if (left <= 0) break;
            Item pl = planks(w);
            if (pl == null) continue;
            int have = Market.stockOf(level, v.id(), it -> w.equals(of(it)) && it.builtInRegistryHolder().is(ItemTags.LOGS));
            int k = Math.min(have, left);
            if (k <= 0 || !sawnUp(level, v, s -> s.is(ItemTags.LOGS) && w.equals(of(s.getItem())), pl, k)) continue;
            left -= k;
        }
        HELD.remove(v.id());
        return left <= 0;
    }

    /**
     * [work97] So many planks of this one wood in the stores, sawn from its own logs where the town can spare them (past the
     * timber it keeps by for its houses). False, and nothing sawn, where they are not to be had.
     */
    static boolean sawn(ServerLevel level, Villages.Village v, String wood, int planks, boolean doIt) {
        Item pl = planks(wood);
        if (pl == null) return false;
        int have = Crafts.stock(level, v, s -> s.is(pl));
        if (have >= planks) return true;
        int logs = (planks - have + 3) / 4;
        java.util.function.Predicate<ItemStack> its = s -> s.is(ItemTags.LOGS) && wood.equals(of(s.getItem()));
        if (Crafts.stock(level, v, its) < logs) return false;
        int keep = com.jrpetty.mcassistant.village.VillageMath.timberMark(Villages.headcount(v.id()));
        if (Crafts.stock(level, v, s -> s.is(ItemTags.LOGS)) - logs < keep) return false;
        if (!doIt) return true;
        if (!sawnUp(level, v, its, pl, logs)) return false;
        HELD.remove(v.id());
        return true;
    }

    /**
     * [boards444] So many of these logs out of the stores and their planks back into them: the market's own stock worked up on its own books, as
     * a spare bed's wool is (Crafts.unpick), and whoever uses the planks pays for the planks. Charged to the town's works, it bought its logs to
     * saw them and its planks again to lay them; and with the day's money spent not a log could be sawn at all, and thirty-two houses of a city
     * with nine hundred birch logs by were "short of birch planks".
     */
    private static boolean sawnUp(ServerLevel level, Villages.Village v, java.util.function.Predicate<ItemStack> which, Item planks, int logs) {
        try (Accounts.Scope market = Accounts.as(Accounts.Dept.MARKET, Accounts.Purpose.WORK)) {
            if (!Crafts.take(level, v, which, logs)) return false;
            Crafts.store(level, v, Mint.make(Mint.Reason.CRAFT_FROM_INPUTS, new ItemStack(planks, logs * 4)));
            return true;
        }
    }

    /** Is this a block a builder sets down that the town must pay for (not air, water, fire, light, nor a crop's growth)? */
    public static boolean material(BlockState st) {
        return !(st.isAir() || st.is(Blocks.WATER) || st.is(Blocks.LAVA) || st.is(Blocks.FIRE) || st.is(Blocks.LIGHT));
    }
}
