package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [face90] The bank a town's square stands on, faced with stone.
 *
 * <p>A square made level on a hillside stands on a pad, and the pad's edge was left as it was cut and filled: a cliff of bare
 * earth ten blocks high right round the middle of the town (Foxford: some nineteen hundred faces of it), and another where the
 * hill behind was cut back. A mason of the town's now faces it, from the foot up and along: the bare earth of the face comes out
 * into the stores and a stone brick goes in, cut from the stone the stores have to spare. What is rock already is left as rock,
 * and the turf along the top stays.
 *
 * <p>Only the drops of {@link #LEAST} or more by the square's own level; nothing under a building or beside its door, nothing a
 * player laid, nothing on a street still to be cut or banked to its slope (StreetGrades). A terraced town has walls of its own
 * (TerraceWalls).
 */
final class BankFace {

    private BankFace() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    static final String WORKS = "facing";
    /** The least drop faced; how far out from the heart it is looked for. */
    static final int LEAST = 3, FAR = TownPlan.PLAZA + 19;
    /** Past this over the square the hill is not levelled down to it (Land): its cut face stays, and is faced. */
    private static final int HILL = 7;
    /** Ticks between one look and the next; blocks laid a visit; columns looked at a visit. */
    private static final long EVERY = 6000L;
    private static final int BLOCKS = 2, LOOK = 60;
    /** What the stores keep for the builders before any goes into the bank. */
    static final int KEEP_BRICKS = 128;
    /** [face479] And of rough stone: past this the bank is faced in cobbles, where there is nothing dressed for it. */
    static final int KEEP_COBBLES = 768;

    /** A column with a bare face: from {@code low} to {@code high}, and where its mason stands. */
    private record Column(int x, int z, int low, int high, BlockPos stand) {}

    private static final class Survey {
        final long at;
        final ArrayDeque<Column> columns = new ArrayDeque<>();
        int bare, others;

        Survey(long at) {
            this.at = at;
        }
    }

    private static final Map<UUID, Survey> MADE = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> LAID = new ConcurrentHashMap<>();
    /** [face479] What the work waits on, for the reports. */
    private static final Map<UUID, String> WAITS = new ConcurrentHashMap<>();

    static void resetForTests() {
        MADE.clear();
        LAID.clear();
        WAITS.clear();
    }

    /** The books: what is bare, and what has been faced. */
    static String state(UUID town) {
        Survey s = MADE.get(town);
        if (s == null) return "not looked over yet";
        String waits = s.bare > 0 ? WAITS.get(town) : null;
        return s.bare + " blocks of bare earth, " + LAID.getOrDefault(town, 0) + " faced with stone" + (s.others > 0 ? ", " + s.others + " not the town's to face" : "")
            + (waits == null ? "" : ", " + waits);
    }

    /** One visit (TownWork.paving). */
    static void tick(ServerLevel level, Villages.Village v, long now) {
        UUID id = v.id();
        if (Villages.ageOf(id).ordinal() < Villages.Age.STONE.ordinal() || TerraceWalls.terraced(id)) return;
        Survey s = MADE.get(id);
        if (s == null || now - s.at > EVERY || now < s.at) {
            if (!Land.areaLoaded(level, v.centre(), FAR + 1)) return;
            MADE.put(id, s = survey(level, v, now));
        }
        int laid = 0;
        for (int k = 0; k < LOOK && laid < BLOCKS && !s.columns.isEmpty(); k++) {
            Column c = s.columns.peek();
            BlockPos at = next(level, v, c);
            if (at == null || TownJobs.outOfTheWay(id, WORKS, c.stand(), now)) {
                s.columns.poll();
                continue;
            }
            WAITS.put(id, canPay(level, v) ? "waiting for a hand" : "no stone to spare for it");
            if (!canPay(level, v)) return;
            if (!TownJobs.atWork(level, v, WORKS, c.stand(), "facing the bank of the square with stone")) return;
            WAITS.remove(id);
            Block with = pay(level, v);
            if (with == null) return;
            for (ItemStack d : Block.getDrops(level.getBlockState(at), level, at, null)) Crafts.store(level, v, d);   // the earth into the stores
            level.setBlock(at, with.defaultBlockState(), 3);
            TownBlocks.traced(v, at, TownBlocks.Why.TERRAFORM);
            s.bare--;
            laid++;
            if (LAID.merge(id, 1, Integer::sum) % 200 == 0) LOG.info("[MCA-FACE] {}: {}", Villages.name(id), state(id));
        }
    }

    /** Tests: looked over now, and so many visits of the work. */
    static String nowForTests(ServerLevel level, Villages.Village v, int visits) {
        MADE.put(v.id(), survey(level, v, level.getGameTime()));
        CityStreets.beginRound();
        for (int k = 0; k < visits; k++) tick(level, v, level.getGameTime());
        return state(v.id());
    }

    private static boolean canPay(ServerLevel level, Villages.Village v) {
        return bricks(level, v) || TownBudget.stoneToSpare(level, v.id()) || cobbles(level, v);
    }

    /** [face479] A city with twenty thousand of rough stone in its stores left the cut round its square bare earth, for want of bricks. */
    private static boolean cobbles(ServerLevel level, Villages.Village v) {
        return Market.stock(level, v.id(), i -> i.is(Items.COBBLESTONE)) > KEEP_COBBLES
            && (TownBudget.mayTake(level, v.id(), new ItemStack(Items.COBBLESTONE), 1) >= 1 || TownBudget.cobbleToSpare(level, v.id()));
    }

    private static boolean bricks(ServerLevel level, Villages.Village v) {
        return Market.stock(level, v.id(), i -> i.is(Items.STONE_BRICKS)) > KEEP_BRICKS
            && TownBudget.mayTake(level, v.id(), new ItemStack(Items.STONE_BRICKS), 1) >= 1;
    }

    /** A brick of the stores', or a stone of theirs dressed into one, or a cobble; what it is laid as, or null. */
    @javax.annotation.Nullable
    private static Block pay(ServerLevel level, Villages.Village v) {
        if (bricks(level, v) && Crafts.take(level, v, i -> i.is(Items.STONE_BRICKS), 1) || TownBudget.takeSpareStone(level, v)) return Blocks.STONE_BRICKS;
        if (!cobbles(level, v)) return null;
        return TownBudget.mayTake(level, v.id(), new ItemStack(Items.COBBLESTONE), 1) >= 1 && Crafts.take(level, v, i -> i.is(Items.COBBLESTONE), 1)
            || TownBudget.takeSpareCobble(level, v) ? Blocks.COBBLESTONE : null;
    }

    /** The lowest bare earth of this column's face, or null if it is all faced (or may not be). */
    private static BlockPos next(ServerLevel level, Villages.Village v, Column c) {
        for (int y = c.low(); y <= c.high(); y++) {
            BlockPos p = new BlockPos(c.x(), y, c.z());
            if (bare(level, p) && !level.getBlockState(p.above()).isAir() && may(level, v, p)) return p;
        }
        return null;
    }

    /** Earth (not rock: that is a face already) with the open air beside it. */
    private static boolean bare(ServerLevel level, BlockPos p) {
        BlockState st = level.getBlockState(p);
        if (!(TownWork.earth(st) || st.is(Blocks.CLAY))) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState by = level.getBlockState(p.relative(d));
            if (by.isAir() || by.canBeReplaced() && by.getFluidState().isEmpty()) return true;
        }
        return false;
    }

    private static boolean may(ServerLevel level, Villages.Village v, BlockPos p) {
        return !PlayerBlocks.placed(level, p) && !CityStreets.bySite(v, p) && !TownMine.inMine(v.id(), p)
            && !CastleWall.onWall(v.id(), v.centre(), p) && TownBlocks.allows(level, v, p, TownBlocks.Why.TERRAFORM);
    }

    private static Survey survey(ServerLevel level, Villages.Village v, long now) {
        Survey s = new Survey(now);
        UUID id = v.id();
        BlockPos heart = v.centre();
        int square = SquareMend.level(v), r = FAR + 1, side = 2 * r + 1;
        int[] top = new int[side * side];
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
            top[(dx + r) * side + dz + r] = SquareMend.top(level, heart.getX() + dx, heart.getZ() + dz);
        }
        List<Column> found = new ArrayList<>();
        for (int dx = -FAR; dx <= FAR; dx++) {
            for (int dz = -FAR; dz <= FAR; dz++) {
                int g = top[(dx + r) * side + dz + r], x = heart.getX() + dx, z = heart.getZ() + dz;
                if (g == Integer.MIN_VALUE || StreetGrades.toMove(id, dx, dz) || TownPlain.waits(id, x, z, x, z, false)) continue;
                int least = Integer.MAX_VALUE;
                Direction out = null;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    int ex = dx + d.getStepX(), ez = dz + d.getStepZ(), h = top[(ex + r) * side + ez + r];
                    if (h == Integer.MIN_VALUE || g - h < LEAST || StreetGrades.toMove(id, ex, ez)) continue;
                    // The pad's own edge, or the hill cut back to the square.
                    if (Math.abs(g - square) > 1 && !(Math.abs(h - square) <= 1 && g - square >= HILL)) continue;
                    if (h < least) { least = h; out = d; }
                }
                if (out == null) continue;
                Column c = new Column(x, z, least + 1, g - 1, new BlockPos(x + out.getStepX(), least + 1, z + out.getStepZ()));
                if (level.getBlockState(new BlockPos(x, Math.max(least + 1, level.getMinBuildHeight()), z)).isAir()) continue;   // [hang427] a slab in the air is no bank: it comes down (Overhangs)
                int n = 0;
                for (int y = c.low(); y <= c.high(); y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (!bare(level, p)) continue;
                    if (may(level, v, p)) n++; else s.others++;             // [bed481] (somebody's own, a building's or a site's: not counted as waiting for a mason)
                }
                if (n == 0) continue;
                s.bare += n;
                found.add(c);
            }
        }
        // Along the bank, column by column, as a mason walks it.
        found.sort(Comparator.comparingDouble(c -> Math.atan2(c.z() - heart.getZ(), c.x() - heart.getX())));
        s.columns.addAll(found);
        return s;
    }
}
