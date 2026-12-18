package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** [battle] The War Banner's and the war HUD's wire, registered on its own beside the mod's own. */
@EventBusSubscriber(modid = McAssistantMod.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class BattleNetwork {

    private BattleNetwork() {}

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(BattleAskPayload.TYPE, BattleAskPayload.STREAM_CODEC, BattleNetwork::handleAsk);
        registrar.playToClient(BattleScreenPayload.TYPE, BattleScreenPayload.STREAM_CODEC, BattleNetwork::handleScreen);
        registrar.playToClient(BattleHudPayload.TYPE, BattleHudPayload.STREAM_CODEC, BattleNetwork::handleHud);
    }

    private static void handleAsk(BattleAskPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer p) {
                com.jrpetty.mcassistant.Guard.run("war banner ask", () -> com.jrpetty.mcassistant.entity.WarBannerOrders.ask(p, payload));
            }
        });
    }

    /** Clientbound: the classes behind these calls only load on the client. */
    private static void handleScreen(BattleScreenPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.jrpetty.mcassistant.client.WarBannerScreen.heard(payload.data()));
    }

    private static void handleHud(BattleHudPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.jrpetty.mcassistant.client.WarHud.heard(payload.data()));
    }
}
