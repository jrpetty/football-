package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * [mayorduty] The leader's job, written down with the world (Civics, under each town's "duty"): the docket, the duties'
 * calendar, the troubles, the record of what was decided and how it landed, the approval's reasons, the "while you were
 * away" notes, and the neglect and good-work tallies. And the small helpers the docket, the duties and the troubles share:
 * approval moved with a reason, the parties' word on it (only the folk it concerned speak of it), a vote of the council.
 */
final class DutyBook {

    private DutyBook() {}

    /** Tests: what was said, newest last (a few hundred). */
    static final List<String> SAID = new CopyOnWriteArrayList<>();

    static CompoundTag book(UUID village) {
        return Civics.sub(Civics.town(village), "duty");
    }

    static ListTag list(UUID village, String key) {
        return Civics.list(book(village), key);
    }

    static void changed() {
        Civics.changed();
    }

    static int nextId(UUID village) {
        CompoundTag b = book(village);
        int n = b.getInt("next") + 1;
        b.putInt("next", n);
        changed();
        return n;
    }

    static boolean playerLed(UUID village) {
        return PlayerLeader.leaderId(village) != null;
    }

    /** Who leads: the player, or the town's own elder. */
    static String leaderName(UUID village) {
        if (playerLed(village)) return PlayerLeader.leaderName(village);
        String n = Villages.elderName(village);
        return n == null ? "" : n;
    }

    static String title(UUID village) {
        return Government.title(village);
    }

    static String styled(UUID village) {
        String n = leaderName(village), t = MayorDesk.capital(title(village));
        return n.isEmpty() ? "the " + title(village) : t + " " + n;
    }

    // ------------------------------------------------------------------ approval, with its reasons

    /** Approval moved, the reason written on the trend ("handled the strike well +6"). Only a player who leads has it. */
    static void approval(ServerLevel level, UUID village, int delta, String why) {
        if (!playerLed(village) || delta == 0) return;
        PlayerLeader.approval(village, PlayerLeader.approval(village) + delta);
        ListTag t = list(village, "trend");
        CompoundTag e = new CompoundTag();
        e.putLong("day", Civics.day(level));
        e.putInt("d", delta);
        e.putString("why", why);
        t.add(e);
        while (t.size() > 40) t.remove(0);
        changed();
    }

    /** The approval's moves of the last week, summed. */
    static int trend(UUID village, long day) {
        int sum = 0;
        for (Tag x : list(village, "trend")) if (x instanceof CompoundTag c && day - c.getLong("day") <= 6) sum += c.getInt("d");
        return sum;
    }

    /** A deed of the office: influence to the player who leads (Influence's deeds, capped as they are). */
    static void influence(ServerLevel level, UUID village, double n) {
        UUID p = PlayerLeader.leaderId(village);
        if (p != null && n != 0) Influence.add(village, p, "deeds", n, Civics.day(level));
    }

    // ------------------------------------------------------------------ the record

    /** What was decided, by whom (the leader, the steward, the council, nobody), and how it landed. */
    static void record(ServerLevel level, UUID village, String what, String landed, int delta, String by, @Nullable Collection<UUID> parties) {
        ListTag r = list(village, "record");
        CompoundTag e = new CompoundTag();
        e.putLong("day", Civics.day(level));
        e.putString("what", what);
        e.putString("landed", landed);
        e.putInt("d", delta);
        e.putString("by", by);
        if (parties != null && !parties.isEmpty()) {
            ListTag ps = new ListTag();
            for (UUID u : parties) if (u != null) ps.add(StringTag.valueOf(u.toString()));
            e.put("parties", ps);
        }
        r.add(e);
        while (r.size() > 60) r.remove(0);
        changed();
    }

    /** A line for the "while you were away" box (only while the leader is not here to see it). */
    static void away(ServerLevel level, UUID village, String line) {
        if (!playerLed(village) || present(level, village)) return;
        ListTag a = list(village, "away");
        a.add(StringTag.valueOf("Day " + Civics.day(level) + ": " + line));
        while (a.size() > 24) a.remove(0);
        changed();
    }

    // ------------------------------------------------------------------ where the leader is

    @Nullable
    static ServerPlayer leader(ServerLevel level, UUID village) {
        UUID id = PlayerLeader.leaderId(village);
        if (id == null) return null;
        Player p = level.getServer().getPlayerList().getPlayer(id);
        return p instanceof ServerPlayer sp ? sp : null;
    }

    /** Is the player who leads about: online, in this world, in or near its town? */
    static boolean present(ServerLevel level, UUID village) {
        ServerPlayer p = leader(level, village);
        Villages.Village v = Villages.get(village);
        if (p == null || v == null || p.level() != level) return false;
        return p.blockPosition().closerThan(v.centre(), Villages.VILLAGE_RANGE * 2.0);
    }

    static void tell(ServerLevel level, UUID village, String text, ChatFormatting style) {
        ServerPlayer p = leader(level, village);
        if (p != null) p.sendSystemMessage(Component.literal(text).withStyle(style));
    }

    /** The hall (or the board, or the town's heart): where a leader holds its meetings and its surgery. */
    static BlockPos hall(UUID village) {
        for (String s : new String[]{ "townhall", "hall" }) {
            BlockPos at = Villages.builtAt(village, s);
            if (at != null) return at;
        }
        BlockPos b = VillageBoards.lectern(village);
        if (b != null) return b;
        Villages.Village v = Villages.get(village);
        return v == null ? BlockPos.ZERO : v.centre();
    }

    // ------------------------------------------------------------------ the folk's word

    /** One folk says it (over its head, and into the tests' log). */
    static void say(ServerLevel level, VillageFolkEntity f, DutyLines.Kind k, UUID village, String what) {
        String line = DutyLines.say(level.getRandom(), k, leaderName(village), title(village), Villages.name(village), what);
        FolkTalk.speak(f, line);
        SAID.add(f.displayNameCap() + ": " + line);
        while (SAID.size() > 300) SAID.remove(0);
    }

    /** The parties to it say a line each (two at most): only the folk it concerned speak of it, as they saw it. */
    static void parties(ServerLevel level, UUID village, @Nullable Collection<UUID> who, DutyLines.Kind k, String what) {
        if (who == null) return;
        int said = 0;
        for (UUID u : who) {
            if (said >= 2) break;
            VillageFolkEntity f = Civics.find(level, u);
            if (f == null || f.isSleeping()) continue;
            say(level, f, k, village, what);
            said++;
        }
    }

    /** Folk near the leader (who see it) say a line: a ceremony, a meeting. */
    static void witnesses(ServerLevel level, UUID village, Player p, DutyLines.Kind k, String what, int most) {
        int said = 0;
        for (VillageFolkEntity f : Elections.voters(village)) {
            if (said >= most || f.isSleeping() || f.distanceToSqr(p) > 16 * 16) continue;
            say(level, f, k, village, what);
            said++;
        }
    }

    /** Each party thinks the better (or worse) of the player who leads. */
    static void feel(ServerLevel level, UUID village, @Nullable UUID folk, int delta) {
        UUID p = PlayerLeader.leaderId(village);
        if (p == null || folk == null || delta == 0) return;
        VillageFolkEntity f = Civics.find(level, folk);
        if (f != null) f.persona().feelFor(p, PlayerLeader.leaderName(village), delta);
    }

    /** Every grown folk thinks a little better or worse of the player who leads. */
    static void feelAll(UUID village, int delta) {
        UUID p = PlayerLeader.leaderId(village);
        if (p == null || delta == 0) return;
        for (VillageFolkEntity f : Civics.grown(village)) f.persona().feelFor(p, PlayerLeader.leaderName(village), delta);
    }

    // ------------------------------------------------------------------ the council, the stores, the folk

    /** The council votes on it: each member by how much it cares for what it is about, and a lean. {ayes, nays}. */
    static int[] councilVote(ServerLevel level, UUID village, Values.Value about, int lean, String salt) {
        List<VillageFolkEntity> members = Council.members(village);
        if (members.isEmpty()) members = Civics.grown(village);
        int ayes = 0, nays = 0;
        for (VillageFolkEntity f : members) {
            int s = Values.weight(f, about) - 25 + lean + Math.floorMod(Objects.hash(f.getUUID(), salt), 21) - 10;
            if (s >= 0) ayes++;
            else nays++;
        }
        return new int[]{ ayes, nays };
    }

    /** Meals in the town's stores. */
    static int food(ServerLevel level, UUID village) {
        return Market.stock(level, village, s -> s.get(DataComponents.FOOD) != null);
    }

    static int grown(UUID village) {
        return Civics.grown(village).size();
    }

    @Nullable
    static VillageFolkEntity folk(ServerLevel level, @Nullable String uuid) {
        if (uuid == null || uuid.isEmpty()) return null;
        try {
            return Civics.find(level, UUID.fromString(uuid));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static List<UUID> uuids(String... s) {
        List<UUID> out = new ArrayList<>();
        for (String x : s) {
            try { if (x != null && !x.isEmpty()) out.add(UUID.fromString(x)); } catch (IllegalArgumentException ignored) { }
        }
        return out;
    }

    /** The town's nearest neighbour (by heart), or null. */
    @Nullable
    static Villages.Village neighbour(Villages.Village v) {
        Villages.Village best = null;
        double d = Double.MAX_VALUE;
        for (Villages.Village o : Villages.every()) {
            if (o.id().equals(v.id()) || !o.dim().equals(v.dim())) continue;
            double x = o.centre().distSqr(v.centre());
            if (x < d) { d = x; best = o; }
        }
        return best;
    }

    static int ledgerInt(UUID village, String key) {
        String s = Ledger.note(village, key);
        try { return s == null || s.isEmpty() ? 0 : Integer.parseInt(s); } catch (NumberFormatException e) { return 0; }
    }
}
