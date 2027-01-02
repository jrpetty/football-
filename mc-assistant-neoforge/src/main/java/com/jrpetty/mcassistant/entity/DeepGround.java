package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [deep438] The rock deep under a town's plan, open to its mine.
 *
 * <p>A mine's ground is set aside clear of the town: nothing is built on it, and no drift left it. A city's plan grew out to the very foot of
 * its shaft, so its ground lay all on the one side; and at the depth of the iron that side was a cavern fifty blocks wide. Five iron levels
 * were cut, each from the one wall of its landing it might use, straight out into the cave, and written off after a few blocks, with solid
 * rock behind the other three walls and iron in it. Seventy-four miners and no iron.
 *
 * <p>Thirty blocks and more under the ground a drift two blocks high is no harm to a street or a house, whatever is built there. So that far
 * down the works may go out under the town's plan too, so many faces from the shaft: never by another town's mine or over its border, nor by
 * anything of the town's own that lies deep (a house in a cave).
 */
public final class DeepGround {

    private DeepGround() {}

    /** So much rock over a cell at the least, how many faces out from the shaft's own, and how long what is known of a face is kept. */
    static final int COVER = 30, RINGS = 4;
    private static final long KEPT = 1200L;
    private static final String NOTE = "mine.walls";

    private record Face(boolean open, long at) {}
    private static final Map<UUID, Map<Long, Face>> FACES = new ConcurrentHashMap<>();

    public static void resetForTests() { FACES.clear(); REACH.clear(); }

    /** [again452] How many faces out from the shaft the deep works may go at the most, and how far this town's may go now. */
    static final int FURTHEST = 8;
    private static final String FAR = "mine.deep.rings";
    private static final Map<UUID, Integer> REACH = new ConcurrentHashMap<>();

    static int rings(UUID village) {
        Integer n = REACH.get(village);
        if (n == null) {
            n = RINGS;
            try { n = Math.max(RINGS, Math.min(FURTHEST, Integer.parseInt(java.util.Objects.requireNonNullElse(Ledger.note(village, FAR), "").trim()))); } catch (NumberFormatException ignored) { }
            REACH.put(village, n);
        }
        return n;
    }

    static void forget(UUID village) {
        REACH.remove(village);
        FACES.remove(village);
    }

    /**
     * [again452] The levels of an ore all worked out and no ground left to widen to: the deep works may go a face further out under the town's
     * land, and the drifts that stopped at the edge are driven on there; another, if nothing stood at that one. How many drifts.
     */
    static int further(ServerLevel level, MineWorks.Works w, int base) {
        // [burn464] From as far out as it goes already: that was gone out to for one ore, and another's drifts were never driven on over the same ground.
        for (int r = rings(w.village); r <= FURTHEST; r++) {
            Ledger.note(w.village, FAR, Integer.toString(r));
            forget(w.village);
            int drifts = 0;
            for (MineWorks.Lvl l : MineWorks.plan(level, w)) {
                if (l.id() >= 32 || MineLevels.base(l.id()) != base || w.top - l.y() < COVER || (w.rooms & (1 << l.id())) == 0) continue;
                int on = onward(level, w, l);
                if (on > 0) w.spent &= ~(1 << l.id());
                drifts += on;
            }
            if (drifts == 0) continue;
            MineWorks.save(w);
            MineDemand.reshare(w.village);
            if (base == MineWorks.IRON) IronPace.movedOn(w.village, level.getDayTime() / 24000L);
            Villages.tell(w.village, level.getDayTime() / 24000L, "the miners are to go further out under the town for " + MineLevels.ore(base).word + ": "
                + drifts + (drifts == 1 ? " drift" : " drifts") + " that stopped at the edge of the mine's ground, driven on");
            CaveDwellers.LOG.info("[MCA-WORKS] {}: the deep works out to {} faces from the shaft; {} drifts driven on", Villages.name(w.village), r, drifts);
            return drifts;
        }
        return 0;
    }

    /** The drifts of a level stopped at the edge of the ground, opened again where they may go on now. How many. */
    private static int onward(ServerLevel level, MineWorks.Works w, MineWorks.Lvl l) {
        int on = 0;
        for (MineWorks.Drift d : w.drifts) {
            if (d.level != l.id() || d.closed != 'e') continue;
            BlockPos tip = d.path.length() == 0 ? new BlockPos(d.ox, l.y(), d.oz) : d.cell(d.path.length() - 1, l.y());
            if (!MineWorks.fitsAhead(level, w, tip, Direction.from2DDataValue(d.heading), 3)) continue;
            d.closed = '-';
            d.blocked = false;
            d.turns = 0;
            d.bends = 0;
            on++;
        }
        return on;
    }

    /** Is a cell here that far under the ground (under the shaft's top, and under the land over it)? */
    static boolean under(ServerLevel level, MineWorks.Works w, int x, int y, int z) {
        if (w.top - y < COVER || !Arrived.here(level, x >> 4, z >> 4)) return false;
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - y >= COVER;
    }

    /** May the deep works go out under this face (its place round the shaft's own)? */
    static boolean may(ServerLevel level, MineWorks.Works w, int i, int j) {
        if (Math.max(Math.abs(i), Math.abs(j)) > rings(w.village)) return false;
        Map<Long, Face> m = FACES.computeIfAbsent(w.village, x -> new ConcurrentHashMap<>());
        long key = ((long) i << 32) ^ (j & 0xffffffffL), now = level.getGameTime();
        Face f = m.get(key);
        if (f == null || now - f.at > KEPT || now < f.at) m.put(key, f = new Face(look(level, w, i, j), now));
        return f.open;
    }

    private static boolean look(ServerLevel level, MineWorks.Works w, int i, int j) {
        Villages.Village v = Villages.get(w.village);
        if (v == null) return false;
        int half = TownMine.PITCH / 2 + MineGround.MARGIN;
        BlockPos c = new BlockPos(w.sx + i * TownMine.PITCH, 0, w.sz + j * TownMine.PITCH);
        if (Bonds.overBorder(w.village, v.centre(), c, half)) return false;
        if (MineGround.otherMeets(w.village, c.getX() - half, c.getZ() - half, c.getX() + half, c.getZ() + half)) return false;
        for (Ledger.Building b : Ledger.buildings(w.village)) {
            BlockPos at = b.anchor();
            if (Math.abs(at.getX() - c.getX()) > half + 16 || Math.abs(at.getZ() - c.getZ()) > half + 16) continue;
            if (!Arrived.here(level, at.getX() >> 4, at.getZ() >> 4)) return false;
            if (level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) - at.getY() > COVER) return false;     // deep down itself
        }
        return true;
    }

    /** The walls of a level's landing no drift has been begun from, where one may be. */
    static List<Direction> walls(ServerLevel level, MineWorks.Works w, MineWorks.Lvl l) {
        List<Direction> out = new ArrayList<>(4);
        if ((w.rooms & (1 << l.id())) == 0) return out;
        BlockPos r = MineWorks.roomMiddle(w, l);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int ox = r.getX() + 2 * d.getStepX(), oz = r.getZ() + 2 * d.getStepZ();
            boolean taken = false;
            for (MineWorks.Drift o : w.drifts) if (o.level == l.id() && o.ox == ox && o.oz == oz) { taken = true; break; }
            if (!taken && MineWorks.fits(level, w, ox + d.getStepX(), l.y(), oz + d.getStepZ())) out.add(d);
        }
        return out;
    }

    /**
     * The levels of a mine written off with walls of their landing still whole, opened again; and the drifts that stopped at the edge of the
     * mine's ground, where they may go on under the plan. Each level once ({@code again}: its walls looked at
     * whatever was done before). How many levels.
     */
    static int reopen(ServerLevel level, MineWorks.Works w, int base, boolean again) {
        long done = 0;
        try { done = Long.parseLong(java.util.Objects.requireNonNullElse(Ledger.note(w.village, NOTE), "0")); } catch (NumberFormatException ignored) { }
        List<String> names = new ArrayList<>();
        int drifts = 0;
        for (MineWorks.Lvl l : MineWorks.plan(level, w)) {
            if (l.id() >= 32 || w.top - l.y() < COVER || base >= 0 && MineLevels.base(l.id()) != base) continue;
            boolean first = (done & (1L << l.id())) == 0;
            if ((w.rooms & (1 << l.id())) == 0 || !again && !first) continue;
            BlockPos r = MineWorks.roomMiddle(w, l);
            if (!Arrived.here(level, r.getX() >> 4, r.getZ() >> 4)) continue;
            done |= 1L << l.id();
            int on = first ? onward(level, w, l) : 0;
            drifts += on;
            if (!MineLevels.spent(w, l.id()) || on == 0 && walls(level, w, l).isEmpty()) continue;
            w.spent &= ~(1 << l.id());
            names.add(l.name());
        }
        Ledger.note(w.village, NOTE, Long.toString(done));
        if (names.isEmpty() && drifts == 0) return 0;
        MineWorks.save(w);
        MineDemand.reshare(w.village);
        if (!names.isEmpty()) {
            Villages.tell(w.village, level.getDayTime() / 24000L, "the miners are back on " + (names.size() == 1 ? names.get(0) : CaveTrips.numberWord(names.size()) + " levels")
                + " of the mine: there is whole rock left there, deep under the town's land");
        }
        CaveDwellers.LOG.info("[MCA-WORKS] {}: whole rock left on {}; {} drifts driven on under the town's plan", Villages.name(w.village), names, drifts);
        return names.size();
    }

    /** Tests: may a drift be cut here? */
    public static boolean fitsForTests(ServerLevel level, UUID village, BlockPos p) {
        MineWorks.Works w = MineWorks.works(level, village);
        return w != null && MineWorks.fits(level, w, p.getX(), p.getY(), p.getZ());
    }

    /** Tests: the look at the levels written off taken now. */
    public static int reopenForTests(ServerLevel level, UUID village) {
        MineWorks.Works w = MineWorks.works(level, village);
        return w == null ? 0 : reopen(level, w, -1, true);
    }
}
