package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [bridgefix] The bridges drawn, kept with the world: each kit bridge's (and kit stair's) blocks as they were drawn, so a
 * bridge half built when the server stopped is finished as it was begun, never drawn again over the half of it that stands
 * (a stair cut halfway up a bank, drawn again, found the bank already met at its first tread and was never finished; the
 * way to a mine, looked at again after a restart, was planned anew a block or two aside of the half-laid deck). Also what
 * the town keeps up once a bridge is open: a block that has gone (a light it could not hang, a railing knocked out) is laid
 * again (BridgeKit.keep).
 */
public final class BridgeBook extends com.jrpetty.mcassistant.SavedBook {

    private static final String ID = "mc_assistant_bridges";

    /** By owner|key: {shape, family, owner, key, palette, pos, st, kind, done}. */
    private CompoundTag plans = new CompoundTag();
    @Nullable private static BridgeBook loose;

    /** [open98] The room a folk walks in over every deck and stair in the book (feet, head, and the hop up a stair), the cells
     *  that are the bridges' own, and the columns a bridge or a stair stands in with its height there; worked out once, then
     *  added to as plans are written down. Null: to be worked out afresh. */
    @Nullable private it.unimi.dsi.fastutil.longs.LongOpenHashSet lane, solid;
    private final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap decks = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();

    public BridgeBook() {}

    static BridgeBook of() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            if (loose == null) loose = new BridgeBook();
            return loose;
        }
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(BridgeBook::new, BridgeBook::load, null), ID);
    }

    public static BridgeBook load(CompoundTag tag, HolderLookup.Provider registries) {
        BridgeBook b = new BridgeBook();
        b.plans = tag.getCompound("plans");
        return b;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("plans", plans.copy());
        return tag;
    }

    private void lanes() {
        if (lane != null) return;
        lane = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        solid = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        decks.clear();
        for (String k : plans.getAllKeys()) {
            BridgeKit.Plan p = read(plans.getCompound(k));
            if (p != null) lanes(p);
        }
    }

    private void lanes(BridgeKit.Plan p) {
        for (BridgeKit.Piece pc : p.pieces) {
            if (pc.state().isAir()) continue;
            solid.add(pc.pos().asLong());
            if ("DSL".indexOf(pc.kind()) < 0) continue;
            for (int up = 1; up <= (pc.kind() == 'S' ? 3 : 2); up++) lane.add(pc.pos().above(up).asLong());
            decks.put(net.minecraft.world.level.ChunkPos.asLong(pc.pos().getX(), pc.pos().getZ()), pc.pos().getY());
        }
    }

    /**
     * [open98] Is this the room somebody walks in over a bridge's deck or up a stair of the town's? Nothing is stood in it: no
     * lamp post, no bench, no earth tipped in to level the ground (a post in the middle of a deck one lane wide shut a mine off).
     */
    static boolean lane(net.minecraft.world.level.Level level, BlockPos pos) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel) || !level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) return false;
        BridgeBook b = of();
        if (b.plans.isEmpty()) return false;
        b.lanes();
        return b.lane.contains(pos.asLong()) && !b.solid.contains(pos.asLong());
    }

    /** [open98] Is this on a bridge or a stair in the book, or within a block of one, at about its height? */
    static boolean byBridge(net.minecraft.world.level.Level level, BlockPos pos) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel) || !level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) return false;
        BridgeBook b = of();
        if (b.plans.isEmpty()) return false;
        b.lanes();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            long k = net.minecraft.world.level.ChunkPos.asLong(pos.getX() + dx, pos.getZ() + dz);
            if (b.decks.containsKey(k) && Math.abs(b.decks.get(k) - pos.getY()) <= 5) return true;
        }
        return false;
    }

    static String id(UUID owner, String key) {
        return owner + "|" + key;
    }

    /** A plan written down as drawn. */
    static void put(UUID owner, BridgeKit.Plan p) {
        CompoundTag t = new CompoundTag();
        t.putString("shape", p.shape.encode());
        t.putString("family", p.family.name());
        t.putString("owner", owner.toString());
        t.putString("key", p.key);
        Map<BlockState, Integer> index = new HashMap<>();
        ListTag palette = new ListTag();
        long[] pos = new long[p.pieces.size()];
        int[] st = new int[p.pieces.size()];
        byte[] kind = new byte[p.pieces.size()];
        for (int i = 0; i < p.pieces.size(); i++) {
            BridgeKit.Piece pc = p.pieces.get(i);
            Integer n = index.get(pc.state());
            if (n == null) {
                n = palette.size();
                index.put(pc.state(), n);
                palette.add(NbtUtils.writeBlockState(pc.state()));
            }
            pos[i] = pc.pos().asLong();
            st[i] = n;
            kind[i] = (byte) pc.kind();
        }
        t.put("palette", palette);
        t.put("pos", new LongArrayTag(pos));
        t.put("st", new IntArrayTag(st));
        t.put("kind", new ByteArrayTag(kind));
        BridgeBook b = of();
        CompoundTag was = b.plans.getCompound(id(owner, p.key));
        if (was.getBoolean("done")) t.putBoolean("done", true);
        b.plans.put(id(owner, p.key), t);
        if (!was.isEmpty()) b.lane = null; else if (b.lane != null) b.lanes(p);
        b.setDirty();
    }

    /** The plan written down under this owner and key, read back; null if none. */
    @Nullable
    static BridgeKit.Plan get(UUID owner, String key) {
        CompoundTag t = of().plans.getCompound(id(owner, key));
        return t.isEmpty() ? null : read(t);
    }

    @Nullable
    private static BridgeKit.Plan read(CompoundTag t) {
        BridgeKit.Shape shape = BridgeKit.Shape.decode(t.getString("shape"));
        if (shape == null) return null;
        BridgeKit.Family family = BridgeKit.named(t.getString("family"));
        HolderLookup<net.minecraft.world.level.block.Block> blocks = net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup();
        ListTag palette = t.getList("palette", Tag.TAG_COMPOUND);
        List<BlockState> states = new ArrayList<>();
        for (int i = 0; i < palette.size(); i++) states.add(NbtUtils.readBlockState(blocks, palette.getCompound(i)));
        long[] pos = t.getLongArray("pos");
        int[] st = t.getIntArray("st");
        byte[] kind = t.getByteArray("kind");
        List<BridgeKit.Piece> pieces = new ArrayList<>();
        for (int i = 0; i < pos.length && i < st.length && i < kind.length; i++) {
            if (st[i] < 0 || st[i] >= states.size()) continue;
            pieces.add(new BridgeKit.Piece(BlockPos.of(pos[i]), states.get(st[i]), (char) kind[i]));
        }
        return new BridgeKit.Plan(t.getString("key"), shape, family, pieces);
    }

    /** Is this plan finished (laid to its last block once)? */
    static boolean done(UUID owner, String key) {
        return of().plans.getCompound(id(owner, key)).getBoolean("done");
    }

    static void done(UUID owner, String key, boolean done) {
        BridgeBook b = of();
        CompoundTag t = b.plans.getCompound(id(owner, key));
        if (t.isEmpty()) return;
        t.putBoolean("done", done);
        b.plans.put(id(owner, key), t);
        b.setDirty();
    }

    /** Every plan written down for this owner whose key starts so, read back (the finished ones too if {@code all}). */
    static List<BridgeKit.Plan> of(UUID owner, String prefix, boolean all) {
        List<BridgeKit.Plan> out = new ArrayList<>();
        String head = owner + "|" + prefix;
        for (String k : of().plans.getAllKeys()) {
            if (!k.startsWith(head)) continue;
            CompoundTag t = of().plans.getCompound(k);
            if (!all && t.getBoolean("done")) continue;
            BridgeKit.Plan p = read(t);
            if (p != null) out.add(p);
        }
        return out;
    }

    /** Forgotten (a road gone, the tests). */
    static void forget(UUID owner, String key) {
        BridgeBook b = of();
        b.plans.remove(id(owner, key));
        b.lane = null;
        b.setDirty();
    }

    public static void resetForTests() {
        of().plans = new CompoundTag();
        of().lane = null;
    }

    /** Tests: the book written out and read back, as a restart does. */
    public static void roundTripForTests() {
        BridgeBook b = of();
        CompoundTag saved = b.save(new CompoundTag(), null);
        b.plans = load(saved, null).plans;
        b.lane = null;
    }
}
