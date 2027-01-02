package com.jrpetty.mcassistant.entity.goal;

import com.jrpetty.mcassistant.entity.AssistantEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * The panic dive: a creeper starts hissing nearby -> sprint straight out of
 * blast radius before anything else matters. Highest priority movement.
 */
public class CreeperDodgeGoal extends Goal {

    private final AssistantEntity assistant;
    @Nullable private Creeper threat;
    private int runTicks;

    public CreeperDodgeGoal(AssistantEntity assistant) {
        this.assistant = assistant;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    @Nullable
    private Creeper findSwelling() {
        Creeper worst = null;
        double best = Double.MAX_VALUE;
        for (Creeper c : assistant.level().getEntitiesOfClass(
                Creeper.class, assistant.getBoundingBox().inflate(7.0),
                cr -> cr.isAlive() && (cr.getSwellDir() > 0 || cr.isIgnited()) && !strikingFirst(cr))) {
            double d = c.distanceToSqr(assistant);
            if (d < best) { best = d; worst = c; }
        }
        return worst;
    }

    /** [creeper86] One of the watch with a blade, at it: its blow first, while the fuse is young, and then away. */
    private boolean strikingFirst(Creeper c) {
        return assistant.getTarget() == c && !c.isIgnited() && c.getSwelling(1.0F) < 0.4F && assistant.facesCreepers() && !assistant.wantsRanged()
            && com.jrpetty.mcassistant.entity.FolkCombat.readyNow(assistant, assistant.level().getGameTime());
    }

    @Override
    public boolean canUse() {
        threat = findSwelling();
        return threat != null;
    }

    @Override
    public boolean canContinueToUse() {
        return runTicks > 0;
    }

    @Override
    public void start() {
        this.runTicks = 40;
        flee();
    }

    @Override
    public void tick() {
        runTicks--;
        if (runTicks % 10 == 0) {
            Creeper again = findSwelling();
            if (again != null) {
                threat = again;
                runTicks = 40;
            }
            flee();
        }
    }

    @Override
    public void stop() {
        this.threat = null;
        assistant.getNavigation().stop();
    }

    private void flee() {
        if (threat == null) return;
        net.minecraft.world.level.pathfinder.Path way = wayFrom(assistant, threat);
        if (way != null) {
            assistant.getNavigation().moveTo(way, 1.5D);
            return;
        }
        Vec3 away = assistant.position().subtract(threat.position());
        if (away.lengthSqr() < 0.01) away = new Vec3(1, 0, 0);
        away = away.normalize();
        assistant.getNavigation().moveTo(
            assistant.getX() + away.x * 8, assistant.getY(), assistant.getZ() + away.z * 8, 1.5D);
    }

    /**
     * [creeper86] A way to a place it can get to, further from this than it is now, the furthest of a few; or null (a straight
     * line off led into the wall of a room, and it stood there).
     */
    @Nullable
    public static net.minecraft.world.level.pathfinder.Path wayFrom(AssistantEntity a, net.minecraft.world.entity.Entity from) {
        net.minecraft.world.level.pathfinder.Path best = null;
        double far = a.distanceToSqr(from) + 4.0;
        for (int i = 0; i < 4; i++) {
            Vec3 to = net.minecraft.world.entity.ai.util.DefaultRandomPos.getPosAway(a, 14, 5, from.position());
            if (to == null || from.distanceToSqr(to) <= far) continue;
            net.minecraft.world.level.pathfinder.Path p = a.getNavigation().createPath(to.x, to.y, to.z, 0);
            if (p == null || !p.canReach()) continue;
            far = from.distanceToSqr(to);
            best = p;
        }
        return best;
    }
}
