package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;

import javax.annotation.Nullable;
import java.util.Set;

/**
 * How folk find their way: the game's own ground navigation, made to look further. A
 * plot sixty or a hundred blocks out, the walk home to bed, the trip to the storehouse —
 * the game's search stops at its follow range (sixty-four blocks) and hands back half a
 * path that ends at a cliff or a riverbank. This searches out to {@link #REACH} blocks
 * with two and a half times the nodes, so a long walk is planned whole, round the hill
 * rather than up against it. (The follow range itself is left alone: it is also how far a
 * folk notices a foe, and that should not grow.)
 */
public class FolkNavigation extends GroundPathNavigation {

    /** How far a path is searched, in blocks. */
    public static final float REACH = 112.0F;

    public FolkNavigation(Mob mob, Level level) {
        super(mob, level);
        setMaxVisitedNodesMultiplier(2.5F);
    }

    /** The game's own path finder over the game's own walking rules (GroundPathNavigation's), with an evaluator that
     *  works each place out once a search rather than a dozen times (FolkNodeEvaluator): the same paths, cheaper. */
    @Override
    protected net.minecraft.world.level.pathfinder.PathFinder createPathFinder(int maxVisitedNodes) {
        this.nodeEvaluator = new FolkNodeEvaluator();
        this.nodeEvaluator.setCanPassDoors(true);
        return new net.minecraft.world.level.pathfinder.PathFinder(this.nodeEvaluator, maxVisitedNodes);
    }

    /** [sf] The last place the careful plan could not reach, and when: planned at full drop straight away for a while. */
    /** The last few places no careful way was found to, and when. */
    private final BlockPos[] looseTo = new BlockPos[KEPT];
    private final long[] looseAt = new long[KEPT];

    // ------------------------------------------------------------ [scale] the server's budget for path searches

    /** The server tick the budget below is being spent in, and how much of it is spent (ns). */
    private static long budgetTick = Long.MIN_VALUE;
    private static long spentNanos;
    /** Searches put off for want of budget, all told (the perf probes read it). */
    private static long deferredInAll;
    /** A folk put off this many ticks running searches whatever the budget: nobody waits long. */
    private static final int MOST_DEFERRED_TICKS = 2;
    /** [turn461] And one that asks this many ticks after it was first put off is not put off again. */
    private static final int ASKS_AGAIN = 5;
    /** The tests' own: this tick's budget spent. */
    public static void spendForTests(net.minecraft.server.MinecraftServer server) {
        budgetTick = server.getTickCount();
        spentNanos = Long.MAX_VALUE / 2;
    }
    /** A folk this near a player is never put off: what a player watches is as it always was. */
    private static final double WATCHED = 32.0;
    /** The last tick this folk's search was put off, and how many ticks running it has been. */
    private long deferredAt = Long.MIN_VALUE;
    private int deferredRun;
    /** [turn461] The tick it was first put off since it last had its turn (-1: it is waiting for none). */
    private long waitsSince = -1;
    /** [next467] And the place it asked for the way to then. */
    @Nullable private BlockPos waitsFor;
    /** [next467] One that has not asked for it again in this many ticks has given it up. */
    private static final int GIVEN_UP = 200;
    /** [turn461] The tick it was let plan whatever the budget. */
    private long turnAt = Long.MIN_VALUE;

    /**
     * Are the savings for scale in force (FolkLod.scaling)? Everywhere but the game tests' server, where only a test
     * that asks has them: a search put off by a busy machine's clock, or a walk re-planned later because nobody is
     * near (nobody ever is, in a test), would make the other features' tests depend on them.
     */
    private boolean scaling() {
        return FolkLod.scaling(this.level);
    }

    /** How many folk path searches have been put off a tick for want of budget since the server started. */
    public static long deferredInAll() {
        return deferredInAll;
    }

    /**
     * May this folk search for a path now? Yes while the tick's budget (pathBudgetMs, server-wide) lasts, for a folk
     * near a player, for one already put off two ticks running, and for the walk it is on (asked again for the same
     * place, the game hands back the path it has, at no cost). Otherwise it is put off to the next tick: no path, so
     * the folk stands a tick and asks again, as it does whenever a walk ends short. Bounds the ticks when many folk
     * set out at once (the morning, the bell) at a few milliseconds of searching.
     */
    private boolean mayPlan(Set<BlockPos> targets) {
        long tick = this.level.getServer() == null ? 0 : this.level.getServer().getTickCount();
        if (tick != budgetTick) {
            budgetTick = tick;
            spentNanos = 0;
        }
        long budget = com.jrpetty.mcassistant.AssistantConfig.pathBudgetMs() * 1_000_000L;
        if (budget <= 0 || spentNanos < budget || !scaling()) {
            deferredRun = 0;
            // [next467] Its turn kept for the walk it waits for: a stroll found a way to in a quiet tick between put it at the back of the queue
            // again, and the walk it had been told to ask for again was never looked for while the town was busy.
            if (waitsFor == null || tick - waitsSince > GIVEN_UP || targets.stream().anyMatch(t -> t.distSqr(waitsFor) <= 9.0)) {
                waitsSince = -1;
                waitsFor = null;
            }
            return true;
        }
        if (this.path != null && !this.path.isDone() && getTargetPos() != null && targets.contains(getTargetPos())) return true;
        // [turn461] Put off two ticks running; or put off once, and back after a while: its turn has come. (One that asks every few seconds was
        // never there two ticks running. Of an evening with three hundred on their way home a hundred and twenty were told to ask again until
        // the watch on their walk set them down beside their beds.)
        if (turnAt == tick) return true;                          // (the look whether there is a way, and the walk sent on it)
        if (deferredAt == tick - 1 && deferredRun >= MOST_DEFERRED_TICKS || waitsSince >= 0 && tick - waitsSince >= ASKS_AGAIN) {
            deferredRun = 0;
            waitsSince = -1;
            waitsFor = null;
            turnAt = tick;
            return true;
        }
        if (this.level.getNearestPlayer(this.mob, WATCHED) != null || Blink.seen(this.mob)) return true;   // [tp43] in sight: never put off
        deferredRun = deferredAt == tick - 1 ? deferredRun + 1 : 1;
        deferredAt = tick;
        if (waitsSince < 0 || tick < waitsSince) {
            waitsSince = tick;
            waitsFor = targets.isEmpty() ? null : targets.iterator().next().immutable();
        }
        deferredInAll++;
        return false;
    }

    /** [scale] Out of a player's close sight, a walk is planned again for a block changed by it at most this often
     *  (the game's own is once a second): a farmer's tilling beside a neighbour's path re-planned it every second. */
    private static final long UNWATCHED_RECOMPUTE_TICKS = 60L;

    /**
     * [scale] The game re-plans a walk whenever a block changes beside it, once a second at most. Out of a player's close
     * sight, once in three: the walk goes on as planned meanwhile (as it does for the second the game waits), and a
     * block that truly bars it is met by the walk's own stuck checks as ever.
     */
    @Override
    public void recomputePath() {
        if (this.level.getGameTime() - this.timeLastRecompute < UNWATCHED_RECOMPUTE_TICKS && scaling()
                && this.level.getNearestPlayer(this.mob, WATCHED) == null) return;
        super.recomputePath();
    }

    /** [smooth113] How far a short look round goes, in steps. */
    private static final float SHORT_LOOK = 40.0F;
    private boolean shortLook;

    /**
     * [smooth113] Toward a place near by that is known to have no way to it (an ore in the rock, a log up in a crown): as near as a short look
     * round finds. The whole look, a hundred and twelve blocks about, is twice the longest a server's tick ought to be, and finds nothing more.
     */
    public boolean toward(double x, double y, double z, double speed) {
        shortLook = true;
        try {
            return moveTo(x, y, z, speed);
        } finally {
            shortLook = false;
        }
    }

    /** [smooth113] How near a changed block must be to what is left of a walk to have it planned again. */
    private static final int BESIDE = 2;

    /**
     * [smooth113] The game re-plans a walk for any block changed in a ball round the middle of it, as wide as the walk is long: a leaf
     * falling off a tree fifty blocks to one side of a long walk had the whole of it searched for again. Here, only for a block beside the
     * way still to go. A walk that does not reach is as the game has it: a change anywhere about might open the way.
     */
    @Override
    public boolean shouldRecomputePath(BlockPos pos) {
        if (!super.shouldRecomputePath(pos)) return false;
        Path p = this.path;
        if (p == null || !p.canReach() || p == this.travelPath) return true;
        for (int i = Math.max(0, p.getNextNodeIndex() - 1); i < p.getNodeCount(); i++) {
            net.minecraft.world.level.pathfinder.Node n = p.getNode(i);
            if (Math.abs(n.x - pos.getX()) <= BESIDE && Math.abs(n.z - pos.getZ()) <= BESIDE && pos.getY() >= n.y - 2 && pos.getY() <= n.y + 3) return true;
        }
        return false;
    }

    // ------------------------------------------------------------ [scale] walks out of everybody's sight (FolkLod)

    /** A walk shorter than this is walked: it costs little, and it is mostly a step about a field or a bench. */
    private static final double TRAVEL_FROM = 8.0;
    /** A route is this much longer than the straight line, about (round the houses, along the streets). */
    private static final double DETOUR = 1.2;
    /** How fast a folk's body goes on the flat at a given speed (blocks a tick per speed squared: the game's
     *  ground friction and its mobs' walking, worked through: 0.32 walks 0.30 blocks a tick). */
    private static final double PACE = 2.92;
    /** The slowest and fastest a travelled walk goes, blocks a tick. */
    private static final double SLOWEST = 0.05, FASTEST = 0.6;
    /** How often a walk under way looks whether it has gone out of sight (then the rest may be travelled). */
    private static final int LOOK_EVERY = 20;

    /** Where a travelled walk ends, and the game tick it gets there (-1: not yet reckoned, the speed not yet set). */
    @Nullable private BlockPos travelTo;
    @Nullable private Path travelPath;
    /** Where the walk is going, when the travel is only its part out of sight (then walked on from the edge of it). */
    @Nullable private net.minecraft.world.phys.Vec3 travelGoal;
    /** Where and when the travel set out: a travel sent somewhere else on the way keeps its time on the road. */
    @Nullable private net.minecraft.world.phys.Vec3 travelFrom;
    private long travelStart;
    /** A travel stopped (a goal that stops its walk and asks again): where it was going, and when it stopped. */
    @Nullable private BlockPos stoppedTo;
    private long stoppedAt;
    /** Asked again for the same place this soon after stopping, the travel picks up where it was. */
    private static final long RESUME_TICKS = 20L;
    /**
     * [raise466] And for a place this near the last one: the same road, as far as the time on it goes. (Two askers at once, a works that sends it to
     * its tree and the walk that takes it round by a stop ten blocks short, each stopped the other's walk and began its own: a hand called to plant
     * a sapling thirty blocks off stood at the head of a bed for two thousand seven hundred ticks, setting out.)
     */
    private static final double SAME_ROAD = 16.0;
    private long arriveAt = -1;
    /** Walks travelled all told (the perf probes read it). */
    private static long travelledInAll;

    /** Is a walk being travelled out of sight just now (the folk stands where it set out till it is there)? */
    public boolean travelling() {
        return travelTo != null && this.path != null && this.path == travelPath && !this.path.isDone();
    }

    /** [stale461] Travelling to the edge of sight, to go on from there to this place? */
    boolean goesOnTo(BlockPos to) {
        return this.travelGoal != null && this.travelGoal.distanceToSqr(to.getX() + 0.5, to.getY(), to.getZ() + 0.5) <= 12.0;
    }

    /** [health] Travels that ended with the folk in a block or in the water (should be none), and the last of them. */
    private static long badLandings;
    @Nullable private static String lastBadLanding;

    /** [health] A travel's end looked at: the folk set down clear of every block, and dry. */
    private void landed(BlockPos to) {
        boolean clear = this.level.noCollision(this.mob, this.mob.getBoundingBox().deflate(0.05));
        if (clear && !this.mob.isInWaterOrBubble()) return;
        badLandings++;
        lastBadLanding = (this.mob instanceof AssistantEntity a ? a.getAssistantName() : "a folk") + " at " + to.toShortString()
            + (clear ? " in the water" : " in " + this.level.getBlockState(to));
    }

    /** [health] Tests: how many travels have ended in a block or the water, and the last such (or null). */
    public static long badLandings() {
        return badLandings;
    }

    @Nullable
    public static String lastBadLanding() {
        return lastBadLanding;
    }

    /** How many walks have been travelled out of sight since the server started. */
    public static long travelledInAll() {
        return travelledInAll;
    }

    /** Walk to a place: travelled if nobody can see either end (FolkLod), else walked as ever. */
    @Override
    public boolean moveTo(double x, double y, double z, double speed) {
        counted(x, z);
        if (travel(x, y, z, speed)) return true;
        sent = true;
        try {
            return super.moveTo(x, y, z, speed);
        } finally {
            sent = false;
        }
    }

    @Override
    public boolean moveTo(double x, double y, double z, int accuracy, double speed) {
        counted(x, z);
        if (travel(x, y, z, speed)) return true;
        sent = true;
        try {
            return super.moveTo(x, y, z, accuracy, speed);
        } finally {
            sent = false;
        }
    }

    // ------------------------------------------------------------ [smooth113] sent to the same place over and over

    /** In the middle of being sent somewhere (a way only asked about, to see if there is one, is never held back). */
    private boolean sent;
    /** The last few places it was sent (two things that send it two ways turn about are the usual cause of it), how many more times it may look for the way to each at once, and
     *  when that was last reckoned. */
    private final BlockPos[] sentTo = new BlockPos[KEPT];
    private final double[] looks = new double[KEPT];
    private final long[] looksAt = new long[KEPT];
    /** [again444] Where it stood when it last looked for each, and how many looks running have left it there. */
    private final BlockPos[] lookedFrom = new BlockPos[KEPT];
    private final int[] noNearer = new int[KEPT];
    /** So many times at once, and then no more than once in so many ticks. */
    private static final double AT_ONCE = 6.0, LOOK_AGAIN = 10.0;
    /** Who sends it, for the log: the mod's own calls that led here, the nearest first. */
    private static String senders() {
        return StackWalker.getInstance().walk(w -> w.filter(f -> f.getClassName().startsWith("com.jrpetty.mcassistant.") && !f.getClassName().endsWith(".FolkNavigation"))
            .limit(4).map(f -> f.getClassName().substring(f.getClassName().lastIndexOf('.') + 1) + "." + f.getMethodName() + ":" + f.getLineNumber())
            .collect(java.util.stream.Collectors.joining(" < ")));
    }

    // [street426] For the log, with -Dmca.walks=x,z,r: who sends folk to within r of there from outside it, and who stops those setting out
    // from it. (Two hundred of a town of three hundred stood in the middle of its square of a Sunday, sent off it over and over.)
    private static final int[] TRACED = watched();
    private static final java.util.Map<String, Integer> CALLS = new java.util.concurrent.ConcurrentHashMap<>();
    private static long callsSaid;

    @Nullable
    private static int[] watched() {
        String s = System.getProperty("mca.walks");
        if (s == null || s.isEmpty()) return null;
        String[] p = s.split(",");
        return new int[] { Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim()), Integer.parseInt(p[2].trim()) };
    }

    private static boolean near(double x, double z) {
        return Math.abs(x - TRACED[0]) <= TRACED[2] && Math.abs(z - TRACED[1]) <= TRACED[2];
    }

    private void counted(double x, double z) {
        if (TRACED == null || this.level.isClientSide) return;
        boolean here = near(this.mob.getX(), this.mob.getZ()), there = near(x, z);
        if (here != there) CALLS.merge((there ? "in: " : "out: ") + senders(), 1, Integer::sum);
        saySoFar();
    }

    private void saySoFar() {
        long now = this.level.getGameTime();
        if (now - callsSaid < 600L && now >= callsSaid) return;
        callsSaid = now;
        com.mojang.logging.LogUtils.getLogger().info("[MCA-WALKS] {}", CALLS.entrySet().stream().sorted(java.util.Map.Entry.<String, Integer>comparingByValue().reversed())
            .limit(14).map(e -> e.getValue() + " " + e.getKey()).collect(java.util.stream.Collectors.joining(" | ")));
        CALLS.clear();
    }

    /** [again444] Is it still where it last looked for this one from? */
    private boolean still(int at) { return lookedFrom[at] != null && lookedFrom[at].distSqr(this.mob.blockPosition()) <= 2.0; }

    private int heldBack;
    private long heldSaid = Long.MIN_VALUE / 2;

    /** [way430] What a plain look for the way there finds, in a few words (the log: a walk home that came to nothing). Whatever the budget. */
    String lookNote(BlockPos to) {
        Path p = plan(new java.util.LinkedHashSet<>(java.util.List.of(to)), 8, false, 1);
        if (p == null) return "no way";
        net.minecraft.world.level.pathfinder.Node end = p.getEndNode();
        return p.canReach() ? "there in " + p.getNodeCount() : "as far as " + (end == null ? "nowhere" : end.asBlockPos().toShortString()) + " in " + p.getNodeCount();
    }

    /**
     * May it look for the way to this place now? A walk that something else stops the moment it begins is asked for again the next tick, and the
     * way, which is there every time, is found every time: one folk with a load for the stores was a twentieth of a town's day. It
     * goes on being asked for; it is looked for twice a second. [again444] And one that has stood on the same spot through half a dozen looks (a place
     * somebody else is standing on, a step it cannot take), less and less often, down to once in three seconds, till it has moved.
     */
    private boolean mayLook(BlockPos to, long now) {
        int at = -1;
        for (int i = 0; i < KEPT && at < 0; i++) if (sentTo[i] != null && sentTo[i].distSqr(to) <= 2.0) at = i;
        if (at < 0 || now < looksAt[at]) {
            if (at < 0) at = spare(sentTo, looksAt);
            sentTo[at] = to.immutable();
            looks[at] = AT_ONCE;
            lookedFrom[at] = null;
            noNearer[at] = 0;
        } else {
            looks[at] = Math.min(AT_ONCE, looks[at] + (now - looksAt[at]) / (LOOK_AGAIN * com.jrpetty.mcassistant.village.VillageMath.lookSlower(still(at) ? noNearer[at] : 0)));
        }
        looksAt[at] = now;
        if (looks[at] >= 1.0) {
            looks[at] -= 1.0;
            noNearer[at] = still(at) ? noNearer[at] + 1 : 0;
            lookedFrom[at] = this.mob.blockPosition();
            return true;
        }
        if (++heldBack >= 100 && now - heldSaid > 2400L) {
            heldBack = 0;
            heldSaid = now;
            com.mojang.logging.LogUtils.getLogger().info("[MCA-SAMEWALK] {} is sent to {} over and over ({} blocks off) by {}", this.mob instanceof VillageFolkEntity f ? f.whoForTheLog() : "somebody",
                to.toShortString(), Math.round(Math.sqrt(to.distSqr(this.mob.blockPosition()))), senders());
        }
        return false;
    }

    /**
     * A walk out of everybody's sight, taken as travel: a village folk on its own business (not hired, fighting, riding
     * or on a lead), going further than {@link #TRAVEL_FROM} and no further than a search would reach, from out of
     * sight. Going somewhere out of sight too, it travels all the way (to the target or a block beside it it can stand
     * on); going into sight, it travels as far as the edge of sight and walks the rest from there. True if so.
     */
    private boolean travel(double x, double y, double z, double speed) {
        if (!(this.mob instanceof VillageFolkEntity f) || f.ownerId() == null || f.isHired() || f.getTarget() != null
                || f.isPassenger() || f.isLeashed() || f.isInWaterOrBubble() || !f.onGround()) return false;
        // [sportfix] Never at a game: its own errand's walk, asked for under the game and stopped by it each tick, had its time
        // run on till the player was set down at home mid-match, a hundred blocks from the court.
        if (Sport.busy(f)) return false;
        // Asked again for where it is already going (a goal re-issues its walk every tick): the travel goes on.
        if (travelling() && (this.travelGoal != null ? this.travelGoal.distanceToSqr(x, y, z) : this.travelTo.distToCenterSqr(x, y, z)) <= 3.0) {
            this.speedModifier = speed;
            return true;
        }
        double d2 = f.distanceToSqr(x, y, z);
        if (d2 < TRAVEL_FROM * TRAVEL_FROM || d2 > REACH * REACH || !FolkLod.unseen(f) || Blink.seen(f)) return false;   // [tp43]
        if (leading(f)) return false;                                          // [idle417]
        net.minecraft.world.phys.Vec3 goal = new net.minecraft.world.phys.Vec3(x, y, z);
        if (FolkLod.unseenAt(this.level, x, y, z) && !Blink.seenAt(this.level, x, z, FolkLod.EDGE_MARGIN)) {
            BlockPos to = FolkLod.standAt(this.level, BlockPos.containing(x, y, z), f.position());
            return to != null && travelTo(to, null, speed);
        }
        BlockPos edge = FolkLod.edgeOfSight(this.level, f.position(), goal);
        return edge != null && edge.distToCenterSqr(f.position()) >= TRAVEL_FROM * TRAVEL_FROM && travelTo(edge, goal, speed);
    }

    /**
     * [idle417] Has it a beast coming along behind it, on a lead or after what is in its hand? Then every step is walked, seen or not: a
     * rancher with a wild horse at its heels travelled thirty blocks on, the horse left standing where it was, and went back for it, and
     * so on till dusk. Towns a week old had not a horse to their name.
     */
    private static boolean leading(VillageFolkEntity f) {
        if (Stables.coaxing(f) || Drover.leads(f)) return true;
        return !f.level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, f.getBoundingBox().inflate(12.0),
            m -> m.isLeashed() && m.getLeashHolder() == f).isEmpty();
    }

    /** Travel to this block, and (goal not null) walk on from it to the goal. */
    private boolean travelTo(BlockPos to, @Nullable net.minecraft.world.phys.Vec3 goal, double speed) {
        boolean onTheWay = travelling();
        net.minecraft.world.level.pathfinder.Node end = new net.minecraft.world.level.pathfinder.Node(to.getX(), to.getY(), to.getZ());
        Path travel = new Path(java.util.List.of(end), to, true);
        if (!super.moveTo(travel, speed)) return false;
        this.travelTo = to;
        this.travelPath = this.path;
        this.travelGoal = goal;
        this.arriveAt = -1;
        // Sent somewhere else on the way (a goal that picks a fresh spot each time it asks): the time already on the
        // road counts, as the steps already taken would have.
        // Or stopped a moment ago on its way to the same place (a goal that stops and asks again each tick): the same.
        long now = this.level.getGameTime();
        boolean resumed = !onTheWay && this.stoppedTo != null && now - this.stoppedAt <= RESUME_TICKS
            && this.stoppedTo.distSqr(to) <= SAME_ROAD * SAME_ROAD && this.travelFrom != null
            && this.travelFrom.distanceToSqr(this.mob.position()) < 16.0;       // [lake455] put somewhere else since: another road
        if (!onTheWay && !resumed) {
            this.travelFrom = this.mob.position();
            this.travelStart = now;
            travelledInAll++;
        }
        this.stoppedTo = null;
        return true;
    }

    /**
     * A walk under way that has gone out of everybody's sight and is going somewhere out of sight: the rest of it is
     * travelled. Looked at once a second.
     */
    private void travelTheRest() {
        if ((this.level.getGameTime() + this.mob.getId()) % LOOK_EVERY != 0) return;
        BlockPos target = getTargetPos();
        if (target == null || this.path == null || this.path.isDone() || !this.path.canReach()) return;
        if (!FolkLod.unseenAt(this.level, target.getX() + 0.5, target.getY(), target.getZ() + 0.5)
                || Blink.seenAt(this.level, target.getX() + 0.5, target.getZ() + 0.5, FolkLod.EDGE_MARGIN)) return;   // [tp43]
        travel(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, this.speedModifier);
    }

    /** A travelled walk counts its time, and at its end the folk is there; one a player comes to see is walked on. */
    @Override
    public void tick() {
        if (this.travelTo != null) {
            if (!travelling()) {
                this.travelTo = null;
            } else {
                travelTick();
                return;
            }
        }
        if (!this.level.isClientSide && FolkLod.scaling(this.level)) travelTheRest();
        if (travelling()) return;
        if (!this.level.isClientSide && FolkWays.goingDown(this.mob, this.path)) return;   // [access-3] down a ladder
        if (!this.level.isClientSide && FolkWays.goingUp(this.mob, this.path)) return;     // [fix78] and up one
        super.tick();
    }

    /**
     * [work97] What comes along with it: whoever or whatever is on a lead in its hand, and an animal following the feed it holds out.
     * A rancher with a cow behind it, out of everybody's sight, was at its pasture in a minute and the cow was where it had
     * been: out in the country, where nobody is looking, no animal was ever got home.
     */
    private java.util.List<Mob> withIt() {
        java.util.UUID called = this.mob instanceof VillageFolkEntity f ? Drover.following(f) : null;
        return this.level.getEntitiesOfClass(Mob.class, this.mob.getBoundingBox().inflate(10.0), m -> m != this.mob && m.isAlive() && !m.isPassenger()
            && (m.isLeashed() && m.getLeashHolder() == this.mob || called != null && called.equals(m.getUUID()) && m.distanceToSqr(this.mob) < 7.0 * 7.0));
    }

    private void travelTick() {
        long now = this.level.getGameTime();
        BlockPos to = this.travelTo;
        if (this.arriveAt < 0) {
            double speed = this.speedModifier * this.mob.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
            double pace = Math.max(SLOWEST, Math.min(FASTEST, PACE * speed * speed));
            net.minecraft.world.phys.Vec3 from = this.travelFrom != null ? this.travelFrom : this.mob.position();
            this.arriveAt = this.travelStart + (long) Math.ceil(Math.sqrt(to.distToCenterSqr(from)) * DETOUR / pace);
        }
        if (now >= this.arriveAt) {
            this.travelTo = null;
            net.minecraft.world.phys.Vec3 goal = this.travelGoal;
            this.travelGoal = null;
            if (FolkLod.standable(this.level, to) && Blink.mayJumpTo(this.mob, to.getX() + 0.5, to.getZ() + 0.5, "travel out of sight")) {   // [tp43]
                java.util.List<Mob> along = withIt();
                this.mob.teleportTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
                this.mob.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                for (Mob m : along) {
                    m.teleportTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5);
                    m.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                    m.getNavigation().stop();
                }
                landed(to);                                                     // [health] where travels end, for the tests
                this.path.setNextNodeIndex(this.path.getNodeCount());
                // Come to the edge of sight: the rest of the way is walked.
                if (goal != null) {
                    double sp = this.speedModifier;
                    this.path = null;
                    super.moveTo(goal.x, goal.y, goal.z, sp);
                }
            } else {
                // The ground changed while it was on its way: it walks from where it is.
                double sp = this.speedModifier;
                this.path = null;
                super.moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, sp);
            }
            return;
        }
        // Somebody has come into sight of it: the rest of the way is walked, seen (looked at every tick: a player
        // can come over a hill, or out of a door, in any one).
        if (!FolkLod.unseen(this.mob) || Blink.seen(this.mob)) {                // [tp43] within a player's sight
            net.minecraft.world.phys.Vec3 goal = this.travelGoal != null ? this.travelGoal : net.minecraft.world.phys.Vec3.atBottomCenterOf(to);
            this.travelTo = null;
            this.travelGoal = null;
            double sp = this.speedModifier;
            this.path = null;
            super.moveTo(goal.x, goal.y, goal.z, sp);
        }
    }

    @Override
    public void stop() {
        if (travelling()) {
            this.stoppedTo = this.travelTo;
            this.stoppedAt = this.level.getGameTime();
            if (TRACED != null && near(this.mob.getX(), this.mob.getZ())) CALLS.merge("stop: " + senders(), 1, Integer::sum);
        }
        this.travelTo = null;
        this.travelGoal = null;
        super.stop();
    }

    // ------------------------------------------------------------ [lag79] a walk that ended short is not looked for again at once

    /** Where the last search that got it no nearer was for and from, till when it is not made again, and how many there have been running. */
    /** [lag79] How many places a folk cannot get to it keeps in mind: a long walk asks for a stop on the way and then for its end,
     *  turn about, and a hand at the levelling for one spot after another. */
    private static final int KEPT = 4;
    /** Places this near one another (squared) are one: the next block of the same bank is no nearer than the last. */
    private static final double SAME_PLACE = 36.0;
    private final BlockPos[] shortTo = new BlockPos[KEPT], shortFrom = new BlockPos[KEPT];
    private final long[] shortUntil = new long[KEPT];
    private final int[] shortRun = new int[KEPT];
    /** [smooth113] How far it had still to go to each, when it was last looked for in vain. */
    private final double[] shortLeft = new double[KEPT];
    /** [smooth113] How far it may have paced about since, and how much nearer it must have come, for it to be the same ask over again. */
    private static final double PACED = 6.0, NEARER = 1.5;

    /** Which of the places kept in mind this is, or -1. */
    private static int kept(BlockPos[] places, BlockPos to) {
        for (int i = 0; i < places.length; i++) if (places[i] != null && places[i].distSqr(to) <= SAME_PLACE) return i;
        return -1;
    }

    /** Where to keep a new one: an empty place, else the oldest. */
    private static int spare(BlockPos[] places, long[] when) {
        int at = 0;
        for (int i = 0; i < places.length; i++) {
            if (places[i] == null) return i;
            if (when[i] < when[at]) at = i;
        }
        return at;
    }
    /** The longest a folk stands before it looks again for a way that was not there: three seconds. */
    private static final long LONGEST_WAIT = 60L;
    private boolean searched;
    /** Searches not made again, since the start (the tests and the log). */
    private static volatile long sparedInAll;

    public static long sparedInAll() {
        return sparedInAll;
    }

    /** [perch91] The way to a chest, a bench or a counter ends beside it, not up on it (FolkWays.fitting). */
    @Nullable
    @Override
    public Path createPath(BlockPos pos, int accuracy) {
        // [smooth113] No looking at ground that is not in the world yet: a miner sent back to its mine in the first seconds after the world was
        // loaded stopped the whole game for two seconds while the far end was fetched. (The game's own way-finder answers "no way" there.)
        if (!Arrived.here(this.level, pos)) return null;
        if (this.mob instanceof AssistantEntity && !this.level.isOutsideBuildHeight(pos) && FolkWays.fitting(this.level.getBlockState(pos)) && FolkWays.aSide(this.level, pos))
            return createPath(Set.of(pos), 8, false, Math.max(1, accuracy));
        return super.createPath(pos, accuracy);
    }

    /**
     * [lag79] A folk that cannot get to a place asks for the way to it again the moment its walk ends, and every tick from then
     * on: each time the whole search (a hundred and twelve blocks about, the dearest there is: it looks everywhere before it
     * gives up). A town's hands stood below a bank they could not climb were a tenth of the server's time, in a town of
     * forty. The search that got it no nearer than where it stands is made again after half a second, then one, two and
     * three, while it stands there and asks for the same place (or one a few blocks from it): a block moved out of its way meanwhile is found within three
     * seconds. Never in a fight, and never where a way was found.
     * <p>[smooth113] And a way that ends no nearer than it stands now is no way either. A folk with a load for a chest it could not get to had
     * two places as near to it as each other a few steps apart: it walked from the one to the other and back for a minute and a half, the
     * whole search made at each end, a twentieth of the server's time for one pair of feet.
     */
    @Nullable
    @Override
    protected Path createPath(Set<BlockPos> targets, int regionOffset, boolean offsetUpward, int accuracy) {
        BlockPos to = targets.size() == 1 && this.mob instanceof VillageFolkEntity f && f.getTarget() == null ? targets.iterator().next() : null;
        long now = this.level.getGameTime();
        int at = to == null ? -1 : kept(shortTo, to);
        double left = to == null ? 0.0 : Math.sqrt(to.distSqr(this.mob.blockPosition()));
        double gone = at < 0 ? 0.0 : this.mob.blockPosition().distSqr(shortFrom[at]);
        boolean same = at >= 0 && (gone <= 2.0 || gone <= PACED * PACED && left > shortLeft[at] - NEARER);
        if (same && now < shortUntil[at] && shortUntil[at] - now <= LONGEST_WAIT) {
            sparedInAll++;
            return null;
        }
        BlockPos on = getTargetPos();                                 // [kept429] null with a path that was handed to it ready made
        if (sent && to != null && !(this.path != null && !this.path.isDone() && on != null && targets.contains(on)) && !mayLook(to, now)) {
            sparedInAll++;
            // The walk it is on, if that is where it goes; else it stands a moment.
            return this.path != null && !this.path.isDone() && on != null && on.distSqr(to) <= 2.0 ? this.path : null;
        }
        searched = false;
        Path was = this.path;
        Path p = search(targets, regionOffset, offsetUpward, accuracy);
        if (to == null || !searched || p != null && p == was) return p;
        net.minecraft.world.level.pathfinder.Node end = p == null ? null : p.getEndNode();
        boolean noNearer = p == null || !p.canReach() && (end == null || end.asBlockPos().distSqr(this.mob.blockPosition()) <= 4.0
            || Math.sqrt(end.asBlockPos().distSqr(to)) > left - NEARER);
        if (!noNearer) {
            if (at >= 0 && p.canReach()) shortTo[at] = null;
            return p;
        }
        refusedAt = now;
        if (at < 0) at = spare(shortTo, shortUntil);
        shortRun[at] = same ? Math.min(shortRun[at] + 1, 4) : 0;
        shortTo[at] = to.immutable();
        shortFrom[at] = this.mob.blockPosition().immutable();
        shortLeft[at] = left;
        shortUntil[at] = now + Math.min(LONGEST_WAIT, 10L << shortRun[at]);
        return p;
    }

    /** [over463] When it last looked for a way and found none that led any nearer. */
    private long refusedAt = Long.MIN_VALUE / 2;

    /** [over463] Has it looked for a way from where it stands in the last half minute, and found none? */
    boolean refused() {
        long ago = this.level.getGameTime() - refusedAt;
        return ago >= 0 && ago < 600;
    }

    @Nullable
    private Path search(Set<BlockPos> targets, int regionOffset, boolean offsetUpward, int accuracy) {
        // [null99] On a way made by hand (a stair, a rail of cells) with no walk of its own asked for since the world was loaded, it has
        // no target; and a fixed set asked whether it holds nothing throws. Folk at a game when the server went down lost a tick each.
        if (getTargetPos() == null) targets = new java.util.LinkedHashSet<>(targets);
        if (this.level.isClientSide || !mayPlan(targets)) return null;
        // [0.384.0] In mid-air (a step down, a jump up a block) the game plans nothing and answers with no way at all: that is no
        // search, and no reason to think there is none (it stood up to three seconds wherever it came down before it asked again).
        searched = super.canUpdatePath() || FolkWays.onLadder(this.mob);
        long t0 = System.nanoTime();
        planning = true;
        if (this.mob instanceof AssistantEntity a) a.stepKept(true);
        try {
            Path was = this.path;
            // [tp47] Held off the water a moment ago, from here, for the same place: the same answer.
            if (heldTo != null && targets.contains(heldTo) && this.level.getGameTime() - heldAt < 20 && this.mob.blockPosition().equals(heldFrom)) return heldPath;
            Path p = plan(targets, regionOffset, offsetUpward, accuracy);
            if (!targets.isEmpty() && this.mob instanceof VillageFolkEntity f && (Newcomers.is(f) || Visitors.is(f))) {
                return onTheRoad(f, p, targets, regionOffset, offsetUpward, accuracy);
            }
            // [tp46] Water is the last resort: a folk at its work never swims where there is a dry way (round the pond, over the
            // bridge), on its errands, its deposits, the walk home at dusk. A way planned through water is planned again with
            // the water barred; if that one gets there, or as near (a far errand's way cut short), it is taken; else the way
            // the town planned to its mine over its bridge; only with neither does it swim.
            if (p != null && p != was && !targets.isEmpty() && this.mob instanceof VillageFolkEntity f && keepsDry(f, targets) && swims(p)) {
                BlockPos target = targets.iterator().next();
                Path dry = planDry(f, targets, regionOffset, offsetUpward, accuracy);
                // (A wet way that gets there against a dry one that does not: the dry one only if it gets there too; a far
                // errand's way cut short either way: the dry one if it ends as near, near enough.)
                if (dry != null && !swims(dry) && (dry.canReach() || !p.canReach() && endOff(dry, target) <= endOff(p, target) + 4.0)) {
                    DRY_WAYS++;
                    return dry.canReach() ? dry : shoreTrim(dry);              // [tp47] (cut short at a drop to a shore, as below)
                }
                // [tp47] Else a leg of it along the way its town opened to its mine (over the bridge), the furthest stop on it that a
                // dry walk reaches (a walk the length of the way is beyond one search; a walk to the next stop is not).
                for (BlockPos via : MineWay.legs(f, target)) {
                    if (targets.contains(via)) continue;
                    Path q = planDry(f, java.util.Set.of(via), regionOffset, offsetUpward, 1);
                    if (q != null && !swims(q) && q.canReach()) { DRY_WAYS++; return q; }
                }
                // [minersdry] A wet way that cannot get there either is no reason to swim (in the soak, thirty-three of forty-two
                // miners' swims were walks to the mine or a far errand neither way reached, the wet one ending some blocks nearer: down
                // the bank by the old bridge and across the lake, for a stand on the far shore): as far as the dry way goes (cut short at
                // a drop to a shore), and planned again from there.
                if (!p.canReach() && dry != null && !swims(dry) && dry.getNodeCount() > 1) {
                    DRY_WAYS++;
                    PARTIAL_DRY++;
                    return shoreTrim(dry);
                }
                // [minersdry] Off work (a break, a pastime, the evening out), a spot the dry way comes within a few blocks of is gone
                // to that near, dry: a seat or a strip of beach with water between it and every dry way in is no place to swim to
                // for a sit.
                if (f.offWorkNow() && dry != null && !swims(dry) && dry.getNodeCount() > 1 && endOff(dry, target) <= NEAR_DRY) {
                    DRY_WAYS++;
                    PARTIAL_DRY++;
                    return shoreTrim(dry);
                }
                // [tp47] And never into the water while that way stands open between it and where it is going; nor on a swim that
                // gets nowhere (a wet way that cannot get there and ends in the water: to a stop up on a bridge's deck out over a
                // lake, from the shore beside it, the way swam out under the deck and stopped). As far as the dry ground goes
                // instead, or a stand till it is asked again (planned afresh from wherever it is then; asked again at once from
                // the same spot, the same answer, not the same searches over).
                net.minecraft.world.level.pathfinder.Node end = p.getEndNode();
                boolean endsWet = !p.canReach() && end != null && this.level.getFluidState(end.asBlockPos()).is(net.minecraft.tags.FluidTags.WATER)
                    && !(this.mob instanceof AssistantEntity w && w.wades(this.level, end.asBlockPos()));
                if (endsWet || MineWay.dryWayBetween(f, target)) {
                    HELD_DRY++;
                    heldTo = target;
                    heldFrom = this.mob.blockPosition();
                    heldAt = this.level.getGameTime();
                    heldPath = dry != null && !swims(dry) && dry.getNodeCount() > 1 ? dry : null;
                    return heldPath;
                }
                wetPath = p;                                             // no dry way to be had: it swims, and is let
                wetWhy = "dry " + (dry == null ? "none" : swims(dry) ? "wet too" : (dry.canReach() ? "" : "short ") + (int) endOff(dry, target) + " off against "
                    + (int) endOff(p, target)) + ", legs " + MineWay.legs(f, target).size() + ", the way " + MineWay.status(f.ownerId());
                return p;
            }
            // [tp47] A walk that cannot get there, by a folk keeping dry, ending down on a shore: as far as its first drop only.
            if (p != null && p != was && !p.canReach() && !targets.isEmpty() && this.mob instanceof VillageFolkEntity f && keepsDry(f, targets)) return shoreTrim(p);
            // [minersdry] A miner off work (its break, a pastime, the evening) goes nowhere it has no dry way back from.
            if (p != null && p != was && p.canReach() && !targets.isEmpty() && this.mob instanceof VillageFolkEntity f
                    && f.stationTask() == AssistantEntity.StationTask.MINE && f.offWorkNow() && keepsDry(f, targets)) return pocketTrim(p);
            return p;
        } finally {
            planning = false;
            if (this.mob instanceof AssistantEntity a) a.stepKept(false);
            spentNanos += System.nanoTime() - t0;
        }
    }

    /** [tp46] The last way planned through water because there was no dry one. [tp47] Kept with the way itself, not as a mark
     *  on the folk: a way planned only to be looked at (can it get round, can it reach the bed) and never walked set the mark
     *  as much as the walk did, and it stayed while the folk walked another, the edge guard and the quick climb out off. */
    @Nullable private Path wetPath;
    /** [tp47] The last walk held off the water: where to, from where, when, and the dry way given instead (or none). */
    @Nullable private BlockPos heldTo, heldFrom;
    @Nullable private Path heldPath;
    private long heldAt;

    /** [tp47] Why the last wet way was let be (the log). */
    private String wetWhy = "";

    public String wetWhy() {
        return wetWhy;
    }

    /** [tp46] Ways planned dry instead of through water (the tests). */
    public static volatile long DRY_WAYS;
    /** [minersdry] Wet ways not taken for a dry one that falls short (neither got there; or off work, the dry one near enough). */
    public static volatile long PARTIAL_DRY;
    /** [minersdry] How near a dry way must come to an off-work spot to be taken in place of a swim to it. */
    static final double NEAR_DRY = 8.0;

    /** [tp47] Wet ways not taken because its town's way stood open between the folk and where it was going (the tests). */
    public static volatile long HELD_DRY;

    /** [tp46] Is the walk it is on through water because there is no dry way (it is let swim)? */
    public boolean mustSwim() {
        Path p = this.path, w = this.wetPath;
        return p != null && w != null && !p.isDone() && (p == w || p.sameAs(w));   // (the game keeps the old way for a same one)
    }

    /** [tp46] Does this folk keep out of the water on this walk: not one whose work is in it, not already in it, and not
     *  bound for the water itself (a spot to fish from it, a boat). */
    private boolean keepsDry(VillageFolkEntity f, Set<BlockPos> targets) {
        if (f.isInWater() || f.isPassenger()) return false;
        AssistantEntity.StationTask t = f.stationTask();
        if (t == AssistantEntity.StationTask.DIVER || t == AssistantEntity.StationTask.FERRY) return false;
        // [tp47] Bound for the water itself: its top (a fisher's spot, a jetty's next plank off the bank), not deep under it (a
        // town job's stand worked out on a lake's bed, thirty blocks down: the hand called to it swam out over the lake).
        // [minersdry] But never off work (a break, a pastime, the evening): miners on their breaks walked out to the end of a
        // fisher's pier and stood in the water beside it, and swam back to work from there (the most wet ticks of any one spot
        // in a soak, after the old bridge's ends). Off work a miner keeps out of the water's top as out of any water.
        if (t == AssistantEntity.StationTask.MINE && f.offWorkNow()) return true;
        for (BlockPos q : targets) if (!this.level.getFluidState(q).isEmpty() && (t == AssistantEntity.StationTask.FISH || this.level.getFluidState(q.above()).isEmpty())) return false;
        return true;
    }

    /** [0.380.0] What a block of water counts for on the road, no dry way there: twice a block of ground, as slow as it is swum. */
    private static final float ROAD_WATER = 2.0F;

    /**
     * [0.380.0] The way of one on the road to a town from away (settlers, visitors): with the water in its way it has nothing to
     * wait for on this side, and no dry way there it swims. A block of water counts for forty of ground in a folk's reckoning, so
     * out in a lake none of its ways went further than a few blocks: four settlers took a minute and a half over twenty blocks
     * of water, set down a few steps on every twenty seconds, and eight never crossed a wider one.
     */
    @Nullable
    private Path onTheRoad(VillageFolkEntity f, @Nullable Path p, Set<BlockPos> targets, int regionOffset, boolean offsetUpward, int accuracy) {
        if (p != null && (p == wetPath || p.canReach() && !swims(p))) return p;   // (its swim under way: on with it)
        BlockPos target = targets.iterator().next();
        Path dry = p == null || swims(p) ? planDry(f, targets, regionOffset, offsetUpward, accuracy) : p;
        if (dry != null && dry.canReach() && !swims(dry)) return dry;
        Path swim = planAt(ROAD_WATER, f, targets, regionOffset, offsetUpward, accuracy);
        if (swim == null || p != null && endOff(p, target) <= endOff(swim, target)) swim = p;
        if (swim != null && swims(swim)) {
            wetPath = swim;
            wetWhy = "on the road, no dry way";
        }
        return swim;
    }

    /** [tp46] A way planned with the water barred (the folk's own reckoning of it put back after). */
    @Nullable
    private Path planDry(VillageFolkEntity f, Set<BlockPos> targets, int regionOffset, boolean offsetUpward, int accuracy) {
        return planAt(-1.0F, f, targets, regionOffset, offsetUpward, accuracy);
    }

    /** A way planned with water at this much a block (barred, under nought). */
    @Nullable
    private Path planAt(float malus, VillageFolkEntity f, Set<BlockPos> targets, int regionOffset, boolean offsetUpward, int accuracy) {
        float water = f.getPathfindingMalus(net.minecraft.world.level.pathfinder.PathType.WATER);
        Path keep = this.path;
        f.setPathfindingMalus(net.minecraft.world.level.pathfinder.PathType.WATER, malus);
        try {
            this.path = null;                                            // (not the walk under way handed back as it is)
            return plan(targets, regionOffset, offsetUpward, accuracy);
        } finally {
            this.path = keep;
            f.setPathfindingMalus(net.minecraft.world.level.pathfinder.PathType.WATER, water);
        }
    }

    /**
     * [tp47] A way that cannot get there (a far errand, a stop up a slope it does not know the way onto) heads for whatever
     * comes nearest, and down a hill that is the shore: dropped down a bank or two it could not climb again, a folk was on a
     * strip of beach under a bluff with the only way off it through the water (beside an old bridge's ends, round a lake's
     * north shore, a dozen times a soak). Such a way, ending three or more below where it set out within a few blocks of
     * water and eight or more under where it is going, is walked as far as the top of its first drop (a fall of two or
     * more), and planned again from there: the drop is taken only on a way that gets there.
     */
    private Path shoreTrim(Path p) {
        net.minecraft.world.level.pathfinder.Node end = p.getEndNode();
        // (Only a way heading down to the shore away from a place well up above it: a walk home down to the street by a pond
        // is a walk home.)
        if (end == null || end.y > this.mob.getBlockY() - 3 || p.getTarget().getY() - end.y < 8 || !nearWater(end.asBlockPos())) return p;
        for (int i = Math.max(1, p.getNextNodeIndex()); i < p.getNodeCount(); i++) {
            if (p.getNode(i - 1).y - p.getNode(i).y < 2) continue;
            if (i <= 1) return null;                                   // at the drop's top already: it stands (asked again later)
            java.util.List<net.minecraft.world.level.pathfinder.Node> keep = new java.util.ArrayList<>();
            for (int k = 0; k < i; k++) keep.add(p.getNode(k));
            SHORE_TRIMS++;
            return new Path(keep, keep.get(keep.size() - 1).asBlockPos(), false);
        }
        return p;
    }

    /**
     * [minersdry] A spot with no dry way back: a walk that drops two or more down a bank (a drop it cannot climb again) and ends
     * low by the water, on a strip of beach under the bank, a seat on the foot of a bridge's ramp over a pocket of the lake.
     * The only way off such a spot is through the water, and a miner sent to sit there on its break swam back to work. Such a
     * walk is taken only to the top of its drop (null: it is there already, and stays).
     */
    @Nullable
    private Path pocketTrim(Path p) {
        net.minecraft.world.level.pathfinder.Node end = p.getEndNode();
        if (end == null || end.y > this.mob.getBlockY() - 2 || !MineWay.shore(this.level, end.asBlockPos())) return p;   // (open water: not a well)
        for (int i = Math.max(1, p.getNextNodeIndex()); i < p.getNodeCount(); i++) {
            if (p.getNode(i - 1).y - p.getNode(i).y < 2) continue;
            POCKETS++;
            if (i <= 1) return null;
            java.util.List<net.minecraft.world.level.pathfinder.Node> keep = new java.util.ArrayList<>();
            for (int k = 0; k < i; k++) keep.add(p.getNode(k));
            return new Path(keep, keep.get(keep.size() - 1).asBlockPos(), false);
        }
        return p;
    }

    /** [minersdry] Off-work walks of miners cut short at a drop to a pocket by the water (the tests, the soak). */
    public static volatile long POCKETS;

    /** [tp47] Water within three blocks of this place, at its feet or a block under. */
    private boolean nearWater(BlockPos at) {
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = -1; dy <= 0; dy++)
            if (this.level.getFluidState(at.offset(dx, dy, dz)).is(net.minecraft.tags.FluidTags.WATER)) return true;
        return false;
    }

    /** [tp47] Ways cut short at a drop to a shore (the tests, the soak). */
    public static volatile long SHORE_TRIMS;

    /** [tp46] How far short of the target a way ends. */
    private static double endOff(Path p, BlockPos target) {
        net.minecraft.world.level.pathfinder.Node end = p.getEndNode();
        return end == null ? Double.MAX_VALUE : Math.sqrt(end.asBlockPos().distSqr(target));
    }

    /** [tp46] Does this way go through water (a node standing in it)? */
    private boolean swims(Path p) {
        for (int i = p.getNextNodeIndex(); i < p.getNodeCount(); i++) {
            BlockPos q = p.getNodePos(i);
            if (this.level.getFluidState(q).is(net.minecraft.tags.FluidTags.WATER) && !(this.mob instanceof AssistantEntity w && w.wades(this.level, q))) return true;   // [tp47] (a channel waded is no swim)
        }
        return false;
    }

    /** [health] A way being planned just now (createPath), for canUpdatePath. */
    private boolean planning;

    /**
     * [health] The game plans a walker's way only with its feet on the ground (or in water, or riding): one holding a
     * ladder, off the ground, could plan nothing, so a folk asked to go somewhere else halfway up a ladder (a walk
     * planned afresh, a new errand) stood there asking. On a ladder its way is planned from the rung it holds
     * (FolkNodeEvaluator.getStart). Only the planning: how a walk is followed up or down the rungs is the game's own
     * and FolkWays'.
     */
    @Override
    protected boolean canUpdatePath() {
        return super.canUpdatePath() || planning && FolkWays.onLadder(this.mob);
    }

    @Nullable
    private Path plan(Set<BlockPos> targets, int regionOffset, boolean offsetUpward, int accuracy) {
        float range = Math.max(REACH, (float) this.mob.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE));
        if (shortLook && !targets.isEmpty() && targets.iterator().next().distSqr(this.mob.blockPosition()) <= 24.0 * 24.0) range = Math.min(range, SHORT_LOOK);
        if (!(this.mob instanceof AssistantEntity a) || !a.plansCarefully()) {
            Path was = this.path;
            Path p = createPath(targets, regionOffset, offsetUpward, accuracy, range);
            if (p != null && p != was && this.mob instanceof AssistantEntity a2) a2.plannedDrop(this.mob.getMaxFallDistance());
            return p;
        }
        // [sf] A village's folk outside a fight: first a way with no drop over three blocks, the five-block
        // drop it takes without a scratch only where there is no such way. A five-block drop hurts nobody,
        // but the folk who died "in a fall" in the mountain town went down ledges, and a way round a ledge
        // is a way that does not end at the bottom of one. (A plan that could not be made carefully is
        // not tried carefully again for half a minute: the second search is not paid for twice.)
        long now = this.level.getGameTime();
        Path current = this.path;
        BlockPos there = targets.isEmpty() ? null : targets.iterator().next();
        int known = there == null ? -1 : kept(looseTo, there);
        boolean skip = known >= 0 && now - looseAt[known] < 600;
        if (!skip) {
            Path careful;
            a.capDrops(AssistantEntity.CAREFUL_DROP);
            try {
                careful = createPath(targets, regionOffset, offsetUpward, accuracy, range);
            } finally {
                a.capDrops(-1);
            }
            if (careful != null && careful == current) return careful;     // the walk under way, as it was planned
            if (careful != null && careful.canReach()) {
                a.plannedDrop(AssistantEntity.CAREFUL_DROP);
                return careful;
            }
            if (there != null && searched) {                               // [0.384.0] (asked in mid-air, nothing was looked for: it came down off a ledge the short way for half a minute after)
                if (known < 0) known = spare(looseTo, looseAt);
                looseTo[known] = there.immutable();
                looseAt[known] = now;
            }
        }
        Path loose = createPath(targets, regionOffset, offsetUpward, accuracy, range);
        if (loose != null && loose != current) a.plannedDrop(this.mob.getMaxFallDistance());
        return loose;
    }
}
