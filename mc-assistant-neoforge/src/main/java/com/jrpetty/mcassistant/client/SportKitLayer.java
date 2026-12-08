package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;

/**
 * [sports6] A folk's side's colours in a match (VillageFolkEntity.clientKit, from SportTeams.dress): a bib over whatever it
 * wears, in the team's colour, a white band at the hem, moving with its body as it runs, kicks and dives.
 */
public class SportKitLayer extends RenderLayer<VillageFolkEntity, FolkModel> {

    public static final ModelLayerLocation LAYER = new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "sport_bib"), "main");
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "textures/entity/sport_bib.png");

    private final ModelPart bib;

    public SportKitLayer(RenderLayerParent<VillageFolkEntity, FolkModel> parent, ModelPart root) {
        super(parent);
        this.bib = root.getChild("bib");
    }

    /** The bib: the body's box, a little over it, ten high (to the hips). */
    public static LayerDefinition create() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("bib", CubeListBuilder.create().texOffs(0, 0).addBox(-4.0F, 0.0F, -3.0F, 8.0F, 10.0F, 6.0F, new CubeDeformation(0.62F)),
            PartPose.ZERO);
        return LayerDefinition.create(mesh, 32, 32);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffer, int light, VillageFolkEntity folk, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        int kit = folk.clientKit();
        if (kit == 0 || folk.isInvisible() || folk.isBaby()) return;
        bib.copyFrom(getParentModel().body());
        int rgb = kit & 0xFFFFFF;
        bib.render(pose, buffer.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), light, LivingEntityRenderer.getOverlayCoords(folk, 0.0F),
            FastColor.ARGB32.opaque(rgb));
    }
}
