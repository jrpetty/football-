package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.item.SportsItems;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * [sports6] What the town keeps of the games' things, so its makers make them (Pastimes: the tailor the balls, the nets and
 * the flags; the shop's workshop the hoops and the cups): two basketballs once it has its court, eight golf balls once it
 * has a course, and for each ground it is laying out, the fittings its plan still wants (the nets behind the goals, the
 * hoops, the cups and the flags). Nothing is made for a ground the town has not claimed.
 */
public final class SportGear {

    private SportGear() {}

    /** How many of each the town wants in its stores now. */
    static Map<Item, Integer> wanted(ServerLevel level, Villages.Village v) {
        Map<Item, Integer> out = new LinkedHashMap<>();
        Ledger.Building court = SportVenues.court(v.id());
        if (court != null) {
            out.put(SportsItems.BASKETBALL.get(), 2);
            if (Arrived.at(level, court.anchor())) missing(level, SportVenues.court(court.anchor(), court.facing()), out);
        }
        Golf.Course course = Golf.course(v.id());
        if (course != null) {
            out.put(SportsItems.GOLF_BALL.get(), 8);
            for (Golf.Hole h : course.holes) if (Arrived.at(level, h.cup)) missing(level, Golf.plan(h, false), out);
        }
        Ledger.Building cage = Pitch.of(v.id());
        if (cage != null && Arrived.at(level, cage.anchor())) {
            int want = 0;
            for (net.minecraft.core.BlockPos p : Pitch.netCells(cage)) if (!(level.getBlockState(p).getBlock() instanceof com.jrpetty.mcassistant.block.GoalNetBlock)) want++;
            if (want > 0) out.merge(SportsItems.GOAL_NET_ITEM.get(), want, Integer::sum);
        }
        Ledger.Building full = FullPitch.of(v.id());
        if (full != null && Arrived.at(level, full.anchor())) missing(level, FullPitch.plan(full), out);
        return out;
    }

    /** The fittings of a plan not yet up, of the games' own things, counted into the wants. */
    static void missing(ServerLevel level, SportVenues.Plan plan, Map<Item, Integer> out) {
        for (SportVenues.Cell c : plan.cells) {
            Item it = c.want().getBlock().asItem();
            if (!tailored(it) && it != SportsItems.HOOP_ITEM.get() && it != SportsItems.GOLF_HOLE_ITEM.get()) continue;
            BlockState now = level.getBlockState(c.pos());
            if (now.getBlock() == c.want().getBlock()) continue;
            out.merge(it, 1, Integer::sum);
        }
    }

    /** The tailor's: the balls, the nets, the flags. */
    static boolean tailored(Item it) {
        return it == SportsItems.BASKETBALL.get() || it == SportsItems.GOLF_BALL.get() || it == SportsItems.GOAL_NET_ITEM.get()
            || it == SportsItems.GOLF_FLAG_ITEM.get();
    }

    /** Why the town wants it, in a few words, or null if it is not one of these. */
    @Nullable
    static String why(Item it) {
        if (it == SportsItems.BASKETBALL.get()) return "for the basketball court";
        if (it == SportsItems.GOLF_BALL.get()) return "for the golfers' rounds";
        if (it == SportsItems.GOAL_NET_ITEM.get()) return "for the goals' nets";
        if (it == SportsItems.GOLF_FLAG_ITEM.get()) return "for the course's flags";
        if (it == SportsItems.HOOP_ITEM.get()) return "for the court's hoops";
        if (it == SportsItems.GOLF_HOLE_ITEM.get()) return "for the course's holes";
        return null;
    }
}
