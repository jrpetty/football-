package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** [wpd] Word and road's wire, registered on its own: the pages to the client, their buttons back. */
@EventBusSubscriber(modid = McAssistantMod.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class PressNetwork {

    private PressNetwork() {}

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToClient(PressPagePayload.TYPE, PressPagePayload.STREAM_CODEC, PressNetwork::handlePage);
        r.playToServer(PressActionPayload.TYPE, PressActionPayload.STREAM_CODEC, PressNetwork::handleAction);
    }

    /** Clientbound: the class behind this call only loads on the client. */
    private static void handlePage(PressPagePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.jrpetty.mcassistant.client.PressClient.page(payload.page()));
    }

    private static void handleAction(PressActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) com.jrpetty.mcassistant.entity.PressDesk.action(player, payload.act());
        });
    }
}
