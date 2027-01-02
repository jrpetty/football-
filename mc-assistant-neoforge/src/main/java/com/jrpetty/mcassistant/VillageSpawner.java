package com.jrpetty.mcassistant;

import com.jrpetty.mcassistant.entity.Names;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Settlements that were already there.
 *
 * <p>Villages are placed on a grid the same way the game places its own
 * structures: one candidate spot per cell, its exact position decided by the
 * world seed, so the same world always grows the same settlements and no two
 * end up on top of each other. When the chunk holding a candidate spot loads
 * for the first time and the ground there is worth living on, a village is
 * founded — thirty to forty folk (villageMinFolk to villageMaxFolk), a chest of
 * the things you cannot start without, and nothing else. From that moment nobody
 * helps them again, but for the settlers a village under villageSettlerBase sends
 * for (entity/Settlers). [grow54] It was eight to twelve: too few hands to build,
 * farm and staff the trades at once, and such a village sat at its founding size
 * for a week and more.
 *
 * <p>They are given exactly enough to begin: food to live on while the first
 * field is dug, an axe and a pick so the first tree and the first stone are
 * possible, and seeds, saplings, torches and a crafting table in a chest. Every
 * single thing after that — the farm, the tools, the smeltery, the houses — is
 * theirs to earn.
 */
public final class VillageSpawner {

    private VillageSpawner() {}

    /** Chunks a village keeps awake around itself, so it grows whether or not
     *  anybody is watching. Four is a comfortable settlement's worth. */
    public static final int LOADED_RADIUS = 4;

    /** The most a grown settlement ever keeps awake. Releasing is always done
     *  at THIS radius rather than whatever the village had reached, because a
     *  release that is one ring short of what was taken strands those chunks
     *  ticking for the rest of the world's life — and releasing a chunk nobody
     *  forced is free. */
    public static final int MAX_LOADED_RADIUS = 24;   // the config's ceiling

    /**
     * How much ground a settlement keeps awake, which has to grow with the
     * settlement. Eight folk fit on one hillside; twenty do not, and a plot
     * outside the loaded ring is a plot nobody works while you are away —
     * which is the one thing these villages are FOR.
     *
     * <p>Derived from how far the plots actually go, not guessed beside it.
     * See VillageMath, and the tests that hold the two together.
     */
    public static int loadedRadiusFor(int folk) {
        return com.jrpetty.mcassistant.village.VillageMath.loadedRadiusChunks(
            folk, AssistantConfig.villageLoadedChunks());
    }

    /** Cells we have already settled or ruled out this session, so a chunk that
     *  loads and unloads repeatedly is not re-examined every time. */
    private static final Set<Long> CONSIDERED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** A cell whose anchor chunk has loaded, waiting for the world to settle. */
    private record Cell(ServerLevel level, long key, BlockPos anchor, long readyAt) {}

    private static final java.util.concurrent.ConcurrentLinkedQueue<Cell> WAITING =
        new java.util.concurrent.ConcurrentLinkedQueue<>();
    private static final Set<Long> QUEUED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** How long a cell waits after its chunk loads before anybody looks at it:
     *  long enough for the folk of a village that is ALREADY there (saved in
     *  those chunks, loaded a moment after the chunk itself) to be found — a
     *  restart used to found every natural village a second time on top of
     *  itself. */
    private static final long SETTLE_TICKS = 200L;

    /** Forget everything remembered this session. For tests and world changes. */
    public static void resetForTests() {
        CONSIDERED.clear();
        WAITING.clear();
        QUEUED.clear();
        SPOTS.clear();
        ASKS.clear();
        ASKED.clear();
    }

    /**
     * A chunk has loaded: if it holds the anchor of a village cell, WRITE THAT
     * DOWN and nothing else. This event fires inside the chunk's own loading —
     * for a freshly generated chunk, inside its FULL step — and reading the
     * height of a neighbouring chunk from here, or forcing a chunk ticket,
     * waits on a chunk that cannot finish until this handler returns. The whole
     * of the looking, and the founding, happens from the server tick.
     */
    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        com.jrpetty.mcassistant.Guard.run("natural-village chunk watch", () -> onChunkLoadGuarded(event));
    }

    private static void onChunkLoadGuarded(ChunkEvent.Load event) {
        if (!AssistantConfig.naturalVillages()) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (level.dimension() != Level.OVERWORLD) return;

        ChunkPos chunk = event.getChunk().getPos();
        int spacing = Math.max(256, AssistantConfig.villageSpacing());
        int cellX = Math.floorDiv(chunk.getMinBlockX(), spacing);
        int cellZ = Math.floorDiv(chunk.getMinBlockZ(), spacing);
        long cellKey = (long) cellX * 4294967311L + cellZ;
        if (CONSIDERED.contains(cellKey) || QUEUED.contains(cellKey)) return;
        if (!inACluster(level, cellX, cellZ)) return;   // most of the map is empty on purpose

        // [apart433] Its spot is worked out once a cell, from the server tick (it asks the world where the villagers' villages are).
        BlockPos anchor = SPOTS.get(cellKey);
        if (anchor == null) {
            if (ASKED.add(cellKey)) ASKS.add(new Ask(level, cellKey, cellX, cellZ, spacing));
            return;
        }
        // Only the chunk that actually contains the anchor does the work, so
        // this costs one comparison for every other chunk in the cell.
        if ((anchor.getX() >> 4) != chunk.x || (anchor.getZ() >> 4) != chunk.z) return;
        if (!QUEUED.add(cellKey)) return;
        WAITING.add(new Cell(level, cellKey, anchor, level.getGameTime() + SETTLE_TICKS));
    }

    /** One cell a second, from the server tick, once its wait is over. */
    @SubscribeEvent
    public static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        com.jrpetty.mcassistant.Guard.run("natural-village founding", () -> onServerTickGuarded(event));
    }

    /**
     * [apart433] The next cell asked after: its spot worked out, and looked at in a while if its ground is in the world already (its chunk may
     * have loaded before anybody knew it was the one).
     */
    private static void place(net.minecraft.server.MinecraftServer server) {
        Ask a = ASKS.poll();
        if (a == null) return;
        ASKED.remove(a.key());
        boolean ours = false;
        for (ServerLevel l : server.getAllLevels()) if (l == a.level()) { ours = true; break; }
        if (!ours || CONSIDERED.contains(a.key()) || QUEUED.contains(a.key())) return;
        BlockPos spot = spotFor(a.level(), a.cellX(), a.cellZ(), a.spacing());
        if (com.jrpetty.mcassistant.entity.Arrived.here(a.level(), spot.getX() >> 4, spot.getZ() >> 4) && QUEUED.add(a.key())) {
            WAITING.add(new Cell(a.level(), a.key(), spot, a.level().getGameTime() + SETTLE_TICKS));
        }
    }

    private static void onServerTickGuarded(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 5 == 0) place(event.getServer());
        if (event.getServer().getTickCount() % 20 != 0) return;
        Cell c = WAITING.peek();
        if (c == null || c.readyAt() > c.level().getGameTime()) return;
        WAITING.poll();
        QUEUED.remove(c.key());
        boolean ours = false;
        for (ServerLevel l : event.getServer().getAllLevels()) {
            if (l == c.level()) { ours = true; break; }
        }
        if (!ours || CONSIDERED.contains(c.key())) return;

        ServerLevel level = c.level();
        BlockPos anchor = c.anchor();
        // Not loaded any more: leave it. It is queued again the next time the
        // chunk loads, and reading it now would only load it for us.
        if (!com.jrpetty.mcassistant.entity.Arrived.here(level, anchor.getX() >> 4, anchor.getZ() >> 4)) return;
        if (Villages.nearest(level, anchor) != null || folkNearby(level, anchor)
                || com.jrpetty.mcassistant.entity.Founding.near(level, anchor, Villages.VILLAGE_RANGE * 2)) {
            CONSIDERED.add(c.key());               // somebody already lives here, or its ground is being made ready
            return;
        }
        // [apart433] A cell whose spot was moved off the villagers' ground may have its village already, founded where the spot was before.
        int across = Math.max(256, AssistantConfig.villageSpacing());
        int ownX = Math.floorDiv(anchor.getX(), across), ownZ = Math.floorDiv(anchor.getZ(), across);
        if (!anchor.equals(anchorFor(level, ownX, ownZ, across))) {
            for (Villages.Village v : Villages.every()) {
                if (v.dim().equals(level.dimension()) && Math.floorDiv(v.centre().getX(), across) == ownX && Math.floorDiv(v.centre().getZ(), across) == ownZ) {
                    CONSIDERED.add(c.key());
                    return;
                }
            }
            for (java.util.UUID id : com.jrpetty.mcassistant.village.Ledger.towns()) {                    // (or in the books, nobody of it about yet)
                for (com.jrpetty.mcassistant.village.Ledger.Building b : com.jrpetty.mcassistant.village.Ledger.buildings(id)) {
                    if (Math.floorDiv(b.anchor().getX(), across) == ownX && Math.floorDiv(b.anchor().getZ(), across) == ownZ) {
                        CONSIDERED.add(c.key());
                        return;
                    }
                }
            }
        }
        // [0.381.0] Nor the ground round it, read next (the flattest spot thirty-two blocks about, and twelve more round that): the
        // anchor's own chunk is often the last ring a walking player has loaded, and its neighbours were made there and then,
        // the server standing still meanwhile. Looked at again in five seconds, as long as the anchor stays loaded.
        for (int cx = anchor.getX() - 44 >> 4; cx <= anchor.getX() + 44 >> 4; cx++) {
            for (int cz = anchor.getZ() - 44 >> 4; cz <= anchor.getZ() + 44 >> 4; cz++) {
                if (com.jrpetty.mcassistant.entity.Arrived.here(level, cx, cz)) continue;
                if (QUEUED.add(c.key())) WAITING.add(new Cell(level, c.key(), anchor, level.getGameTime() + 100L));
                return;
            }
        }
        BlockPos ground = groundAt(level, anchor.getX(), anchor.getZ());
        CONSIDERED.add(c.key());                    // from a tick, the answer is final
        if (ground == null) return;
        // The flattest dry ground about here, not just wherever the grid fell.
        BlockPos flat = com.jrpetty.mcassistant.entity.Land.flattest(level, ground, 32);
        if (flat != null) ground = flat;
        if (!liveable(level, ground)) return;
        // [emerald] Never on (or beside) a village of the game's own villagers: theirs is theirs (VanillaVillages).
        if (com.jrpetty.mcassistant.entity.VanillaVillages.inTheWayOfFounding(level, ground) != null) return;
        found(level, ground);
    }

    /** How many grid cells across a cluster's home region is. Villages come in
     *  groups with real country between the groups, rather than one settlement
     *  every so many blocks all the way to the world border. */
    private static final int REGION_CELLS = 8;

    /**
     * Do settlements belong in this cell at all?
     *
     * <p>A flat grid puts a village every so many blocks for ever, which reads
     * as wallpaper rather than as a place: walk in any direction and you find
     * the same thing at the same interval. Villages come in GROUPS instead —
     * three to five of them within a mile or so of each other, sharing a
     * valley, with a long empty ride to the next group.
     *
     * <p>The whole thing is derived from the world seed, so it is stable: the
     * same world always grows the same groups in the same places, and this
     * answers identically no matter which chunk asks or when.
     */
    private static boolean inACluster(ServerLevel level, int cellX, int cellZ) {
        int regionX = Math.floorDiv(cellX, REGION_CELLS);
        int regionZ = Math.floorDiv(cellZ, REGION_CELLS);
        RandomSource r = RandomSource.create(
            level.getSeed() ^ (regionX * 4987142L + regionZ * 5947611L) ^ 0x5CE7L);
        // Where the group sits inside its region, and how many settlements it
        // runs to. Kept one cell clear of the region edge so two neighbouring
        // groups cannot merge into one long smear.
        int heartX = regionX * REGION_CELLS + 1 + r.nextInt(REGION_CELLS - 2);
        int heartZ = regionZ * REGION_CELLS + 1 + r.nextInt(REGION_CELLS - 2);
        int howMany = 3 + r.nextInt(3);                 // three to five
        // The candidates are the cell itself and its eight neighbours: a group
        // is a cluster, not a line. Which of the nine are used is drawn from
        // the same seeded sequence, so every chunk that asks gets the same
        // answer without anything being remembered between calls.
        int dx = cellX - heartX;
        int dz = cellZ - heartZ;
        if (Math.abs(dx) > 1 || Math.abs(dz) > 1) return false;
        int[] order = { 0, 1, 2, 3, 4, 5, 6, 7, 8 };
        for (int i = order.length - 1; i > 0; i--) {    // seeded shuffle
            int j = r.nextInt(i + 1);
            int t = order[i]; order[i] = order[j]; order[j] = t;
        }
        int slot = (dz + 1) * 3 + (dx + 1);
        for (int i = 0; i < howMany; i++) {
            if (order[i] == slot) return true;
        }
        return false;
    }

    /**
     * Where this world will found natural villages near a spot: the anchor of
     * every cell within a few cells that belongs to a cluster, nearest first. The
     * ground still has to be liveable when its chunk loads. For the console
     * ("where do I walk to find one?") and for the tests, which have to put the
     * loaded ground where the world will look.
     */
    public static java.util.List<BlockPos> anchorsNear(ServerLevel level, BlockPos near, int cells) {
        int spacing = Math.max(256, AssistantConfig.villageSpacing());
        int cx = Math.floorDiv(near.getX(), spacing);
        int cz = Math.floorDiv(near.getZ(), spacing);
        java.util.List<BlockPos> out = new java.util.ArrayList<>();
        for (int dx = -cells; dx <= cells; dx++) {
            for (int dz = -cells; dz <= cells; dz++) {
                if (inACluster(level, cx + dx, cz + dz)) out.add(spotFor(level, cx + dx, cz + dz, spacing));
            }
        }
        out.sort(java.util.Comparator.comparingDouble(a ->
            (double) (a.getX() - near.getX()) * (a.getX() - near.getX())
                + (double) (a.getZ() - near.getZ()) * (a.getZ() - near.getZ())));
        return out;
    }

    /** [apart433] Where each cell's village goes, once it has been worked out (spotFor), and the cells still to be. */
    private static final java.util.Map<Long, BlockPos> SPOTS = new java.util.concurrent.ConcurrentHashMap<>();
    private record Ask(ServerLevel level, long key, int cellX, int cellZ, int spacing) {}
    private static final java.util.concurrent.ConcurrentLinkedQueue<Ask> ASKS = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private static final Set<Long> ASKED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** [apart433] How many spots of a cell are tried for one clear of the villagers' villages, and how much more than clear (the
     *  founders take the flattest ground thirty-two blocks about it). */
    private static final int SPOTS_TRIED = 12, OVER = 32;

    /**
     * [apart433] The spot in this cell its village is founded at: the cell's own (anchorFor), or if a village of the game's own villagers
     * is near that one, the next of the cell's, by the world's seed, that is clear of them all. (Kept apart, a cell whose one spot lay by
     * a villagers' village had no village at all, and there was one of theirs by one spot in three or four.) From the server tick only.
     */
    static BlockPos spotFor(ServerLevel level, int cellX, int cellZ, int spacing) {
        long key = (long) cellX * 4294967311L + cellZ;
        BlockPos had = SPOTS.get(key);
        if (had != null) return had;
        BlockPos spot = null;
        for (int i = 0; i < SPOTS_TRIED && spot == null; i++) {
            BlockPos at = anchorFor(level, cellX, cellZ, spacing, i);
            if (!com.jrpetty.mcassistant.entity.VanillaVillages.near(level, at, com.jrpetty.mcassistant.entity.VanillaVillages.CLEAR + OVER)) spot = at;
        }
        if (spot == null) spot = anchorFor(level, cellX, cellZ, spacing);
        SPOTS.put(key, spot);
        return spot;
    }

    /** [apart433] Tests: this cell's own first spot, and the one its village would go to, worked out afresh. */
    public static BlockPos[] spotForTests(ServerLevel level, int cellX, int cellZ, int spacing) {
        SPOTS.remove((long) cellX * 4294967311L + cellZ);
        BlockPos[] out = { anchorFor(level, cellX, cellZ, spacing), spotFor(level, cellX, cellZ, spacing) };
        SPOTS.remove((long) cellX * 4294967311L + cellZ);
        return out;
    }

    /** The candidate spot for a grid cell, fixed by the world seed. */
    private static BlockPos anchorFor(ServerLevel level, int cellX, int cellZ, int spacing) {
        return anchorFor(level, cellX, cellZ, spacing, 0);
    }

    /** [apart433] The cell's first spot, or its second, its third... */
    private static BlockPos anchorFor(ServerLevel level, int cellX, int cellZ, int spacing, int which) {
        RandomSource r = RandomSource.create(
            level.getSeed() ^ (cellX * 341873128712L + cellZ * 132897987541L) ^ which * 0x5851F42D4C957F2DL);
        // Kept away from the cell edges so two neighbouring settlements can
        // never end up within shouting distance of each other.
        int inset = spacing / 4;
        int x = cellX * spacing + inset + r.nextInt(Math.max(1, spacing - inset * 2));
        int z = cellZ * spacing + inset + r.nextInt(Math.max(1, spacing - inset * 2));
        return new BlockPos(x, 0, z);
    }

    @Nullable
    static BlockPos groundAt(ServerLevel level, int x, int z) {
        // The height of the ground, not of a tree's crown — and of the live heightmap: a
        // chunk that is loaded has dropped its worldgen ones, and asking for those logs
        // an "Unprimed heightmap" error for every column (twenty in a natural-founding run).
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (y <= level.getMinBuildHeight() + 1) return null;
        return new BlockPos(x, y, z);
    }

    /**
     * Is this somewhere people could actually live? Dry land, above the tide,
     * and flat enough to build on — a village halfway up a cliff or standing
     * in a lake is not a village.
     */
    static boolean liveable(ServerLevel level, BlockPos ground) {
        if (ground.getY() < com.jrpetty.mcassistant.entity.SiteFinder.seaLevel(level)) return false;   // [city26] the world's own sea level
        if (level.getBlockState(ground.below()).is(Blocks.WATER)) return false;
        if (level.getBlockState(ground.below()).isAir()) return false;
        int lowest = Integer.MAX_VALUE, highest = Integer.MIN_VALUE;
        for (int dx = -12; dx <= 12; dx += 6) {
            for (int dz = -12; dz <= 12; dz += 6) {
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    ground.getX() + dx, ground.getZ() + dz);
                lowest = Math.min(lowest, y);
                highest = Math.max(highest, y);
            }
        }
        return highest - lowest <= 8;
    }

    private static boolean folkNearby(ServerLevel level, BlockPos anchor) {
        return !level.getEntitiesOfClass(VillageFolkEntity.class,
            new AABB(anchor).inflate(Villages.VILLAGE_RANGE), e -> true).isEmpty();
    }

    /** [grow54] Tests: found a village here exactly as the world founds one it comes upon (its size drawn from
     *  villageMinFolk to villageMaxFolk by the seed and the spot). */
    public static void foundForTests(ServerLevel level, BlockPos ground) {
        found(level, ground);
    }

    /** Put a settlement here: a supply chest, some folk, and nothing else. */
    private static void found(ServerLevel level, BlockPos ground) {
        int min = Math.max(1, AssistantConfig.villageMinFolk());
        int max = Math.max(min, AssistantConfig.villageMaxFolk());
        RandomSource r = RandomSource.create(level.getSeed() ^ ground.asLong());
        int size = min + r.nextInt(max - min + 1);

        // Its ground made ready first, as a founding chosen at a board is (entity/Founding): the board put up,
        // the square levelled, cleared of its trees and dressed, and the folk come when the heart of it is
        // level. A jungle town of the world's own once stood among the trunks on the hillside it was found on.
        com.jrpetty.mcassistant.entity.Founding.Outcome levelled =
            com.jrpetty.mcassistant.entity.Founding.foundNow(level, ground, size, r.nextFloat() * 360.0F, null);
        if (levelled.ok()) return;
        // No room at all for its board (sheer rock all round): founded where it stands, as before.

        Villages.Village village = Villages.found(level, ground);
        supplyChest(level, ground);
        pitchCamp(level, ground, size + spareBedding(size));                // [grow54] and a few beds to spare
        com.jrpetty.mcassistant.entity.Mint.founders(level, village.id(), brought());   // [organic] the founders' stock, in the books

        Set<String> used = new HashSet<>();
        for (int i = 0; i < size; i++) {
            double angle = (Math.PI * 2 / size) * i;
            int x = ground.getX() + (int) Math.round(Math.cos(angle) * 4);
            int z = ground.getZ() + (int) Math.round(Math.sin(angle) * 4);
            BlockPos spot = groundAt(level, x, z);
            if (spot == null) spot = ground;

            VillageFolkEntity folk = McAssistantMod.VILLAGE_FOLK.get().create(level);
            if (folk == null) continue;
            folk.moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, r.nextFloat() * 360F, 0F);
            folk.rename(Names.freshAmong(used, r));
            starterKit(folk);
            folk.joinVillage(village.id(), village.centre());
            level.addFreshEntity(folk);
            Villages.recordBirth(village.id());
            // Settling, choosing a trade and finding ground all happen on the
            // folk's own agenda within a few seconds of standing up.
        }

        // The settlement keeps its own chunks awake, so it grows while the
        // player is a thousand blocks away — which is the entire point of a
        // village that lives on the map rather than in front of you.
        // Sized to how far this many folk will actually stake their plots,
        // rather than to a fixed four — a founding of twelve already reaches
        // past four chunks, and a plot outside the ring is a plot nobody works
        // while you are away.
        ChunkLoad.setLoaded(level, village.id(), ground,
            loadedRadiusFor(Math.max(size, Villages.headcount(village.id()))), true);
    }

    /**
     * What a child born in the village is sent out with, which is deliberately
     * LESS than its parents spent raising it: two loaves against the four that
     * went in, so a settlement cannot breed its way to a full larder. Wooden
     * tools only — the village makes the better ones, the same as it makes
     * everything else — and a chest, because a plot fifty blocks from the stores
     * cannot borrow one and a hand with nowhere to put its output never starts
     * its trade at all.
     */
    public static void childKit(VillageFolkEntity folk) {
        // Wooden tools: a child that had to make its own pickaxe out of planks it
        // had to fetch from stores sixty blocks away stood at the heart "needing a
        // pickaxe" for a day — a third of the village's children at any moment.
        // Made for it out of the village's stores now, not out of nothing (Crafts.childKit).
        com.jrpetty.mcassistant.entity.Crafts.childKit(folk);
    }

    /**
     * What a pair of hands needs to survive its first day and start work —
     * carried, not stored, because a folk's plot can be fifty blocks from the
     * founding chest and a bot only reaches the stores on its OWN ground.
     * Everything here answers a question the village cannot answer for it:
     * what do I eat, what do I work with, where do I put what I produce, and
     * what do I put in the ground.
     */
    public static void starterKit(VillageFolkEntity folk) {
        // [organic3] A survival party's first morning, no more: a few loaves, the two stone tools a starter would have
        // made by noon, a bench, a chest for the stores, and a pocket of seed and roots. No blade (the watch and the
        // hunter get theirs with their trade), no saplings of a wood from somewhere else (the woodcutters take theirs
        // from the leaves of what grows here), no stacks of anything. Every piece through Mint.kit, which caps a pack.
        // [shops-homes] Two loaves of it its own, brought with it (what its household keeps at home from the first day);
        // the rest its rations for the work.
        ItemStack own = new ItemStack(Items.BREAD, 2);
        com.jrpetty.mcassistant.entity.Homes.keepsake(own, folk, com.jrpetty.mcassistant.entity.Homes.Source.KIT);
        com.jrpetty.mcassistant.entity.Mint.kit(folk, new ItemStack(Items.BREAD, 3));
        com.jrpetty.mcassistant.entity.Mint.kit(folk, own);
        com.jrpetty.mcassistant.entity.Mint.kit(folk, new ItemStack(Items.STONE_AXE));
        com.jrpetty.mcassistant.entity.Mint.kit(folk, new ItemStack(Items.STONE_PICKAXE));
        // A bench to carry. Half of what a village lives on is a three-by-three
        // recipe — bread off the wheat, a chest, a furnace, ladders — and a
        // farmer on a plot with no trees has nothing to make a bench FROM, so
        // wheat piled up in the chest and nobody ever ate any of it.
        com.jrpetty.mcassistant.entity.Mint.kit(folk, new ItemStack(Items.CRAFTING_TABLE));
        // A chest — not for its own plot: what it makes goes to the village's stores (the
        // founding chest at the heart, then the Village Storehouse). A village founded with
        // no stores at all has its first chest carried to its heart as its stores; anywhere
        // else it goes into the stores with everything else.
        com.jrpetty.mcassistant.entity.Mint.kit(folk, new ItemStack(Items.CHEST));
        com.jrpetty.mcassistant.entity.Mint.kit(folk, new ItemStack(Items.WHEAT_SEEDS, 4));
        // Roots are what a field is FOR: a wheat plant gives one ear and a few
        // seeds, a carrot or a potato plant gives three or so to eat, and each of
        // those is a plant again.
        com.jrpetty.mcassistant.entity.Mint.kit(folk, new ItemStack(Items.CARROT, 2));
        com.jrpetty.mcassistant.entity.Mint.kit(folk, new ItemStack(Items.POTATO, 2));
    }

    /** The founding stores: the stores' first chest at the heart, holding the Village Storehouse in pieces and nothing
     *  else ([organic3]: a town starts with what its founders carry and gathers the rest). */
    public static void supplyChest(ServerLevel level, BlockPos ground) {
        // groundAt() returns the first free block ABOVE the surface, so the
        // chest belongs exactly there — putting it one higher again left every
        // village's founding stores hovering with a gap underneath.
        BlockPos at = ground;
        level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
        // Named before anything goes in: the village's own stores, and the only
        // chests its folk will ever touch (see ZoneChests.MARK).
        com.jrpetty.mcassistant.entity.ZoneChests.mark(level, at);
        if (!(level.getBlockEntity(at) instanceof Container chest)) return;
        // [organic3] Only the stores themselves: the Village Storehouse, carried in pieces (its twenty-seven units, which
        // the builders lay one by one in the storehouse shed, the first building, and which join into the one store the
        // whole village keeps its goods in). No seed, saplings, torches, planks, cobble, bread or string out of nothing:
        // what goes in here the founders gather, as a survival party would on its first day (the fisher's rod, if there
        // is no string, comes with its trade: Trades.kitFor).
        List<ItemStack> stores = List.of(new ItemStack(McAssistantMod.STOREHOUSE_ITEM.get(), 27));
        for (int i = 0; i < stores.size() && i < chest.getContainerSize(); i++) {
            chest.setItem(i, brought(stores.get(i).copy()));                   // [organic] the founders' stock, once
        }
        chest.setChanged();
    }

    /** [organic] What the founders brought at this founding (the stores' chests and the camp's beds), as STARTING_GEAR:
     *  gathered here as it is set down, and written into the town's books once the town has its name (Mint.founders). */
    private static final List<ItemStack> BROUGHT = new java.util.ArrayList<>();

    private static ItemStack brought(ItemStack s) {
        synchronized (BROUGHT) { BROUGHT.add(s.copy()); }
        return s;
    }

    /** What the founders brought since last asked, and forgotten here (the founding writes it into the town's books). */
    public static List<ItemStack> brought() {
        synchronized (BROUGHT) {
            List<ItemStack> out = new java.util.ArrayList<>(BROUGHT);
            BROUGHT.clear();
            return out;
        }
    }

    /** Where the founding stores' further chests go: a ring two blocks out from the first, clear of the camp's beds. */
    private static final int[][] STORE_RING = { {2, 0}, {-2, 0}, {0, 2}, {0, -2}, {2, 2}, {-2, -2}, {2, -2}, {-2, 2} };

    /** The founding stores, knowing how many beds the camp could actually be laid with (broken ground lays
     *  fewer than it has room for): the bedding chests carry the rest. */
    public static int foundingStores(ServerLevel level, BlockPos heart, int folk, int campBeds) {
        int supplies = folk <= 12 ? 0 : Math.min(6, (folk - 12 + 15) / 16);
        int unbedded = Math.max(0, folk - campBeds);
        int bedding = Math.min(2, (unbedded + 26) / 27);
        int set = 0, beds = 0;
        for (int[] at : STORE_RING) {
            if (set >= supplies + bedding) break;
            BlockPos spot = groundAt(level, heart.getX() + at[0], heart.getZ() + at[1]);
            if (spot == null || Math.abs(spot.getY() - heart.getY()) > 1 || !level.getBlockState(spot).canBeReplaced()
                    || !level.getFluidState(spot).isEmpty()) continue;
            level.setBlockAndUpdate(spot, Blocks.CHEST.defaultBlockState());
            com.jrpetty.mcassistant.entity.ZoneChests.mark(level, spot);
            if (!(level.getBlockEntity(spot) instanceof Container chest)) continue;
            List<ItemStack> goods = new java.util.ArrayList<>();
            if (set < supplies) {
                // [organic3] A supply chest, empty: a big party's stores have room for what it gathers, and nothing more.
                // (It once came with bread, seed, saplings, torches and two hundred planks and cobble out of nothing.)
            } else {
                for (int i = 0; i < chest.getContainerSize() && beds < unbedded; i++, beds++) {
                    goods.add(new ItemStack(BEDDING[beds % BEDDING.length].asItem()));
                }
            }
            for (int i = 0; i < goods.size() && i < chest.getContainerSize(); i++) chest.setItem(i, brought(goods.get(i)));   // [organic]
            chest.setChanged();
            set++;
        }
        return set;
    }

    /** Where the camp's beds go round the heart: (dx, dz) of the foot; the head points away from the middle.
     *  A second ring further out for broken ground: on a mountainside the first ring had nowhere
     *  level enough for one bed, and a village of twelve spent every night on its feet. */
    private static final int[][] FIRST_CAMP = {
        {0, -3}, {3, 0}, {0, 3}, {-3, 0}, {-2, -3}, {3, -2}, {2, 3}, {-3, 2}, {2, -3}, {3, 2}, {-2, 3}, {-3, -2},
        {0, -5}, {5, 0}, {0, 5}, {-5, 0}, {-2, -5}, {5, -2}, {2, 5}, {-5, 2}, {2, -5}, {5, 2}, {-2, 5}, {-5, -2}};

    /** How far out from the heart the camp's beds reach (the head of a bed on the outermost ring). Every
     *  bed this near the heart is the camp's: the square keeps houses well beyond it (TownPlan.PLAZA). */
    public static final int CAMP_REACH = 12;

    /**
     * Every place a camp bed may go, nearest the heart first: the first two rings as they always were, then
     * the rest of the fifth ring and rings at seven, nine and eleven, a bed every other block along each side. A
     * charter's seventy slept on a camp of twenty-four, the rest with nowhere to lie until the houses were
     * built: the leader's spare bedding had no room left at the camp to be laid in. The square's own spots
     * (the well to the south, the monuments) are left clear, and so is the line the village board stands on
     * (the square's edge, thirteen out). About eighty beds on level ground.
     */
    private static final int[][] CAMP = campSpots();

    private static int[][] campSpots() {
        List<int[]> out = new java.util.ArrayList<>(java.util.Arrays.asList(FIRST_CAMP));
        java.util.Set<Long> taken = new java.util.HashSet<>();
        for (int[] c : FIRST_CAMP) taken.add(BlockPos.asLong(c[0], 0, c[1]));
        for (int r = 5; r + 1 <= CAMP_REACH; r += 2) {
            for (int along = -(r - 1); along <= r - 1; along += 2) {
                int[][] four = { {along, -r}, {r, along}, {-along, r}, {-r, -along} };
                for (int[] c : four) {
                    if (!taken.add(BlockPos.asLong(c[0], 0, c[1]))) continue;
                    if (onASquareSpot(c[0], c[1])) continue;
                    out.add(c);
                }
            }
        }
        return out.toArray(new int[0][]);
    }

    /** Is this bed (its foot here, its head a block further out) on ground the square keeps for its well or
     *  a monument (TownPlan.squareSpots)? */
    private static boolean onASquareSpot(int dx, int dz) {
        int hx = Math.abs(dz) >= Math.abs(dx) ? dx : dx + Integer.signum(dx);
        int hz = Math.abs(dz) >= Math.abs(dx) ? dz + Integer.signum(dz) : dz;
        for (com.jrpetty.mcassistant.village.TownPlan.Lot l : com.jrpetty.mcassistant.village.TownPlan.squareSpots()) {
            for (int[] p : new int[][]{ {dx, dz}, {hx, hz} }) {
                if (Math.abs(p[0] - l.x()) <= l.halfAcross() && Math.abs(p[1] - l.z()) <= l.halfDeep()) return true;
            }
        }
        return false;
    }

    /**
     * [grow54] The beds a founding party lays at its camp over and above one each: a fifth more, two at least. A child is
     * born only where there is a bed for it (Villages.housing), and a party that laid exactly one bed apiece had no room
     * for one until its first house was built, which took a village of eight five days and more on real ground (it sat
     * at eight, "every home is full, a house comes first", the larder piling up). Room for a few children from the
     * first day; the houses still have to come after.
     */
    public static int spareBedding(int folk) {
        return Math.max(2, folk / 5);
    }

    /** How many beds the camp has room for, on level ground. */
    public static int campRoom() {
        return CAMP.length;
    }
    private static final net.minecraft.world.level.block.Block[] BEDDING = {
        Blocks.RED_BED, Blocks.BLUE_BED, Blocks.YELLOW_BED, Blocks.GREEN_BED, Blocks.WHITE_BED, Blocks.BROWN_BED,
        Blocks.ORANGE_BED, Blocks.LIGHT_BLUE_BED, Blocks.PURPLE_BED, Blocks.CYAN_BED, Blocks.LIME_BED, Blocks.PINK_BED};

    /**
     * The founders' camp. Settlers come with their bedding, and lay it out round the
     * stores: a ring of beds about the heart, heads out, one each. So nobody spends
     * the first nights on their feet. As each house goes up, a bed is carried in from
     * here as each of its beds is laid (liftCampBed), and the camp empties into the
     * houses. Returns how many beds were laid.
     */
    public static int pitchCamp(ServerLevel level, BlockPos heart, int beds) {
        int laid = 0;
        for (int i = 0; i < CAMP.length && laid < beds; i++) {
            if (layCampBed(level, heart, CAMP[i][0], CAMP[i][1], BEDDING[(laid + i) % BEDDING.length])) {
                laid++;
                brought(new ItemStack(BEDDING[(laid - 1 + i) % BEDDING.length].asItem()));   // [organic] the founders' own bedding
            }
        }
        return laid;
    }

    /** One more bed at the camp (a bed somebody gave a folk with none). */
    public static boolean campBed(ServerLevel level, BlockPos heart, net.minecraft.world.level.block.Block bed) {
        for (int[] c : CAMP) if (layCampBed(level, heart, c[0], c[1], bed)) return true;
        return false;
    }

    private static boolean layCampBed(ServerLevel level, BlockPos heart, int dx, int dz,
                                      net.minecraft.world.level.block.Block bed) {
        net.minecraft.core.Direction out = Math.abs(dz) >= Math.abs(dx)
            ? (dz < 0 ? net.minecraft.core.Direction.NORTH : net.minecraft.core.Direction.SOUTH)
            : (dx < 0 ? net.minecraft.core.Direction.WEST : net.minecraft.core.Direction.EAST);
        BlockPos foot = groundAt(level, heart.getX() + dx, heart.getZ() + dz);
        if (foot == null || Math.abs(foot.getY() - heart.getY()) > 2) return false;
        BlockPos head = foot.relative(out);
        if (!level.getBlockState(foot).canBeReplaced() || !level.getBlockState(head).canBeReplaced()) return false;
        if (!level.getBlockState(foot.below()).isFaceSturdy(level, foot.below(), net.minecraft.core.Direction.UP)
                || !level.getBlockState(head.below()).isFaceSturdy(level, head.below(), net.minecraft.core.Direction.UP)) {
            return false;
        }
        if (!level.getFluidState(foot).isEmpty() || !level.getFluidState(head).isEmpty()) return false;
        // [square78] Never on ground the town has still to level: the crew left the column under a bed as it was and filled in
        // round it, and the square was full of beds down in pits the shape of a bed.
        com.jrpetty.mcassistant.entity.Villages.Village town = com.jrpetty.mcassistant.entity.Villages.nearest(level, heart, 8);
        if (town != null && (com.jrpetty.mcassistant.entity.TownPlain.offLevel(town.id(), foot.below())
                || com.jrpetty.mcassistant.entity.TownPlain.offLevel(town.id(), head.below()))) return false;
        net.minecraft.world.level.block.state.BlockState st = bed.defaultBlockState()
            .setValue(net.minecraft.world.level.block.BedBlock.FACING, out);
        level.setBlock(foot, st.setValue(net.minecraft.world.level.block.BedBlock.PART,
            net.minecraft.world.level.block.state.properties.BedPart.FOOT), 3);
        level.setBlock(head, st.setValue(net.minecraft.world.level.block.BedBlock.PART,
            net.minecraft.world.level.block.state.properties.BedPart.HEAD), 3);
        return true;
    }

    /** A founding site this good is kept as it is: most of the ground about it walkable. */
    private static final int FIT_SITE = 1500;
    /** [long6] How far up or down from where it was set down a party looks for its camp first. */
    private static final int CAMP_LEVEL = 12;

    /**
     * Where a founding party makes its camp: where it was set down, if the ground there is fit for
     * a village; failing that, the best ground within forty blocks — flat, dry, and joined on foot
     * to plenty more. Settlers set down on a mountainside, by the cliff over a pond, stayed there:
     * their stores on a ledge, their fields out past the pond, and the whole village swimming
     * between the two all day. Only ground already loaded is looked at.
     */
    public static BlockPos campSite(ServerLevel level, BlockPos at) {
        int here = siteScore(level, at);
        if (here >= FIT_SITE) return at;
        BlockPos chosen = at;
        int best = here + 800;                                   // only for clearly better ground
        // [long6] Ground near the level it was set down on first (within CAMP_LEVEL blocks up or down); a hill or a
        // hollow only if there is no fit ground at that level. A party set down on a slope of the plains (y 71) camped
        // on a knoll 35 blocks off at y 95, read its land as mountains, and staked its fields in the valley below.
        for (int pass = 0; pass < 2 && chosen == at; pass++) {
            for (int r = 8; r <= 40; r += 8) {
                for (int dx = -r; dx <= r; dx += 8) {
                    for (int dz = -r; dz <= r; dz += 8) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                        int x = at.getX() + dx, z = at.getZ() + dz;
                        if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
                        BlockPos g = groundAt(level, x, z);
                        if (g == null) continue;
                        int climb = Math.abs(g.getY() - at.getY());
                        if (pass == 0 && climb > CAMP_LEVEL) continue;
                        int s = siteScore(level, g) - r * 10;          // the nearer the better, all else equal
                        s -= 40 * Math.max(0, climb - 4);              // [long6] and the nearer its level
                        if (s > best) { best = s; chosen = g; }
                    }
                }
            }
        }
        if (chosen != at) {                                       // [long6] the move, and why, in the log
            com.mojang.logging.LogUtils.getLogger().info(
                "[MCA-FOUND] the party camps at {}, {}, {} (set down at {}, {}, {}): better ground ({} against {} there)",
                chosen.getX(), chosen.getY(), chosen.getZ(), at.getX(), at.getY(), at.getZ(), best, here);
        }
        return chosen;
    }

    /** How good a founding site this is: the ground walkable from it, less a lot for a slope. */
    private static int siteScore(ServerLevel level, BlockPos g) {
        if (!level.getFluidState(g).isEmpty() || !level.getFluidState(g.below()).isEmpty()) return -100000;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int dx = -4; dx <= 4; dx += 2) {
            for (int dz = -4; dz <= 4; dz += 2) {
                int x = g.getX() + dx, z = g.getZ() + dz;
                if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return -100000;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                lo = Math.min(lo, y);
                hi = Math.max(hi, y);
            }
        }
        int spread = hi - lo;
        if (spread > 6) return -50000;
        return com.jrpetty.mcassistant.entity.Reach.walkableAround(level, g, 32) - 300 * Math.max(0, spread - 2);
    }

    /**
     * One bed taken up from the camp to be carried into a house, laid the moment it comes up: the
     * camp empties into the houses a bed at a time, and the village never has fewer beds than it
     * had. (A builder used to take all its house's beds up before it began; when the lot would not
     * do and it went looking for another, eleven of fifteen folk spent the nights on their feet.)
     * The outer ring goes first, a bed nobody calls theirs before one somebody does, and never a
     * bed with somebody in it. Returns the bed's block, or null if the camp has none to give.
     */
    @javax.annotation.Nullable
    public static net.minecraft.world.level.block.Block liftCampBed(Level level, BlockPos heart, java.util.Set<BlockPos> claimed) {
        List<BlockPos> beds = campBeds(level, heart);
        BlockPos pick = null;
        for (int pass = 0; pass < 2 && pick == null; pass++) {
            for (int i = beds.size() - 1; i >= 0; i--) {
                BlockPos head = beds.get(i);
                net.minecraft.world.level.block.state.BlockState st = level.getBlockState(head);
                if (!(st.getBlock() instanceof net.minecraft.world.level.block.BedBlock)
                        || st.getValue(net.minecraft.world.level.block.BedBlock.OCCUPIED)) continue;
                if (pass == 0 && claimed.contains(head)) continue;
                // [beds78] A bed a player set down near the heart is the player's: a builder carried it off into a house.
                if (level instanceof ServerLevel server && com.jrpetty.mcassistant.entity.PlayerBlocks.placed(server, head)) continue;
                pick = head;
                break;
            }
        }
        if (pick == null) return null;
        net.minecraft.world.level.block.state.BlockState st = level.getBlockState(pick);
        BlockPos foot = pick.relative(st.getValue(net.minecraft.world.level.block.BedBlock.FACING).getOpposite());
        level.setBlock(foot, Blocks.AIR.defaultBlockState(), 2 | 16);
        level.setBlock(pick, Blocks.AIR.defaultBlockState(), 3);
        return st.getBlock();
    }

    /** The heads of the beds still standing at a village's camp, nearest the heart first. */
    public static List<BlockPos> campBeds(Level level, BlockPos heart) {
        List<BlockPos> out = new java.util.ArrayList<>();
        // [heart78] Every bed standing in the open about the heart, whatever the lie of the ground: only three blocks up and down
        // from the heart were looked at, and a camp pitched on a slope, or a square since cut or raised, had beds nobody knew of
        // (two of twenty-four counted on a first evening), never taken up when the houses stood.
        for (int cx = heart.getX() - CAMP_REACH >> 4; cx <= heart.getX() + CAMP_REACH >> 4; cx++) {
            for (int cz = heart.getZ() - CAMP_REACH >> 4; cz <= heart.getZ() + CAMP_REACH >> 4; cz++) {
                if (!com.jrpetty.mcassistant.entity.Arrived.here(level, cx, cz)) continue;
                for (BlockPos p : level.getChunk(cx, cz).getBlockEntitiesPos()) {
                    if (Math.max(Math.abs(p.getX() - heart.getX()), Math.abs(p.getZ() - heart.getZ())) > CAMP_REACH || Math.abs(p.getY() - heart.getY()) > 24) continue;
                    net.minecraft.world.level.block.state.BlockState st = level.getBlockState(p);
                    if (!(st.getBlock() instanceof net.minecraft.world.level.block.BedBlock) || st.getValue(net.minecraft.world.level.block.BedBlock.PART)
                        != net.minecraft.world.level.block.state.properties.BedPart.HEAD) continue;
                    if (Math.abs(p.getY() - heart.getY()) > 3
                        && p.getY() + 1 < level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ())) continue;   // under a floor or the ground
                    out.add(p.immutable());
                }
            }
        }
        out.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(heart)));
        return out;
    }

}
