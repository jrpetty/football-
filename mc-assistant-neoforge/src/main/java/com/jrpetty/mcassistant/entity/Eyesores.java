package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.Blueprints;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [tidy] What spoils a town's looks, found by walking it column by column: a slice a second (Tidy), the whole
 * town gone over about once a minute, every spot written down with what it is.
 *
 * <ul>
 * <li><b>Spills</b>: lava lying in the town; a lone puddle of water (a bucket spilt, a spring left where a pond was
 *     filled).</li>
 * <li><b>Holes</b> and pits in the town's ground, from a dent a block deep (a block taken for a tower, a turf cut) to a
 *     pit; a pothole in a street or on the square.</li>
 * <li><b>Saplings in the street</b> ([tidy6]): a wild tree felled where a street was to run, replanted on its stump.</li>
 * <li><b>Pillars</b>: a column of earth or stone standing up on its own (a folk that towered up to a tree's top or out
 *     of a night shelter left its blocks behind it); <b>stray blocks</b>: one block of earth or stone sitting on the
 *     ground, or hanging in the air, that nobody built.</li>
 * <li><b>Scaffolding</b> left standing.</li>
 * <li><b>Half-felled trees</b>: a trunk or a stump with no crown, standing on its own; <b>leaves</b> left hanging in
 *     the air with no trunk.</li>
 * <li><b>Torches on the ground</b> (a folk working in the dark drops one at its feet).</li>
 * <li><b>Worn ways</b> ([tidy6]): mud or churned earth beside a street or a path, where feet cut across.</li>
 * <li><b>Scars</b>: bare earth or rock in the town's turf where the ground was cut and never grassed over.</li>
 * <li><b>Camp beds</b> on the square once everybody has a bed in a house, and <b>chests</b> left out on the square or
 *     the streets once the storehouse stands.</li>
 * </ul>
 * Never anything in or round a building or a building going up (its lot, its doors' ways in, its steps), on the
 * fields, in the mine, on a worker's own ground, on the square's set spots (the well, the monuments), at the board,
 * nor anything a player put there (PlayerBlocks).
 *
 * <p>Walking it, the town's looks are measured as well (TownLooks): how green its open ground is, how much of its
 * streets is lit after dark, its flowers.
 */
public final class Eyesores {

    private Eyesores() {}

    /** What spoils the look, the worst first (the crew sees to the worst first). */
    public enum Kind {
        SPILL("a spill", 100), HOLE("a hole", 90), GAP("a gap left open", 85), PILLAR("a pillar", 80), CAMP_BED("a camp bed", 70),
        CHEST("a chest left out", 65), SCAFFOLD("scaffolding", 60), ROAD("a pothole in the street", 58), STRAY("a stray block", 55),
        TREE("a tree in the street", 52),
        SAPLING("a sapling in the street", 50), HALF_TREE("a half-felled tree", 45), TORCH("a torch on the ground", 30), SCAR("a scar in the turf", 25),
        WORN("a path worn into the mud", 20), LEAVES("leaves hanging in the air", 15);

        public final String words;
        public final int worst;

        Kind(String words, int worst) {
            this.words = words;
            this.worst = worst;
        }
    }

    /** One eyesore: what, where (the block to put right), and a word on it. */
    public record Spot(Kind kind, BlockPos pos, String note) {}

    /** A whole walk of the town: every eyesore found, and what the looks were made of. */
    public static final class Walk {
        public final List<Spot> spots = new ArrayList<>();
        public final Map<Kind, Integer> counts = new EnumMap<>(Kind.class);
        /** Open ground: green (turf, plants), bare (earth, rock). Streets: cells, lit. Flowers in the town. */
        public int green, bare, streets, lit, flowers;
        public long finished = -1L;
        /** For a proud town: dark street cells (the air over them), leaves hanging over a street, grass verges by one. */
        public final List<BlockPos> dark = new ArrayList<>(), overhang = new ArrayList<>(), verges = new ArrayList<>();

        /** [tidy6] Eyesores past the town as it stands, out to its growth line: the crew's to see to, not the looks'. */
        public final Map<Kind, Integer> fringe = new EnumMap<>(Kind.class);

        void add(Spot s) {
            spots.add(s);
            counts.merge(s.kind(), 1, Integer::sum);
        }

        void addFar(Spot s) {
            spots.add(s);
            fringe.merge(s.kind(), 1, Integer::sum);
        }

        /** In the town as it stands (what its looks are reckoned on). */
        public int total() {
            int n = 0;
            for (int k : counts.values()) n += k;
            return n;
        }

        public int count(Kind k) {
            return counts.getOrDefault(k, 0);
        }
    }

    /** A town's walk under way: its ground marked off, how far along, and what it has found so far. */
    private static final class Survey {
        int reach = -1, side, built;
        com.jrpetty.mcassistant.village.TownLayout plan = com.jrpetty.mcassistant.village.TownLayout.grid();   // [layout409] the town's own streets
        boolean[] keptOff;
        /** [tidy6] Kept off only as the margin round a building's lot: a street or the square there is still the town's to
         *  mend (a pothole in the street before a house's door stood all game, two blocks inside its lot's margin). */
        boolean[] margin;
        /** [strip475] Kept off for something other than a building that stands: ground claimed, worked, or being built on. */
        boolean[] claimed;
        /** [out441] How far out the town itself is walked; past it only round the buildings that stand out there ({@link #out}). */
        int core;
        boolean[] out;
        final List<BlockPos> outlying = new ArrayList<>();
        int cursor;
        Walk walking = new Walk(), last;
        boolean housed, storehouse;
        /** [tidy6] A walk just got round: the next step marks the ground off afresh. (Forgetting the ground at once, as
         *  before, had every spot read as kept off, and the crew idle, till the next step.) */
        boolean again;
    }

    private static final Map<UUID, Survey> SURVEYS = new ConcurrentHashMap<>();

    public static void resetForTests() {
        SURVEYS.clear();
    }

    /** The last whole walk of the town, or null if none has finished yet. */
    @Nullable
    public static Walk last(UUID village) {
        Survey s = SURVEYS.get(village);
        return s == null ? null : s.last;
    }

    /** Walk on through the town by so many columns (a whole walk finished and kept as the last one when it gets round). */
    public static void step(ServerLevel level, Villages.Village v, int columns) {
        if (!v.dim().equals(level.dimension()) || !Arrived.at(level, v.centre())) return;
        Survey s = SURVEYS.computeIfAbsent(v.id(), k -> new Survey());
        if (s.reach < 0 || s.again) {
            s.again = false;
            begin(level, v, s);
        }
        int n = s.side * s.side;
        for (int i = 0; i < columns && s.cursor < n; s.cursor++) {
            int dx = s.cursor % s.side - s.reach, dz = s.cursor / s.side - s.reach;
            if (!walked(s, dx, dz)) continue;                     // (nobody's ground: passed over, and not counted as a look)
            i++;
            column(level, v, s, dx, dz, s.walking);
        }
        if (s.cursor >= n) {
            s.walking.finished = level.getGameTime();
            s.last = s.walking;
            s.walking = new Walk();
            s.cursor = 0;
            s.again = true;
        }
    }

    /** The whole town walked now, at once (the tests, the audit). */
    public static Walk walkNow(ServerLevel level, Villages.Village v) {
        Survey s = SURVEYS.computeIfAbsent(v.id(), k -> new Survey());
        s.cursor = 0;
        s.walking = new Walk();
        s.reach = -1;
        begin(level, v, s);
        s.again = false;
        step(level, v, Integer.MAX_VALUE);
        return s.last == null ? new Walk() : s.last;
    }

    // ------------------------------------------------------------------ the ground kept off

    private static void begin(ServerLevel level, Villages.Village v, Survey s) {
        UUID id = v.id();
        // [tidy6] Walked out to the growth line (the ground the town will grow over: a dig or a stump left there is in
        // tomorrow's street), its looks measured on the town as it stands.
        int built = Villages.townReach(id);
        int reach = Math.max(built, Quarry.growthReach(id));
        // [out441] And round every building past that line: a big town finds its last lots out beyond it, and what lay about those
        // was nobody's to see to. (Willowplain's inn stood two hundred blocks out with a pool of lava open twelve blocks from its door.)
        s.core = reach;
        s.outlying.clear();
        BlockPos c = v.centre();
        for (Ledger.Building b : Ledger.buildings(id)) {
            int d = Math.max(Math.abs(b.anchor().getX() - c.getX()), Math.abs(b.anchor().getZ() - c.getZ()));
            if (d + OUT <= s.core || d > s.core + OUT_MOST || b.structure().equals("colony") || b.structure().equals("fortify")) continue;
            s.outlying.add(b.anchor());
            reach = Math.max(reach, d + OUT);
        }
        s.built = built;
        s.reach = reach;
        s.plan = Layouts.of(v);
        s.side = 2 * reach + 1;
        s.keptOff = new boolean[s.side * s.side];
        s.margin = new boolean[s.side * s.side];
        s.claimed = new boolean[s.side * s.side];
        s.out = s.outlying.isEmpty() ? null : new boolean[s.side * s.side];
        for (BlockPos b : s.outlying) {
            for (int x = b.getX() - c.getX() - OUT; x <= b.getX() - c.getX() + OUT; x++) {
                for (int z = b.getZ() - c.getZ() - OUT; z <= b.getZ() - c.getZ() + OUT; z++) {
                    if (Math.abs(x) <= s.reach && Math.abs(z) <= s.reach) s.out[(z + s.reach) * s.side + x + s.reach] = true;
                }
            }
        }
        for (Ledger.Building b : Ledger.buildings(id)) {
            if (b.structure().equals("fortify")) {
                ring(s, b.anchor().getX() - c.getX(), b.anchor().getZ() - c.getZ(), Watch.R, 2);
                continue;
            }
            int[] h = half(b.structure(), b.facing());
            lotBox(s, b.anchor().getX() - c.getX(), b.anchor().getZ() - c.getZ(), h[0], h[1]);           // the building itself, always
            marginBox(s, b.anchor().getX() - c.getX(), b.anchor().getZ() - c.getZ(), h[0] + 2, h[1] + 2);
        }
        for (Map.Entry<String, Villages.Site> e : Villages.sitesOf(id).entrySet()) {
            BlockPos a = e.getValue().anchor();
            if (e.getKey().equals("fortify")) {
                ring(s, a.getX() - c.getX(), a.getZ() - c.getZ(), e.getValue().radius(), 3);
                continue;
            }
            int[] h = half(e.getKey(), e.getValue().facing());
            box(s, a.getX() - c.getX(), a.getZ() - c.getZ(), h[0] + 3, h[1] + 3);
        }
        for (AssistantEntity a : Villages.folkOf(id)) {
            WorkZone z = a.workZone();
            if (z == null || !(a instanceof VillageFolkEntity f) || !VillageFolkEntity.producer(f.stationTask())) continue;
            int x0 = z.min().getX() - c.getX() - 1, x1 = z.max().getX() - c.getX() + 1;
            int z0 = z.min().getZ() - c.getZ() - 1, z1 = z.max().getZ() - c.getZ() + 1;
            for (int x = x0; x <= x1; x++) for (int zz = z0; zz <= z1; zz++) keep(s, x, zz);
        }
        for (TownPlan.Lot l : TownPlan.squareSpots()) box(s, l.x(), l.z(), l.halfAcross() + 1, l.halfDeep() + 1);
        BlockPos board = VillageBoards.boardOf(id);
        if (board != null) box(s, board.getX() - c.getX(), board.getZ() - c.getZ(), 2, 2);
        box(s, 0, 0, 1, 1);                                        // the heart: the founders' chest, the spawner
        // [sports6] The games' grounds as claimed (SportVenues): a goal's bar over its open mouth, a bunker, a ground half laid.
        for (SiteClaims.Claim cl : SportVenues.claimsOf(id)) {
            int x0 = Math.max(cl.x0(), c.getX() - reach), x1 = Math.min(cl.x1(), c.getX() + reach);
            int z0 = Math.max(cl.z0(), c.getZ() - reach), z1 = Math.min(cl.z1(), c.getZ() + reach);
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) keep(s, x - c.getX(), z - c.getZ());
        }
        s.housed = Villages.bedsMadeUp(level, id) >= Villages.headcount(id);
        s.storehouse = Storehouses.stands(id);
    }

    /** [out441] The ground walked round a building past the town's growth line, and how far past it such a building is looked for. */
    static final int OUT = 24, OUT_MOST = 160;

    /** [out441] Is this column walked at all: the town's own ground, or round a building that stands past it? */
    private static boolean walked(Survey s, int dx, int dz) {
        if (Math.max(Math.abs(dx), Math.abs(dz)) <= s.core) return true;
        return s.out != null && Math.abs(dx) <= s.reach && Math.abs(dz) <= s.reach && s.out[(dz + s.reach) * s.side + dx + s.reach];
    }

    /** [out441] Is ground this high the town's at this column: within sixteen blocks of the heart's, or of a building's out there? */
    private static boolean level16(Villages.Village v, Survey s, int x, int y, int z) {
        BlockPos c = v.centre();
        if (Math.abs(y - c.getY()) <= 16) return true;                                 // (else up a mountain or down a ravine)
        for (BlockPos b : s.outlying) {
            if (Math.abs(x - b.getX()) <= OUT && Math.abs(z - b.getZ()) <= OUT && Math.abs(y - b.getY()) <= 16) return true;
        }
        return false;
    }

    /** Half the width and depth of a building's lot as it stands (its drawing's whole, porches and eaves). */
    public static int[] half(String structure, Direction facing) {
        int[] h;
        try {
            h = Blueprints.has(structure) ? Blueprints.fullHalf(structure) : BuildGoal.footprint(structure);
        } catch (RuntimeException e) {
            h = new int[]{ 6, 6 };
        }
        return facing.getAxis() == Direction.Axis.X ? new int[]{ h[1], h[0] } : new int[]{ h[0], h[1] };
    }

    private static void box(Survey s, int cx, int cz, int hx, int hz) {
        for (int x = cx - hx; x <= cx + hx; x++) for (int z = cz - hz; z <= cz + hz; z++) keep(s, x, z);
    }

    /** [strip475] A standing building's own ground: kept off, but no claim of anybody else's. */
    private static void lotBox(Survey s, int cx, int cz, int hx, int hz) {
        for (int x = cx - hx; x <= cx + hx; x++) {
            for (int z = cz - hz; z <= cz + hz; z++) {
                if (Math.abs(x) <= s.reach && Math.abs(z) <= s.reach) s.keptOff[(z + s.reach) * s.side + x + s.reach] = true;
            }
        }
    }

    /**
     * [strip475] A trench or a hole in the open ground hard by a building: nothing else there is the crew's (the ground round a house is its own), but that is.
     * (A building's lot was kept off with two blocks round it, and the strip between its raised ground and the street's lies just there: along the whole of
     * a row in Ashacre, two wide and two and three deep, never once looked at.)
     */
    @Nullable
    private static Spot byALot(ServerLevel level, Villages.Village v, Survey s, int dx, int dz, BlockPos at, BlockState st, BlockState above) {
        if (Math.abs(dx) > s.reach || Math.abs(dz) > s.reach || s.claimed[(dz + s.reach) * s.side + dx + s.reach]) return null;
        if (!above.isAir() && !above.canBeReplaced() || TownBlocks.zone(level, v, at.above()) != TownBlocks.Zone.OPEN) return null;
        Spot spot = classify(level, s.storehouse, at, st, above, false);
        return spot != null && (spot.kind() == Kind.GAP || spot.kind() == Kind.HOLE) ? spot : null;
    }

    private static void marginBox(Survey s, int cx, int cz, int hx, int hz) {
        for (int x = cx - hx; x <= cx + hx; x++) {
            for (int z = cz - hz; z <= cz + hz; z++) {
                if (Math.abs(x) > s.reach || Math.abs(z) > s.reach) continue;
                s.margin[(z + s.reach) * s.side + x + s.reach] = true;
            }
        }
    }

    private static void ring(Survey s, int cx, int cz, int r, int w) {
        for (int x = cx - r - w; x <= cx + r + w; x++) {
            for (int z = cz - r - w; z <= cz + r + w; z++) {
                int d = Math.max(Math.abs(x - cx), Math.abs(z - cz));
                if (Math.abs(d - r) <= w) keep(s, x, z);
            }
        }
    }

    private static void keep(Survey s, int dx, int dz) {
        if (Math.abs(dx) > s.reach || Math.abs(dz) > s.reach) return;
        s.keptOff[(dz + s.reach) * s.side + dx + s.reach] = true;
        s.claimed[(dz + s.reach) * s.side + dx + s.reach] = true;
    }

    private static boolean keptOff(Survey s, int dx, int dz) {
        if (Math.abs(dx) > s.reach || Math.abs(dz) > s.reach) return true;
        int i = (dz + s.reach) * s.side + dx + s.reach;
        if (s.keptOff[i]) return true;
        // A building lot's margin keeps the crew off open ground by it, but not off the street or the square before it
        // (the building's own cells are kept by the town's gate, TidyFixes.mayChange, whatever the walk says).
        return s.margin != null && s.margin[i] && !s.plan.isStreet(dx, dz) && !TownPlan.isSquare(dx, dz);
    }

    // ------------------------------------------------------------------ one column

    /** The ground's top at a column: the highest block that stops a body, leaves left out. */
    static int top(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
    }

    /** [far455] How near the town as it stands, or a building of its out past that, an eyesore is somebody's to look at. */
    private static final int NEAR_TOWN = 32, NEAR_HOUSE = 40;

    /**
     * [far455] Is there anybody to see it? The line the town may grow to is a hundred blocks and more past its last house in its second week,
     * and its hands walked half the day to holes and old torches out there; one was sent to a ruined gateway's lava, a hundred and ninety
     * blocks off, and burned on the hot stone round it. It waits till there is a house by it.
     */
    private static boolean nearAnybody(Villages.Village v, Survey s, int x, int z) {
        BlockPos c = v.centre();
        if (Math.max(Math.abs(x - c.getX()), Math.abs(z - c.getZ())) <= s.built + NEAR_TOWN) return true;
        for (Ledger.Building b : Ledger.buildings(v.id())) {
            if (!b.structure().equals("colony") && Math.abs(b.anchor().getX() - x) <= NEAR_HOUSE && Math.abs(b.anchor().getZ() - z) <= NEAR_HOUSE) return true;
        }
        return false;
    }

    private static void column(ServerLevel level, Villages.Village v, Survey s, int dx, int dz, Walk w) {
        BlockPos c = v.centre();
        int x = c.getX() + dx, z = c.getZ() + dz;
        if (!Arrived.here(level, x >> 4, z >> 4)) return;       // [0.380.0] (asked for and not made yet: next time round)
        boolean kept = keptOff(s, dx, dz);
        int y = top(level, x, z);
        // [crown449] What hangs is the town's by the ground under it, not by its own height: on any slope it was "up a mountain", and nobody's.
        boolean crown = danglingCrown(level, new BlockPos(x, y, z), level.getBlockState(new BlockPos(x, y, z)));
        if (!level16(v, s, x, crown ? groundUnder(level, x, y, z) : y, z)) return;                      // up a mountain or down a ravine: not the town's ground
        BlockPos at = new BlockPos(x, y, z);
        if (LandPlots.at(v.id(), x, z) != null) return;           // [tidy6] a player's land title: nothing on it is the town's to tidy
        if (Math.max(Math.abs(dx), Math.abs(dz)) <= s.built) Overhangs.look(level, v, x, y, z);   // [hang427] made ground with nothing under it
        BlockState st = level.getBlockState(at);
        BlockState above = level.getBlockState(at.above());
        boolean street = s.plan.isStreet(dx, dz) || TownPlan.isSquare(dx, dz);
        if (Math.max(Math.abs(dx), Math.abs(dz)) > s.built) {
            // Past the town as it stands: its eyesores only, never its looks (a field of turf, its streets not yet laid).
            if (crown && !TownMine.inMine(v.id(), at) && nearAnybody(v, s, x, z)) { w.addFar(new Spot(Kind.HALF_TREE, at, "a crown hanging in the air")); return; }   // [crown449]
            if (kept || Villages.onFarmland(v.id(), dx, dz, 0, 0) || TownMine.inMine(v.id(), at)) return;
            Spot far = classify(level, s.storehouse, at, st, above, false);   // a street not laid yet is nobody's road
            if (far != null && far.kind() != Kind.SCAR && nearAnybody(v, s, x, z)) w.addFar(far);
            return;
        }
        // The looks: flowers anywhere; the open ground green or bare; the streets lit or dark.
        if (above.is(BlockTags.SMALL_FLOWERS) || above.is(BlockTags.FLOWER_POTS) || above.is(Blocks.FLOWERING_AZALEA)) w.flowers++;
        if (!kept && !street) {
            if (st.is(Blocks.GRASS_BLOCK) || st.is(Blocks.MOSS_BLOCK) || st.is(BlockTags.LEAVES)) w.green++;
            else if (bare(st)) w.bare++;
        }
        if (street && !kept && !Villages.onFarmland(v.id(), dx, dz, 0, 0)) {
            w.streets++;
            if (level.getBrightness(LightLayer.BLOCK, at.above()) >= 8 || Lamplighter.dousedNear(v.id(), at)) w.lit++;   // [roles-a] doused for the day
            else if (w.dark.size() < 64 && (dx * 7 + dz * 3) % 5 == 0) w.dark.add(at.above().immutable());
            // [raise466] Over the street, not over a street tree's own trunk: the top of that is no road. (Its crown was taken for leaves at head height,
            // eight and nine blocks up: three hands in a day stood under one tree for a quarter of a day each.)
            boolean trunk = st.is(BlockTags.LOGS) || st.getBlock() instanceof LeavesBlock;
            for (int up = 1; !trunk && up <= 3 && w.overhang.size() < 64; up++) {
                if (level.getBlockState(at.above(up)).getBlock() instanceof LeavesBlock && !PlayerBlocks.placed(level, at.above(up))) {
                    w.overhang.add(at.above(up).immutable());
                }
            }
        } else if (!kept && w.verges.size() < 128 && st.is(Blocks.GRASS_BLOCK) && above.isAir()
                && (s.plan.isStreet(dx + 1, dz) || s.plan.isStreet(dx - 1, dz) || s.plan.isStreet(dx, dz + 1) || s.plan.isStreet(dx, dz - 1))
                && !Villages.onFarmland(v.id(), dx, dz, 0, 0)) {
            w.verges.add(at.above().immutable());
        }
        // The camp's beds once everybody has a bed in a house (looked for at their heads).
        if (s.housed && Math.max(Math.abs(dx), Math.abs(dz)) <= com.jrpetty.mcassistant.VillageSpawner.CAMP_REACH) {
            for (int dy = -1; dy <= 1; dy++) {
                BlockPos p = at.above(dy);
                BlockState b = level.getBlockState(p);
                if (b.getBlock() instanceof net.minecraft.world.level.block.BedBlock
                        && b.getValue(net.minecraft.world.level.block.BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.HEAD
                        && !PlayerBlocks.placed(level, p)) {
                    w.add(new Spot(Kind.CAMP_BED, p.immutable(), "the founders' camp, everybody housed"));
                }
            }
        }
        // [hang427] A crown left up in the air on a log or two, its trunk felled from under it: over a field or a garden as over the street
        // (one hung for good over Willowplain's allotments: the log in it kept its leaves alive, and nobody looks for litter on a farm).
        if (crown) { w.add(new Spot(Kind.HALF_TREE, at, "a crown hanging in the air")); return; }
        if (Villages.onFarmland(v.id(), dx, dz, 0, 0) || TownMine.inMine(v.id(), at)) return;
        Spot spot = kept ? byALot(level, v, s, dx, dz, at, st, above) : classify(level, s.storehouse, at, st, above, street);
        if (spot != null) w.add(spot);
    }

    /** [bench92] Is anybody (but this one) near the table with something to make? */
    public static boolean benchInUse(ServerLevel level, BlockPos table, @Nullable AssistantEntity but) {
        for (AssistantEntity a : level.getEntitiesOfClass(AssistantEntity.class, new net.minecraft.world.phys.AABB(table).inflate(8.0D, 3.0D, 8.0D))) {
            if (a == but) continue;
            Job j = a.peekJob();
            if (j != null && j.type() == Job.Type.CRAFT) return true;
        }
        return false;
    }

    /** Is this column's top an eyesore, and which? (The ground kept off is not asked.) */
    /** [hang427] The top of a column a log of a tree with its own leaves about it, and not one of that tree's logs resting on anything or
     *  against anything but leaves: its trunk felled, or the bank it grew on dug away, from under it. [hang432] The whole tree looked at:
     *  an acacia's trunk goes up at a slant, and one hung over a rock face for weeks because its second log stood beside its first. */
    static boolean danglingCrown(ServerLevel level, BlockPos at, BlockState st) {
        if (!st.is(BlockTags.LOGS) || PlayerBlocks.placed(level, at)) return false;
        // A quick look first: most trees stand on their own trunk, and are not looked at whole.
        BlockPos under = at.below();
        while (under.getY() > at.getY() - 12 && level.getBlockState(under).is(BlockTags.LOGS)) under = under.below();
        for (int k = 0; k < 2; k++) {
            BlockState b = level.getBlockState(under.below(k));
            if (!b.isAir() && !b.is(BlockTags.LOGS) && !(b.getBlock() instanceof LeavesBlock)) return false;
        }
        if (hangingTree(level, at).isEmpty()) return false;
        int leaves = 0;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) {
            BlockState by = level.getBlockState(p);
            if (by.getBlock() instanceof LeavesBlock && !by.getValue(LeavesBlock.PERSISTENT)) leaves++;
        }
        return leaves >= 4;
    }

    /** [crown449] The top of the ground under what hangs at this height (as far down as any tree is tall). */
    private static int groundUnder(ServerLevel level, int x, int y, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, y, z);
        for (int k = 0; k < 40; k++) {
            BlockState b = level.getBlockState(p);
            if (!b.isAir() && !b.is(BlockTags.LOGS) && !(b.getBlock() instanceof LeavesBlock) && !b.canBeReplaced()) return p.getY();
            p.move(Direction.DOWN);
        }
        return y;
    }

    /** The biggest tree looked at whole. */
    private static final int HANGING_MOST = 40;

    /** The logs of the tree this one is part of, if nothing holds that tree up; empty if it stands, if it is part of something built (or a
     *  player's), or if there is more of it than one tree. */
    static java.util.Set<BlockPos> hangingTree(ServerLevel level, BlockPos at) {
        java.util.Set<BlockPos> logs = new java.util.LinkedHashSet<>();
        java.util.ArrayDeque<BlockPos> open = new java.util.ArrayDeque<>();
        logs.add(at.immutable());
        open.add(at.immutable());
        while (!open.isEmpty()) {
            BlockPos p = open.poll();
            if (PlayerBlocks.placed(level, p)) return java.util.Set.of();
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 1, 1))) {
                if (q.equals(p)) continue;
                BlockState by = level.getBlockState(q);
                if (by.is(BlockTags.LOGS)) {
                    BlockPos k = q.immutable();
                    if (logs.add(k)) open.add(k);
                    if (logs.size() > HANGING_MOST) return java.util.Set.of();
                } else if (!by.isAir() && !by.canBeReplaced() && !(by.getBlock() instanceof LeavesBlock)) {
                    return java.util.Set.of();                                 // it stands on this, or leans on it
                }
            }
        }
        // Two blocks of nothing more under the lowest of it: a crown a player or a storm left a block short of the ground is not asked about.
        BlockPos low = at;
        for (BlockPos p : logs) if (p.getY() < low.getY()) low = p;
        for (int k = 1; k <= 2; k++) {
            BlockState under = level.getBlockState(low.below(k));
            if (!under.isAir() && !(under.getBlock() instanceof LeavesBlock)) return java.util.Set.of();
        }
        return logs;
    }

    /**
     * [garden446] Is this the water of somebody's garden or field, tilled ground or cane within its reach and a terrace's step or two up or down? The
     * crews filled in the water holes of Willowplain's gardens and hill fields as puddles, twenty-seven in a day, the beds dried out, and the farmers
     * dug them again in the morning.
     */
    private static boolean watersGround(ServerLevel level, BlockPos at) {
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-4, -3, -4), at.offset(4, 3, 4))) {
            if (!Arrived.here(level, p.getX() >> 4, p.getZ() >> 4)) continue;
            BlockState st = level.getBlockState(p);
            if (st.is(Blocks.FARMLAND) || st.is(Blocks.SUGAR_CANE) || st.getBlock() instanceof net.minecraft.world.level.block.CropBlock) return true;
        }
        return false;
    }

    /** Tests: would a crew take the water here for a puddle and fill it in? */
    public static boolean puddleForTests(ServerLevel level, BlockPos at) {
        Spot s = classify(level, false, at, level.getBlockState(at), level.getBlockState(at.above()), false);
        return s != null && s.kind() == Kind.SPILL;
    }

    /**
     * [road461] The top log of a whole tree standing in the roadway, the street laid up to it on two sides or more. The pavers pass over a cell with
     * anything on it and the tidiers looked for half-felled ones only, so a wild tree where an avenue was carried out to its gate stood in the middle
     * of it for good: six of them along Fernshaw's, a jungle tree in front of the south gate. Never one the town planted, nor anybody's by title.
     */
    private static boolean inTheRoad(ServerLevel level, BlockPos at, BlockState st) {
        if (!st.is(BlockTags.LOGS) || !GroundCrew.tree(level, at, st)) return false;
        BlockPos foot = TownTrees.foot(level, at);
        if (at.getY() - foot.getY() < 2) return false;
        BlockState under = level.getBlockState(foot.below());
        if (!bare(under) && !under.is(Blocks.GRASS_BLOCK) && !under.is(Blocks.PODZOL) || !GroundCrew.tree(level, foot, level.getBlockState(foot))) return false;
        int laid = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (int dy = -2; dy <= 0; dy++) {
                if (CityStreets.grade(level.getBlockState(foot.relative(d).above(dy))) < 1) continue;
                laid++;
                break;
            }
        }
        if (laid < 2 || !(Villages.nearest(level, foot, Villages.VILLAGE_RANGE + TownPlan.PERIOD) instanceof Villages.Village v)) return false;
        if (!Layouts.street(v, foot.getX() - v.centre().getX(), foot.getZ() - v.centre().getZ()) || TownTrees.booked(v.id(), foot)
                || LandPlots.at(v.id(), foot.getX(), foot.getZ()) != null) return false;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, 3, 2))) {
            BlockState l = level.getBlockState(p);
            if (l.getBlock() instanceof LeavesBlock && !l.getValue(LeavesBlock.PERSISTENT)) return true;      // a live one, its crown on it
        }
        return false;
    }

    @Nullable
    private static Spot classify(ServerLevel level, boolean storehouse, BlockPos at, BlockState st, BlockState above, boolean street) {
        if (!Arrived.round(level, at, 1)) return null;                           // [open462] what is beside it not come yet: the next round
        int x = at.getX(), y = at.getY(), z = at.getZ();
        // Leaves hanging with no trunk: the top counting leaves is above the top that does not.
        int withLeaves = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
        if (withLeaves > y) {
            BlockPos lp = new BlockPos(x, withLeaves, z);
            BlockState l = level.getBlockState(lp);
            if (l.getBlock() instanceof LeavesBlock && !l.getValue(LeavesBlock.PERSISTENT) && l.getValue(LeavesBlock.DISTANCE) >= 7) {
                return new Spot(Kind.LEAVES, lp, "no trunk within reach");
            }
        }
        if (PlayerBlocks.placed(level, at)) return null;
        if (!st.getFluidState().isEmpty()) {
            if (st.getFluidState().is(FluidTags.LAVA)) return new Spot(Kind.SPILL, at, "lava");
            if (st.getFluidState().isSource() && st.is(Blocks.WATER) && !level.getFluidState(at.below()).is(FluidTags.WATER)) {
                int wet = 0;
                for (Direction d : Direction.Plane.HORIZONTAL) if (level.getFluidState(at.relative(d)).is(FluidTags.WATER)) wet++;
                if (wet <= 1 && !watersGround(level, at)) return new Spot(Kind.SPILL, at, "a puddle");
            }
            return null;
        }
        if (st.is(Blocks.SCAFFOLDING)) return new Spot(Kind.SCAFFOLD, at, "scaffolding");
        if (st.is(Blocks.CHEST) || st.is(Blocks.BARREL)) {
            if (storehouse && Retiring.retirable(level, at, level.getBlockEntity(at))) return new Spot(Kind.CHEST, at, "left out in the open");
            return null;
        }
        int[] n4 = new int[4];
        int i = 0, max4 = Integer.MIN_VALUE, min4 = Integer.MAX_VALUE;
        if (!Arrived.round(level, at, 1)) return null;                   // [wait461]
        for (Direction d : Direction.Plane.HORIZONTAL) {
            n4[i] = top(level, x + d.getStepX(), z + d.getStepZ());
            max4 = Math.max(max4, n4[i]);
            min4 = Math.min(min4, n4[i]);
            i++;
        }
        if (inTheRoad(level, at, st)) return new Spot(Kind.TREE, at, "the street laid round it");      // [road461]
        // A trunk or a stump on its own with no crown.
        if (st.is(BlockTags.LOGS) && st.hasProperty(RotatedPillarBlock.AXIS) && st.getValue(RotatedPillarBlock.AXIS) == Direction.Axis.Y
                && !st.is(BlockTags.CRIMSON_STEMS) && !st.is(BlockTags.WARPED_STEMS)) {
            int base = y;
            while (base > y - 12 && level.getBlockState(new BlockPos(x, base - 1, z)).is(BlockTags.LOGS)) base--;
            BlockState ground = level.getBlockState(new BlockPos(x, base - 1, z));
            // [tidy6] A trunk hanging in the air, its foot cut out from under it (a woodcutter took the bottom log first):
            // crown or none, it comes down.
            if (ground.isAir()) {
                boolean propped = false;
                for (int h = base; h <= y && !propped; h++) {
                    for (Direction d : Direction.Plane.HORIZONTAL) {
                        BlockState side = level.getBlockState(new BlockPos(x + d.getStepX(), h, z + d.getStepZ()));
                        if (!side.isAir() && !side.canBeReplaced() && !(side.getBlock() instanceof LeavesBlock) && !side.is(BlockTags.LOGS)) { propped = true; break; }
                    }
                }
                // [branch492] And not a branch of a tree that stands: an acacia's goes off to one side with nothing under it, and the crew took every
                // one in town off its trunk, and half the crown with it.
                if (!propped && !hangingTree(level, at).isEmpty()) return new Spot(Kind.HALF_TREE, at, "a trunk hanging in the air");
            }
            if (!bare(ground) && !ground.is(Blocks.GRASS_BLOCK) && !ground.is(Blocks.PODZOL)) return null;
            for (int h = base; h <= y; h++) {
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockState side = level.getBlockState(new BlockPos(x + d.getStepX(), h, z + d.getStepZ()));
                    if (!side.isAir() && !side.canBeReplaced() && !(side.getBlock() instanceof LeavesBlock)) return null;   // part of something built
                }
            }
            for (BlockPos p : BlockPos.betweenClosed(x - 2, y - 1, z - 2, x + 2, y + 3, z + 2)) {
                if (level.getBlockState(p).getBlock() instanceof LeavesBlock) return null;     // a tree with its crown
            }
            return new Spot(Kind.HALF_TREE, at, (y - base + 1) == 1 ? "a stump" : "a trunk " + (y - base + 1) + " high, no crown");
        }
        // [tidy6] A sapling stood in the street (a wild tree's stump replanted where the street runs): none of the town's own.
        if (above.is(BlockTags.SAPLINGS) && Villages.nearest(level, at, Villages.VILLAGE_RANGE + TownPlan.PERIOD) instanceof Villages.Village tv) {
            int sx = x - tv.centre().getX(), sz = z - tv.centre().getZ();
            if (Layouts.street(tv, sx, sz) && !TownTrees.ours(level, at.above())) return new Spot(Kind.SAPLING, at.above(), "in the street");
        }
        // A torch dropped on the ground (not on a post).
        if (above.is(Blocks.TORCH) && st.isFaceSturdy(level, at, Direction.UP) && !st.is(BlockTags.FENCES) && !st.is(BlockTags.WALLS)
                && !PlayerBlocks.placed(level, at.above())) {
            return new Spot(Kind.TORCH, at.above(), street ? "on the street" : "on the ground");
        }
        if (rough(st) || st.is(BlockTags.PLANKS)) {
            boolean floating = level.getBlockState(at.below()).canBeReplaced();
            if (y - max4 >= 2) {
                int h = y;
                while (h > max4 && (rough(level.getBlockState(new BlockPos(x, h, z))) || level.getBlockState(new BlockPos(x, h, z)).is(BlockTags.PLANKS))) h--;
                if (h <= max4) return new Spot(Kind.PILLAR, at, (y - max4) + " high, of " + name(st));
            }
            if (floating && y - max4 >= 1) return new Spot(Kind.STRAY, at, name(st) + ", hanging in the air");
            if (y - max4 == 1 && rough(st) && !st.is(Blocks.GRASS_BLOCK)) {
                int below = 0;
                for (int k = 0; k < 4; k++) if (n4[k] == y - 1) below++;
                if (below == 4) return new Spot(Kind.STRAY, at, name(st) + " on the ground");
            }
        }
        // [bench92] A crafting table somebody set down to make a thing at and walked away from: on bare ground, nothing beside it.
        if (storehouse && st.is(Blocks.CRAFTING_TABLE) && above.isAir() && max4 == y - 1 && min4 == y - 1) {
            BlockState under = level.getBlockState(at.below());
            if ((bare(under) || under.is(Blocks.GRASS_BLOCK) || under.is(Blocks.DIRT_PATH) || under.is(Blocks.PODZOL) || under.is(Blocks.SAND))
                    && !benchInUse(level, at, null)) return new Spot(Kind.STRAY, at, "a crafting table left behind");
        }
        // A hole: most of the ground round it two and more higher.
        int deep = 0;
        for (int ox = -1; ox <= 1; ox++) {
            for (int oz = -1; oz <= 1; oz++) {
                if (ox == 0 && oz == 0) continue;
                if (top(level, x + ox, z + oz) >= y + 2) deep++;
            }
        }
        boolean theirs = PlayerBlocks.dug(level, at.above()) && PlayerBlocks.dug(level, at.above(2));      // [moat470] a player's shaft, or a moat
        if (deep >= 5 && min4 >= y + 1 && !theirs) return new Spot(Kind.HOLE, at, (min4 - y) + " deep");
        if (street && min4 >= y + 1) return new Spot(Kind.ROAD, at, "a pothole");
        // [tidy6] A dent a block deep in the open ground (a block taken for a folk's tower, a turf cut and not put back):
        // the ground round it all a block and more higher, but for two of its corners at most.
        if (min4 >= y + 1) {
            int up = 0;
            for (int ox = -1; ox <= 1; ox++) for (int oz = -1; oz <= 1; oz++) if ((ox != 0 || oz != 0) && top(level, x + ox, z + oz) >= y + 1) up++;
            if (up >= 6 && !st.is(Blocks.FARMLAND) && !st.is(Blocks.DIRT_PATH)) return new Spot(Kind.HOLE, at, "a dent, 1 deep");
        }
        // [gap470] The strip left between two grounds built up on either side of it.
        if (!street && !theirs && (bare(st) || st.is(Blocks.GRASS_BLOCK) || st.is(Blocks.PODZOL) || st.is(Blocks.SAND)) && max4 >= y + 2
                && Villages.nearest(level, at, Villages.VILLAGE_RANGE + TownPlan.PERIOD) instanceof Villages.Village gv) {
            int to = gapTo(level, gv, at);
            if (to > y) return new Spot(Kind.GAP, at, (to - y) + " deep");
        }
        // [tidy6] A way worn into the mud beside a street or a path: feet cut across the corner and churned it.
        if (!street && (st.is(Blocks.MUD) || st.is(Blocks.COARSE_DIRT)) && above.isAir()) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = new BlockPos(x + d.getStepX(), top(level, x + d.getStepX(), z + d.getStepZ()), z + d.getStepZ());
                BlockState ns = level.getBlockState(n);
                if (Math.abs(n.getY() - y) <= 1 && (ns.is(Blocks.DIRT_PATH) || ns.is(Blocks.GRAVEL) || ns.is(Blocks.COBBLESTONE) || ns.is(Blocks.STONE_BRICKS))) {
                    return new Spot(Kind.WORN, at, name(st) + " beside the way");
                }
            }
        }
        // A scar: bare earth or rock in the turf.
        if (!street && bare(st) && (above.isAir() || above.canBeReplaced() && above.getFluidState().isEmpty())) {
            int grass = 0;
            for (int ox = -1; ox <= 1; ox++) {
                for (int oz = -1; oz <= 1; oz++) {
                    if ((ox != 0 || oz != 0) && level.getBlockState(new BlockPos(x + ox, top(level, x + ox, z + oz), z + oz)).is(Blocks.GRASS_BLOCK)) grass++;
                }
            }
            if (grass >= 3) return new Spot(Kind.SCAR, at, name(st) + " in the turf");
        }
        return null;
    }

    /** [gap470] The widest strip between two raised grounds that is a gap to be filled, and not a piece of low ground; and the deepest. */
    static final int GAP_WIDE = 3, GAP_DEEP = 8;

    /**
     * [gap470] The ground at the bottom of a strip one to three wide, with ground two and more higher on both sides of it: how high it is to be filled (the
     * lower of the two sides, and never over a building's own doorstep). Integer.MIN_VALUE if it is none.
     *
     * <p>A lot is built up level, and a street carried over low ground on a bank, each by itself; what lay between a house and its street was nobody's. In
     * Ashacre, built along a shore, the main street ran between two trenches of bare rock three and four deep and thirty long, and by the smeltery was a pit
     * five deep that nobody who stepped in it could climb out of. A hole was only ever looked for a block wide.
     *
     * <p>Not a flight of steps, nor a street or a way, nor the cutting a door is come at by.
     */
    static int gapTo(ServerLevel level, Villages.Village v, BlockPos at) {
        int y = at.getY(), want = Integer.MIN_VALUE, same = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int a = top(level, at.getX() + d.getStepX(), at.getZ() + d.getStepZ()), b = top(level, at.getX() - d.getStepX(), at.getZ() - d.getStepZ());
            if (a == y + 1 && b == y - 1) return Integer.MIN_VALUE;            // steps down through it
            if (a == y) same++;
        }
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-3, 0, -3), at.offset(3, 2, 3))) {           // somebody's steps, and the foot of them
            BlockState st = level.getBlockState(p);
            if (st.is(BlockTags.STAIRS) && level.getBlockState(p.above()).isAir() && level.canSeeSky(p.above())) return Integer.MIN_VALUE;
        }
        for (Direction d : new Direction[]{ Direction.EAST, Direction.SOUTH }) {
            int[] one = bank(level, v, at, d), two = bank(level, v, at, d.getOpposite());
            if (one == null || two == null || one[0] + two[0] - 1 > GAP_WIDE) continue;
            int h = Math.min(one[1], two[1]);
            want = want == Integer.MIN_VALUE ? h : Math.min(want, h);
        }
        if (want < y + 2 || same == 0 && want > y + 4) return Integer.MIN_VALUE;
        int dx = at.getX() - v.centre().getX(), dz = at.getZ() - v.centre().getZ();
        if (Layouts.way(v.id(), dx, dz)) return Integer.MIN_VALUE;
        for (Ledger.Building b : Ledger.buildings(v.id())) {
            if (b.anchor().distSqr(at) > 20 * 20) continue;
            for (DoorWays.Door door : DoorWays.doorsOf(level, b)) {
                if (Math.abs(door.pos().getY() - (y + 1)) > 1) continue;
                if (Math.max(Math.abs(door.pos().getX() - at.getX()), Math.abs(door.pos().getZ() - at.getZ())) <= 3) return Integer.MIN_VALUE;
                List<BlockPos> way = DoorWays.pathTo(v, door);
                if (way != null) for (BlockPos p : way) if (Math.max(Math.abs(p.getX() - at.getX()), Math.abs(p.getZ() - at.getZ())) <= 1) return Integer.MIN_VALUE;
            }
        }
        return want;
    }

    /** The bank on this side of a low place: {how far off, its top}. Null if there is none two high within the widest gap. */
    @Nullable
    private static int[] bank(ServerLevel level, Villages.Village v, BlockPos at, Direction d) {
        for (int k = 1; k <= GAP_WIDE; k++) {
            BlockPos foot = at.relative(d, k);
            if (!Arrived.at(level, foot) || !level.getFluidState(foot.above()).isEmpty()) return null;
            // The footing of one of the town's buildings, up to its floor; anywhere else the ground itself, and nothing anybody built: not the two walls of
            // an alley between houses going up.
            int floor = Integer.MAX_VALUE;
            for (Ledger.Building b : Ledger.buildings(v.id())) {
                int[] half = TownLife.fittings(b).half();
                int r = Math.max(half[0], half[1]) + 1;
                if (Math.abs(foot.getX() - b.anchor().getX()) <= r && Math.abs(foot.getZ() - b.anchor().getZ()) <= r) floor = Math.min(floor, b.anchor().getY() - 1);
            }
            int up = 0;
            while (up < GAP_DEEP && foot.getY() + up + 1 <= floor && earthen(level, foot.above(up + 1), floor != Integer.MAX_VALUE)) up++;
            if (up == 0) {
                if (level.getBlockState(foot.above()).isSolidRender(level, foot.above())) return null;
                continue;
            }
            for (int h = 1; h <= up; h++) if (PlayerBlocks.placed(level, foot.above(h))) return null;      // a wall of somebody's own
            int to = at.getY() + up;
            return to >= at.getY() + 2 ? new int[]{ k, to } : null;
        }
        return null;
    }

    /** Ground, or (in a building's footing) what that is made of: not a fence, a plant, a wall or a thing stood there. */
    private static boolean earthen(ServerLevel level, BlockPos p, boolean footing) {
        BlockState st = level.getBlockState(p);
        if (st.is(BlockTags.DIRT) || st.is(Blocks.DIRT_PATH) || st.is(Blocks.FARMLAND) || st.is(BlockTags.BASE_STONE_OVERWORLD) || st.is(BlockTags.SAND)
            || st.is(Blocks.GRAVEL) || st.is(Blocks.CLAY) || st.is(Blocks.SANDSTONE) || st.is(BlockTags.TERRACOTTA)) return true;
        return footing && st.isSolidRender(level, p) && !(st.getBlock() instanceof LeavesBlock);
    }

    /** Earth and rock as a cut or a folk's tower leaves it: what a pillar or a stray block is made of. */
    private static final java.util.Set<net.minecraft.world.level.block.Block> ROUGH = java.util.Set.of(
        Blocks.DIRT, Blocks.COARSE_DIRT, Blocks.ROOTED_DIRT, Blocks.GRASS_BLOCK, Blocks.GRAVEL, Blocks.SAND, Blocks.RED_SAND,
        Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE, Blocks.COBBLED_DEEPSLATE, Blocks.NETHERRACK,
        Blocks.STONE, Blocks.DEEPSLATE, Blocks.ANDESITE, Blocks.DIORITE, Blocks.GRANITE, Blocks.TUFF);
    /** Ground with no turf on it: bare earth, or rock cut open. */
    private static final java.util.Set<net.minecraft.world.level.block.Block> BARE = java.util.Set.of(
        Blocks.DIRT, Blocks.COARSE_DIRT, Blocks.ROOTED_DIRT,
        Blocks.STONE, Blocks.ANDESITE, Blocks.DIORITE, Blocks.GRANITE, Blocks.DEEPSLATE, Blocks.TUFF);

    /** Earth and rock as a cut or a folk's tower leaves it: what a pillar or a stray block is made of. */
    public static boolean rough(BlockState st) {
        return ROUGH.contains(st.getBlock());
    }

    /** Ground with no turf on it: bare earth, or rock cut open. */
    public static boolean bare(BlockState st) {
        return BARE.contains(st.getBlock());
    }

    /** A block's plain name for the notes ("cobblestone", "coarse dirt"). */
    private static String name(BlockState st) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath().replace('_', ' ');
    }

    /**
     * Is this spot still the eyesore it was found to be (the crew checks before it puts it right: somebody may have
     * seen to it, or built there since)? Asked of the column afresh.
     */
    public static boolean still(ServerLevel level, Villages.Village v, Spot spot) {
        BlockPos p = spot.pos();
        if (!Arrived.at(level, p)) return false;
        if (spot.kind() == Kind.CAMP_BED) {
            BlockState b = level.getBlockState(p);
            return b.getBlock() instanceof net.minecraft.world.level.block.BedBlock;
        }
        Survey s = SURVEYS.get(v.id());
        if (s == null || s.keptOff == null) return false;
        BlockPos c = v.centre();
        int dx = p.getX() - c.getX(), dz = p.getZ() - c.getZ();
        if (spot.kind() == Kind.HALF_TREE && danglingCrown(level, p, level.getBlockState(p))) return true;   // [hang427]
        int y = top(level, p.getX(), p.getZ());
        BlockPos at = new BlockPos(p.getX(), y, p.getZ());
        if (keptOff(s, dx, dz)) {
            Spot strip = spot.kind() == Kind.GAP || spot.kind() == Kind.HOLE ? byALot(level, v, s, dx, dz, at, level.getBlockState(at), level.getBlockState(at.above())) : null;
            return strip != null && strip.kind() == spot.kind();
        }
        Spot now = classify(level, s.storehouse, at, level.getBlockState(at), level.getBlockState(at.above()),
            Math.max(Math.abs(dx), Math.abs(dz)) <= s.built && (s.plan.isStreet(dx, dz) || TownPlan.isSquare(dx, dz)));
        return now != null && now.kind() == spot.kind();
    }

    /** What most likely left this eyesore, as far as the ground round it tells (for the long tests' reports). */
    public static String cause(ServerLevel level, Spot s) {
        BlockPos p = s.pos();
        boolean tree = false;
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-3, -4, -3), p.offset(3, 6, 3))) {
            if (level.getBlockState(q).is(BlockTags.LOGS)) { tree = true; break; }
        }
        return switch (s.kind()) {
            case PILLAR -> tree ? "a woodcutter towered up to a tree's top (GatherGoal) and left its tower"
                : "a folk towered up (GatherGoal, EscapeGoal) or walled itself in for the night (NightShelterGoal) and left it";
            case STRAY -> s.note().contains("air") ? "a night shelter's roof, a tower's top or a bridge's end left hanging"
                : "a block set down and left (a folk's tower's foot, a builder's spare)";
            case HOLE -> "dug and left open (a miner's pit, a cut of the ground, a block taken for a tower)";
            case GAP -> "a lot and a street (or two lots) built up on either side, and nobody's job to fill what was left between";
            case ROAD -> "a block of the street taken up and not put back";
            case WORN -> "feet cutting across beside a street or a path, the ground churned";
            case TREE -> "a wild tree that stood there before the street did, and the pavers went round it";
            case SAPLING -> "a woodcutter replanted a wild tree's stump where a street was to run (GatherGoal, Woods)";
            case SCAR -> "ground cut (the founding's terraforming, a builder's levelling) and never grassed over";
            case HALF_TREE -> "a woodcutter (or a builder clearing its lot) left the trunk standing";
            case LEAVES -> "a tree felled from under its crown";
            case TORCH -> "dropped by a folk working in the dark (torchIfDark) or lighting an area";
            case SPILL -> s.note().equals("lava") ? "lava: a bucket spilt, or the ground opened to a lava pool" : "a bucket spilt, or a spring left by a filled pond";
            case SCAFFOLD -> "scaffolding left from a build";
            case CAMP_BED -> "the founders' camp, never taken up once the houses were built";
            case CHEST -> "a chest of the old stores, left out once the storehouse stood";
        };
    }

    /** Is this column (an offset from the heart) the town's open ground, not kept off for a building, a field...? */
    public static boolean open(UUID village, int dx, int dz) {
        Survey s = SURVEYS.get(village);
        return s != null && s.keptOff != null && !keptOff(s, dx, dz);
    }

    /** Re-asks the ground kept off now (a building since put up, a worker's ground staked). */
    public static void refresh(ServerLevel level, Villages.Village v) {
        Survey s = SURVEYS.get(v.id());
        if (s != null) begin(level, v, s);
    }
}
