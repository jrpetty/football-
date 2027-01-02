package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** [sports6] One line of text over the wire (SportNetwork): see SportNetwork for what each carries. */
public record TeamActionPayload(String action) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<TeamActionPayload> TYPE =
        new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "team_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TeamActionPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> buf.writeUtf(p.action(), 32767),
        buf -> new TeamActionPayload(buf.readUtf(32767)));

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
