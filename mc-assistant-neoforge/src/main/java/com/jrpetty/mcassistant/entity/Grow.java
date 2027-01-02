package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.Showcase;
import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Houses that grow up with their village, so that an old village looks old.
 * <ul>
 * <li><b>Gardens and fences</b> (from the Stone Age): a fence round each house's plot with a
 *     gate to the street, and flowers either side of the path.</li>
 * <li><b>Wood, then stone, then brick.</b> In the Stone Age the timber walls are rebuilt in
 *     stone bricks; in the Iron Age, in brick, or in stone bricks while the smeltery is short of
 *     brick (Masonry). By the Diamond Age moss has got into the old footings, where the woodcutters
 *     have brought in the vines for it.</li>
 * <li><b>A second storey</b> (from the Iron Age), one house at a time, oldest first: the old
 *     roof comes off, a floor of bedrooms goes on (two more beds, a ladder up), and a new
 *     slate roof over it, with the chimney carried up. It wants all its makings out of the
 *     stores before it starts.</li>
 * </ul>
 * The village's builders do it a few blocks at a time, as town work, and out of the village's
 * stores: nothing goes in that the stores did not pay for, and what comes out goes back in.
 */
public final class Grow {

    private Grow() {}

    /** The materials of a house by its village's age. */
    static final Showcase.Palette STONE = new Showcase.Palette(Blocks.STONE_BRICKS, Blocks.SPRUCE_LOG, Blocks.DARK_OAK_STAIRS,
        Blocks.DARK_OAK_SLAB, Blocks.DARK_OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_DOOR, Blocks.SPRUCE_FENCE,
        Blocks.SPRUCE_FENCE_GATE, Blocks.RED_BED, Blocks.RED_CARPET);
    static final Showcase.Palette BRICK = new Showcase.Palette(Blocks.BRICKS, Blocks.DARK_OAK_LOG, Blocks.DEEPSLATE_TILE_STAIRS,
        Blocks.DEEPSLATE_TILE_SLAB, Blocks.DEEPSLATE_TILES, Blocks.OAK_PLANKS, Blocks.DARK_OAK_DOOR, Blocks.DARK_OAK_FENCE,
        Blocks.DARK_OAK_FENCE_GATE, Blocks.BLUE_BED, Blocks.BLUE_CARPET);

    private static final Block[] FLOWERS = { Blocks.POPPY, Blocks.DANDELION, Blocks.CORNFLOWER, Blocks.ALLIUM,
        Blocks.AZURE_BLUET, Blocks.OXEYE_DAISY, Blocks.PINK_TULIP };

    private static final Map<UUID, Long> LAST = new ConcurrentHashMap<>();
    /** When each house was last found with all its beds in (by its anchor). */
    private static final Map<Long, Long> FURNISHED = new ConcurrentHashMap<>();
    private static final Map<UUID, Set<Long>> GARDENED = new ConcurrentHashMap<>();
    private static final Map<UUID, Set<Long>> STARTED = new ConcurrentHashMap<>();
    /** How many times each layer of a rising storey has been laid (anchor:y). */
    private static final Map<String, Integer> TRIED = new ConcurrentHashMap<>();

    /** [beds431] When each town last had a bed made up. */
    private static final Map<UUID, Long> BEDDED = new ConcurrentHashMap<>();

    /** [bare486] The bare bedsteads of each town's homes, as last counted (the market's morning counts them). */
    private static final Map<UUID, Integer> BARE = new ConcurrentHashMap<>();

    /**
     * [bare486] The bedsteads of the town's houses, barracks and manors that stand bare and could be made up now, counted in the houses
     * themselves. The town reckoned its beds on paper at four a house, and a house with its second storey has six: a town of twelve raised
     * houses took itself for fully bedded with twenty-six bedsteads bare and fifteen folk with nowhere to sleep, and never sent for wool.
     */
    static int countBare(ServerLevel level, Villages.Village v) {
        int n = places(level, v, new java.util.TreeMap<>())[2];
        BARE.put(v.id(), n);
        return n;
    }

    /** [bare486] As last counted, less those made up since. */
    static int bareBeds(UUID village) { return BARE.getOrDefault(village, 0); }

    public static void resetForTests() {
        BARE.clear();
        PART.clear();
        LAST.clear();
        BEDDED.clear();
        FURNISHED.clear();
        GARDENED.clear();
        STARTED.clear();
        TRIED.clear();
    }

    public static Showcase.Palette palette(Villages.Age age) {
        return age.ordinal() >= Villages.Age.IRON.ordinal() ? BRICK : STONE;
    }

    /** [styles] As palette(age), in the town's theme ("house_brick", "house_stone"; these where it has none). */
    public static Showcase.Palette palette(@javax.annotation.Nullable UUID village, Villages.Age age) {
        boolean iron = age.ordinal() >= Villages.Age.IRON.ordinal();
        return Themes.palette(village, iron ? "house_brick" : "house_stone", palette(age));
    }

    /** Every quarter of a minute: a little more done to the village's houses. */
    public static void tick(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        long now = level.getGameTime();
        Laps laps = new Laps();
        HousingMarket.tick(level, v);                                // [vision27] a folk's own house going up: on its own clock (eight blocks every 5 s)
        laps.lap("own houses");
        TerraceRows.finish(level, v);                                // [house34] the terraces finished house by house, on the same clock
        laps.lap("terraces");
        Tents.goOn(level, v);                                        // [slope422] a hand out at the tents: on to the next
        laps.lap("tents");
        HomeMaking.goOn(level, v);                                   // [homes489] the homes' plans, a few at a visit
        laps.lap("homes' plans");
        if (now - LAST.getOrDefault(id, -100000L) >= 100L && now - BEDDED.getOrDefault(id, -100000L) < 400L) {
            furnish(level, v);                                       // [beds431] its hand in a house of bare bedsteads: on to the next bed
            laps.lap("the next bed");
        }
        // [lag447] In a big town the round is gone in three parts, a visit to each: all of it in one tick was a third of a second.
        int part = PART.getOrDefault(id, 0);
        if (part > 0) {
            PART.put(id, part == 1 ? 2 : 0);
            if (part == 1) building(level, v, laps);
            else orders(level, v, laps);
            laps.end(id);
            return;
        }
        if (now - LAST.getOrDefault(id, -100000L) < Ethos.growEvery(id, 300L)) { laps.end(id); return; }   // [identity] sooner in a forward-looking town
        LAST.put(id, now);
        Luxuries.candles(level, v);                                  // the households' candles, lit at dusk (Luxuries)
        laps.lap("candles");
        ShopsHomes.tick(level, v);                                   // [shops-homes] counters, needs, homes' and workshops' stores
        laps.lap("counters and stores");
        Dining.round(level, v);                                      // [dining] the staff, the crockery, the tables, the menu boards
        laps.lap("dining");
        if (FolkLod.scaling(level) && Villages.headcount(id) > 60) {
            PART.put(id, 1);
        } else {
            building(level, v, laps);
            orders(level, v, laps);
        }
        laps.end(id);
    }

    /** [lag447] The part of its round a big town goes next (0 the whole of it from the start). */
    private static final Map<UUID, Integer> PART = new ConcurrentHashMap<>();

    private static void building(ServerLevel level, Villages.Village v, Laps laps) {
        if (!furnish(level, v)) shelve(level, v);
        laps.lap("beds and shelves");
        work(level, v, Ethos.growBudget(v.id(), 24));                // [identity] and more at a time; less in a traditional one
        laps.lap("building");
    }

    private static void orders(ServerLevel level, Villages.Village v, Laps laps) {
        BuildOrders.tick(level, v);                                  // [orders17] the players' commissioned buildings going up
        laps.lap("players' orders");
        com.jrpetty.mcassistant.Guard.run("commissions", () -> Commissions.tick(level, v));   // [commissions] things made to order
        laps.lap("commissions");
    }

    /** [lag90] What each part of a town's houses' round took, into the log when the whole of it is long enough to be felt. */
    private static final class Laps {
        private final StringBuilder parts = new StringBuilder();
        private final long start = System.nanoTime();
        private long last = start;

        void lap(String what) {
            long t = System.nanoTime();
            if (t - last > 4_000_000L) parts.append(parts.isEmpty() ? "" : ", ").append(what).append(' ').append((t - last) / 1_000_000L);
            last = t;
        }

        void end(UUID village) {
            if (last - start > 25_000_000L) com.mojang.logging.LogUtils.getLogger().info("[MCA-SLOW] {}: its houses' round, {} ms: {}",
                Villages.name(village), (last - start) / 1_000_000L, parts);
        }
    }

    /**
     * A bookshelf into the library where its drawing has one and it stands without: from the stores,
     * or made there and then of six planks and three of the tailor's books (Crafts.tailor binds them
     * of the farmers' cane and the rancher's leather). A library went up with what books there were
     * that day, which was mostly none, and none came after. One shelf a turn. Returns whether one
     * was put up.
     */
    public static boolean shelve(ServerLevel level, Villages.Village v) {
        for (Ledger.Building b : Ledger.buildings(v.id())) {
            if (!b.structure().equals("library") || !Land.areaLoaded(level, b.anchor(), 9)) continue;
            List<BlockPos> empty = Crafts.emptyShelves(level, v, b);
            if (empty.isEmpty()) continue;
            boolean shelf = Market.stock(level, v.id(), s -> s.is(net.minecraft.world.item.Items.BOOKSHELF)) > 0;
            boolean makings = Market.stock(level, v.id(), s -> s.is(net.minecraft.world.item.Items.BOOK)) >= 3
                && Market.stock(level, v.id(), s -> s.is(ItemTags.PLANKS)) + 4 * Market.stock(level, v.id(), s -> s.is(ItemTags.LOGS)) >= 6;
            if (!shelf && !makings) return false;
            if (!TownJobs.atWork(level, v, "shelves", empty.get(0), "putting up a bookshelf in the library")) return false;
            if (!Crafts.take(level, v, s -> s.is(net.minecraft.world.item.Items.BOOKSHELF), 1)) {
                if (!Crafts.take(level, v, s -> s.is(net.minecraft.world.item.Items.BOOK), 3)) return false;
                if (!Crafts.usePlanks(level, v, 6)) {
                    Crafts.store(level, v, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOOK, 3));
                    return false;
                }
            }
            level.setBlock(empty.get(0), Blocks.BOOKSHELF.defaultBlockState(), 3);
            TownBlocks.traced(v, empty.get(0), TownBlocks.Why.REPAIR);                   // [integrity] the library's own shelf
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ beds

    /**
     * A bed into a house that stands without one: from the stores, or made there and then of
     * three wool and three planks out of them. A house got its beds only on the day it went up,
     * out of whatever wool the stores held that morning, and none ever came after — the long
     * game's village of forty-eight had homes for thirty-six and four beds. One bed a turn.
     * Returns whether one was put in.
     */
    public static boolean furnish(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        // [let465] The empty houses somebody on the list could have the key to, but for a bed, before the third and fourth beds of the rest.
        List<Ledger.Building> round = new java.util.ArrayList<>(), rest = new java.util.ArrayList<>();
        for (Ledger.Building b : Ledger.buildings(id)) (Homes.waitsForABed(id, b.anchor()) ? round : rest).add(b);
        round.addAll(rest);
        for (Ledger.Building b : round) {
            String plan = switch (b.structure()) {
                case "house" -> Ledger.grown(id, b.anchor()) ? "house2" : "house";
                case "barracks" -> "barracks";
                case "manor" -> "manor";
                case "infirmary" -> "infirmary";                       // [batchA] its beds, for the sick (Infirmary)
                case "lodge" -> "lodge";                               // [caves] the cave team's bunks (Lodge)
                default -> null;
            };
            if (plan == null || !Land.areaLoaded(level, b.anchor(), 9)) continue;
            if (HousingMarket.isPrivate(id, b.anchor())) continue;     // [econ-housing] a folk's own: it buys its own beds (Homes.childBed)
            if (level.getGameTime() - FURNISHED.getOrDefault(b.anchor().asLong(), -100000L) < 6000L) continue;
            for (BuildGoal.Placement p : BuildGoal.plan(plan, b.anchor(), b.facing(), 13)) {
                if (p.part() != BuildGoal.Part.BED) continue;
                BlockPos foot = p.pos();
                Direction lie = p.way() == com.jrpetty.mcassistant.entity.goal.Blueprints.Way.UP ? b.facing()
                    : com.jrpetty.mcassistant.entity.goal.Blueprints.world(p.way(), b.facing());
                BlockPos head = foot.relative(lie);
                if (level.getBlockState(foot).is(BlockTags.BEDS)) continue;          // made up already
                if (!level.getBlockState(foot).canBeReplaced() || !level.getBlockState(head).canBeReplaced()) continue;
                if (!level.getBlockState(foot.below()).isSolid() || !level.getBlockState(head.below()).isSolid()) continue;
                // Carried in and made up by a hand from the village, once there is one to make up.
                // Or, with neither, one of the founders' beds carried in from the camp.
                boolean camp = !com.jrpetty.mcassistant.VillageSpawner.campBeds(level, v.centre()).isEmpty()
                    || Settlers.tents(level, id) > 0;                            // [growth5] or a tent at the edge
                if (Market.stock(level, id, s -> s.is(ItemTags.BEDS)) == 0 && Market.stock(level, id, s -> s.is(ItemTags.WOOL)) < 3 && !camp) return false;
                if (!TownJobs.atWork(level, v, "beds", foot, "making up a bed")) return false;
                // [beds431] A bed is part of the home it goes in, and on the same credit. A city with twenty-seven beds in its stores
                // and a hundred and eighty-eight bed places empty sent a hand to one of them all day, and the stores would not let one go.
                BlockState bed = TownBudget.earning(() -> bedFromTheStores(level, v));
                if (bed == null && camp) {
                    Block lifted = com.jrpetty.mcassistant.VillageSpawner.liftCampBed(level, v.centre(), Villages.bedsClaimed(id));
                    if (lifted == null) lifted = Settlers.strikeTent(level, id, Villages.bedsClaimed(id));   // [growth5]
                    if (lifted != null) bed = lifted.defaultBlockState();
                }
                TownJobs.asked(level, id, bed != null);                               // [idle417] a hand stood over a bed all morning with nothing to make it of
                if (bed == null) return false;                                        // nothing to make one of
                final BlockState laid = bed;
                BuildGoal.stampOnly(level, plan, b.anchor(), b.facing(), 13, x -> laid, x -> x.pos().equals(foot));
                BEDDED.put(id, level.getGameTime());
                BARE.computeIfPresent(id, (k, n) -> Math.max(0, n - 1));              // [bare486]
                Homes.bedMadeUp(id, b.anchor());                                      // [let465]
                return true;
            }
            FURNISHED.put(b.anchor().asLong(), level.getGameTime());                // every bed in: not looked at again for a while
        }
        return false;
    }

    /**
     * [beds433] The town's bed places in words, for its status and its log: how many of its houses' are made up (and how many of those
     * somebody sleeps in), how many are bare and could be made up now, and what keeps the rest from it.
     */
    public static String bedPlaces(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        Map<String, Integer> by = new java.util.TreeMap<>();
        int[] n = places(level, v, by);
        return n[0] + " made up (" + n[1] + " slept in), " + n[2] + " bare, " + n[3] + " bare in folk's own houses, " + n[4] + " with something in the way "
            + by + ", " + n[5] + " with no floor, " + n[6] + " out of sight; in its terraces and flats, " + (TerraceRows.bedsPlanned(id) + Flats.bedsPlanned(id));
    }

    /** The bed places of its houses, barracks and manors: made up, slept in, bare, bare in folk's own, with something in the way (what, in `by`), with no floor, out of sight. */
    private static int[] places(ServerLevel level, Villages.Village v, Map<String, Integer> by) {
        UUID id = v.id();
        Set<BlockPos> claimed = Villages.bedsClaimed(id);
        int made = 0, slept = 0, ready = 0, own = 0, away = 0, floor = 0, blocked = 0;
        for (Ledger.Building b : Ledger.buildings(id)) {
            String plan = switch (b.structure()) {
                case "house" -> Ledger.grown(id, b.anchor()) ? "house2" : "house";
                case "barracks" -> "barracks";
                case "manor" -> "manor";
                default -> null;
            };
            if (plan == null) continue;
            boolean near = Land.areaLoaded(level, b.anchor(), 9), private_ = HousingMarket.isPrivate(id, b.anchor());
            for (BuildGoal.Placement p : BuildGoal.plan(plan, b.anchor(), b.facing(), 13)) {
                if (p.part() != BuildGoal.Part.BED) continue;
                if (!near) { away++; continue; }
                BlockPos foot = p.pos(), head = foot.relative(p.way() == com.jrpetty.mcassistant.entity.goal.Blueprints.Way.UP ? b.facing()
                    : com.jrpetty.mcassistant.entity.goal.Blueprints.world(p.way(), b.facing()));
                BlockState f = level.getBlockState(foot), h = level.getBlockState(head);
                if (f.is(BlockTags.BEDS)) {
                    made++;
                    if (claimed.contains(foot) || claimed.contains(head)) slept++;
                } else if (!f.canBeReplaced() || !h.canBeReplaced()) {
                    blocked++;
                    by.merge(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey((f.canBeReplaced() ? h : f).getBlock()).getPath(), 1, Integer::sum);
                } else if (!level.getBlockState(foot.below()).isSolid() || !level.getBlockState(head.below()).isSolid()) floor++;
                else if (private_) own++;
                else ready++;
            }
        }
        return new int[]{ made, slept, ready, own, blocked, floor, away };
    }

    /** A bed out of the stores, or one made of their wool and planks (a log is four planks). */
    @javax.annotation.Nullable
    private static BlockState bedFromTheStores(ServerLevel level, Villages.Village v) {
        net.minecraft.world.item.ItemStack bed = Crafts.takeOne(level, v, s -> s.is(ItemTags.BEDS));
        if (!bed.isEmpty() && Block.byItem(bed.getItem()) instanceof net.minecraft.world.level.block.BedBlock b) {
            return b.defaultBlockState();
        }
        if (Market.stock(level, v.id(), s -> s.is(ItemTags.WOOL)) < 3) return null;
        boolean planks = Market.stock(level, v.id(), s -> s.is(ItemTags.PLANKS)) >= 3;
        if (!planks && Market.stock(level, v.id(), s -> s.is(ItemTags.LOGS)) < 1) return null;
        net.minecraft.world.item.ItemStack wool = Crafts.takeOne(level, v, s -> s.is(ItemTags.WOOL));
        if (wool.isEmpty()) return null;
        if (!Crafts.take(level, v, s -> s.is(wool.getItem()), 2) && !Crafts.take(level, v, s -> s.is(ItemTags.WOOL), 2)) {
            Crafts.store(level, v, wool);
            return null;
        }
        if (planks) Crafts.take(level, v, s -> s.is(ItemTags.PLANKS), 3);
        else Crafts.take(level, v, s -> s.is(ItemTags.LOGS), 1);
        String colour = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(wool.getItem()).getPath().replace("_wool", "");
        Block made = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
            net.minecraft.resources.ResourceLocation.withDefaultNamespace(colour + "_bed"));
        return made instanceof net.minecraft.world.level.block.BedBlock ? made.defaultBlockState() : Blocks.WHITE_BED.defaultBlockState();
    }

    /** Up to so many blocks of work on the houses. Returns the blocks changed. */
    public static int work(ServerLevel level, Villages.Village v, int budget) {
        UUID id = v.id();
        Villages.Age age = Villages.ageOf(id);
        if (age.ordinal() < Villages.Age.STONE.ordinal()) return 0;
        // [paid487] A storey already paid for goes up whatever the town owes since: it takes hands now, and nothing out of the stores.
        if (TownBudget.frugal(id) && begun(level, v) != null) return paidFor(level, v, age, budget);
        if (TownBudget.frugal(id)) return FullTown.storeysOnly(level, v, age, budget);   // [capital] careful of its money: its gardens and makeovers wait ([growth22] not its homes)
        int done = 0;
        // [city9] The first house still without its garden has it seen to each round, before any storey goes up: in the
        // Iron Age the round stopped at the first house still to be raised, and the gardens past it waited for days.
        for (Ledger.Building b : Ledger.buildings(id)) {
            if (!b.structure().equals("house") || !Land.areaLoaded(level, b.anchor(), 7)) continue;
            if (HousingMarket.isPrivate(id, b.anchor()) || Beliefs.untouchable(id, b)) continue;
            Set<Long> gardened = GARDENED.get(id);
            if (gardened != null && gardened.contains(b.anchor().asLong())) continue;
            done += garden(level, v, b, false);
            break;
        }
        for (Ledger.Building b : Ledger.buildings(id)) {
            if (!b.structure().equals("house") || !Land.areaLoaded(level, b.anchor(), 7)) continue;
            if (HousingMarket.isPrivate(id, b.anchor())) continue;     // [econ-housing] a folk's own: not the council's to rebuild or raise
            if (Beliefs.untouchable(id, b)) continue;                    // [culture2] the founders' first house, as they left it
            done += garden(level, v, b, false);
            if (done >= budget) break;
            done += Laid.each(level, id, "walls", b.anchor(), budget - done, 300L, n -> reface(level, v, b, age, n, Ledger.grown(id, b.anchor()), false));   // [laid418]
            if (done >= budget) break;
            if (age.ordinal() >= Villages.Age.IRON.ordinal() && !Ledger.grown(id, b.anchor())) {
                done += storey(level, v, b, budget - done, palette(v.id(), age), false);
                break;                                                   // one house at a time
            }
        }
        // And every other building, made over for the age: stone, slate, copper, lamp posts (Ages).
        if (done < budget) done += Ages.work(level, v, budget - done);
        // And their insides furnished for the age: rugs, barrels, shelves, lamps, flowers (Interiors).
        if (done < budget) done += Interiors.work(level, v, budget - done);
        // And each household's own: the things of its trades, and its colours (Decor).
        if (done < budget) done += Decor.work(level, v, budget - done);
        return done;
    }

    // ------------------------------------------------------------------ the garden

    /**
     * A fence round the plot with a gate to the street, and flowers by the path. Once a house. Out
     * of the village's stores now (for nothing only in the showcase): a length of fence or two
     * planks a post, a gate or four planks, and only flowers the stores hold. It goes up as far
     * as they pay, and the house is looked at again another visit for the rest.
     */
    public static int garden(ServerLevel level, Villages.Village v, Ledger.Building b, boolean free) {
        UUID village = v.id();
        Set<Long> gardened = GARDENED.computeIfAbsent(village, k -> ConcurrentHashMap.newKeySet());
        if (gardened.contains(b.anchor().asLong())) return 0;
        if (Laid.stepping(b.anchor())) return RING.length;                 // [laid418] the last visit's still going in, piece by piece
        // Fenced and planted by a hand from the village, there at the plot (TownJobs).
        if (!free && (Market.stock(level, village, s -> s.is(ItemTags.PLANKS) || s.is(ItemTags.LOGS) || s.is(ItemTags.FENCES)) < 4
                || !TownJobs.atWork(level, v, "gardens", b.anchor().relative(b.facing().getOpposite(), 5), "fencing a garden"))) return 0;
        if (free) return edge(level, v, b, true, 1000);
        // [laid418] Round the plot from the gate, a post or a length of wall at a time, where somebody can see it.
        return Laid.each(level, village, "gardens", b.anchor(), RING.length + 6, 300L, n -> edge(level, v, b, false, n));
    }

    /** A garden's edge, the way it is walked: from beside the gate round the plot and back to it ({right, back} of the house). */
    private static final int[][] RING = ring();

    private static int[][] ring() {
        List<int[]> out = new ArrayList<>();
        for (int a = 1; a <= 5; a++) out.add(new int[]{ a, -5 });
        for (int c = -4; c <= 5; c++) out.add(new int[]{ 5, c });
        for (int a = 4; a >= -5; a--) out.add(new int[]{ a, 5 });
        for (int c = 4; c >= -5; c--) out.add(new int[]{ -5, c });
        for (int a = -4; a <= 0; a++) out.add(new int[]{ a, -5 });
        return out.toArray(new int[0][]);
    }

    /** [laid418] A piece of a garden gone in with somebody looking on: heard, and the hand at it gone round to it. */
    private static void seenIn(ServerLevel level, UUID village, BlockPos at) {
        BuildFx.laid(level, at, true);
        Laid.hand(level, village, "gardens", at);
    }

    /** The garden's edge and its flowers, up to so many pieces of them: those already there are passed over. Returns the pieces put in. */
    private static int edge(ServerLevel level, Villages.Village v, Ledger.Building b, boolean free, int limit) {
        UUID village = v.id();
        Set<Long> gardened = GARDENED.computeIfAbsent(village, k -> ConcurrentHashMap.newKeySet());
        gardened.add(b.anchor().asLong());
        Direction back = b.facing(), right = back.getClockWise(), front = back.getOpposite();
        int y = b.anchor().getY();
        int n = 0;
        boolean unpaid = false;
        List<BlockPos> fences = new ArrayList<>();
        // [city9] Each plot closed in its own way (CityPlots): a fence, a low wall of stone, or left open.
        CityPlots.Edge edge = free ? CityPlots.Edge.FENCE : CityPlots.edge(b);
        ring:
        {
            for (int[] q : RING) {
                int a = q[0], c = q[1];
                if (n >= limit) break ring;
                if (edge == CityPlots.Edge.OPEN) break ring;                                   // [city9] no edge at all
                BlockPos at = b.anchor().relative(right, a).relative(back, c).atY(y);
                if (!plot(level, village, b, at)) continue;
                if (!free && !(c == -5 && Math.abs(a) <= 1) && CityPlots.shared(level, at, b.anchor())) continue;   // [city9] the neighbour's edge
                if (c == -5 && a == 0 && edge == CityPlots.Edge.WALL) continue;                 // [city9] a gap in a wall for the path
                if (edge == CityPlots.Edge.WALL && !(c == -5 && Math.abs(a) == 1)) {             // [city9] a low wall of the stores' stone
                    Block w = CityPlots.wall(level, v);
                    if (w == null) { unpaid = true; break ring; }
                    level.setBlock(at, w.defaultBlockState(), 3);
                    fences.add(at);
                    n++;
                    if (limit < 2) seenIn(level, village, at);
                    continue;
                }
                if (c == -5 && a == 0) {
                    if (!free && !Crafts.wooden(level, v, Grow::isGate, 4)) { unpaid = true; break ring; }
                    level.setBlock(at, TownWood.local(level, v, Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, front)), 3);   // [organic4] in the wood paid
                } else if (c == -5 && Math.abs(a) == 1) {
                    continue;                                               // the path to the gate
                } else {
                    if (!free && !Crafts.fence(level, v)) { unpaid = true; break ring; }
                    level.setBlock(at, TownWood.local(level, v, Blocks.OAK_FENCE.defaultBlockState()), 3);
                    fences.add(at);
                }
                n++;
                if (limit < 2) seenIn(level, village, at);
            }
        }
        for (BlockPos f : fences) {
            BlockState st = level.getBlockState(f);
            BlockState joined = Block.updateFromNeighbourShapes(st, level, f);
            if (joined != st) level.setBlock(f, joined, 3);
        }
        int[][] beds = { { -3, -4 }, { -2, -4 }, { 2, -4 }, { 3, -4 }, { -4, -4 }, { 4, -4 } };
        for (int[] p : beds) {
            if (unpaid || n >= limit) break;
            // [city9] An open plot's flowers along its front by the street, where a fence would stand (the row before the
            // house is its own ground, and the gate keeps flowers off it).
            BlockPos at = b.anchor().relative(right, p[0]).relative(back, edge == CityPlots.Edge.OPEN ? -5 : p[1]).atY(y);
            if (!plot(level, village, b, at)) continue;
            boolean azalea = Math.abs(p[0]) == 4;
            BlockState plant;
            if (free) {
                Block flower = FLOWERS[Math.floorMod((int) (at.asLong() * 31), FLOWERS.length)];
                plant = azalea ? Blocks.FLOWERING_AZALEA.defaultBlockState() : flower.defaultBlockState();
            } else {
                // Planted out of the stores (an azalea at the corners if they have one), or not at all.
                net.minecraft.world.item.ItemStack one = azalea
                    ? Crafts.takeOne(level, v, s -> s.is(net.minecraft.world.item.Items.FLOWERING_AZALEA) || s.is(net.minecraft.world.item.Items.AZALEA))
                    : net.minecraft.world.item.ItemStack.EMPTY;
                if (one.isEmpty()) one = Crafts.takeOne(level, v, s -> s.is(ItemTags.SMALL_FLOWERS));
                if (one.isEmpty()) { unpaid = true; break; }
                Block grows = Block.byItem(one.getItem());
                if (grows == Blocks.AIR || !grows.defaultBlockState().canSurvive(level, at)) {
                    Crafts.store(level, v, one);
                    continue;
                }
                plant = grows.defaultBlockState();
            }
            level.setBlock(at, plant, 3);
            n++;
            if (limit < 2) seenIn(level, village, at);
        }
        if (unpaid || n >= limit) gardened.remove(b.anchor().asLong());              // the rest when the stores have it, or the next piece's turn comes
        return n;
    }

    /** A fence gate, of any wood. */
    private static boolean isGate(net.minecraft.world.item.ItemStack s) {
        return s.getItem() instanceof net.minecraft.world.item.BlockItem bi && bi.getBlock() instanceof FenceGateBlock;
    }

    /** Somewhere in a house's plot to plant or fence: open air on plain ground, nobody else's building. */
    static boolean plot(ServerLevel level, UUID village, Ledger.Building b, BlockPos at) {
        if (!level.getBlockState(at).isAir()) return false;
        if (!TownBlocks.mayPlace(level, Villages.get(village), at, TownBlocks.Why.GARDEN)) return false;   // [integrity] no way in fenced off
        BlockState ground = level.getBlockState(at.below());
        if (!(ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.DIRT) || ground.is(Blocks.COARSE_DIRT) || ground.is(Blocks.PODZOL))) return false;
        for (Map.Entry<String, Villages.Site> e : Villages.sitesOf(village).entrySet()) {
            int[] half = BuildGoal.footprint(e.getKey());
            int r = Math.max(half[0], half[1]) + 1;
            BlockPos c = e.getValue().anchor();
            if (Math.abs(at.getX() - c.getX()) <= r && Math.abs(at.getZ() - c.getZ()) <= r) return false;   // going up there
        }
        for (Ledger.Building o : Ledger.buildings(village)) {
            if (o == b || o.anchor().equals(b.anchor())) continue;
            int[] half = BuildGoal.footprint(BigPremises.drawingOf(o));   // [biggrow] a bigger building's own
            int r = o.structure().equals("fortify") ? 0 : Math.max(half[0], half[1]) + 1;
            if (r > 0 && Math.abs(at.getX() - o.anchor().getX()) <= r && Math.abs(at.getZ() - o.anchor().getZ()) <= r) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ wood, stone, brick

    /**
     * The house's timber walls rebuilt in stone (Stone Age) or brick (Iron Age on). Returns blocks
     * changed. Each block of the new wall is paid out of the stores now, at what it really costs
     * (Masonry: a block of the stone bricks the masons cut; a block of brick, or four fired bricks),
     * unless {@code free}, and what comes out of the wall goes back into them. Short of brick, stone
     * bricks; short of those too, the timber stays till the smeltery has made some. It stops when
     * the stores run short.
     */
    public static int reface(ServerLevel level, Villages.Village v, Ledger.Building b, Villages.Age age, int budget,
                             boolean grown, boolean free) {
        Block want = palette(v.id(), age).walls();
        // The land's own stone, while the stores have it (Homeland): sandstone in the desert,
        // terracotta in the badlands, andesite in the hills, mossy stone in the jungle.
        Homeland.Stone local = Homeland.walls(v.id());
        if (local != null && Masonry.canLand(level, v, local, 16)) want = local.block();
        boolean old = age.ordinal() >= Villages.Age.DIAMOND.ordinal();
        // Moss in the old footings: only of vines the woodcutters brought in (a block of moss is a
        // nicety, and the footing stays plain cobble without one).
        boolean moss = old && (free || Masonry.can(level, v, Blocks.MOSSY_COBBLESTONE));
        if (!free && !wallPayable(level, v, want, local)) {
            want = want == Blocks.BRICKS && Masonry.can(level, v, Blocks.STONE_BRICKS) ? Blocks.STONE_BRICKS : null;
        }
        if (!free) {
            // Only if there is wall to change, and a hand there to change it (TownJobs).
            boolean any = false;
            for (BuildGoal.Placement p : BuildGoal.plan(grown ? "house2" : "house", b.anchor(), b.facing(), 13)) {
                if (p.part() != BuildGoal.Part.BLOCK) continue;
                BlockState now = level.getBlockState(p.pos());
                if (p.style() == com.jrpetty.mcassistant.entity.goal.Blueprints.Style.WALL && want != null
                        && (now.is(BlockTags.PLANKS) || now.is(Blocks.STONE_BRICKS) && want != Blocks.STONE_BRICKS)) { any = true; break; }
                if (moss && (p.style() == com.jrpetty.mcassistant.entity.goal.Blueprints.Style.FOUNDATION
                        || p.style() == com.jrpetty.mcassistant.entity.goal.Blueprints.Style.WALL_LOW)
                        && now.is(Blocks.COBBLESTONE) && Math.floorMod(p.pos().hashCode(), 3) == 0) { any = true; break; }
            }
            if (!any || !TownJobs.atWork(level, v, "walls", b.anchor(), want == Blocks.BRICKS ? "rebuilding a house in brick"
                : want == null ? "working moss into the old footings" : "rebuilding a house in stone")) return 0;
        }
        int n = 0;
        boolean stop = false;
        Map<net.minecraft.world.item.Item, Integer> back = new HashMap<>();
        for (BuildGoal.Placement p : BuildGoal.plan(grown ? "house2" : "house", b.anchor(), b.facing(), 13)) {
            if (n >= budget || stop) break;
            if (p.part() != BuildGoal.Part.BLOCK) continue;
            BlockState now = level.getBlockState(p.pos());
            switch (p.style()) {
                case WALL -> {
                    if (want == null) break;
                    boolean timber = now.is(BlockTags.PLANKS);
                    boolean stone = now.is(Blocks.STONE_BRICKS) && want != Blocks.STONE_BRICKS;
                    if (timber || stone) {
                        boolean paid = free || wallBlock(level, v, want);
                        if (!paid && want == Blocks.BRICKS && Masonry.can(level, v, Blocks.STONE_BRICKS)) {
                            // Out of brick partway: the rest of the wall in the masons' stone bricks.
                            want = Blocks.STONE_BRICKS;
                            if (stone) break;                               // stone bricks already
                            paid = wallBlock(level, v, want);
                        }
                        if (!paid) {
                            stop = true;
                        } else {
                            if (!free) back.merge(now.getBlock().asItem(), 1, Integer::sum);
                            level.setBlock(p.pos(), want.defaultBlockState(), 3);
                            n++;
                        }
                    }
                }
                case FOUNDATION, WALL_LOW -> {
                    if (moss && now.is(Blocks.COBBLESTONE) && Math.floorMod(p.pos().hashCode(), 3) == 0) {
                        // A block of mossy cobble (a cobble and a vine) for the one that comes out.
                        if (!free && !Masonry.take(level, v, Blocks.MOSSY_COBBLESTONE)) {
                            moss = false;
                            break;
                        }
                        if (!free) back.merge(now.getBlock().asItem(), 1, Integer::sum);
                        level.setBlock(p.pos(), Blocks.MOSSY_COBBLESTONE.defaultBlockState(), 3);
                        n++;
                    }
                }
                default -> { }
            }
        }
        for (Map.Entry<net.minecraft.world.item.Item, Integer> e : back.entrySet()) Crafts.giveBack(level, v, e.getKey(), e.getValue());
        return n;
    }

    /** A block of the new wall out of the stores, at what it really costs: the land's own stone, a block of
     *  brick (or four bricks), a block of the stone bricks the masons cut (Masonry). */
    private static boolean wallBlock(ServerLevel level, Villages.Village v, Block want) {
        Homeland.Stone local = Homeland.walls(v.id());
        if (local != null && want == local.block()) return Masonry.payLand(level, v, local);
        return Masonry.take(level, v, want);
    }

    /** Could the stores pay for a block of this wall (nothing taken)? */
    private static boolean wallPayable(ServerLevel level, Villages.Village v, Block want, @javax.annotation.Nullable Homeland.Stone local) {
        if (local != null && want == local.block()) return Masonry.canLand(level, v, local, 1);
        return Masonry.can(level, v, want);
    }

    // ------------------------------------------------------------------ the second storey

    /**
     * Raise the house a storey: the old roof off, then the new rooms and roof a layer at a time.
     * Paid for out of the stores before the roof comes off (unless {@code free}): every block the
     * new storey will put in, counted, a plank for each wooden one and a block of stone for each of
     * the rest; no storey till the stores can pay for all of it. The old roof goes into the stores,
     * and the new bedrooms' beds are left to be furnished out of the stores like any other (furnish).
     */
    public static int storey(ServerLevel level, Villages.Village v, Ledger.Building b, int budget, Showcase.Palette pal,
                             boolean free) {
        return raise(level, v, b, "house", "house2", budget, pal, free);
    }

    private static String named(String structure) {
        return structure.equals("house") ? "the house" : Villages.spoken(structure);
    }

    /** Is a second storey going up on this building now (begun, or its old roof off)? */
    public static boolean raisingNow(UUID village, BlockPos anchor) {
        Set<Long> started = STARTED.get(village);
        return (started != null && started.contains(anchor.asLong())) || Ledger.raising(village, anchor) || paidFor(village, anchor);
    }

    /** [stairs459] The lowest height anything of a building going up a storey is touched at by its raising: under that it is a building like any other. */
    static int raisedFrom(UUID village, Ledger.Building b) {
        return b.anchor().getY() + (Flats.isBlock(b.structure()) ? Flats.STOREY * 2 : 3);
    }

    /** [stairs459] The cells a building has the same in its drawing of now and in the one it is being raised to. */
    static Set<Long> sameAfter(UUID village, Ledger.Building b, String design) {
        String to = Flats.isBlock(b.structure()) ? Flats.tallerOf(b) : b.structure().equals("house") ? "house2" : b.structure() + com.jrpetty.mcassistant.entity.goal.Blueprints.TALL;
        Map<Long, BuildGoal.Placement> next = new HashMap<>();
        for (BuildGoal.Placement p : BuildGoal.plan(to, b.anchor(), b.facing(), 13)) next.put(p.pos().asLong(), p);
        Set<Long> same = new HashSet<>();
        for (BuildGoal.Placement p : BuildGoal.plan(design, b.anchor(), b.facing(), 13)) {
            BuildGoal.Placement q = next.get(p.pos().asLong());
            if (q != null && q.part() == p.part() && q.style() == p.style() && q.way() == p.way()) same.add(p.pos().asLong());
        }
        return same;
    }

    /**
     * [paid487] The first of the town's buildings with a storey paid for and begun on, and not yet up (null: none). A town that fell into debt with its
     * smithy half raised let it stand so, holes in its upper walls, for good: careful of its money, it stopped all its building over, and that with it.
     */
    @javax.annotation.Nullable
    private static Ledger.Building begun(ServerLevel level, Villages.Village v) {
        for (Ledger.Building b : Ledger.buildings(v.id())) {
            boolean home = b.structure().equals("house");
            if (!home && !Ages.TALL.contains(b.structure()) || !raisingNow(v.id(), b.anchor()) || !Land.areaLoaded(level, b.anchor(), 9)) continue;
            if (home ? Ledger.grown(v.id(), b.anchor()) || HousingMarket.isPrivate(v.id(), b.anchor()) || Beliefs.untouchable(v.id(), b)
                : tall(v.id(), b.anchor()) || !com.jrpetty.mcassistant.entity.goal.Blueprints.has(b.structure() + com.jrpetty.mcassistant.entity.goal.Blueprints.TALL)) continue;
            return b;
        }
        return null;
    }

    /** [paid487] And a visit's work on it. */
    private static int paidFor(ServerLevel level, Villages.Village v, Villages.Age age, int budget) {
        Ledger.Building b = begun(level, v);
        if (b == null) return 0;
        if (b.structure().equals("house")) return storey(level, v, b, budget, palette(v.id(), age), false);
        return raise(level, v, b, b.structure(), b.structure() + com.jrpetty.mcassistant.entity.goal.Blueprints.TALL, budget,
            Themes.palette(v.id(), "civic", Ages.CIVIC), false);
    }

    /** [fixes14] A storey paid for and not yet up (what it was paid in is kept with the world, so a restart goes on with it). */
    private static boolean paidFor(UUID village, BlockPos anchor) {
        String look = Ledger.note(village, LOOK + anchor.asLong());
        return look != null && !look.isEmpty();
    }

    /** Has this building (not a house: Ledger.grown) had its second storey put on (Ages)? */
    public static boolean tall(UUID village, BlockPos anchor) {
        return "1".equals(Ledger.note(village, "tall/" + anchor.asLong()));
    }

    /**
     * Raise a building a storey, from one drawing of it to the next (a house to house2, a tavern to
     * tavern_tall): the old roof off, then the new storey and roof a layer at a time, paid for up
     * front. A house is counted grown (two more beds' room); anything else is marked tall.
     */
    public static int raise(ServerLevel level, Villages.Village v, Ledger.Building b, String from, String to, int budget,
                            Showcase.Palette pal, boolean free) {
        UUID id = v.id();
        boolean home = from.equals("house");
        Set<Long> started = STARTED.computeIfAbsent(id, k -> ConcurrentHashMap.newKeySet());
        List<BuildGoal.Placement> was = BuildGoal.plan(from, b.anchor(), b.facing(), 13);
        List<BuildGoal.Placement> will = BuildGoal.plan(to, b.anchor(), b.facing(), 13);
        if (will.isEmpty()) return 0;
        if (Laid.going(b.anchor())) return Math.max(1, budget);         // [laid418] what the last visit paid for is still going in, block by block
        if (!started.contains(b.anchor().asLong()) && paidFor(id, b.anchor())) started.add(b.anchor().asLong());   // [fixes14]
        if (!started.contains(b.anchor().asLong()) && !Ledger.raising(id, b.anchor())) {
            // The makings for all of it, out of the stores, before the roof comes off: and the storey goes
            // up in what the stores could pay for (Masonry.buildIn), not in what the palette would like.
            if (!free && TownBudget.halted(id)) return 0;                   // [econ-1e] the town at its borrowing's end: the storey waits
            if (!free && !payForStorey(level, v, b, was, will, pal)) return 0;
            started.add(b.anchor().asLong());
            Villages.tell(id, level.getDayTime() / 24000L, "the builders began a second storey on " + named(from) + " at "
                + b.anchor().getX() + ", " + b.anchor().getZ());
        }
        Map<BlockPos, BuildGoal.Placement> next = new HashMap<>();
        for (BuildGoal.Placement p : will) next.put(p.pos(), p);
        // Raised by hand: the builders there at the house (TownJobs).
        if (!free && !TownJobs.atWork(level, v, "storeys", b.anchor(), "raising a second storey on " + named(from))) return 0;
        // What comes down to make way, for the stores.
        Map<net.minecraft.world.item.Item, Integer> back = new HashMap<>();
        // The old roof off, from the top down (once: after that, what stands there is the new storey).
        List<BuildGoal.Placement> off = new ArrayList<>();
        boolean stripped = Ledger.raising(id, b.anchor());
        java.util.function.Function<BuildGoal.Placement, BlockState> paint = free ? Showcase.painter(pal) : lookOf(level, id, b, pal);
        for (BuildGoal.Placement p : stripped ? List.<BuildGoal.Placement>of() : was) {
            if (p.pos().getY() < b.anchor().getY() + 3 || p.part() == BuildGoal.Part.CLEAR) continue;
            BuildGoal.Placement q = next.get(p.pos());
            if (q != null && q.part() == p.part() && q.style() == p.style()) continue;
            BlockState there = level.getBlockState(p.pos());
            if (there.isAir()) continue;
            // [fixes14] Already the new storey's (laid where the old roof had a gap): it stays.
            BlockState want = q == null || q.part() == BuildGoal.Part.CLEAR ? null : paint.apply(q);
            if (want != null && there.is(want.getBlock())) continue;
            off.add(p);
        }
        // Whatever stands where the new ladder goes up (the old chest): its contents to the household that
        // lives there, to carry up to the new chest upstairs when it is in (Homes); an empty house's into
        // the stores.
        VillageFolkEntity keeper = null;
        for (java.util.UUID m : Homes.membersForTests(id, b.anchor())) {
            VillageFolkEntity f = Homes.loaded(id, m);
            if (f != null && !f.isBaby()) { keeper = f; break; }
        }
        for (BuildGoal.Placement q : will) {
            if (q.part() != BuildGoal.Part.LADDER || q.pos().getY() >= b.anchor().getY() + 3) continue;
            BlockState there = level.getBlockState(q.pos());
            if (there.isAir() || there.is(Blocks.LADDER) || there.canBeReplaced()) continue;
            if (level.getBlockEntity(q.pos()) instanceof net.minecraft.world.Container c) {
                for (int i = 0; i < c.getContainerSize(); i++) {
                    net.minecraft.world.item.ItemStack st = c.removeItemNoUpdate(i);
                    if (!st.isEmpty() && keeper != null) {
                        Homes.keepsake(st, keeper);
                        st = keeper.insertItem(st);
                    }
                    if (!st.isEmpty()) {
                        net.minecraft.world.item.ItemStack left = Market.intoStores(level, id, st);
                        if (!left.isEmpty()) net.minecraft.world.Containers.dropItemStack(level, q.pos().getX() + 0.5,
                            q.pos().getY() + 0.5, q.pos().getZ() + 0.5, left);
                    }
                }
            }
            if (!free) back.merge(there.getBlock().asItem(), 1, Integer::sum);
            level.setBlock(q.pos(), Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        // [fixes14] The house kept weather-tight: before the old roof comes off, the new storey's walls and its roof go up
        // wherever they are clear of it, a layer at a time from the bottom, so the new roof stands over the old one. (The
        // old roof came off first, and the rooms stood open to the rain for a day and more while the storey went up.)
        int most = Math.max(budget * 4, 48);
        if (!stripped && !off.isEmpty()) {
            Set<BlockPos> clear = new HashSet<>();
            for (BuildGoal.Placement p : will) {
                if (p.part() == BuildGoal.Part.CLEAR || p.pos().getY() < b.anchor().getY() + 3) continue;
                if (!free && p.part() == BuildGoal.Part.BED) continue;
                if (paint.apply(p) == null) continue;
                BlockState now = level.getBlockState(p.pos());
                if (!now.isAir() && !(now.canBeReplaced() && now.getFluidState().isEmpty())) continue;
                if (TRIED.getOrDefault(b.anchor().asLong() + ":over:" + p.pos().asLong(), 0) >= 2) continue;   // [idle418]
                clear.add(p.pos());
            }
            String key = b.anchor().asLong() + ":over";
            if (!clear.isEmpty() && TRIED.getOrDefault(key, 0) < 40) {
                TRIED.merge(key, 1, Integer::sum);
                for (Map.Entry<net.minecraft.world.item.Item, Integer> e : back.entrySet()) Crafts.giveBack(level, v, e.getKey(), e.getValue());
                List<BlockPos> order = new ArrayList<>(clear);
                order.sort(java.util.Comparator.comparingInt(BlockPos::getY));
                Set<BlockPos> now = new HashSet<>(order.subList(0, Math.min(most, order.size())));
                // [idle418] A block that will not stay where it is put (a lamp with nothing yet to hang from) is tried twice and left for
                // after: the hand was kept at the house forty visits over, half a day, for the one lamp.
                for (BlockPos p : now) TRIED.merge(b.anchor().asLong() + ":over:" + p.asLong(), 1, Integer::sum);
                return Laid.lay(level, id, free ? null : "storeys", to, b.anchor(), b.facing(), paint, now, free ? 0 : 300L);   // [laid418]
            }
        }
        if (off.isEmpty() && !stripped) Ledger.raising(id, b.anchor(), true);
        if (!off.isEmpty()) {
            off.sort((x, y) -> y.pos().getY() - x.pos().getY());
            int n = 0;
            // [fixes14] Each block of the old roof swapped for the new storey's block there at once (or taken out where
            // the new storey has none), under the new roof: never a gap to the sky. As many as a visit lays.
            Set<BlockPos> swap = new HashSet<>();
            List<BlockPos> gone = new ArrayList<>();                    // [laid418] and what the new storey has nothing for, off a piece at a time too
            for (BuildGoal.Placement p : off) {
                if (n >= most) break;
                if (!free) back.merge(level.getBlockState(p.pos()).getBlock().asItem(), 1, Integer::sum);
                BuildGoal.Placement q = next.get(p.pos());
                boolean laid = q != null && q.part() != BuildGoal.Part.CLEAR && !(!free && q.part() == BuildGoal.Part.BED) && paint.apply(q) != null;
                if (laid) swap.add(p.pos());
                else gone.add(p.pos());
                n++;
            }
            Laid.lay(level, id, free ? null : "storeys", to, b.anchor(), b.facing(), paint, gone, swap, free ? 0 : 300L);   // [laid418]
            for (Map.Entry<net.minecraft.world.item.Item, Integer> e : back.entrySet()) Crafts.giveBack(level, v, e.getKey(), e.getValue());
            return n;
        }
        for (Map.Entry<net.minecraft.world.item.Item, Integer> e : back.entrySet()) Crafts.giveBack(level, v, e.getKey(), e.getValue());
        // The new storey, a layer at a time from the bottom. A layer tried three times is done with:
        // whatever would not go in (something in the way) must not hold up the roof.
        int lowest = Integer.MAX_VALUE;
        Set<BlockPos> missing = new HashSet<>();
        for (BuildGoal.Placement p : will) {
            if (p.part() == BuildGoal.Part.CLEAR) continue;
            if (!free && p.part() == BuildGoal.Part.BED) continue;               // furnished out of the stores later
            if (paint.apply(p) == null) continue;                                // left out: nothing was paid for it
            BlockState now = level.getBlockState(p.pos());
            if (!now.isAir() && !(now.canBeReplaced() && now.getFluidState().isEmpty())) continue;
            if (TRIED.getOrDefault(b.anchor().asLong() + ":" + p.pos().getY(), 0) >= 3) continue;
            missing.add(p.pos());
            lowest = Math.min(lowest, p.pos().getY());
        }
        if (missing.isEmpty()) {
            TRIED.keySet().removeIf(k -> k.startsWith(b.anchor().asLong() + ":"));
            if (home) Ledger.grow(id, b.anchor());
            else Ledger.note(id, "tall/" + b.anchor().asLong(), "1");
            Ledger.raising(id, b.anchor(), false);
            Ledger.note(id, LOOK + b.anchor().asLong(), "");
            started.remove(b.anchor().asLong());
            String spoken = named(from);
            Villages.tell(id, level.getDayTime() / 24000L, Character.toUpperCase(spoken.charAt(0)) + spoken.substring(1)
                + " at " + b.anchor().getX() + ", " + b.anchor().getZ() + " got its second storey");
            return 0;
        }
        final int layer = lowest;
        TRIED.merge(b.anchor().asLong() + ":" + layer, 1, Integer::sum);
        // [build5] As much of it as the builders can lay at a visit, layer on layer from the bottom: the old roof is off,
        // and a dozen blocks a visit left a hall open to the sky for days (the building audit found the great building
        // of each town roofless at the end of four days, a hundred cells and more), with the rain in its rooms.
        Set<BlockPos> now = new HashSet<>();
        List<BlockPos> order = new ArrayList<>(missing);
        order.sort(java.util.Comparator.comparingInt(BlockPos::getY));
        for (BlockPos p : order) if (now.size() < most) now.add(p);
        return Laid.lay(level, id, free ? null : "storeys", to, b.anchor(), b.facing(), paint, now, free ? 0 : 300L);   // [laid418]
    }

    /** The ledger's note of what a storey was paid for in, by the building's anchor (Masonry.Look). */
    private static final String LOOK = "storeylook/";

    /** What a rising storey is laid in: what was paid for (Masonry.Look, kept in the ledger); a storey begun
     *  before the looks were kept goes up in its palette, as it was paid for then. */
    private static java.util.function.Function<BuildGoal.Placement, BlockState> lookOf(ServerLevel level, UUID village,
                                                                                    Ledger.Building b, Showcase.Palette pal) {
        Masonry.Look look = Masonry.Look.decode(Ledger.note(village, LOOK + b.anchor().asLong()));
        return look != null ? look.painter(level) : Showcase.painter(pal);
    }

    /**
     * What a second storey will put in, counted against the stores and paid for all at once, in what
     * the stores can pay for (Masonry.buildIn): the palette's brick or stone and slate where the
     * stores have them, the next best where they have not (stone bricks, then the village's own
     * timber), each block at what it really costs; the windows glazed, the lanterns lit and the door
     * hung only if there is the glass, the light and the wood. The beds are not counted: they come
     * out of the stores as any house's do. Nothing is taken unless all of the walls, floor and roof
     * can be; what it was paid in is kept (the ledger) for the storey to be built of.
     */
    private static boolean payForStorey(ServerLevel level, Villages.Village v, Ledger.Building b,
                                        List<BuildGoal.Placement> was, List<BuildGoal.Placement> will,
                                        Showcase.Palette pal) {
        Map<BlockPos, BuildGoal.Placement> before = new HashMap<>();
        for (BuildGoal.Placement p : was) before.put(p.pos(), p);
        int top = b.anchor().getY() + 3;
        List<BuildGoal.Placement> cells = new ArrayList<>();
        for (BuildGoal.Placement p : will) {
            if (p.part() == BuildGoal.Part.CLEAR || p.part() == BuildGoal.Part.BED) continue;
            BlockState now = level.getBlockState(p.pos());
            boolean open = now.isAir() || (now.canBeReplaced() && now.getFluidState().isEmpty());
            if (!open) {
                // Standing now, but coming off with the old roof (or, the ladder's foot, out of the
                // way below): it goes back in new.
                BuildGoal.Placement q = before.get(p.pos());
                boolean comesOff = p.pos().getY() >= top && q != null && q.part() != BuildGoal.Part.CLEAR
                    && !(q.part() == p.part() && q.style() == p.style());
                boolean ladderFoot = p.part() == BuildGoal.Part.LADDER && p.pos().getY() < top && !now.is(Blocks.LADDER);
                if (!comesOff && !ladderFoot) continue;
            }
            cells.add(p);
        }
        Masonry.Look look = Masonry.buildIn(level, v, pal, cells, true);
        if (look == null) return false;
        Ledger.note(v.id(), LOOK + b.anchor().asLong(), look.encode());
        return true;
    }

    /** Grow a house all at once (the showcase, tests): garden, walls and storey for this age, for nothing. */
    public static void now(ServerLevel level, Villages.Village v, Ledger.Building b, Villages.Age age) {
        garden(level, v, b, true);
        if (age.ordinal() >= Villages.Age.IRON.ordinal()) {
            STARTED.computeIfAbsent(v.id(), k -> ConcurrentHashMap.newKeySet()).add(b.anchor().asLong());
            for (int i = 0; i < 40 && !Ledger.grown(v.id(), b.anchor()); i++) storey(level, v, b, 400, palette(v.id(), age), true);
        }
        reface(level, v, b, age, 1000, Ledger.grown(v.id(), b.anchor()), true);
    }
}
