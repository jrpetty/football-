package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.net.TreasuryNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * [policylab] The Policy Lab: the town's treasury on one screen (entity/TreasuryPage builds it on the server, every forecast
 * run there on a copy of the town). Tabs down the left:
 * <ul>
 * <li><b>Accounts</b>: the week's money in by source and out by line, and the weeks before, stacked; the treasury day by day.</li>
 * <li><b>Taxes</b>: what each tax brought each week, its rate, what slips away and who is behind; who pays it (each wealth
 *     band, each trade, the firms against the households); the income tax's bands drawn as a chart, with their sliders.</li>
 * <li><b>Builder</b>: three scenarios (A, B, C), any mix of levers by group, each lever's cost on paper as it moves.</li>
 * <li><b>Compare</b>: as now against the scenarios over 4, 12 or 52 weeks: a chart of any figure with its band, the table of
 *     every figure's end and its difference, the cost on paper and all told, and the drivers in plain words.</li>
 * <li><b>Sweep</b>: one lever over its range: the revenue curve with its peak and the approval-safe range, and eight more.</li>
 * <li><b>Heat map</b>: two levers at once: the revenue, the approval or the unrest in every cell.</li>
 * <li><b>Winners</b>: each band and each sort of folk, better or worse off under the scenario.</li>
 * <li><b>Works</b>: the great works appraised: cost, build time, upkeep, returns, payback, value and yield; cash, bonds or a loan.</li>
 * <li><b>Growth</b>: the folk against the beds, the posts against the hands, the larder; where the town will pinch.</li>
 * <li><b>Accuracy</b>: the treasurer's forecasts set beside what happened, and the bias it now corrects by.</li>
 * <li><b>Record</b>: every change made, its estimate then and what it has cost since.</li>
 * </ul>
 * The leader enacts a scenario (its cost on paper and all told shown first, from a forecast of exactly that scenario); a
 * treasurer sends it to the leader as advice. Nothing here is a command.
 */
public class TreasuryScreen extends Screen {

    static final String[] TABS = { "Accounts", "Taxes", "Builder", "Compare", "Sweep", "Heat map", "Winners", "Works", "Growth", "Accuracy", "Record" };
    static final String[] GROUPS = { "Taxes", "Labour", "Business", "Housing", "Social", "Security", "Trade", "Fiscal", "Services" };
    /** The figures a comparison may chart: the forecast's names and their labels. */
    static final String[] FIGS = { "treasury", "debt", "balance", "revenue", "spending", "taxes", "pop", "jobs", "unemp", "firms", "output", "cpi",
        "approval", "contentment", "unrest", "crime", "sick", "fires", "arrivals", "departures", "spend", "takehome", "shortage", "housing" };
    static final String[] FIG_NAMES = { "Treasury", "Debts", "Balance a week", "Revenue a week", "Spending a week", "Taxes a week", "Folk", "Posts",
        "Out of work %", "Firms", "Output (100 = now)", "Prices", "Approval", "Contentment", "Tax unrest", "Crimes a week", "Sick", "Fires a week",
        "Newcomers a week", "Leavers a week", "Shopping a week", "Take-home a week", "Bread short %", "Spare beds" };
    /** Is a rise in this figure good (1), bad (-1), or neither (0)? */
    static final int[] FIG_GOOD = { 1, -1, 1, 1, 0, 0, 1, 1, -1, 1, 1, -1, 1, 1, -1, -1, -1, -1, 1, -1, 1, 1, -1, 1 };
    static final int[] SERIES = { 0xFF3A3A3A, 0xFF3F8E2E, 0xFF2F6FA8, 0xFFB86A1E };
    static final String[] SWEPT = { "revenue", "pop", "unemp", "cpi", "spend", "approval", "unrest", "migration", "balance" };
    static final String[] SWEPT_NAMES = { "Tax revenue a week", "Growth (folk)", "Out of work %", "Prices", "Shopping a week", "Approval",
        "Tax unrest", "Net migration", "Balance a week" };
    static final int PAD = 8, HEAD = 30, SIDE = 64, FOOT = 26;

    private CompoundTag data;
    private String tab = "Accounts";
    private int left, top, w, h, scroll;
    private final List<int[]> boxes = new ArrayList<>();
    private final List<Runnable> acts = new ArrayList<>();
    private final List<Component> tip = new ArrayList<>();
    /** The sliders drawn this frame: {x, y, w, h, scenario-independent lever index}. */
    private final List<int[]> sliders = new ArrayList<>();
    private int dragging = -1;

    // ---- the drafts: three scenarios of moves, kept while the screen is open
    @SuppressWarnings("unchecked")
    private final Map<String, Integer>[] drafts = new Map[]{ new LinkedHashMap<>(), new LinkedHashMap<>(), new LinkedHashMap<>() };
    private int pick = 0, weeks = 12, figure = 0, group = 0, taxView = 0, heatShow = 0, project = 0, funding = 0, horizon = 52;
    private CompoundTag forecast, sweep, heat, appraisal;
    private String forecastKey = "", sweepLever = "income.flat", heatX = "tax.sales", heatY = "income.flat";
    private boolean waiting;

    public TreasuryScreen(CompoundTag data) {
        super(Component.literal("Treasury"));
        this.data = data;
        this.tab = tabNamed(data.getString("tab"));
        take(data);
    }

    /** The server's page: shown, or the open screen brought up to date (its drafts, tab and last results kept). */
    public static void show(CompoundTag data) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (mc.screen instanceof TreasuryScreen open) {
            open.data = data;
            open.waiting = false;
            open.take(data);
            return;
        }
        mc.setScreen(new TreasuryScreen(data));
    }

    private void take(CompoundTag d) {
        if (!d.contains("result")) return;
        CompoundTag r = d.getCompound("result");
        switch (r.getString("kind")) {
            case "forecast" -> { forecast = r; forecastKey = r.getString("key"); }
            case "sweep" -> sweep = r;
            case "heat" -> heat = r;
            case "appraisal" -> appraisal = r.getCompound("appraisal");
            default -> { }
        }
    }

    static String tabNamed(String s) {
        for (String t : TABS) if (t.equalsIgnoreCase(s)) return t;
        return "Accounts";
    }

    @Override
    protected void init() {
        w = ScreenFit.side(Math.max(470, Math.min(660, width * 3 / 4)), width, 6);
        h = ScreenFit.side(Math.max(290, Math.min(420, height * 3 / 4)), height, 6);
        left = (width - w) / 2;
        top = (height - h) / 2;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ================================================================== the frame

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        boxes.clear();
        acts.clear();
        tip.clear();
        sliders.clear();
        UiStyle.shadow(g, left, top, w, h);
        UiStyle.panel(g, left, top, w, h);
        UiStyle.headerBand(g, left, top, w, HEAD - 4);
        int x = left + PAD;
        int bx = left + w - PAD - 36;
        button(g, "Close", bx, top + 5, 36, mx, my, true, this::onClose);
        bx -= 52;
        button(g, "Advice", bx, top + 5, 50, mx, my, true, () -> send("advice", new CompoundTag()));
        String role = data.getString("role");
        UiStyle.title(g, font, UiStyle.clip(font, "The treasury of " + data.getString("town"), bx - x - 8), x, top + 4);
        String rec = data.getInt("record") < 0 ? "no forecasts checked yet" : "forecasts " + data.getInt("record") + "% right";
        String sub = "Treasury " + data.getInt("treasury") + "c · debts " + data.getInt("debt") + "c · treasurer: "
            + (data.getString("treasurer").isEmpty() ? "none" : data.getString("treasurer")) + " (" + rec + ") · you: " + role;
        CompoundTag era = data.getCompound("era");                         // [eras] the economy's stage first, and what it locks
        if (era.getBoolean("tracked")) {
            sub = era.getString("label") + " · " + sub;
            net.minecraft.nbt.ListTag locked = era.getList("locked", net.minecraft.nbt.Tag.TAG_STRING);
            if (mx >= x && mx < bx - 8 && my >= top + 14 && my < top + 24) {
                tip.add(Component.literal(era.getString("banner") + "."));
                if (!locked.isEmpty()) tip.add(Component.literal("Locked at this stage:"));
                for (int i = 0; i < locked.size(); i++) tip.add(Component.literal("  \u2022 " + locked.getString(i)));
                String payroll = data.getString("payroll");                // [econ7] the hands it pays by its budget, the rest on the commons
                if (!payroll.isEmpty()) tip.add(Component.literal("Wages: " + payroll + "."));
                String mint = data.getString("mint");                      // [econ7-mint] the town's mint
                if (!mint.isEmpty()) tip.add(Component.literal(mint));
            }
        }
        small(g, sub, x, top + 16, UiStyle.TEXT_MUTED, bx - x - 8);
        // the tabs, down the side
        int ty = top + HEAD + 2;
        for (String t : TABS) {
            boolean over = mx >= left + 4 && mx < left + SIDE && my >= ty && my < ty + 15;
            UiStyle.sideTab(g, left + 4, ty, SIDE - 4, 15, UiStyle.State.of(true, t.equals(tab), over));
            g.drawString(font, UiStyle.clip(font, t, SIDE - 10), left + 9, ty + 4, t.equals(tab) ? UiStyle.TEXT : UiStyle.TEXT_MUTED, false);
            zone(left + 4, ty, SIDE - 4, 15, () -> { tab = t; scroll = 0; UiStyle.click(); });
            ty += 17;
        }
        int bodyX = left + SIDE + 6, bodyY = top + HEAD + 2, bodyW = w - SIDE - 6 - PAD, bodyH = h - HEAD - FOOT - 4;
        switch (tab) {
            case "Taxes" -> taxes(g, bodyX, bodyY, bodyW, bodyH, mx, my);
            case "Builder" -> builder(g, bodyX, bodyY, bodyW, bodyH, mx, my);
            case "Compare" -> compare(g, bodyX, bodyY, bodyW, bodyH, mx, my);
            case "Sweep" -> sweepTab(g, bodyX, bodyY, bodyW, bodyH, mx, my);
            case "Heat map" -> heatTab(g, bodyX, bodyY, bodyW, bodyH, mx, my);
            case "Winners" -> winners(g, bodyX, bodyY, bodyW, bodyH, mx, my);
            case "Works" -> works(g, bodyX, bodyY, bodyW, bodyH, mx, my);
            case "Growth" -> growth(g, bodyX, bodyY, bodyW, bodyH, mx, my);
            case "Accuracy" -> accuracy(g, bodyX, bodyY, bodyW, bodyH, mx, my);
            case "Record" -> record(g, bodyX, bodyY, bodyW, bodyH, mx, my);
            default -> accounts(g, bodyX, bodyY, bodyW, bodyH, mx, my);
        }
        foot(g, mx, my);
        if (!tip.isEmpty()) g.renderComponentTooltip(font, splitTip(tip), mx, my);
    }

    /** The foot: what the last press did; the draft's scenario and its cost; Forecast, Enact or Advise. */
    private void foot(GuiGraphics g, int mx, int my) {
        int fy = top + h - FOOT;
        g.fill(left + 2, fy - 2, left + w - 2, fy - 1, UiStyle.EDGE_SOFT);
        int x = left + PAD;
        String said = data.getString("said");
        String kind = data.getString("saidKind");
        int rightRoom = 230;
        if (waiting) said = "The treasurer is working the sums...";
        else if (said.isEmpty()) {
            String adv = data.getString("playerAdvice").isEmpty() ? data.getString("advice") : data.getString("playerAdvice");
            said = adv.isEmpty() ? data.getString("lastMove") : "Advice: " + adv;
            kind = "note";
        }
        int ink = kind.equals("bad") ? UiStyle.DANGER : kind.equals("warn") ? UiStyle.WARNING : kind.equals("ok") ? UiStyle.SUCCESS : UiStyle.TEXT_MUTED;
        List<FormattedCharSequence> lines = font.split(Component.literal(said), w - PAD * 2 - rightRoom);
        for (int i = 0; i < Math.min(2, lines.size()); i++) g.drawString(font, lines.get(i), x, fy + 2 + i * 10, ink, false);
        if (lines.size() > 2 && mx >= x && mx < left + w - rightRoom && my >= fy && my < fy + FOOT) tip.add(Component.literal(said));
        // the draft and its buttons
        int bx = left + w - PAD;
        boolean leader = data.getBoolean("mayEnact"), run = data.getBoolean("mayRun");
        Map<String, Integer> d = drafts[pick];
        if (leader) {
            boolean current = isCurrent() && !d.isEmpty();
            bx -= 56;
            button(g, current ? "Enact " + (char) ('A' + pick) : "Enact", bx, fy + 2, 56, mx, my, current, () -> enact());
            if (!current && mx >= bx && mx < bx + 56 && my >= fy + 2 && my < fy + 16)
                tip.add(Component.literal(d.isEmpty() ? "Move a lever in the Builder or the Taxes tab first." : "Forecast this scenario first, so its cost is shown before it is decided."));
        } else if (run) {
            bx -= 56;
            button(g, "Advise", bx, fy + 2, 56, mx, my, !d.isEmpty(), () -> { CompoundTag a = new CompoundTag(); a.put("moves", movesTag(d)); send("advise", a); });
        }
        if (run) {
            bx -= 60;
            button(g, "Forecast", bx, fy + 2, 58, mx, my, !waiting, this::runForecast);
        }
        // the cost of the draft, from its forecast
        CompoundTag sc = scenarioResult(pick);
        String cost;
        if (d.isEmpty()) cost = "Scenario " + (char) ('A' + pick) + ": nothing moved";
        else if (sc == null || !isCurrent()) cost = "Scenario " + (char) ('A' + pick) + ": " + d.size() + " moved, not yet forecast";
        else cost = (char) ('A' + pick) + ": " + money(sc.getInt("paperWeek")) + " on paper, " + money((int) Math.round(sc.getDouble("toldWeek"))) + " all told"
            + (sc.getInt("once") != 0 ? ", " + Math.abs(sc.getInt("once")) + "c " + (sc.getInt("once") > 0 ? "now" : "raised") : "");
        small(g, cost, left + w - rightRoom, fy + 18, UiStyle.TEXT_MUTED, rightRoom - PAD);
    }

    private static String money(int week) {
        return week > 0 ? week + "c a week" : week < 0 ? "earns " + (-week) + "c a week" : "no cost";
    }

    // ================================================================== accounts

    private void accounts(GuiGraphics g, int x, int y, int bw, int bh, int mx, int my) {
        CompoundTag a = data.getCompound("accounts");
        CompoundTag in = a.getCompound("in"), out = a.getCompound("out");
        int colW = (bw - 10) / 2;
        UiStyle.heading(g, font, "This week: money in", x, y, colW);
        int ti = ledger(g, in, x, y + 12, colW, UiStyle.SUCCESS_FILL, mx, my);
        UiStyle.heading(g, font, "This week: money out", x + colW + 10, y, colW);
        int to = ledger(g, out, x + colW + 10, y + 12, colW, UiStyle.DANGER_FILL, mx, my);
        int rows = Math.max(in.getAllKeys().size(), out.getAllKeys().size());
        int ly = y + 14 + Math.min(rows, 9) * 11;
        String net = "In " + ti + "c, out " + to + "c: " + (ti >= to ? "a surplus of " + (ti - to) : "a deficit of " + (to - ti)) + "c this week.";
        g.drawString(font, net, x, ly, ti >= to ? UiStyle.SUCCESS : UiStyle.DANGER, false);
        ListTag war = a.getList("war", Tag.TAG_STRING);                       // [glue5] the war's purse, a line under the week
        if (!war.isEmpty()) {
            StringBuilder w = new StringBuilder();
            for (int i = 0; i < war.size(); i++) w.append(i == 0 ? "" : "  ").append(war.getString(i));
            ly += 11;
            small(g, w.toString(), x, ly, UiStyle.TEXT_MUTED, bw);
        }
        String mint = data.getString("mint");                                  // [econ7-mint] the press, the minter, the reserve, the estimate
        if (!mint.isEmpty()) {
            ly += 11;
            small(g, mint, x, ly, UiStyle.TEXT_MUTED, bw);
            if (mx >= x && mx < x + bw && my >= ly && my < ly + 10) tip.add(Component.literal(mint));
        }
        // the weeks, stacked: in above the line, out below
        ListTag weeks = a.getList("weeks", Tag.TAG_COMPOUND);
        int cy = ly + 14, ch = Math.max(40, (y + bh - cy) / 2 - 8);
        UiStyle.heading(g, font, "The weeks: in above the line, out below", x, cy, bw);
        weeksChart(g, weeks, x, cy + 12, bw, ch, mx, my);
        // the treasury day by day
        ListTag days = a.getList("days", Tag.TAG_COMPOUND);
        int dy = cy + ch + 18;
        UiStyle.heading(g, font, "The treasury and the taxes, day by day", x, dy, bw);
        double[] tr = new double[days.size()], tx = new double[days.size()];
        String[] xl = new String[days.size()];
        for (int i = 0; i < days.size(); i++) {
            CompoundTag e = days.getCompound(i);
            tr[i] = e.getInt("treasury");
            tx[i] = e.getInt("taxes");
            xl[i] = "Day " + (e.getLong("d") + 1);
        }
        int dh = y + bh - dy - 14;
        if (days.size() < 2) UiStyle.empty(g, font, "No days kept yet", "The treasurer writes a line each morning.", x, dy + 12, bw, dh);
        else lines(g, x, dy + 12, bw, dh, List.of(tr, tx), null, null, new int[]{ SERIES[0], SERIES[1] }, new String[]{ "Treasury", "Taxes" }, xl, mx, my);
    }

    /** A column of name and coins, the biggest first, each with its bar. Returns the total. */
    private int ledger(GuiGraphics g, CompoundTag t, int x, int y, int w, int fill, int mx, int my) {
        List<String> keys = new ArrayList<>(t.getAllKeys());
        keys.sort((p, q) -> Integer.compare(t.getInt(q), t.getInt(p)));
        int total = 0, top = 1;
        for (String k : keys) { total += t.getInt(k); top = Math.max(top, Math.abs(t.getInt(k))); }
        int i = 0;
        for (String k : keys) {
            if (i >= 9) break;
            int v = t.getInt(k), ry = y + i * 11;
            String num = v + "c";
            g.drawString(font, UiStyle.clip(font, k, w * 55 / 100), x, ry, UiStyle.TEXT, false);
            int barX = x + w * 57 / 100, barW = w * 43 / 100 - font.width(num) - 4;
            g.fill(barX, ry + 2, barX + Math.max(1, barW * Math.abs(v) / top), ry + 7, fill);
            g.drawString(font, num, x + w - font.width(num), ry, UiStyle.TEXT_MUTED, false);
            if (mx >= x && mx < x + w && my >= ry && my < ry + 10) tip.add(Component.literal(k + ": " + v + " coins this week"));
            i++;
        }
        if (keys.isEmpty()) small(g, "Nothing booked this week.", x, y, UiStyle.TEXT_FAINT, w);
        return total;
    }

    private void weeksChart(GuiGraphics g, ListTag weeks, int x, int y, int w, int h, int mx, int my) {
        UiStyle.well(g, x, y, w, h);
        if (weeks.isEmpty()) {
            UiStyle.empty(g, font, "No weeks kept yet", "The treasurer closes the books each tax day.", x, y, w, h);
            return;
        }
        int maxIn = 1, maxOut = 1;
        for (int i = 0; i < weeks.size(); i++) {
            CompoundTag e = weeks.getCompound(i);
            maxIn = Math.max(maxIn, sum(e.getCompound("in")));
            maxOut = Math.max(maxOut, sum(e.getCompound("out")));
        }
        int mid = y + 2 + (h - 4) * maxIn / (maxIn + maxOut);
        g.fill(x + 1, mid, x + w - 1, mid + 1, UiStyle.EDGE_SOFT);
        int n = weeks.size(), colW = Math.max(3, (w - 4) / Math.max(1, n));
        int[] palette = { 0xFF4E9A3A, 0xFF2F6FA8, 0xFFB07A3A, 0xFF9C4A7A, 0xFF6A9A3A, 0xFF4A82C8, 0xFFC2452F, 0xFF8A8A8A, 0xFFD39B2A, 0xFF3A7A7A };
        for (int i = 0; i < n; i++) {
            CompoundTag e = weeks.getCompound(i);
            int cx = x + 2 + i * colW;
            int up = mid;
            int c = 0;
            StringBuilder s = new StringBuilder("Week to day " + (e.getLong("d") + 1) + "\n");
            for (String k : sortedKeys(e.getCompound("in"))) {
                int v = e.getCompound("in").getInt(k);
                int hh = (mid - y - 2) * v / maxIn;
                g.fill(cx, up - hh, cx + colW - 1, up, palette[c++ % palette.length]);
                up -= hh;
                s.append("in: ").append(k).append(' ').append(v).append("c\n");
            }
            int down = mid + 1;
            for (String k : sortedKeys(e.getCompound("out"))) {
                int v = e.getCompound("out").getInt(k);
                int hh = (y + h - 2 - mid) * v / maxOut;
                g.fill(cx, down, cx + colW - 1, down + hh, Ui.lighten(palette[c++ % palette.length], 0.25F));
                down += hh;
                s.append("out: ").append(k).append(' ').append(v).append("c\n");
            }
            if (mx >= cx && mx < cx + colW && my >= y && my < y + h) {
                g.fill(cx, y + 1, cx + colW - 1, y + h - 1, 0x22FFFFFF);
                for (String line : s.toString().split("\n")) tip.add(Component.literal(line));
                tip.add(Component.literal("treasury " + e.getInt("treasury") + "c, debts " + e.getInt("debt") + "c, " + e.getInt("pop") + " folk"));
            }
        }
    }

    private static int sum(CompoundTag t) {
        int s = 0;
        for (String k : t.getAllKeys()) s += Math.max(0, t.getInt(k));
        return s;
    }

    private static List<String> sortedKeys(CompoundTag t) {
        List<String> k = new ArrayList<>(t.getAllKeys());
        k.sort(String::compareTo);
        return k;
    }

    // ================================================================== taxes

    private void taxes(GuiGraphics g, int x, int y, int bw, int bh, int mx, int my) {
        String[] views = { "Collected", "Who pays", "Brackets" };
        int cx = x;
        for (int i = 0; i < views.length; i++) {
            int tw = font.width(views[i]) + 12, k = i;
            chip(g, views[i], cx, y, tw, taxView == i, mx, my, () -> { taxView = k; scroll = 0; });
            cx += tw + 3;
        }
        CompoundTag t = data.getCompound("taxes");
        String state = "Burden " + t.getInt("burden") + "% of a wage · unrest " + t.getInt("unrest") + " (" + t.getString("unrestWord") + ")"
            + (t.getInt("arrearsFolk") > 0 ? " · " + t.getInt("arrearsFolk") + " in arrears, " + t.getInt("arrearsCoins") + "c" : " · nobody behind");
        small(g, state, cx + 6, y + 3, UiStyle.TEXT_MUTED, x + bw - cx - 6);
        int by = y + 18;
        switch (taxView) {
            case 1 -> whoPays(g, t, x, by, bw, y + bh - by, mx, my);
            case 2 -> brackets(g, t, x, by, bw, y + bh - by, mx, my);
            default -> collected(g, t, x, by, bw, y + bh - by, mx, my);
        }
    }

    private void collected(GuiGraphics g, CompoundTag t, int x, int y, int bw, int bh, int mx, int my) {
        ListTag list = t.getList("list", Tag.TAG_COMPOUND);
        g.drawString(font, "Tax", x, y, UiStyle.TEXT_FAINT, false);
        g.drawString(font, "Rate", x + 92, y, UiStyle.TEXT_FAINT, false);
        g.drawString(font, "Six weeks", x + bw - 170, y, UiStyle.TEXT_FAINT, false);
        Ui.right(g, font, "This week", x + bw - 46, y, UiStyle.TEXT_FAINT);
        Ui.right(g, font, "Slips", x + bw, y, UiStyle.TEXT_FAINT);
        int ry = y + 12, total = 0;
        for (int i = 0; i < list.size(); i++) {
            CompoundTag e = list.getCompound(i);
            ListTag wk = e.getList("weekly", Tag.TAG_INT);
            int[] vals = new int[wk.size()];
            for (int k = 0; k < vals.length; k++) vals[k] = wk.getInt(k);
            int now = vals.length == 0 ? 0 : vals[vals.length - 1];
            total += now;
            if (i % 2 == 0) g.fill(x - 2, ry - 2, x + bw, ry + 13, 0x14000000);
            g.drawString(font, UiStyle.clip(font, e.getString("name"), 88), x, ry + 1, UiStyle.TEXT, false);
            g.drawString(font, UiStyle.clip(font, e.getString("rate"), bw - 92 - 178), x + 92, ry + 1, UiStyle.TEXT_MUTED, false);
            UiStyle.miniBars(g, x + bw - 170, ry, 70, 11, vals, vals.length, UiStyle.SUCCESS_FILL);
            Ui.right(g, font, now + "c", x + bw - 46, ry + 1, UiStyle.TEXT);
            int ev = e.getInt("evasion");
            Ui.right(g, font, ev + "%", x + bw, ry + 1, ev >= 10 ? UiStyle.DANGER : ev > 0 ? UiStyle.WARNING : UiStyle.TEXT_FAINT);
            if (mx >= x && mx < x + bw && my >= ry - 2 && my < ry + 13) {
                StringBuilder s = new StringBuilder();
                for (int v : vals) s.append(v).append("c ");
                tip.add(Component.literal(e.getString("name") + ": " + e.getString("rate")));
                tip.add(Component.literal("The last six weeks, oldest first: " + s.toString().trim()));
                tip.add(Component.literal(ev + "% of what is owed slips past the collector at this rate and this watch."));
            }
            ry += 15;
        }
        g.drawString(font, "All the taxes this week: " + total + "c", x, ry + 2, UiStyle.TEXT, false);
        double hh = t.getDouble("households"), ff = t.getDouble("firms");
        int split = (int) Math.round(100 * hh / Math.max(1, hh + ff));
        int sy = ry + 16;
        g.drawString(font, "Households against firms (a week, as the rates stand):", x, sy, UiStyle.TEXT_MUTED, false);
        UiStyle.well(g, x, sy + 11, bw, 12);
        g.fill(x + 1, sy + 12, x + 1 + (bw - 2) * split / 100, sy + 22, 0xFF4A82C8);
        g.fill(x + 1 + (bw - 2) * split / 100, sy + 12, x + bw - 1, sy + 22, 0xFFB07A3A);
        g.drawString(font, "households " + Math.round(hh) + "c (" + split + "%)", x + 4, sy + 13, UiStyle.TEXT_ON_DARK, false);
        Ui.right(g, font, "firms " + Math.round(ff) + "c", x + bw - 4, sy + 13, UiStyle.TEXT_ON_DARK);
    }

    private void whoPays(GuiGraphics g, CompoundTag t, int x, int y, int bw, int bh, int mx, int my) {
        ListTag bands = t.getList("bands", Tag.TAG_COMPOUND);
        String[] parts = { "income", "head", "land", "sales" };
        String[] names = { "Income tax", "Head tax", "Land tax", "Sales tax" };
        int[] fills = { 0xFF2F6FA8, 0xFF4E9A3A, 0xFFB07A3A, 0xFF9C4A7A };
        double max = 1;
        for (int i = 0; i < bands.size(); i++) {
            CompoundTag e = bands.getCompound(i);
            double s = 0;
            for (String p : parts) s += e.getDouble(p);
            max = Math.max(max, s);
        }
        UiStyle.heading(g, font, "What each band pays a week (each folk, on average)", x, y, bw);
        int ry = y + 13, labelW = 70;
        for (int i = 0; i < bands.size(); i++) {
            CompoundTag e = bands.getCompound(i);
            int n = Math.max(1, e.getInt("folk"));
            g.drawString(font, e.getString("band") + " (" + e.getInt("folk") + ")", x, ry + 1, UiStyle.TEXT, false);
            int cx = x + labelW + 20;
            double all = 0;
            for (int p = 0; p < parts.length; p++) {
                double v = e.getDouble(parts[p]);
                all += v;
                int pw = (int) Math.round((bw - labelW - 70) * v / max);
                g.fill(cx, ry, cx + pw, ry + 10, fills[p]);
                cx += pw;
            }
            g.drawString(font, String.format(Locale.ROOT, "%.0fc · %.1fc each", all, all / n), cx + 4, ry + 1, UiStyle.TEXT_MUTED, false);
            if (mx >= x && mx < x + bw && my >= ry && my < ry + 11) {
                tip.add(Component.literal(e.getString("band") + ": " + e.getInt("folk") + " grown folk"));
                for (int p = 0; p < parts.length; p++) tip.add(Component.literal(String.format(Locale.ROOT, "%s %.1fc a week", names[p], e.getDouble(parts[p]))));
            }
            ry += 14;
        }
        int lx = x;
        for (int p = 0; p < parts.length; p++) {
            g.fill(lx, ry + 2, lx + 8, ry + 8, fills[p]);
            g.drawString(font, names[p], lx + 11, ry + 1, UiStyle.TEXT_MUTED, false);
            lx += font.width(names[p]) + 22;
        }
        ry += 16;
        UiStyle.heading(g, font, "By trade (income and head tax a week)", x, ry, bw);
        ListTag trades = t.getList("trades", Tag.TAG_COMPOUND);
        double tmax = 1;
        for (int i = 0; i < trades.size(); i++) tmax = Math.max(tmax, trades.getCompound(i).getDouble("paid"));
        ry += 13;
        int col = 0, colW = (bw - 8) / 2;
        for (int i = 0; i < trades.size(); i++) {
            CompoundTag e = trades.getCompound(i);
            int cx = x + col * (colW + 8);
            g.drawString(font, UiStyle.clip(font, e.getString("trade"), 80), cx, ry, UiStyle.TEXT, false);
            int barW = colW - 120;
            g.fill(cx + 84, ry + 2, cx + 84 + (int) (barW * e.getDouble("paid") / tmax), ry + 8, 0xFF2F6FA8);
            Ui.right(g, font, String.format(Locale.ROOT, "%.0fc", e.getDouble("paid")), cx + colW, ry, UiStyle.TEXT_MUTED);
            if (++col == 2) { col = 0; ry += 11; }
            if (ry > y + bh - 10) break;
        }
        if (trades.isEmpty()) small(g, "No trade pays income or head tax at these rates.", x, ry, UiStyle.TEXT_FAINT, bw);
    }

    /** The income tax's bands, drawn: the marginal rate as steps and the average rate as a curve over a day's wage, and the sliders. */
    private void brackets(GuiGraphics g, CompoundTag t, int x, int y, int bw, int bh, int mx, int my) {
        // the schedule the draft makes (or the town's as it stands)
        boolean prog = val("income.scheme") == 1;
        int flat = val("income.flat"), allowance = val("income.allowance") * 25;
        int[] edges = prog ? new int[]{ 0, val("income.band1") * 100, Math.max(val("income.band1") + 1, val("income.band2")) * 100 } : new int[]{ 0 };
        int[] rates = prog ? new int[]{ val("income.rate0"), val("income.rate1"), val("income.rate2") } : new int[]{ flat };
        int chartW = bw * 55 / 100, ch = Math.max(80, bh - 40);
        UiStyle.heading(g, font, "Rate on each coin of a day's wage", x, y, chartW);
        int cx = x, cy = y + 12;
        UiStyle.well(g, cx, cy, chartW, ch);
        int maxWage = 20, maxRate = 60;
        int plotX = cx + 18, plotW = chartW - 22, plotY = cy + 4, plotH = ch - 16;
        for (int r = 0; r <= maxRate; r += 20) {
            int py = plotY + plotH - plotH * r / maxRate;
            g.fill(plotX, py, plotX + plotW, py + 1, 0x22000000);
            small(g, r + "%", cx + 2, py - 3, UiStyle.TEXT_FAINT, 16);
        }
        for (int wg = 0; wg <= maxWage; wg += 5) small(g, wg + "c", plotX + plotW * wg / maxWage - 4, plotY + plotH + 3, UiStyle.TEXT_FAINT, 20);
        int prevM = -1, prevA = -1;
        for (int px = 0; px < plotW; px++) {
            double wage = maxWage * px / (double) plotW;
            int hund = (int) Math.round(wage * 100);
            int mRate = marginal(prog, flat, edges, rates, allowance, hund);
            double avg = wage <= 0 ? 0 : 100.0 * taxOn(prog, flat, edges, rates, allowance, hund) / Math.max(1, hund);
            int my1 = plotY + plotH - (int) Math.round(plotH * mRate / (double) maxRate);
            int ay = plotY + plotH - (int) Math.round(plotH * avg / maxRate);
            g.fill(plotX + px, my1, plotX + px + 1, plotY + plotH, 0x302F6FA8);
            if (prevM >= 0) g.fill(plotX + px, Math.min(prevM, my1), plotX + px + 1, Math.max(prevM, my1) + 1, 0xFF2F6FA8);
            if (prevA >= 0) g.fill(plotX + px, Math.min(prevA, ay), plotX + px + 1, Math.max(prevA, ay) + 2, 0xFFB86A1E);
            prevM = my1;
            prevA = ay;
        }
        // the band edges marked
        for (int i = 1; i < edges.length; i++) {
            int ex = plotX + (int) Math.round(plotW * edges[i] / (maxWage * 100.0));
            if (ex < plotX + plotW) g.fill(ex, plotY, ex + 1, plotY + plotH, 0x88191919);
        }
        if (allowance > 0) {
            int ax = plotX + (int) Math.round(plotW * allowance / (maxWage * 100.0));
            g.fill(plotX, plotY, ax, plotY + plotH, 0x2211511A);
        }
        if (mx >= plotX && mx < plotX + plotW && my >= plotY && my < plotY + plotH) {
            double wage = maxWage * (mx - plotX) / (double) plotW;
            int hund = (int) Math.round(wage * 100);
            long tax = taxOn(prog, flat, edges, rates, allowance, hund);
            g.fill(mx, plotY, mx + 1, plotY + plotH, 0x66191919);
            tip.add(Component.literal(String.format(Locale.ROOT, "A day's wage of %.2fc: tax %.2fc (%.1f%% on average, %d%% on the next coin)",
                wage, tax / 100.0, hund == 0 ? 0 : 100.0 * tax / hund, marginal(prog, flat, edges, rates, allowance, hund))));
        }
        int ly = cy + ch + 3;
        g.fill(x, ly + 3, x + 8, ly + 6, 0xFF2F6FA8);
        small(g, "rate on the next coin", x + 11, ly + 2, UiStyle.TEXT_MUTED, 90);
        g.fill(x + 100, ly + 3, x + 108, ly + 6, 0xFFB86A1E);
        small(g, "average rate", x + 111, ly + 2, UiStyle.TEXT_MUTED, 60);
        small(g, "the edges in black; the allowance shaded", x + 170, ly + 2, UiStyle.TEXT_FAINT, chartW - 170);
        // the sliders, beside it
        int sx = x + chartW + 10, sw = bw - chartW - 10, sy = y;
        UiStyle.heading(g, font, "The schedule (scenario " + (char) ('A' + pick) + ")", sx, sy, sw);
        sy += 13;
        String[] ids = prog ? new String[]{ "income.scheme", "income.rate0", "income.band1", "income.rate1", "income.band2", "income.rate2", "income.allowance", "income.elders", "income.newcomers", "income.reach" }
            : new String[]{ "income.scheme", "income.flat", "income.allowance", "income.elders", "income.newcomers", "income.reach" };
        for (String id : ids) {
            CompoundTag l = lever(id);
            if (l == null) continue;
            sy = leverRow(g, l, sx, sy, sw, mx, my, true);
        }
        small(g, "Brackets apply to each hand's day's wage, as payday reckons it.", sx, sy + 2, UiStyle.TEXT_FAINT, sw);
    }

    private static long taxOn(boolean prog, int flat, int[] edges, int[] rates, int allowance, int wageHund) {
        long w = Math.max(0, wageHund - allowance);
        if (!prog) return w * flat / 100;
        long tax = 0;
        for (int i = 0; i < edges.length; i++) {
            long lo = edges[i], hi = i + 1 < edges.length ? edges[i + 1] : Long.MAX_VALUE;
            if (w <= lo) break;
            tax += (Math.min(w, hi) - lo) * rates[i];
        }
        return tax / 100;
    }

    private static int marginal(boolean prog, int flat, int[] edges, int[] rates, int allowance, int wageHund) {
        if (wageHund < allowance) return 0;
        if (!prog) return flat;
        int w = wageHund - allowance, r = rates[0];
        for (int i = 0; i < edges.length; i++) if (w >= edges[i]) r = rates[i];
        return r;
    }

    // ================================================================== the builder

    private void builder(GuiGraphics g, int x, int y, int bw, int bh, int mx, int my) {
        scenarioChips(g, x, y, mx, my);
        int gx = x, gy = y + 18;
        for (int i = 0; i < GROUPS.length; i++) {
            int n = 0;
            for (Tag tg : data.getList("levers", Tag.TAG_COMPOUND)) if (((CompoundTag) tg).getString("group").equals(GROUPS[i])) n++;
            if (n == 0) continue;
            int moved = 0;
            for (Tag tg : data.getList("levers", Tag.TAG_COMPOUND)) {
                CompoundTag l = (CompoundTag) tg;
                if (l.getString("group").equals(GROUPS[i]) && drafts[pick].containsKey(l.getString("id"))) moved++;
            }
            String label = GROUPS[i] + (moved > 0 ? " ·" + moved : "");
            int tw = font.width(label) + 10, k = i;
            if (gx + tw > x + bw) { gx = x; gy += 15; }
            chip(g, label, gx, gy, tw, group == i, mx, my, () -> { group = k; scroll = 0; });
            gx += tw + 2;
        }
        int ly = gy + 18, lh = y + bh - ly;
        List<CompoundTag> rows = new ArrayList<>();
        for (Tag tg : data.getList("levers", Tag.TAG_COMPOUND)) if (((CompoundTag) tg).getString("group").equals(GROUPS[group])) rows.add((CompoundTag) tg);
        int rowH = 22, fit = Math.max(1, lh / rowH);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - fit)));
        int ry = ly;
        for (int i = scroll; i < rows.size() && ry + rowH <= y + bh + 2; i++) ry = leverRow(g, rows.get(i), x, ry, bw - 8, mx, my, false);
        if (rows.size() > fit) UiStyle.scrollBar(g, x + bw - 4, ly, lh, scroll, rows.size() - fit, fit);
    }

    private void scenarioChips(GuiGraphics g, int x, int y, int mx, int my) {
        int cx = x;
        for (int i = 0; i < 3; i++) {
            String label = "Scenario " + (char) ('A' + i) + (drafts[i].isEmpty() ? "" : " (" + drafts[i].size() + ")");
            int tw = font.width(label) + 12, k = i;
            chip(g, label, cx, y, tw, pick == i, mx, my, () -> pick = k);
            g.fill(cx + 2, y + 12, cx + tw - 2, y + 13, SERIES[i + 1]);
            cx += tw + 3;
        }
        button(g, "Clear", cx + 4, y, 34, mx, my, !drafts[pick].isEmpty(), () -> drafts[pick].clear());
        button(g, "Copy to next", cx + 42, y, 70, mx, my, !drafts[pick].isEmpty(), () -> { drafts[(pick + 1) % 3].clear(); drafts[(pick + 1) % 3].putAll(drafts[pick]); pick = (pick + 1) % 3; });
        int wx = cx + 120;
        for (int wk : new int[]{ 4, 12, 52 }) {
            String label = wk + "w";
            chip(g, label, wx, y, 26, weeks == wk, mx, my, () -> weeks = wk);
            wx += 28;
        }
    }

    /** One lever: its name, its control (a slider, a toggle, its steps), its value in words and the draft's cost hint. Returns the next row's y. */
    private int leverRow(GuiGraphics g, CompoundTag l, int x, int y, int w, int mx, int my, boolean narrow) {
        String id = l.getString("id");
        int now = l.getInt("now"), v = val(id);
        boolean moved = drafts[pick].containsKey(id);
        boolean barred = l.contains("barred");
        int nameW = narrow ? w : Math.min(150, w * 34 / 100);
        int ink = barred ? UiStyle.TEXT_DISABLED : moved ? UiStyle.ACCENT : UiStyle.TEXT;
        g.drawString(font, UiStyle.clip(font, l.getString("name") + (moved ? " *" : ""), nameW - 4), x, y + 3, ink, false);
        int cx = narrow ? x : x + nameW, cy = narrow ? y + 12 : y + 1, cw = narrow ? w : w - nameW;
        String words = say(l, v);
        int wordsW = Math.min(cw * 45 / 100, Math.max(70, font.width(words) + 4));
        int ctrlW = cw - wordsW - (moved ? 14 : 0);
        ListTag opts = l.getList("words", Tag.TAG_STRING);
        String kind = l.getString("kind");
        if (barred) small(g, l.getString("barred"), cx, cy + 3, UiStyle.TEXT_DISABLED, cw);
        else if (kind.equals("TOGGLE") || kind.equals("STEPS") && opts.size() <= 4) {
            int n = opts.size(), ow = Math.max(16, (ctrlW - 2) / Math.max(1, n));
            for (int i = 0; i < n; i++) {
                int ov = l.getInt("min") + i * l.getInt("step");
                String s = opts.getString(i);
                boolean on = ov == v, over = mx >= cx + i * ow && mx < cx + (i + 1) * ow && my >= cy && my < cy + 13;
                UiStyle.tile(g, cx + i * ow, cy, ow - 1, 13, UiStyle.State.of(true, on, over));
                small(g, s, cx + i * ow + 3, cy + 3, on ? UiStyle.TEXT : UiStyle.TEXT_MUTED, ow - 5);
                if (over) tip.add(Component.literal(s));
                zone(cx + i * ow, cy, ow - 1, 13, () -> setDraft(l, ov));
            }
            ctrlW = n * ow;
        } else {
            sliders.add(new int[]{ cx, cy, ctrlW, 13, leverIndex(id) });
            int min = l.getInt("min"), max = l.getInt("max");
            UiStyle.well(g, cx, cy + 4, ctrlW, 5);
            int nx = cx + (int) Math.round((ctrlW - 4) * (now - min) / (double) Math.max(1, max - min));
            g.fill(nx + 1, cy + 2, nx + 3, cy + 11, 0x88191919);        // where it stands now
            int kx = cx + (int) Math.round((ctrlW - 6) * (v - min) / (double) Math.max(1, max - min));
            g.fill(cx + 1, cy + 5, kx + 3, cy + 8, moved ? UiStyle.ACCENT_FILL : UiStyle.INFO_FILL);
            UiStyle.tile(g, kx, cy, 6, 13, UiStyle.State.of(true, moved, mx >= kx && mx < kx + 6 && my >= cy && my < cy + 13));
        }
        g.drawString(font, UiStyle.clip(font, words, wordsW - 2), cx + cw - wordsW + (moved ? -14 : 0) + 2, cy + 3, moved ? UiStyle.ACCENT : UiStyle.TEXT_MUTED, false);
        if (moved) button(g, "x", cx + cw - 12, cy, 12, mx, my, true, () -> drafts[pick].remove(id));
        if (mx >= x && mx < x + w && my >= y && my < y + (narrow ? 26 : 16)) {
            tip.add(Component.literal(l.getString("name") + ": " + l.getString("does")));
            tip.add(Component.literal("Stands at " + say(l, now) + (moved ? "; scenario " + (char) ('A' + pick) + ": " + words : "")));
            int sw = l.getInt("stepWeek");
            if (sw != 0) tip.add(Component.literal("A step up costs about " + money(sw) + " on paper; the forecast tells the rest."));
        }
        return y + (narrow ? 28 : 20);
    }

    private void setDraft(CompoundTag l, int v) {
        String id = l.getString("id");
        int c = Math.max(l.getInt("min"), Math.min(l.getInt("max"), v));
        int step = Math.max(1, l.getInt("step"));
        c = l.getInt("min") + Math.round((c - l.getInt("min")) / (float) step) * step;
        if (c == l.getInt("now") && !l.getString("kind").equals("ACTION")) drafts[pick].remove(id);
        else if (l.getString("kind").equals("ACTION") && c <= 0) drafts[pick].remove(id);
        else drafts[pick].put(id, c);
        UiStyle.click();
    }

    private int val(String id) {
        Integer d = drafts[pick].get(id);
        if (d != null) return d;
        CompoundTag l = lever(id);
        return l == null ? 0 : l.getInt("now");
    }

    private CompoundTag lever(String id) {
        for (Tag t : data.getList("levers", Tag.TAG_COMPOUND)) if (((CompoundTag) t).getString("id").equals(id)) return (CompoundTag) t;
        return null;
    }

    private int leverIndex(String id) {
        ListTag ls = data.getList("levers", Tag.TAG_COMPOUND);
        for (int i = 0; i < ls.size(); i++) if (ls.getCompound(i).getString("id").equals(id)) return i;
        return -1;
    }

    private static String say(CompoundTag l, int v) {
        ListTag w = l.getList("words", Tag.TAG_STRING);
        int i = (v - l.getInt("min")) / Math.max(1, l.getInt("step"));
        return i >= 0 && i < w.size() ? w.getString(i) : v + l.getString("unit");
    }

    // ================================================================== compare

    private void compare(GuiGraphics g, int x, int y, int bw, int bh, int mx, int my) {
        scenarioChips(g, x, y, mx, my);
        if (forecast == null) {
            UiStyle.empty(g, font, "No forecast yet", "Move some levers in the Builder, then press Forecast.", x, y + 20, bw, bh - 20);
            return;
        }
        if (!isCurrent()) small(g, "The scenarios have changed since this forecast: press Forecast again.", x, y + 16, UiStyle.WARNING, bw);
        ListTag sc = forecast.getList("scenarios", Tag.TAG_COMPOUND);
        int fw = forecast.getInt("weeks");
        // the figure picker
        int py = y + 27;
        button(g, "<", x, py, 12, mx, my, true, () -> figure = (figure + FIGS.length - 1) % FIGS.length);
        g.drawString(font, FIG_NAMES[figure], x + 16, py + 3, UiStyle.TEXT, false);
        button(g, ">", x + 18 + font.width(FIG_NAMES[figure]) + 2, py, 12, mx, my, true, () -> figure = (figure + 1) % FIGS.length);
        small(g, "over " + fw + " weeks; the band holds 8 in 10 of the runs", x + 46 + font.width(FIG_NAMES[figure]), py + 4, UiStyle.TEXT_FAINT, 200);
        int chartW = bw * 52 / 100, ch = Math.max(70, (bh - 50) * 55 / 100);
        List<double[]> mids = new ArrayList<>(), los = new ArrayList<>(), his = new ArrayList<>();
        List<String> names = new ArrayList<>();
        int[] cols = new int[sc.size()];
        for (int i = 0; i < sc.size(); i++) {
            CompoundTag s = sc.getCompound(i).getCompound("series").getCompound(FIGS[figure]);
            mids.add(arr(s.getList("mid", Tag.TAG_DOUBLE)));
            los.add(arr(s.getList("lo", Tag.TAG_DOUBLE)));
            his.add(arr(s.getList("hi", Tag.TAG_DOUBLE)));
            names.add(sc.getCompound(i).getString("name"));
            cols[i] = SERIES[Math.min(3, colourOf(sc.getCompound(i).getString("name"), i))];
        }
        String[] xl = new String[fw + 1];
        for (int i = 0; i <= fw; i++) xl[i] = i == 0 ? "now" : "week " + i;
        lines(g, x, py + 16, chartW, ch, mids, los, his, cols, names.toArray(new String[0]), xl, mx, my);
        // the table: every figure's end, and its difference from as now
        int tx = x + chartW + 8, tw = bw - chartW - 8, ty = py + 16;
        int colW = Math.max(36, (tw - 86) / Math.max(1, sc.size()));
        g.drawString(font, "At week " + fw, tx, ty, UiStyle.TEXT_FAINT, false);
        for (int i = 0; i < sc.size(); i++) Ui.right(g, font, UiStyle.clip(font, sc.getCompound(i).getString("name"), colW - 2), tx + 86 + (i + 1) * colW, ty, cols[i]);
        ty += 11;
        int rowsFit = Math.max(4, (y + bh - ty) / 10);
        int start = Math.min(scroll, Math.max(0, FIGS.length - rowsFit));
        for (int f = start; f < FIGS.length && f - start < rowsFit; f++) {
            boolean sel = f == figure;
            if (sel) g.fill(tx - 2, ty - 1, tx + tw, ty + 9, 0x2224520D);
            int ff = f;
            zone(tx, ty - 1, tw, 10, () -> figure = ff);
            small(g, FIG_NAMES[f], tx, ty + 1, UiStyle.TEXT, 84);
            double base = 0;
            for (int i = 0; i < sc.size(); i++) {
                CompoundTag s = sc.getCompound(i).getCompound("series").getCompound(FIGS[f]);
                ListTag mid = s.getList("mid", Tag.TAG_DOUBLE);
                double v = mid.isEmpty() ? 0 : mid.getDouble(mid.size() - 1);
                if (i == 0) base = v;
                String txt = i == 0 ? num(v, FIGS[f]) : signed(v - base, FIGS[f]);
                int ink = i == 0 ? UiStyle.TEXT_MUTED : deltaInk(v - base, FIG_GOOD[f]);
                int rx = tx + 86 + (i + 1) * colW;
                Ui.right(g, font, UiStyle.clip(font, txt, colW - 2), rx, ty, ink);
                if (mx >= rx - colW && mx < rx && my >= ty - 1 && my < ty + 9) {
                    ListTag lo = s.getList("lo", Tag.TAG_DOUBLE), hi = s.getList("hi", Tag.TAG_DOUBLE);
                    tip.add(Component.literal(sc.getCompound(i).getString("name") + ", " + FIG_NAMES[f] + ": " + num(v, FIGS[f])
                        + " (8 in 10 runs between " + num(lo.getDouble(lo.size() - 1), FIGS[f]) + " and " + num(hi.getDouble(hi.size() - 1), FIGS[f]) + ")"));
                }
            }
            ty += 10;
        }
        // the costs and the drivers of the picked scenario
        int dy = py + 16 + ch + 6;
        CompoundTag mine = scenarioResult(pick);
        if (mine == null) {
            small(g, "Scenario " + (char) ('A' + pick) + " was not in this forecast.", x, dy, UiStyle.TEXT_FAINT, chartW);
            return;
        }
        UiStyle.heading(g, font, mine.getString("name") + ": its cost and why", x, dy, chartW);
        dy += 12;
        ListTag costs = mine.getList("costs", Tag.TAG_COMPOUND);
        for (int i = 0; i < costs.size() && dy < y + bh - 8; i++) {
            CompoundTag c = costs.getCompound(i);
            String line = c.getString("name") + " → " + c.getString("to") + ": " + money(c.getInt("week")) + (c.getInt("once") != 0 ? ", " + c.getInt("once") + "c at once" : "");
            small(g, line, x, dy, c.getInt("week") > 0 ? UiStyle.DANGER : c.getInt("week") < 0 ? UiStyle.SUCCESS : UiStyle.TEXT_MUTED, chartW);
            if (mx >= x && mx < x + chartW && my >= dy && my < dy + 8) tip.add(Component.literal("Reckoned on: " + c.getString("basis")));
            dy += 8;
        }
        small(g, "On paper " + money(mine.getInt("paperWeek")) + "; all told " + money((int) Math.round(mine.getDouble("toldWeek")))
            + " (the forecast's treasury and debts against as now).", x, dy, UiStyle.TEXT, chartW);
        dy += 10;
        for (Tag d : mine.getList("drivers", Tag.TAG_STRING)) {
            for (FormattedCharSequence line : font.split(Component.literal("• " + d.getAsString()), (int) ((chartW) / 0.75F))) {
                if (dy > y + bh - 6) break;
                smallSeq(g, line, x, dy, UiStyle.TEXT_MUTED);
                dy += 8;
            }
        }
    }

    private int colourOf(String name, int i) {
        if (i == 0) return 0;
        if (name.startsWith("Scenario ") && name.length() > 9) return Math.max(1, Math.min(3, name.charAt(9) - 'A' + 1));
        return i;
    }

    private CompoundTag scenarioResult(int which) {
        if (forecast == null) return null;
        String want = "Scenario " + (char) ('A' + which);
        for (Tag t : forecast.getList("scenarios", Tag.TAG_COMPOUND)) if (((CompoundTag) t).getString("name").equals(want)) return (CompoundTag) t;
        return null;
    }

    // ================================================================== sweep

    static final String[] SWEEPABLE = { "income.flat", "income.rate2", "income.rate1", "income.allowance", "tax.head", "tax.toll", "tax.profits", "tax.rates", "tax.sales",
        "tax.land", "tax.luxury", "tariff", "harbour", "licence", "minwage", "oldage", "festival", "rentcap" };

    private void sweepTab(GuiGraphics g, int x, int y, int bw, int bh, int mx, int my) {
        int idx = 0;
        for (int i = 0; i < SWEEPABLE.length; i++) if (SWEEPABLE[i].equals(sweepLever)) idx = i;
        int fi = idx;
        CompoundTag l = lever(sweepLever);
        button(g, "<", x, y, 12, mx, my, true, () -> sweepLever = SWEEPABLE[(fi + SWEEPABLE.length - 1) % SWEEPABLE.length]);
        String nm = l == null ? sweepLever : l.getString("name");
        g.drawString(font, nm, x + 16, y + 3, UiStyle.TEXT, false);
        button(g, ">", x + 18 + font.width(nm) + 2, y, 12, mx, my, true, () -> sweepLever = SWEEPABLE[(fi + 1) % SWEEPABLE.length]);
        int rx = x + 40 + font.width(nm);
        boolean run = data.getBoolean("mayRun");
        button(g, "Run the sweep", rx, y, 74, mx, my, run && !waiting, () -> {
            CompoundTag a = new CompoundTag();
            a.putString("lever", sweepLever);
            CompoundTag lv = lever(sweepLever);
            if (lv != null) { a.putInt("from", lv.getInt("min")); a.putInt("to", lv.getInt("max")); a.putInt("step", lv.getInt("step")); }
            a.putInt("weeks", Math.min(26, weeks));
            a.put("moves", movesTag(drafts[pick]));
            send("sweep", a);
        });
        small(g, "Each point a forecast of " + Math.min(26, weeks) + " weeks, with scenario " + (char) ('A' + pick) + "'s other moves", rx + 80, y + 4, UiStyle.TEXT_FAINT, x + bw - rx - 80);
        if (sweep == null || !sweep.contains("xs")) {
            UiStyle.empty(g, font, "No sweep yet", "Pick a tax, then Run the sweep: the revenue curve, its peak and the safe range.", x, y + 18, bw, bh - 18);
            return;
        }
        int[] xs = sweep.getIntArray("xs");
        ListTag xw = sweep.getList("xWords", Tag.TAG_STRING);
        String[] xl = new String[xs.length];
        for (int i = 0; i < xs.length; i++) xl[i] = xw.getString(i);
        CompoundTag ser = sweep.getCompound("series");
        int best = sweep.getInt("best");
        int[] safe = sweep.getIntArray("safe");
        int bigW = bw * 58 / 100, bigH = Math.max(80, bh - 40);
        int cy = y + 18;
        UiStyle.heading(g, font, sweep.getString("name") + ": the week's tax revenue", x, cy, bigW);
        double[] rev = arr(ser.getList("revenue", Tag.TAG_DOUBLE));
        int plotY = cy + 12;
        // the safe range shaded first
        int plotX = x + 26, plotW = bigW - 30;
        if (safe.length == 2 && safe[0] >= 0 && xs.length > 1) {
            int sx0 = plotX + plotW * safe[0] / (xs.length - 1), sx1 = plotX + plotW * safe[1] / (xs.length - 1);
            UiStyle.well(g, x, plotY, bigW, bigH - 26);
            g.fill(sx0, plotY + 1, Math.max(sx0 + 2, sx1), plotY + bigH - 27, 0x2A4E9A3A);
        }
        lines(g, x, plotY, bigW, bigH - 26, List.of(rev), null, null, new int[]{ SERIES[1] }, new String[]{ "Revenue" }, xl, mx, my, safe.length == 2 && safe[0] >= 0);
        // the peak and where it stands now
        if (xs.length > 1) {
            int bxp = plotX + plotW * best / (xs.length - 1);
            g.fill(bxp, plotY + 1, bxp + 1, plotY + bigH - 27, 0xFFB86A1E);
            int nowV = sweep.getInt("now");
            int ni = 0;
            for (int i = 0; i < xs.length; i++) if (Math.abs(xs[i] - nowV) < Math.abs(xs[ni] - nowV)) ni = i;
            int nxp = plotX + plotW * ni / (xs.length - 1);
            g.fill(nxp, plotY + 1, nxp + 1, plotY + bigH - 27, 0xAA191919);
        }
        int ky = plotY + bigH - 22;
        small(g, String.format(Locale.ROOT, "Revenue peaks at %s (%.0fc a week).", xl[best], rev.length > best ? rev[best] : 0), x, ky, 0xFFB86A1E, bigW);
        small(g, safe.length == 2 && safe[0] >= 0 ? "Approval-safe (no grumbling, approval within 5): " + xl[safe[0]] + " to " + xl[safe[1]] + "." : "No rate keeps the unrest under grumbling.",
            x, ky + 8, UiStyle.SUCCESS, bigW);
        small(g, "Black: where it stands now.", x, ky + 16, UiStyle.TEXT_FAINT, bigW);
        // the small multiples
        int sx = x + bigW + 8, sw = bw - bigW - 8, cellW = (sw - 4) / 2, cellH = Math.max(30, (bh - 22) / 4 - 4);
        for (int k = 1; k < SWEPT.length; k++) {
            int col = (k - 1) % 2, row = (k - 1) / 2;
            int cx = sx + col * (cellW + 4), cyy = y + 18 + row * (cellH + 4);
            small(g, SWEPT_NAMES[k], cx, cyy, UiStyle.TEXT_MUTED, cellW);
            double[] vs = arr(ser.getList(SWEPT[k], Tag.TAG_DOUBLE));
            spark(g, cx, cyy + 8, cellW, cellH - 9, vs, SERIES[2], best);
            if (mx >= cx && mx < cx + cellW && my >= cyy && my < cyy + cellH && xs.length > 1) {
                int i = Math.max(0, Math.min(xs.length - 1, (mx - cx) * (xs.length - 1) / Math.max(1, cellW - 1)));
                tip.add(Component.literal(SWEPT_NAMES[k] + " at " + xl[i] + ": " + String.format(Locale.ROOT, "%.1f", vs[i])));
            }
        }
    }

    // ================================================================== heat map

    static final String[] HEATABLE = { "tax.sales", "income.flat", "income.rate2", "tax.head", "tax.toll", "tax.profits", "tax.land", "tax.luxury", "tariff", "licence", "minwage" };

    private void heatTab(GuiGraphics g, int x, int y, int bw, int bh, int mx, int my) {
        int cx = picker(g, "Across", heatX, HEATABLE, x, y, mx, my, s -> heatX = s);
        cx = picker(g, "Down", heatY, HEATABLE, cx + 8, y, mx, my, s -> heatY = s);
        boolean run = data.getBoolean("mayRun");
        button(g, "Run", cx + 8, y, 30, mx, my, run && !waiting && !heatX.equals(heatY), () -> {
            CompoundTag a = new CompoundTag();
            a.putString("x", heatX);
            a.putString("y", heatY);
            a.putInt("weeks", Math.min(16, weeks));
            send("heat", a);
        });
        String[] shows = { "Revenue", "Approval", "Unrest" };
        int sx = x;
        for (int i = 0; i < 3; i++) {
            int k = i, tw = font.width(shows[i]) + 10;
            chip(g, shows[i], sx, y + 16, tw, heatShow == i, mx, my, () -> heatShow = k);
            sx += tw + 2;
        }
        if (heat == null || !heat.contains("xs")) {
            UiStyle.empty(g, font, "No heat map yet", "Pick two taxes and Run: every pairing forecast, each cell coloured.", x, y + 32, bw, bh - 32);
            return;
        }
        int[] xs = heat.getIntArray("xs"), ys = heat.getIntArray("ys");
        ListTag xw = heat.getList("xWords", Tag.TAG_STRING), yw = heat.getList("yWords", Tag.TAG_STRING);
        double[] vals = arr(heat.getList(shows[heatShow].toLowerCase(Locale.ROOT), Tag.TAG_DOUBLE));
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (double v : vals) { lo = Math.min(lo, v); hi = Math.max(hi, v); }
        if (hi - lo < 1e-6) hi = lo + 1;
        int labelW = 64, gy = y + 34, gw = bw - labelW - 4, gh = bh - 34 - 22;
        int cw = gw / Math.max(1, xs.length), chh = gh / Math.max(1, ys.length);
        boolean goodHigh = heatShow != 2;
        int bestI = 0;
        for (int i = 0; i < vals.length; i++) if (vals[i] > vals[bestI]) bestI = i;
        for (int j = 0; j < ys.length; j++) {
            small(g, yw.getString(j), x, gy + j * chh + chh / 2 - 3, UiStyle.TEXT_MUTED, labelW - 2);
            for (int i = 0; i < xs.length; i++) {
                double v = vals[j * xs.length + i];
                double f = (v - lo) / (hi - lo);
                int colr = heatColour(goodHigh ? f : 1 - f);
                int px = x + labelW + i * cw, py = gy + j * chh;
                g.fill(px, py, px + cw - 1, py + chh - 1, colr);
                String txt = heatShow == 0 ? String.format(Locale.ROOT, "%.0f", v) : String.format(Locale.ROOT, "%.0f", v);
                small(g, txt, px + 2, py + chh / 2 - 3, f > 0.55 == goodHigh ? UiStyle.TEXT_ON_DARK : UiStyle.TEXT, cw - 3);
                if (heatShow == 0 && j * xs.length + i == bestI) g.fill(px, py, px + cw - 1, py + 1, 0xFF191919);
                if (mx >= px && mx < px + cw && my >= py && my < py + chh) {
                    double[] rv = arr(heat.getList("revenue", Tag.TAG_DOUBLE)), av = arr(heat.getList("approval", Tag.TAG_DOUBLE)), uv = arr(heat.getList("unrest", Tag.TAG_DOUBLE));
                    int k = j * xs.length + i;
                    tip.add(Component.literal(heat.getString("xName") + " " + xw.getString(i) + ", " + heat.getString("yName") + " " + yw.getString(j)));
                    tip.add(Component.literal(String.format(Locale.ROOT, "Taxes %.0fc a week, approval %.0f, unrest %.0f, after %d weeks", rv[k], av[k], uv[k], heat.getInt("weeks"))));
                }
            }
        }
        for (int i = 0; i < xs.length; i++) small(g, xw.getString(i), x + labelW + i * cw + 1, gy + ys.length * chh + 2, UiStyle.TEXT_MUTED, cw - 2);
        small(g, heat.getString("xName") + " across; " + heat.getString("yName") + " down. Darker green is better.", x, y + bh - 8, UiStyle.TEXT_FAINT, bw);
    }

    private static int heatColour(double f) {
        f = Math.max(0, Math.min(1, f));
        int r0 = 0xEA, g0 = 0xCB, b0 = 0xC2, r1 = 0x2C, g1 = 0x64, b1 = 0x10;
        int r = (int) (r0 + (r1 - r0) * f), gg = (int) (g0 + (g1 - g0) * f), b = (int) (b0 + (b1 - b0) * f);
        return 0xFF000000 | r << 16 | gg << 8 | b;
    }

    private int picker(GuiGraphics g, String label, String now, String[] from, int x, int y, int mx, int my, java.util.function.Consumer<String> set) {
        int idx = 0;
        for (int i = 0; i < from.length; i++) if (from[i].equals(now)) idx = i;
        int fi = idx;
        CompoundTag l = lever(now);
        String nm = label + ": " + (l == null ? now : l.getString("name"));
        button(g, "<", x, y, 12, mx, my, true, () -> set.accept(from[(fi + from.length - 1) % from.length]));
        g.drawString(font, nm, x + 15, y + 3, UiStyle.TEXT, false);
        button(g, ">", x + 17 + font.width(nm), y, 12, mx, my, true, () -> set.accept(from[(fi + 1) % from.length]));
        return x + 30 + font.width(nm);
    }

    // ================================================================== winners and losers

    private void winners(GuiGraphics g, int x, int y, int bw, int bh, int mx, int my) {
        scenarioChips(g, x, y, mx, my);
        CompoundTag mine = scenarioResult(pick);
        if (mine == null) {
            UiStyle.empty(g, font, "No forecast of scenario " + (char) ('A' + pick), "Forecast it to see who is better off and who worse.", x, y + 20, bw, bh - 20);
            return;
        }
        int colW = (bw - 10) / 2, cy = y + 20;
        UiStyle.heading(g, font, "Take-home a week, by wealth band, against as now", x, cy, colW);
        ListTag bands = mine.getList("bands", Tag.TAG_COMPOUND);
        double max = 0.5;
        for (int i = 0; i < bands.size(); i++) max = Math.max(max, Math.abs(bands.getCompound(i).getDouble("dTake")));
        int ry = cy + 14, mid = x + 70 + (colW - 70) / 2;
        for (int i = 0; i < bands.size(); i++) {
            CompoundTag e = bands.getCompound(i);
            double d = e.getDouble("dTake");
            g.drawString(font, e.getString("band"), x, ry + 2, UiStyle.TEXT, false);
            int len = (int) Math.round((colW - 70) / 2.0 * d / max);
            g.fill(mid, ry, mid + 1, ry + 12, UiStyle.EDGE_SOFT);
            if (len > 0) g.fill(mid + 1, ry + 2, mid + 1 + len, ry + 10, UiStyle.SUCCESS_FILL);
            else if (len < 0) g.fill(mid + len, ry + 2, mid, ry + 10, UiStyle.DANGER_FILL);
            String s = String.format(Locale.ROOT, "%+.2fc", d);
            g.drawString(font, s, d >= 0 ? mid - font.width(s) - 3 : mid + 4, ry + 2, deltaInk(d, 1), false);
            if (mx >= x && mx < x + colW && my >= ry && my < ry + 13)
                tip.add(Component.literal(String.format(Locale.ROOT, "%s: take-home %.1fc a week (%+.2fc); savings %+.1fc over the run", e.getString("band"), e.getDouble("take"), d, e.getDouble("dWorth"))));
            ry += 16;
        }
        int gx = x + colW + 10;
        UiStyle.heading(g, font, "Better and worse off, by sort", gx, cy, colW);
        ListTag groups = mine.getList("groups", Tag.TAG_COMPOUND);
        int gy = cy + 14;
        for (int i = 0; i < groups.size() && gy < y + bh - 10; i++) {
            CompoundTag e = groups.getCompound(i);
            double d = e.getDouble("dTake");
            g.drawString(font, UiStyle.clip(font, e.getString("who") + " (" + e.getInt("n") + ")", colW - 60), gx, gy, UiStyle.TEXT, false);
            Ui.right(g, font, String.format(Locale.ROOT, "%+.2fc", d), gx + colW, gy, deltaInk(d, 1));
            gy += 11;
        }
        int ey = ry + 6;
        UiStyle.heading(g, font, "What happens in the first run", x, ey, colW);
        ey += 12;
        ListTag ev = mine.getList("events", Tag.TAG_STRING);
        if (ev.isEmpty()) small(g, "Nothing out of the way: no firm shut, no one left for the taxes.", x, ey, UiStyle.TEXT_FAINT, colW);
        for (int i = 0; i < ev.size() && ey < y + bh - 6; i++) { small(g, ev.getString(i), x, ey, UiStyle.TEXT_MUTED, colW); ey += 8; }
    }

    // ================================================================== works

    private void works(GuiGraphics g, int x, int y, int bw, int bh, int mx, int my) {
        ListTag ps = data.getList("projects", Tag.TAG_COMPOUND);
        if (ps.isEmpty()) return;
        project = Math.max(0, Math.min(project, ps.size() - 1));
        int listW = 112, ry = y;
        for (int i = 0; i < ps.size(); i++) {
            CompoundTag p = ps.getCompound(i);
            int k = i;
            boolean over = mx >= x && mx < x + listW && my >= ry && my < ry + 24;
            UiStyle.tile(g, x, ry, listW, 24, UiStyle.State.of(true, project == i, over));
            g.drawString(font, UiStyle.clip(font, p.getString("name"), listW - 6), x + 3, ry + 3, UiStyle.TEXT, false);
            double npv = p.getDouble("npv");
            small(g, String.format(Locale.ROOT, "%dc · NPV %+.0f", p.getInt("cost"), npv), x + 3, ry + 14, npv >= 0 ? UiStyle.SUCCESS : UiStyle.DANGER, listW - 6);
            zone(x, ry, listW, 24, () -> { project = k; appraisal = null; });
            ry += 26;
        }
        CompoundTag a = appraisal != null && appraisal.getString("id").equals(ps.getCompound(project).getString("id")) ? appraisal : ps.getCompound(project);
        int dx = x + listW + 8, dw = bw - listW - 8, dy = y;
        g.drawString(font, a.getString("name"), dx, dy, UiStyle.TEXT, false);
        small(g, a.getString("does"), dx, dy + 10, UiStyle.TEXT_MUTED, dw);
        dy += 22;
        String[] fund = { "Cash", "Bonds", "A loan" };
        int fx = dx;
        small(g, "Paid for with:", fx, dy + 3, UiStyle.TEXT_FAINT, 60);
        fx += 56;
        for (int i = 0; i < 3; i++) {
            int k = i, tw = font.width(fund[i]) + 10;
            chip(g, fund[i], fx, dy, tw, a.getInt("funding") == i, mx, my, () -> { funding = k; appraise(); });
            fx += tw + 2;
        }
        fx += 8;
        for (int hz : new int[]{ 26, 52, 104 }) {
            String lbl = hz + "w";
            chip(g, lbl, fx, dy, 30, horizon == hz, mx, my, () -> { horizon = hz; appraise(); });
            fx += 32;
        }
        dy += 18;
        int[] facts = { a.getInt("cost"), a.getInt("weeks"), a.getInt("upkeep"), a.getInt("ret") };
        String[] names = { "Cost", "Build weeks", "Upkeep a week", "Returns a week" };
        int fw = dw / 4;
        for (int i = 0; i < 4; i++) {
            small(g, names[i], dx + i * fw, dy, UiStyle.TEXT_FAINT, fw);
            g.drawString(font, facts[i] + (i == 1 ? "" : "c"), dx + i * fw, dy + 8, UiStyle.TEXT, false);
        }
        dy += 22;
        double npv = a.getDouble("npv");
        int payback = a.getInt("payback"), irr = a.getInt("irr");
        String[] n2 = { "NPV at " + String.format(Locale.ROOT, "%.1f%%", a.getInt("rate") / 100.0), "Payback", "Yield (a year)", "The economy a week" };
        String[] v2 = { String.format(Locale.ROOT, "%+.0fc", npv), payback < 0 ? "never, in the horizon" : "week " + payback, irr < 0 ? "none" : String.format(Locale.ROOT, "%.1f%%", irr / 100.0),
            String.format(Locale.ROOT, "+%.0fc", a.getDouble("economy")) };
        for (int i = 0; i < 4; i++) {
            small(g, n2[i], dx + i * fw, dy, UiStyle.TEXT_FAINT, fw);
            g.drawString(font, UiStyle.clip(font, v2[i], fw - 2), dx + i * fw, dy + 8, i == 0 ? (npv >= 0 ? UiStyle.SUCCESS : UiStyle.DANGER) : UiStyle.TEXT, false);
        }
        dy += 22;
        small(g, String.format(Locale.ROOT, "Returns: %dc of the town's taxes on the trade and wages, %dc of dearer rents, %dc of crime saved (of %dc trade, %dc of new wages).",
            a.getInt("tax"), a.getInt("land"), a.getInt("crime"), a.getInt("trade"), a.getInt("jobs")), dx, dy, UiStyle.TEXT_MUTED, dw);
        dy += 12;
        // the running total of the cash
        double[] cash = arr(a.getList("cash", Tag.TAG_DOUBLE));
        double[] run = new double[cash.length];
        double s = 0;
        for (int i = 0; i < cash.length; i++) { s += cash[i]; run[i] = s; }
        String[] xl = new String[run.length];
        for (int i = 0; i < run.length; i++) xl[i] = "week " + (i + 1);
        int chH = Math.max(40, y + bh - dy - 22);
        UiStyle.heading(g, font, "The town's cash from it, running total", dx, dy, dw);
        lines(g, dx, dy + 11, dw, chH - 11, List.of(run), null, null, new int[]{ npv >= 0 ? SERIES[1] : 0xFFC2452F }, new String[]{ "Running total" }, xl, mx, my, true);
        boolean leader = data.getBoolean("mayEnact");
        String barred = a.getString("barred");
        int by = y + bh - 14;
        if (!barred.isEmpty()) small(g, barred, dx, by + 3, UiStyle.TEXT_FAINT, dw);
        else if (leader) button(g, "Commission it (" + fund[Math.max(0, Math.min(2, a.getInt("funding")))] + ")", dx, by, 140, mx, my, true, () -> {
            CompoundTag args = new CompoundTag();
            args.putString("kind", a.getString("id"));
            args.putInt("funding", a.getInt("funding"));
            send("commission", args);
        });
        else small(g, "The leader commissions the town's works.", dx, by + 3, UiStyle.TEXT_FAINT, dw);
    }

    private void appraise() {
        ListTag ps = data.getList("projects", Tag.TAG_COMPOUND);
        if (ps.isEmpty()) return;
        CompoundTag a = new CompoundTag();
        a.putString("kind", ps.getCompound(project).getString("id"));
        a.putInt("funding", funding);
        a.putInt("horizon", horizon);
        send("appraise", a);
    }

    // ================================================================== growth

    private void growth(GuiGraphics g, int x, int y, int bw, int bh, int mx, int my) {
        CompoundTag gr = data.getCompound("growth");
        int colW = (bw - 10) / 2, ch = Math.max(60, bh / 2 - 24);
        double[] pop = arr(gr.getList("pop", Tag.TAG_DOUBLE)), housing = arr(gr.getList("housing", Tag.TAG_DOUBLE));
        double[] beds = new double[pop.length];
        for (int i = 0; i < pop.length; i++) beds[i] = pop[i] + (i < housing.length ? housing[i] : 0);
        String[] xl = new String[pop.length];
        for (int i = 0; i < xl.length; i++) xl[i] = i == 0 ? "now" : "week " + i;
        UiStyle.heading(g, font, "Folk and beds, twelve weeks", x, y, colW);
        lines(g, x, y + 12, colW, ch, List.of(pop, beds), null, null, new int[]{ SERIES[2], SERIES[1] }, new String[]{ "Folk", "Beds" }, xl, mx, my);
        double[] jobs = arr(gr.getList("jobs", Tag.TAG_DOUBLE)), unemp = arr(gr.getList("unemployed", Tag.TAG_DOUBLE));
        double[] hands = new double[jobs.length];
        for (int i = 0; i < jobs.length; i++) hands[i] = jobs[i] + (i < unemp.length ? unemp[i] : 0);
        UiStyle.heading(g, font, "Posts and hands looking for work", x + colW + 10, y, colW);
        lines(g, x + colW + 10, y + 12, colW, ch, List.of(jobs, hands), null, null, new int[]{ SERIES[1], SERIES[3] }, new String[]{ "Posts filled", "Hands" }, xl, mx, my);
        int fy = y + ch + 22;
        UiStyle.heading(g, font, "The larder", x, fy, colW);
        int food = gr.getInt("food"), want = Math.max(1, gr.getInt("foodWant"));
        UiStyle.bar(g, x, fy + 13, colW, 8, Math.min(1F, food / (float) want), food >= want ? UiStyle.SUCCESS_FILL : UiStyle.WARNING_FILL);
        small(g, food + " of the " + want + " a town of " + gr.getInt("folk") + " keeps by", x, fy + 24, UiStyle.TEXT_MUTED, colW);
        small(g, gr.getInt("working") + " of " + gr.getInt("grown") + " grown folk at work; " + gr.getInt("homes") + " beds", x, fy + 33, UiStyle.TEXT_MUTED, colW);
        UiStyle.heading(g, font, "Where it will pinch", x + colW + 10, fy, colW);
        int by = fy + 13;
        for (Tag t : gr.getList("bites", Tag.TAG_STRING)) {
            for (FormattedCharSequence line : font.split(Component.literal("• " + t.getAsString()), (int) (colW / 0.75F))) {
                if (by > y + bh - 6) break;
                smallSeq(g, line, x + colW + 10, by, UiStyle.TEXT);
                by += 8;
            }
        }
    }

    // ================================================================== accuracy

    static final String[] CHECKED = { "treasury", "taxes", "pop", "unemp", "cpi", "unrest" };
    static final String[] CHECKED_NAMES = { "Treasury", "Taxes a week", "Folk", "Out of work %", "Prices", "Unrest" };

    private void accuracy(GuiGraphics g, int x, int y, int bw, int bh, int mx, int my) {
        CompoundTag a = data.getCompound("accuracy");
        ListTag acc = a.getList("list", Tag.TAG_COMPOUND);
        int rec = a.getInt("record");
        g.drawString(font, rec < 0 ? "No forecast has come due yet." : "The last forecasts came " + rec + "% near, on average.", x, y, rec >= 80 ? UiStyle.SUCCESS : rec >= 60 ? UiStyle.WARNING : UiStyle.TEXT, false);
        small(g, "Each tax day the treasurer writes down the week and the month ahead as things stand, sets what happened beside it when the day comes, and corrects every forecast after by a fifth of its error.",
            x, y + 11, UiStyle.TEXT_FAINT, bw);
        int cy = y + 24;
        // the treasury, said against happened, over the checks
        List<Double> said = new ArrayList<>(), was = new ArrayList<>();
        List<String> xl = new ArrayList<>();
        for (int i = 0; i < acc.size(); i++) {
            CompoundTag e = acc.getCompound(i);
            if (e.getInt("h") != 1) continue;
            said.add(e.getDouble("treasury.f"));
            was.add(e.getDouble("treasury.a"));
            xl.add("day " + (e.getLong("due") + 1));
        }
        int chartW = bw * 55 / 100, ch = Math.max(60, bh / 2 - 20);
        UiStyle.heading(g, font, "The treasury a week ahead: forecast and actual", x, cy, chartW);
        if (said.size() < 2) UiStyle.empty(g, font, "Too few checked yet", "Two tax days and the line begins.", x, cy + 12, chartW, ch);
        else lines(g, x, cy + 12, chartW, ch, List.of(unbox(said), unbox(was)), null, null, new int[]{ SERIES[2], SERIES[0] }, new String[]{ "Forecast", "Actual" }, xl.toArray(new String[0]), mx, my);
        // the bias
        int bx = x + chartW + 8, bw2 = bw - chartW - 8;
        UiStyle.heading(g, font, "Bias corrected (a week ahead)", bx, cy, bw2);
        CompoundTag bias = a.getCompound("bias");
        int by = cy + 12;
        for (int i = 0; i < CHECKED.length; i++) {
            small(g, CHECKED_NAMES[i], bx, by, UiStyle.TEXT, bw2 - 50);
            double b = bias.getDouble(CHECKED[i]);
            small(g, String.format(Locale.ROOT, "%+.2f", b), bx + bw2 - 40, by, Math.abs(b) < 0.5 ? UiStyle.TEXT_FAINT : UiStyle.INFO, 40);
            by += 9;
        }
        small(g, a.getList("pending", Tag.TAG_COMPOUND).size() + " forecasts waiting to come due.", bx, by + 4, UiStyle.TEXT_FAINT, bw2);
        // the table of checks, newest first
        int ty = cy + ch + 18;
        UiStyle.heading(g, font, "Every check: forecast → actual (how near)", x, ty, bw);
        ty += 12;
        int colW = (bw - 70) / CHECKED.length;
        small(g, "Due", x, ty, UiStyle.TEXT_FAINT, 60);
        for (int i = 0; i < CHECKED.length; i++) small(g, CHECKED_NAMES[i], x + 70 + i * colW, ty, UiStyle.TEXT_FAINT, colW - 2);
        ty += 9;
        for (int i = acc.size() - 1; i >= 0 && ty < y + bh - 6; i--) {
            CompoundTag e = acc.getCompound(i);
            small(g, "day " + (e.getLong("due") + 1) + " (" + e.getInt("h") + "w)", x, ty, UiStyle.TEXT_MUTED, 68);
            for (int k = 0; k < CHECKED.length; k++) {
                String m = CHECKED[k];
                int ac = e.getInt(m + ".acc");
                small(g, String.format(Locale.ROOT, "%.0f→%.0f (%d%%)", e.getDouble(m + ".f"), e.getDouble(m + ".a"), ac), x + 70 + k * colW, ty,
                    ac >= 85 ? UiStyle.SUCCESS : ac >= 60 ? UiStyle.TEXT : UiStyle.DANGER, colW - 2);
            }
            ty += 9;
        }
    }

    // ================================================================== the record of changes

    private void record(GuiGraphics g, int x, int y, int bw, int bh, int mx, int my) {
        ListTag hist = data.getList("history", Tag.TAG_COMPOUND);
        UiStyle.heading(g, font, "Every change: its estimate when made, and what it has cost since", x, y, bw);
        if (hist.isEmpty()) {
            UiStyle.empty(g, font, "No change made yet", "Enact a scenario and it is written here, with its estimate.", x, y + 14, bw, bh - 14);
            return;
        }
        int ty = y + 13;
        small(g, "Day", x, ty, UiStyle.TEXT_FAINT, 30);
        small(g, "Change", x + 32, ty, UiStyle.TEXT_FAINT, 100);
        int c1 = x + bw - 190;
        small(g, "On paper", c1, ty, UiStyle.TEXT_FAINT, 50);
        small(g, "All told", c1 + 52, ty, UiStyle.TEXT_FAINT, 50);
        small(g, "Actual", c1 + 104, ty, UiStyle.TEXT_FAINT, 50);
        small(g, "By", c1 + 150, ty, UiStyle.TEXT_FAINT, 40);
        ty += 10;
        int fit = Math.max(1, (y + bh - ty) / 11);
        scroll = Math.max(0, Math.min(scroll, Math.max(0, hist.size() - fit)));
        for (int i = hist.size() - 1 - scroll; i >= 0 && ty < y + bh - 8; i--) {
            CompoundTag e = hist.getCompound(i);
            if ((hist.size() - 1 - i) % 2 == 0) g.fill(x - 2, ty - 1, x + bw, ty + 10, 0x14000000);
            small(g, "" + (e.getLong("day") + 1), x, ty + 1, UiStyle.TEXT_MUTED, 30);
            small(g, e.getString("name") + ": " + e.getString("fromW") + " → " + e.getString("toW"), x + 32, ty + 1, UiStyle.TEXT, c1 - x - 36);
            small(g, money(e.getInt("week")), c1, ty + 1, UiStyle.TEXT_MUTED, 50);
            small(g, money(e.getInt("told")), c1 + 52, ty + 1, UiStyle.TEXT_MUTED, 50);
            if (e.contains("actual")) {
                int act = e.getInt("actual"), est = e.getInt("week");
                int ink = Math.abs(act - est) <= Math.max(2, Math.abs(est) / 4) ? UiStyle.SUCCESS : UiStyle.WARNING;
                small(g, money(act), c1 + 104, ty + 1, ink, 46);
            } else small(g, "too soon", c1 + 104, ty + 1, UiStyle.TEXT_FAINT, 46);
            small(g, e.getString("by"), c1 + 150, ty + 1, UiStyle.TEXT_FAINT, 40);
            if (mx >= x && mx < x + bw && my >= ty - 1 && my < ty + 10) {
                tip.add(Component.literal(e.getString("name") + ", day " + (e.getLong("day") + 1) + ", by " + e.getString("by")));
                tip.add(Component.literal("Reckoned on: " + e.getString("basis")));
                if (e.getInt("once") != 0) tip.add(Component.literal("At once: " + e.getInt("once") + "c"));
            }
            ty += 11;
        }
    }

    // ================================================================== charts

    private void lines(GuiGraphics g, int x, int y, int w, int h, List<double[]> mids, List<double[]> los, List<double[]> his, int[] cols, String[] names, String[] xl, int mx, int my) {
        lines(g, x, y, w, h, mids, los, his, cols, names, xl, mx, my, false);
    }

    /**
     * A line chart in a well: each series a line (its band shaded, where it has one), a scale down the left with a round
     * head, nought marked where the range crosses it, the values under the mouse in the tooltip.
     */
    private void lines(GuiGraphics g, int x, int y, int w, int h, List<double[]> mids, List<double[]> los, List<double[]> his, int[] cols, String[] names, String[] xl,
                       int mx, int my, boolean noWell) {
        if (!noWell) UiStyle.well(g, x, y, w, h);
        int n = 0;
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (int s = 0; s < mids.size(); s++) {
            double[] m = mids.get(s);
            n = Math.max(n, m.length);
            for (int i = 0; i < m.length; i++) {
                lo = Math.min(lo, m[i]);
                hi = Math.max(hi, m[i]);
                if (los != null) lo = Math.min(lo, los.get(s)[Math.min(i, los.get(s).length - 1)]);
                if (his != null) hi = Math.max(hi, his.get(s)[Math.min(i, his.get(s).length - 1)]);
            }
        }
        if (n < 2) return;
        if (hi - lo < 1e-6) { hi += 1; lo -= 1; }
        double pad = (hi - lo) * 0.08;
        hi += pad;
        lo -= pad;
        if (lo > 0 && lo < (hi - lo) * 0.6) lo = 0;
        int px = x + 26, pw = w - 30, py = y + 3, ph = h - 7;
        // the scale
        for (int k = 0; k <= 2; k++) {
            double v = lo + (hi - lo) * k / 2;
            int yy = py + ph - (int) Math.round(ph * k / 2.0);
            g.fill(px, yy, px + pw, yy + 1, 0x18000000);
            small(g, shortNum(v), x + 2, yy - 3, UiStyle.TEXT_FAINT, 24);
        }
        if (lo < 0 && hi > 0) {
            int zy = py + ph - (int) Math.round(ph * (0 - lo) / (hi - lo));
            g.fill(px, zy, px + pw, zy + 1, 0x55191919);
        }
        double flo = lo, fhi = hi;
        java.util.function.DoubleToIntFunction yOf = v -> py + ph - (int) Math.round(ph * (v - flo) / (fhi - flo));
        // the bands, then the lines
        for (int s = 0; s < mids.size(); s++) {
            if (los == null || his == null) break;
            double[] l = los.get(s), u = his.get(s);
            for (int c = 0; c < pw; c++) {
                double t = c * (n - 1) / (double) Math.max(1, pw - 1);
                int i = (int) Math.floor(t);
                double f = t - i;
                int j = Math.min(n - 1, i + 1);
                double lv = at(l, i) * (1 - f) + at(l, j) * f, uv = at(u, i) * (1 - f) + at(u, j) * f;
                int y0 = yOf.applyAsInt(uv), y1 = yOf.applyAsInt(lv);
                if (y1 > y0) g.fill(px + c, y0, px + c + 1, y1, UiStyle.alpha(cols[s], 0.16F));
            }
        }
        for (int s = 0; s < mids.size(); s++) {
            double[] m = mids.get(s);
            int prev = -1;
            for (int c = 0; c < pw; c++) {
                double t = c * (m.length - 1) / (double) Math.max(1, pw - 1);
                int i = (int) Math.floor(t);
                double f = t - i;
                double v = at(m, i) * (1 - f) + at(m, Math.min(m.length - 1, i + 1)) * f;
                int yy = yOf.applyAsInt(v);
                if (prev < 0) prev = yy;
                g.fill(px + c, Math.min(prev, yy), px + c + 1, Math.max(prev, yy) + (s == 0 ? 1 : 2), cols[s]);
                prev = yy;
            }
        }
        // the legend
        if (names != null && names.length > 1) {
            int lx = px + 2;
            for (int s = 0; s < names.length && s < cols.length; s++) {
                g.fill(lx, y + 4, lx + 6, y + 7, cols[s]);
                small(g, names[s], lx + 8, y + 3, UiStyle.TEXT_MUTED, 70);
                lx += Math.min(78, (int) (font.width(names[s]) * 0.75F) + 14);
            }
        }
        // under the mouse
        if (mx >= px && mx < px + pw && my >= y && my < y + h) {
            int i = (int) Math.round((mx - px) * (n - 1) / (double) Math.max(1, pw - 1));
            i = Math.max(0, Math.min(n - 1, i));
            int lx = px + (int) Math.round(i * (pw - 1) / (double) (n - 1));
            g.fill(lx, py, lx + 1, py + ph, 0x66191919);
            tip.add(Component.literal(xl != null && i < xl.length ? xl[i] : "point " + i));
            for (int s = 0; s < mids.size(); s++) {
                String band = los != null && his != null ? String.format(Locale.ROOT, " (%s to %s)", shortNum(at(los.get(s), i)), shortNum(at(his.get(s), i))) : "";
                tip.add(Component.literal((names != null && s < names.length ? names[s] : "") + ": " + String.format(Locale.ROOT, "%.1f", at(mids.get(s), i)) + band));
            }
        }
    }

    private void spark(GuiGraphics g, int x, int y, int w, int h, double[] v, int col, int mark) {
        UiStyle.well(g, x, y, w, h);
        if (v.length < 2) return;
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (double d : v) { lo = Math.min(lo, d); hi = Math.max(hi, d); }
        if (hi - lo < 1e-6) { hi += 1; lo -= 1; }
        int prev = -1;
        for (int c = 1; c < w - 1; c++) {
            double t = (c - 1) * (v.length - 1) / (double) Math.max(1, w - 3);
            int i = (int) Math.floor(t);
            double f = t - i;
            double val = v[i] * (1 - f) + v[Math.min(v.length - 1, i + 1)] * f;
            int yy = y + h - 2 - (int) Math.round((h - 4) * (val - lo) / (hi - lo));
            if (prev < 0) prev = yy;
            g.fill(x + c, Math.min(prev, yy), x + c + 1, Math.max(prev, yy) + 1, col);
            prev = yy;
        }
        if (mark >= 0 && mark < v.length) {
            int mxp = x + 1 + (w - 3) * mark / (v.length - 1);
            g.fill(mxp, y + 1, mxp + 1, y + h - 1, 0x88B86A1E);
        }
        small(g, shortNum(hi), x + w - 22, y + 1, UiStyle.TEXT_FAINT, 22);
        small(g, shortNum(lo), x + w - 22, y + h - 8, UiStyle.TEXT_FAINT, 22);
    }

    private static double at(double[] a, int i) {
        return a.length == 0 ? 0 : a[Math.max(0, Math.min(a.length - 1, i))];
    }

    private static double[] arr(ListTag l) {
        double[] out = new double[l.size()];
        for (int i = 0; i < out.length; i++) out[i] = l.getDouble(i);
        return out;
    }

    private static double[] unbox(List<Double> l) {
        double[] out = new double[l.size()];
        for (int i = 0; i < out.length; i++) out[i] = l.get(i);
        return out;
    }

    private static String shortNum(double v) {
        double a = Math.abs(v);
        if (a >= 10000) return String.format(Locale.ROOT, "%.0fk", v / 1000);
        if (a >= 1000) return String.format(Locale.ROOT, "%.1fk", v / 1000);
        if (a >= 10) return String.format(Locale.ROOT, "%.0f", v);
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static String num(double v, String fig) {
        if (fig.equals("cpi")) return String.format(Locale.ROOT, "%.1f", v / 100.0);
        if (fig.equals("unemp") || fig.equals("shortage") || fig.equals("crime") || fig.equals("fires") || fig.equals("sick") || fig.equals("arrivals") || fig.equals("departures"))
            return String.format(Locale.ROOT, "%.1f", v);
        return String.format(Locale.ROOT, "%.0f", v);
    }

    private static String signed(double d, String fig) {
        if (fig.equals("cpi")) d /= 100.0;
        if (Math.abs(d) < 0.05) return "same";
        return Math.abs(d) >= 10 || !(fig.equals("cpi") || fig.equals("unemp") || fig.equals("crime") || fig.equals("fires") || fig.equals("arrivals") || fig.equals("departures") || fig.equals("sick"))
            ? String.format(Locale.ROOT, "%+.0f", d) : String.format(Locale.ROOT, "%+.1f", d);
    }

    private static int deltaInk(double d, int good) {
        if (Math.abs(d) < 0.05 || good == 0) return UiStyle.TEXT_MUTED;
        return (d > 0) == (good > 0) ? UiStyle.SUCCESS : UiStyle.DANGER;
    }

    // ================================================================== sending

    private String key() {
        StringBuilder sb = new StringBuilder().append(weeks);
        for (Map<String, Integer> d : drafts) sb.append('|').append(d);
        return sb.toString();
    }

    private boolean isCurrent() {
        return forecast != null && forecastKey.equals(key());
    }

    private void runForecast() {
        CompoundTag a = new CompoundTag();
        a.putInt("weeks", weeks);
        ListTag sc = new ListTag();
        for (int i = 0; i < 3; i++) {
            if (drafts[i].isEmpty()) continue;
            CompoundTag s = new CompoundTag();
            s.putString("name", "Scenario " + (char) ('A' + i));
            s.put("moves", movesTag(drafts[i]));
            sc.add(s);
        }
        a.put("scenarios", sc);
        a.putString("key", key());
        send("forecast", a);
        if (tab.equals("Builder") || tab.equals("Accounts")) tab = "Compare";
    }

    private void enact() {
        if (!isCurrent()) return;
        CompoundTag a = new CompoundTag();
        a.put("moves", movesTag(drafts[pick]));
        send("enact", a);
        drafts[pick].clear();
        forecast = null;
    }

    private static CompoundTag movesTag(Map<String, Integer> m) {
        CompoundTag t = new CompoundTag();
        for (Map.Entry<String, Integer> e : m.entrySet()) t.putInt(e.getKey(), e.getValue());
        return t;
    }

    private void send(String action, CompoundTag args) {
        args.putString("tab", tab);
        if (Minecraft.getInstance().getConnection() == null) return;
        waiting = !action.equals("enact") && !action.equals("advise") && !action.equals("commission");
        TreasuryNetwork.act(action, args);
    }

    // ================================================================== bits

    private void chip(GuiGraphics g, String label, int x, int y, int w, boolean on, int mx, int my, Runnable act) {
        boolean over = mx >= x && mx < x + w && my >= y && my < y + 13;
        UiStyle.tile(g, x, y, w, 13, UiStyle.State.of(true, on, over));
        g.drawString(font, UiStyle.clip(font, label, w - 4), x + (w - Math.min(w - 4, font.width(label))) / 2, y + 3, on ? UiStyle.TEXT : UiStyle.TEXT_MUTED, false);
        zone(x, y, w, 13, () -> { UiStyle.click(); act.run(); });
    }

    private void button(GuiGraphics g, String label, int x, int y, int bw, int mx, int my, boolean enabled, Runnable act) {
        boolean over = mx >= x && mx < x + bw && my >= y && my < y + 14;
        UiStyle.button(g, font, label, x, y, bw, 14, UiStyle.State.of(enabled, false, over));
        if (enabled) zone(x, y, bw, 14, () -> { UiStyle.click(); act.run(); });
    }

    private void zone(int x, int y, int zw, int zh, Runnable act) {
        boxes.add(new int[]{ x, y, x + zw, y + zh });
        acts.add(act);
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

    private List<Component> splitTip(List<Component> in) {
        List<Component> out = new ArrayList<>();
        for (Component c : in) for (var seq : font.getSplitter().splitLines(c, 260, net.minecraft.network.chat.Style.EMPTY)) out.add(Component.literal(seq.getString()));
        return out;
    }

    // ================================================================== input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (int[] s : sliders) {
            if (mx >= s[0] && mx < s[0] + s[2] && my >= s[1] && my < s[1] + s[3] && s[4] >= 0) {
                dragging = s[4];
                slide(mx);
                return true;
            }
        }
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
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging >= 0) { slide(mx); return true; }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = -1;
        return super.mouseReleased(mx, my, button);
    }

    private void slide(double mx) {
        ListTag ls = data.getList("levers", Tag.TAG_COMPOUND);
        if (dragging < 0 || dragging >= ls.size()) return;
        CompoundTag l = ls.getCompound(dragging);
        for (int[] s : sliders) {
            if (s[4] != dragging) continue;
            double f = Math.max(0, Math.min(1, (mx - s[0] - 3) / Math.max(1.0, s[2] - 6)));
            int v = (int) Math.round(l.getInt("min") + f * (l.getInt("max") - l.getInt("min")));
            Integer was = drafts[pick].get(l.getString("id"));
            setDraftQuiet(l, v);
            if (!java.util.Objects.equals(was, drafts[pick].get(l.getString("id")))) UiStyle.click();
            return;
        }
    }

    private void setDraftQuiet(CompoundTag l, int v) {
        String id = l.getString("id");
        int step = Math.max(1, l.getInt("step"));
        int c = Math.max(l.getInt("min"), Math.min(l.getInt("max"), v));
        c = l.getInt("min") + Math.round((c - l.getInt("min")) / (float) step) * step;
        if (l.getString("kind").equals("ACTION") ? c <= 0 : c == l.getInt("now")) drafts[pick].remove(id);
        else drafts[pick].put(id, c);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll = Math.max(0, scroll - (int) Math.signum(dy));
        return true;
    }
}
