package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * [warcommand] Kitting out the levy: a soldier without a blade, armour, a shield (for the line) or a bow (where the town has
 * the arrows for one) is given one before it marches, and the town pays for every piece.
 *
 * <p>In this order: out of the armoury (its racks, its walls) or the stores, where it has been made already, for nothing;
 * else bought of a neutral town that has one over (never the enemy), at the going price and the seller's margin, the coin
 * out of the war chest into the seller's treasury; else ordered of the town's own makers, paid in full ({@link #order}: the
 * maker's own bench works it out of the stores the whole way (Bench: its skill, its tools, the smelting), else the plain
 * recipe, and the maker's labour goes out of the war chest into its purse; the commissions desk plugs in its own
 * made-to-order work here through {@link #ORDERER}). What the town cannot pay for, or nobody can make, the soldier goes
 * without, and fights the worse for it (Armies.power: an unarmed levy is a poor thing in the line).
 *
 * <p>The same plan is the muster's bill (WarChest.bill, dry) and the muster's kitting (wet): what the bill said is what was
 * paid.
 */
public final class Arming {

    private Arming() {}

    /** What a soldier may want. */
    public enum Kit {
        SWORD("a sword", "swords"), ARMOUR("armour", "armour"), SHIELD("a shield", "shields"), BOW("a bow", "bows");

        public final String one, many;
        Kit(String one, String many) { this.one = one; this.many = many; }
    }

    /** Where a piece came from. */
    public enum Source { STORES, MARKET, ORDER, NONE }

    /** One piece for one soldier: what, where from, the item, its price. */
    public record Step(UUID who, Kit kit, Source source, Item item, int coins, @Nullable UUID seller) {}

    /** The plan: every piece, and its words. */
    public record Plan(List<Step> steps) {
        public int count(Kit k) {
            int n = 0;
            for (Step s : steps) if (s.kit == k) n++;
            return n;
        }

        public int coins() {
            int n = 0;
            for (Step s : steps) n += s.coins;
            return n;
        }

        public int fromStores() {
            int n = 0;
            for (Step s : steps) if (s.source == Source.STORES) n++;
            return n;
        }

        public int unarmed() {
            int n = 0;
            for (Step s : steps) if (s.source == Source.NONE) n++;
            return n;
        }

        public List<String> words() {
            List<String> out = new ArrayList<>();
            Map<Kit, int[]> by = new EnumMap<>(Kit.class);
            for (Step s : steps) by.computeIfAbsent(s.kit, k -> new int[5])[s.source.ordinal()]++;
            for (Map.Entry<Kit, int[]> e : by.entrySet()) {
                int[] n = e.getValue();
                List<String> parts = new ArrayList<>();
                if (n[0] > 0) parts.add(n[0] + " from the armoury");
                if (n[1] > 0) parts.add(n[1] + " bought of the neutral towns");
                if (n[2] > 0) parts.add(n[2] + " ordered of our own makers");
                if (n[3] > 0) parts.add(n[3] + " to go without");
                out.add(capital(e.getKey().many) + ": " + String.join(", ", parts) + ".");
            }
            int c = coins();
            if (c > 0) out.add("Kit: " + c + "c, paid in full out of the war chest.");
            return out;
        }
    }

    // ------------------------------------------------------------------ what a soldier wants

    static final Predicate<ItemStack> SWORDS = s -> s.getItem() instanceof SwordItem;
    static final Predicate<ItemStack> CHESTS = s -> s.getItem() instanceof ArmorItem a && a.getEquipmentSlot() == EquipmentSlot.CHEST;
    static final Predicate<ItemStack> SHIELDS = s -> s.getItem() instanceof ShieldItem;
    static final Predicate<ItemStack> BOWS = s -> s.getItem() instanceof BowItem;

    static Predicate<ItemStack> of(Kit k) {
        return switch (k) {
            case SWORD -> SWORDS;
            case ARMOUR -> CHESTS;
            case SHIELD -> SHIELDS;
            case BOW -> BOWS;
        };
    }

    /** What this soldier wants: a blade (unless it carries a bow), armour, a shield (the line's); a bow if the town has the arrows to spare. */
    static List<Kit> wants(VillageFolkEntity g, boolean bowFor) {
        List<Kit> out = new ArrayList<>();
        boolean archer = Armies.bow(g);
        if (!archer && bowFor) out.add(Kit.BOW);
        else if (!archer && Militia.bestBlade(g) < 0) out.add(Kit.SWORD);
        if (Armies.armour(g) <= 0) out.add(Kit.ARMOUR);
        if (!archer && !bowFor && !Armies.shield(g)) out.add(Kit.SHIELD);
        return out;
    }

    // ------------------------------------------------------------------ what each source has

    /** What the market sells for each kind, and what the makers make it of. */
    static Item marketItem(Kit k) {
        return switch (k) {
            case SWORD -> Items.IRON_SWORD;
            case ARMOUR -> Items.IRON_CHESTPLATE;
            case SHIELD -> Items.SHIELD;
            case BOW -> Items.BOW;
        };
    }

    /** A maker's recipe: the thing, and its makings out of the stores. */
    public record Recipe(Item item, Map<Predicate<ItemStack>, Integer> makings, String words) {}

    static final Predicate<ItemStack> IRON = s -> s.is(Items.IRON_INGOT), STICK = s -> s.is(Items.STICK), COBBLE = s -> s.is(Items.COBBLESTONE),
        PLANKS = s -> s.is(ItemTags.PLANKS), LEATHER = s -> s.is(Items.LEATHER), STRING = s -> s.is(Items.STRING);

    /** The recipes a town's makers try for this kind, the better first. */
    static List<Recipe> recipes(Kit k) {
        return switch (k) {
            case SWORD -> List.of(new Recipe(Items.IRON_SWORD, Map.of(IRON, 2, STICK, 1), "two iron and a stick"),
                new Recipe(Items.STONE_SWORD, Map.of(COBBLE, 2, STICK, 1), "two cobblestone and a stick"));
            case ARMOUR -> List.of(new Recipe(Items.IRON_CHESTPLATE, Map.of(IRON, 8), "eight iron"),
                new Recipe(Items.LEATHER_CHESTPLATE, Map.of(LEATHER, 8), "eight leather"));
            case SHIELD -> List.of(new Recipe(Items.SHIELD, Map.of(PLANKS, 6, IRON, 1), "six planks and an iron ingot"));
            case BOW -> List.of(new Recipe(Items.BOW, Map.of(STICK, 3, STRING, 3), "three sticks and three string"));
        };
    }

    /** Who makes it: the smith (the fletcher for a bow), else the tailor for leather. */
    @Nullable
    static VillageFolkEntity maker(UUID town, Kit k, Item item) {
        AssistantEntity.StationTask want = k == Kit.BOW ? AssistantEntity.StationTask.FLETCHER
            : item == Items.LEATHER_CHESTPLATE ? AssistantEntity.StationTask.TAILOR : AssistantEntity.StationTask.SMITH;
        VillageFolkEntity any = null;
        for (AssistantEntity a : Villages.folkOf(town)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || Armies.inLine(f)) continue;
            if (f.stationTask() == want) return f;
            if (f.stationTask() == AssistantEntity.StationTask.SMITH && any == null) any = f;
        }
        return any;
    }

    /** A piece's price bought: the going price and the seller's margin. */
    public static int marketPrice(Item it) {
        return Math.max(1, (int) Math.ceil(Prices.of(new ItemStack(it)) * com.jrpetty.mcassistant.village.Worth.SELL));
    }

    /** A maker's labour on a piece: a third of what it is worth (the makings are the town's own), at least a coin. */
    public static int labour(Item it) {
        return Math.max(1, (int) Math.ceil(Prices.of(new ItemStack(it)) * 0.35));
    }

    /** What the stores and the armoury hold that answers this. */
    static int inStores(ServerLevel level, Villages.Village v, Predicate<ItemStack> what) {
        int n = Market.stock(level, v.id(), what);
        for (Container c : WarWorks.racks(level, v.id())) {
            for (int i = 0; i < c.getContainerSize(); i++) if (what.test(c.getItem(i))) n += c.getItem(i).getCount();
        }
        for (net.minecraft.world.entity.decoration.ItemFrame f : WarWorks.onTheWalls(level, v.id())) if (what.test(f.getItem())) n++;
        return n;
    }

    // ------------------------------------------------------------------ the plan

    /**
     * The plan for kitting out these soldiers, in their order: the armoury first, then the market, then the makers, within
     * what the town can pay (the chest and the treasury, and the leader's purse if it pays). {@code dry}: worked out only.
     */
    public static Plan plan(ServerLevel level, Villages.Village v, List<VillageFolkEntity> soldiers, boolean dry) {
        Map<Kit, Integer> stores = new EnumMap<>(Kit.class);
        for (Kit k : Kit.values()) stores.put(k, inStores(level, v, of(k)));
        Map<String, Integer> market = new HashMap<>();                             // seller|item -> spare
        List<Villages.Village> sellers = WarChest.neutrals(level, v);
        Map<Predicate<ItemStack>, Integer> makings = new LinkedHashMap<>();
        for (Predicate<ItemStack> p : List.of(IRON, STICK, COBBLE, PLANKS, LEATHER, STRING)) makings.put(p, Market.stock(level, v.id(), p));
        int money = WarChest.chest(v.id()) + Ledger.coins(v.id());
        UUID lead = WarChest.purse(v.id());
        if (lead != null && level.getServer().getPlayerList().getPlayer(lead) instanceof net.minecraft.server.level.ServerPlayer p) money += Market.coinsHeld(p);
        int arrows = Market.stock(level, v.id(), s -> s.is(Items.ARROW));
        int haveBows = 0;
        for (VillageFolkEntity g : soldiers) if (Armies.bow(g)) haveBows++;
        int wantBows = arrows >= Armies.QUIVER ? Math.max(0, Math.min(arrows / Armies.QUIVER, soldiers.size() / Armies.MISSILE_SHARE) - haveBows) : 0;
        List<Step> steps = new ArrayList<>();
        for (VillageFolkEntity g : soldiers) {
            boolean bowFor = wantBows > 0 && !Armies.bow(g) && Militia.bestBlade(g) < 0;
            if (bowFor) wantBows--;
            for (Kit k : wants(g, bowFor)) {
                if (stores.get(k) > 0) {
                    stores.merge(k, -1, Integer::sum);
                    steps.add(new Step(g.getUUID(), k, Source.STORES, Items.AIR, 0, null));
                    continue;
                }
                Item it = marketItem(k);
                int price = marketPrice(it);
                Villages.Village from = null;
                if (money >= price) {
                    for (Villages.Village s : sellers) {
                        String key = s.id() + "|" + k;
                        Integer spare = market.get(key);
                        if (spare == null) {
                            ServerLevel sl = level.getServer().getLevel(s.dim());
                            spare = sl == null ? 0 : Math.max(0, Market.stock(sl, s.id(), x -> x.is(it) && x.isComponentsPatchEmpty()) - 1);
                            market.put(key, spare);
                        }
                        if (spare > 0) { from = s; market.put(key, spare - 1); break; }
                    }
                }
                if (from != null) {
                    money -= price;
                    steps.add(new Step(g.getUUID(), k, Source.MARKET, it, price, from.id()));
                    continue;
                }
                Recipe made = null;
                for (Recipe r : recipes(k)) {
                    boolean ok = maker(v.id(), k, r.item) != null && money >= labour(r.item);
                    for (Map.Entry<Predicate<ItemStack>, Integer> m : r.makings.entrySet()) if (makings.getOrDefault(m.getKey(), 0) < m.getValue()) ok = false;
                    if (ok) { made = r; break; }
                }
                if (made != null) {
                    for (Map.Entry<Predicate<ItemStack>, Integer> m : made.makings.entrySet()) makings.merge(m.getKey(), -m.getValue(), Integer::sum);
                    money -= labour(made.item);
                    steps.add(new Step(g.getUUID(), k, Source.ORDER, made.item, labour(made.item), null));
                    continue;
                }
                steps.add(new Step(g.getUUID(), k, Source.NONE, Items.AIR, 0, null));
            }
        }
        return new Plan(steps);
    }

    // ------------------------------------------------------------------ the kitting

    /** What kitting out came to: the plan as carried out, the coin really paid. */
    public record Kitted(Plan plan, int paid, int given) {}

    /**
     * The army's soldiers kitted out before it marches, by the plan: each piece taken, bought or ordered, and put on (a blade
     * into its pack, for its own hand to take up; armour on its chest; a shield on its arm). Paid out of the war chest.
     */
    static Kitted equip(ServerLevel level, Villages.Village v, @Nullable UUID enemy, List<VillageFolkEntity> soldiers) {
        Plan p = plan(level, v, soldiers, false);
        Map<UUID, VillageFolkEntity> by = new HashMap<>();
        for (VillageFolkEntity g : soldiers) by.put(g.getUUID(), g);
        int paid = 0, given = 0;
        List<Step> done = new ArrayList<>();
        for (Step s : p.steps) {
            VillageFolkEntity g = by.get(s.who);
            ItemStack piece = ItemStack.EMPTY;
            int cost = 0;
            switch (s.source) {
                case STORES -> piece = WarWorks.takeArms(level, v, of(s.kit));
                case MARKET -> {
                    Villages.Village seller = Villages.get(s.seller);
                    ServerLevel sl = seller == null ? null : level.getServer().getLevel(seller.dim());
                    if (sl != null) {
                        List<ItemStack> got = Caravans.takeOut(sl, seller, x -> x.is(s.item) && x.isComponentsPatchEmpty(), 1);
                        if (!got.isEmpty()) {
                            int coins = WarChest.draw(level, v.id(), s.coins);
                            if (coins > 0) {
                                Ledger.addCoins(seller.id(), coins);
                                Economy.sold(seller.id(), coins);
                                CoinCensus.flow(v.id(), CoinCensus.Flow.IMPORT, coins);
                                CoinCensus.flow(seller.id(), CoinCensus.Flow.EXPORT, coins);
                                Villages.tell(seller.id(), level.getDayTime() / 24000L, "sold " + s.kit.one + " to " + Villages.name(v.id()) + "'s army for " + coins + " coin");
                            }
                            piece = got.get(0);
                            cost = coins;
                        }
                    }
                }
                case ORDER -> {
                    List<ItemStack> made = ORDERER.order(level, v, s.kit, s.item, 1, s.coins, "for the army against " + (enemy == null ? "the enemy" : Villages.name(enemy)));
                    if (!made.isEmpty()) {
                        piece = made.get(0);
                        cost = s.coins;
                    }
                }
                default -> { }
            }
            if (piece.isEmpty()) {
                done.add(new Step(s.who, s.kit, Source.NONE, Items.AIR, 0, null));
                continue;
            }
            put(level, v, g, s.kit, piece);
            given++;
            paid += cost;
            done.add(new Step(s.who, s.kit, s.source, piece.getItem(), cost, s.seller));
        }
        WarChest.spent(v.id(), enemy, "kit", paid);
        Plan carried = new Plan(done);
        if (given > 0) {
            Villages.tell(v.id(), level.getDayTime() / 24000L, "the levy was kitted out: " + String.join(" ", carried.words()));
            if (enemy != null) WarBooks.course(v.id(), enemy, level.getDayTime() / 24000L, "we kitted out the levy for " + paid + " coin");
        }
        Ledger.note(v.id(), "war.unarmed", Integer.toString(carried.unarmed()));
        return new Kitted(carried, paid, given);
    }

    /** The piece on the soldier: armour on, a shield on its arm, a blade or a bow into its pack. */
    static void put(ServerLevel level, Villages.Village v, VillageFolkEntity g, Kit k, ItemStack piece) {
        ItemStack s = WatchKit.mark(piece);
        if (k == Kit.ARMOUR && g.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) {
            g.setItemSlot(EquipmentSlot.CHEST, s);
            return;
        }
        if (k == Kit.SHIELD && g.getOffhandItem().isEmpty()) {
            g.setItemSlot(EquipmentSlot.OFFHAND, s);
            return;
        }
        ItemStack left = g.insertGiven(s);
        if (!left.isEmpty()) WarWorks.returnArms(level, v, left);
    }

    // ------------------------------------------------------------------ the order

    /** Made-to-order work: the commissions desk plugs in here; until then, the town's own makers make it on the spot. */
    @FunctionalInterface
    public interface Orderer {
        /** {@code n} of {@code item} for this kind, {@code paid} coin each for the labour; the pieces made (none if it cannot). */
        List<ItemStack> order(ServerLevel level, Villages.Village town, Kit kit, Item item, int n, int paid, String why);
    }

    /** The made-to-order hook (Commissions replaces it). */
    public static volatile Orderer ORDERER = Arming::madeOrOrdered;

    /** [r5] The town's own makers first, at once; what they could not make goes to the commissions book as a rushed war order
     *  (Commissions.orderForWar), delivered to the stores and issued from the armoury at the next muster. */
    static List<ItemStack> madeOrOrdered(ServerLevel level, Villages.Village v, Kit kit, Item item, int n, int paid, String why) {
        List<ItemStack> made = makers(level, v, kit, item, n, paid, why);
        int got = 0;
        for (ItemStack s : made) got += s.getCount();
        if (got < n) {
            try { Commissions.orderForWar(level, v.id(), item, n - got, true); } catch (RuntimeException ignored) {}
        }
        return made;
    }

    /** [hook] Order {@code n} of a piece for the war, paid in full: what the orderer made. */
    public static List<ItemStack> order(ServerLevel level, Villages.Village town, Kit kit, Item item, int n, String why) {
        return ORDERER.order(level, town, kit, item, n, labour(item), why);
    }

    /**
     * The town's own makers: the makings out of the stores, used up, the maker's labour out of the war chest into its purse,
     * and the piece made. None if the makings or the maker or the coin are wanting.
     */
    static List<ItemStack> makers(ServerLevel level, Villages.Village v, Kit kit, Item item, int n, int paid, String why) {
        List<ItemStack> out = new ArrayList<>();
        Recipe r = null;
        for (Recipe x : recipes(kit)) if (x.item == item) r = x;
        if (r == null) return out;
        VillageFolkEntity maker = maker(v.id(), kit, item);
        if (maker == null) return out;
        for (int k = 0; k < n; k++) {
            // The maker's own bench first (its skill, its tools, the whole way from the stores: Bench), else the plain recipe.
            Bench.Hand hand = Bench.handOf(level, v, maker, null);
            Bench.Plan bp = Bench.plan(level, v, item, 1, hand);
            if (bp.ok() && bp.made >= 1) {
                int coins = WarChest.draw(level, v.id(), paid);
                if (coins < paid) {
                    if (coins > 0) Ledger.addCoins(v.id(), coins);
                    break;
                }
                if (!Bench.make(level, v, bp, maker, hand).isEmpty()) {
                    List<ItemStack> got = Caravans.takeOut(level, v, x -> x.is(item), 1);
                    if (!got.isEmpty()) {
                        maker.earn(coins);
                        out.add(got.get(0));
                        continue;
                    }
                }
                Ledger.addCoins(v.id(), coins);                                // the bench failed it: the coin back, the plain recipe next
            }
            boolean have = true;
            for (Map.Entry<Predicate<ItemStack>, Integer> m : r.makings.entrySet()) if (Market.stock(level, v.id(), m.getKey()) < m.getValue()) have = false;
            if (!have) break;
            int coins = WarChest.draw(level, v.id(), paid);
            if (coins < paid) {
                if (coins > 0) Ledger.addCoins(v.id(), coins);
                break;
            }
            for (Map.Entry<Predicate<ItemStack>, Integer> m : r.makings.entrySet()) Caravans.takeOut(level, v, m.getKey(), m.getValue());
            maker.earn(coins);
            out.add(Mint.make(Mint.Reason.CRAFT_FROM_INPUTS, new ItemStack(item), "Arming.makers"));
        }
        if (!out.isEmpty()) {
            Villages.tell(v.id(), level.getDayTime() / 24000L, maker.displayNameCap() + " made " + out.size() + " " + new ItemStack(item).getHoverName().getString()
                .toLowerCase(java.util.Locale.ROOT) + " " + why + ", of " + r.words + " out of the stores, paid " + paid + "c a piece");
        }
        return out;
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
