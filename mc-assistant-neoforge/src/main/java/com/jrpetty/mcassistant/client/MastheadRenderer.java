package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.block.MastheadBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** [harbour] A moored ship's standing rigging: the ropes kept at each masthead, drawn as rope, the shrouds with their ratlines. */
public class MastheadRenderer implements BlockEntityRenderer<MastheadBlockEntity> {

    public MastheadRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(MastheadBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        int[] r = be.ropes();
        if (r.length == 0 || be.isRemoved() || be.getLevel() == null) return;
        // Only a masthead that is really there, on a mast that is really there: a ship that has sailed leaves nothing hanging.
        BlockPos at = be.getBlockPos();
        if (!be.getLevel().getBlockState(at).is(com.jrpetty.mcassistant.item.HarbourItems.MASTHEAD.get())
            || be.getLevel().getBlockState(at.below()).isAir()) return;
        TextureAtlasSprite sp = RopeDraw.sprite(RopeDraw.ROPE);
        VertexConsumer vc = buffers.getBuffer(Sheets.cutoutBlockSheet());
        PoseStack.Pose p = pose.last();
        int lit = be.getLevel() == null ? light : LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().below(6));
        int n = r.length / MastheadBlockEntity.STRIDE;
        for (int i = 0; i < n; i++) {
            int o = i * MastheadBlockEntity.STRIDE;
            float x0 = r[o] / 100F, y0 = r[o + 1] / 100F, z0 = r[o + 2] / 100F, x1 = r[o + 3] / 100F, y1 = r[o + 4] / 100F, z1 = r[o + 5] / 100F;
            if (!be.made(i)) continue;                                     // an end made fast to nothing: not drawn
            RopeDraw.rope(p, vc, sp, x0, y0, z0, x1, y1, z1, 0.06F, 0.008F, lit);
            if (r[o + 6] == 1 && i + 1 < n) {
                int q = (i + 1) * MastheadBlockEntity.STRIDE;
                RopeDraw.ratlines(p, vc, sp, new float[]{ x0, y0, z0, x1, y1, z1 },
                    new float[]{ r[q] / 100F, r[q + 1] / 100F, r[q + 2] / 100F, r[q + 3] / 100F, r[q + 4] / 100F, r[q + 5] / 100F }, lit);
            }
        }
    }

    @Override
    public boolean shouldRenderOffScreen(MastheadBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }

    @Override
    public AABB getRenderBoundingBox(MastheadBlockEntity be) {
        BlockPos p = be.getBlockPos();
        return new AABB(p).inflate(20, 30, 20);
    }
}
