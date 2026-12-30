package com.jrpetty.mcassistant.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.UUID;
import java.util.function.Predicate;

/**
 * [pails] The stores' full buckets emptied out. A bucket handed in with water in it was a bucket nobody could have: the ranchers, the
 * households and the smith all look for an empty one. A town with one iron ingot left had fifty-eight full ones on its shelves,
 * a hundred and seventy-four iron, and its smith was still making more.
 *
 * <p>The storekeeper keeps a few filled, for a fire or a dry field, and tips the rest out in the yard as it tidies. The buckets stay
 * where they are, sixteen to a stack.
 */
public final class Pails {

    private Pails() {}

    /** How many the stores keep filled. */
    public static final int FULL = 4;

    /** (One with anything of its own about it, a household's mark or a name, is left as it is.) */
    private static final Predicate<ItemStack> SPARE = s -> s.is(Items.WATER_BUCKET) && s.isComponentsPatchEmpty();

    /** The stores' full buckets past the few they keep, emptied; how many. */
    public static int empty(ServerLevel level, UUID village) {
        Villages.Village v = Villages.get(village);
        if (v == null || TownLod.away(village)) return 0;
        int n = Market.stock(level, village, SPARE) - FULL;
        if (n <= 0) return 0;
        int[] done = new int[1];
        try (Accounts.Scope market = Accounts.as(Accounts.Dept.MARKET, Accounts.Purpose.WORK)) {      // its own stock, on its own books
            Economy.townsOwn(() -> {
                if (!Crafts.take(level, v, SPARE, n)) return;
                for (int left = n; left > 0; left -= 16) {
                    Crafts.store(level, v, Mint.make(Mint.Reason.CRAFT_FROM_INPUTS, new ItemStack(Items.BUCKET, Math.min(16, left))));
                }
                done[0] = n;
            });
        }
        return done[0];
    }
}
