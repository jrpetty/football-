package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.net.PlayerEmotePayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * [sports6] The player at the games: its moves shown on its model (a kick's leg, a jump shot, a golf swing: the folk's own
 * clips, played on the player's model as an emote is, without the emote's camera), and its milestones (the first goal, a
 * hat-trick, a slam dunk, a hole in one: entity/Advancements).
 */
public final class PlayerSport {

    private PlayerSport() {}

    public static final String FIRST_GOAL = "village/first_goal", HAT_TRICK = "village/hat_trick", SLAM_DUNK = "village/slam_dunk",
        HOLE_IN_ONE = "village/hole_in_one", FIRST_BASKET = "village/first_basket", ROUND = "village/golf_round";

    /** The player's model plays this move for so many ticks, on every client that sees it (its own included). */
    public static void moved(ServerPlayer p, FolkAction.Act act, int ticks) {
        try {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(p, new PlayerEmotePayload(p.getId(), act.ordinal(), ticks, PlayerEmotePayload.NO_CAMERA));
        } catch (RuntimeException e) {
            // a client without the mod: no move shown
        }
    }

    public static void grant(ServerPlayer p, String key) {
        Advancements.grant(p, key);
    }
}
