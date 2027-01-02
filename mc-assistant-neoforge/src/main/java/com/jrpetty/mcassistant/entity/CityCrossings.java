package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;

/**
 * [fixes14] A town's streets carried over its water: the crossings laid before a house goes up on the far bank.
 *
 * <p>The plan's streets run straight across a lake or a channel; the folk walk only what is laid (CityPlan). A town that
 * had filled every lot it could walk to took, after a dozen looks, a lot it could not: across the water from the square,
 * with no way to it but to swim. Now a lot over the water is never taken so (CityPlan.reachesDry); instead, once the town
 * has passed over lots for want of a street to them, it carries its street over: where a street the town walks runs into
 * water and out onto dry ground again within {@link #SPAN} blocks, the street's whole width is decked across at the
 * height of the bank it leaves, in the town's planks (cobblestone where it has no timber to spare), by a hand at the
 * town's works ("laying a bridge over the water"), a few blocks a visit. The deck laid, the walk goes on over it, and the
 * lots on the far bank are on the town's streets like any other.
 */
public final class CityCrossings {

    private CityCrossings() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** The most water a crossing spans (a river's width, not a lake's). */
    static final int SPAN = 9;
    /** Deck laid at a visit. */
    private static final int AT_A_VISIT = 6;
    /** How often the crossings are worked out afresh (ticks). */
    private static final long EVERY = 2400L;

    /** A crossing: the deck's cells (x, z), the height it is laid at, and where it starts (for the news). */
    record Crossing(List<long[]> cells, int y, BlockPos from) {}

    private record Plan(long at, List<Crossing> crossings) {}

    private static final Map<UUID, Plan> PLANS = new ConcurrentHashMap<>();
    /** Deck cells laid, by town (the books and the tests). */
    private static final Map<UUID, Integer> LAID = new ConcurrentHashMap<>();

    public static void resetForTests() {
        PLANS.clear();
        LAID.clear();
        LIVE.clear();
        SquareBridges.resetForTests();
    }

    /** Tests and the books: how many deck cells this town has laid. */
    public static int laid(UUID village) {
        return LAID.getOrDefault(village, 0);
    }

    /** The town's crossings still to lay, worked out afresh every two minutes at most. */
    static List<Crossing> plan(ServerLevel level, Villages.Village v, long now) {
        Plan p = PLANS.get(v.id());
        if (p != null && now - p.at() < EVERY && now >= p.at()) return p.crossings();
        p = new Plan(now, find(level, v));
        PLANS.put(v.id(), p);
        return p.crossings();
    }

    /** Tests: the floors out along the town's east avenue (WET for water, "-" for none), and which of them it walks. */
    public static String eastForTests(ServerLevel level, Villages.Village v, int to) {
        CityPlan.Net n = CityPlan.net(level, v);
        StringBuilder b = new StringBuilder("heart " + v.centre().toShortString() + " r " + n.r() + ":");
        for (int x = 8; x <= to; x++) {
            int f = CityPlan.floorNear(level, v.centre().getX() + x, v.centre().getZ(), v.centre().getY() - 1, 3, 4);
            b.append(' ').append(f == CityPlan.WET ? "~" : f == CityPlan.NONE ? "-" : Integer.toString(f)).append(CityPlan.walkway(Layouts.of(v), x, 0) ? "s" : "").append(Math.abs(x) <= n.r() && n.has(x, 0) ? "w" : "");
        }
        return b.toString();
    }

    /** Tests: the crossings the town would lay now, as "from: n cells at y". */
    public static List<String> planForTests(ServerLevel level, Villages.Village v) {
        PLANS.remove(v.id());
        CityPlan.forget(v.id());
        List<String> out = new ArrayList<>();
        for (Crossing c : plan(level, v, level.getGameTime())) out.add(c.from().toShortString() + ": " + c.cells().size() + " cells at y " + c.y());
        return out;
    }

    /**
     * Where the walked streets run into water and out again: from each walked street cell, along the street each of the
     * four ways, over water (and nothing else) for no more than {@link #SPAN} cells to a street cell with a floor near the
     * bank's height that the walk has not reached. The crossing is the street's whole width over the water there.
     */
    static List<Crossing> find(ServerLevel level, Villages.Village v) {
        CityPlan.Net n = CityPlan.net(level, v);
        com.jrpetty.mcassistant.village.TownLayout plan = Layouts.of(v);                  // [layout409]
        int r = n.r(), side = 2 * r + 1;                                      // [city26] as far as the town's walk goes
        BlockPos heart = v.centre();
        List<Crossing> out = new ArrayList<>();
        Set<Long> used = new HashSet<>();
        int[][] ways = { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } };
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int h = n.floor()[(dx + r) * side + (dz + r)];
                if (h == CityPlan.NONE) continue;
                for (int[] w : ways) {
                    List<long[]> wet = new ArrayList<>();
                    boolean landed = false;
                    for (int k = 1; k <= SPAN + 1; k++) {
                        int x = dx + w[0] * k, z = dz + w[1] * k;
                        if (Math.abs(x) > r || Math.abs(z) > r || !CityPlan.walkway(plan, x, z) || n.has(x, z)) break;
                        int f = CityPlan.floorNear(level, heart.getX() + x, heart.getZ() + z, h, 2, 3);
                        if (f == CityPlan.WET) {
                            if (TownPlan.isSquare(x, z)) break;              // [fountain491] the fountain, or a pool the square's menders fill
                            wet.add(new long[]{ x, z });
                            continue;
                        }
                        landed = f != CityPlan.NONE && !wet.isEmpty() && land(level, heart, x, z, w, f);
                        break;
                    }
                    if (!landed || wet.size() > SPAN) continue;
                    // The street's whole width over the water: the cells beside each, across the way, while street and wet.
                    Set<Long> deck = new LinkedHashSet<>();
                    for (long[] c : wet) {
                        deck.add(BlockPos.asLong((int) c[0], 0, (int) c[1]));
                        for (int s = -1; s <= 1; s += 2) {
                            for (int k = 1; k < TownPlan.STREET + TownPlan.AVENUE * 2; k++) {
                                int x = (int) c[0] + w[1] * s * k, z = (int) c[1] + w[0] * s * k;
                                if (Math.abs(x) > r || Math.abs(z) > r || !CityPlan.walkway(plan, x, z)) break;
                                if (CityPlan.floorNear(level, heart.getX() + x, heart.getZ() + z, h, 2, 3) != CityPlan.WET) break;
                                deck.add(BlockPos.asLong(x, 0, z));
                            }
                        }
                    }
                    deck.removeIf(used::contains);
                    if (deck.isEmpty()) continue;
                    used.addAll(deck);
                    List<long[]> cells = new ArrayList<>();
                    for (long c : deck) cells.add(new long[]{ BlockPos.getX(c), BlockPos.getZ(c) });
                    out.add(new Crossing(cells, h, heart.offset(dx, 0, dz).atY(h)));
                }
            }
        }
        // The nearest the heart first: the town carries its streets out as it grows.
        out.sort(java.util.Comparator.comparingInt(c -> Math.abs(c.from().getX() - heart.getX()) + Math.abs(c.from().getZ() - heart.getZ())));
        return out;
    }

    /** [bridge85] How far on past the water there has to be land, and how much of it dry, for a street to be carried over to it. */
    private static final int LAND = 8;

    /**
     * [bridge85] Is there land over there, not a rock in a lake? A town's avenue was carried out over nine blocks of water to an islet a
     * block wide, and its ramp down off it on into the lake: a bridge to nowhere, fifteen wide, that took every plank the town had.
     */
    private static boolean land(ServerLevel level, BlockPos heart, int x, int z, int[] w, int y) {
        int dry = 0, all = 0;
        for (int k = 0; k < LAND; k++) {
            for (int s = -1; s <= 1; s++) {
                all++;
                int f = CityPlan.floorNear(level, heart.getX() + x + w[0] * k + w[1] * s * 2, heart.getZ() + z + w[1] * k + w[0] * s * 2, y, 6, 6);
                if (f != CityPlan.WET) dry++;
            }
        }
        return dry * 4 >= all * 3;
    }

    /**
     * The crossings laid, a few blocks a visit, by a hand at the town's works: only once the town has lots passed over for want
     * of a street to them (CityPlan.wanting), the nearest crossing first.
     *
     * <p>[bridgefix] Laid as the road gangs' bridges are (BridgeKit): the deck a clear block over the water (or level with the
     * banks where they stand higher), the street's width between railings, lights on them, and a ramp of steps at each end
     * down or up to the street on the bank. A deck laid flush at the height of the bank it left met a far bank a block or two
     * higher with a full step, or none it could be walked onto; it was of planks and cobblestone by turns as the stores ran, and
     * one cell the town might not build on held it unfinished for ever. And a crossing begun is finished, whether or not the
     * town still wants the lots past it (it stopped wanting them, and the half deck stood out over the water).
     */
    public static void work(ServerLevel level, Villages.Village v, long now) {
        UUID id = v.id();
        SquareBridges.look(level, v);                                      // [fountain491] none on the square
        if (SquareBridges.bail(level, v)) return;
        BridgeKit.Plan going = going(level, v);
        if (going == null) {
            if (!CityPlan.wanting(id)) return;
            List<Crossing> todo = plan(level, v, now);
            if (todo.isEmpty()) return;
            Crossing c = todo.get(0);
            going = draw(level, v, c);
            if (going == null) {
                // No bridge the kit can draw here (no water under the street after all): passed over till the streets change.
                PLANS.put(id, new Plan(now, todo.subList(1, todo.size())));
                return;
            }
        }
        if (BridgeKit.gathering(level, v, id, going) != null) return;      // [fix78] its makings put by first: never half a deck
        // [court453] And none called to it once the day's money for the works is gone: it came, laid nothing, and was let go.
        if (going.purse == null && BridgeKit.blocks(going.pieces) > 0 && TownBudget.mayTake(level, id,
                (going.family.wood() ? net.minecraft.world.item.Items.SPRUCE_PLANKS : going.family.item()).getDefaultInstance(), 1) < 1) return;
        BridgeKit.Shape sh = going.shape();
        boolean square = SquareBridges.down(going);                        // [fountain491]
        BlockPos head = square ? SquareBridges.stand(level, v, sh) : BridgeKit.stand(level, sh, v.centre());
        // Its own hand ("bridge/streets": the streets' allowance, but not the doors' ways' crew, whose every call moved the
        // one hand on to another door before it ever reached the bank, and the bridge stood at 0 of 433 blocks two days on).
        if (!TownJobs.atWork(level, v, WORKS, head, square ? "taking up the bridge on the square" : BridgeKit.blocks(going.pieces) == 0 ? "taking up a bridge that led nowhere" : "laying a bridge over the water")) return;
        int before = going.cursor;
        String out = BridgeKit.lay(level, v, going, AT_A_VISIT_KIT, false);
        if (going.cursor > before) LAID.merge(id, going.cursor - before, Integer::sum);
        if (out != null) return;                                         // more next visit, or the stores short: it waits
        LIVE.remove(id);
        if (BridgeKit.blocks(going.pieces) == 0) {                         // [bridge85] taken up, every block of it
            BridgeBook.forget(id, going.key);
            PLANS.remove(id);
            CityPlan.forget(id);
            LOG.info("[MCA-BRIDGE] {}: the bridge {} is taken up, its blocks back in the stores", Villages.name(id), square ? "on the square" : "to nowhere");
            if (square) {
                SquareBridges.again(id);
                Villages.tell(id, level.getDayTime() / 24000L, "the bridge on the square came down: there was never a river there, only the fountain");
                return;
            }
            Villages.tell(id, level.getDayTime() / 24000L, "the town took up the bridge that led nowhere, and kept the planks");
            return;
        }
        BridgeKit.finished(id, going);
        noteKit(v, going, true);
        PLANS.remove(id);
        CityPlan.forget(id);
        Villages.tell(id, level.getDayTime() / 24000L, "the town laid a bridge over the water at " + head.getX() + ", " + head.getZ()
            + ": its street goes on to the far bank");
    }

    /** [bridgefix] The town's works the street bridge's hand is called to. */
    static final String WORKS = "bridge/streets";

    /** Blocks of a street's bridge laid a visit. */
    static final int AT_A_VISIT_KIT = 12;

    /** The street bridge the town is laying, by town (its cursor kept between visits). */
    private static final Map<UUID, BridgeKit.Plan> LIVE = new ConcurrentHashMap<>();

    /** [bridgefix] The street bridge begun and not finished (the book's, so a restart goes on with it), or null. */
    @Nullable
    static BridgeKit.Plan going(ServerLevel level, Villages.Village v) {
        BridgeKit.Plan p = LIVE.get(v.id());
        if (p != null && !BridgeBook.done(v.id(), p.key)) return p;
        LIVE.remove(v.id());
        List<BridgeKit.Plan> begun = BridgeBook.of(v.id(), STREET, false);
        begun.sort(java.util.Comparator.comparing((BridgeKit.Plan k) -> !SquareBridges.down(k)));   // [fountain491] the square's first
        for (BridgeKit.Plan k : begun) {
            if (BridgeKit.blocks(k.pieces) > BridgeKit.MOST_BLOCKS) {              // [bridge85] one drawn out into a lake: taken up again
                BridgeKit.Plan up = BridgeKit.takenUp(level, k);
                LOG.info("[MCA-BRIDGE] {}: the street's bridge {} of {} blocks is no bridge to build: {}", Villages.name(v.id()), k.shape().encode(),
                    BridgeKit.blocks(k.pieces), up == null ? "forgotten" : up.size() + " laid of it to be taken up");
                BridgeBook.forget(v.id(), k.key);
                com.jrpetty.mcassistant.village.Ledger.note(v.id(), BUILT + k.key.substring(STREET.length()).split("/")[0], "");
                if (up == null) continue;
                BridgeBook.put(v.id(), up);
                k = up;
            }
            LIVE.put(v.id(), k);
            return k;
        }
        return null;
    }

    /** [fountain491] A bridge of the town's out of its books: what was in hand, and the walk over it, worked out afresh. */
    static void dropped(UUID village) {
        LIVE.remove(village);
        PLANS.remove(village);
        CityPlan.forget(village);
    }

    static final String STREET = "street/";

    /**
     * [bridgefix] The kit's bridge for a crossing found: square along the way the street runs over the water, on the middle of
     * the street's wet width, from the first water to the last, as wide as the street with a railing either side; its pieces
     * kept off anything the town keeps (TownBlocks); written in the book and the town's notes.
     */
    @Nullable
    static BridgeKit.Plan draw(ServerLevel level, Villages.Village v, Crossing c) {
        int[] way = way(v, c);
        boolean alongX = way[0] != 0;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, mlo = Integer.MAX_VALUE, mhi = Integer.MIN_VALUE, waterY = Integer.MIN_VALUE;
        for (long[] cell : c.cells()) {
            int x = v.centre().getX() + (int) cell[0], z = v.centre().getZ() + (int) cell[1];
            int major = alongX ? x : z, minor = alongX ? z : x;
            lo = Math.min(lo, major); hi = Math.max(hi, major);
            mlo = Math.min(mlo, minor); mhi = Math.max(mhi, minor);
            BridgeKit.Column col = BridgeKit.column(level, x, z);
            if (col != null && col.water()) waterY = Math.max(waterY, col.y());
        }
        if (waterY == Integer.MIN_VALUE) return null;
        int minor = (mlo + mhi) / 2, half = Math.max(2, (mhi - mlo + 1) / 2 + 1);
        BridgeKit.Shape sh = new BridgeKit.Shape(alongX, minor, lo, hi, waterY, BridgeKit.deckY(level, alongX, minor, lo, hi, waterY), half);
        BridgeKit.Family f = BridgeKit.choose(level, v, false, (sh.length() + 6) * (2 * half + 3));
        String key = STREET + c.from().getX() + "," + c.from().getZ() + "/" + f.name();
        List<BridgeKit.Piece> pieces = new ArrayList<>();
        for (BridgeKit.Piece p : BridgeKit.pieces(level, sh, f, List.of())) {
            // Over open water or the world's own ground anywhere (a railing over the water off a lot's edge); on anything the
            // town has built only where the gate lets a road go.
            BlockState there = level.getBlockState(p.pos());
            boolean open = there.isAir() || there.canBeReplaced() || !there.getFluidState().isEmpty() || BridgeKit.earth(there) || BridgeKit.wild(there);
            if (open || TownBlocks.allows(level, v, p.pos(), TownBlocks.Why.ROAD)) pieces.add(p);
        }
        if (BridgeKit.blocks(pieces) > BridgeKit.MOST_BLOCKS) return null;      // [bridge85] no bridge a town would build
        BridgeKit.Plan plan = new BridgeKit.Plan(key, sh, f, pieces);
        BridgeBook.put(v.id(), plan);
        LIVE.put(v.id(), plan);
        noteKit(v, plan, false);
        com.jrpetty.mcassistant.village.Ledger.note(v.id(), "b18.fam/" + key, f.name());
        return plan;
    }

    /** [bridgefix] A street bridge in the town's notes, for the census: its deck's blocks, its ends and which way it runs. */
    private static void noteKit(Villages.Village v, BridgeKit.Plan plan, boolean done) {
        BridgeKit.Shape sh = plan.shape();
        List<BlockPos> deck = new ArrayList<>();
        for (int m = sh.w0() - 1; m <= sh.w1() + 1; m++) for (int c = -sh.half(); c <= sh.half(); c++) deck.add(sh.at(m, c, sh.deckY()));
        BlockPos from = sh.at(sh.w0() - 1, 0, sh.deckY());
        net.minecraft.core.Direction f = sh.forward();
        com.jrpetty.mcassistant.village.Ledger.note(v.id(), BUILT + plan.key.substring(STREET.length()).split("/")[0],
            encode(from, f.getStepX(), f.getStepZ(), sh.deckY(), deck, done));
    }

    // ------------------------------------------------------------------ [bridgefix] the books of what was laid

    /** A street crossing as laid: its deck's floor blocks, its two ends (the deck's last block on its middle line) and the ways
     *  out of them, where it was carried from, and whether it is finished. */
    public record Built(BlockPos from, List<BlockPos> deck, BlockPos endA, net.minecraft.core.Direction outA, BlockPos endB,
                        net.minecraft.core.Direction outB, boolean finished) {}

    static final String BUILT = "cc.built/";

    /** The town's street crossings begun (kept in its notes: x,z,y,dx,dz,cells...;done). */
    public static List<Built> built(UUID village) {
        List<Built> out = new ArrayList<>();
        for (Map.Entry<String, String> n : com.jrpetty.mcassistant.village.Ledger.notes(village).entrySet()) {
            if (!n.getKey().startsWith(BUILT)) continue;
            Built b = decode(n.getValue());
            if (b != null) out.add(b);
        }
        return out;
    }

    /** A crossing written down: its from, its way, its height, its deck cells (absolute x,z), finished or not. */
    static String encode(BlockPos from, int dx, int dz, int y, List<BlockPos> deck, boolean done) {
        StringBuilder b = new StringBuilder();
        b.append(from.getX()).append(',').append(from.getZ()).append(',').append(y).append(',').append(dx).append(',').append(dz).append(',').append(done ? 1 : 0);
        for (BlockPos p : deck) b.append(';').append(p.getX()).append(',').append(p.getZ()).append(',').append(p.getY());
        return b.toString();
    }

    @Nullable
    static Built decode(String s) {
        try {
            String[] parts = s.split(";");
            String[] h = parts[0].split(",");
            int fx = Integer.parseInt(h[0]), fz = Integer.parseInt(h[1]), y = Integer.parseInt(h[2]), dx = Integer.parseInt(h[3]), dz = Integer.parseInt(h[4]);
            boolean done = "1".equals(h[5]);
            List<BlockPos> deck = new ArrayList<>();
            for (int i = 1; i < parts.length; i++) {
                String[] c = parts[i].split(",");
                deck.add(new BlockPos(Integer.parseInt(c[0]), Integer.parseInt(c[2]), Integer.parseInt(c[1])));
            }
            if (deck.isEmpty()) return null;
            net.minecraft.core.Direction out = net.minecraft.core.Direction.getNearest(dx, 0, dz);
            // The ends: the deck's cells furthest back and furthest on along the way, on the line out from where it was carried from.
            BlockPos a = null, b = null;
            long ka = Long.MAX_VALUE, kb = Long.MIN_VALUE;
            for (BlockPos p : deck) {
                long along = (long) (p.getX() - fx) * dx + (long) (p.getZ() - fz) * dz;
                long across = Math.abs((long) (p.getX() - fx) * dz - (long) (p.getZ() - fz) * dx);
                long ka2 = along * 64 + across, kb2 = along * 64 - across;
                if (ka2 < ka) { ka = ka2; a = p; }
                if (kb2 > kb) { kb = kb2; b = p; }
            }
            return new Built(new BlockPos(fx, y, fz), deck, a, out.getOpposite(), b, out, done);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * [bridgefix] The survey (BridgeSurvey): a three-wide street carried over a real river as the town carries one, out from
     * the land at one end of the crossing along the square way nearest it; laid at once, for nothing. Null if the town would
     * not carry a street over it (no landing within its span).
     */
    @Nullable
    static Built survey(ServerLevel level, BridgeSurvey.Site site, net.minecraft.core.Direction d) {
        int[] a = site.landA();
        int h = floorNear(level, a[0], a[1]);
        if (h == CityPlan.NONE || h == CityPlan.WET) return null;
        List<long[]> cells = new ArrayList<>();
        boolean landed = false;
        for (int k = 1; k <= SPAN + 1; k++) {
            int x = a[0] + d.getStepX() * k, z = a[1] + d.getStepZ() * k;
            int f = CityPlan.floorNear(level, x, z, h, 2, 3);
            if (f == CityPlan.WET) {
                for (int c = -1; c <= 1; c++) cells.add(new long[]{ x + d.getClockWise().getStepX() * c, z + d.getClockWise().getStepZ() * c });
                continue;
            }
            landed = f != CityPlan.NONE && !cells.isEmpty();
            break;
        }
        if (!landed) return null;
        // As the town draws it (draw), but at the world's own coordinates and laid at once, for nothing.
        boolean alongX = d.getStepX() != 0;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE, mlo = Integer.MAX_VALUE, mhi = Integer.MIN_VALUE, waterY = Integer.MIN_VALUE;
        for (long[] cell : cells) {
            int x = (int) cell[0], z = (int) cell[1], major = alongX ? x : z, minor = alongX ? z : x;
            lo = Math.min(lo, major); hi = Math.max(hi, major); mlo = Math.min(mlo, minor); mhi = Math.max(mhi, minor);
            BridgeKit.Column col = BridgeKit.column(level, x, z);
            if (col != null && col.water()) waterY = Math.max(waterY, col.y());
        }
        if (waterY == Integer.MIN_VALUE) return null;
        int minor = (mlo + mhi) / 2, half = Math.max(2, (mhi - mlo + 1) / 2 + 1);
        BridgeKit.Shape sh = new BridgeKit.Shape(alongX, minor, lo, hi, waterY, BridgeKit.deckY(level, alongX, minor, lo, hi, waterY), half);
        BridgeKit.Plan plan = new BridgeKit.Plan("street/survey", sh, BridgeKit.PLANKS, BridgeKit.pieces(level, sh, BridgeKit.PLANKS, List.of()));
        BridgeKit.lay(level, null, plan, 1000000, true);
        List<BlockPos> deck = new ArrayList<>();
        for (int m = sh.w0() - 1; m <= sh.w1() + 1; m++) for (int c = -sh.half(); c <= sh.half(); c++) deck.add(sh.at(m, c, sh.deckY()));
        net.minecraft.core.Direction f = sh.forward();
        return decode(encode(sh.at(sh.w0() - 1, 0, sh.deckY()), f.getStepX(), f.getStepZ(), sh.deckY(), deck, true));
    }

    /** The floor a street stands on at a column (the top block under room to stand), for the survey. */
    private static int floorNear(ServerLevel level, int x, int z) {
        int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        return CityPlan.floorNear(level, x, z, top - 1, 2, 4);
    }

    /** The way a crossing runs from where it was carried from: toward its cells' middle, square. */
    private static int[] way(Villages.Village v, Crossing c) {
        double sx = 0, sz = 0;
        for (long[] cell : c.cells()) { sx += v.centre().getX() + cell[0]; sz += v.centre().getZ() + cell[1]; }
        sx = sx / c.cells().size() - c.from().getX();
        sz = sz / c.cells().size() - c.from().getZ();
        return Math.abs(sx) >= Math.abs(sz) ? new int[]{ sx >= 0 ? 1 : -1, 0 } : new int[]{ 0, sz >= 0 ? 1 : -1 };
    }

}
