package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [restart432] The town's buildings under way kept over a restart: a shop, a tavern, a school, an inn.
 *
 * <p>A house was (HomeSites), a row was (TerraceRows), and what an age asks for was (AgeSites); nothing else. The world closed with
 * the walls of a shop half up, the town forgot where it had been putting it, chose another lot for it when it opened again, and
 * the first one stood there without a roof for good. A city of three hundred lost its first shop so, on the only morning in a
 * month that it could pay for one.
 *
 * <p>The lot is noted when it is chosen, and let go when the building is up or its lot given up. What an older world has already lost
 * is found again: walls standing on one of the plan's lots just where the drawing puts them, with no roof and nobody's name to them.
 */
public final class WorksBegun {
    private WorksBegun() {}

    private static final String NOTE = "works.begun.";
    /** Looks for walls left standing, a building of each town a run of the server. */
    private static final int LOOKS = 3;
    private static final Map<String, Integer> LOOKED = new ConcurrentHashMap<>();
    /** When a noted lot whose ground had not come in yet was first asked for (another is not looked for meanwhile). */
    private static final Map<String, Long> ASKED = new ConcurrentHashMap<>();
    private static final long PATIENCE = 2400L;

    static void resetForTests() {
        LOOKED.clear();
        ASKED.clear();
    }

    /** The buildings this keeps: those on a lot of the plan that nothing else remembers. */
    static boolean keeps(@Nullable String project) {
        return project != null && Villages.usesALot(project) && !HomeSites.isHouse(project) && !TerraceRows.isRow(project)
            && !AgeSites.ASKED.contains(project) && !project.equals("colony") && !project.equals("storehouse") && !project.equals("guesthouse");
    }

    static void keep(UUID village, String project, Villages.Site site) {
        if (!keeps(project)) return;
        BlockPos a = site.anchor();
        Ledger.note(village, NOTE + project, a.getX() + "," + a.getY() + "," + a.getZ() + "," + site.facing().get3DDataValue() + "," + site.radius());
    }

    /** It is up, or its lot given up. */
    static void letGo(UUID village, String project) {
        if (!keeps(project)) return;
        ASKED.remove(village + project);
        if (Ledger.note(village, NOTE + project) != null) Ledger.forget(village, NOTE + project);
    }

    @Nullable
    private static Villages.Site noted(UUID village, String project) {
        String raw = Ledger.note(village, NOTE + project);
        if (raw == null || raw.isEmpty()) return null;
        try {
            String[] p = raw.split(",");
            return new Villages.Site(new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])),
                Direction.from3DDataValue(Integer.parseInt(p[3])), Integer.parseInt(p[4]));
        } catch (RuntimeException e) {
            Ledger.forget(village, NOTE + project);
            return null;
        }
    }

    /** The lots of all of them (HomeSites.begun): nothing else goes up on or against one. */
    static void noted(UUID village, Map<String, Villages.Site> out) {
        for (String k : new ArrayList<>(Ledger.notes(village).keySet())) {
            if (!k.startsWith(NOTE)) continue;
            String project = k.substring(NOTE.length());
            Villages.Site s = noted(village, project);
            if (s != null) out.put(project, s);
        }
    }

    /** Is its ground still coming in after a restart (no other lot for it meanwhile)? */
    static boolean waits(UUID village, String project, long now) {
        if (!keeps(project) || Ledger.note(village, NOTE + project) == null) return false;
        long since = ASKED.computeIfAbsent(village + project, k -> now);
        return now >= since && now - since < PATIENCE;
    }

    /** The lot of a building begun before a restart: its ground again. One of which next to nothing was laid is let go. */
    @Nullable
    static Villages.Site kept(ServerLevel level, UUID village, String project) {
        if (!keeps(project)) return null;
        Villages.Site site = noted(village, project);
        if (site == null) return null;
        // (And nothing taken down: it is the wall's.) [line483] Not one with walls of its own there, off the wall's columns: the wall goes round it, as
        // round any other. Its line had been moved over a block of flats half up; they were struck off, and a granary set out in the shell of them.
        if (onTheWall(village, project, site)) {
            if (!Arrived.at(level, site.anchor())) return null;
            if (ofItsOwn(level, village, project, site) < 12) { letGo(village, project); return null; }
        }
        if (onABuilding(village, project, site)) { letGo(village, project); takenDown(level, village, project, site); return null; }
        if (!Arrived.at(level, site.anchor())) return null;                 // its ground not here yet: asked again
        // [levelled439] Its ground made level for it is work done too: the town's hands dug a block of flats' plot out of a hillside, the world was
        // closed before a wall stood on it, and they began on another somewhere else, three times over.
        if (standing(level, project, site)[0] < 12 && !levelled(level, project, site)) { letGo(village, project); takenDown(level, village, project, site); return null; }
        return site;
    }

    /** [doors474] Is it across the ring of the town's wall, where no lot is ever given? */
    private static boolean onTheWall(UUID village, String project, Villages.Site site) {
        Villages.Village v = Villages.get(village);
        if (v == null) return false;
        int[] b = box(HomeSites.drawing(project), site.anchor(), site.facing());
        return CastleWall.onRing(village, site.anchor().getX() - v.centre().getX(), site.anchor().getZ() - v.centre().getZ(), (b[2] - b[0]) / 2, (b[3] - b[1]) / 2);
    }

    /** [line483] How many of its blocks stand where its drawing puts them, clear of the columns the town's wall stands on. */
    private static int ofItsOwn(ServerLevel level, UUID village, String project, Villages.Site site) {
        Villages.Village v = Villages.get(village);
        int n = 0;
        if (v != null) for (BuildGoal.Placement p : BuildGoal.plan(HomeSites.drawing(project), site.anchor(), site.facing(), Math.max(site.radius(), 13))) {
            if (p.part() == BuildGoal.Part.BLOCK && p.pos().getY() > site.anchor().getY() && wall(level.getBlockState(p.pos()))
                && !CastleWall.onWall(village, v.centre(), p.pos())) n++;
        }
        return n;
    }

    /** [rubble453] What was laid of it is not left there. */
    private static void takenDown(ServerLevel level, UUID village, String project, Villages.Site site) {
        for (Ledger.Building b : Ledger.buildings(village)) if (b.anchor().equals(site.anchor())) return;
        Restore.abandoned(village, new Ledger.Building(HomeSites.drawing(project), site.anchor(), site.facing()), level.getGameTime());
    }

    /** How many of its walls' blocks stand where its drawing puts them, and how many it has. */
    private static int[] standing(ServerLevel level, String project, Villages.Site site) {
        int laid = 0, all = 0;
        for (BuildGoal.Placement p : BuildGoal.plan(HomeSites.drawing(project), site.anchor(), site.facing(), Math.max(site.radius(), 13))) {
            if (p.part() != BuildGoal.Part.BLOCK || p.pos().getY() <= site.anchor().getY()) continue;
            all++;
            if (wall(level.getBlockState(p.pos()))) laid++;
        }
        return new int[]{ laid, all };
    }

    /** [deep433] Is a floor at this height down at the bottom of the world, where no town has its ground? */
    static boolean tooDeep(net.minecraft.world.level.Level level, int floor) {
        return floor <= level.getMinBuildHeight() + 2;
    }

    /** [levelled439] Is the ground under it level at its floor (all but a cell in twenty)? */
    private static boolean levelled(ServerLevel level, String project, Villages.Site site) {
        int[] b = box(HomeSites.drawing(project), site.anchor(), site.facing());
        int all = 0, off = 0;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = b[0]; x <= b[2]; x++) for (int z = b[1]; z <= b[3]; z++) {
            at.set(x, site.anchor().getY(), z);
            if (!Arrived.here(level, at)) return true;                      // not all of it here to be seen: kept
            all++;
            if (level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) != site.anchor().getY()) off++;
        }
        return off * 20 <= all;
    }

    /** Something somebody laid, and not the world's own. */
    private static boolean wall(BlockState st) {
        // [doors474] The red desert's hills are terracotta, and that read as somebody's walls: a villa, a house and an infirmary were "taken up again"
        // three blocks down inside a hill and on the bed of a lake, where not a block of theirs had ever been laid.
        if (Terraform.earth(st)) return false;
        // Nor is a field, its ploughland and what stands on it: an infirmary was taken up again in the middle of somebody's wheat.
        if (st.is(Blocks.FARMLAND) || st.is(Blocks.DIRT_PATH) || st.getBlock() instanceof net.minecraft.world.level.block.BushBlock
            || !st.is(BlockTags.LOGS) && Terraform.growth(st)) return false;
        return !st.isAir() && st.getFluidState().isEmpty() && !st.canBeReplaced() && !st.is(BlockTags.DIRT) && !st.is(BlockTags.BASE_STONE_OVERWORLD)
            && !st.is(BlockTags.SAND) && !st.is(BlockTags.LEAVES) && !st.is(Blocks.GRAVEL) && !st.is(Blocks.SANDSTONE) && !st.is(Blocks.BEDROCK);
    }

    // ------------------------------------------------------------------ what an older world has already lost

    /**
     * Walls of this building left standing on one of the plan's lots by a restart of an older world, or null. Looked for when it is
     * next to have a lot, three times at most: a few blocks of each lot's first course above the floor, and the whole of it only
     * where those stand.
     */
    @Nullable
    static Villages.Site lost(ServerLevel level, Villages.Village v, String project, List<TownPlan.Lot> places) {
        if (!keeps(project)) return null;
        UUID id = v.id();
        if (LOOKED.merge(id + project, 1, Integer::sum) > LOOKS) return null;
        String drawing = HomeSites.drawing(project);
        int[] half = BuildGoal.footprint(drawing);
        Map<Direction, List<BlockPos>> walls = new HashMap<>();
        for (TownPlan.Lot lot : places) {
            if (half[0] > lot.halfAcross() || half[1] > lot.halfDeep() || !CityGrowth.laidOut(id, lot)) continue;
            if (CastleWall.keptOff(id, lot)) continue;                       // [doors474] the town's own wall, three thick, read as two sides of a windmill
            int x = v.centre().getX() + lot.x(), z = v.centre().getZ() + lot.z();
            if (!Arrived.here(level, x >> 4, z >> 4)) continue;
            Direction back = Villages.direction(lot.back());
            List<BlockPos> course = walls.computeIfAbsent(back, d -> {
                List<BlockPos> out = new ArrayList<>();
                for (BuildGoal.Placement p : BuildGoal.plan(drawing, BlockPos.ZERO, d, 13)) {
                    if (p.part() == BuildGoal.Part.BLOCK && p.pos().getY() == 1) out.add(p.pos());
                }
                return out;
            });
            if (course.size() < 12) continue;
            int out = Math.max(half[0], half[1]) + 1;
            // [deep433] All of its ground in the world: a corner that is not reads as the bottom of it, and the bedrock there, square and solid,
            // was taken for the walls of a tavern a restart had left standing: its crew was sent to clear the ground for it.
            if (!Arrived.here(level, x + out >> 4, z + out >> 4) || !Arrived.here(level, x - out >> 4, z - out >> 4)
                || !Arrived.here(level, x + out >> 4, z - out >> 4) || !Arrived.here(level, x - out >> 4, z + out >> 4)) continue;
            int ground = BuildGoal.groundTop(level, x + out, z + out);
            if (tooDeep(level, ground)) continue;
            for (int y = ground + 3; y >= ground - 3; y--) {
                int miss = 0;
                for (int i = 0; i < course.size() && miss * 4 <= course.size(); i++) {
                    BlockPos w = course.get(i).offset(x, y, z);
                    if (!Arrived.here(level, w.getX() >> 4, w.getZ() >> 4) || !wall(level.getBlockState(w))) miss++;
                }
                if (miss * 4 > course.size()) continue;
                Villages.Site site = new Villages.Site(new BlockPos(x, higher(level, drawing, x, y, z, back) ? y + 1 : y, z), back, 0);
                if (onABuilding(id, project, site) || !nobodys(level, id, project, site, course) || goesOn(level, project, site, y)) continue;
                int[] s = standing(level, project, site);
                if (s[0] < 12 && site.anchor().getY() == y || s[0] * 10 >= s[1] * 9) continue;          // (all but done: somebody's finished building, not this one)
                if (roofed(level, site)) continue;
                com.mojang.logging.LogUtils.getLogger().info("[MCA-BUILD] {}: the walls of a {} left standing at {}, {}, {} ({} of {} blocks): taken up again",
                    Villages.name(id), project, x, site.anchor().getY(), z, s[0], s[1]);
                return site;
            }
        }
        return null;
    }

    /** Tests: the lot this building was begun on, as a town opened again finds it, or null. */
    @Nullable
    public static Villages.Site keptForTests(ServerLevel level, UUID village, String project) { return kept(level, village, project); }

    /** Tests: the walls of this building found standing on one of the plan's lots now, or null. */
    @Nullable
    public static Villages.Site lostForTests(ServerLevel level, UUID village, String project) {
        LOOKED.clear();
        Villages.Village v = Villages.get(village);
        return v == null ? null : lost(level, v, project, new ArrayList<>(Quarters.candidates(village, HomeSites.drawing(project))));
    }

    /**
     * [twice463] Were these walls begun a block higher than where they were first made out? The bottom course of a building is a ring like the next one
     * up, and is the whole of what stands when it has just been begun: a cafe was taken up again a block under its own floor, and built through it,
     * tables, benches and all. The floor tells: it is laid where the building was begun, and there is earth at the height below.
     */
    private static boolean higher(ServerLevel level, String drawing, int x, int y, int z, Direction back) {
        int here = 0, over = 0;
        for (BuildGoal.Placement p : BuildGoal.plan(drawing, BlockPos.ZERO, back, 13)) {
            if (p.part() != BuildGoal.Part.BLOCK || p.pos().getY() != -1) continue;
            BlockPos at = p.pos().offset(x, y, z);
            if (wall(level.getBlockState(at))) here++;
            if (wall(level.getBlockState(at.above()))) over++;
        }
        return over > here;
    }

    /**
     * [line483] Does what stands there go on past this drawing, just outside its ground at the height of its first course? Then it is a piece of something
     * bigger: one corner of a block of flats, a course high, was taken for a granary's four walls.
     */
    private static boolean goesOn(ServerLevel level, String project, Villages.Site site, int y) {
        int[] b = box(HomeSites.drawing(project), site.anchor(), site.facing());
        int n = 0;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = b[0] - 1; x <= b[2] + 1; x++) for (int z = b[1] - 1; z <= b[3] + 1; z++) {
            if (x >= b[0] && x <= b[2] && z >= b[1] && z <= b[3]) continue;
            at.set(x, y + 1, z);
            if (Arrived.here(level, at) && wall(level.getBlockState(at))) n++;
        }
        return n > 3;
    }

    /** Is it under a roof already (something laid over the middle of it, three to ten blocks up)? Then it is no walls left standing. */
    private static boolean roofed(ServerLevel level, Villages.Site site) {
        int over = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 2; dy <= 10; dy++) {
                    if (wall(level.getBlockState(site.anchor().offset(dx, dy, dz)))) { over++; break; }
                }
            }
        }
        return over >= 5;
    }

    /**
     * Does one of the town's buildings stand on this ground already, at whatever height? (The upper floor of a cottage built into a bank
     * is seven blocks square with a wall all round it, as the shop's first course is.)
     */
    private static boolean onABuilding(UUID village, String project, Villages.Site site) {
        int[] mine = box(HomeSites.drawing(project), site.anchor(), site.facing());
        for (Ledger.Building b : Ledger.buildings(village)) {
            if (b.structure().equals("fortify")) continue;                  // (the wall rings the whole of it)
            int[] its = box(b.structure(), b.anchor(), b.facing());
            if (meet(mine, its)) return true;
        }
        return NextTown.stands(village, new int[]{ mine[0], mine[2], mine[1], mine[3] });     // [next467] a school's walls, taken up again through the next town's terrace
    }

    private static boolean meet(int[] a, int[] b) {
        return a[0] <= b[2] && b[0] <= a[2] && a[1] <= b[3] && b[1] <= a[3];
    }

    private static int[] box(String drawing, BlockPos a, Direction facing) {
        int[] half = BuildGoal.footprint(drawing);
        boolean turned = facing.getAxis() == Direction.Axis.X;
        int hx = turned ? half[1] : half[0], hz = turned ? half[0] : half[1];
        return new int[]{ a.getX() - hx, a.getZ() - hz, a.getX() + hx, a.getZ() + hz };
    }

    /** Nobody's: no player's, none that some hand of the town is raising or has the lot of, and not on the villagers' ground. */
    private static boolean nobodys(ServerLevel level, UUID village, String project, Villages.Site site, List<BlockPos> course) {
        BlockPos a = site.anchor();
        // [next467] Nor on any of the ground of another going up, however far its middle: the walls of a terrace, a few courses high, were taken for an
        // academy's, six blocks from the terrace's own middle, and an academy was built through its houses while they were being raised.
        int[] mine = box(HomeSites.drawing(project), a, site.facing());
        for (Map<String, Villages.Site> going : List.of(Villages.sitesOf(village), HomeSites.begun(village))) {
            for (Map.Entry<String, Villages.Site> e : going.entrySet()) {
                Villages.Site s = e.getValue();
                if (near(s.anchor(), a)) return false;
                if (e.getKey().equals(project) || Footways.skip(e.getKey())) continue;
                if (meet(mine, box(HomeSites.drawing(e.getKey()), s.anchor(), s.facing()))) return false;
            }
        }
        for (BlockPos c : course) if (PlayerBlocks.placed(level, c.offset(a))) return false;
        return !VanillaVillages.theirs(level, a);
    }

    private static boolean near(BlockPos a, BlockPos b) {
        return Math.abs(a.getX() - b.getX()) < 6 && Math.abs(a.getZ() - b.getZ()) < 6;
    }
}
