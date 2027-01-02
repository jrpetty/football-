package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** [diplomacy] What the table's screen asks (client to server, entity/Parley.act): a tone, the terms, a proposal, a letter. */
public record ParleyAskPayload(CompoundTag ask) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<ParleyAskPayload> TYPE =
        new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "parley_ask"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ParleyAskPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> buf.writeNbt(p.ask()),
        buf -> {
            CompoundTag t = buf.readNbt();
            return new ParleyAskPayload(t == null ? new CompoundTag() : t);
        });

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
