package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.AssistantConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [defence] The muster at the square. When the bell rings (a raid, a raiding party sighted, monsters inside the wall,
 * an enemy on the approach), every citizen who is not of the watch drops what it is doing, gets up out of bed if it
 * was asleep, and runs to the village square: the children and the frail into the middle first, the rest close round
 * them, and there they wait till the bell stops. Folk far out (in the fields, the woods, a mine) come in through the
 * nearest gate, or shelter where they are if something is between them and the square; nobody goes back to work.
 *
 * <p>The watch rings them round: as many guards as the ring wants (one every four blocks of it, three at least and a
 * dozen at most) stand evenly round the gathered folk facing out, the captain on the side the trouble comes from,
 * calling out; each steps out to meet whatever comes at the square and back to its place once it is down. Guards past
 * what the ring wants go up on the walls with bows (the gatehouse towers and the walkway, Raids.postFor), as before;
 * the town's iron golems take places in the ring between the guards.
 *
 * <p>At the all-clear the folk go back to what they were doing (or to bed), the golems to their posts, and the night
 * goes into the town's history as before, with the muster in it. The old way (everybody indoors, every guard on the
 * walls) is kept behind a switch (AssistantConfig raidMusterAtSquare).
 */
public final class Muster {

    private Muster() {}

    /** One block of ring for each guard it wants; its least and most. */
    static final double PER_GUARD = 4.0;
    static final int RING_LEAST = 3, RING_MOST = 12;
    /** How near the square a monster has to come before a guard of the ring steps out to it. */
    static final double STEP_OUT = 7.0;
    /** How many looks a child stands at the edge of the crowd before it is lifted through to its place. */
    static final int LIFT_AFTER = 20;
    /** How many points round the ring are looked at for level ground when the place is chosen. */
    static final int RING_LOOKS = 24;
    /** How many looks (a second each) a guard of the ring comes no nearer its mark before it is let through to it, and
     *  how near it must be by then (blocks). */
    static final int STUCK_LOOKS = 4;
    static final double LET_THROUGH = 7.0;
    /** How near its mark a guard of the ring stands (blocks). */
    static final double PLACED = 0.3;

    /**
     * [wpa] A player joins the town's army in the field (the Town Hall's Duties tab, the war room, the Captain): a citizen
     * as a volunteer, anybody else as a sword for hire out of the treasury (Campaigns.join). The one way in for the
     * button and the old command alike. Returns what was said.
     */
    public static String playerJoins(ServerLevel level, Villages.Village v, net.minecraft.server.level.ServerPlayer p) {
        return Campaigns.join(level, v, p, com.jrpetty.mcassistant.village.Ledger.citizen(v.id(), p.getUUID()), HIRE);
    }

    /** [wpa] What a sword for hire is paid out of the treasury. */
    public static final int HIRE = 10;

    /** A town's muster: where, how big, and who stands where. */
    static final class Gathering {
        final BlockPos at;
        final double inner, ring;
        final long since;
        final Map<UUID, BlockPos> spots = new HashMap<>();
        final List<BlockPos> free = new ArrayList<>();
        final Set<UUID> golems = new HashSet<>();
        final Set<UUID> sheltering = new HashSet<>();
        final Map<UUID, Integer> stuck = new HashMap<>();
        /** How many looks each child has stood at the edge of the crowd, short of its place. */
        final Map<UUID, Integer> atEdge = new HashMap<>();
        long lastCall = -100000L;
        /** The middle places still kept for the children and the frail on their way. */
        int kept;
        /** The ring's turn for so many guards (and the way trouble comes): so every mark falls where a guard can stand. */
        final Map<Integer, Double> turn = new HashMap<>();
        /** Each guard's mark, worked out once a bell (by its place in the ring, of so many, the way trouble comes). */
        final Map<Long, BlockPos> marks = new HashMap<>();
        /** Each guard of the ring on its way: the nearest it has come to its mark, and the looks since it came nearer. */
        final Map<UUID, double[]> progress = new HashMap<>();

        Gathering(BlockPos at, double inner, double ring, long since) {
            this.at = at;
            this.inner = inner;
            this.ring = ring;
            this.since = since;
        }
    }

    private static final Map<UUID, Gathering> NOW = new ConcurrentHashMap<>();
    private static volatile Boolean wayForTests;

    public static void resetForTests() {
        NOW.clear();
        wayForTests = null;
    }

    /** Tests: the muster (true) or the old way (false), whatever the config says; null to go by it again. */
    public static void forTests(@Nullable Boolean muster) {
        wayForTests = muster;
    }

    /** Does the town muster at the square when the bell rings (rather than the old way)? */
    public static boolean on() {
        Boolean t = wayForTests;
        return t != null ? t : AssistantConfig.raidMuster();
    }

    /** Is the muster called in this town now? */
    public static boolean called(@Nullable UUID village) {
        return village != null && on() && Raids.underAlarm(village);
    }

    // ------------------------------------------------------------------ the bell

    /** The bell has just been rung (Raids.raise): the place worked out, and everybody up and out. */
    public static void raised(ServerLevel level, Villages.Village v) {
        if (!on()) return;
        Gathering g = gathering(level, v);
        if (g == null) return;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || f.stationTask() == AssistantEntity.StationTask.GUARD || MineWorks.below(f)) continue;   // [climb87] unheard down a mine
            if (f.isSleeping()) f.stopSleeping();
            if (f.peekJob() != null) f.clearQueue();
        }
        TownHall.militiaCalled(level, v, g.at);                           // [wpa] the players in the militia told, the arrow on the square
    }

    /** The town's muster, worked out once a bell. */
    @Nullable
    static Gathering gathering(ServerLevel level, Villages.Village v) {
        Gathering g = NOW.get(v.id());
        if (g != null) return g;
        int folk = 0;
        for (AssistantEntity a : Villages.folkOf(v.id())) if (a.stationTask() != AssistantEntity.StationTask.GUARD) folk++;
        double inner = 1.2 + 0.55 * Math.sqrt(Math.max(1, folk));
        BlockPos at = place(level, v, inner);
        if (at == null) return null;
        g = new Gathering(at, inner, inner + 2.5, level.getGameTime());
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (a instanceof VillageFolkEntity f && f.stationTask() != AssistantEntity.StationTask.GUARD && (f.isBaby() || Neighbourly.frail(f))) g.kept++;
        }
        // The places in the crowd, the middle first: close together, a little over a block apart.
        g.free.add(at);
        for (double r = 1.2; r <= inner + 0.6; r += 1.1) {
            int n = Math.max(6, (int) (2 * Math.PI * r / 1.1));
            for (int i = 0; i < n; i++) {
                double ang = 2 * Math.PI * i / n + r;
                BlockPos col = BlockPos.containing(at.getX() + 0.5 + r * Math.cos(ang), at.getY(), at.getZ() + 0.5 + r * Math.sin(ang));
                BlockPos p = Assemblies.standable(level, col, at.getY());
                if (p != null && !g.free.contains(p)) g.free.add(p);
            }
        }
        NOW.put(v.id(), g);
        return g;
    }

    /**
     * Where on the square the town gathers: the open ground before the board (the courtyard) if the town has one,
     * else by the heart; of the spots near that, the one with the most room round it to stand on.
     */
    @Nullable
    static BlockPos place(ServerLevel level, Villages.Village v, double inner) {
        BlockPos heart = v.centre();
        BlockPos want = heart;
        int[] court = Villages.courtRect(v.id());
        if (court != null) want = new BlockPos((court[0] + court[1]) / 2, heart.getY(), (court[2] + court[3]) / 2);
        int reach = (int) Math.ceil(inner + 1);
        // The ring stands round the crowd: its whole circle wants level ground clear of the heart's stall and the
        // board, or a guard's mark falls on a block it cannot stand on and the ring stands lopsided.
        double ringR = inner + 2.5;
        BlockPos best = null;
        int bestScore = Integer.MIN_VALUE;
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -8; dz <= 8; dz++) {
                BlockPos col = want.offset(dx, 0, dz);
                // The crowd on the square, inside its wall's line (the ring round it may stand out on the street).
                if (Math.max(Math.abs(col.getX() - heart.getX()), Math.abs(col.getZ() - heart.getZ())) > com.jrpetty.mcassistant.village.TownPlan.PLAZA - reach - 1) continue;
                BlockPos c = Assemblies.standable(level, col, heart.getY());
                if (c == null) continue;
                int room = 0, all = 0;
                for (int x = -reach; x <= reach; x++) {
                    for (int z = -reach; z <= reach; z++) {
                        if (x * x + z * z > reach * reach) continue;
                        all++;
                        BlockPos p = Assemblies.standable(level, c.offset(x, 0, z), c.getY());
                        if (p != null && Math.abs(p.getY() - c.getY()) <= 1) room++;
                    }
                }
                int ringRoom = 0;
                for (int i = 0; i < RING_LOOKS; i++) {
                    double a = 2 * Math.PI * i / RING_LOOKS;
                    BlockPos p = Assemblies.standable(level, BlockPos.containing(c.getX() + 0.5 + ringR * Math.cos(a), c.getY(), c.getZ() + 0.5 + ringR * Math.sin(a)), c.getY());
                    if (p != null && p.getY() == c.getY()) ringRoom++;
                }
                int score = room * 4 + ringRoom * 8 - (Math.abs(dx) + Math.abs(dz));
                if (score > bestScore) { bestScore = score; best = c; }
                if (room == all && ringRoom == RING_LOOKS && dx == 0 && dz == 0) return c;
            }
        }
        if (best != null) return best;
        return Assemblies.standable(level, heart, heart.getY());
    }

    // ------------------------------------------------------------------ the folk

    /**
     * A folk's part when the bell rings (VillageFolkEntity.bedtime): up, and to its place in the crowd on the square;
     * there it waits. False if the town is not mustering (the old way: indoors), or this one is of the watch.
     */
    public static boolean gather(VillageFolkEntity f) {
        UUID id = f.ownerId();
        if (!called(id) || f.stationTask() == AssistantEntity.StationTask.GUARD || f.isHired()) return false;
        if (!(f.level() instanceof ServerLevel level)) return false;
        Villages.Village v = Villages.get(id);
        if (v == null) return false;
        Gathering g = gathering(level, v);
        if (g == null) return false;
        if (f.isSleeping()) f.stopSleeping();
        if (WatchClears.fromCreeper(f, level, true)) return true;        // [creeper86] running from one: not back into the crowd
        BlockPos spot = spotFor(g, f);
        double dx = f.getX() - (spot.getX() + 0.5), dz = f.getZ() - (spot.getZ() + 0.5);
        double d2 = dx * dx + dz * dz;
        // Far out with the trouble between it and the square: it shelters where it is (indoors, if it can).
        if (d2 > 40 * 40 && (g.sheltering.contains(f.getUUID()) || threatNear(level, f, 10.0))) {
            g.sheltering.add(f.getUUID());
            return Raids.shelter(f);
        }
        // A child or one of the frail come late to a crowd already close round its place in the middle: the grown
        // folk lift it through to it, as anybody would (it cannot shoulder its way in).
        if (d2 > 2.0 && (f.isBaby() || Neighbourly.frail(f)) && d2 <= (g.inner + 2.5) * (g.inner + 2.5)) {
            int at = g.atEdge.merge(f.getUUID(), 1, Integer::sum);
            if (at >= LIFT_AFTER && Blink.mayJump(f, "muster: lifted through the crowd")) {   // [tp43] in sight it waits at the edge
                f.getNavigation().stop();
                f.teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
                g.atEdge.remove(f.getUUID());
                return true;
            }
        }
        if (d2 > 2.0) {
            if (f.getNavigation().isDone() || f.tickCount % 20 == 0) {
                boolean going = f.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, f.isBaby() ? 1.4D : 1.3D);
                // No way there (cut off, or out in a mine): it shelters where it is rather than stand in the open.
                if (!going && d2 > 12 * 12) {
                    int n = g.stuck.merge(f.getUUID(), 1, Integer::sum);
                    if (n >= 3) g.sheltering.add(f.getUUID());
                }
            }
            if (d2 > 30 * 30) f.setSprinting(true);
        } else {
            f.getNavigation().stop();
            f.setSprinting(false);
            f.getLookControl().setLookAt(g.at.getX() + 0.5, f.getEyeY(), g.at.getZ() + 0.5);
        }
        return true;
    }

    /**
     * Between its looks (the folk think once in five seconds), the muster holds a folk of the town (VillageFolkEntity
     * aiStep, before the day's errands): nothing else of its day (a meal, the assembly, a neighbour's call, indoors at
     * the sight of a monster with the ring round it) takes it out of its place in the crowd. Its place is looked to
     * twice a second; a folk sheltering where it is, or laid up, is left to that. [creeper86] And a creeper near breaks the
     * crowd up: everybody by it runs for cover (WatchClears.takeCover), and comes back once it is dead.
     */
    public static boolean hold(VillageFolkEntity f) {
        UUID id = f.ownerId();
        if (!called(id) || f.stationTask() == AssistantEntity.StationTask.GUARD || f.isHired() || Health.laidUp(f)) return false;
        Gathering g = NOW.get(id);
        boolean look = (f.tickCount + f.getId()) % 10 == 0;
        if (f.level() instanceof ServerLevel level && WatchClears.fromCreeper(f, level, look)) return false;
        if (!look) return g != null && !g.sheltering.contains(f.getUUID());
        return gather(f) && (g == null || !g.sheltering.contains(f.getUUID()));
    }

    /** [bell455] Is this one of the folk the muster keeps on the square just now (not one sheltering where it is, or laid up)? */
    static boolean has(VillageFolkEntity f) {
        UUID id = f.ownerId();
        if (!called(id) || f.stationTask() == AssistantEntity.StationTask.GUARD || f.isHired() || Health.laidUp(f)) return false;
        Gathering g = NOW.get(id);
        return g != null && !g.sheltering.contains(f.getUUID());
    }

    /** A folk's place in the crowd: the children and the frail nearest the middle (their places kept for them
     *  while they come), the rest round them. Kept for the bell. */
    static BlockPos spotFor(Gathering g, VillageFolkEntity f) {
        BlockPos have = g.spots.get(f.getUUID());
        if (have != null) return have;
        BlockPos pick = null;
        if (!g.free.isEmpty()) {
            if (f.isBaby() || Neighbourly.frail(f)) {
                pick = g.free.remove(0);
                g.kept = Math.max(0, g.kept - 1);
            } else {
                pick = g.free.remove(Math.min(g.kept, g.free.size() - 1));
            }
        }
        if (pick == null) {
            int n = g.spots.size();
            double ang = n * 2.39996, r = g.inner + 0.5 + (n % 3) * 0.6;
            pick = BlockPos.containing(g.at.getX() + 0.5 + r * Math.cos(ang), g.at.getY(), g.at.getZ() + 0.5 + r * Math.sin(ang));
        }
        g.spots.put(f.getUUID(), pick);
        return pick;
    }

    static boolean threatNear(ServerLevel level, LivingEntity f, double r) {
        return !level.getEntitiesOfClass(Mob.class, f.getBoundingBox().inflate(r), m -> m.isAlive() && Raids.hostile(m)).isEmpty();
    }

    // ------------------------------------------------------------------ the watch

    /** The guards of the ring, in their order round it: the captain first, then by id. */
    static List<VillageFolkEntity> ringGuards(UUID village, Gathering g) {
        List<VillageFolkEntity> watch = new ArrayList<>(Patrols.watch(village));
        VillageFolkEntity captain = Roster.captain(village);
        watch.sort(Comparator.comparing((VillageFolkEntity x) -> captain != null && x == captain ? 0 : 1).thenComparing(VillageFolkEntity::getUUID));
        int want = wanted(g);
        return watch.size() > want ? new ArrayList<>(watch.subList(0, want)) : watch;
    }

    /** How many guards the ring wants. */
    static int wanted(Gathering g) {
        return Math.max(RING_LEAST, Math.min(RING_MOST, (int) Math.round(2 * Math.PI * g.ring / PER_GUARD)));
    }

    /**
     * Once a second while the town musters (Raids.tick): each guard of the ring kept to its part, as its own brain
     * does when it looks (which a guard can go some while between, backed off from a job, or set on something else).
     */
    public static void tick(ServerLevel level, Villages.Village v) {
        if (!called(v.id())) return;
        Gathering g = NOW.get(v.id());
        if (g == null) return;
        Direction from = Raids.alarmFrom(v.id());
        for (VillageFolkEntity guard : ringGuards(v.id(), g)) {
            if (guard.isAlive() && guard.level() == level && !WatchClears.hunting(guard)) guard(level, v, guard, from);
        }
    }

    /** Is this guard one of the ring round the square now (and so not for the walls)? */
    public static boolean inRing(VillageFolkEntity guard) {
        UUID id = guard.ownerId();
        Gathering g = id == null || !called(id) ? null : NOW.get(id);
        return g != null && ringGuards(id, g).contains(guard);
    }

    /**
     * A guard's part when the bell rings (Raids.guardDuty): its place in the ring round the gathered folk, facing out;
     * out to meet whatever comes at the square, and back. Null if the town is not mustering, or the ring has enough
     * guards without this one (it goes up on the wall).
     */
    @Nullable
    public static Boolean guard(ServerLevel level, Villages.Village v, VillageFolkEntity guard, @Nullable Direction from) {
        if (!on()) return null;
        Gathering g = gathering(level, v);
        if (g == null) return null;
        List<VillageFolkEntity> ring = ringGuards(v.id(), g);
        int k = ring.indexOf(guard);
        if (k < 0) return null;
        if (guard.post() != null) guard.holdPost(null);
        // Whatever comes at the square: the nearest guard to it steps out to meet it.
        LivingEntity target = guard.getTarget();
        if (target != null && (!target.isAlive() || horizontal(target, g.at) > g.ring + STEP_OUT + 3)) {
            guard.setTarget(null);
            target = null;
        }
        if (target == null) {
            Mob coming = comingAt(level, g, guard);
            if (coming != null) {
                guard.setTarget(coming);
                return true;
            }
        } else {
            return true;
        }
        BlockPos spot = ringSpot(level, g, k, ring.size(), from);
        // Its exact place on the ring (not the middle of the block it falls in), so the ring stands evenly spaced.
        double[] at = ringPoint(level, g, k, ring.size(), from);
        double tx = BlockPos.containing(at[0], spot.getY(), at[1]).equals(spot) ? at[0] : spot.getX() + 0.5;
        double tz = BlockPos.containing(at[0], spot.getY(), at[1]).equals(spot) ? at[1] : spot.getZ() + 0.5;
        // [next468] Hard by a wall its exact place had it half in the wall: shoved out again (StepOut) and put back, every second of the alarm.
        // The middle of the block there.
        if (!level.noCollision(guard, guard.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(tx, spot.getY(), tz))) {
            tx = spot.getX() + 0.5;
            tz = spot.getZ() + 0.5;
        }
        double dx = guard.getX() - tx, dz = guard.getZ() - tz, d2 = dx * dx + dz * dz;
        if (d2 > 2.25) {
            if (guard.getNavigation().isDone() || guard.tickCount % 20 == 0) {
                // Round the crowd to its mark, never through it (wedged among the folk it would stand there all bell):
                // out of the crowd first, then along the ring a step at a time while its mark is well round.
                double cx = g.at.getX() + 0.5, cz = g.at.getZ() + 0.5, gx = guard.getX() - cx, gz = guard.getZ() - cz;
                double phi = Math.atan2(gz, gx), theta = Math.atan2(tz - cz, tx - cx);
                double turnBy = Math.atan2(Math.sin(theta - phi), Math.cos(theta - phi));
                double nx = tx, nz = tz;
                if (gx * gx + gz * gz < (g.ring - 1.0) * (g.ring - 1.0)) {
                    nx = cx + (g.ring + 0.5) * Math.cos(phi);
                    nz = cz + (g.ring + 0.5) * Math.sin(phi);
                } else if (Math.abs(turnBy) > 0.6) {
                    double b = phi + Math.signum(turnBy) * 0.6;
                    nx = cx + (g.ring + 0.5) * Math.cos(b);
                    nz = cz + (g.ring + 0.5) * Math.sin(b);
                }
                guard.getNavigation().moveTo(nx, spot.getY(), nz, 1.3D);
                // Coming no nearer its mark for a few looks, a short way off (hemmed in by the crowd, or the founders'
                // camp between): it is let through, as the child is to the middle, and takes its place.
                double[] pr = g.progress.computeIfAbsent(guard.getUUID(), u -> new double[]{ Double.MAX_VALUE, 0, -1000 });
                if (level.getGameTime() - pr[2] >= 20) {                          // a look a second, whenever the brain calls
                    pr[2] = level.getGameTime();
                    if (d2 < pr[0] - 0.25) { pr[0] = d2; pr[1] = 0; }
                    else if (++pr[1] >= STUCK_LOOKS && d2 <= LET_THROUGH * LET_THROUGH && Blink.mayJump(guard, "muster: a guard let through to its mark")) {
                        g.progress.remove(guard.getUUID());
                        guard.getNavigation().stop();
                        guard.teleportTo(tx, spot.getY(), tz);
                    }
                }
            }
        } else if (d2 > PLACED * PLACED) {
            guard.getNavigation().stop();
            guard.teleportTo(tx, spot.getY(), tz);                  // the last shuffle onto its mark (the path ends a block short)
        } else {
            guard.getNavigation().stop();
            // Facing out, away from the folk.
            double ox = tx - (g.at.getX() + 0.5), oz = tz - (g.at.getZ() + 0.5);
            guard.getLookControl().setLookAt(tx + ox * 4, guard.getEyeY(), tz + oz * 4);
        }
        // The captain calls out, every so often.
        if (k == 0 && level.getGameTime() - g.lastCall > 240L) {
            g.lastCall = level.getGameTime();
            FolkTalk.speak(guard, FolkTalk.pick(guard.getRandom(), "Hold the ring!", "Steady, watch — nothing gets to the square!",
                from != null ? "They're coming from the " + from.getName() + "! Eyes out!" : "Eyes out, all round!",
                "Stay together in the middle, everyone!", "Keep your places!"));
        }
        return true;
    }

    /** Where on the ring the k-th of so many guards stands: evenly round it, the first (the captain) toward the
     *  trouble (the whole ring turned a little, if need be, so every mark falls on ground to stand on). {x, z}. */
    static double[] ringPoint(ServerLevel level, Gathering g, int k, int of, @Nullable Direction from) {
        double ang = angle(level, g, k, of, from);
        return new double[]{ g.at.getX() + 0.5 + g.ring * Math.cos(ang), g.at.getZ() + 0.5 + g.ring * Math.sin(ang) };
    }

    private static int fromKey(int of, @Nullable Direction from) {
        return of * 8 + (from == null ? 7 : from.ordinal());
    }

    private static double angle(ServerLevel level, Gathering g, int k, int of, @Nullable Direction from) {
        double base = from == null ? 0.0 : Math.atan2(from.getStepZ(), from.getStepX());
        return base + turn(level, g, of, from) + 2 * Math.PI * k / Math.max(1, of);
    }

    /** How far the ring is turned from facing the trouble square on: the least turn (within half a guard's share
     *  either way) that puts the most marks on ground a guard can stand on. Worked out once a bell. */
    static double turn(ServerLevel level, Gathering g, int of, @Nullable Direction from) {
        int key = fromKey(of, from);
        Double have = g.turn.get(key);
        if (have != null) return have;
        double base = from == null ? 0.0 : Math.atan2(from.getStepZ(), from.getStepX());
        double span = Math.PI / Math.max(1, of), best = 0.0;
        int bestN = -1;
        search:
        for (double d = 0.0; d <= span; d += 0.04) {
            for (double sgn : d == 0.0 ? new double[]{ 1 } : new double[]{ 1, -1 }) {
                int n = 0;
                for (int k = 0; k < of; k++) {
                    double ang = base + sgn * d + 2 * Math.PI * k / Math.max(1, of);
                    BlockPos col = BlockPos.containing(g.at.getX() + 0.5 + g.ring * Math.cos(ang), g.at.getY(), g.at.getZ() + 0.5 + g.ring * Math.sin(ang));
                    BlockPos p = Assemblies.standable(level, col, g.at.getY());
                    if (p != null && p.getY() == g.at.getY()) n++;
                }
                if (n > bestN) { bestN = n; best = sgn * d; }
                if (n == of) break search;
            }
        }
        g.turn.put(key, best);
        return best;
    }

    /** A guard's place in the ring as a block to stand in: its point's, or the nearest along its line that will do,
     *  or a little way along the ring. Kept for the bell. */
    static BlockPos ringSpot(ServerLevel level, Gathering g, int k, int of, @Nullable Direction from) {
        long key = ((long) fromKey(of, from) << 8) | k;
        BlockPos have = g.marks.get(key);
        if (have != null) return have;
        BlockPos p = ringSpotNow(level, g, k, of, from);
        g.marks.put(key, p);
        return p;
    }

    private static BlockPos ringSpotNow(ServerLevel level, Gathering g, int k, int of, @Nullable Direction from) {
        double ang = angle(level, g, k, of, from);
        for (double r : new double[]{ g.ring, g.ring + 1, g.ring - 1, g.ring + 2 }) {
            BlockPos col = BlockPos.containing(g.at.getX() + 0.5 + r * Math.cos(ang), g.at.getY(), g.at.getZ() + 0.5 + r * Math.sin(ang));
            BlockPos p = Assemblies.standable(level, col, g.at.getY());
            if (p != null && p.getY() == g.at.getY()) return p;
        }
        // Still nowhere to stand on its own line out (a stall, a well, the founders' camp): the nearest place along the
        // ring either way, within a quarter of the way to the next guard's, so the ring keeps its order and stays even.
        double most = Math.PI / Math.max(1, of) * 0.48;
        for (double step = 0.06; step <= most; step += 0.06) {
            for (double sgn : new double[]{ 1, -1 }) {
                double b = ang + sgn * step;
                BlockPos col = BlockPos.containing(g.at.getX() + 0.5 + g.ring * Math.cos(b), g.at.getY(), g.at.getZ() + 0.5 + g.ring * Math.sin(b));
                BlockPos p = Assemblies.standable(level, col, g.at.getY());
                if (p != null && p.getY() == g.at.getY()) return p;
            }
        }
        return BlockPos.containing(g.at.getX() + 0.5 + g.ring * Math.cos(ang), g.at.getY(), g.at.getZ() + 0.5 + g.ring * Math.sin(ang));
    }

    /** The nearest thing hostile coming at the square that this guard is the nearest of the ring to, or null. */
    @Nullable
    static Mob comingAt(ServerLevel level, Gathering g, VillageFolkEntity guard) {
        double reach = g.ring + STEP_OUT;
        AABB box = new AABB(g.at).inflate(reach, 8, reach);
        Mob best = null;
        double bd = Double.MAX_VALUE;
        for (Mob m : level.getEntitiesOfClass(Mob.class, box, x -> x.isAlive() && Raids.hostile(x))) {
            if (horizontal(m, g.at) > reach) continue;
            if (m instanceof net.minecraft.world.entity.monster.Creeper && !guard.mayTakeCreepers()) continue;
            double d = m.distanceToSqr(guard);
            if (d < bd) { bd = d; best = m; }
        }
        return best;
    }

    private static double horizontal(LivingEntity e, BlockPos p) {
        double dx = e.getX() - (p.getX() + 0.5), dz = e.getZ() - (p.getZ() + 0.5);
        return Math.sqrt(dx * dx + dz * dz);
    }

    // ------------------------------------------------------------------ the golems

    /** A golem of the town's (Golems.tick): into the ring between the guards while the town musters. */
    public static boolean golem(ServerLevel level, Villages.Village v, Mob golem) {
        if (!called(v.id()) || !(golem instanceof IronGolem)) return false;
        Gathering g = gathering(level, v);
        if (g == null) return false;
        g.golems.add(golem.getUUID());
        List<UUID> gs = new ArrayList<>(g.golems);
        gs.sort(Comparator.naturalOrder());
        int k = gs.indexOf(golem.getUUID()), of = gs.size();
        BlockPos spot = ringSpot(level, g, 0, 1, null);
        double ang = Math.PI / Math.max(1, ringGuards(v.id(), g).size()) + 2 * Math.PI * k / Math.max(1, of);
        BlockPos col = BlockPos.containing(g.at.getX() + 0.5 + (g.ring + 0.5) * Math.cos(ang), g.at.getY(), g.at.getZ() + 0.5 + (g.ring + 0.5) * Math.sin(ang));
        BlockPos p = Assemblies.standable(level, col, g.at.getY());
        if (p != null) spot = p;
        golem.restrictTo(spot, 4);
        LivingEntity t = golem.getTarget();
        if (t != null && t.isAlive() && horizontal(t, g.at) <= g.ring + STEP_OUT + 3) return true;
        if (golem.distanceToSqr(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5) > 2.0 && golem.getNavigation().isDone()) {
            golem.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0.8D);
        }
        return true;
    }

    // ------------------------------------------------------------------ the all-clear

    /** The bell has stopped (Raids.end): the golems back to their posts, and the muster into the history. */
    public static void end(ServerLevel level, Villages.Village v) {
        Gathering g = NOW.remove(v.id());
        if (g == null) return;
        for (UUID u : g.golems) if (level.getEntity(u) instanceof Mob m) m.clearRestriction();
        int folk = 0;
        for (Map.Entry<UUID, BlockPos> e : g.spots.entrySet()) {
            if (level.getEntity(e.getKey()) instanceof VillageFolkEntity f && f.isAlive()
                && f.distanceToSqr(g.at.getX() + 0.5, f.getY(), g.at.getZ() + 0.5) < (g.inner + 3) * (g.inner + 3)) folk++;
        }
        int ring = ringGuards(v.id(), g).size();
        long day = level.getDayTime() / 24000L;
        if (level.getGameTime() - g.since > 200L && folk > 0) {
            Villages.tell(v.id(), day, folk + " of the town gathered on the square while " + ring + " of the watch"
                + (g.golems.isEmpty() ? "" : " and " + g.golems.size() + (g.golems.size() == 1 ? " golem" : " golems"))
                + " held the ring round them");
        }
        for (UUID u : g.spots.keySet()) {
            if (level.getEntity(u) instanceof VillageFolkEntity f && f.isAlive() && f.getRandom().nextInt(4) == 0) {
                FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), "The bell's stopped. Back to it.", "That's over, then.", "Thank the watch!"));
            }
        }
    }

    // ------------------------------------------------------------------ tests and the stage

    /** Tests: where the town gathers now (null if it is not mustering). */
    @Nullable
    public static BlockPos pointForTests(UUID village) {
        Gathering g = NOW.get(village);
        return g == null ? null : g.at;
    }

    /** Tests: {the crowd's radius, the ring's radius, the guards the ring wants}. */
    public static double[] sizeForTests(UUID village) {
        Gathering g = NOW.get(village);
        return g == null ? new double[3] : new double[]{ g.inner, g.ring, wanted(g) };
    }

    /** Tests: is this guard of the ring stood on its own mark (within a block of it)? */
    public static boolean onMarkForTests(ServerLevel level, Villages.Village v, VillageFolkEntity guard) {
        BlockPos spot = markForTests(level, v, guard);
        if (spot == null) return false;
        double dx = guard.getX() - (spot.getX() + 0.5), dz = guard.getZ() - (spot.getZ() + 0.5);
        return dx * dx + dz * dz <= 1.0;
    }

    /** Tests: the exact point of the ring this guard's place is (x, z), or null. */
    @Nullable
    public static double[] pointForTests(ServerLevel level, Villages.Village v, VillageFolkEntity guard) {
        Gathering g = gathering(level, v);
        List<VillageFolkEntity> ring = g == null ? List.of() : ringGuards(v.id(), g);
        int k = ring.indexOf(guard);
        return k < 0 ? null : ringPoint(level, g, k, ring.size(), Raids.alarmFrom(v.id()));
    }

    /** Tests: this guard's mark in the ring (null if it is not of the ring). */
    @Nullable
    public static BlockPos markForTests(ServerLevel level, Villages.Village v, VillageFolkEntity guard) {
        Gathering g = gathering(level, v);
        if (g == null) return null;
        List<VillageFolkEntity> ring = ringGuards(v.id(), g);
        int k = ring.indexOf(guard);
        return k < 0 ? null : ringSpot(level, g, k, ring.size(), Raids.alarmFrom(v.id()));
    }

    /** Tests: the guards of the ring now. */
    public static List<VillageFolkEntity> ringForTests(ServerLevel level, Villages.Village v) {
        Gathering g = gathering(level, v);
        return g == null ? List.of() : ringGuards(v.id(), g);
    }
}
