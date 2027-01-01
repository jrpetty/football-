package com.jrpetty.mcassistant.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * [credit91] Ore worth firing.
 *
 * <p>The town's market gives next to nothing for a bar it has more of than it can sell in a fortnight. The smelters fired
 * whatever ore the stores held all the same: a town with a cellar full of copper bars had its foundries buying raw copper at
 * the asking price, on credit, thirty-two at a time and three times a day, for bars that fetched a twentieth of it. Fifty
 * foundries came to owe their market thirteen thousand coins. A smelter now leaves an ore whose bar nobody is buying, and does
 * the mason's firing, the charcoal or the cooking instead; what the town's age or its press waits on is fired whatever the
 * market has.
 */
public final class OreTrade {

    private OreTrade() {}

    /** The bar this ore fires into, or null. */
    @Nullable
    static Item barOf(ItemStack ore) {
        if (ore.is(Items.RAW_IRON) || ore.is(Items.IRON_ORE) || ore.is(Items.DEEPSLATE_IRON_ORE)) return Items.IRON_INGOT;
        if (ore.is(Items.RAW_GOLD) || ore.is(Items.GOLD_ORE) || ore.is(Items.DEEPSLATE_GOLD_ORE)) return Items.GOLD_INGOT;
        if (ore.is(Items.RAW_COPPER) || ore.is(Items.COPPER_ORE) || ore.is(Items.DEEPSLATE_COPPER_ORE)) return Items.COPPER_INGOT;
        return null;
    }

    /** Is this ore worth a smelter's fuel: its bar wanted by the town's age or its press, or not lying about unsold? */
    public static boolean pays(ServerLevel level, @Nullable UUID village, ItemStack ore) {
        Item bar = barOf(ore);
        if (bar == null || village == null) return true;
        if (leaves(level, village, ore)) return false;
        if (!MarketMaker.live(village)) return true;
        if (!MarketMaker.glutted(level, village, new ItemStack(bar))) return true;
        if (bar == Items.IRON_INGOT) return Fuel.ageWants(level, village, Villages.Task.IRON);
        return bar == Items.GOLD_INGOT && EconomyEra.wantsGold(level, village);
    }

    // ------------------------------------------------------------------ [fuel462] the last of the charcoal

    /** Bars of a metal a town has in its stores past which, short of fuel, it makes no more of them: this many at least, and twice what it wants. */
    static final int PLENTY = 48;
    /** Each town's metals it makes no more of for now, and when that was worked out. */
    private record Left(long at, boolean copper, boolean gold) {}
    private static final java.util.Map<UUID, Left> LEFT = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * [fuel462] Is this an ore the town leaves be for now: short of coal, and bars of it lying about? Fernshaw's coal was worked out and it had seven
     * charcoal left, with a hundred raw iron waiting on a fire; its smelters burnt what there was on copper, of which it had eight thousand and wanted
     * twenty-eight. Iron is never left: every tool in town is made of it.
     */
    public static boolean leaves(@Nullable Level level, @Nullable UUID village, ItemStack ore) {
        if (village == null || !(level instanceof ServerLevel server)) return false;
        Item bar = barOf(ore);
        if (bar != Items.COPPER_INGOT && bar != Items.GOLD_INGOT) return false;
        long now = server.getGameTime();
        Left l = LEFT.get(village);
        if (l == null || now - l.at() >= 600 || now < l.at()) {
            MineDemand.Want coal = MineDemand.wants(server, village).get(MineDemand.Ore.COAL);
            boolean cold = coal != null && coal.short_() && Fuel.low(server, village);
            l = new Left(now, cold && plenty(server, village, MineDemand.Ore.COPPER, Items.COPPER_INGOT, Items.COPPER_BLOCK),
                cold && !EconomyEra.wantsGold(server, village) && plenty(server, village, MineDemand.Ore.GOLD, Items.GOLD_INGOT, Items.GOLD_BLOCK));
            LEFT.put(village, l);
        }
        return bar == Items.COPPER_INGOT ? l.copper() : l.gold();
    }

    private static boolean plenty(ServerLevel level, UUID village, MineDemand.Ore o, Item bar, Item block) {
        MineDemand.Want w = MineDemand.wants(level, village).get(o);
        int bars = Market.stock(level, village, s -> s.is(bar)) + 9 * Market.stock(level, village, s -> s.is(block));
        return bars >= Math.max(PLENTY, w == null ? 0 : 2 * w.need());
    }

    /** [fuel462] The ore in a smelter's hands that it means to fire now. */
    static Predicate<ItemStack> toFire(@Nullable Level level, @Nullable UUID village) {
        return s -> AssistantEntity.SMELTABLE_ORE.test(s) && !leaves(level, village, s);
    }

    /** Tests: worked out afresh. */
    public static void forgetForTests() { LEFT.clear(); }

    /** The ore a smelter of this town takes out of the stores. */
    static Predicate<ItemStack> worthFiring(Level level, @Nullable UUID village) {
        if (!(level instanceof ServerLevel server) || village == null) return AssistantEntity.SMELTABLE_ORE;
        return s -> AssistantEntity.SMELTABLE_ORE.test(s) && pays(server, village, s);
    }
}
