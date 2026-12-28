package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.HomeBuilders;
import com.jrpetty.mcassistant.entity.TownJobs;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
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
 * [homes79] The town's builders (HomeBuilders): a town with folk in tents sets hands to building, leaves its woodcutters and its
 * watch where they are, calls its builders to nothing else, and sends them back to their trades when everyone is housed; and a
 * lead seventy blocks out goes back to the building it leads.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class HomeBuildersGameTests {

    private static final String EMPTY = "empty";

    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "hbd01_builders")
    public static void hbd01_builders(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 556000, z = 60000;
        Kit.hold(level, x, z, 24);
        Kit.prepare(level, x, z, 24);
        BlockPos at = Kit.surface(level, x, z);
        AssistantEntity.StationTask[] trades = { AssistantEntity.StationTask.FARM, AssistantEntity.StationTask.FARM,
            AssistantEntity.StationTask.FARM, AssistantEntity.StationTask.FARM, AssistantEntity.StationTask.WOOD,
            AssistantEntity.StationTask.WOOD, AssistantEntity.StationTask.WOOD, AssistantEntity.StationTask.GUARD,
            AssistantEntity.StationTask.GUARD, AssistantEntity.StationTask.FISH, AssistantEntity.StationTask.FISH,
            AssistantEntity.StationTask.RANCH, AssistantEntity.StationTask.HAUL, AssistantEntity.StationTask.STORE };
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (AssistantEntity.StationTask t : trades) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, at, 0.0F);
            helper.assertTrue(f != null, "a folk");
            f.setJob(t);
            folk.add(f);
        }
        UUID v = folk.get(0).ownerId();
        Villages.tentedForTests(v, 0);
        HomeBuilders.lookForTests(level, v);
        helper.assertTrue(!HomeBuilders.any(v), "nobody in tents: no builders set aside");

        Villages.tentedForTests(v, 8);
        HomeBuilders.lookForTests(level, v);
        int on = 0;
        StringBuilder who = new StringBuilder();
        VillageFolkEntity builder = null;
        for (VillageFolkEntity f : folk) {
            if (!HomeBuilders.is(f)) continue;
            on++;
            builder = f;
            who.append(f.stationTask()).append(' ');
            helper.assertTrue(f.stationTask() != AssistantEntity.StationTask.WOOD && f.stationTask() != AssistantEntity.StationTask.GUARD
                && f.stationTask() != AssistantEntity.StationTask.HAUL && f.stationTask() != AssistantEntity.StationTask.STORE,
                "never a woodcutter, the watch, the courier or the storekeeper: " + f.stationTask());
        }
        Kit.log("hbd01 eight of fourteen in tents: homes first " + Villages.homesFirst(v) + ", crews " + Villages.crewsAllowed(v) + ", builders " + on + ": " + who);
        helper.assertTrue(on == Villages.crewsAllowed(v) && on >= 1, "a hand for every crew: " + on + " of " + Villages.crewsAllowed(v));
        helper.assertTrue(!TownJobs.fitForTests(builder, "streets") && !TownJobs.fitForTests(builder, "beds"), "called to no street and no beds");
        helper.assertTrue(TownJobs.fitForTests(builder, "groundworks") && TownJobs.fitForTests(builder, "groundworks/2"),
            "but to the ground for the next building, whichever crew's");

        Villages.tentedForTests(v, 0);
        HomeBuilders.lookForTests(level, v);
        helper.assertTrue(!HomeBuilders.is(builder), "everyone housed: back to its trade");
        helper.succeed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "hbd02_back_to_it")
    public static void hbd02_back_to_it(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 558000, z = 60000;
        Kit.hold(level, x, z, 88);
        Kit.prepare(level, x, z, 88);
        BlockPos at = Kit.surface(level, x, z);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < 4; i++) folk.add(VillageFolkSpawnerBlock.raise(level, at, 0.0F));
        UUID v = folk.get(0).ownerId();
        long now = level.getGameTime();
        VillageFolkEntity lead = folk.get(1), passer = folk.get(2);
        BlockPos out = Kit.surface(level, x + 70, z);
        lead.teleportTo(out.getX() + 0.5, out.getY(), out.getZ() + 0.5);
        passer.teleportTo(out.getX() + 2.5, out.getY(), out.getZ() + 0.5);
        helper.assertTrue(Villages.isLead(v, lead.getUUID(), now), "it leads the building");
        Villages.retryIn(v, now, 0L);
        passer.villageWorkForTests();                                    // (first: the lead's look sets aside what it cannot afford)
        String passed = passer.buildNoteForTests();
        lead.villageWorkForTests();
        String led = lead.buildNoteForTests();
        Kit.log("hbd02 seventy out: the lead \"" + led + "\"; a passer-by \"" + passed + "\"");
        helper.assertTrue(led != null && !led.contains("too far"), "the lead takes its building up again from where it stands: " + led);
        helper.assertTrue(passed != null && passed.contains("too far"), "a passer-by seventy out does not: " + passed);
        helper.succeed();
    }
}
