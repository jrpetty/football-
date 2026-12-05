package com.jrpetty.mcassistant.entity;

import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/**
 * [harbour] The wind on the sea: the way it blows (it backs and veers slowly through the day and changes from day to day)
 * and how hard (fresher in rain, a gale in a thunderstorm). A ship running before it makes her best speed; close-hauled into
 * it, a good deal less.
 */
public final class Wind {

    private Wind() {}

    /** The way the wind blows toward, degrees (0 east, 90 south). */
    public static float toward(Level level) {
        long t = level.getDayTime();
        long day = t / 24000L;
        float base = (float) Math.floorMod(day * 137L + 40L, 360L);
        return Mth.wrapDegrees(base + 35F * Mth.sin((t % 24000L) / 24000F * Mth.TWO_PI));
    }

    /** How hard it blows (1 a fair breeze). */
    public static float strength(Level level) {
        return level.isThundering() ? 1.3F : level.isRaining() ? 1.12F : 1.0F;
    }

    /** Her top speed's share at this heading: running before it 1, beating into it six in ten; times its strength. */
    public static double factor(Level level, float heading) {
        double a = Math.toRadians(heading - toward(level));
        return strength(level) * (0.6 + 0.4 * (1 + Math.cos(a)) / 2);
    }
}
