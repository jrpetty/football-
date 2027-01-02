package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [warcommand] What an army takes in the enemy's country: forage for its own pot, a raid on the countryside or the town, the
 * sack of a town taken.
 *
 * <p>Every bit of it is real and comes out of somewhere: the enemy's store chests (a share of each stack, plain goods only:
 * the carts take what a cart can), the ripe crops in its fields (reaped into the carts, the rest trampled back to bare
 * shoots), its livestock driven off on the army's own leads, the coin in its treasury and the purses of its folk on a sack.
 * The goods ride in the army's supply carts (Armies.Army.supply) and go into its own stores when it is home (Armies.unload),
 * the coin straight into its treasury; every coin's worth of it is written up with the war ("plunder": PastWars). Nothing is
 * taken where the wars may not touch (WarSafety) and nothing out of a player's chest.
 */
public final class Plunder {

    private Plunder() {}

    /** The crops a raid strips at most; animals it drives off; how far out from the town's heart it ranges. */
    static final int CROPS_MOST = 64, BEASTS_MOST = 6, REACH = 40;
    /** The share of a store stack a raid carries off (one in so many), and a sack (a third). */
    static final int RAID_SHARE = 6, SACK_SHARE = 3;

    /** The beasts on the army's leads, by army town: let go at home. */
    private static final Map<UUID, List<UUID>> DRIVEN = new ConcurrentHashMap<>();

    public static void resetForTests() {
        DRIVEN.clear();
    }

    /** What a raid came to. */
    public record Haul(int goods, int crops, int beasts, int coins, int worth, String words) {
        static final Haul NONE = new Haul(0, 0, 0, 0, 0, "");
    }

    /** Food for the army's pot out of the enemy's stores, else its fields: how many rations. Foraging is plunder too. */
    static int forage(ServerLevel level, Campaigns.Campaign c, int i, int n) {
        Villages.Village v = c.town(1 - i);
        Armies.Army a = c.armies[i];
        if (v == null || a == null || n <= 0) return 0;
        int got = 0, worth = 0;
        for (ItemStack s : Caravans.takeOut(level, v, WarChest.FOOD, n)) {
            got += s.getCount();
            worth += (int) Math.round(Prices.of(s));
        }
        if (got < n) {
            List<ItemStack> reaped = new ArrayList<>();
            reap(level, v, n - got, reaped);
            for (ItemStack s : reaped) {
                if (WarChest.FOOD.test(s) && got < n) {
                    int k = Math.min(n - got, s.getCount());
                    got += k;
                    worth += (int) Math.round(Prices.of(s.copyWithCount(k)));
                    s.shrink(k);
                }
                if (!s.isEmpty()) a.supply.merge(s.getItem(), s.getCount(), Integer::sum);
            }
        }
        if (got > 0) {
            long day = level.getDayTime() / 24000L;
            took(a.town, v.id(), worth);
            Villages.tell(v.id(), day, Villages.name(a.town) + "'s army foraged " + got + " rations out of our stores and fields");
            WarCommand.note(a.town, "forage", "foraged " + got + " rations off " + Villages.name(v.id()));
        }
        return got;
    }

    /** The ripe crops round the town reaped (up to {@code most}): the harvest into {@code into}, the plants trampled back. How many. */
    static int reap(ServerLevel level, Villages.Village v, int most, List<ItemStack> into) {
        BlockPos c = v.centre();
        int n = 0;
        for (int r = 4; r <= REACH && n < most; r += 4) {
            for (int dx = -r; dx <= r && n < most; dx++) {
                for (int dz = -r; dz <= r && n < most; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) > r || Math.max(Math.abs(dx), Math.abs(dz)) <= r - 4) continue;
                    for (int dy = -6; dy <= 6 && n < most; dy++) {
                        BlockPos p = c.offset(dx, dy, dz);
                        if (!Arrived.at(level, p)) continue;
                        BlockState st = level.getBlockState(p);
                        if (!(st.getBlock() instanceof CropBlock crop) || !crop.isMaxAge(st)) continue;
                        if (!WarSafety.mayBreak(level, v.id(), p)) continue;
                        for (ItemStack d : Block.getDrops(st, level, p, null)) into.add(Mint.make(Mint.Reason.HARVEST, d, "Plunder.reap"));
                        level.setBlock(p, crop.getStateForAge(0), 3);
                        n++;
                    }
                }
            }
        }
        return n;
    }

    /**
     * A raid on the countryside: the ripe fields stripped into the carts, the beasts driven off on the army's leads (one lead
     * a beast, out of the supply). What it came to.
     */
    public static Haul country(ServerLevel level, Campaigns.Campaign c, int i) {
        Villages.Village v = c.town(1 - i);
        Armies.Army a = c.armies[i];
        if (v == null || a == null) return Haul.NONE;
        List<ItemStack> reaped = new ArrayList<>();
        int crops = reap(level, v, CROPS_MOST, reaped);
        int worth = 0, goods = 0;
        for (ItemStack s : reaped) {
            a.supply.merge(s.getItem(), s.getCount(), Integer::sum);
            worth += (int) Math.round(Prices.of(s));
            goods += s.getCount();
        }
        int beasts = drive(level, a, v);
        worth += beasts * 4;
        long day = level.getDayTime() / 24000L;
        String words = (crops > 0 ? crops + " fields' worth of ripe crops reaped" : "the fields bare") + (beasts > 0 ? ", " + beasts + " beasts driven off" : "");
        if (crops + beasts > 0) {
            took(a.town, v.id(), worth);
            Villages.tell(v.id(), day, Villages.name(a.town) + "'s army raided our countryside: " + words);
            Villages.tell(a.town, day, "our army raided " + Villages.name(v.id()) + "'s countryside: " + words);
            WarBooks.course(a.town, v.id(), day, "we raided their countryside: " + words);
            WarBooks.wrong(v.id(), a.town, day, WarAndPeace.Wrong.THEFT, "our fields stripped and our beasts driven off");
            WarCrimes.harm(level, a.town, v.id(), 1, "raided " + Villages.name(v.id()) + "'s countryside");
        }
        return new Haul(goods, crops, beasts, 0, worth, words);
    }

    /** Beasts round the town led off on the army's leads (out of its supply), each by a soldier of it. How many. */
    static int drive(ServerLevel level, Armies.Army a, Villages.Village v) {
        int leads = a.carried(Items.LEAD);
        if (leads <= 0) return 0;
        List<VillageFolkEntity> hands = new ArrayList<>();
        for (Armies.Fighter f : a.fighters) if (!f.down() && level.getEntity(f.id) instanceof VillageFolkEntity e) hands.add(e);
        if (hands.isEmpty()) return 0;
        BlockPos c = v.centre();
        List<Animal> beasts = level.getEntitiesOfClass(Animal.class, new AABB(c).inflate(REACH, 12, REACH), x -> x.isAlive() && !x.isLeashed() && !x.isBaby());
        int n = 0;
        for (Animal b : beasts) {
            if (n >= Math.min(leads, BEASTS_MOST)) break;
            VillageFolkEntity by = hands.get(n % hands.size());
            if (!a.use(Items.LEAD, 1)) break;
            b.setLeashedTo(by, true);
            DRIVEN.computeIfAbsent(a.town, k -> new ArrayList<>()).add(b.getUUID());
            n++;
        }
        return n;
    }

    /** Home: the beasts let go at home (theirs now), the leads back in the supply. */
    static void home(ServerLevel level, Armies.Army a) {
        List<UUID> l = DRIVEN.remove(a.town);
        if (l == null) return;
        for (UUID id : l) {
            if (!(level.getEntity(id) instanceof Animal b)) continue;
            if (b.isLeashed()) b.dropLeash(true, false);
            a.supply.merge(Items.LEAD, 1, Integer::sum);
        }
    }

    /** A raid on the town itself: a share of every plain stack in its stores into the carts. What it came to. */
    public static Haul town(ServerLevel level, Campaigns.Campaign c, int i, int share) {
        Villages.Village v = c.town(1 - i);
        Armies.Army a = c.armies[i];
        if (v == null || a == null) return Haul.NONE;
        int goods = 0, worth = 0;
        for (BlockPos p : Villages.storeChests(level, v.id())) {
            if (!(level.getBlockEntity(p) instanceof Container box)) continue;
            for (int k = 0; k < box.getContainerSize(); k++) {
                ItemStack s = box.getItem(k);
                if (s.isEmpty() || !s.isComponentsPatchEmpty() || Market.isCoin(s)) continue;
                int n = Math.max(1, s.getCount() / share);
                if (s.getCount() < 2 && k % share != 0) continue;
                a.supply.merge(s.getItem(), n, Integer::sum);
                worth += (int) Math.round(Prices.of(s.copyWithCount(n)));
                goods += n;
                s.shrink(n);
            }
            box.setChanged();
        }
        long day = level.getDayTime() / 24000L;
        String words = goods > 0 ? goods + " goods carried off out of the stores" : "the stores bare";
        if (goods > 0) {
            took(a.town, v.id(), worth);
            Villages.tell(v.id(), day, Villages.name(a.town) + "'s soldiers broke into our stores: " + words);
            Villages.tell(a.town, day, "our soldiers raided " + Villages.name(v.id()) + ": " + words);
            WarBooks.course(a.town, v.id(), day, "we raided their town: " + words);
            WarBooks.wrong(v.id(), a.town, day, WarAndPeace.Wrong.THEFT, "our stores looted");
            WarCrimes.harm(level, a.town, v.id(), 2, "looted " + Villages.name(v.id()) + "'s stores");
        }
        return new Haul(goods, 0, 0, 0, worth, words);
    }

    /**
     * The sack of a town taken, past what Ruins.sack carries off out of its stores: a third of its treasury, and a quarter of
     * every purse in it, into the victor's treasury. The coin taken.
     */
    static int sackCoin(ServerLevel level, UUID victor, UUID town) {
        int fromTreasury = Ledger.takeCoins(town, Ledger.coins(town) / SACK_SHARE);
        int fromPurses = 0;
        for (AssistantEntity e : Villages.folkOf(town)) {
            if (!(e instanceof VillageFolkEntity f) || f.isBaby()) continue;
            int k = f.purse() / 4;
            if (k > 0 && f.spend(k)) fromPurses += k;
        }
        int all = fromTreasury + fromPurses;
        if (all <= 0) return 0;
        Ledger.addCoins(victor, all);
        CoinCensus.flow(town, CoinCensus.Flow.UPKEEP, all);
        CoinCensus.flow(victor, CoinCensus.Flow.EXPORT, all);
        took(victor, town, all);
        long day = level.getDayTime() / 24000L;
        Villages.tell(town, day, "the victors emptied a third of the treasury and went through the houses: " + all + " coin taken");
        Villages.tell(victor, day, "the sack of " + Villages.name(town) + " brought " + fromTreasury + " coin out of its treasury and " + fromPurses + " out of its houses");
        return all;
    }

    /** So much taken: the victor's tally and the war's books. */
    static void took(UUID by, UUID from, int worth) {
        if (worth <= 0) return;
        WarChest.spent(by, from, "plunder", worth);
    }

    @Nullable
    public static List<UUID> drivenForTests(UUID town) {
        return DRIVEN.get(town);
    }
}
