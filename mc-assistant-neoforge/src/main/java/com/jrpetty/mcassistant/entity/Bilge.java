package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * [harbour] The sea kept out of a ship under way while anybody is aboard her: the still water in the places her hull fills
 * below the waterline (her hold, her lower deck's well, her planking) taken away as she comes over it and given back as she
 * passes, so her hold is dry to walk in (no drowning, no sea's fog, no water standing in her). Only still water is ever
 * taken, and only air that was taken is given back as water; nothing round it is woken, so the sea does not run in. The
 * places taken are kept in the harbour's books, so the sea is given back if the server stops while she is at sea.
 */
public final class Bilge {

    private Bilge() {}

    /** Flags for the sea's blocks: the clients told, nothing round them woken. */
    private static final int FLAGS = ShipPlace.FLAGS;

    /** [ShipEntity.tick] Keep the sea out of her if a player is aboard, else give it back. */
    static void tick(ShipEntity e) {
        if (!(e.level() instanceof ServerLevel level)) return;
        Ships.Ship s = Ships.get(level, e.shipId());
        if (s == null) return;
        boolean people = false;
        for (Entity r : e.getPassengers()) if (r instanceof ServerPlayer) people = true;
        if (!people) {
            if (!s.bilge.isEmpty()) floodBack(level, s);
            return;
        }
        // Worked out again when she has moved a quarter of a block or turned a degree.
        if (e.bilgeAt != null && e.bilgeAt.distanceToSqr(e.position()) < 0.0625 && Math.abs(Mth.wrapDegrees(e.heading() - e.bilgeHeading)) < 1F) return;
        e.bilgeAt = e.position();
        e.bilgeHeading = e.heading();
        Set<Long> want = under(level, e, s.surface);
        int changed = 0;
        for (java.util.Iterator<Long> it = s.bilge.iterator(); it.hasNext(); ) {
            long k = it.next();
            if (want.contains(k)) continue;
            BlockPos p = BlockPos.of(k);
            if (Arrived.at(level, p) && level.getBlockState(p).isAir()) level.setBlock(p, Blocks.WATER.defaultBlockState(), FLAGS);
            it.remove();
            changed++;
        }
        for (long k : want) {
            if (s.bilge.contains(k)) continue;
            BlockPos p = BlockPos.of(k);
            if (!Arrived.at(level, p)) continue;
            var st = level.getBlockState(p);
            if (!st.is(Blocks.WATER) || !st.getFluidState().isSource()) continue;
            level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
            s.bilge.add(k);
            changed++;
        }
        if (changed > 0) Ships.dirty();
    }

    /** The places of the world under her hull at or below the waterline, now. */
    static Set<Long> under(ServerLevel level, ShipEntity e, int surface) {
        Set<Long> out = new HashSet<>();
        ShipDesign.Plan plan = e.plan();
        Map<Long, ShipDesign.Cell> m = plan.byKey();
        int oy = Mth.floor(e.getY() + 0.01);
        int top = Math.min(0, surface - oy);
        double r = Math.sqrt((double) Math.max(plan.maxA * plan.maxA, plan.minA * plan.minA) + (double) Math.max(plan.maxB * plan.maxB, plan.minB * plan.minB)) + 2;
        int x0 = Mth.floor(e.getX() - r), x1 = Mth.floor(e.getX() + r), z0 = Mth.floor(e.getZ() - r), z1 = Mth.floor(e.getZ() + r);
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                Vec3 l = DeckWalk.toLocal(e.getX(), e.getY(), e.getZ(), e.heading(), new Vec3(x + 0.5, e.getY(), z + 0.5));
                int a = Mth.floor(l.x + 0.5), b = Mth.floor(l.z + 0.5);
                if (a < plan.minA || a > plan.maxA || b < plan.minB || b > plan.maxB) continue;
                for (int y = plan.minY; y <= top; y++) {
                    if (m.containsKey(ShipDesign.pack(a, b, y))) out.add(BlockPos.asLong(x, oy + y, z));
                }
            }
        }
        return out;
    }

    /** Give the sea back everywhere it was kept out of her (she is made fast, gone, or nobody is aboard). */
    static void floodBack(ShipEntity e) {
        if (e.level() instanceof ServerLevel level) {
            Ships.Ship s = Ships.get(level, e.shipId());
            if (s != null) floodBack(level, s);
            e.bilgeAt = null;
        }
    }

    static void floodBack(ServerLevel level, Ships.Ship s) {
        if (s.bilge.isEmpty()) return;
        for (java.util.Iterator<Long> it = s.bilge.iterator(); it.hasNext(); ) {
            BlockPos p = BlockPos.of(it.next());
            if (!Arrived.at(level, p)) continue;                                    // given back when its ground is loaded again
            if (level.getBlockState(p).isAir()) level.setBlock(p, Blocks.WATER.defaultBlockState(), FLAGS);
            it.remove();
        }
        Ships.dirty();
    }

    /** Is this still water (a place the sea may be kept out of)? */
    static boolean sea(ServerLevel level, BlockPos p) {
        return level.getFluidState(p).is(Fluids.WATER) && level.getFluidState(p).isSource();
    }
}
