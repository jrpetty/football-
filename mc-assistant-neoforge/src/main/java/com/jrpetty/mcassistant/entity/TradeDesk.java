package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * [citizen2] The trade desk (page "trade"): doing business with the town itself and with the towns round about, all by
 * buttons. Before it, a supply contract was signed only by saying "I'll sign", a bulk order only by naming the thing and the
 * number, a bid only by saying "I bid 30", and a route charter took fifty coins for whichever town was nearest. Now:
 * <ul>
 * <li><b>The town:</b> the supply contract on offer (what it's short of, how many a week, the price) with Sign, the one
 *     signed with Deliver and the weeks to go; a stake in the town's works (how much, Invest, what it's earning); the
 *     market-day auction (the lot, the best bid, Bid).</li>
 * <li><b>Orders:</b> a bulk order from the stores' own spare (the thing, how many, the price quoted first), and an order
 *     put by collected when it's made.</li>
 * <li><b>Routes:</b> every neighbour, how it feels about us, how far, who holds the route; Charter (asked once more first:
 *     fifty coins); sign on to guard the next caravan.</li>
 * <li><b>Prices:</b> the town's goods, here and in each neighbour, dearest and cheapest marked.</li>
 * <li><b>More:</b> the other ways to trade, each with its button: contracts with players, a market stall or pitch, your
 *     shop, the harbour's freight and passages, shares and land.</li>
 * </ul>
 * Every button goes through the same code the folk use in talk (Commerce), on the server, checked there.
 */
public final class TradeDesk implements PlayerLife.Page {

    static final String[][] TABS = { { "town", "The town" }, { "orders", "Orders" }, { "routes", "Routes" }, { "prices", "Prices" }, { "more", "More" } };
    static final String[] STAKES = { "10", "25", "50", "100", "250" };
    static final String[] COUNTS = { "16", "32", "64", "128", "256" };

    @Override
    public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        LifePage page = new LifePage("trade", "The trade desk", v == null ? "No town near" : "Business with " + Villages.name(v.id()) + " and the towns round about",
            p.registryAccess());
        if (c.tab.isEmpty()) c.tab = "town";
        for (String[] t : TABS) page.tab(t[0], t[1], c.tab.equals(t[0]));
        if (v == null) { page.text("Walk into a town: its trade desk is its own.", 4); return page; }
        PropertyBook.confirmBox(page, c);
        if (!Belonging.hintSeen(p.getUUID(), "trade")) {
            page.box("First time here", List.of("The town buys, sells and signs here, not only at its stalls. A supply contract pays a third over "
                + "the going price for what it's short of; a bulk order comes a tenth off; a route of your own pays you a tenth of every load."), 4);
            page.buttons().button("Got it", "hint", LifePage.args("id", "trade"));
        }
        page.text("Coin on you: " + Market.coinsHeld(p) + "c. Your account at the treasury: " + Commerce.account(v.id(), p.getUUID()), 4);
        switch (c.tab) {
            case "orders" -> orders(level, p, v, page);
            case "routes" -> routes(level, p, v, page);
            case "prices" -> prices(level, v, page);
            case "more" -> more(page);
            default -> town(level, p, v, page);
        }
        return page;
    }

    // ------------------------------------------------------------------ the town

    void town(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        long day = level.getDayTime() / 24000L;
        page.heading("Supply contract");
        String[] k = Commerce.fields(id, "contract/" + p.getUUID());
        if (k != null && k.length >= 6) {
            Commerce.Supply s = supplyOf(k[0]);
            int price = (int) Commerce.num(k[2]), done = (int) Commerce.num(k[5]);
            long last = Commerce.num(k[4]);
            if (s == null) page.text("Your contract is no use to the town now.", 2);
            else {
                int have = Commerce.taking(p, s.counts());
                boolean thisWeek = day - last < 7 && done > 0;
                LifePage.Row row = page.row(new ItemStack(s.sample()), s.count() + " " + s.words() + " a week, " + price + "c a time",
                    done + " of 4 weeks kept. " + (thisWeek ? "This week's is in; next week from day " + (last + 7) + "." : "You carry " + have + " of the " + s.count() + "."),
                    "signed");
                row.button("Deliver", "deliver", null, !thisWeek && have >= s.count(), thisWeek ? "This week's is in already" : "You need " + s.count() + " " + s.words() + " on you").primary();
            }
        } else {
            Offer o = offer(level, id);
            if (o == null) page.text("The town isn't short of anything a contract would help with just now. Look again tomorrow.", 4);
            else {
                page.row(new ItemStack(o.s.sample()), "Wanted: " + o.s.count() + " " + o.s.words() + " a week, for 4 weeks",
                    o.price + "c each time: a third over its worth. Miss a week and the town notices.", o.price + "c")
                    .button("Sign", "sign", null).primary();
            }
        }
        page.heading("A stake in the town's works");
        String[] i = Commerce.fields(id, "invest/" + p.getUUID());
        if (i != null && i.length >= 2 && day <= Commerce.num(i[1])) {
            page.text(Commerce.num(i[0]) + "c in the works until day " + Commerce.num(i[1]) + ". Its share goes into your account here each morning "
                + "(up to a half in the hundred a day, as the works do), and the stake comes back at the end.", 4);
        } else {
            page.text("Two weeks in the town's works: a share of how they do, paid into your account here each morning, and the stake back after.", 4);
            page.choice("stake", "How much", STAKES, labels(STAKES, "c"), "50");
            page.buttons().button("Invest", "invest", null).primary();
        }
        page.heading("Market-day auction");
        if (Auctions.holds(id)) {
            page.text("This town holds its auctions in the auction house on the square: bid at its counter.", 4);
            BlockPos at = auctionHouse(id);
            if (at != null) page.buttons().button("Show me", "showauction", null);
        } else {
            String[] a = Commerce.fields(id, "auction");
            String won = Ledger.note(id, "auction.won/" + p.getUUID());
            if (won != null && !won.isEmpty()) {
                Item it = Commerce.itemOf(won);
                page.row(it == null ? null : new ItemStack(it), "You won the " + (it == null ? "lot" : Commerce.name(it)), "It's in the stores for you.", "")
                    .button("Collect it", "collect", null).primary();
            } else if (a == null || a.length < 6 || day > Commerce.num(a[5]) + 1 || Commerce.itemOf(a[0]) == null) {
                page.text("Nothing up just now. On market day the town puts its finest spare thing up for bids.", 4);
            } else {
                Item it = Commerce.itemOf(a[0]);
                int reserve = (int) Commerce.num(a[1]), best = (int) Commerce.num(a[2]);
                int least = Math.max(reserve, best + 1);
                boolean mine = a[3].equals(p.getUUID().toString());
                page.row(new ItemStack(it), "Up for auction: " + Commerce.name(it), (best > 0 ? "Best bid " + best + "c, from " + (mine ? "you" : a[4]) + "." : "Bids from " + reserve + "c.")
                    + " It goes to the best bid tomorrow; a bid beaten goes back into your account.", least + "c to bid");
                LifePage.Row b = page.buttons();
                for (int add : new int[]{ 0, 5, 20 }) {
                    int bid = least + add;
                    b.button("Bid " + bid + "c", "bid", LifePage.args("n", bid), !mine && Market.coinsHeld(p) >= bid, mine ? "Yours is the best bid" : "You've " + Market.coinsHeld(p) + "c on you");
                }
            }
        }
    }

    /** The contract the town would offer now: its first shortage a contract helps with, at a third over its worth. */
    record Offer(Commerce.Supply s, int price) {}

    @Nullable
    static Offer offer(ServerLevel level, UUID village) {
        for (Villages.Need n : Villages.needs(level, village)) {
            Commerce.Supply s = Commerce.supplyFor(n.task());
            if (s == null) continue;
            return new Offer(s, (int) Math.max(1, Math.round(Prices.each(s.sample()) * s.count() * 1.3)));
        }
        return null;
    }

    @Nullable
    static Commerce.Supply supplyOf(String task) {
        try {
            return Commerce.supplyFor(Villages.Task.valueOf(task));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Nullable
    static BlockPos auctionHouse(UUID village) {
        Ledger.Building b = Auctions.house(village);
        return b == null ? null : b.anchor();
    }

    // ------------------------------------------------------------------ orders

    void orders(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        long day = level.getDayTime() / 24000L;
        String[] o = Commerce.fields(id, "bulk/" + p.getUUID());
        page.heading("Your order");
        if (o != null && o.length >= 4 && Commerce.itemOf(o[0]) != null) {
            Item it = Commerce.itemOf(o[0]);
            int count = (int) Commerce.num(o[1]), deposit = (int) Commerce.num(o[2]);
            long due = Commerce.num(o[3]);
            int total = Commerce.bulkPrice(level, id, it, count);
            boolean ready = Budget.spare(level, id, new ItemStack(it)) >= count;
            page.row(new ItemStack(it), count + " " + Commerce.name(it), deposit + "c paid down, " + Math.max(0, total - deposit) + "c to pay on collection. "
                + (ready ? "Ready now." : day > due ? "Late: collect it for your deposit back." : "Being made: by day " + due + "."), ready ? "ready" : "day " + due)
                .button(ready ? "Collect and pay" : day > due ? "Have my deposit back" : "Ask after it", "collectorder", null).primary();
            page.text("One order at a time: this one first.", 4);
            return;
        }
        page.text("No order in. Order from the stores' spare below, a tenth off for the quantity; what they haven't got is made for you "
            + "within the week, a quarter down.", 4);
        List<Budget.Offer> offers = Budget.forSale(level, id, 12);
        List<String> ids = new ArrayList<>(), names = new ArrayList<>();
        for (Budget.Offer f : offers) { ids.add(Commerce.idOf(f.item())); names.add(f.name() + " (" + f.count() + " spare)"); }
        for (Item it : new Item[]{ Items.COBBLESTONE, Items.OAK_LOG, Items.BREAD, Items.TORCH, Items.STONE_BRICKS }) {
            String k = Commerce.idOf(it);
            if (!ids.contains(k) && Prices.each(it) > 0) { ids.add(k); names.add(Commerce.name(it) + " (to order)"); }
        }
        page.heading("A bulk order");
        if (ids.isEmpty()) { page.text("The stores have nothing to spare to order from.", 4); return; }
        String chosen = PlayerLife.ctx(p).args.getString("thing");
        if (!ids.contains(chosen)) chosen = ids.get(0);
        page.choice("thing", "What", ids.toArray(new String[0]), names.toArray(new String[0]), chosen);
        page.choice("count", "How many", COUNTS, COUNTS, "64");
        page.buttons().button("Price it", "quote", null).button("Order it", "order", null).primary();
    }

    // ------------------------------------------------------------------ routes

    void routes(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        List<Villages.Village> ns = Diplomacy.neighboursOf(id);
        page.heading("Trade routes");
        page.text("A route of your own costs " + Commerce.CHARTER_COST + "c: the town's caravans run it, and a tenth of every load sold there "
            + "goes into your account here. Nobody runs a route to a town we've bad blood with.", 4);
        if (ns.isEmpty()) { page.text("No town is near enough to trade with yet.", 4); }
        for (Villages.Village o : ns) {
            int rel = Ledger.relation(id, o.id());
            String holder = Ledger.note(id, "charter/" + o.id());
            boolean mine = holder != null && holder.equals(p.getUUID().toString());
            boolean held = holder != null && !holder.isEmpty();
            int far = (int) Math.sqrt(v.centre().distSqr(o.centre()));
            String feel = rel >= Diplomacy.ALLIANCE ? "allies" : rel >= Diplomacy.FRIENDLY ? "friendly" : rel > Diplomacy.UNEASY ? "civil" : rel > Diplomacy.FEUD ? "uneasy" : "a feud";
            LifePage.Row row = page.row(new ItemStack(Items.CHEST_MINECART), Villages.name(o.id()), far + " blocks " + Diplomacy.way(v, o) + ", " + feel
                + (Envoys.pact(id, o.id()) ? ", a trade pact." : ".") + (mine ? " The route is yours." : held ? " Somebody else holds the route." : ""), mine ? "yours" : "");
            if (!held) row.button("Charter (" + Commerce.CHARTER_COST + "c)", "charter", LifePage.args("to", o.id().toString()),
                rel > Diplomacy.UNEASY && Market.coinsHeld(p) >= Commerce.CHARTER_COST,
                rel <= Diplomacy.UNEASY ? "Not while there's bad blood" : "You need " + Commerce.CHARTER_COST + "c on you");
        }
        page.heading("Guard a caravan");
        String signed = Ledger.note(id, "escort/" + p.getUUID());
        long day = level.getDayTime() / 24000L;
        boolean on = signed != null && !signed.isEmpty() && day - Commerce.num(signed) <= 3;
        page.text(on ? "You're signed on. Walk with the next caravan out (they leave in the mornings) and keep by the carrier: "
            + Commerce.ESCORT_PAY + "c at the other end." : "Walk beside the next caravan out to its town and be paid " + Commerce.ESCORT_PAY + "c when it gets there.", 4);
        page.buttons().button(on ? "Signed on" : "Sign on as escort", "escort", null, !on, "You're signed on already");
    }

    // ------------------------------------------------------------------ prices

    void prices(ServerLevel level, Villages.Village v, LifePage page) {
        List<Villages.Village> places = new ArrayList<>();
        places.add(v);
        places.addAll(Diplomacy.neighboursOf(v.id()));
        if (places.size() > 4) places = places.subList(0, 4);
        page.heading("What things fetch, here and round about");
        StringBuilder head = new StringBuilder();
        for (Villages.Village o : places) head.append(head.length() == 0 ? "" : " · ").append(Villages.name(o.id()));
        page.text(head.toString(), 4);
        int shown = 0;
        for (Market.Good g : Market.GOODS) {
            if (g.need() == Villages.Task.NONE || shown >= 12) continue;
            double hi = -1, lo = Double.MAX_VALUE;
            Villages.Village dear = null, cheap = null;
            StringBuilder sb = new StringBuilder();
            for (Villages.Village o : places) {
                double each = PriceIndex.each(level, o.id(), g);
                sb.append(sb.length() == 0 ? "" : " · ").append(Budget.priceWords(each));
                if (each > hi) { hi = each; dear = o; }
                if (each < lo) { lo = each; cheap = o; }
            }
            String right = dear == null || cheap == null || hi - lo < 0.05 ? "the same" : "buy in " + Villages.name(cheap.id());
            page.row(null, Commerce.capital(g.name().toLowerCase(Locale.ROOT)), sb.toString(), right);
            shown++;
        }
        page.text("Buy cheap, sell dear: the town's stores buy at its own price; a route between two towns carries the difference.", 4);
    }

    // ------------------------------------------------------------------ more

    void more(LifePage page) {
        page.heading("Other ways to trade");
        page.row(new ItemStack(Items.ANVIL), "Something made to order", "Anything a trade here makes, from any maker: quotes side by side, a deposit, "
            + "the balance on delivery.", "").button("Commissions", "go", LifePage.args("to", "commission"));   // [commissions]
        page.row(new ItemStack(Items.WRITABLE_BOOK), "A contract with another player", "Goods or a service for coin, escrow held at the hall.", "")
            .button("Contracts", "go", LifePage.args("to", "contracts"));
        page.row(new ItemStack(Items.OAK_FENCE), "A market stall or a pitch", "Let a stall on the square by the week, or a pitch on market day.", "")
            .button("Stalls", "go", LifePage.args("to", "premises#stalls"));
        page.row(new ItemStack(Items.BARREL), "Your shop", "Your counter, your prices, your takings.", "").button("Your shop", "go", LifePage.args("to", "shop"));
        page.row(new ItemStack(Items.OAK_BOAT), "Freight by sea", "Hold the goods and right-click a ship's company at her berth: she carries them "
            + "to her port of call for a little a lot, and they wait for you at its harbour office.", "").button("The harbour", "go", LifePage.args("to", "harbour#ships"));
        page.row(new ItemStack(Items.GOLD_INGOT), "Shares and land", "Shares in the town's firms (bought at once), land titles that earn.", "")
            .button("Capital", "go", LifePage.args("to", "all#capital"));
        page.row(new ItemStack(Items.EMERALD), "Sell to the stores", "The stores' counter buys at the posted price; the town's Wanted orders pay more.", "")
            .button("Show me the stores", "showstores", null);
    }

    // ------------------------------------------------------------------ the buttons

    static String[] labels(String[] vs, String suffix) {
        String[] out = new String[vs.length];
        for (int i = 0; i < vs.length; i++) out[i] = vs[i] + suffix;
        return out;
    }

    @Override
    public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        if (v == null) return "!No town here.";
        String common = PropertyBook.common(p, c, action, args, this);
        if (common != null) return common;
        UUID id = v.id();
        long day = level.getDayTime() / 24000L;
        CompoundTag f = args.getCompound("f");
        switch (action) {
            case "sign" -> {
                Offer o = offer(level, id);
                if (o == null) return "!The town isn't short of anything a contract would help with now.";
                return result(Commerce.contract(level, id, p, "I'll sign"));
            }
            case "deliver" -> { return result(Commerce.contract(level, id, p, "")); }
            case "invest" -> {
                int n = ShopPage.parse(f.getString("stake"), 50);
                if (n > 20 && !args.getBoolean("sure")) return PropertyBook.ask(c, "invest", LifePage.args("f", f), "Put " + n + "c into the town's works for two weeks?", "Invest " + n + "c");
                return result(Commerce.invest(level, id, p, "invest " + n));
            }
            case "bid" -> {
                int n = args.getInt("n");
                if (n > 20 && !args.getBoolean("sure")) return PropertyBook.ask(c, "bid", LifePage.args("n", n), "Bid " + n + "c? It's held at the treasury, and comes back to your account if you're outbid.", "Bid " + n + "c");
                return result(Commerce.auction(level, id, p, "I bid " + n));
            }
            case "collect" -> { return result(Commerce.auction(level, id, p, "")); }
            case "showauction" -> { return TownHall.showMe(p, auctionHouse(id), "The auction house"); }
            case "quote", "order" -> {
                Item it = Commerce.itemOf(f.getString("thing"));
                c.args.putString("thing", f.getString("thing"));
                if (it == null) return "!Pick the thing to order.";
                int n = Math.max(1, Math.min(1024, ShopPage.parse(f.getString("count"), 64)));
                int total = Commerce.bulkPrice(level, id, it, n), spare = Budget.spare(level, id, new ItemStack(it));
                String quote = n + " " + Commerce.name(it) + ": " + total + "c, a tenth off. " + (spare >= n ? "The stores have it now." : "The stores have " + Math.max(0, spare)
                    + "; the rest is made within the week, " + Math.max(1, total / 4) + "c down.");
                if (action.equals("quote")) return quote;
                int pay = spare >= n ? total : Math.max(1, total / 4);
                if (pay > 20 && !args.getBoolean("sure")) return PropertyBook.ask(c, "order", LifePage.args("f", f), quote + " Order it?", "Order (" + pay + "c now)");
                return result(Commerce.bulk(level, id, p, "order " + n + " " + BuiltIns.path(it)));
            }
            case "collectorder" -> {
                String[] o = Commerce.fields(id, "bulk/" + p.getUUID());
                Item it = o == null ? null : Commerce.itemOf(o[0]);
                if (it == null) return "!No order in.";
                return result(Commerce.bulk(level, id, p, "is my order ready? " + BuiltIns.path(it)));
            }
            case "charter" -> {
                Villages.Village o;
                try { o = Villages.get(UUID.fromString(args.getString("to"))); } catch (IllegalArgumentException e) { o = null; }
                if (o == null) return "!That town's gone.";
                if (!args.getBoolean("sure")) return PropertyBook.ask(c, "charter", LifePage.args("to", o.id().toString()),
                    "Charter the route to " + Villages.name(o.id()) + " for " + Commerce.CHARTER_COST + "c? It's yours for good: a tenth of every load.", "Charter it");
                return result(Commerce.charter(day, id, p, "a route to " + Villages.name(o.id())));
            }
            case "escort" -> { return result(Commerce.escort(day, id, p)); }
            case "showstores" -> {
                Ledger.Building b = Store.main(id);
                return TownHall.showMe(p, b == null ? v.centre() : b.anchor(), "The stores");
            }
            case "go" -> {
                String to = args.getString("to");
                int hash = to.indexOf('#');
                PlayerLife.open(p, hash < 0 ? to : to.substring(0, hash), hash < 0 ? null : LifePage.args("tab", to.substring(hash + 1)));
                return "#open:";
            }
            default -> { return null; }
        }
    }

    /** What the town said, as the page's word: a refusal marked as one. */
    static String result(String said) {
        if (said == null) return "";
        String l = said.toLowerCase(Locale.ROOT);
        boolean no = l.startsWith("you've not") || l.startsWith("you need") || l.startsWith("you'll have to") || l.contains(" you'd need ")
            || l.startsWith("we're not short") || l.startsWith("nothing up") || l.startsWith("somebody else") || l.startsWith("trade with")
            || l.startsWith("a charter costs") || l.startsWith("to invest") || l.startsWith("we don't deal") || l.startsWith("you've an order")
            || l.startsWith("we'd have to") || l.contains("you've no coin") || l.startsWith("your contract") && l.contains("no use")
            || l.contains(" would be ") && l.contains("you've ");
        return no ? "!" + said : said;
    }

    /** Tests: what the town's contract would ask for a week (the sample, so many), or empty if nothing. */
    public static ItemStack wantedForTests(ServerLevel level, UUID village) {
        Offer o = offer(level, village);
        return o == null ? ItemStack.EMPTY : new ItemStack(o.s().sample(), o.s().count());
    }

    /** Tests: the weeks kept of this player's contract, or -1 for none signed. */
    public static int contractWeeksForTests(UUID village, UUID player) {
        String[] k = Commerce.fields(village, "contract/" + player);
        return k == null || k.length < 6 ? -1 : (int) Commerce.num(k[5]);
    }

    /** Tests: is there a stake of this player's in the town's works; who holds the route to a town (a UUID string, or ""). */
    public static boolean investedForTests(UUID village, UUID player) {
        return Commerce.fields(village, "invest/" + player) != null;
    }

    public static String routeHolderForTests(UUID village, UUID to) {
        String h = Ledger.note(village, "charter/" + to);
        return h == null ? "" : h;
    }

    /** Small helpers kept here so the page needs nothing new elsewhere. */
    static final class BuiltIns {
        static String path(Item it) {
            return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it).getPath().replace('_', ' ');
        }
    }
}
