package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.Appropriations.Dept;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.nbt.CompoundTag;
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
 * [services] The Services page ("services"): what the taxes buy. Three tabs: <b>Departments</b> (each department's need
 * against what is paid for, as a gauge with its trend, and what that buys in the town today; the leader's sliders and what a
 * change would cost in tax), <b>Policies</b> (sick pay, the school and the tavern shut, each priced before it is chosen and
 * set against its estimate after; and the winter sickness), and <b>Accounts</b> (the week as voted against the week as
 * spent, and what came of it). From the Town Hall, the town's page, and the Mayor's desk. Anybody in the town may look;
 * only the leader changes anything.
 */
public final class ServicesPage implements PlayerLife.Page {

    static final String[][] TABS = { { "depts", "Departments" }, { "policies", "Policies" }, { "accounts", "Accounts" } };

    @Override
    public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        UUID led = PlayerLeader.townLedBy(p.getUUID());
        if (led != null && Villages.get(led) != null && v == null) v = Villages.get(led);
        if (v == null) {
            LifePage page = new LifePage("services", "The town's services", "No town near: walk into one", p.registryAccess());
            page.text("A town's taxes buy its watch, its healers, its school, its lamps, its repairs and its relief. Walk into one to see its books.", 4);
            return page;
        }
        UUID id = v.id();
        boolean mine = PlayerLeader.leads(id, p.getUUID());
        String tab = c.tab.isEmpty() ? "depts" : c.tab;
        int[] voted = Appropriations.votedAll(id);
        int[] r = Appropriations.week(id, voted);
        LifePage page = new LifePage("services", "Services · " + Villages.name(id), r[1] + " a week on the town's services; "
            + (r[3] < 0 ? "short " + (-r[3]) + " a week" : "balanced, " + r[3] + " to spare"), p.registryAccess());
        for (String[] t : TABS) page.tab(t[0], t[1], t[0].equals(tab));
        TownHall.hint(p, page, "services.page", "Each department has a need, reckoned each morning from the town as it is, and an appropriation, voted "
            + "each week. The bar is what is paid for; the dark mark is the need. Short of it, the town feels it: crime, long illnesses, dark "
            + "streets, buildings falling behind, the poor going short. Well over it, the coin is wasted and the thrifty grumble.");
        switch (tab) {
            case "policies" -> policies(level, p, v, page, mine);
            case "accounts" -> accounts(level, v, page);
            default -> departments(level, p, v, page, mine);
        }
        return page;
    }

    // ------------------------------------------------------------------ Departments

    static void departments(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page, boolean mine) {
        UUID id = v.id();
        long day = Civics.day(level);
        int[] voted = Appropriations.votedAll(id), draft = mine ? Appropriations.draft(id) : voted;
        int[] r = Appropriations.week(id, voted);
        List<String> week = new ArrayList<>();
        week.add(Appropriations.inKnown(id) ? "Coming in: about " + r[0] + " a week, after wages."
            : "Coming in: not known yet (a few mornings' books needed); the treasury could spare about " + r[0] + " a week.");
        week.add("The services: " + r[1] + " a week" + (r[2] > 0 ? "; sick pay " + r[2] + " last week" : "") + ".");
        week.add(r[3] < 0 ? "Short by " + (-r[3]) + " a week: " + Appropriations.taxLine(id, -r[3]) + "." : "It balances, with " + r[3] + " a week to spare.");
        week.add("The treasury holds " + Ledger.coins(id) + ".");
        String by = Appropriations.book(id).getString("by");
        week.add(Appropriations.set(id) ? "Voted by " + by + " on day " + (Appropriations.book(id).getLong("on") + 1) + "." : "Not yet voted: each department has its need.");
        page.box("The week", week, r[3] < 0 ? 3 : 1);
        if (Appropriations.book(id).getBoolean("short")) page.text("This morning the treasury could not pay every department its day; their levels fall with it.", 3);
        page.heading("The departments");
        for (Dept d : Dept.values()) {
            int need = Appropriations.need(id, d), vo = voted[d.ordinal()], dr = draft[d.ordinal()];
            double lvl = Appropriations.level(id, d);
            double scale = Math.max(1, Math.max(need, Math.max(vo, dr)) * 1.3);
            int colour = need <= 0 ? 0 : lvl < 0.6 ? 3 : lvl < 0.9 ? 2 : lvl > 1.1 ? 4 : 1;
            String right = need <= 0 ? "nothing needed yet" : vo + " of " + need + " a week · " + Math.round(lvl * 100) + "%";
            List<String> lines = outcomes(level, id, d, day);
            lines.add("Spent the last seven days: " + Appropriations.spentWeek(id, d) + ".");
            page.gauge(new ItemStack(d.icon), d.cap, need / scale, (mine ? dr : vo) / scale, Appropriations.trend(id, d), right, lines, colour);
            if (mine) {
                LifePage.Row row = page.row(null, dr == vo ? "Drafted as voted" : "Drafted: " + dr + " a week (" + (dr > vo ? "+" : "") + (dr - vo) + ")",
                    need > 0 ? "A step is a tenth of its need, " + Math.max(1, Math.round(Math.max(need, 7) * Appropriations.STEP)) + " a week" : "", "");
                row.button("Less", "nudge", LifePage.args("d", d.name(), "by", -1), dr > 0, "Nothing to cut").shift()
                    .button("More", "nudge", LifePage.args("d", d.name(), "by", 1));
            }
        }
        if (mine) {
            int[] w = Appropriations.week(id, draft);
            int dAll = 0, vAll = 0;
            for (int i = 0; i < draft.length; i++) { dAll += draft[i]; vAll += voted[i]; }
            List<String> est = new ArrayList<>();
            est.add("The draft: " + dAll + " a week, " + (dAll >= vAll ? "+" : "") + (dAll - vAll) + " on what is voted.");
            est.add(w[3] < 0 ? "Set as drafted it " + Appropriations.taxLine(id, -w[3]) + "." : "Set as drafted it balances, with " + w[3] + " to spare.");
            est.add("Over need, the rest goes as bonuses to the same hands; the thrifty grumble at it. Under, the town feels it within days.");
            page.box("If you set it", est, w[3] < 0 ? 2 : 4);
            page.buttons().button("Set the week's budget", "setbudget", null).primary().button("Back to as voted", "reset", null, dAll != vAll, "Nothing changed");
        } else if (PlayerLeader.leaderId(id) == null) {
            page.text("The council votes the services at its weekly sitting, each party pulling toward its line. Urge it on Your say.", 4);
            page.buttons().button("Your say", "go", LifePage.args("p", "say"));
        }
    }

    /** What a department buys in the town today, in words. */
    static List<String> outcomes(ServerLevel level, UUID id, Dept d, long day) {
        List<String> out = new ArrayList<>();
        double lvl = Appropriations.level(id, d);
        switch (d) {
            case WATCH -> {
                int want = Appropriations.guardsWanted(id), paid = Appropriations.funded(id, d, want), have = Patrols.watch(id).size();
                if (want == 0) { out.add("No watch wanted yet."); break; }
                out.add(have + " on the watch; " + paid + " paid for of " + want + " the town's size wants.");
                int idle = Appropriations.idleGuards(id, have);
                if (idle > 0) out.add(idle + " stood down today for want of pay: fewer beats walked.");
                out.add("Temptation to crime: " + pct(Appropriations.crimeFactor(id)) + " of the usual.");
            }
            case HEALTH -> {
                int sick = Health.caughtThisWeek(id, day) + Grippe.casesThisWeek(id, day);
                if (Healers.ready(id)) out.add(Healers.healers(id).size() + " healers; " + Healers.wanted(id) + " posts paid for of " + Healers.wantedAt(Villages.headcount(id)) + ".");
                else out.add("No infirmary: the remedies alone.");
                out.add(sick + " fell ill this week; an illness runs " + pct(ServicesMath.illLength(lvl)) + " of its usual length.");
            }
            case SCHOOL -> {
                int pupils = Appropriations.pupils(id, day);
                if (!School.stands(id)) out.add("No schoolhouse yet.");
                else out.add(pupils + " pupils; " + Appropriations.paidMornings(id) + " of five mornings a week paid for"
                    + (Appropriations.shut(id, "school", day) ? "; shut by order just now" : "") + ".");
            }
            case STREETS -> {
                int posts = Lamplighter.postsKnown(id);
                if (posts > 0) out.add(Appropriations.lampsPaid(id, posts) + " of " + posts + " street lamps lit of a night"
                    + (Appropriations.darkLamps(id) > 0 ? "; " + Appropriations.darkLamps(id) + " dark last night" : "") + ".");
                else out.add("Lanterns burn day and night; the money goes on the brooms and the wells.");
                int sw = Sweepers.wantedAt(id);
                if (sw > 0) out.add(Sweepers.wanted(id) + " sweepers paid for of " + sw + ".");
            }
            case UPKEEP -> {
                int q = Appropriations.repairQueue(id), dis = Appropriations.disrepair(id);
                out.add(Appropriations.buildings(id) + " buildings; repairs waiting: about " + q + " building-weeks of wear"
                    + (dis > 0 ? "; " + dis + " in disrepair" : "") + ".");
            }
            case RELIEF -> {
                int[] nd = Appropriations.needy(id);
                int each = (int) Math.round(LabourMarket.livingWage(id) * Appropriations.reliefShare(id, LabourMarket.RELIEF_SHARE));
                out.add(nd[0] + " out of work, " + nd[1] + " poor; the relief pays " + each + " a day (" + pct(Math.min(ServicesMath.MOST, lvl)) + " of the usual rate).");
            }
        }
        return out;
    }

    static String pct(double x) {
        return Math.round(x * 100) + " in the hundred";
    }

    // ------------------------------------------------------------------ Policies

    static void policies(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page, boolean mine) {
        UUID id = v.id();
        long day = Civics.day(level);
        String title = Government.title(id);
        page.heading("The " + title + "'s policies");
        page.text("Each is priced before it is chosen, from the town as it is this morning, and set against what it actually cost after.", 4);
        // Sick pay.
        boolean on = Appropriations.sickPay(id);
        int est = Appropriations.sickPayEstimate(level, id);
        int balance = Appropriations.week(id, Appropriations.votedAll(id))[3];
        List<String> sp = new ArrayList<>();
        sp.add("Estimated cost: about " + est + " a week (" + Appropriations.sickWorkers(id).size() + " ill now, the week's new cases at the recent rate, half a day's wage a day each).");
        sp.add("Effect: the sick stay in bed instead of coughing at their work, so fewer catch it, and the thrifty grumble less than the sick do; "
            + "the work waits meanwhile.");
        sp.add("On the budget: " + (on ? "already in it." : balance - est < 0 ? Appropriations.taxLine(id, est - balance) + "." : "within what the treasury takes in."));
        if (on) sp.add("In force since day " + (Appropriations.book(id).getLong("since.sickpay") + 1) + ": " + Appropriations.rolled(id, "act.sickpay")
            + " paid the last seven days, against an estimate of " + Appropriations.book(id).getInt("est.sickpay") + " a week.");
        page.box("Sick pay" + (on ? " (in force)" : ""), sp, on ? 1 : 4);
        policyButtons(page, mine, "sickpay", on, "Pay sick pay", "Stop sick pay", title);
        // The school shut.
        if (School.stands(id)) {
            boolean shut = Appropriations.shut(id, "school", day);
            int pupils = Appropriations.pupils(id, day);
            List<String> sc = new ArrayList<>();
            sc.add("Estimated cost: no coin (the teacher is paid as before); " + pupils * 5 + " pupil-mornings of lessons lost a week.");
            sc.add("Effect: the children no longer pass the sickness round the classroom. Parents grumble if there is no sickness to excuse it.");
            page.box("The school shut" + (shut ? " (in force)" : ""), sc, shut ? 2 : 4);
            policyButtons(page, mine, "school", shut, "Shut the school", "Open the school", title);
        }
        // The tavern shut.
        if (Tavern.of(id) != null) {
            boolean shut = Appropriations.shut(id, "tavern", day);
            int lost = Appropriations.tavernEstimate(id);
            List<String> tv = new ArrayList<>();
            tv.add("Estimated cost: about " + lost + " a week of the tavern's takings, which go to the treasury.");
            tv.add("Effect: no evenings shared round the fire, so less sickness passed; the regulars take it badly, the devout rather well.");
            tv.add("On the budget: " + (balance - lost < 0 ? Appropriations.taxLine(id, lost - balance) + "." : "within what the treasury takes in."));
            if (shut) tv.add("Shut since day " + (Appropriations.book(id).getLong("since.tavern") + 1) + ": " + Appropriations.rolled(id, "tav")
                + " taken the last seven days, against " + Appropriations.book(id).getInt("est.tavern") + " a week before.");
            page.box("The tavern shut" + (shut ? " (in force)" : ""), tv, shut ? 2 : 4);
            policyButtons(page, mine, "tavern", shut, "Shut the tavern", "Open the tavern", title);
        }
        // The winter sickness.
        page.heading("The winter sickness");
        long[] g = Grippe.summary(id);
        if (g[0] == 1) {
            page.bar("Down with it now", Math.min(1.0, Grippe.sickShare(id) * 3), g[4] + " folk (" + Math.round(Grippe.sickShare(id) * 100) + "% of the town)");
            page.text("Going round since day " + (g[1] + 1) + ": " + g[2] + (g[2] == 1 ? " case" : " cases") + (g[3] > 0 ? ", " + g[3] + " of the old it was too much for" : "") + ".", 2);
            page.text("It goes by contact: at home, in the classroom, round the tavern's fire, at the bench, at the shared well, a little at the market. "
                + "Health well paid for makes it shorter and less catching; clean wells (the streets) help; so do closures and sick pay.", 4);
        } else {
            page.text(Seasons.season(id, day) == Seasons.Season.WINTER ? "Winter: the grippe comes in off the road most years about now. Nobody has it yet."
                : "Nothing going round. The grippe comes in winter, off the road, once or twice a year.", 4);
        }
    }

    static void policyButtons(LifePage page, boolean mine, String what, boolean on, String enact, String repeal, String title) {
        page.buttons().button(on ? repeal : enact, "policy", LifePage.args("w", what, "on", !on), mine, "Only the " + title + " decides it");
    }

    // ------------------------------------------------------------------ Accounts

    static void accounts(ServerLevel level, Villages.Village v, LifePage page) {
        UUID id = v.id();
        long day = Civics.day(level);
        page.heading("The week: voted against spent");
        int[] est = Appropriations.book(id).getIntArray("est");
        for (Dept d : Dept.values()) {
            int vo = Appropriations.voted(id, d), sp = Appropriations.spentWeek(id, d);
            int e = est.length == Appropriations.N ? est[d.ordinal()] : vo;
            page.row(new ItemStack(d.icon), d.cap, "Voted " + vo + " a week" + (e != vo ? " (estimated " + e + " when set)" : "") + "; spent " + sp
                + " the last seven days, wages of its posts and its own spending.", (sp > vo ? "+" : "") + (sp - vo));
        }
        if (Appropriations.sickPay(id) || Appropriations.rolled(id, "act.sickpay") > 0) {
            int a = Appropriations.rolled(id, "act.sickpay"), e = Appropriations.book(id).getInt("est.sickpay");
            page.row(new ItemStack(Items.WHITE_BED), "Sick pay", "Estimated " + e + " a week when ordered; paid " + a + " the last seven days.", (a > e ? "+" : "") + (a - e));
        }
        if (Appropriations.shut(id, "tavern", day)) {
            int a = Appropriations.rolled(id, "tav"), e = Appropriations.book(id).getInt("est.tavern");
            page.row(new ItemStack(Items.BARREL), "The tavern shut", "Takings of " + e + " a week given up, by the estimate; " + a + " taken the last seven days.", "-" + Math.max(0, e - a));
        }
        page.heading("What came of it");
        List<String> rec = Appropriations.recent(id, day);
        if (rec.isEmpty()) page.text("Nothing worth writing down this fortnight. The services did what they were paid to.", 4);
        for (String s : rec) page.text(s, s.contains("dark") || s.contains("let go") || s.contains("short") || s.contains("waiting") ? 2 : 0);
    }

    // ------------------------------------------------------------------ the buttons

    @Nullable
    @Override
    public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
        if (action.equals("hint")) { Belonging.dismissHint(p.getUUID(), args.getString("id")); return ""; }
        if (action.equals("go")) { PlayerLife.open(p, args.getString("p"), null); return "#open:"; }
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        UUID led = PlayerLeader.townLedBy(p.getUUID());
        if (led != null && Villages.get(led) != null) v = Villages.get(led);
        if (v == null) return "!No town here.";
        UUID id = v.id();
        if (!PlayerLeader.leads(id, p.getUUID())) return "!Only the " + Government.title(id) + " sets the services.";
        switch (action) {
            case "nudge" -> {
                try {
                    Dept d = Dept.valueOf(args.getString("d").toUpperCase(Locale.ROOT));
                    int by = Math.max(-10, Math.min(10, args.getInt("by")));
                    return Appropriations.nudge(id, d, by);
                } catch (IllegalArgumentException e) { return "!Which department?"; }
            }
            case "reset" -> { Appropriations.book(id).remove("draft"); Appropriations.changed(); return "Back to the budget as voted."; }
            case "setbudget" -> { return Appropriations.setBudget(level, p, v); }
            case "policy" -> {
                String w = args.getString("w");
                if (!w.equals("sickpay") && !w.equals("school") && !w.equals("tavern")) return "!Which policy?";
                return Appropriations.leaderPolicy(level, p, v, w, args.getBoolean("on"));
            }
            default -> { return null; }
        }
    }
}
