package com.jrpetty.mcassistant.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * [econ4] The Economy dashboard of the town's books (CityScreen; the server's EconReport).
 *
 * <p>[wpb] Laid out as the times are read, top to bottom, the whole page scrolled:
 * <ul>
 * <li><b>The times</b>: a card with the phase as a badge, the week in one plain line ("Two firms cut hands this week;
 *     households are holding back."), the households' confidence as a gauge, the prices and the rate, and what the
 *     council's reckoners forecast.</li>
 * <li><b>What the times are made of</b>: the four drivers drawn large (hands at work, the households' spending, prices,
 *     confidence), each with today's figure, its move on the week, its lowest and highest, a strip of the phase under it
 *     morning by morning, and the days hands were laid off marked on the first; the mouse over one reads that morning out.</li>
 * <li><b>Why</b>: the reasons, good and bad, as the town would say them.</li>
 * <li><b>The season</b> and <b>the council</b> side by side: the season's day and its year strip with the harvest marked,
 *     what it does to the prices, the harvest hands and the winter's work; the council's rate, its works, its lean on the
 *     taxes, the minimum wage.</li>
 * <li><b>All the figures</b>: the twelve smaller charts of the last sixty mornings and the phase strip, then the dashboard
 *     in words and the trade by ware and by partner town.</li>
 * </ul>
 */
public final class EconomyPage {

    private EconomyPage() {}

    /** The phases' colours: boom, slowing, slump, recovering. */
    static final int[] PHASE_FILL = { UiStyle.SUCCESS_FILL, UiStyle.WARNING_FILL, UiStyle.DANGER_FILL, UiStyle.INFO_FILL };
    static final int[] PHASE_INK = { UiStyle.SUCCESS, UiStyle.WARNING, UiStyle.DANGER, UiStyle.INFO };
    static final String[] PHASE_WORD = { "boom", "slowing", "slump", "recovering" };
    /** The seasons' colours: spring, summer, autumn, winter. */
    static final int[] SEASON_FILL = { 0xFF6DAA45, 0xFFD9A52B, 0xFFC0622B, 0xFF6F93C4 };
    static final String[] SEASON_WORD = { "spring", "summer", "autumn", "winter" };

    /** The page's height as last drawn, for the scroll's end. */
    private static int lastContent;

    @Nullable
    public static List<Component> draw(GuiGraphics g, Font font, CompoundTag t, int x, int y, int w, int h, int scroll, int mx, int my) {
        if (!t.getBoolean("live")) {
            Ui.section(g, font, "Economy: the times", x, y, w);
            TaxesPage.small(g, font, Ui.clip(font, t.getString("state"), (int) ((w - 4) / 0.75F)), x + 2, y + 12, UiStyle.INFO);
            return null;
        }
        int off = Math.max(0, Math.min(scroll * 6, Math.max(0, lastContent - h + 8)));
        Tip tip = new Tip(mx, my, y, y + h);
        int top = y - off;
        int cy = top;
        Ui.section(g, font, "Economy: the times", x, cy, w);
        cy = hero(g, font, t, x, cy + 12, w, tip) + 6;
        Ui.section(g, font, "What the times are made of", x, cy, w);
        cy = drivers(g, font, t, x, cy + 12, w, tip) + 4;
        cy = why(g, font, t, x, cy, w) + 6;
        cy = seasonAndCouncil(g, font, t, x, cy, w, tip) + 8;
        Ui.section(g, font, "All the figures", x, cy, w);
        cy = figures(g, font, t, x, cy + 12, w, tip) + 4;
        cy = words(g, font, t, x, cy, w) + 4;
        lastContent = cy - top;
        if (lastContent > h) {
            String more = off + h >= lastContent ? "" : "▼ scroll for more";
            if (!more.isEmpty()) {
                int mw = (int) (font.width(more) * 0.75F);
                g.fill(x + w - mw - 6, y + h - 10, x + w, y + h - 1, 0xC0D0D0D0);
                TaxesPage.small(g, font, more, x + w - mw - 3, y + h - 8, UiStyle.TEXT_FAINT);
            }
        }
        return tip.lines;
    }

    /** The mouse, the visible band, and the tip once something under it has one. */
    private static final class Tip {
        final int mx, my, top, bottom;
        @Nullable List<Component> lines;

        Tip(int mx, int my, int top, int bottom) {
            this.mx = mx;
            this.my = my;
            this.top = top;
            this.bottom = bottom;
        }

        boolean over(int x, int y, int w, int h) {
            return my >= top && my < bottom && mx >= x && mx < x + w && my >= y && my < y + h;
        }

        void set(String... ls) {
            lines = new ArrayList<>();
            for (String l : ls) if (l != null && !l.isEmpty()) lines.add(Component.literal(l));
        }
    }

    // ------------------------------------------------------------------ the times

    private static int hero(GuiGraphics g, Font font, CompoundTag t, int x, int y, int w, Tip tip) {
        int ph = Math.max(0, Math.min(3, t.getInt("phaseN")));
        int gaugeW = Math.min(110, Math.max(70, w / 4));
        int textW = w - gaugeW - 22;
        List<FormattedCharSequence> head = font.split(Component.literal(t.getString("headline")), textW);
        int lines = Math.max(1, Math.min(3, head.size()));
        int ch = 18 + lines * 10 + 12;
        UiStyle.card(g, x, y, w, ch, PHASE_FILL[ph]);
        int bx = x + 8, by = y + 5;
        int bw = UiStyle.badge(g, font, capital(t.getString("phase")), bx, by, PHASE_FILL[ph]);
        String fc = t.getString("forecast");
        if (!fc.isEmpty()) {
            int fn = Math.max(0, Math.min(3, t.getInt("forecastN")));
            String label = "Forecast: " + fc;
            int cx = bx + bw + 6;
            int cw = UiStyle.chip(g, font, label, cx, by - 1, PHASE_FILL[fn]);
            if (tip.over(cx, by - 1, cw, 12)) tip.set("What the council's reckoners expect next (their model of the cycle).",
                "The council's rate follows the forecast; the times themselves follow what happened.");
        }
        int ty = y + 19;
        for (int i = 0; i < lines; i++) g.drawString(font, head.get(i), bx, ty + i * 10, UiStyle.TEXT, false);
        TaxesPage.small(g, font, Ui.clip(font, t.getString("times"), (int) (textW / 0.75F)), bx, ty + lines * 10 + 2, PHASE_INK[ph]);
        // The households' confidence, a gauge on the right.
        int conf = t.getInt("conf");
        int gx = x + w - gaugeW - 8, gy = y + 6;
        TaxesPage.small(g, font, "HOUSEHOLDS' CONFIDENCE", gx, gy, UiStyle.TEXT_FAINT);
        String n = Integer.toString(conf);
        g.pose().pushPose();
        g.pose().translate(gx, gy + 8, 0);
        g.pose().scale(1.5F, 1.5F, 1F);
        g.drawString(font, n, 0, 0, UiStyle.levelInk(conf, 60, 45), false);
        g.pose().popPose();
        int nw = (int) (font.width(n) * 1.5F);
        TaxesPage.small(g, font, conf >= 66 ? "spending freely" : conf >= 52 ? "settled" : conf >= 40 ? "holding back" : "keeping every coin",
            gx + nw + 4, gy + 13, UiStyle.TEXT_MUTED);
        int[] cs = driver(t, "conf");
        if (cs.length > 7) {
            int d = (cs[cs.length - 1] - cs[cs.length - 8]) / 10;
            String mv = (d > 0 ? "+" : "") + d + " on the week";
            TaxesPage.small(g, font, mv, gx, gy + 24, d > 0 ? UiStyle.SUCCESS : d < 0 ? UiStyle.DANGER : UiStyle.TEXT_FAINT);
        }
        UiStyle.bar(g, gx, y + ch - 9, gaugeW, 4, conf / 100F, UiStyle.levelFill(conf, 60, 45));
        g.fill(gx + gaugeW * 52 / 100, y + ch - 11, gx + gaugeW * 52 / 100 + 1, y + ch - 4, UiStyle.EDGE);   // where it starts to hold back
        if (tip.over(gx - 2, gy - 2, gaugeW + 4, ch - 4)) tip.set("Households' confidence: " + conf + " of a hundred",
            "Each household's nerve: its work, its savings and debts, prices against wages, the lay-offs it saw, the times.",
            "Under the mark (52) folk start holding back: the café, the tavern, a meal out, luxuries, fashion.",
            "What they hold back the counters do not take, and the firms feel it.");
        return y + ch;
    }

    // ------------------------------------------------------------------ the drivers

    private static int[] driver(CompoundTag t, String key) {
        for (Tag e : t.getList("drivers", Tag.TAG_COMPOUND)) if (((CompoundTag) e).getString("key").equals(key)) return ((CompoundTag) e).getIntArray("v");
        return new int[0];
    }

    private static int drivers(GuiGraphics g, Font font, CompoundTag t, int x, int y, int w, Tip tip) {
        ListTag dr = t.getList("drivers", Tag.TAG_COMPOUND);
        if (dr.isEmpty()) return y;
        int cols = w >= 380 ? 4 : 2, gap = 6;
        int cellW = (w - gap * (cols - 1)) / cols, chartH = 34, cellH = 22 + chartH + 6;
        int[] phases = t.getIntArray("phases"), laid = t.getIntArray("laid");
        long today = t.getLong("day");
        int[] colours = { UiStyle.SUCCESS_FILL, UiStyle.ACCENT_FILL, UiStyle.WARNING_FILL, UiStyle.INFO_FILL };
        boolean[] upGood = { true, true, false, true };
        for (int i = 0; i < dr.size(); i++) {
            CompoundTag c = dr.getCompound(i);
            int cx = x + (i % cols) * (cellW + gap), top = y + (i / cols) * (cellH + 4);
            int[] all = c.getIntArray("v");
            int[] v = all.length > 60 ? java.util.Arrays.copyOfRange(all, all.length - 60, all.length) : all;
            String unit = c.getString("unit");
            TaxesPage.small(g, font, Ui.clip(font, c.getString("title").toUpperCase(Locale.ROOT), (int) (cellW / 0.75F)), cx + 1, top, UiStyle.TEXT_FAINT);
            String now = v.length == 0 ? "-" : fmt(v[v.length - 1], unit);
            g.drawString(font, now, cx + 1, top + 8, UiStyle.TEXT, false);
            int nx = cx + 3 + font.width(now);
            if (v.length > 7) {
                int d = v[v.length - 1] - v[v.length - 8];
                nx += UiStyle.trend(g, font, d, upGood[i % 4], nx, top + 8) + 2;
                TaxesPage.small(g, font, Ui.clip(font, delta(d, unit) + " on the week", (int) (Math.max(10, cx + cellW - nx) / 0.75F)), nx, top + 10, UiStyle.TEXT_FAINT);
            }
            int chY = top + 19;
            UiStyle.lineChart(g, font, cx, chY, cellW, chartH, v, colours[i % 4]);
            if (v.length >= 2) {
                int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                for (int n : v) { lo = Math.min(lo, n); hi = Math.max(hi, n); }
                TaxesPage.small(g, font, fmt(hi, unit), cx + 3, chY + 3, UiStyle.TEXT_FAINT);
                TaxesPage.small(g, font, fmt(lo, unit), cx + 3, chY + chartH - 8, UiStyle.TEXT_FAINT);
            }
            // The phase under it, morning by morning; the lay-offs over the hands at work.
            strip(g, phases, v.length, cx + 2, chY + chartH + 1, cellW - 4);
            if (c.getString("key").equals("emp") && v.length >= 2) {
                int from = laid.length - v.length;
                for (int k = 0; k < v.length; k++) {
                    int li = from + k;
                    if (li < 0 || li >= laid.length || laid[li] <= 0) continue;
                    int px = cx + 2 + (int) ((long) k * (cellW - 5) / (v.length - 1));
                    g.fill(px - 1, chY + 2, px + 2, chY + 2 + Math.min(8, 2 + laid[li] * 2), UiStyle.DANGER_FILL);
                }
            }
            if (v.length >= 2 && tip.over(cx, chY, cellW, chartH + 4)) {
                int k = Math.max(0, Math.min(v.length - 1, (int) Math.round((tip.mx - cx - 2) * (v.length - 1) / (double) Math.max(1, cellW - 5))));
                int px = cx + 2 + (int) ((long) k * (cellW - 5) / (v.length - 1));
                g.fill(px, chY + 1, px + 1, chY + chartH - 1, 0x60000000);
                long day = today - (v.length - 1 - k);
                int pi = phases.length - (v.length - k), li = laid.length - (v.length - k);
                String ph = pi >= 0 && pi < phases.length ? PHASE_WORD[Math.max(0, Math.min(3, phases[pi]))] : "";
                int lk = li >= 0 && li < laid.length ? laid[li] : 0;
                tip.set(c.getString("title") + ", day " + (day + 1) + ": " + fmt(v[k], unit), ph.isEmpty() ? "" : "The times: " + ph,
                    lk > 0 ? lk + (lk == 1 ? " hand" : " hands") + " laid off that morning" : "",
                    k >= 7 ? "A week before: " + fmt(v[k - 7], unit) : "");
            }
        }
        int rows = (dr.size() + cols - 1) / cols;
        int bottom = y + rows * (cellH + 4);
        TaxesPage.small(g, font, Ui.clip(font, "Under each chart, the times morning by morning: green a boom, amber slowing, red a slump, blue recovering. Red marks: hands laid off.",
            (int) ((w - 2) / 0.75F)), x + 1, bottom - 2, UiStyle.TEXT_FAINT);
        return bottom + 8;
    }

    /** The phase strip: the last {@code n} mornings' phases across {@code w}. */
    private static void strip(GuiGraphics g, int[] phases, int n, int x, int y, int w) {
        n = Math.min(n, phases.length);
        if (n <= 0) return;
        int from = phases.length - n;
        for (int i = 0; i < n; i++) {
            int p = Math.max(0, Math.min(3, phases[from + i]));
            int a = x + i * w / n, b = x + (i + 1) * w / n;
            g.fill(a, y, Math.max(a + 1, b), y + 3, PHASE_FILL[p]);
        }
    }

    // ------------------------------------------------------------------ why

    private static int why(GuiGraphics g, Font font, CompoundTag t, int x, int y, int w) {
        ListTag why = t.getList("why", Tag.TAG_STRING);
        Ui.section(g, font, "Why", x, y, w);
        int cy = y + 12;
        if (why.isEmpty()) {
            TaxesPage.small(g, font, "Nothing out of the ordinary this week: no lay-offs, spending and prices steady.", x + 4, cy, UiStyle.TEXT_FAINT);
            return cy + 10;
        }
        for (Tag e : why) {
            String s = e.getAsString();
            boolean good = s.startsWith("+");
            String text = s.length() > 1 ? s.substring(1) : s;
            List<FormattedCharSequence> ls = font.split(Component.literal(text), w - 18);
            int rh = Math.max(1, ls.size()) * 10 + 4;
            g.fill(x, cy, x + w, cy + rh, good ? 0x1E15591E : 0x1E8E2416);
            g.fill(x, cy, x + 2, cy + rh, good ? UiStyle.SUCCESS_FILL : UiStyle.DANGER_FILL);
            g.drawString(font, good ? "▲" : "▼", x + 5, cy + 2, good ? UiStyle.SUCCESS : UiStyle.DANGER, false);
            for (int i = 0; i < ls.size(); i++) g.drawString(font, ls.get(i), x + 15, cy + 2 + i * 10, UiStyle.TEXT, false);
            cy += rh + 2;
        }
        return cy;
    }

    // ------------------------------------------------------------------ the season, the council

    private static int seasonAndCouncil(GuiGraphics g, Font font, CompoundTag t, int x, int y, int w, Tip tip) {
        boolean two = w >= 300;
        int colW = two ? (w - 6) / 2 : w;
        int a = season(g, font, t.getCompound("season"), x, y, colW, tip);
        int b = council(g, font, t, two ? x + colW + 6 : x, two ? y : a + 6, colW);
        return Math.max(a, b);
    }

    private static int season(GuiGraphics g, Font font, CompoundTag s, int x, int y, int w, Tip tip) {
        if (s.isEmpty()) return y;
        int sn = Math.max(0, Math.min(3, s.getInt("seasonN")));
        ListTag eff = s.getList("effects", Tag.TAG_COMPOUND);
        List<FormattedCharSequence> hire = font.split(Component.literal(s.getString("hiring")), (int) ((w - 12) / 0.75F));
        String fuel = s.getString("fuel");
        int chipRows = eff.isEmpty() ? 1 : 1 + (eff.size() > 3 ? 1 : 0);
        int ch = 12 + 10 + 8 + chipRows * 14 + hire.size() * 8 + (fuel.isEmpty() ? 0 : 8) + 6;
        UiStyle.card(g, x, y, w, ch, SEASON_FILL[sn]);
        int cx = x + 7, cy = y + 4;
        TaxesPage.small(g, font, "THE SEASON", cx, cy, UiStyle.TEXT_FAINT);
        g.drawString(font, s.getString("season") + ", day " + s.getInt("dayIn") + " of 7", cx, cy + 8, UiStyle.TEXT, false);
        cy += 20;
        // The year: four weeks of days, today marked, the harvest's week underlined.
        int yw = w - 14, cell = Math.max(1, yw / 28);
        int today = sn * 7 + s.getInt("dayIn") - 1;
        for (int d = 0; d < 28; d++) {
            int dx = cx + d * yw / 28;
            g.fill(dx, cy, dx + Math.max(1, cell - 1), cy + 4, Ui.lighten(SEASON_FILL[d / 7], d == today ? 0F : 0.45F));
            if (d >= 11 && d < 18) g.fill(dx, cy + 5, dx + Math.max(1, cell - 1), cy + 6, UiStyle.WARNING);
        }
        int tx = cx + today * yw / 28;
        g.fill(tx, cy - 2, tx + Math.max(1, cell - 1), cy - 1, UiStyle.EDGE);
        if (tip.over(cx, cy - 2, yw, 9)) tip.set("The town's year: four seasons of seven days, today marked.", "Underlined: the harvest week, when the fields take on hands.");
        cy += 9;
        if (eff.isEmpty()) {
            TaxesPage.small(g, font, "The season moves no prices just now.", cx, cy + 2, UiStyle.TEXT_FAINT);
            cy += 14;
        } else {
            int px = cx, row = 0;
            for (Tag e : eff) {
                CompoundTag r = (CompoundTag) e;
                String pct = r.getString("pct");
                boolean dear = pct.startsWith("+");
                String label = r.getString("what") + " " + pct + "%";
                int lw = font.width(label) + 8;
                if (px + lw > x + w - 6 && px > cx) { px = cx; row++; }
                if (row > 1) break;
                px += UiStyle.chip(g, font, label, px, cy + row * 14, dear ? UiStyle.DANGER_FILL : UiStyle.SUCCESS_FILL) + 3;
            }
            if (tip.over(cx, cy, w - 14, chipRows * 14)) tip.set("What the season does to where prices head: red dearer, green cheaper.",
                "Through the usual rule: a full store still makes a thing cheap in its dear season.");
            cy += chipRows * 14;
        }
        for (FormattedCharSequence l : hire) {
            TaxesPage.small(g, font, l, cx, cy, s.getBoolean("harvest") ? UiStyle.WARNING : UiStyle.TEXT_MUTED);
            cy += 8;
        }
        if (!fuel.isEmpty()) TaxesPage.small(g, font, Ui.clip(font, fuel, (int) ((w - 12) / 0.75F)), cx, cy, UiStyle.TEXT_MUTED);
        return y + ch;
    }

    private static int council(GuiGraphics g, Font font, CompoundTag t, int x, int y, int w) {
        ListTag c = t.getList("council", Tag.TAG_STRING);
        int lines = 0;
        List<List<FormattedCharSequence>> wrapped = new ArrayList<>();
        for (Tag e : c) {
            List<FormattedCharSequence> l = font.split(Component.literal(e.getAsString()), (int) ((w - 18) / 0.75F));
            wrapped.add(l);
            lines += l.size();
        }
        int ch = 12 + 10 + lines * 8 + c.size() * 2 + 6;
        UiStyle.card(g, x, y, w, ch, UiStyle.ACCENT_FILL);
        int cx = x + 7, cy = y + 4;
        TaxesPage.small(g, font, "THE COUNCIL", cx, cy, UiStyle.TEXT_FAINT);
        int lean = t.getInt("taxLean");
        double spend = t.getDouble("spend");
        String stance = lean < 0 || spend > 1.0 ? "Leaning against the hard times" : lean > 0 || spend < 1.0 ? "Leaning against the boom" : "Holding steady";
        g.drawString(font, stance, cx, cy + 8, UiStyle.TEXT, false);
        cy += 20;
        for (List<FormattedCharSequence> l : wrapped) {
            g.fill(cx, cy + 2, cx + 2, cy + 4, UiStyle.ACCENT);
            for (FormattedCharSequence s : l) {
                TaxesPage.small(g, font, s, cx + 6, cy, UiStyle.TEXT_MUTED);
                cy += 8;
            }
            cy += 2;
        }
        return y + ch;
    }

    // ------------------------------------------------------------------ all the figures

    private static int figures(GuiGraphics g, Font font, CompoundTag t, int x, int y, int w, Tip tip) {
        ListTag charts = t.getList("charts", Tag.TAG_COMPOUND);
        int cols = w >= 360 ? 4 : w >= 240 ? 3 : 2;
        int gap = 4, cellW = (w - gap * (cols - 1)) / cols, chartH = 22, cellH = chartH + 10;
        for (int i = 0; i < charts.size(); i++) {
            CompoundTag c = charts.getCompound(i);
            int cx = x + (i % cols) * (cellW + gap), top = y + (i / cols) * (cellH + 2);
            int[] v = c.getIntArray("v");
            String unit = c.getString("unit");
            String now = v.length == 0 ? "-" : fmt(v[v.length - 1], unit);
            TaxesPage.small(g, font, Ui.clip(font, c.getString("title") + " " + now, (int) (cellW / 0.75F)), cx + 1, top, UiStyle.TEXT_MUTED);
            int colour = colourFor(c.getString("key"), v);
            UiStyle.lineChart(g, font, cx, top + 8, cellW, chartH, v.length > 60 ? java.util.Arrays.copyOfRange(v, v.length - 60, v.length) : v, colour);
            if (tip.over(cx, top, cellW, cellH) && v.length > 0) {
                int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                for (int n : v) { lo = Math.min(lo, n); hi = Math.max(hi, n); }
                tip.set(c.getString("title") + ": the last " + v.length + (v.length == 1 ? " morning" : " mornings"),
                    "Today " + now + "; lowest " + fmt(lo, unit) + ", highest " + fmt(hi, unit), v.length > 7 ? "A week ago " + fmt(v[v.length - 8], unit) : "");
            }
        }
        int cy = y + ((charts.size() + cols - 1) / cols) * (cellH + 2);
        int[] phases = t.getIntArray("phases");
        if (phases.length > 0) {
            TaxesPage.small(g, font, "The times, morning by morning:", x + 2, cy, UiStyle.TEXT_FAINT);
            int sx = x + 2 + (int) (font.width("The times, morning by morning: ") * 0.75F), sw = Math.max(20, x + w - sx - 2);
            int n = Math.min(60, phases.length), from = phases.length - n;
            for (int i = 0; i < n; i++) {
                int p = Math.max(0, Math.min(3, phases[from + i]));
                int a = sx + i * sw / n, b = sx + (i + 1) * sw / n;
                g.fill(a, cy, Math.max(a + 1, b), cy + 6, PHASE_FILL[p]);
            }
            if (tip.over(sx, cy, sw, 7)) tip.set("Green a boom, amber slowing, red a slump, blue recovering");
            cy += 10;
        }
        return cy;
    }

    private static int words(GuiGraphics g, Font font, CompoundTag t, int x, int y, int w) {
        int wide = (int) ((w - 4) / 0.75F);
        List<String[]> rows = new ArrayList<>();
        for (Tag e : t.getList("lines", Tag.TAG_STRING)) rows.add(new String[]{ e.getAsString(), "" });
        String[][] parts = { { "inGoods", "Bought in this week, by ware" }, { "inPartners", "Bought in, by town" }, { "outGoods", "Sold out this week, by ware" },
            { "outPartners", "Sold out, by town" } };
        for (String[] pt : parts) {
            ListTag l = t.getList(pt[0], Tag.TAG_COMPOUND);
            if (l.isEmpty()) continue;
            List<String> bits = new ArrayList<>();
            for (Tag e : l) bits.add(((CompoundTag) e).getString("name") + " " + p(((CompoundTag) e).getLong("p")));
            rows.add(new String[]{ pt[1] + ": " + String.join(", ", bits), "trade" });
        }
        if (!t.getString("shocks").isEmpty()) rows.add(new String[]{ "Shocks: " + t.getString("shocks"), "bad" });
        ListTag turns = t.getList("turns", Tag.TAG_COMPOUND);
        for (int i = turns.size() - 1; i >= Math.max(0, turns.size() - 6); i--) {
            CompoundTag e = turns.getCompound(i);
            String why = e.getString("why");
            rows.add(new String[]{ "Day " + (e.getLong("day") + 1) + ": the times turned to " + PHASE_WORD[Math.max(0, Math.min(3, e.getInt("phase")))]
                + (why.isEmpty() ? "" : " (" + why + ")"), "" });
        }
        int cy = y;
        for (String[] r : rows) {
            int colour = r[1].equals("bad") ? Ui.BAD : r[1].equals("trade") ? Ui.GOOD : Ui.MUTED;
            for (FormattedCharSequence line : font.split(Component.literal(r[0]), wide)) {
                TaxesPage.small(g, font, line, x + 2, cy, colour);
                cy += 8;
            }
        }
        return cy;
    }

    static int colourFor(String key, int[] v) {
        return switch (key) {
            case "cpi", "rate" -> UiStyle.WARNING_FILL;
            case "unemp", "debt" -> UiStyle.DANGER_FILL;
            case "treasury", "money", "tradeIn", "tradeOut" -> UiStyle.INFO_FILL;
            default -> UiStyle.SUCCESS_FILL;
        };
    }

    static String fmt(int v, String unit) {
        return switch (unit) {
            case "/100" -> String.format(Locale.ROOT, "%.1f", v / 100.0);
            case "/100c" -> String.format(Locale.ROOT, "%.2fc", v / 100.0);
            case "/10%" -> String.format(Locale.ROOT, "%.1f%%", v / 10.0);
            case "/10" -> String.format(Locale.ROOT, "%.0f", v / 10.0);
            case "bp" -> String.format(Locale.ROOT, "%+.2f%%", v / 100.0);
            case "c" -> UiStyle.number(v) + "c";
            default -> UiStyle.number(v);
        };
    }

    /** A week's move in the chart's own units: "+1.5%", "-12c", "+3". */
    static String delta(int d, String unit) {
        String sign = d > 0 ? "+" : d < 0 ? "-" : "";
        int a = Math.abs(d);
        return switch (unit) {
            case "/100" -> sign + String.format(Locale.ROOT, "%.1f", a / 100.0);
            case "/10%" -> sign + String.format(Locale.ROOT, "%.1f", a / 10.0) + " pts";
            case "/10" -> sign + String.format(Locale.ROOT, "%.0f", a / 10.0);
            case "c" -> sign + UiStyle.number(a) + "c";
            default -> sign + UiStyle.number(a);
        };
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String p(long pence) {
        return String.format(Locale.ROOT, "%,.2fc", pence / 100.0);
    }
}
