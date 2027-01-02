package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * [siege] The siege engines' wire: one message each way, a tag with an "op". To the server: the aim screen's settings and
 * its buttons (wind, load, fire, the shot to load, watch the shot, stand down). To a client: the aim screen's state (opened,
 * then kept fresh while it is open), a shot's impact (for the shake and the echo), and "watch this shot".
 */
@EventBusSubscriber(modid = McAssistantMod.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class SiegeNetwork {

    private SiegeNetwork() {}

    public record ToServer(CompoundTag data) implements CustomPacketPayload {
        public static final Type<ToServer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "siege_ask"));
        public static final StreamCodec<FriendlyByteBuf, ToServer> CODEC =
            StreamCodec.of((b, p) -> b.writeNbt(p.data()), b -> new ToServer(b.readNbt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ToClient(CompoundTag data) implements CustomPacketPayload {
        public static final Type<ToClient> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "siege_tell"));
        public static final StreamCodec<FriendlyByteBuf, ToClient> CODEC =
            StreamCodec.of((b, p) -> b.writeNbt(p.data()), b -> new ToClient(b.readNbt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        var r = event.registrar("1");
        r.playToServer(ToServer.TYPE, ToServer.CODEC, SiegeNetwork::heard);
        r.playToClient(ToClient.TYPE, ToClient.CODEC, SiegeNetwork::told);
    }

    private static void heard(ToServer msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer p && msg.data() != null) {
                com.jrpetty.mcassistant.Guard.run("siege ask", () -> com.jrpetty.mcassistant.entity.siege.SiegeEngines.asked(p, msg.data()));
            }
        });
    }

    /** Clientbound: the classes behind it only load on the client. */
    private static void told(ToClient msg, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (msg.data() != null) com.jrpetty.mcassistant.client.SiegeClient.told(msg.data());
        });
    }

    /** To one player. */
    public static void tell(ServerPlayer p, CompoundTag data) {
        if (p.connection == null || !p.connection.hasChannel(ToClient.TYPE)) return;   // off line, a stand-in, or a client without the mod
        PacketDistributor.sendToPlayer(p, new ToClient(data));
    }

    /** From the client. */
    public static void ask(CompoundTag data) {
        PacketDistributor.sendToServer(new ToServer(data));
    }
}
