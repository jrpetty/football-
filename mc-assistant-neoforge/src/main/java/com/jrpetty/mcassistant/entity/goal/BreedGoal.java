package com.jrpetty.mcassistant.entity.goal;

import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Job;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Predicate;

/**
 * Husbandry: "breed the cows" — feeds pairs of adult animals their breeding
 * food from the pack (wheat for cows/sheep, carrots/potatoes for pigs, seeds
 * for chickens, carrots for rabbits) so the herd regrows. Hunt + breed =
 * a ranch instead of an extinction event.
 */
public class BreedGoal extends Goal {

    private record Species(Class<? extends Animal> type, Predicate<ItemStack> food, String label) {}

    private static final List<Species> SPECIES = List.of(
        // Sheep first: their wool is the village's beds, and a pen that bred its cows first
        // never had the wheat left over for the sheep.
        new Species(Sheep.class, s -> s.is(Items.WHEAT), "sheep"),
        new Species(Cow.class, s -> s.is(Items.WHEAT), "cows"),
        new Species(Pig.class, s -> s.is(Items.CARROT) || s.is(Items.POTATO) || s.is(Items.BEETROOT), "pigs"),
        new Species(Chicken.class, s -> s.is(Items.WHEAT_SEEDS) || s.is(Items.BEETROOT_SEEDS)
            || s.is(Items.MELON_SEEDS) || s.is(Items.PUMPKIN_SEEDS), "chickens"),
        new Species(Rabbit.class, s -> s.is(Items.CARROT) || s.is(Items.DANDELION), "rabbits"));

    /** The stockman's rung: below level 20 the pens hold cows and sheep only. */
    private boolean rankKeeps(Species sp) {
        return assistant.veteranLevel() >= 20
            || sp.type() == Cow.class || sp.type() == Sheep.class;
    }

    private final AssistantEntity assistant;
    @Nullable private Job job;
    @Nullable private Animal first;
    @Nullable private Animal second;
    private int pairsBred;
    private int stuckTicks;
    private int jobTicks; // hard budget: an unreachable animal must not freeze the station
    private int myGen;

    public BreedGoal(AssistantEntity assistant) {
        this.assistant = assistant;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        Job j = assistant.peekJob();
        return j != null && j.type() == Job.Type.BREED && assistant.getTarget() == null;
    }

    @Override
    public boolean canContinueToUse() {
        return job != null && assistant.getTarget() == null
            && assistant.taskGen() == myGen && assistant.peekJob() == job;
    }

    @Override
    public void start() {
        this.jobTicks = 0;
        this.job = assistant.peekJob();
        this.myGen = assistant.taskGen();
        this.pairsBred = 0;
        this.stuckTicks = 0;
        this.first = null;
        this.second = null;
    }

    @Override
    public void stop() {
        putAwayFeed();
        this.job = null;
        this.first = null;
        this.second = null;
        assistant.getNavigation().stop();
    }

    /** What it held before it held out the feed. */
    @Nullable private ItemStack heldBefore;

    private void putAwayFeed() {
        if (heldBefore == null) return;
        boolean feed = false;
        for (Species sp : SPECIES) if (sp.food().test(assistant.getMainHandItem())) feed = true;
        if (feed) assistant.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, heldBefore);
        heldBefore = null;
    }

    private void finish(String message) {
        putAwayFeed();
        assistant.say(message);
        assistant.noteJobOutcome(pairsBred > 0);
        assistant.pollJob();
        this.job = null;
        this.first = null;
        this.second = null;
        assistant.getNavigation().stop();
    }

    @Nullable
    private Species speciesFor(@Nullable String word) {
        if (word == null) return null;
        String w = word.endsWith("s") && !word.equals("sheep") ? word.substring(0, word.length() - 1) : word;
        for (Species sp : SPECIES) {
            if (!rankKeeps(sp)) continue;
            if (sp.label().startsWith(w)) return sp;
        }
        return null;
    }

    private boolean breedable(Animal a, Species sp) {
        return sp.type().isInstance(a) && a.isAlive() && !a.isBaby()
            && a.getAge() == 0 && !a.isInLove();
    }

    @Override
    public void tick() {
        // A job that cannot make progress must end, not spin: the station
        // brain only runs again once the queue is empty.
        if (++jobTicks > 1200) { finish("Giving up on breeding for now."); return; }
        if (job == null) return;

        if (pairsBred >= job.amount()) {
            finish("Bred " + pairsBred + " pair" + (pairsBred == 1 ? "" : "s") + " — babies incoming.");
            return;
        }

        if (first == null || second == null
            || !first.isAlive() || !second.isAlive()
            || first.isInLove() && second.isInLove()) {
            if (first != null && second != null && first.isInLove() && second.isInLove()) {
                pairsBred++; // that pair is handled
                assistant.note(AssistantEntity.Deed.ANIMALS_BRED, 1);
            }
            if (!pickPair()) {
                finish(pairsBred > 0
                    ? "Bred " + pairsBred + " pair" + (pairsBred == 1 ? "" : "s") + " — no more matches (or no more feed)."
                    : "No breedable pairs nearby, or I lack the right feed (wheat/carrots/seeds).");
                return;
            }
        }

        Animal target = !first.isInLove() ? first : second;
        assistant.getLookControl().setLookAt(target, 30.0F, 30.0F);
        // The feed held out, as anybody breeding a pen does: the pair come to the hand.
        Species held = speciesForAnimal(target);
        if (held != null) {
            if (!held.food().test(assistant.getMainHandItem())) {
                for (ItemStack s : assistant.getInventoryItems()) {
                    if (!s.isEmpty() && held.food().test(s)) {
                        if (heldBefore == null) heldBefore = assistant.getMainHandItem().copy();
                        assistant.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, s.copyWithCount(1));
                        break;
                    }
                }
            }
            if (jobTicks % 10 == 0) {
                for (Animal a : new Animal[]{ first, second }) {
                    if (a != null && a.isAlive() && !a.isInLove() && a.distanceToSqr(assistant) < 10.0 * 10.0) {
                        a.getNavigation().moveTo(assistant, 1.0D);
                        a.getLookControl().setLookAt(assistant, 30.0F, 30.0F);
                    }
                }
            }
        }
        if (assistant.distanceToSqr(target) > 6.25) {
            if (assistant.getNavigation().isDone() || assistant.ledAstray(target.blockPosition())) {
                assistant.getNavigation().moveTo(target, 1.15D);
            }
            if (!assistant.gaining(target, assistant.distanceToSqr(target)) && ++stuckTicks > 200) {
                first = null;
                second = null;
                stuckTicks = 0;
            }
            return;
        }
        stuckTicks = 0;
        // A feed is a beat of work, as a shear is (ShearGoal): half an action at the hand's own
        // pace, so a practised rancher gets a pair fed quicker than a new one. Light on purpose:
        // the beasts' own cooldown, five minutes between litters, is the clock that matters here.
        if (!assistant.actionReady()) return;

        Species sp = speciesForAnimal(target);
        // Out of feed with a chest full of wheat ten blocks away is not out of
        // feed. Try the stores before calling the run over.
        if (sp != null && assistant.countMatching(sp.food()) == 0) assistant.topUpKit();
        if (sp == null || assistant.removeMatching(sp.food(), 1) < 1) {
            finish("Ran out of feed — bred " + pairsBred + " pair" + (pairsBred == 1 ? "" : "s") + ".");
            return;
        }
        target.setInLove(null);
        assistant.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        assistant.noteAction(0.5F);
    }

    @Nullable
    private Species speciesForAnimal(Animal a) {
        for (Species sp : SPECIES) {
            if (!rankKeeps(sp)) continue;
            if (sp.type().isInstance(a)) return sp;
        }
        return null;
    }

    private boolean pickPair() {
        Species wanted = speciesFor(job != null ? job.arg() : null);
        for (Species sp : wanted != null ? List.of(wanted) : SPECIES) {
            if (!rankKeeps(sp)) continue;
            if (assistant.countMatching(sp.food()) < 2) continue;
            List<? extends Animal> candidates = assistant.level().getEntitiesOfClass(
                sp.type(), assistant.getBoundingBox().inflate(16.0), a -> breedable(a, sp));
            if (candidates.size() >= 2) {
                first = candidates.get(0);
                second = candidates.get(1);
                return true;
            }
        }
        return false;
    }
}
