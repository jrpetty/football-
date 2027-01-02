package com.jrpetty.mcassistant.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A folk's inner life: what it does with its own time, what it likes, what it
 * hopes for, how it feels today and why, what it remembers, and what it thinks
 * of each player it has met.
 *
 * <p>{@link Social.Life} is who a folk is among its own people; this is who it is
 * on its own, and to you. Carried on the folk, saved with it, and the source of
 * everything it says when you talk to it.
 */
public final class Persona {

    /** What a folk does with an evening that is its own. */
    public enum Hobby {
        FISHING("fishing", "fishing at the water's edge", "a quiet hour with a line in the water"),
        STARGAZING("stargazing", "watching the stars", "the sky on a clear night"),
        GARDENING("gardening", "growing flowers", "flowers round my door"),
        MUSIC("music", "playing music at the well", "a tune at the well of an evening"),
        READING("reading", "reading", "a good book"),
        WALKING("walking", "long walks round the village", "a long walk at dusk"),
        CARDS("cards", "playing cards with friends", "a hand of cards with a friend"),
        WHITTLING("whittling", "whittling bits of wood", "something to carve");

        public final String word, doing, love;

        Hobby(String word, String doing, String love) {
            this.word = word;
            this.doing = doing;
            this.love = love;
        }
    }

    /** What a folk hopes for. Each is something the game can see come true. */
    public enum Ambition {
        MASTER("to be the best at my trade in the village", "I've become a master of my trade"),
        FAMILY("to raise a family", "I've a family of my own now"),
        FRIENDS("to have friends all over the village", "I've more friends than I can count"),
        DIAMOND("to find a diamond", "I found a diamond — a real one"),
        NETHER("to see this village reach its last age", "I lived to see the village reach the Nether Age"),
        GREAT_WORK("to see a great work raised here", "I saw a great work raised in my own village"),
        GARDEN("to grow the finest garden in the village", "my garden is the talk of the village"),
        WELL_FED("never to go hungry again", "the stores are full and I've not gone hungry in a long while"),
        // [individual] The dreams of a life (Dreams): each worked towards, each something the game can see come true.
        MARRY("to marry and settle down", "I married, and settled down"),
        SEE_THE_SEA("to see the sea", "I saw the sea at last"),
        OWN_HOUSE("to have a house of my own", "I have a house of my own"),
        WRITE_BOOK("to write a book", "I wrote a book, and it's in the library"),
        GO_NETHER("to go through to the Nether", "I've been to the Nether and back"),
        LEAD("to lead the town one day", "I lead the town"),
        BIG_FAMILY("to raise a big family", "I've a big family about me"),
        RICH("to be rich", "I've made my fortune");

        public final String hope, done;

        Ambition(String hope, String done) {
            this.hope = hope;
            this.done = done;
        }
    }

    /** Things a folk can be given. Every folk loves one kind and can't abide another. */
    public enum Gift {
        FLOWERS("flowers"), SWEETS("something sweet"), GEMS("a gem"), BOOKS("a book"),
        MUSIC("music"), FISH("fish"), TOOLS("a good tool"), WOOL("wool"), GOLD("gold"),
        SPOOKY("spider eyes"), ROTTEN("rotten flesh");

        public final String words;

        Gift(String words) { this.words = words; }
    }

    private static final String[] FOODS = {
        "bread", "baked_potato", "cookie", "pumpkin_pie", "apple", "cooked_cod",
        "cooked_salmon", "sweet_berries", "honey_bottle", "golden_carrot", "cake", "mushroom_stew",
    };

    /** What a folk remembers. */
    public record Memory(long day, String text, int weight) {}

    /** What a folk thinks of one player. */
    public static final class Opinion {
        public String name;
        public int affinity;
        long lastTalkDay = -1;
        long lastGiftDay = -1;
        int giftsToday;
        long lastFavourDay = -1;
        long lastBookDay = -1;
        long lastSorryDay = -1;
        /** Who told this folk about the player, while it has only heard of them. */
        String heardFrom = "";
        /** The last day it gave the player a present of its own accord. */
        long lastPresentDay = -1;
        /** The last day the player told it it was doing a fine job. */
        long lastPraiseDay = -1;
        /** [talk104] What the player has told it about themselves (PlayerFacts), and the days it last asked and last brought it up. */
        final List<PlayerFacts.Told> told = new ArrayList<>();
        long lastAskedDay = -1, lastMentionDay = -1;
        /** [alike107] The day it last gave them its view of something; and where they stood, a bit for each matter in the book (ViewBook). */
        long lastViewDay = -1;
        int agreed, differed;

        Opinion(String name, int affinity) {
            this.name = name;
            this.affinity = affinity;
        }
    }

    Hobby hobby = Hobby.WALKING;
    Ambition ambition = Ambition.FRIENDS;
    boolean ambitionMet;
    String quirk = "";
    /** [alike107] Its own ways (OwnWays): how it starts and ends a sentence, what it calls people, its second little way, its views. Null until given. */
    int[] ways;
    String food = "bread";
    Gift loves = Gift.FLOWERS;
    Gift hates = Gift.ROTTEN;
    /** Day it came into the world, or into this village. */
    long since = -1;
    /** "a founder of the village", "born here", "came with the colony". */
    String origin = "";
    final Deque<Memory> memories = new ArrayDeque<>();
    final Map<UUID, Opinion> players = new HashMap<>();
    /** [talk104] The one meeting it has agreed to (Meetings), and the words it carries for players (PassItOn). */
    @Nullable Meetings.Meeting meeting;
    final List<PassItOn.Carried> carrying = new ArrayList<>();
    /** [care105] What it has asked a player to help it decide (Advice), and the day it last asked anybody anything. */
    @Nullable Advice.Case advice;
    long adviceDay = -100;
    /** Day on which a hobby was last enjoyed. */
    long hobbyDay = -1;
    long sleptDay = -1;
    long hurtDay = -100;
    long giftDay = -100;
    String giftFrom = "";
    int flowersPlanted;

    // Today's mood: worked out from the folk's life, never saved.
    int mood = 60;
    final List<String> moodWhy = new ArrayList<>(3);

    public boolean rolled() { return !quirk.isEmpty(); }

    public Hobby hobby() { return hobby; }
    public Ambition ambition() { return ambition; }
    public boolean ambitionMet() { return ambitionMet; }
    public String quirk() { return quirk; }
    /** Tests: this as its first little way. */
    public void wayForTests(String seen) { quirk = seen; }

    /** The quirk in the folk's own words: "I hum while I work". */
    public String quirkOfMine() {
        int i = com.jrpetty.mcassistant.village.SmallWayBook.byWords(quirk);
        return i < 0 ? quirk : com.jrpetty.mcassistant.village.SmallWayBook.all().get(i).mine();
    }

    // ------------------------------------------------------------- an errand
    //
    // Something it has asked one player to do: bring the village what it is short
    // of, bring it something it wants, or clear the monsters off. One at a time.

    String errandKind = "";
    @Nullable UUID errandFor;
    String errandItem = "";
    int errandCount;
    int errandDone;
    long errandDay = -1;

    public boolean hasErrand() { return !errandKind.isEmpty(); }
    public String errandKind() { return errandKind; }
    @Nullable public UUID errandFor() { return errandFor; }
    public String errandItem() { return errandItem; }
    public int errandCount() { return errandCount; }
    public int errandDone() { return errandDone; }
    public long errandDay() { return errandDay; }

    public void setErrand(String kind, UUID player, String item, int count, long day) {
        errandKind = kind;
        errandFor = player;
        errandItem = item;
        errandCount = count;
        errandDone = 0;
        errandDay = day;
    }

    public void errandProgress(int n) { errandDone = Math.min(errandCount, errandDone + n); }

    public void clearErrand() {
        errandKind = "";
        errandFor = null;
        errandItem = "";
        errandCount = 0;
        errandDone = 0;
        errandDay = -1;
    }

    /** Has it met this player for itself (not just heard about them)? */
    public boolean knows(UUID player) {
        Opinion o = players.get(player);
        return o != null && o.heardFrom.isEmpty();
    }

    /** How fond a folk must be of a player for the two to have got to know each other whatever they said (a hello at the desk is four). */
    private static final int FOND = 12;

    /** [work97] Has the player had to do with this folk itself (a talk, a present, or a liking grown some other way), not only been said hello to? */
    public boolean acquainted(UUID player) {
        Opinion o = players.get(player);
        return o != null && o.heardFrom.isEmpty() && (o.lastTalkDay >= 0 || o.lastGiftDay >= 0 || affinity(player) >= FOND);
    }
    public String food() { return food; }
    public Gift loves() { return loves; }
    public Gift hates() { return hates; }
    public long since() { return since; }
    public String origin() { return origin; }
    public int mood() { return mood; }
    public List<String> moodWhy() { return moodWhy; }
    public long hobbyDay() { return hobbyDay; }
    public int flowersPlanted() { return flowersPlanted; }

    /**
     * Who this folk is on its own: a hobby that fits its temperament and trade, a
     * quirk, a favourite food, what it loves and hates to be given, and a hope.
     */
    public void roll(RandomSource r, Social.Life life, AssistantEntity.StationTask trade, long today, String origin) {
        Hobby[] all = Hobby.values();
        Hobby h = all[r.nextInt(all.length)];
        if (life.has(Social.Trait.SOCIABLE) && r.nextBoolean()) h = r.nextBoolean() ? Hobby.CARDS : Hobby.MUSIC;
        if (life.has(Social.Trait.SHY) && r.nextBoolean()) h = r.nextBoolean() ? Hobby.READING : Hobby.STARGAZING;
        if (life.has(Social.Trait.CURIOUS) && r.nextInt(3) == 0) h = Hobby.STARGAZING;
        if (trade == AssistantEntity.StationTask.FISH && r.nextInt(3) == 0) h = Hobby.FISHING;
        if (trade == AssistantEntity.StationTask.FARM && r.nextInt(3) == 0) h = Hobby.GARDENING;
        if (trade == AssistantEntity.StationTask.WOOD && r.nextInt(3) == 0) h = Hobby.WHITTLING;
        hobby = h;
        // [alike107] One time in three one of the old sixteen (the diary keepers write the books, the dark is feared); else any at all.
        java.util.List<com.jrpetty.mcassistant.village.SmallWayBook.Way> small = com.jrpetty.mcassistant.village.SmallWayBook.all();
        quirk = small.get(r.nextInt(r.nextInt(3) == 0 ? com.jrpetty.mcassistant.village.SmallWayBook.OLD : small.size())).seen();
        ways = null;
        food = FOODS[r.nextInt(FOODS.length)];
        loves = switch (hobby) {
            case GARDENING -> Gift.FLOWERS;
            case READING -> Gift.BOOKS;
            case MUSIC -> Gift.MUSIC;
            case FISHING -> Gift.FISH;
            case STARGAZING -> Gift.GEMS;
            default -> new Gift[]{Gift.FLOWERS, Gift.SWEETS, Gift.GEMS, Gift.TOOLS, Gift.WOOL, Gift.GOLD}[r.nextInt(6)];
        };
        hates = r.nextInt(3) == 0 ? Gift.SPOOKY : Gift.ROTTEN;
        Ambition[] hopes = Ambition.values();
        ambition = hopes[r.nextInt(hopes.length)];
        if (trade == AssistantEntity.StationTask.MINE && r.nextBoolean()) ambition = Ambition.DIAMOND;
        if (life.has(Social.Trait.HARDWORKING) && r.nextBoolean()) ambition = Ambition.MASTER;
        if (life.has(Social.Trait.SOCIABLE) && r.nextBoolean()) ambition = Ambition.FRIENDS;
        if (hobby == Hobby.GARDENING && r.nextBoolean()) ambition = Ambition.GARDEN;
        ambitionMet = false;
        since = today;
        this.origin = origin;
    }

    // ------------------------------------------------------------- memories

    public void remember(long day, String text, int weight) {
        for (Memory m : memories) if (m.text().equals(text)) return;
        memories.addFirst(new Memory(day, text, weight));
        while (memories.size() > 16) {
            // Let the least of the oldest go.
            Memory least = null;
            for (Memory m : memories) if (least == null || m.weight() <= least.weight()) least = m;
            memories.remove(least);
        }
    }

    public List<Memory> memories() { return new ArrayList<>(memories); }

    @Nullable
    public Memory fondest() {
        Memory best = null;
        for (Memory m : memories) {
            if (m.text().startsWith("I'm to be ")) continue;          // [said488] a thing still to come (every candidate's fondest day was being called to this very interview)
            if (m.weight() > 0 && (best == null || m.weight() > best.weight())) best = m;
        }
        return best;
    }

    @Nullable
    public Memory latest() { return memories.peekFirst(); }

    // ------------------------------------------------------------- players

    public Opinion opinionOf(UUID player, String name) {
        Opinion o = players.computeIfAbsent(player, k -> new Opinion(name, 0));
        o.name = name;
        if (players.size() > 24) {
            UUID least = null;
            int weakest = Integer.MAX_VALUE;
            for (Map.Entry<UUID, Opinion> e : players.entrySet()) {
                if (e.getKey().equals(player)) continue;
                int w = Math.abs(e.getValue().affinity);
                if (w < weakest) { weakest = w; least = e.getKey(); }
            }
            if (least != null) players.remove(least);
        }
        return o;
    }

    /** The folk who told this one about a player it has never spoken to, or "". */
    public String heardFrom(UUID player) {
        Opinion o = players.get(player);
        return o == null ? "" : o.heardFrom;
    }

    /** The last day it gave this player a present of its own accord, or -1. */
    public long lastPresent(UUID player) {
        Opinion o = players.get(player);
        return o == null ? -1 : o.lastPresentDay;
    }

    public void gavePresent(UUID player, long day) {
        Opinion o = players.get(player);
        if (o != null) o.lastPresentDay = day;
    }

    /** The name a player went by, or "". */
    public String nameOf(UUID player) {
        Opinion o = players.get(player);
        return o == null ? "" : o.name;
    }

    /**
     * Word gets round. Another folk tells this one what it thinks of a player: a
     * stranger is heard of (a quarter as strongly as the teller feels it), and a
     * player this folk already has an opinion of is nudged toward the teller's —
     * further when the teller is a friend. Returns true if anything changed.
     */
    public boolean hearsay(UUID player, String name, int theirs, String teller, boolean trusted) {
        Opinion o = players.get(player);
        if (o == null) {
            if (Math.abs(theirs) < 25) return false;
            o = opinionOf(player, name);
            o.affinity = theirs / 4;
            o.heardFrom = teller;
            return true;
        }
        int pull = Math.max(-4, Math.min(4, (theirs - o.affinity) / (trusted ? 6 : 12)));
        if (pull == 0) return false;
        o.affinity = Math.max(-100, Math.min(100, o.affinity + pull));
        return true;
    }

    /** The player this folk has most to say about from its own dealings, or null. */
    @Nullable
    public UUID talkedAbout() {
        UUID best = null;
        int most = 24;
        for (Map.Entry<UUID, Opinion> e : players.entrySet()) {
            Opinion o = e.getValue();
            if (!o.heardFrom.isEmpty() || Math.abs(o.affinity) <= most) continue;
            most = Math.abs(o.affinity);
            best = e.getKey();
        }
        return best;
    }

    /** They have met now: whatever it heard, it knows them for itself. */
    public void met(UUID player) {
        Opinion o = players.get(player);
        if (o != null) o.heardFrom = "";
    }

    /** Time takes the edge off a grudge: once a day a bad opinion softens by a little. */
    public void mend(long day, int by) {
        if (mendDay == day) return;
        mendDay = day;
        if (by <= 0) return;
        for (Opinion o : players.values()) if (o.affinity < 0) o.affinity = Math.min(0, o.affinity + by);
    }

    long mendDay = -1;

    public int affinity(UUID player) {
        Opinion o = players.get(player);
        return o == null ? 0 : o.affinity;
    }

    /** [identity] The town this folk is of, as its own day last said (VillageFolkEntity.aiStep): how fast it trusts is its town's. */
    @Nullable UUID town;

    public void feelFor(UUID player, String name, int delta) {
        if (town != null) delta = Treatment.trust(town, delta);             // [identity] an open town warms quicker, a closed one slower
        Opinion o = opinionOf(player, name);
        o.affinity = Math.max(-100, Math.min(100, o.affinity + delta));
    }

    /** How a folk would put what it thinks of you. */
    public static String standing(int affinity) {
        if (affinity <= -50) return "can't stand you";
        if (affinity <= -15) return "is wary of you";
        if (affinity < 10) return "barely knows you";
        if (affinity < 30) return "knows you";
        if (affinity < 55) return "likes you";
        if (affinity < 80) return "counts you a friend";
        return "thinks the world of you";
    }

    // ------------------------------------------------------------- mood

    public void setMood(int value, List<String> why) {
        mood = Math.max(0, Math.min(100, value));
        moodWhy.clear();
        moodWhy.addAll(why.subList(0, Math.min(3, why.size())));
    }

    public static String moodWord(int mood) {
        if (mood >= 85) return "delighted";
        if (mood >= 70) return "happy";
        if (mood >= 55) return "content";
        if (mood >= 40) return "so-so";
        if (mood >= 25) return "fed up";
        return "miserable";
    }

    public void sleptInABed(long day) { sleptDay = day; }
    public void hurt(long day) { hurtDay = day; }
    public void enjoyedHobby(long day) { hobbyDay = day; }
    public void plantedAFlower() { flowersPlanted++; }

    public void gotAGift(long day, String from) {
        giftDay = day;
        giftFrom = from;
    }

    public void meetAmbition() { ambitionMet = true; }

    /** The day of the last feast, wedding or celebration it went to. */
    long feastDay = -100;

    public void feasted(long day) { feastDay = day; }

    // ------------------------------------------------------------- saving

    public void save(CompoundTag tag) {
        tag.putString("Hobby", hobby.name());
        tag.putString("Ambition", ambition.name());
        tag.putBoolean("AmbitionMet", ambitionMet);
        tag.putString("Quirk", quirk);
        if (ways != null) tag.putIntArray("Ways", ways);
        tag.putString("Food", food);
        tag.putString("Loves", loves.name());
        tag.putString("Hates", hates.name());
        tag.putLong("Since", since);
        tag.putString("Origin", origin);
        tag.putLong("HobbyDay", hobbyDay);
        tag.putLong("SleptDay", sleptDay);
        tag.putLong("HurtDay", hurtDay);
        tag.putLong("GiftDay", giftDay);
        tag.putString("GiftFrom", giftFrom);
        tag.putInt("Flowers", flowersPlanted);
        tag.putLong("FeastDay", feastDay);
        ListTag mem = new ListTag();
        for (Memory m : memories) {
            CompoundTag one = new CompoundTag();
            one.putLong("Day", m.day());
            one.putString("Text", m.text());
            one.putInt("Weight", m.weight());
            mem.add(one);
        }
        tag.put("Memories", mem);
        ListTag ops = new ListTag();
        for (Map.Entry<UUID, Opinion> e : players.entrySet()) {
            CompoundTag one = new CompoundTag();
            one.putUUID("Id", e.getKey());
            one.putString("Name", e.getValue().name);
            one.putInt("Affinity", e.getValue().affinity);
            one.putLong("Talk", e.getValue().lastTalkDay);
            one.putLong("Gift", e.getValue().lastGiftDay);
            one.putInt("Gifts", e.getValue().giftsToday);
            one.putLong("Favour", e.getValue().lastFavourDay);
            one.putLong("Book", e.getValue().lastBookDay);
            one.putLong("Sorry", e.getValue().lastSorryDay);
            one.putLong("Present", e.getValue().lastPresentDay);
            if (!e.getValue().heardFrom.isEmpty()) one.putString("Heard", e.getValue().heardFrom);
            PlayerFacts.save(one, e.getValue());                            // [talk104]
            ops.add(one);
        }
        tag.put("Players", ops);
        if (meeting != null) tag.put("Meeting", meeting.save());            // [talk104]
        if (!carrying.isEmpty()) tag.put("Carrying", PassItOn.save(carrying));
        if (advice != null) tag.put("Advice", advice.save());               // [care105]
        if (adviceDay > -100) tag.putLong("AdviceDay", adviceDay);
        tag.putLong("MendDay", mendDay);
        if (hasErrand()) {
            CompoundTag e = new CompoundTag();
            e.putString("Kind", errandKind);
            if (errandFor != null) e.putUUID("For", errandFor);
            e.putString("Item", errandItem);
            e.putInt("Count", errandCount);
            e.putInt("Done", errandDone);
            e.putLong("Day", errandDay);
            tag.put("Errand", e);
        }
    }

    public void load(CompoundTag tag) {
        hobby = parse(Hobby.class, tag.getString("Hobby"), Hobby.WALKING);
        ambition = parse(Ambition.class, tag.getString("Ambition"), Ambition.FRIENDS);
        ambitionMet = tag.getBoolean("AmbitionMet");
        quirk = tag.getString("Quirk");
        ways = tag.contains("Ways") ? tag.getIntArray("Ways") : null;
        food = tag.contains("Food") ? tag.getString("Food") : "bread";
        loves = parse(Gift.class, tag.getString("Loves"), Gift.FLOWERS);
        hates = parse(Gift.class, tag.getString("Hates"), Gift.ROTTEN);
        since = tag.contains("Since") ? tag.getLong("Since") : -1;
        origin = tag.getString("Origin");
        hobbyDay = tag.contains("HobbyDay") ? tag.getLong("HobbyDay") : -1;
        sleptDay = tag.contains("SleptDay") ? tag.getLong("SleptDay") : -1;
        hurtDay = tag.contains("HurtDay") ? tag.getLong("HurtDay") : -100;
        giftDay = tag.contains("GiftDay") ? tag.getLong("GiftDay") : -100;
        giftFrom = tag.getString("GiftFrom");
        flowersPlanted = tag.getInt("Flowers");
        feastDay = tag.contains("FeastDay") ? tag.getLong("FeastDay") : -100;
        memories.clear();
        for (Tag t : tag.getList("Memories", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) t;
            memories.addLast(new Memory(one.getLong("Day"), one.getString("Text"), one.getInt("Weight")));
        }
        mendDay = tag.contains("MendDay") ? tag.getLong("MendDay") : -1;
        players.clear();
        for (Tag t : tag.getList("Players", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) t;
            if (!one.hasUUID("Id")) continue;
            Opinion o = new Opinion(one.getString("Name"), one.getInt("Affinity"));
            o.lastTalkDay = one.getLong("Talk");
            o.lastGiftDay = one.getLong("Gift");
            o.giftsToday = one.getInt("Gifts");
            o.lastFavourDay = one.contains("Favour") ? one.getLong("Favour") : -1;
            o.lastBookDay = one.contains("Book") ? one.getLong("Book") : -1;
            o.lastSorryDay = one.contains("Sorry") ? one.getLong("Sorry") : -1;
            o.lastPresentDay = one.contains("Present") ? one.getLong("Present") : -1;
            o.heardFrom = one.getString("Heard");
            PlayerFacts.load(one, o);                                       // [talk104]
            players.put(one.getUUID("Id"), o);
        }
        meeting = tag.contains("Meeting") ? Meetings.Meeting.load(tag.getCompound("Meeting")) : null;   // [talk104]
        PassItOn.load(tag.getList("Carrying", Tag.TAG_COMPOUND), carrying);
        advice = tag.contains("Advice") ? Advice.Case.load(tag.getCompound("Advice")) : null;           // [care105]
        adviceDay = tag.contains("AdviceDay") ? tag.getLong("AdviceDay") : -100;
        clearErrand();
        if (tag.contains("Errand")) {
            CompoundTag e = tag.getCompound("Errand");
            if (e.hasUUID("For")) {
                setErrand(e.getString("Kind"), e.getUUID("For"), e.getString("Item"), e.getInt("Count"), e.getLong("Day"));
                errandDone = e.getInt("Done");
            }
        }
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String name, E fallback) {
        try {
            return name.isEmpty() ? fallback : Enum.valueOf(type, name);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
