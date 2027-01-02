package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [bridgefix] Every bridge the folk built, found and audited as a player meets it (BridgeStairAudit.bridge), for the
 * operators and the real-ground soak (/village region bridges audit): the road gangs' and the colonies' bridges and the
 * ones on the way to a mine (BridgeKit, by the crossings noted for each road), the great works' bridges (BigWorks,
 * WorksPlans), the ferries' stone bridges (Bridges) and the streets carried over the water (CityCrossings). And the
 * survey (/village region bridges survey): each kind of bridge drawn and built at once over the real rivers round a spot,
 * for nothing, and audited, so what the world's own ground does to each builder is seen without growing a town for days.
 */
public final class BridgeSurvey {

    private BridgeSurvey() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** One bridge found: what built it, where, how far it is laid, and its audit. */
    public record Found(String kind, String name, BlockPos mid, int planned, int missing, boolean finished, BridgeStairAudit.Counts counts) {
        public String line() {
            return kind + " " + name + " at " + mid.toShortString() + (planned > 0 ? " (" + (planned - missing) + " of " + planned + " pieces)" : "")
                + (finished ? " finished" : " not finished") + ": faults " + counts.faults() + " [ends " + counts.ends() + "] " + counts;
        }
    }

    /** How far out from a deck's end the walk starts (past its longest ramp). */
    static final int OUT = BridgeKit.MOST_RAMP + 10;

    // ------------------------------------------------------------------ the census

    /** Every bridge every town (or only {@code only}) built, audited. */
    public static List<Found> census(ServerLevel level, @Nullable UUID only) {
        List<Found> out = new ArrayList<>();
        for (Villages.Village v : Villages.every()) {
            if (!v.dim().equals(level.dimension())) continue;
            if (only != null && !only.equals(v.id())) continue;
            out.addAll(ofTown(level, v));
        }
        return out;
    }

    static List<Found> ofTown(ServerLevel level, Villages.Village v) {
        List<Found> out = new ArrayList<>();
        UUID id = v.id();
        // The kit's bridges, by the crossings noted for each road this town keeps the notes of.
        for (Map.Entry<String, String> n : Ledger.notes(id).entrySet()) {
            if (!n.getKey().startsWith(BridgeKit.SPANS)) continue;
            String road = n.getKey().substring(BridgeKit.SPANS.length());
            for (BridgeKit.Span s : BridgeKit.spans(id, road)) {
                Found f = kit(level, id, road, s);
                if (f != null) out.add(f);
            }
        }
        // The great works' bridges: the one going up (its plan), and those opened (as they stand).
        CompoundTag w = BigWorks.current(id);
        if (w != null && BigWorks.Work.BRIDGE.name().equals(w.getString("kind"))) {
            List<WorksPlans.Piece> pieces = BigWorks.pieces(id, w);
            Found f = works(level, "building", pieces, BlockPos.of(w.getLong("site")));
            if (f != null) out.add(f);
        }
        for (Tag t : CivicRecord.list(CivicRecord.town(id), "worksDone")) {
            if (!(t instanceof CompoundTag d) || !BigWorks.Work.BRIDGE.name().equals(d.getString("kind")) || !d.contains("site")) continue;
            Found f = standing(level, "great work " + d.getString("title"), BlockPos.of(d.getLong("site")), true);
            if (f != null) out.add(f);
        }
        // The ferry's stone bridge.
        Ferries.Crossing c = Ferries.crossing(id);
        if (c != null && c.bridgeA != null && c.bridgeB != null && (c.bridge == Bridges.Stage.BUILDING || c.bridge == Bridges.Stage.OPEN)
            && !Bridges.byTheWorks(id)) {
            Found f = ferry(level, Bridges.plan(level, id, c), c, Bridges.bricks(level, v), c.bridge == Bridges.Stage.OPEN);
            if (f != null) out.add(f);
        }
        // The streets carried over the water: the kit's (the book's), and the decks laid flush before it (the town's notes).
        java.util.Set<String> kitted = new java.util.HashSet<>();
        for (BridgeKit.Plan p : BridgeBook.of(id, CityCrossings.STREET, true)) {
            kitted.add(p.key.substring(CityCrossings.STREET.length()).split("/")[0]);
            BridgeKit.Plan live = BridgeKit.drawn(id, p.key);
            out.add(kitFound(level, "street", p.key, live != null ? live : p, BridgeBook.done(id, p.key)));
        }
        for (Map.Entry<String, String> n : Ledger.notes(id).entrySet()) {
            if (!n.getKey().startsWith(CityCrossings.BUILT) || kitted.contains(n.getKey().substring(CityCrossings.BUILT.length()))) continue;
            CityCrossings.Built b = CityCrossings.decode(n.getValue());
            Found f = b == null ? null : street(level, b);
            if (f != null) out.add(f);
        }
        return out;
    }

    /** A place to stand on the ground at this column (the world's top, through plants), or the column's top. */
    static BlockPos ground(ServerLevel level, BlockPos col) {
        BridgeKit.Column g = BridgeKit.column(level, col.getX(), col.getZ());
        int y = g == null ? level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col.getX(), col.getZ()) : g.y() + 1;
        return new BlockPos(col.getX(), y, col.getZ());
    }

    /** The road's place out from a deck's end: {@code out} along the bridge's line, drawn back toward the bridge off water. */
    static BlockPos road(ServerLevel level, BlockPos end, Direction way, int out) {
        for (int k = out; k > 1; k--) {
            BlockPos col = end.relative(way, k);
            BridgeKit.Column g = BridgeKit.column(level, col.getX(), col.getZ());
            if (g != null && !g.water()) return ground(level, col);
        }
        return ground(level, end.relative(way, out));
    }

    /** A few blocks on from where an end met its bank, on the ground there (or the bank itself where the ground goes off). */
    static BlockPos onFrom(ServerLevel level, BlockPos bank, Direction out) {
        return bank;                                                      // (a step further on may be over a channel or an islet)
    }

    /** A bridge audited: its deck's floor, its ends, the walk between the roads out past them; the box round it all. */
    static BridgeStairAudit.Counts audit(ServerLevel level, List<BlockPos> deck, BlockPos endA, Direction outA, BlockPos endB, Direction outB) {
        java.util.Set<Long> foot = new java.util.HashSet<>(), made = new java.util.HashSet<>();
        for (BlockPos p : deck) { foot.add(BlockPos.asLong(p.getX(), 0, p.getZ())); made.add(p.asLong()); }
        return audit(level, deck, endA, outA, endB, outB, foot, made);
    }

    /** As above, the bridge's own columns and blocks given (its ramps and cheeks with its deck). */
    static BridgeStairAudit.Counts audit(ServerLevel level, List<BlockPos> deck, BlockPos endA, Direction outA, BlockPos endB, Direction outB,
                                         java.util.Set<Long> foot, java.util.Set<Long> made) {
        return audit(level, deck, endA, outA, endB, outB, foot, made, null);
    }

    static BridgeStairAudit.Counts audit(ServerLevel level, List<BlockPos> deck, BlockPos endA, Direction outA, BlockPos endB, Direction outB,
                                         java.util.Set<Long> foot, java.util.Set<Long> made, @Nullable BlockPos[] roads) {
        // The walk on and off from the bank each end meets (a few blocks on past where the ramp comes down onto the ground):
        // a place thirty blocks out on the world's own hills says more of the hills than of the bridge. Where the bridge's road
        // is known, its own nearest place to that, if it is near (the deck meets the road).
        BlockPos bankA = BridgeStairAudit.bank(level, endA, outA), bankB = BridgeStairAudit.bank(level, endB, outB);
        BlockPos roadA = bankA != null ? onFrom(level, bankA, outA) : road(level, endA, outA, OUT);
        BlockPos roadB = bankB != null ? onFrom(level, bankB, outB) : road(level, endB, outB, OUT);
        if (roads != null) {
            for (int k = 0; k < 2; k++) {
                BlockPos near = k == 0 ? roadA : roadB;
                BlockPos best = null;
                for (BlockPos q : roads) if (q.distSqr(near) <= 24 * 24 && (best == null || q.distSqr(near) < best.distSqr(near))) best = q;
                if (best != null) { if (k == 0) roadA = best; else roadB = best; }
            }
        }
        int x0 = Math.min(roadA.getX(), roadB.getX()), x1 = Math.max(roadA.getX(), roadB.getX());
        int z0 = Math.min(roadA.getZ(), roadB.getZ()), z1 = Math.max(roadA.getZ(), roadB.getZ());
        int y0 = Math.min(Math.min(roadA.getY(), roadB.getY()), endA.getY()), y1 = Math.max(Math.max(roadA.getY(), roadB.getY()), endA.getY());
        for (BlockPos p : deck) {
            x0 = Math.min(x0, p.getX()); x1 = Math.max(x1, p.getX());
            z0 = Math.min(z0, p.getZ()); z1 = Math.max(z1, p.getZ());
        }
        return BridgeStairAudit.bridge(level, roadA, roadB, deck, endA, outA, endB, outB, x0 - 8, x1 + 8, y0 - 8, y1 + 8, z0 - 8, z1 + 8, foot, made);
    }

    /** A kit bridge: its shape as noted, its plan (as drawn this run, or drawn again), what of it stands. */
    @Nullable
    static Found kit(ServerLevel level, UUID owner, String road, BridgeKit.Span s) {
        BridgeKit.Shape sh = s.shape();
        String base = road + "/" + s.a();
        BridgeKit.Plan plan = null;
        String fam = null;
        for (String g : new String[]{ "/s", "/w" }) {
            String f = Ledger.note(owner, "b18.fam/" + base + g);
            if (f != null && !f.isEmpty()) {
                fam = f;
                BridgeKit.Plan p = BridgeKit.drawn(owner, base + "/" + f);
                if (p == null) p = BridgeBook.get(owner, base + "/" + f);
                if (p != null) plan = p;
            }
        }
        if (fam == null) return null;                                    // noted but never drawn: no bridge there
        if (plan == null) plan = new BridgeKit.Plan(base + "/" + fam, sh, BridgeKit.named(fam), BridgeKit.pieces(level, sh, BridgeKit.named(fam), List.of()));
        boolean finished = "1".equals(Ledger.note(owner, "b18.done/" + plan.key));
        // The road's own line, where it is known: the walk on and off from the road itself, out past the bridge's ends.
        List<int[]> line = null;
        try {
            if (road.startsWith("road/")) {
                RoadWorks.Road r = RoadWorks.road(Villages.get(owner), Villages.get(UUID.fromString(road.substring(5))));
                if (r != null) line = r.line();
            } else if (road.equals("colony")) {
                UUID mother = Ledger.links().get(owner);
                Villages.Village m = Villages.get(mother), c = Villages.get(owner);
                if (m != null && c != null) line = Roads.line(m, c);
            }
        } catch (RuntimeException ignored) { }
        BlockPos[] roads = null;
        if (line != null && s.a() >= 0 && s.b() < line.size()) {
            // The road's own places out past the crossing either way (the nearest to where each end comes ashore is the one).
            List<BlockPos> on = new ArrayList<>();
            for (int i = Math.max(0, s.a() - 40); i <= s.a(); i++) on.add(ground(level, new BlockPos(line.get(i)[0], 0, line.get(i)[1])));
            for (int i = s.b(); i <= Math.min(line.size() - 1, s.b() + 40); i++) on.add(ground(level, new BlockPos(line.get(i)[0], 0, line.get(i)[1])));
            roads = on.toArray(new BlockPos[0]);
        }
        return kitFound(level, road.startsWith("road/") ? "road" : road, base, plan, finished, roads);
    }

    static Found kitFound(ServerLevel level, String kind, String name, BridgeKit.Plan plan, boolean finished) {
        return kitFound(level, kind, name, plan, finished, null);
    }

    /** As above; {@code roads}: where the road on each bank is (its line, out past the bridge), else along the bridge's line. */
    static Found kitFound(ServerLevel level, String kind, String name, BridgeKit.Plan plan, boolean finished, @Nullable BlockPos[] roads) {
        BridgeKit.Shape sh = plan.shape;
        int e0 = sh.w0() - 1, e1 = sh.w1() + 1, h = sh.half(), d = sh.deckY();
        List<BlockPos> deck = new ArrayList<>();
        for (int m = e0; m <= e1; m++) for (int c = -h; c <= h; c++) deck.add(sh.at(m, c, d));
        Direction fwd = sh.forward();
        java.util.Set<Long> foot = new java.util.HashSet<>(), made = new java.util.HashSet<>();
        for (BridgeKit.Piece p : plan.pieces) {
            if ("PAHDSLRE".indexOf(p.kind()) >= 0) foot.add(BlockPos.asLong(p.pos().getX(), 0, p.pos().getZ()));
            if (!p.state().isAir()) made.add(p.pos().asLong());
        }
        BridgeStairAudit.Counts counts = audit(level, deck, sh.at(e0, 0, d), fwd.getOpposite(), sh.at(e1, 0, d), fwd, foot, made, roads);
        int planned = 0, missing = 0;
        for (BridgeKit.Piece p : plan.pieces) {
            if ("PAHDSLRE".indexOf(p.kind()) < 0 || level.isOutsideBuildHeight(p.pos())) continue;
            planned++;
            BlockState st = level.getBlockState(p.pos());
            if (!BridgeKit.done(st, p) && !(BridgeKit.theirs(st) && "DSL".indexOf(p.kind()) < 0)) {
                missing++;
                counts.atEnd("missing " + p.kind() + " (" + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath() + ")", p.pos());
            }
        }
        counts.incomplete = missing;
        return new Found(kind, name, sh.at((e0 + e1) / 2, 0, d), planned, missing, finished, counts);
    }

    /** A great work's bridge going up, by its plan: the deck the plan's blocks at its highest, its ends the plan's own. */
    @Nullable
    static Found works(ServerLevel level, String name, List<WorksPlans.Piece> pieces, BlockPos site) {
        java.util.Set<Long> foot = new java.util.HashSet<>(), made = new java.util.HashSet<>();
        for (WorksPlans.Piece p : pieces) {
            if (!p.part().stone()) continue;
            foot.add(BlockPos.asLong(p.pos().getX(), 0, p.pos().getZ()));
            made.add(p.pos().asLong());
        }
        Found f = standing(level, "great work " + name, site, false, foot, made);
        if (f == null) return null;
        int planned = 0, missing = 0;
        for (WorksPlans.Piece p : pieces) {
            if (!p.part().stone()) continue;
            planned++;
            BlockState st = level.getBlockState(p.pos());
            boolean ok = switch (p.part()) {
                case STAIRS, STAIRS_TOP -> st.getBlock() instanceof StairBlock;
                case WALL -> st.getBlock() instanceof WallBlock;
                default -> !st.isAir() && st.getFluidState().isEmpty() && !st.canBeReplaced();
            };
            if (!ok) missing++;
        }
        f.counts().incomplete = missing;
        return new Found(f.kind(), f.name(), f.mid(), planned, missing, false, f.counts());
    }

    /**
     * A stone bridge as it stands (a great work's, opened): its deck found from its middle (a block with a parapet two either
     * side over it, along one way or the other), followed out both ways to its ends.
     */
    @Nullable
    static Found standing(ServerLevel level, String name, BlockPos site, boolean finished) {
        return standing(level, name, site, finished, null, null);
    }

    @Nullable
    static Found standing(ServerLevel level, String name, BlockPos site, boolean finished, @Nullable java.util.Set<Long> foot,
                          @Nullable java.util.Set<Long> made) {
        Direction along = null;
        for (Direction d : new Direction[]{ Direction.SOUTH, Direction.EAST }) {
            Direction side = d.getClockWise();
            if (parapet(level, site.relative(side, 2).above()) || parapet(level, site.relative(side, -2).above())) { along = d; break; }
        }
        if (along == null) along = Direction.SOUTH;
        Direction side = along.getClockWise();
        BlockPos[] ends = new BlockPos[2];
        int k = 0;
        for (Direction way : new Direction[]{ along.getOpposite(), along }) {
            BlockPos end = site;
            for (int i = 1; i <= 80; i++) {
                BlockPos q = site.relative(way, i);
                if (!parapet(level, q.relative(side, 2).above()) && !parapet(level, q.relative(side, -2).above())) break;
                end = q;
            }
            ends[k++] = end;
        }
        List<BlockPos> deck = new ArrayList<>();
        int n = (int) Math.round(Math.sqrt(ends[0].distSqr(ends[1])));
        for (int i = 0; i <= n; i++) for (int o = -1; o <= 1; o++) deck.add(ends[0].relative(along, i).relative(side, o));
        if (foot == null) {
            // As it stands: its deck and the ground its ramps may take at each end, its parapets either side.
            foot = new java.util.HashSet<>();
            for (int i = -16; i <= n + 16; i++) for (int o = -2; o <= 2; o++) {
                BlockPos q = ends[0].relative(along, i).relative(side, o);
                foot.add(BlockPos.asLong(q.getX(), 0, q.getZ()));
            }
        }
        BridgeStairAudit.Counts c = made == null ? audit(level, deck, ends[0], along.getOpposite(), ends[1], along)
            : audit(level, deck, ends[0], along.getOpposite(), ends[1], along, foot, made);
        return new Found("works", name, site, 0, 0, finished, c);
    }

    private static boolean parapet(ServerLevel level, BlockPos p) {
        BlockState st = level.getBlockState(p);
        return st.getBlock() instanceof WallBlock || st.getBlock() instanceof net.minecraft.world.level.block.FenceBlock;
    }

    /** The ferry's stone bridge by its plan (Bridges.plan): the deck five wide between its walls, its stairs at each end. */
    @Nullable
    static Found ferry(ServerLevel level, List<Bridges.Place> plan, Ferries.Crossing c, boolean bricks, boolean finished) {
        if (plan.isEmpty()) return null;
        int deckY = c.surface + 2;
        int span = (int) Math.round(Math.sqrt(c.bridgeA.atY(0).distSqr(c.bridgeB.atY(0))));
        Direction way = c.way, side = way.getClockWise();
        BlockPos a = c.bridgeA.atY(deckY);
        List<BlockPos> deck = new ArrayList<>();
        for (int p = 0; p <= span; p++) for (int l = -2; l <= 2; l++) deck.add(a.relative(way, p).relative(side, l));
        java.util.Set<Long> foot = new java.util.HashSet<>(), made = new java.util.HashSet<>();
        for (Bridges.Place p : plan) {
            if (p.what() != 'C') foot.add(BlockPos.asLong(p.pos().getX(), 0, p.pos().getZ()));
            if (p.what() != 'C') made.add(p.pos().asLong());
        }
        BridgeStairAudit.Counts counts = audit(level, deck, a, way.getOpposite(), a.relative(way, span), way, foot, made);
        int planned = 0, missing = 0;
        for (Bridges.Place p : plan) {
            if (p.what() == 'L') continue;
            planned++;
            if (!Bridges.done(level, p, bricks)) missing++;
        }
        counts.incomplete = missing;
        return new Found("ferry", c.where(), a.relative(way, span / 2), planned, missing, finished, counts);
    }

    /** A street carried over the water (CityCrossings), by its record. */
    @Nullable
    static Found street(ServerLevel level, CityCrossings.Built b) {
        if (b.deck().isEmpty()) return null;
        BridgeStairAudit.Counts c = audit(level, b.deck(), b.endA(), b.outA(), b.endB(), b.outB());
        return new Found("street", b.from().toShortString(), b.endA(), b.deck().size(), c.incomplete, b.finished(), c);
    }

    // ------------------------------------------------------------------ the survey

    /** A river crossing found on the world's own ground: a line of land, water, land, its banks and the water's width. */
    record Site(BlockPos water, int dx, int dz, int[] landA, int[] landB, int width, List<int[]> line, int wetFrom, int wetTo) {}

    /** The owner the survey's kit bridges are noted under (no town's). */
    static final UUID SURVEY = UUID.nameUUIDFromBytes("mca-bridgefix-survey".getBytes());

    /** The ways a crossing is looked for along: square, slantwise, and at a shallow angle. */
    private static final int[][] WAYS = { { 1, 0 }, { 0, 1 }, { 1, 1 }, { 1, -1 }, { 2, 1 }, { 1, 2 }, { 2, -1 }, { 1, -2 } };

    /**
     * Rivers round a spot: from water every eight blocks out to {@code radius}, the way across it that is narrowest (three to
     * {@code widest}), with land at both ends; each at least {@code apart} from the last.
     */
    static List<Site> sites(ServerLevel level, BlockPos centre, int radius, int max, int widest, int apart) {
        List<Site> out = new ArrayList<>();
        for (int r = 0; r <= radius && out.size() < max; r += 8) {
            for (int i = -r; i <= r && out.size() < max; i += 8) {
                for (int[] p : new int[][]{ { i, -r }, { i, r }, { -r, i }, { r, i } }) {
                    if (out.size() >= max) break;
                    int x = centre.getX() + p[0], z = centre.getZ() + p[1];
                    if (!Arrived.here(level, x >> 4, z >> 4)) continue;
                    BridgeKit.Column col = BridgeKit.column(level, x, z);
                    if (col == null || !col.water()) continue;
                    boolean near = false;
                    for (Site s : out) if (Math.abs(s.water().getX() - x) < apart && Math.abs(s.water().getZ() - z) < apart) near = true;
                    if (near) continue;
                    Site best = null;
                    for (int[] w : WAYS) {
                        Site s = across(level, x, z, w[0], w[1], widest);
                        if (s != null && (best == null || s.width() < best.width())) best = s;
                    }
                    if (best != null) out.add(best);
                }
            }
        }
        return out;
    }

    /** The crossing through (x, z) along (dx, dz): land within reach both ways, the line from 18 back on one bank to 18 on. */
    @Nullable
    static Site across(ServerLevel level, int x, int z, int dx, int dz, int widest) {
        int[] a = land(level, x, z, -dx, -dz, widest), b = land(level, x, z, dx, dz, widest);
        if (a == null || b == null) return null;
        double len = Math.sqrt(dx * dx + dz * dz);
        int width = (int) Math.round(Math.sqrt((double) (a[0] - b[0]) * (a[0] - b[0]) + (double) (a[1] - b[1]) * (a[1] - b[1]))) - 1;
        if (width < 3 || width > widest) return null;
        int ax = a[0] - (int) Math.round(dx / len * 18), az = a[1] - (int) Math.round(dz / len * 18);
        int bx = b[0] + (int) Math.round(dx / len * 18), bz = b[1] + (int) Math.round(dz / len * 18);
        if (!Arrived.here(level, ax >> 4, az >> 4) || !Arrived.here(level, bx >> 4, bz >> 4)) return null;
        BridgeKit.Column ca = BridgeKit.column(level, ax, az), cb = BridgeKit.column(level, bx, bz);
        if (ca == null || cb == null || ca.water() || cb.water()) return null;
        List<int[]> line = Roads.bresenham(ax, az, bx, bz);
        int from = -1, to = -1;
        for (int i = 0; i < line.size(); i++) {
            BridgeKit.Column c = BridgeKit.column(level, line.get(i)[0], line.get(i)[1]);
            if (c != null && c.water()) { if (from < 0) from = i; to = i; }
        }
        if (from < 1 || to >= line.size() - 1) return null;
        return new Site(new BlockPos(x, 0, z), dx, dz, a, b, width, line, from, to);
    }

    /** The first land along (dx, dz) from (x, z), within so many blocks, or null. */
    @Nullable
    private static int[] land(ServerLevel level, int x, int z, int dx, int dz, int widest) {
        List<int[]> ray = Roads.bresenham(x, z, x + dx * widest, z + dz * widest);
        for (int[] q : ray) {
            if (!Arrived.here(level, q[0] >> 4, q[1] >> 4)) return null;
            BridgeKit.Column c = BridgeKit.column(level, q[0], q[1]);
            if (c == null) return null;
            if (!c.water()) return q;
        }
        return null;
    }

    /** The kinds of bridge the survey builds, in turn. */
    static final String[] KINDS = { "road", "mineway", "works", "stone", "ferry", "street" };

    /**
     * The survey: up to {@code max} river crossings round the spot, each built at once by the next kind of builder (or the
     * kind asked for), for nothing, and audited. Lines to print.
     */
    public static List<String> survey(ServerLevel level, BlockPos at, int radius, int max, @Nullable String only) {
        List<String> out = new ArrayList<>();
        List<Site> found = sites(level, at, radius, max, 28, 56);
        out.add("SURVEY " + found.size() + " crossing(s) within " + radius + " of " + at.toShortString());
        int n = 0;
        for (Site s : found) {
            String kind = only != null ? only : KINDS[n % KINDS.length];
            n++;
            String what = describe(level, s);
            Found f;
            try {
                f = build(level, s, kind, n);
            } catch (RuntimeException e) {
                LOG.warn("[MCA-BRIDGE] survey {} at {} failed", kind, s.water().toShortString(), e);
                f = null;
            }
            out.add("SITE " + n + " " + kind + " " + what + ": " + (f == null ? "nothing built" : f.line()));
        }
        return out;
    }

    /** A crossing in words: where, how wide, which way, and how high its banks stand over the water. */
    static String describe(ServerLevel level, Site s) {
        BridgeKit.Column w = BridgeKit.column(level, s.water().getX(), s.water().getZ());
        BridgeKit.Column a = BridgeKit.column(level, s.landA()[0], s.landA()[1]), b = BridgeKit.column(level, s.landB()[0], s.landB()[1]);
        int wy = w == null ? 0 : w.y();
        int[] far = s.line().get(0), farB = s.line().get(s.line().size() - 1);
        BridgeKit.Column fa = BridgeKit.column(level, far[0], far[1]), fb = BridgeKit.column(level, farB[0], farB[1]);
        return "at " + s.water().getX() + "," + s.water().getZ() + " way " + s.dx() + "," + s.dz() + " width " + s.width() + " banks +"
            + (a == null ? "?" : a.y() - wy) + "/+" + (b == null ? "?" : b.y() - wy) + " (18 back +" + (fa == null ? "?" : fa.y() - wy) + "/+"
            + (fb == null ? "?" : fb.y() - wy) + ")";
    }

    /** One crossing built by one kind of builder, for nothing, and audited; null if that builder would not bridge it. */
    @Nullable
    static Found build(ServerLevel level, Site s, String kind, int n) {
        String road = "survey/" + s.water().getX() + "," + s.water().getZ();
        switch (kind) {
            case "road", "stone" -> {
                int mid = wetNear(level, s.line(), (s.wetFrom() + s.wetTo()) / 2);
                if (mid < 0) return null;
                BridgeKit.Span span = BridgeKit.spanAt(level, SURVEY, road, s.line(), mid, 2);
                if (span == null) return null;
                BridgeKit.Plan plan = BridgeKit.plan(level, null, SURVEY, road, s.line(), span, kind.equals("stone"), true);
                String left = BridgeKit.lay(level, null, plan, 1000000, true);
                return kitFound(level, kind, road, plan, left == null);
            }
            case "mineway" -> {
                road = MineWay.ROAD + "/" + road;
                BridgeKit.Span span = BridgeKit.spanOver(level, SURVEY, road, s.line(), s.wetFrom() - 1, s.wetTo() + 1, 1, MineWay.RISE);
                if (span == null) return null;
                Ledger.note(SURVEY, "b18.fam/" + road + "/" + span.a() + "/w", BridgeKit.PLANKS.name());
                BridgeKit.Plan plan = BridgeKit.plan(level, null, SURVEY, road, s.line(), span, false, false);
                String left = BridgeKit.lay(level, null, plan, 1000000, true);
                return kitFound(level, kind, road, plan, left == null);
            }
            case "works" -> {
                Direction d = cardinal(s);
                int[] a = s.landA();
                int x = a[0] - d.getStepX() * 8, z = a[1] - d.getStepZ() * 8;
                int i0 = -1, i1 = -1;
                for (int i = 1; i <= 60; i++) {
                    boolean wet = WorksPlans.water(level, x + d.getStepX() * i, z + d.getStepZ() * i);
                    if (wet && i0 < 0) i0 = i;
                    if (!wet && i0 >= 0) { i1 = i - 1; break; }
                }
                if (i0 < 0 || i1 < i0) return null;
                int surface = WorksPlans.walk(level, x + d.getStepX() * i0, z + d.getStepZ() * i0) - 1;
                WorksPlans.Plan plan = WorksPlans.bridge(level, new WorksPlans.Crossing(x, z, d, i0, i1, surface, 1, "over the surveyed river"));
                placeWorks(level, plan.pieces(), WorksPlans.Family.STONE_BRICKS);
                return works(level, "survey " + n, plan.pieces(), plan.site());
            }
            case "ferry" -> {
                Direction d = cardinal(s);
                Ferries.Crossing c = Ferries.measure(level, s.water().getX(), s.water().getZ(), d);
                if (c == null) return null;
                c.bridgeA = c.bankA;
                c.bridgeB = c.bankB;
                List<Bridges.Place> plan = Bridges.plan(level, c);
                for (Bridges.Place p : plan) {
                    if (Bridges.done(level, p, true)) continue;
                    level.setBlock(p.pos(), Bridges.state(p, true), 3);
                }
                return ferry(level, plan, c, true, true);
            }
            case "street" -> {
                CityCrossings.Built b = CityCrossings.survey(level, s, cardinal(s));
                return b == null ? null : street(level, b);
            }
            default -> {
                return null;
            }
        }
    }

    /** The line's place nearest i whose column is water (the middle of a crossing may be an islet), or -1. */
    static int wetNear(ServerLevel level, List<int[]> line, int i) {
        for (int k = 0; k < line.size(); k++) {
            for (int j : new int[]{ i - k, i + k }) {
                if (j < 0 || j >= line.size()) continue;
                BridgeKit.Column c = BridgeKit.column(level, line.get(j)[0], line.get(j)[1]);
                if (c != null && c.water()) return j;
            }
        }
        return -1;
    }

    /** The square way nearest a crossing's line. */
    static Direction cardinal(Site s) {
        return Math.abs(s.dx()) >= Math.abs(s.dz()) ? (s.dx() >= 0 ? Direction.EAST : Direction.WEST) : (s.dz() >= 0 ? Direction.SOUTH : Direction.NORTH);
    }

    /** As BigWorks.setNext: a bridge's piece laid into any of the world's own ground. */
    static final boolean WILD = true;

    /** A great work's pieces set as its hands set them (BigWorks.setNext): a place taken by anything built passed over. */
    static void placeWorks(ServerLevel level, List<WorksPlans.Piece> pieces, WorksPlans.Family f) {
        for (WorksPlans.Piece p : pieces) {
            if (level.isOutsideBuildHeight(p.pos())) continue;
            BlockState here = level.getBlockState(p.pos());
            // [cut] As BigWorks.setNext: a tree in a bridge's way cut, not passed over.
            if (here.is(net.minecraft.tags.BlockTags.LOGS) || here.is(net.minecraft.tags.BlockTags.LEAVES)) {
                level.setBlock(p.pos(), Blocks.AIR.defaultBlockState(), 3);
                here = Blocks.AIR.defaultBlockState();
            }
            // [/cut]
            boolean wild = (BridgeKit.earth(here) || BridgeKit.wild(here)) && !here.hasBlockEntity();
            if (p.part() == WorksPlans.Part.DIG) {
                if (WorksPlans.openGround(here) || WILD && wild) level.setBlock(p.pos(), Blocks.AIR.defaultBlockState(), 3);
                continue;
            }
            boolean ground = p.ground() && (WorksPlans.openGround(here) || WILD && wild);
            if (!WorksPlans.room(here) && !ground) continue;
            BlockState st = switch (p.part()) {
                case STAIRS -> f.stairs.defaultBlockState().setValue(StairBlock.FACING, p.facing()).setValue(StairBlock.HALF, Half.BOTTOM);
                case STAIRS_TOP -> f.stairs.defaultBlockState().setValue(StairBlock.FACING, p.facing()).setValue(StairBlock.HALF, Half.TOP);
                case WALL -> f.wall.defaultBlockState();
                case SLAB -> f.slab.defaultBlockState();
                case LANTERN, LANTERN_HUNG -> Blocks.LANTERN.defaultBlockState();
                case FENCE -> Blocks.OAK_FENCE.defaultBlockState();
                case PLANKS -> Blocks.OAK_PLANKS.defaultBlockState();
                case WATER -> Blocks.WATER.defaultBlockState();
                default -> f.block.defaultBlockState();
            };
            level.setBlock(p.pos(), Block.updateFromNeighbourShapes(st, level, p.pos()), 3);
        }
    }

    // ------------------------------------------------------------------ the real-ground soak's towns

    /**
     * The soak's towns on the world's own ground (/village region bridges towns, operators): the narrowest river crossing near
     * here found, a town raised on each side of it (its stores stocked as the stage's are), their road wanted (the traffic
     * for a path, the Stone Age for gravel), and the near town's mine put over the river, so its road gang and its way to the
     * mine bridge the river as they would, over the days the soak runs. Lines to print: what was done, where.
     */
    public static List<String> towns(ServerLevel level, BlockPos at) {
        List<String> out = new ArrayList<>();
        List<Site> found = sites(level, at, 96, 8, 20, 24);
        // A river town's river: square across, its banks low (a narrow one high in the hills makes towns on crags), with dry ground
        // for a town either side of it.
        List<Object[]> ranked = new ArrayList<>();
        for (Site s : found) {
            BridgeKit.Column w = BridgeKit.column(level, s.water().getX(), s.water().getZ());
            BridgeKit.Column ca = BridgeKit.column(level, s.landA()[0], s.landA()[1]), cb = BridgeKit.column(level, s.landB()[0], s.landB()[1]);
            if (w == null || ca == null || cb == null) continue;
            int score = s.width() + 3 * (Math.abs(ca.y() - w.y()) + Math.abs(cb.y() - w.y())) + (s.dx() != 0 && s.dz() != 0 ? 20 : 0);
            ranked.add(new Object[]{ score, s });
        }
        ranked.sort(java.util.Comparator.comparingInt(o -> (Integer) o[0]));
        Site best = null;
        Direction d = null;
        BlockPos ha = null, hb = null;
        for (Object[] o : ranked) {
            Site s = (Site) o[1];
            Direction dd = cardinal(s);
            BlockPos a = dryOut(level, s.landA(), dd.getOpposite(), 70), b = dryOut(level, s.landB(), dd, 170);
            if (a == null || b == null) continue;
            best = s; d = dd; ha = a; hb = b;
            break;
        }
        if (best == null) { out.add("TOWNS no river crossing near " + at.toShortString() + " with dry ground for a town either side (" + found.size() + " looked at)"); return out; }
        int[] a = best.landA(), b = best.landB();
        BlockPos ga = ground(level, ha), gb = ground(level, hb);
        Villages.Village va = BridgeStage.town(level, ga.getX(), ga.getZ(), ga.getY(), 9);
        Villages.Village vb = BridgeStage.town(level, gb.getX(), gb.getZ(), gb.getY(), 9);
        if (va == null || vb == null) { out.add("TOWNS could not raise the towns at " + ga.toShortString() + " and " + gb.toShortString()); return out; }
        for (Villages.Village v : new Villages.Village[]{ va, vb }) Villages.ageForTests(v.id(), Villages.Age.STONE);
        RoadWorks.setHalfForTests(va.id(), vb.id(), 0, 0, 40);
        RoadWorks.setHalfForTests(vb.id(), va.id(), 0, 0, 40);
        BlockPos mine = dryOut(level, b, d, 45);
        if (mine == null) mine = new BlockPos(b[0] + d.getStepX() * 45, 0, b[1] + d.getStepZ() * 45);
        Ledger.note(va.id(), "mine.site", mine.getX() + "," + mine.getZ());
        out.add("TOWNS the river at " + best.water().getX() + "," + best.water().getZ() + " (" + describe(level, best) + "); " + Villages.name(va.id())
            + " at " + ga.toShortString() + ", " + Villages.name(vb.id()) + " at " + gb.toShortString() + "; the mine of " + Villages.name(va.id())
            + " at " + mine.getX() + "," + mine.getZ());
        out.add("BOX " + Math.min(ga.getX(), gb.getX()) + " " + Math.min(ga.getZ(), gb.getZ()) + " " + Math.max(ga.getX(), gb.getX()) + " " + Math.max(ga.getZ(), gb.getZ()));
        return out;
    }

    /** Dry ground about so far out from a bank along a way (its chunks made first), a little further on if that is water. */
    @Nullable
    static BlockPos dryOut(ServerLevel level, int[] from, Direction d, int far) {
        Direction side = d.getClockWise();
        for (int k = far; k <= far + 90; k += 6) {
            for (int o : new int[]{ 0, 16, -16, 32, -32 }) {
                int x = from[0] + d.getStepX() * k + side.getStepX() * o, z = from[1] + d.getStepZ() * k + side.getStepZ() * o;
                level.getChunk(x >> 4, z >> 4);
                BridgeKit.Column c = BridgeKit.column(level, x, z);
                if (c != null && !c.water()) return new BlockPos(x, 0, z);
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ the tests

    /**
     * Tests: one kind of bridge ("road", "stone", "mineway", "works", "ferry", "street") built at once, for nothing, over the
     * water on the line from one place on land to another; its audit (null if that builder would not bridge it).
     */
    @Nullable
    public static Found buildForTests(ServerLevel level, String kind, BlockPos from, BlockPos to) {
        List<int[]> line = Roads.bresenham(from.getX(), from.getZ(), to.getX(), to.getZ());
        int wf = -1, wt = -1;
        for (int i = 0; i < line.size(); i++) {
            BridgeKit.Column c = BridgeKit.column(level, line.get(i)[0], line.get(i)[1]);
            if (c != null && c.water()) { if (wf < 0) wf = i; wt = i; }
        }
        if (wf < 1 || wt >= line.size() - 1) return null;
        int dx = Integer.signum(to.getX() - from.getX()), dz = Integer.signum(to.getZ() - from.getZ());
        if (Math.abs(to.getX() - from.getX()) > 2 * Math.abs(to.getZ() - from.getZ())) dz = 0;
        if (Math.abs(to.getZ() - from.getZ()) > 2 * Math.abs(to.getX() - from.getX())) dx = 0;
        int[] w = line.get((wf + wt) / 2);
        Site s = new Site(new BlockPos(w[0], 0, w[1]), dx, dz, line.get(wf - 1), line.get(wt + 1), wt - wf + 1, line, wf, wt);
        return build(level, s, kind, 0);
    }

    /** Tests: every bridge this town built, audited. */
    public static List<Found> censusForTests(ServerLevel level, UUID village) {
        return census(level, village);
    }

    /** Census lines for the chat or the soak. */
    public static List<String> lines(ServerLevel level, @Nullable UUID only) {
        List<String> out = new ArrayList<>();
        List<Found> all = census(level, only);
        int faults = 0, ends = 0, finished = 0;
        for (Found f : all) {
            out.add("BRIDGE " + f.line());
            faults += f.counts().faults();
            ends += f.counts().ends();
            if (f.finished()) finished++;
        }
        out.add(0, "CENSUS " + all.size() + " bridge(s), " + finished + " finished, faults " + faults + ", ends " + ends);
        return out;
    }
}
