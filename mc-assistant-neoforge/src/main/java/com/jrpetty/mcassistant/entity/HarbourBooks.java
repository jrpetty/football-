package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * [harbour5] A sleeping town's harbour works, kept in the books, as its road gang's are (Routes.slept): nobody near, its folk
 * saved with their chunks, its council still sits and its hands still work, at about the pace they would watched.
 *
 * <ul>
 * <li><b>The council</b> votes the next tier of the port out of a treasury that can spare it (Port.slept), and orders the
 *     ship its water and its trade take (Fleets.councilInBooks), as it does awake.</li>
 * <li><b>The works and the yard</b> go on piece by piece, each paid for as awake: out of the stores (the sleeping town's kept
 *     stores, TownLod), else bought out of another town's through TownImports with the works' fund or the ship's. What was paid
 *     for is kept on the works' account here, thing by thing (so many cobblestone, so many oak planks), till it is laid: nothing
 *     goes into the world while its ground is asleep. A tier whose last piece is paid for opens in the books; a ship whose last
 *     piece is paid for, with nothing of her on the slip yet, is launched in the books and joins the fleet (her calls go on in the
 *     books: Voyages.callInBooks).</li>
 * <li><b>Catching up.</b> Awake again with its ground loaded, what was finished is put into the world out of the account: all at
 *     once where nobody can see it (Blink), else a few pieces a visit by the town's hands at the works, as building reads. A
 *     launched ship is set down at her berth where nobody sees it, or comes in from the sea under sail where somebody does. What
 *     of the account a piece did not use (a pile's depth guessed long, a place found taken) goes back into the stores.</li>
 * </ul>
 */
public final class HarbourBooks {

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private HarbourBooks() {}

    /**
     * The works' pace asleep, pieces a day: the hand at the port's works lays {@link Port#STEPS} a visit of the town's (every
     * ten seconds) when it is there, the shipwright {@link Shipyard#STEPS} a second's round; about half of that, for the walking
     * between the pieces and the night.
     */
    static final double PORT_A_DAY = Port.STEPS * (24000.0 / 200.0) / 2.0, YARD_A_DAY = Shipyard.STEPS * (24000.0 / 20.0) / 2.0;
    /** The works' account: what was paid for asleep and is not laid yet, thing by thing. */
    static final String ACCOUNT = "hb.pre.", PORT = "port";

    static String yard(Ships.Ship s) {
        return "ship." + s.id;
    }

    // ================================================================== the step (TownLod.step)

    /** [TownLod.step] A sleeping town's harbour: the council's votes, the works and the yard, for these days. */
    public static void slept(Villages.Village v, double days) {
        if (days <= 0 || Harbours.shore(v.id()) == null) return;
        net.minecraft.server.MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        ServerLevel level = server == null ? null : server.getLevel(v.dim());
        if (level == null) return;
        try {
            Port.slept(level, v, days);
            if (Port.tier(v.id()).ordinal() >= Port.Tier.QUAY.ordinal() && Port.building(v.id()) == null) Fleets.councilInBooks(level, v);
            for (Ships.Ship s : Ships.of(level, v.id())) if (s.state == Ships.State.YARD) Shipyard.slept(level, v, s, days);
        } catch (RuntimeException e) {
            LOG.warn("[MCA-HARBOUR] {}: the harbour's books asleep: {}", Villages.name(v.id()), e.toString());
        }
    }

    // ================================================================== the works' account

    /** What the account holds, thing by thing (item id to count). */
    static Map<String, Integer> account(UUID town, String acct) {
        Map<String, Integer> out = new LinkedHashMap<>();
        String n = Ledger.note(town, ACCOUNT + acct);
        if (n == null || n.isEmpty()) return out;
        for (String part : n.split(",")) {
            int star = part.lastIndexOf('*');
            if (star <= 0) continue;
            try {
                int k = Integer.parseInt(part.substring(star + 1));
                if (k > 0) out.merge(part.substring(0, star), k, Integer::sum);
            } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    static void keep(UUID town, String acct, Map<String, Integer> m) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : m.entrySet()) {
            if (e.getValue() <= 0) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(e.getKey()).append('*').append(e.getValue());
        }
        if (sb.length() == 0) Ledger.forget(town, ACCOUNT + acct);
        else Ledger.note(town, ACCOUNT + acct, sb.toString());
    }

    /** So many of a thing paid for and put on the account. */
    static void add(UUID town, String acct, Item item, int n) {
        if (n <= 0) return;
        Map<String, Integer> m = account(town, acct);
        m.merge(BuiltInRegistries.ITEM.getKey(item).toString(), n, Integer::sum);
        keep(town, acct, m);
    }

    /** How many things the account holds, all told. */
    public static int held(UUID town, String acct) {
        int n = 0;
        for (int k : account(town, acct).values()) n += k;
        return n;
    }

    @Nullable
    static Item item(String key) {
        ResourceLocation id = ResourceLocation.tryParse(key);
        Item it = id == null ? Items.AIR : BuiltInRegistries.ITEM.get(id);
        return it == Items.AIR ? null : it;
    }

    /**
     * Up to so many of what answers {@code what} drawn off the account (paid for asleep) for a piece being laid: what was drawn,
     * thing by thing (to give back if the rest of the piece cannot be paid for).
     */
    static Map<Item, Integer> draw(UUID town, String acct, Predicate<ItemStack> what, int n) {
        Map<Item, Integer> got = new LinkedHashMap<>();
        if (n <= 0) return got;
        Map<String, Integer> m = account(town, acct);
        if (m.isEmpty()) return got;
        int left = n;
        for (Map.Entry<String, Integer> e : m.entrySet()) {
            if (left <= 0) break;
            Item it = item(e.getKey());
            if (it == null || e.getValue() <= 0 || !what.test(new ItemStack(it))) continue;
            int k = Math.min(left, e.getValue());
            e.setValue(e.getValue() - k);
            got.merge(it, k, Integer::sum);
            left -= k;
        }
        if (!got.isEmpty()) keep(town, acct, m);
        return got;
    }

    static int count(Map<Item, Integer> m) {
        int n = 0;
        for (int k : m.values()) n += k;
        return n;
    }

    /** What was drawn for a piece that then could not be laid, back on the account. */
    static void giveBack(UUID town, String acct, Map<Item, Integer> drawn) {
        if (drawn.isEmpty()) return;
        Map<String, Integer> m = account(town, acct);
        for (Map.Entry<Item, Integer> e : drawn.entrySet()) m.merge(BuiltInRegistries.ITEM.getKey(e.getKey()).toString(), e.getValue(), Integer::sum);
        keep(town, acct, m);
    }

    /** The works caught up: what the account still holds (paid for, never laid) back into the town's stores. */
    static int refund(ServerLevel level, UUID town, String acct) {
        Map<String, Integer> m = account(town, acct);
        Ledger.forget(town, ACCOUNT + acct);
        int n = 0;
        for (Map.Entry<String, Integer> e : m.entrySet()) {
            Item it = item(e.getKey());
            if (it == null) continue;
            int max = Math.max(1, new ItemStack(it).getMaxStackSize());
            for (int left = e.getValue(); left > 0; left -= max) {
                int k = Math.min(max, left);
                ItemStack back = new ItemStack(it, k);                           // [organic] the works' own, paid for asleep and not laid: back where it came from
                ItemStack rest = Market.intoStores(level, town, back);
                Villages.Village v = rest.isEmpty() ? null : Villages.get(town);
                if (v != null) net.minecraft.world.level.block.Block.popResource(level, v.centre().above(), rest);   // the stores full: by the heart, as a buy is
                n += k;
            }
        }
        if (n > 0) LOG.info("[MCA-HARBOUR] {}: {} things of the works' account not laid, back into the stores", Villages.name(town), n);
        return n;
    }

    // ================================================================== paying asleep, thing by thing

    private static volatile List<Item> pool;

    /** The things the works and the yard are paid in (each tested against a piece's want). */
    static List<Item> pool() {
        List<Item> p = pool;
        if (p != null) return p;
        List<Item> out = new ArrayList<>(List.of(Items.COBBLESTONE, Items.STONE_BRICKS, Items.STONE, Items.LANTERN, Items.TORCH, Items.CHEST,
            Items.BARREL, Items.GLASS_PANE, Items.GLASS, Items.IRON_INGOT, Items.IRON_NUGGET, Items.COPPER_INGOT, Items.RAW_COPPER));
        for (TagKey<Item> t : List.of(ItemTags.PLANKS, ItemTags.LOGS, ItemTags.WOODEN_FENCES, ItemTags.WOOL, ItemTags.WOOL_CARPETS)) {
            for (Holder<Item> h : BuiltInRegistries.ITEM.getTagOrEmpty(t)) if (!out.contains(h.value())) out.add(h.value());
        }
        if (out.size() > 13) pool = out;                                         // (the tags bound: kept)
        return out;
    }

    static Predicate<ItemStack> only(Item it) {
        return st -> st.is(it) && st.isComponentsPatchEmpty();
    }

    /** So many of one kind of what answers {@code what} out of the town's stores, all of one thing: which thing, or null. */
    @Nullable
    static Item takeKind(ServerLevel level, Villages.Village v, Predicate<ItemStack> what, int n) {
        for (Item it : pool()) {
            if (!what.test(new ItemStack(it))) continue;
            Predicate<ItemStack> one = only(it);
            if (Market.stock(level, v.id(), one) >= n && TownWork.take(level, v, one, n)) return it;
        }
        return null;
    }

    /** One of what answers {@code what} bought out of another town's stores (TownImports.buyOne, a coin into its treasury): which thing, or null. */
    @Nullable
    static Item buyOneKind(ServerLevel level, Villages.Village v, Predicate<ItemStack> what) {
        for (Item it : pool()) {
            if (what.test(new ItemStack(it)) && TownImports.buyOne(level, v, only(it), 1)) return it;
        }
        return null;
    }

    /** The account's lines for the Harbour page ("" if it holds nothing). */
    static String words(UUID town, String acct) {
        Map<String, Integer> m = account(town, acct);
        if (m.isEmpty()) return "";
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Integer> e : m.entrySet()) {
            Item it = item(e.getKey());
            if (it != null) parts.add(e.getValue() + " " + new ItemStack(it).getHoverName().getString().toLowerCase(java.util.Locale.ROOT));
            if (parts.size() >= 4) break;
        }
        return String.join(", ", parts) + (m.size() > 4 ? " and more" : "");
    }

    /** Tests: what the works' account holds, all told. */
    public static int heldForTests(UUID town, String acct) {
        return held(town, acct);
    }
}
