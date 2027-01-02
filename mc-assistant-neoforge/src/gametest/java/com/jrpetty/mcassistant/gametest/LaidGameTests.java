package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.Blink;
import com.jrpetty.mcassistant.entity.Grow;
import com.jrpetty.mcassistant.entity.Laid;

import com.jrpetty.mcassistant.entity.TownJobs;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * [laid418] The town's building seen going up a block at a time.
 * <ul>
 * <li><b>la01</b>: a house raised a storey with somebody looking on: no more than a block or two in any one tick, its hand going round to
 *     them, and the house grown at the end of it.</li>
 * <li><b>la02</b>: the same with nobody by: a visit's worth at once, as ever.</li>
 * </ul>
 * x 6,110,000 on, z 98000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class LaidGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 98000;

    @GameTest(template = EMPTY, timeoutTicks = 9000, batch = "la01_seen_going_up")
    public static void la01_seen_going_up(GameTestHelper helper) {
        storey(helper, 6110000, true);
    }

    @GameTest(template = EMPTY, timeoutTicks = 9000, batch = "la02_unseen_at_once")
    public static void la02_unseen_at_once(GameTestHelper helper) {
        storey(helper, 6114000, false);
    }

    private static void storey(GameTestHelper helper, int cx, boolean seen) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        Kit.hold(level, cx, Z, 48);
        Kit.prepare(level, cx, Z, 48);
        BlockPos heart = Kit.surface(level, cx, Z);
        VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(first != null, "a village");
        UUID id = first.ownerId();
        for (int i = 0; i < 3; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, cx - 4 + i * 3, Z + 8), 0.0F);
            helper.assertTrue(f != null, "a folk");
            f.setJob(StationTask.HAUL);
        }
        first.setJob(StationTask.HAUL);
        Villages.Village v = Villages.get(id);
        Villages.ageForTests(id, Villages.Age.IRON);
        Kit.stockForGrowth(level, v);
        BlockPos anchor = BuildAuditGameTests.siteOn(level, "house", cx - 14, Z + 20, Direction.NORTH);
        BuildGoal.stampOnly(level, "house", anchor, Direction.NORTH, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK), p -> p.part() != BuildGoal.Part.CLEAR);
        Ledger.built(id, "house", anchor, Direction.NORTH);
        Ledger.Building house = new Ledger.Building("house", anchor, Direction.NORTH);
        TownJobs.instantForTests(!seen);                         // with nobody by it is the laying that is looked at, not who is sent
        Blink.unwatchAll();
        if (seen) Blink.watch(level, cx + 0.5, Z + 0.5);
        Map<BlockPos, BlockState> was = new HashMap<>();
        look(level, anchor, was, new StringBuilder());
        int[] most = { 0 }, all = { 0 }, ticks = { 0 };
        Set<BlockPos> stood = new HashSet<>();
        long[] count0 = Laid.countForTests();
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 5) return;
            level.setDayTime(2000 + t % 4000);
            // (Hands with nothing better to do: a town of four short of bread makes farmers and cooks of them, and none is sent.)
            for (com.jrpetty.mcassistant.entity.AssistantEntity a : Villages.folkOf(id)) if (a.stationTask() != StationTask.HAUL) a.setJob(StationTask.HAUL);
            Villages.noteAttempt(id, level.getGameTime());
            if (t % 300 == 20) {
                Kit.stockForGrowth(level, v);
                Grow.storey(level, v, house, 12, Grow.palette(id, Villages.Age.IRON), false);
            } else if (t % 20 == 0 && !Grow.raisingNow(id, anchor)) {
                Grow.storey(level, v, house, 12, Grow.palette(id, Villages.Age.IRON), false);
            }
            StringBuilder said = new StringBuilder();
            int n = look(level, anchor, was, said);
            if (n > 6 && seen) Kit.log("[VT] la01 tick " + t + ": " + n + " at once:" + said);
            if (n > 0) { most[0] = Math.max(most[0], n); all[0] += n; ticks[0]++; }
            VillageFolkEntity hand = TownJobs.handAt(level, id, "storeys");
            if (hand != null && hand.blockPosition().distSqr(anchor) < 14 * 14) stood.add(hand.blockPosition());
            boolean done = Ledger.grown(id, anchor);
            if (!done && t < 8800) return;
            Blink.unwatchAll();
            TownJobs.instantForTests(true);
            long[] c = Laid.countForTests();
            Kit.log("[VT] " + (seen ? "la01" : "la02") + " grown " + done + " by tick " + t + ": " + all[0] + " blocks changed over " + ticks[0]
                + " ticks, at most " + most[0] + " in one; one by one " + (c[0] - count0[0]) + ", at once " + (c[1] - count0[1]) + "; the hand stood at " + stood.size() + " spots");
            Kit.Expect expect = new Kit.Expect();
            expect.that(done, "the house has its second storey");
            if (seen) {
                expect.that(most[0] <= 6, "seen going in a block at a time: " + most[0] + " at once");
                expect.that(ticks[0] >= 60, "over a good while: " + ticks[0]);
                expect.that(stood.size() >= 6, "its hand going round: " + stood.size());
            } else {
                expect.that(most[0] >= 20, "a visit's worth at once: " + most[0]);
            }
            if (expect.clean()) helper.succeed(); else helper.fail(expect.summary());
        });
    }

    /** How many blocks about the house changed kind since the last look. */
    private static int look(ServerLevel level, BlockPos anchor, Map<BlockPos, BlockState> was, StringBuilder said) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(anchor.offset(-7, 0, -7), anchor.offset(7, 14, 7))) {
            BlockState now = level.getBlockState(p), old = was.get(p);
            if (old != null && now.getBlock() == old.getBlock()) continue;
            if (old != null && n++ < 30) said.append(' ').append(old.getBlock().getDescriptionId().replaceAll(".*\\.", "")).append('>')
                .append(now.getBlock().getDescriptionId().replaceAll(".*\\.", "")).append('@').append(p.getX() - anchor.getX()).append(',').append(p.getY() - anchor.getY())
                .append(',').append(p.getZ() - anchor.getZ());
            was.put(p.immutable(), now);
        }
        return n;
    }
}
