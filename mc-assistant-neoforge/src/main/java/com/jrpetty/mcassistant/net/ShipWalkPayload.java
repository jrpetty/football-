package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** [harbour] From a rider's client: where he has walked to on the ship under way (her entity id; her frame). The server checks it (ShipEntity.walked). */
public record ShipWalkPayload(int ship, float u, float v, float w) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ShipWalkPayload> TYPE =
        new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "ship_walk"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ShipWalkPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> {
            buf.writeVarInt(p.ship());
            buf.writeFloat(p.u());
            buf.writeFloat(p.v());
            buf.writeFloat(p.w());
        },
        buf -> new ShipWalkPayload(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat()));

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
