package com.jrpetty.mcassistant.entity.siege;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.SiegeTown;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.WarDamage;
import com.jrpetty.mcassistant.entity.Wars;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [siege] After the war, the wall is rebuilt where everybody can see it. A town at peace with everybody, a minute after
 * the last shot fell on it, calls a hand to the town's works at its wall (TownJobs: by day, walking there by the road,
 * never a jump), and the hand sets the war's damage back block by block (WarDamage: a breach's courses, a cracked stone's
 * whole one, the mine's fall, the rubble cleared off the ground before it), the lowest course first and along it, each
 * paid for out of the stores; short of stone, the work waits and the town hears what for. A block every second and a half
 * while the hand is at it. When the last is set, the wall's stretches are whole again (WallSections).
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class WallMasons {

    private WallMasons() {}

    /** The town's works these are (TownJobs' key), and what the hand is called to. */
    static final String WORKS = "wall mending";
    /** The rebuilding waits this long after the last shot at the town's wall; then a block in so many ticks at the wall. */
    static final long QUIET = 1200, EVERY = 30;

    /** The block each town's mason is on now, and when it last set one. */
    static final Map<UUID, BlockPos> AT = new ConcurrentHashMap<>();
    static final Map<UUID, Long> LAST_SET = new ConcurrentHashMap<>();
    /** What the work waits for, told once a day. */
    static final Map<UUID, Long> TOLD_SHORT = new ConcurrentHashMap<>();
    /** Tests: how many each town's mason has set. */
    static final Map<UUID, Integer> SET = new ConcurrentHashMap<>();
    public static volatile Long quietForTests;
    /** What each town's rebuilding is at, or waits for (tests, and a curious operator's log). */
    static final Map<UUID, String> STATUS = new ConcurrentHashMap<>();

    public static String status(UUID town) {
        return STATUS.getOrDefault(town, "");
    }

    static void resetForTests() {
        AT.clear();
        LAST_SET.clear();
        TOLD_SHORT.clear();
        SET.clear();
        STATUS.clear();
        quietForTests = null;
    }

    static long quiet() {
        Long t = quietForTests;
        return t != null ? t : QUIET;
    }

    /** Tests and the screens: the hand at the town's wall now, or null. */
    @Nullable
    public static VillageFolkEntity mason(ServerLevel level, UUID town) {
        return SiegeTown.handAt(level, town, WORKS);
    }

    /** Tests: blocks the town's mason has set. */
    public static int set(UUID town) {
        return SET.getOrDefault(town, 0);
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post e) {
        if (!(e.getLevel() instanceof ServerLevel level) || level.getGameTime() % 10 != 3) return;
        com.jrpetty.mcassistant.Guard.run("wall masons", () -> {
            for (UUID town : WarDamage.towns()) work(level, town);
        });
    }

    /** The town's mason a step at the wall (or sent for). */
    static void work(ServerLevel level, UUID town) {
        BlockPos heart = SiegeTown.heart(town);
        if (heart == null || !com.jrpetty.mcassistant.entity.Arrived.at(level, heart) || SiegeTown.dimOf(town) != level.dimension()) return;
        if (!Wars.enemies(town).isEmpty() || com.jrpetty.mcassistant.entity.SiegeWorks.besieged(town)) {
            STATUS.put(town, "at war: the wall waits for the peace");
            return;
        }
        long now = level.getGameTime();
        Long hit = WallSections.LAST_HIT.get(town);
        if (hit != null && now - hit < quiet()) {
            STATUS.put(town, "waiting for the shots to stop");
            return;
        }
        BlockPos at = AT.get(town);
        if (at == null || !WarDamage.pending(town, at)) {
            at = WarDamage.next(level, town, at);
            if (at == null) {
                AT.remove(town);
                if (WarDamage.waiting(town) == 0) WallSections.mended(level, town);
                return;
            }
            AT.put(town, at);
        }
        if (!SiegeTown.atWork(level, town, WORKS, at, "rebuilding the wall")) {
            VillageFolkEntity h = mason(level, town);
            STATUS.put(town, h == null ? "waiting for a hand (" + at.toShortString() + ")" : h.getName().getString() + " on the way to " + at.toShortString());
            return;
        }
        STATUS.put(town, "at the wall: " + at.toShortString());
        Long last = LAST_SET.get(town);
        if (last != null && now - last < EVERY) return;
        String short_ = WarDamage.mendAt(level, town, at);
        if (short_ != null) {
            STATUS.put(town, "waits for " + short_ + " (" + at.toShortString() + ")");
            long day = level.getDayTime() / 24000L;
            Long told = TOLD_SHORT.get(town);
            if (told == null || told != day) {
                TOLD_SHORT.put(town, day);
                SiegeTown.tell(level, town, "the mason at the wall waits for " + short_ + " to rebuild it");
            }
            return;
        }
        LAST_SET.put(town, now);
        SET.merge(town, 1, Integer::sum);
        AT.remove(town);
        if (WarDamage.waiting(town) == 0) {
            WallSections.mended(level, town);
            SiegeTown.tell(level, town, "the wall is whole again: the mason set the last stone of the war's damage");
        }
    }
}
