package com.jrpetty.mcassistant.entity;

import net.minecraft.world.level.Level;

/**
 * [storm445] Night by the clock. The game calls it night whenever its sky is dark enough, and a thunderstorm at noon is: the whole day shift
 * knocked off work for it, a folk out walking with a player said it was time it was getting back, and one asked the way at midday
 * answered that it was the middle of the night. A storm is a storm (Weather sends folk indoors for it), and night is night.
 */
public final class Clock {

    private Clock() {}

    /** When a clear sky is dark enough for beds, and when it no longer is: what the game goes by with no weather about. */
    public static final long DUSK = 12542L, DAWN = 23460L;

    /** Is it night, whatever the weather? (Never where there is no day: the Nether, the End.) */
    public static boolean night(Level level) {
        if (level.dimensionType().hasFixedTime()) return false;
        long t = Math.floorMod(level.getDayTime(), 24000L);
        return t >= DUSK && t < DAWN;
    }

    /** Is it day, whatever the weather? */
    public static boolean day(Level level) {
        return !level.dimensionType().hasFixedTime() && !night(level);
    }
}
