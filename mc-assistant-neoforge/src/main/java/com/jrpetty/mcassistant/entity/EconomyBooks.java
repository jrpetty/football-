package com.jrpetty.mcassistant.entity;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;

/**
 * [0.384.0] The day's books of every village's work (Economy: today's so far, and yesterday's), kept with the world. They were in
 * the server's memory only: whatever a town had made before the world was closed was never counted, its output for the day came out
 * short, and its trade credit and its prices with it; and yesterday's goods, item by item, were blank till the next morning.
 */
public final class EconomyBooks extends com.jrpetty.mcassistant.SavedBook {

    private static final String ID = "mc_assistant_day_books";

    /** The server whose books have been read. */
    @Nullable private static MinecraftServer readFor;
    /** The books as this world's save had them. */
    private CompoundTag kept = new CompoundTag();

    public EconomyBooks() {}

    /** Read this world's books, once a session. */
    static void ready() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == readFor || server == null) return;
        readFor = server;                                                // (first: what is read asks for nothing more)
        EconomyBooks b = server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(EconomyBooks::new, EconomyBooks::load, null), ID);
        Economy.takeUp(b.kept);
        Leader.takeUp(b.kept.getCompound("leader"));                      // [week100]
        Larder.takeUp(b.kept.getCompound("larder"));
        OreFlow.takeUp(b.kept.getCompound("ore"));
    }

    /** A world opening or closing, its memory wiped (SessionReset): the books are read again the next time they are asked for. */
    static void forget() {
        readFor = null;
    }

    public static EconomyBooks load(CompoundTag tag, HolderLookup.Provider registries) {
        EconomyBooks b = new EconomyBooks();
        b.kept = tag;
        return b;
    }

    /** Written whenever the world is: the books change with every armful brought in. */
    @Override
    public boolean isDirty() {
        return true;
    }

    /** [week100] Tests: the food books written out and read back into an empty memory: the meals in so far today. */
    public static int reopenedForTests(java.util.UUID village) {
        CompoundTag leader = Leader.saved().copy(), larder = Larder.saved().copy(), ore = OreFlow.saved().copy();
        Leader.forgetFoodForTests();
        Larder.resetForTests();
        OreFlow.forgetForTests();
        Leader.takeUp(leader);
        Larder.takeUp(larder);
        OreFlow.takeUp(ore);
        return Leader.foodInForTests(village);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.merge(Economy.saved());
        tag.put("leader", Leader.saved());                                // [week100] the food in today, and where it came from
        tag.put("larder", Larder.saved());
        tag.put("ore", OreFlow.saved());
        return tag;
    }
}
