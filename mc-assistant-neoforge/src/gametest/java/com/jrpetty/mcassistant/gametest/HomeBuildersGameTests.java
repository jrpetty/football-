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

    /** A hungry town whose homes wait on logs keeps one woodcutter in seven at the trees; with homes in hand it sends all but one. */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "hbd03_axes_kept")
    public static void hbd03_axes_kept(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 564000, z = 60000;
        Kit.hold(level, x, z, 48);
        Kit.prepare(level, x, z, 48);
        BlockPos at = Kit.surface(level, x, z);
        List<VillageFolkEntity> axes = new ArrayList<>();
        VillageFolkEntity any = null;
        for (int i = 0; i < 21; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, at, 0.0F);
            helper.assertTrue(f != null, "a folk");
            f.setJob(i < 6 ? AssistantEntity.StationTask.WOOD : i < 10 ? AssistantEntity.StationTask.FARM : AssistantEntity.StationTask.FISH);
            if (i < 6) axes.add(f);
            any = f;
        }
        UUID v = any.ownerId();
        Villages.tentedForTests(v, 14);
        Villages.timberShortForTests(v, true);
        for (VillageFolkEntity f : axes) f.turnedToTheFieldsForTests();
        int kept = axesOf(axes);
        Villages.timberShortForTests(v, false);
        for (VillageFolkEntity f : axes) if (f.stationTask() == AssistantEntity.StationTask.WOOD) f.turnedToTheFieldsForTests();
        int after = axesOf(axes);
        Kit.log("hbd03 six woodcutters of twenty-one, no food: " + kept + " kept while homes wait on logs, " + after + " when they do not");
        helper.assertTrue(kept == 3, "three of the six stay at the trees while homes wait on logs: " + kept);
        helper.assertTrue(after < kept, "and with no home waiting on logs more go to the fields: " + after);
        Villages.timberShortForTests(v, true);
        helper.assertTrue(Villages.vacancy(v) == AssistantEntity.StationTask.WOOD,
            "short of axes while homes wait on logs: the woods before any craft: " + Villages.vacancy(v));
        Villages.tentedForTests(v, 0);
        helper.assertTrue(Villages.vacancy(v) != AssistantEntity.StationTask.WOOD, "everybody housed: the trades nobody does first, as ever");
        helper.succeed();
    }

    private static int axesOf(List<VillageFolkEntity> folk) {
        int n = 0;
        for (VillageFolkEntity f : folk) if (f.stationTask() == AssistantEntity.StationTask.WOOD) n++;
        return n;
    }

    /** A creeper in a woodcutter's wood sends it indoors; one it has braved does not send it in again. */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "hbd04_creeper_braved")
    public static void hbd04_creeper_braved(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(3000);
        int x = 566000, z = 60000;
        Kit.hold(level, x, z, 48);
        Kit.prepare(level, x, z, 48);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x, z), 0.0F);
        helper.assertTrue(f != null, "a folk");
        f.setNoAi(true);
        f.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(Kit.surface(level, x + 24, z), 14, 8), "the wood");
        net.minecraft.world.entity.monster.Creeper c = net.minecraft.world.entity.EntityType.CREEPER.create(level);
        helper.assertTrue(c != null, "a creeper");
        BlockPos in = Kit.surface(level, x + 26, z);
        c.moveTo(in.getX() + 0.5, in.getY(), in.getZ() + 0.5, 0F, 0F);
        c.setNoAi(true);
        c.setPersistenceRequired();
        level.addFreshEntity(c);
        helper.runAfterDelay(5, () -> {
            boolean onShift = f.onShift();
            boolean first = com.jrpetty.mcassistant.entity.WatchClears.dangerForTests(f, level, null);
            boolean braved = com.jrpetty.mcassistant.entity.WatchClears.dangerForTests(f, level, c);
            Kit.log("hbd04 on shift " + onShift + ", a creeper in its wood: away " + first + ", once braved: away " + braved);
            c.discard();
            helper.assertTrue(first, "a creeper in its wood sends it indoors (on shift " + onShift + ")");
            helper.assertTrue(!braved, "and one it has braved does not send it in again");
            helper.succeed();
        });
    }

    /** Two woodcutters to a wood when there is none of its own to be had, and not three; and none where nothing stands. */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "hbd05_a_wood_shared")
    public static void hbd05_a_wood_shared(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 568000, z = 60000;
        Kit.hold(level, x, z, 64);
        Kit.prepare(level, x, z, 64);
        BlockPos at = Kit.surface(level, x, z);
        VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, at, 0.0F), second = VillageFolkSpawnerBlock.raise(level, at, 0.0F),
            third = VillageFolkSpawnerBlock.raise(level, at, 0.0F);
        helper.assertTrue(first != null && second != null && third != null, "three folk");
        for (VillageFolkEntity f : List.of(first, second, third)) f.setJob(AssistantEntity.StationTask.WOOD);
        BlockPos wood = Kit.surface(level, x + 40, z);
        first.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(wood, 14, 8), "the wood");
        helper.assertTrue(second.sharedWoodForTests() == null, "nothing standing there: nothing to share");
        for (int dx = -3; dx <= 3; dx += 3) for (int dz = -3; dz <= 3; dz += 3) for (int dy = 0; dy < 4; dy++) {
            level.setBlockAndUpdate(wood.offset(dx, dy, dz), net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState());
        }
        BlockPos p = second.sharedWoodForTests();
        Kit.log("hbd05 the wood at " + wood + ", shared at " + p);
        helper.assertTrue(p != null && Math.abs(p.getX() - wood.getX()) <= 10 && Math.abs(p.getZ() - wood.getZ()) <= 10, "the mate's wood: " + p);
        second.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(p, 14, 8), "the wood");
        helper.assertTrue(third.sharedWoodForTests() == null, "and no third on it");
        helper.succeed();
    }
}
