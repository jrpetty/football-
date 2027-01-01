package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.item.SportsItems;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [sports6] The town's bigger sporting grounds, as it grows into them: the five-a-side cage first (Pitch, on a long lot, a
 * town in stone of twenty), then a basketball court (a long lot, thirty folk and forty coins in the treasury), a full-size
 * football pitch on land claimed beyond the streets (an iron town of sixty with its cage, a hundred and fifty coins put by),
 * and a golf course on the land round the town (seventy folk, iron, four of them wealthy and two hundred and fifty coins;
 * three holes, six at a hundred folk, nine at a hundred and thirty). Each one's look is a plan (a {@link Plan}: every
 * cell of it, what is to be there); each is laid out of the stores by a hand of the town (TownJobs), a few blocks a visit:
 * the ground cut level and filled with the stores' earth, turfed, the lines set into the turf in white wool (birch planks
 * with no wool to spare), and the fittings put up, each the stores' own (the goals' fences, the nets the tailor knots, the
 * hoops and the holes the smith makes, the flags, the benches). A town short of something waits for it (InputWants).
 *
 * <p>The ground is claimed when the town decides on it (booked in its ledger), level ground first, nothing built on it.
 */
public final class SportVenues {

    private SportVenues() {}

    /**
     * [sportfix] The tag a venue kit's ball carries (put down on the ground "for the trying"): when the town plays there it
     * takes that ball up for its game rather than bringing a second one out of the stores, so one ball is in play and none
     * sits by it all match.
     */
    public static final String KIT_BALL = "mca_kit_ball";

    /** [sportfix] A kit's ball lying loose in this box (not held), to be taken up for the game; null if none. */
    @Nullable
    static <T extends SportBall> T kitBall(ServerLevel level, Class<T> kind, net.minecraft.world.phys.AABB box) {
        for (T b : level.getEntitiesOfClass(kind, box, e -> e.isAlive() && !e.held() && e.getTags().contains(KIT_BALL))) return b;
        return null;
    }

    /**
     * [sportfix] Is this spot on one of the towns' sports grounds: a ground's claim (the full pitch, the court, a hole of the
     * course, a block round each), or the cage's own field? A folk's torch stuck in the turf after dark, a worn track, belong
     * nowhere on a pitch: the ground is its keepers' to lay and to keep (SportVenues.lay, Pitch.tendOne).
     */
    public static boolean onGround(net.minecraft.world.level.Level level, BlockPos p) {
        for (Villages.Village v : Villages.every()) {
            if (!v.dim().equals(level.dimension())) continue;
            for (SiteClaims.Claim c : SiteClaims.own(v.id())) {
                if (CLAIMS.contains(c.kind()) && p.getX() >= c.x0() && p.getX() <= c.x1() && p.getZ() >= c.z0() && p.getZ() <= c.z1()) return true;
            }
            Ledger.Building cage = Pitch.of(v.id());
            if (cage != null && Math.abs(p.getY() - cage.anchor().getY()) <= 4) {
                double[] uw = Pitch.local(cage, net.minecraft.world.phys.Vec3.atCenterOf(p));
                if (Math.abs(uw[0]) <= Pitch.HALF_WIDE + 2 && Math.abs(uw[1]) <= Pitch.HALF_LONG + 3) return true;
            }
        }
        return false;
    }

    /** [sportfix] A line cell painted in white (a pitch's or a court's markings), not a thing set into the floor (a hole's cup). */
    static boolean painted(Cell c) {
        return c.want().is(Blocks.WHITE_WOOL);
    }

    /** [sportfix] Litter on a ground that is nobody's fitting: a torch stuck in the turf, a lantern set on it, scaffolding left. */
    static boolean litter(BlockState s) {
        return s.is(Blocks.TORCH) || s.is(Blocks.WALL_TORCH) || s.is(Blocks.SOUL_TORCH) || s.is(Blocks.SOUL_WALL_TORCH) || s.is(Blocks.SCAFFOLDING)
            || s.is(Blocks.COBWEB) || s.is(Blocks.LANTERN) && !s.getValue(net.minecraft.world.level.block.LanternBlock.HANGING);
    }

    /** [sportfix] The quarter the games' grounds are filed under in the town's books (the Buildings page), whatever is round them. */
    public static final String QUARTER_LABEL = "Sport", QUARTER_WORDS = "the sports grounds";

    /** [sportfix] Is this kind of building one of the games' grounds (the cage, the full pitch, the court, a hole, the range)? */
    public static boolean isGround(String structure) {
        return structure.equals(Pitch.STRUCTURE) || structure.equals(FullPitch.STRUCTURE) || structure.equals(COURT) || structure.equals(Golf.HOLE)
            || structure.equals("range");
    }

    /**
     * [sportfix] Is this ground of the town's still being laid out (claimed, and its goals, hoops or cup not in yet)? The books
     * show it as going up: a hole the town has claimed for its course is listed from the day it is claimed, and read as a
     * hole too many while nothing of it was down.
     */
    public static boolean layingOut(ServerLevel level, UUID village, Ledger.Building b) {
        if (!Arrived.at(level, b.anchor())) return false;
        String s = b.structure();
        if (s.equals(FullPitch.STRUCTURE)) return !FullPitch.ready(level, b);
        if (s.equals(COURT)) return !Basketball.ready(level, b);
        if (s.equals(Golf.HOLE)) {
            Golf.Course c = Golf.course(village);
            if (c != null) for (Golf.Hole h : c.holes) if (h.tee.equals(b.anchor())) return Arrived.at(level, h.cup) && !Golf.ready(level, h);
        }
        return false;
    }

    /**
     * [sportfix] Does the ground there serve for what the plan wants: the block itself, or, where it wants moss (a green, a
     * fairway's mown band), mown grass, for a town with no moss to lay (the moss goes down when the stores have some: mossAt).
     */
    static boolean serves(BlockState want, BlockState now) {
        return now.is(want.getBlock()) || want.is(Blocks.MOSS_BLOCK) && now.is(Blocks.GRASS_BLOCK);
    }

    /**
     * [sportfix] As serves, with what stands on it: under a bench (a stair's full foot over it) grass cannot live and goes to
     * bare earth, as anywhere; earth there serves. The full pitch read "98% laid" for ever, its keepers turfing the ground
     * under its benches again and again as it died back.
     */
    static boolean serves(ServerLevel level, BlockPos at, BlockState want, BlockState now) {
        if (serves(want, now)) return true;
        if (!(want.is(Blocks.GRASS_BLOCK) || want.is(Blocks.MOSS_BLOCK)) || !now.is(BlockTags.DIRT)) return false;
        BlockState over = level.getBlockState(at.above());
        return !over.isAir() && over.isFaceSturdy(level, at.above(), net.minecraft.core.Direction.DOWN);
    }

    /** [sportfix] Grass standing in for moss where the stores have moss now to lay in its place. */
    static boolean mossAt(ServerLevel level, Villages.Village v, BlockState want, BlockState now) {
        return want.is(Blocks.MOSS_BLOCK) && now.is(Blocks.GRASS_BLOCK) && Market.stock(level, v.id(), st -> st.is(Items.MOSS_BLOCK)) > 0;
    }

    /** [sportfix] A ground's box on the level of its floor: so far across (u) and along (w) each way, from its anchor. */
    static net.minecraft.world.phys.AABB box(Ledger.Building b, double halfU, double halfW) {
        net.minecraft.world.phys.Vec3 a = Pitch.point(b, -halfU, -halfW), c = Pitch.point(b, halfU, halfW);
        return new net.minecraft.world.phys.AABB(Math.min(a.x, c.x), b.anchor().getY() - 2, Math.min(a.z, c.z), Math.max(a.x, c.x), b.anchor().getY() + 4,
            Math.max(a.z, c.z));
    }

    /** The court and the golf course; the full pitch is FullPitch's. */
    public static final String COURT = "ballcourt", COURSE = "golfcourse";
    public static final int COURT_FOLK = 30, COURT_COINS = 40, FULL_FOLK = 60, FULL_COINS = 150, GOLF_FOLK = 70, GOLF_COINS = 250, GOLF_WEALTHY = 4;
    /** The works' key (TownJobs). */
    static final String WORKS = "sportsground";

    private static final Map<String, Long> TENDED = new java.util.concurrent.ConcurrentHashMap<>();

    public static void resetForTests() {
        FLOORS.clear();
        TENDED.clear();
    }

    // ------------------------------------------------------------------ a plan

    /** A cell of a plan: where, what is to be there, and the stage of the work it belongs to. */
    public record Cell(BlockPos pos, BlockState want, int stage) {}

    /** Stages: the floor's surface, the lines, the fittings. */
    public static final int SURFACE = 0, LINES = 1, FITTINGS = 2;

    /**
     * A ground's plan: its floor (the first free block over it), the columns it covers (levelled to the floor, the floor's
     * surface laid, the air cleared above it), and every cell of it that is to be something.
     */
    public static final class Plan {
        public final String what;
        public final int floor;
        /** The columns, by x/z key: the surface each is to have. */
        public final Map<Long, BlockState> columns = new LinkedHashMap<>();
        public final List<Cell> cells = new ArrayList<>();
        /** Columns to be dug a block down and filled with water (a hazard). */
        public final List<Long> water = new ArrayList<>();
        /** Cleared this high over the floor. */
        public int clear = 5;

        public Plan(String what, int floor) {
            this.what = what;
            this.floor = floor;
        }

        public static long key(int x, int z) {
            return ((long) x << 32) | (z & 0xFFFFFFFFL);
        }

        public static int kx(long k) { return (int) (k >> 32); }

        public static int kz(long k) { return (int) k; }

        public void column(int x, int z, BlockState surface) {
            columns.put(key(x, z), surface);
        }

        public void cell(BlockPos p, BlockState want, int stage) {
            cells.add(new Cell(p, want, stage));
        }

        /** A line cell: set into the floor (in place of its surface). */
        public void line(int x, int z) {
            cells.add(new Cell(new BlockPos(x, floor - 1, z), Blocks.WHITE_WOOL.defaultBlockState(), LINES));
        }

        public boolean isLine(BlockPos p) {
            for (Cell c : cells) if (c.stage == LINES && c.pos.equals(p)) return true;
            return false;
        }
    }

    // ------------------------------------------------------------------ the plans

    /** A point so far across (u, right of the facing +) and along (w, the facing +) from an anchor. */
    static BlockPos at(BlockPos anchor, Direction facing, int u, int w) {
        return anchor.relative(facing.getClockWise(), u).relative(facing, w);
    }

    /**
     * The full-size pitch: thirty-one wide and forty-seven long inside its lines, on turf; the touchlines, goal lines and
     * halfway line, the centre circle and spot, the penalty boxes and goal areas, the penalty spots and the corner arcs in
     * white; at each end a goal seven wide (posts two high, a crossbar) with a net behind it; a flag at each corner; a
     * bench along each touchline.
     */
    public static Plan fullPitch(BlockPos anchor, Direction f, boolean benches) {
        int W = FullPitch.HALF_WIDE, L = FullPitch.HALF_LONG;
        Plan p = new Plan("the full-size pitch", anchor.getY());
        BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState();
        for (int u = -W - 3; u <= W + 3; u++) {
            for (int w = -L - 3; w <= L + 3; w++) {
                BlockPos c = at(anchor, f, u, w);
                p.column(c.getX(), c.getZ(), grass);
            }
        }
        for (int w = -L; w <= L; w++) { line(p, anchor, f, -W, w); line(p, anchor, f, W, w); }
        for (int u = -W + 1; u < W; u++) { line(p, anchor, f, u, -L); line(p, anchor, f, u, L); line(p, anchor, f, u, 0); }
        circle(p, anchor, f, 0, 0, FullPitch.CIRCLE);
        line(p, anchor, f, 0, 0);
        for (int end : new int[]{ -1, 1 }) {
            int bw = FullPitch.BOX_WIDE, bd = FullPitch.BOX_DEEP, aw = FullPitch.AREA_WIDE, ad = FullPitch.AREA_DEEP;
            for (int w = L - bd; w < L; w++) { line(p, anchor, f, -bw, end * w); line(p, anchor, f, bw, end * w); }
            for (int u = -bw; u <= bw; u++) line(p, anchor, f, u, end * (L - bd));
            for (int w = L - ad; w < L; w++) { line(p, anchor, f, -aw, end * w); line(p, anchor, f, aw, end * w); }
            for (int u = -aw; u <= aw; u++) line(p, anchor, f, u, end * (L - ad));
            line(p, anchor, f, 0, end * (L - (int) FullPitch.SPOT));
            // The arc at the edge of the box: the part of a circle round the spot outside the box.
            int sw = L - (int) FullPitch.SPOT;
            for (int u = -3; u <= 3; u++) {
                int w = (int) Math.round(Math.sqrt(Math.max(0, 16 - u * u)));
                if (sw - w < L - bd) line(p, anchor, f, u, end * (sw - w));
            }
            // The goal: posts on the goal line, a crossbar, the net behind.
            BlockState fence = Blocks.OAK_FENCE.defaultBlockState();
            int g = FullPitch.POST;
            for (int h = 0; h < FullPitch.BAR; h++) {
                p.cell(at(anchor, f, -g, end * L).above(h), fence, FITTINGS);
                p.cell(at(anchor, f, g, end * L).above(h), fence, FITTINGS);
            }
            for (int u = -g; u <= g; u++) p.cell(at(anchor, f, u, end * L).above(FullPitch.BAR), fence, FITTINGS);
            BlockState net = SportsItems.GOAL_NET.get().defaultBlockState();
            for (int u = -g; u <= g; u++) {
                for (int h = 0; h < FullPitch.BAR; h++) p.cell(at(anchor, f, u, end * (L + 2)).above(h), net, FITTINGS);
                p.cell(at(anchor, f, u, end * (L + 1)).above(FullPitch.BAR), net, FITTINGS);
                p.cell(at(anchor, f, u, end * (L + 2)).above(FullPitch.BAR), net, FITTINGS);
            }
            for (int h = 0; h < FullPitch.BAR; h++) {
                p.cell(at(anchor, f, -g, end * (L + 1)).above(h), net, FITTINGS);
                p.cell(at(anchor, f, g, end * (L + 1)).above(h), net, FITTINGS);
            }
            // The corner flags.
            for (int side : new int[]{ -1, 1 }) p.cell(at(anchor, f, side * (W + 1), end * (L + 1)), SportsItems.GOLF_FLAG.get().defaultBlockState(), FITTINGS);
        }
        // The corner arcs: the cell inside each corner.
        for (int su : new int[]{ -1, 1 }) for (int sw : new int[]{ -1, 1 }) {
            line(p, anchor, f, su * (W - 1), sw * (L - 1));
        }
        if (benches) {
            for (int side : new int[]{ -1, 1 }) {
                Direction toward = side < 0 ? f.getClockWise() : f.getCounterClockWise();
                for (int w = -L + 4; w <= L - 4; w++) {
                    if (Math.floorMod(w, 8) > 3) continue;
                    p.cell(at(anchor, f, side * (W + 3), w), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, toward.getOpposite()), FITTINGS);
                }
            }
        }
        return p;
    }

    static void line(Plan p, BlockPos anchor, Direction f, int u, int w) {
        BlockPos c = at(anchor, f, u, w);
        p.line(c.getX(), c.getZ());
    }

    static void circle(Plan p, BlockPos anchor, Direction f, int cu, int cw, int r) {
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (int a = 0; a < 360; a += 3) {
            int u = cu + (int) Math.round(Math.cos(Math.toRadians(a)) * r), w = cw + (int) Math.round(Math.sin(Math.toRadians(a)) * r);
            BlockPos c = at(anchor, f, u, w);
            if (done.add(Plan.key(c.getX(), c.getZ()))) p.line(c.getX(), c.getZ());
        }
    }

    /**
     * The basketball court: nine wide and seventeen long inside its lines, a hard floor (smooth stone), the sidelines and
     * baselines, the halfway line and centre circle, at each end the key (the lane to the hoop) and the three-point arc, and
     * a hoop at each end on a post (a fence three high, the hoop on it facing the court, its rim three blocks up).
     */
    public static Plan court(BlockPos anchor, Direction f) {
        int W = Basketball.HALF_WIDE, L = Basketball.HALF_LONG;
        Plan p = new Plan("the basketball court", anchor.getY());
        BlockState floor = Blocks.SMOOTH_STONE.defaultBlockState();
        for (int u = -W - 1; u <= W + 1; u++) {
            for (int w = -L - 2; w <= L + 2; w++) {
                BlockPos c = at(anchor, f, u, w);
                p.column(c.getX(), c.getZ(), floor);
            }
        }
        for (int w = -L; w <= L; w++) { line(p, anchor, f, -W, w); line(p, anchor, f, W, w); }
        for (int u = -W + 1; u < W; u++) { line(p, anchor, f, u, -L); line(p, anchor, f, u, L); line(p, anchor, f, u, 0); }
        circle(p, anchor, f, 0, 0, 2);
        for (int end : new int[]{ -1, 1 }) {
            // The key: two wide each side of the middle, four deep, with its line across.
            for (int w = L - 4; w < L; w++) { line(p, anchor, f, -2, end * w); line(p, anchor, f, 2, end * w); }
            for (int u = -2; u <= 2; u++) line(p, anchor, f, u, end * (L - 4));
            // The three-point arc round the hoop.
            double hw = L;
            for (int a = -90; a <= 90; a += 4) {
                int u = (int) Math.round(Math.sin(Math.toRadians(a)) * Basketball.THREE);
                int w = (int) Math.round(hw - Math.cos(Math.toRadians(a)) * Basketball.THREE);
                if (Math.abs(u) < W && w < L) line(p, anchor, f, u, end * w);
            }
            // The post a block behind the baseline, four high, and the hoop off its top over the baseline, facing in: nothing
            // under the rim (a post there is a ball sat on it), the ball through it down onto the court.
            BlockPos post = at(anchor, f, 0, end * (L + 1));
            for (int h = 0; h < 4; h++) p.cell(post.above(h), Blocks.OAK_FENCE.defaultBlockState(), FITTINGS);
            Direction faces = end > 0 ? f.getOpposite() : f;
            p.cell(at(anchor, f, 0, end * L).above(3), SportsItems.HOOP.get().defaultBlockState().setValue(com.jrpetty.mcassistant.block.HoopBlock.FACING, faces), FITTINGS);
        }
        return p;
    }

    // ------------------------------------------------------------------ laid out of the stores

    /**
     * One visit's work on a plan, up to so many blocks of one kind: the earth over the floor cut away (into the stores), a
     * hollow filled with the stores' earth, the floor's surface laid (turf on earth for nothing; stone, sand or moss out of
     * the stores), the lines, the fittings. What was done, or null (all done, or the stores short, or nobody free).
     */
    @Nullable
    public static String lay(ServerLevel level, Villages.Village v, Plan plan, String what, int budget) {
        int floor = plan.floor;
        java.util.Set<Long> fit = new java.util.HashSet<>();
        for (Cell c : plan.cells) if (c.stage == FITTINGS) fit.add(BlockPos.asLong(c.pos.getX(), c.pos.getY(), c.pos.getZ()));
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        // The earth and the growth over the floor: cut away, the top first.
        List<BlockPos> proud = new ArrayList<>();
        for (long k : plan.columns.keySet()) {
            int x = Plan.kx(k), z = Plan.kz(k);
            for (int y = floor + plan.clear; y >= floor; y--) {
                if (fit.contains(BlockPos.asLong(x, y, z))) continue;
                BlockState s = level.getBlockState(m.set(x, y, z));
                if (s.isAir() || s.liquid() && y > floor) continue;
                if (ParkGround.cuts(s) || Terraform.growth(s) || s.canBeReplaced() || litter(s)) proud.add(new BlockPos(x, y, z));   // [sportfix] a torch left on it
                if (proud.size() >= budget) break;
            }
            if (proud.size() >= budget) break;
        }
        if (!proud.isEmpty()) {
            if (!TownJobs.atWork(level, v, WORKS, proud.get(0), "levelling " + what)) return null;
            for (BlockPos p : proud) {
                BlockState s = level.getBlockState(p);
                if (!Terraform.growth(s) && !s.canBeReplaced()) for (ItemStack d : Block.getDrops(s, level, p, null)) Crafts.store(level, v, d);
                level.removeBlock(p, false);
            }
            level.playSound(null, proud.get(0), SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 0.8F, 1.0F);
            return "levelled " + what;
        }
        // A hollow under the floor: the stores' earth, the bottom up.
        List<BlockPos> hollow = new ArrayList<>();
        for (long k : plan.columns.keySet()) {
            int x = Plan.kx(k), z = Plan.kz(k);
            for (int y = floor - 4; y <= floor - 1; y++) {
                BlockState s = level.getBlockState(m.set(x, y, z));
                if (s.canBeReplaced() && !(plan.water.contains(k) && y == floor - 1)) hollow.add(new BlockPos(x, y, z));
            }
            if (hollow.size() >= budget) break;
        }
        if (!hollow.isEmpty()) {
            if (Market.stock(level, v.id(), st -> st.is(Items.DIRT)) <= 0) {
                InputWants.want(v.id(), Items.DIRT, hollow.size());
                return null;
            }
            if (!TownJobs.atWork(level, v, WORKS, hollow.get(0), "filling in " + what)) return null;
            int n = 0;
            for (BlockPos p : hollow) {
                if (n >= budget || !Crafts.take(level, v, st -> st.is(Items.DIRT), 1)) break;
                level.setBlock(p, Blocks.DIRT.defaultBlockState(), 3);
                n++;
            }
            if (n > 0) return "filled in " + what;
        }
        // The floor's surface: turf on earth for nothing; anything else out of the stores.
        // [court453] What there is none of, or no money for today, is ordered and waits its turn, and the lines and the hoops go on without it: a
        // hand used to be sent for, found nothing to lay, and was let go, every day for ten days, beside a court half floored and no hoops up.
        Map<net.minecraft.world.item.Item, Integer> short_ = new java.util.HashMap<>();
        Map<Block, Boolean> payable = new java.util.HashMap<>();
        List<BlockPos> bare = new ArrayList<>();
        for (Map.Entry<Long, BlockState> e : plan.columns.entrySet()) {
            int x = Plan.kx(e.getKey()), z = Plan.kz(e.getKey());
            BlockPos p = new BlockPos(x, floor - 1, z);
            if (plan.isLine(p)) continue;
            BlockState s = level.getBlockState(p);
            if (plan.water.contains(e.getKey())) {
                if (!s.is(Blocks.WATER) && bare.size() < budget) bare.add(p);
            } else if (!serves(level, p, e.getValue(), s) || mossAt(level, v, e.getValue(), s)) {
                BlockState want = e.getValue();
                if (!want.is(Blocks.GRASS_BLOCK)) {
                    short_.merge(want.getBlock().asItem(), 1, Integer::sum);
                    if (!payable.computeIfAbsent(want.getBlock(), k -> payable(level, v, want))) continue;
                }
                if (bare.size() < budget) bare.add(p);
            }
        }
        orderFloor(v.id(), what, short_);
        if (!bare.isEmpty()) {
            if (!TownJobs.atWork(level, v, WORKS, bare.get(0).above(), "laying " + what)) return null;
            int n = 0;
            for (BlockPos p : bare) {
                BlockState want = plan.water.contains(Plan.key(p.getX(), p.getZ())) ? Blocks.WATER.defaultBlockState() : plan.columns.get(Plan.key(p.getX(), p.getZ()));
                BlockState was = level.getBlockState(p);
                if (want.is(Blocks.WATER)) {
                    level.setBlock(p, Blocks.WATER.defaultBlockState(), 3);
                } else if (want.is(Blocks.GRASS_BLOCK)) {
                    if (!was.is(BlockTags.DIRT)) {
                        if (!Crafts.take(level, v, st -> st.is(Items.DIRT), 1)) continue;
                        for (ItemStack d : Block.getDrops(was, level, p, null)) Crafts.store(level, v, d);
                    }
                    level.setBlock(p, Blocks.GRASS_BLOCK.defaultBlockState(), 3);
                } else {
                    if (!TownWood.lay(level, v, p, want, "sports ground surface")) break;
                    if (!was.isAir()) for (ItemStack d : Block.getDrops(was, level, p, null)) Crafts.store(level, v, d);
                }
                n++;
                if (n >= budget) break;
            }
            if (n > 0) return "laid the floor of " + what;
        }
        // The lines: white wool (a town short of beds keeps its wool), else birch planks.
        List<Cell> lines = new ArrayList<>();
        for (Cell c : plan.cells) if (c.stage == LINES && painted(c) && !Pitch.lineLaid(level.getBlockState(c.pos))) lines.add(c);
        boolean wool = !lines.isEmpty() && Market.bedsShort(v.id()) == 0 && payable(level, v, Blocks.WHITE_WOOL.defaultBlockState());
        if (!lines.isEmpty() && (wool || payable(level, v, Blocks.BIRCH_PLANKS.defaultBlockState()))) {       // [court453] neither to be had: the hoops, meanwhile
            if (!TownJobs.atWork(level, v, WORKS, lines.get(0).pos.above(), "marking out " + what)) return null;
            int n = 0;
            for (Cell c : lines) {
                if (n >= budget) break;
                BlockState was = level.getBlockState(c.pos);
                boolean laid = wool && TownWood.lay(level, v, c.pos, Blocks.WHITE_WOOL.defaultBlockState(), "sports ground lines")
                    || TownWood.lay(level, v, c.pos, Blocks.BIRCH_PLANKS.defaultBlockState(), "sports ground lines");
                if (!laid) break;
                Crafts.store(level, v, new ItemStack(was.is(BlockTags.DIRT) ? Items.DIRT : was.getBlock().asItem()));
                n++;
            }
            if (n > 0) {
                level.playSound(null, lines.get(0).pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.8F, 1.0F);
                return "marked out " + what;
            }
            return null;
        }
        // The fittings: each the stores' own. [sportfix] With them what is set into the floor and is no painted line (a hole's
        // cup): the lines' pass had laid white wool where a cup was to go, over the kit's own cup too, and no cup ever came.
        for (Cell c : plan.cells) {
            if (c.stage != FITTINGS && (c.stage != LINES || painted(c))) continue;
            BlockState now = level.getBlockState(c.pos);
            if (now.getBlock() == c.want.getBlock() || now.getBlock() == TownWood.local(level, v, c.want).getBlock()) continue;
            boolean intoFloor = c.stage == LINES && (now.is(BlockTags.DIRT) || Pitch.lineLaid(now) || now.is(Blocks.SAND));
            if (!now.isAir() && !now.canBeReplaced() && !intoFloor) continue;
            if (!TownWood.can(level, v, c.want)) {
                InputWants.want(v.id(), c.want.getBlock().asItem(), 1);
                return null;
            }
            if (!payable(level, v, c.want)) return null;                     // [court453]
            if (!TownJobs.atWork(level, v, WORKS, c.pos, "fitting out " + what)) return null;
            List<ItemStack> was = intoFloor ? Block.getDrops(now, level, c.pos, null) : List.of();   // what it takes the place of
            if (!TownWood.lay(level, v, c.pos, c.want, "sports ground fitting")) return null;
            for (ItemStack d : was) Crafts.store(level, v, d);
            level.playSound(null, c.pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.8F, 1.0F);
            return "put up a fitting of " + what;
        }
        return null;
    }

    /** [court453] Is there one of these for the town's sports ground, and the money for it out of the small works' purse? */
    private static boolean payable(ServerLevel level, Villages.Village v, BlockState want) {
        return TownWood.can(level, v, want)
            && TownJobs.asSmall(() -> TownBudget.mayTake(level, v.id(), TownWood.local(level, v, want).getBlock().asItem().getDefaultInstance(), 1)) >= 1;
    }

    /** [court453] What each ground's floor still wants, by town and ground. */
    private static final Map<UUID, Map<String, Map<net.minecraft.world.item.Item, Integer>>> FLOORS = new java.util.concurrent.ConcurrentHashMap<>();

    private static void orderFloor(UUID village, String ground, Map<net.minecraft.world.item.Item, Integer> what) {
        Map<String, Map<net.minecraft.world.item.Item, Integer>> by = FLOORS.computeIfAbsent(village, k -> new java.util.concurrent.ConcurrentHashMap<>());
        if (what.isEmpty()) by.remove(ground);
        else by.put(ground, what);
    }

    /** [court453] How many of this the floors of the town's sports grounds still want (Masonry.keep: the smelters fire them, a batch at a time). */
    public static int floorWant(@Nullable UUID village, net.minecraft.world.item.Item it) {
        Map<String, Map<net.minecraft.world.item.Item, Integer>> by = village == null ? null : FLOORS.get(village);
        if (by == null) return 0;
        int n = 0;
        for (Map<net.minecraft.world.item.Item, Integer> m : by.values()) n += m.getOrDefault(it, 0);
        return Math.min(64, n);
    }

    /** How much of a plan is done: {cells done, cells in all}. */
    public static int[] progress(ServerLevel level, Plan plan) {
        int done = 0, all = 0;
        for (Map.Entry<Long, BlockState> e : plan.columns.entrySet()) {
            BlockPos p = new BlockPos(Plan.kx(e.getKey()), plan.floor - 1, Plan.kz(e.getKey()));
            if (plan.isLine(p)) continue;
            all++;
            BlockState now = level.getBlockState(p);
            if (plan.water.contains(e.getKey()) ? now.is(Blocks.WATER) : serves(level, p, e.getValue(), now)) done++;
        }
        for (Cell c : plan.cells) {
            all++;
            BlockState s = level.getBlockState(c.pos);
            if (c.stage == LINES && painted(c) ? Pitch.lineLaid(s) : s.getBlock() == c.want.getBlock() || c.want.is(BlockTags.FENCES) && s.is(BlockTags.FENCES)
                || c.want.is(BlockTags.STAIRS) && s.is(BlockTags.STAIRS)) done++;
        }
        return new int[]{ done, all };
    }

    /** Are its fittings all up (a ground to play on)? */
    public static boolean fitted(ServerLevel level, Plan plan) {
        for (Cell c : plan.cells) {
            if (c.stage != FITTINGS) continue;
            BlockState s = level.getBlockState(c.pos);
            if (s.getBlock() == c.want.getBlock() || c.want.is(BlockTags.FENCES) && s.is(BlockTags.FENCES) || c.want.is(BlockTags.STAIRS) && s.is(BlockTags.STAIRS)) continue;
            return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ wanted, and where

    /**
     * Does the town want its basketball court now: thirty folk, in stone, forty coins put by, and none yet. [eras] Where coin
     * is not the town's measure (the commons, barter, the collective road), its stores' goods to spare instead (EconomyEra.means).
     */
    public static boolean courtWanted(UUID village, int folk) {
        return folk >= COURT_FOLK && Villages.ageOf(village).ordinal() >= Villages.Age.STONE.ordinal() && EconomyEra.means(village, COURT_COINS)
            && court(village) == null && !Villages.hasBuilt(village, COURT);
    }

    @Nullable
    public static Ledger.Building court(@Nullable UUID village) {
        if (village == null) return null;
        for (Ledger.Building b : Ledger.buildings(village)) if (b.structure().equals(COURT)) return b;
        return null;
    }

    /** The town's grounds in a line: "the cage, the court, the full pitch, a 3-hole course". */
    public static String have(ServerLevel level, UUID village) {
        List<String> out = new ArrayList<>();
        if (Pitch.of(village) != null) out.add("five-a-side");
        if (FullPitch.of(village) != null) out.add("full pitch");
        if (court(village) != null) out.add("court");
        Golf.Course c = Golf.course(village);
        if (c != null) out.add(c.holes.size() + "-hole course");
        return String.join(", ", out);
    }

    /** Every quarter of a minute (Sport's programme): a little more done on each ground the town is laying out. */
    public static void tend(ServerLevel level, Villages.Village v) {
        long now = level.getGameTime();
        String key = v.id().toString();
        if (now - TENDED.getOrDefault(key, -100000L) < 300L) return;
        TENDED.put(key, now);
        keepClaims(v);
        FullPitch.tend(level, v);
        Ledger.Building court = court(v.id());
        if (court == null && courtWanted(v.id(), Villages.headcount(v.id()))) {
            Object[] site = claim(level, v, Basketball.HALF_WIDE + 2, Basketball.HALF_LONG + 3, 50, 120);
            if (site != null) {
                Ledger.built(v.id(), COURT, (BlockPos) site[0], (Direction) site[1]);
                keepClaims(v);
                Villages.tell(v.id(), level.getDayTime() / 24000L, "the town claimed the ground for a basketball court, now it has " + Villages.headcount(v.id())
                    + " folk and " + EconomyEra.spareWord(v.id()) + " to spare");
            }
            return;
        }
        if (court != null && Land.areaLoaded(level, court.anchor(), 12) && !Basketball.on(v.id())) {
            lay(level, v, court(court.anchor(), court.facing()), "the basketball court", 8);
        }
        Golf.tend(level, v);
    }

    /**
     * Land for a big ground beyond the streets: a level stretch this many blocks across and along (u, w), nothing built on
     * it, on the town's side of its land, the nearest the heart first. Its anchor and facing, or null.
     */
    @Nullable
    public static Object[] claim(ServerLevel level, Villages.Village v, int halfU, int halfW, double from, double to) {
        BlockPos c = v.centre();
        Object[] best = null;
        double bestScore = Double.MAX_VALUE;
        for (double r = from; r <= to; r += 16) {
            for (int a = 0; a < 360; a += 20) {
                int x = c.getX() + (int) Math.round(Math.cos(Math.toRadians(a)) * r), z = c.getZ() + (int) Math.round(Math.sin(Math.toRadians(a)) * r);
                if (!Land.areaLoaded(level, new BlockPos(x, c.getY(), z), Math.max(halfU, halfW) + 2)) continue;
                for (Direction f : new Direction[]{ Direction.NORTH, Direction.EAST }) {
                    double score = levelness(level, x, z, f, halfU, halfW);
                    if (Double.isNaN(score)) continue;
                    score += r * 0.02;
                    if (score < bestScore && clearOfTown(v, x, z, Math.max(halfU, halfW)) && unclaimed(v, x, z, f, halfU, halfW)) {
                        bestScore = score;
                        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                        best = new Object[]{ new BlockPos(x, y, z), f };
                    }
                }
            }
            if (best != null && bestScore < 3.0) break;
        }
        return best;
    }

    /** How uneven the ground is over a rectangle (the spread of its heights, sampled), NaN over water or anything built. */
    static double levelness(ServerLevel level, int x, int z, Direction f, int halfU, int halfW) {
        double sum = 0, sum2 = 0;
        int n = 0, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        BlockPos anchor = new BlockPos(x, 0, z);
        for (int u = -halfU; u <= halfU; u += 4) {
            for (int w = -halfW; w <= halfW; w += 4) {
                BlockPos c = at(anchor, f, u, w);
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX(), c.getZ());
                BlockState top = level.getBlockState(new BlockPos(c.getX(), y - 1, c.getZ()));
                if (top.liquid() || !Terraform.natural(top) && !Terraform.growth(top)) return Double.NaN;
                sum += y;
                sum2 += (double) y * y;
                lo = Math.min(lo, y);
                hi = Math.max(hi, y);
                n++;
            }
        }
        if (n == 0 || hi - lo > 8) return Double.NaN;
        double mean = sum / n;
        return Math.sqrt(Math.max(0, sum2 / n - mean * mean)) + (hi - lo) * 0.2;
    }

    /** Nothing of the town's (no building of its ledger) within this of the spot. */
    static boolean clearOfTown(Villages.Village v, int x, int z, int r) {
        for (Ledger.Building b : Ledger.buildings(v.id())) {
            int dx = b.anchor().getX() - x, dz = b.anchor().getZ() - z;
            if (dx * dx + dz * dz < (r + 14) * (r + 14)) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ the ground in the town's register (SiteClaims)

    /** The kinds the games claim their ground under (SiteClaims), each ground's whole plan and a block round it. */
    static final String CLAIM_FULL = "full pitch", CLAIM_COURT = "ball court", CLAIM_GOLF = "golf course";
    static final java.util.Set<String> CLAIMS = java.util.Set.of(CLAIM_FULL, CLAIM_COURT, CLAIM_GOLF);

    /** The town's grounds as claimed (the tidy walk keeps off them: Eyesores; and the onlookers' count). */
    public static List<SiteClaims.Claim> claimsOf(UUID village) {
        List<SiteClaims.Claim> out = new ArrayList<>();
        for (SiteClaims.Claim c : SiteClaims.own(village)) if (CLAIMS.contains(c.kind())) out.add(c);
        return out;
    }

    /** Nothing in the town's register (the market place, the mine, a plot, another ground) on this rectangle, two blocks kept. */
    static boolean unclaimed(Villages.Village v, int x, int z, Direction f, int halfU, int halfW, String... except) {
        BlockPos anchor = new BlockPos(x, 0, z), a = at(anchor, f, -halfU, -halfW), b = at(anchor, f, halfU, halfW);
        return SiteClaims.meets(v.id(), Math.min(a.getX(), b.getX()), Math.min(a.getZ(), b.getZ()), Math.max(a.getX(), b.getX()),
            Math.max(a.getZ(), b.getZ()), 2, except) == null;
    }

    /** Every ground the town has booked claimed in the register (the same claim again is none), so nothing else goes up on it. */
    public static void keepClaims(Villages.Village v) {
        UUID id = v.id();
        Ledger.Building full = FullPitch.of(id);
        if (full != null) claimPlan(id, CLAIM_FULL, FullPitch.plan(full));
        Ledger.Building court = court(id);
        if (court != null) claimPlan(id, CLAIM_COURT, court(court.anchor(), court.facing()));
        Golf.Course c = Golf.course(id);
        if (c != null) for (Golf.Hole h : c.holes) claimPlan(id, CLAIM_GOLF, Golf.plan(h, false));
    }

    static void claimPlan(UUID village, String kind, Plan p) {
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (long k : p.columns.keySet()) {
            x0 = Math.min(x0, Plan.kx(k)); x1 = Math.max(x1, Plan.kx(k));
            z0 = Math.min(z0, Plan.kz(k)); z1 = Math.max(z1, Plan.kz(k));
        }
        for (Cell c : p.cells) {
            x0 = Math.min(x0, c.pos().getX()); x1 = Math.max(x1, c.pos().getX());
            z0 = Math.min(z0, c.pos().getZ()); z1 = Math.max(z1, c.pos().getZ());
        }
        if (x0 > x1) return;
        SiteClaims.claim(village, kind, x0 - 1, z0 - 1, x1 + 1, z1 + 1);
    }

    /** Is this lot of the town's plan on one of its grounds (kept off for the builders, as the market place's: Villages.lotKeptOff)? */
    public static boolean reserved(UUID village, BlockPos heart, com.jrpetty.mcassistant.village.TownPlan.Lot lot) {
        int h = com.jrpetty.mcassistant.village.TownPlan.LOT / 2;
        int x = heart.getX() + lot.x(), z = heart.getZ() + lot.z();
        for (SiteClaims.Claim c : SiteClaims.own(village)) {
            if (CLAIMS.contains(c.kind()) && x + h >= c.x0() && x - h <= c.x1() && z + h >= c.z0() && z - h <= c.z1()) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ somewhere to watch (Square.choose)

    /**
     * For a folk with an hour to itself (Square: where off-duty folk go): the touchline of a match on in its town, the side
     * of the court with a game on, or the green where the children have a kickabout going. Null with nothing on.
     */
    @Nullable
    public static BlockPos touchline(ServerLevel level, UUID village, net.minecraft.util.RandomSource r) {
        net.minecraft.world.phys.Vec3 m = Football.touchline(village, r);
        if (m != null) return BlockPos.containing(m);
        BlockPos c = Basketball.courtside(village, r);
        if (c != null) return c;
        BlockPos k = Kickabout.groundOf(village);
        return k == null ? null : k.offset(r.nextInt(9) - 4, 0, r.nextInt(9) - 4);
    }
}
