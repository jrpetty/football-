package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Founding;
import com.jrpetty.mcassistant.entity.Settlers;
import com.jrpetty.mcassistant.entity.TownLod;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.village.FoundingPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * [growth5] The growth soak: a town founded at twenty with nothing but its founders' packs, run day after day at speed,
 * the works done by hand, and its roll, births, arrivals, leavings, deaths, beds, food and what holds it back logged
 * every morning ("[GS]" lines). It must be past forty-five by its tenth morning, still growing, nobody starving and nobody
 * without a bed for long. x 14,900,000, z 94000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class GrowthSoakGameTests {

    private static final int Z = 94000;
    /** Mornings the soak runs. */
    static final int DAYS = 10;

    @GameTest(template = "empty", timeoutTicks = 24000 * (DAYS + 2), batch = "gs01_growth_soak")
    public static void gs01_growth_soak(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Founding.resetForTests(level.getServer());
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);          // built by hand, as in a game
        com.jrpetty.mcassistant.entity.Quarry.standDownForTests(false);
        Settlers.liveForTests(true, -1);                                         // the road open, as in a game
        // The game's own crop growth (a random tick speed of three, as in any world): the tests' server has it at nought,
        // and the fields never ripen (EntrepreneurGameTests). Put back at the end.
        var ticking = level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_RANDOMTICKING);
        TICKING_WAS[0] = ticking.get();
        ticking.set(3, level.getServer());
        int cx = 14_900_000, folk = 20;
        int outer = FoundingPlan.coreRadius(folk) + FoundingPlan.BAND_MAX + 16;
        int out = com.jrpetty.mcassistant.entity.TownDigs.PLAN_REACH + com.jrpetty.mcassistant.entity.TownDigs.MARGIN + 34;   // the rock hills
        Kit.hold(level, cx, Z, Math.max(outer, out + 28));
        Kit.prepare(level, cx, Z, Math.max(outer, out + 28));
        Kit.generousTerrain(level, cx, Z);
        // Ground a real town would have round it: woods, water and game on every side, out past the plan's first rings.
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6.0 + 0.26;
            int x = cx + (int) Math.round(Math.cos(a) * 112), z = Z + (int) Math.round(Math.sin(a) * 112);
            if (i % 3 == 2) Kit.pond(level, x, z, 4); else Kit.forest(level, x, z, 10, 14, 500 + i);
        }
        // And the grass a meadow has (the flat test world has none): where a real town's farmers find their first seed.
        net.minecraft.util.RandomSource g = net.minecraft.util.RandomSource.create(77);
        for (int x = cx - 136; x <= cx + 136; x++)
            for (int z = Z - 136; z <= Z + 136; z++) {
                if (g.nextInt(3) != 0) continue;
                BlockPos top = Kit.surface(level, x, z);
                if (level.getBlockState(top.below()).is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK) && level.getBlockState(top).isAir())
                    level.setBlock(top, net.minecraft.world.level.block.Blocks.SHORT_GRASS.defaultBlockState(), 2);
            }
        // And rock: the flat world has none under its turf, where a real one has it a few blocks down everywhere.
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3.0 + 0.52;
            Kit.hill(level, cx + (int) Math.round(Math.cos(a) * 96), Z + (int) Math.round(Math.sin(a) * 96), 13, 12, 900 + i);
        }
        // [0.380.0] And rock past the town's own ground (its whole plan and a margin, where no mine is dug), on four sides, for
        // its mine: under the flat world's turf there are three blocks of earth, and the hills above are inside the plan. The
        // town had no stone after its first morning's and stood in the Stone Age for want of it (t10 has the same hill laid).
        for (int i = 0; i < 4; i++) {
            double a = i * Math.PI / 2.0;
            Kit.hill(level, cx + (int) Math.round(Math.cos(a) * out), Z + (int) Math.round(Math.sin(a) * out), 24, 26, 77 + i);
        }
        // [0.380.0] Its trees alive, as the world grows them: the test's own are made with leaves that never fall, so not one
        // dropped a sapling, a hundred and forty were felled by the third morning, and there was never another log.
        living(level, cx, Z, 140);
        Kit.cows(level, cx - 60, Z - 60, 6);
        Kit.cows(level, cx + 60, Z + 60, 6);
        BlockPos heart = Kit.surface(level, cx, Z);
        level.setDayTime(1000);
        EconSoakGameTests.listen();
        Kit.log("[GS] found " + folk + ": " + Kit.command(level, "village found " + folk + " " + cx + " " + Z));
        TownLod.forceForTests(level.getServer(), TownLod.Lod.FULL);
        level.getServer().tickRateManager().setTickRate(10000.0F);
        final UUID[] id = { null };
        final long[] lastDay = { -1 };
        final int[] day0 = { 0 };
        final Set<UUID> known = new HashSet<>();
        final Map<UUID, VillageFolkEntity> seen = new HashMap<>();
        final int[] tot = new int[4];                         // births, arrivals, leavings, deaths
        final int[] curve = new int[DAYS + 1];
        final int[] worstHungry = { 0 }, worstNoBed = { 0 };
        final long[] midLogged = { -1 };
        final long[] buildersAt = { 0 };
        helper.onEachTick(() -> {
            try {
                if (id[0] == null) {
                    if (Founding.near(level, heart, 8)) return;
                    Villages.Village v = Villages.nearest(level, heart, 96);
                    if (v == null) { if (helper.getTick() > 8000) end(helper, level, "no village founded"); return; }
                    id[0] = v.id();
                    day0[0] = (int) (level.getDayTime() / 24000L);
                    for (AssistantEntity a : Villages.folkOf(v.id())) if (a instanceof VillageFolkEntity f) { known.add(f.getUUID()); seen.put(f.getUUID(), f); }
                    Kit.log("[GS] founded with " + Villages.headcount(v.id()) + " on day " + day0[0]);
                    return;
                }
                UUID v = id[0];
                Villages.Village town = Villages.get(v);
                if (town == null) { end(helper, level, "the town is gone"); return; }
                // Who came and went, every second.
                if (helper.getTick() % 20 == 0) {
                    Set<UUID> now = new HashSet<>();
                    for (AssistantEntity a : Villages.folkOf(v)) {
                        if (!(a instanceof VillageFolkEntity f)) continue;
                        now.add(f.getUUID());
                        if (known.add(f.getUUID())) {
                            seen.put(f.getUUID(), f);
                            if (f.isBaby() && f.parentIds().size() == 2 && Villages.folkOf(v).stream().anyMatch(p -> f.parentIds().contains(p.getUUID())) && !com.jrpetty.mcassistant.entity.Newcomers.is(f)) tot[0]++;
                            else tot[1]++;
                        }
                    }
                    for (UUID u : new HashSet<>(known)) {
                        if (now.contains(u)) continue;
                        VillageFolkEntity f = seen.get(u);
                        if (f != null && f.isAlive() && !f.isRemoved() && f.ownerId() == null) { tot[2]++; known.remove(u); }
                        else if (f != null && f.isDeadOrDying()) { tot[3]++; known.remove(u); Kit.log("[GS] died: " + f.getAssistantName() + " — " + EconSoakGameTests.DIED.getOrDefault(u, "no death heard")); }
                        else if (f == null || f.isRemoved()) {
                            known.remove(u);
                            if (f != null && f.getRemovalReason() == net.minecraft.world.entity.Entity.RemovalReason.KILLED) tot[3]++;
                            // [soak6] Who went, and how: the twenty-eight of day ten went with no word (EconSoakGameTests hears the deaths).
                            Kit.log("[GS] gone: " + (f == null ? u : f.getAssistantName()) + " — " + (f == null ? "not seen" : f.getRemovalReason())
                                + "; " + EconSoakGameTests.DIED.getOrDefault(u, "no death heard"));
                        }
                    }
                }
                long day = level.getDayTime() / 24000L, t = level.getDayTime() % 24000L;
                if (level.getDayTime() - buildersAt[0] >= 1500 && t < 13000) {  // [466] what the builders are at, and what they wait on
                    buildersAt[0] = level.getDayTime();
                    Kit.log("[GS] day " + (day - day0[0]) + " builders at " + t + ": " + builders(level, town));
                }
                if (t >= 4000 && t < 9000 && day != midLogged[0]) {             // mid-morning: who is at what
                    midLogged[0] = day;
                    Kit.log("[GS] day " + (day - day0[0]) + " morning: " + com.jrpetty.mcassistant.entity.IdleCensus.count(level, v).line());
                    int k = 0;
                    for (AssistantEntity a : Villages.folkOf(v)) {
                        if (!(a instanceof VillageFolkEntity f) || f.isBaby() || f.stationTask() != AssistantEntity.StationTask.FARM || k++ >= 8) continue;
                        Kit.log("[GS]   farmer " + f.getAssistantName() + " at " + f.blockPosition().toShortString() + " plot "
                            + (f.workZone() == null ? "none" : f.workZone().center().toShortString()) + ": " + f.brainNoteForBooks()
                            + " | goal " + f.goalNow());
                    }
                    for (AssistantEntity a : Villages.folkOf(v)) {              // [0.380.0] and the woodcutters and the miners
                        if (!(a instanceof VillageFolkEntity f) || f.isBaby()) continue;
                        if (f.stationTask() != AssistantEntity.StationTask.WOOD && f.stationTask() != AssistantEntity.StationTask.MINE) continue;
                        Kit.log("[GS]   " + f.stationTask() + " " + f.getAssistantName() + " at " + f.blockPosition().toShortString() + " plot "
                            + (f.workZone() == null ? "none" : f.workZone().center().toShortString()) + ": " + f.brainNoteForBooks() + " | goal " + f.goalNow());
                    }
                    Kit.log("[GS]   the mine: " + String.join(" | ", com.jrpetty.mcassistant.entity.MineWorks.report(level, v)));
                }
                if (t >= 1000 && day != lastDay[0]) {
                    lastDay[0] = day;
                    int d = (int) (day - day0[0]);
                    int heads = Villages.headcount(v);
                    int hungry = 0, noBed = 0, noTrade = 0, kids = 0, carried = 0;
                    java.util.TreeMap<String, Integer> trades = new java.util.TreeMap<>();
                    for (AssistantEntity a : Villages.folkOf(v)) {
                        if (!(a instanceof VillageFolkEntity f)) continue;
                        if (f.isBaby()) { kids++; continue; }
                        carried += f.countFood();
                        trades.merge(f.stationTask().name().toLowerCase(java.util.Locale.ROOT), 1, Integer::sum);
                        if (f.countFood() == 0) hungry++;
                        if (f.bedPos() == null) noBed++;
                        if (f.stationTask() == AssistantEntity.StationTask.NONE) noTrade++;
                    }
                    Villages.recountBeds(v);
                    int houseBeds = Villages.bedsMadeUp(level, v);
                    int food = Villages.stock(level, town.centre(), Villages.Task.FOOD, Villages.storesRadius(v));
                    long houses = Villages.builtList(v).stream().filter(s -> s.equals("house") || s.equals("shelter") || s.startsWith("terrace") || s.equals("flats")).count();
                    if (d >= 2) { worstHungry[0] = Math.max(worstHungry[0], hungry); worstNoBed[0] = Math.max(worstNoBed[0], noBed); }
                    if (d >= 0 && d <= DAYS) curve[d] = heads;
                    Kit.log("[GS] day " + d + ": folk " + heads + " (" + kids + " children); births " + tot[0] + ", arrivals " + tot[1]
                        + ", leavings " + tot[2] + ", deaths " + tot[3] + "; homes " + houses + ", house beds " + houseBeds + ", room for "
                        + Villages.housing(v) + "; food in the stores " + food + "; food carried " + carried + "; the books " + books(v) + "; hungry " + hungry + ", no bed " + noBed + ", no trade "
                        + noTrade + "; contentment " + com.jrpetty.mcassistant.entity.Contentment.score(v) + "; growth: " + Villages.growthNote(level, v)
                        + "; " + com.jrpetty.mcassistant.entity.Settlers.drawLine(level, town) + "; trades " + trades + "; built " + Villages.builtList(v));
                    AgeSoakGameTests.logAges("[GS]", level, v, d);                     // [ages7] the age and what it waits on
                    java.util.Map<String, Integer> chests = Kit.chestContents(level, town.centre().getX(), town.centre().getZ(), 140);
                    java.util.Map<String, Integer> packs = new java.util.TreeMap<>();
                    for (AssistantEntity a : Villages.folkOf(v))
                        for (net.minecraft.world.item.ItemStack st : a.getInventoryItems())
                            if (!st.isEmpty()) packs.merge(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath(), st.getCount(), Integer::sum);
                    Kit.log("[GS] day " + d + " chests " + chests + "; packs " + packs + "; fields " + fields(level, town.centre(), 150)
                        + "; building: next " + Villages.nextProject(v) + ", crews " + Villages.crewsReport(v, level.getGameTime()) + ", lots " + Villages.lotReport(v));
                    if (d >= DAYS) {
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i <= DAYS; i++) sb.append(i == 0 ? "" : ", ").append(curve[i]);
                        Kit.log("[GS] curve: " + sb + "; worst hungry " + worstHungry[0] + ", worst without a bed " + worstNoBed[0]);
                        Kit.Expect e = new Kit.Expect();
                        // [0.380.0] Past forty-five, not sixty: sixty was asked when newcomers pitched tents at the edge as they
                        // came. Since 0.378.0 homes come first, and nobody is drawn to a town with folk still in tents.
                        e.that(heads >= 45, "past forty-five by day " + DAYS + ": " + heads);
                        e.that(curve[DAYS] > curve[DAYS - 2], "still growing: " + curve[DAYS - 2] + " then " + curve[DAYS]);
                        e.that(hungry <= Math.max(3, heads / 8), "no starving: " + hungry + " with no food on them");
                        e.that(noBed <= Math.max(4, heads / 6), "no homeless crowd: " + noBed + " without a bed");
                        end(helper, level, e.clean() ? null : e.summary());
                    }
                }
            } catch (RuntimeException ex) {
                Kit.log("[GS] threw " + ex);
                end(helper, level, "threw " + ex);
            }
        });
    }

    /** [0.380.0] Every tree's leaves within this reach let go as the world's are (they fall when the trunk is felled, and drop saplings). */
    private static void living(ServerLevel level, int cx, int cz, int r) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = cx - r; x <= cx + r; x++) for (int z = cz - r; z <= cz + r; z++) {
            int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z);
            for (int y = top - 1; y >= top - 4; y--) {
                net.minecraft.world.level.block.state.BlockState st = level.getBlockState(p.set(x, y, z));
                if (!(st.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock) || !st.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) continue;
                level.setBlock(p, st.setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, false).setValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE, 1), 2);
                level.scheduleTick(p.immutable(), st.getBlock(), 1);
            }
        }
    }

    /** [466] The next building, the crews, what is set aside and why, the blocks in the stores, and what each builder is at. */
    static String builders(ServerLevel level, Villages.Village town) {
        UUID v = town.id();
        StringBuilder sb = new StringBuilder("next ").append(Villages.nextProject(v)).append("; raising ").append(Villages.raisingNow(v, level.getGameTime()))
            .append("; aside ").append(Villages.setAside(v)).append("; stores logs ")
            .append(com.jrpetty.mcassistant.entity.Market.stock(level, v, st -> st.is(net.minecraft.tags.ItemTags.LOGS))).append(" planks ")
            .append(com.jrpetty.mcassistant.entity.Market.stock(level, v, st -> st.is(net.minecraft.tags.ItemTags.PLANKS))).append(" stone ")
            .append(com.jrpetty.mcassistant.entity.Market.stock(level, v, st -> st.is(net.minecraft.world.item.Items.COBBLESTONE) || st.is(net.minecraft.world.item.Items.STONE)))
            .append("; wanted ").append(Villages.projectsWanted(v).stream().limit(7).toList()).append("; builders");
        for (AssistantEntity a : Villages.folkOf(v))
            if (a instanceof VillageFolkEntity f && com.jrpetty.mcassistant.entity.HomeBuilders.is(f))
                sb.append(" | ").append(f.getAssistantName()).append(" at ").append(f.blockPosition().toShortString()).append(" ").append(f.goalNow())
                    .append(" ").append(f.lastBuildNoteForTests()).append(" / ").append(f.brainNoteForBooks());
        return sb.toString();
    }

    /** The town's fields as they stand: farmland (wet of it), and each crop planted and ripe. */
    static String fields(ServerLevel level, BlockPos c, int r) {
        int land = 0, wet = 0;
        java.util.TreeMap<String, int[]> crops = new java.util.TreeMap<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = c.getX() - r; x <= c.getX() + r; x++)
            for (int z = c.getZ() - r; z <= c.getZ() + r; z++) {
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                for (int y = top - 3; y <= top + 1; y++) {
                    net.minecraft.world.level.block.state.BlockState st = level.getBlockState(p.set(x, y, z));
                    if (st.is(net.minecraft.world.level.block.Blocks.FARMLAND)) {
                        land++;
                        if (st.getValue(net.minecraft.world.level.block.FarmBlock.MOISTURE) > 0) wet++;
                    } else if (st.getBlock() instanceof net.minecraft.world.level.block.CropBlock crop) {
                        int[] n = crops.computeIfAbsent(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath(), k -> new int[2]);
                        n[0]++;
                        if (crop.isMaxAge(st)) n[1]++;
                    }
                }
            }
        StringBuilder sb = new StringBuilder("farmland " + land + " (" + wet + " wet)");
        for (java.util.Map.Entry<String, int[]> e : crops.entrySet()) sb.append(", ").append(e.getKey()).append(' ').append(e.getValue()[0]).append(" (").append(e.getValue()[1]).append(" ripe)");
        return sb.toString();
    }

    private static String books(UUID v) {
        com.jrpetty.mcassistant.entity.Leader.Books b = com.jrpetty.mcassistant.entity.Leader.books(v);
        return b == null ? "none" : String.format(java.util.Locale.ROOT, "in %.0f/day, eaten %.0f/day, %s", b.inAvg(), b.useAvg(), b.plan());
    }

    private static final int[] TICKING_WAS = { 0 };

    private static void end(GameTestHelper helper, ServerLevel level, String why) {
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_RANDOMTICKING).set(TICKING_WAS[0], level.getServer());
        level.getServer().tickRateManager().setTickRate(20.0F);
        Settlers.liveForTests(false, -1);
        TownLod.forceForTests(level.getServer(), null);
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(true);
        if (why == null) helper.succeed(); else helper.fail(why);
    }
}
