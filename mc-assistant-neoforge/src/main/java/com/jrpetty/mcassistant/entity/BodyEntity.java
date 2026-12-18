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
    /** The game time it fell, or UNSET till its first tick (a game time can be any number, so no -1). */
    long born = UNSET;
    static final long UNSET = Long.MIN_VALUE;
    boolean settled;
    private int nudges;
    /** [crimescene] In the water: the bank it drifts to (looked for now and then), never kept. */
    @Nullable private BlockPos shore;
    private int shoreLooked = -100;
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
        if (!level().isClientSide && born == UNSET) born = level().getGameTime();
        // It falls and settles as a body does: down onto whatever is under it, and there it stays.
        Vec3 v = getDeltaMovement();
        if (isInWater()) {
            // [crimescene] Water: it comes up to the surface and drifts slowly to the nearest bank, and lies there; never on
            // the riverbed out of sight, never bobbing for ever where the bank is near.
            settled = false;
            double depth = getFluidHeight(net.minecraft.tags.FluidTags.WATER);
            double up = depth > 0.3 ? 0.05 : depth < 0.15 ? -0.02 : 0.0;
            double dx = 0, dz = 0;
            if (level() instanceof ServerLevel sl) {
                if (shore == null && tickCount - shoreLooked >= 20) { shoreLooked = tickCount; shore = shore(sl); }
                if (shore != null) {
                    double tx = shore.getX() + 0.5 - getX(), tz = shore.getZ() + 0.5 - getZ(), len = Math.sqrt(tx * tx + tz * tz);
                    if (len > 0.05) { dx = tx / len * 0.045; dz = tz / len * 0.045; }
                }
            }
            setDeltaMovement(dx, up, dz);
            move(MoverType.SELF, getDeltaMovement());
            // Against the bank: up onto it at the water's edge (a body washes up; it does not climb).
            if (horizontalCollision && shore != null && (dx != 0 || dz != 0)) {
                double lift = shore.getY() + 0.01 - getY();
                double hx = shore.getX() + 0.5 - getX(), hz = shore.getZ() + 0.5 - getZ();
                Vec3 to = new Vec3(shore.getX() + 0.5, shore.getY() + 0.01, shore.getZ() + 0.5);
                if (lift > 0 && lift < 1.6 && hx * hx + hz * hz < 1.8 * 1.8 && level().noCollision(this, getBoundingBox().move(to.subtract(position())))) {
                    setPos(to.x, to.y, to.z);
                    setDeltaMovement(0, 0, 0);
                }
            }
        } else {
            if (!onGround()) setDeltaMovement(v.x * 0.5, Math.max(-0.6, v.y - 0.06), v.z * 0.5);
            else setDeltaMovement(0, 0, 0);
            if (getDeltaMovement().lengthSqr() > 1.0E-6) move(MoverType.SELF, getDeltaMovement());
        }
        if (level() instanceof ServerLevel sl) {
            if (onGround() && !settled && !isInWater()) settle(sl);
            if (tickCount % 40 == 0) Bodies.tick(sl, this);
        }
    }

    /** Along the body, feet (-) to head (+), and across it: where the ground is read. */
    private static final double[] ALONG = {-0.9, -0.675, -0.45, -0.225, 0, 0.225, 0.45, 0.675, 0.9};
    private static final double[] ACROSS = {-0.3, 0, 0.3};

    /**
     * Lie with the ground, once it has landed: first off a wall or a step's riser it fell against (a small shift, as a
     * body slumps away from it), then along the lowest line that clears the ground under it (detective/Rest), tilted
     * head to feet and rolled side to side, lifted to that line ("lift", for the renderer). Its box is narrow (it lands
     * on the ground under its middle, never perched on a block's edge with the rest of it in the air).
     */
    void settle(ServerLevel level) {
        double y = getY();
        // Perched on a block's edge with the ground under its middle lower: it slides off (a little each tick) and falls.
        if (nudges < 10 && ground(level, getX(), getZ()) < y - 0.25) {
            nudges++;
            // Away from the high ground it is caught on: the sum of the ways that are higher than under its middle.
            double c = ground(level, getX(), getZ()), bx = 0, bz = 0;
            for (int i = 0; i < 8; i++) {
                double a = Math.PI * i / 4, ox = Math.cos(a), oz = Math.sin(a);
                double up = ground(level, getX() + ox * 0.35, getZ() + oz * 0.35) - c;
                if (up > 0.05) { bx -= ox * up; bz -= oz * up; }
            }
            double len = Math.sqrt(bx * bx + bz * bz);
            if (len < 1.0E-6) { bx = 0; bz = 0; } else { bx = bx / len * 0.175; bz = bz / len * 0.175; }
            setPos(getX() + bx, y, getZ() + bz);
            setOnGround(false);                             // and the next tick lets it fall, if it is clear
            setDeltaMovement(0, -0.1, 0);
            return;
        }
        settled = true;
        double rad = Math.toRadians(getYRot());
        double fx = -Math.sin(rad), fz = Math.cos(rad);     // toward the head
        double sx = fz, sz = -fx;                           // toward its left
        // Off a wall or riser: at the head or the feet, or at a side.
        for (int i = 0; i < 6; i++) {
            double head = ground(level, getX() + fx * 0.9, getZ() + fz * 0.9), feet = ground(level, getX() - fx * 0.9, getZ() - fz * 0.9);
            double left = ground(level, getX() + sx * 0.3, getZ() + sz * 0.3), right = ground(level, getX() - sx * 0.3, getZ() - sz * 0.3);
            double dx = 0, dz = 0;
            if (head > y + 1.2 && feet <= y + 1.2) { dx -= fx * 0.15; dz -= fz * 0.15; }
            else if (feet > y + 1.2 && head <= y + 1.2) { dx += fx * 0.15; dz += fz * 0.15; }
            if (left > y + 0.5 && right <= y + 0.5) { dx -= sx * 0.15; dz -= sz * 0.15; }
            else if (right > y + 0.5 && left <= y + 0.5) { dx += sx * 0.15; dz += sz * 0.15; }
            if (dx == 0 && dz == 0) break;
            double nx = getX() + dx, nz = getZ() + dz;
            if (Math.abs(ground(level, nx, nz) - y) > 0.01) break;          // never off its own ground
            setPos(nx, y, nz);
        }
        double[] g = new double[ALONG.length];
        for (int i = 0; i < ALONG.length; i++) g[i] = ground(level, getX() + fx * ALONG[i], getZ() + fz * ALONG[i]);
        double[] along = com.jrpetty.mcassistant.detective.Rest.line(ALONG, g, Math.tan(Math.toRadians(35)));
        double[] h = new double[ACROSS.length];
        for (int i = 0; i < ACROSS.length; i++) h[i] = ground(level, getX() + sx * ACROSS[i], getZ() + sz * ACROSS[i]);
        double[] across = com.jrpetty.mcassistant.detective.Rest.line(ACROSS, h, Math.tan(Math.toRadians(25)));
        float tilt = (float) Math.toDegrees(Math.atan(along[1]));
        float roll = (float) Math.toDegrees(Math.atan(across[1]));
        double lift = Math.max(along[0], across[0]) - y;
        CompoundTag t = info().copy();
        t.putFloat("tilt", tilt);
        t.putFloat("roll", roll);
        t.putFloat("lift", (float) Math.max(-0.2, Math.min(1.2, lift)));
        setInfo(t);
    }

    @Override
    public float getPickRadius() {
        return 0.45F;                                       // its box is narrow; the whole of it can be clicked
    }

    @Override
    public net.minecraft.world.phys.AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(1.0, 0.5, 1.0);
    }

    /** It steps up onto a low bank as it drifts in. */
    @Override
    public float maxUpStep() {
        return isInWater() ? 1.05F : 0.0F;
    }

    /** The nearest bank: open ground over firm footing, out of the water, at about the water's height. */
    @Nullable
    private BlockPos shore(ServerLevel level) {
        BlockPos at = blockPosition();
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-8, -1, -8), at.offset(8, 2, 8))) {
            var here = level.getBlockState(p);
            if (!here.getCollisionShape(level, p).isEmpty() || !here.getFluidState().isEmpty()) continue;
            BlockPos below = p.below();
            var under = level.getBlockState(below);
            if (!under.getFluidState().isEmpty() || !under.isFaceSturdy(level, below, net.minecraft.core.Direction.UP)) continue;
            if (!level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) continue;
            double d = p.distSqr(at);
            if (d < bd) { bd = d; best = p.immutable(); }
        }
        return best;
    }

    /**
     * The top of the ground at (x, z) near its own height: at that very point (the low half of a stair or a slab's edge
     * reads as low as it is, so the body never hovers over a step).
     */
    private double ground(ServerLevel level, double x, double z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(Math.floor(x), Math.floor(getY()) + 1, Math.floor(z));
        for (int i = 0; i < 5; i++) {
            var shape = level.getBlockState(m).getCollisionShape(level, m);
            if (!shape.isEmpty()) {
                double fx = x - m.getX(), fz = z - m.getZ(), top = -1;
                for (net.minecraft.world.phys.AABB b : shape.toAabbs()) {
                    if (fx >= b.minX - 1.0E-3 && fx <= b.maxX + 1.0E-3 && fz >= b.minZ - 1.0E-3 && fz <= b.maxZ + 1.0E-3) top = Math.max(top, b.maxY);
                }
                if (top >= 0) return m.getY() + top;
                if (i == 0) return m.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);   // a post or a pane right beside it: in its way
            }
            m.move(0, -1, 0);
        }
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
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
        born = tag.contains("born") && tag.getLong("born") != -1 ? tag.getLong("born") : UNSET;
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
