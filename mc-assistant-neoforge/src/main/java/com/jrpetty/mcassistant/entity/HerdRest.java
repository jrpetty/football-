package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/**
 * [herd444] A town's herds at rest. A city of three hundred keeps seven hundred sheep, cows, pigs and hens, and its folk keep the ground they stand on
 * awake: standing in their pens with nobody by, they were a quarter of the server's whole time, looking twenty times a second for something to bump into.
 * One that is standing still on dry ground, with no player anywhere near to see it, takes a turn in every four. What time does to it goes on as before in
 * the others: it grows up, and may breed again, on the same day, and a hen lays as many eggs. Walking, driven, led, hurt, courting, in the water or
 * shorn (the grass brings its wool back) it is as wide awake as ever.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class HerdRest {

    private HerdRest() {}

    /** One turn in so many. */
    static final int TURNS = 4;
    /** A player nearer than this has them all awake. */
    static final double SEEN = 32.0;

    @SubscribeEvent
    public static void onTick(EntityTickEvent.Pre e) {
        if (!(e.getEntity() instanceof Animal a) || a.level().isClientSide || !herd(a) || Math.floorMod(a.tickCount + a.getId(), TURNS) == 0) return;
        Up up = up(a);
        TALLY[up.ordinal()]++;
        if (up != Up.RESTING) return;
        int age = a.getAge();
        if (age != 0) a.setAge(age < 0 ? age + 1 : age - 1);
        if (a instanceof Chicken hen && age >= 0 && hen.eggTime > 1) hen.eggTime--;
        e.setCanceled(true);
    }

    private static boolean herd(Animal a) {
        Class<?> kind = a.getClass();
        return kind == Sheep.class || kind == Chicken.class || kind == Cow.class || kind == Pig.class;
    }

    /** Why one is up, or that it is not. */
    private enum Up { RESTING, IN_THE_AIR, LED, HURT, COURTING, WALKING, SHORN, ON_THE_MOVE, SEEN }
    private static final long[] TALLY = new long[Up.values().length];
    private static long said = Long.MIN_VALUE;

    /** Once a day, what the herds' turns went on (the log). */
    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post e) {
        if (!(e.getLevel() instanceof ServerLevel level) || level.dimension() != net.minecraft.world.level.Level.OVERWORLD || level.getGameTime() % 1200L != 0) return;
        long day = level.getGameTime() / 12000L, all = 0;
        for (long n : TALLY) all += n;
        if (day == said || all < 100_000) return;
        said = day;
        StringBuilder b = new StringBuilder();
        for (Up u : Up.values()) {
            if (TALLY[u.ordinal()] > 0) b.append(b.isEmpty() ? "" : ", ").append(u.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ')).append(' ').append(100 * TALLY[u.ordinal()] / all).append('%');
            TALLY[u.ordinal()] = 0;
        }
        com.mojang.logging.LogUtils.getLogger().info("[MCA-HERDREST] the herds' turns, three in every four they might miss: {}", b);
    }

    /** Is there nothing for this one to do but stand there? */
    public static boolean resting(Animal a) { return herd(a) && up(a) == Up.RESTING; }

    private static Up up(Animal a) {
        if (!a.onGround() || a.isInWater() || a.isOnFire()) return Up.IN_THE_AIR;
        if (a.isPassenger() || a.isVehicle() || a.isLeashed() || a.isNoAi()) return Up.LED;
        if (a.hurtTime > 0 || a.isDeadOrDying()) return Up.HURT;
        if (a.isInLove()) return Up.COURTING;
        if (!a.getNavigation().isDone()) return Up.WALKING;
        if (a instanceof Sheep s && s.isSheared()) return Up.SHORN;
        // A shove from its neighbours is no reason to be up: in a full pen they shove one another all day long. It is moved by it on its own turn.
        Vec3 way = a.getDeltaMovement();
        if (way.horizontalDistanceSqr() > SHOVED * SHOVED || way.y > 0.0 || way.y < -0.1) return Up.ON_THE_MOVE;
        for (Player p : a.level().players()) if (p.distanceToSqr(a) < SEEN * SEEN) return Up.SEEN;
        return Up.RESTING;
    }

    /** No faster than a neighbour's shove, blocks a tick. */
    private static final double SHOVED = 0.1;
}
