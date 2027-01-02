package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * [tidy] What a player built in or near a town: never the tidy crew's to take down, however much it looks like a
 * stray block or a pillar. Every block a player sets down within reach of a town is written down here (kept with
 * the world, a level at a time), and forgotten again when a player breaks it.
 *
 * <p>[moat470] And what a player dug there: earth and rock taken out by hand. A moat round somebody's castle, a cellar begun, a shaft: nobody of the
 * town's fills it in.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class PlayerBlocks extends com.jrpetty.mcassistant.SavedBook {

    private static final String ID = "mc_assistant_player_blocks";
    /** How far from a town's heart a player's blocks are written down. */
    static final int NEAR = 160;
    /** The most kept for a level (the oldest forgotten first): a player who builds a castle by a town is still minded. */
    static final int MOST = 200_000;
    /** The most of a player's digging kept for a level. */
    static final int MOST_DUG = 100_000;

    private final it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet placed = new it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet(),
        dug = new it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet();

    private static PlayerBlocks of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(PlayerBlocks::new, PlayerBlocks::load, null), ID);
    }

    /** Did a player put this block here? */
    public static boolean placed(ServerLevel level, BlockPos pos) {
        PlayerBlocks p = of(level);
        return !p.placed.isEmpty() && p.placed.contains(pos.asLong());
    }

    /** [moat470] Did a player dig this cell out? */
    public static boolean dug(ServerLevel level, BlockPos pos) {
        PlayerBlocks p = of(level);
        return !p.dug.isEmpty() && p.dug.contains(pos.asLong());
    }

    /** Tests: as though a player had dug this cell out. */
    public static void digForTests(ServerLevel level, BlockPos pos) {
        PlayerBlocks p = of(level);
        p.dug.add(pos.asLong());
        p.setDirty();
    }

    /** [earning] A block a player laid for the town on a shift (Builder's hand): the town's, not the player's own. */
    public static void forget(ServerLevel level, BlockPos pos) {
        markForTests(level, pos, false);
    }

    /** Tests: as though a player had set a block down here (true) or broken it (false). */
    public static void markForTests(ServerLevel level, BlockPos pos, boolean on) {
        PlayerBlocks p = of(level);
        if (on) p.placed.add(pos.asLong()); else p.placed.remove(pos.asLong());
        p.setDirty();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlace(BlockEvent.EntityPlaceEvent e) {
        if (e.isCanceled() || !(e.getLevel() instanceof ServerLevel level) || !(e.getEntity() instanceof Player)) return;
        if (Villages.nearest(level, e.getPos(), NEAR) == null) return;
        PlayerBlocks p = of(level);
        p.dug.remove(e.getPos().asLong());
        if (p.placed.add(e.getPos().asLong())) {
            while (p.placed.size() > MOST) p.placed.removeFirstLong();
            p.setDirty();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent e) {
        if (e.isCanceled() || !(e.getLevel() instanceof ServerLevel level)) return;
        PlayerBlocks p = of(level);
        if (!p.placed.isEmpty() && p.placed.remove(e.getPos().asLong())) { p.setDirty(); return; }
        net.minecraft.world.level.block.state.BlockState st = e.getState();
        if (!st.is(net.minecraft.tags.BlockTags.DIRT) && !st.is(net.minecraft.tags.BlockTags.SAND) && !st.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)
                && !st.is(net.minecraft.world.level.block.Blocks.GRAVEL)) return;
        if (e.getPlayer() == null || Villages.nearest(level, e.getPos(), NEAR) == null) return;
        if (!p.dug.add(e.getPos().asLong())) return;
        while (p.dug.size() > MOST_DUG) p.dug.removeFirstLong();
        p.setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLongArray("placed", p().toLongArray());
        tag.putLongArray("dug", dug.toLongArray());
        return tag;
    }

    private it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet p() {
        return placed;
    }

    private static PlayerBlocks load(CompoundTag tag, HolderLookup.Provider registries) {
        PlayerBlocks p = new PlayerBlocks();
        for (long l : tag.getLongArray("placed")) p.placed.add(l);
        for (long l : tag.getLongArray("dug")) p.dug.add(l);
        return p;
    }
}
