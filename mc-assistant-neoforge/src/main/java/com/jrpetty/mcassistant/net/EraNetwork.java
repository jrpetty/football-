package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** [eras] The wire for the town's economy page: the page to the client, its asks back (entity/EraDesk). */
@EventBusSubscriber(modid = McAssistantMod.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class EraNetwork {

    private EraNetwork() {}

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(EraPayload.TYPE, EraPayload.STREAM_CODEC, EraNetwork::handlePage);
        registrar.playToServer(EraAskPayload.TYPE, EraAskPayload.STREAM_CODEC, EraNetwork::handleAsk);
    }

    /** Clientbound: the class behind this call only loads on the client. */
    private static void handlePage(EraPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.jrpetty.mcassistant.client.EraClient.heard(payload.data()));
    }

    private static void handleAsk(EraAskPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                com.jrpetty.mcassistant.Guard.run("the economy page", () -> com.jrpetty.mcassistant.entity.EraDesk.act(player, payload.action(), payload.args()));
            }
        });
    }
}
