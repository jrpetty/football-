package com.jrpetty.mcassistant.entity;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a whole village thinks of a player: worked out from what each of its folk
 * thinks of them, so it is earned one person at a time — by talking with them,
 * bringing them what they want, doing what they ask, and keeping the monsters off
 * — and lost the same way.
 *
 * <p>It is the player's title in that village, from outcast to hero, and it
 * matters: a friend of the village finds folk readier to do favours and to come
 * along; an honoured guest is built a house of their own; a hero has their name set
 * on the village's monument; an outcast gets nothing from anyone.
 */
public final class Standing {

    private Standing() {}

    public enum Title {
        OUTCAST("an outcast", "Outcast of "),
        UNWELCOME("unwelcome", "Unwelcome in "),
        STRANGER("a stranger", "Stranger to "),
        VISITOR("a visitor", "Visitor to "),
        FRIEND("a friend of the village", "Friend of "),
        HONOURED("an honoured guest", "Honoured guest of "),
        HERO("the village's hero", "Hero of ");

        public final String words, prefix;

        Title(String words, String prefix) {
            this.words = words;
            this.prefix = prefix;
        }

        public boolean atLeast(Title other) { return ordinal() >= other.ordinal(); }
    }

    /** The village's view of one player: the average warmth of those who know them,
     *  how many do, and the title it comes to. */
    public record View(int score, int knownBy, Title title, String bestFriend, String worstCritic) {}

    private record Cached(View view, long until) {}

    private static final Map<String, Cached> CACHE = new ConcurrentHashMap<>();

    public static View of(UUID village, UUID player, long gameTime) {
        String key = village + "/" + player;
        Cached c = CACHE.get(key);
        if (c != null && c.until() > gameTime) return c.view();
        View v = compute(village, player);
        CACHE.put(key, new Cached(v, gameTime + 100));
        if (CACHE.size() > 512) CACHE.clear();
        return v;
    }

    /** Forget the cached view, so a change is felt at once. */
    public static void stir(UUID village, UUID player) {
        CACHE.remove(village + "/" + player);
    }

    /** [belong94] How many of the folk who like a player most make up what the town thinks of them, for the score as it is shown. */
    static final int MOST = 5;

    /**
     * [belong94] The town's warmth from the folk who know the player: every one who dislikes them, and at least {@code least}
     * of those who don't, the warmest first, as many more as serve them best. It was the plain average, and saying hello to
     * ten strangers took a hero down to a visitor: each new face that only half knew them pulled it down.
     */
    static int warmth(java.util.List<int[]> of, int least) {
        long sum = 0, weights = 0;
        java.util.List<int[]> warm = new java.util.ArrayList<>();
        for (int[] o : of) {
            if (o[0] >= 0) { warm.add(o); continue; }
            sum += (long) o[0] * o[1];
            weights += o[1];
        }
        if (warm.isEmpty()) return weights == 0 ? 0 : (int) (sum / weights);
        warm.sort((a, b) -> b[0] != a[0] ? Integer.compare(b[0], a[0]) : Integer.compare(b[1], a[1]));
        int most = Integer.MIN_VALUE, need = Math.min(least, warm.size());
        for (int i = 0; i < warm.size(); i++) {
            sum += (long) warm.get(i)[0] * warm.get(i)[1];
            weights += warm.get(i)[1];
            if (i + 1 >= need) most = Math.max(most, (int) (sum / weights));
        }
        return most;
    }

    /** Tests: {affinity, weight} each. */
    public static int warmthForTests(java.util.List<int[]> of, int least) { return warmth(of, least); }

    private static View compute(UUID village, UUID player) {
        int known = 0;
        java.util.List<int[]> of = new java.util.ArrayList<>();
        int best = Integer.MIN_VALUE, worst = Integer.MAX_VALUE;
        String bestName = "", worstName = "";
        int bestW = Integer.MIN_VALUE, worstW = Integer.MAX_VALUE;
        String bestWName = "", worstWName = "";
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || !f.persona().rolled() || !f.persona().knows(player)) continue;
            int aff = f.persona().affinity(player);
            // [featfolk] Formed from its witnesses: a folk who saw the player or dealt with them counts four times, one
            // with a witness's word for it twice, anyone else once (TownOpinion.weight).
            int w = TownOpinion.weight(f, player);
            of.add(new int[]{ aff, w });
            known++;
            // Its best friend and worst critic are folk who know the player for themselves, where there are any.
            if (w == 4) {
                if (aff > bestW) { bestW = aff; bestWName = f.displayNameCap(); }
                if (aff < worstW) { worstW = aff; worstWName = f.displayNameCap(); }
            }
            if (aff > best) { best = aff; bestName = f.displayNameCap(); }
            if (aff < worst) { worst = aff; worstName = f.displayNameCap(); }
        }
        if (!bestWName.isEmpty()) { best = bestW; bestName = bestWName; }
        if (!worstWName.isEmpty()) { worst = worstW; worstName = worstWName; }
        int score = warmth(of, MOST);
        Title t;
        if (known == 0) t = Title.STRANGER;
        else if (score <= -40) t = Title.OUTCAST;
        else if (score <= -12) t = Title.UNWELCOME;
        else if (score >= 50 && known >= 5) t = Title.HERO;
        else if (known >= 3 && warmth(of, 3) >= 30) { t = Title.HONOURED; score = Math.max(30, score); }
        else if (warmth(of, 1) >= 12) { t = Title.FRIEND; score = Math.max(12, score); }
        else t = Title.VISITOR;
        return new View(score, known, t, best >= 30 ? bestName : "", worst <= -15 ? worstName : "");
    }

    /** "Friend of Oakford". */
    public static String titleIn(UUID village, Title t) {
        return t.prefix + Villages.name(village);
    }

    public static void resetForTests() { CACHE.clear(); }
}
