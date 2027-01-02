package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * [detective] The wire for the crime board (entity/CrimeBoard, client/CrimeBoardScreen): the town's cases as the server
 * writes them, sent when the board is opened and again whenever a case changes while it is open; and the board's
 * buttons back (a note pinned, a case followed, taken on, a bounty, a reopening). Nothing the client says is believed.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class DetectiveNetwork {

    private DetectiveNetwork() {}

    public record BoardPayload(CompoundTag data) implements CustomPacketPayload {
        public static final Type<BoardPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "crime_board"));
        public static final StreamCodec<RegistryFriendlyByteBuf, BoardPayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> buf.writeNbt(p.data()),
            buf -> {
                CompoundTag t = buf.readNbt();
                return new BoardPayload(t == null ? new CompoundTag() : t);
            });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record BoardActionPayload(String action, CompoundTag args) implements CustomPacketPayload {
        public static final Type<BoardActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(McAssistantMod.MODID, "crime_board_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, BoardActionPayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeUtf(p.action(), 64);
                buf.writeNbt(p.args());
            },
            buf -> {
                String a = buf.readUtf(64);
                CompoundTag t = buf.readNbt();
                return new BoardActionPayload(a, t == null ? new CompoundTag() : t);
            });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(BoardPayload.TYPE, BoardPayload.STREAM_CODEC, DetectiveNetwork::handleBoard);
        registrar.playToServer(BoardActionPayload.TYPE, BoardActionPayload.STREAM_CODEC, DetectiveNetwork::handleAction);
    }

    /** Clientbound: the class behind this call only loads on the client. */
    private static void handleBoard(BoardPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> com.jrpetty.mcassistant.client.CrimeBoardScreen.show(payload.data()));
    }

    private static void handleAction(BoardActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer p) {
                com.jrpetty.mcassistant.Guard.run("the crime board", () -> com.jrpetty.mcassistant.entity.CrimeBoard.act(p, payload.action(), payload.args()));
            }
        });
    }

    public static void sendBoard(ServerPlayer p, CompoundTag t) {
        if (p.connection == null || !p.connection.hasChannel(BoardPayload.TYPE)) return;
        PacketDistributor.sendToPlayer(p, new BoardPayload(t));
    }

    /** Client: a button on the board. */
    public static void act(String action, CompoundTag args) {
        PacketDistributor.sendToServer(new BoardActionPayload(action, args));
    }
}
