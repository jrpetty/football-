package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.net.PressPagePayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [wpd] The player's side of word and road: the press's desk (right-click a printing press), a newspaper in hand, and a
 * coach stop's page; and their buttons (PressActionPayload). Each button is checked against the desk the player last
 * opened and stands by (within ten blocks), so a page cannot be worked from across the map.
 */
public final class PressDesk {

    private PressDesk() {}

    /** Where each player last opened a desk or a stop: the town, the firm, the block, outbound (a stop at the line's own end). */
    private record Session(UUID village, String firm, BlockPos at, boolean outbound, boolean stop) {}

    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();

    /** The last page each player was sent (the tests read it). */
    private static final Map<UUID, CompoundTag> LAST = new ConcurrentHashMap<>();

    public static void resetForTests() {
        SESSIONS.clear();
        LAST.clear();
    }

    static void send(ServerPlayer p, CompoundTag page) {
        LAST.put(p.getUUID(), page);
        try {
            if (p.connection != null && p.connection.hasChannel(PressPagePayload.TYPE)) PacketDistributor.sendToPlayer(p, new PressPagePayload(page));
        } catch (RuntimeException ignored) {
            // a connection going away mid-send: nothing to show
        }
    }

    /** The press's desk: the town's paper whose press this is (or its first). */
    public static void open(ServerLevel level, ServerPlayer p, BlockPos at) {
        Villages.Village v = Villages.nearest(level, at, 160);
        if (v == null) {
            p.displayClientMessage(Component.literal("A printing press, but no town here to print for."), true);
            return;
        }
        Business b = Press.paperAt(v.id(), at);
        SESSIONS.put(p.getUUID(), new Session(v.id(), b == null ? "" : b.id, at.immutable(), true, false));
        send(p, Press.page(level, p, v.id(), b));
    }

    /** A coach stop's page: the line whose stop this is (either end), or the town's first line. */
    public static void openStop(ServerLevel level, ServerPlayer p, BlockPos at) {
        Object[] found = Coaches.lineAt(level, at);
        Villages.Village v;
        Business b;
        boolean outbound;
        if (found != null) {
            v = (Villages.Village) found[0];
            b = (Business) found[1];
            outbound = (Boolean) found[2];
        } else {
            v = Villages.nearest(level, at, 160);
            if (v == null) {
                p.displayClientMessage(Component.literal("A coach stop, and no coach. Not even a bench."), true);
                return;
            }
            b = FeeFirms.first(v.id(), Coaches.KIND);
            outbound = true;
        }
        SESSIONS.put(p.getUUID(), new Session(v.id(), b == null ? "" : b.id, at.immutable(), outbound, true));
        send(p, Coaches.page(level, p, v.id(), b, outbound));
    }

    /** A newspaper in hand, opened. */
    public static void read(ServerPlayer p, CompoundTag issue) {
        CompoundTag t = new CompoundTag();
        t.putString("kind", "paper");
        if (issue.isEmpty()) t.putString("none", "Yesterday's news, and not even that: the sheet is blank.");
        else t.put("issue", issue);
        send(p, t);
    }

    /** A button pressed on one of the pages. */
    public static void action(ServerPlayer p, CompoundTag a) {
        Session s = SESSIONS.get(p.getUUID());
        if (s == null || p.distanceToSqr(s.at.getX() + 0.5, s.at.getY() + 0.5, s.at.getZ() + 0.5) > 10 * 10) {
            p.displayClientMessage(Component.literal("You've walked away from the desk.").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        ServerLevel level = p.serverLevel();
        Business b = s.firm.isEmpty() ? null : Businesses.of(s.village, s.firm);
        String said = act(level, p, s, b, a);
        if (said != null && !said.isEmpty()) {
            boolean bad = said.startsWith("!");
            p.sendSystemMessage(Component.literal(bad ? said.substring(1) : said).withStyle(bad ? ChatFormatting.RED : ChatFormatting.GREEN));
        }
        // The page again, as it is now.
        if (s.stop) send(p, withSaid(Coaches.page(level, p, s.village, b, s.outbound), said));
        else send(p, withSaid(Press.page(level, p, s.village, b == null ? Press.paperAt(s.village, s.at) : b), said));
    }

    static CompoundTag withSaid(CompoundTag page, @Nullable String said) {
        if (said != null) page.putString("said", said);
        return page;
    }

    @Nullable
    static String act(ServerLevel level, ServerPlayer p, Session s, @Nullable Business b, CompoundTag a) {
        String what = a.getString("act");
        if (what.equals("refresh")) return null;
        if (b == null) return "!There's nothing here to do that with.";
        return switch (what) {
            case "buy" -> Press.buyCopy(level, p, s.village, b);
            case "letter" -> Press.writeLetter(level, p, s.village, b, a.getString("topic"), a.getBoolean("for"), a.getString("text"));
            case "classified" -> Press.classified(level, p, s.village, b, a.getString("kind"), a.getString("text"));
            case "advert" -> Press.advertise(level, p, s.village, b, a.getString("key"), a.getString("name"));
            case "lean" -> Press.setLean(s.village, b, p, a.getString("party"));
            case "fee" -> {
                if (!b.ownedBy(p.getUUID())) yield "!It isn't yours to price.";
                FeeFirms.setFee(s.village, b, a.getInt("coins"));
                yield b.name + " now charges " + FeeFirms.feeOf(s.village, b) + "c.";
            }
            case "ticket" -> Coaches.ticket(level, p, s.village, b, s.outbound);
            case "board" -> {
                String r = Coaches.board(level, p, s.village, b, s.outbound);
                if (!r.startsWith("!")) SESSIONS.remove(p.getUUID());
                yield r;
            }
            case "fare" -> Coaches.setFare(s.village, p, a.getString("which"), a.getInt("coins"));
            default -> "!Nothing happens.";
        };
    }

    // ------------------------------------------------------------------ tests

    /** Tests: the desk opened by this player here, as a button would (no screen). */
    public static void sessionForTests(ServerPlayer p, UUID village, Business b, BlockPos at, boolean stop, boolean outbound) {
        SESSIONS.put(p.getUUID(), new Session(village, b.id, at.immutable(), outbound, stop));
    }

    @Nullable
    public static CompoundTag lastForTests(ServerPlayer p) {
        return LAST.get(p.getUUID());
    }
}
