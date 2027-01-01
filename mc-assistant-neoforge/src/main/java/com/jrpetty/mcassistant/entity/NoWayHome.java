package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [shut461] A home with no way to its beds. Towns of the older versions have a house here and there built half through its neighbour, a wall
 * of the one across the stair of the other; whoever lived there was set down beside the bed by the watch on its walk home, every night of its
 * life. Three nights in a row of it and the household is given the keys of an empty house it can walk into, on the terms it had; the one it
 * leaves is let to nobody for a good while, by when somebody may have been through the wall with a pickaxe.
 */
public final class NoWayHome {

    private NoWayHome() {}

    /** So many nights, none of them more than this many days after the last, and it is no accident. */
    static final int NIGHTS = 3, APART = 2;
    /** And so many days nobody is given the house. */
    static final int SHUT_FOR = 28;

    /** This one could not get to its bed tonight, and the bed is at home. */
    static void tonight(VillageFolkEntity f, BlockPos bed) {
        UUID id = f.ownerId();
        if (id == null || !(f.level() instanceof ServerLevel level)) return;
        Homes.Home h = Homes.homeOf(id, f.getUUID());
        if (h == null || Homes.seat(h)) return;
        boolean its = false;                                                      // (by its own beds: the house may stand in two homes at once)
        for (BlockPos b : Homes.bedsIn(level, id, h)) if (b.distSqr(bed) <= 2) its = true;
        if (!its) return;
        long day = level.getDayTime() / 24000L;
        String key = "noway/" + h.anchor.asLong();
        long[] had = read(Ledger.note(id, key));
        if (had[1] == day) return;                                                // (one night, however many of them live there)
        Ledger.note(id, key, (had[1] >= 0 && day - had[1] <= APART ? had[0] + 1 : 1) + "," + day);
    }

    private static long[] read(String s) {
        if (s == null || s.isEmpty()) return new long[]{ 0, -1 };
        int c = s.indexOf(',');
        try {
            return new long[]{ Long.parseLong(s.substring(0, c)), Long.parseLong(s.substring(c + 1)) };
        } catch (RuntimeException e) {
            return new long[]{ 0, -1 };
        }
    }

    /** Is nobody to be given this house, for want of a way to its beds? */
    static boolean shut(UUID village, Homes.Home h, long day) {
        String s = Ledger.note(village, "shut/" + h.anchor.asLong());
        if (s == null || s.isEmpty()) return false;
        try {
            return day - Long.parseLong(s) < SHUT_FOR;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** The morning's look (Homes.tick): one household a day given another house. */
    static void morning(ServerLevel level, Villages.Village v, long day) {
        long t = level.getDayTime() % 24000L;
        if (t < 1000L || t > 9000L || String.valueOf(day).equals(Ledger.note(v.id(), "noway.day"))) return;
        Ledger.note(v.id(), "noway.day", String.valueOf(day));
        look(level, v, day);
    }

    /** The first household that has had its three nights and can be given another house, moved into it; the old house, or null. */
    @javax.annotation.Nullable
    static BlockPos look(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        for (Homes.Home h : new ArrayList<>(Homes.homes(id).values())) {
            long[] had = read(Ledger.note(id, "noway/" + h.anchor.asLong()));
            if (had[0] < NIGHTS || day - had[1] > APART || h.members.isEmpty() || Homes.seat(h)) continue;
            // A player's house is the player's own to put right, and one with a loan on it the bank's business too.
            if (h.tenure == Homes.Tenure.PLAYER || HousingMarket.owedOn(id, h.anchor.asLong()) > 0) continue;
            List<VillageFolkEntity> household = new ArrayList<>();
            for (UUID m : h.members) {
                VillageFolkEntity f = Homes.loaded(id, m);
                if (f != null) household.add(f);
            }
            if (household.size() < h.members.size() || Homes.grown(household).isEmpty()) continue;    // (somebody away: when they are all home)
            boolean own = h.tenure == Homes.Tenure.OWNED;
            Homes.Home to = Homes.vacancyFor(level, id, household);
            if (to == null || own && (to.tenure == Homes.Tenure.PLAYER || to.landlord != null)) continue;
            int saved = h.saved, price = h.price;
            h.saved = 0;
            Homes.settle(level, v, to, household, day);
            if (own) {                                                     // theirs was theirs: so is this
                to.tenure = Homes.Tenure.OWNED;
                to.rent = 0;
                to.price = price;
            }
            to.saved += saved;
            Homes.save(id, to);
            h.tenure = Homes.Tenure.RENTED;
            h.landlord = null;
            h.landlordName = "";
            Homes.save(id, h);
            Ledger.note(id, "noway/" + h.anchor.asLong(), "");
            Ledger.note(id, "shut/" + h.anchor.asLong(), String.valueOf(day));
            VillageFolkEntity first = Homes.grown(household).get(0);
            FolkTalk.speak(first, FolkTalk.pick(level.getRandom(), "Three nights I've walked round that house looking for the way in. They can keep it.",
                "Turns out a house wants a way in. Who knew.", "I could see my bed. I just couldn't get to it.", "New keys. This one has stairs that go somewhere.",
                "We've moved. The last place had a wall where the landing should be.", "I'll miss the view. I won't miss climbing in by the window."));
            org.slf4j.LoggerFactory.getLogger(NoWayHome.class).info("[MCA-NOWAYHOME] {}: no way to the beds at {} for {} nights: {} moved to {}",
                Villages.name(id), h.anchor.toShortString(), had[0], Homes.names(household), to.anchor.toShortString());
            return h.anchor;
        }
        return null;
    }

    /** The tests' own: a night this one could not get to the bed of its house; and the morning's look. */
    public static void nightForTests(ServerLevel level, VillageFolkEntity f) {
        Homes.Home h = Homes.homeOf(f.ownerId(), f.getUUID());
        if (h != null) tonight(f, Homes.bedsIn(level, f.ownerId(), h).get(0));
    }

    @javax.annotation.Nullable
    public static BlockPos lookForTests(ServerLevel level, UUID village, long day) { return look(level, Villages.get(village), day); }
}
