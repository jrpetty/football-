package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [lifefix] Market day at the town's market place (MarketPlace): a keeper behind every stall, and the town going round them.
 * Filmed in a real town of forty, the covered market stood open a whole market morning with nobody behind its counters and
 * one folk wandering in: the shoppers were sent to the middle of the square, a neighbour's blanket stall was the only kind
 * anybody kept, and the keeper's place inside a stall was walled in by its own barrels.
 * <ul>
 * <li><b>The stallholders.</b> From the market's opening to its close each stall a neighbour has not taken for its own
 *     blanket stall (Stalls) is kept by one of the town's folk: the hand whose trade is the stall's (the farmer at the
 *     greengrocer's, the fisher at the fishmonger's, the smith at the ironmonger's) where one can be spared, else a folk with
 *     its time its own. It steps in over the stall's low crate, stands behind the counter facing the aisle with the stall's
 *     goods out on its barrels (MarketPlace.dress), calls them now and then, and hands them over when somebody buys
 *     (Market.folkBuys: out of the stores at the town's price, the buyer's own coin into the market's till). At the close it
 *     goes back to its day. A few in five of the town at most, so the town's work goes on.</li>
 * <li><b>The shoppers.</b> Market day is the day's event: a folk on its break or with its time its own goes round the
 *     stalls, two or three of them, a look at each, and buys at one out of its own purse if it sees something it wants at a
 *     price it thinks fair (in the commons and barter, a share or a swap: Barter.atMarket).</li>
 * </ul>
 * Each is held to it (VillageFolkEntity.aiStep: {@link #hold}) till the market closes or something that matters more comes:
 * the bell, a threat, its work called (a shopper's break over), sleep.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class MarketDay {

    private MarketDay() {}

    /** A keeper at its stall: the town, the stall (its index in the drawing), the day, its walk. */
    static final class Keep {
        final UUID village;
        final int stall;
        final long day;
        int walked = -1000, since, calledAt, near = -1;
        boolean in;

        Keep(UUID village, int stall, long day, int now) {
            this.village = village;
            this.stall = stall;
            this.day = day;
            this.since = now;
            this.calledAt = now;
        }
    }

    /** A shopper's round of the stalls: where it stands at each, which leg it buys on, its clock. */
    static final class Round {
        final UUID village;
        final long day;
        final List<BlockPos> fronts = new ArrayList<>();
        final List<Integer> stalls = new ArrayList<>();
        final boolean onBreak;
        final int until;
        int leg, buyLeg, pauseUntil, walked = -1000, legStart;
        boolean bought;

        Round(UUID village, long day, boolean onBreak, int until, int now) {
            this.village = village;
            this.day = day;
            this.onBreak = onBreak;
            this.until = until;
            this.legStart = now;
        }
    }

    private static final Map<UUID, Keep> KEEPING = new ConcurrentHashMap<>();
    private static final Map<UUID, Round> ROUNDS = new ConcurrentHashMap<>();
    /** The day each folk last went round the market (once a market day). */
    private static final Map<UUID, Long> WENT = new ConcurrentHashMap<>();
    /** Shoppers who went round the market today, by town: {day, count, bought}. */
    private static final Map<UUID, long[]> TODAY = new ConcurrentHashMap<>();

    public static void resetForTests() {
        KEEPING.clear();
        ROUNDS.clear();
        WENT.clear();
        TODAY.clear();
    }

    /** At most this share of the town's grown folk keeps a stall (one in five), and never fewer than three stalls kept. */
    static final int KEEP_SHARE = 5, KEEP_FEWEST = 3;
    /** How far a keeper is fetched from (blocks). */
    static final int FETCH = 128;
    /** The trades that keep to their own posts on market day: the watch, the counters, the bank, those out of town. */
    static final Set<String> KEPT_AT_POST = Set.of("GUARD", "SHOP", "BANK", "SCOUT", "CAVE", "FERRY", "STORE", "COOK", "NETHER", "DIVER",
        "EMERALD", "HEAL");

    // ------------------------------------------------------------------ what it says

    /** The stall's trade and the trades of the town's folk that keep it best. */
    static Set<String> tradesFor(String stall) {
        return switch (stall) {
            case "Greengrocer", "Fruiterer", "Miller", "Flowers" -> Set.of("FARM", "BEEKEEP");
            case "Baker" -> Set.of("FARM", "COOK");
            case "Fishmonger" -> Set.of("FISH");
            case "Butcher" -> Set.of("HUNT", "RANCH");
            case "Dairy", "Cheesemonger" -> Set.of("RANCH");
            case "Ironmonger" -> Set.of("SMITH", "SMELT");
            case "Weaver" -> Set.of("TAILOR", "RANCH");
            case "Potter" -> Set.of("SMELT");
            case "Cooper", "Toymaker" -> Set.of("WOOD");
            case "Herbalist" -> Set.of("BREW", "BEEKEEP");
            case "Chandler" -> Set.of("BEEKEEP", "BREW");
            default -> Set.of();
        };
    }

    static final String[] CALLS = {
        "All the town's own, this.", "Have a look. Looking's free.", "Same as the counter. Less of a walk.", "Fresh in this morning.",
        "Ask if you want a closer look.", "Plenty left. For now.", "Not dearer than last week. Not cheaper either." };
    static final String[] HANDED = {
        "There you go.", "Mind how you carry it.", "Right you are.", "One less to pack away tonight.", "Pleasure.", "Back next week, same place." };
    static final String[] LOOKS = {
        "What's this one going for?", "Not bad. Not cheap, either.", "I'll think about it.", "Same as last week, then.", "Busy today.",
        "Is that the last of it?", "I'll come back for that." };

    // ------------------------------------------------------------------ the round of each town

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        if (e.getServer().getTickCount() % 20 != 13) return;
        ServerLevel level = e.getServer().overworld();
        com.jrpetty.mcassistant.Guard.run("market day", () -> {
            for (Villages.Village v : Villages.every()) if (Arrived.at(level, v.centre())) round(level, v);
        });
    }

    /** Once a second for each town: the market open, every stall without a keeper given one; shut, its keepers let go. */
    static void round(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        long day = level.getDayTime() / 24000L;
        List<MarketPlace.Stall> stalls = MarketPlace.stalls(id);
        if (!Square.marketOpen(level, id) || stalls.isEmpty()) {
            KEEPING.values().removeIf(k -> k.village.equals(id));
            return;
        }
        Map<Integer, UUID> kept = new HashMap<>();
        for (Map.Entry<UUID, Keep> e : KEEPING.entrySet()) if (e.getValue().village.equals(id) && e.getValue().day == day) kept.put(e.getValue().stall, e.getKey());
        int adults = 0;
        for (AssistantEntity a : Villages.folkOf(id)) if (!a.isBaby()) adults++;
        int most = Math.max(KEEP_FEWEST, adults / KEEP_SHARE);
        for (MarketPlace.Stall st : stalls) {
            if (kept.size() >= most) break;
            if (kept.containsKey(st.index()) || neighbourHas(id, st)) continue;
            VillageFolkEntity f = pick(level, v, st);
            if (f == null) continue;
            KEEPING.put(f.getUUID(), new Keep(id, st.index(), day, f.tickCount));
            kept.put(st.index(), f.getUUID());
            f.clearQueue();                                              // its trade's next job waits for the close
            f.brain("off to keep the " + st.trade().toLowerCase(java.util.Locale.ROOT) + "'s stall at the market");
        }
    }

    /** Is a neighbour's blanket stall on this counter today (Stalls: its own goods, its own keeper)? */
    static boolean neighbourHas(UUID village, MarketPlace.Stall st) {
        for (Stalls.Stall s : Stalls.of(village)) if (s.at.equals(st.counter())) return true;
        return false;
    }

    /** The folk to keep this stall: its trade's hand where one can be spared, else one with its time on its hands; nearest. */
    @Nullable
    static VillageFolkEntity pick(ServerLevel level, Villages.Village v, MarketPlace.Stall st) {
        Set<String> trades = tradesFor(st.trade());
        VillageFolkEntity best = null;
        double bestScore = -Double.MAX_VALUE;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || !free(f, level) || KEEPING.containsKey(f.getUUID())) continue;
            String task = f.stationTask().name();
            if (KEPT_AT_POST.contains(task) && !trades.contains(task)) continue;
            double d = Math.sqrt(f.blockPosition().distSqr(st.keeper()));
            if (d > FETCH || f.getY() < st.keeper().getY() - 12) continue;     // down the mine, or out of town
            double score = -d / 4.0;
            if (trades.contains(task)) score += 100;
            if (WeekendLife.free(f)) score += 40;
            if (Busywork.spare(f)) score += 30;
            if (f.workedOut()) score += 20;
            if (score > bestScore) { bestScore = score; best = f; }
        }
        return best;
    }

    /** Free to be called to the market: grown, awake, its own, at nothing the town has it at and not out on its own errand. */
    static boolean free(VillageFolkEntity f, ServerLevel level) {
        if (!f.isAlive() || f.isBaby() || f.isSleeping() || f.isPassenger() || f.isShowcase() || f.isNoAi() || f.ownerId() == null) return false;
        if (f.getTarget() != null || f.isHired() || f.talkPartner() != null || f.companionPlayer() != null || f.guidePlayer() != null) return false;
        if (f.trip() != null || f.expedition() != null || Visitors.is(f) || Health.laidUp(f) || Transport.aboard(f)) return false;
        if (Assemblies.attending(f) || TownJobs.busy(f) || TownCalendar.busy(f) || Culture.busy(f) || Seating.sitting(f) || ROUNDS.containsKey(f.getUUID())) return false;
        return Stalls.at(f.ownerId(), f.getUUID()) == null;                 // not at its own blanket stall
    }

    // ------------------------------------------------------------------ held to it

    /**
     * Every tick, early in its day (VillageFolkEntity.aiStep): a keeper to its stall and behind its counter, a shopper on
     * round the stalls. True while it is about it, and the rest of its tick is skipped.
     */
    public static boolean hold(VillageFolkEntity f) {
        if (!(f.level() instanceof ServerLevel level)) return false;
        Keep k = KEEPING.get(f.getUUID());
        if (k != null) {
            if (keep(f, level, k)) return true;
            KEEPING.remove(f.getUUID(), k);
            letGo(f);
            return false;
        }
        Round r = ROUNDS.get(f.getUUID());
        if (r != null) {
            if (shop(f, level, r)) return true;
            ROUNDS.remove(f.getUUID(), r);
            return false;
        }
        return false;
    }

    /** Stood behind its counter this tick (VillageFolkEntity.isImmobile, travel: its legs and goals rest). */
    public static boolean heldStill(VillageFolkEntity f) {
        Keep k = KEEPING.get(f.getUUID());
        return k != null && k.in;
    }

    /** Keeping a stall of the market place now? */
    public static boolean keeping(VillageFolkEntity f) {
        return KEEPING.containsKey(f.getUUID());
    }

    /** Going round the stalls now? */
    public static boolean shopping(VillageFolkEntity f) {
        return ROUNDS.containsKey(f.getUUID());
    }

    /** Why it leaves the market now, or null: it stays. */
    @Nullable
    static String leave(VillageFolkEntity f, ServerLevel level, UUID village, long day) {
        if (!f.isAlive() || f.isSleeping() || f.isPassenger()) return "not about";
        if (f.getTarget() != null || f.hurtTime > 0) return "a threat";
        if (Raids.underAlarm(village)) return "the bell";
        if (level.getDayTime() / 24000L != day || !Square.marketOpen(level, village)) return "the close";
        if (f.companionPlayer() != null || f.guidePlayer() != null || f.isHired()) return "a player's";
        if ((f.tickCount + f.getId()) % 20 != 0) return null;
        if (Assemblies.attending(f) || TownCalendar.busy(f) || Health.laidUp(f)) return "the town's";
        return null;
    }

    private static boolean keep(VillageFolkEntity f, ServerLevel level, Keep k) {
        if (leave(f, level, k.village, k.day) != null) return false;
        MarketPlace.Stall st = stall(k.village, k.stall);
        if (st == null) return false;
        Vec3 spot = Vec3.atBottomCenterOf(st.keeper());
        float yaw = st.front().toYRot();
        double dx = spot.x - f.getX(), dz = spot.z - f.getZ(), flat = dx * dx + dz * dz;
        String trade = st.trade().toLowerCase(java.util.Locale.ROOT);
        if (!k.in) {
            f.hobbyNow = "on its way to keep the " + trade + "'s stall";
            f.lastLeisureTick = f.tickCount;
            if (flat <= 0.35 * 0.35 && Math.abs(spot.y - f.getY()) < 0.7) {
                f.getNavigation().stop();
                f.moveTo(spot.x, spot.y, spot.z, yaw, 0.0F);
                f.setYHeadRot(yaw);
                f.setYBodyRot(yaw);
                f.setDeltaMovement(Vec3.ZERO);
                k.in = true;
                k.calledAt = f.tickCount - 200;
                return true;
            }
            // In over the stall's low crate (its counter and its barrels are the other three sides): walked to the cell past the
            // crate, then the last steps straight on.
            Direction side = st.front().getClockWise();
            BlockPos entry = st.keeper().relative(side, -2);
            boolean close = flat <= 3.6 * 3.6 && Math.abs(spot.y - f.getY()) < 1.5;
            if (close) {
                // A walk stops a block or so short of where it was sent: the last steps straight in over the crate, and from the
                // stall's side after a few seconds of it, a step up and over (as a keeper climbs in behind its counter).
                if (k.near < 0) k.near = f.tickCount;
                if (f.tickCount - k.near > 100 && flat <= 2.6 * 2.6) {
                    f.getNavigation().stop();
                    f.moveTo(spot.x, spot.y, spot.z, yaw, 0.0F);
                    return true;
                }
                Seats.stepTo(f, spot);
            } else {
                k.near = -1;
                if (f.getNavigation().isDone() || f.tickCount - k.walked > 60) {
                    f.walkTo(entry, 0.9D);
                    k.walked = f.tickCount;
                }
            }
            return f.tickCount - k.since < 2400;                              // two minutes and not there: somebody else's
        }
        // Behind the counter.
        if (flat > 1.0) { k.in = false; return true; }                        // moved off it somehow: back in
        f.getNavigation().stop();
        if (flat > 1.0E-4) f.setPos(spot.x, spot.y, spot.z);
        f.setDeltaMovement(Vec3.ZERO);
        if (f.getPose() != Pose.STANDING) f.setPose(Pose.STANDING);
        f.setYBodyRot(yaw);
        f.hobbyNow = "keeping the " + trade + "'s stall";
        f.lastLeisureTick = f.tickCount;
        if (f.tickCount - k.calledAt > 500 + f.getRandom().nextInt(400)) {
            k.calledAt = f.tickCount;
            if (level.getNearestPlayer(f, 24.0) != null || !ROUNDS.isEmpty()) FolkTalk.speak(f, CALLS[f.getRandom().nextInt(CALLS.length)]);
        }
        return true;
    }

    /** Let go at the close: out from behind the counter, back to its day. */
    private static void letGo(VillageFolkEntity f) {
        f.hobbyNow = null;
        f.setDeltaMovement(Vec3.ZERO);
    }

    @Nullable
    static MarketPlace.Stall stall(UUID village, int index) {
        for (MarketPlace.Stall st : MarketPlace.stalls(village)) if (st.index() == index) return st;
        return null;
    }

    /** The keeper of this stall today, if it is behind its counter. */
    @Nullable
    static VillageFolkEntity keeperAt(ServerLevel level, UUID village, int stall) {
        for (Map.Entry<UUID, Keep> e : KEEPING.entrySet()) {
            Keep k = e.getValue();
            if (k.village.equals(village) && k.stall == stall && k.in && level.getEntity(e.getKey()) instanceof VillageFolkEntity f) return f;
        }
        return null;
    }

    // ------------------------------------------------------------------ the shoppers

    /**
     * Market day, its break or its own time (VillageFolkEntity.resting, socialise): round the market place's stalls, once a
     * market day. True if it is going (or is on its way round).
     */
    public static boolean browse(VillageFolkEntity f, ServerLevel level) {
        if (ROUNDS.containsKey(f.getUUID())) return true;
        UUID id = f.ownerId();
        if (id == null || f.isBaby() || KEEPING.containsKey(f.getUUID()) || !Square.marketOpen(level, id)) return false;
        List<MarketPlace.Stall> stalls = MarketPlace.stalls(id);
        long day = level.getDayTime() / 24000L;
        if (stalls.isEmpty() || Long.valueOf(day).equals(WENT.get(f.getUUID())) || !free(f, level) || level.isRaining() && !covered(id)) return false;
        if (Villages.ageOf(id).ordinal() < Villages.Age.STONE.ordinal()) return false;
        WENT.put(f.getUUID(), day);
        RandomSource r = f.getRandom();
        boolean onBreak = f.onItsBreak();
        int length = onBreak ? (int) Math.max(600L, f.breakLength()) : 1500 + r.nextInt(900);
        Round rd = new Round(id, day, onBreak, f.tickCount + length, f.tickCount);
        List<MarketPlace.Stall> pool = new ArrayList<>(stalls);
        java.util.Collections.shuffle(pool, new java.util.Random(f.getUUID().getLeastSignificantBits() ^ day));
        int n = Math.min(pool.size(), 2 + r.nextInt(2));
        for (int i = 0; i < n; i++) {
            MarketPlace.Stall st = pool.get(i);
            rd.stalls.add(st.index());
            rd.fronts.add(st.counter().relative(st.front()).relative(st.front().getClockWise(), r.nextInt(3) - 1));
        }
        rd.buyLeg = r.nextInt(n);
        ROUNDS.put(f.getUUID(), rd);
        long[] t = TODAY.computeIfAbsent(id, k -> new long[3]);
        if (t[0] != day) { t[0] = day; t[1] = 0; t[2] = 0; }
        t[1]++;
        f.brain("off round the market");
        return true;
    }

    private static boolean covered(UUID village) {
        MarketPlace.Site s = MarketPlace.site(village);
        return s != null && (s.layout() == MarketPlace.Layout.COVERED || s.layout() == MarketPlace.Layout.HALL);
    }

    private static boolean shop(VillageFolkEntity f, ServerLevel level, Round rd) {
        if (leave(f, level, rd.village, rd.day) != null || f.tickCount > rd.until) return false;
        if (rd.onBreak && !f.onItsBreak() && f.onShift()) return false;          // back to work
        if (rd.leg >= rd.fronts.size()) return false;
        f.hobbyNow = "round the market";
        f.lastLeisureTick = f.tickCount;
        if (f.tickCount < rd.pauseUntil) {
            f.getNavigation().stop();
            return true;
        }
        BlockPos to = rd.fronts.get(rd.leg);
        double d = f.position().distanceToSqr(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
        if (d > 1.6 * 1.6 && f.tickCount - rd.legStart < 600) {
            if (f.getNavigation().isDone() || f.tickCount - rd.walked > 60) {
                f.walkTo(to, 0.7D);
                rd.walked = f.tickCount;
            }
            return true;
        }
        // At a stall: a look, and maybe something bought.
        MarketPlace.Stall st = stall(rd.village, rd.stalls.get(rd.leg));
        if (st != null) f.getLookControl().setLookAt(st.counter().getX() + 0.5, st.counter().getY() + 1.2, st.counter().getZ() + 0.5);
        RandomSource r = f.getRandom();
        rd.pauseUntil = f.tickCount + 80 + r.nextInt(100);
        Villages.Village v = Villages.get(rd.village);
        if (rd.leg == rd.buyLeg && !rd.bought && v != null && !Confidence.holdsBack(f, Confidence.Spend.MARKET) && !TaxBook.holdsBack(f)) {
            rd.bought = true;
            String got = EconomyEra.market(rd.village) ? Market.folkBuys(level, v, f) : Barter.atMarket(level, v, f);
            if (got != null) {
                long[] t = TODAY.get(rd.village);
                if (t != null && t[0] == rd.day) t[2]++;
                VillageFolkEntity keeper = st == null ? null : keeperAt(level, rd.village, st.index());
                if (keeper != null) {
                    FolkAction.play(keeper, FolkAction.Act.HAND_OVER, 40);
                    if (EconomyEra.market(rd.village)) FolkAction.mark(keeper, FolkAction.Mark.COIN);
                    keeper.sayLater(HANDED[r.nextInt(HANDED.length)], 30);
                    Friends.chatted(f, keeper, 1);
                }
                FolkTalk.speak(f, EconomyEra.market(rd.village) ? "Some " + got + ". " + (r.nextBoolean() ? "That'll do." : "Fair enough.")
                    : Barter.marketWords(r, rd.village, got));
                f.persona().remember(rd.day, "I bought " + got + " at the market", 1);
            }
        } else if (r.nextInt(3) == 0) {
            FolkTalk.speak(f, LOOKS[r.nextInt(LOOKS.length)]);
        }
        rd.leg++;
        rd.legStart = f.tickCount;
        rd.walked = -1000;
        return true;
    }

    // ------------------------------------------------------------------ the tests and the log

    /** Today's market: keepers behind their counters, keepers on their way, shoppers going round now, went round today, bought. */
    public static int[] census(ServerLevel level, UUID village) {
        int in = 0, coming = 0, round = 0;
        long day = level.getDayTime() / 24000L;
        for (Keep k : KEEPING.values()) if (k.village.equals(village) && k.day == day) { if (k.in) in++; else coming++; }
        for (Round rd : ROUNDS.values()) if (rd.village.equals(village) && rd.day == day) round++;
        long[] t = TODAY.get(village);
        boolean today = t != null && t[0] == day;
        return new int[]{ in, coming, round, today ? (int) t[1] : 0, today ? (int) t[2] : 0 };
    }

    /** Tests: each keeper, its stall, behind its counter or how far off, what it is about. */
    public static List<String> keepersForTests(ServerLevel level, UUID village) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<UUID, Keep> e : KEEPING.entrySet()) {
            Keep k = e.getValue();
            MarketPlace.Stall st = stall(village, k.stall);
            if (!k.village.equals(village) || st == null || !(level.getEntity(e.getKey()) instanceof VillageFolkEntity f)) continue;
            out.add(f.displayNameCap() + " at stall " + k.stall + (k.in ? " in" : String.format(java.util.Locale.ROOT, " %.1f off, at %s, nav %s", Math.sqrt(f.position()
                .distanceToSqr(Vec3.atBottomCenterOf(st.keeper()))), f.blockPosition().toShortString(), f.getNavigation().isDone() ? "done" : "going"))
                + " (spot " + st.keeper().toShortString() + ", facing " + st.front() + ")");
        }
        return out;
    }

    /** Tests: the town's round now (keepers called). */
    public static void roundForTests(ServerLevel level, Villages.Village v) {
        round(level, v);
    }

    /** Tests: this folk round the market now, as on its break (true if it went). */
    public static boolean browseForTests(VillageFolkEntity f) {
        WENT.remove(f.getUUID());
        return f.level() instanceof ServerLevel level && browse(f, level);
    }
}
