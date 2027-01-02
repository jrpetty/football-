package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [paths] Where the town's folk get stuck, why, and the town's own faults mended for good.
 *
 * <p>A folk going nowhere gives its path up after a few seconds (AssistantEntity's stuck detector: a hop, a step aside,
 * then it stops and thinks again). Each time it does, the spot is looked at here: what stood in its way, toward the next
 * step of the path it was on. A block of earth or rubble in a street, a bank two blocks high with no step cut in it, a
 * hole in the road: the town's own ground, the town's own fault, and the folk that met it mends it there and then (the
 * block dug out and taken to the stores, a step cut, the hole filled from the stores). A fence, a wall, water, a drop off
 * the edge of the world: not the town's to mend, so the folk goes round, and the spot is written in the town's books. A
 * spot met again and again is the one to look at.
 *
 * <p>It also keeps, for each folk, how long it has been trying to get somewhere and getting nowhere ({@link #second}), so
 * the town's books (and the tests) can say how many have been stuck for more than half a minute, and where.
 */
public final class StuckSpots {

    private StuckSpots() {}

    /** How near two give-ups are the same spot. */
    private static final int SAME = 2;
    /** A spot mended this often keeps being spoiled again: left alone after that, and only written down. */
    private static final int MOST_MENDS = 6;
    /** How long going nowhere is "stuck" for the books: half a minute. */
    public static final int LONG = 600;
    /** How long a folk goes nowhere before it is helped out of where it is: twenty seconds, so none reaches LONG. */
    static final int RESCUE = 400;
    /** How far off a folk's goal may be for it to be set down beside it; further, it is set down on the nearest street. */
    static final int NEAR_GOAL = 24;
    /** How far round a stuck folk the nearest street is looked for. */
    static final int STREET_LOOK = 16;
    /** How deep a hole in a street is filled. */
    private static final int MOST_FILL = DoorWays.MOST_FILL;

    /** One spot: where, why last time, how often folk gave up there, and how often it was mended. */
    public static final class Spot {
        public final BlockPos at;
        public String cause;
        public int times, mended;
        public long last;

        Spot(BlockPos at, String cause) {
            this.at = at;
            this.cause = cause;
        }

        @Override
        public String toString() {
            return cause + " at " + at.getX() + " " + at.getY() + " " + at.getZ() + " x" + times + (mended > 0 ? " (mended " + mended + ")" : "");
        }
    }

    private static final Map<UUID, List<Spot>> SPOTS = new ConcurrentHashMap<>();

    /** For each folk: where it was when it last got anywhere, since when, and whether it is held there now. */
    private static final class Going {
        Vec3 from = Vec3.ZERO;
        int since;
        int wanting;
        int seconds;
        boolean counted;
    }

    private static final Map<UUID, Going> GOING = new ConcurrentHashMap<>();
    /** Folk stuck longer than {@link #LONG}, by village: who, where and for what. */
    private static final Map<UUID, List<String>> LONG_STUCK = new ConcurrentHashMap<>();

    /** Tests: help this folk out of where it is, going where its path goes. */
    public static boolean rescueForTests(ServerLevel level, AssistantEntity a) {
        return rescue(level, a, a.getNavigation().getPath());
    }

    public static void resetForTests() {
        SPOTS.clear();
        GOING.clear();
        LONG_STUCK.clear();
    }

    // ------------------------------------------------------------------ going nowhere

    /**
     * Once a second (AssistantEntity's stuck detector): is this folk getting anywhere? A folk that has wanted to be going
     * somewhere for most of the last half minute and is still within a block and a half of where it was is stuck; it is
     * counted once (each time it gets so), with where it was trying to go.
     */
    public static void second(AssistantEntity a, boolean wantsToMove) {
        second(a, wantsToMove, false);
    }

    /** {@code gaveUp}: [perch91] it has given up twice and more on getting off the spot it is at, and stands there with no way planned at all (so it
     *  never counted as wanting to be anywhere, and was never helped: a folk up against a post stood there the day long). */
    public static void second(AssistantEntity a, boolean wantsToMove, boolean gaveUp) {
        if (!(a.level() instanceof ServerLevel)) return;
        if (GOING.size() > 4096) GOING.clear();              // the dead and the gone, now and then
        Going g = GOING.computeIfAbsent(a.getUUID(), k -> new Going());
        Vec3 here = a.position();
        boolean held = a.isPassenger() || a.isSleeping();
        if (!held && (a.tickCount / 20 + a.getId()) % 5 == 0 && outOfThePocket((ServerLevel) a.level(), a)) return;
        if (held || here.distanceToSqr(g.from) > 2.25) {
            g.from = here;
            g.since = a.tickCount;
            g.wanting = 0;
            g.seconds = 0;
            g.counted = false;
            return;
        }
        g.seconds++;
        Path p = a.getNavigation().getPath();
        if (gaveUp || wantsToMove && p != null && p.getTarget().distSqr(a.blockPosition()) > 4.0) g.wanting++;
        // [fix78] Tried again every few seconds till it is moved: one try, made while it was too soon after the last (putBeside's own
        // pace) or in a player's sight, left it standing there till it was counted stuck.
        if (a.tickCount - g.since >= RESCUE && g.seconds % 3 == 0 && g.wanting * 2 >= g.seconds && a.ownerId() != null) {
            if (rescue((ServerLevel) a.level(), a, p)) return;      // moved: the count starts again from where it is
        }
        // [over463] Shut in where it stands, and every way it asks for refused: over what shuts it in, seen or not.
        if (a.tickCount - g.since >= HEMMED && g.seconds % 10 == 0 && over((ServerLevel) a.level(), a)) return;
        if (!g.counted && a.tickCount - g.since >= LONG && g.wanting * 2 >= g.seconds) {
            g.counted = true;
            UUID village = a.ownerId();
            if (village == null) return;
            BlockPos b = a.blockPosition();
            String to = p == null ? "-" : p.getTarget().toShortString();
            List<String> l = LONG_STUCK.computeIfAbsent(village, k -> java.util.Collections.synchronizedList(new ArrayList<>()));
            if (l.size() >= 200) l.remove(0);
            l.add(a.getAssistantName() + " at " + b.toShortString() + " for " + (a.tickCount - g.since) / 20 + "s, going to " + to
                + " (" + why(a.level(), b, p) + "; " + a.brainNoteForBooks() + ")");
            Ledger.note(village, "paths.longstuck", Integer.toString(count(village, "paths.longstuck") + 1));
            a.brain("stuck going nowhere for half a minute");
        }
    }

    /** [over463] How long a folk stands shut in before it climbs out: three quarters of a minute. */
    static final int HEMMED = 900;
    /** Fewer cells than this to walk about on, and no door, gate, ladder or water among them, is shut in. */
    private static final int PEN = 24;
    /** How far off the far side may be. */
    private static final int ACROSS = 3;

    /**
     * [over463] A fence put up round where it stood, a post and a bench and a hedge on the sides of one square: a miner stood a whole day and night in
     * one, within a few steps of the town's square, with a player looking on, and it was only ever lifted out of anything when nobody was. Anybody
     * would climb over. So it does: to the nearest place within three steps with the town before it, over anything there is room to get over.
     * True if it was got out.
     */
    static boolean over(ServerLevel level, AssistantEntity a) {
        if (!(a instanceof VillageFolkEntity f) || !(a.getNavigation() instanceof FolkNavigation legs) || !legs.refused() || f.calledAway()
            || f.isPassenger() || f.isSleeping() || !f.onGround()) return false;
        BlockPos here = f.blockPosition();
        double mine = floorAt(level, here);
        if (Double.isNaN(mine)) return false;
        java.util.Set<Long> inside = pen(level, here);
        if (inside == null) return false;
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos q : BlockPos.betweenClosed(here.offset(-ACROSS, -3, -ACROSS), here.offset(ACROSS, 3, ACROSS))) {
            double d = q.distSqr(here);
            if (d >= bestD || inside.contains(q.asLong())) continue;
            double at = floorAt(level, q);
            if (Double.isNaN(at) || !roomOver(level, here, q) || pen(level, q) != null) continue;
            best = q.immutable();
            bestD = d;
        }
        if (best == null) return false;
        com.mojang.logging.LogUtils.getLogger().info("[MCA-STUCK] {}: {} was shut in at {} ({} squares to stand on), over to {}", f.ownerId() == null ? "-" : Villages.name(f.ownerId()),
            f.getAssistantName(), here.toShortString(), inside.size(), best.toShortString());
        f.getNavigation().stop();
        Blink.safety(f, "over what shut it in");
        f.teleportTo(best.getX() + 0.5, floorAt(level, best), best.getZ() + 0.5);
        f.resetFallDistance();
        f.brain("shut in: climbed over and out");
        return true;
    }

    /** So many squares to walk about on before a place is open country. */
    private static final int OPEN = 160;

    /**
     * [ledge464] Is this a place somebody can walk away from? Settlers were set down for a town on a ledge ten squares long, half way up a cliff,
     * because the top of the ground there was dry and solid, and five of them in two days never got a step nearer to it.
     */
    static boolean openGround(ServerLevel level, BlockPos p) { return pen(level, p, OPEN) == null; }

    /** Tests: is there open ground round this place? */
    public static boolean openGroundForTests(ServerLevel level, BlockPos p) { return openGround(level, p); }

    /** Tests: climb out of where it stands, if it is shut in. */
    public static boolean overForTests(ServerLevel level, AssistantEntity a) { return over(level, a); }

    /** The height a folk's feet would be at in this cell (a rug, a slab, a path counted in); not a number where it could not stand. */
    private static double floorAt(ServerLevel level, BlockPos p) {
        if (!Arrived.here(level, p)) return Double.NaN;
        net.minecraft.world.phys.shapes.VoxelShape in = level.getBlockState(p).getCollisionShape(level, p), head = level.getBlockState(p.above()).getCollisionShape(level, p.above());
        if (!head.isEmpty()) return Double.NaN;
        if (!in.isEmpty()) {
            double top = in.max(net.minecraft.core.Direction.Axis.Y);
            return top <= 0.6 ? p.getY() + top : Double.NaN;
        }
        net.minecraft.world.phys.shapes.VoxelShape under = level.getBlockState(p.below()).getCollisionShape(level, p.below());
        double top = under.isEmpty() ? 9.0 : under.max(net.minecraft.core.Direction.Axis.Y);
        return top > 1.0 ? Double.NaN : p.getY() - 1 + top;                   // (nobody stands on a fence, or stops on top of a wall)
    }

    /** A door, a gate, a hatch, a ladder or water: a way out, whether it can be walked just now or not. */
    private static boolean wayOut(ServerLevel level, BlockPos p) {
        BlockState st = level.getBlockState(p);
        return st.is(net.minecraft.tags.BlockTags.DOORS) || st.is(net.minecraft.tags.BlockTags.FENCE_GATES) || st.is(net.minecraft.tags.BlockTags.TRAPDOORS)
            || st.is(net.minecraft.tags.BlockTags.CLIMBABLE) || !st.getFluidState().isEmpty();
    }

    /** The squares a folk standing here could walk to, if they are few and there is no way out of them; null where it is not shut in. */
    @Nullable
    private static java.util.Set<Long> pen(ServerLevel level, BlockPos from) { return pen(level, from, PEN); }

    @Nullable
    private static java.util.Set<Long> pen(ServerLevel level, BlockPos from, int most) {
        java.util.Set<Long> seen = new java.util.HashSet<>();
        java.util.ArrayDeque<BlockPos> todo = new java.util.ArrayDeque<>();
        todo.add(from.immutable());
        seen.add(from.asLong());
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            double stands = floorAt(level, p);
            if (wayOut(level, p) || wayOut(level, p.above())) return null;
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos n = p.relative(d);
                if (!Arrived.here(level, n)) return null;
                if (wayOut(level, n) || wayOut(level, n.above())) return null;
                for (int dy = 1; dy >= -3; dy--) {
                    BlockPos q = n.above(dy);
                    if (dy == 1 && !level.getBlockState(p.above(2)).getCollisionShape(level, p.above(2)).isEmpty()) continue;
                    double at = floorAt(level, q);
                    if (Double.isNaN(at)) {
                        // (Nothing under a step that is itself shut: a wall, a fence.)
                        if (dy <= 0 && !level.getBlockState(q).getCollisionShape(level, q).isEmpty()) break;
                        continue;
                    }
                    if (at - stands > 1.1) break;
                    if (seen.add(q.asLong())) {
                        if (seen.size() >= most) return null;
                        todo.add(q);
                    }
                    break;
                }
            }
        }
        return seen;
    }

    /** Is there room to get from the one to the other over what is between them: up, across at the height of a head, and down? */
    private static boolean roomOver(ServerLevel level, BlockPos a, BlockPos b) {
        int top = Math.max(a.getY(), b.getY()) + 1;
        for (int y = a.getY() + 1; y <= top; y++) if (!clear(level, new BlockPos(a.getX(), y, a.getZ()))) return false;
        for (int y = b.getY() + 1; y <= top; y++) if (!clear(level, new BlockPos(b.getX(), y, b.getZ()))) return false;
        int steps = 4 * Math.max(Math.abs(a.getX() - b.getX()), Math.abs(a.getZ() - b.getZ()));
        for (int i = 1; i < steps; i++) {
            double t = (double) i / steps;
            if (!clear(level, BlockPos.containing(a.getX() + 0.5 + t * (b.getX() - a.getX()), top, a.getZ() + 0.5 + t * (b.getZ() - a.getZ())))) return false;
        }
        return true;
    }

    private static boolean clear(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).getCollisionShape(level, p).isEmpty();
    }

    /** [0.382.0] A pickaxe in its hand or its pack. */
    private static boolean hasPick(AssistantEntity a) {
        if (a.getMainHandItem().getItem() instanceof net.minecraft.world.item.PickaxeItem) return true;
        for (net.minecraft.world.item.ItemStack s : a.getInventoryItems()) if (s.getItem() instanceof net.minecraft.world.item.PickaxeItem) return true;
        return false;
    }

    /** [rim482] The nearest place round a pit, higher than its floor, that somebody can walk away from; null with none near. */
    @Nullable
    private static BlockPos rim(ServerLevel level, BlockPos here) {
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        for (BlockPos q : BlockPos.betweenClosed(here.offset(-5, 1, -5), here.offset(5, 8, 5))) {
            double d = q.distSqr(here);
            if (d >= bestD || Double.isNaN(floorAt(level, q)) || onAPost(level, q) || !openGround(level, q)) continue;
            best = q.immutable();
            bestD = d;
        }
        return best;
    }

    /** [post483] Is what is stood on here the top of a fence, a wall or a gate? */
    private static boolean onAPost(ServerLevel level, BlockPos feet) {
        net.minecraft.world.level.block.state.BlockState b = level.getBlockState(feet.below());
        return b.is(net.minecraft.tags.BlockTags.FENCES) || b.is(net.minecraft.tags.BlockTags.WALLS) || b.is(net.minecraft.tags.BlockTags.FENCE_GATES);
    }

    /** [fountain491] Where each was last shut in, and when; how soon again is the same trouble; and how far off it is set down then. */
    private record Shut(BlockPos here, long at) {}
    private static final Map<UUID, Shut> SHUT = new ConcurrentHashMap<>();
    private static final long AGAIN = 1200L;
    private static final int WELL_AWAY = 9;

    /** Tests: out of a pocket in the ground, if it is in one. */
    public static boolean outOfThePocketForTests(ServerLevel level, AssistantEntity a) { return outOfThePocket(level, a); }

    /**
     * [0.381.0] In a pocket under the ground with no way out (FolkLod.sealed): up through the turf over its head, and on with its day.
     * A miner far down is left to its pick. True if it was brought up.
     */
    static boolean outOfThePocket(ServerLevel level, AssistantEntity a) {
        BlockPos here = a.blockPosition();
        if (!a.onGround() || !FolkLod.sealed(level, here)) return false;
        int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, here.getX(), here.getZ());
        BlockPos up = new BlockPos(here.getX(), top, here.getZ());
        // [0.382.0] A way out being cut is left to be cut, however deep; and so is anybody far down with a pick, whatever its trade. (It
        // went by the trade alone: a lost farmer with a pick in its pack was set down in the street, and no stairs were left behind it.)
        Job j = a.peekJob();
        if (j != null && j.type() == Job.Type.MINE && MineStairs.OUT.equals(j.arg()) && hasPick(a)) return false;
        Villages.Village v = a.ownerId() == null ? null : Villages.get(a.ownerId());
        // [nook92] In a nook of a house (under its stairs), what is over it is the roof: out into the street. A miner was set up on a
        // roof, helped down off it into the nook again, and up on the roof, four times a minute for days.
        boolean house = v != null && v.dim().equals(level.dimension()) && TownBlocks.buildingAt(level, v, here) != null;
        if (house || top - here.getY() > 8 || !FolkLod.standable(level, up)) {
            if (!house && top - here.getY() > 8 && (a.stationTask() == AssistantEntity.StationTask.MINE || hasPick(a))) return false;
            up = v == null || !v.dim().equals(level.dimension()) ? null : nearestStreet(level, v, here);
            if (up == null) return false;
        } else if (top <= here.getY() || onAPost(level, up)) {
            // [rim482] A pit with nothing but leaves over it (the ground raised round a tree still standing, and a hand sent down to fell it): the top of
            // its column is the floor it stands on, and it was "brought up" to where it was, three times over. Up on to the rim.
            // [post483] Nor up on a fence post: a fisher on the chest at the foot of the pier's steps was stood on the rail over its head, fell off it
            // onto the chest again, and was stood on the rail again, thirty times in two minutes.
            up = rim(level, here);
            if (up == null) return false;
        }
        // [fountain491] In at the same place again inside a minute: what is over it leads back in (the water off a deck), so well away from it. A guard was
        // stood on a flooded bridge and washed in under it again seventeen times.
        long now = level.getGameTime();
        Shut last = SHUT.put(a.getUUID(), new Shut(here, now));
        if (last != null && now - last.at() < AGAIN && last.here().distManhattan(here) <= 3) {
            BlockPos off = v == null || !v.dim().equals(level.dimension()) ? null : nearestStreet(level, v, here, WELL_AWAY);
            if (off != null) up = off;
        }
        Blink.safety(a, "out of a pocket in the ground");
        a.getNavigation().stop();
        a.teleportTo(up.getX() + 0.5, up.getY(), up.getZ() + 0.5);
        com.mojang.logging.LogUtils.getLogger().info("[MCA-STUCK] {}: {} was shut in under the ground at {}, up at {}",
            a.ownerId() == null ? "-" : Villages.name(a.ownerId()), a.getAssistantName(), here.toShortString(), up.toShortString());
        return true;
    }

    /**
     * A folk that has gone nowhere for twenty seconds, on its town's ground, is helped out the way the town helps a hand that
     * cannot reach its plot or its chest (AssistantEntity.putBeside): set down beside where it was going if that is near,
     * else on the nearest street, where its path starts afresh. Never out in the wilds (the town's ground only), at most
     * once in a while for a folk (putBeside's own pace), and written in the town's books. True if it was moved.
     */
    static boolean rescue(ServerLevel level, AssistantEntity a, @Nullable Path p) {
        Villages.Village v = Villages.get(a.ownerId());
        if (v == null || !v.dim().equals(level.dimension())) return false;
        BlockPos here = a.blockPosition();
        if (!TownSpread.in(v, here, 0)) return false;
        BlockPos goal = p == null ? null : p.getTarget();
        // [fix78] Beside its goal where there is room to stand by it, else (a goal up on a roof, inside a wall) out on the street.
        boolean moved = goal != null && goal.distManhattan(here) <= NEAR_GOAL && a.putBeside(goal);
        if (!moved) {
            BlockPos street = nearestStreet(level, v, here);
            moved = street != null && a.putBeside(street);
        }
        if (!moved) return false;
        Ledger.note(v.id(), "paths.rescued", Integer.toString(count(v.id(), "paths.rescued") + 1));
        a.brain("going nowhere: helped out of where it was stuck");
        return true;
    }

    /** The nearest place on a street (or the square) within STREET_LOOK of here where a folk could stand, a couple of steps off. */
    @Nullable
    static BlockPos nearestStreet(ServerLevel level, Villages.Village v, BlockPos here) { return nearestStreet(level, v, here, 2); }

    /** The same, no nearer than this many blocks. */
    @Nullable
    static BlockPos nearestStreet(ServerLevel level, Villages.Village v, BlockPos here, int least) {
        for (int r = least; r <= Math.max(STREET_LOOK, least + 6); r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int x = here.getX() + dx, z = here.getZ() + dz;
                    if (!Footways.street(v, x, z) && !Footways.square(v, x, z)) continue;
                    if (!Arrived.here(level, x >> 4, z >> 4)) continue;
                    int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    BlockPos feet = new BlockPos(x, top, z);
                    if (Footways.standable(level, feet) && !level.getFluidState(feet).is(FluidTags.WATER)) return feet;
                }
            }
        }
        return null;
    }

    /** Folk of this village stuck for more than half a minute since the books were opened (or the tests began). */
    public static List<String> longStuck(UUID village) {
        List<String> l = LONG_STUCK.get(village);
        return l == null ? List.of() : List.copyOf(l);
    }

    // ------------------------------------------------------------------ giving up

    /**
     * A folk gave its path up here, going nowhere (AssistantEntity: called before it stops). What was in its way is
     * looked at, written down, and mended where it is the town's own ground and the town's own fault.
     */
    public static void gaveUp(AssistantEntity a, BlockPos here) {
        if (!(a.level() instanceof ServerLevel level)) return;
        UUID id = a.ownerId();
        Villages.Village v = id == null ? null : Villages.get(id);
        if (v == null || !v.dim().equals(level.dimension())) return;
        if (!TownSpread.in(v, here, 8)) return;
        Path p = a.getNavigation().getPath();
        String cause = why(level, here, p);
        Spot s = spot(id, here, cause);
        s.times++;
        s.last = level.getGameTime();
        Ledger.note(id, "paths.stuck", Integer.toString(count(id, "paths.stuck") + 1));
        if (s.mended >= MOST_MENDS || !Footways.live()) return;
        Direction d = toward(here, p);
        if (d == null) return;
        if (mend(level, v, a, here, d, cause)) {
            s.mended++;
            Ledger.note(id, "paths.mended", Integer.toString(count(id, "paths.mended") + 1));
            a.swing(InteractionHand.MAIN_HAND);
            a.brain("mended the way where it was stuck: " + cause);
        }
    }

    private static Spot spot(UUID village, BlockPos here, String cause) {
        List<Spot> all = SPOTS.computeIfAbsent(village, k -> java.util.Collections.synchronizedList(new ArrayList<>()));
        synchronized (all) {
            for (Spot s : all) {
                if (s.at.distManhattan(here) <= SAME) {
                    s.cause = cause;
                    return s;
                }
            }
            Spot s = new Spot(here.immutable(), cause);
            if (all.size() >= 400) all.remove(0);
            all.add(s);
            return s;
        }
    }

    /** Every spot of this village folk gave up at, the most often first. */
    public static List<Spot> spots(UUID village) {
        List<Spot> all = SPOTS.get(village);
        if (all == null) return List.of();
        List<Spot> out;
        synchronized (all) {
            out = new ArrayList<>(all);
        }
        out.sort(Comparator.comparingInt((Spot s) -> -s.times));
        return out;
    }

    /** A running count kept in the town's books. */
    public static int count(UUID village, String key) {
        String n = Ledger.note(village, key);
        if (n == null || n.isEmpty()) return 0;
        try {
            return Integer.parseInt(n.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** The way the folk was trying to go from here: toward the next step of its path, or its end. */
    @Nullable
    static Direction toward(BlockPos here, @Nullable Path p) {
        if (p == null) return null;
        BlockPos next = p.isDone() ? p.getTarget() : p.getNextNodePos();
        if (next.getX() == here.getX() && next.getZ() == here.getZ()) {
            next = p.getTarget();
            for (int i = p.getNextNodeIndex() + 1; i < p.getNodeCount(); i++) {
                BlockPos n = p.getNodePos(i);
                if (n.getX() != here.getX() || n.getZ() != here.getZ()) { next = n; break; }
            }
        }
        int dx = next.getX() - here.getX(), dz = next.getZ() - here.getZ();
        if (dx == 0 && dz == 0) return null;
        if (Math.abs(dx) >= Math.abs(dz)) return dx > 0 ? Direction.EAST : Direction.WEST;
        return dz > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    /** What stood in the folk's way, in a word or two. */
    static String why(net.minecraft.world.level.Level level, BlockPos here, @Nullable Path p) {
        Direction d = toward(here, p);
        if (d == null) return p == null ? "no path" : "at its path's end";
        BlockPos ahead = here.relative(d);
        BlockState feet = level.getBlockState(ahead), head = level.getBlockState(ahead.above());
        boolean feetOpen = Footways.passable(level, ahead), headOpen = Footways.passable(level, ahead.above());
        if (feet.is(BlockTags.FENCES) || feet.is(BlockTags.WALLS) || feet.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock)
            return "a fence";
        if (feet.getBlock() instanceof net.minecraft.world.level.block.DoorBlock) return "a door";
        if (!feetOpen && !headOpen) {
            if (Footways.passable(level, ahead.above(2)) && Footways.passable(level, ahead.above(3))) return "a missing step";
            return "a wall";
        }
        if (!feetOpen) {
            if (!Footways.passable(level, here.above(2))) return "no room to step up";
            return "a block in the way";
        }
        if (!headOpen) return "a low block overhead";
        if (level.getFluidState(ahead).is(FluidTags.WATER) || level.getFluidState(ahead.below()).is(FluidTags.WATER)) return "water";
        int drop = 0;
        while (drop <= 8 && !Footways.floor(level, ahead.below(drop + 1))) drop++;
        if (drop > Footways.DROP) return "a drop";
        if (!level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                new net.minecraft.world.phys.AABB(ahead)).isEmpty()) return "somebody in the way";
        return "nothing to see";
    }

    /**
     * Mend the town's own fault in the way here, toward {@code d}: one block's work. Only on the town's own open ground (a
     * street, the square, the way to a door: never in a building, a field or a pen), and only what the town may touch: the
     * ground the world made, a stray block of earth or rubble, a hole in a street. True if something was done.
     */
    static boolean mend(ServerLevel level, Villages.Village v, AssistantEntity a, BlockPos here, Direction d, String cause) {
        BlockPos ahead = here.relative(d);
        if (!open(level, v, ahead)) return false;
        if (Founding.settling(level, v.centre(), 16)) return false;   // [city26] the founding is still making the ground: not mended under it
        // [city26] A terrace's retaining wall is a drop built on purpose: the folk goes round by the street, and neither the
        // street at its foot is filled up to its coping nor a step cut into the terrace beside it.
        if ((cause.equals("a drop") || cause.equals("a missing step")) && TerraceWalls.near(level, here, ahead)) return false;
        switch (cause) {
            case "a missing step" -> {
                // A bank two blocks high: its top block cut out, a step a folk can jump.
                BlockPos top = ahead.above();
                if (!Footways.stray(level, v, top, level.getBlockState(top))) return false;
                if (CivicSites.theirs(level, v, top, level.getBlockState(top))) return false;   // [convert] the villagers' own
                if (!TownBlocks.mayBreak(level, v, top, TownBlocks.Why.TIDY)) return false;
                dig(level, v, top);
                return true;
            }
            case "a block in the way", "a low block overhead", "a wall" -> {
                for (BlockPos c : new BlockPos[]{ ahead.above(), ahead }) {
                    BlockState st = level.getBlockState(c);
                    if (Footways.passable(level, c)) continue;
                    if (!Footways.stray(level, v, c, st)) return false;
                    // A block standing on the street's own level is a stray one; the ground under a bank is not.
                    if (c.equals(ahead) && !cause.equals("a block in the way")) return false;
                    // [city26] Nor the ground rising a block (the ground goes on at that height past it: a street's step on a
                    // hillside, a terrace's edge), which a folk steps up: only a block standing alone.
                    if (c.equals(ahead) && !Footways.passable(level, ahead.relative(d)) && Terraform.earth(st)) return false;
                    // [city26] Nor a step of a stair (a terraced street's, a door's flight): it is the way up, not in the way.
                    if (st.getBlock() instanceof net.minecraft.world.level.block.StairBlock) return false;
                    // [convert] Nor, in a village taken over from the villagers, a block of theirs (a snowy house's snow, a
                    // desert house's sandstone, anything of their houses, well or farms): it reads as earth, and is not.
                    if (CivicSites.theirs(level, v, c, st)) return false;
                    if (!TownBlocks.mayBreak(level, v, c, TownBlocks.Why.TIDY)) return false;
                    dig(level, v, c);
                    return true;
                }
                return false;
            }
            case "a drop" -> {
                // A hole in a street: filled from the bottom, out of the stores, up to the street's level.
                if (!Footways.street(v, ahead.getX(), ahead.getZ()) && !Footways.square(v, ahead.getX(), ahead.getZ())) return false;
                int bottom = here.getY() - 1;
                while (bottom > here.getY() - 1 - MOST_FILL && !Footways.floor(level, ahead.atY(bottom - 1))) bottom--;
                if (!Footways.floor(level, ahead.atY(bottom - 1))) return false;
                BlockPos fill = ahead.atY(bottom);
                BlockState there = level.getBlockState(fill);
                if (!there.canBeReplaced() || there.getFluidState().is(FluidTags.LAVA)) return false;
                if (!TownBlocks.mayPlace(level, v, fill, TownBlocks.Why.ROAD)) return false;
                BlockState lay = DoorWays.takeFill(level, v, true);
                if (lay == null) return false;
                level.setBlockAndUpdate(fill, lay);
                TownBlocks.traced(v, fill, TownBlocks.Why.ROAD);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /** The town's own open ground: a street, the square or a lot's open ground, not in a building, a field or a pen. */
    static boolean open(ServerLevel level, Villages.Village v, BlockPos p) {
        int dx = p.getX() - v.centre().getX(), dz = p.getZ() - v.centre().getZ();
        if (Math.max(Math.abs(dx), Math.abs(dz)) > Villages.townReach(v.id())) return false;
        if (Villages.onFarmland(v.id(), dx, dz, 0, 0)) return false;
        if (Footways.builtOn(v, p.getX(), p.getZ())) return false;
        BlockState below = level.getBlockState(p.below());
        return !below.is(Blocks.FARMLAND);
    }

    private static void dig(ServerLevel level, Villages.Village v, BlockPos p) {
        BlockState there = level.getBlockState(p);
        for (ItemStack drop : Block.getDrops(there, level, p, null)) TownWork.give(level, v, drop);
        level.destroyBlock(p, false);
        TownBlocks.traced(v, p, TownBlocks.Why.TIDY);
    }

    /** A line for the town's books: how often its folk were stuck, how often the way was mended, the worst spot. */
    public static String line(UUID village) {
        int stuck = count(village, "paths.stuck"), mended = count(village, "paths.mended"), lng = count(village, "paths.longstuck");
        int helped = count(village, "paths.rescued");
        List<Spot> s = spots(village);
        return stuck + " times stuck, " + mended + " mended on the spot, " + helped + " helped out, " + lng + " stuck over half a minute"
            + (s.isEmpty() ? "" : "; worst: " + s.get(0));
    }
}
