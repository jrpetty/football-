package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

/**
 * [harbour] A ship under way. At her berth or on the slip a ship is her blocks (ShipPlace: you walk her decks and open her
 * chests); when she sails she is taken up into this, which carries her plan (her kind and her colours: the client draws her
 * hull from the same plan, her canvas set and filling, her colours streaming, her wake), her cargo (what was in her hold, kept
 * in the harbour's books: Ships), and everybody aboard, each standing where they stood on her deck. She is set down as blocks
 * again at her next berth. She sails by orders (legs): ahead or astern so far at so much a tick, turn to a heading, wait,
 * set or furl her canvas; the harbour gives them (Voyages) and hears when they are done.
 *
 * <p>Under way her riders walk her decks and go below as they would moored (DeckWalk: each keeps his place in her frame,
 * worked out against her blocks; the server keeps the places and checks them), and the sea is kept out of her hull while
 * anybody is aboard (Bilge). Limits, honestly: her blocks are not solid to anything else while she sails (nothing in the
 * world is pushed by her), her chests and doors are not to be used till she is made fast, and she is never saved with the
 * world: if the ground she is on is let go, she goes on in the books and is set down where she was bound.
 */
public class ShipEntity extends Entity {

    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> COLOUR = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> SAIL = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> HEADING = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> SPEED = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<String> NAME = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<CompoundTag> RIDERS = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Float> SWAY = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<String> HELM = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> VISITOR = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<CompoundTag> FIT = SynchedEntityData.defineId(ShipEntity.class, EntityDataSerializers.COMPOUND_TAG);

    /** One order: go ahead (or astern, negative) so many blocks at so much a tick, turn to a heading (degrees), or wait. */
    public record Leg(String kind, double amount, double speed, float sail, double x, double z) {
        public static Leg ahead(double blocks, double speed, float sail) { return new Leg("ahead", blocks, speed, sail, 0, 0); }
        public static Leg astern(double blocks, double speed) { return new Leg("astern", blocks, speed, 0F, 0, 0); }
        public static Leg turn(double heading, double degreesPerTick, float sail) { return new Leg("turn", heading, degreesPerTick, sail, 0.03, 0); }
        /** Turn where she lies, with no way on her (lining up on a berth's line). */
        public static Leg swing(double heading, double degreesPerTick, float sail) { return new Leg("turn", heading, degreesPerTick, sail, 0, 0); }
        public static Leg hold(int ticks, float sail) { return new Leg("hold", ticks, 0, sail, 0, 0); }
        /** Sail for a point (x, z) at so much a tick, steering for it as she goes (she comes round as fast as {@code degreesPerTick}). */
        public static Leg to(double x, double z, double speed, double degreesPerTick, float sail) { return new Leg("to", degreesPerTick, speed, sail, x, z); }
        /** Up to a point exactly (her berth's line), steering for it and slowing as she comes, her head brought to {@code heading} at the last. */
        public static Leg berth(double x, double z, double heading, double speed, float sail) { return new Leg("berth", heading, speed, sail, x, z); }
    }

    private final Deque<Leg> legs = new ArrayDeque<>();
    private double legDone;
    private float sailTarget;
    /** The record in the harbour's books she belongs to. */
    @Nullable private UUID shipId;
    /** The client's last heading, and the server's speed now. */
    public float headingO;
    /** The height she settles to (her waterline), going down the slip; NaN when she floats where she is. */
    private double floatAt = Double.NaN;
    /** Where she was, and her heading, when the sea was last kept out of her (Bilge). */
    @Nullable Vec3 bilgeAt;
    float bilgeHeading;

    public ShipEntity(EntityType<? extends ShipEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.noCulling = true;
        this.blocksBuilding = false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(KIND, ShipClass.BRIG.ordinal());
        b.define(COLOUR, DyeColor.WHITE.getId());
        b.define(SAIL, 0F);
        b.define(HEADING, 0F);
        b.define(SPEED, 0F);
        b.define(NAME, "");
        b.define(RIDERS, new CompoundTag());
        b.define(SWAY, 0F);
        b.define(HELM, "");
        b.define(VISITOR, false);
        b.define(FIT, new CompoundTag());
    }

    // ------------------------------------------------------------------ what she is

    public ShipClass kind() {
        int k = entityData.get(KIND);
        return k >= 0 && k < ShipClass.values().length ? ShipClass.values()[k] : ShipClass.BRIG;
    }

    public DyeColor colour() {
        return DyeColor.byId(entityData.get(COLOUR));
    }

    private ShipDesign.Plan fittedPlan, fittedBase;
    private int fittedV = -1;

    /** Her plan as fitted out (what her people put aboard her, what they took off). */
    public ShipDesign.Plan plan() {
        ShipDesign.Plan base = isVisitor() ? ShipDesign.visitor(colour()) : ShipDesign.of(kind(), colour());
        CompoundTag f = entityData.get(FIT);
        if (f.isEmpty()) return base;
        int v = f.getInt("v");
        if (fittedPlan == null || fittedV != v || fittedBase != base) {
            java.util.Map<Long, net.minecraft.world.level.block.state.BlockState> set = new java.util.HashMap<>();
            CompoundTag b = f.getCompound("set");
            for (String k : b.getAllKeys()) {
                try {
                    set.put(Long.parseLong(k), net.minecraft.nbt.NbtUtils.readBlockState(level().holderLookup(net.minecraft.core.registries.Registries.BLOCK), b.getCompound(k)));
                } catch (RuntimeException ignored) { }
            }
            java.util.Set<Long> off = new java.util.HashSet<>();
            for (long o : f.getLongArray("off")) off.add(o);
            fittedPlan = ShipDesign.fitted(base, set, off);
            fittedBase = base;
            fittedV = v;
        }
        return fittedPlan;
    }

    /** Her fitting's version (0 as built): the renderer's and the walkers' cache key. */
    public int fittingVersion() {
        CompoundTag f = entityData.get(FIT);
        return f.isEmpty() ? 0 : f.getInt("v") + 1;
    }

    /** Her fitting, from the harbour's books (her record is the truth of it). */
    public void setFitting(CompoundTag t) {
        entityData.set(FIT, t.copy());
    }

    /** A merchant ship from over the sea (ShipCalls): her plan the visitor's, her gangway to the pier. */
    public boolean isVisitor() {
        return entityData.get(VISITOR);
    }

    public void setVisitor(boolean v) {
        entityData.set(VISITOR, v);
    }

    public String shipName() {
        return entityData.get(NAME);
    }

    /** How far her canvas is set (0 furled, 1 full). */
    public float sail() {
        return entityData.get(SAIL);
    }

    /** Her heading, degrees (0 east, 90 south); on a client, as it is eased toward the server's (a boat's lerp). */
    public float heading() {
        return level().isClientSide && shownSet ? shownHeading : entityData.get(HEADING);
    }

    // ------------------------------------------------------------------ the client's lerp, as a boat's

    private int lerpSteps, headingSteps;
    private double lerpX, lerpY, lerpZ;
    private float shownHeading, headingTarget;
    private boolean shownSet;

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        lerpX = x;
        lerpY = y;
        lerpZ = z;
        lerpSteps = 3;
    }

    @Override
    public double lerpTargetX() { return lerpSteps > 0 ? lerpX : getX(); }

    @Override
    public double lerpTargetY() { return lerpSteps > 0 ? lerpY : getY(); }

    @Override
    public double lerpTargetZ() { return lerpSteps > 0 ? lerpZ : getZ(); }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key == HEADING && level().isClientSide) {
            headingTarget = entityData.get(HEADING);
            if (!shownSet) {
                shownHeading = headingTarget;
                headingO = headingTarget;
                shownSet = true;
            }
            headingSteps = 3;
        }
    }

    /** The client's step of the lerp: her place and her heading eased toward the server's over three ticks. */
    private void tickLerp() {
        if (lerpSteps > 0) {
            lerpPositionAndRotationStep(lerpSteps, lerpX, lerpY, lerpZ, getYRot(), getXRot());
            lerpSteps--;
        }
        headingO = shownHeading;
        if (headingSteps > 0) {
            shownHeading = Mth.wrapDegrees(shownHeading + Mth.wrapDegrees(headingTarget - shownHeading) / headingSteps);
            headingSteps--;
        }
    }

    /** Blocks a tick she makes now (the client's wake). */
    public float speedNow() {
        return entityData.get(SPEED);
    }

    @Nullable
    public UUID shipId() {
        return shipId;
    }

    /** Set her up: her record, her kind and colours, her name, her heading. */
    public void setUp(UUID ship, ShipClass kind, DyeColor colour, String name, Direction bow) {
        this.shipId = ship;
        entityData.set(KIND, kind.ordinal());
        entityData.set(COLOUR, colour.getId());
        entityData.set(NAME, name);
        setHeading(degrees(bow));
        headingO = heading();
    }

    public void setHeading(float h) {
        entityData.set(HEADING, Mth.wrapDegrees(h));
    }

    /** Settle (or sink) to this height: her waterline, off the slip. */
    public void floatTo(double y) {
        floatAt = y;
    }

    public void setSail(float s) {
        entityData.set(SAIL, Mth.clamp(s, 0F, 1F));
        sailTarget = Mth.clamp(s, 0F, 1F);
    }

    public static float degrees(Direction bow) {
        return switch (bow) {
            case SOUTH -> 90F;
            case WEST -> 180F;
            case NORTH -> -90F;
            default -> 0F;
        };
    }

    /** The nearest quarter to her heading, as a direction. */
    public Direction bow() {
        float h = Mth.wrapDegrees(heading());
        if (h >= -45 && h < 45) return Direction.EAST;
        if (h >= 45 && h < 135) return Direction.SOUTH;
        if (h >= -135 && h < -45) return Direction.NORTH;
        return Direction.WEST;
    }

    /** Her block origin (a=0, b=0 at the waterline) where she is now, to the nearest block. */
    public BlockPos origin() {
        return BlockPos.containing(getX() - 0.5 + 0.5, getY() + 0.01, getZ() - 0.5 + 0.5);
    }

    // ------------------------------------------------------------------ orders

    public void order(Leg leg) {
        legs.addLast(leg);
    }

    public void clearOrders() {
        legs.clear();
        legDone = 0;
    }

    /** Has she nothing left to do? */
    public boolean idle() {
        return legs.isEmpty();
    }

    public int legsLeft() {
        return legs.size();
    }

    @Nullable
    public Leg leg() {
        return legs.peekFirst();
    }

    // ------------------------------------------------------------------ the tick

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            clientTick();
            return;
        }
        pilot();
        double v = physics();
        if (!Double.isNaN(floatAt) && Math.abs(getY() - floatAt) > 1e-3) {
            double dy = Mth.clamp(floatAt - getY(), -0.06, 0.06);
            setPos(getX(), getY() + dy, getZ());
            if (Math.abs(floatAt - getY()) < 0.07 && dy < 0) {
                level().playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, 2.0F, 0.5F);
                ((net.minecraft.server.level.ServerLevel) level()).sendParticles(ParticleTypes.SPLASH, getX(), getY() + 1, getZ(), 120, 3, 0.5, 3, 0.2);
            }
        }
        float s = sail();
        if (Math.abs(s - sailTarget) > 0.001F) {
            float ns = s + Mth.clamp(sailTarget - s, -0.0125F, 0.0125F);
            entityData.set(SAIL, ns);
            if (s == 0F && ns > 0F) level().playSound(null, getX(), getY() + 8, getZ(), SoundEvents.WOOL_PLACE, SoundSource.NEUTRAL, 1.5F, 0.6F);
        }
        entityData.set(SPEED, (float) Math.abs(v));
        // Her swell and heel eased in as she gets way on, and out as she comes alongside: no jolt when blocks and ship trade places.
        float sw = entityData.get(SWAY), swWant = calm() ? 0F : 1F;
        if (Math.abs(sw - swWant) > 1e-3) entityData.set(SWAY, sw + Mth.clamp(swWant - sw, -0.02F, 0.02F));
        Ships.entityTick(this);
        Bilge.tick(this);
    }

    private void next() {
        stuck = 0;
        legs.pollFirst();
        legDone = 0;
        legStarted = false;
        glide = false;
    }

    // ------------------------------------------------------------------ the helm and the water (as a boat has them)

    /** Her helm and her way: the inputs the physics answers (forward -1..1 astern; rudder -1 port..1 starboard). */
    private double thrust, rudder;
    /** Her pace at full thrust now (blocks a tick): her kind's, or her orders'. */
    private double topSpeed;
    /** Degrees a tick she is turning (her angular momentum). */
    private double rotVel;
    /** Her orders' heading when the leg began, how far she has made good on it, and the last place she was. */
    private float legHeading;
    private boolean legStarted, glide;
    @Nullable private Vec3 lastPos;
    /** The player at her helm (steering with the keys, as a boat's rider does), and his keys. */
    @Nullable private UUID helmsman;
    private float helmForward, helmStrafe;
    /** Her owner has been given the helm once this cruise. */
    public boolean helmOffered;
    /** Grounded: her keel touched the bottom or a pier last tick. */
    private boolean aground;
    /** [harbour] Ticks she has been fetching up on the ground lately (none for two seconds: nought again). */
    private int groundRun, lastAground = -1000;

    /** How long she has been fast on the ground or a bank (a ship that cannot get through: Ships.underWay turns her back). */
    public int groundedFor() {
        return tickCount - lastAground > 40 ? 0 : groundRun;
    }
    private String groundedOn = "";
    private int groundLogged = -1000, stuck;

    /** The most she turns, degrees a tick, at full rudder with good way on her. */
    static double turnRate(ShipClass k) {
        return switch (k) {
            case SMACK, SKIFF -> 2.6;
            case CUTTER -> 2.2;
            case BRIG -> 1.5;
            default -> 1.1;
        };
    }

    /** Is a player at her helm (his keys steer her)? */
    @Nullable
    public UUID helmsman() {
        return helmsman;
    }

    public void setHelmsman(@Nullable UUID who) {
        helmsman = who;
        entityData.set(HELM, who == null ? "" : who.toString());
    }

    /** [ShipNetwork] The helmsman's keys: forward and back for sail and way, left and right for the rudder. */
    public void helmKeys(net.minecraft.server.level.ServerPlayer p, float forward, float strafe) {
        if (helmsman == null || !helmsman.equals(p.getUUID()) || p.getVehicle() != this) return;
        helmForward = Mth.clamp(forward, -1F, 1F);
        helmStrafe = Mth.clamp(strafe, -1F, 1F);
    }

    /** A player takes her helm: her orders given over to him, and he stands at her wheel. */
    public void takeHelm(net.minecraft.server.level.ServerPlayer p) {
        clearOrders();
        setHelmsman(p.getUUID());
        helmForward = 0;
        helmStrafe = 0;
        ShipDesign.Plan pl = plan();
        Vec3 at = new Vec3(pl.wheel[0] - 1, pl.wheel[2], pl.wheel[1]);
        if (DeckWalk.clear(DeckWalk.hull(pl), at)) setSpot(p, at, true);
    }

    /** The helmsman on the client (the keys steer, not walk). */
    public boolean atHelm(Entity e) {
        return e.getUUID().toString().equals(entityData.get(HELM));
    }

    /** Her pilot: the orders (or the helmsman's keys) into thrust, rudder and canvas. Everything she does goes through these. */
    private void pilot() {
        float h = heading();
        Leg leg = legs.peekFirst();
        double top = kind().speed * Wind.factor(level(), h);
        if (leg == null) {
            if (helmsman != null) {
                // At the helm: the keys, as a boat's rider has them; forward sets the canvas, back takes it in and backs her.
                topSpeed = top * (0.3 + 0.7 * sail());                       // her canvas sets her pace
                if (helmForward > 0.1F) sailTarget = 1F;
                else if (helmForward < -0.1F && sail() > 0.05F) sailTarget = 0F;
                thrust = helmForward > 0.1F ? 1.0 : helmForward < -0.1F ? (sail() > 0.05F ? 0 : -0.4) : sail() > 0.5F ? 0.8 : 0;
                rudder = -helmStrafe;
                return;
            }
            topSpeed = Math.max(0.05, top * 0.4);
            speedTo(0);                                                          // no orders: she lies to, her way off
            steer(h, 0, 0.0, turnRate(kind()));
            return;
        }
        sailTarget = leg.sail();
        if (!legStarted) {
            legStarted = true;
            legHeading = h;
            legDone = 0;
            lastPos = position();
        }
        switch (leg.kind()) {
            case "ahead", "astern" -> {
                double sign = leg.kind().equals("astern") ? -1 : 1;
                double left = leg.amount() - legDone;
                topSpeed = Math.max(top * 0.4, leg.speed());
                double want = sign * Math.min(leg.speed(), Math.max(0.02, left * 0.08));
                speedTo(want);
                steer(h, Mth.wrapDegrees(legHeading - h), 0.0, turnRate(kind()));
                if (left <= 0.02 || aground && Math.abs(fwdSpeed()) < 0.01) next();
            }
            case "turn" -> {
                float d = Mth.wrapDegrees((float) leg.amount() - h);
                topSpeed = Math.max(top * 0.4, 0.06);
                speedTo(Math.max(leg.x(), 0.0) * 1.5);
                steer(h, d, 0.0, Math.min(leg.speed(), turnRate(kind())));
                if (Math.abs(d) < 1.0F && Math.abs(rotVel) < 0.25 || aground && ++stuck > 100) next();   // or fast on something: on with the next
            }
            case "to" -> {
                double dx = leg.x() - getX(), dz = leg.z() - getZ(), dist = Math.sqrt(dx * dx + dz * dz);
                float d = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(dz, dx)) - h);
                topSpeed = Math.max(top * 0.4, leg.speed());
                speedTo(leg.speed() * (Math.abs(d) > 60 ? 0.5 : 1.0));
                steer(h, d, 0.0, Math.min(leg.amount(), turnRate(kind())));
                double v = Math.abs(fwdSpeed());
                double turning = v / Math.max(0.01, Math.toRadians(turnRate(kind())));
                if (dist < Math.max(2.0, v * 4) || dist < turning * 1.3 && Math.abs(d) > 100) next();
            }
            case "berth" -> {
                double dx = leg.x() - getX(), dz = leg.z() - getZ(), dist = Math.sqrt(dx * dx + dz * dz);
                float d = Mth.wrapDegrees((dist > 3 ? (float) Math.toDegrees(Math.atan2(dz, dx)) : (float) leg.amount()) - h);
                topSpeed = Math.max(top * 0.4, leg.speed());
                double along = dx * Math.cos(Math.toRadians(h)) + dz * Math.sin(Math.toRadians(h));
                if (glide || dist < 1.2 && Math.abs(fwdSpeed()) < 0.07) {
                    glide = true;                                                // the last of it under the warps: exactly alongside
                    thrust = 0;
                    rudder = 0;
                    if (dist < 0.01 && Math.abs(Mth.wrapDegrees((float) leg.amount() - h)) < 0.05F) next();
                    return;
                }
                speedTo(Math.abs(d) > 60 && dist > 3 ? 0.04 : Math.min(leg.speed(), Math.max(0.02, dist * 0.06)) * (along < 0 && dist < 3 ? -1 : 1));
                steer(h, d, 0.0, Math.min(1.5, turnRate(kind())));
            }
            case "hold" -> {
                topSpeed = Math.max(top * 0.4, 0.05);
                speedTo(0);
                steer(h, 0, 0.0, turnRate(kind()));
                legDone++;
                if (legDone >= leg.amount()) next();
            }
            default -> next();
        }
    }

    /** Her way through the water ahead (negative astern), blocks a tick. */
    private double fwdSpeed() {
        double r = Math.toRadians(heading());
        return getDeltaMovement().x * Math.cos(r) + getDeltaMovement().z * Math.sin(r);
    }

    /** The thrust that brings her to this way (steady, and the difference made up). */
    private void speedTo(double want) {
        double top = Math.max(0.02, topSpeed);
        thrust = Mth.clamp((want + (want - fwdSpeed()) * 6.0) / top, -1.0, 1.0);
    }

    /** The rudder that turns her toward {@code d} degrees off her head, at most {@code rate} degrees a tick. */
    private void steer(float h, float d, double unused, double rate) {
        double maxTurn = turnRate(kind()) * grip();
        double want = Mth.clamp(d * 0.08, -Math.min(rate, maxTurn), Math.min(rate, maxTurn));
        rudder = Mth.clamp(want / Math.max(0.05, maxTurn) + (want - rotVel) * 3.0, -1.0, 1.0);
    }

    /** How well her rudder bites: little with no way on her, full with good way. */
    private double grip() {
        return Mth.clamp(0.3 + Math.abs(fwdSpeed()) / Math.max(0.05, kind().speed) * 0.7, 0.3, 1.0);
    }

    /**
     * Her way for a tick, as a boat's: the water's friction on her (0.9) and her keel's on her drift, her rudder's turn with
     * its momentum, her thrust along her heading (her canvas and the wind, or her boats warping her), her keel kept off the
     * bottom and the piers, and other ships bumped off. Returns her way ahead.
     */
    private double physics() {
        float h = heading();
        Vec3 here = position();
        if (glide) {
            // Alongside under the warps: eased the last inch to her exact place and heading, never jumped.
            Leg leg = legs.peekFirst();
            if (leg != null) {
                double dx = leg.x() - getX(), dz = leg.z() - getZ();
                double f = 0.12, mx = Mth.clamp(dx * f, -0.05, 0.05), mz = Mth.clamp(dz * f, -0.05, 0.05);
                setPos(getX() + mx, getY(), getZ() + mz);
                float dh = Mth.wrapDegrees((float) leg.amount() - h);
                setHeading(h + Mth.clamp(dh * 0.12F, -0.6F, 0.6F));
                setDeltaMovement(mx, 0, mz);
                rotVel = 0;
            }
            return Math.sqrt(getDeltaMovement().horizontalDistanceSqr());
        }
        double hr = Math.toRadians(h), fx = Math.cos(hr), fz = Math.sin(hr);
        Vec3 vel = getDeltaMovement();
        double fwd = vel.x * fx + vel.z * fz, lat = -vel.x * fz + vel.z * fx;
        fwd *= 0.9;                                                              // the water's friction, as on a boat
        lat *= 0.55;                                                             // her keel's grip on her drift
        rotVel *= 0.9;
        double maxTurn = turnRate(kind());
        rotVel += rudder * maxTurn * grip() / 9.0;
        float nh = Mth.wrapDegrees((float) (h + rotVel));
        setHeading(nh);
        double nr = Math.toRadians(nh), nx = Math.cos(nr), nz = Math.sin(nr);
        // Momentum carried round into her new heading: what was ahead is partly drift now.
        double vx = fx * fwd - fz * lat, vz = fz * fwd + fx * lat;
        fwd = vx * nx + vz * nz;
        lat = -vx * nz + vz * nx;
        double top = Math.max(0.02, topSpeed);
        fwd += thrust * top / 9.0;                                               // her thrust: full thrust holds her at her top pace
        vx = nx * fwd - nz * lat;
        vz = nz * fwd + nx * lat;
        // Other ships bumped off.
        for (ShipEntity o : level().getEntitiesOfClass(ShipEntity.class, getBoundingBox().inflate(40), x -> x != this)) {
            double rr = (plan().length() + o.plan().length()) * 0.3, dx = getX() - o.getX(), dz = getZ() - o.getZ(), d2 = dx * dx + dz * dz;
            if (d2 < rr * rr && d2 > 1e-4) {
                double d = Math.sqrt(d2);
                vx += dx / d * 0.02;
                vz += dz / d * 0.02;
            }
        }
        Vec3 next = here.add(vx, 0, vz);
        aground = (vx * vx + vz * vz > 1.0E-6 || Math.abs(rotVel) > 0.01) && grounds(next, nh, here, h);
        if (aground) {
            if (tickCount - lastAground > 40) groundRun = 0;
            groundRun++;
            lastAground = tickCount;
        }
        if (aground && tickCount - groundLogged > 100) {
            groundLogged = tickCount;
            Leg lg = legs.peekFirst();
            com.mojang.logging.LogUtils.getLogger().info("[MCA-HARBOUR] ship {} touched ground: {}; leg {}, way {}", getId(), groundedOn, lg == null ? "none" : lg.kind(), String.format(java.util.Locale.ROOT, "%.3f", fwd));
        }
        if (aground) {
            // Her keel on the bottom or her side on a pier: she stops there and comes off it a little.
            vx *= -0.2;
            vz *= -0.2;
            rotVel *= 0.3;
            setHeading(h);
            next = here.add(vx, 0, vz);
            if (grounds(next, h, here, h)) next = here;
        }
        setDeltaMovement(vx, 0, vz);
        setPos(next.x, getY(), next.z);
        if (lastPos != null) {
            double r = Math.toRadians(legHeading);
            legDone += Math.abs((getX() - lastPos.x) * Math.cos(r) + (getZ() - lastPos.z) * Math.sin(r));
        }
        lastPos = position();
        return fwd;
    }

    /** Her hull's sides and bottom: the cells of hers next to the water or the outside (where she would touch ground). */
    private static final java.util.Map<ShipDesign.Plan, List<ShipDesign.Cell>> SKIN = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private List<ShipDesign.Cell> skin() {
        ShipDesign.Plan key = plan();
        return SKIN.computeIfAbsent(key, k -> {
            ShipDesign.Plan p = plan();
            java.util.Map<Long, ShipDesign.Cell> m = p.byKey();
            List<ShipDesign.Cell> out = new java.util.ArrayList<>();
            for (ShipDesign.Cell c : p.cells) {
                // At her waterline only, as a boat's hull: the shore, a pier, a wall or another hull stops her; the sea floor
                // under her keel does not (she floats in any water a boat would).
                if (c.role() == ShipDesign.Role.AIR || c.y() > 1 || c.y() < -1) continue;
                boolean edge = false;
                for (int[] d : new int[][]{ { 1, 0, 0 }, { -1, 0, 0 }, { 0, 1, 0 }, { 0, -1, 0 }, { 0, 0, -1 } }) {
                    if (!m.containsKey(ShipDesign.pack(c.a() + d[0], c.b() + d[1], c.y() + d[2]))) edge = true;
                }
                if (edge) out.add(c);
            }
            return out;
        });
    }

    /** Would her hull at this place and heading touch ground (a block that stops a boat) that it does not touch where she is? */
    private boolean grounds(Vec3 at, float heading, Vec3 was, float wasHeading) {
        int oy = Mth.floor(getY() + 0.01);
        for (ShipDesign.Cell c : skin()) {
            // Sounded a little inside her skin, so a pier she lies against is not a grounding (only one she would run into).
            Vec3 l = new Vec3(c.a(), c.y() + 0.75, c.b() == 0 ? 0 : c.b() - Math.signum(c.b()) * 0.4);
            Vec3 w = DeckWalk.toWorld(at.x, oy, at.z, heading, l);
            BlockPos p = BlockPos.containing(w);
            if (!Arrived.at(level(), p)) continue;
            net.minecraft.world.level.block.state.BlockState st = level().getBlockState(p);
            if (st.isAir() || !st.getFluidState().isEmpty() && st.getCollisionShape(level(), p).isEmpty() || !st.blocksMotion()) continue;
            if (BlockPos.containing(DeckWalk.toWorld(was.x, oy, was.z, wasHeading, l)).equals(p)) continue;   // touching it already (her berth)
            groundedOn = st.getBlock().getName().getString() + " at " + p.toShortString() + " (her " + c.a() + "," + c.b() + "," + c.y() + ")";
            return true;
        }
        return false;
    }

    /** Should her swell and heel be eased out (coming alongside, alongside, just taken up off her berth)? */
    private boolean calm() {
        if (tickCount < 10) return true;
        Leg leg = legs.peekFirst();
        if (leg == null) return helmsman == null && Math.abs(fwdSpeed()) < 0.01 && sail() < 0.05F && tickCount < 200;
        if (glide) return true;
        if (leg.kind().equals("berth")) {
            double dx = leg.x() - getX(), dz = leg.z() - getZ();
            return dx * dx + dz * dz < 36;
        }
        return false;
    }

    /** How much of her swell and heel shows (0 alongside .. 1 at sea), to the renderer and her riders. */
    public float swayAmount() {
        return entityData.get(SWAY);
    }

    private void clientTick() {
        tickLerp();
        if (WALKER != null) WALKER.tick(this);
        float h = heading();
        float v = speedNow();
        if (v < 0.02F) return;
        ShipDesign.Plan p = plan();
        double r = Math.toRadians(h);
        double cos = Math.cos(r), sin = Math.sin(r);
        double bowA = p.maxA - 0.5, sternA = p.minA + 0.5;
        int n = Math.min(6, 1 + (int) (v * 20));
        for (int i = 0; i < n; i++) {
            // The bow wave either side of her stem, and the wake boiling out under her stern.
            double side = (random.nextBoolean() ? 1 : -1) * (p.half + 0.3 + random.nextDouble() * 0.8);
            double a = p.maxA - p.kind.length * 0.25 + random.nextDouble() * 3;
            double x = getX() + cos * (a - 0.5) - sin * side, z = getZ() + sin * (a - 0.5) + cos * side;
            level().addParticle(ParticleTypes.SPLASH, x, getY() + 0.95, z, cos * v * 0.5 - sin * side * 0.02, 0.05, sin * v * 0.5 + cos * side * 0.02);
            double sx = getX() + cos * (sternA - 1.5) + (random.nextDouble() - 0.5) * p.half,
                sz = getZ() + sin * (sternA - 1.5) + (random.nextDouble() - 0.5) * p.half;
            level().addParticle(random.nextInt(3) == 0 ? ParticleTypes.CLOUD : ParticleTypes.BUBBLE_POP, sx, getY() + 0.92, sz, -cos * 0.02, 0.005, -sin * 0.02);
            if (random.nextInt(4) == 0) level().addParticle(ParticleTypes.FALLING_WATER, x, getY() + 1.4, z, 0, 0, 0);
        }
        if (random.nextInt(400) == 0 && com.jrpetty.mcassistant.item.HarbourItems.gull() != null) {
            level().addParticle(com.jrpetty.mcassistant.item.HarbourItems.gull(), getX() + random.nextGaussian() * 6, getY() + 14 + random.nextInt(8),
                getZ() + random.nextGaussian() * 6, cos * v, 0, sin * v);
        }
        if (random.nextInt(120) == 0) {
            level().playLocalSound(getX(), getY() + 1, getZ(), SoundEvents.BOAT_PADDLE_WATER, SoundSource.NEUTRAL, 0.8F, 0.6F, false);
        }
    }

    // ------------------------------------------------------------------ riders

    /** Where in her frame (relative to her origin block's middle, at her waterline) this rider stands. */
    @Nullable
    public Vec3 riderSpot(Entity rider) {
        CompoundTag t = entityData.get(RIDERS);
        String k = rider.getUUID().toString();
        if (!t.contains(k)) return null;
        ListTag l = t.getList(k, 5);
        return new Vec3(l.getFloat(0), l.getFloat(1), l.getFloat(2));
    }

    /** Take this one aboard where it stands now. */
    public boolean board(Entity rider) {
        double h = Math.toRadians(heading());
        double dx = rider.getX() - getX(), dz = rider.getZ() - getZ();
        // The world's (dx, dz) turned back into her frame.
        double u = dx * Math.cos(h) + dz * Math.sin(h), w = -dx * Math.sin(h) + dz * Math.cos(h);
        CompoundTag t = entityData.get(RIDERS).copy();
        ListTag l = new ListTag();
        l.add(net.minecraft.nbt.FloatTag.valueOf((float) u));
        l.add(net.minecraft.nbt.FloatTag.valueOf((float) (rider.getY() - getY())));
        l.add(net.minecraft.nbt.FloatTag.valueOf((float) w));
        l.add(net.minecraft.nbt.FloatTag.valueOf(0F));
        t.put(rider.getUUID().toString(), l);
        entityData.set(RIDERS, t);
        return rider.startRiding(this, true);
    }

    /** A rider's place as the server keeps it, and how many times it has put him back (u, v, w, put back), or null. */
    @Nullable
    public float[] spotTag(UUID rider) {
        CompoundTag t = entityData.get(RIDERS);
        String k = rider.toString();
        if (!t.contains(k)) return null;
        ListTag l = t.getList(k, 5);
        return new float[]{ l.getFloat(0), l.getFloat(1), l.getFloat(2), l.size() > 3 ? l.getFloat(3) : 0F };
    }

    /** Keep a rider's place (her frame); {@code back}: he was put back here (his client is told to take it). */
    void setSpot(Entity rider, Vec3 p, boolean back) {
        float[] was = spotTag(rider.getUUID());
        CompoundTag t = entityData.get(RIDERS).copy();
        ListTag l = new ListTag();
        l.add(net.minecraft.nbt.FloatTag.valueOf((float) p.x));
        l.add(net.minecraft.nbt.FloatTag.valueOf((float) p.y));
        l.add(net.minecraft.nbt.FloatTag.valueOf((float) p.z));
        l.add(net.minecraft.nbt.FloatTag.valueOf((was == null ? 0F : was[3]) + (back ? 1F : 0F)));
        t.put(rider.getUUID().toString(), l);
        entityData.set(RIDERS, t);
    }

    /** [ShipNetwork] A rider's client says where he has walked to on her: kept if it is a place he could be, else he is put back. */
    public void walked(net.minecraft.server.level.ServerPlayer p, Vec3 to) {
        if (p.getVehicle() != this) return;
        float[] was = spotTag(p.getUUID());
        if (was == null) return;
        Vec3 from = new Vec3(was[0], was[1], was[2]);
        DeckWalk.Hull h = DeckWalk.hull(plan());
        boolean ok = Double.isFinite(to.x) && Double.isFinite(to.y) && Double.isFinite(to.z) && to.distanceToSqr(from) < 2.5 * 2.5 && DeckWalk.clear(h, to);
        if (ok) {
            if (to.distanceToSqr(from) > 1.0E-6) setSpot(p, to, false);
            return;
        }
        Vec3 back = DeckWalk.clear(h, from) ? from : h.deck();
        setSpot(p, back, true);
    }

    /** Where a rider stands in the world (on the server: her place, not swayed). */
    public Vec3 riderWorld(Entity rider) {
        Vec3 spot = riderSpot(rider);
        if (spot == null) return new Vec3(getX(), getY() + plan().mainDeck + 1, getZ());
        return DeckWalk.toWorld(getX(), getY(), getZ(), heading(), spot);
    }

    /** The client's side of walking her decks (set by the client: DeckWalkClient). */
    public interface Walker {
        /** Before her riders are placed this tick: the local player's step on her. */
        void tick(ShipEntity ship);

        /** The local player's own place on her (his client's), or null for anybody else. */
        @Nullable
        Vec3 spot(ShipEntity ship, Entity rider);
    }

    @Nullable
    public static Walker WALKER;

    /** What each rider is shown at on this client (moved toward the server's place a little each tick). */
    private final java.util.Map<UUID, Vec3> shown = new java.util.HashMap<>();

    /** How far her canvas is filling (the renderer's heel), 0..1. */
    public float fill() {
        return Mth.clamp(sail() * (0.45F + 0.55F * Math.min(1F, speedNow() / (float) kind().speed)), 0F, 1F);
    }

    /** A place of her frame moved as the swell and her heel move her (as the renderer draws her). */
    public static Vec3 sway(float time, float fill, float amount, Vec3 p) {
        float roll = (Mth.sin(time * 0.045F) * 0.9F + fill * 3.2F) * Mth.DEG_TO_RAD * amount;
        float pitch = Mth.sin(time * 0.031F + 1.3F) * 0.55F * Mth.DEG_TO_RAD * amount;
        double y0 = p.y + Mth.sin(time * 0.06F) * 0.04F * amount;
        double x1 = p.x * Math.cos(pitch) - y0 * Math.sin(pitch), y1 = p.x * Math.sin(pitch) + y0 * Math.cos(pitch);
        double y2 = y1 * Math.cos(roll) - p.z * Math.sin(roll), z2 = y1 * Math.sin(roll) + p.z * Math.cos(roll);
        return new Vec3(x1, y2, z2);
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return getPassengers().size() < 40;
    }

    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    @Override
    protected void positionRider(Entity rider, Entity.MoveFunction move) {
        Vec3 spot = riderSpot(rider);
        if (level().isClientSide) {
            Vec3 mine = WALKER == null ? null : WALKER.spot(this, rider);
            if (mine != null) {
                spot = mine;
            } else if (spot != null) {
                // Somebody else: moved toward the server's place a little each tick, his legs going as he walks.
                Vec3 was = shown.get(rider.getUUID());
                Vec3 now = was == null || was.distanceToSqr(spot) > 9 ? spot : was.lerp(spot, 0.5);
                shown.put(rider.getUUID(), now);
                if (was != null && rider instanceof LivingEntity le) {
                    le.walkAnimation.update((float) Math.min(1.0, Math.sqrt(was.distanceToSqr(now)) * 4.0), 0.4F);
                }
                spot = now;
            }
            if (spot != null) spot = sway(tickCount, fill(), swayAmount(), spot);
        }
        if (spot == null) {
            // Aboard with no place kept for him (never so, but if it were): her main deck's standing place, not her stern's planks.
            spot = DeckWalk.hull(plan()).deck();
            if (!level().isClientSide) setSpot(rider, spot, true);
        }
        Vec3 w = DeckWalk.toWorld(getX(), getY(), getZ(), heading(), spot);
        move.accept(rider, w.x, w.y, w.z);
    }

    @Override
    public void onPassengerTurned(Entity rider) {
        // Free to look about.
    }

    @Override
    protected void removePassenger(Entity rider) {
        super.removePassenger(rider);
        shown.remove(rider.getUUID());
        if (!level().isClientSide) {
            CompoundTag t = entityData.get(RIDERS).copy();
            t.remove(rider.getUUID().toString());
            entityData.set(RIDERS, t);
        }
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity rider) {
        return rider.position();
    }

    // ------------------------------------------------------------------ the rest

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide) Bilge.floodBack(this);
        super.remove(reason);
    }

    @Override
    public boolean isPickable() {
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
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 512 * 512;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(40, 30, 40);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("ship")) shipId = tag.getUUID("ship");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (shipId != null) tag.putUUID("ship", shipId);
    }

    /** Tests: is this player aboard her? */
    public boolean aboard(Player p) {
        return p.getVehicle() == this;
    }
}
