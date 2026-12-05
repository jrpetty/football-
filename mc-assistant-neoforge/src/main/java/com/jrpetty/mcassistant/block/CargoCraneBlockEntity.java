package com.jrpetty.mcassistant.block;

import com.jrpetty.mcassistant.item.HarbourItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * [harbour] The crane's work in hand: a lift from one place to another (relative to the crane, in blocks), when it began
 * (game time) and how long it takes, and what is in the net. The server sets a lift (Docks.lift); the client draws the
 * hook going down, the load coming up, the jib slewing round and luffing in or out, the load set down and the hook rising
 * empty (CargoCraneRenderer). Idle, the jib rests over the quay.
 */
public class CargoCraneBlockEntity extends BlockEntity {

    public static final int LIFT_TICKS = 160;

    private long start = Long.MIN_VALUE / 2;
    private int ticks = LIFT_TICKS;
    private float fx, fy, fz, tx, ty, tz;
    private ItemStack load = ItemStack.EMPTY;
    /** Where the jib rests between lifts: the last place it set a load down. */
    private float rx = 0, ry = 0, rz = 3;

    public CargoCraneBlockEntity(BlockPos pos, BlockState state) {
        super(HarbourItems.CRANE_BE.get(), pos, state);
    }

    /** A lift begun now: from (fx, fy, fz) to (tx, ty, tz), relative to the crane's block, with this in the net. */
    public void lift(long now, float fx, float fy, float fz, float tx, float ty, float tz, ItemStack load) {
        this.start = now;
        this.ticks = LIFT_TICKS;
        this.fx = fx;
        this.fy = fy;
        this.fz = fz;
        this.tx = tx;
        this.ty = ty;
        this.tz = tz;
        this.load = load.copyWithCount(1);
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** Is a lift under way (the server's own view: the next waits for it)? */
    public boolean busy(long now) {
        return now - start < ticks;
    }

    public long start() { return start; }
    public int ticks() { return ticks; }
    public float[] from() { return new float[]{ fx, fy, fz }; }
    public float[] to() { return new float[]{ tx, ty, tz }; }
    public float[] rest() { return new float[]{ rx, ry, rz }; }
    public ItemStack load() { return load; }

    public static void clientTick(Level level, BlockPos pos, BlockState state, CargoCraneBlockEntity be) {
        long now = level.getGameTime();
        long into = now - be.start;
        if (into == 1 || into == be.ticks * 35 / 100 || into == be.ticks * 80 / 100) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 4, pos.getZ() + 0.5, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.6F, 0.7F, false);
        }
        if (into == be.ticks) {
            be.rx = be.tx;
            be.ry = be.ty;
            be.rz = be.tz;
        }
        ParticleOptions gull = HarbourItems.gull();
        if (gull != null && level.isDay() && level.random.nextInt(900) == 0) {
            level.addParticle(gull, pos.getX() + 0.5 + level.random.nextGaussian() * 6, pos.getY() + 10 + level.random.nextInt(6),
                pos.getZ() + 0.5 + level.random.nextGaussian() * 6, 0, 0, 0);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.putLong("start", start);
        tag.putInt("ticks", ticks);
        tag.putFloat("fx", fx); tag.putFloat("fy", fy); tag.putFloat("fz", fz);
        tag.putFloat("tx", tx); tag.putFloat("ty", ty); tag.putFloat("tz", tz);
        tag.putFloat("rx", rx); tag.putFloat("ry", ry); tag.putFloat("rz", rz);
        if (!load.isEmpty()) tag.put("load", load.save(reg));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        start = tag.contains("start") ? tag.getLong("start") : Long.MIN_VALUE / 2;
        ticks = tag.contains("ticks") ? tag.getInt("ticks") : LIFT_TICKS;
        fx = tag.getFloat("fx"); fy = tag.getFloat("fy"); fz = tag.getFloat("fz");
        tx = tag.getFloat("tx"); ty = tag.getFloat("ty"); tz = tag.getFloat("tz");
        if (tag.contains("rx")) { rx = tag.getFloat("rx"); ry = tag.getFloat("ry"); rz = tag.getFloat("rz"); }
        load = tag.contains("load") ? ItemStack.parseOptional(reg, tag.getCompound("load")) : ItemStack.EMPTY;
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
