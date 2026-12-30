package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.Advice;
import com.jrpetty.mcassistant.entity.Callers;
import com.jrpetty.mcassistant.entity.Courtship;
import com.jrpetty.mcassistant.entity.FolkTalk;
import com.jrpetty.mcassistant.entity.HomeOrders;
import com.jrpetty.mcassistant.entity.Homes;
import com.jrpetty.mcassistant.entity.Noticing;
import com.jrpetty.mcassistant.entity.PassItOn;
import com.jrpetty.mcassistant.entity.QuestRun;
import com.jrpetty.mcassistant.entity.Social;
import com.jrpetty.mcassistant.entity.TalkTopic;
import com.jrpetty.mcassistant.entity.Tenancy;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * [care105] Folk who come to a player: a word and a loaf for one who is hurt, a warning to one on fire, a look at a new sword; a
 * housewarming, a visit and nobody in; somebody to see how they are after a death; and a question, the answer to it acted on and what came
 * of it told; goods ordered and brought, and a present sent by somebody's hand. Each on its own ground, x 12,160,000 and on, z 95,000, in a batch of its own.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class CallersGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 95000;

    private static ServerPlayer player(GameTestHelper helper, BlockPos at, int coins) {
        ServerPlayer p = PropertyKit.player(helper, at, coins);
        p.setGameMode(GameType.SURVIVAL);
        return p;
    }

    private static String open(VillageFolkEntity f, ServerPlayer p) {
        String said = FolkTalk.answer(f, p, TalkTopic.OPEN, "");
        f.stopTalking();
        Kit.log("[CC] hello -> " + said);
        return said;
    }

    private static String say(VillageFolkEntity f, ServerPlayer p, String text) {
        String said = FolkTalk.answer(f, p, TalkTopic.SAY, text);
        f.stopTalking();
        Kit.log("[CC] \"" + text + "\" -> " + said);
        return said;
    }

    private static int bread(VillageFolkEntity f) {
        return f.countCarried(s -> s.is(Items.BREAD));
    }

    /** Hurt by a friend with bread: some of it in the player's hands, out of the friend's pack, and once. A stranger only says so. On fire: told. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cc01_noticed")
    public static void cc01_noticed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 12160000, Z, 2, 40);
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            level.setDayTime(24000L * 9 + 7000);
            VillageFolkEntity a = t.folk().get(0), b = t.folk().get(1);
            for (VillageFolkEntity f : t.folk()) f.removeMatching(s -> true, 4096);
            a.insertItem(new ItemStack(Items.BREAD, 6));
            b.moveTo(a.getX() + 30, a.getY(), a.getZ());
            ServerPlayer p = player(helper, a.blockPosition().offset(2, 0, 0), 0);
            ok.that(!Noticing.lookForTests(level, p), "well and fed: nothing to say");
            p.setHealth(6.0F);
            p.getFoodData().setFoodLevel(12);
            ok.that(Noticing.lookForTests(level, p), "seen to be hurt");
            ok.that(p.getInventory().countItem(Items.BREAD) == 0 && bread(a) == 6, "a stranger is told, not fed");
            Noticing.resetForTests();
            a.persona().feelFor(p.getUUID(), p.getGameProfile().getName(), 40);
            ok.that(Noticing.lookForTests(level, p), "seen again");
            ok.that(p.getInventory().countItem(Items.BREAD) == 1 && bread(a) == 5, "a friend's loaf, out of its own pack: " + p.getInventory().countItem(Items.BREAD) + ", " + bread(a));
            ok.that(!Noticing.lookForTests(level, p), "and not a loaf a look");
            ok.that(a.persona().memories().stream().anyMatch(m -> m.text().contains("when they were hurt")), "remembered");
            Noticing.resetForTests();
            p.setHealth(p.getMaxHealth());
            p.getFoodData().setFoodLevel(4);
            open(a, p);                                                             // who they are, first
            String hungry = open(a, p);
            ok.that(p.getInventory().countItem(Items.BREAD) == 2, "a hello to a starving friend is a loaf: " + hungry);
            p.getFoodData().setFoodLevel(20);
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
            Noticing.resetForTests();
            ok.that(Noticing.lookForTests(level, p), "a diamond sword remarked on");
            Noticing.resetForTests();
            level.setDayTime(24000L * 9 + 7000);
            ok.that(!Noticing.lookForTests(level, p), "once in a town");
            p.setRemainingFireTicks(80);
            ok.that(Noticing.lookForTests(level, p), "on fire: shouted at");
            p.clearFire();
            PropertyKit.finish(helper, ok);
        });
    }

    /** A house bought: that evening friends and neighbours at the door with something for it. Later a friend knocks, finds nobody in, and says so. */
    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "cc02_at_the_door")
    public static void cc02_at_the_door(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 12161000, Z, 5, 40);
        ServerPlayer[] you = new ServerPlayer[1];
        BlockPos[] at = new BlockPos[1];
        int[] stage = new int[1];
        VillageFolkEntity[] caller = new VillageFolkEntity[1];
        helper.runAtTickTime(10, () -> {
            level.setDayTime(24000L * 9 + 11000);
            BlockPos home = PropertyKit.house(level, t.id(), t.heart().offset(0, 0, 18));
            Tenancy.enrolForTests(t.id());
            ServerPlayer p = you[0] = player(helper, home, 640);
            PropertyKit.citizen(t, p);
            String bought = Homes.playerBuys(level, p);
            helper.assertTrue(bought.startsWith("It's yours"), "bought: " + bought);
            for (VillageFolkEntity f : t.folk()) f.insertItem(new ItemStack(Items.POPPY, 2));
            Callers.beatForTests(level, p);                                       // the house seen: this evening, then
            helper.assertTrue(t.folk().stream().allMatch(f -> Callers.callForTests(f) == null), "nobody before the evening");
            level.setDayTime(24000L * 9 + 12300);
            Callers.beatForTests(level, p);                                       // they work till nightfall here: nobody free yet
            level.setDayTime(24000L * 9 + 13060);
            at[0] = home;
        });
        helper.onEachTick(() -> {                                                 // one busy at the first asking is asked again at the next
            if (you[0] != null && helper.getTick() > 14 && helper.getTick() < 200 && helper.getTick() % 20 == 0) Callers.beatForTests(level, you[0]);
        });
        helper.runAtTickTime(200, () -> {
            ServerPlayer p = you[0];
            long sent = t.folk().stream().filter(f -> Callers.callForTests(f) != null && Callers.callForTests(f)[0].equals("warming")).count();
            Kit.log("[CC] warming: " + sent + " sent");
            for (VillageFolkEntity f : t.folk()) Kit.log("[CC] " + Callers.whyForTests(f, p));
            helper.assertTrue(sent >= 3 && sent <= 4, "friends sent to the door: " + sent);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getTick() > 202 && at[0] != null, "begun");
            ServerPlayer p = you[0];
            if (stage[0] == 0) {
                long met = t.folk().stream().filter(f -> f.persona().memories().stream().anyMatch(m -> m.text().contains("at their new house"))).count();
                int flowers = p.getInventory().countItem(Items.POPPY);
                helper.assertTrue(met >= 3 && flowers >= 3, "they came, with flowers: " + met + " came, " + flowers + " flowers");
                Kit.log("[CC] the housewarming after " + helper.getTick() + " ticks: " + met + " came, " + flowers + " flowers");
                Callers.beatForTests(level, p);
                // Another evening: a friend calls, and nobody is in.
                level.setDayTime(24000L * 14 + 13060);
                Callers.beatForTests(level, p);                                   // that is that evening's welcome over
                // (Struck off today if they came too late for it on the night, and nobody calls for two days after a welcome.)
                level.setDayTime(24000L * 17 + 13060);
                for (VillageFolkEntity f : t.folk()) com.jrpetty.mcassistant.entity.Meetings.endForTests(f);
                Callers.soonForTests(true);
                Callers.beatForTests(level, p);
                caller[0] = t.folk().stream().filter(f -> Callers.callForTests(f) != null && Callers.callForTests(f)[0].equals("visit")).findFirst().orElse(null);
                if (caller[0] == null && helper.getTick() % 100 == 0) for (VillageFolkEntity f : t.folk()) Kit.log("[CC] @" + helper.getTick() + " nobody calls: " + Callers.whyForTests(f, p));
                helper.assertTrue(caller[0] != null, "a friend on the way");
                Callers.soonForTests(false);
                p.moveTo(at[0].getX() - 28.5, at[0].getY(), at[0].getZ() + 0.5);
                stage[0] = 1;
            }
            if (stage[0] == 1) {
                String[] c = Callers.callForTests(caller[0]);
                helper.assertTrue(c != null && c[2].equals("waiting"), "at the door: " + (c == null ? "gone" : c[2]) + " " + caller[0].blockPosition().toShortString());
                Kit.log("[CC] knocking after " + helper.getTick() + " ticks at " + caller[0].blockPosition().toShortString());
                int was = caller[0].persona().affinity(p.getUUID());
                level.setDayTime(level.getDayTime() + 800);
                com.jrpetty.mcassistant.entity.Meetings.holdForTests(level, caller[0]);
                helper.assertTrue(Callers.callForTests(caller[0]) == null && caller[0].persona().affinity(p.getUUID()) == was, "gone home, and no harm done");
                String said = open(caller[0], p) + " " + open(caller[0], p);           // (who they are first, if they had never spoken)
                helper.assertTrue(said.matches("(?s).*(called round|knocked at yours|weren't in|Nobody home|at your door|missed me).*"), "and says it called: " + said);
                stage[0] = 2;
            }
        });
    }

    /** A death by the town: a friend comes to find them, with something to eat, and says what it heard. */
    @GameTest(template = EMPTY, timeoutTicks = 1500, batch = "cc03_care")
    public static void cc03_care(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 12162000, Z, 3, 40);
        ServerPlayer[] you = new ServerPlayer[1];
        int[] had = new int[1];
        helper.runAtTickTime(10, () -> {
            level.setDayTime(24000L * 12 + 7000);
            for (VillageFolkEntity f : t.folk()) { f.removeMatching(s -> true, 4096); f.insertItem(new ItemStack(Items.BREAD, 6)); }
            Kit.log("[CC] care, the hours as they come: " + t.folk().stream().map(f -> f.getName().getString() + " off " + f.offWorkNow() + " " + f.offWorkWhy()).toList());
            Villages.ageForTests(t.id(), Villages.Age.STONE);                      // a Saturday afternoon off, not whoever happens to be on a break
            com.jrpetty.mcassistant.entity.WorkHours.forceForTests = true;
            com.jrpetty.mcassistant.entity.WorkHours.cacheOff = true;
            Kit.log("[CC] care, a Saturday off: " + t.folk().stream().map(f -> f.getName().getString() + " off " + f.offWorkNow()).toList());
            ServerPlayer p = you[0] = player(helper, t.heart().offset(20, 0, 14), 0);
            PropertyKit.friend(t, p);
            Callers.diedForTests(p, t.id(), level.getDayTime() - 900, "creeper");
            Callers.beatForTests(level, p);
            List<VillageFolkEntity> sent = t.folk().stream().filter(f -> Callers.callForTests(f) != null).toList();
            helper.assertTrue(sent.size() == 1 && Callers.callForTests(sent.get(0))[0].equals("care") && Callers.callForTests(sent.get(0))[1].equals("minecraft:bread"), "one friend, with a loaf: " + sent.size());
            Callers.beatForTests(level, p);
            helper.assertTrue(t.folk().stream().filter(f -> Callers.callForTests(f) != null).count() == 1, "one is enough");
            CompoundTag tag = new CompoundTag();
            sent.get(0).persona().save(tag);
            sent.get(0).persona().load(tag);
            helper.assertTrue(Callers.callForTests(sent.get(0))[0].equals("care"), "saved with it");
            had[0] = p.getInventory().countItem(Items.BREAD);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getTick() > 12 && you[0] != null, "begun");
            helper.assertTrue(you[0].getInventory().countItem(Items.BREAD) == had[0] + 1, "a loaf brought over");
            helper.assertTrue(t.folk().stream().anyMatch(f -> f.persona().memories().stream().anyMatch(m -> m.text().contains("I went to see how"))), "and remembered");
            Kit.log("[CC] looked in on after " + helper.getTick() + " ticks");
        });
    }

    /** "Do I say something to them?" Yes: it goes and asks, they walk out, and it comes back to say so. And a quarrel, made up. */
    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "cc04_advice")
    public static void cc04_advice(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 12163000, Z, 4, 40);
        ServerPlayer[] you = new ServerPlayer[1];
        int[] was = new int[2];
        int[] stage = new int[1];
        VillageFolkEntity a = t.folk().get(0), b = t.folk().get(1), c = t.folk().get(2), d = t.folk().get(3);
        helper.runAtTickTime(10, () -> {
            level.setDayTime(24000L * 12 + 7000);                                  // a Saturday
            Villages.ageForTests(t.id(), Villages.Age.STONE);
            com.jrpetty.mcassistant.entity.WorkHours.forceForTests = true;
            com.jrpetty.mcassistant.entity.WorkHours.cacheOff = true;
            for (VillageFolkEntity f : t.folk()) {
                f.life().widowed();
                f.life().setTraitsForTests(Social.Trait.EASYGOING, Social.Trait.CHEERFUL);
            }
            ServerPlayer p = you[0] = player(helper, a.blockPosition().offset(1, 0, 1), 0);
            for (VillageFolkEntity f : t.folk()) f.persona().feelFor(p.getUUID(), p.getGameProfile().getName(), 40);
            helper.assertTrue(Advice.askForTests(a, p) == null, "nothing on its mind, nothing asked");
            a.life().feel(b.getUUID(), b.displayNameCap(), 36 - a.life().affinity(b.getUUID()));
            b.life().feel(a.getUUID(), a.displayNameCap(), 36 - b.life().affinity(a.getUUID()));
            String q = Advice.askForTests(a, p);
            Kit.log("[CC] asked: " + q);
            helper.assertTrue(q != null && q.contains(b.displayNameCap()), "asks about them: " + q);
            open(a, p);
            String chips = String.join(" ", QuestRun.choices(a, p));
            helper.assertTrue(chips.contains("Tell them|SAY|Go on, tell " + b.displayNameCap()) && chips.contains("Leave it be"), "two answers to press: " + chips);
            helper.assertTrue(say(a, p, "What do you do for fun?").length() > 0 && Advice.forTests(a)[2].equals("ASKED"), "talk of something else is no answer");
            say(a, p, "Go on, tell " + b.displayNameCap());
            helper.assertTrue(Advice.forTests(a)[2].equals("YES"), "told to");
            CompoundTag tag = new CompoundTag();
            a.persona().save(tag);
            a.persona().load(tag);
            helper.assertTrue(Advice.forTests(a)[2].equals("YES"), "saved with it");
            b.moveTo(t.heart().getX() + 24.5, b.getY(), t.heart().getZ() + 12.5);
            // Two who aren't speaking.
            c.life().feel(d.getUUID(), d.displayNameCap(), -45 - c.life().affinity(d.getUUID()));
            d.life().feel(c.getUUID(), c.displayNameCap(), -30 - d.life().affinity(c.getUUID()));
            String sorry = Advice.askForTests(c, p);
            Kit.log("[CC] asked: " + sorry);
            helper.assertTrue(sorry != null && Advice.forTests(c)[0].equals("SORRY"), "asks about the quarrel: " + sorry);
            say(c, p, "Go and say sorry");
            d.moveTo(t.heart().getX() - 24.5, d.getY(), t.heart().getZ() - 12.5);
            was[0] = a.persona().affinity(p.getUUID());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getTick() > 12 && you[0] != null, "begun");
            helper.assertTrue(Courtship.courting(a, b), "walking out: " + Advice.forTests(a)[2] + " " + a.blockPosition().toShortString() + " " + a.hobbyNow());
            helper.assertTrue(c.life().affinity(d.getUUID()) >= 0 && d.life().affinity(c.getUUID()) >= 0, "made up: " + c.life().affinity(d.getUUID()) + "/" + d.life().affinity(c.getUUID()) + " " + c.hobbyNow());
            if (stage[0] == 0) {
                stage[0] = 1;
                Kit.log("[CC] both said after " + helper.getTick() + " ticks");
                String back = open(a, you[0]);
                helper.assertTrue(back.contains(b.displayNameCap()) && a.persona().affinity(you[0].getUUID()) > was[0], "comes back to say so, and thinks the more of them: " + back);
                String other = open(c, you[0]);
                helper.assertTrue(other.contains(d.displayNameCap()) && Advice.forTests(c) == null, "and so does the other: " + other);
            }
        });
    }

    /** Ripe wheat cut beside a farmer: a word, the farmer quicker for it, fonder of them, and dinner shared if they keep at it; none of it for a green crop. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cc05_side_by_side")
    public static void cc05_side_by_side(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 12164000, Z, 2, 40);
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            level.setDayTime(24000L * 9 + 3000);
            com.jrpetty.mcassistant.entity.WorkHours.forceForTests = false;
            VillageFolkEntity a = t.folk().get(0), b = t.folk().get(1);
            b.moveTo(a.getX() + 30, a.getY(), a.getZ());
            a.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.FARM);
            a.removeMatching(s -> true, 4096);
            a.insertItem(new ItemStack(Items.BREAD, 6));
            ServerPlayer p = player(helper, a.blockPosition().offset(3, 0, 0), 0);
            for (int h = 0; h < 160 && a.offWorkNow(); h++) level.setDayTime(24000L * (9 + h / 40) + 1000 + h % 40 * 250);   // not in its break, nor its faith's day
            ok.that(!a.offWorkNow(), "at its work: " + a.offWorkWhy());
            int was = a.persona().affinity(p.getUUID());
            BlockPos crop = p.blockPosition().offset(1, 0, 0);
            level.setBlock(crop.below(), net.minecraft.world.level.block.Blocks.FARMLAND.defaultBlockState(), 2);
            net.minecraft.world.level.block.CropBlock wheat = (net.minecraft.world.level.block.CropBlock) net.minecraft.world.level.block.Blocks.WHEAT;
            for (int i = 0; i < 10; i++) {
                level.setBlock(crop, wheat.getStateForAge(3), 2);
                p.gameMode.destroyBlock(crop);
            }
            ok.that(com.jrpetty.mcassistant.entity.SideBySide.workPercentForTests(a) == 0, "green wheat is no help");
            for (int i = 0; i < 9; i++) {
                level.setBlock(crop, wheat.getStateForAge(7), 2);
                p.gameMode.destroyBlock(crop);
            }
            ok.that(com.jrpetty.mcassistant.entity.SideBySide.workPercentForTests(a) > 0, "quicker for the company");
            ok.that(com.jrpetty.mcassistant.entity.SideBySide.workPercentForTests(b) == 0, "the one far off is not");
            ok.that(a.persona().affinity(p.getUUID()) == was + 1, "a little fonder: " + was + " -> " + a.persona().affinity(p.getUUID()));
            for (int i = 0; i < 60; i++) {
                level.setBlock(crop, wheat.getStateForAge(7), 2);
                p.gameMode.destroyBlock(crop);
            }
            ok.that(a.persona().memories().stream().anyMatch(m -> m.text().contains("worked beside me in the fields")), "remembered");
            a.persona().feelFor(p.getUUID(), p.getGameProfile().getName(), 10);
            for (int i = 0; i < 16; i++) {
                level.setBlock(crop, wheat.getStateForAge(7), 2);
                p.gameMode.destroyBlock(crop);
            }
            ok.that(p.getInventory().countItem(Items.BREAD) == 1 && bread(a) == 5, "its dinner shared, once: " + p.getInventory().countItem(Items.BREAD) + ", " + bread(a));
            Kit.log("[CC] side by side: affinity " + was + " -> " + a.persona().affinity(p.getUUID()));
            PropertyKit.finish(helper, ok);
        });
    }

    /** "Bring 32 glass to my house": a price, a yes, a courier packs it and walks it to the door; the coins to the town, the carriage to the courier. */
    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "cc06_brought")
    public static void cc06_brought(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 12165000, Z, 3, 40);
        ServerPlayer[] you = new ServerPlayer[1];
        VillageFolkEntity courier = t.folk().get(0), other = t.folk().get(1);
        int[] coins = new int[3];
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            level.setDayTime(24000L * 9 + 3000);
            for (VillageFolkEntity f : t.folk()) { f.removeMatching(s -> true, 4096); f.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.FARM); }
            ServerPlayer p = you[0] = player(helper, t.heart().offset(30, 0, 10), 200);
            PropertyKit.friend(t, p);
            var store = StorehouseGameTests.storehouse(helper, level, t.heart(), 8, 8);
            for (int i = 0; i < 40; i++) store.setItem(i, new ItemStack(Items.GLASS, 64));   // a glut: a town short of anything parts with nothing less
            Villages.forgetStores(t.id());
            com.jrpetty.mcassistant.entity.Budget.resetForTests();
            Kit.log("[CC] glass in the stores: " + com.jrpetty.mcassistant.entity.Budget.spare(level, t.id(), new ItemStack(Items.GLASS)) + " to spare");
            open(other, p);
            ok.that(say(other, p, "Bring 32 glass to my house").matches("(?i).*(house|door|roof|field).*"), "no house yet: said so");
            ok.that(say(other, p, "Bring 96 glass here").toLowerCase(java.util.Locale.ROOT).contains("courier"), "nobody to carry it: said so");
            courier.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.HAUL);
            coins[0] = PropertyKit.coins(p);
            String quote = say(other, p, "Bring 96 glass here");
            ok.that(quote.contains("glass") && quote.contains("for the carrying") && PropertyKit.coins(p) == coins[0], "a price first, and nothing taken yet: " + quote);
            ok.that(HomeOrders.orderForTests(t.id(), p) == null, "no order till a yes");
            String done = say(other, p, "Yes, send it");
            String order = HomeOrders.orderForTests(t.id(), p);
            ok.that(order != null && order.startsWith("WAITING:minecraft:glass:96:"), "on the list: " + done + " / " + order);
            if (order != null) {
                String[] o = order.split(":");
                coins[1] = Integer.parseInt(o[4]);
                coins[2] = Integer.parseInt(o[5]);
                ok.that(coins[0] - PropertyKit.coins(p) == coins[1] + coins[2], "paid for: " + (coins[0] - PropertyKit.coins(p)) + " of " + order);
            }
            HomeOrders.reloadForTests();
            ok.that(order != null && order.equals(HomeOrders.orderForTests(t.id(), p)), "kept in the town's books");
            ok.that(say(other, p, "Where's my order?").contains("glass"), "asked after");
            if (!ok.clean()) { PropertyKit.finish(helper, ok); return; }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getTick() > 12 && you[0] != null, "begun");
            ServerPlayer p = you[0];
            int purse = courier.purse();
            if (helper.getTick() % 4 == 0 && HomeOrders.orderForTests(t.id(), p) != null) HomeOrders.courierForTests(courier, level);
            helper.assertTrue(p.getInventory().countItem(Items.GLASS) == 96, "in the player's hands: " + p.getInventory().countItem(Items.GLASS) + ", " + HomeOrders.orderForTests(t.id(), p) + " at " + courier.blockPosition().toShortString());
            helper.assertTrue(HomeOrders.orderForTests(t.id(), p) == null, "the order done with");
            helper.assertTrue(courier.countCarried(s -> s.is(Items.GLASS)) == 0, "none kept back");
            Kit.log("[CC] brought after " + helper.getTick() + " ticks for " + coins[1] + " and " + coins[2] + ", the courier's purse " + purse + " -> " + courier.purse());
        });
    }

    /** "Give this to Ada": out of the player's hand, kept through a save, into Ada's, who thinks the better of them; one never delivered comes back. */
    @GameTest(template = EMPTY, timeoutTicks = 1500, batch = "cc07_by_hand")
    public static void cc07_by_hand(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        PropertyKit.T t = PropertyKit.town(helper, level, 12166000, Z, 3, 40);
        ServerPlayer[] you = new ServerPlayer[1];
        VillageFolkEntity a = t.folk().get(0), b = t.folk().get(1), c = t.folk().get(2);
        int[] was = new int[1];
        helper.runAtTickTime(10, () -> {
            Kit.Expect ok = new Kit.Expect();
            level.setDayTime(24000L * 12 + 7000);
            Villages.ageForTests(t.id(), Villages.Age.STONE);
            com.jrpetty.mcassistant.entity.WorkHours.forceForTests = true;
            com.jrpetty.mcassistant.entity.WorkHours.cacheOff = true;
            for (VillageFolkEntity f : t.folk()) f.removeMatching(s -> true, 4096);
            BlockPos far = a.blockPosition().offset(24, 0, 0);
            b.moveTo(far.getX() + 0.5, Kit.surface(level, far.getX(), far.getZ()).getY(), far.getZ() + 0.5);
            ServerPlayer p = you[0] = player(helper, a.blockPosition().offset(2, 0, 0), 0);
            PropertyKit.friend(t, p);
            was[0] = b.persona().affinity(p.getUUID());
            open(a, p);
            String n = b.displayNameCap();
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            String none = say(a, p, "Give this to " + n);
            ok.that(PassItOn.carryingForTests(a) == 0, "nothing in hand, nothing taken on: " + none);
            ItemStack cake = new ItemStack(Items.CAKE);
            cake.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Sorry about the goat"));
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, cake);
            String took = say(a, p, "Give this to " + n);
            ok.that(PassItOn.carryingForTests(a) == 1 && p.getMainHandItem().isEmpty(), "taken: " + took);
            ok.that(a.countCarried(s -> s.is(Items.CAKE)) == 0, "not in with its own things");
            CompoundTag tag = new CompoundTag();
            a.persona().save(tag);
            a.persona().load(tag);
            ok.that(PassItOn.carryingForTests(a) == 1, "kept through a save");
            // Another, for somebody who can't be found.
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.POPPY, 5));
            open(c, p);
            String two = say(c, p, "Give these to " + n);
            ok.that(p.getMainHandItem().isEmpty() && PassItOn.carryingForTests(c) == 1, "all five taken: " + two);
            PassItOn.giveUpForTests(c);
            String back = open(c, p);
            ok.that(p.getInventory().countItem(Items.POPPY) == 5, "handed back, all five: " + back);
            if (!ok.clean()) { PropertyKit.finish(helper, ok); return; }
            p.moveTo(p.getX() - 40, p.getY(), p.getZ());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getTick() > 12 && you[0] != null, "begun");
            helper.assertTrue(b.countCarried(s -> s.is(Items.CAKE) && s.getHoverName().getString().equals("Sorry about the goat")) == 1, "in the other's hands, name and all");
            helper.assertTrue(b.persona().affinity(you[0].getUUID()) > was[0], "fonder of them: " + was[0] + " -> " + b.persona().affinity(you[0].getUUID()));
            String how = open(a, you[0]);
            Kit.log("[CC] by hand after " + helper.getTick() + " ticks: " + how);
            helper.assertTrue(how.contains(b.displayNameCap()) || how.contains("face") || how.contains("sent"), "and it says how it went: " + how);
        });
    }
}
