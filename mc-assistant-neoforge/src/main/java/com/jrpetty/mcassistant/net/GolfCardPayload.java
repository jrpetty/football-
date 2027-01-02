package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** [sports6] One line of text over the wire (SportNetwork): see SportNetwork for what each carries. */
public record GolfCardPayload(String card) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<GolfCardPayload> TYPE =
        new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "golf_card"));

    public static final StreamCodec<RegistryFriendlyByteBuf, GolfCardPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> buf.writeUtf(p.card(), 32767),
        buf -> new GolfCardPayload(buf.readUtf(32767)));

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
