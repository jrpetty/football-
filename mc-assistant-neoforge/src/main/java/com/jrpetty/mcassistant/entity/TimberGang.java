package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.AxeItem;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [gang112] The timber gang. A town with folk in tents, next to no logs in its stores and days of food put by sends hands out of its fields
 * to the trees for the day: as many as the fields can spare, one in eight of the town at the most, each with an axe, from tree to tree
 * (LoneTrees) and home with a load. They are back at their own trades when there is timber enough, the light goes, or food runs down.
 *
 * <p>A town moves its folk from trade to trade by the places it has going and the wage, a few a day, and the woods were capped by the cutters
 * with a wood of their own: a town of seventy had thirty-one in tents, eighteen farmers on nineteen hundred meals, eight at the trees, and
 * one log in the stores.
 */
public final class TimberGang {
    private TimberGang() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** Town -> its hands out for timber today, and the tick each was sent. */
    private static final Map<UUID, Map<UUID, Long>> ON = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LOOKED = new ConcurrentHashMap<>();
    /** A hand that found no tree to go to, or had something else on: not asked again till then. */
    private static final Map<UUID, Long> PASSED_OVER = new ConcurrentHashMap<>();
    /** Town -> the day it was last put in the chronicle. */
    private static final Map<UUID, Long> TOLD = new ConcurrentHashMap<>();
    /** A town smaller than this has no hands to spare for it. */
    static final int LEAST_FOLK = 16;
    static final long LOOK = 200L, PASS_OVER = 6000L;
    /** Called out in the morning and up to here: a round begun later than this is home in the dark. */
    static final int LAST_CALL = 8000;

    public static void resetForTests() {
        ON.clear();
        LOOKED.clear();
        PASSED_OVER.clear();
        TOLD.clear();
    }

    public static boolean is(AssistantEntity f) {
        UUID id = f.ownerId();
        Map<UUID, Long> m = id == null ? null : ON.get(id);
        return m != null && m.containsKey(f.getUUID());
    }

    /** How many of this town's hands are out for timber just now. */
    public static int out(@Nullable UUID village) {
        Map<UUID, Long> m = village == null ? null : ON.get(village);
        return m == null ? 0 : m.size();
    }

    /** No tree to be found, or called to something else: its place to another. */
    static void letGo(VillageFolkEntity f) {
        Map<UUID, Long> m = f.ownerId() == null ? null : ON.get(f.ownerId());
        if (m != null && m.remove(f.getUUID()) != null) PASSED_OVER.put(f.getUUID(), f.level().getGameTime() + PASS_OVER);
    }

    /** Homes waiting on logs, and nobody going hungry for it. */
    static boolean wanted(UUID village) {
        Leader.Plan plan = Leader.plan(village);
        return Villages.headcount(village) >= LEAST_FOLK && Villages.timberForHomes(village) && !Raids.underAlarm(village)
            && !Market.hungry(village) && plan != Leader.Plan.FAMINE && plan != Leader.Plan.SHORT;
    }

    /** The gang seen to, as its folk go about their work: called out of a morning, let go when it isn't wanted. */
    static void look(ServerLevel level, UUID village) {
        long now = level.getGameTime();
        Long last = LOOKED.get(village);
        if (last != null && now >= last && now - last < LOOK) return;
        LOOKED.put(village, now);
        Map<UUID, Long> mine = ON.get(village);
        long t = Math.floorMod(level.getDayTime(), 24000L);
        boolean day = t < LoneTrees.DUSK;
        if (!day || !wanted(village)) {
            if (mine != null && !mine.isEmpty()) LOG.info("[MCA-GANG] {}: the timber gang back to their own trades ({})", Villages.name(village), day ? "not wanted now" : "the light going");
            ON.remove(village);
            return;
        }
        List<AssistantEntity> folk = Villages.folkOf(village);
        if (mine != null) mine.keySet().removeIf(u -> {
            for (AssistantEntity a : folk) if (a.getUUID().equals(u)) return !(a instanceof VillageFolkEntity f) || !may(village, f);
            return true;
        });
        if (t >= LAST_CALL) return;
        Villages.Village v = Villages.get(village);
        if (v == null) return;
        PASSED_OVER.values().removeIf(till -> now >= till);
        int most = Math.max(2, Villages.headcount(village) / 8);
        int days = Villages.stock(level, v.centre(), Villages.Task.FOOD, Villages.storesRadius(village)) / Math.max(1, Villages.headcount(village) * EconomyEra.FOOD_A_DAY);
        Map<AssistantEntity.StationTask, int[]> spare = new java.util.EnumMap<>(AssistantEntity.StationTask.class);
        int sent = 0;
        while (out(village) < most) {
            VillageFolkEntity best = null;
            double bestScore = -Double.MAX_VALUE;
            for (AssistantEntity a : folk) {
                if (!(a instanceof VillageFolkEntity f) || is(f) || PASSED_OVER.containsKey(f.getUUID()) || !may(village, f) || !free(f)) continue;
                AssistantEntity.StationTask trade = f.stationTask();
                if ((!f.workedOut() || feeds(trade)) && left(spare, folk, trade, days) <= 0) continue;     // (a hand that brings in food goes by the larder, whatever its field is at)
                double s = f.tradeLevel(AssistantEntity.StationTask.WOOD) * 3 + (f.workedOut() ? 25 : 0) + (f.countCarried(x -> x.getItem() instanceof AxeItem) > 0 ? 15 : 0)
                    + Math.min(12, Math.sqrt(f.workZone() == null || f.villageCentre() == null ? 0 : f.workZone().center().distSqr(f.villageCentre())) / 16)
                    - f.tradeLevel(trade);
                if (s > bestScore) { bestScore = s; best = f; }
            }
            if (best == null) break;
            if (spare.containsKey(best.stationTask())) spare.get(best.stationTask())[0]--;
            ON.computeIfAbsent(village, k -> new ConcurrentHashMap<>()).put(best.getUUID(), now);
            sent++;
            LOG.info("[MCA-GANG] {}: {} ({}) out for timber ({} of {}, {} days' food put by)", Villages.name(village), best.displayNameCap(), best.stationTask().label, out(village), most, days);
        }
        long today = level.getDayTime() / 24000L;
        if (sent > 1 && !Long.valueOf(today).equals(TOLD.put(village, today)))
            Villages.tell(village, today, FolkTalk.cap(JobMarket.words(out(village))) + " hands left their own work and went out for timber: there are folk in tents and the stores are bare of logs");
    }

    private static boolean feeds(AssistantEntity.StationTask trade) {
        return trade == AssistantEntity.StationTask.FARM || trade == AssistantEntity.StationTask.FISH;
    }

    /** How many more of this trade may go: none of it but the hands that bring in food, and those by how much there is put by. */
    private static int left(Map<AssistantEntity.StationTask, int[]> spare, List<AssistantEntity> folk, AssistantEntity.StationTask trade, int days) {
        return spare.computeIfAbsent(trade, k -> {
            if (k == AssistantEntity.StationTask.NONE) return new int[]{ Integer.MAX_VALUE };
            if (!feeds(k)) return new int[]{ 0 };
            int have = 0, gone = 0;
            for (AssistantEntity a : folk) if (a.stationTask() == k && !a.isBaby()) { have++; if (is(a)) gone++; }
            return new int[]{ com.jrpetty.mcassistant.village.VillageMath.fieldsCanSpare(have, days) - gone };
        })[0];
    }

    /** May this one be of the gang at all: a grown hand of the town's own, on no post it leans on. */
    private static boolean may(UUID village, VillageFolkEntity f) {
        if (!f.isAlive() || f.isBaby() || f.isHired() || Visitors.is(f) || Health.laidUp(f) || HomeBuilders.is(f)) return false;
        if (f.trip() != null || f.expedition() != null || Nether.away(f) || Fleet.out(f) || f.companionPlayer() != null) return false;
        if (Enterprise.employerOf(village, f) != null || School.teaching(f) || Orders.elderOf(village) == f) return false;
        if (f.ageYears() > VillageFolkEntity.OLD_AT || Villages.holdsTheLead(village, f.getUUID(), f.level().getGameTime())) return false;
        return switch (f.stationTask()) {
            case FARM, FISH, NONE -> true;
            case RANCH, SMELT, HUNT, BEEKEEP -> f.workedOut();
            default -> false;
        };
    }

    /** At hand to be called now: on its shift, not at the town's works, not in talk. */
    private static boolean free(VillageFolkEntity f) {
        return f.onShift() && !f.offWorkNow() && !f.isSleeping() && !TownJobs.busy(f) && f.talkPartner() == null && !Assemblies.attending(f);
    }

    /** Tests: why there is a gang out, or none: what is asked of the town, and of each of its folk. */
    public static String whyForTests(ServerLevel level, UUID village) {
        StringBuilder sb = new StringBuilder("plan " + Leader.plan(village) + ", homes wait on timber " + Villages.timberForHomes(village) + ", alarm " + Raids.underAlarm(village)
            + ", hungry " + Market.hungry(village) + ", folk " + Villages.headcount(village) + ", food "
            + Villages.stock(level, Villages.get(village).centre(), Villages.Task.FOOD, Villages.storesRadius(village)) + ", time " + level.getDayTime() % 24000L + ":");
        for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity f)
            sb.append(' ').append(f.displayNameCap()).append(is(f) ? "=on" : !may(village, f) ? "=may not" : !free(f) ? "=not free" : PASSED_OVER.containsKey(f.getUUID()) ? "=passed over" : "=could");
        return sb.toString();
    }

    /** What one on the round of the trees is doing, for whoever asks; null if it isn't on one. */
    @Nullable
    static String doing(VillageFolkEntity f) {
        BlockPos tree = f.oddTree();
        if (tree == null) return null;
        int logs = f.countCarried(s -> s.is(net.minecraft.tags.ItemTags.LOGS));
        String load = logs == 0 ? "" : ", " + logs + (logs == 1 ? " log" : " logs") + " so far";
        return (is(f) ? "Out with the timber gang" : "Going round the odd trees for timber") + load;
    }

    /** What it says as it leaves its own work for the trees. */
    static String off(VillageFolkEntity f) {
        String trade = f.stationTask() == AssistantEntity.StationTask.FISH ? "fish" : f.stationTask() == AssistantEntity.StationTask.FARM ? "field" : "rest of it";
        return FolkTalk.pick(f.getRandom(),
            "Timber today. The " + trade + " will keep.",
            "There's folk in tents and no logs. I'm off to the trees.",
            "I've an axe and a morning. That's a roof for somebody.",
            "Put me down for timber. We've food enough for the week.",
            "You can't roof a house with carrots. Timber it is.",
            "Off out with the axe. Mind the " + trade + " for me.",
            "They want logs. I'll be back with some.");
    }
}
