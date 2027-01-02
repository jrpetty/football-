package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * [swap434] Neighbours who change houses. A household is given the empty house nearest its work the day it is housed, and
 * then somebody changes trade, a new field is broken on the other side of town, the mine moves: in a city of three hundred half the hands
 * walked a hundred and forty blocks to work, some of them past the door of somebody walking the other way. On a day off two households
 * who both rent from the town, and would both be nearer their work in the other's house, change over: each takes its own things
 * and what it has put by, the furniture stays with the house, and the rent is the house's.
 */
final class HomeSwaps {

    private HomeSwaps() {}

    /** A town this many homes big has anybody far from anything. */
    private static final int FROM = 8;
    /** Blocks a day (one way) a household must be nearer by to think it worth the bother, and the two together. */
    static final int EACH = 25, BOTH = 110;
    /** So long in a house, in days, before it is given up for another; and so many pairs a day off. */
    private static final int SETTLED = 5, A_DAY = 3;

    /** The town's look on a day off, once a day, in the morning (Homes.tick). */
    static void tick(ServerLevel level, Villages.Village v, long day) {
        long t = level.getDayTime() % 24000L;
        if (!Calendar.isRestDay(day) && !Calendar.isMarketDay(day) || t < 1000L || t > 7000L) return;
        if (String.valueOf(day).equals(Ledger.note(v.id(), "homeswap.day"))) return;
        Ledger.note(v.id(), "homeswap.day", String.valueOf(day));
        if (Homes.homes(v.id()).size() >= FROM) look(level, v, day, A_DAY);
    }

    private record Side(Homes.Home home, List<VillageFolkEntity> who, int walk) {}

    private record Pair(Side a, Side b, int saves) {}

    /** So many pairs changed over now, the ones it helps most first. How many were. */
    static int look(ServerLevel level, Villages.Village v, long day, int most) {
        UUID id = v.id();
        List<Side> sides = new ArrayList<>();
        for (Homes.Home h : Homes.homes(id).values()) {
            Side s = side(level, id, h, day);
            if (s != null) sides.add(s);
        }
        if (sides.size() < 2) return 0;
        List<Pair> pairs = new ArrayList<>();
        for (int i = 0; i < sides.size(); i++) {
            for (int j = i + 1; j < sides.size(); j++) {
                Side a = sides.get(i), b = sides.get(j);
                int ga = a.walk() - Homes.walk(b.home(), a.who()), gb = b.walk() - Homes.walk(a.home(), b.who());
                if (ga >= EACH && gb >= EACH && ga + gb >= BOTH) pairs.add(new Pair(a, b, ga + gb));
            }
        }
        pairs.sort(java.util.Comparator.comparingInt(Pair::saves).reversed());
        Set<Homes.Home> done = new HashSet<>();
        int n = 0;
        for (Pair p : pairs) {
            if (n >= most) break;
            if (done.contains(p.a().home()) || done.contains(p.b().home()) || !suits(level, id, p)) continue;
            swap(level, v, p, day);
            done.add(p.a().home());
            done.add(p.b().home());
            n++;
        }
        return n;
    }

    /** A household that could change houses: tenants of the town's, all of them about, settled in, owing nothing; or null. */
    @Nullable
    private static Side side(ServerLevel level, UUID id, Homes.Home h, long day) {
        if (h.tenure != Homes.Tenure.RENTED || h.landlord != null || h.toLet || h.members.isEmpty() || h.owed > 0 || day - h.since < SETTLED) return null;
        if (Homes.seat(h) || Homes.folkLet(h) || Flats.isFlat(h) || Ledger.raising(id, h.anchor) || PlayerFamily.familyHome(id, h) || !Arrived.at(level, h.anchor)) return null;
        List<VillageFolkEntity> who = Homes.loadedMembers(id, h);
        if (who.size() != h.members.size()) return null;
        for (VillageFolkEntity f : who) if (f.isHired() || Homes.busyMoving(f)) return null;
        int walk = Homes.walk(h, who);
        return walk < EACH ? null : new Side(h, who, walk);
    }

    /** Room for each in the other's house, a house each may have, and a rent neither finds dearer by more than a coin. */
    private static boolean suits(ServerLevel level, UUID id, Pair p) {
        Homes.Home a = p.a().home(), b = p.b().home();
        if (Homes.bedsIn(level, id, a).size() < p.b().who().size() || Homes.bedsIn(level, id, b).size() < p.a().who().size()) return false;
        if (!TerraceRows.mayHave(id, a, p.b().who()) || !TerraceRows.mayHave(id, b, p.a().who())) return false;
        int ra = Homes.rent(id, a), rb = Homes.rent(id, b);
        return Math.abs(ra - rb) <= 1 || Homes.rentFree(p.a().who()) && Homes.rentFree(p.b().who());
    }

    private static void swap(ServerLevel level, Villages.Village v, Pair p, long day) {
        UUID id = v.id();
        Homes.Home a = p.a().home(), b = p.b().home();
        String an = Homes.names(p.a().who()), bn = Homes.names(p.b().who()), at = Homes.address(id, v, a), bt = Homes.address(id, v, b);
        int saved = a.saved;                                                // what each has put by toward a house of its own goes with it
        a.saved = b.saved;
        b.saved = saved;
        for (Homes.Home h : List.of(a, b)) {
            h.since = day;
            h.rent = Homes.rent(id, h);
            h.price = Homes.price(id, h);
        }
        Homes.changeOver(level, v, a, p.a().who(), b, p.b().who());
        LogUtils.getLogger().info("[MCA-HOMES] {}: {} of {} and {} of {} change houses, {} blocks nearer their work between them",
            Villages.name(id), an, at, bn, bt, p.saves());
        Villages.tell(id, day, an + " and " + bn + " have changed houses, " + at + " for " + bt + ": they're all nearer their work for it");
        told(level, p.a().who(), bn, bt, day);
        told(level, p.b().who(), an, at, day);
    }

    private static void told(ServerLevel level, List<VillageFolkEntity> who, String with, String where, long day) {
        VillageFolkEntity first = null;
        for (VillageFolkEntity f : who) {
            if (f.isBaby()) continue;
            if (first == null) first = f;
            f.persona().remember(day, "we changed houses with " + with + " and live at " + where + " now, nearer to work", 5);
        }
        if (first == null) return;
        FolkTalk.speak(first, FolkTalk.pick(level.getRandom(),
            "We've changed houses with " + with + ". I could practically work from the doorstep.",
            "Off to " + where + ". They walked past our door every morning, we walked past theirs. Took us long enough.",
            with + " wanted our house and we wanted theirs. Nobody had thought to ask.",
            "Same rent, half the walk. I don't know why we didn't do it sooner.",
            "We're at " + where + " now. The curtains are their taste, but I get a lie-in.",
            "Changed houses. Left them the wardrobe. It was never going down those stairs again.",
            "If you're looking for us, it's " + where + ". " + with + " have the old place, and the draught."));
    }
}
