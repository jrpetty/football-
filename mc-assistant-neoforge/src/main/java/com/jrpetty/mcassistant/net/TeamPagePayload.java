package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** [sports6] One line of text over the wire (SportNetwork): see SportNetwork for what each carries. */
public record TeamPagePayload(String page) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<TeamPagePayload> TYPE =
        new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "team_page"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TeamPagePayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> buf.writeUtf(p.page(), 32767),
        buf -> new TeamPagePayload(buf.readUtf(32767)));

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
