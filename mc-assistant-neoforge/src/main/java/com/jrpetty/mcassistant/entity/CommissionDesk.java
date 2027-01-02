package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.Commissions.Ask;
import com.jrpetty.mcassistant.entity.Commissions.Delivery;
import com.jrpetty.mcassistant.entity.Commissions.Entry;
import com.jrpetty.mcassistant.entity.Commissions.Payer;
import com.jrpetty.mcassistant.entity.Commissions.Quote;
import com.jrpetty.mcassistant.entity.Commissions.Shelf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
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
 * [commissions] The commission desk (page "commission"): anything a trade makes, ordered by buttons, from any maker in the
 * town. Reached from a maker in talk ("I'd like something made"), a firm's counter, the trade desk, the Town Hall and the
 * War Banner.
 * <ul>
 * <li><b>Order:</b> the catalogue on its shelves (tools, armour, arms, siege, furniture, building, food, cloth, ships, the
 *     town's things), searched by name, each thing a tile with its icon; then how many, the makings (the maker buys them, or
 *     you bring what you carry), where it goes, a rush, and who pays (you, a firm of yours, the treasury as leader, the war);
 *     then a quote from every maker of the trade side by side (the price, when, its hand, its name for its work, the
 *     cheapest, the soonest and the best marked), each opened up line by line, and ordered after a last word.</li>
 * <li><b>Your orders:</b> each with its makings got and its hours at the bench, its parts if it has them; pay and collect,
 *     cancel (what comes back said first), or leave a made thing with its maker.</li>
 * <li><b>The board:</b> the folk's orders open to a crafter: take one, make it yourself, hand it over and be paid.</li>
 * <li><b>The town:</b> every order going, each maker's queue and name; as leader, order for the town out of the treasury.</li>
 * <li><b>War:</b> engines, parts, arms and shot ordered for the war out of the treasury, a rush, and the decree that war orders
 *     come first.</li>
 * </ul>
 */
public final class CommissionDesk implements PlayerLife.Page {

    static final String[][] TABS = { { "order", "Order" }, { "mine", "Your orders" }, { "board", "The board" }, { "town", "The town" }, { "war", "War" } };
    static final int PER_PAGE = 60;
    static final String[] COUNTS = { "1", "2", "3", "4", "6", "8", "12", "16", "32", "64", "128", "256" };

    /** The war's own shelf: what a leader orders for a campaign. */
    static final String[][] WAR = {
        { "mc_assistant:battering_ram", "1" }, { "mc_assistant:trebuchet", "1" }, { "mc_assistant:mangonel", "1" }, { "mc_assistant:ballista", "1" },
        { "mc_assistant:cannon", "1" }, { "minecraft:arrow", "64" }, { "minecraft:crossbow", "4" }, { "minecraft:bow", "4" },
        { "minecraft:iron_sword", "6" }, { "minecraft:shield", "6" }, { "minecraft:iron_helmet", "6" }, { "minecraft:iron_chestplate", "6" },
        { "minecraft:iron_leggings", "6" }, { "minecraft:iron_boots", "6" }, { "mc_assistant:siege_stone", "16" }, { "mc_assistant:ballista_bolt", "16" },
        { "mc_assistant:cannonball", "12" }, { "mc_assistant:fire_pot", "8" }, { "mc_assistant:bandage", "12" }, { "minecraft:tnt", "4" } };

    @Override
    public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        LifePage page = new LifePage("commission", "Commissions", v == null ? "No town near" : "Anything made to order in " + Villages.name(v.id()), p.registryAccess());
        if (c.tab.isEmpty()) c.tab = "order";
        boolean war = v != null && !Wars.enemies(v.id()).isEmpty();
        for (String[] t : TABS) {
            if (t[0].equals("war") && !war && !c.tab.equals("war")) continue;
            page.tab(t[0], t[0].equals("board") && v != null && !Commissions.boardJobs(v.id()).isEmpty() ? t[1] + " (" + Commissions.boardJobs(v.id()).size() + ")" : t[1],
                c.tab.equals(t[0]));
        }
        if (v == null) { page.text("Walk into a town: its makers take orders here.", 4); return page; }
        TownHall.confirmBox(page, c);
        if (!Belonging.hintSeen(p.getUUID(), "commission")) {
            page.box("How a commission works", List.of(
                "Pick a thing, say how many, and every maker of its trade quotes: the makings at the stores' price, their hours at their wage, their margin, "
                    + "and any fees, line by line. A deposit down, the balance when it's made.",
                "The maker buys the makings (or you bring them), works it at its bench after what's ahead of it, and sends it where you said."), 4);
            page.buttons().button("Got it", "hint", LifePage.args("id", "commission"));
        }
        page.text("Coin on you: " + Market.coinsHeld(p) + "c." + (PlayerLeader.leads(v.id(), p.getUUID()) ? " The treasury: " + Businesses.treasuryPence(v.id()) / 100 + "c." : ""), 4);
        switch (c.tab) {
            case "mine" -> mine(level, p, v, page);
            case "board" -> board(level, p, v, page);
            case "town" -> town(level, p, v, c, page);
            case "war" -> war(level, p, v, c, page);
            default -> order(level, p, v, c, page);
        }
        return page;
    }

    // ------------------------------------------------------------------ order

    void order(ServerLevel level, ServerPlayer p, Villages.Village v, PlayerLife.Ctx c, LifePage page) {
        UUID id = v.id();
        String mfix = c.str("mfix");
        Commissions.Maker fixed = mfix.isEmpty() ? null : Commissions.asked(level, id, mfix);
        if (fixed != null) {
            LifePage.Row r = page.row(new ItemStack(Items.ANVIL), "Ordering from " + fixed.name(), "Their quote is marked; the others of the trade quote too, to compare.", "");
            if (fixed.folk() != null) r.face(fixed.folk());
            r.button("Any maker", "unfix", null);
        }
        Payer payer = payer(c);
        if (payer == Payer.TOWN || payer == Payer.WAR) page.box(payer == Payer.WAR ? "A war order" : "A public commission",
            List.of("Paid out of the treasury" + (payer == Payer.WAR ? " (the war chest)" : "") + ", the full price; delivered to the town's stores."), payer == Payer.WAR ? 3 : 1);
        Item chosen = Commissions.item(c.str("item"));
        if (chosen == Items.AIR) { browse(level, p, c, page, fixed); return; }
        Entry e = Commissions.entry(level, chosen);
        if (e == null) { c.args.remove("item"); browse(level, p, c, page, fixed); return; }
        page.heading("What");
        page.row(new ItemStack(chosen), e.name(), "Made by " + e.trade().words + (Craftsmanship.rung(chosen) > 0 ? "; level " + Craftsmanship.rung(chosen) + " work" : "")
            + ". On the " + e.shelf().words.toLowerCase(Locale.ROOT) + " shelf.", e.orderable() ? "" : "not to order")
            .button("Choose another", "back", null);
        if (!e.orderable()) { page.text("It can't be had made: " + e.why() + ".", 3); return; }
        List<Commissions.Making> mk = Commissions.makings(level, id, chosen, 1);
        if (!mk.isEmpty()) {
            List<String> words = new ArrayList<>();
            for (Commissions.Making m : mk) words.add(m.words());
            page.text("Made of (for one making): " + String.join(", ", words) + ".", 4);
        }
        int max = new ItemStack(chosen).getMaxStackSize() == 1 ? 16 : Commissions.MOST;
        List<String> counts = new ArrayList<>();
        for (String s : COUNTS) if (Integer.parseInt(s) <= max) counts.add(s);
        page.choice("count", "How many", counts.toArray(new String[0]), counts.toArray(new String[0]), c.str("count").isEmpty() ? "1" : c.str("count"));
        page.choice("bring", "The makings", new String[]{ "0", "1" }, new String[]{ "The maker buys them", "I'll bring what I carry" }, c.str("bring").isEmpty() ? "0" : c.str("bring"));
        if (payer == Payer.TOWN || payer == Payer.WAR) {
            page.text("Delivered to the town's stores.", 4);
        } else {
            page.choice("deliver", "Delivered", new String[]{ "PICKUP", "CHEST", "HOME" },
                new String[]{ "Handed to me", "To the chest by me", "To my house" }, c.str("deliver").isEmpty() ? "PICKUP" : c.str("deliver"));
        }
        page.choice("rush", "Rush", new String[]{ "0", "1" }, new String[]{ "No: in its turn", "Rush: double hours, half the labour again" }, c.str("rush").isEmpty() ? "0" : c.str("rush"));
        List<String> pv = new ArrayList<>(), pl = new ArrayList<>();
        pv.add("me"); pl.add("Me");
        for (Business b : Businesses.all(id)) {
            for (Business.Stake s : b.owners) if (s.holder() == Business.Holder.PLAYER && p.getUUID().equals(s.who())) { pv.add("firm:" + b.id); pl.add(b.name); break; }
        }
        if (PlayerLeader.leads(id, p.getUUID())) {
            pv.add("town"); pl.add("The treasury (a public work)");
            if (!Wars.enemies(id).isEmpty()) { pv.add("war"); pl.add("The war chest"); }
        }
        if (pv.size() > 1) page.choice("payer", "Who pays", pv.toArray(new String[0]), pl.toArray(new String[0]), c.str("payer").isEmpty() ? "me" : c.str("payer"));
        page.buttons().button("Get quotes", "quote", null).primary();
        if (!c.args.getBoolean("quotes")) return;
        Ask a = ask(p, v, c, chosen);
        List<Quote> qs = Commissions.quotes(level, id, a);
        if (qs.isEmpty()) { page.text("Nobody here works that trade.", 3); return; }
        page.heading("Quotes: " + Bench.words(chosen, a.count));
        int cheapest = Integer.MAX_VALUE, best = -1;
        double soonest = Double.MAX_VALUE;
        for (Quote q : qs) if (q.ok) { cheapest = Math.min(cheapest, q.total); soonest = Math.min(soonest, q.days); best = Math.max(best, q.grade); }
        for (Quote q : qs) {
            List<String> tags = new ArrayList<>();
            if (q.ok && q.total == cheapest) tags.add("cheapest");
            if (q.ok && q.days == soonest) tags.add("soonest");
            if (q.ok && q.grade == best && q.maker.skill() > 0) tags.add("best work");
            if (fixed != null && q.maker.key().equals(fixed.key())) tags.add("asked for");
            String sub = !q.ok ? "Won't: " + q.why + "." : "Ready in about " + Commissions.daysWords(q.days) + " (" + (q.queueHours > 0 ? String.format(Locale.ROOT, "%.0f h of work ahead", q.queueHours) : "nothing ahead")
                + (q.waitDays > 0 ? ", makings to get in" : "") + "). " + capital(q.gradeWords()) + ". Name " + Commissions.stars(q.reputation)
                + (tags.isEmpty() ? "" : ". " + capital(String.join(", ", tags)) + ".");
            LifePage.Row r = page.row(q.maker.firm() != null ? new ItemStack(Items.BARREL) : q.maker.kind().equals("town") ? new ItemStack(Items.CRAFTING_TABLE) : new ItemStack(chosen),
                q.maker.words(), sub, q.ok ? q.total + "c" : "");
            if (q.maker.folk() != null) r.face(q.maker.folk());
            boolean open = c.str("detail").equals(q.maker.key());
            r.button(open ? "Hide" : "Details", "detail", LifePage.args("m", q.maker.key()));
            String no = q.ok ? Commissions.canPay(level, id, a.payer, a.payerId, p, q.deposit) : q.why;
            r.button("Commission", "order", LifePage.args("m", q.maker.key()), q.ok && no.isEmpty(), no);
            if (q.ok && no.isEmpty() && fixed != null && q.maker.key().equals(fixed.key())) r.primary();
            if (open) page.box("The price from " + q.maker.name(), q.lines(), 4);
            if (open && !q.parts.isEmpty()) {
                List<String> parts = new ArrayList<>();
                for (Quote pq : q.parts) parts.add(Bench.words(pq.item, pq.count) + ": " + pq.maker.words() + ", about " + Commissions.daysWords(pq.days));
                page.box("The parts, each by its trade", parts, 0);
            }
        }
    }

    /** The catalogue: search, the shelves, the tiles, the pages. */
    void browse(ServerLevel level, ServerPlayer p, PlayerLife.Ctx c, LifePage page, @Nullable Commissions.Maker fixed) {
        page.heading("What would you like made?");
        page.field("q", "Search", c.str("q"), 40);
        page.buttons().button("Search", "search", null).primary().button("Clear", "clear", null);
        String cat = c.str("cat").isEmpty() ? (fixed != null ? "TRADE" : "ALL") : c.str("cat");
        LifePage.Grid shelves = page.grid("Shelves");
        shelves.tile(new ItemStack(Items.BOOKSHELF), "Everything", "", cat.equals("ALL"), false, "cat", LifePage.args("cat", "ALL"));
        if (fixed != null) shelves.tile(new ItemStack(Items.ANVIL), "What " + fixed.name() + "'s trade makes", "", cat.equals("TRADE"), false, "cat", LifePage.args("cat", "TRADE"));
        for (Shelf s : Shelf.values()) shelves.tile(new ItemStack(s.icon), s.words, "", cat.equals(s.name()), false, "cat", LifePage.args("cat", s.name()));
        String q = c.str("q").toLowerCase(Locale.ROOT).trim();
        List<Entry> shown = new ArrayList<>();
        for (Entry e : Commissions.catalogue(level)) {
            if (!q.isEmpty() && !e.name().toLowerCase(Locale.ROOT).contains(q) && !e.id().contains(q.replace(' ', '_'))) continue;
            if (q.isEmpty() && cat.equals("TRADE") && fixed != null && e.trade() != fixed.trade()) continue;
            if (q.isEmpty() && !cat.equals("ALL") && !cat.equals("TRADE") && !e.shelf().name().equals(cat)) continue;
            shown.add(e);
        }
        int pages = Math.max(1, (shown.size() + PER_PAGE - 1) / PER_PAGE);
        int pg = Math.max(0, Math.min(pages - 1, c.args.getInt("pg")));
        String label = (q.isEmpty() ? (cat.equals("ALL") ? "Everything" : cat.equals("TRADE") ? "The " + (fixed == null ? "" : fixed.trade().noun) + "'s work"
            : Shelf.valueOf(cat).words) : "Found for \"" + q + "\"") + ": " + shown.size() + " things" + (pages > 1 ? ", page " + (pg + 1) + " of " + pages : "");
        LifePage.Grid g = page.grid(label);
        for (int i = pg * PER_PAGE; i < Math.min(shown.size(), (pg + 1) * PER_PAGE); i++) {
            Entry e = shown.get(i);
            g.tile(new ItemStack(e.item()), e.name() + " - " + e.trade().words + (e.orderable() ? "" : " (not to order: " + e.why() + ")"), "", false, !e.orderable(),
                "pick", LifePage.args("item", e.id()));
        }
        if (shown.isEmpty()) page.text("Nothing by that name that a trade here makes.", 4);
        if (pages > 1) page.buttons().button("< Back", "pg", LifePage.args("pg", pg - 1), pg > 0, "The first page")
            .button("More >", "pg", LifePage.args("pg", pg + 1), pg < pages - 1, "The last page");
        page.row(new ItemStack(Items.BRICKS), "A whole building?", "The town's builders take those: the builder's desk.", "").button("The builder", "go", LifePage.args("to", "build"));
    }

    static Payer payer(PlayerLife.Ctx c) {
        String s = c.str("payer");
        return s.equals("town") ? Payer.TOWN : s.equals("war") ? Payer.WAR : s.startsWith("firm:") ? Payer.FIRM : Payer.PLAYER;
    }

    /** The order as the page has it. */
    static Ask ask(ServerPlayer p, Villages.Village v, PlayerLife.Ctx c, Item it) {
        Ask a = new Ask();
        a.item = it;
        try { a.count = Math.max(1, Math.min(Commissions.MOST, Integer.parseInt(c.str("count").isEmpty() ? "1" : c.str("count")))); } catch (NumberFormatException e) { a.count = 1; }
        a.bring = c.str("bring").equals("1");
        a.rush = c.str("rush").equals("1");
        a.payer = payer(c);
        switch (a.payer) {
            case FIRM -> {
                a.payerId = c.str("payer").substring(5);
                Business b = Businesses.of(v.id(), a.payerId);
                a.payerName = b == null ? "a firm" : b.name;
            }
            case TOWN -> { a.payerId = v.id().toString(); a.payerName = "the council (" + p.getGameProfile().getName() + ")"; }
            case WAR -> { a.payerId = v.id().toString(); a.payerName = "the war council (" + p.getGameProfile().getName() + ")"; }
            default -> { a.payerId = p.getUUID().toString(); a.payerName = p.getGameProfile().getName(); }
        }
        if (a.payer == Payer.TOWN || a.payer == Payer.WAR || a.payer == Payer.FIRM) a.delivery = Delivery.STORES;
        else {
            try { a.delivery = Delivery.valueOf(c.str("deliver").isEmpty() ? "PICKUP" : c.str("deliver")); } catch (IllegalArgumentException e) { a.delivery = Delivery.PICKUP; }
            if (a.delivery == Delivery.CHEST) a.chest = Commissions.chestNear(p.serverLevel(), p.blockPosition(), 6);
            if (a.delivery == Delivery.CHEST && a.chest == null) a.delivery = Delivery.PICKUP;
        }
        if (a.bring) for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!s.isEmpty() && s.getComponentsPatch().isEmpty()) a.carried.merge(s.getItem(), s.getCount(), Integer::sum);
        }
        return a;
    }

    // ------------------------------------------------------------------ your orders

    void mine(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        List<CompoundTag> mine = Commissions.ordersOf(id, p.getUUID());
        page.heading("What you've ordered");
        if (mine.isEmpty()) page.text("Nothing on order. The Order tab has the catalogue.", 4);
        long day = Commissions.dayOf(level, id);
        int shown = 0;
        for (CompoundTag j : mine) {
            String s = j.getString("status");
            boolean done = s.equals("delivered") || s.equals("cancelled") || s.equals("forfeit");
            if (done && shown >= 8) continue;
            shown++;
            Item it = Commissions.item(j.getString("item"));
            String sub = "From " + j.getString("makerName") + ". " + capital(Commissions.stage(level, id, j)) + ". Paid " + j.getInt("paid") + " of " + j.getInt("total") + "c."
                + (s.equals("open") ? " Due day " + (j.getLong("due") + 1) + (day > j.getLong("due") ? " (late)" : "") + "." : "");
            LifePage.Row r = page.row(new ItemStack(it), Bench.words(it, j.getInt("count")), sub, s);
            int n = j.getInt("n");
            switch (s) {
                case "ready" -> {
                    int owed = Commissions.owed(j, day);
                    r.button(owed > 0 ? "Pay " + owed + "c and collect" : "Collect", "pay", LifePage.args("n", n), Market.coinsHeld(p) >= owed, "You carry " + Market.coinsHeld(p) + "c").primary();
                    if (owed > 0) r.button("Leave it", "walk", LifePage.args("n", n));
                }
                case "open", "board" -> {
                    r.button("Cancel", "cancel", LifePage.args("n", n));
                    String mk = j.getString("maker");
                    if (mk.startsWith("folk:")) r.button("Show me", "showmaker", LifePage.args("n", n));
                }
                default -> { }
            }
            if (s.equals("open")) {
                double[] pr = Commissions.progress(id, j);
                if (pr[1] > 0) page.bar("Makings", pr[0] / pr[1], (int) pr[0] + " of " + (int) pr[1]);
                page.bar("At the bench", pr[3] <= 0 ? 0 : pr[2] / pr[3], (int) Math.round(100 * (pr[3] <= 0 ? 0 : pr[2] / pr[3])) + "%");
                for (CompoundTag x : Commissions.family(id, j)) {
                    if (x == j) continue;
                    Item pi = Commissions.item(x.getString("item"));
                    page.row(new ItemStack(pi), "  " + Bench.words(pi, x.getInt("count")), x.getString("makerName") + ": " + Commissions.stage(level, id, x), "");
                }
            }
            if (!done) {
                List<String> h = new ArrayList<>();
                for (Tag t : j.getList("history", Tag.TAG_STRING)) h.add(t.getAsString());
                if (h.size() > 1) page.text(String.join(" / ", h.subList(Math.max(0, h.size() - 3), h.size())), 4);
            }
        }
        List<CompoundTag> taken = Commissions.taken(id, p.getUUID());
        if (!taken.isEmpty()) {
            page.heading("Jobs you've taken");
            for (CompoundTag j : taken) takenRow(level, p, id, j, page);
        }
    }

    void takenRow(ServerLevel level, ServerPlayer p, UUID id, CompoundTag j, LifePage page) {
        Item it = Commissions.item(j.getString("item"));
        int have = BuildOrders.carried(p, it);
        page.row(new ItemStack(it), Bench.words(it, j.getInt("count")) + " for " + j.getString("custName"),
            "Hand it over by day " + (j.getLong("due") + 1) + " for " + Commissions.pays(j) + "c (a twenty-fifth off a day late). You carry " + have + ".", "")
            .button("Hand it over", "handin", LifePage.args("n", j.getInt("n")), have >= j.getInt("count"), "Make it first: you carry " + have + " of " + j.getInt("count")).primary();
    }

    // ------------------------------------------------------------------ the board

    void board(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        page.heading("Orders open to a crafter");
        page.text("The folk's orders, a day on the board before the town's makers take them. Take one, make it with your own makings, "
            + "hand it over here and the customer's money is yours (less the town's fees).", 4);
        List<CompoundTag> open = Commissions.boardJobs(id);
        if (open.isEmpty()) page.text("Nothing on the board just now.", 4);
        for (CompoundTag j : open) {
            Item it = Commissions.item(j.getString("item"));
            page.row(new ItemStack(it), j.getString("custName") + " wants " + Bench.words(it, j.getInt("count")),
                "Pays " + Commissions.pays(j) + "c on hand-over; wanted in " + Math.max(2, j.getLong("due") - j.getLong("placed")) + " days.", Commissions.pays(j) + "c")
                .button("Take it", "take", LifePage.args("n", j.getInt("n")), !Commissions.mine(j, p), "Your own order").primary();
        }
        List<CompoundTag> taken = Commissions.taken(id, p.getUUID());
        page.heading("Yours to make");
        if (taken.isEmpty()) page.text("None taken.", 4);
        for (CompoundTag j : taken) takenRow(level, p, id, j, page);
        int rep = Commissions.reputation(id, "player:" + p.getUUID());
        page.text("Your name as a maker here: " + Commissions.stars(rep) + " (" + rep + ").", 4);
    }

    // ------------------------------------------------------------------ the town

    void town(ServerLevel level, ServerPlayer p, Villages.Village v, PlayerLife.Ctx c, LifePage page) {
        UUID id = v.id();
        if (PlayerLeader.leads(id, p.getUUID())) {
            page.row(new ItemStack(Items.LANTERN), "A public commission", "Lanterns for the streets, benches for the square, a statue's stone: ordered for the town, "
                + "the full price out of the treasury, into its stores.", "").button("Order for the town", "fortown", null).primary();
        }
        page.heading("The makers");
        for (Commissions.Trade t : Commissions.Trade.values()) {
            for (Commissions.Maker m : Commissions.makers(level, id, t)) {
                if (m.kind().equals("town")) continue;
                int rep = Commissions.reputation(id, m.key());
                double ahead = Commissions.ahead(id, m.key(), 0);
                LifePage.Row r = page.row(m.firm() != null ? new ItemStack(Items.BARREL) : new ItemStack(Items.ANVIL), m.words(),
                    capital(Craftsmanship.grade(m.skill()).words) + ". " + (ahead > 0 ? String.format(Locale.ROOT, "%.0f hours of orders ahead.", ahead) : "Free now.")
                        + " Name " + Commissions.stars(rep) + ".", "");
                if (m.folk() != null) r.face(m.folk());
                r.button("Order from", "fix", LifePage.args("m", m.key()));
            }
        }
        page.heading("Every order going");
        int n = 0;
        for (CompoundTag j : Commissions.jobs(id)) {
            String s = j.getString("status");
            if (j.getInt("parent") != 0 || !(s.equals("open") || s.equals("ready") || s.equals("board"))) continue;
            Item it = Commissions.item(j.getString("item"));
            page.row(new ItemStack(it), Bench.words(it, j.getInt("count")) + " for " + j.getString("custName"),
                j.getString("makerName") + ": " + Commissions.stage(level, id, j) + (j.getInt("priority") >= 2 ? " (war)" : j.getInt("priority") == 1 ? " (rush)" : ""), j.getInt("total") + "c");
            if (++n >= 24) break;
        }
        if (n == 0) page.text("Nobody has anything on order.", 4);
    }

    // ------------------------------------------------------------------ war

    void war(ServerLevel level, ServerPlayer p, Villages.Village v, PlayerLife.Ctx c, LifePage page) {
        UUID id = v.id();
        boolean leads = PlayerLeader.leads(id, p.getUUID());
        List<UUID> enemies = Wars.enemies(id);
        page.heading(enemies.isEmpty() ? "At peace" : "At war with " + Villages.name(enemies.get(0)) + (enemies.size() > 1 ? " and " + (enemies.size() - 1) + " more" : ""));
        page.text("War orders are paid out of the treasury (the war chest: " + Businesses.treasuryPence(id) / 100 + "c) at the full price, and go to the stores for the army. "
            + (leads ? "Pick what the army needs; a rush goes at double hours for half the labour again." : "Only the town's leader orders for the war; you can see what's on order."), 4);
        boolean first = Commissions.warFirst(id);
        page.row(new ItemStack(Items.WHITE_BANNER), "The decree: war orders first", first ? "In force: every maker puts the war's orders before the rest." : "Lifted: war orders wait their turn.", first ? "in force" : "lifted")
            .button(first ? "Lift it" : "Decree it", "decree", LifePage.args("on", !first), leads, "Only the leader decrees");
        LifePage.Grid g = page.grid("What the army can have made (click to price it)");
        for (String[] w : WAR) {
            Item it = Commissions.item(w[0]);
            if (it == Items.AIR) continue;
            Entry e = Commissions.entry(level, it);
            boolean ok = e != null && e.orderable();
            g.tile(new ItemStack(it), new ItemStack(it).getHoverName().getString() + " x" + w[1] + (ok ? "" : " (not to be had)") + (Commissions.onOrder(id, it) > 0 ? " - " + Commissions.onOrder(id, it) + " on order" : ""),
                w[1].equals("1") ? "" : w[1], false, !ok || !leads, leads && ok ? "warpick" : null, LifePage.args("item", w[0], "count", w[1]));
        }
        page.heading("On order for the war");
        int n = 0;
        for (CompoundTag j : Commissions.jobs(id)) {
            if (j.getInt("parent") != 0 || !j.getString("payer").equals(Payer.WAR.name())) continue;
            String s = j.getString("status");
            if (!(s.equals("open") || s.equals("ready"))) continue;
            Item it = Commissions.item(j.getString("item"));
            page.row(new ItemStack(it), Bench.words(it, j.getInt("count")), j.getString("makerName") + ": " + Commissions.stage(level, id, j), j.getInt("total") + "c");
            double[] pr = Commissions.progress(id, j);
            page.bar("Done", pr[3] <= 0 ? 0 : pr[2] / pr[3], (int) Math.round(100 * (pr[3] <= 0 ? 0 : pr[2] / pr[3])) + "%");
            for (CompoundTag x : Commissions.family(id, j)) {
                if (x == j) continue;
                Item pi = Commissions.item(x.getString("item"));
                page.row(new ItemStack(pi), "  " + Bench.words(pi, x.getInt("count")), x.getString("makerName") + ": " + Commissions.stage(level, id, x), "");
            }
            n++;
        }
        if (n == 0) page.text("Nothing on order for the war.", 4);
    }

    // ------------------------------------------------------------------ the buttons

    @Override
    public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
        String common = PropertyBook.common(p, c, action, args, this);
        if (common != null) return common;
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        if (v == null) return "!No town near.";
        UUID id = v.id();
        CompoundTag f = args.getCompound("f");
        for (String k : new String[]{ "count", "bring", "deliver", "rush", "payer", "q" }) if (f.contains(k)) c.args.putString(k, f.getString(k));
        switch (action) {
            case "cat" -> { c.args.putString("cat", args.getString("cat")); c.args.putInt("pg", 0); c.args.putString("q", ""); return ""; }
            case "search" -> { c.args.putInt("pg", 0); return ""; }
            case "clear" -> { c.args.putString("q", ""); c.args.putInt("pg", 0); return ""; }
            case "pg" -> { c.args.putInt("pg", Math.max(0, args.getInt("pg"))); return ""; }
            case "pick" -> { c.args.putString("item", args.getString("item")); c.args.putBoolean("quotes", false); c.args.remove("detail"); return ""; }
            case "back" -> { c.args.remove("item"); c.args.putBoolean("quotes", false); return ""; }
            case "unfix" -> { c.args.remove("mfix"); return ""; }
            case "fix" -> { c.args.putString("mfix", args.getString("m")); c.tab = "order"; c.args.putString("cat", "TRADE"); return ""; }
            case "quote" -> { c.args.putBoolean("quotes", true); return ""; }
            case "detail" -> {
                String m = args.getString("m");
                c.args.putString("detail", c.str("detail").equals(m) ? "" : m);
                return "";
            }
            case "fortown" -> {
                if (!PlayerLeader.leads(id, p.getUUID())) return "!Only the town's leader orders for the town.";
                c.args.putString("payer", "town");
                c.tab = "order";
                return "Ordering for the town: the treasury pays.";
            }
            case "warpick" -> {
                if (!PlayerLeader.leads(id, p.getUUID())) return "!Only the town's leader orders for the war.";
                c.args.putString("payer", "war");
                c.args.putString("item", args.getString("item"));
                c.args.putString("count", args.getString("count"));
                c.args.putBoolean("quotes", true);
                c.tab = "order";
                return "";
            }
            case "decree" -> {
                if (!PlayerLeader.leads(id, p.getUUID())) return "!Only the leader decrees.";
                Commissions.decree(id, args.getBoolean("on"));
                Villages.tell(id, Commissions.today(level), p.getGameProfile().getName() + (args.getBoolean("on") ? " decreed that the war's orders come before all others"
                    : " lifted the decree: the war's orders take their turn"));
                return args.getBoolean("on") ? "Decreed: war orders first." : "The decree is lifted.";
            }
            case "order" -> {
                Item it = Commissions.item(c.str("item"));
                if (it == Items.AIR) return "!Choose a thing first.";
                Ask a = ask(p, v, c, it);
                if ((a.payer == Payer.TOWN || a.payer == Payer.WAR) && !PlayerLeader.leads(id, p.getUUID())) return "!Only the leader spends the treasury.";
                Entry e = Commissions.entry(level, it);
                if (e == null) return "!Nobody makes that.";
                Commissions.Maker m = Commissions.maker(level, id, args.getString("m"), e.trade());
                if (m == null) return "!That maker isn't taking orders now.";
                Quote q = Commissions.quote(level, id, a, m);
                if (!args.getBoolean("sure")) {
                    return TownHall.ask(c, "order", args, "Commission " + Bench.words(it, q.count) + " from " + (m.kind().equals("town") ? "the town's crafters" : m.name())
                        + " for " + q.total + "c? " + q.deposit + "c down now" + (a.payer == Payer.PLAYER ? " from you" : " from " + a.payerName) + ", " + q.balance
                        + "c on delivery. About " + Commissions.daysWords(q.days) + ".", "Yes, commission it");
                }
                Commissions.Result r = Commissions.place(level, q, p);
                if (!r.ok()) return "!" + r.message();
                c.args.remove("item");
                c.args.putBoolean("quotes", false);
                c.tab = "mine";
                return r.message();
            }
            case "pay" -> { return Commissions.payAndCollect(level, p, id, args.getInt("n")); }
            case "walk" -> {
                if (!args.getBoolean("sure")) return TownHall.ask(c, "walk", args, "Leave it with its maker? You lose your deposit, and the maker sells it on.", "Leave it");
                return Commissions.walkAway(level, p, id, args.getInt("n"));
            }
            case "cancel" -> {
                CompoundTag j = Commissions.job(id, args.getInt("n"));
                if (j == null) return "!No such commission.";
                if (!args.getBoolean("sure")) {
                    long[] t = Commissions.cancelTerms(id, j);
                    return TownHall.ask(c, "cancel", args, "Cancel it? " + j.getString("makerName") + " keeps " + Businesses.pence(t[1]) + " for the hours worked; about "
                        + t[0] + "c comes back, with the makings got so far.", "Cancel the order");
                }
                return Commissions.cancel(level, id, args.getInt("n"), p);
            }
            case "showmaker" -> {
                CompoundTag j = Commissions.job(id, args.getInt("n"));
                if (j == null) return "!No such commission.";
                String mk = j.getString("maker");
                VillageFolkEntity mf = mk.startsWith("folk:") ? Commissions.findFolk(id, mk.substring(5)) : null;
                return TownHall.showMe(p, mf == null ? null : mf.blockPosition(), j.getString("makerName"));
            }
            case "take" -> { return Commissions.takeJob(level, p, id, args.getInt("n")); }
            case "handin" -> { return Commissions.handIn(level, p, id, args.getInt("n")); }
            case "go" -> {
                String to = args.getString("to");
                int hash = to.indexOf('#');
                PlayerLife.open(p, hash < 0 ? to : to.substring(0, hash), hash < 0 ? null : LifePage.args("tab", to.substring(hash + 1)));
                return "#open:";
            }
            default -> { return null; }
        }
    }

    static String capital(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Open the desk for a player: from a maker (its key), or on a tab. */
    public static void open(ServerPlayer p, @Nullable String makerKey, @Nullable String tab) {
        CompoundTag a = new CompoundTag();
        if (makerKey != null) { a.putString("mfix", makerKey); a.putString("cat", "TRADE"); }
        a.putString("tab", tab == null ? "order" : tab);
        PlayerLife.open(p, "commission", a);
    }

    /** The talk menu's "I'd like something made": the desk, this folk the maker asked for if it works a trade. */
    @Nullable
    static String heard(VillageFolkEntity f, ServerPlayer p, String t) {
        if (!(t.contains("something made") || t.contains("commission something") || t.contains("made to order"))) return null;
        String key = null;
        for (Commissions.Trade tr : Commissions.Trade.values()) if (tr != Commissions.Trade.GENERAL && tr.is(f.stationTask())) key = "folk:" + f.getUUID();
        open(p, key, "order");
        if (key == null) return Lines.pick(f.getRandom(), Lines.NOT_ME);
        return Lines.pick(f.getRandom(), Lines.ME);
    }

    static final class Lines {
        static final String[] ME = {
            "Made to order? That's my trade. What is it you're after?",
            "I'll quote you fair. The others will quote too, if you like comparing.",
            "Tell me what and how many, and I'll tell you what and how long.",
            "Something made? Sit down. Here's what I can do.",
            "Good. I've a gap on the bench, or I will have.",
            "Orders taken. Haggling not encouraged.",
        };
        static final String[] NOT_ME = {
            "Not my trade, but here's who makes what in this town.",
            "I don't make things, I just live near people who do. Have a look.",
            "You want a maker. Here's the list of them.",
            "I'd only make a mess of it. These are the people to ask.",
            "Ask the trade, not me. They all quote, here.",
            "Here, the town's makers. Pick one who looks honest.",
        };

        static String pick(net.minecraft.util.RandomSource r, String[] lines) {
            return lines[r.nextInt(lines.length)];
        }
    }
}
