package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.item.HarbourItems;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

/** [harbour] The client's wiring for the harbour: the ship under sail, the rigging, the crane, the lighthouse beam, the gulls. */
@EventBusSubscriber(modid = McAssistantMod.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class HarbourClient {

    private HarbourClient() {}

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(HarbourItems.SHIP.get(), ShipRenderer::new);
        event.registerBlockEntityRenderer(HarbourItems.MASTHEAD_BE.get(), MastheadRenderer::new);
        event.registerBlockEntityRenderer(HarbourItems.CRANE_BE.get(), CargoCraneRenderer::new);
        event.registerBlockEntityRenderer(HarbourItems.LAMP_BE.get(), HarbourLampRenderer::new);
    }

    @SubscribeEvent
    public static void onClientSetup(net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) {
        DeckWalkClient.install();
    }

    @SubscribeEvent
    public static void onParticles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(HarbourItems.GULL.get(), GullParticle.Provider::new);
    }

    @SubscribeEvent
    public static void onReload(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) rm -> ShipRenderer.forget());
    }
}
