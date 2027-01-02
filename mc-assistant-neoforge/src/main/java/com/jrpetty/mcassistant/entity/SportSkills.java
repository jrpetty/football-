package com.jrpetty.mcassistant.entity;

import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [sports6] Each folk's hand at the games, grown by playing them: football (its touch, its passing and shooting, its
 * tackling, its saves), basketball (its handling and its shot), golf (its swing and its putting). Experience a touch, a
 * pass, a goal, a basket, a round; the level (0 to 50) is the root of it, as a trade's is (AssistantEntity.levelFor), so the
 * first matches teach the most. A level of 20 or more and the town calls it a footballer (a player, a golfer).
 *
 * <p>What the level does: how true a pass and a shot go (the spread off the aim narrows with it), how often a tackle comes
 * off, how quickly a keeper reacts and how far it dives, how well a dribbler keeps the ball, how a golfer's swing holds its
 * line and its weight. Kept with the teams (SportTeams).
 *
 * <p>And its spirits: a match won lifts it the next day, a hole in one for a week; a heavy defeat takes a little off.
 */
public final class SportSkills {

    private SportSkills() {}

    public static final int FOOTBALL = 0, BASKETBALL = 1, GOLF = 2;
    private static final String[] WORDS = { "football", "basketball", "golf" };

    /** The last match each folk played: the day, and +1 won, 0 drawn, -1 lost (-2 a thrashing); a hole in one's day. */
    private static final Map<UUID, long[]> LAST = new ConcurrentHashMap<>();

    public static void resetForTests() {
        LAST.clear();
    }

    /** Experience at a game. */
    public static int xp(UUID u, int game) {
        int[] s = SportTeams.skillMap().get(u);
        return s == null || s.length <= game ? 0 : s[game];
    }

    /** The level at a game, 0 to 50: the square root of a fifth of its experience. */
    public static int level(UUID u, int game) {
        return Math.min(50, (int) Math.sqrt(xp(u, game) / 5.0));
    }

    public static int level(Entity e, int game) {
        return e instanceof net.minecraft.world.entity.player.Player ? 25 : level(e.getUUID(), game);
    }

    /** Experience gained at a game. */
    public static void gain(UUID u, int game, int n) {
        int[] s = SportTeams.skillMap().computeIfAbsent(u, k -> new int[3]);
        if (s.length < 3) {
            s = java.util.Arrays.copyOf(s, 3);
            SportTeams.skillMap().put(u, s);
        }
        s[game] += n;
        SportTeams.changed();
    }

    public static void gain(Entity e, int game, int n) {
        if (e instanceof VillageFolkEntity) gain(e.getUUID(), game, n);
    }

    /** How far off true it goes (a spread's multiplier): 1.6 for a novice, 0.55 for a master. */
    public static double spread(Entity e, int game) {
        return 1.6 - level(e, game) * 0.021;
    }

    /** A folk's standing at the games for its card, or null: "a footballer (level 24)". */
    public static String title(VillageFolkEntity f) {
        int best = -1, at = 0;
        for (int g = 0; g < 3; g++) {
            int l = level(f.getUUID(), g);
            if (l > best) { best = l; at = g; }
        }
        if (best < 8) return null;
        String who = at == FOOTBALL ? "footballer" : at == BASKETBALL ? "basketball player" : "golfer";
        return (best >= 30 ? "a fine " : best >= 20 ? "a " : "a keen ") + who + " (" + WORDS[at] + " " + best + ")";
    }

    /** A match played: its result for its spirits. */
    public static void played(UUID u, long day, int forGoals, int against) {
        int r = forGoals > against ? 1 : forGoals == against ? 0 : against - forGoals >= 3 ? -2 : -1;
        LAST.put(u, new long[]{ day, r });
    }

    /** A hole in one. */
    public static void aceDay(UUID u, long day) {
        LAST.put(u, new long[]{ day, 9 });
    }

    /** Its spirits (Pastimes.mood): a win yesterday or today +3, a draw +1, a thrashing -2; a hole in one +6 for a week. */
    static int mood(VillageFolkEntity f, long day, int m, List<Object[]> why) {
        long[] l = LAST.get(f.getUUID());
        if (l == null) return m;
        if (l[1] == 9 && day - l[0] <= 7) { why.add(new Object[]{ "holeinone", 6 }); return m + 6; }
        if (day - l[0] > 1) return m;
        if (l[1] == 1) { why.add(new Object[]{ "matchwon", 3 }); return m + 3; }
        if (l[1] == 0) { why.add(new Object[]{ "matchdrawn", 1 }); return m + 1; }
        if (l[1] == -2) { why.add(new Object[]{ "matchlost", -2 }); return m - 2; }
        return m;
    }

    static String moodWords(VillageFolkEntity f, String key) {
        var r = f.getRandom();
        return switch (key) {
            case "matchwon" -> FolkTalk.pick(r, "We won yesterday. I'm still walking taller.", "A win's a win. Ask anybody.",
                "Did you hear the score? We were magnificent.", "We beat them fair and square.", "My legs ache and I don't mind at all.",
                "Three points. I'll be telling my grandchildren.");
            case "matchdrawn" -> FolkTalk.pick(r, "A draw. Could have been worse.", "Honours even, as they say.", "We shared the points. Fair, I suppose.",
                "Nobody lost. Nobody won either.", "A draw's better than a kick in the shins.", "We held them, at least.");
            case "matchlost" -> FolkTalk.pick(r, "We got thrashed. Don't ask.", "I'd rather not talk about the match.", "They ran rings round us.",
                "Somebody left the gate open at the back, I can tell you that.", "We'll get them next time.", "The less said the better.");
            case "holeinone" -> FolkTalk.pick(r, "A hole in one! In one!", "One stroke. One. I'll have it carved on my stone.",
                "Did you hear about my hole in one?", "I've bought everybody a drink and I'd do it again.", "I could hardly see it go in. Then it was gone.",
                "Pure skill. And a bit of luck. Mostly skill.");
            default -> "";
        };
    }
}
