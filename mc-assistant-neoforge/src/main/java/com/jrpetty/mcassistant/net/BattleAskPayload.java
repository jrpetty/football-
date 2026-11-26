package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * [battle] The War Banner's screen asks (client to server): {@code action} "open" (the page again), "order" (to company
 * {@code company}: the order's name in {@code arg}, the place in x, z, {@code fire} for fire arrows), "join" (fight in that
 * company), "report" (a past war's after-action report, its index in {@code arg}).
 */
public record BattleAskPayload(String action, String company, String arg, int x, int z, boolean fire) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<BattleAskPayload> TYPE =
        new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "battle_ask"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BattleAskPayload> STREAM_CODEC = StreamCodec.of(
        (buf, p) -> {
            buf.writeUtf(p.action(), 32);
            buf.writeUtf(p.company(), 16);
            buf.writeUtf(p.arg(), 32);
            buf.writeInt(p.x());
            buf.writeInt(p.z());
            buf.writeBoolean(p.fire());
        },
        buf -> new BattleAskPayload(buf.readUtf(32), buf.readUtf(16), buf.readUtf(32), buf.readInt(), buf.readInt(), buf.readBoolean()));

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
