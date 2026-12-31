package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.FolkTalk;
import com.jrpetty.mcassistant.entity.OwnWays;
import com.jrpetty.mcassistant.entity.SmallWays;
import com.jrpetty.mcassistant.entity.TalkThread;
import com.jrpetty.mcassistant.entity.TalkTopic;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Views;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.village.SmallWayBook;
import com.jrpetty.mcassistant.village.ViewBook;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * [alike107] No two alike: eight woodcutters asked what they are at say it eight ways, and each its own way from one asking to the next; no two
 * in a town have the same pair of little ways or the same views, kept through a save; a view put to the player, agreed with or not, and
 * remembered; and the little ways done where they can be seen. Each on its own ground, x 15,900,000 and on, z 94,000, in a batch of its own.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class OwnWaysGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 94000;

    private static List<VillageFolkEntity> town(GameTestHelper helper, ServerLevel level, int x, int n) {
        Kit.reset(level);
        OwnWays.liveForTests(true);
        Kit.hold(level, x, Z, 32);
        Kit.prepare(level, x, Z, 32);
        int y = Kit.surface(level, x, Z).getY();
        for (int dx = -16; dx <= 16; dx++) {
            for (int dz = -16; dz <= 16; dz++) {
                level.setBlock(new BlockPos(x + dx, y - 2, Z + dz), Blocks.DIRT.defaultBlockState(), 2);
                level.setBlock(new BlockPos(x + dx, y - 1, Z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                for (int h = 0; h <= 12; h++) level.setBlock(new BlockPos(x + dx, y + h, Z + dz), Blocks.AIR.defaultBlockState(), 2);
            }
        }
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, new BlockPos(x - 6 + (i % 7) * 2, y, Z - 4 + (i / 7) * 2), 0.0F);
            helper.assertTrue(f != null, "folk " + i + " raised");
            f.ensurePersona();
            f.setNoAi(true);
            folk.add(f);
        }
        Villages.ageForTests(folk.get(0).ownerId(), Villages.Age.STONE);
        level.setDayTime(24000L * 9 + 3500L);
        return folk;
    }

    private static ServerPlayer player(GameTestHelper helper, BlockPos at) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        p.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        p.getInventory().clearContent();
        return p;
    }

    private static String ask(VillageFolkEntity f, ServerPlayer p, TalkTopic topic, String text) {
        String said = FolkTalk.answer(f, p, topic, text);
        f.stopTalking();
        return said;
    }

    /** Eight woodcutters, asked the same: hardly two answers alike, and each keeps coming back to its own. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "ow01_words")
    public static void ow01_words(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, 15900000, 8);
        helper.runAtTickTime(5, () -> {
            ServerPlayer p = player(helper, folk.get(0).blockPosition().offset(1, 0, 2));
            Set<String> first = new HashSet<>(), how = new HashSet<>();
            for (VillageFolkEntity f : folk) first.add(words(f, "do.WOOD"));
            int own = 0;
            for (VillageFolkEntity f : folk) {
                f.setJob(StationTask.WOOD);
                ask(f, p, TalkTopic.OPEN, "");
                String said = ask(f, p, TalkTopic.HOBBY, "");
                Kit.log("[OW] " + f.displayNameCap() + ": " + said + " | " + ask(f, p, TalkTopic.ABOUT, ""));
                Map<String, Integer> n = new HashMap<>();
                String mostly = "";
                for (int i = 0; i < 40; i++) {
                    OwnWays.liveForTests(true);                                // as if nobody near had said anything lately
                    String s = words(f, "do.WOOD");
                    if (n.merge(s, 1, Integer::sum) > n.getOrDefault(mostly, 0)) mostly = s;
                }
                List<Integer> by = new ArrayList<>(n.values());
                by.sort(java.util.Comparator.reverseOrder());
                if (by.get(0) + by.get(1) + (by.size() > 2 ? by.get(2) : 0) >= 20) own++;
                how.add(mostly);
                Kit.log("[OW] " + f.displayNameCap() + " says most: " + mostly + " " + by);
            }
            helper.assertTrue(first.size() >= 5, "eight asked the same, and they say it " + first.size() + " ways");
            helper.assertTrue(how.size() >= 4, "what each says most is its own: " + how);
            helper.assertTrue(own >= 6, "three of its lines are most of what each says: " + own + " of 8");
            helper.succeed();
        });
    }

    private static String words(VillageFolkEntity f, String what) {
        return FolkTalk.pick(f.getRandom(), com.jrpetty.mcassistant.village.FolkLines.of(what));
    }

    /** Twenty-eight in one town: nobody has another's pair of little ways, nor another's views, nor both its words; and all of it kept in a save. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "ow02_ways")
    public static void ow02_ways(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, 15902000, 28);
        helper.runAtTickTime(5, () -> {
            Set<String> small = new HashSet<>(), views = new HashSet<>();
            Map<String, Integer> second = new HashMap<>();
            for (VillageFolkEntity f : folk) {
                String card = FolkTalk.card(f), ways = OwnWays.smallForTests(f), view = OwnWays.viewsForTests(f);
                small.add(ways);
                views.add(view);
                second.merge(ways.substring(ways.indexOf(", ") + 2), 1, Integer::sum);
                helper.assertTrue(card.contains(ways) && card.contains(view), "on its card: " + card);
                helper.assertTrue(!(ways.contains("loves the rain") && ways.contains("hates the rain")), ways);
            }
            Kit.log("[OW] " + small + " | " + views);
            helper.assertTrue(small.size() == folk.size(), "no two with the same pair of ways: " + small.size() + " of " + folk.size());
            helper.assertTrue(views.size() == folk.size(), "nor the same views: " + views.size() + " of " + folk.size());
            helper.assertTrue(second.values().stream().allMatch(n -> n <= 2), "shared out over the town: " + second);
            VillageFolkEntity a = folk.get(3), b = folk.get(4);
            String was = OwnWays.smallForTests(a) + "/" + OwnWays.viewsForTests(a);
            CompoundTag tag = new CompoundTag();
            a.persona().save(tag);
            b.persona().load(tag);
            helper.assertTrue((OwnWays.smallForTests(b) + "/" + OwnWays.viewsForTests(b)).equals(was), "the same after a save: " + was);
            helper.succeed();
        });
    }

    /** A view put to the player with two buttons; agreed with, warmer for it, and remembered; disagreed with; asked about something else; and had out in the street. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "ow03_views")
    public static void ow03_views(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, 15904000, 2);
        helper.runAtTickTime(5, () -> {
            VillageFolkEntity a = folk.get(0), b = folk.get(1);
            ServerPlayer p = player(helper, a.blockPosition().offset(1, 0, 2));
            Views.always = true;
            try {
                a.persona().feelFor(p.getUUID(), p.getName().getString(), 30);
                ask(a, p, TalkTopic.OPEN, "");
                String offered = "";
                for (int i = 0; i < 12 && Views.waitingForTests(a, p) < 0; i++) {
                    level.setDayTime(level.getDayTime() + 24000L);              // what it asks of the player themselves comes first, a question a day
                    offered = ask(a, p, TalkTopic.HOW, "");
                    if (TalkThread.chipsForTests(a, p).stream().noneMatch(c -> c.startsWith("I agree|"))) ask(a, p, TalkTopic.SAY, "never mind");
                }
                int k = Views.waitingForTests(a, p);
                helper.assertTrue(k >= 0 && !offered.isEmpty(), "it says what it thinks, and asks: " + offered);   // ("Go on, tell me I'm wrong." asks as well as any question)
                List<String> chips = TalkThread.chipsForTests(a, p);
                helper.assertTrue(chips.stream().anyMatch(c -> c.startsWith("I agree|")) && chips.stream().anyMatch(c -> c.startsWith("Not at all|")), "two buttons: " + chips);
                int before = a.persona().affinity(p.getUUID());
                String glad = ask(a, p, TalkTopic.SAY, "I agree with you");
                helper.assertTrue(a.persona().affinity(p.getUUID()) > before, "warmer for it: " + glad);
                helper.assertTrue(Views.waitingForTests(a, p) < 0, "and answered");
                Kit.log("[OW] " + offered + " -> " + glad);
                boolean told = false;
                for (int i = 0; i < 30 && !told; i++) told = ask(a, p, TalkTopic.OPEN, "").contains(ViewBook.all().get(k).name());
                helper.assertTrue(told, "and it says so, next time, of " + ViewBook.all().get(k).name());
                // Asked about anything in the book; and told it is wrong.
                String cats = ask(b, p, TalkTopic.SAY, "What do you think of beetroot?");
                // (Said in its own way: a slow talker's stops and pauses are not the book's.)
                java.util.function.UnaryOperator<String> bare = w -> w.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]+", " ").trim();
                String said = bare.apply(cats);
                var beet = ViewBook.all().get(ViewBook.asked("do you like beetroot"));
                helper.assertTrue(said.contains("beetroot") || java.util.stream.Stream.concat(java.util.Arrays.stream(beet.yes()), java.util.Arrays.stream(beet.no()))
                    .anyMatch(w -> said.contains(bare.apply(w))), "it has a view on beetroot: " + cats);
                String no = ask(b, p, TalkTopic.SAY, "Not at all, I disagree");
                Kit.log("[OW] " + cats + " -> " + no);
                helper.assertTrue(!no.contains("not sure what you mean") && Views.waitingForTests(b, p) < 0, "taken as an answer: " + no);
                // A topic from the buttons: no longer waiting on it.
                ask(b, p, TalkTopic.SAY, "What do you think of goats?");
                helper.assertTrue(Views.waitingForTests(b, p) >= 0, "waiting on goats");
                Views.always = false;
                ask(b, p, TalkTopic.JOKE, "");
                helper.assertTrue(TalkThread.chipsForTests(b, p).stream().noneMatch(c -> c.startsWith("I agree|")) || Views.waitingForTests(b, p) != ViewBook.asked("do you like goats"), "on to something else");
            } finally {
                Views.always = false;
            }
            helper.succeed();
        });
    }

    /** The little ways, with what brings each on put beside it: a cat, a cow, a door, a flower, a bell, the rain; and one done of its own accord with a player by. */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "ow04_small")
    public static void ow04_small(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<VillageFolkEntity> folk = town(helper, level, 15906000, 2);
        VillageFolkEntity f = folk.get(0);
        BlockPos at = f.blockPosition();
        ServerPlayer p = player(helper, at.offset(1, 0, 3));
        helper.runAtTickTime(5, () -> {
            for (String s : new String[]{ "bows to cats", "tells the cows their troubles", "talks to the chickens", "calls every dog \"sir\"", "nods at bees", "smells every flower", "shuts every door twice",
                    "bids the bell good morning", "talks to the fish", "knocks on wood", "thanks the fire" }) {
                helper.assertTrue(!SmallWays.doForTests(f, s, p), "nothing there to bring it on: " + s);
            }
            Map<String, EntityType<? extends Mob>> beasts = Map.of("bows to cats", EntityType.CAT, "tells the cows their troubles", EntityType.COW, "talks to the chickens", EntityType.CHICKEN,
                "calls every dog \"sir\"", EntityType.WOLF, "nods at bees", EntityType.BEE);
            beasts.forEach((s, t) -> {
                Mob m = t.create(level);
                m.moveTo(at.getX() + 2.5, at.getY(), at.getZ() - 1.5);
                m.setNoAi(true);
                level.addFreshEntity(m);
                helper.assertTrue(SmallWays.doForTests(f, s, p), s);
                m.discard();
            });
            Map<String, net.minecraft.world.level.block.state.BlockState> things = Map.of("smells every flower", Blocks.POPPY.defaultBlockState(), "shuts every door twice", Blocks.OAK_DOOR.defaultBlockState(),
                "bids the bell good morning", Blocks.BELL.defaultBlockState(), "talks to the fish", Blocks.WATER.defaultBlockState(), "knocks on wood", Blocks.OAK_LOG.defaultBlockState(), "thanks the fire", Blocks.CAMPFIRE.defaultBlockState());
            things.forEach((s, b) -> {
                BlockPos q = at.offset(2, 0, -1);
                level.setBlock(q, b, 2 | 16);
                helper.assertTrue(SmallWays.doForTests(f, s, p), s);
                helper.assertTrue(SmallWays.didForTests(f).equals(s), "seen to: " + SmallWays.didForTests(f));
                level.setBlock(q, Blocks.AIR.defaultBlockState(), 2 | 16);
            });
            helper.assertTrue(SmallWays.doForTests(f, "greets everyone twice", p), "somebody to greet");
            helper.assertTrue(SmallWays.doForTests(f, "winks at everybody", p), "the player by");
            helper.assertTrue(SmallWays.doForTests(f, "gives the weather out, wrongly", p), "under the sky by day");
            helper.assertTrue(!SmallWays.doForTests(f, "waves at the sunset", p), "no sunset at half past nine");
            helper.assertTrue(!SmallWays.doForTests(f, "jumps in puddles", p), "no puddles");
            SmallWays.resetForTests();
            f.persona().wayForTests("winks at everybody");
            SmallWays.readyForTests(f);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(helper.getTick() > 6, "staged");
            helper.assertTrue(!SmallWays.didForTests(f).isEmpty(), "with a player by, it does one of its own accord");
            helper.assertTrue(SmallWayBook.byWords(SmallWays.didForTests(f)) >= 0, SmallWays.didForTests(f));
        });
    }
}
