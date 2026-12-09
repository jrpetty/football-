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

    /** The most water a crossing spans (a river's width, not a lake's). */
    static final int SPAN = 9;
    /** Deck laid at a visit. */
    private static final int AT_A_VISIT = 6;
    /** How often the crossings are worked out afresh (ticks). */
    private static final long EVERY = 2400L;
    /** Timber the stores keep for the builders before a plank goes in a deck. */
    private static final int KEEP = 48;

    /** A crossing: the deck's cells (x, z), the height it is laid at, and where it starts (for the news). */
    record Crossing(List<long[]> cells, int y, BlockPos from) {}

    private record Plan(long at, List<Crossing> crossings) {}

    private static final Map<UUID, Plan> PLANS = new ConcurrentHashMap<>();
    /** Deck cells laid, by town (the books and the tests). */
    private static final Map<UUID, Integer> LAID = new ConcurrentHashMap<>();

    public static void resetForTests() {
        PLANS.clear();
        LAID.clear();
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
                        if (Math.abs(x) > r || Math.abs(z) > r || !CityPlan.walkway(x, z) || n.has(x, z)) break;
                        int f = CityPlan.floorNear(level, heart.getX() + x, heart.getZ() + z, h, 2, 3);
                        if (f == CityPlan.WET) { wet.add(new long[]{ x, z }); continue; }
                        landed = f != CityPlan.NONE && !wet.isEmpty();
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
                                if (Math.abs(x) > r || Math.abs(z) > r || !CityPlan.walkway(x, z)) break;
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

    /**
     * The crossings laid, a few deck cells a visit, by a hand at the town's works: only once the town has lots passed over
     * for want of a street to them (CityPlan.wanting), the nearest crossing first.
     */
    public static void work(ServerLevel level, Villages.Village v, long now) {
        UUID id = v.id();
        if (!CityPlan.wanting(id)) return;
        List<Crossing> todo = plan(level, v, now);
        if (todo.isEmpty()) return;
        Crossing c = todo.get(0);
        int laid = 0;
        boolean all = true;
        for (long[] cell : c.cells()) {
            BlockPos at = new BlockPos(v.centre().getX() + (int) cell[0], c.y(), v.centre().getZ() + (int) cell[1]);
            if (!level.hasChunk(at.getX() >> 4, at.getZ() >> 4)) { all = false; continue; }
            BlockState there = level.getBlockState(at);
            if (!there.getFluidState().isEmpty() || there.isAir() || there.canBeReplaced()) {
                all = false;
                if (laid >= AT_A_VISIT) break;
                if (!TownBlocks.mayPlace(level, v, at, TownBlocks.Why.ROAD)) continue;
                if (!TownJobs.atWork(level, v, "streets", at, "laying a bridge over the water")) return;
                Block deck = deckOf(level, v);
                if (deck == null) return;                         // nothing in the stores to lay it in: it waits
                level.setBlockAndUpdate(at, deck.defaultBlockState());
                // The water over the deck's height (a bank lower than the water's top) cleared off it.
                for (int up = 1; up <= 2; up++) {
                    BlockPos o = at.above(up);
                    if (!level.getFluidState(o).isEmpty() && level.getBlockState(o).canBeReplaced()) level.setBlockAndUpdate(o, Blocks.AIR.defaultBlockState());
                }
                laid++;
                LAID.merge(id, 1, Integer::sum);
            }
        }
        if (laid > 0 || all) note(v, c, all);                          // [bridgefix] in the town's books, for the census
        if (all) {
            // The deck down: the walk goes over it now, and the next crossing is looked for.
            PLANS.remove(id);
            CityPlan.forget(id);
            Villages.tell(id, level.getDayTime() / 24000L, "the town laid a bridge over the water at " + c.from().getX() + ", " + c.from().getZ()
                + ": its street goes on to the far bank");
        }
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
        List<BlockPos> deck = new ArrayList<>();
        boolean landed = false;
        for (int k = 1; k <= SPAN + 1; k++) {
            int x = a[0] + d.getStepX() * k, z = a[1] + d.getStepZ() * k;
            int f = CityPlan.floorNear(level, x, z, h, 2, 3);
            if (f == CityPlan.WET) {
                for (int c = -1; c <= 1; c++) deck.add(new BlockPos(x + d.getClockWise().getStepX() * c, h, z + d.getClockWise().getStepZ() * c));
                continue;
            }
            landed = f != CityPlan.NONE && !deck.isEmpty();
            break;
        }
        if (!landed) return null;
        for (BlockPos at : deck) {
            BlockState there = level.getBlockState(at);
            if (!there.getFluidState().isEmpty() || there.isAir() || there.canBeReplaced()) {
                level.setBlockAndUpdate(at, Blocks.OAK_PLANKS.defaultBlockState());
                for (int up = 1; up <= 2; up++) {
                    BlockPos o = at.above(up);
                    if (!level.getFluidState(o).isEmpty() && level.getBlockState(o).canBeReplaced()) level.setBlockAndUpdate(o, Blocks.AIR.defaultBlockState());
                }
            }
        }
        return decode(encode(new BlockPos(a[0], h, a[1]), d.getStepX(), d.getStepZ(), h, deck, true));
    }

    /** The floor a street stands on at a column (the top block under room to stand), for the survey. */
    private static int floorNear(ServerLevel level, int x, int z) {
        int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        return CityPlan.floorNear(level, x, z, top - 1, 2, 4);
    }

    /** [bridgefix] A crossing begun (or finished) written in the town's notes. */
    private static void note(Villages.Village v, Crossing c, boolean done) {
        List<BlockPos> deck = new ArrayList<>();
        for (long[] cell : c.cells()) deck.add(new BlockPos(v.centre().getX() + (int) cell[0], c.y(), v.centre().getZ() + (int) cell[1]));
        int[] way = way(v, c);
        com.jrpetty.mcassistant.village.Ledger.note(v.id(), BUILT + c.from().getX() + "," + c.from().getZ(), encode(c.from(), way[0], way[1], c.y(), deck, done));
    }

    /** The way a crossing runs from where it was carried from: toward its cells' middle, square. */
    private static int[] way(Villages.Village v, Crossing c) {
        double sx = 0, sz = 0;
        for (long[] cell : c.cells()) { sx += v.centre().getX() + cell[0]; sz += v.centre().getZ() + cell[1]; }
        sx = sx / c.cells().size() - c.from().getX();
        sz = sz / c.cells().size() - c.from().getZ();
        return Math.abs(sx) >= Math.abs(sz) ? new int[]{ sx >= 0 ? 1 : -1, 0 } : new int[]{ 0, sz >= 0 ? 1 : -1 };
    }

    /** What a deck is laid in: the town's own planks while the stores keep the builders' timber, else cobblestone (taken). */
    private static Block deckOf(ServerLevel level, Villages.Village v) {
        String wood = Masonry.woodOf(level, v);
        Block planks = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(wood + "_planks"));
        if (planks == Blocks.AIR) planks = Blocks.OAK_PLANKS;
        if (Market.stock(level, v.id(), s -> s.is(ItemTags.PLANKS)) > KEEP && TownWork.take(level, v, s -> s.is(ItemTags.PLANKS), 1)) return planks;
        Item stone = Items.COBBLESTONE;
        if (Market.stock(level, v.id(), s -> s.is(stone)) > CityStreets.KEEP && TownWork.take(level, v, s -> s.is(stone), 1)) return Blocks.COBBLESTONE;
        return null;
    }
}
