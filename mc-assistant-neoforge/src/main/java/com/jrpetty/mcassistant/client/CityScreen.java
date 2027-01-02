package com.jrpetty.mcassistant.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The town's books, opened at the village board: how the village has grown and why, laid out as a dashboard.
 *
 * <p>[folk-ui] A header band with the town's banner, name, age and day, its people, mood and treasury, the charts' range
 * and Close; down the left the sections (village/BoardPages: Overview, People, Economy, Town, Civic, Culture, Records),
 * each holding its pages as tabs across the top. The <b>Overview</b> is the home page: six readings with their trend
 * (food, homes and beds, jobs filled, coin a day, safety, looks), what needs attention now (entity/BoardOverview, each a
 * click from its page), today's news and what is driving the town. Every page that was here still is, by the same number
 * and name (/village stats, the commands, the smoke test). Folk, Stock and News find what is typed; a row of the Folk
 * page opens that folk's profile (FolkProfileScreen). Keys: 1-7 the sections, Tab the next, left and right the pages.
 *
 * <p>The pages: Overview, News, Why and the Board itself; Folk (everybody, sortable by any column), Society, Growth,
 * Homes, School and Interviews; Money, Production, Prices, Shops, Jobs, Stock, Stores, Trade, Auction and the Trading
 * Post; Buildings, Transport, Maps, Caves, Nether, the Watch and its Cases; the Leader, Research, Identity, War and the
 * War map; Culture, Fashion, the Library, the Museum and Perks; Records and Trends. The charts follow the mouse: the
 * day under it, and every line's value that day.
 */
public class CityScreen extends Screen {

    /** The pages, by number (BoardPages: the page ids other code and the commands open the books at). */
    private static final String[] TABS = com.jrpetty.mcassistant.village.BoardPages.PAGES;
    private static final String NO_BOOKS_TITLE = "The town's books are written each morning",
        NO_BOOKS_HINT = "Come back tomorrow. Overview, Folk, Society, Leader and News have today's figures already.";
    /** The pages that read today's figures, not the books (so they show from the first day). */
    private static final java.util.Set<String> TODAY_PAGES = java.util.Set.of("Next age", "Defences", "Parks", "Stone", "Living", "Families", "Apprentices", "Respect", "Careers", "Overview", "Folk", "Society", "Leader", "Buildings", "Why", "News", "Board",
        "Shops", "Homes", "Stock", "Research", "School", "Museum", "Culture", "Prices", "Trade", "War map", "War", "War room", "Caves",
        "Fashion",                                                                                    // [fashion]
        "Cases",                                                                                      // [crime]
        "Auction",                                                                                    // [fleet]
        "Library",                                                                                    // [library]
        "Transport",                                                                                  // [transport]
        "Interviews",                                                                                  // [interviews]
        "Identity",                                                                                   // [identity]
        "Maps",                                                                                       // [cartographer]
        "Trading Post",                                                                              // [emerald]
        "Nether",                                                                                     // [nether]
        "Perks",                                                                                       // [perks]
        "Watch",                                                                                      // [police]
        "Earnings",                                                                                   // [earning]
        "Lands",                                                                                      // [borders-map]
        "Taxes", "Knights",                                                                           // [civic-land]
        "Inventions",                                                                                 // [tech-tree]
        "Harbour", "Roads",                                                                           // [trade-world]
        "Region",                                                                                     // [links12]
        "Government");                                                                                // [featcivic]
    private static final int[] RANGES = { 7, 30, 100, 0 };
    private static final String[] RANGE_NAMES = { "7d", "30d", "100d", "All" };

    /** [folk-ui] The board's sections, down the left (BoardPages): each a handful of the pages, its icon and words. */
    private static final com.jrpetty.mcassistant.village.BoardPages.Section[] SECTIONS = com.jrpetty.mcassistant.village.BoardPages.SECTIONS;

    static int sectionOf(int tab) {
        return com.jrpetty.mcassistant.village.BoardPages.sectionOf(tab);
    }

    static int pageNumber(String name) {
        return com.jrpetty.mcassistant.village.BoardPages.pageNumber(name);
    }

    /** The sidebar's width, wide with labels, or icons only in a narrow window; the header band's height. */
    private static final int SIDE_W = 96, SIDE_NARROW = 26, HEAD_H = 30, SUB_H = 15;

    /** Line colours, readable on the light panel. */
    private static final int BLUE = 0xFF2E6FBF, RED = 0xFFB83227, GREEN = 0xFF23803A, AMBER = 0xFFB7791F, PURPLE = 0xFF7D3C98,
        TEAL = 0xFF16867A, BROWN = 0xFF6E4B2A, GREY = 0xFF5A5A5A, PINK = 0xFFC2457A;
    private static final int[] PALETTE = { BLUE, RED, GREEN, AMBER, PURPLE, TEAL, BROWN, PINK, GREY };

    private final CompoundTag data;
    private int tab, range = 1, scroll, w, h, left, top;
    private String selectedTrade;
    /** The production page: the kind shown (null: all), the column sorted by and which way, the item picked. */
    private String prodKind, prodItem;
    /** The shops page: the seller shown (by id; null: the first that stands). */
    private String shopSeller;
    /** The Jobs page at its other view: the job market between towns (JobMarketPage). */
    private boolean jobsMarket;
    /** [labour] The Jobs page at its third view: the town's labour market (LabourPage). */
    private boolean jobsLabour;
    private int prodSort = 7;
    private boolean prodDown = true;
    /** The Buildings page shows the map of the town's quarters, not the list (DistrictMap). */
    private static boolean buildingsMap;
    /** What can be clicked on the page just drawn: its box and what a click does. */
    private final List<Zone> zones = new ArrayList<>();
    /** [teleport] The folk's names that can be clicked (Teleport to, Show card), and their buttons. */
    private final FolkLinks links = new FolkLinks(false);

    private record Zone(int x0, int y0, int x1, int y1, Runnable act) {}
    private int sortColumn = 6;
    private boolean sortDown = true;
    /** What the mouse is over in a chart: drawn last, over everything. */
    private List<Component> hover;
    private int hoverX, hoverY;

    public CityScreen(CompoundTag data) {
        super(Component.literal(data.getString("name")));
        this.data = data;
        for (int i = 0; i < SECTIONS.length; i++) sectionIcons[i] = new net.minecraft.world.item.ItemStack(SECTIONS[i].icon());
        readHead();
    }

    /** The server's answer: open the books (keeping the page that was open, if they are open already). */
    public static void show(CompoundTag data) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (data.getBoolean(com.jrpetty.mcassistant.net.CityStatsPayload.UNREADABLE)) {   // [ui53] said, not a dropped connection
            mc.gui.getChat().addMessage(Component.literal("<Village> The town's books came but could not be read ("
                + data.getString("why") + "). The game's log has the details."));
            return;
        }
        // The server's word to shut the books (/village stats close).
        if (data.getBoolean("close")) {
            if (mc.screen instanceof CityScreen open) open.onClose();
            return;
        }
        CityScreen next = new CityScreen(data);
        if (mc.screen instanceof CityScreen open) {
            next.tab = open.tab;
            next.range = open.range;
            next.selectedTrade = open.selectedTrade;
            next.shopSeller = open.shopSeller;
            next.jobsMarket = open.jobsMarket;
            next.jobsLabour = open.jobsLabour;                                // [labour]
            next.sortColumn = open.sortColumn;                                // [ui53] new books while open: the Folk page's order,
            next.sortDown = open.sortDown;                                    // what is typed and the scroll kept (each page keeps its
            next.finds.putAll(open.finds);                                    // scroll inside the new rows)
            next.scroll = open.scroll;
        }
        if (data.getBoolean("jobmarket_view")) next.jobsMarket = true;       // /village jobs books
        if (data.getBoolean("labour_view")) { next.jobsLabour = true; next.jobsMarket = false; }   // [labour] /village labour books
        if (data.contains("tab")) next.tab = Math.max(0, Math.min(TABS.length - 1, data.getInt("tab")));   // a page asked for
        // A page asked for by its name (/village school page), whatever its number.
        if (data.contains("page") && pageNumber(data.getString("page")) >= 0) next.tab = pageNumber(data.getString("page"));
        if (data.contains("shopSeller")) next.shopSeller = data.getString("shopSeller");                   // a seller asked for (/village stall books)
        if (data.getBoolean("map")) buildingsMap = true;                 // the Buildings page's map asked for (/village districts map)
        mc.setScreen(next);
    }

    /** [ui29] The developer client's screen audit: turn to a page by its name. */
    void devPage(String name) {
        if (name.equalsIgnoreCase("Town map")) { buildingsMap = true; name = "Buildings"; }   // [ui53] the town map, for its pictures
        int n = pageNumber(name);
        if (n >= 0) { tab = n; scroll = 0; }
    }

    /** [ui53] The developer client's board test: a click on the Folk page's heading {@code col}, where it was drawn. */
    void devFolkHead(int col) {
        if (col >= 0 && col < FOLK_COLS.length) mouseClicked(pageX() + FOLK_COLS[col] + 3, pageTop() + 11 + 3, 0);
    }

    /** Ask the server for the books of the village you stand in (the journal's button). */
    public static void request() {
        Waiting.start("Opening the town's books");                        // [ui29] at once, not a blank wait for the answer
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new com.jrpetty.mcassistant.net.VillageAskPayload(4));
    }

    @Override
    protected void init() {
        this.w = Math.min(this.width - 12, 600);
        this.h = Math.min(this.height - 12, 360);
        this.left = (this.width - w) / 2;
        this.top = (this.height - h) / 2;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ [folk-ui] where things sit

    /** The sidebar's width now: labelled, or icons only when the window is narrow. */
    private int sideW() {
        return w < 440 ? SIDE_NARROW : SIDE_W;
    }

    /** The page's left edge and width, right of the sidebar. */
    private int pageX() { return left + sideW() + UiStyle.S2; }
    private int pageW() { return w - sideW() - 2 * UiStyle.S2; }

    /** The current section's page tabs: {x, y, width, page number} each, in rows under the header (cached per size). */
    private int[][] tabBoxes() {
        boolean keep = TextCache.fresh();
        int sec = sectionOf(tab);
        if (keep && boxes != null && boxesW == w && boxesLeft == left && boxesTop == top && boxesEpoch == TextCache.epoch() && boxesSec == sec) {
            return boxes;
        }
        int[][] made = layTabs(sec);
        if (keep) {
            boxes = made;
            boxesW = w;
            boxesLeft = left;
            boxesTop = top;
            boxesEpoch = TextCache.epoch();
            boxesSec = sec;
        }
        return made;
    }

    /** The tab boxes as last worked out (tabBoxes), and for what. */
    private int[][] boxes;
    private int boxesW, boxesLeft, boxesTop, boxesEpoch, boxesSec = -1;

    private int[][] layTabs(int sec) {
        String[] pages = SECTIONS[sec].pages();
        int[][] out = new int[pages.length][];
        int x0 = pageX(), room = pageW();
        int tx = x0, ty = top + HEAD_H + UiStyle.S1;
        for (int i = 0; i < pages.length; i++) {
            int tw = font.width(pages[i]) + 2 * UiStyle.S2;
            if (tx > x0 && tx + tw > x0 + room) { tx = x0; ty += SUB_H + 1; }
            out[i] = new int[]{ tx, ty, Math.min(tw, room), pageNumber(pages[i]) };
            tx += tw + 1;
        }
        return out;
    }

    /** Where the page itself begins, under the section's page tabs. */
    private int pageTop() {
        int[][] boxes = tabBoxes();
        return boxes[boxes.length - 1][1] + SUB_H + UiStyle.S2;
    }

    private String page() {
        return TABS[Math.max(0, Math.min(TABS.length - 1, tab))];
    }

    // ------------------------------------------------------------------ the data

    private int[] days() {
        return data.getIntArray("days");
    }

    private int[] series(String key) {
        return data.getCompound("series").getIntArray(key);
    }

    private CompoundTag now() {
        return data.getCompound("now");
    }

    /** A list of the books' words, read out of the tag once and kept (the books do not change while they are open). */
    private List<String> strings(String key) {
        return strings.computeIfAbsent(key, k -> {
            List<String> out = new ArrayList<>();
            ListTag l = data.getList(k, Tag.TAG_STRING);
            for (int i = 0; i < l.size(); i++) out.add(l.getString(i));
            return out;
        });
    }

    /** A list of the books' rows, read out once and kept; a page may sort it in place (it is the page's own order). */
    private List<CompoundTag> compounds(String key) {
        return compounds.computeIfAbsent(key, k -> {
            List<CompoundTag> out = new ArrayList<>();
            ListTag l = data.getList(k, Tag.TAG_COMPOUND);
            for (int i = 0; i < l.size(); i++) out.add(l.getCompound(i));
            return out;
        });
    }

    private final java.util.Map<String, List<String>> strings = new java.util.HashMap<>();
    private final java.util.Map<String, List<CompoundTag>> compounds = new java.util.HashMap<>();

    /** How many of the last days the range shows. */
    private int span() {
        int n = days().length;
        int r = RANGES[range];
        return r == 0 ? n : Math.min(n, r);
    }

    private static int last(int[] a) {
        return a.length == 0 ? 0 : a[a.length - 1];
    }

    /** The value {@code back} days before the last (or the first there is). */
    private static int ago(int[] a, int back) {
        if (a.length == 0) return 0;
        return a[Math.max(0, a.length - 1 - back)];
    }

    private static int sumLast(int[] a, int n) {
        int s = 0;
        for (int i = Math.max(0, a.length - n); i < a.length; i++) s += a[i];
        return s;
    }

    private static int[] plus(int[]... parts) {
        int n = 0;
        for (int[] p : parts) n = Math.max(n, p.length);
        int[] out = new int[n];
        for (int[] p : parts) for (int i = 0; i < p.length; i++) out[i] += p[i];
        return out;
    }

    // ------------------------------------------------------------------ drawing

    /**
     * [ui53] The board drawn; if any of it fails, the game goes on: logged once, the drawing state put back, and the panel
     * with a word on what failed in its place (Esc still closes it). The pages and the Folk rows have guards of their own.
     */
    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        com.mojang.blaze3d.vertex.PoseStack.Pose mark = BoardGuard.mark(g);
        try {
            renderBoard(g, mouseX, mouseY, partialTick);
            BoardGuard.done(g, mark);
        } catch (Throwable e) {
            if (!BoardGuard.catchable(e)) throw e;
            BoardGuard.log("the board, at " + page(), e);
            BoardGuard.recover(g, mark, null);
            hover = null;
            UiStyle.panel(g, left, top, w, h);
            BoardGuard.pageFailed(g, font, page() + "; Esc closes the board", left + UiStyle.S2, top + UiStyle.S2, w - 2 * UiStyle.S2);
        }
    }

    private void renderBoard(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        hover = null;
        zones.clear();
        links.begin(mouseX, mouseY);                                     // [teleport]
        UiStyle.shadow(g, left, top, w, h);
        UiStyle.panel(g, left, top, w, h);
        headerBand(g, mouseX, mouseY);
        sidebar(g, mouseX, mouseY);
        subTabs(g, mouseX, mouseY);
        int x = pageX(), y = pageTop(), cw = pageW(), ch = top + h - UiStyle.S2 - y;
        if (days().length == 0 && !TODAY_PAGES.contains(page())) {
            UiStyle.empty(g, font, NO_BOOKS_TITLE, NO_BOOKS_HINT, x, y, cw, Math.min(ch, 60));
        } else {
            // [folk-ui] Nothing a page draws can spill past the panel, whatever the window's size.
            g.enableScissor(left + sideW() + 2, y - 2, left + w - 2, top + h - 2);
            com.mojang.blaze3d.vertex.PoseStack.Pose pageMark = BoardGuard.mark(g);   // [ui53] a page that fails costs the page
            try { switch (page()) {
                case "Overview" -> overview(g, x, y, cw, ch, mouseX, mouseY);
                case "Next age" -> nextAge(g, x, y, cw, ch, mouseX, mouseY);       // [ages7] what the next age waits on
                case "Growth" -> growth(g, x, y, cw, ch, mouseX, mouseY);
                case "Money" -> money(g, x, y, cw, ch, mouseX, mouseY);
                case "Production" -> production(g, x, y, cw, ch, mouseX, mouseY);
                case "Shops" -> shops(g, x, y, cw, ch, mouseX, mouseY);
                case "Jobs" -> jobs(g, x, y, cw, ch, mouseX, mouseY);
                case "Folk" -> folk(g, x, y, cw, ch, mouseX, mouseY);
                case "Society" -> society(g, x, y, cw, ch);
                case "Leader" -> leader(g, x, y, cw, ch);
                case "Homes" -> homes(g, x, y, cw, ch, mouseX, mouseY);
                case "Buildings" -> buildings(g, x, y, cw, ch, mouseX, mouseY);
                case "Stores" -> stores(g, x, y, cw, ch, mouseX, mouseY);
                case "Stock" -> stock(g, x, y, cw, ch, mouseX, mouseY);
                case "Why" -> why(g, x, y, cw, ch);
                case "Trends" -> trends(g, x, y, cw, ch, mouseX, mouseY);
                case "Records" -> records(g, x, y, cw, ch);
                case "News" -> news(g, x, y, cw, ch);
                case "Research" -> research(g, x, y, cw, ch, mouseX, mouseY);
                case "Inventions" -> {                                                 // [tech-tree] the scholars' tree (InventionsPage)
                    List<Component> tip = InventionsPage.draw(g, font, data.getCompound("inventions"), x, y, cw, ch, mouseX, mouseY,
                        finds.getOrDefault("Inventions", ""));     // [screens13] a tree to pan and zoom, and what is typed found
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "School" -> school(g, x, y, cw, ch, mouseX, mouseY);
                case "Defences", "Parks", "Stone", "Living" -> {                       // [featbuild] the walls and watch, the greens, the stone; [social] why live here
                    List<Component> tip = WorksPages.draw(page(), g, font, data, x, y, cw, ch, scroll, mouseX, mouseY,
                        (a, b, c, d, act) -> zones.add(new Zone(a, b, c, d, act)));
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Families", "Apprentices", "Respect", "Careers" -> {              // [featfolk] the town's lines (FolkLinesPages) [careers]
                    List<Component> tip = FolkLinesPages.draw(page(), g, font, data, x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Museum" -> museum(g, x, y, cw, ch);
                case "Culture" -> {                                                       // [batchD] (CulturePage)
                    List<Component> tip = CulturePage.draw(g, font, data.getCompound("culture"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Prices" -> prices(g, x, y, cw, ch, mouseX, mouseY);      // [econ-prices]
                case "Trade" -> {                                    // [econ-trade] the town's trade book, its deals and its talks
                    List<Component> tip = TradePage.draw(g, font, data.getCompound("trade"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "War map" -> warMap(g, x, y, cw, ch, mouseX, mouseY);   // [war-scouting]
                case "Lands" -> {                                                      // [borders-map] the town's lands (LandsPage)
                    List<Component> tip = LandsPage.draw(g, font, data.getCompound("lands"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "War" -> WarPage.draw(g, font, data.getCompound("war"), x, y, cw, ch, scroll);   // [war-peace]
                case "War room" -> {                                                   // [battle] the field, the news, the past wars (WarRoomPage)
                    List<Component> tip = WarRoomPage.draw(g, font, data.getCompound("battleroom"), x, y, cw, ch, scroll, mouseX, mouseY,
                        (a, b, c, d, act) -> zones.add(new Zone(a, b, c, d, act)));
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Nether" -> {                                                     // [nether] the runners' report (NetherPage)
                    List<Component> tip = NetherPage.draw(g, font, data.getCompound("nether"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Caves" -> {                                                      // [caves] the caves' report (CavesPage)
                    List<Component> tip = CavesPage.draw(g, font, data.getCompound("caves"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Fashion" -> {                                                    // [fashion] the season's look (FashionPage)
                    List<Component> tip = FashionPage.draw(g, font, data.getCompound("fashion"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Earnings" -> {                                                   // [earning] the player's purse and the work going
                    List<Component> tip = EarningsPage.draw(g, font, x, y, cw, ch, scroll, mouseX, mouseY,
                        (a, b, c, d, act) -> zones.add(new Zone(a, b, c, d, act)));
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Businesses" -> {                                                 // [business-books] every business and its books
                    List<Component> tip = BusinessesPage.draw(g, font, data.getCompound("business"), x, y, cw, ch, scroll, mouseX, mouseY,
                        (a, b, c, d, act) -> zones.add(new Zone(a, b, c, d, act)));
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Market" -> {                                                     // [econ-1a] the storehouse as the town's market (MarketPage)
                    List<Component> tip = MarketPage.draw(g, font, data.getCompound("market"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Capital" -> {                                                    // [capital] savings and loans, the bourse, land, bonds (CapitalPage)
                    List<Component> tip = CapitalPage.draw(g, font, data.getCompound("capital"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Dashboard" -> {                                                  // [econ4] the Economy dashboard (EconomyPage)
                    List<Component> tip = EconomyPage.draw(g, font, data.getCompound("econ4"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Property" -> {                                                   // [orders17] the builders' book, the register, the market (PropertyPage)
                    int[] b = PropertyPage.draw(g, font, data.getCompound("property"), x, y, cw, ch, scroll, mouseX, mouseY);
                    zones.add(new Zone(b[0], b[1], b[0] + b[2], b[1] + b[3], () -> PropertyScreen.ask("open", "")));
                    if (PropertyPage.tip() != null) { hover = PropertyPage.tip(); hoverX = mouseX; hoverY = mouseY; }   // [wpc-land] the heat map's words
                }
                case "Taxes" -> {                                                      // [civic-land] the council's taxes, the unrest (TaxesPage)
                    List<Component> tip = TaxesPage.draw(g, font, data.getCompound("realm"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Knights" -> {                                                    // [civic-land] the town's knights, your service (KnightsPage)
                    List<Component> tip = KnightsPage.draw(g, font, data.getCompound("realm"), x, y, cw, ch, scroll, mouseX, mouseY,
                        (a, b, c, d, act) -> zones.add(new Zone(a, b, c, d, act)));
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Watch" -> {                                                      // [police] the watch's roster and books (WatchPage)
                    List<Component> tip = WatchPage.draw(g, font, data.getCompound("police"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Cases" -> {                                                      // [crime] the casebook (CasesPage)
                    List<Component> tip = CasesPage.draw(g, font, data.getCompound("crime"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Auction" -> {                                                    // [fleet] the auction and the fleet (AuctionPage)
                    List<Component> tip = AuctionPage.draw(g, font, data.getCompound("auction"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Library" -> {                                                    // [library] the town library (LibraryPage)
                    List<Component> tip = LibraryPage.draw(g, font, data.getCompound("library"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Perks" -> {                                                      // [perks] wonders, ways, the leader, the folk (PerksPage)
                    List<Component> tip = PerksPage.draw(g, font, data.getCompound("perks"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Harbour", "Roads" -> {                                           // [trade-world] the harbour; the roads (TradeWorldPage)
                    List<Component> tip = TradeWorldPage.draw(g, font, data.getCompound(page().equals("Harbour") ? "harbour" : "roads"), x, y, cw, ch,
                        scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Region" -> {                                                     // [links12] the towns round about, the roads and rails, the league (RegionPage)
                    List<Component> tip = RegionPage.draw(g, font, data.getCompound("region"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Transport" -> {                                                  // [transport] the lines, the ferry (TransportPage)
                    List<Component> tip = TransportPage.draw(g, font, data.getCompound("transport"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Interviews" -> {                                                 // [interviews] coming and held (InterviewsPage)
                    List<Component> tip = InterviewsPage.draw(g, font, data.getCompound("interviews"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Government" -> {                                                 // [featcivic] how the town is governed (GovernmentPage)
                    List<Component> tip = GovernmentPage.draw(g, font, data.getCompound("government"), x, y, cw, ch, scroll, mouseX, mouseY,
                        (a, b, c, d, act) -> zones.add(new Zone(a, b, c, d, act)));
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Identity" -> {                                                   // [identity] what makes the town itself (IdentityPage)
                    List<Component> tip = IdentityPage.draw(g, font, data.getCompound("identity"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Maps" -> {                                                       // [cartographer] the map room's books (MapsPage)
                    List<Component> tip = MapsPage.draw(g, font, data.getCompound("maps"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                case "Trading Post" -> {                                               // [emerald] the account, the villagers (TradingPostPage)
                    List<Component> tip = TradingPostPage.draw(g, font, data.getCompound("emerald"), x, y, cw, ch, scroll, mouseX, mouseY);
                    if (tip != null) { hover = tip; hoverX = mouseX; hoverY = mouseY; }
                }
                default -> board(g, x, y, cw, ch);
            } BoardGuard.done(g, pageMark); } catch (Throwable e) {
                if (!BoardGuard.catchable(e)) throw e;
                BoardGuard.log("the " + page() + " page", e);
                BoardGuard.recover(g, pageMark, new int[]{ left + sideW() + 2, y - 2, left + w - 2, top + h - 2 });
                hover = null;
                g.fill(left + sideW() + 2, y - 2, left + w - 2, top + h - 2, UiStyle.PANEL);
                BoardGuard.pageFailed(g, font, page(), x, y + 4, cw);
            }
            g.disableScissor();
        }
        if (links.draw(g, font)) hover = null;                          // [teleport] a name's buttons, over everything
        if (hover != null) UiStyle.componentTooltip(g, font, hover, hoverX, hoverY);   // [ui] wrapped once, to its room
    }

    /** [folk-ui] The header band: the town's banner and name, its age and day; its people, mood and treasury; the range; Close. */
    private void headerBand(GuiGraphics g, int mx, int my) {
        UiStyle.headerBand(g, left, top, w, HEAD_H);
        int x = left + UiStyle.S2, y = top + 5;
        if (!flag.isEmpty()) {
            g.renderItem(flag, x, y + 2);
            x += 20;
        }
        // The right side first, so the name knows its room: Close, the range, then the readings.
        int rx = left + w - UiStyle.S2;
        int cw = font.width("Close") + 10;
        rx -= cw;
        UiStyle.button(g, font, "Close", rx, top + 6, cw, 18, UiStyle.State.of(true, false, in(mx, my, rx, top + 6, cw, 18)));
        closeX = rx;
        rx = AdminClient.boardButton(g, font, rx, top + 6, mx, my);      // [admin] the admin panel, for operators
        rx = FavouritesClient.boardButton(g, font, rx, top + 6, mx, my);  // [ui] the folk you follow
        rx = FinanceClient.boardButton(g, font, rx, top + 6, mx, my);     // [purse20] your finances
        rx = EraClient.boardButton(g, font, rx, top + 6, mx, my, data.getCompound("era"));   // [eras] the town's economy: its stage, its road
        boolean narrow = w < 560;                                          // [ui29] at GUI 3 on 720p the range ran off the screen
        rx = LifeClient.boardButtons(g, font, rx, top + 6, mx, my, narrow);  // [player15] you, and starting a business
        rx -= UiStyle.S2;
        if (narrow) {                                                      // [ui29] one button that steps through the ranges
            int bw = font.width("100d") + 12;
            rx -= bw;
            boolean over = in(mx, my, rx, top + 8, bw - 1, 14);
            UiStyle.tile(g, rx, top + 8, bw - 1, 14, UiStyle.State.of(true, false, over));
            g.drawString(font, RANGE_NAMES[range], rx + (bw - font.width(RANGE_NAMES[range])) / 2, top + 11, UiStyle.ACCENT, false);
            if (over) tip("The charts show " + (RANGES[range] == 0 ? "every day of the books" : "the last " + RANGES[range] + " days")
                + ". Click for the next range.", mx, my);
        }
        for (int i = RANGE_NAMES.length - 1; i >= 0 && !narrow; i--) {
            int bw = font.width(RANGE_NAMES[i]) + 8;
            rx -= bw;
            boolean on = i == range, over = in(mx, my, rx, top + 8, bw - 1, 14);
            UiStyle.tile(g, rx, top + 8, bw - 1, 14, UiStyle.State.of(true, on, over));
            g.drawString(font, RANGE_NAMES[i], rx + 4, top + 11, on ? UiStyle.ACCENT : UiStyle.TEXT_MUTED, false);
            if (over) tip("Show the charts over " + (RANGES[i] == 0 ? "every day of the books" : "the last " + RANGES[i] + " days") + ".", mx, my);
        }
        rangeX = rx;
        rx -= UiStyle.S2;
        for (int i = HEAD_STATS - 1; i >= 0; i--) {
            String text = headStats[i];
            int bw = font.width(text) + 6;
            if (rx - bw < x + 120) break;                       // no room: the name comes first
            rx -= bw;
            UiStyle.badge(g, font, text, rx, top + 9, headFills[i]);
            if (in(mx, my, rx, top + 9, bw, 11)) tip(headTips[i], mx, my);
            rx -= UiStyle.S1;
        }
        int room = rx - x - UiStyle.S2;
        UiStyle.title(g, font, UiStyle.clip(font, data.getString("name"), room - 8), x, y);
        UiStyle.text(g, font, headSub, x, y + 11, room, UiStyle.TEXT_MUTED);
        if (in(mx, my, x, y + 10, room, 10) && font.width(headSub) > room) tip(headSub, mx, my);
    }

    /** The header's readings, made once from the books: people, mood, treasury; their colours and their tooltips. */
    private static final int HEAD_STATS = 3;
    private final String[] headStats = new String[HEAD_STATS], headTips = new String[HEAD_STATS];
    private final int[] headFills = new int[HEAD_STATS];
    private String headSub = "";
    private net.minecraft.world.item.ItemStack flag = net.minecraft.world.item.ItemStack.EMPTY;
    private int closeX, rangeX;

    private void readHead() {
        CompoundTag ov = data.getCompound("overview"), n = now();
        int pop = last(series("pop"));
        if (pop == 0) pop = compounds("people").size();
        headStats[0] = pop + " folk";
        headFills[0] = UiStyle.INFO_FILL;
        headTips[0] = pop + " folk live here (" + last(series("kids")) + " of them children). The People section has every one.";
        int mood = ov.getInt("mood");
        headStats[1] = "Mood " + mood;
        headFills[1] = UiStyle.levelFill(mood, 60, 40);
        headTips[1] = "The folk's mood, on average: " + mood + " of 100. The town as a whole is " + ov.getString("content_word")
            + " (" + ov.getInt("content") + "/100): see Overview \u203A Why.";
        headStats[2] = num(now().getInt("coins")) + "c";
        headFills[2] = UiStyle.WARNING_FILL;
        headTips[2] = "The treasury: " + now().getInt("coins") + " coins. Economy \u203A Money has where it comes from and goes.";
        CompoundTag era = data.getCompound("era");                         // [eras] no coin yet: the stores are its wealth
        boolean noCoin = era.getBoolean("tracked") && ("COMMONS".equals(era.getString("stage")) || "BARTER".equals(era.getString("stage")));
        if (noCoin) {
            headStats[2] = "No coin";
            headFills[2] = EraClient.fill(era);
            headTips[2] = era.getString("banner") + ". The town has struck no coin: its wealth is its stores. Click the " + era.getString("stage_words")
                + " button for what the next stage wants.";
        }
        headSub = data.getString("age") + " \u00B7 " + data.getString("rank") + " \u00B7 day " + data.getLong("today")
            + (data.getString("land").isEmpty() ? "" : " \u00B7 " + data.getString("land"));
        flag = CulturePage.banner(data.getCompound("culture").getCompound("banner"));
        if (n.isEmpty() && !noCoin) headStats[2] = "\u2014";
    }

    /** [folk-ui] The sections down the left: an icon each, and its name when there is room. */
    private void sidebar(GuiGraphics g, int mx, int my) {
        int sw = sideW(), x = left + 1, y = top + HEAD_H + 2, ih = 22;
        g.fill(x, y, x + sw, top + h - 1, UiStyle.PANEL_HEADER);
        g.fill(x + sw, y, x + sw + 1, top + h - 1, UiStyle.EDGE_SOFT);
        int on = sectionOf(tab);
        for (int i = 0; i < SECTIONS.length; i++) {
            int iy = y + i * ih;
            if (iy + ih > top + h - 2) break;
            boolean over = in(mx, my, x, iy, sw, ih);
            UiStyle.sideTab(g, x, iy, sw, ih, UiStyle.State.of(true, i == on, over));
            g.renderItem(sectionIcons[i], x + 5, iy + 3);
            if (sw > SIDE_NARROW) {
                g.drawString(font, UiStyle.clip(font, SECTIONS[i].name(), sw - 30), x + 25, iy + 7, i == on ? UiStyle.TEXT : UiStyle.TEXT_MUTED, false);
            }
            if (over) tip(SECTIONS[i].name() + "\n" + SECTIONS[i].tip() + "\n(key " + (i + 1) + ")", mx, my);
        }
        // Keys, at the foot when there is room.
        int fy = top + h - 14;
        if (sw > SIDE_NARROW && fy > y + SECTIONS.length * ih + 4) {
            UiStyle.text(g, font, "1-7 \u00B7 \u2190\u2192", x + 6, fy, sw - 8, UiStyle.TEXT_FAINT);
        }
    }

    /** The section icons, made once. */
    private final net.minecraft.world.item.ItemStack[] sectionIcons = new net.minecraft.world.item.ItemStack[SECTIONS.length];

    /** [folk-ui] The section's pages, as tabs across the top of the page. */
    private void subTabs(GuiGraphics g, int mx, int my) {
        int[][] boxes = tabBoxes();
        String[] pages = SECTIONS[sectionOf(tab)].pages();
        for (int i = 0; i < boxes.length; i++) {
            int tx = boxes[i][0], ty = boxes[i][1], tw = boxes[i][2];
            boolean on = boxes[i][3] == tab, over = in(mx, my, tx, ty, tw, SUB_H);
            UiStyle.topTab(g, tx, ty, tw, SUB_H, UiStyle.State.of(true, on, over));
            String label = UiStyle.clip(font, pages[i], tw - 6);
            g.drawString(font, label, tx + (tw - font.width(label)) / 2, ty + 4, on ? UiStyle.TEXT : UiStyle.TEXT_MUTED, false);
        }
        int ry = boxes[boxes.length - 1][1] + SUB_H;
        g.fill(pageX(), ry, pageX() + pageW(), ry + 1, UiStyle.EDGE_SOFT);
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    /** A tooltip in words, wrapped, drawn last (over everything). */
    private void tip(String text, int mx, int my) {
        List<Component> lines = new ArrayList<>();
        for (String part : text.split("\n")) {
            for (FormattedCharSequence l : TextCache.splitPlain(font, part, UiStyle.tooltipWrap(width, mx, 240))) lines.add(Component.literal(toPlain(l)));   // [ui] to its room
        }
        hover = lines;
        hoverX = mx;
        hoverY = my;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
    }

    // ------------------------------------------------------------------ the pages

    /**
     * [folk-ui] One reading on the Overview: its name, its value as shown, a note under it (how it has moved), which way
     * it moved and whether up is good, a 0..100 gauge when it has no history, its history for the sparkline, its colour
     * and what it means in words. Made once, when the books open.
     */
    private record Kpi(String label, String value, String note, int delta, boolean upIsGood, int gauge, int[] spark,
                       int colour, String tip) {}

    private final List<Kpi> kpis = new ArrayList<>(6);

    /** An alert as the Overview draws it, its words made once: how bad, what, the page's name with its arrow, the page, its tooltip. */
    private record Alert(int level, String text, String go, int page, String tip) {}

    private final List<Alert> alerts = new ArrayList<>();

    /** The six readings, from the books (series) and the Overview's tag (BoardOverview). */
    private void readKpis() {
        kpis.clear();
        CompoundTag ov = data.getCompound("overview");
        alerts.clear();
        ListTag al = ov.getList("alerts", Tag.TAG_COMPOUND);
        for (int i = 0; i < al.size(); i++) {
            CompoundTag a = al.getCompound(i);
            int page = pageNumber(a.getString("page"));
            alerts.add(new Alert(a.getInt("level"), a.getString("text"), a.getString("page") + " \u203A", page,
                a.getString("text") + "\nClick to open " + SECTIONS[sectionOf(Math.max(0, page))].name() + " \u203A " + a.getString("page") + "."));
        }
        CompoundTag homes = data.getCompound("homes");
        int[] fd = series("food_days10");
        kpis.add(new Kpi("Food", String.format(Locale.ROOT, "%.1f days", last(fd) / 10.0), change(fd, 7, 10.0, "days"),
            last(fd) - ago(fd, 7), true, -1, fd, last(fd) < 20 ? UiStyle.DANGER_FILL : last(fd) < 40 ? UiStyle.WARNING_FILL : UiStyle.SUCCESS_FILL,
            "Food put by: how many days the stores would feed the town at today's headcount (" + now().getInt("food")
                + " in the stores). Under 4 days is a worry, under 2 an emergency. Economy \u203A Stores has it over time."));
        int[] bedded = series("bedded"), room = series("room");
        int folkNow = Math.max(homes.getInt("folk"), last(series("pop")));
        kpis.add(new Kpi("Homes & beds", homes.getInt("bedded") + "/" + folkNow, "room for " + homes.getInt("room"),
            last(bedded) - ago(bedded, 7), true, -1, room, homes.getInt("bedded") < folkNow ? UiStyle.WARNING_FILL : UiStyle.SUCCESS_FILL,
            homes.getInt("bedded") + " of " + folkNow + " folk have a bed of their own; the houses have room for " + homes.getInt("room")
                + ". The line is the room over time. People \u203A Homes has every household."));
        int adults = ov.getInt("adults"), workers = ov.getInt("workers");
        int[] filled = minus(series("adults"), series("idle"));
        kpis.add(new Kpi("Jobs filled", workers + "/" + adults, adults == 0 ? "nobody grown yet" : (workers * 100 / Math.max(1, adults)) + "% at a trade",
            last(filled) - ago(filled, 7), true, -1, filled, workers < adults ? UiStyle.WARNING_FILL : UiStyle.SUCCESS_FILL,
            workers + " of " + adults + " grown folk have a trade. The line is the hands at work each day. Economy \u203A Jobs has every trade."));
        int[] coins = series("coins");
        int perDay = coins.length < 2 ? 0 : last(coins) - ago(coins, 1);
        kpis.add(new Kpi("Coin a day", (perDay > 0 ? "+" : "") + perDay + "c", "treasury " + num(now().getInt("coins")) + "c",
            perDay, true, -1, coins, perDay < 0 ? UiStyle.DANGER_FILL : UiStyle.SUCCESS_FILL,
            "What the treasury gained (or lost) yesterday: takings, rent and tithe in, wages and the town's spending out. "
                + "The line is the treasury over time. Economy \u203A Money has it all."));
        int safety = ov.getInt("safety"), looks = ov.getInt("looks");
        kpis.add(new Kpi("Safety", safety + "/100", safety >= 70 ? "safe" : safety >= 40 ? "uneasy" : "unsafe", 0, true, safety, new int[0],
            UiStyle.levelFill(safety, 70, 40), "How safe the folk feel: the wall, the watch, the neighbours, a death or the alarm. "
                + ov.getString("safety_why") + ". Town \u203A Watch has the watch."));
        kpis.add(new Kpi("Looks", looks + "/100", looks >= 70 ? "handsome" : looks >= 40 ? "plain" : "shabby", 0, true, looks, new int[0],
            UiStyle.levelFill(looks, 70, 40), "How the town looks: " + ov.getString("looks_why") + ". Culture has its banner and customs."));
    }

    /** a minus b, day by day (the shorter padded with nothing). */
    private static int[] minus(int[] a, int[] b) {
        int[] out = new int[Math.min(a.length, b.length)];
        for (int i = 0; i < out.length; i++) out[i] = a[a.length - out.length + i] - b[b.length - out.length + i];
        return out;
    }

    /** "+1.2 days in 7 days": how far a reading has moved, with the books' days, in words (scaled down by {@code per}). */
    private static String change(int[] a, int back, double per, String unit) {
        if (a.length < 2) return "first day of the books";
        double d = (last(a) - ago(a, back)) / per;
        int days = Math.min(back, a.length - 1);
        return String.format(Locale.ROOT, "%s%.1f %s in %d %s", d > 0 ? "+" : "", d, unit, days, days == 1 ? "day" : "days");
    }

    /**
     * [folk-ui] The Overview: six readings with their trend; what needs attention now (each a click away from its page);
     * today's news; what is driving it; and, with room, the town over time.
     */
    private void overview(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        if (kpis.isEmpty()) readKpis();
        // [ages7] Six across only where each tile has room for its value and its trend beside it; else three across, in two
        // rows: six across a 490-wide page clipped "10.0 days" to "10.0 d…" and "100/100" to "100/1…".
        int gap = UiStyle.S1, cols = (cw - 5 * gap) / 6 >= 112 ? 6 : 3, rows = (kpis.size() + cols - 1) / cols;
        int kw = (cw - (cols - 1) * gap) / cols, kh = rows * (40 + gap) > ch / 2 ? 28 : 40;   // a short window: the cards without their note
        for (int i = 0; i < kpis.size(); i++) {
            int kx = x + (i % cols) * (kw + gap), ky = y + (i / cols) * (kh + gap);
            kpiCard(g, kpis.get(i), kx, ky, kw, kh, mx, my);
        }
        int top2 = y + rows * (kh + gap) + UiStyle.S1;
        int bottom = y + ch;
        top2 = eraStrip(g, x, top2, cw, mx, my);                           // [eras] the economy's stage and road, a strip across the page
        top2 = ageStrip(g, x, top2, cw, mx, my);                           // [ages7] the next age and what it waits on
        boolean wide = cw >= 360;
        int lw = wide ? (cw - UiStyle.S3) / 2 : cw, rx = wide ? x + lw + UiStyle.S3 : x;
        // What needs attention now.
        UiStyle.heading(g, font, "Needs attention", x, top2, lw);
        int ay = top2 + 12;
        if (alerts.isEmpty()) {
            g.drawString(font, "\u2714 All is well: nothing needs you just now.", x, ay, UiStyle.SUCCESS, false);
            ay += UiStyle.LINE + 2;
        }
        int alertsEnd = wide ? bottom - 4 : top2 + 12 + Math.min(alerts.size(), 4) * 13;
        for (int i = 0; i < alerts.size() && ay + 12 <= alertsEnd; i++) {
            Alert a = alerts.get(i);
            int level = a.level();
            int fill = level >= 2 ? UiStyle.DANGER_FILL : level == 1 ? UiStyle.WARNING_FILL : UiStyle.INFO_FILL;
            boolean over = in(mx, my, x, ay - 1, lw, 12);
            UiStyle.tile(g, x, ay - 1, lw, 12, over ? UiStyle.State.HOVER : UiStyle.State.NORMAL);
            g.fill(x + 1, ay, x + 4, ay + 10, fill);
            String go = a.go();
            int gw = font.width(go);
            UiStyle.text(g, font, a.text(), x + 7, ay + 1, lw - gw - 12, level >= 2 ? UiStyle.DANGER : UiStyle.TEXT);
            g.drawString(font, go, x + lw - gw - 3, ay + 1, UiStyle.ACCENT, false);
            if (over) {
                zones.add(new Zone(x, ay - 1, x + lw, ay + 11, () -> openPage(a.page())));
                tip(a.tip(), mx, my);
            }
            ay += 13;
        }
        // Today's news, and what is driving the town.
        int ny = wide ? top2 : ay + UiStyle.S2;
        UiStyle.heading(g, font, "Today's news", rx, ny, lw);
        ny += 12;
        List<String> news = strings("news");
        int newsEnd = Math.min(bottom, ny + Math.max(30, (bottom - ny) / 2));
        if (news.isEmpty()) {
            g.drawString(font, UiStyle.clip(font, "Nothing in the chronicle yet.", lw), rx, ny, UiStyle.TEXT_FAINT, false);
            ny += UiStyle.LINE;
        }
        for (int i = 0; i < news.size() && ny + UiStyle.LINE <= newsEnd; i++) {
            for (FormattedCharSequence l : TextCache.split(font, news.get(i), lw - 8)) {
                if (ny + UiStyle.LINE > newsEnd) break;
                g.drawString(font, l, rx + 6, ny, UiStyle.TEXT, false);
                ny += UiStyle.LINE;
            }
            g.fill(rx, ny - UiStyle.LINE * 1 + 3, rx + 2, ny - UiStyle.LINE + 5, UiStyle.ACCENT_FILL);
            ny += 2;
        }
        if (ny + 24 < bottom) {
            ny += UiStyle.S1;
            UiStyle.heading(g, font, "What is driving it", rx, ny, lw);
            ny += 12;
            for (String d : strings("drivers")) {
                if (ny > bottom - 9) break;
                ny = driverLine(g, d, rx, ny, lw, Math.min(2, (bottom - ny) / 10));   // [ages7] two lines each while there is room
            }
        }
    }

    /** [eras] A strip across the Overview: the economy's stage and road in its colour, the banner, the next stage's nearest want. */
    private int eraStrip(GuiGraphics g, int x, int y, int cw, int mx, int my) {
        CompoundTag era = data.getCompound("era");
        if (era.isEmpty() || !era.getBoolean("tracked")) return y;
        int fill = EraClient.fill(era);
        g.fill(x, y, x + cw, y + 13, UiStyle.CARD);
        g.fill(x, y, x + 3, y + 13, fill);
        int bw = UiStyle.badge(g, font, era.getString("label"), x + 6, y + 1, fill);
        String next = "";
        net.minecraft.nbt.ListTag wants = era.getList("next", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < wants.size(); i++) {
            CompoundTag n = wants.getCompound(i);
            if (n.getInt("have") < n.getInt("need")) { next = "  \u00B7  next: " + n.getString("what") + " " + Math.max(0, n.getInt("have")) + "/" + n.getInt("need"); break; }
        }
        UiStyle.text(g, font, era.getString("banner") + next, x + bw + 10, y + 3, cw - bw - 14, UiStyle.TEXT);
        if (mx >= x && mx < x + cw && my >= y && my < y + 13) {
            tip(era.getString("label") + ": " + era.getString("banner") + ". Reached: " + era.getString("days") + ". Click for the town's economy.", mx, my);
            zones.add(new Zone(x, y, x + cw, y + 13, () -> EraClient.open(this, era.hasUUID("village") ? era.getUUID("village") : null)));
        }
        return y + 13 + UiStyle.S1;
    }

    /**
     * [ages7] A strip across the Overview: the age and what it is waiting for, how many of its wants are met with a bar, and
     * the first still to do; a click opens Overview \u203A Next age, every want laid out.
     */
    private int ageStrip(GuiGraphics g, int x, int y, int cw, int mx, int my) {
        CompoundTag tag = data.getCompound("ages");
        if (tag.isEmpty()) return y;
        com.jrpetty.mcassistant.village.AgeTrack.Track t = com.jrpetty.mcassistant.village.AgeTrackTag.fromTag(tag);
        if (t.rows().isEmpty()) return y;
        boolean all = t.metCount() == t.rows().size();
        int fill = all ? UiStyle.SUCCESS_FILL : UiStyle.ACCENT_FILL;
        g.fill(x, y, x + cw, y + 13, UiStyle.CARD);
        g.fill(x, y, x + 3, y + 13, fill);
        String head = capital(t.age()) + " \u2192 " + t.goal();
        if (font.width(head) + 6 > cw / 2) head = "Next: " + t.goal();                 // a narrow page: the goal alone
        int bw = UiStyle.badge(g, font, UiStyle.clip(font, head, cw / 2), x + 6, y + 1, fill);
        String count = t.metCount() + " of " + t.rows().size() + " \u203A";
        int cwid = font.width(count), barW = cw >= 300 ? Math.min(60, cw / 6) : 0, rx = x + cw - 4;
        g.drawString(font, count, rx - cwid, y + 3, UiStyle.ACCENT, false);
        if (barW > 0) UiStyle.bar(g, rx - cwid - 4 - barW, y + 5, barW, 4, t.progress(), fill);
        String first = "";
        for (com.jrpetty.mcassistant.village.AgeTrack.Row r : t.rows()) if (!r.met()) { first = r.toDo(); break; }
        UiStyle.text(g, font, all ? "everything in hand" : "waiting on " + first, x + bw + 10, y + 3, rx - cwid - 8 - barW - (x + bw + 10),
            all ? UiStyle.SUCCESS : UiStyle.TEXT);
        if (in(mx, my, x, y, cw, 13)) {
            tip(t.waitingLine(0) + "\nClick for every want, met and not.", mx, my);
            zones.add(new Zone(x, y, x + cw, y + 13, () -> openPage(pageNumber("Next age"))));
        }
        return y + 13 + UiStyle.S1;
    }

    /**
     * [ages7] Overview \u203A Next age: what the age the town is in asks for before the next, every want with a tick or a cross,
     * what the town has against what it needs and a bar; how far along over all; and what is still to do in words. In the
     * Nether Age with the gateway lit, the next great work and what it needs. The same reckoning the age itself waits on.
     */
    private void nextAge(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        CompoundTag tag = data.getCompound("ages");
        if (tag.isEmpty()) {
            UiStyle.empty(g, font, "Not reckoned yet", "What the next age waits on is reckoned when the books open. Come back in a moment.", x, y, cw, 60);
            return;
        }
        com.jrpetty.mcassistant.village.AgeTrack.Track t = com.jrpetty.mcassistant.village.AgeTrackTag.fromTag(tag);
        boolean all = t.metCount() == t.rows().size();
        int fill = all ? UiStyle.SUCCESS_FILL : UiStyle.ACCENT_FILL;
        // The head: the age, the next, how far along.
        UiStyle.card(g, x, y, cw, 34, fill);
        String head = t.greatWork().isEmpty() ? capital(t.age()) + "  \u2192  " + (t.next().isEmpty() ? "no age after it" : t.next())
            : "Every age reached  \u2192  the next great work: " + t.greatWork();
        UiStyle.title(g, font, UiStyle.clip(font, head, cw - 12), x + 7, y + 5);
        String sum = t.metCount() + " of " + t.rows().size() + " done, " + Math.round(t.progress() * 100) + "% of the way";
        g.drawString(font, sum, x + 7, y + 19, all ? UiStyle.SUCCESS : UiStyle.TEXT_MUTED, false);
        int sw = font.width(sum);
        UiStyle.bar(g, x + 7 + sw + UiStyle.S2, y + 21, Math.max(20, cw - sw - 24), 5, t.progress(), fill);
        int ry = y + 34 + UiStyle.S1;
        // A row to each want.
        int rows = Math.max(1, t.rows().size());
        int rowH = Math.max(14, Math.min(22, (ch - 34 - 46) / rows));
        for (com.jrpetty.mcassistant.village.AgeTrack.Row r : t.rows()) {
            boolean met = r.met(), going = "going up".equals(r.state());
            int ink = met ? UiStyle.SUCCESS : going ? UiStyle.WARNING : UiStyle.DANGER;
            int rfill = met ? UiStyle.SUCCESS_FILL : going ? UiStyle.WARNING_FILL : UiStyle.DANGER_FILL;
            boolean over = in(mx, my, x, ry, cw, rowH - 2);
            UiStyle.tile(g, x, ry, cw, rowH - 2, over ? UiStyle.State.HOVER : UiStyle.State.NORMAL);
            g.fill(x + 1, ry + 1, x + 3, ry + rowH - 3, rfill);
            g.drawString(font, met ? "\u2714" : going ? "\u25D0" : "\u2718", x + 7, ry + 3, ink, false);
            String amounts = r.amounts();
            int aw = font.width(amounts);
            g.drawString(font, UiStyle.clip(font, r.label(), cw - aw - 34), x + 18, ry + 3, UiStyle.TEXT, false);
            g.drawString(font, amounts, x + cw - aw - 5, ry + 3, met ? UiStyle.TEXT_MUTED : UiStyle.TEXT, false);
            if (rowH >= 18) UiStyle.bar(g, x + 18, ry + rowH - 7, cw - 24, 3, r.progress(), rfill);
            if (over) tip(r.label() + ": " + (met ? "done (" + amounts + ")" : "still to do, " + r.toDo()
                + (r.kind() == com.jrpetty.mcassistant.village.AgeTrack.Kind.BUILDING ? "" : " (" + amounts + ")")), mx, my);
            ry += rowH;
        }
        // In words: what is still to do, and how the age counts.
        ry += UiStyle.S1;
        for (FormattedCharSequence l : TextCache.split(font, t.waitingLine(0), cw)) {
            if (ry > y + ch - 9) break;
            g.drawString(font, l, x, ry, all ? UiStyle.SUCCESS : UiStyle.TEXT, false);
            ry += UiStyle.LINE;
        }
        if (ry <= y + ch - 18) {
            ry += 2;
            for (FormattedCharSequence l : TextCache.split(font, "The stores are counted over the town's whole reach, the watch's armour and the ore at the smelters as iron; "
                    + "a bed in a tent at the edge of town is a bed. The town reckons it again whenever its hands look for work.", cw)) {
                if (ry > y + ch - 9) break;
                small(g, l, x, ry, UiStyle.TEXT_FAINT);
                ry += 8;
            }
        }
    }

    /** One reading's card: name, value, its move with a trend mark, and its sparkline or gauge; its words under the mouse. */
    private void kpiCard(GuiGraphics g, Kpi k, int x, int y, int w, int h, int mx, int my) {
        UiStyle.card(g, x, y, w, h, k.colour());
        g.drawString(font, UiStyle.clip(font, k.label().toUpperCase(Locale.ROOT), w - 8), x + 6, y + 4, UiStyle.TEXT_FAINT, false);
        // [ages7] The trend beside the value gives way to the value: narrower, or left out when there is no room for both.
        int sw = Math.min(40, Math.max(0, w - UiStyle.titleWidth(font, k.value()) - (h < 36 ? 30 : 20)));   // the short card's trend sits beside it
        if (sw < 14) sw = 0;
        int sx = x + w - sw - 4;
        // [ui29] the value clipped short of the gauge or the trend beside it (they were drawn over its last digits)
        UiStyle.title(g, font, UiStyle.clip(font, k.value(), h < 36 ? sx - x - 18 : sx - x - 9), x + 6, y + 15);
        if (h < 36) {                                           // the short card: no note, the trend beside the value
            if (k.gauge() < 0) UiStyle.trend(g, font, k.delta(), k.upIsGood(), sx - 10, y + 15);
            if (in(mx, my, x, y, w, h)) tip(k.label() + ": " + k.value() + " (" + k.note() + ")\n" + k.tip(), mx, my);
            return;
        }
        int tx = x + 6;
        if (k.gauge() < 0) tx += UiStyle.trend(g, font, k.delta(), k.upIsGood(), tx, y + h - 11) + 2;
        small(g, UiStyle.clip(font, k.note(), (int) ((w - (tx - x) - 4) / 0.75)), tx, y + h - 10, UiStyle.TEXT_MUTED);
        if (sw > 0 && k.gauge() >= 0) UiStyle.bar(g, sx, y + 18, sw, 4, k.gauge() / 100F, k.colour());
        else if (sw > 0) UiStyle.sparkline(g, sx, y + 14, sw, 12, k.spark(), RANGES[range] == 0 ? k.spark().length : RANGES[range], k.colour());
        if (in(mx, my, x, y, w, h)) tip(k.label() + ": " + k.value() + "\n" + k.tip(), mx, my);
    }

    private String delta(int[] a, int back, String unit) {
        if (a.length < 2) return "";
        int d = last(a) - ago(a, back);
        int days = Math.min(back, a.length - 1);
        return (d > 0 ? "+" : d < 0 ? "" : "±") + d + unit + " in " + days + (days == 1 ? " day" : " days");
    }

    private void card(GuiGraphics g, int x, int y, int cw, int ch, String label, String value, String note, int colour) {
        g.fill(x, y, x + cw, y + ch, Ui.ROW_ALT);
        g.renderOutline(x, y, cw, ch, Ui.EDGE_SOFT);
        g.fill(x, y, x + 2, y + ch, colour);
        g.drawString(font, Ui.clip(font, label.toUpperCase(Locale.ROOT), cw - 8), x + 5, y + 3, Ui.FAINT, false);
        g.drawString(font, Ui.clip(font, value, cw - 8), x + 5, y + 12, colour, false);
        small(g, Ui.clip(font, note, (int) ((cw - 8) / 0.75)), x + 5, y + 22, Ui.MUTED);
    }

    private void growth(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        int half = (cw - 6) / 2, chartH = (ch - 50) / 2;
        chart(g, x, y, half, chartH, "People", mx, my, new Series("All", series("pop"), BLUE), new Series("Grown", series("adults"), GREEN),
            new Series("Children", series("kids"), PINK));
        bars(g, x + half + 6, y, half, chartH, "Born and died, each day", mx, my,
            new Series("Born", series("born"), GREEN), new Series("Died", series("died"), RED));
        int y2 = y + chartH + 14;
        bars(g, x, y2, half, chartH, "Came and went, each day", mx, my,
            new Series("Came", series("moved_in"), TEAL), new Series("Left", series("moved_out"), AMBER));
        // The trades' hands over time: the five biggest.
        List<Series> trades = tradeSeries("trade_hands", 5);
        chart(g, x + half + 6, y2, half, chartH, "Hands at each trade (the five biggest)", mx, my, trades.toArray(new Series[0]));
        int ty = y2 + chartH + 14;
        int n = span();
        int[] pop = series("pop");
        int born = sumLast(series("born"), n), died = sumLast(series("died"), n), came = sumLast(series("moved_in"), n), went = sumLast(series("moved_out"), n);
        double rate = pop.length > 1 && ago(pop, n) > 0 ? (Math.pow(last(pop) / (double) ago(pop, Math.min(n, pop.length - 1)), 1.0 / Math.max(1, Math.min(n, pop.length - 1))) - 1) * 100 : 0;
        StringBuilder causes = new StringBuilder();
        CompoundTag c = data.getCompound("causes");
        for (String k : c.getAllKeys()) causes.append(causes.length() == 0 ? "" : ", ").append(k).append(' ').append(c.getInt(k));
        g.drawString(font, Ui.clip(font, "In the range: " + born + " born, " + died + " died, " + came + " came, " + went + " left; growing "
            + String.format(Locale.ROOT, "%.1f", rate) + "% a day.", cw), x, ty, Ui.INK, false);
        small(g, Ui.clip(font, "Deaths, all told: " + (causes.length() == 0 ? "none" : causes.toString()), (int) (cw / 0.75)), x, ty + 11, Ui.MUTED);
    }

    private void money(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        int half = (cw - 6) / 2, chartH = (ch - 30) / 2;
        int[] in = plus(series("takings"), series("sold"), series("tithe"), series("rent"), series("house_sales"), series("tax"),
            series("town_spent"));
        int[] outs = plus(series("wages"), series("spent"));
        chart(g, x, y, half, chartH, "Made, earned and paid out, a day", mx, my, new Series("Made", series("output"), GREEN),
            new Series("Money in", in, BLUE), new Series("Paid out", outs, RED));
        chart(g, x + half + 6, y, half, chartH, "Treasury, purses and worth", mx, my, new Series("Treasury", series("coins"), AMBER),
            new Series("Purses", series("purses"), PURPLE), new Series("Worth", series("worth"), TEAL));
        int y2 = y + chartH + 14;
        // Once the town has a bank, its books take the place of the in-and-out bars (the chart above has both lines).
        CompoundTag bank = data.getCompound("bank");
        if (bank.getBoolean("stands")) bankPanel(g, x, y2 - 2, half, chartH + 2, mx, my, bank);
        else bars(g, x, y2, half, chartH, "Money in against money out", mx, my, new Series("In", in, BLUE), new Series("Out", outs, RED));
        // What it made, by kind, over the range.
        String[] kinds = { "out_food", "out_timber", "out_stone", "out_ore", "out_animal", "out_craft", "out_plant" };
        String[] names = { "Food", "Timber", "Stone", "Ore and metal", "Wool, hides, honey", "Crafts", "Plants" };
        int n = span();
        int[] tot = new int[kinds.length];
        int all = 0;
        for (int i = 0; i < kinds.length; i++) { tot[i] = sumLast(series(kinds[i]), n); all += tot[i]; }
        int bx = x + half + 6, by = y2;
        Ui.section(g, font, "What it made, by kind (" + RANGE_NAMES[range] + ")", bx, by, half);
        by += 12;
        for (int i = 0; i < kinds.length; i++) {
            float frac = all == 0 ? 0 : tot[i] / (float) all;
            g.drawString(font, names[i], bx, by, Ui.INK, false);
            Ui.bar(g, bx + 92, by, half - 92 - 60, 8, frac, PALETTE[i % PALETTE.length]);
            Ui.right(g, font, tot[i] + "c " + Math.round(frac * 100) + "%", bx + half, by, Ui.MUTED);
            by += 12;
        }
        int takings = sumLast(series("takings"), n), sold = sumLast(series("sold"), n), tithe = sumLast(series("tithe"), n),
            wages = sumLast(series("wages"), n), spent = sumLast(series("spent"), n), rent = sumLast(series("rent"), n),
            houses = sumLast(series("house_sales"), n), tax = sumLast(series("tax"), n), town = sumLast(series("town_spent"), n);
        by += 2;
        small(g, Ui.clip(font, "In: " + takings + " from the work, " + sold + " sold, " + tax + " tax, " + tithe + " tithe, " + rent + " rent, "
            + houses + " houses sold, " + town + " spent in town.", (int) (half / 0.75)), bx, by, Ui.MUTED);
        small(g, Ui.clip(font, "Out: " + wages + " in wages" + (tax > 0 ? " (" + tax + " of it kept back in tax)" : "") + ", " + spent + " bought in. Net "
            + (takings + sold + tax + tithe + rent + houses + town - wages - spent) + ".", (int) (half / 0.75)), bx, by + 9, Ui.MUTED);
        if (!bank.getBoolean("stands") && by + 27 < y + ch) {
            small(g, Ui.clip(font, "No bank yet: a town of " + bank.getInt("from") + " in the Iron Age builds one, to keep its savings and lend toward houses.",
                (int) (half / 0.75)), bx, by + 18, Ui.FAINT);
        }
        // [batchA] The poor box (PoorBox): what is in it, what went in this week and from how many, what came out for rent and bread.
        CompoundTag box = data.getCompound("care").getCompound("poorbox");
        int boxY = by + (bank.getBoolean("stands") ? 18 : 27);
        if (box.contains("coins") && boxY + 18 < y + ch) {
            String line = !box.getBoolean("stands") ? "The poor box: none yet (it goes in the meeting hall, or the chapel)."
                : "The poor box in " + box.getString("where") + ": " + box.getInt("coins") + "c in it. This week " + box.getInt("week_in")
                    + "c from " + box.getInt("week_givers") + " well-off folk; out " + box.getInt("week_rent") + "c toward rent, "
                    + box.getInt("week_loaves") + (box.getInt("week_loaves") == 1 ? " loaf" : " loaves") + " (" + box.getInt("week_bread")
                    + "c) for the hard-up.";
            int ly = boxY;
            for (FormattedCharSequence l : TextCache.split(font, line, (int) (half / 0.75))) {
                if (ly > y + ch - 8) break;
                small(g, l, bx, ly, Ui.MUTED);
                ly += 9;
            }
        }
    }

    /**
     * The bank, on the Money page (Bank.report): the vault, what is on deposit, what is lent out and
     * what is kept back; the week's interest earned and paid, and the treasury's share; and every
     * mortgage, a row each — what is owed, the week's payment, the weeks to go, and any payments missed
     * (the mouse over a row for the whole of it).
     */
    private void bankPanel(GuiGraphics g, int x, int y, int w, int h, int mx, int my, CompoundTag bank) {
        String banker = bank.getString("banker");
        Ui.section(g, font, "The bank" + (!bank.getBoolean("open") ? " (not yet open)" : banker.isEmpty() ? " (no banker yet)"
            : ", kept by " + banker), x, y, w);
        int ty = y + 11;
        String[][] figs = { { "Vault", bank.getInt("cash") + "c" }, { "On deposit", bank.getInt("deposits") + "c" },
            { "Lent out", bank.getInt("loans_out") + "c" }, { "Kept back", bank.getInt("reserve") + "c" } };
        int[] inks = { AMBER, TEAL, PURPLE, GREY };
        int fw = w / figs.length;
        for (int i = 0; i < figs.length; i++) {
            small(g, figs[i][0].toUpperCase(Locale.ROOT), x + i * fw, ty, Ui.FAINT);
            g.drawString(font, Ui.clip(font, figs[i][1], fw - 4), x + i * fw, ty + 7, inks[i], false);
        }
        ty += 18;
        small(g, Ui.clip(font, "This week: " + bank.getInt("week_earned") + "c earned on its loans, " + bank.getInt("week_paid") + " paid to savers, "
            + bank.getInt("week_treasury") + " to the treasury · last week " + bank.getInt("last_earned") + " / " + bank.getInt("last_paid") + " / "
            + bank.getInt("last_treasury") + (bank.getInt("last_written") > 0 ? ", " + bank.getInt("last_written") + " written off" : ""),
            (int) (w / 0.75)), x, ty, Ui.MUTED);
        ty += 8;
        String wants = bank.getString("wants");
        small(g, Ui.clip(font, bank.getInt("savers") + " savers at " + String.format(Locale.ROOT, "%.0f", bank.getInt("deposit_bp") / 100.0) + "% a week, loans at "
            + String.format(Locale.ROOT, "%.0f", bank.getInt("loan_bp") / 100.0) + "%; free to lend " + bank.getInt("lendable") + "c; next round day "
            + bank.getLong("next_round") + (wants.isEmpty() ? "" : "; the banker wants " + wants), (int) (w / 0.75)), x, ty, Ui.MUTED);
        ty += 10;
        String[] heads = { "Mortgage", "Owes", "A week", "Left", "Payments" };
        int[] cols = { 0, w * 44 / 100, w * 58 / 100, w * 71 / 100, w * 81 / 100 };
        heads(g, heads, cols, x, ty);   // [ui] each head kept to its column
        ty += 9;
        List<CompoundTag> loans = new ArrayList<>();
        ListTag ll = bank.getList("loans", Tag.TAG_COMPOUND);
        for (int i = 0; i < ll.size(); i++) loans.add(ll.getCompound(i));
        loans.sort(Comparator.comparingInt((CompoundTag r) -> -r.getInt("missed")).thenComparingInt(r -> -r.getInt("owed")));
        int fit = Math.max(1, (y + h - ty) / 9);
        int shown = loans.size() > fit ? Math.max(0, fit - 1) : loans.size();      // the last row says how many more
        for (int i = 0; i < shown; i++) {
            CompoundTag r = loans.get(i);
            boolean over = mx >= x && mx < x + w && my >= ty - 1 && my < ty + 8;
            g.fill(x, ty - 1, x + w, ty + 8, over ? Ui.HI : i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
            int missed = r.getInt("missed");
            int c = missed >= 2 ? RED : missed == 1 ? AMBER : GREEN;
            g.fill(x, ty - 1, x + 2, ty + 8, c);
            small(g, Ui.clip(font, r.getString("household") + (r.getBoolean("player") ? " (a player)" : ""), (int) ((cols[1] - 6) / 0.75)), x + 4, ty, Ui.INK);
            small(g, r.getInt("owed") + "c", x + cols[1], ty, Ui.INK);
            small(g, r.getInt("weekly") + "c", x + cols[2], ty, Ui.INK);
            small(g, r.getInt("weeks_left") + " wk", x + cols[3], ty, Ui.INK);
            small(g, Ui.clip(font, missed > 0 ? missed + " missed" : "paying", (int) ((w - cols[4]) / 0.75)), x + cols[4], ty, c);
            if (over) {
                List<Component> tip = new ArrayList<>();
                tip.add(Component.literal(r.getString("household") + (r.getString("address").isEmpty() ? "" : " — " + r.getString("address"))));
                tip.add(Component.literal("Bought for " + r.getInt("price") + "c: " + r.getInt("down") + " down, " + r.getInt("lent") + " lent on day " + r.getLong("start")));
                tip.add(Component.literal("Owes " + r.getInt("owed") + "c (" + r.getInt("principal") + " of the loan, " + r.getInt("interest") + " interest run up)"));
                tip.add(Component.literal(r.getInt("weekly") + "c a week: " + r.getInt("weeks_paid") + " of " + r.getInt("term") + " weeks paid, about "
                    + r.getInt("weeks_left") + " to go; " + r.getInt("paid_all") + "c paid in all"));
                if (missed > 0) tip.add(Component.literal("Behind: " + r.getInt("arrears") + "c, " + missed + (missed == 1 ? " payment" : " payments")
                    + " — three behind and the bank takes the house back").withColor(0xFFE07070));
                hover = tip;
                hoverX = mx;
                hoverY = my;
            }
            ty += 9;
        }
        if (loans.isEmpty()) {
            small(g, Ui.clip(font, "No mortgages yet: a household with a fifth of a house's price saved may borrow the rest.", (int) (w / 0.75)), x, ty, Ui.MUTED);
        } else if (shown < loans.size()) {
            small(g, "and " + (loans.size() - shown) + " more: the bank's desk has them all", x + 4, ty, Ui.FAINT);
        }
    }

    // ------------------------------------------------------------------ production

    private static final String[] KINDS = { "all", "food", "timber", "stone", "ore", "animal", "craft", "plant", "other", "luxury" };
    private static final String[] KIND_WORDS = { "All", "Food", "Timber", "Stone", "Ore & metal", "Wool, hides", "Crafts", "Plants", "Other",
        "Luxuries" };
    private static final String[] PROD_HEADS = { "Item", "Yest.", "A day", "30 d", "In all", "Used", "Stock", "c a day", "" };

    /** A luxury for a home, by its name in the books (as entity/Luxuries counts them): carpets and banners of
     *  every colour, candles, paintings, glass and its panes, flower pots, lanterns, bookshelves. */
    private static boolean luxury(String id) {
        String p = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        return p.endsWith("_carpet") || p.endsWith("_banner") || p.endsWith("candle") || p.equals("painting") || p.equals("glass_pane")
            || p.equals("glass") || p.equals("flower_pot") || p.equals("lantern") || p.equals("bookshelf") || p.equals("rug")
            || p.equals("banner");
    }

    /**
     * An item's stack and its name, by its id in the books, kept: the Production and Stock pages sorted their rows by
     * name every frame, making a new stack and looking its name up in the language twice a comparison, and drew an
     * icon from a new stack a row. The stacks are only read (drawn, named); the items do not change while the game
     * runs, and the names are let go with what TextCache keeps (a new language is a reload of resources).
     */
    private static final java.util.Map<String, net.minecraft.world.item.ItemStack> STACKS = new java.util.HashMap<>();
    private static final java.util.Map<String, String> NAMES = new java.util.HashMap<>();
    private static int namesEpoch = -1;

    private static net.minecraft.world.item.ItemStack stackOf(String id) {
        net.minecraft.world.item.ItemStack got = STACKS.get(id);
        if (got != null) return got;
        if (STACKS.size() > 4096) STACKS.clear();
        got = stackNow(id);
        STACKS.put(id, got);
        return got;
    }

    private static net.minecraft.world.item.ItemStack stackNow(String id) {
        net.minecraft.resources.ResourceLocation rl = net.minecraft.resources.ResourceLocation.tryParse(id.contains(":") ? id : "minecraft:" + id);
        if (rl == null) return net.minecraft.world.item.ItemStack.EMPTY;
        return new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(rl));
    }

    private static String itemName(String id) {
        if (!TextCache.fresh()) return nameNow(id);
        if (namesEpoch != TextCache.epoch() || NAMES.size() > 4096) {
            NAMES.clear();
            namesEpoch = TextCache.epoch();
        }
        String got = NAMES.get(id);
        if (got != null) return got;
        got = nameNow(id);
        NAMES.put(id, got);
        return got;
    }

    private static String nameNow(String id) {
        net.minecraft.world.item.ItemStack s = stackOf(id);
        return s.isEmpty() ? id : s.getHoverName().getString();
    }

    /** An item's icon, at half size (a row is ten pixels). */
    private void icon(GuiGraphics g, String id, int x, int y, float scale) {
        net.minecraft.world.item.ItemStack s = stackOf(id);
        if (s.isEmpty()) return;
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1F);
        g.renderItem(s, 0, 0);
        g.pose().popPose();
    }

    private static String num(double v) {
        if (v >= 10000) return shortNum((int) Math.min(Integer.MAX_VALUE, Math.round(v)));
        if (v >= 10 || v == 0 || v == Math.rint(v)) return Long.toString(Math.round(v));
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private double worthADay(CompoundTag r) {
        return r.getInt("w7") / 7.0 * r.getInt("each100") / 100.0;
    }

    /**
     * What the village makes, item by item: every log, stone, loaf and lantern it has brought in or
     * made, yesterday, a day this week, the month, all told; what it used of it making other things,
     * what it has in the stores, what it is worth a day, and whether it is making more or less of it.
     * Pick a kind along the top, sort by any column, click an item for its own story.
     */
    private void production(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        CompoundTag p = data.getCompound("production");
        List<CompoundTag> rows = new ArrayList<>();
        ListTag l = p.getList("items", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) rows.add(l.getCompound(i));
        int[] made = p.getIntArray("made"), kinds = p.getIntArray("kinds"), worth = p.getIntArray("worth");
        int[] adults = series("adults");
        // The cards.
        int cardW = (cw - 4 * 4) / 5, cardH = 30;
        int week = Math.min(7, made.length);
        double perDay = week == 0 ? 0 : sumLast(made, week) / (double) week;
        double worthDay = week == 0 ? 0 : sumLast(worth, week) / (double) week;
        int distinct = 0;
        for (CompoundTag r : rows) if (r.getInt("w7") > 0) distinct++;
        card(g, x, y, cardW, cardH, "Made yesterday", num(last(made)), delta(made, 7, ""), GREEN);
        card(g, x + (cardW + 4), y, cardW, cardH, "A day, this week", num(perDay), "things brought in or made", BLUE);
        card(g, x + 2 * (cardW + 4), y, cardW, cardH, "Kinds of thing", Integer.toString(distinct), "made this week", PURPLE);
        card(g, x + 3 * (cardW + 4), y, cardW, cardH, "Worth a day", num(worthDay) + "c", "at the market's prices", AMBER);
        card(g, x + 4 * (cardW + 4), y, cardW, cardH, "Per grown folk", num(last(adults) == 0 ? 0 : perDay / last(adults)), "things a day each", TEAL);
        // The kinds.
        int ky = y + cardH + 4, kx = x;
        for (int i = 0; i < KINDS.length; i++) {
            String k = KINDS[i];
            boolean on = k.equals("all") ? prodKind == null : k.equals(prodKind);
            int kw = (int) (font.width(KIND_WORDS[i]) * 0.75) + 8;
            g.fill(kx, ky, kx + kw, ky + 10, on ? Ui.ROW_PICK : Ui.ROW);
            g.renderOutline(kx, ky, kw, 10, Ui.EDGE_SOFT);
            small(g, KIND_WORDS[i], kx + 4, ky + 2, on ? Ui.GOOD : Ui.MUTED);
            final String pick = k.equals("all") ? null : k;
            zones.add(new Zone(kx, ky, kx + kw, ky + 10, () -> { prodKind = pick; scroll = 0; }));
            kx += kw + 2;
        }
        // The table.
        int ty = ky + 14;
        int side = Math.max(136, cw * 30 / 100);
        int tw = cw - side - 8;
        // The name a third of the row, the seven figures evenly after it, the trend at the end.
        int nameW = tw * 33 / 100, figW = (tw - 18 - nameW) / 7;
        int[] cols = new int[8];
        for (int i = 1; i < 8; i++) cols[i] = nameW + (i - 1) * figW;
        List<CompoundTag> shown = new ArrayList<>();
        for (CompoundTag r : rows) {
            // Luxuries (Luxuries): the carpets, paintings, glass, candles, pots, lanterns, banners and bookshelves made for homes.
            boolean lux = luxury(r.getString("id"));
            if (prodKind == null || prodKind.equals(r.getString("kind")) || (prodKind.equals("luxury") && lux)) shown.add(r);
        }
        Comparator<CompoundTag> order = switch (prodSort) {
            case 0 -> Comparator.comparing((CompoundTag r) -> itemName(r.getString("id")));
            case 1 -> Comparator.comparingInt((CompoundTag r) -> r.getInt("d1"));
            case 2 -> Comparator.comparingInt((CompoundTag r) -> r.getInt("w7"));
            case 3 -> Comparator.comparingInt((CompoundTag r) -> r.getInt("m30"));
            case 4 -> Comparator.comparingLong((CompoundTag r) -> r.getLong("total"));
            case 5 -> Comparator.comparingInt((CompoundTag r) -> r.getInt("used7"));
            case 6 -> Comparator.comparingInt((CompoundTag r) -> r.getInt("on_hand"));
            case 8 -> Comparator.comparingInt((CompoundTag r) -> r.getInt("w7") - r.getInt("prev7"));
            default -> Comparator.comparingDouble(this::worthADay);
        };
        shown.sort(prodDown ? order.reversed() : order);
        for (int i = 0; i < PROD_HEADS.length; i++) {
            int cx0 = i < cols.length ? cols[i] : tw - 18;
            int cx1 = i + 1 < cols.length ? cols[i + 1] : i + 1 == cols.length ? tw - 18 : tw;
            String hd = (i == 8 ? "±" : PROD_HEADS[i]) + (i == prodSort ? (prodDown ? "▼" : "▲") : "");
            small(g, Ui.clip(font, hd, (int) ((cx1 - cx0 - 2) / 0.75)), x + cx0, ty, i == prodSort ? Ui.GOOD : Ui.FAINT);
            final int col = i;
            zones.add(new Zone(x + cx0, ty, x + cx1, ty + 9, () -> {
                if (prodSort == col) prodDown = !prodDown; else { prodSort = col; prodDown = col != 0; }
            }));
        }
        int ry = ty + 10;
        int rows_ = Math.max(1, (y + ch - 12 - ry) / 10);
        int start = Math.max(0, Math.min(scroll, Math.max(0, shown.size() - rows_)));
        for (int i = start; i < Math.min(shown.size(), start + rows_); i++) {
            CompoundTag r = shown.get(i);
            String id = r.getString("id");
            boolean picked = id.equals(prodItem);
            boolean over = mx >= x && mx < x + tw && my >= ry - 1 && my < ry + 9;
            g.fill(x - 2, ry - 1, x + tw, ry + 9, picked ? Ui.ROW_PICK : over ? Ui.HI : i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
            icon(g, id, x, ry - 1, 0.6F);
            int trend = r.getInt("w7") - r.getInt("prev7");
            String[] cells = { itemName(id), num(r.getInt("d1")), num(r.getInt("w7") / 7.0), num(r.getInt("m30")), num(r.getLong("total")),
                num(r.getInt("used7")), num(r.getInt("on_hand")), num(worthADay(r)) + "c" };
            for (int c = 0; c < cells.length; c++) {
                int colW = (c + 1 < cols.length ? cols[c + 1] : tw - 18) - cols[c] - 2 - (c == 0 ? 11 : 0);
                small(g, Ui.clip(font, cells[c], (int) (colW / 0.75)), x + cols[c] + (c == 0 ? 11 : 0), ry + 1, c == 0 ? Ui.INK : Ui.INK);
            }
            String arrow = r.getInt("prev7") == 0 && r.getInt("w7") > 0 ? "new" : trend > 0 ? "▲" : trend < 0 ? "▼" : "=";
            small(g, arrow, x + tw - 16, ry + 1, trend > 0 ? Ui.GOOD : trend < 0 ? Ui.BAD : Ui.FAINT);
            zones.add(new Zone(x, ry - 1, x + tw, ry + 9, () -> prodItem = id.equals(prodItem) ? null : id));
            ry += 10;
        }
        if (shown.isEmpty()) small(g, "Nothing of this kind made yet: the books are written each morning.", x, ry + 2, Ui.MUTED);
        small(g, Ui.clip(font, shown.size() + " things · click a heading to sort, an item for its story" + (shown.size() > rows_ ? " · scroll for more" : ""),
            (int) (tw / 0.75)), x, y + ch - 9, Ui.FAINT);
        // The side: the item picked, or the whole; and the leader's reading.
        int sx = x + tw + 8, sy = ty;
        CompoundTag pick = null;
        for (CompoundTag r : rows) if (r.getString("id").equals(prodItem)) pick = r;
        int chartH = Math.max(50, (y + ch - sy) / 2 - 4);
        if (pick != null) {
            String id = pick.getString("id");
            icon(g, id, sx, sy - 2, 1F);
            g.drawString(font, Ui.clip(font, itemName(id), side - 20), sx + 18, sy + 2, Ui.INK, false);
            sy += 16;
            String[] facts = {
                "Made by: " + (pick.getString("by").isEmpty() ? "brought in" : pick.getString("by")),
                num(pick.getInt("w7") / 7.0) + " a day this week, " + num(pick.getInt("prev7") / 7.0) + " the week before",
                num(pick.getLong("total")) + " made in all, " + num(pick.getLong("used_total")) + " used making other things",
                num(pick.getInt("on_hand")) + " in the stores" + (pick.getInt("w7") > 0 && pick.getInt("used7") > pick.getInt("w7")
                    ? " — used faster than made" : ""),
                "Worth " + num(pick.getInt("each100") / 100.0) + "c each, " + num(worthADay(pick)) + "c a day" };
            for (String f : facts) {
                small(g, Ui.clip(font, f, (int) (side / 0.75)), sx, sy, Ui.MUTED);
                sy += 9;
            }
            sy += 2;
            chart(g, sx, sy, side, chartH, "Made a day", mx, my, new Series(itemName(id), pick.getIntArray("series"), GREEN));
        } else {
            chart(g, sx, sy, side, chartH, "Things made a day, and their worth", mx, my, new Series("Made", made, GREEN),
                new Series("Worth", worth, AMBER), new Series("Kinds", kinds, PURPLE));
        }
        sy += chartH + 12;
        Ui.section(g, font, "What the leader reads from it", sx, sy, side);
        sy += 12;
        List<String> reading = new ArrayList<>();
        ListTag rl = p.getList("reading", Tag.TAG_STRING);
        for (int i = 0; i < rl.size(); i++) reading.add(rl.getString(i));
        if (reading.isEmpty()) { small(g, "Nothing short: it makes what it needs.", sx, sy, Ui.GOOD); sy += 9; }
        for (String line : reading) {
            for (FormattedCharSequence part : TextCache.split(font, "· " + line, (int) (side / 0.75))) {
                if (sy > y + ch - 9) break;
                small(g, part, sx, sy, line.contains("none at all") ? Ui.BAD : line.contains("more hands") ? Ui.WARN : Ui.INK);
                sy += 9;
            }
        }
    }

    // ------------------------------------------------------------------ [econ-prices] the prices

    private static final String[] PRICE_HEADS = { "Good", "Today", "Usual", "", "Week", "Stock", "Made a day", "Wanted a day", "Why" };
    /** [ui] The same, short, for a narrow page. */
    private static final String[] PRICE_HEADS_SHORT = { "Good", "Today", "Usual", "", "Week", "Stock", "Made", "Wanted", "Why" };

    /** [market] The gap between rows of cards on a page. */
    private static final int CARD_GAP = 4;

    /**
     * [market] The Prices page's second row: the coin in the treasury (and how many days' wages it is), in the folk's
     * purses, the town's spread, and its upkeep. Returns the row's bottom; an older server's report (no coin in it)
     * draws nothing and returns {@code y - CARD_GAP}.
     */
    private int moneyCards(GuiGraphics g, CompoundTag p, int x, int y, int cardW, int cardH) {
        if (!p.contains("treasury")) return y - CARD_GAP;
        int treasury = p.getInt("treasury"), bill = Math.max(1, p.getInt("bill"));
        int days = treasury / bill;
        card(g, x, y, cardW, cardH, "Treasury", treasury + "c", days + (days == 1 ? " day's" : " days'") + " wages",
            treasury <= 0 ? RED : days < 2 ? AMBER : GREEN);
        card(g, x + cardW + CARD_GAP, y, cardW, cardH, "In purses", p.getInt("purses") + "c", "the folk's own coin", BLUE);
        card(g, x + 2 * (cardW + CARD_GAP), y, cardW, cardH, "The town's spread",
            String.format(Locale.ROOT, "asks +%d%%", p.getInt("ask100") - 100),
            String.format(Locale.ROOT, "pays %d%%, sells at %d%% at least", p.getInt("bid100"), p.getInt("floor100")), BLUE);
        int upkeep = p.getInt("upkeep");
        card(g, x + 3 * (cardW + CARD_GAP), y, cardW, cardH, "Upkeep", upkeep + "c",
            upkeep > 0 ? "on what it holds over " + com.jrpetty.mcassistant.entity.Market.UPKEEP_OVER_DAYS + " days' pay" : "nothing: no hoard to keep up", upkeep > 0 ? AMBER : GREEN);
        return y + cardH;
    }

    /**
     * The town's prices (entity/PriceIndex, Purchases): the cost of living against the lowest wage, the folk on the
     * slate, what the folk thought too dear and what they bought more of for being cheap, the week's big moves; then a
     * row a thing: today's price against its usual worth (the bar: where it stands between half and three times
     * its worth), which way it is going, the week's move, what is on hand, made and wanted a day, and why it moved.
     */
    private void prices(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        CompoundTag p = data.getCompound("prices");
        if (p.isEmpty()) {
            g.drawString(font, "No prices in the books yet.", x, y, Ui.MUTED, false);
            return;
        }
        int cardW = (cw - 3 * 4) / 4, cardH = 28;
        double living = p.getInt("living100") / 100.0;
        int lowest = p.getInt("lowest");
        boolean fits = living <= lowest;
        card(g, x, y, cardW, cardH, "Cost of living", String.format(Locale.ROOT, "%.2fc a day", living),
            String.format(Locale.ROOT, "two meals at %.2fc, rent %dc", p.getInt("meal100") / 100.0, p.getInt("rent")), fits ? GREEN : RED);
        card(g, x + cardW + 4, y, cardW, cardH, "Lowest wage", lowest + "c a day", fits ? "it covers the living" : "short of the living",
            fits ? GREEN : RED);
        card(g, x + 2 * (cardW + 4), y, cardW, cardH, "On the slate", p.getInt("slateCoins") + "c",
            p.getInt("slateFolk") + (p.getInt("slateFolk") == 1 ? " folk owes" : " folk owe") + ", paid from wages", p.getInt("slateFolk") > 0 ? AMBER : GREEN);
        card(g, x + 3 * (cardW + 4), y, cardW, cardH, "Too dear · cheap", p.getInt("refused") + " · " + p.getInt("bargains"),
            "left on the shelf · bought extra", p.getInt("refused") > p.getInt("bargains") ? AMBER : BLUE);
        int ty = moneyCards(g, p, x, y + cardH + CARD_GAP, cardW, cardH) + 5, wrap = (int) (cw / 0.75);
        List<String> notes = new ArrayList<>();
        if (p.getLong("day") < 0) notes.add("Not reckoned yet: everything sells at its usual worth until the town's first morning.");
        if (!p.getBoolean("open")) notes.add("No shop open yet: the folk take what they need for themselves from the stores, free.");
        if (!p.getString("alarm").isEmpty()) notes.add("!The living wage: " + p.getString("alarm") + ".");
        if (!p.getString("refusedWhat").isEmpty()) notes.add("Too dear for the folk yesterday: " + p.getString("refusedWhat") + ".");
        if (!p.getString("bargainWhat").isEmpty()) notes.add("Bought more of for being cheap: " + p.getString("bargainWhat") + ".");
        if (!p.getString("fleet").isEmpty()) notes.add(p.getString("fleet") + ".");   // [fleet] the fish market's catch and prices
        if (!p.getString("lean").isEmpty()) notes.add(p.getString("lean"));               // [market] production follows prices
        ListTag moves = p.getList("moves", Tag.TAG_STRING);
        for (int i = 0; i < moves.size(); i++) notes.add("~" + moves.getString(i) + ".");
        // [ui] The notes leave room for the table's head and three rows over the foot line, the rest said in one line.
        int noteRoom = Math.max(1, (y + ch - 10 - ty - 10 - 30) / 10);
        if (notes.size() > noteRoom) {
            int more = notes.size() - noteRoom + 1;
            notes = new ArrayList<>(notes.subList(0, noteRoom - 1));
            notes.add("~and " + more + " more price moves (the mouse over a good for its own)");
        }
        for (String n : notes) {
            int colour = n.startsWith("!") ? Ui.BAD : n.startsWith("~") ? PURPLE : Ui.MUTED;
            small(g, Ui.clip(font, n.startsWith("!") || n.startsWith("~") ? n.substring(1) : n, wrap), x, ty, colour);
            ty += 10;
        }
        int[] cols = { 0, cw * 22 / 100, cw * 31 / 100, cw * 40 / 100, cw * 44 / 100, cw * 52 / 100, cw * 60 / 100, cw * 70 / 100, cw * 81 / 100 };
        for (int i = 0; i < PRICE_HEADS.length; i++) {                  // [ui] short heads on a narrow page, each kept to its column
            String head = cw < 520 ? PRICE_HEADS_SHORT[i] : PRICE_HEADS[i];
            int room = (i + 1 < cols.length ? cols[i + 1] : cw) - cols[i] - 2;
            small(g, Ui.clip(font, head, (int) (room / 0.75)), x + cols[i], ty, Ui.FAINT);
        }
        ty += 10;
        ListTag rows = p.getList("goods", Tag.TAG_COMPOUND);
        int rowsFit = Math.max(1, (y + ch - 10 - ty) / 10);
        int start = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - rowsFit)));
        for (int i = start; i < Math.min(rows.size(), start + rowsFit); i++) {
            CompoundTag r = rows.getCompound(i);
            boolean over = mx >= x && mx < x + cw && my >= ty - 1 && my < ty + 9;
            g.fill(x - 2, ty - 1, x + cw, ty + 9, over ? Ui.HI : i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
            icon(g, r.getString("item"), x, ty - 1, 0.6F);
            small(g, Ui.clip(font, r.getString("name"), (int) ((cols[1] - 14) / 0.75)), x + 11, ty + 1, Ui.INK);
            int factor = r.getInt("factor100");
            int dear = factor >= 115 ? RED : factor <= 87 ? GREEN : Ui.INK;
            small(g, String.format(Locale.ROOT, "%.2fc", r.getInt("each100") / 100.0), x + cols[1], ty + 1, dear);
            small(g, String.format(Locale.ROOT, "%.2f", r.getInt("usual100") / 100.0), x + cols[2], ty + 1, Ui.MUTED);
            int trend = r.getInt("trend");
            small(g, trend > 0 ? "\u2191" : trend < 0 ? "\u2193" : "\u2192", x + cols[3], ty + 1, trend > 0 ? RED : trend < 0 ? GREEN : Ui.FAINT);
            int week = r.getInt("week");
            small(g, week == 0 ? "—" : (week > 0 ? "+" : "") + week + "%", x + cols[4], ty + 1, week >= 25 ? RED : week <= -25 ? GREEN : Ui.MUTED);
            small(g, num(r.getInt("stock")), x + cols[5], ty + 1, Ui.INK);
            small(g, num(r.getInt("made10") / 10.0), x + cols[6], ty + 1, Ui.INK);
            small(g, num(r.getInt("wanted10") / 10.0), x + cols[7], ty + 1, Ui.INK);
            String why = r.getInt("refused") > 0 ? r.getInt("refused") + " refused" + (r.getString("why").isEmpty() ? "" : "; " + r.getString("why"))
                : r.getString("why");
            small(g, Ui.clip(font, why, (int) ((cw - cols[8]) / 0.75)), x + cols[8], ty + 1, r.getInt("refused") > 0 ? Ui.WARN : Ui.MUTED);
            if (over) {
                List<Component> tip = new ArrayList<>();
                tip.add(Component.literal(r.getString("name") + String.format(Locale.ROOT, ": %.2fc today, %.2fc its usual worth (%d%%)",
                    r.getInt("each100") / 100.0, r.getInt("usual100") / 100.0, factor)));
                tip.add(Component.literal("Heading for " + r.getInt("target100") + "% of its worth; " + (week == 0 ? "no week's change yet"
                    : (week > 0 ? "up " : "down ") + Math.abs(week) + "% on the week")));
                tip.add(Component.literal("Supply: " + r.getInt("stock") + " on hand, " + num(r.getInt("made10") / 10.0) + " made a day"));
                tip.add(Component.literal("Demand: " + num(r.getInt("wanted10") / 10.0) + " wanted a day; yesterday " + r.getInt("missed")
                    + " wanted and not there, " + r.getInt("refused") + " too dear, " + r.getInt("bargains") + " bought extra for cheapness"));
                if (r.contains("ask100")) tip.add(Component.literal(String.format(Locale.ROOT,   // [market] the one spread
                    "The town asks %.2fc a piece and pays %.2fc", r.getInt("ask100") / 100.0, r.getInt("bid100") / 100.0)));
                hover = tip;
                hoverX = mx;
                hoverY = my;
            }
            ty += 10;
        }
        if (rows.isEmpty()) small(g, "Nothing priced yet.", x, ty, Ui.MUTED);
        small(g, Ui.clip(font, "Supply (the stores, the shop, the day's making) against demand (sold, wanted, too dear) · the mouse over a row"
            + (rows.size() > rowsFit ? " · scroll for more" : ""), wrap), x, y + ch - 9, Ui.FAINT);
    }

    // ------------------------------------------------------------------ the shops

    private static final String[] SHOP_HEADS = { "Ware", "Stock / target", "Sold 7d", "Missed", "Made 7d", "Price", "Cost", "Note" };
    /** [ui] The same, short, for a narrow page. */
    private static final String[] SHOP_HEADS_SHORT = { "Ware", "Stock/target", "Sold", "Miss", "Made", "Price", "Cost", "Note" };

    /**
     * The village's sellers and their books: the shop, the café, the tavern, the market and the
     * stores' counter. For each, who keeps it, whether it is open, what it sold and took this week and
     * what it made; and every ware: what it has against what it means to keep (the target follows
     * what sells), sold, asked for and missed, made, its price (and any markdown on slow stock), what
     * one costs to make, and what it is short of to make more.
     */
    private void shops(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        CompoundTag rep = data.getCompound("shops");
        List<CompoundTag> sellers = new ArrayList<>();
        ListTag sl = rep.getList("sellers", Tag.TAG_COMPOUND);
        for (int i = 0; i < sl.size(); i++) sellers.add(sl.getCompound(i));
        // The players' stalls on the square (PlayerStalls), a seller of their own after the village's.
        ListTag stalls = rep.getList("stalls", Tag.TAG_COMPOUND);
        if (!stalls.isEmpty()) {
            CompoundTag players = new CompoundTag();
            players.putString("id", "players");
            players.putString("name", "players' stalls");
            players.putBoolean("built", true);
            sellers.add(players);
        }
        // [uses16] What the town needs now (ItemUses): what its folk, households, firms and departments would buy, and pay.
        ListTag needList = rep.getList("needs", Tag.TAG_COMPOUND);
        if (!needList.isEmpty()) {
            CompoundTag nd = new CompoundTag();
            nd.putString("id", "needs");
            nd.putString("name", "what the town needs");
            nd.putBoolean("built", true);
            sellers.add(nd);
        }
        if (sellers.isEmpty()) {
            g.drawString(font, "No shop, café, tavern or market stands yet.", x, y, Ui.MUTED, false);
            return;
        }
        CompoundTag pick = null;
        for (CompoundTag t : sellers) if (t.getString("id").equals(shopSeller)) pick = t;
        if (pick == null) for (CompoundTag t : sellers) if (t.getBoolean("built")) { pick = t; break; }
        if (pick == null) pick = sellers.get(0);
        // The sellers, along the top.
        int kx = x;
        boolean workshop = "workshop".equals(shopSeller);
        // [ui] Too many for the row with their "(none yet)": the ones not built say it by their faint ink alone.
        int want = 0;
        for (CompoundTag t : sellers) want += (int) (font.width(capital(t.getString("name")) + (t.getBoolean("built") ? "" : " (none yet)")) * 0.75) + 13;
        if (!data.getCompound("workshop").isEmpty()) want += (int) (font.width("The shop's workshop (no shop yet)") * 0.75) + 13;
        boolean tight = want > cw;
        for (CompoundTag t : sellers) {
            String label = capital(t.getString("name")) + (t.getBoolean("built") || tight ? "" : " (none yet)");
            int kw = (int) (font.width(label) * 0.75) + 10;
            if (kx > x && kx + kw > x + cw) { kx = x; y += 13; ch -= 13; }   // [ui29] a second row, not off the page
            boolean on = t == pick && !workshop;
            g.fill(kx, y, kx + kw, y + 11, on ? Ui.ROW_PICK : Ui.ROW);
            g.renderOutline(kx, y, kw, 11, Ui.EDGE_SOFT);
            small(g, label, kx + 5, y + 2, on ? Ui.GOOD : t.getBoolean("built") ? Ui.INK : Ui.FAINT);
            final String id = t.getString("id");
            zones.add(new Zone(kx, y, kx + kw, y + 11, () -> { shopSeller = id; scroll = 0; }));
            kx += kw + 3;
        }
        // The shop's workshop (Workshop): its makers, its order book and what the age lets it make, a tab of its own.
        CompoundTag ws = data.getCompound("workshop");
        if (!ws.isEmpty()) {
            String label = (tight ? "Workshop" : "The shop's workshop") + (ws.getBoolean("built") || tight ? "" : " (no shop yet)");
            int kw = (int) (font.width(label) * 0.75) + 10;
            if (kx > x && kx + kw > x + cw) { kx = x; y += 13; ch -= 13; }   // [ui29]
            g.fill(kx, y, kx + kw, y + 11, workshop ? Ui.ROW_PICK : Ui.ROW);
            g.renderOutline(kx, y, kw, 11, Ui.EDGE_SOFT);
            small(g, label, kx + 5, y + 2, workshop ? Ui.GOOD : ws.getBoolean("built") ? Ui.INK : Ui.FAINT);
            zones.add(new Zone(kx, y, kx + kw, y + 11, () -> { shopSeller = "workshop"; scroll = 0; }));
            if (workshop) {
                workshop(g, x, y + 15, cw, ch - 15, mx, my, ws);
                return;
            }
        }
        if (rep.getBoolean("marketDay")) small(g, "Market day today", x + cw - (int) (font.width("Market day today") * 0.75), y + 2, Ui.GOOD);
        if (pick.getString("id").equals("players")) {
            playerStalls(g, x, y + 15, cw, ch - 15, mx, my, stalls);
            return;
        }
        if (pick.getString("id").equals("needs")) {
            townNeeds(g, x, y + 15, cw, ch - 15, mx, my, needList);
            return;
        }
        // The seller's week.
        int sy = y + 15;
        int cardW = (cw - 3 * 4) / 4, cardH = 28;
        card(g, x, sy, cardW, cardH, "Kept by", pick.getString("keeper").isEmpty() ? "nobody" : pick.getString("keeper"),
            pick.getBoolean("open") ? "open" : pick.getBoolean("built") ? "shut: nobody to keep it" : "not built yet", pick.getBoolean("open") ? GREEN : RED);
        card(g, x + cardW + 4, sy, cardW, cardH, "Sold this week", num(pick.getInt("sold7")), pick.getInt("soldToday") + " today", BLUE);
        card(g, x + 2 * (cardW + 4), sy, cardW, cardH, "Taken this week", pick.getInt("coin7") + "c", "at the counter", AMBER);
        card(g, x + 3 * (cardW + 4), sy, cardW, cardH, "Made this week", pick.getBoolean("makes") ? num(pick.getInt("made7")) : "—",
            pick.getBoolean("makes") ? pick.getInt("madeToday") + " today" : "sells what others make", PURPLE);
        int ty = sy + cardH + 6;
        if (pick.getString("id").equals("shop")) {
            // Luxuries for homes: made this week (the town's production), sold at this counter, bought by the folk.
            int made = 0, sold = 0, coin = 0;
            ListTag made7 = data.getCompound("production").getList("items", Tag.TAG_COMPOUND);
            for (int i = 0; i < made7.size(); i++) if (luxury(made7.getCompound(i).getString("id"))) made += made7.getCompound(i).getInt("w7");
            ListTag wl0 = pick.getList("wares", Tag.TAG_COMPOUND);
            for (int i = 0; i < wl0.size(); i++) {
                CompoundTag r = wl0.getCompound(i);
                if (!luxury(r.getString("item")) && !luxury(r.getString("id"))) continue;
                sold += r.getInt("sold7");
                coin += r.getInt("coin7");
            }
            CompoundTag decor = data.getCompound("decor");
            String lux = "Luxuries this week: " + made + " made, " + sold + " sold here for " + coin + "c; the folk bought "
                + decor.getInt("bought7") + " for their homes (" + decor.getInt("coin7") + "c)";
            small(g, Ui.clip(font, lux, (int) (cw / 0.75)), x, ty, PURPLE);
            ty += 10;
        }
        ListTag shorts = pick.getList("short", Tag.TAG_STRING);
        if (shorts.size() > 0) {
            StringBuilder sb = new StringBuilder("Short of: ");
            for (int i = 0; i < shorts.size(); i++) sb.append(i == 0 ? "" : "; ").append(shorts.getString(i));
            small(g, Ui.clip(font, sb.toString(), (int) (cw / 0.75)), x, ty, Ui.WARN);
            ty += 10;
        }
        // The wares.
        int[] cols = { 0, cw * 24 / 100, cw * 44 / 100, cw * 52 / 100, cw * 60 / 100, cw * 68 / 100, cw * 77 / 100, cw * 84 / 100 };
        for (int i = 0; i < SHOP_HEADS.length; i++) {                   // [ui] short heads on a narrow page, never run together
            String head = cw < 520 ? SHOP_HEADS_SHORT[i] : SHOP_HEADS[i];
            int room = (i + 1 < cols.length ? cols[i + 1] : cw) - cols[i] - 2;
            small(g, Ui.clip(font, head, (int) (room / 0.75)), x + cols[i], ty, Ui.FAINT);
        }
        ty += 10;
        List<CompoundTag> wares = new ArrayList<>();
        ListTag wl = pick.getList("wares", Tag.TAG_COMPOUND);
        for (int i = 0; i < wl.size(); i++) wares.add(wl.getCompound(i));
        wares.sort(Comparator.comparingInt((CompoundTag r) -> -r.getInt("sold7")).thenComparing(r -> r.getString("name")));
        int rowsFit = Math.max(1, (y + ch - 10 - ty) / 10);
        int start = Math.max(0, Math.min(scroll, Math.max(0, wares.size() - rowsFit)));
        for (int i = start; i < Math.min(wares.size(), start + rowsFit); i++) {
            CompoundTag r = wares.get(i);
            boolean over = mx >= x && mx < x + cw && my >= ty - 1 && my < ty + 9;
            g.fill(x - 2, ty - 1, x + cw, ty + 9, over ? Ui.HI : i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
            icon(g, r.getString("item"), x, ty - 1, 0.6F);
            small(g, Ui.clip(font, r.getString("name"), (int) ((cols[1] - 14) / 0.75)), x + 11, ty + 1, Ui.INK);
            int have = r.getInt("onHand"), target = Math.max(1, r.getInt("target"));
            int bw = cols[2] - cols[1] - 44;
            float frac = Math.min(1f, have / (float) target);
            Ui.bar(g, x + cols[1], ty + 1, bw, 6, frac, frac >= 1f ? GREEN : frac >= 0.5f ? AMBER : RED);
            small(g, have + " / " + r.getInt("target"), x + cols[1] + bw + 3, ty + 1, Ui.MUTED);
            small(g, num(r.getInt("sold7")), x + cols[2], ty + 1, Ui.INK);
            small(g, num(r.getInt("missed7")), x + cols[3], ty + 1, r.getInt("missed7") > 0 ? Ui.BAD : Ui.FAINT);
            small(g, num(r.getInt("made7")), x + cols[4], ty + 1, Ui.INK);
            String price = r.getInt("price") + "c" + (r.getInt("markdown") > 0 ? " -" + r.getInt("markdown") + "%" : "");
            small(g, price, x + cols[5], ty + 1, r.getInt("markdown") > 0 ? Ui.WARN : Ui.INK);
            small(g, num(r.getDouble("cost")) + "c", x + cols[6], ty + 1, Ui.MUTED);
            String note = !r.getString("short").isEmpty() ? "short: " + r.getString("short") : r.getString("status");
            small(g, Ui.clip(font, note, (int) ((cw - cols[7]) / 0.75)), x + cols[7], ty + 1, !r.getString("short").isEmpty() ? Ui.WARN : Ui.MUTED);
            if (over) {
                List<Component> tip = new ArrayList<>();
                tip.add(Component.literal(r.getString("name")));
                tip.add(Component.literal("On hand " + have + ", keeps " + r.getInt("target") + " (usually " + r.getInt("usual") + ", between "
                    + r.getInt("fewest") + " and " + r.getInt("most") + ")"));
                tip.add(Component.literal("Sold " + r.getInt("soldToday") + " today, " + r.getInt("soldYesterday") + " yesterday, " + r.getInt("sold7")
                    + " this week; missed " + r.getInt("missed7")));
                if (!r.getString("how").isEmpty()) tip.add(Component.literal("Made by " + r.getString("maker") + ": " + r.getString("how")));
                if (!r.getString("short").isEmpty()) tip.add(Component.literal("Short of " + r.getString("short")));
                hover = tip;
                hoverX = mx;
                hoverY = my;
            }
            ty += 10;
        }
        if (wares.isEmpty()) small(g, "Nothing on its books yet.", x, ty, Ui.MUTED);
        small(g, Ui.clip(font, wares.size() + " wares · the stock it keeps follows what sells · the mouse over a ware for its books"
            + (wares.size() > rowsFit ? " · scroll for more" : ""), (int) (cw / 0.75)), x, y + ch - 9, Ui.FAINT);
    }

    /**
     * [uses16] What the town needs now (entity/ItemUses): each thing its folk, households, firms and departments have a real
     * use for, how many folk want it and how many in all, the most one would pay for one, and why: what a player's stall or
     * shop would sell. The mouse over a row for who, and how pressing.
     */
    private void townNeeds(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my, ListTag list) {
        small(g, Ui.clip(font, "What the folk would buy now, and pay: stock a stall or a shop with these and they'll come for them.", (int) (cw / 0.75)), x, y, Ui.MUTED);
        int ty = y + 12;
        String[] heads = { "Thing", "For", "Folk", "How many", "Pays up to", "Why" };
        int[] cols = { 0, cw * 26 / 100, cw * 40 / 100, cw * 47 / 100, cw * 56 / 100, cw * 66 / 100 };
        heads(g, heads, cols, x, ty);
        ty += 10;
        int rowsFit = Math.max(1, (y + ch - 10 - ty) / 10);
        int start = Math.max(0, Math.min(scroll, Math.max(0, list.size() - rowsFit)));
        for (int i = start; i < Math.min(list.size(), start + rowsFit); i++) {
            CompoundTag r = list.getCompound(i);
            boolean over = mx >= x && mx < x + cw && my >= ty - 1 && my < ty + 9;
            g.fill(x - 2, ty - 1, x + cw, ty + 9, over ? Ui.HI : i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
            icon(g, r.getString("item"), x, ty - 1, 0.6F);
            small(g, Ui.clip(font, capital(r.getString("name")), (int) ((cols[1] - 14) / 0.75)), x + 11, ty + 1, Ui.INK);
            small(g, Ui.clip(font, r.getString("kind"), (int) ((cols[2] - cols[1] - 2) / 0.75)), x + cols[1], ty + 1, Ui.MUTED);
            small(g, num(r.getInt("folk")), x + cols[2], ty + 1, Ui.INK);
            small(g, num(r.getInt("qty")), x + cols[3], ty + 1, Ui.INK);
            small(g, r.getInt("most") + "c each", x + cols[4], ty + 1, GREEN);
            small(g, Ui.clip(font, r.getString("why"), (int) ((cw - cols[5]) / 0.75)), x + cols[5], ty + 1, r.getDouble("urgency") >= 0.7 ? Ui.WARN : Ui.MUTED);
            if (over) {
                List<Component> tip = new ArrayList<>();
                tip.add(Component.literal(capital(r.getString("name")) + " — " + r.getString("kind")));
                tip.add(Component.literal(r.getInt("folk") + (r.getInt("folk") == 1 ? " folk wants" : " folk want") + " it, " + r.getInt("qty")
                    + " in all; " + r.getString("who") + " first: " + r.getString("why") + "."));
                tip.add(Component.literal("The most one would pay: " + r.getInt("most") + "c each (its means, its nature, and how badly it needs it)."));
                hover = tip;
                hoverX = mx;
                hoverY = my;
            }
            ty += 10;
        }
        if (list.isEmpty()) small(g, "Nobody needs anything just now.", x, ty, Ui.MUTED);
        small(g, Ui.clip(font, list.size() + " things wanted · the mouse over a row for who and why" + (list.size() > rowsFit ? " · scroll for more" : ""),
            (int) (cw / 0.75)), x, y + ch - 9, Ui.FAINT);
    }

    /**
     * The players' stalls on the square (entity/PlayerStalls), one after another: whose, whether it is open
     * and how long its rent runs, the week's sales and takings, the till and all it has taken; each thing in
     * it with the player's price against the going price and what sold of it; the last sales, who bought
     * what and for how much, and what the folk thought too dear. The scroll wheel goes from stall to stall.
     */
    private void playerStalls(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my, ListTag stalls) {
        List<CompoundTag> list = new ArrayList<>();
        int free = 0, rent = 0;
        for (int i = 0; i < stalls.size(); i++) {
            CompoundTag t = stalls.getCompound(i);
            if (t.getString("state").equals("let")) { free = t.getInt("free"); rent = t.getInt("rent"); continue; }
            list.add(t);
            rent = t.getInt("rent");
        }
        int bottom = y + ch - 10;
        int sy = y;
        int start = list.isEmpty() ? 0 : Math.max(0, Math.min(scroll / 3, list.size() - 1));
        int cardW = (cw - 3 * 4) / 4, cardH = 28;
        for (int k = start; k < list.size() && sy + cardH + 24 < bottom; k++) {
            CompoundTag s = list.get(k);
            String state = s.getString("state");
            long daysLeft = s.getLong("paidTill") - data.getCompound("shops").getLong("day");
            String rentNote = switch (state) {
                case "open" -> daysLeft <= 0 ? "the last day paid" : daysLeft + (daysLeft == 1 ? " day to run" : " days to run");
                case "due" -> "shut: rent due";
                case "held" -> "given back on day " + s.getLong("gaveBack");
                default -> "";
            };
            int stateColour = state.equals("open") ? GREEN : state.equals("due") ? AMBER : RED;
            card(g, x, sy, cardW, cardH, "Stall", s.getString("owner") + "'s", state.equals("open") ? "open, at " + s.getInt("bx") + ", " + s.getInt("bz")
                : state.equals("due") ? "shut" : state.equals("held") ? "goods kept to collect" : "given up: its till to collect", stateColour);
            card(g, x + cardW + 4, sy, cardW, cardH, "Rent paid to", "day " + s.getLong("paidTill"), rentNote, stateColour);
            card(g, x + 2 * (cardW + 4), sy, cardW, cardH, "Sold this week", s.getInt("sold7") + " for " + s.getInt("coin7") + "c",
                s.getInt("soldToday") + " today, for " + s.getInt("coinToday") + "c", BLUE);
            card(g, x + 3 * (cardW + 4), sy, cardW, cardH, "In its till", s.getInt("till") + "c", s.getInt("takenAll") + "c taken in all", AMBER);
            sy += cardH + 4;
            // The wares.
            String[] heads = { "Ware", "In stall", "Price (a lot)", "Going", "Sold 7d", "" };
            int[] cols = { 0, cw * 30 / 100, cw * 42 / 100, cw * 58 / 100, cw * 68 / 100, cw * 80 / 100 };
            heads(g, heads, cols, x, sy);   // [ui] each head kept to its column
            sy += 10;
            ListTag wares = s.getList("wares", Tag.TAG_COMPOUND);
            for (int i = 0; i < wares.size() && sy < bottom - 30; i++) {
                CompoundTag w = wares.getCompound(i);
                boolean over = mx >= x && mx < x + cw && my >= sy - 1 && my < sy + 9;
                g.fill(x - 2, sy - 1, x + cw, sy + 9, over ? Ui.HI : i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
                icon(g, w.getString("item"), x, sy - 1, 0.6F);
                small(g, Ui.clip(font, w.getString("name"), (int) ((cols[1] - 14) / 0.75)), x + 11, sy + 1, Ui.INK);
                small(g, w.getInt("count") == 0 ? "sold out" : num(w.getInt("count")), x + cols[1], sy + 1, w.getInt("count") == 0 ? Ui.BAD : Ui.INK);
                int price = w.getInt("price"), going = w.getInt("going"), lot = w.getInt("lot");
                small(g, (price <= 0 ? "kept back" : price + "c") + (lot > 1 ? " for " + lot : "") + (w.getBoolean("set") || price <= 0 ? "" : " (going)"),
                    x + cols[2], sy + 1, Ui.INK);
                small(g, going > 0 ? going + "c" : "—", x + cols[3], sy + 1, Ui.MUTED);
                small(g, w.getInt("sold7") > 0 ? w.getInt("sold7") + " (" + w.getInt("coin7") + "c)" : "—", x + cols[4], sy + 1, Ui.INK);
                String judged = going <= 0 ? "nobody here buys it" : price <= 0 ? "" : price <= going ? "fair" : price <= going * 1.25 ? "dear"
                    : price <= going * 1.5 ? "dear: the rich only" : "too dear: nobody buys";
                small(g, judged, x + cols[5], sy + 1, price > going * 1.5 && going > 0 ? Ui.BAD : price > going ? Ui.WARN : Ui.GOOD);
                if (over) {
                    List<Component> tip = new ArrayList<>();
                    tip.add(Component.literal(w.getString("name") + (lot > 1 ? ", by the " + lot : "")));
                    tip.add(Component.literal("Its price " + (price <= 0 ? "kept back" : price + "c") + "; the village's going price " + going + "c."));
                    tip.add(Component.literal("Sold " + w.getInt("sold7") + " this week for " + w.getInt("coin7") + "c."));
                    hover = tip;
                    hoverX = mx;
                    hoverY = my;
                }
                sy += 10;
            }
            if (wares.isEmpty()) { small(g, "Nothing in it.", x, sy, Ui.MUTED); sy += 10; }
            // The last sales, and what was turned down.
            ListTag sales = s.getList("sales", Tag.TAG_COMPOUND);
            ListTag dear = s.getList("dear", Tag.TAG_COMPOUND);
            int half = (cw - 8) / 2, ly = sy + 2;
            for (int i = 0; i < Math.min(3, sales.size()) && ly < bottom - 8; i++) {
                CompoundTag x2 = sales.getCompound(i);
                small(g, Ui.clip(font, "Day " + x2.getLong("day") + ": " + x2.getString("who") + " bought " + x2.getInt("count") + " "
                    + x2.getString("what") + " for " + x2.getInt("price") + "c", (int) (half / 0.75)), x, ly + i * 9, Ui.INK);
            }
            if (sales.isEmpty()) small(g, "Nothing sold yet.", x, ly, Ui.MUTED);
            for (int i = 0; i < Math.min(3, dear.size()) && ly < bottom - 8; i++) {
                CompoundTag d = dear.getCompound(i);
                small(g, Ui.clip(font, d.getString("who") + " thought " + d.getInt("price") + "c for " + d.getString("what") + " too dear (going "
                    + d.getInt("going") + "c)", (int) (half / 0.75)), x + half + 8, ly + i * 9, Ui.WARN);
            }
            sy = ly + Math.max(1, Math.min(3, Math.max(sales.size(), dear.size()))) * 9 + 8;
        }
        if (list.isEmpty()) small(g, "No player keeps a stall here yet.", x, y, Ui.MUTED);
        String foot = (free > 0 ? free + (free == 1 ? " stall" : " stalls") + " to let on the square, " + rent + "c a week: right-click one to rent it. "
            : "A stall on the square is " + rent + "c a week: ask anybody. ")
            + (list.size() > 1 ? "Scroll for the other stalls. " : "") + "The folk weigh each price against the going price.";
        small(g, Ui.clip(font, foot, (int) (cw / 0.75)), x, y + ch - 9, Ui.FAINT);
    }

    private static final String[] WORKSHOP_HEADS = { "On the book", "Stock / target", "For", "Note" };

    /**
     * The shop's workshop (Workshop): who makes at its bench (the shopkeeper and its hands, what each made
     * today and is making), the day's book of pieces made (who, what, of what, and what for), the order book
     * against the stock (what the watch, the rack, the shelves and the players want kept, and what the bench
     * is short of), and the age's say: the blueprints it knows, those its age opens, and what the next age will
     * let it make.
     */
    private void workshop(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my, CompoundTag ws) {
        int cardW = (cw - 3 * 4) / 4, cardH = 28;
        card(g, x, y, cardW, cardH, "Kept by", ws.getString("keeper").isEmpty() ? "nobody" : ws.getString("keeper"),
            ws.getInt("hands") + (ws.getInt("hands") == 1 ? " hand" : " hands") + " at the bench (wants " + ws.getInt("handsWanted") + ")",
            ws.getBoolean("open") ? GREEN : RED);
        card(g, x + cardW + 4, y, cardW, cardH, "Made today", num(ws.getInt("madeToday")),
            ws.getInt("madeYesterday") + " yesterday; " + ws.getInt("toTheWatch") + " to the watch", PURPLE);
        card(g, x + 2 * (cardW + 4), y, cardW, cardH, "Blueprints open", num(ws.getInt("allowed")) + " of " + num(ws.getInt("blueprints")),
            "every recipe; " + ws.getString("age") + " allows these", BLUE);
        card(g, x + 3 * (cardW + 4), y, cardW, cardH, "Next age", ws.getString("nextAge").isEmpty() ? "—" : "+" + num(ws.getInt("nextCount")),
            ws.getString("nextAge").isEmpty() ? "every age reached" : "more with " + ws.getString("nextAge"), AMBER);
        int top = y + cardH + 6;
        int left = cw * 40 / 100, rx = x + left + 6, rw = cw - left - 6;
        // The makers.
        int ly = top;
        Ui.section(g, font, "At the bench", x, ly, left);
        ly += 11;
        ListTag makers = ws.getList("makers", Tag.TAG_COMPOUND);
        if (makers.isEmpty()) {
            small(g, "Nobody: the shop has no keeper yet.", x, ly, Ui.MUTED);
            ly += 9;
        }
        for (int i = 0; i < Math.min(5, makers.size()); i++) {
            CompoundTag m = makers.getCompound(i);
            small(g, Ui.clip(font, m.getString("name") + " (" + m.getString("role") + ", L" + m.getInt("level") + ") — " + m.getInt("made")
                + " today", (int) (left / 0.75)), x, ly, m.getString("role").equals("hand") ? Ui.INK : Ui.GOOD);
            small(g, Ui.clip(font, "  " + m.getString("doing"), (int) (left / 0.75)), x, ly + 8, Ui.MUTED);
            ly += 17;
        }
        // The day's pieces.
        ly += 2;
        Ui.section(g, font, "Made today, and of what", x, ly, left);
        ly += 11;
        ListTag log = ws.getList("log", Tag.TAG_COMPOUND);
        if (log.isEmpty()) {
            small(g, "Nothing yet today.", x, ly, Ui.MUTED);
            ly += 9;
        }
        int bottom = y + ch - 30;
        for (int i = 0; i < log.size() && ly <= bottom - 8; i++) {
            CompoundTag l = log.getCompound(i);
            String line = l.getString("time") + " " + l.getString("who") + ": " + l.getString("what")
                + (l.getString("from").isEmpty() ? "" : ", of " + l.getString("from")) + " — for " + l.getString("why");
            boolean over = mx >= x && mx < x + left && my >= ly - 1 && my < ly + 8;
            small(g, Ui.clip(font, line, (int) (left / 0.75)), x, ly, l.getString("role").equals("guard") ? Ui.GOOD : Ui.INK);
            if (over) {
                hover = List.of(Component.literal(line));
                hoverX = mx;
                hoverY = my;
            }
            ly += 9;
        }
        // The order book against the stock.
        int ty = top;
        int[] cols = { 0, rw * 36 / 100, rw * 60 / 100, rw * 78 / 100 };
        heads(g, WORKSHOP_HEADS, cols, rx, ty);   // [ui] each head kept to its column
        ty += 10;
        ListTag book = ws.getList("book", Tag.TAG_COMPOUND);
        int rowsFit = Math.max(1, (bottom - ty) / 10);
        int start = Math.max(0, Math.min(scroll, Math.max(0, book.size() - rowsFit)));
        for (int i = start; i < Math.min(book.size(), start + rowsFit); i++) {
            CompoundTag r = book.getCompound(i);
            boolean over = mx >= rx && mx < rx + rw && my >= ty - 1 && my < ty + 9;
            g.fill(rx - 2, ty - 1, rx + rw, ty + 9, over ? Ui.HI : i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
            icon(g, r.getString("item"), rx, ty - 1, 0.6F);
            small(g, Ui.clip(font, r.getString("name"), (int) ((cols[1] - 14) / 0.75)), rx + 11, ty + 1, Ui.INK);
            int have = r.getInt("have"), target = Math.max(1, r.getInt("target"));
            int bw = Math.max(10, cols[2] - cols[1] - 30);
            float frac = Math.min(1f, have / (float) target);
            Ui.bar(g, rx + cols[1], ty + 1, bw, 6, frac, frac >= 1f ? GREEN : frac >= 0.5f ? AMBER : RED);
            small(g, have + "/" + r.getInt("target"), rx + cols[1] + bw + 2, ty + 1, Ui.MUTED);
            small(g, Ui.clip(font, r.getString("why"), (int) ((cols[3] - cols[2] - 2) / 0.75)), rx + cols[2], ty + 1, Ui.MUTED);
            String note = !r.getString("short").isEmpty() ? "short: " + r.getString("short") : r.getString("status");
            small(g, Ui.clip(font, note, (int) ((rw - cols[3]) / 0.75)), rx + cols[3], ty + 1, !r.getString("short").isEmpty() ? Ui.WARN : Ui.MUTED);
            if (over) {
                List<Component> tip = new ArrayList<>();
                tip.add(Component.literal(r.getString("name")));
                tip.add(Component.literal("In stock " + have + ", keeps " + r.getInt("target") + (r.getInt("need") > 0
                    ? " (the town needs " + r.getInt("need") + ": " + r.getString("why") + ")" : "")));
                if (r.getInt("madeToday") > 0) tip.add(Component.literal("Made today: " + r.getInt("madeToday")));
                if (!r.getString("how").isEmpty()) tip.add(Component.literal("Last made: " + r.getString("how")));
                if (!r.getString("short").isEmpty()) tip.add(Component.literal("Short of " + r.getString("short")));
                hover = tip;
                hoverX = mx;
                hoverY = my;
            }
            ty += 10;
        }
        if (book.isEmpty()) small(g, "Nothing on the order book yet.", rx, ty, Ui.MUTED);
        // The age's say, and what waits on it.
        List<String> next = new ArrayList<>();
        ListTag nl = ws.getList("next", Tag.TAG_STRING);
        for (int i = 0; i < nl.size(); i++) next.add(nl.getString(i));
        int fy = y + ch - 27;
        String nextLine = ws.getString("nextAge").isEmpty() ? "Every age reached: the makers may work every blueprint they know."
            : capital(ws.getString("nextAge")) + " will let us make " + (next.isEmpty() ? "nothing new" : String.join(", ", next))
                + (ws.getInt("nextCount") > next.size() ? " and " + (ws.getInt("nextCount") - next.size()) + " more" : "") + ".";
        small(g, Ui.clip(font, nextLine, (int) (cw / 0.75)), x, fy, Ui.GOOD);
        StringBuilder more = new StringBuilder();
        for (String[] part : new String[][]{ { "waiting", "Waiting on the age: " }, { "firing", "At the smeltery: " }, { "orders", "Ordered: " } }) {
            ListTag l = ws.getList(part[0], Tag.TAG_STRING);
            if (l.isEmpty()) continue;
            List<String> items = new ArrayList<>();
            for (int i = 0; i < l.size(); i++) items.add(l.getString(i));
            more.append(more.length() == 0 ? "" : " · ").append(part[1]).append(String.join(", ", items));
        }
        if (more.length() > 0) small(g, Ui.clip(font, more.toString(), (int) (cw / 0.75)), x, fy + 9, Ui.WARN);
        small(g, Ui.clip(font, book.size() + " on the order book · the town's needs first, then the shelves and what sells · "
            + "the mouse over a line for its books" + (book.size() > rowsFit ? " · scroll for more" : ""), (int) (cw / 0.75)), x, y + ch - 9, Ui.FAINT);
    }

    private void jobs(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        // Two views of the page, a switch at the top: the trades, and the job market between towns (JobMarketPage).
        CompoundTag market = data.getCompound("jobmarket");
        CompoundTag labour = data.getCompound("labour");                   // [labour] and the town's labour market (LabourPage)
        String[] views = { "The trades", JobMarketPage.label(market), LabourPage.label(labour) };
        int vx = x;
        for (int i = 0; i < 3; i++) {
            boolean on = i == 0 ? !jobsMarket && !jobsLabour : i == 1 ? jobsMarket : jobsLabour;
            int bw = (int) (font.width(views[i]) * 0.75F) + 8;
            g.fill(vx, y - 1, vx + bw, y + 8, on ? Ui.ROW_PICK : Ui.ROW);
            g.renderOutline(vx, y - 1, bw, 9, Ui.EDGE_SOFT);
            small(g, views[i], vx + 4, y + 1, on ? Ui.GOOD : Ui.MUTED);
            final boolean market_ = i == 1, labour_ = i == 2;
            zones.add(new Zone(vx, y - 1, vx + bw, y + 8, () -> { jobsMarket = market_; jobsLabour = labour_; scroll = 0; }));
            vx += bw + 3;
        }
        y += 12;
        ch -= 12;
        if (jobsMarket) {
            List<Component> tip = JobMarketPage.draw(g, font, market, x, y, cw, ch, scroll, mx, my);
            if (tip != null) { hover = tip; hoverX = mx; hoverY = my; }
            return;
        }
        if (jobsLabour) {                                                   // [labour]
            List<Component> tip = LabourPage.draw(g, font, labour, x, y, cw, ch, scroll, mx, my);
            if (tip != null) { hover = tip; hoverX = mx; hoverY = my; }
            return;
        }
        List<CompoundTag> jobs = compounds("jobs");
        jobs.sort(Comparator.comparingInt((CompoundTag c) -> c.getInt("week")).reversed().thenComparing(c -> -c.getInt("hands")));
        int tableH = Math.min(ch / 2 + 20, 14 + jobs.size() * 11);
        String[] heads = { "Trade", "Hands", "Lvl", "Pay", "Yesterday", "Week", "Per hand", "Return", "Share of the week's output" };
        int[] cols = { 0, 92, 124, 146, 174, 220, 258, 298, 336 };
        heads(g, heads, cols, x, y);   // [ui] each head kept to its column
        int ry = y + 9;
        int maxRows = (tableH - 9) / 11;
        int start = Math.max(0, Math.min(scroll, Math.max(0, jobs.size() - maxRows)));
        for (int i = start; i < Math.min(jobs.size(), start + maxRows); i++) {
            CompoundTag j = jobs.get(i);
            boolean picked = j.getString("id").equals(selectedTrade);
            boolean over = mx >= x && mx < x + cw && my >= ry && my < ry + 11;
            g.fill(x - 2, ry - 1, x + cw, ry + 10, picked ? Ui.ROW_PICK : over ? Ui.HI : (i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT));
            if (over) worthTip(j.getString("id"), mx, my);                 // [econ-wages] what the job is worth here, part by part
            Ui.chip(g, x, ry + 1, Ui.job(j.getInt("ordinal")));
            g.drawString(font, Ui.clip(font, j.getString("title"), 80), x + 10, ry + 1, Ui.INK, false);
            g.drawString(font, Integer.toString(j.getInt("hands")), x + cols[1], ry + 1, Ui.INK, false);
            g.drawString(font, Integer.toString(j.getInt("level")), x + cols[2], ry + 1, Ui.INK, false);
            g.drawString(font, j.getInt("wage") + "c", x + cols[3], ry + 1, Ui.INK, false);
            g.drawString(font, j.getInt("yesterday") + "c", x + cols[4], ry + 1, Ui.INK, false);
            g.drawString(font, j.getInt("week") + "c", x + cols[5], ry + 1, Ui.INK, false);
            float perHand = j.getInt("hands") == 0 ? 0 : j.getInt("week") / (7f * j.getInt("hands"));
            g.drawString(font, (perHand >= 10 || perHand == 0 ? Integer.toString(Math.round(perHand)) : String.format(Locale.ROOT, "%.1f", perHand)) + "c",
                x + cols[6], ry + 1, Ui.INK, false);
            // What a hand makes a day for each coin of its pay: above 1, the trade earns its keep.
            if (j.getInt("hands") > 0 && j.getInt("wage") > 0) {
                float ret = j.getInt("week") / (7f * j.getInt("hands") * j.getInt("wage"));
                g.drawString(font, String.format(Locale.ROOT, "%.1f×", ret), x + cols[7], ry + 1, ret >= 1 ? Ui.GOOD : Ui.BAD, false);
            } else {
                g.drawString(font, "—", x + cols[7], ry + 1, Ui.FAINT, false);
            }
            int bw = cw - cols[8] - 30;
            Ui.bar(g, x + cols[8], ry + 1, bw, 7, j.getInt("share") / 100f, Ui.job(j.getInt("ordinal")));
            Ui.right(g, font, j.getInt("share") + "%", x + cw, ry + 1, Ui.MUTED);
            ry += 11;
        }
        if (jobs.size() > maxRows) small(g, "(scroll for more trades)", x, ry, Ui.FAINT);
        // The chosen trade's history, or the five biggest earners'.
        int cy = y + tableH + 8;
        cy = payScaleLines(g, x, cy, cw, mx, my);                          // [econ-wages] the living wage, the top, the bill
        // The horses the couriers and scouts ride, and the donkeys the caravans load (Stables).
        String horses = horsesLine();
        if (horses != null) {
            small(g, Ui.clip(font, "Horses: " + horses, (int) (cw / 0.75)), x, cy - 4, Ui.MUTED);
            cy += 8;
        }
        int chartH = y + ch - cy - 4;
        if (chartH < 40) return;
        int half = (cw - 6) / 2;
        if (selectedTrade != null && data.getCompound("trade_out").contains(selectedTrade)) {
            String title = tradeWord(selectedTrade);   // [ui53] an empty id was a crash
            for (CompoundTag j : jobs) if (j.getString("id").equals(selectedTrade)) title = j.getString("title");
            chart(g, x, cy, half, chartH, title + ": made a day", mx, my,
                new Series("Made", data.getCompound("trade_out").getIntArray(selectedTrade), GREEN));
            chart(g, x + half + 6, cy, half, chartH, title + ": hands", mx, my,
                new Series("Hands", data.getCompound("trade_hands").getIntArray(selectedTrade), BLUE));
        } else {
            stacked(g, x, cy, half, chartH, "What each trade made, a day (click a trade for its own)", mx, my, tradesStacked("trade_out", 7));
            chart(g, x + half + 6, cy, half, chartH, "Hands, the five biggest trades", mx, my,
                tradeSeries("trade_hands", 5).toArray(new Series[0]));
        }
    }

    /** [econ-wages] The mouse over a trade on the Jobs page: what each of its jobs is worth here, part by part (JobWorth). */
    private void worthTip(String trade, int mx, int my) {
        String worth = data.getCompound("payscale").getCompound("rows").getString(trade);
        if (worth.isEmpty()) return;
        List<Component> tip = new ArrayList<>();
        for (String part : worth.split("\n")) {
            for (FormattedCharSequence l : TextCache.split(font, part, 260)) tip.add(Component.literal(toPlain(l)));
        }
        hover = tip;
        hoverX = mx;
        hoverY = my;
    }

    /** [econ-wages] The pay scale's head under the trades (JobWorth.summary), a line each; the mouse over one for all of it. */
    private int payScaleLines(GuiGraphics g, int x, int cy, int cw, int mx, int my) {
        net.minecraft.nbt.ListTag lines = data.getCompound("payscale").getList("summary", net.minecraft.nbt.Tag.TAG_STRING);
        for (int i = 0; i < lines.size(); i++) {
            String text = lines.getString(i);
            String shown = Ui.clip(font, text, (int) (cw / 0.75));
            small(g, shown, x, cy - 4, text.contains("(over it") ? Ui.BAD : Ui.MUTED);
            if (!shown.equals(text) && mx >= x && mx < x + cw && my >= cy - 4 && my < cy + 5) {
                List<Component> tip = new ArrayList<>();
                for (FormattedCharSequence l : TextCache.split(font, text, 260)) tip.add(Component.literal(toPlain(l)));
                hover = tip;
                hoverX = mx;
                hoverY = my;
            }
            cy += 8;
        }
        return cy;
    }

    /** The stable's line ("3 horses (2 saddled) · 1 donkey (1 with a chest) · ..."), or null when the village has none of it. */
    @javax.annotation.Nullable
    private String horsesLine() {
        CompoundTag t = data.getCompound("stable");
        if (t.isEmpty()) return null;
        int all = t.getInt("horses") + t.getInt("donkeys") + t.getInt("mules") + t.getInt("catches");
        if (all == 0 && !t.getBoolean("stable") && t.getInt("saddles") == 0) return null;
        return com.jrpetty.mcassistant.entity.Stables.line(t);
    }

    /** Every trade's series, the biggest few by name and the rest together as "Others". */
    private List<Series> tradesStacked(String key, int most) {
        List<Series> top = tradeSeries(key, most);
        CompoundTag t = data.getCompound(key);
        int[] others = new int[days().length];
        java.util.Set<String> shown = new java.util.HashSet<>();
        for (Series s : top) shown.add(s.name());
        boolean any = false;
        for (String id : t.getAllKeys()) {
            String name = tradeWord(id);   // [ui53] an empty id was a crash
            for (CompoundTag j : compounds("jobs")) if (j.getString("id").equals(id)) { name = j.getString("title"); break; }
            if (shown.contains(name)) continue;
            int[] v = t.getIntArray(id);
            for (int i = 0; i < Math.min(v.length, others.length); i++) { others[i] += v[i]; any |= v[i] != 0; }
        }
        List<Series> out = new ArrayList<>(top);
        if (any) out.add(new Series("Others", others, GREY));
        return out;
    }

    /** The biggest trades' series (by their total in the range), coloured as their uniforms. */
    private List<Series> tradeSeries(String key, int most) {
        CompoundTag t = data.getCompound(key);
        List<String> ids = new ArrayList<>(t.getAllKeys());
        int n = span();
        ids.sort(Comparator.comparingInt((String id) -> sumLast(t.getIntArray(id), n)).reversed());
        List<Series> out = new ArrayList<>();
        for (int i = 0; i < Math.min(most, ids.size()); i++) {
            String id = ids.get(i);
            int colour = PALETTE[i % PALETTE.length];
            String name = tradeWord(id);   // [ui53] an empty id was a crash
            for (CompoundTag j : compounds("jobs")) {
                if (j.getString("id").equals(id)) { name = j.getString("title"); colour = Ui.job(j.getInt("ordinal")); break; }
            }
            out.add(new Series(name, t.getIntArray(id), colour));
        }
        return out;
    }

    private static final String[] FOLK_HEADS = { "Name", "Trade", "Lvl", "Age", "Loose", "Pay", "Made", "Mood", "Nature", "Net worth" };
    private static final int[] FOLK_COLS = { 0, 82, 160, 182, 210, 246, 274, 306, 336, 410 };

    /**
     * Folk: every one of them, sortable by any heading, its loose money (what is in its purse) and its
     * net worth (that, its share of what its household has put by toward a house, its share of a house
     * it owns, what it carries and the comforts of home) side by side, the mouse over a row for the
     * whole of it laid out; the town's money in sum along the top, and the players with a stake in the
     * village along the foot.
     */
    private void folk(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        List<CompoundTag> people = compounds("people");
        people.sort(folkOrder());
        String find = finds.getOrDefault("Folk", "").toLowerCase(Locale.ROOT);
        if (!find.isEmpty()) {                                                // [folk-ui] typed: only those it finds
            List<CompoundTag> found = new ArrayList<>();
            for (CompoundTag p : people) {
                if ((p.getString("name") + " " + p.getString("trade") + " " + p.getString("type") + " " + p.getString("now"))
                        .toLowerCase(Locale.ROOT).contains(find)) found.add(p);
            }
            people = found;
        }
        List<CompoundTag> players = compounds("players");
        // The town's money, in sum.
        int loose = 0, worth = 0, fund = 0, owned = 0, grown = 0;
        CompoundTag richest = null;
        for (CompoundTag p : people) {
            if (p.getString("wealth").isEmpty()) continue;                 // a child: its family keeps it
            grown++;
            loose += p.getInt("purse");
            worth += p.getInt("worth");
            fund += p.getInt("house_fund");
            owned += p.getInt("house_owned");
            if (richest == null || p.getInt("worth") > richest.getInt("worth")) richest = p;
        }
        String sums = "Loose money " + num(loose) + "c (" + (grown == 0 ? 0 : loose / grown) + " each) · net worth " + num(worth) + "c ("
            + (grown == 0 ? 0 : worth / grown) + " each)" + (fund > 0 ? " · put by toward houses " + num(fund) + "c" : "")
            + (owned > 0 ? " · in houses they own " + num(owned) + "c" : "")
            + (richest == null ? "" : " · richest " + richest.getString("name") + " (" + num(richest.getInt("worth")) + "c)");
        int findW = findBar(g, "Folk", "Type to find a folk", x, y - 1, cw, people.size());
        small(g, Ui.clip(font, sums, (int) ((cw - findW - 4) / 0.75)), x, y, Ui.MUTED);
        y += 11;
        ch -= 11;
        if (people.isEmpty()) {
            UiStyle.empty(g, font, find.isEmpty() ? "Nobody lives here yet" : "Nobody matches \u201C" + find + "\u201D",
                find.isEmpty() ? "Folk come as the town grows: homes, food and work bring them." : "Backspace to change it, Esc to clear it.",
                x, y + 10, cw, 40);
            return;
        }
        // The players with a stake in it, along the foot (a line each, up to four).
        int playerRows = Math.min(4, players.size());
        int foot = playerRows == 0 ? 0 : 12 + 10 * playerRows;
        ch -= foot;
        for (int i = 0; i < FOLK_HEADS.length; i++) {
            if (FOLK_COLS[i] >= cw - 20) break;
            String hd = FOLK_HEADS[i] + (i == sortColumn ? (sortDown ? " ▼" : " ▲") : "");
            boolean overHead = mx >= x + FOLK_COLS[i] && mx < x + (i + 1 < FOLK_COLS.length ? FOLK_COLS[i + 1] : cw) && my >= y - 1 && my < y + 9;
            small(g, hd, x + FOLK_COLS[i], y, i == sortColumn || overHead ? Ui.GOOD : Ui.FAINT);
            // A click on a heading sorts by it (again: the other way). The click was looked for on the line above, where
            // the town's money is summed, so the headings never sorted anything.
            final int col = i;
            int x1 = x + (i + 1 < FOLK_COLS.length ? Math.min(FOLK_COLS[i + 1], cw) : cw);
            zones.add(new Zone(x + FOLK_COLS[i], y - 1, x1, y + 9, () -> {
                UiStyle.click();
                if (sortColumn == col) sortDown = !sortDown;
                else { sortColumn = col; sortDown = col != 0 && col != 1 && col != 8; }
                scroll = 0;
            }));
        }
        int ry = y + 10;
        int rows = (ch - 22) / 10;
        int start = Math.max(0, Math.min(scroll, Math.max(0, people.size() - rows)));
        for (int i = start; i < Math.min(people.size(), start + rows); i++) { com.mojang.blaze3d.vertex.PoseStack.Pose rowMark = BoardGuard.mark(g); try {   // [ui53] a row that fails is a "—"
            CompoundTag p = people.get(i);
            g.fill(x - 2, ry - 1, x + cw, ry + 9, p.getBoolean("leader") ? Ui.ROW_PICK : i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
            Ui.chip(g, x, ry, Ui.job(p.getInt("ordinal")));
            String[] cells = { p.getString("name") + (p.getBoolean("leader") ? " ★" : "") + (p.getString("ill").isEmpty() ? "" : " (ill)"),   // [batchA]
                p.getString("trade"), Integer.toString(p.getInt("level")),
                p.getInt("years") + "y", p.getString("wealth").isEmpty() ? "—" : p.getInt("purse") + "c", p.getInt("wage") + "c", p.getInt("made") + "c",
                Integer.toString(p.getInt("mood")), p.getString("type"),
                p.getString("wealth").isEmpty() ? "a child" : p.getInt("worth") + "c · " + p.getString("wealth") };
            boolean over = mx >= x && mx < x + cw && my >= ry - 1 && my < ry + 9;
            if (over && p.hasUUID("uuid")) {                                      // [folk-ui] a click: its profile
                final UUID who = p.getUUID("uuid");
                zones.add(new Zone(x - 2, ry - 1, x + cw, ry + 9, () -> { UiStyle.click(); FolkProfileScreen.open(who, null, this); }));
                g.renderOutline(x - 2, ry - 1, cw + 2, 10, UiStyle.EDGE);
            }
            if (over && !p.getString("wealth").isEmpty()) {
                List<Component> tip = new ArrayList<>();
                tip.add(Component.literal(p.getString("name") + ", " + p.getString("trade").toLowerCase(Locale.ROOT)));
                if (!p.getString("now").isEmpty()) tip.add(Component.literal("Now: " + p.getString("now")
                    + (p.getString("need").isEmpty() ? "" : " \u00B7 short of " + p.getString("need").toLowerCase(Locale.ROOT))).withColor(0xBFD7EA));
                tip.add(Component.literal("Loose money: " + p.getInt("purse") + "c in their purse").withColor(0xE8C46A));
                if (p.getInt("house_fund") > 0) tip.add(Component.literal("Put by toward a house: " + p.getInt("house_fund") + "c"));
                if (p.getInt("house_owned") > 0) tip.add(Component.literal("Its share of the house it owns: " + p.getInt("house_owned") + "c"));
                tip.add(Component.literal("What it carries (tools, gear, keepsakes): " + p.getInt("goods") + "c"));
                if (p.getInt("at_home") > 0) tip.add(Component.literal("Its own things kept at home: " + p.getInt("at_home") + "c"));   // [homes4]
                if (p.getInt("comforts") > 0) tip.add(Component.literal("The comforts of home: " + p.getInt("comforts") + "c"));
                tip.add(Component.literal("Net worth: " + p.getInt("worth") + "c — " + p.getString("wealth")).withColor(0x9EE07A));
                tip.add(Component.literal("Paid " + p.getInt("wage") + "c a day; " + p.getInt("earned") + "c earned in all").withColor(0x9AA3B2));
                if (!p.getString("ill").isEmpty()) tip.add(Component.literal("Ill: " + p.getString("ill")).withColor(0xE0A070));   // [batchA]
                if (!p.getString("why").isEmpty()) {                        // [econ-wages] and why (JobWorth)
                    for (FormattedCharSequence l : TextCache.split(font, p.getString("why"), 260)) tip.add(Component.literal(toPlain(l)).withColor(0x9AA3B2));
                }
                hover = tip;
                hoverX = mx;
                hoverY = my;
            }
            for (int c = 0; c < cells.length; c++) {
                if (FOLK_COLS[c] >= cw - 20) break;
                int colW = (c + 1 < FOLK_COLS.length ? FOLK_COLS[c + 1] : cw) - FOLK_COLS[c] - 3;
                small(g, Ui.clip(font, cells[c], (int) (colW / 0.75)), x + FOLK_COLS[c] + (c == 0 ? 9 : 0), ry + 1,
                    c == 7 ? (p.getInt("mood") >= 60 ? Ui.GOOD : p.getInt("mood") < 35 ? Ui.BAD : Ui.INK) : Ui.INK);
            }
            if (p.hasUUID("uuid")) links.add(g, p.getUUID("uuid"), p.getString("name"), x + FOLK_COLS[0] + 9, ry,     // [teleport]
                Math.min((int) (font.width(p.getString("name")) * 0.75F), FOLK_COLS[1] - FOLK_COLS[0] - 12), 7, Ui.INK);
            BoardGuard.done(g, rowMark);
            } catch (Throwable e) {
                if (!BoardGuard.catchable(e)) throw e;
                BoardGuard.log("the Folk page's row " + i, e);
                BoardGuard.done(g, rowMark);
                g.fill(x - 2, ry - 1, x + cw, ry + 9, Ui.ROW_ALT);
                small(g, "\u2014", x + 9, ry + 1, Ui.FAINT);
            }
            ry += 10;
        }
        java.util.Map<String, Integer> bands = new java.util.TreeMap<>();
        int purses = 0;
        for (CompoundTag p : people) {
            if (!p.getString("wealth").isEmpty()) bands.merge(p.getString("wealth"), 1, Integer::sum);
            purses += p.getInt("purse");
        }
        StringBuilder bs = new StringBuilder();
        for (var e : bands.entrySet()) bs.append(bs.length() == 0 ? "" : ", ").append(e.getValue()).append(' ').append(e.getKey());
        int ill = 0;                                                                         // [batchA] who is ill (Health)
        for (CompoundTag p : people) if (!p.getString("ill").isEmpty()) ill++;
        small(g, Ui.clip(font, people.size() + " folk (" + bs + "); " + (ill > 0 ? ill + " ill; " : "") + purses + " coins loose in purses · click a row for its profile"
            + " · click a heading to sort · ★ the leader", (int) (cw / 0.75)), x, y + ch - 10, Ui.FAINT);
        if (playerRows > 0) {
            int py = y + ch + 2;
            small(g, "Players", x, py, Ui.FAINT);
            String[] heads = { "Loose money", "Houses owned", "Rent owed them", "Net worth" };
            int[] at = { cw * 30 / 100, cw * 48 / 100, cw * 66 / 100, cw * 82 / 100 };
            heads(g, heads, at, x, py);   // [ui] each head kept to its column
            py += 10;
            for (int i = 0; i < playerRows; i++) {
                CompoundTag p = players.get(i);
                g.fill(x - 2, py - 1, x + cw, py + 9, i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
                small(g, Ui.clip(font, p.getString("name") + (p.getBoolean("citizen") ? " (citizen)" : ""), (int) (at[0] / 0.75) - 4), x + 2, py + 1, Ui.INK);
                small(g, p.getInt("loose") < 0 ? "away" : p.getInt("loose") + "c", x + at[0], py + 1, p.getInt("loose") < 0 ? Ui.FAINT : Ui.INK);
                small(g, p.getInt("houses") == 0 ? "none" : p.getInt("houses") + " (" + p.getInt("house_worth") + "c)", x + at[1], py + 1, Ui.INK);
                small(g, p.getInt("rent_due") + "c", x + at[2], py + 1, Ui.INK);
                small(g, p.getInt("worth") + "c" + (p.getInt("loose") < 0 ? " + purse" : ""), x + at[3], py + 1, GREEN);
                py += 10;
            }
        }
    }

    /**
     * [folk-ui] The find box at the top right of a page that finds things: what is typed (or how to start), and how many
     * it found. Returns its width, for what shares the line.
     */
    private int findBar(GuiGraphics g, String page, String hint, int x, int y, int cw, int found) {
        String typed = finds.getOrDefault(page, "");
        String text = typed.isEmpty() ? hint : typed + "_  (" + found + ")";
        int bw = Math.min(cw / 2, Math.max(90, font.width(text) + 10));
        UiStyle.well(g, x + cw - bw, y, bw, 11, typed.isEmpty() ? UiStyle.WELL : UiStyle.TILE_SELECTED);
        UiStyle.text(g, font, text, x + cw - bw + 4, y + 2, bw - 6, typed.isEmpty() ? UiStyle.TEXT_FAINT : UiStyle.TEXT);
        return bw;
    }

    private Comparator<CompoundTag> folkOrder() {
        Comparator<CompoundTag> c = switch (sortColumn) {
            case 0 -> Comparator.comparing(p -> p.getString("name"));
            case 1 -> Comparator.comparing(p -> p.getString("trade"));
            case 2 -> Comparator.comparingInt(p -> p.getInt("level"));
            case 3 -> Comparator.comparingInt(p -> p.getInt("years"));
            case 4 -> Comparator.comparingInt(p -> p.getInt("purse"));
            case 5 -> Comparator.comparingInt(p -> p.getInt("wage"));
            case 7 -> Comparator.comparingInt(p -> p.getInt("mood"));
            case 8 -> Comparator.comparing(p -> p.getString("type"));
            case 9 -> Comparator.comparingInt(p -> p.getString("wealth").isEmpty() ? -1 : p.getInt("worth"));
            default -> Comparator.comparingInt(p -> p.getInt("made"));
        };
        return (sortDown ? c.reversed() : c).thenComparing(p -> p.getString("name"));   // a tie: by name, so the order holds still
    }

    private void leader(GuiGraphics g, int x, int y, int cw, int ch) {
        CompoundTag l = data.getCompound("leader");
        int half = (cw - 10) / 2;
        g.drawString(font, Ui.clip(font, l.getString("name") + (l.getString("title").isEmpty() ? "" : ", the " + l.getString("title")), half), x, y, Ui.INK, false);
        if (l.hasUUID("uuid")) links.add(g, l.getUUID("uuid"), l.getString("name"), x, y, Math.min(font.width(l.getString("name")), half), 8, Ui.INK);   // [teleport]
        int ly = y + 12;
        List<String> rows = new ArrayList<>();
        if (l.contains("type")) rows.add(capital(l.getString("type")));
        if (l.contains("trade")) rows.add("A " + l.getString("trade").toLowerCase(Locale.ROOT) + " by trade, level " + l.getInt("level")
            + (l.getInt("age") >= 0 ? ", " + l.getInt("age") + " days old" : ""));
        if (!l.getString("traits").isEmpty()) rows.add("Nature: " + l.getString("traits"));
        if (!l.getString("partner").isEmpty() || l.getInt("children") > 0) rows.add("Family: " + (l.getString("partner").isEmpty() ? "" : "partner "
            + l.getString("partner")) + (l.getInt("children") > 0 ? (l.getString("partner").isEmpty() ? "" : "; ") + l.getInt("children") + " children" : ""));
        if (l.contains("home")) rows.add("Lives in " + l.getString("home") + (l.getString("escort").isEmpty() ? "" : "; " + l.getString("escort")));
        if (l.contains("purse")) rows.add("Purse: " + l.getInt("purse") + " coins");
        long elected = l.getLong("elected_on");
        if (elected >= 0) rows.add("In office since day " + elected + " (" + (data.getLong("today") - elected) + " days)");
        rows.add("Mandate: " + (l.getString("mandate").isEmpty() ? "none — chosen, not elected" : l.getString("mandate")));
        rows.add("Orders: " + (l.getString("orders").isEmpty() ? "none yet" : l.getString("orders")));
        rows.add("Council: " + (l.getString("council").isEmpty() ? "none" : l.getString("council")));
        CompoundTag pk = data.getCompound("perks");                       // [perks] its perk in office, its level and skills
        if (!pk.getString("office").isEmpty()) rows.add("In office: " + pk.getString("office"));
        if (pk.contains("level")) {
            List<String> skills = new ArrayList<>();
            ListTag sl = pk.getList("skills", Tag.TAG_COMPOUND);
            for (int i = 0; i < sl.size(); i++) if (sl.getCompound(i).getBoolean("has")) skills.add(sl.getCompound(i).getString("title"));
            rows.add("Level " + pk.getInt("level") + " in office" + (skills.isEmpty() ? "" : ": " + String.join(", ", skills))
                + (pk.getInt("free") > 0 ? " (" + pk.getInt("free") + " to choose)" : ""));
        }
        if (l.contains("pace")) rows.add("Sets the work " + (l.getInt("pace") >= 0 ? "+" : "") + l.getInt("pace") + "% and pay at " + l.getInt("pay") + "%");
        for (String r : rows) {
            for (FormattedCharSequence line : TextCache.split(font, r, half)) {
                g.drawString(font, line, x, ly, Ui.INK, false);
                ly += 10;
            }
        }
        if (l.contains("approval")) {
            ly += 4;
            g.drawString(font, "Approval", x, ly, Ui.FAINT, false);
            Ui.bar(g, x + 52, ly, half - 90, 8, l.getInt("approval") / 100f, l.getInt("approval") >= 60 ? GREEN : l.getInt("approval") >= 40 ? AMBER : RED);
            Ui.right(g, font, l.getInt("approval") + "%", x + half, ly, Ui.MUTED);
            ly += 11;
            small(g, "Regard, on average: " + l.getInt("regard") + " (from -100 to 100)", x, ly, Ui.MUTED);
            ly += 10;
        }
        for (FormattedCharSequence line : TextCache.split(font, l.getString("line"), half)) {
            if (ly > y + ch - 10) break;
            small(g, line, x, ly, Ui.MUTED);
            ly += 9;
        }
        // The right-hand column: what it cares about, the elections, what it remembers.
        int rx = x + half + 10, ry = y;
        if (l.contains("values")) {
            Ui.section(g, font, "What it cares about", rx, ry, half);
            ry += 12;
            int[] vals = l.getIntArray("values");
            ListTag names = l.getList("value_names", Tag.TAG_STRING);
            for (int i = 0; i < vals.length && i < names.size(); i++) {
                g.drawString(font, names.getString(i), rx, ry, Ui.INK, false);
                Ui.bar(g, rx + 84, ry, half - 84 - 22, 8, vals[i] / 100f, PALETTE[i % PALETTE.length]);
                Ui.right(g, font, Integer.toString(vals[i]), rx + half, ry, Ui.MUTED);
                ry += 11;
            }
        }
        ry += 4;
        Ui.section(g, font, "Elections", rx, ry, half);
        ry += 12;
        for (FormattedCharSequence line : TextCache.split(font, l.getString("election"), half)) {
            small(g, line, rx, ry, Ui.INK);
            ry += 9;
        }
        String hist = l.getString("elections");
        if (!hist.isEmpty()) {
            String[] all = hist.split(";");
            for (int i = all.length - 1; i >= Math.max(0, all.length - 5); i--) {
                String[] p = all[i].split("\\|");
                String line = p.length >= 3 ? "Day " + p[0] + ": " + p[1] + " — " + p[2] : all[i];
                small(g, Ui.clip(font, line, (int) (half / 0.75)), rx, ry, Ui.MUTED);
                ry += 9;
            }
        }
        if (l.contains("memories")) {
            ry += 4;
            Ui.section(g, font, "Lately", rx, ry, half);
            ry += 12;
            ListTag mem = l.getList("memories", Tag.TAG_STRING);
            for (int i = 0; i < mem.size() && ry < y + ch - 9; i++) {
                small(g, Ui.clip(font, mem.getString(i), (int) (half / 0.75)), rx, ry, Ui.MUTED);
                ry += 9;
            }
        }
    }

    private static final String[] HOME_HEADS = { "Household", "House", "Terms", "Rent", "Put by toward the price", "Own one?" };

    /** Where a household lives, for its row: "house, No. 4, Elm Row"; a flat's address says it already ("flat 2B, Elm Row Flats"). */
    private static String where(CompoundTag r) {
        String kind = r.getString("kind"), address = r.getString("address");
        return "flat".equals(kind) ? address : kind + ", " + address;           // [flats]
    }

    /**
     * Homes: beds against folk and households housed over time, the tenures (rented, owned, saving to
     * buy, the leader's, players'), the rent coming in, and every household: where it lives, on what
     * terms, its rent, what it has put by toward the price, and whether it wants a house of its own;
     * a house bought on a mortgage shows what is still owed the bank and the week's payment (Bank).
     */
    private void homes(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        CompoundTag hm = data.getCompound("homes");
        int third = (cw - 12) / 3, chartH = Math.max(50, ch * 34 / 100);
        chart(g, x, y, third, chartH, "Folk against beds", mx, my, new Series("Folk", series("pop"), BLUE),
            new Series("Room", series("room"), GREEN), new Series("With a bed", series("bedded"), AMBER));
        chart(g, x + third + 6, y, third, chartH, "Rented, owned, saving to buy", mx, my, new Series("Rented", series("rented"), TEAL),
            new Series("Owned", series("owned"), PURPLE), new Series("Saving", series("saving"), AMBER), new Series("Waiting", series("waiting"), RED),
            new Series("Rent-free", series("rent_free"), BLUE));
        bars(g, x + 2 * (third + 6), y, third, chartH, "Rent and houses sold, a day (coins)", mx, my,
            new Series("Rent", series("rent"), GREEN), new Series("Sold", series("house_sales"), BROWN));
        // The bank's mortgages, by house (Bank.report), and why it said no to whom.
        java.util.Map<Long, CompoundTag> mortgages = new java.util.HashMap<>();
        java.util.Map<Long, String> refused = new java.util.HashMap<>();
        CompoundTag bank = data.getCompound("bank");
        ListTag bl = bank.getList("loans", Tag.TAG_COMPOUND);
        for (int i = 0; i < bl.size(); i++) mortgages.put(bl.getCompound(i).getLong("anchor"), bl.getCompound(i));
        ListTag br = bank.getList("refused", Tag.TAG_COMPOUND);
        for (int i = 0; i < br.size(); i++) refused.put(br.getCompound(i).getLong("anchor"), br.getCompound(i).getString("why"));
        // The figures.
        int ty = y + chartH + 12;
        String[][] figures = {
            { "Housed", Integer.toString(hm.getInt("housed")) }, { "Waiting", Integer.toString(hm.getInt("waiting")) },
            { "Renting", Integer.toString(hm.getInt("rented")) }, { "Owned", Integer.toString(hm.getInt("owned")) },
            { "Saving to buy", Integer.toString(hm.getInt("saving")) }, { "Put by", hm.getInt("saved") + "c" },
            { "Rent yesterday", hm.getInt("rent_yesterday") + "c" }, { "Owed", hm.getInt("owed") + "c" },
            { "Players'", Integer.toString(hm.getInt("players")) }, { "Empty", Integer.toString(hm.getInt("empty")) },
            { "Founders rent-free", Integer.toString(hm.getInt("rent_free")) }, { "Lodging", Integer.toString(hm.getInt("lodging")) },
            // How well the homes are furnished (Decor): the average out of ten, and how many are done well.
            { "Furnished", String.format(java.util.Locale.ROOT, "%.1f", data.getCompound("decor").getInt("avg10") / 10.0) + "/10, "
                + data.getCompound("decor").getInt("well") + " well" },
            { "Mortgaged", mortgages.size() + (bank.getBoolean("open") ? "" : " (no bank)") } };
        // [ui] As many columns as the widest figure lets fit (five on a wide page), so none runs into the next.
        int widest = 0;
        for (String[] f : figures) widest = Math.max(widest, (int) (font.width(f[0] + ": " + f[1]) * 0.75) + 4);
        int perRow = Math.max(2, Math.min(5, cw / Math.max(1, widest)));
        int colW = cw / perRow;
        for (int i = 0; i < figures.length; i++) {
            int cx = x + (i % perRow) * colW, cy = ty + (i / perRow) * 10;
            small(g, figures[i][0] + ":", cx, cy, Ui.FAINT);
            int vx = (int) (font.width(figures[i][0] + ": ") * 0.75);
            small(g, Ui.clip(font, figures[i][1], (int) ((colW - vx - 4) / 0.75)), cx + vx, cy, Ui.INK);
        }
        int by = ty + 10 * ((figures.length + perRow - 1) / perRow) + 2;
        small(g, "Beds", x, by, Ui.FAINT);
        Ui.bar(g, x + 22, by, cw / 4, 6, hm.getInt("folk") == 0 ? 0 : hm.getInt("bedded") / (float) Math.max(1, hm.getInt("folk")), GREEN);
        small(g, Ui.clip(font, hm.getInt("bedded") + " of " + hm.getInt("folk") + " folk have a bed, " + hm.getInt("beds_made") + " made up, room for "
            + hm.getInt("room") + (hm.getInt("lodging") > 0 ? ", " + hm.getInt("lodging") + " lodging in a spare bed till they have a house" : "")
            + "; founders live rent-free till they can afford it, the rest rent, and buy when they have saved the price",
            (int) ((cw * 3 / 4 - 30) / 0.75)),
            x + 28 + cw / 4, by, Ui.MUTED);
        // [econ-housing] The housing market: its index and fortnight, prices and rents, the waiting against the empty,
        // the council's houses on the treasury's books, the house a folk is having built, and the last sale (HousingMarket).
        int hy = housingMarket(g, hm.getCompound("market"), x, by + 11, cw, mx, my) + 2;
        // Every household.
        int[] cols = { 0, cw * 26 / 100, cw * 42 / 100, cw * 55 / 100, cw * 61 / 100, cw * 80 / 100 };
        if (hy + 20 > y + ch - 10) {                                       // [ui29] no room for the table: say so, not draw it over the note
            small(g, Ui.clip(font, hm.getList("rows", Tag.TAG_COMPOUND).size() + " households: a bigger window (or a smaller GUI scale) lists them",
                (int) (cw / 0.75)), x, y + ch - 9, Ui.FAINT);
            return;
        }
        for (int i = 0; i < HOME_HEADS.length; i++) {                   // [ui] each head kept to its column
            int room = (i + 1 < cols.length ? cols[i + 1] : cw) - cols[i] - 2;
            String head = cw < 520 && i == 4 ? "Put by" : HOME_HEADS[i];
            small(g, Ui.clip(font, head, (int) (room / 0.75)), x + cols[i], hy, Ui.FAINT);
        }
        hy += 10;
        List<CompoundTag> rows = new ArrayList<>();
        ListTag rl = hm.getList("rows", Tag.TAG_COMPOUND);
        for (int i = 0; i < rl.size(); i++) rows.add(rl.getCompound(i));
        rows.sort(Comparator.comparing((CompoundTag r) -> r.getString("status")).thenComparing(r -> -r.getInt("saved")));
        int rowsFit = Math.max(1, (y + ch - 10 - hy) / 10);
        int start = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - rowsFit)));
        for (int i = start; i < Math.min(rows.size(), start + rowsFit); i++) {
            CompoundTag r = rows.get(i);
            boolean over = mx >= x && mx < x + cw && my >= hy - 1 && my < hy + 9;
            g.fill(x - 2, hy - 1, x + cw, hy + 9, over ? Ui.HI : i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
            String status = r.getString("status");
            CompoundTag loan = mortgages.get(r.getLong("anchor"));
            if (loan != null && status.equals("owns")) status = "owns, mortgaged";          // bought with the bank's loan (Bank)
            int sc = status.equals("owns, mortgaged") ? (loan != null && loan.getInt("missed") > 0 ? RED : BROWN) : status.equals("owns") ? GREEN
                : status.equals("saving") ? AMBER : status.equals("the leader's") ? PURPLE : status.equals("rent-free") ? BLUE : TEAL;
            g.fill(x - 2, hy - 1, x, hy + 9, sc);
            String rent = r.getBoolean("rent_free") ? "free (" + r.getInt("rent_due") + "c later)"
                : r.getInt("rent") == 0 ? "—" : r.getInt("rent") + "c" + (r.getInt("owed") > 0 ? " (owes " + r.getInt("owed") + ")" : "");
            CompoundTag dh = decorOf(r.getLong("anchor"));
            String[] cells = { r.getString("household"), where(r) + (dh == null ? "" : " · " + dh.getInt("score") + "/10"), status, rent };
            for (int c = 0; c < cells.length; c++) {
                int w = cols[c + 1] - cols[c] - 3;
                small(g, Ui.clip(font, cells[c], (int) (w / 0.75)), x + cols[c] + (c == 0 ? 2 : 0), hy + 1, c == 2 ? sc : Ui.INK);
            }
            // Toward the price: a bar, and the figures.
            int px = x + cols[4], pw = cols[5] - cols[4] - 4;
            int price = r.getInt("price"), saved = r.getInt("saved");
            if (loan != null && status.equals("owns, mortgaged")) {
                // Paid off so far, as a bar: what is left owing, and the week's payment.
                int lent = Math.max(1, loan.getInt("lent"));
                Ui.bar(g, px, hy + 1, pw / 2, 6, Math.min(1f, (lent - loan.getInt("principal")) / (float) lent), loan.getInt("missed") > 0 ? RED : BROWN);
                small(g, Ui.clip(font, "owes " + loan.getInt("owed") + ", " + loan.getInt("weekly") + "/wk", (int) ((pw / 2 - 3) / 0.75)), px + pw / 2 + 3, hy + 1, Ui.MUTED);
            } else if (status.equals("owns")) {
                small(g, Ui.clip(font, "bought" + (price > 0 ? " for " + price + "c" : ""), (int) (pw / 0.75)), px, hy + 1, GREEN);
            } else if (price > 0) {
                Ui.bar(g, px, hy + 1, pw / 2, 6, Math.min(1f, saved / (float) price), saved > 0 ? AMBER : Ui.EDGE_SOFT);
                small(g, saved + " of " + price + "c", px + pw / 2 + 3, hy + 1, Ui.MUTED);
            } else {
                small(g, "—", px, hy + 1, Ui.FAINT);
            }
            small(g, Ui.clip(font, (r.getBoolean("wants") ? "yes: " : "no: ") + r.getString("why"), (int) ((cw - cols[5]) / 0.75)),
                x + cols[5], hy + 1, r.getBoolean("wants") ? Ui.INK : Ui.MUTED);
            if (over) {
                List<Component> tip = new ArrayList<>();
                tip.add(Component.literal(r.getString("household")));
                tip.add(Component.literal(where(r) + " — " + r.getString("terms")));
                if (r.getInt("rent") > 0) tip.add(Component.literal("Rent " + r.getInt("rent") + ("flat".equals(r.getString("kind")) ? "c every other day" : "c a day")   // [flats]
                    + (r.getString("rent_note").isEmpty() ? "" : "; " + r.getString("rent_note"))));
                else if (r.getBoolean("rent_free")) tip.add(Component.literal("Rent-free: " + r.getString("rent_note")));
                if (price > 0 && loan == null) tip.add(Component.literal("Put by " + saved + " of " + price + "c"));
                if (loan != null) {
                    tip.add(Component.literal("Mortgage: owes the bank " + loan.getInt("owed") + "c of " + loan.getInt("lent") + " lent; " + loan.getInt("weekly")
                        + "c a week, about " + loan.getInt("weeks_left") + " weeks to go").withColor(0xFFC9A26B));
                    if (loan.getInt("missed") > 0) tip.add(Component.literal("Behind: " + loan.getInt("arrears") + "c, " + loan.getInt("missed")
                        + " missed — three and the bank takes it back").withColor(0xFFE07070));
                } else if (refused.containsKey(r.getLong("anchor"))) {
                    tip.add(Component.literal("The bank: no mortgage yet — " + refused.get(r.getLong("anchor"))));
                }
                tip.add(Component.literal((r.getBoolean("wants") ? "Wants a house of its own: " : "Content to rent: ") + r.getString("why")));
                if (dh != null) {
                    tip.add(Component.literal("Furnished " + dh.getInt("score") + " of 10" + (dh.getString("line").isEmpty() ? " — bare as yet"
                        : ": " + dh.getString("line"))));
                    if (!dh.getString("waiting").isEmpty()) tip.add(Component.literal("Waiting on the stores for " + dh.getString("waiting")));
                    if (!dh.getString("colours").isEmpty()) tip.add(Component.literal("Favourite colours: " + dh.getString("colours")));
                }
                CompoundTag mk = homeMakingOf(r.getLong("anchor"));        // [home-making] set up by its own household; its stocks
                if (mk != null) {
                    tip.add(Component.literal("Set up " + mk.getInt("in") + " of " + mk.getInt("of") + (mk.getBoolean("settled") ? ", the basics all in" : "")
                        + (mk.getString("by").isEmpty() ? "" : " — by " + mk.getString("by"))).withColor(0xFF9CC79C));
                    if (!mk.getString("wants").isEmpty()) tip.add(Component.literal("Still wants " + mk.getString("wants")));
                    if (!mk.getString("stocks").isEmpty()) tip.add(Component.literal("Keeps " + mk.getString("stocks")));
                    if (!mk.getString("short").isEmpty()) tip.add(Component.literal("Short of " + mk.getString("short")).withColor(0xFFE0A070));
                }
                hover = tip;
                hoverX = mx;
                hoverY = my;
            }
            hy += 10;
        }
        if (rows.isEmpty()) small(g, "No household has a house yet.", x, hy, Ui.MUTED);
        ListTag waits = data.getCompound("decor").getList("wants", Tag.TAG_STRING);
        String waiting = waits.isEmpty() ? "" : " · homes wait on the stores for " + waits.getString(0)
            + (waits.size() > 1 ? " and " + (waits.size() - 1) + " more" : "");
        small(g, Ui.clip(font, rows.size() + " households · the mouse over a row for the whole of it" + (rows.size() > rowsFit ? " · scroll for more" : "")
            + waiting, (int) (cw / 0.75)), x, y + ch - 9, Ui.FAINT);
    }

    /**
     * [econ-housing] The Homes page's market strip (HousingMarket.report): the index with its fortnight drawn small and
     * the week's move; a house's and a manor's price and rent; the households waiting and outgrowing against the homes
     * empty; the council's houses as the treasury's books cost them; then the house a folk is having built, a bar of
     * what is laid and its bill, else the last built; and the last sale. The mouse over it for the bill item by item,
     * the plans folk are saving for, and every sale kept. Returns the line under it.
     */
    private int housingMarket(GuiGraphics g, CompoundTag m, int x, int y, int cw, int mx, int my) {
        if (m.isEmpty()) return y;
        int index = m.getInt("index"), week = m.getInt("week");
        int col = index > 1050 ? RED : index < 950 ? TEAL : GREEN;
        String head = "Housing market " + String.format(java.util.Locale.ROOT, "%.2f", index / 1000.0) + (week > 0 ? " up " + week + "%" : week < 0
            ? " down " + (-week) + "%" : " steady") + " this week";
        small(g, head, x, y, col);
        // The fortnight of the index, as little bars from six tenths to nearly twice what a house costs to build.
        int[] hist = m.getIntArray("history");
        int sx = x + (int) (font.width(head) * 0.75) + 4, bw = 3;
        for (int i = 0; i < hist.length; i++) {
            int hgt = Math.max(1, Math.min(8, (hist[i] - 600) * 8 / 1200));
            g.fill(sx + i * bw, y + 8 - hgt, sx + i * bw + bw - 1, y + 8, hist[i] > 1000 ? RED : TEAL);
        }
        int rx = sx + Math.max(hist.length, 1) * bw + 6;
        String prices = "a house " + m.getInt("house_price") + "c, " + m.getInt("house_rent") + "c a day · a manor " + m.getInt("manor_price") + "c, "
            + m.getInt("manor_rent") + "c a day · " + m.getInt("waiting") + " waiting, " + m.getInt("outgrowing") + " outgrowing against "
            + m.getInt("empty") + " empty" + (m.getInt("council_houses") > 0 ? " · the council's " + m.getInt("council_houses") + " houses cost "
            + (m.getInt("council_blocks") + m.getInt("council_labour")) + "c to build" : "");
        small(g, Ui.clip(font, prices, (int) ((x + cw - rx) / 0.75)), rx, y, Ui.MUTED);
        int y2 = y + 10;
        String second;
        CompoundTag b = m.getCompound("build");
        if (!b.isEmpty()) {
            int cells = Math.max(1, b.getInt("cells"));
            small(g, "Building", x, y2, AMBER);
            Ui.bar(g, x + 32, y2, cw / 8, 6, Math.min(1f, b.getInt("laid") / (float) cells), AMBER);
            second = b.getString("names") + "'s " + b.getString("design") + " at " + b.getString("address") + ", " + (100 * b.getInt("laid") / cells)
                + "% · the bill " + b.getInt("total") + "c: blocks " + b.getInt("blocks") + ", labour " + b.getInt("labour") + ", plot " + b.getInt("plot")
                + ", furnishing " + b.getInt("furnish") + ", permit " + b.getInt("permit") + (b.getInt("loan") > 0 ? " (" + b.getInt("loan") + " on a mortgage)" : "")
                + (b.getString("waiting").isEmpty() ? "" : " · " + b.getString("waiting"));
            small(g, Ui.clip(font, second, (int) ((cw - 40 - cw / 8) / 0.75)), x + 36 + cw / 8, y2, Ui.INK);
        } else {
            ListTag built = m.getList("built", Tag.TAG_COMPOUND), sales = m.getList("sales", Tag.TAG_COMPOUND);
            List<String> bits = new ArrayList<>();
            if (!built.isEmpty()) bits.add("built for themselves: " + built.getCompound(0).getString("names") + "'s " + built.getCompound(0).getString("design")
                + ", " + built.getCompound(0).getInt("total") + "c");
            if (!sales.isEmpty()) bits.add("last sold: " + sales.getCompound(0).getString("where") + " for " + sales.getCompound(0).getInt("price") + "c"
                + ("council".equals(sales.getCompound(0).getString("kind")) ? " to the council" : " to " + sales.getCompound(0).getString("buyer")));
            if (bits.isEmpty()) bits.add(m.getBoolean("open") ? "no house of a folk's own yet: the households save for one" : "every house is the council's: folk build their own past the Wood Age, in a town of sixteen");
            small(g, Ui.clip(font, String.join(" · ", bits), (int) (cw / 0.75)), x, y2, Ui.MUTED);
        }
        if (mx >= x && mx < x + cw && my >= y - 1 && my < y2 + 9) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal("The housing market: " + String.format(java.util.Locale.ROOT, "%.2f", index / 1000.0)
                + " — 1.00 is what a house costs to build (its blocks at the town's prices and its builders' hours)"));
            tip.add(Component.literal("Wanting a home: " + m.getInt("waiting") + " waiting, " + m.getInt("outgrowing") + " outgrowing, "
                + m.getInt("saving") + " tenants saving to buy; standing empty: " + m.getInt("empty") + ". Scarce, prices and rents rise; empty, they fall."));
            if (!b.isEmpty()) {
                tip.add(Component.literal(b.getString("names") + "'s " + b.getString("design") + ": " + b.getInt("laid") + " of " + b.getInt("cells")
                    + " blocks laid; " + b.getInt("paid") + "c of " + b.getInt("total") + "c paid out" + (b.getString("builders").isEmpty() ? ""
                    : "; the builders: " + b.getString("builders"))).withColor(0xFFE0B060));
                ListTag pl = b.getList("prices", Tag.TAG_STRING);
                StringBuilder sb = new StringBuilder("Its blocks at: ");
                for (int i = 0; i < pl.size(); i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(pl.getString(i));
                    if (sb.length() > 90) { tip.add(Component.literal(sb.toString())); sb = new StringBuilder("  "); }
                }
                if (sb.length() > 2) tip.add(Component.literal(sb.toString()));
            }
            ListTag plans = m.getList("plans", Tag.TAG_COMPOUND);
            for (int i = 0; i < plans.size(); i++) {
                CompoundTag p = plans.getCompound(i);
                tip.add(Component.literal("Saving: " + p.getString("name") + " for a " + p.getString("design") + " (" + p.getInt("have") + " of about "
                    + p.getInt("total") + "c) — " + p.getString("why")).withColor(0xFFA0A0A0));
            }
            ListTag sales = m.getList("sales", Tag.TAG_COMPOUND);
            for (int i = 0; i < Math.min(5, sales.size()); i++) {
                CompoundTag s = sales.getCompound(i);
                tip.add(Component.literal("Day " + s.getLong("day") + ": " + s.getString("seller") + " sold " + s.getString("where") + " for " + s.getInt("price") + "c"
                    + ("council".equals(s.getString("kind")) ? " to the council (the going price " + s.getInt("going") + "c)" : " to " + s.getString("buyer"))));
            }
            hover = tip;
            hoverX = mx;
            hoverY = my;
        }
        return y2 + 10;
    }

    /** [home-making] A home's own setting-up and stocks from the books (HomeMaking.report), by its anchor; null if none. */
    private CompoundTag homeMakingOf(long anchor) {
        ListTag l = data.getCompound("homemaking").getList("houses", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getLong("anchor") == anchor) return l.getCompound(i);
        return null;
    }

    /** A house's furnishing from the books (Decor), by its anchor; null if not counted. */
    private CompoundTag decorOf(long anchor) {
        ListTag l = data.getCompound("decor").getList("houses", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getLong("anchor") == anchor) return l.getCompound(i);
        return null;
    }

    private void stores(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        CompoundTag now = now();
        // The charts on the left; the storehouse itself — its books, its staff, its run list — on the right.
        int lw = cw * 11 / 20, rx = x + lw + 8, rw = cw - lw - 8;
        int half = (lw - 6) / 2, chartH = (ch - 49) / 2;     // [economy] a line more under the charts: the work put away
        chart(g, x, y, half, chartH, "Food in the stores", mx, my, new Series("Food", series("food"), GREEN));
        int[] fd = series("food_days10");
        chart(g, x + half + 6, y, half, chartH, "Days of food put by (tenths)", mx, my, new Series("Days ×10", fd, AMBER));
        int y2 = y + chartH + 14;
        chart(g, x, y2, half, chartH, "Timber and stone", mx, my, new Series("Logs", series("logs"), BROWN), new Series("Stone", series("stone"), GREY));
        chart(g, x + half + 6, y2, half, chartH, "Coal and iron", mx, my, new Series("Coal", series("coal"), 0xFF222222), new Series("Iron", series("iron"), RED));
        int ty = y2 + chartH + 12;
        String[] keys = { "food", "logs", "stone", "coal", "iron", "diamond", "obsidian" };
        StringBuilder sb = new StringBuilder("Now: ");
        for (String k : keys) sb.append(k).append(' ').append(now.getInt(k)).append("  ");
        small(g, Ui.clip(font, sb.toString(), (int) (lw / 0.75)), x, ty, Ui.INK);
        small(g, Ui.clip(font, "The larder's books: " + now.getString("food_books"), (int) (lw / 0.75)), x, ty + 9, Ui.MUTED);
        // [economy] The day's work put away: how many hands banked at noon and at dusk (PutAway).
        if (!now.getString("put_away").isEmpty()) small(g, Ui.clip(font, "Put away: " + now.getString("put_away"), (int) (lw / 0.75)), x, ty + 18, Ui.MUTED);
        storehouse(g, rx, y, rw, ch, mx, my);
    }

    /**
     * The Stores page's right-hand side: the Village Storehouse's day (Annals.snapshot "storehouse",
     * entity/Storekeeping): its slots, its storekeeper, what went in and out and who served the
     * requests, its last tidy; its staff — the storekeeper and the couriers, their runs and what they
     * are doing now; and its run list, under way and waiting. A line too long for the column shows
     * whole under the mouse.
     */
    private void storehouse(GuiGraphics g, int x, int y, int w, int ch, int mx, int my) {
        CompoundTag s = data.getCompound("storehouse");
        int bottom = y + ch - 2, wide = (int) (w / 0.75);
        int[] ry = { y };
        java.util.function.BiConsumer<String, Integer> row = (text, colour) -> {
            if (ry[0] > bottom - 9) return;
            String shown = Ui.clip(font, text, wide);
            small(g, shown, x, ry[0], colour);
            if (!shown.equals(text) && mx >= x && mx < x + w && my >= ry[0] && my < ry[0] + 9) {
                hover = new ArrayList<>();
                for (FormattedCharSequence l : TextCache.split(font, text, 220)) hover.add(Component.literal(toPlain(l)));
                hoverX = mx;
                hoverY = my;
            }
            ry[0] += 9;
        };
        Ui.section(g, font, "The storehouse", x, ry[0], w);
        ry[0] += 12;
        if (s.isEmpty() || !s.getBoolean("stands")) {
            row.accept("No Village Storehouse stands yet: the stores are the chests at the heart.", Ui.MUTED);
        } else if (s.contains("slots")) {
            row.accept(s.getInt("used") + " of " + s.getInt("slots") + " slots used · " + s.getInt("free") + " free", Ui.INK);
        }
        String keeper = s.getString("keeper");
        row.accept(keeper.isEmpty() ? "No storekeeper: folk serve themselves." : "Storekeeper " + keeper + ", " + s.getString("keeper_doing"),
            keeper.isEmpty() ? Ui.WARN : s.getBoolean("on_duty") ? Ui.GOOD : Ui.MUTED);
        row.accept("Today " + s.getInt("in") + " in, " + s.getInt("out") + " out · requests " + s.getInt("served") + " served, "
            + s.getInt("self") + " self-served", Ui.INK);
        row.accept(s.getInt("runs") + " courier runs, " + s.getInt("run_goods") + " carried, " + s.getInt("deliveries") + " loads in", Ui.INK);
        // The street sweeper (entity/Sweepers): swept in today, and what is lying about the town now.
        if (s.contains("lying")) row.accept(s.getInt("swept") + " swept in today · lying about the town: " + s.getInt("lying")
            + (s.getInt("lying") == 1 ? " item" : " items") + " (" + s.getInt("sweepable") + " for the broom)",
            s.getInt("lying") > 40 ? Ui.WARN : Ui.INK);
        if (s.contains("tidy")) {
            CompoundTag t = s.getCompound("tidy");
            row.accept("Last tidy (" + t.getString("by") + ", " + t.getLong("ago") + "s ago): " + t.getInt("before") + " slots to "
                + t.getInt("after") + ", " + t.getInt("merged") + " stacks merged, " + t.getInt("free") + " free", Ui.MUTED);
        }
        ListTag staff = s.getList("staff", Tag.TAG_COMPOUND);
        if (!staff.isEmpty() && ry[0] < bottom - 30) {
            ry[0] += 3;
            Ui.section(g, font, "Staff", x, ry[0], w);
            ry[0] += 12;
            for (int i = 0; i < staff.size(); i++) {
                CompoundTag f = staff.getCompound(i);
                boolean courier = f.getString("role").equals("courier"), sweeper = f.getString("role").equals("sweeper");
                row.accept(f.getString("name") + " (" + f.getString("role") + ", " + f.getInt("wage") + "c a day)"
                    + (courier ? " " + f.getInt("runs") + " runs, " + f.getInt("moved") + " carried" : "")
                    + (sweeper ? " " + f.getInt("swept") + " swept in today" : courier && f.getInt("swept") > 0 ? ", " + f.getInt("swept") + " swept" : "")
                    + " — " + f.getString("doing"),
                    courier || sweeper ? Ui.INK : Ui.GOOD);
            }
        }
        ListTag running = s.getList("running", Tag.TAG_COMPOUND), queued = s.getList("queued", Tag.TAG_COMPOUND);
        if (ry[0] < bottom - 30) {
            ry[0] += 3;
            Ui.section(g, font, "Run list" + (s.getInt("queued_n") > 0 ? " (" + s.getInt("queued_n") + " waiting)" : ""), x, ry[0], w);
            ry[0] += 12;
            if (running.isEmpty() && queued.isEmpty()) row.accept("Nothing to run just now.", Ui.MUTED);
            for (int i = 0; i < running.size(); i++) {
                CompoundTag r = running.getCompound(i);
                row.accept("▶ " + r.getString("what") + " — " + r.getString("courier") + ", " + r.getString("stage"), Ui.INK);
            }
            for (int i = 0; i < queued.size(); i++) row.accept("· " + queued.getCompound(i).getString("what"), Ui.MUTED);
        }
        ListTag items = s.getList("items", Tag.TAG_COMPOUND);
        if (!items.isEmpty() && ry[0] < bottom - 20) {
            ry[0] += 3;
            Ui.section(g, font, "The day's books: in / out", x, ry[0], w);
            ry[0] += 12;
            for (int i = 0; i < items.size(); i++) {
                CompoundTag r = items.getCompound(i);
                row.accept(r.getString("name") + "  " + r.getInt("in") + " / " + r.getInt("out"), Ui.INK);
            }
            ListTag folk = s.getList("folk", Tag.TAG_COMPOUND);
            List<String> who = new ArrayList<>();
            for (int i = 0; i < Math.min(4, folk.size()); i++) {
                CompoundTag r = folk.getCompound(i);
                who.add(r.getString("name") + " " + r.getInt("brought") + "/" + r.getInt("took"));
            }
            if (!who.isEmpty()) row.accept("Brought/took: " + String.join(", ", who), Ui.MUTED);
        }
    }

    /** A line of formatted text back to plain text (for a tooltip). */
    private static String toPlain(FormattedCharSequence seq) {
        StringBuilder sb = new StringBuilder();
        seq.accept((i, style, cp) -> { sb.appendCodePoint(cp); return true; });
        return sb.toString();
    }

    // ------------------------------------------------------------------ the stock

    /** The Stock page's kind (null for all), sort column and way, and what is typed to find. */
    private String stockKind;
    private int stockSort = 1;
    private boolean stockDown = true;
    /** [folk-ui] What is typed on a page that finds things (Folk, Stock, News), by page: kept while the books are open. */
    private final java.util.Map<String, String> finds = new java.util.HashMap<>();
    private static final java.util.Set<String> SEARCHABLE = java.util.Set.of("Folk", "Stock", "News", "Inventions");   // [screens13] Inventions

    /** What is typed on this page, "" for nothing yet; null when the page finds nothing. */
    @javax.annotation.Nullable
    private String findText() {
        return SEARCHABLE.contains(page()) ? finds.getOrDefault(page(), "") : null;
    }

    private static final String[] STOCK_HEADS = { "Item", "In store", "Stacks", "Storehouse", "Chests", "On the way", "Each", "Worth", "Kept back" };

    /**
     * Stock: everything the village holds, item by item, with its icon: how many in all and in how many
     * stacks, how many in the storehouse and how many in the other store chests, how many more are on
     * their way in the workers' production chests, what one is worth and what they all are, and how
     * many the village keeps back from its makers and why. A kind along the top; type to find a thing;
     * click a heading to sort; the mouse over a row for the whole of it. What the next age wants is
     * marked. Five cards along the top: things in store, kinds, their worth, the storehouse's slots, and
     * what is on its way in.
     */
    private void stock(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        CompoundTag st = data.getCompound("stock");
        List<CompoundTag> rows = new ArrayList<>();
        ListTag l = st.getList("rows", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) rows.add(l.getCompound(i));
        long way = 0;
        for (CompoundTag r : rows) way += r.getLong("way");
        int cardW = (cw - 4 * 4) / 5, cardH = 30;
        card(g, x, y, cardW, cardH, "In store", num(st.getLong("total")), "things, all told", GREEN);
        card(g, x + (cardW + 4), y, cardW, cardH, "Kinds", Integer.toString(st.getInt("kinds")), "different things", PURPLE);
        card(g, x + 2 * (cardW + 4), y, cardW, cardH, "Worth", num(st.getInt("worth")) + "c", "at the market's prices", AMBER);
        int used = st.getInt("slots_used"), all = st.getInt("slots_all");
        card(g, x + 3 * (cardW + 4), y, cardW, cardH, "Storehouse", st.getBoolean("storehouse") ? used + "/" + all : "none yet",
            st.getBoolean("storehouse") ? (all == 0 ? 0 : used * 100 / all) + "% of its slots, " + st.getInt("chests") + " chests more"
                : st.getInt("chests") + " store chests", BLUE);
        card(g, x + 4 * (cardW + 4), y, cardW, cardH, "On the way", num(way), "in " + st.getInt("work_chests") + " work chests", TEAL);
        // The kinds, and what is typed.
        int ky = y + cardH + 4, kx = x;
        for (int i = 0; i < KINDS.length; i++) {
            String k = KINDS[i];
            boolean on = k.equals("all") ? stockKind == null : k.equals(stockKind);
            int kw = (int) (font.width(KIND_WORDS[i]) * 0.75) + 8;
            g.fill(kx, ky, kx + kw, ky + 10, on ? Ui.ROW_PICK : Ui.ROW);
            g.renderOutline(kx, ky, kw, 10, Ui.EDGE_SOFT);
            small(g, KIND_WORDS[i], kx + 4, ky + 2, on ? Ui.GOOD : Ui.MUTED);
            final String pick = k.equals("all") ? null : k;
            zones.add(new Zone(kx, ky, kx + kw, ky + 10, () -> { stockKind = pick; scroll = 0; }));
            kx += kw + 2;
        }
        String stockFind = finds.getOrDefault("Stock", "");
        String findText = stockFind.isEmpty() ? "Type to find a thing" : "Find: " + stockFind + "_";
        int fw = (int) (font.width(findText) * 0.75) + 8;
        g.fill(x + cw - fw, ky, x + cw, ky + 10, Ui.ROW);
        g.renderOutline(x + cw - fw, ky, fw, 10, Ui.EDGE_SOFT);
        small(g, findText, x + cw - fw + 4, ky + 2, stockFind.isEmpty() ? Ui.FAINT : Ui.INK);
        // The table.
        List<CompoundTag> shown = new ArrayList<>();
        String find = stockFind.toLowerCase(Locale.ROOT);
        for (CompoundTag r : rows) {
            if (stockKind != null && !stockKind.equals(r.getString("kind"))) continue;
            if (!find.isEmpty() && !itemName(r.getString("id")).toLowerCase(Locale.ROOT).contains(find)
                && !r.getString("id").contains(find)) continue;
            shown.add(r);
        }
        Comparator<CompoundTag> order = switch (stockSort) {
            case 0 -> Comparator.comparing((CompoundTag r) -> itemName(r.getString("id")));
            case 2 -> Comparator.comparingLong((CompoundTag r) -> r.getLong("stacks"));
            case 3 -> Comparator.comparingLong((CompoundTag r) -> r.getLong("house"));
            case 4 -> Comparator.comparingLong((CompoundTag r) -> r.getLong("chests"));
            case 5 -> Comparator.comparingLong((CompoundTag r) -> r.getLong("way"));
            case 6 -> Comparator.comparingInt((CompoundTag r) -> r.getInt("each100"));
            case 7 -> Comparator.comparingDouble((CompoundTag r) -> r.getInt("each100") * (double) r.getLong("n"));
            case 8 -> Comparator.comparingInt((CompoundTag r) -> r.getInt("kept"));
            default -> Comparator.comparingLong((CompoundTag r) -> r.getLong("n"));
        };
        shown.sort(stockDown ? order.reversed() : order);
        int ty = ky + 14;
        int nameW = cw * 26 / 100, figW = (cw - nameW) / (STOCK_HEADS.length - 1 + 1);
        int[] cols = new int[STOCK_HEADS.length];
        for (int i = 1; i < cols.length; i++) cols[i] = nameW + (i - 1) * figW;
        int noteX = nameW + (STOCK_HEADS.length - 1) * figW;
        for (int i = 0; i < STOCK_HEADS.length; i++) {
            int cx0 = cols[i], cx1 = i + 1 < cols.length ? cols[i + 1] : noteX;
            String hd = STOCK_HEADS[i] + (i == stockSort ? (stockDown ? "▼" : "▲") : "");
            small(g, Ui.clip(font, hd, (int) ((cx1 - cx0 - 2) / 0.75)), x + cx0, ty, i == stockSort ? Ui.GOOD : Ui.FAINT);
            final int col = i;
            zones.add(new Zone(x + cx0, ty, x + cx1, ty + 9, () -> {
                if (stockSort == col) stockDown = !stockDown; else { stockSort = col; stockDown = col != 0; }
            }));
        }
        small(g, "Note", x + noteX, ty, Ui.FAINT);
        int ry = ty + 10;
        int fit = Math.max(1, (y + ch - 12 - ry) / 10);
        int start = Math.max(0, Math.min(scroll, Math.max(0, shown.size() - fit)));
        for (int i = start; i < Math.min(shown.size(), start + fit); i++) {
            CompoundTag r = shown.get(i);
            String id = r.getString("id");
            boolean over = mx >= x && mx < x + cw && my >= ry - 1 && my < ry + 9;
            g.fill(x - 2, ry - 1, x + cw, ry + 9, over ? Ui.HI : i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
            if (r.getBoolean("wanted")) g.fill(x - 2, ry - 1, x, ry + 9, AMBER);
            icon(g, id, x, ry - 1, 0.6F);
            double each = r.getInt("each100") / 100.0;
            String[] cells = { itemName(id), num(r.getLong("n")), num(r.getLong("stacks")), num(r.getLong("house")), num(r.getLong("chests")),
                r.getLong("way") > 0 ? "+" + num(r.getLong("way")) : "—", each > 0 ? num(each) + "c" : "—",
                each > 0 ? num(each * r.getLong("n")) + "c" : "—", r.getInt("kept") > 0 ? num(r.getInt("kept")) : "—" };
            for (int c = 0; c < cells.length; c++) {
                int colW = (c + 1 < cols.length ? cols[c + 1] : noteX) - cols[c] - 2 - (c == 0 ? 11 : 0);
                small(g, Ui.clip(font, cells[c], (int) (colW / 0.75)), x + cols[c] + (c == 0 ? 11 : 0), ry + 1,
                    c == 5 && r.getLong("way") > 0 ? Ui.GOOD : c == 8 && r.getInt("kept") > 0 ? AMBER : Ui.INK);
            }
            String note = r.getBoolean("wanted") ? "wanted for the next age" : r.getInt("kept") > 0 ? r.getString("why")
                : r.getLong("marked") > 0 ? r.getLong("marked") + " marked or enchanted" : "";
            small(g, Ui.clip(font, note, (int) ((cw - noteX - 2) / 0.75)), x + noteX, ry + 1, r.getBoolean("wanted") ? AMBER : Ui.MUTED);
            if (over) {
                List<Component> tip = new ArrayList<>();
                tip.add(Component.literal(itemName(id)));
                tip.add(Component.literal(num(r.getLong("n")) + " in store, in " + num(r.getLong("stacks")) + " stacks").withColor(0x9EE07A));
                tip.add(Component.literal(num(r.getLong("house")) + " in the storehouse, " + num(r.getLong("chests")) + " in the other store chests"));
                if (r.getLong("way") > 0) tip.add(Component.literal(num(r.getLong("way")) + " more in the workers' chests, waiting for the couriers"));
                if (each > 0) tip.add(Component.literal(num(each) + "c each; " + num(each * r.getLong("n")) + "c all told").withColor(0xE8C46A));
                if (r.getInt("kept") > 0) tip.add(Component.literal(num(r.getInt("kept")) + " kept back from the makers: " + r.getString("why")));
                if (r.getLong("marked") > 0) tip.add(Component.literal(num(r.getLong("marked")) + " are somebody's marked work, or enchanted"));
                if (r.getBoolean("wanted")) tip.add(Component.literal("The village's next age wants this").withColor(0xE8A94A));
                hover = tip;
                hoverX = mx;
                hoverY = my;
            }
            ry += 10;
        }
        if (shown.isEmpty()) small(g, rows.isEmpty() ? "The stores are empty." : "Nothing in store of that.", x, ry + 2, Ui.MUTED);
        small(g, Ui.clip(font, shown.size() + " of " + rows.size() + " things · click a heading to sort · type to find · the mouse over a row for the whole of it"
            + (shown.size() > fit ? " · scroll for more" : "") + " · amber: wanted for the next age", (int) (cw / 0.75)), x, y + ch - 9, Ui.FAINT);
    }

    private void why(GuiGraphics g, int x, int y, int cw, int ch) {
        CompoundTag now = now();
        int half = cw * 3 / 5;
        Ui.section(g, font, "What is driving growth, and what is holding it back", x, y, half);
        int dy = y + 12;
        int keep = 16 + 9 * DistrictMap.whyLines(data);                  // room kept for where they live, below
        for (String d : strings("drivers")) {
            if (dy > y + ch - 10 - keep) break;
            dy = driverLine(g, d, x, dy, half, 3);
            dy += 2;
        }
        // Where they live: the homes in the crafts' smoke and din, and the homes by the park (Quarters).
        DistrictMap.why(g, font, data, x, Math.max(dy + 4, y + ch - keep), half, y + ch);
        int rx = x + half + 8, rw = cw - half - 8, ry = y;
        Ui.section(g, font, "Contentment " + now.getInt("content") + "/100", rx, ry, rw);
        ry += 12;
        // Each part out of what it can come to (food and mood a quarter each, beds a fifth, and so on).
        String[] parts = { "Food", "Homes", "Mood", "Safety", "Amenities", "Wages", "Rest day" };
        int[] vals = now.getIntArray("content_parts"), most = now.getIntArray("content_max");
        for (int i = 0; i < parts.length && i < vals.length; i++) {
            int max = i < most.length ? Math.max(1, most[i]) : 100;
            float frac = vals[i] / (float) max;
            g.drawString(font, parts[i], rx, ry, Ui.INK, false);
            Ui.bar(g, rx + 56, ry, rw - 56 - 34, 8, frac, frac >= 0.6f ? GREEN : frac >= 0.35f ? AMBER : RED);
            Ui.right(g, font, vals[i] + "/" + max, rx + rw, ry, Ui.MUTED);
            ry += 11;
        }
        ry += 4;
        Ui.section(g, font, "Short of", rx, ry, rw);
        ry += 12;
        List<String> needs = strings("needs");
        if (needs.isEmpty()) { small(g, "Nothing: about to come of age.", rx, ry, Ui.GOOD); ry += 9; }
        for (String n : needs) {
            if (ry > y + ch - 40) break;
            for (FormattedCharSequence line : TextCache.split(font, "· " + n, (int) (rw / 0.75))) { small(g, line, rx, ry, Ui.INK); ry += 9; }
        }
        ry += 4;
        Ui.section(g, font, "Next to build", rx, ry, rw);
        ry += 12;
        for (FormattedCharSequence line : TextCache.split(font, now.getString("next"), (int) (rw / 0.75))) {
            if (ry > y + ch - 9) break;
            small(g, line, rx, ry, Ui.MUTED);
            ry += 9;
        }
        if (!now.getString("set_aside").isEmpty() && ry < y + ch - 18) {
            for (FormattedCharSequence line : TextCache.split(font, "Set aside: " + now.getString("set_aside"), (int) (rw / 0.75))) {
                if (ry > y + ch - 9) break;
                small(g, line, rx, ry, Ui.WARN);
                ry += 9;
            }
        }
    }

    /** What each head makes and is worth, how content they are, and how the town has come on. */
    private void trends(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        int half = (cw - 6) / 2, chartH = (ch - 30) / 2;
        int[] out = series("output"), adults = series("adults"), worth = series("worth"), pop = series("pop");
        int[] perHand = new int[out.length], perHead = new int[worth.length];
        for (int i = 0; i < out.length; i++) perHand[i] = i < adults.length && adults[i] > 0 ? Math.round(out[i] / (float) adults[i]) : 0;
        for (int i = 0; i < worth.length; i++) perHead[i] = i < pop.length && pop[i] > 0 ? Math.round(worth[i] / (float) pop[i]) : 0;
        chart(g, x, y, half, chartH, "Made per grown folk a day (coins' worth)", mx, my, new Series("Per hand", perHand, GREEN));
        chart(g, x + half + 6, y, half, chartH, "Worth per head (coins)", mx, my, new Series("Per head", perHead, PURPLE));
        int y2 = y + chartH + 14;
        chart(g, x, y2, half, chartH, "Contentment, idle hands and the watch", mx, my, new Series("Content", series("content"), AMBER),
            new Series("Idle", series("idle"), RED), new Series("Guards", series("guards"), GREY));
        chart(g, x + half + 6, y2, half, chartH, "Buildings and renown", mx, my, new Series("Buildings", series("buildings"), BROWN),
            new Series("Renown", series("renown"), TEAL), new Series("Age", series("age"), BLUE));
    }

    /** The village as a society: its ages, its moods, how its money is spread, its natures, skills, families and friendships. */
    private void society(GuiGraphics g, int x, int y, int cw, int ch) {
        CompoundTag so = data.getCompound("society");
        int col = (cw - 16) / 3;
        int bottom = y + ch - 2;
        // The first column: the age pyramid and how they feel.
        int cx = x, cy = y;
        Ui.section(g, font, "Ages (in years)", cx, cy, col);
        cy += 12;
        int[] ages = so.getIntArray("ages");
        int most = 1;
        for (int a : ages) most = Math.max(most, a);
        for (int i = ages.length - 1; i >= 0; i--) {
            String band = i == 9 ? "90+" : (i * 10) + "-" + (i * 10 + 9);
            small(g, band, cx, cy + 1, Ui.MUTED);
            int bw = col - 50;
            int len = Math.round(bw * ages[i] / (float) most);
            int colour = i < 2 ? PINK : i >= 7 ? GREY : BLUE;
            g.fill(cx + 28, cy, cx + 28 + Math.max(ages[i] > 0 ? 1 : 0, len), cy + 7, colour);
            Ui.right(g, font, Integer.toString(ages[i]), cx + col, cy, Ui.MUTED);
            cy += 9;
        }
        small(g, so.getInt("children") + " children, " + so.getInt("grown") + " grown, " + so.getInt("old") + " old", cx, cy + 1, Ui.MUTED);
        cy += 14;
        Ui.section(g, font, "How they feel", cx, cy, col);
        cy += 12;
        String[] moodNames = { "Miserable", "Low", "So-so", "Good", "Joyful" };
        int[] moodCol = { RED, AMBER, GREY, GREEN, TEAL };
        int[] moods = so.getIntArray("moods");
        int folk = 0;
        for (int m : moods) folk += m;
        for (int i = moods.length - 1; i >= 0 && cy < bottom - 8; i--) {
            small(g, moodNames[i], cx, cy + 1, Ui.MUTED);
            Ui.bar(g, cx + 44, cy, col - 44 - 22, 7, folk == 0 ? 0 : moods[i] / (float) folk, moodCol[i]);
            Ui.right(g, font, Integer.toString(moods[i]), cx + col, cy, Ui.MUTED);
            cy += 9;
        }
        // Where they live has a say in it (Quarters): the crafts' smoke and din, the park.
        if (cy < bottom - 16) {
            String where = so.getInt("smoky") + " live in the smoke or din; " + so.getInt("parkside") + " by the park"
                + (so.getInt("at_park") > 0 ? " (" + so.getInt("at_park") + " there now)" : "");
            for (FormattedCharSequence line : TextCache.split(font, where, (int) (col / 0.75))) {
                if (cy > bottom - 8) break;
                small(g, line, cx, cy + 2, so.getInt("smoky") > 0 ? Ui.WARN : Ui.MUTED);
                cy += 9;
            }
        }
        // [roles-a] Their health (Health.report): who is down, the infirmary's beds, the healers, and today's care.
        CompoundTag care = data.getCompound("care");
        if (care.contains("sick") && cy < bottom - 30) {
            cy += 4;
            Ui.section(g, font, "Health", cx, cy, col);
            cy += 12;
            int sick = care.getInt("sick"), laid = care.getInt("laid");
            String healers = care.getString("healers");
            String[] rows = {
                sick == 0 && laid == 0 ? "Everyone is well" : sick + (sick == 1 ? " down with a cold" : " down with colds") + ", " + laid + " laid up",
                !care.getBoolean("infirmary") ? "No infirmary yet" : "Infirmary: " + care.getInt("beds_taken") + " of " + care.getInt("beds") + " beds taken",
                !healers.isEmpty() ? (healers.contains(",") ? "Healers: " : "Healer: ") + healers
                    : care.getInt("healers_wanted") > 0 ? "Healer: wanted, not yet chosen" : "No healer: the care crew sees to them",
                "Today: " + care.getInt("tended") + " seen to, " + care.getInt("remedies") + " with a remedy" };
            for (int i = 0; i < rows.length && cy < bottom - 8; i++) {
                small(g, Ui.clip(font, rows[i], (int) (col / 0.75)), cx, cy, i == 0 && sick > 0 ? Ui.WARN : Ui.MUTED);
                cy += 9;
            }
        }
        // The second column: the money and the families.
        cx = x + col + 8;
        cy = y;
        int gini = so.getInt("gini");
        Ui.section(g, font, "How the money is spread", cx, cy, col);
        cy += 12;
        String word = gini < 25 ? "evenly" : gini < 40 ? "fairly" : gini < 55 ? "unevenly" : "very unevenly";
        boolean savings = so.getInt("median") > 0 || so.getInt("top_tenth") > 0;
        small(g, savings ? "Spread " + word + " (Gini " + gini + " of 100)" : "No savings yet: every purse is empty", cx, cy, Ui.INK);
        cy += 9;
        Ui.bar(g, cx, cy, col - 4, 6, gini / 100f, gini < 40 ? GREEN : gini < 55 ? AMBER : RED);
        cy += 9;
        small(g, "Middle purse " + so.getInt("median") + "c", cx, cy, Ui.MUTED);
        cy += 9;
        small(g, "The richest tenth hold " + so.getInt("top_tenth") + "%;", cx, cy, Ui.MUTED);
        cy += 9;
        small(g, "the poorer half hold " + so.getInt("bottom_half") + "%", cx, cy, Ui.MUTED);
        cy += 11;
        small(g, "The richest:", cx, cy, Ui.FAINT);
        cy += 9;
        ListTag rich = so.getList("richest", Tag.TAG_STRING);
        for (int i = 0; i < rich.size(); i++) {
            String[] p = rich.getString(i).split("\\|");
            if (p.length < 3) continue;
            small(g, Ui.clip(font, p[0] + ", " + p[1].toLowerCase(Locale.ROOT), (int) ((col - 30) / 0.75)), cx, cy, Ui.INK);
            if (p.length > 3) links.add(g, p[3], p[0], cx, cy - 1, Math.min((int) (font.width(p[0]) * 0.75F), col - 30), 7, Ui.INK);   // [teleport]
            Ui.right(g, font, p[2] + "c", cx + col, cy - 1, Ui.MUTED);
            cy += 9;
        }
        cy += 5;
        Ui.section(g, font, "Families and friends", cx, cy, col);
        cy += 12;
        String[] fam = {
            so.getInt("couples") + " couples, " + so.getInt("single") + " single",
            so.getInt("households") + (so.getInt("households") == 1 ? " household, " : " households, ") + String.format(Locale.ROOT, "%.1f", so.getInt("household_avg10") / 10.0)
                + " to a house (at most " + so.getInt("household_max") + ")",
            plural(so.getInt("friendships"), "friendship") + ", " + plural(so.getInt("rivalries"), "rivalry", "rivalries") };
        for (String f : fam) {
            if (cy > bottom - 8) break;
            small(g, Ui.clip(font, f, (int) (col / 0.75)), cx, cy, Ui.INK);
            cy += 9;
        }
        ListTag liked = so.getList("liked", Tag.TAG_STRING);
        if (liked.size() > 0 && cy < bottom - 18) {
            cy += 3;
            small(g, "Best liked:", cx, cy, Ui.FAINT);
            cy += 9;
            for (int i = 0; i < liked.size() && cy < bottom - 8; i++) {
                String[] p = liked.getString(i).split("\\|");
                if (p.length < 2) continue;
                small(g, Ui.clip(font, p[0], (int) ((col - 30) / 0.75)), cx, cy, Ui.INK);
                if (p.length > 2) links.add(g, p[2], p[0], cx, cy - 1, Math.min((int) (font.width(p[0]) * 0.75F), col - 30), 7, Ui.INK);   // [teleport]
                Ui.right(g, font, (p[1].startsWith("-") ? "" : "+") + p[1], cx + col, cy - 1, Ui.MUTED);
                cy += 9;
            }
        }
        // The third column: natures, skill, the best hand at each trade.
        cx = x + 2 * (col + 8);
        cy = y;
        Ui.section(g, font, "Their natures", cx, cy, col);
        cy += 12;
        CompoundTag nat = so.getCompound("natures");
        List<String> types = new ArrayList<>(nat.getAllKeys());
        types.sort(Comparator.comparingInt(nat::getInt).reversed());
        int grown = Math.max(1, so.getInt("grown"));
        int natW = 0;                                                    // [ui] the bars start past the longest name
        for (int i = 0; i < types.size() && i < 6; i++) natW = Math.max(natW, (int) Math.ceil(font.width(types.get(i)) * 0.75F) + 4);
        natW = Math.min(col / 2, Math.max(50, natW));
        for (int i = 0; i < types.size() && i < 6; i++) {
            small(g, types.get(i), cx, cy + 1, Ui.MUTED);
            Ui.bar(g, cx + natW, cy, col - natW - 22, 7, nat.getInt(types.get(i)) / (float) grown, PALETTE[i % PALETTE.length]);
            Ui.right(g, font, Integer.toString(nat.getInt(types.get(i))), cx + col, cy, Ui.MUTED);
            cy += 9;
        }
        CompoundTag tr = so.getCompound("traits");
        List<String> traits = new ArrayList<>(tr.getAllKeys());
        traits.sort(Comparator.comparingInt(tr::getInt).reversed());
        StringBuilder ts = new StringBuilder();
        for (int i = 0; i < Math.min(4, traits.size()); i++) ts.append(i == 0 ? "Mostly " : ", ").append(traits.get(i).toLowerCase(Locale.ROOT));
        if (ts.length() > 0) {
            small(g, Ui.clip(font, ts.toString(), (int) (col / 0.75)), cx, cy + 1, Ui.FAINT);
            cy += 10;
        }
        cy += 4;
        Ui.section(g, font, "How skilled", cx, cy, col);
        cy += 12;
        String[] lv = { "Novice", "Apprentice", "Journeyman", "Skilled", "Expert", "Master" };
        String[] lvRange = { "0-4", "5-9", "10-14", "15-19", "20-29", "30+" };
        int[] levels = so.getIntArray("levels");
        int lvW = 0;                                                     // [ui] the bars start past the longest label
        for (int i = 0; i < levels.length && i < lv.length; i++) lvW = Math.max(lvW, (int) Math.ceil(font.width(lv[i] + " " + lvRange[i]) * 0.75F) + 4);
        lvW = Math.min(col * 3 / 5, Math.max(72, lvW));
        for (int i = levels.length - 1; i >= 0 && cy < bottom - 8; i--) {
            small(g, lv[i] + " " + lvRange[i], cx, cy + 1, Ui.MUTED);
            Ui.bar(g, cx + lvW, cy, col - lvW - 22, 7, levels[i] / (float) grown, PALETTE[(i + 2) % PALETTE.length]);
            Ui.right(g, font, Integer.toString(levels[i]), cx + col, cy, Ui.MUTED);
            cy += 9;
        }
        ListTag masters = so.getList("masters", Tag.TAG_STRING);
        if (masters.size() > 0 && cy < bottom - 18) {
            cy += 3;
            small(g, "The best hand at each trade:", cx, cy, Ui.FAINT);
            cy += 9;
            for (int i = 0; i < masters.size() && cy < bottom - 8; i++) {
                String[] p = masters.getString(i).split("\\|");
                if (p.length < 3) continue;
                small(g, Ui.clip(font, p[0] + ": " + p[1], (int) ((col - 22) / 0.75)), cx, cy, Ui.INK);
                int at = (int) (font.width(p[0] + ": ") * 0.75F);                                                  // [teleport] the name after the trade
                if (p.length > 3) links.add(g, p[3], p[1], cx + at, cy - 1, Math.min((int) (font.width(p[1]) * 0.75F), col - 22 - at), 7, Ui.INK);
                Ui.right(g, font, "L" + p[2], cx + col, cy - 1, Ui.MUTED);
                cy += 9;
            }
        }
    }

    // ------------------------------------------------------------------ the school

    private static final String[] SCHOOL_HEADS = { "Child", "Age", "Leans to", "Lvl", "Schooling", "Morns", "Now" };

    /**
     * The school (entity/School): down the left, the schoolhouse, its teacher (who, why it was chosen,
     * what it is paid, how far a schooling under it goes), this morning's lesson and who has left
     * school as what; on the right every child, with the trade it leans to, its level at it so far
     * against a full schooling, the mornings it has come and where it is now (the mouse over a row:
     * why it leans as it does).
     */
    private void school(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        CompoundTag s = data.getCompound("school");
        int side = Math.min(180, cw / 3);
        int bottom = y + ch - 2;
        int ly = y;
        Ui.section(g, font, "The schoolhouse", x, ly, side);
        ly += 12;
        List<String> house = new ArrayList<>();
        if (s.getBoolean("stands")) {
            house.add("Stands at " + s.getString("where") + ", " + plural(s.getInt("desks"), "desk") + ".");
            house.add("The blackboard " + s.getInt("board") + " of 6 up; " + (s.getBoolean("book") ? "a book on the lectern."
                : s.getBoolean("lectern") ? "the lectern bare." : "no lectern yet."));
        } else {
            house.add(s.getBoolean("wanted") ? "Not built yet: it is on the list of what the village will build."
                : "Not built yet: a Stone Age village wants one at 3 children and 10 folk (now "
                    + s.getInt("children") + " and " + s.getInt("folk") + ").");
        }
        ly = schoolText(g, house, x, ly, side, bottom, Ui.INK);
        ly += 4;
        Ui.section(g, font, "The teacher", x, ly, side);
        ly += 12;
        List<String> teacher = new ArrayList<>();
        if (s.contains("teacher")) {
            teacher.add(s.getString("teacher") + (s.getBoolean("teaching") ? ", at the lectern now" : "")
                + (s.contains("since") ? " (since day " + s.getString("since") + ")" : ""));
            if (s.contains("teacher_trade")) {
                teacher.add(s.getString("teacher_trade"));
                teacher.add("Chosen: " + s.getString("teacher_why") + ".");
                teacher.add("Paid " + s.getInt("teacher_pay") + "c a day for it, on top of their trade's wage.");
                teacher.add("A schooling under it: up to level " + s.getInt("cap") + ".");
            }
        } else {
            teacher.add("None yet: one is chosen when the school first opens.");
        }
        ly = schoolText(g, teacher, x, ly, side, bottom, Ui.INK);
        ly += 4;
        Ui.section(g, font, "This morning", x, ly, side);
        ly += 12;
        ly = schoolText(g, List.of(s.getString("today"), plural(s.getInt("taught"), "morning") + " taught, all told."),
            x, ly, side, bottom, Ui.INK);
        ly += 4;
        if (ly < bottom - 20) {
            Ui.section(g, font, "Left school", x, ly, side);
            ly += 12;
            ListTag left = s.getList("graduates", Tag.TAG_STRING);
            if (left.isEmpty()) {
                small(g, "Nobody yet.", x, ly, Ui.MUTED);
                ly += 9;
            }
            for (int i = 0; i < left.size() && ly < bottom - 8; i++) {
                String[] p = left.getString(i).split("\\|", -1);
                if (p.length < 4) continue;
                String what = p[0] + ": " + p[1].toLowerCase(Locale.ROOT) + " " + p[2] + (p.length > 4 && !p[4].isEmpty() ? " (no place)" : "");
                small(g, Ui.clip(font, what, (int) ((side - 28) / 0.75)), x, ly, Ui.INK);
                Ui.right(g, font, "d" + p[3], x + side, ly - 1, Ui.MUTED);
                ly += 9;
            }
        }
        // Every child.
        int tx = x + side + 10, tw = cw - side - 10;
        int[] cols = { 0, 66, 90, 152, 172, tw - 82, tw - 52 };
        Ui.section(g, font, "The children", tx, y, tw);
        int ry = y + 12;
        heads(g, SCHOOL_HEADS, cols, tx, ry);   // [ui] each head kept to its column
        ry += 9;
        List<CompoundTag> pupils = new ArrayList<>();
        ListTag pl = s.getList("pupils", Tag.TAG_COMPOUND);
        for (int i = 0; i < pl.size(); i++) pupils.add(pl.getCompound(i));
        int rows = Math.max(1, (bottom - ry - 10) / 11);
        int start = Math.max(0, Math.min(scroll, Math.max(0, pupils.size() - rows)));
        for (int i = start; i < Math.min(pupils.size(), start + rows); i++) {
            CompoundTag p = pupils.get(i);
            boolean over = mx >= tx && mx < tx + tw && my >= ry && my < ry + 11;
            g.fill(tx - 2, ry - 1, tx + tw, ry + 10, over ? Ui.HI : (i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT));
            g.drawString(font, Ui.clip(font, p.getString("name"), cols[1] - 4), tx, ry + 1, Ui.INK, false);
            g.drawString(font, Integer.toString(p.getInt("years")), tx + cols[1], ry + 1, Ui.INK, false);
            if (p.contains("leaning")) {
                Ui.chip(g, tx + cols[2], ry + 1, Ui.job(p.getInt("ordinal")));
                g.drawString(font, Ui.clip(font, p.getString("leaning"), cols[3] - cols[2] - 12), tx + cols[2] + 9, ry + 1, Ui.INK, false);
                g.drawString(font, Integer.toString(p.getInt("level")), tx + cols[3], ry + 1, Ui.INK, false);
                int bw = Math.max(10, cols[5] - cols[4] - 30);
                float frac = p.getInt("cap_xp") <= 0 ? 0F : Math.min(1F, p.getInt("xp") / (float) p.getInt("cap_xp"));
                Ui.bar(g, tx + cols[4], ry + 1, bw, 7, frac, GREEN);
                small(g, "of " + p.getInt("cap"), tx + cols[4] + bw + 3, ry + 2, Ui.MUTED);
                g.drawString(font, Integer.toString(p.getInt("mornings")), tx + cols[5], ry + 1, Ui.INK, false);
            } else {
                small(g, "no desk yet", tx + cols[2], ry + 2, Ui.MUTED);
            }
            String now = p.getString("now");
            small(g, Ui.clip(font, now, (int) ((tw - cols[6]) / 0.75)), tx + cols[6], ry + 2,
                now.startsWith("truant") ? Ui.BAD : now.equals("at their desk") ? Ui.GOOD : Ui.MUTED);
            if (over && p.contains("why")) {
                hover = List.of(Component.literal(p.getString("name") + " leans to " + p.getString("leaning").toLowerCase(Locale.ROOT)),
                    Component.literal("because " + p.getString("why")),
                    Component.literal(p.getInt("level") + " of a schooling's " + p.getInt("cap") + " levels, "
                        + plural(p.getInt("mornings"), "morning") + " at school"));
                hoverX = mx;
                hoverY = my;
            }
            ry += 11;
        }
        if (pupils.isEmpty()) small(g, "No children in the village just now.", tx, ry + 2, Ui.MUTED);
        else if (pupils.size() > rows) small(g, "(scroll for more)", tx, ry + 2, Ui.FAINT);
        else if (ry < bottom - 30) {
            schoolText(g, List.of("Lessons are on working mornings. A child at its desk learns the trade it leans to, and a little of the day's lesson;"
                + " two full mornings make a full schooling, and it starts that trade at that level when it grows up."), tx, ry + 6, tw, bottom, Ui.MUTED);
        }
    }

    /** Lines in the small hand, wrapped to the width; returns where the next line goes. */
    private int schoolText(GuiGraphics g, List<String> lines, int x, int y, int w, int bottom, int colour) {
        for (String l : lines) {
            for (FormattedCharSequence line : TextCache.split(font, l, (int) (w / 0.75))) {
                if (y > bottom - 8) return y;
                small(g, line, x, y, colour);
                y += 9;
            }
        }
        return y;
    }

    private static final String[] BUILDING_HEADS = { "Building", "Where", "Quarter", "Storeys", "Furnished", "Home" };
    private static final int[] BUILDING_COLS = { 0, 84, 148, 194, 230, 272 };

    /** Every building in the village, what it is, where, how far it has come; and what it will build next. */
    private void buildings(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        List<CompoundTag> all = compounds("buildings");
        all.sort(Comparator.comparing((CompoundTag c) -> c.getString("title")).thenComparingInt(c -> c.getInt("dist")));
        int side = Math.min(170, cw / 3);
        int tw = cw - side - 8;
        // The list, or the map of the town's quarters (DistrictMap): a click on the corner, at the foot, changes it.
        String toggle = buildingsMap ? "The list ›" : "Town map ›";
        int toggleW = (int) (font.width(toggle) * 0.75F) + 6, toggleY = y + ch - 11;
        g.fill(x + tw - toggleW, toggleY - 1, x + tw, toggleY + 9, buildingsMap ? Ui.ROW_PICK : Ui.HEADER);
        g.renderOutline(x + tw - toggleW, toggleY - 1, toggleW, 10, Ui.EDGE_SOFT);
        small(g, toggle, x + tw - toggleW + 3, toggleY + 1, Ui.INK);
        zones.add(new Zone(x + tw - toggleW, toggleY - 1, x + tw, toggleY + 9, () -> buildingsMap = !buildingsMap));
        if (buildingsMap) {
            // [ui53] The town map (TownMapView), the page wide; the quarters' map for a server that sends none.
            boolean town = data.contains("townmap");
            List<net.minecraft.network.chat.Component> tip = town
                ? TownMapView.draw(g, font, data, all, x, y, cw, ch - 14, mx, my, (a, b, c, d, act) -> zones.add(new Zone(a, b, c, d, act)))
                : DistrictMap.draw(g, font, data, all, x, y, tw, ch - 14, mx, my);
            if (tip != null) { hover = tip; hoverX = mx; hoverY = my; }
            if (town) return;
        }
        for (int i = 0; i < BUILDING_HEADS.length && !buildingsMap; i++) {
            if (BUILDING_COLS[i] >= tw - 20) break;
            small(g, BUILDING_HEADS[i], x + BUILDING_COLS[i], y, Ui.FAINT);
        }
        int ry = y + 10;
        int rows = (ch - 22) / 10;
        int start = Math.max(0, Math.min(scroll, Math.max(0, all.size() - rows)));
        int furnished = 0, furnishOf = 0, tall = 0, going = 0, mending = 0;
        for (CompoundTag b : all) {
            if ("needs repair".equals(b.getString("repair"))) mending++;          // [integrity]
            furnished += b.getInt("furnished");
            furnishOf += b.getInt("furnish_of");
            if (b.getInt("storeys") > 1) tall++;
            if (b.getBoolean("raising")) going++;
        }
        for (int i = start; i < Math.min(all.size(), start + rows) && !buildingsMap; i++) {
            CompoundTag b = all.get(i);
            g.fill(x - 2, ry - 1, x + tw, ry + 9, i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
            g.fill(x - 2, ry - 1, x, ry + 9, DistrictMap.colour(b.getString("district")));   // its quarter's colour
            String where = b.getString("dir").equals("at the heart") ? "at the heart" : b.getInt("dist") + " " + b.getString("dir");
            String storeys = b.getBoolean("raising") ? "going up" : Integer.toString(b.getInt("storeys"));
            if (b.contains("repair") && !b.getBoolean("raising")) storeys += " · " + b.getString("repair");   // [integrity]
            String fur = b.getInt("furnish_of") == 0 ? "—" : Math.round(b.getInt("furnished") * 100f / b.getInt("furnish_of")) + "%";
            String home = b.contains("living") ? b.getInt("living") + " · " + b.getString("tenure") : "";
            String quarter = b.getString("district") + (b.contains("smoke") ? " · smoky" : b.getBoolean("parkside") ? " · by park" : "");
            String[] cells = { b.getString("title"), where, quarter, storeys, fur, home };
            for (int c = 0; c < cells.length; c++) {
                if (BUILDING_COLS[c] >= tw - 20) break;
                int colW = (c + 1 < BUILDING_COLS.length ? BUILDING_COLS[c + 1] : tw) - BUILDING_COLS[c] - 3;
                small(g, Ui.clip(font, cells[c], (int) (colW / 0.75)), x + BUILDING_COLS[c], ry + 1,
                    c == 3 && (b.getBoolean("raising") || "needs repair".equals(b.getString("repair"))) ? Ui.WARN : c == 2 && b.contains("smoke") ? Ui.BAD : Ui.INK);
            }
            ry += 10;
        }
        if (!buildingsMap) small(g, Ui.clip(font, all.size() + " buildings, " + tall + " of two storeys" + (going > 0 ? ", " + going + " going up" : "") + (mending > 0 ? ", " + mending + " needing repair" : "")
            + (furnishOf > 0 ? "; insides " + Math.round(furnished * 100f / furnishOf) + "% furnished for the age" : "")
            + (all.size() > rows ? " · scroll for more" : ""), (int) ((tw - toggleW - 4) / 0.75)), x, y + ch - 10, Ui.FAINT);
        // The side: how many of each, and what comes next.
        int sx = x + tw + 8, sy = y;
        Ui.section(g, font, "By kind", sx, sy, side);
        sy += 12;
        java.util.Map<String, Integer> kinds = new java.util.TreeMap<>();
        for (CompoundTag b : all) kinds.merge(b.getString("title"), 1, Integer::sum);
        List<java.util.Map.Entry<String, Integer>> sorted = new ArrayList<>(kinds.entrySet());
        sorted.sort((a, b) -> b.getValue() - a.getValue());
        int shown = 0;
        int half = (side - 4) / 2;
        for (java.util.Map.Entry<String, Integer> e : sorted) {
            if (sy > y + ch / 2 + 10) break;
            int kx = sx + (shown % 2) * (half + 4);
            small(g, Ui.clip(font, e.getKey(), (int) ((half - 14) / 0.75)), kx, sy, Ui.INK);
            Ui.right(g, font, Integer.toString(e.getValue()), kx + half, sy - 1, Ui.MUTED);
            if (shown % 2 == 1) sy += 9;
            shown++;
        }
        if (shown % 2 == 1) sy += 9;
        sy += 6;
        Ui.section(g, font, "To build, in order", sx, sy, side);
        sy += 12;
        List<String> queue = strings("queue");
        if (queue.isEmpty()) { small(g, "Nothing wanted now.", sx, sy, Ui.MUTED); sy += 9; }
        for (int i = 0; i < queue.size() && sy < y + ch - 30; i++) {
            small(g, Ui.clip(font, (i + 1) + ". " + capital(queue.get(i)), (int) (side / 0.75)), sx, sy, i == 0 ? Ui.GOOD : Ui.INK);
            sy += 9;
        }
        String next = now().getString("next");
        if (!next.isEmpty()) {
            sy += 3;
            for (FormattedCharSequence line : TextCache.split(font, next, (int) (side / 0.75))) {
                if (sy > y + ch - 9) break;
                small(g, line, sx, sy, Ui.MUTED);
                sy += 9;
            }
        }
        // The stable and its horses (Stables), under the rest when there is room.
        String horses = horsesLine();
        if (horses != null && sy < y + ch - 30) {
            sy += 6;
            Ui.section(g, font, "The stable", sx, sy, side);
            sy += 12;
            for (FormattedCharSequence line : TextCache.split(font, horses, (int) (side / 0.75))) {
                if (sy > y + ch - 9) break;
                small(g, line, sx, sy, Ui.INK);
                sy += 9;
            }
            net.minecraft.nbt.ListTag names = data.getCompound("stable").getList("names", net.minecraft.nbt.Tag.TAG_STRING);
            for (int i = 0; i < names.size() && sy <= y + ch - 9; i++) {
                for (FormattedCharSequence line : TextCache.split(font, names.getString(i), (int) (side / 0.75))) {
                    if (sy > y + ch - 9) break;
                    small(g, line, sx, sy, Ui.MUTED);
                    sy += 9;
                }
            }
        }
    }

    /** The town's records and totals from all its books, the averages over the range, and where it is heading. */
    private void records(GuiGraphics g, int x, int y, int cw, int ch) {
        int[] days = days();
        int half = (cw - 10) / 2;
        int ly = y;
        Ui.section(g, font, "Records, in all the books", x, ly, half);
        ly += 12;
        String[][] recs = {
            { "Most folk", "pop" }, { "Most made in a day", "output" }, { "Fullest treasury", "coins" }, { "Greatest worth", "worth" },
            { "Most born in a day", "born" }, { "Most content", "content" }, { "Most buildings", "buildings" }, { "Most renown", "renown" } };
        for (String[] r : recs) {
            int[] s = series(r[1]);
            int best = -1, at = -1;
            for (int i = 0; i < s.length; i++) if (s[i] > best) { best = s[i]; at = i; }
            if (at < 0 || best <= 0) continue;                                // no record of nothing
            g.drawString(font, r[0], x, ly, Ui.INK, false);
            Ui.right(g, font, best + (r[1].equals("output") || r[1].equals("coins") || r[1].equals("worth") ? "c" : "")
                + "  on day " + days[Math.min(at, days.length - 1)], x + half, ly, Ui.MUTED);
            ly += 10;
        }
        int[] content = series("content");
        int low = Integer.MAX_VALUE, lowAt = -1;
        for (int i = 0; i < content.length; i++) if (content[i] < low) { low = content[i]; lowAt = i; }
        if (lowAt >= 0) {
            g.drawString(font, "Least content", x, ly, Ui.INK, false);
            Ui.right(g, font, low + "  on day " + days[lowAt], x + half, ly, Ui.MUTED);
            ly += 10;
        }
        // The longest run of days the village grew or held its numbers.
        int[] pop = series("pop");
        int run = 0, bestRun = 0;
        for (int i = 1; i < pop.length; i++) {
            run = pop[i] >= pop[i - 1] ? run + 1 : 0;
            bestRun = Math.max(bestRun, run);
        }
        g.drawString(font, "Longest run without a loss", x, ly, Ui.INK, false);
        Ui.right(g, font, bestRun + " days", x + half, ly, Ui.MUTED);
        ly += 10;
        // Renown now, and how much of it the museum's collection brings (Museum).
        CompoundTag museum = data.getCompound("museum");
        if (museum.getInt("renown") > 0) {
            g.drawString(font, "Renown now", x, ly, Ui.INK, false);
            Ui.right(g, font, museum.getInt("renown") + "  (the museum " + museum.getInt("renown_museum") + ")", x + half, ly, Ui.MUTED);
            ly += 10;
        }
        ly += 4;
        Ui.section(g, font, "All told (" + days.length + " days in the books)", x, ly, half);
        ly += 12;
        int[] wagesAll = series("wages"), inAll = plus(series("takings"), series("sold"), series("tithe"), series("rent"), series("house_sales"),
            series("tax"), series("town_spent"));
        String[][] totals = {
            { "Born", Integer.toString(sumLast(series("born"), days.length)) }, { "Died", Integer.toString(sumLast(series("died"), days.length)) },
            { "Came to live here", Integer.toString(sumLast(series("moved_in"), days.length)) },
            { "Left", Integer.toString(sumLast(series("moved_out"), days.length)) },
            { "Made, all told", shortNum(sumLast(series("output"), days.length)) + "c" },
            { "Money in", shortNum(sumLast(inAll, days.length)) + "c" }, { "Wages paid", shortNum(sumLast(wagesAll, days.length)) + "c" } };
        for (String[] t : totals) {
            if (ly > y + ch - 10) break;
            g.drawString(font, t[0], x, ly, Ui.INK, false);
            Ui.right(g, font, t[1], x + half, ly, Ui.MUTED);
            ly += 10;
        }
        // The right-hand column: the averages over the range, and the forecast.
        int rx = x + half + 10, ry = y;
        int n = span();
        Ui.section(g, font, "A day, on average (" + RANGE_NAMES[range] + ")", rx, ry, half);
        ry += 12;
        String[][] avgs = {
            { "Born", per(series("born"), n) }, { "Died", per(series("died"), n) }, { "Made", per(series("output"), n) + "c" },
            { "Money in", per(inAll, n) + "c" }, { "Wages", per(wagesAll, n) + "c" },
            { "Made per grown folk", ratio(series("output"), series("adults"), n) + "c" } };
        for (String[] a : avgs) {
            g.drawString(font, a[0], rx, ry, Ui.INK, false);
            Ui.right(g, font, a[1], rx + half, ry, Ui.MUTED);
            ry += 10;
        }
        ry += 4;
        Ui.section(g, font, "In 30 days, at this pace", rx, ry, half);
        ry += 12;
        String[][] heads = { { "Folk", "pop", "" }, { "Made a day", "output", "c" }, { "Treasury", "coins", "c" }, { "Worth", "worth", "c" },
            { "Buildings", "buildings", "" } };
        for (String[] hd : heads) {
            int[] s = series(hd[1]);
            if (s.length < 3) continue;
            double slope = slope(s, Math.min(14, s.length));
            int then = (int) Math.max(0, Math.round(last(s) + slope * 30));
            g.drawString(font, hd[0], rx, ry, Ui.INK, false);
            String arrow = slope > 0.05 ? "▲ " : slope < -0.05 ? "▼ " : "= ";
            Ui.right(g, font, arrow + last(s) + hd[2] + " → " + then + hd[2], rx + half, ry, slope > 0.05 ? Ui.GOOD : slope < -0.05 ? Ui.BAD : Ui.MUTED);
            ry += 10;
        }
        int[] food = series("food");
        if (food.length >= 3) {
            double fs = slope(food, Math.min(7, food.length));
            String line = fs < -0.5 ? "the larder empties in about " + Math.round(last(food) / -fs) + " days" : fs > 0.5 ? "the larder is filling" : "the larder holds steady";
            g.drawString(font, "Food", rx, ry, Ui.INK, false);
            Ui.right(g, font, line, rx + half, ry, fs < -0.5 ? Ui.BAD : Ui.MUTED);
            ry += 10;
        }
        ry += 4;
        small(g, Ui.clip(font, "Ages: " + ages(), (int) (half / 0.75)), rx, Math.min(ry, y + ch - 9), Ui.FAINT);
    }

    private String per(int[] s, int n) {
        int k = Math.min(n, s.length);
        if (k == 0) return "0";
        double v = sumLast(s, k) / (double) k;
        return v >= 10 ? Long.toString(Math.round(v)) : String.format(Locale.ROOT, "%.1f", v);
    }

    private String ratio(int[] top, int[] bottom, int n) {
        int k = Math.min(n, Math.min(top.length, bottom.length));
        int t = sumLast(top, k), b = sumLast(bottom, k);
        return b == 0 ? "0" : Long.toString(Math.round(t / (double) b));
    }

    /** The least-squares slope of the last n values: how much it moves a day. */
    private static double slope(int[] s, int n) {
        int k = Math.min(n, s.length);
        if (k < 2) return 0;
        double sx = 0, sy = 0, sxx = 0, sxy = 0;
        for (int i = 0; i < k; i++) {
            double xv = i, yv = s[s.length - k + i];
            sx += xv; sy += yv; sxx += xv * xv; sxy += xv * yv;
        }
        double d = k * sxx - sx * sx;
        return d == 0 ? 0 : (k * sxy - sx * sy) / d;
    }

    // ------------------------------------------------------------------ the museum

    private static final String[] MUSEUM_HEADS = { "On show", "Found by", "Day", "Where", "Renown" };
    private static final int[] MUSEUM_COLS = { 0, 104, 190, 216, 266 };

    /**
     * The museum (Museum, from the server's "museum"): what is on show, who found it and on what day,
     * where it stands and the renown it brings; the curator, and what it is doing; the archive's
     * volumes of the chronicle, where each stands, and the years waiting to be bound; what may go on
     * show next, and what the museum is short of.
     */
    /** [war-scouting] The war map (WarMapPage, from the server's "warmap"). */
    private void warMap(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        List<Component> tip = WarMapPage.draw(g, font, data.getCompound("warmap"), x, y, cw, ch, mx, my);
        if (tip != null) { hover = tip; hoverX = mx; hoverY = my; }
    }

    private void museum(GuiGraphics g, int x, int y, int cw, int ch) {
        CompoundTag m = data.getCompound("museum");
        List<String> coming = new ArrayList<>();
        ListTag cl = m.getList("coming", Tag.TAG_STRING);
        for (int i = 0; i < cl.size(); i++) coming.add(cl.getString(i));
        if (!m.getBoolean("built")) {
            List<String> l = new ArrayList<>();
            l.add(m.getBoolean("wanted")
                ? "No museum yet, but the town has finds worth showing: it goes up among the amenities from "
                    + m.getInt("from_folk") + " folk in the Iron Age."
                : "No museum yet. A town plans one when it has three different rare finds to show (a diamond, an emerald, a fossil, "
                    + "the sea's treasure, a monster's skull...), " + m.getInt("from_folk") + " folk and the Iron Age.");
            l.add("");
            l.add(coming.isEmpty() ? "Nothing found yet that would go on show." : "Found so far:");
            for (String s : coming) l.add("  " + s);
            ListTag wl = m.getList("waiting", Tag.TAG_STRING);
            if (!wl.isEmpty()) {
                l.add("");
                l.add("The chronicle, kept for the archive it will have:");
                for (int i = 0; i < wl.size(); i++) l.add("  " + wl.getString(i));
            }
            lines(g, l, x, y, cw, ch);
            return;
        }
        int side = Math.min(200, cw * 2 / 5);
        int tw = cw - side - 8;
        String curator = m.getString("curator");
        small(g, Ui.clip(font, "Curator: " + (curator.isEmpty() ? "none yet" : curator + (m.getLong("curator_since") >= 0
            ? ", since day " + m.getLong("curator_since") : "")) + ".  Renown from the museum " + m.getInt("renown_museum")
            + " of the town's " + m.getInt("renown") + " (great works " + m.getInt("renown_works") + ").", (int) (cw / 0.75)), x, y, Ui.MUTED);
        y += 10;
        ch -= 10;
        for (int i = 0; i < MUSEUM_HEADS.length; i++) {
            if (MUSEUM_COLS[i] >= tw - 20) break;
            small(g, MUSEUM_HEADS[i], x + MUSEUM_COLS[i], y, Ui.FAINT);
        }
        List<CompoundTag> shown = new ArrayList<>();
        ListTag sl = m.getList("shown", Tag.TAG_COMPOUND);
        for (int i = 0; i < sl.size(); i++) shown.add(sl.getCompound(i));
        int ry = y + 10;
        int rows = Math.max(1, (ch - 34) / 10);
        int start = Math.max(0, Math.min(scroll, Math.max(0, shown.size() - rows)));
        int total = 0;
        for (CompoundTag s : shown) total += s.getInt("renown");
        if (shown.isEmpty()) small(g, "Nothing on show yet: the curator fetches the finds out of the stores.", x, ry + 1, Ui.MUTED);
        for (int i = start; i < Math.min(shown.size(), start + rows); i++) {
            CompoundTag s = shown.get(i);
            g.fill(x - 2, ry - 1, x + tw, ry + 9, i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
            long found = s.getLong("found");
            String[] cells = { capital(s.getString("what")), s.getString("finder"), found >= 0 ? Long.toString(found) : "—",
                s.getString("where"), "+" + s.getInt("renown") };
            for (int c = 0; c < cells.length; c++) {
                if (MUSEUM_COLS[c] >= tw - 20) break;
                int colW = (c + 1 < MUSEUM_COLS.length ? MUSEUM_COLS[c + 1] : tw) - MUSEUM_COLS[c] - 3;
                small(g, Ui.clip(font, cells[c], (int) (colW / 0.75)), x + MUSEUM_COLS[c], ry + 1, c == 4 ? Ui.GOOD : Ui.INK);
            }
            ry += 10;
        }
        small(g, Ui.clip(font, shown.size() + " of " + m.getInt("places") + " places filled, renown " + total
            + (m.getInt("lost") > 0 ? "; " + m.getInt("lost") + " gone missing over the years" : "")
            + (shown.size() > rows ? " · scroll for more" : ""), (int) (tw / 0.75)), x, y + ch - 10, Ui.FAINT);
        // The side: the archive, the years waiting, what is coming, what the curator is doing.
        int sx = x + tw + 8, sy = y;
        Ui.section(g, font, "The archive", sx, sy, side);
        sy += 12;
        ListTag vl = m.getList("volumes", Tag.TAG_COMPOUND);
        if (vl.isEmpty()) { small(g, "No volumes bound yet.", sx, sy, Ui.MUTED); sy += 9; }
        for (int i = Math.max(0, vl.size() - 8); i < vl.size() && sy < y + ch / 2 + 20; i++) {
            CompoundTag v = vl.getCompound(i);
            String line = v.getString("title") + " · " + v.getInt("pages") + "pp · " + v.getString("where") + (v.getBoolean("copy") ? " (copy)" : "");
            small(g, Ui.clip(font, line, (int) (side / 0.75)), sx, sy, v.getString("where").equals("taken away") ? Ui.BAD : Ui.INK);
            sy += 9;
        }
        ListTag wl = m.getList("waiting", Tag.TAG_STRING);
        for (int i = 0; i < wl.size() && sy < y + ch / 2 + 30; i++) {
            small(g, Ui.clip(font, wl.getString(i), (int) (side / 0.75)), sx, sy, Ui.MUTED);
            sy += 9;
        }
        sy += 5;
        Ui.section(g, font, "Next to go on show", sx, sy, side);
        sy += 12;
        if (coming.isEmpty()) { small(g, "Nothing in the stores to show.", sx, sy, Ui.MUTED); sy += 9; }
        for (String s : coming) {
            if (sy > y + ch - 30) break;
            small(g, Ui.clip(font, s, (int) (side / 0.75)), sx, sy, Ui.INK);
            sy += 9;
        }
        String doing = m.getString("doing"), shortOf = m.getString("short");
        sy = Math.max(sy + 3, y + ch - 20);
        if (!doing.isEmpty()) small(g, Ui.clip(font, capital(doing) + ".", (int) (side / 0.75)), sx, sy, Ui.GOOD);
        if (!shortOf.isEmpty()) small(g, Ui.clip(font, "Short of " + shortOf + ".", (int) (side / 0.75)), sx, sy + 9, Ui.WARN);
    }

    private static final String[] LEAGUE_HEADS = { "Village", "Folk", "Age", "Worth", "Buildings", "Where", "Terms" };
    private static final int[] LEAGUE_COLS = { 0, 110, 140, 200, 240, 286, 370 };

    private void news(GuiGraphics g, int x, int y, int cw, int ch) {
        // The villages of the world, biggest first: how this one measures up.
        List<CompoundTag> league = compounds("league");
        if (league.size() > 1) {
            Ui.section(g, font, "The villages of the world, biggest first", x, y, cw);
            y += 12;
            for (int i = 0; i < LEAGUE_HEADS.length; i++) if (LEAGUE_COLS[i] < cw - 20) small(g, LEAGUE_HEADS[i], x + LEAGUE_COLS[i], y, Ui.FAINT);
            y += 9;
            int shown = 0;
            for (int i = 0; i < league.size() && shown < 6; i++, shown++) {
                CompoundTag v = league.get(i);
                g.fill(x - 2, y - 1, x + cw, y + 8, v.getBoolean("self") ? Ui.ROW_PICK : i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
                String[] cells = { (i + 1) + ". " + v.getString("name"), Integer.toString(v.getInt("folk")), v.getString("age"),
                    shortNum(v.getInt("worth")) + "c", Integer.toString(v.getInt("buildings")),
                    v.getBoolean("self") ? "here" : v.getInt("dist") + " " + v.getString("dir"), v.getString("terms") };
                for (int c = 0; c < cells.length; c++) {
                    if (LEAGUE_COLS[c] >= cw - 20) break;
                    int colW = (c + 1 < LEAGUE_COLS.length ? LEAGUE_COLS[c + 1] : cw) - LEAGUE_COLS[c] - 3;
                    small(g, Ui.clip(font, cells[c], (int) (colW / 0.75)), x + LEAGUE_COLS[c], y, Ui.INK);
                }
                y += 9;
            }
            y += 6;
            ch -= 27 + shown * 9 + 6;
        }
        List<String> all = new ArrayList<>();
        // [war-prep] The town on a war footing (WarFooting.page): the watch, the militia, the defences, the stores.
        List<String> war = strings("war_footing");
        if (!war.isEmpty()) {
            all.add("On a war footing:");
            for (String s : war) all.add("  " + s);
            all.add("");
        }
        List<String> n = strings("neighbours");
        if (!n.isEmpty()) {
            all.add("Neighbours:");
            for (String s : n) all.add("  " + s);
            all.add("");
        }
        // The town's calendar (TownCalendar): today's bells, the next Founding Day, the week's birthdays.
        List<String> cal = strings("calendar");
        if (!cal.isEmpty()) {
            all.add("The town's calendar:");
            for (String s : cal) all.add("  " + s);
            all.add("");
        }
        // [batchG] Visitors (the bard, tourists, the merchant) and what they spent, friends' visits, the map room, the dogs.
        List<String> guests = strings("visitors");
        if (!guests.isEmpty()) {
            all.add("Visitors:");
            for (String s : guests) all.add("  " + s);
            all.add("");
        }
        // [pets] The town's pets (entity/Pets): who has one, fed and kept, the young, the strays, litters, the show, the lost.
        List<String> pets = strings("pets");
        if (!pets.isEmpty()) {
            all.add("Pets:");
            for (String s : pets) all.add("  " + s);
            all.add("");
        }
        // [batchC] Sport and play: the pitch, the range, the league table, the cup, the contests (entity/Sport).
        List<String> sport = strings("sport");
        if (!sport.isEmpty()) {
            all.add("Sport and play:");
            for (String s : sport) all.add("  " + s);
            all.add("");
        }
        // [batchF] The town's affairs (Civics): the meetings, the petitions, the fund, the post, the wardens, searches, good neighbours.
        List<String> civic = strings("civics");
        if (!civic.isEmpty()) {
            all.add("The town's affairs:");
            for (String s : civic) all.add("  " + s);
            all.add("");
        }
        // [disasters] Fire, flood and drought (entity/Disasters): the weather, the fires, floods and droughts, what it built after.
        List<String> disasters = strings("disasters");
        if (!disasters.isEmpty()) {
            all.add("Fire, flood and drought:");
            for (String s : disasters) all.add("  " + s);
            all.add("");
        }
        // [civic] The town's votes, its great works built together, and its newcomers (Referendums, BigWorks, Newcomers).
        List<String> votes = strings("civic_votes");
        if (!votes.isEmpty()) {
            all.add("Votes, great works and newcomers:");
            for (String s : votes) all.add("  " + s);
            all.add("");
        }
        all.add("The chronicle, latest first:");
        all.addAll(strings("news"));
        String find = finds.getOrDefault("News", "").toLowerCase(Locale.ROOT);
        if (!find.isEmpty()) all.removeIf(l -> !l.toLowerCase(Locale.ROOT).contains(find) && !l.endsWith(":"));   // [folk-ui] found, under their headings
        findBar(g, "News", "Type to find in the news", x, y, cw, all.size());
        lines(g, all, x, y + 13, cw, ch - 13);
    }

    /** The ages and the day each began, read from the books: "Wood Age day 1 · Stone Age day 6 · ...". */
    private String ages() {
        int[] age = series("age"), days = days();
        String[] names = { "Wood", "Stone", "Iron", "Diamond", "Nether", "Beyond" };
        StringBuilder sb = new StringBuilder();
        int was = -1;
        for (int i = 0; i < age.length && i < days.length; i++) {
            if (age[i] == was) continue;
            was = age[i];
            if (sb.length() > 0) sb.append(" · ");
            sb.append(was >= 0 && was < names.length ? names[was] : "Age " + was)   // [ui53] a negative age was a crash
                .append(" Age from day ").append(days[i]);
        }
        return sb.toString();
    }

    /** A line of the analysis: its mark (+ - = !) as a coloured tick, the rest wrapped. Returns the next line's y. */
    private int driverLine(GuiGraphics g, String d, int x, int y, int cw, int maxLines) {
        if (d.isEmpty()) return y;
        char mark = d.charAt(0);
        String text = d.substring(1);
        int colour = switch (mark) {
            case '+' -> GREEN;
            case '-' -> RED;
            case '!' -> PURPLE;
            default -> GREY;
        };
        String sym = switch (mark) {
            case '+' -> "▲";
            case '-' -> "▼";
            case '!' -> "★";
            default -> "•";
        };
        g.drawString(font, sym, x, y, colour, false);
        // [ages7] Wrapped to its lines, and the last of them cut with an ellipsis when the words run on past it: the
        // Overview's drivers stopped mid-sentence ("Room for 551 more (631 beds made up): the").
        List<String> rows = new ArrayList<>();
        for (net.minecraft.network.chat.FormattedText f : font.getSplitter().splitLines(text, Math.max(20, cw - 12), net.minecraft.network.chat.Style.EMPTY))
            rows.add(f.getString());
        int shown = Math.min(rows.size(), Math.max(1, maxLines));
        for (int i = 0; i < shown; i++) {
            String line = rows.get(i);
            if (i == shown - 1 && rows.size() > shown) line = UiStyle.clip(font, String.join(" ", rows.subList(i, rows.size())), cw - 12);
            g.drawString(font, line, x + 10, y, mark == '!' ? colour : Ui.INK, false);
            y += 10;
        }
        return y;
    }

    private void lines(GuiGraphics g, List<String> text, int x, int y, int cw, int ch) {
        List<FormattedCharSequence> all = new ArrayList<>();
        for (String t : text) all.addAll(TextCache.split(font, t, cw));
        int rows = ch / 10;
        int start = Math.max(0, Math.min(scroll, Math.max(0, all.size() - rows)));
        int ly = y;
        for (int i = start; i < Math.min(all.size(), start + rows); i++) {
            g.drawString(font, all.get(i), x, ly, Ui.INK, false);
            ly += 10;
        }
        if (all.isEmpty()) g.drawString(font, "Nothing written yet.", x, y, Ui.MUTED, false);
    }

    // ------------------------------------------------------------------ research

    /** A civic's node, by its state: done, being studied, open to choose, locked; [perks] closed by its pair or a wonder. */
    private static final int NODE_DONE = 0xFFB9D7A8, NODE_NOW = 0xFFEAD49C, NODE_OPEN = 0xFFDADADA, NODE_LOCKED = 0xFFABABAB,
        NODE_CLOSED = 0xFF9C8F8F, NODE_GOLD = 0xFFB8892A, NODE_WONDER = 0xFFF1DC98;

    /**
     * The city's research (CityTree, from the server's "research"): what the town is studying, who chose it and why,
     * its points and how they come; and the whole tree at once. [perks] Ten branches now, in two bands of five, each a
     * column of its tiers from the first at the top to its wonder at the foot; where a tier is a choice of two (Guild
     * Monopolies or the Free Market) the pair stand side by side, and the one not taken is closed for good, greyed and
     * struck through. Each node is coloured by its state (done green, studied amber with its progress, open light,
     * locked grey, closed dull), each wonder edged in gold (and filled gold where the town holds it); the mouse over
     * one tells the whole of it, a wonder's state in the world with it; and what was done when, along the foot.
     */
    private void research(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        CompoundTag r = data.getCompound("research");
        List<CompoundTag> civics = new ArrayList<>();
        ListTag cl = r.getList("civics", Tag.TAG_COMPOUND);
        for (int i = 0; i < cl.size(); i++) civics.add(cl.getCompound(i));
        if (civics.isEmpty()) {
            g.drawString(font, "No research in these books yet.", x, y, Ui.MUTED, false);
            return;
        }
        int points = r.getInt("points"), rate = r.getInt("rate");
        // The head: what is being studied, and how far on.
        String head;
        if (r.contains("now")) {
            int cost = r.getInt("now_cost"), days = r.getInt("days_left");
            head = "Researching " + r.getString("now_title") + ": " + Math.min(points, cost) + " of " + cost + " points, "
                + (days > 0 ? "about " + plural(days, "day") + " to go" : "done at the next morning's books");
        } else if (r.getBoolean("finished") || r.getInt("done") >= r.getInt("total")) {
            head = "The whole tree is done: " + r.getInt("done") + " civics, every branch to its top.";
        } else {
            head = "Nothing chosen yet: " + r.getString("chooser") + " chooses at the next morning's books.";
        }
        g.drawString(font, Ui.clip(font, head, cw), x, y, Ui.INK, false);
        if (r.contains("now")) {
            long since = r.getLong("since");
            small(g, Ui.clip(font, r.getString("by") + " chose it: " + r.getString("why") + (since > 0 ? " (day " + since + ")" : "") + ".",
                (int) (cw / 0.75)), x, y + 11, Ui.MUTED);
        }
        String rateWords = r.contains("rate_day") ? r.getString("rate_day") : Integer.toString(rate);
        small(g, Ui.clip(font, r.getInt("done") + " of " + r.getInt("total") + " done · " + plural(points, "point") + " in hand · +" + rateWords
            + " a day (" + r.getString("rate_why") + ")", (int) (cw / 0.75)), x, y + 19, Ui.MUTED);
        // The tree: two bands of five branches.
        ListTag branches = r.getList("branches", Tag.TAG_COMPOUND);
        int perBand = 5, bands = Math.max(1, (branches.size() + perBand - 1) / perBand);
        int gy = y + 29, histH = 9, gap = 5, bandGap = 4;
        int colW = (cw - gap * (perBand - 1)) / perBand;
        int bandH = (ch - (gy - y) - histH - bandGap * (bands - 1)) / bands;
        // Each branch's tiers, and in each tier its civics (one, or a pair) in the order the books give them.
        java.util.Map<Integer, List<List<CompoundTag>>> byBranch = new java.util.HashMap<>();
        for (CompoundTag c : civics) {
            int b = c.getInt("branch"), tier = c.getInt("tier");
            List<List<CompoundTag>> tiers = byBranch.computeIfAbsent(b, k -> new ArrayList<>());
            while (tiers.size() < tier) tiers.add(new ArrayList<>());
            if (tier >= 1) tiers.get(tier - 1).add(c);
        }
        CompoundTag over = null;
        for (int band = 0; band < bands; band++) {
            int by = gy + band * (bandH + bandGap);
            int rows = 1;
            for (int b = band * perBand; b < Math.min(branches.size(), (band + 1) * perBand); b++) {
                rows = Math.max(rows, byBranch.getOrDefault(b, List.of()).size());
            }
            int nodeGap = 2, top0 = by + 10;
            int nodeH = Math.max(9, (bandH - 10 - nodeGap * (rows - 1)) / rows);
            for (int b = band * perBand; b < Math.min(branches.size(), (band + 1) * perBand); b++) {
                CompoundTag bt = branches.getCompound(b);
                int nx = x + (b - band * perBand) * (colW + gap);
                String title = bt.getString("title") + " " + bt.getInt("done") + "/" + bt.getInt("of");
                Ui.section(g, font, Ui.clip(font, title, colW), nx, by, colW);
                List<List<CompoundTag>> tiers = byBranch.getOrDefault(b, List.of());
                for (int t = 0; t < tiers.size(); t++) {
                    List<CompoundTag> here = tiers.get(t);
                    int top = top0 + t * (nodeH + nodeGap);
                    if (top + nodeH > by + bandH) break;                    // [ui29] a short window: the tiers that fit, not over the next band
                    if (t > 0) {
                        // The step up from the tier before: dark where the way is walked, faint where it is not yet.
                        boolean walked = here.stream().anyMatch(c -> !c.getString("state").equals("locked"));
                        g.fill(nx + colW / 2, top - nodeGap, nx + colW / 2 + 1, top, walked ? Ui.EDGE : Ui.EDGE_SOFT);
                    }
                    int n = Math.max(1, here.size()), each = (colW - (n - 1) * 3) / n;
                    for (int k = 0; k < here.size(); k++) {
                        int kx = nx + k * (each + 3);
                        civicNode(g, here.get(k), kx, top, each, nodeH, points);
                        if (mx >= kx && mx < kx + each && my >= top && my < top + nodeH) over = here.get(k);
                    }
                    if (n == 2) {
                        // The choice between them: a little "or" in the gap.
                        int ox = nx + each, oy = top + nodeH / 2 - 1;
                        g.fill(ox, oy, ox + 3, oy + 1, Ui.EDGE);
                    }
                }
            }
        }
        // What was done when, the newest last, in a line along the foot.
        int hy = y + ch - histH + 1;
        ListTag hist = r.getList("history", Tag.TAG_STRING);
        List<String> done = new ArrayList<>();
        for (int i = 0; i < hist.size(); i++) done.add(hist.getString(i));
        String history = done.isEmpty() ? "Nothing done yet: the first civic comes in a few mornings."
            : "Done: " + String.join(" · ", done.subList(Math.max(0, done.size() - 6), done.size())) + (done.size() > 6 ? " (and " + (done.size() - 6) + " before)" : "");
        small(g, Ui.clip(font, history, (int) (cw / 0.75)), x, hy, Ui.MUTED);
        if (over != null) {
            List<Component> tip = new ArrayList<>();
            String branch = over.getInt("branch") < branches.size() ? branches.getCompound(over.getInt("branch")).getString("title") : "";
            boolean wonder = over.getBoolean("wonder");
            tip.add(Component.literal(over.getString("title") + (wonder ? " — a wonder of the world" : ""))
                .withStyle(net.minecraft.ChatFormatting.BOLD).withColor(wonder ? 0xE0B040 : 0xFFFFFF));
            tip.add(Component.literal(branch + ", tier " + over.getInt("tier") + " · " + over.getInt("cost") + " points").withColor(0xA0A0A0));
            for (String line : wrapWords(over.getString("about"), 46)) tip.add(Component.literal(line));
            if (!over.getString("rival").isEmpty()) {
                tip.add(Component.literal("One or the other: " + over.getString("title") + " or " + over.getString("rival")
                    + ". Taking it closes the other for good.").withColor(0xD0A0A0));
            }
            String state = over.getString("state");
            int cost = over.getInt("cost");
            String says = switch (state) {
                case "done" -> "Done on day " + over.getLong("day") + ".";
                case "now" -> "Being studied: " + Math.min(points, cost) + " of " + cost + " points"
                    + (r.getInt("days_left") > 0 ? ", about " + plural(r.getInt("days_left"), "day") + " to go." : ", done tomorrow.");
                case "open" -> "Open: the leader may choose it next.";
                case "closed" -> "Closed: " + over.getString("closed_why") + ".";
                default -> "Locked: " + over.getString("needs") + " first.";
            };
            int colour = switch (state) {
                case "done" -> 0x7FD67F;
                case "now" -> 0xF2C14E;
                case "open" -> 0xFFFFFF;
                case "closed" -> 0xD08080;
                default -> 0xB0B0B0;
            };
            tip.add(Component.literal(says).withColor(colour));
            if (wonder && !over.getString("wonder_state").isEmpty()) {
                tip.add(Component.literal("The wonder: " + over.getString("wonder_state") + ".").withColor(0xE0B040));
            }
            hover = tip;
            hoverX = mx;
            hoverY = my;
        }
    }

    /**
     * One civic on the tree: its name and, where there is room, its cost, progress or the day it was done. A closed
     * one dull and struck through; a wonder edged in gold, and filled gold where the town holds it.
     */
    private void civicNode(GuiGraphics g, CompoundTag c, int x, int y, int w, int h, int points) {
        String state = c.getString("state");
        boolean wonder = c.getBoolean("wonder"), ours = c.getBoolean("wonder_ours");
        int bed = switch (state) {
            case "done" -> wonder && ours ? NODE_WONDER : NODE_DONE;
            case "now" -> NODE_NOW;
            case "open" -> NODE_OPEN;
            case "closed" -> NODE_CLOSED;
            default -> NODE_LOCKED;
        };
        int spine = switch (state) { case "done" -> GREEN; case "now" -> AMBER; case "open" -> BLUE; case "closed" -> RED; default -> GREY; };
        boolean dim = state.equals("locked") || state.equals("closed");
        g.fill(x, y, x + w, y + h, bed);
        g.renderOutline(x, y, w, h, wonder ? NODE_GOLD : dim ? Ui.EDGE_SOFT : Ui.EDGE);
        if (wonder) g.renderOutline(x + 1, y + 1, w - 2, h - 2, NODE_GOLD);
        g.fill(x, y, x + 2, y + h, spine);
        int ink = dim ? Ui.FAINT : Ui.INK;
        String title = Ui.clip(font, c.getString("title"), (int) ((w - 6) / 0.75));
        small(g, title, x + 4, y + 2, ink);
        if (state.equals("closed")) {
            // Struck through: the road not taken.
            int tw = Math.min(w - 6, (int) (font.width(title) * 0.75));
            g.fill(x + 4, y + 5, x + 4 + tw, y + 6, Ui.BAD);
        }
        int cost = c.getInt("cost");
        if (state.equals("now")) {
            Ui.bar(g, x + 4, y + h - 4, Math.max(6, w - 8), 2, Math.min(1F, points / (float) Math.max(1, cost)), AMBER);
        }
        if (h < 17) return;
        // A second line, where the node has the room for it.
        int fy = y + 9;
        switch (state) {
            case "done" -> small(g, Ui.clip(font, wonder ? (ours ? "Ours, day " + c.getLong("day") : "Done, day " + c.getLong("day"))
                : "Done, day " + c.getLong("day"), (int) ((w - 6) / 0.75)), x + 4, fy, Ui.GOOD);
            case "now" -> small(g, Math.min(points, cost) + "/" + cost, x + 4, fy, Ui.WARN);
            case "open" -> small(g, Ui.clip(font, cost + " · open", (int) ((w - 6) / 0.75)), x + 4, fy, Ui.MUTED);
            case "closed" -> small(g, "closed", x + 4, fy, Ui.BAD);
            default -> small(g, Ui.clip(font, Integer.toString(cost), (int) ((w - 6) / 0.75)), x + 4, fy, Ui.FAINT);
        }
    }

    /** Words broken into lines of at most this many letters, for a tooltip. */
    private static List<String> wrapWords(String text, int max) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (line.length() > 0 && line.length() + 1 + word.length() > max) {
                out.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    private void board(GuiGraphics g, int x, int y, int cw, int ch) {
        List<String> parts = new ArrayList<>();
        parts.add(data.getString("board_title"));
        for (String p : data.getString("board").split("\n")) parts.add(p);
        lines(g, parts, x, y, cw, ch);
    }

    // ------------------------------------------------------------------ the charts

    record Series(String name, int[] values, int colour) {}

    /** A line chart over the range: the lines, a scale, the first and last day, a key; the day under the mouse read out. */
    private void chart(GuiGraphics g, int x, int y, int cw, int ch, String title, int mx, int my, Series... all) {
        int[] days = days();
        int n = span();
        int from = days.length - n;
        small(g, Ui.clip(font, title, (int) ((cw - 4) / 0.75)), x, y, Ui.FAINT);
        int px = x + 24, py = y + 9, pw = cw - 26, ph = ch - 20;
        g.fill(px, py, px + pw, py + ph, 0xFFD4D4D4);
        g.renderOutline(px - 1, py - 1, pw + 2, ph + 2, Ui.EDGE_SOFT);
        if (n <= 0 || pw < 10 || ph < 10) return;
        int max = 1, min = 0;
        for (Series s : all) for (int i = Math.max(0, s.values().length - n); i < s.values().length; i++) {
            max = Math.max(max, s.values()[i]);
            min = Math.min(min, s.values()[i]);
        }
        max = niceUp(max);
        // The scale: four lines, labelled.
        for (int k = 0; k <= 4; k++) {
            int gy = py + ph - (int) ((ph - 1) * k / 4.0);
            g.fill(px, gy, px + pw, gy + 1, k == 0 ? Ui.EDGE_SOFT : 0xFFC0C0C0);
            String lbl = shortNum(min + (max - min) * k / 4);
            small(g, lbl, px - 2 - (int) (font.width(lbl) * 0.75), gy - 3, Ui.FAINT);
        }
        small(g, "day " + days[from], px, py + ph + 2, Ui.FAINT);
        String lastDay = "day " + days[days.length - 1];
        small(g, lastDay, px + pw - (int) (font.width(lastDay) * 0.75), py + ph + 2, Ui.FAINT);
        // The lines.
        for (Series s : all) {
            int[] v = s.values();
            int off = v.length - n;
            int prevX = -1, prevY = -1;
            for (int i = 0; i < n; i++) {
                if (off + i < 0) continue;
                int sx = px + (n == 1 ? pw / 2 : (int) Math.round(i * (pw - 1) / (double) (n - 1)));
                int sy = py + ph - 1 - (int) Math.round((v[off + i] - min) * (ph - 2) / (double) Math.max(1, max - min));
                if (prevX >= 0) line(g, prevX, prevY, sx, sy, s.colour());
                else g.fill(sx, sy, sx + 1, sy + 1, s.colour());
                prevX = sx;
                prevY = sy;
            }
        }
        // The key, wrapping to a second row rather than leaving a line unnamed.
        int kx = px + 3, ky = py + 1;
        for (Series s : all) {
            int kw = (int) (font.width(s.name()) * 0.75) + 10;
            if (kx + kw > px + pw && kx > px + 3) {
                kx = px + 3;
                ky += 8;
                if (ky > py + ph - 8) break;
            }
            g.fill(kx, ky + 2, kx + 6, ky + 4, s.colour());
            small(g, s.name(), kx + 8, ky, Ui.MUTED);
            kx += kw + 4;
        }
        // The day under the mouse.
        if (mx >= px && mx < px + pw && my >= py && my < py + ph) {
            int i = n == 1 ? 0 : (int) Math.round((mx - px) * (n - 1) / (double) (pw - 1));
            i = Math.max(0, Math.min(n - 1, i));
            int sx = px + (n == 1 ? pw / 2 : (int) Math.round(i * (pw - 1) / (double) (n - 1)));
            g.fill(sx, py, sx + 1, py + ph, 0x80000000);
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal("Day " + days[from + i]));
            for (Series s : all) {
                int idx = s.values().length - n + i;
                if (idx >= 0 && idx < s.values().length) tip.add(Component.literal(s.name() + ": " + s.values()[idx]).withColor(s.colour() & 0xFFFFFF));
            }
            hover = tip;
            hoverX = mx;
            hoverY = my;
        }
    }

    /** A bar chart over the range: each day's bars side by side, each series its colour. */
    private void bars(GuiGraphics g, int x, int y, int cw, int ch, String title, int mx, int my, Series... all) {
        int[] days = days();
        int n = span();
        small(g, Ui.clip(font, title, (int) ((cw - 4) / 0.75)), x, y, Ui.FAINT);
        int px = x + 24, py = y + 9, pw = cw - 26, ph = ch - 20;
        g.fill(px, py, px + pw, py + ph, 0xFFD4D4D4);
        g.renderOutline(px - 1, py - 1, pw + 2, ph + 2, Ui.EDGE_SOFT);
        if (n <= 0 || pw < 10 || ph < 10) return;
        int max = 1;
        for (Series s : all) for (int i = Math.max(0, s.values().length - n); i < s.values().length; i++) max = Math.max(max, s.values()[i]);
        max = niceUp(max);
        for (int k = 0; k <= 2; k++) {
            int gy = py + ph - (int) ((ph - 1) * k / 2.0);
            g.fill(px, gy, px + pw, gy + 1, k == 0 ? Ui.EDGE_SOFT : 0xFFC0C0C0);
            String lbl = shortNum(max * k / 2);
            small(g, lbl, px - 2 - (int) (font.width(lbl) * 0.75), gy - 3, Ui.FAINT);
        }
        double slot = pw / (double) n;
        int k = all.length;
        for (int i = 0; i < n; i++) {
            int sx = px + (int) (i * slot);
            int bw = Math.max(1, (int) (slot / k) - (slot > 4 ? 1 : 0));
            for (int s = 0; s < k; s++) {
                int[] v = all[s].values();
                int idx = v.length - n + i;
                if (idx < 0) continue;
                int bh = (int) Math.round(v[idx] * (ph - 1) / (double) max);
                if (bh <= 0) continue;
                g.fill(sx + s * bw, py + ph - bh, sx + s * bw + bw, py + ph, all[s].colour());
            }
        }
        small(g, "day " + days[days.length - n], px, py + ph + 2, Ui.FAINT);
        String lastDay = "day " + days[days.length - 1];
        small(g, lastDay, px + pw - (int) (font.width(lastDay) * 0.75), py + ph + 2, Ui.FAINT);
        int kx = px + 3;
        for (Series s : all) {
            g.fill(kx, py + 3, kx + 6, py + 5, s.colour());
            small(g, s.name(), kx + 8, py + 1, Ui.MUTED);
            kx += (int) (font.width(s.name()) * 0.75) + 14;
        }
        if (mx >= px && mx < px + pw && my >= py && my < py + ph) {
            int i = Math.max(0, Math.min(n - 1, (int) ((mx - px) / slot)));
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal("Day " + days[days.length - n + i]));
            for (Series s : all) {
                int idx = s.values().length - n + i;
                if (idx >= 0) tip.add(Component.literal(s.name() + ": " + s.values()[idx]).withColor(s.colour() & 0xFFFFFF));
            }
            hover = tip;
            hoverX = mx;
            hoverY = my;
        }
    }

    /** Bars stacked a day at a time: what each part was, and the whole, with the day under the mouse read out. */
    private void stacked(GuiGraphics g, int x, int y, int cw, int ch, String title, int mx, int my, List<Series> all) {
        int[] days = days();
        int n = span();
        small(g, Ui.clip(font, title, (int) ((cw - 4) / 0.75)), x, y, Ui.FAINT);
        int px = x + 24, py = y + 9, pw = cw - 26, ph = ch - 20;
        g.fill(px, py, px + pw, py + ph, 0xFFD4D4D4);
        g.renderOutline(px - 1, py - 1, pw + 2, ph + 2, Ui.EDGE_SOFT);
        if (n <= 0 || pw < 10 || ph < 10 || all.isEmpty()) return;
        int[] totals = new int[n];
        for (Series s : all) {
            int[] v = s.values();
            for (int i = 0; i < n; i++) {
                int idx = v.length - n + i;
                if (idx >= 0) totals[i] += Math.max(0, v[idx]);
            }
        }
        int max = 1;
        for (int t : totals) max = Math.max(max, t);
        max = niceUp(max);
        for (int k = 0; k <= 2; k++) {
            int gy = py + ph - (int) ((ph - 1) * k / 2.0);
            g.fill(px, gy, px + pw, gy + 1, k == 0 ? Ui.EDGE_SOFT : 0xFFC0C0C0);
            String lbl = shortNum(max * k / 2);
            small(g, lbl, px - 2 - (int) (font.width(lbl) * 0.75), gy - 3, Ui.FAINT);
        }
        double slot = pw / (double) n;
        int bw = Math.max(1, (int) slot - (slot > 4 ? 1 : 0));
        for (int i = 0; i < n; i++) {
            int sx = px + (int) (i * slot);
            int base = 0;
            for (Series s : all) {
                int[] v = s.values();
                int idx = v.length - n + i;
                if (idx < 0 || v[idx] <= 0) continue;
                int y0 = py + ph - (int) Math.round(base * (ph - 1) / (double) max);
                base += v[idx];
                int y1 = py + ph - (int) Math.round(base * (ph - 1) / (double) max);
                if (y0 > y1) g.fill(sx, y1, sx + bw, y0, s.colour());
            }
        }
        small(g, "day " + days[days.length - n], px, py + ph + 2, Ui.FAINT);
        String lastDay = "day " + days[days.length - 1];
        small(g, lastDay, px + pw - (int) (font.width(lastDay) * 0.75), py + ph + 2, Ui.FAINT);
        int kx = px + 3, ky = py + 1;
        for (Series s : all) {
            int kw = (int) (font.width(s.name()) * 0.75) + 12;
            if (kx + kw > px + pw) { kx = px + 3; ky += 8; }
            if (ky > py + ph - 8) break;
            g.fill(kx, ky + 2, kx + 6, ky + 4, s.colour());
            small(g, s.name(), kx + 8, ky, Ui.MUTED);
            kx += kw + 2;
        }
        if (mx >= px && mx < px + pw && my >= py && my < py + ph) {
            int i = Math.max(0, Math.min(n - 1, (int) ((mx - px) / slot)));
            List<Component> tip = new ArrayList<>();
            tip.add(Component.literal("Day " + days[days.length - n + i] + ": " + totals[i] + " in all"));
            for (Series s : all) {
                int idx = s.values().length - n + i;
                if (idx >= 0 && s.values()[idx] > 0) {
                    int pct = totals[i] == 0 ? 0 : Math.round(s.values()[idx] * 100f / totals[i]);
                    tip.add(Component.literal(s.name() + ": " + s.values()[idx] + " (" + pct + "%)").withColor(s.colour() & 0xFFFFFF));
                }
            }
            hover = tip;
            hoverX = mx;
            hoverY = my;
        }
    }

    /** A line a pixel wide, stepped (GuiGraphics draws only boxes). */
    private static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int colour) {
        int dx = x1 - x0, dy = y1 - y0;
        int steps = Math.max(Math.abs(dx), Math.abs(dy));
        if (steps == 0) { g.fill(x0, y0, x0 + 1, y0 + 1, colour); return; }
        for (int i = 0; i <= steps; i++) {
            int x = x0 + Math.round(dx * i / (float) steps), y = y0 + Math.round(dy * i / (float) steps);
            g.fill(x, y, x + 1, y + 1, colour);
        }
    }

    private static int niceUp(int v) {
        if (v <= 4) return 4;
        double mag = Math.pow(10, Math.floor(Math.log10(v)));
        double[] steps = { 1, 2, 2.5, 5, 10 };
        for (double s : steps) if (s * mag >= v) return (int) Math.round(s * mag);
        return (int) Math.round(10 * mag);
    }

    private static String shortNum(int v) {
        if (Math.abs(v) >= 10000) return (v / 1000) + "k";
        if (Math.abs(v) >= 1000) return String.format(Locale.ROOT, "%.1fk", v / 1000.0);
        return Integer.toString(v);
    }

    /** [ui] A table's heads at their columns, each clipped to the room before the next (the last left whole). */
    private void heads(GuiGraphics g, String[] heads, int[] cols, int x, int y) {
        for (int i = 0; i < heads.length && i < cols.length; i++) {
            String h = i + 1 < cols.length ? Ui.clip(font, heads[i], (int) ((cols[i + 1] - cols[i] - 2) / 0.75)) : heads[i];
            small(g, h, x + cols[i] + (i == 0 && cols[0] == 0 ? 0 : 0), y, Ui.FAINT);
        }
    }

    private void small(GuiGraphics g, String s, int x, int y, int colour) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75F, 0.75F, 1F);
        g.drawString(font, s, 0, 0, colour, false);
        g.pose().popPose();
    }

    private void small(GuiGraphics g, FormattedCharSequence s, int x, int y, int colour) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75F, 0.75F, 1F);
        g.drawString(font, s, 0, 0, colour, false);
        g.pose().popPose();
    }

    private static String plural(int n, String one) {
        return plural(n, one, one + "s");
    }

    private static String plural(int n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }

    /** [ui53] A trade's id as a word ("FARM" as "Farm"), safe for an empty id. */
    private static String tradeWord(String id) {
        return id.isEmpty() ? "\u2014" : id.charAt(0) + id.substring(1).toLowerCase(Locale.ROOT);
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ the mouse

    /** [ui53] A click, a key, the wheel: what fails is logged once and the board stays open (the game with it). */
    private boolean guarded(String what, java.util.function.BooleanSupplier act) {
        try {
            return act.getAsBoolean();
        } catch (Throwable e) {
            if (!BoardGuard.catchable(e)) throw e;
            BoardGuard.log(what + " on the " + page() + " page", e);
            return true;
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        return guarded("a click", () -> clickBoard(mx, my, button));
    }

    private boolean clickBoard(double mx, double my, int button) {
        if (links.click(mx, my, button)) return true;                    // [teleport] a folk's name, or its buttons
        if (AdminClient.boardClick(mx, my)) return true;                  // [admin]
        if (FavouritesClient.boardClick(mx, my, this)) return true;       // [ui]
        if (FinanceClient.boardClick(mx, my, this)) return true;          // [purse20]
        if (EraClient.boardClick(mx, my, this)) return true;              // [eras]
        if (LifeClient.boardClick(mx, my)) return true;                   // [player15]
        if (page().equals("Inventions") && InventionsPage.mouseClicked(mx, my, button)) return true;   // [screens13] its tools, a drag
        for (Zone z : new ArrayList<>(zones)) {
            if (mx >= z.x0() && mx < z.x1() && my >= z.y0() && my < z.y1()) { z.act().run(); return true; }
        }
        // Close, and the range buttons (where the header last drew them).
        if (in(mx, my, closeX, top + 6, font.width("Close") + 10, 18)) { UiStyle.click(); onClose(); return true; }
        int rx = rangeX;
        if (w < 560) {                                                     // [ui29] the narrow header's one range button
            if (in(mx, my, rx, top + 8, font.width("100d") + 11, 14)) { UiStyle.click(); range = (range + 1) % RANGE_NAMES.length; return true; }
        } else for (int i = 0; i < RANGE_NAMES.length; i++) {
            int bw = font.width(RANGE_NAMES[i]) + 8;
            if (in(mx, my, rx, top + 8, bw - 1, 14)) { UiStyle.click(); range = i; return true; }
            rx += bw;
        }
        // The sections, down the left.
        int sy = top + HEAD_H + 2;
        if (mx >= left && mx < left + 1 + sideW() && my >= sy) {
            int i = (int) ((my - sy) / 22);
            if (i >= 0 && i < SECTIONS.length) { openSection(i); return true; }
        }
        // The section's pages.
        for (int[] b : tabBoxes()) {
            if (in(mx, my, b[0], b[1], b[2], SUB_H)) { openPage(b[3]); return true; }
        }
        int x = pageX(), y = pageTop(), cw = pageW();
        if (page().equals("Jobs") && !jobsMarket && !jobsLabour) {      // [labour] not on the labour market's view either
            y += 12;                                       // under the switch between the trades and the job market
            // A trade picked from the table: its own history below.
            List<CompoundTag> jobs = compounds("jobs");
            jobs.sort(Comparator.comparingInt((CompoundTag c) -> c.getInt("week")).reversed().thenComparing(c -> -c.getInt("hands")));
            int ch = top + h - 8 - y;
            int tableH = Math.min(ch / 2 + 20, 14 + jobs.size() * 11);
            int maxRows = (tableH - 9) / 11;
            int start = Math.max(0, Math.min(scroll, Math.max(0, jobs.size() - maxRows)));
            int row = (int) ((my - (y + 9)) / 11);
            if (mx >= x && mx < x + cw && my >= y + 9 && row >= 0 && row < maxRows && start + row < jobs.size()) {
                String id = jobs.get(start + row).getString("id");
                selectedTrade = id.equals(selectedTrade) ? null : id;
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    /** Open a page by its number, with a click and its scroll at the top. */
    private void openPage(int page) {
        if (page < 0 || page == tab) return;
        UiStyle.click();
        tab = page;
        scroll = 0;
    }

    /** Open a section at its first page (or stay, if the page open is in it already). */
    private void openSection(int i) {
        if (sectionOf(tab) == i) return;
        openPage(pageNumber(SECTIONS[i].pages()[0]));
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        return guarded("a drag", () -> dragBoard(mx, my, button, dx, dy));
    }

    private boolean dragBoard(double mx, double my, int button, double dx, double dy) {
        if (page().equals("Inventions") && InventionsPage.mouseDragged(mx, my)) return true;          // [screens13] the tree panned
        if (page().equals("Buildings") && buildingsMap && TownMapView.mouseDragged(mx, my, dx, dy)) return true;   // [ui53] the town map panned
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (InventionsPage.mouseReleased()) return true;                                               // [screens13]
        if (TownMapView.mouseReleased()) return true;                                                  // [ui53] a click on the town map
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        return guarded("the wheel", () -> scrollBoard(mx, my, dx, dy));
    }

    private boolean scrollBoard(double mx, double my, double dx, double dy) {
        if (page().equals("Inventions") && InventionsPage.mouseScrolled(mx, my, dy, hasShiftDown(), hasControlDown())) return true;   // [screens13]
        if (page().equals("Buildings") && buildingsMap && TownMapView.mouseScrolled(mx, my, dy)) return true;   // [ui53] the town map zoomed
        scroll = Math.max(0, scroll - (int) Math.signum(dy) * 3);
        return true;
    }

    @Override
    public boolean charTyped(char c, int mods) {
        return guarded("a letter typed", () -> typedBoard(c, mods));
    }

    private boolean typedBoard(char c, int mods) {
        // On a page that finds things, what is typed finds them (a digit starts a search only after a letter: alone, it
        // picks a section).
        String find = findText();
        if (find != null && (Character.isLetter(c) || !find.isEmpty() && (Character.isDigit(c) || c == ' ' || c == '_')) && find.length() < 24) {
            finds.put(page(), find + c);
            scroll = 0;
            return true;
        }
        return super.charTyped(c, mods);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == 256 && shouldCloseOnEsc() && (findText() == null || findText().isEmpty())) { onClose(); return true; }   // [ui53] Esc closes, whatever else fails
        return guarded("a key", () -> keyBoard(key, scan, mods));
    }

    private boolean keyBoard(int key, int scan, int mods) {
        // Backspace takes back a letter of what is typed; Esc clears it before it closes the books.
        String find = findText();
        if (find != null && !find.isEmpty() && (key == 259 || key == 256)) {
            finds.put(page(), key == 256 ? "" : find.substring(0, find.length() - 1));
            scroll = 0;
            return true;
        }
        // Left and right: the section's next page; 1-7 the sections; Tab and Shift-Tab the next and last section.
        String[] pages = SECTIONS[sectionOf(tab)].pages();
        int at = java.util.Arrays.asList(pages).indexOf(TABS[tab]);
        if (key == 263) { openPage(pageNumber(pages[(at + pages.length - 1) % pages.length])); return true; }
        if (key == 262) { openPage(pageNumber(pages[(at + 1) % pages.length])); return true; }
        if (key >= 49 && key < 49 + SECTIONS.length && (find == null || find.isEmpty())) { openSection(key - 49); return true; }
        if (key == 258) {
            boolean back = (mods & 1) != 0;
            openSection((sectionOf(tab) + (back ? SECTIONS.length - 1 : 1)) % SECTIONS.length);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
