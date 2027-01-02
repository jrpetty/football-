package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.CanContinueSleepingEvent;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [tp46] A night's sleep for a folk with no bed it can get to.
 *
 * <p>A folk whose look for a bed found none free (the town a house short), or that gave up every bed it tried as out of
 * its reach (up a stair its walk could not find, across the town and cut off), used to stand about its house till the
 * morning: a third of a town of thirty awake at one in the morning. Now it lies down on the floor indoors, as anybody put
 * up for the night without a bed does: in its own house if it has one, else at its work's ground or by the town's heart,
 * on a floor with a roof over it, by the hearth if there is one (a furnace, a smoker, a campfire), never in a doorway nor
 * where another already lies. It walks there (no jump in a player's sight; out of sight a walk that gets nowhere is
 * finished in a step), lies down, and is up with the others in the morning. Nothing is placed in the world.
 *
 * <p>The game stands a sleeper up whose "bed" is no bed; a folk asleep on its floor spot is let lie (the sleeping check).
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class Bedside {

    private Bedside() {}

    /** How far round its house (or wherever it settles) a floor is looked for, and how far up and down. */
    static final int REACH = 9, DEPTH = 4;
    /** Ticks of walking that get it no nearer before the spot is given up (out of sight: the last of it stepped). */
    static final int NO_HEADWAY = 400;
    /** Spots tried in a night before it lies down where it stands (indoors) or stands the night out. */
    static final int MOST_TRIES = 3;
    /** [folk80] So near a floor picked from far off, the way to it is looked into. */
    static final int PROVE = 24;

    static final class Spot {
        final long night;
        @Nullable BlockPos at;
        int tries;
        int since, gained;
        double best = Double.MAX_VALUE;
        final java.util.List<BlockPos> tried = new java.util.ArrayList<>();
        /** [fix78] The town's roofs it has looked under tonight and found no floor for it, when it looks under the next few, and whether there were any. */
        final java.util.Set<BlockPos> looked = new java.util.HashSet<>();
        int next;
        boolean more;
        /** [folk80] The floor picked from too far off to know there is a way to it: looked into once, when it comes near. */
        boolean unproved;
        /** [search433] A way was looked for at this look: enough for one tick. */
        boolean searched;
        Spot(long night) { this.night = night; }
    }

    private static final Map<UUID, Spot> SPOTS = new ConcurrentHashMap<>();
    /** Folk lying on a floor now, and where (the sleeping check; nobody else lies down on top of them). */
    private static final Map<UUID, BlockPos> LYING = new ConcurrentHashMap<>();
    /** The tests: nights spent on a floor. */
    public static volatile int FLOOR_NIGHTS;

    /** [folk80] Tests: the floor this folk is making for tonight, and the ones it has tried, in words. */
    public static String spotForTests(AssistantEntity f) {
        Spot s = SPOTS.get(f.getUUID());
        if (s == null) return "looked for no floor";
        return (s.at == null ? "no floor in mind" : "for the floor at " + s.at.toShortString()) + ", tries " + s.tries + ", tried "
            + s.tried.stream().map(BlockPos::toShortString).toList() + ", roofs looked under " + s.looked.stream().map(BlockPos::toShortString).toList()
            + (s.more ? ", more to look under" : "");
    }

    public static void resetForTests() {
        SPOTS.clear();
        LYING.clear();
        BARE.clear();
        FLOOR_NIGHTS = 0;
    }

    /** [tp46] The hour past which a bed this far off is not walked to: the night is spent on a floor nearer. [tp50] Eleven, not
     *  half past (and a bed nearer that the walk gets no nearer to as well): the floor walked to and lain on before one. */
    public static final long TOO_LATE = 17000L;
    public static final int TOO_FAR = 40;
    /** [late434] The hour a walk home may still take it to: half past three in the morning ([late435]; two, and guards lay down half way up the hill). (It was midnight: the watch comes off its beat at midnight, and
     *  two dozen of a city's hands lay down on floors, some of them fifty blocks from their own doors.) */
    private static final long HOME_BY = 21500L;

    /**
     * [late433] Is a bed so many blocks off too far to go home to at this hour? Not if it would be in it by half past three, at a walk (ten ticks a
     * block, the way round and up the hill counted). At eleven sharp everybody forty blocks from home gave it up and lay down where it
     * was: one in ten of a city of three hundred, most of them a minute from their own door.
     */
    public static boolean tooFar(long hour, double blocks) {
        return blocks > TOO_FAR + Math.max(0L, HOME_BY - hour) / 10.0;
    }

    /** [tp50] Has this folk set off for a floor tonight already (it keeps to it, whatever its bed's distance does meanwhile)? */
    public static boolean walkingToFloor(AssistantEntity f) {
        Spot s = SPOTS.get(f.getUUID());
        return s != null && s.night == nightOf(f.level().getDayTime()) && (s.at != null || s.tries > 0);
    }

    /** Is this folk asleep on a floor (not in a bed)? */
    public static boolean onAFloor(AssistantEntity f) {
        return f.isSleeping() && LYING.containsKey(f.getUUID());
    }

    /** The night a day time belongs to (from noon to noon), so a new night starts the looking afresh. */
    private static long nightOf(long dayTime) {
        return Math.floorDiv(dayTime + 12000L, 24000L);
    }

    /**
     * Its bedtime with no bed: to a floor indoors and down on it. True while this has it (walking there, or lying down);
     * false if it found nowhere (it stands the night out at home, as before).
     */
    public static boolean onTheFloor(VillageFolkEntity f) {
        return onTheFloor(f, false);
    }

    /** As above; {@code here}: a floor round where it stands, not round its house (its bed too far to walk to tonight). */
    public static boolean onTheFloor(VillageFolkEntity f, boolean here) {
        if (!(f.level() instanceof ServerLevel level) || f.isPassenger()) return false;
        long night = nightOf(level.getDayTime());
        Spot s = SPOTS.get(f.getUUID());
        if (s == null || s.night != night) {
            s = new Spot(night);
            SPOTS.put(f.getUUID(), s);
        }
        if (s.at == null) {
            if (s.tries >= MOST_TRIES) return lastResort(f, s);
            if (s.more && f.tickCount < s.next) return true;
            s.at = choose(level, f, s, here);
            // [fix78] None under the nearest few (full, or no way in): the next few, in a little while, till the town has no more.
            if (s.at == null && s.more) { s.next = f.tickCount + NEXT_ROOFS; return true; }
            s.tries++;
            s.since = f.tickCount;
            s.gained = f.tickCount;
            s.best = Double.MAX_VALUE;
            if (s.at == null) { s.tries = MOST_TRIES; return lastResort(f, s); }
        }
        BlockPos at = s.at;
        // [folk80] Near it now: is there a way to it at all? A storehouse's loft under the roof has a floor and no stair, and folk who
        // had picked it from across the town stood twenty seconds on the barrel below it, three times over, and then all night.
        if (s.unproved && f.blockPosition().distSqr(at) < PROVE * PROVE) {
            s.unproved = false;
            net.minecraft.world.level.pathfinder.Path way = f.getNavigation().createPath(at, 0);
            if (way == null || !way.canReach()) {
                s.tried.add(at);
                s.at = null;
                s.tries--;
                return true;
            }
        }
        double dx = at.getX() + 0.5 - f.getX(), dz = at.getZ() + 0.5 - f.getZ();
        double d2 = dx * dx + dz * dz;
        boolean level0 = Math.abs(f.getY() - at.getY()) < 1.2;
        if (d2 <= 0.8 * 0.8 && level0) {
            lie(f, at);
            return true;
        }
        if (d2 < s.best - 1.0) { s.best = d2; s.gained = f.tickCount; }
        if (f.tickCount - s.gained > NO_HEADWAY) {
            // No nearer in twenty seconds: out of sight the last of the way is a step; in sight another floor.
            if (level0 || d2 < 64.0) {
                if (Blink.mayJumpTo(f, at.getX() + 0.5, at.getZ() + 0.5, "bed: a floor indoors it could not walk to, put on it")) {
                    f.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, f.getYRot(), f.getXRot());
                    f.getNavigation().stop();
                    lie(f, at);
                    return true;
                }
            }
            s.tried.add(at);
            s.at = null;
            return true;
        }
        // The last few steps led (the pathfinder stops a block short of a spot in a corner).
        if (d2 <= 3.0 * 3.0 && level0 && !Stroll.led(f) && (f.getNavigation().isDone() || f.tickCount - s.gained > 60)) {
            java.util.List<net.minecraft.world.phys.Vec3> pts = new java.util.ArrayList<>();
            pts.add(f.position());
            net.minecraft.world.level.pathfinder.Path p = f.getNavigation().createPath(at, 0);
            if (p != null && p.canReach()) for (int i = Math.max(1, p.getNextNodeIndex()); i < p.getNodeCount(); i++) pts.add(net.minecraft.world.phys.Vec3.atBottomCenterOf(p.getNodePos(i)));
            pts.add(net.minecraft.world.phys.Vec3.atBottomCenterOf(at));
            if (Stroll.alongPoints(f, pts)) return true;
        }
        if (Stroll.led(f)) return true;
        if (f.getNavigation().isDone() || f.tickCount % 100 == 0) {
            f.getNavigation().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.9D);
        }
        return true;
    }

    /**
     * Spots all tried: down where it stands if that is properly indoors on a floor. Else nothing (it stands the night out at
     * home).
     */
    private static boolean lastResort(VillageFolkEntity f, Spot s) {
        if (!(f.level() instanceof ServerLevel level)) return false;
        BlockPos here = f.blockPosition();
        if (layable(level, f, here) && f.onGround() && !f.isInWaterOrBubble()) {
            lie(f, here);
            return true;
        }
        // [tp50] Where it stands no place to lie (another lies beside it, a doorway, under the sky): the nearest that is, a few
        // steps off, walked to.
        BlockPos best = null;
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) for (int dy = -1; dy <= 1; dy++) {
            BlockPos p = here.offset(dx, dy, dz);
            if (s.tried.contains(p) || !layable(level, f, p)) continue;
            if (best == null || p.distSqr(here) < best.distSqr(here)) best = p;
        }
        if (best == null) return false;
        s.at = best.immutable();
        s.since = f.tickCount;
        s.gained = f.tickCount;
        s.best = Double.MAX_VALUE;
        return true;
    }

    /** [tp50] A place to lie down for the night: a floor properly indoors, nobody lying on it or beside it. */
    private static boolean layable(ServerLevel level, VillageFolkEntity f, BlockPos p) {
        return Arrived.at(level, p) && standable(level, p) && indoors(level, p) && !taken(f, p);
    }

    /**
     * [tp50] Properly indoors: a roof over it (not the sky, and something solid within four blocks up: not a ledge's overhang or
     * a tree's), and the floor round it roofed as well, every step of it: so never the end of a slot under the eaves with the sky
     * over the next step (the slot behind the terrace row was a floor folk were walked to and lay down in), nor a step inside
     * an arch or a window open to the street.
     */
    static boolean indoors(net.minecraft.world.level.Level level, BlockPos p) {
        if (!roofed(level, p)) return false;
        boolean room = false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos n = p.relative(d);
            if (!standable(level, n)) continue;
            if (!roofed(level, n)) return false;
            room = true;
        }
        return room;
    }

    private static boolean roofed(net.minecraft.world.level.Level level, BlockPos p) {
        if (level.canSeeSky(p)) return false;
        for (int k = 2; k <= 5; k++) if (!level.getBlockState(p.above(k)).getCollisionShape(level, p.above(k)).isEmpty()) return true;
        return false;
    }

    /** Down on the floor: the sleeping pose, its "bed" the floor spot (the game lets it lie: canContinue below). */
    static void lie(VillageFolkEntity f, BlockPos at) {
        f.getNavigation().stop();
        Stroll.stop(f);
        LYING.put(f.getUUID(), at.immutable());
        // Its length along the way that is free (not into a wall), as one lies down along a room.
        Direction way = Direction.NORTH;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (standable(f.level(), at.relative(d))) { way = d; break; }
        }
        float yaw = way.toYRot();
        f.setYRot(yaw);
        f.yBodyRot = yaw;
        f.yHeadRot = yaw;
        f.setSleepingPos(at.immutable());
        f.setPose(Pose.SLEEPING);
        f.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        FLOOR_NIGHTS++;
        f.brain("no bed to be had tonight: asleep on the floor indoors");
    }

    /** Up in the morning (or woken): its floor given back. */
    public static void up(AssistantEntity f) {
        LYING.remove(f.getUUID());
    }

    /**
     * The night census (the tests, the books): why this folk is not asleep now, in a few words, the kind first ("walking to
     * its bed: 12 off"); "asleep" or "asleep on a floor" for one that is.
     */
    public static String whyAwake(AssistantEntity a) {
        if (a.isSleeping()) return onAFloor(a) ? "asleep on a floor" : "asleep";
        if (a instanceof VillageFolkEntity f) {
            if (f.stationTask() == AssistantEntity.StationTask.GUARD && f.onShift()) return "on watch";
            if (TownJobs.busy(f)) return "on the town's work: " + TownJobs.doing(f);
            if (f.onShift() && Boolean.TRUE.equals(Hospitality.shift(f))) return "at work: serving (" + Hospitality.badge(f) + ") " + f.brainNoteForBooks();
            if (f.onShift()) return "at work: " + f.offWorkWhy() + (f.shift() == AssistantEntity.Shift.DAY ? "" : " (" + f.shift().name().toLowerCase(java.util.Locale.ROOT) + " shift)")
                + " " + f.brainNoteForBooks();
        }
        String n = a.nightNote();
        if (!n.isEmpty()) return n;
        Job j = a.peekJob();
        if (j != null) return "an errand first: " + j.type();
        return "kept from bed: " + (a instanceof VillageFolkEntity f ? holding(f) : "") + a.brainNoteForBooks();
    }

    /** [tp50] The census: which of a folk's own affairs has its legs ahead of bed, if one does ("" if none says so). */
    private static String holding(VillageFolkEntity f) {
        if (Families.busy(f)) return "[the family's own] ";
        if (Neighbourly.busy(f)) return "[a neighbour's errand] ";
        if (Civics.busy(f)) return "[the town's affairs] ";
        if (Individual.busy(f)) return "[its own life] ";
        if (Library.busy(f)) return "[the library] ";
        if (Scholars.busy(f)) return "[its studies] ";
        if (Crier.busy(f)) return "[crying the news] ";
        if (Culture.busy(f)) return "[the town's culture] ";
        if (ShoppingTrips.underWay(f)) return "[a shopping trip] ";
        if (PitStep.digging(f)) return "[digging out of a pit] ";
        return "";
    }

    /** The kind of a census reason (what comes before its colon). */
    public static String kind(String why) {
        int c = why.indexOf(':');
        return c < 0 ? why : why.substring(0, c);
    }

    /** The game's sleeping check: a folk lying on its floor spot is asleep, bed or none. */
    @SubscribeEvent
    public static void canContinue(CanContinueSleepingEvent e) {
        if (e.mayContinueSleeping() || !(e.getEntity() instanceof VillageFolkEntity f)) return;
        BlockPos at = LYING.get(f.getUUID());
        if (at != null && f.getSleepingPos().map(at::equals).orElse(false)) e.setContinueSleeping(true);
    }

    private static boolean taken(AssistantEntity f, BlockPos p) {
        for (Map.Entry<UUID, BlockPos> e : LYING.entrySet()) {
            if (!e.getKey().equals(f.getUUID()) && e.getValue().distManhattan(p) <= 1) return true;
        }
        long night = nightOf(f.level().getDayTime());
        for (Map.Entry<UUID, Spot> e : SPOTS.entrySet()) {
            if (e.getKey().equals(f.getUUID()) || e.getValue().at == null || e.getValue().night != night) continue;
            if (e.getValue().at.distManhattan(p) <= 1) return true;
        }
        return false;
    }

    /** A floor to stand on: solid under, two clear over, no water, not a doorway. */
    static boolean standable(net.minecraft.world.level.Level level, BlockPos p) {
        if (!Arrived.at(level, p)) return false;                        // [wait461]
        BlockState feet = level.getBlockState(p), head = level.getBlockState(p.above());
        // [tp50] A carpet is floor to lie on (the upper rooms are carpeted between the beds: no floor up there at all, and a folk
        // wedged upstairs with its bed across the town found none to lie on).
        net.minecraft.world.phys.shapes.VoxelShape under = feet.getCollisionShape(level, p);
        if (!under.isEmpty() && under.max(Direction.Axis.Y) > 0.1 || !head.getCollisionShape(level, p.above()).isEmpty()) return false;
        if (!feet.getFluidState().isEmpty() || feet.getBlock() instanceof net.minecraft.world.level.block.DoorBlock) return false;
        if (feet.getBlock() instanceof net.minecraft.world.level.block.BedBlock) return false;
        // [fix78] The floor, not the top of the shelves: a storehouse's units (a chest, a barrel, a furnace) are solid on top, and two
        // folk with no bed were sent up on them, stuck between two rows, and stood the night out on the square.
        BlockState under0 = level.getBlockState(p.below());
        return !under0.hasBlockEntity() && under0.isFaceSturdy(level, p.below(), Direction.UP);
    }

    private static boolean hearth(BlockState st) {
        return st.is(Blocks.FURNACE) || st.is(Blocks.SMOKER) || st.is(Blocks.BLAST_FURNACE) || st.is(Blocks.CAMPFIRE) || st.is(Blocks.SOUL_CAMPFIRE);
    }

    /**
     * The floor it lies down on: round its house's anchor (else its work's ground in the town, else the heart), with a roof
     * over it, room beside it to lie along, by a hearth if there is one, nearest the middle of the house; none already
     * tried tonight, none another lies on.
     */
    @Nullable
    static BlockPos choose(ServerLevel level, VillageFolkEntity f, Spot s, boolean here) {
        BlockPos base = here ? f.blockPosition() : Homes.homeOf(f);
        if (base == null && f.workZone() != null && f.villageCentre() != null
                && f.workZone().center().distSqr(f.villageCentre()) < 64 * 64) base = f.workZone().center();
        if (base == null) base = f.getHome();
        if (base == null) base = f.villageCentre();
        if (base == null) base = f.blockPosition();
        s.more = false;
        s.searched = false;
        BlockPos at = s.looked.contains(base) ? null : floorRound(level, f, s, base, 6);
        if (at != null) return at;
        s.looked.add(base);
        if (s.searched) { s.more = true; return null; }                     // [search433] (one search a look)
        // [fix78] No roof about there: the town's heart is an open square (and a child's home is its family's, who may have no bed
        // either), and one with no house stood the night out on it with the storehouse and the shelter empty across the street.
        // Under the town's nearest roofs then, its public ones before its neighbours' houses.
        for (BlockPos roof : roofs(level, f, s)) {
            at = floorRound(level, f, s, roof, 6);
            Homes.Home h = at == null ? null : Homes.homeAt(f.ownerId(), at);
            if (at != null && (h == null || h.tenure != Homes.Tenure.PLAYER)) return at;      // (never a player's own house)
            s.looked.add(roof);
            s.more = true;
            if (s.searched) return null;                                    // [search433]
        }
        return null;
    }

    /** [fix78] The town's roofs a folk could be put up under, a few of them: its public buildings first, then the houses,
     *  each the nearest the folk first; not one found tonight to have no floor to lie on, nor one it has looked under. */
    private static java.util.List<BlockPos> roofs(ServerLevel level, VillageFolkEntity f, Spot s) {
        UUID town = f.ownerId();
        if (town == null) return java.util.List.of();
        long night = nightOf(level.getDayTime());
        BARE.values().removeIf(n -> n != night);
        java.util.TreeMap<Double, BlockPos> near = new java.util.TreeMap<>();
        for (com.jrpetty.mcassistant.village.Ledger.Building b : com.jrpetty.mcassistant.village.Ledger.buildings(town)) {
            BlockPos a = b.anchor();
            double d = a.distSqr(f.blockPosition());
            if (d > 96 * 96 || BARE.containsKey(a) || s.looked.contains(a) || !Arrived.at(level, a)) continue;
            boolean house = Homes.isHome(b.structure()) || b.structure().equals("terrace") || b.structure().equals("flats");
            near.put(d + (house ? 1.0E6 : 0.0) + a.getX() * 1.0E-7, a);
            if (near.size() > ROOFS) near.pollLastEntry();
        }
        return new java.util.ArrayList<>(near.values());
    }

    /** [fix78] The most of the town's roofs looked under at a look, and those with no floor to lie on at all (the well, the wall), by night. */
    private static final int ROOFS = 4;
    /** [fix78] Ticks between one look under a few roofs and the next. */
    private static final int NEXT_ROOFS = 40;
    private static final Map<BlockPos, Long> BARE = new ConcurrentHashMap<>();

    /** The best floor round this spot it can walk to (so many of them tried), or null. */
    @Nullable
    private static BlockPos floorRound(ServerLevel level, VillageFolkEntity f, Spot s, BlockPos base, int paths) {
        if (!Arrived.at(level, base)) return null;
        boolean any = false;
        java.util.TreeMap<Double, BlockPos> ranked = new java.util.TreeMap<>();
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dz = -REACH; dz <= REACH; dz++) {
                for (int dy = -DEPTH; dy <= DEPTH; dy++) {
                    q.set(base.getX() + dx, base.getY() + dy, base.getZ() + dz);
                    if (!Arrived.at(level, q) || !standable(level, q) || !indoors(level, q)) continue;   // [tp50] properly indoors
                    any = true;
                    BlockPos p = q.immutable();
                    if (s.tried.contains(p) || taken(f, p)) continue;
                    int beside = 0;
                    for (Direction d : Direction.Plane.HORIZONTAL) if (standable(level, p.relative(d))) beside++;
                    if (beside == 0) continue;
                    // [folk80] In a corner or along a wall before the middle of the floor: nobody lies down beside another, so the
                    // first of a young town's bedless, down in the middle of its storehouse, had the whole floor of it to itself,
                    // and the other three stood the night out on the square.
                    double score = dx * dx + dz * dz + dy * dy * 4.0 + beside * 6.0;
                    for (Direction d : Direction.Plane.HORIZONTAL) {
                        BlockPos n = p.relative(d);
                        if (level.getBlockState(n).getBlock() instanceof net.minecraft.world.level.block.DoorBlock) score += 40;   // in the way through
                    }
                    if (ranked.size() >= 6 && score >= ranked.lastKey()) continue;
                    // By the fire: a hearth within a couple of steps.
                    fire:
                    for (int hx = -2; hx <= 2; hx++) for (int hz = -2; hz <= 2; hz++) {
                        if (hearth(level.getBlockState(p.offset(hx, 0, hz)))) { score -= 30; break fire; }
                    }
                    ranked.put(score + (dx * 31 + dz) * 1.0E-6, p);
                    if (ranked.size() > 6) ranked.pollLastEntry();
                }
            }
        }
        if (!any) BARE.put(base.immutable(), nightOf(level.getDayTime()));
        // The best of them it can walk to (a floor in a room it has no way into is no bed for the night).
        boolean near = f.blockPosition().distSqr(base) < 48 * 48;
        java.util.Set<BlockPos> some = new java.util.LinkedHashSet<>();
        for (BlockPos p : ranked.values()) {
            if (!near) { s.unproved = true; return p; }
            if (paths-- <= 0) break;
            some.add(p);
        }
        if (some.isEmpty()) return null;
        // [search433] One search for them all: whichever it comes to first will do. (A search for each, six in one room there is no way
        // into, and the same again under the next four roofs, all in one tick: a folk with no bed stopped the whole game for up to a second.)
        s.searched = true;
        net.minecraft.world.level.pathfinder.Path path = f.getNavigation().createPath(some, 0);
        if (path != null && path.canReach()) {
            if (some.contains(path.getTarget())) return path.getTarget();
            return some.iterator().next();
        }
        s.tried.addAll(some);
        return null;
    }
}
