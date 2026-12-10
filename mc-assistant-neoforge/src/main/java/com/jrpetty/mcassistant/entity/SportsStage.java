package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.item.LeisureItems;
import com.jrpetty.mcassistant.item.SportsItems;
import com.jrpetty.mcassistant.item.VenueKitItem;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * [sports6] The creative venue kits' staging (item/VenueKitItem): a whole venue put down at once where it is used, facing
 * the way its user faces, the ground levelled under and cleared over it, ready to play: a caged five-a-side pitch (the
 * town's own drawing, its lines laid, its boards up), a full-size pitch (no stands), a basketball court with its hoops, a
 * golf hole (tee, fairway, a bunker, a green of moss with the cup and the flag), or a course of nine. A ball put down on it
 * for the trying. Within a town's reach, the venue is the town's (booked in its ledger), and its folk play on it.
 *
 * <p>Creative and operators only, and never anything the town pays for: the town builds its own (SportVenues).
 */
public final class SportsStage {

    private SportsStage() {}

    /** The venue put down; what was done, in a line. */
    public static String place(ServerLevel level, VenueKitItem.Venue venue, BlockPos at, Direction facing, @Nullable Player by) {
        BlockPos ground = surface(level, at);
        Villages.Village v = Villages.nearest(level, ground, Villages.VILLAGE_RANGE * 2);
        String said = put(level, venue, ground, facing, by, v);
        if (v != null) SportVenues.keepClaims(v);                       // in the town's register: nothing else goes up on it
        return said;
    }

    private static String put(ServerLevel level, VenueKitItem.Venue venue, BlockPos ground, Direction facing, @Nullable Player by,
                              @Nullable Villages.Village v) {
        switch (venue) {
            case FIVE_A_SIDE -> {
                Ledger.Building b;
                if (v != null && Pitch.of(v.id()) == null) b = Pitch.putUp(level, v.id(), ground, facing);
                else {
                    level(level, ground, facing, 6, 11, 8);
                    com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, Pitch.STRUCTURE, ground, facing, 0,
                        com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
                    b = new Ledger.Building(Pitch.STRUCTURE, ground, facing);
                }
                Pitch.linesNow(level, b);
                Pitch.netsNow(level, b);
                ball(level, Pitch.point(b, 0, 0), new ItemStack(LeisureItems.LEATHER_FOOTBALL.get()));
                return "A caged five-a-side pitch at " + ground.toShortString() + (v != null && Pitch.of(v.id()) == b ? ", " + Villages.name(v.id()) + "'s." : ".");
            }
            case FULL_PITCH -> {
                // [sportfix] Its benches too: the plan the town keeps it to (FullPitch.plan) has them, and without them it read as
                // "98% laid" from the day it went down.
                SportVenues.Plan plan = SportVenues.fullPitch(ground, facing, true);
                stamp(level, plan);
                if (v != null && FullPitch.of(v.id()) == null) Ledger.built(v.id(), FullPitch.STRUCTURE, ground, facing);
                ball(level, Pitch.point(new Ledger.Building(FullPitch.STRUCTURE, ground, facing), 0, 0), new ItemStack(LeisureItems.LEATHER_FOOTBALL.get()));
                return "A full-size pitch at " + ground.toShortString() + (v != null ? " (" + Villages.name(v.id()) + ")" : "") + ".";
            }
            case BALL_COURT -> {
                stamp(level, SportVenues.court(ground, facing));
                if (v != null && SportVenues.court(v.id()) == null) Ledger.built(v.id(), SportVenues.COURT, ground, facing);
                var c = Pitch.point(new Ledger.Building(SportVenues.COURT, ground, facing), 0, 0);
                BasketballEntity bb = BasketballEntity.setDown(level, c.x, c.y + 0.1, c.z, new ItemStack(SportsItems.BASKETBALL.get()), null);
                if (bb != null) bb.addTag(SportVenues.KIT_BALL);                // [sportfix] the town's game takes it up
                return "A basketball court at " + ground.toShortString() + (v != null ? " (" + Villages.name(v.id()) + ")" : "") + ".";
            }
            case GOLF_HOLE -> {
                // The town's next hole, at the length its course gives that number (Golf.course reads them back in order).
                Golf.Course had = v == null ? null : Golf.course(v.id());
                int n = had == null ? 0 : had.holes.size();
                Golf.Hole h = new Golf.Hole(n + 1, ground, facing, Golf.LENGTHS[n % Golf.LENGTHS.length]);
                stamp(level, Golf.plan(h, true));
                Golf.greens(h);
                if (v != null) Ledger.built(v.id(), Golf.HOLE, ground, facing);
                GolfBallEntity gb = GolfBallEntity.setDown(level, ground.getX() + 0.5, ground.getY() + 0.01, ground.getZ() + 0.5,
                    new ItemStack(SportsItems.GOLF_BALL.get()), by == null ? null : by.getUUID(), null);
                if (gb != null) gb.addTag(SportVenues.KIT_BALL);                // [sportfix]
                return "A golf hole at " + ground.toShortString() + ": par " + h.par + ", " + h.length + " blocks to the flag.";
            }
            case GOLF_COURSE -> {
                List<Golf.Hole> holes = course(ground, facing);
                boolean book = v != null && Golf.course(v.id()) == null;      // the town's course, if it has none (its holes go in order)
                for (Golf.Hole h : holes) {
                    stamp(level, Golf.plan(h, true));
                    Golf.greens(h);
                    if (book) Ledger.built(v.id(), Golf.HOLE, h.tee, h.facing);
                }
                Golf.Hole first = holes.get(0);
                GolfBallEntity gb = GolfBallEntity.setDown(level, first.tee.getX() + 0.5, first.tee.getY() + 0.01, first.tee.getZ() + 0.5,
                    new ItemStack(SportsItems.GOLF_BALL.get()), by == null ? null : by.getUUID(), null);
                if (gb != null) gb.addTag(SportVenues.KIT_BALL);                // [sportfix]
                int par = 0;
                for (Golf.Hole h : holes) par += h.par;
                return "A nine-hole golf course from " + ground.toShortString() + ", par " + par + ": the first tee is under your feet.";
            }
        }
        return "";
    }

    /** Nine holes, out and back in lanes fourteen apart, the first tee here. */
    public static List<Golf.Hole> course(BlockPos tee, Direction facing) {
        List<Golf.Hole> out = new ArrayList<>();
        Direction across = facing.getClockWise();
        for (int i = 0; i < 9; i++) {
            Direction f = i % 2 == 0 ? facing : facing.getOpposite();
            int len = Golf.LENGTHS[i];
            // The odd holes come back from the far end (a little beyond the longest hole's green).
            BlockPos start = i % 2 == 0 ? tee.relative(across, i * 14) : tee.relative(across, i * 14).relative(facing, 132);
            out.add(new Golf.Hole(i + 1, new BlockPos(start.getX(), tee.getY(), start.getZ()), f, len));
        }
        return out;
    }

    /** The first free block over the ground here (down through air and plants, up out of anything solid). */
    static BlockPos surface(ServerLevel level, BlockPos at) {
        BlockPos p = at;
        while (p.getY() > level.getMinBuildHeight() + 1 && level.getBlockState(p.below()).canBeReplaced()) p = p.below();
        while (!level.getBlockState(p).canBeReplaced() && p.getY() < level.getMaxBuildHeight() - 2) p = p.above();
        return p;
    }

    /** The ground levelled to this floor over a rectangle: earth under, turf on top, air over. */
    static void level(ServerLevel level, BlockPos anchor, Direction f, int halfU, int halfW, int clear) {
        for (int u = -halfU; u <= halfU; u++) {
            for (int w = -halfW; w <= halfW; w++) {
                BlockPos c = SportVenues.at(anchor, f, u, w);
                column(level, c.getX(), c.getZ(), anchor.getY(), Blocks.GRASS_BLOCK.defaultBlockState(), clear, false);
            }
        }
    }

    static void column(ServerLevel level, int x, int z, int floor, BlockState surface, int clear, boolean water) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = floor; y <= floor + clear; y++) if (!level.getBlockState(m.set(x, y, z)).isAir()) level.setBlock(m, Blocks.AIR.defaultBlockState(), 2 | 16);
        level.setBlock(m.set(x, floor - 1, z), water ? Blocks.WATER.defaultBlockState() : surface, 2);
        for (int y = floor - 2; y >= floor - 5; y--) {
            BlockState s = level.getBlockState(m.set(x, y, z));
            if (!s.isSolid() || s.liquid()) level.setBlock(m, Blocks.DIRT.defaultBlockState(), 2 | 16);
        }
    }

    /** A plan put down whole: every column levelled and surfaced, every line and fitting set. */
    public static void stamp(ServerLevel level, SportVenues.Plan plan) {
        for (Map.Entry<Long, BlockState> e : plan.columns.entrySet()) {
            int x = SportVenues.Plan.kx(e.getKey()), z = SportVenues.Plan.kz(e.getKey());
            column(level, x, z, plan.floor, e.getValue(), plan.clear + 2, plan.water.contains(e.getKey()));
        }
        for (SportVenues.Cell c : plan.cells) if (c.stage() != SportVenues.FITTINGS) level.setBlock(c.pos(), c.want(), 2);
        for (SportVenues.Cell c : plan.cells) if (c.stage() == SportVenues.FITTINGS) level.setBlock(c.pos(), c.want(), 3);
    }

    static void ball(ServerLevel level, net.minecraft.world.phys.Vec3 at, ItemStack stack) {
        FootballEntity fb = FootballEntity.setDown(level, at.x, at.y + 0.1, at.z, stack, null);
        if (fb != null) fb.addTag(SportVenues.KIT_BALL);                        // [sportfix] the town's match takes it up: one ball, not two
    }
}
