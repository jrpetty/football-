package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [share103] Lodgers, and what they pay for the bed.
 *
 * <p>Folk with nowhere of their own have long had the loan of a neighbour's spare bed ({@link Homes#someoneElses}), and nobody
 * was a coin the better for it: a hundred and thirty-six of a town's three hundred lodged for nothing, some for sixty days, and
 * no player's house could take one at all. Now:
 * <ul>
 * <li>a lodger who earns pays the household it's with a coin a day, out of its purse into theirs (not to its own kin, nor when
 * it's down to its last few coins, nor while the stores feed everybody and there's no market);</li>
 * <li>a player who owns a house there can take lodgers in its spare beds, at 1 to 4 coins a night, from Your home (U, Home).
 * Somebody without a home comes for each bed, the player's friends first; what they pay waits with the player's rents. The
 * player's own bed is never let, and stopping sends them on that day.</li>
 * </ul>
 */
final class Lodgers {

    private Lodgers() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** A folk's board a day in another folk's house, and what a lodger keeps in its purse before it pays any. */
    static final int BOARD = 1, KEEPS = 3;
    /** The most a player may ask, a night. */
    static final int DEAREST = 4;
    /** Nights a player's lodger may miss before it moves on. */
    static final int MISSES = 3;

    /** A player's lodgers as last seen, by house: who, and the name to call them by when they've gone. */
    private static final Map<Long, Map<UUID, String>> SEEN = new ConcurrentHashMap<>();
    /** Nights a lodger in a player's house has not paid for, running. */
    private static final Map<UUID, Integer> MISSED = new ConcurrentHashMap<>();

    static void resetForTests() {
        SEEN.clear();
        MISSED.clear();
    }

    private static String key(Homes.Home h) {
        return "lodge/" + h.anchor.asLong();
    }

    // ------------------------------------------------------------------ a player's house

    /** What the player asks a night for its spare beds, or 0 if it takes no lodgers. */
    static int asking(UUID village, Homes.Home h) {
        if (h.tenure != Homes.Tenure.PLAYER || h.landlord == null || h.toLet) return 0;
        if (!h.members.isEmpty() && !PlayerFamily.familyHome(village, h)) return 0;      // let: its tenants' house
        return Math.min(DEAREST, Homes.parse(Ledger.note(village, key(h))));
    }

    /** The beds a lodger may have in a player's house: all of them but the player's own (one is always kept back) and its family's. */
    static int beds(ServerLevel level, UUID village, Homes.Home h) {
        return Math.max(0, Homes.bedsIn(level, village, h).size() - 1 - h.members.size());
    }

    /** The folk lodging in this house. */
    static List<VillageFolkEntity> in(ServerLevel level, UUID village, Homes.Home h) {
        List<VillageFolkEntity> out = new ArrayList<>();
        List<BlockPos> beds = null;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || !f.isAlive() || f.isHired() || f.bedPos() == null || h.members.contains(f.getUUID())) continue;
            if (beds == null) beds = Homes.bedsIn(level, village, h);
            if (beds.contains(f.bedPos())) out.add(f);
        }
        return out;
    }

    /** May this one have this bed of a player's: a bed to spare, and not the player's own? (Homes.someoneElses) */
    static boolean may(ServerLevel level, UUID village, Homes.Home h, BlockPos bed, VillageFolkEntity f) {
        int ask = asking(village, h);
        if (ask <= 0 || f.isBaby() || bed.equals(PlayerFamily.playersBed(village, h))) return false;
        List<VillageFolkEntity> in = in(level, village, h);
        return in.contains(f) || in.size() < beds(level, village, h) && wouldPay(f, ask);
    }

    private static boolean wouldPay(VillageFolkEntity f, int ask) {
        return f.stationTask() != AssistantEntity.StationTask.NONE && f.purse() >= KEEPS + 3 * ask;
    }

    /** The player takes lodgers at this much a night (nothing: no more, and those there move on). What to tell them. */
    static String set(ServerLevel level, UUID village, Homes.Home h, int ask) {
        if (ask <= 0) {
            int out = 0;
            Ledger.forget(village, key(h));
            for (VillageFolkEntity f : in(level, village, h)) {
                if (f.isSleeping()) f.stopSleeping();
                f.forgetBed();
                out++;
            }
            SEEN.remove(h.anchor.asLong());
            return out == 0 ? "No lodgers. The spare beds are yours." : out == 1 ? "Your lodger has packed up. The spare beds are yours again."
                : "Your " + out + " lodgers have packed up. The spare beds are yours again.";
        }
        if (h.toLet) return "!That house is to let. Stop letting it first: lodgers live in with you.";
        if (!h.members.isEmpty() && !PlayerFamily.familyHome(village, h)) return "!You've tenants there. It's their house while they rent it.";
        int beds = beds(level, village, h);
        if (beds <= 0) return "!There's no bed to spare there. Keep one for yourself and put in another for each lodger.";
        Ledger.note(village, key(h), Integer.toString(Math.min(DEAREST, ask)));
        return beds + (beds == 1 ? " spare bed" : " spare beds") + " going at " + Math.min(DEAREST, ask) + "c a night. Somebody without a home will be round for "
            + (beds == 1 ? "it" : "them") + ", and what they pay waits with your rents.";
    }

    /** Every so often, by day (Homes.tick): the players' spare beds filled, and word of lodgers come and gone. */
    static void tick(ServerLevel level, Villages.Village v, List<VillageFolkEntity> folk) {
        UUID id = v.id();
        long t = level.getDayTime() % 24000L;
        for (Homes.Home h : Homes.homes(id).values()) {
            int ask = asking(id, h);
            if (ask <= 0 || !Arrived.at(level, h.anchor)) continue;
            List<VillageFolkEntity> in = in(level, id, h);
            String at = Homes.address(id, v, h);
            Map<UUID, String> seen = SEEN.computeIfAbsent(h.anchor.asLong(), k -> new HashMap<>());
            for (UUID u : new ArrayList<>(seen.keySet())) {
                if (in.stream().anyMatch(f -> f.getUUID().equals(u))) continue;
                VillageFolkEntity f = Homes.loaded(id, u);
                if (f == null) continue;                                       // away: still theirs
                String name = seen.remove(u);
                PlayerAway.tell(h.landlord, name + (Homes.homeOf(id, u) != null ? " has a home of their own now and has moved out of " + at + "."
                    : " has moved out of " + at + ".") + " The bed's free.", ChatFormatting.GRAY);
            }
            for (VillageFolkEntity f : in) seen.putIfAbsent(f.getUUID(), f.displayNameCap());
            if (t > 11000L || in.size() >= beds(level, id, h)) continue;
            VillageFolkEntity who = next(id, h, folk, ask);
            BlockPos bed = who == null ? null : spare(level, id, h);
            if (bed == null) continue;
            who.takeBed(bed);
            seen.put(who.getUUID(), who.displayNameCap());
            long day = level.getDayTime() / 24000L;
            who.persona().remember(day, "I took a bed at " + h.landlordName + "'s, at " + at, 4);
            if (h.landlord != null) who.persona().feelFor(h.landlord, h.landlordName, 2);
            PlayerAway.tell(h.landlord, who.displayNameCap() + ", " + trade(who) + ", has taken a bed at " + at + " at " + ask + "c a night.", ChatFormatting.GREEN);
            FolkTalk.speak(who, FolkTalk.pick(level.getRandom(),
                "I'm lodging with " + h.landlordName + " now. I've been told which bed isn't mine.", "A bed at " + h.landlordName + "'s. Quiet house. So far.",
                "Lodgings, and with somebody who's hardly ever in. Ideal.", ask + (ask == 1 ? " coin" : " coins") + " a night at " + h.landlordName + "'s. Breakfast wasn't mentioned.",
                "I've moved my boots in at " + h.landlordName + "'s. The rest of me follows tonight.", "New lodgings. The door shuts and everything."));
            LOG.info("[MCA-HOMES] {}: {} lodges with {} at {} for {}", Villages.name(id), who.displayNameCap(), h.landlordName, at, ask);
        }
    }

    private static String trade(VillageFolkEntity f) {
        String t = f.tradeTitle().toLowerCase(java.util.Locale.ROOT);
        return t.isEmpty() ? "one of the town's folk" : ("aeiou".indexOf(t.charAt(0)) >= 0 ? "an " : "a ") + t;
    }

    /** Who comes: grown, on its own, in work, with nowhere of its own; the player's friends first, then those with no bed but a tent. */
    @Nullable
    private static VillageFolkEntity next(UUID village, Homes.Home h, List<VillageFolkEntity> folk, int ask) {
        VillageFolkEntity best = null;
        int most = Integer.MIN_VALUE;
        for (VillageFolkEntity f : folk) {
            if (f.isSleeping() || Homes.homeOf(village, f.getUUID()) != null || !HouseShares.single(f, folk) || !wouldPay(f, ask)) continue;
            BlockPos bed = f.bedPos();
            Homes.Home now = bed == null ? null : Homes.homeAt(village, bed);
            if (now != null && now.tenure == Homes.Tenure.PLAYER) continue;    // with a player already
            int like = h.landlord == null ? 0 : f.persona().affinity(h.landlord);
            if (like < 0) continue;
            int score = like * 2 + (now == null ? 40 : 0) + Math.min(20, f.purse() / 4) - 8 * ask;
            if (now != null && score < 10 - 8 * BOARD) continue;               // it has a bed already, and thinks nothing of this one
            if (score > most) { most = score; best = f; }
        }
        return best;
    }

    @Nullable
    private static BlockPos spare(ServerLevel level, UUID village, Homes.Home h) {
        BlockPos players = PlayerFamily.playersBed(village, h);
        List<BlockPos> beds = Homes.bedsIn(level, village, h);
        for (int i = players == null ? 1 : 0; i < beds.size(); i++) {           // nobody's marked one as the player's: the first is
            BlockPos b = beds.get(i);
            if (!b.equals(players) && Homes.free(level, village, b)) return b;
        }
        return null;
    }

    // ------------------------------------------------------------------ the board

    /** Payday (Homes.payday): each lodger's board, to the household it's with or the player whose house it is. Returns what was paid. */
    static int payday(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        int all = 0;
        for (AssistantEntity a : List.copyOf(Villages.folkOf(id))) {
            if (!(a instanceof VillageFolkEntity f) || !f.isAlive() || f.isBaby() || f.isHired() || f.isShowcase() || f.bedPos() == null) continue;
            if (Homes.homeOf(id, f.getUUID()) != null) continue;
            Homes.Home h = Homes.homeAt(id, f.bedPos());
            if (h == null) continue;
            int ask = asking(id, h);
            if (ask > 0) {
                if (f.purse() >= ask && f.spend(ask)) {
                    String key = "rentdue/" + h.landlord;
                    Ledger.note(id, key, Integer.toString(Homes.parse(Ledger.note(id, key)) + ask));
                    f.persona().feelFor(h.landlord, h.landlordName, 1);
                    MISSED.remove(f.getUUID());
                    all += ask;
                } else if (MISSED.merge(f.getUUID(), 1, Integer::sum) >= MISSES) {
                    MISSED.remove(f.getUUID());
                    Map<UUID, String> seen = SEEN.get(h.anchor.asLong());
                    if (seen != null) seen.remove(f.getUUID());
                    f.forgetBed();
                    PlayerAway.tell(h.landlord, f.displayNameCap() + " can't find the money for the bed at " + Homes.address(id, v, h) + " and has moved out.", ChatFormatting.GRAY);
                }
                continue;
            }
            if (h.tenure == Homes.Tenure.PLAYER || h.members.isEmpty() || Homes.seat(h) || f.purse() < KEEPS + BOARD) continue;
            VillageFolkEntity host = host(id, h, f);
            if (host == null || !f.spend(BOARD)) continue;
            host.earn(BOARD);
            all += BOARD;
        }
        return all;
    }

    /** Who of the house takes the board: the hardest up of its grown folk; nobody, if any of them is the lodger's kin. */
    @Nullable
    private static VillageFolkEntity host(UUID village, Homes.Home h, VillageFolkEntity lodger) {
        VillageFolkEntity host = null;
        for (VillageFolkEntity m : Homes.loadedMembers(village, h)) {
            if (m.isBaby()) continue;
            if (Homes.childOf(m, lodger) || Homes.childOf(lodger, m) || m.getUUID().equals(lodger.life().partner())) return null;
            if (host == null || m.purse() < host.purse()) host = m;
        }
        return host;
    }

    /** What it says of paying for the bed: ", a coin a day to Fern for it", or "". */
    static String words(VillageFolkEntity f) {
        UUID id = f.ownerId();
        Homes.Home h = id == null || f.bedPos() == null ? null : Homes.homeAt(id, f.bedPos());
        if (h == null || h.members.contains(f.getUUID())) return "";
        int ask = asking(id, h);
        if (ask > 0) return ", " + (ask == 1 ? "a coin" : ask + " coins") + " a night to " + h.landlordName;
        if (!EconomyEra.market(id) || h.tenure == Homes.Tenure.PLAYER || h.members.isEmpty() || Homes.seat(h)) return "";
        VillageFolkEntity host = host(id, h, f);
        return host == null || f.purse() < KEEPS + BOARD ? "" : ", for a coin a day to " + host.displayNameCap();
    }

    // ------------------------------------------------------------------ for a town short of homes

    /** Folk of the town with no home on the books, whatever bed they have the loan of. */
    static int homeless(UUID village) {
        int n = 0;
        java.util.Set<UUID> housed = new java.util.HashSet<>();
        for (Homes.Home h : Homes.homes(village).values()) housed.addAll(h.members);
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (a instanceof VillageFolkEntity f && f.isAlive() && !f.isShowcase() && !f.isHired() && !housed.contains(f.getUUID())
                && !PlayerFamily.livesByPlayer(village, f)) n++;
        }
        return n;
    }
}
