package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [fire468] Out of what burns it, at once, as anybody would be. A campfire sets nobody alight, it only hurts whoever stands in it, and
 * nothing told a folk to step off one: five of a town stood in the fisher's drying fire, at their day's work or waiting for a journey
 * to be up, until it killed them. And lava: every place beside it is barred to a walk, so that nobody walks along its edge, and the walk
 * out of it was asked for and never found; forty of the same town died in one cave by its mine, each within three seconds.
 * So at the hurt it goes straight for the nearest place clear of it, led there a step a tick; still in it at the third hurt, it is
 * there. And the fire it carries out of the lava (fifteen seconds of it, a heart every two) is beaten out on the ground if there is
 * no water near.
 */
public final class OutOfTheFire {

    private OutOfTheFire() {}

    /** How far it looks for somewhere clear, and how long after the last hurt the next one begins a new count. */
    private static final int REACH = 4;
    private static final long AGAIN = 60L;
    /** Dry and burning this long, it has beaten the flames out. */
    private static final int BEATEN_OUT = 50;

    /** Each folk's hurts in a row (count, when last). */
    private static final Map<UUID, long[]> HURTS = new ConcurrentHashMap<>();
    /** Since when each has been burning out of the water and out of the lava. */
    private static final Map<UUID, Long> ALIGHT = new ConcurrentHashMap<>();
    private static int told;

    public static void reset() {
        HURTS.clear();
        ALIGHT.clear();
        told = 0;
    }

    /** Would somebody standing here be burned, now or the next moment: fire or lava at its feet, its head, under it or beside it? */
    static boolean hot(Level level, BlockPos p) {
        if (burns(level.getBlockState(p)) || burns(level.getBlockState(p.above()))) return true;
        BlockState under = level.getBlockState(p.below());
        if (burns(under) || under.is(Blocks.MAGMA_BLOCK)) return true;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (level.getFluidState(p.relative(d)).is(FluidTags.LAVA) || level.getFluidState(p.above().relative(d)).is(FluidTags.LAVA)) return true;
        }
        return false;
    }

    private static boolean burns(BlockState s) {
        return s.getFluidState().is(FluidTags.LAVA) || s.is(BlockTags.FIRE) || CampfireBlock.isLitCampfire(s);
    }

    /** Tests: would a journey out of sight set a folk down here? */
    public static boolean setDownForTests(Level level, BlockPos p) {
        return FolkLod.standable(level, p);
    }

    /** The nearest place clear of it where this folk can stand; with none, the nearest that is only beside the lava. */
    @Nullable
    static BlockPos clear(ServerLevel level, VillageFolkEntity f) {
        BlockPos at = f.blockPosition(), best = null, second = null;
        double bestD = Double.MAX_VALUE, secondD = Double.MAX_VALUE;
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -REACH; dx <= REACH; dx++) {
                for (int dz = -REACH; dz <= REACH; dz++) {
                    BlockPos p = at.offset(dx, dy, dz);
                    double d = f.position().distanceToSqr(p.getX() + 0.5, p.getY(), p.getZ() + 0.5) + (dy > 0 ? dy : 0);
                    if (d >= bestD && d >= secondD || !StepOut.fits(level, f, p)) continue;
                    if (!hot(level, p)) {
                        if (d < bestD) { bestD = d; best = p; }
                    } else if (d < secondD && !burns(level.getBlockState(p)) && !burns(level.getBlockState(p.above())) && !burns(level.getBlockState(p.below()))) {
                        secondD = d;
                        second = p;
                    }
                }
            }
        }
        return best != null ? best : second;
    }

    /** A folk was hurt: by something it is standing in, it goes. */
    static void hurt(VillageFolkEntity f, DamageSource source) {
        boolean lava = source.is(DamageTypes.LAVA);
        if (!lava && !source.is(DamageTypes.IN_FIRE) && !source.is(DamageTypes.CAMPFIRE) && !source.is(DamageTypes.HOT_FLOOR)) return;
        if (!(f.level() instanceof ServerLevel level) || !f.isAlive() || f.isPassenger()) return;
        if (MineLift.state(f.getUUID()) == MineLift.State.RIDING) return;
        long now = level.getGameTime();
        long[] h = HURTS.get(f.getUUID());
        if (h == null || now - h[1] > AGAIN || now < h[1]) HURTS.put(f.getUUID(), h = new long[]{ 0, now });
        h[0]++;
        h[1] = now;
        BlockPos to = clear(level, f);
        if (h[0] == 1 && told < 60) {                                       // the log: what put it there
            told++;
            Path p = f.getNavigation().getPath();
            StringBuilder goals = new StringBuilder();
            for (net.minecraft.world.entity.ai.goal.WrappedGoal g : f.goalsForTests().getAvailableGoals())
                if (g.isRunning()) goals.append(g.getGoal().getClass().getSimpleName()).append(',');
            com.mojang.logging.LogUtils.getLogger().info("[MCA-BURNT] {} of {} ({}) in {} at {}: {} | path {} | goals {} | travelling {}, led {} | came by {} | out to {}",
                f.getAssistantName(), com.jrpetty.mcassistant.entity.Villages.name(f.ownerId()), f.stationTask(), source.getMsgId(), f.blockPosition().toShortString(),
                f.brainNoteForBooks(), p == null ? "-" : p.getNextNodeIndex() + "/" + p.getNodeCount() + " to " + p.getTarget().toShortString(), goals,
                f.getNavigation() instanceof FolkNavigation n && n.travelling(), Stroll.led(f), f.cameBy(), to == null ? "nowhere" : to.toShortString());
        }
        if (to == null) return;
        if (f.isSleeping()) f.stopSleeping();
        f.getNavigation().stop();
        if (h[0] >= 3) {
            Blink.safety(f, lava ? "out of the lava" : "out of the fire");
            f.teleportTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
            f.resetFallDistance();
            return;
        }
        if (Stroll.led(f)) return;
        Vec3 from = f.position(), end = Vec3.atBottomCenterOf(to);
        // Up to its height first where it stands higher, then across.
        Vec3 over = new Vec3(from.x, Math.max(from.y, end.y + 0.05), from.z);
        Stroll.alongPoints(f, over.y > from.y + 0.01 ? List.of(from, over, new Vec3(end.x, over.y, end.z), end) : List.of(from, new Vec3(end.x, from.y, end.z), end));
        f.brain(lava ? "out of the lava, and quick" : "stepped out of the fire");
    }

    /** Every half second: burning on dry ground, out of the lava, it beats the flames out in a few seconds. */
    static void tick(VillageFolkEntity f) {
        if (!f.isOnFire() || f.isInLava() || f.isInWaterOrBubble()) {
            if (!ALIGHT.isEmpty()) ALIGHT.remove(f.getUUID());
            return;
        }
        if (!(f.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime(), since = ALIGHT.computeIfAbsent(f.getUUID(), k -> now);
        if (now - since < BEATEN_OUT || hot(level, f.blockPosition())) return;
        ALIGHT.remove(f.getUUID());
        f.clearFire();
        level.playSound(null, f.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.5F, 1.4F);
        f.brain("beat the flames out on the ground");
    }
}
