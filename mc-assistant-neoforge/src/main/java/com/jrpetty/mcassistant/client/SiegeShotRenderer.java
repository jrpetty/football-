package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.client.SiegeCuboids.Tex;
import com.jrpetty.mcassistant.entity.siege.SiegeShot;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;

/**
 * [siege] A shot in flight, drawn its own size and tumbling: a dressed stone ball near a block across, an iron ball, a bolt
 * along its flight with its iron head and fletching, a clay fire pot glowing (its flame is the trail). Never culled for
 * being far or high (its renderer says so, and the shot keeps a generous box): a player can follow it from the engine, from
 * the wall it falls on or from the side, across the sky; the trail (SiegeShot.trail) is always shown, however far.
 */
public class SiegeShotRenderer extends EntityRenderer<SiegeShot> {

    public SiegeShotRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(SiegeShot e) {
        return InventoryMenu.BLOCK_ATLAS;
    }

    @Override
    public boolean shouldRender(SiegeShot e, Frustum f, double x, double y, double z) {
        return e.shouldRenderAtSqrDistance(e.distanceToSqr(x, y, z));
    }

    @Override
    protected int getBlockLightLevel(SiegeShot e, net.minecraft.core.BlockPos pos) {
        return e.ammo() == com.jrpetty.mcassistant.village.SiegeSpec.Ammo.FIRE_POT ? 15 : super.getBlockLightLevel(e, pos);
    }

    @Override
    public void render(SiegeShot e, float yaw, float pt, PoseStack ps, MultiBufferSource buffers, int light) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));
        float spin = e.spin(pt);
        ps.pushPose();
        ps.translate(0, 0.35, 0);
        switch (e.ammo()) {
            case STONE -> {
                ps.mulPose(Axis.YP.rotationDegrees(spin * 0.7F));
                ps.mulPose(Axis.XP.rotationDegrees(spin));
                SiegeCuboids.ball(ps, vc, SiegeCuboids.tex("minecraft:block/stone"), 0.4F, light);
                ps.pushPose();
                ps.scale(0.86F, 0.86F, 0.86F);
                ps.mulPose(Axis.ZP.rotationDegrees(30));
                SiegeCuboids.ball(ps, vc, SiegeCuboids.tex("minecraft:block/cobblestone"), 0.43F, light);
                ps.popPose();
            }
            case CANNONBALL -> {
                ps.mulPose(Axis.XP.rotationDegrees(spin));
                Tex iron = SiegeCuboids.tex("minecraft:block/anvil").tint(0x404046);
                SiegeCuboids.ball(ps, vc, iron, 0.22F, light);
                ps.mulPose(Axis.YP.rotationDegrees(45));
                SiegeCuboids.ball(ps, vc, iron, 0.22F, light);
            }
            case FIRE_POT -> {
                ps.mulPose(Axis.YP.rotationDegrees(spin * 0.5F));
                ps.mulPose(Axis.XP.rotationDegrees(spin * 0.8F));
                Tex clay = SiegeCuboids.tex("minecraft:block/terracotta");
                int glow = LightTexture.FULL_BRIGHT;
                SiegeCuboids.box(ps.last(), vc, clay, -0.22F, -0.24F, -0.22F, 0.22F, 0.2F, 0.22F, 1, glow);
                SiegeCuboids.box(ps.last(), vc, clay, -0.14F, 0.2F, -0.14F, 0.14F, 0.3F, 0.14F, 1, glow);
                SiegeCuboids.box(ps.last(), vc, SiegeCuboids.tex("minecraft:block/magma"), -0.1F, 0.3F, -0.1F, 0.1F, 0.34F, 0.1F, 1, glow);
                SiegeCuboids.box(ps.last(), vc, SiegeCuboids.tex("minecraft:block/white_wool").tint(0xC8B080), -0.23F, -0.02F, -0.23F, 0.23F, 0.04F, 0.23F, 1, glow);
            }
            case BOLT -> {
                ps.mulPose(Axis.YP.rotationDegrees(-Mth.lerp(pt, e.yRotO, e.getYRot())));
                ps.mulPose(Axis.XP.rotationDegrees(-Mth.lerp(pt, e.xRotO, e.getXRot())));
                Tex shaft = SiegeCuboids.tex("minecraft:block/stripped_oak_log", "minecraft:block/stripped_oak_log_top");
                Tex iron = SiegeCuboids.tex("minecraft:block/iron_block").tint(0xB0B0B4);
                Tex feather = SiegeCuboids.tex("minecraft:block/white_wool");
                SiegeCuboids.box(ps.last(), vc, shaft, -0.04F, -0.04F, -0.85F, 0.04F, 0.04F, 0.65F, 2, light);
                SiegeCuboids.box(ps.last(), vc, iron, -0.07F, -0.07F, 0.65F, 0.07F, 0.07F, 0.82F, 2, light);
                SiegeCuboids.box(ps.last(), vc, iron, -0.03F, -0.03F, 0.82F, 0.03F, 0.03F, 0.92F, 2, light);
                SiegeCuboids.box(ps.last(), vc, feather, -0.16F, -0.005F, -0.85F, 0.16F, 0.005F, -0.55F, 2, light);
                SiegeCuboids.box(ps.last(), vc, feather, -0.005F, -0.16F, -0.85F, 0.005F, 0.16F, -0.55F, 2, light);
            }
        }
        ps.popPose();
        super.render(e, yaw, pt, ps, buffers, light);
    }
}
