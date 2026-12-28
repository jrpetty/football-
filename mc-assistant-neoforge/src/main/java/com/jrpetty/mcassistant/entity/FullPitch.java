package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [sports6] The full-size football pitch: the town's later ambition, after its five-a-side cage (Pitch). An Iron Age town of
 * sixty with its cage and a hundred and fifty coins in the treasury claims a level stretch of land beyond its streets
 * (SportVenues.claim: nothing built on it, nearest the heart) and lays it out of its stores a little at a time
 * (SportVenues.lay): levelled and turfed, then marked (the touchlines and goal lines, the halfway line, the centre circle,
 * the penalty boxes and goal areas, the spots, the arcs and the corners), then fitted (goals seven wide and two high with
 * the tailor's nets behind, a flag at each corner, a bench every few blocks down each touchline for whoever comes).
 *
 * <p>Thirty-one wide and forty-seven long inside its lines (a real pitch, two-fifths size): room for eleven a side, with
 * throw-ins, corners, goal kicks and offside (FootballPlay). Once its goals are up, the rest day's match is played on it
 * when the town can turn out seven a side or more (Football.venue); the cage keeps the children's games and the smaller
 * matches.
 */
public final class FullPitch {

    private FullPitch() {}

    public static final String STRUCTURE = "fullpitch";
    public static final int HALF_WIDE = 15, HALF_LONG = 23, BAR = 2, POST = 3, BOX_WIDE = 8, BOX_DEEP = 7, AREA_WIDE = 4, AREA_DEEP = 2, CIRCLE = 4;
    /** The ball's middle between the posts (their inner faces at 2.875, less the ball's radius); the penalty spot off the line. */
    public static final double MOUTH = 2.6, SPOT = 5.0;

    private static final Map<UUID, Long> TENDED = new ConcurrentHashMap<>();

    public static void resetForTests() {
        TENDED.clear();
    }

    @Nullable
    public static Ledger.Building of(@Nullable UUID village) {
        if (village == null) return null;
        for (Ledger.Building b : Ledger.buildings(village)) if (b.structure().equals(STRUCTURE)) return b;
        return null;
    }

    /** Does the town want its full-size pitch: sixty folk, iron, its cage, a hundred and fifty coins, and none yet. */
    public static boolean wanted(UUID village, int folk) {
        return folk >= SportVenues.FULL_FOLK && Villages.ageOf(village).ordinal() >= Villages.Age.IRON.ordinal() && Pitch.of(village) != null
            && EconomyEra.means(village, SportVenues.FULL_COINS) && of(village) == null;   // [eras] coin, or goods where there is none
    }

    public static String why(UUID village) {
        return "a full-size football pitch beyond the streets, eleven a side, now the town has " + Villages.headcount(village)
            + " folk and its cage is too small for the league";
    }

    /** The plan of a built pitch. */
    public static SportVenues.Plan plan(Ledger.Building b) {
        return SportVenues.fullPitch(b.anchor(), b.facing(), true);
    }

    /** Are its goals up (a pitch to play a match on)? */
    public static boolean ready(ServerLevel level, Ledger.Building b) {
        if (!Arrived.at(level, b.anchor())) return false;
        for (int end : new int[]{ -1, 1 }) {
            BlockPos post = SportVenues.at(b.anchor(), b.facing(), POST, end * HALF_LONG);
            if (!level.getBlockState(post).is(net.minecraft.tags.BlockTags.FENCES)) return false;
            if (!level.getBlockState(post.above(BAR)).is(net.minecraft.tags.BlockTags.FENCES)) return false;
        }
        return true;
    }

    /**
     * Every quarter of a minute (SportVenues.tend): the ground claimed when the town first wants it, then a little more of it
     * laid, not while a match is on it.
     */
    static void tend(ServerLevel level, Villages.Village v) {
        Ledger.Building b = of(v.id());
        if (b == null) {
            if (!wanted(v.id(), Villages.headcount(v.id()))) return;
            Object[] site = SportVenues.claim(level, v, HALF_WIDE + 4, HALF_LONG + 4, 60, 150);
            if (site == null) return;
            BlockPos at = (BlockPos) site[0];
            Ledger.built(v.id(), STRUCTURE, at, (Direction) site[1]);
            SportVenues.keepClaims(v);
            Villages.tell(v.id(), level.getDayTime() / 24000L, "the town claimed the ground for a full-size football pitch at " + at.getX() + ", " + at.getZ()
                + ": " + why(v.id()));
            return;
        }
        if (!Land.areaLoaded(level, b.anchor(), 24) || Football.on(v.id())) return;
        SportVenues.lay(level, v, plan(b), "the big football pitch", 10);
    }

    /** How it is coming on, in a line (the books). */
    public static String status(ServerLevel level, UUID village) {
        Ledger.Building b = of(village);
        if (b == null) {
            return "No full-size pitch yet (an Iron Age town of " + SportVenues.FULL_FOLK + " with its cage and "
                + EconomyEra.meansWords(village, SportVenues.FULL_COINS) + " claims the ground for one).";
        }
        if (!Arrived.at(level, b.anchor())) return "The full-size pitch: out of sight just now.";
        int[] p = SportVenues.progress(level, plan(b));
        return "The full-size pitch at " + b.anchor().getX() + ", " + b.anchor().getZ() + ": " + (p[0] >= p[1] ? "finished" : p[0] * 100 / Math.max(1, p[1]) + "% laid")
            + (ready(level, b) ? ", its goals up." : ".");
    }
}
