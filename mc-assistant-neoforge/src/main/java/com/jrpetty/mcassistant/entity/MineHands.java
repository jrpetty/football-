package com.jrpetty.mcassistant.entity;

import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [growth24] The miners kept at the mine while the town's age waits on what comes out of it.
 *
 * <p>With the works' levels no longer running out (MineLevels), a local run's town of fifty-nine came into the Iron Age on
 * day 26 with six to ten miners and sat on 0 to 8 iron for a week: the works booked three shifts in five days. Its miners'
 * days went to the town's work (levelling and filling for the next lots: a fifth of a day), to lending a hand at the logs
 * (nearly half of one miner's day) and to walking; the hours down the works were a tenth of their day or less. While the
 * age asks for iron or diamonds (Villages.needs), a miner is not called to the town's works (TownJobs.choose) and, with
 * nothing in its own line for a moment, waits for its next shift rather than being lent out (lendAHand). Not for the Stone
 * Age's coal: a Stone Age town short of coal is short of timber for its houses as often as not, and its miners' hands at
 * the logs were what built them (a local run's town kept them at the mine and stood a week at eleven buildings, no logs).
 */
public final class MineHands {

    private MineHands() {}

    private static final Map<UUID, long[]> KEPT = new ConcurrentHashMap<>();
    /** Looked at once a minute a town. */
    private static final long EVERY = 1200L;

    /** Is the town's age waiting on the mine now (iron or diamonds on its list)? */
    public static boolean kept(ServerLevel level, @Nullable UUID village) {
        if (village == null || Villages.get(village) == null) return false;
        long now = level.getGameTime();
        long[] k = KEPT.get(village);
        if (k != null && now >= k[0] && now - k[0] < EVERY) return k[1] != 0;
        boolean on = false;
        for (Villages.Need n : Villages.needs(level, village)) {
            Villages.Task t = n.task();
            if (t == Villages.Task.IRON || t == Villages.Task.DIAMOND) { on = true; break; }
        }
        // [econ7] And while the town's economy waits on the mine's gold: the press's first striking, or a market town's coin
        // run short (EconomyEra.goldWanted). Two founders' miners met a seam of gold once in a fortnight.
        if (!on && EconomyEra.wantsGold(level, village)) on = true;
        // [0.380.0] And while its shaft has yet to reach a first level, its first roofs up: every stone, coal and bar the town
        // will have is down there. A town's one miner was the quarry's man from its first day (the quarry takes miners first),
        // called to fill and build besides, and on the sixth day nobody had cut a step of the shaft.
        boolean opening = !on && !Villages.settingUp(village) && MineWorks.opening(level, village);
        KEPT.put(village, new long[]{ now, on ? 1 : opening ? 2 : 0 });
        return on || opening;
    }

    /** [econ32d] Of the town, the share kept at the mine while the age waits on it; and the most. */
    static final double SHARE = 0.2;
    static final int MOST = 16;
    /** [0.380.0] The share while the first level is still to reach: a tenth, two at the least. */
    static final double OPENING = 0.1;

    /**
     * [econ32d] The miners' share while the town's age waits on the mine (as last looked at: kept): a fifth of the town, at
     * most {@link #MOST}; 0 otherwise. A Diamond Age town of fifty-nine had twelve miners, over the share the town's shape gave
     * the mine (two, and the elder's order's one or two): the infirmary, the diving, the cook's kitchen, the smeltery and the
     * couriers each took the hand they wanted from the mine, the trade with most to spare, and a fortnight later it had two,
     * the iron came in at ten a day, and the age waited on it.
     */
    public static double share(@Nullable UUID village, int folk) {
        if (village == null) return 0.0;
        long[] k = KEPT.get(village);
        if (k == null || k[1] == 0) return 0.0;
        if (k[1] == 2) return Math.max(2.0, Math.ceil(folk * OPENING));
        return Math.min(MOST, Math.ceil(folk * SHARE));
    }

    /** Tests: look afresh at the next asking. */
    public static void forgetForTests() {
        KEPT.clear();
    }
}
