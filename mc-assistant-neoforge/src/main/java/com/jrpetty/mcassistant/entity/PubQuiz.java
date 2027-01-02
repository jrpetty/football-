package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ServerChatEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [quiz446] Friday's pub quiz (Clubs). It is held among those who are at the tavern, and begins once two of them are: it used to be asked and answered
 * between folk still on their way in, one of them at the bottom of the mine, and was over before the first of them had sat down. Eight questions a
 * night, some about the town they are asked in, and never the same eight two weeks running. A player there may answer: said in the chat, there and
 * then, the first right answer has the point.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class PubQuiz {

    private PubQuiz() {}

    /** How many are asked of an evening, if there is the time. */
    static final int ASKED = 8;
    /** How long a question stands: with a player there to answer it, and with none. */
    private static final int WITH_A_PLAYER = 200, AMONG_THEMSELVES = 70;
    /** From the answer to the next question. */
    private static final int BREATH = 70;
    /** No new question this near to closing: the winners are read out instead. */
    private static final int LAST_ORDERS = 260;
    /** At the tavern: this near its door, and no storey off. */
    static final double THERE = 11.0, STOREY = 6.0;
    /** More words than this said near the bar is talk, not a wrong answer. */
    private static final int GUESS_WORDS = 5;

    /** A question: how it is asked, the answer as it is given, and the words any one of which is right (or a number, from the least to the most). */
    record Q(String ask, String answer, int least, int most, String... right) {
        Q(String ask, String answer, String... right) { this(ask, answer, 1, 0, right); }

        boolean is(String said) {
            String s = " " + said.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll(" +", " ").trim() + " ";
            for (String w : right) if (s.contains(" " + w + " ")) return true;
            if (most < least) return false;
            for (String w : s.trim().split(" ")) {
                if (w.matches("\\d{1,6}")) {
                    int n = Integer.parseInt(w);
                    if (n >= least && n <= most) return true;
                }
            }
            return false;
        }
    }

    static final List<Q> GENERAL = List.of(
        new Q("How many days are there in a week?", "Seven.", "7", "seven"),
        new Q("Which day is market day?", "Saturday.", "saturday"),
        new Q("How many blocks of iron are there in a golem?", "Four, and a pumpkin.", "4", "four"),
        new Q("How many planks do you get out of a log?", "Four.", "4", "four"),
        new Q("How many torches out of one lump of coal?", "Four.", "4", "four"),
        new Q("How much wool goes into a bed?", "Three. And three planks, or it's a rug.", "3", "three"),
        new Q("What do you have to have to dig out a diamond?", "An iron pickaxe. Or better, if you're showing off.", "iron", "diamond pickaxe", "netherite"),
        new Q("What's a creeper afraid of?", "Cats.", "cat", "cats", "ocelot", "ocelots"),
        new Q("What do you get if you put sand in a furnace?", "Glass.", "glass"),
        new Q("What does a cow follow you about for?", "Wheat.", "wheat"),
        new Q("What does a pig follow you about for?", "A carrot. Not affection.", "carrot", "carrots", "potato", "potatoes", "beetroot"),
        new Q("What's at the very bottom of the mine, when you can't dig any more?", "Bedrock.", "bedrock"),
        new Q("What does a zombie do at sunrise?", "Burns. Unless it's thought to bring a hat.", "burn", "burns", "burning", "fire", "catches fire", "dies"),
        new Q("What do you spoil if you jump on it?", "Somebody's field. We know who.", "farmland", "field", "fields", "crop", "crops", "wheat", "egg", "eggs"),
        new Q("What do you get when water meets standing lava?", "Obsidian.", "obsidian"),
        new Q("What do bees keep in the hive?", "Honey. And a grudge.", "honey", "honeycomb", "bees"),
        new Q("Name one thing that goes into a cake.", "Milk, sugar, wheat or an egg. Your face doesn't count.", "milk", "egg", "eggs", "sugar", "wheat"),
        new Q("What's bread made of?", "Wheat. Three of them.", "wheat"),
        new Q("What won't grow without water near it?", "Anything in a field. It sulks.", "wheat", "crops", "crop", "carrots", "potatoes", "beetroot", "sugar cane", "cane", "reeds"),
        new Q("What do you shear without hurting it?", "A sheep. It only looks hurt.", "sheep", "pumpkin", "mooshroom"),
        new Q("What does a skeleton shoot?", "Arrows. At me, usually.", "arrow", "arrows", "bow"),
        new Q("What do you get if you leave a sapling alone for long enough?", "A tree. That's the whole trick.", "tree", "trees"),
        new Q("What's the last thing you want to hear behind you in a cave?", "A hiss.", "hiss", "hissing", "creeper", "creepers", "sss", "ssss", "tss"),
        new Q("How many sides has the square?", "Four. Ours, on a good day.", "4", "four"));

    /** One evening of it. */
    private static final class Night {
        final long day;
        final List<Q> questions;
        int asked, knowAlls, lastOrders;
        long next;
        boolean begun, over;
        @Nullable Q open;
        @Nullable UUID master;
        final Map<UUID, Integer> players = new LinkedHashMap<>();
        final Map<UUID, String> names = new LinkedHashMap<>();
        /** Who has been told their answer to this one was wrong. */
        final Set<UUID> wrong = new HashSet<>(), told = new HashSet<>();

        Night(long day, List<Q> questions) { this.day = day; this.questions = questions; }
    }

    private static final Map<UUID, Night> NIGHTS = new ConcurrentHashMap<>();

    static void resetForTests() { NIGHTS.clear(); }

    /** Is somebody at it, and not just meaning to be? */
    static boolean at(BlockPos tavern, double x, double y, double z) {
        double dx = x - tavern.getX() - 0.5, dz = z - tavern.getZ() - 0.5;
        return dx * dx + dz * dz <= THERE * THERE && Math.abs(y - tavern.getY()) <= STOREY;
    }

    /** Tonight's questions: two or three about the town, the rest of any kind, in no order. */
    private static List<Q> questions(ServerLevel level, Villages.Village v, long day) {
        Random r = new Random(day * 7919L + v.id().hashCode());
        List<Q> general = new ArrayList<>(GENERAL), town = aboutTheTown(level, v, day), all = new ArrayList<>();
        Collections.shuffle(general, r);
        Collections.shuffle(town, r);
        for (int i = 0; i < Math.min(3, town.size()); i++) all.add(town.get(i));
        for (Q q : general) if (all.size() < ASKED) all.add(q);
        Collections.shuffle(all, r);
        return all;
    }

    private static List<Q> aboutTheTown(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        List<Q> out = new ArrayList<>();
        String town = Villages.name(id);
        if (town != null && !town.isBlank()) out.add(new Q("What's this town called?", town + ". That was the easy one.", plain(town)));
        out.add(new Q("What age is this town in?", "It's " + Villages.age(id).label + ". Don't let it go to your head.", Villages.age(id).name().toLowerCase(Locale.ROOT)));
        int n = Villages.headcount(id);
        if (n > 4) out.add(new Q("How many of us live in this town, near enough?", n + ", give or take a birth.", (int) Math.floor(n * 0.9) - 1, (int) Math.ceil(n * 1.1) + 1));
        String leader = PlayerLeader.leaderName(id);
        if (leader == null || leader.isBlank()) {
            VillageFolkEntity e = Envoys.leader(id);
            leader = e == null ? null : e.displayNameCap();
        }
        if (leader != null && !leader.isBlank()) out.add(new Q("Who's in charge of this town?", leader + ". So I'm told.", plain(leader)));
        Ledger.Building tavern = Tavern.of(id);
        VillageFolkEntity bar = tavern == null ? null : Tavern.barkeep(level, id, tavern);
        if (bar != null) out.add(new Q("Who's pulling the pints tonight?", bar.displayNameCap() + ". Be nice to them.", plain(bar.displayNameCap())));
        return out;
    }

    private static String plain(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll(" +", " ").trim();
    }

    /** A beat of it, from whoever is at the tavern for it and from the town's round. */
    static void tick(ServerLevel level, Villages.Village v, BlockPos tavern, long day, long left) {
        UUID id = v.id();
        long now = level.getGameTime();
        Night q = NIGHTS.get(id);
        if (q != null && q.day == day && (q.over || now < q.next && q.next - now <= 400L)) return;
        List<VillageFolkEntity> there = new ArrayList<>();
        for (UUID u : Clubs.present(id, Clubs.Club.QUIZ, day)) {
            if (level.getEntity(u) instanceof VillageFolkEntity f && f.isAlive() && !f.isSleeping() && at(tavern, f.getX(), f.getY(), f.getZ())) there.add(f);
        }
        if (there.size() < 2) return;
        if (q == null || q.day != day) NIGHTS.put(id, q = new Night(day, questions(level, v, day)));
        VillageFolkEntity master = master(q, there);
        List<ServerPlayer> players = new ArrayList<>();
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && at(tavern, p.getX(), p.getY(), p.getZ())) players.add(p);
        var r = level.getRandom();
        if (!q.begun) {
            q.begun = true;
            q.next = now + BREATH;
            FolkTalk.speak(master, FolkTalk.pick(r, "Quiet at the back. It's quiz night.", "Right. Same rules as last week: no shouting, no bribes.",
                "Quiz. If you don't know, say so quickly.", "Settle down. Eight questions, and I've lost none of them this time.",
                "Know-Alls to the left, Last Orders to the right.", "Drinks down, ears open. Quiz."));
            for (ServerPlayer p : players) tell(q, p);
            return;
        }
        if (q.open != null) {                                              // nobody else had it: one of them has a go
            Q open = q.open;
            q.open = null;
            q.next = now + BREATH;
            List<VillageFolkEntity> others = new ArrayList<>(there);
            others.remove(master);
            VillageFolkEntity a = others.get(r.nextInt(others.size()));
            boolean right = r.nextInt(6) < (LifeWeights.has(a, LifeWeights.Mark.BOOKISH) ? 5 : 3);
            if (right) {
                FolkTalk.speak(a, open.answer);
                if (Math.floorMod(a.getUUID().hashCode(), 2) == 0) q.knowAlls++; else q.lastOrders++;
                if (r.nextInt(2) == 0) master.sayLater(FolkTalk.pick(r, "Right.", "That's it.", "Correct, annoyingly.", "One to that table.", "Yes. Well done.", "I'd have taken less."), 30);
            } else {
                FolkTalk.speak(a, FolkTalk.pick(r, "Pass.", "Is it a trick?", "Twelve?", "We'll come back to that.", "It's on the tip of my tongue.", "Ask me an easier one.", "I knew that yesterday."));
                master.sayLater(open.answer, 40);
            }
            return;
        }
        if (q.asked < q.questions.size() && left > LAST_ORDERS) {
            q.open = q.questions.get(q.asked++);
            q.wrong.clear();
            q.next = now + (players.isEmpty() ? AMONG_THEMSELVES : WITH_A_PLAYER);
            for (ServerPlayer p : players) tell(q, p);
            FolkTalk.speak(master, "Question " + q.asked + ". " + q.open.ask);
            return;
        }
        q.over = true;
        finish(level, v, day, q, there, master);
    }

    private static VillageFolkEntity master(Night q, List<VillageFolkEntity> there) {
        for (VillageFolkEntity f : there) if (f.getUUID().equals(q.master)) return f;
        VillageFolkEntity m = there.get(0);
        for (VillageFolkEntity f : there) if (LifeWeights.has(f, LifeWeights.Mark.BOOKISH)) { m = f; break; }
        q.master = m.getUUID();
        return m;
    }

    private static void tell(Night q, ServerPlayer p) {
        if (q.told.add(p.getUUID())) p.displayClientMessage(Component.literal("It's the pub quiz. Say your answer in the chat."), true);
    }

    private static void finish(ServerLevel level, Villages.Village v, long day, Night q, List<VillageFolkEntity> there, VillageFolkEntity master) {
        int best = Math.max(q.knowAlls, q.lastOrders);
        UUID top = null;
        for (Map.Entry<UUID, Integer> e : q.players.entrySet()) if (top == null || e.getValue() > q.players.get(top)) top = e.getKey();
        String win;
        if (top != null && q.players.get(top) > best) {
            String name = q.names.get(top);
            win = name + ", with " + q.players.get(top) + " to " + best;
            FolkTalk.speak(master, "And it goes to " + name + ", alone, with " + q.players.get(top) + ". " + FolkTalk.pick(level.getRandom(), "We'll say no more about it.",
                "I'd check their sleeves.", "Same time next week.", "The rest of you should be ashamed.", "Somebody buy them a drink.", "I didn't write them that easy."));
            for (VillageFolkEntity f : there) f.persona().feelFor(top, name, Friends.CLUB * 2);
        } else {
            win = q.knowAlls == q.lastOrders ? "a draw, which pleases nobody"
                : (q.knowAlls > q.lastOrders ? "the Know-Alls" : "the Last Orders") + ", " + best + " to " + Math.min(q.knowAlls, q.lastOrders);
            FolkTalk.speak(master, "And it's " + win + ". Same time next week.");
        }
        Villages.tell(v.id(), day, "the pub quiz: " + win);
        for (VillageFolkEntity f : there) f.persona().remember(day, "the pub quiz, " + win, 2);
    }

    // ------------------------------------------------------------------ a player's answer

    @SubscribeEvent
    public static void onChat(ServerChatEvent event) {
        ServerPlayer p = event.getPlayer();
        String said = event.getRawText();
        if (p == null || said == null || said.isBlank() || NIGHTS.isEmpty()) return;
        p.server.execute(() -> answer(p.serverLevel(), p.getUUID(), p.getGameProfile().getName(), p.getX(), p.getY(), p.getZ(), said));
    }

    /** Somebody at the tavern says this: is it the answer? True if it was. */
    static boolean answer(ServerLevel level, UUID who, String name, double x, double y, double z, String said) {
        for (Map.Entry<UUID, Night> e : NIGHTS.entrySet()) {
            Night q = e.getValue();
            if (q.open == null || q.over) continue;
            Ledger.Building tavern = Tavern.of(e.getKey());
            if (tavern == null || !at(tavern.anchor(), x, y, z)) continue;
            if (!(q.master != null && level.getEntity(q.master) instanceof VillageFolkEntity master) || !master.isAlive()) continue;
            var r = level.getRandom();
            if (q.open.is(said)) {
                q.open = null;
                q.next = level.getGameTime() + BREATH;
                q.players.merge(who, 1, Integer::sum);
                q.names.put(who, name);
                FolkTalk.speak(master, FolkTalk.pick(r, "Right. One to " + name + ".", name + " has it.", "Correct, annoyingly.", "Yes. " + name + ", before anybody else had thought.",
                    "That's the one. Somebody write it down for " + name + ".", "Right. The rest of you, wake up."));
                return true;
            }
            if (said.trim().split("\\s+").length <= GUESS_WORDS && q.wrong.add(who)) {
                FolkTalk.speak(master, FolkTalk.pick(r, "No.", "Not even close.", "Brave. Wrong.", "I'll pretend I didn't hear that.", "No, but I like the confidence.", "Anybody else?"));
            }
            return false;
        }
        return false;
    }

    // ------------------------------------------------------------------ tests

    /** Tests: the question standing in this town, as it is asked, and its answer; null if none. */
    @Nullable
    public static String[] openForTests(UUID village) {
        Night q = NIGHTS.get(village);
        return q == null || q.open == null ? null : new String[]{ q.open.ask, q.open.answer, q.open.right.length > 0 ? q.open.right[0] : String.valueOf(q.open.least) };
    }

    /** Tests: this said at this spot. */
    public static boolean saidForTests(ServerLevel level, UUID who, String name, BlockPos at, String said) {
        return answer(level, who, name, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, said);
    }

    /** Tests: how many have been asked, whether it is over, and the points of one player. */
    public static int[] scoreForTests(UUID village, UUID who) {
        Night q = NIGHTS.get(village);
        return q == null ? new int[]{ 0, 0, 0 } : new int[]{ q.asked, q.over ? 1 : 0, q.players.getOrDefault(who, 0) };
    }
}
