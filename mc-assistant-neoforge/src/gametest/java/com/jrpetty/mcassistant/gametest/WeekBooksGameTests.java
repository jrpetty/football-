package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.Calendar;
import com.jrpetty.mcassistant.entity.EconomyBooks;
import com.jrpetty.mcassistant.entity.Larder;
import com.jrpetty.mcassistant.entity.Leader;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** [week100] The food books over a weekend, and over a world closed and opened again. */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class WeekBooksGameTests {

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** Five days at 700 meals and two at none is 500 a day, on a Monday and on a Friday alike; and fields that fail are still seen to. */
    @GameTest(template = "empty", batch = "zWeekBooks", timeoutTicks = 200)
    public void wb01_a_weekend_is_no_famine(GameTestHelper helper) {
        WorkWorthGameTests.Town t = WorkWorthGameTests.town(helper, 161200, 2);
        long d = 700;                                                       // (a hundred weeks in: a Monday)
        double avg = 700, low = 9999, high = 0;
        for (int i = 0; i < 42; i++, d++) {
            avg = Leader.weeklyForTests(t.id(), avg, Calendar.isWeekend(d) ? 0 : 700, d);
            if (i >= 28) { low = Math.min(low, avg); high = Math.max(high, avg); }
        }
        double failed = avg;
        for (int i = 0; i < 5; i++, d++) failed = Leader.weeklyForTests(t.id(), failed, 0, d);
        LOG.info("[week100] a steady farm reads {} to {} over a fortnight; after five days of nothing {}", low, high, failed);
        helper.assertTrue(low > 480 && high < 520, "the same on any day of the week: " + low + " to " + high);
        helper.assertTrue(failed < 120, "and fields that fail show it: " + failed);
        helper.succeed();
    }

    /** What came in before the world was closed is still in the day's books when it is opened. */
    @GameTest(template = "empty", batch = "zWeekBooks2", timeoutTicks = 200)
    public void wb02_kept_over_a_reload(GameTestHelper helper) {
        WorkWorthGameTests.Town t = WorkWorthGameTests.town(helper, 162000, 2);
        int before = Leader.foodInForTests(t.id());
        Leader.foodIn(t.id(), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 40));
        int had = Leader.foodInForTests(t.id());
        int after = EconomyBooks.reopenedForTests(t.id());
        LOG.info("[week100] {} meals in, {} after a reload", had - before, after);
        helper.assertTrue(had - before == 40 && after == had, "the day's food kept: " + had + ", " + after);
        helper.succeed();
    }

    /**
     * [land100] Forty-eight buildings within three rings of the square, twelve in the next two and one far out on the seventh: the town's
     * edge is where its houses are, the farmland's rows are farmed, and the ground is looked over far enough out to find a field on.
     */
    @GameTest(template = "empty", batch = "zWeekBooks3", timeoutTicks = 200)
    public void wb03_the_edge_is_where_the_houses_are(GameTestHelper helper) {
        WorkWorthGameTests.Town t = WorkWorthGameTests.town(helper, 162800, 2);
        java.util.UUID id = t.id();
        com.jrpetty.mcassistant.entity.CityGrowth.setRings(id, 7);
        int[] out = { 30, 55, 80, 105, 130, 180 }, many = { 16, 9, 23, 7, 4, 2 };
        for (int i = 0; i < out.length; i++) {
            for (int k = 0; k < many[i]; k++) {
                net.minecraft.core.BlockPos a = t.heart().offset(out[i], 0, k * 3);
                com.jrpetty.mcassistant.village.Ledger.built(id, "house", a, net.minecraft.core.Direction.NORTH);
                com.jrpetty.mcassistant.entity.Villages.upForTests(id, "house");
            }
        }
        int rings = com.jrpetty.mcassistant.entity.LandUse.builtRings(id), line = com.jrpetty.mcassistant.entity.LandUse.growthReach(id),
            from = com.jrpetty.mcassistant.entity.LandUse.farmFrom(id);
        LOG.info("[land100] stands {} rings out, keeps clear to {}, farmland from {}", rings, line, from);
        helper.assertTrue(rings == 4, "four in five of them inside the fourth ring: " + rings);
        helper.assertTrue(line < 150, "the growth line a ring past that: " + line);
        helper.assertTrue(from == 0, "the farmland still farmed: " + from);
        helper.succeed();
    }
}
