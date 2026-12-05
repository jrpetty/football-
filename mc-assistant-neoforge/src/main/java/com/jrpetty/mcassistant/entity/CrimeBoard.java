package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.detective.Facts;
import com.jrpetty.mcassistant.detective.Lead;
import com.jrpetty.mcassistant.net.DetectiveNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;
import java.util.List;
import net.minecraft.nbt.Tag;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [detective] The Crime Board: every crime the town is working, pinned up (client/CrimeBoardScreen). Opened from the
 * Crime Board block, the case notebook, a folk's "Show me the crime board", a body's page, and the player's own pages
 * (PlayerLife "crimes"). Each case's paper: the kind, the victim, the place, the hour, its status (open, suspect named,
 * arrest, court, solved, cold), who is on it, and how strong the leads are (never who did it). Opened up: the clues
 * found, joined by red string in the order they lead; the witnesses; the suspects the clues leave, with their faces,
 * filtered by what the witnesses said; the evidence bagged; the timeline; and the notes, everybody's: the players' own
 * (written at the board) and the watch's (written as it works), each with its author's face and name and the hour.
 * Players may follow a case (told of every update), take it on (the watch steps back), post a bounty, and reopen one
 * gone cold. Kept with the world (Detective), sent to whoever has the board open whenever a case changes.
 */
public final class CrimeBoard {

    private CrimeBoard() {}

    /** Who has which town's board open, to send it fresh when a case changes. */
    private static final Map<UUID, UUID> VIEWERS = new ConcurrentHashMap<>();
    private static final Set<UUID> DIRTY = ConcurrentHashMap.newKeySet();

    static void resetForTests() {
        VIEWERS.clear();
        DIRTY.clear();
    }

    /** Open the board of the town at (or nearest) this spot, at a case (-1 the first, -2 the one the player is working). */
    public static void open(ServerPlayer p, BlockPos at, int caseId) {
        Villages.Village v = Villages.nearest(p.level(), at, 160);
        if (v == null) {
            p.displayClientMessage(Component.literal("No town near enough keeps a crime board."), true);
            return;
        }
        if (caseId == -2) caseId = Detective.player(p.getUUID()).getInt("working");
        VIEWERS.put(p.getUUID(), v.id());
        CompoundTag t = build(p, v, caseId);
        t.putBoolean("open", true);
        DetectiveNetwork.sendBoard(p, t);
    }

    /**
     * A case changed: the town's board, fresh, to whoever has it open (sent on the next round). [crimefix] Only marked
     * here: a burst of notes is one board sent, not one a note.
     */
    static void refresh(UUID village) {
        if (VIEWERS.containsValue(village)) DIRTY.add(village);
    }

    /** The boards marked changed, sent to whoever has them open (Detective's round, once a second). */
    static void flush(MinecraftServer server) {
        if (DIRTY.isEmpty()) return;
        for (UUID v : List.copyOf(DIRTY)) {
            DIRTY.remove(v);
            Villages.Village town = Villages.get(v);
            if (town == null) continue;
            for (Map.Entry<UUID, UUID> e : VIEWERS.entrySet()) {
                if (!e.getValue().equals(v)) continue;
                ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
                if (p == null) { VIEWERS.remove(e.getKey()); continue; }
                DetectiveNetwork.sendBoard(p, build(p, town, -3));
            }
        }
    }

    public static void closed(ServerPlayer p) {
        VIEWERS.remove(p.getUUID());
    }

    // ------------------------------------------------------------------ the page

    static CompoundTag build(ServerPlayer p, Villages.Village v, int pick) {
        ServerLevel level = p.serverLevel();
        CompoundTag t = new CompoundTag();
        t.putString("town", Villages.name(v.id()));
        t.putInt("pick", pick);
        t.putBoolean("police", Accusations.police(v.id(), p));
        t.putInt("working", Detective.player(p.getUUID()).getInt("working"));
        t.putString("now", Detective.when(level.getDayTime()));
        ListTag cases = new ListTag();
        for (Mystery m : Detective.cases(v.id())) {
            if (!m.reported) continue;
            cases.add(card(level, p, m));
        }
        // [crimefix] The watch's petty cases (Crime) on the board as cases of their own, not as footnote lines.
        try {
            for (Crime.Case c : Crime.cases(v.id())) if (c.stage != Crime.Stage.UNNOTICED) cases.add(petty(level, c));
        } catch (RuntimeException ignored) {
            // the petty books are the board's guests
        }
        t.put("cases", cases);
        // The watch's other business (the stocks, the month's crime, the law's warrants), as plain lines.
        ListTag other = new ListTag();
        try {
            for (String s : Crime.board(level, v.id())) if (s.startsWith("RM|")) other.add(StringTag.valueOf(plain(s)));   // the case lines are cards above
            for (String s : Justice.boardLines(level, v.id())) other.add(StringTag.valueOf(plain(s)));
        } catch (RuntimeException ignored) {
            // the other books are only a footnote
        }
        t.put("other", other);
        return t;
    }

    /** [crimefix] A town board's line without its colour code ("RW|..." to "..."). */
    static String plain(String s) {
        return s.length() > 3 && s.charAt(2) == '|' && s.charAt(0) == 'R' ? s.substring(3) : s;
    }

    /** [crimefix] A petty case (Crime) as a card: what, where, when, its stage, who is on it, its clues, statements and notes. */
    static CompoundTag petty(ServerLevel level, Crime.Case k) {
        CompoundTag f = Crime.file(level, k);
        CompoundTag c = new CompoundTag();
        c.putInt("id", k.id);
        c.putBoolean("petty", true);
        c.putString("kind", "PETTY");
        c.putString("headline", k.kind.headline);
        c.putString("title", k.title());
        c.putString("what", f.getString("what"));
        c.putString("place", k.place);
        c.putString("when", "Day " + k.day + ", " + f.getString("hour"));
        String status = switch (k.stage) {
            case UNNOTICED, REPORTED, SCENE, QUESTIONING, SEARCHING -> "OPEN";
            case ACCUSED -> "SUSPECT";
            case TRIAL -> "COURT";
            case CONVICTED -> "SOLVED";
            case ACQUITTED, UNSOLVED -> "COLD";
        };
        c.putString("status", status);
        c.putString("statusWords", Casework.cap(k.stage.words));
        c.putBoolean("current", k.stage.open());
        int n = f.getList("clues", Tag.TAG_STRING).size();
        c.putString("strength", n == 0 ? "No leads yet" : n == 1 ? "One lead" : n + " leads");
        c.putString("victim", k.victimName);
        if (k.victim != null) {
            VillageFolkEntity vf = Civics.find(level, k.victim);
            if (vf != null) c.put("victimFace", face(k.victim, k.victimName, false, vf.getId(), vf.clientLook(), vf.clientMarks()));
        }
        c.putString("investigator", k.investigatorName.isEmpty() ? "The watch" : k.investigatorName);
        c.putString("accused", k.accusedName);
        c.putString("verdict", k.verdict.isEmpty() ? "" : Casework.cap(k.verdict) + (k.sentence.isEmpty() ? "" : ". " + Casework.cap(k.sentence)));
        c.put("lines", f.getList("clues", Tag.TAG_STRING).copy());
        c.put("statements", f.getList("witnesses", Tag.TAG_STRING).copy());
        c.put("plainNotes", f.getList("notes", Tag.TAG_STRING).copy());
        c.put("suspectLines", f.getList("suspects", Tag.TAG_STRING).copy());
        return c;
    }

    static CompoundTag card(ServerLevel level, ServerPlayer p, Mystery m) {
        CompoundTag c = new CompoundTag();
        c.putInt("id", m.id);
        c.putString("kind", m.kind.name());
        c.putString("headline", m.kind.headline);
        c.putString("title", m.title());
        c.putString("what", Casework.cap(m.what()));
        c.putString("place", m.place);
        c.putString("when", Detective.when(m.time));
        c.putString("status", m.status.name());
        c.putString("statusWords", m.status.words);
        c.putBoolean("current", m.status.current());
        c.putString("strength", m.strength());
        c.putString("victim", m.victimName);
        if (m.victim != null) {
            VillageFolkEntity vf = Civics.find(level, m.victim);
            CompoundTag face = face(m.victim, m.victimName, false, vf == null ? -1 : vf.getId(), vf == null ? m.victimLook : vf.clientLook(),
                vf == null ? m.victimMarks : vf.clientMarks());
            c.put("victimFace", face);
        }
        c.putString("investigator", m.investigatorName.isEmpty() ? "The watch's book" : m.investigatorName);
        c.putBoolean("investigatorPlayer", m.investigatorPlayer);
        if (m.investigator != null) {
            VillageFolkEntity g = m.investigatorPlayer ? null : Civics.find(level, m.investigator);
            c.put("investigatorFace", face(m.investigator, m.investigatorName, m.investigatorPlayer, g == null ? -1 : g.getId(),
                g == null ? 0 : g.clientLook(), g == null ? 0 : g.clientMarks()));
        }
        c.putBoolean("mine", p.getUUID().equals(m.investigator));
        // [crimefix] Another player's case: the board says whose, and Take is not offered; court is the investigator's or a constable's.
        if (m.investigatorPlayer && m.investigator != null && !p.getUUID().equals(m.investigator)) c.putString("takenBy", m.investigatorName);
        c.putBoolean("mayPresent", p.getUUID().equals(m.investigator) || Accusations.police(m.village, p));
        c.putBoolean("followed", m.followers.contains(p.getUUID()));
        c.putInt("bounty", m.bounty);
        c.putString("accused", m.accusedName);
        c.putString("verdict", m.verdict);
        c.putString("coroner", m.coroner);
        c.putBoolean("reopened", m.reopened);
        // The clues found, in the order they lead.
        ListTag clues = new ListTag();
        int unfound = 0;
        for (Mystery.Clue k : m.clues) {
            if (!k.found) { unfound++; continue; }
            CompoundTag x = new CompoundTag();
            x.putInt("n", k.n);
            x.putString("kind", k.kind);
            x.putString("text", k.text);
            x.putString("hint", k.hint);
            x.putString("by", k.foundBy);
            x.putString("when", Detective.when(k.foundAt));
            ListTag leads = new ListTag();
            for (Lead l : k.leads) leads.add(StringTag.valueOf(l.label()));
            x.put("leads", leads);
            clues.add(x);
        }
        c.put("clues", clues);
        c.putInt("unfound", m.status.current() ? unfound : 0);
        // The suspects the found clues leave (all of them if none found), as the town knows their faces.
        List<Facts> left = m.left();
        ListTag sus = new ListTag();
        List<Facts> order = new java.util.ArrayList<>(left);
        for (Facts f : m.suspects) if (!left.contains(f)) order.add(f);
        int most = m.status.current() ? 80 : 6;
        for (Facts f : order) {
            if (sus.size() >= most) break;
            CompoundTag x = new CompoundTag();
            x.putUUID("id", f.id());
            x.putString("name", f.name());
            x.putBoolean("male", f.male());
            x.putInt("h", f.heightCoarse());
            x.putInt("b", f.build());
            x.putString("trade", f.trade());
            x.putString("outfit", f.outfit());
            x.putInt("col", f.colour());
            x.putInt("hair", f.hair());
            x.putLong("look", f.look());
            x.putInt("marks", f.marks());
            x.putBoolean("left", left.contains(f));
            x.putBoolean("accused", f.id().equals(m.accused));
            if (m.players.contains(f.id())) x.putBoolean("player", true);      // [suspects] a player: its skin's face on the board
            if (m.cleared.contains(f.id())) x.putBoolean("cleared", true);
            VillageFolkEntity live = Civics.find(level, f.id());
            x.putInt("eid", live == null ? -1 : live.getId());
            sus.add(x);
        }
        c.put("suspects", sus);
        c.putInt("left", left.size());
        // The witnesses who have spoken: what they said is on their clue; here, who and how sure.
        ListTag wit = new ListTag();
        for (Mystery.Sighting s : m.sightings) {
            Mystery.Clue k = null;
            for (Mystery.Clue x : m.clues) if (s.who.equals(x.holder)) k = x;
            if (k == null || !k.found) continue;
            CompoundTag x = new CompoundTag();
            x.putString("name", s.name);
            x.putInt("sure", s.recall.certainty);
            ListTag tags = new ListTag();
            for (String tg : s.recall.tags()) tags.add(StringTag.valueOf(tg));
            x.put("tags", tags);
            wit.add(x);
        }
        c.put("witnesses", wit);
        ListTag ev = new ListTag();
        for (String e : m.evidence) ev.add(StringTag.valueOf(e));
        c.put("evidence", ev);
        ListTag notes = new ListTag();
        for (Mystery.Note n : m.notes) {
            CompoundTag x = new CompoundTag();
            x.putString("name", n.name);
            x.putBoolean("player", n.player);
            x.putBoolean("auto", n.auto);
            if (n.author != null) x.putUUID("u", n.author);
            x.putLong("look", n.look);
            x.putInt("marks", n.marks);
            x.putString("text", n.text);
            x.putString("when", Detective.when(n.time));
            notes.add(x);
        }
        c.put("notes", notes);
        return c;
    }

    static CompoundTag face(UUID who, String name, boolean player, int entityId, long look, int marks) {
        CompoundTag f = new CompoundTag();
        f.putUUID("u", who);
        f.putString("n", name);
        f.putBoolean("p", player);
        f.putInt("id", entityId);
        if (look != 0) f.putLong("look", look);
        f.putInt("marks", marks);
        return f;
    }

    // ------------------------------------------------------------------ its buttons

    /** A button on the board, from the client (nothing it says is believed). */
    public static void act(ServerPlayer p, String action, CompoundTag args) {
        Mystery m = Detective.get(args.getInt("case"));
        String said = null;
        if (m != null) {
            Villages.Village v = Villages.get(m.village);
            if (m.investigatorPlayer && p.getUUID().equals(m.investigator) && !action.equals("follow")) Casework.touch(m);   // [crimefix] at work on it
            switch (action) {
                case "note" -> {
                    String text = clean(args.getString("text"));
                    if (text.isEmpty()) break;
                    m.followers.add(p.getUUID());
                    Detective.note(m, p, text, false);
                    said = "Pinned.";
                }
                case "follow" -> {
                    if (!m.followers.remove(p.getUUID())) {
                        m.followers.add(p.getUUID());
                        said = "Following case " + m.id + ": you'll hear of every update.";
                    } else said = "No longer following case " + m.id + ".";
                    Detective.changed();
                }
                case "take" -> {
                    if (!m.status.current()) break;
                    if (p.getUUID().equals(m.investigator)) {
                        m.investigator = null;
                        m.investigatorName = "";
                        m.investigatorPlayer = false;
                        Detective.player(p.getUUID()).remove("working");
                        Detective.note(m, p, p.getName().getString() + " handed the case back to the watch.", false);
                        said = "Handed back to the watch.";
                    } else if (m.investigatorPlayer && m.investigator != null) {
                        // [crimefix] Another player's case, as the walk-up take refuses it: it comes back to the board if they let it go.
                        said = FolkTalk.pick(p.getRandom(), m.investigatorName + " has this one. It comes back to the board if they let it go.",
                            "Taken. " + m.investigatorName + "'s name is on it.", "That's " + m.investigatorName + "'s case.",
                            m.investigatorName + " is working this. Follow it if you want to hear how it goes.",
                            "Already spoken for: " + m.investigatorName + ".", "Not yours to take. " + m.investigatorName + " has it.");
                        break;
                    } else if (!PlayerSuspects.mayTake(m, p.getUUID())) {
                        said = PlayerSuspects.tooClose(new java.util.Random(m.id + p.getUUID().hashCode()));   // [suspects] not on its own list
                        break;
                    } else {
                        m.investigator = p.getUUID();
                        m.investigatorName = p.getName().getString();
                        m.investigatorPlayer = true;
                        m.followers.add(p.getUUID());
                        Detective.player(p.getUUID()).putInt("working", m.id);
                        Casework.touch(m);
                        Detective.note(m, p, p.getName().getString() + " has taken over the case. The watch steps back.", false);
                        said = "It's your case now. Your questions go to it.";
                    }
                    Detective.changed();
                }
                case "work" -> {
                    Detective.player(p.getUUID()).putInt("working", m.id);
                    m.followers.add(p.getUUID());
                    Detective.changed();
                    said = "Your questions now go to case " + m.id + ".";
                }
                case "bounty" -> {
                    if (!m.status.current()) break;
                    int n = Math.max(1, Math.min(50, args.getInt("coins")));
                    if (Market.coinsHeld(p) < n) { said = "You haven't " + n + " coins on you."; break; }
                    Market.payOut(p, n);
                    m.bounty += n;
                    m.posted.merge(p.getUUID(), n, Integer::sum);                  // [crimefix] whose coins, to pay back if nobody earns them
                    m.followers.add(p.getUUID());
                    Detective.note(m, p, p.getName().getString() + " added " + n + " coins to the bounty (" + m.bounty + " now).", false);
                    said = "Bounty posted.";
                }
                case "court" -> {
                    if (m.status != Mystery.Status.ARREST || v == null) { said = "There's nobody in custody to try."; break; }
                    if (m.jcase > 0) { said = "The court has this one: it sits when the prisoner is brought up."; break; }   // [suspects] a player's: the Assize
                    if (!p.getUUID().equals(m.investigator) && !Accusations.police(m.village, p)) {   // [crimefix] the investigator's, or a constable's
                        said = FolkTalk.pick(p.getRandom(), "The court hears the investigator or the watch. Not you.", "Only the one on the case can put it to the court.",
                            "The council won't hear it from a member of the public.", "That's for the investigator, or a sworn constable.",
                            "You'd need a badge or the case to present it.", "The court has its own way in, and it isn't you.");
                        break;
                    }
                    m.followers.add(p.getUUID());
                    Detective.note(m, p, p.getName().getString() + " presented the case at court: " + m.found().size() + " clues, "
                        + m.evidence.size() + " pieces of evidence" + (m.confessed ? ", and a confession." : "."), false);
                    Casework.court(p.serverLevel(), v, m, true);
                    said = m.verdict.isEmpty() ? "The court heard it." : "The court: " + m.verdict;
                }
                case "suspect" -> {                                            // [suspects] a player's face on the board: its page
                    java.util.UUID who = PlayerSuspects.uuid(args.getString("who"));
                    ServerPlayer b = who == null ? null : p.serverLevel().getServer().getPlayerList().getPlayer(who);
                    if (b == null) { said = "They're not about just now."; break; }
                    if (b == p) { said = "That's you. You know where you were."; break; }
                    PlayerSuspects.openPage(p, b);
                    return;
                }
                case "reopen" -> {
                    if (m.status != Mystery.Status.COLD) break;
                    m.status = Mystery.Status.OPEN;
                    m.reopened = true;
                    m.closedAt = -1;
                    m.cleanAt = -1;
                    m.watchStep = 0;
                    m.acquittals = 0;
                    m.followers.add(p.getUUID());
                    Detective.note(m, p, p.getName().getString() + " reopened the case.", false);
                    Casework.reopened(p.serverLevel(), m);                          // [crimefix] what went with its scene, filed again
                    said = "Reopened.";
                }
                default -> { }
            }
            if (v != null && said != null) {
                p.displayClientMessage(Component.literal(said).withStyle(ChatFormatting.GOLD), true);
                DetectiveNetwork.sendBoard(p, build(p, v, m.id));
            }
        }
        if (action.equals("close")) closed(p);
    }

    /** Pinned text: one line, plain, not too long. */
    static String clean(String s) {
        if (s == null) return "";
        s = s.replaceAll("[\\p{Cntrl}]", " ").replace('§', ' ').trim();
        return s.length() > 200 ? s.substring(0, 200) : s;
    }

    /** The player who cracked it: the bounty is theirs if the court convicts. */
    static void solvedBy(Mystery m, ServerPlayer p) {
        if (m.solver != null) return;
        m.solver = p.getUUID();
        m.solverName = p.getName().getString();
        Detective.changed();
    }

    /**
     * The court convicted: the bounty to whoever cracked it (handed over when next online if away now). [crimefix] Solved
     * by the watch with no player's hand in it, the coins go back to whoever put them up.
     */
    static void payBounty(ServerLevel level, Mystery m) {
        if (m.bounty <= 0) return;
        if (m.solver == null) { settle(level, m); return; }
        int n = m.bounty;
        Detective.owe(m.solver, n, "The bounty on case " + m.id + " is yours: " + n + " coins.");
        Detective.note(m, null, "Bounty of " + n + " coins paid to " + m.solverName + ".", true);
        m.bounty = 0;
        m.posted.clear();
        Detective.changed();
    }

    static final String[] REFUNDED = {
        "Your {n} coins on case {id} ({title}) come back to you: {why}.",
        "Case {id} ({title}): {why}, so your {n} coins of bounty are returned.",
        "The bounty you posted on case {id} ({title}) is yours again, {n} coins: {why}.",
        "{n} coins back from the board: case {id} ({title}), {why}.",
        "Nobody earned your bounty on case {id} ({title}); {why}. {n} coins returned.",
        "Returned: {n} coins you put on case {id} ({title}). {Why}.",
    };

    /** [crimefix] A bounty nobody earned (the watch solved it, it went cold, it closed for the camera), back to its posters. */
    static void settle(ServerLevel level, Mystery m) {
        if (m.bounty <= 0) return;
        String why = m.status == Mystery.Status.SOLVED ? "the watch solved it without you" : m.status == Mystery.Status.COLD ? "it went cold" : "it was closed";
        java.util.Random r = new java.util.Random(m.id);
        for (Map.Entry<UUID, Integer> e : m.posted.entrySet()) {
            int n = Math.min(e.getValue(), m.bounty);
            if (n <= 0) continue;
            String line = com.jrpetty.mcassistant.detective.Lines.fill(com.jrpetty.mcassistant.detective.Lines.pick(r, REFUNDED), "n", String.valueOf(n),
                "id", String.valueOf(m.id), "title", m.title(), "why", why, "Why", Casework.cap(why));
            Detective.owe(e.getKey(), n, line);
        }
        Detective.note(m, null, m.posted.isEmpty() ? "The bounty lapses." : "The bounty of " + m.bounty + " coins goes back to whoever put it up.", true);
        m.bounty = 0;
        m.posted.clear();
        Detective.changed();
    }

    /** Coins into a player's pack (in stacks it can hold), the rest at its feet. */
    static void giveCoins(ServerPlayer p, int n) {
        while (n > 0) {
            int k = Math.min(n, new ItemStack(McAssistantMod.VILLAGE_COIN.get()).getMaxStackSize());
            ItemStack coins = new ItemStack(McAssistantMod.VILLAGE_COIN.get(), k);
            if (!p.getInventory().add(coins)) p.drop(coins, false);
            n -= k;
        }
    }

    // ------------------------------------------------------------------ the player's own page

    /** PlayerLife "crimes": the town's open cases, and the way to the board. */
    static final class LifeCrimes implements PlayerLife.Page {
        @Override
        public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
            Villages.Village v = PlayerLife.here(p);
            LifePage page = new LifePage("crimes", "Crimes", v == null ? "Not in a town" : "What " + Villages.name(v.id()) + "'s watch is working", p.registryAccess());
            if (v == null) {
                page.text("Go to a town to see its crime board.", 4);
                return page;
            }
            List<Mystery> cur = Detective.current(v.id());
            page.buttons().button("Open the crime board", "board", LifePage.args("case", -1)).primary();
            page.heading(cur.isEmpty() ? "Nothing open" : cur.size() + (cur.size() == 1 ? " open case" : " open cases"));
            if (cur.isEmpty()) page.text("A quiet town, for now. Crimes the folk commit show here, with their clues and notes.", 4);
            for (Mystery m : cur) {
                if (!m.reported) continue;
                page.row(null, m.title(), m.status.words + " · " + m.strength() + (m.investigatorName.isEmpty() ? "" : " · " + m.investigatorName),
                    Detective.when(m.time)).button("On the board", "board", LifePage.args("case", m.id));
            }
            for (Crime.Case k : Crime.open(v.id())) {                         // [crimefix] the watch's petty cases, on the same board
                if (k.stage == Crime.Stage.UNNOTICED) continue;
                page.row(null, k.title(), Casework.cap(k.stage.words) + (k.investigatorName.isEmpty() ? "" : " · " + k.investigatorName),
                    "Day " + k.day).button("On the board", "board", LifePage.args("case", k.id));
            }
            int solved = 0, cold = 0;
            for (Mystery m : Detective.cases(v.id())) if (m.status == Mystery.Status.SOLVED) solved++; else if (m.status == Mystery.Status.COLD) cold++;
            page.heading("The archive");
            page.text(solved + " solved, " + cold + " gone cold. Cold cases can be reopened from the board.", 0);
            return page;
        }

        @Override
        @Nullable
        public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
            if (action.equals("board")) {
                open(p, p.blockPosition(), args.getInt("case"));
                return "#open:";
            }
            return null;
        }
    }

    // ------------------------------------------------------------------ for the tests

    public static CompoundTag buildForTests(ServerPlayer p, Villages.Village v) { return build(p, v, -1); }

    public static void actForTests(ServerPlayer p, String action, CompoundTag args) { act(p, action, args); }
}
