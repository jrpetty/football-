package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [fountain491] No bridge on a town's square. The water there is the fountain's basin, or a pool the square's own menders fill and pave
 * (SquareMend): the town's works took both for a river. Rowanleigh carried its avenue over its fountain on a timber deck: the spring came
 * out on top of it, ran down the steps at both ends and flooded half the square, the works found more water where the paving had been and
 * began on a second bridge over that, and a guard was washed in under the first one seventeen times in an evening.
 *
 * <p>None is drawn there now (CityCrossings.find, BridgeKit.spanAt, spanOver), and what stands of any that was is taken up, its planks
 * back in the stores, by the hand that lays the street's bridges.
 */
public final class SquareBridges {

    private SquareBridges() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** What the plan of one being taken up is called in the book: a street's, so the same hand goes on with it. */
    static final String DOWN = CityCrossings.STREET + "down/";

    /** The day each town last went through its bridges. */
    private static final Map<UUID, Long> LOOKED = new ConcurrentHashMap<>();

    /** Water standing on each town's square above the paving that no building of it put there. */
    private static final Map<UUID, List<BlockPos>> LEAKS = new ConcurrentHashMap<>();

    /** How many days running each has been bailed out with the water there again the next; how many before it is let be. */
    private static final Map<UUID, Integer> BAILED = new ConcurrentHashMap<>();
    private static final int BAILS = 4;
    /** Water running over this many cells of the paving (clear of the fountain) is a flood, and not a splash. */
    private static final int FLOOD = 4;

    static void resetForTests() { LOOKED.clear(); LEAKS.clear(); BAILED.clear(); }

    /** Is this spot on a town's square (any town's)? */
    static boolean on(ServerLevel level, int x, int z) {
        for (Villages.Village v : Villages.every()) {
            if (v.dim().equals(level.dimension()) && TownPlan.isSquare(x - v.centre().getX(), z - v.centre().getZ())) return true;
        }
        return false;
    }

    /** Is the most of what this stretch of a road goes over (between land at a and land at b) a town's square? */
    static boolean most(ServerLevel level, List<int[]> line, int a, int b) {
        int all = 0, on = 0;
        for (int i = Math.max(0, a + 1); i < b && i < line.size(); i++) {
            all++;
            if (on(level, line.get(i)[0], line.get(i)[1])) on++;
        }
        return all > 0 && on * 2 >= all;
    }

    /** Is the most of this bridge's deck over the town's own square? */
    static boolean over(Villages.Village v, BridgeKit.Shape sh) {
        int all = 0, on = 0;
        for (int m = sh.w0(); m <= sh.w1(); m++) {
            BlockPos p = sh.at(m, 0, sh.deckY());
            all++;
            if (TownPlan.isSquare(p.getX() - v.centre().getX(), p.getZ() - v.centre().getZ())) on++;
        }
        return all > 0 && on * 2 >= all;
    }

    /** Once a day: every bridge of the town's own over its square put down to be taken up. How many. */
    static int look(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        long day = level.getDayTime() / 24000L;
        Long last = LOOKED.put(id, day);
        if (last != null && last == day) return 0;
        // [theirs493] Never in a town taken over from the game's own villagers: the water on that square is their well's and their fountain's, on no drawing of
        // the town's, and was bailed out the first morning.
        boolean theirs = CivicSites.takenOver(id);
        List<BlockPos> wet = theirs ? new ArrayList<>() : leaks(level, v);
        if (wet.isEmpty() && !theirs) wet = sheet(level, v, false);
        if (wet.isEmpty()) BAILED.remove(id);
        else if (BAILED.getOrDefault(id, 0) < BAILS) LEAKS.put(id, wet);      // (water that keeps coming in from elsewhere is not theirs to bail for ever)
        int n = 0;
        for (BridgeKit.Plan k : new ArrayList<>(BridgeBook.of(id, "", true))) {
            if (k.key.startsWith(DOWN) || k.key.contains("/stair/") || !over(v, k.shape())) continue;
            toCome(level, v, k);
            n++;
        }
        // The way to the mine's too, of the days before the book was kept: drawn again from where its span is noted to be.
        for (BridgeKit.Span s : BridgeKit.spans(id, MineWay.ROAD)) {
            if (!over(v, s.shape())) continue;
            for (String of : new String[]{ "/w", "/s" }) {
                String base = MineWay.ROAD + "/" + s.a(), fam = Ledger.note(id, "b18.fam/" + base + of);
                if (fam == null || fam.isEmpty()) continue;
                BridgeKit.Family f = BridgeKit.named(fam);
                toCome(level, v, new BridgeKit.Plan(base + "/" + f.name(), s.shape(), f, BridgeKit.pieces(level, s.shape(), f, List.of())));
                Ledger.note(id, "b18.fam/" + base + of, "");
                Ledger.note(id, "b18.done/" + base + "/" + f.name(), "");
                n++;
            }
        }
        return n;
    }

    /** This bridge out of the book, and what stands of it put in again to be taken up. */
    private static void toCome(ServerLevel level, Villages.Village v, BridgeKit.Plan k) {
        UUID id = v.id();
        BridgeKit.Plan up = BridgeKit.takenUp(level, k);
        // (Not the paving, nor what is some building's own: a stone bridge's feet are the square's cobbles now.)
        if (up != null) {
            up.pieces.removeIf(p -> anotherBuilding(level, v, p.pos()) || !k.family().wood()
                && (p.pos().getY() <= SquareMend.level(v) || TownBlocks.ofADrawing(level, v, p.pos())));
            if (up.pieces.isEmpty()) up = null;
        }
        forget(id, k);
        LOG.info("[MCA-BRIDGE] {}: the bridge {} stands on the square: {}", Villages.name(id), k.key,
            up == null ? "nothing of it there, forgotten" : up.size() + " blocks of it to be taken up");
        if (up == null) return;
        BlockPos end = k.shape().at(k.shape().w0(), 0, 0);
        BridgeBook.put(id, new BridgeKit.Plan(DOWN + end.getX() + "," + end.getZ() + "/" + k.key.replace('/', '-'), k.shape(), k.family(), up.pieces));
    }

    /** Is this a block of some building's drawing (the fountain's apart, which the bridge was laid over)? */
    private static boolean anotherBuilding(ServerLevel level, Villages.Village v, BlockPos p) {
        if (!TownBlocks.ofADrawing(level, v, p)) return false;
        Ledger.Building b = TownBlocks.buildingAt(level, v, p);
        return b != null && !b.structure().equals("fountain");
    }

    /**
     * Where water comes from on the square that is none of the town's: a spring of its own, a block or more over the paving, off every building's drawing. (Two
     * of a bridge's rails standing in the water, with a block between them, made one there that ran on when the bridge was gone.) One that runs: the still
     * water of a statue's basin stays where it is, and so does anything of a player's.
     */
    private static List<BlockPos> leaks(ServerLevel level, Villages.Village v) {
        List<BlockPos> out = new ArrayList<>();
        BlockPos c = v.centre();
        int up = SquareMend.level(v) + 1;
        if (!Land.areaLoaded(level, c, TownPlan.PLAZA)) return out;
        for (BlockPos p : BlockPos.betweenClosed(c.getX() - TownPlan.PLAZA + 1, up, c.getZ() - TownPlan.PLAZA + 1, c.getX() + TownPlan.PLAZA - 1, up + 7, c.getZ() + TownPlan.PLAZA - 1)) {
            if (leak(level, v, p)) out.add(p.immutable());
        }
        return out;
    }

    /**
     * The water running over the square, off every drawing. Running water stays where it is once it is there, for as long as anything beside it runs: Rowanleigh's
     * had come over the bridge's deck, and with the deck gone it hung in the air from the fountain's spring and fell all over the paving. What is clear of the
     * fountain's own basin, and nothing if that is next to nothing; or ({@code all}) every cell of it, for the hand that bails it out at one go. The spring then
     * falls into its basin as it should.
     */
    private static List<BlockPos> sheet(ServerLevel level, Villages.Village v, boolean all) {
        List<BlockPos> out = new ArrayList<>();
        BlockPos c = v.centre();
        int up = SquareMend.level(v) + 1;
        if (!Land.areaLoaded(level, c, TownPlan.PLAZA)) return out;
        List<BlockPos> basins = new ArrayList<>();
        for (Ledger.Building b : Ledger.buildings(v.id())) if (b.structure().equals("fountain")) basins.add(b.anchor());
        for (BlockPos p : BlockPos.betweenClosed(c.getX() - TownPlan.PLAZA + 1, up, c.getZ() - TownPlan.PLAZA + 1, c.getX() + TownPlan.PLAZA - 1, up + 7, c.getZ() + TownPlan.PLAZA - 1)) {
            if (!level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.WATER) || level.getFluidState(p).isSource() || TownBlocks.ofADrawing(level, v, p)) continue;
            if (!all && basins.stream().anyMatch(b -> Math.max(Math.abs(b.getX() - p.getX()), Math.abs(b.getZ() - p.getZ())) <= 3)) continue;
            out.add(p.immutable());
        }
        return all || out.size() >= FLOOD ? out : new ArrayList<>();
    }

    private static boolean leak(ServerLevel level, Villages.Village v, BlockPos p) {
        if (!level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.WATER) || !level.getFluidState(p).isSource() || TownBlocks.ofADrawing(level, v, p)) return false;
        boolean runs = false;
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            net.minecraft.world.level.material.FluidState f = level.getFluidState(p.relative(d));
            if (d != net.minecraft.core.Direction.UP && !f.isEmpty() && !f.isSource()) runs = true;
        }
        if (!runs) return false;
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-2, -2, -2), p.offset(2, 1, 2))) if (PlayerBlocks.placed(level, q)) return false;
        return true;
    }

    /** The square bailed out by a hand, if there is water on it to bail. True while there is. */
    static boolean bail(ServerLevel level, Villages.Village v) {
        List<BlockPos> wet = LEAKS.get(v.id());
        if (wet == null || CivicSites.takenOver(v.id())) return false;
        BlockPos at = StuckSpots.nearestStreet(level, v, wet.get(0));
        if (!TownJobs.atWork(level, v, CityCrossings.WORKS, at == null ? wet.get(0) : at, "bailing the water off the square")) return true;
        LEAKS.remove(v.id());
        BAILED.merge(v.id(), 1, Integer::sum);
        List<BlockPos> springs = leaks(level, v), runs = sheet(level, v, true);
        for (BlockPos p : springs) level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        for (BlockPos p : runs) level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        LOG.info("[MCA-BRIDGE] {}: the square bailed out, {} springs on it stopped and {} blocks of running water gone (by {})", Villages.name(v.id()), springs.size(), runs.size(),
            wet.get(0).toShortString());
        return true;
    }

    /** Gone over again at the town's next visit (a bridge on it just taken up). */
    static void again(UUID village) { LOOKED.remove(village); }

    /** Out of the book and the town's notes, so nobody keeps it up, finishes it or walks over it. */
    private static void forget(UUID id, BridgeKit.Plan k) {
        BridgeBook.forget(id, k.key);
        BridgeKit.forget(id, k);
        if (k.key.startsWith(CityCrossings.STREET)) Ledger.note(id, CityCrossings.BUILT + k.key.substring(CityCrossings.STREET.length()).split("/")[0], "");
        CityCrossings.dropped(id);
    }

    /** Tests: a street's bridge over the square as a town once laid one (from so far east of its heart to so far, so far south of it, over water at this height), finished and in the
     *  book; the blocks of it standing. */
    public static int laidForTests(ServerLevel level, UUID village, int from, int to, int south, int waterY) {
        Villages.Village v = Villages.get(village);
        BridgeKit.Shape sh = new BridgeKit.Shape(true, v.centre().getZ() + south, v.centre().getX() + from, v.centre().getX() + to, waterY, waterY + 2, 2);
        BridgeKit.Plan p = new BridgeKit.Plan(CityCrossings.STREET + (v.centre().getX() + from) + "," + v.centre().getZ() + "/" + BridgeKit.PLANKS.name(), sh, BridgeKit.PLANKS,
            BridgeKit.pieces(level, sh, BridgeKit.PLANKS, List.of()));
        BridgeBook.put(village, p);
        for (BridgeKit.Piece pc : p.pieces) level.setBlock(pc.pos(), pc.state(), 2);      // (whoever stands there: the works would wait for them)
        BridgeKit.finished(village, p);
        return standingForTests(level, village, from, to, south);
    }

    /** Tests: spruce standing over the square between those two places. */
    public static int standingForTests(ServerLevel level, UUID village, int from, int to, int south) {
        BlockPos c = Villages.get(village).centre();
        int n = 0;
        for (BlockPos q : BlockPos.betweenClosed(c.offset(from - 4, -3, south - 4), c.offset(to + 4, 6, south + 4))) {
            if (net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(q).getBlock()).getPath().contains("spruce")) n++;
        }
        return n;
    }

    /** Is this one being taken up? */
    static boolean down(BridgeKit.Plan p) { return p.key.startsWith(DOWN); }

    /** Where the hand taking one up stands: on the paving near the end of it nearer the town's heart, out of the water. */
    static BlockPos stand(ServerLevel level, Villages.Village v, BridgeKit.Shape sh) {
        BlockPos head = BridgeKit.stand(level, sh, v.centre());
        if (Footways.standable(level, head) && level.getFluidState(head).isEmpty()) return head;
        BlockPos near = StuckSpots.nearestStreet(level, v, head);
        return near == null ? head : near;
    }
}
