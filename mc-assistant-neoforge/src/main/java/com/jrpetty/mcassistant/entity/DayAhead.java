package com.jrpetty.mcassistant.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;

/**
 * [talk104] What a folk has on for the rest of the day, tomorrow, or the weekend, as it really stands: when it knocks off, whom it is
 * meeting, a dinner it is asked to, its club, whether it is one for the tavern tonight, what it does with an evening, when it is in bed.
 * The meetings (Meetings) ask the same of it before it says yes to a time.
 */
public final class DayAhead {

    private DayAhead() {}

    /** The tick of the day its work is done today (its rota's or its employer's closing, or the dusk bell). */
    static int offAt(VillageFolkEntity f) {
        int last = 0;
        for (FolkSchedule.Slot s : FolkSchedule.today(f)) if (s.kind() == FolkSchedule.Kind.WORK && s.from() < FolkSchedule.NIGHTFALL) last = Math.max(last, s.to());
        long day = f.level().getDayTime() / 24000L;
        UUID v = f.ownerId();
        if (v != null && f.stationTask() != StationTask.GUARD && WorkHours.kept(v, day)) {
            int h = WorkHours.endsAt(v, f);
            if (h > 6) last = last == 0 ? (h - 6) * 1000 : Math.min(last, (h - 6) * 1000);
        }
        return last;
    }

    static String clockOff(VillageFolkEntity f) {
        return FolkSchedule.clock(offAt(f));
    }

    /** Off all that day: the rest day, or its own day off. */
    static boolean off(VillageFolkEntity f, long day) {
        UUID v = f.ownerId();
        if (v == null || f.isBaby()) return true;
        if (f.stationTask() == StationTask.GUARD) return false;
        if (RestDay.today(v, day)) return true;
        if (day == f.level().getDayTime() / 24000L) return WorkHours.dayOff(f);
        return WorkHours.kept(v, day) && (f.stationTask() == StationTask.NONE ? Calendar.isWeekend(day) : !WorkHours.of(v, f).openOn(Calendar.dow(day)));
    }

    /** What it would be doing then: at work, on its break, on watch, asleep, or free. */
    static FolkSchedule.Kind at(VillageFolkEntity f, long day, int tick) {
        long today = f.level().getDayTime() / 24000L;
        if (tick >= f.bedtimeTick() - 200) return FolkSchedule.Kind.SLEEP;
        for (FolkSchedule.Slot s : FolkSchedule.today(f)) {
            if (!s.has(tick)) continue;
            FolkSchedule.Kind k = s.kind();
            if (k == FolkSchedule.Kind.WATCH) return k;
            if (k == FolkSchedule.Kind.SLEEP) return tick < 1000 ? FolkSchedule.Kind.FREE : k;
            if (k == FolkSchedule.Kind.LAID_UP && day != today) break;
            if (k == FolkSchedule.Kind.BREAK && day == today && s.to() - tick >= 600) return k;                       // time enough for somebody
            if (k == FolkSchedule.Kind.WORK || k == FolkSchedule.Kind.BREAK || k == FolkSchedule.Kind.REST_DAY) break;
            return k;
        }
        if (off(f, day)) return FolkSchedule.Kind.FREE;
        UUID v = f.ownerId();
        int open = 0;
        if (v != null && WorkHours.kept(v, day)) open = Math.max(0, (WorkHours.of(v, f).open() - 6) * 1000);
        return tick >= open && tick < offAt(f) ? FolkSchedule.Kind.WORK : FolkSchedule.Kind.FREE;
    }

    // ------------------------------------------------------------------ said

    @Nullable
    static String talk(VillageFolkEntity f, Player p, String lower) {
        String t = " " + lower.replaceAll("[^a-z' ]", " ").replaceAll("\\s+", " ").trim() + " ";
        boolean weekend = t.contains(" weekend "), tomorrow = t.contains(" tomorrow ");
        boolean asks = t.contains(" your plans ") || t.contains(" any plans ") || t.contains(" plans for ") || t.contains(" your day ") && (t.contains(" plan") || t.contains(" look like "))
            || t.contains(" got on today ") || t.contains(" got on tonight ") || t.contains(" got on tomorrow ")
            || t.matches(".*\\b(what are you|what're you|whatre you|what will you be) (doing|up to) (later|tonight|tomorrow|after work|this evening|today|at the weekend|this weekend|on your day off)\\b.*");
        boolean free = t.matches(".*\\bare you (free|busy|about|around|doing anything) (later|tonight|tomorrow|after work|this evening|today|at the weekend|this weekend)\\b.*")
            || t.contains(" when do you finish ") || t.contains(" when do you knock off ") || t.contains(" when are you free ") || t.contains(" when are you off ");
        if (!asks && !free) return null;
        if (f.isBaby()) return FolkTalk.pick(f.getRandom(), "School, then not school.", "I've a very busy day. Frogs.", "Mum decides.", "Playing. Then tea. Then playing.", "I'm going to be up all night. I'm not allowed.", "Nothing. It's brilliant.");
        if (weekend) return weekend(f);
        String said = free ? free(f, p, tomorrow) : tomorrow ? tomorrow(f) : today(f);
        if (f.persona().affinity(p.getUUID()) >= Meetings.LIKES && f.persona().meeting == null) {
            TalkThread.of(f, p).chips.add(tomorrow ? new String[]{ "Meet me tomorrow", "Meet me on the square tomorrow after work", "Ask them to meet you on the square after work tomorrow" }
                : new String[]{ "Meet me later", "Meet me on the square after work", "Ask them to meet you on the square after work" });
        }
        return said;
    }

    /** The rest of today, in the order it comes. */
    static String today(VillageFolkEntity f) {
        long dt = f.level().getDayTime(), day = dt / 24000L;
        int t = (int) (dt % 24000L);
        RandomSource r = f.getRandom();
        if (t > f.bedtimeTick() - 300) return FolkTalk.pick(r, "Bed. That's the plan.", "Sleep, if people would stop asking me things.", "Nothing. It's gone bedtime.", "Lying down. I'm looking forward to it.", "My bed, and not a word to anybody till morning.", "What's left of it's for sleeping.");
        List<String> l = new ArrayList<>();
        boolean off = off(f, day);
        int done = offAt(f);
        if (f.stationTask() == StationTask.GUARD) l.add(f.firstWatch() ? "the watch till midnight" : "the watch from midnight on");
        else if (off) l.add(RestDay.today(f.ownerId(), day) ? "nothing with a tool in it, it's the rest day" : "a day off");
        else if (done > t) l.add("work till " + FolkSchedule.clock(done));
        l.addAll(evening(f, day, t));
        l.add("bed by " + FolkSchedule.clock(f.bedtimeTick()));
        return after(FolkTalk.pick(r, "Today? ", "Let's see. ", "Well: ", "As far as I know, ", "The usual. ", "If nobody stops me: "), list(l)) + "."
            + (l.size() <= 2 ? " " + FolkTalk.pick(r, "It's a quiet life.", "I'm open to offers.", "Don't all envy me at once.", "That's about the size of it.") : "");
    }

    private static String tomorrow(VillageFolkEntity f) {
        long day = f.level().getDayTime() / 24000L + 1;
        RandomSource r = f.getRandom();
        List<String> l = new ArrayList<>();
        if (off(f, day)) l.add(RestDay.today(f.ownerId(), day) ? "the rest day, so no work" : "a day off, thank goodness");
        else l.add(f.stationTask() == StationTask.NONE ? "looking for a trade" : f.stationTask().label + " again");
        if (Calendar.isMarketDay(day)) l.add("the market");
        l.addAll(evening(f, day, 0));
        return after(FolkTalk.pick(r, "Tomorrow? ", "Tomorrow's ", "If I wake up: ", "Same as every " + Calendar.name(day) + ". ", "Let me think. ", "It'll be "), list(l)) + ".";
    }

    private static String weekend(VillageFolkEntity f) {
        long day = f.level().getDayTime() / 24000L;
        long sat = Calendar.isWeekend(day) ? day : day + Calendar.daysTo(day, Calendar.Day.SATURDAY);
        List<String> l = new ArrayList<>();
        for (long d = sat; d <= sat + 1 && Calendar.isWeekend(d); d++) {
            List<String> on = new ArrayList<>(evening(f, d, d == day ? (int) (f.level().getDayTime() % 24000L) : 0));
            if (!off(f, d)) on.add(0, "work");
            if (on.isEmpty()) on.add(f.persona().hobby().doing);
            l.add(Calendar.name(d) + ", " + list(on));
        }
        return FolkTalk.cap(String.join(". ", l)) + ". " + FolkTalk.pick(f.getRandom(), "Not that it ever goes to plan.", "And nothing before breakfast.", "I've earned it.", "Ask me on Monday how it went.", "It'll be over before I've sat down.", "Unless it rains.");
    }

    /** "Are you free later?": straight off the same day. */
    private static String free(VillageFolkEntity f, Player p, boolean tomorrow) {
        long dt = f.level().getDayTime(), day = dt / 24000L + (tomorrow ? 1 : 0);
        int t = (int) (dt % 24000L);
        RandomSource r = f.getRandom();
        if (f.stationTask() == StationTask.GUARD) return f.firstWatch() ? "I'm on the watch till midnight. Before dusk, if you want me." : "Early evening. I'm on from midnight.";
        if (!tomorrow && t > f.bedtimeTick() - 600) return FolkTalk.pick(r, "I'm for my bed. Tomorrow.", "Not tonight. Look at the time.", "Ask me in the morning.");
        List<String> on = evening(f, day, tomorrow ? 0 : t);
        on.remove(f.persona().hobby().doing);
        if (off(f, day)) return FolkTalk.pick(r, "All day. ", "I'm off " + (tomorrow ? "tomorrow" : "today") + ". ", "Nobody's told me otherwise. ") + (on.isEmpty() ? "" : "There's " + list(on) + ", mind.");
        String at = clockOff(f);
        return (tomorrow || t < offAt(f) ? FolkTalk.pick(r, "After " + at + ", yes.", "I knock off at " + at + ".", "From " + at + " on.") : FolkTalk.pick(r, "I am now.", "Till bedtime, yes.", "I'm not doing anything a person couldn't talk me out of."))
            + (on.isEmpty() ? "" : " There's " + list(on) + ", though.");
    }

    /** What it has on that day after now: a meeting, a dinner, its club, the tavern, or how it spends an evening. */
    static List<String> evening(VillageFolkEntity f, long day, int from) {
        List<String> out = new ArrayList<>();
        if (!(f.level() instanceof ServerLevel level)) return out;
        UUID v = f.ownerId();
        Meetings.Meeting m = f.persona().meeting;
        if (m != null && !m.met && !m.called && m.when / 24000L == day) out.add("I'm meeting " + m.name + " " + m.where + " at " + FolkSchedule.clock(m.when));
        Friends.Invite i = Friends.inviteFor(f.getUUID());
        if (i != null && i.day == day && from < 7000) out.add("dinner at " + i.hostName + "'s");
        for (Friends.Invite h : Friends.hosting(f.getUUID())) if (h.day == day && from < 7000) { out.add(h.guestName + " round for dinner"); break; }
        boolean club = false;
        for (Clubs.Club c : Clubs.clubsOf(f)) if (Clubs.nextMeeting(c, day) == day && from < c.to) { out.add(c.words); club = true; break; }
        if (!club && v != null && Tavern.of(v) != null && Arrived.at(level, Tavern.of(v).anchor()) && (Tavern.goingTonight(f, day) || Habits.regular(f))) out.add("the tavern");
        else if (!club && out.isEmpty()) out.add(f.persona().hobby().doing);
        return out;
    }

    /** The one run on from the other, with a capital where a sentence has ended. */
    private static String after(String opener, String rest) {
        return opener + (opener.endsWith("? ") || opener.endsWith(". ") ? FolkTalk.cap(rest) : rest);
    }

    static String list(List<String> l) {
        if (l.isEmpty()) return "nothing at all";
        if (l.size() == 1) return l.get(0);
        return String.join(", ", l.subList(0, l.size() - 1)) + ", then " + l.get(l.size() - 1);
    }
}
