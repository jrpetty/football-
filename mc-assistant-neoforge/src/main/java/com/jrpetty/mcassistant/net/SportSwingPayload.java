package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * [sports6] From the client: a charged strike let go (client/SportControls): the ball's id, the power (0 to 1), the way the
 * player looked (yaw, pitch), the curl (-1 a step left, 1 a step right, 0 none) and a chip (crouched). The server checks it
 * all again (SportNetwork): the ball near, a football kicked, a held basketball shot, a golf ball struck with the club in hand.
 */
public record SportSwingPayload(int ball, float power, float yaw, float pitch, float curl, boolean chip) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SportSwingPayload> TYPE =
        new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "sport_swing"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SportSwingPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> {
            buf.writeVarInt(p.ball());
            buf.writeFloat(p.power());
            buf.writeFloat(p.yaw());
            buf.writeFloat(p.pitch());
            buf.writeFloat(p.curl());
            buf.writeBoolean(p.chip());
        },
        buf -> new SportSwingPayload(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readBoolean()));

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
