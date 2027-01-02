package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.SportBall;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * [sports6] A basketball or a golf ball in the world: the football's rounded ball (FootballRenderer's model, three boxes
 * through one another) at the ball's own size, in its own leather or its dimpled white, turned by its spin (SportBall),
 * and a held ball drawn where its holder's hand has it this frame (a dribble's bounce smooth between ticks).
 */
public class BallRenderer<T extends SportBall> extends EntityRenderer<T> {

    public static final ModelLayerLocation BASKETBALL = new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "basketball"), "main");
    public static final ModelLayerLocation GOLF = new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "golf_ball"), "main");

    private final ModelPart ball;
    private final ResourceLocation texture;
    private final float scale;

    public BallRenderer(EntityRendererProvider.Context ctx, ModelLayerLocation layer, String texture, float diameter, float shadow) {
        super(ctx);
        this.ball = ctx.bakeLayer(layer).getChild("ball");
        this.texture = ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "textures/entity/" + texture + ".png");
        this.scale = diameter / 0.625F;
        this.shadowRadius = shadow;
        this.shadowStrength = 0.7F;
    }

    @Override
    public void render(T e, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        float r = (float) e.spec().radius;
        Entity holder = e.holder();
        if (holder != null) {
            Vec3 at = e.carried(holder, partialTick);
            double x = Mth.lerp(partialTick, e.xOld, e.getX()), y = Mth.lerp(partialTick, e.yOld, e.getY()), z = Mth.lerp(partialTick, e.zOld, e.getZ());
            pose.translate(at.x - x, at.y - r - y, at.z - z);
        }
        pose.translate(0.0F, r, 0.0F);
        Quaternionf q = new Quaternionf();
        e.spinO.slerp(e.spin, partialTick, q);
        pose.mulPose(q);
        pose.scale(scale, scale, scale);
        ball.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(texture)), light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        super.render(e, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(T e) {
        return texture;
    }
}
