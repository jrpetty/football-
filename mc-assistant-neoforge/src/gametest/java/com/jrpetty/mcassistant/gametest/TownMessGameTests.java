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
    private static final double DAYS = Double.parseDouble(System.getProperty("mess.days", "4"));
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
     * A town of forty founded on rough, wooded ground and grown flat out for some days ({@code -Dmess.days}, four by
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
        int cx = 1740000;
        int outer = com.jrpetty.mcassistant.village.FoundingPlan.coreRadius(FOLK) + com.jrpetty.mcassistant.village.FoundingPlan.BAND_MAX;
        Kit.hold(level, cx, Z, outer + 48);
        Kit.prepare(level, cx, Z, outer + 48);
        BlockPos heart = Kit.surface(level, cx, Z);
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
                    phase[0] = 1;
                    phase[1] = t;
                    MessCensus.Result r = MessCensus.count(level, v);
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
                    MessCensus.log("mess01", label, r);
                    if (first[0] == null && ran >= 24000) first[0] = r;
                    if (ran >= (long) (DAYS * 24000L)) {
                        over[0] = true;
                        MessCensus.stop();
                        server.tickRateManager().setTickRate(20.0F);
                        int coreBad = r.core(MessCensus.Cat.HOLE) + r.core(MessCensus.Cat.PIT) + r.core(MessCensus.Cat.PILLAR)
                            + r.core(MessCensus.Cat.STUMP) + r.core(MessCensus.Cat.ITEMS) + r.core(MessCensus.Cat.FLOATING) + r.core(MessCensus.Cat.SCAFFOLD);
                        int all = r.finds.size();
                        Kit.log("mess01 END: day-one " + (first[0] == null ? "-" : first[0].line()) + " | last " + r.line()
                            + " | core holes/pits/pillars/stumps/litter " + coreBad + ", all " + all);
                        java.util.List<String> wrong = new java.util.ArrayList<>();
                        if (coreBad > 3) wrong.add("the core still has " + coreBad + " holes, pits, pillars, stumps, floating blocks or litter: " + r.line());
                        if (all > 40) wrong.add("the town as a whole has " + all + " messes: " + r.line());
                        verdict[0] = String.join("; ", wrong);
                    }
                }
            } catch (RuntimeException ex) {
                over[0] = true;
                server.tickRateManager().setTickRate(20.0F);
                verdict[0] = "thrown: " + ex;
                Kit.LOG.error("mess01", ex);
            }
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(each);
    }
}
