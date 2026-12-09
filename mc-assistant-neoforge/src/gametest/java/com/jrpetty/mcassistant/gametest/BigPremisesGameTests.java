package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.Showcase;
import com.jrpetty.mcassistant.entity.BuildingAudit;
import com.jrpetty.mcassistant.entity.goal.Blueprints;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BrewingStandBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * [bigdesign] The bigger premises stood up in the world (tools/premises_design.py): every trade's "_large" and "_grand"
 * stamped as the showcase stamps a building, on flat ground of its own, and then looked over as a player and a folk
 * would look it over:
 * <ul>
 * <li><b>it stands</b>: every block the drawing has is there, and the building audit (BuildingAudit, the town's own
 *     look-over) finds nothing of its bar in it: nothing floating, no hole in a floor, no dark room, no door missing or
 *     blocked, no chest that will not open, no gap in the roof;</li>
 * <li><b>lit</b>: everywhere a folk stands indoors (in behind its walls, under its roof) has a lamp's light of eight or
 *     more at its feet or its head, so nothing spawns in it;</li>
 * <li><b>got about</b>: every place to stand indoors is walked to from the street, in at the front door, through the
 *     doors and up the stairs (a flood through the blocks as they stand, doors passed, a step up, a drop of three);</li>
 * <li><b>its working parts there</b>: each counter cask, chest, oven, smoker, brewing stand, bed, bench, desk, anvil,
 *     grindstone, loom, cauldron and hearth the drawing has stands where it is drawn, the shop's counters are the ones
 *     Cafe.counters finds, every table has its chair facing it as DiningPlaces reads a table, and the street door the
 *     town takes (TownLife.fittings) is the one at the front, not the delivery door at the back.</li>
 * </ul>
 * <p>On ground of their own: x 7,300,000 to 7,301,000, z 73,000.
 */
@GameTestHolder("mc_assistant")
@PrefixGameTestTemplate(false)
public class BigPremisesGameTests {

    private static final String EMPTY = "empty";
    private static final int X = 7300000, Z = 73000, GAP = 40;

    /** The trades whose premises grow (BigPremisesTest.GROWS): each tier that is drawn is stood up. */
    static final List<String> TRADES = List.of("shop", "store", "restaurant", "cafe", "tavern", "bakery", "brewery", "inn",
        "smithy", "workshop", "bank", "postoffice", "auction", "tradingpost", "market");

    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "bpg01_large")
    public static void bpg01_the_large_premises_stand(GameTestHelper helper) {
        standAll(helper, Blueprints.LARGE, 0);
    }

    @GameTest(template = EMPTY, timeoutTicks = 1200, batch = "bpg02_grand")
    public static void bpg02_the_grand_premises_stand(GameTestHelper helper) {
        standAll(helper, Blueprints.GRAND, 80);
    }

    private static void standAll(GameTestHelper helper, String tier, int dz) {
        ServerLevel level = helper.getLevel();
        Kit.reset(level);
        List<String> names = new ArrayList<>();
        for (String t : TRADES) if (Blueprints.has(t + tier)) names.add(t + tier);
        helper.assertTrue(names.size() >= 4, "the tiers drawn: " + names);
        int z = Z + dz, x1 = X + GAP * names.size();
        Kit.hold(level, (X + x1) / 2, z, (x1 - X) / 2 + 30);
        Kit.prepare(level, (X + x1) / 2, z, (x1 - X) / 2 + 30);
        int y = Kit.surface(level, X, z).getY();
        stage(level, X - 20, x1 + 20, z - 20, z + 20, y);
        List<BlockPos> anchors = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            BlockPos at = new BlockPos(X + GAP * i, y, z);
            BuildGoal.stamp(level, names.get(i), at, Direction.NORTH, 13, Showcase.painter(Showcase.OAK));
            anchors.add(at);
        }
        // Light to settle (the light engine works through what was set down a tick at a time).
        helper.runAfterDelay(100, () -> {
            Kit.Expect ok = new Kit.Expect();
            for (int i = 0; i < names.size(); i++) lookOver(level, names.get(i), anchors.get(i), ok);
            if (ok.clean()) helper.succeed(); else helper.fail(ok.summary());
        });
    }

    /** Flat ground: grass over dirt at y - 1, open air above to y + 34. */
    static void stage(ServerLevel level, int x0, int x1, int z0, int z1, int y) {
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                level.setBlock(new BlockPos(x, y - 2, z), Blocks.DIRT.defaultBlockState(), 2 | 16);
                level.setBlock(new BlockPos(x, y - 1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2 | 16);
                for (int h = 0; h <= 34; h++) {
                    BlockPos p = new BlockPos(x, y + h, z);
                    if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                }
            }
        }
    }

    static void lookOver(ServerLevel level, String name, BlockPos at, Kit.Expect ok) {
        List<BuildGoal.Placement> plan = BuildGoal.plan(name, at, Direction.NORTH, 13);
        Map<BlockPos, BuildGoal.Placement> mine = new HashMap<>();
        for (BuildGoal.Placement p : plan) if (p.part() != BuildGoal.Part.CLEAR) mine.put(p.pos(), p);
        // ---- it stands: every block drawn is there; the audit's bar is clear
        int missing = 0;
        String firstMissing = "";
        for (BuildGoal.Placement p : mine.values()) {
            if (p.part() == BuildGoal.Part.DOOR || p.part() == BuildGoal.Part.FLOWER || p.part() == BuildGoal.Part.CARPET) continue;
            if (level.getBlockState(p.pos()).isAir()) {
                if (missing++ == 0) firstMissing = p.part() + " " + p.style() + " at " + p.pos().subtract(at).toShortString();
            }
        }
        ok.that(missing == 0, name + ": every block drawn is there (" + missing + " missing" + (missing > 0 ? ", first " + firstMissing : "") + ")");
        BuildingAudit.Report r = new BuildingAudit.Report();
        BuildingAudit.building(level, null, name, name, at, Direction.NORTH, r);
        List<String> bar = new ArrayList<>();
        for (String k : BuildingAudit.BAR) if (r.count(k) > 0) bar.add(k + " " + r.count(k) + " " + r.examples.getOrDefault(k, List.of()));
        if (r.count("dark") > 0) bar.add("dark " + r.count("dark") + " " + r.examples.getOrDefault("dark", List.of()));
        ok.that(bar.isEmpty(), name + ": the audit finds nothing of its bar (" + bar + ")");
        // ---- got about, and lit: the floors indoors, each walked to from the street and lit
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE, top = at.getY();
        for (BlockPos p : mine.keySet()) {
            x0 = Math.min(x0, p.getX()); x1 = Math.max(x1, p.getX());
            z0 = Math.min(z0, p.getZ()); z1 = Math.max(z1, p.getZ());
            top = Math.max(top, p.getY());
        }
        BlockPos door = frontDoor(mine, at);
        ok.that(door != null, name + ": a street door at the front");
        if (door == null) return;
        Set<BlockPos> reach = walk(level, door.south(), x0 - 2, x1 + 2, z0 - 2, z1 + 2, at.getY() - 1, top + 2);
        Set<BlockPos> floors = new HashSet<>();
        for (BuildGoal.Placement p : mine.values()) {
            if (p.part() != BuildGoal.Part.BLOCK || p.style() == Blueprints.Style.SOIL) continue;
            BlockPos feet = p.pos().above();
            if (mine.containsKey(feet) && mine.get(feet).part() != BuildGoal.Part.CARPET) continue;
            if (!stand(level, feet) || !indoors(level, mine, feet, x0, x1, z0, z1, top)) continue;
            if (BuildGoal.isRoof(p.style())) continue;                  // a chair's seat, a step: not a floor
            floors.add(feet);
        }
        floors.removeAll(roofSpace(floors, reach, mine));
        int lost = 0, dim = 0;
        String firstLost = "", firstDim = "";
        for (BlockPos feet : floors) {
            if (!reach.contains(feet)) {
                if (lost++ == 0) firstLost = feet.subtract(at).toShortString();
            }
            int light = Math.max(level.getBrightness(LightLayer.BLOCK, feet), level.getBrightness(LightLayer.BLOCK, feet.above()));
            if (light < 8) {
                if (dim++ == 0) firstDim = feet.subtract(at).toShortString() + " (" + light + ")";
            }
        }
        ok.that(lost == 0, name + ": every floor indoors walked to from the front door (" + lost + " not" + (lost > 0 ? ", first " + firstLost : "") + ")");
        ok.that(dim == 0, name + ": every floor indoors lit to eight or more (" + dim + " darker" + (dim > 0 ? ", first " + firstDim : "") + ")");
        // ---- its working parts, where they are drawn
        int parts = 0, wrong = 0;
        String firstWrong = "";
        for (BuildGoal.Placement p : mine.values()) {
            Class<? extends Block> want = switch (p.part()) {
                case BARREL -> BarrelBlock.class;
                case CHEST -> ChestBlock.class;
                case FURNACE -> net.minecraft.world.level.block.FurnaceBlock.class;
                case SMOKER -> net.minecraft.world.level.block.SmokerBlock.class;
                case BREWING -> BrewingStandBlock.class;
                case BED -> BedBlock.class;
                case CRAFTING_TABLE -> net.minecraft.world.level.block.CraftingTableBlock.class;
                case LECTERN -> net.minecraft.world.level.block.LecternBlock.class;
                case ANVIL -> AnvilBlock.class;
                case GRINDSTONE -> net.minecraft.world.level.block.GrindstoneBlock.class;
                case LOOM -> net.minecraft.world.level.block.LoomBlock.class;
                case CAULDRON -> net.minecraft.world.level.block.AbstractCauldronBlock.class;
                case CAMPFIRE -> CampfireBlock.class;
                default -> null;
            };
            if (want == null) continue;
            parts++;
            if (!want.isInstance(level.getBlockState(p.pos()).getBlock()) && wrong++ == 0) {
                firstWrong = p.part() + " at " + p.pos().subtract(at).toShortString() + " is " + level.getBlockState(p.pos());
            }
        }
        ok.that(parts > 0 && wrong == 0, name + ": its " + parts + " working parts where they are drawn" + (wrong > 0 ? " (" + wrong + " not, first " + firstWrong + ")" : ""));
        Ledger.Building b = new Ledger.Building(name, at, Direction.NORTH);
        int casks = 0;
        for (BuildGoal.Placement p : mine.values()) if (p.part() == BuildGoal.Part.BARREL && !mine.containsKey(p.pos().above())) casks++;
        int counters = com.jrpetty.mcassistant.entity.Cafe.counters(b).size();
        ok.that(counters == casks, name + ": the counters the shop finds (" + counters + ") are its casks with nothing on them (" + casks + ")");
        BlockPos taken = com.jrpetty.mcassistant.entity.TownLife.fittings(b).door();
        ok.that(door.equals(taken), name + ": the town's street door " + (taken == null ? "none" : taken.subtract(at).toShortString())
            + " is the front door " + door.subtract(at).toShortString());
        int drawnTables = 0, tables = 0;
        for (BuildGoal.Placement p : mine.values()) {
            if (p.part() != BuildGoal.Part.FENCE) continue;
            BuildGoal.Placement cloth = mine.get(p.pos().above());
            if (cloth == null || cloth.part() != BuildGoal.Part.CARPET) continue;
            drawnTables++;
            if (seated(level, p.pos())) tables++;
        }
        ok.that(tables == drawnTables, name + ": every table (" + drawnTables + ") with a chair facing it as the dining room reads it (" + tables + ")");
        Kit.log("[VT] bigdesign " + name + ": " + mine.size() + " blocks, " + reach.size() + " places walked, " + parts + " working parts, "
            + counters + " counters, " + tables + " tables, door " + door.subtract(at).toShortString());
    }

    /** The roof space: floors shut in under the roof with no way in and nothing in them (no door, no lamp, no
     *  furniture of any kind beside them), which nobody is meant to walk or light; a room shut off with anything in it
     *  stays a room (and fails as one). */
    static Set<BlockPos> roofSpace(Set<BlockPos> floors, Set<BlockPos> reach, Map<BlockPos, BuildGoal.Placement> mine) {
        Set<BlockPos> out = new HashSet<>(), seen = new HashSet<>();
        for (BlockPos start : floors) {
            if (!seen.add(start)) continue;
            List<BlockPos> part = new ArrayList<>();
            ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(start));
            boolean used = false;
            while (!todo.isEmpty()) {
                BlockPos p = todo.poll();
                part.add(p);
                if (reach.contains(p)) used = true;
                for (BlockPos q : List.of(p, p.above(), p.north(), p.south(), p.east(), p.west(), p.north().above(),
                        p.south().above(), p.east().above(), p.west().above())) {
                    BuildGoal.Placement f = mine.get(q);
                    if (f != null && f.part() != BuildGoal.Part.BLOCK && f.part() != BuildGoal.Part.WINDOW && f.part() != BuildGoal.Part.CLEAR) used = true;
                }
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    for (int dy = -1; dy <= 1; dy++) {
                        BlockPos n = p.relative(d).above(dy);
                        if (floors.contains(n) && seen.add(n)) todo.add(n);
                    }
                }
            }
            if (!used) out.addAll(part);
        }
        return out;
    }

    /** The front door: of the doors on its lowest floor, the one furthest to the front (the south, for a building whose
     *  back is to the north). */
    static BlockPos frontDoor(Map<BlockPos, BuildGoal.Placement> mine, BlockPos at) {
        BlockPos best = null;
        for (BuildGoal.Placement p : mine.values()) {
            if (p.part() != BuildGoal.Part.DOOR) continue;
            BlockPos d = p.pos();
            if (best == null || d.getY() < best.getY() || d.getY() == best.getY() && d.getZ() > best.getZ()
                    || d.getY() == best.getY() && d.getZ() == best.getZ() && d.getX() < best.getX()) best = d;
        }
        return best;
    }

    /** A chair beside the post, the right way up, its back away from the post (DiningPlaces.seatFacing). */
    static boolean seated(ServerLevel level, BlockPos post) {
        if (!(level.getBlockState(post).getBlock() instanceof FenceBlock)) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos c = post.relative(d);
            BlockState s = level.getBlockState(c);
            if (!(s.getBlock() instanceof StairBlock) || s.getValue(StairBlock.HALF) != Half.BOTTOM) continue;
            if (c.relative(s.getValue(StairBlock.FACING).getOpposite()).equals(post)) return true;
        }
        return false;
    }

    /** Somebody walks through it: air, a door, a rug, a ladder, a flower, an open gate. */
    static boolean passable(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.getBlock() instanceof DoorBlock || s.getBlock() instanceof LadderBlock || s.is(BlockTags.WOOL_CARPETS)) return true;
        if (s.getBlock() instanceof FenceGateBlock) return true;
        return s.getCollisionShape(level, p).isEmpty() && !(s.getBlock() instanceof net.minecraft.world.level.block.LanternBlock);
    }

    static boolean stand(ServerLevel level, BlockPos feet) {
        if (!passable(level, feet) || !passable(level, feet.above())) return false;
        if (level.getBlockState(feet).getBlock() instanceof LadderBlock || level.getBlockState(feet.below()).getBlock() instanceof LadderBlock) return true;
        BlockState under = level.getBlockState(feet.below());
        return !under.getCollisionShape(level, feet.below()).isEmpty() && !(under.getBlock() instanceof DoorBlock);
    }

    /** Every place to stand got to from here: across, a step up, a drop of three, up and down ladders. */
    static Set<BlockPos> walk(ServerLevel level, BlockPos from, int x0, int x1, int z0, int z1, int y0, int y1) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        if (stand(level, from)) { seen.add(from); todo.add(from); }
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            List<BlockPos> next = new ArrayList<>();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = p.relative(d);
                if (n.getX() < x0 || n.getX() > x1 || n.getZ() < z0 || n.getZ() > z1) continue;
                next.add(n);
                if (passable(level, p.above(2))) next.add(n.above());
                for (int down = 1; down <= 3; down++) {
                    if (!passable(level, n.below(down - 1)) || !passable(level, n.below(down - 2))) break;
                    next.add(n.below(down));
                }
            }
            if (level.getBlockState(p).getBlock() instanceof LadderBlock || level.getBlockState(p.above()).getBlock() instanceof LadderBlock) next.add(p.above());
            if (level.getBlockState(p).getBlock() instanceof LadderBlock || level.getBlockState(p.below()).getBlock() instanceof LadderBlock) next.add(p.below());
            for (BlockPos q : next) {
                if (q.getY() < y0 || q.getY() > y1 || seen.contains(q) || !stand(level, q)) continue;
                seen.add(q);
                todo.add(q);
            }
        }
        return seen;
    }

    /** In behind the walls and under the roof: something drawn over the head, and a wall (or a door) at head height
     *  every way across before the building's edge. */
    static boolean indoors(ServerLevel level, Map<BlockPos, BuildGoal.Placement> mine, BlockPos feet, int x0, int x1, int z0, int z1, int top) {
        boolean roof = false;
        for (int y = feet.getY() + 2; y <= top; y++) if (mine.containsKey(new BlockPos(feet.getX(), y, feet.getZ())) && !level.getBlockState(new BlockPos(feet.getX(), y, feet.getZ())).isAir()) { roof = true; break; }
        if (!roof) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos c = feet;
            boolean wall = false;
            while (c.getX() >= x0 && c.getX() <= x1 && c.getZ() >= z0 && c.getZ() <= z1) {
                c = c.relative(d);
                if (!passable(level, c.above()) || level.getBlockState(c).getBlock() instanceof DoorBlock) { wall = true; break; }
            }
            if (!wall) return false;
        }
        return true;
    }
}
