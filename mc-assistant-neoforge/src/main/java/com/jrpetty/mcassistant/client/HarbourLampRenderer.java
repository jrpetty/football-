package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.block.HarbourLampBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

/**
 * [harbour] The lighthouse lens's beam: two shafts of light turning once in eight seconds from dusk to dawn, widening out
 * over the water and fading toward their ends, and a glow round the lamp.
 */
public class HarbourLampRenderer implements BlockEntityRenderer<HarbourLampBlockEntity> {

    static final float LENGTH = 56F;

    public HarbourLampRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(HarbourLampBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null || !HarbourLampBlockEntity.shining(be.getLevel())) return;
        float t = (be.getLevel().getGameTime() % 160L + partial) / 160F * 360F;
        VertexConsumer vc = buffers.getBuffer(RenderType.lightning());
        pose.pushPose();
        pose.translate(0.5, 0.55, 0.5);
        for (int k = 0; k < 2; k++) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(t + k * 180F));
            pose.mulPose(Axis.ZP.rotationDegrees(-3F));
            Matrix4f m = pose.last().pose();
            beam(vc, m);
            pose.popPose();
        }
        pose.popPose();
    }

    /** A shaft along +x: a narrow mouth at the lens, wide and faint at its far end, as four faces. */
    private static void beam(VertexConsumer vc, Matrix4f m) {
        float r0 = 0.18F, r1 = 3.2F, L = LENGTH;
        int a0 = 150, a1 = 0;
        float[][] mouth = { { 0, r0, r0 }, { 0, -r0, r0 }, { 0, -r0, -r0 }, { 0, r0, -r0 } };
        float[][] end = { { L, r1, r1 }, { L, -r1, r1 }, { L, -r1, -r1 }, { L, r1, -r1 } };
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            v(vc, m, mouth[i], a0);
            v(vc, m, end[i], a1);
            v(vc, m, end[j], a1);
            v(vc, m, mouth[j], a0);
            v(vc, m, mouth[j], a0);
            v(vc, m, end[j], a1);
            v(vc, m, end[i], a1);
            v(vc, m, mouth[i], a0);
        }
    }

    private static void v(VertexConsumer vc, Matrix4f m, float[] p, int alpha) {
        vc.addVertex(m, p[0], p[1], p[2]).setColor(255, 236, 170, alpha);
    }

    @Override
    public boolean shouldRenderOffScreen(HarbourLampBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 256;
    }

    @Override
    public AABB getRenderBoundingBox(HarbourLampBlockEntity be) {
        return AABB.INFINITE;
    }
}
