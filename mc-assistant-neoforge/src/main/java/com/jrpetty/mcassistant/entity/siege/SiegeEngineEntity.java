package com.jrpetty.mcassistant.entity.siege;

import com.jrpetty.mcassistant.village.SiegeSpec;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [siege] A siege engine standing in the world: a trebuchet, a mangonel, a ballista, a cannon or a battering ram (its kind,
 * {@link Engine}). One entity, drawn whole by its renderer (client/SiegeEngineRenderer) out of the game's own wood, iron,
 * rope and stone, and animated off a few numbers the server keeps in step: how far it is wound, what is loaded, when it was
 * last let go, how far it is aimed round.
 *
 * <h2>Its round</h2>
 * Put up (assembled on the spot by its crew: the frame rises over a few seconds), it is <b>wound</b> (the trebuchet's arm
 * winched down and its counterweight up, the mangonel's torsion turned, the ballista's string drawn back a click at a time,
 * the cannon sponged, charged and rammed): the more hands at it, and the better they know their work, the quicker
 * (Ballistics.reload). It is <b>loaded</b> with a shot out of its own pile (what its crew carried up from the stores, or a
 * player put in), <b>aimed</b> (its two controls and its bearing: it turns as its crew heave it round) and <b>let go</b>: the
 * arm whips over, the string snaps, the fuse burns down. A shot can be ordered from the aim screen by a player, or by its
 * commander through SiegeApi; folk crews at will fire as soon as it is wound and loaded on a target.
 *
 * <h2>Hurt</h2>
 * It has a frame's worth of hit points ({@link Engine#health}): arrows, blows, fire and shot wear it down, fire most of all,
 * and at nothing it falls apart in a shower of planks. A ram's crew under its hide roof is covered. Its box is its frame's
 * (turned with it), so whatever is struck at it strikes it: an axe bites as into any timber, a sword less, a fist hardly;
 * once well alight it burns till it is doused. Each blow is shown its striker on the hotbar ("Trebuchet 152/200"). Its own
 * crew turn on whoever strikes it; an enemy's soldiers who come up to it hack at it, its archers shoot at it.
 *
 * <h2>Moved</h2>
 * A lead ties it to whoever hauls it (SiegeTow): a man on foot drags it slowly, a horse two or three times as fast, a
 * trebuchet wants two. It rolls behind on its wheels or skids, over a step but not a wall, never through water deeper than
 * its wheels; past ten blocks the rope parts. Hitched it can't shoot; set down, its crew set it up again first.
 */
public class SiegeEngineEntity extends Entity implements net.minecraft.world.entity.Leashable {

    /** Where it is in its round. */
    public enum State { BUILDING, IDLE, WINDING, READY, FIRING, BROKEN, PACKING }

    /** What its crew does on its own: hold till told, fire at will on its target, or stand down. */
    public enum Order { HOLD, AT_WILL, CEASE }

    static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Float> WIND = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<Integer> LOADED = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Float> CTRL_A = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<Float> CTRL_B = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<Float> AIM_YAW = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<Integer> FIRED_AT = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Float> HEALTH = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<Float> BUILD = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<Integer> PILE = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Integer> HANDS = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Integer> BLOW_AT = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Integer> RECOIL_AT = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.INT);
    /** [loading] The step of its drill it is at (SiegeLoading.Step, -1 none), how far through it, and a cannon's carriage run back. */
    static final EntityDataAccessor<Integer> STEP = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Float> STEP_PROG = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<Float> BACK = SynchedEntityData.defineId(SiegeEngineEntity.class, EntityDataSerializers.FLOAT);

    /** Ticks from the word to fire till the shot leaves it, by kind: the arm's swing, the string, the fuse. */
    public static int releaseDelay(Engine k) {
        return switch (k) {
            case TREBUCHET -> 15;
            case MANGONEL -> 4;
            case BALLISTA -> 2;
            case CANNON -> 34;
            case RAM -> 0;
        };
    }

    /** Ticks its firing takes to play out (the arm settling, the smoke clearing) before the crew may wind again. */
    public static int settleTicks(Engine k) {
        return switch (k) {
            case TREBUCHET -> 55;
            case MANGONEL -> 18;
            case BALLISTA -> 14;
            case CANNON -> 90;
            case RAM -> 20;
        };
    }

    /** A ram's blow every so many ticks with this many hands (a full crew of four, forty; fewer, slower). */
    public static int blowEvery(int hands) {
        return (int) Math.round(40 * Math.max(1.0, Engine.RAM.crew / (double) Math.max(1, hands)));
    }

    /** [ram] A blow every so many ticks, a heave's draw back longer. */
    public static int ramEvery(int hands, boolean heave) {
        int every = blowEvery(hands);
        return heave ? every * 3 / 2 : every;
    }

    /** The most shot its pile holds, and powder. */
    public static final int PILE_MOST = 24, POWDER_MOST = 32;

    // ---- the server's own

    @Nullable UUID town, player;
    /** The battle it was brought to (war-battle's key, as it named it), or null. */
    @Nullable String battle;
    /** [siege408] Left behind on the field, its side gone: whoever's it is now packs it up and takes it in (SiegeTrain). */
    boolean stray;
    /** Its pile of shot by kind, and the powder (a cannon's). */
    final int[] pile = new int[Ammo.values().length];
    int powder;
    /** Its folk crew (SiegeCrews walks them to their posts) and the players working it: when each last lent a hand. */
    final List<UUID> crew = new ArrayList<>();
    final Map<UUID, Long> players = new LinkedHashMap<>();
    /** Each crew member's shots fired at it (its skill grows with them). */
    final Map<UUID, Integer> drill = new LinkedHashMap<>();
    Order order = Order.HOLD;
    /** Firing at will for one shot only (SiegeApi.fire before it was ready): back to holding once it is away. */
    boolean oneShot;
    /** What it is to hit: a spot, or a body (followed). */
    @Nullable Vec3 target;
    @Nullable UUID targetEntity;
    /** The ammo next to load. */
    Ammo next;
    /** The shot to come out of a firing under way, and the gate a ram is set on. */
    @Nullable Ammo firing;
    @Nullable net.minecraft.core.BlockPos gate;
    boolean gateDown;
    /** Shots it has thrown, blows it has struck; the last thing that happened and why (the aim screen's status line). */
    int shots, blows;
    String status = "";
    /** The players to send this shot's camera to (as they asked: "watch the shot"). */
    final List<UUID> watchers = new ArrayList<>();
    /** Operator staging (SiegeStage): stand-in hands at it till this game time, for filming. */
    int stagedHands;
    long stagedUntil;
    /** Tests: no spread at all (the ballistics checked to the block). */
    boolean steadyForTests;
    /** [loading] The next step got ready beforehand by spare hands; what this step used is taken; the charge in; the shot going in. */
    float pre;
    boolean took;
    int charged;
    @Nullable Ammo loadingShot;
    /** [loading] A player doing the step by hand (and which step), and the players holding right-click on a winch: when last. */
    @Nullable UUID handWorker;
    @Nullable SiegeLoading.Step handStep;
    final Map<UUID, Long> cranks = new LinkedHashMap<>();
    /** [ram] The next blow a heave (a timed swing by all of them together: a great blow). */
    boolean heave;
    /** [tow] Who hauls it (its lead's other end: a player, a horse, a fence post), as the game keeps a lead. */
    @Nullable private net.minecraft.world.entity.Leashable.LeashData leash;
    /** [tow] Set down from a haul: its crew set it up again till this game time (no winding, no shooting). Hauled last tick? */
    long setUntil;
    boolean hauled;
    /** [tow] Its town's crew haul it here (SiegeApi.haul), or null; since when, and the nearest it has come (stuck, they give up). */
    @Nullable Vec3 haulTo;
    long haulSince;
    double haulBest;
    /** [tow] Its lead came off a player's hand onto a ridden horse (given back when it is unhitched). */
    boolean hitchLead;
    /** [tow] The horses in its traces (looked over every half second; -1: look now), and a town's horse on its way to be hitched. */
    int towHorses = -1;
    @Nullable UUID fetching;
    /** [tow] Whoever is slowed by its weight now (the man on the lead, a ridden horse), to be let go when it is unhitched. */
    final java.util.Set<UUID> slowed = new java.util.HashSet<>();
    /** [hurt] Who last struck it and when: its crew turn on them. */
    @Nullable UUID struckBy;
    long struckAt;
    /** The bearing its box was last made for (it turns with the frame). */
    private float boxYaw = Float.NaN;

    /** A client's own: the wind eased between the server's words, and how far its wheels have rolled. */
    private float windO, windC;
    /** [loading] A client's own: the step's progress and the carriage's run back, eased; the step they were eased for. */
    private float progO, progC, backO, backC;
    private int progStep = -9;
    private double wheel, wheelO, lastX = Double.NaN, lastZ;
    private int lerpSteps;
    private double lerpX, lerpY, lerpZ;

    /** A client eases to where the server says it is (a ram rolls; it does not jump), and turns itself to its bearing. */
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        lerpX = x;
        lerpY = y;
        lerpZ = z;
        lerpSteps = 3;
    }

    /** How far it is wound, eased for drawing. */
    public float windShown(float pt) {
        return Mth.lerp(pt, windO, windC);
    }

    /** [loading] How far through its step, eased for drawing. */
    public float stepShown(float pt) {
        return Mth.lerp(pt, progO, progC);
    }

    /** [loading] A cannon's carriage run back (0 out, 1 back), eased for drawing. */
    public float backShown(float pt) {
        return Mth.lerp(pt, backO, backC);
    }

    /** How far its wheels have turned (radians), for drawing. */
    public double wheelTurn(float pt) {
        return Mth.lerp(pt, wheelO, wheel);
    }

    public SiegeEngineEntity(EntityType<? extends SiegeEngineEntity> type, Level level) {
        super(type, level);
        this.next = Ammo.STONE;
        this.noCulling = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(KIND, 0);
        b.define(STATE, State.IDLE.ordinal());
        b.define(WIND, 0.0F);
        b.define(LOADED, -1);
        b.define(CTRL_A, (float) Engine.TREBUCHET.a.start());
        b.define(CTRL_B, (float) Engine.TREBUCHET.b.start());
        b.define(AIM_YAW, 0.0F);
        b.define(FIRED_AT, -100000);
        b.define(HEALTH, 100.0F);
        b.define(BUILD, 1.0F);
        b.define(PILE, 0);
        b.define(HANDS, 0);
        b.define(BLOW_AT, -100000);
        b.define(RECOIL_AT, -100000);
        b.define(STEP, -1);
        b.define(STEP_PROG, 0.0F);
        b.define(BACK, 0.0F);
    }

    // ------------------------------------------------------------------ what it is

    public Engine kind() { return Engine.of(entityData.get(KIND)); }
    public State state() { State[] s = State.values(); int i = entityData.get(STATE); return i >= 0 && i < s.length ? s[i] : State.IDLE; }
    /** How far it is wound (0 slack, 1 ready). */
    public float wind() { return entityData.get(WIND); }
    @Nullable public Ammo loaded() { int i = entityData.get(LOADED); return i < 0 ? null : Ammo.of(i); }
    public double controlA() { return entityData.get(CTRL_A); }
    public double controlB() { return entityData.get(CTRL_B); }
    /** The bearing it is ordered round to (it turns to it as its crew heave it round); its body's own is {@link #getYRot()}. */
    public float aimYaw() { return entityData.get(AIM_YAW); }
    /** When it was last let go (game time, as an int), for the animation. */
    public int firedAt() { return entityData.get(FIRED_AT); }
    public int blowAt() { return entityData.get(BLOW_AT); }
    public int recoilAt() { return entityData.get(RECOIL_AT); }
    public float health() { return entityData.get(HEALTH); }
    public float build() { return entityData.get(BUILD); }
    /** The shot in its pile (as drawn beside it). */
    public int pileShown() { return entityData.get(PILE); }
    /** The hands at it now (folk at their posts and players). */
    public int hands() { return entityData.get(HANDS); }
    @Nullable public UUID town() { return town; }
    @Nullable public UUID owner() { return player; }
    @Nullable public String battle() { return battle; }
    public Order order() { return order; }
    @Nullable public Vec3 target() { return target; }
    public String status() { return status; }
    public int shots() { return shots; }
    public int blows() { return blows; }
    public boolean gateDown() { return gateDown; }
    @Nullable public net.minecraft.core.BlockPos gate() { return gate; }
    public int pile(Ammo a) { return pile[a.ordinal()]; }
    public int powder() { return powder; }
    public List<UUID> crew() { return List.copyOf(crew); }
    public Ammo next() { return next; }
    /** [loading] The step of its drill it is at (null: none, idle or ready), how far through it (0 to 1). */
    @Nullable public SiegeLoading.Step step() { return SiegeLoading.Step.of(entityData.get(STEP)); }
    public float stepProgress() { return entityData.get(STEP_PROG); }
    /** [loading] A cannon's carriage run back from its last shot (1) or run out (0). */
    public float back() { return entityData.get(BACK); }
    /** [loading] The cannon's charge rammed in (measures), 0 if none. */
    public int charged() { return charged; }

    void setKind(Engine k) {
        entityData.set(KIND, k.ordinal());
        entityData.set(CTRL_A, (float) k.a.start());
        entityData.set(CTRL_B, (float) k.b.start());
        entityData.set(HEALTH, k.health);
        next = k.usual();
        refreshDimensions();
    }

    void setState(State s) { entityData.set(STATE, s.ordinal()); }
    void setWind(float w) { entityData.set(WIND, Mth.clamp(w, 0.0F, 1.0F)); }
    void setLoaded(@Nullable Ammo a) { entityData.set(LOADED, a == null ? -1 : a.ordinal()); }
    void setControls(double a, double b) {
        Engine k = kind();
        entityData.set(CTRL_A, (float) k.a.clamp(a));
        entityData.set(CTRL_B, (float) k.b.clamp(b));
    }
    void setAimYaw(float yaw) { entityData.set(AIM_YAW, Mth.wrapDegrees(yaw)); }
    void setFiredAt(int t) { entityData.set(FIRED_AT, t); }
    void setBlowAt(int t) { entityData.set(BLOW_AT, t); }
    void setRecoilAt(int t) { entityData.set(RECOIL_AT, t); }
    void setHealth(float h) { entityData.set(HEALTH, Math.max(0, h)); }
    void setBuild(float b) { entityData.set(BUILD, Mth.clamp(b, 0.0F, 1.0F)); }
    void setHands(int n) { entityData.set(HANDS, n); }
    void setStep(@Nullable SiegeLoading.Step st) { entityData.set(STEP, st == null ? -1 : st.ordinal()); }
    void setStepProgress(float p) { entityData.set(STEP_PROG, Mth.clamp(p, 0.0F, 1.0F)); }
    void setBack(float b) { entityData.set(BACK, Mth.clamp(b, 0.0F, 1.0F)); }
    /** [ram] The next blow a heave: kept, and shown (its step is -2 while it is). */
    void setHeave(boolean h) {
        heave = h;
        if (kind() == Engine.RAM) entityData.set(STEP, h ? -2 : -1);
    }
    /** [ram] Is the next blow a heave (drawn back further)? */
    public boolean heaveShown() { return entityData.get(STEP) == -2; }
    void syncPile() {
        int n = powder > 0 && kind() == Engine.CANNON ? Math.min(4, (powder + 3) / 4) << 8 : 0;
        int s = 0;
        for (int v : pile) s += v;
        entityData.set(PILE, Math.min(255, s) | n);
    }

    /** The current game time as the animation keeps it. */
    public int now() {
        return (int) (level().getGameTime() & 0x7FFFFFFF);
    }

    /** Ticks since it was last let go (large if never). */
    public float sinceFired(float pt) {
        return now() - firedAt() + pt;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (KIND.equals(key)) refreshDimensions();
    }

    /** Its frame's footprint as it stands facing south: {half across, behind its middle, before it, high}. */
    public static double[] footprint(Engine k) {
        return switch (k) {
            case TREBUCHET -> new double[]{ 2.1, 3.5, 3.5, 7.5 };
            case MANGONEL -> new double[]{ 1.3, 1.9, 1.6, 2.6 };
            case BALLISTA -> new double[]{ 1.0, 1.3, 1.4, 2.0 };
            case CANNON -> new double[]{ 1.0, 1.6, 1.5, 1.4 };
            case RAM -> new double[]{ 1.3, 2.1, 1.6, 2.9 };                   // its roof's front eave short of the log's head, which meets the gate
        };
    }

    /** Its box: the frame's footprint turned to its bearing (a long trebuchet is long whichever way it faces), its height. */
    @Override
    protected AABB makeBoundingBox() {
        double[] f = footprint(kind());
        double r = Math.toRadians(getYRot());
        double fx = -Math.sin(r), fz = Math.cos(r), rx = -fz, rz = fx;
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (double a : new double[]{ -f[0], f[0] }) {
            for (double b : new double[]{ -f[1], f[2] }) {
                double x = rx * a + fx * b, z = rz * a + fz * b;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minZ = Math.min(minZ, z);
                maxZ = Math.max(maxZ, z);
            }
        }
        Vec3 p = position();
        return new AABB(p.x + minX, p.y, p.z + minZ, p.x + maxX, p.y + f[3], p.z + maxZ);
    }

    /** Its box again when it has turned. */
    void reboxIfTurned() {
        if (getYRot() != boxYaw) {
            boxYaw = getYRot();
            setBoundingBox(makeBoundingBox());
        }
    }

    /** A client sees it made: its box for its kind (a trebuchet's kind is the default, and no word of it comes). */
    @Override
    public void recreateFromPacket(net.minecraft.network.protocol.game.ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        refreshDimensions();
        setBoundingBox(makeBoundingBox());
    }

    @Override
    public float maxUpStep() {
        return 1.0F;
    }

    /** Never shoved by a blow or a body (only a haul or its own crew move it). */
    @Override
    public void push(double x, double y, double z) {
    }

    @Override
    public Vec3 getLeashOffset() {
        double[] f = footprint(kind());
        return new Vec3(0, Math.min(1.0, f[3] * 0.4), f[2]);
    }

    // ------------------------------------------------------------------ [tow] its lead

    @Nullable
    @Override
    public net.minecraft.world.entity.Leashable.LeashData getLeashData() {
        return leash;
    }

    @Override
    public void setLeashData(@Nullable net.minecraft.world.entity.Leashable.LeashData d) {
        leash = d;
    }

    /** Tied only once it stands assembled (not while it is going up, nor broken). */
    @Override
    public boolean canBeLeashed() {
        return !isRemoved() && state() != State.BUILDING && state() != State.BROKEN && state() != State.PACKING;
    }

    /** It rolls behind whoever hauls it by its own rule (SiegeTow), not a mob's spring. */
    @Override
    public void closeRangeLeashBehaviour(Entity holder) {
    }

    @Override
    public void elasticRangeLeashBehaviour(Entity holder, float d) {
    }

    @Override
    public void leashTooFarBehaviour() {
        dropLeash(true, true);
        status = "The rope parted: it was hauled too far ahead of it.";
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.LEASH_KNOT_BREAK, SoundSource.NEUTRAL, 1.0F, 0.8F);
    }

    @Override
    public void remove(RemovalReason why) {
        if (!level().isClientSide) {
            SiegeTow.letGo(this);
            SiegeEngines.LIVE.remove(getUUID(), this);              // [siege408] its ground asleep: off the roll, and back on it when it wakes
        }
        super.remove(why);
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return switch (kind()) {
            case TREBUCHET -> EntityDimensions.scalable(4.2F, 7.5F);
            case MANGONEL -> EntityDimensions.scalable(2.6F, 2.6F);
            case BALLISTA -> EntityDimensions.scalable(2.4F, 2.5F);
            case CANNON -> EntityDimensions.scalable(1.8F, 1.4F);
            case RAM -> EntityDimensions.scalable(2.2F, 2.6F);
        };
    }

    /** Where its shot leaves it, now (its muzzle, the sling's end at the release), for its current bearing. */
    public Vec3 muzzle() {
        return muzzle(aimYaw());
    }

    public Vec3 muzzle(float yaw) {
        return muzzleAt(yaw, controlA());
    }

    /** Where its shot would leave it at this bearing and this first control (the elevation, for those that tilt). */
    public Vec3 muzzleAt(float yaw, double ca) {
        Engine k = kind();
        double r = Math.toRadians(yaw);
        double fx = -Math.sin(r), fz = Math.cos(r);
        double up = k.muzzleUp, fwd = k.muzzleForward;
        if (k == Engine.BALLISTA || k == Engine.CANNON) {
            // The barrel or the stock tilts with the elevation: the muzzle rises and draws in a little.
            double p = Math.toRadians(k.a.clamp(ca));
            up += Math.sin(p) * fwd;
            fwd = Math.cos(p) * fwd;
        }
        return new Vec3(getX() + fx * fwd, getY() + up, getZ() + fz * fwd);
    }

    // ------------------------------------------------------------------ the world's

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
    public boolean shouldRenderAtSqrDistance(double d2) {
        double far = 192.0 * getViewScale();
        return d2 < far * far;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(kind() == Engine.TREBUCHET ? 9.0 : 3.0);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            if (lerpSteps > 0) {
                setPos(getX() + (lerpX - getX()) / lerpSteps, getY() + (lerpY - getY()) / lerpSteps, getZ() + (lerpZ - getZ()) / lerpSteps);
                lerpSteps--;
            }
            windO = windC;
            float want = wind();
            windC += (want - windC) * 0.5F;
            if (Math.abs(want - windC) > 0.3F || want == 0.0F) windC = want;
            if (windO > windC + 0.3F) windO = windC;
            int st = entityData.get(STEP);
            float wantP = stepProgress();
            if (st != progStep) {
                progStep = st;
                progO = progC = wantP;
            }
            progO = progC;
            progC += (wantP - progC) * 0.5F;
            if (Math.abs(wantP - progC) > 0.4F) progC = wantP;
            backO = backC;
            backC += (back() - backC) * 0.35F;
            wheelO = wheel;
            double r = Math.toRadians(getYRot());
            if (!Double.isNaN(lastX)) wheel += ((getX() - lastX) * -Math.sin(r) + (getZ() - lastZ) * Math.cos(r)) / 0.45;
            lastX = getX();
            lastZ = getZ();
        }
        boolean towed = level() instanceof ServerLevel tl && SiegeTow.tick(tl, this);
        if (!towed && !level().isClientSide && (!onGround() || getDeltaMovement().lengthSqr() > 1e-6)) {
            Vec3 v = getDeltaMovement();
            setDeltaMovement(v.x * 0.6, onGround() ? 0 : v.y - 0.06, v.z * 0.6);
            move(MoverType.SELF, getDeltaMovement());
        }
        // The body turns, as its crew heave it round, to the bearing it is ordered to.
        float want = aimYaw(), now = getYRot();
        float diff = Mth.wrapDegrees(want - now);
        float rate = turnRate();
        if (Math.abs(diff) > 0.01F) {
            float step = Mth.clamp(diff, -rate, rate);
            setYRot(now + step);
            if (!level().isClientSide && tickCount % 12 == 0) {
                level().playSound(null, getX(), getY(), getZ(), SoundEvents.WOOD_STEP, SoundSource.BLOCKS, 0.8F, 0.6F);
            }
        }
        yRotO = now;
        reboxIfTurned();
        if (level() instanceof ServerLevel sl) {
            burn(sl);
            try {
                SiegeEngines.tick(sl, this);
            } catch (RuntimeException e) {
                com.jrpetty.mcassistant.Guard.struck("a siege engine's tick", kind().title, e);
            }
        }
    }

    /**
     * [hurt] Alight: seasoned timber, once well alight, burns on till it is doused (water, rain, a bucket); it feels the fire
     * it stands in even when it does not move (the game only looks under a body that moves).
     */
    void burn(ServerLevel sl) {
        if (isInWaterRainOrBubble()) {
            if (getRemainingFireTicks() > 0) clearFire();
            return;
        }
        if (tickCount % 10 == 0) checkInsideBlocks();
        if (getRemainingFireTicks() > 0 && tickCount % 20 == 0) {
            if (getRemainingFireTicks() < 60 && random.nextFloat() < 0.85F) setRemainingFireTicks(getRemainingFireTicks() + 40);
            if (random.nextInt(3) == 0) sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + getBbHeight() * 0.6, getZ(), 3, 0.5, 0.3, 0.5, 0.02);
            status = "It's alight! Douse it with water.";
        }
    }

    /** Degrees a tick it turns round: a big engine slowly, and quicker with more hands. */
    float turnRate() {
        float base = switch (kind()) {
            case TREBUCHET -> 0.6F;
            case MANGONEL -> 1.5F;
            case BALLISTA -> 4.0F;
            case CANNON -> 2.0F;
            case RAM -> 3.0F;
        };
        return base * (0.5F + 0.5F * Math.min(1.0F, Math.max(1, hands()) / (float) kind().crew));
    }

    @Override
    public InteractionResult interact(Player p, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (p instanceof ServerPlayer sp && SiegeTow.used(sp, this, hand)) return InteractionResult.CONSUME;
        if (p instanceof ServerPlayer sp) return SiegeEngines.used(sp, this, hand, null) ? InteractionResult.CONSUME : InteractionResult.PASS;
        return InteractionResult.PASS;
    }

    /** [loading] Where on it it was used (relative to its middle): a cannon's muzzle is served apart from its breech. */
    @Override
    public InteractionResult interactAt(Player p, Vec3 at, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (p instanceof ServerPlayer sp && SiegeTow.used(sp, this, hand)) return InteractionResult.CONSUME;
        if (p instanceof ServerPlayer sp) return SiegeEngines.used(sp, this, hand, at) ? InteractionResult.CONSUME : InteractionResult.PASS;
        return InteractionResult.PASS;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved() || isInvulnerableTo(source)) return false;
        if (source.getEntity() instanceof ServerPlayer p && p.isShiftKeyDown() && source.getDirectEntity() == p && SiegeEngines.mayTakeDown(p, this)) {
            SiegeEngines.takeDown((ServerLevel) level(), this, p);
            return true;
        }
        float hurt = harm(source, amount);
        if (hurt <= 0) return false;
        setHealth(health() - hurt);
        ServerLevel sl = (ServerLevel) level();
        sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SPRUCE_PLANKS.defaultBlockState()),
            getX(), getY() + getBbHeight() * 0.5, getZ(), 8 + (int) Math.min(16, hurt), 0.6, 0.6, 0.6, 0.1);
        if (!source.is(DamageTypeTags.IS_FIRE) || tickCount % 20 == 0) {
            level().playSound(null, getX(), getY(), getZ(), source.is(DamageTypeTags.IS_FIRE) ? SoundEvents.FIRE_AMBIENT : SoundEvents.WOOD_HIT,
                SoundSource.BLOCKS, 1.0F, 0.6F + random.nextFloat() * 0.3F);
        }
        if (source.getEntity() instanceof net.minecraft.world.entity.LivingEntity by && by != null) {
            struckBy = by.getUUID();
            struckAt = sl.getGameTime();
        }
        String reading = kind().title + " " + Math.max(0, (int) Math.ceil(health())) + "/" + (int) kind().health;
        if (source.getEntity() instanceof ServerPlayer p) {
            p.displayClientMessage(net.minecraft.network.chat.Component.literal(reading + "  " + bar(health() / kind().health))
                .withStyle(health() < kind().health * 0.3F ? net.minecraft.ChatFormatting.RED : net.minecraft.ChatFormatting.GOLD), true);
        }
        if (!source.is(DamageTypeTags.IS_FIRE)) status = "Struck" + (source.getEntity() == null ? "" : " by " + source.getEntity().getName().getString()) + ": " + reading + ".";
        if (health() <= 0) SiegeEngines.wrecked(sl, this, source);
        return true;
    }

    /**
     * [hurt] What a blow does to its frame: fire most of all (it is timber), a blast a good deal, a shot or an arrow little
     * (the hide roof of a ram less again); a blow struck by hand as to any timber, an axe best (it is made for wood), a fist
     * or a blunt thing hardly at all; a player, who comes at it on purpose, a little harder than a soldier in the press.
     */
    float harm(DamageSource source, float amount) {
        float hurt = amount;
        if (source.is(DamageTypeTags.IS_FIRE)) hurt *= 4.0F;
        else if (source.is(DamageTypeTags.IS_EXPLOSION)) hurt *= 1.5F;
        else if (source.is(DamageTypeTags.IS_PROJECTILE)) hurt *= kind() == Engine.RAM ? 0.25F : 0.5F;
        else if (source.getDirectEntity() instanceof net.minecraft.world.entity.LivingEntity by && source.getEntity() == by) {
            ItemStack held = by.getMainHandItem();
            boolean axe = held.getItem() instanceof net.minecraft.world.item.AxeItem || held.is(net.minecraft.tags.ItemTags.AXES);
            boolean player = by instanceof Player;
            hurt = Math.max(1.0F, amount) * (axe ? (player ? 2.5F : 2.0F) : (player ? 1.5F : 1.0F));
        }
        return hurt;
    }

    /** Its health as a bar of ten. */
    static String bar(float share) {
        int n = Math.max(0, Math.min(10, Math.round(share * 10)));
        return "\u25A0".repeat(n) + "\u25A1".repeat(10 - n);
    }

    @Override
    public boolean fireImmune() {
        return false;
    }

    // ------------------------------------------------------------------ kept with the world

    @Override
    protected void readAdditionalSaveData(CompoundTag t) {
        setKind(Engine.of(t.getInt("Kind")));
        setState(State.values()[Mth.clamp(t.getInt("State"), 0, State.values().length - 1)]);
        if (state() == State.FIRING) setState(State.IDLE);
        setWind(t.getFloat("Wind"));
        setLoaded(t.contains("Loaded") ? Ammo.of(t.getInt("Loaded")) : null);
        setControls(t.getDouble("A"), t.getDouble("B"));
        setAimYaw(t.getFloat("AimYaw"));
        setHealth(t.contains("Health") ? t.getFloat("Health") : kind().health);
        setBuild(t.contains("Build") ? t.getFloat("Build") : 1.0F);
        town = t.hasUUID("Town") ? t.getUUID("Town") : null;
        player = t.hasUUID("Player") ? t.getUUID("Player") : null;
        battle = t.contains("Battle") ? t.getString("Battle") : null;
        int[] p = t.getIntArray("Pile");
        for (int i = 0; i < pile.length && i < p.length; i++) pile[i] = p[i];
        powder = t.getInt("Powder");
        crew.clear();
        for (net.minecraft.nbt.Tag c : t.getList("Crew", 11)) crew.add(net.minecraft.nbt.NbtUtils.loadUUID(c));
        order = Order.values()[Mth.clamp(t.getInt("Order"), 0, Order.values().length - 1)];
        target = t.contains("TX") ? new Vec3(t.getDouble("TX"), t.getDouble("TY"), t.getDouble("TZ")) : null;
        next = Ammo.of(t.getInt("Next"));
        if (!kind().takes(next)) next = kind().usual();
        gate = t.contains("Gate") ? net.minecraft.core.BlockPos.of(t.getLong("Gate")) : null;
        gateDown = t.getBoolean("GateDown");
        shots = t.getInt("Shots");
        blows = t.getInt("Blows");
        setStep(t.contains("Step") ? SiegeLoading.Step.of(t.getInt("Step")) : null);
        setStepProgress(t.getFloat("StepProg"));
        setBack(t.getFloat("Back"));
        pre = t.getFloat("Pre");
        took = t.getBoolean("Took");
        charged = t.getInt("Charged");
        loadingShot = t.contains("LoadingShot") ? Ammo.of(t.getInt("LoadingShot")) : null;
        setHeave(t.getBoolean("Heave"));
        leash = readLeashData(t);
        setUntil = t.contains("SetLeft") ? level().getGameTime() + t.getInt("SetLeft") : 0;
        haulTo = t.contains("HaulX") ? new Vec3(t.getDouble("HaulX"), t.getDouble("HaulY"), t.getDouble("HaulZ")) : null;
        hitchLead = t.getBoolean("HitchLead");
        stray = t.getBoolean("Stray");
        syncPile();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag t) {
        t.putInt("Kind", kind().ordinal());
        t.putInt("State", state().ordinal());
        t.putFloat("Wind", wind());
        if (loaded() != null) t.putInt("Loaded", loaded().ordinal());
        t.putDouble("A", controlA());
        t.putDouble("B", controlB());
        t.putFloat("AimYaw", aimYaw());
        t.putFloat("Health", health());
        t.putFloat("Build", build());
        if (town != null) t.putUUID("Town", town);
        if (player != null) t.putUUID("Player", player);
        if (battle != null) t.putString("Battle", battle);
        t.putIntArray("Pile", pile.clone());
        t.putInt("Powder", powder);
        net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
        for (UUID u : crew) l.add(net.minecraft.nbt.NbtUtils.createUUID(u));
        t.put("Crew", l);
        t.putInt("Order", order.ordinal());
        if (target != null) {
            t.putDouble("TX", target.x);
            t.putDouble("TY", target.y);
            t.putDouble("TZ", target.z);
        }
        t.putInt("Next", next.ordinal());
        if (gate != null) t.putLong("Gate", gate.asLong());
        t.putBoolean("GateDown", gateDown);
        t.putInt("Shots", shots);
        t.putInt("Blows", blows);
        if (step() != null) t.putInt("Step", step().ordinal());
        t.putFloat("StepProg", stepProgress());
        t.putFloat("Back", back());
        t.putFloat("Pre", pre);
        t.putBoolean("Took", took);
        t.putInt("Charged", charged);
        if (loadingShot != null) t.putInt("LoadingShot", loadingShot.ordinal());
        t.putBoolean("Heave", heave);
        writeLeashData(t, leash);
        long left = setUntil - level().getGameTime();
        if (left > 0) t.putInt("SetLeft", (int) left);
        if (haulTo != null) {
            t.putDouble("HaulX", haulTo.x);
            t.putDouble("HaulY", haulTo.y);
            t.putDouble("HaulZ", haulTo.z);
        }
        if (hitchLead) t.putBoolean("HitchLead", true);
        if (stray) t.putBoolean("Stray", true);
    }

    /** The item it is put up from (and goes back to when taken down). */
    public ItemStack asItem() {
        return asItem(kind(), health());
    }

    /**
     * [siege408] An engine in its parts as an item. One knocked about keeps its hurts: they show as a worn tool's do, and it
     * goes up again no sounder than it came down.
     */
    public static ItemStack asItem(Engine k, float health) {
        ItemStack s = new ItemStack(SiegeRegistry.engineItem(k));
        int most = Math.round(k.health), left = Math.max(1, Math.min(most, Math.round(health)));
        if (left < most) {
            s.set(net.minecraft.core.component.DataComponents.MAX_DAMAGE, most);
            s.set(net.minecraft.core.component.DataComponents.DAMAGE, most - left);
        }
        return s;
    }

    /** [siege408] How sound an engine in its parts is (its hit points once it is up). */
    public static float soundness(Engine k, ItemStack s) {
        return s.isDamageableItem() ? Math.max(1, k.health * (s.getMaxDamage() - s.getDamageValue()) / Math.max(1, s.getMaxDamage())) : k.health;
    }

    /** Is this stack shot it takes? Which kind, or null. */
    @Nullable
    public static Ammo ammoOf(ItemStack s) {
        if (s.isEmpty()) return null;
        for (Ammo a : Ammo.values()) if (s.is(SiegeRegistry.ammoItem(a))) return a;
        return null;
    }

    static boolean powder(ItemStack s) {
        return s.is(Items.GUNPOWDER);
    }

    /** Spec, for the renderer and the screen. */
    public SiegeSpec.Control control(boolean first) {
        return first ? kind().a : kind().b;
    }
}
