package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * [belong94] A player who has logged off, in a world that goes on without them.
 *
 * <p>A day the player isn't in the game is not a day they neglected the town: what they earned there doesn't fade, their
 * office isn't held against them (the steward does the week's duties and signs for them, and no recall is called while their
 * chair is only empty because they're asleep in the real world), and what they missed is kept to be told. It holds for
 * {@link #HOLD} days of the world's; a player gone longer than that has left.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class PlayerAway {

    private PlayerAway() {}

    /** Days of the world a town keeps things as they were for a player who isn't in the game. */
    public static final int HOLD = 14;
    /** The most news kept for a player. */
    static final int LETTERS = 14;

    /** The day the player logged off, or -1 (in the game, or never seen to leave it). */
    static long offSince(UUID player) {
        CompoundTag me = Belonging.peek(player);
        return me == null || !me.contains("offAt") ? -1 : me.getLong("offAt");
    }

    /** The day as it counts against this player: it stands still while they're logged off, for as long as the town holds things. */
    static long dayFor(UUID player, long day) {
        long off = offSince(player);
        return off < 0 || day <= off ? day : day - Math.min(HOLD, day - off);
    }

    /** Is the town led by a player who is logged off, and not gone long? The steward stands in, and nothing is held against them. */
    static boolean stoodInFor(UUID village, long day) {
        UUID leader = PlayerLeader.leaderId(village);
        if (leader == null) return false;
        long off = offSince(leader);
        return off >= 0 && day - off <= HOLD;
    }

    // ------------------------------------------------------------------ news kept

    @Nullable
    private static ServerPlayer online(UUID player) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? null : server.getPlayerList().getPlayer(player);
    }

    /** Said to the player now, wherever they are; or kept for when they're back. */
    static void tell(@Nullable UUID player, String text, ChatFormatting colour) {
        if (player == null || text.isEmpty()) return;
        ServerPlayer p = online(player);
        if (p != null) {
            p.sendSystemMessage(Component.literal(text).withStyle(colour));
            return;
        }
        CompoundTag me = Belonging.peek(player);
        if (me == null) return;                                             // not one the towns know
        ListTag l = me.getList("letters", Tag.TAG_STRING);
        l.add(StringTag.valueOf(text));
        while (l.size() > LETTERS) l.remove(0);
        me.put("letters", l);
        Belonging.dirty();
    }

    static void left(ServerPlayer p, long day) {
        Belonging.me(p.getUUID()).putLong("offAt", day);
        Belonging.dirty();
    }

    static void back(ServerPlayer p, long day) {
        UUID id = p.getUUID();
        long off = offSince(id);
        CompoundTag me = Belonging.me(id);
        me.remove("offAt");
        if (off >= 0 && day > off) {
            long held = Math.min(HOLD, day - off);
            for (Villages.Village v : Villages.every()) {
                Influence.shift(v.id(), id, held);
                if (id.equals(PlayerLeader.leaderId(v.id()))) {
                    String seen = Ledger.note(v.id(), "civic.seen");
                    try {
                        if (seen != null && !seen.isEmpty()) Ledger.note(v.id(), "civic.seen", Long.toString(Long.parseLong(seen) + held));
                    } catch (NumberFormatException ignored) { }
                }
            }
        }
        ListTag l = me.getList("letters", Tag.TAG_STRING);
        if (!l.isEmpty()) {
            p.sendSystemMessage(Component.literal("While you were out of the game:").withStyle(ChatFormatting.GOLD));
            for (int i = 0; i < l.size(); i++) p.sendSystemMessage(Component.literal("  " + l.getString(i)).withStyle(ChatFormatting.YELLOW));
            me.remove("letters");
        }
        Belonging.dirty();
    }

    private static long today(ServerPlayer p) {
        return p.server.overworld().getDayTime() / 24000L;
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) left(p, today(p));
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) back(p, today(p));
    }

    /** Tests: logged off on this day. */
    public static void leftForTests(ServerPlayer p, long day) { left(p, day); }

    /** Tests: back on this day. */
    public static void backForTests(ServerPlayer p, long day) { back(p, day); }

    public static void tellForTests(UUID player, String text) {
        CompoundTag me = Belonging.me(player);
        ListTag l = me.getList("letters", Tag.TAG_STRING);
        l.add(StringTag.valueOf(text));
        me.put("letters", l);
    }

    public static int lettersForTests(UUID player) {
        CompoundTag me = Belonging.peek(player);
        return me == null ? 0 : me.getList("letters", Tag.TAG_STRING).size();
    }

    public static boolean stoodInForTests(UUID village, long day) { return stoodInFor(village, day); }
}
