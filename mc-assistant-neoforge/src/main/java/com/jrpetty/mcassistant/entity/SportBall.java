package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.sport.BallPhysics;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * [sports6] A ball in the world, of whichever game (FootballEntity, BasketballEntity, GolfBallEntity): its flight, bounce and
 * roll are BallPhysics' (one model, each ball its own numbers), worked out on the server, which is the truth, and on each
 * client between the server's words, so it never stutters.
 *
 * <p><b>The wire.</b> The server sends where the ball is and how it goes every tick (the game's own tracking, at an interval
 * of one), and its spin when that changes by more than a little (a kick, a bounce that grips). A client runs the same
 * physics from what it was told, so between words the ball goes on as it would; when a word comes the client's ball is
 * drawn halfway to it each tick, never snapped (unless it is a block or more out, a ball taken up and set down). The spin
 * turns the ball as it is drawn: a roll's turn, a struck ball's backspin, a curler's sidespin.
 *
 * <p><b>Held.</b> A ball can be carried (a basketball dribbled, held for a shot): then it goes with whoever holds it, on
 * the server and on every client alike, from the holder's own place and the ball's own rule for it ({@link #carried}).
 *
 * <p><b>The town's.</b> A ball out of the town's stores (a match's, a kickabout's, a round of golf's) goes back into them
 * by itself when nobody has played with it for a minute; a player's ball stays where it is.
 */
public abstract class SportBall extends Entity {

    private static final EntityDataAccessor<ItemStack> ITEM = SynchedEntityData.defineId(SportBall.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Vector3f> SPIN = SynchedEntityData.defineId(SportBall.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Integer> HOLDER = SynchedEntityData.defineId(SportBall.class, EntityDataSerializers.INT);

    /** How long a town's ball lies unplayed with before it goes back into the stores (ticks). */
    static final long UNUSED = 1200L;

    protected final BallPhysics.State st = new BallPhysics.State();
    protected final BallPhysics.Shapes shapes = new BallPhysics.Shapes();
    protected final BallPhysics.Events ev = new BallPhysics.Events();
    @Nullable private BallWorld world;

    /** The town whose ball it is (out of its stores), or null for a player's. */
    @Nullable protected UUID town;
    /** Who touched it last and when, and who before them (an assist). */
    @Nullable protected UUID lastKicker, prevKicker;
    protected long lastKickAt = -1000L;
    /** When a game last said it was playing with it (game time). */
    protected long heldAt;
    /** The spin last sent. */
    private final Vector3f sentSpin = new Vector3f();

    /** Client: the server's last word on where it is, and whether there is one to be drawn toward. */
    private double tx, ty, tz;
    private boolean target;
    /** Client: the way the ball is turned, now and a tick ago (the renderer blends them). */
    public final Quaternionf spin = new Quaternionf(), spinO = new Quaternionf();

    protected SportBall(EntityType<? extends SportBall> type, Level level) {
        super(type, level);
    }

    /** This ball's numbers. */
    public abstract BallPhysics.Ball spec();

    /** What it is as a thing in the hand. */
    protected abstract ItemStack defaultItem();

    // ------------------------------------------------------------------ the data

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(ITEM, ItemStack.EMPTY);
        builder.define(SPIN, new Vector3f());
        builder.define(HOLDER, -1);
    }

    public ItemStack getItem() {
        ItemStack s = entityData.get(ITEM);
        return s.isEmpty() ? defaultItem() : s;
    }

    public void setItem(ItemStack s) {
        entityData.set(ITEM, s.copyWithCount(1));
    }

    @Nullable
    public UUID town() {
        return town;
    }

    public void setTown(@Nullable UUID town) {
        this.town = town;
    }

    @Nullable
    public UUID lastKicker() {
        return lastKicker;
    }

    @Nullable
    public UUID prevKicker() {
        return prevKicker;
    }

    public long lastKickAt() {
        return lastKickAt;
    }

    /** A game is playing with it now: it is not to go home by itself. */
    public void inUse(long now) {
        heldAt = now;
    }

    /** The entity holding it (a dribbler), or null. */
    @Nullable
    public Entity holder() {
        int id = entityData.get(HOLDER);
        return id < 0 ? null : level().getEntity(id);
    }

    public boolean held() {
        return entityData.get(HOLDER) >= 0;
    }

    /** Taken up by this one (null: let go where it is, as it is going). */
    public void hold(@Nullable Entity by) {
        entityData.set(HOLDER, by == null ? -1 : by.getId());
        if (by != null) {
            touched(by);
            setDeltaMovement(Vec3.ZERO);
            st.vel(0, 0, 0).spin(0, 0, 0);
        }
    }

    /** The ball's centre (the entity stands on its bottom). */
    public Vec3 centre() {
        return new Vec3(getX(), getY() + spec().radius, getZ());
    }

    /** Lying still on the ground. */
    public boolean resting() {
        return st.still || onGroundNow() && getDeltaMovement().lengthSqr() < 1.0E-5;
    }

    public boolean onGroundNow() {
        return st.ground;
    }

    public BallPhysics.Surface under() {
        return st.under;
    }

    public Vec3 spinNow() {
        return new Vec3(st.wx, st.wy, st.wz);
    }

    // ------------------------------------------------------------------ struck

    /** Struck: off it goes this way (blocks a tick) with this spin (radians a tick), and it remembers who. */
    public void strike(Vec3 velocity, Vec3 spinTo, @Nullable Entity by) {
        if (held()) entityData.set(HOLDER, -1);
        setDeltaMovement(velocity);
        st.set(getX(), getY() + spec().radius, getZ()).vel(velocity.x, velocity.y, velocity.z).spin(spinTo.x, spinTo.y, spinTo.z);
        hasImpulse = true;
        if (by != null) touched(by);
        lastKickAt = level().getGameTime();
        if (!level().isClientSide) {
            sendSpin(true);
            double power = velocity.length();
            struckSound(power);
            if (power > 0.5 && level() instanceof ServerLevel server && st.ground) {
                BlockState under = level().getBlockState(blockPosition().below());
                if (!under.isAir()) server.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), getX(), getY() + 0.05, getZ(), 6,
                    0.15, 0.02, 0.15, 0.05);
            }
        }
    }

    /** Struck rolling true along the ground (a pass along the turf, a putt): the spin to match its run. */
    public void roll(Vec3 velocity, @Nullable Entity by) {
        double r = spec().radius;
        strike(velocity, new Vec3(velocity.z / r, 0, -velocity.x / r), by);
    }

    protected void touched(Entity by) {
        UUID u = by.getUUID();
        if (!u.equals(lastKicker)) prevKicker = lastKicker;
        lastKicker = u;
        lastKickAt = level().getGameTime();
    }

    protected void struckSound(double power) {
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.WOOL_HIT, SoundSource.NEUTRAL, (float) Math.min(1.0, 0.4 + power), 0.75F);
    }

    /** The sound of it meeting this surface this hard (null for none). */
    @Nullable
    protected SoundEvent bounceSound(BallPhysics.Surface s, double speed) {
        if (speed < 0.12) return null;
        return switch (s) {
            case WOOD -> SoundEvents.WOOD_HIT;
            case STONE, COURT -> SoundEvents.STONE_HIT;
            case METAL -> SoundEvents.CHAIN_HIT;
            case GLASS -> SoundEvents.GLASS_HIT;
            case NET, SOFT -> SoundEvents.WOOL_STEP;
            case SAND -> SoundEvents.SAND_HIT;
            default -> SoundEvents.WOOL_HIT;
        };
    }

    // ------------------------------------------------------------------ a tick

    /** [shot443] How much of the wind this ball feels where it is played (BallWorld). */
    protected double windShare() { return 1.0; }

    @Override
    public void tick() {
        super.tick();
        if (world == null) world = new BallWorld(level(), windShare());
        Entity holder = holder();
        if (holder != null && holder.isAlive()) {
            spinO.set(spin);
            Vec3 at = carried(holder, 0.0F);
            setPos(at.x, at.y - spec().radius, at.z);
            setDeltaMovement(Vec3.ZERO);
            if (level().isClientSide) carriedSpin(holder);
            else {
                st.set(at.x, at.y, at.z).vel(0, 0, 0);
                heldAt = level().getGameTime();
                whileHeld((ServerLevel) level(), holder);
            }
            return;
        }
        if (holder != null && !level().isClientSide) entityData.set(HOLDER, -1);     // the holder gone: dropped
        // The physics: from where it is and how it goes.
        double r = spec().radius;
        Vec3 v = getDeltaMovement();
        if (Math.abs(st.x - getX()) > 1.0E-6 || Math.abs(st.y - (getY() + r)) > 1.0E-6 || Math.abs(st.z - getZ()) > 1.0E-6
            || Math.abs(st.vx - v.x) > 1.0E-6 || Math.abs(st.vy - v.y) > 1.0E-6 || Math.abs(st.vz - v.z) > 1.0E-6) {
            boolean ground = st.ground;
            st.set(getX(), getY() + r, getZ()).vel(v.x, v.y, v.z);
            st.ground = ground;
        }
        if (level().isClientSide) {
            Vector3f w = entityData.get(SPIN);
            if (w.x != sentSpin.x || w.y != sentSpin.y || w.z != sentSpin.z) {
                st.spin(w.x, w.y, w.z);
                sentSpin.set(w);
            }
        }
        BallPhysics.step(st, spec(), world, shapes, ev);
        double nx = st.x, ny = st.y - r, nz = st.z;
        if (level().isClientSide && target) {
            // The server's word: drawn halfway toward it a tick, the guess going on between.
            double ex = tx - nx, ey = ty - ny, ez = tz - nz;
            if (ex * ex + ey * ey + ez * ez > 2.25) {
                nx = tx; ny = ty; nz = tz;
                target = false;
            } else {
                nx += ex * 0.45; ny += ey * 0.45; nz += ez * 0.45;
            }
            st.set(nx, ny + r, nz);
        }
        setPos(nx, ny, nz);
        setDeltaMovement(st.vx, st.vy, st.vz);
        setOnGround(st.ground || st.still);                         // the game's own word for it too
        if (level().isClientSide) {
            turn();
            return;
        }
        ServerLevel server = (ServerLevel) level();
        if (ev.impactOn != null) {
            SoundEvent sound = bounceSound(ev.impactOn, ev.impact);
            if (sound != null) server.playSound(null, ev.ix, ev.iy, ev.iz, sound, SoundSource.NEUTRAL, (float) Math.min(1.0, 0.25 + ev.impact * 1.5),
                0.9F + random.nextFloat() * 0.2F);
        }
        sendSpin(false);
        if (getY() < level().getMinBuildHeight() - 16) {
            discard();
            return;
        }
        afterStep(server);
        if (isRemoved()) return;
        if (tickCount % 100 == 37) goHomeIfLeft();
    }

    /** Server: after each tick's flight (the games' own looks: a goal, the hole, a basket). */
    protected void afterStep(ServerLevel level) {
    }

    /** Server: each tick while held. */
    protected void whileHeld(ServerLevel level, Entity holder) {
    }

    /** Where a held ball is (its centre), from its holder: in front of it, at its hands (each ball its own way). */
    public Vec3 carried(Entity holder, float partial) {
        Vec3 look = Vec3.directionFromRotation(0.0F, holder.getYRot());
        double x = net.minecraft.util.Mth.lerp(partial, holder.xo, holder.getX()), y = net.minecraft.util.Mth.lerp(partial, holder.yo, holder.getY()),
            z = net.minecraft.util.Mth.lerp(partial, holder.zo, holder.getZ());
        return new Vec3(x + look.x * 0.45, y + holder.getBbHeight() * 0.55, z + look.z * 0.45);
    }

    /** Client: the turn of a held ball (none, by default). */
    protected void carriedSpin(Entity holder) {
    }

    /** Server: its spin sent when it changes by more than a little (or now, after a strike). */
    private void sendSpin(boolean now) {
        float wx = (float) st.wx, wy = (float) st.wy, wz = (float) st.wz;
        float dx = wx - sentSpin.x, dy = wy - sentSpin.y, dz = wz - sentSpin.z;
        float mag = Math.max(0.05F, sentSpin.length());
        if (now || dx * dx + dy * dy + dz * dz > mag * mag * 0.04F || (st.still && sentSpin.lengthSquared() > 0)) {
            sentSpin.set(st.still ? 0 : wx, st.still ? 0 : wy, st.still ? 0 : wz);
            entityData.set(SPIN, new Vector3f(sentSpin));
        }
    }

    /** Client: the ball turned by its spin this tick (a quarter turn at most, so a golf ball's backspin does not strobe). */
    private void turn() {
        spinO.set(spin);
        double w = st.spinRate();
        if (w < 1.0E-4) return;
        float angle = (float) Math.min(w, Math.PI / 2);
        new Quaternionf().rotateAxis(angle, (float) (st.wx / w), (float) (st.wy / w), (float) (st.wz / w)).mul(spin, spin);
        spin.normalize();
    }

    // ------------------------------------------------------------------ the wire's client side

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        if (!target && Math.abs(getX() - x) + Math.abs(getY() - y) + Math.abs(getZ() - z) > 3.0) {
            setPos(x, y, z);
            st.set(x, y + spec().radius, z);
            return;
        }
        tx = x;
        ty = y;
        tz = z;
        target = true;
    }

    @Override
    public void lerpMotion(double x, double y, double z) {
        setDeltaMovement(x, y, z);
        st.vel(x, y, z);
    }

    // ------------------------------------------------------------------ home

    /** A town's ball nobody has played with for a minute: back into its stores. */
    private void goHomeIfLeft() {
        if (town == null || held() || !(level() instanceof ServerLevel server)) return;
        long now = server.getGameTime();
        if (now - heldAt < UNUSED || now - lastKickAt < UNUSED) return;
        if (getDeltaMovement().horizontalDistanceSqr() > 1.0E-4) return;
        Pastimes.ballHome(server, this);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public ItemStack getPickResult() {
        return getItem().copy();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("Item")) setItem(ItemStack.parseOptional(registryAccess(), tag.getCompound("Item")));
        town = tag.hasUUID("Town") ? tag.getUUID("Town") : null;
        lastKicker = tag.hasUUID("LastKicker") ? tag.getUUID("LastKicker") : null;
        heldAt = tag.getLong("Held");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        ItemStack s = entityData.get(ITEM);
        if (!s.isEmpty()) tag.put("Item", s.save(registryAccess()));
        if (town != null) tag.putUUID("Town", town);
        if (lastKicker != null) tag.putUUID("LastKicker", lastKicker);
        tag.putLong("Held", heldAt);
    }
}
