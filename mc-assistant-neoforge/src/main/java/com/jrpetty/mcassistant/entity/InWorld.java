package com.jrpetty.mcassistant.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * [player15] Everything a player can do, and where to do it without typing a command (a server may ban them): every one
 * of the mod's player commands has its way in the world here (a block, a screen's button, a folk's talk option, a key),
 * and a button that goes there or does it. The few with no screen of their own are done from this page itself, on the
 * server, never sent as a command or as chat. {@link #ROUTES} is the table; a game test checks that every player command
 * the mod registers is in it, so a new one cannot be left without a way in.
 */
public final class InWorld implements PlayerLife.Page {

    /** A command's way in: its first words, the tab it is listed on, how it is done in the world, and the button. */
    public record Route(String command, String tab, String how, String action) {}

    static Route r(String command, String tab, String how, String action) {
        return new Route(command, tab, how, action);
    }

    /** Operators' and the world's own tools: not a player's. */
    public static final List<String> OPERATOR = List.of("admin", "spawnat", "level", "tidy", "speed", "version", "money",
        "anim", "outdoor");   // the animators' own tool (AnimCommands: playing, marking and staging the folk's moves)

    public static final List<Route> ROUTES = List.of(
        // ---------------------------------------------------------------- work and money
        r("earnings", "work", "The Earnings page (the city books, the U page)", "page:Earnings"),
        r("earnings shift", "work", "Take a shift: the jobs board, the Earnings page, a counter's Work tab, or the boss in talk", "life:jobs"),
        r("earnings quit", "work", "Quit a shift or a standing job: the jobs board, or the shift HUD's card", "life:jobs"),
        r("earnings wanted", "work", "The town's Wanted orders: the store's Sell tab (Deliver), the town board", "page:Earnings"),
        r("jobs", "work", "The Jobs page of the city books; apply for an opening on the jobs board", "life:jobs"),
        r("labour", "work", "The labour market: the Jobs page of the city books", "page:Jobs"),
        r("labour post", "business", "Post an opening for your firm: Your businesses, its Hands tab", "life:firm"),
        r("labour hire", "business", "Take the best who applied: Your businesses, its Hands tab", "life:firm"),
        r("labour minwage", "civic", "The minimum wage (a leader's): the Town Hall's Office tab", "life:hall#office"),   // [wpa]
        r("wages", "work", "Wages: the Jobs page of the city books, and each folk's card", "page:Jobs"),
        r("interviews", "civic", "Interviews for the town's posts: the Interviews page of the city books (choose, recommend)", "page:Interviews"),
        // [citizen2] Choosing, recommending and a seat on the panel: the interview's own page, with a button for each.
        r("interviews choose", "civic", "Choose the candidate (the leader's, or a guest's): the interview's page, a button each", "cmd:village interviews page"),
        r("interviews recommend", "civic", "Put in a good word for a candidate: the interview's page (Recommend)", "cmd:village interviews page"),
        r("interviews panel", "civic", "A seat on the interview panel: the interview's page (Sit on the panel)", "cmd:village interviews page"),
        r("bank", "money", "The bank's counter (right-click it, or the banker's Bank talk option): deposit, withdraw, mortgage, repay", ""),
        r("capital", "money", "Savings, loans and bonds at the bank's counter; land titles and shares on this page's Capital tab", "tab:capital"),
        // [wpa] Before a bank opens, the Town Hall keeps the savings club, its loans and the town's bonds (its Money tab).
        r("capital deposit", "money", "Save: the bank's counter, or the Town Hall's Money tab before there's a bank", "life:hall#money"),
        r("capital withdraw", "money", "Withdraw savings: the bank's counter, or the Town Hall's Money tab", "life:hall#money"),
        r("capital borrow", "money", "Borrow against your holdings: the Town Hall's Money tab (or the bank)", "life:hall#money"),
        r("capital repay", "money", "Repay a loan: the Town Hall's Money tab (or the bank)", "life:hall#money"),
        r("capital bonds", "money", "The town's bonds, bought and collected: the Town Hall's Money tab", "life:hall#money"),
        r("donate", "money", "Give to the town's treasury: this page (choose how much)", "tab:money"),
        r("accounts", "money", "The town's accounts: the Money page of the city books", "page:Money"),
        r("quests", "work", "Quests: the quest journal (its item), and any folk's Quests talk option", "talk:What's on the quest board?"),
        // ---------------------------------------------------------------- shops and business
        r("stall", "business", "Your stall: right-click a stall to let (or a folk's \"Could I rent a stall?\"); its screen from its barrel or sign", "talk:Could I rent a stall on the square?"),
        r("shop", "business", "Your own shop: its counter or sign; the town's shop: its counter", "life:shop"),
        r("business", "business", "The town's businesses: the Businesses page of the city books; a business's books from its owner in talk", "page:Businesses"),
        r("business invest", "business", "Invest in your firm: Your businesses, its Money tab (or the books' Invest button)", "life:firm"),
        r("business draw", "business", "Take your drawings: Your businesses, its Money tab", "life:firm"),
        r("business order", "business", "Order stock: Your businesses, its Stock tab", "life:firm"),
        r("business buy", "business", "Buy a business: make an offer (its Business Core, or Make an offer on the Businesses page); its owners answer", "page:Businesses"),
        r("firms", "business", "Start a business: the bank, the village board's button, any folk's \"I'd like to start a business\"", "life:start"),
        r("firms charter", "business", "Start a business: three clicks (a kind, premises, confirm)", "life:start"),
        r("firms hire", "business", "Take on a hand: Your businesses, its Hands tab", "life:firm"),
        r("firms markup", "business", "Set its prices: Your businesses, its Prices tab", "life:firm"),
        r("auction", "business", "The auction house's counter: bid, put a lot up, its books", "page:Auction"),
        r("auction bid", "business", "Bid: the auction house's counter (Show me), or the treasury's market-day auction on the trade desk", "desk:auction"),   // [citizen2]
        r("auction put", "business", "Put a lot up: hold it at the auction house's counter (Show me)", "desk:auction"),
        r("market", "business", "The market: the Market page of the city books", "page:Market"),
        r("prices", "business", "Prices: the Prices page of the city books", "page:Prices"),
        r("trade", "business", "Trade with the town and between towns: the trade desk (contracts, bulk orders, routes, prices)", "life:trade"),   // [citizen2]
        r("trade books", "business", "Trade between towns: the Trade page of the city books", "page:Trade"),
        r("trades", "business", "Learn a trade from a master: a folk's \"Will you take me as your apprentice?\"", "talk:Will you take me as your apprentice?"),
        r("workshop", "business", "The shop's workshop: the Shops page; order a thing at the town shop's counter (Order)", "page:Shops"),
        r("workshop order", "business", "Order a thing made: the town shop's counter, its Order tab (Show me)", "desk:shop"),   // [citizen2]
        r("stock", "business", "The town's stock: the Stock page of the city books", "page:Stock"),
        r("stores", "business", "The stores: the Stores page of the city books", "page:Stores"),
        r("emerald", "business", "The emerald trader: talk to it (its trade option)", "page:Trading Post"),
        r("harbour", "business", "The harbour: its tiers, its ships, passages, shares and the yard (the Harbour page)", "life:harbour"),
        r("ships", "business", "Ships: book a passage, buy a share, commission your own (the Harbour page's tabs)", "life:harbour#passage"),
        r("fleet", "business", "The fishing fleet: the Harbour page", "page:Harbour"),
        r("hospitality", "business", "The inn, the tavern, the dining rooms: their counters", "page:Shops"),
        r("dining", "business", "The restaurant: its counter (the order screen)", "page:Shops"),
        r("larder", "business", "The town's larder: the Production page", "page:Production"),
        r("items", "business", "The town's work items: the Production page", "page:Production"),
        // ---------------------------------------------------------------- town and civic
        r("civic", "civic", "Standing for leader: a folk's \"I'd like to stand for election\" (the hustings page and its buttons)", "talk:I'd like to stand for election"),
        r("leader", "civic", "Leading the town: the Leader's page and its buttons (the Leader page of the city books)", "page:Leader"),
        r("referendum", "civic", "A question put to the town: vote aye or nay on the Town Hall's Duties tab, or a folk's Town, Hall, Vote aye", "life:hall#duties"),   // [wpa]
        r("leader referendum", "civic", "Put a question to the town (the leader's): the Town Hall's Office tab", "life:hall#office"),
        r("leader envoy", "civic", "An envoy's answer (the leader's): the Town Hall's Office tab, or Your life in town", "life:hall#office"),
        r("leader plan", "civic", "The town's plan (the leader's): the Town Hall's Office tab, or the leader's page", "life:hall#office"),
        r("leader tithe", "civic", "The tithe (the leader's): the Town Hall's Office tab, or the leader's page", "life:hall#office"),
        r("leader wages", "civic", "The wages (the leader's): the Town Hall's Office tab, or the leader's page", "life:hall#office"),
        r("leader build", "civic", "The next building (the leader's): the leader's page from the Town Hall's Office tab", "life:hall#office"),
        r("war join", "civic", "Join the town's army in the field: the Town Hall's Duties tab (Join the army)", "life:hall#duties"),
        r("identity law", "civic", "Set a law (the leader's): the Town Hall's Office tab", "life:hall#office"),
        r("knight retinue", "civic", "A knight's retinue (call, stand down, hire, release): the Town Hall's Office tab", "life:hall#office"),
        r("knight manor", "civic", "A knight's manor: the Town Hall's Office tab", "life:hall#office"),
        r("knight", "civic", "A knight's service, vote, manor and retinue: the Knights page of the city books (its buttons) and talk", "page:Knights"),
        r("taxes", "civic", "Taxes: the Taxes page; pay at any folk's \"I'll pay my taxes\"", "page:Taxes"),
        // [citizen2] Your say: urging the taxes, the leader's levers, inventions, the wonder, a knight's style and vote, borders told.
        r("taxes urge", "civic", "Tell the town the taxes should be lower or higher: Your say (Taxes)", "life:say#taxes"),
        r("taxes set", "civic", "Set the tax levers (the leader's): Your say (Taxes)", "life:say#taxes"),
        r("inventions suggest", "civic", "Suggest an invention to the scholars: Your say (Learning)", "life:say#learning"),
        r("inventions pick", "civic", "Pick the scholars' next invention (the leader's): Your say (Learning)", "life:say#learning"),
        r("inventions sponsor", "civic", "Sponsor the scholars: Your say (Learning), or coin at the academy's lectern", "life:say#learning"),
        r("inventions give", "civic", "Give the scholars a book: Your say (Learning), or the book at the academy's lectern", "life:say#learning"),
        r("wonder give", "civic", "Give to the town's wonder: Your say (The wonder)", "life:say#wonder"),
        r("knight style", "civic", "A knight's style, Sir, Dame or Knight: Your say (A knight's)", "life:say#knight"),
        r("knight vote", "civic", "A knight's vote on the taxes: Your say (A knight's)", "life:say#knight"),
        r("borders notices", "civic", "How a border crossed is told: Your say (Borders)", "life:say#borders"),
        r("perks study", "civic", "Set the town's study (the leader's): the Leader's page, from the Town Hall's Office tab", "life:hall#office"),
        r("perks skill", "civic", "Take a leader's skill: the Leader's page, from the Town Hall's Office tab", "life:hall#office"),
        r("taxes pay", "civic", "Pay your taxes: the Town Hall's Money tab, or any folk's talk option", "life:hall#money"),   // [wpa]
        r("identity", "civic", "The town's identity and laws: the Identity page", "page:Identity"),
        r("inventions", "civic", "Research and inventions: the Inventions page (give, pick, sponsor, suggest)", "page:Inventions"),
        r("research", "civic", "Research: the Research page", "page:Research"),
        r("offices", "civic", "The town's offices: the Civic page", "page:Civic"),
        r("borders", "civic", "Borders and disputes: the Lands page and the war room's map table", "page:Lands"),
        r("war", "civic", "War: the War page, the war room's map table, and the Captain in talk", "page:War"),
        r("afterwar", "civic", "After a war: the War page", "page:War"),
        r("arms", "civic", "The town's arms: the village board (its banner)", "page:Identity"),
        r("watch", "civic", "The watch: the Watch page", "page:Watch"),
        r("police", "civic", "The police: the Watch page", "page:Watch"),
        r("crime", "civic", "Crime and cases: the Cases page", "page:Cases"),
        r("newcomers", "civic", "Newcomers: the People page", "page:People"),
        r("migration", "civic", "Migration: the People page", "page:People"),
        r("relations", "civic", "Other towns: the Trade page", "page:Trade"),
        r("districts", "civic", "Districts: the Town page", "page:Town"),
        r("wonder", "civic", "Wonders: the Culture page", "page:Culture"),
        // ---------------------------------------------------------------- home and belonging
        r("house", "home", "Your home: the Home page (your houses, tenants, renting, buying); the Mortgages page", "life:home"),   // [wpc]
        r("house market", "home", "The housing market: houses to rent and buy on the Home page (the Homes page of the city books reads it)", "life:home"),   // [citizen2]
        r("land", "home", "Buy land in the plan's own sizes: the Land page (Your life in town, Land)", "life:land"),   // [wpc]
        r("builder", "home", "Have a house or premises built: the builder (a lot on the map, the building shown standing)", "life:build"),
        r("mortgage", "money", "A mortgage: deposit, rate, term: the Mortgages page (or the bank's desk)", "life:mortgage"),
        r("insurance", "money", "Insure a house or what is in it: the Insurance page (or the bank's desk, its Insurance section)", "life:insurance"),   // [wpc-risk]
        r("premises", "business", "Premises to let or buy, stalls and market pitches: the Premises page", "life:premises"),
        r("debts", "money", "Your debts, credit score, plans and bankruptcy: the Debts page", "life:debts"),
        r("will", "home", "Your will: the Will page (the Town Hall's Money tab, or Your life in town)", "life:will"),
        r("rent a home", "home", "Rent a house or flat: the Home page's Rent a home tab", "life:home"),
        r("flats", "home", "Flats: the Homes page", "page:Homes"),
        r("favourite", "home", "Favourite folk: the star on a folk's profile, the favourites key, the city books' star button", ""),
        r("emote", "home", "Emotes: the emote wheel key", ""),
        r("individual", "home", "A folk's card and profile: click it in the Folk page, or its profile in talk", "page:Folk"),
        r("knacks", "home", "Knacks and skills: the Perks page", "page:Perks"),
        r("perks", "home", "Perks, quirks and wonders: the Perks page", "page:Perks"),
        r("standing", "home", "Your standing: Your life in town", "life:life"),
        r("theatre", "home", "The theatre: its playbill; a ticket from this page", "cmd:village theatre ticket"),
        r("fair", "home", "The fair: enter from this page", "cmd:village fair enter"),
        r("busk", "home", "Busking on the square: from this page", "cmd:village busk"),
        r("sport", "home", "Sport: the Culture page", "page:Culture"),
        r("pets", "home", "Pets: the Society page", "page:Society"),
        r("fashion", "home", "Fashion: the Fashion page", "page:Fashion"),
        r("birthdays", "home", "Birthdays: the News page", "page:News"),
        r("fireworks", "home", "Fireworks: any folk's \"When are the next fireworks?\"", "talk:When are the next fireworks?"),
        r("bell", "home", "The town bell: the News page", "page:News"),
        r("season", "home", "The season: the Overview", "page:Overview"),
        r("news", "home", "The morning news in chat: on or off, from this page", "cmd:village news on"),
        r("culture", "home", "Culture: the Culture page", "page:Culture"),
        r("library", "home", "The library: the Library page", "page:Library"),
        r("museum", "home", "The museum: the Museum page", "page:Museum"),
        r("school", "home", "The school: the School page", "page:School"),
        r("families", "home", "The town's family trees: the Families page", "page:Families"),                   // [featfolk]
        r("courting", "home", "Courting a folk: talk to it, About, Home, \"Walk out with me?\"", "talk:Will you walk out with me?"),
        r("apprentices", "home", "Masters, journeymen and apprentices: the Apprentices page", "page:Apprentices"),
        r("respect", "civic", "Your respect in the town, from those who saw you: the Respect page", "page:Respect"),
        r("crimes", "civic", "The crime board: every open case, its clues, suspects and notes (or a Crime Board block)", "life:crimes"),   // [detective]
        r("care", "home", "The town's care: the Society page", "page:Society"),
        r("lifespans", "home", "Lifespans: the People page", "page:People"),
        // ---------------------------------------------------------------- the town's books
        r("stats", "info", "The town's books: the village board (right-click it)", "page:Overview"),
        r("status", "info", "How the town stands: the Overview", "page:Overview"),
        r("list", "info", "The towns about: the Trade page", "page:Trade"),
        r("people", "info", "Its people: the People page", "page:People"),
        r("folk", "info", "Its folk: the Folk page", "page:Folk"),
        r("chronicle", "info", "The chronicle: the News page, or any folk's Chronicle option", "page:News"),
        r("ledger", "info", "The ledger: the Records page", "page:Records"),
        r("top", "info", "The leading towns: the Records page", "page:Records"),
        r("economy", "info", "The economy: the Economy page", "page:Economy"),
        r("crafts", "info", "The crafts: the Production page", "page:Production"),
        r("decor", "info", "The town's look: the Buildings page", "page:Buildings"),
        r("townlook", "info", "The town's look: the Buildings page", "page:Buildings"),
        r("theme", "info", "The town's theme: the Buildings page", "page:Buildings"),
        r("wall", "info", "The town's wall, its danger and the night watch: the Defences page (Town)", "page:Defences"),   // [featbuild]
        r("roads", "info", "Roads: the Roads page", "page:Roads"),
        r("highways", "info", "Highways: the Roads page", "page:Roads"),
        r("paths", "info", "Paths: the Roads page", "page:Roads"),
        r("ways", "info", "The ways of the town: any folk's \"What's this town like?\"", "talk:What's this town like?"),
        r("transport", "info", "Transport: the Transport page", "page:Transport"),
        r("wagon", "info", "The wagons: the Transport page", "page:Transport"),
        r("horses", "info", "The stable: the Transport page", "page:Transport"),
        r("maps", "info", "Maps: the Maps page", "page:Maps"),
        r("caves", "info", "The caves: the Caves page", "page:Caves"),
        r("nether", "info", "The Nether: the Nether page", "page:Nether"),
        r("mine", "info", "The mine: the Production page", "page:Production"),
        r("monsters", "info", "Monsters: the Watch page", "page:Watch"),
        r("disasters", "info", "Disasters: the News page", "page:News"),
        r("golems", "info", "Golems: the Watch page", "page:Watch"),
        r("fletcher", "info", "The fletcher: the Production page", "page:Production"),
        r("diver", "info", "The diver: the Harbour page", "page:Harbour"),
        r("redstone", "info", "The redstone works: the Production page", "page:Production"),
        r("region", "info", "The region round the town (its neighbours, roads and trade): the Region page of the city books", "page:Region"),   // [join21]
        r("regalia", "civic", "Who wears the town's regalia: the ruler crowned and robed in the street, its house and its council; the Leader's page names them", "page:Leader"),   // [join21]
        r("sweeper", "info", "The sweeper: the Town page", "page:Town"),
        r("founding", "info", "Founding a town: the village board (its founding screen)", ""),
        r("spawn", "info", "A town of folk: set a Village Folk spawner, or found one at a village board", ""));

    /**
     * [citizen2] The city books' pages that carry buttons of their own (not read-only): the Businesses page (each firm's
     * books, and from them Make an offer), the Earnings page (Take, Every day, Accept, Marker) and the Knights page (its
     * buttons). An action may route to one of these; to any other "page:" it may not (PlayerLifeGameTests.pl10).
     */
    public static final java.util.Set<String> INTERACTIVE_BOOKS = java.util.Set.of("Businesses", "Earnings", "Knights");

    /**
     * [citizen2] The words that only look (a book, a page, a list, a map): a path that ends in one may route to a read-only
     * page. Any other path under a "page:" route is an action, and must have a button (pl10).
     */
    public static final java.util.Set<String> VIEW_WORDS = java.util.Set.of("books", "book", "page", "map", "show", "list", "card", "profile",
        "tree", "close", "views", "text", "data", "here", "disputes", "kit", "board", "intel", "stragglers", "ious", "blueprints", "fields",
        "leisure", "work", "kitchen", "folk", "wonders", "leader", "quirks", "footing", "battle", "wanted");

    /** [citizen2] Is this path an action whose way in is a read-only book (no button anywhere)? */
    public static boolean readOnlyAction(String path, @Nullable Route r) {
        if (r == null || !r.action().startsWith("page:")) return false;
        String l = path.startsWith("/") ? path.substring(1) : path;
        if (l.startsWith("village ")) l = l.substring(8);
        String[] w = l.trim().split(" ");
        if (w.length < 2) return false;                                     // a bare subcommand: how it stands
        if (VIEW_WORDS.contains(w[w.length - 1])) return false;
        return !INTERACTIVE_BOOKS.contains(r.action().substring(5));
    }

    /** The route for a command line ("village stall rent"): the longest key it starts with. */
    @Nullable
    public static Route route(String line) {
        String l = line.startsWith("/") ? line.substring(1) : line;
        if (l.startsWith("village ")) l = l.substring(8);
        Route best = null;
        for (Route x : ROUTES) {
            if ((l.equals(x.command()) || l.startsWith(x.command() + " ")) && (best == null || x.command().length() > best.command().length())) best = x;
        }
        return best;
    }

    public static boolean operator(String line) {
        String l = line.startsWith("/") ? line.substring(1) : line;
        if (l.startsWith("village ")) l = l.substring(8);
        for (String o : OPERATOR) if (l.equals(o) || l.startsWith(o + " ")) return true;
        return l.startsWith("assistant") || l.startsWith("emotecape");
    }

    static final String[][] TABS = { { "work", "Work" }, { "money", "Money" }, { "capital", "Capital" }, { "business", "Shops" },
        { "civic", "Civic" }, { "home", "Home" }, { "info", "Books" } };

    @Override
    public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
        ServerLevel level = p.serverLevel();
        if (c.tab.isEmpty()) c.tab = "work";
        LifePage page = new LifePage("all", "Everything you can do", "Every way in, no commands needed", p.registryAccess());
        for (String[] t : TABS) page.tab(t[0], t[1], c.tab.equals(t[0]));
        Villages.Village v = PlayerLife.here(p);
        if (c.tab.equals("capital")) { capital(level, p, v, page); return page; }
        if (c.tab.equals("money") && v != null) {
            page.heading("Give to the town");
            page.choice("coins", "Give", new String[]{ "1", "5", "10", "20", "50" }, new String[]{ "1 coin", "5 coins", "10 coins", "20 coins", "50 coins" }, "5");
            page.buttons().button("Give it to the treasury", "donate", null);
        }
        page.heading(label(c.tab));
        for (Route x : ROUTES) {
            if (!x.tab().equals(c.tab)) continue;
            String a = x.action();
            LifePage.Row row = page.row(null, x.how(), "", "");
            if (a.isEmpty()) continue;
            String b = a.startsWith("page:") ? "Open the page" : a.startsWith("life:") ? "Open" : a.startsWith("talk:") ? "Ask the nearest folk"
                : a.startsWith("tab:") ? "Go there" : a.startsWith("desk:") ? "Show me" : "Do it";
            row.button(b, "go", LifePage.args("a", a));
        }
        return page;
    }

    static String label(String tab) {
        for (String[] t : TABS) if (t[0].equals(tab)) return t[1];
        return tab;
    }

    /** Land titles to buy, shares to buy and sell: all by buttons. */
    private void capital(ServerLevel level, ServerPlayer p, @Nullable Villages.Village v, LifePage page) {
        if (v == null) { page.text("No town near.", 4); return; }
        page.heading("Savings, loans and bonds");
        page.text(FolkCredit.playerLine(p, v.id()), 4);
        page.text("Save, borrow, repay and buy bonds at the bank's counter.", 4);
        page.heading("Land titles");
        page.text(LandTitles.playerLine(p, v.id()), 4);
        List<String> plots = LandTitles.playerList(v.id());
        for (int i = 0; i < Math.min(12, plots.size()); i++) {
            String line = plots.get(i);
            int n = number(line, i + 1);
            page.row(new ItemStack(Items.FILLED_MAP), line, "", "").button("Buy it", "land", LifePage.args("n", n));
        }
        page.buttons().button("Collect what my land has earned", "landcollect", null);
        page.heading("Shares on the bourse");
        page.text(Bourse.line(level, v.id()), 4);
        List<String> ids = new ArrayList<>(), names = new ArrayList<>();
        for (Business b : Enterprise.open(v.id())) { ids.add(b.id); names.add(b.name); }
        if (ids.isEmpty()) { page.text("No firm is on the bourse yet.", 4); return; }
        page.choice("firm", "Of", ids.toArray(new String[0]), names.toArray(new String[0]), ids.get(0));
        page.choice("n", "How many", new String[]{ "1", "5", "10", "25" }, new String[]{ "1 share", "5 shares", "10 shares", "25 shares" }, "1");
        page.buttons().button("Buy", "sharesbuy", null).button("Sell", "sharessell", null);
    }

    /** The plot's number at the start of its line ("3. ..."), else its place in the list. */
    static int number(String line, int dflt) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^\\s*#?(\\d+)").matcher(line);
        return m.find() ? Integer.parseInt(m.group(1)) : dflt;
    }

    @Override
    public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        CompoundTag f = args.getCompound("f");
        switch (action) {
            case "go" -> {
                String a = args.getString("a");
                if (a.startsWith("page:")) { LifeTown.books(p, a.substring(5)); return "#close"; }
                if (a.startsWith("life:")) {
                    String pg = a.substring(5);
                    int hash = pg.indexOf('#');                                     // [wpa] a page on one of its tabs
                    PlayerLife.open(p, hash < 0 ? pg : pg.substring(0, hash), hash < 0 ? null : LifePage.args("tab", pg.substring(hash + 1)));
                    return "#open:";
                }
                if (a.startsWith("talk:")) return LifeTown.sayToNearest(p, a.substring(5));
                if (a.startsWith("tab:")) { c.tab = a.substring(4); return ""; }
                if (a.startsWith("cmd:")) return PlayerLife.command(p, a.substring(4));
                if (a.startsWith("desk:")) return desk(p, v, a.substring(5));      // [citizen2] the counter it is done at, pointed out
                return null;
            }
            case "donate" -> { return PlayerLife.command(p, "village donate " + ShopPage.parse(f.getString("coins"), 5)); }
            case "land" -> { return v == null ? "!No town." : LandTitles.playerBuys(level, p, v.id(), args.getInt("n")); }
            case "landcollect" -> { return v == null ? "!No town." : TownBonds.playerCollects(p, v.id()); }
            case "sharesbuy" -> { return v == null ? "!No town." : Bourse.playerBuys(level, p, v.id(), f.getString("firm"), ShopPage.parse(f.getString("n"), 1)); }
            case "sharessell" -> { return v == null ? "!No town." : Bourse.playerSells(level, p, v.id(), f.getString("firm"), ShopPage.parse(f.getString("n"), 1), 0); }
            default -> { return null; }
        }
    }

    /** [citizen2] "Show me" the counter a thing is done at: the auction house, the shop's, the academy's lectern. */
    static String desk(ServerPlayer p, @Nullable Villages.Village v, String what) {
        if (v == null) return "!No town near.";
        com.jrpetty.mcassistant.village.Ledger.Building b = switch (what) {
            case "auction" -> Auctions.house(v.id());
            case "shop" -> Store.main(v.id());
            default -> Visitors.building(v.id(), what);
        };
        if (b == null) return "!" + Villages.name(v.id()) + " has no " + (what.equals("shop") ? "shop" : what.equals("auction") ? "auction house" : what) + " yet.";
        return TownHall.showMe(p, b.anchor(), what.equals("auction") ? "The auction house" : what.equals("shop") ? "The shop's counter" : "The " + what);
    }

    static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }
}
