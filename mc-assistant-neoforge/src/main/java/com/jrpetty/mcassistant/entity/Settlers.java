package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.AssistantConfig;
import com.jrpetty.mcassistant.ChunkLoad;
import com.jrpetty.mcassistant.VillageSpawner;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * [grow54] Settlers sent for: how a small village is brought up to a working size.
 *
 * <p>A village of eight or twelve (the size the world grew them at before, and the size a colony still goes out at)
 * has too few hands to build its first houses, feed itself and staff its trades all at once: every one of its beds is
 * taken from the first night, so no child is born till a house is up; the fields it can work grow less than it eats, so
 * the larder says no child either; and nobody from outside comes to a town of under fifteen. It sat at its founding
 * size for a week and more, and asleep (nobody near) it learned to grow at nothing a day and went on doing so.
 *
 * <p>So a village under {@code villageSettlerBase} folk sends word for settlers. Every few minutes, while it is at
 * peace and not starving, a party of one to four comes on the road: set down out of anybody's sight (never within
 * {@link Blink#SIGHT} of a player, and never inside the town), they walk in to its edge, the way any newcomer does
 * (Newcomers), and are taken in the moment they arrive, with no vote: the town asked for them. Each brings what a
 * founder brings (VillageSpawner.starterKit: food, tools, seed, a chest for the stores) and its own bedding, laid at
 * the camp by the heart till a house is built. The town's board says so: "Settlers arriving: 3 on the road". At the
 * base size it stops, and the town grows by its children and the odd newcomer, as ever.
 *
 * <p>Villages founded under older builds with eight to twelve are brought up the same way, as soon as their heart is
 * loaded (a player near, or the town on its own day: TownWake).
 *
 * <p>[growth5] <b>Drawn by the work.</b> Past the base the road stays open: word gets about of a town with work going,
 * food on the table and somewhere to lay a bed, and households come of their own accord, a lone hand or a family of up
 * to four, a child or two among them, set down out of sight and walking in as settlers do, and taken in as they arrive
 * (Newcomers: the town is not asked; closed borders turn them back before they set out). They carry their own and no
 * more ({@link #drawnKit}): a few loaves, a pocket of seed, and their bedding, laid at the camp if the town has no bed
 * spare, so a house is wanted, and the builders' list grows with the town. How often ({@link #drawGap}): every
 * {@link #DRAW_EVERY} ticks at the old pace, sooner at villageGrowthSpeed, in a happier town, one with food to spare, and
 * in a bigger one (more word about); never while the town is at war, on short commons, its borders closed, folk going hungry, idle hands
 * standing about with no work, or folk sleeping on their feet ({@link #drawGate}, which the board and the growth line
 * say). A town asleep (TownLod) has them come when it wakes, at the same pace.
 */
public final class Settlers {

    private Settlers() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** The party's mark (Newcomers' party record): sent for, taken in on arrival. */
    public static final String FLAG = "settlers";
    /** [growth5] The party's mark: drawn by the work, not sent for (it carries the settlers' mark too: no vote). */
    public static final String DRAWN = "drawn";
    /** [growth5] Ticks between households drawn to a town of thirty at peace, content at fifty, at the old pace. */
    static final long DRAW_EVERY = 40000L;
    /** [growth5] The most folk drawn on the road to one town at once. */
    static final int DRAW_ROAD_MOST = 8;
    /** Ticks between one party setting out and the next, to one town: an eighth of a day. */
    static final long EVERY = 3000L;
    /** The most in one party. */
    public static final int PARTY_MOST = 4;
    /** How much further than {@link Blink#SIGHT} from any player a party is set down. */
    static final double MARGIN = 16.0;
    /** How long a far spot asked to be loaded is waited for before another is looked for. */
    static final long SPOT_WAIT = 1200L;
    /** How far out past the town's streets a party may be set down. */
    static final int FURTHEST = 176;

    private static final Block[] BEDDING = { Blocks.WHITE_BED, Blocks.BROWN_BED, Blocks.GREEN_BED, Blocks.ORANGE_BED,
        Blocks.LIGHT_GRAY_BED, Blocks.CYAN_BED };

    /** On the game tests' server they come only where a test asks for them (every other test's town keeps its size). */
    private static boolean liveInTests;
    private static long everyForTests = -1;

    /** Tests: settlers sent for on the game tests' server too (and the gap between parties, -1 for the usual). */
    public static void liveForTests(boolean on, long every) {
        liveInTests = on;
        everyForTests = every;
    }

    /** The size a village is brought up to by settlers (0: none sent for). */
    public static int base() {
        return Math.max(0, AssistantConfig.villageSettlerBase());
    }

    /** Is this village under the base size, and so sending for settlers? */
    public static boolean boosting(@Nullable UUID village) {
        int b = base();
        return village != null && b > 0 && Villages.headcount(village) < b;
    }

    private static boolean live(ServerLevel level) {
        return liveInTests || !(level.getServer() instanceof net.minecraft.gametest.framework.GameTestServer);
    }

    /** [timber78] Do towns here draw settlers (the game's own towns do; a test's only when it asks, {@link #liveForTests})? */
    static boolean live() {
        return liveInTests || !(net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer() instanceof net.minecraft.gametest.framework.GameTestServer);
    }

    private static long every() {
        return everyForTests > 0 ? everyForTests : EVERY;
    }

    /** How many settlers are on the road to this town now (set out, not yet taken in). */
    public static int onTheRoad(UUID village) {
        int n = 0;
        String id = village.toString();
        for (String pid : CivicRecord.parties().getAllKeys()) {
            CompoundTag p = Newcomers.party(pid);
            if (!p.getBoolean(FLAG) || p.getBoolean(DRAWN) || !id.equals(p.getString("target"))) continue;
            String st = p.getString("stage");
            if (st.equals("road") || st.equals("away") || st.equals("camp")) n += Newcomers.size(p);
        }
        return n;
    }

    /**
     * Every five seconds for each town whose heart is loaded (Newcomers.tick): under the base size, at peace and fed,
     * and the last party an eighth of a day gone, the next sets out.
     */
    static void tick(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        CompoundTag town = CivicRecord.town(id);
        if (!live(level)) {
            letGoOfSpot(level, v, town);
            return;
        }
        pitchStoredBedding(level, v);                                       // [ages7] nobody on their feet with beds in the chests
        if (!boosting(id)) {
            draw(level, v, town);                                           // [growth5] past the base: drawn by the work
            return;
        }
        if (Wars.footing(id) != Wars.Footing.PEACE || Raids.underAlarm(id) || Leader.plan(id) == Leader.Plan.FAMINE) return;
        if (Founding.near(level, v.centre(), 16)) return;                 // its ground still being made ready
        int road = onTheRoad(id);
        int want = base() - Villages.headcount(id) - road;
        if (want <= 0) return;
        if (Villages.worldHeadcount() + road + 1 > AssistantConfig.villageWorldCap()) return;
        long now = level.getGameTime();
        if (town.contains("stLast") && now >= town.getLong("stLast") && now - town.getLong("stLast") < every()) return;
        BlockPos start = startFar(level, v, town);
        if (start == null) return;
        int n = Math.min(PARTY_MOST, want);
        String pid = Newcomers.outside(level, v, level.getDayTime() / 24000L, n, start, true);
        if (pid == null) return;
        town.putLong("stLast", now);
        CivicRecord.changed();
        LOG.info("[MCA-SETTLERS] {} ({} folk, {} on the road, wants {}): {} settlers set out from {}, {} blocks out",
            Villages.name(id), Villages.headcount(id), road, base(), n, start.toShortString(),
            (int) Math.sqrt(start.distSqr(v.centre())));
    }

    /**
     * Where a party from outside is set down: on dry ground out past the town's streets, on ground whose creatures
     * tick (so they walk from the moment they stand), and out of every player's sight. The nearest such spot on any
     * bearing; null if there is none loaded (Newcomers' own newcomers come another day).
     */
    @Nullable
    public static BlockPos start(ServerLevel level, Villages.Village v) {
        return look(level, v, null);
    }

    /** As start, and failing a loaded spot, a far one asked to be loaded (its chunk kept awake till they set out). */
    @Nullable
    private static BlockPos startFar(ServerLevel level, Villages.Village v, CompoundTag town) {
        long now = level.getGameTime();
        if (town.contains("stSpot")) {
            BlockPos s = BlockPos.of(town.getLong("stSpot"));
            if (level.isPositionEntityTicking(s)) {
                BlockPos g = ground(level, s.getX(), s.getZ());
                if (g != null && !Blink.seenAt(level, g.getX() + 0.5, g.getZ() + 0.5, MARGIN)) {
                    letGoOfSpot(level, v, town);
                    return g;
                }
            }
            if (now - town.getLong("stSpotAt") < SPOT_WAIT && now >= town.getLong("stSpotAt")) return null;
            letGoOfSpot(level, v, town);
        }
        BlockPos[] far = new BlockPos[1];
        BlockPos g = look(level, v, far);
        if (g != null || far[0] == null) return g;
        ChunkLoad.setLoaded(level, ticket(v.id()), far[0], 0, true);
        town.putLong("stSpot", far[0].asLong());
        town.putLong("stSpotAt", now);
        CivicRecord.changed();
        return null;
    }

    private static void letGoOfSpot(ServerLevel level, Villages.Village v, CompoundTag town) {
        if (!town.contains("stSpot")) return;
        ChunkLoad.setLoaded(level, ticket(v.id()), BlockPos.of(town.getLong("stSpot")), 0, false);
        town.remove("stSpot");
        town.remove("stSpotAt");
        CivicRecord.changed();
    }

    private static UUID ticket(UUID village) {
        return UUID.nameUUIDFromBytes(("mca-settlers-" + village).getBytes());
    }

    /** [0.380.0] How long a party is on the road before it comes round by another way: half a day. */
    static final long ROUND_AFTER = 12_000L;

    /**
     * [0.380.0] A party half a day on the road and not in yet (a lake, a cliff, a ravine in its way): it goes round, and comes
     * in from another side, by a dry way if there is one. Out of every player's sight at both ends, as it was set down; a
     * party in somebody's sight walks on.
     */
    static void goRound(ServerLevel level, Villages.Village v, CompoundTag p, String pid) {
        long now = level.getGameTime();
        if (!p.contains("setOut") || now < p.getLong("setOut")) {
            p.putLong("setOut", now);
            CivicRecord.changed();
            return;
        }
        if (now - p.getLong("setOut") < ROUND_AFTER) return;
        p.putLong("setOut", now - ROUND_AFTER + 600L);                         // looked at again in half a minute, if not now
        java.util.List<VillageFolkEntity> all = Newcomers.members(level, p);
        for (VillageFolkEntity f : all) if (Blink.seen(f)) return;
        BlockPos to = look(level, v, null);
        if (to == null) return;
        BlockPos was = all.isEmpty() ? v.centre() : all.get(0).blockPosition();
        for (VillageFolkEntity f : all) {
            Blink.note(f, "settlers: come round by another way");
            f.getNavigation().stop();
            f.moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, f.getYRot(), 0.0F);
        }
        p.putLong("setOut", now);
        CivicRecord.changed();
        LOG.info("[MCA-SETTLERS] {}: party {} of {} got nowhere from {} and comes round by {}", Villages.name(v.id()), pid, all.size(),
            was.toShortString(), to.toShortString());
    }

    /** [0.380.0] Water on the straight way in from here to the town's heart, in columns of those loaded, one in two looked at. */
    static int wetWay(ServerLevel level, BlockPos from, BlockPos heart) {
        int n = 0, steps = (int) Math.sqrt(Visitors.flat(from, heart)) / 2;
        for (int i = 1; i < steps; i++) {
            int x = from.getX() + (heart.getX() - from.getX()) * i / steps, z = from.getZ() + (heart.getZ() - from.getZ()) * i / steps;
            if (!Arrived.here(level, x >> 4, z >> 4)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (!level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) n++;
        }
        return n;
    }

    /** A way in with no more water than a stream or two to cross. */
    static final int WET_MOST = 4;

    /** The nearest unseen, loaded spot out past the town, by a dry way in if there is one; the first unseen spot not loaded into {@code far}. */
    @Nullable
    private static BlockPos look(ServerLevel level, Villages.Village v, @Nullable BlockPos[] far) {
        BlockPos dry = look(level, v, far, WET_MOST);
        return dry != null ? dry : look(level, v, far, Integer.MAX_VALUE);
    }

    @Nullable
    private static BlockPos look(ServerLevel level, Villages.Village v, @Nullable BlockPos[] far, int wet) {
        BlockPos c = v.centre();
        int from = Math.max(48, Villages.townReach(v.id()) + 40);           // a good walk in from the road, past the edge camp
        int bearing = level.getRandom().nextInt(16);
        for (int out = from; out <= from + FURTHEST; out += 8) {
            for (int k = 0; k < 16; k++) {
                double a = Math.toRadians((bearing + k) * 22.5);
                int x = c.getX() + (int) Math.round(Math.sin(a) * out), z = c.getZ() + (int) Math.round(Math.cos(a) * out);
                if (Blink.seenAt(level, x + 0.5, z + 0.5, MARGIN)) continue;
                if (!level.isPositionEntityTicking(new BlockPos(x, c.getY(), z))) {
                    if (far != null && far[0] == null && out <= from + FURTHEST / 2) far[0] = new BlockPos(x, c.getY(), z);
                    continue;
                }
                BlockPos g = ground(level, x, z);
                if (g != null && (wet == Integer.MAX_VALUE || wetWay(level, g, c) <= wet) && StuckSpots.openGround(level, g)) return g;      // [ledge464]
            }
        }
        return null;
    }

    /** Somewhere to stand at this column: dry, solid underfoot, two clear blocks overhead; null if not. */
    @Nullable
    static BlockPos ground(ServerLevel level, int x, int z) {
        if (!Arrived.here(level, x >> 4, z >> 4)) return null;
        BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        if (!level.getFluidState(top).isEmpty() || !level.getFluidState(top.below()).isEmpty()) return null;
        if (!level.getBlockState(top.below()).isFaceSturdy(level, top.below(), Direction.UP)) return null;
        if (!level.getBlockState(top).canBeReplaced() || !level.getBlockState(top.above()).canBeReplaced()) return null;
        return top;
    }

    /** [open98] The beds the last party taken in anywhere brought with it (for the tests). */
    private static volatile int broughtLast;
    public static int broughtForTests() { return broughtLast; }

    /** [open98] Beds in the stores past which newcomers bring none of their own. */
    static final int BEDS_PUT_BY = 16;

    /**
     * The party's head has reached the edge of town: they are taken in, all of them, with no vote (the town sent for
     * them). Their bedding is laid at the camp first if the town has no bed spare for them, so each has a bed the first
     * night and the town still wants a house for them; the town's ground kept awake grows with it.
     */
    static void arrived(ServerLevel level, Villages.Village town, String pid, long day) {
        CompoundTag p = Newcomers.party(pid);
        int n = Newcomers.size(p);
        // The room the town has, counted from the world now: the reckoning it falls back on between counts is by its
        // buildings, and said a town of eighteen beds had room for thirty (twelve settlers slept on their feet).
        Villages.recountBeds(town.id());
        Villages.bedsMadeUp(level, town.id());
        int laid = 0;
        int stored = 0;
        // [growth5] A household drawn by the work, a couple or more, brings one more: the cradle for the one on the way.
        // [tents] Not into a tent: a cradle at the edge was one more tent counted, and room for a child the town had no house for.
        int bedding = p.getBoolean(DRAWN) && n >= 2 && !Square.housed(town.id()) ? n + 1 : n;
        // [growth5] The camp by the heart full, a household drawn by the work pitches its bedding at the edge of town where
        // it came in (its party's camp), on the plain's spare ground: tents till its house is built, and room all the same.
        BlockPos edge = p.getBoolean(DRAWN) && p.contains("camp") ? BlockPos.of(p.getLong("camp")) : null;
        // [square6] A town with houses keeps its square a square: newcomers pitch at the edge where they came in, never by
        // the heart (the founders' camp is the camp only till the first houses stand).
        boolean housed = Square.housed(town.id());
        if (housed && edge == null) edge = Square.campEdge(level, town, Newcomers.members(level, p));
        BlockPos pitched = null;
        // [open98] A bed each of their own, and no more: a couple come to a town ten beds short had carried in eleven, whose tents
        // came down as houses went up, their beds into the stores, and the next couple the same (seven hundred and seventy put by).
        // Those of the town's own with none have theirs out of its stores (pitchStoredBedding). And a town with beds enough put
        // by says so when it sends for them: they come without, and pitch with one of its own.
        boolean enough = Market.stock(level, town.id(), s -> s.is(net.minecraft.tags.ItemTags.BEDS)) >= BEDS_PUT_BY;
        broughtLast = 0;
        for (int i = 0; i < bedding; i++) {
            if (!enough) broughtLast++;
            Block bed = enough ? bedFromTheStores(level, town) : BEDDING[(int) Math.floorMod(pid.hashCode() + i, BEDDING.length)];
            if (bed == null) break;
            BlockPos at;
            boolean camp = !housed && layBed(level, town.centre(), bed);
            // [square78] The camp's ground still to be levelled (or full): at the edge, in tents, not in the crew's way.
            if (!camp && edge == null) edge = Square.campEdge(level, town, Newcomers.members(level, p));
            if (camp) laid++;
            else if (edge != null && (at = Tents.lay(level, town, edge, bed)) != null) { laid++; pitched = at; tent(town.id(), at); }
            // No ground for it by the heart: the bedding into the stores, for the first house (as a founding's bedding chests).
            else if (Villages.hasStores(level, town.id())
                    && Market.intoStores(level, town.id(), new net.minecraft.world.item.ItemStack(bed.asItem())).isEmpty()) stored++;
        }
        if (laid > 0) {
            Villages.recountBeds(town.id());
            Villages.bedsMadeUp(level, town.id());
        }
        Newcomers.takeIn(level, town, pid, day);
        if (pitched != null) for (VillageFolkEntity f : Newcomers.members(level, p)) {
            // [square6] Their own tents, not a spare bed left at the founders' camp in the square.
            boolean camp = f.bedPos() != null && housed && Homes.homeOf(town.id(), f.getUUID()) == null
                && Square.within(f.bedPos(), town.centre(), Square.NEAR);
            if (f.bedPos() == null || camp) f.claimBedNear(pitched);
        }
        Newcomers.record(town.id(), p, day, p.getBoolean(DRAWN) ? "settled, come for the work" : "settled, sent for", 0, 0);
        ChunkLoad.setLoaded(level, town.id(), town.centre(), VillageSpawner.loadedRadiusFor(Villages.headcount(town.id())), true);
        LOG.info("[MCA-SETTLERS] {}: party {} of {} taken in ({} beds laid at the camp, {} into the stores); now {} folk of {} wanted",
            Villages.name(town.id()), pid, n, laid, stored, Villages.headcount(town.id()), base());
    }

    /**
     * One settler's bedding laid by the heart: at the camp's own places (VillageSpawner.campBed); and where the ground
     * there is too broken for one (a town that stood up on a knoll, unlevelled: the camp's places are within two blocks
     * of the heart's height), on the nearest level pair of blocks within the camp's reach, up to eight above or below
     * it. A real run's eight on a hill took in twenty-two settlers and laid not one bed for them.
     */
    static boolean layBed(ServerLevel level, BlockPos heart, Block bed) {
        if (VillageSpawner.campBeds(level, heart).size() >= CAMP_HOLDS) return false;   // [square78] the founders' camp, not the whole town's
        if (VillageSpawner.campBed(level, heart, bed)) return true;
        // The camp's ground: clear of the lots and streets, and [square78] in a town that levels its ground, only what is level.
        Villages.Village v = Villages.nearest(level, heart, 8);
        return layNear(level, heart, bed, 3, VillageSpawner.CAMP_REACH - 1, v != null && TownPlain.has(v.id()), c -> true) != null;
    }

    /**
     * [growth5] A bed laid on the nearest level pair of blocks {@code from} to {@code to} out from {@code centre}, within
     * eight of its height, a gap left between one and the next; where it went, or null.
     */
    @Nullable
    static BlockPos layNear(ServerLevel level, BlockPos centre, Block bed, int from, int to) {
        return layNear(level, centre, bed, from, to, c -> true);
    }

    /** [slope422] The same, both its blocks only where {@code ok} says. */
    @Nullable
    static BlockPos layNear(ServerLevel level, BlockPos centre, Block bed, int from, int to, java.util.function.Predicate<BlockPos> ok) {
        BlockPos at = layNear(level, centre, bed, from, to, true, ok);         // [square78] level ground first
        return at != null ? at : layNear(level, centre, bed, from, to, false, ok);
    }

    /** The same; {@code ready}: only on ground the town has not still to level (a bed there ends in a pit its own shape). */
    @Nullable
    private static BlockPos layNear(ServerLevel level, BlockPos centre, Block bed, int from, int to, boolean ready, java.util.function.Predicate<BlockPos> ok) {
        BlockPos heart = centre;
        Villages.Village town = ready ? Villages.nearest(level, centre, 160) : null;
        for (int r = from; r <= to; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r || ((dx + dz) & 1) != 0) continue;   // a gap between one and the next
                    Direction out = Math.abs(dz) >= Math.abs(dx) ? (dz < 0 ? Direction.NORTH : Direction.SOUTH) : (dx < 0 ? Direction.WEST : Direction.EAST);
                    BlockPos foot = ground(level, heart.getX() + dx, heart.getZ() + dz);
                    if (foot == null || Math.abs(foot.getY() - heart.getY()) > 8) continue;
                    BlockPos head = foot.relative(out);
                    BlockPos headGround = ground(level, head.getX(), head.getZ());
                    if (headGround == null || headGround.getY() != foot.getY()) continue;
                    if (!level.getBlockState(foot.above()).isAir() || !level.getBlockState(head.above()).isAir()) continue;
                    if (town != null && (TownPlain.offLevel(town.id(), foot.below()) || TownPlain.offLevel(town.id(), head.below()))) continue;
                    if (!ok.test(foot) || !ok.test(head)) continue;            // [slope422]
                    return makeUp(level, foot, out, bed);
                }
            }
        }
        return null;
    }

    /** A bed set down with its foot here, its head this way: where its head is. (The bed is the caller's: out of the stores, or brought.) */
    static BlockPos makeUp(ServerLevel level, BlockPos foot, Direction out, Block bed) {
        BlockPos head = foot.relative(out);
        net.minecraft.world.level.block.state.BlockState st = bed.defaultBlockState()
            .setValue(net.minecraft.world.level.block.BedBlock.FACING, out);
        level.setBlock(foot, st.setValue(net.minecraft.world.level.block.BedBlock.PART,
            net.minecraft.world.level.block.state.properties.BedPart.FOOT), 3);
        level.setBlock(head, st.setValue(net.minecraft.world.level.block.BedBlock.PART,
            net.minecraft.world.level.block.state.properties.BedPart.HEAD), 3);
        return head;
    }

    // ------------------------------------------------------------------ [ages7] the bedding in the stores

    /** [ages7] When each town last pitched bedding out of its stores (game time). */
    private static final java.util.Map<UUID, Long> PITCHED = new java.util.concurrent.ConcurrentHashMap<>();

    /** Every colour of bed, for finding one in the stores. */
    private static final Block[] ANY_BED = { Blocks.WHITE_BED, Blocks.ORANGE_BED, Blocks.MAGENTA_BED, Blocks.LIGHT_BLUE_BED, Blocks.YELLOW_BED,
        Blocks.LIME_BED, Blocks.PINK_BED, Blocks.GRAY_BED, Blocks.LIGHT_GRAY_BED, Blocks.CYAN_BED, Blocks.PURPLE_BED, Blocks.BLUE_BED,
        Blocks.BROWN_BED, Blocks.GREEN_BED, Blocks.RED_BED, Blocks.BLACK_BED };

    /**
     * [ages7] Grown folk with no bed while the town's stores hold bedding: a bed each out of the stores, laid at the camp by
     * the heart while the town has no houses (or the camp's ground has room), else at the edge of town as a tent till their
     * house is built, as a household drawn by the work pitches its own. The camp lays twelve; a founding party of thirty-two
     * had sixteen on their feet for five days with their beds in its bedding chests, no room for a child, and its Wood Age
     * waiting on beds. A few at a time, once a minute; a bed that finds no ground goes back into the stores.
     */
    static void pitchStoredBedding(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        long now = level.getGameTime();
        Long last = PITCHED.get(id);
        if (last != null && now - last < 1200L && now >= last) return;
        PITCHED.put(id, now);
        strikeEmptyTents(level, v);                                          // [tents] a tent its folk have left
        clearCamp(level, v);                                                 // [beds78] the founders' camp off a grown town's square
        java.util.List<VillageFolkEntity> without = new java.util.ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(id)) {
            if (a instanceof VillageFolkEntity f && !f.isBaby() && !f.isShowcase() && !Newcomers.is(f) && f.bedPos() == null) without.add(f);
        }
        if (without.isEmpty() || Market.stock(level, id, s -> s.is(net.minecraft.tags.ItemTags.BEDS)) <= 0) return;
        boolean housed = Square.housed(id);
        BlockPos edge = housed ? tentGround(level, v, without) : null;
        int pitched = 0;
        for (VillageFolkEntity f : without) {
            if (pitched >= 4) break;
            Block bed = TownBudget.earning(() -> bedFromTheStores(level, v));      // [beds431]
            if (bed == null) break;
            BlockPos at = null;
            if (!housed && layBed(level, v.centre(), bed)) at = v.centre();
            else if (edge == null) edge = tentGround(level, v, without);       // [square78]
            if (at == null && edge != null && (at = Tents.lay(level, v, edge, bed)) != null) tent(id, at);
            if (at == null) {                                                // no ground for it: back into the stores
                Market.intoStores(level, id, new ItemStack(bed.asItem()));     // [ages7] the bed just taken out of the stores
                break;
            }
            f.claimBedNear(at);
            pitched++;
        }
        if (pitched > 0) {
            Villages.recountBeds(id);
            Villages.bedsMadeUp(level, id);
            LOG.info("[MCA-SETTLERS] {}: {} beds out of the stores for folk with none ({} were without)", Villages.name(id), pitched, without.size());
        }
    }

    /** [open98] A bed taken out of the town's stores, whatever its colour (as the block to be laid); null with none there. */
    @Nullable
    private static Block bedFromTheStores(ServerLevel level, Villages.Village v) {
        for (Block b : ANY_BED) {
            net.minecraft.world.item.Item item = b.asItem();
            if (Market.stock(level, v.id(), s -> s.is(item)) > 0 && TownWork.take(level, v, s -> s.is(item), 1)) return b;
        }
        return null;
    }

    /** [tents] The most empty tents struck at one look (once a minute). */
    static final int STRIKE_MOST = 4;

    /**
     * [tents] Tents at the edge that nobody sleeps in or calls their own (a household moved into its house on a bed made up
     * out of the stores, a cradle pitched with its party) struck, a few at a look, and their bedding carried into the stores
     * for the next house's beds. Left standing, an empty tent was counted as folk in tents, and the road and the builders
     * went by a town more crowded than it was. Nothing made: the bed that was the tent, back in the stores.
     */
    static int strikeEmptyTents(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        long[] all = CivicRecord.town(id).getLongArray(TENTS);
        if (all.length == 0 || !Villages.hasStores(level, id)) return 0;
        java.util.Set<BlockPos> claimed = Villages.bedsClaimed(id);
        int struck = 0;
        for (long t : all) {
            if (struck >= STRIKE_MOST) break;
            BlockPos head = BlockPos.of(t);
            if (!Arrived.at(level, head) || claimed.contains(head)) continue;
            net.minecraft.world.level.block.state.BlockState st = level.getBlockState(head);
            if (!(st.getBlock() instanceof net.minecraft.world.level.block.BedBlock)
                    || st.getValue(net.minecraft.world.level.block.BedBlock.OCCUPIED)) continue;
            BlockPos foot = head.relative(st.getValue(net.minecraft.world.level.block.BedBlock.FACING).getOpposite());
            if (claimed.contains(foot)) continue;
            ItemStack left = Market.intoStores(level, id, new ItemStack(st.getBlock().asItem()));   // [tents] the tent's own bed, taken up
            if (!left.isEmpty()) break;                                      // no room in the stores: it stands
            level.setBlock(foot, Blocks.AIR.defaultBlockState(), 2 | 16);
            level.setBlock(head, Blocks.AIR.defaultBlockState(), 3);
            Tents.strike(level, v, head);                                    // [seen415] and what was over it
            struck++;
        }
        if (struck > 0) {
            tents(level, id);
            Villages.recountBeds(id);
            Villages.bedsMadeUp(level, id);
            LOG.info("[MCA-SETTLERS] {}: {} empty tents struck at the edge, their bedding into the stores", Villages.name(id), struck);
        }
        return struck;
    }

    /** [beds78] Where a town with houses pitches the next tent: by the tents it has, while they stand; else at its edge (Square.campEdge). */
    @Nullable
    static BlockPos tentGround(ServerLevel level, Villages.Village v, java.util.List<VillageFolkEntity> party) {
        for (long t : CivicRecord.town(v.id()).getLongArray(TENTS)) {
            BlockPos p = BlockPos.of(t);
            if (Arrived.at(level, p) && level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.BedBlock
                    && !Square.within(p, v.centre(), TownPlan.PLAZA + 2)) return p;
        }
        return Square.campEdge(level, v, party);
    }

    /**
     * [beds78] One bed laid for somebody with none: at the camp by the heart while the town has no house; after that never
     * on the square, but as a tent at the edge. Where its head went, or null (no ground for it: the bed is the caller's still).
     */
    @Nullable
    static BlockPos layBedding(ServerLevel level, Villages.Village v, Block bed, java.util.List<VillageFolkEntity> party) {
        if (!Square.housed(v.id()) && layBed(level, v.centre(), bed)) return v.centre();   // [square78] no level ground left there: a tent
        BlockPos edge = tentGround(level, v, party);
        BlockPos at = edge == null ? null : Tents.lay(level, v, edge, bed);
        if (at != null) tent(v.id(), at);
        return at;
    }

    /**
     * [square78] The most beds laid on the square for folk who came after the founders: past it they pitch at the edge of
     * town, in tents. The square of an awake town was bedding from wall to wall by its fifth day, forty-eight beds on it.
     */
    static final int CAMP_HOLDS = 12;

    /** [beds78] The most of the camp's beds taken up at one look (once a minute). */
    static final int CLEAR_MOST = 4;

    /**
     * [beds78] The founders' camp taken up off the square once the town has houses and has come out of the Wood Age, a few
     * beds at a look. It was taken up only once every single one of the town had a bed in a house, and a growing town, a few
     * behind its newcomers and births for good, never had: a town of day fifty-one still had forty-five beds standing about
     * its paved square. A bed nobody calls their own goes into the stores for the next house; one whose sleeper has a bed
     * waiting in a house, the same; and one whose sleeper has nowhere else yet is carried out to the tents at the edge and
     * is still theirs. Never one somebody is in, nor a bed a player set down.
     */
    static int clearCamp(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        if (Villages.ageOf(id) == Villages.Age.WOOD || !Square.housed(id) || !Villages.hasStores(level, id)) return 0;
        int cleared = 0, moved = 0;
        for (BlockPos head : VillageSpawner.campBeds(level, v.centre())) {
            if (cleared + moved >= CLEAR_MOST) break;
            net.minecraft.world.level.block.state.BlockState st = level.getBlockState(head);
            if (PlayerBlocks.placed(level, head) || st.getValue(net.minecraft.world.level.block.BedBlock.OCCUPIED)) continue;
            if (TownBlocks.buildingAt(level, v, head) != null) continue;       // a bed in a building by the square is the building's
            if (TidyFixes.campBed(level, v, head)) { cleared++; continue; }
            VillageFolkEntity sleeper = null;
            for (AssistantEntity a : Villages.folkOf(id)) if (a instanceof VillageFolkEntity f && head.equals(f.bedPos())) { sleeper = f; break; }
            if (sleeper == null || sleeper.isSleeping()) continue;
            BlockPos ground = tentGround(level, v, java.util.List.of());
            BlockPos at = ground == null ? null : Tents.lay(level, v, ground, st.getBlock());
            if (at == null) continue;                                          // no ground out there: it stays where it is for now
            tent(id, at);
            level.setBlock(head.relative(st.getValue(net.minecraft.world.level.block.BedBlock.FACING).getOpposite()), Blocks.AIR.defaultBlockState(), 2 | 16);
            level.setBlock(head, Blocks.AIR.defaultBlockState(), 3);
            sleeper.forgetBed();
            sleeper.claimBedNear(at);
            sleeper.brain("the camp is off the square: my bed is out with the tents till there is a house");
            moved++;
        }
        if (cleared + moved > 0) {
            Villages.recountBeds(id);
            Villages.bedsMadeUp(level, id);
            LOG.info("[MCA-SETTLERS] {}: {} of the camp's beds taken up off the square into the stores, {} moved out to the tents", Villages.name(id), cleared, moved);
        }
        return cleared + moved;
    }

    /** [ages7] Tests: the town's turn to pitch its stored bedding for folk with none, now. */
    public static void pitchForTests(ServerLevel level, Villages.Village v) {
        PITCHED.remove(v.id());
        pitchStoredBedding(level, v);
    }

    // ------------------------------------------------------------------ [growth5] drawn by the work

    /** Folk drawn here on the road now (set out, not yet taken in). */
    public static int drawnOnTheRoad(UUID village) {
        int n = 0;
        String id = village.toString();
        for (String pid : CivicRecord.parties().getAllKeys()) {
            CompoundTag p = Newcomers.party(pid);
            if (!p.getBoolean(DRAWN) || !id.equals(p.getString("target"))) continue;
            String st = p.getString("stage");
            if (st.equals("road") || st.equals("away") || st.equals("camp")) n += Newcomers.size(p);
        }
        return n;
    }

    /**
     * What keeps newcomers from being drawn to this town now, in words, or null if nothing does: war or an alarm, short
     * commons, closed borders, the caps, its ground still being made ready, a crowd already on the road, folk going
     * hungry, idle hands with no work, or folk with no bed.
     */
    @Nullable
    public static String drawGate(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        if (Wars.footing(id) != Wars.Footing.PEACE) return "the town is at war";
        if (Raids.underAlarm(id)) return "the bell is ringing";
        Leader.Plan plan = Leader.plan(id);
        if (plan == Leader.Plan.FAMINE || plan == Leader.Plan.SHORT) return "the town is on short commons";
        if (LawBook.bordersClosed(id)) return "its borders are closed to newcomers";
        int heads = Villages.headcount(id);
        if (heads >= AssistantConfig.villageGrowthCap()) return "it is at villageGrowthCap";
        if (Villages.worldHeadcount() + 1 > AssistantConfig.villageWorldCap()) return "the world holds as many folk as it may";
        if (Founding.near(level, v.centre(), 16)) return "its ground is still being made ready";
        if (drawnOnTheRoad(id) >= DRAW_ROAD_MOST) return "newcomers are already on the road";
        String tents = tentGate(level, v);                                  // [tents] houses first
        if (tents != null) return tents;
        // [rings490] Nor while it has folk in tents and not a lot to build them a house on: one more came every quarter of a day, to sleep in one more tent.
        if (CityGrowth.noRoomForHomes(id) && unhoused(id) * 10 > heads) return unhoused(id) + " of its folk have no house, and it has no ground for another yet";
        int grown = 0, hungry = 0, idle = 0, noBed = 0;
        for (AssistantEntity a : Villages.folkOf(id)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || f.isShowcase() || Newcomers.is(f)) continue;
            grown++;
            if (f.countFood() == 0) hungry++;
            if (f.stationTask() == AssistantEntity.StationTask.NONE && !f.isHired()) idle++;
            if (f.bedPos() == null) noBed++;
        }
        if (grown == 0) return "nobody lives there";
        if (hungry * 4 > grown) return hungry + " of its folk are going hungry";
        if (idle > Math.max(2, grown / 8)) return idle + " of its folk have no work";
        if (noBed > Math.max(3, grown / 6)) return noBed + " of its folk have no bed";
        return null;
    }

    /**
     * The gap between one household drawn here and the next: {@link #DRAW_EVERY} at the old pace, divided by the pace,
     * by how content the town is (a glum town is talked down on the road, a happy one talked up) and by its size (the
     * bigger the town, the further the word goes).
     */
    public static long drawGap(UUID village) {
        int content = Contentment.score(village);
        double mood = content >= 70 ? 0.7 : content >= 50 ? 1.0 : content >= 35 ? 1.5 : 2.5;
        // [tents] The word goes out from the folk with a roof over them: a town of a hundred and eighty-five, three in four of
        // them in tents, was counted at its whole size and drew households faster than the tents slowed them.
        double size = 1.0 + Math.max(0, Villages.headcount(village) - Villages.tented(village)) / 80.0;
        double fed = Leader.plan(village) == Leader.Plan.PLENTY ? 0.6 : 1.0;   // a town with food to spare is talked of further
        double habitat = Attractiveness.drawScale(village);                  // [social] why people want to live here
        // [ages7] Word of a town in tents. [lodge424] And of one where folk sleep under other people's roofs: the word goes out by the town's size, so
        // the bigger it was the faster they came, and a town of a hundred and ninety with homes for a hundred and forty took in fifty in a day.
        int shortOf = homesWanted(village);
        double tents = com.jrpetty.mcassistant.village.VillageMath.tentScale(shortOf, Villages.headcount(village));
        return Math.max(600L, (long) (DRAW_EVERY * mood * fed * habitat * tents / size / GrowthPace.speed()));
    }

    /** [lodge424] The places in homes the town is short of, as the road hears of it: tents, folk with no bed, and half of those who lodge. */
    private static int homesWanted(UUID village) {
        return Math.max(unhoused(village), Villages.shortOfHomes(village));
    }

    /** [ages7] How much slower households are drawn for the folk in tents at the edge of town (VillageMath.tentScale). */
    public static double tentScale(UUID village) {
        return com.jrpetty.mcassistant.village.VillageMath.tentScale(Villages.tented(village), Villages.headcount(village));
    }

    /** [tents] The share of the town in tents at the edge, at the last count of its beds (VillageMath.tentShare). */
    public static double tentShare(UUID village) {
        return com.jrpetty.mcassistant.village.VillageMath.tentShare(Villages.tented(village), Villages.headcount(village));
    }

    /** [housefirst423] The share of the town the road asks about: in tents, or with no bed at all. */
    private static double roofless(UUID village) {
        return com.jrpetty.mcassistant.village.VillageMath.tentShare(unhoused(village), Villages.headcount(village));
    }

    /** [housefirst423] Grown folk with no bed at all, by town, and the ten seconds they were counted in. */
    private static final java.util.Map<UUID, long[]> BEDLESS = new java.util.concurrent.ConcurrentHashMap<>();
    /** So many of them may be between one bed and the next. */
    private static final int BETWEEN_BEDS = 3;

    /**
     * [housefirst423] Those in tents, and those with not so much as a tent (but a few between one bed and the next). A hill town of a hundred
     * and fifty-four had thirty in tents, short of the quarter that stops the road, and twenty-six more asleep on the floor whom nobody
     * had counted: eighteen came to it in a day. The count is the night's (kept with the town through the day after): folk new to a town
     * have no bed of their own till their first evening, and a town founded that morning is short of nothing yet.
     */
    static int unhoused(UUID village) {
        net.minecraft.server.MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        long at = server == null ? -1L : server.getTickCount() / 200;
        long[] n = BEDLESS.get(village);
        if (n == null || at < 0 || n[0] != at) {
            int none = 0;
            for (AssistantEntity a : Villages.folkOf(village)) {
                if (a instanceof VillageFolkEntity f && !f.isBaby() && !f.isShowcase() && !Newcomers.is(f) && f.bedPos() == null) none++;
            }
            net.minecraft.nbt.CompoundTag town = CivicRecord.town(village);
            long hour = server == null ? 0L : Math.floorMod(server.overworld().getDayTime(), 24000L);
            if (hour >= 16000L && hour < 22500L) {
                if (town.getInt("bedlessNight") != none) {
                    town.putInt("bedlessNight", none);
                    CivicRecord.changed();
                }
            } else none = Math.min(none, town.getInt("bedlessNight"));          // by day: those of last night's who have none still
            BEDLESS.put(village, n = new long[]{ at, none });
        }
        return Villages.tented(village) + Math.max(0, (int) n[1] - BETWEEN_BEDS);
    }

    /** [tents] Ticks between the lone hands that still come while more than a quarter of the town is in tents: two days. */
    static final long TRICKLE_EVERY = 48000L;

    /** [tents] The trickle's turn: more than a quarter in tents, and not more than half, and no lone hand these two days. */
    private static boolean trickleDue(ServerLevel level, UUID village) {
        CompoundTag town = CivicRecord.town(village);
        if (!town.contains("drTrickle")) return true;
        long now = level.getGameTime(), last = town.getLong("drTrickle");
        return now < last || now - last >= GrowthPace.ticks(TRICKLE_EVERY);
    }

    /**
     * [tents] What the tents at the edge say to the road, or null: past a quarter of the town in tents, nobody but a lone
     * hand every couple of days; past half, nobody at all, till houses go up. The soak's town of a hundred and eighty-five
     * had three in four of its folk in tents and still took in a household every five hours: the road was slowed by the
     * tents and sped by the town's size, and nothing ever shut it.
     */
    @Nullable
    static String tentGate(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        double share = roofless(id);
        if (share <= com.jrpetty.mcassistant.village.VillageMath.DRAW_TENTS_MOST) return null;
        int bare = unhoused(id) - Villages.tented(id);
        String in = Villages.tented(id) + " of its " + Villages.headcount(id) + " folk are in tents at the edge" + (bare > 0 ? " and " + bare
            + " more have no bed at all" : "") + ", and houses come first";
        if (share > com.jrpetty.mcassistant.village.VillageMath.TRICKLE_TENTS_MOST) return in;
        return trickleDue(level, id) ? null : in + " (a lone hand comes now and then)";
    }

    /** [tents] Is the road down to the trickle (more than a quarter in tents): one lone hand at a time. */
    static boolean trickling(UUID village) {
        return roofless(village) > com.jrpetty.mcassistant.village.VillageMath.DRAW_TENTS_MOST;
    }

    /**
     * [growth5] Newcomers due while the town slept (TownLod): so many folk, in households, set out for it now, if it
     * has what draws them and they are not on the road already. Returns how many set out.
     */
    static int drawnWhileAway(ServerLevel level, Villages.Village v, int due) {
        if (due <= 0 || !live(level) || drawGate(level, v) != null) return 0;
        boolean trickle = trickling(v.id());
        if (trickle) due = 1;                                               // [tents] the trickle: one lone hand, no more
        int sent = 0;
        net.minecraft.util.RandomSource r = level.getRandom();
        while (sent < due) {
            BlockPos start = start(level, v);
            if (start == null) break;
            int room = AssistantConfig.villageGrowthCap() - Villages.headcount(v.id()) - drawnOnTheRoad(v.id());
            int n = Math.min(Math.min(household(r), due - sent), room);
            if (n <= 0) break;
            if (Newcomers.outside(level, v, level.getDayTime() / 24000L, n, start, true, true) == null) break;
            sent += n;
        }
        if (trickle && sent > 0) {
            CivicRecord.town(v.id()).putLong("drTrickle", level.getGameTime());
            CivicRecord.changed();
        }
        return sent;
    }

    // ------------------------------------------------------------------ [growth5] the tents at the edge of town

    /** Where the town keeps its tents' beds (their heads), in its civic record. */
    static final String TENTS = "tents";

    static void tent(UUID village, BlockPos head) {
        CompoundTag town = CivicRecord.town(village);
        long[] was = town.getLongArray(TENTS);
        long[] now = java.util.Arrays.copyOf(was, was.length + 1);
        now[was.length] = head.asLong();
        town.putLongArray(TENTS, now);
        CivicRecord.changed();
    }

    /** Tests: this bed (its head) is a tent at the edge; and the empty ones struck now. */
    public static void tentForTests(UUID village, BlockPos head) { tent(village, head); }
    public static int strikeForTests(ServerLevel level, UUID village) { return strikeEmptyTents(level, Villages.get(village)); }

    /** Is this bed (its head) one of the town's tents at the edge? */
    public static boolean isTent(UUID village, BlockPos head) {
        long l = head.asLong();
        for (long t : CivicRecord.town(village).getLongArray(TENTS)) if (t == l) return true;
        return false;
    }

    /** The tents still standing at the edge of town (the record let go of any whose bed is gone). */
    public static int tents(ServerLevel level, UUID village) {
        CompoundTag town = CivicRecord.town(village);
        long[] all = town.getLongArray(TENTS);
        if (all.length == 0) return 0;
        java.util.List<Long> keep = new java.util.ArrayList<>();
        for (long t : all) {
            BlockPos p = BlockPos.of(t);
            if (!Arrived.at(level, p) || level.getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.BedBlock) keep.add(t);
        }
        if (keep.size() != all.length) {
            town.putLongArray(TENTS, keep.stream().mapToLong(Long::longValue).toArray());
            CivicRecord.changed();
        }
        return keep.size();
    }

    /**
     * A house's bed carried in from a tent at the edge, the camp by the heart being empty: the tent struck (one nobody
     * sleeps in, nor calls its own, if there is one) and its bed brought in. Null with no tent to strike.
     */
    @Nullable
    public static Block strikeTent(ServerLevel level, UUID village, java.util.Set<BlockPos> claimed) {
        long[] all = CivicRecord.town(village).getLongArray(TENTS);
        BlockPos pick = null;
        for (int pass = 0; pass < 2 && pick == null; pass++) {
            for (long t : all) {
                BlockPos p = BlockPos.of(t);
                if (!Arrived.at(level, p)) continue;
                net.minecraft.world.level.block.state.BlockState st = level.getBlockState(p);
                if (!(st.getBlock() instanceof net.minecraft.world.level.block.BedBlock) || st.getValue(net.minecraft.world.level.block.BedBlock.OCCUPIED)) continue;
                if (pass == 0 && claimed.contains(p)) continue;
                pick = p;
                break;
            }
        }
        if (pick == null) return null;
        net.minecraft.world.level.block.state.BlockState st = level.getBlockState(pick);
        BlockPos foot = pick.relative(st.getValue(net.minecraft.world.level.block.BedBlock.FACING).getOpposite());
        level.setBlock(foot, Blocks.AIR.defaultBlockState(), 2 | 16);
        level.setBlock(pick, Blocks.AIR.defaultBlockState(), 3);
        Villages.Village town = Villages.get(village);
        if (town != null) Tents.strike(level, town, pick);                   // [seen415]
        tents(level, village);
        return st.getBlock();
    }

    /** How many in the household: a lone hand, a couple, a couple and one or two more. */
    static int household(net.minecraft.util.RandomSource r) {
        int roll = r.nextInt(20);
        return roll < 5 ? 1 : roll < 12 ? 2 : roll < 17 ? 3 : 4;
    }

    /** Past the base: a household drawn by the work sets out, when the town has what draws one and its turn has come. */
    static void draw(ServerLevel level, Villages.Village v, CompoundTag town) {
        UUID id = v.id();
        String why = drawGate(level, v);
        if (why != null) {
            letGoOfSpot(level, v, town);
            return;
        }
        long now = level.getGameTime();
        if (town.contains("drLast") && now >= town.getLong("drLast") && now - town.getLong("drLast") < drawGap(id)) return;
        BlockPos start = startFar(level, v, town);
        if (start == null) return;
        int room = Math.min(AssistantConfig.villageGrowthCap() - Villages.headcount(id) - drawnOnTheRoad(id),
            AssistantConfig.villageWorldCap() - Villages.worldHeadcount());
        boolean trickle = trickling(id);                                    // [tents] past a quarter in tents: a lone hand
        int n = Math.min(trickle ? 1 : household(level.getRandom()), room);
        if (n <= 0) return;
        String pid = Newcomers.outside(level, v, level.getDayTime() / 24000L, n, start, true, true);
        if (pid == null) return;
        town.putLong("drLast", now);
        if (trickle) town.putLong("drTrickle", now);
        CivicRecord.changed();
        LOG.info("[MCA-SETTLERS] {} ({} folk, content {}): a household of {} drawn by the work sets out from {}, {} blocks out; the next in {} ticks",
            Villages.name(id), Villages.headcount(id), Contentment.score(id), n, start.toShortString(),
            (int) Math.sqrt(start.distSqr(v.centre())), drawGap(id));
    }

    /**
     * What a household drawn by the work carries, and no more: two loaves of its own and three for the road, a pocket of
     * seed; a stone tool for the grown, made on the way. Its bedding it lays at the camp when it comes (arrived).
     */
    static void drawnKit(VillageFolkEntity f, boolean child) {
        ItemStack own = new ItemStack(Items.BREAD, 2);
        Homes.keepsake(own, f, Homes.Source.KIT);
        Mint.kit(f, own);
        if (child) return;
        Mint.kit(f, new ItemStack(Items.BREAD, 3));
        Mint.kit(f, new ItemStack(f.getRandom().nextBoolean() ? Items.STONE_AXE : Items.STONE_PICKAXE));
        Mint.kit(f, new ItemStack(Items.WHEAT_SEEDS, 3));
    }

    /** A line for the board and the growth note: newcomers drawn here on the road, or what keeps them away. */
    public static String drawLine(ServerLevel level, Villages.Village v) {
        if (boosting(v.id())) return "settlers sent for: " + onTheRoad(v.id()) + " on the road";
        int road = drawnOnTheRoad(v.id());
        String why = drawGate(level, v);
        if (why == null) return "newcomers drawn by the work: " + road + " on the road, one household every "
            + String.format(java.util.Locale.ROOT, "%.1f", drawGap(v.id()) / 1000.0) + " hours"
            + (com.jrpetty.mcassistant.village.VillageMath.tentScale(homesWanted(v.id()), Villages.headcount(v.id())) > 1.0
                ? " (fewer while the town is short of homes for " + homesWanted(v.id()) + ")" : "");
        return "no newcomers drawn: " + why + (road > 0 ? " (" + road + " still on the road)" : "");
    }

    /** The board's line: "Settlers arriving: 3 on the road." while any are; else, while it is under the base, that it has
     *  sent for them; else null. */
    @Nullable
    public static String boardLine(ServerLevel level, UUID village) {
        int b = base();
        if (b <= 0 || !live(level)) return null;
        int road = onTheRoad(village);
        int heads = Villages.headcount(village);
        if (road > 0) return "Settlers arriving: " + road + " on the road (the town sent word for settlers: " + heads + " folk of the " + b + " it wants).";
        if (heads < b) return "Settlers sent for: " + heads + " folk of the " + b + " the town wants; the next party is on its way.";
        int drawn = drawnOnTheRoad(village);                               // [growth5] past it: drawn by the work
        return drawn > 0 ? "Newcomers on the road: " + drawn + ", drawn by word of the work here." : null;
    }

    /** [growth5] Tests: a household of {@code n} drawn by the work sets out for this town now, from out of sight; its number. */
    @Nullable
    public static String drawnForTests(ServerLevel level, Villages.Village v, int n) {
        BlockPos start = start(level, v);
        if (start == null) start = Visitors.edge(level, v, level.getRandom());
        return start == null ? null : Newcomers.outside(level, v, level.getDayTime() / 24000L, n, start, true, true);
    }

    /** [growth5] Tests: the town's turn for a household drawn by the work, as its round would take it (gate and gap). */
    public static void drawTickForTests(ServerLevel level, Villages.Village v) {
        draw(level, v, CivicRecord.town(v.id()));
    }

    /** [0.380.0] Tests: a party of {@code n} sent for by this town sets out from here; its number. */
    @Nullable
    public static String fromForTests(ServerLevel level, Villages.Village v, int n, BlockPos start) {
        return Newcomers.outside(level, v, level.getDayTime() / 24000L, n, start, true);
    }

    /** [0.380.0] Tests: this party set out so many ticks ago. */
    public static void setOutForTests(ServerLevel level, String pid, long ago) {
        Newcomers.party(pid).putLong("setOut", level.getGameTime() - ago);
    }

    /** Tests: every party of settlers sent to this town (on the road, or taken in), as their records stand (copies). */
    public static java.util.List<CompoundTag> partiesForTests(UUID village) {
        java.util.List<CompoundTag> out = new java.util.ArrayList<>();
        for (String pid : CivicRecord.parties().getAllKeys()) {
            CompoundTag p = Newcomers.party(pid);
            if (p.getBoolean(FLAG) && village.toString().equals(p.getString("target"))) {
                CompoundTag c = p.copy();
                c.putString("pid", pid);
                out.add(c);
            }
        }
        return out;
    }
}
