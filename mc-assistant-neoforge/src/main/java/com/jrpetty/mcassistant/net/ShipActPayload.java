package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** [harbour] From a client: a use or a hit aimed at a block of a ship under way (her entity id, her block's place, its face). The server looks again (ShipFit.act). */
public record ShipActPayload(int ship, boolean use, long key, int face, boolean mainHand) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ShipActPayload> TYPE =
        new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "ship_act"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ShipActPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> {
            buf.writeVarInt(p.ship());
            buf.writeBoolean(p.use());
            buf.writeLong(p.key());
            buf.writeByte(p.face());
            buf.writeBoolean(p.mainHand());
        },
        buf -> new ShipActPayload(buf.readVarInt(), buf.readBoolean(), buf.readLong(), buf.readByte(), buf.readBoolean()));

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
