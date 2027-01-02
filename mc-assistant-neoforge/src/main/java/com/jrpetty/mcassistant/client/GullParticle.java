package com.jrpetty.mcassistant.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/**
 * [harbour] A gull wheeling over the harbour: it circles a while on stiff wings, beating now and then, drifting with the
 * wind (or keeping pace with a ship it follows), and goes off out to sea.
 */
public class GullParticle extends TextureSheetParticle {

    private final SpriteSet sprites;
    private final double cx, cz, radius;
    private float angle;
    private final float turn;

    protected GullParticle(ClientLevel level, double x, double y, double z, double vx, double vz, SpriteSet sprites) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.cx = x;
        this.cz = z;
        this.radius = 3 + random.nextDouble() * 6;
        this.angle = random.nextFloat() * Mth.TWO_PI;
        this.turn = (random.nextBoolean() ? 1 : -1) * (0.025F + random.nextFloat() * 0.025F);
        this.lifetime = 300 + random.nextInt(400);
        this.quadSize = 0.45F + random.nextFloat() * 0.2F;
        this.gravity = 0;
        this.hasPhysics = false;
        this.xd = vx;
        this.zd = vz;
        setSpriteFromAge(sprites);
        setSprite(sprites.get(0, 1));
    }

    private double driftX, driftZ;

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime) {
            remove();
            return;
        }
        angle += turn;
        driftX += xd;
        driftZ += zd;
        double leave = Math.max(0, age - lifetime + 80) * 0.15;
        double nx = cx + driftX + Math.cos(angle) * (radius + leave), nz = cz + driftZ + Math.sin(angle) * (radius + leave);
        double ny = y + Mth.sin(age * 0.05F) * 0.02 + (leave > 0 ? 0.05 : 0);
        setPos(nx, ny, nz);
        boolean beat = (age / 6) % 7 < 2;
        setSprite(sprites.get(beat && (age / 3) % 2 == 0 ? 1 : 0, 1));
        alpha = age > lifetime - 20 ? (lifetime - age) / 20F : 1F;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            return new GullParticle(level, x, y, z, vx, vz, sprites);
        }
    }
}
