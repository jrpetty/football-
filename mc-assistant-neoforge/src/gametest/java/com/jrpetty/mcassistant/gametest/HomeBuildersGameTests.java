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
        level.setDayTime(3600);                                                // well into the morning: at eight on the dot some are yet to start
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
        com.jrpetty.mcassistant.entity.Market.hungryForTests(v, false);        // (fourteen folk with an empty larder may read as hungry by now)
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

        // [0.382.0] A hungry town: those that feed it stay at it. Nobody set to the homes out of the fields; its smelter is.
        com.jrpetty.mcassistant.entity.Market.hungryForTests(v, true);
        Villages.tentedForTests(v, 8);
        HomeBuilders.lookForTests(level, v);
        List<VillageFolkEntity> none = folk.stream().filter(HomeBuilders::is).toList();
        VillageFolkEntity smelter = VillageFolkSpawnerBlock.raise(level, at, 0.0F);
        smelter.setJob(AssistantEntity.StationTask.SMELT);
        for (int t = 3600; smelter.breakNowForTests() && t < 9000; t += 300) level.setDayTime(t);      // not on its break
        HomeBuilders.lookForTests(level, v);
        boolean its = HomeBuilders.is(smelter);
        long fed = folk.stream().filter(HomeBuilders::is).count();
        com.jrpetty.mcassistant.entity.Market.hungryForTests(v, false);
        HomeBuilders.lookForTests(level, v);
        long after = folk.stream().filter(HomeBuilders::is).count() + (HomeBuilders.is(smelter) ? 1 : 0);
        Kit.log("hbd01 hungry: set from the fields " + none.size() + ", then the smelter " + its + " and " + fed + "; fed again, " + after + " of " + Villages.crewsAllowed(v));
        helper.assertTrue(none.isEmpty() && its && fed == 0, "a hungry town's farmers kept at the food, its smelter at the homes: " + none.size() + ", " + its + ", " + fed
            + (smelter.offWorkNow() ? " (the smelter off work: " + smelter.offWorkWhy() + ")" : ""));
        helper.assertTrue(after == Villages.crewsAllowed(v), "with food put by, a hand for every crew again: " + after);
        helper.succeed();
    }

    /**
     * [builders439] A town of forty and more with nobody in a tent keeps a builder all the same (its library and its bank want raising by
     * somebody), one and not a crew for every building it may have; and let go to its trade once the town is smaller than that.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "hbd18_a_town_housed")
    public static void hbd18_a_town_housed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(3600);
        int x = 3858000, z = 60000;
        Kit.hold(level, x, z, 24);
        Kit.prepare(level, x, z, 24);
        BlockPos at = Kit.surface(level, x, z);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < 44; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, at, 0.0F);
            helper.assertTrue(f != null, "a folk");
            f.setJob(i < 30 ? AssistantEntity.StationTask.FARM : i < 40 ? AssistantEntity.StationTask.GUARD : AssistantEntity.StationTask.HAUL);
            folk.add(f);
        }
        UUID v = folk.get(0).ownerId();
        com.jrpetty.mcassistant.entity.Market.hungryForTests(v, false);
        Villages.tentedForTests(v, 0);
        HomeBuilders.lookForTests(level, v);
        List<VillageFolkEntity> on = folk.stream().filter(HomeBuilders::is).toList();
        Kit.log("hbd18 " + Villages.headcount(v) + " folk, nobody in tents: builders " + on.size() + ", crews " + Villages.crewsAllowed(v));
        helper.assertTrue(on.size() == 1 && on.get(0).stationTask() == AssistantEntity.StationTask.FARM, "one builder, out of the fields: " + on.size());
        Villages.tentedForTests(v, 20);
        HomeBuilders.lookForTests(level, v);
        long many = folk.stream().filter(HomeBuilders::is).count();
        int crews = Villages.crewsAllowed(v);
        helper.assertTrue(many == crews && HomeBuilders.is(on.get(0)), "folk in tents: a hand for every crew: " + many + " of " + crews);
        Villages.tentedForTests(v, 0);
        HomeBuilders.lookForTests(level, v);
        long left = folk.stream().filter(HomeBuilders::is).count();
        helper.assertTrue(left == 1, "housed again: one of them, the rest at their trades: " + left);
        for (VillageFolkEntity f : folk) f.discard();
        helper.succeed();
    }

    /**
     * [bare439] A house with its walls and its roof up and not a pane in its windows, its builder without any glass: it is on the town's books as
     * built, and the builder has not walked round the empty windows to find it has nothing for them. (It was given up, for another lot.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 700, batch = "hbd19_only_the_glass_to_come")
    public static void hbd19_only_the_glass_to_come(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(3000);
        int x = 3862000, z = 60000;
        Kit.hold(level, x, z, 48);
        Kit.prepare(level, x, z, 48);
        VillageFolkEntity b = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x, z), 0.0F);
        UUID id = b.ownerId();
        net.minecraft.core.Direction north = net.minecraft.core.Direction.NORTH;
        BlockPos at = BuildAuditGameTests.siteOn(level, "house", x + 30, z, north);
        com.jrpetty.mcassistant.entity.goal.BuildGoal.stamp(level, "house", at, north, 13,
            com.jrpetty.mcassistant.Showcase.painter(com.jrpetty.mcassistant.Showcase.OAK));
        int panes = 0;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-12, 0, -12), at.offset(12, 16, 12))) {
            if (!(level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.IronBarsBlock)) continue;
            level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
            panes++;
        }
        final int gone = panes;
        b.setJob(AssistantEntity.StationTask.STORE);
        b.setAutonomous(false);
        b.clearQueue();
        b.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 32));
        b.enqueue(com.jrpetty.mcassistant.entity.Job.buildAt("house", at, north, 0));
        BlockPos from = b.blockPosition();
        helper.onEachTick(() -> {
            long now = helper.getTick();
            if (now < 5 || now % 5 != 0) return;
            boolean built = Villages.hasBuilt(id, "house");
            if (!built && now < 680) return;
            Kit.log("hbd19 at " + now + ": " + gone + " panes out; built " + built + "; walked " + (int) Math.sqrt(b.blockPosition().distSqr(from)) + "; " + b.debugLine());
            helper.assertTrue(gone > 0 && built, "a house but for its glass is built: " + built + " (" + gone + " panes out)");
            helper.assertTrue(b.blockPosition().distSqr(from) < 12 * 12, "no walk to the empty windows: " + b.blockPosition().distSqr(from));
            helper.succeed();
        });
    }

    /**
     * [0.381.0] A builder not at hand (its break, nothing to eat, an afternoon at home) does not keep everybody else off the
     * town's buildings, and gives its place to another; one that is at hand keeps it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "hbd05_absent_builder")
    public static void hbd05_absent_builder(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(4000);
        int x = 568000, z = 60000;
        Kit.hold(level, x, z, 24);
        Kit.prepare(level, x, z, 24);
        BlockPos at = Kit.surface(level, x, z);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, at, 0.0F);
            f.setJob(i < 8 ? AssistantEntity.StationTask.FARM : i < 12 ? AssistantEntity.StationTask.WOOD : AssistantEntity.StationTask.FISH);
            folk.add(f);
        }
        UUID v = folk.get(0).ownerId();
        com.jrpetty.mcassistant.entity.Market.hungryForTests(v, false);        // (an empty larder may read as hungry by now, and its farmers stay at the food)
        Villages.tentedForTests(v, 8);
        HomeBuilders.lookForTests(level, v);
        List<VillageFolkEntity> first = folk.stream().filter(HomeBuilders::is).toList();
        long now = level.getGameTime();
        boolean fresh = HomeBuilders.atHand(v, now), hourOn = HomeBuilders.atHand(v, now + 700L);
        for (VillageFolkEntity f : first) HomeBuilders.answeredForTests(f, now - 1300L);
        boolean gone = HomeBuilders.atHand(v, now);
        HomeBuilders.lookForTests(level, v);
        List<VillageFolkEntity> second = folk.stream().filter(HomeBuilders::is).toList();
        for (VillageFolkEntity f : second) HomeBuilders.answeredForTests(f, now - 1000L);
        HomeBuilders.lookForTests(level, v);
        List<VillageFolkEntity> third = folk.stream().filter(HomeBuilders::is).toList();
        Kit.log("hbd05 builders " + first.size() + ", at hand when set " + fresh + ", not looked in for 700 ticks " + hourOn + ", for 1300 " + gone
            + "; then " + second.size() + " others " + second.stream().noneMatch(first::contains) + "; those kept " + third.equals(second));
        helper.assertTrue(!first.isEmpty() && fresh, "builders set, and at hand to begin with");
        helper.assertTrue(!hourOn && !gone, "none at hand: the building is anybody's");
        helper.assertTrue(second.size() == first.size() && second.stream().noneMatch(first::contains), "others in their place: " + second.size());
        helper.assertTrue(third.equals(second), "one that looks in keeps its place");
        helper.succeed();
    }

    /**
     * [0.381.0] A builder with its own field seventy blocks off, set out for the stores for a house: it is not walked home on the
     * way, and has the house going up inside a quarter of a day.
     */
    @GameTest(template = EMPTY, timeoutTicks = 7000, batch = "hbd06_off_the_leash")
    public static void hbd06_off_the_leash(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1500);
        int x = 570000, z = 60000;
        Kit.hold(level, x, z, 96);
        Kit.prepare(level, x, z, 96);
        BlockPos at = Kit.surface(level, x, z);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < 14; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, at, 0.0F);
            f.setJob(i < 12 ? AssistantEntity.StationTask.WOOD : AssistantEntity.StationTask.FISH);
            folk.add(f);
        }
        UUID v = folk.get(0).ownerId();
        Villages.tentedForTests(v, 8);
        Kit.stockForGrowth(level, Villages.get(v));                       // [ci434] (a hungry town leaves its fishers to their fishing)
        HomeBuilders.lookForTests(level, v);
        List<VillageFolkEntity> builders = folk.stream().filter(HomeBuilders::is).toList();
        helper.assertTrue(!builders.isEmpty(), "a builder");
        BlockPos far = Kit.surface(level, x + 70, z);
        for (VillageFolkEntity b : builders) {
            b.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(far, 4, 8), "Field");
            b.teleportTo(x + 40.5, Kit.surface(level, x + 40, z).getY(), z + 0.5);
        }
        final int[] home = { 0 }, bound = { 0 };
        final boolean[] raising = { false };
        final java.util.Set<UUID> ever = new java.util.HashSet<>();
        helper.onEachTick(() -> {
            long t = helper.getTick();
            Villages.tentedForTests(v, 8);
            if (t % 200 == 1) Kit.stockForGrowth(level, Villages.get(v));
            // (Whoever has the post now: it goes to another when one is away from it a while.)
            // [reload431] And whoever has had it: the town counts its tents itself now and then, finds none and lets its builders go for a moment.
            for (AssistantEntity a : Villages.folkOf(v)) if (HomeBuilders.is(a)) ever.add(a.getUUID());
            List<VillageFolkEntity> all = Villages.folkOf(v).stream().filter(a -> a instanceof VillageFolkEntity && ever.contains(a.getUUID())).map(a -> (VillageFolkEntity) a).toList();
            for (VillageFolkEntity b : all) {
                if (b.boundForTests()) {
                    bound[0]++;
                    String brain = b.brainNoteForBooks();
                    if (brain != null && brain.startsWith("walking back to the plot")) home[0]++;
                }
                if (b.peekJob() != null && b.peekJob().type() == com.jrpetty.mcassistant.entity.Job.Type.BUILD) raising[0] = true;
            }
            // [ci433] (or another hand of the town's, who came by the stores first: the house is begun, whoever leads it)
            for (AssistantEntity a : Villages.folkOf(v)) if (a.peekJob() != null && a.peekJob().type() == com.jrpetty.mcassistant.entity.Job.Type.BUILD) raising[0] = true;
            if (!raising[0] && t < 6800) return;
            String notes = all.stream().map(b -> b.buildNoteForTests()).toList().toString();
            Kit.log("hbd06 at " + t + ": raising " + raising[0] + ", bound for it " + bound[0] + " ticks, sent home meanwhile " + home[0] + "; last notes " + notes);
            helper.assertTrue(raising[0], "a building begun: " + notes);
            helper.assertTrue(home[0] == 0, "never walked home on its way to it (" + bound[0] + " ticks): " + home[0]);
            helper.succeed();
        });
    }

    /**
     * [0.381.0] A town with water all round it, sixty blocks out. The hall's ground, where no lot of its plan will do, is never set out
     * over the water; and a hall set out there by an older version is given up and set out where the town can walk to it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 9000, batch = "hbd10_over_the_water")
    public static void hbd10_over_the_water(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        level.setDayTime(2000);
        int x = 580000, z = 60000;
        Kit.hold(level, x, z, 120);
        Kit.prepare(level, x, z, 120);
        BlockPos heart = Kit.surface(level, x, z);
        for (int d = -62; d <= 62; d++) {
            for (int w = 58; w <= 62; w++) {
                for (int y = 1; y <= 3; y++) {
                    for (BlockPos p : new BlockPos[]{ heart.offset(d, -y, w), heart.offset(d, -y, -w), heart.offset(w, -y, d), heart.offset(-w, -y, d) })
                        level.setBlock(p, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 2);
                }
            }
        }
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        UUID v = f.ownerId();
        Villages.Village town = Villages.get(v);
        com.jrpetty.mcassistant.village.Ledger.built(v, "house", heart.offset(46, 0, 0), net.minecraft.core.Direction.EAST);
        final Villages.Site[] edge = { null };
        final BlockPos over = Kit.surface(level, x - 90, z);
        helper.runAtTickTime(700, () -> {
            for (int i = 0; i < 8 && edge[0] == null; i++) edge[0] = com.jrpetty.mcassistant.entity.AgeSites.edgeForTests(level, town, "hall");
            helper.assertTrue(edge[0] != null, "ground for the hall in a town with water all round");
            int off = Math.max(Math.abs(edge[0].anchor().getX() - x), Math.abs(edge[0].anchor().getZ() - z));
            Kit.log("hbd10 the hall's ground " + edge[0].anchor().toShortString() + ", " + off + " from the heart (the water at 58)");
            helper.assertTrue(off <= 50, "all of it on the town's own side of the water: " + off);
            Villages.holdPrivateSite(v, "hall", new Villages.Site(over, net.minecraft.core.Direction.WEST, 0));
        });
        final boolean[] seen = { false };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 720 || t % 50 != 0) return;
            Villages.Site s = Villages.siteFor(level, v, "hall");
            if (s != null && s.anchor().equals(over)) seen[0] = true;
            if ((s == null || s.anchor().equals(over)) && t < 8900) return;
            Kit.log("hbd10 the hall held over the water " + seen[0] + "; by " + t + " it goes to " + (s == null ? "nowhere" : s.anchor().toShortString()));
            helper.assertTrue(seen[0], "held there to begin with");
            helper.assertTrue(s != null && Math.max(Math.abs(s.anchor().getX() - x), Math.abs(s.anchor().getZ() - z)) <= 50, "set out again on the town's own side");
            helper.succeed();
        });
    }

    /**
     * [0.381.0] A town on a long slope with no level place for its hall: the slope that wants least earth moved, and the hands level it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "hbd13_on_a_slope")
    public static void hbd13_on_a_slope(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 586000, z = 60000;
        Kit.hold(level, x, z, 100);
        Kit.prepare(level, x, z, 100);
        BlockPos heart = Kit.surface(level, x, z);
        for (int dx = 14; dx <= 84; dx++) for (int dz = -84; dz <= 84; dz++) for (int y = 0; y < (dx - 10) / 4; y++) slopeAt(level, heart.offset(dx, y, dz));
        for (int dx = -84; dx <= -14; dx++) for (int dz = -84; dz <= 84; dz++) for (int y = 0; y < (-dx - 10) / 4; y++) slopeAt(level, heart.offset(dx, y, dz));
        for (int dz = 14; dz <= 84; dz++) for (int dx = -13; dx <= 13; dx++) for (int y = 0; y < (dz - 10) / 4; y++) { slopeAt(level, heart.offset(dx, y, dz)); slopeAt(level, heart.offset(dx, y, -dz)); }
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        Villages.Village town = Villages.get(f.ownerId());
        helper.runAtTickTime(60, () -> {
            Villages.Site s = null;
            for (int i = 0; i < 8 && s == null; i++) s = com.jrpetty.mcassistant.entity.AgeSites.edgeForTests(level, town, "hall");
            helper.assertTrue(s != null, "ground for the hall in a town on a slope");
            int[] box = com.jrpetty.mcassistant.entity.goal.BuildGoal.box("hall", s.anchor(), s.facing(), false);
            int off = offLevel(level, box, s.anchor().getY());
            boolean ready = com.jrpetty.mcassistant.entity.GroundCrew.lotReady(level, town, "hall", s);
            int left = offLevel(level, box, s.anchor().getY());
            Kit.log("hbd13 the hall's ground on the slope " + s.anchor().subtract(heart).toShortString() + " from the heart: " + off
                + " columns off its level; levelled at once " + ready + ", " + left + " left");
            helper.assertTrue(off > 0, "a slope to begin with");
            helper.assertTrue(!ready || left == 0, "a hand called to level it, or it is level: " + left + " columns off");
            helper.succeed();
        });
    }

    private static int offLevel(ServerLevel level, int[] box, int y) {
        int n = 0;
        for (int x = box[0]; x <= box[1]; x++) for (int z = box[2]; z <= box[3]; z++)
            if (com.jrpetty.mcassistant.entity.goal.BuildGoal.groundTop(level, x, z) != y) n++;
        return n;
    }

    private static void slopeAt(ServerLevel level, BlockPos p) {
        level.setBlock(p, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 2 | 16);
    }

    /**
     * [0.381.0] A hole under the turf with a torch in it (a square raised over its founding camp): nobody's walk ends in it, and one
     * shut in there is up in the open again within seconds.
     */
    @GameTest(template = EMPTY, timeoutTicks = 900, batch = "hbd11_shut_in")
    public static void hbd11_shut_in(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 582000, z = 60000;
        Kit.hold(level, x, z, 40);
        Kit.prepare(level, x, z, 40);
        BlockPos heart = Kit.surface(level, x, z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        // The ground raised three round a hole two high, a torch at the bottom of it.
        BlockPos hole = Kit.surface(level, x + 20, z);
        for (BlockPos p : BlockPos.betweenClosed(hole.offset(-6, 0, -6), hole.offset(6, 2, 6))) level.setBlock(p, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 2);
        level.setBlock(hole, net.minecraft.world.level.block.Blocks.TORCH.defaultBlockState(), 2);
        level.setBlock(hole.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
        helper.runAtTickTime(20, () -> {
            helper.assertTrue(com.jrpetty.mcassistant.entity.FolkLod.sealed(level, hole), "a hole in the ground is one");
            helper.assertTrue(!com.jrpetty.mcassistant.entity.FolkLod.sealed(level, heart), "the open ground is not");
            BlockPos end = com.jrpetty.mcassistant.entity.FolkLod.standAtForTests(level, hole, f.position());
            helper.assertTrue(end == null || end.getY() > hole.getY() + 1, "no walk ends in it: " + end);
            f.teleportTo(hole.getX() + 0.5, hole.getY(), hole.getZ() + 0.5);
        });
        helper.runAtTickTime(40, () -> helper.succeedWhen(() -> {
            helper.assertTrue(level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, f.getBlockX(), f.getBlockZ()) <= f.getBlockY() + 1,
                "up in the open: " + f.blockPosition().toShortString() + ", the hole " + hole.toShortString());
        }));
    }

    /** [0.381.0] On a dirt path by the river it does not hop at the river; at a block in its way it does, and at a slab (a step) it does not. */
    @GameTest(template = "empty", timeoutTicks = 100, batch = "hbd16_no_hop_at_the_river")
    public static void hbd16_no_hop_at_the_river(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 596000, z = 60000;
        Kit.hold(level, x, z, 32);
        Kit.prepare(level, x, z, 32);
        BlockPos heart = Kit.surface(level, x, z), ground = heart.below(), ahead = ground.relative(net.minecraft.core.Direction.EAST);
        level.setBlock(ground, net.minecraft.world.level.block.Blocks.DIRT_PATH.defaultBlockState(), 2);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 270.0F);
        boolean[] hops = new boolean[4];
        for (int k = 0; k < 4; k++) {
            level.setBlock(ahead, (k == 0 ? net.minecraft.world.level.block.Blocks.WATER : net.minecraft.world.level.block.Blocks.DIRT).defaultBlockState(), 2);
            level.setBlock(ahead.above(), (k == 2 ? net.minecraft.world.level.block.Blocks.COBBLESTONE : k == 3 ? net.minecraft.world.level.block.Blocks.COBBLESTONE_SLAB
                : net.minecraft.world.level.block.Blocks.AIR).defaultBlockState(), 2);
            f.moveTo(x + 0.5, ground.getY() + 0.9375, z + 0.5, 270.0F, 0.0F);
            hops[k] = f.hopsAtWhatIsAheadForTests();
        }
        Kit.log("hbd16 hops at: the river " + hops[0] + ", level ground " + hops[1] + ", a block " + hops[2] + ", a slab " + hops[3]);
        helper.assertTrue(!hops[0], "not at the river");
        helper.assertTrue(!hops[1], "not at level ground");
        helper.assertTrue(hops[2], "at a block in its way");
        helper.assertTrue(!hops[3], "not at a slab");
        helper.succeed();
    }

    /**
     * [0.381.0] A folk at the edge of a hill, looking out over the drop: sent somewhere below out of everybody's sight, or back the other
     * way on its feet, its walk is not stopped for the drop in front of its nose (it was, every few ticks, and it stood there for good).
     */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "hbd15_off_the_hill")
    public static void hbd15_off_the_hill(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 592000, z = 60000;
        Kit.hold(level, x, z, 80);
        Kit.prepare(level, x, z, 80);
        BlockPos heart = Kit.surface(level, x, z);
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) for (int y = 0; y < 10; y++)
            level.setBlock(heart.offset(dx, y, dz), net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 2);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart.offset(0, 10, 0), 90.0F);
        BlockPos below = heart.offset(-44, 0, 0), back = heart.offset(4, 10, 0);
        helper.runAtTickTime(20, () -> {
            boolean[] kept = new boolean[2], began = new boolean[2];
            for (int k = 0; k < 2; k++) {
                f.getNavigation().stop();
                f.moveTo(x - 3.5, heart.getY() + 10, z + 0.5, 90.0F, 0.0F);
                f.setOnGround(true);
                com.jrpetty.mcassistant.entity.FolkLod.liveForTests(k == 0);
                BlockPos to = k == 0 ? below : back;
                f.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.9D);
                began[k] = !f.getNavigation().isDone();
                f.mindTheDropForTests();
                kept[k] = !f.getNavigation().isDone();
            }
            com.jrpetty.mcassistant.entity.FolkLod.liveForTests(false);
            Kit.log("hbd15 facing the drop: sent below, set out " + began[0] + ", still on its way " + kept[0] + "; sent back over the hill, set out "
                + began[1] + ", still on its way " + kept[1]);
            helper.assertTrue(began[0] && began[1], "both walks begun");
            helper.assertTrue(kept[0], "its way down to where it was sent goes on");
            helper.assertTrue(kept[1], "its walk the other way goes on");
            helper.succeed();
        });
    }

    /**
     * [0.381.0] Two well-trodden spots twenty blocks apart, and a folk sent on past them, asked again every second as the town's
     * work asks: it gets there (it went to and fro between the two).
     */
    @GameTest(template = "empty", timeoutTicks = 2600, batch = "hbd14_to_and_fro")
    public static void hbd14_to_and_fro(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        level.setDayTime(2000);
        int x = 588000, z = 60000;
        Kit.hold(level, x, z, 90);
        Kit.prepare(level, x, z, 90);
        BlockPos heart = Kit.surface(level, x, z);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        BlockPos far = heart.offset(-60, 0, 0);
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 40) return;
            f.trodForTests(heart.offset(2, 0, -10), 5000);
            f.trodForTests(heart.offset(2, 0, 10), 5000);
            f.boundForTests(20L);
            if (t % 20 == 0) f.walkTo(far, 0.9D);
            if (t % 200 == 0) Kit.log("hbd14 @" + t + " at " + (f.getBlockX() - x) + "," + (f.getBlockZ() - z) + " | " + f.brainNoteForBooks());
            if (f.blockPosition().distSqr(far) <= 25.0) {
                Kit.log("hbd14 there by " + t);
                helper.succeed();
            }
            if (t == 2500) helper.fail("never got past the two trodden spots: at " + (f.getBlockX() - x) + "," + (f.getBlockZ() - z));
        });
    }

    /**
     * [0.381.0] A long bank across the way with one end open: a folk sent to the far side of it goes round by the town's walk map, and
     * gets there. It used to walk up to the bank, stand, and turn back.
     */
    @GameTest(template = EMPTY, timeoutTicks = 5000, batch = "hbd12_the_way_round")
    public static void hbd12_the_way_round(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        level.setDayTime(2000);
        int x = 584000, z = 60000;
        Kit.hold(level, x, z, 110);
        Kit.prepare(level, x, z, 110);
        BlockPos heart = Kit.surface(level, x, z);
        for (int dz = -100; dz <= 60; dz++) {
            for (int w = 0; w < 3; w++) for (int y = 0; y < 5; y++) level.setBlock(heart.offset(-20 - w, y, dz), net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 2);
        }
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        BlockPos far = heart.offset(-60, 0, 0);
        final double[] nearest = { 1e9 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 40) return;
            f.boundForTests(20L);
            if (t % 20 == 0 && f.getNavigation().isDone()) f.walkTo(far, 0.9D);
            if (t % 250 == 0) Kit.log("hbd12 @" + t + " at " + (f.getBlockX() - x) + "," + (f.getBlockZ() - z) + ", next stop " + f.wayForTests(far) + ", walking to "
                + f.getNavigation().getTargetPos() + (f.getNavigation().isDone() ? " (done)" : "") + " | " + f.brainNoteForBooks());
            nearest[0] = Math.min(nearest[0], Math.sqrt(f.blockPosition().distSqr(far)));
            if (f.blockPosition().distSqr(far) <= 25.0) {
                Kit.log("hbd12 round the bank to the far side by " + t);
                helper.succeed();
            }
            if (t == 4900) helper.fail("never got to the far side: at " + (f.getBlockX() - x) + "," + (f.getBlockZ() - z) + ", nearest " + Math.round(nearest[0]) + " (" + f.brainNoteForBooks() + ")");
        });
    }

    /**
     * hbd34: [round469] A bank that is more than half a minute to the end of at a stroll, and the best trodden spots of the town a little way along it: whoever is on the way round keeps to it
     * till it is there. Every half minute it was off to the trodden spot again, and round again from there.
     */
    @GameTest(template = EMPTY, timeoutTicks = 4000, batch = "hbd34_keeps_to_the_way_round")
    public static void hbd34_keeps_to_the_way_round(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        level.setDayTime(2000);
        int x = 6192000, z = 60000;
        Kit.hold(level, x, z, 120);
        Kit.prepare(level, x, z, 120);
        BlockPos heart = Kit.surface(level, x, z);
        for (int dz = -104; dz <= 92; dz++) {
            for (int w = 0; w < 3; w++) for (int y = 0; y < 5; y++) level.setBlock(heart.offset(-24 - w, y, dz), net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 2);
        }
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        BlockPos far = heart.offset(-70, 0, 0);
        final double[] south = { 0, 0 };
        final int[] back = { 0 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 40) return;
            f.trodForTests(heart.offset(-18, 0, -28), 5000);
            f.trodForTests(heart.offset(-18, 0, 28), 5000);
            f.boundForTests(20L);
            if (t % 20 == 0 && f.getNavigation().isDone()) f.walkTo(far, 0.55D);
            double at = Math.abs(f.getZ() - z);
            if (at > south[0]) south[0] = at;
            if (f.getX() > x - 24 && at < south[0] - 20.0) { back[0]++; south[0] = at; }           // turned back from the way round
            if (t % 250 == 0) Kit.log("hbd34 @" + t + " at " + (f.getBlockX() - x) + "," + (f.getBlockZ() - z) + ", turned back " + back[0] + " times; next stop " + f.wayForTests(far));
            if (f.blockPosition().distSqr(far) <= 25.0) {
                Kit.log("hbd34 round the bank by " + t + ", turned back " + back[0] + " times");
                helper.assertTrue(back[0] == 0, "straight round, with no turning back: " + back[0]);
                helper.succeed();
            }
            if (t == 3900) helper.fail("never got round: at " + (f.getBlockX() - x) + "," + (f.getBlockZ() - z) + ", turned back " + back[0] + " times");
        });
    }

    /**
     * [round432] The same long bank, and the lot of a house on the far side of it: its builder goes round by the town's way and lays
     * the first of it there on its own feet. (It walked up to the bank, stood, and gave the lot up: "I can't get to the ground for it".)
     */
    @GameTest(template = EMPTY, timeoutTicks = 5000, batch = "hbd31_a_lot_the_long_way_round")
    public static void hbd31_a_lot_the_long_way_round(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        level.setDayTime(2000);
        int x = 6176000, z = 60000;
        Kit.hold(level, x, z, 110);
        Kit.prepare(level, x, z, 110);
        BlockPos heart = Kit.surface(level, x, z);
        for (int dz = -100; dz <= 60; dz++) {
            for (int w = 0; w < 3; w++) for (int y = 0; y < 5; y++) level.setBlock(heart.offset(-20 - w, y, dz), net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 2);
        }
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        BlockPos lot = heart.offset(-48, 0, 0);
        final boolean[] sent = { false }, jumped = { false };
        final BlockPos[] was = { f.blockPosition() };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 40) return;
            f.boundForTests(20L);
            if (!sent[0]) {
                if (t < 1000 && f.stepsLeft(lot) < 0) return;                 // (its town's walk map is a few seconds drawing)
                Kit.log("hbd31 sent @" + t + ", " + f.stepsLeft(lot) + " steps");
                sent[0] = true;
                was[0] = f.blockPosition();
                f.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.STORE);
                f.setAutonomous(false);
                BuildWorldGameTests.stock(f, null);
                f.clearQueue();
                f.enqueue(com.jrpetty.mcassistant.entity.Job.buildAt("house", lot, net.minecraft.core.Direction.NORTH, 0));
            }
            if (f.blockPosition().distSqr(was[0]) > 36.0) {
                jumped[0] = true;
                Kit.log("hbd31 @" + t + " from " + (was[0].getX() - x) + "," + (was[0].getZ() - z) + " to " + (f.getBlockX() - x) + "," + (f.getBlockZ() - z) + " | " + f.brainNoteForBooks());
            }
            was[0] = f.blockPosition();
            if (t % 250 == 0) Kit.log("hbd31 @" + t + " at " + (f.getBlockX() - x) + "," + (f.getBlockZ() - z) + ", " + f.stepsLeft(lot) + " steps left, job "
                + (f.peekJob() == null ? "-" : f.peekJob().type()) + " | " + f.brainNoteForBooks());
            if (f.blockPosition().distSqr(lot) <= 100.0) {
                Kit.log("hbd31 round the bank to its lot by " + t + (jumped[0] ? ", set down there" : ", on foot"));
                helper.assertTrue(!jumped[0], "it walked there, all the way");
                helper.succeed();
            }
            if (t > 60 && (f.peekJob() == null || f.peekJob().type() != com.jrpetty.mcassistant.entity.Job.Type.BUILD))
                helper.fail("gave it up at " + (f.getBlockX() - x) + "," + (f.getBlockZ() - z) + " (" + f.brainNoteForBooks() + ")");
            if (t == 4900) helper.fail("never got to its lot: at " + (f.getBlockX() - x) + "," + (f.getBlockZ() - z) + " (" + f.brainNoteForBooks() + ")");
        });
    }

    /** [0.381.0] A hand bound for a building stays by it; not bound any more, it goes back to its own ground. */
    @GameTest(template = EMPTY, timeoutTicks = 1500, batch = "hbd09_bound")
    public static void hbd09_bound(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 578000, z = 60000;
        Kit.hold(level, x, z, 80);
        Kit.prepare(level, x, z, 80);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x, z), 0.0F);
        f.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.FARM);
        f.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(Kit.surface(level, x + 60, z), 4, 8), "Field");
        // (Its first minute it may have a break, or its chest to set down: asked till nothing has it.)
        helper.onEachTick(() -> {
            long now = helper.getTick();
            if (now < 60 || now % 10 != 0) return;
            if (f.breakNowForTests()) level.setDayTime(level.getDayTime() + 200);
            String free = f.stationForTests();
            boolean leashed = free.startsWith("true: walking back to the plot");
            if (now % 200 == 0) Kit.log("hbd09 @" + now + " " + free + " | " + f.offWorkWhy() + " | " + f.debugLine());
            if (!leashed && now < 1490) return;
            f.boundForTests(400L);
            String bound = f.stationForTests();
            Kit.log("hbd09 at " + now + ", " + (int) Math.sqrt(f.blockPosition().distSqr(Kit.surface(level, x + 60, z))) + " blocks off its plot: " + free + "; bound for a building: " + bound);
            helper.assertTrue(leashed, "back to its plot when nothing calls it: " + free);
            helper.assertTrue(bound.startsWith("false:"), "left to its walk while bound: " + bound);
            // [bound439] And for as long as the walk is: a storehouse a hundred and seventy blocks off is more than half a minute away.
            helper.assertTrue(VillageFolkEntity.boundFor(20) == 600 && VillageFolkEntity.boundFor(173) >= 1500 && VillageFolkEntity.boundFor(9000) <= 4800,
                "the time a walk is given: " + VillageFolkEntity.boundFor(20) + ", " + VillageFolkEntity.boundFor(173));
            helper.succeed();
        });
    }

    /**
     * [0.381.0] Work for the town a long way out: the hand called to it gets there and does a turn at it. Its turn ran from the call,
     * the walk used it up, and ten blocks of digging for a hall a hundred and fifty blocks from the stores waited day after day.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6200, batch = "hbd08_the_far_plot")
    public static void hbd08_the_far_plot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(true, level.getServer());
        level.setDayTime(1500);
        int x = 576000, z = 60000;
        Kit.hold(level, x + 70, z, 100);
        Kit.prepare(level, x + 70, z, 100);
        VillageFolkEntity first = null;
        for (int i = 0; i < 8; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x - 4 + i, z), 0.0F);
            if (first == null) first = f;
        }
        final UUID v = first.ownerId();
        final BlockPos far = Kit.surface(level, x + 150, z);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        final int[] done = { 0 }, hands = { 0 };
        final long[] there = { -1 };
        final UUID[] last = { null };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t < 20 || t % 10 != 0) return;
            if (com.jrpetty.mcassistant.entity.TownJobs.atWork(level, Villages.get(v), com.jrpetty.mcassistant.entity.GroundCrew.WORKS, far, "digging a far plot")) {
                done[0]++;
                if (there[0] < 0) there[0] = t;
            }
            VillageFolkEntity h = com.jrpetty.mcassistant.entity.TownJobs.handAt(level, v, com.jrpetty.mcassistant.entity.GroundCrew.WORKS);
            if (h != null && !h.getUUID().equals(last[0])) { last[0] = h.getUUID(); hands[0]++; }
            // (Its turn over, or somebody else's begun.)
            boolean over = there[0] >= 0 && (h == null || hands[0] > 1);
            if (!over && t < 6000) return;
            Kit.log("hbd08 a plot 150 out: there at " + there[0] + ", " + done[0] + " pieces of work, its turn over at " + t + ", " + hands[0] + " hands called");
            helper.assertTrue(there[0] >= 0 && t - there[0] >= 2300, "a whole turn at the far plot from when it got there: there at " + there[0] + ", over at " + t);
            helper.succeed();
        });
    }

    /**
     * [0.381.0] A town far in debt, its day's allowance for the works spent: a house waits for tomorrow's money; the hall its next
     * age asks for does not, and whoever raises it draws its load. A hall that stands already is held to the allowance like the rest.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "hbd07_hall_on_credit")
    public static void hbd07_hall_on_credit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 574000, z = 60000;
        Kit.hold(level, x, z, 24);
        Kit.prepare(level, x, z, 24);
        VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x, z), 0.0F);
        UUID v = f.ownerId();
        long now = level.getGameTime();
        com.jrpetty.mcassistant.entity.TownBudget.roomForTests(v, 0L);
        boolean house = com.jrpetty.mcassistant.entity.TownBudget.worksWait(v, "house"), hall = com.jrpetty.mcassistant.entity.TownBudget.worksWait(v, "hall");
        boolean leads = Villages.leadForTests(v, f.getUUID(), "hall", now);
        Villages.upForTests(v, "hall");
        boolean second = com.jrpetty.mcassistant.entity.TownBudget.worksWait(v, "hall");
        com.jrpetty.mcassistant.entity.TownBudget.roomForTests(v, null);
        Kit.log("hbd07 the day's money spent: a house waits " + house + ", the hall waits " + hall + ", its builder draws for the age " + leads + "; a second hall waits " + second);
        helper.assertTrue(house, "a house waits for tomorrow's money");
        helper.assertTrue(!hall && leads, "the hall the next age asks for does not");
        helper.assertTrue(second, "one of each: the next is held to the day's money");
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
        for (VillageFolkEntity f : axes) f.firstLookAtTheLarderForTests();
        helper.assertTrue(axesOf(axes) == 6, "[reload431] a larder found bare at one look, as when a world is opened, sends nobody to the fields: " + axesOf(axes));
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
        // [raise466] And the pits as the woods: no stone put by and folk in tents, a miner is not called out for a scarecrow; but it is for the beds.
        VillageFolkEntity miner = any;
        miner.setJob(AssistantEntity.StationTask.MINE);
        Villages.stoneShortForTests(v, true);
        String scarecrow = com.jrpetty.mcassistant.entity.TownJobs.keptForTests(level, v, miner, "scarecrows"), beds = com.jrpetty.mcassistant.entity.TownJobs.keptForTests(level, v, miner, "beds");
        Villages.stoneShortForTests(v, false);
        String after2 = com.jrpetty.mcassistant.entity.TownJobs.keptForTests(level, v, miner, "scarecrows");
        Kit.log("hbd03 a miner asked for: the scarecrow \"" + scarecrow + "\", the beds \"" + beds + "\", the scarecrow with stone put by \"" + after2 + "\"");
        helper.assertTrue(scarecrow.contains("stone first"), "kept at the pits while the homes wait on stone: " + scarecrow);
        helper.assertTrue(!beds.contains("stone first") && !after2.contains("stone first"), "but not from the beds, nor with stone put by: " + beds + " / " + after2);
        Villages.tentedForTests(v, 0);
        helper.assertTrue(Villages.vacancy(v) != AssistantEntity.StationTask.WOOD, "everybody housed: the trades nobody does first, as ever");
        helper.succeed();
    }

    /**
     * [reload431] Sixteen farmers of twenty-one and nobody at the trees, three of them woodcutters by trade: with the larder bare they
     * stay in the fields, with sacks of bread put by they go back to the axe, and a farmer who never held one does not.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "hbd03b_back_to_the_axe")
    public static void hbd03b_back_to_the_axe(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 564000, z = 60600;
        Kit.hold(level, x, z, 48);
        Kit.prepare(level, x, z, 48);
        BlockPos at = Kit.surface(level, x, z);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < 21; i++) {
            VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, at, 0.0F);
            helper.assertTrue(f != null, "a folk");
            f.setJob(i < 16 ? AssistantEntity.StationTask.FARM : AssistantEntity.StationTask.FISH);
            f.tradeXpForTests(AssistantEntity.StationTask.WOOD, i < 3 ? 5000 : 0);
            f.tradeXpForTests(AssistantEntity.StationTask.FARM, 40);
            folk.add(f);
        }
        UUID v = folk.get(0).ownerId();
        Villages.timberShortForTests(v, false);
        var bare = folk.get(0).goesBackToForTests();
        AgeTrackGameTests.chestAt(level, Villages.get(v).centre().offset(3, 0, 3));
        if (level.getBlockEntity(Villages.get(v).centre().offset(3, 0, 3)) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity c)
            for (int i = 0; i < 27; i++) c.setItem(i, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 64));
        helper.runAfterDelay(30, () -> {
            var plenty = folk.get(0).goesBackToForTests();
            var farmer = folk.get(5).goesBackToForTests();
            Kit.log("hbd03b level " + folk.get(0).tradeLevel(AssistantEntity.StationTask.WOOD) + " woodcutter in the fields: larder bare " + bare + ", full " + plenty
                + "; a farmer born " + farmer + "; farmers over " + Villages.share(v, AssistantEntity.StationTask.FARM) + ", axes " + Villages.share(v, AssistantEntity.StationTask.WOOD));
            helper.assertTrue(bare == null, "with nothing put by it stays in the fields: " + bare);
            helper.assertTrue(plenty == AssistantEntity.StationTask.WOOD, "with plenty it goes back to the axe: " + plenty);
            helper.assertTrue(farmer == null, "a farmer by trade stays: " + farmer);
            helper.succeed();
        });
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

    /**
     * [0.382.0] While a sixth of a town's folk sleep in tents, one home at a time goes up on credit: the crew that began first has
     * it, a second home's crew and a tavern's wait on the day's money, and with nobody in tents nobody has it.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "hbd17_one_on_credit")
    public static void hbd17_one_on_credit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(3000);
        int x = 594000, z = 60000;
        Kit.hold(level, x, z, 32);
        Kit.prepare(level, x, z, 32);
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (int i = 0; i < 6; i++) folk.add(VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x + i * 2, z), 0.0F));
        UUID v = folk.get(0).ownerId(), a = folk.get(0).getUUID(), b = folk.get(1).getUUID(), c = folk.get(2).getUUID();
        long now = level.getGameTime();
        Villages.crewForTests(v, a, "house", now - 40);
        Villages.crewForTests(v, b, "terrace4", now - 20);
        Villages.crewForTests(v, c, "tavern", now - 60);
        Kit.Expect ok = new Kit.Expect();
        Villages.tentedForTests(v, 4);                                  // (four tents at the least: VillageMath.homesFirst)
        ok.that(Villages.onCreditForTests(v, a, now), "the home begun first is on credit");
        ok.that(!Villages.onCreditForTests(v, b, now), "the second is not");
        ok.that(!Villages.onCreditForTests(v, c, now), "nor a tavern, though it was begun before either");
        Villages.leaveTheLead(v, a);
        ok.that(Villages.onCreditForTests(v, b, now), "the first one up, the second has it");
        Villages.tentedForTests(v, 0);
        ok.that(!Villages.onCreditForTests(v, b, now), "nobody in tents: nobody has it");
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    /**
     * [0.382.0] The end of a shift: what a hand made goes to its relief on the same plot; the load it drew for a building stays with
     * it, and so does the building.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "hbd18_load_stays")
    public static void hbd18_load_stays(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(3000);
        int x = 598000, z = 60000;
        Kit.hold(level, x, z, 32);
        Kit.prepare(level, x, z, 32);
        VillageFolkEntity one = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x, z), 0.0F);
        VillageFolkEntity two = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x + 2, z), 0.0F);
        com.jrpetty.mcassistant.entity.WorkZone plot = com.jrpetty.mcassistant.entity.WorkZone.around(Kit.surface(level, x, z), 6, 8);
        for (VillageFolkEntity a : List.of(one, two)) {
            a.setJob(AssistantEntity.StationTask.FLETCHER);
            a.assignPlot(plot, "the bench");
            a.clearQueue();
            a.getInventoryItems().clear();
        }
        // Which of the two has the day and which the night goes by their ids: the relief is the one whose shift it is.
        boolean swap = !two.onShift();
        VillageFolkEntity f = swap ? two : one, relief = swap ? one : two;
        helper.assertTrue(relief.onShift(), "one of the two is on its shift");
        f.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 60));
        f.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_STAIRS, 40));
        f.insertItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER, 5));
        f.drewForBuildForTests();
        f.enqueue(com.jrpetty.mcassistant.entity.Job.buildAt("house", Kit.surface(level, x + 20, z), net.minecraft.core.Direction.NORTH, 0));
        f.handOverForTests();
        Kit.Expect ok = new Kit.Expect();
        ok.that(held(f, net.minecraft.world.item.Items.OAK_PLANKS) == 60 && held(f, net.minecraft.world.item.Items.OAK_STAIRS) == 40,
            "the house's planks and stairs kept: " + held(f, net.minecraft.world.item.Items.OAK_PLANKS) + ", " + held(f, net.minecraft.world.item.Items.OAK_STAIRS));
        ok.that(held(relief, net.minecraft.world.item.Items.LEATHER) == 5, "its own goods handed over: " + held(relief, net.minecraft.world.item.Items.LEATHER));
        ok.that(f.peekJob() != null && f.peekJob().type() == com.jrpetty.mcassistant.entity.Job.Type.BUILD && relief.peekJob() == null, "the building kept too");
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    private static int held(VillageFolkEntity f, net.minecraft.world.item.Item what) {
        int n = 0;
        for (net.minecraft.world.item.ItemStack s : f.getInventoryItems()) if (s.is(what)) n += s.getCount();
        return n;
    }
}
