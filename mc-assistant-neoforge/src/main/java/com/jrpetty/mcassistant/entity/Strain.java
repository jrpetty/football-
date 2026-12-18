package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * [wpd] Strain in a marriage, and what comes of it. Kept plain: no affairs on screen, no courts, nothing shown that a
 * neighbour through the wall would not know.
 *
 * <ul>
 * <li><b>What strains it</b>, each morning, from what is so: money short in the house (the two purses together under a few
 *     coins), debts owed (Debts), one of them out of work, a quarrelsome nature in either; a rumour, but only one a folk
 *     actually saw (a partner out walking with another: {@link #rumour}); and, for a player's marriage, the player away
 *     and not a word for days.</li>
 * <li><b>What eases it</b>: time (a little each day), an anniversary, a word after the service for a couple who go to
 *     church while it is bad (the priest's counsel); and for a player: a kind word at home, a gift, an apology, the two
 *     of them seeing the priest together.</li>
 * <li><b>Rows.</b> Strained past sixty, they have words now and then: heard only by those who live with them and the
 *     neighbours within earshot, who remember it (witness only: the paper never hears of it).</li>
 * <li><b>Separation.</b> Past eighty-five for ten days, and no baby in the house: they part. One moves out (to a house
 *     standing empty, else lodgings), the children stay with the one at home, what they had in their purses is split
 *     evenly, and the one who left pays something each week toward the children. Their friends hear of it from them.</li>
 * <li><b>Mending.</b> Below a quarter again, still single and fond of each other once more: back together, the one who
 *     left moving home.</li>
 * </ul>
 * Kept in the town's accounts, by couple ("strain").
 */
public final class Strain {

    private Strain() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** Rows past this; parting past this for so many days (a player's marriage a little sooner); mended under this. */
    public static final double ROWS = 60, PARTS = 85, MENDS = 25;
    static final int PART_DAYS = 10, PLAYER_PART_DAYS = 7, COUNSEL_EVERY = 7;

    static CompoundTag book(UUID village) {
        return Accounts.sub(Accounts.town(village), "strain");
    }

    static String key(UUID a, UUID b) {
        return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
    }

    /** A couple's record (folk and folk, or folk and player). */
    static CompoundTag rec(UUID village, UUID a, UUID b) {
        return Accounts.sub(book(village), key(a, b));
    }

    /** How strained this couple is now (0 to 100). */
    public static double of(UUID village, UUID a, UUID b) {
        return book(village).getCompound(key(a, b)).getDouble("s");
    }

    // ------------------------------------------------------------------ the morning

    /** Every married couple of the town looked at once a day: what strains it and eases it, rows, parting, mending. */
    public static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        CompoundTag b = book(id);
        if (b.getLong("day") == day) return;
        b.putLong("day", day);
        Set<UUID> done = new java.util.HashSet<>();
        for (AssistantEntity a : List.copyOf(Villages.folkOf(id))) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || !f.isAlive() || done.contains(f.getUUID())) continue;
            UUID partner = f.life().partner();
            if (partner == null) continue;
            UUID player = PlayerFamily.playerSpouseOf(f);
            if (player != null) {
                done.add(f.getUUID());
                playerCouple(level, id, f, player, day);
                continue;
            }
            VillageFolkEntity p = Homes.loaded(id, partner);
            if (p == null || !p.isAlive()) continue;
            done.add(f.getUUID());
            done.add(p.getUUID());
            couple(level, id, f, p, day);
        }
        // Those who parted: time, and perhaps each other again.
        for (String k : List.copyOf(b.getAllKeys())) {
            if (!(b.get(k) instanceof CompoundTag r) || !r.getBoolean("parted") || r.getBoolean("player")) continue;
            mendAfter(level, id, r, day);
        }
        Accounts.dirty();
    }

    /** Two folk: the day's strain, a row, a parting. */
    static void couple(ServerLevel level, UUID village, VillageFolkEntity f, VillageFolkEntity p, long day) {
        CompoundTag r = rec(village, f.getUUID(), p.getUUID());
        r.putString("a", f.displayNameCap());
        r.putString("b", p.displayNameCap());
        double s = r.getDouble("s");
        List<String> why = new ArrayList<>();
        double up = 0;
        if (f.purse() + p.purse() < 4) { up += 3; why.add("money's short"); }
        if (Debts.total(village, f.getUUID()) + Debts.total(village, p.getUUID()) > 0) { up += 2; why.add("debts"); }
        if (outOfWork(f) || outOfWork(p)) { up += 2; why.add("out of work"); }
        if (quarrelsome(f) || quarrelsome(p)) { up += 1; why.add("short tempers"); }
        double rumour = r.getDouble("rumour");
        if (rumour > 0) { up += rumour; why.add("talk of another"); r.putDouble("rumour", 0); }
        double down = 2;
        if (Families.anniversary(Families.wedOn(f), day)) { down += 15; r.putString("eased", "their anniversary"); }
        if (s >= 50 && day - r.getLong("counsel") >= COUNSEL_EVERY && Church.attends(f, village, day) && Church.attends(p, village, day)) {
            down += 12;
            r.putLong("counsel", day);
            r.putString("eased", "a word with the priest after the service");
            f.persona().remember(day, "The priest had a word with " + p.displayNameCap() + " and me after the service", 2);
        }
        s = Math.max(0, Math.min(100, s + up - down));
        boolean wasBad = r.getDouble("s") >= ROWS;
        r.putDouble("s", s);
        r.put("why", strings(why));
        if (s >= ROWS && Math.floorMod(f.getUUID().hashCode() + day, 3) == 0) row(level, village, f, p, day);
        if (wasBad && s < 30) {
            f.persona().remember(day, "Things are better at home with " + p.displayNameCap(), 2);
            p.persona().remember(day, "Things are better at home with " + f.displayNameCap(), 2);
        }
        r.putInt("high", s >= PARTS ? r.getInt("high") + 1 : 0);
        if (r.getInt("high") >= PART_DAYS && why.size() >= 2 && !newborn(village, f, p)) part(level, village, f, p, r, day);
    }

    static boolean outOfWork(VillageFolkEntity f) {
        return f.stationTask() == AssistantEntity.StationTask.NONE && f.ageYears() >= 16 && f.ageYears() < 66 && !f.isElder();
    }

    static boolean quarrelsome(VillageFolkEntity f) {
        return f.life().has(Social.Trait.GRUMPY) || Temperament.marks(f).contains(Temperament.Mark.QUARRELSOME);
    }

    /** A baby in the house (a child of theirs not a year old): never then. */
    static boolean newborn(UUID village, VillageFolkEntity f, VillageFolkEntity p) {
        for (VillageFolkEntity c : children(village, f, p)) if (c.ageYears() < 1) return true;
        return false;
    }

    static List<VillageFolkEntity> children(UUID village, VillageFolkEntity f, @Nullable VillageFolkEntity p) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity c) || !c.isAlive() || !c.isBaby()) continue;
            if (c.parentIds().contains(f.getUUID()) || p != null && c.parentIds().contains(p.getUUID())) out.add(c);
        }
        return out;
    }

    // ------------------------------------------------------------------ rows

    static final String[] ROW_LINES = { "We'll talk about this later.", "Not now. Not in front of the neighbours.", "I said I'd see to it, and I will.",
        "You always say that.", "Fine. Have it your way.", "I'm going for a walk." };

    /** Words at home: heard by the household and the neighbours in earshot, who remember it; the two a little cooler. */
    static void row(ServerLevel level, UUID village, VillageFolkEntity f, VillageFolkEntity p, long day) {
        Random r = new Random(f.getUUID().hashCode() + day);
        FolkTalk.speak(f, ROW_LINES[r.nextInt(ROW_LINES.length)]);
        f.life().feel(p.getUUID(), p.displayNameCap(), -3);
        p.life().feel(f.getUUID(), f.displayNameCap(), -3);
        Set<VillageFolkEntity> heard = new LinkedHashSet<>(level.getEntitiesOfClass(VillageFolkEntity.class, f.getBoundingBox().inflate(12),
            x -> x != f && x != p && x.isAlive() && !x.isSleeping()));
        BlockPos home = Homes.homeOf(f);
        if (home != null) for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity x && x != f && x != p && home.equals(Homes.homeOf(x))) heard.add(x);
        for (VillageFolkEntity w : heard) w.persona().remember(day, "I heard " + f.displayNameCap() + " and " + p.displayNameCap() + " having words", 1);
        Accounts.add(rec(village, f.getUUID(), p.getUUID()), "rows", 1);
        Accounts.add(rec(village, f.getUUID(), p.getUUID()), "heard", heard.size());
    }

    // ------------------------------------------------------------------ parting

    /**
     * They part: the one with the house (or the children's day-to-day, or the better purse) stays; the other moves out to a
     * house standing empty, else lodgings; the children stay at home; their purses split evenly; maintenance set; their
     * friends told by them.
     */
    static void part(ServerLevel level, UUID village, VillageFolkEntity f, VillageFolkEntity p, CompoundTag r, long day) {
        VillageFolkEntity stays = Homes.ownsItsHouse(p) && !Homes.ownsItsHouse(f) ? p : Homes.ownsItsHouse(f) ? f : f.purse() >= p.purse() ? f : p;
        VillageFolkEntity goes = stays == f ? p : f;
        // What was in their purses, split evenly.
        int all = f.purse() + p.purse(), half = all / 2;
        if (stays.purse() > half) { int k = stays.purse() - half; if (stays.spend(k)) goes.earn(k); }
        else if (goes.purse() > all - half) { int k = goes.purse() - (all - half); if (goes.spend(k)) stays.earn(k); }
        String moved = moveOut(level, village, goes, day);
        f.life().widowed();
        p.life().widowed();
        f.life().feel(p.getUUID(), p.displayNameCap(), -15);
        p.life().feel(f.getUUID(), f.displayNameCap(), -15);
        List<VillageFolkEntity> kids = children(village, f, p);
        r.putBoolean("parted", true);
        r.putLong("partedDay", day);
        r.putUUID("stays", stays.getUUID());
        r.putUUID("goes", goes.getUUID());
        r.putInt("kids", kids.size());
        r.putInt("maintenance", kids.isEmpty() ? 0 : Math.max(1, Wealth.wage(goes) / 3));
        stays.persona().remember(day, goes.displayNameCap() + " and I have parted. " + (kids.isEmpty() ? "" : "The children stay with me."), 6);
        goes.persona().remember(day, stays.displayNameCap() + " and I have parted. I've moved to " + moved + ".", 6);
        FolkTalk.speak(goes, FolkTalk.pick(goes.getRandom(), "It's for the best. Probably.", "We've decided to live apart. That's all there is to say.",
            "I'll be at " + moved + ", if anyone asks.", "Nobody's fault. Well. Nobody's entirely.", "We tried. We did try.", "It's been coming a while."));
        // Gossiped about: their friends hear it from them, first hand.
        for (VillageFolkEntity one : List.of(f, p)) {
            for (java.util.Map.Entry<UUID, Social.Bond> e : one.life().bonds.entrySet()) {
                if (e.getValue().affinity < Social.FRIEND) continue;
                VillageFolkEntity friend = Homes.loaded(village, e.getKey());
                if (friend != null && friend != f && friend != p) friend.persona().remember(day, one.displayNameCap() + " told me they and "
                    + (one == f ? p : f).displayNameCap() + " have parted", 2);
            }
        }
        LOG.info("[MCA-STRAIN] {}: {} and {} parted ({}): {} moved to {}, {} children stay with {}", Villages.name(village), f.displayNameCap(), p.displayNameCap(),
            r.getList("why", Tag.TAG_STRING), goes.displayNameCap(), moved, kids.size(), stays.displayNameCap());
        Accounts.dirty();
    }

    /** Out of the house it shared: into one standing empty (rented of the town), else lodgings. Where, in words. */
    static String moveOut(ServerLevel level, UUID village, VillageFolkEntity f, long day) {
        Homes.Home h = Homes.homeOf(village, f.getUUID());
        if (h != null) {
            int saved = h.saved;
            h.members.remove(f.getUUID());
            if (saved > 1 && !h.members.isEmpty()) { h.saved = saved / 2; f.earn(saved - saved / 2); }   // what they had put by, split
            Homes.save(village, h);
        }
        Villages.Village v = Villages.get(village);
        for (Homes.Home x : Homes.homes(village).values()) {
            if (x == h || !x.vacant() || Homes.seat(x)) continue;
            x.members.add(f.getUUID());
            x.tenure = Homes.Tenure.RENTED;
            x.since = day;
            Homes.save(village, x);
            return v == null ? "a house of its own" : Homes.address(village, v, x);
        }
        return "lodgings";
    }

    /** The one who left pays toward the children each week; and time, and perhaps each other again. */
    static void mendAfter(ServerLevel level, UUID village, CompoundTag r, long day) {
        if (!r.hasUUID("stays") || !r.hasUUID("goes")) return;
        VillageFolkEntity stays = Homes.loaded(village, r.getUUID("stays")), goes = Homes.loaded(village, r.getUUID("goes"));
        if (stays == null || goes == null) return;
        int m = r.getInt("maintenance");
        if (m > 0 && (day - r.getLong("partedDay")) % 7 == 6) {
            int k = Math.min(m, goes.purse());
            if (k > 0 && goes.spend(k)) { stays.earn(k); Accounts.add(r, "paid", k); }
        }
        double s = Math.max(0, r.getDouble("s") - 2);
        r.putDouble("s", s);
        if (s < MENDS && stays.life().partner() == null && goes.life().partner() == null
                && stays.life().affinity(goes.getUUID()) >= Social.FRIEND && goes.life().affinity(stays.getUUID()) >= Social.FRIEND) {
            stays.life().partnerWith(goes.getUUID(), goes.displayNameCap());
            goes.life().partnerWith(stays.getUUID(), stays.displayNameCap());
            Homes.Home now = Homes.homeOf(village, goes.getUUID()), home = Homes.homeOf(village, stays.getUUID());
            if (home != null && now != home) {
                if (now != null) { now.members.remove(goes.getUUID()); Homes.save(village, now); }
                home.members.add(goes.getUUID());
                Homes.save(village, home);
            }
            r.putBoolean("parted", false);
            r.putInt("high", 0);
            stays.persona().remember(day, goes.displayNameCap() + " and I are back together", 5);
            goes.persona().remember(day, stays.displayNameCap() + " and I are back together", 5);
            FolkTalk.speak(goes, FolkTalk.pick(goes.getRandom(), "We're giving it another go.", "Back home. Don't make a fuss.", "Turns out we missed each other.",
                "Second time lucky.", "We've talked. We're trying again.", "Home, then. Where else?"));
        }
    }

    // ------------------------------------------------------------------ rumours (witnessed only)

    /**
     * A folk saw one partner out walking (or worse) with somebody not its partner: if the witness tells the other (a
     * friend of it), the marriage takes the strain. Nobody saw: nothing.
     */
    public static void rumour(VillageFolkEntity witness, VillageFolkEntity seen, String with) {
        UUID village = seen.ownerId();
        UUID partner = seen.life().partner();
        if (village == null || partner == null || witness == seen || witness.getUUID().equals(partner)) return;
        if (witness.life().affinity(partner) < Social.FRIEND) return;          // tells only a friend
        CompoundTag r = rec(village, seen.getUUID(), partner);
        r.putDouble("rumour", r.getDouble("rumour") + 12);
        witness.persona().remember(witness.level().getDayTime() / 24000L, "I told " + nameOf(village, partner) + " I saw " + seen.displayNameCap() + " with " + with, 2);
        Accounts.dirty();
    }

    /**
     * A married player seen giving a gift to a folk who is fond of it, not its spouse (Witness.seen): a witness who is a
     * friend of the spouse tells it, once a day. Nobody who knows the spouse saw: nothing.
     */
    static void playerSeen(ServerLevel level, Player p, VillageFolkEntity other, List<VillageFolkEntity> witnesses) {
        UUID village = other.ownerId();
        if (village == null) return;
        UUID spouse = PlayerFamily.spouse(village, p.getUUID());
        if (spouse == null || spouse.equals(other.getUUID()) || other.persona().affinity(p.getUUID()) < 40) return;
        long day = level.getDayTime() / 24000L;
        CompoundTag r = rec(village, spouse, p.getUUID());
        if (r.getLong("rumourDay") == day) return;
        for (VillageFolkEntity w : witnesses) {
            if (w.getUUID().equals(spouse) || w.life().affinity(spouse) < Social.FRIEND) continue;
            r.putDouble("rumour", r.getDouble("rumour") + 12);
            r.putLong("rumourDay", day);
            r.putBoolean("player", true);
            w.persona().remember(day, "I told " + nameOf(village, spouse) + " I saw " + p.getName().getString() + " give " + other.displayNameCap() + " a present", 2);
            Accounts.dirty();
            return;
        }
    }

    static String nameOf(UUID village, UUID who) {
        VillageFolkEntity f = Homes.loaded(village, who);
        return f == null ? "their partner" : f.displayNameCap();
    }

    // ------------------------------------------------------------------ a player's marriage

    /** A folk married to a player: neglect, money, rumours; rows when it is bad; and if it goes on, it leaves. */
    static void playerCouple(ServerLevel level, UUID village, VillageFolkEntity f, UUID player, long day) {
        CompoundTag r = rec(village, f.getUUID(), player);
        r.putBoolean("player", true);
        r.putString("a", f.displayNameCap());
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(player);
        r.putString("b", p != null ? p.getGameProfile().getName() : r.getString("b"));
        if (p != null && p.level() == level && p.distanceToSqr(f) < 160 * 160) r.putLong("seen", day);
        if (!r.contains("seen")) r.putLong("seen", day);
        double s = r.getDouble("s");
        List<String> why = new ArrayList<>();
        double up = 0;
        long away = day - Math.max(r.getLong("seen"), r.getLong("word"));
        if (away > 3) { up += Math.min(6, away - 2); why.add("you've been away"); }
        else if (day - r.getLong("word") > 4 && day - r.getLong("since") > 4) { up += 1.5; why.add("hardly a word from you"); }
        if (f.purse() < 3) { up += 1; why.add("money's short"); }
        if (outOfWork(f)) { up += 1; why.add("out of work"); }
        double rumour = r.getDouble("rumour");
        if (rumour > 0) { up += rumour; why.add("talk of another"); r.putDouble("rumour", 0); }
        double down = 1.5 + r.getDouble("eased");
        r.putDouble("eased", 0);
        s = Math.max(0, Math.min(100, s + up - down));
        r.putDouble("s", s);
        r.put("why", strings(why));
        if (s >= ROWS && Math.floorMod(f.getUUID().hashCode() + day, 3) == 0 && p != null && p.distanceToSqr(f) < 16 * 16) {
            Random rnd = new Random(f.getUUID().hashCode() + day);
            FolkTalk.speak(f, ROW_LINES[rnd.nextInt(ROW_LINES.length)]);
            Accounts.add(r, "rows", 1);
            for (VillageFolkEntity w : level.getEntitiesOfClass(VillageFolkEntity.class, f.getBoundingBox().inflate(12), x -> x != f && x.isAlive()))
                w.persona().remember(day, "I heard " + f.displayNameCap() + " and " + r.getString("b") + " having words", 1);
        }
        r.putInt("high", s >= PARTS ? r.getInt("high") + 1 : 0);
        if (r.getInt("high") >= PLAYER_PART_DAYS && !newborn(village, f, null)) playerParts(level, village, f, player, p, r, day);
    }

    /** A player's spouse leaves: the marriage ends, it moves out of the player's home, the children stay with it. */
    static void playerParts(ServerLevel level, UUID village, VillageFolkEntity f, UUID player, @Nullable ServerPlayer p, CompoundTag r, long day) {
        PlayerFamily.put(village, player, "spouse", "");
        PlayerFamily.put(village, player, "parted", Long.toString(day));
        PlayerFamily.put(village, player, "partedFrom", f.displayNameCap());
        f.life().widowed();
        String moved = Homes.homeOf(f) != null ? "its own house" : moveOut(level, village, f, day);
        List<VillageFolkEntity> kids = children(village, f, null);
        r.putBoolean("parted", true);
        r.putLong("partedDay", day);
        f.persona().remember(day, "I left " + r.getString("b") + ". It wasn't working.", 6);
        for (java.util.Map.Entry<UUID, Social.Bond> e : f.life().bonds.entrySet()) {
            if (e.getValue().affinity < Social.FRIEND) continue;
            VillageFolkEntity friend = Homes.loaded(village, e.getKey());
            if (friend != null) friend.persona().remember(day, f.displayNameCap() + " told me they've left " + r.getString("b"), 2);
        }
        if (p != null) {
            Justice.notice(p, f.displayNameCap() + " has left", FolkTalk.pick(level.getRandom(),
                    f.displayNameCap() + " has moved to " + moved + ". " + (kids.isEmpty() ? "" : "The children are with them."),
                    "The note on the table says " + f.displayNameCap() + " has gone to " + moved + ". It is short and polite.",
                    f.displayNameCap() + " packed a bag and went to " + moved + ". Nobody shouted. That was almost worse.",
                    "It's over: " + f.displayNameCap() + " lives at " + moved + " now." + (kids.isEmpty() ? "" : " The children went too."),
                    f.displayNameCap() + " says it has been coming for a while, and has gone to " + moved + ".",
                    "You come home to fewer coats on the hook. " + f.displayNameCap() + " is at " + moved + " now."),
                "You can still talk with them. Things mend, sometimes.");
        }
        LOG.info("[MCA-STRAIN] {}: {} left the player {} ({})", Villages.name(village), f.displayNameCap(), r.getString("b"), r.getList("why", Tag.TAG_STRING));
        Accounts.dirty();
    }

    /** Something the player did that eases it: a kind word (once a day), a gift, an apology, the priest. */
    public static void attention(VillageFolkEntity f, Player p, double by, String what) {
        UUID village = f.ownerId();
        if (village == null || !PlayerFamily.isSpouse(f, p)) return;
        long day = f.level().getDayTime() / 24000L;
        CompoundTag r = rec(village, f.getUUID(), p.getUUID());
        r.putBoolean("player", true);
        r.putDouble("eased", r.getDouble("eased") + by);
        r.putLong("word", day);
        r.putString("lastEased", what);
        Accounts.dirty();
    }

    /** The talk at home with a player spouse: "How are things at home?", "I'm sorry", "Let's see the priest"; null otherwise. */
    @Nullable
    public static String talk(VillageFolkEntity f, Player p, String text) {
        UUID village = f.ownerId();
        if (village == null || text == null || !PlayerFamily.isSpouse(f, p)) return null;
        String lower = text.toLowerCase(Locale.ROOT);
        long day = f.level().getDayTime() / 24000L;
        CompoundTag r = rec(village, f.getUUID(), p.getUUID());
        double s = r.getDouble("s");
        Random rnd = new Random(f.getUUID().hashCode() + day);
        if (lower.contains("how was your day")) {                           // the old button: a kind word, once a day (and PlayerFamily answers)
            if (r.getLong("kind") != day) { r.putLong("kind", day); attention(f, p, 4, "a kind word"); }
            return null;
        }
        if (lower.contains("things at home")) {
            List<String> why = new ArrayList<>();
            for (Tag x : r.getList("why", Tag.TAG_STRING)) why.add(x.getAsString());
            String because = why.isEmpty() ? "" : " " + capital(String.join(", ", why)) + ".";
            if (s < 20) return pick(rnd, "Fine. Good, even.", "We're all right, you and me.", "No complaints. Don't let it go to your head.",
                "Better than fine.", "Quiet. The good kind.", "All well at home.");
            if (s < ROWS) return pick(rnd, "Could be better." + because, "We manage." + because, "It's been a long week." + because,
                "I'm tired, that's all." + because, "Not bad. Not good." + because, "Ask me tomorrow." + because);
            return pick(rnd, "Do you really want to know?" + because, "Not well." + because, "We need to talk. Properly." + because,
                "I can't keep doing this on my own." + because, "Things aren't right, and you know it." + because, "Honestly? Bad." + because);
        }
        if (lower.contains("i'm sorry") && lower.contains("mend")) {
            if (day - r.getLong("sorry") < 2) return pick(rnd, "You said that yesterday.", "I heard you the first time.", "Words are cheap. Show me.",
                "Give it time.", "I know you are.", "Let's see, shall we?");
            r.putLong("sorry", day);
            attention(f, p, s >= 40 ? 10 : 3, "an apology");
            return pick(rnd, "...All right. Thank you for saying it.", "I'm sorry too.", "It helps, hearing it.", "Let's try. Both of us.",
                "Come here.", "That's a start.");
        }
        if (lower.contains("see the priest")) {
            if (Villages.builtAt(village, "chapel") == null) return "There's no chapel here to go to. We'll have to talk it out ourselves.";
            if (day - r.getLong("counsel") < COUNSEL_EVERY) return pick(rnd, "We saw the priest this week already.", "Once a week is plenty.",
                "Next week, maybe.", "Let's see how we do first.", "Not again so soon.", "The priest has other folk to see to.");
            r.putLong("counsel", day);
            attention(f, p, 15, "the priest's counsel");
            return pick(rnd, "Yes. Let's go together.", "All right. It can't hurt.", "The priest was kind. Said we should listen more. Both of us.",
                "We'll go after the service.", "Good idea. I mean it.", "I'd like that.");
        }
        return null;
    }

    /** The player's page: how things are at home, and why (PlayerFamily.lifeRows). */
    public static String homeLine(UUID village, UUID folk, UUID player) {
        CompoundTag r = book(village).getCompound(key(folk, player));
        double s = r.getDouble("s");
        List<String> why = new ArrayList<>();
        for (Tag x : r.getList("why", Tag.TAG_STRING)) why.add(x.getAsString());
        String word = s < 20 ? "happy" : s < ROWS ? "strained" : s < PARTS ? "badly strained: rows" : "close to breaking";
        return "Things at home: " + word + " (" + (int) s + ")" + (why.isEmpty() ? "" : ", " + String.join(", ", why))
            + (r.getString("lastEased").isEmpty() ? "" : "; eased lately by " + r.getString("lastEased")) + ".";
    }

    // ------------------------------------------------------------------ helpers

    static ListTag strings(List<String> l) {
        ListTag t = new ListTag();
        for (String s : l) t.add(StringTag.valueOf(s));
        return t;
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String pick(Random r, String... options) {
        return options[r.nextInt(options.length)];
    }

    // ------------------------------------------------------------------ tests

    public static void morningForTests(ServerLevel level, Villages.Village v) {
        book(v.id()).remove("day");
        morning(level, v, level.getDayTime() / 24000L);
    }

    public static void setForTests(UUID village, UUID a, UUID b, double s, int high) {
        CompoundTag r = rec(village, a, b);
        r.putDouble("s", s);
        r.putInt("high", high);
        Accounts.dirty();
    }

    /** Tests: a folk married to a player, as the wedding leaves them (PlayerFamily.wed without the ceremony). */
    public static void marryForTests(UUID village, VillageFolkEntity f, Player p, long day) {
        PlayerFamily.put(village, p.getUUID(), "spouse", f.getUUID().toString());
        PlayerFamily.put(village, p.getUUID(), "spouseName", f.displayNameCap());
        PlayerFamily.put(village, p.getUUID(), "wedDay", Long.toString(day));
        f.life().partnerWith(p.getUUID(), p.getName().getString());
    }

    public static CompoundTag recordForTests(UUID village, UUID a, UUID b) {
        return book(village).getCompound(key(a, b)).copy();
    }
}
