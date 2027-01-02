package com.jrpetty.mcassistant.entity.goal;

import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Job;
import com.jrpetty.mcassistant.entity.MineStairs;
import com.jrpetty.mcassistant.entity.MineWorks;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * [mine8] A miner's shift in the town's works (MineWorks): down the main shaft to its level, and there the pieces of work
 * the works give it one after another (the shaft sunk a side at a time, a landing cut, a drift driven on, a branch cut),
 * each block broken as a player breaks it, every ore that shows in the walls followed out to the end of its vein, water
 * and lava stopped with cobblestone; then back up the shaft when its pack is full, its pick is done, the day is or it has
 * worked its stint. A mine job "out" taken by a folk down in the works walks it up the same way.
 */
public class WorksGoal extends Goal {

    private enum Phase { NEXT, WALK, CUT, OUT, BREAK, ASIDE }

    private final AssistantEntity a;
    @Nullable private Job job;
    private int myGen;
    private Phase phase = Phase.NEXT;
    @Nullable private MineWorks.Task task;
    private List<BlockPos> route = List.of();
    private int ri;
    /** [econ32c] The walk by the stair, kept for when the cage is busy; and each ride in the walk: {from stop, to stop, the
     *  from stop's index in the stair walk, the to stop's}, by the index in the walk of the stop it rides to. */
    private List<BlockPos> stairs = List.of();
    private final java.util.Map<Integer, int[]> rides = new java.util.HashMap<>();
    private long rideAsked;
    private int rideAsks;
    /** [econ32c] Ticks a folk waits at a stop for the cage before it takes the stair. */
    private static final long LIFT_WAIT = 600L;
    private int ci;
    private final ArrayDeque<BlockPos> blocks = new ArrayDeque<>();
    private final ArrayDeque<BlockPos> vein = new ArrayDeque<>();
    private final Set<Long> veinSeen = new HashSet<>();
    @Nullable private BlockPos digging;
    private int workTicks, workNeeded;
    @Nullable private BlockPos walking;
    private double best;
    private int stuck, tasks, shiftTicks, oreTaken, broke, teleports;
    private boolean outJob;
    private String bye = "";
    private boolean saidSealed;

    /** Ticks a shift may run, and the pieces of work it may take on. [econ32] Thirty pieces, not ten: a piece is a few
     *  blocks of a drift, and a local run's Iron Age town's miners cut twenty-three to twenty-seven blocks a shift of three to
     *  four minutes, then walked the whole stair up (a hundred and forty blocks down to the deep level) and down again for
     *  the next; its iron level brought in one to twenty-eight iron a day with ten miners. The half day and a full pack
     *  still end a shift. */
    private static final int SHIFT_TICKS = 12000, SHIFT_TASKS = 30;
    /** How far it reaches from where it stands. */
    private static final double REACH = 4.6;
    /** How many blocks of one vein it follows. */
    private static final int MOST_VEIN = 32;

    public WorksGoal(AssistantEntity a) {
        this.a = a;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    /** A shift in the works, or a way out for a folk down in them. */
    public static boolean ours(AssistantEntity a, @Nullable Job j) {
        if (j == null || j.type() != Job.Type.MINE) return false;
        if (MineWorks.ARG.equals(j.arg())) return true;
        return MineStairs.OUT.equals(j.arg()) && MineWorks.below(a) && a.level() instanceof ServerLevel sl && MineWorks.wayUp(sl, a) != null;
    }

    @Override
    public boolean canUse() {
        return a.getTarget() == null && ours(a, a.peekJob());
    }

    @Override
    public boolean canContinueToUse() {
        return job != null && a.getTarget() == null && a.taskGen() == myGen && a.peekJob() == job;
    }

    @Override
    public void start() {
        job = a.peekJob();
        myGen = a.taskGen();
        outJob = job != null && MineStairs.OUT.equals(job.arg());
        if (a instanceof VillageFolkEntity miner) miner.down();   // [shift451]
        task = null;
        digging = null;
        blocks.clear();
        vein.clear();
        veinSeen.clear();
        // (where it was walking kept: a restart does not forget a walk that is stuck)
        tasks = 0;
        shiftTicks = 0;
        breaks = 0;                                              // [econ32c]
        breakAt = null;
        oreTaken = 0;
        broke = 0;
        saidSealed = false;
        fluidAhead = null;
        resumeAt = 0;
        teleports = 0;
        if (!(a.level() instanceof ServerLevel)) { finish(""); return; }
        if (outJob) { beginOut("Out of the works."); return; }
        // [fixes14] Up top, setting out: a worn pick changed for a fresh one off the rack (a spare taken along).
        if (!MineWorks.below(a) && a instanceof VillageFolkEntity vf && a.level() instanceof ServerLevel sl) com.jrpetty.mcassistant.entity.Picks.beforeShift(sl, vf);
        a.equipBestTool(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        if (!a.getMainHandItem().isCorrectToolForDrops(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState())) a.topUpKit();
        a.equipBestTool(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        // [fixes14] Still none: one sent down off the rack (made at the stores if the rack is empty).
        if (!a.getMainHandItem().isCorrectToolForDrops(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState())
                && a instanceof VillageFolkEntity vf2 && a.level() instanceof ServerLevel sl2) com.jrpetty.mcassistant.entity.Picks.sendDown(sl2, vf2);
        if (!a.getMainHandItem().isCorrectToolForDrops(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState())) {
            if (MineWorks.below(a)) { beginOut("Out — I need a pickaxe before I dig any more."); return; }
            finish("I need a pickaxe before I can work the mine.");
            return;
        }
        phase = Phase.NEXT;
    }

    @Override
    public void stop() {
        com.jrpetty.mcassistant.entity.MineLift.cancel(a.getUUID());   // [econ32c] no longer waiting at a stop (a ride under way is finished)
        if (job != null && phase == Phase.OUT && MineWorks.below(a)) {   // [econ32b] a climb cut short below, and by what
            com.jrpetty.mcassistant.entity.Job nj = a.peekJob();
            com.jrpetty.mcassistant.entity.MineWhy.note(a, "climb cut short (" + (a.getTarget() != null ? "a target" : nj == null ? "no job"
                : nj == job ? "gen " + a.taskGen() + "/" + myGen : nj.type() + ":" + nj.arg()) + ")");
            // [work97] Called off half way up with nothing in its place: the way up first, whatever it was called off for. It stood
            // on the stair a quarter of a minute till it was found lost, and was sent up again.
            if (nj == null && a.getTarget() == null && a.isAlive() && !a.isSleeping() && !a.isPassenger() && a instanceof VillageFolkEntity)
                a.enqueueFront(com.jrpetty.mcassistant.entity.Job.mine(a.blockPosition().getY(), MineStairs.OUT));
        }
        letGo();
        task = null;
        job = null;
        digging = null;
        // (where it was walking kept: a restart does not forget a walk that is stuck)
        a.getNavigation().stop();
    }

    /**
     * [tp52] The task given up part-way (the goal called off, a walk to it that got nowhere): the cells already cut are booked to
     * the works (a face's to its drift's way), not let go with the claim. Let go, the next face was planned from the drift's old
     * tip, met its own open cells, took them for a cave and turned, and turned again (a miner called off its face mid-cut by a
     * fright or another job turned its drift sixteen times and closed it).
     */
    private void letGo() {
        MineWorks.Task t = task;
        if (t == null || !(a instanceof VillageFolkEntity f)) return;
        if (!(a.level() instanceof ServerLevel level)) { MineWorks.release(f.ownerId(), t, a.getUUID()); return; }
        boolean onIt = phase == Phase.CUT && ci >= t.cut && ci < t.cells.size() && cellOpen(level, t, ci);
        if (onIt) t.cut = ci + 1;                                // the one it was cutting, open now
        if (t.cut <= 0) { MineWorks.release(f.ownerId(), t, a.getUUID()); return; }
        t.why = MineWorks.STOPPED;
        MineWorks.done(level, f, t);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(a.level() instanceof ServerLevel level) || job == null) return;
        shiftTicks++;
        {                                                        // [econ32c] where the shift's time goes
            com.jrpetty.mcassistant.entity.MineLift.State ls = com.jrpetty.mcassistant.entity.MineLift.state(a.getUUID());
            if (ls == com.jrpetty.mcassistant.entity.MineLift.State.RIDING || ls == com.jrpetty.mcassistant.entity.MineLift.State.WAITING) T_CAGE++;
            else if (phase == Phase.CUT) T_FACE++;
            else if (phase == Phase.OUT) T_OUT++;
            else T_WALK++;
        }
        if (shiftTicks % 20 == 0) STATE.put(a.getUUID(), phase + " " + (task == null ? "-" : task.kind + " cell " + ci + "/" + task.cells.size())
            + " blocks " + blocks.size() + " vein " + vein.size() + " walking " + (walking == null ? "-" : walking.toShortString())
            + " digging " + (digging == null ? "-" : digging.toShortString()) + " route " + ri + "/" + route.size());
        if (shiftTicks % 1200 == 0) com.jrpetty.mcassistant.entity.MineWhy.note(a, "on a shift: " + STATE.get(a.getUUID())
            + " stuck " + stuck + " out " + outTicks + " tasks " + tasks + " broke " + broke);   // [econ32b] minewhy only
        if (phase == Phase.WALK || phase == Phase.CUT) {
            if (shiftTicks % 20 == 0) MineWorks.atIt(a.ownerId(), level.getGameTime());
            if (broke != gainBroke || tasks != gainTasks) { gainBroke = broke; gainTasks = tasks; idle = 0; }
            else if (++idle > NO_GAIN) { giveUp(level); return; }
        } else idle = 0;
        switch (phase) {
            case NEXT -> next(level);
            case WALK -> {
                if (shiftTicks % 10 == 0) com.jrpetty.mcassistant.entity.MineCache.passing(level, a);      // [cache438] torches and a bite off the landing it goes by
                if (follow()) {
                    phase = Phase.CUT;
                    ci = resumeAt;
                    resumeAt = 0;
                    blocks.clear();
                    if (!prepare(level)) return;
                }
            }
            case CUT -> cut(level);
            case BREAK -> breather(level);                       // [econ32c] at the landing a while
            case ASIDE -> { if (--aside <= 0 || a.getNavigation().isDone()) finish(tasks == 0 ? NOTHING_FREE : "That's my stint at the works."); }
            case OUT -> {
                // [bank420] Sent up from under some bank far from the works, and out in the open already: that was the job, not the
                // walk to a shaft it was never in (a fisher crossed the town's square on its way to it, all morning).
                if (outJob && MineWorks.clearOf(level, a)) { CLIMBING.remove(a.getUUID()); finish(""); return; }
                long began = CLIMBING.getOrDefault(a.getUUID(), level.getGameTime());
                if (follow()) {
                    // At the end of its way up and still below (the way cut off, a step gone): after a while of trying, at the top.
                    // [econ32b] Whenever it ends there: a stuck walk hops on along the way whether or not the hop was made, and a
                    // climb that "ended" short of the top left it below with no job, sent climbing again by the next look.
                    if (MineWorks.below(a)) putAtTheTop(level);
                    if (!MineWorks.below(a)) CLIMBING.remove(a.getUUID());
                    finish(bye);
                }
                else if (++outTicks > 3000 || level.getGameTime() - began > 3000) {
                    CLIMBING.remove(a.getUUID());
                    // [econ32b] The climb out of a long drift and up the stair ran out of time on the way (stuck at a lip, a
                    // turn of the stair): it is put at the top, as the hops along the way would have got it there. Left
                    // below, its leash walked it for the pithead a hundred blocks through the rock, "lost underground" a
                    // quarter of a minute later, and the climb began again: thirty-seven to a hundred and nineteen climbs a
                    // day in a town of ten miners.
                    putAtTheTop(level);
                    finish(bye);
                }
            }
        }
    }

    /**
     * [0.380.0] Ticks on one piece of work with not a block of it cut (three minutes: the longest walk to a face and more). A
     * shift ends between its pieces only, so one that could not be done was never put down: a miner stood at the foot of a
     * town's shaft from one day to the next, water in the cell before it and nothing to stop it with, and held the shaft, which
     * is one miner's at a time, from forty-four others.
     */
    private static final int NO_GAIN = 3600;
    private int idle, gainBroke, gainTasks;
    /** Pieces given up so (the tests). */
    public static volatile int GAVE_UP;

    /** The piece in hand put down, and the miner up and out for a minute: another may have it, or it comes at it afresh. */
    private void giveUp(ServerLevel level) {
        GAVE_UP++;
        idle = 0;
        com.jrpetty.mcassistant.entity.MineWorks.event(a, "gave up a piece it got nowhere with: " + STATE.get(a.getUUID()));
        com.mojang.logging.LogUtils.getLogger().info("[MCA-WORKS] {} got nowhere for three minutes and put it down: {} at {}", a.displayNameCap(),
            STATE.get(a.getUUID()), a.blockPosition().toShortString());
        digging = null;
        // [works98] The second time a piece is put down so, by whoever: it is closed for good (its drift turns off, its branch is left),
        // not handed to the next miner to stand three minutes at.
        if (task != null && a instanceof VillageFolkEntity f && MineWorks.nowhereAgain(f.ownerId(), task)) {
            task.why = "rock";
            MineWorks.done(level, f, task);
        } else letGo();
        task = null;
        blocks.clear();
        vein.clear();
        MineWorks.rest(a, level.getGameTime());
        if (MineWorks.below(a)) beginOut("Getting nowhere down there. Somebody else can have a look.");
        else finish("Getting nowhere with that. Somebody else can have a look.");
    }

    /**
     * [0.380.0] Water where it is to cut and nothing in its pack to stop it with: a block taken out of the shaft's wall for it,
     * and if there is none to take, up for a few loads of dirt. True while it is seen to (or the shift is ending).
     */
    private void plug(ServerLevel level) {
        if (++plugTicks < 20) return;
        plugTicks = 0;
        BlockPos from = MineWorks.plugFrom(level, a, REACH + 0.6);
        if (from != null) {
            a.getLookControl().setLookAt(from.getX() + 0.5, from.getY() + 0.5, from.getZ() + 0.5);
            a.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            if (level.destroyBlock(from, true, a)) { sweep(from); PLUGS++; return; }
        }
        MineWorks.rest(a, level.getGameTime());
        if (a.queuedJobs().size() < 3) a.enqueue(Job.gather(GatherGoal.Kind.DIRT, 12));
        beginOut("Water coming in and nothing to stop it with. Up for some dirt.");
    }

    private int plugTicks;
    /** Blocks taken out of the wall to stop water with (the tests). */
    public static volatile int PLUGS;

    // ------------------------------------------------------------------ the shift

    private void next(ServerLevel level) {
        String over = over(level);
        if (over != null) { beginOut(over); return; }
        if (!(a instanceof VillageFolkEntity f)) { finish(""); return; }
        task = MineWorks.next(level, f);
        if (task != null && f.ownerId() != null) com.jrpetty.mcassistant.entity.MineCache.at(f.ownerId(), f.getUUID(), task.level);   // [cache438]
        if (task == null) {
            MineWorks.rest(a, level.getGameTime());
            if (MineWorks.below(a)) beginOut("Nothing more for me to cut down there just now.");
            else if (!stepAside(level)) finish(tasks == 0 ? NOTHING_FREE : "That's my stint at the works.");
            return;
        }
        setRoute(level, MineWorks.route(level, a, task));        // [econ32c] the cage where it saves the stair
        walking = null;
        phase = Phase.WALK;
    }

    private static final String NOTHING_FREE = "Nothing free to cut in the works just now.";
    private int aside;

    /** [aside440] Nothing to cut, and standing at the stair's head: a few steps clear of it first, not in the road of those going up and down. */
    private boolean stepAside(ServerLevel level) {
        BlockPos to = MineWorks.standOff(level, a);
        if (to == null || !a.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1.0)) return false;
        aside = 80;
        phase = Phase.ASIDE;
        return true;
    }

    /** Why the shift is over, or null: a full pack, no pick, evening, its stint worked, hurt. */
    @Nullable
    private String over(ServerLevel level) {
        if (a.isPackFull() || freeSlots() <= 1) return "Pack's full — up to bank it.";
        if (!a.getMainHandItem().isCorrectToolForDrops(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState())) {
            a.equipBestTool(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            // [fixes14] A fresh one sent down, and the shift goes on.
            if (!a.getMainHandItem().isCorrectToolForDrops(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState())
                    && a instanceof VillageFolkEntity vf && com.jrpetty.mcassistant.entity.Picks.sendDown(level, vf)) return null;
            if (!a.getMainHandItem().isCorrectToolForDrops(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState())) return "My pick's done — up for another.";
        }
        long t = level.getDayTime() % 24000L;
        if (t >= 12000L && t < 23500L) return "That's the day's shift done.";
        // [stone486] The stores up top empty of stone, and a load of it on this back: up with it now, and down again after.
        if (t < 10000L && MineWorks.below(a) && com.jrpetty.mcassistant.entity.MineDemand.stoneWantedUp(level, a)) {
            // To the stores with it, a fair walk or not. (The first one sent up stood about the pithead with it: too far to bank at noon, it would keep.)
            if (a instanceof VillageFolkEntity vf) vf.enqueue(vf.toTheStores());
            return "No stone left up top. This lot won't wait for evening.";
        }
        if (tasks >= SHIFT_TASKS || shiftTicks > SHIFT_TICKS) {
            // [econ32c] With the cage and a cache at the landing: a breather there and another stint, not the climb home.
            if (breaks < BREAKS && t < 10000L && a.getHealth() >= a.getMaxHealth() * 0.75F && freeSlots() > 6 && beginBreak(level)) return null;
            return "That's my stint at the works.";
        }
        if (a.getHealth() < a.getMaxHealth() * 0.5F) return "Up out of it — I'm hurt.";
        return null;
    }

    /** [econ32c] Breathers a shift at the landing's cache, and how long each. */
    private static final int BREAKS = 2, BREAK_TICKS = 200;
    private int breaks, breakTicks;
    @Nullable private com.jrpetty.mcassistant.entity.MineLift.Stop breakAt;

    /** [econ32c] Off to its level's landing for a breather, if it has a cache: true if it went. */
    private boolean beginBreak(ServerLevel level) {
        com.jrpetty.mcassistant.entity.MineLift.Stop s = com.jrpetty.mcassistant.entity.MineCache.near(level, a);
        if (s == null) return false;
        List<BlockPos> up = MineWorks.wayUp(level, a);
        List<BlockPos> to = new ArrayList<>();
        if (up != null) for (BlockPos p : up) { to.add(p); if (p.equals(s.board())) break; }
        if (to.isEmpty() || !to.get(to.size() - 1).equals(s.board())) to = new ArrayList<>(List.of(a.blockPosition(), s.board()));
        if (task != null) { report(MineWorks.STOPPED); task = null; }
        rides.clear();
        stairs = to;
        route = to;
        ri = 0;
        walking = null;
        breakAt = s;
        breakTicks = 0;
        phase = Phase.BREAK;
        return true;
    }

    private void breather(ServerLevel level) {
        if (breakAt == null) { phase = Phase.NEXT; return; }
        if (!follow()) return;
        if (breakTicks++ == 0) {
            String took = com.jrpetty.mcassistant.entity.MineCache.take(level, a, breakAt);
            a.getNavigation().stop();
            BREATHERS++;
            com.jrpetty.mcassistant.entity.MineWorks.event(a, "a breather at the landing" + (took.isEmpty() ? "" : ": " + took));
        }
        if (breakTicks < BREAK_TICKS) return;
        breaks++;
        tasks = 0;
        shiftTicks = 0;
        breakAt = null;
        phase = Phase.NEXT;
    }

    public static volatile int BREATHERS;

    private int freeSlots() {
        int n = 0;
        for (ItemStack s : a.getInventoryItems()) if (s.isEmpty()) n++;
        return n;
    }

    /** [econ32b] A climb that got nowhere: put at the top of the works (the way in), if it is below and the top is open. */
    private void putAtTheTop(ServerLevel level) {
        BlockPos top = MineWorks.below(a) ? MineWorks.topFor(level, a) : null;
        // [tp43] Never in a player's sight: left below, it is sent up the stair by the works' next look (MineStairs).
        if (top != null && open(top) && com.jrpetty.mcassistant.entity.Blink.mayJumpTo(a, top.getX() + 0.5, top.getZ() + 0.5, "works: a climb that got nowhere, put at the top")) {
            a.getNavigation().stop();
            a.teleportTo(top.getX() + 0.5, top.getY(), top.getZ() + 0.5);
            teleports++;
            TELEPORTS++;
        }
    }

    /** [econ32b] When each folk's climb out of the works began (a rescue's fresh way up does not start the clock again). */
    private static final java.util.Map<java.util.UUID, Long> CLIMBING = new java.util.concurrent.ConcurrentHashMap<>();

    private void beginOut(String why) {
        bye = why;
        long now = a.level().getGameTime();
        Long since = CLIMBING.get(a.getUUID());
        if (since == null || now - since > 6000 || now < since) CLIMBING.put(a.getUUID(), now);   // [econ32b]
        if (task != null) { report(why.isEmpty() ? "" : MineWorks.STOPPED); }
        List<BlockPos> up = a.level() instanceof ServerLevel sl ? MineWorks.wayUp(sl, a) : null;
        if (a.level() instanceof ServerLevel sl2) setRoute(sl2, up == null ? List.of() : up);   // [econ32c] up in the cage
        else { route = List.of(); ri = 0; }
        if (phase != Phase.OUT) outTicks = 0;
        // (where it was walking kept: a restart does not forget a walk that is stuck)
        phase = Phase.OUT;
    }

    private void finish(String message) {
        if (MineWorks.below(a)) com.jrpetty.mcassistant.entity.MineWhy.note(a, "shift over below: " + message);   // [econ32b]
        if (!outJob && tasks > 0) SHIFTS++;                      // [fixes14]
        ENDS.merge(message.isEmpty() ? "-" : message, 1, Integer::sum);
        if (!outJob && tasks > 0) { SHIFT_BLOCKS += broke; SHIFT_TICKS_ALL += shiftTicks; }   // [growth22] the books' averages
        MineWorks.event(a, "shift over: " + message + " (" + tasks + " pieces, " + broke + " blocks, " + teleports + " hops)");
        if (!message.isEmpty()) a.sayRoutine(message);
        if (!outJob) a.noteJobOutcome(oreTaken > 0 || broke > 8);
        a.pollJob();
        outTicks = 0;
        phase = Phase.NEXT;
        job = null;
        task = null;
        a.getNavigation().stop();
    }

    // ------------------------------------------------------------------ walking

    /**
     * One tick along the route: to the furthest waypoint ahead it can make for in a straight line along a tunnel. Stuck
     * (no headway for eight seconds, a hop and the pathfinder tried) it is put on the waypoint, the way being cut and
     * open. True when it is at the end.
     */
    private boolean follow() {
        if (ri >= route.size()) return true;
        if (rides.containsKey(ri)) return ride();                // [econ32c] at a stop of the cage
        int j = ri;
        BlockPos p0 = route.get(ri);
        while (j + 1 < route.size() && j - ri < 6 && !rides.containsKey(j + 1)) {
            BlockPos q = route.get(j + 1);
            if (q.getY() != p0.getY() || (q.getX() != p0.getX() && q.getZ() != p0.getZ())) break;
            j++;
        }
        BlockPos dest = route.get(j);
        if (at(dest)) {
            ri = j + 1;
            walking = null;
            return ri >= route.size();
        }
        if (walk(dest)) { ri = j + 1; walking = null; }
        return ri >= route.size();
    }

    /** [econ32c] A walk set going, with the cage in it where the town has one. */
    private void setRoute(ServerLevel level, List<BlockPos> r) {
        rides.clear();
        rideAsks = 0;
        stairs = r;
        route = r;
        ri = 0;
        if (a instanceof VillageFolkEntity f && f.ownerId() != null) {
            List<BlockPos> s = com.jrpetty.mcassistant.entity.MineLift.shorten(level, f.ownerId(), r, rides);
            if (s != null) route = s;
        }
    }

    /** [econ32c] At a stop: the cage asked for, waited for, ridden. True when the walk is over (never: the stop it rides to is next). */
    private boolean ride() {
        int[] r = rides.get(ri);
        java.util.UUID id = a.getUUID();
        long now = a.level().getGameTime();
        switch (com.jrpetty.mcassistant.entity.MineLift.state(id)) {
            case NONE -> {
                if (++rideAsks > 3 || !(a instanceof VillageFolkEntity f)
                        || !com.jrpetty.mcassistant.entity.MineLift.ask(a, f.ownerId(), r[0], r[1])) { toStairs(r); return false; }
                rideAsked = now;
                a.getNavigation().stop();
            }
            case WAITING -> {
                if (now - rideAsked > LIFT_WAIT) {                // the cage busy: the stair
                    com.jrpetty.mcassistant.entity.MineLift.cancel(id);
                    LIFT_GAVE_UP++;
                    toStairs(r);
                } else queueUp(r[0]);                            // [tp43] its own place in the queue, off the stair's head
            }
            case RIDING -> { }
            case ARRIVED -> {
                com.jrpetty.mcassistant.entity.MineLift.done(id);
                RIDES++;
                ri++;
                walking = null;
                stuck = 0;
                return ri >= route.size();
            }
        }
        return false;
    }

    /** [tp43] Waiting for the cage: to its own cell round the stop (MineLift.queueSpot), and stood there facing the cage. */
    private void queueUp(int stop) {
        if (!(a instanceof VillageFolkEntity f) || f.ownerId() == null || !(a.level() instanceof ServerLevel level)) { a.getNavigation().stop(); return; }
        if ((a.tickCount + a.getId()) % 10 != 0) return;
        BlockPos spot = com.jrpetty.mcassistant.entity.MineLift.queueSpot(level, f.ownerId(), stop, a.getUUID());
        if (spot == null || at(spot)) {
            a.getNavigation().stop();
            com.jrpetty.mcassistant.entity.MineLift.Stop s = com.jrpetty.mcassistant.entity.MineLift.stopAt(f.ownerId(), stop);
            if (s != null) a.getLookControl().setLookAt(s.board().getX() + 0.5, s.board().getY() + 1.5, s.board().getZ() + 0.5);
            return;
        }
        if (a.getNavigation().isDone() || !spot.equals(a.getNavigation().getTargetPos())) a.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0.7D);
    }

    private void toStairs(int[] r) {
        route = stairs;
        ri = Math.min(r[2], route.size());
        rides.clear();
        walking = null;
    }

    private boolean at(BlockPos p) {
        double dx = a.getX() - (p.getX() + 0.5), dz = a.getZ() - (p.getZ() + 0.5);
        return dx * dx + dz * dz < 0.7 && Math.abs(a.getY() - p.getY()) < 1.1;
    }

    // ------------------------------------------------------------------ what has come down across the way

    /** [works98] Blocks fallen across the way and dug out again (the tests). */
    public static volatile int FALLS;
    /** [works98] Headway not made for this long (a second), and what lies in the way is looked at. */
    private static final int LOOK_AHEAD = 20;

    /**
     * [works98] Gravel or sand come down across a tunnel already cut: dug out, as it would dig any block at the face. The way
     * was taken for open because it had been cut. A town's miners stood at the foot of a fall in their drift three minutes each,
     * put the piece down and were sent up; the next was sent to the same spot, all day, on six drifts at once. True while it is
     * seen to.
     */
    private boolean fall(BlockPos dest) {
        if (!(a.level() instanceof ServerLevel level) || !(a instanceof VillageFolkEntity) || phase == Phase.CUT && digging != null) return false;
        if (digging != null) {                                   // at it
            BlockPos was = digging;
            digTick(level);
            if (digging == null) { FALLS++; stuck = LOOK_AHEAD - 8; blocks.remove(was.above()); }   // what lay on it comes down, and is looked at next
            return true;
        }
        // [mine420] A heap one block high is no hindrance to a pair of legs: it was hopped over, and lay in the drift for good, in the way of
        // every load after it. What lies in the way just by it is dug out in passing, stuck or not.
        boolean held = stuck >= LOOK_AHEAD && stuck % 4 == 0;
        if (!held && a.tickCount % 5 != 0) return false;
        BlockPos p = held ? fallen(level, dest) : underfoot(level, dest);
        if (p == null) return false;
        BlockState s = level.getBlockState(p);
        a.getNavigation().stop();
        a.equipBestTool(s);
        digging = p;
        workTicks = 0;
        workNeeded = com.jrpetty.mcassistant.entity.WorkTools.propPace(a, a.workTicksFor(s));
        return true;
    }

    /**
     * [mine420] The cells of its way by it at its feet's height, from this far behind to this far ahead (blocks), the nearest ahead first. (The
     * route itself is only the turns.)
     */
    private List<BlockPos> wayBy(BlockPos dest, double behind, double ahead) {
        BlockPos was = ri > 0 && ri - 1 < route.size() ? route.get(ri - 1) : a.blockPosition();
        Vec3 from = a.position(), dir = Vec3.atBottomCenterOf(dest).subtract(from).multiply(1, 0, 1);
        if (dir.lengthSqr() < 0.25) dir = Vec3.atBottomCenterOf(dest).subtract(Vec3.atBottomCenterOf(was)).multiply(1, 0, 1);
        if (dir.lengthSqr() < 0.25) return List.of();
        double left = Math.sqrt(from.subtract(Vec3.atBottomCenterOf(dest)).multiply(1, 0, 1).lengthSqr());
        dir = dir.normalize();
        java.util.LinkedHashSet<BlockPos> out = new java.util.LinkedHashSet<>();
        int y = a.blockPosition().getY();
        for (double t = 0; t <= Math.min(ahead, left); t += 0.3) out.add(BlockPos.containing(from.x + dir.x * t, y, from.z + dir.z * t));
        for (double t = 0.3; t <= behind; t += 0.3) out.add(BlockPos.containing(from.x - dir.x * t, y, from.z - dir.z * t));
        return new ArrayList<>(out);
    }

    /** [mine420] A loose block lying in the cells of the way by it, its own to break; null if there is none. (Behind it too: what lay on the last piece comes down after it has passed.) */
    @Nullable
    private BlockPos underfoot(ServerLevel level, BlockPos dest) {
        java.util.UUID v = null;
        // Up on the heap itself, its tunnel's floor a block below: what it stands on too, or it goes over the lot along the top.
        int low = dest.getY() == a.blockPosition().getY() - 1 ? -1 : 0;
        for (BlockPos c : wayBy(dest, 4.0, 2.0)) {
            for (int h = 1; h >= low; h--) {
                BlockPos p = c.above(h);
                BlockState s = level.getBlockState(p);
                if (!(s.getBlock() instanceof FallingBlock)) continue;
                if (v == null) v = village().id;
                if (!MineWorks.mayCut(level, v, p, s) || waterBehind(level, p) && !hasSealer()) return null;
                return p;
            }
        }
        return null;
    }

    /**
     * [mine420] No floor to the works where its way goes (a landing cut out over a cave, a vein taken out from under a drift) and a drop below:
     * laid out of its own pack, a stone at a time, as it comes to it. The miners stood at the edge eight seconds and were put across, every
     * shift, ten times in eleven. True when one was laid.
     */
    private boolean bridge(ServerLevel level, BlockPos dest) {
        if (dest.getY() != a.blockPosition().getY() || !a.onGround()) return false;
        java.util.UUID v = null;
        for (BlockPos c : wayBy(dest, 0.0, 2.4)) {
            BlockPos f = c.below();
            // Never across the lift's well or its doorway: the cage runs there.
            if (com.jrpetty.mcassistant.entity.MineLift.barred(c.getX(), c.getY(), c.getZ()) || com.jrpetty.mcassistant.entity.MineLift.barred(f.getX(), f.getY(), f.getZ())) return false;
            if (!level.getBlockState(f).getCollisionShape(level, f).isEmpty()) continue;
            if (!level.getBlockState(f.below()).getCollisionShape(level, f.below()).isEmpty()) continue;       // a step down, no more
            if (!open(c) || !level.getBlockState(f).canBeReplaced()) return false;
            if (v == null) v = village().id;
            if (!MineWorks.mayCut(level, v, f, level.getBlockState(f)) || !seal(f, false)) return false;
            a.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            BRIDGED++;
            return true;
        }
        return false;
    }

    /** [cross438] Cells of drift taken over a cave with a wall by them (the tests). */
    public static volatile int CROSSED;

    /** [mine420] Stones laid for a floor where the works had none (the tests). */
    public static volatile int BRIDGED;

    /** The first loose block lying in the way from where it stands to this spot, in reach and its own to break; null if there is none. */
    @Nullable
    private BlockPos fallen(ServerLevel level, BlockPos dest) {
        List<BlockPos> way = new ArrayList<>();
        way.add(a.blockPosition());
        for (int k = ri; k < route.size() && k < ri + 7; k++) way.add(route.get(k));
        if (!way.contains(dest)) way.add(dest);
        Vec3 eye = a.getEyePosition();
        java.util.UUID v = village().id;
        for (int i = 0; i < way.size(); i++) {
            BlockPos c = way.get(i);
            for (int h = i == 0 ? 2 : 1; h >= 0; h--) {          // over its own head too (the jump up a step)
                BlockPos p = c.above(h);
                BlockState s = level.getBlockState(p);
                if (!(s.getBlock() instanceof FallingBlock)) continue;
                if (eye.distanceTo(Vec3.atCenterOf(p)) > REACH || !MineWorks.mayCut(level, v, p, s)) return null;
                if (waterBehind(level, p) && !hasSealer()) return null;
                return p;
            }
        }
        // [plug483] A plug laid across the way against water that is gone: taken out again. (One with water against it stays: MineWorks.shutOff.)
        if (a.blockPosition().getY() == dest.getY()) for (BlockPos c : wayBy(dest, 0.0, 2.5)) {
            for (int h = 1; h >= 0; h--) {
                BlockPos p = c.above(h);
                BlockState s = level.getBlockState(p);
                if (!s.is(net.minecraft.world.level.block.Blocks.COBBLESTONE) && !s.is(net.minecraft.world.level.block.Blocks.COBBLED_DEEPSLATE)) continue;
                if (eye.distanceTo(Vec3.atCenterOf(p)) > REACH || waterBehind(level, p) || !MineWorks.mayCut(level, v, p, s)) return null;
                return p;
            }
        }
        return null;
    }

    /** Make for this spot; true once there (or put there when stuck). */
    private boolean walk(BlockPos dest) {
        if (at(dest)) return true;
        if (fall(dest)) return false;                            // [works98]
        if (a.tickCount % 4 == 0 && a instanceof VillageFolkEntity && a.level() instanceof ServerLevel bl && bridge(bl, dest)) stuck = Math.min(stuck, 20);   // [mine420]
        double d = a.distanceToSqr(Vec3.atBottomCenterOf(dest));
        boolean far = d > 256;
        // [fixes14] Along the tunnel in sight of the spot: stepped straight there. The pathfinder counts a spot a block
        // off as reached, and left the miner standing at the edge of the cell before, short of where the works wanted
        // it, until it was put there: ten hops a shift, on every step of the stair and every few blocks of a drift.
        boolean straight = !far && (stuck < 60 || !dest.equals(walking)) && straight(dest);
        if (!dest.equals(walking)) {
            walking = dest;
            best = d;
            stuck = 0;
            if (!straight) go(dest, far);
        } else if (!straight && a.getNavigation().isDone() && a.tickCount - lastGo >= REPLAN) {
            go(dest, far);                                       // [soak40] again, but not every tick (see REPLAN)
        }
        if (straight) {
            if (!a.getNavigation().isDone()) a.getNavigation().stop();
            a.getMoveControl().setWantedPosition(dest.getX() + 0.5, dest.getY(), dest.getZ() + 0.5, PACE);
            a.getLookControl().setLookAt(dest.getX() + 0.5, dest.getY() + 1.5, dest.getZ() + 0.5);
        }
        if (d < best - 0.2) { best = d; stuck = 0; } else stuck++;
        if (!far && (stuck == 40 || stuck == 100) && a.level() instanceof ServerLevel sl1) com.jrpetty.mcassistant.entity.ShaftStair.seenTo(sl1, a);   // [mine420]
        // [fixes14] No headway for three seconds: a hop up (a lip of rock, a stair's edge), and the pathfinder's way.
        if (!far && stuck == 60) {
            if (a.onGround()) a.getJumpControl().jump();
            go(dest, false);
        }
        // A long way off (on the surface, sent off somewhere): its long walk, given its time; then the shift is over.
        if (far) {
            if (stuck > 600) {
                stuck = 0;
                walking = null;
                letGo();                                         // [tp52] what it cut booked
                task = null;
                com.jrpetty.mcassistant.entity.MineWhy.note(a, "no way to " + dest.toShortString() + " (" + (int) Math.sqrt(d) + " off)");   // [econ32b]
                // [econ32b] On its way out, a long walk that got nowhere ends at the top, not where it stood below.
                if (phase == Phase.OUT && a.level() instanceof ServerLevel sl) { CLIMBING.remove(a.getUUID()); putAtTheTop(sl); finish(bye); return false; }
                // [econ32b] Down in the works on its way to a face it cannot reach: it climbs out, not left standing below.
                if (phase != Phase.OUT && MineWorks.below(a)) { beginOut("Can't find my way to my face — out of the works."); return false; }
                finish("Can't find my way to the pithead.");
            }
            return false;
        }
        if (stuck > 160) {                                       // [fixes14] the last resort, after eight seconds
            stuck = 0;
            // [tp49] Neither end in sight (from just beyond a player's sight, a miner was put six blocks along, into it).
            if (open(dest) && !com.jrpetty.mcassistant.entity.Blink.mayJumpTo(a, dest.getX() + 0.5, dest.getZ() + 0.5, "works: stuck on the way, put on the waypoint")) {
                // [tp43] In a player's sight: led along the open way to it, a step a tick (past a knot of folk at the stair
                // head, over the lip of a step), or, lost off the way, a fresh way from where it stands. Never put there.
                hopNote(dest);
                return leadOn(dest);
            }
            // [tp43] Out of sight too, led on along the way first (round a stair's corner, up its riser): put there only if
            // that got it nowhere either.
            if (open(dest) && !dest.equals(ledTo) && a instanceof VillageFolkEntity) {
                ledTo = dest.immutable();
                LEAD_UNSEEN++;
                return leadOn(dest);
            }
            if (open(dest)) {
                a.getNavigation().stop();
                hopNote(dest);                                   // [fixes14] why it was stuck, for the tests
                a.teleportTo(dest.getX() + 0.5, dest.getY(), dest.getZ() + 0.5);
                teleports++;
                TELEPORTS++;
            }
            return true;
        }
        return false;
    }

    /** [tp43] Fresh ways planned in a row for a walk that was stuck in sight; three, and it waits on its way instead. */
    private int replans;
    /** [tp43] The spot it was last led on to out of sight (stuck again on the way there, it is put there). */
    @Nullable private BlockPos ledTo;
    /** [tp43] Leads tried out of sight before a hop (the tests). */
    public static int LEAD_UNSEEN;

    /**
     * [tp43] Stuck on its way with a player watching: led along the cells of its route from the next to this one, if it
     * stands by the way (the works' route is cut open, cell to cell); off the way, a fresh route from where it stands. False:
     * not there yet (the lead, or the new walk, takes it on).
     */
    private boolean leadOn(BlockPos dest) {
        LEADS++;
        List<BlockPos> cells = new ArrayList<>();
        int k = ri;
        for (; k < route.size(); k++) {
            cells.add(route.get(k));
            if (route.get(k).equals(dest)) break;
        }
        // From the cell of the way nearest where it stands (it may have come off it a little ahead or behind).
        int near = -1;
        double nearD = 2.5;
        for (int i = 0; i < cells.size(); i++) {
            double dd = a.position().distanceTo(Vec3.atBottomCenterOf(cells.get(i)));
            if (dd <= nearD) { nearD = dd; near = i; }
        }
        if (near >= 0 && a instanceof VillageFolkEntity f && com.jrpetty.mcassistant.entity.Stroll.along(f, squared(cells.subList(near, cells.size())))) {
            replans = 0;
            LEAD_STROLLS++;
            return false;
        }
        // Below the spot, close under it (fallen down a lip or into a pit beside the stair): it builds itself up a block at
        // a time out of the cobblestone in its pack (Footholds, taken up again after), and walks on from the top.
        Vec3 flat = new Vec3(dest.getX() + 0.5 - a.getX(), 0, dest.getZ() + 0.5 - a.getZ());
        if (dest.getY() > a.getY() + 1.2 && flat.length() <= 4.5 && com.jrpetty.mcassistant.entity.Footholds.rise(a, com.jrpetty.mcassistant.entity.Footholds.Purpose.ESCAPE)) {
            stuck = 150;                                                        // the next block in half a second
            replans = 0;
            LEAD_RISES++;
            return false;
        }
        // The spot a few blocks off and the way to it shut (a block it sealed a spring with, a lip of rock): it digs through
        // (its own works), a block or two a look, and steps on.
        if (a.position().distanceTo(Vec3.atBottomCenterOf(dest)) <= 4.5 && a.level() instanceof ServerLevel dl && a instanceof VillageFolkEntity f2) {
            int dug = digToward(dl, dest);
            if (dug >= 0 && com.jrpetty.mcassistant.entity.Stroll.alongPoints(f2, List.of(a.position(), Vec3.atBottomCenterOf(dest)))) {
                replans = 0;
                LEAD_STROLLS++;
                if (dug > 0) LEAD_DIGS++;
                return false;
            }
        }
        LEAD_REPLANS++;
        if (++replans > 3 || !(a.level() instanceof ServerLevel level)) { replans = 0; walking = null; return false; }
        walking = null;
        if (phase == Phase.OUT) { beginOut(bye); return false; }                // a fresh way up from here
        if (phase == Phase.WALK && task != null && a instanceof VillageFolkEntity f) {
            setRoute(level, MineWorks.route(level, a, task));                  // a fresh way to the face from here
            return false;
        }
        if (phase == Phase.BREAK) { breakAt = null; phase = Phase.NEXT; return false; }
        return false;
    }

    /**
     * [tp43] The way's cells with a corner put in wherever it goes on the slant (a turn of the stair a step up and a step
     * across both): nobody walks through the corner of the rock between, and the lead stopped there, a shift long, short
     * of a step it could have taken in two. Its own cell first, so the first step is looked at too.
     */
    private List<BlockPos> squared(List<BlockPos> cells) {
        List<BlockPos> out = new ArrayList<>();
        BlockPos prev = a.blockPosition();
        out.add(prev);
        for (BlockPos c : cells) {
            int dx = c.getX() - prev.getX(), dz = c.getZ() - prev.getZ();
            if (dx != 0 && dz != 0 && Math.abs(dx) + Math.abs(dz) <= 9) {
                // Round the corner one way or the other (along x then z, or z then x), at either end's height: the first
                // way whose every cell is open with a floor under it.
                int hi = Math.max(prev.getY(), c.getY()), lo = Math.min(prev.getY(), c.getY());
                List<BlockPos> way = null;
                for (int y : new int[]{ lo, hi }) {
                    for (boolean xFirst : new boolean[]{ true, false }) {
                        List<BlockPos> w = new ArrayList<>();
                        int x = prev.getX(), z = prev.getZ();
                        boolean ok = true;
                        for (int leg = 0; leg < 2 && ok; leg++) {
                            boolean alongX = (leg == 0) == xFirst;
                            int n = alongX ? Math.abs(dx) : Math.abs(dz), st = alongX ? Integer.signum(dx) : Integer.signum(dz);
                            for (int k = 0; k < n && ok; k++) {
                                if (alongX) x += st; else z += st;
                                if (x == c.getX() && z == c.getZ()) break;
                                BlockPos q = new BlockPos(x, y, z);
                                ok = open(q) && !a.level().getBlockState(q.below()).getCollisionShape(a.level(), q.below()).isEmpty();
                                if (ok) w.add(q);
                            }
                        }
                        if (ok) { way = w; break; }
                    }
                    if (way != null) break;
                }
                if (way != null) out.addAll(way);
            }
            out.add(c);
            prev = c;
        }
        return out;
    }

    /**
     * [tp43] The blocks on the straight way from its feet to this spot that would stop it (at its feet's height and its
     * head's, at each end's), broken as it would break them at the face, up to three; -1 if the way is shut by something it
     * may not or cannot break (bedrock, a chest, a fluid, a spring). The number broken otherwise.
     */
    private int digToward(ServerLevel level, BlockPos dest) {
        Vec3 from = a.position(), to = Vec3.atBottomCenterOf(dest);
        java.util.LinkedHashSet<BlockPos> shut = new java.util.LinkedHashSet<>();
        int lo = Math.min(a.blockPosition().getY(), dest.getY()), hi = Math.max(a.blockPosition().getY(), dest.getY()) + 1;
        double len = from.distanceTo(to);
        int steps = Math.max(1, (int) Math.ceil(len / 0.4));
        for (int i = 1; i <= steps; i++) {
            double t = i / (double) steps;
            int x = net.minecraft.util.Mth.floor(from.x + (to.x - from.x) * t), z = net.minecraft.util.Mth.floor(from.z + (to.z - from.z) * t);
            int y = net.minecraft.util.Mth.floor(from.y + (to.y - from.y) * t);
            for (int yy = Math.max(lo, y); yy <= Math.min(hi, y + 1); yy++) {
                BlockPos p = new BlockPos(x, yy, z);
                net.minecraft.world.level.block.state.BlockState st = level.getBlockState(p);
                if (st.getCollisionShape(level, p).isEmpty()) continue;
                if (!level.getFluidState(p).isEmpty() || st.hasBlockEntity() || st.getDestroySpeed(level, p) < 0) return -1;
                shut.add(p);
            }
        }
        if (shut.size() > 3) return -1;
        for (BlockPos p : shut) {
            a.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            level.destroyBlock(p, true, a);
            broke++;
        }
        return shut.size();
    }

    /** [tp43] Stuck walks led on (or re-planned) in a player's sight instead of put there. */
    public static volatile int LEADS, LEAD_STROLLS, LEAD_REPLANS, LEAD_DIGS, LEAD_RISES;

    /**
     * [fixes14] Is this spot a short straight walk from where it stands, every block of the way open two high (at its
     * own level or the spot's: a step of the stair)?
     */
    private boolean straight(BlockPos dest) {
        Vec3 from = a.position(), to = Vec3.atBottomCenterOf(dest);
        double dx = to.x - from.x, dz = to.z - from.z, len = Math.sqrt(dx * dx + dz * dz);
        if (len > 8.0 || Math.abs(to.y - from.y) > 1.6) return false;
        int lo = Math.min(a.blockPosition().getY(), dest.getY()), hi = Math.max(a.blockPosition().getY(), dest.getY());
        int steps = (int) Math.ceil(len / 0.4);
        for (int i = 1; i <= steps; i++) {
            double f = i / (double) steps;
            int x = net.minecraft.util.Mth.floor(from.x + dx * f), z = net.minecraft.util.Mth.floor(from.z + dz * f);
            boolean ok = false;
            for (int y = lo; y <= hi && !ok; y++) ok = open(new BlockPos(x, y, z));
            if (!ok) return false;
        }
        return true;
    }

    private void go(BlockPos dest, boolean far) {
        lastGo = a.tickCount;                                    // [soak40]
        // [0.380.0] A stop at a time: asked for a hundred blocks at once the pathfinder ran out part way, and a town's miners
        // gave their shifts up ninety blocks from the pithead ("no way to").
        if (far) { a.walkByStops(dest, 1.1D); return; }
        // [fixes14] To the spot itself (the pathfinder's own reach of a block stopped it a cell short).
        net.minecraft.world.level.pathfinder.Path path = a.getNavigation().createPath(dest, 0);
        if (path != null) a.getNavigation().moveTo(path, PACE);
        else a.getNavigation().moveTo(dest.getX() + 0.5, dest.getY(), dest.getZ() + 0.5, PACE);
    }

    /**
     * [econ32c] The pace along the works' own tunnels: a jog, as a miner who knows them goes. With the cage in the shaft
     * the walk along the drifts (a hundred blocks and more out from the landing on a worked level) was most of a shift:
     * a quarter at the face, three fifths walking.
     */
    private static final double PACE = 1.5D;

    /**
     * [soak40] The least ticks between one way to the spot and the next while the last has run out short of it. A path
     * that ended short (a partial one, or none) was planned again the very next tick, every tick of the three seconds
     * before the hop and the eight before the last resort (ten for a long walk): six miners in the drifts of a town of
     * seventy spent a fifteenth of the server's whole tick in the pathfinder.
     */
    private static final int REPLAN = 10;
    private int lastGo = -REPLAN;

    /** [tp52] Is this cell of the task open its full height already (cut, its floor aside)? */
    private static boolean cellOpen(ServerLevel level, MineWorks.Task t, int i) {
        BlockPos c = t.cells.get(i);
        for (int h = 0; h < t.height; h++) {
            BlockState s = level.getBlockState(c.above(h));
            if (!(s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty())) return false;
        }
        return true;
    }

    private boolean open(BlockPos p) {
        return a.level().getBlockState(p).getCollisionShape(a.level(), p).isEmpty()
            && a.level().getBlockState(p.above()).getCollisionShape(a.level(), p.above()).isEmpty();
    }

    // ------------------------------------------------------------------ cutting

    /** The next cell readied: what is ahead looked at, the blocks to break listed, top first. False when the task ended. */
    private boolean prepare(ServerLevel level) {
        MineWorks.Task t = task;
        if (t == null) return false;
        if (ci >= t.cells.size()) { report(""); return false; }
        BlockPos cell = t.cells.get(ci);
        String why = MineWorks.ahead(level, t, cell);
        if ("lava".equals(why) && wantsLava(level)) {             // [lava436] cut through to and quenched, and the drift goes on
            for (BlockPos p : MineWorks.lavaAt(level, t, cell)) seal(p, true);
            why = MineWorks.ahead(level, t, cell);
        }
        if (why != null) {
            if (t.kind == MineWorks.Kind.BRANCH && "tunnel".equals(why)) why = "tunnel";
            report(why);
            return false;
        }
        blocks.clear();
        for (int h = t.height - 1; h >= 0; h--) {
            BlockPos p = cell.above(h);
            // In the shaft and the landing water and lava are stopped where they stand and cut out with the rock.
            if (!level.getFluidState(p).isEmpty()) seal(p, level.getFluidState(p).is(FluidTags.LAVA));
            blocks.add(p);
        }
        return true;
    }

    private void cut(ServerLevel level) {
        MineWorks.Task t = task;
        if (t == null) { phase = Phase.NEXT; return; }
        if (digging != null) { digTick(level); return; }
        // Not where it stands to work: there first.
        BlockPos stand = t.stand.get(Math.min(ci, t.stand.size() - 1));
        if (!vein.isEmpty()) { followVein(level, t); return; }
        // Sent off somewhere (a rescue, a fright): back by the way down first.
        // [fixes14] (Or out of sight of it down the stair or round a turn: the pathfinder lost its way in the shaft's
        // turns, and the miner was put there.)
        double far = a.distanceToSqr(Vec3.atBottomCenterOf(stand));
        if ((far > 256 || far > 12 && !straight(stand)) && a.level() instanceof ServerLevel sl0) {
            List<BlockPos> back = new ArrayList<>(MineWorks.route(sl0, a, t));
            back.add(stand);
            setRoute(sl0, back);                                // [econ32c]
            walking = null;
            vein.clear();
            resumeAt = ci;
            phase = Phase.WALK;
            return;
        }
        // Where it stands to work, unless what is next to break is in its reach from where it is.
        BlockPos nextBlock = blocks.peek();
        boolean inReach = nextBlock != null && a.getEyePosition().distanceTo(Vec3.atCenterOf(nextBlock)) <= REACH;
        if (!inReach && !at(stand) && a.distanceToSqr(Vec3.atBottomCenterOf(stand)) > 2.2) {
            if (!walk(stand)) return;
        }
        while (!blocks.isEmpty()) {
            BlockPos p = blocks.peek();
            BlockState s = level.getBlockState(p);
            if (s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty()) { blocks.poll(); continue; }
            if (!s.getFluidState().isEmpty() && s.canBeReplaced()) {
                if (!seal(p, s.getFluidState().is(FluidTags.LAVA))) plug(level);
                return;
            }
            UVillage v = village();
            if (!MineWorks.mayCut(level, v.id, p, s)) { blocks.clear(); report("made"); return; }
            // [tp47] Water behind this block (a lake's bed over the drift, a flooded cave in its wall) and nothing in the pack to
            // stop it with: a drift is not cut into it (it turns, as at water in its way); the water is never let in.
            if ((t.kind == MineWorks.Kind.FACE || t.kind == MineWorks.Kind.BRANCH) && waterBehind(level, p) && !hasSealer()
                    && !s.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) && !s.is(net.minecraft.world.level.block.Blocks.COBBLESTONE)) {   // (stone breaks to the block it wants)
                blocks.clear();
                report("water");
                return;
            }
            a.equipBestTool(s);
            digging = p;
            workTicks = 0;
            workNeeded = com.jrpetty.mcassistant.entity.WorkTools.propPace(a, a.workTicksFor(s));
            return;
        }
        // The cell is open: its floor made good, dressed, and on to the next.
        BlockPos cell = t.cells.get(ci);
        BlockPos floor = cell.below();
        BlockState fs = level.getBlockState(floor);
        if (!fs.isFaceSturdy(level, floor, Direction.UP) && !(fs.getBlock() instanceof net.minecraft.world.level.block.StairBlock)) {
            if (!fs.getFluidState().isEmpty() || fs.canBeReplaced()) {
                // A drift stops at a hole it cannot bridge; the shaft and the landing go on (the ground falling away on a
                // hillside under a step), the step's floor laid when the miner has the stone for it.
                if (!seal(floor, fs.getFluidState().is(FluidTags.LAVA)) && t.kind != MineWorks.Kind.SHAFT && t.kind != MineWorks.Kind.ROOM) { report("hole"); return; }
            }
        }
        t.cut = ci + 1;
        if (t.kind == MineWorks.Kind.FACE) {                         // [cross438] over a cave: a low wall where the drop would hurt
            Direction on = Direction.fromDelta(cell.getX() - stand.getX(), 0, cell.getZ() - stand.getZ());
            if (on != null) {
                List<BlockPos> walls = com.jrpetty.mcassistant.entity.CaveCrossing.sides(level, village().id, cell, on);
                for (BlockPos q : walls) seal(q, false);
                if (!walls.isEmpty()) CROSSED++;
            }
        }
        MineWorks.dress(level, a, t, ci);
        ci++;
        if (fluidAhead != null) { String why = fluidAhead; fluidAhead = null; report(why); return; }
        if (ci >= t.cells.size()) { report(""); return; }
        prepare(level);
    }

    private record UVillage(@Nullable java.util.UUID id) {}

    private UVillage village() {
        return new UVillage(a instanceof VillageFolkEntity f ? f.ownerId() : null);
    }

    private void digTick(ServerLevel level) {
        BlockPos pos = digging;
        if (pos == null) return;
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty()) { digging = null; return; }
        a.getLookControl().setLookAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        if (++workTicks < workNeeded) {
            if (workTicks % 8 == 0) {
                a.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                a.workHit(pos);
            }
            return;
        }
        digging = null;
        boolean ore = com.jrpetty.mcassistant.entity.OreSight.isOre(state);
        if (!level.destroyBlock(pos, true, a)) return;
        broke++;
        BROKEN++;
        if (task != null) task.broke++;
        MineWorks.dug(village().id, pos);                       // [tp52] the works' own opening, not a cave (MineWorks.ahead)
        a.note(AssistantEntity.Deed.BLOCKS_MINED, 1);
        if (ore) {
            oreTaken++;
            if (task != null) task.ore++;
            com.jrpetty.mcassistant.entity.OreNotes.taken(level, pos);
            a.note(AssistantEntity.Deed.ORE_FOUND, 1);
            a.noteRichSpot(pos);
            if (a instanceof VillageFolkEntity folk) com.jrpetty.mcassistant.entity.FolkSkills.oreLuck(folk, state, pos);
        }
        a.damageHeldTool();
        sweep(pos);                                          // [tp47] what it broke in hand first: the block to stop water with
        // What the break opened onto: water and lava stopped, the fall of gravel over it taken down, ore in the walls followed.
        boolean openLava = false;
        for (Direction d : Direction.values()) {
            BlockPos side = pos.relative(d);
            net.minecraft.world.level.material.FluidState fl = level.getFluidState(side);
            if (fl.isEmpty()) continue;
            boolean lava = fl.is(FluidTags.LAVA);
            if (seal(side, lava)) {
                SEALED++;
                // Stopped in the drift's own way ahead: it is not tunnelled through; the drift turns round it after this cell.
                if (task != null && (task.kind == MineWorks.Kind.FACE || task.kind == MineWorks.Kind.BRANCH) && !(lava && wantsLava(level)) && aheadInTask(side)) {
                    fluidAhead = lava ? "lava" : "water";
                }
                if (!saidSealed) { saidSealed = true; a.sayRoutine(lava ? "Lava behind the rock — stopped it with cobble." : "Water coming in — walled it off."); }
            } else if (lava) openLava = true;
        }
        // [growth22] And the open air it broke through to (a hill's flank): stopped up again with a block from the pack.
        if (task != null && task.kind != MineWorks.Kind.SHAFT) {
            for (Direction d : Direction.values()) {
                if (d == Direction.DOWN) continue;
                BlockPos side = pos.relative(d);
                BlockState ss = level.getBlockState(side);
                if (!(ss.isAir() || ss.canBeReplaced() && ss.getFluidState().isEmpty()) || inTask(side)) continue;
                if (side.getY() < level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, side.getX(), side.getZ())) continue;
                if (seal(side, false)) { SEALED++; DAYLIGHT_SEALED++; }
            }
        }
        sweep(pos);
        if (openLava) { beginOut("Lava, and nothing to stop it with — out of here."); return; }
        BlockPos above = pos.above();
        // [stairs44] In the shaft and a landing what would fall in from over the cut (sand, gravel) is made firm where it lies,
        // not dug up after: a shaft sunk in sand was a chimney of falling sand, and its sand filled the steps under it.
        if (task != null && (task.kind == MineWorks.Kind.SHAFT || task.kind == MineWorks.Kind.ROOM) && !inTask(above)
                && com.jrpetty.mcassistant.entity.ShaftStair.shoreIfFalls(level, above)) above = above.above(64);
        for (int g = 0; g < 6 && level.getBlockState(above).getBlock() instanceof FallingBlock; g++) {
            blocks.addFirst(above);
            above = above.above();
        }
        for (Direction d : Direction.values()) {
            BlockPos n = pos.relative(d);
            if (veinSeen.contains(n.asLong())) continue;
            BlockState ns = level.getBlockState(n);
            if (com.jrpetty.mcassistant.entity.OreSight.isOre(ns) && !inTask(n)) traceVein(level, n);
        }
    }

    /** Water or lava stopped here: in a cell of this task still to come, or the one straight on past its last? */
    private boolean aheadInTask(BlockPos p) {
        MineWorks.Task t = task;
        if (t == null) return false;
        List<BlockPos> ahead = new ArrayList<>(t.cells.subList(Math.min(ci + 1, t.cells.size()), t.cells.size()));
        if (!t.cells.isEmpty()) {
            BlockPos last = t.cells.get(t.cells.size() - 1), before = t.cells.size() > 1 ? t.cells.get(t.cells.size() - 2) : t.stand.get(0);
            ahead.add(last.offset(last.getX() - before.getX(), 0, last.getZ() - before.getZ()));
        }
        for (BlockPos c : ahead) {
            if (c.getX() == p.getX() && c.getZ() == p.getZ() && p.getY() >= c.getY() && p.getY() < c.getY() + t.height) return true;
        }
        return false;
    }

    /** What was stopped in the way ahead of the cell being cut ("water", "lava"), or null. */
    @Nullable private String fluidAhead;

    private boolean inTask(BlockPos p) {
        if (task == null) return false;
        for (BlockPos c : task.cells) {
            if (c.getX() == p.getX() && c.getZ() == p.getZ() && p.getY() >= c.getY() && p.getY() < c.getY() + task.height) return true;
        }
        return false;
    }

    /** The whole vein this ore is part of (touching, corners too), as far as it runs in the mine's ground. */
    private void traceVein(ServerLevel level, BlockPos start) {
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        q.add(start);
        veinSeen.add(start.asLong());
        java.util.UUID v = village().id;
        int n = 0;
        while (!q.isEmpty() && n < MOST_VEIN) {
            BlockPos p = q.poll();
            BlockState s = level.getBlockState(p);
            if (!MineWorks.mayCut(level, v, p, s)) continue;
            if (MineWorks.daylight(level, p, 1)) continue;          // [growth22] ore in the hill's skin stays: taking it opens the drift to the slope
            vein.add(p);
            n++;
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos o = p.offset(dx, dy, dz);
                if (veinSeen.contains(o.asLong())) continue;
                if (com.jrpetty.mcassistant.entity.OreSight.isOre(level.getBlockState(o))) {
                    veinSeen.add(o.asLong());
                    q.add(o);
                }
            }
        }
    }

    /** The next block of the vein: broken from where it stands if in reach and bare, else from the nearest spot of its
     *  cut tunnel that reaches it, else left for another day. */
    private void followVein(ServerLevel level, MineWorks.Task t) {
        BlockPos v = vein.peek();
        BlockState s = level.getBlockState(v);
        if (!com.jrpetty.mcassistant.entity.OreSight.isOre(s)) { vein.poll(); return; }
        Vec3 eye = a.getEyePosition();
        if (bare(level, v) && eye.distanceTo(Vec3.atCenterOf(v)) <= REACH) {
            vein.poll();
            a.equipBestTool(s);
            if (!a.getMainHandItem().isCorrectToolForDrops(s)) { LEFT++; return; }   // not for this pick
            digging = v;
            workTicks = 0;
            workNeeded = com.jrpetty.mcassistant.entity.WorkTools.propPace(a, a.workTicksFor(s));
            return;
        }
        // A spot of the tunnel cut so far that reaches it, or an ore hole a folk can stand in.
        BlockPos spot = null;
        double bestD = Double.MAX_VALUE;
        List<BlockPos> spots = new ArrayList<>(t.stand.subList(0, Math.min(ci + 1, t.stand.size())));
        for (int i = 0; i < ci && i < t.cells.size(); i++) spots.add(t.cells.get(i));
        for (BlockPos p : spots) {
            double d = Vec3.atBottomCenterOf(p).add(0, 1.6, 0).distanceTo(Vec3.atCenterOf(v));
            if (d <= REACH - 0.6 && d < bestD && open(p)) { bestD = d; spot = p; }
        }
        if (spot == null || !bare(level, v)) {
            vein.poll();
            LEFT++;                                          // buried behind ore it could not get at, or out of reach
            return;
        }
        // At the spot already and still out of reach (or a walk that went nowhere): left for another day.
        if (at(spot) || ++veinWalks > 200) {
            vein.poll();
            veinWalks = 0;
            LEFT++;
            return;
        }
        if (walk(spot)) veinWalks = 0;
    }

    private int veinWalks;
    private int outTicks;
    /** The cell it goes back to after a walk back by the way down. */
    private int resumeAt;

    private boolean bare(ServerLevel level, BlockPos p) {
        for (Direction d : Direction.values()) {
            BlockState s = level.getBlockState(p.relative(d));
            if (s.isAir() || s.canBeReplaced() && s.getFluidState().isEmpty()) return true;
        }
        return false;
    }

    /** [tp47] Is there water (or lava) beside this block, not in a cell of this task, that breaking it would let in? */
    private boolean waterBehind(ServerLevel level, BlockPos p) {
        for (Direction d : Direction.values()) {
            if (d == Direction.DOWN) continue;
            BlockPos side = p.relative(d);
            if (!level.getFluidState(side).isEmpty() && !inTask(side)) return true;
        }
        return false;
    }

    /** [tp47] Has it a block in its pack to stop water with (seal's)? */
    private boolean hasSealer() {
        for (ItemStack s : a.getInventoryItems()) {
            if (!BuildGoal.isBuildingBlock(s)) continue;
            if (((net.minecraft.world.item.BlockItem) s.getItem()).getBlock().defaultBlockState().getBlock() instanceof FallingBlock) continue;
            return true;
        }
        return false;
    }

    /** Water or lava stopped here with a block from its pack (cobblestone first; for lava nothing that burns or falls). */
    private boolean seal(BlockPos pos, boolean lava) {
        var inv = a.getInventoryItems();
        int bestI = -1, bestRank = Integer.MAX_VALUE;
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.get(i);
            if (!BuildGoal.isBuildingBlock(s) && !s.is(Items.GRAVEL) && !s.is(net.minecraft.tags.ItemTags.SAND)) continue;
            BlockState st = ((net.minecraft.world.item.BlockItem) s.getItem()).getBlock().defaultBlockState();
            // [0.380.0] Gravel and sand last, and only on something they lie on: beside a lake they are all a shaft is cut in.
            boolean loose = st.getBlock() instanceof FallingBlock;
            if (loose && FallingBlock.isFree(a.level().getBlockState(pos.below()))) continue;
            if (lava && st.ignitedByLava()) continue;
            int rank = s.is(Items.COBBLESTONE) ? 0 : s.is(Items.COBBLED_DEEPSLATE) ? 1 : loose ? 3 : 2;
            if (rank < bestRank) { bestRank = rank; bestI = i; }
        }
        if (bestI < 0) return false;
        ItemStack s = inv.get(bestI);
        BlockState st = ((net.minecraft.world.item.BlockItem) s.getItem()).getBlock().defaultBlockState();
        s.shrink(1);
        if (s.isEmpty()) inv.set(bestI, ItemStack.EMPTY);
        boolean source = lava && a.level().getFluidState(pos).isSource();
        a.level().setBlockAndUpdate(pos, st);
        a.placeSound(pos);
        if (source && a instanceof VillageFolkEntity folk) folk.stoppedLava(pos);      // [lava436] its obsidian, for the gateway
        return true;
    }

    /** [lava436] Does the town want what this miner could make of lava (VillageFolkEntity.lavaWanted)? */
    private boolean wantsLava(ServerLevel level) { return a instanceof VillageFolkEntity folk && folk.lavaWanted(level); }

    private void sweep(BlockPos around) {
        for (ItemEntity drop : a.level().getEntitiesOfClass(ItemEntity.class, new AABB(around).inflate(2.5))) {
            if (com.jrpetty.mcassistant.entity.Rubble.leaves(a, drop.getItem())) { drop.discard(); continue; }   // [rubble440]
            ItemStack picked = drop.getItem().copy();
            ItemStack leftover = a.insertItem(drop.getItem());
            com.jrpetty.mcassistant.entity.Economy.gathered(a, picked, picked.getCount() - leftover.getCount());
            if (leftover.isEmpty()) drop.discard(); else drop.setItem(leftover);
        }
    }

    /** The task over (why it stopped short, or ""): told to the works, and on to the next. */
    private void report(String why) {
        MineWorks.Task t = task;
        task = null;
        fluidAhead = null;
        blocks.clear();
        digging = null;
        if (t == null) return;
        t.why = why == null ? "" : why;
        if (a instanceof VillageFolkEntity f && a.level() instanceof ServerLevel level) MineWorks.done(level, f, t);
        tasks++;
        if (phase != Phase.OUT) phase = Phase.NEXT;
    }

    // ------------------------------------------------------------------ for the tests

    public static volatile int TELEPORTS, BROKEN, SEALED, LEFT, DAYLIGHT_SEALED;   // [growth22] DAYLIGHT_SEALED
    private static final java.util.Map<java.util.UUID, String> STATE = new java.util.concurrent.ConcurrentHashMap<>();

    /** Tests: what this miner's shift is at. */
    public static String stateForTests(AssistantEntity a) {
        return STATE.getOrDefault(a.getUUID(), "-");
    }

    /** Tests: the counts kept since the last reset. */
    public static int[] countsForTests() {
        return new int[]{ BROKEN, SEALED, LEFT, TELEPORTS };
    }

    /** [fixes14] Shifts worked, and the last few hops with what stood in the way (the tests read them). */
    public static volatile int SHIFTS;
    /** [growth22] Blocks broken and ticks spent over all the shifts counted in SHIFTS. */
    public static volatile long SHIFT_BLOCKS, SHIFT_TICKS_ALL;

    /** [growth22] The shifts in words, for the mine's report: how many, blocks and minutes a shift, why they ended. */
    public static String shiftsLine() {
        if (SHIFTS <= 0) return null;
        java.util.List<java.util.Map.Entry<String, Integer>> e = new java.util.ArrayList<>(ENDS.entrySet());
        e.sort((x, y) -> y.getValue() - x.getValue());
        StringBuilder sb = new StringBuilder("Shifts: " + SHIFTS + ", " + (SHIFT_BLOCKS / SHIFTS) + " blocks and " + (SHIFT_TICKS_ALL / SHIFTS / 1200)
            + " minutes a shift; ended:");
        for (int i = 0; i < Math.min(5, e.size()); i++) sb.append(i == 0 ? " " : ", ").append(e.get(i).getKey()).append(" ").append(e.get(i).getValue());
        sb.append(". ").append(timeLine());                      // [econ32c]
        return sb.toString();
    }
    private static final java.util.concurrent.ConcurrentLinkedDeque<String> HOPS = new java.util.concurrent.ConcurrentLinkedDeque<>();

    public static final java.util.Map<String, Integer> ENDS = new java.util.concurrent.ConcurrentHashMap<>();

    public static List<String> hopsForTests() {
        return new ArrayList<>(HOPS);
    }

    /** [way91] What stands round it at its feet and its head, for the note of a hop. */
    private String round(BlockPos at) {
        StringBuilder sb = new StringBuilder(" round");
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            sb.append(' ').append(d.getName().charAt(0)).append('=')
                .append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(a.level().getBlockState(at.relative(d)).getBlock()).getPath()).append('/')
                .append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(a.level().getBlockState(at.relative(d).above()).getBlock()).getPath());
        }
        return sb.toString();
    }

    /** [mine420] The floor between here and there, a row a line of blocks along z: open (.), shut at the feet (f), at the head (h) or both (#), no floor (o). */
    private String plan(BlockPos at, BlockPos dest) {
        if (at.distManhattan(dest) > 14) return "";
        StringBuilder b = new StringBuilder(" plan from " + (Math.min(at.getX(), dest.getX()) - 1) + "," + (Math.min(at.getZ(), dest.getZ()) - 1) + ":");
        for (int z = Math.min(at.getZ(), dest.getZ()) - 1; z <= Math.max(at.getZ(), dest.getZ()) + 1; z++) {
            b.append(' ');
            for (int x = Math.min(at.getX(), dest.getX()) - 1; x <= Math.max(at.getX(), dest.getX()) + 1; x++) {
                BlockPos p = new BlockPos(x, at.getY(), z);
                boolean feet = !a.level().getBlockState(p).getCollisionShape(a.level(), p).isEmpty(), head = !a.level().getBlockState(p.above()).getCollisionShape(a.level(), p.above()).isEmpty();
                boolean floor = !a.level().getBlockState(p.below()).getCollisionShape(a.level(), p.below()).isEmpty();
                b.append(feet && head ? '#' : feet ? 'f' : head ? 'h' : floor ? '.' : 'o');
            }
        }
        int said = 0;
        for (BlockPos c : wayBy(dest, 0.0, 2.0)) for (int h = -2; h <= 2 && said < 14; h++) {
            BlockState q = a.level().getBlockState(c.above(h));
            if (q.isAir()) continue;
            b.append(said++ == 0 ? " ahead" : "").append(' ').append(c.getX() - at.getX()).append(',').append(h).append(',').append(c.getZ() - at.getZ()).append('=')
                .append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(q.getBlock()).getPath());
        }
        return b.toString();
    }

    private void hopNote(BlockPos dest) {
        net.minecraft.world.level.pathfinder.Path path = a.getNavigation().getPath();
        BlockPos at = a.blockPosition();
        int folk = a.level().getEntitiesOfClass(AssistantEntity.class, a.getBoundingBox().inflate(1.2), o -> o != a).size();
        HOPS.addLast(phase + (task == null ? "" : " " + task.kind) + " at " + a.position().x + "," + a.position().y + "," + a.position().z
            + " to " + dest.toShortString() + " (" + (dest.getX() - at.getX()) + "," + (dest.getY() - at.getY()) + "," + (dest.getZ() - at.getZ()) + ")"
            + " path " + (path == null ? "none" : (path.isDone() ? "done " : "") + path.getNodeCount() + " nodes to " + path.getTarget().toShortString() + (path.canReach() ? "" : " cannot reach"))
            + " folk by " + folk + " under " + a.level().getBlockState(at.below()).getBlock().getName().getString()
            + " feet " + a.level().getBlockState(at).getBlock().getName().getString() + " route " + ri + "/" + route.size() + round(at) + plan(at, dest));
        while (HOPS.size() > 60) HOPS.pollFirst();
    }

    /** [econ32c] The time of the town's shifts in the works: at the face, walking to it, in the cage (and waiting for it), climbing out. */
    public static volatile long T_FACE, T_WALK, T_CAGE, T_OUT;
    public static volatile int RIDES, LIFT_GAVE_UP;

    public static String timeLine() {
        long all = Math.max(1, T_FACE + T_WALK + T_CAGE + T_OUT);
        return "Time in the works: at the face " + (100 * T_FACE / all) + "%, walking " + (100 * T_WALK / all) + "%, in the cage "
            + (100 * T_CAGE / all) + "%, on the way out " + (100 * T_OUT / all) + "% (" + RIDES + " rides, " + LIFT_GAVE_UP + " took the stair, "
            + BREATHERS + " breathers at a landing)";
    }

    public static void resetCountsForTests() {
        T_FACE = 0; T_WALK = 0; T_CAGE = 0; T_OUT = 0; RIDES = 0; LIFT_GAVE_UP = 0; BREATHERS = 0;
        SHIFTS = 0;
        SHIFT_BLOCKS = 0;
        SHIFT_TICKS_ALL = 0;
        HOPS.clear();
        ENDS.clear();
        TELEPORTS = 0;
        FALLS = 0;
        LEADS = 0;
        LEAD_STROLLS = 0;
        LEAD_REPLANS = 0;
        LEAD_DIGS = 0;
        LEAD_RISES = 0;
        BROKEN = 0;
        SEALED = 0;
        LEFT = 0;
    }
}
