package com.jrpetty.mcassistant.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

import com.jrpetty.mcassistant.village.TalkWords;
import com.jrpetty.mcassistant.village.TalkWords.About;
import com.jrpetty.mcassistant.village.TalkWords.Fact;

/**
 * [talk104] What a player has told a folk about themselves: their line of work, where they are from, what they love and can't stand, what
 * they are building, what they mean to do one day. The folk keeps it (Persona.Opinion.told, saved with it), asks after it another day,
 * gives them what they love when it has some to give, points them at the job, the vote or the page that goes with it, and may tell a
 * friend, once, as its own word: the friend then has it from them, and says so.
 */
public final class PlayerFacts {

    private PlayerFacts() {}

    /** One thing told: what, when, and by whom if not by the player ("" first hand). */
    public record Told(About about, String what, long day, String from) {}

    static final int MOST = 8;

    // ------------------------------------------------------------------ kept with the folk

    static void save(CompoundTag one, Persona.Opinion o) {
        if (o.lastAskedDay >= 0) one.putLong("AskedYou", o.lastAskedDay);
        if (o.lastMentionDay >= 0) one.putLong("Mentioned", o.lastMentionDay);
        if (o.lastViewDay >= 0) one.putLong("ViewDay", o.lastViewDay);
        if (o.agreed != 0) one.putInt("Agreed", o.agreed);
        if (o.differed != 0) one.putInt("Differed", o.differed);
        if (o.told.isEmpty()) return;
        ListTag l = new ListTag();
        for (Told t : o.told) {
            CompoundTag c = new CompoundTag();
            c.putString("About", t.about().name());
            c.putString("What", t.what());
            c.putLong("Day", t.day());
            if (!t.from().isEmpty()) c.putString("From", t.from());
            l.add(c);
        }
        one.put("Told", l);
    }

    static void load(CompoundTag one, Persona.Opinion o) {
        o.lastAskedDay = one.contains("AskedYou") ? one.getLong("AskedYou") : -1;
        o.lastMentionDay = one.contains("Mentioned") ? one.getLong("Mentioned") : -1;
        o.lastViewDay = one.contains("ViewDay") ? one.getLong("ViewDay") : -1;
        o.agreed = one.getInt("Agreed");
        o.differed = one.getInt("Differed");
        for (Tag t : one.getList("Told", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            try {
                o.told.add(new Told(About.valueOf(c.getString("About")), c.getString("What"), c.getLong("Day"), c.getString("From")));
            } catch (IllegalArgumentException ignored) {
                // from a newer version
            }
        }
    }

    @Nullable
    static Told told(Persona.Opinion o, About about) {
        for (Told t : o.told) if (t.about() == about) return t;
        return null;
    }

    /** Learnt: the newest word on a thing stands, and a word from the player themselves over anybody's. True if it is news. */
    static boolean learn(Persona.Opinion o, Fact fact, long day, String from) {
        Told had = told(o, fact.about());
        if (had != null) {
            if (had.what().equals(fact.what()) && (had.from().isEmpty() || !from.isEmpty())) return false;
            if (!from.isEmpty() && had.from().isEmpty()) return false;
            o.told.remove(had);
        }
        o.told.add(0, new Told(fact.about(), fact.what(), day, from));
        while (o.told.size() > MOST) o.told.remove(o.told.size() - 1);
        return had == null || !had.what().equals(fact.what());
    }

    // ------------------------------------------------------------------ hearing it

    /** The player says something of themselves (or answers what it asked them): what it makes of that. Null if they did neither. */
    @Nullable
    static String talk(VillageFolkEntity f, Player p, String text, @Nullable About asked) {
        Fact fact = TalkWords.fact(text);
        if (asked != null && fact == null) {
            String bare = text.trim(), low = bare.toLowerCase(Locale.ROOT);
            if (low.matches(".*\\b(rather not|not telling|none of your|mind your own|never mind|no idea|don't know|dont know|nothing)\\b.*") || low.matches("no\\.?|nope\\.?")) {
                return FolkTalk.pick(f.getRandom(), "Fair enough.", "I only asked.", "Keep it to yourself, then.", "As you like.", "I'll make something up, then.", "No harm in asking.");
            }
            fact = asked == About.AIM ? TalkWords.aim(bare) : null;
            if (fact == null && bare.split(" ").length <= 4 && FolkTalk.understand(bare) == TalkTopic.SAY && TalkWords.follow(bare) == TalkWords.Follow.NONE) {
                fact = switch (asked) {
                    case WORK -> TalkWords.fact("i'm " + (low.startsWith("a ") || low.startsWith("an ") ? low : "a " + low));
                    case FROM -> TalkWords.fact("i'm from " + low);
                    case LOVES -> TalkWords.fact("i love " + low);
                    case HATES -> TalkWords.fact("i hate " + low);
                    case MAKING -> TalkWords.fact("i'm building " + low);
                    case AIM -> TalkWords.aim("i want to " + low.replaceFirst("^to ", ""));
                };
            }
        }
        if (fact == null || MannersMath.read(text).tone().bad()) return null;
        long day = f.level().getDayTime() / 24000L;
        Persona.Opinion op = f.persona().opinionOf(p.getUUID(), p.getName().getString());
        boolean known = told(op, fact.about()) != null;
        boolean news = learn(op, fact, day, "");
        op.lastMentionDay = day;
        if (!known && op.affinity > -40) f.persona().feelFor(p.getUUID(), p.getName().getString(), 1);
        if (!news) return FolkTalk.pick(f.getRandom(), "You said.", "I remember.", "So you told me.", "I've not forgotten.", "Still true, then.", "I'd got that.");
        return f.isBaby() ? FolkTalk.pick(f.getRandom(), "I want to be that.", "Is that good?", "My mum says that's a proper job.", "Can I tell everybody?", "Really? Can I see?", "Oh. I like frogs.")
            : reply(f, p, fact);
    }

    private static String reply(VillageFolkEntity f, Player p, Fact fact) {
        RandomSource r = f.getRandom();
        String what = fact.what(), it = TalkWords.theOne(what);
        TalkThread.T t = TalkThread.of(f, p);
        UUID village = f.ownerId();
        switch (fact.about()) {
            case WORK -> {
                String trade = TalkWords.tradeOf(what), a = FolkTalk.article(what);
                String said;
                if (!trade.isEmpty() && trade.equals(f.stationTask().name())) {
                    said = FolkTalk.pick(r, FolkTalk.cap(a) + "? Then you know. There's nobody else here I can complain to properly.", "One of us, then. Show me your hands. Yes, all right.",
                        FolkTalk.cap(a) + " too. Which end do you start from? No, don't tell me, we'll only argue.");
                } else {
                    said = FolkTalk.pick(r, FolkTalk.cap(a) + ". There's always work for one of those.", FolkTalk.cap(a) + ", are you? I'd not have guessed. I'd have been wrong.",
                        "I knew " + a + " once. Nothing like you.", "We could use " + a + ". Don't tell the hall I said so, they'll want a form.", FolkTalk.cap(a) + ". Well, somebody has to be.", "Good honest work, that. Mostly.");
                }
                // A real opening at it, if the town has one: and the jobs board a button away.
                if (village != null && !trade.isEmpty() && !PlayerJobs.employed(p)) {
                    for (PlayerJobs.Opening o : PlayerJobs.openings(village)) {
                        if (!trade.equals(o.trade())) continue;
                        said += " " + FolkTalk.cap(o.employerName()) + " is looking for one, at " + o.wage() + " a day.";
                        t.chips.add(new String[]{ "See the jobs", "Any jobs for me on the board?", "The town's openings, and what they pay" });
                        break;
                    }
                }
                return said;
            }
            case FROM -> {
                return FolkTalk.pick(r, "From " + what + "? I've never been. Is it like this?", "That's a long way to come for our weather.", FolkTalk.cap(what) + ". I'll nod as if I know where that is.",
                    "And you came here. On purpose?", "You'll miss it. Everybody does, about the third week.", "We had somebody from " + what + " through once. Or they said so.");
            }
            case LOVES -> {
                String mine = FolkTalk.foodWords(f.persona().food());
                if (!mine.isEmpty() && (what.contains(mine) || mine.contains(what))) return FolkTalk.pick(r, "Then we'll get on. I'd walk to the next town for " + mine + ".", "You as well? There'll be none left.", "At last, somebody with sense.");
                return FolkTalk.pick(r, "I'll remember that.", FolkTalk.cap(what) + ". Noted. If I come by any, you'll hear.", "There are worse things to be fond of.", "Each to their own. It's " + mine + " for me.",
                    "Everybody needs something. That's yours, then.", "I'd have said so, looking at you.");
            }
            case HATES -> {
                return FolkTalk.pick(r, "Who doesn't.", "I'll keep them away from you.", "That's fair. I'm the same about wet socks.", "I'll not bring any round, then.", "You and half the town.", "Good to know. You'd be surprised what people give each other here.");
            }
            case MAKING -> {
                return FolkTalk.pick(r, "Are you? I'll come and look when it's up. I'll have opinions.", "Mind the corners. It's always the corners.", "What's it made of? No, let me be surprised.",
                    FolkTalk.cap(it) + ". Good. This place could do with one.", "On your own? You're braver than I am.", "Don't let the council see it till it's finished.");
            }
            default -> {
                boolean lead = what.matches(".*\\b(mayor|run|lead|leader|govern|charge|council|king|queen|rule)\\b.*");
                if (lead && village != null) {
                    long day = f.level().getDayTime() / 24000L;
                    t.chips.add(new String[]{ "When's the vote?", "What's the council deciding?", "The council, and the next vote" });
                    return FolkTalk.pick(r, "Then put your name down at the hall. The next vote's " + Calendar.when(day, Elections.nextVote(village, day)) + ".",
                        "It's not the having it, it's the being shouted at. The vote's " + Calendar.when(day, Elections.nextVote(village, day)) + ", if you mean it.",
                        "People have started with less. Next vote's " + Calendar.when(day, Elections.nextVote(village, day)) + ". Start being nice to everybody now.");
                }
                return FolkTalk.pick(r, "Good. Most people only want their dinner.", "I hope you do. I'd like to see it.", "You'll need better boots.", "Ask me in a year. I'll say I knew you.", "That's a lot to want. Go on, then.", "Say it often enough and somebody will help.");
            }
        }
    }

    // ------------------------------------------------------------------ asking

    /** Now and then, in the middle of a talk that is going well, it asks something back: once a day, and only what it does not know. "" if not now. */
    static String ask(VillageFolkEntity f, Player p, TalkTopic topic) {
        if (f.isBaby() || f.ownerId() == null) return "";
        switch (topic) {
            case HOW, DOING, ABOUT, PEOPLE, VILLAGE, DREAMS, HOBBY -> { }
            default -> {
                return "";
            }
        }
        Persona.Opinion op = f.persona().opinionOf(p.getUUID(), p.getName().getString());
        long day = f.level().getDayTime() / 24000L;
        RandomSource r = f.getRandom();
        if (op.affinity < 0 || op.lastAskedDay == day || f.life().has(Social.Trait.GRUMPY) && r.nextInt(3) != 0 || !always && r.nextInt(5) >= 2) return "";
        About best = switch (topic) {
            case DOING -> About.WORK;
            case ABOUT, PEOPLE -> About.FROM;
            case DREAMS -> About.AIM;
            case HOBBY -> About.LOVES;
            default -> null;
        };
        if (best == null || !wanted(op, p, best)) {
            best = null;
            for (About a : new About[]{ About.WORK, About.FROM, About.LOVES, About.MAKING, About.AIM }) if (wanted(op, p, a)) { best = a; break; }
        }
        if (best == null) return "";
        op.lastAskedDay = day;
        TalkThread.of(f, p).asked = best;
        return " " + switch (best) {
            case WORK -> FolkTalk.pick(r, "And you? What is it you do?", "What's your line of work, anyway?", "I never asked: what do you do, when you're at home?", "What did you do before you came here?");
            case FROM -> FolkTalk.pick(r, "Where are you from, anyway?", "You're not from round here. Where was it?", "What about you? Where's home?", "Where did you come in from?");
            case LOVES -> FolkTalk.pick(r, "What about you? What are you fond of?", "What do you like, then?", "What's your favourite thing to eat? I'll not judge. I will.", "And what makes your day?");
            case MAKING -> FolkTalk.pick(r, "Are you building anything?", "What are you working on, these days?", "You've dust on you. What are you building?", "Anything on the go?");
            default -> FolkTalk.pick(r, "And you? What are you after, in the end?", "What do you want out of it all?", "What would you do, if you could do anything here?", "What about you? Everybody wants something.");
        };
    }

    private static boolean wanted(Persona.Opinion op, Player p, About a) {
        if (a == About.WORK && PlayerJobs.employed(p)) return false;       // it can see what they do
        return told(op, a) == null;
    }

    /** Tests: it asks whenever it may. */
    public static volatile boolean always = false;

    /** The answers offered as buttons: {label, words, tooltip}. Anything else can be typed. */
    static List<String[]> answers(VillageFolkEntity f, Player p, About asked) {
        List<String> l = switch (asked) {
            case WORK -> List.of("I'm a builder", "I'm a miner", "I'm an explorer");
            case FROM -> List.of("I'm from over the hills", "I'm from the coast", "I'm from a long way off");
            case LOVES -> List.of("I love cake", "I love a hot loaf", "I love pumpkin pie");
            case HATES -> List.of("I hate creepers", "I hate the rain");
            case MAKING -> List.of("I'm building a house", "I'm building a farm", "I'm building a tower");
            case AIM -> List.of("I want to run this place", "I want to be rich", "I want to see the world");
        };
        List<String[]> out = new ArrayList<>();
        for (String s : l) out.add(new String[]{ s, s, "Say so, or type your own answer" });
        return out;
    }

    // ------------------------------------------------------------------ bringing it up

    /** Another day: what it remembers of them, said as a greeting. Null if there is nothing, or it said something of the sort lately. */
    @Nullable
    static String greeting(VillageFolkEntity f, Player p, Persona.Opinion op, long day) {
        if (op.told.isEmpty() || op.affinity < 0 || op.lastMentionDay >= day - 1 && op.lastMentionDay >= 0) return null;
        RandomSource r = f.getRandom();
        Told t = op.told.get(r.nextInt(op.told.size()));
        if (t.day() >= day) return null;
        op.lastMentionDay = day;
        return mention(f, p, t);
    }

    static String mention(VillageFolkEntity f, Player p, Told t) {
        RandomSource r = f.getRandom();
        String you = Belonging.first(p), what = t.what(), it = TalkWords.theOne(what), a = FolkTalk.article(what);
        if (!t.from().isEmpty()) {
            return t.from() + switch (t.about()) {
                case WORK -> " tells me you're " + a + ".";
                case FROM -> " says you're from " + what + ".";
                case LOVES -> " says you're fond of " + what + ".";
                case HATES -> " says you can't stand " + what + ".";
                case MAKING -> " tells me you're building " + what + ".";
                case AIM -> " says you want to " + what + ".";
            } + " " + FolkTalk.pick(r, "Is that right?", "I said I'd ask.", "News travels. It hasn't far to go.", "I hope that wasn't a secret.", "They would know.", "So there you are.");
        }
        return switch (t.about()) {
            case WORK -> FolkTalk.pick(r, "Hello, " + you + ". How's life for " + a + "?", "Ah, " + a + ". Just who I'd want if anything broke.", you + ". Still " + a + ", or have you come to your senses?",
                "Busy, " + you + "? " + FolkTalk.cap(a) + " always is, I'm told.", "Here's our " + what + ".", "Morning to the " + what + ". Or whatever time it is.");
            case FROM -> FolkTalk.pick(r, "Hello, " + you + ". Do you ever miss " + what + "?", you + ". What would they be doing now, in " + what + "?", "I was telling somebody about " + what + ". I made most of it up.",
                "Is it this cold in " + what + "?", "Still here, then. " + FolkTalk.cap(what) + " must wonder where you got to.", "Had any word from " + what + "?");
            case LOVES -> FolkTalk.pick(r, "Hello, " + you + ". Had any " + bare(what) + " lately?", "I've not forgotten you like " + what + ".", you + ". No " + bare(what) + " on me, before you ask.",
                "If you've come about " + what + ", I haven't any.", "You and your " + bare(what) + ". Hello.", "I still say " + FolkTalk.foodWords(f.persona().food()) + " beats " + what + ".");
            case HATES -> FolkTalk.pick(r, "Hello, " + you + ". You'd not have liked last night's talk. All " + bare(what) + ".", you + ". No " + bare(what) + " here, you're safe.", "I heard somebody say a good word for " + what + ". I thought of you.",
                "Still can't stand " + what + "?", "Hello. I've checked behind the door for " + bare(what) + ".", "There you are. It's all right, it's only me.");
            case MAKING -> FolkTalk.pick(r, "How's " + it + " coming on, " + you + "?", "Is " + it + " up yet?", "Any further with " + it + "?", "I keep meaning to come and look at " + it + ".", "Hello, " + you + ". Is " + it + " still standing? Good.",
                "Finished " + it + "? No? They never are.");
            case AIM -> FolkTalk.pick(r, "Any nearer, " + you + "? You wanted to " + what + ".", "Hello, " + you + ". Still want to " + what + "?", "I've been thinking about what you said, that you want to " + what + ". I'd back you.",
                "You meant to " + what + ". How's that going?", "I told nobody you want to " + what + ". Nearly nobody.", you + ". If you do " + what + ", don't forget who listened.");
        };
    }

    /** "a hot loaf" → "hot loaf"; "the rain" → "rain". */
    private static String bare(String what) {
        return what.replaceFirst("^(?:a|an|the|my) ", "");
    }

    /** What they are fond of, if it is a thing that can be handed over; or null. For a present that is meant (VillageFolkEntity.present). */
    @Nullable
    static Item favourite(VillageFolkEntity f, Player p) {
        Told t = told(f.persona().opinionOf(p.getUUID(), p.getName().getString()), About.LOVES);
        return t == null ? null : Services.itemNamed(t.what());
    }

    // ------------------------------------------------------------------ word of it

    /** Two folk with a moment: one tells the other a thing the player told it itself. What was only heard goes no further. */
    static boolean passOn(VillageFolkEntity teller, VillageFolkEntity listener, boolean aloud) {
        if (teller.isBaby() || listener.isBaby() || !teller.persona().rolled() || !listener.persona().rolled()) return false;
        long day = teller.level().getDayTime() / 24000L;
        for (var e : teller.persona().players.entrySet()) {
            for (Told t : e.getValue().told) {
                if (!t.from().isEmpty() || day - t.day() > 6) continue;
                Persona.Opinion theirs = listener.persona().players.get(e.getKey());
                if (theirs != null && told(theirs, t.about()) != null) continue;
                Persona.Opinion op = listener.persona().opinionOf(e.getKey(), e.getValue().name);
                learn(op, new Fact(t.about(), t.what()), day, teller.displayNameCap());
                if (aloud) {
                    String who = e.getValue().name;
                    if (teller.level().getPlayerByUUID(e.getKey()) instanceof ServerPlayer sp) who = Belonging.first(sp);
                    RandomSource r = teller.getRandom();
                    FolkTalk.speak(teller, FolkTalk.pick(r, "It turns out ", "I had it from them: ", "You'll like this. ") + who + switch (t.about()) {
                        case WORK -> " is " + FolkTalk.article(t.what());
                        case FROM -> " is from " + t.what();
                        case LOVES -> " is mad on " + t.what();
                        case HATES -> " can't stand " + t.what();
                        case MAKING -> " is building " + t.what();
                        case AIM -> " wants to " + t.what();
                    } + ".");
                    listener.sayLater(FolkTalk.pick(r, "Well, I never.", "Is that so.", "I'll ask about it.", "I could have told you that.", "You do find things out.", "Huh."), 45);
                }
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ for the tests

    public static boolean passOnForTests(VillageFolkEntity teller, VillageFolkEntity listener) {
        return passOn(teller, listener, false);
    }

    public static String toldForTests(VillageFolkEntity f, Player p) {
        StringBuilder sb = new StringBuilder();
        for (Told t : f.persona().opinionOf(p.getUUID(), p.getName().getString()).told) {
            sb.append(t.about()).append('=').append(t.what()).append(t.from().isEmpty() ? "" : " (" + t.from() + ")").append(';');
        }
        return sb.toString();
    }
}
