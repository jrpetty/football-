package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.TownMindConfig;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [mayormind] Influence earned the old way: by talking to people. A source of its own on the influence page, "Friends and
 * manners", made of two things.
 *
 * <p><b>Knowing the town.</b> How many folk like you (warmth fifteen and over), across how many trades and families: one close
 * friend is not a town (MannersMath.breadth, ten at most).
 *
 * <p><b>Manners.</b> What you say, as the folk take it (MannersMath.read, from the talk box and the talk menu's lines): a
 * compliment, thanks, a kind word, remembering a folk's name or what it loves, keeping your word, raise it; rudeness, an insult,
 * a threat, a broken word lower it, more for every folk who saw (Witness: they remember it as their own, and tell others, a
 * witness's word only). Nice words do not farm: the second to the same folk in a day is worth half, the third a quarter, the
 * fourth nothing; the same compliment twice is hollow ("You said that already"), and laid on thick it starts to cost. A good
 * name fades a tenth a day, a sour one half as fast. Every change is written down with its reason ("+2 made a friend of
 * Bree", "-3 insulted Tom in front of Ada") and the last few are on the influence page.
 */
public final class Manners {

    private Manners() {}

    /** One player's talk with one folk today: the day, the kind things said, the last few phrases. */
    private static final class Talk {
        long day = -1;
        int kind, hollow;
        final Deque<String> gists = new ArrayDeque<>();
        /** [fix78] What it would say to the manners of the last words, had there been nothing else in them. */
        @Nullable String line;
    }

    private static final Map<String, Talk> TALKS = new ConcurrentHashMap<>();
    /** What was heard, for the tests: "Bree|KIND|+0.5". */
    private static final List<String> HEARD = new java.util.concurrent.CopyOnWriteArrayList<>();

    public static void resetForTests() {
        TALKS.clear();
        HEARD.clear();
    }

    // ------------------------------------------------------------------ the book (the town's ledger notes)

    /** "s=3.5;d=12;f=ab12cd34.ef56...;n=...;t=...;r=...;k=..." */
    static Map<String, String> book(UUID village, UUID player) {
        Map<String, String> m = new LinkedHashMap<>();
        String s = Ledger.note(village, "mind.m." + player);
        if (s == null || s.isEmpty()) return m;
        for (String one : s.split(";")) {
            int eq = one.indexOf('=');
            if (eq > 0) m.put(one.substring(0, eq), one.substring(eq + 1));
        }
        return m;
    }

    static void save(UUID village, UUID player, Map<String, String> m) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) {
            if (sb.length() > 0) sb.append(';');
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        Ledger.note(village, "mind.m." + player, sb.toString());
    }

    static Set<String> set(Map<String, String> m, String key) {
        Set<String> out = new HashSet<>();
        String s = m.get(key);
        if (s != null && !s.isEmpty()) for (String x : s.split("\\.")) if (!x.isEmpty()) out.add(x);
        return out;
    }

    static void set(Map<String, String> m, String key, Set<String> v) {
        List<String> l = new ArrayList<>(v);
        while (l.size() > 120) l.remove(0);
        m.put(key, String.join(".", l));
    }

    static String sid(UUID u) {
        return u.toString().substring(0, 8);
    }

    /** The player's manners in the town now, faded for the days since it was last brought up to date. */
    public static double score(UUID village, UUID player) {
        Map<String, String> m = book(village, player);
        double s = parse(m.get("s"));
        long d = (long) parse(m.get("d"));
        long day = today();
        return d > 0 && day > d ? MannersMath.faded(s, day - d) : s;
    }

    static double parse(@Nullable String s) {
        if (s == null || s.isEmpty()) return 0;
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return 0; }
    }

    static long today() {
        net.minecraft.server.MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        return server == null ? 0 : server.overworld().getDayTime() / 24000L;
    }

    /** Manners moved by so much, with its reason in the log ("+2 made a friend of Bree"). */
    static void add(UUID village, UUID player, double by, String why) {
        Map<String, String> m = book(village, player);
        long day = today();
        double s = score(village, player) + by;
        m.put("s", String.format(Locale.ROOT, "%.2f", Math.max(-40, Math.min(30, s))));
        m.put("d", Long.toString(day));
        save(village, player, m);
        int shown = (int) Math.round(by);
        if (shown == 0) shown = by > 0.05 ? 1 : by < -0.05 ? -1 : 0;
        if (shown != 0 && !why.isEmpty()) log(village, player, day, shown, why);
        Influence.stir(village, player);
    }

    static void log(UUID village, UUID player, long day, int delta, String why) {
        String s = Ledger.note(village, "mind.ml." + player);
        List<String> l = new ArrayList<>();
        if (s != null && !s.isEmpty()) for (String x : s.split("\\|")) l.add(x);
        l.add(day + "~" + delta + "~" + why.replace("|", "/").replace("~", "-"));
        while (l.size() > 12) l.remove(0);
        Ledger.note(village, "mind.ml." + player, String.join("|", l));
    }

    /** The reasons, latest first: {day, delta, words}. */
    public static List<String[]> reasons(UUID village, UUID player) {
        List<String[]> out = new ArrayList<>();
        String s = Ledger.note(village, "mind.ml." + player);
        if (s == null || s.isEmpty()) return out;
        String[] all = s.split("\\|");
        for (int i = all.length - 1; i >= 0; i--) {
            String[] q = all[i].split("~", 3);
            if (q.length == 3) out.add(q);
        }
        return out;
    }

    // ------------------------------------------------------------------ the source on the influence page

    /** Knowing the town: {liked, trades, families}. */
    static int[] known(UUID village, UUID player) {
        int liked = 0;
        Set<String> trades = new HashSet<>(), families = new HashSet<>();
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || !f.persona().rolled() || f.persona().affinity(player) < 15) continue;
            liked++;
            trades.add(f.stationTask().name());
            families.add(family(f));
        }
        return new int[]{ liked, trades.size(), families.size() };
    }

    /** A family: the folk's parents, else it and its partner, else itself. */
    static String family(VillageFolkEntity f) {
        String parents = f.life().parents();
        if (parents != null && !parents.isEmpty()) return "p:" + parents;
        UUID partner = f.life().partner();
        if (partner != null) return "c:" + (partner.compareTo(f.getUUID()) < 0 ? partner : f.getUUID());
        return "s:" + f.getUUID();
    }

    /** The "Friends and manners" part of a player's influence (Influence.compute). */
    public static Influence.Part part(UUID village, UUID player) {
        int[] k = known(village, player);
        int breadth = MannersMath.breadth(k[0], k[1], k[2]);
        double m = score(village, player);
        int pts = TownMindConfig.mannersOn() ? MannersMath.part(breadth, m) : 0;
        String detail = k[0] == 0 ? "nobody here warms to you yet"
            : "liked by " + k[0] + " across " + k[1] + (k[1] == 1 ? " trade" : " trades") + " and " + k[2] + (k[2] == 1 ? " family" : " families");
        if (m >= 3) detail += "; known for your manners";
        else if (m <= -3) detail += "; known for your tongue";
        return new Influence.Part(Influence.Source.MANNERS, pts, detail);
    }

    /** The section on the influence page (InfluencePage): how far you know the town, and the latest reasons. */
    public static void influenceSection(ServerLevel level, UUID village, UUID player, LifePage page) {
        int[] k = known(village, player);
        double m = score(village, player);
        page.heading("Friends and manners");
        page.text("You know " + k[0] + (k[0] == 1 ? " folk" : " folk") + " here well enough to be liked, across " + k[1] + (k[1] == 1 ? " trade" : " trades")
            + " and " + k[2] + (k[2] == 1 ? " family" : " families") + " (" + MannersMath.breadth(k[0], k[1], k[2]) + " of 10). Your manners: "
            + (m >= 3 ? "warm" : m >= 1 ? "civil" : m > -1 ? "unremarked" : m > -3 ? "sharp" : "a byword") + " ("
            + String.format(Locale.ROOT, "%+.1f", m) + ").", 4);
        int shown = 0;
        for (String[] r : reasons(village, player)) {
            if (shown++ >= 6) break;
            int d = (int) parse(r[1]);
            page.row(new ItemStack(d >= 0 ? Items.SUNFLOWER : Items.WITHER_ROSE), MannersMath.signed(d) + " " + r[2], "Day " + ((long) parse(r[0]) + 1) + ".", "");
        }
        if (shown == 0) page.text("Talk to folk: a kind word, a compliment, their name remembered. Many folk count for more than one friend, "
            + "and the same nice thing said twice counts for nothing.", 4);
        page.buttons().button("The town's mind", "open", LifePage.args("p", "mind")).button("Wages by trade", "open", LifePage.args("p", "industry"));
    }

    // ------------------------------------------------------------------ hearing it

    static Talk talk(UUID player, UUID folk, long day) {
        Talk t = TALKS.computeIfAbsent(player + ">" + folk, x -> new Talk());
        if (t.day != day) { t.day = day; t.kind = 0; t.hollow = 0; }
        if (TALKS.size() > 8192) TALKS.clear();
        return t;
    }

    /**
     * Something said to a folk (FolkTalk.answer): its tone felt, the folk's warmth and the player's manners moved, witnesses
     * remembering a nasty word; what the folk says back when the words were only manners (a compliment, an insult), or null to
     * let the talk go on as it would (a question asked politely, thanks: their answers are their own).
     *
     * <p>[fix78] A thing asked for nicely is still asked for: "a pint, please" and "you're a star: a room for the night?" go on to
     * whoever answers them, and what it would have said to the manners alone is kept for when nobody does ({@link #unanswered}).
     * "Nice to be asked nicely" used to be all a player got for a pint, a room, or anything else with a please in it.
     */
    @Nullable
    public static String heard(VillageFolkEntity f, Player p, TalkTopic topic, String text, boolean typed) {
        UUID village = f.ownerId();
        if (village == null || f.isBaby() || !(f.level() instanceof ServerLevel level) || !f.persona().rolled()) return null;
        String t = MannersMath.norm(text);
        // The town's mind: what it wants of a leader.
        if (typed && (t.contains("want from a leader") || t.contains("want from a mayor") || t.contains("want in a leader") || t.contains("want of a leader")
                || t.contains("want from the leader") || t.contains("should the leader do") || t.contains("should a leader do")
                || t.contains("want from your leader") || t.contains("what would you have the"))) return TownMind.wish(f);
        if (!TownMindConfig.mannersOn()) return null;
        long day = level.getDayTime() / 24000L;
        UUID me = p.getUUID();
        String who = p.getName().getString(), name = f.displayNameCap(), first = name.split(" ")[0];
        Map<String, String> book = book(village, me);
        Set<String> known = set(book, "k");
        boolean metBefore = known.contains(sid(f.getUUID()));
        if (!metBefore) { known.add(sid(f.getUUID())); set(book, "k", known); save(village, me, book); }
        // What it told the player of itself: the player may remember it later.
        if (topic == TalkTopic.ABOUT || topic == TalkTopic.HOBBY || topic == TalkTopic.DREAMS || topic == TalkTopic.PEOPLE) {
            Set<String> taught = set(book, "t");
            if (taught.add(sid(f.getUUID()))) { set(book, "t", taught); save(village, me, book); }
        }
        Talk talk = talk(me, f.getUUID(), day);
        talk.line = null;
        int before = f.persona().affinity(me);
        String reply = null;
        // The menu's "Well done": the folk's own thanks (FolkTalk.praise) warm it; the town hears of the kind word.
        if (!typed && topic == TalkTopic.PRAISE) {
            talk.kind++;
            double worth = MannersMath.kindWorth(1, talk.kind, false);
            if (worth > 0) add(village, me, worth, worth >= 0.5 ? "a kind word for " + name + "'s work" : "");
            HEARD.add(name + "|PRAISE|" + worth);
            friendCheck(level, f, p, before, book);
            return null;
        }
        if (!typed || text.isBlank()) { friendCheck(level, f, p, before, book); return null; }
        MannersMath.Read read = MannersMath.read(text);
        boolean grumpy = f.life().has(Social.Trait.GRUMPY), shy = f.life().has(Social.Trait.SHY);
        if (read.tone().bad()) {
            int hurt = MannersMath.hurt(read.tone(), grumpy);
            f.persona().feelFor(me, who, -hurt);
            Witness.Kind kind = read.tone() == MannersMath.Tone.THREAT ? Witness.Kind.THREATENED : read.tone() == MannersMath.Tone.INSULT ? Witness.Kind.INSULTED
                : Witness.Kind.SNAPPED;
            Witness.dealt(f, p, kind, "");
            f.persona().remember(day, who + (kind == Witness.Kind.THREATENED ? " threatened me" : kind == Witness.Kind.INSULTED ? " insulted me" : " was rude to me"),
                kind == Witness.Kind.THREATENED ? 6 : 3);
            List<VillageFolkEntity> saw = Witness.seen(level, p, kind, "", f, -Math.max(1, hurt / 3));
            double cost = MannersMath.nastyCost(read.strength(), saw.size(), before);
            String words = (kind == Witness.Kind.THREATENED ? "threatened " : kind == Witness.Kind.INSULTED ? "insulted " : "snapped at ") + name
                + (saw.isEmpty() ? "" : " in front of " + names(saw));
            add(village, me, -cost, words);
            HEARD.add(name + "|" + read.tone() + "|-" + String.format(Locale.ROOT, "%.1f", cost) + "|" + saw.size());
            if (!saw.isEmpty()) {
                VillageFolkEntity w = saw.get(0);
                w.getLookControl().setLookAt(p, 30.0F, 30.0F);
                w.sayLater(MindLines.say(level.getRandom(), saw.size() > 1 ? MindLines.Kind.WITNESS_GASP : MindLines.Kind.WITNESS_TUT, who, "", "", ""), 30);
            }
            level.sendParticles(ParticleTypes.ANGRY_VILLAGER, f.getX(), f.getY() + 2.1, f.getZ(), 4, 0.3, 0.2, 0.3, 0.02);
            MindLines.Kind line = read.tone() == MannersMath.Tone.THREAT ? MindLines.Kind.THREAT_REPLY : read.tone() == MannersMath.Tone.RUDE ? MindLines.Kind.RUDE_REPLY
                : grumpy ? MindLines.Kind.INSULT_GRUMPY : shy ? MindLines.Kind.INSULT_SHY : MindLines.Kind.INSULT_HURT;
            Standing.stir(village, me);
            return MindLines.say(level.getRandom(), line, who, "", "", "");
        }
        // Remembering: its name (from a second meeting), what it loves (once it told you).
        boolean credited = false;
        if (metBefore && hasWord(t, first.toLowerCase(Locale.ROOT))) {
            Set<String> names = set(book, "n");
            if (names.add(sid(f.getUUID()))) {
                set(book, "n", names);
                save(village, me, book);
                f.persona().feelFor(me, who, 2);
                add(village, me, 0.7, "remembered " + first + "'s name");
                reply = MindLines.say(level.getRandom(), MindLines.Kind.NAME_REMEMBERED, who, "", "", first);
                credited = true;
            }
        }
        String interest = interest(f, t);
        if (interest != null && set(book, "t").contains(sid(f.getUUID()))) {
            Set<String> r = set(book, "r");
            if (r.add(sid(f.getUUID()))) {
                set(book, "r", r);
                save(village, me, book);
                f.persona().feelFor(me, who, 3);
                add(village, me, 1.2, "remembered that " + first + " loves " + interest);
                reply = MindLines.say(level.getRandom(), MindLines.Kind.INTEREST_REMEMBERED, who, "", "", interest);
                credited = true;
            }
        }
        boolean pure = topic == TalkTopic.SAY || topic == TalkTopic.OPEN;   // "thank you" is the folk's own to answer (FolkTalk.praise)
        // [fix78] Something asked for along with it: that is what gets the answer, and the name remembered is remarked on after.
        boolean asked = topic == TalkTopic.SAY ? MannersMath.asks(text) : topic != TalkTopic.OPEN && topic != TalkTopic.PRAISE;
        if (asked && reply != null) { f.sayLater(reply, 60); reply = null; }
        if (read.tone() == MannersMath.Tone.KIND) {
            String gist = MannersMath.gist(text, first);
            boolean hollow = !gist.isEmpty() && talk.gists.contains(gist) || recentGist(me, f.getUUID(), gist);
            if (hollow) {
                talk.hollow++;
                HEARD.add(name + "|HOLLOW|0");
                if (talk.hollow >= 2) {
                    f.persona().feelFor(me, who, -1);
                    add(village, me, -0.3, "laid it on thick with " + name);
                }
                remember(me, f.getUUID(), gist);
                return pure ? back(talk, asked, MindLines.say(level.getRandom(), MindLines.Kind.KIND_HOLLOW, who, "", "", "")) : reply;
            }
            talk.kind++;
            remember(me, f.getUUID(), gist);
            if (!gist.isEmpty()) { talk.gists.addLast(gist); while (talk.gists.size() > 6) talk.gists.pollFirst(); }
            int warmth = topic == TalkTopic.PRAISE ? 0 : MannersMath.warmth(read.strength(), talk.kind, grumpy, shy);
            if (warmth > 0) f.persona().feelFor(me, who, warmth);
            double worth = MannersMath.kindWorth(read.strength(), talk.kind, !metBefore);
            if (worth > 0) add(village, me, worth, worth >= 0.45 ? read.what() + " for " + name : "");
            HEARD.add(name + "|KIND|" + String.format(Locale.ROOT, "%.2f", worth));
            if (read.strength() >= 2 && talk.kind == 1) Witness.seen(level, p, Witness.Kind.KIND_WORD, "", f, 0);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, f.getX(), f.getY() + 2.1, f.getZ(), 3, 0.3, 0.2, 0.3, 0.02);
            friendCheck(level, f, p, before, book);
            if (!pure) return reply;
            if (talk.kind > 3) return back(talk, asked, MindLines.say(level.getRandom(), MindLines.Kind.KIND_ENOUGH, who, "", "", ""));
            if (credited && !asked) return reply;
            return back(talk, asked, MindLines.say(level.getRandom(), shy ? MindLines.Kind.KIND_SHY : grumpy ? MindLines.Kind.KIND_GRUMPY : MindLines.Kind.KIND_WARM,
                who, "", "", ""));
        }
        if (read.tone() == MannersMath.Tone.POLITE) {
            talk.kind++;
            double worth = 0.4 * MannersMath.diminish(talk.kind);
            if (worth > 0) add(village, me, worth, "");
            if (talk.kind == 1) f.persona().feelFor(me, who, 1);
            HEARD.add(name + "|POLITE|" + worth);
            friendCheck(level, f, p, before, book);
            if (topic != TalkTopic.SAY) return reply;
            return back(talk, true, reply != null ? reply : MindLines.say(level.getRandom(), MindLines.Kind.POLITE_REPLY, who, "", "", ""));
        }
        friendCheck(level, f, p, before, book);
        return reply != null && topic == TalkTopic.SAY ? back(talk, true, reply) : null;
    }

    /** [fix78] What it says to the manners: at once, or kept for when nothing else in the words has an answer. */
    @Nullable
    private static String back(Talk talk, boolean more, String line) {
        if (!more) return line;
        talk.line = line;
        return null;
    }

    /** [fix78] The words had good manners and nothing else anybody made out: what it says to those, or null. */
    @Nullable
    static String unanswered(VillageFolkEntity f, Player p) {
        Talk t = TALKS.get(p.getUUID() + ">" + f.getUUID());
        String line = t == null ? null : t.line;
        if (t != null) t.line = null;
        return line;
    }

    /** The last phrases said to each folk across the days ("said that yesterday" is still hollow): player>folk to gists. */
    private static final Map<String, Deque<String>> SAID = new ConcurrentHashMap<>();

    static boolean recentGist(UUID player, UUID folk, String gist) {
        if (gist.isEmpty()) return false;
        Deque<String> d = SAID.get(player + ">" + folk);
        return d != null && d.contains(gist);
    }

    static void remember(UUID player, UUID folk, String gist) {
        if (gist.isEmpty()) return;
        Deque<String> d = SAID.computeIfAbsent(player + ">" + folk, x -> new ArrayDeque<>());
        if (!d.contains(gist)) d.addLast(gist);
        while (d.size() > 10) d.pollFirst();
        if (SAID.size() > 8192) SAID.clear();
    }

    /** "Ada", "Ada and Fen", "Ada, Fen and two others". */
    static String names(List<VillageFolkEntity> saw) {
        if (saw.size() == 1) return saw.get(0).displayNameCap();
        if (saw.size() == 2) return saw.get(0).displayNameCap() + " and " + saw.get(1).displayNameCap();
        return saw.get(0).displayNameCap() + ", " + saw.get(1).displayNameCap() + " and " + (saw.size() - 2) + (saw.size() == 3 ? " other" : " others");
    }

    static boolean hasWord(String t, String w) {
        return !w.isEmpty() && t.contains(" " + w + " ");
    }

    /** What it loves, if these words name it: its pastime, the gift it loves, its favourite food, its dream. */
    @Nullable
    static String interest(VillageFolkEntity f, String t) {
        Persona me = f.persona();
        String hobby = me.hobby().word;
        if (hasWord(t, hobby) || t.contains(" " + hobby.substring(0, Math.min(hobby.length(), 5)))) return hobby;
        String gift = switch (me.loves()) {
            case FLOWERS -> "flowers";
            case SWEETS -> "sweets";
            case GEMS -> "gems";
            case BOOKS -> "books";
            case MUSIC -> "music";
            case FISH -> "fish";
            case TOOLS -> "tools";
            case WOOL -> "wool";
            case GOLD -> "gold";
            default -> "";
        };
        if (!gift.isEmpty() && t.contains(" " + gift.substring(0, gift.length() - 1))) return gift;
        String food = me.food().replace('_', ' ');
        if (!food.isEmpty() && t.contains(" " + food)) return food;
        return null;
    }

    /** It has come to count the player a friend (warmth forty): written down once, and it says so. */
    static void friendCheck(ServerLevel level, VillageFolkEntity f, Player p, int before, Map<String, String> book) {
        UUID village = f.ownerId();
        if (village == null) return;
        int now = f.persona().affinity(p.getUUID());
        if (now < 40) return;
        Set<String> friends = set(book(village, p.getUUID()), "f");
        if (!friends.add(sid(f.getUUID()))) return;
        Map<String, String> m = book(village, p.getUUID());
        set(m, "f", friends);
        save(village, p.getUUID(), m);
        add(village, p.getUUID(), 1.6, "made a friend of " + f.displayNameCap());
        f.sayLater(MindLines.say(level.getRandom(), MindLines.Kind.FRIEND_MADE, p.getName().getString(), "", "", ""), 50);
        level.sendParticles(ParticleTypes.HEART, f.getX(), f.getY() + 2.1, f.getZ(), 3, 0.3, 0.2, 0.3, 0.02);
    }

    /** An errand the player took on, let lapse (Errands.live): a broken word. */
    public static void brokeWord(VillageFolkEntity f, @Nullable UUID player) {
        UUID village = f.ownerId();
        if (village == null || player == null || !TownMindConfig.mannersOn()) return;
        String name = f.persona().nameOf(player);
        f.persona().feelFor(player, name == null ? "" : name, -3);
        add(village, player, -1.5, "never came back with what " + f.displayNameCap() + " asked for");
    }

    /** Once a morning (TownMind.morning): nothing to do but keep the books tidy; the fading is worked out when read. */
    static void morning(ServerLevel level, UUID village, long day) {
        if (TALKS.size() > 4096) TALKS.clear();
    }

    // ------------------------------------------------------------------ tests

    public static List<String> heardForTests() {
        return new ArrayList<>(HEARD);
    }

    public static int partForTests(UUID village, UUID player) {
        return part(village, player).points();
    }

    /** Tests: a new day for every talk (the diminishing return starts again). */
    public static void newDayForTests() {
        for (Talk t : TALKS.values()) t.day = -1;
    }

    public static void setScoreForTests(UUID village, UUID player, double s) {
        Map<String, String> m = book(village, player);
        m.put("s", Double.toString(s));
        m.put("d", Long.toString(today()));
        save(village, player, m);
    }

    /** Tests: as if the player had talked to this folk on an earlier day. */
    public static void metForTests(UUID village, UUID player, VillageFolkEntity f) {
        Map<String, String> m = book(village, player);
        Set<String> k = set(m, "k");
        k.add(sid(f.getUUID()));
        set(m, "k", k);
        save(village, player, m);
    }

    public static boolean isPlayer(Player p) {
        return p instanceof ServerPlayer;
    }
}
