package com.jrpetty.mcassistant;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.function.Supplier;

/**
 * [slow113] A tick that takes a long time says so in the log, with the one folk's turn and the one piece of the town's work that took
 * most of it: "Kingsbank: the makers' benches" is something that can be mended; "the server froze for a second" is not.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class SlowTicks {

    private SlowTicks() {}

    /** A tick this long is written down (a player feels it from about here). */
    private static final long LONG = 300_000_000L;
    /** No more than one a second of real time. */
    private static final long APART = 1_000_000_000L;

    private static long began, saidAt, cleared;
    private static long folkMost, folkAll, workMost, workAll;
    private static String folkWho = "", workWhat = "";

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onTickBegins(ServerTickEvent.Pre event) {
        began = System.nanoTime();
        cleared = clearing();
        com.jrpetty.mcassistant.entity.AssistantEntity.rollTurns();              // [lag442] who is alive: counted afresh once a tick
        folkMost = folkAll = workMost = workAll = 0L;
        folkWho = workWhat = "";
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTickEnds(ServerTickEvent.Post event) {
        long now = System.nanoTime(), took = now - began;
        if (began == 0L || took < LONG || now - saidAt < APART) return;
        saidAt = now;
        // (The program stands still while the game's memory is cleared, and whoever's turn it was looks to have taken all of it.)
        long memory = clearing() - cleared;
        LogUtils.getLogger().info("[MCA-SLOW] a tick of {} ms{}: folk {} ms, the longest {} ms ({}); the towns' work {} ms, the longest {} ms ({})",
            took / 1_000_000L, memory < 50L ? "" : " (" + memory + " ms of it the computer clearing its memory, whoever's turn it was)", folkAll / 1_000_000L, folkMost / 1_000_000L, folkWho, workAll / 1_000_000L, workMost / 1_000_000L, workWhat);
    }

    /** Milliseconds spent clearing memory since the server started. */
    private static long clearing() {
        long ms = 0L;
        for (java.lang.management.GarbageCollectorMXBean b : COLLECTORS) if (!b.getName().contains("Concurrent")) ms += Math.max(0L, b.getCollectionTime());
        return ms;
    }

    private static final java.util.List<java.lang.management.GarbageCollectorMXBean> COLLECTORS = java.lang.management.ManagementFactory.getGarbageCollectorMXBeans();

    /** A folk's turn, done: how long it took; who it was is only asked for the longest so far, and only of one long enough to matter. */
    public static void folk(long from, Supplier<String> who) {
        long took = System.nanoTime() - from;
        folkAll += took;
        if (took <= folkMost) return;
        folkMost = took;
        if (took <= 20_000_000L) return;
        // (It is asked for outside the guard round the folk's turn: a line for the log is never worth the server.)
        try {
            folkWho = who.get();
        } catch (RuntimeException e) {
            folkWho = "somebody (" + e + ")";
        }
    }

    /** The same for a piece of the towns' work (Guard.run). */
    static void work(long from, String what) {
        long took = System.nanoTime() - from;
        workAll += took;
        if (took <= workMost) return;
        workMost = took;
        workWhat = what;
    }
}
