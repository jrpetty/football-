package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.entity.CityTree;
import com.jrpetty.mcassistant.entity.CoinCensus;
import com.jrpetty.mcassistant.entity.Market;
import com.jrpetty.mcassistant.entity.MarketMaker;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [soak6] Where a town's coin comes from. co01: a payday with the Counting House civic takes its twentieth back out of the
 * packets paid, not out of nothing (the treasury and the purses together hold what they held). co02: a played town's
 * commons (the market at work, not yet open) takes no coin "from the world" for the work it did, and bleeds none to an
 * upkeep: its coin is what its founders brought. x 16,500,000, z 52000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class CoinOriginGameTests {

    private static final String EMPTY = "empty";

    private static List<VillageFolkEntity> town(GameTestHelper helper, int x, int z, int n) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(24000L * 8 + 7000);
        Kit.hold(level, x, z, 48);
        Kit.prepare(level, x, z, 48);
        List<VillageFolkEntity> folk = new ArrayList<>();
        VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x, z), 0.0F);
        helper.assertTrue(first != null, "a village");
        folk.add(first);
        for (int i = 1; i < n; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x + 2 * i, z + 2), 0.0F);
            helper.assertTrue(f != null && first.ownerId().equals(f.ownerId()), "another folk of the village");
            folk.add(f);
        }
        return folk;
    }

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "co01_counting_house")
    public static void co01_counting_house(GameTestHelper helper) {
        List<VillageFolkEntity> hands = town(helper, 16_500_000, 52000, 6);
        ServerLevel level = helper.getLevel();
        UUID id = hands.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        helper.runAtTickTime(10, () -> {
            for (VillageFolkEntity f : hands) { f.setJob(StationTask.SMITH); f.spend(f.purse()); f.earn(20); }
            CityTree.doneForTests(id, CityTree.Civic.COUNTING_HOUSE, 0);
            Ledger.takeCoins(id, Ledger.coins(id));
            Ledger.addCoins(id, 5 * Math.max(10, Market.wageBill(id)));
            long before = CoinCensus.count(id);
            int paidAll = 0;
            for (int d = 0; d < 6; d++) {
                level.setDayTime(level.getDayTime() + 24000L);
                paidAll += Market.payWages(level, v);
            }
            long after = CoinCensus.count(id);
            Kit.log("co01 the Counting House: " + paidAll + " paid out over six paydays; the town's coin " + before + " -> " + after + " pence");
            helper.assertTrue(paidAll > 0, "wages were paid: " + paidAll);
            helper.assertTrue(before == after, "not a coin made: the twentieth came out of the pay (" + before + " -> " + after + ")");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "co02_commons_takings")
    public static void co02_commons_takings(GameTestHelper helper) {
        List<VillageFolkEntity> folk = town(helper, 16_500_200, 52000, 4);
        ServerLevel level = helper.getLevel();
        UUID id = folk.get(0).ownerId();
        Villages.Village v = Villages.get(id);
        helper.runAtTickTime(10, () -> {
            MarketMaker.liveForTests(true);
            try {
                helper.assertTrue(MarketMaker.commons(id), "the founders' commons: the market at work, not yet open");
                Ledger.note(id, "output.week", "50,30");                          // fifty coins' worth made yesterday
                int before = Ledger.coins(id);
                int took = Market.takings(level, v, 0);
                Ledger.addCoins(id, 2000);                                         // a fat treasury: no upkeep bleeds it
                int fat = Ledger.coins(id);
                int bled = Market.upkeep(level, v, level.getDayTime() / 24000L);
                Kit.log("co02 the commons: takings " + took + " (treasury " + before + " -> " + (fat - 2000) + "), upkeep " + bled);
                helper.assertTrue(took == 0 && fat - 2000 == before, "no coin from the world for work nobody bought: " + took);
                helper.assertTrue(bled == 0 && Ledger.coins(id) == fat, "and none bled out of town for nothing: " + bled);
            } finally {
                MarketMaker.liveForTests(false);
            }
            helper.succeed();
        });
    }
}
