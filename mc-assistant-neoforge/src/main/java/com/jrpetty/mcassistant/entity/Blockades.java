package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * [battle] A blockade: a town shut in by an army camped before its gate eats out of its stores and nothing comes in.
 *
 * <p>Four times a day the town eats (a meal a head, out of the stores: whatever food is there), no caravan comes or goes,
 * no farmer works outside the wall, and the folk grumble more each day it goes on (Dissent). Its days of food left (the
 * stores' food against a day's eating) are on the war HUD and the War Banner. Down to its last day's food it talks: its
 * elder sends out a white flag and yields on the besiegers' whole terms (with an army camped before it, through the
 * campaign: the gate opened, the town taken; else peace made at once). The blockade lifts when the war ends or the
 * besiegers go home. Its cost: one look at the stores a quarter day per town blockaded.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class Blockades {

    private Blockades() {}

    /** Meals a day a head; how often the town eats under the blockade (ticks; a quarter day). */
    static final int MEALS = 4;
    static final long MEAL_EVERY = 6000L;
    /** Food left (days) at which it talks. */
    static final double TALK_AT = 1.0;

    /** One blockade: who by, since when, how much it has eaten. */
    public static final class Blockade {
        final UUID by, town;
        final long since;
        long lastMeal;
        int eaten;
        boolean talked;

        Blockade(UUID by, UUID town, long since) {
            this.by = by;
            this.town = town;
            this.since = since;
            this.lastMeal = since;
        }

        public UUID by() { return by; }
        public int eaten() { return eaten; }
        public boolean talked() { return talked; }
    }

    private static final Map<UUID, Blockade> SHUT = new ConcurrentHashMap<>();
    @Nullable static Long mealForTests;

    public static void resetForTests() {
        SHUT.clear();
        mealForTests = null;
    }

    /** Tests: the town eats this often instead (ticks). */
    public static void mealForTests(@Nullable Long ticks) {
        mealForTests = ticks;
    }

    /** Shut this town in. */
    public static Blockade start(ServerLevel level, UUID by, UUID town) {
        Blockade b = SHUT.computeIfAbsent(town, k -> new Blockade(by, town, level.getGameTime()));
        if (b.eaten == 0 && level.getGameTime() - b.since < 40) {
            Villages.tell(town, level.getDayTime() / 24000L, Villages.name(by) + "'s army shut us in: no caravan comes, no farmer goes out, and the town eats out of its stores");
            WarCommand.note(town, "blockade", "the town is blockaded; it eats out of its stores");
        }
        return b;
    }

    @Nullable
    public static Blockade of(UUID town) {
        return SHUT.get(town);
    }

    /** Is this town shut in (its caravans stay home)? */
    public static boolean shut(@Nullable UUID town) {
        return town != null && SHUT.containsKey(town);
    }

    public static void lift(UUID town) {
        SHUT.remove(town);
    }

    static final Predicate<ItemStack> FOOD = s -> s.has(DataComponents.FOOD);

    /** A day's eating, in meals (a meal a head, four a day). */
    static int daily(UUID town) {
        return Math.max(1, Villages.headcount(town)) * MEALS;
    }

    /** The town's food left, in days of eating. */
    public static double foodDays(ServerLevel level, UUID town) {
        return Market.stock(level, town, FOOD) / (double) daily(town);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (SHUT.isEmpty() || event.getServer().getTickCount() % 20 != 0) return;
        com.jrpetty.mcassistant.Guard.run("blockades", () -> {
            for (Blockade b : SHUT.values()) {
                Villages.Village v = Villages.get(b.town);
                ServerLevel level = v == null ? null : event.getServer().getLevel(v.dim());
                if (level == null) continue;
                if (!Wars.atWar(b.by, b.town)) {
                    SHUT.remove(b.town);
                    Villages.tell(b.town, level.getDayTime() / 24000L, "the blockade was lifted");
                    continue;
                }
                long every = mealForTests != null ? mealForTests : Campaigns.hurried() ? MEAL_EVERY / 20 : MEAL_EVERY;
                if (level.getGameTime() - b.lastMeal >= every) meal(level, v, b);
            }
        });
    }

    /** A meal under the blockade: a head's worth each out of the stores; the grumbling; at the last day's food, the talks. */
    static void meal(ServerLevel level, Villages.Village v, Blockade b) {
        b.lastMeal = level.getGameTime();
        long day = level.getDayTime() / 24000L;
        int want = Math.max(1, Villages.headcount(v.id()));
        int got = 0;
        for (ItemStack s : Caravans.takeOut(level, v, FOOD, want)) got += s.getCount();
        b.eaten += got;
        Dissent.stir(v.id(), day, 2 + (int) Math.min(6, (level.getGameTime() - b.since) / 24000L), "the blockade");
        double left = foodDays(level, v.id());
        Ledger.note(v.id(), "battle.food", String.format(java.util.Locale.ROOT, "%.1f", left));
        if (left < TALK_AT && !b.talked) surrender(level, v, b, day);
    }

    /** The talks: a white flag over the gate, and the town yields. */
    static void surrender(ServerLevel level, Villages.Village v, Blockade b, long day) {
        b.talked = true;
        WarCommand.note(v.id(), "surrender", "the town, starving, sent out a white flag");
        WarCommand.note(b.by, "surrender", Villages.name(v.id()) + ", starving, sent out a white flag");
        Campaigns.Campaign c = Campaigns.of(b.by, v.id());
        if (c != null && c.a.equals(b.by)) {
            c.won = 0;
            Campaigns.taken(level, c, "starved out");
        } else {
            WarAndPeace.Terms t = WarAndPeace.terms(level, b.by, v.id());
            WarAndPeace.Terms whole = new WarAndPeace.Terms(t.aggressor(), t.defender(), t.goal(), Math.max(1.5, t.balance()), t.aggressor().equals(b.by) ? 2 : 0,
                t.coins(), 0, t.words());
            Treaties.sign(level, Treaties.draft(b.by, v.id(), whole.balance(), t.goal(), false), day, "starved into surrender, under a white flag");
        }
        SHUT.remove(v.id());
    }

    /** Tests: a meal now. */
    public static void mealNowForTests(ServerLevel level, UUID town) {
        Blockade b = SHUT.get(town);
        Villages.Village v = Villages.get(town);
        if (b != null && v != null) meal(level, v, b);
    }
}
