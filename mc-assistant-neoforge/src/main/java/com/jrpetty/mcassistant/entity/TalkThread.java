package com.jrpetty.mcassistant.entity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;

import com.jrpetty.mcassistant.village.TalkWords;

/**
 * [talk104] What a folk and a player were just talking about, so that a talk goes somewhere: "Why?", "Go on", "Really?" and "And you?"
 * are answered about the last thing said, "Where are they?" about the last person named, and the same thing is not said twice in one
 * talk. Whatever it answers is so: the reasons are its own (what it remembers of somebody, what its trade is for, what it is short of),
 * the news is the town's, and there comes a point where that is the whole of it.
 *
 * <p>Held by folk and player for a couple of minutes after the last word, never saved: a talk is a talk.
 */
public final class TalkThread {

    private TalkThread() {}

    /** How long after the last word a "Why?" is still about it (ticks). */
    static final int LIVE = 2400;
    /** How many times it can be asked to go on about one thing. */
    static final int MOST_MORE = 3;

    /** One talk. */
    static final class T {
        long at;
        /** What it last spoke of; PEOPLE with {@link #whom} set and {@link #person} is one folk. */
        TalkTopic topic = TalkTopic.SAY;
        @Nullable UUID whom;
        String whomName = "";
        boolean person;
        int more;
        final Set<String> said = new HashSet<>();
        /** What it asked the player about themselves, waiting on the answer. */
        @Nullable TalkWords.About asked;
        /** [alike107] The matter it has given its view of and wants theirs on (ViewBook), or -1. */
        int view = -1;
        /** The day they last spoke before today: -1 never, -2 not worked out (they have spoken today already). */
        long since = -2;
        /** The last answer leaned on the one before: the topic stands. */
        boolean kept;
        /** Buttons of the last answer's own: {label, what is said, tooltip}. */
        final List<String[]> chips = new ArrayList<>();
    }

    private static final Map<String, T> TALKS = new ConcurrentHashMap<>();

    public static void resetForTests() {
        TALKS.clear();
    }

    /** The talk going on between them, begun afresh if the last was a while ago. */
    static T of(VillageFolkEntity f, Player p) {
        String k = f.getUUID() + "/" + p.getUUID();
        long now = f.level().getGameTime();
        T t = TALKS.get(k);
        if (t == null || now - t.at > LIVE || now < t.at) {
            if (TALKS.size() > 512) TALKS.values().removeIf(o -> now - o.at > LIVE);
            t = new T();
            t.at = now;
            TALKS.put(k, t);
        }
        return t;
    }

    /** What the player typed, with "they" and "him" made the name of the last person spoken of. */
    static String words(VillageFolkEntity f, Player p, String text) {
        T t = TALKS.get(f.getUUID() + "/" + p.getUUID());
        if (t == null || t.whomName.isEmpty() || f.level().getGameTime() - t.at > LIVE) return text;
        String who = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z' ]", "").trim();
        if (who.equals("who's that") || who.equals("whos that") || who.equals("who is that") || who.equals("who")) return "Who is " + t.whomName + "?";
        return TalkWords.named(text, t.whomName);
    }

    /** An answer given: what it was about, whom it named, and every sentence of it, not to be said again in this talk. */
    static void note(VillageFolkEntity f, Player p, TalkTopic topic, String text, String said) {
        T t = of(f, p);
        t.at = f.level().getGameTime();
        TalkTopic meant = topic == TalkTopic.SAY ? FolkTalk.understand(text) : topic;
        if (t.kept) {
            t.kept = false;
        } else {
            VillageFolkEntity asked = text.isEmpty() ? null : FolkTalk.mentioned(f, text.toLowerCase(Locale.ROOT));
            boolean same = asked != null ? t.person && asked.getUUID().equals(t.whom) : !t.person && t.topic == meant;
            if (!same) {
                t.topic = meant;
                t.more = 0;
                t.said.clear();
            }
            t.person = asked != null;
            if (asked != null) named(t, asked);
        }
        if (!t.person) {
            VillageFolkEntity last = lastNamed(f, said);
            if (last != null) named(t, last);
        }
        for (String s : sentences(said)) t.said.add(gist(s));
    }

    private static void named(T t, VillageFolkEntity g) {
        t.whom = g.getUUID();
        t.whomName = g.displayNameCap();
    }

    /** The last of the town's folk named in these words, not the one speaking; or null. */
    @Nullable
    static VillageFolkEntity lastNamed(VillageFolkEntity f, String said) {
        if (f.ownerId() == null || said.isEmpty()) return null;
        String t = " " + said.replaceAll("[^A-Za-z ]", " ") + " ";
        VillageFolkEntity best = null;
        int at = -1;
        for (AssistantEntity a : Villages.folkOf(f.ownerId())) {
            if (!(a instanceof VillageFolkEntity g) || g == f) continue;
            String n = g.displayNameCap();
            int i = n.length() < 3 ? -1 : t.lastIndexOf(" " + n + " ");
            if (i > at) { at = i; best = g; }
        }
        return best;
    }

    static List<String> sentences(String said) {
        List<String> out = new ArrayList<>();
        for (String s : said.split("(?<=[.!?…])\\s+")) if (!s.isBlank()) out.add(s.trim());
        return out;
    }

    static String gist(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("^and |, too\\W*$", "").replaceAll(", (?:today|yesterday|\\d+ days ago)\\W*$", "").replaceAll("[^a-z0-9]+", " ").trim();   // when it was is no part of it
    }

    // ------------------------------------------------------------------ the answers

    /**
     * The words of a talk between people (typed, or a button that types them): a time and a place to meet, a word to be passed on, its
     * plans, where somebody is, something the player says of themselves, and "Why?". Null where they are none of these.
     */
    @Nullable
    static String talk(VillageFolkEntity f, Player p, String text) {
        if (f.ownerId() != null && f.persona().affinity(p.getUUID()) < 0
                && Standing.of(f.ownerId(), p.getUUID(), f.level().getGameTime()).title() == Standing.Title.OUTCAST) return null;   // nobody will talk to them
        T t = of(f, p);
        t.chips.clear();
        String lower = text.toLowerCase(Locale.ROOT);
        VillageFolkEntity who = FolkTalk.mentioned(f, lower);
        String said = Advice.talk(f, p, text);                                   // [care105] what it asked you to help it decide
        if (said == null) said = PassItOn.talk(f, p, text, who);
        if (said == null) said = HomeOrders.talk(f, p, text);                    // [carry106] "bring 32 oak logs to my house"
        if (said != null && HomeOrders.asked(f, p)) {
            t.chips.add(new String[]{ "Yes, send it", "Yes, send it", "The coins now, and a courier brings it" });
            t.chips.add(new String[]{ "No, thanks", "No thanks", "Leave it" });
        }
        if (said == null) said = Meetings.talk(f, p, text);
        if (said == null) said = DayAhead.talk(f, p, lower);
        if (said == null && t.view >= 0) said = Views.talk(f, p, t, text);           // [alike107] with it or against it, on what it just said
        else t.view = -1;
        if (said == null && who != null) said = somebody(f, p, who, lower);
        if (said != null) {
            t.asked = null;
            return said;
        }
        TalkWords.About asked = t.asked;
        t.asked = null;
        said = PlayerFacts.talk(f, p, text, asked);
        return said != null ? said : follow(f, p, t, TalkWords.follow(text));
    }

    /** "Why?", "Go on", "Really?", "And you?". Null if there is nothing it could be about, or it was none of them. */
    @Nullable
    private static String follow(VillageFolkEntity f, Player p, T t, TalkWords.Follow what) {
        if (what == TalkWords.Follow.NONE) return null;
        RandomSource r = f.getRandom();
        boolean fresh = t.topic == TalkTopic.SAY && !t.person && t.said.isEmpty();
        t.kept = true;
        if (fresh) {
            return switch (what) {
                case WHY -> FolkTalk.pick(r, "Why what?", "You'll have to start somewhere before I can tell you why.", "Why anything?", "Why not?",
                    "Is this about something?", "Give me a clue.");
                case YOU -> f.isBaby() ? FolkTalk.pick(r, "I'm me.", "I'm fine. Are you?") : FolkTalk.howAreYou(f);
                default -> FolkTalk.pick(r, "Go on with what?", "I hadn't started.", "More of what?", "You've lost me already.", "We'd not got anywhere yet.",
                    "Ask me something first.");
            };
        }
        if (f.isBaby()) {
            return switch (what) {
                case WHY -> FolkTalk.pick(r, "Because.", "Dunno.", "It just is.", "Why do you want to know?", "Nobody told me why.", "I asked that. They said \"later\".");
                case REALLY -> FolkTalk.pick(r, "Yes.", "I don't tell lies. Not on a school day.", "Cross my heart.", "Really really.", "Ask anybody.", "Mostly.");
                case YOU -> FolkTalk.pick(r, "I'm not allowed one yet.", "When I'm big.", "I like frogs.", "Same as you, but smaller.", "Me? I'm it.", "I'll tell you when I've decided.");
                default -> FolkTalk.pick(r, "That's all of it.", "And then I went home.", "And then nothing.", "That's the end.", "I forgot the rest.", "There isn't any more.");
            };
        }
        return switch (what) {
            case WHY -> why(f, p, t);
            case MORE -> more(f, p, t);
            case REALLY -> really(f, p, t);
            default -> t.topic == TalkTopic.OPEN || t.topic == TalkTopic.HOW ? FolkTalk.howAreYou(f) : ownAnswer(f, r);
        };
    }

    /** "And you?", once the talk has been about the player. */
    private static String ownAnswer(VillageFolkEntity f, RandomSource r) {
        Persona me = f.persona();
        return FolkTalk.pick(r, "Me? " + FolkTalk.cap(me.hobby().doing) + ", and " + FolkTalk.foodWords(me.food()) + " after. That's a good day.",
            "Oh, I want " + me.ambition().hope + ". Don't laugh.", "I'm the " + f.stationTask().title.toLowerCase(Locale.ROOT) + ". That's most of it.",
            "Not much to tell. I " + me.quirkOfMine() + ", they say.", "Me? " + FolkTalk.foodWords(me.food()) + " and an early night.",
            "I'm simpler than I look. Ask me about " + me.hobby().word + ".");
    }

    // ------------------------------------------------------------------ hello again

    /** A hello, when there is something between them to say first: what came of a word sent, a meeting, or that it has been a while. Null if not. */
    @Nullable
    static String greeting(VillageFolkEntity f, Player p, Persona.Opinion op, long day) {
        T t = of(f, p);
        String word = PassItOn.greeting(f, p);
        if (word != null) return word;
        String meeting = Meetings.greeting(f, p);
        if (meeting != null) return meeting;
        String asks = Advice.greeting(f, p);                                     // [care105] what came of your advice; something it can't decide
        if (asks != null) return asks;
        String sees = Noticing.greeting(f, p);                                   // [care105] the state of you
        if (sees != null) return sees;
        long away = t.since < 0 ? 0 : day - t.since;
        long since = t.since;
        t.since = -2;
        if (away < 4 || op.affinity < 8 || PlayerFamily.isSpouse(f, p)) return null;
        RandomSource r = f.getRandom();
        String you = Belonging.first(p);
        String how = away >= 28 ? "an age" : away >= 14 ? "a fortnight, if not more" : away >= 9 ? "more than a week" : away >= 6 ? "a week, near enough" : away + " days";
        String said = FolkTalk.pick(r, you + "! It's been " + how + ". Where did you get to?", "Look who it is. " + FolkTalk.cap(how) + ", I make it.", "I'd started to think you'd gone for good, " + you + ".", you + ". " + FolkTalk.cap(how) + ". Not that I counted. I counted.",
            "There you are. It's been " + how + ".", "You're back! It's been " + how + ", " + you + ".");
        if (f.ownerId() != null && op.affinity >= 20) {
            for (Villages.News n : Villages.news(f.ownerId())) {
                if (n.day() <= since || n.text().startsWith(f.displayNameCap() + " ")) continue;
                said += " You missed a bit: " + n.text() + ".";
                break;
            }
        }
        return said;
    }

    // ------------------------------------------------------------------ why

    private static String why(VillageFolkEntity f, Player p, T t) {
        VillageFolkEntity g = t.person ? folk(f, t.whom) : null;
        List<String> given = new ArrayList<>();
        if (g != null) {
            given = whyOf(f, g);
        } else switch (t.topic) {
            case HOW -> {
                for (String w : f.persona().moodWhy()) {
                    String deep = deeper(f, w);
                    if (deep != null) given.add(deep);
                    else given.add(FolkTalk.reason(f, w));
                }
                if (given.isEmpty()) given.add(FolkTalk.pick(f.getRandom(), "No reason. Some days just are.", "I couldn't tell you. It'll pass, or it won't."));
            }
            case DOING, WORKINGS, KNACK, SHORT, ORDERS -> {
                given.add(purpose(f));
                if (f.level() instanceof ServerLevel level && f.ownerId() != null) {
                    List<Villages.Need> needs = Villages.needs(level, f.ownerId());
                    if (!needs.isEmpty()) given.add("And what the town's after just now is " + needs.get(0).what() + ", so nobody's idle for long.");
                }
            }
            case DREAMS -> given.add(hope(f));
            case HOBBY, ABOUT -> given.add(pleasure(f));
            case VILLAGE, COUNCIL -> {
                if (f.level() instanceof ServerLevel level && f.ownerId() != null) {
                    Contentment.View c = Contentment.of(level, f.ownerId());
                    if (!c.bad().isEmpty()) given.add("Ask anybody and they'll say the same: " + c.bad().get(0) + ".");
                    if (!c.good().isEmpty()) given.add("It's not all bad, mind. " + FolkTalk.cap(c.good().get(0)) + ".");
                }
            }
            case JOKE -> given.add(FolkTalk.pick(f.getRandom(), "If I have to explain it, it wasn't a joke.", "Think about it. Take your time.",
                "It's funnier at the tavern.", "It got a laugh yesterday.", "You had to know the chicken.", "Never mind."));
            case REPUTE -> { }
            default -> {
                String not = whyNot(f, p);
                if (not != null) given.add(not);
            }
        }
        if (g == null && (t.topic == TalkTopic.REPUTE || given.isEmpty())) {
            String seen = Witness.aboutYou(f, p);
            if (seen == null) seen = Witness.townWord(f, p);
            if (seen != null) given.add(seen);
        }
        String said = unsaid(t, given, 2);
        t.more++;
        return said != null ? said : FolkTalk.pick(f.getRandom(), "I've told you why.", "That's the only why I have.", "Does everything need a reason?", "I don't know. Honestly.",
            "You'd have to ask somebody cleverer.", "It's how it is.");
    }

    /** What lies behind a mood, where the town or its own life knows it; null where the reason as given is all there is. */
    @Nullable
    private static String deeper(VillageFolkEntity f, String why) {
        RandomSource r = f.getRandom();
        switch (why) {
            case "hungry", "short" -> {
                if (f.level() instanceof ServerLevel level && f.ownerId() != null) {
                    for (Villages.Need n : Villages.needs(level, f.ownerId())) {
                        if (n.task() == Villages.Task.FOOD) return FolkTalk.pick(r, "There isn't enough in the stores to go round. The farmers are doing what they can.",
                            "The larder's low. More fields would do it, and more hands in them.", "We've more mouths than loaves just now.");
                    }
                }
                return FolkTalk.pick(r, "I worked through my dinner. My own fault.", "There's food in the stores. I've not been to get it.");
            }
            case "rough" -> {
                return f.bedPos() == null ? FolkTalk.pick(r, "I've no bed of my own yet. There's a list, and I'm on it.", "The builders can only put up so many houses. I'm waiting on mine.",
                        "No house, no bed. It's not complicated.")
                    : FolkTalk.pick(r, "I've a good bed. I just never got to it.", "Up half the night. Not the bed's fault.");
            }
            case "friends" -> {
                List<Social.Bond> l = f.life().friends();
                return l.isEmpty() ? null : l.size() == 1 ? l.get(0).name + ", mostly. You only need the one." : l.get(0).name + " and " + l.get(1).name + ". They'd turn out for me in the rain.";
            }
            case "lonely" -> {
                return FolkTalk.pick(r, "Everybody's busy. So am I. That's how it happens.", "I'm no good at going up to people.", "You're the first to ask, if that tells you anything.");
            }
            case "stuck" -> {
                List<String> missing = f.missingEssentials();
                return missing.isEmpty() ? null : "Somebody has to make me " + FolkTalk.article(missing.get(0)) + ", and somebody has to find what it's made of. You see how it goes.";
            }
            case "shortpaid" -> {
                return FolkTalk.pick(r, "The town owes more than it takes. We're the ones who find out first.", "There's only so much in the chest, and a lot of hands out for it.");
            }
            case "busy" -> {
                return purpose(f);
            }
            case "rain" -> {
                return "Nobody has ever given me a good reason for rain.";
            }
            default -> {
                return null;
            }
        }
    }

    /** What its trade is for, in its own words. */
    static String purpose(VillageFolkEntity f) {
        RandomSource r = f.getRandom();
        return switch (f.stationTask()) {
            case FARM -> FolkTalk.pick(r, "Because everybody here eats, and most of them don't grow anything.", "Stop farming for a week and see who complains first.");
            case WOOD -> FolkTalk.pick(r, "Every roof here was a tree I knew.", "No timber, no houses. No houses, tents.");
            case MINE -> FolkTalk.pick(r, "Picks, blades, buckets, rails. It's all down there, and it won't walk up.", "The town's built out of what comes up that shaft.");
            case RANCH -> FolkTalk.pick(r, "Wool for beds, meat for the pot, and they're better company than some.", "Somebody has to stay on the right side of the cows.");
            case GUARD -> FolkTalk.pick(r, "So that the rest of them can sleep. They do, too. I can hear them.", "Because the last time nobody watched, something came in.");
            case SMELT -> FolkTalk.pick(r, "What comes out of the mine's no use to anybody until it's been through my fire.", "Ore's just heavy stone until somebody cooks it.");
            case FISH -> FolkTalk.pick(r, "It's dinner, and it's quiet.", "The fields have bad weeks. The water doesn't.");
            case STORE -> FolkTalk.pick(r, "If I didn't, nobody would ever find anything again.", "They'd have wheat in with the gravel by noon.");
            case HAUL -> FolkTalk.pick(r, "It's all in the wrong place until I've moved it.", "The mason's here and the stone's there. That's the job.");
            case SMITH -> FolkTalk.pick(r, "Try felling a tree with your hands.", "Every trade in this town starts with me and ends with me, when it snaps.");
            case TAILOR -> FolkTalk.pick(r, "Beds. People think it's the clothes, but it's beds.", "Because it gets cold, and they've no idea how wool works.");
            case BEEKEEP -> FolkTalk.pick(r, "Honey, wax, and the fields do better for the bees.", "The bees do the work. I do the apologising.");
            case BREW -> FolkTalk.pick(r, "It gets the watch back on its feet.", "A cut that isn't seen to is a grave. I see to it.");
            case ENCHANT -> FolkTalk.pick(r, "A pick that lasts twice as long is half as many picks.", "Because it works, and nobody else will read the books.");
            case COOK -> FolkTalk.pick(r, "Raw potato's nobody's idea of a day off.", "A hot dinner's worth three cold ones. I've seen the difference.");
            case SHOP -> FolkTalk.pick(r, "So folk can buy a thing without finding the one who makes it.", "Somebody has to know what everything costs.");
            case SCOUT -> FolkTalk.pick(r, "Better I find it than it finds us.", "The town ends where the map does. I move the edge.");
            case HUNT -> FolkTalk.pick(r, "Meat and leather. The farm's slow with both.", "It keeps the larder honest.");
            case BANK -> FolkTalk.pick(r, "Money under a bed builds nothing. Money lent builds houses.", "Somebody has to say no.");
            case CAVE -> FolkTalk.pick(r, "There's good ore in the old caves, and other things that would sooner we didn't have it.", "The miners dig. I go where it's already dug, and find out why it stopped.");
            case FERRY -> FolkTalk.pick(r, "It's that or swim.", "Until they build a bridge, I'm the bridge.");
            case FLETCHER -> FolkTalk.pick(r, "The watch can't throw the bows at them.", "Arrows go one way. Somebody has to keep making them.");
            case GOLEMS -> FolkTalk.pick(r, "They don't sleep and they don't argue. The town's safer for them.", "We were raided. You don't forget it. So: golems.");
            case FIREWORKS -> FolkTalk.pick(r, "Because people need something to look up at.", "It's a festival or it's just standing about in the dark.");
            case CARTOGRAPHER -> FolkTalk.pick(r, "Have you tried giving directions to somebody with no map?", "The caravans would still be out there otherwise.");
            case EMERALD -> FolkTalk.pick(r, "They have things we can't make, and they like emeralds. It's simple enough.", "Somebody has to be nice to them.");
            case DIVER -> FolkTalk.pick(r, "Clay and the like. It won't float up.", "Nobody else will put their head under.");
            case NETHER -> FolkTalk.pick(r, "There are things the town needs that are only through there. I wish there weren't.", "Quartz, rods, dust. You can't grow them.");
            case REDSTONE -> FolkTalk.pick(r, "So nobody has to do by hand what a wire will do for nothing.", "Because a door that opens itself still makes me happy.");
            case HEAL -> FolkTalk.pick(r, "Because they will keep falling off things.", "Somebody has to be there when it's bad.");
            case NONE -> FolkTalk.pick(r, "I've no trade yet. I'd like one.", "I'm waiting to be useful.");
            default -> FolkTalk.pick(r, "Somebody has to.", "The town wanted one, and I was standing there.");
        };
    }

    /** Why it hopes for what it hopes for. */
    private static String hope(VillageFolkEntity f) {
        RandomSource r = f.getRandom();
        return switch (f.persona().ambition()) {
            case MASTER -> FolkTalk.pick(r, "I'd like there to be one thing nobody has to check after me.", "Because I've been the worst at it. I started as the worst at it.");
            case FAMILY, BIG_FAMILY -> FolkTalk.pick(r, "A quiet house is just a box with a bed in it.", "I'd like somebody to tell the stories to who hasn't heard them.");
            case MARRY -> FolkTalk.pick(r, "I'm tired of laying one plate.", "It would be nice to be somebody's first thought.");
            case FRIENDS -> FolkTalk.pick(r, "You find out who they are when the roof's leaking.", "I came here not knowing a soul. I'd like that to be the last time.");
            case DIAMOND -> FolkTalk.pick(r, "I want to hold one. That's all. I'd give it back.", "They say it looks like frozen water that never melts.");
            case NETHER, GO_NETHER -> FolkTalk.pick(r, "Because everybody says not to.", "I'd like to have seen it once and never go again.");
            case GREAT_WORK -> FolkTalk.pick(r, "I'd like to point at something and say I was here when that went up.", "A house keeps you dry. A great work's for the ones who come after.");
            case GARDEN -> FolkTalk.pick(r, "Nothing argues with you in a garden.", "It's the only thing I've made that got better when I left it alone.");
            case WELL_FED -> FolkTalk.pick(r, "Because I have been hungry, and you haven't, or you'd not ask.", "Ask me again when you've missed four dinners.");
            case SEE_THE_SEA -> FolkTalk.pick(r, "They say you can't see the other side. I don't believe it, so I'd like to look.", "I've heard it described nine ways. One of them has to be right.");
            case OWN_HOUSE -> FolkTalk.pick(r, "So I can hang a door how I like it.", "Because you can't be put out of your own house.");
            case WRITE_BOOK -> FolkTalk.pick(r, "So somebody has to hear me out for once.", "Everything I know is in my head, and I bang it a lot.");
            case LEAD -> FolkTalk.pick(r, "Because I've seen it done badly.", "I complain about it every night. It's only fair I have a turn.");
            case RICH -> FolkTalk.pick(r, "I've tried the other way.", "It isn't the money. It's never being asked if I can afford it.");
        };
    }

    private static String pleasure(VillageFolkEntity f) {
        RandomSource r = f.getRandom();
        return switch (f.persona().hobby()) {
            case FISHING -> FolkTalk.pick(r, "Nobody can ask you to do anything while you're holding a rod.", "It's the not catching anything I like.");
            case STARGAZING -> FolkTalk.pick(r, "They're the only thing here that nobody built.", "You stop minding about the day.");
            case GARDENING -> FolkTalk.pick(r, "Flowers don't want anything from you but water.", "I like having something to show for it.");
            case MUSIC -> FolkTalk.pick(r, "People stop and stay a while. It's better than shouting.", "I can't say it, but I can play it.");
            case READING -> FolkTalk.pick(r, "You can go a long way without getting your boots wet.", "It's somebody else's trouble for an hour.");
            case WALKING -> FolkTalk.pick(r, "You see who's put a new fence up.", "My legs do the thinking.");
            case CARDS -> FolkTalk.pick(r, "It's not the cards. It's watching people decide to lie.", "I win. That helps.");
            case WHITTLING -> FolkTalk.pick(r, "It's a stick, and then it's a bird. I never get used to it.", "It keeps my hands out of trouble.");
        };
    }

    /** Why it feels as it does about somebody: what it remembers of them first, then what they are like. */
    static List<String> whyOf(VillageFolkEntity f, VillageFolkEntity g) {
        RandomSource r = f.getRandom();
        String name = g.displayNameCap();
        List<String> out = new ArrayList<>();
        long day = f.level().getDayTime() / 24000L;
        int warmth = f.life().affinity(g.getUUID());
        for (Persona.Memory m : f.persona().memories()) {
            if (!(" " + m.text().replaceAll("[^A-Za-z ]", " ") + " ").contains(" " + name + " ")) continue;
            if (warmth >= Social.FRIEND && m.weight() < 0 || warmth <= Social.RIVAL && m.weight() > 0) continue;
            out.add(FolkTalk.cap(FolkTalk.memoryWords(m, day)) + ". " + (m.weight() < 0 ? FolkTalk.pick(r, "You don't forget it.", "I haven't, anyway.") : FolkTalk.pick(r, "It stays with you.", "I was glad of it.")));
            break;
        }
        boolean same = f.stationTask() == g.stationTask() && f.stationTask() != AssistantEntity.StationTask.NONE;
        boolean pastime = f.persona().rolled() && g.persona().rolled() && f.persona().hobby() == g.persona().hobby();
        if (warmth <= Social.RIVAL) {
            if (!f.life().traits().isEmpty() && !g.life().traits().isEmpty() && f.life().clashesWith(g.life())) {
                out.add("They're " + g.life().traits().get(0).label + " and I'm " + f.life().traits().get(0).label + ". It was never going to work.");
            }
            out.add(FolkTalk.pick(r, "No one thing. It's how they breathe.", "They started it. They'd tell you the same about me.", "Some people you just don't stand next to."));
        } else if (warmth >= Social.FRIEND || f.life().partner() != null && f.life().partner().equals(g.getUUID())) {
            if (same) out.add("We do the same work. You get to know somebody that way, or you stop talking.");
            if (pastime) out.add("It's " + f.persona().hobby().word + ". We both like it, and neither of us talks much while we're at it.");
            out.add(FolkTalk.pick(r, "They turn up. Not everybody does.", "They laughed at something I said once and I've never got over it.", "They ask, and then they listen. Try finding two of those."));
        } else {
            out.add(FolkTalk.pick(r, "We've not had much to do with each other. Different ends of the day.", "I nod, they nod. That's as far as it's gone.", "No reason. We've just never got round to it."));
        }
        return out;
    }

    /** Why it said no, or was short with the player; null if it was neither. */
    @Nullable
    private static String whyNot(VillageFolkEntity f, Player p) {
        RandomSource r = f.getRandom();
        int aff = f.persona().affinity(p.getUUID());
        if (Raids.underAlarm(f.ownerId())) return "The bell's going. That's why.";
        if (aff <= -15) return FolkTalk.pick(r, "You know why.", "Think about it.");
        if (Clock.night(f.level())) return FolkTalk.pick(r, "Because it's the middle of the night.", "It's dark, and I've a bed.");
        if (f.onShift() && !f.offWorkNow() && f.ownerId() != null) return "I'm at work till " + DayAhead.clockOff(f) + ", that's why.";
        if (aff < 10) return FolkTalk.pick(r, "I hardly know you.", "We've only just met, near enough.");
        return null;
    }

    // ------------------------------------------------------------------ go on

    private static String more(VillageFolkEntity f, Player p, T t) {
        RandomSource r = f.getRandom();
        String said = null;
        if (t.more < MOST_MORE) {
            VillageFolkEntity g = t.person ? folk(f, t.whom) : null;
            long day = f.level().getDayTime() / 24000L;
            if (g != null) {
                said = unsaid(t, about(f, g), 2);
            } else switch (t.topic) {
                case VILLAGE, OPEN, BYE, SAY -> {
                    List<String> l = new ArrayList<>();
                    if (f.ownerId() != null) {
                        for (Villages.News n : Villages.news(f.ownerId())) {
                            if (day - n.day() > 12 || l.size() > 8) break;
                            l.add(FolkTalk.cap(n.text()) + (day == n.day() ? ", today." : day - n.day() == 1 ? ", yesterday." : ", " + (day - n.day()) + " days ago."));
                        }
                    }
                    said = unsaid(t, l, 2);
                }
                case MEMORY -> said = unsaid(t, remembered(f, day), 1);
                case PEOPLE -> {
                    List<String> l = new ArrayList<>();
                    for (Social.Bond b : f.life().friends()) l.add("Then there's " + b.name + (b.affinity >= Social.CLOSE ? ". I'd trust them with my house." : ". Good company, on the right day."));
                    for (Social.Bond b : f.life().rivals()) l.add("And " + b.name + ", if we must. We don't speak.");
                    said = unsaid(t, l, 1);
                }
                case HOW -> {
                    List<String> l = new ArrayList<>();
                    for (String n : FolkTalk.needs(f)) l.add("I could do with " + n + ".");
                    for (String w : f.persona().moodWhy()) {
                        String d = deeper(f, w);
                        if (d != null) l.add(d);
                    }
                    said = unsaid(t, l, 1);
                }
                case JOKE -> said = again(t, () -> FolkTalk.joke(f), true);
                case GOSSIP -> said = again(t, () -> FolkTalk.gossipFor(f, p), true);
                case ABOUT -> {
                    said = again(t, () -> FolkTalk.aboutMe(f), false);
                    if (said == null) said = unsaid(t, remembered(f, day), 1);
                }
                case DREAMS -> said = unsaid(t, List.of(hope(f)), 1);
                case HOBBY -> {
                    said = again(t, () -> FolkTalk.hobby(f), false);
                    if (said == null) said = unsaid(t, List.of(pleasure(f)), 1);
                }
                case DOING, WORKINGS -> {
                    said = again(t, () -> Trades.explain(f), false);
                    if (said == null) said = unsaid(t, List.of(purpose(f)), 1);
                }
                case REPUTE -> said = again(t, () -> FolkTalk.repute(f, p), false);
                case COUNCIL -> said = again(t, () -> Council.news(f), false);
                default -> { }
            }
        }
        t.more++;
        if (said != null) return said;
        t.more = MOST_MORE;
        return FolkTalk.pick(r, "That's the whole of it.", "There's no more. I'd be making it up.", "You've had all I know.", "That's everything. I've a small life.", "Nothing after that.",
            "I've run out. Ask me tomorrow.");
    }

    /** What it remembers, the weightiest first, one to a sentence. */
    private static List<String> remembered(VillageFolkEntity f, long day) {
        List<Persona.Memory> ms = new ArrayList<>(f.persona().memories());
        ms.sort((a, b) -> Integer.compare(Math.abs(b.weight()), Math.abs(a.weight())));
        List<String> out = new ArrayList<>();
        for (Persona.Memory m : ms) out.add(FolkTalk.pick(f.getRandom(), "There was ", "I think about ", "I remember ") + FolkTalk.memoryWords(m, day) + ".");
        return out;
    }

    /** What there is to tell of somebody. */
    static List<String> about(VillageFolkEntity f, VillageFolkEntity g) {
        String n = g.displayNameCap();
        List<String> out = new ArrayList<>();
        Social.Life life = g.life();
        if (!g.isBaby()) {
            int lv = g.tradeLevel(g.stationTask());
            if (g.stationTask() != AssistantEntity.StationTask.NONE) {
                out.add(n + (g.isElder() ? " leads the town, and " : " ") + "works as a " + g.stationTask().title.toLowerCase(Locale.ROOT)
                    + (lv >= Lessons.MASTER ? ". A master at it; ask anybody." : lv >= 5 ? ". Knows the work." : ". Still learning, but keen."));
            } else out.add(n + " hasn't found a trade yet.");
        } else out.add(n + " is only small. " + (life.parents().isEmpty() ? "" : "One of " + life.parents() + "'s."));
        if (life.partner() != null && !life.partner().equals(f.getUUID())) out.add("They're with " + life.partnerName() + (life.children() > 0 ? ", and there are children." : "."));
        if (g.persona().rolled()) {
            out.add(n + " " + g.persona().quirk() + ". You'll have noticed.");
            out.add("When the work's done it's " + g.persona().hobby().doing + ".");
            out.add("If you want to be liked, take them " + g.persona().loves().words + ".");
        }
        if (life.traits().size() > 0) out.add("I'd call them " + life.traitsLabel().toLowerCase(Locale.ROOT) + ". Others might say it differently.");
        return out;
    }

    private static String really(VillageFolkEntity f, Player p, T t) {
        RandomSource r = f.getRandom();
        return switch (t.topic) {
            case JOKE -> FolkTalk.pick(r, "No. It's a joke.", "It was a joke. I'll do a sign next time.", "None of it happened.", "No. And I'd not say if it had.", "It's a story. The chicken's fine.", "Not a word of it.");
            case GOSSIP -> FolkTalk.pick(r, "I only say what I've seen, or who told me.", "I'd not swear to it in front of the watch.", "Ask them. Don't say I sent you.", "That's how I had it.",
                "As true as anything you hear at a well.", "Would I make that up? I would, but I didn't.");
            case VILLAGE, COUNCIL, CHRONICLE -> FolkTalk.pick(r, "It's on the board, if you'd sooner read it.", "The crier called it. I only listened.", "Go and look.", "True as I'm standing here.",
                "I was as surprised as you.", "It's written down. That makes it true.");
            default -> FolkTalk.pick(r, "Really.", "I've no reason to lie to you. I've nothing to sell.", "Yes. Why, what did you hear?", "Near enough.", "I'd not say it otherwise.", "Every word. Well, most.");
        };
    }

    // ------------------------------------------------------------------ somebody else

    /** Where somebody is, how they are, who they are, and being taken to them. Null if it was none of these ("What do you think of Ada?"). */
    @Nullable
    private static String somebody(VillageFolkEntity f, Player p, VillageFolkEntity g, String lower) {
        String n = g.displayNameCap(), low = " " + lower.replaceAll("[^a-z' ]", " ").replaceAll("\\s+", " ") + " ", name = n.toLowerCase(Locale.ROOT);
        if (low.contains(" take me to ") || low.contains(" bring me to ") || low.contains(" lead me to ") || low.contains(" show me to ") || low.contains(" walk me to ")) return takeTo(f, p, g);
        if (low.matches(".*\\b(where is|where's|wheres|where are|where would i find|where can i find|have you seen|find) (the )?" + name + "\\b.*")) return whereIs(f, p, g);
        if (f.isBaby()) return null;
        if (low.matches(".*\\b(how is|how's|hows|how are) " + name + "\\b.*")) return howIs(f, g);
        if (low.matches(".*\\b(who is|who's|whos|who are) " + name + "\\b.*") || low.matches(".*\\bwhat (does|do) " + name + " do\\b.*") || low.contains(" tell me about " + name + " ")) {
            String who = about(f, g).get(0);
            String mine = FolkTalk.opinionOf(f, g);
            return who + " " + mine;
        }
        return null;
    }

    /** Where they are, as it is: at work and which way, home in bed, or out and about; and an offer to walk over. */
    static String whereIs(VillageFolkEntity f, Player p, VillageFolkEntity g) {
        RandomSource r = f.getRandom();
        String n = g.displayNameCap();
        if (f.persona().affinity(p.getUUID()) <= -15) return FolkTalk.pick(r, "Look for them yourself.", "Why, what have they done?", "I'd not tell you if I knew.");
        if (!g.isAlive() || g.level() != f.level()) return n + "'s not in town. That's all I know.";
        double d = Math.sqrt(g.distanceToSqr(f));
        String way = Guide.direction(f.blockPosition(), g.blockPosition());
        String far = d < 48 ? FolkTalk.pick(r, "just over there, ", "a stone's throw off, ") + way + " of here" : d < 140 ? "a short walk " + way : "a good way off, " + way;
        String said;
        if (d < 14 && f.hasLineOfSight(g)) {
            f.getLookControl().setLookAt(g, 30.0F, 30.0F);
            return FolkTalk.pick(r, n + "? Right there. Behind you, probably.", "You're nearly standing on them.", n + "'s just there. Give them a shout.", "There. No, there.");
        }
        FolkSchedule.Kind now = FolkSchedule.now(g);
        said = switch (now) {
            case SLEEP -> "In bed, " + far + ".";
            case LAID_UP -> "Laid up, poor thing, " + far + ". Take something nice.";
            case SCHOOL -> "At school, " + far + ".";
            case WORK, WATCH -> FolkTalk.pick(r, "At work. ", "Working, this time of day. ") + FolkTalk.cap(far) + ".";
            default -> g.hobbyNow() != null ? FolkTalk.cap(g.hobbyNow()) + ", last I knew. " + FolkTalk.cap(far) + "." : FolkTalk.pick(r, "Out and about. ", "Off work. ") + FolkTalk.cap(far) + ".";
        };
        if (d <= Guide.FURTHEST && !Clock.night(f.level())) of(f, p).chips.add(new String[]{ "Take me to " + n, "Take me to " + n, "They walk you over to " + n });
        return said;
    }

    /** Walked over to them, on the terms of any walk to a place (Guide.ask). */
    private static String takeTo(VillageFolkEntity f, Player p, VillageFolkEntity g) {
        String n = g.displayNameCap(), way = Guide.direction(f.blockPosition(), g.blockPosition());
        RandomSource r = f.getRandom();
        if (!g.isAlive() || g.level() != f.level()) return n + "'s not in town.";
        if (f.isSleeping() || Clock.night(f.level()) && f.stationTask() != AssistantEntity.StationTask.GUARD) return FolkTalk.pick(r, "At this hour? " + n + "'s in bed, and so should I be.", "It'll keep till morning.", "In the dark? No.");
        if (f.stationTask() == AssistantEntity.StationTask.GUARD && f.onWatch()) return "I can't leave my post. " + n + "'s " + way + " of here.";
        if (f.persona().affinity(p.getUUID()) < -20) return "Find them yourself. " + FolkTalk.cap(way) + ".";
        double d = Math.sqrt(g.distanceToSqr(f));
        if (d < 5) return "You're looking at them.";
        if (d > Guide.FURTHEST) return "That's a long walk. " + FolkTalk.cap(way) + ", and keep going.";
        f.startGuiding(p, g.blockPosition(), n);
        return FolkTalk.pick(r, "Come on, then. This way.", "Keep up.", "I was going that way. I wasn't, but come on.", "Follow me. If they've moved, that's their fault.", "This way. Mind the step.",
            "I could do with the walk.");
    }

    private static String howIs(VillageFolkEntity f, VillageFolkEntity g) {
        RandomSource r = f.getRandom();
        String n = g.displayNameCap();
        boolean near = f.life().affinity(g.getUUID()) >= Social.FRIEND || g.getUUID().equals(f.life().partner()) || f.stationTask() == g.stationTask();
        if (Health.laidUp(g)) return n + "'s laid up. " + FolkTalk.pick(r, "Go and see them, if you like. Take soup.", "They'll mend.", "It's not catching, they say.");
        if (!near) return FolkTalk.pick(r, "I couldn't tell you. Ask them.", "Still upright, last I looked.", "We don't talk much. Fine, I suppose.", "You'd know better than me.", "Same as ever, from a distance.", "Nobody's said otherwise.");
        int mood = g.persona().mood();
        String head = mood >= 70 ? FolkTalk.pick(r, "Very well. Unbearably, some mornings.", "Happy as anything.") : mood >= 50 ? FolkTalk.pick(r, "All right. You know them.", "Getting on with it.")
            : mood >= 30 ? FolkTalk.pick(r, "Not themselves.", "A bit low, if you want the truth.") : FolkTalk.pick(r, "Bad. Go and see them.", "I'm worried, if I'm honest.");
        List<String> want = FolkTalk.needs(g);
        return head + (mood < 50 && !want.isEmpty() ? " They could do with " + want.get(0) + "." : "");
    }

    // ------------------------------------------------------------------ the buttons

    /** The things most likely to be said next, as buttons over the menu's own (QuestRun.choices): "label|SAY|text|tip" lines, three at most. */
    static void chips(VillageFolkEntity f, Player p, List<String> out) {
        T t = TALKS.get(f.getUUID() + "/" + p.getUUID());
        if (t == null || f.level().getGameTime() - t.at > LIVE || f.isSleeping()) return;
        int room = 3;
        for (String[] c : t.chips) if (room-- > 0) chip(out, c[0], c[1], c[2]);
        if (t.asked != null) {
            for (String[] c : PlayerFacts.answers(f, p, t.asked)) if (room-- > 0) chip(out, c[0], c[1], c[2]);
            return;
        }
        if (t.view >= 0) {                                                      // [alike107]
            List<String[]> stand = new ArrayList<>();
            Views.chips(t, stand);
            for (String[] c : stand) if (room-- > 0) chip(out, c[0], c[1], c[2]);
            return;
        }
        boolean whys = t.person || switch (t.topic) {
            case HOW, DOING, DREAMS, HOBBY, ABOUT, REPUTE, VILLAGE, WORKINGS -> true;
            default -> false;
        };
        boolean mores = t.more < MOST_MORE && (t.person || switch (t.topic) {
            case VILLAGE, MEMORY, PEOPLE, JOKE, GOSSIP, ABOUT, HOBBY, DOING, REPUTE -> true;
            default -> false;
        });
        if (f.isBaby()) whys = mores = false;
        if (mores && room-- > 0) chip(out, "Go on", "Go on", "Ask to hear more about it");
        if (whys && t.more < MOST_MORE && room-- > 0) chip(out, "Why?", "Why?", "Ask what's behind it");
        if (!t.person && !t.whomName.isEmpty() && t.topic != TalkTopic.OPEN && room-- > 0) chip(out, "Who's " + t.whomName + "?", "Who's " + t.whomName + "?", "Ask about " + t.whomName);
        else if (t.person && t.chips.isEmpty() && room-- > 0) chip(out, "Where are they?", "Where's " + t.whomName + "?", "Ask where " + t.whomName + " is just now");
    }

    private static void chip(List<String> out, String label, String text, String tip) {
        out.add((label + "|SAY|" + text + "|" + tip).replace("\n", " "));
    }

    // ------------------------------------------------------------------ the parts

    @Nullable
    private static VillageFolkEntity folk(VillageFolkEntity f, @Nullable UUID id) {
        return id != null && f.level() instanceof ServerLevel level && level.getEntity(id) instanceof VillageFolkEntity g ? g : null;
    }

    /** The first {@code most} of these it has not said in this talk; null if it has said them all. */
    @Nullable
    private static String unsaid(T t, List<String> from, int most) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (String one : from) {
            if (one == null || one.isBlank()) continue;
            boolean old = true;
            for (String s : sentences(one)) if (!t.said.contains(gist(s))) { old = false; break; }
            if (old) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(one.trim());
            if (++n >= most) break;
        }
        return n == 0 ? null : sb.toString();
    }

    /** The same thing asked over, for what is new in it: the whole of it (a joke, a bit of gossip), or its sentences not yet said. */
    @Nullable
    private static String again(T t, Supplier<String> ask, boolean whole) {
        for (int i = 0; i < 8; i++) {
            String s = ask.get();
            if (s == null || s.isBlank()) return null;
            if (whole) {
                boolean heard = true;
                for (String one : sentences(s)) if (!t.said.contains(gist(one))) { heard = false; break; }
                if (!heard) return s;
                continue;
            }
            String fresh = unsaid(t, sentences(s), 2);
            if (fresh != null) return fresh;
        }
        return null;
    }

    /** Somewhere on the ground beside a spot, for a walk to it. */
    static BlockPos ground(VillageFolkEntity f, BlockPos at) {
        BlockPos g = f.surfaceAt(at.getX(), at.getZ());
        return g != null && Math.abs(g.getY() - at.getY()) <= 3 ? g : at;
    }

    // ------------------------------------------------------------------ for the tests

    static TalkTopic topicForTests(VillageFolkEntity f, Player p) {
        return of(f, p).topic;
    }

    public static String whomForTests(VillageFolkEntity f, Player p) {
        return of(f, p).whomName;
    }

    public static List<String> chipsForTests(VillageFolkEntity f, Player p) {
        List<String> out = new ArrayList<>();
        chips(f, p, out);
        return out;
    }
}
