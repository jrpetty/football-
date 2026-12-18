package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.properties.RotationSegment;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [mayor] The campaign, as a player candidate runs it (page "campaign"; the hustings' own speech, canvass and bribes are
 * Hustings').
 * <ul>
 * <li><b>Standing:</b> the checklist, which is the real check ([mayortrust] MayorPath: a citizen long enough, the town's own
 *     rules, nothing owed, a clean record, an honoured guest, service, the nomination paper with its backers' names, the
 *     influence), and at the board or the hall; the button, and one to ask the nearest folk to back the nomination; and the
 *     council race beside it (CouncilChamber).</li>
 * <li><b>The polls:</b> approximate, from the player's own canvassing: every folk it asked (or who heard it at the board)
 *     is reckoned as it would vote today, and the shares are shown with the margin so few asked deserves.</li>
 * <li><b>The rivals,</b> the days left, the promises made and on offer.</li>
 * <li><b>Endorsements:</b> asked of the folk the town listens to (a councillor, a club's leader, a master of a trade):
 *     one who likes the player and cares for what it stands for puts its name to it, and the folk who like that folk lean
 *     the player's way. A player of standing (thirty influence) not in the race may endorse a player candidate: the
 *     folk who like the endorser lean too.</li>
 * <li><b>A debate at the board,</b> once a day in the campaign: three questions on what the town needs most, the steward
 *     asking. Each candidate answers (a player picks one of three answers on the page; a folk candidate answers by its
 *     platform), and the folk within earshot react by what they care for: a cheer, a groan, and a lean.</li>
 * <li><b>Posters</b> (the campaign poster, an item with a recipe): set down in the town, a sign in the candidate's colour
 *     with a banner beside it, six at most; the folk who pass lean a little. They come down after the count.</li>
 * </ul>
 */
public final class CampaignTrail implements PlayerLife.Page {

    // ------------------------------------------------------------------ the polls

    /** An estimate: how many were asked, the margin, and each candidate's share (name to in-the-hundred). */
    public record Poll(int asked, int margin, LinkedHashMap<String, Integer> shares) {}

    /** The folk this player has heard from, or who heard it, in this campaign. */
    static Set<UUID> heard(UUID village, UUID player, long voteDay) {
        Set<UUID> out = new HashSet<>();
        String done = Ledger.note(village, "civic.canvass");
        if (done != null && !done.isEmpty()) {
            String head = voteDay + ":";
            for (String one : done.split(",")) {
                if (!one.startsWith(head) || !one.endsWith(">" + player)) continue;
                try { out.add(UUID.fromString(one.substring(head.length(), one.indexOf('>')))); } catch (RuntimeException ignored) { }
            }
        }
        String s = Ledger.note(village, "camp.heard." + player);
        if (s != null && s.startsWith(voteDay + "|")) {
            for (String one : s.substring(s.indexOf('|') + 1).split(",")) {
                try { if (!one.isEmpty()) out.add(UUID.fromString(one)); } catch (RuntimeException ignored) { }
            }
        }
        return out;
    }

    /** These folk heard the player (a speech, a debate): they count toward its polls. */
    static void markHeard(UUID village, UUID player, long voteDay, List<UUID> folk) {
        Set<UUID> have = new HashSet<>();
        String s = Ledger.note(village, "camp.heard." + player);
        if (s != null && s.startsWith(voteDay + "|")) {
            for (String one : s.substring(s.indexOf('|') + 1).split(",")) {
                try { if (!one.isEmpty()) have.add(UUID.fromString(one)); } catch (RuntimeException ignored) { }
            }
        }
        have.addAll(folk);
        List<String> ids = new ArrayList<>();
        for (UUID u : have) ids.add(u.toString());
        Ledger.note(village, "camp.heard." + player, voteDay + "|" + String.join(",", ids));
    }

    public static Poll poll(ServerLevel level, UUID village, UUID player) {
        Elections.Campaign c = Elections.campaign(village);
        LinkedHashMap<String, Integer> shares = new LinkedHashMap<>();
        if (c == null || c.counted || c.candidates.isEmpty()) return new Poll(0, 100, shares);
        Set<UUID> asked = heard(village, player, c.voteDay);
        Map<UUID, Integer> votes = new HashMap<>();
        int n = 0;
        for (VillageFolkEntity f : Elections.voters(village)) {
            if (!asked.contains(f.getUUID())) continue;
            UUID best = c.ballots.get(f.getUUID());
            if (best == null) {
                int top = Integer.MIN_VALUE;
                for (Elections.Candidate k : c.candidates) {
                    int s = Elections.judge(level, f, k).score();
                    if (s > top) { top = s; best = k.id(); }
                }
            }
            if (best == null) continue;
            votes.merge(best, 1, Integer::sum);
            n++;
        }
        for (Elections.Candidate k : c.candidates) shares.put(k.name(), n == 0 ? 0 : 100 * votes.getOrDefault(k.id(), 0) / n);
        int margin = n == 0 ? 100 : (int) Math.round(100.0 / Math.sqrt(n));
        return new Poll(n, margin, shares);
    }

    // ------------------------------------------------------------------ endorsements

    /** Is this a folk the town listens to: on the council, a club's leader, a master of its trade, a quarter's warden? */
    public static boolean respected(VillageFolkEntity f) {
        UUID village = f.ownerId();
        if (village == null || f.isBaby()) return false;
        if (f.isElder() || f.veteranLevel() >= 20) return true;
        for (VillageFolkEntity m : Council.members(village)) if (m == f) return true;
        if (Factions.member(village, f.getUUID())) return true;
        for (Clubs.Club club : Clubs.Club.values()) {
            List<VillageFolkEntity> m = Clubs.members(village, club);
            if (!m.isEmpty() && m.get(0) == f) return true;
        }
        return false;
    }

    /** "Will you endorse me?" to a folk: a respected one who likes the player and cares for what it stands for says yes. */
    public static String askEndorse(VillageFolkEntity f, Player p) {
        UUID village = f.ownerId();
        if (village == null || !(f.level() instanceof ServerLevel level)) return "Endorse you for what? I've no town.";
        UUID me = p.getUUID();
        String name = p.getName().getString(), title = Government.title(village), town = Villages.name(village);
        boolean mayor = Hustings.of(village, me) != null && !Hustings.of(village, me).out();
        if (!mayor && !CouncilChamber.standing(village, me)) return "Endorse you? You're not standing for anything. Put your name forward first.";
        if (!respected(f)) return MayorLines.say(level.getRandom(), MayorLines.Kind.ENDORSE_NOBODY, name, title, town, "");
        long day = Civics.day(level);
        Influence.Endorsement given = Influence.givenBy(village, f.getUUID(), day);
        if (given != null) return given.player().equals(me) ? "I've put my name to you already. Once is plenty." : "I've backed " + nameOf(village, given.player()) + " already.";
        int aff = f.persona().affinity(me);
        boolean fits = true;
        Elections.Campaign c = Elections.campaign(village);
        if (mayor && c != null && !c.counted) {
            Elections.Candidate mine = null;
            for (Elections.Candidate k : c.candidates) if (k.id().equals(me)) mine = k;
            if (mine != null) {
                double my = Hustings.fit(f, mine), best = my;
                for (Elections.Candidate k : c.candidates) if (!k.id().equals(me) && !k.id().equals(f.getUUID())) best = Math.max(best, Hustings.fit(f, k));
                fits = my >= best - 8;
                for (Elections.Candidate k : c.candidates) if (k.id().equals(f.getUUID())) return "I'm standing myself. I'll be endorsing me.";
            }
        }
        // A close friend backs a friend whatever it stands for; anyone else wants to agree with it as well.
        if (aff < 35 || !fits && aff < 55) return MayorLines.say(level.getRandom(), MayorLines.Kind.ENDORSE_NO, name, title, town, "");
        Influence.endorse(village, f.getUUID(), f.displayNameCap(), me, day, false);
        int swayed = 0;
        for (VillageFolkEntity o : Elections.voters(village)) {
            if (o == f || o.life().affinity(f.getUUID()) < 20) continue;
            Hustings.sway(village, o.getUUID(), me, 5);
            swayed++;
        }
        f.persona().remember(day, "I put my name to " + name, 3);
        Villages.tell(village, day, f.displayNameCap() + " endorsed " + name + (mayor ? " for " + title : " for the council"));
        Market.assemblyNews(village, f.displayNameCap() + " is backing " + name + ".");
        return MayorLines.say(level.getRandom(), MayorLines.Kind.ENDORSE_YES, name, title, town, "")
            + (swayed > 0 ? " (" + swayed + (swayed == 1 ? " folk listens" : " folk listen") + " to me.)" : "");
    }

    /** A player of standing, not in the race, endorses a player candidate. */
    public static String endorse(ServerLevel level, UUID village, Player by, UUID candidate) {
        UUID me = by.getUUID();
        if (me.equals(candidate)) return "!You can't endorse yourself, however tempting.";
        Hustings.Stand s = Hustings.of(village, candidate);
        boolean council = CouncilChamber.standing(village, candidate);
        if ((s == null || s.out()) && !council) return "!They're not standing.";
        Hustings.Stand mine = Hustings.of(village, me);
        if (mine != null && !mine.out()) return "!You're standing yourself. Endorse a rival and folk will wonder why you're in it.";
        int infl = Influence.score(level, village, me);
        if (infl < InfluenceMath.ENDORSE) return "!Your word doesn't carry far enough here yet: influence " + infl + " of " + InfluenceMath.ENDORSE + ".";
        long day = Civics.day(level);
        Influence.Endorsement given = Influence.givenBy(village, me, day);
        if (given != null) return "!You've endorsed " + nameOf(village, given.player()) + " already, on day " + given.day() + ".";
        String name = s != null ? s.name() : nameOf(village, candidate);
        Influence.endorse(village, me, by.getName().getString(), candidate, day, true);
        int swayed = 0;
        for (VillageFolkEntity o : Elections.voters(village)) {
            int lean = InfluenceMath.clamp(o.persona().affinity(me) / 8.0, 0, 8);
            if (lean <= 0) continue;
            Hustings.sway(village, o.getUUID(), candidate, lean);
            swayed++;
        }
        Villages.tell(village, day, by.getName().getString() + " endorsed " + name);
        Market.assemblyNews(village, by.getName().getString() + " has come out for " + name + ".");
        Player cand = level.getPlayerByUUID(candidate);
        if (cand != null) cand.sendSystemMessage(Component.literal(by.getName().getString() + " has endorsed you in " + Villages.name(village) + ".")
            .withStyle(ChatFormatting.GOLD));
        return "You've endorsed " + name + ". " + swayed + (swayed == 1 ? " folk who thinks" : " folk who think") + " well of you will lean their way.";
    }

    static String nameOf(UUID village, UUID who) {
        Hustings.Stand s = Hustings.of(village, who);
        if (s != null) return s.name();
        for (CouncilChamber.Stand c : CouncilChamber.stands(village)) if (c.player().equals(who)) return c.name();
        VillageFolkEntity f = Elections.loaded(village, who);
        return f != null ? f.displayNameCap() : "somebody";
    }

    // ------------------------------------------------------------------ the debate

    /** A question at the debate: what it is about, how it is asked, three answers and what each stands for. */
    record Question(Values.Value about, String ask, String[] answers, Values.Value[] stands, @Nullable Ethos.Axis axis, int[] lean) {
        /** [mayormind] A question of what the town needs, of no particular mind. */
        Question(Values.Value about, String ask, String[] answers, Values.Value[] stands) {
            this(about, ask, answers, stands, null, new int[3]);
        }
    }

    static final Question[] QUESTIONS = {
        new Question(Values.Value.FOOD, "The larder's thin and the nights are drawing in. What would you do?",
            new String[]{ "Every spare hand to the fields and the water until the stores are full.", "Buy grain in from the market, and let the traders earn it.",
                "Ration it fairly, the way we always have." },
            new Values.Value[]{ Values.Value.FOOD, Values.Value.WEALTH, Values.Value.TRADITION }),
        new Question(Values.Value.HOMES, "Folk are sleeping on floors. What's your answer?",
            new String[]{ "Houses first: lots marked and the builders on them this week.", "Grow the trades, and the coin will build the houses.",
                "Make room in the old houses. We've managed before." },
            new Values.Value[]{ Values.Value.HOMES, Values.Value.WEALTH, Values.Value.TRADITION }),
        new Question(Values.Value.SAFETY, "Raiders were seen on the road last week. What will you do about it?",
            new String[]{ "More on the watch, and a lamp on every street.", "Make friends of the neighbours. An ally is cheaper than a wall.",
                "Keep calm and keep working. We've weathered worse." },
            new Values.Value[]{ Values.Value.SAFETY, Values.Value.WEALTH, Values.Value.TRADITION }),
        new Question(Values.Value.WEALTH, "The tithe. Up, down, or left alone?",
            new String[]{ "Down. A coin in a purse does more good than a coin in a chest.", "Leave it. The town pays its way.",
                "Up, a little, for the school and the workshops." },
            new Values.Value[]{ Values.Value.WEALTH, Values.Value.TRADITION, Values.Value.PROGRESS }),
        new Question(Values.Value.PROGRESS, "Our neighbours are moving on to the next age and we aren't. Why not?",
            new String[]{ "More picks in the mine and the furnaces kept hot. We're going.", "Because we've had the sense not to rush.",
                "We'll get there when the larder's full, not before." },
            new Values.Value[]{ Values.Value.PROGRESS, Values.Value.TRADITION, Values.Value.FOOD }),
        new Question(Values.Value.LEISURE, "Folk say it's all work and no play here. Do you agree?",
            new String[]{ "Yes. Rest days, a festival a season, and the tavern open late.", "There's work to do first. Then we'll talk.",
                "A fair day's pay for a fair day's work, and then rest." },
            new Values.Value[]{ Values.Value.LEISURE, Values.Value.PROGRESS, Values.Value.WEALTH }),
        new Question(Values.Value.TRADITION, "Some say the town's changing too fast. Is it?",
            new String[]{ "Yes. Keep what works, and mind the old customs.", "No. Change is how a town stays alive.",
                "Change, but not before there's a roof over every head." },
            new Values.Value[]{ Values.Value.TRADITION, Values.Value.PROGRESS, Values.Value.HOMES }),
    };

    /** A debate under way in a town. */
    static final class Debate {
        final UUID village;
        final long day;
        final BlockPos at;
        final List<Integer> questions = new ArrayList<>();
        /** [mayormind] The questions put tonight, as the town's mind chose them (MindQuestions.debate). */
        final List<Question> set = new ArrayList<>();
        int round = 0;
        boolean asked;                                   // this round's question has been put
        final Map<UUID, Integer> answered = new HashMap<>();
        final Map<UUID, Integer> gained = new HashMap<>();
        @Nullable UUID moderator;

        Debate(UUID village, long day, BlockPos at) {
            this.village = village;
            this.day = day;
            this.at = at;
        }

        @Nullable
        Question question() {
            return round >= questions.size() ? null : set.isEmpty() ? QUESTIONS[questions.get(round)] : set.get(questions.get(round));
        }
    }

    private static final Map<UUID, Debate> DEBATES = new ConcurrentHashMap<>();

    public static void resetForTests() {
        DEBATES.clear();
    }

    @Nullable
    static Debate debate(UUID village) {
        return DEBATES.get(village);
    }

    /** "Let's hold a debate at the board." */
    public static String startDebate(ServerLevel level, Player p) {
        Villages.Village v = Villages.nearest(level, p.blockPosition(), Villages.VILLAGE_RANGE);
        if (v == null) return "!There's no town here to debate in.";
        UUID id = v.id();
        Elections.Campaign c = Elections.campaign(id);
        if (c == null || c.counted || Elections.find(c, p.getUUID()) == null) return "!Debates are between the candidates of an election under way.";
        if (c.candidates.size() < 2) return "!A debate wants two candidates at least. You'd be arguing with yourself.";
        long day = Civics.day(level);
        Debate d = DEBATES.get(id);
        if (d != null && d.day == day && d.round < d.questions.size()) return "!The debate is on now: answer the question on this page.";
        String last = Ledger.note(id, "camp.debate");
        if (last != null && last.equals(Long.toString(day))) return "!There's been a debate today. One a day is plenty for everyone.";
        if (!Hustings.atTheBoard(id, p)) return "!Debates are held at the board (or the hall). Go there first.";
        Ledger.note(id, "camp.debate", Long.toString(day));
        BlockPos board = VillageBoards.lectern(id);
        d = new Debate(id, day, board != null ? board : p.blockPosition());
        // The three things the town needs most, as its voters feel them.
        Map<Values.Value, Integer> need = new EnumMap<>(Values.Value.class);
        for (VillageFolkEntity f : Elections.voters(id)) {
            for (Values.Value val : Values.Value.values()) need.merge(val, Elections.urgency(level, id, f, val) * 2 + Values.weight(f, val), Integer::sum);
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < QUESTIONS.length; i++) order.add(i);
        order.sort((a, b) -> Integer.compare(need.getOrDefault(QUESTIONS[b].about(), 0), need.getOrDefault(QUESTIONS[a].about(), 0)));
        List<Question> classic = new ArrayList<>();
        for (int i : order) classic.add(QUESTIONS[i]);
        d.set.addAll(MindQuestions.debate(id, classic, level.getRandom()));   // [mayormind] the questions the town's mind asks
        for (int i = 0; i < d.set.size(); i++) d.questions.add(i);
        VillageFolkEntity mod = PlayerLeader.steward(id);
        if (mod == null || Elections.find(c, mod.getUUID()) != null) {
            for (VillageFolkEntity f : Elections.voters(id)) if (Elections.find(c, f.getUUID()) == null) { mod = f; break; }
        }
        d.moderator = mod == null ? null : mod.getUUID();
        DEBATES.put(id, d);
        Villages.tell(id, day, "the candidates debated at the board");
        Market.assemblyNews(id, "A debate at the board: the candidates answer the town's questions.");
        final Debate dd = d;
        final VillageFolkEntity m = mod;
        CivicCues.after(level, 1, () -> {
            if (m != null) CivicCues.folkSays(m, MayorLines.say(level.getRandom(), MayorLines.Kind.DEBATE_OPEN, "", "", Villages.name(id), ""));
            level.playSound(null, dd.at, SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 1.2F, 1.1F);
        });
        ask(level, d, 50);
        return "The debate is on. The first question comes from the board; your answers are on this page.";
    }

    /** The round's question put, and the folk candidates' answers after it. */
    static void ask(ServerLevel level, Debate d, int delay) {
        Question q = d.question();
        if (q == null) return;
        d.answered.clear();
        final int round = d.round;
        CivicCues.after(level, delay, () -> {
            if (d.round != round) return;
            d.asked = true;
            VillageFolkEntity m = d.moderator == null ? null : Elections.loaded(d.village, d.moderator);
            String words = "Question " + (round + 1) + ": " + q.ask();
            if (m != null) CivicCues.folkSays(m, words);
            else for (Player p : level.players()) if (p.blockPosition().closerThan(d.at, 48)) p.sendSystemMessage(Component.literal(words).withStyle(ChatFormatting.YELLOW));
        });
        Elections.Campaign c = Elections.campaign(d.village);
        if (c == null) return;
        int i = 0;
        for (Elections.Candidate k : c.candidates) {
            if (Hustings.isPlayer(d.village, k.id())) continue;
            int pick = 0;
            for (int a = 0; a < 3; a++) if (q.stands()[a] == k.platform()) pick = a;
            if (q.stands()[pick] != k.platform()) for (int a = 0; a < 3; a++) if (q.stands()[a] == k.second()) pick = a;
            final int choice = pick;
            CivicCues.after(level, delay + 40 + 40 * i++, () -> {
                if (d.round != round) return;
                VillageFolkEntity f = Elections.loaded(d.village, k.id());
                if (f != null) CivicCues.folkSays(f, q.answers()[choice]);
                react(level, d, k.id(), q.stands()[choice], choice);
            });
        }
    }

    /** A player candidate's answer to the round's question: the folk about the board react. */
    public static String answer(ServerLevel level, ServerPlayer p, int choice) {
        Villages.Village v = Villages.nearest(level, p.blockPosition(), Villages.VILLAGE_RANGE * 2);
        Debate d = v == null ? null : DEBATES.get(v.id());
        if (d == null || d.question() == null) return "!There's no debate on.";
        if (d.answered.containsKey(p.getUUID())) return "!You've answered this one. Let the others have their say.";
        Question q = d.question();
        if (choice < 0 || choice > 2) return "!Choose an answer.";
        d.answered.put(p.getUUID(), choice);
        CivicCues.playerSays(level, d.at, p.getName().getString(), q.answers()[choice]);
        int[] r = react(level, d, p.getUUID(), q.stands()[choice], choice);
        String said = r[0] > r[1] ? "The board liked that: " + r[0] + " nodding, " + r[1] + " not." : r[1] > r[0] ? "That went down poorly: " + r[1] + " shaking their heads, "
            + r[0] + " nodding." : "The board's divided on that.";
        if (allAnswered(level, d)) advance(level, d);
        return said;
    }

    /** Has every player candidate at the board answered this round? */
    static boolean allAnswered(ServerLevel level, Debate d) {
        Elections.Campaign c = Elections.campaign(d.village);
        if (c == null) return true;
        for (Elections.Candidate k : c.candidates) {
            if (!Hustings.isPlayer(d.village, k.id())) continue;
            Player o = level.getPlayerByUUID(k.id());
            if (o != null && o.blockPosition().closerThan(d.at, 24) && !d.answered.containsKey(k.id())) return false;
        }
        return true;
    }

    /** "Next question": a candidate who has answered moves the debate on (a rival who won't answer doesn't hold it up). */
    public static String next(ServerLevel level, ServerPlayer p) {
        Villages.Village v = Villages.nearest(level, p.blockPosition(), Villages.VILLAGE_RANGE * 2);
        Debate d = v == null ? null : DEBATES.get(v.id());
        if (d == null || d.question() == null) return "!There's no debate on.";
        if (!d.answered.containsKey(p.getUUID())) return "!Answer the question first.";
        advance(level, d);
        return "On to the next.";
    }

    static void advance(ServerLevel level, Debate d) {
        d.round++;
        d.asked = false;
        if (d.round < d.questions.size()) {
            ask(level, d, 60);
            return;
        }
        // The close: who had the better of it on the night.
        UUID best = null;
        int top = Integer.MIN_VALUE;
        for (Map.Entry<UUID, Integer> e : d.gained.entrySet()) if (e.getValue() > top) { top = e.getValue(); best = e.getKey(); }
        String winner = best == null ? "nobody" : nameOf(d.village, best);
        final String w = winner;
        CivicCues.after(level, 60, () -> {
            VillageFolkEntity m = d.moderator == null ? null : Elections.loaded(d.village, d.moderator);
            String line = MayorLines.say(level.getRandom(), MayorLines.Kind.DEBATE_CLOSE, "", "", Villages.name(d.village), w);
            if (m != null) CivicCues.folkSays(m, line);
            DEBATES.remove(d.village);
        });
        Villages.tell(d.village, d.day, "at the debate, " + winner + " had the better of it");
    }

    /** The folk within earshot hear an answer standing for this: they lean, cheer or groan. Returns {nodding, not}. */
    static int[] react(ServerLevel level, Debate d, UUID cand, Values.Value stands, int choice) {
        Question asked = d.question();
        Elections.Campaign c = Elections.campaign(d.village);
        int yes = 0, no = 0, cheered = 0, grumbled = 0;
        List<UUID> heard = new ArrayList<>();
        for (VillageFolkEntity f : Elections.voters(d.village)) {
            if (f.isSleeping() || !f.blockPosition().closerThan(d.at, 24)) continue;
            if (c != null && Elections.find(c, f.getUUID()) != null) continue;
            heard.add(f.getUUID());
            boolean cares = Values.top(f) == stands || Values.second(f) == stands;
            int w = Values.weight(f, stands);
            int lean = cares ? 6 : w >= 25 ? 2 : w < 10 ? -2 : 0;
            lean += TownMind.landing(d.village, f, asked, choice);           // [mayormind] as the town's mind, and its own, take it
            if (lean != 0) Hustings.sway(d.village, f.getUUID(), cand, lean);
            d.gained.merge(cand, lean, Integer::sum);
            if (lean > 0) yes++;
            if (lean < 0) no++;
            if (cares && cheered < 2 && level.getRandom().nextInt(2) == 0) {
                FolkTalk.speak(f, MayorLines.say(level.getRandom(), MayorLines.Kind.DEBATE_CHEER, "", "", "", ""));
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, f.getX(), f.getY() + 2.1, f.getZ(), 4, 0.3, 0.2, 0.3, 0.02);
                cheered++;
            } else if (lean < 0 && grumbled < 1 && level.getRandom().nextInt(2) == 0) {
                FolkTalk.speak(f, MayorLines.say(level.getRandom(), MayorLines.Kind.DEBATE_SOUR, "", "", "", ""));
                grumbled++;
            }
        }
        if (c != null && Hustings.isPlayer(d.village, cand)) markHeard(d.village, cand, c.voteDay, heard);
        return new int[]{ yes, no };
    }

    // ------------------------------------------------------------------ posters

    /** Most posters one candidate may put up in a campaign. */
    public static final int POSTERS = 6;

    /** A campaign poster set down by a candidate: a sign in its colour and a banner, the folk passing leaning a little. */
    /** [organic] One plain banner out of the player's own pack, if it has one. */
    private static boolean takeBanner(ServerPlayer p) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (st.is(net.minecraft.tags.ItemTags.BANNERS) && st.isComponentsPatchEmpty()) {
                st.shrink(1);
                return true;
            }
        }
        return false;
    }

    public static String placePoster(ServerLevel level, ServerPlayer p, BlockPos clicked, Direction face) {
        Villages.Village v = Villages.nearest(level, clicked, Villages.VILLAGE_RANGE);
        if (v == null) return "!A poster wants a town to be read in.";
        UUID id = v.id(), me = p.getUUID();
        Elections.Campaign c = Elections.campaign(id);
        Hustings.Stand s = Hustings.of(id, me);
        boolean mayor = s != null && !s.out(), council = CouncilChamber.standing(id, me);
        if (!mayor && !council) return "!You're not standing for anything here. Put your name forward first (your Campaign page).";
        int mine = Polls.posters(id).getOrDefault(me, 0);
        if (mine >= POSTERS) return "!You've " + POSTERS + " posters up already. Any more and the town will vote against you out of spite.";
        if (face != Direction.UP) return "!Set it down on the ground.";
        BlockPos at = clicked.above();
        if (!level.getBlockState(at).isAir() || !level.getBlockState(at.above()).isAir()) return "!There's no room to put it up there.";
        Direction toward = Direction.getNearest(p.getX() - at.getX(), 0, p.getZ() - at.getZ());
        if (toward.getAxis() == Direction.Axis.Y) toward = Direction.NORTH;
        int index = 0;
        Elections.Candidate k = null;
        if (c != null && !c.counted) for (int i = 0; i < c.candidates.size(); i++) if (c.candidates.get(i).id().equals(me)) { k = c.candidates.get(i); index = i; }
        DyeColor colour = k != null ? Polls.colourOf(id, k, index) : DyeColor.LIGHT_GRAY;
        String name = p.getName().getString();
        String office = mayor ? "for " + Government.title(id) : "for the council";
        String pledge = mayor ? Hustings.nouns(s.pledges()) : "a fair hearing";
        level.setBlock(at, TownWood.local(level, v, Blocks.OAK_SIGN.defaultBlockState()).setValue(StandingSignBlock.ROTATION, RotationSegment.convertToSegment(toward)), Block.UPDATE_ALL);
        if (level.getBlockEntity(at) instanceof SignBlockEntity sign) {
            SignText text = new SignText()
                .setMessage(0, Component.literal(Polls.fit(name.toUpperCase(Locale.ROOT))).withStyle(ChatFormatting.BOLD))
                .setMessage(1, Component.literal(Polls.fit(office)))
                .setMessage(2, Component.literal(Polls.fit(pledge)))
                .setMessage(3, Component.literal(Polls.fit("Vote " + name)))
                .setColor(colour == DyeColor.WHITE ? DyeColor.BLACK : colour).setHasGlowingText(true);
            sign.setText(text, true);
            sign.setText(text, false);
            sign.setWaxed(true);
        }
        String saved = me + "@" + Polls.key(at);
        BlockPos bannerAt = at.relative(toward.getClockWise());
        // [organic] The banner beside it only if the player carries one to set down (a poster is a sign's worth: its recipe's sign).
        if (level.getBlockState(bannerAt).isAir() && !level.getBlockState(bannerAt.below()).isAir() && level.getBlockState(bannerAt.above()).isAir()
                && (p.getAbilities().instabuild || takeBanner(p))) {
            level.setBlock(bannerAt, BannerBlock.byColor(colour).defaultBlockState().setValue(BannerBlock.ROTATION, RotationSegment.convertToSegment(toward)), Block.UPDATE_ALL);
            saved += "@" + Polls.key(bannerAt);
        }
        List<String> list = Polls.posterList(id);
        list.add(saved);
        Polls.savePosters(id, list);
        level.playSound(null, at, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.8F, 1.0F);
        // The folk who pass it: a little lean, once each a campaign.
        int swayed = 0;
        long voteDay = c != null && !c.counted ? c.voteDay : -1;
        String seenKey = "camp.posterseen." + me;
        String seen = Ledger.note(id, seenKey);
        Set<String> already = new HashSet<>();
        if (seen != null && seen.startsWith(voteDay + "|")) for (String x : seen.substring(seen.indexOf('|') + 1).split(",")) if (!x.isEmpty()) already.add(x);
        for (VillageFolkEntity f : Elections.voters(id)) {
            if (!f.blockPosition().closerThan(at, 16) || !already.add(f.getUUID().toString())) continue;
            if (voteDay >= 0) Hustings.sway(id, f.getUUID(), me, 2);
            swayed++;
            if (swayed == 1 && !f.isSleeping() && level.getRandom().nextInt(2) == 0) {
                FolkTalk.speak(f, MayorLines.say(level.getRandom(), MayorLines.Kind.POSTER, name, Government.title(id), Villages.name(id), ""));
            }
        }
        Ledger.note(id, seenKey, voteDay + "|" + String.join(",", already));
        return "Poster up: " + (mine + 1) + " of " + POSTERS + ". " + (swayed > 0 ? swayed + (swayed == 1 ? " folk has" : " folk have") + " seen it already." : "Nobody new about to see it yet.");
    }

    // ------------------------------------------------------------------ the page

    @Override
    public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        if (v == null) {
            LifePage page = new LifePage("campaign", "The campaign", "No town near: walk into one", p.registryAccess());
            page.text("A campaign is run in a town. Walk into one and come back here.", 4);
            return page;
        }
        UUID id = v.id(), me = p.getUUID();
        long day = Civics.day(level);
        String title = Government.title(id), town = Villages.name(id);
        Elections.Campaign camp = Elections.campaign(id);
        boolean on = camp != null && !camp.counted && !camp.candidates.isEmpty();
        long vote = on ? camp.voteDay : Elections.nextVote(id, day);
        LifePage page = new LifePage("campaign", "Campaign · " + town, on ? "Polling day: day " + vote + " (" + (vote - day <= 0 ? "today" : vote - day == 1 ? "tomorrow" : (vote - day) + " days left") + ")"
            : Government.holdsElections(id) ? "Next election: day " + vote : "No elections here", p.registryAccess());
        TownHall.confirmBox(page, c);
        TownHall.hint(p, page, "mayor.campaign", "Stand, promise, canvass (\"Will you vote for me?\" to each folk), speak and debate at the board, "
            + "ask the folk the town listens to for their endorsement, and put up posters. The polls here are only as good as the folk you've asked.");
        if (!Government.holdsElections(id)) {
            page.heading("Nobody stands here");
            page.text(FormPaths.route(id), 0);
            FormPaths.askButton(level, id, p, page);
            page.buttons().button("Your influence", "open", LifePage.args("p", "influence"));
            return page;
        }
        Hustings.Stand s = Hustings.of(id, me);
        boolean standing = s != null && !s.out() || PlayerLeader.leads(id, me);
        if (!standing) {
            page.heading("Standing for " + title);
            // [mayortrust] The checklist is the real check (MayorPath): every requirement, ticked or crossed, with how far along.
            page.text("The town lets a name go forward only once it trusts the one behind it.", 4);
            List<MayorPath.Check> checks = MayorPath.checks(level, id, me, false);
            int met = MayorPath.show(page, checks);
            boolean there = Hustings.atTheBoard(id, p);
            page.row(new ItemStack(there ? Items.LIME_DYE : Items.GRAY_DYE), (there ? "\u2714 " : "\u2718 ") + "At the board or the hall",
                there ? "You're there." : "Names are put forward there.", there ? "here" : "away");
            boolean ok = MayorPath.refusal(checks) == null && there;
            page.buttons().button("Stand for " + title, "stand", null, ok, ok ? "" : met + " of " + checks.size() + " met: not all of the above yet").primary()
                .button("Ask for backing", "askback", null);
            page.heading("Standing for the council");
            String why = CouncilChamber.whyNot(level, id, p);
            if (CouncilChamber.standing(id, me)) {
                page.text("Your name is down for the council: the count is with the election on day " + vote + ".", 1);
                page.buttons().button("Withdraw from the council race", "cwithdraw", null);
            } else {
                page.text("A seat on the council is one way to serve the town first: " + Influence.councilNeeds()
                    + " influence, and a third of the voters approving at the count.", 4);
                page.buttons().button("Stand for the council", "cstand", null, why == null, why == null ? "" : why);
            }
        } else {
            standingSection(level, p, v, page, s, camp, on);
        }
        if (on) {
            page.heading("The candidates");
            int i = 0;
            Map<UUID, Integer> posters = Polls.posters(id);
            for (Elections.Candidate k : camp.candidates) {
                boolean player = Hustings.isPlayer(id, k.id());
                int ends = Influence.endorsementsOf(id, k.id(), day).size();
                LifePage.Row r = page.row(new ItemStack(player ? Items.PLAYER_HEAD : Items.VILLAGER_SPAWN_EGG), k.name() + (k.id().equals(me) ? " (you)" : player ? " (player)" : ""),
                    "Stands for " + k.platform().cares + ": " + k.pledge() + ".", posters.getOrDefault(k.id(), 0) + " posters" + (ends > 0 ? ", " + ends + " endorsements" : ""));
                if (player && !k.id().equals(me) && !standing) r.button("Endorse", "endorse", LifePage.args("who", k.id().toString()));
                i++;
            }
            if (Citizens.is(id, me)) {
                String whyNot = GovActions.whyNotVote(level, v, p);
                LifePage.Row b = page.buttons();
                for (Elections.Candidate k : camp.candidates) {
                    b.button("Vote " + k.name(), "vote", LifePage.args("who", k.id().toString()), whyNot == null, whyNot == null ? "" : whyNot);
                }
            }
        }
        page.buttons().button("Your influence", "open", LifePage.args("p", "influence")).button("Council chamber", "open", LifePage.args("p", "council"))
            .button("The Town Hall", "open", LifePage.args("p", "hall"));
        return page;
    }

    private void standingSection(ServerLevel level, ServerPlayer p, Villages.Village v, LifePage page, @Nullable Hustings.Stand s,
                                 @Nullable Elections.Campaign camp, boolean on) {
        UUID id = v.id(), me = p.getUUID();
        long day = Civics.day(level);
        String title = Government.title(id);
        List<Pledges.Pledge> made = s == null ? List.of() : s.pledges();
        page.heading("Your platform");
        if (made.isEmpty()) page.text("No promises yet. Up to " + Pledges.MOST + ", from what the town wants: they're what you stand for.", 4);
        for (Pledges.Pledge pl : made) page.row(new ItemStack(Items.PAPER), capital(pl.words(id)), "What a " + pl.value().type + " cares for.", "promised");
        if (s != null && !s.out() && made.size() < Pledges.MOST) {
            LifePage.Row b = page.buttons();
            int n = 0;
            for (Pledges.Pledge pl : Pledges.offered(level, id)) {
                boolean have = false;
                for (Pledges.Pledge q : made) if (q.key().equals(pl.key())) have = true;
                if (have || n >= 3) continue;
                b.button("Promise: " + pl.words(id), "promise", LifePage.args("key", pl.key()));
                n++;
            }
        }
        if (on) {
            page.heading("The polls");
            Poll poll = poll(level, id, me);
            if (poll.asked() < 3) page.text("Too few asked to tell (" + poll.asked() + "). Canvass: \"Will you vote for me?\" to each folk, or speak at the board.", 4);
            else {
                page.text("From the " + poll.asked() + " folk you've heard from, give or take " + poll.margin() + " in the hundred:", 4);
                for (Map.Entry<String, Integer> e : poll.shares().entrySet()) page.bar(e.getKey(), e.getValue() / 100.0, "about " + e.getValue() + "%");
            }
            page.text("Votes cast so far: " + camp.ballots.size() + " of " + Elections.voters(id).size() + ".", 4);
        }
        page.heading("Backing");
        List<Influence.Endorsement> ends = Influence.endorsementsOf(id, me, day);
        if (ends.isEmpty()) page.text("Nobody has endorsed you yet. Ask the folk the town listens to: councillors, club leaders, the masters.", 4);
        for (Influence.Endorsement e : ends) page.row(new ItemStack(e.byPlayer() ? Items.PLAYER_HEAD : Items.POPPY), e.byName(), "Endorsed you on day " + e.day() + ".", "");
        page.buttons().button("Ask for an endorsement", "askend", null);
        page.heading("On the stump");
        Debate d = DEBATES.get(id);
        if (d != null && d.question() != null && d.asked && !d.answered.containsKey(me)) {
            Question q = d.question();
            page.text("The debate, question " + (d.round + 1) + ": " + q.ask(), 0);
            LifePage.Row b = page.buttons();
            for (int a = 0; a < 3; a++) b.button(q.answers()[a], "answer", LifePage.args("a", a));
        } else if (d != null && d.question() != null) {
            page.text("The debate is on: " + (d.asked ? "you've answered; the others are having their say." : "the next question is coming."), 4);
            page.buttons().button("Next question", "dnext", null, d.answered.containsKey(me), "Answer first");
        }
        boolean there = Hustings.atTheBoard(id, p);
        page.buttons().button("Make a speech", "speech", null, there && on, on ? "Speeches are made at the board" : "No election is under way")
            .button("Hold a debate", "debate", null, there && on, on ? "Debates are held at the board" : "No election is under way");
        page.text("Posters: craft a campaign poster (paper, ink, a sign and a dye) and set it down in town; six at most.", 4);
        if (s != null && !s.out()) page.buttons().button("Withdraw", "withdraw", null);
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    @Nullable
    @Override
    public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
        if (action.equals("confirm")) {
            if (!c.args.contains("ask")) return "!Nothing to confirm.";
            CompoundTag a = c.args.getCompound("ask");
            c.args.remove("ask");
            CompoundTag next = a.getCompound("args").copy();
            next.putBoolean("sure", true);
            return act(p, c, a.getString("a"), next);
        }
        if (action.equals("cancel")) { c.args.remove("ask"); return "Left as it was."; }
        c.args.remove("ask");
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        if (v == null) return "!No town near.";
        UUID id = v.id();
        switch (action) {
            case "hint" -> { Belonging.dismissHint(p.getUUID(), args.getString("id")); return ""; }
            case "open" -> { PlayerLife.open(p, args.getString("p"), null); return "#open:"; }
            case "stand" -> {
                String said = Hustings.stand(level, id, p, null);
                Hustings.Stand s = Hustings.of(id, p.getUUID());
                return s != null && !s.out() ? said : "!" + said;
            }
            case "cstand" -> { return CouncilChamber.stand(level, id, p); }
            case "cwithdraw" -> { return CouncilChamber.withdraw(level, id, p.getUUID()); }
            case "ask" -> { return FormPaths.ask(level, v, p, args.getString("post")); }
            case "promise" -> {
                Pledges.Pledge pl = Pledges.parse(args.getString("key"));
                if (pl == null) return "!That promise isn't on offer now.";
                String said = Hustings.promise(level, id, p.getUUID(), p.getName().getString(), pl);
                return said.startsWith("You're not") || said.startsWith("You've promised") ? "!" + said : said;
            }
            case "speech" -> {
                String said = Hustings.speech(level, p);
                Elections.Campaign camp = Elections.campaign(id);
                if (camp != null && said.startsWith("You spoke to ")) {
                    List<UUID> near = new ArrayList<>();
                    for (VillageFolkEntity f : Elections.voters(id)) if (f.distanceToSqr(p) < 24 * 24 && !f.isSleeping()) near.add(f.getUUID());
                    markHeard(id, p.getUUID(), camp.voteDay, near);
                }
                return said.startsWith("You spoke to ") ? said : "!" + said;
            }
            case "debate" -> { return startDebate(level, p); }
            case "answer" -> { return answer(level, p, num(args, "a")); }
            case "dnext" -> { return next(level, p); }
            case "askback" -> {                                                 // [mayortrust] the nearest grown folk not yet on the paper
                VillageFolkEntity best = null;
                double bd = 10 * 10;
                java.util.Set<UUID> signed = new HashSet<>();
                for (MayorPath.Backer b : MayorPath.paper(id, p.getUUID())) signed.add(b.id());
                for (VillageFolkEntity f : level.getEntitiesOfClass(VillageFolkEntity.class, p.getBoundingBox().inflate(10))) {
                    if (f.isBaby() || f.isSleeping() || f.isShowcase() || !id.equals(f.ownerId()) || signed.contains(f.getUUID())) continue;
                    double dd = f.distanceToSqr(p);
                    if (dd < bd) { bd = dd; best = f; }
                }
                if (best == null) return "!Nobody near enough who hasn't signed already. Walk about the town and ask: \"Would you back me for " + Government.title(id) + "?\"";
                String said = MayorPath.askBacking(best, p);
                FolkTalk.speak(best, FolkTalk.firstSentence(said));
                return best.displayNameCap() + ": " + said;
            }
            case "askend" -> {
                VillageFolkEntity best = null;
                double bd = 10 * 10;
                for (VillageFolkEntity f : level.getEntitiesOfClass(VillageFolkEntity.class, p.getBoundingBox().inflate(10))) {
                    if (f.isBaby() || f.isSleeping() || !id.equals(f.ownerId()) || !respected(f)) continue;
                    double dd = f.distanceToSqr(p);
                    if (dd < bd) { bd = dd; best = f; }
                }
                if (best == null) return "!Nobody the town listens to is near enough to ask. Find a councillor, a club's leader or a master of a trade.";
                String said = askEndorse(best, p);
                FolkTalk.speak(best, FolkTalk.firstSentence(said));
                return best.displayNameCap() + ": " + said;
            }
            case "endorse" -> {
                UUID who;
                try { who = UUID.fromString(args.getString("who")); } catch (IllegalArgumentException e) { return "!Choose a candidate."; }
                return endorse(level, id, p, who);
            }
            case "vote" -> {
                UUID who;
                try { who = UUID.fromString(args.getString("who")); } catch (IllegalArgumentException e) { return "!Choose a candidate."; }
                String[] r = GovActions.vote(level, v, p, who);
                return "ok".equals(r[1]) ? r[0] : "!" + r[0];
            }
            case "withdraw" -> {
                if (!args.getBoolean("sure")) return TownHall.ask(c, "withdraw", new CompoundTag(), "Take your name off the list? You can't stand again for two days.", "Yes, withdraw");
                return Hustings.withdraw(level, id, p.getUUID(), p.getName().getString());
            }
            default -> { return null; }
        }
    }

    /** A number from a button's arguments, sent as a number or as words. */
    static int num(CompoundTag args, String k) {
        if (args.contains(k, net.minecraft.nbt.Tag.TAG_STRING)) {
            try { return Integer.parseInt(args.getString(k).trim()); } catch (NumberFormatException e) { return 0; }
        }
        return args.getInt(k);
    }
}
