package com.jrpetty.mcassistant.entity.goal;

import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Job;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.Map;

/**
 * Farming, from scratch if need be. First it tends any ripe crops (harvest +
 * replant). If there's nothing to tend, it BOOTSTRAPS a farm: gathers seeds by
 * breaking grass, tills nearby dirt into farmland, and plants a plot — so a
 * companion dropped anywhere can establish renewable food with no prior farm.
 * Runs as a one-shot job ("tend the farm"), the FARMER role's idle work, and
 * the survival brain's food-security step.
 */
public class FarmGoal extends Goal {

    private static final int RANGE = 12;
    // How much gets planted in one run. This was 9 — a 3x3 patch — which read
    // as "planted a handful of seeds and stopped" on any real field. A farmer
    // with seeds and somewhere to put them should keep going.
    private static final int PLOT_TARGET = 64;

    private enum Mode { HARVEST, TILL, SEEDS, WATER }

    // Ripe crop block -> seed that replants it.
    private static final Map<Block, Item> REPLANT = Map.of(
        Blocks.WHEAT, Items.WHEAT_SEEDS,
        Blocks.CARROTS, Items.CARROT,
        Blocks.POTATOES, Items.POTATO,
        Blocks.BEETROOTS, Items.BEETROOT_SEEDS);

    // Seed we carry -> crop block it grows. Melon and pumpkin seeds plant a
    // STEM: the stem stays put for life and sets fruit on the ground beside
    // it, so those two rows of the map are planted once and harvested forever.
    private static final Map<Item, Block> PLANT = Map.of(
        Items.WHEAT_SEEDS, Blocks.WHEAT,
        Items.CARROT, Blocks.CARROTS,
        Items.POTATO, Blocks.POTATOES,
        Items.BEETROOT_SEEDS, Blocks.BEETROOTS,
        Items.MELON_SEEDS, Blocks.MELON_STEM,
        Items.PUMPKIN_SEEDS, Blocks.PUMPKIN_STEM);

    private final AssistantEntity assistant;
    private boolean active;
    private Mode mode = Mode.HARVEST;
    @Nullable private BlockPos targetPos;
    private int harvested;
    private int planted;
    private int workTicks;
    private int stuckTicks;
    private int emptyScans;
    private int myGen;
    private final java.util.Set<BlockPos> skip = new java.util.HashSet<>(); // blocks we couldn't reach
    private final java.util.Map<Item, Integer> plantedByType = new java.util.HashMap<>();

    public FarmGoal(AssistantEntity assistant) {
        this.assistant = assistant;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        Job j = assistant.peekJob();
        return j != null && j.type() == Job.Type.FARM && assistant.getTarget() == null;
    }

    @Override
    public boolean canContinueToUse() {
        return active && assistant.getTarget() == null && assistant.taskGen() == myGen;
    }

    @Override
    public void start() {
        this.myGen = assistant.taskGen();
        this.active = true;
        this.harvested = 0;
        this.planted = 0;
        this.workTicks = 0;
        this.stuckTicks = 0;
        this.emptyScans = 0;
        this.targetPos = null;
        this.mode = Mode.HARVEST;
        this.skip.clear();
        this.plantedByType.clear();
        // The hoe in hand for the whole run: the work's pace is the hoe's tier (actionPaceTicks),
        // and it was only ever put in hand to break new ground, so a farmer harvested with
        // whatever it last held (the axe from the woods, a sword from a fight) at that tool's pace.
        assistant.equipToolNamed("_hoe");
        assistant.sayRoutine("Tending the crops.");
    }

    @Override
    public void stop() {
        this.active = false;
        this.targetPos = null;
        this.runnerUp = null;
        assistant.releaseClaim();
        assistant.getNavigation().stop();
    }

    private void finish(String message) {
        assistant.say(message);
        assistant.noteJobOutcome(harvested > 0 || planted > 0);
        assistant.pollJob();
        this.active = false;
        this.targetPos = null;
        assistant.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (!active) return;

        // A field this size is never finished — something is always ripe — and a
        // run only ends when there is nothing left to pick, so the harvest never
        // left the farmer's pack: two farmers were found carrying four hundred
        // items apiece (a hundred and seventy loaves' worth of wheat between
        // them) while the village's stores stood short of food. A full pair of
        // hands ends the run; the work brain banks the load and comes back.
        if (assistant.isSettler() && harvested >= 12 && assistant.stashable() >= 40) {
            finish("Full hands — off to the chest with this.");
            return;
        }

        if (targetPos == null || !targetStillValid()) {
            pickTarget();
            workTicks = 0;
            stuckTicks = 0;
            if (targetPos == null) {
                // Nothing to do with what it is holding is not the same as
                // nothing to do. Before giving up the run, go to the chests on
                // the patch: the usual reason a farmer finds no work is that it
                // is out of seeds, and the seeds are ten blocks away. Only if
                // the chest has nothing either is the field genuinely finished.
                if (assistant.topUpKit()) {
                    pickTarget();
                    if (targetPos != null) { emptyScans = 0; return; }
                }
                if (++emptyScans >= 2) finish(summary());
                return;
            }
            emptyScans = 0;
        }

        double distSq = assistant.getEyePosition().distanceToSqr(
            targetPos.getX() + 0.5, targetPos.getY() + 0.5, targetPos.getZ() + 0.5);
        assistant.getLookControl().setLookAt(
            targetPos.getX() + 0.5, targetPos.getY() + 0.5, targetPos.getZ() + 0.5);

        if (distSq > assistant.reach() * assistant.reach()) {
            if (assistant.getNavigation().isDone() || assistant.ledAstray(targetPos)) {
                assistant.walkToWork(targetPos);
            }
            if (!assistant.gaining(targetPos, distSq) && ++stuckTicks > 100) {
                if (targetPos != null) {
                    skip.add(targetPos.immutable());        // not again this run
                    assistant.noteUnreachable(targetPos);   // nor next run either
                }
                targetPos = null;
            }
            return;
        }

        // Half a second per crop was the farm equivalent of a machine gun. Use
        // the bot's own pace: its hoe's tier (wood slowest, then stone, iron,
        // diamond; no hoe slower than any), shortened by its level at the trade
        // and the rest (workBonusPercent). Back in hand first if a fight or a
        // feed has taken its place since the run began.
        if (workTicks == 0) assistant.equipToolNamed("_hoe");
        if (assistant.ledAstray(targetPos)) assistant.getNavigation().stop();     // [work97] not walked off from under its own hoe
        // [economy] A village's farmer works its field at twice the pace of the rest of its trade's work:
        // a crop taken and the seed put back is a moment's work to a practised hand, and at three seconds a
        // crop a field of eighty was most of a farmer's day (Fields).
        int pace = assistant.isSettler() ? Math.max(6, assistant.actionPaceTicks("_hoe") / 2) : assistant.actionPaceTicks("_hoe");
        if (++workTicks < pace) {
            if (workTicks % 8 == 0) {
                assistant.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                assistant.workHit(targetPos);   // a worked farm SOUNDS worked
            }
            return;
        }
        workTicks = 0;
        BlockPos pos = targetPos;
        targetPos = null;
        BlockState was = assistant.level().getBlockState(pos), over = assistant.level().getBlockState(pos.above());
        switch (mode) {
            case HARVEST -> doHarvest(pos);
            case SEEDS -> doBreakGrass(pos);
            case TILL -> doTillAndPlant(pos);
            case WATER -> doPlaceWater(pos);
        }
        // [stand477] Nothing came of it (ground that would not hold the water, nothing it may sow there): not picked again this run. The same spot was
        // the next one chosen every time, and a farmer stood over it with a bucket till its shift was done.
        if (assistant.level().getBlockState(pos) == was && assistant.level().getBlockState(pos.above()) == over) skip.add(pos.immutable());
    }

    /** Prefer tending ripe crops; else bootstrap a plot. When bootstrapping we
     *  favour ground that's already within range of water so the crops stay
     *  hydrated; failing that, if we're carrying a water bucket we carve a
     *  contained source; otherwise we dry-farm any tillable ground. */
    private void pickTarget() {
        // Gaps first. A bare square of farmland is growth that is not happening,
        // and it stays bare until somebody plants it; a ripe crop keeps until
        // someone gets round to it. So a farmer with seeds in hand fills the
        // holes in its field before taking the harvest.
        if (hasPlantable()) {
            targetPos = findGap();
            if (targetPos != null) { mode = Mode.TILL; claim(); return; }
        }
        // The job the last scan already found, if it is still there and
        // nobody else has taken it. This is the whole of the lookahead: the
        // scan that picked the last crop also picked this one.
        if (runnerUp != null) {
            BlockPos next = runnerUp;
            runnerUp = null;
            if (!skip.contains(next) && assistant.inZone(next)
                && !assistant.takenByCrew(next)
                && isHarvestable(next, assistant.level().getBlockState(next))) {
                targetPos = next;
                mode = Mode.HARVEST;
                claim();
                return;
            }
        }
        targetPos = findMatureCrop();
        if (targetPos == null) targetPos = farRipe();
        if (targetPos != null) { mode = Mode.HARVEST; claim(); return; }
        if (planted < PLOT_TARGET && hasPlantable()) {
            BlockPos water = findWater();
            if (water != null) {
                targetPos = findTillableNear(water);
                if (targetPos != null) { mode = Mode.TILL; claim(); return; }
            }
            if (hasWaterBucket()) {
                // Water through the field, as anybody with a bucket would: the first in its middle
                // (no water on the patch at all), then each next one where it wets the most dry
                // ground. This was a level-forty skill, and every village's fields were dry but for
                // the one pond: a crop on dry farmland grows at a third of the pace.
                // A field is laid out the way anybody lays one out: a hole dug in the middle of a
                // nine-by-nine square and filled from a bucket wets the eighty squares round it (four
                // blocks every way, diagonals too, at its own level), and the next square goes
                // beside it, nine blocks over. The middle square first, then outward one by one.
                targetPos = nextCellSpot();
                if (targetPos == null && water == null) targetPos = findWaterSpot();
                if (targetPos != null) { mode = Mode.WATER; claim(); return; }
            }
            // No dry-farming fallback for a hired hand. Farmland with no water within
            // four blocks dries out and reverts to dirt when nothing grows on it, so
            // tilling it is work that undoes itself — and it left plots of bare dirt
            // all over a zone that looked like the bot had wandered off mid-job.
            // A settler tills and plants in one go, so its dry field holds (growable).
            if (assistant.isSettler()) {
                targetPos = nearest(this::isTillable);
                if (targetPos != null) { mode = Mode.TILL; claim(); return; }
            }
        }
        if (!hasPlantable()) {
            targetPos = findGrass();
            if (targetPos != null) { mode = Mode.SEEDS; claim(); return; }
        }
        targetPos = null;
        assistant.releaseClaim();
    }

    /** The runner-up from the last scan: the next thing to do, already
     *  found. Cleared as it is used or when it stops being valid. */
    @Nullable private BlockPos runnerUp;

    /** Announce the target to the crew the moment it is chosen. */
    private void claim() {
        assistant.claimTarget(targetPos);
    }

    private boolean targetStillValid() {
        if (targetPos == null) return false;
        BlockState st = assistant.level().getBlockState(targetPos);
        return switch (mode) {
            case HARVEST -> isHarvestable(targetPos, st);
            case SEEDS -> isGrass(st);
            case TILL -> isTillable(targetPos) && growable(targetPos);
            case WATER -> isTillable(targetPos);
        };
    }

    private void doHarvest(BlockPos pos) {
        BlockState state = assistant.level().getBlockState(pos);
        // Never break a crop that is not ready. The target was chosen ripe and
        // re-checked on the way, but this is the only line in the goal that can
        // destroy a growing plant, so it verifies for itself rather than
        // trusting whatever routed it here.
        if (!isHarvestable(pos, state)) {
            targetPos = null;
            return;
        }
        Block cropBlock = state.getBlock();
        if (assistant.level().destroyBlock(pos, true, assistant)) {
            harvested++;
            assistant.note(AssistantEntity.Deed.CROPS_HARVESTED, 1);
            sweepDrops(pos);
            if (notField(pos.below())) return;
            com.jrpetty.mcassistant.entity.CityTree.seedExchange(assistant, cropBlock);   // the town's Seed Exchange: one in ten, one more
            com.jrpetty.mcassistant.entity.Perks.luckyHarvest(assistant, cropBlock);      // [perks] a Lucky farmer: one in twelve, one more
            Item seed = REPLANT.get(cropBlock);
            // A farmer's Careful Harvest (FolkSkills): a seed back, one harvest in three.
            if (assistant instanceof com.jrpetty.mcassistant.entity.VillageFolkEntity folk) {
                com.jrpetty.mcassistant.entity.FolkSkills.seedBack(folk, seed);
            }
            // [supply] Sown back with what pays: now and then a crop over its share of the ground gives way to one short of it.
            Item sow = seed == null ? null : com.jrpetty.mcassistant.entity.CropPlan.sowBack(assistant, seed, this::mayGrow,
                it -> assistant.countMatching(s -> s.is(it)) > 0);
            if (sow != null && sow != seed && PLANT.containsKey(sow) && assistant.level().getBlockState(pos.below()).is(Blocks.FARMLAND)
                && assistant.removeMatching(s -> s.is(sow), 1) == 1) {
                assistant.level().setBlockAndUpdate(pos, PLANT.get(sow).defaultBlockState());
            } else
            if (seed != null && assistant.level().getBlockState(pos.below()).is(Blocks.FARMLAND)
                && assistant.removeMatching(s -> s.is(seed), 1) == 1) {
                assistant.level().setBlockAndUpdate(pos, cropBlock.defaultBlockState());
            }
            // [fields] With a copper sickle, the ripe crops round it in the same swing, sown again (FieldTools).
            harvested += com.jrpetty.mcassistant.entity.FieldTools.reap(assistant, pos);
        }
    }

    private void doBreakGrass(BlockPos pos) {
        if (assistant.level().destroyBlock(pos, true, assistant)) {
            sweepDrops(pos); // grass drops wheat seeds ~1/8 of the time
        }
    }

    private void doTillAndPlant(BlockPos pos) {
        // Till the ground into farmland, then plant the first seed we carry.
        // Tilling wears a hoe, like a player's would — so the hoe a stationed
        // farmer asks for is a real, consumable part of running the farm rather
        // than a token in its pack.
        // Never work a square whose space is water. canBeReplaced() says yes to
        // a fluid, so without this a farmer would till the bank of its own pond
        // and plant wheat straight into the source block — destroying the water
        // that was hydrating the field, which is the one block on a farm it must
        // not touch.
        if (!isPlantableSpace(pos.above())) return;

        boolean alreadyTilled = assistant.level().getBlockState(pos).is(Blocks.FARMLAND);
        if (alreadyTilled && notField(pos)) { skip.add(pos.immutable()); return; }
        if (!alreadyTilled) {
            // Only breaking new ground costs a hoe and a till. Re-setting existing
            // farmland would also wipe its moisture level, drying out the plot.
            if (assistant.equipToolNamed("_hoe")) {
                assistant.damageHeldTool();
            }
            if (!growable(pos)) { skip.add(pos.immutable()); return; }
            if (!fieldGround(pos)) { skip.add(pos.immutable()); return; }            // [doors474] a floor, a doorway, a street
            assistant.level().setBlockAndUpdate(pos, Blocks.FARMLAND.defaultBlockState());
            assistant.level().playSound(null, pos, net.minecraft.sounds.SoundEvents.HOE_TILL,
                net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.0F);
        }
        Item seed = pickSeed();
        if (seed != null && assistant.removeMatching(s -> s.is(seed), 1) == 1) {
            assistant.level().setBlockAndUpdate(pos.above(), PLANT.get(seed).defaultBlockState());
            assistant.level().playSound(null, pos.above(), net.minecraft.sounds.SoundEvents.CROP_PLANTED,
                net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.0F);
            plantedByType.merge(seed, 1, Integer::sum);
            planted++;
            assistant.note(AssistantEntity.Deed.CROPS_PLANTED, 1);
            if (planted == 1 && !alreadyTilled) assistant.sayRoutine("No farm here — starting one from scratch.");
        }
    }

    /**
     * The field mix is the STOCK mix. Half wheat seeds and half carrots in the
     * station's chests means a field that comes out half and half — the player
     * decides what gets grown by what they stock, not by map iteration order.
     *
     * <p>Picks whichever plantable type is furthest BEHIND its share: stock is
     * counted across pack and linked chests, what's been planted this run is
     * tallied per type, and the biggest deficit goes in the ground next. Only
     * types actually in the pack are candidates — the restock loop is what
     * turns chest stock into pack stock.
     */
    @Nullable
    private Item pickSeed() {
        // [supply] Once the town has a market, new ground goes to the crop furthest short of its share by what it pays.
        Item planned = com.jrpetty.mcassistant.entity.CropPlan.forNewGround(assistant, plantedByType, this::mayGrow,
            it -> assistant.countMatching(s -> s.is(it)) > 0);
        if (planned != null) return planned;
        long totalStock = 0;
        java.util.Map<Item, Integer> stock = new java.util.HashMap<>();
        for (Item type : PLANT.keySet()) {
            if (!mayGrow(type)) continue;   // above this one's rung
            int have = assistant.countStocked(s -> s.is(type));
            if (have > 0) { stock.put(type, have); totalStock += have; }
        }
        if (stock.isEmpty()) return null;
        int plantedTotal = 0;
        for (int v : plantedByType.values()) plantedTotal += v;
        Item best = null;
        double bestDeficit = -1e9;
        for (Map.Entry<Item, Integer> e : stock.entrySet()) {
            Item type = e.getKey();
            if (assistant.countMatching(s -> s.is(type)) == 0) continue;  // not in hand yet
            double share = e.getValue() / (double) totalStock;
            double done = plantedTotal == 0 ? 0.0
                : plantedByType.getOrDefault(type, 0) / (double) plantedTotal;
            double deficit = share - done;
            if (deficit > bestDeficit) { bestDeficit = deficit; best = type; }
        }
        return best;
    }

    /** Carve a 1-deep basin at farmland level and set a contained water source
     *  so the surrounding tilled plot stays hydrated; convert the bucket to empty. */
    private void doPlaceWater(BlockPos pos) {
        // [city9] Never a water hole that would run off: firm under it and on every side (CityWater).
        if (assistant.level() instanceof net.minecraft.server.level.ServerLevel sl
                && !com.jrpetty.mcassistant.entity.CityWater.holds(sl, pos, java.util.List.of())) return;
        if (assistant.isSettler() && !com.jrpetty.mcassistant.entity.TownBlocks.fieldWaterGround(assistant.level(), pos)) {   // [doors474]
            skip.add(pos.immutable());
            return;
        }
        boolean full = assistant.removeMatching(s -> s.is(Items.WATER_BUCKET), 1) == 1;
        boolean town = !full && com.jrpetty.mcassistant.entity.FieldWater.fromTheTown(assistant);   // [build5] the well's water
        if (!full && !town) return;
        assistant.level().destroyBlock(pos, false);
        assistant.level().setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
        assistant.level().playSound(null, pos, net.minecraft.sounds.SoundEvents.BUCKET_EMPTY,
            net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.0F);
        ItemStack leftover = full ? assistant.insertItem(new ItemStack(Items.BUCKET)) : ItemStack.EMPTY;   // [build5] (no bucket from nothing)
        if (!leftover.isEmpty()) {
            assistant.level().addFreshEntity(new ItemEntity(assistant.level(),
                pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, leftover));
        }
        assistant.say("Set a water source — the plot will stay watered now.");
    }

    private String summary() {
        if (harvested > 0 && planted > 0) return "Farm's tended — harvested " + harvested + ", planted " + planted + ".";
        if (harvested > 0) return "Farm's tended — harvested and replanted " + harvested + " crops.";
        if (planted > 0) return "Planted a new " + planted + "-crop plot — food on the way.";
        return "No crops to tend, and no seeds or plantable ground nearby.";
    }

    private void sweepDrops(BlockPos around) {
        for (ItemEntity drop : assistant.level().getEntitiesOfClass(
                ItemEntity.class, new AABB(around).inflate(2.5))) {
            ItemStack picked = drop.getItem().copy();
            ItemStack leftover = assistant.insertItem(drop.getItem());
            com.jrpetty.mcassistant.entity.Economy.gathered(assistant, picked, picked.getCount() - leftover.getCount());
            if (leftover.isEmpty()) { drop.discard(); assistant.popSound(); }
            else drop.setItem(leftover);
        }
    }

    private boolean hasPlantable() {
        for (Item seed : PLANT.keySet()) {
            // Rank-aware on purpose: this answers "is there ground worth
            // breaking?", and seed this one may not sow is not an answer.
            // Without the check a level-1 farmer holding nothing but carrots
            // reported itself ready, tilled the entire field, and planted not
            // one square of it — for ever, because nothing ever got sown.
            if (!mayGrow(seed)) continue;
            if (assistant.countMatching(s -> s.is(seed)) > 0) return true;
        }
        return false;
    }

    /** Squares of a field: one water source in the middle of each wets the rest (nine across). */
    public static final int CELL = 9;

    /**
     * Where the next water goes: the middle of the next nine-by-nine square of its field that has
     * none yet, the field's own middle first and then outward square by square (the squares a
     * water source's reach apart, so they fit edge to edge). Only squares wholly inside the field,
     * and only where the middle can be dug.
     */
    @Nullable
    private BlockPos nextCellSpot() {
        com.jrpetty.mcassistant.entity.WorkZone z = assistant.workZone();
        if (z == null) return null;
        BlockPos c = z.center();
        int r = z.radius();
        BlockPos best = null;
        int bestRing = Integer.MAX_VALUE;
        double bestD = Double.MAX_VALUE;
        BlockPos feet = assistant.feetPos();
        for (int i = -2; i <= 2; i++) {
            for (int j = -2; j <= 2; j++) {
                int dx = CELL * i, dz = CELL * j;
                if (Math.abs(dx) + CELL / 2 > r || Math.abs(dz) + CELL / 2 > r) continue;
                int ring = Math.max(Math.abs(i), Math.abs(j));
                if (ring > bestRing) continue;
                for (int dy = 2; dy >= -3; dy--) {
                    BlockPos p = c.offset(dx, dy, dz);
                    BlockState st = assistant.level().getBlockState(p);
                    if (st.getFluidState().is(net.minecraft.tags.FluidTags.WATER)) break;   // this square has its water
                    if (!isTillable(p)) continue;
                    if (skip.contains(p)) break;                                            // [stand477] tried, and it would not hold water
                    if (hydrated(p)) break;                                                 // wet from a pond already
                    double d = p.distSqr(feet);
                    if (ring < bestRing || d < bestD) { best = p.immutable(); bestRing = ring; bestD = d; }
                    break;
                }
            }
        }
        return best;
    }

    private boolean hasWaterBucket() {
        return assistant.countMatching(s -> s.is(Items.WATER_BUCKET)) > 0
            || com.jrpetty.mcassistant.entity.FieldWater.fromTheTown(assistant);   // [build5] a town's farmer: the well's water
    }

    /** Farmland is hydrated by water within 4 blocks horizontally and no more
     *  than one level above — mirror that when choosing where to till. */
    /** The farm IS the hydrated squares: inside the 4-block reach of SOME
     *  water source (same level or one above), and nowhere else. Every till
     *  and plant asks this at the moment it acts, so no farmland is ever
     *  made — or seeded — outside a real water source's 9x9. */
    private boolean hydrated(BlockPos farm) {
        BlockPos.MutableBlockPos c = new BlockPos.MutableBlockPos();
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                for (int dy = 0; dy <= 1; dy++) {
                    c.set(farm.getX() + dx, farm.getY() + dy, farm.getZ() + dz);
                    // Vanilla's own farmland test is on the FLUID, not the
                    // block: water held in a waterlogged slab, stair or fence
                    // keeps farmland wet, and testing for the water BLOCK
                    // missed every one of them — the farmer refused ground the
                    // game considers perfectly hydrated.
                    if (assistant.level().getFluidState(c)
                            .is(net.minecraft.tags.FluidTags.WATER)) return true;
                }
            }
        }
        return false;
    }

    private static boolean isMatureCrop(BlockState state) {
        return state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state);
    }

    /** The farm ladder: wheat from day one, roots at 10, beetroot at 20,
     *  stems and cane at 30. What can't be grown yet also isn't planted. */
    private boolean mayGrow(Item seed) {
        int lvl = assistant.veteranLevel();
        if (seed == Items.WHEAT_SEEDS) return true;
        // A settlement's farmers are not working their way up a ladder: the
        // village's larder is the point, and a carrot is worth six ears of wheat.
        if (seed == Items.CARROT || seed == Items.POTATO) return lvl >= 10 || assistant.isSettler();
        if (seed == Items.BEETROOT_SEEDS) return lvl >= 20 || assistant.isSettler();
        // A village's farmer plants the melon and pumpkin seed it brought (Trades.kit): the café
        // and the brewer want them, and nobody else in the village has any.
        return lvl >= 30 || assistant.isSettler();   // melon and pumpkin stems
    }

    // There is deliberately no rank gate on HARVESTING. Rank gates husbandry,
    // not labour: sowing and running a rotation is the skill, picking what is
    // already ripe is not. Gating the sickle too was a progression DEADLOCK —
    // a fresh farmer put on a carrot field could not harvest it (rank), could
    // not sow it (rank), therefore earned nothing at all, and so could never
    // reach the rank that would have let it work. It stood in a full field
    // for ever. It now picks the carrots and cannot replace them, which is
    // exactly what "cannot run a carrot farm yet" should feel like, and it
    // earns its way to level 10 doing it.

    /** Everything worth cutting: a ripe crop; a melon or pumpkin FRUIT (the
     *  stem that grew it is never touched, so it just sets another); and
     *  sugar cane standing on more cane — cutting above the root drops the
     *  whole top and the root regrows it, no replanting ever. */
    private boolean isHarvestable(BlockPos pos, BlockState st) {
        if (isMatureCrop(st)) return true;
        if (st.is(Blocks.MELON) || st.is(Blocks.PUMPKIN)) return true;
        return st.is(Blocks.SUGAR_CANE)
            && assistant.level().getBlockState(pos.below()).is(Blocks.SUGAR_CANE);
    }

    private static boolean isGrass(BlockState state) {
        return state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS)
            || state.is(Blocks.FERN) || state.is(Blocks.LARGE_FERN);
    }

    /** Ground we can plant on: dirt/grass we'd till first, and — crucially —
     *  farmland that is ALREADY tilled but bare. Leaving farmland out meant a
     *  bot handed a real, finished player farm found "nothing plantable" and
     *  idled forever, and any square harvested while the seed stock happened to
     *  be empty became dead ground nothing could ever re-seed. */
    /**
     * Somewhere a crop can actually go: air, or something a plant may replace —
     * but never a fluid. Vanilla's canBeReplaced() returns TRUE for water, so
     * every "is this space free?" test in a farm goal reads a pond as free
     * ground unless it is told otherwise.
     */
    private boolean isPlantableSpace(BlockPos pos) {
        BlockState st = assistant.level().getBlockState(pos);
        return st.canBeReplaced() && st.getFluidState().isEmpty();
    }

    private boolean isTillable(BlockPos pos) {
        BlockState g = assistant.level().getBlockState(pos);
        if (!(g.is(Blocks.DIRT) || g.is(Blocks.GRASS_BLOCK) || g.is(Blocks.COARSE_DIRT)
              || g.is(Blocks.FARMLAND))) return false;
        // [fixes14] New ground only where the town walks to (a block up or down from the next: the field stepped down a
        // slope in terraces), never the top of a bank the farmer jumped down from and the town cannot reach.
        if (!g.is(Blocks.FARMLAND) && assistant instanceof com.jrpetty.mcassistant.entity.VillageFolkEntity f && f.ownerId() != null) {
            com.jrpetty.mcassistant.entity.Reach walk = com.jrpetty.mcassistant.entity.Reach.last(f.ownerId());
            if (walk != null && walk.covers(pos.getX(), pos.getZ()) && !walk.reaches(pos.getX(), pos.getZ(), 0)) return false;
        }
        return isPlantableSpace(pos.above());
    }

    @Nullable
    private BlockPos findMatureCrop() {
        return nearest(pos -> isHarvestable(pos, assistant.level().getBlockState(pos)));
    }

    /** When it last looked over the whole of its field for something ripe. */
    private int lookedOver = -200;

    /**
     * [work97] Nothing ripe within a dozen blocks of its feet: the rest of its field looked over, once in five seconds. A grown
     * hand's field is twenty-seven blocks across, and from one side of it the rows down the other were never seen: they stood
     * ripe while it broke new ground at its feet, or went home with "nothing ready".
     */
    @Nullable
    private BlockPos farRipe() {
        com.jrpetty.mcassistant.entity.WorkZone zone = assistant.workZone();
        if (zone == null || zone.radius() <= RANGE / 2 || assistant.tickCount - lookedOver < 100 && assistant.tickCount >= lookedOver) return null;
        lookedOver = assistant.tickCount;
        BlockPos c = zone.center();
        int r = Math.min(zone.radius(), 16);
        BlockPos feet = assistant.feetPos(), best = null;
        if (Math.max(Math.abs(feet.getX() - c.getX()), Math.abs(feet.getZ() - c.getZ())) > r + RANGE) return null;   // not at its field yet
        double bestDist = Double.MAX_VALUE;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int x = c.getX() + dx, z = c.getZ() + dz;
                if (Math.max(Math.abs(x - feet.getX()), Math.abs(z - feet.getZ())) <= RANGE) continue;               // seen already
                if (assistant.level().getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                for (int dy = -3; dy <= 3; dy++) {
                    p.set(x, c.getY() + dy, z);
                    if (!isHarvestable(p, assistant.level().getBlockState(p))) continue;
                    double d = p.distSqr(feet);
                    if (d >= bestDist || skip.contains(p) || assistant.isUnreachable(p) || !assistant.inZone(p)
                        || assistant.takenByCrew(p) || assistant.outsideMyShare(p)) continue;
                    bestDist = d;
                    best = p.immutable();
                }
            }
        }
        return best;
    }

    @Nullable
    private BlockPos findGrass() {
        return nearest(pos -> isGrass(assistant.level().getBlockState(pos)));
    }

    /** A hole in an existing field: farmland already broken, nothing growing on
     *  it, and close enough to water to stay wet. Distinct from tilling new
     *  ground — this is finishing a field rather than starting one. */
    @Nullable
    private BlockPos findGap() {
        return nearest(pos -> assistant.level().getBlockState(pos).is(Blocks.FARMLAND)
            && isPlantableSpace(pos.above())
            && growable(pos));
    }

    /**
     * Will a crop grow here? Within reach of water, always. A settlement's farmer also
     * farms dry ground: a crop grows on dry farmland (about a third as fast), and
     * farmland with a crop on it never dries back to dirt — it is EMPTY dry farmland
     * that reverts, and this tills and plants in one go. A village whose farmers would
     * only till beside water had fields of six crops on a plains map and starved: the
     * stores held eight food for sixteen game days and the village never grew again.
     */
    private boolean growable(BlockPos farm) {
        return hydrated(farm) || assistant.isSettler();
    }

    /** [doors474] A town's farmer breaks no new ground indoors, before a door or on a street. */
    /**
     * [street481] A furrow ploughed where no field is to be (across a street, a doorway, a floor) before the farmers asked: reaped this once and given back,
     * plain earth, for the street's own hands. (They asked only of new ground. The old rows over a city's ring street were sown again with every harvest,
     * its paving never laid, and the cafe beside it had a field for a doorstep.) A player's own stays.
     */
    private boolean notField(BlockPos ground) {
        if (fieldGround(ground) || !assistant.level().getBlockState(ground).is(Blocks.FARMLAND)
            || assistant.level() instanceof net.minecraft.server.level.ServerLevel sl && com.jrpetty.mcassistant.entity.PlayerBlocks.placed(sl, ground)) return false;
        assistant.level().setBlockAndUpdate(ground, Blocks.DIRT.defaultBlockState());
        return true;
    }

    /** Tests: this crop reaped by this hand now, as it would at work. */
    public void reapForTests(BlockPos crop) { doHarvest(crop); }

    private boolean fieldGround(BlockPos pos) {
        return !assistant.isSettler() || com.jrpetty.mcassistant.entity.TownBlocks.fieldGround(assistant.level(), pos);
    }

    @Nullable
    private BlockPos findTillableNear(BlockPos water) {
        return nearest(pos -> isTillable(pos) && hydrated(pos));
    }

    @Nullable
    private BlockPos findWater() {
        // Never crew-filtered. Water is not WORK — it is the gate that decides
        // whether tilling is possible at all, and a farmer whose band happens
        // to hold no pond would otherwise be unable to till anywhere.
        return nearest(pos -> assistant.level().getBlockState(pos).is(Blocks.WATER), false);
    }

    /** A dirt block whose neighbours are also tillable — a good centre for a
     *  hand-placed water source. */
    @Nullable
    private BlockPos findWaterSpot() {
        return nearest(pos -> isTillable(pos)
            && isTillable(pos.north()) && isTillable(pos.south())
            && isTillable(pos.east()) && isTillable(pos.west()));
    }

    @Nullable
    private BlockPos nearest(java.util.function.Predicate<BlockPos> match) {
        BlockPos hit = nearest(match, true);
        // If the crew filters are the only reason nothing was found, take the
        // work anyway: a farmer standing in a ripe field because a crewmate
        // claimed the one square it looked at is exactly the stall this was
        // meant to prevent.
        return hit != null ? hit : nearest(match, false);
    }

    private BlockPos nearest(java.util.function.Predicate<BlockPos> match, boolean respectCrew) {
        // Spiral outward from the feet, ring by ring, and stop at the first
        // ring with a hit. The old scan tested every position in the whole
        // box for every question asked of it — thousands of block reads to
        // find a crop that was usually two steps away. Worst case (nothing
        // anywhere) costs the same as before; the common case costs a ring.
        BlockPos feet = assistant.feetPos();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BlockPos second = null;
        double secondDist = Double.MAX_VALUE;
        for (int r = 0; r <= RANGE; r++) {
            BlockPos best = null;
            double bestDist = Double.MAX_VALUE;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue; // ring only
                    for (int dy = -3; dy <= 3; dy++) {
                        cursor.setWithOffset(feet, dx, dy, dz);
                        if (skip.contains(cursor)) continue;            // this run's failures
                        if (assistant.isUnreachable(cursor)) continue;  // remembered failures
                        if (!assistant.inZone(cursor)) continue;
                        if (!match.test(cursor)) continue;
                        if (respectCrew && assistant.takenByCrew(cursor)) continue;
                        if (respectCrew && assistant.outsideMyShare(cursor)) continue;
                        // Level ground first: a crop twenty blocks up a hill
                        // is not "as near" as one across the field, whatever
                        // the straight line says. A block of climb costs about
                        // four of walking.
                        double d = cursor.distSqr(feet)
                            + Math.abs(cursor.getY() - feet.getY()) * 16.0;
                        if (d < bestDist) {
                            second = best;              // the next job, found free
                            secondDist = bestDist;      // ...and its real distance
                            bestDist = d;
                            best = cursor.immutable();
                        } else if (d < secondDist) {
                            secondDist = d;
                            second = cursor.immutable();
                        }
                    }
                }
            }
            if (best != null) {
                // Lookahead: this scan already saw the runner-up, so the next
                // pick costs nothing at all — no think-pause between actions.
                runnerUp = second;
                return best;
            }
        }
        return null;
    }
}
