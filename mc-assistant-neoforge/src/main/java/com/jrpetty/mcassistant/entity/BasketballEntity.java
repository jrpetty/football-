package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.HoopBlock;
import com.jrpetty.mcassistant.item.SportsItems;
import com.jrpetty.mcassistant.sport.Aim;
import com.jrpetty.mcassistant.sport.BallPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * [sports6] A basketball: leather over a bladder, livelier than a football and heavier in the hand (BallPhysics.BASKETBALL).
 * Right-click it to take it up: carried, it is dribbled, down to the floor and back to the hand twice a second, beside
 * whoever has it while they move (and held at the chest while they stand). Hold the use key and let go to shoot it (a power
 * bar: SportControls), up and along the way you look with the arc a shooter gives it; punch while holding it to pass it
 * the way you look; sneak and right-click a ball on the floor to pick it up.
 *
 * <p>Down through a hoop's rim (HoopBlock) is a basket: the net swishes, and the game on the court (entity/Basketball)
 * counts it, two or three by where it was shot from.
 */
public class BasketballEntity extends SportBall {

    /** A dribble's beat: down to the floor and up to the hand, ticks. */
    public static final int BEAT = 10;
    /** Where it was let go from (a shot's place: a three if beyond the arc), and by whom. */
    @Nullable private Vec3 shotFrom;
    @Nullable private UUID shotBy;
    private long shotAt = -1000L;
    private boolean swishSaid;

    public BasketballEntity(EntityType<? extends BasketballEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public BallPhysics.Ball spec() {
        return BallPhysics.BASKETBALL;
    }

    /** [shot443] A fifth of it: a gust nobody at the line could see had a shot thrown just right come off the rim, three times running. */
    @Override
    protected double windShare() { return 0.2; }

    @Override
    protected ItemStack defaultItem() {
        return new ItemStack(SportsItems.BASKETBALL.get());
    }

    @Nullable
    public static BasketballEntity setDown(ServerLevel level, double x, double y, double z, ItemStack stack, @Nullable UUID town) {
        BasketballEntity ball = SportsItems.BASKETBALL_ENTITY.get().create(level);
        if (ball == null) return null;
        ball.moveTo(x, y, z, 0.0F, 0.0F);
        ball.setItem(stack.isEmpty() ? new ItemStack(SportsItems.BASKETBALL.get()) : stack.copyWithCount(1));
        ball.town = town;
        ball.heldAt = level.getGameTime();
        return level.addFreshEntity(ball) ? ball : null;
    }

    @Nullable
    public Vec3 shotFrom() {
        return shotFrom;
    }

    @Nullable
    public UUID shotBy() {
        return shotBy;
    }

    public long shotAt() {
        return shotAt;
    }

    // ------------------------------------------------------------------ carried: the dribble

    /** Is the holder moving (a dribble), or standing (the ball held at the chest)? */
    static boolean moving(Entity holder) {
        double dx = holder.getX() - holder.xo, dz = holder.getZ() - holder.zo;
        return dx * dx + dz * dz > 0.0016 || holder.getDeltaMovement().horizontalDistanceSqr() > 0.004;
    }

    /** The dribble: beside the holder's ball hand, from the hand (at its waist) to the floor and back, a beat each way. */
    @Override
    public Vec3 carried(Entity holder, float partial) {
        double x = Mth.lerp(partial, holder.xo, holder.getX()), y = Mth.lerp(partial, holder.yo, holder.getY()),
            z = Mth.lerp(partial, holder.zo, holder.getZ());
        float yaw = holder instanceof net.minecraft.world.entity.LivingEntity le ? Mth.rotLerp(partial, le.yBodyRotO, le.yBodyRot) : holder.getYRot();
        Vec3 fwd = Vec3.directionFromRotation(0.0F, yaw), right = new Vec3(-fwd.z, 0, fwd.x);
        double r = spec().radius;
        double hand = holder.getBbHeight() * 0.42;
        if (!moving(holder)) {
            return new Vec3(x + fwd.x * 0.42, y + holder.getBbHeight() * 0.6, z + fwd.z * 0.42);
        }
        double t = (holder.tickCount + partial) / BEAT;
        double up = Math.abs(Math.cos(Math.PI * t));               // 1 at the hand, 0 on the floor
        double h = r + (hand - r) * up;
        return new Vec3(x + fwd.x * 0.5 + right.x * 0.32, y + h, z + fwd.z * 0.5 + right.z * 0.32);
    }

    @Override
    protected void whileHeld(ServerLevel level, Entity holder) {
        if (!moving(holder)) return;
        // The bounce off the floor, at the bottom of each beat.
        long t = holder.tickCount;
        if (t % BEAT == BEAT / 2) {
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.NEUTRAL, 0.45F, 1.5F);
        }
    }

    // ------------------------------------------------------------------ shot, passed

    /**
     * Let go: up and away at this speed (blocks a tick) along this way, with the backspin a shooter's wrist puts on it;
     * its place remembered (two or three).
     */
    public void release(Vec3 velocity, double backspin, @Nullable Entity by) {
        Vec3 c = centre();
        hold(null);
        double h = velocity.horizontalDistance();
        Vec3 spinTo = h < 1.0E-6 ? Vec3.ZERO : new Vec3(-velocity.z / h * backspin, 0, velocity.x / h * backspin);
        setPos(c.x, c.y - spec().radius, c.z);
        strike(velocity, spinTo, by);
        shotFrom = by == null ? c : by.position();
        shotBy = by == null ? null : by.getUUID();
        shotAt = level().getGameTime();
        swishSaid = false;
    }

    /** A player's shot (the charged release): along its look, lifted by the arc, as hard as it was charged. */
    public void playerShoot(ServerPlayer p, double power, float yaw, float pitch) {
        if (holder() != p) return;
        power = Mth.clamp(power, 0.05, 1.0);
        double speed = 0.22 + power * 0.55;
        float lift = Mth.clamp(-pitch + 18.0F, 5.0F, 80.0F);
        Vec3 dir = Vec3.directionFromRotation(-lift, yaw);
        release(dir.scale(speed), 0.4, p);
        p.swing(InteractionHand.MAIN_HAND, true);
        PlayerSport.moved(p, FolkAction.Act.JUMP_SHOT, 22);
        Basketball.playerShot((ServerLevel) level(), this, p);
    }

    /** A player's pass (a punch while holding it): a firm chest pass the way it looks. */
    public void playerPass(ServerPlayer p, float yaw, float pitch) {
        if (holder() != p) return;
        Vec3 dir = Vec3.directionFromRotation(Mth.clamp(pitch - 4.0F, -60.0F, 30.0F), yaw);
        release(dir.scale(0.62), 0.2, p);
        p.swing(InteractionHand.MAIN_HAND, true);
        PlayerSport.moved(p, FolkAction.Act.CHEST_PASS, 12);
    }

    @Override
    protected void struckSound(double power) {
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.NEUTRAL, 0.35F, 1.7F);
    }

    @Override
    @Nullable
    protected SoundEvent bounceSound(BallPhysics.Surface s, double speed) {
        if (speed < 0.06) return null;
        if (s == BallPhysics.Surface.METAL) return SoundEvents.CHAIN_HIT;
        if (s == BallPhysics.Surface.GLASS) return SoundEvents.WOOD_HIT;
        return SoundEvents.NOTE_BLOCK_BASEDRUM.value();
    }

    @Override
    protected void afterStep(ServerLevel level) {
        if (ev.rimHits > 0 && ev.rimSpeed > 0.05) {
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, 0.8F, 0.6F);
        }
        if (ev.net && !swishSaid) {
            swishSaid = true;
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 1.0F, 1.4F);
            level.sendParticles(ParticleTypes.CLOUD, getX(), getY() + 0.2, getZ(), 3, 0.15, 0.1, 0.15, 0.0);
        }
        if (ev.through >= 0) {
            BlockPos hoop = hoopNear(level);
            Basketball.basket(level, this, hoop);
        }
        if (!ev.net && st.ground) swishSaid = false;
    }

    /** The hoop whose rim it just went through (the nearest one above it). */
    @Nullable
    BlockPos hoopNear(ServerLevel level) {
        BlockPos at = blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 2, 1))) {
            BlockState s = level.getBlockState(p);
            if (s.getBlock() instanceof HoopBlock && HoopBlock.rim(s, p).distanceTo(centre()) < 1.2) return p.immutable();
        }
        return null;
    }

    // ------------------------------------------------------------------ the hands

    @Override
    public boolean skipAttackInteraction(Entity attacker) {
        if (!level().isClientSide && attacker instanceof ServerPlayer p) {
            if (holder() == p) playerPass(p, p.getYRot(), p.getXRot());
            else if (!held() && p.distanceToSqr(this) < 9.0) {
                // A slap at a loose ball: knocked on the way you look.
                Vec3 d = Vec3.directionFromRotation(0.0F, p.getYRot());
                strike(new Vec3(d.x * 0.35, 0.18, d.z * 0.35), Vec3.ZERO, p);
            }
        }
        return true;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (holder() == player) {
            // Held already: a quick click is a set shot at a third of full power toward the nearest hoop in front.
            if (player instanceof ServerPlayer sp) playerShoot(sp, 0.55, sp.getYRot(), sp.getXRot());
            return InteractionResult.CONSUME;
        }
        if (player.isSecondaryUseActive() && !held()) {
            if (town != null && level().getGameTime() - heldAt < 200L) {
                player.displayClientMessage(Component.literal("That's the town's ball, and there's a game on with it."), true);
                return InteractionResult.CONSUME;
            }
            ItemStack s = getItem().copy();
            if (!player.getInventory().add(s)) spawnAtLocation(s);
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.4F, 1.0F);
            discard();
            return InteractionResult.CONSUME;
        }
        Entity h = holder();
        if (h != null && h != player) {
            // A steal: a held ball knocked loose, if the holder is not quick enough (a folk's handling against your hand).
            if (h instanceof VillageFolkEntity f && level().getRandom().nextInt(100) >= Basketball.handling(f)) {
                hold(player);
                player.displayClientMessage(Component.literal("Stolen!"), true);
            }
            return InteractionResult.CONSUME;
        }
        if (player.distanceToSqr(this) > 3.5 * 3.5) return InteractionResult.PASS;
        hold(player);
        Basketball.playerTook((ServerLevel) level(), this, (ServerPlayer) player);
        return InteractionResult.CONSUME;
    }

    /** A folk's shot at a hoop: the arc solved for the rim, off by its skill. */
    public void folkShoot(VillageFolkEntity f, Vec3 rim, double error) {
        Vec3 from = centre();
        double dx = rim.x - from.x, dz = rim.z - from.z, dist = Math.sqrt(dx * dx + dz * dz);
        double angle = Aim.shotAngle(dist);
        double v = Aim.shotSpeed(spec(), dist, rim.y - from.y, angle, 0.4);
        if (Double.isNaN(v)) v = 0.7;
        java.util.Random r = new java.util.Random(level().getGameTime() * 31 + f.getId());
        // Its touch: three in a hundred on the speed and under two degrees off line a spread (a novice: six in ten from under
        // the hoop, one in four from the elbow, one in seven from beyond the arc; a master four in five from the elbow).
        v *= 1.0 + r.nextGaussian() * error * 0.03;
        double turn = r.nextGaussian() * error * Math.toRadians(1.8);
        double heading = Math.atan2(dz, dx) + turn;
        double h = v * Math.cos(angle);
        release(new Vec3(Math.cos(heading) * h, v * Math.sin(angle), Math.sin(heading) * h), 0.4, f);
    }
}
