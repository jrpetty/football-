package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * [wpd] A button on a page of word and road, back to the server: its action ("buy", "letter", "classified", "advert",
 * "lean", "ticket", "board", "fare") and its words (entity/PressDesk.action).
 */
public record PressActionPayload(CompoundTag act) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<PressActionPayload> TYPE =
        new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "press_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PressActionPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> ByteBufCodecs.COMPOUND_TAG.encode(buf, p.act()),
        buf -> new PressActionPayload(ByteBufCodecs.COMPOUND_TAG.decode(buf)));

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
