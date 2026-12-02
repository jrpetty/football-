package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.detective.Facts;
import com.jrpetty.mcassistant.detective.Lines;
import com.jrpetty.mcassistant.entity.Justice.Charge;
import com.jrpetty.mcassistant.entity.Justice.Ev;
import com.jrpetty.mcassistant.entity.Justice.JCase;
import com.jrpetty.mcassistant.entity.Justice.Stage;
import com.jrpetty.mcassistant.item.DetectiveItems;
import com.jrpetty.mcassistant.item.EvidenceBagItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [suspects] Players as suspects: questioned, searched, accused, arrested and tried, as folk are, by the same rules.
 * <ul>
 * <li><b>Questioned</b> by the watch (its guard walks up) or a sworn player detective (right-click the player with the
 *     badge or the case notebook, or its face on the board): the suspect gets a screen, "Where were you at nine in the
 *     evening on day 12?", and answers: somewhere in town (it picks the place), out of town, with somebody (it picks who),
 *     or it declines. The answer is held against where it really stood and who saw it there. A lie a witness gives the
 *     lie to is a slip (the court weighs it as it weighs a folk's); the truth a witness bears out clears it; the truth
 *     that puts it at the scene is a slip of its own; declining counts against it, a little. Nobody can see through a
 *     lie nobody can contradict.</li>
 * <li><b>Searched</b> by a sworn detective (or the watch), with its consent; refusing counts against it (a weight, never
 *     a conviction) and, with grounds, brings the watch back with a warrant to search it anyway. A search turns out its
 *     pack for the searcher and bags only what is the case's: the goods, marked as stolen, and the weapon with the blood
 *     still on it. Nothing else of it is ever taken; what is held as evidence goes back to it if it is cleared.</li>
 * <li><b>Accused</b>: rightly, and a warrant goes out (Justice): the guard walks to it, the irons, the walk to the cells,
 *     the court, the verdict by the case's evidence (Casework.convicts, as for a folk), and the sentence by the crime: a
 *     fine, the cells, banishment for a killing. Offline, the warrant waits for it. Wrongly, and the accuser takes the
 *     strikes, as it would accusing a folk. A player on a case's list can't run that case: it goes to the watch.</li>
 * </ul>
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class PlayerSuspects {

    private PlayerSuspects() {}

    static final String LINK = "detective:";

    /** A question or a search asked of a player and not yet answered: which case, who asked (a player or a guard), when. */
    record Ask(int caseId, UUID by, boolean byPlayer, String byName, long at) {}

    static final Map<UUID, Ask> QUESTIONS = new ConcurrentHashMap<>(), SEARCH_ASKS = new ConcurrentHashMap<>();
    /** How long a question waits for an answer (then it is taken as declined). */
    static final long ANSWER_WAIT = 1200;

    /** One thing said in a questioning, as the detective's page shows it: who said it, what, and its colour (0: plain). */
    record Said(String who, String text, int colour) {}

    /** What has been said between the watch and each player on each case ("case:player"), shown on the suspect page. */
    static final Map<String, List<Said>> TALK = new ConcurrentHashMap<>();
    static final int TALK_KEEP = 24;
    static final int ASKED = 0xFF3A4A6A, ANSWERED = 0xFF2A2A2A, GOOD = 0xFF2E6B2E, BAD = 0xFF8A2A1E, NOTE = 0xFF6A5A40;

    /** Put a line on the record of this case's questioning of this player, and bring any open page about them up to date. */
    static void said(ServerLevel level, Mystery m, UUID player, String who, String text, int colour) {
        List<Said> l = TALK.computeIfAbsent(m.id + ":" + player, k -> java.util.Collections.synchronizedList(new ArrayList<>()));
        l.add(new Said(who, text, colour));
        while (l.size() > TALK_KEEP) l.remove(0);
        refreshPages(level, player);
    }

    /** Every sworn player looking at this player's suspect page sees it change as it happens. */
    static void refreshPages(ServerLevel level, UUID player) {
        if (level.getServer() == null) return;
        for (ServerPlayer o : level.getServer().getPlayerList().getPlayers()) {
            PlayerLife.Ctx c = PlayerLife.ctx(o);
            if (c.page.equals("suspect") && player.toString().equals(c.args.getString("who"))) PlayerLife.refresh(o, "suspect");
        }
    }

    static List<Said> talk(Mystery m, UUID player) {
        List<Said> l = TALK.get(m.id + ":" + player);
        if (l == null) return List.of();
        synchronized (l) { return new ArrayList<>(l); }
    }

    /** The answer in the suspect's own words, as it chose it on its screen. */
    static String ownWords(ServerLevel level, Mystery m, String kind, String value) {
        return switch (kind) {
            case "place" -> "I was at " + value + ".";
            case "away" -> "I was out of town.";
            case "with" -> "I was with " + (uuid(value) == null ? "somebody" : nameOf(level, m, uuid(value))) + ".";
            default -> "I'd rather not say.";
        };
    }

    enum Job { QUESTION, SEARCH_ASK, SEARCH_WARRANT }

    /** A guard sent to a player: what for, which case, since when, whether it has spoken. */
    static final class GTask {
        final Job job;
        final int caseId;
        final UUID player;
        final long since;
        boolean told;
        int pathed;

        GTask(Job job, int caseId, UUID player, long since) {
            this.job = job;
            this.caseId = caseId;
            this.player = player;
            this.since = since;
        }
    }

    static final Map<UUID, GTask> GUARDS = new ConcurrentHashMap<>();

    public static void resetForTests() {
        QUESTIONS.clear();
        SEARCH_ASKS.clear();
        GUARDS.clear();
        PlayerCases.resetForTests();
        PlayerTrail.resetForTests();
    }

    // ------------------------------------------------------------------ lines

    static final String[] ASK_WORDS = {
        "A moment, {name}. Where were you at {hour}, day {day}?",
        "{name}. A question, if you don't mind. Where were you at {hour} on day {day}?",
        "Just routine, {name}. Where were you at {hour}, day {day}?",
        "I'm asking everybody, {name}. Where were you at {hour} on day {day}?",
        "Day {day}, {hour}, {name}. Where were you?",
        "Bear with me, {name}. Day {day}, {hour}: where were you?",
    };

    static final String[] SEARCH_WORDS = {
        "I'd like to see what's in your pockets, {name}. You can say no.",
        "Mind if I have a look through your things, {name}?",
        "Turn out your pockets for me, {name}? It's your choice.",
        "I'll need to search you, {name}, if you'll let me.",
        "Would you object to a search, {name}? Quick, and nothing taken that isn't ours.",
        "A look in your pack, {name}, if you've nothing to hide.",
    };

    static final String[] WARRANT_WORDS = {
        "The watch has a warrant to search you, {name}. Hold still.",
        "I've a warrant this time, {name}. Pockets.",
        "You said no before. The court said yes. Let's see it, {name}.",
        "Warrant, {name}. This won't take long.",
        "We'll do this properly now, {name}. Warrant's here.",
        "Arms out, {name}. The warrant covers it.",
    };

    static final String[] CAUGHT = {
        "{name} says {said}. {witness} says otherwise.",
        "{name}'s story: {said}. {witness} would have seen them, and didn't.",
        "{name} claims {said}. It doesn't square with {witness}.",
        "{name}: {said}. {witness} puts them somewhere else entirely.",
        "{said}, says {name}. {witness} is fairly sure that isn't true.",
        "{name} tells it as {said}. {witness} tells it differently.",
    };

    static final String[] CONFIRMED = {
        "{name} says {said}, and {witness} bears it out.",
        "{name}: {said}. {witness} agrees. Off the list.",
        "{name} was {said}; {witness} says so too.",
        "{name}'s account holds: {said}. {witness} confirms it.",
        "{said}, says {name}, and {witness} backs it up.",
        "{name} gives {said}. {witness} vouches for it. That'll do.",
    };

    static final String[] UNVERIFIED = {
        "{name} says {said}. Nobody can say otherwise. Or say so, either.",
        "{name}: {said}. No one to confirm it.",
        "{name} gives {said}. It may be true. It may not.",
        "{said}, says {name}. The watch can't check it.",
        "{name}'s answer: {said}. Unproven either way.",
        "{name} claims {said}. Nobody was about to agree or disagree.",
    };

    static final String[] AT_SCENE = {
        "{name} says {said}. That puts them at {place} at the hour.",
        "{name}: {said}. Which is to say, at {place} when it happened.",
        "{name} owns to being {said}. That's the scene, near enough.",
        "{said}, says {name}. A strange thing to admit: that's {place}.",
        "{name} was {said}, by their own account. Right where it happened.",
        "{name} places themselves {said}. At {place}, at the hour.",
    };

    static final String[] DECLINED = {
        "{name} would rather not say where they were.",
        "{name} declines to answer. Noted.",
        "{name} won't say. That's their right; it goes on the file all the same.",
        "No answer from {name}.",
        "{name} says it's nobody's business. The board disagrees, mildly.",
        "{name} keeps it to themselves.",
    };

    static final String[] REFUSED = {
        "{name} refused to be searched.",
        "{name} won't turn out their pockets. Noted.",
        "{name} declined a search. It goes on the file.",
        "No search: {name} said no.",
        "{name} would rather keep their things to themselves.",
        "{name} refused. Polite about it, at least.",
    };

    static final String[] ACCUSED_TOLD = {
        "{by} has accused you of {kind} at {place}. A warrant is out; the watch will come for you.",
        "{by} says you did the {kind} at {place}. The watch has a warrant with your name on it.",
        "You've been named for the {kind} at {place}, by {by}. Expect the watch.",
        "{by} has put your name to the {kind} at {place}. There's a warrant now.",
        "The {kind} at {place}: {by} says it was you, and the watch has taken out a warrant.",
        "{by} accused you of the {kind} at {place}. A guard will be along with the warrant.",
    };

    static final String[] WRONGLY_TOLD = {
        "{by} has accused you of the {kind} at {place}. The watch has nothing on you, and says so.",
        "{by} says you did the {kind} at {place}. Nothing ties you to it. A complaint goes against {by}.",
        "You've been accused of the {kind} at {place} by {by}. The watch isn't interested.",
        "{by} pointed at you for the {kind} at {place}. The board notes it, and notes it was wrong.",
        "An accusation from {by}: the {kind} at {place}. It didn't stick.",
        "{by} tried to pin the {kind} at {place} on you. It went on {by}'s record, not yours.",
    };

    static final String[] TOO_CLOSE = {
        "You can't work this one: you were in town at the hour, and you're on its list. The watch keeps it.",
        "Not this case. You're one of its suspects until you're cleared. The watch has it.",
        "The watch won't hand you a case with your own name on the list. It stays with them.",
        "You were about at the hour. Until somebody clears you, it's the watch's case.",
        "A detective on their own suspect list? No. The watch keeps it.",
        "Clear your own name first. The watch has this one.",
    };

    static String fill(String[] lines, Random r, String... kv) {
        return Lines.fill(Lines.pick(r, lines), kv);
    }

    // ------------------------------------------------------------------ who is on which list

    /** The current cases (reported) with this player among the suspects, latest first. */
    static List<Mystery> suspectIn(UUID player, @Nullable UUID village) {
        List<Mystery> out = new ArrayList<>();
        for (Mystery m : Detective.all()) {
            if (!m.status.current() || !m.reported || !m.players.contains(player)) continue;
            if (village != null && !village.equals(m.village)) continue;
            out.add(m);
        }
        out.sort((a, b) -> Integer.compare(b.id, a.id));
        return out;
    }

    /** Still left by the clues (not cleared, not ruled out): on the list as it stands. */
    static boolean onList(Mystery m, UUID player) {
        for (Facts f : m.left()) if (f.id().equals(player)) return true;
        return false;
    }

    /** May this player take (or keep) this case? Not while it is on the list itself. */
    public static boolean mayTake(Mystery m, UUID player) {
        return !m.players.contains(player) || m.cleared.contains(player) || !onList(m, player);
    }

    static String tooClose(Random r) {
        return Lines.pick(r, TOO_CLOSE);
    }

    @Nullable
    static ServerPlayer online(ServerLevel level, UUID who) {
        return level.getServer() == null ? null : level.getServer().getPlayerList().getPlayer(who);
    }

    static String nameOf(ServerLevel level, Mystery m, UUID who) {
        Facts f = m.suspect(who);
        if (f != null) return f.name();
        ServerPlayer p = online(level, who);
        return p != null ? Belonging.called(p) : Mischief.nameOf(level, m.village, who);
    }

    /** "nine in the evening", the day. */
    static String hour(Mystery m) {
        return PlayerCases.hourWords(m.time).replaceFirst("^about ", "");
    }

    // ------------------------------------------------------------------ questioning

    /** A sworn detective (or a guard) asks a player where it was: its screen opens. Returns what the asker is told. */
    static String ask(ServerLevel level, Entity by, ServerPlayer target, Mystery m) {
        Random r = new Random(level.getGameTime() ^ target.getUUID().hashCode());
        if (by instanceof ServerPlayer a) {
            if (!Accusations.police(m.village, a)) return "!Only the watch or a sworn constable asks the questions.";
            if (a == target) return "!You can't question yourself. Well, you can, but it won't go on the file.";
            if (a.distanceTo(target) > 8 || a.level() != target.level()) return "!Ask them to their face: they're too far off.";
            if (m.investigatorPlayer && a.getUUID().equals(m.investigator)) Casework.touch(m);
        }
        if (!m.players.contains(target.getUUID())) return "!" + Belonging.called(target) + " isn't on that case's list.";
        String prior = m.answers.get(target.getUUID());
        if (prior != null) return Belonging.called(target) + " has answered already: " + prior.split("\\|", -1)[1] + ".";
        if (m.declined.contains(target.getUUID())) return Belonging.called(target) + " has already declined to say.";
        if (QUESTIONS.containsKey(target.getUUID())) return "!" + Belonging.called(target) + " is already being asked something.";
        String byName = by instanceof ServerPlayer a ? Belonging.called(a) : by instanceof VillageFolkEntity g ? g.displayNameCap() : "The watch";
        QUESTIONS.put(target.getUUID(), new Ask(m.id, by.getUUID(), by instanceof ServerPlayer, byName, level.getGameTime()));
        m.asked.merge(target.getUUID(), 1, Integer::sum);
        String words = fill(ASK_WORDS, r, "name", Belonging.first(target), "hour", hour(m), "day", String.valueOf(m.time / 24000L));
        if (by instanceof VillageFolkEntity g) FolkTalk.speak(g, words);
        else target.sendSystemMessage(Component.literal(byName + ": " + words).withStyle(ChatFormatting.YELLOW));
        said(level, m, target.getUUID(), byName, words, ASKED);
        PlayerLife.open(target, "alibi", LifePage.args("case", m.id));
        Detective.changed();
        return "You ask " + Belonging.called(target) + " where they were at " + hour(m) + " on day " + (m.time / 24000L) + ".";
    }

    /** The suspect's answer: "place" (and which), "away", "with" (and whom), or "decline". Returns its own confirmation. */
    static String answer(ServerPlayer b, String kind, String value) {
        Ask a = QUESTIONS.remove(b.getUUID());
        if (a == null) return "!Nobody's asking you anything just now.";
        Mystery m = Detective.get(a.caseId());
        ServerLevel level = b.serverLevel();
        if (m == null) return "!That's been seen to.";
        said(level, m, b.getUUID(), Belonging.called(b), ownWords(level, m, kind, value), ANSWERED);
        String result = judge(level, m, b.getUUID(), kind, value, a);
        String said = switch (kind) {
            case "place" -> "you said you were at " + value;
            case "away" -> "you said you were out of town";
            case "with" -> "you said you were with " + (uuid(value) == null ? "somebody" : nameOf(level, m, uuid(value)));
            default -> "you said nothing";
        };
        return "Answered: " + said + ".";
    }

    /** Held against where it stood, whom it was with and who saw it. Returns how it stood ("caught", "confirmed"...). */
    static String judge(ServerLevel level, Mystery m, UUID b, String kind, String value, Ask a) {
        Villages.Village v = Villages.get(m.village);
        Random r = new Random(m.id * 31L + b.hashCode());
        String name = nameOf(level, m, b);
        BlockPos at = m.stoodAt(b);
        boolean atScene = at != null && at.distSqr(m.where) <= 12 * 12;
        String result, said, witness = "";
        switch (kind) {
            case "place" -> {
                said = "at " + value;
                boolean truth = at != null && v != null && Justice.placeOf(level, v, at).equals(value);
                if (truth) {
                    String w = corroborate(level, m, b, at);
                    result = atScene ? "scene" : w != null ? "confirmed" : "unverified";
                    if (w != null) witness = w;
                } else {
                    String w = contradict(level, m, b, v, value);
                    result = w != null ? "caught" : "unverified";
                    if (w != null) witness = w;
                }
            }
            case "away" -> {
                said = "out of town";
                if (at == null) { result = "confirmed"; witness = "the watch's own book"; }
                else {
                    UUID s = m.seenBy.get(b);
                    VillageFolkEntity f = s == null ? null : Civics.find(level, s);
                    if (f != null && f.isAlive()) { result = "caught"; witness = f.displayNameCap(); }
                    else result = "unverified";
                }
            }
            case "with" -> {
                UUID who = uuid(value);
                said = "with " + (who == null ? "somebody" : nameOf(level, m, who));
                BlockPos theirs = who == null ? null : m.stoodAt(who);
                boolean truth = who != null && (who.equals(m.with.get(b)) || at != null && theirs != null && at.distSqr(theirs) <= 8 * 8);
                VillageFolkEntity f = who == null ? null : Civics.find(level, who);
                boolean canSay = f != null && f.isAlive() || who != null && m.players.contains(who);
                if (truth) {
                    result = atScene ? "scene" : canSay ? "confirmed" : "unverified";
                    if (canSay) witness = nameOf(level, m, who);
                } else {
                    result = canSay ? "caught" : "unverified";
                    if (canSay) witness = nameOf(level, m, who);
                }
            }
            default -> { said = "nothing"; result = "declined"; }
        }
        String line = switch (result) {
            case "caught" -> fill(CAUGHT, r, "name", name, "said", said, "witness", witness);
            case "confirmed" -> fill(CONFIRMED, r, "name", name, "said", said, "witness", witness);
            case "scene" -> fill(AT_SCENE, r, "name", name, "said", said, "place", m.place);
            case "declined" -> fill(DECLINED, r, "name", name);
            default -> fill(UNVERIFIED, r, "name", name, "said", said);
        };
        if (result.equals("declined")) m.declined.add(b);
        else m.answers.put(b, kind + "|" + said + "|" + result);
        if (result.equals("declined") && !kind.equals("decline")) said(level, m, b, name, "(No answer. Taken as declined.)", NOTE);
        said(level, m, b, "The file", line, switch (result) {
            case "caught", "scene" -> BAD;
            case "confirmed" -> GOOD;
            default -> NOTE;
        });
        // A lie given the lie, or the truth that puts the culprit at the scene: a slip, as a folk's to the watch.
        if (result.equals("caught") || result.equals("scene") && m.guilty(b)) {
            m.slips.add(b);
            if (b.equals(m.accused)) m.slipped = true;
        }
        if (result.equals("confirmed") && !m.guilty(b)) m.cleared.add(b);
        Entity by = a.byPlayer() ? online(level, a.by()) : Civics.find(level, a.by());
        Detective.note(m, by, "Asked " + name + " where they were at " + hour(m) + ". " + line, !a.byPlayer());
        if (a.byPlayer()) {
            ServerPlayer asker = online(level, a.by());
            if (asker != null) asker.sendSystemMessage(Component.literal(line).withStyle(result.equals("caught") || result.equals("scene") ? ChatFormatting.GOLD : ChatFormatting.GRAY));
        } else {
            VillageFolkEntity g = Civics.find(level, a.by());
            if (g != null) FolkTalk.speak(g, switch (result) {
                case "caught" -> FolkTalk.pick(g.getRandom(), "That's not what I've heard.", "Funny. That isn't how I heard it.", "Is it, now.",
                    "We'll see about that.", "I'll be writing that down. And the other version.", "Hm. Somebody's got their days muddled.");
                case "confirmed" -> FolkTalk.pick(g.getRandom(), "That checks out. Thank you.", "Good. That's you off my list.", "Fair enough. Sorry to trouble you.",
                    "That'll do. Thanks.", "Right. Mind how you go.", "Noted, and borne out. Thank you.");
                case "declined" -> FolkTalk.pick(g.getRandom(), "As you like. It goes on the file.", "Your right. Not a wise one.", "Noted.",
                    "Suit yourself.", "I'll put 'declined', then.", "Very well.");
                default -> FolkTalk.pick(g.getRandom(), "Noted.", "Right. Thank you.", "I'll write that down.", "If you say so.", "Hm. All right.", "Thanks.");
            });
        }
        Detective.changed();
        CrimeBoard.refresh(m.village);
        return result;
    }

    /** Who bears out that the player was really there: a folk who saw it, a companion, a folk stood near. */
    @Nullable
    static String corroborate(ServerLevel level, Mystery m, UUID b, BlockPos at) {
        UUID s = m.seenBy.get(b);
        VillageFolkEntity f = s == null ? null : Civics.find(level, s);
        if (f != null && f.isAlive()) return f.displayNameCap();
        UUID w = m.with.get(b);
        if (w != null) {
            VillageFolkEntity o = Civics.find(level, w);
            if (o != null && o.isAlive() || m.players.contains(w)) return nameOf(level, m, w);
        }
        for (Facts o : m.suspects) {
            if (o.id().equals(b) || m.players.contains(o.id()) || o.accounted()) continue;
            BlockPos p = m.stoodAt(o.id());
            if (p != null && p.distSqr(at) <= 16 * 16) return o.name();
        }
        return null;
    }

    /** Who gives the lie to "I was at this place": a folk that saw it elsewhere, or a folk at that place at the hour. */
    @Nullable
    static String contradict(ServerLevel level, Mystery m, UUID b, @Nullable Villages.Village v, String place) {
        UUID s = m.seenBy.get(b);
        VillageFolkEntity f = s == null ? null : Civics.find(level, s);
        if (f != null && f.isAlive()) return f.displayNameCap();
        if (v == null) return null;
        List<BlockPos> spots = new ArrayList<>();
        if (place.equals("the square")) spots.add(v.centre());
        for (com.jrpetty.mcassistant.village.Ledger.Building k : com.jrpetty.mcassistant.village.Ledger.buildings(v.id())) {
            if (Villages.spoken(k.structure()).equals(place)) spots.add(k.anchor());
        }
        for (Facts o : m.suspects) {
            if (o.id().equals(b) || m.players.contains(o.id()) || o.accounted()) continue;
            BlockPos p = m.stoodAt(o.id());
            if (p == null) continue;
            for (BlockPos q : spots) if (p.distSqr(q) <= 16 * 16) {
                VillageFolkEntity x = Civics.find(level, o.id());
                if (x != null && x.isAlive()) return o.name();
            }
        }
        return null;
    }

    /** A button's case number, sent as a number (the screen) or as words (the camera's dev hand). */
    static int caseArg(CompoundTag args) {
        if (args.contains("case", Tag.TAG_STRING)) try { return Integer.parseInt(args.getString("case").trim()); } catch (NumberFormatException e) { return 0; }
        return args.getInt("case");
    }

    @Nullable
    static UUID uuid(String s) {
        try { return s == null || s.isEmpty() ? null : UUID.fromString(s); } catch (IllegalArgumentException e) { return null; }
    }

    // ------------------------------------------------------------------ searching

    /** A search asked for: the suspect's screen opens (consent or refuse). */
    static String askSearch(ServerLevel level, Entity by, ServerPlayer target, Mystery m) {
        Random r = new Random(level.getGameTime() ^ target.getUUID().hashCode() * 7L);
        if (by instanceof ServerPlayer a) {
            if (!Accusations.police(m.village, a)) return "!Only the watch or a sworn constable searches anybody.";
            if (a == target) return "!Turning out your own pockets proves very little.";
            if (a.distanceTo(target) > 8 || a.level() != target.level()) return "!Get closer: within a few paces.";
            if (m.investigatorPlayer && a.getUUID().equals(m.investigator)) Casework.touch(m);
        }
        if (!m.players.contains(target.getUUID())) return "!" + Belonging.called(target) + " isn't on that case's list.";
        if (SEARCH_ASKS.containsKey(target.getUUID())) return "!They're already being asked.";
        String byName = by instanceof ServerPlayer a ? Belonging.called(a) : by instanceof VillageFolkEntity g ? g.displayNameCap() : "The watch";
        SEARCH_ASKS.put(target.getUUID(), new Ask(m.id, by.getUUID(), by instanceof ServerPlayer, byName, level.getGameTime()));
        String words = fill(SEARCH_WORDS, r, "name", Belonging.first(target));
        if (by instanceof VillageFolkEntity g) FolkTalk.speak(g, words);
        else target.sendSystemMessage(Component.literal(byName + ": " + words).withStyle(ChatFormatting.YELLOW));
        said(level, m, target.getUUID(), byName, words, ASKED);
        PlayerLife.open(target, "searchme", LifePage.args("case", m.id));
        return "You ask " + Belonging.called(target) + " to turn out their pockets.";
    }

    /** The suspect's choice on its screen. */
    static String consent(ServerPlayer b, boolean yes) {
        Ask a = SEARCH_ASKS.remove(b.getUUID());
        if (a == null) return "!Nobody's asking to search you.";
        Mystery m = Detective.get(a.caseId());
        ServerLevel level = b.serverLevel();
        if (m == null) return "!That's been seen to.";
        Entity by = a.byPlayer() ? online(level, a.by()) : Civics.find(level, a.by());
        said(level, m, b.getUUID(), Belonging.called(b), yes ? "Go on, then." : "No. You're not going through my things.", ANSWERED);
        if (yes) {
            search(level, b, by, m, false);
            return "You turn out your pockets.";
        }
        refuse(level, b, m, by, a.byPlayer());
        return "You refuse to be searched. It goes on the file.";
    }

    /** Refused: on the file, a little against it; with grounds, the watch comes back with a warrant. */
    static void refuse(ServerLevel level, ServerPlayer b, Mystery m, @Nullable Entity by, boolean byPlayer) {
        Random r = new Random(m.id + level.getGameTime());
        m.refused.merge(b.getUUID(), 1, Integer::sum);
        String line = fill(REFUSED, r, "name", Belonging.called(b));
        boolean grounds = onList(m, b.getUUID()) && !m.found().isEmpty();
        Villages.Village v = Villages.get(m.village);
        boolean sent = false;
        if (grounds && v != null) sent = send(level, v, m, b, Job.SEARCH_WARRANT);
        Detective.note(m, by, line + (sent ? " The watch has asked the court for a warrant to search them." : ""), !byPlayer);
        said(level, m, b.getUUID(), "The file", line + (sent ? " The watch has asked the court for a warrant." : ""), BAD);
        if (by instanceof ServerPlayer a) a.sendSystemMessage(Component.literal(line + (sent ? " The watch will come back with a warrant." : "")).withStyle(ChatFormatting.GOLD));
        Detective.changed();
    }

    /** A wound's weapon sort, from the cause, or "". */
    static String woundSort(Mystery m) {
        String c = m.cause.toLowerCase(Locale.ROOT);
        if (c.contains("arrow")) return "bow";
        if (c.contains("axe")) return "axe";
        if (c.contains("blade") || c.contains("stab")) return "blade";
        if (c.contains("blunt")) return "tool";
        return "";
    }

    /**
     * The search: the pack turned out for the searcher, line by line; what is a case's (marked: the goods, the weapon
     * with blood on it) bagged and tagged and off it; nothing else touched. Returns what was found of the case's.
     */
    static List<String> search(ServerLevel level, ServerPlayer b, @Nullable Entity by, Mystery m, boolean warrant) {
        List<String> seen = new ArrayList<>(), found = new ArrayList<>();
        String byName = by instanceof ServerPlayer a ? Belonging.called(a) : by instanceof VillageFolkEntity g ? g.displayNameCap() : "The watch";
        String sort = m.kind.violent() ? woundSort(m) : "";
        for (int i = 0; i < b.getInventory().getContainerSize(); i++) {
            ItemStack s = b.getInventory().getItem(i);
            if (s.isEmpty()) continue;
            String words = (s.getCount() > 1 ? s.getCount() + " " : "") + s.getHoverName().getString().toLowerCase(Locale.ROOT);
            int id = Misdeeds.caseOf(s);
            Mystery k = id > 0 ? Detective.get(id) : null;
            if (k != null && k.status.current()) {
                b.getInventory().setItem(i, ItemStack.EMPTY);
                found.add(take(level, b, s, k, by, byName));
                seen.add(words + " (bagged: case " + k.id + ")");
                continue;
            }
            if (!sort.isEmpty() && PlayerCases.category(s, null).equals(sort)) words += " (the right sort for the wound, but clean)";
            seen.add(words);
        }
        b.getInventory().setChanged();
        m.searched.add(b.getUUID());
        String name = Belonging.called(b);
        String note = byName + (warrant ? ", with a warrant," : "") + " searched " + name + ": " + (found.isEmpty() ? "nothing to do with the case."
            : "found " + String.join(", ", found) + ".");
        Detective.note(m, by, note, !(by instanceof ServerPlayer));
        said(level, m, b.getUUID(), "Turned out", seen.isEmpty() ? "Nothing at all." : Casework.cap(String.join(", ", seen)) + ".", ANSWERED);
        said(level, m, b.getUUID(), "The file", found.isEmpty() ? "Nothing of the case's on them." : "Taken as evidence: " + String.join(", ", found) + ".",
            found.isEmpty() ? NOTE : BAD);
        if (by instanceof ServerPlayer a) {
            a.sendSystemMessage(Component.literal("Searched " + name + ". Turned out: " + (seen.isEmpty() ? "nothing at all." : String.join(", ", seen) + "."))
                .withStyle(ChatFormatting.GOLD));
            if (found.isEmpty()) a.sendSystemMessage(Component.literal("Nothing of the case's on them.").withStyle(ChatFormatting.GRAY));
        }
        b.sendSystemMessage(Component.literal(byName + " went through your pockets" + (found.isEmpty() ? " and found nothing they wanted." : " and took " + String.join(", ", found) + " as evidence."))
            .withStyle(found.isEmpty() ? ChatFormatting.GRAY : ChatFormatting.RED));
        Detective.changed();
        CrimeBoard.refresh(m.village);
        return found;
    }

    /** A case's thing off a player: held as evidence (a weapon) or back to the town for its owner (goods); the clue found. */
    static String take(ServerLevel level, ServerPlayer b, ItemStack s, Mystery k, @Nullable Entity by, String byName) {
        String what = s.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME) ? s.getHoverName().getString()
            : (s.getCount() > 1 ? s.getCount() + " " : "") + s.getHoverName().getString().toLowerCase(Locale.ROOT);
        boolean weapon = k.kind.violent();
        String kind = weapon ? "weapon" : "goods";
        Villages.Village v = Villages.get(k.village);
        if (weapon) {
            CompoundTag held = new CompoundTag();
            held.putUUID("owner", b.getUUID());
            held.put("stack", s.save(level.registryAccess()));
            k.kept.add(held);
        } else if (v != null) {
            ItemStack back = s.copy();
            back.remove(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
            Crafts.store(level, v, back);                                     // back to the town, for its owner
        }
        String where = "on " + Belonging.called(b);
        String when = Detective.when(level.getDayTime());
        if (by instanceof ServerPlayer a) {
            ItemStack bag = EvidenceBagItem.sealed(DetectiveItems.EVIDENCE_BAG.get(), k.id, -1, kind, what, where, a.getName().getString(), when);
            Mint.make(Mint.Reason.RECORD, bag);                                // [organic] a record token, a note of what was found
            if (!a.getInventory().add(bag)) a.drop(bag, false);
        }
        k.evidence.add(kind + "|" + what + "|" + where + "|" + byName + "|" + when);
        for (Mystery.Clue c : k.clues) {
            if ((c.kind.equals("weapon_person") || c.kind.equals("goods_person")) && !c.found && c.leads.stream().anyMatch(l -> l.set().contains(b.getUUID()))) {
                Breadcrumbs.found(level, k, c, by);
            }
        }
        return what + " (case " + k.id + ")";
    }

    /** The arrest's search (Arrests.search): a detective case's things found on the prisoner too. */
    static void arrestSearch(ServerLevel level, ServerPlayer p, @Nullable VillageFolkEntity guard, List<String> found) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            int id = Misdeeds.caseOf(s);
            Mystery k = id > 0 ? Detective.get(id) : null;
            if (k == null || !k.status.current() || !k.isPlayer(p.getUUID())) continue;
            p.getInventory().setItem(i, ItemStack.EMPTY);
            String what = take(level, p, s, k, guard, guard == null ? "The watch" : guard.displayNameCap());
            found.add(what);
            Detective.note(k, guard, "Found on " + Belonging.called(p) + " at the arrest: " + what + ".", true);
        }
        p.getInventory().setChanged();
    }

    /** The case closed: what was held from a player as evidence goes back to it, unless it was found guilty (forfeit). */
    static void closed(ServerLevel level, Mystery m) {
        if (m.kept.isEmpty()) return;
        Villages.Village v = Villages.get(m.village);
        for (CompoundTag t : m.kept) {
            if (!t.hasUUID("owner")) continue;
            UUID owner = t.getUUID("owner");
            ItemStack s = ItemStack.parseOptional(level.registryAccess(), t.getCompound("stack"));
            if (s.isEmpty()) continue;
            s.remove(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
            if (m.status == Mystery.Status.SOLVED && m.guilty(owner)) {
                if (v != null) Crafts.store(level, v, s);
                continue;
            }
            Detective.returnItem(owner, s, "The watch hands back your " + s.getHoverName().getString().toLowerCase(Locale.ROOT) + " from case " + m.id + ".");
        }
        m.kept.clear();
        Detective.changed();
    }

    // ------------------------------------------------------------------ the accusation, the warrant, the court

    /** "I'm accusing you": rightly, a warrant; wrongly, the strikes are the accuser's. */
    static String accuse(ServerLevel level, ServerPlayer a, ServerPlayer b, Mystery m) {
        Random r = new Random(level.getGameTime() ^ m.id);
        if (a == b) return "!You can't accuse yourself. Go and see the watch if you want to confess.";
        if (!m.status.current()) return "!That case is closed.";
        if (a.distanceTo(b) > 12 || a.level() != b.level()) return "!Say it to their face: they're too far off.";
        m.followers.add(a.getUUID());
        String aName = Belonging.called(a), bName = Belonging.called(b);
        Villages.Village v = Villages.get(m.village);
        if (m.guilty(b.getUUID())) {
            Detective.note(m, a, aName + " accused " + bName + " of " + m.kind.word + ".", false);
            Casework.name(level, m, b.getUUID(), bName, a.getUUID());
            CrimeBoard.solvedBy(m, a);
            if (v != null) warrant(level, v, m);
            b.sendSystemMessage(Component.literal(fill(ACCUSED_TOLD, r, "by", aName, "kind", m.kind.word, "place", m.place)).withStyle(ChatFormatting.RED));
            return "You accuse " + bName + " of the " + m.kind.word + ". The watch takes out a warrant.";
        }
        CompoundTag pl = Detective.player(a.getUUID());
        String key = "strikes:" + m.village;
        pl.putInt(key, pl.getInt(key) + 1);
        Standing.stir(m.village, a.getUUID());
        Detective.note(m, a, aName + " accused " + bName + " of " + m.kind.word + ". Nothing ties them to it.", false);
        Accusations.strike(level, a, m.village, pl.getInt(key));
        Detective.changed();
        b.sendSystemMessage(Component.literal(fill(WRONGLY_TOLD, r, "by", aName, "kind", m.kind.word, "place", m.place)).withStyle(ChatFormatting.GRAY));
        return "!" + bName + " denies it, and nothing on the file ties them to it. A complaint goes against you.";
    }

    static Charge chargeOf(Mystery.Kind k) {
        return switch (k) {
            case MURDER -> Charge.MURDER;
            case ASSAULT -> Charge.ASSAULT;
            case BURGLARY -> Charge.BURGLARY;
            case VANDALISM -> Charge.VANDALISM;
            case FRAUD -> Charge.FRAUD;
            default -> Charge.THEFT;
        };
    }

    /**
     * The named player is the culprit: the court's case (Justice), a warrant with the evidence the case has found on it.
     * The guard walks to the player while it is in town and online (it waits for it otherwise): the irons, the search, the
     * walk to the cells, the court.
     */
    static void warrant(ServerLevel level, Villages.Village v, Mystery m) {
        UUID b = m.accused;
        if (b == null || !m.isPlayer(b) || !m.guilty(b)) return;
        if (m.jcase > 0) {
            JCase o = Justice.get(m.jcase);
            if (o != null && (o.stage.open() || o.joinedTo != 0)) return;
        }
        JCase c = Justice.open(level, v.id(), chargeOf(m.kind), b, m.accusedName, true, m.victim, m.victimName, false, m.place, m.where);
        c.intent = m.kind == Mystery.Kind.MURDER ? Math.max(2, m.intent) : m.intent;
        c.goods = m.goods;
        c.worth = Math.max(2, m.coins + 2);
        c.notes.add(LINK + m.id);
        c.notes.add("named on detective case " + m.id + " (" + m.title() + ")");
        for (Mystery.Clue k : m.clues) if (k.found) c.evidence.add(new Ev("CLUE", Character.toLowerCase(k.text.charAt(0)) + k.text.substring(1).replaceAll("\\.$", ""), k.strong ? 3.0 : 1.0, true));
        if (m.slips.contains(b)) c.evidence.add(new Ev("SLIP", m.accusedName + "'s account of where they were did not hold", 2.0, true));
        if (m.refused.getOrDefault(b, 0) > 0) c.evidence.add(new Ev("REFUSED", m.accusedName + " refused to be searched", 1.0, true));
        c.stage = Stage.WARRANT;
        if (m.investigator != null && !m.investigatorPlayer) { c.officer = m.investigator; c.officerName = m.investigatorName; }
        else c.officerName = m.investigatorName.isEmpty() ? "the watch" : m.investigatorName;
        m.jcase = c.id;
        Detective.note(m, null, "A warrant is out for " + m.accusedName + " (court case " + c.id + ").", true);
        Police.log(v.id(), level.getDayTime(), "warrant", "a warrant for " + m.accusedName + ": " + m.title(), null, 0);
        Villages.tell(v.id(), level.getDayTime() / 24000L, "the watch has a warrant out for " + m.accusedName + " for " + m.kind.word + " at " + m.place);
        ServerPlayer p = online(level, b);
        if (p != null) Justice.notice(p, "A warrant for your arrest", "You are named for " + m.kind.word + " at " + m.place + " (case " + m.id + "). The watch has a warrant.",
            "A guard will come for you whenever you're in town. Running makes it worse; giving yourself up to any guard counts in your favour.");
        Justice.changed();
        Detective.changed();
    }

    /** The court's case a detective case went to, or null. */
    @Nullable
    static Mystery linked(JCase k) {
        for (String n : k.notes) {
            if (!n.startsWith(LINK)) continue;
            try { return Detective.get(Integer.parseInt(n.substring(LINK.length()))); } catch (NumberFormatException e) { return null; }
        }
        return null;
    }

    /** Assize's verdict on a detective case: by the case's own evidence, as the folk's court weighs it. Null: not one. */
    @Nullable
    static Boolean ruling(JCase k) {
        Mystery m = linked(k);
        if (m == null) return null;
        if (!k.accused.equals(m.accused)) return Boolean.FALSE;
        return Casework.convicts(m);
    }

    /** The case, kept in step with its court case (Casework.round): true while the court has it. */
    static boolean sync(ServerLevel level, Villages.Village v, Mystery m) {
        if (m.jcase <= 0) return false;
        JCase c = Justice.get(m.jcase);
        if (c == null) { m.jcase = 0; return false; }
        JCase main = c.joinedTo != 0 && Justice.get(c.joinedTo) != null ? Justice.get(c.joinedTo) : c;
        Stage st = c.stage == Stage.CONVICTED || c.stage == Stage.ACQUITTED ? c.stage : main.stage;
        switch (st) {
            case ARREST, REMAND -> {
                if (m.status != Mystery.Status.ARREST) {
                    m.status = Mystery.Status.ARREST;
                    Detective.note(m, null, m.accusedName + " arrested on suspicion of " + m.kind.word + ".", true);
                }
            }
            case TRIAL -> {
                if (m.status != Mystery.Status.COURT) {
                    m.status = Mystery.Status.COURT;
                    Detective.note(m, null, m.accusedName + " is before the court.", true);
                }
            }
            case CONVICTED -> { convicted(level, v, m, c); return true; }
            case ACQUITTED, UNSOLVED, EXCUSED -> { acquitted(level, v, m); return true; }
            default -> { if (m.status == Mystery.Status.OPEN) m.status = Mystery.Status.SUSPECT; }
        }
        Detective.changed();
        return true;
    }

    static void convicted(ServerLevel level, Villages.Village v, Mystery m, JCase c) {
        String sentence = c.sentence.isEmpty() ? "as the court sees fit" : c.sentence;
        m.verdict = "Guilty. " + Casework.cap(sentence) + ".";
        m.status = Mystery.Status.SOLVED;
        Detective.note(m, null, "The court found " + m.accusedName + " guilty of " + (c.finding.isEmpty() ? m.kind.word : c.finding) + ". " + Casework.cap(sentence) + ".", true);
        Villages.tell(v.id(), level.getDayTime() / 24000L, m.accusedName + " was found guilty of " + m.kind.word + " at " + m.place);
        // The town's own book: an offence on its ledger, as Laws keeps them.
        int[] r = com.jrpetty.mcassistant.village.Ledger.record(v.id(), c.accused);
        r[0]++;
        com.jrpetty.mcassistant.village.Ledger.record(v.id(), c.accused, r);
        Casework.mend(level, m);
        CrimeBoard.payBounty(level, m);
        Casework.close(level, m);
        Detective.changed();
    }

    static void acquitted(ServerLevel level, Villages.Village v, Mystery m) {
        m.verdict = "Not guilty: the evidence wasn't there.";
        Detective.note(m, null, "The court let " + m.accusedName + " go: not enough evidence.", true);
        m.status = Mystery.Status.OPEN;
        m.accused = null;
        m.accusedName = "";
        m.slipped = false;
        m.jcase = 0;
        m.acquittals++;
        m.watchStep += 2;
        if (m.acquittals >= 2) {
            m.status = Mystery.Status.COLD;
            Detective.note(m, null, "Gone cold. " + Lines.pick(new Random(m.id), Casework.TWICE_LET_GO), true);
            Casework.close(level, m);
        }
        Detective.changed();
    }

    // ------------------------------------------------------------------ the watch's part

    /**
     * The watch's questioning reaches a player on the list (Casework.question): it sends a guard to ask, then to ask to
     * search it, then (with grounds and a refusal) to search it on a warrant; a culprit who gave itself away, or was
     * found with the case's things, is named. 0 nothing more to do with this one, 1 at it (or waiting), 2 named.
     */
    static int watchStep(ServerLevel level, Mystery m, @Nullable VillageFolkEntity g, UUID b) {
        if (m.cleared.contains(b)) return 0;
        Villages.Village v = Villages.get(m.village);
        if (v == null) return 0;
        if (QUESTIONS.containsKey(b) || SEARCH_ASKS.containsKey(b) || busyOn(b)) return 1;
        boolean answered = m.answers.containsKey(b) || m.declined.contains(b);
        ServerPlayer p = online(level, b);
        boolean here = p != null && p.level() == level && v.id().equals(PlayerTrail.townAt(level, p.blockPosition()));
        if (!answered && m.asked.getOrDefault(b, 0) == 0) {
            m.asked.merge(b, 1, Integer::sum);
            if (!here || !send(level, v, m, p, Job.QUESTION)) {
                Detective.note(m, g, "Went to ask " + nameOf(level, m, b) + " where they were. Couldn't find them in town.", true);
            }
            return 1;
        }
        boolean caseThings = false;
        for (Mystery.Clue c : m.clues) {
            if ((c.kind.equals("weapon_person") || c.kind.equals("goods_person")) && c.found && c.leads.stream().anyMatch(l -> l.set().contains(b))) caseThings = true;
        }
        if (m.guilty(b) && (m.slips.contains(b) || caseThings) && !b.equals(m.accused)) {
            Casework.name(level, m, b, nameOf(level, m, b), null);
            Detective.note(m, g, nameOf(level, m, b) + " named as suspect" + (caseThings ? ": the case's things were found on them." : ": their account didn't hold."), true);
            return 2;
        }
        boolean toFind = false;
        for (Mystery.Clue c : m.clues) if ((c.kind.equals("weapon_person") || c.kind.equals("goods_person")) && !c.found) toFind = true;
        if (toFind && here && !m.searched.contains(b)) {
            if (m.refused.getOrDefault(b, 0) == 0 && !m.asked.containsKey(searchKey(b))) {
                m.asked.put(searchKey(b), 1);
                if (send(level, v, m, p, Job.SEARCH_ASK)) return 1;
            } else if (m.refused.getOrDefault(b, 0) > 0 && onList(m, b) && !m.found().isEmpty()) {
                if (send(level, v, m, p, Job.SEARCH_WARRANT)) return 1;
            }
        }
        return 0;
    }

    /** The watch's own mark that it asked to search this player (kept with the case's questions). */
    static UUID searchKey(UUID b) {
        return new UUID(b.getMostSignificantBits() ^ 0x5EA5C4L, b.getLeastSignificantBits());
    }

    static boolean busyOn(UUID player) {
        for (GTask t : GUARDS.values()) if (t.player.equals(player)) return true;
        return false;
    }

    /** A guard sent to the player for this. False if nobody of the watch is free. */
    static boolean send(ServerLevel level, Villages.Village v, Mystery m, @Nullable ServerPlayer p, Job job) {
        if (p == null || busyOn(p.getUUID())) return false;
        VillageFolkEntity g = WatchHouse.nearestGuard(level, v, p.blockPosition(), 160.0, null);
        if (g == null || GUARDS.containsKey(g.getUUID()) || Arrests.busy(g)) return false;
        GUARDS.put(g.getUUID(), new GTask(job, m.id, p.getUUID(), level.getGameTime()));
        g.getNavigation().stop();
        return true;
    }

    /** The guard's walk to the player and its words (Detective.hold): what it seems to be doing, or null. */
    @Nullable
    static String hold(VillageFolkEntity g, ServerLevel level) {
        GTask t = GUARDS.get(g.getUUID());
        if (t == null) return null;
        Mystery m = Detective.get(t.caseId);
        ServerPlayer p = online(level, t.player);
        long now = level.getGameTime();
        if (m == null || !m.status.current() || p == null || p.level() != level || now - t.since > 3600 || now < t.since) {
            GUARDS.remove(g.getUUID());
            g.getNavigation().stop();
            return null;
        }
        double d = g.distanceTo(p);
        if (d > 3.5 || !g.hasLineOfSight(p)) {
            if (g.getNavigation().isDone() || g.tickCount - t.pathed > 20 || g.tickCount < t.pathed) {
                g.getNavigation().moveTo(p, d > 12 ? 0.95 : 0.65);
                t.pathed = g.tickCount;
            }
            return t.job == Job.QUESTION ? "going to ask somebody a question" : "going to search somebody";
        }
        g.getNavigation().stop();
        g.getLookControl().setLookAt(p, 30F, 30F);
        switch (t.job) {
            case QUESTION -> {
                if (!t.told) { t.told = true; ask(level, g, p, m); }
                else if (!QUESTIONS.containsKey(p.getUUID())) GUARDS.remove(g.getUUID());
                return "asking questions";
            }
            case SEARCH_ASK -> {
                if (!t.told) { t.told = true; askSearch(level, g, p, m); }
                else if (!SEARCH_ASKS.containsKey(p.getUUID())) GUARDS.remove(g.getUUID());
                return "asking to search somebody";
            }
            default -> {
                FolkTalk.speak(g, fill(WARRANT_WORDS, new Random(now), "name", Belonging.first(p)));
                Justice.notice(p, "Searched on a warrant", g.displayNameCap() + " has a warrant to search you for case " + m.id + " (" + m.title() + ").",
                    "Only what belongs to the case is taken. The rest is yours.");
                search(level, p, g, m, true);
                GUARDS.remove(g.getUUID());
                return "searching somebody";
            }
        }
    }

    /** Each second (Detective's round): questions and search requests left unanswered too long are taken as declined. */
    static void round(ServerLevel level) {
        long now = level.getGameTime();
        for (Map.Entry<UUID, Ask> e : QUESTIONS.entrySet()) {
            Ask a = e.getValue();
            if (now - a.at() < ANSWER_WAIT && now >= a.at()) continue;
            QUESTIONS.remove(e.getKey());
            Mystery m = Detective.get(a.caseId());
            if (m != null && m.status.current()) judge(level, m, e.getKey(), "decline", "", a);
        }
        for (Map.Entry<UUID, Ask> e : SEARCH_ASKS.entrySet()) {
            Ask a = e.getValue();
            if (now - a.at() < ANSWER_WAIT && now >= a.at()) continue;
            SEARCH_ASKS.remove(e.getKey());
            Mystery m = Detective.get(a.caseId());
            ServerPlayer b = online(level, e.getKey());
            if (m != null && b != null && m.status.current()) refuse(level, b, m, a.byPlayer() ? online(level, a.by()) : Civics.find(level, a.by()), a.byPlayer());
        }
    }

    // ------------------------------------------------------------------ the way in: a player right-clicked

    /**
     * A badge shown to a player (Justice.onBadge): a warrant out for it, the old way (null: the constable's arrest); else,
     * on a case's list in a town this player is sworn to, the suspect's page. Null to fall through.
     */
    @Nullable
    static String badge(ServerPlayer p, ServerPlayer target) {
        for (JCase o : Justice.namedAgainst(target.getUUID())) if (o.stage == Stage.WARRANT && o.joinedTo == 0) return null;
        for (Mystery m : suspectIn(target.getUUID(), null)) {
            if (PlayerLaw.sworn(m.village, p.getUUID())) {
                openPage(p, target);
                return "";
            }
        }
        return null;
    }

    static void openPage(ServerPlayer p, ServerPlayer target) {
        PlayerLife.open(p, "suspect", LifePage.args("who", target.getStringUUID()));
    }

    @SubscribeEvent
    public static void onNotebook(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getTarget() instanceof ServerPlayer target) || !(e.getEntity() instanceof ServerPlayer p)) return;
        if (!e.getItemStack().is(DetectiveItems.CASE_NOTEBOOK.get())) return;
        e.setCanceled(true);
        e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        com.jrpetty.mcassistant.Guard.run("a suspect's page", () -> openPage(p, target));
    }

    // ------------------------------------------------------------------ the pages

    /** The detective's page about a player: the cases it is on the list of, what it has said, and what can be done. */
    static final class SuspectPage implements PlayerLife.Page {
        @Override
        public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
            UUID who = uuid(c.args.getString("who"));
            ServerPlayer b = who == null ? null : online(p.serverLevel(), who);
            if (b == null) {
                LifePage page = new LifePage("suspect", "Nobody to ask", "They've gone.", p.registryAccess());
                page.text("Find them again.", 4);
                return page;
            }
            String bName = Belonging.called(b);
            LifePage page = new LifePage("suspect", bName, "A player, as the crime board has them", p.registryAccess());
            page.row(null, bName, (int) p.distanceTo(b) + " blocks off", "").face(b);
            List<Mystery> cases = suspectIn(b.getUUID(), null);
            if (cases.isEmpty()) {
                page.text(bName + " isn't on any open case's list.", 4);
                return page;
            }
            boolean police = false;
            for (Mystery m : cases) if (Accusations.police(m.village, p)) police = true;
            if (!police) page.box("You're not sworn", List.of("Only the watch or a sworn constable asks the questions or searches anybody.",
                "Anyone may accuse, and pays for it if they're wrong."), 0xFF8A2A1E);
            for (Mystery m : cases) {
                boolean sworn = Accusations.police(m.village, p);
                page.heading("Case " + m.id + ": " + m.title());
                String status = m.cleared.contains(b.getUUID()) ? "Cleared: their alibi held" : onList(m, b.getUUID()) ? "On the list the clues leave" : "Ruled out by the clues";
                page.text(status + ". " + m.found().size() + (m.found().size() == 1 ? " clue" : " clues") + " found, " + m.left().size() + " left on the list.", 0);
                String ans = m.answers.get(b.getUUID());
                if (ans != null) {
                    String[] a = ans.split("\\|", -1);
                    page.text("Said they were " + a[1] + " (" + switch (a.length > 2 ? a[2] : "") {
                        case "caught" -> "a witness says otherwise";
                        case "confirmed" -> "borne out";
                        case "scene" -> "that's the scene";
                        default -> "unconfirmed";
                    } + ").", 0);
                } else if (m.declined.contains(b.getUUID())) page.text("Declined to say where they were.", 0);
                if (m.refused.getOrDefault(b.getUUID(), 0) > 0) page.text("Refused to be searched.", 0);
                if (m.searched.contains(b.getUUID())) page.text("Searched.", 0);
                List<Said> talk = talk(m, b.getUUID());
                if (!talk.isEmpty() || QUESTIONS.containsKey(b.getUUID()) || SEARCH_ASKS.containsKey(b.getUUID())) {
                    page.heading("What was said");
                    for (Said t : talk) page.text(t.who() + ": " + t.text(), t.colour());
                    Ask q = QUESTIONS.get(b.getUUID());
                    if (q != null && q.caseId() == m.id) page.text(bName + " is thinking about where they were...", NOTE);
                    Ask sa = SEARCH_ASKS.get(b.getUUID());
                    if (sa != null && sa.caseId() == m.id) page.text(bName + " is deciding whether to be searched...", NOTE);
                }
                boolean asked = m.answers.containsKey(b.getUUID()) || m.declined.contains(b.getUUID()) || QUESTIONS.containsKey(b.getUUID());
                LifePage.Row row = page.buttons();
                row.button("Where were you at " + hour(m) + "?", "ask", LifePage.args("case", m.id, "who", b.getStringUUID()), sworn && !asked,
                    !sworn ? "Only the watch or a sworn constable" : "Asked already");
                row.button("Ask to search them", "search", LifePage.args("case", m.id, "who", b.getStringUUID()), sworn && !SEARCH_ASKS.containsKey(b.getUUID()),
                    !sworn ? "Only the watch or a sworn constable" : "Asked already");
                boolean tied = onList(m, b.getUUID()) && !m.found().isEmpty();
                row.button((tied ? "Accuse of " : "Accuse anyway: ") + m.kind.word, "accuse", LifePage.args("case", m.id, "who", b.getStringUUID()));
                if (!tied) page.text("Nothing found so far points at " + bName + ". Wrong, and it's a strike against you ("
                    + Detective.player(p.getUUID()).getInt("strikes:" + m.village) + " so far).", 0xFF8A2A1E);
            }
            return page;
        }

        @Override
        @Nullable
        public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
            Mystery m = Detective.get(caseArg(args));
            UUID who = uuid(args.getString("who"));
            ServerPlayer b = who == null ? null : online(p.serverLevel(), who);
            if (m == null || b == null) return "!They've gone.";
            c.args.putString("who", who.toString());                       // the page stays on them, however it was reached
            return switch (action) {
                case "ask" -> ask(p.serverLevel(), p, b, m);
                case "search" -> askSearch(p.serverLevel(), p, b, m);
                case "accuse" -> accuse(p.serverLevel(), p, b, m);
                default -> null;
            };
        }
    }

    /** The suspect's screen: where it was at the hour. */
    static final class AlibiPage implements PlayerLife.Page {
        @Override
        public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
            Ask a = QUESTIONS.get(p.getUUID());
            Mystery m = a == null ? null : Detective.get(a.caseId());
            if (m == null) {
                LifePage page = new LifePage("alibi", "No questions", "Nobody's asking you anything just now.", p.registryAccess());
                page.text("If the watch wants you, it'll come and find you.", 4);
                return page;
            }
            ServerLevel level = p.serverLevel();
            LifePage page = new LifePage("alibi", "Where were you?", a.byName() + " asks, for case " + m.id + ": " + Casework.cap(m.what()), p.registryAccess());
            page.text("Where were you at " + hour(m) + " on day " + (m.time / 24000L) + "?", 0);
            page.text("Say what you like. A lie nobody can contradict stands; one a witness can, counts against you.", 0xFF6A5A40);
            page.heading("Somewhere in town");
            Villages.Village v = Villages.get(m.village);
            List<String> places = new ArrayList<>();
            places.add("the square");
            if (v != null) for (com.jrpetty.mcassistant.village.Ledger.Building k : com.jrpetty.mcassistant.village.Ledger.buildings(v.id())) {
                String w = Villages.spoken(k.structure());
                if (!places.contains(w)) places.add(w);
            }
            if (v != null) places.add("the edge of " + Villages.name(v.id()));
            LifePage.Row row = null;
            for (int i = 0; i < places.size() && i < 18; i++) {
                if (i % 3 == 0) row = page.buttons();
                row.button(Casework.cap(places.get(i)), "place", LifePage.args("v", places.get(i)));
            }
            page.heading("Elsewhere");
            page.buttons().button("Out of town", "away", null);
            page.heading("With somebody");
            List<String[]> people = people(level, m, p.getUUID());
            row = null;
            for (int i = 0; i < people.size(); i++) {
                if (i % 3 == 0) row = page.buttons();
                row.button(people.get(i)[1], "with", LifePage.args("v", people.get(i)[0]));
            }
            page.heading("");
            page.buttons().button("I'd rather not say", "decline", null);
            return page;
        }

        @Override
        @Nullable
        public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
            String kind = switch (action) {
                case "place", "away", "with", "decline" -> action;
                default -> null;
            };
            if (kind == null) return null;
            String said = answer(p, kind, args.getString("v"));
            if (said.startsWith("!")) return said;
            p.sendSystemMessage(Component.literal(said).withStyle(ChatFormatting.GRAY));
            return "#close";
        }
    }

    /** Whom it might name: the other players about, the folk it was really with, and a handful of the town's folk. */
    static List<String[]> people(ServerLevel level, Mystery m, UUID self) {
        Map<String, String> out = new LinkedHashMap<>();
        for (UUID u : m.players) if (!u.equals(self)) out.put(u.toString(), nameOf(level, m, u));
        UUID w = m.with.get(self);
        if (w != null) out.put(w.toString(), nameOf(level, m, w));
        List<Facts> folk = new ArrayList<>();
        for (Facts f : m.suspects) if (!m.players.contains(f.id())) folk.add(f);
        Collections.shuffle(folk, new Random(m.id ^ self.hashCode()));
        for (Facts f : folk) {
            if (out.size() >= 12) break;
            out.putIfAbsent(f.id().toString(), f.name());
        }
        List<String[]> l = new ArrayList<>();
        for (Map.Entry<String, String> e : out.entrySet()) l.add(new String[]{ e.getKey(), e.getValue() });
        Collections.shuffle(l, new Random(m.id * 13L ^ self.hashCode()));
        return l;
    }

    /** The suspect's screen: a search asked for. */
    static final class SearchMePage implements PlayerLife.Page {
        @Override
        public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
            Ask a = SEARCH_ASKS.get(p.getUUID());
            Mystery m = a == null ? null : Detective.get(a.caseId());
            if (m == null) {
                LifePage page = new LifePage("searchme", "Nothing asked", "Nobody wants to search you just now.", p.registryAccess());
                page.text("Your pockets are your own.", 4);
                return page;
            }
            LifePage page = new LifePage("searchme", "A search", a.byName() + " asks, for case " + m.id + ": " + Casework.cap(m.what()), p.registryAccess());
            page.text(a.byName() + " would like to search you. You may agree, or refuse.", 0);
            page.box("Either way", List.of("Agree: your pack is turned out for them to see. Only what belongs to the case is taken.",
                "Refuse: it goes on the file, a little against you; with reason enough, the watch comes back with a warrant."), 0xFF6A5A40);
            page.buttons().button("Turn out your pockets", "yes", null).primary().button("Refuse", "no", null);
            return page;
        }

        @Override
        @Nullable
        public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
            if (!action.equals("yes") && !action.equals("no")) return null;
            String said = consent(p, action.equals("yes"));
            if (said.startsWith("!")) return said;
            p.sendSystemMessage(Component.literal(said).withStyle(ChatFormatting.GRAY));
            return "#close";
        }
    }

    static void pages(Map<String, PlayerLife.Page> pages) {
        pages.put("suspect", new SuspectPage());
        pages.put("alibi", new AlibiPage());
        pages.put("searchme", new SearchMePage());
    }

    // ------------------------------------------------------------------ for the tests

    public static String askForTests(ServerLevel level, Entity by, ServerPlayer target, Mystery m) { return ask(level, by, target, m); }

    public static String answerForTests(ServerPlayer b, String kind, String value) { return answer(b, kind, value); }

    public static String askSearchForTests(ServerLevel level, Entity by, ServerPlayer target, Mystery m) { return askSearch(level, by, target, m); }

    public static String consentForTests(ServerPlayer b, boolean yes) { return consent(b, yes); }

    public static String accuseForTests(ServerLevel level, ServerPlayer a, ServerPlayer b, Mystery m) { return accuse(level, a, b, m); }

    public static boolean mayTakeForTests(Mystery m, UUID p) { return mayTake(m, p); }

    public static boolean askedForTests(UUID player) { return QUESTIONS.containsKey(player); }

    public static boolean searchAskedForTests(UUID player) { return SEARCH_ASKS.containsKey(player); }

    @Nullable
    public static String guardJobForTests(VillageFolkEntity g) { GTask t = GUARDS.get(g.getUUID()); return t == null ? null : t.job.name(); }

    public static void roundForTests(ServerLevel level) { round(level); }
}
