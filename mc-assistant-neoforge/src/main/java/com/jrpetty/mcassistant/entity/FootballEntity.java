package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.item.LeisureItems;
import com.jrpetty.mcassistant.sport.BallPhysics;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * [leisure] A leather football on the ground (item/FootballItem): a real ball. [sports6] Its flight, bounce and roll are
 * BallPhysics' (SportBall): it falls in a true arc, comes off a post at the angle it struck it, bends with the spin a
 * kick puts on it, skids and then rolls, and slows with the grass. Walk or run into it and it goes on ahead of you, a
 * touch at a time (a dribble); punch it and it is kicked the way you are looking; hold the use key on it and the kick is
 * charged (a power bar), let go and it is struck as hard as it was charged, the way you look, curled if you were stepping
 * across it, chipped if you were crouched (SportControls). A quick right-click is a tap; sneak and right-click picks it up.
 * The children's kickabout and the league's match kick it the same way (Kickabout, Football), and it knows who touched it
 * last (and who before: the assist), so a goal is somebody's.
 */
public class FootballEntity extends SportBall {

    /** The ball's radius (half its eight pixels). */
    public static final float RADIUS = 0.25F;

    /** Each one's last touch, so a body against it is a touch and not a touch every tick. */
    private final Map<UUID, Long> touches = new HashMap<>();

    public FootballEntity(EntityType<? extends FootballEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public BallPhysics.Ball spec() {
        return BallPhysics.FOOTBALL;
    }

    @Override
    protected ItemStack defaultItem() {
        return new ItemStack(LeisureItems.LEATHER_FOOTBALL.get());
    }

    /** A ball set down here (a player's, or a town's for its game). Null if the world would not take it. */
    @Nullable
    public static FootballEntity setDown(ServerLevel level, double x, double y, double z, ItemStack stack, @Nullable UUID town) {
        FootballEntity ball = LeisureItems.FOOTBALL_ENTITY.get().create(level);
        if (ball == null) return null;
        ball.moveTo(x, y, z, level.getRandom().nextFloat() * 360.0F, 0.0F);
        ball.setItem(stack.isEmpty() ? new ItemStack(LeisureItems.LEATHER_FOOTBALL.get()) : stack.copyWithCount(1));
        ball.town = town;
        ball.heldAt = level.getGameTime();
        return level.addFreshEntity(ball) ? ball : null;
    }

    // ------------------------------------------------------------------ kicked

    /**
     * Kicked: off it goes this way, and it remembers who. Along the ground (no lift to speak of) it is struck through
     * its middle with the topspin of a driven pass, so it rolls true at once; lifted, it has the backspin of a ball
     * struck under its middle.
     */
    public void kick(Vec3 velocity, @Nullable Entity by) {
        if (velocity.y < 0.09) {
            roll(velocity, by);
            return;
        }
        double h = velocity.horizontalDistance();
        double back = Math.min(2.5, velocity.y * 6.0);
        Vec3 spinTo = h < 1.0E-6 ? Vec3.ZERO : new Vec3(-velocity.z / h * back, 0, velocity.x / h * back);
        strike(velocity, spinTo, by);
    }

    /** Kicked with a spin of its kicker's choosing: a curler's sidespin, a driven shot's topspin. */
    public void kick(Vec3 velocity, Vec3 spinTo, @Nullable Entity by) {
        strike(velocity, spinTo, by);
    }

    /** Back-compatible name for a kick's sound (the league's match calls it on a header). */
    @Override
    protected void struckSound(double power) {
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.WOOL_HIT, SoundSource.NEUTRAL, (float) Math.min(1.0, 0.45 + power), 0.6F + (float) Math.min(0.4, power * 0.3));
    }

    @Override
    protected void afterStep(ServerLevel level) {
        bump();
    }

    /** Whoever is against it now: a dribble, the ball pushed on ahead of them a touch at a time. */
    private void bump() {
        long now = level().getGameTime();
        for (Entity e : level().getEntities(this, getBoundingBox().inflate(0.12, 0.05, 0.12),
                x -> x instanceof LivingEntity && x.isAlive() && !x.isSpectator() && !(x instanceof Player p && p.isCreative() && p.getAbilities().flying))) {
            Long last = touches.get(e.getUUID());
            if (last != null && now - last < 6 && now >= last) continue;
            if (e instanceof VillageFolkEntity f && (Football.dribbler(f) || FootballPlay.referee(f))) continue;   // a player in a match touches it its
                                                                                                             // own way; the referee keeps out of it
            touches.put(e.getUUID(), now);
            if (touches.size() > 32) touches.clear();
            Vec3 away = new Vec3(getX() - e.getX(), 0.0, getZ() - e.getZ());
            Vec3 step = new Vec3(e.getX() - e.xo, 0.0, e.getZ() - e.zo);
            if (!(e instanceof Player)) {
                Vec3 dm = e.getDeltaMovement();
                if (dm.horizontalDistanceSqr() > step.horizontalDistanceSqr()) step = new Vec3(dm.x, 0.0, dm.z);
            }
            double speed = step.horizontalDistance();
            if (away.lengthSqr() < 1.0E-4) away = speed > 0.01 ? step : Vec3.directionFromRotation(0.0F, e.getYRot());
            Vec3 dir = away.normalize().scale(0.55);
            if (speed > 0.01) dir = dir.add(step.normalize().scale(0.45));
            dir = dir.normalize();
            double power = Mth.clamp(speed * 1.7, 0.12, 0.5);
            kick(new Vec3(dir.x * power, 0.03, dir.z * power), e);
            if (e instanceof Player p && level() instanceof ServerLevel server) Kickabout.playerKicked(server, this, p);
        }
    }

    /** Punched: kicked the way the puncher looks, hard and a little up. (No harm done to it.) */
    @Override
    public boolean skipAttackInteraction(Entity attacker) {
        if (!level().isClientSide) {
            if (attacker instanceof ServerPlayer p) {
                playerKick(p, attacker.isSprinting() ? 0.8 : 0.62, p.getYRot(), p.getXRot(), 0.0, false);
            } else {
                Vec3 look = attacker.getLookAngle();
                Vec3 flat = new Vec3(look.x, 0.0, look.z);
                if (flat.lengthSqr() < 1.0E-4) flat = Vec3.directionFromRotation(0.0F, attacker.getYRot());
                flat = flat.normalize();
                kick(new Vec3(flat.x * 0.9, Mth.clamp(0.22 + look.y * 0.5, 0.12, 0.6), flat.z * 0.9), attacker);
            }
        }
        return true;
    }

    /**
     * A player's kick (a punch, or the charged kick let go: SportControls): {@code power} 0 to 1, the way it looks (yaw
     * and pitch in degrees), {@code curl} -1 to 1 for the sidespin of a foot wrapped round the ball, {@code chip} for a
     * ball dug out from under. Struck in the direction looked, lifted by the look and the power; from too far, nothing.
     */
    public void playerKick(ServerPlayer p, double power, float yaw, float pitch, double curl, boolean chip) {
        if (p.distanceToSqr(this) > 4.5 * 4.5) return;
        power = Mth.clamp(power, 0.05, 1.0);
        Vec3 flat = Vec3.directionFromRotation(0.0F, yaw);
        double up = -Math.sin(Math.toRadians(pitch));                  // looking up is a lifted ball
        double speed = 0.18 + power * 1.32;
        // A tap stays on the turf; a driven ball gets under it a little (a firm strike leaves at seven degrees or so).
        double lift = Mth.clamp(up * speed * 0.9 + (chip ? 0.35 * speed : speed * 0.12), 0.0, 1.2);
        double h = Math.sqrt(Math.max(0.0, speed * speed - lift * lift));
        Vec3 v = new Vec3(flat.x * h, lift, flat.z * h);
        // The spin: a chip's backspin, a driven ball's topspin, and the curler's sidespin about the upright.
        double r = spec().radius;
        double over = chip ? -1.8 : lift < 0.1 ? h / r : 0.4;
        Vec3 spinTo = new Vec3(flat.z * over, curl * 2.6 * power, -flat.x * over);
        kick(v, spinTo, p);
        p.swing(InteractionHand.MAIN_HAND, true);
        PlayerSport.moved(p, power > 0.7 ? FolkAction.Act.KICK : FolkAction.Act.KICK, 14);
        Kickabout.playerKicked((ServerLevel) level(), this, p);
        Football.playerTouched((ServerLevel) level(), this, p);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (player.isSecondaryUseActive()) {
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
        // A tap: a short pass the way the player faces.
        if (player instanceof ServerPlayer sp) playerKick(sp, 0.12, sp.getYRot(), 10.0F, 0.0, false);
        return InteractionResult.CONSUME;
    }
}
