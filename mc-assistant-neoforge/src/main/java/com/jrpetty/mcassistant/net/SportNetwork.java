package com.jrpetty.mcassistant.net;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.BasketballEntity;
import com.jrpetty.mcassistant.entity.FootballEntity;
import com.jrpetty.mcassistant.entity.GolfBallEntity;
import com.jrpetty.mcassistant.entity.SportTeams;
import com.jrpetty.mcassistant.item.GolfClubItem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * [sports6] The wire for the games: a charged strike up to the server (SportSwingPayload), the team sheet's page down
 * (TeamPagePayload) and its asks up (TeamActionPayload), and a golfer's card down (GolfCardPayload).
 */
@EventBusSubscriber(modid = McAssistantMod.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class SportNetwork {

    private SportNetwork() {}

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(SportSwingPayload.TYPE, SportSwingPayload.STREAM_CODEC, SportNetwork::handleSwing);
        registrar.playToServer(TeamActionPayload.TYPE, TeamActionPayload.STREAM_CODEC, SportNetwork::handleTeamAction);
        registrar.playToClient(TeamPagePayload.TYPE, TeamPagePayload.STREAM_CODEC, SportNetwork::handleTeamPage);
        registrar.playToClient(GolfCardPayload.TYPE, GolfCardPayload.STREAM_CODEC, SportNetwork::handleCard);
    }

    private static void handleSwing(SportSwingPayload p, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer sp) || sp.isSpectator()) return;
            Entity e = sp.serverLevel().getEntity(p.ball());
            if (e == null || e.distanceToSqr(sp) > 6.0 * 6.0) return;
            float power = Mth.clamp(p.power(), 0.0F, 1.0F), curl = Mth.clamp(p.curl(), -1.0F, 1.0F);
            if (e instanceof FootballEntity fb) fb.playerKick(sp, power, p.yaw(), p.pitch(), curl, p.chip());
            else if (e instanceof BasketballEntity bb) {
                if (bb.holder() == sp) bb.playerShoot(sp, power, p.yaw(), p.pitch());
            } else if (e instanceof GolfBallEntity gb && sp.getMainHandItem().getItem() instanceof GolfClubItem club) {
                gb.playerSwing(sp, club.club(), power, p.yaw(), curl * 0.6);
                sp.getMainHandItem().hurtAndBreak(1, sp, net.minecraft.world.entity.EquipmentSlot.MAINHAND);
            }
        });
    }

    private static void handleTeamAction(TeamActionPayload p, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer sp) SportTeams.act(sp, p.action());
        });
    }

    /** Clientbound: the classes behind these calls only load on the client. */
    private static void handleTeamPage(TeamPagePayload p, IPayloadContext context) {
        context.enqueueWork(() -> com.jrpetty.mcassistant.client.TeamScreen.show(p.page()));
    }

    private static void handleCard(GolfCardPayload p, IPayloadContext context) {
        context.enqueueWork(() -> com.jrpetty.mcassistant.client.SportControls.card(p.card()));
    }
}
