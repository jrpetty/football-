package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.Founding;
import com.jrpetty.mcassistant.entity.Tidy;
import com.jrpetty.mcassistant.entity.Villages;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * [tidy6] The town kept clean: a town founded on rough, wooded ground and grown flat out for some days with
 * everything live, its mess counted every day by an onlooker (MessCensus) and put down to who made it.
 *
 * <p>Each on its own ground (x 1740000 to 1749999, z 77000), in a batch of its own.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class TownMessGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 77000;
    private static final double DAYS = Double.parseDouble(System.getProperty("mess.days", "8"));
    private static final int FOLK = Integer.getInteger("mess.folk", 40);

    /** A hillock of earth under turf, as the ground lies round a real town. */
    private static void hillock(ServerLevel level, int cx, int cz, int half, int height) {
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                int ring = Math.max(Math.abs(dx), Math.abs(dz));
                int h = (int) Math.floor(height * (1.0 - ring / (double) (half + 1)));
                if (h <= 0) continue;
                BlockPos g = Kit.surface(level, cx + dx, cz + dz);
                level.setBlock(g.below(), Blocks.DIRT.defaultBlockState(), 2);
                for (int i = 0; i < h; i++) level.setBlock(g.above(i), (i == h - 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), 2);
            }
        }
    }

    /** Rolling ground, as the world lays it out: a block or two down here, three or four up there, under turf. */
    private static void rolling(ServerLevel level, int cx, int cz, int r) {
        for (int x = cx - r; x <= cx + r; x++) {
            for (int z = cz - r; z <= cz + r; z++) {
                double n = 2.2 * Math.sin(x / 11.0) + 1.8 * Math.cos(z / 9.0) + 1.3 * Math.sin((x + z) / 7.0);
                int h = Math.max(-2, Math.min(5, (int) Math.round(n)));
                if (h == 0) continue;
                BlockPos top = Kit.surface(level, x, z).below();
                if (h > 0) {
                    level.setBlock(top, Blocks.DIRT.defaultBlockState(), 2);
                    for (int i = 1; i <= h; i++) level.setBlock(top.above(i), (i == h ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), 2);
                } else {
                    for (int i = 0; i < -h; i++) level.setBlock(top.below(i), Blocks.AIR.defaultBlockState(), 2);
                    level.setBlock(top.below(-h), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                }
            }
        }
    }

    /** Rough wooded ground round the town to be: wild trees (leaves that decay), hillocks, a patch of sand and gravel. */
    private static void rough(ServerLevel level, int cx, int cz) {
        RandomSource rnd = RandomSource.create(4242);
        for (int i = 0; i < 70; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, r = 42 + rnd.nextDouble() * 60;
            Kit.wildTree(level, cx + (int) (Math.cos(a) * r), cz + (int) (Math.sin(a) * r));
        }
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3 + 0.4, r = 60 + rnd.nextInt(25);
            hillock(level, cx + (int) (Math.cos(a) * r), cz + (int) (Math.sin(a) * r), 6, 4);
        }
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                level.setBlock(Kit.surface(level, cx + 48 + dx, cz - 48 + dz).below(), Blocks.SAND.defaultBlockState(), 2);
                level.setBlock(Kit.surface(level, cx - 48 + dx, cz + 48 + dz).below(), Blocks.GRAVEL.defaultBlockState(), 2);
            }
        }
    }

    /** The stores a growing town would have bought or made (not earth: what earth the town has, it dug itself). */
    private static void stock(ServerLevel level, Villages.Village v) {
        Kit.stockForGrowth(level, v);
    }

    /**
     * A town of forty founded on rough, wooded ground and grown flat out for some days ({@code -Dmess.days}, eight by
     * default): every morning its mess is counted by kind (MessCensus: holes, pits, bare earth, pillars, floating and
     * stray blocks, scaffolding, items lying, torches on the ground, floating leaves, stumps, saplings in the streets,
     * spills, worn mud), in the whole town and in its core, each with who last broke a block there. By the last day the
     * core has next to no holes, pillars, stumps or litter, and the town as a whole little of anything.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400000, required = false, batch = "mess01_soak")
    public static void mess01_soak(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        net.minecraft.server.MinecraftServer server = level.getServer();
        Kit.reset(level);
        Founding.resetForTests(server);
        com.jrpetty.mcassistant.entity.Police.standDownForTests(false);
        com.jrpetty.mcassistant.entity.Identity.liveForTests();
        com.jrpetty.mcassistant.entity.Perks.liveForTests(true);
        com.jrpetty.mcassistant.entity.Interviews.liveForTests(true);
        com.jrpetty.mcassistant.entity.Weave.liveForTests(true);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        // The game's own slow work, as in a world: grass creeping over bare earth, leaves with no trunk rotting away.
        final int ticking = level.getGameRules().getInt(net.minecraft.world.level.GameRules.RULE_RANDOMTICKING);
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_RANDOMTICKING).set(3, server);
        int cx = 1740000;
        int outer = com.jrpetty.mcassistant.village.FoundingPlan.coreRadius(FOLK) + com.jrpetty.mcassistant.village.FoundingPlan.BAND_MAX;
        Kit.hold(level, cx, Z, outer + 48);
        Kit.prepare(level, cx, Z, outer + 48);
        BlockPos heart = Kit.surface(level, cx, Z);
        if (!Boolean.getBoolean("mess.flat")) rolling(level, cx, Z, outer + 40);
        Kit.generousTerrain(level, cx, Z);
        rough(level, cx, Z);
        Kit.log("mess01 found " + FOLK + ": " + Kit.command(level, "village found " + FOLK + " " + cx + " " + Z));
        server.tickRateManager().setTickRate(10000.0F);
        final long[] phase = { 0, 0 };
        final UUID[] id = { null };
        final boolean[] over = { false };
        final String[] verdict = { null };
        final MessCensus.Result[] first = { null };
        helper.startSequence()
            .thenWaitUntil(() -> {
                if (verdict[0] == null) throw new net.minecraft.gametest.framework.GameTestAssertException("the town is still growing");
            })
            .thenExecute(() -> {
                if (!verdict[0].isEmpty()) helper.fail(verdict[0]);
            })
            .thenSucceed();
        java.util.function.Consumer<net.neoforged.neoforge.event.VanillaGameEvent> ears = e -> {
            if (!over[0] && e.getLevel() == level) MessCensus.heard(e);
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(ears);
        java.util.function.Consumer<net.neoforged.neoforge.event.level.BlockEvent.NeighborNotifyEvent> eyes = e -> {
            if (!over[0] && e.getLevel() == level) MessCensus.noticed(e);
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(eyes);
        java.util.function.Consumer<net.neoforged.neoforge.event.tick.ServerTickEvent.Post> each = e -> {
            if (over[0]) return;
            try {
                long t = helper.getTick();
                if (phase[0] == 0) {
                    if (Founding.near(level, heart, 8)) return;
                    Villages.Village v = Villages.nearest(level, heart, 64);
                    if (v == null) { over[0] = true; verdict[0] = "no village at " + heart; return; }
                    id[0] = v.id();
                    Villages.ageForTests(v.id(), Villages.Age.IRON);
                    stock(level, v);
                    MessCensus.listen(v.id());
                    MessCensus.place(v.centre(), 120);
                    phase[0] = 1;
                    phase[1] = t;
                    MessCensus.Result r = MessCensus.count(level, v);
                    MessCensus.natural(level, v.centre(), 130, r);        // the ponds' water is the world's
                    MessCensus.log("mess01", "founded", r);
                    return;
                }
                long ran = t - phase[1];
                if (ran > 0 && ran % 12000 == 0) {
                    Villages.Village v = Villages.get(id[0]);
                    if (v == null) { over[0] = true; verdict[0] = "the village is gone"; return; }
                    stock(level, v);
                    MessCensus.Result r = MessCensus.count(level, v);
                    String label = "day " + (ran / 24000.0);
                    Kit.log("mess01 ---- " + label + ": " + Villages.headcount(id[0]) + " folk, built " + Villages.builtList(id[0]).size()
                        + ", reach " + Villages.townReach(id[0]) + ", tidied today " + Tidy.doneForTests(level, id[0])
                        + ", dirt in the stores " + com.jrpetty.mcassistant.entity.Market.stock(level, id[0], s -> s.is(Items.DIRT)));
                    Kit.log("mess01 " + label + " the works: plain " + com.jrpetty.mcassistant.entity.TownPlain.status(id[0]) + "; waiting on a hand "
                        + com.jrpetty.mcassistant.entity.TownJobs.unstaffed(id[0], level.getGameTime()) + "; sweepers " + com.jrpetty.mcassistant.entity.Sweepers.wanted(id[0])
                        + "; streets level " + com.jrpetty.mcassistant.entity.Appropriations.level(id[0], com.jrpetty.mcassistant.entity.Appropriations.Dept.STREETS));
                    MessCensus.log("mess01", label, r);
                    Kit.log("mess01 " + label + " of it on the plain's ground still levelling: " + r.levelling());
                    Kit.log("mess01 " + label + " torches set so far by: " + MessCensus.torchSetters());
                    MessCensus.why(level, v, r, "mess01 " + label);
                    if (first[0] == null && ran >= 24000) first[0] = r;
                    if (ran >= (long) (DAYS * 24000L)) {
                        over[0] = true;
                        MessCensus.stop();
                        server.tickRateManager().setTickRate(20.0F);
                        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_RANDOMTICKING).set(ticking, server);
                        // The plain's ground still being levelled is work in hand (its cuts and fills under way), not mess left.
                        int coreBad = r.coreLeft(MessCensus.Cat.HOLE) + r.coreLeft(MessCensus.Cat.PIT) + r.coreLeft(MessCensus.Cat.PILLAR)
                            + r.coreLeft(MessCensus.Cat.STUMP) + r.coreLeft(MessCensus.Cat.ITEMS) + r.coreLeft(MessCensus.Cat.FLOATING)
                            + r.coreLeft(MessCensus.Cat.SCAFFOLD) + r.coreLeft(MessCensus.Cat.TORCH) + r.coreLeft(MessCensus.Cat.SAPLING);
                        int all = 0;
                        for (MessCensus.Cat c : MessCensus.Cat.values()) all += r.town(c);
                        Kit.log("mess01 END: day-one " + (first[0] == null ? "-" : first[0].line()) + " | last " + r.line()
                            + " | core holes/pits/pillars/stumps/litter left " + coreBad + ", all " + all + ", on the plain's ground still levelling " + r.levelling());
                        java.util.List<String> wrong = new java.util.ArrayList<>();
                        if (coreBad > 3) wrong.add("the core still has " + coreBad + " holes, pits, pillars, stumps, floating blocks or litter: " + r.line());
                        if (all > 12) wrong.add("the town as it stands has " + all + " messes: " + r.line());
                        verdict[0] = String.join("; ", wrong);
                    }
                }
            } catch (RuntimeException ex) {
                over[0] = true;
                server.tickRateManager().setTickRate(20.0F);
                level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_RANDOMTICKING).set(ticking, server);
                verdict[0] = "thrown: " + ex;
                Kit.LOG.error("mess01", ex);
            }
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(each);
    }

    // ============================================================ the pieces

    /** A store chest of the village's by the heart, with these in it. */
    private static void stores(ServerLevel level, BlockPos heart, net.minecraft.world.item.ItemStack... goods) {
        BlockPos at = Kit.surface(level, heart.getX() + 2, heart.getZ() + 3);
        level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        com.jrpetty.mcassistant.entity.ZoneChests.mark(level, at);
        net.minecraft.world.Container c = (net.minecraft.world.Container) level.getBlockEntity(at);
        for (int i = 0; i < goods.length; i++) c.setItem(i, goods[i].copy());
    }

    private static BlockPos ground(ServerLevel level, BlockPos heart, int dx, int dz) {
        return Kit.surface(level, heart.getX() + dx, heart.getZ() + dz).below();
    }

    /** A village of one, a hauler (no ground of its own staked over the mess). */
    private static Villages.Village town(GameTestHelper helper, ServerLevel level, int x) {
        Kit.reset(level);
        level.setDayTime(2000);
        Kit.hold(level, x, Z, 64);
        Kit.prepare(level, x, Z, 64);
        BlockPos heart = Kit.surface(level, x, Z);
        com.jrpetty.mcassistant.entity.VillageFolkEntity f = com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock.raise(level, heart, 0.0F);
        helper.assertTrue(f != null, "a village");
        f.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.HAUL);
        return Villages.get(f.ownerId());
    }

    /**
     * A sapling a woodcutter left on a street cell (a wild tree's stump replanted where the street runs) and a dent a
     * block deep in the turf are eyesores the crew sees to: the sapling taken up into the stores, the dent filled with
     * the stores' earth; so is a pothole in the street right before a house, a stray block out past the last house
     * but inside the growth line, and a tree's trunk left hanging in the air with its crown when its foot was cut. And a woodcutter puts no wild tree back on its stump in a street of the plan, laid out or not,
     * nor in the town as it stands; out in its wood it does.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "mess03_sapling_dent")
    public static void mess03_sapling_dent(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 1742000;
        Villages.Village v = town(helper, level, x);
        BlockPos heart = Kit.surface(level, x, Z);
        stores(level, heart, new net.minecraft.world.item.ItemStack(Items.DIRT, 16));
        // The rule at the stump: the ring street two blocks out (sixty-four), the town, and a wood off the plan's streets.
        helper.assertTrue(com.jrpetty.mcassistant.entity.Woods.noStumpHere(level, ground(level, heart, 65, 20).above()), "no stump replanted in the second ring's street");
        helper.assertTrue(com.jrpetty.mcassistant.entity.Woods.noStumpHere(level, ground(level, heart, 20, 6).above()), "nor in the town as it stands");
        helper.assertTrue(!com.jrpetty.mcassistant.entity.Woods.noStumpHere(level, ground(level, heart, 60, 8).above()), "out in a wood, yes");
        // The mess: a sapling on the avenue's side street, a dent in the turf.
        BlockPos sap = ground(level, heart, 27, 15).above();                   // the ring street 14..16 out, off the square
        level.setBlockAndUpdate(sap.below(), Blocks.GRASS_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(sap, Blocks.OAK_SAPLING.defaultBlockState());
        BlockPos dent = ground(level, heart, 22, -22);
        level.setBlockAndUpdate(dent, Blocks.AIR.defaultBlockState());
        // A pothole in the ring street right before a house (inside its lot's margin), and a stray block out past the
        // town as it stands, inside its growth line.
        int[] h = com.jrpetty.mcassistant.entity.Eyesores.half("house", net.minecraft.core.Direction.NORTH);
        com.jrpetty.mcassistant.village.Ledger.built(v.id(), "house", Kit.surface(level, x + 22, Z + 16 + h[1] + 1), net.minecraft.core.Direction.NORTH);
        BlockPos pothole = ground(level, heart, 22, 15);
        level.setBlockAndUpdate(pothole, Blocks.AIR.defaultBlockState());
        BlockPos far = ground(level, heart, 50, 30).above();
        level.setBlockAndUpdate(far, Blocks.COBBLESTONE.defaultBlockState());
        // A tree with its foot cut out: three logs and their crown hanging two blocks over the turf.
        BlockPos hung = ground(level, heart, -22, 22).above(3);
        for (int i = 0; i < 3; i++) level.setBlock(hung.above(i), Blocks.OAK_LOG.defaultBlockState(), 2);
        for (int ox = -1; ox <= 1; ox++) for (int oz = -1; oz <= 1; oz++) if (ox != 0 || oz != 0) level.setBlock(hung.offset(ox, 2, oz), Blocks.OAK_LEAVES.defaultBlockState(), 2);
        com.jrpetty.mcassistant.entity.Eyesores.Walk w = com.jrpetty.mcassistant.entity.Eyesores.walkNow(level, v);
        Kit.log("mess03 found: " + w.total() + " " + w.counts);
        helper.assertTrue(w.count(com.jrpetty.mcassistant.entity.Eyesores.Kind.SAPLING) >= 1, "the sapling in the street found: " + w.counts);
        helper.assertTrue(w.count(com.jrpetty.mcassistant.entity.Eyesores.Kind.HOLE) >= 1, "the dent found: " + w.counts);
        helper.assertTrue(w.count(com.jrpetty.mcassistant.entity.Eyesores.Kind.HALF_TREE) >= 1, "the hanging trunk found: " + w.counts);
        helper.assertTrue(w.count(com.jrpetty.mcassistant.entity.Eyesores.Kind.ROAD) >= 1, "the pothole before the house found: " + w.counts);
        helper.assertTrue(w.fringe.getOrDefault(com.jrpetty.mcassistant.entity.Eyesores.Kind.STRAY, 0) >= 1, "the stray block in the growth line found: " + w.fringe);
        int saplingsBefore = com.jrpetty.mcassistant.entity.Market.stock(level, v.id(), s -> s.is(Items.OAK_SAPLING));
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (t % 10 != 0) return;
            Tidy.tickForTests(level, v);
            boolean sapGone = !level.getBlockState(sap).is(net.minecraft.tags.BlockTags.SAPLINGS);
            boolean filled = level.getBlockState(dent).isSolidRender(level, dent) && level.getBlockState(pothole).isSolidRender(level, pothole)
                && level.getBlockState(far).isAir() && !level.getBlockState(hung).is(net.minecraft.tags.BlockTags.LOGS);
            if (sapGone && filled) {
                com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
                int saplings = com.jrpetty.mcassistant.entity.Market.stock(level, v.id(), s -> s.is(Items.OAK_SAPLING));
                Kit.log("mess03 by tick " + t + ": done " + Tidy.doneForTests(level, v.id()) + ", saplings in the stores " + saplingsBefore + " -> " + saplings
                    + ", the dent " + level.getBlockState(dent));
                helper.assertTrue(saplings > saplingsBefore, "the sapling into the stores: " + saplingsBefore + " -> " + saplings);
                helper.succeed();
            } else if (t >= 1100) {
                com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
                helper.fail("sapling gone " + sapGone + ", dent, pothole and far stray seen to " + filled + " (" + level.getBlockState(dent) + ", "
                    + level.getBlockState(pothole) + ", " + level.getBlockState(far) + "); done " + Tidy.doneForTests(level, v.id()));
            }
        });
    }

    /**
     * The streets' purse drives the upkeep: the same mess, six stray blocks far apart about the town, seen to in a
     * minute by a crew the streets pay for in full, and barely begun by one starved to a quarter (out four times as
     * seldom); paid over its need, two crews go out.
     */
    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "mess02_budget")
    public static void mess02_budget(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 1744000;
        Villages.Village v = town(helper, level, x);
        BlockPos heart = Kit.surface(level, x, Z);
        UUID id = v.id();
        int[][] at = { {6, -22}, {-6, -22}, {22, 6}, {22, -6}, {-22, 6}, {-22, -6} };
        java.util.List<BlockPos> strays = new java.util.ArrayList<>();
        Runnable lay = () -> {
            strays.clear();
            for (int[] o : at) {
                BlockPos p = ground(level, heart, o[0], o[1]).above();
                level.setBlockAndUpdate(p, Blocks.COBBLESTONE.defaultBlockState());
                strays.add(p);
            }
            com.jrpetty.mcassistant.entity.Eyesores.walkNow(level, v);
        };
        java.util.function.IntSupplier left = () -> {
            int n = 0;
            for (BlockPos p : strays) if (level.getBlockState(p).is(Blocks.COBBLESTONE)) n++;
            return n;
        };
        com.jrpetty.mcassistant.entity.Appropriations.levelForTests(id, com.jrpetty.mcassistant.entity.Appropriations.Dept.STREETS, 0.25);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        lay.run();
        final int[] stage = { 0 };
        final long[] from = { 0 };
        final int[] starvedLeft = { 0 };
        final long[] all = { 0 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (stage[0] == 0) { from[0] = t; stage[0] = 1; }
            Tidy.tick(level, v);
            long ran = t - from[0];
            if (stage[0] == 2 && all[0] == 0 && left.getAsInt() == 0) all[0] = ran;
            if (stage[0] == 1 && ran >= 700) {
                starvedLeft[0] = left.getAsInt();
                Kit.log("mess02 starved (0.25): " + (6 - starvedLeft[0]) + " of 6 taken up in 35 s; done " + Tidy.doneForTests(level, id));
                com.jrpetty.mcassistant.entity.Appropriations.levelForTests(id, com.jrpetty.mcassistant.entity.Appropriations.Dept.STREETS, 1.0);
                lay.run();
                stage[0] = 2;
                from[0] = t;
            } else if (stage[0] == 2 && ran >= 900) {          // [furnish480] a visit in five seconds: six for the six, and a few spent on whatever else lies about
                int paidLeft = left.getAsInt();
                Kit.log("mess02 paid (1.0): " + (6 - paidLeft) + " of 6 taken up in 45 s, the last after " + all[0] + " ticks; done " + Tidy.doneForTests(level, id));
                com.jrpetty.mcassistant.entity.Appropriations.levelForTests(id, com.jrpetty.mcassistant.entity.Appropriations.Dept.STREETS, 1.25);
                int crewsRich = com.jrpetty.mcassistant.entity.Tidy.crewsForTests(id);
                com.jrpetty.mcassistant.entity.Appropriations.levelForTests(id, com.jrpetty.mcassistant.entity.Appropriations.Dept.STREETS, null);
                com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
                helper.assertTrue(paidLeft == 0, "paid in full, the mess all seen to in three quarters of a minute: " + paidLeft + " left");
                helper.assertTrue(starvedLeft[0] >= 3, "starved, most of it still lying after half a minute: " + starvedLeft[0] + " left");
                helper.assertTrue(crewsRich == 2, "paid over its need, two crews: " + crewsRich);
                helper.succeed();
            }
        });
    }

    /**
     * No torches stuck in the turf inside the town: a village's hand sent to light up the ground round it inside its
     * growth line (a guard's lighting pass, the camp's first night) lets the job go at once and sets none, its torches
     * kept (in its pack, or put by in the stores). The streets have their lamps.
     */
    @GameTest(template = EMPTY, timeoutTicks = 600, batch = "mess04_no_torches")
    public static void mess04_no_torches(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 1746000;
        Villages.Village v = town(helper, level, x);
        level.setDayTime(18000);                                             // the dark: ground a torch would go on
        BlockPos heart = Kit.surface(level, x, Z);
        com.jrpetty.mcassistant.entity.VillageFolkEntity f = null;
        for (com.jrpetty.mcassistant.entity.AssistantEntity a : Villages.folkOf(v.id())) if (a instanceof com.jrpetty.mcassistant.entity.VillageFolkEntity vf) f = vf;
        helper.assertTrue(f != null, "a folk");
        final com.jrpetty.mcassistant.entity.VillageFolkEntity hand = f;
        hand.moveTo(heart.getX() + 20.5, heart.getY(), heart.getZ() + 20.5, 0, 0);
        hand.insertItem(new net.minecraft.world.item.ItemStack(Items.TORCH, 16));
        final int had = hand.countCarried(s -> s.is(Items.TORCH)) + com.jrpetty.mcassistant.entity.Market.stock(level, v.id(), s -> s.is(Items.TORCH));
        hand.enqueue(com.jrpetty.mcassistant.entity.Job.torchArea(10));
        helper.runAfterDelay(200, () -> {
            int stood = 0;
            for (BlockPos p : BlockPos.betweenClosed(heart.offset(-40, -4, -40), heart.offset(40, 6, 40))) if (level.getBlockState(p).is(Blocks.TORCH)) stood++;
            com.jrpetty.mcassistant.entity.Job j = hand.peekJob();
            int carried = hand.countCarried(s -> s.is(Items.TORCH)) + com.jrpetty.mcassistant.entity.Market.stock(level, v.id(), s -> s.is(Items.TORCH));
            Kit.log("mess04 torches stood " + stood + ", carried " + carried + ", job " + (j == null ? "none" : j.type()));
            helper.assertTrue(stood == 0, "no torch stood in the town's turf: " + stood);
            helper.assertTrue(j == null || j.type() != com.jrpetty.mcassistant.entity.Job.Type.TORCH_AREA, "the lighting job let go");
            helper.assertTrue(carried >= had, "its torches all still in its pack or the stores: " + carried + " of " + had);
            level.setDayTime(2000);
            helper.succeed();
        });
    }
}
