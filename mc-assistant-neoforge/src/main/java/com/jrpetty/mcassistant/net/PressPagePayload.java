package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * [wpd] A page of word and road for a player: the press's desk, a newspaper to read, or a coach stop's timetable
 * (entity/PressDesk). Its "kind" says which screen opens on it (client/PressClient).
 */
public record PressPagePayload(CompoundTag page) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<PressPagePayload> TYPE =
        new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "press_page"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PressPagePayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> ByteBufCodecs.TRUSTED_COMPOUND_TAG.encode(buf, p.page()),
        buf -> new PressPagePayload(ByteBufCodecs.TRUSTED_COMPOUND_TAG.decode(buf)));

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
