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
    private double speedNow;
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
    }

    // ------------------------------------------------------------------ what she is

    public ShipClass kind() {
        int k = entityData.get(KIND);
        return k >= 0 && k < ShipClass.values().length ? ShipClass.values()[k] : ShipClass.BRIG;
    }

    public DyeColor colour() {
        return DyeColor.byId(entityData.get(COLOUR));
    }

    public ShipDesign.Plan plan() {
        return ShipDesign.of(kind(), colour());
    }

    public String shipName() {
        return entityData.get(NAME);
    }

    /** How far her canvas is set (0 furled, 1 full). */
    public float sail() {
        return entityData.get(SAIL);
    }

    /** Her heading, degrees (0 east, 90 south). */
    public float heading() {
        return entityData.get(HEADING);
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
        float h = heading();
        Leg leg = legs.peekFirst();
        double v = 0;
        if (leg != null) {
            sailTarget = leg.sail();
            switch (leg.kind()) {
                case "ahead", "astern" -> {
                    double sign = leg.kind().equals("astern") ? -1 : 1;
                    double left = leg.amount() - legDone;
                    // Way on and off gently: a ship does not start or stop in a block.
                    double want = Math.min(leg.speed(), Math.max(0.02, left * 0.08));
                    speedNow += Mth.clamp(want - speedNow, -0.006, 0.004);
                    double step = Math.min(left, Math.max(0.005, speedNow));
                    double r = Math.toRadians(h);
                    setPos(getX() + Math.cos(r) * step * sign, getY(), getZ() + Math.sin(r) * step * sign);
                    legDone += step;
                    v = step * sign;
                    if (legDone >= leg.amount() - 1e-4) next();
                }
                case "turn" -> {
                    float d = Mth.wrapDegrees((float) leg.amount() - h);
                    float rate = (float) leg.speed();
                    float t = Math.abs(d) <= rate ? d : Math.signum(d) * rate;
                    setHeading(h + t);
                    // Way enough on her to answer the helm: a little ahead as she comes round.
                    double r = Math.toRadians(h);
                    double fwd = leg.x();
                    speedNow = Math.min(speedNow, Math.max(fwd, 0.0));
                    setPos(getX() + Math.cos(r) * fwd, getY(), getZ() + Math.sin(r) * fwd);
                    v = fwd;
                    if (Math.abs(d) <= rate) next();
                }
                case "to" -> {
                    // Steering for the point as she goes: her helm over as far as it needs, her way kept on.
                    double dx = leg.x() - getX(), dz = leg.z() - getZ(), dist = Math.sqrt(dx * dx + dz * dz);
                    float want = (float) Math.toDegrees(Math.atan2(dz, dx));
                    float d = Mth.wrapDegrees(want - h);
                    float rate = (float) leg.amount();
                    setHeading(h + Mth.clamp(d, -rate, rate));
                    double target = leg.speed() * (Math.abs(d) > 60 ? 0.6 : 1.0);
                    speedNow += Mth.clamp(target - speedNow, -0.006, 0.006);
                    double r = Math.toRadians(heading());
                    double step = Math.max(0.02, speedNow);
                    setPos(getX() + Math.cos(r) * step, getY(), getZ() + Math.sin(r) * step);
                    v = step;
                    double turning = step / Math.max(0.01, Math.toRadians(rate));
                    if (dist < Math.max(1.5, step * 2) || dist < turning * 1.2 && Math.abs(d) > 100) next();
                }
                case "berth" -> {
                    double dx = leg.x() - getX(), dz = leg.z() - getZ(), dist = Math.sqrt(dx * dx + dz * dz);
                    float want = dist > 3 ? (float) Math.toDegrees(Math.atan2(dz, dx)) : (float) leg.amount();
                    float d = Mth.wrapDegrees(want - h);
                    setHeading(h + Mth.clamp(d, -1.5F, 1.5F));
                    // Slowing as she comes; with the point astern of her, round under little way till it bears ahead.
                    double target = Math.abs(d) > 60 && dist > 3 ? 0.05 : Math.min(leg.speed(), Math.max(0.02, dist * 0.06));
                    speedNow += Mth.clamp(target - speedNow, -0.006, 0.004);
                    double r = Math.toRadians(heading());
                    double along = dx * Math.cos(r) + dz * Math.sin(r);
                    double step = Math.max(0.005, speedNow);
                    if (dist < 3) step = Math.min(step, Math.max(0.0, along));
                    setPos(getX() + Math.cos(r) * step, getY(), getZ() + Math.sin(r) * step);
                    v = step;
                    if (dist < 0.12 || dist < 1.5 && along <= 0.01) next();
                }
                case "hold" -> {
                    legDone++;
                    speedNow *= 0.9;
                    if (legDone >= leg.amount()) next();
                }
                default -> next();
            }
        } else {
            speedNow *= 0.9;
        }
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
        Ships.entityTick(this);
        Bilge.tick(this);
    }

    private void next() {
        legs.pollFirst();
        legDone = 0;
    }

    private void clientTick() {
        if (WALKER != null) WALKER.tick(this);
        float h = heading();
        headingO = h;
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
        DeckWalk.Hull h = DeckWalk.hull(kind());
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
    public static Vec3 sway(float time, float fill, Vec3 p) {
        float roll = (Mth.sin(time * 0.045F) * 0.9F + fill * 3.2F) * Mth.DEG_TO_RAD;
        float pitch = Mth.sin(time * 0.031F + 1.3F) * 0.55F * Mth.DEG_TO_RAD;
        double y0 = p.y + Mth.sin(time * 0.06F) * 0.04F;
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
            if (spot != null) spot = sway(tickCount, fill(), spot);
        }
        if (spot == null) {
            // Aboard with no place kept for him (never so, but if it were): her main deck's standing place, not her stern's planks.
            spot = DeckWalk.hull(kind()).deck();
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
