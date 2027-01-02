package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock;
import com.jrpetty.mcassistant.entity.AdminTools;
import com.jrpetty.mcassistant.entity.CastleWall;
import com.jrpetty.mcassistant.entity.CityGrowth;
import com.jrpetty.mcassistant.entity.CityPlan;
import com.jrpetty.mcassistant.entity.Founding;
import com.jrpetty.mcassistant.entity.FoundingEasy;
import com.jrpetty.mcassistant.entity.MineGround;
import com.jrpetty.mcassistant.entity.SiteFinder;
import com.jrpetty.mcassistant.entity.TerraformAudit;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.net.FoundEasyPayload;
import com.jrpetty.mcassistant.village.FoundingPlan;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.Terraces;
import com.jrpetty.mcassistant.village.TownPlan;
import com.jrpetty.mcassistant.village.WallPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [city26] Big towns keep growing, hill towns stand on terraces, and the founding's loose ends.
 * <ul>
 * <li><b>cg01</b>: a town that has filled the three rings of its plan lays out a fourth, and builds on it: on its
 *     streets (walked from the heart), its wall's line moved out round it, never on the farmland or the mine's ground;
 *     filled again, a fifth.</li>
 * <li><b>cg02</b>: [ground3] a town founded on a hillside is one plain, levelled by its own folk: never terraced, no
 *     retaining wall or stone stair on its ground, one level within a block.</li>
 * <li><b>cg03</b>: a spot on a flat world's meadow is not "below the sea", and scores as a flat meadow should.</li>
 * <li><b>cg04</b>: right-clicking the board a spawner put up (the way the game hands a player's click on to the
 *     block, an item in hand or not) opens the founding screen.</li>
 * <li><b>cg05</b>: [econ51] a town grown out past the fields its farmers staked round it when it was young: the fields
 *     inside its growth line (and the farmland's inner rows, given over to the town) bought out and moved further out,
 *     a field on the farmland past the line left where it is, the lots they kept off free to build on again.</li>
 * </ul>
 * x 5,800,000 to 5,900,000, z 90000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class CityGrowGameTests {

    private static final String EMPTY = "empty";
    private static final int Z = 90000;

    // ============================================================ cg01: the plan grows outward

    @GameTest(template = EMPTY, timeoutTicks = 20000, batch = "cg01_rings")
    public static void cg01_rings(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Founding.resetForTests(level.getServer());
        CityGrowth.resetForTests();
        com.jrpetty.mcassistant.entity.TownJobs.instantForTests(false);
        int x = 5800000;
        int reach = TownPlan.reach(5) + 24;
        Kit.hold(level, x, Z, reach);
        Kit.prepare(level, x, Z, reach);
        BlockPos heart = Kit.surface(level, x, Z);
        Founding.Outcome o = Founding.foundNow(level, heart, 40, 0F, null);
        Kit.log("[VT] cg01 founding: " + o.message());
        final int[] stage = { 0 };
        final UUID[] id = { null };
        helper.onEachTick(() -> {
            if (stage[0] != 0) return;
            if (Founding.near(level, heart, 8) || Founding.settling(level, heart, 16)) return;   // founded, and the folk settled in
            stage[0] = 1;
            Villages.Village v = Villages.nearest(level, heart, 96);
            if (v == null) { helper.fail("no village"); return; }
            id[0] = v.id();
            try {
                grow(helper, level, v);
            } catch (RuntimeException e) {
                Kit.log("[VT] cg01 threw " + e);
                helper.fail("threw " + e);
            }
        });
    }

    private static void grow(GameTestHelper helper, ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        BlockPos c = v.centre();
        Villages.ageForTests(id, Villages.Age.IRON);
        Kit.stockForGrowth(level, v);
        // The farmland to the north; the mine's ground out east, across where the fourth ring would run.
        Villages.setFieldsSide(id, TownPlan.NORTH);
        int[] mine = { c.getX() + 92, c.getZ() - 30, c.getX() + 118, c.getZ() + 30 };
        Ledger.note(id, "mine.ground", mine[0] + "," + mine[1] + "," + mine[2] + "," + mine[3]);
        MineGround.forgetCache();
        // A town of fair size: houses put up on its own lots, the rest of its three rings spoken for (as if built on).
        int built = 0;
        for (int k = 0; k < 50 && built < 46; k++) {
            if (AdminTools.buildProject(level, v, "house", false).ok()) built++;
        }
        int held = 0;
        for (TownPlan.Lot l : com.jrpetty.mcassistant.entity.Layouts.lots(id)) {
            if (TownPlan.ringOf(l) >= TownPlan.RINGS || l.kind() == TownPlan.Kind.SQUARE) continue;
            Villages.holdLot(id, c.offset(l.x(), 0, l.z()), 1, 1, Direction.NORTH);
            held++;
        }
        int counted = 0;
        for (String s : Villages.builtList(id)) if (!"colony".equals(s)) counted++;
        Kit.log("[VT] cg01 built " + built + " houses (" + counted + " buildings), held " + held + " lots; rings " + CityGrowth.rings(id)
            + "; " + Villages.lotReport(id));
        helper.assertTrue(counted >= 45, "a town of fair size: " + counted + " buildings");
        helper.assertTrue(CityGrowth.rings(id) == TownPlan.RINGS, "three rings laid out to begin with");
        // Full: three looks for a house find nothing, and the fourth ring is laid out.
        List<String> tries = new ArrayList<>();
        for (int k = 0; k < 3; k++) tries.add(AdminTools.buildProject(level, v, "house", false).text());
        Kit.log("[VT] cg01 full: " + tries + "; rings " + CityGrowth.rings(id));
        helper.assertTrue(CityGrowth.rings(id) == 4, "the fourth ring laid out once the three are full: " + CityGrowth.rings(id));
        helper.assertTrue(Villages.townReach(id) >= TownPlan.reach(4), "the town's reach takes it in: " + Villages.townReach(id));
        // Houses on the fourth ring.
        List<Ledger.Building> fourth = buildOn(level, v, 6);
        helper.assertTrue(!fourth.isEmpty(), "houses go up on the fourth ring");
        for (Ledger.Building b : fourth) {
            TownPlan.Lot lot = CityPlan.lotOf(v, b);
            int dx = b.anchor().getX() - c.getX(), dz = b.anchor().getZ() - c.getZ();
            Kit.log("[VT] cg01 ring-4 house at " + dx + "," + dz + " ring " + (lot == null ? -1 : TownPlan.ringOf(lot)) + " facing " + b.facing());
            helper.assertTrue(lot != null && TownPlan.ringOf(lot) == 3, "on the fourth ring's lots: " + dx + "," + dz);
            helper.assertTrue(CityPlan.reaches(level, v, lot), "its street walked from the heart: " + dx + "," + dz);
            helper.assertTrue(!Villages.onFarmland(id, dx, dz, 5, 5), "not on the farmland: " + dx + "," + dz);
            helper.assertTrue(!MineGround.anyMeets(b.anchor().getX() - 5, b.anchor().getZ() - 5, b.anchor().getX() + 5, b.anchor().getZ() + 5),
                "not on the mine's ground: " + dx + "," + dz);
        }
        // The wall's line goes out round them.
        WallPlan.Sides s = CastleWall.sides(id);
        Kit.log("[VT] cg01 wall " + s.encode());
        boolean out = false;
        for (int side = 0; side < 4; side++) if (s.of(side) >= WallPlan.line(3)) out = true;
        helper.assertTrue(out, "the wall goes out a ring on a side the town grew past: " + s.encode());
        // Every lot of the fourth ring on the farmland or the mine's ground kept off.
        int kept = 0;
        for (TownPlan.Lot l : com.jrpetty.mcassistant.entity.Layouts.lots(id)) {
            if (TownPlan.ringOf(l) != 3 || l.kind() != TownPlan.Kind.LOT) continue;
            int[] b = TownPlan.box(l);
            boolean onMine = MineGround.anyMeets(c.getX() + b[0], c.getZ() + b[1], c.getX() + b[2], c.getZ() + b[3]);
            boolean onFarm = Villages.onFarmland(id, l.x(), l.z(), TownPlan.LOT / 2, TownPlan.LOT / 2);
            if (onMine || onFarm) {
                kept++;
                helper.assertTrue(Villages.lotKeptOff(id, c, l), "a lot of the new ring on the " + (onMine ? "mine's ground" : "farmland") + " is kept off: " + l.x() + "," + l.z());
            }
        }
        helper.assertTrue(kept > 4, "some of the new ring lies on the farmland and the mine's ground, and is kept off: " + kept);
        // Filled again: the fifth.
        for (TownPlan.Lot l : com.jrpetty.mcassistant.entity.Layouts.lots(id)) {
            if (TownPlan.ringOf(l) != 3 || l.kind() == TownPlan.Kind.SQUARE) continue;
            Villages.holdLot(id, c.offset(l.x(), 0, l.z()), 1, 1, Direction.NORTH);
        }
        CityGrowth.sinceForTests(id);                                 // a day on
        for (int k = 0; k < 3; k++) AdminTools.buildProject(level, v, "house", false);
        Kit.log("[VT] cg01 full again: rings " + CityGrowth.rings(id));
        helper.assertTrue(CityGrowth.rings(id) == 5, "the fifth ring laid out: " + CityGrowth.rings(id));
        List<Ledger.Building> fifth = buildOn(level, v, 4);
        for (Ledger.Building b : fifth) {
            TownPlan.Lot lot = CityPlan.lotOf(v, b);
            Kit.log("[VT] cg01 ring-5 house at " + (b.anchor().getX() - c.getX()) + "," + (b.anchor().getZ() - c.getZ()) + " ring " + (lot == null ? -1 : TownPlan.ringOf(lot)));
            helper.assertTrue(lot != null && TownPlan.ringOf(lot) == 4 && CityPlan.reaches(level, v, lot), "on the fifth ring, on its street");
        }
        helper.assertTrue(!fifth.isEmpty(), "houses go up on the fifth ring");
        Kit.log("[VT] cg01 " + Villages.lotReport(id));
        helper.succeed();
    }

    /** Put up to {@code n} houses up on the lots the town's plan gives it now; the buildings put up. */
    private static List<Ledger.Building> buildOn(ServerLevel level, Villages.Village v, int n) {
        List<Ledger.Building> out = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            int before = Ledger.buildings(v.id()).size();
            if (!AdminTools.buildProject(level, v, "house", false).ok()) break;
            List<Ledger.Building> all = Ledger.buildings(v.id());
            if (all.size() > before) out.add(all.get(all.size() - 1));
        }
        return out;
    }

    // ============================================================ cg06: more streets for folk in tents

    /**
     * [0.382.0] A young town, few buildings, with folk in tents and no lot left for the next row of homes: after three looks the
     * next ring of streets is laid out, and one more each day there is still no lot for them. Nobody in tents, it waits for its
     * forty-five buildings as it did; and so does a tavern, tents or no tents.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cg06_streets_for_tents")
    public static void cg06_streets_for_tents(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        CityGrowth.resetForTests();
        int x = 5860000, z = Z;
        Kit.hold(level, x, z, 48);
        Kit.prepare(level, x, z, 48);
        BlockPos heart = Kit.surface(level, x, z);
        com.jrpetty.mcassistant.entity.VillageFolkEntity f = null;
        for (int k = 0; k < 6; k++) f = com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock.raise(level, heart.offset(k * 2, 0, 0), 0.0F);
        UUID id = f.ownerId();
        Villages.Village v = Villages.get(id);
        Kit.Expect ok = new Kit.Expect();
        Villages.tentedForTests(id, 0);
        look(level, v, "terrace4");
        ok.that(CityGrowth.rings(id) == TownPlan.RINGS, "nobody in tents: three rings, " + CityGrowth.rings(id));
        Villages.tentedForTests(id, 4);                                 // (four tents at the least: VillageMath.homesFirst)
        look(level, v, "tavern");
        ok.that(CityGrowth.rings(id) == TownPlan.RINGS, "none for a tavern: " + CityGrowth.rings(id));
        look(level, v, "terrace4");
        ok.that(CityGrowth.rings(id) == TownPlan.RINGS + 1, "a fourth for homes: " + CityGrowth.rings(id));
        look(level, v, "house");
        ok.that(CityGrowth.rings(id) == TownPlan.RINGS + 1, "one a day: " + CityGrowth.rings(id));
        ok.that(CityGrowth.noRoomForHomes(id), "and no ground for a home meanwhile");
        for (int day = 0; day < 3; day++) {
            CityGrowth.sinceForTests(id);
            look(level, v, "house");
        }
        // [rings490] (It stopped two rings past the three, and a town on a bay never built another house.)
        ok.that(CityGrowth.rings(id) == TownPlan.RINGS + 4, "a ring more each day its homes still have no lot: " + CityGrowth.rings(id));
        ok.that(!CityGrowth.noRoomForHomes(id), "the new ring not looked over yet");
        CityGrowth.sinceForTests(id);
        look(level, v, "tavern");
        ok.that(CityGrowth.rings(id) == TownPlan.RINGS + 4, "still none for a tavern: " + CityGrowth.rings(id));
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    // ============================================================ cg07: a cottage's corner does not wipe out the flats' want

    /** [street426] A grown town whose flats find no lot, with a cottage finding one between looks: the next ring is laid out all the same. */
    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cg07_each_its_own_count")
    public static void cg07_each_its_own_count(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        CityGrowth.resetForTests();
        int x = 5864000, z = Z;
        Kit.hold(level, x, z, 48);
        Kit.prepare(level, x, z, 48);
        BlockPos heart = Kit.surface(level, x, z);
        com.jrpetty.mcassistant.entity.VillageFolkEntity f = null;
        for (int k = 0; k < 6; k++) f = com.jrpetty.mcassistant.block.VillageFolkSpawnerBlock.raise(level, heart.offset(k * 2, 0, 0), 0.0F);
        UUID id = f.ownerId();
        Villages.Village v = Villages.get(id);
        Kit.Expect ok = new Kit.Expect();
        Villages.tentedForTests(id, 4);
        for (int k = 0; k < 2; k++) {
            CityGrowth.looked(level, v, "house+2", false, false);
            CityGrowth.looked(level, v, "house+3", true, false);
        }
        ok.that(CityGrowth.rings(id) == TownPlan.RINGS, "houses that find a lot want no ring: " + CityGrowth.rings(id));
        for (int k = 0; k < 3; k++) {
            CityGrowth.looked(level, v, com.jrpetty.mcassistant.entity.Flats.BLOCK, false, false);
            CityGrowth.looked(level, v, "house+3", true, false);
        }
        ok.that(CityGrowth.rings(id) == TownPlan.RINGS + 1, "one for the flats, a cottage found between looks or not: " + CityGrowth.rings(id) + " (" + CityGrowth.report(id) + ")");
        helper.assertTrue(ok.clean(), ok.summary());
        helper.succeed();
    }

    /** Three looks for a lot for this, with none found. */
    private static void look(ServerLevel level, Villages.Village v, String project) {
        for (int k = 0; k < 3; k++) CityGrowth.looked(level, v, project, false, false);
    }

    // ============================================================ cg02: a hill town on one plain

    @GameTest(template = EMPTY, timeoutTicks = 24000, batch = "cg02_terraces")
    public static void cg02_terraces(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Founding.resetForTests(level.getServer());
        level.setDayTime(1000);
        int folk = 40, cx = 5820000, cz = Z;
        int radius = FoundingPlan.coreRadius(folk), outer = radius + FoundingPlan.BAND_MAX, half = outer + 14;
        Kit.hold(level, cx, cz, half + 16);
        Kit.prepare(level, cx, cz, half + 16);
        hillside(level, cx, cz, half);
        BlockPos heart = Kit.surface(level, cx, cz);
        com.jrpetty.mcassistant.entity.TownBlocks.traceForTests(true);
        Founding.Outcome o = Founding.foundNow(level, heart, folk, 0F, null);
        Kit.log("[VT] cg02 founding at " + heart.toShortString() + ": " + o.message());
        final long[] start = { -1 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (Founding.near(level, heart, 8)) {
                if (t % 400 == 0) Kit.log("[VT] cg02 @" + t + " " + Founding.status(level.getServer()));
                return;
            }
            Villages.Village v = Villages.nearest(level, heart, 64);
            if (v == null) { helper.fail("no town was founded"); return; }
            if (!com.jrpetty.mcassistant.entity.TownPlain.finished(v.id())) return;
            com.jrpetty.mcassistant.entity.TownBlocks.traceForTests(false);
            // [ground3] A hill town is one plain now, levelled by its folk: never terraced, never walled.
            Kit.Expect expect = new Kit.Expect();
            int lv = com.jrpetty.mcassistant.entity.TownPlain.level(v.id()), core = 0, off = 0, walls = 0;
            for (int dx = -outer; dx <= outer; dx++) for (int dz = -outer; dz <= outer; dz++) {
                int x = cx + dx, z = cz + dz;
                if (com.jrpetty.mcassistant.entity.TownPlain.targetAt(v.id(), x, z) == Integer.MIN_VALUE) continue;
                int y = com.jrpetty.mcassistant.entity.Terraform.groundY(level, x, z);
                for (int q = y - 3; q <= y + 2; q++) {
                    net.minecraft.world.level.block.state.BlockState s = level.getBlockState(new BlockPos(x, q, z));
                    if (s.is(net.minecraft.world.level.block.Blocks.STONE_BRICKS) || s.is(net.minecraft.world.level.block.Blocks.STONE_BRICK_STAIRS)) walls++;
                }
                if (!com.jrpetty.mcassistant.entity.TownPlain.coreAt(v.id(), x, z) || GroundPlainGameTests.built(level, x, z, y)) continue;
                core++;
                if (Math.abs(y - com.jrpetty.mcassistant.entity.TownPlain.targetAt(v.id(), x, z)) > 1) off++;
            }
            Kit.log("[VT] cg02 the plain y=" + lv + ": " + core + " columns, " + off + " off; " + walls + " blocks of stone brick on its ground; "
                + com.jrpetty.mcassistant.entity.TownPlain.status(v.id()));
            expect.that(!com.jrpetty.mcassistant.entity.TerraceWalls.terraced(v.id()), "the hillside is not terraced");
            expect.that(walls == 0, "no retaining wall nor stone stair on its ground: " + walls);
            expect.that(core > 2000, "one plain: " + core + " columns");
            expect.that(off <= core / 500, "one level within a block: " + off + " off");
            if (expect.clean()) helper.succeed();
            else helper.fail(expect.summary());
        });
    }

    /** A hillside rising to the east (three blocks in five) and a little to the south, with a few rolls across it. */
    static void hillside(ServerLevel level, int cx, int cz, int half) {
        TerraformGameTests.Land l = new TerraformGameTests.Land(level);
        int base = level.getMinBuildHeight() + 1;
        int b = base + 40;
        BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState(), dirt = Blocks.DIRT.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                int h = b + (int) Math.round(0.6 * dx + 0.2 * dz + 2 * Math.sin(dz / 11.0) * Math.cos(dx / 17.0));
                TerraformGameTests.column(l, cx + dx, cz + dz, base, h, grass, dirt, stone);
            }
        }
        l.done();
    }

    // ============================================================ cg03: the sea on a flat world

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cg03_flat_sea")
    public static void cg03_flat_sea(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        int x = 5840000;
        Kit.hold(level, x, Z, 140);
        Kit.prepare(level, x, Z, 140);
        helper.runAtTickTime(5, () -> {
            BlockPos at = Kit.surface(level, x, Z);
            SiteFinder.Pick here = SiteFinder.find(level, at, 0).picks().get(0);
            Kit.log("[VT] cg03 flat world: sea level " + SiteFinder.seaLevel(level) + " (Level says " + level.getSeaLevel() + "), ground y "
                + at.getY() + "; here " + here.score() + " '" + here.words() + "'");
            helper.assertTrue(!here.words().contains("below the sea"), "a flat world's meadow is not below the sea: " + here.words());
            helper.assertTrue(here.score() >= 70, "and scores as a flat meadow: " + here.score());
            helper.assertTrue(here.words().startsWith("flat"), "called flat: " + here.words());
            helper.succeed();
        });
    }

    // ============================================================ cg04: the waiting board, clicked

    @GameTest(template = EMPTY, timeoutTicks = 200, batch = "cg04_board_click")
    public static void cg04_board_click(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Founding.resetForTests(level.getServer());
        int x = 5860000;
        Kit.hold(level, x, Z, 120);
        Kit.prepare(level, x, Z, 120);
        helper.runAtTickTime(5, () -> {
            ServerPlayer p = helper.makeMockServerPlayerInLevel();
            BlockPos stand = Kit.surface(level, x, Z - 5);
            p.moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
            p.getInventory().clearContent();
            p.getAbilities().instabuild = false;
            try {
                BlockPos at = Kit.surface(level, x, Z);
                level.setBlock(at, McAssistantMod.FOLK_SPAWNER.get().defaultBlockState(), 3);
                VillageFolkSpawnerBlock.placed(level, at, level.getBlockState(at), p, 0F);
                BlockPos board = Founding.boardNear(level, at, 64);
                helper.assertTrue(board != null, "the spawner puts the board up");
                // Each cell of the board, clicked as the game passes a player's click on: bare-handed, with bread, with a block.
                int opened = 0, tried = 0;
                List<String> missed = new ArrayList<>();
                ItemStack[] hands = { ItemStack.EMPTY, new ItemStack(Items.BREAD, 4), new ItemStack(Items.OAK_PLANKS, 8) };
                for (ItemStack hand : hands) {
                    for (int dx = -3; dx <= 3; dx++) {
                        for (int dy = 0; dy <= 3; dy++) {
                            BlockPos cell = board.offset(dx, dy, 0);
                            BlockPos cell2 = board.offset(0, dy, dx);
                            for (BlockPos q : new BlockPos[]{ cell, cell2 }) {
                                if (!level.getBlockState(q).is(McAssistantMod.VILLAGE_BOARD.get())) continue;
                                tried++;
                                List<CompoundTag> sent = new ArrayList<>();
                                FoundingEasy.TEST_SINK = (k, t) -> { if (k == FoundEasyPayload.OPEN) sent.add(t.copy()); };
                                p.setItemInHand(InteractionHand.MAIN_HAND, hand.copy());
                                Vec3 hit = Vec3.atCenterOf(q).add(0, 0, -0.5);
                                p.gameMode.useItemOn(p, level, p.getItemInHand(InteractionHand.MAIN_HAND), InteractionHand.MAIN_HAND,
                                    new BlockHitResult(hit, Direction.NORTH, q, false));
                                if (!sent.isEmpty() && sent.get(0).getString("mode").equals("board")) opened++;
                                else missed.add(q.subtract(board).toShortString() + " with " + hand.getItem());
                            }
                        }
                    }
                }
                Kit.log("[VT] cg04 board at " + board.toShortString() + ": " + opened + " of " + tried + " clicks opened the founding screen; missed " + missed);
                helper.assertTrue(tried > 0 && opened == tried, opened + " of " + tried + " clicks opened it; missed " + missed);
            } finally {
                FoundingEasy.TEST_SINK = null;
            }
            helper.succeed();
        });
    }

    // ============================================================ cg05: the fields move out as the town grows

    @GameTest(template = EMPTY, timeoutTicks = 3000, batch = "cg05_farms_move_out")
    public static void cg05_farms_move_out(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(1500);                                          // (a farmer looks for ground by day)
        int x = 5880000;
        int reach = TownPlan.reach(6) + 40;
        Kit.hold(level, x, Z, reach);
        Kit.prepare(level, x, Z, reach);
        BlockPos heart0 = Kit.surface(level, x, Z);
        com.jrpetty.mcassistant.entity.VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, heart0, 0.0F);
        helper.assertTrue(first != null && first.ownerId() != null, "a village");
        UUID id = first.ownerId();
        Villages.Village v = Villages.get(id);
        BlockPos heart = v.centre();
        Villages.setFieldsSide(id, TownPlan.NORTH);
        List<com.jrpetty.mcassistant.entity.VillageFolkEntity> folk = new ArrayList<>();
        folk.add(first);
        for (int i = 0; i < 3; i++) {                                     // three more grown folk to farm
            com.jrpetty.mcassistant.entity.VillageFolkEntity f = McAssistantMod.VILLAGE_FOLK.get().create(level);
            BlockPos s = Kit.surface(level, heart.getX() + 3 + i, heart.getZ() + 3);
            f.moveTo(s.getX() + 0.5, s.getY(), s.getZ() + 0.5, 0.0F, 0.0F);
            f.rename(com.jrpetty.mcassistant.entity.Names.freeFor(id));
            com.jrpetty.mcassistant.VillageSpawner.starterKit(f);
            f.joinVillage(id, heart);
            level.addFreshEntity(f);
            Villages.recordBirth(id);
            folk.add(f);
        }
        helper.assertTrue(folk.size() >= 4, "four grown folk to farm: " + folk.size());
        // Its fields as a young town staked them: one east and one south of the town, sixty blocks out (the town stood one
        // ring out then), one on the farmland's first row to the north, and one on the farmland's third row.
        List<int[]> wedge = Villages.fieldSquares(TownPlan.NORTH);
        int[] row1 = wedge.get(0), row3 = null;
        for (int[] f : wedge) if (row3 == null && Villages.along(TownPlan.NORTH, f[0], f[1]) > 110) row3 = f;
        int[][] at = { { 62, 0 }, { 0, 62 }, row1, row3 };
        String[] names = { "East Field", "South Field", "Home Fields", "Far Field" };
        for (int i = 0; i < 4; i++) {
            com.jrpetty.mcassistant.entity.VillageFolkEntity f = folk.get(i);
            f.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.FARM);
            BlockPos c = Kit.surface(level, heart.getX() + at[i][0], heart.getZ() + at[i][1]);
            f.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(c, 8, com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH), names[i]);
        }
        // Young: one ring out, three laid out (the fields as they were staked, the lots under them kept off).
        com.jrpetty.mcassistant.entity.LandUse.builtRingsForTests(id, 1);
        int[] young = com.jrpetty.mcassistant.entity.LandUse.numbers(id);
        boolean eastWayYoung = com.jrpetty.mcassistant.entity.LandUse.inTheWayForTests(id, heart, folk.get(0));
        // Grown: six rings laid out, standing five out. The growth line is out past the east and south fields and the
        // farmland's first row is the town's; its third row is past the line and farmed still.
        CityGrowth.setRings(id, 6);
        com.jrpetty.mcassistant.entity.LandUse.builtRingsForTests(id, 5);
        int[] before = com.jrpetty.mcassistant.entity.LandUse.numbers(id);
        String lineBefore = com.jrpetty.mcassistant.entity.LandUse.line(id);
        // [land100] A treasury with nothing in it buys nobody out.
        int broke = Ledger.coins(id) == 0 ? com.jrpetty.mcassistant.entity.LandUse.buyOutForTests(level, v, 10) : 0;
        Ledger.addCoins(id, 40);
        int coins0 = Ledger.coins(id);
        int moved = com.jrpetty.mcassistant.entity.LandUse.buyOutForTests(level, v, 10);
        int[] after = com.jrpetty.mcassistant.entity.LandUse.numbers(id);
        Kit.log("[VT] cg05 young (3 rings, 1 out): " + java.util.Arrays.toString(young) + ", the east field in the way " + eastWayYoung
            + "; grown before: " + lineBefore + " " + java.util.Arrays.toString(before) + "; bought out " + moved + ", paid "
            + (coins0 - Ledger.coins(id)) + "; after: " + com.jrpetty.mcassistant.entity.LandUse.line(id) + " " + java.util.Arrays.toString(after));
        helper.assertTrue(broke == 0, "none bought out with nothing to pay: " + broke);
        helper.assertTrue(coins0 - Ledger.coins(id) >= 3 * 2, "each paid in full: " + (coins0 - Ledger.coins(id)));
        helper.assertTrue(moved == 3, "the east, south and first-row fields bought out: " + moved);
        for (int i = 0; i < 3; i++) helper.assertTrue(folk.get(i).workZone() != null
            && !com.jrpetty.mcassistant.entity.LandUse.inTheWayForTests(id, heart, folk.get(i)), names[i] + " given up, other ground in hand for it");
        helper.assertTrue(folk.get(3).workZone() != null, "the far field on the farmland kept");
        helper.assertTrue(after[1] < before[1] && after[2] > before[2], "lots once under fields free again: kept off " + before[1] + " -> " + after[1]
            + ", free " + before[2] + " -> " + after[2]);
        // And the farmers find ground past the line (or on the farmland still farmed), never back in the town's way.
        helper.onEachTick(() -> {
            int settled = 0;
            for (int i = 0; i < 3; i++) {
                com.jrpetty.mcassistant.entity.WorkZone z = folk.get(i).workZone();
                if (z == null) continue;
                helper.assertTrue(!com.jrpetty.mcassistant.entity.LandUse.inTheWayForTests(id, heart, folk.get(i)),
                    names[i] + " moved back into the town's way: " + z.center().subtract(heart).toShortString());
                settled++;
            }
            if (settled >= 1 && helper.getTick() > 200) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < 4; i++) {
                    com.jrpetty.mcassistant.entity.WorkZone z = folk.get(i).workZone();
                    sb.append(names[i]).append(": ").append(z == null ? "looking" : z.center().subtract(heart).toShortString()).append("; ");
                }
                Kit.log("[VT] cg05 at " + helper.getTick() + ": " + sb + "growth line " + com.jrpetty.mcassistant.entity.LandUse.growthReach(id));
                com.jrpetty.mcassistant.entity.LandUse.builtRingsForTests(id, null);
                helper.succeed();
            }
        });
    }

    // ============================================================ cg06: a hungry town keeps its fields; a full one widens outward

    /**
     * [fix78] A field staked just past the growth line widens away from the town when it is full, and is not in the town's way
     * for it; and a field that is in the way is left to its farmer while the town's books are short of food (or there are none
     * yet), and bought out the first round the town is fed.
     */
    @GameTest(template = EMPTY, timeoutTicks = 400, batch = "cg06_fed_first")
    public static void cg06_fed_first(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(2000);
        int x = 5884000;
        Kit.hold(level, x, Z, 112);
        Kit.prepare(level, x, Z, 112);
        com.jrpetty.mcassistant.entity.VillageFolkEntity farmer = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x, Z), 0.0F);
        helper.assertTrue(farmer != null && farmer.ownerId() != null, "a village");
        UUID id = farmer.ownerId();
        Villages.Village v = Villages.get(id);
        BlockPos heart = v.centre();
        com.jrpetty.mcassistant.entity.LandUse.builtRingsForTests(id, 1);
        int line = com.jrpetty.mcassistant.entity.LandUse.growthReach(id);
        // A first square a step past the line, all of it under furrows.
        BlockPos site = Kit.surface(level, heart.getX() + line + 6, heart.getZ());
        farmer.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.FARM);
        farmer.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(site, 4, com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH), "Farm");
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) level.setBlockAndUpdate(site.offset(dx, -1, dz), Blocks.FARMLAND.defaultBlockState());
        }
        boolean wayBefore = com.jrpetty.mcassistant.entity.LandUse.inTheWayForTests(id, heart, farmer);
        farmer.growTheFieldForTests();
        com.jrpetty.mcassistant.entity.WorkZone z = farmer.workZone();
        boolean wayAfter = com.jrpetty.mcassistant.entity.LandUse.inTheWayForTests(id, heart, farmer);
        Kit.log("[VT] cg06 growth line " + line + ": a full field " + site.subtract(heart).toShortString() + " grew to " + (2 * z.radius() + 1)
            + " across round " + z.center().subtract(heart).toShortString() + "; in the way " + wayBefore + " -> " + wayAfter);
        helper.assertTrue(!wayBefore && z.radius() == 13, "a full field past the line widens: " + z.radius());
        helper.assertTrue(!wayAfter, "widened, it is not in the town's way");
        helper.assertTrue(z.center().getX() == site.getX() + 9 && z.center().getZ() == site.getZ(),
            "it grew away from the town, its first square the row nearest it: " + z.center().subtract(site).toShortString());
        // The same field inside the line: kept while there are no books, or short ones; bought once the town is fed.
        BlockPos near = Kit.surface(level, heart.getX() + line - 8, heart.getZ());
        farmer.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(near, 4, com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH), "Farm");
        helper.assertTrue(com.jrpetty.mcassistant.entity.LandUse.inTheWayForTests(id, heart, farmer), "a field inside the line is in the way");
        long day = level.getDayTime() / 24000L;
        com.jrpetty.mcassistant.entity.Leader.booksForTests(id, null);
        int none = com.jrpetty.mcassistant.entity.LandUse.tick(level, v);
        com.jrpetty.mcassistant.entity.Leader.booksForTests(id, new com.jrpetty.mcassistant.entity.Leader.Books(2, 1, 6, 1.0, 6.0, 0.3,
            com.jrpetty.mcassistant.entity.Leader.Plan.SHORT, day));
        int hungry = com.jrpetty.mcassistant.entity.LandUse.tick(level, v);
        boolean kept = farmer.workZone() != null;
        com.jrpetty.mcassistant.entity.Leader.booksForTests(id, new com.jrpetty.mcassistant.entity.Leader.Books(400, 12, 6, 12.0, 6.0, 66.0,
            com.jrpetty.mcassistant.entity.Leader.Plan.PLENTY, day));
        // [land100] Fed, with nothing waiting for a lot: let be. A building with nowhere to stand: bought, and paid for.
        Ledger.addCoins(id, 20);
        int idle = com.jrpetty.mcassistant.entity.LandUse.tick(level, v);
        com.jrpetty.mcassistant.entity.LandUse.noLot(id, day);
        int fed = com.jrpetty.mcassistant.entity.LandUse.tick(level, v);
        com.jrpetty.mcassistant.entity.LandUse.builtRingsForTests(id, null);
        Kit.log("[VT] cg06 bought out with no books " + none + ", short of food " + hungry + " (field kept " + kept + "), fed " + fed);
        helper.assertTrue(none == 0 && hungry == 0 && kept, "no field taken from a town with no books, or a hungry one");
        helper.assertTrue(idle == 0, "no field taken with nothing to put on it: " + idle);
        helper.assertTrue(fed == 1 && farmer.workZone() != null && !com.jrpetty.mcassistant.entity.WorkZone.around(near, 4,
            com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH).center().equals(farmer.workZone().center()), "the same field bought out once the town is fed: " + fed);
        // [homes426] Bringing in a little less than it eats: kept, till folk wait for homes and there is a week put by.
        farmer.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(near, 4, com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH), "Farm");
        com.jrpetty.mcassistant.entity.LandUse.builtRingsForTests(id, 1);
        com.jrpetty.mcassistant.entity.Leader.booksForTests(id, new com.jrpetty.mcassistant.entity.Leader.Books(300, 5, 6, 5.0, 6.0, 50.0,
            com.jrpetty.mcassistant.entity.Leader.Plan.STEADY, day));
        Ledger.addCoins(id, 20);
        Ledger.note(id, "land.day", "");
        Villages.tentedForTests(id, 0);
        int housed = com.jrpetty.mcassistant.entity.LandUse.tick(level, v);
        Villages.tentedForTests(id, 30);
        int waiting = com.jrpetty.mcassistant.entity.LandUse.tick(level, v);
        com.jrpetty.mcassistant.entity.LandUse.builtRingsForTests(id, null);
        Kit.log("[VT] cg06 eating a little more than it grows, fifty days put by: housed " + housed + ", folk waiting for homes " + waiting + " (homes first " + Villages.homesFirst(id) + ")");
        helper.assertTrue(housed == 0 && waiting == 1, "a near field given up for homes, with food put by: housed " + housed + ", waiting " + waiting);
        helper.succeed();
    }

    /** [spare441] Farmland nobody farms goes to a town that wants the ground: the nearest squares, never one that is farmed. */
    @GameTest(template = EMPTY, batch = "cg12_spare_farmland", timeoutTicks = 600)
    public static void cg12_spare_farmland(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(3000);
        int x = 3870000;
        int reach = TownPlan.reach(6) + 40;
        Kit.hold(level, x, Z, reach);
        Kit.prepare(level, x, Z, reach);
        com.jrpetty.mcassistant.entity.VillageFolkEntity f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x, Z), 0.0F);
        helper.assertTrue(f != null && f.ownerId() != null, "a village");
        UUID id = f.ownerId();
        Villages.Village v = Villages.get(id);
        BlockPos heart = v.centre();
        int side = TownPlan.NORTH;
        Villages.setFieldsSide(id, side);
        CityGrowth.setRings(id, 6);
        com.jrpetty.mcassistant.entity.LandUse.builtRingsForTests(id, 5);
        List<int[]> kept = new ArrayList<>();
        for (int[] sq : Villages.fieldSquares(side)) if (!com.jrpetty.mcassistant.entity.LandUse.given(id, side, sq)) kept.add(sq);
        helper.assertTrue(kept.size() > 6, "squares kept for fields: " + kept.size());
        int[] farmed = kept.get(0), sown = kept.get(1);
        f.setJob(com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.FARM);
        f.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(Kit.surface(level, heart.getX() + farmed[0], heart.getZ() + farmed[1]), 8,
            com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH), "Its Field");
        // (a patch with something sown on it, nobody's plot: left alone as well)
        for (int i = -7; i <= 7; i++) for (int k = -7; k <= 7; k++) {
            level.setBlockAndUpdate(Kit.surface(level, heart.getX() + sown[0] + i, heart.getZ() + sown[1] + k).below(),
                net.minecraft.world.level.block.Blocks.FARMLAND.defaultBlockState());
        }
        int[] before = com.jrpetty.mcassistant.entity.LandUse.numbers(id);
        int gave = com.jrpetty.mcassistant.entity.LandUse.giveOverForTests(level, v, 4);
        int[] after = com.jrpetty.mcassistant.entity.LandUse.numbers(id);
        List<String> now = new ArrayList<>();
        for (int[] sq : kept) if (com.jrpetty.mcassistant.entity.LandUse.given(id, side, sq)) now.add(sq[0] + "," + sq[1]);
        Kit.log("[VT] cg12 kept " + kept.size() + " squares, farmed " + farmed[0] + "," + farmed[1] + ", sown " + sown[0] + "," + sown[1] + "; gave " + gave + ": " + now
            + "; lots {built, kept off, free, all} " + java.util.Arrays.toString(before) + " -> " + java.util.Arrays.toString(after));
        helper.assertTrue(gave == 4 && now.size() == 4, "four squares given over: " + now);
        helper.assertTrue(Villages.onFarmland(id, farmed[0], farmed[1], 0, 0), "the farmed square is farmland still");
        helper.assertTrue(Villages.onFarmland(id, sown[0], sown[1], 0, 0), "and the sown one");
        helper.assertTrue(!Villages.onFarmland(id, kept.get(2)[0], kept.get(2)[1], 0, 0), "the next one is the town's");
        helper.assertTrue(after[1] < before[1] && after[2] > before[2], "and there are more lots to build on");
        com.jrpetty.mcassistant.entity.LandUse.builtRingsForTests(id, null);
        helper.succeed();
    }

    /** [homeland490] Folk in tents and not a lot for a house: the farmland nobody farms goes to the town though its barns are not full; with nobody in tents it stays farmland. */
    @GameTest(template = EMPTY, batch = "cg15_homes_on_idle_fields", timeoutTicks = 600)
    public static void cg15_homes_on_idle_fields(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        CityGrowth.resetForTests();
        level.setDayTime(3000);
        int x = 5920000;
        int reach = TownPlan.reach(6) + 40;
        Kit.hold(level, x, Z, reach);
        Kit.prepare(level, x, Z, reach);
        com.jrpetty.mcassistant.entity.VillageFolkEntity f = null;
        for (int k = 0; k < 8; k++) f = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x + k * 2, Z), 0.0F);
        helper.assertTrue(f != null && f.ownerId() != null, "a village");
        UUID id = f.ownerId();
        Villages.Village v = Villages.get(id);
        Villages.setFieldsSide(id, TownPlan.NORTH);
        CityGrowth.setRings(id, TownPlan.MAX_RINGS);                     // every ring laid out: no more room to be had that way
        Villages.tentedForTests(id, 0);
        look(level, v, "house");
        com.jrpetty.mcassistant.entity.LandUse.tick(level, v);
        String housed = Ledger.note(id, "land.spare");
        Villages.tentedForTests(id, 5);
        boolean room = CityGrowth.noRoomForHomes(id);
        com.jrpetty.mcassistant.entity.LandUse.tick(level, v);
        String waiting = Ledger.note(id, "land.spare");
        Kit.log("[VT] cg15 nobody in tents: " + housed + "; five of eight in them, no room for homes " + room + ": " + waiting);
        helper.assertTrue(housed == null || housed.isEmpty(), "nobody in tents, its farmland is left alone: " + housed);
        helper.assertTrue(room && waiting != null && waiting.split(";").length == 4, "folk in tents, four squares to build on: " + waiting);
        helper.succeed();
    }

    /** [tangle441] A field laid over a pen, and one over another field: the farmer with the less standing takes clear ground, the pen stays. */
    @GameTest(template = EMPTY, batch = "cg13_tangled_plots", timeoutTicks = 600)
    public static void cg13_tangled_plots(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        level.setDayTime(3000);
        int x = 3882000;
        int reach = TownPlan.reach(4) + 40;
        Kit.hold(level, x, Z, reach);
        Kit.prepare(level, x, Z, reach);
        com.jrpetty.mcassistant.entity.VillageFolkEntity first = VillageFolkSpawnerBlock.raise(level, Kit.surface(level, x, Z), 0.0F);
        helper.assertTrue(first != null && first.ownerId() != null, "a village");
        UUID id = first.ownerId();
        Villages.Village v = Villages.get(id);
        BlockPos heart = v.centre();
        Villages.setFieldsSide(id, TownPlan.NORTH);
        List<com.jrpetty.mcassistant.entity.VillageFolkEntity> folk = new ArrayList<>();
        folk.add(first);
        for (int i = 0; i < 4; i++) {
            com.jrpetty.mcassistant.entity.VillageFolkEntity f = McAssistantMod.VILLAGE_FOLK.get().create(level);
            BlockPos s = Kit.surface(level, heart.getX() + 3 + i, heart.getZ() + 3);
            f.moveTo(s.getX() + 0.5, s.getY(), s.getZ() + 0.5, 0.0F, 0.0F);
            f.rename(com.jrpetty.mcassistant.entity.Names.freeFor(id));
            com.jrpetty.mcassistant.VillageSpawner.starterKit(f);
            f.joinVillage(id, heart);
            level.addFreshEntity(f);
            Villages.recordBirth(id);
            folk.add(f);
        }
        com.jrpetty.mcassistant.entity.AssistantEntity.StationTask farm = com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.FARM,
            ranch = com.jrpetty.mcassistant.entity.AssistantEntity.StationTask.RANCH;
        // A pen with a big field half over it; two that share one field; and one on its own.
        int[][] at = { { 100, 0 }, { 112, 6 }, { -100, 40 }, { -100, 40 }, { 0, 110 } };
        int[] r = { 6, 13, 13, 13, 13 };
        com.jrpetty.mcassistant.entity.AssistantEntity.StationTask[] trade = { ranch, farm, farm, farm, farm };
        List<BlockPos> was = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            com.jrpetty.mcassistant.entity.VillageFolkEntity f = folk.get(i);
            f.setJob(trade[i]);
            BlockPos c = Kit.surface(level, heart.getX() + at[i][0], heart.getZ() + at[i][1]);
            f.assignPlot(com.jrpetty.mcassistant.entity.WorkZone.around(c, r[i], com.jrpetty.mcassistant.entity.WorkZone.DEFAULT_DEPTH), "Plot " + i);
            was.add(f.workZone().center());
        }
        int moved = com.jrpetty.mcassistant.entity.LandUse.untangleForTests(level, v, 5);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5; i++) sb.append(folk.get(i).workZone() == null ? "none" : folk.get(i).workZone().center().subtract(heart).toShortString()).append("; ");
        Kit.log("[VT] cg13 moved " + moved + "; now: " + sb);
        helper.assertTrue(moved == 1, "one moved: " + moved);
        for (int i : new int[]{ 0, 2, 3, 4 }) helper.assertTrue(was.get(i).equals(folk.get(i).workZone().center()), "plot " + i + " stays where it was");
        com.jrpetty.mcassistant.entity.WorkZone now = folk.get(1).workZone();
        helper.assertTrue(now != null && !now.overlaps(folk.get(0).workZone()), "the farmer's on clear ground");
        helper.assertTrue(com.jrpetty.mcassistant.entity.LandUse.untangleForTests(level, v, 5) == 0, "and there is nothing more to put right");
        helper.succeed();
    }
}
