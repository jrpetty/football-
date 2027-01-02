package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * The streets of the town plan (village/TownPlan), made real a little at a time:
 * <ul>
 * <li>the streets of the built-up part of the town are worn into paths, the way
 *     feet wear them;</li>
 * <li>from the Stone Age the square is paved, with stone out of the stores, and
 *     from the Iron Age the avenues are cobbled and lit: a post with a lamp on it
 *     every few blocks along the avenues and the ring street, out of the stores'
 *     logs and torches.</li>
 * </ul>
 * A few dozen blocks a visit, so a town's streets come in over the days.
 */
public final class TownWork {

    private TownWork() {}

    private static final Map<UUID, Long> LAST = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> CURSOR = new ConcurrentHashMap<>();
    private static final Map<Integer, List<int[]>> CELLS = new ConcurrentHashMap<>();
    private static final long EVERY = 300L;
    private static final int LAMP_EVERY = 6;

    /** One of the round's jobs. */
    interface Look { void at(ServerLevel level, Villages.Village v); }

    /**
     * [round445] The town's round of its works, in the order it is gone through: a few of them at each beat, so that the whole of it is
     * gone through once in fifteen seconds. All on the one tick, it stopped a city's server for a sixth of a second four times a minute.
     */
    private static final List<Look> ROUND = round();

    private static List<Look> round() {
        List<Look> r = new ArrayList<>(List.of(
            TownWork::golem,
            Weather::rods,                          // [wf] a lightning rod on each tall roof, of the stores' copper
            DoorWays::tick,                         // a way in a folk can walk at every door
            Restore::tick,                          // [integrity] the buildings looked over and mended to their drawings
            MineSafety::tick,                       // [mine-safety] the mine's stair heads fenced, the sign up
            TownDigs::tick));                       // [mine7] old stairs in the town filled in; the mine's portals and its path
        // [lag434] One look round the stores for the whole of each: a house's new roof asked after them for every block of it.
        for (Look l : TownLook.ROUND) r.add((level, v) -> {   // [batchE] the trees, benches, allotments, orchard, mill, bakery and inn
            if (TownLook.quiet(level, v)) ZoneChests.keeping(() -> { l.at(level, v); return null; });
        });
        r.add(CityWater::sweep);                    // [city9] no water left running off a building over the town's ground
        r.add(Store::tick);                         // [econ-store] the shop's staff, its stock book and its deliveries
        r.add((level, v) -> ZoneChests.keeping(() -> { WorkTools.rounds(level, v); return null; }));   // [workitems] the milestones, the window boxes, the thatch, the shop's book
        r.add((level, v) -> StoreRoom.ahead(level, v.id()));   // [econ32] room in the stores made before they are full
        r.add((level, v) -> streets(level, v, level.getGameTime()));
        return List.copyOf(r);
    }

    /** How far through its round each town is (the next of its jobs; none: it is done). */
    private static final Map<UUID, Integer> AT = new ConcurrentHashMap<>();
    /** The round is gone through in this much of its fifteen seconds. */
    private static final long SPREAD = 260L;

    /** One visit's work on a village's streets: the next of its round, a round every fifteen seconds. */
    public static void tick(ServerLevel level, Villages.Village v) {
        long now = level.getGameTime();
        UUID id = v.id();
        long began = LAST.getOrDefault(id, -100000L);
        if (now - began >= EVERY || now < began) {
            LAST.put(id, began = now);
            AT.put(id, 0);
        }
        Integer at = AT.get(id);
        if (at == null) return;
        // [city26] The town's works on its ground (the ways in at its doors, its digs, its streets, its trees) wait for the
        // founding to finish making that ground: a big founding on a hillside takes minutes, and work done on a column
        // before the levelling reached it was cut away or buried, or left the column off its terrace.
        if (Founding.settling(level, v.centre(), 16)) return;
        // As far through it as the time gone by, and one more; the whole of it at once where the towns' beats are not kept (the game tests).
        int till = FolkLod.scaling(level) ? (int) Math.min(ROUND.size(), 1 + ROUND.size() * (now - began) / SPREAD) : ROUND.size();
        for (int i = at; i < till; i++) {
            AT.put(id, i + 1);
            ROUND.get(i).at(level, v);
        }
        if (till >= ROUND.size()) AT.remove(id);
    }

    /** [city9] The streets' own round, every three seconds (its hand walks on as it lays): the town's other works keep
     *  their quarter of a minute. A town's streets at one round in fifteen seconds took a day to pave its square. */
    private static final Map<UUID, Long> PAVED = new ConcurrentHashMap<>();
    private static final long PAVE_EVERY = 60L;

    public static void paving(ServerLevel level, Villages.Village v) {
        long now = level.getGameTime();
        if (now - PAVED.getOrDefault(v.id(), -100000L) < PAVE_EVERY && now >= PAVED.getOrDefault(v.id(), 0L)) return;
        Restore.between(level, v);                                             // [hands468] the menders' next few blocks, where a hand stands at them
        if (Villages.headcount(v.id()) < TownJobs.SETTLED) return;          // a young town: its trades first, its streets on the full round
        streets(level, v, now);
        CityCrossings.work(level, v, now);                                     // [fixes14] its streets carried over the water
        Trodden.plan(level, v, now);                                           // [worn450] the ways in to the houses past the streets, for feet to wear
        if (Founding.settling(level, v.centre(), 16)) return;
        BankFace.tick(level, v, now);                                          // [face90] the bank under the square faced with stone
        EdgeRails.tick(level, v, now);                                         // [edge96] a rail along a deep drop by its houses and paths
        Overhangs.tick(level, v, now);                                         // [hang427] made ground left hanging in the air, taken down
    }

    /** [hang427] Tests: the town walked over whole for ground left hanging, then so many visits of the hand taking it down. */
    public static String hangingForTests(ServerLevel level, Villages.Village v, int visits) {
        Eyesores.walkNow(level, v);
        CityStreets.beginRound();
        for (int k = 0; k < visits; k++) Overhangs.tick(level, v, level.getGameTime());
        return Overhangs.state(v.id());
    }

    /** Tests: the edges of the town's drops railed, so many visits. */
    public static String railsForTests(ServerLevel level, Villages.Village v, int visits) {
        return EdgeRails.nowForTests(level, v, visits);
    }

    /** Tests: the square's bank looked over now, and so many visits of its mason. */
    public static String faceForTests(ServerLevel level, Villages.Village v, int visits) {
        return BankFace.nowForTests(level, v, visits);
    }

    /** [street421] Tests: so many hands at the streets' slopes beside the first (-1: as the town has it); what those have done since the last call. */
    public static int gradeHandsForTests(int beside) {
        StreetGrades.besideForTests = beside;
        int done = StreetGrades.movedBeside;
        StreetGrades.movedBeside = 0;
        return done;
    }

    /** Tests: the streets' slopes looked at now, and so many visits of the work of them. */
    public static String gradesForTests(ServerLevel level, Villages.Village v, int visits) {
        int reach = Villages.townReach(v.id());
        StreetGrades.nowForTests(level, v, cellsWithin(v, reach), reach, visits);
        return StreetGrades.state(v.id());
    }

    /** Tests: one round of the streets now. */
    public static void pavingForTests(ServerLevel level, Villages.Village v) {
        streets(level, v, level.getGameTime());
    }

    private static void streets(ServerLevel level, Villages.Village v, long now) {
        UUID id = v.id();
        PAVED.put(id, now);
        if (Founding.settling(level, v.centre(), 16)) return;   // [city26] the streets are laid once the founding has made the ground
        int reach = Villages.townReach(id);
        List<int[]> cells = cellsWithin(v, reach);
        if (cells.isEmpty()) return;
        Villages.Age age = Villages.ageOf(id);
        int cursor = CURSOR.getOrDefault(id, 0);
        int done = 0;
        // A town sitting on a mountain of cobblestone paves its streets faster.
        int budget = 24;
        CityStreets.beginRound();                   // [city9] the stores counted once a round
        // [grades85] A slope to walk up. [steps90] Of a morning before the paving, and after it of an afternoon: the paving waited on the
        // slopes, a town on a hill was never done with them, and its streets stayed worn earth (Foxford, day 59: "laid 0").
        StreetGrades.lookOver(level, v, cells, reach, now);
        boolean slopes = Math.floorMod(level.getDayTime(), 24000L) < 6000L;
        if (slopes && StreetGrades.work(level, v, now)) return;
        if (MineWay.shortOf(id, now)) return;          // [way85] the stone for the bridge to the mine first
        // [square479] The square before the far lanes: twice a day, with a dozen cells of it to be laid and the paving for them, the round goes back to
        // it. (A town's streets are thousands of cells, and it came by once in days: half a square stood in bare earth with the cobbles spent out at the edge.)
        long part = Math.floorDiv(level.getDayTime(), 3000L);
        if (!slopes && !part(id, part, now) && CityStreets.squareNow(level, v)[7] >= 12) {
            SQUARE_SEEN.put(id, new long[]{ part, now });
            for (int i = 0; i < cells.size(); i++) if (TownPlan.isSquare(cells.get(i)[0], cells.get(i)[1])) { cursor = i; break; }
        }
        boolean waits = false;
        for (int looked = 0; looked < 400 && done < budget; looked++) {
            int[] c = cells.get(Math.floorMod(cursor, cells.size()));
            int r = work(level, v, c[0], c[1], age);
            // [city9] A hand on its way: the work waits there, but not for ever. A cell no hand gets to (shut in, up a bank)
            // held up every street of a town of ninety for days; after a minute it is passed over till the next time round.
            if (r < 0 && !CityStreets.givenUp(id, cursor, now)) { waits = true; break; }
            if (r >= 0) CityStreets.reached(id);
            cursor++;
            if (r > 0) done++;
        }
        CURSOR.put(id, cursor);
        if (!slopes && done == 0 && !waits) StreetGrades.work(level, v, now);           // [steps90] nothing to pave just here
    }

    /** The part of the day a town's paving last went back to its square, and when it last looked whether to. */
    private static final Map<UUID, long[]> SQUARE_SEEN = new ConcurrentHashMap<>();

    /** [square479] Gone back to already in this part of the day, or looked at a moment ago? (With nothing for it at the first look, it is asked again: the
     *  stores fill and the day's money comes in.) */
    private static boolean part(UUID id, long part, long now) {
        long[] was = SQUARE_SEEN.get(id);
        if (was != null && (was[0] == part || now >= was[1] && now - was[1] < 400L)) return true;
        SQUARE_SEEN.put(id, new long[]{ -1L, now });
        return false;
    }

    /** Every square, street and avenue cell of the plan within this reach, nearest first. */
    @SuppressWarnings("unchecked")
    private static List<int[]> cellsWithin(Villages.Village v, int reach) {
        com.jrpetty.mcassistant.village.TownLayout plan = Layouts.of(v);
        if (!plan.bent()) return cellsWithin(reach);
        // [layout409] What is the old grid's of it as before, then its own streets, each from one end to the other.
        return (List<int[]>) plan.kept.computeIfAbsent("cells" + reach, k -> {
            List<int[]> out = new ArrayList<>();
            for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) {
                boolean avenue = Math.abs(x) <= TownPlan.AVENUE || Math.abs(z) <= TownPlan.AVENUE;
                if (TownPlan.isSquare(x, z) || (plan.old(x, z) || avenue) && plan.isStreet(x, z)) out.add(new int[]{ x, z });
            }
            CityStreets.order(out);
            out.addAll(plan.paving(reach));
            return out;
        });
    }

    private static List<int[]> cellsWithin(int reach) {
        return CELLS.computeIfAbsent(reach, r -> {
            List<int[]> out = new ArrayList<>();
            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z++) {
                    boolean square = TownPlan.isSquare(x, z);                          // [square78] its middle too, once the camp is up (work)
                    if (square || TownPlan.isStreet(x, z)) out.add(new int[]{ x, z });
                }
            }
            CityStreets.order(out);                // [city9] in walking order: the square, the avenues, the ring, the lanes
            return out;
        });
    }

    /** [grades85] Is this street place one the town lays: an avenue, the ring, or a side street it has come to? */
    static boolean laidFor(Villages.Village v, int dx, int dz, long now) {
        return Math.abs(dx) <= TownPlan.AVENUE || Math.abs(dz) <= TownPlan.AVENUE || ring(dx, dz) || CityPlan.served(v, dx, dz, now);
    }

    /** Wear, pave or light one cell, by hand (TownJobs). 1 if it changed, 0 if nothing to do, -1 if it waits for a hand. */
    private static int work(ServerLevel level, Villages.Village v, int dx, int dz, Villages.Age age) {
        int x = v.centre().getX() + dx, z = v.centre().getZ() + dz;
        if (!Arrived.here(level, x >> 4, z >> 4)) return 0;
        // The streets stop at the farmland: the town grows round its fields, never through them.
        if (Villages.onFarmland(v.id(), dx, dz, 0, 0)) return 0;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos top = new BlockPos(x, y - 1, z);
        BlockState ground = level.getBlockState(top);
        BlockState above = level.getBlockState(top.above());
        // Not up a hill or down a hole from the heart: those are somebody's to sort out by hand.
        // [city26] Unless the town walks there along its streets (a hill town's terraces, a street up from the square).
        if (Math.abs(top.getY() + 1 - v.centre().getY()) > 10 && !CityPlan.net(level, v).has(dx, dz)) return 0;
        boolean square = TownPlan.isSquare(dx, dz);
        if (square && CityGreen.bed(dx, dz)) return 0;                     // [city9] the square's greens are turf, not paving
        // [square78] The camp's own ground, round the heart, is left as it is in the Wood Age; paved with the rest from the Stone Age
        // (it was left bare for good, a ring of worn earth in the middle of the paving).
        if (square && age == Villages.Age.WOOD && Math.max(Math.abs(dx), Math.abs(dz)) <= 4) return 0;
        boolean avenue = !square && (Math.abs(dx) <= TownPlan.AVENUE || Math.abs(dz) <= TownPlan.AVENUE
            || ring(dx, dz));
        // [city9] A side street is laid as the town comes to it: within a block of a building standing or going up (CityPlan),
        // not as a grid of paths out over the empty meadow. The avenues and the ring street are the town's from the first.
        if (!square && !avenue && !CityPlan.served(v, dx, dz, level.getGameTime())) return 0;
        if (!square && StreetGrades.waits(v.id(), dx, dz, top.getY())) return 0;      // [grades85] its slope first; and none up a cliff
        boolean stoneAge = age.ordinal() >= Villages.Age.STONE.ordinal();
        boolean ironAge = age.ordinal() >= Villages.Age.IRON.ordinal();
        // [layout409] A lamp's own top is no ground for another (a lantern is solid, and lamp went up on lamp each time the hand
        // came round). One that stands on another is taken down again, its pieces back to the stores.
        if (avenue && lampSpot(dx, dz) && lampTop(level, top)) return lampOffLamp(level, v, top);
        // A lamp post along the avenues and round the ring street.
        if (ironAge && avenue && lampSpot(dx, dz) && above.isAir() && ground.isSolid()
                && !ground.is(net.minecraft.tags.BlockTags.FENCES)                       // [roles-a] never a lamp on a lamp's post
                && !level.getBlockState(top.above(2)).isSolid()) {
            // The light first: no light, no post (and no logs spent on one). A lantern if the smith has
            // made one (or left the nuggets for one), a torch if not (Masonry).
            // [nether] In the Nether Age, glowstone from the runners' dust where the stores have it (NetherHome.lampLight).
            if (!Masonry.canLight(level, v) && !NetherHome.canLamp(level, v)) return 0;
            if (!TownBlocks.mayAll(level, v, TownBlocks.Why.LAMP, top.above(), top.above(2), top.above(3))) return 0;   // [integrity]
            if (!TownJobs.atWork(level, v, "paving", top.above(), "putting up a lamp post")) return -1;   // [city9] the hand laying the street
            net.minecraft.world.level.block.Block light = NetherHome.lampLight(level, v);
            if (light == null) light = Masonry.light(level, v);
            if (light == null) return 0;
            Architecture.Post styled = Architecture.lampPost(level, v);    // [culture2] the town's own posts: dark oak, rough stone, birch...
            net.minecraft.world.level.block.Block post = styled != null && take(level, v, styled.pay(), styled.cost())
                ? styled.block() : null;
            if (post == null && !take(level, v, s -> s.is(net.minecraft.tags.ItemTags.LOGS), 2)) {
                if (light == Blocks.GLOWSTONE) give(level, v, new ItemStack(Items.GLOWSTONE));   // [nether] the runners' glowstone back to the stores
                else Masonry.unlight(level, v, light);
                return 0;
            }
            if (post == null) post = TownWood.local(level, v, Blocks.SPRUCE_FENCE.defaultBlockState()).getBlock();   // [wood91] of the logs it was paid in: a birch town's stood in spruce
            level.setBlockAndUpdate(top.above(), post.defaultBlockState());
            level.setBlockAndUpdate(top.above(2), post.defaultBlockState());
            level.setBlockAndUpdate(top.above(3), light.defaultBlockState());
            return 1;
        }
        // Before the Iron Age's lamp posts: a torch on a fence post at the same spots, from the
        // first days, so the streets are not dark enough for monsters to come up in the middle
        // of the town ("clear 3 zombies from the fields" was on every board). A torch is made
        // here from the stores' coal and a stick's worth of wood if there is none put by.
        if (!ironAge && avenue && lampSpot(dx, dz) && above.isAir() && ground.isSolid()
                && !ground.is(net.minecraft.tags.BlockTags.FENCES)                       // [roles-a] a post doused for the day (Lamplighter)
                && !level.getBlockState(top.above(2)).isSolid()) {
            if (Market.stock(level, v.id(), s -> s.is(Items.TORCH) || s.is(Items.COAL) || s.is(Items.CHARCOAL)) == 0) return 0;
            if (!TownBlocks.mayAll(level, v, TownBlocks.Why.LAMP, top.above(), top.above(2))) return 0;              // [integrity]
            if (!TownJobs.atWork(level, v, "paving", top.above(), "putting up a street light")) return -1;   // [city9]
            if (!take(level, v, s -> s.is(Items.TORCH), 1)) {
                if (!take(level, v, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL), 1)) return 0;
                if (!take(level, v, s -> s.is(net.minecraft.tags.ItemTags.PLANKS), 1)
                        && !take(level, v, s -> s.is(net.minecraft.tags.ItemTags.LOGS), 1)) {
                    give(level, v, new ItemStack(Items.COAL));
                    return 0;
                }
                give(level, v, new ItemStack(Items.TORCH, 3));               // four made, one used
            }
            if (!take(level, v, s -> s.is(net.minecraft.tags.ItemTags.PLANKS), 1)
                    && !take(level, v, s -> s.is(net.minecraft.tags.ItemTags.LOGS), 1)) {
                give(level, v, new ItemStack(Items.TORCH));
                return 0;
            }
            level.setBlockAndUpdate(top.above(), TownWood.local(level, v, Blocks.OAK_FENCE.defaultBlockState()));
            level.setBlockAndUpdate(top.above(2), Blocks.TORCH.defaultBlockState());
            return 1;
        }
        // [city9] Worn or paved in what the age lays (a path, gravel, cobbles, stone bricks), never at the builders' cost (CityStreets).
        return CityStreets.pave(level, v, top, ground, above, square, avenue, age);
    }

    /**
     * From the Iron Age a village keeps an iron golem, as a vanilla village does: one made the day
     * the age comes, and another a few days after one is lost. It walks the town and fights what
     * comes into it; the folk are no monsters to it.
     * [golems] Built as a player builds one: four blocks of the stores' iron stood in a T by the square and a
     * carved pumpkin set on top, and the game's own check stands it up (Golems.raiseForTown). Once the town keeps
     * a golem keeper (or wants one), its golems are the keeper's work, and the town leaves them to it.
     */
    static boolean golem(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        if (Villages.ageOf(id).ordinal() < Villages.Age.IRON.ordinal()) return false;
        if (Golems.keeps(id) || Golems.wanted(id)) return false;          // [golems] the keeper's (Golems)
        BlockPos c = v.centre();
        if (!Arrived.at(level, c)) return false;
        net.minecraft.world.phys.AABB town = new net.minecraft.world.phys.AABB(c).inflate(64, 24, 64);
        if (!level.getEntitiesOfClass(net.minecraft.world.entity.animal.IronGolem.class, town,
                net.minecraft.world.entity.LivingEntity::isAlive).isEmpty()) return false;
        long day = level.getDayTime() / 24000L;
        String last = com.jrpetty.mcassistant.village.Ledger.note(id, "golem");
        if (last != null) {
            try {
                if (day - Long.parseLong(last) < Ethos.golemGap(id, 3)) return false;   // a new one takes a few days ([identity] a martial town sooner)
            } catch (NumberFormatException ignored) { }
        }
        // A golem is made, not conjured: four blocks of iron (thirty-six ingots will do, nine to a block) and a
        // pumpkin out of the stores, carved (or carved on the spot with the stores' shears), and some iron left
        // over for the age.
        boolean blocks = Market.stock(level, id, s -> s.is(Items.IRON_BLOCK)) >= 4;
        boolean ingots = Market.stock(level, id, s -> s.is(Items.IRON_INGOT)) >= 36 + 16;
        if (!blocks && !ingots) return false;
        net.minecraft.world.entity.animal.IronGolem g = Golems.raiseForTown(level, v);   // [golems] the T and the pumpkin
        if (g == null) return false;
        com.jrpetty.mcassistant.village.Ledger.note(id, "golem", Long.toString(day));
        Villages.tell(id, day, last == null ? "an iron golem was raised to keep the town" : "a new iron golem was raised in place of the one lost");
        return true;
    }

    private static boolean ring(int dx, int dz) {
        int u = Math.max(Math.abs(dx), Math.abs(dz));
        return u >= TownPlan.RING && u < TownPlan.RING + TownPlan.STREET;
    }

    private static boolean light(BlockState s) {
        return s.is(Blocks.LANTERN) || s.is(Blocks.SOUL_LANTERN) || s.is(Blocks.GLOWSTONE) || s.is(Blocks.SEA_LANTERN);
    }

    private static boolean post(BlockState s) {
        return s.is(net.minecraft.tags.BlockTags.FENCES) || s.is(net.minecraft.tags.BlockTags.WALLS);
    }

    /** Is the top of this column a lamp's: its light, on its post; or its post, the light on it a torch or out for the day? */
    static boolean lampTop(ServerLevel level, BlockPos top) {
        BlockState s = level.getBlockState(top);
        return light(s) ? post(level.getBlockState(top.below())) : post(s) && light(level.getBlockState(top.below(2)));
    }

    /** The lamp on the top of this column taken off the one it stands on. 1 when it is, 0 if it stands on the ground as it should, -1 if it waits for a hand. */
    private static int lampOffLamp(ServerLevel level, Villages.Village v, BlockPos top) {
        BlockPos high = light(level.getBlockState(top)) ? top : top.above(), low = high.below(2);
        if (!post(level.getBlockState(low)) || !post(level.getBlockState(high.below())) || !light(level.getBlockState(low.below()))) return 0;
        if (!TownBlocks.mayAll(level, v, TownBlocks.Why.LAMP, high, high.below(), low)) return 0;
        if (!TownJobs.atWork(level, v, "paving", low, "taking a lamp down off another")) return -1;
        for (BlockPos p : new BlockPos[]{ high, high.below(), low }) {
            BlockState was = level.getBlockState(p);
            if (was.isAir()) continue;
            level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
            give(level, v, Mint.make(Mint.Reason.HARVEST, new ItemStack(was.getBlock())));
        }
        return 1;
    }

    /** Lamps stand at the street's edge, every few blocks along it. [redstone] Not private: the redstone engineer
     *  puts his daylight lamps where the street lamps stand. */
    static boolean lampSpot(int dx, int dz) {
        int ax = Math.abs(dx), az = Math.abs(dz);
        if (ax == TownPlan.AVENUE && az > TownPlan.RING + TownPlan.STREET && az % LAMP_EVERY == 0) return true;
        if (az == TownPlan.AVENUE && ax > TownPlan.RING + TownPlan.STREET && ax % LAMP_EVERY == 0) return true;
        int outer = TownPlan.RING + TownPlan.STREET - 1;
        if (ax == outer && az <= outer && az > TownPlan.AVENUE + 1 && az % LAMP_EVERY == 0) return true;
        return az == outer && ax <= outer && ax > TownPlan.AVENUE + 1 && ax % LAMP_EVERY == 0;
    }

    /** Ground feet wear into a path: grass and bare earth. */
    static boolean earth(BlockState st) {
        return st.is(Blocks.GRASS_BLOCK) || st.is(Blocks.DIRT) || st.is(Blocks.COARSE_DIRT) || st.is(Blocks.PODZOL)
            || st.is(Blocks.MYCELIUM) || st.is(Blocks.ROOTED_DIRT);
    }

    /** Put a thing back in the village's stores: the Village Storehouse, else the chests with room —
     *  onto the part stacks of the same in all of them first, then empty slots (Stacking). */
    static void give(ServerLevel level, Villages.Village v, ItemStack stack) {
        if (stack.isEmpty()) return;
        TownJobs.putBack(level, v.id());                                      // [idle417]
        com.jrpetty.mcassistant.block.StorehouseBlockEntity store = Storehouses.storeFor(level, v.id());
        List<net.minecraft.world.Container> boxes = new ArrayList<>();
        if (store != null) {
            // The storehouse first, and the stores round it: never a chest out on somebody's plot.
            boxes.add(store);
            for (BlockPos p : Villages.storeChests(level, v.id())) {
                if (level.getBlockEntity(p) instanceof net.minecraft.world.Container c && c != store) boxes.add(c);
            }
        } else {
            java.util.Set<Long> inUse = VillageFolkEntity.chestsInUse(v.id());
            boolean before = ZoneChests.askAs(true);
            try {
                // [stores434] The stores' own chests first, and never a household's: before a town had its storehouse, the stone off its
                // wall went into whichever chest came first on the map, somebody's bedroom as often as not, and was the town's no more.
                java.util.Set<Long> own = new java.util.HashSet<>();
                for (BlockPos p : Villages.storeChests(level, v.id())) {
                    if (level.getBlockEntity(p) instanceof net.minecraft.world.Container c && own.add(p.asLong())) boxes.add(c);
                }
                for (ZoneChests.Found f : ZoneChests.around(level, v.centre(), Villages.storesRadius(v.id()), 32)) {
                    if (!f.stillThere() || !ZoneChests.isStashable(f)) continue;
                    if (inUse.contains(f.pos().asLong()) || own.contains(f.pos().asLong())) continue;   // a worker's own, not the stores'
                    if (Homes.inAHome(v.id(), f.pos())) continue;
                    boxes.add(f.container());
                }
            } finally {
                ZoneChests.askAs(before);
            }
        }
        int[] took = new int[boxes.size()];
        ItemStack left = Stacking.insert(boxes, stack, took);
        if (store != null && took[0] > 0) Storekeeping.bookIn(level, v.id(), null, stack, took[0], false);
        if (stack.getCount() > left.getCount()) MarketMaker.given(level, v.id(), stack, stack.getCount() - left.getCount());   // [econ-1a] into the market's stock
        stack.setCount(left.getCount());
    }

    /** [organic] One of this thing for the town's works: out of its stores, else made at the bench of the stores' makings
     *  (Bench), then taken. False (nothing taken, nothing laid) if neither. */
    public static boolean makeOrTake(ServerLevel level, Villages.Village v, net.minecraft.world.item.Item item) {
        String key = v.id() + "|" + net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(item);
        Long tried = NOT_MADE.get(key);
        long now = level.getGameTime();
        if (tried != null && now >= tried && now - tried < 100L) return false;
        if (take(level, v, s -> s.is(item) && s.isComponentsPatchEmpty(), 1)) return true;
        Bench.Hand hand = Bench.handOf(level, v, null, "workshop");
        Bench.Plan plan = Bench.plan(level, v, item, 1, hand);
        if (!plan.ok() || Bench.make(level, v, plan, null, hand).isEmpty()) {
            NOT_MADE.put(key, now);
            return false;
        }
        return take(level, v, s -> s.is(item) && s.isComponentsPatchEmpty(), 1);
    }

    /** [vote443] When a thing was last asked for that the town had not, nor the makings of: not looked for again for five seconds. (A city with no
     *  paper had every voter of polling day ask for a ballot box over and over, a tenth of a second of the game each.) */
    private static final java.util.Map<String, Long> NOT_MADE = new java.util.concurrent.ConcurrentHashMap<>();

    static void forgetNotMade() { NOT_MADE.clear(); }

    /** [organic] The same, for code outside this package (a builder's goal): so many of a thing out of the town's stores,
     *  all or nothing. */
    public static boolean takeFromTown(ServerLevel level, UUID village, Predicate<ItemStack> what, int n) {
        Villages.Village v = Villages.get(village);
        return v != null && take(level, v, what, n);
    }

    /** Take so many of a thing out of the village's stores; all or nothing. [shops-homes] A maker at its work takes
     *  out of its own workshop chest first (WorkStock), and only the rest out of the stores. */
    static boolean take(ServerLevel level, Villages.Village v, Predicate<ItemStack> what, int n) {
        return take(level, v, what, n, true);
    }

    /**
     * The same; {@code reserve} false for the one draw the smelters' coal is not kept back from: the lighthouse's coal of a
     * night (a ship's safety before the smithy's work, and a single coal).
     */
    static boolean take(ServerLevel level, Villages.Village v, Predicate<ItemStack> what, int n, boolean reserve) {
        boolean got = taken(level, v, what, n, reserve);
        TownJobs.asked(level, v.id(), got);                                  // [idle417]
        return got;
    }

    private static boolean taken(ServerLevel level, Villages.Village v, Predicate<ItemStack> what, int n, boolean reserve) {
        // [harbour5] What is kept in the stores for a ship's deal is not the town's to spend: only what is over it may be taken.
        if (Voyages.reserved(v.id(), what) > 0 && Market.stock(level, v.id(), what) < n) return false;
        if (TownLod.away(v.id())) return TownLod.take(v.id(), what, n);      // [scale] out of a sleeping town's kept stores
        if (reserve && Fuel.drawsCoal(what) && Fuel.keptForSmelting(level, v.id())) return false;   // [growth24] the smelters' coal kept back
        // [econ8] A barter town's gold is the mint's while its reserve is short of its mark: a soak's town put its few bars
        // into its lighthouse's lamp and its market's tills, and its reserve stood at nought of its mark for days.
        if (reserve && what.test(new ItemStack(Items.GOLD_INGOT)) && TownMint.keepsGold(v.id())) return false;
        List<ItemStack> own = WorkStock.takeOwn(what, n);
        int got = 0;
        for (ItemStack s : own) got += s.getCount();
        if (got >= n) {
            MarketMaker.fromWorkshop(level, v.id(), own);                       // [econ-1a] a town's workshop's delivered stock
            return true;
        }
        if (takeFromStores(level, v, what, n - got)) {
            MarketMaker.fromWorkshop(level, v.id(), own);                       // [econ-1a]
            return true;
        }
        WorkStock.putBackOwn(own);
        return false;
    }

    /**
     * [bench477] Would the stores let the town's works have so many of it now, its small purse counted in? Asked before a hand is sent. (Greenveld had
     * planks for the bench a petition asked for, and no money that day to buy two: a hand walked out to the spot four times in two days, and stood there.)
     */
    static boolean would(ServerLevel level, Villages.Village v, Predicate<ItemStack> asked, int n) {
        if (TownLod.away(v.id())) return Market.stock(level, v.id(), asked) >= n;
        Predicate<ItemStack> what = st -> asked.test(st) && !Homes.isKeepsake(st);
        boolean before = ZoneChests.askAs(true);
        try {
            int have = 0;
            ItemStack first = ItemStack.EMPTY;
            for (ZoneChests.Found f : ZoneChests.around(level, v.centre(), Villages.storesRadius(v.id()), 32)) {
                if (!f.stillThere() || !ZoneChests.isStashable(f)) continue;
                net.minecraft.world.Container c = f.container();
                for (int i = 0; i < c.getContainerSize(); i++) {
                    ItemStack st = c.getItem(i);
                    if (st.isEmpty() || !what.test(st)) continue;
                    have += st.getCount();
                    if (first.isEmpty()) first = st;
                }
                if (have >= n) break;
            }
            if (have < n) return false;
            ItemStack one = first;
            return TownJobs.asSmall(() -> TownBudget.mayTake(level, v.id(), one, n)) >= n;
        } finally {
            ZoneChests.askAs(before);
        }
    }

    /** Take so many of a thing out of the stores proper; all or nothing. */
    private static boolean takeFromStores(ServerLevel level, Villages.Village v, Predicate<ItemStack> asked, int n) {
        Predicate<ItemStack> what = st -> asked.test(st) && !Homes.isKeepsake(st);   // [stores434] never a household's own, wherever its chest stands
        boolean before = ZoneChests.askAs(true);
        try {
            List<ZoneChests.Found> stores = ZoneChests.around(level, v.centre(), Villages.storesRadius(v.id()), 32);
            int have = 0;
            for (ZoneChests.Found f : stores) {
                if (!f.stillThere() || !ZoneChests.isStashable(f)) continue;
                net.minecraft.world.Container c = f.container();
                for (int i = 0; i < c.getContainerSize(); i++) {
                    ItemStack st = c.getItem(i);
                    if (!st.isEmpty() && what.test(st)) have += st.getCount();
                }
                if (have >= n) break;
            }
            if (have < n) return false;
            // [econ51] All or nothing, and a town in debt only what the works' day's allowance buys (TownBudget.mayTake).
            for (ZoneChests.Found f : stores) {
                if (!f.stillThere() || !ZoneChests.isStashable(f)) continue;
                net.minecraft.world.Container c = f.container();
                ItemStack first = ItemStack.EMPTY;
                for (int i = 0; i < c.getContainerSize() && first.isEmpty(); i++) if (!c.getItem(i).isEmpty() && what.test(c.getItem(i))) first = c.getItem(i);
                if (!first.isEmpty()) {
                    if (TownBudget.mayTake(level, v.id(), first, n) < n) return false;
                    break;
                }
            }
            int left = n;
            for (ZoneChests.Found f : stores) {
                if (left <= 0) break;
                if (!f.stillThere() || !ZoneChests.isStashable(f)) continue;
                net.minecraft.world.Container c = f.container();
                for (int i = 0; i < c.getContainerSize() && left > 0; i++) {
                    ItemStack st = c.getItem(i);
                    if (st.isEmpty() || !what.test(st)) continue;
                    int k = Math.min(left, st.getCount());
                    Economy.storesOut(v.id(), st, k);                           // a maker's work, item by item
                    if (OreFlow.metal(st) != null) OreFlow.out(v.id(), level.getDayTime() / 24000L, st, k, OreFlow.taker());   // [growth22]
                    ItemStack one = st.copyWithCount(1);                        // [supply] (booked once it is off the shelf: Bonded)
                    if (f.blockEntity() instanceof com.jrpetty.mcassistant.block.StorehouseBlockEntity) {
                        Storekeeping.bookOut(level, v.id(), null, st, k, null);   // the town's works, in its books
                    }
                    st.shrink(k);
                    if (st.isEmpty()) c.setItem(i, ItemStack.EMPTY);
                    Market.tallied(v.id(), one.getItem(), -k);                  // [lag442]
                    MarketMaker.taken(level, v.id(), one, k);                   // [econ-1a] bought of the market, by whoever's account it is
                    left -= k;
                }
                Arrived.changed(c);                                             // [wait461]
            }
            return true;
        } finally {
            ZoneChests.askAs(before);
        }
    }
}
