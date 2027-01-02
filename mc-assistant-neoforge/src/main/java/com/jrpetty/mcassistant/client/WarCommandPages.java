package com.jrpetty.mcassistant.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * [warcommand] The War Banner's two commander's pages, drawn for its screen.
 *
 * <p><b>Command.</b> Across the top, how the army stands: its stage, its spirit, the orders it is under and who gave them,
 * and what the region calls its soldiers. On the left the formations, every one with what its shields let through and how
 * fast it moves (the one it is in marked; hover for how it draws up, what it is good for and what beats it). On the right,
 * first who the order is for (the whole army, or one company: each with its captain, its morale, its discipline and its own
 * duty, and a cross where it refused the last order), then the orders in three groups, battle, siege, and raid and conduct:
 * a greyed one says why not, an abhorrent one is in red and says so. Orders on a stretch of wall take the stretch chosen in
 * the row under them. "Rally point" and "Camp here" arm a place on the Field page's map.
 *
 * <p><b>Pay chest.</b> The war chest and the treasury, the day's burn and the days it lasts, a ten-day forecast, then what
 * the army costs line by line (or, with no army out, the bill for mustering one) and the war's spending so far; under that,
 * for the town's leader, the levers: coin set aside, the militia levy, the muster's size, sellswords, its own purse first,
 * and the veterans paid off or kept on.
 */
final class WarCommandPages {

    private WarCommandPages() {}

    /** Who the next order is for: "" the whole army, else a company's id. */
    static String forCompany = "";
    static String section = "GATE";

    static final String[][] GROUPS = { { "BATTLE", "Battle" }, { "SIEGE", "Siege" }, { "RAID", "Raid and conduct" } };

    // ------------------------------------------------------------------ command

    static void command(WarBannerScreen s, GuiGraphics g, Font font, CompoundTag data, int x, int y, int w, int h, int mx, int my) {
        CompoundTag c = data.getCompound("command");
        boolean field = c.getBoolean("field");
        // How it stands.
        UiStyle.well(g, x, y, w, 26, UiStyle.CARD);
        if (field) {
            UiStyle.text(g, font, stage(c.getString("stage")) + " · in " + c.getString("formationWords").toLowerCase(java.util.Locale.ROOT)
                + " · orders: " + orderWords(c, c.getString("siege").isEmpty() ? c.getString("battle") : c.getString("siege")) + " (" + c.getString("by") + ")"
                + (c.getBoolean("dugIn") ? " · dug in" : ""), x + 4, y + 3, w - 120, UiStyle.TEXT);
            String conduct = switch (c.getString("conduct")) {
                case "SPARE" -> "quarter given";
                case "SACK" -> "the town to be sacked";
                case "SLAUGHTER" -> "no quarter";
                default -> "as the Captain sees fit";
            };
            UiStyle.text(g, font, "Conduct: " + conduct + " · the region calls them " + c.getString("name") + " (infamy " + c.getInt("infamy") + ", mercy " + c.getInt("mercy") + ")",
                x + 4, y + 14, w - 120, c.getInt("infamy") >= 30 ? UiStyle.DANGER : UiStyle.TEXT_FAINT);
            UiStyle.meter(g, font, "Spirit", c.getInt("morale"), x + w - 112, y + 9, 108, 34);
        } else UiStyle.text(g, font, "No army in the field. The formations and orders show what may be ordered once it musters.", x + 4, y + 9, w - 8, UiStyle.TEXT_MUTED);
        int top = y + 30, colW = Math.max(120, w * 30 / 100);
        // The formations.
        UiStyle.heading(g, font, "Formation", x, top, colW);
        ListTag forms = c.getList("formations", Tag.TAG_COMPOUND);
        int fy = top + 12, rowH = Math.max(14, Math.min(20, (h - 44) / Math.max(1, forms.size())));
        for (int i = 0; i < forms.size(); i++) {
            CompoundTag f = forms.getCompound(i);
            boolean on = f.getString("id").equals(c.getString("formation"));
            boolean over = WarBannerScreen.in(mx, my, x, fy, colW, rowH - 2);
            UiStyle.tile(g, x, fy, colW, rowH - 2, UiStyle.State.of(field, on, over));
            UiStyle.text(g, font, f.getString("words"), x + 4, fy + (rowH - 10) / 2, colW - 70, field ? UiStyle.TEXT : UiStyle.TEXT_DISABLED);
            String nums = f.getInt("arrows") + "% · " + f.getInt("pace") + "%";
            g.drawString(font, nums, x + colW - 4 - font.width(nums), fy + (rowH - 10) / 2, UiStyle.TEXT_FAINT, false);
            if (over) s.tip(f.getString("words") + ": " + f.getString("how") + ". Good for: " + f.getString("why") + ". Beaten by: " + f.getString("beaten")
                + ". Arrows let through " + f.getInt("arrows") + "%, pace " + f.getInt("pace") + "% of a line's walk.");
            final String id = f.getString("id");
            if (field && !on) s.zone(x, fy, colW, rowH - 2, () -> { UiStyle.click(); WarBannerScreen.ask("formation", "", id, 0, 0, false); });
            fy += rowH;
        }
        // Who the order is for.
        int rx = x + colW + UiStyle.S2, rw = w - colW - UiStyle.S2;
        UiStyle.heading(g, font, "Order for", rx, top, rw);
        ListTag cos = c.getList("companies", Tag.TAG_COMPOUND);
        boolean known = forCompany.isEmpty();
        for (int i = 0; i < cos.size(); i++) known |= cos.getCompound(i).getString("id").equals(forCompany);
        if (!known) forCompany = "";
        int cx = rx, cy = top + 12, cw = Math.max(90, Math.min(140, (rw - 4) / Math.max(1, Math.min(4, cos.size() + 1)) - 2));
        cx = chipButton(s, g, font, "The whole army", "", cx, cy, cw, mx, my, "Every company at once (the leader's order).");
        for (int i = 0; i < cos.size(); i++) {
            CompoundTag k = cos.getCompound(i);
            if (cx + cw > rx + rw) { cx = rx; cy += 22; }
            if (cy > top + 12 + 22 * 2) break;
            String tip = k.getString("name") + (k.getString("captain").isEmpty() ? ", no sergeant" : ", led by " + k.getString("captain")) + ": "
                + k.getInt("men") + " of " + k.getInt("start") + " standing, morale " + k.getInt("morale") + ", discipline " + k.getInt("discipline")
                + (k.getString("duty").isEmpty() ? "; under the army's order" : "; its own duty: " + k.getString("duty"))
                + (k.getBoolean("refused") ? ". It refused the last order." : ".");
            int was = cx;
            cx = chipButton(s, g, font, k.getString("name"), k.getString("id"), cx, cy, cw, mx, my, tip);
            UiStyle.bar(g, was + 3, cy + 15, cw - 6, 2, k.getInt("morale") / 100F, UiStyle.levelFill(k.getInt("morale"), 60, 35));
            if (k.getBoolean("refused")) g.drawString(font, "✕", was + cw - 9, cy + 4, UiStyle.DANGER, false);
        }
        // The orders, by group.
        ListTag orders = c.getList("orders", Tag.TAG_COMPOUND);
        int oy = cy + 24, bw = Math.max(70, (rw - 6) / 4);
        for (String[] grp : GROUPS) {
            UiStyle.heading(g, font, grp[1], rx, oy, rw);
            oy += 11;
            int n = 0;
            for (int i = 0; i < orders.size(); i++) {
                CompoundTag o = orders.getCompound(i);
                if (!o.getString("group").equals(grp[0])) continue;
                int bx = rx + (n % 4) * (bw + 2), by = oy + (n / 4) * 18;
                n++;
                if (by + 16 > y + h - 30) continue;
                String why = o.getString("why");
                boolean ok = why.isEmpty();
                boolean over = WarBannerScreen.in(mx, my, bx, by, bw, 16);
                boolean standing = o.getString("id").equals(c.getString("battle")) || o.getString("id").equals(c.getString("siege"));
                UiStyle.button(g, font, o.getString("words"), bx, by, bw, 16, UiStyle.State.of(ok, standing, over));
                if (o.getInt("abhorrent") > 0) g.fill(bx + 1, by + 14, bx + bw - 1, by + 15, o.getInt("abhorrent") >= 3 ? UiStyle.DANGER_FILL : UiStyle.WARNING_FILL);
                if (over) s.tip(o.getString("words") + ": " + o.getString("does") + "."
                    + (o.getInt("abhorrent") >= 3 ? " An atrocity: the region will not forget it, and some soldiers will refuse or desert." : o.getInt("abhorrent") > 0 ? " Plunder: the region thinks the worse of it." : "")
                    + (o.getInt("danger") >= 3 ? " Dangerous: a shaken company will not go." : "")
                    + (o.getBoolean("section") ? " On " + secWords(c, section) + "." : "")
                    + (ok ? "" : " Not now: " + why));
                final String id = o.getString("id");
                final boolean sec = o.getBoolean("section");
                if (ok) s.zone(bx, by, bw, 16, () -> { UiStyle.click(); WarBannerScreen.ask("command", forCompany, sec ? id + "|" + section : id, 0, 0, false); });
            }
            oy += ((n + 3) / 4) * 18 + 3;
        }
        // The stretch of wall, and the places.
        int sy = y + h - 26;
        g.drawString(font, "Wall:", rx, sy + 4, UiStyle.TEXT_MUTED, false);
        ListTag secs = c.getList("sections", Tag.TAG_STRING);
        int sx = rx + 30, sw = Math.max(40, (rw - 30 - 4 * 2 - 190) / Math.max(1, secs.size()));
        for (int i = 0; i < secs.size(); i++) {
            String[] p = secs.getString(i).split("\\|", 2);
            boolean on = p[0].equals(section), over = WarBannerScreen.in(mx, my, sx, sy, sw, 14);
            UiStyle.button(g, font, shortSec(p[0]), sx, sy, sw, 14, UiStyle.State.of(true, on, over));
            if (over) s.tip("Lay the wall orders on " + (p.length > 1 ? p[1].toLowerCase(java.util.Locale.ROOT) : p[0]) + ".");
            final String id = p[0];
            s.zone(sx, sy, sw, 14, () -> section = id);
            sx += sw + 2;
        }
        int px = rx + rw - 186;
        placeButton(s, g, font, "Rally point…", "REGROUP", px, sy, 90, mx, my, field, "Set the rally point on the Field map: the army falls back to it in good order.");
        placeButton(s, g, font, "Camp here…", "GUARD_CAMP", px + 94, sy, 90, mx, my, field, "Pick the camp on the Field map: the company stands to there.");
    }

    static int chipButton(WarBannerScreen s, GuiGraphics g, Font font, String label, String id, int x, int y, int w, int mx, int my, String tip) {
        boolean on = forCompany.equals(id), over = WarBannerScreen.in(mx, my, x, y, w, 18);
        UiStyle.button(g, font, label, x, y, w, 18, UiStyle.State.of(true, on, over));
        if (over) s.tip(tip);
        s.zone(x, y, w, 18, () -> forCompany = id);
        return x + w + 2;
    }

    static void placeButton(WarBannerScreen s, GuiGraphics g, Font font, String label, String order, int x, int y, int w, int mx, int my, boolean ok, String tip) {
        boolean over = WarBannerScreen.in(mx, my, x, y, w, 14);
        UiStyle.button(g, font, label, x, y, w, 14, UiStyle.State.of(ok, false, over));
        if (over) s.tip(ok ? tip : "No army in the field.");
        if (ok) s.zone(x, y, w, 14, () -> s.armCommand(order, forCompany));
    }

    static String shortSec(String id) {
        return switch (id) {
            case "GATE" -> "Gate";
            case "LEFT" -> "Left";
            case "FAR_LEFT" -> "Far left";
            case "RIGHT" -> "Right";
            case "FAR_RIGHT" -> "Far right";
            default -> id;
        };
    }

    static String secWords(CompoundTag c, String id) {
        ListTag secs = c.getList("sections", Tag.TAG_STRING);
        for (int i = 0; i < secs.size(); i++) {
            String[] p = secs.getString(i).split("\\|", 2);
            if (p[0].equals(id) && p.length > 1) return p[1].toLowerCase(java.util.Locale.ROOT);
        }
        return id.toLowerCase(java.util.Locale.ROOT);
    }

    static String orderWords(CompoundTag c, String id) {
        ListTag orders = c.getList("orders", Tag.TAG_COMPOUND);
        for (int i = 0; i < orders.size(); i++) if (orders.getCompound(i).getString("id").equals(id)) return orders.getCompound(i).getString("words").toLowerCase(java.util.Locale.ROOT);
        return id.toLowerCase(java.util.Locale.ROOT);
    }

    static String stage(String s) {
        return switch (s) {
            case "NOTICE" -> "War declared";
            case "MUSTER" -> "Mustering";
            case "MARCH", "SIEGE_MARCH" -> "On the march";
            case "SIEGE_CAMP" -> "Before the wall";
            case "PACK" -> "Packing up the engines";
            case "ASSAULT" -> "The assault";
            case "HOME" -> "Marching home";
            case "AFTER", "DONE" -> "After the battle";
            default -> s.isEmpty() ? "In the field" : s.charAt(0) + s.substring(1).toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
        };
    }

    // ------------------------------------------------------------------ the pay chest

    static void chest(WarBannerScreen s, GuiGraphics g, Font font, CompoundTag data, int x, int y, int w, int h, int mx, int my) {
        CompoundTag t = data.getCompound("chest");
        if (!t.contains("town")) {
            UiStyle.empty(g, font, "No war chest", "Lead a town, or fight for one: its war chest, its army's pay and the bill for a muster show here.", x, y, w, h);
            return;
        }
        boolean leader = t.getBoolean("leader");
        int cx = x;
        cx += UiStyle.chip(g, font, "War chest " + UiStyle.coins(t.getInt("chest")), cx, y, 0xFF8A6D1E) + 4;
        cx += UiStyle.chip(g, font, "Treasury " + UiStyle.coins(t.getInt("treasury")), cx, y, 0xFF5D6B7A) + 4;
        int burn = t.getInt("burn"), left = t.getInt("daysLeft");
        cx += UiStyle.chip(g, font, "Burn " + UiStyle.coins(burn) + "/day", cx, y, burn > 0 ? 0xFFB5482F : 0xFF6E8E5A) + 4;
        if (left >= 0) cx += UiStyle.chip(g, font, left + (left == 1 ? " day left" : " days left"), cx, y, left < 3 ? 0xFFB5482F : left < 7 ? 0xFFD39B2A : 0xFF4E9A3A) + 4;
        if (t.getInt("levy") > 0) cx += UiStyle.chip(g, font, "Levy " + t.getInt("levy") + "c/head", cx, y, 0xFF4A82C8) + 4;
        if (t.getInt("arrears") > 0) UiStyle.badge(g, font, "UNPAID " + t.getInt("arrears") + "d", cx, y + 1, UiStyle.DANGER_FILL);
        int colW = w / 2 - 4, ly = y + 16;
        // The forecast.
        UiStyle.heading(g, font, "Forecast: the chest and treasury, ten days on", x, ly, colW);
        ListTag fc = t.getList("forecast", Tag.TAG_INT);
        int[] vals = new int[fc.size()];
        for (int i = 0; i < vals.length; i++) vals[i] = fc.getInt(i);
        UiStyle.lineChart(g, font, x, ly + 12, colW, 54, vals, burn > 0 && vals.length > 0 && vals[vals.length - 1] <= 0 ? UiStyle.DANGER_FILL : UiStyle.INFO_FILL);
        int wy = ly + 72;
        UiStyle.heading(g, font, t.getBoolean("field") ? "The army in the field" : "The bill, to muster", x, wy, colW);
        wy += 12;
        ListTag words = t.getList("words", Tag.TAG_STRING);
        for (int i = 0; i < words.size() && wy < y + h - 10; i++) {
            String line = words.getString(i);
            int ink = line.startsWith("UNPAID") || line.startsWith("HUNGRY") || line.startsWith("At this rate") ? UiStyle.DANGER : i == 0 ? UiStyle.TEXT : UiStyle.TEXT_MUTED;
            for (net.minecraft.util.FormattedCharSequence seq : font.split(net.minecraft.network.chat.Component.literal(line), colW - 4)) {
                if (wy >= y + h - 10) break;
                g.drawString(font, seq, x, wy, ink, false);
                wy += 10;
            }
            wy += 2;
        }
        // The right: the bill as figures (or the army's), the war's spending, the levers.
        int rx = x + colW + 8, ry = ly;
        UiStyle.heading(g, font, "Day by day", rx, ry, colW);
        ry += 12;
        List<String[]> rows = new ArrayList<>();
        if (t.getBoolean("field")) {
            rows.add(new String[]{ "Wages", UiStyle.coins(t.getInt("wages")) + "/day" });
            if (t.getInt("mercs") > 0) rows.add(new String[]{ "Sellswords", t.getInt("mercs") + " at " + UiStyle.coins(t.getInt("mercWage")) });
            rows.add(new String[]{ "Mouths", t.getInt("mouths") + ", " + t.getInt("carried") + " rations carried" });
            rows.add(new String[]{ "Bread bought", UiStyle.coins(t.getInt("foodDay")) + "/day when the carts run dry" });
            if (t.getInt("labour") > 0) rows.add(new String[]{ "Work lost", UiStyle.coins(t.getInt("labour")) + "/day" });
        } else {
            rows.add(new String[]{ "Soldiers", t.getInt("billSize") + " (the most it can field: " + t.getInt("billMost") + ")" });
            rows.add(new String[]{ "Wages", UiStyle.coins(t.getInt("billWages")) + "/day" });
            rows.add(new String[]{ "To equip", UiStyle.coins(t.getInt("billKit")) });
            rows.add(new String[]{ "Food", UiStyle.coins(t.getInt("billFood")) + "/day" });
            if (t.getInt("billLabour") > 0) rows.add(new String[]{ "Work lost", UiStyle.coins(t.getInt("billLabour")) + "/day" });
        }
        if (t.getInt("standing") > 0) rows.add(new String[]{ "Standing army", t.getInt("standing") + " at " + UiStyle.coins(t.getInt("standingUpkeep")) + "/day" });
        rows.add(new String[]{ "Spent so far", "pay " + UiStyle.coins(t.getInt("spentWages")) + ", kit " + UiStyle.coins(t.getInt("spentKit")) + ", bread "
            + UiStyle.coins(t.getInt("spentFood")) + ", hire " + UiStyle.coins(t.getInt("spentMercs")) });
        if (t.getInt("plunder") > 0) rows.add(new String[]{ "Plunder taken", UiStyle.coins(t.getInt("plunder")) + " worth" });
        for (String[] r : rows) {
            g.drawString(font, r[0], rx, ry, UiStyle.TEXT_MUTED, false);
            UiStyle.text(g, font, r[1], rx + 78, ry, colW - 80, UiStyle.TEXT);
            ry += 11;
        }
        ry += 4;
        UiStyle.heading(g, font, leader ? "Levers" : "Levers (the leader's)", rx, ry, colW);
        ry += 12;
        int bw = (colW - 6) / 4;
        ry = lever(s, g, font, rx, ry, bw, mx, my, leader, "Set aside", new String[][]{ { "+50c", "fund", "50" }, { "+250c", "fund", "250" }, { "+1000c", "fund", "1000" },
            { "Release", "fund", "-1000000" } }, "Coin earmarked out of the treasury for the war: wages come out of it first.");
        int levy = t.getInt("levy");
        ry = lever(s, g, font, rx, ry, bw, mx, my, leader, "Levy " + levy + "c", new String[][]{ { "−", "levy", Integer.toString(levy - 1) }, { "+", "levy", Integer.toString(levy + 1) },
            { "None", "levy", "0" } }, "A militia levy: so much a head a day out of every grown folk's purse into the war chest, while the town is at war.");
        int muster = t.getInt("muster"), most = t.getInt("most");
        ry = lever(s, g, font, rx, ry, bw, mx, my, leader, "Muster " + (muster <= 0 ? "all" : muster), new String[][]{
            { "−5", "muster", Integer.toString(Math.max(1, (muster <= 0 ? most : muster) - 5)) }, { "+5", "muster", Integer.toString(Math.min(most, (muster <= 0 ? most : muster) + 5)) },
            { "All", "muster", "0" } }, "How many march: fewer cost less and leave more hands at home. The town can field " + most + ".");
        ry = lever(s, g, font, rx, ry, bw, mx, my, leader && t.getBoolean("field"), "Sellswords", new String[][]{ { "Hire 3", "hire", "3" }, { "Hire 10", "hire", "10" } },
            "Guards hired out of a neutral town: three days' pay each up front, then dearer than our own by the day, and paid first.");
        boolean own = t.getBoolean("ownPurse");
        ry = lever(s, g, font, rx, ry, bw, mx, my, leader, "Your purse", new String[][]{ { own ? "Stop" : "Pay from it", "purse", own ? "off" : "on" } },
            "Pay the army out of your own purse first (then the chest, then the treasury).");
        if (t.getInt("veterans") > 0) lever(s, g, font, rx, ry, bw, mx, my, leader, t.getInt("veterans") + " veterans", new String[][]{ { "Pay off", "veterans", "pay" },
            { "Keep on", "veterans", "keep" } }, "Home from the war: a bounty of two days' pay each and back to their trades, or kept on as a standing army at half pay a day.");
    }

    static int lever(WarBannerScreen s, GuiGraphics g, Font font, int x, int y, int bw, int mx, int my, boolean ok, String label, String[][] buttons, String tip) {
        g.drawString(font, UiStyle.clip(font, label, bw - 2), x, y + 3, ok ? UiStyle.TEXT : UiStyle.TEXT_DISABLED, false);
        if (WarBannerScreen.in(mx, my, x, y, bw, 14)) s.tip(tip);
        for (int i = 0; i < buttons.length; i++) {
            int bx = x + (i + 1) * (bw + 2);
            boolean over = WarBannerScreen.in(mx, my, bx, y, bw, 14);
            UiStyle.button(g, font, buttons[i][0], bx, y, bw, 14, UiStyle.State.of(ok, false, over));
            if (over) s.tip(ok ? tip : "Only the town's leader sets the war chest's levers.");
            final String[] b = buttons[i];
            if (ok) s.zone(bx, y, bw, 14, () -> { UiStyle.click(); WarBannerScreen.ask(b[1], "", b[2], 0, 0, false); });
        }
        return y + 16;
    }

    @Nullable
    static String armedWords(@Nullable String order) {
        if (order == null) return null;
        return order.equals("REGROUP") ? "the rally point" : order.equals("GUARD_CAMP") ? "the camp" : order.toLowerCase(java.util.Locale.ROOT);
    }
}
