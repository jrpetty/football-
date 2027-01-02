package com.jrpetty.mcassistant.entity.goal;

import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Job;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Auto-sort storage: gather every item of the same kind into ONE "home"
 * chest (the chest that already holds the most of it), so a storage room
 * ends up one-item-type-per-chest. Moves happen server-side while the
 * assistant stands in the middle of the room, a few stacks at a time.
 */
public class SortGoal extends Goal {

    private static final int RADIUS = 20;
    private static final int MOVES_PER_TICK = 4;

    private final AssistantEntity assistant;
    @Nullable private Job job;
    private final List<BlockPos> chests = new ArrayList<>();
    private final Map<String, BlockPos> homes = new HashMap<>();
    @Nullable private BlockPos center;
    private boolean sorting;
    private int moved;
    private int idleScans;
    private int stuckTicks;
    private int myGen;

    public SortGoal(AssistantEntity assistant) {
        this.assistant = assistant;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        Job j = assistant.peekJob();
        return j != null && j.type() == Job.Type.SORT && assistant.getTarget() == null;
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
        this.chests.clear();
        this.homes.clear();
        this.sorting = false;
        this.moved = 0;
        this.idleScans = 0;
        this.stuckTicks = 0;

        collectChests();
        if (chests.size() < 2) {
            // [smith486] That is for a hired hand's player: a townsperson with its stores out of reach says nothing and gets on.
            finish(assistant.isSettler() ? null : "I need at least two chests to sort — stand me near your storage room "
                + "(within ~20 blocks) with 2+ chests, then say \"sort the storage\" again.");
            return;
        }
        assignHomes();
        // Stand in the middle of the room while sorting.
        long sx = 0;
        long sz = 0;
        int sy = assistant.getBlockY();
        for (BlockPos p : chests) {
            sx += p.getX();
            sz += p.getZ();
            sy = p.getY();
        }
        this.center = new BlockPos((int) (sx / chests.size()), sy, (int) (sz / chests.size()));
        assistant.sayRoutine("Organizing " + chests.size() + " chests — one item type per chest.");
    }

    @Override
    public void stop() {
        this.job = null;
        assistant.getNavigation().stop();
    }

    private void finish(@javax.annotation.Nullable String message) {
        if (message != null) assistant.say(message);
        assistant.pollJob();
        this.job = null;
        assistant.getNavigation().stop();
    }

    /** Real storage only. A furnace, hopper, dispenser or dropper is a Container
     *  too, so sorting treated a smelter's furnace as a chest — shuffling its
     *  fuel and ore out of it, and fighting anything that refills automatically. */
    private static boolean isStorage(net.minecraft.world.level.block.entity.BlockEntity be) {
        return be instanceof Container
            && !(be instanceof net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity)
            && !(be instanceof net.minecraft.world.level.block.entity.HopperBlockEntity)
            && !(be instanceof net.minecraft.world.level.block.entity.DispenserBlockEntity);
    }

    private void collectChests() {
        // Same origin the checklist used to accept the chests, so the room it
        // was posted to is the room it actually sorts.
        BlockPos feet = assistant.stationSearchOrigin();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        // A village's storekeeper sorts the village's stores: its marked chests and barrels,
        // never a chest of a player's that happens to stand nearby — and only the STORES: not a
        // household's own chest, not a guest house's, and never a worker's production chest (the
        // field's seed is the field's), which a look round its post took in with the rest.
        if (assistant.isSettler()) {
            java.util.List<BlockPos> stores = assistant.ownerId() != null
                && assistant.level() instanceof net.minecraft.server.level.ServerLevel server
                ? com.jrpetty.mcassistant.entity.Villages.storeChests(server, assistant.ownerId()) : java.util.List.of();
            for (BlockPos p : stores) {
                if (Math.max(Math.abs(p.getX() - feet.getX()), Math.abs(p.getZ() - feet.getZ())) > RADIUS + 12) continue;
                if (seen.add(p.asLong())) chests.add(p.immutable());
            }
            return;
        }
        // Every remembered chest that's still loaded — the storage room may be a
        // few blocks past our scan radius, so don't gate remembered ones on range.
        for (BlockPos remembered : assistant.rememberedChests()) {
            if (isStorage(assistant.level().getBlockEntity(remembered))
                && assistant.inZone(remembered) && seen.add(remembered.asLong())) {
                chests.add(remembered.immutable());
            }
        }
        for (BlockPos pos : BlockPos.betweenClosed(
                feet.offset(-RADIUS, -5, -RADIUS), feet.offset(RADIUS, 5, RADIUS))) {
            if (isStorage(assistant.level().getBlockEntity(pos)) && seen.add(pos.asLong())) {
                chests.add(pos.immutable());
            }
        }
    }

    /** Each item type's home = the chest that already holds the most of it — or, for a village's
     *  storekeeper, the Village Storehouse, which is where the village keeps its goods (it never
     *  fills: it grows), so the stores round it are gathered into it rather than the other way. */
    private void assignHomes() {
        if (assistant.isSettler()) {
            for (BlockPos pos : chests) {
                if (!(assistant.level().getBlockEntity(pos) instanceof com.jrpetty.mcassistant.block.StorehouseBlockEntity store)
                        || !store.isStore()) continue;
                for (BlockPos from : chests) {
                    if (!(assistant.level().getBlockEntity(from) instanceof Container c)) continue;
                    for (int i = 0; i < c.getContainerSize(); i++) {
                        ItemStack s = c.getItem(i);
                        if (!s.isEmpty()) homes.put(keyOf(s), pos);
                    }
                }
                return;
            }
        }
        Map<String, Map<BlockPos, Integer>> tally = new HashMap<>();
        for (BlockPos pos : chests) {
            if (!(assistant.level().getBlockEntity(pos) instanceof Container c)) continue;
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (s.isEmpty()) continue;
                String key = keyOf(s);
                tally.computeIfAbsent(key, k -> new HashMap<>()).merge(pos, s.getCount(), Integer::sum);
            }
        }
        for (Map.Entry<String, Map<BlockPos, Integer>> e : tally.entrySet()) {
            BlockPos home = null;
            int best = -1;
            for (Map.Entry<BlockPos, Integer> c : e.getValue().entrySet()) {
                if (c.getValue() > best) {
                    best = c.getValue();
                    home = c.getKey();
                }
            }
            if (home != null) homes.put(e.getKey(), home);
        }
    }

    private static String keyOf(ItemStack s) {
        return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
    }

    @Override
    public void tick() {
        if (job == null || center == null) return;

        if (!sorting) {
            double d = assistant.distanceToSqr(center.getX() + 0.5, center.getY(), center.getZ() + 0.5);
            if (d > 9.0) {
                if (assistant.getNavigation().isDone()) {
                    assistant.walkToWork(center);
                }
                if (!assistant.gaining(center, d) && ++stuckTicks > 120) sorting = true; // sort from wherever we ended up
                return;
            }
            sorting = true;
        }

        if (assistant.tickCount % 5 != 0) return;
        int did = 0;
        for (int k = 0; k < MOVES_PER_TICK; k++) {
            if (doOneMove()) {
                did++;
            } else {
                break;
            }
        }
        if (did == 0) {
            // Nothing moved this pass; confirm it's really done before finishing.
            if (++idleScans >= 2) {
                for (BlockPos pos : chests) {
                    if (assistant.level().getBlockEntity(pos) instanceof Container c) {
                        assistant.rememberChest(pos, c);
                    }
                }
                finish(moved > 0 ? "Storage sorted — moved " + moved + " stacks into place."
                    : "Storage's already tidy — nothing to move.");
            }
        } else {
            idleScans = 0;
        }
    }

    /** Move one misplaced stack toward its home chest. Returns true if it moved. */
    private boolean doOneMove() {
        for (BlockPos from : chests) {
            if (!(assistant.level().getBlockEntity(from) instanceof Container src)) continue;
            for (int i = 0; i < src.getContainerSize(); i++) {
                ItemStack s = src.getItem(i);
                if (s.isEmpty()) continue;
                BlockPos home = homes.get(keyOf(s));
                if (home == null || home.equals(from)) continue;
                if (!(assistant.level().getBlockEntity(home) instanceof Container dst)) continue;
                ItemStack remaining = insertInto(dst, s.copy());
                int movedCount = s.getCount() - remaining.getCount();
                if (movedCount > 0) {
                    src.setItem(i, remaining.isEmpty() ? ItemStack.EMPTY : remaining);
                    src.setChanged();
                    dst.setChanged();
                    moved++;
                    assistant.note(AssistantEntity.Deed.CHESTS_SORTED, 1);
                    return true;
                }
            }
        }
        return false;
    }

    /** Onto the part stacks of the same first, then empty slots, never past what a slot holds (entity/Stacking). */
    private static ItemStack insertInto(Container container, ItemStack stack) {
        return com.jrpetty.mcassistant.entity.Stacking.insert(container, stack);
    }
}
