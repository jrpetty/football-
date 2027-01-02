package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [cross438] A drift taken over a cave, to the rock on its far side.
 *
 * <p>A drift that met a cave turned off, met the same cave again, and was closed. In ground full of caves that was the end of the mine: a
 * city of three hundred had sixteen of its nineteen levels down as worked out, its five iron levels after a hundred and twenty blocks of
 * tunnel between them, every one stopped at a cave. Seventy-four miners sat on the two levels under the caves, and the stores held no iron.
 *
 * <p>Now the miner looks over at the far side. With rock there within {@link #SPAN} blocks, no water and no lava in the way or close under
 * it, it lays a floor of its own stone across, a block at a time as it goes, a low wall of the same where the drop is one that would hurt,
 * and a torch, and digs on. A cave wider than that turns the drift, as before. Drifts closed at a cave before this was known are looked at
 * again, once a day, and those that could go over are driven on.
 */
public final class CaveCrossing {

    private CaveCrossing() {}

    /** How wide a cave a drift goes over, how much rock there must be beyond it, and how far under the way lava is too close. */
    static final int SPAN = 16, BEYOND = 3, LAVA_UNDER = 8;
    /** A drop beside the way past this many blocks has a low wall by it. */
    static final int DROP = 3;

    private static final Map<UUID, Long> LOOKED = new ConcurrentHashMap<>();
    /** Where drifts have gone out over a cave since the last look at them (MineCaves.look). */
    private static final Map<UUID, List<BlockPos>> MET = new ConcurrentHashMap<>();

    public static void resetForTests() {
        LOOKED.clear();
        MET.clear();
    }

    /** Both blocks of a drift's cell open: nothing there to cut. */
    static boolean open(ServerLevel level, BlockPos cell) {
        return air(level, cell) && air(level, cell.above());
    }

    /** Beside a drift, open at head height and not by a miner's hand: a cave's edge. */
    static boolean bare(ServerLevel level, UUID village, BlockPos beside) {
        return air(level, beside.above()) && !MineWorks.isDug(village, beside.above());
    }

    private static boolean air(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty();
    }

    /** May a drift going this way go on over the open ground this cell is the first of (or in the middle of)? */
    static boolean over(ServerLevel level, BlockPos cell, Direction dir) {
        int rock = 0;
        for (int n = 0; n < SPAN + BEYOND; n++) {
            BlockPos c = cell.relative(dir, n);
            if (!Arrived.at(level, c)) return false;
            if (open(level, c)) {
                if (rock > 0 || n >= SPAN) return false;            // a skin of rock with another cave behind it: no ground to dig in
                if (!sound(level, c, dir)) return false;
            } else {
                if (wet(level, c) || wet(level, c.above())) return false;
                if (level.getBlockState(c).hasBlockEntity() || level.getBlockState(c.above()).hasBlockEntity()) return false;
                if (++rock >= BEYOND) return true;
            }
        }
        return false;
    }

    private static boolean wet(ServerLevel level, BlockPos p) {
        return !level.getFluidState(p).isEmpty();
    }

    /** No water or lava at this cell's floor, beside it or over it, and no lava close under it. */
    private static boolean sound(ServerLevel level, BlockPos c, Direction dir) {
        for (int h = 0; h < 2; h++) {
            for (Direction side : new Direction[]{ dir.getClockWise(), dir.getCounterClockWise(), Direction.UP }) if (wet(level, c.above(h).relative(side))) return false;
        }
        for (int down = 1; down <= LAVA_UNDER; down++) {
            BlockPos q = c.below(down);
            if (level.getFluidState(q).is(net.minecraft.tags.FluidTags.LAVA)) return false;
            if (down == 1 && wet(level, q)) return false;
            if (!level.getBlockState(q).getCollisionShape(level, q).isEmpty()) return true;
        }
        return true;
    }

    /**
     * The sides of a cell of the way over where a fall would hurt: a stone goes at each (WorksGoal.cut). Where the cave's floor is near
     * enough to step down to, the place is kept for the cave team.
     */
    public static List<BlockPos> sides(ServerLevel level, @Nullable UUID village, BlockPos cell, Direction dir) {
        List<BlockPos> out = new ArrayList<>(2);
        if (!open(level, cell)) return out;
        for (Direction side : new Direction[]{ dir.getClockWise(), dir.getCounterClockWise() }) {
            BlockPos q = cell.relative(side);
            if (!air(level, q)) continue;
            int drop = 0;
            while (drop <= DROP && level.getBlockState(q.below(drop + 1)).getCollisionShape(level, q.below(drop + 1)).isEmpty()) drop++;
            if (drop > DROP) out.add(q);
            else if (village != null && air(level, q.above()) && !MineWorks.isDug(village, q)) met(village, cell);
        }
        return out;
    }

    /** A torch stood on the way over, out of the miner's pack, where there is no wall to hang one on and it is dark. */
    static void light(ServerLevel level, AssistantEntity a, BlockPos cell) {
        if (!level.getBlockState(cell).isAir() || level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, cell) > MineWorks.FAINT) return;
        if (!Block.canSupportCenter(level, cell.below(), Direction.UP)) return;
        if (a.removeMatching(s -> s.is(net.minecraft.world.item.Items.TORCH), 1) != 1) return;
        level.setBlock(cell, Blocks.TORCH.defaultBlockState(), 3);
        a.placeSound(cell);
    }

    /** A drift has gone out over a cave here: word for the cave team (MineCaves.look). */
    static void met(UUID village, BlockPos cell) {
        List<BlockPos> l = MET.computeIfAbsent(village, x -> new ArrayList<>());
        synchronized (l) {
            if (l.size() >= 64) return;
            for (BlockPos p : l) if (p.distSqr(cell) < 12 * 12) return;
            l.add(cell.immutable());
        }
    }

    /** The places met since last asked, and forgotten. */
    static List<BlockPos> met(UUID village) {
        List<BlockPos> l = MET.get(village);
        if (l == null) return List.of();
        synchronized (l) {
            List<BlockPos> out = new ArrayList<>(l);
            l.clear();
            return out;
        }
    }

    /** Once a day (MineWorks.tick): the drifts closed at a cave they could go over, opened again, and their levels with them. */
    static int look(ServerLevel level, MineWorks.Works w) {
        long day = level.getDayTime() / 24000L;
        Long last = LOOKED.get(w.village);
        if (last != null && last == day) return 0;
        LOOKED.put(w.village, day);
        DeepGround.reopen(level, w, -1, false);
        List<MineWorks.Lvl> plan = MineWorks.plan(level, w);
        int n = 0;
        java.util.Set<String> where = new java.util.LinkedHashSet<>();
        for (MineWorks.Drift d : w.drifts) {
            if (d.closed != 'c') continue;
            MineWorks.Lvl l = MineWorks.lvl(plan, d.level);
            if (l == null) continue;
            BlockPos tip = d.path.length() == 0 ? new BlockPos(d.ox, l.y(), d.oz) : d.cell(d.path.length() - 1, l.y());
            if (!Arrived.at(level, tip)) continue;
            Direction now = d.dir(), head = Direction.from2DDataValue(d.heading);
            Direction way = goes(level, w, tip, now) ? now : head != now && goes(level, w, tip, head) ? head : null;
            if (way == null) continue;
            d.closed = '-';
            d.blocked = way != now;                                 // (its next face turns it that way first)
            d.turns = 0;
            d.heading = way.get2DDataValue();                       // on over it, whichever way the drift was being led round
            w.spent &= ~(1 << d.level);
            where.add(l.name());
            n++;
        }
        if (n == 0) return 0;
        MineWorks.save(w);
        MineDemand.reshare(w.village);
        Villages.tell(w.village, day, "the miners are laying ways over the caves that stopped them: " + n + (n == 1 ? " drift is" : " drifts are") + " driven on, on "
            + (where.size() == 1 ? where.iterator().next() : CaveTrips.numberWord(where.size()) + " levels"));
        CaveDwellers.LOG.info("[MCA-WORKS] {}: {} drifts closed at a cave opened again, on {}", Villages.name(w.village), n, where);
        return n;
    }

    /** Does the drift at this tip meet a cave this way that it could go over, inside the mine's own ground? */
    private static boolean goes(ServerLevel level, MineWorks.Works w, BlockPos tip, Direction dir) {
        BlockPos c = tip.relative(dir);
        if (!open(level, c) || !over(level, c, dir)) return false;
        for (int i = 1; i <= SPAN + BEYOND; i++) {
            BlockPos q = tip.relative(dir, i);
            if (!MineWorks.fits(level, w, q.getX(), q.getY(), q.getZ())) return false;
            if (!open(level, q)) return true;
        }
        return false;
    }

    /** Tests: this day's look taken again. */
    public static int lookForTests(ServerLevel level, UUID village) {
        MineWorks.Works w = MineWorks.works(level, village);
        LOOKED.remove(village);
        return w == null ? 0 : look(level, w);
    }
}
