package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.AssistantConfig;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import com.jrpetty.mcassistant.village.WallPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * [defence] The town wall: a castle's curtain wall round the whole town, planned with the town plan (WallPlan),
 * built out of the stores a section at a time by the town's hands, kept, upgraded and moved out as the town grows.
 *
 * <h2>The plan</h2>
 * Every building the town has put up on its plan (or taken a lot for) is inside it; its fields, pens, mines and woods
 * may stand outside. The wall's ring (seven deep from its inner face: the wall and its towers) is kept off: no lot on
 * it is offered (Villages.siteFor), and the first row of fields keeps off it too. The plan is kept with the world
 * (Ledger "castle.sides").
 *
 * <h2>The wall</h2>
 * Three thick, five high in the Wood and Stone Ages, six in the Iron Age, seven after; a walkway two wide along its
 * top, battlements on its outer face, a lantern on every fourth merlon and a torch on its inner face every eight
 * blocks over the street. A tower seven square at each corner and every thirty blocks or so, three higher than the
 * walkway, crenellated, a lantern on top: a ladder inside from the street to the walkway (the walkway runs through
 * the tower) and another on up to its top. On each avenue a gatehouse: a gate as wide as the avenue between two
 * flanking towers, its doors shut by the watch at dusk and when the bell rings (folk open them to pass, monsters
 * can't). Where a paved cross street runs out through it, a postern with doors under an arch. A flight of steps up
 * to the walkway from inside each side of each gate. The ground is followed: the walkway never steps more than a
 * block at a time.
 *
 * <h2>A full ring</h2>
 * The wall is one closed ring: the gates and the posterns (their doors shut at dusk and on the alarm) are its only
 * ways through. Where its line crosses water it stands on piers with arches between them, a grate of iron bars (a
 * fence in the Wood Age) under each arch from the bed to over the water: the water flows, nobody walks or swims
 * through. An avenue over water crosses on a causeway to its gate: the passage's floor at the banks' level (never down
 * at the water line), and the road carried on out of the gate and in from it to the first dry ground, filled where the
 * water is shallow and on a deck with piers where it is deep (CAUSEWAY_MOST each way). A field on the line is harvested into the stores and
 * the wall stands on its ground (the farmers keep to what is left either side, off the ring); a pen's fence on the
 * line goes back to the stores and the wall takes its place, so the pen stays closed. Somebody's building on the line
 * is built round: the wall is laid in every cell of the line the town's placement gate allows (TownBlocks, Why.WALL),
 * and the building's own walls stand as that part of the ring.
 *
 * <h2>On the ground</h2>
 * The wall is measured from the natural ground only (fitNow, ground): the surface under leaves, logs, plants, builds
 * and anything floating, so a sky build, a showcase platform or a tree's canopy never lifts it. Its walkway keeps
 * within a small band of that ground (shape): a block a column at most, never raised more than RAISE_MOST over the
 * ground under it, and no block of it more than ABOVE_GROUND_MOST over its ground or ABOVE_HEART_MOST over the
 * heart. Ground higher than that (a cliff, a mountain side) is left to stand as the barrier: the wall ends against it
 * and goes on beyond. A dip (a ravine) is bridged at the walkway's level on arches, a pier every PIER_EVERY columns
 * down to its floor; a gulf too deep for piers and too wide for one arch is left open as the barrier, with a note.
 * Stone of an older fit standing over these caps is taken down into the stores (trims).
 *
 * <h2>The gates</h2>
 * Each avenue's gatehouse: an arched passage between its two flanking towers, a pair of doors on the outer face; from
 * the Iron Age a portcullis of iron bars over the passage as well, dropped when the bell rings and raised at the
 * all-clear. Over the arch outside, the town's name on a sign, its banner (hung by the town's banner works, Heraldry)
 * and a lantern hung either side from a stone bracket. A guard of the watch keeps each gate by day (and by night between the
 * bells): greeting travellers and traders, challenging strangers after dark. The town's wagons and caravans go out by
 * the gates (the gate opened for a wagon and shut behind it after dark). Paved cross streets go out through posterns:
 * a smaller arched way with doors.
 *
 * <h2>By age</h2>
 * A log palisade with plank walks in the Wood Age; cobblestone in the Stone Age (mossy here and there); stone bricks
 * with mossy and cracked ones and smooth stone caps in the Iron Age; deepslate bricks and polished deepslate in the
 * Diamond Age; deepslate tiles and chiselled deepslate after. Every block out of the stores, none from nothing:
 * short of the age's stone, the wall goes up in the last age's and is refaced when the stone comes (old stone back
 * into the stores), as the town's houses are renovated. As the town comes of age the wall grows a block higher.
 *
 * <h2>Built</h2>
 * Once the town has its stores and its homes and is fed (a grown town of eight or more, the storehouse up, no
 * hunger, beds made), a hand walks out to the wall and lays a dozen blocks at a time (TownJobs: never more than the
 * town can spare, by day, never in an alarm), the stores keeping back enough for the builders. A section at a time:
 * the gatehouses first, then the corner towers, the towers between and the curtain. Looked over every couple of
 * minutes, so whatever a creeper or a siege knocks out is put back.
 *
 * <h2>Moved out</h2>
 * When the town takes a lot past the wall, that side's line moves out a ring: the new section goes up, and once the
 * new wall stands the old section comes down (its stone into the stores) and its line goes back to the lots.
 */
public final class CastleWall {

    private CastleWall() {}

    static final String SIDES = "castle.sides", OLD = "castle.old", FIT = "castle.fit4/", BEGUN = "castle.begun";
    /** The fits of before the height caps: read once to find the stone they stood over the caps, then forgotten. */
    static final String UNCAPPED_FIT = "castle.fit3/";
    /** How often the works on the wall are seen to (ticks), and the whole wall looked over. */
    static final long EVERY = 100L, SURVEY = 2400L;
    /** Blocks a hand lays at a time; what of each stone the stores keep back for the builders. */
    static final int BATCH = 12, KEEP = 48;
    /** [wall456] Grown folk to a crew of the wall's, and the most crews it has; the stone cut for it at a time; how much cobblestone the stores
     *  keep before the middle of the wall has any; how long a section nothing can be done at is left. */
    static final int FOLK_A_CREW = 25, CREWS_MOST = 8, LOAD = 32, KEEP_COBBLE = 256;
    static final long LEFT = 2400L;
    private static final String CLOSED = "castle.closed";
    /** Laying at once (NOW), how often the stores are counted again, so their keep-back is held. */
    static final int RECOUNT = 32;
    /** A run of curtain built as one section. */
    static final int RUN = 16;

    // ------------------------------------------------------------------ the blocks, by age

    /** What a block of the wall is. */
    enum Role { BODY, ACCENT, CAP, MERLON, STAIR, ARCH, LADDER, LANTERN, TORCH, DOOR, AIR, GRATE, SIGN,
        /** [wall456] The middle of the curtain, that nobody sees: rough cobblestone where the town has it, whatever its faces are. */
        CORE }

    /** From this age (the Iron Age) a gate has a portcullis of iron bars over its passage as well as its doors. */
    static final int PORTCULLIS = 2;
    /** How far down a column is looked for ground to stand the wall on; past this it is bridged. */
    static final int DEEP = 48;
    /** A bridge's depth under the walkway, past the wall's height. */
    static final int BRIDGE = 3;
    /** The most any block of the wall stands over the natural ground under it (a tower's crenels included). */
    static final int ABOVE_GROUND_MOST = 12;
    /** The most any block of the wall stands over the town's heart: ground higher than this is the barrier itself. */
    static final int ABOVE_HEART_MOST = 24;
    /** A tower's top over its walkway: the parapet's floor and the crenels on it. */
    static final int TOWER_RISE = 3;
    /** The tallest the wall stands (the Nether Age's): a fit, made once for every age, keeps its caps for this. */
    static final int TALLEST = WallPlan.height(Villages.Age.NETHER.ordinal());
    /** The most the walkway is raised over the ground under it to keep its steps to a block (curtain: a lantern on a
     *  merlon over the walkway, at the tallest, still within ABOVE_GROUND_MOST). */
    static final int RAISE_MOST = ABOVE_GROUND_MOST - TALLEST - 1;
    /** A dip this deep under the ground either side of it (its rims) is bridged on arches, not followed down into. */
    static final int DIP = 6;
    /** How far along the line, each way, a dip's rims are looked for: a ravine up to about twice this wide is bridged. */
    static final int RIM_REACH = 12;
    /** The deepest a bridge's pier goes down under its rims; deeper, the dip is spanned by one arch or left open. */
    static final int PIER_MOST = 16;
    /** The widest run too deep for piers that one arch spans; a wider gulf is left open as the barrier. */
    static final int ARCH_MOST = 7;
    /** An arched span's deck under its walkway's cap: two courses, the arch's stairs under them. */
    static final int SPAN_DECK = 2;
    /** Every this many columns over water a pier; arches with a grate under them between. */
    static final int PIER_EVERY = 4;
    /** The longest causeway a gate over water is given each way along its avenue, to the first dry ground: water wider
     *  than this (a lake) has none, rather than a pier to nowhere. */
    static final int CAUSEWAY_MOST = 24;
    /** Water up to this deep under a causeway is filled to its deck; deeper, the deck is a bridge on piers. */
    static final int CAUSEWAY_FILL = 4;
    /** A want's flag: laid round somebody's work (a column of theirs on the line): it fills what is empty there and
     *  keeps whatever stands (their planks are not the palisade's, to be refaced). */
    static final int ROUND = 8;

    /**
     * One age's stone for the wall: its body; its accent (the base course along the foot, and a weathered stone here
     * and there in the faces), with a second, worn one if the age has it; its coping (the walkway's caps and the
     * line along the battlements' foot); and its steps (the flights up, the arch shoulders, the towers' corbels).
     */
    record Palette(Block body, Block accent, @Nullable Block worn, Block cap, Block steps) {
        boolean has(BlockState st) {
            return st.is(body) || st.is(accent) || worn != null && st.is(worn) || st.is(cap);
        }
    }

    /** The wall's stone by age, Wood to Nether: a log palisade with plank walks; cobblestone; stone bricks with mossy
     *  and cracked ones and smooth stone coping; deepslate bricks and polished deepslate; deepslate tiles and chiselled
     *  deepslate. No earth, nothing precious, nothing of the Nether. */
    static final List<Palette> PALETTES = List.of(
        new Palette(Blocks.OAK_LOG, Blocks.OAK_LOG, null, Blocks.OAK_PLANKS, Blocks.OAK_STAIRS),
        new Palette(Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE, null, Blocks.COBBLESTONE, Blocks.COBBLESTONE_STAIRS),
        new Palette(Blocks.STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.SMOOTH_STONE, Blocks.STONE_BRICK_STAIRS),
        new Palette(Blocks.DEEPSLATE_BRICKS, Blocks.CRACKED_DEEPSLATE_BRICKS, null, Blocks.POLISHED_DEEPSLATE, Blocks.DEEPSLATE_BRICK_STAIRS),
        new Palette(Blocks.DEEPSLATE_TILES, Blocks.CRACKED_DEEPSLATE_TILES, null, Blocks.CHISELED_DEEPSLATE, Blocks.DEEPSLATE_TILE_STAIRS));

    /** The palisade's age: its stone is any log, its caps any planks. */
    static final int WOOD = 0;
    /** Of the stones in the wall's faces, one in this many is the accent (weathered, mossy). */
    static final int ACCENT_EVERY = 9;
    /** The base course: this many rows of the accent stone along the foot of the outer face and the towers. */
    static final int PLINTH = 1;

    /** The age's stone: Wood 0 to Nether 4. */
    static int tier(Villages.Age age) {
        return age.ordinal();
    }

    /** Which age's stone a block of the wall is (-1: none of the wall's). Logs and planks are the palisade's. */
    static int tierOf(BlockState st) {
        if (st.is(BlockTags.LOGS) || st.is(BlockTags.PLANKS)) return WOOD;
        for (int t = WOOD + 1; t < PALETTES.size(); t++) if (PALETTES.get(t).has(st)) return t;
        return -1;
    }

    /** Which age's steps these are (-1: none of the wall's). */
    static int stepsTier(BlockState st) {
        if (st.is(BlockTags.WOODEN_STAIRS)) return WOOD;
        for (int t = WOOD + 1; t < PALETTES.size(); t++) if (st.is(PALETTES.get(t).steps())) return t;
        return -1;
    }

    /** The wall's fittings: what it hangs and sets on itself besides stone. */
    static boolean fitting(BlockState st) {
        return st.is(Blocks.LADDER) || st.is(Blocks.LANTERN) || st.is(Blocks.TORCH) || st.is(Blocks.WALL_TORCH) || st.is(Blocks.IRON_BARS)
            || st.is(net.minecraft.tags.BlockTags.WALL_SIGNS)
            || st.getBlock() instanceof DoorBlock && st.is(BlockTags.WOODEN_DOORS) || stepsTier(st) >= 0;
    }

    /** What the stores pay for a block of this role in this age's stone. */
    static Predicate<ItemStack> paid(int tier, Role role) {
        if (tier == WOOD) {
            if (role == Role.CAP || role == Role.STAIR || role == Role.ARCH) return s -> s.is(ItemTags.PLANKS) || s.is(ItemTags.LOGS);
            return s -> s.is(ItemTags.LOGS) && !s.getItem().toString().contains("stripped");
        }
        Palette p = PALETTES.get(tier);
        return switch (role) {
            case ACCENT -> s -> s.is(p.accent().asItem()) || p.worn() != null && s.is(p.worn().asItem()) || s.is(p.body().asItem());
            case CAP -> s -> s.is(p.cap().asItem()) || s.is(p.body().asItem());
            default -> s -> s.is(p.body().asItem());
        };
    }

    /** The block a paid-for item makes in this role. */
    static BlockState made(int tier, Role role, ItemStack paid, Direction facing, boolean top) {
        if (role == Role.STAIR || role == Role.ARCH) {
            return PALETTES.get(tier).steps().defaultBlockState().setValue(StairBlock.FACING, facing)
                .setValue(StairBlock.HALF, top ? Half.TOP : Half.BOTTOM);
        }
        BlockState st = paid.getItem() instanceof BlockItem bi ? bi.getBlock().defaultBlockState() : PALETTES.get(tier).body().defaultBlockState();
        if (tier == WOOD && role == Role.CAP && st.is(BlockTags.LOGS) && st.hasProperty(RotatedPillarBlock.AXIS)) {
            return st.setValue(RotatedPillarBlock.AXIS, facing.getAxis());     // a log laid along the walk
        }
        return st;
    }

    // ------------------------------------------------------------------ the plan, kept with the world

    private static final Set<String> NOT_IN_TOWN = Set.of("fortify", "colony", "pen", "lighthouse", Divers.SHED, "court",
        Harbours.OFFICE, Harbours.LIGHT);                                  // [trade-world] on the bank, by the water

    /** The town's buildings as boxes on the plan ({x, z, halfX, halfZ} from the heart): what the wall must enclose. */
    static List<int[]> boxes(UUID id) { return boxes(id, true); }

    /** [line456] As {@link #boxes(UUID)}, with or without the lots only taken for building. */
    private static List<int[]> boxes(UUID id, boolean sites) {
        Villages.Village v = Villages.get(id);
        List<int[]> out = new ArrayList<>();
        if (v == null) return out;
        List<BlockPos> at = new ArrayList<>();
        List<int[]> its = new ArrayList<>();                              // [line483] (the ground each really stands on: {minX, maxX, minZ, maxZ})
        for (Ledger.Building b : Ledger.buildings(id)) if (!NOT_IN_TOWN.contains(b.structure())) {
            at.add(b.anchor());
            its.add(com.jrpetty.mcassistant.entity.goal.BuildGoal.box(b.structure(), b.anchor(), b.facing(), false));
        }
        if (sites) {
            // [line483] And those a restart has left begun, not taken up again yet.
            Map<String, Villages.Site> begun = new java.util.HashMap<>(HomeSites.begun(id));
            begun.putAll(Villages.sitesOf(id));
            for (Map.Entry<String, Villages.Site> e : begun.entrySet()) if (!NOT_IN_TOWN.contains(e.getKey())) {
                Villages.Site s = e.getValue();
                at.add(s.anchor());
                its.add(com.jrpetty.mcassistant.entity.goal.BuildGoal.box(HomeSites.drawing(e.getKey()), s.anchor(), s.facing(), false));
            }
        }
        for (int i = 0; i < at.size(); i++) {
            BlockPos p = at.get(i);
            int dx = p.getX() - v.centre().getX(), dz = p.getZ() - v.centre().getZ();
            if (Math.max(Math.abs(dx), Math.abs(dz)) > WallPlan.furthest(CityGrowth.rings(id))) continue;     // far out past the plan: not the town proper ([city26] its rings laid out)
            int[] box = null;
            for (TownPlan.Lot l : Layouts.lots(id)) {
                int[] b = box(l);
                if (Math.abs(dx - b[0]) <= b[2] && Math.abs(dz - b[1]) <= b[3]) { box = b; break; }
            }
            // [line483] One on ground of its own, off the plan's lots, as big as it is, where a new line is drawn (not where one is asked
            // whether it still does: a wall that stands stays). Seven blocks across was all such a one counted for, and a city moved its wall out
            // straight through its own block of flats, half built; the world closed, and the flats were forgotten for standing on the wall's line.
            if (box == null && sites) {
                int[] g = its.get(i);
                int x0 = g[0] - v.centre().getX(), x1 = g[1] - v.centre().getX(), z0 = g[2] - v.centre().getZ(), z1 = g[3] - v.centre().getZ();
                box = new int[]{ dx, dz, Math.max(3, Math.max(dx - x0, x1 - dx)), Math.max(3, Math.max(dz - z0, z1 - dz)) };
            }
            out.add(box != null ? box : new int[]{ dx, dz, 3, 3 });
        }
        return out;
    }

    /** How far out a building may stand and still be the town's own, for the wall to take in: as far as its outermost
     *  line keeps inside (past the plan's last ring of lots, for the houses that spill over it). */
    static final int FURTHEST = WallPlan.furthest(TownPlan.RINGS);

    /** How many of the town's buildings the wall takes in: {inside, of all} (its fields, pens and the like apart). */
    public static int[] enclosed(UUID id) {
        Villages.Village v = Villages.get(id);
        if (v == null) return new int[2];
        WallPlan.Sides s = sides(id);
        int in = 0, all = 0;
        for (Ledger.Building b : Ledger.buildings(id)) {
            if (NOT_IN_TOWN.contains(b.structure())) continue;
            all++;
            if (WallPlan.inside(s, b.anchor().getX() - v.centre().getX(), b.anchor().getZ() - v.centre().getZ())) in++;
        }
        return new int[]{ in, all };
    }

    static int[] box(TownPlan.Lot l) {
        boolean turned = l.back() == TownPlan.EAST || l.back() == TownPlan.WEST;
        return new int[]{ l.x(), l.z(), turned ? l.halfDeep() : l.halfAcross(), turned ? l.halfAcross() : l.halfDeep() };
    }

    /** The wall's plan as it stands: kept with the world, or the first wall if none was drawn yet. */
    public static WallPlan.Sides sides(UUID id) {
        WallPlan.Sides s = WallPlan.Sides.decode(Ledger.note(id, SIDES));
        return s != null ? s : first(id);
    }

    /**
     * [organic4] The wall's ring (its band, seven out from the inner face, on each side) in the one register of the town's
     * sites, so a park, a harbour or a field chosen after keeps off it. Claimed again as the wall goes out.
     */
    static void claimRing(UUID id, WallPlan.Sides s) {
        Villages.Village v = Villages.get(id);
        if (v == null) return;
        BlockPos c = v.centre();
        int b = WallPlan.BAND, x = c.getX(), z = c.getZ();
        SiteClaims.release(id, "wall");
        SiteClaims.claim(id, "wall", x - s.w() - b, z - s.n() - b, x + s.e() + b, z - s.n());
        SiteClaims.claim(id, "wall", x - s.w() - b, z + s.s(), x + s.e() + b, z + s.s() + b);
        SiteClaims.claim(id, "wall", x - s.w() - b, z - s.n() - b, x - s.w(), z + s.s() + b);
        SiteClaims.claim(id, "wall", x + s.e(), z - s.n() - b, x + s.e() + b, z + s.s() + b);
    }

    /** [line456] The wall round the town as it is now, the odd building on its own far out left outside (one in {@link #LEAVE_OUT} a side). */
    private static WallPlan.Sides first(UUID id) {
        List<int[]> others = others(id, null), all = ours(id, others);
        return WallPlan.clearOf(WallPlan.around(all, all.size() / LEAVE_OUT), others, all, left(all));
    }

    /** [next458] The town's buildings for its wall to go round: all but those standing on another town's ground, which are in that town's wall, or
     *  beside its square (a daughter town's went out a hundred and forty blocks for a house by its mother's ball court). */
    private static List<int[]> ours(UUID id, List<int[]> others) {
        List<int[]> all = new ArrayList<>(boxes(id));
        all.removeIf(b -> {
            for (int[] o : others) if (Math.abs(b[0] - o[0]) <= o[2] && Math.abs(b[1] - o[1]) <= o[3]) return true;
            return false;
        });
        return all;
    }

    private static int left(List<int[]> all) { return Math.max(3, all.size() / LEAVE_TO_OTHERS); }

    /** [next458] One building in so many left outside on a side, at the most, to keep the wall off another town's ground. */
    private static final int LEAVE_TO_OTHERS = 4;

    /**
     * [next458] The ground of the towns round about, as boxes on this one's plan: for each, room for its own first wall, and where it is the bigger
     * town and its wall is begun, all that wall takes in. So the bigger keeps its line and the smaller draws its own clear of it, and neither
     * walls in the other's square. {@code names}: theirs, to match, if wanted.
     */
    private static List<int[]> others(UUID id, @Nullable List<String> names) {
        List<int[]> out = new ArrayList<>();
        Villages.Village v = Villages.get(id);
        if (v == null) return out;
        int mine = Ledger.buildings(id).size(), room = WallPlan.line(0) + WallPlan.BAND + 3, far = 2 * WallPlan.line(WallPlan.maxRing());
        for (Villages.Village o : Villages.every()) {
            if (o.id().equals(id) || !o.dim().equals(v.dim())) continue;
            int dx = o.centre().getX() - v.centre().getX(), dz = o.centre().getZ() - v.centre().getZ();
            if (Math.max(Math.abs(dx), Math.abs(dz)) > far) continue;
            out.add(new int[]{ dx, dz, room, room });
            if (names != null) names.add(Villages.name(o.id()));
            WallPlan.Sides s = WallPlan.Sides.decode(Ledger.note(o.id(), SIDES));
            int theirs = Ledger.buildings(o.id()).size();
            if (s == null || Ledger.note(o.id(), BEGUN) == null || theirs < mine || theirs == mine && o.id().compareTo(id) > 0) continue;
            int x0 = -s.w() - WallPlan.BAND - 3, x1 = s.e() + WallPlan.BAND + 3, z0 = -s.n() - WallPlan.BAND - 3, z1 = s.s() + WallPlan.BAND + 3;
            out.add(new int[]{ dx + (x0 + x1) / 2, dz + (z0 + z1) / 2, (x1 - x0 + 1) / 2, (z1 - z0 + 1) / 2 });
            if (names != null) names.add(Villages.name(o.id()));
        }
        return out;
    }

    /** [walls463] The ground of the towns round about, as last reckoned for each town, and when. */
    private static final Map<UUID, Object[]> NEXT_DOOR = new ConcurrentHashMap<>();

    /**
     * [walls463] Would a building here (a box on this town's plan, from its heart) stand on the line of another town's wall, or inside it? A daughter
     * town set its houses out up to its mother's wall and under it. A town whose own heart is in there has nowhere else to go, and builds.
     */
    static boolean nextDoors(UUID id, int x, int z, int hx, int hz) {
        long now = System.nanoTime();
        Object[] had = NEXT_DOOR.get(id);
        if (had == null || now - (Long) had[0] > 5_000_000_000L) {
            List<int[]> theirs = live() ? new ArrayList<>(others(id, null)) : new ArrayList<>();
            theirs.removeIf(o -> Math.abs(o[0]) <= o[2] && Math.abs(o[1]) <= o[3]);
            had = new Object[]{ now, theirs };
            NEXT_DOOR.put(id, had);
        }
        @SuppressWarnings("unchecked") List<int[]> theirs = (List<int[]>) had[1];
        for (int[] o : theirs) if (Math.abs(x - o[0]) <= hx + o[2] && Math.abs(z - o[1]) <= hz + o[3]) return true;
        return false;
    }

    /** [walls463] Tests: as above, reckoned afresh. */
    public static boolean nextDoorsForTests(UUID id, int x, int z, int hx, int hz) {
        NEXT_DOOR.remove(id);
        return nextDoors(id, x, z, hx, hz);
    }

    /** [line456] One building in so many left outside on a side; past a wall still going up, one in so many before it is drawn again further out. */
    private static final int LEAVE_OUT = 25, LEAVE_BEGUN = 10;
    /** [line456] Before an old line that was never closed: nothing to wait for, it comes down at once. */
    private static final String STUB = "~";

    /** The old line still standing where the wall has been moved out, or null. */
    @Nullable
    static WallPlan.Sides old(UUID id) {
        List<String> all = olds(id);
        return all.isEmpty() ? null : line(all.get(0));
    }

    /** [line456] Every line the wall has been moved from that is not down yet, those never closed first. (Only the first was kept: what was up of a
     *  second stood there for good.) */
    private static List<String> olds(UUID id) {
        String raw = Ledger.note(id, OLD);
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        for (String s : raw.split(";")) if (line(s) != null) { if (s.startsWith(STUB)) out.add(0, s); else out.add(s); }
        return out;
    }

    @Nullable
    private static WallPlan.Sides line(String old) {
        return WallPlan.Sides.decode(old.startsWith(STUB) ? old.substring(STUB.length()) : old);
    }

    private static void keepOlds(UUID id, List<String> all) {
        if (all.isEmpty()) Ledger.forget(id, OLD);
        else Ledger.note(id, OLD, String.join(";", all));
    }

    /** [line456] Is there an old line to come down that never was a wall? */
    private static boolean stub(UUID id) {
        String raw = Ledger.note(id, OLD);
        return raw != null && raw.contains(STUB);
    }

    /**
     * Draw the wall again round what the town has now: any side the town has grown past moves out a ring.
     * [line456] One that is going up stays where it is till it is up, unless a tenth of the town stands past it: a young town's line moved out with
     * every lot taken, three rings in a morning, and its wall was begun four times over. And one hardly begun comes in again where it was drawn
     * much too wide.
     * Returns whether it moved.
     */
    static boolean replan(ServerLevel level, UUID id) {
        WallPlan.Sides now = WallPlan.Sides.decode(Ledger.note(id, SIDES));
        WallPlan.Sides want = first(id);
        if (now == null) {
            Ledger.note(id, SIDES, want.encode());
            claimRing(id, want);
            return false;
        }
        boolean begun = Ledger.note(id, BEGUN) != null;
        State st = STATES.get(id);
        boolean counted = st != null && st.total > 0 && st.counts.size() >= st.names.size();
        boolean stood = Ledger.note(id, CLOSED) != null || counted && stands(id);
        WallPlan.Sides grown = now;
        List<int[]> standing = boxes(id, false);
        int leave = standing.size() / (stood ? LEAVE_OUT : LEAVE_BEGUN);
        for (int side = 0; side < 4; side++) {
            if (want.of(side) <= now.of(side)) continue;
            int past = begun ? WallPlan.past(standing, side, now.of(side)) : 1;
            if (!begun || past < 0 || past > leave) grown = grown.with(side, want.of(side));
        }
        boolean closer = !stood && (!begun || counted && (st.laid + st.refaced) * 5L < st.total) && want.round() * 10 <= grown.round() * 9;
        if (closer) grown = want;
        // [next458] One still going up that runs over another town's ground comes in clear of it (a wall that stands is left, whoever came after).
        String beside = null;
        if (!stood) {
            List<String> names = new ArrayList<>();
            List<int[]> others = others(id, names), all = ours(id, others);
            WallPlan.Sides clear = WallPlan.clearOf(grown, others, all, left(all));
            for (int k = 0; k < others.size() && beside == null; k++) {
                if (WallPlan.meets(grown, others.get(k)) && !WallPlan.meets(clear, others.get(k))) beside = names.get(k);
            }
            if (beside != null) grown = clear;
        }
        if (grown.equals(now)) return false;
        if (begun) {                                                          // the old line, to come down
            List<String> olds = olds(id);
            olds.add((stood ? "" : STUB) + now.encode());
            WallPlan.Sides to = grown;
            olds.removeIf(o -> to.equals(line(o)));                           // (back where it was once before)
            keepOlds(id, olds);
            Ledger.forget(id, CLOSED);
        }
        Ledger.note(id, SIDES, grown.encode());
        claimRing(id, grown);
        STATES.remove(id);
        if (st != null) st.load.forEach((item, n) -> Crafts.giveBack(level, Villages.get(id), item, n));
        com.mojang.logging.LogUtils.getLogger().info("[MCA-WALL] {}: its line {} is now {}", Villages.name(id), now.encode(), grown.encode());
        if (beside != null || closer) {
            if (begun) Villages.tell(id, level.getDayTime() / 24000L, beside != null ? "the town wall is to stand closer in, clear of " + beside
                : "the town wall is to stand closer in, where it can be finished");
            return true;
        }
        List<String> ways = new ArrayList<>();
        String[] names = { "north", "east", "south", "west" };
        for (int side = 0; side < 4; side++) if (grown.of(side) > now.of(side)) ways.add(names[side]);
        Villages.tell(id, level.getDayTime() / 24000L, "the town has grown past its wall, so the wall is to go out further to the "
            + String.join(" and ", ways));
        return true;
    }

    /** Is a lot of the plan on the wall's ring (its own ground and its towers', or the old line still standing)? */
    public static boolean keptOff(UUID id, TownPlan.Lot lot) {
        if (!live() || lot.kind() == TownPlan.Kind.SQUARE) return false;
        int[] b = box(lot);
        return onRing(id, b[0], b[1], b[2], b[3]);
    }

    /** Is this box (an offset from the heart and its half-widths) on the wall's ring? */
    public static boolean onRing(UUID id, int dx, int dz, int hx, int hz) {
        if (!live()) return false;
        WallPlan.Sides s = sides(id);
        if (WallPlan.onRing(s, dx, dz, hx, hz)) return true;
        for (String o : olds(id)) if (WallPlan.onRing(line(o), dx, dz, hx, hz)) return true;
        return false;
    }

    /** Is this block on the wall's ring (for anything else that would build there)? */
    public static boolean reserved(UUID id, BlockPos heart, BlockPos p) {
        return onRing(id, p.getX() - heart.getX(), p.getZ() - heart.getZ(), 0, 0);
    }

    /** Is this column the wall itself (or its old line still standing): its curtain, a gate or a tower? A lamp or a
     *  sign may stand on the ring by the street, never on the wall. */
    public static boolean onWall(UUID id, BlockPos heart, BlockPos p) {
        if (!live()) return false;
        int dx = p.getX() - heart.getX(), dz = p.getZ() - heart.getZ();
        WallPlan.Sides s = sides(id);
        if (WallPlan.cell(s, WallPlan.towers(s), dx, dz) != null) return true;
        for (String o : olds(id)) if (WallPlan.cell(line(o), WallPlan.towers(line(o)), dx, dz) != null) return true;
        return false;
    }

    /**
     * [defence] How big a field square may grow at this offset (its middle) and still keep off the wall's ring, from
     * the most it would: the first row of fields stands just past the town's first block, where the wall goes.
     */
    public static boolean fieldKeptOff(@Nullable UUID id, int dx, int dz, int half) {
        return id != null && onRing(id, dx, dz, half + 1, half + 1);
    }

    // ------------------------------------------------------------------ fitting it to the ground

    /** What a column of a side is: the wall; (in fits made before the ring was closed) left out; an opening for a road
     *  (a gate on an avenue, a postern on a paved cross street); over water (piers and grated arches); round somebody's
     *  work (laid where the placement gate allows, their own walls standing as that part of the ring); a span over a dip
     *  on arches; ground too high (a cliff: the wall ends against it); a gulf too deep and wide to span (left open). */
    static final int WALL = 0, LEFT_OUT = 1, OPENING = WallPlan.OPENING, WATER = WallPlan.WATER, BUILT = 4, SPAN = 5, CLIFF = 6, GULF = WallPlan.GULF;

    /** Is nothing of the wall laid at a column of this kind (the land itself stands as the barrier there)? */
    static boolean open(int kind) {
        return kind == LEFT_OUT || kind == CLIFF || kind == GULF;
    }

    /** A side fitted to the ground: for each column along it, the ground its walkway is measured from (shaped: see
     *  shape), what it is, its floor (an opening's road, the water's top under an arch), the natural ground under it
     *  (a span's: the dip's floor; MIN_VALUE none in reach), and the walkway an older, uncapped fit had there, as a
     *  block-a-column envelope (MIN_VALUE: none over this one's; see trims); and where it goes round a build that is
     *  not the town's (jogs: see JOG). */
    record Fit(int lo, int[] ground, int[] kind, int[] floor, int[] natural, int[] was, List<int[]> jogs) {
        int ground(int a) { int i = a - lo; return i < 0 || i >= ground.length ? Integer.MIN_VALUE : ground[i]; }
        int kind(int a) { int i = a - lo; return i < 0 || i >= kind.length ? LEFT_OUT : kind[i]; }
        int floor(int a) { int i = a - lo; return i < 0 || i >= floor.length ? ground(a) : floor[i]; }
        int natural(int a) { int i = a - lo; return i < 0 || i >= natural.length ? Integer.MIN_VALUE : natural[i]; }
        int was(int a) { int i = a - lo; return i < 0 || i >= was.length ? Integer.MIN_VALUE : was[i]; }

        /** This fit, with where an older one's walkway stood: the highest of it within a tower's half-width, falling
         *  a block a column (the old walkway's climb toward a tower or a corner), so all of its stone is found. */
        Fit over(Fit before) {
            int n = ground.length, half = WallPlan.TOWER / 2;
            int[] w = new int[n];
            for (int i = 0; i < n; i++) {
                w[i] = Integer.MIN_VALUE;
                for (int j = i - half; j <= i + half; j++) w[i] = Math.max(w[i], before.ground(lo + j));
            }
            for (int i = 1; i < n; i++) if (w[i - 1] != Integer.MIN_VALUE) w[i] = Math.max(w[i], w[i - 1] - 1);
            for (int i = n - 2; i >= 0; i--) if (w[i + 1] != Integer.MIN_VALUE) w[i] = Math.max(w[i], w[i + 1] - 1);
            return new Fit(lo, ground, kind, floor, natural, w, jogs);
        }

        String encode() {
            StringBuilder sb = new StringBuilder().append(lo);
            for (int i = 0; i < ground.length; i++) {
                sb.append(',').append(ground[i]).append(':').append(kind[i]).append(':').append(floor[i])
                    .append(':').append(natural[i]).append(':').append(was[i]);
            }
            sb.append(';');
            for (int j = 0; j < jogs.size(); j++) {
                if (j > 0) sb.append(',');
                int[] g = jogs.get(j);
                for (int k = 0; k < g.length; k++) sb.append(k == 0 ? "" : ":").append(g[k]);
            }
            return sb.toString();
        }

        @Nullable
        static Fit decode(@Nullable String s) {
            if (s == null || s.isEmpty()) return null;
            try {
                String[] halves = s.split(";", -1);
                List<int[]> jogs = new ArrayList<>();
                if (halves.length > 1) {
                    for (String j : halves[1].split(",")) {
                        if (j.isEmpty()) continue;
                        String[] q = j.split(":");
                        if (q.length != JOG_LEN) return null;
                        int[] g = new int[JOG_LEN];
                        for (int k = 0; k < JOG_LEN; k++) g[k] = Integer.parseInt(q[k]);
                        jogs.add(g);
                    }
                }
                String[] p = halves[0].split(",");
                int n = p.length - 1;
                int[] g = new int[n], k = new int[n], f = new int[n], nat = new int[n], was = new int[n];
                for (int i = 0; i < n; i++) {
                    String[] q = p[i + 1].split(":");
                    g[i] = Integer.parseInt(q[0]);
                    k[i] = Integer.parseInt(q[1]);
                    f[i] = Integer.parseInt(q[2]);
                    nat[i] = q.length > 3 ? Integer.parseInt(q[3]) : g[i];                  // (an uncapped fit's: its own)
                    was[i] = q.length > 4 ? Integer.parseInt(q[4]) : Integer.MIN_VALUE;
                }
                return new Fit(Integer.parseInt(p[0]), g, k, f, nat, was, jogs);
            } catch (RuntimeException e) {
                return null;
            }
        }
    }

    /**
     * A build on the line that is not the town's (a player's, or nobody's the town knows: anything solid that is not
     * the world's own ground, the wall's own stone or one of the town's registered buildings, and every cell inside
     * and next to it) is never touched. The wall goes round it: a jog, {R0, R1, D, GROUND, MODE, A0, A1, PLAYER}: the
     * build spans A0..A1 along the side; the wall's line is left between R0 + 3 and R1 - 3, and runs instead D out from
     * its line (outward, or inward if D is less than nought) from R0 to R1, with a return wall at each end (three
     * thick, R0..R0 + 2 and R1 - 2..R1) back to the line; GROUND its level. MODE JOGGED; or STOOD_IN where there is no
     * way round (a gate or a corner in the way): the line is left over A0..A1 and the build's own walls stand as the
     * ring there. PLAYER 1 if a player's blocks were seen in it.
     */
    static final int R0 = 0, R1 = 1, D = 2, GROUND = 3, MODE = 4, A0 = 5, A1 = 6, PLAYER = 7, JOG_LEN = 8;
    static final int JOGGED = 1, STOOD_IN = 2;
    /** The most a jog stands out from (or in from) the wall's line. */
    static final int JOG_MOST = 24;

    /** [wall456] How the line is fitted round what stands on it, all four sides of it. */
    private static String fits(UUID id, WallPlan.Sides s) {
        StringBuilder sb = new StringBuilder();
        for (int side = 0; side < 4; side++) sb.append(Ledger.note(id, fitKey(s, side))).append('/');
        return sb.toString();
    }

    static String fitKey(WallPlan.Sides s, int side) {
        return FIT + side + "/" + s.of(side) + "/" + WallPlan.lo(s, side) + "/" + WallPlan.hi(s, side);
    }

    /** A side's fit: kept with the world once made (so what is built is never measured again), or made now. Null
     *  while its ground is not all loaded. */
    @Nullable
    static Fit fit(ServerLevel level, Villages.Village v, WallPlan.Sides s, int side) {
        String key = fitKey(s, side);
        Fit have = Fit.decode(Ledger.note(v.id(), key));
        if (have != null) {
            if (Ledger.note(v.id(), LAKES + key) != null) return have;             // [share103] a fit made before a lake was left to itself
            Fit eased = lakes(level, v, s, side, have);
            if (eased == null) return have;                                       // (not all loaded: looked at again)
            Ledger.note(v.id(), LAKES + key, "1");
            if (eased != have) Ledger.note(v.id(), key, eased.encode());
            return eased;
        }
        Fit made = fitNow(level, v, s, side);
        if (made == null) return null;
        Fit eased = lakes(level, v, s, side, made);
        if (eased == null) return null;
        made = eased;
        Ledger.note(v.id(), LAKES + key, "1");
        // The same side fitted before the caps: where its walkway stood, so what it raised over them comes down.
        String uncapped = UNCAPPED_FIT + key.substring(FIT.length());
        Fit before = Fit.decode(Ledger.note(v.id(), uncapped));
        if (before != null) {
            made = made.over(before);
            Ledger.forget(v.id(), uncapped);
        }
        Ledger.note(v.id(), key, made.encode());
        return made;
    }

    /** [share103] A side's fit looked over for open water ({@link #lakes}): noted once done. */
    private static final String LAKES = "wall/lakes/";

    /**
     * [share103] The stretches of a side that cross open water, left to the water (GULF): no wall, no tower and no gatehouse
     * stands out in a lake. The line was carried over whatever water it met on piers, however wide, down to the bed: a town by a
     * lake twenty-five blocks deep sent a hand after a hand, all day and every day, to lay the first stone of its north gatehouse
     * on the bottom, forty blocks out from the shore, and not one ever got there. What has been laid already stays, and is kept
     * up: a stretch is only left out while next to nothing of it is over the water. Null while its ground is not all loaded.
     */
    @Nullable
    static Fit lakes(ServerLevel level, Villages.Village v, WallPlan.Sides s, int side, Fit f) {
        for (int i = 0; i < f.kind().length; i++) {
            if (f.kind()[i] != WATER) continue;
            int[] o = WallPlan.offset(side, s.of(side) + 1, f.lo() + i);
            if (!Arrived.here(level, (v.centre().getX() + o[0]) >> 4, (v.centre().getZ() + o[1]) >> 4)) return null;
        }
        int[] out = WallPlan.openWater(f.kind(), i -> {
            int[] o = WallPlan.offset(side, s.of(side) + 1, f.lo() + i);
            return !level.getBlockState(new BlockPos(v.centre().getX() + o[0], f.floor()[i] + 2, v.centre().getZ() + o[1])).isAir();
        });
        return out == null ? f : new Fit(f.lo(), f.ground(), out, f.floor(), f.natural(), f.was(), f.jogs());
    }

    @Nullable
    static Fit fitNow(ServerLevel level, Villages.Village v, WallPlan.Sides s, int side) {
        BlockPos c = v.centre();
        int line = s.of(side);
        int lo = WallPlan.lo(s, side) - WallPlan.TOWER, hi = WallPlan.hi(s, side) + WallPlan.TOWER;
        int n = hi - lo + 1;
        int[] g = new int[n], k = new int[n], f = new int[n], nat = new int[n];
        boolean[] wetGate = new boolean[n];
        WallPlan.Sides was = old(v.id());
        List<WallPlan.Tower> wasTowers = was == null ? List.of() : WallPlan.towers(was);
        // Fitted again over a wall already begun (round a player's build): its own stone on the line is no ground.
        boolean begun = Ledger.note(v.id(), BEGUN) != null;
        for (int i = 0; i < n; i++) {
            int a = lo + i;
            int most = Integer.MIN_VALUE, mid = Integer.MIN_VALUE, surface = Integer.MIN_VALUE;
            boolean wet = false, road = false, theirs = false;
            for (int u = 0; u < WallPlan.THICK; u++) {
                int[] o = WallPlan.offset(side, line + u, a);
                int x = c.getX() + o[0], z = c.getZ() + o[1];
                if (!Arrived.here(level, x >> 4, z >> 4)) return null;
                boolean stood = begun || stood(s, was, wasTowers, o[0], o[1]);
                int y = ground(level, x, z, c.getY(), stood);
                if (y == Integer.MIN_VALUE) {
                    int top = waterTop(level, x, z, c.getY(), stood);
                    if (top != Integer.MIN_VALUE) { wet = true; surface = Math.max(surface, top); }
                    continue;                                            // else a hole too deep to stand in: bridged
                }
                BlockState under = level.getBlockState(new BlockPos(x, y - 1, z));
                while ((under.is(BlockTags.FENCES) || under.is(BlockTags.FENCE_GATES)) && y > c.getY() - 40) {
                    under = level.getBlockState(new BlockPos(x, --y - 1, z));                  // down through a pen's fence
                }
                if (road(under)) road = true;
                // One of the town's own buildings on the line: laid round (builds not the town's are gone round: jogs).
                if (townBuilt(level, v, new BlockPos(x, y, z)) || townBuilt(level, v, new BlockPos(x, y + 2, z))) theirs = true;
                most = Math.max(most, y);
                if (u == 1) mid = y;
            }
            int level0 = most != Integer.MIN_VALUE ? Math.max(most, surface) : surface;
            nat[i] = level0;
            wetGate[i] = Math.abs(a) <= WallPlan.GATE && most == Integer.MIN_VALUE && wet;
            if (Math.abs(a) <= WallPlan.GATE || road && WallPlan.onCrossStreet(a)) k[i] = OPENING;   // a causeway over water
            else if (most == Integer.MIN_VALUE && wet) k[i] = WATER;
            else if (theirs) k[i] = BUILT;
            else k[i] = WALL;
            // Somebody's work is no measure of the wall's height: its level comes from its neighbours.
            g[i] = k[i] == BUILT ? Integer.MIN_VALUE : level0;
            f[i] = k[i] == WATER ? surface : mid != Integer.MIN_VALUE ? mid : level0 != Integer.MIN_VALUE ? level0 : c.getY();
        }
        gateDeck(level, c, side, line, lo, g, f, wetGate);
        boolean any = false;
        for (int i = 0; i < n; i++) if (g[i] != Integer.MIN_VALUE) any = true;
        if (!any) java.util.Arrays.fill(g, c.getY());
        shape(g, k, f, nat, c.getY());
        for (int i = 0; i < n; i++) {
            if (g[i] == Integer.MIN_VALUE || g[i] < c.getY() - 64) g[i] = c.getY();
            if (k[i] == BUILT && f[i] == c.getY()) f[i] = g[i];
        }
        // The towers stand whatever is under them (built down into water, round somebody's work): none is left out.
        List<int[]> jogs = jogs(level, v, s, side, g, lo);
        if (jogs == null) return null;
        int[] none = new int[n];
        java.util.Arrays.fill(none, Integer.MIN_VALUE);
        return new Fit(lo, g, k, f, nat, none, jogs);
    }

    /**
     * The walkway's ground along a side, from the natural ground read under it (g, k, f in place; nat the natural
     * ground, a dip's floor kept there): ground too high over the heart is left to stand as the barrier (CLIFF: the
     * wall ends against it and goes on beyond); a dip is spanned at its rims' level (dips); then the walkway's steps
     * are kept to a block a column by raising the lower side, never more than RAISE_MOST over its own ground, so the
     * smoothing never runs away up a slope (a steep rise keeps its step: the wall's end abuts it).
     */
    static void shape(int[] g, int[] k, int[] f, int[] nat, int heartY) {
        int n = g.length, ceiling = heartY + ABOVE_HEART_MOST - TALLEST - TOWER_RISE;
        for (int i = 0; i < n; i++) {
            if (k[i] == OPENING) {
                if (g[i] != Integer.MIN_VALUE) g[i] = Math.min(g[i], ceiling);      // a gate is cut into the rise, never left
            } else if ((k[i] == WALL || k[i] == BUILT) && nat[i] != Integer.MIN_VALUE && nat[i] > ceiling) {
                k[i] = CLIFF;
                g[i] = Integer.MIN_VALUE;
            }
        }
        dips(g, k, f, nat);
        int[] cap = new int[n];
        for (int i = 0; i < n; i++) {
            int own = g[i] != Integer.MIN_VALUE ? g[i] : nat[i];
            cap[i] = own == Integer.MIN_VALUE ? Integer.MAX_VALUE : Math.min(own + RAISE_MOST, ceiling);
        }
        // A column with no level of its own (MIN_VALUE: somebody's work) takes it from its neighbours, and is never
        // one to measure from (MIN_VALUE - 1 would wrap round to the top of the world).
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 1; i < n; i++) stepUp(g, k, cap, i - 1, i);
            for (int i = n - 2; i >= 0; i--) stepUp(g, k, cap, i + 1, i);
        }
    }

    /** Raise a column's walkway to a block under its neighbour's, as far as its cap. */
    private static void stepUp(int[] g, int[] k, int[] cap, int from, int to) {
        if (g[from] == Integer.MIN_VALUE || open(k[to])) return;
        int want = Math.min(g[from] - 1, cap[to]);
        if (g[to] == Integer.MIN_VALUE || g[to] < want) g[to] = want;
    }

    /**
     * The dips along a side: a run of columns (WALL, or a hole with no ground in reach) DIP or more under the ground
     * either side (the highest within RIM_REACH each way, the lower of the two). Each run is spanned at its rims'
     * level on arches (SPAN, its floor in nat); a run with a stretch too deep for piers (PIER_MOST, or no ground in
     * reach) wider than one arch (ARCH_MOST) is left open as the barrier (GULF), as is a hole with no rim either way.
     */
    static void dips(int[] g, int[] k, int[] f, int[] nat) {
        int n = g.length;
        boolean[] dip = new boolean[n];
        for (int i = 0; i < n; i++) {
            if (k[i] != WALL) continue;
            int left = rim(k, nat, i, -1), right = rim(k, nat, i, 1);
            if (nat[i] == Integer.MIN_VALUE) dip[i] = true;
            else if (left != Integer.MIN_VALUE && right != Integer.MIN_VALUE) dip[i] = Math.min(left, right) - nat[i] >= DIP;
        }
        for (int i0 = 0; i0 < n; ) {
            if (!dip[i0]) { i0++; continue; }
            int i1 = i0;
            while (i1 + 1 < n && dip[i1 + 1]) i1++;
            int left = rim(k, nat, i0, -1), right = rim(k, nat, i1, 1);
            int level = left == Integer.MIN_VALUE ? right : right == Integer.MIN_VALUE ? left : Math.min(left, right);
            int deep = 0, deepest = 0;
            for (int i = i0; i <= i1; i++) {
                boolean tooDeep = nat[i] == Integer.MIN_VALUE || level != Integer.MIN_VALUE && level - nat[i] > PIER_MOST;
                deep = tooDeep ? deep + 1 : 0;
                deepest = Math.max(deepest, deep);
            }
            boolean gulf = level == Integer.MIN_VALUE || deepest > ARCH_MOST;
            for (int i = i0; i <= i1; i++) {
                k[i] = gulf ? GULF : SPAN;
                g[i] = gulf ? Integer.MIN_VALUE : level;
                f[i] = gulf ? f[i] : level;
            }
            i0 = i1 + 1;
        }
    }

    /** The highest natural ground (of dry columns the wall stands on) within RIM_REACH of this column, this way;
     *  MIN_VALUE if none. */
    private static int rim(int[] k, int[] nat, int i, int step) {
        int best = Integer.MIN_VALUE;
        for (int d = 1; d <= RIM_REACH; d++) {
            int j = i + step * d;
            if (j < 0 || j >= nat.length) break;
            if ((k[j] == WALL || k[j] == OPENING || k[j] == BUILT) && nat[j] != Integer.MIN_VALUE) best = Math.max(best, nat[j]);
        }
        return best;
    }

    /**
     * A gate over water: its passage one level floor across the avenue, at the banks' level where the road comes
     * off dry ground (the water's top at least, a block over it at most: the causeway never climbs a hill), never down
     * at the water line. A gate on dry ground is left as it is.
     */
    private static void gateDeck(ServerLevel level, BlockPos c, int side, int line, int lo, int[] g, int[] f, boolean[] wetGate) {
        int deck = Integer.MIN_VALUE;
        boolean wet = false;
        for (int a = -WallPlan.GATE; a <= WallPlan.GATE; a++) {
            int i = a - lo;
            if (i < 0 || i >= f.length) return;
            wet |= wetGate[i];
            deck = Math.max(deck, f[i]);
        }
        if (!wet || deck == Integer.MIN_VALUE) return;
        int bank = Math.max(bankLevel(level, c, side, line + WallPlan.THICK - 1, 1), bankLevel(level, c, side, line, -1));
        int floor = bank == Integer.MIN_VALUE ? deck + 1 : Math.max(deck, Math.min(bank, deck + 1));
        for (int a = -WallPlan.GATE; a <= WallPlan.GATE; a++) {
            int i = a - lo;
            f[i] = floor;
            if (g[i] != Integer.MIN_VALUE) g[i] = Math.max(g[i], floor);
        }
    }

    /** Where the avenue through a gate comes to dry ground, going out ({@code step} 1, from the outer face) or in (-1,
     *  from the inner face): its ground's level, or MIN_VALUE if there is none within CAUSEWAY_MOST. */
    private static int bankLevel(ServerLevel level, BlockPos c, int side, int face, int step) {
        for (int k = 1; k <= CAUSEWAY_MOST; k++) {
            int[] o = WallPlan.offset(side, face + step * k, 0);
            int x = c.getX() + o[0], z = c.getZ() + o[1];
            if (!Arrived.here(level, x >> 4, z >> 4)) return Integer.MIN_VALUE;
            int y = ground(level, x, z, c.getY(), false);
            if (y != Integer.MIN_VALUE) return y;
        }
        return Integer.MIN_VALUE;
    }

    /** Is this cell (or a cell of this column, from as high as the wall could reach over its natural ground down to
     *  that ground) something not of the town's: a player's block; a chest, a bed or another block entity the town does
     *  not own; anything solid that is not the world's own ground, the wall's own stone ({@code ours}: the wall is
     *  begun, or stood here), what grows wild, or one of the town's registered buildings? A build high over the wall's
     *  reach (a sky build, a showcase's platform) is not in its way: the wall goes on under it. */
    static boolean foreignAt(ServerLevel level, Villages.Village v, int x, int z, boolean ours) {
        BlockPos c = v.centre();
        int top = Math.min(level.getMaxBuildHeight() - 1, Math.max(c.getY() + 40,
            level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z)));
        int under = ground(level, x, z, c.getY(), ours);
        if (under != Integer.MIN_VALUE) top = Math.min(top, under + ABOVE_GROUND_MOST + RAISE_MOST + 2);   // (and a block clear)
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = top; y > c.getY() - 40; y--) {
            BlockState st = level.getBlockState(p.set(x, y, z));
            if (st.isAir()) continue;
            if (PlayerBlocks.placed(level, p)) return true;
            if (wet(st)) continue;
            if (natural(st) || st.is(Blocks.FARMLAND)) return false;                // down to the world's own ground
            if (road(st) && natural(level.getBlockState(p.below()))) return false;   // a road's paving on it
            if (level.getBlockEntity(p) != null) {
                if (ours && fitting(st) || townBuilt(level, v, p) || Villages.storeChests(level, v.id()).contains(p) || handsChest(level, v.id(), p)) continue;
                return true;
            }
            if (wild(level, p, st) || ours && mine(st) || townBuilt(level, v, p)) continue;
            return true;
        }
        return false;
    }

    /** [line459] A chest one of the town's own hands keeps at its plot: no build, and its owner brings it along off the wall's line. */
    static boolean handsChest(ServerLevel level, UUID id, BlockPos p) {
        return level.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity be && ZoneChests.isVillageStore(be)
            && !PlayerBlocks.placed(level, p) && VillageFolkEntity.chestsInUse(id).contains(p.asLong());
    }

    /** One of the town's own registered buildings here (its walls, rooms, doorways; not a pen)? */
    static boolean townBuilt(ServerLevel level, Villages.Village v, BlockPos p) {
        TownBlocks.Zone z = TownBlocks.zone(level, v, p);
        if (z == TownBlocks.Zone.OPEN || z == TownBlocks.Zone.ROAD || z == TownBlocks.Zone.SQUARE) return false;
        Ledger.Building b = TownBlocks.buildingAt(level, v, p);
        return b == null || !"pen".equals(b.structure());
    }

    /**
     * The builds not of the town's on a side's line, and the way round each: found from the line's columns (and the
     * towers' ground), each followed out cell by cell to its whole extent, and given a jog clear of it by a block,
     * outward if that is clear, else inward, else stood in. Null while the ground is not all loaded.
     */
    @Nullable
    static List<int[]> jogs(ServerLevel level, Villages.Village v, WallPlan.Sides s, int side, int[] g, int lo) {
        BlockPos c = v.centre();
        int line = s.of(side);
        boolean ours = Ledger.note(v.id(), BEGUN) != null || old(v.id()) != null;
        List<WallPlan.Tower> towers = WallPlan.towers(s);
        int alo = WallPlan.lo(s, side), ahi = WallPlan.hi(s, side);
        Map<Long, Boolean> seen = new HashMap<>();
        java.util.function.BiFunction<Integer, Integer, Boolean> foreign = (a, o) -> seen.computeIfAbsent(((long) a << 32) ^ (o & 0xffffffffL), k -> {
            int[] q = WallPlan.offset(side, o, a);
            int x = c.getX() + q[0], z = c.getZ() + q[1];
            return Arrived.here(level, x >> 4, z >> 4) && foreignAt(level, v, x, z, ours);
        });
        // The line's cells, and the towers' ground out past it.
        List<int[]> starts = new ArrayList<>();
        for (int a = alo - WallPlan.TOWER; a <= ahi + WallPlan.TOWER; a++) {
            boolean towerHere = a < alo || a > ahi;
            for (WallPlan.Tower t : towers) if (t.side() == side && Math.abs(a - t.centre()) <= WallPlan.TOWER / 2) towerHere = true;
            for (int o = line; o < line + (towerHere ? WallPlan.TOWER : WallPlan.THICK); o++) {
                int[] q = WallPlan.offset(side, o, a);
                if (!Arrived.here(level, (c.getX() + q[0]) >> 4, (c.getZ() + q[1]) >> 4)) return null;
                if (foreign.apply(a, o)) starts.add(new int[]{ a, o });
            }
        }
        List<int[]> out = new ArrayList<>();
        Set<Long> done = new HashSet<>();
        for (int[] st : starts) {
            if (done.contains(((long) st[0] << 32) ^ (st[1] & 0xffffffffL))) continue;
            // The whole build: its cells followed out from the line, eight ways.
            int bA0 = st[0], bA1 = st[0], bO0 = st[1], bO1 = st[1], visits = 0;
            boolean player = false;
            java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
            q.add(st);
            done.add(((long) st[0] << 32) ^ (st[1] & 0xffffffffL));
            while (!q.isEmpty() && visits++ < 2500) {
                int[] cur = q.poll();
                bA0 = Math.min(bA0, cur[0]); bA1 = Math.max(bA1, cur[0]);
                bO0 = Math.min(bO0, cur[1]); bO1 = Math.max(bO1, cur[1]);
                int[] w = WallPlan.offset(side, cur[1], cur[0]);
                if (!player && playerColumn(level, c.getX() + w[0], c.getZ() + w[1], c.getY())) player = true;
                for (int da = -1; da <= 1; da++) {
                    for (int dob = -1; dob <= 1; dob++) {
                        int na = cur[0] + da, no = cur[1] + dob;
                        long key = ((long) na << 32) ^ (no & 0xffffffffL);
                        if (done.contains(key) || Math.abs(no - line) > JOG_MOST + 8) continue;
                        if (!foreign.apply(na, no)) continue;
                        done.add(key);
                        q.add(new int[]{ na, no });
                    }
                }
            }
            int[] jog = route(level, v, s, side, g, lo, towers, foreign, bA0, bA1, bO0, bO1, true);
            if (jog == null) jog = route(level, v, s, side, g, lo, towers, foreign, bA0, bA1, bO0, bO1, false);
            if (jog == null) jog = new int[]{ bA0 - 3, bA1 + 3, 0, 0, STOOD_IN, bA0, bA1, 0 };
            jog[PLAYER] = player ? 1 : 0;
            // Two builds near together: one way round both.
            boolean merged = false;
            for (int i = 0; i < out.size() && !merged; i++) {
                int[] o = out.get(i);
                if (jog[R0] <= o[R1] && jog[R1] >= o[R0]) {
                    int[] both = route(level, v, s, side, g, lo, towers, foreign, Math.min(o[A0], bA0), Math.max(o[A1], bA1),
                        Math.min(bO0, line), Math.max(bO1, line + 2), true);
                    out.set(i, both != null ? both : new int[]{ Math.min(o[R0], jog[R0]), Math.max(o[R1], jog[R1]), 0, 0, STOOD_IN,
                        Math.min(o[A0], bA0), Math.max(o[A1], bA1), 0 });
                    out.get(i)[PLAYER] = o[PLAYER] | jog[PLAYER];
                    merged = true;
                }
            }
            if (!merged) out.add(jog);
        }
        return out;
    }

    /** Any block of this column a player put there (for the book: whose build it is)? */
    private static boolean playerColumn(ServerLevel level, int x, int z, int aroundY) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = aroundY - 8; y <= aroundY + 24; y++) if (PlayerBlocks.placed(level, p.set(x, y, z))) return true;
        return false;
    }

    /**
     * A way round a build spanning bA0..bA1 along the side and bO0..bO1 out: the jog outward (or inward), clear of it by
     * a block, past any tower between (that tower left out of the line and the jog run on past it), clear of the
     * gates and the corners, every cell of it clear ground; null if there is none.
     */
    @Nullable
    private static int[] route(ServerLevel level, Villages.Village v, WallPlan.Sides s, int side, int[] g, int lo, List<WallPlan.Tower> towers,
                               java.util.function.BiFunction<Integer, Integer, Boolean> foreign, int bA0, int bA1, int bO0, int bO1, boolean outward) {
        int line = s.of(side);
        int r0 = bA0 - 4, r1 = bA1 + 4;
        for (boolean grew = true; grew; ) {
            grew = false;
            for (WallPlan.Tower t : towers) {
                if (t.side() != side) continue;
                int t0 = t.centre() - WallPlan.TOWER / 2, t1 = t.centre() + WallPlan.TOWER / 2;
                if (t1 < r0 || t0 > r1) continue;
                if (t.kind() != WallPlan.TowerKind.MID) return null;                     // a gatehouse is never gone round
                if (t0 - 4 < r0) { r0 = t0 - 4; grew = true; }
                if (t1 + 4 > r1) { r1 = t1 + 4; grew = true; }
            }
        }
        if (r0 < WallPlan.lo(s, side) || r1 > WallPlan.hi(s, side) || r0 <= WallPlan.GATE && r1 >= -WallPlan.GATE) return null;
        int d = outward ? Math.max(WallPlan.THICK, bO1 + 2 - line) : Math.min(-WallPlan.THICK, bO0 - 4 - line);
        if (Math.abs(d) > JOG_MOST) return null;
        BlockPos c = v.centre();
        int most = Integer.MIN_VALUE, least = Integer.MAX_VALUE;
        for (int a = r0; a <= r1; a++) most = Math.max(most, g[Math.max(0, Math.min(g.length - 1, a - lo))]);
        List<int[]> cells = new ArrayList<>();
        for (int a = r0; a <= r1; a++) for (int u = 0; u < WallPlan.THICK; u++) cells.add(new int[]{ a, line + d + u });
        int o0 = outward ? line + WallPlan.THICK : line + d + WallPlan.THICK, o1 = outward ? line + d - 1 : line - 1;
        for (int o = o0; o <= o1; o++) {
            for (int k = 0; k < WallPlan.THICK; k++) { cells.add(new int[]{ r0 + k, o }); cells.add(new int[]{ r1 - k, o }); }
        }
        for (int[] cell : cells) {
            // Clear of the build by a block all round, on clear ground, no building of the town's.
            for (int da = -1; da <= 1; da++) for (int dob = -1; dob <= 1; dob++) if (foreign.apply(cell[0] + da, cell[1] + dob)) return null;
            int[] q = WallPlan.offset(side, cell[1], cell[0]);
            int x = c.getX() + q[0], z = c.getZ() + q[1];
            int y = ground(level, x, z, c.getY(), true);                                // (through the wall's own stone)
            if (y == Integer.MIN_VALUE) y = waterTop(level, x, z, c.getY(), true);
            if (y != Integer.MIN_VALUE) {
                if (townBuilt(level, v, new BlockPos(x, y, z))) return null;
                most = Math.max(most, y);
                least = Math.min(least, y);
            }
        }
        // Level, but never raised more than RAISE_MOST over the lowest ground it crosses (cut into a rise instead).
        if (least != Integer.MAX_VALUE) most = Math.min(most, least + RAISE_MOST);
        return new int[]{ r0, r1, d, most, JOGGED, bA0, bA1, 0 };
    }

    /** Did the wall stand here already (its old line, or the wall as it is drawn now, with a column of it up)? The
     *  wall's own stone there is its own, not somebody's work. */
    private static boolean stood(WallPlan.Sides now, @Nullable WallPlan.Sides was, List<WallPlan.Tower> wasTowers, int dx, int dz) {
        return was != null && WallPlan.cell(was, wasTowers, dx, dz) != null;
    }

    /**
     * The natural ground of a column (the first air over it): from the surface under the leaves
     * (MOTION_BLOCKING_NO_LEAVES) down past whatever grows on it (plants, snow, a tree), anybody's build, anything
     * floating (a sky build, a showcase's platform, a bridge's deck) and, where the wall stands or stood, the wall
     * itself, to the world's own ground: earth or stone with something under it, or a road's paving or a field's earth
     * laid on it (see grounded). Earth far over the heart (more than ABOVE_HEART_MOST) with open air under it (a
     * thick floating island, an overhang) gives way to the ground under that. MIN_VALUE in water or a hole too deep.
     * A column of nothing the world grows (another world's stone) stands on its first solid block.
     */
    static int ground(ServerLevel level, int x, int z, int aroundY, boolean inPlan) {
        int y = Math.min(level.getMaxBuildHeight() - 1, Math.max(aroundY + 40,
            level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z)));
        int least = aroundY - 40, firstSolid = Integer.MIN_VALUE, high = Integer.MIN_VALUE;
        boolean under = false;                                   // open air met under the high ground
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (; y > least; y--) {
            BlockState st = level.getBlockState(p.set(x, y, z));
            if (!st.getFluidState().isEmpty() && !st.is(Blocks.LADDER)) return high != Integer.MIN_VALUE && !under ? high : Integer.MIN_VALUE;
            if (high != Integer.MIN_VALUE && st.isAir()) under = true;
            if (wild(level, p, st) || inPlan && mine(st)) continue;
            if (grounded(level, p, st)) {
                if (y + 1 <= aroundY + ABOVE_HEART_MOST || under) return y + 1;
                if (high == Integer.MIN_VALUE) high = y + 1;     // high ground: solid to here, or floating?
                continue;
            }
            if (firstSolid == Integer.MIN_VALUE && (y <= level.getMinBuildHeight() || !level.getBlockState(p.below()).isAir())) firstSolid = y + 1;
        }
        return high != Integer.MIN_VALUE ? high : firstSolid;
    }

    /** Is this block the world's own ground (not floating, not somebody's work): earth or stone with something under
     *  it (not air), or a road's paving or a field's earth laid on earth or stone? */
    static boolean grounded(ServerLevel level, BlockPos p, BlockState st) {
        if (p.getY() <= level.getMinBuildHeight()) return natural(st);             // the world's floor
        BlockState under = level.getBlockState(p.below());
        if (natural(st)) return !under.isAir();
        return (road(st) || st.is(Blocks.FARMLAND)) && natural(under);
    }

    /** The water's top at a column: the first air over it (MIN_VALUE where the column is dry, or a hole). */
    static int waterTop(ServerLevel level, int x, int z, int aroundY, boolean inPlan) {
        int y = Math.min(level.getMaxBuildHeight() - 1, Math.max(aroundY + 40,
            level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z)));
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (; y > aroundY - 40; y--) {
            BlockState st = level.getBlockState(p.set(x, y, z));
            if (!st.getFluidState().isEmpty() && !st.is(Blocks.LADDER) && !(inPlan && mine(st))) return y + 1;
            if (!wild(level, p, st) && !(inPlan && mine(st))) return Integer.MIN_VALUE;
        }
        return Integer.MIN_VALUE;
    }

    /** Water (or lava) the wall is laid into: the liquid itself and what only grows in it. */
    static boolean wet(BlockState st) {
        if (st.getFluidState().isEmpty()) return false;
        return st.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock || st.canBeReplaced() || st.is(Blocks.KELP)
            || st.is(Blocks.KELP_PLANT) || st.is(Blocks.BUBBLE_COLUMN);
    }

    /** What the wall may stand on: the world's own ground, a road's paving, a field's earth. */
    static boolean footing(BlockState st) {
        return natural(st) || road(st) || st.is(Blocks.FARMLAND);
    }

    /** What grows or lies on the world's own ground, which the wall clears out of its way: plants, snow, a tree; a
     *  field's crop on the line (harvested into the stores). */
    static boolean wild(ServerLevel level, BlockPos p, BlockState st) {
        if (st.isAir() || st.canBeReplaced() && st.getFluidState().isEmpty()) return true;
        if (st.is(BlockTags.CROPS) || st.getBlock() instanceof net.minecraft.world.level.block.StemBlock
            || st.getBlock() instanceof net.minecraft.world.level.block.AttachedStemBlock) return true;
        if (st.is(BlockTags.LEAVES)) {
            return !(st.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)
                && st.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT));
        }
        if (st.is(BlockTags.LOGS)) return com.jrpetty.mcassistant.entity.goal.BuildGoal.isTreeLog(level, p);
        if (st.is(BlockTags.REPLACEABLE_BY_TREES) || st.is(Blocks.LILY_PAD) || st.is(Blocks.AZALEA) || st.is(Blocks.FLOWERING_AZALEA)
            || st.is(Blocks.MOSS_CARPET) || st.is(Blocks.BIG_DRIPLEAF) || st.is(Blocks.BIG_DRIPLEAF_STEM) || st.is(Blocks.SMALL_DRIPLEAF)
            || st.is(Blocks.COBWEB) || st.is(Blocks.BEE_NEST) || st.is(Blocks.MANGROVE_ROOTS) || st.is(Blocks.POINTED_DRIPSTONE)) return true;
        return st.is(BlockTags.FLOWERS) || st.is(Blocks.SNOW) || st.is(Blocks.BAMBOO) || st.is(Blocks.SWEET_BERRY_BUSH)
            || st.is(Blocks.CACTUS) || st.is(Blocks.SUGAR_CANE) || st.is(Blocks.VINE) || st.is(Blocks.BROWN_MUSHROOM)
            || st.is(Blocks.RED_MUSHROOM) || st.is(Blocks.PUMPKIN) || st.is(Blocks.MELON)
            // [line459] And what was left out of it: two oaks planted at the corner of a town's line, and a cocoa pod on a wild tree, were each
            // taken for somebody's build, and the wall left open round them for good.
            || st.is(BlockTags.SAPLINGS) || st.is(Blocks.COCOA) || st.is(Blocks.BAMBOO_SAPLING) || st.is(Blocks.HANGING_ROOTS)
            || st.is(Blocks.MUSHROOM_STEM) || st.is(Blocks.BROWN_MUSHROOM_BLOCK) || st.is(Blocks.RED_MUSHROOM_BLOCK);
    }

    /** The wall's own: its stone in any age, and its fittings. */
    static boolean mine(BlockState st) {
        return tierOf(st) >= 0 || fitting(st);
    }

    /** Where the wall stands, what it clears out of its way or takes down: what grows there, and its own. */
    static boolean clearable(ServerLevel level, BlockPos p, BlockState st) {
        return wild(level, p, st) || mine(st);
    }

    /** The world's own ground: earth, stone, sand and the like. */
    static boolean natural(BlockState st) {
        return st.is(BlockTags.DIRT) || st.is(Blocks.GRASS_BLOCK) || st.is(BlockTags.BASE_STONE_OVERWORLD) || st.is(BlockTags.SAND)
            || st.is(Blocks.GRAVEL) || st.is(Blocks.CLAY) || st.is(Blocks.SNOW_BLOCK) || st.is(BlockTags.TERRACOTTA)
            || st.is(Blocks.SANDSTONE) || st.is(Blocks.RED_SANDSTONE) || st.is(Blocks.PACKED_ICE) || st.is(Blocks.ICE)
            || st.is(Blocks.DIRT_PATH) || st.is(BlockTags.ICE) || st.is(Blocks.CALCITE) || st.is(Blocks.MUD)
            || st.is(BlockTags.COAL_ORES) || st.is(BlockTags.IRON_ORES) || st.is(BlockTags.COPPER_ORES) || st.is(BlockTags.GOLD_ORES)
            || st.is(BlockTags.REDSTONE_ORES) || st.is(BlockTags.LAPIS_ORES) || st.is(BlockTags.DIAMOND_ORES) || st.is(BlockTags.EMERALD_ORES)
            || st.is(Blocks.DRIPSTONE_BLOCK) || st.is(Blocks.SMOOTH_BASALT) || st.is(Blocks.POWDER_SNOW) || st.is(Blocks.MAGMA_BLOCK)
            || st.is(Blocks.BEDROCK);
    }

    /** A road's paving: a worn path or a laid one. */
    static boolean road(BlockState st) {
        return st.is(Blocks.DIRT_PATH) || st.is(Blocks.COBBLESTONE) || st.is(Blocks.MOSSY_COBBLESTONE) || st.is(Blocks.STONE_BRICKS)
            || st.is(Blocks.GRAVEL) || st.is(Blocks.POLISHED_ANDESITE) || st.is(Blocks.SMOOTH_STONE) || st.is(Blocks.BRICKS)
            || st.is(Blocks.MUD_BRICKS) || st.is(BlockTags.SLABS);
    }

    /** Somebody's work standing on this column (a house, a fence, a lamp post): the wall keeps off it. The wall's
     *  own stone counts as the wall's only where the wall (or its old line) stands. */
    static boolean foreignOver(ServerLevel level, int x, int g, int z, int upTo, boolean inPlan) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = g; y <= upTo; y++) {
            BlockState st = level.getBlockState(p.set(x, y, z));
            if (wild(level, p, st) || inPlan && mine(st)) continue;
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ the wall, block by block

    /** One block of the wall as it should be: where, what, which way it faces, and (a door) which half and hinge. */
    record Want(BlockPos pos, Role role, Direction facing, int extra) {}

    /** The wall worked out for this sweep: its plan, its fit, its height and what it is built of. */
    static final class Wall {
        final Villages.Village village;
        final WallPlan.Sides sides;
        final List<WallPlan.Tower> towers;
        final Fit[] fits = new Fit[4];
        final int height, tier;
        /** [featbuild] A portcullis over each gate: the danger's towers' stage, in stone (TownDanger). */
        final boolean portcullis;
        final BlockPos heart;
        final int[] cornerGround = new int[4];
        final List<int[]> stairs;

        Wall(Villages.Village village, WallPlan.Sides sides, BlockPos heart, Villages.Age age) {
            this.village = village;
            this.sides = sides;
            // [featbuild] The wall as the town's danger has it (TownDanger): towers between the gatehouses and the corners
            // only at the towers' stage; a palisade below the stone stage whatever the age.
            List<WallPlan.Tower> all = WallPlan.towers(sides);
            if (!TownDanger.midTowers(village.id())) all.removeIf(t -> t.kind() == WallPlan.TowerKind.MID);
            this.towers = all;
            this.heart = heart;
            this.tier = TownDanger.tier(village.id(), tier(age));
            this.portcullis = TownDanger.portcullis(village.id(), this.tier);
            this.height = WallPlan.height(age.ordinal());
            this.stairs = WallPlan.stairs(sides, towers, height);
        }

        /** The ground a tower's top is measured from: the highest walkway ground under it, but never so high its top
         *  stands more than ABOVE_GROUND_MOST over the lowest natural ground under it. */
        int towerGround(WallPlan.Tower t) {
            if (t.kind() == WallPlan.TowerKind.CORNER) return cornerGround[towers.indexOf(t)];
            int half = WallPlan.TOWER / 2;
            int[] r = reach(fits[t.side()], t.centre() - half, t.centre() + half, height + TOWER_RISE);
            return Math.min(r[0], r[1]);
        }

        /** Over these columns of a fit: {the highest walkway ground, the most a walkway's ground may be for a part of
         *  the wall {@code rise} over it to stand within ABOVE_GROUND_MOST of the lowest natural ground there}. */
        static int[] reach(Fit f, int a0, int a1, int rise) {
            int most = Integer.MIN_VALUE, least = Integer.MAX_VALUE;
            for (int a = a0; a <= a1; a++) {
                most = Math.max(most, f.ground(a));
                int n = f.natural(a);
                if (n != Integer.MIN_VALUE && f.kind(a) != SPAN) least = Math.min(least, n);
            }
            return new int[]{ most, least == Integer.MAX_VALUE ? Integer.MAX_VALUE : least + ABOVE_GROUND_MOST - rise };
        }

        /** Does a tower stand here: none of its columns along the line left open (a cliff, a gulf) or spanning a dip?
         *  Where it does not, the curtain runs on through its place (or the land stands as the barrier). */
        boolean sited(WallPlan.Tower t) {
            if (t.kind() == WallPlan.TowerKind.CORNER) return true;
            int half = WallPlan.TOWER / 2;
            Fit f = fits[t.side()];
            for (int a = t.centre() - half; a <= t.centre() + half; a++) if (open(f.kind(a)) || f.kind(a) == SPAN) return false;
            return true;
        }

        /** The cells of the jogs round builds not of the town's: {side, layer (2 the outer face), the jog's level, its
         *  first across}, by TownPlan.cellKey. */
        final Map<Long, int[]> jogCells = new HashMap<>();
        /** The line's cells left where it goes round (or a build stands in): nothing of the wall is laid there. */
        final Set<Long> cut = new HashSet<>();
        /** A player's block met where the wall still wants to lay: the line is fitted again, round it. */
        volatile boolean replan;
        /** Each side's gate causeway, {out, in}: how many columns it runs past the wall's faces (0: dry ground there,
         *  or no dry ground in reach). Worked out once for the wall, when its gate is first looked at. */
        private final int[][] spurs = new int[4][];

        /** How far the causeway runs from this side's gate, out ({@code outward}) or in (0 while its ground is not all
         *  loaded: worked out when it is). */
        int spur(ServerLevel level, int side, boolean outward) {
            if (spurs[side] == null) {
                int[] made = spurs(level, this, side);
                if (made[0] < 0 || made[1] < 0) return 0;
                spurs[side] = made;
            }
            return spurs[side][outward ? 0 : 1];
        }

        /** Work out the jogs' cells and the line they leave, from the fits. */
        void jogs() {
            for (int side = 0; side < 4; side++) {
                int line = sides.of(side);
                for (int[] j : fits[side].jogs()) {
                    int c0 = j[MODE] == JOGGED ? j[R0] + WallPlan.THICK : j[A0], c1 = j[MODE] == JOGGED ? j[R1] - WallPlan.THICK : j[A1];
                    for (int a = c0; a <= c1; a++) {
                        for (int o = line; o < line + WallPlan.TOWER; o++) {
                            int[] q = WallPlan.offset(side, o, a);
                            cut.add(TownPlan.cellKey(q[0], q[1]));
                        }
                    }
                    if (j[MODE] == JOGGED) bend(side, line, j, jogCells);
                }
            }
        }

        /** The cells of one jog of a side's line. */
        static void bend(int side, int line, int[] j, Map<Long, int[]> into) {
            int d = j[D];
            boolean outward = d > 0;
            for (int a = j[R0]; a <= j[R1]; a++) {
                for (int u = 0; u < WallPlan.THICK; u++) {
                    int[] q = WallPlan.offset(side, line + d + u, a);
                    into.put(TownPlan.cellKey(q[0], q[1]), new int[]{ side, u, j[GROUND], j[R0] });
                }
            }
            int o0 = outward ? line + WallPlan.THICK : line + d + WallPlan.THICK, o1 = outward ? line + d - 1 : line - 1;
            for (int o = o0; o <= o1; o++) {
                for (int k = 0; k < WallPlan.THICK; k++) {
                    // The returns' outer faces: away from the pocket the jog makes (toward it, going inward).
                    int[] lowQ = WallPlan.offset(side, o, j[R0] + k), highQ = WallPlan.offset(side, o, j[R1] - k);
                    into.put(TownPlan.cellKey(lowQ[0], lowQ[1]), new int[]{ side, outward ? 2 - k : k, j[GROUND], j[R0] });
                    into.put(TownPlan.cellKey(highQ[0], highQ[1]), new int[]{ side, outward ? 2 - k : k, j[GROUND], j[R0] });
                }
            }
        }

        /** The walkway's level (where one stands on it) at this column of a side: its ground and the wall's height,
         *  raised toward a tower that stands higher, a block a step, as far as the caps allow over its own ground. */
        int top(int side, int a) {
            int own = fits[side].ground(a);
            int g = own;
            for (int i = 0; i < 4; i++) {
                for (int j = 0; j < 2; j++) {
                    if (ENDS[i][j * 2] != side) continue;
                    boolean hiEnd = ENDS[i][j * 2 + 1] == 1;
                    int r0 = hiEnd ? WallPlan.hi(sides, side) + 1 : WallPlan.lo(sides, side) - WallPlan.TOWER;
                    int r1 = r0 + WallPlan.TOWER - 1;
                    int d = a < r0 ? r0 - a : a > r1 ? a - r1 : 0;
                    g = Math.max(g, cornerGround[i] - d);
                }
            }
            for (WallPlan.Tower t : towers) {
                if (t.kind() == WallPlan.TowerKind.CORNER || t.side() != side || !sited(t)) continue;
                int r0 = t.centre() - 3, r1 = t.centre() + 3;
                int d = a < r0 ? r0 - a : a > r1 ? a - r1 : 0;
                g = Math.max(g, towerGround(t) - d);
            }
            int n = fits[side].natural(a);
            if (g > own && n != Integer.MIN_VALUE && fits[side].kind(a) != SPAN) g = Math.max(own, Math.min(g, n + RAISE_MOST));
            return g + height;
        }
    }

    /** The corners (NE, SE, SW, NW, as WallPlan.towers has them) and the two ends of sides they stand at: {side,
     *  1 its high end / 0 its low end} twice. */
    static final int[][] ENDS = { { TownPlan.NORTH, 1, TownPlan.EAST, 0 }, { TownPlan.EAST, 1, TownPlan.SOUTH, 1 },
        { TownPlan.SOUTH, 0, TownPlan.WEST, 1 }, { TownPlan.WEST, 0, TownPlan.NORTH, 0 } };

    @Nullable
    static Wall wall(ServerLevel level, Villages.Village v, WallPlan.Sides s) {
        Wall w = new Wall(v, s, v.centre(), Villages.ageOf(v.id()));
        for (int side = 0; side < 4; side++) {
            w.fits[side] = fit(level, v, s, side);
            if (w.fits[side] == null) return null;
        }
        w.jogs();
        // The corners: the higher of the two sides' ground under them, within the caps over the lower's.
        int[][] ends = ENDS;
        for (int i = 0; i < 4; i++) {
            int most = Integer.MIN_VALUE, cap = Integer.MAX_VALUE;
            for (int j = 0; j < 2; j++) {
                int side = ends[i][j * 2], hiEnd = ends[i][j * 2 + 1];
                int from = hiEnd == 1 ? WallPlan.hi(s, side) + 1 : WallPlan.lo(s, side) - WallPlan.TOWER;
                int[] r = Wall.reach(w.fits[side], from, from + WallPlan.TOWER - 1, w.height + TOWER_RISE);
                most = Math.max(most, r[0]);
                cap = Math.min(cap, r[1]);
            }
            w.cornerGround[i] = Math.min(most, cap);
        }
        return w;
    }

    /**
     * A gate's causeway, one column of the avenue's width: so many columns on from the wall's face this way, its deck's
     * top a block under the passage's floor. Water up to CAUSEWAY_FILL deep is filled to the deck; deeper, the deck
     * stands on a pier every PIER_EVERY columns and the water flows under it. The way over it is cleared to head height.
     */
    static void causeway(ServerLevel level, int x, int z, Direction dir, int floor, int length, List<Want> out) {
        for (int k = 1; k <= length; k++) {
            int px = x + dir.getStepX() * k, pz = z + dir.getStepZ() * k;
            if (!Arrived.here(level, px >> 4, pz >> 4)) return;
            int bed = foot(level, px, pz, floor - 1);
            boolean fill = bed != Integer.MIN_VALUE && floor - bed <= CAUSEWAY_FILL;
            boolean pier = bed != Integer.MIN_VALUE && (fill || k % PIER_EVERY == 0);
            int from = pier ? bed : floor - 1;
            for (int y = from; y < floor; y++) out.add(new Want(new BlockPos(px, y, pz), Role.BODY, dir, 0));
            out.add(new Want(new BlockPos(px, floor, pz), Role.AIR, dir, 0));
            out.add(new Want(new BlockPos(px, floor + 1, pz), Role.AIR, dir, 0));
        }
    }

    /** How far a side's gate causeway runs, {out, in}: across the avenue's width, to the first column where none of it
     *  is over water (0 where the gate's faces are on dry ground already, or no dry ground is in reach; -1 where its
     *  ground is not loaded yet). */
    static int[] spurs(ServerLevel level, Wall w, int side) {
        int line = w.sides.of(side);
        return new int[]{ spurLength(level, w, side, line + WallPlan.THICK - 1, 1), spurLength(level, w, side, line, -1) };
    }

    private static int spurLength(ServerLevel level, Wall w, int side, int face, int step) {
        for (int k = 1; k <= CAUSEWAY_MOST; k++) {
            boolean wet = false;
            for (int a = -WallPlan.GATE; a <= WallPlan.GATE && !wet; a++) {
                int[] o = WallPlan.offset(side, face + step * k, a);
                int x = w.heart.getX() + o[0], z = w.heart.getZ() + o[1];
                if (!Arrived.here(level, x >> 4, z >> 4)) return -1;
                wet = ground(level, x, z, w.heart.getY(), false) == Integer.MIN_VALUE && waterTop(level, x, z, w.heart.getY(), false) != Integer.MIN_VALUE;
            }
            if (!wet) return k - 1;
        }
        return 0;
    }

    /** Which way is out of the town, on a side. */
    static Direction outward(int side) {
        return switch (side) {
            case TownPlan.EAST -> Direction.EAST;
            case TownPlan.SOUTH -> Direction.SOUTH;
            case TownPlan.WEST -> Direction.WEST;
            default -> Direction.NORTH;
        };
    }

    /** The way along a side that its across grows. */
    static Direction alongward(int side) {
        return side == TownPlan.EAST || side == TownPlan.WEST ? Direction.SOUTH : Direction.EAST;
    }

    /** The lowest block of a column the wall stands on: down from here through anything it clears away, water, and
     *  somebody's work it is built round, to the world's own ground (or a road's paving, a field's earth): the bed
     *  under water, a ravine's floor. MIN_VALUE if there is none within DEEP (the wall is bridged across). */
    static int foot(ServerLevel level, int x, int z, int from) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = from; y > from - DEEP; y--) {
            BlockState st = level.getBlockState(p.set(x, y, z));
            if (wet(st) || clearable(level, p, st) || !footing(st)) continue;
            return y + 1;
        }
        return Integer.MIN_VALUE;
    }

    /** Everything the wall wants at one column (dx, dz from the heart). */
    static List<Want> wants(ServerLevel level, Wall w, int dx, int dz) {
        List<Want> out = new ArrayList<>();
        int x = w.heart.getX() + dx, z = w.heart.getZ() + dz;
        long key = TownPlan.cellKey(dx, dz);
        int[] jog = w.jogCells.get(key);
        if (jog != null) {
            if (Arrived.here(level, x >> 4, z >> 4)) jogWants(level, w, jog, x, z, out);
            return out;
        }
        if (w.cut.contains(key)) return out;                                   // gone round, or a build stands in here
        WallPlan.Cell c = WallPlan.cell(w.sides, w.towers, dx, dz);
        if (c == null) return out;
        if (!Arrived.here(level, x >> 4, z >> 4)) return out;                     // never a chunk loaded for the wall's sake
        Direction outD = outward(c.side()), along = alongward(c.side()), in = outD.getOpposite();
        Fit f = w.fits[c.side()];
        int a = c.across(), layer = c.layer();
        int kind = f.kind(a);
        if (c.kind() == WallPlan.Kind.TOWER) {
            if (w.sited(c.tower()) && !open(kind)) {
                tower(level, w, c, x, z, out);
                return out;
            }
            // No tower where the land is the barrier or the line spans a dip: the curtain runs on through its place.
            if (c.tower().kind() == WallPlan.TowerKind.CORNER || layer >= WallPlan.THICK) return out;
        }
        if (open(kind)) return out;
        int top = w.top(c.side(), a);
        int found = foot(level, x, z, top - 1);
        // Nothing to stand on within reach: hung from the walkway's level.
        int foot = found == Integer.MIN_VALUE || top - found > DEEP + w.height ? top - w.height - BRIDGE : found;
        boolean merlon = Math.floorMod(a, 2) == 0;
        if (kind == OPENING) {
            int floor = f.floor(a);
            foot = Math.min(foot, floor);
            boolean gate = Math.abs(a) <= WallPlan.GATE;
            boolean low = gate ? a == -WallPlan.GATE : f.kind(a - 1) != OPENING;
            boolean high = gate ? a == WallPlan.GATE : f.kind(a + 1) != OPENING;
            for (int y = foot; y < floor; y++) out.add(new Want(new BlockPos(x, y, z), Role.BODY, outD, 0));   // a causeway's, a dip's
            if (layer < 2) {
                out.add(new Want(new BlockPos(x, floor, z), Role.AIR, outD, 0));
                out.add(new Want(new BlockPos(x, floor + 1, z), Role.AIR, outD, 0));
                // The arch's shoulders at either side of the way through; over a gate's passage its portcullis, raised.
                if (low || high) out.add(new Want(new BlockPos(x, floor + 2, z), Role.ARCH, low ? along.getOpposite() : along, 1));
                else if (gate && layer == 1 && w.portcullis) out.add(new Want(new BlockPos(x, floor + 2, z), Role.GRATE, outD, 0));
                else out.add(new Want(new BlockPos(x, floor + 2, z), Role.AIR, outD, 0));
            } else {
                out.add(new Want(new BlockPos(x, floor, z), Role.DOOR, outD, a <= 0 && gate || low && !gate ? 0 : 2));
                out.add(new Want(new BlockPos(x, floor + 1, z), Role.DOOR, outD, a <= 0 && gate || low && !gate ? 1 : 3));
                out.add(new Want(new BlockPos(x, floor + 2, z), Role.BODY, outD, 0));
                if (gate) dress(w, a, x, z, floor, top, outD, in, out);
            }
            for (int y = floor + 3; y <= top - 2; y++) out.add(new Want(new BlockPos(x, y, z), Role.BODY, outD, 0));
            // Over water: the road carried on out of the gate (from its outer face) and in from it (its inner face).
            if (gate && layer != 1) causeway(level, x, z, layer == 2 ? outD : in, floor, w.spur(level, c.side(), layer == 2), out);
        } else if (kind == WATER) {
            // Over water: a pier every few columns; between them an arch over the water, a grate under it to the bed.
            int surface = f.floor(a);
            foot = Math.min(foot, surface - 1);
            if (Math.floorMod(a, PIER_EVERY) == 0) {
                for (int y = foot; y <= top - 2; y++) {
                    boolean face = layer != 1 && weathered(x, y, z);
                    out.add(new Want(new BlockPos(x, y, z), face ? Role.ACCENT : Role.BODY, outD, 0));
                }
            } else {
                if (layer == 1) {
                    for (int y = foot; y <= surface; y++) out.add(new Want(new BlockPos(x, y, z), Role.GRATE, outD, 0));
                } else {
                    out.add(new Want(new BlockPos(x, surface, z), Role.ARCH, layer == 0 ? in : outD, 1));
                }
                for (int y = surface + 1; y <= top - 2; y++) out.add(new Want(new BlockPos(x, y, z), Role.BODY, outD, 0));
            }
        } else if (kind == SPAN) {
            // Over a dip: the deck at the walkway's level; a pier down to the dip's floor every few columns where the
            // floor is in reach (PIER_MOST), never deeper; an arch under the deck between them.
            int under = top - 2 - SPAN_DECK;
            boolean pier = Math.floorMod(a, PIER_EVERY) == 0 && found != Integer.MIN_VALUE && top - w.height - found <= PIER_MOST;
            if (pier) {
                for (int y = found; y <= top - 2; y++) {
                    boolean face = layer != 1 && weathered(x, y, z);
                    out.add(new Want(new BlockPos(x, y, z), face ? Role.ACCENT : Role.BODY, outD, 0));
                }
            } else {
                out.add(new Want(new BlockPos(x, under, z), layer == 1 ? Role.BODY : Role.ARCH, layer == 0 ? in : outD, 1));
                for (int y = under + 1; y <= top - 2; y++) out.add(new Want(new BlockPos(x, y, z), Role.BODY, outD, 0));
            }
        } else {
            // A flight of steps up from inside, cut into the inner face.
            int step = -1;
            int[] flight = null;
            if (layer == 0 && kind == WALL) {
                for (int[] fl : w.stairs) {
                    if (fl[0] != c.side()) continue;
                    int k = WallPlan.stepAt(fl, w.height, a);
                    if (k >= 0) { step = k; flight = fl; }
                }
            }
            if (step >= 0) {
                int sy = top - w.height + step;
                for (int y = foot; y < sy; y++) out.add(new Want(new BlockPos(x, y, z), Role.BODY, outD, 0));
                Direction climb = flight[2] > 0 ? along : along.getOpposite();
                out.add(new Want(new BlockPos(x, sy, z), Role.STAIR, climb, 0));
                for (int y = sy + 1; y <= top + 1; y++) out.add(new Want(new BlockPos(x, y, z), Role.AIR, outD, 0));
                return out;
            }
            for (int y = foot; y <= top - 2; y++) {
                boolean face = layer == 2 && y < foot + PLINTH || layer != 1 && weathered(x, y, z);
                out.add(new Want(new BlockPos(x, y, z), face ? Role.ACCENT : layer == 1 && w.tier > WOOD ? Role.CORE : Role.BODY, outD, 0));
            }
        }
        // The top: the walkway's cap, the battlements on the outer face, a lantern on every fourth merlon.
        // The coping: the walkway's caps, and a line of it along the battlements' foot on the outer face.
        out.add(new Want(new BlockPos(x, top - 1, z), Role.CAP, along, 0));
        if (layer < 2) {
            out.add(new Want(new BlockPos(x, top, z), Role.AIR, outD, 0));
            out.add(new Want(new BlockPos(x, top + 1, z), Role.AIR, outD, 0));
        } else if (merlon) {
            out.add(new Want(new BlockPos(x, top, z), Role.MERLON, outD, 0));
            if (Math.floorMod(a, 8) == 0) out.add(new Want(new BlockPos(x, top + 1, z), Role.LANTERN, outD, 0));
        } else {
            out.add(new Want(new BlockPos(x, top, z), Role.AIR, outD, 0));
        }
        // A torch on the inner face over the street, every eight.
        if (layer == 0 && kind == WALL && Math.floorMod(a, 8) == 4) {
            BlockPos t = new BlockPos(x, w.fits[c.side()].ground(a) + 3, z).relative(in);
            if (t.getY() < top - 1) out.add(new Want(t, Role.TORCH, in, 0));
        }
        if (kind == BUILT) {
            for (int i = 0; i < out.size(); i++) {
                Want o = out.get(i);
                if (o.role() == Role.BODY || o.role() == Role.CORE || o.role() == Role.ACCENT || o.role() == Role.CAP || o.role() == Role.MERLON || o.role() == Role.AIR) {
                    out.set(i, new Want(o.pos(), o.role(), o.facing(), o.extra() | ROUND));
                }
            }
        }
        return out;
    }

    /** A column of a jog round a build: the curtain as anywhere, at the jog's own level, battlements on its outer face. */
    static void jogWants(ServerLevel level, Wall w, int[] jog, int x, int z, List<Want> out) {
        int top = jog[2] + w.height, layer = jog[1];
        int foot = foot(level, x, z, top - 1);
        if (foot == Integer.MIN_VALUE || top - foot > DEEP + w.height) foot = top - w.height - BRIDGE;
        Direction outD = outward(jog[0]);
        for (int y = foot; y <= top - 2; y++) {
            boolean face = layer == 2 && y < foot + PLINTH || layer != 1 && weathered(x, y, z);
            out.add(new Want(new BlockPos(x, y, z), face ? Role.ACCENT : Role.BODY, outD, 0));
        }
        out.add(new Want(new BlockPos(x, top - 1, z), Role.CAP, alongward(jog[0]), 0));
        if (layer == 2 && Math.floorMod(x + z, 2) == 0) {
            out.add(new Want(new BlockPos(x, top, z), Role.MERLON, outD, 0));
        } else {
            out.add(new Want(new BlockPos(x, top, z), Role.AIR, outD, 0));
            if (layer < 2) out.add(new Want(new BlockPos(x, top + 1, z), Role.AIR, outD, 0));
        }
    }

    /** Over a gate's arch, outside: the town's name on a sign in the middle and a lantern hung from a bracket either side
     *  (the town's banner over the sign is hung by its banner works: bannerPlaces). */
    static void dress(Wall w, int a, int x, int z, int floor, int top, Direction outD, Direction in, List<Want> out) {
        BlockPos face = new BlockPos(x, floor, z).relative(outD);
        if (a == 0) out.add(new Want(face.above(2), Role.SIGN, outD, 0));
        else if (Math.abs(a) == WallPlan.GATE && floor + 3 <= top - 1) {
            out.add(new Want(face.above(3), Role.BODY, outD, 0));             // a stone bracket out from the face
            out.add(new Want(face.above(2), Role.LANTERN, outD, 1));
        }
    }

    /** A tower's column: solid to the walkway, the walkway through it, solid three more, crenels round its top;
     *  a ladder from the street inside it up to the walkway and another on up to its top; a lantern on top. */
    static void tower(ServerLevel level, Wall w, WallPlan.Cell c, int x, int z, List<Want> out) {
        WallPlan.Tower t = c.tower();
        int top = w.towerGround(t) + w.height;
        int foot = foot(level, x, z, top - 1);
        int dx = x - w.heart.getX(), dz = z - w.heart.getZ();
        if (foot == Integer.MIN_VALUE || top - foot > DEEP + w.height + 3) foot = top - w.height - BRIDGE;   // over a gulf: hung from the walkway's level
        int i = c.across() - (t.centre() - 3), layer = c.layer();
        Direction outD = outward(t.side()), in = outD.getOpposite();
        boolean corner = t.kind() == WallPlan.TowerKind.CORNER;
        // The walkway's way through: straight through a tower on a side; round the inner corner of a corner tower.
        boolean passage;
        if (corner) {
            int icx = Math.abs(t.x0()) < Math.abs(t.x1()) ? t.x0() : t.x1();
            int icz = Math.abs(t.z0()) < Math.abs(t.z1()) ? t.z0() : t.z1();
            passage = Math.abs(dx - icx) <= 1 && Math.abs(dz - icz) <= 1;
        } else {
            passage = layer <= 1;
        }
        boolean shaft = !corner && i == 3 && layer == 0;                       // the ladder up from the street
        boolean upper;                                                         // the ladder on up to the top
        Direction upperFacing;
        if (corner) {
            int icx = Math.abs(t.x0()) < Math.abs(t.x1()) ? t.x0() : t.x1();
            int icz = Math.abs(t.z0()) < Math.abs(t.z1()) ? t.z0() : t.z1();
            int ox = t.x0() == icx ? 1 : -1, oz = t.z0() == icz ? 1 : -1;      // the way out from the inner corner
            upper = dx == icx + ox && dz == icz + oz;
            upperFacing = Math.abs(ox) > 0 ? (ox > 0 ? Direction.WEST : Direction.EAST) : Direction.NORTH;
        } else {
            upper = i == 3 && layer == 1;
            upperFacing = in;
        }
        boolean rim = i == 0 || i == 6 || layer == 0 || layer == 6;
        int street = w.fits[t.side()].floor(c.across());                        // the ladder from the street (or the water's top)
        for (int y = foot; y <= top - 1; y++) {
            if (shaft && y >= Math.min(street, top - 1)) out.add(new Want(new BlockPos(x, y, z), Role.LADDER, in, 0));
            else {
                boolean face = rim && (y < foot + PLINTH || weathered(x, y, z));
                out.add(new Want(new BlockPos(x, y, z), face ? Role.ACCENT : Role.BODY, outD, 0));
            }
        }
        for (int y = top; y <= top + 1; y++) {
            if (upper) out.add(new Want(new BlockPos(x, y, z), Role.LADDER, upperFacing, 0));
            else out.add(new Want(new BlockPos(x, y, z), passage ? Role.AIR : Role.BODY, outD, 0));
        }
        // The parapet's floor, its rim a course of corbels: steps hung upside down, cut away underneath on the outside.
        if (upper) out.add(new Want(new BlockPos(x, top + 2, z), Role.LADDER, upperFacing, 0));
        else if (rim) out.add(new Want(new BlockPos(x, top + 2, z), Role.ARCH, corbel(t, x - w.heart.getX(), z - w.heart.getZ()), 0));
        else out.add(new Want(new BlockPos(x, top + 2, z), Role.CAP, outD, 0));
        if (rim) {
            boolean crenel = (i + layer) % 2 == 0 || (i == 0 || i == 6) && (layer == 0 || layer == 6);
            out.add(new Want(new BlockPos(x, top + 3, z), crenel ? Role.MERLON : Role.AIR, outD, 0));
        } else if (i == 3 && layer == 3) {
            out.add(new Want(new BlockPos(x, top + 3, z), Role.LANTERN, outD, 0));
        } else {
            out.add(new Want(new BlockPos(x, top + 3, z), Role.AIR, outD, 0));
        }
    }

    // ------------------------------------------------------------------ the sections

    /** Is this stone of a face one of the weathered ones (mossy, cracked): one in ACCENT_EVERY, scattered. */
    static boolean weathered(int x, int y, int z) {
        return Math.floorMod(x * 31 + y * 17 + z * 7, ACCENT_EVERY) == 0;
    }

    /** Which way a corbel on a tower's rim faces: in from the face it is on (its cut-away side out). */
    static Direction corbel(WallPlan.Tower t, int dx, int dz) {
        if (dx == t.x0()) return Direction.EAST;
        if (dx == t.x1()) return Direction.WEST;
        if (dz == t.z0()) return Direction.SOUTH;
        return Direction.NORTH;
    }

    /** The wall's sections in the order they go up: the gatehouses, the corner towers, the towers between, the
     *  curtain a run at a time, each its columns. */
    static Map<String, List<int[]>> sections(Wall w) {
        Map<String, List<int[]>> by = new LinkedHashMap<>();
        List<String> order = new ArrayList<>();
        String[] names = { "north", "east", "south", "west" };
        for (int side = 0; side < 4; side++) order.add("the " + names[side] + " gatehouse");
        String[] corners = { "the north-east tower", "the south-east tower", "the south-west tower", "the north-west tower" };
        for (String cn : corners) order.add(cn);
        for (String o : order) by.put(o, new ArrayList<>());
        for (int[] col : WallPlan.columns(w.sides, w.towers)) {
            WallPlan.Cell c = WallPlan.cell(w.sides, w.towers, col[0], col[1]);
            if (c == null) continue;
            String key;
            if (c.kind() == WallPlan.Kind.GATE) key = "the " + names[c.side()] + " gatehouse";
            else if (c.kind() == WallPlan.Kind.TOWER) {
                WallPlan.Tower t = c.tower();
                key = switch (t.kind()) {
                    case FLANK -> "the " + names[t.side()] + " gatehouse";
                    case CORNER -> corners[w.towers.indexOf(t)];
                    case MID -> "a tower on the " + names[t.side()] + " wall (" + t.centre() + ")";
                };
            } else {
                int run = Math.floorDiv(c.across(), RUN);
                key = "the " + names[c.side()] + " wall, run " + run;
            }
            by.computeIfAbsent(key, k -> new ArrayList<>()).add(col);
        }
        // The jogs round builds not of the town's, each a section of its own.
        for (Map.Entry<Long, int[]> e : w.jogCells.entrySet()) {
            int[] j = e.getValue();
            long k = e.getKey();
            int dx = (int) (k >> 32), dz = (int) k;
            by.computeIfAbsent("the " + names[j[0]] + " wall, round a build (" + j[3] + ")", n -> new ArrayList<>()).add(new int[]{ dx, dz });
        }
        // The curtain's runs: the ones by the gates first.
        List<Map.Entry<String, List<int[]>>> rest = new ArrayList<>();
        Map<String, List<int[]>> sorted = new LinkedHashMap<>();
        for (Map.Entry<String, List<int[]>> e : by.entrySet()) {
            if (order.contains(e.getKey())) sorted.put(e.getKey(), e.getValue());
            else rest.add(e);
        }
        rest.sort(Comparator.comparingInt((Map.Entry<String, List<int[]>> e) -> {             // [wall456] out from the gates, towers and curtain as they come
                int[] col = e.getValue().get(0);
                WallPlan.Cell c = WallPlan.cell(w.sides, w.towers, col[0], col[1]);
                return c == null ? 0 : Math.abs(c.across());
            }));
        // (and the corners where the two meet)
        for (int i = 4; i < order.size(); i++) { List<int[]> cols = sorted.remove(order.get(i)); rest.add(Map.entry(order.get(i), cols)); }
        for (Map.Entry<String, List<int[]>> e : rest) sorted.put(e.getKey(), e.getValue());
        return sorted;
    }

    // ------------------------------------------------------------------ keeping it

    /** What the town knows of its wall between looks. */
    static final class State {
        WallPlan.Sides sides;
        Wall wall;
        Map<String, List<int[]>> sections;
        List<String> names = List.of();
        int at, cursor;
        /** [wall456] The section each crew is at, whose turn it is, and the sections with nothing to be done at them for now (till when). */
        final Map<Integer, String> crews = new HashMap<>();
        final Map<String, Long> rested = new HashMap<>();
        final Map<String, Integer> misses = new HashMap<>();
        /** [held458] Blocks a hand stood at and could not lay, and until when they are passed over; and where the old line was last being taken down. */
        final Map<BlockPos, Long> passed = new HashMap<>();
        /** [bend475] Where each hand at the old lines was last; what of them still stands (top first), when that was last gone over; and the look being taken. */
        final Map<Integer, BlockPos> oldAt = new HashMap<>();
        @Nullable List<BlockPos> down, downNext;
        /** Of those, what stands in the middle of a town, this one or the next: it goes first. */
        final Set<BlockPos> downTown = new HashSet<>();
        /** [door480] And what stands before somebody's door, this town's or the next one's: before all the rest. */
        final Set<BlockPos> downDoor = new HashSet<>(), downDoorNext = new HashSet<>();
        @Nullable List<int[]> downCols;
        int downAt, downBends;
        boolean downStubs, downAway, downAwayNext, bent;
        long downSince = -100000L, bentAt = -100000L, downDay = -1L;
        final Set<String> worked = new HashSet<>();
        int turn;
        long countedAt = -100000L, day = -1L;
        int dayLaid, refaced;
        /** [wall456] Stone cut for it and not laid yet, by the load (a crew's pile at the foot of the wall). */
        final Map<net.minecraft.world.item.Item, Integer> load = new HashMap<>();
        int[] best;
        long bestAt = -100000L;
        final Map<String, Count> counts = new HashMap<>();
        long surveyed = -100000L, lastWork = -100000L;
        int total, laid, blocked, waiting;
        final Map<String, Integer> wanted = new LinkedHashMap<>();
        final List<BlockPos> doors = new ArrayList<>();
        final Set<String> finished = new HashSet<>();
        Boolean shut;
        boolean takingDown;
        /** The ways through it (gates and posterns) as the wall is drawn now. */
        List<Opening> openings = List.of();
        /** Is the portcullis down (the bell)? */
        Boolean lowered;
        /** A gate opened for a wagon after dark: shut again after this tick. */
        long heldOpen;
        /** When the line was last fitted again round a player's build. */
        long replanned = -100000L;
        /** [wall456] The wall as it was before it was fitted again round somebody's work, how it was fitted, and when it may next be looked at again. */
        @Nullable Wall refit;
        String fits = "";
        long refitAfter = Long.MIN_VALUE;
        /** [wall457] The stores gave no stone for the block last asked for; till when the crews are not called for it; the day it was last logged. */
        boolean refused;
        /** [ground460] How often the next section to be counted was found with its ground not there yet, and where each crew was last at work. */
        int waits;
        final Map<Integer, BlockPos> wasAt = new HashMap<>();
        /** [tally460] The day's turns at the works: blocks laid; waiting for a hand on its way; no stone let out; nothing it could lay; no stretch to do. */
        final int[] turns = new int[5];
        long standDown = Long.MIN_VALUE, refusedOn = -1;
        /** The sections found with no stone of an older fit over their caps since the wall was last worked out. */
        final Set<String> trimmed = new HashSet<>();
    }

    /**
     * A way through the wall: a gate on an avenue or a postern on a cross street. Its side and its middle along it, the
     * floor of its passage, its doors (the lower halves), its portcullis's dropped cells (a gate from the Iron Age),
     * a spot just inside it in the street and one out past its towers.
     */
    record Opening(int side, int across, boolean gate, int floor, List<BlockPos> doors, List<BlockPos> portcullis,
                   BlockPos inside, BlockPos outside) {}

    /** The passages through every town's wall: a column's key to its floor (TradeWagon.ground: a wheel under an arch). */
    private static final Map<Long, Integer> PASSAGE = new ConcurrentHashMap<>();
    private static final Map<UUID, List<Long>> PASSAGES_OF = new ConcurrentHashMap<>();

    private static long colKey(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    /** The wall's ways through, worked out from its fit: each run of opening columns along a side. */
    static List<Opening> openings(Wall w) {
        List<Opening> out = new ArrayList<>();
        BlockPos c = w.heart;
        for (int side = 0; side < 4; side++) {
            Fit f = w.fits[side];
            int line = w.sides.of(side), lo = WallPlan.lo(w.sides, side), hi = WallPlan.hi(w.sides, side);
            for (int a = lo; a <= hi; a++) {
                if (f.kind(a) != OPENING) continue;
                int a0 = a;
                while (a + 1 <= hi && f.kind(a + 1) == OPENING) a++;
                int mid = (a0 + a) / 2, floor = f.floor(mid);
                boolean gate = Math.abs(mid) <= WallPlan.GATE;
                List<BlockPos> doors = new ArrayList<>(), drop = new ArrayList<>();
                for (int k = a0; k <= a; k++) {
                    int[] o = WallPlan.offset(side, line + WallPlan.THICK - 1, k), q = WallPlan.offset(side, line + 1, k);
                    doors.add(new BlockPos(c.getX() + o[0], f.floor(k), c.getZ() + o[1]));
                    if (gate && w.portcullis) {
                        for (int y = 0; y < 2; y++) drop.add(new BlockPos(c.getX() + q[0], f.floor(k) + y, c.getZ() + q[1]));
                    }
                }
                int[] in = WallPlan.offset(side, line - 2, mid), outside = WallPlan.offset(side, line + WallPlan.BAND + 2, mid);
                out.add(new Opening(side, mid, gate, floor, doors, drop, new BlockPos(c.getX() + in[0], floor, c.getZ() + in[1]),
                    new BlockPos(c.getX() + outside[0], floor, c.getZ() + outside[1])));
            }
        }
        return out;
    }

    /** The town's passages put where the wagons look for them. */
    private static void passages(UUID id, Wall w, List<Opening> ops) {
        List<Long> was = PASSAGES_OF.remove(id);
        if (was != null) for (long k : was) PASSAGE.remove(k);
        List<Long> keys = new ArrayList<>();
        BlockPos c = w.heart;
        for (Opening o : ops) {
            int line = w.sides.of(o.side());
            Fit f = w.fits[o.side()];
            for (int a = o.across() - WallPlan.GATE - 1; a <= o.across() + WallPlan.GATE + 1; a++) {
                if (f.kind(a) != OPENING) continue;
                for (int u = 0; u < WallPlan.THICK; u++) {
                    int[] q = WallPlan.offset(o.side(), line + u, a);
                    long k = colKey(c.getX() + q[0], c.getZ() + q[1]);
                    PASSAGE.put(k, f.floor(a));
                    keys.add(k);
                }
            }
        }
        PASSAGES_OF.put(id, keys);
    }

    /** [defence] Under an arch of a town wall: the passage's floor at this column (a wagon's wheels), or MIN_VALUE. */
    public static int underArch(int x, int z) {
        if (PASSAGE.isEmpty()) return Integer.MIN_VALUE;
        Integer f = PASSAGE.get(colKey(x, z));
        return f == null ? Integer.MIN_VALUE : f;
    }

    /**
     * [defence] A wagon on the road here (TradeWagon.place): a gate of its own town's wall it is coming up to is opened
     * for it, if shut, and shut again behind it after dark.
     */
    public static void wagonAt(ServerLevel level, @Nullable UUID town, double x, double z) {
        if (town == null || PASSAGE.isEmpty()) return;
        State st = STATES.get(town);
        if (st == null || st.openings.isEmpty()) return;
        for (Opening o : st.openings) {
            BlockPos d = o.doors().get(o.doors().size() / 2);
            if (Math.abs(d.getX() + 0.5 - x) > 9 || Math.abs(d.getZ() + 0.5 - z) > 9) continue;
            boolean opened = false;
            for (BlockPos p : o.doors()) {
                if (!Arrived.at(level, p)) continue;
                BlockState bs = level.getBlockState(p);
                if (bs.getBlock() instanceof DoorBlock door && !bs.getValue(DoorBlock.OPEN)) {
                    door.setOpen(null, level, bs, p, true);
                    opened = true;
                }
            }
            if (opened || Boolean.TRUE.equals(st.shut)) st.heldOpen = level.getGameTime() + 60L;
            return;
        }
    }

    /**
     * [defence] Where a road out of the town leaves it (Caravans.way): out along the same avenue past the wall's
     * gatehouse once the wall is going up, so wagons and caravans go out (and come in) by the gate.
     */
    public static BlockPos pastTheGate(Villages.Village v, BlockPos exit) {
        if (!live() || Ledger.note(v.id(), BEGUN) == null) return exit;
        int dx = exit.getX() - v.centre().getX(), dz = exit.getZ() - v.centre().getZ();
        int side = Math.abs(dx) >= Math.abs(dz) ? (dx >= 0 ? TownPlan.EAST : TownPlan.WEST) : (dz >= 0 ? TownPlan.SOUTH : TownPlan.NORTH);
        int out = sides(v.id()).of(side) + WallPlan.BAND + 3;
        if (Math.max(Math.abs(dx), Math.abs(dz)) >= out) return exit;
        int[] o = WallPlan.offset(side, out, 0);
        return new BlockPos(v.centre().getX() + o[0], exit.getY(), v.centre().getZ() + o[1]);
    }

    /** [defence] Where the town's banner hangs on its wall (Heraldry.places): over each gate's arch, outside. */
    static List<Heraldry.Place> bannerPlaces(ServerLevel level, UUID village) {
        List<Heraldry.Place> out = new ArrayList<>();
        State st = STATES.get(village);
        if (st == null || st.wall == null || !live()) return out;
        String[] names = { "north", "east", "south", "west" };
        for (Opening o : st.openings) {
            if (!o.gate() || o.doors().isEmpty()) continue;
            BlockPos d = o.doors().get(o.doors().size() / 2);
            if (!(Arrived.at(level, d) && level.getBlockState(d).getBlock() instanceof DoorBlock)) continue;    // once the gate is hung
            Direction outD = outward(o.side());
            BlockPos at = d.above(4).relative(outD);
            if (!level.getBlockState(at.relative(outD.getOpposite())).isFaceSturdy(level, at.relative(outD.getOpposite()), outD)) continue;
            out.add(new Heraldry.Place(new Culture.Spot(at, outD), "the " + names[o.side()] + " gate"));
        }
        return out;
    }

    private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();
    /** Tests: let the works go on in a town that has not got its essentials yet. */
    private static volatile boolean readyForTests;
    /** Tests: the wall stood down (no plan, no ring kept, no works) for the other features' tests (Kit.reset); the
     *  defence tests stand it up. */
    private static volatile boolean standDown;

    public static void standDownForTests(boolean down) {
        standDown = down;
    }

    /** Does the town wall go on at all (the config, and not stood down for a test)? */
    public static boolean live() {
        return AssistantConfig.castleWalls() && !standDown;
    }

    public static void resetForTests() {
        STATES.clear();
        PASSAGE.clear();
        PASSAGES_OF.clear();
        KEEPERS.clear();
        HAILED.clear();
        readyForTests = false;
        TownDanger.resetForTests();                                       // [featbuild] the wall by its age, unless a test stages it
        NightWatch.resetForTests();
    }

    public static void readyForTests(boolean on) {
        readyForTests = on;
    }

    /** Has the town what comes first (its stores, its homes and its food) and the hands to spare for a wall? */
    static boolean ready(UUID id) {
        if (!live()) return false;
        if (!TownDanger.wallWanted(id)) return false;                    // [featbuild] an open town: the danger calls for no wall yet
        if (readyForTests) return true;
        if (Villages.headcount(id) < BigWorks.GROWN_AT_LEAST) return false;
        if (!Villages.hasBuilt(id, "storage") && !Villages.hasBuilt(id, "storehouse")) return false;
        // [wall456] (A growing town is always a few beds short: one of a hundred and ninety, nine without, had nobody at its wall for days on end.)
        return !Market.hungry(id) && Market.homesShort(id) <= Math.max(2, Villages.headcount(id) / 12);
    }

    /** Does the wall stand (most of it laid)? */
    public static boolean stands(UUID id) {
        State st = STATES.get(id);
        return st != null && st.total > 0 && (st.laid + st.refaced + st.blocked) * 10 >= st.total * 9;
    }

    /**
     * Seen to from the watch's look round (Raids.tick, every second): its gates shut at dusk and when the bell rings
     * and opened in the morning; and every five seconds a dozen blocks laid, refaced or taken down.
     */
    public static void keep(ServerLevel level, Villages.Village v) {
        if (!live()) return;
        if (Founding.settling(level, v.centre(), 16)) return;   // [city26] not while the founding is still making the ground it stands on
        com.jrpetty.mcassistant.Guard.run("castle wall", () -> keepNow(level, v));
        com.jrpetty.mcassistant.Guard.run("town danger", () -> TownDanger.tick(level, v));        // [featbuild] the danger reckoned again
        com.jrpetty.mcassistant.Guard.run("night watch", () -> NightWatch.tick(level, v));        // [featbuild] the night watch's look out
    }

    private static void keepNow(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        State st = STATES.computeIfAbsent(id, k -> new State());
        long now = level.getGameTime();
        // The gates: only on the change, so a folk opening a door to go through isn't fought by the watch.
        long t = level.getDayTime() % 24000L;
        boolean alarm = Raids.underAlarm(id);
        boolean shut = (t >= Ethos.gatesShut(id) && t < Ethos.gatesOpen(id)) || alarm;
        if (st.shut == null || st.shut != shut) {
            if (!st.doors.isEmpty() || st.shut != null) shutGates(level, st, shut);
            st.shut = shut;
        } else if (shut && st.heldOpen != 0 && now > st.heldOpen) {
            st.heldOpen = 0;
            shutGates(level, st, true);                                  // shut again behind the wagon
        }
        // The portcullis: dropped when the bell rings, raised at the all-clear.
        if (st.lowered == null ? alarm : st.lowered != alarm) {
            portcullis(level, st, alarm);
            st.lowered = alarm;
        }
        int crews = crews(id, st);
        if (now - st.lastWork < EVERY / Math.min(5, crews) && now >= st.lastWork) return;       // [wall456] one crew's turn at a time
        st.lastWork = now;
        st.turn = (st.turn + 1) % crews;
        if (!ready(id)) {
            // A wall already begun is known (its gates for the wagons, the watch and the banners) though no work goes on.
            if (st.wall == null && Ledger.note(id, BEGUN) != null) work(level, v, st, FREE, 0);
            return;
        }
        ZoneChests.keeping(() -> { work(level, v, st, HAND, BATCH); return null; });   // [smooth113] one look round the stores
    }

    /** How the works go: by a hand, paid out of the stores (the game); at once, paid (tests); at once, out of
     *  nothing (the pictures). */
    static final int HAND = 0, NOW = 1, FREE = 2;

    /** One look at the wall's works: a batch laid, or the next section looked at. Returns blocks set. */
    static int work(ServerLevel level, Villages.Village v, State st, int mode, int batch) {
        UUID id = v.id();
        long now = level.getGameTime();
        if (st.wall == null || now - st.surveyed >= SURVEY || now < st.surveyed) {
            if (mode == HAND || batch == 0) {                                           // [ground460] its ground first, a side at a time
                replan(level, id);
                WallPlan.Sides known = sides(id);
                if (!sidesFitted(level, v, known)) {
                    Wall drawn = st.wall != null ? st.wall : st.refit;
                    if (mode != HAND || drawn == null || !known.equals(st.sides)) return 0;
                    // Being fitted again round somebody's work: the crews go on at it as it is drawn till that is done.
                    st.refit = drawn;
                    st.wall = drawn;
                    st.surveyed = now - SURVEY + 60L;
                }
            }
        }
        if (st.wall == null || now - st.surveyed >= SURVEY || now < st.surveyed) {
            if (mode != HAND && batch != 0) replan(level, id);
            WallPlan.Sides s = sides(id);
            if (Ledger.note(id, SIDES) == null) Ledger.note(id, SIDES, s.encode());
            if (SiteClaims.own(id).stream().noneMatch(c -> c.kind().equals("wall"))) claimRing(id, s);
            Wall w = wall(level, v, s);
            if (w == null) return 0;                               // its ground not all loaded yet
            // [wall456] Fitted again round somebody's work, it is the same wall: its count is kept (a town whose line met a chest began its count
            // over every two minutes, and never knew how much of its wall was up). The fit no different, it is not looked at again for a day.
            Wall was = st.wall != null ? st.wall : st.refit;
            if (st.refit != null && st.fits.equals(fits(id, s))) st.refitAfter = now + 24000L;
            st.refit = null;
            if (!s.equals(st.sides) || was == null || was.height != w.height || was.tier != w.tier
                || was.towers.size() != w.towers.size() || was.portcullis != w.portcullis) {   // [featbuild] a new stage
                st.counts.clear();
                st.rested.clear();                                     // [wall456]
            }
            st.sides = s;
            st.wall = w;
            st.openings = openings(w);
            passages(id, w, st.openings);
            st.sections = sections(w);
            st.trimmed.clear();
            st.names = new ArrayList<>(st.sections.keySet());
            st.counts.keySet().retainAll(st.sections.keySet());
            st.at = 0;
            st.surveyed = now;
            st.rested.values().removeIf(until -> until <= now);                       // [wall456]
            st.passed.values().removeIf(until -> until <= now);                       // [held458]
            st.crews.values().removeIf(n -> !st.sections.containsKey(n));
            if (mode != HAND) survey(level, v, st);
        }
        // In the game a section is counted a look (never the whole wall in one tick); counted, it is all known.
        if (mode == HAND && !st.names.isEmpty() && (now - st.countedAt >= (st.counts.size() < st.names.size() ? EVERY / 5 : EVERY / 2) || now < st.countedAt)) {
            st.countedAt = now;
            // [ground460] Only with all its ground there: one counted with none of it was "up", and the crews passed it over for good. What has not
            // been counted since the world was opened is asked for, two ahead.
            String next = st.names.get(st.cursor % st.names.size());
            boolean known = st.counts.containsKey(next);
            if (!known) for (int i = 1; i <= 2; i++) {
                String after = st.names.get((st.cursor + i) % st.names.size());
                if (!st.counts.containsKey(after)) arrived(level, v, st, after, true);
            }
            if (arrived(level, v, st, next, !known)) {
                count(level, v, st, next, spare(level, v, st));
                st.cursor++;
                st.waits = 0;
            } else if (known || ++st.waits > 10) {
                st.cursor++;
                st.waits = 0;
            }
        }
        int set = 0;
        if (mode == HAND) {                                                            // [wall456]
            if (st.turn == 0 && (stub(id) || bent(id, st, now))) takeDown(level, v, st, mode, batch);   // [line456] what was put up of a line given up
            if (STATES.get(id) != st) return 0;
            set = crew(level, v, st, batch);
            daysWork(level, v, st, set);
        } else
        // A section at a time; the next when this one has nothing left to do with what the stores hold.
        for (int tries = 0; tries < 6 * st.names.size() + 6 && set < batch; tries++) {
            if (st.at >= st.names.size()) break;
            String name = st.names.get(st.at);
            int r = section(level, v, st, name, mode, batch - set);
            if (r > 0) { set += r; if (mode == HAND) return set; continue; }
            if (r < 0) return set;                                  // a hand on its way
            if (st.finished.add(name) && mode != FREE && Ledger.note(id, BEGUN) != null) {
                Villages.tell(id, level.getDayTime() / 24000L, capital(name) + " of the town wall was finished");
            }
            st.at++;
        }
        // All of it up: the old line, if it was moved out, comes down.
        if ((mode == HAND ? set == 0 && st.turn == 0 && done(st) : st.at >= st.names.size()) && old(id) != null) set += takeDown(level, v, st, mode, batch - set);
        // A player built on the line since it was fitted: fitted again (round it), at most once a survey.
        if (st.wall != null && st.wall.replan && st.refit == null && (now - st.replanned >= SURVEY && now >= st.refitAfter || now < st.replanned || mode != HAND)) {
            st.replanned = now;
            st.fits = fits(id, st.sides);
            for (int side = 0; side < 4; side++) {
                keepBends(id, fitKey(st.sides, side));                                       // [bend475]
                Ledger.forget(id, fitKey(st.sides, side));
            }
            st.bentAt = -100000L;
            st.refit = st.wall;
            st.wall = null;
            if (mode != HAND) st.counts.clear();
            st.surveyed = -100000L;
        }
        return set;
    }

    /** Count the whole wall at once (the tests, the command): blocks wanted, laid, left out, what the rest wants. */
    static void survey(ServerLevel level, Villages.Village v, State st) {
        int[] best = availability(level, v, st.wall.tier);
        st.counts.clear();
        for (String name : st.names) count(level, v, st, name, best);
    }

    /** What one section of the wall comes to: its blocks wanted, laid, left out, its doors, what the rest wants. */
    record Count(int total, int laid, int blocked, Map<String, Integer> wanted, List<BlockPos> doors, int reface) {}

    /** Count one section, and the wall's totals again from the sections'. */
    static void count(ServerLevel level, Villages.Village v, State st, String name, int[] best) {
        List<int[]> cols = st.sections.get(name);
        if (cols == null) return;
        int total = 0, laid = 0, blocked = 0, reface = 0;
        Map<String, Integer> wanted = new LinkedHashMap<>();
        List<BlockPos> doors = new ArrayList<>();
        for (int[] col : cols) {
            for (Want w : wants(level, st.wall, col[0], col[1])) {
                if (w.role() == Role.AIR) continue;
                if (w.role() == Role.DOOR && w.extra() % 2 == 0) doors.add(w.pos());
                total++;
                int d = doing(level, st.wall, w, best);
                if (d == 0) laid++;
                else if (d == BLOCKED) blocked++;
                else if (d == UPGRADE && tierOf(level.getBlockState(w.pos())) >= 0) reface++;      // [wall456] up, in an older age's stone
                else wanted.merge(itemName(st.wall.tier, w.role()), 1, Integer::sum);
            }
        }
        st.counts.put(name, new Count(total, laid, blocked, wanted, doors, reface));
        if (!wanted.isEmpty() && st.rested.getOrDefault(name, 0L) == Long.MAX_VALUE) st.rested.remove(name);    // [wall456] knocked about since it was done
        st.total = 0;
        st.refaced = 0;
        st.laid = 0;
        st.blocked = 0;
        st.wanted.clear();
        st.doors.clear();
        for (Count c : st.counts.values()) {
            st.total += c.total();
            st.laid += c.laid();
            st.blocked += c.blocked();
            st.refaced += c.reface();
            c.wanted().forEach((k, n) -> st.wanted.merge(k, n, Integer::sum));
            st.doors.addAll(c.doors());
        }
    }

    static String itemName(int tier, Role role) {
        return switch (role) {
            case LADDER -> "ladders";
            case LANTERN -> "lanterns";
            case TORCH -> "torches";
            case DOOR -> "doors (planks)";
            case STAIR, ARCH -> tier == WOOD ? "planks" : name(PALETTES.get(tier).body());
            case CAP -> tier == WOOD ? "planks" : name(PALETTES.get(tier).cap());
            case ACCENT -> tier == WOOD ? "logs" : name(PALETTES.get(tier).accent());
            case CORE -> tier == WOOD ? "logs" : "cobblestone";
            default -> tier == WOOD ? "logs" : name(PALETTES.get(tier).body());
        };
    }

    private static String name(Block b) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath().replace('_', ' ');
    }

    static final int BLOCKED = 9, PLACE = 1, UPGRADE = 2, CLEAR = 3, WAIT = 4;

    /** [wall456] {@link #availability}, asked once in five seconds. */
    private static int[] spare(ServerLevel level, Villages.Village v, State st) {
        long now = level.getGameTime();
        if (st.best == null || now - st.bestAt >= EVERY || now < st.bestAt) {
            st.best = availability(level, v, st.wall.tier);
            st.bestAt = now;
        }
        return st.best;
    }

    /** [wall456] Could the stores' rough stone be cut into this age's walling, over what is kept for the builders? */
    private static boolean cuttable(ServerLevel level, Villages.Village v, int t) {
        return t > WOOD && Masonry.plainToSpare(level, v) >= 2 * LOAD && Masonry.can(level, v, PALETTES.get(t).body().asItem(), LOAD);
    }

    /**
     * [wall456] Is this stone of the wall's one the stores are choked with (TownBudget.stoneInAHeap), as it comes or cut? A city with a hundred
     * thousand of cobbled deepslate lying in its chests, and owing money, was not let have one for its wall.
     */
    static boolean outOfAHeap(ServerLevel level, UUID village, ItemStack st) {
        net.minecraft.world.item.Item it = st.getItem(), rough = null;
        if (it == Items.COBBLED_DEEPSLATE || it == Items.COBBLESTONE || it == Items.STONE) rough = it;
        else if (it == Items.STONE_BRICKS || it == Items.SMOOTH_STONE) rough = Items.STONE;
        else if (it == Items.DEEPSLATE_TILES || it == Items.DEEPSLATE_BRICKS || it == Items.POLISHED_DEEPSLATE || it == Items.CHISELED_DEEPSLATE
            || it == Items.COBBLED_DEEPSLATE_SLAB) rough = Items.COBBLED_DEEPSLATE;
        return rough != null && TownBudget.stoneInAHeap(level, village, rough.getDefaultInstance());
    }

    /** Tests: the day's money for the wall spent, for the stone of this age and better ones. */
    public static void tooDearForTests(int tier) { tooDear = tier; }
    private static volatile int tooDear = Integer.MAX_VALUE;

    /**
     * [wall456] A stone for the wall, paid for: off the pile cut for it, out of the stores as it is, or a load of it cut there and then from
     * the stores' rough stone. Empty if there is none to be had.
     */
    private static ItemStack stone(ServerLevel level, Villages.Village v, int t, Role role) {
        if (t <= WOOD) return Crafts.takeOne(level, v, paid(t, role));
        if (t >= tooDear) return ItemStack.EMPTY;
        net.minecraft.world.item.Item cut = (role == Role.CAP ? PALETTES.get(t).cap() : PALETTES.get(t).body()).asItem();
        State st = STATES.get(v.id());
        if (st != null && st.load.getOrDefault(cut, 0) > 0) {
            st.load.merge(cut, -1, Integer::sum);
            return cut.getDefaultInstance();
        }
        ItemStack one = Crafts.takeOne(level, v, paid(t, role));
        if (!one.isEmpty() || st == null) return one;
        if (Masonry.plainToSpare(level, v) < LOAD) return ItemStack.EMPTY;
        if (Masonry.take(level, v, cut, LOAD)) {
            st.load.merge(cut, LOAD - 1, Integer::sum);
            return cut.getDefaultInstance();
        }
        return role == Role.CAP ? stone(level, v, t, Role.BODY) : ItemStack.EMPTY;
    }

    /** Which age's stone the stores can spare for each role now (-1: none): [masonry, cap, steps, and cobblestone for the middle]. */
    static int[] availability(ServerLevel level, Villages.Village v, int tier) {
        int[] out = { -1, -1, -1, -1 };
        int least = Math.min(1, tier);
        if (tier > WOOD && Crafts.stock(level, v, s -> s.is(Items.COBBLESTONE)) > KEEP_COBBLE) out[3] = 1;
        for (int t = tier; t >= least && out[0] < 0; t--) if (Crafts.stock(level, v, paid(t, Role.BODY)) > KEEP || cuttable(level, v, t)) out[0] = t;
        for (int t = tier; t >= least && out[1] < 0; t--) if (Crafts.stock(level, v, paid(t, Role.CAP)) > KEEP || out[0] == t) out[1] = t;
        for (int t = tier; t >= least && out[2] < 0; t--) if (Crafts.stock(level, v, paid(t, Role.STAIR)) > KEEP || out[0] == t) out[2] = t;
        return out;
    }

    private static int[] free(int tier) {
        return new int[]{ tier, tier, tier, -1 };
    }

    /** What a block wants doing: 0 nothing, PLACE, UPGRADE (refaced in the age's stone), CLEAR, WAIT (for stone),
     *  BLOCKED (somebody's work in the way). */
    static int doing(ServerLevel level, Wall w, Want want, int[] best) {
        BlockState st = level.getBlockState(want.pos());
        if (st.is(Blocks.CHEST) && handsChest(level, w.village.id(), want.pos())) {      // [line459] its owner is asked to bring it along, and the wall waits for it
            VillageFolkEntity.chestAside(w.village.id(), want.pos());
            return WAIT;
        }
        // A player's block, or a chest or the like not the town's: never touched. Met where the wall still wants to
        // lay, on its line, the line is fitted again round it.
        if (!st.isAir() && (PlayerBlocks.placed(level, want.pos()) || level.getBlockEntity(want.pos()) != null && !fitting(st)
                && !Villages.storeChests(level, w.village.id()).contains(want.pos()))) {
            int dx = want.pos().getX() - w.heart.getX(), dz = want.pos().getZ() - w.heart.getZ();
            if (want.role() != Role.AIR && (WallPlan.cell(w.sides, w.towers, dx, dz) != null || w.jogCells.containsKey(TownPlan.cellKey(dx, dz)))) w.replan = true;
            return BLOCKED;
        }
        if (theirs(level, w, want.pos())) return BLOCKED;                       // somebody's building: it stands as the wall here
        boolean wet = wet(st) || (st.is(BlockTags.FENCES) || st.is(BlockTags.FENCE_GATES)) && pen(level, w, want.pos());   // a town pen's fence: the wall is that side of it
        if ((want.extra() & ROUND) != 0 && !st.isAir() && !wet && !wild(level, want.pos(), st)) {
            return want.role() != Role.AIR && tierOf(st) >= w.tier ? 0 : BLOCKED;   // theirs kept; the wall's own, laid
        }
        switch (want.role()) {
            case AIR -> {
                if (st.isAir() || wet) return 0;                                 // the water under an arch is left to flow
                if (clearable(level, want.pos(), st) || natural(st)) return st.getFluidState().isEmpty() || st.canBeReplaced() ? CLEAR : BLOCKED;
                return BLOCKED;
            }
            case LADDER -> {
                if (st.is(Blocks.LADDER) && st.getValue(LadderBlock.FACING) == want.facing()) return 0;
                return wet || clearable(level, want.pos(), st) ? PLACE : BLOCKED;
            }
            case GRATE -> {
                if (st.is(Blocks.IRON_BARS) || st.is(BlockTags.FENCES)) return 0;
                return wet || clearable(level, want.pos(), st) ? PLACE : BLOCKED;
            }
            case SIGN -> {
                if (st.getBlock() instanceof net.minecraft.world.level.block.SignBlock) return 0;
                return st.isAir() || st.canBeReplaced() && st.getFluidState().isEmpty() ? PLACE : BLOCKED;
            }
            case LANTERN, TORCH -> {
                if (st.is(Blocks.LANTERN) || st.is(Blocks.TORCH) || st.is(Blocks.WALL_TORCH)) return 0;
                return st.isAir() || st.canBeReplaced() && st.getFluidState().isEmpty() ? PLACE : 0;   // a fitting: never in anybody's way
            }
            case DOOR -> {
                if (st.getBlock() instanceof DoorBlock) return 0;
                return wet || clearable(level, want.pos(), st) || natural(st) ? PLACE : BLOCKED;   // a gate cut into a bank
            }
            case STAIR, ARCH -> {
                int have = stepsTier(st);
                int can = best[2];
                if (have >= 0 && st.getValue(StairBlock.FACING) == want.facing()) {
                    return have >= w.tier || can <= have ? 0 : UPGRADE;
                }
                if (!wet && !clearable(level, want.pos(), st)) return natural(st) ? (can >= 0 ? UPGRADE : WAIT) : BLOCKED;
                return can >= 0 ? PLACE : WAIT;
            }
            case CORE -> {                                              // [wall456] any of the wall's stone, and left as it is
                if (tierOf(st) == WOOD && Math.max(best[0], best[3]) > WOOD && clearable(level, want.pos(), st)) return UPGRADE;   // (but for the palisade's logs)
                if (tierOf(st) >= 0 || natural(st)) return 0;
                if (!wet && !clearable(level, want.pos(), st)) return BLOCKED;
                return Math.max(best[0], best[3]) >= 0 ? PLACE : WAIT;
            }
            default -> {
                int have = tierOf(st);
                int can = want.role() == Role.CAP ? best[1] : best[0];
                if (have >= 0 && !st.is(BlockTags.LEAVES)) {
                    boolean log = st.is(BlockTags.LOGS);
                    if (log && w.tier > 0 && can < 0) return 0;          // a log in a stone wall, kept till stone comes
                    return have >= w.tier || can <= have ? 0 : UPGRADE;
                }
                if (natural(st)) return 0;                              // the world's own ground does for a footing
                if (!wet && !clearable(level, want.pos(), st)) return BLOCKED;
                return can >= 0 ? PLACE : WAIT;
            }
        }
    }

    /**
     * Is this cell somebody's building (its walls, its rooms, its doorway, its porch, the town's board or store)? The
     * wall is laid round it, never into it: its own walls stand as that part of the ring. A pen is the exception: its
     * fence on the line goes back to the stores and the wall is that side of the pen.
     */
    static boolean theirs(ServerLevel level, Wall w, BlockPos p) {
        TownBlocks.Zone z = TownBlocks.zone(level, w.village, p);
        if (z == TownBlocks.Zone.OPEN || z == TownBlocks.Zone.ROAD || z == TownBlocks.Zone.SQUARE)
            return TownBlocks.anothers(level, w.village, p);              // [walls463] the next town's house is somebody's too
        return !pen(level, w, p);
    }

    private static boolean pen(ServerLevel level, Wall w, BlockPos p) {
        Ledger.Building b = TownBlocks.buildingAt(level, w.village, p);
        return b != null && "pen".equals(b.structure());
    }

    /** May the wall set this cell (the town's placement gate, Why.WALL; a pen's line is the wall's)? */
    static boolean may(ServerLevel level, Wall w, BlockPos p) {
        if (PlayerBlocks.placed(level, p)) return false;                                   // a player's: never
        return pen(level, w, p) || TownBlocks.mayPlace(level, w.village, p, TownBlocks.Why.WALL);
    }

    /** [held458] As {@link #may}, asked while choosing where to go: no refusal booked. */
    private static boolean allows(ServerLevel level, Wall w, BlockPos p) {
        if (PlayerBlocks.placed(level, p)) return false;
        return pen(level, w, p) || TownBlocks.allows(level, w.village, p, TownBlocks.Why.WALL);
    }

    /** Work one section: a batch of its blocks. Returns blocks set, 0 if it has nothing left that can be done, -1
     *  while a hand is on its way. */
    static int section(ServerLevel level, Villages.Village v, State st, String name, int mode, int batch) {
        return section(level, v, st, name, mode, batch, TownJobs.WALL);
    }

    /** [wall456] As {@link #section}, by this crew; and a hand stood at it with nothing it could lay is {@link #NOTHING}. */
    static final int NOTHING = -2;
    /** [wall457] With no stone to be had for it, this long before a hand is called to the wall again. */
    private static final long STAND_DOWN = 1200L;

    private static int section(ServerLevel level, Villages.Village v, State st, String name, int mode, int batch, String works) {
        List<int[]> cols = st.sections.get(name);
        if (cols == null) return 0;
        Wall w = st.wall;
        int[] best = mode == FREE ? free(w.tier) : mode == HAND ? spare(level, v, st) : availability(level, v, w.tier);
        List<Want> todo = new ArrayList<>();
        List<Integer> how = new ArrayList<>();
        boolean trim = !st.trimmed.contains(name);
        List<BlockPos> over = new ArrayList<>();
        for (int[] col : cols) {
            List<Want> wants = wants(level, w, col[0], col[1]);
            for (Want want : wants) {
                int d = doing(level, w, want, best);
                if (d == PLACE || d == UPGRADE || d == CLEAR) { todo.add(want); how.add(d); }
            }
            if (trim) trims(level, w, col[0], col[1], wants, over);
        }
        if (trim && over.isEmpty()) st.trimmed.add(name);
        if (!over.isEmpty()) return trimDown(level, v, over, mode, batch, works);  // what an older fit raised over the caps, first
        if (mode == HAND) putUpFirst(level, st, todo, how);                // [wall456]
        if (todo.isEmpty()) return 0;
        // From the bottom up, so nothing hangs in the air; near the first.
        Integer[] idx = new Integer[todo.size()];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        java.util.Arrays.sort(idx, Comparator.comparingInt((Integer i) -> todo.get(i).pos().getY())
            .thenComparingInt(i -> todo.get(i).role() == Role.AIR ? 0 : 1));
        // [held458] Past a block nobody can lay just now (a lamp with nothing to stand on yet, somebody's ground): the lowest was always gone to
        // first, whatever came of it, and a stretch with one such had a hand walk two hundred blocks to it four times over and not a stone laid.
        // [place476] And one place at a time, the lowest there first: the lowest of the whole stretch was next whatever it was, so that a hand laid ten and
        // ran to the other end of it for the next ten, and nine of its turns in ten went by with it on its way.
        BlockPos from = mode == HAND ? whereAt(level, v, works) : null;
        int at = WallPlan.nextPlace(idx.length, i -> todo.get(idx[i]).pos().getX(), i -> todo.get(idx[i]).pos().getZ(),
            from == null ? null : new int[]{ from.getX(), from.getZ() }, i -> {
                BlockPos p = todo.get(idx[i]).pos();
                return mode != HAND || st.passed.getOrDefault(p, Long.MIN_VALUE) <= level.getGameTime()
                    && !TownJobs.outOfTheWay(v.id(), works, overTheWater(level, p), level.getGameTime()) && allows(level, w, p);   // (nor where hand after hand never got to)
            });
        if (at < 0) return 0;
        BlockPos first = todo.get(idx[at]).pos();
        if (mode == HAND && !TownJobs.atWork(level, v, works, overTheWater(level, first), "building " + name + " of the town wall")) return -1;
        int set = 0;
        List<BlockPos> no = new ArrayList<>();
        for (Integer i : idx) {
            if (set >= batch) break;
            Want want = todo.get(i);
            if (mode == HAND && want.pos().distManhattan(first) > 12) continue;
            if (mode == NOW && set > 0 && set % RECOUNT == 0) best = availability(level, v, w.tier);   // the stores' keep-back held
            if (lay(level, v, w, want, how.get(i), best, mode == FREE)) {
                set++;
                if (Ledger.note(v.id(), BEGUN) == null) Ledger.note(v.id(), BEGUN, Long.toString(level.getDayTime() / 24000L));
            } else if (mode == HAND) no.add(want.pos());
        }
        if (set > 0 || mode != HAND) return set;
        if (!st.refused) for (BlockPos p : no) st.passed.put(p, level.getGameTime() + LEFT);      // [held458] (no stone to be had is another matter)
        return NOTHING;
    }

    /** [place476] Where this crew's hand is at work, or on its way to; else where it stands; null with nobody at it. */
    @Nullable
    private static BlockPos whereAt(ServerLevel level, Villages.Village v, String works) {
        BlockPos at = TownJobs.calledTo(level, v.id(), works);
        if (at != null) return at;
        VillageFolkEntity f = TownJobs.handAt(level, v.id(), works);
        return f == null ? null : f.blockPosition();
    }

    /** [wall456] Where a hand is called to for a footing under water: the top of the water over it. */
    private static BlockPos overTheWater(ServerLevel level, BlockPos p) {
        BlockPos.MutableBlockPos at = p.mutable();
        // [foot478] And for the foot of a tower that stands in the lake already, whose own block is its stone: the top of the water round it. (Hands were
        // called to the lake's bed for it, twenty-five under the gatehouse's roof, and went up and down its stair all day.)
        if (level.getFluidState(at).isEmpty()) {
            BlockPos wet = TownJobs.waterRound(level, p);
            if (wet == null) return p;
            at.set(wet);
        }
        for (int i = 0; i < 24 && !level.getFluidState(at).isEmpty(); i++) at.move(Direction.UP);
        return new BlockPos(p.getX(), at.getY(), p.getZ());
    }

    /** Tests: where a hand is called to for this spot of the wall. */
    public static BlockPos overTheWaterForTests(ServerLevel level, BlockPos p) { return overTheWater(level, p); }

    /**
     * [wall456] What is not there yet goes up before what is there is refaced in the age's own stone, here and all round: a town whose stores had
     * forty-nine of a better stone took down the course it had laid that morning to lay it again.
     */
    private static void putUpFirst(ServerLevel level, State st, List<Want> todo, List<Integer> how) {
        boolean closed = st.total > 0 && (st.laid + st.refaced + st.blocked) * 50L >= st.total * 49L && st.counts.size() >= st.names.size();
        boolean some = false;
        for (Integer h : how) if (h == PLACE) { some = true; break; }
        if (closed && !some) return;
        for (int i = todo.size() - 1; i >= 0; i--) {
            if (how.get(i) == UPGRADE && tierOf(level.getBlockState(todo.get(i).pos())) >= 0) { todo.remove(i); how.remove(i); }
        }
    }

    /** [wall456] How many crews the wall has: one to so many grown folk, one alone while it is short of stone or nearly done. */
    private static int crews(UUID id, State st) {
        if (st.wall == null || st.best == null || Math.max(st.best[0], st.best[3]) < 0) return 1;
        int left = st.total - st.laid - st.refaced - st.blocked;
        if (st.counts.size() >= st.names.size() && left < 400) return 1;
        return Math.max(1, Math.min(CREWS_MOST, Villages.headcount(id) / FOLK_A_CREW));
    }

    /** [wall456] Is this section all there, in whatever stone? */
    private static boolean up(State st, String name) {
        Count c = st.counts.get(name);
        return c != null && c.wanted().isEmpty();
    }

    /** [wall456] Is every section up, as far as can be told? */
    private static boolean done(State st) {
        for (String n : st.names) if (!up(st, n)) return false;
        return !st.names.isEmpty();
    }

    /**
     * [ground460] Where a crew goes next: the nearest stretch to its hand (or to where it was last) that is known to want something; then one not
     * counted yet; then one only to be refaced. They were taken in the order of the list, out from the gates on all four sides at once: a
     * crew done on the north wall had the next stretch of the south one, three hundred blocks off, and its turn was the walk.
     */
    @Nullable
    private static String nextFor(ServerLevel level, Villages.Village v, State st, int k, String works, long now) {
        VillageFolkEntity hand = TownJobs.handAt(level, v.id(), works);
        BlockPos from = hand != null ? hand.blockPosition() : st.wasAt.get(k);
        String best = null;
        double least = Double.MAX_VALUE;
        int i = 0;
        for (String n : st.names) {
            i++;
            if (st.crews.containsValue(n) || st.rested.getOrDefault(n, Long.MIN_VALUE) > now) continue;
            Count c = st.counts.get(n);
            if (c != null && c.wanted().isEmpty() && c.reface() == 0) continue;              // all of it up
            double d = from == null ? i : Math.sqrt(middle(v, st, n).distToLowCornerSqr(from.getX(), v.centre().getY(), from.getZ()));
            if (c == null) d += 200.0;
            else if (c.wanted().isEmpty()) d += 10000.0;
            if (d < least) { least = d; best = n; }
        }
        if (best != null) st.wasAt.put(k, middle(v, st, best));
        return best;
    }

    /** Tests: where a crew last at work here goes next; and ground asked for as the wall asks for its own, there yet or not. */
    public static BlockPos nextForTests(ServerLevel level, Villages.Village v, BlockPos from) {
        State st = STATES.get(v.id());
        st.wasAt.put(99, from);
        String n = nextFor(level, v, st, 99, "the town wall/100", level.getGameTime());
        return n == null ? null : middle(v, st, n);
    }

    public static boolean arrivedForTests(ServerLevel level, BlockPos at) {
        return arrived(level, Set.of(net.minecraft.world.level.ChunkPos.asLong(at.getX() >> 4, at.getZ() >> 4)), true);
    }

    private static BlockPos middle(Villages.Village v, State st, String name) {
        List<int[]> cols = st.sections.get(name);
        int[] col = cols == null || cols.isEmpty() ? new int[]{ 0, 0 } : cols.get(cols.size() / 2);
        return v.centre().offset(col[0], 0, col[1]);
    }

    /**
     * [ground460] The wall's ground, asked for the world's own way and let go by itself half a minute after nobody asks any more. The line runs
     * out past the houses, and was only looked at where somebody happened to be: a town whose world had been closed and opened again, or
     * that was fitting its wall round a build, waited for a whole side of the ring to be loaded at once, and nobody laid a stone meanwhile.
     */
    private static final net.minecraft.server.level.TicketType<net.minecraft.world.level.ChunkPos> RING = net.minecraft.server.level.TicketType.create(
        com.jrpetty.mcassistant.McAssistantMod.MODID + ":wall", Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong), 600);
    private static final int ASKED_AT_ONCE = 8;

    private static boolean arrived(ServerLevel level, Set<Long> chunks, boolean ask) {
        boolean all = true;
        int asked = 0;
        for (long key : chunks) {
            net.minecraft.world.level.ChunkPos p = new net.minecraft.world.level.ChunkPos(key);
            boolean here = Arrived.here(level, p.x, p.z);
            if (!here) {
                all = false;
                if (!ask) return false;
            }
            if (ask && (here || asked++ < ASKED_AT_ONCE)) level.getChunkSource().addRegionTicket(RING, p, 0, p);
        }
        return all;
    }

    /** Is all of a section's ground there? Asked for (and kept there a while), if so told. */
    private static boolean arrived(ServerLevel level, Villages.Village v, State st, String name, boolean ask) {
        List<int[]> cols = st.sections.get(name);
        if (cols == null) return true;
        Set<Long> chunks = new java.util.LinkedHashSet<>();
        for (int[] col : cols) chunks.add(net.minecraft.world.level.ChunkPos.asLong(v.centre().getX() + col[0] >> 4, v.centre().getZ() + col[1] >> 4));
        return arrived(level, chunks, ask);
    }

    /** Are all four sides fitted to their ground? The first that is not has its ground asked for, and is fitted once it is all there. */
    private static boolean sidesFitted(ServerLevel level, Villages.Village v, WallPlan.Sides s) {
        for (int side = 0; side < 4; side++) {
            if (Ledger.note(v.id(), fitKey(s, side)) != null) continue;
            Set<Long> chunks = new java.util.LinkedHashSet<>();
            for (int a = WallPlan.lo(s, side) - WallPlan.TOWER - 2; a <= WallPlan.hi(s, side) + WallPlan.TOWER + 9; a += 8) {
                for (int o = s.of(side) - 8; o <= s.of(side) + 16; o += 8) {
                    int[] q = WallPlan.offset(side, o, a);
                    chunks.add(net.minecraft.world.level.ChunkPos.asLong(v.centre().getX() + q[0] >> 4, v.centre().getZ() + q[1] >> 4));
                }
            }
            if (!arrived(level, chunks, true) || fit(level, v, s, side) == null) return false;
        }
        return true;
    }

    /** [wall456] One crew's turn: a batch at the section it is at, or the next one that wants something done. Returns blocks set. */
    private static int crew(ServerLevel level, Villages.Village v, State st, int batch) {
        int k = st.turn;
        String works = k == 0 ? TownJobs.WALL : TownJobs.WALL + "/" + (k + 1);
        long now = level.getGameTime();
        if (now < st.standDown && st.standDown - now <= STAND_DOWN) { st.turns[2]++; return 0; }       // [wall457]
        for (int tries = 0; tries < 4; tries++) {
            String name = st.crews.get(k);
            if (name == null) {
                name = nextFor(level, v, st, k, works, now);
                if (name == null) { st.turns[4]++; return 0; }
                st.crews.put(k, name);
            }
            if (!arrived(level, v, st, name, true)) { st.turns[1]++; return 0; }          // [ground460] (asked for: there by its next turn)
            st.refused = false;
            int r = section(level, v, st, name, HAND, batch, works);
            if (r == NOTHING && st.refused) {                                  // [wall457] no stone to be had: none at the next stretch either
                st.standDown = now + STAND_DOWN;
                st.turns[2]++;
                long day = level.getDayTime() / 24000L;
                if (st.refusedOn != day) {
                    st.refusedOn = day;
                    com.mojang.logging.LogUtils.getLogger().info("[MCA-WALL] {}: day {}: the stores let it have no more stone ({} plain to spare): the crews stand down a while",
                        Villages.name(v.id()), day, Masonry.plainToSpare(level, v));
                }
                return 0;
            }
            if (r > 0) {
                st.misses.remove(name);
                st.worked.add(name);
                st.turns[0]++;
                return r;
            }
            if (r == -1) { st.turns[1]++; return 0; }                                          // a hand on its way
            if (r == NOTHING) st.turns[3]++;
            if (r == NOTHING && st.misses.merge(name, 1, Integer::sum) < 4) return 0;   // (it may be stood in its own way)
            st.misses.remove(name);
            st.crews.remove(k);
            count(level, v, st, name, spare(level, v, st));
            Count c = st.counts.get(name);
            boolean whole = up(st, name);
            st.rested.put(name, whole && c.reface() == 0 ? Long.MAX_VALUE : now + LEFT);
            if (whole && st.worked.remove(name) && st.finished.add(name)) {
                Villages.tell(v.id(), level.getDayTime() / 24000L, capital(name) + " of the town wall was finished");
            }
        }
        return 0;
    }

    /** [wall456] The day's work on the wall in the log; and the town told, once, when the ring is closed. */
    private static void daysWork(ServerLevel level, Villages.Village v, State st, int set) {
        long day = level.getDayTime() / 24000L;
        if (st.day != day) {
            if (st.day >= 0 && st.wall != null) {
                com.mojang.logging.LogUtils.getLogger().info("[MCA-WALL] {}: day {}: {} blocks laid by {} crews; {} of {} up ({} of them to be refaced, {} blocked); stone {}; turns {} laying, {} with the hand on its way, {} let no stone, {} with nothing to lay, {} with no stretch; still wants {}",
                    Villages.name(v.id()), st.day, st.dayLaid, crews(v.id(), st), st.laid + st.refaced, st.total, st.refaced, st.blocked, java.util.Arrays.toString(st.best),
                    st.turns[0], st.turns[1], st.turns[2], st.turns[3], st.turns[4], st.wanted);
            }
            st.day = day;
            st.dayLaid = 0;
            java.util.Arrays.fill(st.turns, 0);
        }
        st.dayLaid += set;
        if (set > 0 || st.total <= 0 || st.counts.size() < st.names.size() || !st.wanted.isEmpty() || Ledger.note(v.id(), CLOSED) != null) return;
        Ledger.note(v.id(), CLOSED, Long.toString(day));
        Villages.tell(v.id(), day, "the town wall is closed: " + st.total + " blocks of it, all the way round");
        com.mojang.logging.LogUtils.getLogger().info("[MCA-WALL] {}: the ring closed on day {}", Villages.name(v.id()), day);
    }

    /**
     * The stone of an older, uncapped fit (Fit.was) standing in this column over the wall as it is wanted now: the
     * wall's own stone and fittings (never a player's, never where the placement gate says no), over its wanted top up
     * to where the old walkway's towers could have reached; and, over a dip it now spans or where the land is now the
     * barrier, everything of it down to the natural ground. None where no older fit stood here.
     */
    static void trims(ServerLevel level, Wall w, int dx, int dz, List<Want> wants, List<BlockPos> out) {
        WallPlan.Cell c = WallPlan.cell(w.sides, w.towers, dx, dz);
        if (c == null) return;
        Fit f = w.fits[c.side()];
        int was = f.was(c.across());
        if (was == Integer.MIN_VALUE) return;
        int x = w.heart.getX() + dx, z = w.heart.getZ() + dz;
        Set<Integer> kept = new HashSet<>();
        int top = Integer.MIN_VALUE;
        for (Want want : wants) {
            kept.add(want.pos().getY());
            top = Math.max(top, want.pos().getY());
        }
        int kind = f.kind(c.across()), floor = f.natural(c.across());
        boolean whole = kind == SPAN || open(kind) || top == Integer.MIN_VALUE;
        int from = whole ? (floor != Integer.MIN_VALUE ? floor : was - DEEP) : top + 1;
        int to = Math.min(level.getMaxBuildHeight() - 1, was + TALLEST + TOWER_RISE + 2);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = to; y >= from; y--) {
            if (kept.contains(y)) continue;
            BlockState st = level.getBlockState(p.set(x, y, z));
            if (st.isAir() || !mine(st) || wild(level, p, st) || PlayerBlocks.placed(level, p)) continue;
            if (!may(level, w, p) || theirs(level, w, p)) continue;
            out.add(p.immutable());
        }
    }

    /** Take down stone over the caps, highest first (into the stores; a hand at it in the game). Returns blocks
     *  taken, or -1 while a hand is on its way. */
    private static int trimDown(ServerLevel level, Villages.Village v, List<BlockPos> over, int mode, int batch, String works) {
        over.sort(Comparator.comparingInt((BlockPos p) -> -p.getY()));
        BlockPos from = mode == HAND ? whereAt(level, v, works) : null;                            // [place476]
        BlockPos first = over.get(Math.max(0, WallPlan.nextPlace(over.size(), i -> over.get(i).getX(), i -> over.get(i).getZ(),
            from == null ? null : new int[]{ from.getX(), from.getZ() }, i -> true)));
        if (mode == HAND && !TownJobs.atWork(level, v, works, first, "taking the town wall down to its height")) return -1;
        int n = 0;
        for (BlockPos p : over) {
            if (n >= batch) break;
            if (mode == HAND && p.distManhattan(first) > 12) continue;
            give(level, v, p, level.getBlockState(p), mode == FREE);
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            n++;
        }
        return n;
    }

    /** Lay (or reface, or clear) one block, paid out of the stores. */
    static boolean lay(ServerLevel level, Villages.Village v, Wall w, Want want, int how, int[] best, boolean free) {
        BlockPos p = want.pos();
        BlockState old = level.getBlockState(p);
        if (!may(level, w, p)) return false;
        // [tp49] Never set into a folk standing in the cell (the hand at the north gatehouse stood in the course it was laying,
        // and was walled in, hurt by it and stepped out of it, at the start of every soak): it steps aside and the block
        // goes down at the next round.
        if (how != CLEAR && ClearOfWalls.standingIn(level, p, want.role() == Role.DOOR ? 2 : 1)) return false;
        if (how == CLEAR) {
            if (!old.isAir() && !old.canBeReplaced()) give(level, v, p, old, free);
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            return true;
        }
        BlockState put;
        switch (want.role()) {
            case LADDER -> {
                if (!free && !TownWork.take(level, v, s -> s.is(Items.LADDER), 1) && !TownWork.take(level, v, s -> s.is(ItemTags.PLANKS), 1)) return false;
                put = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, want.facing());
                if (!put.canSurvive(level, p)) return false;
            }
            case LANTERN -> {
                boolean hung = want.extra() == 1;                       // hung from a bracket over a gate
                BlockState lamp = Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, hung);
                if (!lamp.canSurvive(level, p)) return false;           // its bracket first
                boolean lantern = free || TownWork.take(level, v, s -> s.is(Items.LANTERN), 1);
                if (!lantern && (hung || !TownWork.take(level, v, s -> s.is(Items.TORCH), 1))) return false;
                put = lantern ? lamp : Blocks.TORCH.defaultBlockState();
            }
            case GRATE -> {
                boolean bars = w.tier > WOOD && (free || TownWork.take(level, v, s -> s.is(Items.IRON_BARS), 1));
                if (!bars && !free && !TownWork.take(level, v, s -> s.is(ItemTags.WOODEN_FENCES), 1)
                        && !TownWork.take(level, v, s -> s.is(ItemTags.PLANKS), 1)) return false;
                put = bars ? Blocks.IRON_BARS.defaultBlockState() : Blocks.OAK_FENCE.defaultBlockState();
                if (old.getFluidState().is(net.minecraft.world.level.material.Fluids.WATER) && old.getFluidState().isSource()) {
                    put = put.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true);
                }
            }
            case SIGN -> {
                put = TownWood.local(level, v, Blocks.OAK_WALL_SIGN.defaultBlockState()).setValue(net.minecraft.world.level.block.WallSignBlock.FACING, want.facing());
                if (!put.canSurvive(level, p)) return false;            // the wall over the doors first
                if (!free && !Crafts.sign(level, v)) return false;
                level.setBlock(p, put, 3);
                if (level.getBlockEntity(p) instanceof net.minecraft.world.level.block.entity.SignBlockEntity sign) {
                    TownLife.write(sign, new String[]{ "", Villages.name(v.id()), "", "" });
                }
                return true;
            }
            case TORCH -> {
                if (!free && !TownWork.take(level, v, s -> s.is(Items.TORCH), 1)) return false;
                put = Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, want.facing());
                if (!put.canSurvive(level, p)) return false;
            }
            case DOOR -> {
                if (want.extra() % 2 == 1) return false;                 // the upper half comes with the lower
                if (!free && !TownWork.take(level, v, s -> s.is(ItemTags.PLANKS), 2)
                        && !TownWork.take(level, v, s -> s.is(ItemTags.LOGS), 1)) return false;
                boolean right = want.extra() >= 2;
                BlockState door = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, want.facing())
                    .setValue(DoorBlock.HINGE, right ? DoorHingeSide.RIGHT : DoorHingeSide.LEFT)
                    .setValue(DoorBlock.OPEN, !(STATES.containsKey(v.id()) && Boolean.TRUE.equals(STATES.get(v.id()).shut)));
                if (!may(level, w, p.above())) return false;
                give(level, v, p.above(), level.getBlockState(p.above()), free);
                give(level, v, p, old, free);
                level.setBlock(p, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 2 | 16);
                level.setBlock(p.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 3);
                return true;
            }
            default -> {
                int t = want.role() == Role.STAIR || want.role() == Role.ARCH ? best[2] : want.role() == Role.CAP ? best[1]
                    : want.role() == Role.CORE && best[3] >= 0 ? best[3] : best[0];
                if (t < 0) return false;
                ItemStack paid;
                if (free) {
                    Palette pal = PALETTES.get(t);
                    Block accent = pal.worn() != null && Math.floorMod(p.getX() + p.getY() + p.getZ(), 2) == 0 ? pal.worn() : pal.accent();
                    paid = new ItemStack((want.role() == Role.CAP ? pal.cap() : want.role() == Role.ACCENT ? accent : pal.body()).asItem());
                }
                else {
                    paid = stone(level, v, t, want.role());
                    // [wall457] No more of the age's own stone to be had today (the day's money for it spent): up with the rough stone the stores are
                    // choked with, and faced once the ring is closed. A town with five thousand cobblestone had eight crews walk its line all day
                    // for eighteen blocks. (What stands there already is not taken down for a worse.)
                    for (int lower = t - 1; paid.isEmpty() && lower > WOOD && tierOf(old) < 0; lower--) {
                        if (!outOfAHeap(level, v.id(), PALETTES.get(lower).body().asItem().getDefaultInstance())) continue;
                        paid = stone(level, v, lower, want.role());
                        if (!paid.isEmpty()) t = lower;
                    }
                    if (paid.isEmpty()) {
                        State refused = STATES.get(v.id());
                        if (refused != null) refused.refused = true;
                        return false;
                    }
                }
                put = made(t, want.role(), paid, want.facing(), want.role() == Role.ARCH);
            }
        }
        if (!old.isAir() && !old.canBeReplaced()) give(level, v, p, old, free);
        level.setBlock(p, put, 3);
        return true;
    }

    /** What came out of the wall's way back into the stores: its old stone, a felled tree's logs. Leaves and earth
     *  are not kept. */
    static void give(ServerLevel level, Villages.Village v, BlockPos p, BlockState old, boolean free) {
        if (free || old.isAir() || old.is(BlockTags.LEAVES) || old.canBeReplaced()) return;
        // A crop on the line: harvested, what it gives into the stores. A pen's fence: back to the stores.
        if (old.is(BlockTags.CROPS) || old.getBlock() instanceof net.minecraft.world.level.block.StemBlock) {
            for (ItemStack d : Block.getDrops(old, level, p, null)) TownWork.give(level, v, d);
            return;
        }
        if (old.is(BlockTags.FENCES) || old.is(BlockTags.FENCE_GATES)) {
            TownWork.give(level, v, new ItemStack(old.getBlock().asItem()));
            return;
        }
        if (old.getBlock() instanceof DoorBlock) {
            if (old.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) TownWork.give(level, v, new ItemStack(old.getBlock().asItem()));
            return;
        }
        if (tierOf(old) < 0 && !fitting(old) && !natural(old)) return;
        if (natural(old) && !old.is(BlockTags.BASE_STONE_OVERWORLD)) return;      // earth is left be
        ItemStack back = new ItemStack(old.getBlock().asItem());
        if (!back.isEmpty()) TownWork.give(level, v, back);
    }

    /** Shut (or open) every door of the wall's gates and posterns. Returns how many moved. */
    static int shutGates(ServerLevel level, State st, boolean shut) {
        int moved = 0;
        for (BlockPos d : st.doors) {
            if (!Arrived.at(level, d)) continue;
            BlockState s = level.getBlockState(d);
            if (!(s.getBlock() instanceof DoorBlock door) || s.getValue(DoorBlock.OPEN) == !shut) continue;
            door.setOpen(null, level, s, d, !shut);
            moved++;
        }
        return moved;
    }

    /** Drop (or raise) the portcullis of every gate: its bars into the passage's two cells under the raised grate.
     *  The grate is the portcullis itself: it comes down and goes back up, nothing taken from the stores. */
    static int portcullis(ServerLevel level, State st, boolean down) {
        int moved = 0;
        for (Opening o : st.openings) {
            if (o.portcullis().isEmpty()) continue;
            boolean hung = false;
            for (BlockPos p : o.portcullis()) if (Arrived.at(level, p) && level.getBlockState(p.above(2)).is(Blocks.IRON_BARS)) hung = true;
            if (!hung) continue;                                                // not hung yet
            for (BlockPos p : o.portcullis()) {
                BlockState bs = level.getBlockState(p);
                if (down && bs.isAir()) { level.setBlock(p, Blocks.IRON_BARS.defaultBlockState(), 3); moved++; }
                else if (!down && bs.is(Blocks.IRON_BARS)) { level.setBlock(p, Blocks.AIR.defaultBlockState(), 3); moved++; }
            }
        }
        return moved;
    }

    // ------------------------------------------------------------------ the gates' keepers

    /** Which guard keeps which gate, worked out once a second a town: {its gates' index by guard}. */
    private record Keepers(long at, Map<UUID, Integer> gate) {}
    private static final Map<UUID, Keepers> KEEPERS = new ConcurrentHashMap<>();
    /** When a keeper last spoke to each traveller (so it is one word a passing, not one a second). */
    private static final Map<UUID, Long> HAILED = new ConcurrentHashMap<>();

    /** The town's gates that are hung (their doors up), in the order the watch is given them. */
    static List<Opening> hungGates(ServerLevel level, State st) {
        List<Opening> out = new ArrayList<>();
        for (Opening o : st.openings) {
            if (!o.gate() || o.doors().isEmpty()) continue;
            BlockPos d = o.doors().get(o.doors().size() / 2);
            if (Arrived.at(level, d) && level.getBlockState(d).getBlock() instanceof DoorBlock) out.add(o);
        }
        return out;
    }

    /**
     * [defence] A guard's part between the bells (Raids.guardDuty): the first of the watch keep the town's gates, one
     * a gate (half the watch at most, the rest to their rounds), by day and by night. At its post just inside the gate
     * beside the passage, looking out: a word for a traveller or a trader's wagon coming through by day, a challenge
     * for a stranger after dark. False if this guard keeps no gate (or none is hung).
     */
    public static boolean warden(VillageFolkEntity g) {
        UUID id = g.ownerId();
        if (id == null || !live() || !(g.level() instanceof ServerLevel level)) return false;
        State st = STATES.get(id);
        if (st == null || st.openings.isEmpty()) return false;
        long now = level.getGameTime();
        Keepers ks = KEEPERS.get(id);
        if (ks == null || now - ks.at() >= 20L || now < ks.at()) {
            List<Opening> gates = hungGates(level, st);
            List<VillageFolkEntity> watch = Patrols.watch(id);
            Map<UUID, Integer> by = new HashMap<>();
            int n = Math.min(gates.size(), Math.max(1, watch.size() / 2));
            for (int i = 0; i < n && i < watch.size(); i++) by.put(watch.get(i).getUUID(), st.openings.indexOf(gates.get(i)));
            ks = new Keepers(now, by);
            KEEPERS.put(id, ks);
        }
        Integer gi = ks.gate().get(g.getUUID());
        if (gi == null || gi < 0 || gi >= st.openings.size()) return false;
        Opening o = st.openings.get(gi);
        Direction outD = outward(o.side());
        BlockPos spot = o.inside().relative(alongward(o.side()), WallPlan.GATE + 1);   // beside the passage's mouth, out of the way
        double dx = g.getX() - (spot.getX() + 0.5), dz = g.getZ() - (spot.getZ() + 0.5);
        if (dx * dx + dz * dz > 2.25) {
            if (g.getNavigation().isDone() || g.tickCount % 20 == 0) g.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 1.0D);
            return true;
        }
        g.getNavigation().stop();
        g.getLookControl().setLookAt(spot.getX() + 0.5 + outD.getStepX() * 8, g.getEyeY(), spot.getZ() + 0.5 + outD.getStepZ() * 8);
        if (g.tickCount % 20 != 0) return true;
        // Who comes through: a traveller, a stranger, a trader's wagon.
        long t = level.getDayTime() % 24000L;
        boolean night = t >= 13000L && t < 23000L;
        String town = Villages.name(id);
        for (net.minecraft.world.entity.Entity e : level.getEntities(g, g.getBoundingBox().inflate(7.0, 3.0, 7.0))) {
            boolean stranger = e instanceof net.minecraft.world.entity.player.Player
                || e instanceof VillageFolkEntity f && !id.equals(f.ownerId());
            boolean wagon = e instanceof TradeWagon;
            if (!stranger && !wagon) continue;
            Long last = HAILED.get(e.getUUID());
            if (last != null && now - last < 1200L && now >= last) continue;
            HAILED.put(e.getUUID(), now);
            if (HAILED.size() > 512) HAILED.clear();
            var r = g.getRandom();
            String line = wagon ? FolkTalk.pick(r, "Make way — a wagon coming through!", "Mind the arch, driver!", "Safe road, and back soon!")
                : night ? FolkTalk.pick(r, "Halt! Who goes there?", "State your business at " + town + ", stranger.", "The gate's shut till morning — who are you?")
                : FolkTalk.pick(r, "Welcome to " + town + ", traveller!", "Good day! The market's up the avenue.", "Come in, come in — and mind the cart.");
            FolkTalk.speak(g, line);
            g.getLookControl().setLookAt(e, 30.0F, 30.0F);
            break;
        }
        return true;
    }

    // ------------------------------------------------------------------ the old line

    /** [bend475] The bends of a line whose fit was made again, by "castle.bent/" and its fit's own key; and the fits whose bends are down ("castle.unbent/"). */
    private static final String BENT = "castle.bent/", UNBENT = "castle.unbent/";
    /** [bend475] The most hands at the old lines, and how long before what stands of them is gone over again. */
    private static final int OLD_HANDS = 5;
    private static final long DOWN_AGAIN = 1200L;

    /** [bend475] The jogs in a fit's note, without the rest of it. */
    private static List<int[]> bendsIn(@Nullable String fit) {
        List<int[]> out = new ArrayList<>();
        int at = fit == null ? -1 : fit.indexOf(';');
        if (at < 0) return out;
        for (String one : fit.substring(at + 1).split(",")) {
            String[] q = one.split(":");
            if (q.length != JOG_LEN) continue;
            try {
                int[] g = new int[JOG_LEN];
                for (int k = 0; k < JOG_LEN; k++) g[k] = Integer.parseInt(q[k]);
                if (g[MODE] == JOGGED) out.add(g);
            } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    /** [bend475] Before a fit is forgotten and made again: where its bends ran, so that what stands of one no longer wanted is taken down. */
    private static void keepBends(UUID id, String fitKey) {
        String fit = Ledger.note(id, fitKey);
        if (bendsIn(fit).isEmpty()) return;
        String key = BENT + fitKey.substring(FIT.length()), had = Ledger.note(id, key), now = fit.substring(fit.indexOf(';') + 1);
        for (String one : had == null ? new String[0] : had.substring(had.indexOf(';') + 1).split(",")) if (!one.isEmpty() && !("," + now + ",").contains("," + one + ",")) now += "," + one;
        Ledger.note(id, key, ";" + now);
    }

    /**
     * [bend475] The notes of every line's bends that is the wall's no longer and has not been gone over. Where a line met somebody's building it went
     * round it, and those bends were no part of its plan: when the line came down they were left. (Five high and fifteen long, one of Fernshaw's stood on
     * Ashacre's square for good.)
     */
    private static List<String> bentKeys(UUID id, WallPlan.Sides now, boolean stubs) {
        Set<String> not = new HashSet<>();
        for (int side = 0; side < 4; side++) not.add(fitKey(now, side));
        boolean first = !stubs;
        for (String o : olds(id)) {
            if (o.startsWith(STUB)) continue;
            if (!first) for (int side = 0; side < 4; side++) not.add(fitKey(line(o), side));      // (an old line that stands till the new one does)
            first = false;
        }
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> e : Ledger.notes(id).entrySet()) {
            String k = e.getKey();
            boolean fit = k.startsWith(FIT);
            if (!fit && !k.startsWith(BENT) || not.contains(k)) continue;
            if (fit && Ledger.note(id, UNBENT + k.substring(FIT.length())) != null) continue;
            if (!bendsIn(e.getValue()).isEmpty()) out.add(k);
        }
        return out;
    }

    /** [bend475] Is there a bend of an old line to go and look for? (Asked of the books now and then, not every visit.) */
    private static boolean bent(UUID id, State st, long now) {
        if (now - st.bentAt < DOWN_AGAIN && now >= st.bentAt) return st.bent;
        st.bentAt = now;
        return st.bent = st.wall != null && !bentKeys(id, st.sides, true).isEmpty();
    }

    /** [bend475] Every column that was an old line's and is not the wall's now: all the lines given up at once ({@code stubs}), or the one the wall moved out from. */
    private static List<int[]> downColumns(UUID id, State st, boolean stubs) {
        Map<Long, int[]> cols = new LinkedHashMap<>();
        WallPlan.Sides now = st.sides;
        List<WallPlan.Sides> stay = new ArrayList<>();
        boolean first = true;
        for (String o : olds(id)) {
            WallPlan.Sides s = line(o);
            if (stubs ? !o.startsWith(STUB) : !first) { if (!o.startsWith(STUB)) stay.add(s); continue; }
            first = false;
            for (int[] c : WallPlan.columns(s, WallPlan.towers(s))) cols.put(TownPlan.cellKey(c[0], c[1]), c);
            // Its gates' dressing out in front of the arch (the sign, the lanterns and their brackets), where a side moved.
            for (int side = 0; side < 4; side++) {
                if (s.of(side) == now.of(side)) continue;
                for (int a = -WallPlan.GATE; a <= WallPlan.GATE; a++) {
                    int[] c = WallPlan.offset(side, s.of(side) + WallPlan.THICK, a);
                    cols.put(TownPlan.cellKey(c[0], c[1]), c);
                }
            }
        }
        st.downBends = 0;
        for (String k : bentKeys(id, now, stubs)) {
            String[] q = k.substring((k.startsWith(FIT) ? FIT : BENT).length()).split("/");
            Map<Long, int[]> cells = new HashMap<>();
            try {
                for (int[] j : bendsIn(Ledger.note(id, k))) Wall.bend(Integer.parseInt(q[0]), Integer.parseInt(q[1]), j, cells);
            } catch (RuntimeException e) {
                continue;
            }
            for (long c : cells.keySet()) if (cols.putIfAbsent(c, new int[]{ (int) (c >> 32), (int) c }) == null) st.downBends++;
        }
        List<List<WallPlan.Tower>> towers = new ArrayList<>();
        for (WallPlan.Sides s : stay) towers.add(WallPlan.towers(s));
        cols.entrySet().removeIf(e -> {
            int[] c = e.getValue();
            if (st.wall.jogCells.containsKey(e.getKey()) || WallPlan.cell(now, st.wall.towers, c[0], c[1]) != null) return true;     // still the wall's
            for (int k = 0; k < stay.size(); k++) if (WallPlan.cell(stay.get(k), towers.get(k), c[0], c[1]) != null) return true;
            return false;
        });
        return new ArrayList<>(cols.values());
    }

    /**
     * [bend475] What stands of the old lines, gone over some hundreds of columns a visit and kept (every block of every one of them was looked at again each
     * visit). True once it is known.
     */
    private static boolean lookedOver(ServerLevel level, Villages.Village v, State st, boolean stubs, boolean atOnce) {
        long now = level.getGameTime();
        if (!atOnce && st.down != null && st.downStubs == stubs && now - st.downSince < DOWN_AGAIN && now >= st.downSince) return true;
        if (st.downCols == null || st.downStubs != stubs) {
            st.downCols = downColumns(v.id(), st, stubs);
            st.downNext = new ArrayList<>();
            st.downDoorNext.clear();
            st.downAt = 0;
            st.downAwayNext = false;
            if (st.downStubs != stubs) st.down = null;
            st.downStubs = stubs;
        }
        int high = st.wall.height + 4, to = atOnce ? st.downCols.size() : Math.min(st.downCols.size(), st.downAt + 400);
        for (; st.downAt < to; st.downAt++) {
            int[] col = st.downCols.get(st.downAt);
            int x = v.centre().getX() + col[0], z = v.centre().getZ() + col[1];
            if (!Arrived.here(level, x >> 4, z >> 4)) { st.downAwayNext = true; continue; }        // [line456] (the far side of it another time)
            int g = ground(level, x, z, v.centre().getY(), true);
            if (g == Integer.MIN_VALUE) continue;
            int top = Integer.MIN_VALUE, had = st.downNext.size();
            // [caps479] From whatever is the highest here: a tower's cap stood two over the wall's own height, was never seen, and hung in the air once the rest was down.
            int from = Math.max(g + high + 6, Math.min(g + 48, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z)));
            for (int y = from; y >= g - 1; y--) {
                BlockPos p = new BlockPos(x, y, z);
                BlockState bs = level.getBlockState(p);
                if (!mine(bs) || wild(level, p, bs) || PlayerBlocks.placed(level, p)) continue;
                st.downNext.add(p);
                if (top == Integer.MIN_VALUE) top = y;
            }
            if (top == Integer.MIN_VALUE) continue;
            leftOnTop(level, x, top, z, st.downNext);
            for (int y = g - 1; y <= g + 2; y++) {
                if (!TownBlocks.atADoor(level, new BlockPos(x, y, z))) continue;
                st.downDoorNext.addAll(st.downNext.subList(had, st.downNext.size()));
                break;
            }
        }
        if (st.downAt < st.downCols.size()) return st.down != null;
        st.down = st.downNext;
        st.down.sort(Comparator.comparingInt((BlockPos p) -> -p.getY()));
        st.downTown.clear();
        st.downDoor.clear();
        st.downDoor.addAll(st.downDoorNext);
        for (Villages.Village o : Villages.every()) {
            if (!o.dim().equals(v.dim())) continue;
            BlockPos c = o.centre();
            for (BlockPos p : st.down) if (Math.abs(p.getX() - c.getX()) <= 48 && Math.abs(p.getZ() - c.getZ()) <= 48) st.downTown.add(p);
        }
        st.downAway = st.downAwayNext;
        st.downNext = null;
        st.downCols = null;
        st.downSince = now;
        long day = level.getDayTime() / 24000L;
        if (st.downDay != day && !st.down.isEmpty()) {
            st.downDay = day;
            com.mojang.logging.LogUtils.getLogger().info("[MCA-WALL] {}: {} blocks of its old lines still to come down ({} columns of their bends gone over{})",
                Villages.name(v.id()), st.down.size(), st.downBends, st.downAway ? ", not all of it loaded" : "");
        }
        return true;
    }

    /** [bend475] Somebody's now, whatever line once ran there: a player's block, or one of a building's of this town's or the next one's. (A player's was
     *  never asked after: a castle of cobblestone across an old line would have gone into the stores with it.) [door480] Of the next town's, what is
     *  drawn there, as of this one's: the way in before its doors was spared too, and a cafe stood shut behind two blocks of this town's old wall for good. */
    private static boolean somebodys(ServerLevel level, Villages.Village v, BlockPos p) {
        return PlayerBlocks.placed(level, p) || TownBlocks.ofADrawing(level, v, p) || TownBlocks.ofAnothersDrawing(level, v, p);
    }

    /** The old line taken down where the wall has moved out, a batch at a time: its stone into the stores, its
     *  ground given back to the lots. Returns blocks taken. */
    static int takeDown(ServerLevel level, Villages.Village v, State st, int mode, int batch) {
        UUID id = v.id();
        boolean stubs = mode == HAND && (stub(id) || old(id) == null);
        if (!lookedOver(level, v, st, stubs, mode != HAND)) return 0;
        // [hands475] A hand more at the lines given up to every hundred and fifty folk. (One took down twenty half-built lines of a city's, ten blocks a day.)
        // [caps479] And each a load of its own: they had one between them, so that the first there took it all and the others stood by. (Thirty-three thousand
        // blocks of old wall in a city of three hundred, and a few hundred a day taken.)
        int hands = stubs ? Math.min(OLD_HANDS, 1 + Villages.headcount(id) / 75) : 1, n = 0;
        for (int k = 0; k < hands && (k == 0 || !st.down.isEmpty()); k++) n += takeDown(level, v, st, mode, batch, k, !stubs ? TownJobs.WALL : TownJobs.WALL + "/old" + (k == 0 ? "" : "/" + (k + 1)));
        if (!st.down.isEmpty()) return n;
        if (n > 0 && mode == HAND) st.downSince = -100000L;                          // the last of what was seen: gone over once more, to be sure
        else if (!st.downAway) oldLineDown(level, v, stubs);
        return n;
    }

    private static int takeDown(ServerLevel level, Villages.Village v, State st, int mode, int batch, int hand, String works) {
        UUID id = v.id();
        long now = level.getGameTime();
        List<BlockPos> todo = st.down;
        if (hand == 0) todo.removeIf(p -> {                                      // [caps479] (once for all the hands: tens of thousands of blocks)
            if (!Arrived.at(level, p)) return false;
            BlockState bs = level.getBlockState(p);
            return !mine(bs) && !bs.is(BlockTags.DIRT) && gone(st, p);
        });
        BlockPos first = null;
        while (first == null && !todo.isEmpty()) {
            // [held458] One place at a time: the highest block anywhere on the line was next, and the one hand at it ran from end to end of it, three
            // hundred blocks, for a dozen at each. [bend475] The nearest the heart to begin with: what stands in the middle of the town goes first.
            BlockPos at = st.oldAt.getOrDefault(hand, v.centre()), near = null;
            for (int k = 0; k < 3 && near == null; k++) {
                Set<BlockPos> of = k == 0 ? st.downDoor : k == 1 ? st.downTown : null;
                if (of != null && of.isEmpty()) continue;
                int least = Integer.MAX_VALUE;
                for (BlockPos p : todo) {
                    int d = Math.abs(p.getX() - at.getX()) + Math.abs(p.getZ() - at.getZ());
                    if (d >= least || of != null && !of.contains(p)) continue;
                    if (mode == HAND && TownJobs.outOfTheWay(id, works, p, now) || byAnother(st, hand, p)) continue;     // (hand after hand never got there)
                    least = d;
                    near = p;
                }
            }
            if (near == null) return 0;
            for (BlockPos p : todo) {                                             // (from the top of it there)
                if (Math.abs(p.getX() - near.getX()) + Math.abs(p.getZ() - near.getZ()) <= 6) { first = p; break; }
            }
            if (somebodys(level, v, first)) { todo.remove(first); gone(st, first); first = null; }
        }
        if (first == null) return 0;
        st.oldAt.put(hand, first);
        if (mode == HAND && !TownJobs.atWork(level, v, works, takenFrom(level, v, first), "taking down the old wall")) return 0;
        int n = 0;
        for (java.util.Iterator<BlockPos> it = todo.iterator(); it.hasNext() && n < batch; ) {
            BlockPos p = it.next();
            if (mode == HAND && p.distManhattan(first) > 12 || !Arrived.at(level, p)) continue;
            it.remove();
            gone(st, p);
            if (somebodys(level, v, p)) continue;
            BlockState bs = level.getBlockState(p);
            give(level, v, p, bs, mode == FREE);
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            n++;
        }
        return n;
    }

    private static boolean gone(State st, BlockPos p) {
        st.downTown.remove(p);
        st.downDoor.remove(p);
        return true;
    }

    /** [caps479] How far over its feet a hand at the old lines takes a block from where it stands. */
    private static final int OVERHEAD = 10;

    /**
     * [caps479] Where a hand is called to for this block of an old line: to it, or near the foot of it when it is further up than anybody reaches from the
     * ground (fourteen), and right to the foot when it hangs there with nothing under it: knocked down from below.
     */
    private static BlockPos takenFrom(ServerLevel level, Villages.Village v, BlockPos p) {
        int g = ground(level, p.getX(), p.getZ(), v.centre().getY(), true);
        if (g == Integer.MIN_VALUE) g = waterTop(level, p.getX(), p.getZ(), v.centre().getY(), true);
        if (g == Integer.MIN_VALUE || p.getY() - g <= OVERHEAD) return p;
        BlockPos.MutableBlockPos m = p.mutable();
        int gap = 0;
        while (m.move(Direction.DOWN).getY() > g && gap < 2) gap = level.getBlockState(m).isAir() ? gap + 1 : 0;
        return p.atY(gap >= 2 ? g : g + OVERHEAD);
    }

    /** [bend475] Is another of the hands at the old lines at this place? */
    private static boolean byAnother(State st, int hand, BlockPos p) {
        for (Map.Entry<Integer, BlockPos> e : st.oldAt.entrySet()) {
            if (e.getKey() < hand && Math.abs(p.getX() - e.getValue().getX()) + Math.abs(p.getZ() - e.getValue().getZ()) <= 16) return true;
        }
        return false;
    }

    /**
     * [top461] What a mason stood on and left: a column of earth one block wide on top of the wall (four of it, grassed over by now, on a stump of the
     * old south gatehouse). Earth was let be, as the ground's: with the wall gone from under it, it would have hung in the air over the street.
     */
    private static void leftOnTop(ServerLevel level, int x, int top, int z, List<BlockPos> todo) {
        for (int y = top + 1; y <= top + 8; y++) {
            BlockPos p = new BlockPos(x, y, z);
            if (!level.getBlockState(p).is(BlockTags.DIRT) || PlayerBlocks.placed(level, p)) return;
            for (Direction d : Direction.Plane.HORIZONTAL) if (level.getBlockState(p.relative(d)).is(BlockTags.DIRT)) return;      // (a bank)
            todo.add(p);
        }
    }

    /** The old line is all down ({@code stubs}: every one given up before it was a wall): forgotten, its ring off the lots, and the town told. */
    private static void oldLineDown(ServerLevel level, Villages.Village v, boolean stubs) {
        UUID id = v.id();
        State st = STATES.get(id);
        if (st != null) {
            for (String k : bentKeys(id, st.sides, stubs)) {                         // [bend475] gone over, and not again
                if (k.startsWith(FIT)) Ledger.note(id, UNBENT + k.substring(FIT.length()), "1");
                else Ledger.forget(id, k);
            }
            st.bent = false;
            st.down = null;
            st.oldAt.clear();
        }
        List<String> olds = olds(id);
        if (stubs) {
            olds.removeIf(o -> o.startsWith(STUB));
            keepOlds(id, olds);
            return;                                                       // [line456] (the wall goes on meanwhile)
        }
        if (olds.isEmpty()) return;
        boolean never = olds.remove(0).startsWith(STUB);
        keepOlds(id, olds);
        if (never) return;
        STATES.remove(id);
        if (st != null) st.load.forEach((item, n) -> Crafts.giveBack(level, v, item, n));        // [wall456] what was cut and not laid
        Villages.tell(id, level.getDayTime() / 24000L, "the old wall was taken down where the town grew past it, and its line given back to the lots");
    }

    // ------------------------------------------------------------------ the watch on it

    /**
     * Places on the wall for the watch's archers (Raids.postFor), once the wall stands there: the top of each
     * gatehouse tower, its ladder's foot in the street; and the walkway midway along each run between the towers.
     */
    public static List<Watch.Post> posts(ServerLevel level, UUID id) {
        List<Watch.Post> out = new ArrayList<>();
        State st = STATES.get(id);
        Villages.Village v = Villages.get(id);
        if (st == null || st.wall == null || v == null || !live()) return out;
        Wall w = st.wall;
        for (WallPlan.Tower t : w.towers) {
            if (t.kind() != WallPlan.TowerKind.FLANK) continue;
            int top = w.towerGround(t) + w.height;
            int[] mid = WallPlan.offset(t.side(), w.sides.of(t.side()) + 3, t.centre());
            int[] shaft = WallPlan.offset(t.side(), w.sides.of(t.side()), t.centre());
            BlockPos stand = new BlockPos(v.centre().getX() + mid[0], top + 3, v.centre().getZ() + mid[1]);
            int fx = v.centre().getX() + shaft[0], fz = v.centre().getZ() + shaft[1];
            int footY = foot(level, fx, fz, top - 1);
            if (footY == Integer.MIN_VALUE || !Arrived.at(level, stand)) continue;
            if (!level.getBlockState(stand.below()).isSolid() || !level.getBlockState(stand).isAir()) continue;
            out.add(new Watch.Post(stand, new BlockPos(fx, footY, fz), outward(t.side())));
        }
        return out;
    }

    /**
     * A gatehouse of the town wall: the way out it faces, the middle of its gateway at the road's level on the outer
     * face (where an attacker comes at it), its doors (lower halves; empty until they are hung), and a spot just
     * inside it in the street. Whether it stands: its doors hung.
     */
    public record Gate(Direction out, BlockPos gateway, List<BlockPos> doors, BlockPos inside, boolean stands) {}

    /** The town wall's gatehouses, one on each avenue (empty while the wall is off or its ground not loaded). */
    public static List<Gate> gates(ServerLevel level, UUID id) {
        List<Gate> out = new ArrayList<>();
        Villages.Village v = Villages.get(id);
        if (v == null || !live()) return out;
        State st = STATES.computeIfAbsent(id, k -> new State());
        if (st.wall == null) work(level, v, st, FREE, 0);
        Wall w = st.wall;
        if (w == null) return out;
        BlockPos c = v.centre();
        for (int side = 0; side < 4; side++) {
            if (open(w.fits[side].kind(0))) continue;                             // [share103] out in a lake: no gate, and nobody posted to it
            int floor = w.fits[side].floor(0), line = w.sides.of(side);
            List<BlockPos> doors = new ArrayList<>();
            boolean hung = true;
            for (int a = -WallPlan.GATE; a <= WallPlan.GATE; a++) {
                int[] o = WallPlan.offset(side, line + WallPlan.THICK - 1, a);
                BlockPos d = new BlockPos(c.getX() + o[0], floor, c.getZ() + o[1]);
                if (Arrived.here(level, d.getX() >> 4, d.getZ() >> 4) && level.getBlockState(d).getBlock() instanceof DoorBlock) doors.add(d);
                else hung = false;
            }
            int[] g = WallPlan.offset(side, line + WallPlan.THICK - 1, 0), in = WallPlan.offset(side, line - 2, 0);
            out.add(new Gate(outward(side), new BlockPos(c.getX() + g[0], floor, c.getZ() + g[1]), doors,
                new BlockPos(c.getX() + in[0], floor, c.getZ() + in[1]), hung));
        }
        return out;
    }

    /**
     * [featbuild] The night watch's round along one side's wall walk (NightWatch): a spot to stand on the walkway's middle
     * every so many columns from one corner to the other, where it is laid (its floor under foot, head room over it);
     * empty while the wall is off, not begun, or its ground not loaded.
     */
    public static List<BlockPos> walkway(ServerLevel level, UUID id, int side, int step) {
        List<BlockPos> out = new ArrayList<>();
        State st = STATES.get(id);
        Villages.Village v = Villages.get(id);
        if (st == null || st.wall == null || v == null || !live()) return out;
        Wall w = st.wall;
        int line = w.sides.of(side);
        int lo = WallPlan.lo(w.sides, side) + 2, hi = WallPlan.hi(w.sides, side) - 2;
        for (int a = lo; a <= hi; a += Math.max(2, step)) {
            int[] o = WallPlan.offset(side, line + 1, a);
            BlockPos p = new BlockPos(v.centre().getX() + o[0], w.top(side, a), v.centre().getZ() + o[1]);
            if (!Arrived.at(level, p)) continue;
            if (!level.getBlockState(p.below()).isSolid() || !level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                || !level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) continue;
            out.add(p);
        }
        return out;
    }

    /** [featbuild] The street just inside one side of the wall, every so many columns: the night watch's round where the
     *  wall walk cannot be got up to. */
    public static List<BlockPos> wallStreet(ServerLevel level, UUID id, int side, int step) {
        List<BlockPos> out = new ArrayList<>();
        Villages.Village v = Villages.get(id);
        if (v == null || !live()) return out;
        WallPlan.Sides s = sides(id);
        int line = s.of(side);
        for (int a = WallPlan.lo(s, side) + 4; a <= WallPlan.hi(s, side) - 4; a += Math.max(2, step)) {
            int[] o = WallPlan.offset(side, line - 2, a);
            int x = v.centre().getX() + o[0], z = v.centre().getZ() + o[1];
            if (!Arrived.here(level, x >> 4, z >> 4)) continue;
            out.add(new BlockPos(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z));
        }
        return out;
    }

    /** [featbuild] Tests: the wall's flights of steps, {side, foot's across, way it climbs}. */
    public static List<int[]> flightsForTests(UUID id) {
        State st = STATES.get(id);
        return st == null || st.wall == null ? List.of() : st.wall.stairs;
    }

    /** [featbuild] Tests: where step k of a flight is (its block), or null while the wall is not planned. */
    @Nullable
    public static BlockPos stepForTests(UUID id, int[] flight, int k) {
        State st = STATES.get(id);
        Villages.Village v = Villages.get(id);
        if (st == null || st.wall == null || v == null) return null;
        Wall w = st.wall;
        int across = flight[1] + k * flight[2];
        int[] o = WallPlan.offset(flight[0], w.sides.of(flight[0]), across);
        return new BlockPos(v.centre().getX() + o[0], w.top(flight[0], across) - w.height + k, v.centre().getZ() + o[1]);
    }

    public static int heightForTests(UUID id) {
        State st = STATES.get(id);
        return st == null || st.wall == null ? 0 : st.wall.height;
    }

    /** [featbuild] The wall's works in figures for the board: {laid, wanted, left out, towers, portcullis 0/1, tier, stage
     *  lines' stage}; all nought while it is not planned. */
    public static int[] figures(UUID id) {
        State st = STATES.get(id);
        if (st == null || st.wall == null) return new int[7];
        Wall w = st.wall;
        return new int[]{ st.laid, st.total, st.blocked, w.towers.size(), w.portcullis ? 1 : 0, w.tier, w.height };
    }

    /** [featbuild] The wall's sides, its towers' middles and its old line (if it is moving out), as offsets from the heart,
     *  for the board's map and its "Show me" markers: {n, e, s, w}, then {x, z} for each tower. */
    public static List<int[]> plan(UUID id) {
        List<int[]> out = new ArrayList<>();
        State st = STATES.get(id);
        if (st == null || st.wall == null) return out;
        Wall w = st.wall;
        out.add(new int[]{ w.sides.n(), w.sides.e(), w.sides.s(), w.sides.w() });
        for (WallPlan.Tower t : w.towers) out.add(t.middle());
        return out;
    }

    /** [featbuild] The old line still standing where the wall moved out (null when it has not, or is down). */
    @Nullable
    public static WallPlan.Sides oldLine(UUID id) {
        return old(id);
    }

    /** [featbuild] Is the wall begun (works under way or done)? */
    public static boolean begun(UUID id) {
        return live() && Ledger.note(id, BEGUN) != null;
    }

    /** Where a raiding band gathers, out past the wall if it stands: never nearer the heart than this. */
    public static int outside(UUID id, int near) {
        if (!live() || !stands(id)) return near;
        WallPlan.Sides s = sides(id);
        return Math.max(near, Math.max(Math.max(s.n(), s.e()), Math.max(s.s(), s.w())) + WallPlan.BAND + 6);
    }

    // ------------------------------------------------------------------ telling

    /** The wall in a few lines, for the books and the command. */
    public static List<String> lines(ServerLevel level, Villages.Village v) {
        List<String> out = new ArrayList<>();
        UUID id = v.id();
        if (!live()) {
            out.add("The town wall is turned off (castleWalls).");
            return out;
        }
        State st = STATES.computeIfAbsent(id, k -> new State());
        if (st.wall == null) work(level, v, st, FREE, 0);          // planned and counted (nothing laid: no batch)
        WallPlan.Sides s = sides(id);
        out.add("The town wall: its inner face " + s.n() + " out to the north, " + s.e() + " east, " + s.s() + " south, "
            + s.w() + " west of the heart; " + (st.wall == null ? "its ground not all loaded yet" : st.wall.towers.size() + " towers, "
            + st.wall.height + " high, " + (st.wall.tier == WOOD ? "a log palisade" : "in " + Villages.Age.values()[Math.min(st.wall.tier, Villages.Age.values().length - 1)].label + "'s stone")
            + (st.wall.portcullis ? ", a portcullis over each gate" : "")));   // [featbuild] as the danger has it
        if (st.wall != null) {
            int pct = st.total == 0 ? 0 : (int) (100L * (st.laid + st.refaced) / st.total);
            out.add("Laid " + (st.laid + st.refaced) + " of " + st.total + " blocks (" + pct + "%)" + (st.blocked > 0 ? ", built round " + st.blocked + " of somebody's work on its line" : "")
                + "; " + (ready(id) ? "the hands are at it" : !TownDanger.wallWanted(id) ? "no wall wanted yet: the danger does not call for one"
                : "it waits on the town's homes, food and stores"));
            if (!st.wanted.isEmpty()) {
                List<String> w = new ArrayList<>();
                for (Map.Entry<String, Integer> e : st.wanted.entrySet()) w.add(e.getValue() + " " + e.getKey());
                out.add("Still wants: " + String.join(", ", w));
            }
            int whole = 0;
            for (String n : st.names) if (up(st, n)) whole++;
            if (!st.crews.isEmpty()) out.add("Now at " + String.join(", ", new java.util.TreeMap<>(st.crews).values()) + " (" + whole + " of " + st.names.size() + " sections done)");
            else if (st.at < st.names.size()) out.add("Now at " + st.names.get(st.at) + " (" + (st.at + 1) + " of " + st.names.size() + " sections)");
            for (Map.Entry<Integer, String> c : new java.util.TreeMap<>(st.crews).entrySet())                                  // [tally460]
                out.add("Crew " + (c.getKey() + 1) + ", " + c.getValue() + ": " + TownJobs.crewLine(level, id, c.getKey() == 0 ? TownJobs.WALL : TownJobs.WALL + "/" + (c.getKey() + 1)));
            int gates = 0, posterns = 0, water = 0;
            for (Opening o : st.openings) { if (o.gate()) gates++; else posterns++; }
            for (Fit f : st.wall.fits) for (int k : f.kind()) if (k == WATER) water++;
            out.add("Gates: " + gates + ", posterns: " + posterns + " (" + st.doors.size() + " doors), " + (Boolean.TRUE.equals(st.shut) ? "shut" : "open")
                + (water > 0 ? "; " + water + " columns over water on piers and grated arches" : ""));
            int span = 0, cliff = 0, gulf = 0;
            for (Fit f : st.wall.fits) {
                for (int k : f.kind()) {
                    if (k == SPAN) span++;
                    else if (k == CLIFF) cliff++;
                    else if (k == GULF) gulf++;
                }
            }
            if (span > 0) out.add("Over a dip on arches: " + span + " columns, at the walkway's level");
            if (cliff > 0) out.add("Against high ground: " + cliff + " columns where the wall ends and the rise itself is the barrier");
            if (gulf > 0) out.add("Over a gulf too deep to bridge, or open water: " + gulf + " columns left open, the land itself the barrier");
        }
        if (st.wall != null) {
            String[] names = { "north", "east", "south", "west" };
            for (int side = 0; side < 4; side++) {
                for (int[] j : st.wall.fits[side].jogs()) {
                    String whose = j[PLAYER] == 1 ? "a player's" : "an unknown";
                    out.add(j[MODE] == JOGGED
                        ? "The " + names[side] + " wall goes " + (j[D] > 0 ? "out" : "in") + " round " + whose + " build (" + j[A0] + " to " + j[A1] + " along it), never touching it"
                        : "The " + names[side] + " wall is closed by " + whose + " build (" + j[A0] + " to " + j[A1] + " along it): no way round, its own walls stand as the ring there");
                }
            }
        }
        int[] in = enclosed(id);
        if (in[1] > 0) out.add("Inside it: " + in[0] + " of the town's " + in[1] + " buildings (" + (100 * in[0] / in[1]) + "%)");
        if (old(id) != null) out.add("The old line, " + old(id).encode() + ", to come down once the new wall stands");
        return out;
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ tests and the stage

    /** Tests and the smoke stage: plan the wall now and lay all of it at once out of nothing (a showcase), or as
     *  much as the stores pay for. Returns blocks set. */
    public static int buildNow(ServerLevel level, Villages.Village v, boolean free) {
        State st = STATES.computeIfAbsent(v.id(), k -> new State());
        st.wall = null;
        int total = 0, unfitted = 0;
        for (int round = 0; round < 400; round++) {
            int n = work(level, v, st, free ? FREE : NOW, 100000);
            total += n;
            if (n == 0 && (st.wall != null || ++unfitted > 2)) break;  // (a wall fitted again round a build goes on)
            st.at = 0;
        }
        st.surveyed = -100000L;
        work(level, v, st, FREE, 0);                                  // counted again
        return total;
    }

    /** The smoke stage's view of the whole ring: high in clear air over the town's south side, looking down on the
     *  heart, above the highest thing within the wall (a tower, a wonder) so the camera is never inside one. */
    public static int[] airView(ServerLevel level, Villages.Village v) {
        WallPlan.Sides s = sides(v.id());
        BlockPos c = v.centre();
        int far = Math.max(Math.max(s.n(), s.e()), Math.max(s.s(), s.w())) + WallPlan.BAND;
        int high = c.getY();
        for (int dx = -far; dx <= far; dx += 8) {
            for (int dz = -far; dz <= far; dz += 8) {
                int x = c.getX() + dx, z = c.getZ() + dz;
                if (Arrived.here(level, x >> 4, z >> 4)) high = Math.max(high, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z));
            }
        }
        int y = Math.min(level.getMaxBuildHeight() - 4, Math.max(high + 24, c.getY() + far));
        return new int[]{ c.getX(), y, c.getZ() + far / 2, c.getX(), c.getY(), c.getZ() - far / 6 };
    }

    /**
     * The smoke stage at a gate (/village wall gate day|night|wagon): the town's gate (the south one if it is hung)
     * close up from outside: by day with its doors open; at night shut, its lanterns lit; a covered wagon of the
     * town's in its passage with the doors open for it (let go with /village wagon stage done). Lines: VIEW and what.
     */
    public static List<String> gateStage(ServerLevel level, Villages.Village v, String what) {
        List<String> out = new ArrayList<>();
        State st = STATES.computeIfAbsent(v.id(), k -> new State());
        if (st.wall == null) work(level, v, st, FREE, 0);
        List<Opening> gates = st.wall == null ? List.of() : hungGates(level, st);
        if (gates.isEmpty()) { out.add("GATE none hung"); return out; }
        Opening o = gates.get(0);
        for (Opening g : gates) if (g.side() == TownPlan.SOUTH) o = g;
        Direction outD = outward(o.side()), along = alongward(o.side());
        BlockPos d = o.doors().get(o.doors().size() / 2);
        switch (what) {
            case "night" -> {
                shutGates(level, st, true);
                st.shut = true;
                BlockPos eye = d.relative(outD, 10).relative(along, -4).above(2);
                out.add(view("gate-2-at-night", eye, d.above(2)));
            }
            case "wagon" -> {
                shutGates(level, st, false);
                st.shut = false;
                st.heldOpen = level.getGameTime() + 2400L;
                String did = wagonInGate(level, v, o);
                out.add("GATE " + did);
                BlockPos eye = d.relative(outD, 9).relative(along, 5).above(3);
                out.add(view("gate-3-wagon-through", eye, d.above(1)));
            }
            default -> {
                shutGates(level, st, false);
                st.shut = false;
                BlockPos eye = d.relative(outD, 12).relative(along, 5).above(3);
                out.add(view("gate-1-by-day", eye, d.above(2)));
            }
        }
        out.add("GATE the " + new String[]{ "north", "east", "south", "west" }[o.side()] + " gate of " + Villages.name(v.id()) + " at "
            + d.toShortString() + (o.portcullis().isEmpty() ? ", doors" : ", doors and a portcullis"));
        return out;
    }

    private static String view(String name, BlockPos eye, BlockPos at) {
        return "VIEW " + name + " " + eye.getX() + " " + eye.getY() + " " + eye.getZ() + " " + at.getX() + " " + at.getY() + " " + at.getZ();
    }

    /** A covered wagon of the town's set in the gate's passage, half through, its animal in the shafts and its driver up. */
    private static String wagonInGate(ServerLevel level, Villages.Village v, Opening o) {
        TradeWagon w = Wagons.wagonOf(level, v.id());
        if (w == null) w = Wagons.giveForTests(level, v.id(), WagonKind.COVERED);
        if (w == null) return "no wagon";
        int line = st(v.id()) == null ? sides(v.id()).of(o.side()) : st(v.id()).sides.of(o.side());
        int[] from = WallPlan.offset(o.side(), line - 10, o.across()), to = WallPlan.offset(o.side(), line + WallPlan.BAND + 10, o.across());
        BlockPos c = v.centre();
        w.held = true;
        w.route = new com.jrpetty.mcassistant.village.WagonRoute(new double[]{ c.getX() + from[0] + 0.5, c.getX() + to[0] + 0.5 },
            new double[]{ c.getZ() + from[1] + 0.5, c.getZ() + to[1] + 0.5 }, new int[]{ -1, -1 });
        w.s = 12.5;
        w.lane = 0;
        w.setPhase(TradeWagon.Phase.ROAD);
        w.place(level);
        w.place(level);
        net.minecraft.world.entity.animal.horse.AbstractHorse h = Wagons.draught(level, v, w);
        if (h != null) {
            w.animal = h.getUUID();
            Wagons.HARNESSED.put(h.getUUID(), w.getUUID());
            net.minecraft.world.phys.Vec3 hitch = w.spot(level, TradeWagon.HITCH, 0);
            h.moveTo(hitch.x, hitch.y, hitch.z, w.getYRot(), 0.0F);
        }
        VillageFolkEntity driver = Caravans.choose(v);
        if (driver != null) {
            w.driver = driver.getUUID();
            Wagons.DRIVING.put(driver.getUUID(), w.getUUID());
            driver.stopRiding();
            driver.startRiding(w, true);
        }
        return "a wagon in the passage at " + w.blockPosition().toShortString() + (h == null ? "" : ", its animal in the shafts")
            + (driver == null ? "" : ", " + driver.displayNameCap() + " driving");
    }

    @Nullable
    private static State st(UUID id) {
        State st = STATES.get(id);
        return st == null || st.wall == null ? null : st;
    }

    /**
     * Tests: the ring as the wall runs, a cross-section at a time: {x0, z0, x1, z1, x2, z2, walkway}, the three cells
     * across the wall's thickness (one of them must stand at every level from the walkway down to the ground), along
     * every side, round every jog; not where a build stands in for it.
     */
    public static List<int[]> ringForTests(UUID id) {
        State st = STATES.get(id);
        List<int[]> out = new ArrayList<>();
        if (st == null || st.wall == null) return out;
        Wall w = st.wall;
        BlockPos c = w.heart;
        for (int side = 0; side < 4; side++) {
            int line = w.sides.of(side);
            List<int[]> jogs = w.fits[side].jogs();
            for (int a = WallPlan.lo(w.sides, side) - WallPlan.TOWER; a <= WallPlan.hi(w.sides, side) + WallPlan.TOWER; a++) {
                boolean left = false;
                for (int[] j : jogs) {
                    int c0 = j[MODE] == JOGGED ? j[R0] + WallPlan.THICK : j[A0], c1 = j[MODE] == JOGGED ? j[R1] - WallPlan.THICK : j[A1];
                    if (a >= c0 && a <= c1) left = true;
                }
                if (left || open(w.fits[side].kind(a))) continue;
                int[] e = new int[7];
                for (int u = 0; u < WallPlan.THICK; u++) {
                    int[] q = WallPlan.offset(side, line + u, a);
                    e[2 * u] = c.getX() + q[0];
                    e[2 * u + 1] = c.getZ() + q[1];
                }
                e[6] = w.top(side, a);
                out.add(e);
            }
            for (int[] j : jogs) {
                if (j[MODE] != JOGGED) continue;
                int top = j[GROUND] + w.height, d = j[D];
                for (int a = j[R0]; a <= j[R1]; a++) {
                    int[] e = new int[7];
                    for (int u = 0; u < WallPlan.THICK; u++) {
                        int[] q = WallPlan.offset(side, line + d + u, a);
                        e[2 * u] = c.getX() + q[0];
                        e[2 * u + 1] = c.getZ() + q[1];
                    }
                    e[6] = top;
                    out.add(e);
                }
                int o0 = d > 0 ? line + WallPlan.THICK : line + d + WallPlan.THICK, o1 = d > 0 ? line + d - 1 : line - 1;
                for (int o = o0; o <= o1; o++) {
                    for (int end : new int[]{ j[R0], j[R1] - WallPlan.THICK + 1 }) {
                        int[] e = new int[7];
                        for (int k = 0; k < WallPlan.THICK; k++) {
                            int[] q = WallPlan.offset(side, o, end + k);
                            e[2 * k] = c.getX() + q[0];
                            e[2 * k + 1] = c.getZ() + q[1];
                        }
                        e[6] = top;
                        out.add(e);
                    }
                }
            }
        }
        return out;
    }

    /** Tests: the wall's ways through, {side, across, gate 1/0, floor} each. */
    public static List<int[]> openingsForTests(UUID id) {
        State st = STATES.get(id);
        List<int[]> out = new ArrayList<>();
        if (st != null) for (Opening o : st.openings) out.add(new int[]{ o.side(), o.across(), o.gate() ? 1 : 0, o.floor() });
        return out;
    }

    /** Tests: shut (or open) the gates now, as at dusk (or in the morning). */
    public static void shutForTests(ServerLevel level, UUID id, boolean shut) {
        State st = STATES.get(id);
        if (st == null) return;
        shutGates(level, st, shut);
        st.shut = shut;
    }

    /** Tests: the natural ground of a column (the first air over it), through the wall's own stone; MIN_VALUE in
     *  water or a hole. */
    public static int naturalForTests(ServerLevel level, int x, int z, int aroundY) {
        return ground(level, x, z, aroundY, true);
    }

    /** Tests: is this block the wall's own (its stone in any age, or one of its fittings)? */
    public static boolean wallBlockForTests(BlockState st) {
        return mine(st);
    }

    /**
     * Tests: an old save's wall, as it was fitted before the caps: this side's fit kept as it was before them (the
     * walkway's ground raised by {@code by} over these columns) and its stone laid that high, the fit to be made again.
     */
    public static void uncapForTests(ServerLevel level, Villages.Village v, int side, int a0, int a1, int by) {
        State st = STATES.get(v.id());
        if (st == null || st.wall == null) return;
        Wall w = st.wall;
        Fit f = w.fits[side];
        int[] g = f.ground().clone();
        for (int a = a0; a <= a1; a++) if (a - f.lo() >= 0 && a - f.lo() < g.length) g[a - f.lo()] += by;
        String key = fitKey(w.sides, side);
        Fit old = new Fit(f.lo(), g, f.kind(), f.floor(), g, f.was(), f.jogs());
        Ledger.note(v.id(), UNCAPPED_FIT + key.substring(FIT.length()), old.encode());
        Ledger.forget(v.id(), key);
        int line = w.sides.of(side);
        Block stone = PALETTES.get(Math.max(1, w.tier)).body();
        for (int a = a0; a <= a1; a++) {
            for (int u = 0; u < WallPlan.THICK; u++) {
                int[] q = WallPlan.offset(side, line + u, a);
                int x = w.heart.getX() + q[0], z = w.heart.getZ() + q[1];
                for (int y = w.top(side, a) - 1; y < w.top(side, a) + by; y++) level.setBlock(new BlockPos(x, y, z), stone.defaultBlockState(), 2 | 16);
            }
        }
        st.wall = null;
        st.surveyed = -100000L;
    }

    /** Tests: a column's kind as the wall is fitted ({WALL 0, OPENING 2, WATER 3, BUILT 4, SPAN 5, CLIFF 6, GULF 7}),
     *  -1 if not known. */
    public static int kindForTests(UUID id, int side, int across) {
        State st = STATES.get(id);
        return st == null || st.wall == null ? -1 : st.wall.fits[side].kind(across);
    }

    /** Tests: the wall as worked out now (null while its ground is not loaded). */
    @Nullable
    public static WallPlan.Sides plannedForTests(ServerLevel level, Villages.Village v) {
        State st = STATES.computeIfAbsent(v.id(), k -> new State());
        st.surveyed = -100000L;
        work(level, v, st, FREE, 0);
        return st.sides;
    }

    /** Tests: {laid, total, blocked} at the last look. */
    public static int[] countsForTests(UUID id) {
        State st = STATES.get(id);
        return st == null ? new int[3] : new int[]{ st.laid, st.total, st.blocked };
    }

    /** Tests: the gates' and posterns' doors. */
    public static List<BlockPos> doorsForTests(UUID id) {
        State st = STATES.get(id);
        return st == null ? List.of() : List.copyOf(st.doors);
    }

    /** Tests: the walkway's level at a column of a side. */
    public static int topForTests(UUID id, int side, int across) {
        State st = STATES.get(id);
        return st == null || st.wall == null ? Integer.MIN_VALUE : st.wall.top(side, across);
    }

    /** Tests: a batch of the works now, as a hand would lay it. */
    public static int workForTests(ServerLevel level, Villages.Village v) {
        State st = STATES.computeIfAbsent(v.id(), k -> new State());
        st.lastWork = -100000L;
        return work(level, v, st, HAND, BATCH);
    }
}
