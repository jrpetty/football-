package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.ShipEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** [harbour] The wire for walking a ship's decks under way: each rider's place on her, up to the server. */
@EventBusSubscriber(modid = McAssistantMod.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class ShipNetwork {

    private ShipNetwork() {}

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(ShipWalkPayload.TYPE, ShipWalkPayload.STREAM_CODEC, ShipNetwork::handleWalk);
        registrar.playToServer(ShipActPayload.TYPE, ShipActPayload.STREAM_CODEC, ShipNetwork::handleAct);
        registrar.playToServer(ShipHelmPayload.TYPE, ShipHelmPayload.STREAM_CODEC, ShipNetwork::handleHelm);
    }

    private static void handleWalk(ShipWalkPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer p && p.level().getEntity(payload.ship()) instanceof ShipEntity ship) {
                ship.walked(p, new Vec3(payload.u(), payload.v(), payload.w()));
            }
        });
    }

    private static void handleAct(ShipActPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer p && p.level().getEntity(payload.ship()) instanceof ShipEntity ship && p.distanceToSqr(ship) < 64 * 64) {
                com.jrpetty.mcassistant.entity.ShipFit.act(p, ship, payload.use(), payload.key(), net.minecraft.core.Direction.from3DDataValue(payload.face()),
                    payload.mainHand() ? net.minecraft.world.InteractionHand.MAIN_HAND : net.minecraft.world.InteractionHand.OFF_HAND);
            }
        });
    }

    private static void handleHelm(ShipHelmPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer p && p.level().getEntity(payload.ship()) instanceof ShipEntity ship) {
                if (payload.leave()) {
                    if (p.getUUID().equals(ship.helmsman())) ship.setHelmsman(null);
                } else {
                    ship.helmKeys(p, payload.forward(), payload.strafe());
                }
            }
        });
    }
}
