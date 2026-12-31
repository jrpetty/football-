package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [pews430] Where each of a Sunday's congregation stands: a place of its own, in rows before whoever takes the service, or in the pews
 * with the last to come out in front of the chapel's door. A household stands together.
 *
 * <p>Each worked its place out of its own number before: one of thirty in the pews, whoever was in it already, or a point on a ring four
 * blocks across round the well. A town of three hundred was a hundred folk on two dozen blocks of paving.
 */
public final class Congregation {

    private Congregation() {}

    /** A Sunday's places, the front ones first, whose each is, and where the first of each house stands. */
    private record Places(long day, @Nullable BlockPos chapel, List<BlockPos> at, Map<UUID, Integer> whose, Map<BlockPos, Integer> house) {}

    private static final Map<UUID, Places> PLACES = new ConcurrentHashMap<>();

    static void resetForTests() { PLACES.clear(); }

    /** How far out the rows go in the open, and how far apart a row's places and the rows are. */
    private static final double FIRST = 3.0, LAST = 24.0, ROW = 1.7, BODY = 1.5;

    /**
     * This folk's place at today's service: in the chapel ({@code chapel} its middle, {@code away} the way from its door to the altar), or with
     * none, before {@code front} in the open, on its {@code away} side. The front itself if there is not a place to be had.
     */
    static BlockPos place(ServerLevel level, UUID village, long day, VillageFolkEntity f, @Nullable BlockPos chapel, BlockPos front, Direction away) {
        Places p = PLACES.get(village);
        if (p == null || p.day != day || !java.util.Objects.equals(p.chapel, chapel) || p.at.isEmpty()) {
            p = new Places(day, chapel, chapel != null ? pews(level, chapel, away) : rows(level, front, away, Villages.headcount(village)), new HashMap<>(), new HashMap<>());
            PLACES.put(village, p);
        }
        Integer had = p.whose.get(f.getUUID());
        if (had == null) {
            had = choose(p, f);
            if (had < 0) return p.at.isEmpty() ? front : p.at.get(p.at.size() - 1 - Math.floorMod(f.getUUID().hashCode(), Math.max(1, p.at.size() / 4)));
            p.whose.put(f.getUUID(), had);
        }
        return p.at.get(had);
    }

    /** The free place nearest its own household if one of them is here; else the first from the front. -1 when they are all taken. */
    private static int choose(Places p, VillageFolkEntity f) {
        Set<Integer> taken = new HashSet<>(p.whose.values());
        BlockPos home = Homes.homeOf(f);
        Integer first = home == null ? null : p.house.get(home);
        BlockPos by = first == null ? null : p.at.get(first);
        int best = -1;
        double cost = Double.MAX_VALUE;
        for (int i = 0; i < p.at.size(); i++) {
            if (taken.contains(i)) continue;
            if (by == null) {
                if (home != null) p.house.put(home, i);
                return i;
            }
            double d = p.at.get(i).distSqr(by);
            if (d < cost) { cost = d; best = i; }
        }
        return best;
    }

    /** Bowed rows out from the front, the middle of each first, wherever there is floor to stand on; enough of them for the town. */
    private static List<BlockPos> rows(ServerLevel level, BlockPos front, Direction out, int folk) {
        List<BlockPos> at = new ArrayList<>();
        Set<Long> used = new HashSet<>();
        used.add(front.asLong());
        Direction right = out.getClockWise();
        for (double rad = FIRST; rad <= LAST && at.size() < folk; rad += ROW) {
            double span = Math.toRadians(62);
            int n = Math.max(3, (int) (2 * rad * Math.sin(span) / BODY) + 1);
            for (int i = 0; i < n; i++) {
                int k = n / 2 + (i % 2 == 0 ? i / 2 : -(i + 1) / 2);
                if (k < 0 || k >= n) continue;
                double ang = -span + 2 * span * k / (n - 1);
                add(level, at, used, BlockPos.containing(front.getX() + 0.5 + out.getStepX() * rad * Math.cos(ang) + right.getStepX() * rad * Math.sin(ang), front.getY(),
                    front.getZ() + 0.5 + out.getStepZ() * rad * Math.cos(ang) + right.getStepZ() * rad * Math.sin(ang)));
            }
        }
        return at;
    }

    /** The nave, five across and six deep; then the ground before the door. */
    private static List<BlockPos> pews(ServerLevel level, BlockPos chapel, Direction altar) {
        List<BlockPos> at = new ArrayList<>();
        Set<Long> used = new HashSet<>();
        Direction right = altar.getClockWise();
        for (int row = 2; row >= -3; row--) for (int k = 0; k < 5; k++) {
            int across = k % 2 == 0 ? k / 2 : -(k + 1) / 2;
            BlockPos p = chapel.relative(altar, row).relative(right, across);
            if (used.add(p.asLong())) at.add(p);                           // (a pew is no floor to stand on, and is sat in all the same)
        }
        for (int row = 0; row < 7; row++) for (int k = 0; k < 7; k++) {
            int across = k % 2 == 0 ? k / 2 : -(k + 1) / 2;
            add(level, at, used, chapel.relative(altar, -11 - row * 2).relative(right, across * 2));
        }
        return at;
    }

    private static void add(ServerLevel level, List<BlockPos> at, Set<Long> used, BlockPos col) {
        BlockPos stand = Assemblies.standable(level, col, col.getY());
        if (stand != null && used.add(stand.asLong())) at.add(stand);
    }

    /** Tests: the places of today's service in this town that are taken, by whom. */
    public static Map<UUID, BlockPos> takenForTests(UUID village) {
        Map<UUID, BlockPos> out = new HashMap<>();
        Places p = PLACES.get(village);
        if (p != null) p.whose.forEach((who, i) -> out.put(who, p.at.get(i)));
        return out;
    }
}
