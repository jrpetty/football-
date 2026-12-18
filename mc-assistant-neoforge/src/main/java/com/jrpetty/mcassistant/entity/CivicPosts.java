package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * [mayor] The lesser offices a player (or, for some, a folk) holds in a town's government, below its leader: a seat on the
 * council, the chief constable and the treasurer a leader appoints, and the ways up in towns that do not elect a mayor (an
 * elder's seat, a guild seat, a quarter's delegate, the lord's reeve, the chapel's warden, the committee, an officer's
 * commission). Each is held from a day, by election, appointment or a body's vote, and each counts toward the holder's
 * influence (Influence) and puts its title after the holder's name (PlayerCivic.titled).
 *
 * <p>Kept in the town's ledger notes ("civic.posts": post~id~name~day~player~how;...), so they last with the world.
 */
public final class CivicPosts {

    private CivicPosts() {}

    public enum Post {
        COUNCILLOR("councillor", "Councillor", false, 10),
        CONSTABLE("chief constable", "Chief Constable", true, 8),
        TREASURER("treasurer", "Treasurer", true, 8),
        ELDER("elder of the council", "Elder", false, 8),
        GUILD("seat on the guild", "Guild Master", false, 8),
        DELEGATE("quarter's delegate", "Delegate", false, 8),
        REEVE("lord's reeve", "Reeve", true, 10),
        WARDEN("chapel warden", "Warden", true, 8),
        COMMITTEE("seat on the committee", "Committee Member", false, 8),
        OFFICER("officer's commission", "Captain", false, 8);

        public final String words, title;
        /** Held by one at a time (a new appointment replaces the last). */
        public final boolean single;
        /** What it adds to its holder's influence. */
        public final int sway;

        Post(String words, String title, boolean single, int sway) {
            this.words = words;
            this.title = title;
            this.single = single;
            this.sway = sway;
        }

        @Nullable
        public static Post named(String s) {
            try { return valueOf(s.trim().toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { return null; }
        }
    }

    /** One holder: who (a player or a folk), since when, and how it came to the post. */
    public record Holder(Post post, UUID id, String name, long since, boolean player, String how) {}

    // ------------------------------------------------------------------ kept with the town

    public static List<Holder> all(UUID village) {
        List<Holder> out = new ArrayList<>();
        String s = Ledger.note(village, "civic.posts");
        if (s == null || s.isEmpty()) return out;
        for (String one : s.split(";")) {
            String[] q = one.split("~", -1);
            if (q.length < 6) continue;
            Post p = Post.named(q[0]);
            if (p == null) continue;
            try {
                out.add(new Holder(p, UUID.fromString(q[1]), q[2], Long.parseLong(q[3]), "1".equals(q[4]), q[5]));
            } catch (RuntimeException ignored) {
                // an old line: dropped
            }
        }
        return out;
    }

    static void save(UUID village, List<Holder> list) {
        StringBuilder sb = new StringBuilder();
        for (Holder h : list) {
            if (sb.length() > 0) sb.append(';');
            sb.append(h.post().name()).append('~').append(h.id()).append('~').append(clean(h.name())).append('~').append(h.since())
                .append('~').append(h.player() ? "1" : "0").append('~').append(clean(h.how()));
        }
        Ledger.note(village, "civic.posts", sb.toString());
    }

    private static String clean(String s) {
        return s.replace("~", "-").replace(";", ",");
    }

    public static List<Holder> holders(UUID village, Post post) {
        List<Holder> out = new ArrayList<>();
        for (Holder h : all(village)) if (h.post() == post) out.add(h);
        return out;
    }

    @Nullable
    public static Holder holder(UUID village, Post post) {
        List<Holder> h = holders(village, post);
        return h.isEmpty() ? null : h.get(0);
    }

    public static boolean holds(@Nullable UUID village, UUID who, Post post) {
        if (village == null) return false;
        for (Holder h : all(village)) if (h.post() == post && h.id().equals(who)) return true;
        return false;
    }

    /** Every post this one holds in this town. */
    public static List<Post> of(UUID village, UUID who) {
        List<Post> out = new ArrayList<>();
        for (Holder h : all(village)) if (h.id().equals(who)) out.add(h.post());
        return out;
    }

    /** Into the post: the chronicle has it, and a player is told. Replaces the last holder of a post held by one. */
    public static void grant(ServerLevel level, UUID village, Post post, UUID who, String name, boolean player, String how) {
        long day = Civics.day(level);
        List<Holder> list = all(village);
        list.removeIf(h -> h.post() == post && (post.single || h.id().equals(who)));
        list.add(new Holder(post, who, name, day, player, how));
        save(village, list);
        Villages.tell(village, day, name + " became " + Villages.name(village) + "'s " + post.words + " (" + how + ")");
        if (player) {
            MayorPath.served(village, who, "the " + post.words);              // [mayortrust] served, and remembered after
            Player p = level.getPlayerByUUID(who);
            if (p instanceof ServerPlayer sp) {
                Citizens.refresh(sp);
                if (post == Post.COUNCILLOR) Advancements.grant(sp, "village/councillor");
            }
            Influence.stir(village, who);
        }
    }

    /** Out of the post. True if it was held. */
    public static boolean revoke(ServerLevel level, UUID village, Post post, UUID who, String why) {
        List<Holder> list = all(village);
        Holder was = null;
        for (Holder h : list) if (h.post() == post && h.id().equals(who)) was = h;
        if (was == null) return false;
        list.remove(was);
        save(village, list);
        if (!why.isEmpty()) Villages.tell(village, Civics.day(level), was.name() + " is no longer " + Villages.name(village) + "'s " + post.words + ": " + why);
        if (was.player()) {
            Player p = level.getPlayerByUUID(who);
            if (p instanceof ServerPlayer sp) Citizens.refresh(sp);
            Influence.stir(village, who);
        }
        return true;
    }

    /** Out of every post in this town (a conviction, banishment). How many there were. */
    public static int revokeAll(ServerLevel level, UUID village, UUID who, String why) {
        int n = 0;
        for (Post p : of(village, who)) if (revoke(level, village, p, who, why)) n++;
        return n;
    }

    /** The posts that came by an election, cleared at the next count (they are stood for again). */
    static void clearElected(UUID village, Post post) {
        List<Holder> list = all(village);
        list.removeIf(h -> h.post() == post && h.how().startsWith("elected"));
        save(village, list);
    }

    // ------------------------------------------------------------------ titles

    /** "Councillor of Oakford", the first post a player holds anywhere, or null. */
    @Nullable
    public static String titleOf(UUID player) {
        for (Villages.Village v : Villages.every()) {
            for (Holder h : all(v.id())) {
                if (h.player() && h.id().equals(player)) return h.post().title + " of " + Villages.name(v.id());
            }
        }
        return null;
    }

    /** What its posts add to a player's influence here (twenty at most with its other offices: Influence). */
    static int sway(UUID village, UUID player) {
        int n = 0;
        for (Post p : of(village, player)) n += p.sway;
        return n;
    }

    public static void resetForTests(UUID village) {
        Ledger.note(village, "civic.posts", "");
    }
}
