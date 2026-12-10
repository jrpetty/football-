package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** [harbour] From the helmsman's client: his keys at a ship's wheel (forward/back, left/right), or leaving it. */
public record ShipHelmPayload(int ship, float forward, float strafe, boolean leave) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ShipHelmPayload> TYPE =
        new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "ship_helm"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ShipHelmPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> {
            buf.writeVarInt(p.ship());
            buf.writeFloat(p.forward());
            buf.writeFloat(p.strafe());
            buf.writeBoolean(p.leave());
        },
        buf -> new ShipHelmPayload(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readBoolean()));

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
