package com.jrpetty.mcassistant.entity.siege;

import com.jrpetty.mcassistant.net.SiegeNetwork;
import com.jrpetty.mcassistant.village.SiegeSpec;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [siege] Where a shot comes down: what it breaks, whom it strikes, and how it looks and sounds.
 *
 * <ul>
 * <li><b>Blocks.</b> Every block within the shot's radius (its kind's, a mangonel's a little less, never past the server's
 *     cap) takes the strike, full at the heart and falling away to nothing at the edge (SiegeSpec.strike), against what
 *     it can take (SiegeDamage.health): wood gives at once, dressed stone cracks and then gives after a few shots, a gate
 *     holds for a good many, obsidian and bedrock not at all. Only where the engine's side may strike (SiegeEngines.forbid:
 *     the server's switch, the world's spawn, a town's ground only by a side at war with it).</li>
 * <li><b>Bodies.</b> Everybody within the radius and a little more is struck and thrown back from it, the harder the
 *     nearer; a body hit square by the shot itself, harder still.</li>
 * <li><b>Fire.</b> A fire pot's oil catches on whatever will burn round where it breaks, and sets alight those near.</li>
 * <li><b>Seen and heard.</b> A burst of the very blocks it struck, flying; a plume of dust (or the powder's smoke and
 *     flash); chunks of the broken blocks thrown up to fall again (falling blocks that leave nothing where they land); the
 *     crash or the boom, loud to a long way off; and for every player near, the ground's shake and, from further off, the
 *     sound arriving late, as sound does (SiegeClient).</li>
 * </ul>
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = com.jrpetty.mcassistant.McAssistantMod.MODID)
public final class SiegeImpact {

    private SiegeImpact() {}

    /** What one shot did, for whoever listens (war-battle's books): where, by whose engine, what it broke and struck. */
    public record Impact(BlockPos at, Ammo ammo, Engine engine, @Nullable UUID town, @Nullable UUID player, @Nullable UUID engineId,
                         int broken, int cracked, int struck, @Nullable String refused) {}

    /** The players told of an impact (for the shake and the echo) within this far. */
    static final double TELL = 256.0;

    /** The radius of this shot's hole. */
    static double radius(Engine e, Ammo a) {
        double r = a.radius * (e == Engine.MANGONEL ? 0.85 : 1.0);
        return Math.min(r, SiegeConfig.maxRadius());
    }

    /** The shot comes down here (on this block, if a block). */
    static void land(ServerLevel level, SiegeShot shot, Vec3 at, @Nullable BlockHitResult hit, Vec3 velocity) {
        Ammo ammo = shot.ammo();
        Engine eng = shot.engine;
        BlockPos centre = hit != null ? hit.getBlockPos() : BlockPos.containing(at);
        BlockState face = level.getBlockState(centre);
        if (face.isAir()) face = level.getBlockState(centre.below());
        double power = ammo.power * eng.impact;
        double radius = radius(eng, ammo);
        String refused = SiegeEngines.forbid(level, centre, shot.town, shot.player);
        int broken = 0, cracked = 0;
        List<BlockPos> gone = new ArrayList<>();
        if (refused == null) {
            int r = (int) Math.ceil(radius);
            // Whole blocks round the point it struck, nearest first; the strike reckoned from the point itself.
            for (BlockPos p : BlockPos.betweenClosed(centre.offset(-r, -r, -r), centre.offset(r, r, r))) {
                double d = Math.sqrt(p.distToCenterSqr(at));
                double hurt = SiegeSpec.strike(power, radius, d);
                if (hurt <= 0) continue;
                BlockState st = level.getBlockState(p);
                if (st.isAir()) continue;
                // Beyond the first block in, the shot's force is spent on what is in front: a wall's far face is spared a little.
                if (SiegeDamage.strike(level, p.immutable(), hurt)) gone.add(p.immutable());
                else if (SiegeDamage.taken(level, p) > 0) cracked++;
            }
            // The stretch of wall it struck wears as a whole, and may give way (WallSections).
            WallSections.hit(level, centre, at, velocity, ammo, eng, shot.town, gone);
            broken = shatter(level, gone, at, velocity);
            broken += collapse(level, gone);
        }
        if (ammo.fire) ignite(level, centre, at, refused == null);
        int struck = bodies(level, shot, at, radius, power);
        effects(level, shot, at, centre, face, gone.size(), velocity);
        SiegeEngines.impacted(level, new Impact(centre, ammo, eng, shot.town, shot.player, shot.engineId, broken, cracked, struck, refused));
    }

    /** The blocks that gave: broken, some flung up as chunks to fall again, a share dropping as items. */
    static int shatter(ServerLevel level, List<BlockPos> gone, Vec3 at, Vec3 velocity) {
        int debris = SiegeConfig.debris(), n = 0;
        double drops = SiegeConfig.drops();
        var rnd = level.random;
        // The flung ones first: the uppermost and the nearest the face (a wall's top course goes over).
        gone.sort((a, b) -> Double.compare(b.getY() - Math.sqrt(b.distToCenterSqr(at)) * 0.3, a.getY() - Math.sqrt(a.distToCenterSqr(at)) * 0.3));
        for (BlockPos p : gone) {
            BlockState st = level.getBlockState(p);
            if (st.isAir()) continue;
            n++;
            if (debris > 0 && st.isSolidRender(level, p) && !st.hasBlockEntity()) {
                debris--;
                FallingBlockEntity chunk = FallingBlockEntity.fall(level, p, st);
                chunk.disableDrop();
                chunk.dropItem = false;
                Vec3 out = Vec3.atCenterOf(p).subtract(at).normalize();
                double kick = 0.35 + rnd.nextDouble() * 0.35;
                chunk.setDeltaMovement(out.x * kick + velocity.x * 0.08 + rnd.nextGaussian() * 0.08, 0.35 + rnd.nextDouble() * 0.45,
                    out.z * kick + velocity.z * 0.08 + rnd.nextGaussian() * 0.08);
                chunk.hurtMarked = true;
                continue;
            }
            level.destroyBlock(p, rnd.nextDouble() < drops);
        }
        return n;
    }

    /** The most blocks that come down over a hole at once (the course above it, toppling into the breach). */
    static final int COLLAPSE_MOST = 14;

    /**
     * What stood on the blocks that gave and now stands on nothing comes down: up a column from each hole, the blocks left
     * hanging fall (real falling blocks, that land as rubble at the foot of the breach), as a wall's upper courses do when
     * the stone under them is knocked out. Never what cannot be broken (obsidian, bedrock).
     */
    static int collapse(ServerLevel level, List<BlockPos> gone) {
        int n = 0;
        for (BlockPos hole : gone) {
            for (int up = 1; up <= 6 && n < COLLAPSE_MOST; up++) {
                BlockPos q = hole.above(up);
                BlockState st = level.getBlockState(q);
                if (st.isAir() || !level.getBlockState(q.below()).isAir()) break;
                if (Double.isInfinite(SiegeDamage.health(level, q, st)) || st.hasBlockEntity() || !st.isSolidRender(level, q)) break;
                // Held up from the side by its neighbours on both hands? A wall's course is tied in: it stands.
                int held = 0;
                for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                    if (level.getBlockState(q.relative(d)).isSolidRender(level, q.relative(d))) held++;
                }
                if (held >= 3 && level.random.nextInt(3) != 0) break;
                FallingBlockEntity f = FallingBlockEntity.fall(level, q, st);
                f.dropItem = false;
                SiegeDamage.forget(level, q);
                n++;
            }
        }
        return n;
    }

    /** A fire pot's oil, alight: fire on whatever will burn round it, if it may burn here; and smoke whether or no. */
    static void ignite(ServerLevel level, BlockPos centre, Vec3 at, boolean mayBurn) {
        var rnd = level.random;
        if (mayBurn) {
            for (BlockPos p : BlockPos.betweenClosed(centre.offset(-3, -2, -3), centre.offset(3, 2, 3))) {
                if (p.distToCenterSqr(at) > 10.5 || rnd.nextInt(3) == 0) continue;
                if (!level.getBlockState(p).isAir()) continue;
                BlockState below = level.getBlockState(p.below());
                boolean burns = below.isFlammable(level, p.below(), Direction.UP) || below.isFaceSturdy(level, p.below(), Direction.UP) && rnd.nextInt(3) == 0;
                if (!burns) {
                    for (Direction d : Direction.Plane.HORIZONTAL) if (level.getBlockState(p.relative(d)).isFlammable(level, p.relative(d), d.getOpposite())) burns = true;
                }
                if (burns) level.setBlock(p.immutable(), BaseFireBlock.getState(level, p), 11);
            }
        }
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(3.0))) e.igniteForSeconds(6);
        for (SiegeEngineEntity e : level.getEntitiesOfClass(SiegeEngineEntity.class, new AABB(at, at).inflate(3.0))) {
            e.igniteForSeconds(8);
        }
        burst(level, ParticleTypes.FLAME, at.x, at.y + 0.5, at.z, 60, 1.4, 0.6, 1.4, 0.08);
        burst(level, ParticleTypes.LAVA, at.x, at.y + 0.5, at.z, 18, 1.0, 0.5, 1.0, 0.0);
    }

    /** Everybody near the strike: struck and thrown back, the harder the nearer. */
    static int bodies(ServerLevel level, SiegeShot shot, Vec3 at, double radius, double power) {
        double reach = radius + 1.5;
        int n = 0;
        DamageSource src = level.damageSources().explosion(shot, shot.getOwner());
        for (Entity e : level.getEntities(shot, new AABB(at, at).inflate(reach))) {
            if (shot.struck.contains(e.getId()) || e instanceof SiegeShot || e.isSpectator()) continue;
            double d = e.position().add(0, e.getBbHeight() * 0.5, 0).distanceTo(at);
            if (d > reach) continue;
            double f = 1.0 - d / reach;
            if (e instanceof LivingEntity || e instanceof SiegeEngineEntity) {
                float harm = (float) (shot.ammo().harm * f * (shot.ammo() == Ammo.BOLT ? 0.3 : 1.0));
                if (harm > 0.5F && e.hurt(src, harm)) n++;
                Vec3 push = e.position().subtract(at).normalize().scale(0.9 * f * Math.max(0.4, power / 10.0));
                if (!(e instanceof SiegeEngineEntity)) {
                    e.push(push.x, 0.25 + 0.4 * f, push.z);
                    e.hurtMarked = true;
                }
            }
        }
        return n;
    }

    /** Struck square in flight. */
    static void body(ServerLevel level, SiegeShot shot, Entity e, Vec3 velocity) {
        double speed = velocity.length();
        float harm = (float) (shot.ammo().harm * Math.min(1.5, 0.5 + speed / 3.0));
        DamageSource src = shot.getOwner() == null ? level.damageSources().thrown(shot, null) : level.damageSources().thrown(shot, shot.getOwner());
        if (shot.ammo() == Ammo.BOLT && shot.getOwner() == null) src = level.damageSources().generic();
        e.hurt(src, harm);
        if (!(e instanceof SiegeEngineEntity)) {
            Vec3 push = velocity.normalize().scale(0.6 + speed * 0.25);
            e.push(push.x, 0.2, push.z);
            e.hurtMarked = true;
        }
        if (shot.ammo().fire) e.igniteForSeconds(8);
        level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, e.getX(), e.getY(0.6), e.getZ(), 6, 0.2, 0.2, 0.2, 0.2);
    }

    // ------------------------------------------------------------------ seen and heard

    static void effects(ServerLevel level, SiegeShot shot, Vec3 at, BlockPos centre, BlockState face, int gone, Vec3 velocity) {
        Ammo ammo = shot.ammo();
        double x = at.x, y = at.y, z = at.z;
        BlockState shown = face.isAir() ? Blocks.DIRT.defaultBlockState() : face;
        float weight = ammo == Ammo.CANNONBALL ? 1.2F : ammo == Ammo.STONE ? (shot.engine == Engine.MANGONEL ? 0.7F : 1.0F) : ammo == Ammo.BOLT ? 0.25F : 0.5F;
        // The very blocks it struck, flying out in a burst.
        burst(level, new BlockParticleOption(ParticleTypes.BLOCK, shown), x, y + 0.3, z, (int) (160 * weight) + gone * 12, 1.0, 0.8, 1.0, 0.6);
        if (ammo != Ammo.BOLT) {
            // The dust plume: a puff out of the impact, then a cloud that rises and hangs, and grit sifting down after.
            burst(level, ParticleTypes.EXPLOSION, x, y + 0.6, z, (int) (5 * weight) + 1, 0.9 * weight, 0.7 * weight, 0.9 * weight, 0);
            burst(level, new BlockParticleOption(ParticleTypes.DUST_PILLAR, shown), x, y + 0.2, z, (int) (90 * weight), 1.4, 0.4, 1.4, 0.35);
            burst(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, x, y + 0.8, z, (int) (60 * weight), 1.6, 1.0, 1.6, 0.03);
            burst(level, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, x, y + 0.5, z, (int) (8 * weight) + 1, 1.0, 0.5, 1.0, 0.01);
            burst(level, ParticleTypes.WHITE_ASH, x, y + 1.5, z, (int) (80 * weight), 2.5, 1.5, 2.5, 0.02);
            burst(level, ParticleTypes.POOF, x, y + 0.5, z, (int) (70 * weight), 1.1, 0.8, 1.1, 0.22);
            burst(level, new BlockParticleOption(ParticleTypes.FALLING_DUST, shown), x, y + 2.5, z, (int) (60 * weight), 2.0, 1.6, 2.0, 0.0);
            burst(level, ParticleTypes.CLOUD, x, y + 0.8, z, (int) (40 * weight), 1.2, 0.8, 1.2, 0.12);
            chips(level, at(x, y, z), shown, velocity, ammo == Ammo.FIRE_POT ? 1 : (int) Math.round(2 + 2 * weight));
            linger(level, x, y, z, shown, weight);
        }
        if (ammo == Ammo.CANNONBALL) {
            burst(level, ParticleTypes.EXPLOSION_EMITTER, x, y, z, 1, 0, 0, 0, 0);
            burst(level, ParticleTypes.LARGE_SMOKE, x, y + 0.5, z, 50, 1.2, 1.0, 1.2, 0.06);
            burst(level, ParticleTypes.LAVA, x, y + 0.3, z, 8, 0.5, 0.3, 0.5, 0.0);
        }
        // The crash (or the boom), loud a long way off; then the rubble settling.
        SoundEvent crash = switch (ammo) {
            case STONE -> SoundEvents.GENERIC_EXPLODE.value();
            case CANNONBALL -> SoundEvents.GENERIC_EXPLODE.value();
            case FIRE_POT -> SoundEvents.FIRECHARGE_USE;
            case BOLT -> SoundEvents.TRIDENT_HIT;
        };
        float pitch = ammo == Ammo.STONE ? 0.55F : ammo == Ammo.CANNONBALL ? 0.8F : 1.0F;
        level.playSound(null, x, y, z, crash, SoundSource.BLOCKS, 6.0F * weight + 1, pitch);
        if (ammo != Ammo.BOLT) {
            level.playSound(null, x, y, z, shown.getSoundType().getBreakSound(), SoundSource.BLOCKS, 3.0F, 0.6F);
            level.playSound(null, x, y, z, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 1.2F * weight, 0.5F);
        }
        if (ammo == Ammo.FIRE_POT) level.playSound(null, x, y, z, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 2.0F, 0.6F);
        if (gone > 2) level.playSound(null, x, y, z, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 3.0F, 0.5F);
        // Everybody near: the shake, and the late echo for those further off (SiegeClient).
        CompoundTag t = new CompoundTag();
        t.putString("op", "impact");
        t.putDouble("x", x);
        t.putDouble("y", y);
        t.putDouble("z", z);
        t.putFloat("w", weight);
        t.putInt("ammo", ammo.ordinal());
        t.putInt("shot", shot.getId());
        for (ServerPlayer p : level.players()) if (p.distanceToSqr(x, y, z) < TELL * TELL) SiegeNetwork.tell(p, t);
    }

    /** Dust still rising off an impact: where, of what, how heavy, and the ticks left. */
    record Dust(ServerLevel level, double x, double y, double z, BlockState st, float weight, int[] left) {}

    static final List<Dust> DUST = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** The dust of an impact hangs and drifts for a couple of seconds (puffs going up off the rubble, grit sifting down). */
    static void linger(ServerLevel level, double x, double y, double z, BlockState st, float weight) {
        if (DUST.size() < 24) DUST.add(new Dust(level, x, y, z, st, weight, new int[]{ 50 }));
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void onLevelTick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post e) {
        if (DUST.isEmpty() || !(e.getLevel() instanceof ServerLevel level) || level.getGameTime() % 3 != 0) return;
        for (Dust d : DUST) {
            if (d.level() != level) continue;
            if ((d.left()[0] -= 3) <= 0) {
                DUST.remove(d);
                continue;
            }
            float f = d.left()[0] / 50.0F;
            burst(level, ParticleTypes.CLOUD, d.x(), d.y() + 0.6 + (1 - f) * 1.5, d.z(), (int) (6 * d.weight() * f) + 1, 1.4, 0.6, 1.4, 0.02);
            burst(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, d.x(), d.y() + 0.4, d.z(), (int) (3 * d.weight()) + 1, 1.2, 0.3, 1.2, 0.015);
            burst(level, new BlockParticleOption(ParticleTypes.FALLING_DUST, d.st()), d.x(), d.y() + 2.5, d.z(), (int) (8 * d.weight()) + 1, 1.8, 1.0, 1.8, 0);
        }
    }

    static Vec3 at(double x, double y, double z) {
        return new Vec3(x, y, z);
    }

    /**
     * Chunks of what it struck knocked off and thrown back (short-lived falling blocks of the struck block's own kind, out
     * of the air in front of the face: nothing is taken from the wall for them, and they leave nothing where they land).
     */
    static void chips(ServerLevel level, Vec3 at, BlockState st, Vec3 velocity, int n) {
        if (n <= 0 || SiegeConfig.debris() <= 0 || !st.isSolidRender(level, BlockPos.containing(at)) && !st.canOcclude()) return;
        var rnd = level.random;
        Vec3 back = velocity.lengthSqr() < 1e-6 ? new Vec3(0, 1, 0) : velocity.normalize().scale(-1);
        for (int i = 0; i < Math.min(n, SiegeConfig.debris()); i++) {
            Vec3 p = at.add(back.scale(1.2 + rnd.nextDouble() * 0.6)).add(rnd.nextGaussian() * 0.6, 0.3 + rnd.nextDouble(), rnd.nextGaussian() * 0.6);
            BlockPos bp = BlockPos.containing(p);
            if (!level.getBlockState(bp).isAir()) continue;
            FallingBlockEntity chunk = FallingBlockEntity.fall(level, bp, st);
            chunk.disableDrop();
            chunk.dropItem = false;
            chunk.setDeltaMovement(back.x * (0.25 + rnd.nextDouble() * 0.35) + rnd.nextGaussian() * 0.12, 0.35 + rnd.nextDouble() * 0.4,
                back.z * (0.25 + rnd.nextDouble() * 0.35) + rnd.nextGaussian() * 0.12);
            chunk.hurtMarked = true;
        }
    }

    /** Particles everybody within half a thousand blocks sees (forced past the game's usual short reach). */
    static void burst(ServerLevel level, ParticleOptions o, double x, double y, double z, int n, double dx, double dy, double dz, double speed) {
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(x, y, z) < 512 * 512) level.sendParticles(p, o, true, x, y, z, n, dx, dy, dz, speed);
        }
    }

    /** As {@link #burst}, but only within so far (lesser things: a creak's dust, sparks at a fuse). */
    static void near(ServerLevel level, ParticleOptions o, double x, double y, double z, int n, double dx, double dy, double dz, double speed) {
        level.sendParticles(o, x, y, z, n, dx, dy, dz, speed);
    }

    static float clampVol(double v) {
        return (float) Mth.clamp(v, 0.1, 16.0);
    }

    /** Unused by the game: a block's id, for the tests' words. */
    static String name(Block b) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath();
    }
}
