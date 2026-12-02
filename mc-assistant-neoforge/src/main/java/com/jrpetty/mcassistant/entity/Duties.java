package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * [mayorduty] The standing duties, week by week: chairing the council's sitting at the hall in person (day four of the week,
 * from the afternoon), setting the week's budget (the watch, the works and relief, against what the treasury takes in and
 * pays out in wages), surgery hours (folk queue at the hall on the second morning of the week to say their piece), the
 * inspections (the watch, the stores, the walls: walk there and look), and representing the town at market (its own market
 * day, or a neighbour's town). Each is on the desk's calendar as done, due or missed. Done builds approval and influence;
 * missed costs approval, the folk notice, and it counts toward neglect. In every form of government the same duties under
 * its own names (the elders' sitting, the lord's court, the guild's chapter...).
 */
public final class Duties {

    private Duties() {}

    public enum Duty {
        COUNCIL("Chair the council", 3), BUDGET("Set the week's budget", 6), SURGERY("Surgery hours", 1), WATCH("Inspect the watch", 6),
        STORES("Inspect the stores", 6), WALLS("Inspect the walls", 6), FAIR("Represent the town at market", 6);

        public final String words;
        /** The day of the week (day % 7) it falls on, or by which it is due. */
        public final int dow;

        Duty(String words, int dow) {
            this.words = words;
            this.dow = dow;
        }
    }

    static final String DONE = "done", MISSED = "missed", NA = "n/a";
    public static final String DONE_FOR_TESTS = DONE;
    static final long COUNCIL_FROM = 9000L, COUNCIL_TO = 16000L, SURGERY_FROM = 1500L, SURGERY_TO = 9000L;
    /** A budget line's daily cost a step: the watch, the works, relief. */
    static final int STEP = 2;

    // ------------------------------------------------------------------ the calendar

    static long week(long day) {
        return day / 7;
    }

    static CompoundTag weekBook(UUID village, long week) {
        CompoundTag d = Civics.sub(DutyBook.book(village), "duties");
        return Civics.sub(d, Long.toString(week));
    }

    public static String state(UUID village, long week, Duty d) {
        return weekBook(village, week).getString(d.name());
    }

    static void mark(ServerLevel level, UUID village, Duty d, String state) {
        long w = week(Civics.day(level));
        weekBook(village, w).putString(d.name(), state);
        CompoundTag all = Civics.sub(DutyBook.book(village), "duties");
        for (String k : new ArrayList<>(all.getAllKeys())) {
            try { if (Long.parseLong(k) < w - 3) all.remove(k); } catch (NumberFormatException e) { all.remove(k); }
        }
        DutyBook.changed();
    }

    /** What the council's meeting is called under this town's government. */
    public static String meeting(UUID village) {
        return switch (Government.of(village)) {
            case COUNCIL -> "the elders' sitting";
            case LORD -> "the lord's court";
            case GUILD -> "the guild's chapter";
            case COMMUNE -> "the commune's assembly";
            case CHAPLAIN -> "the chapter at the chapel";
            case PLANNED -> "the committee's session";
            case JUNTA -> "the officers' briefing";
            default -> "the council meeting";
        };
    }

    public static String words(UUID village, Duty d) {
        return d == Duty.COUNCIL ? "Chair " + meeting(village) : d.words;
    }

    /** Where an inspection is made: the building, or null (nothing to inspect). */
    @Nullable
    static BlockPos site(ServerLevel level, UUID village, Duty d) {
        String[] where = switch (d) {
            case WATCH -> new String[]{ "watchhouse", "barracks", "watchtower" };
            case STORES -> new String[]{ "storehouse", "storage" };
            case WALLS -> new String[]{ "wall", "fortify", "gateway", "watchtower" };
            default -> new String[0];
        };
        for (String s : where) {
            BlockPos at = Villages.builtAt(village, s);
            if (at != null) return at;
        }
        if (d == Duty.WATCH) {
            for (VillageFolkEntity f : Civics.grown(village)) if (f.stationTask() == AssistantEntity.StationTask.GUARD) return f.blockPosition();
        }
        return null;
    }

    // ------------------------------------------------------------------ the morning

    /** The morning: last week's undone duties missed, a council not chaired missed, surgery called, the budget paid out. */
    static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        long w = week(day);
        int dow = (int) (day % 7);
        long since = PlayerLeader.since(id);                                 // nothing held against a leader for before it took office
        // The council sat yesterday: chaired or not.
        if (dow == 4 && state(id, w, Duty.COUNCIL).isEmpty() && since < day) {
            if (Council.members(id).size() >= 2 || Government.of(id) != Government.Form.DEMOCRACY) missed(level, v, Duty.COUNCIL, 4, 2);
            else markNa(id, w, Duty.COUNCIL);
        }
        // Surgery was yesterday: heard anybody?
        if (dow == 2 && state(id, w, Duty.SURGERY).isEmpty() && since < day) {
            if (!queue(id).isEmpty()) missed(level, v, Duty.SURGERY, 3, 1);
            else markNa(id, w, Duty.SURGERY);
            DutyBook.list(id, "queue").clear();
        }
        // A new week: what the old one left undone.
        if (dow == 0 && day > 0 && since <= (w - 1) * 7 + 1) {
            long last = w - 1;
            CompoundTag lw = weekBook(id, last);
            for (Duty d : new Duty[]{ Duty.BUDGET, Duty.WATCH, Duty.STORES, Duty.WALLS, Duty.FAIR }) {
                if (!lw.getString(d.name()).isEmpty()) continue;
                if (d != Duty.BUDGET && d != Duty.FAIR && site(level, id, d) == null) { lw.putString(d.name(), NA); continue; }
                lw.putString(d.name(), MISSED);
                int cost = d == Duty.BUDGET ? 3 : d == Duty.FAIR ? 1 : 1;
                DutyBook.approval(level, id, -cost, "missed: " + words(id, d).toLowerCase(Locale.ROOT));
                MayorDuty.neglect(level, id, d == Duty.BUDGET ? 2 : 1, "missed " + words(id, d).toLowerCase(Locale.ROOT));
                DutyBook.record(level, id, words(id, d) + " (last week)", "missed", -cost, "nobody", null);
                DutyBook.away(level, id, "missed: " + words(id, d).toLowerCase(Locale.ROOT));
            }
            if (MISSED.equals(lw.getString(Duty.BUDGET.name()))) {
                DutyBook.book(id).putString("budget", DutyBook.book(id).getString("budget"));   // the steward rolls last week's over
            }
            DutyBook.changed();
        }
        if (dow == Duty.SURGERY.dow) callSurgery(level, v, day);
        payBudget(level, v, day);
    }

    static void markNa(UUID village, long week, Duty d) {
        weekBook(village, week).putString(d.name(), NA);
        DutyBook.changed();
    }

    static void missed(ServerLevel level, Villages.Village v, Duty d, int cost, int neglect) {
        UUID id = v.id();
        mark(level, id, d, MISSED);
        String what = words(id, d).toLowerCase(Locale.ROOT).replaceFirst("^chair ", "");
        DutyBook.approval(level, id, -cost, "missed " + what);
        MayorDuty.neglect(level, id, neglect, "missed " + what);
        DutyBook.record(level, id, words(id, d), "missed: the folk noticed the empty chair", -cost, "nobody", null);
        DutyBook.away(level, id, "missed " + what);
        int said = 0;
        for (VillageFolkEntity f : Council.members(id)) {
            if (said++ >= 2 || f.isSleeping()) continue;
            DutyBook.say(level, f, DutyLines.Kind.MISSED_DUTY, id, what);
        }
        Villages.tell(id, Civics.day(level), DutyBook.styled(id) + " missed " + what);
    }

    static void done(ServerLevel level, UUID village, Duty d, int appr, double infl, String landed) {
        mark(level, village, d, DONE);
        DutyBook.approval(level, village, appr, words(village, d).toLowerCase(Locale.ROOT));
        DutyBook.influence(level, village, infl);
        DutyBook.record(level, village, words(village, d), landed, appr, DutyBook.styled(village), null);
        MayorDuty.didSomething(level, village, 1);
    }

    // ------------------------------------------------------------------ the council

    public static boolean councilNow(ServerLevel level, UUID village) {
        long day = Civics.day(level), t = level.getDayTime() % 24000L;
        return day % 7 == Duty.COUNCIL.dow && t >= COUNCIL_FROM && t < COUNCIL_TO;
    }

    /** Chair the meeting, in person at the hall: the petitions with names enough heard, the troubles reported, the folk speak. */
    public static String chair(ServerLevel level, ServerPlayer p, Villages.Village v) {
        UUID id = v.id();
        long w = week(Civics.day(level));
        if (!state(id, w, Duty.COUNCIL).isEmpty()) return "!You've chaired " + meeting(id) + " this week already.";
        if (!councilNow(level, id)) return "!" + MayorDesk.capital(meeting(id)) + " sits on the fourth day of the week, from the afternoon till the night.";
        if (!Hustings.atTheBoard(id, p)) return "!" + MayorDesk.capital(meeting(id)) + " is at the hall (or the board). Walk there first.";
        List<String> agenda = new ArrayList<>();
        List<Assemblies.Line> lines = new ArrayList<>();
        Petitions.council(level, id, lines);
        int heard = 0;
        for (Assemblies.Line l : lines) if (l.effect() != null) { l.effect().run(); heard++; }
        if (heard > 0) agenda.add(heard + (heard == 1 ? " petition" : " petitions") + " put on the works");
        for (CompoundTag t : Troubles.open(id)) agenda.add("the " + Troubles.kind(t).words + " (" + Troubles.progress(t) + ")");
        int coins = Ledger.coins(id);
        agenda.add("the treasury: " + coins + " coins");
        List<VillageFolkEntity> members = Council.members(id);
        String name = p.getName().getString();
        CivicCues.playerSays(level, p.blockPosition(), name, DutyLines.say(level.getRandom(), DutyLines.Kind.CHAIR, name, DutyBook.title(id), Villages.name(id), ""));
        level.playSound(null, p.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 1.0F, 1.3F);
        int i = 0;
        for (VillageFolkEntity f : members) {
            if (i >= 3 || f.isSleeping()) continue;
            final VillageFolkEntity m = f;
            final String item = i < agenda.size() ? agenda.get(i) : "";
            f.getNavigation().moveTo(p.getX() + (i - 1) * 1.5, p.getY(), p.getZ() + 2.5, 0.7);
            CivicCues.after(level, 40 + i * 50, () -> {
                m.getLookControl().setLookAt(p, 30.0F, 30.0F);
                CivicCues.folkSays(m, item.isEmpty() ? DutyLines.say(level.getRandom(), DutyLines.Kind.REPLY_GOOD, name, DutyBook.title(id), Villages.name(id), "")
                    : "On " + item + ". " + DutyLines.say(level.getRandom(), DutyLines.Kind.REPLY_GOOD, name, DutyBook.title(id), Villages.name(id), ""));
            });
            i++;
        }
        for (VillageFolkEntity f : members) DutyBook.feel(level, id, f.getUUID(), 2);
        done(level, id, Duty.COUNCIL, 3, 2, "chaired: " + String.join("; ", agenda));
        Villages.tell(id, Civics.day(level), DutyBook.styled(id) + " chaired " + meeting(id));
        return "You chaired " + meeting(id) + ": " + String.join("; ", agenda) + ".";
    }

    // ------------------------------------------------------------------ the budget

    /** The budget as set: {watch, works, relief}, each nought to three steps. */
    public static int[] budget(UUID village) {
        String s = DutyBook.book(village).getString("budget");
        int[] b = { 1, 1, 0 };
        if (s.isEmpty()) return b;
        String[] q = s.split(",");
        for (int i = 0; i < 3 && i < q.length; i++) try { b[i] = Math.max(0, Math.min(3, Integer.parseInt(q[i].trim()))); } catch (NumberFormatException ignored) { }
        return b;
    }

    static int[] draft(UUID village) {
        String s = DutyBook.book(village).getString("draft");
        if (s.isEmpty()) return budget(village);
        String[] q = s.split(",");
        int[] b = new int[3];
        for (int i = 0; i < 3; i++) try { b[i] = Math.max(0, Math.min(3, Integer.parseInt(q[i].trim()))); } catch (RuntimeException e) { b[i] = 1; }
        return b;
    }

    /** A step up or down on one line of the draft. */
    public static String nudge(UUID village, int line, int by) {
        int[] d = draft(village);
        d[line] = Math.max(0, Math.min(3, d[line] + by));
        DutyBook.book(village).putString("draft", d[0] + "," + d[1] + "," + d[2]);
        DutyBook.changed();
        return "";
    }

    /** What the treasury takes in a day, as the last week's mornings have shown it (and wages already out of it). */
    public static int dailyIn(UUID village) {
        ListTag h = DutyBook.list(village, "coins");
        if (h.size() < 2) return 0;
        int first = Integer.parseInt(h.getString(0).split("\\|")[1]), last = Integer.parseInt(h.getString(h.size() - 1).split("\\|")[1]);
        int days = Math.max(1, h.size() - 1);
        int spent = DutyBook.book(village).getInt("budgetSpent");
        return (last - first + spent) / days;
    }

    /** The week's budget: {in, wages, watch+works+relief, balance}. */
    public static int[] reckon(UUID village, int[] lines) {
        int in = dailyIn(village) * 7;
        int wages = (Market.wageBill(village) + IndustryWages.extraBill(village)) * 7;   // [mayormind] each trade at the pay the leader set it
        int out = (lines[0] + lines[1] + lines[2]) * STEP * 7;
        return new int[]{ in, wages, out, Ledger.coins(village) + in - out };
    }

    /** Set the week's budget from the draft. */
    public static String setBudget(ServerLevel level, ServerPlayer p, Villages.Village v) {
        UUID id = v.id();
        long w = week(Civics.day(level));
        int[] d = draft(id);
        DutyBook.book(id).putString("budget", d[0] + "," + d[1] + "," + d[2]);
        DutyBook.book(id).remove("draft");
        int[] r = reckon(id, d);
        boolean first = !DONE.equals(state(id, w, Duty.BUDGET));
        if (r[3] < 0) {
            DutyBook.approval(level, id, -2, "a budget in deficit");
            for (VillageFolkEntity f : Civics.grown(id)) if (Values.top(f) == Values.Value.WEALTH) DutyBook.feel(level, id, f.getUUID(), -2);
            int said = 0;
            for (VillageFolkEntity f : Council.members(id)) if (said++ < 1) DutyBook.say(level, f, DutyLines.Kind.DEFICIT, id, "");
        }
        if (first) done(level, id, Duty.BUDGET, r[3] < 0 ? 0 : 2, 1, "set: the watch " + d[0] + ", the works " + d[1] + ", relief " + d[2]
            + (r[3] < 0 ? "; in deficit by " + (-r[3]) : "; balanced"));
        DutyBook.changed();
        return "The budget for the week: the watch " + d[0] + ", the works " + d[1] + ", relief " + d[2] + " (" + (d[0] + d[1] + d[2]) * STEP
            + " coins a day). " + (r[3] < 0 ? "It runs " + (-r[3]) + " coins short by the week's end." : "It balances, with " + r[3] + " to spare.");
    }

    /** Each morning: the budget's lines paid out of the treasury, to real folk (the guards, the works' hands, the poorest). */
    static void payBudget(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        ListTag h = DutyBook.list(id, "coins");
        h.add(StringTag.valueOf(day + "|" + Ledger.coins(id)));
        while (h.size() > 8) h.remove(0);
        int[] b = budget(id);
        int spent = 0;
        List<VillageFolkEntity> folk = Civics.grown(id);
        List<VillageFolkEntity> guards = new ArrayList<>(), hands = new ArrayList<>();
        for (VillageFolkEntity f : folk) {
            if (f.stationTask() == AssistantEntity.StationTask.GUARD) guards.add(f);
            if (f.stationTask() == AssistantEntity.StationTask.HAUL || f.stationTask() == AssistantEntity.StationTask.NONE) hands.add(f);
        }
        if (hands.isEmpty() && !folk.isEmpty()) hands.add(folk.get(0));
        folk.sort((x, y) -> Integer.compare(x.purse(), y.purse()));
        boolean dry = false;
        int[][] lines = { { b[0], 0 }, { b[1], 1 }, { b[2], 2 } };
        for (int[] l : lines) {
            int coins = l[0] * STEP;
            if (coins <= 0) continue;
            List<VillageFolkEntity> to = l[1] == 0 ? guards : l[1] == 1 ? hands : folk.subList(0, Math.min(3, folk.size()));
            if (to.isEmpty()) continue;
            if (Ledger.coins(id) < coins) { dry = true; continue; }
            if (l[1] == 1 && PublicFund.open(id)) {
                Ledger.takeCoins(id, coins);
                PublicFund.give(level, v, "the town's budget", coins);
            } else {
                Ledger.takeCoins(id, coins);
                for (int i = 0; i < coins; i++) to.get(i % to.size()).earn(1);
            }
            spent += coins;
            if (l[1] == 0 && day % 3 == 0) Crime.deterred(id, day, "the watch is paid its due");
            if (l[1] == 2) for (VillageFolkEntity f : to) DutyBook.feel(level, id, f.getUUID(), 1);
        }
        DutyBook.book(id).putInt("budgetSpent", DutyBook.book(id).getInt("budgetSpent") + spent);
        if (h.size() <= 1) DutyBook.book(id).putInt("budgetSpent", 0);
        DutyBook.book(id).putBoolean("dry", dry);
        if (dry && DutyBook.playerLed(id)) {
            DutyBook.approval(level, id, -1, "the budget ran dry");
            DutyBook.away(level, id, "the budget ran dry: the treasury couldn't pay every line");
        }
        DutyBook.changed();
    }

    // ------------------------------------------------------------------ surgery

    static ListTag queue(UUID village) {
        return DutyBook.list(village, "queue");
    }

    /** The surgery's morning: two to four folk with something on their mind make for the hall. */
    static void callSurgery(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        ListTag q = queue(id);
        q.clear();
        List<VillageFolkEntity> folk = Civics.grown(id);
        folk.sort((a, b) -> Integer.compare(Leader.spirits(a), Leader.spirits(b)));
        int n = Math.min(folk.size(), Math.max(2, Math.min(4, folk.size() / 4)));
        for (int i = 0; i < n; i++) {
            VillageFolkEntity f = folk.get(i);
            CompoundTag c = new CompoundTag();
            c.putString("f", f.getUUID().toString());
            c.putString("n", f.displayNameCap());
            c.putString("about", concern(f));
            q.add(c);
        }
        DutyBook.changed();
        if (n > 0) DutyBook.tell(level, id, "Surgery hours at the hall this morning in " + Villages.name(id) + ": " + n + " folk will be waiting to see you.",
            ChatFormatting.GOLD);
    }

    static String concern(VillageFolkEntity f) {
        return switch (Values.top(f)) {
            case FOOD -> "the larder, and whether it'll last";
            case HOMES -> "a house for the family; we're four to a room";
            case SAFETY -> "the lanes after dark; nobody walks them";
            case WEALTH -> "the wages, which don't stretch";
            case LEISURE -> "a day off now and then, and something to do with it";
            case PROGRESS -> "when the town means to get on and grow";
            case TRADITION -> "the old ways, going one by one";
        };
    }

    /** Folk waiting to be heard make their way to the hall (every few seconds during the hours). */
    static void surgeryTick(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        long t = level.getDayTime() % 24000L;
        if (Civics.day(level) % 7 != Duty.SURGERY.dow || t < SURGERY_FROM || t >= SURGERY_TO) return;
        BlockPos hall = DutyBook.hall(id);
        int i = 0;
        for (Tag x : queue(id)) {
            if (!(x instanceof CompoundTag c) || c.getBoolean("heard")) continue;
            VillageFolkEntity f = DutyBook.folk(level, c.getString("f"));
            if (f == null || f.isSleeping()) continue;
            if (f.blockPosition().distSqr(hall) > 6 * 6) f.getNavigation().moveTo(hall.getX() + 0.5 + (i % 3) - 1, hall.getY(), hall.getZ() + 2.5 + i / 3, 0.6);
            else f.getNavigation().stop();
            i++;
        }
    }

    public static boolean surgeryNow(ServerLevel level) {
        long t = level.getDayTime() % 24000L;
        return Civics.day(level) % 7 == Duty.SURGERY.dow && t >= SURGERY_FROM && t < SURGERY_TO;
    }

    /** Hear one folk at surgery ("listen": in full; "steward": noted and passed on). */
    public static String hear(ServerLevel level, ServerPlayer p, Villages.Village v, UUID folk, String how) {
        UUID id = v.id();
        if (!surgeryNow(level)) return "!Surgery hours are the second morning of the week, at the hall.";
        if (!Hustings.atTheBoard(id, p)) return "!Surgery is at the hall (or the board). Walk there first.";
        CompoundTag c = null;
        for (Tag x : queue(id)) if (x instanceof CompoundTag q && q.getString("f").equals(folk.toString())) c = q;
        if (c == null) return "!They're not waiting to see you.";
        if (c.getBoolean("heard")) return "!You've heard " + c.getString("n") + " already.";
        c.putBoolean("heard", true);
        VillageFolkEntity f = Civics.find(level, folk);
        boolean full = !how.equals("steward");
        DutyBook.feel(level, id, folk, full ? 4 : 1);
        if (f != null) {
            f.getLookControl().setLookAt(p, 30.0F, 30.0F);
            CivicCues.folkSays(f, "It's " + c.getString("about") + ".");
            if (full) CivicCues.after(level, 40, () -> DutyBook.say(level, f, DutyLines.Kind.HEARD, id, ""));
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, f.getX(), f.getY() + 2.0, f.getZ(), 4, 0.3, 0.2, 0.3, 0.02);
        }
        int heard = 0, all = 0;
        for (Tag x : queue(id)) if (x instanceof CompoundTag q) { all++; if (q.getBoolean("heard")) heard++; }
        DutyBook.changed();
        long w = week(Civics.day(level));
        if (state(id, w, Duty.SURGERY).isEmpty() && heard * 2 >= all) done(level, id, Duty.SURGERY, 2, 1, "held: " + heard + " of " + all + " heard");
        return full ? "You heard " + c.getString("n") + " out: " + c.getString("about") + "." : "Noted, and passed to the steward: " + c.getString("about") + ".";
    }

    // ------------------------------------------------------------------ inspections and the market

    public static String inspect(ServerLevel level, ServerPlayer p, Villages.Village v, Duty d) {
        UUID id = v.id();
        long day = Civics.day(level), w = week(day);
        if (!state(id, w, d).isEmpty()) return "!You've done that this week.";
        BlockPos at = site(level, id, d);
        if (at == null) return "!There's nothing of that kind to inspect yet.";
        if (!p.blockPosition().closerThan(at, 16)) return "!Walk there first (" + (int) Math.sqrt(p.blockPosition().distSqr(at)) + " blocks).";
        String found;
        switch (d) {
            case WATCH -> {
                int g = 0, armed = 0;
                for (VillageFolkEntity f : Civics.grown(id)) if (f.stationTask() == AssistantEntity.StationTask.GUARD) {
                    g++;
                    if (!f.getMainHandItem().isEmpty()) armed++;
                    DutyBook.feel(level, id, f.getUUID(), 3);
                }
                Crime.deterred(id, day, "the leader inspected the watch");
                found = g + " on the watch, " + armed + " armed. They stood up straighter.";
            }
            case STORES -> {
                int food = DutyBook.food(level, id), heads = Math.max(1, DutyBook.grown(id));
                found = food + " meals in the stores: about " + food / heads + " days for " + heads + ". " + Troubles.audit(level, v);
            }
            default -> {
                found = "The walls and gates looked over; the watch on them told what they see at night.";
                for (VillageFolkEntity f : Civics.grown(id)) if (f.stationTask() == AssistantEntity.StationTask.GUARD) DutyBook.feel(level, id, f.getUUID(), 1);
            }
        }
        int said = 0;
        for (VillageFolkEntity f : Elections.voters(id)) {
            if (said >= 1 || f.isSleeping() || f.distanceToSqr(p) > 16 * 16) continue;
            DutyBook.say(level, f, DutyLines.Kind.INSPECTED, id, d == Duty.WATCH ? "the watch" : d == Duty.STORES ? "the stores" : "the walls");
            said++;
        }
        done(level, id, d, 1, 1, found);
        return MayorDesk.capital(d.words.toLowerCase(Locale.ROOT)) + ": " + found;
    }

    /** Every few seconds: the leader at its own market on market day, or in a neighbour's town, has represented the town. */
    static void fairTick(ServerLevel level, Villages.Village v, ServerPlayer p) {
        UUID id = v.id();
        long day = Civics.day(level), w = week(day);
        if (!state(id, w, Duty.FAIR).isEmpty()) return;
        long t = level.getDayTime() % 24000L;
        if (t < 1000L || t > 12000L) return;
        BlockPos market = Villages.builtAt(id, "market");
        if (Market.marketDay(id, day) && p.blockPosition().closerThan(market != null ? market : v.centre(), 24)) {
            done(level, id, Duty.FAIR, 2, 1, "at the town's own market, shaking hands");
            DutyBook.tell(level, id, "You've been seen at the market: the town's represented this week.", ChatFormatting.GREEN);
            return;
        }
        for (Villages.Village o : Villages.every()) {
            if (o.id().equals(id) || !o.dim().equals(v.dim()) || !p.blockPosition().closerThan(o.centre(), 40)) continue;
            Ledger.relate(id, o.id(), 3);
            done(level, id, Duty.FAIR, 2, 1, "represented the town at " + Villages.name(o.id()) + "'s market");
            DutyBook.tell(level, id, "You've represented " + Villages.name(id) + " at " + Villages.name(o.id()) + ": they'll remember the visit.", ChatFormatting.GREEN);
            return;
        }
    }

    /** The week's calendar, as lines {duty, when, state}. */
    public static List<String[]> calendar(ServerLevel level, UUID village) {
        long day = Civics.day(level), w = week(day);
        List<String[]> out = new ArrayList<>();
        for (Duty d : Duty.values()) {
            String st = state(village, w, d);
            long on = w * 7 + d.dow;
            String when = d == Duty.COUNCIL ? "day " + on + ", afternoon to night" : d == Duty.SURGERY ? "day " + on + ", morning" : "by day " + on;
            if (st.isEmpty()) st = day > on ? MISSED : (d == Duty.COUNCIL && councilNow(level, village)) || (d == Duty.SURGERY && surgeryNow(level)) ? "now" : "due";
            if ((d == Duty.WATCH || d == Duty.STORES || d == Duty.WALLS) && site(level, village, d) == null && !st.equals(DONE)) st = NA;
            out.add(new String[]{ d.name(), words(village, d), when, st });
        }
        return out;
    }
}
