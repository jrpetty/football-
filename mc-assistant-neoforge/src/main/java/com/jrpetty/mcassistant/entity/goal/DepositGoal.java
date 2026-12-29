package com.jrpetty.mcassistant.entity.goal;

import com.jrpetty.mcassistant.entity.AssistantEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * Deposit: walk to the nearest chest/barrel within 16 blocks and move the
 * assistant's whole inventory into it (skipping nothing — its kit lives in
 * its equipment slots, not the backpack).
 */
public class DepositGoal extends Goal {
    private static final int SEARCH_RADIUS = 16;

    private final AssistantEntity assistant;
    private boolean active;
    @Nullable private BlockPos chestPos;
    private boolean fixedTarget;   // the destination was named, not guessed
    private int stuckTicks;
    private int stashStartTick = -1;   // when it started loading this chest
    private double bestDistSq = Double.MAX_VALUE;
    private int hops;              // full chests tried this run
    /** Set when the destination is a supply route: only what it asked for goes. */
    @Nullable private java.util.function.Predicate<ItemStack> routeOnly;
    private int myGen;

    public DepositGoal(AssistantEntity assistant) {
        this.assistant = assistant;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    private static boolean isDeposit(com.jrpetty.mcassistant.entity.Job j) {
        return j != null && j.type() == com.jrpetty.mcassistant.entity.Job.Type.DEPOSIT;
    }

    @Override
    public boolean canUse() {
        return isDeposit(assistant.peekJob()) && assistant.getTarget() == null
            && !assistant.heldByAnother();                    // [0.381.0] its pack waits: the quarry's man was walked off its cart to put things by
    }

    @Override
    public boolean canContinueToUse() {
        return active && assistant.getTarget() == null && assistant.taskGen() == myGen && !assistant.heldByAnother();
    }

    /**
     * Every tick, not every other: a goal the game ticks only on alternate ticks, and only on the odd
     * ones or the even ones as its folk's number falls, never sees a {@code tickCount % 10 == 0}
     * when it is odd — half the village's smelters stood at their furnaces all day and lit none.
     */
    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        this.myGen = assistant.taskGen();
        this.active = true;
        this.stuckTicks = 0;
        this.hops = 0;
        this.routeOnly = null;
        this.bestDistSq = Double.MAX_VALUE;
        if (assistant.stashable() == 0) {
            // Nothing above what this hand keeps for its own work. Not a dry
            // run, not a full chest — just no errand, so it must not back the
            // trade off or walk anywhere to find that out.
            finishNothing();
            return;
        }
        // A town-work deposit names its depot. Otherwise: does a crewmate
        // actually need what we are carrying? Ore belongs in the smelter's
        // chest and wheat where the rancher can reach it, not in whichever
        // chest happens to be closest to where we finished working.
        BlockPos targeted = targetedChest();
        // The chest the player linked by hand outranks the automatic routing:
        // an explicit "this bot uses this chest" is not a suggestion. Except
        // for a hauler — its linked chest is the PICKUP chest, and delivering
        // cargo back into the chest it just loaded from is a forever-loop.
        if (targeted == null
            && assistant.stationTask() != AssistantEntity.StationTask.HAUL) {
            targeted = assistant.usablePreferredChest();
        }
        if (targeted == null) {
            com.jrpetty.mcassistant.entity.Supply.Route route =
                com.jrpetty.mcassistant.entity.Supply.routeFor(assistant);
            if (route != null) {
                targeted = route.chest();
                routeOnly = route.only();
                assistant.sayRoutine("Running this load over to where it's wanted.");
            }
        }
        // A destination somebody CHOSE — a hauler's delivery chest, the town
        // depot, a supply route, the hand-linked chest — is not a guess to be
        // improved on. Only a nearest-chest guess may be re-aimed en route.
        this.fixedTarget = targeted != null;
        this.chestPos = targeted != null ? targeted : findChest();
        if (chestPos == null && assistant.usesVillageStores()) {
            // A village's hand with nowhere near to bank: the village's stores, not any
            // chest it happens to remember (which may be a player's).
            com.jrpetty.mcassistant.entity.Job depot = assistant.villageDepositJob();
            if (depot != null) this.chestPos = targetedChestOf(depot);
        }
        if (chestPos == null && !assistant.isSettler()) {
            // No chest here — but maybe we remember one (home base, the depot).
            this.chestPos = assistant.nearestRememberedChest(160);
            if (chestPos != null) {
                assistant.say("No chest nearby — heading to the one I remember.");
            }
        }
        if (chestPos == null) {
            finish("No chest or barrel within " + SEARCH_RADIUS + " blocks, and I don't remember one.");
        }
    }

    @Override
    public void stop() {
        this.active = false;
        this.chestPos = null;
        this.routeOnly = null;
        this.fixedTarget = false;
        this.stashStartTick = -1;
        assistant.getNavigation().stop();
    }

    private void finish(String message) { finish(message, false); }

    /** The run had nothing to do: drop it, touch nothing else. */
    private void finishNothing() {
        assistant.pollJob();
        this.active = false;
        this.chestPos = null;
        this.stashStartTick = -1;
        assistant.getNavigation().stop();
    }

    /** End the job without narrating it — routine stashing is not news. */
    private void finishQuiet(boolean productive) {
        assistant.noteJobOutcome(productive);
        assistant.pollJob();
        this.active = false;
        this.chestPos = null;
        this.stashStartTick = -1;
        assistant.getNavigation().stop();
    }

    /** Job finished (or couldn't run) — drop it from the queue and move on.
     *  productive=false cools off the idle brain so a no-chest/full-chest deposit
     *  doesn't get re-attempted every idle cycle. */
    private void finish(String message, boolean productive) {
        assistant.say(message);
        assistant.noteJobOutcome(productive);
        assistant.pollJob();
        this.active = false;
        this.chestPos = null;
        this.stashStartTick = -1;
        assistant.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (!active || chestPos == null) return;

        // Player-parity reach: use a chest from 4.5 blocks, like a player would.
        double distSq = assistant.getEyePosition().distanceToSqr(
            chestPos.getX() + 0.5, chestPos.getY() + 0.5, chestPos.getZ() + 0.5);
        assistant.getLookControl().setLookAt(
            chestPos.getX() + 0.5, chestPos.getY() + 0.5, chestPos.getZ() + 0.5);

        if (distSq > assistant.reach() * assistant.reach()) {
            if (assistant.getNavigation().isDone()) {
                BlockPos walkTo = com.jrpetty.mcassistant.block.StorehouseBlock.approach(assistant.level(), chestPos);
                assistant.getNavigation().moveTo(
                    walkTo.getX() + 0.5, walkTo.getY(), walkTo.getZ() + 0.5, 1.1D);
            }
            // Passing a nearer chest with room? Use that one. A load carried
            // across the base to a remembered chest, past an empty one on the
            // way, is a walk nobody needed to make. Only switches for a chest
            // at least twice as close, so it cannot dither between two.
            if (!fixedTarget && assistant.tickCount % 20 == 0) {
                BlockPos nearer = assistant.nextChestWithRoom(chestPos);
                if (nearer != null && nearer.distSqr(assistant.blockPosition()) * 2.0 < distSq) {
                    chestPos = nearer;
                    bestDistSq = Double.MAX_VALUE;   // fresh walk, fresh watchdog
                    stuckTicks = 0;
                    // Drop the old path too: without this the bot walks on to
                    // where it was going while the watchdog measures somewhere
                    // else entirely.
                    assistant.getNavigation().stop();
                    assistant.sayRoutine("Chest on the way — banking here instead.");
                    return;
                }
            }
            // Progress-based watchdog: long walks to a remembered chest are
            // fine; standing still without getting closer is not.
            if (distSq < bestDistSq - 1.0) {
                bestDistSq = distSq;
                stuckTicks = 0;
            } else if (++stuckTicks > 600) {                         // fifteen seconds (ticked every tick)
                if (assistant.isSettler() && assistant.putBeside(chestPos)) {
                    stuckTicks = 0;
                    bestDistSq = Double.MAX_VALUE;
                    return;
                }
                finish("I couldn't reach the chest.");
            }
            return;
        }

        BlockEntity be = assistant.level().getBlockEntity(chestPos);
        if (!(be instanceof Container container)) {
            finish("The chest is gone.");
            return;
        }

        // Loading a chest takes a moment, like it would for anyone. The bot has
        // arrived and is stood at it; this is the pause where the work visibly
        // happens, instead of a pack emptying itself in a single tick. Timed
        // from arrival rather than off a shared cooldown, so the FIRST stash
        // takes its two seconds too and not just the ones after it.
        if (stashStartTick < 0) stashStartTick = assistant.tickCount;
        assistant.getLookControl().setLookAt(
            chestPos.getX() + 0.5, chestPos.getY() + 0.5, chestPos.getZ() + 0.5);
        int spent = assistant.tickCount - stashStartTick;
        if (spent < 40) {
            if (spent % 10 == 0) assistant.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            return;
        }

        int moved = 0;
        // What went into the Village Storehouse, for its books (Storekeeping).
        java.util.List<ItemStack> booked = new java.util.ArrayList<>();
        // [workitems] Its ore sack's load and its crates' first: unpacked into the chest, the sack and the crates kept.
        if (routeOnly == null) moved += com.jrpetty.mcassistant.entity.WorkTools.unpackInto(assistant, container, booked);
        var items = assistant.getInventoryItems();
        // Station reserve: a stationed farmer keeps its seed stock, a stationed
        // lumberjack its saplings — only the surplus above the reserve is stashed.
        java.util.Map<net.minecraft.world.item.Item, Integer> kept = new java.util.HashMap<>();
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = items.get(i);
            if (stack.isEmpty()) continue;
            if (routeOnly != null && !routeOnly.test(stack)) continue;   // not what they asked for
            if (com.jrpetty.mcassistant.entity.Homes.isKeepsake(stack)) continue;   // [0.383.0] its own, however many of the kind it has by it
            int keep = 0;
            int reserve = assistant.depositReserve(stack);
            if (reserve > 0) {
                int already = kept.getOrDefault(stack.getItem(), 0);
                keep = Math.max(0, Math.min(stack.getCount(), reserve - already));
                kept.put(stack.getItem(), already + keep);
                if (keep >= stack.getCount()) continue; // whole stack is reserve
            }
            ItemStack toMove = stack.copyWithCount(stack.getCount() - keep);
            ItemStack leftover = insertInto(container, toMove);
            int stashed = toMove.getCount() - leftover.getCount();
            moved += stashed;
            if (stashed > 0) booked.add(stack.copyWithCount(stashed));
            // Tally it for the daily production report / crew roster.
            assistant.noteProduced(stack.getItem(), stashed);
            if (stashed > 0 && assistant instanceof com.jrpetty.mcassistant.entity.VillageFolkEntity vf) {
                com.jrpetty.mcassistant.entity.MarketMaker.deposited(vf, stack, stashed);   // [econ-1a] a hand-back refunded at what was paid
                com.jrpetty.mcassistant.entity.Economy.produced(vf, stack.copyWithCount(stashed));   // the village's output
            }
            int remain = keep + leftover.getCount();
            items.set(i, remain == 0 ? ItemStack.EMPTY : stack.copyWithCount(remain));
        }
        container.setChanged();
        assistant.rememberChest(chestPos, container); // storage memory: learn what's where
        // Into the storehouse: in its books, to who brought it (a courier's load is a delivery).
        if (moved > 0 && container instanceof com.jrpetty.mcassistant.block.StorehouseBlockEntity
                && assistant.ownerId() != null && assistant.usesVillageStores()
                && assistant.level() instanceof net.minecraft.server.level.ServerLevel books) {
            com.jrpetty.mcassistant.entity.Storekeeping.bookIn(books, assistant.ownerId(), assistant.displayNameCap(), booked,
                assistant.stationTask() == AssistantEntity.StationTask.HAUL);
        }
        if (moved > 0) {
            assistant.noteStashed();
            // Work that was never once written down: the career tally (and,
            // since b101, the whole trade ladder) reads from these.
            assistant.note(AssistantEntity.Deed.ITEMS_STASHED, moved);
            if (assistant.stationTask() == AssistantEntity.StationTask.HAUL) {
                assistant.note(AssistantEntity.Deed.LOADS_HAULED, 1);
            }
            assistant.sayRoutine("Stashed " + moved + " items.");
            finishQuiet(true);
            return;
        }
        // Nothing moved because there was nothing to move (all of it is kit),
        // not because the chest was full: go home rather than trying another
        // chest, and another, and another. With two chests that each had a
        // free slot this bounced between them for ever.
        if (assistant.stashable() == 0) {
            finishNothing();
            return;
        }
        // A full chest is not a full STATION: walk to the next linked chest
        // with room and take the loading pause again, instead of writing the
        // whole deposit off for five minutes.
        BlockPos next = assistant.nextChestWithRoom(chestPos);
        if (next != null && ++hops <= 4) {
            assistant.sayRoutine("That chest is full — using the next one.");
            chestPos = next;
            stashStartTick = -1;
            return;
        }
        assistant.noteDepositBlocked();
        finish("That chest is full.", false);
    }

    /** Onto the part stacks of the same first, then into empty slots (entity/Stacking): this put a
     *  load into the first empty slot it came to, before a half stack of the same further along. */
    private static ItemStack insertInto(Container container, ItemStack stack) {
        return com.jrpetty.mcassistant.entity.Stacking.insert(container, stack);
    }

    /** The specific depot named by a town-work deposit job ("x y z"), or null. */
    @Nullable
    private BlockPos targetedChest() {
        return targetedChestOf(assistant.peekJob());
    }

    @Nullable
    private static BlockPos targetedChestOf(@Nullable com.jrpetty.mcassistant.entity.Job j) {
        if (j == null || j.arg() == null) return null;
        String[] p = j.arg().split(" ");
        if (p.length != 3) return null;
        try {
            return new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Nullable
    private BlockPos findChest() {
        BlockPos feet = assistant.feetPos();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        // The chests this hand is LINKED to come first. This looked only sixteen
        // blocks and four up-and-down from where the hand happened to be
        // standing, and a hillside miner is routinely ten blocks above the
        // chest it set down at the foot of its hill: "no chest within sixteen
        // blocks" every time, a deposit that failed, a backoff, and another
        // deposit — for days, with a pack full of cobblestone and ore.
        for (com.jrpetty.mcassistant.entity.ZoneChests.Found found : assistant.linkedChests()) {
            if (!found.stillThere()) continue;
            if (!com.jrpetty.mcassistant.entity.ZoneChests.isStashable(found)) continue;
            double d = found.pos().distSqr(feet);
            if (d < bestDist) {
                bestDist = d;
                best = found.pos();
            }
        }
        if (best != null) return best;
        for (com.jrpetty.mcassistant.entity.ZoneChests.Found found
                : com.jrpetty.mcassistant.entity.ZoneChests.around(
                    assistant.level(), feet, SEARCH_RADIUS, 4)) {
            if (!found.stillThere()) continue;
            if (!com.jrpetty.mcassistant.entity.ZoneChests.isStashable(found)) continue;
            double d = found.pos().distSqr(feet);
            if (d < bestDist) {
                bestDist = d;
                best = found.pos();
            }
        }
        return best;
    }
}
