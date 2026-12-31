package com.jrpetty.mcassistant.entity;

import net.minecraft.server.level.ServerLevel;

/**
 * [rise86] Getting up in the morning.
 *
 * <p>Nothing got a folk out of its bed but its work: the dawn bell woke whoever was on shift, and whoever was not (Saturday,
 * Sunday, a day off on its rota, an employer that opens late, a trade handed down) lay there "asleep, nothing until morning"
 * till the evening. A town of a hundred and seventy had a hundred and forty in bed at noon on a Sunday, nobody in church
 * and nobody at the games. Everybody gets up now, at an hour of their own: the children and the old soon after dawn, a
 * hard worker early even on its day off, most between seven and nine, an easygoing one after that; whoever was late to bed
 * has its night out first. And up is up: by day nobody off work goes back to bed.
 */
public final class Rising {

    private Rising() {}

    /** From here on the day is over, and bed is the evening's to decide. */
    static final long EVENING = 12000L;
    /** A night's sleep, for whoever went to bed late: seven hours. */
    static final long FULL_NIGHT = 7000L;

    /** The tick of the day this folk gets up at, if its work has not had it up before. */
    public static long at(VillageFolkEntity f, long day) {
        int h = Math.floorMod(f.getUUID().hashCode() * 31 + (int) (day * 7919L), 1000);
        if (f.isBaby()) return 300L + h * 7L / 10L;                                  // a quarter past six to seven
        if (f.lines().retired()) return 300L + h;                                    // to a quarter past seven
        boolean rest = RestDay.today(f.ownerId(), day);
        if (Chores.due(f, day)) return 500L + h;                                     // [chores101] the field, or the animals, first
        if (!rest && !WorkHours.dayOff(f)) return 500L + h;                          // its employer opens later: half past six to half past seven
        long t = 1000L + h * 22L / 10L;                                              // seven to ten past nine
        if (LifeWeights.has(f, LifeWeights.Mark.HARDWORKING) || LifeWeights.has(f, LifeWeights.Mark.AMBITIOUS)) t -= 600L;
        if (LifeWeights.has(f, LifeWeights.Mark.EASYGOING)) t += 600L;
        if (rest && LifeWeights.has(f, LifeWeights.Mark.DEVOUT)) t = Math.min(t, RestDay.SERVICE_FROM - 200L);   // up in time for church
        // [pews430] And the rest of the congregation, a few of them after the first hymn. (Those with a later hour of their own were called to the
        // service by the day and home to bed by the clock, and walked between the two till they had slept it out on their feet.)
        long church = RestDay.SERVICE_FROM - 200L + h * 6L / 10L;
        if (rest && t > church && Calendar.isRestDay(day) && Church.goes(f, day)) t = church;
        return t;
    }

    /** Is it day for this folk: its hour to be up come, the evening not, and nothing to keep it in bed? */
    public static boolean byDay(VillageFolkEntity f) {
        if (!(f.level() instanceof ServerLevel level)) return false;
        long dt = level.getDayTime(), t = dt % 24000L;
        return t < EVENING && t >= 300L && !Health.laidUp(f) && !Raids.underAlarm(f.ownerId()) && t >= at(f, dt / 24000L);
    }

    /** Asleep since {@code down} (the world's day time; below nought: since before it was last loaded): time it was up? */
    static boolean due(VillageFolkEntity f, long down) {
        if (!byDay(f)) return false;
        long slept = f.level().getDayTime() - down;
        return down < 0 || slept < 0 || slept >= FULL_NIGHT;
    }

    /** Tests: would it be got up now, asleep since then? */
    public static boolean dueForTests(VillageFolkEntity f, long down) { return due(f, down); }

    /** May the town call it out on a day that is its own? The ambitious, and a hard worker short of money, as for any overtime. */
    static boolean leftAlone(VillageFolkEntity f) {
        if (f.stationTask() == AssistantEntity.StationTask.GUARD || f.ownerId() == null) return false;
        return (WorkHours.dayOff(f) || RestDay.now(f.ownerId(), f.level().getDayTime()) != null) && !LifeWeights.takesOvertime(f);
    }
}
