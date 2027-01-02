package com.jrpetty.mcassistant.entity;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;

import com.jrpetty.mcassistant.village.TalkWords;

/**
 * [care105] A folk who trusts a player asks what it should do, about something that is really so: whether to say something to somebody it
 * has gone soft on, whether to make it up with one it has fallen out with, whether to leave its place for a better paid one. It does as it
 * is told: it walks over and asks (and is taken, or is not), says it is sorry (and is forgiven, or is not), puts in for the job with the
 * rest of the applicants. Afterwards it tells the player what came of it, and thinks the better or the worse of them for it.
 */
public final class Advice {

    private Advice() {}

    /** How well it must think of a player to ask them, and how often it asks anybody anything (days). */
    static final int TRUSTS = 25, EVERY = 6;

    enum Kind { LOVE, SORRY, JOB }

    /** Asked; told to; told not to; it has come out one way or the other, and is still to be told; or was never settled. */
    enum State { ASKED, YES, NO, DONE }

    static final class Case {
        Kind kind = Kind.LOVE;
        UUID player;
        String name = "";
        @Nullable UUID other;
        String otherName = "";
        /** A job: the vacancy, what it is, and the pay there and here. */
        int vacancy, wage, now;
        String trade = "", was = "";
        long day;
        State state = State.ASKED;
        boolean good, took;
        /** How long it has been walking after them today (ticks). */
        int looked;
        long lookDay = -1;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putString("Kind", kind.name());
            t.putUUID("Player", player);
            t.putString("Name", name);
            if (other != null) t.putUUID("Other", other);
            t.putString("OtherName", otherName);
            t.putInt("Vacancy", vacancy);
            t.putInt("Wage", wage);
            t.putInt("Now", now);
            t.putString("Trade", trade);
            t.putString("Was", was);
            t.putLong("Day", day);
            t.putString("State", state.name());
            t.putBoolean("Good", good);
            t.putBoolean("Took", took);
            return t;
        }

        @Nullable
        static Case load(CompoundTag t) {
            if (!t.hasUUID("Player")) return null;
            Case c = new Case();
            try {
                c.kind = Kind.valueOf(t.getString("Kind"));
                c.state = State.valueOf(t.getString("State"));
            } catch (IllegalArgumentException e) {
                return null;
            }
            c.player = t.getUUID("Player");
            c.name = t.getString("Name");
            c.other = t.hasUUID("Other") ? t.getUUID("Other") : null;
            c.otherName = t.getString("OtherName");
            c.vacancy = t.getInt("Vacancy");
            c.wage = t.getInt("Wage");
            c.now = t.getInt("Now");
            c.trade = t.getString("Trade");
            c.was = t.getString("Was");
            c.day = t.getLong("Day");
            c.good = t.getBoolean("Good");
            c.took = t.getBoolean("Took");
            return c;
        }
    }

    // ------------------------------------------------------------------ what is on its mind

    /** Something it can't decide and would ask this player about, as things stand; null for nothing, or if it asked somebody lately. */
    @Nullable
    private static Case ponder(VillageFolkEntity f, Player p) {
        Persona me = f.persona();
        long day = f.level().getDayTime() / 24000L;
        if (f.isBaby() || f.ownerId() == null || !(f.level() instanceof ServerLevel level) || me.advice != null || day - me.adviceDay < EVERY || me.affinity(p.getUUID()) < TRUSTS) return null;
        Case c = new Case();
        c.player = p.getUUID();
        c.name = p.getName().getString();
        c.day = day;
        // Somebody it has gone soft on, and has not said so.
        if (f.life().partner() == null && f.lines().courting == null && !PlayerFamily.isCourting(f, p)) {
            VillageFolkEntity best = null;
            for (var e : f.life().bonds.entrySet()) {
                if (e.getValue().affinity < Courtship.START - 12 || !(level.getEntity(e.getKey()) instanceof VillageFolkEntity g) || !g.isAlive() || !f.ownerId().equals(g.ownerId())) continue;
                if (!Courtship.free(f, g) || !Courtship.free(g, f) || Courtship.kin(f, g) || f.life().clashesWith(g.life())) continue;
                if (best == null || e.getValue().affinity > f.life().affinity(best.getUUID())) best = g;
            }
            if (best != null) {
                c.kind = Kind.LOVE;
                c.other = best.getUUID();
                c.otherName = best.displayNameCap();
                return c;
            }
        }
        // Somebody it isn't speaking to.
        UUID foe = f.life().worstRival();
        if (foe != null && level.getEntity(foe) instanceof VillageFolkEntity g && g.isAlive() && !g.isBaby() && f.ownerId().equals(g.ownerId())) {
            c.kind = Kind.SORRY;
            c.other = foe;
            c.otherName = g.displayNameCap();
            return c;
        }
        // A better paid place.
        Object[] job = LabourMarket.tempting(f);
        if (job != null) {
            c.kind = Kind.JOB;
            c.vacancy = (Integer) job[0];
            c.otherName = (String) job[1];
            c.trade = (String) job[2];
            c.wage = (Integer) job[3];
            c.now = (Integer) job[4];
            c.was = f.stationTask().name();
            return c;
        }
        return null;
    }

    static boolean ponders(VillageFolkEntity f, Player p) {
        return ponder(f, p) != null;
    }

    /** The question, put; null if there is nothing to ask. */
    @Nullable
    static String ask(VillageFolkEntity f, Player p) {
        Case c = ponder(f, p);
        if (c == null) return null;
        f.persona().advice = c;
        f.persona().adviceDay = c.day;
        return question(f, p, c);
    }

    private static String question(VillageFolkEntity f, Player p, Case c) {
        RandomSource r = f.getRandom();
        String o = c.otherName;
        List<String[]> chips = TalkThread.of(f, p).chips;
        chips.clear();
        switch (c.kind) {
            case LOVE -> {
                chips.add(new String[]{ "Tell them", "Go on, tell " + o, "They go and say something to " + o });
                chips.add(new String[]{ "Leave it be", "No, leave it be", "They keep it to themselves" });
                return FolkTalk.pick(r, "Can I ask you something? It's " + o + ". I think about them more than I should. Do I say something?", "You know people. If I asked " + o + " to walk out with me, would I regret it?", "Don't laugh. " + o + ". Should I say something, or is it better left?",
                    "I've been carrying " + o + "'s bucket for a week. I don't even want the water. Do I tell them?", "What would you do, if it was " + o + " and you were me?", "I keep finding reasons to walk past " + o + "'s. Should I stop, or should I knock?");
            }
            case SORRY -> {
                chips.add(new String[]{ "Make it up", "Go and say sorry", "They go and find " + o });
                chips.add(new String[]{ "Leave it be", "No, leave it be", "They keep out of " + o + "'s way" });
                return FolkTalk.pick(r, o + " and I aren't speaking. I can't remember who started it. Should I say sorry?", "It's " + o + ". We've not had a civil word in days. Do I go first?", "You're not from either side of it, so tell me straight. Do I make it up with " + o + "?",
                    "I crossed the road to get away from " + o + " this morning. I felt a fool. Should I put it right?", "How long do you leave a quarrel before it's furniture? It's " + o + ". Should I say sorry?", "If I said sorry to " + o + ", would it look like I was wrong? I was a bit wrong.");
            }
            default -> {
                chips.add(new String[]{ "Take it", "Go for it", "They put in for the place" });
                chips.add(new String[]{ "Stay put", "No, stay where you are", "They stay in the job they have" });
                return FolkTalk.pick(r, cap(o) + " want " + c.trade + ". It's " + coins(c.wage) + " a day. I get " + c.now + ". Should I go for it?", "I could be " + c.trade + ", with " + o + ". " + cap(coins(c.wage)) + " a day, against " + c.now + ". What do you think?",
                    "There's a place going with " + o + ", as " + c.trade + ". More money. I like it where I am, mostly. What would you do?", "Would you leave a job you knew for " + (c.wage - c.now) + " more a day? It's " + o + ". They want " + c.trade + ".",
                    "I've seen a notice. " + cap(c.trade) + ", " + o + ", " + coins(c.wage) + " a day. I've read it four times. Should I?", "Do I look like " + c.trade + " to you? " + cap(o) + " are paying " + coins(c.wage) + " for one. I'm on " + c.now + ".");
            }
        }
    }

    private static String coins(int n) {
        return n + (n == 1 ? " coin" : " coins");
    }

    private static String cap(String s) {
        return FolkTalk.cap(s);
    }

    // ------------------------------------------------------------------ told

    /** The player's answer to it. Null if nothing was asked of them, or it was no answer. */
    @Nullable
    static String talk(VillageFolkEntity f, Player p, String text) {
        Case c = f.persona().advice;
        if (c == null || c.state != State.ASKED || !c.player.equals(p.getUUID())) return null;
        int yes = TalkWords.yesNo(text, c.otherName);
        if (yes == 0) return null;
        RandomSource r = f.getRandom();
        String o = c.otherName;
        c.state = yes > 0 ? State.YES : State.NO;
        c.day = f.level().getDayTime() / 24000L;
        if (yes < 0) {
            return switch (c.kind) {
                case LOVE -> FolkTalk.pick(r, "No. No, you're right. It'll pass.", "That's what I thought you'd say. I wish I'd thought you'd say the other.", "Safer. Yes. Thank you.", "I'll say nothing, then. I'm good at that.", "Right. I'll carry my own bucket.", "I'll leave it. For now.");
                case SORRY -> FolkTalk.pick(r, "Good. I didn't want to.", "Let them come to me, then. Fine by me.", "I'll go on crossing the road. It's good exercise.", "You're right. It'd only start again.", "I'll leave it lie.", "So I'm not wrong. I like this conversation.");
                default -> FolkTalk.pick(r, "You're right. I know where everything is here.", "Better the boss you know.", "I'll stay, then. It's only money. I'll keep saying that.", "I think I wanted you to say that.", "Stay it is. I'd have missed the view.", "Fair enough. I'd have had to learn everybody's name.");
            };
        }
        if (c.kind == Kind.JOB) {
            if (!LabourMarket.putIn(f, c.vacancy, c.wage, c.now)) {
                c.state = State.DONE;
                f.persona().advice = null;
                return FolkTalk.pick(r, "I'll go and... no, look, it's been taken down. That's that, then.", "It's gone. I read it four times and somebody read it once.", "Too late. The notice is down. Never mind.");
            }
            return FolkTalk.pick(r, "Right. I'll put in for it. If I'm rotten at it, I'll say you sent me.", "I will, then. I'll go and put my name down.", "You think so? You really think so? Right.", "I'll do it. Don't tell my boss. My boss will find out. Don't tell them first.", "That settles it. My name's going down.",
                "I needed somebody to say that.");
        }
        String when = f.onShift() && !f.offWorkNow() ? FolkTalk.pick(r, " After work.", " When I'm done here.") : "";
        return c.kind == Kind.LOVE ? FolkTalk.pick(r, "All right. All right! I'll tell them.", "I will. If I stop talking, I'll lose my nerve.", "Oh, no. You've said yes. Now I have to.", "I'm going to do it. Do I look all right?", "Right. What do I say? No, don't tell me. I'll make a mess of it on my own.", "I'll find " + o + ".") + when
            : FolkTalk.pick(r, "I was afraid you'd say that. I'll go and find them.", "You're right. I hate that you're right.", "I'll go first, then. Somebody has to.", "All right. I'll do it quickly, like a splinter.", "I'll tell " + o + " I'm sorry. I'll even mean it.", "Fine. But if they gloat, I'm coming back here.") + when;
    }

    // ------------------------------------------------------------------ done

    /** Told to go and say it, and going (LifeTick.hold), in its own time. True while it is on its way. */
    static boolean hold(ServerLevel level, VillageFolkEntity f) {
        Case c = f.persona().advice;
        if (c == null || f.tickCount % 4 != 0 && c.state != State.YES) return false;
        long dt = level.getDayTime(), day = dt / 24000L;
        if (day - c.day > (c.state == State.DONE ? 14 : 8)) {
            f.persona().advice = null;                                          // never answered, never told: it has moved on
            return false;
        }
        if (c.kind == Kind.JOB && c.state == State.YES) {
            if (f.stationTask().name().equals(c.was) && day - c.day < 4) return false;
            c.good = !f.stationTask().name().equals(c.was);
            c.took = true;
            c.state = State.DONE;
            return false;
        }
        if (c.state != State.YES || c.other == null) return false;
        VillageFolkEntity g = level.getEntity(c.other) instanceof VillageFolkEntity o && o.isAlive() ? o : null;
        if (g == null || g.isSleeping()) return false;
        double d = g.distanceToSqr(f);
        if (d < 3.5 * 3.5 && f.hasLineOfSight(g)) {
            said(level, f, g, c);
            return false;
        }
        if (c.lookDay != day) { c.lookDay = day; c.looked = 0; }
        if (!f.offWorkNow() || dt % 24000L > f.bedtimeTick() - 600 || c.looked > 3000 || d > 170 * 170 || Math.abs(g.getY() - f.getY()) > 14 || Raids.underAlarm(f.ownerId()) || Meetings.busy(f) || Health.laidUp(f)) return false;
        c.looked += 4;
        f.hobbyNow = c.kind == Kind.LOVE ? "looking for " + c.otherName + ", and going over the words" : "off to make it up with " + c.otherName;
        f.lastLeisureTick = f.tickCount;
        if (d < 20 * 20) PassItOn.hail(f, g);
        if (f.getNavigation().isDone() || f.tickCount % 40 < 4) f.walkTo(g.blockPosition(), 1.0D);
        return true;
    }

    /** Said to their face, and how they took it. */
    static void said(ServerLevel level, VillageFolkEntity f, VillageFolkEntity g, Case c) {
        RandomSource r = f.getRandom();
        long day = level.getDayTime() / 24000L;
        String me = f.displayNameCap(), n = g.displayNameCap();
        PassItOn.letGo(g);
        f.getNavigation().stop();
        f.getLookControl().setLookAt(g, 30.0F, 30.0F);
        g.getLookControl().setLookAt(f, 30.0F, 30.0F);
        c.state = State.DONE;
        c.took = true;
        int theirs = g.life().affinity(f.getUUID());
        if (c.kind == Kind.LOVE) {
            if (Courtship.courting(f, g)) { c.good = true; return; }
            boolean may = Courtship.free(f, g) && Courtship.free(g, f) && !Courtship.kin(f, g) && !f.life().clashesWith(g.life());
            c.good = may && (theirs >= Courtship.START - 10 || theirs >= 5 && r.nextInt(60) < theirs + 12);
            if (c.good) {
                g.life().feel(f.getUUID(), me, Math.max(0, Courtship.START - theirs));
                f.life().feel(g.getUUID(), n, Math.max(0, Courtship.START - f.life().affinity(g.getUUID())));
                Courtship.begin(f, g, f.ownerId());                              // its own words, and theirs
                return;
            }
            FolkTalk.speak(f, FolkTalk.pick(r, "I wondered if you'd walk out with me. Some evening. Any evening.", n + ". I like you. There. That's it.", "I've been meaning to say. I think about you. A fair bit.", "Would you... no. Yes. Would you walk with me, one evening?",
                "I'm not good at this. Do you want to go for a walk?", "I'd like to see more of you. That came out wrong. It came out right, actually."));
            g.sayLater(FolkTalk.pick(r, "Oh. That's... I'm sorry. No.", "You're kind. But no.", "I'd rather we stayed as we are. If that's all right.", "I don't think of you like that. I think of you like a wall. A good wall.", "No. Thank you. No.", "I'm flattered. I am. But it's no."), 50);
            f.life().feel(g.getUUID(), n, -8);
            f.persona().remember(day, n + " turned me down, kindly", 5);
            g.persona().remember(day, me + " asked me to walk out, and I said no", 4);
            return;
        }
        boolean hard = g.life().has(Social.Trait.GRUMPY) && r.nextInt(10) < 4 || theirs <= -70 && r.nextInt(2) == 0;
        c.good = !hard;
        FolkTalk.speak(f, FolkTalk.pick(r, n + ". I'm sorry. There, I've said it.", "I'm sorry about before. All of the befores.", "I'd like to stop crossing the road when I see you.", "This is daft, isn't it? I'm sorry.", "I was wrong. Partly. I'm sorry about all of it.", "Can we start again? I'm " + me + "."));
        if (hard) {
            g.sayLater(FolkTalk.pick(r, "It's a bit late for that.", "Are you? Good.", "I'll think about it. I've thought about it. No.", "You'll have to do better than that.", "Noted.", "I'm not ready to be nice to you."), 50);
            f.life().feel(g.getUUID(), n, 6);
            g.life().feel(f.getUUID(), me, 8);
            f.persona().remember(day, "I said sorry to " + n + ", who wouldn't have it", 4);
            return;
        }
        g.sayLater(FolkTalk.pick(r, "So am I. I've been sorry since about the second day.", "Oh, thank goodness. I was running out of roads.", "I can't even remember what it was.", "Took you long enough. Took me longer. Friends?", "Go on, then. Shake on it.", "I'm sorry too. Let's never be this stupid again."), 50);
        f.life().feel(g.getUUID(), n, Math.max(20, 6 - f.life().affinity(g.getUUID())));
        g.life().feel(f.getUUID(), me, Math.max(20, 6 - theirs));
        f.persona().remember(day, "I made it up with " + n, 6);
        g.persona().remember(day, me + " said sorry, and we made it up", 6);
        LifeLog.note(f, day, "Made it up with " + n, null);
        FolkAction.mark(f, FolkAction.Mark.HEART);
        FolkAction.mark(g, FolkAction.Mark.HEART);
        if (f.ownerId() != null) Villages.tell(f.ownerId(), day, me + " and " + n + " have made it up");
    }

    // ------------------------------------------------------------------ and what came of it

    /** In a hello to the player who told it what to do: how it went (once); or the question again, or something new to ask. Null for none of these. */
    @Nullable
    static String greeting(VillageFolkEntity f, Player p) {
        Case c = f.persona().advice;
        if (c == null) return f.persona().affinity(p.getUUID()) >= TRUSTS && f.getRandom().nextInt(3) == 0 ? ask(f, p) : null;
        if (!c.player.equals(p.getUUID())) return null;
        if (c.state == State.ASKED) return question(f, p, c);
        if (c.state == State.NO) return let(f, p, c);
        if (c.state != State.DONE) return null;
        f.persona().advice = null;
        RandomSource r = f.getRandom();
        String o = c.otherName, you = Belonging.first(p);
        int feel;
        String said;
        switch (c.kind) {
            case LOVE -> {
                feel = c.good ? 10 : -2;
                said = c.good ? FolkTalk.pick(r, "I told " + o + ". We're walking out! You said to, and I did, and we are!", you + "! " + o + " said yes. I'd never have, if it wasn't for you.", "I owe you a drink. Several. " + o + " and I are walking out.", "I asked. " + o + " said I'd taken my time. I'm so happy I could be sick.",
                        "You were right about " + o + ". I'm going to be unbearable about it.", "Guess who's walking out with " + o + ". Go on. It's me.")
                    : FolkTalk.pick(r, "I told " + o + ". It was a no. A nice one. I'd rather know. I think.", "Well, I asked " + o + ". We're staying as we are. I've gone off your advice a bit.", o + " said no. I've had a day about it. I'm all right.", "It didn't take, with " + o + ". Thanks for the push, I suppose. I landed badly.",
                        "They turned me down. Kindly. That's worse, isn't it?", "No luck with " + o + ". At least I can stop carrying the bucket.");
            }
            case SORRY -> {
                feel = c.good ? 8 : 0;
                said = c.good ? FolkTalk.pick(r, o + " and I made it up. You were right. Don't let it go to your head.", "I said sorry to " + o + ". " + "They said it back. I feel two stone lighter.", "We're speaking again, me and " + o + ". It turns out I'd missed them.", "It's mended, with " + o + ". Thank you. I'd have left it till one of us died.",
                        "I did it. " + o + " laughed. We both did. What a waste of a quarrel.", "Me and " + o + " are friends again. You should charge for this.")
                    : FolkTalk.pick(r, "I said sorry to " + o + ". They wouldn't have it. I tried, anyway.", o + " wasn't ready to hear it. I've done my half.", "I went first, like you said. " + o + " is still thinking about going second.", "It didn't mend, with " + o + ". It's a bit less broken.", "Well, I said it. " + o + " said nothing. It's a start.",
                        "I tried with " + o + ". Ask me again in a month.");
            }
            default -> {
                feel = c.good ? 8 : 1;
                said = c.good ? FolkTalk.pick(r, "I got it! " + cap(c.trade) + ", with " + o + ". " + cap(coins(c.wage)) + " a day. I'd never have put in for it.", "You're looking at " + c.trade + ". You told me to, and I did.", "I changed jobs. You were right. My feet hurt in a whole new way.", "They took me on, at " + o + ". I'm worth " + coins(c.wage) + " a day now. I keep telling people.",
                        "I start my mornings somewhere else now. Thanks to you, " + you + ".", "I took your advice. " + cap(c.trade) + ". Me!")
                    : FolkTalk.pick(r, "They gave it to somebody else. I'm glad I asked, though.", "I didn't get it. I didn't hate asking. That's new.", "No luck with " + o + ". I'm still where I was. It's all right, where I was.", "They picked another. I've decided I didn't want it.", "I put in for it and didn't get it. Next time.", "Not me, they said. Their loss. I've been practising saying that.");
            }
        }
        if (feel != 0) f.persona().feelFor(p.getUUID(), p.getName().getString(), feel);
        if (c.good) f.persona().remember(f.level().getDayTime() / 24000L, p.getName().getString() + " gave me good advice", 6);
        if (f.ownerId() != null) Standing.stir(f.ownerId(), p.getUUID());
        return said;
    }

    /** Told to let it be: a few days on, how that has turned out. */
    @Nullable
    private static String let(VillageFolkEntity f, Player p, Case c) {
        long day = f.level().getDayTime() / 24000L;
        if (day - c.day < 3) return null;
        f.persona().advice = null;
        RandomSource r = f.getRandom();
        String o = c.otherName;
        if (c.kind == Kind.LOVE && c.other != null && f.level() instanceof ServerLevel level && level.getEntity(c.other) instanceof VillageFolkEntity g) {
            if (!Courtship.free(g, f)) {
                f.persona().feelFor(p.getUUID(), p.getName().getString(), -3);
                return FolkTalk.pick(r, o + "'s with somebody now. I said nothing, like you told me. It's fine.", "Did you hear about " + o + "? Spoken for. I left it be. I left it very well be.", "I never said anything to " + o + ". Somebody else did.");
            }
            return FolkTalk.pick(r, "I never did say anything to " + o + ". It's easier. It isn't easy.", "I've stopped walking past " + o + "'s. Mostly.", "I kept it to myself, about " + o + ". Except for you. And my brother. And the miller.");
        }
        if (c.kind == Kind.SORRY) return FolkTalk.pick(r, o + " and I still aren't speaking. It's quiet. I'll give it that.", "I left it be, with " + o + ". It's still there. Like a stone in your boot.", "I nearly said sorry to " + o + ". I had some bread instead.");
        f.persona().feelFor(p.getUUID(), p.getName().getString(), 2);
        return FolkTalk.pick(r, "I stayed put. I'm glad I did, most days.", "I hear they're run ragged at " + o + "'s. You were right.", "I didn't go for that place. I like knowing where the mugs are.");
    }

    // ------------------------------------------------------------------ for the tests

    @Nullable
    public static String askForTests(VillageFolkEntity f, Player p) {
        return ask(f, p);
    }

    public static boolean holdForTests(ServerLevel level, VillageFolkEntity f) {
        return hold(level, f);
    }

    /** {kind, who, "ASKED" | "YES" | "NO" | "DONE", good} or null. */
    @Nullable
    public static String[] forTests(VillageFolkEntity f) {
        Case c = f.persona().advice;
        return c == null ? null : new String[]{ c.kind.name(), c.otherName, c.state.name(), Boolean.toString(c.good) };
    }
}
