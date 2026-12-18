package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.GolfHoleBlock;
import com.jrpetty.mcassistant.item.SportsItems;
import com.jrpetty.mcassistant.sport.Aim;
import com.jrpetty.mcassistant.sport.BallPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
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
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * [sports6] A golf ball: small, hard and quick (BallPhysics.GOLF), flown by its spin (a drive's backspin holds it up; a
 * fade or a draw bends it), carried by the wind out under the sky, checked by a green, buried in a bunker, lost in water.
 * Struck with a club (item/GolfClubItem): hold the use key with a club in hand looking at your ball, and let go (a power
 * bar: SportControls); the club's loft and its speed do the rest. On the green the putter rolls it, and the lie of the green
 * breaks it. A ball that comes to rest in a cup (GolfHoleBlock) is holed (entity/Golf: the strokes counted).
 *
 * <p>It is its golfer's: only its golfer strikes it, and a folk's round keeps to its own.
 */
public class GolfBallEntity extends SportBall {

    /** Whose ball it is (a player, a folk), or null for anyone's. */
    @Nullable private UUID golfer;
    /** Where it lay before its last stroke (a ball lost in water is dropped back by it). */
    @Nullable private Vec3 lastLie;
    private boolean holedSaid, lostSaid;

    public GolfBallEntity(EntityType<? extends GolfBallEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public BallPhysics.Ball spec() {
        return BallPhysics.GOLF;
    }

    @Override
    protected ItemStack defaultItem() {
        return new ItemStack(SportsItems.GOLF_BALL.get());
    }

    @Nullable
    public static GolfBallEntity setDown(ServerLevel level, double x, double y, double z, ItemStack stack, @Nullable UUID golfer, @Nullable UUID town) {
        GolfBallEntity ball = SportsItems.GOLF_BALL_ENTITY.get().create(level);
        if (ball == null) return null;
        ball.moveTo(x, y, z, 0.0F, 0.0F);
        ball.setItem(stack.isEmpty() ? new ItemStack(SportsItems.GOLF_BALL.get()) : stack.copyWithCount(1));
        ball.golfer = golfer;
        ball.town = town;
        ball.heldAt = level.getGameTime();
        return level.addFreshEntity(ball) ? ball : null;
    }

    @Nullable
    public UUID golfer() {
        return golfer;
    }

    public void setGolfer(@Nullable UUID golfer) {
        this.golfer = golfer;
    }

    @Nullable
    public Vec3 lastLie() {
        return lastLie;
    }

    /** Struck with this club at this power toward this heading (radians: 0 along +x toward +z), a little curl on it. */
    public void struck(Aim.Club club, double power, double heading, double curl, @Nullable Entity by) {
        lastLie = position();
        BallPhysics.State s = new BallPhysics.State();
        Aim.strike(s, club, power, heading, curl);
        holedSaid = false;
        lostSaid = false;
        strike(new Vec3(s.vx, s.vy, s.vz), new Vec3(s.wx, s.wy, s.wz), by);
        if (level() instanceof ServerLevel server) {
            server.playSound(null, getX(), getY(), getZ(), club == Aim.Club.PUTTER ? SoundEvents.WOODEN_BUTTON_CLICK_ON : SoundEvents.ARROW_HIT_PLAYER,
                SoundSource.PLAYERS, club == Aim.Club.PUTTER ? 0.5F : 0.9F, club == Aim.Club.DRIVER ? 1.6F : 1.9F);
            if (club != Aim.Club.PUTTER && st.under != BallPhysics.Surface.GREEN) {
                server.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK,
                    level().getBlockState(blockPosition().below())), getX(), getY() + 0.05, getZ(), 5, 0.1, 0.02, 0.1, 0.05);
            }
        }
    }

    /** A player's swing (the charged release, or a quick click): its own ball, within reach, the club it holds. */
    public void playerSwing(ServerPlayer p, Aim.Club club, double power, float yaw, double curl) {
        if (golfer != null && !golfer.equals(p.getUUID())) {
            p.displayClientMessage(Component.literal("That's somebody else's ball."), true);
            return;
        }
        if (p.distanceToSqr(this) > 3.2 * 3.2 || !resting()) return;
        golfer = p.getUUID();
        double heading = Math.toRadians(yaw + 90.0F);           // the game's yaw: 0 looks along +z
        struck(club, Mth.clamp(power, 0.02, 1.0), heading, curl, p);
        p.swing(InteractionHand.MAIN_HAND, true);
        PlayerSport.moved(p, club == Aim.Club.PUTTER ? FolkAction.Act.PUTT : FolkAction.Act.GOLF_SWING, club == Aim.Club.PUTTER ? 16 : 26);
        Golf.playerStroke((ServerLevel) level(), this, p, club);
    }

    @Override
    @Nullable
    protected SoundEvent bounceSound(BallPhysics.Surface s, double speed) {
        if (speed < 0.08) return null;
        return switch (s) {
            case SAND -> SoundEvents.SAND_STEP;
            case WOOD, STONE, COURT, METAL -> SoundEvents.STONE_HIT;
            default -> SoundEvents.GRASS_STEP;
        };
    }

    @Override
    protected void afterStep(ServerLevel level) {
        BlockPos at = BlockPos.containing(getX(), getY() + 0.02, getZ());
        for (BlockPos p : new BlockPos[]{ at, at.below() }) {
            if (level.getBlockState(p).getBlock() instanceof GolfHoleBlock && GolfHoleBlock.inCup(p, centre(), spec().radius)) {
                if (!holedSaid && getDeltaMovement().length() < 0.2) {
                    holedSaid = true;
                    level.playSound(null, getX(), getY(), getZ(), SoundEvents.DECORATED_POT_INSERT, SoundSource.NEUTRAL, 1.0F, 1.3F);
                    level.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + 0.3, getZ(), 6, 0.2, 0.1, 0.2, 0.0);
                    Golf.holed(level, this, p);
                }
                return;
            }
        }
        if (ev.water && !lostSaid && getY() < at.getY() + 0.6) {
            lostSaid = true;
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, 0.6F, 1.6F);
            Golf.inWater(level, this);
        }
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        ItemStack held = player.getItemInHand(hand);
        if (held.getItem() instanceof com.jrpetty.mcassistant.item.GolfClubItem club && player instanceof ServerPlayer sp) {
            playerSwing(sp, club.club(), club.club() == Aim.Club.PUTTER ? 0.3 : 0.6, sp.getYRot(), 0.0);
            return InteractionResult.CONSUME;
        }
        if (player.isSecondaryUseActive()) {
            if (golfer != null && !golfer.equals(player.getUUID()) || town != null && level().getGameTime() - heldAt < 200L) {
                player.displayClientMessage(Component.literal("That's somebody's ball, in play."), true);
                return InteractionResult.CONSUME;
            }
            ItemStack s = getItem().copy();
            if (!player.getInventory().add(s)) spawnAtLocation(s);
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.4F, 1.4F);
            discard();
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        golfer = tag.hasUUID("Golfer") ? tag.getUUID("Golfer") : null;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (golfer != null) tag.putUUID("Golfer", golfer);
    }
}
