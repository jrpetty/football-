package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [fire86] A town's furnaces, one pair of hands to each.
 *
 * <p>Every smelter was posted to the first smeltery the town built and went to the furnace nearest it, so sixteen of them
 * stood round one while the two beside it were cold and the second smeltery had nobody in it at all: each found the furnace
 * full of another's sand, gave it a minute, took its own iron back and went for a walk. A town of a hundred and seventy-five,
 * with three hundred iron a week out of its mine, held five bars, and a hundred and thirty-nine raw iron in its smelters' packs.
 * <ul>
 * <li><b>Held</b>: a furnace is the hand's that is working it till it has done, and nobody else's meanwhile.</li>
 * <li><b>Shared out</b>: the smelters are posted over every smeltery the town has, evenly.</li>
 * <li><b>Another</b>: a hand turned away because all of them were taken is why the forge grows (VillageFolkEntity.growTheForge),
 *     past the row its smeltery was drawn with, along its walls.</li>
 * </ul>
 */
public final class Smelteries {

    private Smelteries() {}

    /** A furnace not tended for this long is anybody's again (its hand called away, or gone). */
    static final long LAPSE = 200L;
    /** A hand turned away counts for this long as the forge being too small. */
    static final long PRESSED = 2400L;
    /** The most furnaces one smeltery is grown to while hands are turned away. */
    static final int MOST = 9;

    private record Key(ResourceKey<Level> dim, long pos) {}
    private record Held(UUID by, long at) {}

    private static final Map<Key, Held> HELD = new ConcurrentHashMap<>();
    /** By furnace, when a hand last found it and all the others there taken. */
    private static final Map<Key, Long> TURNED = new ConcurrentHashMap<>();

    /** [open98] By town: {the day being counted, its seconds of work at the furnaces so far, the day the counting was begun in, then
     *  the days before it, the latest first}; {@link #NONE} for a day not counted whole. */
    private static final Map<UUID, long[]> WORKED = new ConcurrentHashMap<>();
    private static final long NONE = -1;
    /** [weekend99] How many days back count: a town's Saturday and Sunday off, and a day either side of them. */
    private static final int BACK = 4;
    /** Seconds a day at the furnaces that make one smelter's work of it: half its shift. */
    static final int HALF_A_SHIFT = 200;

    public static void resetForTests() {
        HELD.clear();
        TURNED.clear();
        WORKED.clear();
    }

    /** [open98] A smelter of this town's has had so many seconds more of work at a furnace (SmeltGoal), on this day of the world's clock. */
    public static void worked(@Nullable UUID village, long day, int seconds) {
        if (village == null) return;
        WORKED.compute(village, (k, c) -> {
            c = c == null ? begun(day) : to(c, day);
            c[1] += seconds;
            return c;
        });
    }

    private static long[] begun(long day) {
        long[] c = new long[3 + BACK];
        java.util.Arrays.fill(c, NONE);
        c[0] = c[2] = day;
        c[1] = 0;
        return c;
    }

    /** The count as it stands on this day: the day it was at, and any gone by since with nothing smelted, put behind it. */
    private static long[] to(long[] c, long day) {
        if (day <= c[0]) return c;
        long[] n = c.clone();
        for (long d = Math.max(c[0], day - BACK - 1); d < day; d++) {
            System.arraycopy(n, 3, n, 4, BACK - 1);
            n[3] = d == c[2] ? NONE : d == c[0] ? c[1] : 0;                    // the day it was begun in was only part of one
        }
        n[0] = day;
        n[1] = 0;
        return n;
    }

    /**
     * [open98] The most smelters a town has a use for: a hand for every half a shift's work there was at its furnaces on the best of
     * the last few days (or has been today), and two more. A trade's share goes by the town's size and by the price of what it makes,
     * and with iron dear for want of ore a town of two hundred and forty had twenty-nine smelters, five of them with anything to
     * smelt. No limit till a whole day has been counted. [weekend99] It went by the day before alone, and a town that keeps its
     * weekend has cold furnaces of a Sunday: it would have let all its smelters but two go to other trades by Monday morning.
     */
    static int room(@Nullable UUID village, long day) {
        if (village == null) return Integer.MAX_VALUE;
        long[] c = to(WORKED.computeIfAbsent(village, k -> begun(day)), day);
        long most = NONE;
        for (int i = 3; i < c.length; i++) most = Math.max(most, c[i]);
        if (most == NONE) return Integer.MAX_VALUE;
        most = Math.max(most, c[1]);
        // [glass456] and the town's empty windows on top, a day's firing of sand a hand: a city with eighteen hundred to glaze had three smelters,
        // for it had no more ore than for three.
        return (int) ((most + HALF_A_SHIFT - 1) / HALF_A_SHIFT) + 2 + Math.min(4, Restore.emptyWindows(village) * 6 / 16 / A_DAYS_SAND);
    }

    /** [glass456] The sand one hand has fired in a day. */
    private static final int A_DAYS_SAND = 48;

    /** Tests: the room for smelters on this day. */
    public static int roomForTests(UUID village, long day) { return room(village, day); }

    /**
     * [second459] Is another smeltery wanted? One holds {@link #MOST} furnaces and no more, and {@link #room} lets a town have only the smelters it
     * has smelting for: with more of them than that to each it has, eleven stood in a queue at one while the ore lay in their packs.
     */
    static boolean anotherWanted(UUID village) {
        int has = 0;
        for (Ledger.Building b : Ledger.buildings(village)) if (b.structure().equals("smeltery")) has++;       // (those its smelters are posted to)
        if (has < 1 || has >= 4) return false;
        int hands = 0;
        for (AssistantEntity a : Villages.folkOf(village)) if (a.stationTask() == StationTask.SMELT && !a.isBaby()) hands++;
        return hands > has * MOST;
    }

    public static boolean anotherWantedForTests(UUID village) { return anotherWanted(village); }

    /** This hand is at this furnace. */
    public static void hold(AssistantEntity a, BlockPos furnace) {
        if (HELD.size() > 4096) HELD.clear();
        HELD.put(new Key(a.level().dimension(), furnace.asLong()), new Held(a.getUUID(), a.level().getGameTime()));
    }

    /** It has done with it. */
    public static void letGo(AssistantEntity a, BlockPos furnace) {
        HELD.computeIfPresent(new Key(a.level().dimension(), furnace.asLong()), (k, h) -> h.by().equals(a.getUUID()) ? null : h);
    }

    /** Is somebody else at this furnace just now? */
    public static boolean anothers(AssistantEntity a, BlockPos furnace) {
        Held h = HELD.get(new Key(a.level().dimension(), furnace.asLong()));
        if (h == null || h.by().equals(a.getUUID())) return false;
        long since = a.level().getGameTime() - h.at();
        return since >= 0 && since < LAPSE;
    }

    /** All of these were taken, and a hand with work for them turned away. */
    public static void turnedAway(Level level, List<BlockPos> furnaces) {
        if (TURNED.size() > 4096) TURNED.clear();
        for (BlockPos p : furnaces) TURNED.put(new Key(level.dimension(), p.asLong()), level.getGameTime());
    }

    /** Has a hand been turned away from any of these lately? */
    public static boolean pressed(Level level, List<BlockPos> furnaces) {
        long now = level.getGameTime();
        for (BlockPos p : furnaces) {
            Long at = TURNED.get(new Key(level.dimension(), p.asLong()));
            if (at != null && now >= at && now - at < PRESSED) return true;
        }
        return false;
    }

    /**
     * The smeltery this smelter is posted to: its own, unless another of the town's has two hands fewer (then that one);
     * for one with none yet, the one with the fewest hands. Null: the town has none.
     */
    @Nullable
    static BlockPos postFor(VillageFolkEntity f) {
        UUID village = f.ownerId();
        if (village == null) return null;
        List<BlockPos> all = new ArrayList<>();
        for (Ledger.Building b : Ledger.buildings(village)) if (b.structure().equals("smeltery")) all.add(b.anchor());
        if (all.size() < 2) return Villages.builtAt(village, "smeltery");
        int[] hands = new int[all.size()];
        int mine = -1;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (a.stationTask() != StationTask.SMELT || a.isBaby() || a.workZone() == null) continue;
            BlockPos c = a.workZone().center();
            for (int i = 0; i < all.size(); i++) {
                if (c.distSqr(all.get(i)) > 4) continue;
                hands[i]++;
                if (a == f) mine = i;
                break;
            }
        }
        int least = 0;
        for (int i = 1; i < all.size(); i++) if (hands[i] < hands[least]) least = i;
        return all.get(mine >= 0 && hands[mine] - hands[least] < 2 ? mine : least);
    }

    /**
     * Room for another furnace in the smeltery these stand in: on its floor inside its walls, against one of them if it can be,
     * clear of its door and of what its drawing keeps for something, and not where it would cut any of the floor off. Null: none.
     */
    @Nullable
    static BlockPos spotFor(ServerLevel level, UUID village, List<BlockPos> bank) {
        if (bank.isEmpty()) return null;
        for (Ledger.Building b : Ledger.buildings(village)) {
            if (!b.structure().equals("smeltery")) continue;
            int[] w = CraftScale.footprint(b);
            List<BlockPos> inside = new ArrayList<>();
            for (BlockPos p : bank) {
                if (p.getX() >= w[0] && p.getX() <= w[2] && p.getZ() >= w[1] && p.getZ() <= w[3] && Math.abs(p.getY() - b.anchor().getY()) <= 2) inside.add(p);
            }
            if (inside.isEmpty()) continue;
            BlockPos spot = CraftScale.freeSpot(level, b, inside);
            return spot != null && !cutsOff(level, w, spot) ? spot : null;
        }
        return null;
    }

    /** [hot] The spots the drawings of the town's smelteries keep for something: what stands there is not the smelters' to change. */
    static Set<Long> drawn(UUID village) {
        Set<Long> out = new HashSet<>();
        for (Ledger.Building b : Ledger.buildings(village)) {
            if (!b.structure().equals("smeltery")) continue;
            for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p
                    : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan(b.structure(), b.anchor(), b.facing(), 13)) out.add(p.pos().asLong());
        }
        return out;
    }

    /** Would something standing here part the floor of this footprint in two? */
    private static boolean cutsOff(ServerLevel level, int[] w, BlockPos spot) {
        BlockPos from = null;
        int open = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos n = spot.relative(d);
            if (walkable(level, w, n)) { open++; if (from == null) from = n; }
        }
        if (from == null) return true;                                   // nobody could get to it
        if (open == 1) return false;                                     // a corner, or the end of the floor
        Set<Long> seen = new HashSet<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>();
        next.add(from);
        seen.add(from.asLong());
        while (!next.isEmpty() && seen.size() < 400) {
            BlockPos p = next.poll();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = p.relative(d);
                if (!n.equals(spot) && walkable(level, w, n) && seen.add(n.asLong())) next.add(n);
            }
        }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos n = spot.relative(d);
            if (walkable(level, w, n) && !seen.contains(n.asLong())) return true;
        }
        return false;
    }

    private static boolean walkable(ServerLevel level, int[] w, BlockPos p) {
        return p.getX() >= w[0] && p.getX() <= w[2] && p.getZ() >= w[1] && p.getZ() <= w[3]
            && level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty();
    }
}
