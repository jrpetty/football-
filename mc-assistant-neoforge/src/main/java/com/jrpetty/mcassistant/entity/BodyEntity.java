package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * [detective] A body: what every death leaves (Bodies), lying where it fell and settled on the ground as a body settles
 * (on its back or its side, tilted with the slope it lies on, never floating, never sunk in the earth). It carries who
 * it was and how it looked (for the client to draw the person, client/BodyRenderer), the cause and the hour, and for a
 * player (when the config says so) the things it died with. Right-click it to examine it (Bodies.examine). It stays till
 * it is buried at a funeral, taken by the undertaker, or quietly taken away after a while.
 *
 * <p>The info tag, synced: "name", "who" (UUID), "kind" (folk / player / soldier / mob), "type" (the entity type, for a
 * mob), "data" (the dead's own synced looks, as bytes), "gear" (what it wore), "cause", "died" (the day time), "pose"
 * (0 on its back, 1 on its side, 2 face down), "tilt" and "roll" (degrees, from the ground under it), "covered".
 */
public class BodyEntity extends Entity {

    private static final EntityDataAccessor<CompoundTag> INFO = SynchedEntityData.defineId(BodyEntity.class, EntityDataSerializers.COMPOUND_TAG);

    /** A player's things, when its body holds them. */
    final SimpleContainer items = new SimpleContainer(54);
    /** The game time it fell (for the timeout), and whether the ground under it has been read. */
    long born = -1;
    boolean settled;
    int caseId;

    public BodyEntity(EntityType<? extends BodyEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(INFO, new CompoundTag());
    }

    public CompoundTag info() {
        return entityData.get(INFO);
    }

    void setInfo(CompoundTag t) {
        entityData.set(INFO, t.copy());
    }

    void putInfo(String key, String value) {
        CompoundTag t = info().copy();
        t.putString(key, value);
        setInfo(t);
    }

    public String deadName() { return info().getString("name"); }

    @Nullable
    public UUID who() { return info().hasUUID("who") ? info().getUUID("who") : null; }

    public String kind() { return info().getString("kind"); }

    public String cause() { return info().getString("cause"); }

    public long died() { return info().getLong("died"); }

    public boolean holdsItems() {
        for (int i = 0; i < items.getContainerSize(); i++) if (!items.getItem(i).isEmpty()) return true;
        return false;
    }

    // ------------------------------------------------------------------ the world

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && born < 0) born = level().getGameTime();
        // It falls and settles as a body does: down onto whatever is under it, and there it stays.
        Vec3 v = getDeltaMovement();
        if (!onGround()) setDeltaMovement(v.x * 0.5, Math.max(-0.6, v.y - 0.06), v.z * 0.5);
        else setDeltaMovement(0, 0, 0);
        if (getDeltaMovement().lengthSqr() > 1.0E-6) move(MoverType.SELF, getDeltaMovement());
        if (level() instanceof ServerLevel sl) {
            if (onGround() && !settled) settle(sl);
            if (tickCount % 40 == 0) Bodies.tick(sl, this);
        }
    }

    /** Lie with the ground: the slope under the head and the feet, and from side to side, read once it has landed. */
    void settle(ServerLevel level) {
        settled = true;
        float yaw = getYRot();
        double rad = Math.toRadians(yaw);
        double hx = -Math.sin(rad) * 0.8, hz = Math.cos(rad) * 0.8;   // the head lies 0.8 along its facing
        double head = ground(level, getX() + hx, getZ() + hz), feet = ground(level, getX() - hx, getZ() - hz);
        double left = ground(level, getX() + hz * 0.5, getZ() - hx * 0.5), right = ground(level, getX() - hz * 0.5, getZ() + hx * 0.5);
        float tilt = (float) Math.toDegrees(Math.atan2(head - feet, 1.6));
        float roll = (float) Math.toDegrees(Math.atan2(left - right, 0.8));
        CompoundTag t = info().copy();
        t.putFloat("tilt", Math.max(-35F, Math.min(35F, tilt)));
        t.putFloat("roll", Math.max(-30F, Math.min(30F, roll)));
        setInfo(t);
    }

    /** The top of the ground at (x, z) near its own height. */
    private double ground(ServerLevel level, double x, double z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(Math.floor(x), Math.floor(getY()) + 1, Math.floor(z));
        for (int i = 0; i < 4; i++) {
            if (!level.getBlockState(m).getCollisionShape(level, m).isEmpty()) break;
            m.move(0, -1, 0);
        }
        var shape = level.getBlockState(m).getCollisionShape(level, m);
        if (shape.isEmpty()) return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, m.getX(), m.getZ());
        return m.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer sp) com.jrpetty.mcassistant.Guard.run("a body examined", () -> Bodies.examine(sp, this));
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 96 * 96;
    }

    // ------------------------------------------------------------------ kept

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        setInfo(tag.getCompound("info"));
        born = tag.contains("born") ? tag.getLong("born") : -1;
        settled = tag.getBoolean("settled");
        caseId = tag.getInt("case");
        ListTag l = tag.getList("items", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size() && i < items.getContainerSize(); i++) {
            CompoundTag c = l.getCompound(i);
            items.setItem(c.getInt("slot"), ItemStack.parseOptional(registryAccess(), c.getCompound("stack")));
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.put("info", info().copy());
        tag.putLong("born", born);
        tag.putBoolean("settled", settled);
        tag.putInt("case", caseId);
        ListTag l = new ListTag();
        for (int i = 0; i < items.getContainerSize(); i++) {
            ItemStack s = items.getItem(i);
            if (s.isEmpty()) continue;
            CompoundTag c = new CompoundTag();
            c.putInt("slot", i);
            c.put("stack", s.save(registryAccess()));
            l.add(c);
        }
        tag.put("items", l);
    }
}
