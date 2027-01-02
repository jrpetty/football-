package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.VillageMath;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [rubble440] The waste rock of the mine. A miner takes home the stone it cuts: a town builds with it. A city that had built for
 * eight weeks held eighty-five thousand cobbled deepslate and forty-six thousand cobblestone, and its miners still walked home
 * three hundred blocks with their packs full of more. Of a rock the stores hold more of than the town would lay in weeks (four
 * thousand, or twice what it wants put by), a miner keeps what it needs in hand (water and lava to stop, a floor to mend) and
 * leaves the rest in the workings, and its pack is for the ore.
 */
public final class Rubble {

    private Rubble() {}

    /** The rocks a mine is cut in. */
    private static final List<Item> ROCK = List.of(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.TUFF);
    /** Rock a miner keeps in its pack, whatever the stores hold. */
    static final int IN_HAND = 32;
    /** Held over this many of a rock, and twice what the town wants of stone put by, there is no more call for it. */
    static final int PLENTY = 4096;

    private record Over(long at, Set<Item> kinds) {}

    private static final Map<UUID, Over> OVER = new ConcurrentHashMap<>();
    /** Pieces left in the workings since the world was opened, for the tests and the mine's report. */
    private static final Map<UUID, Long> LEFT = new ConcurrentHashMap<>();

    /** Does this miner leave these pieces where it cut them? */
    public static boolean leaves(AssistantEntity a, ItemStack s) {
        if (!ROCK.contains(s.getItem()) || !(a instanceof VillageFolkEntity f) || !(f.level() instanceof ServerLevel level)) return false;
        UUID village = f.ownerId();
        if (f.stationTask() != AssistantEntity.StationTask.MINE) return false;
        if (village == null || !over(level, village).contains(s.getItem())) return false;
        if (f.countCarried(k -> ROCK.contains(k.getItem())) < IN_HAND) return false;
        LEFT.merge(village, (long) s.getCount(), Long::sum);
        return true;
    }

    /** The rocks the town has no more call for; looked at once a minute. */
    static Set<Item> over(ServerLevel level, UUID village) {
        long now = level.getGameTime();
        Over o = OVER.get(village);
        if (o != null && now >= o.at() && now - o.at() < 1200L) return o.kinds();
        int most = Math.max(PLENTY, 2 * VillageMath.stoneWanted(Math.max(1, Villages.headcount(village))));
        Set<Item> kinds = new HashSet<>();
        for (Item i : ROCK) if (Market.stock(level, village, k -> k.is(i)) > most) kinds.add(i);
        OVER.put(village, new Over(now, kinds));
        return kinds;
    }

    /** How many pieces the town's miners have left in the workings since the world was opened. */
    public static long left(UUID village) { return LEFT.getOrDefault(village, 0L); }

    /** Tests: these rocks held to be over what the town has call for (for the next minute), or null to look afresh. */
    public static void overForTests(ServerLevel level, UUID village, @javax.annotation.Nullable Set<Item> kinds) {
        if (kinds == null) OVER.remove(village); else OVER.put(village, new Over(level.getGameTime(), Set.copyOf(kinds)));
        LEFT.remove(village);
    }
}
