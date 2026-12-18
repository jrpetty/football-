package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.Accords.Clause;
import com.jrpetty.mcassistant.entity.Accords.Kind;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [diplomacy] Letters between leaders: terms written at the diplomacy desk and sent, instead of walked over in person.
 *
 * <ul>
 * <li><b>By the town's envoy.</b> The letter goes on the road and arrives after the time it takes a rider to cover the
 *     distance (a block every five ticks, a minute at the least). The leader there reads it and answers: yes (the treaty
 *     signed when the answer gets home), a counter (which the sender can take at the desk: the acceptance goes back the
 *     same way), or no with its reason. A letter has no charm: no warmth or fear in it, only the terms.</li>
 * <li><b>By a courier.</b> Sealed and handed to the sender, who gives it to anybody to carry (a player need not lead a
 *     town to carry one). Handed to the other leader ("I've a letter for you"), it is read there and then, and the courier
 *     is paid five coins out of the sending town's treasury for its trouble.</li>
 * <li><b>To a town led by a player.</b> It waits at that leader's desk for a yes or a no.</li>
 * </ul>
 * Kept in both towns' books (Ledger "letter/&lt;id&gt;") so a restart finds them on the road where they were.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class Letters {

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private Letters() {}

    /** A rider's pace: game ticks a block; and the least a letter takes. */
    static final int TICKS_A_BLOCK = 5, LEAST = 1200;
    /** What a courier is paid out of the sending town's treasury. */
    static final int COURIER_FEE = 5;
    static final String KEY = "letter/";

    /** What a letter is. */
    public enum Sort { OFFER, YES, COUNTER, NO, TAKEN }

    /** Where it is. */
    public enum State { ROAD, COURIER, WAITING, READ }

    public record Letter(String id, Sort sort, UUID from, UUID to, String sender, List<Clause> clauses, long posted, long arrives,
                         State state, String note) {

        Letter with(State s, String n) { return new Letter(id, sort, from, to, sender, clauses, posted, arrives, s, n); }

        String encode() {
            List<String> cs = new ArrayList<>();
            for (Clause c : clauses) cs.add(String.join(",", c.kind().name(), c.giver().toString(), c.getter().toString(), Integer.toString(c.amount()),
                Integer.toString(c.weeks()), c.item() == null || c.item().isEmpty() ? "-" : c.item(), c.third() == null ? "-" : c.third().toString()));
            return String.join("|", sort.name(), from.toString(), to.toString(), sender.replace('|', ' '), String.join(";", cs), Long.toString(posted),
                Long.toString(arrives), state.name(), note.replace('|', ' ').replace('\n', ' '));
        }

        @Nullable
        static Letter decode(String id, @Nullable String s) {
            if (s == null || s.isEmpty()) return null;
            String[] p = s.split("\\|", -1);
            if (p.length < 9) return null;
            try {
                List<Clause> cs = new ArrayList<>();
                if (!p[4].isEmpty()) for (String c : p[4].split(";")) {
                    String[] q = c.split(",", -1);
                    cs.add(new Clause(Kind.valueOf(q[0]), UUID.fromString(q[1]), UUID.fromString(q[2]), Integer.parseInt(q[3]), Integer.parseInt(q[4]),
                        q[5], q[6].equals("-") ? null : UUID.fromString(q[6])));
                }
                return new Letter(id, Sort.valueOf(p[0]), UUID.fromString(p[1]), UUID.fromString(p[2]), p[3], cs, Long.parseLong(p[5]),
                    Long.parseLong(p[6]), State.valueOf(p[7]), p[8]);
            } catch (RuntimeException e) {
                return null;
            }
        }
    }

    static void save(Letter l) {
        Ledger.note(l.from, KEY + l.id, l.encode());
        Ledger.note(l.to, KEY + l.id, l.encode());
    }

    static List<Letter> of(@Nullable UUID town) {
        List<Letter> out = new ArrayList<>();
        if (town == null) return out;
        for (Map.Entry<String, String> e : Ledger.notes(town).entrySet()) {
            if (!e.getKey().startsWith(KEY)) continue;
            Letter l = Letter.decode(e.getKey().substring(KEY.length()), e.getValue());
            if (l != null) out.add(l);
        }
        out.sort((a, b) -> Long.compare(b.posted, a.posted));
        return out;
    }

    @Nullable
    static Letter find(UUID town, String id) {
        for (Letter l : of(town)) if (l.id.equals(id)) return l;
        return null;
    }

    /** How long a letter takes between two towns, in ticks. */
    public static long travel(UUID a, UUID b) {
        Villages.Village x = Villages.get(a), y = Villages.get(b);
        if (x == null || y == null) return LEAST;
        double d = Math.sqrt(x.centre().distSqr(y.centre()));
        return Math.max(LEAST, (long) (d * TICKS_A_BLOCK));
    }

    // ------------------------------------------------------------------ sending

    /** Terms written at the desk, sent by the town's envoy or sealed for a courier. */
    public static String post(ServerLevel level, ServerPlayer p, UUID from, UUID to, List<Clause> clauses, boolean courier) {
        if (!Parley.maySign(from, p.getUUID())) return say(p, "Only the town's leader, or its envoy, can send terms.");
        if (clauses.isEmpty()) return say(p, "The letter has no terms in it.");
        long now = level.getGameTime(), day = level.getDayTime() / 24000L;
        Letter l = new Letter(Accords.newId(day), Sort.OFFER, from, to, p.getName().getString(), clauses, now,
            courier ? -1 : now + travel(from, to), courier ? State.COURIER : State.ROAD, "");
        save(l);
        if (courier) {
            ItemStack seal = sealed(l);
            if (!p.getInventory().add(seal)) p.drop(seal, false);
            Villages.tell(from, day, "a letter to " + Villages.name(to) + " was sealed for a courier");
            return say(p, "Sealed. Hand it to anybody bound for " + Villages.name(to) + "; it is read when it reaches their leader.");
        }
        Villages.tell(from, day, "our envoy rode for " + Villages.name(to) + " with a letter: " + Parley.words(clauses));
        return say(p, "The envoy rides for " + Villages.name(to) + ". Expect it there in about " + Math.max(1, travel(from, to) / 1200) + " minutes, and an answer as long again.");
    }

    /** A letter sealed for carrying: a paper with the seal's id on it (a record of the clerk's, not a good). */
    static ItemStack sealed(Letter l) {
        ItemStack s = Mint.make(Mint.Reason.RECORD, new ItemStack(Items.PAPER));
        CompoundTag t = new CompoundTag();
        t.putString("mca_letter", l.id);
        t.putString("mca_letter_to", l.to.toString());
        t.putString("mca_letter_from", l.from.toString());
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        s.set(DataComponents.CUSTOM_NAME, Component.literal("Sealed letter to " + Villages.name(l.to)).withStyle(ChatFormatting.GOLD));
        s.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("From " + Villages.name(l.from) + ", under seal.").withStyle(ChatFormatting.GRAY),
            Component.literal("Give it to the leader of " + Villages.name(l.to) + ".").withStyle(ChatFormatting.GRAY))));
        return s;
    }

    /** Is this player carrying a sealed letter for this town? */
    public static boolean carrying(Player p, UUID town) {
        return slot(p, town) >= 0;
    }

    static int slot(Player p, UUID town) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            CustomData cd = s.get(DataComponents.CUSTOM_DATA);
            if (cd == null) continue;
            CompoundTag t = cd.copyTag();
            if (t.contains("mca_letter") && town.toString().equals(t.getString("mca_letter_to"))) return i;
        }
        return -1;
    }

    /** "I've a letter for you": a courier hands a sealed letter to the leader it is for. Read at once; the courier paid. */
    public static String deliver(ServerPlayer p, VillageFolkEntity f) {
        UUID town = f.ownerId();
        if (town == null || !f.getUUID().equals(Villages.elder(town))) return "A letter? Give it to the leader, not me.";
        int i = slot(p, town);
        if (i < 0) return "You've nothing addressed to us.";
        ItemStack s = p.getInventory().getItem(i);
        CompoundTag t = s.get(DataComponents.CUSTOM_DATA).copyTag();
        UUID from = WarBooks.id(t.getString("mca_letter_from"));
        Letter l = from == null ? null : find(from, t.getString("mca_letter"));
        s.shrink(1);
        if (l == null || l.state != State.COURIER) return "The seal's broken, or it's old news. Either way, thank you.";
        ServerLevel level = (ServerLevel) p.level();
        int fee = Ledger.takeCoins(l.from, COURIER_FEE);
        if (fee > 0) Earnings.giveCoins(p, fee);
        arrive(level, l);
        String paid = fee > 0 ? " " + Villages.name(l.from) + " pays you " + fee + " coins for the carrying." : "";
        return "A letter from " + Villages.name(l.from) + ". I'll read it now, and send our answer back with our own rider." + paid;
    }

    // ------------------------------------------------------------------ on the road

    private static long lastTick = -1;

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 100 != 43) return;
        ServerLevel level = event.getServer().overworld();
        com.jrpetty.mcassistant.Guard.run("letters", () -> tick(level, level.getGameTime()));
    }

    /** Every letter on the road that has arrived by now, delivered. How many. */
    public static int tick(ServerLevel level, long now) {
        int n = 0;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Villages.Village v : Villages.every()) {
            for (Letter l : of(v.id())) {
                if (!seen.add(l.id) || l.state != State.ROAD || l.arrives > now) continue;
                arrive(level, l);
                n++;
            }
        }
        return n;
    }

    /** A letter reaches the town it is for: read, and answered (or left for a player leader to answer). */
    static void arrive(ServerLevel level, Letter l) {
        long day = level.getDayTime() / 24000L, now = level.getGameTime();
        String fn = Villages.name(l.from), tn = Villages.name(l.to);
        switch (l.sort) {
            case OFFER -> {
                if (PlayerLeader.leaderId(l.to) != null) {
                    save(l.with(State.WAITING, "waiting on " + tn + "'s leader"));
                    Villages.tell(l.to, day, "a letter came from " + fn + ": " + Parley.words(l.clauses));
                    tellPlayer(level, l.to, "A letter from " + fn + " waits at your diplomacy desk: " + Parley.words(l.clauses) + ".");
                    return;
                }
                Parley.Read r = Parley.evaluate(level, l.to, l.from, l.clauses, Parley.Mood.NONE);
                Villages.tell(l.to, day, "a letter came from " + fn + " and was read to the council");
                Sort answer;
                List<Clause> back = l.clauses;
                String note;
                if (r.yes() && (!r.council() || r.score() + r.councilLean() >= 0)) {
                    answer = Sort.YES;
                    note = "yes";
                } else {
                    Parley.Counter c = Parley.counter(level, l.to, l.from, l.clauses, Parley.Mood.NONE);
                    if (c != null) {
                        answer = Sort.COUNTER;
                        back = c.clauses();
                        note = c.why();
                    } else {
                        answer = Sort.NO;
                        Parley.Reason w = Parley.worst(r);
                        note = w == null ? "it isn't enough" : w.words();
                    }
                }
                save(l.with(State.READ, answer.name().toLowerCase(java.util.Locale.ROOT) + ": " + note));
                reply(level, l, answer, back, note, now);
            }
            case YES -> {
                save(l.with(State.READ, "signed"));
                String done = Accords.sign(level, l.to, l.from, l.clauses, day, null, false);
                tellPlayer(level, l.to, done.startsWith("!") ? fn + " agreed, but the treaty could not be signed: " + done.substring(1) + "."
                    : fn + " agreed to your terms. Signed: " + done + ".");
            }
            case COUNTER -> {
                save(l.with(State.WAITING, "their terms wait on your answer"));
                tellPlayer(level, l.to, fn + " answered with terms of its own: " + l.note + ". Take them or leave them at the desk.");
            }
            case NO -> {
                save(l.with(State.READ, "refused"));
                tellPlayer(level, l.to, fn + " refused your terms: " + l.note + ".");
            }
            case TAKEN -> {
                Parley.Read r = Parley.evaluate(level, l.to, l.from, l.clauses, Parley.Mood.NONE);
                boolean hold = r.score() >= -5;
                save(l.with(State.READ, hold ? "signed" : "they changed their mind"));
                if (hold) {
                    String done = Accords.sign(level, l.to, l.from, l.clauses, day, null, false);
                    reply(level, l, Sort.NO, List.of(), done.startsWith("!") ? "the treaty could not be signed: " + done.substring(1) : "signed: " + done, now);
                } else {
                    reply(level, l, Sort.NO, List.of(), "things have changed since we wrote; the offer no longer stands", now);
                }
            }
        }
    }

    /** The answer, sent back by the town's own rider. */
    static void reply(ServerLevel level, Letter to, Sort sort, List<Clause> clauses, String note, long now) {
        long day = level.getDayTime() / 24000L;
        Letter back = new Letter(Accords.newId(day), sort, to.to, to.from, Accords.leaderWords(to.to), clauses, now, now + travel(to.to, to.from),
            State.ROAD, note);
        save(back);
    }

    static void tellPlayer(ServerLevel level, UUID town, String text) {
        UUID p = PlayerLeader.leaderId(town);
        ServerPlayer sp = p == null ? null : level.getServer().getPlayerList().getPlayer(p);
        if (sp != null) sp.sendSystemMessage(Component.literal(text).withStyle(ChatFormatting.GOLD));
        Villages.tell(town, level.getDayTime() / 24000L, text);
    }

    /** A player leader answers a letter waiting at its desk: an offer from a town, or the counter to its own. */
    public static String answer(ServerLevel level, ServerPlayer p, String id, boolean yes) {
        UUID mine = PlayerLeader.townLedBy(p.getUUID());
        if (mine == null) return say(p, "Only a leader answers letters.");
        Letter l = find(mine, id);
        if (l == null || l.state != State.WAITING || !l.to.equals(mine)) return say(p, "That letter has been answered.");
        long now = level.getGameTime(), day = level.getDayTime() / 24000L;
        if (l.sort == Sort.COUNTER) {
            save(l.with(State.READ, yes ? "taken" : "declined"));
            if (yes) {
                Letter take = new Letter(Accords.newId(day), Sort.TAKEN, mine, l.from, p.getName().getString(), l.clauses, now, now + travel(mine, l.from), State.ROAD, "");
                save(take);
                return say(p, "Your acceptance rides for " + Villages.name(l.from) + ".");
            }
            return say(p, "Declined. Nothing more goes.");
        }
        if (yes) {
            String done = Accords.sign(level, mine, l.from, l.clauses, day, p, false);
            save(l.with(State.READ, done.startsWith("!") ? "could not be signed" : "signed"));
            reply(level, l, Sort.NO, List.of(), done.startsWith("!") ? "the treaty could not be signed: " + done.substring(1) : "signed: " + done, now);
            return say(p, done.startsWith("!") ? done.substring(1) : "Signed: " + done + ".");
        }
        save(l.with(State.READ, "declined"));
        reply(level, l, Sort.NO, List.of(), Villages.name(mine) + " declined", now);
        return say(p, "Declined. The answer rides back.");
    }

    static String say(ServerPlayer p, String s) {
        p.sendSystemMessage(Component.literal(s));
        return s;
    }

    /** The town's letters, for the desk. */
    public static ListTag list(ServerLevel level, ServerPlayer p, @Nullable UUID mine) {
        ListTag out = new ListTag();
        if (mine == null) return out;
        long now = level.getGameTime();
        for (Letter l : of(mine)) {
            if (out.size() >= 24) break;
            CompoundTag e = new CompoundTag();
            boolean in = l.to.equals(mine);
            e.putString("id", l.id);
            e.putBoolean("in", in);
            e.putString("other", Villages.name(in ? l.from : l.to));
            e.putString("sort", l.sort.name().toLowerCase(java.util.Locale.ROOT));
            e.putString("state", l.state == State.ROAD ? "on the road, " + Math.max(0, (l.arrives - now) / 20) + "s out"
                : l.state == State.COURIER ? "sealed, with a courier" : l.state == State.WAITING ? "waiting on you" : "read");
            e.putString("terms", Parley.words(l.clauses));
            e.putString("note", l.note);
            e.putBoolean("answer", in && l.state == State.WAITING && PlayerLeader.leads(mine, p.getUUID()));
            out.add(e);
        }
        return out;
    }

    /** An offer sent by a folk-led town (the war's white flag, a folk leader's own terms) to another, by its rider. */
    public static String postFor(ServerLevel level, UUID from, UUID to, List<Clause> clauses, String sender) {
        long now = level.getGameTime(), day = level.getDayTime() / 24000L;
        Letter l = new Letter(Accords.newId(day), Sort.OFFER, from, to, sender, clauses, now, now + travel(from, to), State.ROAD, "");
        save(l);
        return l.id;
    }

    // ------------------------------------------------------------------ tests

    /** Tests: a letter posted by a town without a player at the desk. */
    public static String postForTests(ServerLevel level, UUID from, UUID to, List<Clause> clauses) {
        long now = level.getGameTime(), day = level.getDayTime() / 24000L;
        Letter l = new Letter(Accords.newId(day), Sort.OFFER, from, to, "the tests", clauses, now, now + travel(from, to), State.ROAD, "");
        save(l);
        return l.id;
    }

    /** Tests: where a letter is, in a word. */
    public static String stateForTests(UUID town, String id) {
        Letter l = find(town, id);
        return l == null ? "none" : l.state.name() + ":" + l.note;
    }

    /** Tests: the replies on their way to this town. */
    public static List<String> repliesForTests(UUID town) {
        List<String> out = new ArrayList<>();
        for (Letter l : of(town)) if (l.to.equals(town) && l.sort != Sort.OFFER) out.add(l.sort + ":" + l.state + ":" + l.note);
        return out;
    }
}
