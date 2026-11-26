package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.block.CargoCraneBlock;
import com.jrpetty.mcassistant.block.CargoCraneBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * [harbour] The cargo crane at work: a timber post on its footing, a slewing head with a counterweight box, a luffing jib of
 * squared spruce, its tackle, and the hook. A lift goes: slew round over the hold, lower away, take the strain, hoist the
 * cargo net (a cask lashed in a net) clear, slew across, lower it onto the wharf, and up again empty; the jib luffs in and out
 * as the load's reach changes. Idle, the jib rests where it last set a load down, the hook hanging.
 */
public class CargoCraneRenderer implements BlockEntityRenderer<CargoCraneBlockEntity> {

    static final float POST = 3.6F, JIB = 7.5F;

    public CargoCraneRenderer(BlockEntityRendererProvider.Context ctx) {}

    private static float ease(float x) {
        x = Mth.clamp(x, 0F, 1F);
        return x * x * (3 - 2 * x);
    }

    private static float span(float f, float a, float b) {
        return ease((f - a) / (b - a));
    }

    private static float angle(float[] p) {
        return (float) Math.toDegrees(Math.atan2(p[2], p[0]));
    }

    private static float reach(float[] p) {
        return Mth.clamp((float) Math.sqrt(p[0] * p[0] + p[2] * p[2]), 2.0F, JIB * 0.93F);
    }

    @Override
    public void render(CargoCraneBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null) return;
        BlockRenderDispatcher br = Minecraft.getInstance().getBlockRenderer();
        long now = be.getLevel().getGameTime();
        float f = Mth.clamp((now - be.start() + partial) / (float) be.ticks(), 0F, 1.01F);
        boolean lifting = f < 1F;
        float[] from = be.from(), to = be.to(), rest = be.rest();
        if (!lifting) {
            from = rest;
            to = rest;
        }
        // Where the jib points, how far out, and the hook's height over the crane's block.
        float aRest = angle(rest), aFrom = angle(from), aTo = angle(to);
        float yaw, r, hook;
        boolean load;
        float top = POST + 0.5F;
        if (!lifting) {
            yaw = aRest;
            r = reach(rest);
            hook = top - 2.5F;
            load = false;
        } else if (f < 0.15F) {
            float k = span(f, 0F, 0.15F);
            yaw = aRest + Mth.wrapDegrees(aFrom - aRest) * k;
            r = Mth.lerp(k, reach(rest), reach(from));
            hook = top - 2.5F;
            load = false;
        } else if (f < 0.30F) {
            yaw = aFrom;
            r = reach(from);
            hook = Mth.lerp(span(f, 0.15F, 0.30F), top - 2.5F, from[1] + 1.4F);
            load = false;
        } else if (f < 0.42F) {
            yaw = aFrom;
            r = reach(from);
            hook = Mth.lerp(span(f, 0.30F, 0.42F), from[1] + 1.4F, top - 2.0F);
            load = true;
        } else if (f < 0.70F) {
            float k = span(f, 0.42F, 0.70F);
            yaw = aFrom + Mth.wrapDegrees(aTo - aFrom) * k;
            r = Mth.lerp(k, reach(from), reach(to));
            hook = top - 2.0F + Mth.sin(k * (float) Math.PI) * 0.4F;
            load = true;
        } else if (f < 0.85F) {
            yaw = aTo;
            r = reach(to);
            hook = Mth.lerp(span(f, 0.70F, 0.85F), top - 2.0F, to[1] + 1.4F);
            load = true;
        } else {
            yaw = aTo;
            r = reach(to);
            hook = Mth.lerp(span(f, 0.85F, 1.0F), to[1] + 1.4F, top - 2.5F);
            load = false;
        }
        float elev = (float) Math.acos(Mth.clamp(r / JIB, 0F, 1F));
        float tipH = top - 1F + Mth.sin(elev) * JIB;
        int lit = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().above(2));
        BlockState post = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState();
        BlockState beam = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
        pose.pushPose();
        pose.translate(0.5, 1.0, 0.5);
        // The post.
        box(br, pose, buffers, post, -0.22F, 0F, -0.22F, 0.44F, POST - 0.5F, 0.44F, lit);
        // The slewing head: a turntable, the counterweight box and the jib's heel.
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        box(br, pose, buffers, Blocks.DARK_OAK_PLANKS.defaultBlockState(), -0.5F, POST - 0.5F, -0.5F, 1.0F, 0.25F, 1.0F, lit);
        box(br, pose, buffers, Blocks.STONE_BRICKS.defaultBlockState(), -1.45F, POST - 0.25F, -0.45F, 0.9F, 0.8F, 0.9F, lit);
        box(br, pose, buffers, beam, -1.5F, POST - 0.35F, -0.12F, 2.0F, 0.2F, 0.24F, lit);
        // The jib, luffed to its reach.
        pose.pushPose();
        pose.translate(0.3F, top - 1F, 0F);
        pose.mulPose(Axis.ZP.rotationDegrees((float) Math.toDegrees(elev)));
        box(br, pose, buffers, beam, 0F, -0.13F, -0.13F, JIB, 0.26F, 0.26F, lit);
        box(br, pose, buffers, beam, JIB - 0.25F, -0.2F, -0.2F, 0.35F, 0.4F, 0.4F, lit);
        pose.popPose();
        // The tackle: the luffing line from the head's mast to the jib's end, and the fall down to the hook.
        TextureAtlasSprite rope = RopeDraw.sprite(RopeDraw.ROPE);
        VertexConsumer vc = buffers.getBuffer(Sheets.cutoutBlockSheet());
        float tipX = 0.3F + r;
        RopeDraw.rope(pose.last(), vc, rope, -1.0F, POST + 0.6F, 0F, tipX, tipH - 0.6F, 0F, 0.05F, 0.01F, lit);
        RopeDraw.segment(pose.last(), vc, rope, tipX, tipH - 0.75F, 0F, tipX, hook + 0.4F, 0F, 0.05F, lit);
        box(br, pose, buffers, Blocks.IRON_BLOCK.defaultBlockState(), tipX - 0.09F, hook + 0.2F, -0.09F, 0.18F, 0.25F, 0.18F, lit);
        if (load) {
            // The cargo net: a cask in a net slung from the hook.
            float ly = hook - 1.0F;
            box(br, pose, buffers, Blocks.BARREL.defaultBlockState(), tipX - 0.38F, ly, -0.38F, 0.76F, 0.8F, 0.76F, lit);
            for (int c = 0; c < 4; c++) {
                float cx = tipX + (c < 2 ? -0.4F : 0.4F), cz = (c % 2 == 0 ? -0.4F : 0.4F);
                RopeDraw.segment(pose.last(), vc, rope, tipX, hook + 0.2F, 0F, cx, ly + 0.8F, cz, 0.035F, lit);
                RopeDraw.segment(pose.last(), vc, rope, cx, ly + 0.8F, cz, cx, ly - 0.02F, cz, 0.03F, lit);
            }
        }
        pose.popPose();
        pose.popPose();
    }

    private static void box(BlockRenderDispatcher br, PoseStack pose, MultiBufferSource buffers, BlockState st, float x, float y, float z,
                            float w, float h, float d, int light) {
        pose.pushPose();
        pose.translate(x, y, z);
        pose.scale(w, h, d);
        br.renderSingleBlock(st, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(CargoCraneBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }

    @Override
    public AABB getRenderBoundingBox(CargoCraneBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(10, 12, 10);
    }

    @SuppressWarnings("unused")
    private static Direction facing(CargoCraneBlockEntity be) {
        return be.getBlockState().getValue(CargoCraneBlock.FACING);
    }
}
