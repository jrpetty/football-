package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.AssistantConfig;
import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [idle417] Folk stopped dead at the edge of the land the game keeps going. A town's own ground is kept awake whoever is about, and past it the
 * world stands still: a woodcutter after an odd tree a step too far stopped mid-stride and stood there, some of them for the rest of the
 * day, until a player happened by. Each few seconds a town that is awake looks for any of its own caught out so, and the ground round them is
 * woken for half a minute: long enough to be on their way again, and again if they are out there still.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class Stranded {

    private Stranded() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** Between looks, how long the ground is kept awake each time (ticks), and the most woken at a look for one town. */
    static final int EVERY = 100, AWAKE = 600, MOST = 8;

    private static final TicketType<ChunkPos> WAKE = TicketType.create(McAssistantMod.MODID + ":stranded",
        Comparator.comparingLong(ChunkPos::toLong), AWAKE);

    /** When each was last woken (the log: once a while for each). */
    private static final Map<UUID, Long> WOKEN = new ConcurrentHashMap<>();
    private static int wokenInAll;

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % EVERY != 41) return;
        for (ServerLevel level : event.getServer().getAllLevels()) look(level);
    }

    /** Is this folk stood where nothing ticks? (Its chunk is loaded, or it would not be in the world at all.) */
    static boolean caughtOut(ServerLevel level, VillageFolkEntity f) {
        return f.isAlive() && f.level() == level && !level.isPositionEntityTicking(f.blockPosition());
    }

    static void look(ServerLevel level) {
        if (!AssistantConfig.chunkLoading()) return;
        long now = level.getGameTime();
        for (Villages.Village v : Villages.every()) {
            if (!v.dim().equals(level.dimension()) || !level.isPositionEntityTicking(v.centre())) continue;   // a town asleep: all of it
            int n = 0;
            for (AssistantEntity a : Villages.folkOf(v.id())) {
                if (!(a instanceof VillageFolkEntity f) || !caughtOut(level, f)) continue;
                BlockPos at = f.blockPosition();
                ChunkPos c = new ChunkPos(at);
                level.getChunkSource().addRegionTicket(WAKE, c, 3, c);       // it and the ground round it, a chunk each way
                wokenInAll++;
                Long last = WOKEN.put(f.getUUID(), now);
                if (last == null || now - last > 6000L || now < last) {
                    LOG.info("[MCA-STRANDED] {}: {} stopped at {}, {} blocks out, where the world was standing still: woken", Villages.name(v.id()),
                        f.displayNameCap(), at.toShortString(), Math.round(Math.sqrt(at.distSqr(v.centre()))));
                }
                if (++n >= MOST) break;
            }
        }
        if (WOKEN.size() > 512) WOKEN.values().removeIf(t -> now - t > 24000L);
    }

    /** Tests: how many have been woken since the server started. */
    public static int wokenForTests() {
        return wokenInAll;
    }
}
