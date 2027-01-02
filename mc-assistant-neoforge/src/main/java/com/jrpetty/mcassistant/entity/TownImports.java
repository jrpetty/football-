package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * [organic] "Bought from the traders", made true: coin buys only what a seller has. A town short of a thing (the beds'
 * wool, famine bread, a saddle, the works' brick) buys it out of another town's stores, the nearest first: the goods
 * come out of the seller's chests (or its kept stores while it sleeps: TownLod), the coin goes into the seller's
 * treasury. A seller keeps its own reserve and never sells below it. Nobody has it, nothing is bought: the town makes
 * it, gathers it, or goes without, and its want stays on its board.
 */
public final class TownImports {

    private TownImports() {}

    /** What a buy came to: how many lots, how many items, the coin paid, and who sold (the town names, in a line). */
    public record Bought(int lots, int items, int coins, String from) {
        static final Bought NONE = new Bought(0, 0, 0, "");
    }

    /** The least a seller keeps of a thing for itself: two lots, and never fewer than sixteen (one of a thing that does
     *  not stack: a saddle, a tool). */
    static int reserve(Item item, int lot) {
        return new ItemStack(item).getMaxStackSize() == 1 ? 1 : Math.max(16, 2 * lot);
    }

    /** [swap486] What the seller's own houses wait for of it: the wool for its beds, the glass for its windows. Nobody sells the bed from under itself. */
    static int ownNeed(UUID seller, Item item) {
        if (new ItemStack(item).is(net.minecraft.tags.ItemTags.WOOL)) return 3 * Math.max(0, Market.bedsShort(seller));
        if (item == net.minecraft.world.item.Items.GLASS) return Market.glassForWindows(seller);
        if (item == net.minecraft.world.item.Items.GLASS_PANE) return Restore.emptyWindows(seller);
        return 0;
    }

    /**
     * [colours471] As buy, of whatever kind of it the other towns have to spare: wool of any colour, planks and logs of any tree. The kind there is
     * most of first. (A town with sixty beds to make asked its neighbour for white wool, and the neighbour's forty sheep were grey.)
     */
    public static Bought buyAny(ServerLevel level, Villages.Village buyer, net.minecraft.tags.TagKey<Item> kinds, int lot, int pricePerLot, int maxLots, boolean toStores) {
        if (maxLots <= 0 || lot <= 0) return Bought.NONE;
        java.util.Map<Item, Integer> about = new java.util.HashMap<>();
        for (Villages.Village s : Villages.every()) {
            ServerLevel sl = s.id().equals(buyer.id()) ? null : level.getServer().getLevel(s.dim());
            if (sl == null || Market.stock(sl, s.id(), st -> st.is(kinds)) < lot) continue;
            if (TownLod.away(s.id())) {
                for (var h : net.minecraft.core.registries.BuiltInRegistries.ITEM.getTagOrEmpty(kinds)) {
                    int n = Market.stock(sl, s.id(), st -> st.is(h.value()));
                    if (n > 0) about.merge(h.value(), n, Integer::sum);
                }
            } else {
                Bench.held(sl, s.id()).forEach((it, n) -> { if (new ItemStack(it).is(kinds)) about.merge(it, n, Integer::sum); });
            }
        }
        List<Item> order = new ArrayList<>(about.keySet());
        order.sort((p, q) -> about.get(q) - about.get(p));
        int lots = 0, items = 0, coins = 0;
        java.util.Set<String> from = new java.util.LinkedHashSet<>();
        for (Item it : order) {
            if (lots >= maxLots) break;
            Bought b = buy(level, buyer, it, lot, pricePerLot, maxLots - lots, toStores);
            if (b.lots() <= 0) continue;
            lots += b.lots();
            items += b.items();
            coins += b.coins();
            from.addAll(List.of(b.from().split(" and ")));
        }
        return lots <= 0 ? Bought.NONE : new Bought(lots, items, coins, String.join(" and ", from));
    }

    /**
     * Up to {@code maxLots} lots of {@code lot} items of this thing for {@code buyer}, at {@code pricePerLot} coin each,
     * out of other towns' stores. The buyer pays out of its treasury (what it can afford of it); the goods go to
     * {@code buyer}'s stores if {@code toStores}, else they are only counted (the caller delivers them: a works' site).
     */
    public static Bought buy(ServerLevel level, Villages.Village buyer, Item item, int lot, int pricePerLot, int maxLots, boolean toStores) {
        if (maxLots <= 0 || lot <= 0) return Bought.NONE;
        Predicate<ItemStack> what = s -> s.is(item) && s.isComponentsPatchEmpty();
        List<Villages.Village> towns = new ArrayList<>();
        for (Villages.Village s : Villages.every()) if (!s.id().equals(buyer.id())) towns.add(s);
        towns.sort(Comparator.comparingDouble(s -> s.dim().equals(buyer.dim()) ? s.centre().distSqr(buyer.centre()) : Double.MAX_VALUE));
        int lots = 0, coins = 0;
        List<String> from = new ArrayList<>();
        for (Villages.Village s : towns) {
            if (lots >= maxLots) break;
            ServerLevel sl = level.getServer().getLevel(s.dim());
            if (sl == null) continue;
            if (Wars.atWar(buyer.id(), s.id())) continue;                                       // [swap486] nothing sold to the enemy
            int spare = Market.stock(sl, s.id(), what) - reserve(item, lot) - ownNeed(s.id(), item);
            int k = Math.min(maxLots - lots, spare / lot);
            // [eras] Either town without coin: the buyer pays in goods off its glut, at what each is worth (Barter).
            // [goods469] And a town with coin of its own and none of it left, the same: a town of three hundred that owed for months and had a barn full of
            // timber and stone bought no wool for its beds, its neighbour's chests of it a morning's walk off.
            boolean inKind = pricePerLot > 0 && (!EconomyEra.coin(buyer.id()) || !EconomyEra.coin(s.id()) || Ledger.coins(buyer.id()) < pricePerLot);
            if (pricePerLot > 0) k = Math.min(k, inKind ? (int) (Barter.glutWorth(level, buyer) / pricePerLot) : Ledger.coins(buyer.id()) / pricePerLot);
            if (k <= 0) continue;
            if (!TownWork.take(sl, s, what, k * lot)) continue;
            if (inKind) {
                Barter.payInKind(level, buyer, sl, s, k * pricePerLot);
                lots += k;
                from.add(Villages.name(s.id()));
                Villages.tell(s.id(), level.getDayTime() / 24000L, "swapped " + k * lot + " " + new ItemStack(item).getHoverName().getString()
                    .toLowerCase(java.util.Locale.ROOT) + " to " + Villages.name(buyer.id()) + " for goods");
                continue;
            }
            int paid = pricePerLot <= 0 ? 0 : Ledger.takeCoins(buyer.id(), k * pricePerLot);
            if (paid > 0) {
                Ledger.addCoins(s.id(), paid);
                Economy.sold(s.id(), paid);
                Economy.spent(buyer.id(), paid);
                CoinCensus.flow(buyer.id(), CoinCensus.Flow.IMPORT, paid);
                CoinCensus.flow(s.id(), CoinCensus.Flow.EXPORT, paid);
            }
            lots += k;
            coins += paid;
            from.add(Villages.name(s.id()));
            Villages.tell(s.id(), level.getDayTime() / 24000L, "sold " + k * lot + " " + new ItemStack(item).getHoverName().getString()
                .toLowerCase(java.util.Locale.ROOT) + " to " + Villages.name(buyer.id()) + (paid > 0 ? " for " + paid + " coin" : ""));
        }
        if (lots <= 0) return Bought.NONE;
        int items = lots * lot;
        if (toStores) {
            for (int left = items; left > 0; ) {
                int n = Math.min(left, new ItemStack(item).getMaxStackSize());
                ItemStack rest = Market.intoStores(level, buyer.id(), Mint.make(Mint.Reason.BOUGHT, new ItemStack(item, n)));
                if (!rest.isEmpty()) net.minecraft.world.level.block.Block.popResource(level, buyer.centre().above(), rest);
                left -= n;
            }
        } else {
            Mint.make(Mint.Reason.BOUGHT, new ItemStack(item, items));
        }
        return new Bought(lots, items, coins, String.join(" and ", from));
    }

    /** [goods469] Could this town pay that one so much, in coin or in goods off its glut? */
    static boolean couldPay(ServerLevel level, Villages.Village buyer, UUID seller, int worth) {
        return EconomyEra.coin(buyer.id()) && EconomyEra.coin(seller) && Ledger.coins(buyer.id()) >= worth || Barter.glutWorth(level, buyer) >= worth;
    }

    /** [goods469] What one town pays another for something bought of it, in coin if both have any, or else in goods. In words, or null if it could not. */
    @javax.annotation.Nullable
    static String pay(ServerLevel level, Villages.Village buyer, UUID seller, int worth) {
        if (EconomyEra.coin(buyer.id()) && EconomyEra.coin(seller) && Ledger.coins(buyer.id()) >= worth) {
            int paid = Ledger.takeCoins(buyer.id(), worth);
            Ledger.addCoins(seller, paid);
            Economy.sold(seller, paid);
            Economy.spent(buyer.id(), paid);
            CoinCensus.flow(buyer.id(), CoinCensus.Flow.IMPORT, paid);
            CoinCensus.flow(seller, CoinCensus.Flow.EXPORT, paid);
            return paid + " coin";
        }
        Villages.Village s = Villages.get(seller);
        ServerLevel sl = s == null ? null : level.getServer().getLevel(s.dim());
        return sl != null && Barter.payInKind(level, buyer, sl, s, worth) > 0 ? "goods" : null;
    }

    /**
     * [organic] One of whatever answers {@code what}, bought out of the nearest other town's stores that has more than sixteen of
     * it over, for {@code coins} paid into that town's treasury (the caller has the coin from its own account: a ship's fund).
     * The thing goes nowhere (the caller lays it). True if bought.
     */
    public static boolean buyOne(ServerLevel level, Villages.Village buyer, Predicate<ItemStack> what, int coins) {
        List<Villages.Village> towns = new ArrayList<>();
        for (Villages.Village s : Villages.every()) if (!s.id().equals(buyer.id())) towns.add(s);
        towns.sort(Comparator.comparingDouble(s -> s.dim().equals(buyer.dim()) ? s.centre().distSqr(buyer.centre()) : Double.MAX_VALUE));
        for (Villages.Village s : towns) {
            ServerLevel sl = level.getServer().getLevel(s.dim());
            if (sl == null || Market.stock(sl, s.id(), what) <= 16) continue;
            if (coins > 0 && !EconomyEra.coin(s.id())) continue;               // [eras] a town with no coin takes none
            if (!TownWork.take(sl, s, what, 1)) continue;
            if (coins > 0) {
                Ledger.addCoins(s.id(), coins);
                Economy.sold(s.id(), coins);
                CoinCensus.flow(s.id(), CoinCensus.Flow.EXPORT, coins);
            }
            return true;
        }
        return false;
    }

    /** How many of this thing the other towns could sell {@code buyer} now (over their reserves), for its board and tests. */
    public static int forSale(ServerLevel level, Villages.Village buyer, Item item, int lot) {
        Predicate<ItemStack> what = s -> s.is(item) && s.isComponentsPatchEmpty();
        int n = 0;
        for (Villages.Village s : Villages.every()) {
            if (s.id().equals(buyer.id())) continue;
            ServerLevel sl = level.getServer().getLevel(s.dim());
            if (sl != null && !Wars.atWar(buyer.id(), s.id())) n += Math.max(0, Market.stock(sl, s.id(), what) - reserve(item, lot) - ownNeed(s.id(), item));
        }
        return n;
    }
}
