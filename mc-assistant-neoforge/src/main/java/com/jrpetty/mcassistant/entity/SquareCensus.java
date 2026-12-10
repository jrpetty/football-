package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [square6] Who is about the town's heart, and why. A square with three folk crossing it is a town; a square with fifteen
 * stood in it at noon on a Tuesday is a waiting room. Counted for the tests ({@link #count}): the grown folk awake within
 * {@link Square#NEAR} blocks of the heart, how many of them stand about there (Square.standingAbout: legs still, no job,
 * no work in hand), each put down to the one thing that has it there, whether anything is on, and how long the longest
 * has stood about there unbroken with nothing on.
 */
public final class SquareCensus {

    private SquareCensus() {}

    /** Since when each folk has stood about in the square without a break (game time). */
    private static final Map<UUID, Long> IN_SINCE = new ConcurrentHashMap<>();

    /** One count: grown folk awake, how many in the square, how many standing about there, why, what is on, the longest. */
    public record Count(int folk, int near, int idle, boolean event, String eventWhy, long longest, String longestWho,
                        Map<String, Integer> why, List<String> lines) {
        /** The share of grown folk standing about the square. */
        public double share() { return folk == 0 ? 0.0 : idle / (double) folk; }

        public String line() {
            return near + "/" + folk + " in the square, " + idle + " standing about (" + Math.round(100.0 * share()) + "%)"
                + (event ? ", ON: " + eventWhy : ", nothing on") + "; longest stood there " + longest / 20 + "s"
                + (longestWho.isEmpty() ? "" : " (" + longestWho + ")") + " | why " + why;
        }
    }

    /** Why this folk is about the heart, in a few words. */
    public static String why(VillageFolkEntity f) {
        if (Assemblies.attending(f)) return "gathering";
        String busy = Busywork.doing(f);
        if (!busy.isEmpty()) return "pastime " + busy;
        if (f.peekJob() != null) return "job " + f.peekJob().type();
        if (FolkAction.now(f).work()) return "working " + f.stationTask();
        if (!f.getNavigation().isDone()) return "walking";
        String off = f.offWorkWhy();
        String brain = f.brainNoteForBooks();
        if (brain.length() > 40) brain = brain.substring(0, 40);
        return (off.isEmpty() ? "at work" : off) + (brain.isEmpty() ? "" : ": " + brain);
    }

    /** The town counted now (each folk's time in the square brought up to date). */
    public static Count count(ServerLevel level, UUID village) {
        Villages.Village v = Villages.get(village);
        long now = level.getGameTime();
        int folk = 0, near = 0, idle = 0;
        long longest = 0;
        String who = "";
        Map<String, Integer> why = new TreeMap<>();
        List<String> lines = new ArrayList<>();
        BlockPos heart = v == null ? null : v.centre();
        String on = heart == null ? null : Square.eventWhy(level, village);
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || f.level() != level || !f.isAlive() || f.isBaby() || f.isShowcase()) continue;
            if (f.isSleeping()) { IN_SINCE.remove(f.getUUID()); continue; }
            folk++;
            if (heart == null || !Square.within(f.blockPosition(), heart, Square.NEAR)) { IN_SINCE.remove(f.getUUID()); continue; }
            near++;
            String w = why(f);
            why.merge(w.length() > 60 ? w.substring(0, 60) : w, 1, Integer::sum);
            String d = "{" + w + "} " + f.debugLine();
            lines.add(d.length() > 300 ? d.substring(0, 300) : d);
            if (!Square.standingAbout(f) || on != null || Square.worksHere(f)) { IN_SINCE.remove(f.getUUID()); continue; }
            idle++;
            long since = IN_SINCE.computeIfAbsent(f.getUUID(), k -> now);
            if (now - since > longest) { longest = now - since; who = f.clientName() + " " + w; }
        }
        return new Count(folk, near, idle, on != null, on == null ? "" : on, longest, who, why, lines);
    }

    public static void resetForTests() {
        IN_SINCE.clear();
    }
}
