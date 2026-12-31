package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Calendar;
import com.jrpetty.mcassistant.entity.FolkTalk;
import com.jrpetty.mcassistant.entity.Friends;
import com.jrpetty.mcassistant.entity.Meetings;
import com.jrpetty.mcassistant.entity.PassItOn;
import com.jrpetty.mcassistant.entity.Planner;
import com.jrpetty.mcassistant.entity.PlayerFacts;
import com.jrpetty.mcassistant.entity.QuestRun;
import com.jrpetty.mcassistant.entity.TalkThread;
import com.jrpetty.mcassistant.entity.TalkTopic;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.WorkHours;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * [talk104] A proper talk: "Why?" and "Go on" about the last thing said, "they" the last person named, what a player tells of themselves
 * kept and asked after, a meeting agreed, walked to and kept (or not forgiven), a word carried to somebody and its answer brought back,
 * and a folk's plans as they are. Each on its own ground, x 15,650,000 and on, z 94,000, in a batch of its own.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class TalkThreadGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 94000;

    private static List<VillageFolkEntity> town(GameTestHelper helper, ServerLevel level, int x, int n) {
        Kit.reset(level);
        Kit.hold(level, x, Z, 48);
        Kit.prepare(level, x, Z, 48);
        int y = Kit.surface(level, x, Z).getY();
        for (int dx = -32; dx <= 32; dx++) {
            for (int dz = -32; dz <= 32; dz++) {
                level.setBlock(new BlockPos(x + dx, y - 2, Z + dz), Blocks.DIRT.defaultBlockState(), 2);
                level.setBlock(new BlockPos(x + dx, y - 1, Z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                for (int h = 0; h <= 14; h++) level.setBlock(new BlockPos(x + dx, y + h, Z + dz), Blocks.AIR.defaultBlockState(), 2);
            }
        }
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, new BlockPos(x - 3 + (i % 4) * 2, y, Z - 4 + (i / 4) * 2), 0.0F);
            helper.assertTrue(f != null, "folk " + i + " raised");
            f.ensurePersona();
            folk.add(f);
        }
        Villages.ageForTests(folk.get(0).ownerId(), Villages.Age.STONE);
        WorkHours.forceForTests = true;
        WorkHours.cacheOff = true;
        return folk;
    }

    /** What a folk is at, for a failure: its trade, whether its time is its own, and its hours. */
    private static String state(VillageFolkEntity f) {
        return f.stationTask() + (f.offWorkNow() ? " off" : " AT WORK") + (f.offWorkNow() && f.onShift() ? " (a break)" : "") + " at " + f.level().getDayTime() % 24000L + " of day " + f.level().getDayTime() / 24000L % 7 + ", hobby " + f.hobbyNow();
    }

    private static ServerPlayer player(GameTestHelper helper, BlockPos at) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        p.getInventory().clearContent();
        Planner.resetForTests(p.getUUID());
        return p;
    }

    private static long saturday(UUID village) {
        long from = Math.max(0L, com.jrpetty.mcassistant.village.Chronicle.foundedOn(village)) + 7;
        long d = from + Calendar.daysTo(from, Calendar.Day.SATURDAY);
        return Calendar.isFairDay(d) ? d + 7 : d;
    }

    private static String say(VillageFolkEntity f, ServerPlayer p, String text) {
        String said = FolkTalk.answer(f, p, TalkTopic.SAY, text);
        f.stopTalking();
        Kit.log("[TT] \"" + text + "\" -> " + said);
        return said;
    }

    private static String ask(VillageFolkEntity f, ServerPlayer p, TalkTopic topic) {
        String said = FolkTalk.answer(f, p, topic, "");
        f.stopTalking();
        Kit.log("[TT] " + topic + " -> " + said);
        return said;
    }

    /** "Why?", "Go on" till there is no more, "they" the one spoken of, where they are, and the buttons that go with it. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "tt01_thread")
    public static void tt01_thread(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15650000;
        List<VillageFolkEntity> folk = town(helper, level, x, 4);
        helper.runAtTickTime(5, () -> {
            VillageFolkEntity a = folk.get(0), b = folk.get(1);
            UUID id = a.ownerId();
            long day = saturday(id) + 2;                                       // a Monday
            level.setDayTime(day * 24000L + 5000L);
            level.updateSkyBrightness();                                        // (the sky goes by the clock a tick late: still last test's night)
            a.setJob(StationTask.FARM);
            b.setJob(StationTask.WOOD);
            String n = b.displayNameCap();
            a.persona().remember(day - 1, n + " helped me mend the roof", 5);
            a.life().feel(b.getUUID(), n, 40);
            for (int i = 0; i < 4; i++) Villages.tell(id, day - i, "a thing that happened, number " + (char) ('a' + i));
            ServerPlayer p = player(helper, a.blockPosition().offset(1, 0, 1));
            a.persona().feelFor(p.getUUID(), p.getName().getString(), 30);
            ask(a, p, TalkTopic.DOING);
            String why = say(a, p, "Why?");
            helper.assertTrue(!why.equals("Why what?") && why.length() > 15, "what its trade is for: " + why);
            // The news, and more of it, none of it twice, and an end to it.
            ask(a, p, TalkTopic.VILLAGE);
            Set<String> heard = new TreeSet<>();
            int things = 0;
            for (int i = 0; i < 5; i++) {
                String more = say(a, p, "Go on");
                helper.assertTrue(heard.add(more) || i > 2, "not the same again: " + more);
                if (more.toLowerCase().contains("a thing that happened")) things++;
            }
            helper.assertTrue(things >= 1 && things <= 3, "there was more news, and then no more: " + things);
            // Somebody else: what they are to it, why, and where.
            String of = say(a, p, "What do you think of " + n + "?");
            helper.assertTrue(of.contains(n) && TalkThread.whomForTests(a, p).equals(n), "spoken of: " + of);
            String reason = say(a, p, "Why's that?");
            helper.assertTrue(reason.toLowerCase().contains("mend the roof"), "its own reason, from what it remembers: " + reason);
            List<String> chips = TalkThread.chipsForTests(a, p);
            helper.assertTrue(chips.stream().anyMatch(c -> c.startsWith("Where are they?|SAY|Where's " + n)), "a button to ask where: " + chips);
            String there = say(a, p, "Where are they?");
            helper.assertTrue(there.contains(n) || there.contains("them") || there.contains("There"), "they are right there: " + there);
            b.moveTo(x + 28.5, b.getY(), Z + 0.5);
            String where = say(a, p, "Where is " + n + "?");
            helper.assertTrue(where.contains("east"), "which way: " + where);
            chips = TalkThread.chipsForTests(a, p);
            helper.assertTrue(chips.stream().anyMatch(c -> c.contains("Take me to " + n)), "and offers to walk over: " + chips);
            helper.assertTrue(QuestRun.choices(a, p).contains("Take me to " + n), "on the talk screen: " + QuestRun.choices(a, p));
            say(a, p, "Take me to them");
            helper.assertTrue(a.guidePlayer() == p, "it leads the way");
            helper.succeed();
        });
    }

    /** What a player says of themselves: kept, saved, asked after, handed on once, and what they love given to them. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "tt02_facts")
    public static void tt02_facts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15651000;
        List<VillageFolkEntity> folk = town(helper, level, x, 3);
        helper.runAtTickTime(5, () -> {
            VillageFolkEntity a = folk.get(0), b = folk.get(1), c = folk.get(2);
            long day = saturday(a.ownerId()) + 2;
            level.setDayTime(day * 24000L + 5000L);
            ServerPlayer p = player(helper, a.blockPosition().offset(1, 0, 1));
            String said = say(a, p, "I'm a builder");
            helper.assertTrue(PlayerFacts.toldForTests(a, p).equals("WORK=builder;"), "kept: " + PlayerFacts.toldForTests(a, p));
            helper.assertTrue(say(a, p, "I'm a bit lost").length() > 0 && PlayerFacts.toldForTests(a, p).equals("WORK=builder;"), "lost is no trade");
            say(a, p, "I'm building a lighthouse");
            // It asks, and a bare word is the answer.
            a.persona().feelFor(p.getUUID(), p.getName().getString(), 30);
            PlayerFacts.always = true;
            boolean asked = false;
            for (int i = 0; i < 6 && !asked; i++) {
                level.setDayTime((day + i) * 24000L + 5000L);
                ask(a, p, TalkTopic.HOBBY);
                asked = TalkThread.chipsForTests(a, p).stream().anyMatch(s -> s.startsWith("I love cake|"));
            }
            PlayerFacts.always = false;
            helper.assertTrue(asked, "it asks what they like, with answers to press: " + TalkThread.chipsForTests(a, p));
            say(a, p, "cake");
            helper.assertTrue(PlayerFacts.toldForTests(a, p).contains("LOVES=cake;"), "the answer kept: " + PlayerFacts.toldForTests(a, p));
            // Saved with it.
            CompoundTag tag = new CompoundTag();
            a.persona().save(tag);
            a.persona().load(tag);
            helper.assertTrue(PlayerFacts.toldForTests(a, p).contains("LOVES=cake;") && PlayerFacts.toldForTests(a, p).contains("MAKING=a lighthouse;"), "saved and loaded: " + PlayerFacts.toldForTests(a, p));
            // Another day it brings it up.
            boolean brought = false;
            for (int i = 0; i < 40 && !brought; i++) {
                level.setDayTime((day + 10 + i * 3) * 24000L + 5000L);
                FolkTalk.answer(a, p, TalkTopic.HOW, "");                       // spoken to today already: no "it's been days"
                String hello = ask(a, p, TalkTopic.OPEN);
                brought = hello.contains("builder") || hello.contains("lighthouse") || hello.contains("cake");
            }
            helper.assertTrue(brought, "asked after another day");
            // A friend hears of it, first hand once and no further.
            level.setDayTime(day * 24000L + 6000L);
            helper.assertTrue(PlayerFacts.passOnForTests(a, b), "told to a friend");
            helper.assertTrue(PlayerFacts.toldForTests(b, p).contains("(" + a.displayNameCap() + ")"), "as " + a.displayNameCap() + "'s word: " + PlayerFacts.toldForTests(b, p));
            helper.assertTrue(!PlayerFacts.passOnForTests(b, c), "what was only heard goes no further");
            // And what they love is what they are given.
            a.insertItem(new ItemStack(Items.CAKE));
            boolean given = false;
            for (int i = 0; i < 40 && !given; i++) given = a.present(p);
            helper.assertTrue(given && p.getInventory().countItem(Items.CAKE) == 1, "a cake, because they said so");
            helper.succeed();
        });
    }

    /** "Meet me on the square at one": agreed, on the planner, walked to, and the better for it. Then one that is not kept. */
    @GameTest(template = EMPTY, timeoutTicks = 1600, batch = "tt03_meeting")
    public static void tt03_meeting(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15652000;
        List<VillageFolkEntity> folk = town(helper, level, x, 3);
        ServerPlayer[] you = new ServerPlayer[1];
        int[] before = new int[1];
        helper.runAtTickTime(5, () -> {
            VillageFolkEntity a = folk.get(0);
            UUID id = a.ownerId();
            long sat = saturday(id);
            ServerPlayer p = you[0] = player(helper, a.blockPosition().offset(1, 0, 1));
            a.setJob(StationTask.FARM);
            level.setDayTime((sat - 1) * 24000L + 5000L);
            say(a, p, "Meet me on the square after work");
            helper.assertTrue(Meetings.forTests(a) == null, "not with somebody it hardly knows");
            a.persona().feelFor(p.getUUID(), p.getName().getString(), 30);
            // An hour of its working day that is not its break.
            long bs = a.breakStart(), be = bs + a.breakLength();
            String hour = "";
            String[] hours = { "two", "three", "four", "five" };
            for (int i = 0; i < 4 && hour.isEmpty(); i++) if (8000 + i * 1000 < bs - 50 || 8000 + i * 1000 > be + 50) hour = hours[i];
            String busy = say(a, p, "Meet me on the square at " + hour);
            helper.assertTrue(Meetings.forTests(a) == null && busy.contains("work"), "not in its working hours: " + busy);
            helper.assertTrue(TalkThread.chipsForTests(a, p).stream().anyMatch(s -> s.startsWith("After work, then|SAY|Meet me on the square after work")), "after work, then: " + TalkThread.chipsForTests(a, p));
            level.setDayTime(sat * 24000L + 5600L);
            String yes = say(a, p, "Meet me on the square at one");
            String[] m = Meetings.forTests(a);
            helper.assertTrue(m != null && m[0].equals("on the square") && m[1].equals("13:00"), "one o'clock, on the square: " + yes + " " + (m == null ? "none" : String.join(" ", m)));
            helper.assertTrue(Planner.of(p.getUUID(), sat).stream().anyMatch(e -> e.kind().equals("meeting") && e.text().contains(a.displayNameCap())), "on the planner");
            CompoundTag tag = new CompoundTag();
            a.persona().save(tag);
            a.persona().load(tag);
            helper.assertTrue(Meetings.forTests(a) != null && Meetings.forTests(a)[1].equals("13:00"), "saved with it");
            String plans = say(a, p, "What are your plans?");
            helper.assertTrue(plans.contains("on the square at 13:00"), "it is in its plans: " + plans);
            before[0] = a.persona().affinity(p.getUUID());
            // A walk off, and the player on the square.
            a.moveTo(x + 24.5, a.getY(), Z + 20.5);
            BlockPos heart = Villages.get(id).centre();
            p.moveTo(heart.getX() + 1.5, a.getY(), heart.getZ() + 1.5);
            level.setDayTime(sat * 24000L + 6500L);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getTick() > 10 && you[0] != null, "begun");
            VillageFolkEntity a = folk.get(0);
            String[] m = Meetings.forTests(a);
            helper.assertTrue(m != null && m[2].equals("met") && a.persona().affinity(you[0].getUUID()) > before[0], "it came: " + (m == null ? "none" : String.join(" ", m)) + " at " + a.blockPosition().toShortString());
            Kit.log("[TT] met after " + helper.getTick() + " ticks, affinity " + before[0] + " -> " + a.persona().affinity(you[0].getUUID()));
            helper.assertTrue(a.persona().memories().stream().anyMatch(o -> o.text().contains("met me on the square")), "remembered");
            // Another folk, left waiting.
            VillageFolkEntity b = folk.get(1);
            ServerPlayer p = you[0];
            b.persona().feelFor(p.getUUID(), p.getName().getString(), 30);
            long day = level.getDayTime() / 24000L;
            level.setDayTime(day * 24000L + 7000L);
            say(b, p, "Meet me on the square at two");
            helper.assertTrue(Meetings.forTests(b) != null, "agreed");
            int was = b.persona().affinity(p.getUUID());
            BlockPos heart = Villages.get(b.ownerId()).centre();
            b.moveTo(heart.getX() + 0.5, b.getY(), heart.getZ() + 0.5);
            p.moveTo(heart.getX() + 30.5, b.getY(), heart.getZ() + 0.5);
            level.setDayTime(day * 24000L + 8000L);
            Meetings.holdForTests(level, b);
            helper.assertTrue(Meetings.forTests(b) != null && Meetings.forTests(b)[2].equals("waiting"), "there, and waiting");
            level.setDayTime(day * 24000L + 10500L);
            Meetings.holdForTests(level, b);
            helper.assertTrue(Meetings.forTests(b) == null && b.persona().affinity(p.getUUID()) < was, "left waiting: " + was + " -> " + b.persona().affinity(p.getUUID()));
            helper.assertTrue(b.persona().memories().stream().anyMatch(o -> o.text().contains("left me waiting on the square")), "and not forgotten");
        });
    }

    /** "Tell Ada I'm sorry": carried on foot, said to their face, felt, and the answer brought back. "Ask them to come and see me" brings them. */
    @GameTest(template = EMPTY, timeoutTicks = 2400, batch = "tt04_passed_on")
    public static void tt04_passed_on(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15653000;
        List<VillageFolkEntity> folk = town(helper, level, x, 2);
        ServerPlayer[] you = new ServerPlayer[1];
        boolean[] told = new boolean[1];
        int[] was = new int[1];
        helper.runAtTickTime(5, () -> {
            VillageFolkEntity a = folk.get(0), b = folk.get(1);
            String n = b.displayNameCap();
            for (VillageFolkEntity f : folk) f.setJob(StationTask.WOOD);                // (a farmer of a town short of food works its days off)
            level.setDayTime(saturday(a.ownerId()) * 24000L + 7600L);                 // Saturday afternoon: nobody at work
            ServerPlayer p = you[0] = player(helper, new BlockPos(x - 28, a.getBlockY(), Z - 26));
            a.moveTo(x - 26.5, a.getY(), Z - 26.5);
            b.moveTo(x + 10.5, b.getY(), Z + 8.5);
            a.persona().feelFor(p.getUUID(), p.getName().getString(), 30);
            b.persona().feelFor(p.getUUID(), p.getName().getString(), -20);
            String no = say(a, p, "Tell " + n + " that i know where you live and you'll pay for it");
            helper.assertTrue(PassItOn.carryingForTests(a) == 0, "nothing nasty: " + no);
            say(a, p, "Could you tell " + n + " I'm sorry about the fence?");
            helper.assertTrue(PassItOn.carryingForTests(a) == 1, "one to carry");
            CompoundTag tag = new CompoundTag();
            a.persona().save(tag);
            a.persona().load(tag);
            helper.assertTrue(PassItOn.carryingForTests(a) == 1, "saved with it");
            was[0] = b.persona().affinity(p.getUUID());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getTick() > 10 && you[0] != null, "begun");
            VillageFolkEntity a = folk.get(0), b = folk.get(1);
            ServerPlayer p = you[0];
            if (!told[0]) {
                helper.assertTrue(PassItOn.carryingForTests(a) == 0, "not told yet: " + a.blockPosition().toShortString() + " to " + b.blockPosition().toShortString() + " " + state(a) + " / " + state(b));
                told[0] = true;
                Kit.log("[TT] told after " + helper.getTick() + " ticks; affinity " + was[0] + " -> " + b.persona().affinity(p.getUUID()));
                helper.assertTrue(b.persona().affinity(p.getUUID()) > was[0], "a little softer");
                String back = ask(a, p, TalkTopic.OPEN);
                helper.assertTrue(back.contains(b.displayNameCap()), "the answer brought back: " + back);
                b.persona().feelFor(p.getUUID(), p.getName().getString(), 40);
                a.moveTo(b.getX() + 9, b.getY(), b.getZ());
                say(a, p, "Ask " + b.displayNameCap() + " to come and see me");
                helper.assertTrue(PassItOn.carryingForTests(a) == 1, "sent for");
            }
            helper.assertTrue(b.distanceToSqr(p) < 8 * 8, "on the way: " + b.blockPosition().toShortString() + " to " + p.blockPosition().toShortString() + " " + state(b));
            Kit.log("[TT] came to see them after " + helper.getTick() + " ticks");
        });
    }

    /** Its plans as they are, and that it has been a while. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "tt05_plans")
    public static void tt05_plans(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 15654000;
        List<VillageFolkEntity> folk = town(helper, level, x, 3);
        helper.runAtTickTime(5, () -> {
            VillageFolkEntity a = folk.get(0);
            long mon = saturday(a.ownerId()) + 2;
            level.setDayTime(mon * 24000L + 5000L);
            a.setJob(StationTask.FARM);
            ServerPlayer p = player(helper, a.blockPosition().offset(1, 0, 1));
            a.persona().feelFor(p.getUUID(), p.getName().getString(), 40);
            String day = say(a, p, "What are your plans?");
            helper.assertTrue(day.toLowerCase().contains("work till ") && day.contains("bed by "), "its day: " + day);
            String free = say(a, p, "Are you free tonight?");
            helper.assertTrue(free.matches(".*\\d\\d:\\d\\d.*"), "from when: " + free);
            String wk = say(a, p, "Any plans for the weekend?");
            helper.assertTrue(wk.contains("Saturday") && wk.contains("Sunday"), "the weekend: " + wk);
            say(a, p, "What are you doing tomorrow?");
            ask(a, p, TalkTopic.OPEN);
            level.setDayTime((mon + 9) * 24000L + 5000L);
            Villages.tell(a.ownerId(), mon + 5, "the mill burnt down and was put up again");
            String back = ask(a, p, TalkTopic.OPEN);
            helper.assertTrue(back.toLowerCase().contains("week") || back.contains("for good"), "it has been a while: " + back);
            String again = ask(a, p, TalkTopic.OPEN);
            helper.assertTrue(!again.toLowerCase().contains("a week"), "said once: " + again);
            Friends.resetForTests();
            helper.succeed();
        });
    }
}
