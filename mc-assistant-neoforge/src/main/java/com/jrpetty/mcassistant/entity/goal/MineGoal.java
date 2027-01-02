package com.jrpetty.mcassistant.entity.goal;

import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Job;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.EnumSet;

/**
 * Real mining: digs a 1-wide staircase down to a target Y level, then a
 * 2-high gallery, grabbing every ore vein it exposes on the way. It places
 * torches as it goes, bridges over small cavities with carried blocks, and
 * refuses to dig into lava or water (it stops and says so instead of dying).
 * "dig a mine", "mine down to level 12".
 */
public class MineGoal extends Goal {

    private static final int TUNNEL_LENGTH = 24;
    /** [mines] A run's bound on ore blocks chased off its plan (a safety bound, not a choice: every ore it sees is
     *  taken; it was sixteen, and a run left a big coal seam half dug in the wall). */
    private static final int MAX_VEIN_BLOCKS = 160;

    private enum Phase { DESCEND, TUNNEL, RETURN, SHAFT, CLIMB, ASCEND }

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    /** [mines] The last few ores left for later, and why (tests and the debug line read them). */
    private static final java.util.concurrent.ConcurrentLinkedDeque<String> LEFT = new java.util.concurrent.ConcurrentLinkedDeque<>();

    /** Tests: the last few ores any miner left for later, and why. */
    public static java.util.List<String> leftForTests() {
        return new java.util.ArrayList<>(LEFT);
    }
    private final AssistantEntity assistant;
    @Nullable private Job job;
    private Phase phase = Phase.DESCEND;
    private Direction dir = Direction.NORTH;
    private BlockPos cursor = BlockPos.ZERO;          // the cell we stand in
    private final ArrayDeque<BlockPos> digQueue = new ArrayDeque<>();
    private final ArrayDeque<BlockPos> veinQueue = new ArrayDeque<>();
    @Nullable private BlockPos currentDig;
    private boolean saidCapped;   // one liquid announcement per run, not per block
    // Every step of the staircase, in order, so a full pack walks back UP the
    // stairs it dug instead of pathfinding blind through whatever caves the
    // dig happened to breach.
    private final java.util.ArrayList<BlockPos> stairPath = new java.util.ArrayList<>();
    private int returnIndex = -1;
    // Quarry mode: the Y of the gallery being cut right now. Each finished
    // level drops four and turns a quarter, so the shaft comes out as terraced
    // floors down to the depth the player set rather than one lonely tunnel.
    private int levelFloor;
    private int levelsCut;
    private static final int MAX_LEVELS = 32;   // a bounded quarry, whatever the maths says
    @Nullable private String returnReason;      // what to say once it surfaces

    // --- the ladder shaft ---------------------------------------------------
    // A quarry with ladders in stock sinks ONE vertical shaft and cuts its
    // galleries off it like spokes, instead of switchbacking a staircase down.
    // The way home stops being a thousand-block walk back through every level
    // and becomes a straight climb. Without ladders the quarry falls back to
    // the staircase, so this is an upgrade that can never be a dependency.
    @Nullable private BlockPos shaftCol;        // the column, X/Z only
    private int shaftTopY;                      // where the shaft breaks surface
    @Nullable private BlockPos pendingLadder;   // cell to ladder the moment it opens
    private int climbStall;                     // ticks on the ladder without rising
    private int lastClimbY;
    private boolean shaftLined;                 // at least one rung is in
    @Nullable private BlockPos moveTarget;
    private int workTicks;
    private int workNeeded;
    private int moveStuck;
    private int tunnelSteps;
    /** Steps of the gallery that cut fresh rock (a village miner's run is measured in these), and
     *  whether the step under way has cut any. */
    private int freshSteps;
    private boolean dugThisStep;
    /** Whether a village miner's gallery has picked its way yet this run (openGallery). */
    private boolean galleryOpened;
    /** The block under each step of this run's stairs. A village miner's gallery never cuts
     *  one: a gallery opened back under the staircase, or turned along a patch's edge beneath
     *  it, took the steps out from under the way home. */
    private final java.util.HashSet<Long> stairFloors = new java.util.HashSet<>();
    // --- the way up -----------------------------------------------------------
    // Stairs it cannot climb (a step taken from under them, a fall of gravel across them, a block
    // laid in them) are mended as it goes up (mend). With no stairs of its own to climb, or none it
    // can get up, it cuts new ones to the open sky (ASCEND), as a player would. A folk lost
    // underground away from any run of its own is sent down here with a job "out" (MineStairs).
    /** The run is a way out (MineStairs.OUT), not a mine. */
    private boolean outJob;
    /** Getting out: it may cut the ground it must to get up, wherever that is (allowed). */
    private boolean escaping;
    /** The staircase this run keeps in MineStairs, and how many steps of it are down so far. */
    private long stairsKey;
    private int stepIndex;
    /** [mines] The plot's stairs as earlier runs left them, head first: walked down again step for step, not cut
     *  afresh beside them. Empty once this run's stairs part from them (deeper than they went, or a step gone). */
    private java.util.List<BlockPos> knownStairs = java.util.List.of();
    /** [mines] Walking onto the head of the plot's stairs before the run goes down them. */
    private boolean ontoHead;
    /** [mines] How near the head of the plot's stairs a run must start to take them, not begin stairs of its own. */
    private static final int HEAD_SNAP = 4;
    /** The steps of the stairs it is cutting up, bottom first; the way it went last; how many. */
    private final java.util.ArrayList<BlockPos> ascent = new java.util.ArrayList<>();
    @Nullable private Direction upWay;
    private int ascentSteps;
    private int ascentFails;
    /** Steps of the way up it could not get onto and went past. */
    private int returnSkips;
    private static final int MOST_ASCENT = 320;
    /** [mines] How far off a known way up may be for a folk lost below to make for it rather than cut its own. */
    private static final int KNOWN_WAY_UP = 40;
    /** [mines] How many of the nearest known ways it checks for a walk onto them. */
    private static final int KNOWN_WAYS_TRIED = 4;
    /** [mines] Ticks more than a step's allowed for the walk across a cave onto known stairs. */
    private static final int WALK_ONTO_GRACE = 600;
    // --- [mines] the sweep: every ore that shows, as a player would see it ------------------
    /** Its look round for ore that shows (OreSight), a slice a tick while it works; and whether to look afresh. */
    private final com.jrpetty.mcassistant.entity.OreSight.Look look = new com.jrpetty.mcassistant.entity.OreSight.Look();
    private boolean lookAgain;
    /** Ore out of its reach it is going after: where it stands to get at it (and builds up from), where it goes back
     *  to after, and how long it has been at it. */
    @Nullable private BlockPos reachFor;
    @Nullable private BlockPos reachFrom;
    @Nullable private BlockPos reachBack;
    private int reachTicks;
    /** Ore this run tried for and could not get at: not gone after again this run (it is noted for later). */
    private final java.util.HashSet<Long> givenUp = new java.util.HashSet<>();
    /** A reach that takes longer than this is given up (the ore noted for another day); and the walk back after it. */
    private static final int REACH_TICKS = 600, REACH_BACK_TICKS = 300;
    /** Where it may stand to get at an ore: within this many blocks of it across, and how many places it path-checks. */
    private static final int REACH_ACROSS = 1, REACH_TRIES = 3;
    /** A place this few blocks off across the floor is simply walked to (the walk has its own time limit). */
    private static final int NEAR_STEPS = 5;
    private int sinceTorch;
    private int veinMined;
    private int oresMined;
    private int blocksMined;
    private int myGen;

    public MineGoal(AssistantEntity assistant) {
        this.assistant = assistant;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    private static boolean isOre(BlockState state) {
        return com.jrpetty.mcassistant.entity.OreSight.isOre(state);   // [mines] modded ores too
    }

    @Override
    public boolean canUse() {
        Job j = assistant.peekJob();
        return j != null && j.type() == Job.Type.MINE && assistant.getTarget() == null
            && !WorksGoal.ours(assistant, j);   // [mine8] a shift in the town's works, or a way up out of them
    }

    @Override
    public boolean canContinueToUse() {
        return job != null && assistant.getTarget() == null
            && assistant.taskGen() == myGen && assistant.peekJob() == job;
    }

    @Override
    public void start() {
        this.job = assistant.peekJob();
        this.myGen = assistant.taskGen();
        assistant.mineRuns++;
        this.dir = Direction.fromYRot(assistant.getYRot());
        if (assistant.peekJob() != null && assistant.peekJob().arg() != null) {
            Direction chosen = Direction.byName(assistant.peekJob().arg());
            if (chosen != null && chosen.getAxis().isHorizontal()) this.dir = chosen;
        }
        this.cursor = assistant.feetPos();
        this.digQueue.clear();
        this.veinQueue.clear();
        this.currentDig = null;
        this.moveTarget = null;
        this.tunnelSteps = 0;
        this.freshSteps = 0;
        this.sinceTorch = 0;
        this.veinMined = 0;
        this.saidCapped = false;
        this.stairPath.clear();
        this.stairPath.add(this.cursor.immutable());   // the shaft head itself
        this.stairFloors.clear();
        this.stairFloors.add(this.cursor.below().asLong());
        this.galleryOpened = false;
        this.returnIndex = -1;
        this.oresMined = 0;
        this.blocksMined = 0;
        this.outJob = job != null && com.jrpetty.mcassistant.entity.MineStairs.OUT.equals(job.arg());
        this.escaping = false;
        this.ascent.clear();
        this.upWay = null;
        this.returnSkips = 0;
        this.stepIndex = 0;
        this.look.stop();
        this.lookAgain = true;
        this.reachFor = null;
        this.reachFrom = null;
        this.reachBack = null;
        this.givenUp.clear();
        com.jrpetty.mcassistant.entity.WorkZone plot = assistant.workZone();
        this.stairsKey = com.jrpetty.mcassistant.entity.MineStairs.plotKey(plot != null ? plot.center() : cursor);
        this.townGround = townGroundNow();
        // [mine7] The stairs are the town's own (TownDigs fills in only its own); and no village mine is opened in the town's ground.
        if (assistant instanceof com.jrpetty.mcassistant.entity.VillageFolkEntity vf && assistant.level() instanceof net.minecraft.server.level.ServerLevel own) {
            if (!outJob) com.jrpetty.mcassistant.entity.MineStairs.own(own, stairsKey, vf.ownerId());
            if (!outJob && !com.jrpetty.mcassistant.entity.TownDigs.mayRunFrom(assistant, cursor)) {
                finish("Not here — this is the town's ground. The mine's out past the houses.");
                return;
            }
        }
        com.jrpetty.mcassistant.entity.WorkTools.newRun(assistant);   // [workitems] its props counted from the foot of its stairs again
        if (outJob) {
            this.phase = Phase.RETURN;
            this.levelFloor = cursor.getY();
            this.shaftCol = null;
            this.shaftLined = false;
            startOut();
            return;
        }
        int target = job != null ? job.amount() : cursor.getY();
        // A quarry works DOWN in four-block terraces from just under the
        // surface; a single gallery drops straight to the target and cuts once.
        this.levelFloor = assistant.quarry()
            ? Math.max(target, cursor.getY() - 4) : target;
        // A village's plot on low ground is floored where the bedrock guard puts it
        // (VillageFolkEntity.depthFor: never under eight above the bottom of the world), and
        // on a flat world, or a hill standing on one, that floor is level with the plot or
        // ABOVE it: "mine west to Y-56", said standing at Y-56, or at Y-58. So the run never
        // went down at all. It cut one gallery along the top of the rock from wherever it
        // stood, the same way every time (the plot keeps its facing), and every run after the
        // first walked that same gallery out to the edge and came home with "0 blocks dug, 0
        // ore collected (that's the edge of my patch)": every mine in a village of twelve, for
        // two days, one gallery of fifteen blocks a plot. The rock the plot was staked for is UNDER
        // it (VillageFolkEntity.diggable reads the six blocks below the ground), so the miner
        // goes down to the bottom of that rock, as far as its patch lets it dig, and opens its
        // galleries there.
        if (followsTheRock() && cursor.getY() <= levelFloor) {
            this.levelFloor = Math.min(levelFloor, rockBottom());
        }
        this.levelsCut = 0;
        this.returnReason = null;
        com.jrpetty.mcassistant.entity.WorkZone zone = assistant.workZone();
        if (assistant.quarry() && zone != null) {
            // The middle of the patch, so the galleries come off it as spokes
            // and every level's walk to the ladder is a short one. Derived
            // rather than remembered: the same patch always resolves to the
            // same column, so run two finds run one's shaft and carries on
            // down it instead of sinking a second.
            BlockPos c = zone.center();
            this.shaftCol = new BlockPos(c.getX(), this.cursor.getY(), c.getZ());
            this.shaftTopY = Math.max(this.cursor.getY(), zone.max().getY());
        } else {
            this.shaftCol = this.cursor;
            this.shaftTopY = this.cursor.getY();
        }
        this.shaftLined = false;
        this.pendingLadder = null;
        this.climbStall = 0;
        this.lastClimbY = this.cursor.getY();
        // Does a shaft from an earlier run already stand here, and how deep
        // does it go? One scan of the column answers both — checking a single
        // cell would have missed a shaft whose top rung is not exactly level
        // with wherever the bot happens to be standing today.
        if (assistant.quarry() && this.shaftCol != null) {
            int foot = this.shaftTopY;
            boolean found = false;
            int floorLimit = Math.max(target, assistant.level().getMinBuildHeight() + 1);
            for (int y = this.shaftTopY; y >= floorLimit; y--) {
                if (assistant.level().getBlockState(
                        new BlockPos(this.shaftCol.getX(), y, this.shaftCol.getZ()))
                        .is(Blocks.LADDER)) {
                    if (!found) { found = true; this.shaftTopY = Math.max(this.shaftTopY, y); }
                    foot = y;
                }
            }
            if (found) {
                // Ride it to its foot. Without this, run two starts at the
                // surface, sets its first floor four blocks down — ground run
                // one already opened — and re-walks every finished level
                // before reaching rock worth cutting.
                this.shaftLined = true;
                this.levelFloor = Math.max(target, foot - 4);
            }
        }
        this.phase = cursor.getY() <= levelFloor ? Phase.TUNNEL
            : (assistant.quarry() && (hasLadders() || shaftLined) ? Phase.SHAFT : Phase.DESCEND);
        // [mines] The plot's own stairs, when earlier runs cut some and their head is close: down those again.
        this.knownStairs = java.util.List.of();
        this.ontoHead = false;
        if (phase == Phase.DESCEND && assistant.level() instanceof net.minecraft.server.level.ServerLevel known) takeTheKnownStairs(known);
        // The head of the stairs is their first step: kept, so nobody takes the ground from under it.
        if (phase == Phase.DESCEND && assistant.level() instanceof net.minecraft.server.level.ServerLevel sl) {
            com.jrpetty.mcassistant.entity.MineStairs.step(sl, stairsKey, 0, stairPath.get(0));
        }

        // No pickaxe, no mine — player rules.
        assistant.equipBestTool(Blocks.STONE.defaultBlockState());
        if (!assistant.getMainHandItem().isCorrectToolForDrops(Blocks.STONE.defaultBlockState())) {
            // The chests on the patch before the player. A spare pickaxe left in
            // the mine chest is the player having already answered this.
            assistant.topUpKit();
            assistant.equipBestTool(Blocks.STONE.defaultBlockState());
        }
        if (!assistant.getMainHandItem().isCorrectToolForDrops(Blocks.STONE.defaultBlockState())) {
            if (buried()) { beginAscend("Out — and I need a pickaxe before I dig any more."); return; }
            finish("I need a pickaxe before I can dig a mine — \"craft a wooden pickaxe\".");
            return;
        }
        if (assistant.isPackFull()) {
            if (buried()) { beginAscend("Out — pack's full, let me deposit first."); return; }
            finish("Pack's full — let me deposit first.");
            return;
        }
        assistant.sayRoutine("Digging a mine down to Y" + (job != null ? job.amount() : 12)
            + " — I'll torch it and grab every vein I pass.");
    }

    @Override
    public void stop() {
        if (job != null) {
            assistant.sayRoutine("Paused mining (" + oresMined + " ore so far).");
        }
        this.job = null;
        this.currentDig = null;
        this.moveTarget = null;
        this.look.stop();          // [mines] any steps it built up are taken down as it passes (Footholds.passBy)
        this.reachFor = null;
        assistant.getNavigation().stop();
    }

    private void finish(String message) {
        escaping = false;
        assistant.say(message);
        // (A way out is not a mine run: it says nothing of the mine.)
        if (!outJob) {
            assistant.noteJobOutcome(oresMined > 0 || blocksMined > 8);
            // A run that cut almost nothing found its gallery already dug: run after run
            // like that and the patch is spent, whatever else the miner did in between.
            assistant.barrenMineRuns = oresMined == 0 && blocksMined < 4 ? assistant.barrenMineRuns + 1 : 0;
        }
        assistant.pollJob();
        // Turn the raw metal we dug up into ingots automatically — for a hired
        // hand with a furnace of its own. A settler has none: the ore goes to the
        // village's smelter with the rest of its haul, and a "smelt" job with no
        // furnace only failed and backed the miner off for forty seconds after
        // every run that turned up iron.
        if (!assistant.isSettler()) autoSmeltOres();
        this.job = null;
        this.currentDig = null;
        this.moveTarget = null;
        assistant.getNavigation().stop();
    }

    /** After a mining run, queue a smelt for any raw iron/gold/copper collected,
     *  so "dig a mine" yields usable ingots without a separate "smelt" order. */
    private void autoSmeltOres() {
        queueSmelt("iron", s -> s.is(Items.RAW_IRON));
        queueSmelt("gold", s -> s.is(Items.RAW_GOLD));
        queueSmelt("copper", s -> s.is(Items.RAW_COPPER));
    }

    private void queueSmelt(String canonical, java.util.function.Predicate<ItemStack> raw) {
        int n = assistant.countMatching(raw);
        if (n > 0) assistant.enqueue(Job.smelt(canonical, n));
    }

    @Override
    public void tick() {
        if (job == null) return;
        if (com.jrpetty.mcassistant.entity.Ropes.riding(assistant)) return;   // [workitems] on its rope, down a shaft or up it

        // Full pack: walk back up our own staircase first — the known, lit,
        // dug route — and only then stash. Finishing on the spot handed the
        // pathfinder a bot at Y-50 and let it wander whatever caves the dig
        // had breached on the way.
        // [workitems] With an ore sack, a full pack's ore goes into the sack and the digging goes on (WorkTools.stowOre).
        if (assistant.isPackFull() && phase != Phase.RETURN && phase != Phase.CLIMB && phase != Phase.ASCEND
                && !com.jrpetty.mcassistant.entity.WorkTools.stowOre(assistant)) {
            if (shaftLined && cursor.getY() < shaftTopY - 4) {
                returnReason = "Pack's full — got " + oresMined + " ore. Stashing now.";
                assistant.sayRoutine("Pack's full — up the ladder.");
                beginClimb();
                return;
            }
            if (stairPath.size() > 1) {
                phase = Phase.RETURN;
                returnIndex = stairPath.size() - 1;
                digQueue.clear();
                veinQueue.clear();
                currentDig = null;
                moveTarget = null;
                assistant.sayRoutine("Pack's full — heading back up my own stairs.");
            } else {
                finish("Pack's full — got " + oresMined + " ore blocks. Stashing now.");
                assistant.enqueueFront(Job.deposit());
                return;
            }
        }

        lookRound();
        if (currentDig != null) {
            digTick();
            return;
        }
        if (!digQueue.isEmpty()) {
            beginDig(digQueue.pollFirst(), true);
            return;
        }
        if (reachFor != null) { reachTick(); return; }   // [mines] up to an ore out of reach, and down again
        // Veins BEFORE the tunnel advances: every ore that shows gets dug before the gallery grows, so a run never
        // walks past visible ore. [mines] One out of reach is gone after (walked to, built up to); one it cannot get
        // at is noted for another day. Stale entries drain in one pass.
        while (!veinQueue.isEmpty()) {
            BlockPos vein = veinQueue.pollFirst();
            if (!isOre(assistant.level().getBlockState(vein))) continue;
            if (inReach(vein)) {
                beginDig(vein, false);
                if (currentDig != null) return;
                continue;
            }
            if (startReach(vein)) return;
            noteForLater(vein, "nowhere to get at it from");
        }
        if (chasing() && !look.idle()) return;            // [mines] it looks round a new spot before it moves on
        if (moveTarget != null) {
            moveTick();
            return;
        }

        // Plan the next step.
        if (phase == Phase.SHAFT) { shaftTick(); return; }
        if (phase == Phase.CLIMB) { climbTick(); return; }
        if (phase == Phase.ASCEND) { ascendTick(); return; }
        if (phase == Phase.RETURN) {
            if (returnIndex < 0) {
                // At the head of the stairs, and rock still over its head (they began underground, or
                // the top of them was let go): the rest of the way it cuts for itself.
                if (buried()) { beginAscend(returnReason); return; }
                finish(returnReason != null ? returnReason
                    : "Back at the shaft head — got " + oresMined + " ore. Stashing now.");
                if (assistant.stashable() > 0) assistant.enqueueFront(Job.deposit());
                return;
            }
            BlockPos next = stairPath.get(returnIndex--);
            mend(next);
            moveTarget = next;
            moveStuck = 0;
            return;
        }
        if (phase == Phase.DESCEND) {
            if (cursor.getY() <= levelFloor) {
                phase = Phase.TUNNEL;
                tunnelSteps = 0; freshSteps = 0;
                // Down the same stairs as last time: a village miner's gallery then turns, run
                // by run, into fresh rock. Which way is chosen as it opens (openGallery), by the
                // rock left each way, so a run that starts with no stairs to walk (a plot with
                // nothing under it) chooses the same way: the turn used to be made only here,
                // and t10's miners, who never had a staircase, never turned at all.
                assistant.sayRoutine("At Y" + cursor.getY() + " — opening the gallery.");
                return;
            }
            // The descent must stay on the patch. This used to try only TWO
            // of the four directions before declaring itself boxed in, which
            // in a quarry meant a corner could refuse a descent that was
            // available one more turn round.
            BlockPos known = alongKnownStairs();   // [mines] the plot's own stairs first
            if (known != null) {
                dir = Direction.getNearest(known.getX() - cursor.getX(), 0, known.getZ() - cursor.getZ());
                planStep(known);
                return;
            }
            Direction step = descentDir(dir);
            if (step == null) {
                phase = Phase.TUNNEL;   // genuinely boxed in: cut here instead
                tunnelSteps = 0; freshSteps = 0;
                return;
            }
            dir = step;
            planStep(cursor.relative(dir).below());
        } else {
            // A village miner's gallery picks its way as it opens: at the foot of the stairs,
            // or wherever a run with no stairs to walk began. Nothing at all to cut or walk
            // from here, and the run is over before it has started.
            if (followsTheRock() && !galleryOpened) {
                galleryOpened = true;
                Direction way = openGallery();
                if (way == null) {
                    String none = "Mine's done — " + blocksMined + " blocks dug, " + oresMined
                        + " ore collected (nothing left to cut down here).";
                    leave(none);
                    return;
                }
                dir = way;
            }
            // Stop at the edge of the assigned patch as well as at length — a
            // stationed miner's gallery must not tunnel out from under a
            // neighbour's farm.
            // Deep under the patch there is no neighbour's field to undermine: a village's gallery runs
            // its full length down there (it stopped at the plot's edge after a few blocks, and most
            // runs came home with a staircase's worth of stone and no ore). The rock decides where a
            // village's gallery goes now, edge or no edge: see wayOn, below.
            boolean deep = assistant.isSettler() && !stairPath.isEmpty() && cursor.getY() < stairPath.get(0).getY() - 12;
            boolean leavingZone = !deep && !assistant.inZoneColumn(cursor.relative(dir));
            // A quarry's gallery ends at the stairs as at the edge: it never cuts the ground from under a step.
            if (!followsTheRock() && underStairs(cursor.relative(dir))) leavingZone = true;
            // A village miner goes back down the same stairs run after run: a gallery that counted
            // every step came home, from the fourth run on, having walked twenty-four blocks of its
            // own old tunnel and cut nothing. It counts the steps that cut fresh rock (the old
            // tunnel walked through, up to four lengths of it, to the face).
            boolean longEnough = assistant.isSettler()
                ? freshSteps >= TUNNEL_LENGTH || tunnelSteps >= 4 * TUNNEL_LENGTH
                : tunnelSteps >= TUNNEL_LENGTH;
            // A village miner's gallery follows the rock (wayOn): straight on while there is
            // rock ahead, then along whichever side still has some, then on through its own
            // old workings to rock beside them, and the run is done only when none of that is
            // left. It used to stop dead at the patch's edge, eight blocks from the middle, so
            // a plot gave one short gallery a run; and deep under the patch ("deep", above) it
            // walked on past the edge into rock it may not break (mayDig) and stood there stuck.
            // It is the rock that ends a village gallery now: the edge is where the rock stops.
            boolean rockOut = false;
            if (followsTheRock() && !longEnough) {
                Direction way = wayOn();
                if (way != null && way != dir) { dir = way; return; }   // turned: the step is planned next tick
                rockOut = way == null;
                leavingZone = false;
            }
            if (longEnough || leavingZone || rockOut) {
                // Quarry: this floor is cut — drop four, aim back into the
                // patch, and open the next one, down to the depth that was set.
                //
                // Three guards, each of which was a live spin in b87. The
                // gallery must have actually CUT something: an empty gallery
                // that ends instantly at the patch edge would otherwise drop a
                // level every two ticks and rip through the whole quarry in a
                // second, digging nothing and reporting it done. There must be
                // somewhere in-zone to descend to, checked BEFORE committing
                // rather than discovered next tick. And the level count is
                // bounded, so no arithmetic slip can run away.
                int target = job.amount();
                if (assistant.quarry() && levelFloor > target
                    && tunnelSteps > 0 && levelsCut < MAX_LEVELS) {
                    // The shaft is the fast way down AND the fast way home;
                    // the staircase is what happens when the ladders run out.
                    boolean viaShaft = shaftCol != null && hasLadders();
                    Direction inward = towardZoneCentre();
                    if (viaShaft || descentDir(inward) != null) {
                        levelFloor = Math.max(target, levelFloor - 4);
                        levelsCut++;
                        tunnelSteps = 0; freshSteps = 0;
                        if (viaShaft) {
                            phase = Phase.SHAFT;
                            dir = dir.getClockWise();   // spokes, not one long trench
                        } else {
                            phase = Phase.DESCEND;
                            dir = inward;
                        }
                        assistant.sayRoutine("Level " + levelsCut + " cut — dropping to Y"
                            + levelFloor + " for the next.");
                        return;
                    }
                }
                String done = (assistant.quarry() && levelsCut > 0
                        ? "Quarry's down to Y" + levelFloor + " — " + (levelsCut + 1)
                          + " levels, "
                        : "Mine's done — ")
                    + blocksMined + " blocks dug, " + oresMined + " ore collected"
                    + (leavingZone || rockOut && !assistant.inZoneColumn(cursor.relative(dir))
                        ? " (that's the edge of my patch)."
                        : rockOut ? " (no more rock this way)." : ".");
                // Deep in a terraced quarry, "finish here" leaves the bot at
                // the bottom of a hole with four-block walls and asks the
                // pathfinder to get it to a chest at the surface. It walks
                // back up its own workings instead — the same trail the
                // full-pack return uses.
                leave(done);
                return;
            }
            planStep(cursor.relative(dir));
        }
    }

    private boolean hasLadders() {
        // Sinking a NEW shaft is level 40 work; riding one that already
        // stands is just climbing, and stays open to everyone.
        return assistant.can(AssistantEntity.Ability.MINE_SHAFT)
            && assistant.countMatching(st -> st.is(Items.LADDER)) > 0;
    }

    /** Sink the shaft one block at a time, lining each cell with a ladder the
     *  moment it opens — so the column is never an unlit hole to fall down,
     *  and the way back up exists before it is needed. */
    private void shaftTick() {
        BlockPos col = shaftCol;
        if (col == null) { phase = Phase.DESCEND; return; }

        // A bot standing in its own shaft slides gently down the rungs —
        // vanilla clamps a climbable descent rather than stopping it. That is
        // the direction we want anyway, but the cursor has to follow the body
        // or every check below reasons about a Y the bot left ten blocks ago.
        BlockPos body = assistant.feetPos();
        if (body.getX() == col.getX() && body.getZ() == col.getZ()) {
            cursor = body;
        }

        // Stand in the column first. It is the head of the gallery we just
        // cut, so this is a walk over open, already-dug ground.
        if (cursor.getX() != col.getX() || cursor.getZ() != col.getZ()) {
            moveTarget = new BlockPos(col.getX(), cursor.getY(), col.getZ());
            moveStuck = 0;
            return;
        }
        if (cursor.getY() <= levelFloor) {
            phase = Phase.TUNNEL;
            tunnelSteps = 0; freshSteps = 0;
            assistant.sayRoutine("At Y" + cursor.getY() + " — opening the gallery.");
            return;
        }
        if (!hasLadders()) {                 // ran dry mid-shaft: staircase from here
            phase = Phase.DESCEND;
            assistant.sayRoutine("Out of ladders — cutting steps the rest of the way.");
            return;
        }
        BlockPos below = cursor.below();
        if (!mayDig(below)) {                // the depth the player set
            phase = Phase.TUNNEL;
            tunnelSteps = 0; freshSteps = 0;
            return;
        }
        if (touchesFluid(below) && !capFluid(below)) {
            leave("Liquid in the shaft and nothing to wall it off with — stopping ("
                + oresMined + " ore so far).");
            return;
        }
        // Never open the floor onto a void: one step down is a step, an
        // unlit cavity under it is a fall.
        BlockPos under = below.below();
        if (assistant.level().getBlockState(under).canBeReplaced() && !placeFiller(under)) {
            phase = Phase.TUNNEL;
            tunnelSteps = 0; freshSteps = 0;
            assistant.sayRoutine("The shaft opened into a cavity — cutting here instead.");
            return;
        }
        digQueue.addLast(below);
        pendingLadder = below;
        moveTarget = below;
        moveStuck = 0;
    }

    /** Hang a ladder in a freshly opened shaft cell, on whichever wall will
     *  hold it. Checked BEFORE the item is spent, so a bad cell never eats one. */
    private void placeLadder(BlockPos pos) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos wall = pos.relative(d);
            if (!assistant.level().getBlockState(wall)
                    .isFaceSturdy(assistant.level(), wall, d.getOpposite())) continue;
            if (assistant.removeMatching(st -> st.is(Items.LADDER), 1) != 1) return;
            assistant.level().setBlockAndUpdate(pos,
                Blocks.LADDER.defaultBlockState().setValue(
                    net.minecraft.world.level.block.LadderBlock.FACING, d.getOpposite()));
            assistant.placeSound(pos);
            shaftLined = true;
            return;
        }
    }

    private void beginClimb() {
        digQueue.clear();
        veinQueue.clear();
        currentDig = null;
        moveTarget = null;
        pendingLadder = null;
        climbStall = 0;
        lastClimbY = assistant.feetPos().getY();
        phase = Phase.CLIMB;
    }

    /**
     * Up the shaft, hand-driven. Deliberately NOT a pathfinding problem:
     * GroundPathNavigation reasons in steps and falls and has no vertical
     * climb node at all, so asking it to route up a ladder is asking it to
     * fail. Vanilla climbs while the jump flag is held, so that is what this
     * does — and if the bot is not rising, it gives up on the shaft and walks
     * the breadcrumb trail instead of hanging there.
     */
    private void climbTick() {
        BlockPos col = shaftCol;
        BlockPos here = assistant.feetPos();
        if (col == null) { if (!climbOut(returnReason)) finishClimb(); return; }

        if (here.getY() >= shaftTopY - 1) { finishClimb(); return; }

        // Into the column first — a short walk on the level we are already on.
        if (here.getX() != col.getX() || here.getZ() != col.getZ()) {
            if (assistant.getNavigation().isDone()) {
                assistant.getNavigation().moveTo(
                    col.getX() + 0.5, here.getY(), col.getZ() + 0.5, 1.0D);
            }
            if (++moveStuck > 120) {          // cannot reach the shaft — walk out
                moveStuck = 0;
                if (!climbOut(returnReason)) finishClimb();
            }
            return;
        }
        moveStuck = 0;
        if (assistant.onClimbable()) {
            assistant.getNavigation().stop();
            assistant.setJumping(true);
            assistant.getLookControl().setLookAt(
                col.getX() + 0.5, here.getY() + 3.0, col.getZ() + 0.5);
        }
        // Rising? If not — a broken rung, a blocked cell — stop hanging about
        // and take the long way rather than stall forever.
        if (here.getY() > lastClimbY) {
            lastClimbY = here.getY();
            climbStall = 0;
        } else if (++climbStall > 100) {
            assistant.setJumping(false);
            climbStall = 0;
            if (!climbOut(returnReason)) finishClimb();
        }
    }

    private void finishClimb() {
        assistant.setJumping(false);
        if (buried()) { beginAscend(returnReason); return; }
        finish(returnReason != null ? returnReason
            : "Back at the surface — " + oresMined + " ore.");
        if (assistant.stashable() > 0) assistant.enqueueFront(Job.deposit());
    }

    /** A direction the descent can actually take from here, starting with the
     *  preferred one and turning all the way round. Null means boxed in. */
    @Nullable
    private Direction descentDir(Direction preferred) {
        Direction d = preferred;
        for (int i = 0; i < 4; i++) {
            if (assistant.inZoneColumn(cursor.relative(d))) return d;
            d = d.getClockWise();
        }
        return null;
    }

    /** Back toward the middle of the patch — where a descent has the most room.
     *  A gallery ends at the far edge by definition, which is the worst place
     *  from which to start cutting downward. */
    private Direction towardZoneCentre() {
        com.jrpetty.mcassistant.entity.WorkZone zone = assistant.workZone();
        if (zone == null) return dir.getClockWise();
        BlockPos c = zone.center();
        int dx = c.getX() - cursor.getX();
        int dz = c.getZ() - cursor.getZ();
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dx >= 0 ? Direction.EAST : Direction.WEST;
        }
        return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
    }

    // --- a village miner's galleries follow the rock --------------------------
    // A hired hand cuts the straight gallery it was told to. A village's miner goes
    // back to the same plot run after run with nobody to tell it where, so it has
    // to see for itself where the rock still is: down to the bottom of it, then
    // along it, and off its own old workings into whatever is left beside them.

    private boolean followsTheRock() {
        return assistant.isSettler() && !assistant.quarry();
    }

    private static boolean isRock(BlockState state) {
        return state.is(BlockTags.BASE_STONE_OVERWORLD) || isOre(state);
    }

    /** The bottom of the rock straight under the miner, no deeper than it may dig:
     *  its own feet when what is under them is not rock at all (grass, dirt, air). */
    private int rockBottom() {
        int floor = Math.max(digFloor(), assistant.level().getMinBuildHeight() + 1);
        BlockPos.MutableBlockPos p = cursor.mutable();
        int y = cursor.getY();
        while (y - 1 >= floor && isRock(assistant.level().getBlockState(p.setY(y - 1)))) y--;
        return y;
    }

    /**
     * Which way a village miner's gallery opens: of straight on and the two turns, the
     * way with the most rock still to cut, the run-by-run turn deciding between equals.
     * With no rock left on any of them, one that is already open, so the run walks its
     * old workings and turns off them into the rock beside (wayOn). Never back the way
     * it came: at the foot of the stairs that is UNDER the staircase. Null when there
     * is nowhere at all to go.
     */
    @Nullable
    private Direction openGallery() {
        Direction[] ways = { dir, dir.getClockWise(), dir.getCounterClockWise() };
        int first = Math.floorMod(assistant.mineRuns, 3);
        Direction[] order = { ways[first], ways[(first + 1) % 3], ways[(first + 2) % 3] };
        Direction rock = mostRock(order);
        if (rock != null) return rock;
        for (Direction d : order) {
            if (openAhead(d)) return d;
        }
        return null;
    }

    /** The way the gallery goes on from here: straight on while there is rock ahead;
     *  else toward whichever side has the more rock; else on through what is already
     *  open, looking for rock to either side. Null when the run is done. */
    @Nullable
    private Direction wayOn() {
        if (uncutRock(dir, 1) > 0) return dir;
        Direction side = mostRock(dir.getClockWise(), dir.getCounterClockWise());
        if (side != null) return side;
        return openAhead(dir) ? dir : null;
    }

    /** Of these ways, earliest first among equals, the one with the most rock left to
     *  cut; null when none of them has any. */
    @Nullable
    private Direction mostRock(Direction... ways) {
        Direction best = null;
        int most = 0;
        for (Direction d : ways) {
            int rock = uncutRock(d, 2 * TUNNEL_LENGTH);
            if (rock > most) { most = rock; best = d; }
        }
        return best;
    }

    /** How much rock a gallery cut this way from here would meet before the patch's
     *  edge, the stairs, or anything solid it may not break (a chest, a bed, a door),
     *  counted no further than `enough`. Only rock the miner may break counts: the
     *  open cells of an old gallery, the far side of a hill, are not worth walking to. */
    private int uncutRock(Direction way, int enough) {
        int rock = 0;
        line:
        for (int i = 1; i <= 4 * TUNNEL_LENGTH && rock < enough; i++) {
            BlockPos c = cursor.relative(way, i);
            if (!assistant.inZoneColumn(c) || underStairs(c)) break;
            for (BlockPos cell : new BlockPos[] { c, c.above() }) {
                BlockState s = assistant.level().getBlockState(cell);
                boolean may = mayDig(cell);
                if (may && isRock(s)) rock++;
                else if (!may && !s.getCollisionShape(assistant.level(), cell).isEmpty()) break line;
            }
        }
        return rock;
    }

    /** Can the gallery walk on this way, one step, through what is already open (its
     *  own old workings, a cave, the open air off the side of a hill) without cutting
     *  anything? */
    private boolean openAhead(Direction way) {
        BlockPos c = cursor.relative(way);
        if (!assistant.inZoneColumn(c) || underStairs(c)) return false;
        for (BlockPos cell : new BlockPos[] { c, c.above() }) {
            BlockState s = assistant.level().getBlockState(cell);
            if (!s.getCollisionShape(assistant.level(), cell).isEmpty() || !s.getFluidState().isEmpty()) return false;
        }
        return true;
    }

    /** Would a gallery standing here cut the floor of one of this run's stair steps? */
    private boolean underStairs(BlockPos feet) {
        return stairFloors.contains(feet.asLong()) || stairFloors.contains(feet.above().asLong())
            || com.jrpetty.mcassistant.entity.MineStairs.isFloor(assistant.level(), feet)
            || com.jrpetty.mcassistant.entity.MineStairs.isFloor(assistant.level(), feet.above());
    }

    /** Switch to the walk home along our own workings, carrying the message to
     *  say once we surface. False when there is no trail worth walking. */
    private boolean climbOut(@Nullable String message) {
        if (stairPath.size() < 2 || phase == Phase.RETURN) return false;
        if (cursor.getY() >= stairPath.get(0).getY() - 4) return false;  // barely below the head
        returnReason = message;
        phase = Phase.RETURN;
        returnIndex = stairPath.size() - 1;
        digQueue.clear();
        veinQueue.clear();
        currentDig = null;
        moveTarget = null;
        assistant.sayRoutine("Level's done — climbing back up.");
        return true;
    }

    /** One trail, most recent first. A sliding window rather than a hard stop:
     *  the old code stopped RECORDING at the cap, so a deep quarry's newest
     *  steps were the ones missing and the walk home began from a waypoint
     *  several levels above the bot, which is exactly the one it cannot path
     *  to. Keeping the most recent 512 keeps the trail attached to the bot. */
    private void breadcrumb(BlockPos p) {
        stairPath.add(p.immutable());
        if (stairPath.size() > 512) stairPath.remove(0);
    }

    /**
     * May this block be broken at all? The patch's footprint in X/Z, and
     * between the ground it was marked from and the depth the player set —
     * so "dig down to Y-24 in this square" means exactly that, and a cellar or
     * a floor above the plot is not something the miner is entitled to.
     */
    private boolean mayDig(BlockPos pos) {
        if (!assistant.inZoneColumn(pos)) return false;
        // Anything somebody put there is not rock. The chest at the head of
        // the shaft is the first thing the miner's next run faces, and it broke
        // it — spilling the whole stored haul on the floor. The same goes for a
        // furnace, a bench, a bed or a door of a house it burrows under.
        net.minecraft.world.level.block.state.BlockState there = assistant.level().getBlockState(pos);
        if (there.hasBlockEntity()
            || there.is(net.minecraft.world.level.block.Blocks.CRAFTING_TABLE)
            || there.is(net.minecraft.tags.BlockTags.BEDS)
            || there.is(net.minecraft.tags.BlockTags.DOORS)) {
            return false;
        }
        if (!settlerMay(pos, there)) return false;
        com.jrpetty.mcassistant.entity.WorkZone zone = assistant.workZone();
        if (zone == null) return true;               // unzoned: old behaviour
        int ceiling = zone.max().getY() + 4;         // headroom to stand and swing
        return pos.getY() >= digFloor() && pos.getY() <= ceiling;
    }

    /** The ground the miner's town stands on when the run began (TownMine.builtGround); null for the
     *  player's own helper, who digs where it is told. */
    @Nullable
    private int[][] townGround;

    @Nullable
    private int[][] townGroundNow() {
        if (!(assistant instanceof com.jrpetty.mcassistant.entity.VillageFolkEntity folk)) return null;
        if (folk.ownerId() == null || folk.villageCentre() == null) return null;
        return com.jrpetty.mcassistant.entity.TownMine.builtGround(folk.ownerId(), folk.villageCentre(), assistant.level().getGameTime());
    }

    /**
     * A settler's own rule, over whatever its plot allows: never a block under the town (a building with
     * two blocks round it, or the square: TownMine.builtGround), and of the rest only the ground the world
     * made (rock, earth, sand and gravel, the ores, a tree in the way). Plots staked before the town grew
     * out over them, and galleries that followed the rock under the nearest houses, cut out the floor of a
     * house, and once the middle of the square. A cobbled street, a plank floor or a brick wall, the town's
     * or a player's, is never the miner's to break, wherever it is.
     */
    private boolean settlerMay(BlockPos pos, BlockState there) {
        if (!(assistant instanceof com.jrpetty.mcassistant.entity.VillageFolkEntity)) return true;
        if (townGround != null && com.jrpetty.mcassistant.entity.TownMine.underTheTown(townGround, pos, 0)) return false;
        return wild(assistant.level(), pos, there);
    }

    /** Ground the world made: nothing to break (air, water, a flower), rock and earth and the ores in them,
     *  ice, a tree's trunk and leaves; never cobblestone, planks, bricks, a path or a field, which somebody laid. */
    public static boolean wild(net.minecraft.world.level.Level level, BlockPos pos, BlockState s) {
        if (s.canBeReplaced()) return true;
        if (s.hasBlockEntity() || s.is(Blocks.FARMLAND) || s.is(Blocks.DIRT_PATH)) return false;
        if (s.is(Blocks.COBBLESTONE) || s.is(Blocks.COBBLED_DEEPSLATE) || s.is(Blocks.MOSSY_COBBLESTONE)) return false;
        if (s.is(Blocks.TORCH) || s.is(Blocks.WALL_TORCH)) return true;              // its own, in its galleries
        if (com.jrpetty.mcassistant.entity.MineStairs.ground(s)) return true;
        if (s.is(net.minecraft.tags.BlockTags.LEAVES)) return true;
        if (s.is(net.minecraft.tags.BlockTags.LOGS)) return com.jrpetty.mcassistant.entity.goal.BuildGoal.isTreeLog(level, pos);
        return s.is(Blocks.OBSIDIAN) || s.is(Blocks.ICE) || s.is(Blocks.PACKED_ICE) || s.is(Blocks.BLUE_ICE)
            || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.POINTED_DRIPSTONE) || s.is(Blocks.AMETHYST_BLOCK)
            || s.is(Blocks.AMETHYST_CLUSTER) || s.is(Blocks.SCULK) || s.is(Blocks.MUD) || s.is(Blocks.MOSS_BLOCK)
            || s.is(Blocks.NETHER_QUARTZ_ORE) || s.is(Blocks.NETHER_GOLD_ORE) || s.is(Blocks.RAW_IRON_BLOCK)
            || s.is(Blocks.RAW_COPPER_BLOCK) || s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.RED_MUSHROOM_BLOCK)
            || s.is(Blocks.MUSHROOM_STEM);
    }

    /** Tests: may this miner break this block, as things stand now (the town's ground read afresh)? */
    public boolean mayDigForTests(BlockPos pos) {
        this.townGround = townGroundNow();
        return mayDig(pos);
    }

    /** The lowest Y this miner may break on its patch (mayDig); the bottom of the world
     *  without a patch. */
    private int digFloor() {
        com.jrpetty.mcassistant.entity.WorkZone zone = assistant.workZone();
        if (zone == null) return assistant.level().getMinBuildHeight();
        int floor = Math.min(zone.depth(), zone.min().getY());
        // The mine ladder: shallow ground until 10, iron country until 20,
        // then the deep — whatever the depth buttons are set to.
        if (assistant.veteranLevel() < 20 && !assistant.minesWhereSent()) {
            // The rung is a STRATUM — a novice has no business in diamond
            // country — but it can never clamp above the patch itself. A mine
            // staked underground (in a cave, in the deepslate, anywhere the
            // ground is already below the rung) would otherwise have no legal
            // block at all and the miner would stand there digging nothing,
            // silently, for ever. Whatever the rung, there is always a working
            // depth of 24 blocks beneath the ground the plot was marked from.
            int rung = assistant.veteranLevel() >= 10 ? 16 : 32;
            floor = Math.max(floor, Math.min(rung, zone.max().getY() - 24));
        }
        return floor;
    }

    /** Queue the digs for one step of shaft/gallery ending at newFeet. */
    private void planStep(BlockPos newFeet) {
        // Never dig into fluids — check every cell we'll open plus what's
        // behind them and under our new floor.
        BlockPos[] cells = phase == Phase.DESCEND
            ? new BlockPos[] { newFeet.above(2), newFeet.above(), newFeet }
            : new BlockPos[] { newFeet.above(), newFeet };
        for (BlockPos cell : cells) {
            if (touchesFluid(cell) && !capFluid(cell)) {
                leave("Hit liquid and I'm out of blocks to wall it off — stopping here ("
                    + oresMined + " ore so far).");
                return;
            }
        }
        if (touchesFluid(newFeet.below()) && !capFluid(newFeet.below())) {
            leave("Liquid underfoot and nothing to cap it with — stopping here ("
                + oresMined + " ore so far).");
            return;
        }

        // [workitems] A shaft under the next step: let its rope down it and climb down, rather than bridge it (Ropes).
        if (phase == Phase.DESCEND) {
            BlockPos shaftFloor = com.jrpetty.mcassistant.entity.Ropes.downTheShaft(assistant, cursor, newFeet);
            if (shaftFloor != null) {
                moveTarget = shaftFloor;
                moveStuck = 0;
                return;
            }
        }
        // Solid footing: bridge small cavities with carried blocks.
        BlockPos floor = newFeet.below();
        BlockState floorState = assistant.level().getBlockState(floor);
        if (!floorState.isFaceSturdy(assistant.level(), floor, Direction.UP)) {
            if (!placeFiller(floor)) {
                leave("The shaft opened into a cavity and I'm out of filler blocks ("
                    + oresMined + " ore so far).");
                return;
            }
        }

        for (BlockPos cell : cells) {
            BlockState cs = assistant.level().getBlockState(cell);
            // Not what can be walked through: its own torches were broken on every run back down
            // the gallery, and each counted as a block dug (a spent mine never looked spent).
            if (!cs.canBeReplaced() && !cs.getCollisionShape(assistant.level(), cell).isEmpty()) {
                digQueue.addLast(cell);
            }
        }
        moveTarget = newFeet;
        moveStuck = 0;
    }

    /** Wall off every fluid block touching this cell — the cell itself, the
     *  block beyond it in the digging direction, and above and below — so the
     *  gallery carries on PAST a pocket instead of abandoning the whole run at
     *  the first drip. Returns false only when the filler runs out; anything
     *  that seeps through a gap this misses is caught by the after-dig sweep. */
    private boolean capFluid(BlockPos cell) {
        BlockPos[] suspects = { cell, cell.relative(dir), cell.above(), cell.below() };
        for (BlockPos f : suspects) {
            net.minecraft.world.level.material.FluidState fs = assistant.level().getFluidState(f);
            if (!fs.isEmpty()) {
                if (!seal(f, fs.is(net.minecraft.tags.FluidTags.LAVA))) return false;
                if (!saidCapped) {
                    saidCapped = true;
                    assistant.sayRoutine("Walled off liquid in the tunnel.");
                }
            }
        }
        return assistant.level().getFluidState(cell).isEmpty()
            && assistant.level().getFluidState(cell.relative(dir)).isEmpty();
    }

    private boolean touchesFluid(BlockPos pos) {
        if (!assistant.level().getFluidState(pos).isEmpty()) return true;
        // Also peek one block beyond in the digging direction.
        return !assistant.level().getFluidState(pos.relative(dir)).isEmpty();
    }

    /**
     * [sf] Seal a fluid off with a block from the pack. Lava takes one that does not burn and does not fall
     * (cobblestone first: a miner always has it), never a plank, which catches, nor gravel, which drops out
     * of the hole it was put in.
     */
    private boolean seal(BlockPos pos, boolean lava) {
        if (!lava) return placeFiller(pos);
        var inv = assistant.getInventoryItems();
        int best = -1, bestRank = Integer.MAX_VALUE;
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.get(i);
            if (!BuildGoal.isBuildingBlock(s)) continue;
            BlockState st = ((net.minecraft.world.item.BlockItem) s.getItem()).getBlock().defaultBlockState();
            if (st.ignitedByLava() || st.getBlock() instanceof FallingBlock) continue;
            int rank = s.is(Items.COBBLESTONE) ? 0 : s.is(Items.COBBLED_DEEPSLATE) ? 1 : 2;
            if (rank < bestRank) { bestRank = rank; best = i; }
        }
        if (best < 0) return false;
        ItemStack s = inv.get(best);
        BlockState state = ((net.minecraft.world.item.BlockItem) s.getItem()).getBlock().defaultBlockState();
        s.shrink(1);
        if (s.isEmpty()) inv.set(best, ItemStack.EMPTY);
        boolean source = assistant.level().getFluidState(pos).isSource();
        assistant.level().setBlockAndUpdate(pos, state);
        assistant.placeSound(pos);
        if (source && assistant instanceof com.jrpetty.mcassistant.entity.VillageFolkEntity folk) folk.stoppedLava(pos);   // [lava436]
        return true;
    }

    /** [sf] Tests: seal what is at this spot as the miner would. */
    public boolean sealForTests(BlockPos pos) {
        net.minecraft.world.level.material.FluidState fs = assistant.level().getFluidState(pos);
        return !fs.isEmpty() && seal(pos, fs.is(net.minecraft.tags.FluidTags.LAVA));
    }

    /**
     * [sf] Lava beside where it stands (or where its head is) on a step through open cave, which no dig of
     * its own uncovered: sealed off, or (with nothing to seal it with) the run is over and it goes home.
     * False when the way is clear.
     */
    private boolean lavaBeside(BlockPos feet) {
        boolean open = false;
        for (BlockPos cell : new BlockPos[] { feet, feet.above() }) {
            for (Direction d : Direction.values()) {
                BlockPos n = cell.relative(d);
                if (n.equals(feet) || n.equals(feet.above())) continue;
                if (!assistant.level().getFluidState(n).is(net.minecraft.tags.FluidTags.LAVA)) continue;
                if (seal(n, true)) {
                    if (!saidCapped) {
                        saidCapped = true;
                        assistant.sayRoutine("Lava! Sealed it off.");
                    }
                } else {
                    open = true;
                }
            }
        }
        if (!open) return false;
        headHome("Lava beside the gallery, and nothing in my pack to seal it with — out of here (" + oresMined + " ore so far).");
        return true;
    }

    /** [sf] The run is over: up the ladder, back up its own stairs, or (with neither) where it stands. */
    private void headHome(String why) {
        digQueue.clear();
        veinQueue.clear();
        currentDig = null;
        moveTarget = null;
        if (phase == Phase.RETURN || phase == Phase.CLIMB || phase == Phase.ASCEND) return;
        if (shaftLined && cursor.getY() < shaftTopY - 4) {
            assistant.sayRoutine("Lava — I'm getting out of here.");
            returnReason = why;                        // said once it is out
            beginClimb();
            return;
        }
        if (stairPath.size() > 1) {
            assistant.sayRoutine("Lava — I'm getting out of here.");
            returnReason = why;
            phase = Phase.RETURN;
            returnIndex = stairPath.size() - 1;
            return;
        }
        if (buried()) { beginAscend(why); return; }
        finish(why);
    }

    private boolean placeFiller(BlockPos pos) {
        var inv = assistant.getInventoryItems();
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.get(i);
            if (BuildGoal.isBuildingBlock(s)) {
                BlockState state = ((net.minecraft.world.item.BlockItem) s.getItem())
                    .getBlock().defaultBlockState();
                s.shrink(1);
                if (s.isEmpty()) inv.set(i, ItemStack.EMPTY);
                assistant.level().setBlockAndUpdate(pos, state);
                assistant.placeSound(pos);
                return true;
            }
        }
        return false;
    }

    private void beginDig(BlockPos pos, boolean planned) {
        if (!allowed(pos)) return;          // never off the marked patch (getting out: never what somebody built)
        // Nor a step out of anybody's stairs, chasing a vein or cutting a gallery: the gallery's way is
        // kept off them (underStairs), and an ore in a step's floor stays where it is. The stairs it is
        // cutting down cut what they must where they part from old ones, and a way out what it must.
        if (!escaping && !(planned && phase == Phase.DESCEND)
                && (stairFloors.contains(pos.asLong()) || com.jrpetty.mcassistant.entity.MineStairs.isFloor(assistant.level(), pos))) return;
        BlockState state = assistant.level().getBlockState(pos);
        if (state.canBeReplaced()) return; // already open
        assistant.equipBestTool(state);
        this.currentDig = pos;
        this.workTicks = 0;
        this.workNeeded = com.jrpetty.mcassistant.entity.WorkTools.propPace(assistant, assistant.workTicksFor(state));   // [workitems] a propped face
    }

    private void digTick() {
        BlockPos pos = currentDig;
        if (pos == null) return;
        BlockState state = assistant.level().getBlockState(pos);
        if (state.canBeReplaced()) {
            currentDig = null;
            return;
        }
        assistant.getLookControl().setLookAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        if (++workTicks < workNeeded) {
            if (workTicks % 8 == 0) {
                assistant.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                assistant.workHit(pos);   // a pick on stone SOUNDS like one
            }
            return;
        }

        // Last line of defence, at the only place this goal breaks anything.
        // The planning checks look one step ahead and only at X/Z, because
        // inZoneColumn deliberately ignores Y so a miner can go down its own
        // shaft — which also means a base built above or below the patch was
        // fair game. Vein-chasing then dug sideways off the plan entirely.
        // Nothing outside the marked patch gets broken, however we got here.
        if (!allowed(pos)) {
            currentDig = null;      // drop it and take the next queued cell
            workTicks = 0;
            return;
        }

        boolean ore = isOre(state);
        if (assistant.level().destroyBlock(pos, true, assistant)) {
            blocksMined++;
            dugThisStep = true;
        assistant.note(AssistantEntity.Deed.BLOCKS_MINED, 1);
            if (ore) {
                oresMined++;
                lookAgain = true;   // [mines] what the break laid bare
                if (assistant.level() instanceof net.minecraft.server.level.ServerLevel sl) com.jrpetty.mcassistant.entity.OreNotes.taken(sl, pos);
            assistant.note(AssistantEntity.Deed.ORE_FOUND, 1);
                assistant.noteRichSpot(pos);   // a vein rarely comes alone

                // Iron is what a village's mines are for: an iron vein never uses up the run's
                // vein budget, so coal and copper met first can't leave the iron in the wall.
                if (!state.is(BlockTags.IRON_ORES)) veinMined++;
                // A miner's Keen Eye (FolkSkills): now and then one more of what the ore drops.
                if (assistant instanceof com.jrpetty.mcassistant.entity.VillageFolkEntity folk) {
                    com.jrpetty.mcassistant.entity.FolkSkills.oreLuck(folk, state, pos);
                }
                    }
            if (pendingLadder != null && pos.equals(pendingLadder)) {
                placeLadder(pos);       // rung in before the bot steps down
                pendingLadder = null;
            }
            assistant.damageHeldTool();
            // A dug face can open onto lava or water SIDEWAYS — the planning
            // checks only ever looked ahead. Wall the pocket off with filler
            // before it pours into the gallery.
            // [sf] Lava with a block that will not burn (cobblestone first), and lava it has nothing to seal
            // with is the end of the run: it went on digging beside it before, the likeliest way the
            // mountain town lost a folk "in lava".
            boolean openLava = false;
            for (Direction d : Direction.values()) {
                BlockPos side = pos.relative(d);
                net.minecraft.world.level.material.FluidState fs = assistant.level().getFluidState(side);
                if (fs.isEmpty()) continue;
                boolean lava = fs.is(net.minecraft.tags.FluidTags.LAVA);
                if (seal(side, lava)) {
                    if (!saidCapped) {
                        saidCapped = true;
                        assistant.sayRoutine(lava ? "Lava! Sealed it off." : "Walled off liquid in the tunnel.");
                    }
                } else if (lava) {
                    openLava = true;
                }
            }
            sweepDrops(pos);
            if (openLava) {
                currentDig = null;
                headHome("Lava, and nothing in my pack to seal it with — out of here (" + oresMined + " ore so far).");
                return;
            }
            // Gravel/sand above will fall into the hole — take it down too.
            BlockPos above = pos.above();
            for (int guard = 0; guard < 4
                    && assistant.level().getBlockState(above).getBlock() instanceof FallingBlock; guard++) {
                digQueue.addFirst(above);
                above = above.above();
            }
            // Scan the fresh walls for exposed ore: iron first, and iron whatever the budget.
            // (Not on the way up or out: that is no time to go after a seam.)
            if (chasing()) for (Direction d : Direction.values()) {
                BlockPos n = pos.relative(d);
                BlockState ns = assistant.level().getBlockState(n);
                boolean iron = ns.is(BlockTags.IRON_ORES);
                // Vein-chasing is the one thing that leaves the plan, so it
                // is the one that walked a miner through a wall into a base.
                if ((veinMined < MAX_VEIN_BLOCKS || iron) && isOre(ns) && mayDig(n)
                        && !veinQueue.contains(n)) {
                    if (iron) veinQueue.addFirst(n); else veinQueue.addLast(n);
                }
            }
        }
        currentDig = null;
    }

    private void moveTick() {
        BlockPos dest = moveTarget;
        if (dest == null) return;
        if (com.jrpetty.mcassistant.entity.Ropes.upTheShaft(assistant, cursor, dest)) return;   // [workitems] up the rope it came down
        double distSq = assistant.distanceToSqr(dest.getX() + 0.5, dest.getY(), dest.getZ() + 0.5);
        // A step up is one across and one up, two blocks' distance squared: on the way up it is reached
        // only when it is stood on, or every step "arrived" before it was climbed and the climb began
        // again from the bottom.
        boolean there = phase == Phase.ASCEND
            ? assistant.feetPos().equals(dest) && assistant.onGround()
            : distSq < 2.5;
        if (there) {
            cursor = dest;
            moveTarget = null;
            if (ontoHead) { ontoHead = false; return; }   // [mines] at the head of the plot's stairs: down them next
            lookAgain = true;                             // [mines] a new spot: a new look round
            if (phase == Phase.RETURN) returnSkips = 0;
            if (phase == Phase.ASCEND) ascent.add(dest.immutable());
            if (phase == Phase.TUNNEL) {
                tunnelSteps++;
                if (dugThisStep) freshSteps++;
                com.jrpetty.mcassistant.entity.WorkTools.propStep(assistant, cursor, dir, tunnelSteps);   // [workitems] a pit prop every five steps
            }
            dugThisStep = false;
            // [sf] A step through open cave can come out beside lava nobody dug to: sealed first, or home.
            if (chasing() && lavaBeside(cursor)) return;
            if (phase == Phase.DESCEND || phase == Phase.SHAFT) {
                breadcrumb(dest);
                stairFloors.add(dest.below().asLong());
                // Kept with the world: the next run, the next miner, and anybody sent for stone know it.
                if (phase == Phase.DESCEND && assistant.level() instanceof net.minecraft.server.level.ServerLevel sl) {
                    com.jrpetty.mcassistant.entity.MineStairs.step(sl, stairsKey, ++stepIndex, dest);
                }
            } else if (phase == Phase.TUNNEL && assistant.quarry() && tunnelSteps % 4 == 0) {
                // In a quarry the way home runs along the galleries too, so
                // breadcrumb them sparsely — every fourth step is enough of a
                // trail to walk back without filling the list.
                breadcrumb(dest);
            }
            // A step can pass through open cave: those walls were never dug,
            // so the after-dig scan never saw them. Check around the two cells
            // now occupied, so ore in a cavity wall is chased like any other.
            if (chasing()) {
                for (BlockPos cell : new BlockPos[] { cursor, cursor.above() }) {
                    for (Direction d : Direction.values()) {
                        BlockPos ore = cell.relative(d);
                        BlockState os = assistant.level().getBlockState(ore);
                        boolean iron = os.is(BlockTags.IRON_ORES);
                        if ((veinMined < MAX_VEIN_BLOCKS || iron) && isOre(os) && mayDig(ore)
                                && !veinQueue.contains(ore)) {
                            if (iron) veinQueue.addFirst(ore); else veinQueue.addLast(ore);
                        }
                    }
                }
            }
            // Torch the path — but only where it is actually DARK. A stretch
            // already lit by the last torch (or an old tunnel's) doesn't get
            // one on a counter; the counter just says when to look again.
            if (++sinceTorch >= 6) {
                BlockPos floor = cursor.below();
                if (assistant.level().getBrightness(
                        net.minecraft.world.level.LightLayer.BLOCK, cursor) == 0
                    && assistant.level().getBlockState(cursor).canBeReplaced()
                    && assistant.level().getBlockState(floor).isFaceSturdy(assistant.level(), floor, Direction.UP)
                    && com.jrpetty.mcassistant.entity.TownBlocks.allows(assistant.level(), cursor, com.jrpetty.mcassistant.entity.TownBlocks.Why.LAMP)   // [integrity] [growth22] asked
                    && assistant.removeMatching(s -> s.is(Items.TORCH), 1) == 1) {
                    assistant.level().setBlockAndUpdate(cursor, Blocks.TORCH.defaultBlockState());
                    assistant.placeSound(cursor);
                    sinceTorch = 0;
                }
            }
            return;
        }
        if (assistant.getNavigation().isDone()) {
            assistant.getNavigation().moveTo(dest.getX() + 0.5, dest.getY(), dest.getZ() + 0.5, 1.0D);
        }
        if (++moveStuck > 100) {
            moveStuck = 0;
            // On the way out, one step it cannot get onto even mended is not a dead end: it tries the
            // next one up, mended too. Twice running, and the stairs are no way up at all from here:
            // it cuts its own.
            if (phase == Phase.RETURN) {
                if (returnIndex >= 0 && returnSkips < 2) {
                    returnSkips++;
                    BlockPos next = stairPath.get(returnIndex--);
                    mend(next);
                    moveTarget = next;
                    return;
                }
                moveTarget = null;
                beginAscend(returnReason);
                return;
            }
            if (phase == Phase.ASCEND) {
                moveTarget = null;
                ascendStuck();
                return;
            }
            // Stuck below ground: walk back up its own workings rather than stop where it stands
            // (a miner left at the bottom of its shaft stood there "stuck" until somebody came).
            if (climbOut("Got stuck down there — came back up with " + oresMined + " ore.")) return;
            if (buried()) { moveTarget = null; beginAscend("Got stuck down there — cut my way up with " + oresMined + " ore."); return; }
            finish("Got stuck in the shaft — stopping here (" + oresMined + " ore so far).");
            if (assistant.isPackFull()) assistant.enqueueFront(Job.deposit());
        }
    }

    // --- the way up -------------------------------------------------------------

    /** Rock over its head: it is underground (MineStairs.underground); or deep in its town's mine with the sky
     *  over it, the open top of a pit, which is below ground all the same ([mine-safety] MineSafety.below). */
    private boolean buried() {
        return com.jrpetty.mcassistant.entity.MineStairs.underground(assistant.level(), assistant.feetPos())
            || com.jrpetty.mcassistant.entity.MineSafety.below(assistant, assistant.feetPos());
    }

    /** Going after ore: on the way down or along a gallery, never on the way up or out. */
    private boolean chasing() {
        return phase == Phase.DESCEND || phase == Phase.TUNNEL || phase == Phase.SHAFT;
    }

    /** May this block be broken? On a mine run, what its patch allows (mayDig); getting out, or mending
     *  the way up, the ground as well wherever it is (the stairs it is climbing may run off a patch since
     *  moved, and the way out off it altogether): never what somebody built or put there. */
    private boolean allowed(BlockPos pos) {
        if (mayDig(pos)) return true;
        // [mine-safety] The fence round its mine's stair heads, where new stairs run: it goes up again round them.
        if (phase == Phase.DESCEND && com.jrpetty.mcassistant.entity.MineSafety.fenceInTheWay(assistant, pos)) return true;
        if (!escaping && phase != Phase.RETURN) return false;
        BlockState s = assistant.level().getBlockState(pos);
        // Lost under the town, it climbs out through the rock, never through a cellar's cobbled floor.
        if (townGround != null && com.jrpetty.mcassistant.entity.TownMine.underTheTown(townGround, pos, 0)) {
            return wild(assistant.level(), pos, s);
        }
        return com.jrpetty.mcassistant.entity.MineStairs.ground(s);
    }

    /**
     * The run is over down here. Up its ladder, or back up its own stairs (mended as it climbs); with
     * neither, and rock over its head, it cuts stairs of its own; only out in the open does it finish
     * where it stands. It used to finish wherever the run ended (liquid ahead, a cavity, a stuck step),
     * at the bottom of the mine, and walk off from there to its chest: a walk nobody could find.
     */
    private void leave(String why) {
        if (phase == Phase.ASCEND) { finish(why); return; }
        if (shaftLined && cursor.getY() < shaftTopY - 4) {
            returnReason = why;
            beginClimb();
            return;
        }
        if (climbOut(why)) return;
        if (buried()) { beginAscend(why); return; }
        finish(why);
    }

    // --- [mines] the sweep -----------------------------------------------------------------

    /**
     * The look round, a slice a tick: on the way down and along its galleries every ore that shows within sight goes
     * on its list to take; on the way up or out (no time for it then) each is noted for the next one by (OreNotes).
     */
    private void lookRound() {
        if (phase == Phase.ASCEND || phase == Phase.CLIMB || reachFor != null) return;
        if (lookAgain && look.idle()) {
            lookAgain = false;
            // In a cut tunnel what shows is what its own digging laid bare, and the dig's own look at each fresh face
            // (digTick) sees it; the look round is for open ground: a cave, a ravine, an old working.
            if (!inTheOpen()) return;
            look.begin(assistant);
            if (chasing() && assistant.level() instanceof net.minecraft.server.level.ServerLevel sl) {
                for (BlockPos p : com.jrpetty.mcassistant.entity.OreNotes.near(sl, cursor, com.jrpetty.mcassistant.entity.OreSight.SIGHT)) saw(p);
            }
        }
        look.step(assistant, this::saw);
    }

    /** Room round its head more than a tunnel's: open ground, worth a look round. */
    private boolean inTheOpen() {
        net.minecraft.world.level.Level lv = assistant.level();
        BlockPos eye = BlockPos.containing(assistant.getEyePosition());
        BlockPos.MutableBlockPos c = new BlockPos.MutableBlockPos();
        int open = 0;
        for (int dx = -OPEN_REACH; dx <= OPEN_REACH; dx++) {
            for (int dy = -OPEN_REACH; dy <= OPEN_REACH; dy++) {
                for (int dz = -OPEN_REACH; dz <= OPEN_REACH; dz++) {
                    c.set(eye.getX() + dx, eye.getY() + dy, eye.getZ() + dz);
                    if (lv.getBlockState(c).getCollisionShape(lv, c).isEmpty() && ++open > OPEN_CELLS) return true;
                }
            }
        }
        return false;
    }

    /** How far round its eyes it feels for open ground, and how many open blocks there (of 125) mean more than a
     *  tunnel or a stair (a stair and the gallery off it come to under twenty). */
    private static final int OPEN_REACH = 2, OPEN_CELLS = 24;

    /** An ore it sees: on its list to take, if it may and can (its patch, never a stair's floor, a pick for it). */
    private void saw(BlockPos p) {
        BlockState s = assistant.level().getBlockState(p);
        if (!chasing()) {
            if (assistant.level() instanceof net.minecraft.server.level.ServerLevel sl && mayDig(p)) com.jrpetty.mcassistant.entity.OreNotes.noted(sl, p);
            return;
        }
        if (veinQueue.contains(p) || givenUp.contains(p.asLong()) || !mayDig(p) || !com.jrpetty.mcassistant.entity.OreSight.harvestable(assistant, s)) return;
        if (stairFloors.contains(p.asLong()) || com.jrpetty.mcassistant.entity.MineStairs.isFloor(assistant.level(), p)) return;
        if (com.jrpetty.mcassistant.entity.Footholds.isKept(assistant.level(), p)) return;
        if (s.is(BlockTags.IRON_ORES)) veinQueue.addFirst(p); else veinQueue.addLast(p);
    }

    /** Within a player's reach of its eyes. */
    private boolean inReach(BlockPos p) {
        double r = assistant.reach();
        return assistant.getEyePosition().distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5) <= r * r;
    }

    /** An ore seen and left (out of reach, the way up, the run over): on the books for whoever next works near it. */
    private void noteForLater(BlockPos p, String why) {
        givenUp.add(p.asLong());
        LOG.debug("[MCA-MINES] {} left the ore at {} for later: {}", assistant.getAssistantName(), p.toShortString(), why);
        LEFT.addLast(p.toShortString() + ": " + why);
        while (LEFT.size() > 16) LEFT.pollFirst();
        com.jrpetty.mcassistant.entity.OreSight.note(assistant, "left the ore at " + p.toShortString() + " for later: " + why);
        if (assistant.level() instanceof net.minecraft.server.level.ServerLevel sl && mayDig(p)) com.jrpetty.mcassistant.entity.OreNotes.noted(sl, p);
    }

    /**
     * Go after an ore it sees but cannot reach from where it stands: a place to stand by it (or under it, to build up
     * from) that it can walk to; false when there is none, or it could not build up high enough.
     */
    private boolean startReach(BlockPos ore) {
        if (!chasing() || !mayDig(ore)) return false;
        BlockPos feet = assistant.feetPos();
        java.util.List<BlockPos> spots = new java.util.ArrayList<>();
        int low = Math.min(feet.getY(), ore.getY()) - 2;
        for (int dx = -REACH_ACROSS; dx <= REACH_ACROSS; dx++) {
            for (int dz = -REACH_ACROSS; dz <= REACH_ACROSS; dz++) {
                for (int y = ore.getY() + 1; y >= low; y--) {
                    BlockPos c = new BlockPos(ore.getX() + dx, y, ore.getZ() + dz);
                    if (c.equals(ore) || !standable(c)) continue;
                    spots.add(c);
                    break;                                    // the highest place to stand in this column
                }
            }
        }
        spots.sort(java.util.Comparator.comparingDouble(c -> c.distSqr(ore) * 4 + c.distSqr(feet)));
        int tried = 0;
        for (BlockPos c : spots) {
            if (tried >= REACH_TRIES) break;
            boolean reaches = ore.getY() - c.getY() <= com.jrpetty.mcassistant.entity.Footholds.REACH_ABOVE_FEET
                || com.jrpetty.mcassistant.entity.Footholds.canClimbTo(assistant, c, ore);
            if (!reaches) continue;
            tried++;
            // A few steps across the same floor is walked without asking the path-finder (which answers nothing at
            // all while it is not on the ground); further, only where a path says it can get there.
            boolean aFewSteps = c.distManhattan(feet) <= NEAR_STEPS && Math.abs(c.getY() - feet.getY()) <= 1;
            if (!aFewSteps) {
                net.minecraft.world.level.pathfinder.Path way = assistant.getNavigation().createPath(c, 0);
                if (way == null || !way.canReach()) continue;
            }
            reachFor = ore;
            reachFrom = c;
            reachBack = feet.immutable();
            reachTicks = 0;
            look.stop();
            assistant.sayRoutine("Ore up there — going after it.");
            com.jrpetty.mcassistant.entity.OreSight.note(assistant, "after the ore at " + ore.toShortString() + " from " + c.toShortString());
            return true;
        }
        return false;
    }

    /** One tick of going after an ore out of reach: walk to the place, build up to it, dig it; then down and back. */
    private void reachTick() {
        BlockPos ore = reachFor;
        if (ore == null) return;
        reachTicks++;
        boolean done = !isOre(assistant.level().getBlockState(ore)) || reachTicks > REACH_TICKS;
        String why = "it took too long";
        if (!done) {
            BlockPos feet = assistant.feetPos();
            if (inReach(ore)) {
                com.jrpetty.mcassistant.entity.Footholds.stillUp(assistant);
                assistant.getNavigation().stop();                       // there: it stands to its work
                beginDig(ore, false);
                if (currentDig != null) return;
                why = "not mine to break";
                done = true;
            } else if (byIt(feet, ore) && feet.getY() >= reachFrom.getY() && assistant.onGround()) {
                if (com.jrpetty.mcassistant.entity.Footholds.rise(assistant, com.jrpetty.mcassistant.entity.Footholds.Purpose.CLIMB)) return;
                why = "could not build up from " + feet.toShortString();   // no blocks left, or its head against the roof
                done = true;
            } else {
                if (assistant.getNavigation().isDone()) {
                    assistant.getNavigation().moveTo(reachFrom.getX() + 0.5, reachFrom.getY(), reachFrom.getZ() + 0.5, 1.0D);
                    // Within a block of it the path-finder calls it there: the last step is taken by hand.
                    assistant.getMoveControl().setWantedPosition(reachFrom.getX() + 0.5, reachFrom.getY(), reachFrom.getZ() + 0.5, 1.0D);
                }
                return;
            }
            if (isOre(assistant.level().getBlockState(ore))) noteForLater(ore, why);
            reachTicks = Math.max(reachTicks, REACH_TICKS + 1);
        }
        // Done with it: down its own steps first, a block at a time, then back to where it left its work.
        if (com.jrpetty.mcassistant.entity.Footholds.comeDown(assistant)) return;
        BlockPos back = reachBack;
        boolean home = back == null || assistant.distanceToSqr(back.getX() + 0.5, back.getY(), back.getZ() + 0.5) < 2.5;
        if (!home && reachTicks < REACH_TICKS + REACH_BACK_TICKS) {
            reachTicks = Math.max(reachTicks, REACH_TICKS + 1);
            if (assistant.getNavigation().isDone()) assistant.getNavigation().moveTo(back.getX() + 0.5, back.getY(), back.getZ() + 0.5, 1.0D);
            return;
        }
        if (isOre(assistant.level().getBlockState(ore)) && !givenUp.contains(ore.asLong())) noteForLater(ore, why);
        reachFor = null;
        reachFrom = null;
        reachBack = null;
        lookAgain = true;
    }

    /** Standing in a column by the ore (as near it across as the places it chooses to build up from). */
    private static boolean byIt(BlockPos feet, BlockPos ore) {
        return Math.abs(feet.getX() - ore.getX()) <= REACH_ACROSS && Math.abs(feet.getZ() - ore.getZ()) <= REACH_ACROSS;
    }

    /** A place to stand: a sturdy floor, two blocks of room, dry. */
    private boolean standable(BlockPos feet) {
        net.minecraft.world.level.Level lv = assistant.level();
        BlockPos floor = feet.below();
        return lv.getBlockState(feet).getCollisionShape(lv, feet).isEmpty()
            && lv.getBlockState(feet.above()).getCollisionShape(lv, feet.above()).isEmpty()
            && lv.getFluidState(feet).isEmpty()
            && lv.getBlockState(floor).isFaceSturdy(lv, floor, Direction.UP);
    }

    /**
     * [mines] One staircase to a plot, run after run: a run that begins within a few blocks of the head of the plot's
     * stairs walks onto that head and goes down them step for step (planStep mends a step that has been filled in or
     * had its floor taken), cutting on only where they end. Runs that started a block or two off the last one's head
     * each cut a staircase of their own beside it, and the mine was a forest of them.
     */
    private void takeTheKnownStairs(net.minecraft.server.level.ServerLevel level) {
        java.util.List<BlockPos> known = com.jrpetty.mcassistant.entity.MineStairs.steps(level, stairsKey);
        if (known.size() < 2) return;
        BlockPos head = known.get(0);
        if (!head.equals(cursor)) {
            int across = Math.max(Math.abs(head.getX() - cursor.getX()), Math.abs(head.getZ() - cursor.getZ()));
            if (across > HEAD_SNAP || Math.abs(head.getY() - cursor.getY()) > 2) return;
            net.minecraft.world.level.pathfinder.Path way = assistant.getNavigation().createPath(head, 0);
            if (way == null || !way.canReach()) return;
            ontoHead = true;
            moveTarget = head;
            moveStuck = 0;
            stairPath.clear();
            stairPath.add(head);
            stairFloors.clear();
            stairFloors.add(head.below().asLong());
        }
        knownStairs = known;
    }

    /** [mines] The next step down the plot's known stairs from where it stands, or null where they end or part. */
    @Nullable
    private BlockPos alongKnownStairs() {
        int next = stepIndex + 1;
        if (next >= knownStairs.size() || !cursor.equals(knownStairs.get(stepIndex))) { knownStairs = java.util.List.of(); return null; }
        BlockPos step = knownStairs.get(next);
        int dx = step.getX() - cursor.getX(), dz = step.getZ() - cursor.getZ();
        boolean aStep = Math.abs(dx) + Math.abs(dz) == 1 && step.getY() == cursor.getY() - 1;
        if (!aStep || !assistant.inZoneColumn(step)) { knownStairs = java.util.List.of(); return null; }
        return step;
    }

    /**
     * A job "out" (MineStairs.lookForAWayUp): lost underground. The nearest stairs it can get onto,
     * climbed and mended as it goes; else stairs of its own.
     */
    private void startOut() {
        assistant.equipBestTool(Blocks.STONE.defaultBlockState());
        escaping = true;
        if (!buried()) {
            finish("Out in the open again.");
            return;
        }
        // [mines] The town's known ways up first, nearest first, each checked for a way to walk onto it: a way up is
        // cut only when none of them can be got to (and then it is booked for the next one lost down here).
        if (assistant.level() instanceof net.minecraft.server.level.ServerLevel sl) {
            for (com.jrpetty.mcassistant.entity.MineStairs.Near near
                    : com.jrpetty.mcassistant.entity.MineStairs.near(sl, cursor, KNOWN_WAY_UP, KNOWN_WAYS_TRIED)) {
                if (near.index() <= 0) continue;
                BlockPos onIt = near.steps().get(near.index());
                boolean there = near.distance() < 1.8;
                net.minecraft.world.level.pathfinder.Path way = there ? null : assistant.getNavigation().createPath(onIt, 0);
                if (!there && (way == null || !way.canReach())) continue;
                com.jrpetty.mcassistant.entity.MineStairs.used(sl, near.key());
                stairPath.clear();
                stairPath.addAll(near.steps());
                phase = Phase.RETURN;
                returnIndex = near.index();
                returnReason = "Up and out — I'd lost my way down there.";
                if (!there) {
                    moveTarget = onIt;                    // onto the stairs first (a walk, not a step), then up them
                    moveStuck = -WALK_ONTO_GRACE;
                    returnIndex--;
                }
                assistant.sayRoutine("Lost down here — up the stairs we know, mending them as I go.");
                return;
            }
        }
        stairPath.clear();               // where it stood is no head of any stairs: it makes for its plot or its town
        beginAscend("Out at last — cut my own stairs up to the daylight.");
    }

    /**
     * A step of the way up made good before it is climbed: its floor laid again where something took it
     * (a vein cut under it, a hand sent for stone, the ground levelled), and the room cut to stand on it
     * and to rise onto it where something filled it (a fall of gravel, a block laid across it).
     */
    private void mend(BlockPos step) {
        net.minecraft.world.level.Level lv = assistant.level();
        BlockPos from = assistant.feetPos();
        BlockPos floor = step.below();
        BlockState fs = lv.getBlockState(floor);
        if (!fs.isFaceSturdy(lv, floor, Direction.UP) && (fs.canBeReplaced() || !fs.getFluidState().isEmpty())
                && !assistant.getBoundingBox().intersects(new AABB(floor))) {
            placeFiller(floor);
        }
        java.util.List<BlockPos> room = new java.util.ArrayList<>(3);
        room.add(step);
        room.add(step.above());
        if (step.getY() > from.getY()) room.add(from.above(2));
        for (BlockPos cell : room) {
            BlockState cs = lv.getBlockState(cell);
            if (!cs.getCollisionShape(lv, cell).isEmpty() && !digQueue.contains(cell)) digQueue.addLast(cell);
        }
    }

    /** No way up it can walk: from here it cuts stairs of its own to the open sky. */
    private void beginAscend(@Nullable String why) {
        digQueue.clear();
        veinQueue.clear();
        currentDig = null;
        moveTarget = null;
        pendingLadder = null;
        assistant.getNavigation().stop();
        assistant.setJumping(false);
        if (why != null) returnReason = why;
        escaping = true;
        phase = Phase.ASCEND;
        cursor = assistant.feetPos();
        ascent.clear();
        ascent.add(cursor.immutable());
        ascentSteps = 0;
        ascentFails = 0;
        upWay = null;
        assistant.sayRoutine("No way up from here I can walk — I'll cut my own stairs out.");
    }

    private void ascendTick() {
        cursor = assistant.feetPos();
        if (com.jrpetty.mcassistant.entity.MineStairs.open(assistant.level(), cursor)
                && !com.jrpetty.mcassistant.entity.MineSafety.below(assistant, cursor)) {   // [mine-safety] not the floor of a pit
            finishAscent();
            return;
        }
        if (++ascentSteps > MOST_ASCENT) {
            finish("Couldn't cut my way out of there — I'll try again in a while (" + oresMined + " ore).");
            return;
        }
        for (Direction d : upWays()) {
            if (planRise(d)) { upWay = d; return; }
        }
        // Walled in on every side by what it may not cut (bedrock, somebody's cellar), or water all round.
        finish("Shut in down here — nothing I can cut my way up through (" + oresMined + " ore).");
    }

    /** The ways to try a step up, best first: on the way it was going (a straight stair is the shortest),
     *  toward home when home is off to one side, then round. */
    private java.util.List<Direction> upWays() {
        java.util.LinkedHashSet<Direction> ways = new java.util.LinkedHashSet<>();
        BlockPos home = ascentTarget();
        if (home != null) {
            int dx = home.getX() - cursor.getX(), dz = home.getZ() - cursor.getZ();
            if (Math.abs(dx) + Math.abs(dz) > 3) {
                Direction ex = dx >= 0 ? Direction.EAST : Direction.WEST;
                Direction ez = dz >= 0 ? Direction.SOUTH : Direction.NORTH;
                if (Math.abs(dx) >= Math.abs(dz)) { ways.add(ex); if (dz != 0) ways.add(ez); }
                else { ways.add(ez); if (dx != 0) ways.add(ex); }
            }
        }
        if (upWay != null) {
            ways.add(upWay);
            ways.add(upWay.getClockWise());
            ways.add(upWay.getCounterClockWise());
            ways.add(upWay.getOpposite());
        }
        for (Direction d : Direction.Plane.HORIZONTAL) ways.add(d);
        if (upWay != null && ways.iterator().next() != upWay && home == null) {
            // no home to make for: keep on the way it was going
            java.util.List<Direction> l = new java.util.ArrayList<>(ways);
            l.remove(upWay);
            l.add(0, upWay);
            return l;
        }
        return new java.util.ArrayList<>(ways);
    }

    /** Where it would come out if it could choose: the head of its stairs, its plot, its town. */
    @Nullable
    private BlockPos ascentTarget() {
        if (!stairPath.isEmpty()) return stairPath.get(0);
        com.jrpetty.mcassistant.entity.WorkZone zone = assistant.workZone();
        if (zone != null) return zone.center();
        if (assistant instanceof com.jrpetty.mcassistant.entity.VillageFolkEntity folk) return folk.villageCentre();
        return null;
    }

    /**
     * One step up this way: the room to rise in (over its head where it stands, and two high where it
     * steps to) cut, water and lava beside it walled off first, and a floor laid if there is none.
     * False when this way is shut (something it may not cut, a fluid it cannot wall off).
     */
    private boolean planRise(Direction d) {
        net.minecraft.world.level.Level lv = assistant.level();
        BlockPos newFeet = cursor.relative(d).above();
        BlockPos[] room = { cursor.above(2), newFeet, newFeet.above() };
        for (BlockPos cell : room) {
            BlockState cs = lv.getBlockState(cell);
            if (!cs.getFluidState().isEmpty()) return false;
            if (!cs.getCollisionShape(lv, cell).isEmpty() && !allowed(cell)) return false;
        }
        for (BlockPos cell : room) {
            for (Direction n : Direction.values()) {
                BlockPos side = cell.relative(n);
                net.minecraft.world.level.material.FluidState fl = lv.getFluidState(side);
                if (fl.isEmpty()) continue;
                if (!seal(side, fl.is(net.minecraft.tags.FluidTags.LAVA))) return false;
            }
        }
        BlockPos floor = newFeet.below();
        BlockState fs = lv.getBlockState(floor);
        if (!fs.isFaceSturdy(lv, floor, Direction.UP)) {
            if (!fs.canBeReplaced() || !placeFiller(floor)) return false;
        }
        for (BlockPos cell : room) {
            if (!lv.getBlockState(cell).getCollisionShape(lv, cell).isEmpty()) digQueue.addLast(cell);
        }
        moveTarget = newFeet;
        moveStuck = 0;
        return true;
    }

    /** A step it cut and could not climb (a fall of gravel, something in the way): round another way. */
    private void ascendStuck() {
        if (++ascentFails > 8) {
            finish("Couldn't climb my way out of there — I'll try again in a while (" + oresMined + " ore).");
            return;
        }
        cursor = assistant.feetPos();
        if (upWay != null) upWay = upWay.getClockWise();
    }

    /** Out under the sky. The stairs it cut are stairs like any other: kept, for the next one down there. */
    private void finishAscent() {
        if (ascent.size() > 3 && assistant.level() instanceof net.minecraft.server.level.ServerLevel sl) {
            java.util.List<BlockPos> headFirst = new java.util.ArrayList<>(ascent);
            java.util.Collections.reverse(headFirst);
            BlockPos top = headFirst.get(0);
            com.jrpetty.mcassistant.entity.MineStairs.record(sl, com.jrpetty.mcassistant.entity.MineStairs.outKey(top), headFirst);
            if (assistant instanceof com.jrpetty.mcassistant.entity.VillageFolkEntity vf)                      // [mine7] the town's own
                com.jrpetty.mcassistant.entity.MineStairs.own(sl, com.jrpetty.mcassistant.entity.MineStairs.outKey(top), vf.ownerId());
        }
        String done = returnReason != null ? returnReason : "Dug my way out — " + oresMined + " ore.";
        finish(done);
        if (assistant.stashable() > 0) assistant.enqueueFront(Job.deposit());
    }

    private void sweepDrops(BlockPos around) {
        for (ItemEntity drop : assistant.level().getEntitiesOfClass(
                ItemEntity.class, new AABB(around).inflate(2.5))) {
            if (com.jrpetty.mcassistant.entity.Rubble.leaves(assistant, drop.getItem())) { drop.discard(); continue; }   // [rubble440]
            ItemStack picked = drop.getItem().copy();
            ItemStack leftover = assistant.insertItem(drop.getItem());
            com.jrpetty.mcassistant.entity.Economy.gathered(assistant, picked, picked.getCount() - leftover.getCount());
            if (leftover.isEmpty()) {
                drop.discard();
            } else {
                drop.setItem(leftover);
            }
        }
    }
}
