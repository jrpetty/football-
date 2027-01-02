package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * [mayor] The beats of a small civic scene, a couple of seconds apart (an oath at the board, a debate's questions and
 * answers): each a thing to do at a game tick. Run from the server's tick, so a scene plays out at the pace a watcher can
 * follow; the tests run them all at once.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class CivicCues {

    private CivicCues() {}

    private record Cue(long at, Runnable run) {}

    private static final List<Cue> CUES = new CopyOnWriteArrayList<>();
    /** Tests: run each cue the moment it is set. */
    public static volatile boolean nowForTests;

    public static void resetForTests() {
        CUES.clear();
    }

    /** Do this so many ticks from now. */
    public static void after(ServerLevel level, int ticks, Runnable run) {
        if (nowForTests || ticks <= 0) {
            com.jrpetty.mcassistant.Guard.run("a civic cue", run);
            return;
        }
        CUES.add(new Cue(level.getServer().getTickCount() + ticks, run));
    }

    /** Tests: everything waiting, done now. */
    public static void drainForTests() {
        List<Cue> all = new ArrayList<>(CUES);
        CUES.clear();
        all.sort((a, b) -> Long.compare(a.at(), b.at()));
        for (Cue c : all) com.jrpetty.mcassistant.Guard.run("a civic cue", c.run());
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        if (CUES.isEmpty()) return;
        long now = e.getServer().getTickCount();
        for (Cue c : CUES) {
            if (c.at() > now) continue;
            CUES.remove(c);
            com.jrpetty.mcassistant.Guard.run("a civic cue", c.run());
        }
    }

    /** A player's own words, in gold, to the players near enough to hear. */
    public static void playerSays(ServerLevel level, BlockPos at, String name, String text) {
        Component line = Component.literal("<" + name + "> " + text).withStyle(ChatFormatting.GOLD);
        for (Player p : level.players()) if (p.blockPosition().closerThan(at, 48)) p.sendSystemMessage(line);
    }

    /** A folk's words aloud (over its head), and in chat to those near enough, so a scene can be followed. */
    public static void folkSays(VillageFolkEntity f, String text) {
        FolkTalk.speak(f, text);
        if (!(f.level() instanceof ServerLevel level)) return;
        Component line = Component.literal("<" + f.displayNameCap() + "> " + text).withStyle(ChatFormatting.YELLOW);
        for (Player p : level.players()) if (p.blockPosition().closerThan(f.blockPosition(), 32)) p.sendSystemMessage(line);
    }
}
