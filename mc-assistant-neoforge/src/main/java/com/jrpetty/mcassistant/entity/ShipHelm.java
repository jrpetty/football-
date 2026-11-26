package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * [harbour] A hand on a ship's wheel. On a moored ship it says whose she is and what she is doing; her owner (or a player
 * who is her captain on the job board) taking the wheel of his own ship, moored with nothing to load, takes her out for a
 * turn round the bay: she is warped out, comes round, sets her canvas, stands out a way, comes about and sails home to her
 * berth, everybody aboard with her. (She is steered by her orders, not the keys: the honest limit of a ship of blocks.)
 */
final class ShipHelm {

    private ShipHelm() {}

    static InteractionResult use(Level level, BlockPos pos, Player player) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer p)) return InteractionResult.PASS;
        Ships.Ship s = at(sl, pos);
        if (s == null) {
            p.displayClientMessage(Component.literal("A ship's wheel. It steers nothing here."), true);
            return InteractionResult.SUCCESS;
        }
        boolean hers = p.getUUID().equals(s.owner) || s.owner == null && p.hasPermissions(2) && p.isCreative();
        if (hers && s.state == Ships.State.MOORED && Docks.done(sl, s) && s.cargo.isEmpty()) {
            s.dest = s.port;
            s.cruise = true;
            s.departAt = sl.getGameTime();
            s.castStep = 1;
            s.state = Ships.State.CASTING_OFF;
            Ships.dirty();
            p.displayClientMessage(Component.literal("You have the helm of " + s.name + ". Cast off, and a turn round the bay."), false);
            return InteractionResult.SUCCESS;
        }
        CompoundTagArgs.open(p, s);
        p.displayClientMessage(Component.literal(s.name + ", " + s.kind.article + (s.owner == null ? " of " + Villages.name(s.home) : ", " + s.ownerName + "'s")
            + ": " + Ships.doing(sl, s) + "."), true);
        return InteractionResult.SUCCESS;
    }

    /** Her page: the Harbour page's Ships tab, at her port. */
    static final class CompoundTagArgs {
        static void open(ServerPlayer p, Ships.Ship s) {
            if (s.port == null) return;
            PlayerLife.open(p, "harbour", LifePage.args("v", s.port.toString(), "tab", "ships"));
        }
    }

    /** The ship whose wheel this is (a moored ship's blocks). */
    static Ships.Ship at(ServerLevel level, BlockPos pos) {
        for (Ships.Ship s : Ships.all(level)) {
            if (!s.blocks()) continue;
            int[] w = s.plan().wheel;
            if (Ships.place(s, w[0], w[1], w[2]).equals(pos)) return s;
        }
        return null;
    }
}
