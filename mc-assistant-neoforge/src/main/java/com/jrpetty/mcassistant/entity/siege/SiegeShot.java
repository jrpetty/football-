package com.jrpetty.mcassistant.entity.siege;

import com.jrpetty.mcassistant.village.Ballistics;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * [siege] A siege engine's shot in flight: a stone, a bolt, an iron ball or a fire pot. It flies by {@link Ballistics#step}
 * (the very sum the aim screen draws its arc with), on the server and on every client watching alike, so it is smooth from
 * the engine to where it lands; it is tracked a long way out and never culled for being far or high, and leaves a trail
 * (dust, smoke, flame) a player can follow across the sky from the engine, from under it or from the side.
 *
 * <p>It comes down on the first block (or body) in its way between one tick and the next; there SiegeImpact breaks what it
 * breaks. A bolt goes through a body or two first (and stops at a block); everything else stops at the first thing it hits.
 */
public class SiegeShot extends Projectile {

    static final EntityDataAccessor<Integer> AMMO = SynchedEntityData.defineId(SiegeShot.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Float> WIND_X = SynchedEntityData.defineId(SiegeShot.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<Float> WIND_Z = SynchedEntityData.defineId(SiegeShot.class, EntityDataSerializers.FLOAT);
    /** Its velocity as thrown, exactly (the game's own spawn packet clips a fast bolt's to under four blocks a tick). */
    static final EntityDataAccessor<org.joml.Vector3f> V0 = SynchedEntityData.defineId(SiegeShot.class, EntityDataSerializers.VECTOR3);

    /** What it was thrown by (for the strike's weight), the side that threw it, and who aimed it. */
    Engine engine = Engine.TREBUCHET;
    @Nullable UUID town, player, engineId;
    int pierced;
    final Set<Integer> struck = new HashSet<>();
    /** Its flight, a tick at a time, in doubles (the entity's own position is kept in step with it). */
    private final double[] p = new double[3], v = new double[3];
    private boolean started;
    boolean landed;

    public SiegeShot(EntityType<? extends SiegeShot> type, Level level) {
        super(type, level);
        this.noCulling = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(AMMO, 0);
        b.define(WIND_X, 0.0F);
        b.define(WIND_Z, 0.0F);
        b.define(V0, new org.joml.Vector3f());
    }

    public Ammo ammo() {
        return Ammo.of(entityData.get(AMMO));
    }

    void setAmmo(Ammo a) {
        entityData.set(AMMO, a.ordinal());
    }

    /** Thrown: from where it is, at this velocity (blocks a tick). */
    void launch(Vec3 velocity) {
        velocity = new Vec3((float) velocity.x, (float) velocity.y, (float) velocity.z);   // as the clients will have it
        setDeltaMovement(velocity);
        entityData.set(V0, new org.joml.Vector3f((float) velocity.x, (float) velocity.y, (float) velocity.z));
    }

    void setWind(double x, double z) {
        entityData.set(WIND_X, (float) x);
        entityData.set(WIND_Z, (float) z);
    }

    public Ballistics.Air air() {
        return new Ballistics.Air(Ballistics.GRAVITY, ammo().drag, entityData.get(WIND_X), entityData.get(WIND_Z));
    }

    public Engine engine() {
        return engine;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d2) {
        double far = 512.0 * getViewScale();
        return d2 < far * far;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(4.0);
    }

    @Override
    public void tick() {
        if (!started) {
            Vec3 d = getDeltaMovement();
            org.joml.Vector3f v0 = entityData.get(V0);
            if (v0.lengthSquared() > 1e-8) d = new Vec3(v0.x(), v0.y(), v0.z());
            p[0] = getX(); p[1] = getY(); p[2] = getZ();
            v[0] = d.x; v[1] = d.y; v[2] = d.z;
            started = true;
        }
        super.tick();
        if (landed) return;
        Vec3 from = new Vec3(p[0], p[1], p[2]);
        Vec3 to = new Vec3(p[0] + v[0], p[1] + v[1], p[2] + v[2]);
        if (!level().isClientSide) {
            HitResult hit = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this));
            Vec3 end = hit.getType() == HitResult.Type.MISS ? to : hit.getLocation();
            EntityHitResult body = ProjectileUtil.getEntityHitResult(level(), this, from, end,
                getBoundingBox().expandTowards(v[0], v[1], v[2]).inflate(1.0), this::canHitEntity);
            if (body != null && struck.add(body.getEntity().getId())) {
                SiegeImpact.body((ServerLevel) level(), this, body.getEntity(), new Vec3(v[0], v[1], v[2]));
                if (ammo() != Ammo.BOLT || ++pierced >= 3) {
                    land((ServerLevel) level(), body.getLocation(), null);
                    return;
                }
            }
            if (hit.getType() != HitResult.Type.MISS) {
                land((ServerLevel) level(), hit.getLocation(), hit instanceof BlockHitResult b ? b : null);
                return;
            }
            if (p[1] < level().getMinBuildHeight() - 16 || tickCount > Ballistics.MAX_TICKS + 200) {
                discard();
                return;
            }
        } else {
            // On a client: stopped at the wall it strikes (the server's word that it is gone follows a tick behind).
            HitResult hit = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (hit.getType() != HitResult.Type.MISS) {
                landed = true;
                setPos(hit.getLocation());
                setDeltaMovement(Vec3.ZERO);
                return;
            }
        }
        Ballistics.step(p, v, air());
        setPos(p[0], p[1], p[2]);
        setDeltaMovement(v[0], v[1], v[2]);
        hasImpulse = true;
        // Facing the way it goes (a bolt points along its flight).
        double h = Math.sqrt(v[0] * v[0] + v[2] * v[2]);
        setYRot((float) (Mth.atan2(v[0], v[2]) * Mth.RAD_TO_DEG));
        setXRot((float) (Mth.atan2(v[1], h) * Mth.RAD_TO_DEG));
        if (level().isClientSide) trail();
    }

    /** Behind it, seen from far off (always shown, however far): dust off a stone, thick smoke off a ball, flame off a pot. */
    void trail() {
        Level l = level();
        double x = getX(), y = getY(), z = getZ();
        var r = l.random;
        switch (ammo()) {
            case STONE -> {
                l.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x, y, z, 0, 0.01, 0);
                if (tickCount % 2 == 0) l.addAlwaysVisibleParticle(ParticleTypes.POOF, true, x, y, z, r.nextGaussian() * 0.02, 0.02, r.nextGaussian() * 0.02);
                l.addAlwaysVisibleParticle(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.FALLING_DUST,
                    net.minecraft.world.level.block.Blocks.GRAVEL.defaultBlockState()), true, x + r.nextGaussian() * 0.2, y, z + r.nextGaussian() * 0.2, 0, 0, 0);
            }
            case CANNONBALL -> {
                for (int i = 0; i < 2; i++) {
                    double f = i * 0.5;
                    l.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, x - v[0] * f, y - v[1] * f, z - v[2] * f,
                        r.nextGaussian() * 0.01, 0.03, r.nextGaussian() * 0.01);
                }
                l.addAlwaysVisibleParticle(ParticleTypes.LARGE_SMOKE, true, x, y, z, 0, 0, 0);
            }
            case FIRE_POT -> {
                l.addAlwaysVisibleParticle(ParticleTypes.FLAME, true, x + r.nextGaussian() * 0.15, y + 0.2, z + r.nextGaussian() * 0.15, 0, 0.03, 0);
                l.addAlwaysVisibleParticle(ParticleTypes.LAVA, true, x, y, z, 0, 0, 0);
                l.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x, y + 0.3, z, 0, 0.02, 0);
            }
            case BOLT -> {
                if (tickCount % 2 == 0) l.addAlwaysVisibleParticle(ParticleTypes.CRIT, true, x, y, z, 0, 0, 0);
                l.addAlwaysVisibleParticle(ParticleTypes.WHITE_ASH, true, x, y, z, 0, 0, 0);
            }
        }
    }

    /** A client flies it itself from the first word (the same sum, the same numbers): the server's later words on where it
     *  is (a tick behind, as they arrive) would only make it stutter. */
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        if (!started) super.lerpTo(x, y, z, yRot, xRot, steps);
    }

    @Override
    public void lerpMotion(double x, double y, double z) {
        if (!started) super.lerpMotion(x, y, z);
    }

    void land(ServerLevel level, Vec3 at, @Nullable BlockHitResult block) {
        if (landed) return;
        landed = true;
        setPos(at.x, at.y, at.z);
        try {
            SiegeImpact.land(level, this, at, block, new Vec3(v[0], v[1], v[2]));
        } finally {
            discard();
        }
    }

    @Override
    protected boolean canHitEntity(Entity e) {
        if (e instanceof SiegeShot) return false;
        // The debris of earlier shots (falling chunks, rubble on its way down) and dropped things: flown through.
        if (e instanceof net.minecraft.world.entity.item.FallingBlockEntity || e instanceof net.minecraft.world.entity.item.ItemEntity) return false;
        if (engineId != null && e.getUUID().equals(engineId) && tickCount < 10) return false;
        if (e instanceof SiegeEngineEntity) return e.isAlive() && !(engineId != null && e.getUUID().equals(engineId));
        return super.canHitEntity(e) || e instanceof net.minecraft.world.entity.LivingEntity && e.isAlive() && !e.isSpectator();
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        setAmmo(Ammo.of(t.getInt("Ammo")));
        engine = Engine.of(t.getInt("Engine"));
        town = t.hasUUID("Town") ? t.getUUID("Town") : null;
        player = t.hasUUID("Player") ? t.getUUID("Player") : null;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("Ammo", ammo().ordinal());
        t.putInt("Engine", engine.ordinal());
        if (town != null) t.putUUID("Town", town);
        if (player != null) t.putUUID("Player", player);
    }

    /** Its spin, for the renderer (degrees). */
    public float spin(float pt) {
        return (tickCount + pt) * (ammo() == Ammo.BOLT ? 0 : ammo() == Ammo.CANNONBALL ? 25 : 14);
    }
}
