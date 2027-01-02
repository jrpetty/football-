package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.CafeChairBlock;
import com.jrpetty.mcassistant.block.CafeTableBlock;
import com.jrpetty.mcassistant.block.FurnitureBlock;
import com.jrpetty.mcassistant.block.ParkBenchBlock;
import com.jrpetty.mcassistant.block.PicnicTableBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [social] Sitting on the street furniture (item/StreetItems): a park bench, a seat at a picnic table, a café chair. One
 * sitter to a seat; a bench a block long has one seat, a picnic table one on each of its benches, facing over the top.
 *
 * <p><b>A folk</b> walks to the seat (to the open cell beside it, the last step straight onto it, as Seats has it), is
 * lowered onto it facing the way the seat does, and stays sat till its time is up or it is called away: its break over,
 * its outing done (Outings), the bell, a threat. Whoever sits beside it (another folk, a player) it can talk to.
 *
 * <p><b>A player</b> sits with a right-click (FurnitureBlock), riding the chair's unseen seat (DiningSeat) as at a dining
 * table; crouching gets it up. A folk who likes the player and has time on its hands comes and sits beside it
 * (Outings.besidePlayer).
 *
 * <p>Out in the rain nobody sits down; a seat under a roof or a parasol is dry.
 */
public final class Seating {

    private Seating() {}

    /** A seat: the block it is on, and which of its seats. */
    public record Spot(BlockPos pos, int index) {}

    /** How long a folk gives the walk to a seat before giving it up. */
    static final int WALK = 500;

    /** A folk sitting, or on its way to a seat: where, why and till when. */
    static final class Sit {
        final Spot spot;
        final Vec3 at;
        final float yaw;
        final int until, started;
        final String why;
        @Nullable final BlockPos stand;
        boolean seated;
        int moveTick = -1000;
        int nearSince = -1;

        Sit(Spot spot, Vec3 at, float yaw, int until, int started, String why, @Nullable BlockPos stand) {
            this.spot = spot;
            this.at = at;
            this.yaw = yaw;
            this.until = until;
            this.started = started;
            this.why = why;
            this.stand = stand;
        }
    }

    private static final Map<UUID, Sit> SITTING = new ConcurrentHashMap<>();
    /** Why each folk last got up off a seat (the tests', and a watcher's: what stood it up). */
    private static final Map<UUID, String> ROSE = new ConcurrentHashMap<>();

    /** Why this folk last got up off a seat ("" if it has not). */
    public static String roseForTests(VillageFolkEntity f) {
        return ROSE.getOrDefault(f.getUUID(), "");
    }
    private static final Map<Spot, UUID> CLAIMED = new ConcurrentHashMap<>();
    /** Why a folk sits on its break (its sit, not an outing's). */
    static final String BREAK = "on their break";
    /** Why a folk sits for the tests and the staging: held only by its time, a threat, the bell, sleep. */
    static final String TEST = "for the test";
    /** [lifefix] How far a folk walks on its break to a seat of the town's (blocks). */
    static final int BREAK_WALK = 32;
    /** The day each folk last sat on the furniture on its break (once a break). */
    private static final Map<UUID, Long> BREAK_DAY = new ConcurrentHashMap<>();

    public static void resetForTests() {
        SITTING.clear();
        CLAIMED.clear();
        BREAK_DAY.clear();
    }

    // ------------------------------------------------------------------ the seats

    /** Is this a piece with seats? */
    public static boolean seatBlock(BlockState st) {
        return st.getBlock() instanceof FurnitureBlock fb && !fb.seats(st).isEmpty();
    }

    /** The seat at this spot, or null if the piece has gone (or changed). */
    @Nullable
    static FurnitureBlock.Seat seat(ServerLevel level, Spot s) {
        BlockState st = level.getBlockState(s.pos());
        if (!(st.getBlock() instanceof FurnitureBlock fb)) return null;
        List<FurnitureBlock.Seat> seats = fb.seats(st);
        return s.index() < seats.size() ? seats.get(s.index()) : null;
    }

    /** Where a sitter is on this seat, in the world. */
    static Vec3 at(Spot s, FurnitureBlock.Seat seat) {
        return new Vec3(s.pos().getX() + seat.x(), s.pos().getY() + seat.y(), s.pos().getZ() + seat.z());
    }

    /** Every seat of a piece. */
    public static List<Spot> spots(ServerLevel level, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        if (!(st.getBlock() instanceof FurnitureBlock fb)) return List.of();
        List<Spot> out = new ArrayList<>();
        if (walledOver(level, pos)) return out;
        for (int i = 0; i < fb.seats(st).size(); i++) out.add(new Spot(pos.immutable(), i));
        return out;
    }

    /** [bench485] Is there a wall where a sitter's head would be? (A bench with a lighthouse's wall come down on the middle of it: a miner on their break sat
     *  there with their head in the stone, was set out of it, and sat down in it again, forty times over.) */
    static boolean walledOver(ServerLevel level, BlockPos pos) {
        for (int up = 1; up <= 2; up++) {
            BlockPos q = pos.above(up);
            if (level.getBlockState(q).isSuffocating(level, q)) return true;
        }
        return false;
    }

    /** Is anybody on (or bound for) this seat: a folk that claimed it, a folk sat there, a player riding a seat on it? */
    public static boolean taken(ServerLevel level, Spot s, @Nullable Entity me) {
        UUID who = CLAIMED.get(s);
        if (who != null && (me == null || !who.equals(me.getUUID()))) {
            Sit sit = SITTING.get(who);
            if (sit != null && sit.spot.equals(s)) return true;
            CLAIMED.remove(s, who);
        }
        FurnitureBlock.Seat seat = seat(level, s);
        if (seat == null) return true;
        Vec3 at = at(s, seat);
        AABB box = new AABB(at.x - 0.3, at.y - 0.9, at.z - 0.3, at.x + 0.3, at.y + 0.6, at.z + 0.3);
        if (!level.getEntitiesOfClass(DiningSeat.class, box, d -> !d.getPassengers().isEmpty()).isEmpty()) return true;
        return !level.getEntitiesOfClass(VillageFolkEntity.class, box.inflate(0.1), o -> o != me && o.getPose() == Pose.SITTING).isEmpty();
    }

    /** Is it dry to sit here: out of the sky, or nobody minds as it is not raining? */
    static boolean dry(ServerLevel level, BlockPos pos) {
        return !level.isRaining() || !level.canSeeSky(pos.above()) || parasolOver(level, pos);
    }

    /** Is a parasol's canopy over this spot: one standing within a block of it, at its height or a block up (on a table)? */
    static boolean parasolOver(ServerLevel level, BlockPos pos) {
        for (BlockPos q : BlockPos.betweenClosed(pos.offset(-1, 0, -1), pos.offset(1, 1, 1))) {
            if (level.getBlockState(q).getBlock() instanceof com.jrpetty.mcassistant.block.ParasolBlock) return true;
        }
        return false;
    }

    /** The free seats on furniture within so far of a spot (a block up or down), nearest first. */
    public static List<Spot> near(ServerLevel level, BlockPos from, int r, @Nullable Entity me) {
        List<Spot> out = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(from.offset(-r, -2, -r), from.offset(r, 2, r))) {
            if (!Arrived.at(level, p)) continue;
            BlockState st = level.getBlockState(p);
            if (!(st.getBlock() instanceof FurnitureBlock fb) || fb.seats(st).isEmpty()) continue;
            if (!dry(level, p)) continue;
            for (Spot s : spots(level, p)) if (!taken(level, s, me)) out.add(s);
        }
        out.sort(Comparator.comparingDouble(s -> s.pos().distSqr(from)));
        return out;
    }

    /**
     * The seats beside this one, free or not: the next blocks along a bench's row (two each way), the other seat of a
     * picnic table and the tables end to end with it, the other chairs round the same café table.
     */
    public static List<Spot> beside(ServerLevel level, Spot s) {
        List<Spot> out = new ArrayList<>();
        BlockState st = level.getBlockState(s.pos());
        if (st.getBlock() instanceof ParkBenchBlock) {
            Direction f = st.getValue(FurnitureBlock.FACING);
            for (Direction side : new Direction[]{ f.getClockWise(), f.getCounterClockWise() }) {
                for (int k = 1; k <= 2; k++) {
                    BlockPos q = s.pos().relative(side, k);
                    BlockState qs = level.getBlockState(q);
                    if (!(qs.getBlock() instanceof ParkBenchBlock) || qs.getValue(FurnitureBlock.FACING) != f) break;
                    out.add(new Spot(q.immutable(), 0));
                }
            }
            // A bench facing this one across a path, or round the corner: within two blocks.
            for (BlockPos q : BlockPos.betweenClosed(s.pos().offset(-2, 0, -2), s.pos().offset(2, 0, 2))) {
                if (q.equals(s.pos()) || !(level.getBlockState(q).getBlock() instanceof ParkBenchBlock)) continue;
                Spot o = new Spot(q.immutable(), 0);
                if (!out.contains(o)) out.add(o);
            }
        } else if (st.getBlock() instanceof PicnicTableBlock) {
            out.add(new Spot(s.pos(), 1 - s.index()));
            Direction f = st.getValue(FurnitureBlock.FACING);
            for (Direction along : new Direction[]{ f.getClockWise(), f.getCounterClockWise() }) {
                BlockPos q = s.pos().relative(along);
                if (level.getBlockState(q).getBlock() instanceof PicnicTableBlock) {
                    out.add(new Spot(q.immutable(), s.index()));
                    out.add(new Spot(q.immutable(), 1 - s.index()));
                }
            }
        } else if (st.getBlock() instanceof CafeChairBlock) {
            BlockPos table = tableOf(level, s.pos());
            if (table != null) {
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos q = table.relative(d);
                    if (!q.equals(s.pos()) && level.getBlockState(q).getBlock() instanceof CafeChairBlock) out.add(new Spot(q.immutable(), 0));
                }
            }
        }
        return out;
    }

    /** The café table a chair is drawn up to (the one it faces, else one beside it), or null. */
    @Nullable
    static BlockPos tableOf(ServerLevel level, BlockPos chair) {
        BlockState st = level.getBlockState(chair);
        if (!(st.getBlock() instanceof CafeChairBlock)) return null;
        BlockPos front = chair.relative(st.getValue(FurnitureBlock.FACING));
        if (level.getBlockState(front).getBlock() instanceof CafeTableBlock) return front;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (level.getBlockState(chair.relative(d)).getBlock() instanceof CafeTableBlock) return chair.relative(d);
        }
        return null;
    }

    /** The open cell a folk walks to before the last step onto a seat: in front of it, else behind, else beside. */
    @Nullable
    static BlockPos standFor(ServerLevel level, Spot s, FurnitureBlock.Seat seat) {
        Direction f = seat.looks();
        Vec3 at = at(s, seat);
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (Direction d : new Direction[]{ f, f.getOpposite(), f.getClockWise(), f.getCounterClockWise() }) {
            BlockPos q = s.pos().relative(d);
            if (!standable(level, q)) continue;
            double dist = q.getCenter().distanceToSqr(at.x, q.getY() + 0.5, at.z);
            if (dist < bd) { bd = dist; best = q.immutable(); }
        }
        return best;
    }

    static boolean standable(ServerLevel level, BlockPos q) {
        return level.getBlockState(q).getCollisionShape(level, q).isEmpty() && level.getBlockState(q.above()).getCollisionShape(level, q.above()).isEmpty()
            && !level.getBlockState(q.below()).getCollisionShape(level, q.below()).isEmpty();
    }

    // ------------------------------------------------------------------ a folk sitting down

    /**
     * Off to this seat and down on it till {@code until} (its tick count), for this reason ("with Ada", "on its break"). The
     * seat is claimed at once. False if it is taken, gone, or there is no way up to it.
     */
    public static boolean sit(VillageFolkEntity f, ServerLevel level, Spot s, int until, String why) {
        if (!f.isAlive()) return false;
        FurnitureBlock.Seat seat = seat(level, s);
        if (seat == null || taken(level, s, f)) return false;
        Sit was = SITTING.get(f.getUUID());
        if (was != null && was.spot.equals(s)) return true;
        if (was != null) stand(f, was);
        if (Seats.sitting(f)) Seats.stand(f, null);
        Vec3 at = at(s, seat);
        Sit sit = new Sit(s, at, seat.looks().toYRot(), until, f.tickCount, why, standFor(level, s, seat));
        SITTING.put(f.getUUID(), sit);
        CLAIMED.put(s, f.getUUID());
        drive(f, level, sit);
        return true;
    }

    /** One step: to the seat and down on it. True while it is about it. */
    static boolean drive(VillageFolkEntity f, ServerLevel level, Sit s) {
        f.lastLeisureTick = f.tickCount;
        if (s.seated) return true;
        double dx = s.at.x - f.getX(), dz = s.at.z - f.getZ();
        double flat = dx * dx + dz * dz;
        if (flat <= 1.3 * 1.3 && Math.abs(s.at.y - f.getY()) <= 1.2) {
            if (Seats.settled(f, s.at) || flat <= 0.55 * 0.55) {
                down(f, s);
                return true;
            }
            if (s.nearSince < 0) s.nearSince = f.tickCount;
            if (f.tickCount - s.nearSince > Seats.SETTLE_TICKS) {
                // At the seat's edge and no nearer for the furniture in the way (the picnic table's top): sat down from here.
                if (flat <= 1.0) { down(f, s); return true; }
                ROSE.put(f.getUUID(), "on their way: could not get onto it");
                stand(f, s);
                return false;
            }
            Seats.stepTo(f, s.at);
            return true;
        }
        // [lifefix] Close, its walk done or stalled a step or two short (the bench's own end in the way of the path's last half
        // block): the last steps straight at the seat. Folk stood a block off their bench till they gave up on it.
        boolean byStand = s.stand == null || f.position().distanceToSqr(s.stand.getX() + 0.5, f.getY(), s.stand.getZ() + 0.5) <= 1.8 * 1.8;
        if (flat <= 3.0 * 3.0 && byStand && Math.abs(s.at.y - f.getY()) <= 1.2 && (f.getNavigation().isDone() || f.tickCount - s.moveTick > 40)) {
            Seats.stepTo(f, s.at);
            if (f.tickCount - s.started <= WALK) return true;
        }
        if (f.tickCount - s.started > WALK) {
            ROSE.put(f.getUUID(), "on their way: never got there (" + (int) Math.sqrt(flat) + " blocks off)");
            stand(f, s);
            return false;
        }
        if (f.getNavigation().isDone() || f.tickCount - s.moveTick > 60) {
            BlockPos to = s.stand != null ? s.stand : s.spot.pos();
            f.walkTo(Outings.roundTheSquare(f, to), 0.8D);           // round the square by the ring street, not across it
            s.moveTick = f.tickCount;
        }
        return true;
    }

    private static void down(VillageFolkEntity f, Sit s) {
        f.getNavigation().stop();
        f.moveTo(s.at.x, s.at.y, s.at.z, s.yaw, 0.0F);
        f.setYHeadRot(s.yaw);
        f.setYBodyRot(s.yaw);
        f.setDeltaMovement(Vec3.ZERO);
        f.setPose(Pose.SITTING);
        s.seated = true;
    }

    /** Up off the seat, and the seat let go. */
    public static void stand(VillageFolkEntity f) {
        stand(f, SITTING.get(f.getUUID()));
    }

    static void stand(VillageFolkEntity f, @Nullable Sit s) {
        if (s == null) return;
        f.setDeltaMovement(Vec3.ZERO);
        if (s.seated && f.getPose() == Pose.SITTING) {
            f.setPose(Pose.STANDING);
            // Up and a step off the seat, onto the open cell it came from (not stood up inside a picnic table's top).
            if (s.stand != null && standable((ServerLevel) f.level(), s.stand)) {
                f.moveTo(s.stand.getX() + 0.5, s.stand.getY(), s.stand.getZ() + 0.5, f.getYRot(), 0.0F);
            }
        }
        SITTING.remove(f.getUUID(), s);
        CLAIMED.remove(s.spot, f.getUUID());
    }

    /**
     * [lifefix] Every tick, early in its day (VillageFolkEntity.aiStep, before the rest of its brain looks): a folk on its
     * way to a seat or sat on one is held to it. True while it is, and the rest of its tick is skipped.
     *
     * <p>A sit used to be no more than a note the brain was asked to respect, and every other part of the brain walked
     * the folk off its seat within a tick or two: in a real town of forty, sat down on the café's terrace of an evening,
     * one folk was walked to the stores by its deposit, one home before dark, one to its usual stool, two to the pub quiz
     * and two into the tavern's queue, all inside a second (the game tests' bare towns have none of those, and passed).
     * Now the sit holds the folk, its body held still on the seat (VillageFolkEntity.isImmobile, travel), till a reason
     * to get up comes ({@link #rise}): its time up, a threat or the bell, the town's gathering or its work called, rain on
     * an open seat, its break over or its bedtime. Its outing is carried on from here (its talk, another drink), and it
     * passes the time of day with whoever sits beside it.
     */
    public static boolean hold(VillageFolkEntity f) {
        Sit s = SITTING.get(f.getUUID());
        if (s == null || !(f.level() instanceof ServerLevel level)) return false;
        String up = rise(f, level, s);
        if (up != null) {
            ROSE.put(f.getUUID(), s.seated ? up : "on their way: " + up);
            stand(f, s);
            return false;
        }
        if (!s.seated) {
            if ((f.tickCount + f.getId()) % 10 == 0 && !drive(f, level, s)) return false;
            if ((f.tickCount + f.getId()) % 20 == 0) company(f, level, s);
            return SITTING.get(f.getUUID()) == s;
        }
        f.getNavigation().stop();
        if (f.position().distanceToSqr(s.at) > 1.0E-4) f.setPos(s.at.x, s.at.y, s.at.z);
        f.setDeltaMovement(Vec3.ZERO);
        if (f.getPose() != Pose.SITTING) f.setPose(Pose.SITTING);
        f.setYBodyRot(s.yaw);
        f.lastLeisureTick = f.tickCount;
        if ((f.tickCount + f.getId()) % 20 == 0) company(f, level, s);
        return SITTING.get(f.getUUID()) == s;
    }

    /** Why it gets up now, or null: it stays. */
    @Nullable
    static String rise(VillageFolkEntity f, ServerLevel level, Sit s) {
        if (f.tickCount > s.until) return "their time up";
        if (!f.isAlive() || f.isSleeping() || f.isPassenger()) return "not about";
        if (f.getTarget() != null || f.hurtTime > 0) return "a threat";
        if (Raids.underAlarm(f.ownerId())) return "the bell";
        if (f.companionPlayer() != null || f.guidePlayer() != null || f.isHired()) return "a player's";
        if ((f.tickCount + f.getId()) % 20 != 0) return null;
        if (seat(level, s.spot) == null) return "the seat gone";
        if (TEST.equals(s.why)) return null;                            // the tests' and the staging's: only the above
        if (Assemblies.attending(f) || TownCalendar.busy(f) || Culture.busy(f) || TownJobs.busy(f)) return "the town's";
        if (Health.laidUp(f)) return "ill";
        if (!dry(level, s.spot.pos())) return "rain";
        if (BREAK.equals(s.why)) return f.onItsBreak() ? null : "their break over";
        long t = level.getDayTime() % 24000L;
        // Up in time to be in bed at its hour, however far its bed is (as its evening reckons it: VillageFolkEntity.eveningSocial).
        BlockPos bed = f.bedPos();
        long bedtime = f.bedtimeTick() - (bed == null ? 0L : Math.min(2000L, (long) (Math.sqrt(bed.distSqr(f.blockPosition())) * 8.0)));
        if (t >= 12000L && t >= bedtime) return "bedtime";
        if (t < 12000L && f.onShift() && !f.onItsBreak() && !WeekendLife.free(f)) return "their work";
        return null;
    }

    /** Sat (or on its way): its outing carried on (its talk, another drink), or a word with whoever is sat beside it. */
    private static void company(VillageFolkEntity f, ServerLevel level, Sit s) {
        if (Outings.underWay(f)) {
            Outings.free(f, level);
            return;
        }
        if (!s.seated || f.tickCount - f.lastSmalltalk <= 1200 || f.getRandom().nextInt(4) != 0) return;
        for (Entity e : besideMe(level, f)) {
            if (e instanceof VillageFolkEntity g && Smalltalk.chat(f, g, level)) {
                face(f, g);
                face(g, f);
                f.lastSmalltalk = f.tickCount;
                g.lastSmalltalk = g.tickCount;
                break;
            }
        }
    }

    /** Its head turned to whoever it talks to, as far as a neck turns (sat still, its look is not steered: isImmobile). */
    static void face(VillageFolkEntity f, Entity to) {
        double dx = to.getX() - f.getX(), dz = to.getZ() - f.getZ();
        if (dx * dx + dz * dz < 1.0E-4) return;
        float want = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float body = f.yBodyRot;
        float turn = net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(want - body), -70.0F, 70.0F);
        f.setYHeadRot(body + turn);
    }

    /** Held on a seat this tick: its body still (VillageFolkEntity.travel, isImmobile, isPushable). */
    public static boolean heldStill(VillageFolkEntity f) {
        Sit s = SITTING.get(f.getUUID());
        return s != null && s.seated;
    }

    /** On its way to a seat of the furniture, or on one. */
    public static boolean sitting(VillageFolkEntity f) {
        return SITTING.containsKey(f.getUUID());
    }

    /** Sat down on the furniture just now. */
    public static boolean seated(VillageFolkEntity f) {
        Sit s = SITTING.get(f.getUUID());
        return s != null && s.seated;
    }

    /** The seat it has (sat on or bound for), or null. */
    @Nullable
    public static Spot spotOf(VillageFolkEntity f) {
        Sit s = SITTING.get(f.getUUID());
        return s == null ? null : s.spot;
    }

    /** Why it is sitting ("with Ada"), or "". */
    static String why(VillageFolkEntity f) {
        Sit s = SITTING.get(f.getUUID());
        return s == null ? "" : s.why;
    }

    /** What it is sitting on, in words. */
    static String on(ServerLevel level, Spot s) {
        BlockState st = level.getBlockState(s.pos());
        if (st.getBlock() instanceof PicnicTableBlock) return "at a picnic table";
        if (st.getBlock() instanceof CafeChairBlock) return "at a café table";
        return "on a bench";
    }

    /** Who is sat (or sitting) on the seats beside this folk's: folk, and players riding a seat there. */
    static List<Entity> besideMe(ServerLevel level, VillageFolkEntity f) {
        Sit s = SITTING.get(f.getUUID());
        List<Entity> out = new ArrayList<>();
        if (s == null || !s.seated) return out;
        for (Spot o : beside(level, s.spot)) {
            FurnitureBlock.Seat seat = seat(level, o);
            if (seat == null) continue;
            Vec3 at = at(o, seat);
            AABB box = new AABB(at.x - 0.35, at.y - 0.9, at.z - 0.35, at.x + 0.35, at.y + 0.7, at.z + 0.35);
            for (VillageFolkEntity g : level.getEntitiesOfClass(VillageFolkEntity.class, box, g -> g != f && g.getPose() == Pose.SITTING)) out.add(g);
            for (DiningSeat d : level.getEntitiesOfClass(DiningSeat.class, box, d -> !d.getPassengers().isEmpty())) out.addAll(d.getPassengers());
        }
        return out;
    }

    // ------------------------------------------------------------------ on its break

    /**
     * Its break (VillageFolkEntity.resting): the furniture near where it is first, a bench or a café chair within a dozen
     * blocks, on the days it sits at all (Seats.sitsToday); then on it till the break is over. True while it is about it.
     */
    static boolean onBreak(VillageFolkEntity f, ServerLevel level) {
        if (f.isBaby() || f.isSleeping() || f.ownerId() == null || f.isShowcase()) return false;
        Sit s = SITTING.get(f.getUUID());
        if (s != null && !BREAK.equals(s.why)) return false;            // sat for its outing (Outings): that carries it on
        if (s != null) return true;                                     // on it, or on its way: held there (hold)
        if (Park.doing(f) != null || Seats.sitting(f)) return false;
        long day = Math.floorDiv(level.getDayTime(), 24000L);
        Long looked = BREAK_DAY.put(f.getUUID(), day);
        if (looked != null && looked == day || !Seats.sitsToday(f, day)) return false;
        // [lifefix] The town's benches, café chairs and picnic tables within a short walk (its lunch out on a bench), or any
        // furniture right by it; off the square, which is for market days and the gatherings.
        Villages.Village v = Villages.get(f.ownerId());
        List<Spot> free = new ArrayList<>();
        for (Spot sp : v == null ? near(level, f.blockPosition(), 12, f) : StreetAmenities.freeSeats(level, v, f.blockPosition(), BREAK_WALK, f)) {
            if (v == null || !Footways.square(v, sp.pos().getX(), sp.pos().getZ())) free.add(sp);
        }
        if (free.isEmpty()) return false;
        // A seat beside somebody it knows, if there is one; else the nearest.
        Spot pick = free.get(0);
        for (Spot sp : free) {
            for (Spot b : beside(level, sp)) {
                UUID who = CLAIMED.get(b);
                if (who != null && f.life().affinity(who) >= Social.FRIEND) { pick = sp; break; }
            }
        }
        return sit(f, level, pick, f.tickCount + 1200 + f.getRandom().nextInt(1800), BREAK);   // the rest of its break, mostly
    }

    // ------------------------------------------------------------------ a player

    /**
     * A player's right-click on a piece with seats: sat on the free seat nearest where it clicked, riding the seat's unseen
     * chair. False if every seat is taken (it is told so).
     */
    public static boolean playerSits(ServerLevel level, Player p, BlockPos pos, BlockState st, Vec3 hit) {
        if (p.isPassenger() || p.distanceToSqr(Vec3.atCenterOf(pos)) > 6.0 * 6.0 || !(st.getBlock() instanceof FurnitureBlock fb)) return false;
        List<FurnitureBlock.Seat> seats = fb.seats(st);
        Spot best = null;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < seats.size(); i++) {
            Spot s = new Spot(pos.immutable(), i);
            if (taken(level, s, p) && !onlyWalkingTo(level, s)) continue;
            double d = at(s, seats.get(i)).distanceToSqr(hit);
            if (d < bd) { bd = d; best = s; }
        }
        if (best == null) {
            p.displayClientMessage(Component.literal("Somebody's sitting there."), true);
            return false;
        }
        // [lifefix] A folk only on its way to this seat gives it up to the player sat on it, and takes the next one free (or
        // none): a player at the bench was told somebody was sitting there with nobody on it.
        UUID walking = CLAIMED.get(best);
        if (walking != null && onlyWalkingTo(level, best) && level.getEntity(walking) instanceof VillageFolkEntity g) {
            Sit was = SITTING.get(walking);
            stand(g, was);
            for (Spot b : beside(level, best)) if (!taken(level, b, g) && sit(g, level, b, was.until, was.why)) break;
        }
        FurnitureBlock.Seat seat = seats.get(best.index());
        Vec3 at = at(best, seat);
        DiningSeat.sitAt(level, p, at.x, at.y, at.z, seat.looks().toYRot());
        Outings.playerSat(level, p, best);
        return true;
    }

    /** Claimed by a folk still on its way to it, nobody on it yet. */
    static boolean onlyWalkingTo(ServerLevel level, Spot s) {
        UUID who = CLAIMED.get(s);
        Sit sit = who == null ? null : SITTING.get(who);
        if (sit == null || sit.seated || !sit.spot.equals(s)) return false;
        FurnitureBlock.Seat seat = seat(level, s);
        if (seat == null) return false;
        Vec3 at = at(s, seat);
        AABB box = new AABB(at.x - 0.3, at.y - 0.9, at.z - 0.3, at.x + 0.3, at.y + 0.6, at.z + 0.3);
        return level.getEntitiesOfClass(DiningSeat.class, box, d -> !d.getPassengers().isEmpty()).isEmpty()
            && level.getEntitiesOfClass(VillageFolkEntity.class, box.inflate(0.1), o -> o.getPose() == Pose.SITTING).isEmpty();
    }

    /** The furniture seat a player is sat on now, or null. */
    @Nullable
    public static Spot playerSpot(ServerLevel level, Player p) {
        if (!(p.getVehicle() instanceof DiningSeat d)) return null;
        BlockPos pos = BlockPos.containing(d.getX(), d.getY() + 0.4, d.getZ());
        BlockState st = level.getBlockState(pos);
        if (!(st.getBlock() instanceof FurnitureBlock fb)) return null;
        List<FurnitureBlock.Seat> seats = fb.seats(st);
        for (int i = 0; i < seats.size(); i++) {
            Vec3 at = at(new Spot(pos, i), seats.get(i));
            if (Math.abs(at.x - d.getX()) < 0.2 && Math.abs(at.z - d.getZ()) < 0.2) return new Spot(pos.immutable(), i);
        }
        return null;
    }

    // ------------------------------------------------------------------ the tests

    /** For the tests: sat straight down on this seat (no walk), for so long. */
    public static boolean sitNowForTests(VillageFolkEntity f, Spot s, int ticks) {
        if (!(f.level() instanceof ServerLevel level) || !sit(f, level, s, f.tickCount + ticks, TEST)) return false;
        Sit sit = SITTING.get(f.getUUID());
        if (sit != null && !sit.seated) down(f, sit);
        return true;
    }

    /** For the tests: a player sat on this seat as by a right-click. */
    public static boolean playerSitsForTests(ServerLevel level, Player p, Spot s) {
        BlockState st = level.getBlockState(s.pos());
        if (!(st.getBlock() instanceof FurnitureBlock fb) || s.index() >= fb.seats(st).size()) return false;
        Vec3 at = at(s, fb.seats(st).get(s.index()));
        p.teleportTo(at.x, at.y + 0.2, at.z);
        return playerSits(level, p, s.pos(), st, at);
    }
}
