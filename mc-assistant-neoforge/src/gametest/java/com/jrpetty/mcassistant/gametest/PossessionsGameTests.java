package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.Showcase;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Families;
import com.jrpetty.mcassistant.entity.HomeStores;
import com.jrpetty.mcassistant.entity.Homes;
import com.jrpetty.mcassistant.entity.Possessions;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.Wealth;
import com.jrpetty.mcassistant.entity.ZoneChests;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.Nameable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * [homes4] What a folk keeps at home and what it carries: its own things in the right boxes after a morning and an
 * evening at home, only its trade's kit and a bite on it; the camp chest in camp days; [pack36] a pack as a player's, home when it fills.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class PossessionsGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 67000;

    /** A village of one folk (and the founder), at this time of day. */
    private static VillageFolkEntity village(GameTestHelper helper, int x, long time) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Kit.noLeftoverPlayers(level);
        level.setDayTime(time);
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(first != null, "a village");
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart.south(3), 0.0F);
        helper.assertTrue(f != null && first.ownerId().equals(f.ownerId()), "a second folk");
        return f;
    }

    /** A house for it, stamped beside here till the town has moved it into one. Its anchor. */
    private static BlockPos home(ServerLevel level, VillageFolkEntity f, BlockPos near) {
        UUID id = f.ownerId();
        for (int i = 0; i < 3 && Homes.homeOf(f) == null; i++) {
            BlockPos at = Kit.surface(level, near.getX() + 12 * i, near.getZ());
            BuildGoal.stamp(level, "house", at, Direction.NORTH, 13, Showcase.painter(Showcase.OAK));
            Ledger.built(id, "house", at, Direction.NORTH);
            Homes.tickForTests(level, Villages.get(id));
        }
        return Homes.homeOf(f);
    }

    /** A box set down inside the house, on a free floor near its anchor (not the chest). */
    private static BlockPos box(ServerLevel level, BlockPos home, BlockPos not, net.minecraft.world.level.block.Block what) {
        for (BlockPos q : BlockPos.betweenClosed(home.offset(-3, 0, -3), home.offset(3, 2, 3))) {
            if (q.equals(not) || !level.getBlockState(q).isAir() || !level.getBlockState(q.below()).isSolidRender(level, q.below())) continue;
            if (level.getBlockState(q.below()).is(Blocks.CHEST) || level.getBlockState(q.below()).is(Blocks.BARREL)) continue;
            boolean byBox = false;
            for (Direction d : Direction.Plane.HORIZONTAL) byBox |= level.getBlockState(q.relative(d)).is(Blocks.CHEST);
            if (byBox && what == Blocks.CHEST) continue;                  // not to join the other into a double
            level.setBlock(q, what.defaultBlockState(), 3);
            return q.immutable();
        }
        return null;
    }

    private static void emptyPack(VillageFolkEntity f) {
        var pack = f.getInventoryItems();
        for (int i = 0; i < pack.size(); i++) pack.set(i, ItemStack.EMPTY);
    }

    private static int in(ServerLevel level, BlockPos p, Item it) {
        int n = 0;
        if (level.getBlockEntity(p) instanceof Container c) for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(it)) n += c.getItem(i).getCount();
        return n;
    }

    private static String name(ServerLevel level, BlockPos p) {
        return level.getBlockEntity(p) instanceof Nameable n && n.getCustomName() != null ? n.getCustomName().getString() : "";
    }

    private static String pack(VillageFolkEntity f) {
        StringBuilder sb = new StringBuilder();
        for (ItemStack s : f.getInventoryItems()) if (!s.isEmpty()) sb.append(s.getCount()).append(' ').append(s.getItem()).append(Homes.isKeepsake(s) ? "(own)" : "").append(", ");
        return sb.toString();
    }

    // ============================================================ a morning and an evening at home

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "po01_home_and_away")
    public static void po01_home_and_away(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity f = village(helper, 1890000, 23500L);
        helper.runAtTickTime(5, () -> {
            UUID id = f.ownerId();
            BlockPos home = home(level, f, Kit.surface(level, f.getBlockX() - 30, f.getBlockZ() + 20));
            helper.assertTrue(home != null, "a home of its own");
            BlockPos chest = Families.homeChestForTests(level, f);
            helper.assertTrue(chest != null, "the house's own chest, furnished with it");
            BlockPos larder = box(level, home, chest, Blocks.BARREL);
            BlockPos wardrobe = box(level, home, chest, Blocks.CHEST);
            helper.assertTrue(larder != null && wardrobe != null, "room for a larder and a wardrobe");
            HomeStores.claimForTests(level, Villages.get(id));
            Kit.log("po01 boxes " + HomeStores.boxesForTests(level, id, home));
            f.setJob(StationTask.FARM);
            emptyPack(f);
            // The town's working kit: its rations and seed.
            f.insertGiven(new ItemStack(Items.BREAD, 3));
            f.insertGiven(new ItemStack(Items.WHEAT_SEEDS, 16));
            // Its own things: a full pack of them.
            f.insertGiven(Possessions.ownForTests(new ItemStack(Items.STONE_HOE), f, "BOUGHT"));
            f.insertGiven(Possessions.ownForTests(new ItemStack(Items.BREAD, 4), f, "BOUGHT"));
            f.insertGiven(Possessions.ownForTests(new ItemStack(Items.LEATHER_BOOTS), f, "GIFT"));
            f.insertGiven(Possessions.ownForTests(new ItemStack(Items.IRON_PICKAXE), f, "BOUGHT"));
            f.insertGiven(Possessions.ownForTests(new ItemStack(Items.DIAMOND, 2), f, "GIFT"));
            f.insertGiven(Possessions.ownForTests(new ItemStack(Items.BOOK), f, "GIFT"));
            f.insertGiven(Possessions.ownForTests(new ItemStack(Items.APPLE, 3), f, "BOUGHT"));
            f.teleportTo(home.getX() + 0.5, home.getY() + 1, home.getZ() + 0.5);
            int worth0 = Wealth.worth(f);
            Kit.log("po01 before: " + pack(f) + " worth " + worth0);

            // The morning: its hoe kept for the day, the rest put away where it belongs.
            Possessions.morningForTests(level, f);
            Kit.log("po01 morning: " + pack(f) + "; at home " + Possessions.atHomeForTests(level, f));
            helper.assertTrue(f.countCarried(s -> s.is(Items.STONE_HOE)) == 1, "its hoe on it for the day: " + pack(f));
            helper.assertTrue(f.countCarried(s -> s.is(Items.DIAMOND) || s.is(Items.IRON_PICKAXE) || s.is(Items.LEATHER_BOOTS) || s.is(Items.BOOK)) == 0,
                "its valuables, spare tool, clothes and book at home: " + pack(f));
            helper.assertTrue(in(level, wardrobe, Items.LEATHER_BOOTS) == 1, "the boots in the wardrobe ('" + name(level, wardrobe) + "')");
            helper.assertTrue(in(level, chest, Items.DIAMOND) == 2 && in(level, chest, Items.IRON_PICKAXE) == 1 && in(level, chest, Items.BOOK) == 1,
                "the diamonds, the spare pick and the book in the household chest ('" + name(level, chest) + "')");
            helper.assertTrue(in(level, larder, Items.APPLE) + in(level, larder, Items.BREAD) > 0, "its own food in the larder ('" + name(level, larder) + "')");
            int food = f.countCarried(s -> s.get(net.minecraft.core.component.DataComponents.FOOD) != null);
            helper.assertTrue(food <= 4, "a little food on it, not a week's: " + food);
            int worth1 = Wealth.worth(f);
            helper.assertTrue(Math.abs(worth1 - worth0) <= 2, "worth counts what is at home, once: " + worth0 + " -> " + worth1);

            // The evening: the day's tool back in the chest.
            level.setDayTime(13000L);
            Possessions.eveningForTests(level, f);
            Kit.log("po01 evening: " + pack(f) + "; at home " + Possessions.atHomeForTests(level, f));
            helper.assertTrue(f.countCarried(s -> s.is(Items.STONE_HOE)) == 0, "the hoe put away for the night: " + pack(f));
            int hoes = 0;
            for (String s : Possessions.atHomeForTests(level, f)) if (s.contains("stone_hoe")) hoes++;
            helper.assertTrue(hoes == 1, "the hoe at home: " + Possessions.atHomeForTests(level, f));
            helper.assertTrue(f.countCarried(Possessions.ownedBy(f)) == 0, "nothing of its own left on it: " + pack(f));

            // The next morning: the hoe out again.
            level.setDayTime(24000L + 200L);
            Possessions.morningForTests(level, f);
            helper.assertTrue(f.countCarried(s -> s.is(Items.STONE_HOE)) == 1, "its hoe out again in the morning: " + pack(f));

            // [pack36] A burglar does not know where the diamonds are: it opens the boxes as they come to hand.
            ((Container) level.getBlockEntity(wardrobe)).setItem(5, Possessions.ownForTests(new ItemStack(Items.DIAMOND, 6), f, "GIFT"));
            HomeStores.claimForTests(level, Villages.get(id));
            net.minecraft.util.RandomSource die = net.minecraft.util.RandomSource.create(7L);
            int wardrobeFirst = 0, tries = 60;
            for (int i = 0; i < tries; i++) {
                BlockPos found = null;
                for (BlockPos b : Possessions.rummageForTests(level, f, die)) {
                    if (level.getBlockEntity(b) instanceof Container c && !c.isEmpty()) { found = b; break; }
                }
                if (wardrobe.equals(found)) wardrobeFirst++;
            }
            Kit.log("po01 the wardrobe with the diamonds was the first box with something in it " + wardrobeFirst + " of " + tries);
            helper.assertTrue(wardrobeFirst > 0 && wardrobeFirst < tries,
                "a burglar finds the diamonds' box first only as luck has it: " + wardrobeFirst + " of " + tries);
            helper.succeed();
        });
    }

    // ============================================================ a pack as a player's

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "po02_carry_cap")
    public static void po02_carry_cap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity f = village(helper, 1891200, 2000L);
        helper.runAtTickTime(5, () -> {
            BlockPos home = home(level, f, Kit.surface(level, f.getBlockX() - 30, f.getBlockZ() + 20));
            helper.assertTrue(home != null, "a home of its own");
            f.setJob(StationTask.FARM);
            emptyPack(f);
            helper.assertTrue(f.getInventoryItems().size() == 36, "a pack as a player's: " + f.getInventoryItems().size());
            Item[] kit = { Items.STONE_HOE, Items.WHEAT_SEEDS, Items.CARROT, Items.POTATO, Items.BONE_MEAL, Items.BUCKET, Items.CRAFTING_TABLE,
                Items.BREAD, Items.APPLE, Items.COOKED_BEEF, Items.COOKIE, Items.STONE_PICKAXE, Items.STONE_SWORD, Items.TORCH };
            int[] n = { 1, 16, 16, 16, 8, 1, 1, 8, 5, 4, 3, 1, 1, 8 };
            for (int i = 0; i < kit.length; i++) f.insertGiven(new ItemStack(kit[i], n[i]));
            // Its own things, of more kinds than a hotbar holds: no cap pushes the town's kit out for them.
            Item[] own = { Items.DIAMOND, Items.EMERALD, Items.BOOK, Items.WHITE_WOOL, Items.LEAD, Items.SPYGLASS, Items.FLOWER_POT,
                Items.PAINTING, Items.CANDLE, Items.GOLD_INGOT, Items.FEATHER, Items.STRING, Items.CLOCK, Items.COMPASS };
            for (Item it : own) f.insertGiven(Possessions.ownForTests(new ItemStack(it), f, "BOUGHT"));
            Kit.log("po02 pack " + Possessions.used(f) + " slots: " + pack(f) + "; stashable " + f.stashable());
            helper.assertTrue(Possessions.used(f) == kit.length + own.length, "all of it on it, a slot each: " + Possessions.used(f));
            helper.assertTrue(f.depositReserve(new ItemStack(Items.STONE_HOE)) >= 1, "the hoe kept");
            helper.assertTrue(f.depositReserve(new ItemStack(Items.WHEAT_SEEDS, 16)) > 0, "the seed kept");
            helper.assertTrue(f.depositReserve(new ItemStack(Items.CRAFTING_TABLE)) == 1, "the bench kept");
            int bread = f.depositReserve(new ItemStack(Items.BREAD, 8));
            helper.assertTrue(bread > 0 && bread <= 3, "a day's bite of bread, eating at home: " + bread);
            helper.assertTrue(f.depositReserve(new ItemStack(Items.STONE_PICKAXE)) == 0 && f.depositReserve(new ItemStack(Items.STONE_SWORD)) == 0,
                "the town's spare pick and sword back to the stores, housed");
            int extraFood = 0;
            for (Item it : new Item[]{ Items.APPLE, Items.COOKED_BEEF, Items.COOKIE }) if (f.depositReserve(new ItemStack(it)) > 0) extraFood++;
            helper.assertTrue(extraFood == 0, "a day's rations of one food, not a larder's: " + extraFood);
            helper.assertTrue(f.stashable() > 0, "the rest to go back at the next stash");
            // Room to spare: no errand home by day for a pack with 8 slots free.
            helper.assertTrue(!Possessions.overCapForTests(f), "8 slots free: not full");
            // By day its own things the work does not ask for go home; the town's kit never.
            List<Integer> stow = Possessions.toStowForTests(f, false);
            var pk = f.getInventoryItems();
            for (int i = 0; i < pk.size(); i++) {
                ItemStack s = pk.get(i);
                if (s.isEmpty()) continue;
                boolean mine = Possessions.ownedBy(f).test(s);
                helper.assertTrue(mine == stow.contains(i), (mine ? "its own " : "the town's ") + s.getItem() + (mine ? " to go home" : " stays on it"));
            }
            // Filled to two slots free with its own things: full, and it walks home with them.
            Item[] more = { Items.AMETHYST_SHARD, Items.BLUE_DYE, Items.RED_DYE, Items.NAME_TAG, Items.BOWL, Items.GLASS_BOTTLE };
            for (Item it : more) f.insertGiven(Possessions.ownForTests(new ItemStack(it), f, "BOUGHT"));
            helper.assertTrue(Possessions.used(f) == 34, "34 of 36 slots: " + Possessions.used(f));
            helper.assertTrue(Possessions.overCapForTests(f), "nearly full with its own things: home with them");
            // Full of the town's working kit alone is not a reason to go home.
            for (int i = 0; i < pk.size(); i++) if (Possessions.ownedBy(f).test(pk.get(i))) pk.set(i, new ItemStack(Items.WHEAT_SEEDS, 1 + i));
            helper.assertTrue(!Possessions.overCapForTests(f), "full of the town's seed: no errand home for that");
            helper.succeed();
        });
    }

    // ============================================================ the burglar's eye

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "po05_burglars_eye")
    public static void po05_burglars_eye(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity f = village(helper, 1894800, 2000L);
        helper.runAtTickTime(5, () -> {
            UUID id = f.ownerId();
            BlockPos heart = Villages.get(id).centre();
            VillageFolkEntity rich = VillageFolkSpawnerBlock.raise(level, heart.south(5), 0.0F);
            VillageFolkEntity poor = VillageFolkSpawnerBlock.raise(level, heart.south(7), 0.0F);
            VillageFolkEntity thief = VillageFolkSpawnerBlock.raise(level, heart.south(9), 0.0F);
            helper.assertTrue(rich != null && poor != null && thief != null, "three more folk");
            // Houses enough that both are housed whoever the town moves in first (a street, row by row).
            for (int row = 0; row < 3 && Homes.homeOf(rich) == null; row++) home(level, rich, Kit.surface(level, heart.getX() - 40, heart.getZ() + 20 + 16 * row));
            for (int row = 0; row < 3 && Homes.homeOf(poor) == null; row++) home(level, poor, Kit.surface(level, heart.getX() + 40, heart.getZ() + 20 + 16 * row));
            helper.assertTrue(Homes.homeOf(rich) != null, "a house for the rich one");
            helper.assertTrue(Homes.homeOf(poor) != null, "a house for the poor one");
            // What shows from the street: the rich one a merchant with money to show for it; the poor one with none.
            rich.earn(600);
            rich.setJob(StationTask.SHOP);
            poor.spend(poor.purse());
            poor.setJob(StationTask.FARM);
            // The poor one's chest the fuller: the burglar cannot see that.
            BlockPos poorChest = Families.homeChestForTests(level, poor);
            if (poorChest != null) ((Container) level.getBlockEntity(poorChest)).setItem(0, new ItemStack(Items.DIAMOND, 8));
            double lr = Possessions.looksForTests(rich), lp = Possessions.looksForTests(poor);
            Kit.log("po05 looks: rich " + lr + " (" + Wealth.tier(rich).label + "), poor " + lp + " (" + Wealth.tier(poor).label + ")");
            helper.assertTrue(lr > lp, "the merchant's house looks the better mark: " + lr + " vs " + lp);
            net.minecraft.util.RandomSource die = net.minecraft.util.RandomSource.create(11L);
            java.util.Map<UUID, Integer> hits = new java.util.HashMap<>();
            for (int i = 0; i < 400; i++) {
                VillageFolkEntity mark = Possessions.markForTests(level, thief, die);
                if (mark != null) hits.merge(mark.getUUID(), 1, Integer::sum);
            }
            int hr = hits.getOrDefault(rich.getUUID(), 0), hp = hits.getOrDefault(poor.getUUID(), 0);
            Kit.log("po05 marks over 400: rich " + hr + ", poor " + hp + ", all " + hits.values());
            helper.assertTrue(hr > hp, "the better-looking house is hit more often: " + hr + " vs " + hp);
            helper.assertTrue(hp > 0, "but a poor house is hit too: " + hp);
            helper.succeed();
        });
    }

    // ============================================================ net worth

    @GameTest(template = EMPTY, timeoutTicks = 300, batch = "po06_net_worth")
    public static void po06_net_worth(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity f = village(helper, 1896000, 2000L);
        helper.runAtTickTime(5, () -> {
            UUID id = f.ownerId();
            BlockPos heart = Villages.get(id).centre();
            VillageFolkEntity partner = VillageFolkSpawnerBlock.raise(level, heart.south(6), 0.0F);
            helper.assertTrue(partner != null, "a business partner");
            BlockPos home = home(level, f, Kit.surface(level, heart.getX() - 30, heart.getZ() + 20));
            helper.assertTrue(home != null, "a home of its own");
            BlockPos chest = Families.homeChestForTests(level, f);
            helper.assertTrue(chest != null, "the household chest");
            int grown = 0;
            for (UUID m : Homes.membersForTests(id, home)) {
                for (var a : Villages.folkOf(id)) if (a.getUUID().equals(m) && !a.isBaby()) grown++;
            }
            // Its house, owned, at 120; a mortgage of 40 on it; 25 at the bank; 3 diamonds of its own in the chest.
            Homes.ownForTests(id, home, 120);
            com.jrpetty.mcassistant.entity.Bank.mortgageForTests(id, home, List.of(f.getUUID()), 40);
            com.jrpetty.mcassistant.entity.Bank.saveForTests(id, f, 25);
            ((Container) level.getBlockEntity(chest)).setItem(4, Possessions.ownForTests(new ItemStack(Items.DIAMOND, 3), f, "GIFT"));
            HomeStores.claimForTests(level, Villages.get(id));
            // Half a café with its partner (unlisted: a stake at what a buyer would give); four tenths of a listed firm (shares).
            com.jrpetty.mcassistant.entity.Business cafe = com.jrpetty.mcassistant.entity.Businesses.openForTests(level, id,
                com.jrpetty.mcassistant.entity.Business.Type.CAFE, heart.offset(8, 0, 0));
            com.jrpetty.mcassistant.entity.Business firm = com.jrpetty.mcassistant.entity.Businesses.openForTests(level, id,
                com.jrpetty.mcassistant.entity.Business.Type.ENTERPRISE, heart.offset(-8, 0, 0));
            helper.assertTrue(cafe != null && firm != null, "a café and a firm");
            var FOLK = com.jrpetty.mcassistant.entity.Business.Holder.FOLK;
            cafe.owners.clear();
            cafe.owners.add(new com.jrpetty.mcassistant.entity.Business.Stake(FOLK, f.getUUID(), f.displayNameCap(), 5000));
            cafe.owners.add(new com.jrpetty.mcassistant.entity.Business.Stake(FOLK, partner.getUUID(), partner.displayNameCap(), 5000));
            firm.owners.clear();
            firm.owners.add(new com.jrpetty.mcassistant.entity.Business.Stake(FOLK, f.getUUID(), f.displayNameCap(), 4000));
            firm.owners.add(new com.jrpetty.mcassistant.entity.Business.Stake(FOLK, partner.getUUID(), partner.displayNameCap(), 6000));
            com.jrpetty.mcassistant.entity.Businesses.fundForTests(id, cafe, 4000);
            firm.till = 20000;                                                                  // a firm with books to price its shares by
            firm.loan = 0;
            firm.account = 0;
            // What it owes on the ledger (a tab, 7) and what it is owed (an IOU from its partner, 9).
            com.jrpetty.mcassistant.entity.Debts.owe(level, id, f.getUUID(), f.displayNameCap(), "tab", "the stores", "town", null, 7, 0, 5, "po06-tab");
            com.jrpetty.mcassistant.entity.Debts.owe(level, id, partner.getUUID(), partner.displayNameCap(), "IOU", f.displayNameCap(), "folk", f.getUUID(),
                9, 0, 5, "po06-iou");

            int[] sh = Wealth.sheet(f);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < sh.length; i++) sb.append(Wealth.PARTS[i]).append(' ').append(sh[i]).append("; ");
            Kit.log("po06 sheet: " + sb + "net " + Wealth.worth(f) + " (" + Wealth.tier(f).label + "); " + Wealth.line(f));
            long cafeWorth = com.jrpetty.mcassistant.entity.Businesses.worth(level, id, cafe);
            helper.assertTrue(sh[Wealth.HOUSE] == 120 / Math.max(1, grown), "its share of the house it owns: " + sh[Wealth.HOUSE] + " (" + grown + " grown)");
            helper.assertTrue(sh[Wealth.DEBTS] == 40 + 7, "the mortgage and the tab owed: " + sh[Wealth.DEBTS]);
            helper.assertTrue(sh[Wealth.SAVINGS] >= 25, "its savings at the bank: " + sh[Wealth.SAVINGS]);
            helper.assertTrue(sh[Wealth.AT_HOME] == Possessions.homeWorth(f) && sh[Wealth.AT_HOME] >= 30, "the diamonds at home: " + sh[Wealth.AT_HOME]);
            helper.assertTrue(sh[Wealth.BUSINESS] == (int) (cafeWorth * 5000 / 10000 / 100) && sh[Wealth.BUSINESS] > 0,
                "half the café at what a buyer would give (" + cafeWorth + "p): " + sh[Wealth.BUSINESS]);
            long last = com.jrpetty.mcassistant.entity.Bourse.last(level, id, firm);
            helper.assertTrue(sh[Wealth.SHARES] == (int) (last * 4000 / 100 / 100) && sh[Wealth.SHARES] > 0,
                "four tenths of the firm, forty shares at the last price (" + last + "p): " + sh[Wealth.SHARES]);
            helper.assertTrue(sh[Wealth.OWED_IN] == 9, "the IOU owed to it: " + sh[Wealth.OWED_IN]);
            int sum = 0;
            for (int i = 0; i < sh.length; i++) sum += i == Wealth.DEBTS ? -sh[i] : sh[i];
            helper.assertTrue(Wealth.worth(f) == sum, "net worth is everything less the debts: " + Wealth.worth(f) + " vs " + sum);
            // Counted once: the partner's half of the café is the partner's, and the IOU is a debt on its side.
            int[] ps = Wealth.sheet(partner);
            helper.assertTrue(ps[Wealth.BUSINESS] == sh[Wealth.BUSINESS] && ps[Wealth.DEBTS] >= 9, "the partner's half its own, the IOU its debt: "
                + ps[Wealth.BUSINESS] + ", " + ps[Wealth.DEBTS]);
            helper.succeed();
        });
    }

    // ============================================================ passed on

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "po04_passed_on")
    public static void po04_passed_on(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity a = village(helper, 1893600, 2000L);
        helper.runAtTickTime(5, () -> {
            UUID id = a.ownerId();
            VillageFolkEntity b = null;
            for (var o : Villages.folkOf(id)) if (o instanceof VillageFolkEntity v && v != a && !v.isBaby()) b = v;
            helper.assertTrue(b != null, "a partner for it");
            a.life().partnerWith(b.getUUID(), b.displayNameCap());
            b.life().partnerWith(a.getUUID(), a.displayNameCap());
            BlockPos home = home(level, a, Kit.surface(level, a.getBlockX() - 30, a.getBlockZ() + 20));
            for (int i = 0; i < 3 && !home.equals(Homes.homeOf(b)); i++) Homes.tickForTests(level, Villages.get(id));
            helper.assertTrue(home != null && home.equals(Homes.homeOf(b)), "the couple under one roof: " + home + " / " + Homes.homeOf(b));
            BlockPos chest = Families.homeChestForTests(level, a);
            helper.assertTrue(chest != null, "the household chest");
            ItemStack ring = Possessions.ownForTests(new ItemStack(Items.GOLD_INGOT, 1), b, "GIFT");
            ((Container) level.getBlockEntity(chest)).setItem(3, ring);
            HomeStores.claimForTests(level, Villages.get(id));
            int n = Possessions.passOnForTests(level, b);
            ItemStack now = ((Container) level.getBlockEntity(chest)).getItem(3);
            Kit.log("po04 passed on " + n + "; the gold now " + Homes.ownerOf(now) + " from '" + Possessions.fromForTests(now) + "'");
            helper.assertTrue(n == 1 && a.getUUID().equals(Homes.ownerOf(now)), "the late one's gold is the widow's now");
            helper.assertTrue(b.displayNameCap().equals(Possessions.fromForTests(now)), "and it remembers whose it was");
            a.teleportTo(home.getX() + 0.5, home.getY() + 1, home.getZ() + 0.5);
            String said = Possessions.showOffForTests(level, a, b);
            Kit.log("po04 shown to a visitor: " + said);
            helper.assertTrue(said != null && said.contains(b.displayNameCap()), "shown to a visitor as the late one's: " + said);
            helper.succeed();
        });
    }

    // ============================================================ camp days

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "po03_camp_chest")
    public static void po03_camp_chest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        VillageFolkEntity f = village(helper, 1892400, 13000L);
        helper.runAtTickTime(5, () -> {
            UUID id = f.ownerId();
            helper.assertTrue(Homes.homeOf(f) == null, "no house yet: camp days");
            BlockPos heart = Villages.get(id).centre();
            // One of the founding's own chests round the first, emptied of its bedding (a stores chest, marked the village's).
            BlockPos spot = Kit.surface(level, heart.getX() + 2, heart.getZ());
            if (!level.getBlockState(spot).is(Blocks.CHEST)) {
                level.setBlock(spot, Blocks.CHEST.defaultBlockState(), 3);
                ZoneChests.mark(level, spot);
            }
            Villages.forgetStores(id);
            int stores0 = Villages.storeChests(level, id).size();
            emptyPack(f);
            f.insertGiven(new ItemStack(Items.BREAD, 3));
            f.insertGiven(Possessions.ownForTests(new ItemStack(Items.DIAMOND, 2), f, "GIFT"));
            f.insertGiven(Possessions.ownForTests(new ItemStack(Items.BOOK), f, "GIFT"));
            f.teleportTo(heart.getX() + 0.5, heart.getY() + 1, heart.getZ() + 3.5);
            BlockPos camp = Possessions.campForTests(level, id);
            Kit.log("po03 stores chests " + stores0 + "; camp chest " + camp + " '" + (camp == null ? "" : name(level, camp)) + "'; pack " + pack(f));
            helper.assertTrue(stores0 >= 2, "the stores keep a chest besides: " + stores0);
            helper.assertTrue(camp != null && name(level, camp).equals(Possessions.CAMP), "a founding chest is the camp's now");
            helper.assertTrue(in(level, camp, Items.DIAMOND) == 2 && in(level, camp, Items.BOOK) == 1, "its own things in the camp chest");
            helper.assertTrue(f.countCarried(Possessions.ownedBy(f)) == 0, "nothing of its own left on it: " + pack(f));
            helper.assertTrue(f.countCarried(s -> s.is(Items.BREAD)) == 3, "the town's rations still on it");
            Villages.forgetStores(id);
            helper.assertTrue(!Villages.storeChests(level, id).contains(camp), "the stores no longer reach into it");
            List<String> owns = Possessions.atHomeForTests(level, f);
            helper.assertTrue(owns.size() == 2, "its profile shows them at the camp: " + owns);
            helper.succeed();
        });
    }
}
