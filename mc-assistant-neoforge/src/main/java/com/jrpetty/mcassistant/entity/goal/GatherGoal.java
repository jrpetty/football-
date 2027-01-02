package com.jrpetty.mcassistant.entity.goal;

import com.jrpetty.mcassistant.entity.AssistantEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * The gather task: find matching blocks within radius, walk over, break them
 * (with a per-block work delay, roughly like a player without the right tool
 * speed), sweep the drops into the assistant's inventory, repeat until the
 * requested amount is collected or nothing is left nearby.
 */
public class GatherGoal extends Goal {

    public enum Kind {
        LOGS("logs"),
        STONE("stone"),
        DIRT("dirt"),
        IRON("iron ore"),
        COAL("coal ore"),
        SAND("sand"),
        GRAVEL("gravel"),
        SUGAR_CANE("sugar cane"),
        // The last thing a settlement needs and the hardest to get: a diamond
        // pickaxe, deep ground, and lava somewhere near enough to have made it.
        OBSIDIAN("obsidian");

        public final String label;
        Kind(String label) { this.label = label; }

        public boolean matches(BlockState state) {   // rank gating lives in rankAllows
            return switch (this) {
                case LOGS -> state.is(BlockTags.LOGS);
                case STONE -> state.is(BlockTags.BASE_STONE_OVERWORLD)
                    || state.is(net.minecraft.world.level.block.Blocks.COBBLESTONE);
                case DIRT -> state.is(BlockTags.DIRT);
                case IRON -> state.is(BlockTags.IRON_ORES);
                case COAL -> state.is(BlockTags.COAL_ORES);
                case SAND -> state.is(BlockTags.SAND);
                case GRAVEL -> state.is(net.minecraft.world.level.block.Blocks.GRAVEL);
                case SUGAR_CANE -> state.is(net.minecraft.world.level.block.Blocks.SUGAR_CANE);
                case OBSIDIAN -> state.is(net.minecraft.world.level.block.Blocks.OBSIDIAN);
            };
        }

        /** [mines] An ore in the rock: only taken where it shows and the folk can see it, never through the rock. */
        public boolean isOre() {
            return this == IRON || this == COAL;
        }

        /** Player rules: ores and stone yield nothing without the right pickaxe. */
        public boolean needsProperTool() {
            return this == STONE || this == IRON || this == COAL || this == OBSIDIAN;
        }

        public String toolHint() {
            if (this == OBSIDIAN) return "a diamond pickaxe — nothing else touches obsidian";
            return this == IRON ? "a stone pickaxe or better (\"craft a stone pickaxe\")"
                : "a pickaxe (\"craft a wooden pickaxe\")";
        }

        @Nullable
        public static Kind fromWord(String word) {
            String w = word == null ? "" : word.toLowerCase().trim();
            if (w.startsWith("log") || w.startsWith("wood") || w.startsWith("tree")) return LOGS;
            if (w.startsWith("iron")) return IRON;
            if (w.startsWith("coal")) return COAL;
            if (w.startsWith("stone") || w.startsWith("cobble") || w.startsWith("rock")) return STONE;
            if (w.startsWith("dirt")) return DIRT;
            if (w.startsWith("sand")) return SAND;
            if (w.startsWith("gravel")) return GRAVEL;
            if (w.startsWith("obsidian")) return OBSIDIAN;
            if (w.startsWith("sugar") || w.startsWith("cane") || w.startsWith("reed")) return SUGAR_CANE;
            return null;
        }
    }

    /** A one-shot request handed to the goal by commands/chat. */
    public record Request(Kind kind, int amount) {}

    private static final int SEARCH_RADIUS = 16;
    /** [mines] How far across a block may be from it and still be "over its head", built straight up to. */
    private static final int OVERHEAD = 2;
    /** The scan starts tight and only widens when the near ground is worked
     *  out — a dense forest is read in a fraction of the blocks, and a picked-
     *  over one still gets the full look before anybody gives up. */
    private int scanRadius = 6;

    private final AssistantEntity assistant;
    @Nullable private Request request;
    @Nullable private com.jrpetty.mcassistant.entity.Job myJob;
    @Nullable private BlockPos targetPos;
    private int collected;
    private int workTicks;
    private int workNeeded = 30; // recomputed per block from the equipped tool
    private int stuckTicks;                // ticks without getting any nearer the block
    private double bestDist;               // the nearest it has got to the current block
    private int targetTicks;               // ticks spent going after the current block, all told
    private int myGen;
    private int builtBlocks;               // blocks spent building a way to the target (capped)
    private int buildTicks;                // hard time cap on building so it can never loop forever
    private boolean announcedReroute;      // say "going after another" only once per run
    private final java.util.Set<BlockPos> unreachable = new java.util.HashSet<>();
    private final java.util.Set<BlockPos> stumps = new java.util.HashSet<>(); // for replanting
    /** [tree] The logs still standing of the tree it is felling. Kept between runs (a trip to stash a full pack comes back to the same tree). */
    private final java.util.Set<BlockPos> tree = new java.util.HashSet<>();
    private boolean toppingSaid;           // [tree] "just finishing this tree" said once per run

    /** The wood ladder: a hand below level 10 fells only oak and birch. */
    private boolean rankAllows(Kind kind, BlockState state) {
        if (kind != Kind.LOGS || assistant.veteranLevel() >= 10) return true;
        // A settlement cannot choose its biome. In a taiga, a cherry grove or a
        // mangrove swamp there is no oak and no birch, so a level-one woodcutter
        // was allowed nothing, found nothing, earned no experience, and never
        // reached the level that would have let it fell a spruce.
        if (assistant.isSettler()) return true;
        return state.is(net.minecraft.world.level.block.Blocks.OAK_LOG)
            || state.is(net.minecraft.world.level.block.Blocks.BIRCH_LOG)
            || state.is(net.minecraft.world.level.block.Blocks.STRIPPED_OAK_LOG)
            || state.is(net.minecraft.world.level.block.Blocks.STRIPPED_BIRCH_LOG);
    }

    public GatherGoal(AssistantEntity assistant) {
        this.assistant = assistant;
        // JUMP too: so it can pillar up to reach a block it can't walk to.
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP));
    }

    private static boolean isGather(com.jrpetty.mcassistant.entity.Job j) {
        return j != null && j.type() == com.jrpetty.mcassistant.entity.Job.Type.GATHER;
    }

    @Override
    public boolean canUse() {
        return isGather(assistant.peekJob()) && assistant.getTarget() == null;
    }

    @Override
    public boolean canContinueToUse() {
        // Abort if a newer order/stop came in (taskGen changed), our job was
        // displaced (pack-full deposit interjection), or combat started.
        return request != null && assistant.getTarget() == null
            && assistant.taskGen() == myGen && assistant.peekJob() == myJob;
    }

    @Override
    public void start() {
        this.myJob = assistant.peekJob(); // peek: only remove when finished
        this.request = new Request(myJob.kind(), myJob.amount());
        this.myGen = assistant.taskGen();
        this.collected = 0;
        this.targetPos = null;
        this.workTicks = 0;
        this.stuckTicks = 0;
        this.bestDist = Double.MAX_VALUE;
        this.targetTicks = 0;
        this.builtBlocks = 0;
        this.buildTicks = 0;
        this.announcedReroute = false;
        this.unreachable.clear();
        this.toppingSaid = false;
        this.tidyTicks = 0;
        assistant.setMidTree(false);
        if (request.kind() != Kind.LOGS) tree.clear();
        // NB: pending stumps deliberately survive between runs — a felling
        // interrupted by combat, or one that ran out of saplings, must still be
        // replantable on a later pass.
        if (assistant.isPackFull()) {
            finish("Pack's full — I need to deposit before gathering more.");
            return;
        }
        assistant.sayRoutine("On it — gathering " + request.amount() + " " + request.kind().label + ".");
    }

    @Override
    public void stop() {
        if (request != null) {
            // Interrupted (combat / stop) — leave the job at the head of the
            // queue so it resumes after the interruption (unless the queue was
            // cleared by !stop, in which case there's nothing to resume).
            assistant.sayRoutine("Paused gathering (" + collected + " " + request.kind().label + " so far).");
            replantStumps(); // don't lose the stumps to an interruption
        }
        assistant.setMidTree(false);
        this.request = null;
        this.myJob = null;
        this.targetPos = null;
        assistant.releaseClaim();
        assistant.getNavigation().stop();
    }

    /** A job finished (or gave up) — drop it from the queue and move on. */
    private void finish(String message) {
        assistant.setMidTree(false);
        replantStumps();
        assistant.say(message);
        // [homes79] A woodcutter on its own plot that brought down nothing: the plot is felled out (movedOnFromSpentGround).
        if (request != null && request.kind() == Kind.LOGS && assistant.stationTask() == AssistantEntity.StationTask.WOOD && assistant.inZoneColumn(assistant.blockPosition())) {
            assistant.barrenCuts = collected > 0 ? 0 : assistant.barrenCuts + 1;
        }
        assistant.noteJobOutcome(collected > 0); // idle initiative backs off when the area is dry
        assistant.pollJob();
        this.request = null;
        this.myJob = null;
        this.targetPos = null;
        assistant.releaseClaim();
        assistant.getNavigation().stop();
    }

    /** Sustainable forestry: put a sapling back on every stump we made. */
    private void replantStumps() {
        if (stumps.isEmpty()) return;
        int planted = 0;
        java.util.List<BlockPos> unplanted = new java.util.ArrayList<>();
        for (BlockPos stump : stumps) {
            if (!assistant.level().getBlockState(stump).canBeReplaced()) continue;
            if (!assistant.level().getBlockState(stump.below()).is(BlockTags.DIRT)) continue;
            // Room to grow: two saplings side by side choke each other into a
            // thicket of stunted trunks. Skip a stump with a sapling already
            // standing within two blocks — the sapling in the pack keeps for
            // a sparser spot, and the forest comes back as trees, not brush.
            boolean crowded = false;
            for (BlockPos near : BlockPos.betweenClosed(
                    stump.offset(-2, -1, -2), stump.offset(2, 1, 2))) {
                if (assistant.level().getBlockState(near).is(BlockTags.SAPLINGS)) {
                    crowded = true;
                    break;
                }
            }
            if (crowded) continue;
            if (!com.jrpetty.mcassistant.entity.TownBlocks.mayPlace(assistant.level(), stump, com.jrpetty.mcassistant.entity.TownBlocks.Why.NATURE)) continue;   // [integrity] no tree in a road
            if (assistant instanceof com.jrpetty.mcassistant.entity.VillageFolkEntity
                    && com.jrpetty.mcassistant.entity.Woods.noStumpHere(assistant.level(), stump)) continue;   // [tidy6] nor in tomorrow's street
            boolean plantedHere = false;
            var inv = assistant.getInventoryItems();
            boolean done = false;
            for (int i = 0; i < inv.size() && !done; i++) {
                ItemStack s = inv.get(i);
                if (s.isEmpty() || !s.is(net.minecraft.tags.ItemTags.SAPLINGS)) continue;
                if (s.getItem() instanceof net.minecraft.world.item.BlockItem sapling) {
                    assistant.level().setBlockAndUpdate(stump, sapling.getBlock().defaultBlockState());
                    assistant.placeSound(stump);
                    s.shrink(1);
                    if (s.isEmpty()) inv.set(i, ItemStack.EMPTY);
                    planted++;
                    assistant.note(AssistantEntity.Deed.SAPLINGS_PLANTED, 1);
                    assistant.noteRichSpot(stump);   // come back when it has grown
                    done = true;
                    plantedHere = true;
                }
            }
            // Out of saplings right now? Keep the stump on the books so a later
            // run (once the station chest is stocked, or leaf drops are swept)
            // can still replant it. Clearing it unconditionally is how a zone
            // got felled once and never grew back.
            if (!plantedHere) unplanted.add(stump);
        }
        stumps.clear();
        stumps.addAll(unplanted);
        if (planted > 0) {
            assistant.sayRoutine("Replanted " + planted + " sapling" + (planted == 1 ? "" : "s") + ".");
        }
    }

    /** Pack filled mid-job: stash, then come back for the rest — automatically. */
    private void interjectDeposit() {
        int remaining = request != null ? request.amount() - collected : 0;
        GatherGoal.Kind kind = request != null ? request.kind() : null;
        replantStumps();
        assistant.say("Pack's full — stashing, then I'll get the rest"
            + (remaining > 0 ? " (" + remaining + " to go)" : "") + ".");
        assistant.pollJob(); // remove our job...
        if (remaining > 0 && kind != null) {
            assistant.enqueueFront(com.jrpetty.mcassistant.entity.Job.gather(kind, remaining));
        }
        assistant.enqueueFront(com.jrpetty.mcassistant.entity.Job.deposit());
        this.request = null; // silent stop (no "Paused" message)
        this.myJob = null;
        this.targetPos = null;
        assistant.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (request == null) return;
        if (wholeTrees()) {
            // [tree] The job isn't over while the tree it is on still stands, or while its own steps and bridges are
            // still up there (the plan waited for neither: a pillar of logs was left standing where the oak had been).
            boolean more = collected < request.amount() + TOP_OFF && ((targetPos != null && tree.contains(targetPos)) || nextInTree() != null);
            assistant.setMidTree(more || !com.jrpetty.mcassistant.entity.Footholds.leftBy(assistant, assistant.feetPos(), TIDY_WITHIN).isEmpty());
        }

        if (collected >= request.amount() && !topping()) {
            if (tidyUp()) return;   // [mines] down its steps first ([tree] and every block of its own about, taken back)
            finish("Done — gathered " + collected + " " + request.kind().label + ".");
            return;
        }

        if (targetPos == null
            || !request.kind().matches(assistant.level().getBlockState(targetPos))
            || !rankAllows(request.kind(), assistant.level().getBlockState(targetPos))) {
            // [mines] Down the steps it built to the last one first, each block back into its pack.
            // [tree] The rest of the tree it is on first, a fresh tree only when that one is down (or what is left of
            // it can't be got at: out of reach, out of its zone, part of a build, a wood its level doesn't allow).
            BlockPos inTree = nextInTree();
            if (inTree == null && (collected >= request.amount() || (wholeTrees() && assistant.gatherMet()))) {
                if (tidyUp()) return;
                finish("Done — gathered " + collected + " " + request.kind().label + ".");
                return;
            }
            if (inTree == null && tidyUp()) return;
            targetPos = inTree != null ? inTree : findNearest();
            if (inTree == null && targetPos != null && wholeTrees()) {
                tree.clear();
                tree.add(targetPos);
                readTree(targetPos);
            }
            assistant.claimTarget(targetPos);   // tell the crew where I'm headed
            workTicks = 0;
            stuckTicks = 0;
            bestDist = Double.MAX_VALUE;
            targetTicks = 0;
            builtBlocks = 0;
            buildTicks = 0;
            if (targetPos == null) {
                finish(collected > 0
                    ? "Got " + collected + " " + request.kind().label + " — that's all there is within " + SEARCH_RADIUS + " blocks."
                    : "Can't do that here — no " + request.kind().label + " within " + SEARCH_RADIUS + " blocks of me.");
                return;
            }
            // Player rules: grab the right tool for this block; work speed
            // follows the tool (bare hands are slow, diamond is fast).
            var state = assistant.level().getBlockState(targetPos);
            assistant.equipBestTool(state);
            if (request.kind().needsProperTool()
                && !assistant.getMainHandItem().isCorrectToolForDrops(state)) {
                // A spare axe in the chest on the patch is an axe it has.
                assistant.topUpKit();
                assistant.equipBestTool(state);
            }
            if (request.kind().needsProperTool()
                && !assistant.getMainHandItem().isCorrectToolForDrops(state)) {
                finish("I can't harvest " + request.kind().label + " without " + request.kind().toolHint() + ".");
                return;
            }
            workNeeded = assistant.workBeatsFor(state);
        }

        // Player-parity reach: measured eye-to-block-center, 4.5 blocks.
        double distSq = assistant.getEyePosition().distanceToSqr(
            targetPos.getX() + 0.5, targetPos.getY() + 0.5, targetPos.getZ() + 0.5);
        assistant.getLookControl().setLookAt(
            targetPos.getX() + 0.5, targetPos.getY() + 0.5, targetPos.getZ() + 0.5);

        if (distSq > assistant.reach() * assistant.reach()) {
            // Stuck is measured by PROGRESS, not by time: a long walk round a pond is
            // not being stuck, and a folk only starts digging or bridging once it has
            // stopped getting any nearer — and stopped moving — for a second and a half.
            double dist = Math.sqrt(distSq);
            boolean moving = !assistant.getNavigation().isDone()
                && assistant.getDeltaMovement().horizontalDistanceSqr() > 0.003;
            targetTicks++;
            if (dist < bestDist - 1.0) {
                bestDist = dist;
                stuckTicks = 0;
            } else if (!moving || targetTicks % 4 == 0) {
                stuckTicks++;
            }
            // [mines] Right over its head, out of reach: up to it on steps of its own from here, at once (wandering
            // off after a way round to a block in a cave's roof took it out of sight of the block altogether).
            BlockPos at = assistant.feetPos();
            if (Math.max(Math.abs(targetPos.getX() - at.getX()), Math.abs(targetPos.getZ() - at.getZ())) <= OVERHEAD
                    && targetPos.getY() - at.getY() >= 2 && buildTicks < 300 && builtBlocks < 32 && pillarUp(at)) {
                buildTicks++;
                return;
            }
            // Can't just WALK there? Make a way to it: dig through the ground in the
            // way (e.g. the dirt over the stone), pillar up to a higher block, or bridge
            // a gap — instead of standing there looking at it. Digging needs no blocks;
            // pillar/bridge use carried ones. Capped by time and block-count.
            if (stuckTicks > 30 && !moving && buildTicks < 300 && builtBlocks < 32
                && buildToward(targetPos)) {
                buildTicks++;
                return;
            }
            if (assistant.getNavigation().isDone()) {
                // Path's gone idle and we're still short. Look for a walkable cell
                // beside the block and approach from THERE — trying another side if
                // the nearest one is walled off, so a blocked approach isn't the end
                // of it.
                if (!repath(targetPos)) {
                    // No side is reachable on foot. If we've already given building a
                    // fair go (or it can't act), this block is a lost cause — drop it
                    // and go find another of the same resource instead of standing here.
                    if (stuckTicks > 30) {
                        abandonTarget();
                        return;
                    }
                    // [smooth113] As near as it can get, looked for twice a second: from the same spot every tick's search came out the same.
                    if ((assistant.tickCount - noWayAt) % 10 == 0) {
                        double tx = targetPos.getX() + 0.5, ty = targetPos.getY(), tz = targetPos.getZ() + 0.5;
                        if (assistant.getNavigation() instanceof com.jrpetty.mcassistant.entity.FolkNavigation n) n.toward(tx, ty, tz, 1.1D);
                        else assistant.getNavigation().moveTo(tx, ty, tz, 1.1D);
                    }
                }
            }
            // Hard backstop: ten seconds without getting any nearer, or a minute and a
            // quarter on the one block -> blacklist it so findNearest picks another.
            if (stuckTicks > 200 || targetTicks > 1500) {
                abandonTarget();
            }
            return;
        }

        // In range: put in the work, then break the block and sweep the drops.
        com.jrpetty.mcassistant.entity.Footholds.stillUp(assistant);   // [mines] at work up its steps: they stay under it
        if (com.jrpetty.mcassistant.entity.Footholds.climbing(assistant)) assistant.getNavigation().stop();   // [mines] and it stays on them
        if (++workTicks < workNeeded) {
            if (workTicks % (assistant.isSettler() ? 4 : 8) == 0) {
                assistant.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                assistant.workHit(targetPos);
            }
            return;
        }

        BlockPos pos = targetPos;
        targetPos = null;
        workTicks = 0;
        // Chopping the bottom log of a tree leaves a stump spot to replant.
        if (request.kind() == Kind.LOGS
            && assistant.level().getBlockState(pos.below()).is(BlockTags.DIRT)) {
            stumps.add(pos.immutable());
            assistant.note(AssistantEntity.Deed.TREES_FELLED, 1);
            // [wf] A village's woodcutter keeps the stump on its wood's books too, till a sapling is on it
            // (Woods): the crown's own saplings, shaken down, if it has none in hand now.
            com.jrpetty.mcassistant.entity.Woods.felled(assistant, pos);
            // [workitems] With a felling saw, the rest of the tree comes down with it, the logs at the stump (WorkTools).
            collected += com.jrpetty.mcassistant.entity.WorkTools.fellRest(assistant, pos);
        }
        if (assistant.level().destroyBlock(pos, true, assistant)) {
            collected++;
            assistant.damageHeldTool(); // tools wear like a player's
            sweepDrops(pos);
            if (wholeTrees()) {
                tree.remove(pos);
                readTree(pos);
                if (collected >= request.amount()) topping();
            }
            if (assistant.isPackFull() && collected < request.amount()) {
                interjectDeposit();
            }
        }
    }

    /** [tree] Felling whole trees: a player's assistant gathering logs. */
    private boolean wholeTrees() {
        return request != null && request.kind() == Kind.LOGS && assistant.fellsWholeTrees();
    }

    /** [tree] How far round it looks for blocks of its own to take back when a tree is done. */
    private static final int TIDY_WITHIN = 10;
    private int tidyTicks;

    private int tidyAsked;

    /**
     * Down its steps, a block at a time, each back into its pack (Footholds). [tree] A player's assistant then takes
     * back the rest of its own about (a bridge block out of reach from the foot of the pillar, a step left up a trunk):
     * it walks over to them. For fifteen seconds at most; True while it is still at it.
     */
    private boolean tidyUp() {
        if (com.jrpetty.mcassistant.entity.Footholds.comeDown(assistant)) return true;
        if (!assistant.fellsWholeTrees() || tidyTicks > 300) return false;
        BlockPos feet = assistant.feetPos();
        BlockPos near = null;
        double nd = Double.MAX_VALUE;
        for (BlockPos p : com.jrpetty.mcassistant.entity.Footholds.leftBy(assistant, feet, TIDY_WITHIN)) {
            double d = p.distSqr(feet);
            if (d < nd) { nd = d; near = p; }
        }
        if (near == null) return false;
        tidyTicks++;
        // (Asked again twice a second at most: one it stood beside and could not take was asked for every tick.)
        if (assistant.getNavigation().isDone() && (tidyTicks - tidyAsked >= 10 || tidyTicks < tidyAsked) || tidyTicks % 40 == 0) {
            tidyAsked = tidyTicks;
            BlockPos stand = near;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos q = near.relative(d);
                if (standable(q) || standable(q.below())) { stand = standable(q) ? q : q.below(); break; }
            }
            assistant.getNavigation().moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, 1.0D);
        }
        return true;
    }

    /** [tree] Most logs it takes past the count asked to finish the tree it is on. */
    private static final int TOP_OFF = 40;

    /**
     * [tree] The count is made but the tree it is on still stands: it finishes that tree (the last few logs, not a
     * floating crown left in the sky) before it calls the job done. Never a new tree, never more than TOP_OFF over.
     */
    private boolean topping() {
        if (!wholeTrees() || collected >= request.amount() + TOP_OFF) return false;
        boolean on = (targetPos != null && tree.contains(targetPos)) || nextInTree() != null;
        if (on && !toppingSaid) {
            toppingSaid = true;
            assistant.toppingOff(collected);
        }
        return on;
    }

    /**
     * [tree] The logs still joined to this one: up the trunk, out along the branches, the other columns of a
     * two-by-two trunk. Within a tree's spread of where it started, so the next tree over is not taken for a branch.
     */
    private void readTree(BlockPos from) {
        var level = assistant.level();
        java.util.ArrayDeque<BlockPos> todo = new java.util.ArrayDeque<>();
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        BlockPos root = from.immutable();
        todo.add(root);
        seen.add(root);
        while (!todo.isEmpty() && tree.size() < 160) {
            BlockPos c = todo.poll();
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dy == 0 && dz == 0) continue;
                BlockPos n = c.offset(dx, dy, dz);
                if (Math.abs(n.getX() - root.getX()) > 7 || Math.abs(n.getZ() - root.getZ()) > 7
                    || n.getY() < root.getY() - 3 || n.getY() > root.getY() + 32) continue;
                if (!seen.add(n)) continue;
                if (!Kind.LOGS.matches(level.getBlockState(n))) continue;
                // [trees3] Never on into the next trunk over if it is one the town planted (an avenue's, a park's).
                if (level.getBlockState(n.below()).is(net.minecraft.tags.BlockTags.DIRT)
                    && com.jrpetty.mcassistant.entity.TownTrees.ours(level, n)) continue;
                tree.add(n);
                todo.add(n);
            }
        }
    }

    /**
     * [tree] The next log of the tree it is felling (the nearest, the low ones first), or null when the tree is down
     * or the rest of it can't be had. What can't be had drops off the list for good.
     */
    @Nullable
    private BlockPos nextInTree() {
        if (!wholeTrees() || tree.isEmpty()) return null;
        BlockPos feet = assistant.feetPos();
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (java.util.Iterator<BlockPos> it = tree.iterator(); it.hasNext(); ) {
            BlockPos p = it.next();
            BlockState st = assistant.level().getBlockState(p);
            double d = p.distSqr(feet) + Math.abs(p.getY() - feet.getY()) * 4.0;
            if (!request.kind().matches(st) || !rankAllows(request.kind(), st)
                || unreachable.contains(p) || assistant.isUnreachable(p)
                || (!assistant.inZone(p) && !assistant.isSettler())        // [lone111] (a branch over the edge of a cutter's ground is that tree's)
                || (assistant.sparesBuilds() && assistant.partOfBuild(p))
                || d > 32 * 32) {                                   // sent off elsewhere since: that tree is not this job's
                it.remove();
                continue;
            }
            if (d < bd) { bd = d; best = p; }
        }
        return best;
    }

    /** Tests: the logs it still means to take from the tree it is on. */
    public int treeLeftForTests() { return tree.size(); }

    private void sweepDrops(BlockPos around) {
        for (ItemEntity drop : assistant.level().getEntitiesOfClass(
                ItemEntity.class, new AABB(around).inflate(2.5))) {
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

    /**
     * Make a way to a target we can't walk to:
     *   - solid terrain in the way (e.g. the dirt over the stone) -> dig a 2-high
     *     tunnel straight toward it and step in;
     *   - target above us with the way clear -> pillar up under our feet;
     *   - target level with us across a gap -> bridge one block toward it.
     * Digging costs no blocks; pillaring/bridging spend carried building blocks.
     * Never breaks into lava/water. Returns true if it acted toward the target.
     */
    private boolean buildToward(BlockPos target) {
        BlockPos feet = assistant.feetPos();
        int dy = target.getY() - feet.getY();
        Direction dir = towardDir(feet, target);
        BlockPos ahead = feet.relative(dir);       // block ahead at foot level
        BlockPos aheadHead = ahead.above();        // block ahead at head level

        int hd = Math.max(Math.abs(target.getX() - feet.getX()), Math.abs(target.getZ() - feet.getZ()));

        // Target basically overhead: pillar straight up rather than tunnel sideways.
        if (dy >= 2 && hd <= 1) return pillarUp(feet);

        // 1) Dig through blocks in the way toward it — the "break the dirt over
        //    the stone" case. Clear head then foot level so we can step forward.
        if (solid(aheadHead) && digThrough(aheadHead)) return true;
        if (solid(ahead) && digThrough(ahead)) {
            assistant.getNavigation().moveTo(ahead.getX() + 0.5, ahead.getY(), ahead.getZ() + 0.5, 1.0D);
            return true;
        }
        // Target below and the floor ahead is in the way -> dig down a step.
        if (dy <= -1 && solid(ahead.below()) && digThrough(ahead.below())) {
            assistant.getNavigation().moveTo(ahead.getX() + 0.5, ahead.getY() - 1, ahead.getZ() + 0.5, 1.0D);
            return true;
        }

        // 2) Higher than us and the way ahead is now clear: pillar up to gain height.
        if (dy >= 2) return pillarUp(feet);

        // 3) A gap ahead at our level: bridge one block across toward it. Going down,
        //    only over a real drop — a step or two down is walked, and a hole it has
        //    just dug to get lower is not filled straight back in.
        BlockPos floorAhead = ahead.below();
        boolean deepDrop = !solid(ahead.below(2)) && !solid(ahead.below(3));
        if (dy <= 1 && dy >= -2 && (dy >= 0 || deepDrop) && !solid(ahead)
            && assistant.countMatching(NightShelterGoal.SHELTER_BLOCK) > 0
            && assistant.level().getBlockState(floorAhead).canBeReplaced()) {
            assistant.getLookControl().setLookAt(
                floorAhead.getX() + 0.5, floorAhead.getY() + 0.5, floorAhead.getZ() + 0.5);
            if (placeBlock(floorAhead)) {
                com.jrpetty.mcassistant.entity.Footholds.laid(assistant, floorAhead, com.jrpetty.mcassistant.entity.Footholds.Purpose.BRIDGE);   // [mines]
                builtBlocks++;
                assistant.getNavigation().moveTo(ahead.getX() + 0.5, ahead.getY(), ahead.getZ() + 0.5, 1.0D);
                return true;
            }
        }
        return false;
    }

    /** Rise one level under our feet toward a higher target, clearing any ceiling first: a block of its pack laid
     *  under it and booked to come down again after (Footholds). False if it has nothing to build with. */
    private boolean pillarUp(BlockPos feet) {
        BlockPos aboveHead = feet.above(2);
        if (solid(aboveHead)) { digThrough(aboveHead); return true; } // clear the ceiling first
        return com.jrpetty.mcassistant.entity.Footholds.rise(assistant, com.jrpetty.mcassistant.entity.Footholds.Purpose.CLIMB);
    }

    /** Break one obstructing block (never next to lava/water), sweep its drop,
     *  and look at it. Returns true if it broke something. */
    private boolean digThrough(BlockPos p) {
        if (nearLiquid(p)) return false; // don't flood ourselves in
        BlockState st = assistant.level().getBlockState(p);
        if (!st.isSolid()) return false;
        if (assistant.level().getBlockEntity(p) != null) return false; // don't smash chests/etc.
        if (!diggable(st)) return false;  // only the ground: never a wall, a floor or a house
        if (com.jrpetty.mcassistant.entity.MineStairs.isFloor(assistant.level(), p)) return false;   // nor a step of the mine stairs
        if (!com.jrpetty.mcassistant.entity.TownDigs.mayCut(assistant, Kind.STONE, p)) return false;   // [mine7] nor the town's ground
        assistant.getLookControl().setLookAt(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
        assistant.equipBestTool(st);
        if (assistant.level().destroyBlock(p, true, assistant)) {
            assistant.swing(InteractionHand.MAIN_HAND);
            sweepDrops(p);
            return true;
        }
        return false;
    }

    /** Ground it may dig through to get somewhere: earth, stone, sand, gravel, ore, clay. */
    private static boolean diggable(BlockState st) {
        if (st.is(net.minecraft.world.level.block.Blocks.FARMLAND)) return false;
        return com.jrpetty.mcassistant.entity.Laws.natural(st)
            || st.is(net.neoforged.neoforge.common.Tags.Blocks.ORES)
            || st.is(BlockTags.TERRACOTTA)
            || st.is(net.minecraft.world.level.block.Blocks.CLAY)
            || st.is(net.minecraft.world.level.block.Blocks.SANDSTONE)
            || st.is(net.minecraft.world.level.block.Blocks.RED_SANDSTONE);
    }

    private boolean nearLiquid(BlockPos p) {
        for (Direction d : Direction.values()) {
            if (!assistant.level().getFluidState(p.relative(d)).isEmpty()) return true;
        }
        return false;
    }

    /** Place one carried building block at p (from the shelter-block pool). */
    private boolean placeBlock(BlockPos p) {
        var inv = assistant.getInventoryItems();
        for (int i = 0; i < inv.size(); i++) {
            ItemStack st = inv.get(i);
            if (st.isEmpty() || !NightShelterGoal.SHELTER_BLOCK.test(st)) continue;
            if (!(st.getItem() instanceof BlockItem bi)) continue;
            assistant.level().setBlockAndUpdate(p, bi.getBlock().defaultBlockState());
            assistant.swing(InteractionHand.MAIN_HAND);
            st.shrink(1);
            if (st.isEmpty()) inv.set(i, ItemStack.EMPTY);
            return true;
        }
        return false;
    }

    private boolean solid(BlockPos p) {
        return assistant.level().getBlockState(p).isSolid();
    }

    private static Direction towardDir(BlockPos from, BlockPos to) {
        int dx = to.getX() - from.getX();
        int dz = to.getZ() - from.getZ();
        if (Math.abs(dx) >= Math.abs(dz)) return dx >= 0 ? Direction.EAST : Direction.WEST;
        return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
    }

    /** Give up on the current block: blacklist it so findNearest won't re-pick it,
     *  announce the reroute once, and clear build state so the next target starts
     *  fresh. The next tick re-scans for another block of the same kind. */
    private void abandonTarget() {
        if (targetPos != null) {
            unreachable.add(targetPos.immutable());
            assistant.noteUnreachable(targetPos);   // survives this goal ending
            // What could not be reached is seldom alone: the rest of the tree across the ravine,
            // the rest of the seam up the cliff. The blocks of the same kind round it go too, so
            // the next pick is somewhere else, not the block beside this one.
            // (Not stone, sand or gravel: those are the ground itself, and the next pick is anywhere.)
            if (request != null && request.kind() != Kind.STONE && request.kind() != Kind.SAND && request.kind() != Kind.GRAVEL) {
                int marked = 0;
                for (BlockPos p : BlockPos.betweenClosed(targetPos.offset(-2, -2, -2), targetPos.offset(2, 2, 2))) {
                    if (marked >= 16) break;
                    if (request.kind().matches(assistant.level().getBlockState(p))) {
                        unreachable.add(p.immutable());
                        assistant.noteUnreachable(p);
                        marked++;
                    }
                }
            }
        }
        if (!announcedReroute && request != null) {
            assistant.say("Can't reach that " + request.kind().label + " — going after another.");
            announcedReroute = true;
        }
        targetPos = null;
        builtBlocks = 0;
    }

    /**
     * Try to reach the target from a different angle: test the cells beside/under/
     * atop it for one we can actually stand on AND path to, and walk to the nearest
     * such cell. Returns true if it found a reachable approach and set course for
     * it; false if no side of the block is reachable on foot right now.
     */
    private boolean repath(BlockPos target) {
        BlockPos feet = assistant.feetPos();
        // [lag79] No side of it could be got to from here a moment ago: the same answer for a second, not nine searches of the
        // country round it every tick (a seventh of the server's time in a town of forty).
        if (target.equals(noWayTo) && feet.distSqr(noWayFrom) <= 2.0 && assistant.tickCount - noWayAt >= 0 && assistant.tickCount - noWayAt < 20) return false;
        java.util.List<BlockPos> cells = approachCells(target);
        cells.sort(java.util.Comparator.comparingDouble(c -> c.distSqr(feet)));
        for (BlockPos cell : cells) {
            if (!standable(cell)) continue;
            var path = assistant.getNavigation().createPath(cell, 0);
            if (path != null && path.canReach()) {
                assistant.getNavigation().moveTo(path, 1.1D);
                return true;
            }
        }
        noWayTo = target.immutable();
        noWayFrom = feet.immutable();
        noWayAt = assistant.tickCount;
        return false;
    }

    /** [lag79] The last block no side of which could be got to on foot, from where, and when. */
    @Nullable private BlockPos noWayTo;
    private BlockPos noWayFrom = BlockPos.ZERO;
    private int noWayAt;

    /** Cells from which the block at t is within reach: beside it (same level and
     *  one down, to mine sideways/upward) and directly on top of it (to mine down). */
    private java.util.List<BlockPos> approachCells(BlockPos t) {
        java.util.List<BlockPos> out = new java.util.ArrayList<>(9);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            out.add(t.relative(d));
            out.add(t.relative(d).below());
        }
        out.add(t.above());
        return out;
    }

    /** A cell the assistant can occupy: solid floor, clear feet + head, no liquid. */
    private boolean standable(BlockPos pos) {
        return solid(pos.below()) && !solid(pos) && !solid(pos.above()) && !nearLiquid(pos);
    }

    /** Tests: the block it would go for first, sent for this kind. */
    @Nullable
    public BlockPos nearestForTests(Kind kind) {
        this.request = new Request(kind, 1);
        return findNearest();
    }

    @Nullable
    private BlockPos findNearest() {
        BlockPos hit = scanOutward(true);
        // Nothing left that is unclaimed and in my band? Then the band and the
        // claims are the only thing standing between this bot and work, and a
        // bot with work in front of it must not report a dry run — that earns
        // a forty-second cool-off in a wood full of timber.
        return hit != null ? hit : scanOutward(false);
    }

    @Nullable
    private BlockPos scanOutward(boolean respectCrew) {
        for (int r = scanRadius; ; r = Math.min(SEARCH_RADIUS, r + 6)) {
            BlockPos hit = scanWithin(r, respectCrew);
            if (hit != null) {
                // Remember the radius that actually worked, easing tighter
                // each time it keeps working. Without this the scan would
                // widen from scratch on every call and cost MORE than the
                // fixed box it replaced.
                scanRadius = Math.max(6, r - 2);
                return hit;
            }
            if (r >= SEARCH_RADIUS) {
                scanRadius = SEARCH_RADIUS;   // this ground is worked out
                return null;
            }
        }
    }

    @Nullable
    private BlockPos scanWithin(int radius, boolean respectCrew) {
        BlockPos feet = assistant.feetPos();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(
                feet.offset(-radius, -6, -radius),
                feet.offset(radius, 8, radius))) {
            if (unreachable.contains(pos)) continue; // don't re-target blocks we couldn't reach
            if (assistant.isUnreachable(pos)) continue; // nor ones an earlier run couldn't
            if (!assistant.inZone(pos)) continue;    // stay inside the marked work zone
            BlockState rankSt = assistant.level().getBlockState(pos);
            if (!request.kind().matches(rankSt) || !rankAllows(request.kind(), rankSt)) continue;
            if (assistant.sparesBuilds() && rankSt.is(net.minecraft.world.level.block.Blocks.COBBLESTONE)) continue;   // [pa33] laid stone is somebody's build
            // Never the step of somebody's mine stairs: the nearest stone to a plot's middle was the head
            // of its own stairs, and the miner came back up to a drop it could not climb (MineStairs).
            if (com.jrpetty.mcassistant.entity.MineStairs.isFloor(assistant.level(), pos)) continue;
            // [mine7] A village's hand never cuts stone, earth, sand or gravel in the town's ground (TownDigs): a hand sent for
            // stone took it from under its own feet, in the middle of town.
            if (!com.jrpetty.mcassistant.entity.TownDigs.mayCut(assistant, request.kind(), pos)) continue;
            // Crew checks last: they cost a map lookup each, and the block
            // test above rejects all but a handful of positions.
            if (respectCrew && assistant.takenByCrew(pos)) continue;
            if (respectCrew && assistant.outsideMyShare(pos)) continue;
            // [mines] No looking through rock: an ore only where it shows (a face open to the air).
            if (request.kind().isOre() && !com.jrpetty.mcassistant.entity.OreSight.exposed(assistant.level(), pos)) continue;
            double d = assistant.gatherRank(rankSt, pos.distSqr(feet) + Math.abs(pos.getY() - feet.getY()) * 16.0);   // [pa35] liked wood first
            if (d < bestDist) {
                // [mines] ...and where it can see it from here, or saw it before (OreNotes): a ray only for a winner.
                if (request.kind().isOre() && !oreKnown(pos)) continue;
                // Last of all, and only for a candidate that would actually win:
                // this reads a few hundred blocks. A settlement's woodcutter must
                // not fell the pillars of its own houses.
                if (request.kind() == Kind.LOGS && (assistant.isSettler() || assistant.sparesBuilds()) && !looksLikeATree(pos)) continue;   // [pa33] sparesBuilds
                if (assistant.sparesBuilds() && assistant.partOfBuild(pos)) continue;   // [pa33c-2b] nor a wall with planks, glass or a door about it
                bestDist = d;
                best = pos.immutable();
            }
        }
        return best;
    }

    /** [mines] An ore it knows of: in a clear line from its eyes, or seen before and noted (OreNotes). */
    private boolean oreKnown(BlockPos pos) {
        if (assistant.level() instanceof net.minecraft.server.level.ServerLevel sl && com.jrpetty.mcassistant.entity.OreNotes.isNoted(sl, pos)) return true;
        return com.jrpetty.mcassistant.entity.OreSight.seen(assistant.level(), assistant.getEyePosition(), pos, assistant);
    }

    /**
     * A log that belongs to a tree rather than to somebody's house. Follow the
     * trunk up and look for leaves round the top of it: a tree has a crown, a
     * house's corner post has a plank roof. Without this a woodcutter sent for
     * timber pulled down the nearest logs there were, which in a village are
     * the frames of the buildings the village had just put up.
     */
    private boolean looksLikeATree(BlockPos pos) {
        return tree(assistant.level(), pos);
    }

    /**
     * [lone111] The same, for whoever asks if there is a tree to go to (AssistantEntity.resourceNearby): one log left behind by an
     * old felling was "logs near by" to a woodcutter, and nothing it could fell to its axe, and it stood by it for three days.
     */
    public static boolean tree(net.minecraft.world.level.Level level, BlockPos pos) {
        if (worked(level.getBlockState(pos)) || inAWall(level, pos)) return false;                    // [walls429]
        // [post486] Nor the bare post of an open building, with nothing but air round it: a market's posts and the beams on them, sixty-six logs,
        // went one after another to a woodcutter for the leaves of the oak beside it. (Its drawing asked last: only of what would be a tree's.)
        return crowned(level, pos) && !com.jrpetty.mcassistant.entity.TownBlocks.drawn(level, pos);
    }

    private static boolean crowned(net.minecraft.world.level.Level level, BlockPos pos) {
        if (crownOver(level, pos, false)) return true;
        // An acacia leans: the trunk goes on one across and one up, and its crown is too far over for the straight look.
        BlockPos at = pos;
        for (int i = 0; i < 12; i++) {
            BlockPos on = null;
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-1, 1, -1), at.offset(1, 1, 1))) {
                if (level.getBlockState(p).is(net.minecraft.tags.BlockTags.LOGS) && (on == null || p.distSqr(at) < on.distSqr(at))) on = p.immutable();
            }
            if (on == null) break;
            at = on;
        }
        return !at.equals(pos) && crownOver(level, at, true);
    }

    /**
     * [walls429] Timber somebody has worked: bark on every side of it, or stripped. No tree has any, only what was built. (A hunter out
     * for logs took the bark blocks out of a house in a village of villagers, one after another: a savanna tree's leaves hung over its roof.)
     */
    public static boolean worked(BlockState st) {
        if (!st.is(net.minecraft.tags.BlockTags.LOGS)) return false;
        String n = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
        return n.endsWith("_wood") || n.endsWith("_hyphae") || n.startsWith("stripped_");
    }

    /** [walls429] A log with planks, stairs, a door, a pane or worked timber hard against it: a house's post, whatever leaves hang over it. */
    static boolean inAWall(net.minecraft.world.level.Level level, BlockPos pos) {
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            BlockState by = level.getBlockState(pos.relative(d));
            if (by.isAir()) continue;
            if (by.is(net.minecraft.tags.BlockTags.PLANKS) || by.is(net.minecraft.tags.BlockTags.STAIRS) || by.is(net.minecraft.tags.BlockTags.SLABS)
                || by.is(net.minecraft.tags.BlockTags.DOORS) || by.is(net.minecraft.tags.BlockTags.IMPERMEABLE)
                || by.getBlock() instanceof net.minecraft.world.level.block.IronBarsBlock || worked(by)) return true;
        }
        return false;
    }

    private static boolean crownOver(net.minecraft.world.level.Level level, BlockPos pos, boolean wildOnly) {
        BlockPos top = pos;
        for (int i = 0; i < 40 && level.getBlockState(top.above()).is(net.minecraft.tags.BlockTags.LOGS); i++) {
            top = top.above();
        }
        for (BlockPos p : BlockPos.betweenClosed(top.offset(-3, -1, -3), top.offset(3, 3, 3))) {
            BlockState leaf = level.getBlockState(p);
            if (leaf.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock
                && !(wildOnly && leaf.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT))) {
                return true;
            }
        }
        return false;
    }
}
