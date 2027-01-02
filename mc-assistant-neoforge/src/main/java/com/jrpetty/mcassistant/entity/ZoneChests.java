package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The chests linked to a specialist: every container inside the box its
 * checklist accepts one in. This is the bot's stores — what it checks before
 * asking the player for anything, and what it helps itself from.
 *
 * <p>Found through each chunk's block-entity map rather than by asking the world
 * "is there a container here?" for every position in the box. The box a
 * checklist uses is 25x11x25 — 6,875 positions — and a single requirement scan
 * used to walk it up to seven times, which is roughly 48,000 block-entity
 * lookups every three seconds, per specialist. The same box spans at most nine
 * chunks, and a chunk already keeps a map of exactly which block entities it
 * holds, normally a handful. Same containers, same order, about four orders of
 * magnitude less work.
 */
public final class ZoneChests {

    private ZoneChests() {}

    /**
     * The name a container carries when it belongs to a village. Folk put it on
     * every chest and furnace they place, and — the point — use ONLY containers
     * that carry it. A village founded beside somebody's base used to read every
     * unmarked chest within fifty blocks as its own stores: it drew its building
     * timber out of the player's chests, fed itself from them, and stocked its
     * smelter from them. Anything a player wants the village to use, they can
     * name in an anvil.
     */
    public static final String MARK = "Village Store";

    /**
     * True while a village folk is thinking. Set for the whole of each folk's
     * tick, so every chest question it asks — a dozen call sites, most of them
     * many layers down — gets the village's answer without each one having to
     * carry the fact with it. Never set for a hired assistant, whose owner's
     * chests are exactly what it should use.
     */
    private static final ThreadLocal<Boolean> ASKING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    /** Is the thread asking a chest question doing so as a village? A thread
     *  local, because in single player the client and the server tick the same
     *  entity classes at the same time on different threads. */
    public static boolean settlerAsking() { return ASKING.get(); }

    /** Set who is asking; returns who was asking before, to restore. */
    public static boolean askAs(boolean settler) {
        boolean before = ASKING.get();
        ASKING.set(settler);
        return before;
    }

    /** Which village a folk thinking just now belongs to (set for the whole of its tick, like ASKING). */
    private static final ThreadLocal<java.util.UUID> FOR = new ThreadLocal<>();

    /** Set the village asking; returns the one asking before, to restore. */
    @javax.annotation.Nullable
    public static java.util.UUID askFor(@javax.annotation.Nullable java.util.UUID village) {
        java.util.UUID before = FOR.get();
        FOR.set(village);
        return before;
    }

    /**
     * Every village is its own. A container is the village's whose heart is nearest it, and a
     * village asking after its stores is answered with its own and nobody else's. Every village
     * marks its chests with the same name, and a look round a big town's heart (a couple of hundred
     * blocks for a town of fifty) took in the town next door: a second village founded two hundred
     * blocks off counted the first one's stores as its own and drew its builders' timber out of them
     * without a soul walking over.
     */
    private static void keepOurs(Level level, BlockPos origin, List<Found> out) {
        if (out.isEmpty()) return;
        List<Villages.Village> here = new ArrayList<>();
        for (Villages.Village v : Villages.every()) if (v.dim().equals(level.dimension())) here.add(v);
        if (here.size() < 2) return;                                   // one village: everything is its own
        java.util.UUID asker = asker(level, origin, here);
        if (asker == null) return;
        // A worker's own chest is its village's wherever its plot is (a big town's mine can be nearer the
        // next town's heart than its own); the rest go to the nearest heart.
        java.util.Set<Long> ours = VillageFolkEntity.chestsInUse(asker);
        java.util.Set<Long> theirs = new java.util.HashSet<>();
        for (Villages.Village v : here) if (!v.id().equals(asker)) theirs.addAll(VillageFolkEntity.chestsInUse(v.id()));
        out.removeIf(f -> {
            long at = f.pos().asLong();
            if (ours.contains(at)) return false;
            if (theirs.contains(at)) return true;
            Villages.Village owner = nearestOf(here, f.pos());
            return owner != null && !owner.id().equals(asker);
        });
    }

    /** Which village is asking: the one whose heart the question is asked from (the stores, the
     *  counts, the town's works all ask from there), else the village of the folk thinking, else the
     *  village nearest where it is asked. */
    @javax.annotation.Nullable
    private static java.util.UUID asker(Level level, BlockPos origin, List<Villages.Village> here) {
        for (Villages.Village v : here) if (v.centre().distManhattan(origin) <= 3) return v.id();
        java.util.UUID who = FOR.get();
        if (who != null && Villages.get(who) != null) return who;
        Villages.Village near = nearestOf(here, origin);
        return near == null ? null : near.id();
    }

    @javax.annotation.Nullable
    private static Villages.Village nearestOf(List<Villages.Village> here, BlockPos pos) {
        Villages.Village best = null;
        double bestD = Double.MAX_VALUE;
        for (Villages.Village v : here) {
            double d = (double) (v.centre().getX() - pos.getX()) * (v.centre().getX() - pos.getX())
                + (double) (v.centre().getZ() - pos.getZ()) * (v.centre().getZ() - pos.getZ());
            if (d < bestD) { bestD = d; best = v; }
        }
        return best;
    }

    /** Is this container one another village's, not the one asking from `origin`'s? (Tests and checks.) */
    public static boolean anotherVillages(Level level, BlockPos origin, BlockPos container) {
        List<Villages.Village> here = new ArrayList<>();
        for (Villages.Village v : Villages.every()) if (v.dim().equals(level.dimension())) here.add(v);
        if (here.size() < 2) return false;
        java.util.UUID asker = asker(level, origin, here);
        Villages.Village owner = nearestOf(here, container);
        return asker != null && owner != null && !owner.id().equals(asker);
    }

    /** Does this container belong to a village? */
    public static boolean isVillageStore(BlockEntity be) {
        // The Village Storehouse is a village's whatever it is called.
        if (be instanceof com.jrpetty.mcassistant.block.StorehouseBlockEntity store) return store.isStore();
        if (!(be instanceof net.minecraft.world.Nameable named)) return false;
        net.minecraft.network.chat.Component name = named.getCustomName();
        return name != null && name.getString().toLowerCase().startsWith("village store");
    }

    /** Put the village's name on the container at this spot, if it has one to
     *  put it on. Done straight after placing it, before anything goes in. */
    public static void mark(Level level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) return;
        marked++;
        be.applyComponents(
            net.minecraft.core.component.DataComponentMap.builder()
                .set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                    net.minecraft.network.chat.Component.literal(MARK))
                .build(),
            net.minecraft.core.component.DataComponentPatch.EMPTY);
        be.setChanged();
    }

    /** A container and where it is. Holds the block entity so a stale entry
     *  (its chest broken since the scan) can be recognised and skipped. */
    public record Found(BlockPos pos, BlockEntity blockEntity) {

        public Container container() {
            return (Container) blockEntity;
        }

        public boolean stillThere() {
            return !blockEntity.isRemoved();
        }

        /** Does this chest hold anything matching? */
        public boolean holds(Predicate<ItemStack> what) {
            if (!stillThere()) return false;
            Container c = container();
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (!s.isEmpty() && what.test(s)) return true;
            }
            return false;
        }
    }

    /**
     * Every container in the box centred on {@code origin}, ordered by packed
     * position so two calls with the same world always answer in the same order
     * — a chunk's block-entity map has no order of its own, and callers pick a
     * "nearest" chest out of this.
     */
    public static List<Found> around(Level level, BlockPos origin, int radius, int height) {
        java.util.Map<String, List<Found>> kept = KEPT.get();
        if (kept == null) return radius >= WHOLE_TOWN && settlerAsking() ? wholeTown(level, origin, radius, height) : look(level, origin, radius, height);
        String key = level.dimension().location() + "|" + origin.asLong() + "|" + radius + "|" + height + "|" + settlerAsking() + "|" + FOR.get();
        List<Found> out = new ArrayList<>(kept.computeIfAbsent(key, k -> look(level, origin, radius, height)));
        out.removeIf(f -> !f.stillThere());
        return out;
    }

    /** [lag433] A look this far round is a look over a town's whole stores. */
    private static final int WHOLE_TOWN = 48;
    /** [lag433] This tick's looks over whole towns, and what each stood on when it was made. */
    private static final java.util.Map<String, Whole> WHOLE = new java.util.HashMap<>();
    private static int wholeTick = -1;
    /** [lag433] Counted up when a container is given the stores' name: one that was not a store a moment ago is one now. */
    private static int marked;

    private record Whole(long ground, List<Found> found, int marked, int[] asked) {}
    /** [round445] So many asks on one tick for each time the ground is gone over again (six hundred chunks of it, for each thing taken). */
    private static final int ASKS = 16;

    /**
     * [lag433] A look over a town's whole stores, made once a tick and kept for the rest of it while nothing has been set down or taken
     * away on that ground. A city of three hundred keeps its goods over six hundred chunks, every bed, lamp and sign in them walked past
     * for each thing taken from the stores; a tick with a hundred small works in it held the world up for a fifth of a second, and more
     * than a third of all its slow ticks were this. (What is in the chests is read afresh every time.)
     */
    private static List<Found> wholeTown(Level level, BlockPos origin, int radius, int height) {
        net.minecraft.server.MinecraftServer server = level.getServer();
        if (server == null || !server.isSameThread()) return look(level, origin, radius, height);
        int tick = server.getTickCount();
        if (tick != wholeTick) {
            WHOLE.clear();
            wholeTick = tick;
        }
        String key = level.dimension().location() + "|" + origin.asLong() + "|" + radius + "|" + height + "|" + FOR.get();
        Whole w = WHOLE.get(key);
        if (w == null || w.marked() != marked || ++w.asked()[0] % ASKS == 0 || !FolkLod.scaling(level)) {
            long ground = ground(level, origin, radius);
            if (w == null || w.ground() != ground) {
                w = new Whole(ground, look(level, origin, radius, height), marked, new int[1]);
                WHOLE.put(key, w);
            }
        }
        List<Found> out = new ArrayList<>(w.found());
        out.removeIf(f -> !f.stillThere() || f.blockEntity() instanceof com.jrpetty.mcassistant.block.StorehouseBlockEntity unit && !unit.isStore());
        return out;
    }

    /** What a look stands on: how many things with an inside there are in each chunk of it, the storehouses' doors known, and the names given. */
    private static long ground(Level level, BlockPos origin, int radius) {
        long g = marked * 31L + Storehouses.doorsNear(level, origin).size();
        for (int cx = (origin.getX() - radius) >> 4; cx <= (origin.getX() + radius) >> 4; cx++) {
            for (int cz = (origin.getZ() - radius) >> 4; cz <= (origin.getZ() + radius) >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                g = g * 1_000_003L + (chunk == null ? -1 : chunk.getBlockEntities().size());
            }
        }
        return g;
    }

    /** [lag87] What the looks round found, while one stretch of work keeps them (keeping). */
    private static final ThreadLocal<java.util.Map<String, List<Found>>> KEPT = new ThreadLocal<>();

    /**
     * [lag87] A stretch of work done in one tick that asks after the stores over and over, on one look round for them: the
     * mending of a town's buildings looked over every chest of two hundred and fifty chunks for each block it was short of and
     * each thing that would do instead, and stood the whole server still for two seconds, every quarter minute. (What is in the
     * chests is read afresh each time; a chest set down meanwhile is found at the next stretch.)
     */
    static <T> T keeping(java.util.function.Supplier<T> work) {
        if (KEPT.get() != null) return work.get();
        KEPT.set(new java.util.HashMap<>());
        try {
            return Market.counting(work);                                 // [lag442] and on one count of what is in them
        } finally {
            KEPT.remove();
        }
    }

    private static List<Found> look(Level level, BlockPos origin, int radius, int height) {
        BlockPos min = origin.offset(-radius, -height, -radius);
        BlockPos max = origin.offset(radius, height, radius);
        List<Found> out = new ArrayList<>(4);

        for (int cx = min.getX() >> 4; cx <= (max.getX() >> 4); cx++) {
            for (int cz = min.getZ() >> 4; cz <= (max.getZ() >> 4); cz++) {
                // A chunk that is not loaded right now holds no chest anybody can
                // reach. Asking for it anyway made the server generate it, on the
                // tick thread, while everything waited: a hauler choosing its route
                // over ninety-six blocks froze a real world for a second and a half,
                // and the block-by-block probe this used to fall back on (sixteen
                // thousand block reads a slice, each loading the chunk) was worse.
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                // Copy out of the live map: a consumer may empty a chest while
                // walking this list, and we will not hold the chunk's iterator.
                for (var entry : chunk.getBlockEntities().entrySet()) {
                    BlockPos pos = entry.getKey();
                    BlockEntity be = entry.getValue();
                    // A storehouse unit holding goods for a cube not yet whole again is not a store.
                    if (be instanceof com.jrpetty.mcassistant.block.StorehouseBlockEntity unit && !unit.isStore()) continue;
                    if (be instanceof Container && inBox(pos, min, max)
                        && (!settlerAsking() || isVillageStore(be))
                        && !isPrivate(level, pos)) {
                        out.add(new Found(pos.immutable(), be));
                    }
                }
            }
        }
        // The village's storehouse is one of its stores wherever on its square it went up: a cube
        // raised a few blocks past the edge of a look round the heart was a store nobody found —
        // goods cleared into it were gone, and the village counted no food in a full larder.
        // [sf] And inside the look as well, when the walk over the chunk did not find it: a chunk's map of
        // its block entities holds only those made so far, and a chunk come back from the disk makes them
        // as they are asked for — the door asked for by name is made then and there; walked past in the
        // map, it was not there, and a count of the stores could go without the storehouse.
        if (settlerAsking()) {
            java.util.Set<BlockPos> seen = new java.util.HashSet<>();
            for (Found f : out) seen.add(f.pos());
            for (BlockPos door : Storehouses.doorsNear(level, origin)) {
                if (seen.contains(door)) continue;                          // seen already
                LevelChunk chunk = level.getChunkSource().getChunkNow(door.getX() >> 4, door.getZ() >> 4);
                if (chunk == null) continue;
                BlockEntity be = chunk.getBlockEntity(door);
                if (be instanceof com.jrpetty.mcassistant.block.StorehouseBlockEntity store && store.isStore()
                        && !isPrivate(level, door)) {
                    out.add(new Found(door.immutable(), be));
                }
            }
        }
        if (settlerAsking()) keepOurs(level, origin, out);
        out.sort((a, b) -> Long.compare(a.pos().asLong(), b.pos().asLong()));
        return out;
    }

    /**
     * [sf] The storehouse units holding a store's goods while their cube is not whole (StorehouseBlock): not a
     * store to put anything into or take anything out of, but the village's goods all the same, for a count of
     * what it holds (Villages.stock).
     */
    public static List<Found> waitingGoods(Level level, BlockPos origin, int radius, int height) {
        BlockPos min = origin.offset(-radius, -height, -radius);
        BlockPos max = origin.offset(radius, height, radius);
        List<Found> out = new ArrayList<>(1);
        for (int cx = min.getX() >> 4; cx <= (max.getX() >> 4); cx++) {
            for (int cz = min.getZ() >> 4; cz <= (max.getZ() >> 4); cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (var entry : chunk.getBlockEntities().entrySet()) {
                    if (entry.getValue() instanceof com.jrpetty.mcassistant.block.StorehouseBlockEntity unit
                            && !unit.isStore() && !unit.isRemoved() && unit.hasGoods() && inBox(entry.getKey(), min, max)
                            && !isPrivate(level, entry.getKey())) {
                        out.add(new Found(entry.getKey().immutable(), unit));
                    }
                }
            }
        }
        return out;
    }

    /**
     * Yours alone: a container with a SIGN on it — any of its four sides or
     * sitting on its lid — is invisible to every assistant. Nothing is taken
     * from it, nothing is stashed into it, it never counts toward a
     * checklist, and no hauler routes to it.
     *
     * <p>This is the one chokepoint every chest question in the mod passes
     * through, so hanging one blank sign is the whole feature: no typing, no
     * menu, no per-bot setting. The sign does not have to say anything —
     * a sign is the mark.
     */
    public static boolean isPrivate(Level level, BlockPos chest) {
        if (com.jrpetty.mcassistant.pa.PaChests.barred(level, chest)) return true;   // [pa33] a Player AI Assistant's chest rules (only while one is thinking)
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            if (d == net.minecraft.core.Direction.DOWN) continue;   // under a chest: not a mark
            BlockPos beside = chest.relative(d);
            if (level.getChunkSource().getChunkNow(beside.getX() >> 4, beside.getZ() >> 4) == null) continue;
            if (level.getBlockState(beside).getBlock()
                    instanceof net.minecraft.world.level.block.SignBlock) {
                return true;
            }
        }
        return false;
    }

    private static boolean inBox(BlockPos p, BlockPos min, BlockPos max) {
        return p.getX() >= min.getX() && p.getX() <= max.getX()
            && p.getY() >= min.getY() && p.getY() <= max.getY()
            && p.getZ() >= min.getZ() && p.getZ() <= max.getZ();
    }

    /** Is any of these chests holding this? */
    public static boolean anyHolds(List<Found> chests, Predicate<ItemStack> what) {
        for (Found f : chests) {
            if (f.holds(what)) return true;
        }
        return false;
    }

    /** How many of this do these chests hold between them? */
    public static int countIn(List<Found> chests, Predicate<ItemStack> what) {
        int n = 0;
        for (Found f : chests) {
            if (!f.stillThere()) continue;
            Container c = f.container();
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (!s.isEmpty() && what.test(s)) n += s.getCount();
            }
        }
        return n;
    }

    /**
     * Is this container somewhere a LOAD may be put? A furnace, hopper,
     * dropper, dispenser and brewing stand are all Containers, and stashing
     * into one jams the machine and swallows the goods — a smelter once
     * posted its finished ingots straight back into the furnace they came
     * out of. Every chest picker asks this, so none of them can forget.
     */
    public static boolean isStashable(Found found) {
        BlockEntity be = found.blockEntity();
        return !(be instanceof net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity)
            && !(be instanceof net.minecraft.world.level.block.entity.HopperBlockEntity)
            && !(be instanceof net.minecraft.world.level.block.entity.DispenserBlockEntity)
            && !(be instanceof net.minecraft.world.level.block.entity.BrewingStandBlockEntity)
            && !Engineers.anyMachineInput(found.pos());     // [redstone] a machine's ore, fuel or delivery chest is the machine's
    }
}
