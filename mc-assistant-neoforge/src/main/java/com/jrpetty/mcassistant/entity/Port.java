package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.CargoCraneBlock;
import com.jrpetty.mcassistant.item.HarbourItems;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * [harbour] The port: a town's harbour as it grows, tier by tier, each built by the town's hands out of its stores (the works,
 * TownJobs) and each opening bigger ships and more of the sea's trade.
 *
 * <ol>
 * <li><b>A fishing jetty</b>: a fisher's jetty off the bank, the fleet's boats moored along it (Waterfront, Fleet).</li>
 * <li><b>A wooden pier and a harbourmaster</b>: the harbour office on the bank and its pier into deep water (Harbours); the
 *     ships from over the sea call (ShipCalls).</li>
 * <li><b>A stone quay</b>, with a warehouse and a cargo crane, a timber wharf on pilings out to a deep-water berth (dredged
 *     to a ship's draught where the bottom is shallow) and a boatyard slip: the town may build and keep smacks, cutters and
 *     brigs, and send its trade by sea to other ports of this tier (Ships, Voyages).</li>
 * <li><b>A deep-water port</b>: the wharf run out for a merchantman, a second wharf and berth, the slip lengthened for the
 *     great ships, a customs house, a chandlery, and a lighthouse lens in the light (Harbours) whose beam sweeps the water at
 *     night.</li>
 * </ol>
 *
 * <p><b>The plan</b> of the third and fourth tiers is found once, beside the harbour (on whichever side of the pier has the
 * water and the bank for it, never across the foreign ships' lane): the wharves running out from the bank, the berths along
 * them, the slip beyond, the quay and the warehouse on the bank behind them. Nothing is set on a street, a building, the town
 * board or a villagers' village; nothing of the land is taken that is not the bank's own earth, sand and stone; water is only
 * ever dredged down from water, and the hold of every berth is open sea. A town with no room for it is told why.
 *
 * <p><b>The works</b>: a hand at the harbour's works lays the pieces a few at a time, each paid for out of the stores (stone,
 * planks, logs, fences, a lamp, chests, iron), or, where the stores have none, out of the upgrade's fund (a coin for four pieces),
 * which the treasury pays when the council votes the tier (it does once the town is big enough and can afford it) or a
 * player pays from the Harbour page. Each tier opens when its last piece is laid; the chronicle tells it.
 */
public final class Port {

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private Port() {}

    /** The tiers, in order. */
    public enum Tier {
        NONE("no harbour", ""), JETTY("a fishing jetty", "the fleet's boats moored off the bank"),
        PIER("a wooden pier", "a harbour office, a harbourmaster and a pier for the ships from over the sea"),
        QUAY("a stone quay", "a quay, a warehouse and a crane, a wharf with a deep-water berth and a boatyard slip"),
        PORT("a deep-water port", "two wharves, a berth for a merchantman, the great slip, a customs house, a chandlery and the lighthouse lens");

        public final String label, what;

        Tier(String label, String what) {
            this.label = label;
            this.what = what;
        }

        public String title() {
            return Character.toUpperCase(label.charAt(2)) + label.substring(3);
        }
    }

    static final String PLAN = "hb.plan", TIER = "hb.tier", FUND = "hb.fund", BUILDING = "hb.building", DONE = "hb.done", WHY = "hb.why",
        LOOKED = "hb.looked";
    /** The works the port is (TownJobs). */
    static final String WORKS = "harbour/port";
    /** Folk a town wants, and its age, for each tier's works. */
    static final int QUAY_FOLK = 20, PORT_FOLK = 36;
    /** The coin each tier asks of the treasury (or a player) up front: its fund for what the stores cannot give. */
    static final int QUAY_COST = 400, PORT_COST = 900;
    /** Pieces laid a visit, and the wharf deck's height over the water. */
    static final int STEPS = 10, DECK = 2;
    /** The wharves' reach out from the bank: the first berth (brig) and the second (merchantman). */
    static final int WHARF_QUAY = 30, WHARF_PORT = 39;

    // ================================================================== tiers

    /** The town's tier now. */
    public static Tier tier(@Nullable UUID village) {
        if (village == null) return Tier.NONE;
        String t = Ledger.note(village, TIER);
        if ("PORT".equals(t)) return Tier.PORT;
        if ("QUAY".equals(t)) return Tier.QUAY;
        if (Harbours.ready(village)) return Tier.PIER;
        if (Fleet.quayNote(village) != null || Harbours.shore(village) != null && Villages.builtStructure(village, Harbours.OFFICE) != null) return Tier.JETTY;
        return Tier.NONE;
    }

    /** The tier being built now (or null). */
    @Nullable
    public static Tier building(UUID village) {
        String b = Ledger.note(village, BUILDING);
        if (b == null || b.isEmpty()) return null;
        try {
            return Tier.valueOf(b);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The next tier, if there is one past this. */
    @Nullable
    public static Tier next(Tier t) {
        return t.ordinal() + 1 < Tier.values().length ? Tier.values()[t.ordinal() + 1] : null;
    }

    /** Why the town may not start this tier now ("" if it may). */
    public static String cannot(ServerLevel level, UUID village, Tier t) {
        Tier now = tier(village);
        if (t.ordinal() <= now.ordinal()) return "the town has it already";
        if (building(village) != null) return "the works on " + building(village).label + " are under way";
        if (t == Tier.JETTY || t == Tier.PIER) return "the town's fishers and its harbourmaster see to that themselves";
        if (now.ordinal() < t.ordinal() - 1) return "it wants " + Tier.values()[t.ordinal() - 1].label + " first";
        int folk = Villages.headcount(village);
        Villages.Age age = Villages.ageOf(village);
        if (t == Tier.QUAY && folk < QUAY_FOLK) return "a town of " + QUAY_FOLK + " (it is " + folk + ")";
        if (t == Tier.PORT && folk < PORT_FOLK) return "a town of " + PORT_FOLK + " (it is " + folk + ")";
        if (t == Tier.PORT && age.ordinal() < Villages.Age.IRON.ordinal()) return "the Iron Age";
        Layout l = layout(level, village);
        if (l == null) {
            String why = Ledger.note(village, WHY);
            return why == null || why.isEmpty() ? "no room on the shore for a quay and a wharf" : why;
        }
        if (t == Tier.PORT && !l.big) return "the water off the wharf is too narrow for a merchantman";
        // [harbour] Sized to the water: no quay where the channel takes no trading craft, no deep-water port where it takes no merchantman.
        int[] c = channel(village);
        if (c != null && t == Tier.QUAY && !Voyages.channelFits(village, ShipClass.CUTTER))
            return "the channel out is " + c[0] + " blocks across and " + c[1] + " deep: too small for any ship a quay is for";
        if (c != null && t == Tier.PORT && !Voyages.channelFits(village, ShipClass.MERCHANTMAN))
            return "the channel out is " + c[0] + " blocks across and " + c[1] + " deep: a merchantman wants " + (ShipClass.MERCHANTMAN.beam + 2) + " and " + (ShipClass.MERCHANTMAN.draught + 1);
        return "";
    }

    /** The coin a tier asks up front. */
    public static int cost(Tier t) {
        return t == Tier.PORT ? PORT_COST : t == Tier.QUAY ? QUAY_COST : 0;
    }

    /** Start a tier's works, its fund paid (by the treasury, or by a player: who). The words for the chronicle, or why not. */
    public static String fund(ServerLevel level, UUID village, Tier t, @Nullable String who, boolean fromTreasury) {
        String why = cannot(level, village, t);
        if (!why.isEmpty()) return why;
        if (fromTreasury) {
            if (Ledger.coins(village) < cost(t)) return "the treasury has " + Ledger.coins(village) + " of the " + cost(t) + " coin it wants";
            Ledger.takeCoins(village, cost(t));
        }
        Ledger.note(village, FUND, Integer.toString(fund(village) + cost(t)));
        Ledger.note(village, BUILDING, t.name());
        Ledger.note(village, DONE, "");
        long day = level.getDayTime() / 24000L;
        Villages.tell(village, day, "the works on " + t.label + " for the harbour were begun" + (who == null ? "" : ", " + who + " paying for them"));
        LOG.info("[MCA-HARBOUR] {}: works on {} begun ({})", Villages.name(village), t.name(), who == null ? "the treasury" : who);
        return "";
    }

    static int fund(UUID village) {
        return (int) Math.max(0, Harbours.parse(Ledger.note(village, FUND)));
    }

    // ================================================================== the layout

    /**
     * The port's plan beside the harbour: which side of the pier (sg: +1 or -1 across the lane), how far out across it the
     * first wharf stands (o), and whether the water takes a merchantman (big).
     */
    public record Layout(int sg, int o, boolean big, boolean slip) {
        String encode() { return sg + "," + o + "," + big + "," + slip; }

        @Nullable
        static Layout decode(@Nullable String s) {
            if (s == null || s.isEmpty() || s.startsWith("none")) return null;
            String[] p = s.split(",");
            try {
                return new Layout(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Boolean.parseBoolean(p[2]), Boolean.parseBoolean(p[3]));
            } catch (RuntimeException e) {
                return null;
            }
        }

        /** Across the lane, from the pier, for this many blocks past the first wharf's near edge. */
        int lat(int d) { return sg * (o + d); }
        /** The first wharf: across 0..2; its berth's middle at 8 (a merchantman's beam either side); the slip's middle at 20;
         *  the second wharf at 27..29 and its berth's middle at 33. */
        int wharfA(int i) { return lat(i); }
        int berthA() { return lat(8); }
        int slipMid() { return lat(20); }
        int wharfB(int i) { return lat(27 + i); }
        int berthB() { return lat(33); }
    }

    private static final Map<UUID, Layout> LAYOUTS = new java.util.concurrent.ConcurrentHashMap<>();

    public static void resetForTests() {
        LAYOUTS.clear();
    }

    /** The town's plan (found once and kept), or null if it has none (or no harbour). */
    @Nullable
    public static Layout layout(ServerLevel level, UUID village) {
        Layout l = LAYOUTS.get(village);
        if (l != null) return l;
        l = Layout.decode(Ledger.note(village, PLAN));
        if (l != null) {
            LAYOUTS.put(village, l);
            return l;
        }
        Harbours.Shore s = Harbours.shore(village);
        if (s == null) return null;
        long day = level.getDayTime() / 24000L;
        if (Harbours.parse(Ledger.note(village, LOOKED)) == day && Ledger.note(village, PLAN) != null) return null;
        Ledger.note(village, LOOKED, Long.toString(day));
        l = survey(level, village, s);
        if (l != null) {
            LAYOUTS.put(village, l);
            Ledger.note(village, PLAN, l.encode());
            LOG.info("[MCA-HARBOUR] {}: the port's plan: side {}, the wharf {} out across, {}", Villages.name(village), l.sg, l.o,
                l.big ? "deep water for a merchantman" : "brigs at most");
        }
        return l;
    }

    /** Tests: the plan looked for again now. */
    @Nullable
    public static Layout surveyForTests(ServerLevel level, UUID village) {
        LAYOUTS.remove(village);
        Ledger.forget(village, PLAN);
        Ledger.forget(village, LOOKED);
        return layout(level, village);
    }

    @Nullable
    static Layout survey(ServerLevel level, UUID village, Harbours.Shore s) {
        String why = "no room on the shore for a quay and a wharf";
        for (int sg : new int[]{ -1, 1 }) {
            for (int o = sg < 0 ? 5 : 10; o <= 30; o += 3) {
                String[] w = new String[1];
                Layout l = fits(level, village, s, sg, o, w);
                if (l != null) {
                    Ledger.note(village, WHY, "");
                    return l;
                }
                if (w[0] != null) why = w[0];
            }
        }
        Ledger.note(village, PLAN, "none");
        Ledger.note(village, WHY, why);
        return null;
    }

    @Nullable
    private static Layout fits(ServerLevel level, UUID village, Harbours.Shore s, int sg, int o, String[] why) {
        Layout l = new Layout(sg, o, false, false);
        // The first wharf: water under it all the way out (its pilings stand on the bottom).
        if (!water(level, s, 0, WHARF_QUAY, l.wharfA(0), l.wharfA(2), 1)) { why[0] = "the water off the bank is too narrow for a wharf"; return null; }
        // The first berth (a brig) and its way out to sea.
        if (!water(level, s, 3, WHARF_QUAY, l.lat(4), l.lat(11), 1)) { why[0] = "no berth alongside the wharf"; return null; }
        if (!water(level, s, WHARF_QUAY, WHARF_QUAY + 40, l.lat(4), l.lat(12), 2)) { why[0] = "no clear water out to sea from the berth"; return null; }
        // The warehouse on the bank behind the wharf.
        if (bankPlot(level, village, s, -10, -4, l.wharfA(-3), l.wharfA(5)) == null) { why[0] = "no dry ground on the bank for a warehouse"; return null; }
        boolean big = water(level, s, 3, WHARF_PORT, l.lat(4), l.lat(12), 1) && water(level, s, WHARF_PORT, WHARF_PORT + 40, l.lat(3), l.lat(13), 2)
            && water(level, s, 0, WHARF_PORT, l.wharfA(0), l.wharfA(2), 1) && water(level, s, 0, WHARF_QUAY + 30, l.lat(27), l.lat(36), 1);
        boolean slip = water(level, s, 0, WHARF_PORT - 3, l.lat(15), l.lat(25), 1) && water(level, s, WHARF_PORT - 3, WHARF_PORT + 30, l.lat(15), l.lat(25), 2);
        return new Layout(sg, o, big, slip);
    }

    /** Open water at the surface over this rectangle (k from..to out, lat a..b across), at least so deep where the hull goes? */
    static boolean water(ServerLevel level, Harbours.Shore s, int k0, int k1, int latA, int latB, int depth) {
        int lo = Math.min(latA, latB), hi = Math.max(latA, latB);
        for (int k = k0; k <= k1; k += (k1 - k0 > 12 ? 2 : 1)) {
            for (int lat = lo; lat <= hi; lat += (hi - lo > 6 ? 2 : 1)) {
                BlockPos p = s.at(k, lat, 0);
                if (!Arrived.here(level, p.getX() >> 4, p.getZ() >> 4)) return false;
                if (!level.getBlockState(p).is(Blocks.WATER) || !level.getBlockState(p.above()).isAir()) return false;
                for (int d = 1; d < depth; d++) if (!level.getBlockState(p.below(d)).is(Blocks.WATER)) return false;
            }
        }
        return true;
    }

    /** A dry plot on the bank (k from..to, back from the water's edge; lat a..b), clear of the town's buildings and streets: its ground height, or null. */
    @Nullable
    static Integer bankPlot(ServerLevel level, UUID village, Harbours.Shore s, int k0, int k1, int latA, int latB) {
        int lo = Math.min(latA, latB), hi = Math.max(latA, latB);
        Integer y0 = null;
        Villages.Village v = Villages.get(village);
        for (int k = k0; k <= k1; k++) {
            for (int lat = lo; lat <= hi; lat++) {
                BlockPos p = s.at(k, lat, 0);
                if (!Arrived.here(level, p.getX() >> 4, p.getZ() >> 4)) return null;
                BlockPos f = Divers.standable(level, p.getX(), p.getZ());
                if (f == null || f.getY() < s.surface || f.getY() > s.surface + DECK + 3) return null;
                if (y0 == null) y0 = f.getY();
                if (Math.abs(f.getY() - y0) > 3) return null;
                if (v != null && TownPlanStreet.on(v, p)) return null;
            }
        }
        BlockPos a = s.at((k0 + k1) / 2, (lo + hi) / 2, 0);
        int r = Math.max(k1 - k0, hi - lo) / 2 + 2;
        for (Ledger.Building b : Ledger.buildings(village)) {
            if (Math.abs(b.anchor().getX() - a.getX()) <= r + 5 && Math.abs(b.anchor().getZ() - a.getZ()) <= r + 5) return null;
        }
        for (BlockPos keep : new BlockPos[]{ s.office, s.light }) {
            if (keep != null && Math.abs(keep.getX() - a.getX()) <= r + 6 && Math.abs(keep.getZ() - a.getZ()) <= r + 6) return null;
        }
        BlockPos board = VillageBoards.boardOf(village);
        if (board != null && Math.abs(board.getX() - a.getX()) <= r + 2 && Math.abs(board.getZ() - a.getZ()) <= r + 2) return null;
        if (VanillaVillages.meets(level, a.getX() - r, a.getZ() - r, a.getX() + r, a.getZ() + r, VanillaVillages.MARGIN)) return null;
        return y0;
    }

    /** A street of the town's plan under this place? */
    static final class TownPlanStreet {
        static boolean on(Villages.Village v, BlockPos p) {
            int dx = p.getX() - v.centre().getX(), dz = p.getZ() - v.centre().getZ();
            return Math.abs(dx) <= com.jrpetty.mcassistant.village.TownPlan.reach() && Math.abs(dz) <= com.jrpetty.mcassistant.village.TownPlan.reach()
                && com.jrpetty.mcassistant.village.TownPlan.isStreet(dx, dz);
        }
    }

    // ================================================================== the berths, the slip, the crane

    /** A berth: where a ship lies (her origin and heading), how big a ship it takes, and the water's level there. */
    public record Berth(int index, BlockPos origin, Direction bow, ShipClass biggest, int surface, BlockPos gangway, BlockPos plank) {}

    /** The ship's origin for her to lie at a berth whose middle is at {@code mid} across, her bow to the shore, her transom at k. */
    static BlockPos berthOrigin(Harbours.Shore s, int mid, int k0) {
        return s.at(k0, mid, 0);
    }

    /** The berths the town has at its tier (none below the quay). */
    public static List<Berth> berths(ServerLevel level, UUID village) {
        List<Berth> out = new ArrayList<>();
        Tier t = tier(village);
        if (t.ordinal() < Tier.QUAY.ordinal()) return out;
        Harbours.Shore s = Harbours.shore(village);
        Layout l = layout(level, village);
        if (s == null || l == null) return out;
        ShipClass a = t == Tier.PORT && l.big ? ShipClass.MERCHANTMAN : ShipClass.BRIG;
        out.add(berth(s, l, 0, a, l.berthA(), l.lat(2)));
        if (t == Tier.PORT) out.add(berth(s, l, 1, ShipClass.BRIG, l.berthB(), l.wharfB(2)));
        return out;
    }

    /** One berth: a ship of the biggest kind it takes lies with her port side to the wharf's outer edge, her bow to the shore. */
    static Berth berth(Harbours.Shore s, Layout l, int index, ShipClass biggest, int mid, int wharfEdge) {
        Direction bow = s.out.getOpposite();
        // Her bow toward the shore: her transom out at k0, her bowsprit's end short of the bank.
        ShipDesign.Plan p = ShipDesign.of(biggest, net.minecraft.world.item.DyeColor.WHITE);
        int k0 = p.maxA + 1;
        // Her port side to the wharf: the gap of water between the wharf's edge and her hull, a beam's half from her middle.
        int midLat = wharfEdge + l.sg * (p.half + 2);
        BlockPos origin = s.at(k0, midLat, 0);
        int gk = k0 - p.gangway[0];
        BlockPos gang = new BlockPos(s.at(gk, wharfEdge, 0).getX(), s.surface + DECK + 1, s.at(gk, wharfEdge, 0).getZ());
        BlockPos plank = new BlockPos(s.at(gk, wharfEdge + l.sg, 0).getX(), s.surface + p.mainDeck, s.at(gk, wharfEdge + l.sg, 0).getZ());
        return new Berth(index, origin, bow, biggest, s.surface, gang, plank);
    }

    /** Where a ship of this kind lies at this berth (a smaller ship lies with her side to the same wharf, her bow as far in). */
    public static BlockPos originFor(Harbours.Shore s, Layout l, Berth b, ShipClass kind) {
        ShipDesign.Plan p = ShipDesign.of(kind, net.minecraft.world.item.DyeColor.WHITE);
        int wharfEdge = b.index() == 0 ? l.lat(2) : l.wharfB(2);
        int midLat = wharfEdge + l.sg * (p.half + 2);
        int k0 = p.maxA + 1;
        return s.at(k0, midLat, 0);
    }

    /** Her gangplank's place (in the gap between the wharf and her side, at her deck) and where one steps aboard on the wharf. */
    public static BlockPos[] gangway(Harbours.Shore s, Layout l, Berth b, ShipClass kind) {
        ShipDesign.Plan p = ShipDesign.of(kind, net.minecraft.world.item.DyeColor.WHITE);
        int wharfEdge = b.index() == 0 ? l.lat(2) : l.wharfB(2);
        int gk = p.maxA + 1 - p.gangway[0];
        BlockPos onWharf = s.at(gk, wharfEdge, 0).atY(s.surface + DECK + 1);
        BlockPos plank = s.at(gk, wharfEdge + l.sg, 0).atY(s.surface + Math.min(p.mainDeck, DECK + 1));
        return new BlockPos[]{ onWharf, plank };
    }

    /** The slip: a ship's origin there (her keel clear of the water on its cradle, her bow to the shore) and her heading. */
    @Nullable
    public static Berth slip(ServerLevel level, UUID village, ShipClass kind) {
        Harbours.Shore s = Harbours.shore(village);
        Layout l = layout(level, village);
        if (s == null || l == null || !l.slip || tier(village).ordinal() < Tier.QUAY.ordinal()) return null;
        ShipDesign.Plan p = ShipDesign.of(kind, net.minecraft.world.item.DyeColor.WHITE);
        int k0 = p.maxA + 1;
        BlockPos o = s.at(k0, l.slipMid(), 0).above(kind.draught + 1);
        return new Berth(9, o, s.out.getOpposite(), tier(village) == Tier.PORT && l.big ? ShipClass.MERCHANTMAN : ShipClass.BRIG,
            s.surface, o, o);
    }

    /** The crane's place on the first wharf, by the berth's hatch. */
    @Nullable
    public static BlockPos crane(ServerLevel level, UUID village) {
        Harbours.Shore s = Harbours.shore(village);
        Layout l = layout(level, village);
        if (s == null || l == null) return null;
        return s.at(19, l.lat(2), 0).atY(s.surface + DECK + 1);
    }

    /** Where the crane sets a load down on the wharf (and picks one up), beside its foot. */
    @Nullable
    public static BlockPos landing(ServerLevel level, UUID village) {
        Harbours.Shore s = Harbours.shore(village);
        Layout l = layout(level, village);
        if (s == null || l == null) return null;
        return s.at(19, l.lat(1), 0).atY(s.surface + DECK + 1);
    }

    /** The warehouse's chests (the town's stores: the cargo goes in and out of them), and its door. */
    public static List<BlockPos> warehouseChests(ServerLevel level, UUID village) {
        List<BlockPos> out = new ArrayList<>();
        Harbours.Shore s = Harbours.shore(village);
        Layout l = layout(level, village);
        if (s == null || l == null) return out;
        Integer y = groundAt(village);
        if (y == null) return out;
        for (int d = -2; d <= 4; d++) out.add(s.at(-9, l.lat(d), 0).atY(y + 1));
        return out;
    }

    @Nullable
    public static BlockPos warehouseDoor(ServerLevel level, UUID village) {
        Harbours.Shore s = Harbours.shore(village);
        Layout l = layout(level, village);
        Integer y = groundAt(village);
        if (s == null || l == null || y == null) return null;
        return s.at(-4, l.lat(1), 0).atY(y + 1);
    }

    /** The quay's height: the wharf's deck. */
    @Nullable
    static Integer groundAt(UUID village) {
        Harbours.Shore s = Harbours.shore(village);
        return s == null ? null : s.surface + DECK;
    }

    // ================================================================== the works

    enum Cost { NONE, STONE, PLANK, LOG, FENCE, LIGHT, CHEST, BARREL, GLASS, IRON, WOOL, LAMP, CRANE, DREDGE }

    /** One piece of the works: where, what, what it costs, and whether it is a column (laid down to the bottom whole). */
    record Piece(BlockPos pos, BlockState state, Cost cost, boolean column) {}

    /** The pieces of a tier, in the order they are laid. */
    static List<Piece> pieces(ServerLevel level, UUID village, Tier t) {
        return pieces(level, village, t, false);
    }

    /** The same; [harbour5] {@code books}: as the books reckon them while the ground is asleep (nothing of the world read: the
     *  dredging, which costs nothing and reads the bottom, is left for when the ground is back). */
    static List<Piece> pieces(ServerLevel level, UUID village, Tier t, boolean books) {
        List<Piece> out = new ArrayList<>();
        Harbours.Shore s = Harbours.shore(village);
        Layout l = layout(level, village);
        if (s == null || l == null) return out;
        int q = s.surface + DECK;
        if (t == Tier.QUAY) {
            quay(level, village, s, l, q, out);
            wharf(s, l, q, l.wharfA(0), l.sg, WHARF_QUAY, out);
            if (!books) dredge(level, s, 4, WHARF_QUAY, l.lat(4), l.lat(11), ShipClass.BRIG.draught, out);
            warehouse(s, l, q, out);
            out.add(new Piece(crane(level, village), HarbourItems.CARGO_CRANE.get().defaultBlockState()
                .setValue(CargoCraneBlock.FACING, l.sg > 0 ? s.side() : s.side().getOpposite()), Cost.CRANE, false));
            if (l.slip) slipway(level, s, l, q, ShipClass.BRIG, out);
            nets(s, l, q, out);
        } else if (t == Tier.PORT) {
            wharf(s, l, q, l.wharfA(0), l.sg, WHARF_PORT, out);
            if (l.big && !books) dredge(level, s, 4, WHARF_PORT, l.lat(4), l.lat(12), ShipClass.MERCHANTMAN.draught, out);
            wharf(s, l, q, l.wharfB(0), l.sg, WHARF_QUAY, out);
            if (!books) dredge(level, s, 4, WHARF_QUAY, l.lat(30), l.lat(36), ShipClass.BRIG.draught, out);
            if (l.slip) slipway(level, s, l, q, ShipClass.MERCHANTMAN, out);
            house(s, l, q, l.lat(9), -12, true, out);
            house(s, l, q, l.lat(-8), -12, false, out);
        }
        // One piece a place: where two parts meet (the quay's edge under the wharf's root, a rack on the quay), the later wins.
        java.util.Set<BlockPos> seen = new java.util.HashSet<>();
        List<Piece> once = new ArrayList<>();
        for (int i = out.size() - 1; i >= 0; i--) if (seen.add(out.get(i).pos())) once.add(out.get(i));
        java.util.Collections.reverse(once);
        return once;
    }

    private static BlockState st(Block b) {
        return b.defaultBlockState();
    }

    private static BlockState log(Block b, Direction.Axis a) {
        return b.defaultBlockState().setValue(RotatedPillarBlock.AXIS, a);
    }

    private static Direction.Axis alongK(Harbours.Shore s) {
        return s.out.getAxis();
    }

    private static Direction.Axis acrossK(Harbours.Shore s) {
        return s.side().getAxis();
    }

    /** The stone quay along the bank between the pier's side and the slip: a deck of stone at the wharf's height, its face down to the bottom. */
    static void quay(ServerLevel level, UUID village, Harbours.Shore s, Layout l, int q, List<Piece> out) {
        Villages.Village v = Villages.get(village);
        for (int d = -1; d <= 14; d++) {
            int lat = l.lat(d);
            if (Math.abs(lat) <= 6) continue;                                  // the pier, its fleet and the office's front
            for (int k = -3; k <= 0; k++) {
                BlockPos p = s.at(k, lat, 0).atY(q);
                if (v != null && k < 0 && TownPlanStreet.on(v, p)) continue;
                out.add(new Piece(p, st(k == 0 ? Blocks.STONE_BRICKS : (d + k) % 5 == 0 ? Blocks.CRACKED_STONE_BRICKS : Blocks.STONE_BRICKS),
                    Cost.STONE, true));
                for (int h = 1; h <= 3; h++) out.add(new Piece(p.above(h), Blocks.AIR.defaultBlockState(), Cost.NONE, false));
            }
            if (d % 4 == 0) out.add(new Piece(s.at(0, lat, 0).atY(q + 1), st(Blocks.STONE_BRICK_WALL), Cost.STONE, false));
            if (d % 8 == 2) {
                out.add(new Piece(s.at(-3, lat, 0).atY(q + 1), st(Blocks.DARK_OAK_FENCE), Cost.FENCE, false));
                out.add(new Piece(s.at(-3, lat, 0).atY(q + 2), st(Blocks.LANTERN), Cost.LIGHT, false));
            }
        }
    }

    /** A timber wharf on pilings: three across from {@code near} away from the pier, {@code len} out from the bank. */
    static void wharf(Harbours.Shore s, Layout l, int q, int near, int sg, int len, List<Piece> out) {
        for (int k = 0; k < len; k++) {
            for (int i = 0; i <= 2; i++) {
                int lat = near + sg * i;
                BlockPos p = s.at(k, lat, 0).atY(q);
                if (k % 3 == 0 && i != 1) out.add(new Piece(p.below(), log(Blocks.SPRUCE_LOG, Direction.Axis.Y), Cost.LOG, true));
                BlockState deck = i == 1 ? st(Blocks.SPRUCE_PLANKS) : log(Blocks.STRIPPED_SPRUCE_LOG, alongK(s));
                out.add(new Piece(p, deck, i == 1 ? Cost.PLANK : Cost.LOG, false));
            }
            int outer = near + sg * 2, inner = near;
            BlockPos o = s.at(k, outer, 0).atY(q + 1), in = s.at(k, inner, 0).atY(q + 1);
            if (k % 6 == 3) out.add(new Piece(o, st(Blocks.DARK_OAK_FENCE), Cost.FENCE, false));                 // a mooring post
            if (k % 8 == 6) {
                out.add(new Piece(in, st(Blocks.SPRUCE_FENCE), Cost.FENCE, false));
                out.add(new Piece(in.above(), st(Blocks.SPRUCE_FENCE), Cost.FENCE, false));
                out.add(new Piece(in.above(2), Blocks.LANTERN.defaultBlockState(), Cost.LIGHT, false));
            }
        }
        // At the end: a lamp post on each corner and a coil of rope on a cask.
        out.add(new Piece(s.at(len - 1, near + sg * 2, 0).atY(q + 1), st(Blocks.SPRUCE_FENCE), Cost.FENCE, false));
        out.add(new Piece(s.at(len - 1, near + sg * 2, 0).atY(q + 2), Blocks.LANTERN.defaultBlockState(), Cost.LIGHT, false));
        out.add(new Piece(s.at(len - 1, near, 0).atY(q + 1), Blocks.BARREL.defaultBlockState(), Cost.BARREL, false));
    }

    /** The bottom dug down where a hull goes, so a ship of this draught floats there: only water under water, never the bank. */
    static void dredge(ServerLevel level, Harbours.Shore s, int k0, int k1, int latA, int latB, int draught, List<Piece> out) {
        int lo = Math.min(latA, latB), hi = Math.max(latA, latB);
        for (int k = k0; k <= k1; k++) {
            for (int lat = lo; lat <= hi; lat++) {
                BlockPos top = s.at(k, lat, 0);
                if (!Arrived.here(level, top.getX() >> 4, top.getZ() >> 4) || !level.getBlockState(top).is(Blocks.WATER)) continue;
                for (int d = 1; d < draught + 1; d++) {
                    BlockPos p = top.below(d);
                    BlockState b = level.getBlockState(p);
                    if (b.is(Blocks.WATER)) continue;
                    if (b.is(Blocks.BEDROCK) || b.hasBlockEntity()) break;
                    out.add(new Piece(p, Blocks.WATER.defaultBlockState(), Cost.DREDGE, false));
                }
            }
        }
    }

    /** The warehouse: stone below, timber above, its wide doors to the quay, the town's chests along its back wall. */
    static void warehouse(Harbours.Shore s, Layout l, int q, List<Piece> out) {
        int k0 = -10, k1 = -4, d0 = -3, d1 = 5;
        Direction toWater = s.out;
        for (int k = k0; k <= k1; k++) {
            for (int d = d0; d <= d1; d++) {
                BlockPos f = s.at(k, l.lat(d), 0).atY(q);
                boolean wall = k == k0 || k == k1 || d == d0 || d == d1;
                boolean corner = (k == k0 || k == k1) && (d == d0 || d == d1);
                out.add(new Piece(f, st(Blocks.COBBLESTONE), Cost.STONE, true));
                for (int h = 1; h <= 8; h++) {
                    BlockPos p = f.above(h);
                    BlockState b = Blocks.AIR.defaultBlockState();
                    Cost c = Cost.NONE;
                    if (wall) {
                        boolean door = k == k1 && d >= 0 && d <= 2 && h <= 3;
                        boolean loft = k == k1 && d == 1 && (h == 5 || h == 6);
                        if (corner) { b = log(Blocks.DARK_OAK_LOG, Direction.Axis.Y); c = Cost.LOG; }
                        else if (door || loft) { b = Blocks.AIR.defaultBlockState(); }
                        else if (h <= 3) {
                            boolean window = h == 2 && (d == d0 || d == d1) && (k == -7);
                            b = window ? st(Blocks.GLASS_PANE) : st(Blocks.STONE_BRICKS);
                            c = window ? Cost.GLASS : Cost.STONE;
                        } else if (h == 4) { b = log(Blocks.DARK_OAK_LOG, k == k0 || k == k1 ? acrossK(s) : alongK(s)); c = Cost.LOG; }
                        else if (h <= 6) {
                            boolean window = h == 5 && (k == k0 || k == k1) && (d == -1 || d == 3);
                            b = window ? st(Blocks.GLASS_PANE) : (k + d + h) % 4 == 0 ? log(Blocks.DARK_OAK_LOG, Direction.Axis.Y) : st(Blocks.SPRUCE_PLANKS);
                            c = window ? Cost.GLASS : Cost.PLANK;
                        } else continue;
                    } else if (h == 4) {
                        boolean hatch = d == 1 && k == -6;
                        b = hatch ? Blocks.AIR.defaultBlockState() : st(Blocks.SPRUCE_PLANKS);
                        c = hatch ? Cost.NONE : Cost.PLANK;
                    } else if (h > 6) continue;
                    out.add(new Piece(p, b, c, false));
                }
            }
        }
        // The roof: a gable of dark oak along the bank, its ridge over the middle.
        int mid = (d0 + d1) / 2;
        for (int k = k0 - 1; k <= k1 + 1; k++) {
            for (int d = d0 - 1; d <= d1 + 1; d++) {
                int rise = (d1 - d0) / 2 + 1 - Math.abs(d - mid);
                if (rise < 0) continue;
                int h = 7 + rise;
                BlockPos p = s.at(k, l.lat(d), 0).atY(q + h);
                BlockState b;
                if (d == mid) b = st(Blocks.DARK_OAK_PLANKS);
                else {
                    Direction up = (d < mid) == (l.sg > 0) ? s.side() : s.side().getOpposite();
                    b = Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, up);
                }
                out.add(new Piece(p, b, Cost.PLANK, false));
                if ((k == k0 || k == k1) && d > d0 && d < d1 && rise > 0) {
                    for (int hh = 7; hh < h; hh++) out.add(new Piece(s.at(k, l.lat(d), 0).atY(q + hh), st(Blocks.SPRUCE_PLANKS), Cost.PLANK, false));
                }
            }
        }
        // Inside: the town's chests along the back, casks and crates, a lamp; the hoist beam over the loft door.
        for (int d = -2; d <= 4; d++) {
            BlockPos c = s.at(-9, l.lat(d), 0).atY(q + 1);
            out.add(new Piece(c, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, toWater), Cost.CHEST, false));
        }
        for (int d : new int[]{ -2, 4 }) {
            out.add(new Piece(s.at(-6, l.lat(d), 0).atY(q + 1), st(Blocks.BARREL), Cost.BARREL, false));
            out.add(new Piece(s.at(-5, l.lat(d), 0).atY(q + 1), st(Blocks.BARREL), Cost.BARREL, false));
        }
        out.add(new Piece(s.at(-7, l.lat(1), 0).atY(q + 3), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), Cost.LIGHT, false));
        BlockPos beam = s.at(-3, l.lat(1), 0).atY(q + 7);
        out.add(new Piece(beam, log(Blocks.DARK_OAK_LOG, alongK(s)), Cost.LOG, false));
        out.add(new Piece(beam.below(), st(Blocks.CHAIN), Cost.IRON, false));
    }

    /** Fishing nets drying on racks on the quay, by the pier's side. */
    static void nets(Harbours.Shore s, Layout l, int q, List<Piece> out) {
        for (int d = 6; d <= 8; d++) {
            for (int k : new int[]{ -2, -1 }) {
                BlockPos p = s.at(k, l.lat(d), 0).atY(q + 1);
                out.add(new Piece(p, st(Blocks.SPRUCE_FENCE), Cost.FENCE, false));
                out.add(new Piece(p.above(), st(d == -3 ? Blocks.BROWN_CARPET : Blocks.GRAY_CARPET), Cost.WOOL, false));
            }
        }
    }

    /**
     * The slip: a timber cradle on pilings out over the water, wide as the ship's keel blocks, its deck stepping down toward
     * the sea so the hull rides down it at her launch; the keel blocks the ship is built on along its middle.
     */
    static void slipway(ServerLevel level, Harbours.Shore s, Layout l, int q, ShipClass biggest, List<Piece> out) {
        ShipDesign.Plan p = ShipDesign.of(biggest, net.minecraft.world.item.DyeColor.WHITE);
        int k0 = p.maxA + 1;                                  // her transom
        int lift = biggest.draught + 1;                       // her origin over the water
        int keel = s.surface + lift + p.bottom - 2;           // the top of the keel blocks under her keel
        for (int k = -2; k <= k0 + 2; k++) {
            for (int i = -2; i <= 2; i++) {
                BlockPos at = s.at(k, l.slipMid() + l.sg * i, 0);
                // The ways: the deck under her steps down toward the sea, a block for every six out.
                int deck = s.surface;
                if (Math.abs(i) <= 1) {
                    out.add(new Piece(at.atY(deck), i == 0 ? log(Blocks.STRIPPED_SPRUCE_LOG, alongK(s)) : st(Blocks.SPRUCE_PLANKS),
                        i == 0 ? Cost.LOG : Cost.PLANK, true));
                    if (i == 0 && k > 0 && k < k0 && k % 2 == 0) {
                        for (int y = deck + 1; y <= keel; y++) out.add(new Piece(at.atY(y), log(Blocks.STRIPPED_OAK_LOG, Direction.Axis.Y), Cost.LOG, false));
                    }
                } else if (k % 3 == 0) {
                    out.add(new Piece(at.atY(s.surface), log(Blocks.SPRUCE_LOG, Direction.Axis.Y), Cost.LOG, true));
                }
            }
        }
        // The shipwright's shed at its head on the bank: posts, a roof, a bench, logs put by.
        for (int k = -9; k <= -4; k++) {
            for (int i = -3; i <= 3; i++) {
                BlockPos f = s.at(k, l.slipMid() + l.sg * i, 0).atY(q);
                out.add(new Piece(f, st(Blocks.SPRUCE_PLANKS), Cost.PLANK, true));
                boolean post = (k == -9 || k == -4) && Math.abs(i) == 3;
                for (int h = 1; h <= 3; h++) out.add(new Piece(f.above(h), post ? log(Blocks.SPRUCE_LOG, Direction.Axis.Y) : Blocks.AIR.defaultBlockState(),
                    post ? Cost.LOG : Cost.NONE, false));
                out.add(new Piece(f.above(4), Math.abs(i) == 3 ? st(Blocks.SPRUCE_SLAB) : st(Blocks.SPRUCE_PLANKS), Cost.PLANK, false));
                if (Math.abs(i) < 3) out.add(new Piece(f.above(5), Math.abs(i) == 0 ? st(Blocks.SPRUCE_PLANKS)
                    : Blocks.SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM), Cost.PLANK, false));
            }
        }
        out.add(new Piece(s.at(-8, l.slipMid() - l.sg * 2, 0).atY(q + 1), st(Blocks.CRAFTING_TABLE), Cost.PLANK, false));
        out.add(new Piece(s.at(-8, l.slipMid() - l.sg, 0).atY(q + 1), st(Blocks.STONECUTTER), Cost.STONE, false));
        out.add(new Piece(s.at(-8, l.slipMid() + l.sg * 2, 0).atY(q + 1), Blocks.CHEST.defaultBlockState(), Cost.CHEST, false));
        for (int i = -2; i <= 2; i++) out.add(new Piece(s.at(-6, l.slipMid() + l.sg * i, 0).atY(q + 1), log(Blocks.SPRUCE_LOG, acrossK(s)), Cost.LOG, false));
        out.add(new Piece(s.at(-6, l.slipMid(), 0).atY(q + 3), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), Cost.LIGHT, false));
    }

    /** A house on the bank: the customs house (stone, a flag over its door) or the chandlery (timber, casks of rope and lamps). */
    static void house(Harbours.Shore s, Layout l, int q, int midLat, int kBack, boolean customs, List<Piece> out) {
        int k0 = kBack, k1 = kBack + 6;
        for (int k = k0; k <= k1; k++) {
            for (int i = -3; i <= 3; i++) {
                BlockPos f = s.at(k, midLat + l.sg * i, 0).atY(q);
                boolean wall = k == k0 || k == k1 || Math.abs(i) == 3;
                boolean corner = (k == k0 || k == k1) && Math.abs(i) == 3;
                out.add(new Piece(f, st(customs ? Blocks.STONE_BRICKS : Blocks.COBBLESTONE), Cost.STONE, true));
                for (int h = 1; h <= 6; h++) {
                    BlockPos p = f.above(h);
                    BlockState b = Blocks.AIR.defaultBlockState();
                    Cost c = Cost.NONE;
                    if (wall) {
                        boolean door = k == k1 && i == 0 && h <= 2;
                        boolean window = (h == 2 || h == 5) && !corner && (i == -1 || i == 1 || k == k0 + 3);
                        if (corner) { b = customs ? st(Blocks.CHISELED_STONE_BRICKS) : log(Blocks.SPRUCE_LOG, Direction.Axis.Y); c = customs ? Cost.STONE : Cost.LOG; }
                        else if (door) b = Blocks.AIR.defaultBlockState();
                        else if (window) { b = st(Blocks.GLASS_PANE); c = Cost.GLASS; }
                        else if (h == 4) { b = customs ? st(Blocks.SMOOTH_STONE) : log(Blocks.STRIPPED_SPRUCE_LOG, acrossK(s)); c = customs ? Cost.STONE : Cost.LOG; }
                        else { b = customs ? (h < 4 ? st(Blocks.STONE_BRICKS) : st(Blocks.WHITE_TERRACOTTA)) : st(Blocks.SPRUCE_PLANKS); c = customs && h < 4 ? Cost.STONE : Cost.PLANK; }
                    } else if (h == 4) { b = st(Blocks.SPRUCE_PLANKS); c = Cost.PLANK; }
                    out.add(new Piece(p, b, c, false));
                }
                // A hipped roof of stairs.
                int rise = Math.min(Math.min(k - k0, k1 - k), 3 - Math.abs(i));
                BlockPos r = f.above(7 + Math.max(0, rise));
                out.add(new Piece(r, customs ? st(Blocks.DEEPSLATE_TILES) : st(Blocks.DARK_OAK_PLANKS), Cost.STONE, false));
            }
        }
        BlockPos door = s.at(k1 + 1, midLat, 0).atY(q + 3);
        if (customs) {
            out.add(new Piece(s.at(k1, midLat + l.sg * 2, 0).atY(q + 7), st(Blocks.SPRUCE_FENCE), Cost.FENCE, false));
            out.add(new Piece(s.at(k1, midLat + l.sg * 2, 0).atY(q + 8), st(Blocks.SPRUCE_FENCE), Cost.FENCE, false));
            out.add(new Piece(s.at(k1, midLat + l.sg * 2, 0).atY(q + 9), st(Blocks.SPRUCE_FENCE), Cost.FENCE, false));
            out.add(new Piece(s.at(k0 + 1, midLat - l.sg, 0).atY(q + 1), Blocks.LECTERN.defaultBlockState(), Cost.PLANK, false));
            out.add(new Piece(s.at(k0 + 1, midLat + l.sg, 0).atY(q + 1), Blocks.CHEST.defaultBlockState(), Cost.CHEST, false));
        } else {
            for (int i = -2; i <= 2; i += 2) out.add(new Piece(s.at(k0 + 1, midLat + l.sg * i, 0).atY(q + 1), st(Blocks.BARREL), Cost.BARREL, false));
            out.add(new Piece(s.at(k0 + 1, midLat - l.sg, 0).atY(q + 1), st(Blocks.ANVIL), Cost.IRON, false));
            out.add(new Piece(s.at(k1 + 1, midLat + l.sg * 2, 0).atY(q + 1), st(Blocks.BARREL), Cost.BARREL, false));
        }
        out.add(new Piece(door, Blocks.LANTERN.defaultBlockState(), Cost.LIGHT, false));
    }

    /** Has this piece still to be laid? */
    static boolean missing(ServerLevel level, Piece p) {
        BlockState now = level.getBlockState(p.pos());
        if (p.cost() == Cost.DREDGE) return !now.is(Blocks.WATER);
        if (p.state().isAir()) return !now.isAir() && (now.canBeReplaced() || natural(now));
        return now.getBlock() != p.state().getBlock();
    }

    /** The bank's own stuff, that the works may dig away: earth, sand, gravel, stone, plants, snow. */
    static boolean natural(BlockState b) {
        return b.is(BlockTags.DIRT) || b.is(BlockTags.SAND) || b.is(Blocks.GRAVEL) || b.is(BlockTags.BASE_STONE_OVERWORLD)
            || b.is(BlockTags.REPLACEABLE) || b.is(BlockTags.FLOWERS) || b.is(Blocks.CLAY) || b.is(BlockTags.SNOW) || b.is(Blocks.SANDSTONE)
            || b.is(BlockTags.LEAVES) || b.is(Blocks.SUGAR_CANE) || b.is(Blocks.MUD);
    }

    /** May this place take the piece: open water, air, or the bank's own stuff (never a player's or the town's building)? */
    static boolean free(ServerLevel level, Piece p) {
        BlockState now = level.getBlockState(p.pos());
        return now.isAir() || now.is(Blocks.WATER) || now.canBeReplaced() || natural(now) || now.getBlock() == p.state().getBlock()
            || now.is(Blocks.SEAGRASS) || now.is(Blocks.KELP) || now.is(Blocks.KELP_PLANT) || now.is(Blocks.TALL_SEAGRASS);
    }

    /** Pay for a piece: out of the stores, else out of the fund (a coin a piece). */
    /** Tests and the stage only: the scaffold set up at once, its pieces not paid for (never in play). */
    private static boolean scaffold;
    /** [harbour5] Paying in the books (the town asleep): each piece's makings kept on the works' account (HarbourBooks), thing by thing. */
    private static boolean books;

    static boolean pay(ServerLevel level, Villages.Village v, Piece p, int n) {
        if (scaffold) return true;
        Predicate<ItemStack> what = switch (p.cost()) {
            case STONE -> st -> st.is(Items.STONE_BRICKS) || st.is(Items.COBBLESTONE) || st.is(Items.STONE);
            case PLANK -> st -> st.is(ItemTags.PLANKS);
            case LOG -> st -> st.is(ItemTags.LOGS);
            case FENCE -> st -> st.is(ItemTags.WOODEN_FENCES) || st.is(ItemTags.PLANKS);
            case LIGHT -> st -> st.is(Items.LANTERN) || st.is(Items.TORCH);
            case CHEST -> st -> st.is(Items.CHEST);
            case BARREL -> st -> st.is(Items.BARREL);
            case GLASS -> st -> st.is(Items.GLASS_PANE) || st.is(Items.GLASS);
            case IRON -> st -> st.is(Items.IRON_INGOT) || st.is(Items.IRON_NUGGET);
            case WOOL -> st -> st.is(ItemTags.WOOL) || st.is(ItemTags.WOOL_CARPETS);
            case LAMP, CRANE -> st -> st.is(Items.IRON_INGOT);
            default -> null;
        };
        if (what == null) return true;
        // [harbour] Out of the stores, else bought out of another town's stores with the works' fund; never made of coin.
        Item shown = switch (p.cost()) {
            case STONE -> Items.COBBLESTONE;
            case PLANK -> Items.OAK_PLANKS;
            case LOG -> Items.OAK_LOG;
            case FENCE -> Items.OAK_FENCE;
            case LIGHT -> Items.LANTERN;
            case CHEST -> Items.CHEST;
            case BARREL -> Items.BARREL;
            case GLASS -> Items.GLASS;
            case WOOL -> Items.WHITE_WOOL;
            default -> Items.IRON_INGOT;
        };
        int k = p.cost() == Cost.CRANE ? n * 8 : p.cost() == Cost.LAMP ? n * 4 : n;      // a crane's iron, a lamp's
        UUID id = v.id();
        // [fix78] A rail out of the fences put by first, and only then out of planks (whichever lay nearer went before: the
        // planks for the deck went into its rails with the fences lying by them).
        Predicate<ItemStack> fences = st -> st.is(ItemTags.WOODEN_FENCES);
        if (books) {
            // [harbour5] Asleep: paid for as awake (the stores, else bought of another town's with the fund), and kept on the works'
            // account by what it was, till the piece is laid when the ground is back.
            Item got = p.cost() == Cost.FENCE ? HarbourBooks.takeKind(level, v, fences, k) : null;
            if (got == null) got = Fleets.makingsKind(level, v, what, shown, k, () -> fund(id), f -> Ledger.note(id, FUND, Integer.toString(Math.max(0, f))));
            if (got == null) return false;
            HarbourBooks.add(id, HarbourBooks.PORT, got, k);
            return true;
        }
        // [harbour5] What was paid for in the books goes first; the rest as ever.
        Map<Item, Integer> drawn = HarbourBooks.draw(id, HarbourBooks.PORT, what, k);
        int had = HarbourBooks.count(drawn);
        if (had >= k) return true;
        if (p.cost() == Cost.FENCE && TownWork.take(level, v, fences, k - had)) return true;
        if (Fleets.makings(level, v, what, shown, k - had, () -> fund(id), f -> Ledger.note(id, FUND, Integer.toString(Math.max(0, f))))) return true;
        HarbourBooks.giveBack(id, HarbourBooks.PORT, drawn);
        return false;
    }

    /** Lay one piece (paid for). False if it could not be paid for. */
    static boolean lay(ServerLevel level, Villages.Village v, Piece p) {
        if (p.column()) {
            List<BlockPos> col = new ArrayList<>();
            col.add(p.pos());
            for (BlockPos b = p.pos().below(); b.getY() >= level.getMinBuildHeight() && col.size() < 24; b = b.below()) {
                BlockState st = level.getBlockState(b);
                if (!(st.isAir() || st.canBeReplaced() || !st.getFluidState().isEmpty() && !st.isSolid())) break;
                col.add(b);
            }
            if (!pay(level, v, p, col.size())) return false;
            for (int i = col.size() - 1; i >= 0; i--) level.setBlock(col.get(i), p.state(), Block.UPDATE_ALL);
        } else {
            if (!pay(level, v, p, 1)) return false;
            BlockState st = p.state();
            if (st.hasProperty(BlockStateProperties.WATERLOGGED)) st = st.setValue(BlockStateProperties.WATERLOGGED, level.getBlockState(p.pos()).is(Blocks.WATER));
            level.setBlock(p.pos(), st, p.cost() == Cost.DREDGE ? Block.UPDATE_CLIENTS : Block.UPDATE_ALL);
            if (p.state().is(Blocks.CHEST)) ZoneChests.mark(level, p.pos());
        }
        level.playSound(null, p.pos(), p.cost() == Cost.STONE ? SoundEvents.STONE_PLACE : p.cost() == Cost.DREDGE ? SoundEvents.BUCKET_FILL
            : SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.6F, 0.9F);
        return true;
    }

    // ================================================================== [harbour] the channel

    static final String CHANNEL = "hb.chan";

    /**
     * The harbour's channel, as last measured: {narrowest width of water two deep across it, shallowest depth down its middle}
     * from off the berths out to open water (a hundred and twenty blocks); null if it has not been measured.
     */
    @Nullable
    public static int[] channel(@Nullable UUID village) {
        if (village == null) return null;
        String n = Ledger.note(village, CHANNEL);
        if (n == null || n.isEmpty()) return null;
        String[] p = n.split(",");
        try {
            return new int[]{ Integer.parseInt(p[0]), Integer.parseInt(p[1]) };
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Measure the channel now (its ground loaded), and keep it: re-measured every few days as the town is visited. */
    static void measure(ServerLevel level, UUID village, Harbours.Shore s) {
        Layout l = layout(level, village);
        int lat0 = l != null ? l.berthA() : 0;
        int narrow = 99, shallow = 99;
        for (int k = 24; k <= 140; k += 6) {
            BlockPos mid = s.at(k, lat0, 0);
            if (!Arrived.at(level, mid)) return;                                    // not all there to measure: another time
            int d = depth(level, mid);
            if (d == 0) break;                                                   // past the end of the water out this way: the open sea is behind
            shallow = Math.min(shallow, d);
            int w = 1;
            for (int sg = -1; sg <= 1; sg += 2) {
                for (int q = 1; q <= 40; q++) {
                    BlockPos p = s.at(k, lat0 + sg * q, 0);
                    if (!Arrived.at(level, p) || depth(level, p) < 2) break;
                    w++;
                }
            }
            narrow = Math.min(narrow, w);
        }
        if (narrow == 99) return;
        Ledger.note(village, CHANNEL, narrow + "," + shallow + "," + (level.getDayTime() / 24000L));
    }

    /** Water under the surface here: how many blocks deep (0: none). */
    static int depth(ServerLevel level, BlockPos surfaceAt) {
        int n = 0;
        for (BlockPos p = surfaceAt; n < 12 && level.getFluidState(p).isSource(); p = p.below()) n++;
        return n;
    }

    /** Tests: the council's vote on the next tier now: "" if it voted it (the works begun), else why not. */
    public static String voteForTests(ServerLevel level, Villages.Village v) {
        Tier n = next(tier(v.id()));
        if (n == null) return "no tier past this";
        String why = cannot(level, v.id(), n);
        if (!why.isEmpty()) return why;
        if (Ledger.coins(v.id()) < cost(n) + 150) return "the treasury cannot spare it";
        return fund(level, v.id(), n, null, true);
    }

    /** Tests: the channel set as if measured. */
    public static void channelForTests(UUID village, int width, int depth) {
        Ledger.note(village, CHANNEL, width + "," + depth + ",0");
    }

    /** Tests: the channel measured now. */
    public static int[] measureForTests(ServerLevel level, UUID village) {
        Harbours.Shore s = Harbours.shore(village);
        if (s != null) measure(level, village, s);
        return channel(village);
    }

    /** [Harbours.tick] The council's vote on the next tier, then the works: a few pieces a visit, a hand there first. */
    static void tick(ServerLevel level, Villages.Village v, Harbours.Shore s) {
        UUID id = v.id();
        if (TownLod.away(id)) return;                                        // [harbour5] asleep: its works go on in the books (slept)
        Tier now = tier(id);
        Tier b = building(id);
        if (now.ordinal() >= Tier.PIER.ordinal()) {
            String c = Ledger.note(id, CHANNEL);
            long day = level.getDayTime() / 24000L;
            if (c == null || c.isEmpty() || day - Harbours.parse(c.substring(c.lastIndexOf(',') + 1)) >= 3) measure(level, id, s);
        }
        if (catchUp(level, v, s)) return;                                   // [harbour5] what was built while it slept, put up first
        if (now.ordinal() >= Tier.QUAY.ordinal() && b == null) Fleets.council(level, v);     // [harbour] the council's ships
        // [fix78] The steps up onto it kept up (and laid, for a quay put up before it had any), a look a minute.
        if (now.ordinal() >= Tier.QUAY.ordinal() && level.getGameTime() % 1200L < 200L) landWays(level, v, now, STEPS);
        if (b == null) {
            Tier n = next(now);
            if (n != null && (n == Tier.QUAY || n == Tier.PORT) && level.getGameTime() % 2400L < 200L
                && cannot(level, id, n).isEmpty() && Ledger.coins(id) >= cost(n) + 150) {
                fund(level, id, n, null, true);                           // the council votes it out of a treasury that can spare it
            }
            return;
        }
        works(level, v, b, STEPS);
    }

    /** Lay up to so many pieces of the tier under way; returns how many went down. Opens the tier when the last is laid. */
    public static int works(ServerLevel level, Villages.Village v, Tier b, int budget) {
        UUID id = v.id();
        List<Piece> plan = pieces(level, id, b);
        if (plan.isEmpty()) return 0;
        int laid = 0;
        boolean waiting = false, left = false;
        String short_ = "";
        int passed = 0, at = -1;
        for (Piece p : plan) {
            if (!Arrived.here(level, p.pos().getX() >> 4, p.pos().getZ() >> 4)) return laid;
            if (p.cost() != Cost.DREDGE) passed++;
            if (!missing(level, p)) continue;
            if (!free(level, p)) continue;                          // something that is not the bank's: the works go round it
            if (at < 0 && p.cost() != Cost.DREDGE) {
                at = passed - 1;                                    // [harbour5] how far along the works are, as the books count the pieces
                if (!Integer.toString(at).equals(Ledger.note(id, BK_AT))) Ledger.note(id, BK_AT, Integer.toString(at));
            }
            left = true;
            if (laid >= budget) break;
            if (!TownJobs.atWork(level, v, WORKS, p.pos(), "building the harbour's " + b.label, AssistantEntity.StationTask.FISH)) return laid;
            if (!lay(level, v, p)) {
                waiting = true;
                short_ = p.cost().name().toLowerCase(java.util.Locale.ROOT);
                break;
            }
            laid++;
        }
        if (!left || !waiting && laid < budget && !anyLeft(level, plan)) {
            String ways = landWays(level, v, b, budget);                 // [fix78] not opened till it can be walked onto
            if (ways == null) open(level, v, b);
            else Ledger.note(id, DONE, ways);
        } else if (waiting) {
            Ledger.note(id, DONE, "waiting on the stores for " + short_);
        } else {
            Ledger.note(id, DONE, "");
        }
        return laid;
    }

    // ================================================================== [fix78] the ways onto it

    /** Two abreast, across the lane past the first wharf's near edge, where the quay's steps may go: clear of the wharf, the nets and the houses first. */
    private static final int[] QUAY_STEPS = { 13, 11, 9, 7, 5, 3, 1, -1 };

    /**
     * [fix78] What still wants laying for the port to be walked onto and about: a flight of stone steps from the quay's back
     * edge down (or up) to the ground behind it, one from the second wharf's root, the shipwright's shed and the chandlery's
     * door, and the customs house's floor carried across to the quay (LandSteps). The quay stands two over the water, and with
     * nothing up to it from the bank it was a wall two high that neither a docker nor a player could walk up. Read off the
     * ground each time: nothing where it can be walked already.
     */
    static List<Piece> ways(ServerLevel level, UUID village, Tier t) {
        List<Piece> out = new ArrayList<>();
        Harbours.Shore s = Harbours.shore(village);
        Layout l = layout(level, village);
        Villages.Village v = Villages.get(village);
        if (s == null || l == null || v == null || t.ordinal() < Tier.QUAY.ordinal()) return out;
        int q = s.surface + DECK;
        Direction in = s.out.getOpposite();
        for (int d : QUAY_STEPS) if (flight(level, v, s, q, -3, l.lat(d), l.lat(d + 1), in, out)) break;
        if (l.slip) {
            for (int i = -2; i <= 1; i++) if (flight(level, v, s, q, -9, l.slipMid() + l.sg * i, l.slipMid() + l.sg * (i + 1), in, out)) break;
        }
        if (t != Tier.PORT) return out;
        flight(level, v, s, q, 0, l.wharfB(0), l.wharfB(1), in, out);
        flight(level, v, s, q, -6, l.lat(-8), l.lat(-8), s.out, out);
        for (int k = -5; k <= -4; k++) {
            for (int d = 8; d <= 10; d++) {
                Piece p = new Piece(s.at(k, l.lat(d), 0).atY(q), st(Blocks.STONE_BRICKS), Cost.STONE, true);
                BlockState now = level.getBlockState(p.pos());
                if ((now.getCollisionShape(level, p.pos()).isEmpty()) && free(level, p)) out.add(p);
            }
        }
        return out;
    }

    /** A flight two abreast (or one) off the made floor at k, going this way: true if there is one, or it is drawn now. */
    private static boolean flight(ServerLevel level, Villages.Village v, Harbours.Shore s, int q, int k, int latA, int latB, Direction way, List<Piece> out) {
        List<LandSteps.Piece> both = new ArrayList<>();
        for (int lat : latA == latB ? new int[]{ latA } : new int[]{ latA, latB }) {
            BlockPos edge = s.at(k, lat, 0).atY(q + 1);
            if (!Arrived.here(level, edge.getX() >> 4, edge.getZ() >> 4) || TownPlanStreet.on(v, edge.relative(way))) return false;
            if (level.getBlockState(edge.below()).getCollisionShape(level, edge.below()).isEmpty()
                || !level.getBlockState(edge).getCollisionShape(level, edge).isEmpty()) return false;
            List<LandSteps.Piece> one = LandSteps.flight(level, edge, way, Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICKS);
            if (one == null) return false;
            both.addAll(one);
        }
        for (LandSteps.Piece p : both) out.add(new Piece(p.pos(), p.state(), p.state().isAir() ? Cost.NONE : Cost.STONE, false));
        return true;
    }

    /** Lay up to so many blocks of the ways onto the port, a hand there first; null when it can all be walked, else what it waits on. */
    @Nullable
    static String landWays(ServerLevel level, Villages.Village v, Tier t, int budget) {
        int laid = 0;
        for (Piece p : ways(level, v.id(), t)) {
            if (laid >= budget) return "laying the steps up onto it";
            if (!scaffold && !TownJobs.atWork(level, v, WORKS, p.pos(), "laying the steps up onto the harbour's quay", AssistantEntity.StationTask.FISH)) {
                return "waiting on a hand for the steps up onto it";
            }
            BlockState was = level.getBlockState(p.pos());
            if (!lay(level, v, p)) return "waiting on the stores for stone";
            if (!scaffold && LandSteps.dug(was)) Crafts.giveBack(level, v, BridgeKit.back(was), 1);
            laid++;
        }
        return null;
    }

    /** Tests: the doorways of the port's houses (the customs house's, the chandlery's), once it is a deep-water port. */
    public static List<BlockPos> doorsForTests(ServerLevel level, UUID village) {
        Harbours.Shore s = Harbours.shore(village);
        Layout l = layout(level, village);
        if (s == null || l == null || tier(village) != Tier.PORT) return List.of();
        return List.of(s.at(-6, l.lat(9), 0).atY(s.surface + DECK + 1), s.at(-6, l.lat(-8), 0).atY(s.surface + DECK + 1));
    }

    /** Tests: the ways onto the port still to lay. */
    public static int waysLeftForTests(ServerLevel level, UUID village) {
        return ways(level, village, tier(village)).size();
    }

    // ================================================================== [harbour5] the works asleep, and caught up

    static final String BK_CUR = "hb.bk.cur", BK_AT = "hb.bk.at", BK_ACC = "hb.bk.acc", BK_TIERS = "hb.bk.tiers", BK_OWED = "hb.bk.owed.",
        BK_OPEN = "hb.bk.open.";
    /** Pieces put up at once, a visit, where nobody can see the works. */
    static final int CATCH_UP_MOST = 6000;

    private static double parseD(@Nullable String s) {
        try { return s == null || s.isEmpty() ? 0 : Double.parseDouble(s); } catch (NumberFormatException e) { return 0; }
    }

    /** Where the books are in the tier under way: their own place, else as far as the works got awake, else the start. */
    static int cursor(UUID id) {
        long c = Harbours.parse(Ledger.note(id, BK_CUR));
        if (c >= 0) return (int) c;
        long a = Harbours.parse(Ledger.note(id, BK_AT));
        return a >= 0 ? (int) a : 0;
    }

    /** A pile's blocks, as the books guess them (the bottom unread): its top on the bank, its height and two of water out over it. */
    static int columnGuess(Harbours.Shore s, Piece p) {
        int k = (p.pos().getX() - s.water.getX()) * s.out.getStepX() + (p.pos().getZ() - s.water.getZ()) * s.out.getStepZ();
        return k > 0 ? Math.max(1, p.pos().getY() - s.surface) + 2 : 1;
    }

    private static void owe(UUID id, Tier t, int more, boolean opened) {
        int was = (int) Math.max(0, Harbours.parse(Ledger.note(id, BK_OWED + t.name())));
        Ledger.note(id, BK_OWED + t.name(), Integer.toString(was + more));
        if (opened) Ledger.note(id, BK_OPEN + t.name(), "1");
        String list = Ledger.note(id, BK_TIERS);
        List<String> ts = new ArrayList<>(list == null || list.isEmpty() ? List.of() : List.of(list.split(",")));
        if (!ts.contains(t.name())) ts.add(t.name());
        Ledger.note(id, BK_TIERS, String.join(",", ts));
    }

    /**
     * [HarbourBooks.slept] A sleeping town's harbour works for these days: the council's vote on the next tier (as awake: a town
     * big enough, a treasury that can spare it, its plan found while it was awake), then the pieces paid for in their order at
     * the hands' pace (HarbourBooks.PORT_A_DAY), each as awake (the stores, else bought with the fund), kept on the works'
     * account; nothing laid in the world. The last piece paid for, the tier opens in the books.
     */
    static void slept(ServerLevel level, Villages.Village v, double days) {
        UUID id = v.id();
        Harbours.Shore s = Harbours.shore(id);
        if (s == null || LAYOUTS.get(id) == null && Layout.decode(Ledger.note(id, PLAN)) == null) return;   // no plan found (awake) yet
        Tier b = building(id);
        if (b == null) {
            Tier n = next(tier(id));
            if (n != Tier.QUAY && n != Tier.PORT || !cannot(level, id, n).isEmpty() || Ledger.coins(id) < cost(n) + 150) return;
            if (!fund(level, id, n, null, true).isEmpty()) return;               // the council votes it out of a treasury that can spare it
            Ledger.note(id, BK_CUR, "0");
            b = n;
            LOG.info("[MCA-HARBOUR] {}: the council voted {} in the books (the town asleep)", Villages.name(id), n.name());
        }
        List<Piece> plan = pieces(level, id, b, true);
        if (plan.isEmpty()) return;
        int cur = cursor(id), laid = 0;
        double acc = Math.min(HarbourBooks.PORT_A_DAY, parseD(Ledger.note(id, BK_ACC))) + days * HarbourBooks.PORT_A_DAY;
        String short_ = "";
        books = true;
        try {
            while (cur < plan.size()) {
                Piece p = plan.get(cur);
                if (p.cost() == Cost.NONE || p.cost() == Cost.DREDGE) { cur++; continue; }
                if (acc < 1) break;
                if (!pay(level, v, p, p.column() ? columnGuess(s, p) : 1)) {
                    short_ = p.cost().name().toLowerCase(java.util.Locale.ROOT);
                    break;
                }
                cur++;
                laid++;
                acc -= 1;
            }
        } finally {
            books = false;
        }
        Ledger.note(id, BK_CUR, Integer.toString(cur));
        Ledger.note(id, BK_ACC, String.format(java.util.Locale.ROOT, "%.2f", short_.isEmpty() ? acc : Math.min(acc, 1.0)));
        boolean opened = cur >= plan.size();
        if (laid > 0 || opened) owe(id, b, laid, opened);
        if (!short_.isEmpty()) Ledger.note(id, DONE, "waiting on the stores for " + short_ + " (the town asleep)");
        else Ledger.note(id, DONE, opened ? "" : "going on while the town sleeps");
        if (opened) {
            Ledger.forget(id, BK_CUR);
            Ledger.forget(id, BK_AT);
            open(level, v, b, true);
        }
    }

    /**
     * [Port.tick] Awake again, its ground loaded: what was built while the town slept put up, out of the works' account, in the
     * works' order. Nobody to see it: at once. Somebody near the works: a few pieces a visit by the hand at the works, as the
     * building goes. A tier opened in the books is put up whole; one under way, as far as the books had got. The account's rest
     * goes back into the stores when it is done. True while there is still some of it to put up (the works wait for it).
     */
    static boolean catchUp(ServerLevel level, Villages.Village v, Harbours.Shore s) {
        UUID id = v.id();
        String list = Ledger.note(id, BK_TIERS);
        if (list == null || list.isEmpty()) return false;
        String first = list.split(",")[0];
        Tier t;
        try { t = Tier.valueOf(first); } catch (IllegalArgumentException e) { t = null; }
        boolean opened = t != null && "1".equals(Ledger.note(id, BK_OPEN + t.name()));
        int owed = t == null ? 0 : (int) Math.max(0, Harbours.parse(Ledger.note(id, BK_OWED + t.name())));
        boolean done = t == null;
        if (t != null && !TownLod.settled(id)) return true;                 // its stores still being brought up to the books
        if (t != null) {
            BlockPos c = crane(level, id);
            if (c == null) c = s.at(15, 0, 0);
            boolean seen = seenForCatchUp != null ? seenForCatchUp : Blink.seenAt(level, c.getX(), c.getZ(), 48);
            int budget = seen ? STEPS : CATCH_UP_MOST, laid = 0;
            boolean stopped = false;
            for (Piece p : pieces(level, id, t)) {
                if (!Arrived.here(level, p.pos().getX() >> 4, p.pos().getZ() >> 4)) return true;     // its ground not all back yet
                if (!missing(level, p) || !free(level, p)) continue;
                boolean paid = p.cost() != Cost.NONE && p.cost() != Cost.DREDGE;
                if (!opened && owed <= 0) break;                                  // past what the books had built: the works' own
                if (laid >= budget) { stopped = true; break; }
                if (seen && !TownJobs.atWork(level, v, WORKS, p.pos(), "building the harbour's " + t.label, AssistantEntity.StationTask.FISH)) {
                    stopped = true;
                    break;
                }
                if (!lay(level, v, p)) {
                    Ledger.note(id, DONE, "putting up what was built while the town slept; waiting on the stores for " + p.cost().name().toLowerCase(java.util.Locale.ROOT));
                    stopped = true;
                    break;
                }
                laid++;
                if (paid && owed > 0) owed--;
            }
            caughtUp += laid;
            Ledger.note(id, BK_OWED + t.name(), Integer.toString(owed));
            if (laid > 0) LOG.info("[MCA-HARBOUR] {}: {} pieces of the {} built while the town slept put up{}", Villages.name(id), laid, t.label,
                seen ? " by its hands (watched)" : " (nobody near)");
            done = !stopped;
            if (!done) Ledger.note(id, DONE, "putting up what was built while the town slept" + (owed > 0 ? ": " + owed + " pieces still to put up" : ""));
        }
        if (!done) return true;
        if (t != null) {
            Ledger.forget(id, BK_OWED + t.name());
            Ledger.forget(id, BK_OPEN + t.name());
            if (opened) {
                if (t == Tier.PORT) lens(level, v);
                for (BlockPos wc : warehouseChests(level, id)) if (Arrived.at(level, wc) && level.getBlockState(wc).is(Blocks.CHEST)) ZoneChests.mark(level, wc);
                Villages.tell(id, level.getDayTime() / 24000L, "the harbour's " + t.label + ", built while the town was quiet, stands finished");
            }
        }
        List<String> rest = new ArrayList<>(List.of(list.split(",")));
        rest.remove(first);
        if (rest.isEmpty()) {
            Ledger.forget(id, BK_TIERS);
            Ledger.forget(id, BK_CUR);
            Ledger.forget(id, BK_ACC);
            Ledger.note(id, DONE, "");
            HarbourBooks.refund(level, id, HarbourBooks.PORT);
        } else {
            Ledger.note(id, BK_TIERS, String.join(",", rest));
        }
        return !rest.isEmpty();
    }

    /** Tests: pieces put up by the catching up so far; and the catching up's eye held seen (true), unseen (false), or Blink's (null). */
    public static volatile int caughtUp;
    @Nullable public static volatile Boolean seenForCatchUp;

    /** Tests: the port's visit now (its vote, its catching up, its works), as the town's ten-second round. */
    public static void tickForTests(ServerLevel level, Villages.Village v) {
        Harbours.Shore s = Harbours.shore(v.id());
        if (s != null) tick(level, v, s);
    }

    /** Tests: the tiers still to be put up from the books, and the pieces owed of the first. */
    public static String owedForTests(UUID village) {
        String list = Ledger.note(village, BK_TIERS);
        if (list == null || list.isEmpty()) return "";
        String first = list.split(",")[0];
        return list + ":" + Ledger.note(village, BK_OWED + first) + ("1".equals(Ledger.note(village, BK_OPEN + first)) ? ":open" : "");
    }

    private static boolean anyLeft(ServerLevel level, List<Piece> plan) {
        for (Piece p : plan) if (Arrived.here(level, p.pos().getX() >> 4, p.pos().getZ() >> 4) && missing(level, p) && free(level, p)) return true;
        return false;
    }

    /** The tier open: the books, the chronicle, the lens in the light at the top tier. */
    static void open(ServerLevel level, Villages.Village v, Tier t) {
        open(level, v, t, false);
    }

    /** The same; [harbour5] {@code books}: opened in the books with its ground asleep (the lens and the chests seen to when it is put up). */
    static void open(ServerLevel level, Villages.Village v, Tier t, boolean books) {
        UUID id = v.id();
        int left = fund(id);
        if (left > 0) Ledger.addCoins(id, left);                                // [harbour] what the works did not spend, back to the treasury
        Ledger.note(id, FUND, "0");
        Ledger.note(id, TIER, t.name());
        Ledger.note(id, BUILDING, "");
        Ledger.note(id, DONE, "");
        long day = level.getDayTime() / 24000L;
        Villages.tell(id, day, "the harbour became " + t.label + ": " + t.what);
        LOG.info("[MCA-HARBOUR] {}: the harbour is now {}{}", Villages.name(id), t.name(), books ? " (in the books: the town asleep)" : "");
        if (books) return;
        if (t == Tier.PORT) lens(level, v);
        BlockPos c = crane(level, id);
        if (c != null) FeatHints.hint(level, id, c, "port_" + t.name().toLowerCase(java.util.Locale.ROOT), "The harbour is now " + t.label
            + ". See the Harbour page for its ships, passages and the yard.");
        for (BlockPos wc : warehouseChests(level, id)) if (level.getBlockState(wc).is(Blocks.CHEST)) ZoneChests.mark(level, wc);
    }

    /** The lighthouse lens set in the light's lamp room, over its fire (if the light stands). [organic] A lamp out of the
     *  stores, or made at the bench of their gold, glass and a torch (Bench); short of those it waits, and is looked for
     *  again each night the light is lit (Harbours.light). */
    static void lens(ServerLevel level, Villages.Village v) {
        BlockPos fire = Harbours.beacon(v.id());
        if (fire == null || !Arrived.at(level, fire)) return;
        for (int h = 1; h <= 2; h++) if (level.getBlockState(fire.above(h)).is(HarbourItems.HARBOUR_LAMP.get())) return;   // set already
        for (int h = 1; h <= 2; h++) {
            BlockPos p = fire.above(h);
            if (level.getBlockState(p).isAir()) {
                if (!lampPaid(level, v)) return;
                level.setBlock(p, HarbourItems.HARBOUR_LAMP.get().defaultBlockState(), Block.UPDATE_ALL);
                Mint.placed("Port lens", true);
                return;
            }
        }
    }

    /** [organic] One harbour lamp out of the stores, made at the bench first if they have the makings. */
    private static boolean lampPaid(ServerLevel level, Villages.Village v) {
        net.minecraft.world.item.Item lamp = HarbourItems.HARBOUR_LAMP_ITEM.get();
        if (TownWork.take(level, v, s -> s.is(lamp), 1)) return true;
        Bench.Hand hand = Bench.handOf(level, v, null, "workshop");
        Bench.Plan plan = Bench.plan(level, v, lamp, 1, hand);
        if (!plan.ok() || Bench.make(level, v, plan, null, hand).isEmpty()) return false;
        return TownWork.take(level, v, s -> s.is(lamp), 1);
    }

    /** Tests and the stage: a tier's works done at once, out of nothing (the stage's own staging). */
    public static void buildNowForTests(ServerLevel level, Villages.Village v, Tier t) {
        UUID id = v.id();
        Ledger.note(id, BUILDING, t.name());
        scaffold = true;
        try {
            for (Piece p : pieces(level, id, t)) {
                if (!Arrived.here(level, p.pos().getX() >> 4, p.pos().getZ() >> 4) || !missing(level, p) || !free(level, p)) continue;
                lay(level, v, p);
            }
            landWays(level, v, t, Integer.MAX_VALUE);                       // [fix78]
        } finally {
            scaffold = false;
        }
        open(level, v, t);
    }

    /** Tests: the pieces of a tier still to lay. */
    public static int leftForTests(ServerLevel level, UUID village, Tier t) {
        int n = 0;
        for (Piece p : pieces(level, village, t)) if (missing(level, p) && free(level, p)) n++;
        return n;
    }

    // ================================================================== the page

    /** The Harbour page's lines on the port: its tier, the works, what the next tier wants. */
    public static List<String> lines(ServerLevel level, Villages.Village v) {
        List<String> out = new ArrayList<>();
        UUID id = v.id();
        Tier t = tier(id);
        out.add("H|The port");
        out.add("L|Tier " + t.ordinal() + " of 4: " + t.label + (t.what.isEmpty() ? "" : " (" + t.what + ")") + ".");
        Tier b = building(id);
        // [harbour5] What the works did while the town slept: still to put up, and what is paid for and put by.
        String bk = Ledger.note(id, BK_TIERS);
        if (bk != null && !bk.isEmpty()) {
            String first = bk.split(",")[0];
            long owed = Harbours.parse(Ledger.note(id, BK_OWED + first));
            out.add("L|Built while the town slept, to be put up: " + bk.toLowerCase(java.util.Locale.ROOT).replace(",", ", ")
                + (owed > 0 ? " (" + owed + " pieces of the first)" : "") + ".");
        }
        String put = HarbourBooks.words(id, HarbourBooks.PORT);
        if (!put.isEmpty()) out.add("M|Paid for and put by for the works: " + put + ".");
        if (b != null && TownLod.away(id)) {
            out.add("L|Building " + b.label + " (the town asleep: in the books): " + cursor(id) + " of " + pieces(level, id, b, true).size()
                + " pieces done; fund " + fund(id) + " coin.");
        } else if (b != null) {
            int left = leftForTests(level, id, b);
            String d = Ledger.note(id, DONE);
            out.add("L|Building " + b.label + ": " + left + " pieces still to lay" + (d == null || d.isEmpty() ? "" : " (" + d + ")")
                + "; fund " + fund(id) + " coin.");
        } else {
            Tier n = next(t);
            if (n != null) {
                String why = cannot(level, id, n);
                out.add(why.isEmpty() ? "L|Next: " + n.label + ", for " + cost(n) + " coin (" + n.what + ")." : "M|Next: " + n.label + ": wants " + why + ".");
            }
        }
        return out;
    }

    /** The town's ports, by the tier they have, for the routes (every town with a quay or better). */
    public static Map<UUID, Tier> ports() {
        Map<UUID, Tier> out = new LinkedHashMap<>();
        for (UUID id : Ledger.notedTowns(TIER)) {
            Tier t = tier(id);
            if (t.ordinal() >= Tier.QUAY.ordinal()) out.put(id, t);
        }
        return out;
    }
}
