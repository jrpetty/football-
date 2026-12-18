package com.jrpetty.mcassistant.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.function.Predicate;

/**
 * [eras] What a town with no coin (or keeping its stores in common) gives its services in place of coin: the stores' own
 * goods (EconomyEra.inKind). The watch, the healers, the teacher and the lamplighters eat and are kitted out of the common
 * stores like everybody (no second helping is taken for them); what the upkeep's coin would have bought, the mending's
 * stone and timber, is taken out of the stores and used up, a coin's worth at a time.
 */
public final class Provisions {

    private Provisions() {}

    /** The most of the stores' stone and timber the day's mending takes. */
    static final int MEND_MOST = 48;
    /** What the stores keep back from the mending: the builders' own heap and woodpile first. */
    static final int KEEP_STONE = 96, KEEP_WOOD = 48;

    private record Stuff(Predicate<ItemStack> what, net.minecraft.world.item.Item like, int keep) {}

    private static final List<Stuff> MENDING = List.of(
        new Stuff(s -> s.is(Items.COBBLESTONE), Items.COBBLESTONE, KEEP_STONE),
        new Stuff(s -> s.is(ItemTags.PLANKS), Items.OAK_PLANKS, KEEP_WOOD),
        new Stuff(s -> s.is(ItemTags.LOGS), Items.OAK_LOG, KEEP_WOOD));

    /**
     * The day's mending in kind (Appropriations.morning, the upkeep's line): stone and timber worth up to {@code coins}
     * out of the stores, over what the builders keep back. Returns the coins' worth used up (the mending it buys).
     */
    static int mending(ServerLevel level, Villages.Village v, int coins) {
        if (coins <= 0) return 0;
        double want = coins, got = 0;
        int taken = 0;
        for (Stuff st : MENDING) {
            if (got >= want || taken >= MEND_MOST) break;
            double each = Math.max(0.01, Barter.worth(new ItemStack(st.like())));
            int spare = Market.stock(level, v.id(), st.what()) - st.keep();
            int n = (int) Math.min(Math.min(spare, MEND_MOST - taken), Math.ceil((want - got) / each));
            if (n <= 0 || !TownWork.take(level, v, st.what(), n)) continue;
            got += n * each;
            taken += n;
        }
        return (int) Math.floor(got);
    }
}
