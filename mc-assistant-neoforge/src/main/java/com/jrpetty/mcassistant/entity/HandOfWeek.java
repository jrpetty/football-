package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [work97] The hand of the week: on a Monday morning the town names whoever put in the best week, one of its folk or a player
 * of its register, and says so.
 * <ul>
 * <li><b>How it is reckoned.</b> A folk's work is its experience earned at it (awardXp) from one Monday to the next, against
 *     the others of its own trade: a miner's hundred blocks and a healer's three patients are not to be added up, so what
 *     counts is how much more it did than its mates. A player's is its shifts (three at the least) and their stars.</li>
 * <li><b>Taking turns.</b> Nobody of the last {@link #REST} named is named again.</li>
 * <li><b>What it brings.</b> Five coins out of the treasury, if it can spare them; the news in the chronicle and the week's
 *     page; and the folk speak of it, to a player's face too, all that week.</li>
 * </ul>
 * Kept in the town's notes ("hand.week"), and each folk's and player's own count with it.
 */
@EventBusSubscriber(modid = "mc_assistant")
public final class HandOfWeek {

    private HandOfWeek() {}

    /** The purse; the fewest grown folk in work for a town to bother; how many of the last named wait their turn; a player's fewest shifts. */
    static final int PURSE = 5, FEWEST = 6, REST = 4, SHIFTS = 3;
    private static final String WEEK = "hand.week", PAST = "hand.past", KEY = "mca_week";

    /** Who it is: the week it was named for, who, the name, a player or not, and what for. */
    record Hand(long week, UUID who, String name, boolean player, String why) {}

    // ------------------------------------------------------------------ the count

    /** Work done by a folk, as it earns its experience by it. */
    static void worked(VillageFolkEntity f, int amount) {
        if (amount <= 0 || f.level().isClientSide || f.stationTask() == StationTask.NONE) return;
        long week = f.level().getDayTime() / 24000L / 7L;
        CompoundTag t = f.getPersistentData().getCompound(KEY);
        roll(t, week);
        t.putInt("x", t.getInt("x") + Math.min(50, amount));
        f.getPersistentData().put(KEY, t);
    }

    /** A shift of a player's done in this town (WorkWorth.write). */
    static void shift(CompoundTag record, long day, double stars, String name) {
        CompoundTag t = Belonging.sub(record, "week");
        t.putString("n", name);
        roll(t, day / 7L);
        t.putInt("x", t.getInt("x") + 1);
        t.putDouble("s", t.getDouble("s") + stars);
    }

    /** A new week begun: the count of the one before kept beside it. */
    private static void roll(CompoundTag t, long week) {
        if (t.contains("w") && t.getLong("w") == week) return;
        boolean next = t.contains("w") && t.getLong("w") == week - 1;
        t.putInt("px", next ? t.getInt("x") : 0);
        t.putDouble("ps", next ? t.getDouble("s") : 0);
        t.putLong("w", week);
        t.putInt("x", 0);
        t.putDouble("s", 0);
    }

    private static int count(CompoundTag t, long week) {
        return !t.contains("w") ? 0 : t.getLong("w") == week ? t.getInt("x") : t.getLong("w") == week + 1 ? t.getInt("px") : 0;
    }

    private static double stars(CompoundTag t, long week) {
        return !t.contains("w") ? 0 : t.getLong("w") == week ? t.getDouble("s") : t.getLong("w") == week + 1 ? t.getDouble("ps") : 0;
    }

    // ------------------------------------------------------------------ Monday morning

    static void morning(ServerLevel level, Villages.Village v, long day) {
        if (day < 7 || day % 7 != 0) return;
        long week = day / 7 - 1;
        Hand was = named(v.id());
        if (was != null && was.week() >= week) return;
        Hand h = choose(v.id(), week);
        if (h != null) name(level, v, h, day);
    }

    /** The best week's work, or null in a town too small for it, or with nobody's work to speak of. */
    @Nullable
    static Hand choose(UUID village, long week) {
        String past = past(village);
        Map<StationTask, int[]> trades = new EnumMap<>(StationTask.class);
        List<VillageFolkEntity> hands = new ArrayList<>();
        int all = 0;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || !f.isAlive() || f.stationTask() == StationTask.NONE) continue;
            int x = count(f.getPersistentData().getCompound(KEY), week);
            hands.add(f);
            all += x;
            int[] t = trades.computeIfAbsent(f.stationTask(), k -> new int[2]);
            t[0] += x;
            t[1]++;
        }
        if (hands.size() < FEWEST) return null;
        double mean = all / (double) hands.size(), best = 0;
        Hand out = null;
        for (VillageFolkEntity f : hands) {
            int x = count(f.getPersistentData().getCompound(KEY), week);
            if (x <= 0 || past.contains(f.getUUID().toString())) continue;
            int[] t = trades.get(f.stationTask());
            // Against its mates at the trade; with none to speak of, against the town, and never so far ahead of it.
            double score = t[1] >= 3 ? x / Math.max(1.0, t[0] / (double) t[1]) : Math.min(1.4, x / Math.max(1.0, mean));
            if (score > best) {
                best = score;
                out = new Hand(week, f.getUUID(), f.displayNameCap(), false, f.stationTask().title.toLowerCase(java.util.Locale.ROOT));
            }
        }
        for (UUID p : Belonging.residents(village)) {
            CompoundTag t = Belonging.peekTown(p, village);
            if (t == null || !t.contains("work") || past.contains(p.toString())) continue;
            CompoundTag w = t.getCompound("work").getCompound("week");
            int n = count(w, week);
            double avg = n == 0 ? 0 : stars(w, week) / n;
            if (n < SHIFTS || avg < WorkWorth.FAIR) continue;
            double score = 1.0 + 0.2 * (n - 2) + 0.5 * (avg - WorkWorth.FAIR);
            if (score > best) {
                best = score;
                out = new Hand(week, p, w.getString("n"), true, n + " good shifts");
            }
        }
        return out;
    }

    /** Named: the purse, the news, the memory of it. */
    private static void name(ServerLevel level, Villages.Village v, Hand h, long day) {
        UUID id = v.id();
        String past = past(id);
        List<String> l = new ArrayList<>(past.isEmpty() ? List.of() : List.of(past.split(",")));
        l.add(h.who().toString());
        while (l.size() > REST) l.remove(0);
        Ledger.note(id, PAST, String.join(",", l));
        Ledger.note(id, WEEK, h.week() + "|" + h.who() + "|" + (h.player() ? "p" : "f") + "|" + h.name().replace('|', ' ') + "|" + h.why().replace('|', ' '));
        Villages.tell(id, day, h.name() + " was named the hand of the week, " + (h.player() ? "for " + h.why() : "best of the week at the " + h.why() + "'s trade"));
        boolean spare = Ledger.coins(id) >= PURSE * 8L;
        if (h.player()) {
            Belonging.town(h.who(), id).putBoolean("handPurse", true);
            Belonging.dirty();
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(h.who());
            if (p != null) give(p, id);
        } else if (level.getEntity(h.who()) instanceof VillageFolkEntity f) {
            int coins = spare ? Ledger.takeCoins(id, PURSE) : 0;
            if (coins > 0) {
                Economy.spent(id, coins);
                f.earn(coins);
            }
            f.persona().remember(day, "the town named me its hand of the week", 5);
            f.persona().gotAGift(day, "the town");
        }
        for (ServerPlayer p : level.players()) {
            if (p.getUUID().equals(h.who()) || !Belonging.registered(id, p.getUUID())) continue;
            p.sendSystemMessage(Component.literal(Villages.name(id) + "'s hand of the week: " + h.name() + ", " + (h.player() ? "for " + h.why() : "the " + h.why()) + ".")
                .withStyle(ChatFormatting.GOLD));
        }
    }

    /** The purse into a player's hand, the morning it is named or when it is next in the game. */
    private static void give(ServerPlayer p, UUID village) {
        CompoundTag t = Belonging.town(p.getUUID(), village);
        if (!t.getBoolean("handPurse")) return;
        t.remove("handPurse");
        Belonging.dirty();
        String town = Villages.name(village);
        int paid = Ledger.coins(village) >= PURSE * 8L ? Earnings.fromTreasury(p, village, PURSE, Earnings.Source.SHIFT, town, "the hand of the week's purse") : 0;
        Standing.stir(village, p.getUUID());
        for (AssistantEntity a : Villages.folkOf(village)) if (a instanceof VillageFolkEntity f && !f.isBaby()) f.persona().feelFor(p.getUUID(), p.getGameProfile().getName(), 1);
        String said = town + " has named you its hand of the week." + (paid > 0 ? " " + paid + " coins from the treasury, and the town's thanks." : " There's no coin to spare for it, but they meant it.");
        p.sendSystemMessage(Component.literal(said).withStyle(ChatFormatting.GOLD));
        WorkLife.toast(p, "Hand of the week in " + town);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        for (UUID town : Belonging.townsOf(p.getUUID())) {
            CompoundTag t = Belonging.peekTown(p.getUUID(), town);
            if (t != null && t.getBoolean("handPurse") && Villages.get(town) != null) give(p, town);
        }
    }

    // ------------------------------------------------------------------ told

    private static String past(UUID village) {
        String s = Ledger.note(village, PAST);
        return s == null ? "" : s;
    }

    /** The last named, or null. */
    @Nullable
    static Hand named(@Nullable UUID village) {
        String s = village == null ? null : Ledger.note(village, WEEK);
        if (s == null || s.isEmpty()) return null;
        String[] p = s.split("\\|", 5);
        if (p.length < 5) return null;
        try {
            return new Hand(Long.parseLong(p[0]), UUID.fromString(p[1]), p[3], p[2].equals("p"), p[4]);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** This week's (named for the week just gone), or null. */
    @Nullable
    static Hand now(@Nullable UUID village, long day) {
        Hand h = named(village);
        return h != null && h.week() == day / 7 - 1 ? h : null;
    }

    /** A word to a player named this week, one hello in three; null for the usual. */
    @Nullable
    static String hello(VillageFolkEntity f, Player p, RandomSource r) {
        Hand h = now(f.ownerId(), f.level().getDayTime() / 24000L);
        if (h == null || r.nextInt(3) != 0) return null;
        String you = Belonging.first(p);
        if (h.who().equals(p.getUUID())) {
            return f.isBaby() ? FolkTalk.pick(r, "You won the week!", "Mum says I should work like you.", "Are you the famous one?")
                : FolkTalk.pick(r, "Hand of the week. I'd have voted for me, but fair enough.", "There they are. Hand of the week.", "Well earned, " + you + ".",
                    "They picked right for once, " + you + ".", "Don't let it slow you down, " + you + ".", "Hand of the week, and still out working. Typical.",
                    "Morning, " + you + ". I told them it'd be you.");
        }
        if (h.who().equals(f.getUUID())) {
            return FolkTalk.pick(r, "Hand of the week. I don't like to mention it.", "You're talking to the hand of the week. It'll pass.",
                "They gave me a purse for doing my job. I'm not complaining.", "Hand of the week, " + you + ". I've not told many. Forty, maybe.",
                "I got a purse and a sore back. Worth it.", "Somebody noticed, " + you + ". First time for everything.");
        }
        return null;
    }

    /** For the week's page: {name, what for}, or null. */
    @Nullable
    static String[] line(UUID village, long day) {
        Hand h = now(village, day);
        return h == null ? null : new String[]{ h.name(), h.player() ? "For " + h.why() + " last week." : "The best week's work at the " + h.why() + "'s trade." };
    }

    // ------------------------------------------------------------------ tests

    public static void workedForTests(VillageFolkEntity f, int xp) {
        for (int left = xp; left > 0; left -= 50) worked(f, Math.min(50, left));
    }

    public static void shiftsForTests(Player p, UUID village, long day, int n, double stars) {
        for (int i = 0; i < n; i++) shift(WorkWorth.record(p.getUUID(), village), day, stars, Belonging.called(p));
        Belonging.dirty();
    }

    public static void morningForTests(ServerLevel level, Villages.Village v, long day) {
        morning(level, v, day);
    }

    /** "name|player or folk|what for" of the last named, or "". */
    public static String namedForTests(UUID village) {
        Hand h = named(village);
        return h == null ? "" : h.name() + "|" + (h.player() ? "player" : "folk") + "|" + h.why();
    }
}
