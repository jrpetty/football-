package com.jrpetty.mcassistant.entity.goal;

import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Job;
import com.jrpetty.mcassistant.entity.RecipeBook;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Crafting, driven by the game's OWN recipe database ({@link RecipeBook}). Give
 * it any item id — "iron_sword", "piston", "hopper", "chest" — and it looks up
 * the real recipe, checks it has the ingredients, walks to (or places) a table
 * when the recipe needs the 3x3 grid, and produces the item. The wood chain
 * ("planks"/"sticks") is handled generically so gathering any log works.
 *
 * Combined with tool wear and the planner, this closes the self-maintenance
 * loop and unlocks essentially the whole crafting tree.
 */
public class CraftGoal extends Goal {

    /** One resolved requirement: N stacks matching a predicate. */
    private record Step(Predicate<ItemStack> what, int count, String label) {}

    /** A resolved recipe ready to execute. */
    private record Plan(List<Step> steps, Supplier<ItemStack> output, boolean needsTable) {}

    private static final Predicate<ItemStack> LOG = s -> s.is(ItemTags.LOGS);
    private static final Predicate<ItemStack> PLANK = s -> s.is(ItemTags.PLANKS);

    /** Resolve a job's arg to an executable plan, or null if unknown/uncraftable. */
    @Nullable
    private Plan resolve(String arg) {
        // Abstract wood-chain steps: any log -> planks, any planks -> sticks.
        if (arg.equals("planks")) {
            // [organic3] Of the log's own wood, never oak out of a birch log.
            String wood = com.jrpetty.mcassistant.entity.TownWood.packWood(assistant);
            Item pl = wood == null ? null : com.jrpetty.mcassistant.entity.TownWood.planks(wood);
            Item planks = pl == null ? Items.OAK_PLANKS : pl;
            return new Plan(List.of(new Step(LOG, 1, "log")),
                () -> new ItemStack(planks, 4), false);
        }
        if (arg.equals("sticks")) {
            return new Plan(List.of(new Step(PLANK, 2, "planks")),
                () -> new ItemStack(Items.STICK, 4), false);
        }
        Item item = RecipeBook.item(arg);
        if (item == Items.AIR) return null;
        RecipeBook.Craft craft = RecipeBook.craftFor(assistant.level(), item);
        if (craft == null) return null;
        List<Step> steps = new ArrayList<>();
        for (RecipeBook.Part part : craft.parts()) {
            steps.add(new Step(s -> part.ingredient().test(s), part.count(), part.label()));
        }
        final int yield = craft.yield();
        return new Plan(steps, () -> new ItemStack(item, yield), craft.needsTable());
    }

    private final AssistantEntity assistant;
    @Nullable private Job job;
    @Nullable private Plan plan;
    private int crafted;
    private int workTicks;
    private int stuckTicks;
    @Nullable private BlockPos tablePos;
    /** [bench92] The table this hand set down itself to work at, till it has it back in its pack. */
    @Nullable private BlockPos ownTable;
    private int myGen;
    // Loop guard for auto-sourcing: when each thing was last sourced. One slot
    // was not enough — a plan that ends "gather logs, craft planks, craft
    // sticks" alternated between planks and sticks, each one clearing the
    // guard for the other, and re-queued itself every ten ticks for ever when
    // there was no tree to be had.
    private final java.util.Map<String, Integer> sourcedAt = new java.util.HashMap<>();

    /** [bench491] Benches it found no way to, each left alone until then (the same one was nearest every time, and it went for it all day); how many this making. */
    private final java.util.Map<Long, Integer> outOfReach = new java.util.HashMap<>();
    private static final int LEFT_ALONE = 6000;
    private int benchesMissed = 0;

    public CraftGoal(AssistantEntity assistant) {
        this.assistant = assistant;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        Job j = assistant.peekJob();
        return j != null && j.type() == Job.Type.CRAFT && assistant.getTarget() == null;
    }

    @Override
    public boolean canContinueToUse() {
        return job != null && assistant.getTarget() == null && assistant.taskGen() == myGen;
    }

    @Override
    public void start() {
        this.job = assistant.peekJob();
        this.myGen = assistant.taskGen();
        this.crafted = 0;
        this.workTicks = 0;
        this.stuckTicks = 0;
        this.tablePos = null;
        this.benchesMissed = 0;
        outOfReach.values().removeIf(t -> t <= assistant.tickCount);
        this.plan = job != null && job.arg() != null ? resolve(job.arg()) : null;
        if (plan == null) {
            finish("I don't know how to craft " + (job != null ? job.arg() : "that") + ".");
        }
    }

    @Override
    public void stop() {
        this.job = null;
        this.plan = null;
        assistant.getNavigation().stop();
    }

    private void finish(String message) {
        assistant.say(message);
        assistant.noteJobOutcome(crafted > 0); // clears backoff on success, cools off a dead-end
        assistant.pollJob();
        takeUpOwnTable();
        this.job = null;
        this.plan = null;
        assistant.getNavigation().stop();
    }

    /** Natural-language name for a job arg ("iron_sword" -> "iron sword"). */
    private String pretty(@Nullable String arg) {
        if (arg == null) return "that";
        if (arg.equals("planks") || arg.equals("sticks")) return arg;
        Item it = RecipeBook.item(arg);
        return it == Items.AIR ? arg : RecipeBook.words(it);
    }

    @Override
    public void tick() {
        if (job == null || plan == null) return;

        if (crafted >= job.amount()) {
            finish("Crafted " + crafted + " " + pretty(job.arg()) + ".");
            return;
        }

        // Have the materials? If not, SOURCE them ourselves (gather/smelt/craft
        // the parts) instead of giving up — so ANY craft order, however it was
        // triggered, goes and gets what it needs.
        for (Step step : plan.steps()) {
            if (assistant.countMatching(step.what()) < step.count()) {
                if (trySource()) return; // queued the parts; this craft retries after
                assistant.postMaterialNeed(step.label()); // ask the town, if in one
                finish("I can't make " + pretty(job.arg()) + " — I'm missing " + step.count() + " " + step.label()
                    + (crafted > 0 ? " (made " + crafted + " so far)" : "")
                    + ". It's not in my pack or a chest nearby, and I can't gather, mine, or hunt for it. "
                    + "Hand it to me or stock a chest.");
                return;
            }
        }

        // Table logistics for recipes that need the 3x3 grid.
        // [life28] On a town's square or street with no table near: crafted at the stores' bench, no table set down loose.
        boolean townBench = plan.needsTable() && (tablePos == null || !assistant.level().getBlockState(tablePos).is(Blocks.CRAFTING_TABLE))
            && assistant.isSettler() && com.jrpetty.mcassistant.entity.TownGround.open(assistant.level(), assistant.feetPos()) && findTable() == null;
        if (plan.needsTable() && !townBench) {
            if (tablePos == null || !assistant.level().getBlockState(tablePos).is(Blocks.CRAFTING_TABLE)) {
                tablePos = findTable();
                stuckTicks = 0;
                if (tablePos == null && !placeOwnTable()) {
                    if (sourceATable()) return;          // making one first; this craft waits behind it
                    finish("I need a crafting table for " + pretty(job.arg())
                        + " — none nearby, and I lack 4 planks to make one.");
                    return;
                }
                if (tablePos == null) return; // table just placed; re-resolve next tick
            }
            double distSq = assistant.getEyePosition().distanceToSqr(
                tablePos.getX() + 0.5, tablePos.getY() + 0.5, tablePos.getZ() + 0.5);
            assistant.getLookControl().setLookAt(
                tablePos.getX() + 0.5, tablePos.getY() + 0.5, tablePos.getZ() + 0.5);
            if (distSq > assistant.reach() * assistant.reach()) {
                if (assistant.getNavigation().isDone()) {
                    assistant.walkToWork(tablePos);
                }
                if (!assistant.gaining(tablePos, distSq) && ++stuckTicks > 140) {
                    if (assistant.isSettler() && assistant.putBeside(tablePos)) { stuckTicks = 0; return; }     // [work97] as at a chest
                    // [bench491] No way to that one: another near it, or one of its own set down, before the making is given up.
                    outOfReach.put(tablePos.asLong(), assistant.tickCount + LEFT_ALONE);
                    tablePos = null;
                    stuckTicks = 0;
                    if (++benchesMissed < 3) return;
                    finish("I couldn't reach the crafting table.");
                }
                return;
            }
        }

        // Put in the work, then produce.
        if (++workTicks < Math.max(8, assistant.pacedTicks(20, 100))) {     // [pa33g] a second at the bench, quicker with practice (its level)
            if (workTicks % 6 == 0) assistant.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            return;
        }
        workTicks = 0;
        for (Step step : plan.steps()) {
            assistant.removeMatching(step.what(), step.count());
        }
        ItemStack out = plan.output().get();
        ItemStack leftover = assistant.insertItem(out);
        if (!leftover.isEmpty()) assistant.spawnAtLocation(leftover);
        crafted++;
    }

    /**
     * Missing materials: plan how to obtain them (gather wood/ore, smelt, craft
     * the sub-parts, pull from a chest) and queue that FIRST, so this craft
     * retries once the parts exist. This is what makes every craft order
     * self-sourcing instead of a dead-end "I need X". Returns true if it queued
     * a sourcing plan. A loop guard stops it re-planning the same item forever
     * when a material genuinely can't be had.
     */
    private boolean trySource() {
        if (job == null || plan == null || crafted > 0) return false;
        String arg = job.arg();
        if (arg == null) return false;
        Integer last = sourcedAt.get(arg);
        if (last != null && assistant.tickCount - last < 600) return false;
        int yield = Math.max(1, plan.output().get().getCount());
        int wanted = Math.max(1, (job.amount() - crafted) * yield);
        com.jrpetty.mcassistant.entity.CraftPlanner.Result r =
            com.jrpetty.mcassistant.entity.CraftPlanner.plan(assistant, arg, wanted);
        if (r.jobs().isEmpty() || !r.blockers().isEmpty()) return false; // can't fully self-source
        if (sourcedAt.size() > 32) sourcedAt.clear();
        sourcedAt.put(arg, assistant.tickCount);
        assistant.pollJob(); // drop this craft — the plan re-adds a fresh craft at the end
        List<Job> js = r.jobs();
        for (int i = js.size() - 1; i >= 0; i--) assistant.enqueueFront(js.get(i));
        assistant.say("Don't have the parts for " + pretty(arg) + " — getting them first: "
            + String.join(", ", r.narration()) + ".");
        this.job = null;
        this.plan = null;
        assistant.getNavigation().stop();
        return true;
    }

    /**
     * No bench anywhere and none in the pack: make one first, then come back to this.
     * The planner that queued this craft counted the cobblestone for a furnace and never
     * asked where the three-by-three grid was to come from, so a builder with a pack of
     * stone and no bench "made a furnace" every thirty seconds for a whole game day.
     */
    private boolean sourceATable() {
        Integer last = sourcedAt.get("crafting_table");
        if (last != null && assistant.tickCount - last < 600) return false;
        com.jrpetty.mcassistant.entity.CraftPlanner.Result r =
            com.jrpetty.mcassistant.entity.CraftPlanner.plan(assistant, "crafting_table", 1);
        if (r.jobs().isEmpty() || !r.blockers().isEmpty()) return false;
        if (sourcedAt.size() > 32) sourcedAt.clear();
        sourcedAt.put("crafting_table", assistant.tickCount);
        List<Job> js = r.jobs();
        for (int i = js.size() - 1; i >= 0; i--) assistant.enqueueFront(js.get(i));
        assistant.say("No bench here — making one first: " + String.join(", ", r.narration()) + ".");
        this.job = null;
        this.plan = null;
        assistant.getNavigation().stop();
        return true;
    }

    @Nullable
    private BlockPos findTable() {
        BlockPos feet = assistant.feetPos();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(
                feet.offset(-16, -4, -16), feet.offset(16, 4, 16))) {
            if (!assistant.level().getBlockState(pos).is(Blocks.CRAFTING_TABLE)) continue;
            // (A floor up or down counts for more than as far along the ground: the bench nearest as the crow flies was the one upstairs next door.)
            double d = pos.distSqr(feet) + 8.0 * Math.max(0, Math.abs(pos.getY() - feet.getY()) - 1);
            if (d < bestDist && !(outOfReach.containsKey(pos.asLong()) && outOfReach.get(pos.asLong()) > assistant.tickCount)) {
                bestDist = d;
                best = pos.immutable();
            }
        }
        return best;
    }

    /** No table around: place a crafting table beside us — prefer a ready-made
     *  one from the pack, else build one from 4 planks. */
    private boolean placeOwnTable() {
        boolean carried = assistant.countMatching(s -> s.is(Items.CRAFTING_TABLE)) > 0;
        if (!carried && assistant.countMatching(PLANK) < 4) return false;
        BlockPos feet = assistant.feetPos();
        // The four tiles round the feet first, then anywhere close with something
        // to stand a table on. "Beside me" is often no place at all — a hand at a
        // chest, a fence, a wall, on a slope, in the crowd at the heart — and a
        // smelter that carried a table and stood in such a spot read "no crafting
        // table here and I lack four planks" for three game days, and never made
        // its furnace.
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos pos = feet.offset(dx, dy, dz);
                    if (dx == 0 && dz == 0 && dy <= 0) continue;               // where we stand
                    if (!assistant.level().getBlockState(pos).canBeReplaced()) continue;
                    if (!assistant.level().getFluidState(pos).isEmpty()) continue;
                    if (!assistant.level().getBlockState(pos.below()).isSolid()) continue;
                    if (assistant.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(pos))) continue;
                    if (com.jrpetty.mcassistant.entity.TownGround.open(assistant.level(), pos)) continue;   // [life28] never on the square or a street
                    if (com.jrpetty.mcassistant.entity.TownBlocks.atADoor(assistant.level(), pos)) continue;   // [fix78] nor before a door (the storehouse's was shut by one)
                    if (assistant.isSettler() && assistant.level() instanceof net.minecraft.server.level.ServerLevel mine
                        && com.jrpetty.mcassistant.entity.MineWorks.aWay(mine, assistant.ownerId(), pos)) continue;          // [way91] nor in the mine's ways
                    double score = pos.distSqr(feet) + Math.abs(dy) * 3.0;
                    if (score < bestScore) { bestScore = score; best = pos; }
                }
            }
        }
        if (best == null) return false;
        if (carried) assistant.removeMatching(s -> s.is(Items.CRAFTING_TABLE), 1);
        else assistant.removeMatching(PLANK, 4);
        assistant.level().setBlockAndUpdate(best, Blocks.CRAFTING_TABLE.defaultBlockState());
        ownTable = best;
        assistant.say("Setting up a crafting table here.");
        return true;
    }

    /**
     * [bench92] The last of the making done, a settler takes the table it set down back into its pack, as anybody would:
     * a town of sixty days had thirty-one of them stood about on its grass. Left for the next hand while the town has no
     * storehouse yet (the camp shares its benches), and where it has walked on from it (the tidy crew's to see to).
     */
    private void takeUpOwnTable() {
        BlockPos at = ownTable;
        if (at == null || !assistant.isSettler() || !(assistant.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        Job next = assistant.peekJob();
        if (next != null && next.type() == Job.Type.CRAFT) return;                 // more to make at it yet
        ownTable = null;
        java.util.UUID town = assistant.ownerId();
        if (town == null || !com.jrpetty.mcassistant.entity.Storehouses.stands(town)) return;
        if (at.distSqr(assistant.feetPos()) > 25 || !level.getBlockState(at).is(Blocks.CRAFTING_TABLE)
            || com.jrpetty.mcassistant.entity.PlayerBlocks.placed(level, at)
            || com.jrpetty.mcassistant.entity.Eyesores.benchInUse(level, at, assistant)) return;
        java.util.List<ItemStack> drops = net.minecraft.world.level.block.Block.getDrops(level.getBlockState(at), level, at, null);
        level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
        for (ItemStack s : drops) {
            ItemStack over = assistant.insertItem(s);
            if (!over.isEmpty()) assistant.spawnAtLocation(over);
        }
    }
}
