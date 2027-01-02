package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.item.SportsItems;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.component.DyedItemColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

/**
 * [sports6] The client's side of the games (item/SportsItems): the basketball and the golf ball in the world (BallRenderer),
 * the folks' bibs (SportKitLayer, added to the folk's renderer), and the team bib in the hand in its dye.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class SportsClient {

    private SportsClient() {}

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(SportsItems.BASKETBALL_ENTITY.get(), ctx -> new BallRenderer<>(ctx, BallRenderer.BASKETBALL, "basketball", 0.4F, 0.18F));
        event.registerEntityRenderer(SportsItems.GOLF_BALL_ENTITY.get(), ctx -> new BallRenderer<>(ctx, BallRenderer.GOLF, "golf_ball", 0.14F, 0.07F));
    }

    @SubscribeEvent
    public static void onRegisterLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(BallRenderer.BASKETBALL, SportsClient::ball);
        event.registerLayerDefinition(BallRenderer.GOLF, SportsClient::ball);
        event.registerLayerDefinition(SportKitLayer.LAYER, SportKitLayer::create);
    }

    /** The rounded ball, as the football's: ten by eight by eight each way, through one another. */
    static LayerDefinition ball() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("ball", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-5.0F, -4.0F, -4.0F, 10.0F, 8.0F, 8.0F)
                .texOffs(0, 16).addBox(-4.0F, -5.0F, -4.0F, 8.0F, 10.0F, 8.0F)
                .texOffs(0, 34).addBox(-4.0F, -4.0F, -5.0F, 8.0F, 8.0F, 10.0F),
            PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64);
    }

    @SubscribeEvent
    public static void onItemColours(RegisterColorHandlersEvent.Item event) {
        event.register((stack, tint) -> tint == 0 ? FastColor.ARGB32.opaque(DyedItemColor.getOrDefault(stack, 0xF0F0F0)) : -1, SportsItems.TEAM_BIB.get());
    }

}
