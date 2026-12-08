package com.jrpetty.mcassistant.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * [sports6] The games in a folk's words (the talk screen's Town → Sport, or typed): "Can I play in the match?" puts a player
 * on the side that is a man short in the match on now (the football or the basketball); "Will you play for my team?" asks it
 * onto the player's team (SportTeams.askFolk); "Who's top of the league?" and "When's the next game?" as the town has them.
 */
public final class SportTalk {

    private SportTalk() {}

    @Nullable
    static String talk(VillageFolkEntity f, Player p, String text) {
        String t = text.toLowerCase(Locale.ROOT).trim();
        if (!(p instanceof ServerPlayer sp) || !(f.level() instanceof ServerLevel level)) return null;
        if (t.contains("play in the match") || t.contains("can i play") || t.equals("let me play")) return join(level, f, sp);
        if (t.contains("play for my team") || t.contains("join my team")) return SportTeams.askFolk(sp, f);
        if (t.contains("top of the league") || t.contains("league table")) return league(f);
        if (t.contains("next game") || t.contains("next match")) return next(level, f);
        return null;
    }

    /** On to the side a man short in the match on now in its town (its own end's side if it lives there). */
    static String join(ServerLevel level, VillageFolkEntity f, ServerPlayer p) {
        UUID village = f.ownerId();
        if (village == null) return "There's nothing on here.";
        String side = Football.addPlayer(level, village, p);
        if (side == null) side = Basketball.addPlayer(level, village, p);
        if (side == null) {
            return FolkTalk.pick(f.getRandom(), "There's no game on just now.", "Nothing on today. Ask me on the rest day.", "Not now. Later, maybe.",
                "You've missed it, or it hasn't started.", "No game. Have a kickabout with the children.", "Wait for the rest day.");
        }
        return FolkTalk.pick(f.getRandom(), "Go on, then: you're with " + side + ".", "You're on for " + side + ". Try to keep up.",
            side + " are a man short. Off you go.", "Get on there with " + side + ".", "With " + side + ". Don't let them down.",
            "Right, you're " + side + ". Pass to me.");
    }

    static String league(VillageFolkEntity f) {
        UUID village = f.ownerId();
        List<League.Row> rows = village == null ? List.of() : League.table(village);
        if (rows.isEmpty()) return FolkTalk.pick(f.getRandom(), "No table yet. Nobody's played.", "The season hasn't started.", "Ask me after a match or two.");
        League.Row top = rows.get(0);
        String mine = Football.teamOf(f);
        String tail = mine != null && !mine.equals(top.team) ? " We're " + TownCalendar.ordinal(position(rows, mine)) + ", since you ask." : "";
        return League.capital(top.team) + ", on " + top.points() + " points." + tail;
    }

    static int position(List<League.Row> rows, String team) {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).team.equals(team)) return i + 1;
        return rows.size() + 1;
    }

    static String next(ServerLevel level, VillageFolkEntity f) {
        UUID village = f.ownerId();
        if (village == null) return "Who knows.";
        String now = Football.now(village);
        if (now == null) now = Basketball.now(village);
        if (now != null) return "There's one on now: " + now + ".";
        long day = level.getDayTime() / 24000L;
        long next = day;
        while (next < day + 8 && !RestDay.today(village, next)) next++;
        String when = next == day ? "today" : next == day + 1 ? "tomorrow" : "on the rest day";
        boolean pitch = Pitch.of(village) != null || FullPitch.of(village) != null;
        boolean court = SportVenues.court(village) != null;
        if (!pitch && !court) return "We've nowhere to play. The council should see to it.";
        return (pitch ? "Football " + when + " after dinner" : "") + (pitch && court ? "; " : "") + (court ? "basketball most evenings" : "") + ".";
    }
}
