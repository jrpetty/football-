package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** [diplomacy] The negotiating table's wire (Parley*Payload): registered on its own, beside the mod's own. */
@EventBusSubscriber(modid = McAssistantMod.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class ParleyNetwork {

    private ParleyNetwork() {}

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(ParleyAskPayload.TYPE, ParleyAskPayload.STREAM_CODEC, ParleyNetwork::handleAsk);
        registrar.playToClient(ParleyDataPayload.TYPE, ParleyDataPayload.STREAM_CODEC, ParleyNetwork::handleData);
    }

    public static void send(ServerPlayer p, CompoundTag data) {
        PacketDistributor.sendToPlayer(p, new ParleyDataPayload(data));
    }

    private static void handleAsk(ParleyAskPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer p) {
                com.jrpetty.mcassistant.Guard.run("parley ask", () -> com.jrpetty.mcassistant.entity.Parley.act(p, payload.ask()));
            }
        });
    }

    /** Clientbound: the classes behind these calls only load on the client. */
    private static void handleData(ParleyDataPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.jrpetty.mcassistant.client.ParleyScreen.heard(payload.data()));
    }
}
