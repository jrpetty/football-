package com.jrpetty.mcassistant.block;

import com.jrpetty.mcassistant.item.HarbourItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * [harbour] A masthead's lines: each rope as two points relative to this block's corner, in the world's own frame (set when
 * the ship is put on the water or finished at the yard: Ships), kept to the hundredth of a block, and a flag for the
 * ratlines (a ladder of short lines between this shroud and the next).
 */
public class MastheadBlockEntity extends BlockEntity {

    /** Six numbers a rope (x0 y0 z0 x1 y1 z1, hundredths of a block from this block's corner), and a seventh: 1 a shroud with ratlines. */
    private int[] ropes = new int[0];

    public MastheadBlockEntity(BlockPos pos, BlockState state) {
        super(HarbourItems.MASTHEAD_BE.get(), pos, state);
    }

    public static final int STRIDE = 7;

    public int[] ropes() {
        return ropes;
    }

    public void setRopes(int[] r) {
        ropes = r == null ? new int[0] : r.clone();
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** Is rope {@code i} made fast at both ends: a block of the ship (not air or water) at or right beside each end? */
    public boolean made(int i) {
        int o = i * STRIDE;
        return o + 6 < ropes.length && fast(ropes[o], ropes[o + 1], ropes[o + 2]) && fast(ropes[o + 3], ropes[o + 4], ropes[o + 5]);
    }

    private boolean fast(int x, int y, int z) {
        if (level == null) return false;
        BlockPos p = BlockPos.containing(worldPosition.getX() + x / 100.0, worldPosition.getY() + y / 100.0, worldPosition.getZ() + z / 100.0);
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 1, 1))) {
            BlockState st = level.getBlockState(q);
            if (!st.isAir() && st.getFluidState().isEmpty()) return true;
        }
        return false;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.putIntArray("ropes", ropes);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        ropes = tag.getIntArray("ropes");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider reg) {
        CompoundTag t = new CompoundTag();
        saveAdditional(t, reg);
        return t;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
