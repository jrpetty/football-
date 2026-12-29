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
        if (bar == null || village == null || !MarketMaker.live(village)) return true;
        if (!MarketMaker.glutted(level, village, new ItemStack(bar))) return true;
        if (bar == Items.IRON_INGOT) return Fuel.ageWants(level, village, Villages.Task.IRON);
        return bar == Items.GOLD_INGOT && EconomyEra.wantsGold(level, village);
    }

    /** The ore a smelter of this town takes out of the stores. */
    static Predicate<ItemStack> worthFiring(Level level, @Nullable UUID village) {
        if (!(level instanceof ServerLevel server) || village == null) return AssistantEntity.SMELTABLE_ORE;
        return s -> AssistantEntity.SMELTABLE_ORE.test(s) && pays(server, village, s);
    }
}
