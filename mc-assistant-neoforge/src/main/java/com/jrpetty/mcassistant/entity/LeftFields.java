package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [left454] The fields a town's farmers have left: sown ground whose farmer has gone to other ground or another trade.
 *
 * <p>A new town's first farmers were sown by their second day; by its fourth, ten of the fifteen first fields had nobody,
 * their farmers made hunters and haulers and woodcutters, or given other ground, and every new farmer had started again on
 * bare grass. Three hundred and twenty-three ripe crops stood in them, and the stores held two meals for thirty. Kept on the
 * town's books now (the ledger's note "fields.left"): the next farmer to want ground takes one over, sown as it stands, and
 * till then an idle farmer of a hungry town brings in what is ripe on them and sows it back ({@link SeedRun}).
 */
public final class LeftFields {
    private LeftFields() {}

    private static final String NOTE = "fields.left";
    /** Crops that make a field worth keeping on the books, and worth taking over sooner than bare ground. */
    static final int WORTH = 4, TAKE = 8;
    /** Standing crops a farmer of a hungry town is not taken off for another trade. */
    static final int KEEPS = 12;
    /** Ripe ones on its own field that keep a farmer of a hungry town from the town's other work. */
    static final int REAP_FIRST = 4;
    static final int MOST = 24;
    static final long DAYS = 12;

    record Left(BlockPos at, int radius, long day) {}

    /** What stands on a field: every crop, and the ripe ones. */
    record Standing(int crops, List<BlockPos> ripe) {}

    private static final Map<UUID, long[]> RIPE_AT = new ConcurrentHashMap<>();

    public static void resetForTests() { RIPE_AT.clear(); }

    /** A farmer's ground given up for other ground, or for none: on the books, if there is a crop on it. */
    static void left(VillageFolkEntity f, WorkZone was) {
        UUID id = f.ownerId();
        if (id == null || was.sizeX() > 40 || !(f.level() instanceof ServerLevel level)) return;
        BlockPos c = was.center();
        if (!Land.areaLoaded(level, c, 16)) return;
        Standing s = standing(level, was);
        if (s.crops() < WORTH) return;
        List<Left> all = read(id);
        all.removeIf(l -> flat(l.at(), c) <= 9.0);
        all.add(new Left(c, Math.max(2, (was.sizeX() - 1) / 2), level.getDayTime() / 24000L));
        while (all.size() > MOST) all.remove(0);
        write(id, all);
        com.mojang.logging.LogUtils.getLogger().info("[MCA-FARM] {}: {} left the field at {} ({} crops, {} ripe), {} now", Villages.name(id), f.displayNameCap(),
            c.toShortString(), s.crops(), s.ripe().size(), f.stationTask().label);
    }

    /** The fields with nobody on them, as the town has them. */
    static List<Left> free(ServerLevel level, UUID id) {
        List<Left> all = read(id);
        if (all.isEmpty()) return all;
        long day = level.getDayTime() / 24000L;
        boolean gone = all.removeIf(l -> day - l.day() > DAYS
            || Land.areaLoaded(level, l.at(), 16) && standing(level, zone(l)).crops() == 0);
        if (gone) write(id, all);
        for (AssistantEntity a : Villages.folkOf(id)) {
            if (a.stationTask() != AssistantEntity.StationTask.FARM || a.workZone() == null) continue;
            WorkZone z = a.workZone();
            all.removeIf(l -> z.overlaps(zone(l)));
        }
        return all;
    }

    static WorkZone zone(Left l) { return WorkZone.around(l.at(), l.radius(), WorkZone.DEFAULT_DEPTH); }

    static Standing standing(ServerLevel level, WorkZone z) {
        int crops = 0;
        List<BlockPos> ripe = new ArrayList<>();
        int y = z.center().getY();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = z.min().getX(); x <= z.max().getX(); x++) {
            for (int zz = z.min().getZ(); zz <= z.max().getZ(); zz++) {
                // By the top of the ground, not by the height the zone was staked at: a field climbs and falls with its hill.
                int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, zz);
                if (Math.abs(top - y) > 12) continue;
                for (int dy = 1; dy >= -1; dy--) {
                    BlockState st = level.getBlockState(p.set(x, top + dy, zz));
                    if (!(st.getBlock() instanceof CropBlock crop)) continue;
                    crops++;
                    if (crop.isMaxAge(st)) ripe.add(p.immutable());
                    break;
                }
            }
        }
        return new Standing(crops, ripe);
    }

    /**
     * Ground for a farmer that somebody has sown already: the nearest of the left fields to the square with a fair crop on it, that is
     * nobody's and in nobody's way. Null if there is none.
     */
    @Nullable
    static BlockPos forNext(ServerLevel level, UUID id, BlockPos heart, @Nullable WorkZone not, java.util.function.Predicate<BlockPos> may) {
        BlockPos best = null;
        double near = Double.MAX_VALUE;
        for (Left l : free(level, id)) {
            if (!Land.areaLoaded(level, l.at(), 16) || not != null && not.overlaps(zone(l))) continue;
            double d = flat(l.at(), heart);
            if (d >= near || !may.test(l.at()) || standing(level, zone(l)).crops() < TAKE) continue;
            near = d;
            best = l.at();
        }
        return best;
    }

    /** Ripe crops on the left fields nobody has taken on, nearest field to here first; empty if there are none. */
    static List<BlockPos> ripe(ServerLevel level, UUID id, BlockPos from, double within) {
        List<BlockPos> best = List.of();
        double near = within * within;
        for (Left l : free(level, id)) {
            double d = flat(l.at(), from);
            if (d >= near || !Land.areaLoaded(level, l.at(), 16)) continue;
            List<BlockPos> r = standing(level, zone(l)).ripe();
            if (r.isEmpty()) continue;
            near = d;
            best = r;
        }
        return best;
    }

    /** Has this farmer ripe crops on its own field (looked at twice a minute)? */
    static boolean ripeWaiting(VillageFolkEntity f) {
        WorkZone z = f.workZone();
        if (z == null || !(f.level() instanceof ServerLevel level)) return false;
        long now = level.getGameTime();
        long[] last = RIPE_AT.get(f.getUUID());
        if (last == null || now - last[0] > 600L || now < last[0]) {
            int n = Land.areaLoaded(level, z.center(), 8) ? standing(level, z).ripe().size() : 0;
            RIPE_AT.put(f.getUUID(), last = new long[]{ now, n });
        }
        return last[1] >= REAP_FIRST;
    }

    private static double flat(BlockPos a, BlockPos b) {
        double dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }

    private static List<Left> read(UUID id) {
        List<Left> out = new ArrayList<>();
        String s = Ledger.note(id, NOTE);
        if (s == null || s.isEmpty()) return out;
        for (String one : s.split(";")) {
            String[] p = one.split(",");
            if (p.length < 5) continue;
            try {
                out.add(new Left(new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])), Integer.parseInt(p[3]), Long.parseLong(p[4])));
            } catch (NumberFormatException ignored) {
                // a line nobody can read: let go
            }
        }
        return out;
    }

    private static void write(UUID id, List<Left> all) {
        StringBuilder sb = new StringBuilder();
        for (Left l : all) {
            if (sb.length() > 0) sb.append(';');
            sb.append(l.at().getX()).append(',').append(l.at().getY()).append(',').append(l.at().getZ()).append(',').append(l.radius()).append(',').append(l.day());
        }
        Ledger.note(id, NOTE, sb.toString());
    }

    /** Tests: the fields on the town's books with nobody on them. */
    public static List<BlockPos> freeForTests(ServerLevel level, UUID id) { return free(level, id).stream().map(Left::at).toList(); }
    public static int ripeForTests(ServerLevel level, UUID id, BlockPos from) { return ripe(level, id, from, 200).size(); }
}
