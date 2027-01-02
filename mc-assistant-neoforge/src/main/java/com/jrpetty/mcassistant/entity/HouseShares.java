package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [share103] A house between friends.
 *
 * <p>Every household had a house to itself or waited for one, and a folk on its own is a household. A town of three hundred
 * had fifty-six homes of four beds each, a couple in most of them, a hundred and twenty-three households waiting, nearly all
 * of them one folk apiece, and a hundred and thirty-six folk asleep in other people's spare rooms. It wasn't going to build a
 * hundred houses for a hundred single folk, and no town does. So while there's a queue:
 * <ul>
 * <li>one lodging with others on their own takes a share of the place, on the books and on the rent;</li>
 * <li>one given an empty house takes the best of its friends off the waiting list in with it, up to a bed each;</li>
 * <li>nobody saves up to buy a house that's four people's: they'd each sooner save for their own;</li>
 * <li>a couple that came together under a shared roof is on the list for a house of its own;</li>
 * <li>and once the queue is gone and a house stands empty, whoever has shared the longest moves out into it.</li>
 * </ul>
 * Families keep their houses to themselves, and in a small town, or one with houses enough, everybody does.
 */
public final class HouseShares {

    private HouseShares() {}

    /** Folk share from a town this size, and with this many households more waiting than there are houses empty. */
    static final int FROM_FOLK = 40, QUEUE = 6;
    /** Tests: shares from a town of this size and a queue this long (nought: as ever). */
    private static int fromForTests, queueForTests;

    public static void forTests(int from, int queue) {
        fromForTests = from;
        queueForTests = queue;
    }

    /** The most to a house, whatever its beds. */
    static final int MOST = 4;
    /** Lodgers taken into a share in a morning. */
    static final int A_MORNING = 8;
    /** Nobody shares with somebody it likes less than this. */
    static final int CANT_STAND = -15;

    /** Is there queue enough for folk to share? */
    static boolean on(UUID village, List<List<VillageFolkEntity>> waiting) {
        if (Villages.headcount(village) < (fromForTests > 0 ? fromForTests : FROM_FOLK)) return false;
        int empty = 0;
        for (Homes.Home h : Homes.homes(village).values()) if (h.vacant() && !Homes.seat(h) && !h.structure.equals("manor")) empty++;
        return waiting.size() - empty >= (queueForTests > 0 ? queueForTests : QUEUE);
    }

    /** On its own: grown, with no partner, and no child to bring. */
    static boolean single(VillageFolkEntity f, List<VillageFolkEntity> folk) {
        if (f.isBaby() || f.isHired() || f.life().partner() != null) return false;
        for (VillageFolkEntity c : folk) if (c.isBaby() && Homes.childOf(c, f)) return false;
        return true;
    }

    private static boolean kin(VillageFolkEntity a, VillageFolkEntity b) {
        return b.getUUID().equals(a.life().partner()) || a.getUUID().equals(b.life().partner()) || Homes.childOf(a, b) || Homes.childOf(b, a);
    }

    /** Do these share the place: two grown folk under its roof who are nothing to each other but housemates? */
    static boolean shared(List<VillageFolkEntity> household) {
        for (int i = 0; i < household.size(); i++) {
            VillageFolkEntity a = household.get(i);
            if (a.isBaby()) continue;
            for (int j = i + 1; j < household.size(); j++) {
                VillageFolkEntity b = household.get(j);
                if (!b.isBaby() && !kin(a, b) && !throughAnother(household, a, b)) return true;
            }
        }
        return false;
    }

    /** Related by somebody else in the house: brother and sister, a daughter's husband and her mother. */
    private static boolean throughAnother(List<VillageFolkEntity> household, VillageFolkEntity a, VillageFolkEntity b) {
        for (VillageFolkEntity c : household) if (c != a && c != b && kin(a, c) && kin(b, c)) return true;
        for (UUID p : a.parentIds()) if (b.parentIds().contains(p)) return true;
        return false;
    }

    /** Is this couple under one roof with housemates: due a house of its own? */
    static boolean coupleInAShare(UUID village, Homes.Home h, VillageFolkEntity f, VillageFolkEntity partner) {
        for (UUID m : h.members) {
            VillageFolkEntity o = Homes.loaded(village, m);
            if (o == null || o == f || o == partner || o.isBaby()) continue;
            if (!kin(f, o) && !kin(partner, o)) return true;
        }
        return false;
    }

    /**
     * [share113] With folk sharing, the next house among those on their own goes to one who can fill it: the one with the most of the others
     * waiting it would share with, first (the queue's own order between equals). The key went to whoever stood first, and when that was
     * the one nobody could stand, it had four beds to itself and four friends stayed in their tents.
     */
    static void whoCanFillIt(UUID village, List<List<VillageFolkEntity>> waiting, List<VillageFolkEntity> folk) {
        if (waiting.size() < 3 || !on(village, waiting)) return;
        List<List<VillageFolkEntity>> alone = new ArrayList<>();
        for (List<VillageFolkEntity> w : waiting) if (w.size() == 1 && single(w.get(0), folk) && Homes.homeOf(village, w.get(0).getUUID()) == null) alone.add(w);
        java.util.Map<List<VillageFolkEntity>, Integer> mates = new java.util.IdentityHashMap<>();
        for (List<VillageFolkEntity> a : alone) {
            int n = 0;
            for (List<VillageFolkEntity> b : alone) if (a != b && getsOn(a.get(0), b)) n++;
            mates.put(a, Math.min(MOST - 1, n));
        }
        List<List<VillageFolkEntity>> best = new ArrayList<>(alone);
        best.sort((a, b) -> Integer.compare(mates.get(b), mates.get(a)));
        for (int i = 0, k = 0; i < waiting.size(); i++) if (mates.containsKey(waiting.get(i))) waiting.set(i, best.get(k++));   // each in a place one on its own had
    }

    /** Would these have this one in with them? */
    private static boolean getsOn(VillageFolkEntity f, List<VillageFolkEntity> mates) {
        for (VillageFolkEntity m : mates) {
            if (f.life().affinity(m.getUUID()) < CANT_STAND || m.life().affinity(f.getUUID()) < CANT_STAND) return false;
        }
        return true;
    }

    private static int liking(VillageFolkEntity f, List<VillageFolkEntity> mates) {
        int n = 0;
        for (VillageFolkEntity m : mates) n += f.life().affinity(m.getUUID()) + m.life().affinity(f.getUUID()) - Math.abs(f.ageYears() - m.ageYears()) / 4;
        return n / Math.max(1, mates.size());
    }

    /** A house rented by folk on their own, with a bed over: room for so many more in the share, or 0. */
    private static int room(ServerLevel level, UUID village, Homes.Home h, List<VillageFolkEntity> folk) {
        if (h.tenure != Homes.Tenure.RENTED || h.members.isEmpty() || Homes.seat(h) || h.structure.equals("manor")) return 0;
        List<VillageFolkEntity> in = Homes.loadedMembers(village, h);
        if (in.size() < h.members.size()) return 0;                            // somebody away: ask when they're back
        for (VillageFolkEntity m : in) if (!single(m, folk)) return 0;
        return Math.min(MOST, Homes.bedsIn(level, village, h).size()) - in.size();
    }

    /** Lodgers with folk on their own, taken in as housemates. Those housed are off the waiting list after. */
    static int lodgersIn(ServerLevel level, Villages.Village v, List<VillageFolkEntity> folk, List<List<VillageFolkEntity>> waiting, long day) {
        UUID id = v.id();
        if (!on(id, waiting)) return 0;
        int n = 0;
        for (Homes.Home h : new ArrayList<>(Homes.homes(id).values())) {
            if (n >= A_MORNING) break;
            int room = room(level, id, h, folk);
            if (room <= 0 || h.saved > 0 && 2 * h.saved >= Homes.price(id, h)) continue;    // (halfway to buying it: left to it)
            List<BlockPos> beds = Homes.bedsIn(level, id, h);
            int over = beds.size() - h.members.size() - Homes.lodgersIn(id, h, beds, null);   // beds nobody has at all
            while (room > 0 && n < A_MORNING) {
                List<VillageFolkEntity> mates = Homes.loadedMembers(id, h);
                VillageFolkEntity best = null;
                boolean bestHere = false;
                for (List<VillageFolkEntity> one : waiting) {
                    VillageFolkEntity f = one.get(0);
                    if (one.size() != 1 || Homes.homeOf(id, f.getUUID()) != null || !single(f, folk) || !getsOn(f, mates)) continue;
                    boolean here = f.bedPos() != null && beds.contains(f.bedPos());                     // the lodger already in the house first
                    if (best != null && (bestHere && !here || bestHere == here && liking(f, mates) <= liking(best, mates))) continue;
                    best = f;
                    bestHere = here;
                }
                if (best == null || !bestHere && over <= 0) break;                          // nobody else's lodger turned out for a housemate
                if (!bestHere) over--;
                if (h.saved > 0) Homes.giveBack(Homes.loadedMembers(id, h), h);             // what it had put by to buy the place alone
                VillageFolkEntity f = best;
                waiting.removeIf(w -> w.contains(f));
                Homes.moveIn(level, v, h, List.of(f), day, true);
                String at = Homes.address(id, v, h), who = Homes.names(mates);
                Villages.tell(id, day, f.displayNameCap() + " took a share of " + at + " with " + who);
                f.persona().remember(day, "I took a share of " + at + " with " + who, 4);
                for (VillageFolkEntity m : mates) {
                    f.life().feel(m.getUUID(), m.displayNameCap(), 4);
                    m.life().feel(f.getUUID(), f.displayNameCap(), 4);
                }
                if (n % 3 == 0) FolkTalk.speak(f, FolkTalk.pick(level.getRandom(),
                    "My name's on the door as well now. In small letters.", "Going halves on the rent with " + mates.get(0).displayNameCap() + ". Not on the biscuits.",
                    "I've stopped lodging and started sharing. The bed's the same.", "A quarter of a house. The quarter with the draught.",
                    "Housemates. We'll see how long the good plates last.", "Same bed, but now I'm allowed to complain about the noise."));
                room--;
                n++;
            }
        }
        return n;
    }

    /** One on its own about to be given this house: itself and the friends it takes in with it, a bed each, off the waiting list. */
    static List<VillageFolkEntity> party(ServerLevel level, UUID village, Homes.Home h, List<VillageFolkEntity> household,
                                         List<List<VillageFolkEntity>> waiting, List<VillageFolkEntity> folk) {
        if (household.size() != 1 || Homes.homeOf(village, household.get(0).getUUID()) != null || !single(household.get(0), folk)) return household;
        int room = Math.min(MOST, Homes.bedsIn(level, village, h).size());
        List<VillageFolkEntity> out = new ArrayList<>(household);
        while (out.size() < room) {
            VillageFolkEntity best = null;
            for (List<VillageFolkEntity> one : waiting) {
                VillageFolkEntity f = one.get(0);
                if (one.size() != 1 || out.contains(f) || Homes.homeOf(village, f.getUUID()) != null || !single(f, folk) || !getsOn(f, out)) continue;
                if (best == null || liking(f, out) > liking(best, out)) best = f;
            }
            if (best == null) break;
            out.add(best);
        }
        return out;
    }

    /** The queue gone and a house standing empty: whoever has shared the longest has it. True if somebody moved. */
    static boolean movesOut(ServerLevel level, Villages.Village v, List<VillageFolkEntity> folk, long day) {
        UUID id = v.id();
        VillageFolkEntity who = null;
        long since = Long.MAX_VALUE;
        for (Homes.Home h : Homes.homes(id).values()) {
            if (h.tenure != Homes.Tenure.RENTED || h.members.size() < 2) continue;
            List<VillageFolkEntity> in = Homes.loadedMembers(id, h);
            if (in.size() < h.members.size() || !shared(in) || h.since >= since) continue;
            VillageFolkEntity best = null;
            for (VillageFolkEntity m : in) if (single(m, folk) && (best == null || m.purse() > best.purse())) best = m;   // the one who can best afford to
            if (best == null) continue;
            who = best;
            since = h.since;
        }
        if (who == null) return false;
        Homes.Home h = Homes.vacancyFor(level, id, List.of(who));
        if (h == null) return false;
        Homes.settle(level, v, h, List.of(who), day);
        return true;
    }

    /** For the status: "; 6 houses shared by 21 folk on their own", or "". */
    static String line(UUID village) {
        int houses = 0, folk = 0;
        for (Homes.Home h : Homes.homes(village).values()) {
            if (h.members.size() < 2) continue;
            List<VillageFolkEntity> in = Homes.loadedMembers(village, h);
            if (!shared(in)) continue;
            houses++;
            folk += in.size();
        }
        return houses == 0 ? "" : "; " + houses + (houses == 1 ? " house" : " houses") + " shared by " + folk + " folk with nobody of their own";
    }
}
