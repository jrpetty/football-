package com.jrpetty.mcassistant.village;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

/**
 * [talk104] What a player means by the things people say in the middle of a talk, in plain words and free of the game's classes (the unit
 * tests read them as they stand): a word that leans on the last thing said ("why?", "go on", "where are they?"), something told about
 * oneself ("I'm a builder", "I'm building a lighthouse"), a time and a place to meet, and a word to be passed on.
 */
public final class TalkWords {

    private TalkWords() {}

    // ------------------------------------------------------------------ leaning on the last thing said

    public enum Follow { NONE, WHY, MORE, REALLY, YOU }

    /** A few words that only mean something after what was said before them. */
    public static Follow follow(String text) {
        String t = norm(text);
        if (t.isEmpty() || t.split(" ").length > 6) return Follow.NONE;
        if (t.matches("(but |and |oh |really )?(why|how come|what for|why s that|why is that|why not|why so|why do you say that|why them|what makes you say that)")) return Follow.WHY;
        if (t.matches("(oh |and |ok |okay |yes |please )?(go on|tell me more|more|what else|anything else|and then|and then what|carry on|say more|and|keep going|what happened then)( please)?")) return Follow.MORE;
        if (t.matches("(oh |no )?(really|are you sure|are you serious|is that true|seriously|honestly|you re joking|you re kidding|no way|is that so)")) return Follow.REALLY;
        if (t.matches("(and |what about |how about )(you|yourself)|you|yours|and yours|what s yours")) return Follow.YOU;
        return Follow.NONE;
    }

    /** An answer to "Should I?" about somebody (or somewhere) of this name: 1 for do, -1 for don't, 0 for neither. */
    public static int yesNo(String text, @Nullable String name) {
        String t = " " + norm(text) + " ";
        if (t.split(" ").length > 14) return 0;
        String n = name == null || name.isEmpty() ? "them" : Pattern.quote(norm(name));
        if (t.matches(" (i m |i am )?(not sure|don t know|no idea|dunno|maybe|perhaps|up to you|your choice|you decide).*")) return 0;
        if (t.matches(" (no|nope|nah|never|don t|do not|leave|best not|better not|i wouldn t|i would not|not really|absolutely not|stay|forget)\\b.*") || t.contains(" leave it ") || t.contains(" stay put ") || t.contains(" stay where you are ")
            || t.contains(" don t do it ") || t.contains(" i wouldn t ") || t.contains(" let it go ")) return -1;
        if (t.matches(" (yes|yeah|yep|yup|aye|sure|of course|definitely|absolutely|do it|go for it|go ahead|why not|you should|i would|i d do it|take it|definitely|certainly|please do)\\b.*") || t.contains(" do it ") || t.contains(" go for it ")
            || t.contains(" you should ") || t.contains(" take it ") || t.contains(" say sorry ") || t.contains(" make it up ") || t.contains(" say something ")
            || t.matches(".* (tell|ask|talk to|speak to|apologi[sz]e to|forgive) (" + n + "|them|him|her) .*")) return 1;
        return 0;
    }

    private static final Pattern THEM = Pattern.compile(
        "\\b((?:where|who|how)(?:\\s+(?:is|are|was|were)|'s)|think of|think about|get on with|like|likes|know|about|tell|ask|thank|with|to|does|do|is|are)\\s+(him|her|them|he|she|they)\\b(?!\\s+(?:say|all|think|like me|sell|have|found|need|want|people))",
        Pattern.CASE_INSENSITIVE);

    /** "Where are they?", after talk of somebody: "Where are Ada?" (said back to the parser, never to the player). The text as it was if it names nobody so. */
    public static String named(String text, @Nullable String name) {
        if (name == null || name.isEmpty()) return text;
        Matcher m = THEM.matcher(text);
        return m.find() ? text.substring(0, m.start(2)) + name + text.substring(m.end(2)) : text;
    }

    // ------------------------------------------------------------------ about oneself

    /** Something a player told of themselves. */
    public enum About { WORK, FROM, LOVES, HATES, MAKING, AIM }

    public record Fact(About about, String what) {}

    /** The lines of work a player says they are in, each with the town trade closest to it (a StationTask's name) or "". */
    private static final Map<String, String> WORK = Map.ofEntries(Map.entry("builder", ""), Map.entry("architect", ""), Map.entry("mason", ""),
        Map.entry("miner", "MINE"), Map.entry("digger", "MINE"), Map.entry("caver", "CAVE"), Map.entry("farmer", "FARM"), Map.entry("gardener", "FARM"),
        Map.entry("trader", "SHOP"), Map.entry("merchant", "SHOP"), Map.entry("shopkeeper", "SHOP"), Map.entry("explorer", "SCOUT"),
        Map.entry("adventurer", "SCOUT"), Map.entry("traveller", "SCOUT"), Map.entry("traveler", "SCOUT"), Map.entry("wanderer", "SCOUT"),
        Map.entry("fighter", "GUARD"), Map.entry("warrior", "GUARD"), Map.entry("soldier", "GUARD"), Map.entry("knight", "GUARD"), Map.entry("guard", "GUARD"),
        Map.entry("hunter", "HUNT"), Map.entry("fisher", "FISH"), Map.entry("fisherman", "FISH"), Map.entry("angler", "FISH"), Map.entry("cook", "COOK"),
        Map.entry("chef", "COOK"), Map.entry("baker", "COOK"), Map.entry("smith", "SMITH"), Map.entry("blacksmith", "SMITH"), Map.entry("lumberjack", "WOOD"),
        Map.entry("woodcutter", "WOOD"), Map.entry("rancher", "RANCH"), Map.entry("shepherd", "RANCH"), Map.entry("tailor", "TAILOR"),
        Map.entry("beekeeper", "BEEKEEP"), Map.entry("brewer", "BREW"), Map.entry("alchemist", "BREW"), Map.entry("enchanter", "ENCHANT"),
        Map.entry("wizard", "ENCHANT"), Map.entry("engineer", "REDSTONE"), Map.entry("inventor", "REDSTONE"), Map.entry("redstoner", "REDSTONE"),
        Map.entry("banker", "BANK"), Map.entry("healer", "HEAL"), Map.entry("doctor", "HEAL"), Map.entry("diver", "DIVER"), Map.entry("sailor", "FISH"),
        Map.entry("writer", ""), Map.entry("artist", ""), Map.entry("teacher", ""), Map.entry("streamer", ""), Map.entry("youtuber", ""),
        Map.entry("detective", "GUARD"), Map.entry("storyteller", ""), Map.entry("jack of all trades", ""));

    private static final String SO = "^(?:(?:well|oh|um|hello|hi|hey|so|and|actually|me)[ ,]+)*";
    private static final Pattern IS = Pattern.compile(SO + "i(?:'m| am|m) (?:just |only |really |mostly )?(?:an? |the )(.+)$");
    private static final Pattern WORKS = Pattern.compile(SO + "i (?:work|worked) as (?:an? )?(.+)$");
    private static final Pattern COMES = Pattern.compile(SO + "i(?:'m| am|m| come| came|'ve come) from (.+)$");
    private static final Pattern FAVOURITE = Pattern.compile(SO + "my (?:favourite|favorite)(?: \\w+)? is (.+)$");
    private static final Pattern LIKES = Pattern.compile(SO + "i (?:really |do )?(?:love|like|adore|enjoy) (.+)$");
    private static final Pattern MINDS = Pattern.compile(SO + "i (?:really )?(?:hate|dislike|don't like|dont like|do not like|can't stand|cant stand|can't bear) (.+)$");
    private static final Pattern MAKES = Pattern.compile(SO + "i(?:'m| am|m) (?:building|making|working on|putting up) (.+)$");
    private static final Pattern MEANS = Pattern.compile(SO + "(?:i want to|i hope to|i'd love to|my dream is to|i mean to|i'm hoping to|one day i'll|one day i will) (.+)$");
    /** Not things anyone is fond of so much as people, or words with nothing in them. */
    private static final Pattern NOBODY = Pattern.compile("(?:you|it|that|this|them|him|her|to|how|what|when|your|the way|being|us|everyone|everybody|here|me)\\b.*");

    /** Something told of oneself, or null. Only whole sentences that begin so: "I'm a bit lost" is no line of work. */
    @Nullable
    public static Fact fact(String text) {
        String t = text.toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("[^a-z0-9' ,-]", " ").replaceAll("\\s+", " ").trim();
        Matcher m = IS.matcher(t);
        if (m.matches() || (m = WORKS.matcher(t)).matches()) {
            String w = thing(m.group(1));
            for (String k : WORK.keySet()) if (w.equals(k) || w.endsWith(" " + k) && w.length() < 28) return new Fact(About.WORK, w);
            return null;
        }
        if ((m = COMES.matcher(t)).matches()) return of(About.FROM, m.group(1));
        if ((m = FAVOURITE.matcher(t)).matches()) return of(About.LOVES, m.group(1));
        if ((m = MINDS.matcher(t)).matches()) return of(About.HATES, m.group(1));
        if ((m = LIKES.matcher(t)).matches()) return of(About.LOVES, m.group(1));
        if ((m = MAKES.matcher(t)).matches()) return of(About.MAKING, m.group(1));
        return null;
    }

    /** What they mean to do one day: only when asked it ("I want to buy a house" is a buyer at the counter, not a dream). */
    @Nullable
    public static Fact aim(String text) {
        Matcher m = MEANS.matcher(text.toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("[^a-z0-9' ,-]", " ").replaceAll("\\s+", " ").trim());
        return m.matches() ? of(About.AIM, m.group(1)) : null;
    }

    @Nullable
    private static Fact of(About about, String what) {
        String w = thing(what);
        return w.length() < 2 || w.length() > 36 || NOBODY.matcher(w).matches() ? null : new Fact(about, w);
    }

    /** The thing itself, without what is hung on the end of it ("a castle at the moment, by the river" → "a castle"). */
    static String thing(String s) {
        String w = s.split(",| and you$| but | because | at the moment| right now| just now| these days| by trade| you know")[0].trim();
        return w.replaceAll("^(?:some|lots of) ", "").replaceAll("[ '-]+$", "");
    }

    /** The town trade nearest a line of work (a StationTask's name), or "". */
    public static String tradeOf(String work) {
        for (Map.Entry<String, String> e : WORK.entrySet()) if (work.equals(e.getKey()) || work.endsWith(" " + e.getKey())) return e.getValue();
        return "";
    }

    /** "a castle" → "the castle", to ask after it; "castles" and "my house" keep their own ("your house"). */
    public static String theOne(String what) {
        if (what.startsWith("a ")) return "the " + what.substring(2);
        if (what.startsWith("an ")) return "the " + what.substring(3);
        if (what.startsWith("my ")) return "your " + what.substring(3);
        return what;
    }

    // ------------------------------------------------------------------ a time and a place

    /** The end of the folk's own working day, whenever that is. */
    public static final int AFTER_WORK = -1;

    /** Somewhere to meet: its name as said ("the tavern"; "mine" the player's house, "yours" the folk's, "here"), the day (0 today), the time of day in ticks. */
    public record Meet(String place, int days, int tick) {}

    private static final Pattern MEETS = Pattern.compile("\\b(?:meet me|meet you|meet up|shall we meet|let's meet|lets meet|can we meet|could we meet|want to meet|come (?:over )?to (?:my|the)|come round to mine|come round)\\b");
    private static final Pattern HOUR = Pattern.compile("\\bat (?:about )?(\\d{1,2}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)(?: o'?clock)?\\b(?: in the (morning|afternoon|evening))?");
    private static final List<String> NUMBERS = List.of("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve");

    /** A meeting asked for, or null. With no place named it is here; with no time, after work. */
    @Nullable
    public static Meet meet(String text) {
        String t = text.toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("[^a-zé0-9' ]", " ").replaceAll("\\s+", " ").trim();
        Matcher m = MEETS.matcher(t);
        if (!m.find()) return null;
        if (t.contains("come and meet") || t.contains("nice to meet") || t.contains("pleased to meet") || t.contains("good to meet")) return null;
        boolean asks = m.group().startsWith("come");
        int days = t.contains("tomorrow") ? 1 : 0;
        int tick = AFTER_WORK;
        boolean timed = true;
        Matcher h = HOUR.matcher(t);
        if (h.find()) {
            String n = h.group(1);
            int hour = Character.isDigit(n.charAt(0)) ? Integer.parseInt(n) : NUMBERS.indexOf(n) + 1;
            String part = h.group(2);
            // "At six" to somebody at work all day is six in the evening.
            if (hour <= 12 && ("evening".equals(part) || "afternoon".equals(part) || part == null && hour < 8) && hour != 12) hour += 12;
            if (hour > 23) return null;
            tick = Math.floorMod((hour - 6) * 1000, 24000);
        } else if (t.contains("noon") && !t.contains("afternoon") || t.contains("midday") || t.contains("lunch")) tick = 6000;
        else if (t.contains("morning")) tick = 1000;
        else if (t.contains("tonight") || t.contains("evening") || t.contains("dusk") || t.contains("sunset")) tick = 12300;
        else if (t.contains("after work") || t.contains("after your shift") || t.contains("later")) tick = AFTER_WORK;
        else timed = days > 0;
        String place = "here";
        if (t.contains("my house") || t.contains("my place") || t.contains("my home") || t.contains("to mine") || t.contains("at mine")) place = "mine";
        else if (t.contains("your house") || t.contains("your place") || t.contains("your home") || t.contains("at yours")) place = "yours";
        else {
            Matcher p = Pattern.compile("\\b(?:at|in|on|by|to|outside|near|down) the ([a-zé]+(?: [a-zé]+)?)").matcher(t);
            while (p.find()) {
                String w = p.group(1).replaceAll(" (?:tonight|tomorrow|at|after|this|later|in|around|for|when|and|please)$", "");
                if (w.matches("(?:morning|evening|afternoon)\\b.*")) continue;
                place = "the " + w;
                break;
            }
        }
        if (asks && !timed && !place.equals("mine")) return null;          // "come to the mine with me" is a walk, not a meeting
        return new Meet(place, days, tick);
    }

    // ------------------------------------------------------------------ a word passed on

    public enum Word { HELLO, SORRY, THANKS, LOVE, COME, SAYS, GIFT }

    public record Message(Word word, String text) {}

    /** Something to be told to somebody else, whose name (as the town has it) is {@code name}, or null. */
    @Nullable
    public static Message message(String text, String name) {
        String t = " " + text.toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("[^a-z0-9' ]", " ").replaceAll("\\s+", " ").trim() + " ", n = name.toLowerCase(Locale.ROOT);
        t = t.replaceFirst("^ (?:could you |can you |would you |please |will you |and |oh )+", " ");
        if (t.contains(" say hello to " + n) || t.contains(" say hi to " + n) || t.contains(" give " + n + " my regards") || t.contains(" give my regards to " + n)
            || t.contains(" remember me to " + n)) return new Message(Word.HELLO, "");
        if (t.contains(" give " + n + " my love") || t.contains(" give my love to " + n)) return new Message(Word.LOVE, "");
        Matcher hand = Pattern.compile("^ (?:i want you to |i'd like you to )?(?:give|take|bring|hand|pass|carry|deliver) (?:(this|it|that|these|them|those|all of (?:this|it|these|them))(?: [a-z' ]+?)? (?:over )?to " + Pattern.quote(n)
            + "|" + Pattern.quote(n) + " (this|it|that|these|them|those|all of (?:this|it|these|them)))(?: [a-z' ]+)? $").matcher(t);
        if (hand.find()) {                                                    // [carry106] what is in their hand, for somebody else
            String what = hand.group(1) != null ? hand.group(1) : hand.group(2);
            return new Message(Word.GIFT, what.matches("these|them|those|all of .*") ? "all" : "one");
        }
        if (t.contains(" say sorry to " + n)) return new Message(Word.SORRY, "");
        if (t.contains(" say thank you to " + n) || t.contains(" say thanks to " + n) || t.contains(" thank " + n + " for me")) return new Message(Word.THANKS, "");
        Matcher m = Pattern.compile("^ (tell|ask|let) " + Pattern.quote(n) + "(?: know)?(?: that)? (.+?) $").matcher(t);
        if (!m.find()) return null;
        String said = m.group(2).trim();
        if (said.matches("(?:to )?(?:come|meet|find|visit|see) .*\\b(?:me|here|mine|my)\\b.*|to come over|to come round")) return new Message(Word.COME, "");
        if (said.matches("(?:i said )?(?:hello|hi|hey)(?: from me)?")) return new Message(Word.HELLO, "");
        if (said.matches("(?:i'm|i am|im) (?:so |very |really )?sorry.*")) return new Message(Word.SORRY, "");
        if (said.matches("(?:i said )?(?:thanks|thank you).*|i'm grateful.*")) return new Message(Word.THANKS, "");
        if (m.group(1).equals("ask")) return null;                          // a question for them is theirs to be asked
        if (said.length() < 3 || said.matches("(?:me|us|a (?:story|joke|secret))\\b.*")) return null;
        return new Message(Word.SAYS, said.length() > 80 ? said.substring(0, 80).trim() : said);
    }

    /** [carry106] Goods to be brought: what was said of them ("32 oak logs"), to the player's house or to where they stand, and whether it was a plain "deliver". */
    public record Delivery(String goods, boolean home, boolean plain) {}

    private static final Pattern BRING = Pattern.compile("^ (?:(?:could|can|would|will) (?:you|somebody|someone) (?:please )?|please |i want |i'd like (?:you to )?|have somebody |have someone |get somebody to )*"
        + "(bring|deliver|send|carry|have|get|take|drop) (.*?) ?(?:(?:brought|delivered|sent|carried|dropped|over|round|off) )*(?:(?:to|at|round to|over to) )?(?:(my|our) (?:house|home|door|place|front door)|(here|to me here|where i am|where i'm standing))(?: please)? $");

    /** "Bring 32 oak logs to my house", "could you deliver 64 cobblestone here?", "have 16 bread sent to my door". Null if it is no such thing. */
    @javax.annotation.Nullable
    public static Delivery delivery(String text) {
        String t = " " + text.toLowerCase(Locale.ROOT).replace('’', '\'').replaceAll("[^a-z0-9' ]", " ").replaceAll("\\s+", " ").trim() + " ";
        Matcher m = BRING.matcher(t);
        if (!m.find()) return null;
        String goods = m.group(2).trim();
        boolean plain = m.group(1).equals("deliver");
        if (m.group(1).matches("have|get") && !t.matches(".* (?:brought|delivered|sent|carried|dropped) .*")) return null;   // "have cake at my house" is a party
        if (!plain && goods.matches("(?:|me|him|her|them|it|this|that|these)")) return null;
        return new Delivery(goods, m.group(3) != null, plain);
    }

    private static final java.util.List<String> TO_TWELVE = java.util.List.of("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve");

    /** How many of a thing were asked for: "32 oak logs", "a cake", "two stacks of stone", "half a stack", "a dozen eggs", "six beds"; else the number given. */
    public static int howMany(String goods, int otherwise) {
        String t = " " + goods.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim() + " ";
        int n = 0;
        Matcher d = Pattern.compile(" (\\d{1,4}) ").matcher(t);
        if (d.find()) n = Integer.parseInt(d.group(1));
        for (int i = 0; n == 0 && i < TO_TWELVE.size(); i++) if (t.contains(" " + TO_TWELVE.get(i) + " ")) n = i + 1;
        if (t.contains(" half a stack ")) return 32;
        if (t.contains(" stack ") || t.contains(" stacks ")) return 64 * Math.max(1, n);
        if (t.contains(" half a dozen ")) return 6;
        if (t.contains(" dozen ")) return 12 * Math.max(1, n);
        if (n > 0) return n;
        if (t.startsWith(" a couple ")) return 2;
        return t.startsWith(" a ") && !t.startsWith(" a few ") && !t.startsWith(" a lot ") && !t.startsWith(" a load ") || t.startsWith(" an ") ? 1 : otherwise;
    }

    /** "Where's my order?", "is my delivery coming?" */
    public static boolean whereIsIt(String text) {
        return norm(text).matches(".*\\b(?:where|how|when|is|has|any news)\\b.*\\bmy (?:order|delivery|things|goods|parcel|stuff)\\b.*");
    }

    /** "Send it", "do it", "go ahead": a price agreed to. */
    public static boolean sendIt(String text) {
        return norm(text).matches("(?:yes |yeah |ok |okay |please |alright |all right )*(?:send it|do it|go ahead|go on|go on then|deal|that s fine|fine|sounds good|i ll take it|i ll have it|bring it)(?: then| please| over)*");
    }

    /** "i'm building a bridge" as the one who carries it has it: "they're building a bridge". */
    public static String retold(String said) {
        String s = " " + said + " ";
        s = s.replace(" i'm ", " they're ").replace(" i am ", " they're ").replace(" i've ", " they've ").replace(" i'll ", " they'll ").replace(" i'd ", " they'd ")
            .replace(" i ", " they ").replace(" me ", " them ").replace(" my ", " their ").replace(" mine ", " theirs ").replace(" myself ", " themselves ")
            .replace(" they was ", " they were ").replace(" they has ", " they have ");
        return s.trim();
    }

    /** Lower case, letters and figures only, one space between. */
    static String norm(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }
}
