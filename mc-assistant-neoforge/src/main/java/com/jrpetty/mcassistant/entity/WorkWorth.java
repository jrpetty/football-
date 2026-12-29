package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.AgeTrack;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * [worth93] What a player's work did for the town, and who noticed.
 *
 * <p>Each shift keeps a tally of what really came of it: the goods that went into the stores, the folk served or seen to, the
 * buildings its blocks went into, the monsters put down. At its end that is told in plain figures ("14 wheat and 6 carrots to
 * the stores: a day's eating for 5 folk"), beside what the town still wants of it for its next age. Nothing is estimated
 * that was not counted.
 *
 * <p>And it is noticed. For a fair shift's work (three stars or better) the boss thinks a little better of the player, once a
 * day; up to three folk who could see them at it remember it, as they remember anything they see (Witness), and may bring it
 * up. The town keeps the player's record of work (Belonging), which the Jobs page shows, and marks the round numbers.
 */
public final class WorkWorth {

    private WorkWorth() {}

    /** The stars (average) a shift needs to be noticed, and how many of those about remember it. */
    static final double FAIR = 3.0, FINE = 4.3;
    static final int SEEN_BY = 3, NEAR = 16;
    /** The shifts in one town that are marked. */
    static final int[] MARKS = { 1, 5, 10, 25, 50, 100, 200 };

    /** One shift's tally. */
    static final class Tally {
        final Map<Item, Integer> goods = new LinkedHashMap<>();
        final Map<String, Integer> served = new LinkedHashMap<>();
        final Map<String, Integer> places = new LinkedHashMap<>();
        int kills, plates;
    }

    // ------------------------------------------------------------------ the tally

    /** Goods that went where the work was for: the stores, a workshop's chest, or (on commission) the hand's own pack. */
    static void brought(@Nullable Player p, ItemStack st) {
        if (p == null || st.isEmpty()) return;
        Shifts.Shift s = Shifts.of(p);
        if (s != null) s.tally.goods.merge(st.getItem(), st.getCount(), Integer::sum);
        // [became99] The town follows what comes of it (a hauler's load is the town's own; a commission's goods are followed as they are handed in).
        if (s != null && s.at() != ShiftRole.HAUL && s.at() != ShiftRole.BUILD && !(WorkLife.commissioned(p) && WorkLife.produce(s.at()))) WorkBecame.brought(p, s.village, st);
        if (s != null && p instanceof ServerPlayer sp) FirmHands.forTheFirm(sp, s, st);   // [firm95] a firm's hand works for the firm
    }

    /** A task done: who it was for, where it went. */
    static void did(Shifts.Shift s, Shifts.Task t, double units, @Nullable VillageFolkEntity customer) {
        Tally y = s.tally;
        String who = customer != null ? customer.displayNameCap() : s.at() == ShiftRole.HEALER || s.at() == ShiftRole.COUNTER ? t.who : "";
        if (!who.isEmpty()) y.served.merge(who, 1, Integer::sum);
        if ((s.at() == ShiftRole.BUILD || s.at() == ShiftRole.HAUL) && !t.who.isEmpty()) y.places.merge(t.who, (int) Math.max(1, Math.round(units)), Integer::sum);
        if (s.at() == ShiftRole.WAITER || s.at() == ShiftRole.COOK) y.plates++;
        if (t.kind.equals("killed")) y.kills++;
    }

    /** The tasks of a shift that were done, not spoilt. */
    static int good(Shifts.Shift s) {
        return Math.max(0, s.tasks - s.failed);
    }

    // ------------------------------------------------------------------ in plain figures

    /** What the shift did, a line or two: what was brought in or who was served, and what the town makes of it. */
    static List<String> lines(ServerLevel level, ServerPlayer p, Shifts.Shift s) {
        List<String> out = new ArrayList<>();
        if (good(s) <= 0) return out;
        Tally y = s.tally;
        boolean own = WorkLife.commissioned(p) && WorkLife.produce(s.role);
        switch (s.role) {
            case COUNTER, HEALER -> {
                if (!y.served.isEmpty()) out.add((s.role == ShiftRole.HEALER ? "You saw to " : "You served ") + names(y.served) + ".");
            }
            case WAITER, COOK -> out.add(y.plates + (y.plates == 1 ? " plate" : " plates") + (s.role == ShiftRole.COOK ? " cooked and out to the tables" : " to the right table")
                + (y.served.isEmpty() ? "." : ": " + names(y.served) + (y.served.size() == 1 ? " ate." : " all ate.")));
            case BUILD -> {
                for (Map.Entry<String, Integer> e : y.places.entrySet()) {
                    out.add(e.getValue() + (e.getValue() == 1 ? " block" : " blocks") + " laid at the " + e.getKey() + ". They stay when you've gone.");
                    if (out.size() >= 2) break;
                }
            }
            case HAUL -> {
                for (Map.Entry<String, Integer> e : y.places.entrySet()) {
                    out.add("The " + e.getKey() + " has its makings: " + e.getValue() + (e.getValue() == 1 ? " load" : " loads") + " in.");
                    if (out.size() >= 2) break;
                }
            }
            case WATCH -> {
                int posts = Math.max(0, good(s) - y.kills);
                out.add(posts + (posts == 1 ? " post" : " posts") + " walked" + (y.kills > 0 ? ", and " + y.kills + (y.kills == 1 ? " monster" : " monsters") + " put down" : "")
                    + ". Trouble keeps off a street the watch has just walked.");
            }
            case WAGON -> out.add("The town's wagon is " + (int) Math.max(1, s.units) + (s.units < 1.5 ? " step" : " steps") + " sounder, and can take the road again sooner.");
            case DECK -> out.add(good(s) + (good(s) == 1 ? " job" : " jobs") + " about the ship done: she's nearer ready to sail.");
            default -> {
                String goods = goods(y.goods);
                if (!goods.isEmpty()) out.add(own ? "Yours to hand in: " + goods + "." : (s.role == ShiftRole.CRAFT && s.lentDone == 0 ? "Made for the town: " : "Into the stores: ") + goods + ".");
                int meals = meals(y.goods);
                if (meals > 0) {
                    int fed = Math.max(1, Math.round(meals / (float) Blockades.MEALS));
                    out.add("That's " + meals + (meals == 1 ? " meal" : " meals") + (meals < Blockades.MEALS ? "." : ": a day's eating for " + fed + " folk.")
                        + (own ? "" : larder(level, s.village)));
                }
                int logs = count(y.goods, st -> st.is(net.minecraft.tags.ItemTags.LOGS));
                if (logs > 0) out.add(logs + (logs == 1 ? " log is " : " logs are ") + logs * 4 + " planks for the builders.");
            }
        }
        if (s.lentDone > 0) {                                               // [work97] and where it was lent
            String where = s.role == ShiftRole.BUILD || s.role == ShiftRole.HAUL || y.places.isEmpty() ? "" : " at the " + String.join(", the ", y.places.keySet());
            out.add("With nothing at your own work you lent a hand" + where + ": " + s.lentDone + (s.lentDone == 1 ? " job" : " jobs") + " the town didn't have to find somebody for.");
        }
        String next = own ? "" : towardTheAge(level, s);
        if (!next.isEmpty() && out.size() < 3) out.add(next);
        return out;
    }

    /** " The town has 3 days' food put by." */
    private static String larder(ServerLevel level, UUID town) {
        double d = Blockades.foodDays(level, town);
        int n = (int) Math.floor(d);
        return n <= 0 ? " The larder's under a day's food, so it matters." : " The town has " + n + (n == 1 ? " day's" : " days'") + " food put by.";
    }

    /** What the town still wants, of the sort this work brings, for its next age: "Timber for the next age: 140 / 288." */
    private static String towardTheAge(ServerLevel level, Shifts.Shift s) {
        List<Villages.Task> of = switch (s.role) {
            case FARM, FISH, BAKE -> List.of(Villages.Task.FOOD);
            case WOOD -> List.of(Villages.Task.LOGS);
            case MINE -> List.of(Villages.Task.STONE, Villages.Task.COAL, Villages.Task.IRON);
            case SMELT -> List.of(Villages.Task.IRON);
            default -> List.of();
        };
        if (of.isEmpty()) return "";
        for (Villages.AgeWant w : Villages.ageWants(level, s.village)) {
            if (!of.contains(w.task()) || w.row().met() || w.row().kind() != AgeTrack.Kind.STOCK) continue;
            return w.row().label() + " for the next age: " + w.row().amounts() + ".";
        }
        return "";
    }

    /** Meals in these goods: what can be eaten, and the bread there is in the wheat. */
    static int meals(Map<Item, Integer> goods) {
        int n = 0;
        for (Map.Entry<Item, Integer> e : goods.entrySet()) {
            if (e.getKey() == Items.WHEAT) n += e.getValue() / 3;
            else if (new ItemStack(e.getKey()).has(DataComponents.FOOD)) n += e.getValue();
        }
        return n;
    }

    private static int count(Map<Item, Integer> goods, java.util.function.Predicate<ItemStack> what) {
        int n = 0;
        for (Map.Entry<Item, Integer> e : goods.entrySet()) if (what.test(new ItemStack(e.getKey()))) n += e.getValue();
        return n;
    }

    /** "14 wheat, 6 carrots and 2 more sorts": the most of it first; seeds are left out of it. */
    static String goods(Map<Item, Integer> goods) {
        List<Map.Entry<Item, Integer>> l = new ArrayList<>(goods.entrySet());
        l.removeIf(e -> new ItemStack(e.getKey()).is(net.neoforged.neoforge.common.Tags.Items.SEEDS) && l.size() > 1);
        l.sort(Comparator.comparingInt(e -> -e.getValue()));
        List<String> words = new ArrayList<>();
        for (int i = 0; i < Math.min(3, l.size()); i++) words.add(Goods.words(new ItemStack(l.get(i).getKey()), l.get(i).getValue()));
        if (l.size() > 3) words.add((l.size() - 3) + (l.size() == 4 ? " other thing" : " other things"));
        return and(words);
    }

    private static String names(Map<String, Integer> who) {
        List<String> words = new ArrayList<>();
        for (String n : who.keySet()) {
            if (words.size() >= 3) break;
            words.add(n);
        }
        int more = who.size() - words.size();
        if (more > 0) words.add(more + (more == 1 ? " other" : " others"));
        return and(words);
    }

    static String and(List<String> l) {
        if (l.isEmpty()) return "";
        if (l.size() == 1) return l.get(0);
        return String.join(", ", l.subList(0, l.size() - 1)) + " and " + l.get(l.size() - 1);
    }

    // ------------------------------------------------------------------ the town's record of it

    static CompoundTag record(UUID player, UUID town) {
        return Belonging.sub(Belonging.town(player, town), "work");
    }

    /** The shift into the town's record. Returns how many the player has worked here. */
    private static int write(ServerPlayer p, Shifts.Shift s, double avg) {
        CompoundTag r = record(p.getUUID(), s.village);
        CompoundTag of = Belonging.sub(r, s.role.id);
        of.putInt("n", of.getInt("n") + 1);
        of.putDouble("u", of.getDouble("u") + s.units);
        of.putInt("stars", of.getInt("stars") + (int) Math.round(avg * 10));
        int all = r.getInt("all") + 1;
        r.putInt("all", all);
        r.putInt("meals", r.getInt("meals") + meals(s.tally.goods));
        r.putInt("served", r.getInt("served") + s.tally.served.values().stream().mapToInt(Integer::intValue).sum());
        r.putInt("kills", r.getInt("kills") + s.tally.kills);
        HandOfWeek.shift(r, p.level().getDayTime() / 24000L, avg, Belonging.called(p));   // [work97]
        Belonging.dirty();
        return all;
    }

    /** The player's record of work in this town, for the Jobs page: a line a role, most worked first; empty for none. */
    static List<String> recordLines(UUID player, UUID town) {
        List<String> out = new ArrayList<>();
        CompoundTag t = Belonging.peekTown(player, town);
        if (t == null || !t.contains("work")) return out;
        CompoundTag r = t.getCompound("work");
        List<ShiftRole> roles = new ArrayList<>();
        for (ShiftRole role : ShiftRole.values()) if (r.getCompound(role.id).getInt("n") > 0) roles.add(role);
        if (roles.isEmpty()) return out;
        roles.sort(Comparator.comparingInt(x -> -r.getCompound(x.id).getInt("n")));
        for (ShiftRole role : roles) {
            CompoundTag of = r.getCompound(role.id);
            int n = of.getInt("n"), stars = Math.round(of.getInt("stars") / (float) n);
            JobCards.Measure m = JobCards.MEASURES.get(role);
            int u = (int) Math.round(of.getDouble("u"));
            out.add(role.title + ": " + n + (n == 1 ? " shift" : " shifts") + (m == null ? "" : ", " + u + " " + (u == 1 ? m.one() : m.many()))
                + String.format(Locale.ROOT, ", %d.%d stars.", stars / 10, stars % 10));
        }
        List<String> sum = new ArrayList<>();
        if (r.getInt("meals") > 0) sum.add(r.getInt("meals") + " meals brought in");
        if (r.getInt("served") > 0) sum.add(r.getInt("served") + " folk served or seen to");
        if (r.getInt("kills") > 0) sum.add(r.getInt("kills") + " monsters put down");
        if (!sum.isEmpty()) out.add("In all: " + and(sum) + ".");
        return out;
    }

    // ------------------------------------------------------------------ who noticed

    /** "in the fields": where the shift was put in, as a folk who saw it would say. */
    static String where(ShiftRole r) {
        return switch (r) {
            case FARM -> "in the fields";
            case WOOD -> "in the woods";
            case SHEAR -> "at the pen";
            case MINE -> "down the mine";
            case FISH -> "at the water";
            case SMELT -> "at the furnaces";
            case CRAFT -> "at the workshop";
            case HAUL -> "hauling for the stores";
            case COUNTER -> "behind the counter";
            case WAITER -> "waiting tables";
            case COOK -> "in the kitchen";
            case BAKE -> "at the bakery";
            case BUILD -> "with the builders";
            case HEALER -> "with the sick";
            case WAGON -> "at the wagon yard";
            case WATCH -> "on the watch";
            case DECK -> "on deck";
        };
    }

    private static final String[] BOSS = {
        "Good shift. The town's the better for it.", "That needed doing. Thanks.", "You pulled your weight today.",
        "I'll remember that. Good hands are scarce.", "Decent work. There's more tomorrow, if you want it.",
        "That's a load off. Thank you.", "I could get used to that." };
    private static final String[] BOSS_FINE = {
        "I'd have been pleased with half that.", "That's how it's done. I might show the others.", "Best I've had in a while.",
        "You've done this before. No? Could've fooled me.", "Fine work. I don't say that often.", "Quick, and done right. I noticed." };
    private static final String[] MATE = {
        "Hard at it, I see.", "You put a shift in there.", "Saves the rest of us the job.", "Not afraid of work, then.",
        "That's more than some manage.", "We could use a few more like you.", "Get yourself something to eat. You've earned it." };

    private static String[] lineFor(ShiftRole r) {
        return switch (r) {
            case FARM, FISH, BAKE -> new String[]{ "That's supper sorted for somebody.", "The larder thanks you. So do I.", "Nobody goes hungry on a day like that." };
            case WOOD -> new String[]{ "The builders were asking after timber. Good.", "That'll be somebody's roof.", "Straight and stacked. Lovely." };
            case MINE, SMELT -> new String[]{ "The smith'll be glad of that.", "That's tools, that is.", "Good haul. Mind you wash." };
            case BUILD -> new String[]{ "Straight as a die. It'll outlast us both.", "You can tell people you built that.", "Plumb and true. Good." };
            case HEALER -> new String[]{ "They'll rest easier for it.", "Company's half the cure. Thank you.", "You've a kind way with them." };
            case WATCH -> new String[]{ "Quiet streets. That's the job done right.", "Folk slept because you didn't.", "Nothing to report's the best report." };
            case HAUL -> new String[]{ "They can get on now. Good.", "That's the bench stocked. Thanks.", "Nobody notices a hauler till there isn't one." };
            case COUNTER, WAITER, COOK -> new String[]{ "Not one of them complained. That's rare.", "The line kept moving. That's all I ask.", "They'll be back. That's down to you." };
            default -> new String[]{ "That's the job done right.", "Neat work.", "No complaints from me." };
        };
    }

    /** The folk the shift was worked under, if about: the firm's owner, the town's head of the trade; else null. */
    @Nullable
    static VillageFolkEntity boss(ServerLevel level, ServerPlayer p, Shifts.Shift s) {
        CompoundTag j = PlayerJobs.job(p);
        if (WorkLife.employee(p, s.village, s.role) && j.getString("employer").startsWith("firm:")) {
            Business b = Businesses.of(s.village, j.getString("employer").substring(5));
            VillageFolkEntity o = b == null ? null : Temperament.owner(s.village, b);
            if (o != null) return o;
        }
        VillageFolkEntity best = null;
        for (AssistantEntity a : Villages.folkOf(s.village)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || !s.role.bosses.contains(f.stationTask()) || f.stationTask() == AssistantEntity.StationTask.NONE) continue;
            if (best == null || f.distanceToSqr(p) < best.distanceToSqr(p)) best = f;
        }
        return best;
    }

    /**
     * The shift noticed: into the town's record; and for a fair one, once a day, the boss the warmer for it and up to three who
     * saw it remembering it. One of them says so, if near. What is said to the player ("" for nothing).
     */
    static String notice(ServerLevel level, ServerPlayer p, Shifts.Shift s, double avg) {
        if (good(s) <= 0) return "";
        int all = write(p, s, avg);
        long day = level.getDayTime() / 24000L;
        String town = Villages.name(s.village), me = p.getGameProfile().getName();
        String mark = "";
        for (int m : MARKS) {
            if (m != all) continue;
            mark = m == 1 ? "Your first shift in " + town + ". It's in the town's book." : m + " shifts worked in " + town + ". The town's kept count.";
            if (m >= 5) Villages.tell(s.village, day, me + " has now worked " + m + " shifts for the town");
            Villages.Village v = Villages.get(s.village);
            String street = m < 100 || v == null ? null : TownLife.honour(level, v, p.getUUID(), Belonging.called(p), "for a hundred shifts' work");   // [belong94]
            if (street != null) mark += " They've named a street after you: " + street + ".";
        }
        if (avg < FAIR || good(s) < 2 && s.units < 2) return mark;
        CompoundTag r = record(p.getUUID(), s.village);
        VillageFolkEntity boss = boss(level, p, s);
        boolean fresh = !r.contains("noticed") || r.getLong("noticed") != day;
        r.putLong("noticed", day);
        Belonging.dirty();
        String what = where(s.role);
        VillageFolkEntity speaker = null;
        if (boss != null) {
            Witness.dealt(boss, p, Witness.Kind.WORKED, what);
            if (fresh) boss.persona().feelFor(p.getUUID(), me, avg >= FINE ? 2 : 1);
            if (!boss.isSleeping() && boss.distanceToSqr(p) <= NEAR * NEAR) speaker = boss;
        }
        List<VillageFolkEntity> about = new ArrayList<>(level.getEntitiesOfClass(VillageFolkEntity.class, p.getBoundingBox().inflate(NEAR),
            f -> f != boss && !f.isBaby() && s.village.equals(f.ownerId()) && Witness.sees(f, p)));
        about.sort(Comparator.comparingDouble(f -> f.distanceToSqr(p)));
        for (int i = 0; i < Math.min(SEEN_BY, about.size()); i++) {
            VillageFolkEntity f = about.get(i);
            Witness.remember(f, p.getUUID(), me, Witness.Kind.WORKED, what, "", null, "", Witness.Kind.WORKED.weight);
            if (fresh) f.persona().feelFor(p.getUUID(), me, 1);
        }
        Standing.stir(s.village, p.getUUID());
        if (speaker != null) {
            var rnd = speaker.getRandom();
            FolkTalk.speak(speaker, FolkTalk.pick(rnd, avg >= FINE ? BOSS_FINE : rnd.nextBoolean() ? lineFor(s.role) : BOSS));
        } else if (!about.isEmpty() && fresh) {
            FolkTalk.speak(about.get(0), FolkTalk.pick(about.get(0).getRandom(), MATE));
        }
        return mark;
    }

    // ------------------------------------------------------------------ goods lent on trust

    /** The most coin's worth of goods a town lends a hand who hasn't the deposit; and how long it remembers a load not returned. */
    static final int TRUST = 8, TRUST_DAYS = 7;

    /**
     * The deposit this player puts down for goods worth {@code full}: none from a hand on the job (its employer answers for
     * it); else the whole, or what the player has if the rest is little enough to lend on trust. -1 if the storekeeper won't.
     */
    static int deposit(ServerLevel level, ServerPlayer p, Shifts.Shift s, int full) {
        if (full <= 0 || WorkLife.employee(p, s.village, s.role)) return 0;
        int held = Market.coinsHeld(p);
        if (held >= full) return full;
        long day = level.getDayTime() / 24000L;
        CompoundTag t = Belonging.peekTown(p.getUUID(), s.village);
        if (t != null && t.contains("untrusted") && day - t.getLong("untrusted") < TRUST_DAYS) return -1;
        return full - held <= TRUST ? held : -1;
    }

    /** Goods lent for a shift that never came back, over what the deposit covered: remembered, and paid for in trust. */
    static void notReturned(ServerLevel level, ServerPlayer p, Shifts.Shift s, ItemStack what, int missing, int worth, int kept) {
        if (missing <= 0 || worth - kept <= 0) return;
        String goods = Goods.words(what, missing);
        if (WorkLife.employee(p, s.village, s.role)) {
            WorkLife.misconduct(level, p, "a load that never arrived (" + goods + ")", false);
            return;
        }
        Belonging.town(p.getUUID(), s.village).putLong("untrusted", level.getDayTime() / 24000L);
        Belonging.dirty();
        VillageFolkEntity boss = boss(level, p, s);
        if (boss != null) {
            Witness.dealt(boss, p, Witness.Kind.SHORTED, goods);
            boss.persona().feelFor(p.getUUID(), p.getGameProfile().getName(), -4);
        }
        p.sendSystemMessage(Component.literal("You had " + goods + " on trust, and they never came back. The storekeeper wants the whole deposit from you for a week.")
            .withStyle(ChatFormatting.RED));
    }

    /** Tests: the lines of the shift the player is on. */
    public static List<String> linesForTests(ServerLevel level, ServerPlayer p) {
        Shifts.Shift s = Shifts.of(p);
        return s == null ? List.of() : lines(level, p, s);
    }

    public static List<String> recordForTests(UUID player, UUID town) {
        return recordLines(player, town);
    }
}
