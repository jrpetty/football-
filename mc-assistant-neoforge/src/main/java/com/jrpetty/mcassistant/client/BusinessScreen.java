package com.jrpetty.mcassistant.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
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

/**
 * [business-books] A business's books on a page (entity/BusinessBooks.books): who owns it and who works there and what
 * each is paid; today, this week and all time (takings, cost of goods, margin, wages, rent, running costs, taxes,
 * losses, interest, net profit, the owners' drawings); a chart of the last fourteen days; item by item what it sold,
 * for what, what it cost, the margin, and how one is made (its last batch's ingredients and their cost, and the standard
 * cost with its labour); its stock at cost; what it bought from whom at what price; and why its prices moved. Or, sent
 * with "list", the town's businesses a line each, a click to any one's books.
 *
 * <p>[biz7] How it earns (entity/BizMath, the page under "earn"): why it makes or loses money, in a few dry verdicts and
 * the figures behind them: its takings by ware and by who paid, when it sells, what's helping and what's hurting, its
 * trend and outlook, its break-even; the Wares tab ware by ware against the going price, sortable, a click for the
 * detail (who buys it, its price day by day, its rivals, how it's made); the Costs tab each hand's pay and share of the
 * work, what it bought from whom, its inputs against last week, and each fee with what it is for; the list each
 * business's main wares, margin, trend and a line why, sortable. Those three tabs and the list scroll by the pixel and
 * fold their columns into one at a small window.
 *
 * <p>Its buttons run the business commands (/village business ...) on the server, not as chat ([player15]: net/LifeNetwork),
 * so they work on a server that bans commands, and the commands still work typed.
 */
public class BusinessScreen extends Screen {

    private static final String[] TABS = { "Summary", "How it earns", "Wares", "Costs", "Stock & orders", "Premises", "Notes" };
    private static final String[] TABS_SHORT = { "Summary", "Earns", "Wares", "Costs", "Stock", "Room", "Notes" };
    private static final int PAD = 8, HEAD = 34;
    private static final int T_SUMMARY = 0, T_EARNS = 1, T_WARES = 2, T_COSTS = 3, T_STOCK = 4, T_ROOM = 5;
    /** [biz7] Who paid, by entity/Business.Payer's order: its colour. */
    private static final int[] PAYER_FILL = { UiStyle.SUCCESS_FILL, UiStyle.INFO_FILL, 0xFF8A5FB8, UiStyle.WARNING_FILL, 0xFF3F9E9A, 0xFF9A9A9A };
    /** [biz7] A ware's colour in the takings bar, by its place. */
    private static final int[] WARE_FILL = { UiStyle.INFO_FILL, UiStyle.SUCCESS_FILL, UiStyle.WARNING_FILL, 0xFF8A5FB8, 0xFF3F9E9A, 0xFF9A9A9A, 0xFF6E6E6E };

    private CompoundTag data;
    private int left, top, w, h, tab, scroll;
    private final List<int[]> boxes = new ArrayList<>();
    private final List<Runnable> acts = new ArrayList<>();
    private EditBox item, qty;
    /** [biz7] The scrolling tabs' and the list's offset in pixels; the view they draw in. */
    private final UiStyle.Scroll px = new UiStyle.Scroll();
    private int viewTop, viewBottom;
    /** [biz7] The Wares tab's order (takings, profit, margin, units) and the ware opened for its detail; the list's order. */
    private int wareSort, listSort = -1;
    private boolean listDown = true;
    private String openWare = "";

    public BusinessScreen(CompoundTag data) {
        super(Component.literal("Business books"));
        this.data = data;
    }

    /** The server's answer: open the books, or bring the open page up to date. */
    public static void show(CompoundTag data) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (mc.screen instanceof BusinessScreen open && open.data.getString("id").equals(data.getString("id")) && !data.getBoolean("list")) {
            open.data = data;
            open.rebuildWidgets();
            return;
        }
        mc.setScreen(new BusinessScreen(data));
    }

    private boolean list() {
        return data.getBoolean("list");
    }

    @Override
    protected void init() {
        w = Math.min(440, width - 8);
        h = Math.min(282, height - 8);
        left = (width - w) / 2;
        top = (height - h) / 2;
        item = null;
        qty = null;
        if (!list() && tab == T_STOCK && data.getBoolean("full") && (data.getBoolean("mine") || data.getBoolean("admin")) && !data.getBoolean("public")) {
            item = new EditBox(font, left + PAD + 70, top + h - 22, 90, 14, Component.literal("Item"));
            item.setHint(Component.literal("wheat").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            item.setMaxLength(48);
            qty = new EditBox(font, left + PAD + 164, top + h - 22, 40, 14, Component.literal("How many"));
            qty.setHint(Component.literal("30").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            qty.setFilter(s -> s.matches("\\d{0,5}"));
            addRenderableWidget(item);
            addRenderableWidget(qty);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** [biz7] Does this tab scroll by the pixel? */
    private boolean pixelTab() {
        return list() || tab == T_EARNS || tab == T_WARES || tab == T_COSTS || tab == T_ROOM;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        boxes.clear();
        acts.clear();
        UiStyle.shadow(g, left, top, w, h);
        UiStyle.panel(g, left, top, w, h);
        UiStyle.headerBand(g, left, top, w, HEAD - 6);
        int x = left + PAD, inner = w - PAD * 2;
        if (list()) {
            UiStyle.title(g, font, UiStyle.clip(font, "Businesses of " + data.getString("town"), inner - 50), x, top + 6);
            button(g, "Close", left + w - PAD - 40, top + 6, 40, mx, my, this::onClose);   // [ui] a way out besides Esc
            small(g, "Click a business for its books, a heading to sort. Every coin is counted: " + data.getString("census"), x, top + 20, UiStyle.TEXT_MUTED, inner - 48);
            drawList(g, x, top + HEAD, inner, mx, my);
        } else {
            String title = data.getString("name") + (data.getString("tier").isEmpty() ? "" : " · " + data.getString("tier") + " premises")
                + (data.getBoolean("open") ? "" : " (closed)");
            UiStyle.title(g, font, UiStyle.clip(font, title, inner - 84), x, top + 6);
            small(g, data.getString("type") + " of " + data.getString("town") + " · owned by " + data.getString("ownersWords") + " · since day "
                + data.getLong("opened"), x, top + 18, UiStyle.TEXT_MUTED, inner - 78);
            // [ui29] a way out besides Esc, as the list has; the list beside it, named for what it is
            button(g, "Close", left + w - PAD - 40, top + 6, 40, mx, my, this::onClose);
            button(g, "All", left + w - PAD - 40 - 4 - 30, top + 6, 30, mx, my, () -> command("village business"));
            // [biz7] six tabs; their short names when the window is narrow
            int full = 0;
            for (String t : TABS) full += font.width(t) + 12;
            String[] tabs = full > inner ? TABS_SHORT : TABS;
            int tx = x;
            for (int i = 0; i < tabs.length; i++) {
                int tw = font.width(tabs[i]) + 10;
                boolean over = mx >= tx && mx < tx + tw && my >= top + HEAD - 6 && my < top + HEAD + 8;
                UiStyle.topTab(g, tx, top + HEAD - 6, tw, 14, UiStyle.State.of(true, i == tab, over));
                g.drawString(font, tabs[i], tx + 5, top + HEAD - 3, UiStyle.TEXT, false);
                int k = i;
                zone(tx, top + HEAD - 6, tw, 14, () -> { tab = k; scroll = 0; px.reset(); rebuildWidgets(); });
                tx += tw + 2;
            }
            int y = top + HEAD + 12;
            if (!data.getBoolean("full") && tab == T_EARNS) {
                earnsPublic(g, x, y, inner);
            } else if (tab == T_ROOM) {
                scrolling(g, x, y, inner, mx, my, this::room);                  // [biggrow] its premises, for anybody to see
            } else if (!data.getBoolean("full") && tab > 0) {
                small(g, "The full books are for the owners, the town's citizens and its friends.", x, y, UiStyle.TEXT_MUTED, inner);
            } else {
                switch (tab) {
                    case T_SUMMARY -> summary(g, x, y, inner, mx, my);
                    case T_EARNS -> scrolling(g, x, y, inner, mx, my, this::earns);
                    case T_WARES -> scrolling(g, x, y, inner, mx, my, this::wares);
                    case T_COSTS -> scrolling(g, x, y, inner, mx, my, this::costs);
                    case T_STOCK -> stock(g, x, y, inner, mx, my);
                    default -> notes(g, x, y, inner);
                }
            }
        }
        for (var r : renderables) r.render(g, mx, my, pt);
    }

    /** [biz7] A page drawn in a clipped view and scrolled by the pixel: {@code body} draws from a y and returns where it ended. */
    private interface Body {
        int draw(GuiGraphics g, int x, int y, int inner, int mx, int my);
    }

    private void scrolling(GuiGraphics g, int x, int y, int inner, int mx, int my, Body body) {
        viewTop = y - 2;
        viewBottom = top + h - 6;
        int room = viewBottom - viewTop;
        g.enableScissor(x - 4, viewTop, x + inner + 2, viewBottom);
        int end = body.draw(g, x, y - px.offset(), inner - 4, mx, my);
        g.disableScissor();
        px.fit(end + px.offset() - y + 6, room);
        UiStyle.scrollBar(g, x + inner - 2, viewTop, room, px.offset(), px.max(), room);
    }

    /** [biz7] Is this band of the page in view (worth drawing, or hovering)? */
    private boolean seen(int y, int hgt) {
        return y + hgt > viewTop && y < viewBottom;
    }

    private boolean over(int mx, int my, int x, int y, int bw, int bh) {
        return mx >= x && mx < x + bw && my >= y && my < y + bh && my >= viewTop && my < viewBottom;
    }

    // ------------------------------------------------------------------ the town's list

    private static final String[] LIST_HEADS = { "Business", "Week took", "Week net", "Margin", "Trend" };
    private static final String[] LIST_KEYS = { "name", "rev7", "net7", "margin", "trend" };

    private void drawList(GuiGraphics g, int x, int y, int inner, int mx, int my) {
        ListTag tagRows = data.getList("rows", Tag.TAG_COMPOUND);
        if (tagRows.isEmpty()) {                                       // [ui] an empty state, not a lone line
            int bh = top + h - PAD - y;
            UiStyle.well(g, x - 2, y, inner + 4, bh, UiStyle.PAGE);
            UiStyle.empty(g, font, "No businesses yet", "A café, a shop or a tavern built makes the first.", x - 2, y, inner + 4, bh);
            return;
        }
        List<CompoundTag> rows = new ArrayList<>();
        for (int i = 0; i < tagRows.size(); i++) rows.add(tagRows.getCompound(i));
        if (listSort >= 0) {                                            // [biz7] by the heading clicked
            String k = LIST_KEYS[listSort];
            Comparator<CompoundTag> by = k.equals("name") ? Comparator.comparing((CompoundTag r) -> r.getString("name").toLowerCase(Locale.ROOT))
                : k.equals("trend") ? Comparator.comparingLong((CompoundTag r) -> r.getInt("trend") * 1_000_000L + (r.getLong("net7") - r.getLong("netPrev")))
                : Comparator.comparingLong((CompoundTag r) -> r.getLong(k));
            rows.sort(listDown ? by.reversed() : by);
        }
        boolean wide = inner >= 360;
        int[] cols = wide ? new int[]{ 0, inner * 40 / 100, inner * 53 / 100, inner * 66 / 100, inner * 76 / 100 }
            : new int[]{ 0, inner * 44 / 100, inner * 61 / 100, inner * 78 / 100, inner * 90 / 100 };
        for (int i = 0; i < LIST_HEADS.length; i++) {
            int cw = (i + 1 < cols.length ? cols[i + 1] : inner) - cols[i];
            boolean ov = mx >= x + cols[i] && mx < x + cols[i] + cw && my >= y - 1 && my < y + 8;
            sortHead(g, LIST_HEADS[i], x + cols[i], y, cw, listSort == i, listDown, ov);
            int k = i;
            zone(x + cols[i], y - 1, cw, 9, () -> { if (listSort == k) listDown = !listDown; else { listSort = k; listDown = k != 0; } });
        }
        viewTop = y + 10;
        viewBottom = top + h - 6;
        int room = viewBottom - viewTop;
        g.enableScissor(x - 2, viewTop, x + inner, viewBottom);
        int ry = viewTop + 1 - px.offset();
        for (CompoundTag r : rows) {
            int rh = 20;
            if (seen(ry, rh)) {
                boolean ov = over(mx, my, x, ry - 1, inner, rh - 1);
                if (ov) g.fill(x - 2, ry - 1, x + inner, ry + rh - 2, UiStyle.TILE_HOVER);
                String status = r.getBoolean("open") ? (r.contains("status") ? " (" + r.getString("status") + ")" : "") : " (" + (r.contains("status") ? r.getString("status") : "closed") + ")";
                String tier = r.getString("tier").isEmpty() ? "" : " · " + r.getString("tier");   // [biggrow] its premises' size
                small(g, r.getString("name") + tier + status, x + cols[0], ry, UiStyle.TEXT, cols[1] - 5);
                small(g, p(r.getLong("rev7")), x + cols[1], ry, UiStyle.TEXT, cols[2] - cols[1] - 3);
                long net = r.getLong("net7");
                small(g, p(net), x + cols[2], ry, net >= 0 ? UiStyle.SUCCESS : UiStyle.DANGER, cols[3] - cols[2] - 3);
                int m = r.contains("margin") ? r.getInt("margin") : -1;
                small(g, m < 0 ? "–" : m + "%", x + cols[3], ry, UiStyle.TEXT_MUTED, cols[4] - cols[3] - 3);
                int tr = r.getInt("trend");
                small(g, tr > 0 ? "▲" : tr < 0 ? "▼" : "▸", x + cols[4], ry, tr == 0 ? UiStyle.TEXT_FAINT : tr > 0 ? UiStyle.SUCCESS : UiStyle.DANGER, 10);
                // the second line: who owns it, what it sells, and why it stands as it does
                String owner = r.getBoolean("town") ? "the town" : r.getString("owner");
                String sells = r.getString("wares").isEmpty() ? "" : " · sells: " + r.getString("wares");
                String why = r.getString("line").isEmpty() ? "" : " · " + r.getString("line");
                small(g, owner + " · " + r.getInt("staff") + (r.getInt("staff") == 1 ? " hand" : " hands") + sells + why, x + 6, ry + 9, UiStyle.TEXT_FAINT, inner - 8);
                if (ov) {
                    List<Component> tip = new ArrayList<>();
                    tip.add(Component.literal(r.getString("name") + ": " + r.getString("type") + ", " + owner));
                    tip.add(Component.literal("This week took " + p(r.getLong("rev7")) + ", net " + p(net) + (m >= 0 ? ", " + m + "% margin" : "")
                        + "; last week net " + p(r.getLong("netPrev"))));
                    tip.add(Component.literal("Since it opened: took " + p(r.getLong("revAll")) + ", net " + p(r.getLong("netAll"))));
                    if (!r.getString("hours").isEmpty()) tip.add(Component.literal("Open " + r.getString("hours")));
                    if (!r.getString("line").isEmpty()) tip.add(Component.literal("Why: " + r.getString("line")));
                    tip.add(Component.literal(r.getBoolean("mirror") ? "Its till: its own books" : r.getBoolean("townAccount")
                        ? "Its takings go to the town's treasury (" + p(r.getLong("treasury")) + "): no till of its own" : "Its till: " + p(r.getLong("till"))));
                    tip.add(Component.literal("Click for its books"));
                    tooltip(tip);
                }
                String id = r.getString("id");
                int z0 = Math.max(ry - 1, viewTop), z1 = Math.min(ry + rh - 1, viewBottom);
                if (z1 > z0) zone(x, z0, inner, z1 - z0, () -> command("village business books " + quoted(id)));
            }
            ry += rh;
        }
        g.disableScissor();
        px.fit(rows.size() * 20 + 4, room);
        UiStyle.scrollBar(g, x + inner - 2, viewTop, room, px.offset(), px.max(), room);
    }

    // ------------------------------------------------------------------ the summary

    /**
     * [lifefix] The summary where the town keeps no coin (the commons, barter, the collective): what it made and handed out
     * this week, in goods, the era's word for why there is no till or profit, and any coin that came in from outside the town
     * (visitors, traders, players) said as such. A commons town's café showed 94.77c of takings over a page that said no coin
     * changes hands.
     */
    private void noCoinSummary(GuiGraphics g, int x, int y, int half, int inner) {
        int ry = y;
        small(g, "This week, in goods", x, ry, UiStyle.TEXT, half + 20);
        ry += 10;
        small(g, "Made: " + data.getLong("madeWeek") + (data.getLong("madeWeek") == 1 ? " piece" : " pieces"), x, ry, UiStyle.TEXT_MUTED, half + 20);
        ry += 9;
        small(g, "Handed out or swapped: " + data.getLong("outWeek"), x, ry, UiStyle.TEXT_MUTED, half + 20);
        ry += 9;
        small(g, "Held: " + data.getLong("stockUnits"), x, ry, UiStyle.TEXT_MUTED, half + 20);
        ry += 9;
        long outside = data.getLong("coinOutside");
        if (outside > 0) {
            small(g, "Coin from outside the town (visitors, traders, players): " + p(outside), x, ry, UiStyle.TEXT, half + 20);
            ry += 9;
        }
        ry += 4;
        String note = data.getCompound("earn").getString("note");
        for (FormattedCharSequence line : font.split(Component.literal(note), (int) ((half + 20) / 0.75F))) {
            if (ry > top + h - 24) break;
            smallSeq(g, line, x, ry, UiStyle.TEXT_FAINT);
            ry += 8;
        }
        int rx = x + half + 26, rw = inner - half - 26;
        Ui.section(g, font, "Owners", rx, y, rw);
        int sy = y + 12;
        ListTag owners = data.getList("owners", Tag.TAG_COMPOUND);
        for (int i = 0; i < owners.size(); i++) {
            CompoundTag o = owners.getCompound(i);
            small(g, o.getString("name") + " (" + o.getString("holder") + ")", rx, sy, UiStyle.TEXT, rw);
            sy += 9;
        }
        sy += 3;
        Ui.section(g, font, "Hands", rx, sy, rw);
        sy += 12;
        ListTag staff = data.getList("staff", Tag.TAG_COMPOUND);
        if (staff.isEmpty()) small(g, "No hands of its own.", rx, sy, UiStyle.TEXT_FAINT, rw);
        for (int i = 0; i < staff.size() && sy < top + h - 30; i++) {
            CompoundTag s = staff.getCompound(i);
            small(g, s.getString("name") + ", " + s.getString("job") + ": for its share of the common stores", rx, sy, UiStyle.TEXT_MUTED, rw);
            sy += 9;
        }
    }

    private void summary(GuiGraphics g, int x, int y, int inner, int mx, int my) {
        int half = inner / 2 - 4;
        if (data.getBoolean("noCoin") && data.getBoolean("full")) {
            noCoinSummary(g, x, y, half, inner);
            return;
        }
        // The figures, three columns: today, the week, all time.
        String[] rowsWords = { "Takings", "Cost of goods", "Gross margin", "Wages", "Rent", "Running costs", "Taxes", "Losses", "Interest", "Net profit",
            "Owners drew" };
        String[] keys = { "revenue", "cogs", "gross", "wages", "rent", "other", "taxes", "losses", "interest", "net", "drawings" };
        CompoundTag[] per = { data.getCompound("today"), data.getCompound("week"), data.getCompound("all") };
        String[] perName = { "Today", "Week", "All time" };
        boolean full = data.getBoolean("full");
        for (int c = 0; c < 3; c++) if (full || c == 1) small(g, perName[c], x + 72 + c * 48, y, UiStyle.TEXT_FAINT, 46);
        int ry = y + 9;
        for (int i = 0; i < keys.length; i++) {
            boolean bold = keys[i].equals("net") || keys[i].equals("gross");
            small(g, rowsWords[i], x, ry, bold ? UiStyle.TEXT : UiStyle.TEXT_MUTED, 70);
            for (int c = 0; c < 3; c++) {
                if (!full && c != 1) continue;
                long v = per[c].getLong(keys[i]);
                int col = keys[i].equals("net") ? (v >= 0 ? UiStyle.SUCCESS : UiStyle.DANGER) : UiStyle.TEXT;
                small(g, p(v), x + 72 + c * 48, ry, col, 46);
            }
            ry += 9;
        }
        ry += 4;
        if (full) {
            small(g, (data.getBoolean("townAccount") ? "Takings to the town's treasury (the town's account): no till of its own"
                : "Till " + p(data.getLong("till"))) + (data.getLong("account") < 0 ? " · owes the stores " + p(-data.getLong("account")) + " (credit "
                + p(data.getLong("credit")) + ")" : "") + (data.getLong("loan") > 0 ? " · owes the " + data.getString("lender") + " " + p(data.getLong("loan")) : ""),
                x, ry, UiStyle.TEXT, half + 20);
            ry += 9;
            small(g, "Stock " + data.getLong("stockUnits") + " at cost " + p(data.getLong("stockCost")) + " · rent " + p(data.getLong("rent")) + " a day · markup "
                + Math.round(data.getDouble("markup") * 100) + "% · worth " + p(data.getLong("worth")), x, ry, UiStyle.TEXT_MUTED, half + 20);
            ry += 9;
            CompoundTag room = data.getCompound("room");                       // [biggrow] its premises in a line: the Premises tab has the rest
            if (room.getBoolean("has")) {
                String works = room.contains("project") ? " · " + room.getCompound("project").getString("what") + " going up"
                    + (room.getCompound("project").contains("percent") ? " (" + room.getCompound("project").getInt("percent") + "%)" : "") : "";
                small(g, room.getString("words") + works, x, ry, UiStyle.TEXT_MUTED, half + 20);
                ry += 9;
                small(g, room.getString("peak"), x, ry, room.contains("verdict") ? UiStyle.DANGER : UiStyle.TEXT_FAINT, half + 20);
                ry += 9;
            }
            // [biz7] its first verdict, a pointer to the rest
            ListTag v = data.getCompound("earn").getList("v", Tag.TAG_STRING);
            if (!v.isEmpty()) {
                ry += 2;
                for (FormattedCharSequence line : font.split(Component.literal(v.getString(0)), (int) ((half + 20) / 0.75F))) {
                    if (ry > top + h - 34) break;
                    smallSeq(g, line, x, ry, UiStyle.TEXT);
                    ry += 8;
                }
                if (ry <= top + h - 34) small(g, "Why, ware by ware: the How it earns tab.", x, ry, UiStyle.TEXT_FAINT, half + 20);
                ry += 9;
            }
            if (data.getBoolean("public") && !data.getString("census").isEmpty()) {
                for (FormattedCharSequence line : font.split(Component.literal("The town's coin: " + data.getString("census")), (int) ((half + 20) / 0.75F))) {
                    if (ry > top + h - 24) break;
                    smallSeq(g, line, x, ry, UiStyle.TEXT_FAINT);
                    ry += 8;
                }
            }
        } else {
            CompoundTag row = data.getCompound("earnRow");
            if (!row.getString("line").isEmpty()) small(g, "This week: " + row.getString("line"), x, ry, UiStyle.TEXT_MUTED, half + 20);
        }
        // The owners and the staff, on the right.
        int rx = x + half + 26, rw = inner - half - 26;
        Ui.section(g, font, "Owners", rx, y, rw);
        int sy = y + 12;
        ListTag owners = data.getList("owners", Tag.TAG_COMPOUND);
        for (int i = 0; i < owners.size(); i++) {
            CompoundTag o = owners.getCompound(i);
            small(g, o.getString("name") + " (" + o.getString("holder") + ") " + String.format(Locale.ROOT, "%.1f%%", o.getInt("parts") / 100.0), rx, sy,
                UiStyle.TEXT, rw);
            sy += 9;
        }
        sy += 3;
        Ui.section(g, font, "Staff and pay", rx, sy, rw);
        sy += 12;
        ListTag staff = data.getList("staff", Tag.TAG_COMPOUND);
        if (staff.isEmpty()) small(g, "No hands of its own.", rx, sy, UiStyle.TEXT_FAINT, rw);
        for (int i = 0; i < staff.size() && sy < top + h - 60; i++) {
            CompoundTag s = staff.getCompound(i);
            small(g, s.getString("name") + ", " + s.getString("job") + ": " + s.getInt("wage") + "c a day"
                + (full ? ", paid " + p(s.getLong("paidWeek")) + " this week" : "") + (s.getBoolean("short") ? " (short time)" : ""), rx, sy, UiStyle.TEXT_MUTED, rw);
            sy += 9;
        }
        // The chart: fourteen days, takings and the day's net.
        if (full) chart(g, rx, top + h - 56, rw, 40, mx, my);
        // The owner's buttons.
        int by = top + h - 20;                                             // [ui29] off the edge, each button as wide as its words
        if (data.getBoolean("mine") && data.getLong("due") >= 100) {
            String l = "Take drawings " + p(data.getLong("due"));
            button(g, l, x, by, font.width(l) + 12, mx, my, () -> command("village business draw " + quoted(data.getString("id"))));
        } else if (!data.getBoolean("public") && !data.getBoolean("mine")) {
            String l = "Make an offer";                                    // [wpb] by offer, answered by its owners: never one click
            int bw = font.width(l) + 12;
            button(g, l, x, by, bw, mx, my, () -> offer(data.getString("id"), 10000));
            button(g, "Offer for a share", x + bw + 4, by, font.width("Offer for a share") + 12, mx, my, () -> offer(data.getString("id"), 1000));
        }
    }

    private void chart(GuiGraphics g, int x, int y, int w, int hgt, int mx, int my) {
        ListTag days = data.getList("chart", Tag.TAG_COMPOUND);
        if (days.isEmpty()) return;
        small(g, "Last 14 days: takings, and the day's net", x, y - 9, UiStyle.TEXT_FAINT, w);
        long most = 1;
        for (int i = 0; i < days.size(); i++) {
            most = Math.max(most, days.getCompound(i).getLong("rev"));
            most = Math.max(most, Math.abs(days.getCompound(i).getLong("net")));
        }
        UiStyle.well(g, x, y, w, hgt);
        int mid = y + hgt * 2 / 3;
        g.fill(x + 1, mid, x + w - 1, mid + 1, UiStyle.EDGE_SOFT);
        int bw = Math.max(2, (w - 4) / days.size());
        for (int i = 0; i < days.size(); i++) {
            CompoundTag d = days.getCompound(i);
            int bx = x + 2 + i * bw;
            int rh = (int) ((mid - y - 2) * d.getLong("rev") / most);
            if (rh > 0) g.fill(bx, mid - rh, bx + bw / 2, mid, UiStyle.INFO_FILL);
            long net = d.getLong("net");
            int nh = (int) ((net >= 0 ? (mid - y - 2) : (y + hgt - mid - 2)) * Math.abs(net) / most);
            if (net >= 0 && nh > 0) g.fill(bx + bw / 2, mid - nh, bx + bw - 1, mid, UiStyle.SUCCESS_FILL);
            if (net < 0 && nh > 0) g.fill(bx + bw / 2, mid + 1, bx + bw - 1, mid + 1 + nh, UiStyle.DANGER_FILL);
            if (mx >= bx && mx < bx + bw && my >= y && my < y + hgt) {
                setTooltipForNextRenderPass(Component.literal("Day " + d.getLong("day") + ": took " + p(d.getLong("rev")) + ", net " + p(net)));
            }
        }
    }

    // ------------------------------------------------------------------ [biggrow] its premises

    /** Its premises: what it has and how full it gets, why it would grow, the next size up with its price, the works. */
    private int room(GuiGraphics g, int x, int y, int inner, int mx, int my) {
        CompoundTag r = data.getCompound("room");
        if (!r.getBoolean("has")) {
            return text(g, r.getString("words").isEmpty() ? "No premises to speak of." : r.getString("words"), x, y, inner, UiStyle.TEXT_MUTED);
        }
        int hgt = lines(r.getString("words"), inner - 12) * 8 + lines(r.getString("holds"), inner - 12) * 8 + 12;
        if (seen(y, hgt)) UiStyle.card(g, x, y, inner, hgt, r.getString("tier").equals("small") ? UiStyle.INFO_FILL : UiStyle.SUCCESS_FILL);
        int cy = text(g, r.getString("words"), x + 7, y + 5, inner - 12, UiStyle.TEXT);
        text(g, r.getString("holds"), x + 7, cy, inner - 12, UiStyle.TEXT_MUTED);
        y += hgt + 6;
        y = section(g, "At its busiest", x, y, inner);
        y = text(g, r.getString("peak"), x, y, inner, UiStyle.TEXT_MUTED);
        y = text(g, r.getString("fortnight"), x, y, inner, UiStyle.TEXT_MUTED);
        if (r.contains("verdict")) y = text(g, capitalFirst(r.getString("verdict")) + ".", x, y, inner, UiStyle.DANGER);
        y = text(g, r.getString("costs"), x, y, inner, UiStyle.TEXT_FAINT) + 4;
        if (r.contains("project")) {
            CompoundTag pj = r.getCompound("project");
            y = section(g, "The works: " + pj.getString("what"), x, y, inner);
            if (pj.contains("percent")) {
                if (seen(y, 8)) {
                    UiStyle.well(g, x, y, inner, 7);
                    g.fill(x + 1, y + 1, x + 1 + (inner - 2) * Math.min(100, pj.getInt("percent")) / 100, y + 6, UiStyle.SUCCESS_FILL);
                }
                y += 10;
            }
            ListTag pl = pj.getList("lines", Tag.TAG_STRING);
            for (int i = 0; i < pl.size(); i++) y = text(g, pl.getString(i), x, y, inner, UiStyle.TEXT_MUTED);
            if (pj.contains("waiting")) y = text(g, "Waiting: " + pj.getString("waiting"), x, y, inner, UiStyle.WARNING);
            if (r.getBoolean("act")) {
                y += 3;
                if (seen(y, 14)) button(g, "Call it off", x, y, font.width("Call it off") + 12, mx, my, () -> command("village business grow " + quoted(data.getString("id")) + " cancel"));
                y += 18;
            }
        } else if (r.contains("next")) {
            CompoundTag nx = r.getCompound("next");
            y = section(g, "Expand premises" + (nx.contains("title") ? ": " + nx.getString("title") : " (" + nx.getString("tier") + ")"), x, y, inner);
            if (nx.contains("whyNot")) {
                y = text(g, "Not now: " + nx.getString("whyNot") + ".", x, y, inner, UiStyle.TEXT_MUTED);
            } else {
                y = text(g, nx.getString("size") + ". Holds " + nx.getString("holds") + ".", x, y, inner, UiStyle.TEXT);
                y = text(g, "Where: " + nx.getString("where") + ".", x, y, inner, UiStyle.TEXT_MUTED);
                y = text(g, capitalFirst(nx.getString("how")) + ".", x, y, inner, UiStyle.TEXT_MUTED);
                if (!nx.getString("money").isEmpty()) y = text(g, nx.getString("money") + ".", x, y, inner, UiStyle.TEXT);
                if (!nx.getString("time").isEmpty()) y = text(g, "Build time: " + nx.getString("time") + ".", x, y, inner, UiStyle.TEXT_MUTED);
                ListTag mats = nx.getList("materials", Tag.TAG_STRING);
                if (!mats.isEmpty()) {
                    List<String> m = new ArrayList<>();
                    for (int i = 0; i < mats.size(); i++) m.add(mats.getString(i));
                    y = text(g, "Out of the stores: " + String.join(", ", m) + ", and the rest.", x, y, inner, UiStyle.TEXT_FAINT);
                }
                y = text(g, nx.getString("after") + ".", x, y, inner, UiStyle.TEXT_MUTED);
                if (!nx.getString("others").isEmpty()) y = text(g, nx.getString("others"), x, y, inner, UiStyle.TEXT_FAINT);
                if (r.getBoolean("act")) {
                    y += 3;
                    String l = "Expand premises (" + nx.getLong("outlay") + "c now, " + nx.getLong("cost") + "c all told)";
                    if (seen(y, 14)) button(g, l, x, y, font.width(l) + 12, mx, my, () -> command("village business grow " + quoted(data.getString("id")) + " confirm"));
                    y += 18;
                } else if (!r.getBoolean("player") && !r.getString("why").isEmpty()) {
                    y = text(g, "Its owners' view: " + r.getString("why") + ".", x, y, inner, UiStyle.TEXT_FAINT);
                }
            }
        } else if (!r.getString("why").isEmpty()) {
            y = section(g, "Room to grow", x, y, inner);
            y = text(g, "Its owners' view: " + r.getString("why") + ".", x, y, inner, UiStyle.TEXT_MUTED);
        }
        ListTag h = r.getList("history", Tag.TAG_STRING);
        if (!h.isEmpty()) {
            y = section(g, "Its premises over time", x, y + 2, inner);
            for (int i = h.size() - 1; i >= 0; i--) {
                String s = h.getString(i);
                int bar = s.indexOf('|');
                String line = bar > 0 ? "Day " + (parseLong(s.substring(0, bar)) + 1) + ": " + s.substring(bar + 1) : s;
                y = text(g, line, x, y, inner, UiStyle.TEXT_FAINT);
            }
        }
        return y;
    }

    private static long parseLong(String s) {
        try { return Long.parseLong(s.trim()); } catch (NumberFormatException e) { return 0; }
    }

    private static String capitalFirst(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ [biz7] how it earns

    /** What anybody may see of it: its wares and its week in a line. */
    private void earnsPublic(GuiGraphics g, int x, int y, int inner) {
        CompoundTag row = data.getCompound("earnRow");
        List<String> lines = new ArrayList<>();
        if (!row.getString("wares").isEmpty()) lines.add("It sells mostly " + row.getString("wares").toLowerCase(Locale.ROOT) + ".");
        if (!row.getString("line").isEmpty()) lines.add("This week: " + row.getString("line") + ".");
        CompoundTag wk = data.getCompound("week");
        lines.add("Took " + p(wk.getLong("revenue")) + " this week, net " + p(wk.getLong("net")) + (row.getInt("margin") >= 0 ? ", keeping " + row.getInt("margin")
            + "% of each sale after its stock." : "."));
        lines.add("");
        lines.add("How it earns, ware by ware, and its costs are for the owners, the town's citizens and its friends.");
        para(g, lines, x, y, inner);
    }

    private int earns(GuiGraphics g, int x, int y, int inner, int mx, int my) {
        CompoundTag e = data.getCompound("earn");
        if (e.isEmpty()) return text(g, "Nothing reckoned yet.", x, y, inner, UiStyle.TEXT_MUTED);
        if (e.contains("note")) {
            int hgt = lines(e.getString("note"), inner - 12) * 8 + 10;
            if (seen(y, hgt)) UiStyle.card(g, x, y, inner, hgt, UiStyle.INFO_FILL);
            return text(g, e.getString("note"), x + 7, y + 5, inner - 12, UiStyle.TEXT) + 6;
        }
        long[] wk = e.getLongArray("wk");
        long rev = wk.length > 0 ? wk[0] : 0, gross = wk.length > 1 ? wk[0] - wk[1] : 0, net = wk.length > 8 ? wk[8] : 0;
        // the verdicts, in a card
        ListTag v = e.getList("v", Tag.TAG_STRING);
        int vh = 8;
        for (int i = 0; i < v.size(); i++) vh += lines("• " + v.getString(i), inner - 14) * 8 + 2;
        if (seen(y, vh)) UiStyle.card(g, x, y, inner, vh, net > 0 ? UiStyle.SUCCESS_FILL : net < 0 ? UiStyle.DANGER_FILL : UiStyle.WARNING_FILL);
        int cy = y + 4;
        for (int i = 0; i < v.size(); i++) cy = text(g, "• " + v.getString(i), x + 8, cy, inner - 14, i == 0 ? UiStyle.TEXT : UiStyle.TEXT_MUTED) + 2;
        y += vh + 6;
        // the week in one line
        if (wk.length >= 13) {
            y = text(g, "This week (" + wk[12] + (wk[12] == 1 ? " day" : " days") + "): took " + p(rev) + ", stock " + p(wk[1]) + ", margin " + p(gross) + ", wages "
                + p(wk[2]) + ", rent " + p(wk[3]) + ", running " + p(wk[4]) + ", taxes " + p(wk[5]) + (wk[6] != 0 ? ", losses " + p(wk[6]) : "")
                + (wk[7] != 0 ? ", interest " + p(wk[7]) : "") + ": net " + p(net) + ".", x, y, inner, UiStyle.TEXT_FAINT) + 6;
        }
        // where the money comes from: by ware and by who paid, side by side when there is room
        boolean wide = inner >= 340;
        int colW = wide ? inner / 2 - 6 : inner;
        y = section(g, "Where the money comes from", x, y, inner);
        int y0 = y;
        int ya = splitBlock(g, "By ware", e.getList("top", Tag.TAG_COMPOUND), "rev", rev, gross, WARE_FILL, false, x, y, colW, mx, my);
        int yb = splitBlock(g, "By who paid", e.getList("from", Tag.TAG_COMPOUND), "v", rev, 0, PAYER_FILL, true, wide ? x + colW + 12 : x, wide ? y0 : ya + 4, colW, mx, my);
        y = Math.max(ya, yb) + 6;
        // when
        CompoundTag when = e.getCompound("when");
        y = section(g, "When it sells", x, y, inner);
        y = whenBlock(g, when, x, y, inner, mx, my) + 4;
        // why
        y = section(g, "Why", x, y, inner);
        y0 = y;
        ya = driverBlock(g, "What's helping", e.getList("help", Tag.TAG_COMPOUND), true, x, y, colW);
        yb = driverBlock(g, "What's hurting", e.getList("hurt", Tag.TAG_COMPOUND), false, wide ? x + colW + 12 : x, wide ? y0 : ya + 4, colW);
        y = Math.max(ya, yb) + 4;
        ListTag ctx = e.getList("ctx", Tag.TAG_STRING);
        for (int i = 0; i < ctx.size(); i++) y = text(g, "· " + ctx.getString(i), x, y, inner, UiStyle.TEXT_MUTED) + 1;
        y += 5;
        // trend and outlook
        y = section(g, "Trend", x, y, inner);
        y = trendChart(g, e.getList("chart", Tag.TAG_COMPOUND), x, y, inner, 44, mx, my) + 4;
        ListTag ow = e.getCompound("out").getList("words", Tag.TAG_STRING);
        for (int i = 0; i < ow.size(); i++) y = text(g, ow.getString(i), x, y, inner, UiStyle.TEXT_MUTED) + 1;
        y += 5;
        // break-even
        y = section(g, "Break-even", x, y, inner);
        y = breakEvenBar(g, e.getCompound("be"), x, y, inner, mx, my) + 3;
        y = text(g, e.getCompound("be").getString("words"), x, y, inner, UiStyle.TEXT_MUTED) + 6;
        // what it sells, the short of it
        y = section(g, "What it sells", x, y, inner);
        ListTag wares = e.getList("wares", Tag.TAG_COMPOUND);
        int[] c = { 0, inner * 34 / 100, inner * 46 / 100, inner * 62 / 100, inner * 76 / 100, inner * 88 / 100 };
        String[] hd = { "Ware", "Sold", "Price", "vs going", "Margin", "Left" };
        if (seen(y, 9)) for (int i = 0; i < hd.length; i++) small(g, hd[i], x + c[i], y, UiStyle.TEXT_FAINT, 60);
        y += 10;
        for (int i = 0; i < Math.min(8, wares.size()); i++) {
            CompoundTag r = wares.getCompound(i);
            if (seen(y, 9)) {
                double avg = r.getDouble("avg"), going = r.getDouble("going");
                String flag = r.getString("flag");
                small(g, r.getString("n") + (flag.isEmpty() ? "" : "  (" + flagWords(flag) + ")"), x + c[0], y, flagInk(flag), c[1] - c[0] - 3);
                small(g, Long.toString(r.getLong("u")), x + c[1], y, UiStyle.TEXT, c[2] - c[1] - 3);
                small(g, avg > 0 ? cc(avg) : "–", x + c[2], y, UiStyle.TEXT, c[3] - c[2] - 3);
                small(g, avg > 0 && going > 0 ? signedPct(avg / going - 1) : "–", x + c[3], y, avg >= going ? UiStyle.SUCCESS : UiStyle.WARNING, c[4] - c[3] - 3);
                long m = r.getLong("rev") - r.getLong("cogs");
                small(g, r.getLong("rev") > 0 ? Math.round(m * 100.0 / r.getLong("rev")) + "%" : "–", x + c[4], y, m >= 0 ? UiStyle.SUCCESS : UiStyle.DANGER, c[5] - c[4] - 3);
                double dl = r.getDouble("dl");
                small(g, r.getLong("left") + (dl >= 0 ? String.format(Locale.ROOT, " (%.0fd)", dl) : ""), x + c[5], y, UiStyle.TEXT_MUTED, inner - c[5]);
            }
            y += 9;
        }
        if (wares.size() > 8) y = text(g, "And " + (wares.size() - 8) + " more on the Wares tab.", x, y, inner, UiStyle.TEXT_FAINT);
        else y = text(g, "Ware by ware, with who buys each and its rivals: the Wares tab.", x, y + 2, inner, UiStyle.TEXT_FAINT);
        return y;
    }

    /** A split of the takings (by ware, or by who paid): a bar in shares, and a legend with each one's amount and share. */
    private int splitBlock(GuiGraphics g, String head, ListTag rows, String key, long total, long gross, int[] fills, boolean byKind, int x, int y, int bw, int mx, int my) {
        if (seen(y, 9)) small(g, head, x, y, UiStyle.TEXT, bw);
        y += 10;
        if (rows.isEmpty() || total <= 0) return text(g, "Nothing taken this week.", x, y, bw, UiStyle.TEXT_FAINT);
        if (seen(y, 6)) {
            g.fill(x, y, x + bw, y + 6, UiStyle.EDGE_SOFT);
            int bx = x;
            long run = 0;
            for (int i = 0; i < rows.size(); i++) {
                long v = Math.max(0, rows.getCompound(i).getLong(key));
                run += v;
                int to = x + (int) Math.round(bw * Math.min(1.0, run / (double) total));
                int fill = byKind ? fills[Math.min(fills.length - 1, rows.getCompound(i).getInt("k"))] : fills[Math.min(fills.length - 1, i)];
                if (to > bx) g.fill(bx, y, to, y + 6, fill);
                bx = to;
            }
        }
        y += 9;
        for (int i = 0; i < rows.size(); i++) {
            CompoundTag r = rows.getCompound(i);
            if (seen(y, 9)) {
                int fill = byKind ? fills[Math.min(fills.length - 1, r.getInt("k"))] : fills[Math.min(fills.length - 1, i)];
                g.fill(x, y + 1, x + 5, y + 6, fill);
                long v = r.getLong(key);
                String share = Math.round(v * 100.0 / total) + "%";
                if (!byKind && gross > 0) share += " · " + Math.round(r.getLong("gross") * 100.0 / gross) + "% of margin";
                int sw = (int) (font.width(share) * 0.75F) + 2, vw = (int) (font.width(p(v)) * 0.75F) + 6;
                small(g, r.getString("n"), x + 8, y, UiStyle.TEXT_MUTED, bw - 8 - sw - vw);
                small(g, p(v), x + bw - sw - vw + 2, y, UiStyle.TEXT, vw);
                small(g, share, x + bw - sw, y, UiStyle.TEXT_FAINT, sw);
                if (!byKind && over(mx, my, x, y - 1, bw, 9)) {
                    tooltip(List.of(Component.literal(r.getString("n") + ": took " + p(v) + (r.getLong("u") > 0 ? " for " + r.getLong("u") + " sold" : "")
                        + ", margin " + p(r.getLong("gross")))));
                }
            }
            y += 9;
        }
        return y;
    }

    /** Its days of the week (takings an open day, four weeks) and its sales by the clock, as small bars; the words under. */
    private int whenBlock(GuiGraphics g, CompoundTag when, int x, int y, int inner, int mx, int my) {
        long[] dow = when.getLongArray("dow");
        int[] hours = when.getIntArray("hours");
        ListTag names = when.getList("names", Tag.TAG_STRING);
        boolean any = false;
        for (long d : dow) any |= d > 0;
        int hgt = 26;
        if (any) {
            int dw = Math.min(140, inner / 2 - 6);
            if (seen(y, hgt + 10)) {
                small(g, "Takings by day of the week", x, y, UiStyle.TEXT_FAINT, dw);
                long most = 1;
                for (long d : dow) most = Math.max(most, d);
                int bw = dw / 7;
                for (int i = 0; i < 7 && i < dow.length; i++) {
                    int bh = (int) Math.round((hgt - 10) * dow[i] / (double) most);
                    int bx = x + i * bw;
                    g.fill(bx + 1, y + 9 + (hgt - 10) - bh, bx + bw - 2, y + 9 + (hgt - 10), UiStyle.INFO_FILL);
                    String dn = i < names.size() ? names.getString(i) : "";
                    small(g, dn.isEmpty() ? "" : dn.substring(0, 1), bx + bw / 2 - 2, y + hgt, UiStyle.TEXT_FAINT, 8);
                    if (over(mx, my, bx, y + 9, bw, hgt)) tooltip(List.of(Component.literal((i < names.size() ? names.getString(i) : "") + ": " + p(dow[i]) + " on an average day")));
                }
                // its sales by the clock, six in the morning to midnight
                int hx = x + dw + 14, hw = inner - dw - 14;
                small(g, "Sales by the hour, 6:00 to 24:00", hx, y, UiStyle.TEXT_FAINT, hw);
                int[] day = new int[18];
                for (int i = 0; i < 18 && hours.length >= 24; i++) day[i] = hours[6 + i];
                UiStyle.miniBars(g, hx, y + 9, hw, hgt - 10, day, 18, UiStyle.SUCCESS_FILL);
                small(g, "6", hx, y + hgt, UiStyle.TEXT_FAINT, 10);
                small(g, "12", hx + hw / 3, y + hgt, UiStyle.TEXT_FAINT, 12);
                small(g, "18", hx + hw * 2 / 3, y + hgt, UiStyle.TEXT_FAINT, 12);
                if (over(mx, my, hx, y + 9, hw, hgt - 10)) {
                    int i = Math.max(0, Math.min(17, (mx - hx) * 18 / Math.max(1, hw)));
                    tooltip(List.of(Component.literal((6 + i) + ":00 to " + (7 + i) + ":00: " + day[i] + " sales over four weeks")));
                }
            }
            y += hgt + 10;
        }
        ListTag words = when.getList("words", Tag.TAG_STRING);
        for (int i = 0; i < words.size(); i++) y = text(g, words.getString(i), x, y, inner, UiStyle.TEXT_MUTED) + 1;
        if (!any && words.isEmpty()) y = text(g, "Too little trade yet to say when it sells.", x, y, inner, UiStyle.TEXT_FAINT);
        return y;
    }

    /** What's helping or hurting: each with its amount a week, the biggest first. */
    private int driverBlock(GuiGraphics g, String head, ListTag rows, boolean good, int x, int y, int bw) {
        if (seen(y, 9)) small(g, head, x, y, good ? UiStyle.SUCCESS : UiStyle.DANGER, bw);
        y += 10;
        if (rows.isEmpty()) return text(g, good ? "Nothing much this week." : "Nothing to speak of.", x, y, bw, UiStyle.TEXT_FAINT);
        for (int i = 0; i < rows.size(); i++) {
            CompoundTag r = rows.getCompound(i);
            long v = r.getLong("v");
            String amount = v == 0 ? "" : (v > 0 ? "+" : "−") + p(Math.abs(v));
            int aw = 46;
            if (seen(y, 9) && !amount.isEmpty()) small(g, amount, x, y, good ? UiStyle.SUCCESS : UiStyle.DANGER, aw - 2);
            y = text(g, r.getString("n"), x + aw, y, bw - aw, UiStyle.TEXT_MUTED) + 1;
        }
        return y;
    }

    /** Fourteen days: takings and costs as paired bars, the day's profit as a line across them. */
    private int trendChart(GuiGraphics g, ListTag days, int x, int y, int bw, int hgt, int mx, int my) {
        if (days.isEmpty()) return y;
        if (seen(y, hgt + 18)) {
            long most = 1, low = 0;
            for (int i = 0; i < days.size(); i++) {
                CompoundTag d = days.getCompound(i);
                most = Math.max(most, Math.max(d.getLong("rev"), d.getLong("cost")));
                low = Math.min(low, d.getLong("net"));
            }
            long span = most - low;
            UiStyle.well(g, x, y, bw, hgt);
            int base = y + 2 + (int) ((hgt - 4) * most / (double) Math.max(1, span));
            g.fill(x + 1, base, x + bw - 1, base + 1, UiStyle.EDGE_SOFT);
            int cw = Math.max(3, (bw - 4) / days.size());
            int prevX = -1, prevY = -1;
            for (int i = 0; i < days.size(); i++) {
                CompoundTag d = days.getCompound(i);
                int bx = x + 2 + i * cw;
                int rh = (int) ((hgt - 4) * d.getLong("rev") / (double) span), ch = (int) ((hgt - 4) * d.getLong("cost") / (double) span);
                if (rh > 0) g.fill(bx, base - rh, bx + cw / 2, base, UiStyle.INFO_FILL);
                if (ch > 0) g.fill(bx + cw / 2, base - ch, bx + cw - 1, base, 0xFFB98A7A);
                int ny = base - (int) ((hgt - 4) * d.getLong("net") / (double) span);
                int nx = bx + cw / 2;
                if (prevX >= 0) line(g, prevX, prevY, nx, ny, d.getLong("net") >= 0 ? UiStyle.SUCCESS : UiStyle.DANGER);
                g.fill(nx - 1, ny - 1, nx + 1, ny + 1, d.getLong("net") >= 0 ? UiStyle.SUCCESS : UiStyle.DANGER);
                prevX = nx;
                prevY = ny;
                if (over(mx, my, bx, y, cw, hgt)) {
                    tooltip(List.of(Component.literal("Day " + d.getLong("d") + ": took " + p(d.getLong("rev")) + ", costs " + p(d.getLong("cost")) + ", profit " + p(d.getLong("net")))));
                }
            }
            int ly = y + hgt + 2;
            g.fill(x, ly + 2, x + 5, ly + 6, UiStyle.INFO_FILL);
            small(g, "takings", x + 7, ly, UiStyle.TEXT_FAINT, 40);
            g.fill(x + 44, ly + 2, x + 49, ly + 6, 0xFFB98A7A);
            small(g, "costs", x + 51, ly, UiStyle.TEXT_FAINT, 40);
            g.fill(x + 80, ly + 3, x + 86, ly + 4, UiStyle.SUCCESS);
            small(g, "profit, day by day", x + 88, ly, UiStyle.TEXT_FAINT, 80);
        }
        return y + hgt + 11;
    }

    /** A 1px line between two points, as steps. */
    private static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int colour) {
        int n = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int i = 0; i <= n; i++) {
            int px = x0 + (n == 0 ? 0 : (x1 - x0) * i / n), py = y0 + (n == 0 ? 0 : (y1 - y0) * i / n);
            g.fill(px, py, px + 1, py + 1, colour);
        }
    }

    /** Its takings against break-even: a bar to what it took, a mark where it breaks even. */
    private int breakEvenBar(GuiGraphics g, CompoundTag be, int x, int y, int bw, int mx, int my) {
        long need = be.getLong("need"), rev = be.getLong("rev");
        if (need <= 0 || rev <= 0) return y;
        if (seen(y, 16)) {
            double most = Math.max(need, rev) * 1.15;
            UiStyle.bar(g, x, y + 2, bw, 6, (float) (rev / most), rev >= need ? UiStyle.SUCCESS_FILL : UiStyle.WARNING_FILL);
            int at = x + (int) Math.round(bw * need / most);
            g.fill(at - 1, y, at + 1, y + 10, UiStyle.EDGE);
            String l = "break-even " + p(need);
            int lw = (int) (font.width(l) * 0.75F);
            small(g, l, Math.min(x + bw - lw, Math.max(x, at - lw / 2)), y + 11, UiStyle.TEXT_FAINT, lw + 2);
            if (over(mx, my, x, y, bw, 10)) tooltip(List.of(Component.literal("Took " + p(rev) + "; break-even " + p(need) + "; margin of safety "
                + Math.round(be.getDouble("safety") * 100) + "%")));
        }
        return y + 20;
    }

    private static String flagWords(String f) {
        return switch (f) {
            case "best" -> "best earner";
            case "worst" -> "thinnest margin";
            case "out" -> "runs out";
            case "stopped" -> "stopped selling";
            case "dropped" -> "no longer ordered";
            case "makings" -> "its makings";
            default -> f;
        };
    }

    private static int flagInk(String f) {
        return switch (f) {
            case "best" -> UiStyle.SUCCESS;
            case "out", "worst" -> UiStyle.WARNING;
            case "stopped", "dropped", "makings" -> UiStyle.TEXT_FAINT;
            default -> UiStyle.TEXT;
        };
    }

    // ------------------------------------------------------------------ [biz7] the wares, ware by ware

    private static final String[] WARE_SORTS = { "Takings", "Profit", "Margin", "Units" };

    private int wares(GuiGraphics g, int x, int y, int inner, int mx, int my) {
        CompoundTag e = data.getCompound("earn");
        ListTag tag = e.getList("wares", Tag.TAG_COMPOUND);
        // sort chips
        if (seen(y, 12)) small(g, "Sort by", x, y + 3, UiStyle.TEXT_FAINT, 40);
        int sx = x + 32;
        for (int i = 0; i < WARE_SORTS.length; i++) {
            int bw = font.width(WARE_SORTS[i]) + 8;
            if (seen(y, 12)) {
                boolean ov = over(mx, my, sx, y, bw, 12);
                UiStyle.tile(g, sx, y, bw, 12, UiStyle.State.of(true, wareSort == i, ov));
                g.drawString(font, WARE_SORTS[i], sx + 4, y + 2, UiStyle.TEXT, false);
                int k = i;
                if (y >= viewTop) zone(sx, y, bw, 12, () -> wareSort = k);
            }
            sx += bw + 3;
        }
        y += 16;
        if (tag.isEmpty()) {
            if (e.contains("note")) return text(g, e.getString("note"), x, y, inner, UiStyle.TEXT_MUTED);
            return waresOld(g, x, y, inner, mx, my);
        }
        // [lifefix] Its makings (what it makes its wares of, held, not for sale) listed apart under their own heading, not among
        // the wares as a ware that never sells (the café's wheat: none sold, 185 left).
        List<CompoundTag> rows = new ArrayList<>(), makings = new ArrayList<>();
        for (int i = 0; i < tag.size(); i++) (tag.getCompound(i).getString("flag").equals("makings") ? makings : rows).add(tag.getCompound(i));
        Comparator<CompoundTag> by = switch (wareSort) {
            case 1 -> Comparator.comparingLong(r -> r.getLong("rev") - r.getLong("cogs"));
            case 2 -> Comparator.comparingDouble(r -> r.getLong("rev") > 0 ? (r.getLong("rev") - r.getLong("cogs")) / (double) r.getLong("rev") : -9);
            case 3 -> Comparator.comparingLong(r -> r.getLong("u"));
            default -> Comparator.comparingLong(r -> r.getLong("rev"));
        };
        rows.sort(by.reversed());
        boolean wide = inner >= 380;
        String[] heads = wide ? new String[]{ "Ware", "Sold", "/day", "Price", "Going", "Cost", "Margin", "M%", "Left", "Days", "Missed", "7 days" }
            : new String[]{ "Ware", "Sold", "Price", "Margin", "M%", "Left", "7 days" };
        // [lifefix] Every heading kept inside its own column ("Missed" ran into "7 days"): the last columns a little wider.
        int[] cols = wide ? new int[]{ 0, 21, 28, 35, 43, 51, 59, 67, 73, 79, 85, 95 } : new int[]{ 0, 34, 44, 57, 70, 78, 88 };
        for (int i = 0; i < cols.length; i++) cols[i] = cols[i] * inner / 108;
        if (seen(y, 9)) for (int i = 0; i < heads.length; i++) small(g, heads[i], x + cols[i], y, UiStyle.TEXT_FAINT, (i + 1 < cols.length ? cols[i + 1] : inner) - cols[i] - 2);
        y += 10;
        ListTag items = data.getList("items", Tag.TAG_COMPOUND);
        for (CompoundTag r : rows) {
            String k = r.getString("k");
            boolean open = k.equals(openWare);
            if (seen(y, 10)) {
                boolean ov = over(mx, my, x, y - 1, inner, 10);
                if (ov || open) g.fill(x - 2, y - 1, x + inner, y + 8, open ? UiStyle.TILE_SELECTED : UiStyle.TILE_HOVER);
                double avg = r.getDouble("avg"), cost = r.getDouble("cost"), going = r.getDouble("going");
                long m = r.getLong("rev") - r.getLong("cogs");
                String flag = r.getString("flag");
                String[] cells = wide ? new String[]{ (open ? "▾ " : "▸ ") + r.getString("n"), Long.toString(r.getLong("u")),
                    String.format(Locale.ROOT, "%.1f", r.getDouble("pd")), avg > 0 ? cc(avg) : "–", going > 0 ? cc(going) : "–", cost > 0 ? cc(cost) : "–",
                    p(m), r.getLong("rev") > 0 ? Math.round(m * 100.0 / r.getLong("rev")) + "%" : "–", Long.toString(r.getLong("left")),
                    r.getDouble("dl") >= 0 ? String.format(Locale.ROOT, "%.1f", r.getDouble("dl")) : "–", r.getLong("miss") > 0 ? Long.toString(r.getLong("miss")) : "" }
                    : new String[]{ (open ? "▾ " : "▸ ") + r.getString("n"), Long.toString(r.getLong("u")), avg > 0 ? cc(avg) : "–", p(m),
                    r.getLong("rev") > 0 ? Math.round(m * 100.0 / r.getLong("rev")) + "%" : "–", Long.toString(r.getLong("left")) };
                for (int i = 0; i < cells.length; i++) {
                    int ink = i == 0 ? flagInk(flag) : (wide && (i == 6 || i == 7)) || (!wide && (i == 3 || i == 4)) ? (m >= 0 ? UiStyle.SUCCESS : UiStyle.DANGER)
                        : wide && i == 10 ? UiStyle.WARNING : UiStyle.TEXT_MUTED;
                    small(g, cells[i], x + cols[i], y, ink, cols[i + 1] - cols[i] - 2);
                }
                int[] u7 = r.getIntArray("u7");
                int sx0 = x + cols[cols.length - 1];
                UiStyle.miniBars(g, sx0, y, inner - cols[cols.length - 1] - 2, 7, u7, 7, UiStyle.INFO_FILL);
                if (ov) tooltip(List.of(Component.literal(r.getString("n") + ": click for who buys it, its price day by day, its rivals and how it's made")));
                if (y >= viewTop && y + 9 <= viewBottom) zone(x, y - 1, inner, 10, () -> openWare = open ? "" : k);
            }
            y += 10;
            if (open) y = wareDetail(g, r, item(items, k), x + 8, y + 1, inner - 10) + 4;
        }
        if (e.getInt("waresMore") > 0) y = text(g, "And " + e.getInt("waresMore") + " more wares with less trade.", x, y + 2, inner, UiStyle.TEXT_FAINT);
        if (!makings.isEmpty()) {
            y = section(g, "Its makings", x, y + 6, inner);
            for (CompoundTag r : makings) {
                y = text(g, r.getString("n") + ": " + r.getLong("left") + " held at " + cc(r.getDouble("cost")) + " a piece" + (r.getLong("used") > 0 ? ", " + r.getLong("used")
                    + " used this week" : "") + (r.getLong("in") > 0 ? ", " + r.getLong("in") + " came in" : "") + ".", x, y, inner, UiStyle.TEXT_MUTED);
            }
            y = text(g, "What it makes its wares of: held for its making, not for sale.", x, y + 2, inner, UiStyle.TEXT_FAINT);
        }
        y = text(g, "Price is what it took a piece this week; going is the town's going price today; margin what it kept over what the piece cost it. "
            + "The bars are units sold a day, the last seven days.", x, y + 4, inner, UiStyle.TEXT_FAINT);
        return y;
    }

    private static CompoundTag item(ListTag items, String key) {
        for (int i = 0; i < items.size(); i++) if (items.getCompound(i).getString("key").equals(key)) return items.getCompound(i);
        return new CompoundTag();
    }

    /** One ware opened: who buys it, its price and units day by day, its margin then and now, its stock, its rivals, how it's made. */
    private int wareDetail(GuiGraphics g, CompoundTag r, CompoundTag it, int x, int y, int bw) {
        List<String> lines = new ArrayList<>();
        long rev = r.getLong("rev");
        // who buys it
        long[] by = r.getLongArray("by");
        String[] who = { "village folk", "players", "visitors and traders", "businesses and contracts", "the town", "not recorded" };
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < by.length && i < who.length; i++) if (by[i] > 0 && rev > 0) parts.add(who[i] + " " + Math.round(by[i] * 100.0 / rev) + "%");
        if (!parts.isEmpty()) lines.add("Who buys it: " + String.join(", ", parts) + ".");
        // its price and units day by day
        int[] p7 = r.getIntArray("p7"), u7 = r.getIntArray("u7");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < p7.length; i++) sb.append(i == 0 ? "" : " · ").append(u7[i] > 0 ? u7[i] + " at " + cc(p7[i] / 100.0) : "none");
        if (p7.length > 0) lines.add("The last seven days: " + sb + ".");
        // margin then and now
        int pm = r.getInt("pm");
        if (rev > 0) {
            long m = Math.round((rev - r.getLong("cogs")) * 100.0 / rev);
            lines.add("Margin " + m + "% this week" + (pm > -999 ? ", " + pm + "% last week" + (m > pm ? " (better)" : m < pm ? " (worse)" : "") : "") + "; "
                + cc(r.getDouble("avg") - r.getDouble("cost")) + " kept on each.");
        }
        // stock and sell-through
        double dl = r.getDouble("dl");
        lines.add("Sold " + Math.round(r.getDouble("st") * 100) + "% of what it had; " + r.getLong("left") + " left" + (dl >= 0 ? String.format(Locale.ROOT, ", %.1f days at this week's rate", dl) : "")
            + (r.getLong("in") > 0 ? "; " + r.getLong("in") + " came in" : "") + (r.getLong("made") > 0 ? ", " + r.getLong("made") + " made" : "")
            + (r.getLong("used") > 0 ? ", " + r.getLong("used") + " used in its making" : "") + ".");
        if (r.getLong("miss") > 0) lines.add(r.getLong("miss") + " asked for it when it had none: about " + p(r.getLong("lost")) + " of takings missed.");
        // the town's price, and why
        if (r.contains("going")) {
            int tr = r.getInt("tr");
            lines.add("Going price " + cc(r.getDouble("going")) + (tr > 0 ? ", rising" : tr < 0 ? ", falling" : "") + (r.getString("why").isEmpty() ? "" : " (" + r.getString("why") + ")")
                + "; the town's counter " + cc(r.getDouble("town")) + "; it asks " + cc(r.getDouble("asks")) + " today.");
        }
        ListTag rivals = r.getList("rivals", Tag.TAG_COMPOUND);
        if (!rivals.isEmpty()) {
            List<String> rv = new ArrayList<>();
            for (int i = 0; i < Math.min(4, rivals.size()); i++) {
                CompoundTag o = rivals.getCompound(i);
                rv.add(o.getString("n") + " " + cc(o.getDouble("p")) + (o.getInt("walk") >= 0 ? " (" + o.getInt("walk") + " blocks from the square)" : ""));
            }
            lines.add("Also sold by: " + String.join("; ", rv) + ".");
        } else if (r.contains("going")) lines.add("Nobody else in town has it on the shelf.");
        // how it's made
        if (it.contains("card")) lines.add("Last batch: " + it.getString("card"));
        if (it.contains("standard")) lines.add("Standard cost: " + it.getString("standard"));
        if (it.contains("full")) lines.add("Full cost here, with its share of wages, rent and running: " + cc(it.getDouble("full")) + ".");
        if (it.getBoolean("dropped")) lines.add("No longer ordered: it lost money.");
        int hgt = 4;
        for (String l : lines) hgt += lines(l, bw - 8) * 8 + 1;
        if (seen(y, hgt)) UiStyle.card(g, x - 4, y, bw + 2, hgt, UiStyle.INFO_FILL);
        int cy = y + 3;
        for (String l : lines) cy = text(g, l, x + 2, cy, bw - 8, UiStyle.TEXT_MUTED) + 1;
        return y + hgt;
    }

    /** The wares as the books had them before the page was reckoned (an older server). */
    private int waresOld(GuiGraphics g, int x, int y, int inner, int mx, int my) {
        ListTag items = data.getList("items", Tag.TAG_COMPOUND);
        for (int i = 0; i < items.size(); i++) {
            CompoundTag r = items.getCompound(i);
            y = text(g, r.getString("name") + ": sold " + r.getLong("units") + " for " + p(r.getLong("revenue")) + ", cost " + p(r.getLong("cogs")), x, y, inner, UiStyle.TEXT_MUTED);
        }
        return items.isEmpty() ? text(g, "Nothing sold or held yet.", x, y, inner, UiStyle.TEXT_MUTED) : y;
    }

    // ------------------------------------------------------------------ [biz7] the costs

    private int costs(GuiGraphics g, int x, int y, int inner, int mx, int my) {
        CompoundTag wk = data.getCompound("week"), all = data.getCompound("all"), e = data.getCompound("earn");
        y = text(g, "This week: takings " + p(wk.getLong("revenue")) + " from " + wk.getLong("units") + " sales; its stock cost " + p(wk.getLong("cogs"))
            + ", leaving a gross margin of " + p(wk.getLong("gross")) + ". Out of that: wages " + p(wk.getLong("wages")) + ", rent " + p(wk.getLong("rent"))
            + ", running costs " + p(wk.getLong("other")) + ", taxes and fees " + p(wk.getLong("taxes")) + ", losses " + p(wk.getLong("losses")) + ", interest "
            + p(wk.getLong("interest")) + ". Net " + p(wk.getLong("net")) + "; the owners drew " + p(wk.getLong("drawings")) + "; stock bought " + p(wk.getLong("bought")) + ".",
            x, y, inner, UiStyle.TEXT_MUTED) + 6;
        // the hands
        y = section(g, "The hands", x, y, inner);
        ListTag hands = e.getList("hands", Tag.TAG_COMPOUND);
        boolean wide = inner >= 360;
        if (hands.isEmpty()) y = text(g, "No hands paid this week.", x, y, inner, UiStyle.TEXT_FAINT);
        else {
            String[] hd = wide ? new String[]{ "Who", "Wage", "Paid", "Days", "Hours", "Work", "Takings", "Pieces" } : new String[]{ "Who", "Paid", "Days", "Work", "Takings" };
            int[] c = wide ? new int[]{ 0, 34, 44, 56, 63, 71, 79, 92 } : new int[]{ 0, 40, 58, 70, 82 };
            for (int i = 0; i < c.length; i++) c[i] = c[i] * inner / 100;
            if (seen(y, 9)) for (int i = 0; i < hd.length; i++) small(g, hd[i], x + c[i], y, UiStyle.TEXT_FAINT, 40);
            y += 10;
            for (int i = 0; i < hands.size(); i++) {
                CompoundTag r = hands.getCompound(i);
                if (seen(y, 9)) {
                    String name = r.getString("n") + (r.getString("job").isEmpty() ? "" : " (" + r.getString("job") + (r.getInt("skill") > 0 ? " " + r.getInt("skill") : "") + ")");
                    String[] cells = wide ? new String[]{ name, r.getInt("wage") + "c/day", p(r.getLong("pay")), Long.toString(r.getLong("days")), Long.toString(r.getLong("hrs")),
                        Math.round(r.getDouble("share") * 100) + "%", p(r.getLong("take")), Long.toString(r.getLong("out")) }
                        : new String[]{ name, p(r.getLong("pay")), Long.toString(r.getLong("days")), Math.round(r.getDouble("share") * 100) + "%", p(r.getLong("take")) };
                    for (int k = 0; k < cells.length; k++) small(g, cells[k], x + c[k], y, k == 0 ? UiStyle.TEXT : UiStyle.TEXT_MUTED, (k + 1 < c.length ? c[k + 1] : inner) - c[k] - 2);
                    if (over(mx, my, x, y - 1, inner, 9)) {
                        long pay = r.getLong("pay"), take = r.getLong("take");
                        tooltip(List.of(Component.literal(name + ": " + r.getLong("days") + " days paid this week, " + r.getLong("hrs") + " hours at its open hours"),
                            Component.literal("Its share of the work by days worked: " + Math.round(r.getDouble("share") * 100) + "%, so about " + p(take) + " of takings and "
                                + r.getLong("out") + " pieces sold or made"),
                            Component.literal(pay > 0 ? String.format(Locale.ROOT, "%.1f coins of takings for every coin of its pay", take / (double) pay) : "Not paid this week")));
                    }
                }
                y += 9;
                String note = (r.getLong("hired") >= 0 ? "taken on day " + (r.getLong("hired") + 1) : "") + (r.getBoolean("short") ? (r.getLong("hired") >= 0 ? ", " : "") + "on short time (half pay)" : "")
                    + (!r.getBoolean("now") ? "gone, paid this week" : "");
                // [lifefix] Its pay against today's wage over the days: a day's pay goes with that day's work, its level and the
                // leader's rate (and its hours on a rota, overtime at time and a half), so a week's pay is not today's rate times
                // seven (a head cook at 4c a day was paid 34c in seven days and the line read like an error).
                long days = r.getLong("days"), pay = r.getLong("pay"), base = r.getInt("wage") * 100L * days;
                if (days > 0 && r.getBoolean("now") && Math.abs(pay - base) >= 100) {
                    note += (note.isEmpty() ? "" : "; ") + String.format(Locale.ROOT, "%.2fc a day on average against today's %dc (%s)", pay / 100.0 / days, r.getInt("wage"),
                        pay > base ? "days of more work, a higher level or the leader's rate, overtime on a rota" : "days of less work, short time or fewer hours on a rota");
                }
                if (!note.isEmpty()) y = text(g, "   " + note, x, y, inner, UiStyle.TEXT_FAINT);
            }
            y = text(g, "Work and takings are shared by the days each was paid for: the books don't say who sold what.", x, y + 2, inner, UiStyle.TEXT_FAINT);
        }
        y += 6;
        // what it bought, from whom
        y = section(g, "Bought from, this week", x, y, inner);
        ListTag sup = e.getList("sup", Tag.TAG_COMPOUND);
        if (sup.isEmpty()) y = text(g, "Nothing bought in this week.", x, y, inner, UiStyle.TEXT_FAINT);
        for (int i = 0; i < sup.size(); i++) {
            CompoundTag r = sup.getCompound(i);
            y = text(g, cap(r.getString("n")) + ": " + p(r.getLong("total")) + " for " + r.getLong("qty") + " (" + r.getString("items") + ")", x, y, inner, UiStyle.TEXT_MUTED) + 1;
        }
        ListTag inp = e.getList("inp", Tag.TAG_COMPOUND);
        if (!inp.isEmpty()) {
            y += 3;
            if (seen(y, 9)) small(g, "Its inputs a piece, against last week", x, y, UiStyle.TEXT, inner);
            y += 10;
            for (int i = 0; i < inp.size(); i++) {
                CompoundTag r = inp.getCompound(i);
                if (seen(y, 9)) {
                    small(g, r.getString("n"), x, y, UiStyle.TEXT_MUTED, inner / 3);
                    small(g, cc(r.getDouble("now")), x + inner / 3, y, UiStyle.TEXT, inner / 6);
                    int pc = r.getInt("pct");
                    small(g, r.getDouble("was") > 0 ? "was " + cc(r.getDouble("was")) + "  " + (pc > 0 ? "+" : "") + pc + "%" : "new this week", x + inner / 2, y,
                        pc > 0 ? UiStyle.DANGER : pc < 0 ? UiStyle.SUCCESS : UiStyle.TEXT_FAINT, inner / 2);
                }
                y += 9;
            }
        }
        y += 6;
        // rent, taxes and fees, each with what it is for
        y = section(g, "Rent, taxes and fees, this week", x, y, inner);
        ListTag fees = e.getList("fees", Tag.TAG_COMPOUND);
        if (fees.isEmpty()) y = text(g, "None this week.", x, y, inner, UiStyle.TEXT_FAINT);
        for (int i = 0; i < fees.size(); i++) {
            CompoundTag r = fees.getCompound(i);
            int aw = 46;
            if (seen(y, 9)) small(g, p(r.getLong("v")), x, y, UiStyle.TEXT, aw - 2);
            String what = cap(r.getString("n")) + " (" + r.getString("h").toLowerCase(Locale.ROOT) + ")" + (r.getString("w").isEmpty() ? "" : ": " + r.getString("w"));
            y = text(g, what, x + aw, y, inner - aw, UiStyle.TEXT_MUTED) + 1;
        }
        y += 6;
        y = text(g, "Since it opened: took " + p(all.getLong("revenue")) + ", net " + p(all.getLong("net")) + ", drawn " + p(all.getLong("drawings")) + ", wages paid "
            + p(all.getLong("wages")) + ", rent " + p(all.getLong("rent")) + ", taxes " + p(all.getLong("taxes")) + ".", x, y, inner, UiStyle.TEXT_FAINT);
        return y;
    }

    // ------------------------------------------------------------------ stock and notes

    private void stock(GuiGraphics g, int x, int y, int inner, int mx, int my) {
        int half = inner / 2 - 4;
        Ui.section(g, font, "Stock on hand, at cost", x, y, half);
        int sy = y + 12;
        ListTag items = data.getList("items", Tag.TAG_COMPOUND);
        for (int i = 0; i < items.size() && sy < top + h - 30; i++) {
            CompoundTag r = items.getCompound(i);
            if (r.getLong("onHand") <= 0) continue;
            small(g, r.getLong("onHand") + " " + r.getString("name") + ": " + p(r.getLong("stockCost")) + " (" + String.format(Locale.ROOT, "%.2fc", r.getDouble("each"))
                + " each)", x, sy, UiStyle.TEXT, half);
            sy += 9;
        }
        int rx = x + half + 8, rw = inner - half - 8;
        boolean store = data.getString("id").equals("storehouse");
        Ui.section(g, font, store ? "Bought in (the producers, at their wages)" : "Bought: from whom, at what", rx, y, rw);
        int oy = y + 12;
        ListTag orders = data.getList("orders", Tag.TAG_COMPOUND);
        for (int i = scroll; i < orders.size() && oy < top + h - 30; i++) {
            CompoundTag o = orders.getCompound(i);
            small(g, "Day " + o.getLong("day") + ": " + o.getLong("qty") + " " + o.getString("item") + " from " + o.getString("from") + " at "
                + String.format(Locale.ROOT, "%.2fc", o.getDouble("unit")) + " = " + p(o.getLong("total")) + (o.getLong("discount") > 0 ? " (" + p(o.getLong("discount"))
                + " off)" : ""), rx, oy, UiStyle.TEXT_MUTED, rw);
            oy += 9;
        }
        if (orders.isEmpty()) small(g, "Nothing bought yet.", rx, oy, UiStyle.TEXT_FAINT, rw);
        if (store) {
            ListTag to = data.getList("soldTo", Tag.TAG_COMPOUND);
            oy += 4;
            Ui.section(g, font, "Sold to the businesses this week", rx, oy, rw);
            oy += 12;
            for (int i = 0; i < to.size() && oy < top + h - 14; i++) {
                CompoundTag r = to.getCompound(i);
                small(g, r.getString("to") + ": " + r.getLong("qty") + " for " + p(r.getLong("total")), rx, oy, UiStyle.TEXT_MUTED, rw);
                oy += 9;
            }
        }
        if (item != null) {
            small(g, "Order from the stores:", x, top + h - 19, UiStyle.TEXT, 70);
            button(g, "Order", left + PAD + 208, top + h - 22, 40, mx, my, () -> {
                String it = item.getValue().trim().toLowerCase(Locale.ROOT).replace(' ', '_');
                String n = qty.getValue().trim();
                if (!it.isEmpty() && !n.isEmpty()) command("village business order " + quoted(data.getString("id")) + " " + it + " " + n);
            });
            small(g, "3% off 64+, 6% off 256+, 10% off 1024+", left + PAD + 252, top + h - 19, UiStyle.TEXT_FAINT, Math.max(40, inner - 250));
        }
    }

    private void notes(GuiGraphics g, int x, int y, int inner) {
        List<String> lines = new ArrayList<>();
        ListTag notes = data.getList("notes", Tag.TAG_STRING);
        for (int i = 0; i < notes.size(); i++) lines.add(notes.getString(i));
        if (lines.isEmpty()) lines.add("Nothing to note yet: its prices, owners and hard times are written here as they happen.");
        para(g, lines, x, y, inner);
    }

    // ------------------------------------------------------------------ bits

    private void para(GuiGraphics g, List<String> lines, int x, int y, int inner) {
        int skip = scroll;
        for (String s : lines) {
            for (FormattedCharSequence line : font.split(Component.literal(s), (int) (inner / 0.75F))) {
                if (skip-- > 0) continue;
                if (y > top + h - 12) return;
                smallSeq(g, line, x, y, UiStyle.TEXT_MUTED);
                y += 8;
            }
            if (s.isEmpty()) y += 2;
        }
    }

    /** [biz7] Words wrapped to a width at the small size, drawn where they are in view; returns the y under them. */
    private int text(GuiGraphics g, String s, int x, int y, int bw, int colour) {
        for (FormattedCharSequence line : TextCache.splitPlain(font, s, Math.max(20, (int) (bw / 0.75F)))) {   // wrapped once, not every frame
            if (seen(y, 8)) smallSeq(g, line, x, y, colour);
            y += 8;
        }
        return y;
    }

    /** [biz7] How many lines these words wrap to at a width. */
    private int lines(String s, int bw) {
        return Math.max(1, TextCache.splitPlain(font, s, Math.max(20, (int) (bw / 0.75F))).size());
    }

    /** [biz7] A section heading in the scrolling page; returns the y under it. */
    private int section(GuiGraphics g, String label, int x, int y, int bw) {
        if (seen(y, 10)) Ui.section(g, font, label, x, y, bw);
        return y + 12;
    }

    /** [biz7] A sortable heading at the small size. */
    private void sortHead(GuiGraphics g, String label, int x, int y, int bw, boolean sorted, boolean down, boolean hover) {
        String shown = label + (sorted ? (down ? " ▼" : " ▲") : "");
        small(g, shown, x, y, sorted ? UiStyle.ACCENT : UiStyle.TEXT_FAINT, bw - 2);
        if (hover) g.fill(x, y + 7, x + Math.min(bw - 2, (int) (font.width(shown) * 0.75F)), y + 8, sorted ? UiStyle.ACCENT : UiStyle.TEXT_FAINT);
    }

    private void tooltip(List<Component> tip) {
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (Component c : tip) lines.addAll(font.split(c, Math.max(120, Math.min(280, width / 2))));
        setTooltipForNextRenderPass(lines);
    }

    private void button(GuiGraphics g, String label, int x, int y, int bw, int mx, int my, Runnable act) {
        boolean over = mx >= x && mx < x + bw && my >= y && my < y + 14;
        UiStyle.button(g, font, label, x, y, bw, 14, UiStyle.State.of(true, false, over));
        zone(x, y, bw, 14, act);
    }

    private void zone(int x, int y, int zw, int zh, Runnable act) {
        boxes.add(new int[]{ x, y, x + zw, y + zh });
        acts.add(act);
    }

    /** [ui29] A business's id as one quoted argument (a producer's has a colon in it). */
    static String quoted(String id) {
        return "\"" + id.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    /** [wpb] The offer page for this business, the whole or a share. */
    private void offer(String id, int parts) {
        net.minecraft.nbt.CompoundTag a = new net.minecraft.nbt.CompoundTag();
        a.putString("firm", id);
        a.putInt("parts", parts);
        com.jrpetty.mcassistant.net.LifeNetwork.act("offer", "open", a);
        UiStyle.click();
    }

    private void command(String c) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) com.jrpetty.mcassistant.net.LifeNetwork.command(c);   // [player15] not as chat: a server may ban commands
        UiStyle.click();
    }

    private void small(GuiGraphics g, String s, int x, int y, int colour, int max) {
        String cut = s;
        while (cut.length() > 1 && font.width(cut) * 0.75F > max) cut = cut.substring(0, cut.length() - 1);
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75F, 0.75F, 1F);
        g.drawString(font, cut.length() < s.length() ? cut + "…" : s, 0, 0, colour, false);
        g.pose().popPose();
    }

    private void smallSeq(GuiGraphics g, FormattedCharSequence s, int x, int y, int colour) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75F, 0.75F, 1F);
        g.drawString(font, s, 0, 0, colour, false);
        g.pose().popPose();
    }

    private static String p(long pence) {
        return String.format(Locale.ROOT, "%,.2fc", pence / 100.0);
    }

    private static String cc(double coins) {
        return String.format(Locale.ROOT, "%,.2fc", coins);
    }

    private static String signedPct(double f) {
        long n = Math.round(f * 100);
        return (n > 0 ? "+" : n < 0 ? "−" : "") + Math.abs(n) + "%";
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        for (int i = boxes.size() - 1; i >= 0; i--) {
            int[] b = boxes.get(i);
            if (mx >= b[0] && mx < b[2] && my >= b[1] && my < b[3]) {
                acts.get(i).run();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (pixelTab()) px.wheel(dy, 14);                                   // [biz7] by the pixel
        else scroll = Math.max(0, scroll - (int) Math.signum(dy));
        return true;
    }
}
