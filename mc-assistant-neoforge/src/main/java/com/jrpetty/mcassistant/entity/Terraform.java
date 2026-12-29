package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.FoundingPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The ground made ready for a founding, a column at a time: read from the world into the plan
 * (village/FoundingPlan, which decides what the ground is to be), and then cut down, built up,
 * cleared and dressed to it.
 *
 * <p>Only what the world put there is ever touched: earth and rock, what grows on them, and
 * water. Anything else in a column, a single plank or a torch, is somebody's building, and
 * the column is left exactly as it is — read so when the ground is walked, and looked at
 * again the moment before a block is moved, in case somebody built there since.
 *
 * <p>The blocks are set without telling their neighbours (the levelled ground is all moved
 * at once, and a hundred thousand neighbour updates would be the whole of the cost), except
 * a felled tree's logs, so the leaves left hanging off the edge of the work know to fall.
 */
public final class Terraform {

    private Terraform() {}

    /** Sent to watching players, without the neighbours' shapes worked out again. */
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    // ------------------------------------------------------------------ what the world put there

    /** Earth and rock, as the world made it. */
    public static boolean earth(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD)
            || s.is(BlockTags.BASE_STONE_NETHER) || s.is(BlockTags.TERRACOTTA) || s.is(BlockTags.NYLIUM)
            || s.is(net.neoforged.neoforge.common.Tags.Blocks.ORES)
            || s.is(Blocks.GRAVEL) || s.is(Blocks.SUSPICIOUS_GRAVEL) || s.is(Blocks.CLAY)
            || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.SNOW_BLOCK)
            || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.PACKED_ICE) || s.is(Blocks.BLUE_ICE)
            || s.is(Blocks.CALCITE) || s.is(Blocks.DRIPSTONE_BLOCK) || s.is(Blocks.SMOOTH_BASALT)
            || s.is(Blocks.SOUL_SAND) || s.is(Blocks.SOUL_SOIL) || s.is(Blocks.MAGMA_BLOCK)
            || s.is(Blocks.END_STONE) || s.is(Blocks.BEDROCK);
    }

    /** What grows on it, and lies on it: trees, plants, mushrooms, snow. Cleared off the levelled ground. */
    public static boolean growth(BlockState s) {
        if (s.is(BlockTags.LEAVES)) {
            // Leaves somebody set are part of what they built; a tree's are not.
            return !s.hasProperty(LeavesBlock.PERSISTENT) || !s.getValue(LeavesBlock.PERSISTENT);
        }
        if (s.is(BlockTags.LOGS)) {
            // A tree grows logs; stripped logs and bark all round are what a builder makes of them.
            String path = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
            return !path.startsWith("stripped_") && !path.endsWith("_wood") && !path.endsWith("_hyphae");
        }
        return s.is(Blocks.MUSHROOM_STEM) || s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.RED_MUSHROOM_BLOCK)
            || s.is(Blocks.VINE) || s.is(Blocks.COCOA) || s.is(Blocks.BEE_NEST) || s.is(Blocks.BAMBOO)
            || s.is(Blocks.CACTUS) || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.SNOW) || s.is(Blocks.MOSS_CARPET)
            || s.is(Blocks.AZALEA) || s.is(Blocks.FLOWERING_AZALEA) || s.is(Blocks.MANGROVE_ROOTS)
            || s.is(Blocks.MANGROVE_PROPAGULE) || s.is(Blocks.BIG_DRIPLEAF) || s.is(Blocks.BIG_DRIPLEAF_STEM)
            || s.is(Blocks.SMALL_DRIPLEAF) || s.is(Blocks.GLOW_LICHEN) || s.is(Blocks.PUMPKIN) || s.is(Blocks.MELON)
            || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.POINTED_DRIPSTONE) || s.is(Blocks.HANGING_ROOTS)
            || s.is(Blocks.CAVE_VINES) || s.is(Blocks.CAVE_VINES_PLANT) || s.is(Blocks.SPORE_BLOSSOM)
            || s.is(Blocks.CRIMSON_ROOTS) || s.is(Blocks.WARPED_ROOTS) || s.is(Blocks.NETHER_SPROUTS)
            || s.is(Blocks.WEEPING_VINES) || s.is(Blocks.WEEPING_VINES_PLANT) || s.is(Blocks.TWISTING_VINES)
            || s.is(Blocks.TWISTING_VINES_PLANT) || s.is(Blocks.SHROOMLIGHT) || s.is(Blocks.NETHER_WART_BLOCK)
            || s.is(Blocks.WARPED_WART_BLOCK) || s.is(Blocks.CHORUS_PLANT) || s.is(Blocks.CHORUS_FLOWER)
            || s.getBlock() instanceof net.minecraft.world.level.block.BushBlock
            || (s.canBeReplaced() && s.getFluidState().isEmpty());
    }

    /** Water or lava, what grows in it, and the ice on a pond. (A slab or a stair standing in water is built.) */
    static boolean wet(BlockState s) {
        if (s.is(Blocks.ICE) || s.is(Blocks.FROSTED_ICE)) return true;
        if (s.getFluidState().isEmpty()) return false;
        return s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock || s.is(Blocks.SEAGRASS)
            || s.is(Blocks.TALL_SEAGRASS) || s.is(Blocks.KELP) || s.is(Blocks.KELP_PLANT) || s.is(Blocks.BUBBLE_COLUMN)
            || s.is(Blocks.SEA_PICKLE) || s.is(BlockTags.CORALS) || s.is(BlockTags.WALL_CORALS);
    }

    /** Anything at all the world put there, and so never something somebody built. */
    public static boolean natural(BlockState s) {
        return s.isAir() || growth(s) || earth(s) || wet(s);
    }

    /**
     * [own86] A block that is ground in some country and a wall in the rest: terracotta out of the badlands, a snow block off the
     * snow slopes. Somebody built with it there (a desert village's well, a snow house), whatever {@link #natural} makes of it.
     */
    static boolean outOfPlace(net.minecraft.world.level.Level level, BlockPos pos, BlockState s) {
        boolean clay = s.is(BlockTags.TERRACOTTA), snow = s.is(Blocks.SNOW_BLOCK);
        if (!clay && !snow) return false;
        net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> b = level.getBiome(pos);
        if (clay) return !b.is(net.minecraft.tags.BiomeTags.IS_BADLANDS);
        return !(b.is(net.minecraft.world.level.biome.Biomes.SNOWY_SLOPES) || b.is(net.minecraft.world.level.biome.Biomes.GROVE)
            || b.is(net.minecraft.world.level.biome.Biomes.FROZEN_PEAKS) || b.is(net.minecraft.world.level.biome.Biomes.JAGGED_PEAKS)
            || b.is(net.minecraft.world.level.biome.Biomes.ICE_SPIKES));
    }

    // ------------------------------------------------------------------ the surface

    /**
     * The tops a column can have, as the plan keeps them (an index into this). Rock stands for
     * every kind of stone: a face cut into it is left the stone it is.
     */
    private static final Block[] TOPS = {
        Blocks.AIR, Blocks.GRASS_BLOCK, Blocks.PODZOL, Blocks.MYCELIUM, Blocks.COARSE_DIRT, Blocks.DIRT,
        Blocks.SAND, Blocks.RED_SAND, Blocks.SNOW_BLOCK, Blocks.MUD, Blocks.MOSS_BLOCK, Blocks.GRAVEL,
        Blocks.TERRACOTTA, Blocks.CLAY, Blocks.END_STONE, Blocks.NETHERRACK, Blocks.SOUL_SOIL,
        Blocks.CRIMSON_NYLIUM, Blocks.WARPED_NYLIUM, Blocks.STONE };
    /** The index of rock in {@link #TOPS}. */
    static final byte ROCK = (byte) (TOPS.length - 1);

    /** Which of the tops this block is (0 if it is none of them). */
    static byte topOf(BlockState s) {
        if (s.is(Blocks.ROOTED_DIRT)) return 5;
        if (s.is(Blocks.SOUL_SAND)) return 16;
        if (s.is(BlockTags.TERRACOTTA) || s.is(Blocks.RED_SANDSTONE)) return 12;
        for (byte i = 1; i < ROCK; i++) if (s.is(TOPS[i])) return i;
        return earth(s) ? ROCK : 0;
    }

    /** The block for an index of {@link #TOPS}. */
    static Block top(byte i) {
        return i <= 0 || i >= TOPS.length ? Blocks.GRASS_BLOCK : TOPS[i];
    }

    /** By the block's name, as a founding keeps it. */
    static Block byName(String name, Block otherwise) {
        ResourceLocation id = ResourceLocation.tryParse(name);
        if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) return otherwise;
        return BuiltInRegistries.BLOCK.get(id);
    }

    static String name(Block b) {
        return BuiltInRegistries.BLOCK.getKey(b).toString();
    }

    /**
     * The surface the town's ground is dressed in: whichever soil most of the dry ground in the
     * levelled square was (grass on the plains, sand in the desert, podzol in the pine woods),
     * and grass where it was all rock — the folk are going to farm it.
     */
    static Block dominant(Level level, FoundingPlan.Ground g, byte[] tops, int radius) {
        int[] count = new int[TOPS.length];
        for (int i = 0; i < tops.length; i++) {
            if (g.kind[i] != FoundingPlan.LAND || FoundingPlan.reach(g.dx(i), g.dz(i)) > radius) continue;
            if (tops[i] > 0 && tops[i] < ROCK && !bare(TOPS[tops[i]])) count[tops[i]]++;   // [terra10] never snow or gravel
        }
        int best = 0;
        for (int i = 1; i < ROCK; i++) if (count[i] > count[best]) best = i;
        if (best > 0) return TOPS[best] == Blocks.DIRT ? Blocks.GRASS_BLOCK : TOPS[best];
        if (level.dimension() == Level.NETHER) return Blocks.NETHERRACK;
        if (level.dimension() == Level.END) return Blocks.END_STONE;
        return Blocks.GRASS_BLOCK;
    }

    /** What lies under a surface, {@code depth} blocks down: earth under grass, sand and then sandstone under sand. */
    static BlockState under(Block surface, int depth) {
        if (surface == Blocks.SAND) return (depth >= 4 ? Blocks.SANDSTONE : Blocks.SAND).defaultBlockState();
        if (surface == Blocks.RED_SAND) return (depth >= 4 ? Blocks.RED_SANDSTONE : Blocks.RED_SAND).defaultBlockState();
        if (surface == Blocks.TERRACOTTA || surface == Blocks.END_STONE || surface == Blocks.NETHERRACK
                || surface == Blocks.SOUL_SOIL || surface == Blocks.STONE) {
            return surface.defaultBlockState();
        }
        if (surface == Blocks.CRIMSON_NYLIUM || surface == Blocks.WARPED_NYLIUM) return Blocks.NETHERRACK.defaultBlockState();
        if (surface == Blocks.GRAVEL) return (depth >= 2 ? Blocks.STONE : Blocks.GRAVEL).defaultBlockState();
        return (depth >= 4 ? Blocks.STONE : Blocks.DIRT).defaultBlockState();     // [terra10] earth near the top, stone under it
    }

    /**
     * [terra10] The top of a worked column of the edge: its own soil (sand, podzol, terracotta), but grass, or the
     * town's soil, where it was bare rock, snow, gravel, earth, clay or mud, whether it was cut or built up: the bank
     * comes down green to the town and not as a face of stone or dirt.
     */
    static Block edgeTop(Block own, Block townSurface) {
        if (!bare(own)) return own;
        return bare(townSurface) ? Blocks.GRASS_BLOCK : townSurface;
    }

    /** A top no town is dressed in: bare rock, snow, gravel, earth, clay, mud. */
    static boolean bare(Block b) {
        return b == Blocks.STONE || b == Blocks.SNOW_BLOCK || b == Blocks.GRAVEL || b == Blocks.DIRT || b == Blocks.CLAY
            || b == Blocks.MUD;
    }

    /** A surface that a cut can be dressed in (rock is left as the stone it was). */
    private static boolean soil(Block surface) {
        return surface != Blocks.STONE;
    }

    // ------------------------------------------------------------------ reading the ground

    /**
     * Read one column into the plan: the top of its earth (through trees, plants and snow, and
     * under whatever somebody built on it), the water or lava on it, and whether anybody built
     * there. {@code tops} gets what its surface was.
     */
    static void survey(LevelChunk chunk, int minY, int x, int z, FoundingPlan.Ground g, int i, byte[] tops,
                       BlockPos.MutableBlockPos m) {
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
        int floor = Math.max(minY, top - 192);
        boolean built = false;
        int y = top;
        while (y > floor) {
            BlockState s = chunk.getBlockState(m.set(x, y, z));
            if (s.isAir()) { y--; continue; }
            if (wet(s) && !built) {
                boolean lava = s.getFluidState().is(FluidTags.LAVA);
                int surface = y;
                while (y > floor && wet(chunk.getBlockState(m.setY(y)))) y--;
                BlockState bed = chunk.getBlockState(m.setY(y));
                g.fluid[i] = surface;
                g.ground[i] = y;
                g.kind[i] = earth(bed) || growth(bed) ? (lava ? FoundingPlan.LAVA : FoundingPlan.WATER) : FoundingPlan.BUILT;
                if (g.kind[i] == FoundingPlan.BUILT) {                               // [terra10]
                    g.cover[i] = y;
                    g.made[i] |= madeBy(chunk, m.setY(y), bed);
                }
                tops[i] = topOf(bed);
                return;
            }
            if (growth(s) || SiteWork.townChest(chunk, m, s)) { y--; continue; }   // [build5] a work chest goes down with the ground
            if (earth(s)) {
                g.ground[i] = y;
                g.kind[i] = built ? FoundingPlan.BUILT : FoundingPlan.LAND;
                tops[i] = topOf(s);
                return;
            }
            // Water in somebody's pool, a path, a floor, a wall: built. The earth under it is still
            // looked for, so the ground round it is held to that height.
            if (!built) g.cover[i] = y;                                          // [terra10] the top of what is built
            g.made[i] |= madeBy(chunk, m, s);                                    // [terra10] and who could have made it
            built = true;
            y--;
        }
        // No earth at all under it (the void off an island, a shaft to nowhere): left as it is.
        g.ground[i] = y;
        g.kind[i] = built ? FoundingPlan.BUILT : FoundingPlan.OUTSIDE;
        tops[i] = 0;
    }

    /**
     * [terra10] Who could have made a block that is not earth, plant or water (FoundingPlan.MADE_*): the world (raw
     * ore, the stone of lava meeting water, a cave's crystals, moss and sculk), an old mine (rails and cobwebs, and the
     * boards, fences and lights that go with them only where a mine's rails or webs are), or anybody (everything
     * else, and any block the town knows a player set down: PlayerBlocks).
     */
    static byte madeBy(LevelChunk chunk, BlockPos pos, BlockState s) {
        if (chunk.getLevel() instanceof ServerLevel sl && PlayerBlocks.placed(sl, pos)) return FoundingPlan.MADE_ANYBODY;
        if (s.is(Blocks.RAIL) || s.is(Blocks.POWERED_RAIL) || s.is(Blocks.DETECTOR_RAIL) || s.is(Blocks.COBWEB)) return FoundingPlan.MADE_MINE;
        if (s.is(BlockTags.PLANKS) || s.is(BlockTags.WOODEN_FENCES) || s.is(BlockTags.LOGS) || s.is(Blocks.TORCH)
                || s.is(Blocks.WALL_TORCH) || s.is(Blocks.LANTERN) || s.is(Blocks.CHAIN)) return FoundingPlan.MADE_TIMBER;
        if (s.is(Blocks.RAW_IRON_BLOCK) || s.is(Blocks.RAW_COPPER_BLOCK) || s.is(Blocks.RAW_GOLD_BLOCK)
                || s.is(Blocks.COBBLESTONE) || s.is(Blocks.MOSSY_COBBLESTONE) || s.is(Blocks.COBBLED_DEEPSLATE)
                || s.is(Blocks.OBSIDIAN) || s.is(Blocks.CRYING_OBSIDIAN) || s.is(Blocks.BASALT) || s.is(Blocks.BLACKSTONE)
                || s.is(Blocks.INFESTED_STONE) || s.is(Blocks.INFESTED_DEEPSLATE) || s.is(Blocks.INFESTED_COBBLESTONE)
                || s.is(Blocks.AMETHYST_BLOCK) || s.is(Blocks.BUDDING_AMETHYST) || s.is(Blocks.AMETHYST_CLUSTER)
                || s.is(Blocks.LARGE_AMETHYST_BUD) || s.is(Blocks.MEDIUM_AMETHYST_BUD) || s.is(Blocks.SMALL_AMETHYST_BUD)
                || s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.SCULK) || s.is(Blocks.SCULK_VEIN) || s.is(Blocks.SCULK_SENSOR)
                || s.is(Blocks.SCULK_SHRIEKER) || s.is(Blocks.SCULK_CATALYST) || s.is(Blocks.DRIPSTONE_BLOCK)
                || s.is(Blocks.POINTED_DRIPSTONE) || s.is(Blocks.GLOW_LICHEN) || s.is(Blocks.ICE)
                || s.is(net.neoforged.neoforge.common.Tags.Blocks.STONES)) return FoundingPlan.MADE_WORLD;
        return FoundingPlan.MADE_ANYBODY;
    }

    /** The top of the earth here, looking through trees, plants, snow and anything set on it. Loaded ground only. */
    public static int groundY(ServerLevel level, int x, int z) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return Integer.MIN_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
        int floor = Math.max(level.getMinBuildHeight(), y - 192);
        while (y > floor) {
            BlockState s = chunk.getBlockState(m.set(x, y, z));
            if (earth(s) || (wet(s) && !s.getFluidState().isEmpty() && s.getFluidState().isSource())) return y;
            y--;
        }
        return y;
    }

    /** The first thing in this column that keeps it from being worked (somebody's), by name. For the log. */
    static String inTheWay(LevelChunk chunk, int x, int z, int ground, int target) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
        for (int y = top; y > Math.min(target, ground); y--) {
            BlockState s = chunk.getBlockState(m.set(x, y, z));
            if (!natural(s)) return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath() + " (y=" + y + ")";
        }
        return "nothing";
    }

    /**
     * Whether a column of the levelled square wants working again: its ground off the level, a
     * hollow (air, water, something growing, sand that would fall) within five of its top, its top
     * not the town's soil where the town's soil goes, or something growing on it.
     */
    static boolean wantsWork(ServerLevel level, LevelChunk chunk, int x, int z, int ground, int target, Block surface,
                             boolean square) {
        if (ground != target) return true;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockState top = chunk.getBlockState(m.set(x, target, z));
        if (natural(top) && !top.is(Blocks.BEDROCK) && !top.is(surface)
                && (top.isAir() || wet(top) || growth(top) || (square && soil(surface) && topOf(top) != 0))) return true;
        if (GroundWork.seal(level, chunk, x, z, target, surface, true, null) > 0) return true;   // [terra10] solid twelve deep
        BlockState on = chunk.getBlockState(m.set(x, target + 1, z));
        return !on.isAir() && natural(on) && (growth(on) || wet(on));
    }

    // ------------------------------------------------------------------ [organic] the earthworks' book

    /**
     * [organic] The earth a works moves, kept, and paid for block by block. Every block of the land's own earth or rock it cuts
     * away goes on its spoil heap ({@link #cut}); every block it lays (fill, a cave sealed, a cut's face closed, a terrace's
     * wall) is paid for before it is laid ({@link #payOne}): out of the spoil, else a spit dug out of its borrow pit (a quarry
     * scar opened in the natural ground just outside the town's worked ground, on the high side, stepped in as it deepens),
     * else a block of earth or rubble out of the town's stores. With none of those the block is not laid: the column waits
     * for the next pass, a little lower, and nothing is ever laid unpaid. Swapping one natural block for another in place
     * (a top dressed, sand under a top made firm, a bank faced in stone) is the same block worked, not a block laid.
     */
    public static final class Earthworks {
        public long cut, laid, fromStores, borrowed, unpaid, spoilUsed;
        /** Where the works is, how far round it the borrow pit keeps off, and which town's stores pay last. */
        @javax.annotation.Nullable public BlockPos heart;
        public int clear;
        @javax.annotation.Nullable public java.util.UUID village;
        public String what = "earthworks";
        // The borrow pit: its centre, its top, the layer and cell it has dug to, and the pits used up.
        @javax.annotation.Nullable BlockPos pit;
        int pitLayer, pitCell, pitsOpened, quarries;
        public final java.util.List<BlockPos> pits = new java.util.ArrayList<>();

        /** Set up for a works round {@code heart}, its pit outside {@code clear} blocks of it, {@code village}'s stores last. */
        public Earthworks at(BlockPos heart, int clear, @javax.annotation.Nullable java.util.UUID village, String what) {
            this.heart = heart;
            this.clear = clear;
            this.village = village;
            this.what = what;
            return this;
        }
    }

    /** The book of the works now shaping (the server thread's), or null: shape() writes into it. */
    @javax.annotation.Nullable private static Earthworks book;

    /** Open a works' book for the span of its shaping; returns the one it replaces, to be put back with {@link #close}. */
    @javax.annotation.Nullable
    public static Earthworks open(@javax.annotation.Nullable Earthworks e) {
        Earthworks was = book;
        book = e;
        return was;
    }

    public static void close(@javax.annotation.Nullable Earthworks was) {
        book = was;
    }

    /** A block of the land's earth cut away by a works outside shape(), onto the open book's spoil heap. */
    public static void cut(int n) {
        if (book != null && n > 0) book.cut += n;
    }

    /** [organic] One block about to be laid, paid for: true if it was (and is booked as laid), false if there is nothing to
     *  pay with (then it must not be laid). No book open (no works keeping one): nothing to keep, true. */
    public static boolean payOne(ServerLevel level) {
        Earthworks e = book;
        if (e == null) return true;
        if (e.cut > e.spoilUsed) {                                              // the cut's own spoil first
            e.spoilUsed++;
            e.laid++;
            return true;
        }
        if (borrow(level, e)) {                                                  // then the borrow pit
            e.laid++;
            return true;
        }
        Villages.Village v = e.village == null ? null : Villages.get(e.village);
        if (v != null && !TownLod.away(v.id()) && TownWork.take(level, v, GroundCrew.FILL_STUFF, 1)) {
            e.fromStores++;
            e.laid++;
            return true;
        }
        e.unpaid++;                                                              // wanted, and left unlaid
        return false;
    }

    /** The book's tally, for the log and the town's books: never anything laid unpaid (the left-undone count is what waits). */
    public static void settle(ServerLevel level, @javax.annotation.Nullable Villages.Village v, Earthworks e, String what) {
        Mint.placed(what, true, (int) Math.min(Integer.MAX_VALUE, e.laid));
        com.mojang.logging.LogUtils.getLogger().info("[MCA-ORGANIC] {}: {}: cut {}, laid {} ({} of it dug from {} borrow pit(s) over {} cell(s), {} out of the stores), "
            + "0 unpaid; {} left undone for want of earth", v == null ? "-" : Villages.name(v.id()), what, e.cut, e.laid, e.borrowed,
            e.quarries, e.pitsOpened, e.fromStores, e.unpaid);
        if (v != null && e.borrowed > 0 && !e.pits.isEmpty()) {
            Villages.tell(v.id(), level.getDayTime() / 24000L, "the ground was made up with " + e.borrowed + " blocks of earth and stone dug from "
                + (e.quarries <= 1 ? "a pit" : e.quarries + " pits") + " outside the town");
        }
        e.cut = Math.max(0, e.cut - e.spoilUsed);
        e.spoilUsed = 0;
        e.laid = 0;
        e.fromStores = 0;
        e.borrowed = 0;
        e.unpaid = 0;
    }

    // ------------------------------------------------------------------ [organic] the borrow pit

    /** [organic] Every borrow pit opened this session, where (the tests, the log). */
    public static final java.util.List<BlockPos> PITS = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** How wide the borrow pit opens at its top (its half width), and how deep it is dug (stepping in a block every two). */
    static final int PIT_HALF = 4, PIT_DEEP = 8;

    /** One block dug out of the works' borrow pit (a new pit opened where the last is spent). True if one was. */
    static boolean borrow(ServerLevel level, Earthworks e) {
        if (e.heart == null) return false;
        for (int tries = 0; tries < 4; tries++) {
            if (e.pit == null && !openPit(level, e)) return false;
            if (digPit(level, e)) {
                e.borrowed++;
                return true;
            }
            e.pit = null;
        }
        return false;
    }

    /** Is this a block the pit may dig: the land's own earth or rock, never anything built, nothing wet beside it. */
    private static boolean diggable(ServerLevel level, BlockPos p, BlockState s) {
        if (!earth(s) || s.is(Blocks.BEDROCK) || !natural(s) || com.jrpetty.mcassistant.entity.PlayerBlocks.placed(level, p)) return false;
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            if (!level.getFluidState(p.relative(d)).isEmpty()) return false;
        }
        return true;
    }

    /** A pit opened on the high, open, natural ground just outside the works: false if there is nowhere. Once one is
     *  open, a spent pit is worked on into the open ground beside it (away from the town where it can), so the works
     *  leaves one quarry spreading over the hillside and not a ring of holes; only where it can spread nowhere is a
     *  fresh pit opened elsewhere round the town. */
    private static boolean openPit(ServerLevel level, Earthworks e) {
        BlockPos h = e.heart;
        BlockPos best = null;
        double bestScore = -1e9;
        int step = 2 * PIT_HALF + 1, least = e.clear + PIT_HALF + 4;
        // The quarry worked on: the cells beside its pits, kept round its first (a broad working, not a trench).
        BlockPos first = e.pits.isEmpty() ? null : e.pits.get(0);
        for (BlockPos o : e.pits) {
            for (int[] d : new int[][] { { step, 0 }, { -step, 0 }, { 0, step }, { 0, -step } }) {
                int x = o.getX() + d[0], z = o.getZ() + d[1];
                if (Math.hypot(x - h.getX(), z - h.getZ()) < least) continue;
                boolean taken = false;
                for (BlockPos q : e.pits) if (q.getX() == x && q.getZ() == z) taken = true;
                if (taken) continue;
                int g = pitSite(level, x, z);
                if (g == Integer.MIN_VALUE) continue;
                double score = -Math.hypot(x - first.getX(), z - first.getZ()) + 0.3 * Math.hypot(x - h.getX(), z - h.getZ())
                    + (g - h.getY()) * 2.0;
                if (score > bestScore) { bestScore = score; best = new BlockPos(x, g, z); }
            }
        }
        // Else a fresh pit on the rings round the works.
        boolean fresh = best == null;
        for (int ring = least; fresh && ring <= e.clear + PIT_HALF + 40; ring += 6) {
            for (int k = 0; k < 24; k++) {
                double a = Math.toRadians(k * 15.0 + ring * 7);
                int x = h.getX() + (int) Math.round(Math.cos(a) * ring), z = h.getZ() + (int) Math.round(Math.sin(a) * ring);
                BlockPos c = new BlockPos(x, 0, z);
                boolean near = false;
                for (BlockPos o : e.pits) if (o.distManhattan(c) < 2 * PIT_HALF + 3) near = true;
                if (near) continue;
                int g = pitSite(level, x, z);
                if (g == Integer.MIN_VALUE) continue;
                // The high side (a knoll cut into reads as a quarry face), and not too far off.
                double score = (g - h.getY()) * 2.0 - ring * 0.15;
                if (score > bestScore) { bestScore = score; best = new BlockPos(x, g, z); }
            }
            if (best != null && ring >= least + 12) break;
        }
        if (best == null) return false;
        e.pit = best;
        e.pitLayer = 0;
        e.pitCell = 0;
        e.pits.add(best);
        PITS.add(best);
        e.pitsOpened++;
        if (fresh) e.quarries++;
        com.mojang.logging.LogUtils.getLogger().info("[MCA-ORGANIC] {}: a borrow pit {} at {}", e.what,
            fresh ? "opened" : "worked on", best.toShortString());
        return true;
    }

    /** The ground's height at a pit's centre if a pit may be dug there (open natural ground all round, no water, no
     *  tree, no town's ground but open land, not too steep), else MIN_VALUE. */
    private static int pitSite(ServerLevel level, int x, int z) {
        if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return Integer.MIN_VALUE;
        int g = groundY(level, x, z);
        if (g == Integer.MIN_VALUE) return g;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int dx = -PIT_HALF - 1; dx <= PIT_HALF + 1; dx++) {
            for (int dz = -PIT_HALF - 1; dz <= PIT_HALF + 1; dz++) {
                int gx = x + dx, gz = z + dz;
                if (level.getChunkSource().getChunkNow(gx >> 4, gz >> 4) == null) return Integer.MIN_VALUE;
                int gy = groundY(level, gx, gz);
                if (gy == Integer.MIN_VALUE) return Integer.MIN_VALUE;
                if (Math.abs(dx) <= PIT_HALF && Math.abs(dz) <= PIT_HALF) {      // the slope of its own ground (a dug edge beside is fine)
                    lo = Math.min(lo, gy);
                    hi = Math.max(hi, gy);
                }
                BlockPos top = new BlockPos(gx, gy, gz);
                BlockState ts = level.getBlockState(top), over = level.getBlockState(top.above());
                if (!earth(ts) || !natural(ts) || !level.getFluidState(top.above()).isEmpty() || over.is(BlockTags.LOGS)
                        || over.is(BlockTags.LEAVES) || !natural(over) && !over.isAir()) return Integer.MIN_VALUE;
                Villages.Village town = TownBlocks.townAt(level, top);
                if (town != null && TownBlocks.zone(level, town, top) != TownBlocks.Zone.OPEN) return Integer.MIN_VALUE;
            }
        }
        return hi - lo > 6 ? Integer.MIN_VALUE : g;
    }

    /** The next block of the pit dug: its layers taken top down, each a ring narrower every two (a stepped quarry's sides). */
    private static boolean digPit(ServerLevel level, Earthworks e) {
        BlockPos c = e.pit;
        while (e.pitLayer < PIT_DEEP) {
            int r = PIT_HALF - e.pitLayer / 2;
            int side = 2 * r + 1, cells = side * side;
            int y = c.getY() - e.pitLayer;
            while (e.pitCell < cells) {
                int i = e.pitCell;
                int dx = i % side - r, dz = i / side - r;
                int x = c.getX() + dx, z = c.getZ() + dz;
                if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) { e.pitCell++; continue; }
                // The highest block of the column still standing at or over this layer, dug first.
                int top = groundY(level, x, z);
                if (top == Integer.MIN_VALUE || top < y) { e.pitCell++; continue; }
                BlockPos p = new BlockPos(x, top, z);
                BlockState s = level.getBlockState(p);
                if (!diggable(level, p, s)) { e.pitCell++; continue; }
                BlockState over = level.getBlockState(p.above());
                if (over.is(BlockTags.LOGS) || over.is(BlockTags.LEAVES)) { e.pitCell++; continue; }
                if (!over.isAir() && (growth(over) || over.is(Blocks.SNOW))) level.setBlock(p.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                if (top == y) e.pitCell++;
                return true;
            }
            e.pitLayer++;
            e.pitCell = 0;
        }
        return false;
    }

    // ------------------------------------------------------------------ working a column

    /** How deep the town's own ground is made solid: its top and four of earth under it. */
    public static final int SOLID_DEPTH = 5;

    /**
     * Bring one column from {@code ground} (its earth's top) to {@code target}: everything above
     * the new height cleared away, earth built up to it in the land's own soil, and a cut top
     * dressed in {@code surface} with earth under it. {@code levelled}: the column is inside the
     * town's square itself, so what grows on it is cleared even where its height is right.
     * Returns the blocks changed, or -1 if anything built stands in the way (and then nothing
     * is changed at all).
     */
    static int shape(ServerLevel level, LevelChunk chunk, int x, int z, int ground, int target, boolean levelled,
                     Block surface) {
        return shape(level, chunk, x, z, ground, target, levelled, surface, null);
    }

    /** [terra10] The same, the logs and leaves it takes noted in {@code felling}, for their trees to be felled whole. */
    static int shape(ServerLevel level, LevelChunk chunk, int x, int z, int ground, int target, boolean levelled,
                     Block surface, @javax.annotation.Nullable GroundWork.Felling felling) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
        // Look first: one thing built in the way and the whole column is left be.
        java.util.List<SiteWork.Carried> chests = new java.util.ArrayList<>();      // [build5] the town's work chests, carried
        for (int y = top; y > target; y--) {
            BlockState s0 = chunk.getBlockState(m.set(x, y, z));
            if (!natural(s0) && !SiteWork.townChest(chunk, m, s0) && !s0.is(Blocks.DIRT_PATH)) return -1;   // [city26] a trodden path is ground
        }
        for (int y = ground + 1; y <= target; y++) {
            BlockState s0 = chunk.getBlockState(m.set(x, y, z));
            if (!natural(s0) && !SiteWork.townChest(chunk, m, s0) && !s0.is(Blocks.DIRT_PATH)) return -1;
        }
        if (!levelled && target == ground && top <= ground) return 0;
        // [integrity] Nothing cut or banked under a building, its doorway or the way in to it.
        BlockPos probe = new BlockPos(x, target, z);
        Villages.Village town = TownBlocks.townAt(level, probe);
        if (town != null && (!TownBlocks.mayPlace(level, town, probe, TownBlocks.Why.TERRAFORM)
                || !TownBlocks.mayPlace(level, town, probe.above(), TownBlocks.Why.TERRAFORM))) return -1;
        int changed = 0;
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int y = ground + 1; y <= top; y++) {                                   // [build5] lift the chests out first
            BlockState s0 = chunk.getBlockState(m.set(x, y, z));
            if (SiteWork.townChest(chunk, m, s0)) chests.add(SiteWork.lift(level, m.immutable()));
        }
        for (int y = top; y > target; y--) {
            BlockState s = chunk.getBlockState(m.set(x, y, z));
            if (s.isAir()) continue;
            // A felled tree's logs tell their leaves, so what is left hanging off the edge falls;
            // [terra10] or, where the founding fells its trees whole, noted for that (and nothing told, nothing dropped).
            boolean tree = s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.is(Blocks.VINE);
            if (felling != null && tree) felling.note(m.immutable());
            if (book != null && !tree && earth(s)) book.cut++;                 // [organic] the land's earth, kept to fill with
            level.setBlock(m, air, felling == null && s.is(BlockTags.LOGS) ? Block.UPDATE_ALL : QUIET);
            changed++;
        }
        // [organic] The fill paid for first, block by block from the bottom (the spoil, the borrow pit, the stores): the column
        // is raised only as far as was paid for, and the rest waits for a later pass.
        if (book != null && target > ground) {
            int paidTo = ground;
            for (int y = ground + 1; y <= target && payOne(level); y++) paidTo = y;
            target = paidTo;
        }
        for (int y = ground + 1; y <= target; y++) {
            BlockState want = y == target ? surface.defaultBlockState() : under(surface, target - y);
            if (felling != null) {                                               // [terra10] a tree buried by the fill: felled whole
                BlockState was = chunk.getBlockState(m.set(x, y, z));
                if (was.is(BlockTags.LOGS) || was.is(BlockTags.LEAVES) || was.is(Blocks.VINE)) felling.note(m.immutable());
            }
            level.setBlock(m.set(x, y, z), want, QUIET);
            changed++;
        }
        if (target <= ground) {
            BlockState at = chunk.getBlockState(m.set(x, target, z));
            boolean cut = target < ground;
            boolean dress;
            if (!natural(at) || at.is(Blocks.BEDROCK)) dress = false;          // something buried: left be
            else if (at.isAir() || wet(at)) dress = true;                      // a cave or a spring under a cut: closed over
            else if (!soil(surface) || at.is(surface)) dress = false;          // rock left rock; the right soil already
            else dress = cut || (levelled && topOf(at) != 0);                  // a cut, or any other earth in the square
            if (dress && (at.isAir() || wet(at)) && !payOne(level)) dress = false;   // [organic] a hollow closed over, paid for
            if (dress) {
                // Sand or gravel over a hollow would fall into it: its stone instead.
                boolean falls = surface.defaultBlockState().getBlock() instanceof net.minecraft.world.level.block.FallingBlock;
                level.setBlock(m, at.isAir() && falls ? under(surface, 4) : surface.defaultBlockState(), QUIET);
                changed++;
                for (int d = 1; d <= 2 && cut && soil(surface); d++) {
                    BlockState below = chunk.getBlockState(m.set(x, target - d, z));
                    // Rock under a cut gets earth over it; a hollow under it (somebody's cellar?) is left.
                    if (topOf(below) == ROCK && !below.is(Blocks.BEDROCK)) {
                        level.setBlock(m, under(surface, d), QUIET);
                        changed++;
                    }
                }
            }
        }
        // The town's ground is solid five deep, the square and every column of its sloped edge that
        // was worked: its top and four of earth under it, whatever the land had there. A cave, a
        // spring, a pocket of sand over a hollow, a buried root or a stump under the new top is
        // filled in the land's own earth (dirt under grass, sandstone under sand), so nothing a
        // builder sets on it sinks, nobody steps through it into a cave, and nothing falls. Stone,
        // ore and earth already there are kept; the world's floor and anything somebody buried are
        // left be. (In the square the top is dressed in the town's soil too; the edge keeps its own.)
        if (levelled || changed > 0) {
            BlockState topNow = chunk.getBlockState(m.set(x, target, z));
            boolean hollowTop = topNow.isAir() || wet(topNow) || growth(topNow);
            if (natural(topNow) && !topNow.is(Blocks.BEDROCK) && !topNow.is(surface)
                    && (hollowTop || (levelled && soil(surface) && topOf(topNow) != 0)) && (!hollowTop || payOne(level))) {
                level.setBlock(m, surface.defaultBlockState(), QUIET);
                changed++;
            }
            int sealed = GroundWork.seal(level, chunk, x, z, target, surface, false, felling);   // [terra10] solid twelve deep
            changed += sealed;                                                   // [organic] each paid for (GroundWork.seal)
            // [terra10] Sand or gravel's stone set for a top over a hollow (above): the hollow filled now, its own top on it.
            BlockState set = chunk.getBlockState(m.set(x, target, z));
            if (surface.defaultBlockState().getBlock() instanceof net.minecraft.world.level.block.FallingBlock
                    && set.is(under(surface, 4).getBlock()) && !set.is(surface)) {
                BlockState below = chunk.getBlockState(m.set(x, target - 1, z));
                if (!below.isAir() && below.getFluidState().isEmpty() && !(below.getBlock() instanceof net.minecraft.world.level.block.FallingBlock && !under(surface, 1).is(below.getBlock()))) {
                    level.setBlock(m.set(x, target, z), surface.defaultBlockState(), QUIET);
                }
            }
        }
        if (target < ground) {
            int faced = GroundWork.faces(level, x, z, target, ground);           // [terra10] the cut's sides closed
            changed += faced;                                                    // [organic] each paid for (GroundWork.faces)
        }
        for (SiteWork.Carried c : chests) SiteWork.setDown(level, new BlockPos(x, target + 1, z), c);   // [build5] on the new ground
        // Grass that had snow lying on it, cleared: green again (its neighbours were not told).
        BlockState now = chunk.getBlockState(m.set(x, target, z));
        if (changed > 0 && now.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.SNOWY)
                && now.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SNOWY)) {
            level.setBlock(m, now.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SNOWY, false), QUIET);
        }
        return changed;
    }
}
