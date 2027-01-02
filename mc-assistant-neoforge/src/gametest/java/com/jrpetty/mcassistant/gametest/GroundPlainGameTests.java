package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.Founding;
import com.jrpetty.mcassistant.entity.GroundCrew;
import com.jrpetty.mcassistant.entity.MineWay;
import com.jrpetty.mcassistant.entity.SiteClaims;
import com.jrpetty.mcassistant.entity.Terraform;
import com.jrpetty.mcassistant.entity.TownJobs;
import com.jrpetty.mcassistant.entity.TownMine;
import com.jrpetty.mcassistant.entity.TownPlain;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.village.FoundingPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * [ground3] The town's plain, levelled by its own folk.
 *
 * <ul>
 * <li>gp_*: a town founded on each kind of ground (built in the test: a meadow, rolling hills, a hillside, a mountainside,
 *     a forest, a river's banks, a coast, a valley, a desert, snow, a swamp). At its founding nothing is shaped: no column
 *     moves but by a hand's swing (the plain's own count), nothing is done at once, and what the founding says claims no
 *     level ground. Then the folk work it (the works sped up, TownJobs.instantForTests, but still a column and a block at a
 *     time through the plain's own code), and the plain is one level within a block, its graded edge has no face over a
 *     block against anything round it and meets the land, its slopes are dressed in the land's own top (never bare earth,
 *     never grass on the desert), water kept is still there, and the town's sites claim no ground twice.</li>
 * <li>gp_mine: a town on a meadow with a stony hill out past it: its mine goes at the hill's foot, by the stone, off the
 *     plain, at the plain's height; the way to it reaches its entrance and keeps off the pithead; no site overlaps.</li>
 * </ul>
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class GroundPlainGameTests {

    private static final String EMPTY = "empty";
    private static final int X0 = 4_600_000, Z = 120000, FOLK = 8;
    private static final String[] KINDS = { "meadow", "rolling", "hillside", "mountainside", "forest", "waters", "coast", "valley",
        "desert", "snowy", "swamp" };

    // ============================================================ the ground

    /** Lay one kind of ground round {@code cx, cz}: the Terraform tests' own six, and five more made here. */
    static void lay(ServerLevel level, String kind, int cx, int cz, int half) {
        switch (kind) {
            case "meadow", "hillside", "forest", "waters", "desert", "snowy" -> TerraformGameTests.lay(level, kind, cx, cz, half);
            default -> layMore(level, kind, cx, cz, half);
        }
    }

    private static void layMore(ServerLevel level, String kind, int cx, int cz, int half) {
        TerraformGameTests.Land l = new TerraformGameTests.Land(level);
        int base = level.getMinBuildHeight() + 1, b = base + 22;
        RandomSource rnd = RandomSource.create(kind.hashCode());
        BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState(), dirt = Blocks.DIRT.defaultBlockState(), stone = Blocks.STONE.defaultBlockState(),
            sand = Blocks.SAND.defaultBlockState(), water = Blocks.WATER.defaultBlockState();
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                int h;
                BlockState top = grass;
                int sea = Integer.MIN_VALUE;
                switch (kind) {
                    case "rolling" -> h = b + (int) Math.round(4 * Math.sin(dx / 14.0) * Math.cos(dz / 17.0) + 2 * Math.sin(dz / 9.0));
                    case "mountainside" -> {
                        double rise = Math.max(0, Math.min(44, (dx - 12) * 1.2 + 3 * Math.sin(dz / 8.0)));
                        h = b + (int) Math.round(rise);
                        if (rise > 12) top = stone;
                    }
                    case "coast" -> {
                        if (dx < -34) { h = b - 8 + Math.max(0, (dx + 60) / 6); sea = b - 1; top = sand; }
                        else { h = b + (int) Math.round(1.5 * Math.sin(dz / 10.0) + Math.max(0, dx - 10) / 8.0); if (dx < -28) top = sand; }
                    }
                    case "ridges" -> h = b + Math.abs(Math.floorMod(dx, 16) - 8);         // eight up and eight down, all the way: nowhere for a house
                    case "valley" -> h = b + (int) Math.round(Math.max(0, Math.abs(dx) - 26) * 0.7 + Math.sin(dz / 12.0));
                    default -> {                                                      // swamp: low and wet
                        h = b + (int) Math.round(Math.sin(dx / 6.0) * Math.cos(dz / 7.0));
                        if ((Math.sin(dx / 5.0 + dz / 9.0) > 0.6 || Math.cos(dz / 6.0 - dx / 11.0) > 0.85) && h <= b) {
                            sea = b; h = b - 1; top = Blocks.MUD.defaultBlockState();
                        }
                    }
                }
                TerraformGameTests.column(l, cx + dx, cz + dz, base, h, top, top.is(Blocks.SAND) ? sand : dirt, stone);
                if (sea != Integer.MIN_VALUE) for (int y = h + 1; y <= sea; y++) l.put(cx + dx, y, cz + dz, water);
            }
        }
        if (kind.equals("swamp")) {
            for (int i = 0; i < 12; i++) {
                int tx = -half + 8 + rnd.nextInt(2 * half - 16), tz = -half + 8 + rnd.nextInt(2 * half - 16);
                int h = level.getMinBuildHeight();
                for (int y = b + 3; y > b - 4; y--) if (!l.get(cx + tx, y, cz + tz).isAir()) { h = y; break; }
                if (!l.get(cx + tx, h, cz + tz).is(Blocks.GRASS_BLOCK)) continue;
                TerraformGameTests.wildTree(l, cx + tx, h + 1, cz + tz, 5, 2, Blocks.OAK_LOG, Blocks.OAK_LEAVES, true, false);
            }
        }
        l.done();
    }

    // ============================================================ the checks

    static int ground(ServerLevel level, int x, int z) {
        return Terraform.groundY(level, x, z);
    }

    /** Is there anything somebody built in this column, near its top (the camp's beds, the stores, the board)? */
    static boolean built(ServerLevel level, int x, int z, int y) {
        for (int q = y - 1; q <= y + 4; q++) {
            BlockState s = level.getBlockState(new BlockPos(x, q, z));
            if (!s.isAir() && !Terraform.natural(s)) return true;
        }
        return false;
    }

    /** A top the land wears (turf, sand, snow, mud), as against bare earth or rock. */
    static boolean dressed(BlockState s) {
        return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.SAND) || s.is(Blocks.RED_SAND) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.PODZOL)
            || s.is(Blocks.MYCELIUM) || s.is(Blocks.MUD) || s.is(Blocks.MOSS_BLOCK);
    }

    /** Found a town on this ground and see it through: nothing shaped at its founding, then the plain worked and looked over. */
    static void terrain(GameTestHelper helper, String kind) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Founding.resetForTests(level.getServer());
        TownJobs.instantForTests(false);
        level.setDayTime(1000);
        int idx = java.util.Arrays.asList(KINDS).indexOf(kind);
        int cx = X0 + 4000 * idx, cz = Z;
        int radius = FoundingPlan.coreRadius(FOLK), outer = radius + FoundingPlan.BAND_MAX, half = outer + 14;
        Kit.hold(level, cx, cz, half + 16);
        Kit.prepare(level, cx, cz, half + 16);
        lay(level, kind, cx, cz, half);
        int side = 2 * half + 1;
        int[] before = new int[side * side];
        boolean[] turfBefore = new boolean[side * side];
        boolean[] wetBefore = new boolean[side * side];
        for (int dx = -half; dx <= half; dx++) for (int dz = -half; dz <= half; dz++) {
            int i = (dz + half) * side + dx + half, x = cx + dx, z = cz + dz, g = ground(level, x, z);
            before[i] = g;
            BlockState t = level.getBlockState(new BlockPos(x, g, z));
            turfBefore[i] = dressed(t);
            wetBefore[i] = !t.getFluidState().isEmpty();
        }
        BlockPos heart = Kit.surface(level, cx, cz);
        long hand0 = TownPlain.byHand, once0 = TownPlain.atOnce, quick0 = GroundCrew.quickly;
        Founding.Outcome o = Founding.foundNow(level, heart, FOLK, 0F, null);
        Kit.log("[VT] gp " + kind + " founding: " + o.message());
        helper.assertTrue(o.ok(), "founded: " + o.message());
        final UUID[] town = { null };
        final long[] workFrom = { -1 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            if (town[0] == null) {
                if (Founding.near(level, heart, 8)) return;
                Villages.Village v = Villages.nearest(level, heart, 64);
                if (v == null) { helper.fail(kind + ": no town was founded"); return; }
                town[0] = v.id();
                // ---- (1) at the founding: marked, not shaped
                Kit.Expect expect = new Kit.Expect();
                int moved = 0;
                for (int dx = -half; dx <= half; dx++) for (int dz = -half; dz <= half; dz++) {
                    int i = (dz + half) * side + dx + half;
                    if (ground(level, cx + dx, cz + dz) != before[i]) moved++;
                }
                long hands = TownPlain.byHand - hand0;
                Kit.log("[VT] gp " + kind + " founded @" + t + ": " + moved + " columns moved, " + hands + " blocks by hand; " + TownPlain.status(v.id()));
                expect.that(TownPlain.has(v.id()), kind + ": the town has its plain planned");
                expect.that(TownPlain.atOnce == once0 && GroundCrew.quickly == quick0, kind + ": nothing done at once at the founding");
                expect.that(moved <= hands + 4, kind + ": no column moved but by a hand: " + moved + " moved, " + hands + " swings");
                String said = Founding.saidForTests(v.id());
                Kit.log("[VT] gp " + kind + " said: " + said);
                // ---- (3) honest words
                expect.that(said != null && (TownPlain.finished(v.id()) || !said.contains("level ground") && said.contains("levelled by hand")),
                    kind + ": the founding claims no level ground before it is: " + said);
                if (!expect.clean()) { helper.fail(expect.summary()); return; }
                TownJobs.instantForTests(true);                                   // the folk's work sped up (a column a block at a time)
                workFrom[0] = t;
                return;
            }
            UUID id = town[0];
            if (!TownPlain.finished(id)) {
                if ((t - workFrom[0]) % 200 == 0) Kit.log("[VT] gp " + kind + " @" + t + " " + TownPlain.status(id));
                return;
            }
            if (t - workFrom[0] < 0) return;
            TownJobs.instantForTests(false);
            Kit.log("[VT] gp " + kind + " levelled @" + t + ": " + TownPlain.status(id));
            // ---- (2) the plain, its edge, its dressing
            Kit.Expect expect = new Kit.Expect();
            int lv = TownPlain.level(id);
            int core = 0, banked = 0, off = 0, faces = 0, bare = 0, grassOnSand = 0, unmet = 0, slopes = 0;
            String offAt = "", faceAt = "", bareAt = "", unmetAt = "";
            int[][] nb = { {1, 0}, {-1, 0}, {0, 1}, {0, -1} };
            for (int dx = -outer; dx <= outer; dx++) for (int dz = -outer; dz <= outer; dz++) {
                int x = cx + dx, z = cz + dz, i = (dz + half) * side + dx + half;
                int g = ground(level, x, z);
                if (TownPlain.coreAt(id, x, z) && !built(level, x, z, g) && !wetBefore[i]) {
                    core++;
                    int want = TownPlain.targetAt(id, x, z);
                    if (want != lv) banked++;                                    // held off the level by the plan: a bank kept by water
                    if (Math.abs(g - want) > 1) { off++; if (offAt.isEmpty()) offAt = x + "," + g + "," + z; }
                }
                // Every column the work changed, plain and edge: a block at most off each neighbour.
                if (TownPlain.targetAt(id, x, z) == Integer.MIN_VALUE || g == before[i] || built(level, x, z, g)) continue;
                boolean slope = TownPlain.slopeAt(id, x, z);
                if (slope) slopes++;
                BlockState top = level.getBlockState(new BlockPos(x, g, z));
                for (int[] n : nb) {
                    int nx = x + n[0], nz = z + n[1], j = (nz - cz + half) * side + (nx - cx + half);
                    BlockState nt = level.getBlockState(new BlockPos(nx, ground(level, nx, nz), nz));
                    if (!nt.getFluidState().isEmpty() || built(level, nx, nz, ground(level, nx, nz))) continue;
                    int gn = ground(level, nx, nz), d = Math.abs(gn - g);
                    // A slot in the land (a ravine's floor, walled by the land beside it) is the land's own: its walls are not
                    // the plain's faces.
                    int walls = 0;
                    if (gn < g) {
                        for (int[] m : nb) if (ground(level, nx + m[0], nz + m[1]) > gn + 1 && (nx + m[0] != x || nz + m[1] != z)) walls++;
                        // or walled both sides across it, within two (a ravine three wide)
                        for (int[][] ax : new int[][][]{ { {1, 0}, {-1, 0} }, { {0, 1}, {0, -1} } }) {
                            boolean a = false, b = false;
                            for (int r = 1; r <= 2; r++) {
                                a |= ground(level, nx + ax[0][0] * r, nz + ax[0][1] * r) > gn + 3;
                                b |= ground(level, nx + ax[1][0] * r, nz + ax[1][1] * r) > gn + 3;
                            }
                            if (a && b && ax[0][0] * (x - nx) + ax[0][1] * (z - nz) == 0) walls++;
                        }
                    }
                    if (walls >= 1 && g - gn > 3 && gn == before[(nz - cz + half) * side + (nx - cx + half)]) continue;
                    if (d > 1) { faces++; if (faceAt.isEmpty()) faceAt = x + "," + g + "," + z + " against " + nx + "," + gn + "," + nz; }
                    if (TownPlain.targetAt(id, nx, nz) == Integer.MIN_VALUE && d > 1 && g != before[i]) {
                        unmet++;
                        if (unmetAt.isEmpty()) unmetAt = x + "," + z;
                    }
                }
                if (slope && turfBefore[i] && !dressed(top)) { bare++; if (bareAt.isEmpty()) bareAt = x + "," + g + "," + z + " " + top.getBlock(); }
                if (kind.equals("desert") && top.is(Blocks.GRASS_BLOCK)) grassOnSand++;
            }
            Kit.log("[VT] gp " + kind + " plain y=" + lv + ": " + core + " columns well in, " + off + " off a block or more (" + offAt + "); "
                + banked + " banked to water; " + slopes + " graded, " + faces + " faces over a block (" + faceAt + "), " + unmet + " not meeting the land (" + unmetAt + "), "
                + bare + " left bare (" + bareAt + ")");
            expect.that(core > 200, kind + ": a plain worth the name: " + core + " columns");
            expect.that(off == 0, kind + ": the plain one level within a block: " + off + " off (" + offAt + ")");
            expect.that(banked * 20 <= core, kind + ": the plain held off its level only by a bank kept to water: " + banked + " of " + core);
            expect.that(faces == 0, kind + ": no face over a block on the edge: " + faces + " (" + faceAt + ")");
            expect.that(unmet == 0, kind + ": the edge meets the land: " + unmet + " (" + unmetAt + ")");
            expect.that(bare == 0, kind + ": the graded edge dressed in the land's own top: " + bare + " bare (" + bareAt + ")");
            expect.that(grassOnSand == 0, kind + ": no grass laid on the desert: " + grassOnSand);
            // [edge92] The eight plots that front the square: free to be built on wherever the ground under them is the plain's own.
            int front = 0, refused = 0;
            String refusedAt = "";
            for (int[] at : new int[][]{ {8, 22}, {-8, 22}, {8, -22}, {-8, -22}, {22, 8}, {22, -8}, {-22, 8}, {-22, -8} }) {
                int x0 = cx + at[0] - 6, x1 = cx + at[0] + 6, z0 = cz + at[1] - 6, z1 = cz + at[1] + 6;
                boolean flat = true;
                for (int x = x0; x <= x1 && flat; x++) for (int z = z0; z <= z1 && flat; z++) {
                    int want = TownPlain.targetAt(id, x, z);
                    if (want != Integer.MIN_VALUE && want != lv) flat = false;
                }
                if (!flat) continue;
                front++;
                if (TownPlain.onSlope(id, x0, z0, x1, z1)) { refused++; if (refusedAt.isEmpty()) refusedAt = at[0] + "," + at[1]; }
            }
            Kit.log("[VT] gp " + kind + " plots fronting the square: " + front + " of 8 level, " + refused + " of them refused (" + refusedAt + ")");
            expect.that(refused == 0, kind + ": a level plot fronting the square may be built on: " + refused + " refused (" + refusedAt + ")");
            if (kind.equals("meadow") || kind.equals("coast") || kind.equals("desert")) {
                expect.that(front >= 4, kind + ": half the plots fronting the square level at the least: " + front);
            }
            if (kind.equals("waters")) {
                int wet = 0;
                for (int dz = -20; dz <= 20; dz++) if (!level.getFluidState(new BlockPos(cx - 28, ground(level, cx - 28, cz + dz), cz + dz)).isEmpty()) wet++;
                expect.that(wet >= 38, "waters: the river is still there, not filled: " + wet + " of 41");
            }
            if (kind.equals("coast")) {
                int wet = 0;
                for (int dz = -20; dz <= 20; dz++) if (!level.getFluidState(new BlockPos(cx - 50, ground(level, cx - 50, cz + dz), cz + dz)).isEmpty()) wet++;
                expect.that(wet >= 38, "coast: the sea is still the sea: " + wet + " of 41");
                // [sand454] And the green town's ground is green, or earth: no beach laid about it, but for the strand itself.
                int sandy = 0, was = 0;
                String sandAt = "";
                for (int dx = -outer; dx <= outer; dx++) for (int dz = -outer; dz <= outer; dz++) {
                    int x = cx + dx, z = cz + dz;
                    if (!TownPlain.coreAt(id, x, z) || built(level, x, z, ground(level, x, z))) continue;
                    if (dx < -28) was++;
                    BlockPos top = new BlockPos(x, ground(level, x, z), z);
                    if (!level.getBlockState(top).is(Blocks.SAND)) continue;
                    boolean strand = false;
                    for (int[] n : nb) strand |= !level.getFluidState(top.offset(n[0], 0, n[1])).isEmpty();
                    if (!strand) { sandy++; if (sandAt.isEmpty()) sandAt = top.toShortString(); }
                }
                Kit.log("[VT] gp coast sand on the town's own ground: " + sandy + " (" + sandAt + "), of " + was + " columns of beach in it");
                expect.that(was > 20 && sandy == 0, "coast: no sand about the green: " + sandy + " (" + sandAt + "), " + was);
            }
            overlaps(expect, kind, id);
            if (expect.clean()) helper.succeed();
            else helper.fail(expect.summary());
        });
    }

    /** No two of the town's sites claim the same ground. */
    static void overlaps(Kit.Expect expect, String label, UUID id) {
        List<SiteClaims.Claim> all = SiteClaims.all(id);
        int n = 0;
        String first = "";
        for (int a = 0; a < all.size(); a++) for (int b = a + 1; b < all.size(); b++) {
            SiteClaims.Claim p = all.get(a), q = all.get(b);
            if (p.x1() >= q.x0() && p.x0() <= q.x1() && p.z1() >= q.z0() && p.z0() <= q.z1()) {
                n++;
                if (first.isEmpty()) first = p.kind() + " and " + q.kind();
            }
        }
        Kit.log("[VT] gp " + label + " sites: " + SiteClaims.line(id));
        expect.that(n == 0, label + ": no two sites on the same ground: " + n + " (" + first + ")");
    }

    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "gp01_meadow")
    public static void gp01_meadow(GameTestHelper helper) { terrain(helper, "meadow"); }

    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "gp02_rolling")
    public static void gp02_rolling(GameTestHelper helper) { terrain(helper, "rolling"); }

    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "gp03_hillside")
    public static void gp03_hillside(GameTestHelper helper) { terrain(helper, "hillside"); }

    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "gp04_mountainside")
    public static void gp04_mountainside(GameTestHelper helper) { terrain(helper, "mountainside"); }

    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "gp05_forest")
    public static void gp05_forest(GameTestHelper helper) { terrain(helper, "forest"); }

    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "gp06_waters")
    public static void gp06_waters(GameTestHelper helper) { terrain(helper, "waters"); }

    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "gp07_coast")
    public static void gp07_coast(GameTestHelper helper) { terrain(helper, "coast"); }

    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "gp08_valley")
    public static void gp08_valley(GameTestHelper helper) { terrain(helper, "valley"); }

    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "gp09_desert")
    public static void gp09_desert(GameTestHelper helper) { terrain(helper, "desert"); }

    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "gp10_snowy")
    public static void gp10_snowy(GameTestHelper helper) { terrain(helper, "snowy"); }

    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "gp11_swamp")
    public static void gp11_swamp(GameTestHelper helper) { terrain(helper, "swamp"); }

    // ============================================================ the mine

    /**
     * gp12: a town on a meadow, a stony hill rising out past its plan to the east. Its plain levelled, its mine is opened:
     * at the hill's foot (the ground rising behind it, rock in the rise), off the plain, its floor near the plain's height;
     * the way the town would build to it reaches its entrance from the plain and never crosses the pithead; no two sites
     * on the same ground.
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "gp12_mine")
    public static void gp12_mine(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Founding.resetForTests(level.getServer());
        TownJobs.instantForTests(true);
        level.setDayTime(1000);
        int cx = X0 + 4000 * KINDS.length + 4000, cz = Z;
        int radius = FoundingPlan.coreRadius(FOLK), outer = radius + FoundingPlan.BAND_MAX;
        int foot = Math.max(TownMine.NEAREST, com.jrpetty.mcassistant.entity.TownDigs.PLAN_REACH + com.jrpetty.mcassistant.entity.TownDigs.MARGIN
            + TownMine.PITCH / 2 + 2) + 14;
        int west = outer + 14, east = foot + 70, north = Math.max(outer + 14, 80);
        Kit.hold(level, cx + (east - west) / 2, cz, Math.max((east + west) / 2, north) + 16);
        Kit.prepare(level, cx + (east - west) / 2, cz, Math.max((east + west) / 2, north) + 16);
        TerraformGameTests.Land l = new TerraformGameTests.Land(level);
        int base = level.getMinBuildHeight() + 1, b = base + 22;
        BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState(), dirt = Blocks.DIRT.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
        for (int dx = -west; dx <= east; dx++) for (int dz = -north; dz <= north; dz++) {
            double rise = Math.max(0, Math.min(36, (dx - foot) * 0.9));
            int h = b + (int) Math.round(rise + Math.sin(dz / 9.0) * (rise > 0 ? 2 : 0.5));
            TerraformGameTests.column(l, cx + dx, cz + dz, base, h, rise > 6 ? stone : grass, rise > 3 ? stone : dirt, stone);
        }
        l.done();
        BlockPos heart = Kit.surface(level, cx, cz);
        Founding.Outcome o = Founding.foundNow(level, heart, FOLK, 0F, null);
        helper.assertTrue(o.ok(), "founded: " + o.message());
        final UUID[] town = { null };
        helper.onEachTick(() -> {
            if (Founding.near(level, heart, 8)) return;
            if (town[0] == null) {
                Villages.Village v = Villages.nearest(level, heart, 64);
                if (v == null) { helper.fail("no town was founded"); return; }
                town[0] = v.id();
            }
            UUID id = town[0];
            if (!TownPlain.finished(id)) return;
            TownJobs.instantForTests(false);
            Villages.Village v = Villages.get(id);
            BlockPos site = TownMine.site(level, id, v.centre(), p -> level.getBlockState(p.below()).is(BlockTags.BASE_STONE_OVERWORLD)
                || level.getBlockState(p.below(4)).is(BlockTags.BASE_STONE_OVERWORLD));
            Kit.Expect expect = new Kit.Expect();
            expect.that(site != null, "the mine is opened somewhere");
            if (site == null) { helper.fail(expect.summary()); return; }
            int lv = TownPlain.level(id);
            int sy = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, site.getX(), site.getZ()) - 1;
            Kit.log("[VT] gp12 the mine at " + site.toShortString() + " (ground y=" + sy + "), the plain at y=" + lv + ", the hill's foot " + (cx + foot)
                + "; " + TownPlain.status(id));
            expect.that(TownPlain.targetAt(id, site.getX(), site.getZ()) == Integer.MIN_VALUE, "the mine is off the plain and its edge");
            boolean rock = false;
            for (int s = 0; s <= 24 && !rock; s += 2) {
                int x = site.getX() + s;
                int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, site.getZ()) - 1;
                rock = level.getBlockState(new BlockPos(x, y, site.getZ())).is(BlockTags.BASE_STONE_OVERWORLD)
                    || level.getBlockState(new BlockPos(x, y - 2, site.getZ())).is(BlockTags.BASE_STONE_OVERWORLD);
            }
            expect.that(rock, "the mine is beside the stone of the hill");
            expect.that(Math.abs(site.getX() - (cx + foot)) <= 24, "the mine is at the hill's foot, not up on it: " + (site.getX() - cx - foot) + " from the foot");
            expect.that(Math.abs(sy - lv) <= 6, "its entrance near the plain's height: y=" + sy + " against " + lv);
            List<int[]> way = MineWay.routeForTests(level, v.centre(), site);
            expect.that(way != null, "a way from the plain reaches the mine's entrance");
            if (way != null) {
                int keep = TownMine.PITCH / 2 + 1, through = 0;
                for (int[] c : way) if (Math.max(Math.abs(c[0] - site.getX()), Math.abs(c[1] - site.getZ())) <= keep) through++;
                int[] end = way.get(way.size() - 1);
                Kit.log("[VT] gp12 the way: " + way.size() + " steps, ending at " + end[0] + "," + end[1]);
                expect.that(through == 0, "the way never crosses the pithead: " + through + " steps on it");
            }
            overlaps(expect, "gp12", id);
            if (expect.clean()) helper.succeed();
            else helper.fail(expect.summary());
        });
    }

    // ============================================================ the square

    /**
     * [square78] gp13: the square of a town on rolling ground is one level floor. While the plain is still being levelled the
     * streets' hands are at work beside it, and pave no column that is not at its height; the plain done and the square paved,
     * a hole dug and paved at the bottom, one left open and a hump of cobbles are put right by hand; a player's own block on
     * the square, and the pit under it, are left as they are.
     */
    @GameTest(template = EMPTY, timeoutTicks = 9000, batch = "gp13_square")
    public static void gp13_square(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Founding.resetForTests(level.getServer());
        TownJobs.instantForTests(true);
        level.setDayTime(1000);
        int cx = X0 + 4000 * (KINDS.length + 3), cz = Z;
        int radius = FoundingPlan.coreRadius(FOLK), half = radius + FoundingPlan.BAND_MAX + 14;
        Kit.hold(level, cx, cz, half + 16);
        Kit.prepare(level, cx, cz, half + 16);
        lay(level, "rolling", cx, cz, half);
        BlockPos heart = Kit.surface(level, cx, cz);
        Founding.Outcome o = Founding.foundNow(level, heart, FOLK, 0F, null);
        helper.assertTrue(o.ok(), "founded: " + o.message());
        final UUID[] town = { null };
        final int[] stage = { 0 }, worst = { 0 };
        final long[] since = { 0 };
        final String[] first = { "" };
        final BlockPos[] spots = new BlockPos[4];
        helper.onEachTick(() -> {
            long now = helper.getTick();
            if (town[0] == null) {
                if (Founding.near(level, heart, 8)) return;
                Villages.Village v = Villages.nearest(level, heart, 64);
                if (v == null) { helper.fail("no town was founded"); return; }
                town[0] = v.id();
                Villages.ageForTests(v.id(), Villages.Age.STONE);
                return;
            }
            UUID id = town[0];
            Villages.Village v = Villages.get(id);
            int hx = v.centre().getX(), hz = v.centre().getZ(), lv = TownPlain.level(id);
            if (now % 10 == 0) {
                com.jrpetty.mcassistant.entity.Market.intoStoresForTests(level, id, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
                com.jrpetty.mcassistant.entity.TownWork.pavingForTests(level, v);
            }
            if (stage[0] < 2) {                                                  // nothing paved off the level, all the while
                int bad = 0;
                for (int dx = -11; dx <= 11; dx++) for (int dz = -11; dz <= 11; dz++) {
                    int want = TownPlain.targetAt(id, hx + dx, hz + dz);
                    if (want == Integer.MIN_VALUE) continue;
                    for (int y = want - 10; y <= want + 10; y++) {
                        if (y != want && paved(level.getBlockState(new BlockPos(hx + dx, y, hz + dz)))) {
                            bad++;
                            if (first[0].isEmpty()) first[0] = (hx + dx) + "," + y + "," + (hz + dz) + " for " + want + " @" + now;
                        }
                    }
                }
                worst[0] = Math.max(worst[0], bad);
            }
            switch (stage[0]) {
                case 0 -> {
                    if (!TownPlain.finished(id)) return;
                    stage[0] = 1;
                    since[0] = now;
                    // [heart78] As a town founded eight blocks under its plain (its heart kept at the day-one height), with more
                    // newcomers' beds than the founders' camp holds.
                    Villages.heartAt(id, lv - 7);
                }
                case 1 -> {
                    if (now - since[0] < 1200) return;
                    // [heart78] The heart stands on its square again, and the camp's beds are found there.
                    int beds = 0;
                    for (int dx = -14; dx <= 14; dx++) for (int dz = -14; dz <= 14; dz++) for (int y = lv - 12; y <= lv + 12; y++) {
                        BlockState s = level.getBlockState(new BlockPos(hx + dx, y, hz + dz));
                        if (s.getBlock() instanceof net.minecraft.world.level.block.BedBlock
                            && s.getValue(net.minecraft.world.level.block.BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.HEAD) beds++;
                    }
                    int seen = com.jrpetty.mcassistant.VillageSpawner.campBeds(level, v.centre()).size();
                    Kit.log("[VT] gp13 the heart at " + v.centre().getY() + ", the plain at " + lv + "; " + beds + " beds on the square, " + seen + " of them known to be the camp's");
                    if (v.centre().getY() != lv + 1) { helper.fail("the heart on its level square: " + v.centre() + ", the plain at " + lv); return; }
                    if (seen != beds || beds > 12) { helper.fail("every bed on the square known, and a dozen at most: " + seen + " of " + beds); return; }
                    int cobbled = 0, open = 0, off = 0;
                    for (int dx = -11; dx <= 11; dx++) for (int dz = -11; dz <= 11; dz++) {
                        BlockPos p = new BlockPos(hx + dx, lv, hz + dz);
                        if (paved(level.getBlockState(p))) cobbled++;
                        else if (level.getBlockState(p).isAir()) off++;
                        else open++;
                    }
                    Kit.log("[VT] gp13 the square: " + cobbled + " cells paved, " + open + " turf or built on, " + off + " open holes; most paved off its level " + worst[0]
                        + " " + first[0] + "; " + TownPlain.status(id));
                    if (worst[0] > 0) { helper.fail("a cell of the square paved off its level: " + first[0]); return; }
                    if (cobbled < 250 || off > 0) { helper.fail("the square paved, and no hole in it: " + cobbled + " paved, " + off + " holes"); return; }
                    // Four spots of plain paving: a hole paved at the bottom, one left open, a hump, and a player's.
                    int n = 0;
                    for (int dx = -9; dx <= 9 && n < 4; dx += 3) for (int dz = -9; dz <= 9 && n < 4; dz += 3) {
                        BlockPos p = new BlockPos(hx + dx, lv, hz + dz);
                        if (paved(level.getBlockState(p)) && level.getBlockState(p.above()).isAir()) spots[n++] = p;
                    }
                    if (n < 4) { helper.fail("four spots of paving to spoil: " + n); return; }
                    BlockState cobble = Blocks.COBBLESTONE.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
                    for (int y = 0; y < 3; y++) level.setBlockAndUpdate(spots[0].below(y), air);
                    level.setBlockAndUpdate(spots[0].below(3), cobble);
                    for (int y = 0; y < 2; y++) level.setBlockAndUpdate(spots[1].below(y), air);
                    level.setBlockAndUpdate(spots[2].above(), cobble);
                    level.setBlockAndUpdate(spots[2].above(2), cobble);
                    level.setBlockAndUpdate(spots[3], air);
                    level.setBlockAndUpdate(spots[3].below(), cobble);
                    com.jrpetty.mcassistant.entity.PlayerBlocks.markForTests(level, spots[3].below(), true);
                    int again = TownPlain.recheckForTests(level, id);
                    Kit.log("[VT] gp13 spoiled; " + again + " columns to put right");
                    if (again != 3) { helper.fail("the three spoiled columns taken up again, and not the player's: " + again); return; }
                    stage[0] = 2;
                    since[0] = now;
                }
                default -> {
                    if (now - since[0] < 800) return;
                    TownJobs.instantForTests(false);
                    Kit.Expect expect = new Kit.Expect();
                    for (int i = 0; i < 3; i++) {
                        expect.that(paved(level.getBlockState(spots[i])) && level.getBlockState(spots[i].above()).isAir() && !level.getBlockState(spots[i].below()).isAir(),
                            "spot " + i + " level and paved again: " + level.getBlockState(spots[i]).getBlock() + ", over it " + level.getBlockState(spots[i].above()).getBlock());
                    }
                    expect.that(level.getBlockState(spots[3]).isAir() && level.getBlockState(spots[3].below()).is(Blocks.COBBLESTONE), "the player's own block left as it is");
                    expect.that(TownPlain.finished(id), "and the plain done again: " + TownPlain.status(id));
                    com.jrpetty.mcassistant.entity.PlayerBlocks.markForTests(level, spots[3].below(), false);
                    if (expect.clean()) helper.succeed();
                    else helper.fail(expect.summary());
                }
            }
        });
    }

    // ============================================================ gp14: a town given its plain with its stores in a hollow

    /**
     * [middle85] A town already standing in a hollow five deep is given its plain, its stores chest set down again at its heart
     * while the ground was being read, a post with a sign beside it: the square comes out level all over, the chest up on it with
     * all that was in it. (The ground round the chest was left as somebody's, and the whole square graded down to it: the
     * stores stood at the bottom of a hole in the middle of the paving.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "gp14_hollow")
    public static void gp14_hollow(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 9890000, z = 90000;
        Kit.reset(level);
        level.setDayTime(1000);
        Founding.resetForTests(level.getServer());
        Kit.hold(level, x, z, 116);
        Kit.prepare(level, x, z, 116);
        int y = Kit.surface(level, x, z).getY();
        UUID[] town = { null };
        int[] stage = { 0 }, lv = { 0 };
        long[] since = { 0 };
        BlockPos heart = new BlockPos(x, y, z);
        helper.onEachTick(() -> {
            long now = helper.getTick();
            if (stage[0] == 0) {
                if (now < 5) return;
                com.jrpetty.mcassistant.entity.BridgeStage.flat(level, x - 100, x + 100, z - 100, z + 100, y);
                for (int dx = -100; dx <= 100; dx++) for (int dz = -100; dz <= 100; dz++) {
                    int up = Math.max(0, Math.min(5, Math.max(Math.abs(dx), Math.abs(dz)) - 4));
                    for (int k = 0; k < up; k++) level.setBlock(new BlockPos(x + dx, y + k, z + dz), (k == up - 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), 2);
                }
                Villages.Village v = com.jrpetty.mcassistant.entity.BridgeStage.town(level, x, z, y, 5);
                if (v == null) { helper.fail("a town"); return; }
                town[0] = v.id();
                TownJobs.instantForTests(true);
                com.jrpetty.mcassistant.entity.Founding.levelExisting(level, v, null);
                level.setBlock(heart, Blocks.CHEST.defaultBlockState(), 3);
                com.jrpetty.mcassistant.entity.ZoneChests.mark(level, heart);
                if (level.getBlockEntity(heart) instanceof net.minecraft.world.Container box) {
                    box.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT, 64));
                    box.setItem(9, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 7));
                    for (int i = 10; i < 27; i++) box.setItem(i, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT, 64));
                }
                level.setBlock(heart.east(2), Blocks.OAK_FENCE.defaultBlockState(), 3);
                level.setBlock(heart.east(2).above(), Blocks.OAK_SIGN.defaultBlockState(), 3);
                stage[0] = 1;
                return;
            }
            if (stage[0] == 1) {
                if (!TownPlain.has(town[0]) || !TownPlain.finished(town[0])) return;
                lv[0] = TownPlain.level(town[0]);
                int[] off = offLevel(level, x, z, lv[0]);
                int again = TownPlain.recheckForTests(level, town[0]);
                Kit.log("[VT] gp14 the plain at " + lv[0] + " (the heart was at " + y + "): " + off[0] + " columns of the square off it, the worst by " + off[1] + "; taken up again: " + again);
                stage[0] = 2;
                since[0] = now;
                return;
            }
            if (now - since[0] < 200 || !TownPlain.finished(town[0])) {
                if (now - since[0] > 2500) { TownJobs.instantForTests(false); helper.fail("the square not done: " + TownPlain.status(town[0])); }
                return;
            }
            TownJobs.instantForTests(false);
            int[] off = offLevel(level, x, z, lv[0]);
            BlockPos chest = new BlockPos(x, lv[0] + 1, z);
            int diamonds = level.getBlockEntity(chest) instanceof net.minecraft.world.Container box ? box.countItem(net.minecraft.world.item.Items.DIAMOND) : -1;
            Kit.log("[VT] gp14 after: " + off[0] + " columns off the level, the worst by " + off[1] + "; the chest on it holds " + diamonds + " diamonds; " + TownPlain.status(town[0]));
            Kit.Expect expect = new Kit.Expect();
            expect.that(lv[0] > y, "the plain is above the hollow: " + lv[0] + " over " + y);
            expect.that(off[0] == 0, "the square level all over: " + off[0] + " columns off it, the worst by " + off[1]);
            expect.that(diamonds == 7, "the stores chest up on the level with what was in it: " + diamonds);
            if (expect.clean()) helper.succeed();
            else helper.fail(expect.summary());
        });
    }

    // ============================================================ gp16: a crew cut down

    /**
     * [camp419] A founding party with its crew at the ground, cut down to two hands: the columns the others were at are let go of the
     * same moment, for the two to get to. (They were spoken for by nobody there from then on: fifteen of the camp's, and the founders'
     * beds waited on them for good.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 4000, batch = "gp16_crew_cut")
    public static void gp16_crew_cut(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Founding.resetForTests(level.getServer());
        TownJobs.instantForTests(false);
        level.setDayTime(1000);
        int cx = 9898000, cz = Z, folk = 24, half = FoundingPlan.coreRadius(folk) + FoundingPlan.BAND_MAX + 14;
        Kit.hold(level, cx, cz, half + 16);
        Kit.prepare(level, cx, cz, half + 16);
        lay(level, "rolling", cx, cz, half);
        Founding.Outcome o = Founding.foundNow(level, Kit.surface(level, cx, cz), folk, 0F, null);
        helper.assertTrue(o.ok(), "founded: " + o.message());
        int[] most = { 0 };
        long[] cut = { -1 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            Villages.Village v = Villages.nearest(level, new BlockPos(cx, level.getSeaLevel(), cz), 4096);
            if (level.getDayTime() % 24000L > 6000L) level.setDayTime(1000);
            if (v == null || !TownPlain.has(v.id())) return;
            int n = TownPlain.spokenForTests(level, v.id(), -1);
            if (cut[0] < 0) {
                most[0] = Math.max(most[0], n);
                if (n < 5) {
                    if (t > 3600) helper.fail("no crew at the ground to cut: " + n + " columns spoken for; " + TownPlain.status(v.id()));
                    return;
                }
                TownPlain.spokenForTests(level, v.id(), 2);
                cut[0] = t;
                return;
            }
            if (t - cut[0] < 60) return;
            Kit.log("[VT] gp16 " + most[0] + " columns spoken for by the crew; cut to two hands, " + n + " after " + (t - cut[0]) + " ticks");
            if (n <= 4) helper.succeed();
            else helper.fail("the columns of the hands let go are free: " + n + " still spoken for by two");
        });
    }

    // ============================================================ gp17: the ground for the first house

    /**
     * [home420] A town founded among steep ridges, its plain hardly begun: a look for the first house's lot finds none level, asks for the ground
     * of the best of them next, and the hands at the plain are at that ground first. (Sixty founders with six
     * hundred logs put by had no house begun on their second evening: the levelling went round the heart ring by ring.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "gp17_house_ground")
    public static void gp17_house_ground(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        Founding.resetForTests(level.getServer());
        TownJobs.instantForTests(false);
        level.setDayTime(1000);
        int cx = 9906000, cz = Z, folk = 24, half = FoundingPlan.coreRadius(folk) + FoundingPlan.BAND_MAX + 30;
        Kit.hold(level, cx, cz, half + 16);
        Kit.prepare(level, cx, cz, half + 16);
        lay(level, "ridges", cx, cz, half);
        Founding.Outcome o = Founding.foundNow(level, Kit.surface(level, cx, cz), folk, 0F, null);
        helper.assertTrue(o.ok(), "founded: " + o.message());
        int[] asked = { -1 }, early = { 0 };
        long[] at = { 0 };
        helper.onEachTick(() -> {
            long t = helper.getTick();
            Villages.Village v = Villages.nearest(level, new BlockPos(cx, level.getSeaLevel(), cz), 4096);
            if (level.getDayTime() % 24000L > 6000L) level.setDayTime(1000);
            if (v == null || !TownPlain.has(v.id())) return;
            if (asked[0] < 0) {
                if (t % 20 != 0) return;
                int before = TownPlain.wantedForTests(v.id());
                // Every lot a house would take as it lies, taken; then one that has to wait on its ground.
                Villages.Site s = null;
                String key = "house";
                int had = 0;
                for (int n = 1; n <= 240; n++) {
                    key = n == 1 ? "house" : "house+" + n;
                    s = Villages.siteFor(level, v.id(), key);
                    if (s == null) break;
                    had++;
                }
                String why = had + " lots good as they lay; then " + com.jrpetty.mcassistant.entity.SiteWhy.last(v.id(), key);
                if (s != null || !com.jrpetty.mcassistant.entity.SiteWhy.homesWaitOnGround(v.id())) {     // (the land still arriving)
                    if (t > 3000) helper.fail("no lot waits on its ground: " + why + "; " + TownPlain.status(v.id()));
                    return;
                }
                early[0] = TownPlain.wantedForTests(v.id());                         // not before everybody's beds; then, those down:
                TownPlain.noCampForTests(v.id());
                Villages.siteFor(level, v.id(), key);
                asked[0] = TownPlain.wantedForTests(v.id());
                at[0] = t;
                Kit.log("[VT] gp17 the first look: " + before + " columns asked for before it, " + early[0] + " while the camp waits, " + asked[0] + " after; " + why + "; " + TownPlain.status(v.id()));
                return;
            }
            int left = TownPlain.wantedForTests(v.id());
            if (left > asked[0] / 2 && t - at[0] < 2500) return;
            Kit.log("[VT] gp17 " + (t - at[0]) + " ticks on: " + left + " of " + asked[0] + " still to be got to; " + TownPlain.status(v.id()));
            Kit.Expect expect = new Kit.Expect();
            // [home421] Folk in tents: such a look counts toward the next ring of streets, though some lots' ground is still to be levelled.
            Villages.tentedForTests(v.id(), 30);
            com.jrpetty.mcassistant.entity.CityGrowth.resetForTests();
            for (int n = 1; n <= 2; n++) Villages.siteFor(level, v.id(), "house+" + (90 + n));
            String counted = com.jrpetty.mcassistant.entity.CityGrowth.report(v.id());
            Kit.log("[VT] gp17 " + counted + "; homes first: " + Villages.homesFirst(v.id()));
            expect.that(!Villages.homesFirst(v.id()) || counted.contains("nothing free: house 2") || !counted.startsWith("3 of"), "the looks counted: " + counted);
            expect.that(early[0] == 0, "nothing asked for while the camp's own ground waits: " + early[0] + " columns");
            expect.that(asked[0] >= 30, "the house's ground asked for: " + asked[0] + " columns");
            expect.that(left <= asked[0] / 2, "its ground first: " + left + " of " + asked[0] + " columns still to be got to");
            if (expect.clean()) helper.succeed();
            else helper.fail(expect.summary());
        });
    }

    // ============================================================ gp15: a town by the sea, a corner of its square in the water

    /**
     * [pond92] A town whose square has a corner in two blocks of the sea: the corner is filled and the square comes out level
     * all over, and the sea past it is still the sea. (The water was kept, and half the square graded down to it.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "gp15_shore")
    public static void gp15_shore(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 9892000, z = 90000;
        Kit.reset(level);
        level.setDayTime(1000);
        Founding.resetForTests(level.getServer());
        Kit.hold(level, x, z, 116);
        Kit.prepare(level, x, z, 116);
        int y = Kit.surface(level, x, z).getY();
        UUID[] town = { null };
        int[] stage = { 0 }, lv = { 0 };
        long[] since = { 0 };
        BlockPos heart = new BlockPos(x, y, z);
        helper.onEachTick(() -> {
            long now = helper.getTick();
            if (stage[0] == 0) {
                if (now < 5) return;
                com.jrpetty.mcassistant.entity.BridgeStage.flat(level, x - 100, x + 100, z - 100, z + 100, y);
                for (int dx = 6; dx <= 90; dx++) for (int dz = -90; dz <= -4; dz++) for (int k = 1; k <= 2; k++) {
                    level.setBlock(new BlockPos(x + dx, y - k, z + dz), Blocks.WATER.defaultBlockState(), 2);
                }
                Villages.Village v = com.jrpetty.mcassistant.entity.BridgeStage.town(level, x, z, y, 5);
                if (v == null) { helper.fail("a town"); return; }
                town[0] = v.id();
                TownJobs.instantForTests(true);
                level.setBlock(heart, Blocks.CHEST.defaultBlockState(), 3);
                com.jrpetty.mcassistant.entity.ZoneChests.mark(level, heart);
                if (level.getBlockEntity(heart) instanceof net.minecraft.world.Container box) {
                    for (int i = 0; i < 27; i++) box.setItem(i, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT, 64));
                }
                com.jrpetty.mcassistant.entity.Founding.levelExisting(level, v, null);
                stage[0] = 1;
                return;
            }
            if (stage[0] == 1) {
                if (!TownPlain.has(town[0]) || !TownPlain.finished(town[0])) return;
                lv[0] = TownPlain.level(town[0]);
                int[] off = offLevel(level, x, z, lv[0]);
                int again = TownPlain.recheckForTests(level, town[0]);
                Kit.log("[VT] gp15 the plain at " + lv[0] + ": " + off[0] + " columns of the square off it, the worst by " + off[1] + "; taken up again: " + again);
                stage[0] = 2;
                since[0] = now;
                return;
            }
            if (now - since[0] < 200 || !TownPlain.finished(town[0])) {
                if (now - since[0] > 2500) { TownJobs.instantForTests(false); helper.fail("the square not done: " + TownPlain.status(town[0])); }
                return;
            }
            TownJobs.instantForTests(false);
            int[] off = offLevel(level, x, z, lv[0]);
            int wet = 0;
            for (int dz = -60; dz <= -40; dz++) if (!level.getFluidState(new BlockPos(x + 40, y - 1, z + dz)).isEmpty()) wet++;
            Kit.log("[VT] gp15 after: " + off[0] + " columns off the level, the worst by " + off[1] + "; sea past it " + wet + " of 21; " + TownPlain.status(town[0]));
            Kit.Expect expect = new Kit.Expect();
            expect.that(off[0] == 0, "the square level all over: " + off[0] + " columns off it, the worst by " + off[1]);
            expect.that(wet == 21, "the sea still the sea: " + wet + " of 21");
            if (expect.clean()) helper.succeed();
            else helper.fail(expect.summary());
        });
    }

    /**
     * [pool482] A town whose square has a sinkhole in it, sheer, twenty deep with water from six down: roofed over with earth out from its rim, the
     * square level all over, and the water still down there. (It was left open, ten blocks down from the paving, with a footbridge over it.)
     */
    @GameTest(template = EMPTY, timeoutTicks = 6000, batch = "gp18_sinkhole")
    public static void gp18_sinkhole(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        int x = 9948000, z = 90000;
        Kit.reset(level);
        level.setDayTime(1000);
        Founding.resetForTests(level.getServer());
        Kit.hold(level, x, z, 116);
        Kit.prepare(level, x, z, 116);
        int y = Kit.surface(level, x, z).getY() + 24;
        UUID[] town = { null };
        int[] stage = { 0 }, lv = { 0 };
        long[] since = { 0 };
        BlockPos heart = new BlockPos(x, y, z);
        helper.onEachTick(() -> {
            long now = helper.getTick();
            if (stage[0] == 0) {
                if (now < 5) return;
                com.jrpetty.mcassistant.entity.BridgeStage.flat(level, x - 100, x + 100, z - 100, z + 100, y);
                com.jrpetty.mcassistant.entity.BridgeStage.box(level, x + 1, x + 12, y - 23, y - 5, z - 11, z + 5, Blocks.STONE.defaultBlockState());
                for (int dx = 3; dx <= 10; dx++) for (int dz = -9; dz <= 3; dz++) for (int k = 1; k <= 20; k++) {
                    level.setBlock(new BlockPos(x + dx, y - k, z + dz), (k <= 6 ? Blocks.AIR : Blocks.WATER).defaultBlockState(), 2);
                }
                Villages.Village v = com.jrpetty.mcassistant.entity.BridgeStage.town(level, x, z, y, 5);
                if (v == null) { helper.fail("a town"); return; }
                town[0] = v.id();
                TownJobs.instantForTests(true);
                level.setBlock(heart, Blocks.CHEST.defaultBlockState(), 3);
                com.jrpetty.mcassistant.entity.ZoneChests.mark(level, heart);
                if (level.getBlockEntity(heart) instanceof net.minecraft.world.Container box) {
                    for (int i = 0; i < 27; i++) box.setItem(i, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT, 64));
                }
                com.jrpetty.mcassistant.entity.Founding.levelExisting(level, v, null);
                stage[0] = 1;
                return;
            }
            if (!TownPlain.has(town[0]) || !TownPlain.finished(town[0])) {
                if (now > 5500) { TownJobs.instantForTests(false); helper.fail("the plain not done: " + TownPlain.status(town[0])); }
                return;
            }
            TownJobs.instantForTests(false);
            lv[0] = TownPlain.level(town[0]);
            int[] off = offLevel(level, x, z, lv[0]);
            int wet = stage[0] == 2 ? 2 : 0, roof = 0;                            // (the two posts left standing in it, under the roof)
            for (int dx = 3; dx <= 10; dx++) for (int dz = -9; dz <= 3; dz++) {
                if (!level.getFluidState(new BlockPos(x + dx, y - 12, z + dz)).isEmpty()) wet++;
                for (int k = 1; k <= 6; k++) if (!level.getBlockState(new BlockPos(x + dx, y - k, z + dz)).isAir()) roof++;
            }
            Kit.log("[VT] gp18 the plain at " + lv[0] + ": " + off[0] + " columns of the square off it, the worst by " + off[1] + "; over the pool's 104 columns " + roof
                + " blocks of earth, water under " + wet + "; " + TownPlain.status(town[0]));
            Kit.Expect expect = new Kit.Expect();
            expect.that(off[0] == 0, "the square level all over: " + off[0] + " columns off it, the worst by " + off[1]);
            expect.that(wet == 104, "the water left down there: " + wet + " of 104");
            expect.that(roof >= 200 && roof <= 320, "a roof over it, not a hole filled to the top: " + roof + " blocks");
            if (!expect.clean()) { helper.fail(expect.summary()); return; }
            if (stage[0] == 2) { helper.succeed(); return; }
            // The same hole in a plain planned round it, open again, and a footbridge over it on two posts, a furnace on that:
            stage[0] = 2;
            for (int dx = 3; dx <= 10; dx++) for (int dz = -9; dz <= 3; dz++) {
                TownPlain.leftForTests(town[0], x + dx, z + dz);
                for (int k = 1; k <= 20; k++) level.setBlock(new BlockPos(x + dx, y - k, z + dz), (k <= 6 ? Blocks.AIR : Blocks.WATER).defaultBlockState(), 2);
            }
            for (int dz = -11; dz <= 5; dz++) for (int dx = 5; dx <= 7; dx++) level.setBlock(new BlockPos(x + dx, y - 1, z + dz), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
            for (int k = 2; k <= 22; k++) for (int dx = 5; dx <= 7; dx += 2) level.setBlock(new BlockPos(x + dx, y - k, z - 3), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
            level.setBlock(new BlockPos(x + 5, y, z - 4), Blocks.FURNACE.defaultBlockState(), 3);
            TownJobs.instantForTests(true);
            int again = TownPlain.recheckForTests(level, town[0]);
            Kit.log("[VT] gp18 the hole open again, bridged: " + again + " columns taken up");
            if (again <= 0) helper.fail("the open pool looked at again: nothing of it taken up");
        });
    }

    /** How many columns of the square have their ground off this level, and the worst of them. */
    private static int[] offLevel(ServerLevel level, int x, int z, int lv) {
        int n = 0, worst = 0;
        for (int dx = -12; dx <= 12; dx++) for (int dz = -12; dz <= 12; dz++) {
            int g = com.jrpetty.mcassistant.entity.Terraform.groundY(level, x + dx, z + dz);
            if (level.getBlockState(new BlockPos(x + dx, g + 1, z + dz)).is(Blocks.COBBLESTONE)) g++;
            if (g != lv) {
                StringBuilder col = new StringBuilder();
                for (int y = Math.min(g, lv) - 1; y <= Math.max(g, lv) + 2; y++) col.append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(new BlockPos(x + dx, y, z + dz)).getBlock()).getPath()).append(' ');
                if (n < 3) Kit.log("[VT] gp14 off at " + dx + "," + dz + ": ground " + g + " for " + lv + ": " + col);
            }
            if (g != lv) { n++; worst = Math.max(worst, Math.abs(g - lv)); }
        }
        return new int[]{ n, worst };
    }

    private static boolean paved(BlockState s) {
        return s.is(Blocks.COBBLESTONE) || s.is(Blocks.STONE_BRICKS) || s.is(Blocks.DIRT_PATH) || s.is(Blocks.GRAVEL) || s.is(Blocks.MOSSY_COBBLESTONE);
    }
}
