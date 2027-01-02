package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [chores101] The field doesn't know it's Sunday.
 *
 * <p>The town's works shut on a Saturday, a Sunday and whatever holidays its council has voted, and its farms shut with them:
 * ripe crops stood three days in the week, the animals went unfed, and a town of three hundred with a week's food left took a
 * Tuesday off. So on a day off the farmers and the ranchers see to what won't wait, first thing in the morning, and have the rest
 * of it to themselves:
 * <ul>
 * <li>every one of them while the town is fed, but the devout on a Sunday, who go to church first;</li>
 * <li>half of them by turns while its larder is full;</li>
 * <li>the whole of the working day, the fishers and the hunters with them, while it is short of food; those who go to church go
 * to it all the same, and back to the field after (a hungry town's chaplain was out hoeing, and nobody took the service).</li>
 * </ul>
 * A hand on an employer's rota keeps the rota (WorkHours), and nobody else's day off is touched.
 */
public final class Chores {

    private Chores() {}

    /** The morning's chores, by the clock: from six to eleven. */
    static final int FROM = 6, TILL = 11;
    /** The whole working day, while the town is short of food. */
    static final int DAY_TILL = 17;

    private static final Map<UUID, Long> SEEN = new ConcurrentHashMap<>();

    public static void resetForTests() {
        SEEN.clear();
    }

    /** The hour this one's chores end on a day off, or 0 if it has none that day. */
    static int till(VillageFolkEntity f, UUID village, long day) {
        StationTask t = f.stationTask();
        boolean land = t == StationTask.FARM || t == StationTask.RANCH;
        if (!land && t != StationTask.FISH && t != StationTask.HUNT || f.workZone() == null || f.lines().retired()) return 0;
        return till(land, Leader.plan(village), Math.floorMod(f.getUUID().hashCode() + day, 2L) == 0,
            Calendar.isRestDay(day) && RestDay.today(village, day) && Church.attends(f, village, day));
    }

    /** The same, by the plan alone: a hand of the land's own trades or not, its turn or not, at church first or not. */
    static int till(boolean land, Leader.Plan plan, boolean turn, boolean church) {
        if (plan == Leader.Plan.FAMINE || plan == Leader.Plan.SHORT) return DAY_TILL;
        if (!land || church || plan == Leader.Plan.PLENTY && !turn) return 0;
        return TILL;
    }

    public static int tillForTests(boolean land, Leader.Plan plan, boolean turn, boolean church) {
        return till(land, plan, turn, church);
    }

    /** At its chores now, on a day its employer is shut (WorkHours.shiftNow)? */
    static boolean now(VillageFolkEntity f, UUID village, long day, int hour) {
        int till = hour < FROM || hour >= DAY_TILL ? 0 : till(f, village, day);
        if (hour >= till) return false;
        if (RestDay.serviceNow(village, f.level().getDayTime()) && Church.attends(f, village, day)) return false;   // [hands102] at the service, and back after it
        if (!Long.valueOf(day).equals(SEEN.put(f.getUUID(), day))) {
            LifeLog.note(f, day, till == DAY_TILL ? "Worked the day off through" : "Saw to the " + (f.stationTask() == StationTask.RANCH ? "animals" : "field")
                + " before the day off", till == DAY_TILL ? "the town is short of food" : null);
        }
        return true;
    }

    /** At its chores now, as anybody asking it sees (its talk). */
    static boolean now(VillageFolkEntity f) {
        UUID village = f.ownerId();
        if (village == null) return false;
        long dt = f.level().getDayTime(), day = dt / 24000L;
        return dayOff(f, village, day) && f.onShift() && now(f, village, day, WorkHours.hour(dt));
    }

    /** Has it chores on this day, a day off (Rising: up for them)? */
    static boolean due(VillageFolkEntity f, long day) {
        UUID village = f.ownerId();
        return village != null && dayOff(f, village, day) && till(f, village, day) > 0;
    }

    private static boolean dayOff(VillageFolkEntity f, UUID village, long day) {
        if (f.isBaby() || f.isHired() || !WorkHours.kept(village, day)) return false;
        if (WorkHours.rotaToday(f) != null) return false;
        return RestDay.today(village, day) || !WorkHours.of(village, f).openOn(Calendar.dow(day));
    }

    /** What it says of it, asked what it is doing. */
    @Nullable
    static String words(VillageFolkEntity f) {
        if (!now(f)) return null;
        boolean beasts = f.stationTask() == StationTask.RANCH;
        if (Leader.plan(f.ownerId()) == Leader.Plan.SHORT || Leader.plan(f.ownerId()) == Leader.Plan.FAMINE) {
            return FolkTalk.pick(f.getRandom(), "It's meant to be my day off. The larder's low, so here I am.", "No day off for us till the stores fill up.",
                "Everyone else has the day to themselves. Everyone else wants feeding, too.", "Working through. You can't eat a day off.",
                "The town's short of food, so the day off can wait.", "Ask me about days off when there's bread again.");
        }
        return beasts
            ? FolkTalk.pick(f.getRandom(), "Day off or not, the animals want feeding.", "Just the feeding, then I'm done for the day.", "They don't know it's a day off. I've told them.",
                "Morning feed. The rest of the day's mine.", "An hour or two with the animals, then nothing at all.", "Somebody has to. It's me.")
            : FolkTalk.pick(f.getRandom(), "It's my day off, but what's ripe won't wait.", "Just getting the ripe ones in, then I'm finished.", "Crops don't take the weekend off.",
                "A bit of picking first. Then I'm sitting down.", "I'll be done by eleven. That's the plan, anyway.", "Leave it a day and the birds have it.");
    }
}
