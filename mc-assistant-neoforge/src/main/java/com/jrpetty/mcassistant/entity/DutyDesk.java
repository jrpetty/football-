package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.MayorDutyConfig;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * [mayorduty] The desk's four tabs for the job (MayorDesk delegates to these): Today (the order of the day, the approval's
 * trend and its reasons, and the "while you were away" box), Duties (the week's calendar, the budget, surgery's queue, the
 * inspections, neglect), Problems (each trouble's steps, deadline, how bad it has got and what can be done), and Record
 * (what was decided, by whom, and how it landed).
 */
final class DutyDesk {

    private DutyDesk() {}

    static final String[][] TABS = { { "today", "Today" }, { "duties", "Duties" }, { "problems", "Problems" }, { "record", "Record" } };

    static boolean ours(String tab) {
        for (String[] t : TABS) if (t[0].equals(tab)) return true;
        return false;
    }

    static void build(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page, String tab) {
        switch (tab) {
            case "duties" -> duties(level, p, v, page);
            case "problems" -> problems(level, p, v, page);
            case "record" -> record(level, p, v, page);
            default -> today(level, p, v, page);
        }
    }

    // ------------------------------------------------------------------ Today

    static void today(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        long day = Civics.day(level);
        TownHall.hint(p, page, "mayor.duty", "Each morning the town puts a few things on your desk. Decide them before their day is out; "
            + "leave them and they lapse, or the steward decides for you (and the town notices). The Duties and Problems tabs have the rest of the job.");
        ListTag away = DutyBook.list(id, "away");
        if (!away.isEmpty()) {
            List<String> lines = new ArrayList<>();
            for (int i = Math.max(0, away.size() - 10); i < away.size(); i++) lines.add(away.getString(i));
            if (away.size() > 10) lines.add(0, "(and " + (away.size() - 10) + " earlier)");
            page.box("While you were away", lines, 2);
            page.buttons().button("Noted", "noted", null);
        }
        approval(page, id, day);
        List<CompoundTag> items = Docket.open(id);
        page.heading("The order of the day · day " + day);
        if (!MayorDutyConfig.docket()) page.text("The world has the docket turned off.", 4);
        if (items.isEmpty()) page.text("Nothing on the desk. The steward has made tea; it's gone cold waiting.", 4);
        for (CompoundTag c : items) {
            Docket.Kind k = Docket.kind(c);
            long due = c.getLong("due");
            String when = due <= day ? "today" : due == day + 1 ? "by tomorrow" : "by day " + due;
            LifePage.Row row = page.row(new ItemStack(k.icon), c.getString("title"), k.label + " · " + c.getString("sub"), when);
            List<Docket.Option> opts = Docket.options(level, p, id, c);
            List<String> does = new ArrayList<>();
            for (Docket.Option o : opts) {
                row.button(o.label(), "dk", LifePage.args("id", c.getInt("id"), "o", o.key()), o.ok(), o.why());
                does.add(o.label() + ": " + o.does());
            }
            page.text(String.join("  ·  ", does), 4);
        }
        List<CompoundTag> tr = Troubles.open(id);
        if (!tr.isEmpty()) {
            page.heading("Troubles on");
            for (CompoundTag t : tr) page.row(new ItemStack(Troubles.kind(t).icon), MayorDesk.capital(t.getString("what")), Troubles.progress(t) + "; till day "
                + t.getLong("due"), "").button("See it", "tab", LifePage.args("tab", "problems"));
        }
    }

    static void approval(LifePage page, UUID id, long day) {
        int appr = PlayerLeader.approval(id), trend = DutyBook.trend(id, day);
        page.bar("Approval", appr / 100.0, appr + "%" + (trend == 0 ? "" : trend > 0 ? "  (+" + trend + " this week)" : "  (" + trend + " this week)"));
        ListTag t = DutyBook.list(id, "trend");
        List<String> why = new ArrayList<>();
        for (int i = t.size() - 1; i >= 0 && why.size() < 4; i--) {
            CompoundTag e = t.getCompound(i);
            if (day - e.getLong("day") > 6) break;
            why.add(e.getString("why") + " " + (e.getInt("d") > 0 ? "+" : "") + e.getInt("d"));
        }
        if (!why.isEmpty()) page.text("Lately: " + String.join("; ", why) + ".", trend >= 0 ? 1 : 3);
        if (appr < PlayerLeader.RECALL_AT + 10) page.text("Under " + PlayerLeader.RECALL_AT + "%, the town calls a recall vote.", 3);
    }

    // ------------------------------------------------------------------ Duties

    static void duties(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        long day = Civics.day(level);
        page.heading("This week's duties · week " + Duties.week(day));
        page.text("Done, they build approval and influence; missed, the town notices. " + MayorDesk.capital(Duties.meeting(id))
            + " is on the fourth day of the week, surgery on the second morning.", 4);
        for (String[] c : Duties.calendar(level, id)) {
            Duties.Duty d = Duties.Duty.valueOf(c[0]);
            String st = c[3];
            ItemStack icon = new ItemStack(st.equals(Duties.DONE) ? Items.LIME_DYE : st.equals(Duties.MISSED) ? Items.RED_DYE : st.equals("now") ? Items.CLOCK
                : st.equals(Duties.NA) ? Items.GRAY_DYE : Items.YELLOW_DYE);
            LifePage.Row row = page.row(icon, c[1], c[2] + where(level, id, d), st);
            boolean open = !st.equals(Duties.DONE) && !st.equals(Duties.NA);
            switch (d) {
                case COUNCIL -> { if (open) row.button("Chair it", "chair", null, Duties.councilNow(level, id) && Hustings.atTheBoard(id, p),
                    Duties.councilNow(level, id) ? "Walk to the hall first" : "It sits on the fourth day, from the afternoon"); }
                case WATCH, STORES, WALLS -> {
                    if (open && Duties.site(level, id, d) != null) {
                        boolean near = p.blockPosition().closerThan(Duties.site(level, id, d), 16);
                        row.button("Inspect", "inspect", LifePage.args("d", d.name()), near, "Walk there first");
                    }
                }
                default -> { }
            }
        }
        // Surgery's queue.
        ListTag q = Duties.queue(id);
        if (!q.isEmpty()) {
            page.heading("Surgery: waiting to see you");
            boolean now = Duties.surgeryNow(level), here = Hustings.atTheBoard(id, p);
            for (Tag x : q) {
                if (!(x instanceof CompoundTag c)) continue;
                LifePage.Row r = page.row(new ItemStack(Items.PLAYER_HEAD), c.getString("n"), "About " + c.getString("about") + ".", c.getBoolean("heard") ? "heard" : "waiting");
                if (!c.getBoolean("heard")) {
                    String why = !now ? "Surgery is the second morning of the week" : "Walk to the hall first";
                    r.button("Hear them out", "hear", LifePage.args("who", c.getString("f"), "how", "listen"), now && here, why)
                        .button("Pass to the steward", "hear", LifePage.args("who", c.getString("f"), "how", "steward"), now && here, why);
                }
            }
        }
        budget(level, p, v, page);
        int n = MayorDuty.neglect(id), at = MayorDutyConfig.neglectRecall();
        page.heading("Neglect");
        page.bar("Left undone", Math.min(1.0, n / (double) at), n + " (a recall petition at " + at + ")");
        page.text("A point for each thing ignored or missed, two for a trouble let run. Doing the job works it off.", 4);
    }

    static String where(ServerLevel level, UUID id, Duties.Duty d) {
        return switch (d) {
            case COUNCIL, SURGERY -> " · at the hall";
            case WATCH, STORES, WALLS -> {
                net.minecraft.core.BlockPos at = Duties.site(level, id, d);
                yield at == null ? " · nothing to inspect yet" : " · at " + at.getX() + ", " + at.getZ();
            }
            case FAIR -> " · the town's market on market day, or a neighbour's town";
            default -> "";
        };
    }

    /** [services] The week's budget: the six departments in brief, and the Services page for the rest. */
    static void budget(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        int[] d = Appropriations.draft(id);
        int[] r = Appropriations.week(id, d);
        page.heading("The week's budget");
        page.text("Coming in about " + r[0] + " a week after wages; the services " + r[1] + (r[2] > 0 ? ", sick pay " + r[2] : "") + ". The treasury holds "
            + Ledger.coins(id) + ". " + (r[3] < 0 ? "Short by " + (-r[3]) + " a week: " + Appropriations.taxLine(id, -r[3]) + "." : "It balances, with " + r[3] + " to spare."),
            r[3] < 0 ? 3 : 0);
        for (Appropriations.Dept x : Appropriations.Dept.values()) {
            int need = Appropriations.need(id, x);
            if (need <= 0 && d[x.ordinal()] <= 0) continue;
            double lvl = Appropriations.level(id, x);
            page.bar(x.cap, Math.min(1.0, lvl / ServicesMath.MOST), d[x.ordinal()] + " of " + need + " a week · " + Math.round(lvl * 100) + "%");
        }
        page.buttons().button("The Services page: set each department", "go", LifePage.args("p", "services")).primary()
            .button("Set the budget as drafted", "setbudget", null);
        if (DutyBook.book(id).getBoolean("dry")) page.text("This morning the treasury couldn't pay every department its day.", 3);
    }

    // ------------------------------------------------------------------ Problems

    static void problems(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        long day = Civics.day(level);
        List<CompoundTag> open = Troubles.open(id);
        page.heading("The town's troubles");
        if (open.isEmpty()) page.text("None just now. It won't last, but enjoy it.", 4);
        for (CompoundTag t : open) {
            Troubles.Kind k = Troubles.kind(t);
            long due = t.getLong("due");
            page.row(new ItemStack(k.icon), MayorDesk.capital(t.getString("what")), "Began day " + t.getLong("start") + ". Till day " + due + " ("
                + Math.max(0, due - day) + (due - day == 1 ? " day" : " days") + " left).", "stage " + t.getInt("stage") + " of 3");
            List<String[]> steps = Troubles.steps(t);
            int done = 0;
            for (String[] s : steps) if (s[2].equals("1")) done++;
            page.bar("Steps", steps.isEmpty() ? 0 : done / (double) steps.size(), Troubles.progress(t));
            int n = 1;
            for (String[] s : steps) page.row(new ItemStack(s[2].equals("1") ? Items.LIME_DYE : Items.GRAY_DYE), n++ + ". " + s[1], "", s[2].equals("1") ? "done" : "");
            if (t.getInt("stage") > 0) page.text(worse(k, t.getInt("stage")), 3);
            for (Troubles.Act a : Troubles.acts(level, p, id, t)) {
                page.row(null, a.label(), a.does(), "").button(a.label(), "tr", LifePage.args("id", t.getInt("id"), "k", a.key()), a.ok(), a.why());
            }
        }
        List<CompoundTag> shut = Troubles.closed(id);
        if (!shut.isEmpty()) {
            page.heading("Lately settled");
            for (int i = shut.size() - 1; i >= Math.max(0, shut.size() - 4); i--) {
                CompoundTag t = shut.get(i);
                boolean ok = t.getString("state").equals("solved");
                page.row(new ItemStack(ok ? Items.LIME_DYE : Items.RED_DYE), MayorDesk.capital(Troubles.kind(t).words) + (ok ? ": put right" : ": let run"),
                    t.getString("how").isEmpty() ? "Day " + t.getLong("end") : MayorDesk.capital(t.getString("how")) + ", day " + t.getLong("end"), "");
            }
        }
    }

    static String worse(Troubles.Kind k, int stage) {
        return switch (k) {
            case FAMINE -> "Getting worse: thinner rations, shorter tempers.";
            case STRIKE -> stage >= 2 ? "Getting worse: others have come out with them." : "Getting worse: the work's piling up.";
            case SICKNESS -> "Getting worse: it's going round the houses.";
            case FEUD -> "Getting worse: words in the street, and worse to come.";
            case BANDITS -> "Getting worse: the traders are staying away.";
            default -> "Getting worse, stage " + stage + " of 3: the town is losing patience.";
        };
    }

    // ------------------------------------------------------------------ Record

    static void record(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page) {
        UUID id = v.id();
        long day = Civics.day(level);
        CompoundTag b = DutyBook.book(id);
        page.heading("The record");
        page.text(b.getInt("worked") + " things seen to in office; " + b.getInt("stewarded") + " left to the steward; " + b.getInt("solved")
            + " troubles put right. A reputation of " + MayorDuty.repute(id, p.getUUID()) + " carried to the next election.", 0);
        approval(page, id, day);
        ListTag r = DutyBook.list(id, "record");
        for (int i = r.size() - 1; i >= Math.max(0, r.size() - 20); i--) {
            CompoundTag e = r.getCompound(i);
            int d = e.getInt("d");
            ItemStack icon = new ItemStack(d > 0 ? Items.LIME_DYE : d < 0 ? Items.RED_DYE : Items.PAPER);
            page.row(icon, e.getString("what"), "Day " + e.getLong("day") + " · " + e.getString("by") + " · " + e.getString("landed"), d == 0 ? "" : (d > 0 ? "+" : "") + d);
        }
        if (r.isEmpty()) page.text("Nothing decided yet. The ink's still wet on the oath.", 4);
    }

    // ------------------------------------------------------------------ the buttons

    @Nullable
    static String act(ServerLevel level, ServerPlayer p, Villages.Village v, String action, CompoundTag args) {
        UUID id = v.id();
        switch (action) {
            case "dk" -> { return Docket.decide(level, p, v, MayorDesk.num(args, "id"), args.getString("o")); }
            case "tr" -> { return Troubles.act(level, p, v, MayorDesk.num(args, "id"), args.getString("k")); }
            case "chair" -> { return Duties.chair(level, p, v); }
            case "budget" -> { return Appropriations.nudge(id, Appropriations.Dept.values()[Math.max(0, Math.min(Appropriations.N - 1,
                MayorDesk.num(args, "line")))], MayorDesk.num(args, "by")); }
            case "setbudget" -> { return Appropriations.setBudget(level, p, v); }
            case "go" -> { PlayerLife.open(p, args.getString("p"), null); return "#open:"; }
            case "hear" -> {
                try { return Duties.hear(level, p, v, UUID.fromString(args.getString("who")), args.getString("how")); }
                catch (IllegalArgumentException e) { return "!Choose someone."; }
            }
            case "inspect" -> {
                try { return Duties.inspect(level, p, v, Duties.Duty.valueOf(args.getString("d").toUpperCase(Locale.ROOT))); }
                catch (IllegalArgumentException e) { return "!Inspect what?"; }
            }
            case "noted" -> { MayorDuty.noted(id); return "Noted."; }
            default -> { return null; }
        }
    }
}
