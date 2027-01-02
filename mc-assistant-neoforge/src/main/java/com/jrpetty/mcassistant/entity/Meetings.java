package com.jrpetty.mcassistant.entity;

import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;

import com.jrpetty.mcassistant.village.Chronicle;
import com.jrpetty.mcassistant.village.TalkWords;

/**
 * [talk104] "Meet me at the tavern tonight." A folk that likes a player enough says yes if it is free then (DayAhead), or says when it is.
 * At the hour it leaves what it is at, walks there, says so when it has come, and waits. Met, it is the warmer for it, remembers it, and
 * stays for a talk; left waiting, it goes home after a while and does not forget that either. A bell, a sickbed or a player who has left
 * the world is nobody's fault. The meeting is saved with the folk and stands on the player's planner.
 */
public final class Meetings {

    private Meetings() {}

    /** How well it must know a player to go out of its way. */
    static final int LIKES = 10;
    /** How long it waits, from the hour or from getting there (ticks), and how long it stays once met. */
    static final int WAIT = 2400, STAY = 1300;
    /** As near as this to each other is met. */
    static final double NEAR = 6.0;

    /** A folk's one meeting. */
    static final class Meeting {
        final UUID player;
        final String name;
        /** "at the tavern", "on the square". */
        final String where;
        final BlockPos at;
        final long when;
        /** It was sent for (PassItOn): it comes to wherever the player is, and who told it. */
        final boolean called;
        final String by;
        /** [care105] Why it is coming of its own accord (Callers): "visit" and "warming" at the player's door, "care" and "ask" wherever they are; "" for one agreed. */
        String kind = "";
        /** What it brings: an item's id, or "". */
        String gift = "";
        int knocks;
        boolean met;
        /** The day time it got there; then the one they met. -1 before. */
        long since = -1;
        int lines;

        Meeting(UUID player, String name, String where, BlockPos at, long when, boolean called, String by) {
            this.player = player;
            this.name = name;
            this.where = where;
            this.at = at.immutable();
            this.when = when;
            this.called = called;
            this.by = by;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("Player", player);
            t.putString("Name", name);
            t.putString("Where", where);
            t.put("At", NbtUtils.writeBlockPos(at));
            t.putLong("When", when);
            t.putBoolean("Called", called);
            t.putString("By", by);
            if (!kind.isEmpty()) t.putString("Kind", kind);
            if (!gift.isEmpty()) t.putString("Gift", gift);
            t.putBoolean("Met", met);
            t.putLong("Since", since);
            return t;
        }

        @Nullable
        static Meeting load(CompoundTag t) {
            if (!t.hasUUID("Player")) return null;
            BlockPos at = NbtUtils.readBlockPos(t, "At").orElse(null);
            if (at == null) return null;
            Meeting m = new Meeting(t.getUUID("Player"), t.getString("Name"), t.getString("Where"), at, t.getLong("When"), t.getBoolean("Called"), t.getString("By"));
            m.kind = t.getString("Kind");
            m.gift = t.getString("Gift");
            m.met = t.getBoolean("Met");
            m.since = t.getLong("Since");
            return m;
        }
    }

    // ------------------------------------------------------------------ asked

    @Nullable
    static String talk(VillageFolkEntity f, Player p, String text) {
        if (!(f.level() instanceof ServerLevel level) || f.ownerId() == null) return null;
        RandomSource r = f.getRandom();
        Meeting had = f.persona().meeting;
        boolean ours = had != null && !had.met && !had.called && had.player.equals(p.getUUID());
        String low = " " + text.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z' ]", " ").replaceAll("\\s+", " ").trim() + " ";
        if (ours && (low.contains(" can't make it ") || low.contains(" cant make it ") || low.contains(" can't come ") || low.contains(" call it off ") || low.contains(" can't meet ")
                || low.contains(" cancel "))) {
            f.persona().meeting = null;
            Planner.drop(p.getUUID(), "meeting", line(f, had));
            return FolkTalk.pick(r, "Thanks for saying. Another time.", "Better told than left standing.", "All right. I'll find something to do.", "Fair enough. These things happen.", "I'll stay in, then. No, it's fine.", "Good of you to come and say so.");
        }
        TalkWords.Meet m = TalkWords.meet(text);
        if (m == null) return null;
        if (f.isBaby()) return FolkTalk.pick(r, "I'm not allowed out on my own.", "You'd have to ask my mum.", "Is it past my bedtime? Then no.", "Can I bring a frog?", "I'm not meant to meet people. You can come and play here.", "Mum says no. I haven't asked. She does, though.");
        int aff = f.persona().affinity(p.getUUID());
        if (aff < -15) return FolkTalk.pick(r, "With you? No.", "I'd sooner not.", "I'm busy. Every time you're free.");
        if (aff < LIKES && !PlayerFamily.isSpouse(f, p)) {
            return FolkTalk.pick(r, "I hardly know you. Say hello a few more times first.", "Let's start with the time of day and work up to it.", "Maybe when I know you better.", "That's kind. I don't go off meeting people I've only just met.",
                "Ask me again when I've got used to you.", "We've not been introduced long enough for that.");
        }
        long dt = level.getDayTime(), today = dt / 24000L, day = today + m.days();
        int now = (int) (dt % 24000L), tick = m.tick();
        String to = m.place().equals("here") ? "here" : m.place().equals("mine") ? "at my house" : m.place().equals("yours") ? "at your house" : (m.place().equals("the square") ? "on " : "at ") + m.place();
        TalkThread.T talk = TalkThread.of(f, p);
        int bed = (int) f.bedtimeTick();
        if (tick == TalkWords.AFTER_WORK) {
            tick = DayAhead.off(f, day) ? 6000 : Math.min(DayAhead.offAt(f) + 500, bed - 1500);
            if (day == today && tick < now + 300) {
                if (now < bed - 1800 && (DayAhead.off(f, day) || now >= DayAhead.offAt(f))) tick = now + 500;
                else { day++; tick = Math.min(DayAhead.offAt(f) + 500, bed - 1500); }
            }
        } else if (day == today && tick < now + 200) {
            if (tick >= 12000 && now < bed - 1800) tick = now + 500;                 // "tonight", and it is already evening
            else {
                talk.chips.add(new String[]{ "Tomorrow, then", "Meet me " + to + " tomorrow at " + hour(tick), "The same, tomorrow" });
                return FolkTalk.pick(r, "It's gone that already. Tomorrow?", "You've missed that one by a bit. Tomorrow, if you like.", "That was earlier. I was there. You weren't. Tomorrow?");
            }
        }
        // Somewhere it knows, near enough to walk to.
        String where;
        BlockPos at;
        Villages.Village v = Villages.get(f.ownerId());
        if (m.place().equals("here")) {
            at = f.blockPosition();
            where = "back here";
        } else if (m.place().equals("mine")) {
            at = houseOf(level, f.ownerId(), p);
            where = "at your house";
            if (at == null) {
                talk.chips.add(new String[]{ "The square, then", "Meet me on the square " + (day > today ? "tomorrow at " : "at ") + hour(tick), "Meet on the square instead" });
                return FolkTalk.pick(r, "You've no house here that I know of. The square?", "Which house? I don't think you've one yet.", "I'd come, if there was somewhere to come to. The square, then?");
            }
        } else if (m.place().equals("yours")) {
            at = Homes.homeOf(f);
            where = "at my house";
            if (at == null) return FolkTalk.pick(r, "I've no house to ask you to. Pick somewhere with a roof.", "Mine's a tent. Let's say the square.", "I haven't one yet. Somewhere else?");
        } else if (m.place().matches("the (?:town |village |market )?(?:square|heart|middle|centre|center|well|fountain|bell)")) {
            at = v == null ? null : v.centre();
            where = "on the square";
        } else if (m.place().matches("the (?:park|green|gardens?)")) {
            at = v == null ? null : Outings.parkSpot(level, v, f.blockPosition());
            where = "in the park";
        } else {
            Guide.Place pl = Guide.match(Guide.places(f, p), m.place());
            at = pl == null ? null : pl.at();
            where = pl == null ? "" : pl.key().equals("work") ? "where I work" : "at " + pl.label();
        }
        if (at == null) return FolkTalk.pick(r, "Where's that? I don't think we've got one.", "I don't know where you mean. The square's easy to find.", "There's nothing by that name here. Somewhere else?");
        if (at.distSqr(f.blockPosition()) > 240.0 * 240.0) return FolkTalk.pick(r, "That's too far to walk for a chat.", "By the time I got there I'd have to turn round.", "Somewhere nearer, if you want me in one piece.");
        long when = day * 24000L + tick;
        if (had != null && !had.met && !had.called && !had.player.equals(p.getUUID()) && Math.abs(had.when - when) < 3000) {
            return "I've said I'd meet " + had.name + " then. " + FolkTalk.pick(r, "Another time?", "I'm in demand. It won't last.", "Tomorrow, maybe.");
        }
        FolkSchedule.Kind then = DayAhead.at(f, day, tick);
        if (then == FolkSchedule.Kind.SLEEP) {
            talk.chips.add(new String[]{ "After work, then", "Meet me " + to + (day > today ? " tomorrow" : "") + " after work", "Earlier, when their work is done" });
            return "I'm in bed by " + FolkSchedule.clock(bed) + ". " + FolkTalk.pick(r, "Sooner than that, if you want me awake.", "I'm no use to anybody after.", "Earlier?");
        }
        if (then == FolkSchedule.Kind.WORK || then == FolkSchedule.Kind.WATCH) {
            if (f.stationTask() == AssistantEntity.StationTask.GUARD) return "I'm on the watch then. " + (f.firstWatch() ? "Before dusk's better." : "Early evening's better, I'm on from midnight.");
            talk.chips.add(new String[]{ "After work, then", "Meet me " + to + (day > today ? " tomorrow" : "") + " after work", "When their work is done" });
            return "I'm at work then. I'm done at " + DayAhead.clockOff(f) + ". " + FolkTalk.pick(r, "After that?", "Any time after.", "The boss counts heads.");
        }
        if (then == FolkSchedule.Kind.LAID_UP) return FolkTalk.pick(r, "I'm not to get out of bed. Come and see me instead.", "Look at me. When I'm better.", "Not like this. Ask me when I'm up.");
        Friends.Invite i = Friends.inviteFor(f.getUUID());
        if (day == today + (i == null ? -9 : i.day - today) && Math.abs(tick - 6000) < 1500) return "I'm at " + i.hostName + "'s for dinner then. After?";
        if (ours) Planner.drop(p.getUUID(), "meeting", line(f, had));
        Meeting set = new Meeting(p.getUUID(), p.getName().getString(), where, TalkThread.ground(f, at), when, false, "");
        f.persona().meeting = set;
        Planner.add(p.getUUID(), when, "meeting", line(f, set), set.at);
        String at2 = (day == today ? "" : Calendar.when(today, day) + " ") + "at " + FolkSchedule.clock(tick);
        String said = where + ", " + at2;
        return (ours ? FolkTalk.pick(r, "Changing your mind? ", "All right, not then, then. ") : "")
            + FolkTalk.pick(r, FolkTalk.cap(said) + ". I'll be there. I'm always early.", "Go on, then. " + FolkTalk.cap(said) + ".", "I'd like that. " + FolkTalk.cap(said) + ".", FolkTalk.cap(said) + ". Don't leave me standing.",
                "You've talked me into it. " + FolkTalk.cap(said) + ".", FolkTalk.cap(said) + ". I'll wear the good coat. It's the only coat.")
            + (then == FolkSchedule.Kind.BREAK ? FolkTalk.pick(r, " That's my break.", " I'll have my break then.", " I've a break about then. Consider it taken.")
                : tick < 12500 && f.level().isRaining() ? " Rain or no rain." : "");
    }

    private static String hour(int tick) {
        int h = (tick / 1000 + 6) % 24;
        return h < 8 ? h + " in the morning" : Integer.toString(h);
    }

    /** What stands on the planner. */
    private static String line(VillageFolkEntity f, Meeting m) {
        String where = m.where.equals("at my house") ? "at their house" : m.where.equals("where I work") ? "where they work" : m.where.equals("back here") ? "where you asked them" : m.where;
        return "Meet " + f.displayNameCap() + " " + where;
    }

    /** The player's house in this town: one they own, the one the town built them, or their family's. */
    @Nullable
    static BlockPos houseOf(ServerLevel level, UUID village, Player p) {
        Homes.Home h = null;
        for (Homes.Home one : Homes.homes(village).values()) if (p.getUUID().equals(one.landlord) && one.members.isEmpty()) { h = one; break; }
        if (h != null) return h.anchor;
        Chronicle.Guest g = Chronicle.guest(village, p.getUUID());
        if (g != null && g.built) return new BlockPos((int) g.x, (int) g.y, (int) g.z);
        return PlayerFamily.homeOf(village, p.getUUID());
    }

    /** Sent for ("Ada says you wanted me"): it comes to the player when its work is done, or now if it is. */
    static void call(VillageFolkEntity f, UUID player, String name, String by) {
        Meeting had = f.persona().meeting;
        if (had != null && !had.met && !had.called) return;                 // it has somewhere to be
        long dt = f.level().getDayTime();
        int now = (int) (dt % 24000L);
        long when = dt + 100;
        if (f.onShift() && !f.offWorkNow() && now < DayAhead.offAt(f)) when = dt - now + DayAhead.offAt(f) + 200;
        f.persona().meeting = new Meeting(player, name, "you", f.blockPosition(), when, true, by);
    }

    // ------------------------------------------------------------------ kept

    /** Its meeting, a beat of it (LifeTick.hold): on the way, waiting, or in the player's company. True while it is about it. */
    static boolean hold(ServerLevel level, VillageFolkEntity f) {
        Meeting m = f.persona().meeting;
        if (m == null) return false;
        long now = level.getDayTime();
        ServerPlayer p = level.getPlayerByUUID(m.player) instanceof ServerPlayer sp && sp.isAlive() && !sp.isSpectator() ? sp : null;
        if (m.met) return company(level, f, m, p, now);
        double far = Math.sqrt(m.at.distSqr(f.blockPosition()));
        if (now < m.when - (m.called ? 0 : 200 + (long) Math.min(2400, far * 9))) return false;
        if (Raids.underAlarm(f.ownerId()) || Health.laidUp(f)) return false;
        if (now > m.when + 12000 || now > Math.max(m.when, m.since) + (m.kind.isEmpty() ? WAIT : Callers.WAIT) && m.since >= 0) {
            leave(level, f, m, p);
            return false;
        }
        BlockPos to = m.at;
        if (m.called) {
            if (p == null || p.distanceToSqr(f) > 180.0 * 180.0) {
                if (now > m.when + WAIT) f.persona().meeting = null;
                return false;
            }
            to = p.blockPosition();
        }
        f.hobbyNow = !m.kind.isEmpty() ? Callers.doing(m) : m.since >= 0 ? "waiting for " + m.name + " " + m.where : m.called ? "on the way to see " + m.name : "off to meet " + m.name;
        f.lastLeisureTick = f.tickCount;
        if (p != null && p.distanceToSqr(f) < NEAR * NEAR && (m.called || m.since >= 0 || far < 12)) {
            meet(level, f, m, p, true);
            return true;
        }
        if (far > 3.5 && !m.called || m.called) {
            if (f.getNavigation().isDone() || m.called && f.tickCount % 60 < 4) f.walkTo(m.called ? to : m.at, 0.95D);
            if (!m.called || m.since >= 0) return true;
            if (now > m.when + 6000) f.persona().meeting = null;                 // it could not get to them
            return true;
        }
        if (m.since < 0) {
            m.since = now;
            f.getNavigation().stop();
            if (p != null) Friends.toast(p, f, "meeting", m.kind.isEmpty() ? "Is " + (m.where.equals("at my house") ? "at home" : m.where) + ", waiting for you." : "Is at your door.");
        }
        if (!m.kind.isEmpty()) Callers.knock(level, f, m, now);
        if (f.getNavigation().isDone() && f.tickCount % 80 < 4) {
            f.getLookControl().setLookAt(f.getX() + f.getRandom().nextInt(13) - 6, f.getEyeY(), f.getZ() + f.getRandom().nextInt(13) - 6);
        }
        return true;
    }

    /** On its way to a meeting, waiting at one, or in company (not merely with one agreed for later). */
    static boolean busy(VillageFolkEntity f) {
        Meeting m = f.persona().meeting;
        return m != null && (m.met || m.since >= 0 || f.level().getDayTime() > m.when - 400);
    }

    /** They have met: both the better for it. Says so aloud unless the words are wanted for the talk screen. */
    static String meet(ServerLevel level, VillageFolkEntity f, Meeting m, ServerPlayer p, boolean aloud) {
        RandomSource r = f.getRandom();
        long now = level.getDayTime(), day = now / 24000L;
        String you = Belonging.first(p), said;
        Persona.Opinion op = f.persona().opinionOf(p.getUUID(), p.getName().getString());
        if (op.lastTalkDay < 0) op.lastTalkDay = day;                       // [care105] met, if never spoken to: no "A new face!" after coming to their door
        m.met = true;
        m.since = now;
        f.getNavigation().stop();
        f.getLookControl().setLookAt(p, 30.0F, 30.0F);
        if (!m.kind.isEmpty()) {
            said = Callers.met(level, f, m, p, day);
        } else if (m.called) {
            said = FolkTalk.pick(r, m.by + " said you wanted me.", "You sent for me? I came as I was.", m.by + " found me. What is it?", "Here I am, " + you + ". What's the matter?", "I'm told you're after me.", "Well? " + m.by + " was very mysterious about it.");
        } else {
            said = now > m.when + 900 ? FolkTalk.pick(r, "There you are. I'd started on what I'd say if you didn't come.", "You came. I'd nearly stopped looking.", "I'd given you till the next cloud.", you + ". Late, but here. I'll take it.", "I was about to start talking to the post.", "Better late. Sit down.")
                : FolkTalk.pick(r, you + ". On time. That's one up on most.", "There you are, " + you + ".", "You came. Good.", "Well, here we are.", "I said I'd be here, didn't I?", "I got here first. I always do. It's a sickness.");
            f.persona().feelFor(p.getUUID(), p.getName().getString(), 6);
            f.persona().remember(day, p.getName().getString() + " met me " + m.where, 4);
            LifeLog.note(f, day, "Met " + p.getName().getString() + " " + m.where, null);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, f.getX(), f.getEyeY() + 0.4, f.getZ(), 5, 0.4, 0.3, 0.4, 0.0);
            if (f.ownerId() != null) Standing.stir(f.ownerId(), p.getUUID());
        }
        if (aloud) FolkTalk.speak(f, said);
        return said;
    }

    /** Together for a while: it keeps by the player, with a word now and then, and then it is off. */
    private static boolean company(ServerLevel level, VillageFolkEntity f, Meeting m, @Nullable ServerPlayer p, long now) {
        if (p == null || now - m.since > (m.called ? 300 : STAY) || now < m.since || p.distanceToSqr(f) > 24 * 24 || Raids.underAlarm(f.ownerId())) {
            f.persona().meeting = null;
            if (p != null && !m.called && p.distanceToSqr(f) < 400) {
                FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), "Right. I've things to do. This was nice.", "I'll be off. Same again some time?", "Well. That's my evening made.", "I'd better go, before I'm missed.", "Good to see you, " + Belonging.first(p) + ".", "That's me. Mind how you go."));
            }
            return false;
        }
        f.hobbyNow = "with " + m.name;
        f.lastLeisureTick = f.tickCount;
        if (p.distanceToSqr(f) > 16) {
            if (f.getNavigation().isDone()) f.walkTo(p.blockPosition(), 0.9D);
            return true;
        }
        f.getNavigation().stop();
        f.getLookControl().setLookAt(p, 30.0F, 30.0F);
        if (!m.called && m.lines < 3 && now - m.since > 300L * (m.lines + 1)) {
            m.lines++;
            RandomSource r = f.getRandom();
            String line = null;
            if (m.lines == 2 && f.ownerId() != null) {
                for (Villages.News n : Villages.news(f.ownerId())) if (now / 24000L - n.day() <= 3) { line = "Did you hear? " + FolkTalk.cap(n.text()) + "."; break; }
            }
            if (line == null && !m.kind.isEmpty()) line = Callers.company(f, p, r);
            if (line == null) line = FolkTalk.pick(r, "It's good to be out of the house.", "I don't get asked places much. Don't make a face.", "This is nicer than " + f.persona().hobby().doing + ". Don't tell anyone.", "You can see everybody from here. That's half the fun.",
                "I had something to tell you. It's gone.", "So. What have you been up to?", "I could eat.", "Somebody will talk about this. Let them.");
            FolkTalk.speak(f, line);
        }
        return true;
    }

    /** The hour is past and it waited: whose fault it was, and what it makes of it. */
    private static void leave(ServerLevel level, VillageFolkEntity f, Meeting m, @Nullable ServerPlayer p) {
        f.persona().meeting = null;
        if (!m.kind.isEmpty()) {
            Callers.nobodyIn(level, f, m);
            return;
        }
        if (m.called || m.since < 0 || p == null) return;                     // it never got there, or they have left the world: nobody's fault
        long day = level.getDayTime() / 24000L;
        int hurt = f.life().has(Social.Trait.EASYGOING) ? -2 : f.life().has(Social.Trait.GRUMPY) ? -7 : -4;
        f.persona().feelFor(m.player, m.name, hurt);
        f.persona().remember(day, m.name + " left me waiting " + m.where, -3);
        LifeLog.note(f, day, "Waited for " + m.name + " " + m.where + ", who never came", null);
        p.sendSystemMessage(Component.literal(f.displayNameCap() + " waited for you " + (m.where.equals("at my house") ? "at home" : m.where) + ", and has given up. They'll mention it."));
    }

    /** A hello from the one it is to meet: it is met there and then if it is the place and near the time; else a word on it. Null if there is no meeting between them. */
    @Nullable
    static String greeting(VillageFolkEntity f, Player p) {
        Meeting m = f.persona().meeting;
        if (m == null || m.met || !m.player.equals(p.getUUID()) || !(f.level() instanceof ServerLevel level) || !(p instanceof ServerPlayer sp)) return null;
        long now = level.getDayTime();
        if (!m.kind.isEmpty() && !m.called && m.since < 0) return null;             // on its way to call: nothing to say of it yet
        if (m.called || now > m.when - 700 && m.at.distSqr(f.blockPosition()) < 12 * 12) return meet(level, f, m, sp, false);
        if (now > m.when) return FolkTalk.pick(f.getRandom(), "I know, I know, I'm on my way.", "I'm coming, I'm coming. Walk with me?", "You've caught me late. Don't tell anyone.");
        String when = Calendar.when(now / 24000L, m.when / 24000L), at = FolkSchedule.clock(m.when);
        return FolkTalk.pick(f.getRandom(), "I've not forgotten: " + m.where + ", " + (when.equals("today") ? "" : when + " ") + "at " + at + ".", "Couldn't wait? It's " + at + " we said.", at + ", " + m.where + ". I'll be there.",
            "You're early. It's " + (when.equals("today") ? "" : when + " ") + at + ".", "Still on for " + at + "?", "I'm looking forward to it. " + FolkTalk.cap(m.where) + ", " + at + ".");
    }

    // ------------------------------------------------------------------ for the tests

    /** {where, the hour, "set" | "waiting" | "met"} or null. */
    @Nullable
    public static String[] forTests(VillageFolkEntity f) {
        Meeting m = f.persona().meeting;
        return m == null ? null : new String[]{ m.where, FolkSchedule.clock(m.when), m.met ? "met" : m.since >= 0 ? "waiting" : "set", m.at.toShortString() };
    }

    public static void endForTests(VillageFolkEntity f) {
        f.persona().meeting = null;
    }

    public static boolean holdForTests(ServerLevel level, VillageFolkEntity f) {
        return hold(level, f);
    }
}
