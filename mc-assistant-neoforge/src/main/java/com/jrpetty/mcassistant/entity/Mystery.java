package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.detective.EvidencePlan;
import com.jrpetty.mcassistant.detective.Facts;
import com.jrpetty.mcassistant.detective.Lead;
import com.jrpetty.mcassistant.detective.Recall;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * [detective] One crime as the detective game has it (Detective keeps them): the truth of it (who, why, how, what was
 * taken and where it went, the culprit as it looked that hour), what it left behind (its clues, each a partial pointer
 * laid in the world or held in somebody's memory, and its witnesses), and the case as the town works it (its status,
 * investigator, notes, evidence collected, bounty, followers, the accused, the scene). The truth is the books' secret:
 * the board and every screen read only what has been found.
 */
public final class Mystery {

    public enum Kind {
        SHOPLIFTING("shoplifting", "Shoplifting", 0.2),
        PICKPOCKET("pickpocketing", "Pickpocketing", 0.1),
        BURGLARY("burglary", "Burglary", 0.45),
        VANDALISM("vandalism", "Vandalism", 0.25),
        FRAUD("fraud", "Fraud", 0.35),
        ASSAULT("assault", "Assault", 0.7),
        MURDER("murder", "Murder", 1.0);

        public final String word, headline;
        public final double severity;

        Kind(String word, String headline, double severity) {
            this.word = word;
            this.headline = headline;
            this.severity = severity;
        }

        public boolean violent() { return this == ASSAULT || this == MURDER; }

        public boolean theft() { return this == SHOPLIFTING || this == PICKPOCKET || this == BURGLARY || this == FRAUD; }

        /** Done after dark, mostly. */
        public boolean night() { return this == BURGLARY || this == VANDALISM || this == MURDER; }

        static Kind named(String s) {
            try { return valueOf(s); } catch (IllegalArgumentException e) { return PICKPOCKET; }
        }
    }

    public enum Status {
        OPEN("Open"), SUSPECT("Suspect named"), ARREST("Arrest made"), COURT("Before the court"), SOLVED("Solved"), COLD("Gone cold");

        public final String words;

        Status(String words) { this.words = words; }

        public boolean current() { return ordinal() <= COURT.ordinal(); }

        static Status named(String s) {
            try { return valueOf(s); } catch (IllegalArgumentException e) { return OPEN; }
        }
    }

    public enum Motive {
        DEBT("owed the victim money", "I owed. They wouldn't wait."),
        DESPERATION("was desperate", "I hadn't eaten in two days. I wasn't thinking."),
        GREED("wanted what wasn't theirs", "I wanted it. That's all. I just wanted it."),
        GRUDGE("bore the victim a grudge", "They had it coming. Years of it."),
        JEALOUSY("was jealous", "They had everything. Everything I wanted."),
        THRILL("did it for the thrill", "I wanted to see if I could. That's the stupid truth.");

        public final String words, owned;

        Motive(String words, String owned) {
            this.words = words;
            this.owned = owned;
        }

        static Motive named(String s) {
            try { return valueOf(s); } catch (IllegalArgumentException e) { return GREED; }
        }
    }

    /** One thing the crime left: what it is, what it tells, where it lies (or who holds it), and who found it. */
    public static final class Clue {
        public final int n;
        /** "witness", "footprints", "cloth", "note", "weapon", "goods_home", "goods_fence", "blood", "lock", "boast", "spending", "hair", "ditched", "hour". */
        public final String kind;
        /** In words, once found ("Muddy boot prints, a size 7, heading east"). */
        public final String text;
        /** Where it points next ("The prints go on towards the east side"), or "". */
        public final String hint;
        public final List<Lead> leads;
        public final boolean strong;
        /** Where it lies in the world, or null (a memory, held by {@link #holder}). */
        @Nullable public final BlockPos at;
        @Nullable public final UUID holder;
        public final String holderName;
        /** The evidence bag it goes into ("weapon", "blood", "cast", "note", "cloth", "goods", "lock", "hair"), or "" (testimony). */
        public final String evidence;
        boolean found;
        String foundBy = "";
        @Nullable UUID foundById;
        boolean foundByPlayer;
        long foundAt;

        Clue(int n, String kind, String text, String hint, List<Lead> leads, boolean strong, @Nullable BlockPos at, @Nullable UUID holder,
             String holderName, String evidence) {
            this.n = n;
            this.kind = kind;
            this.text = text;
            this.hint = hint;
            this.leads = List.copyOf(leads);
            this.strong = strong;
            this.at = at;
            this.holder = holder;
            this.holderName = holderName;
            this.evidence = evidence;
        }

        public boolean found() { return found; }
        public String foundBy() { return foundBy; }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("n", n);
            t.putString("kind", kind);
            t.putString("text", text);
            t.putString("hint", hint);
            ListTag l = new ListTag();
            for (Lead x : leads) l.add(StringTag.valueOf(x.save()));
            t.put("leads", l);
            t.putBoolean("strong", strong);
            if (at != null) t.put("at", NbtUtils.writeBlockPos(at));
            if (holder != null) t.putUUID("holder", holder);
            t.putString("holderName", holderName);
            t.putString("evidence", evidence);
            t.putBoolean("found", found);
            t.putString("foundBy", foundBy);
            if (foundById != null) t.putUUID("foundById", foundById);
            t.putBoolean("foundByPlayer", foundByPlayer);
            t.putLong("foundAt", foundAt);
            return t;
        }

        static Clue load(CompoundTag t) {
            List<Lead> leads = new ArrayList<>();
            for (Tag x : t.getList("leads", Tag.TAG_STRING)) {
                Lead l = Lead.load(x.getAsString());
                if (l != null) leads.add(l);
            }
            Clue c = new Clue(t.getInt("n"), t.getString("kind"), t.getString("text"), t.getString("hint"), leads, t.getBoolean("strong"),
                NbtUtils.readBlockPos(t, "at").orElse(null), t.hasUUID("holder") ? t.getUUID("holder") : null, t.getString("holderName"),
                t.getString("evidence"));
            c.found = t.getBoolean("found");
            c.foundBy = t.getString("foundBy");
            c.foundById = t.hasUUID("foundById") ? t.getUUID("foundById") : null;
            c.foundByPlayer = t.getBoolean("foundByPlayer");
            c.foundAt = t.getLong("foundAt");
            return c;
        }
    }

    /** A folk (or player) that saw it, and what it took in. */
    public static final class Sighting {
        public final UUID who;
        public final String name;
        public final boolean player;
        public final Recall recall;
        /** It has told somebody (the watch, a player who asked). */
        boolean told;
        /** Shaken till this game time. */
        long shakenUntil;

        Sighting(UUID who, String name, boolean player, Recall recall) {
            this.who = who;
            this.name = name;
            this.player = player;
            this.recall = recall;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("who", who);
            t.putString("name", name);
            t.putBoolean("player", player);
            t.putString("recall", recall.save());
            t.putBoolean("told", told);
            t.putLong("shaken", shakenUntil);
            return t;
        }

        @Nullable
        static Sighting load(CompoundTag t) {
            Recall r = Recall.load(t.getString("recall"));
            if (r == null || !t.hasUUID("who")) return null;
            Sighting s = new Sighting(t.getUUID("who"), t.getString("name"), t.getBoolean("player"), r);
            s.told = t.getBoolean("told");
            s.shakenUntil = t.getLong("shaken");
            return s;
        }
    }

    /** A note on the case: by a player, a guard or the watch's own book; its author's face; when. */
    public static final class Note {
        @Nullable public final UUID author;
        public final String name;
        public final boolean player;
        public final long look;
        public final int marks;
        public final String text;
        public final long time;
        /** Written by the watch as it worked, not by a person at the board. */
        public final boolean auto;

        Note(@Nullable UUID author, String name, boolean player, long look, int marks, String text, long time, boolean auto) {
            this.author = author;
            this.name = name;
            this.player = player;
            this.look = look;
            this.marks = marks;
            this.text = text;
            this.time = time;
            this.auto = auto;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            if (author != null) t.putUUID("author", author);
            t.putString("name", name);
            t.putBoolean("player", player);
            t.putLong("look", look);
            t.putInt("marks", marks);
            t.putString("text", text);
            t.putLong("time", time);
            t.putBoolean("auto", auto);
            return t;
        }

        static Note load(CompoundTag t) {
            return new Note(t.hasUUID("author") ? t.getUUID("author") : null, t.getString("name"), t.getBoolean("player"), t.getLong("look"),
                t.getInt("marks"), t.getString("text"), t.getLong("time"), t.getBoolean("auto"));
        }
    }

    // ------------------------------------------------------------------ the truth

    public final int id;
    public final UUID village;
    public final Kind kind;
    /** When (the day time, ticks since the world began) and where. */
    public final long time;
    public final BlockPos where;
    public final String place;
    @Nullable public final UUID victim;
    public String victimName;
    /** The victim's looks at the hour (for its face on the board once it is dead and gone). */
    long victimLook;
    int victimMarks;
    /** The culprit first; an accomplice after, if there was one. */
    final List<UUID> culprits = new ArrayList<>();
    final List<String> culpritNames = new ArrayList<>();
    Motive motive = Motive.GREED;
    /** How it was done, in words ("lifted from the till while the keeper's back was turned"). */
    String method = "";
    /** What only the culprit knows ("the cleaver", "the silver ring"): the slip of the tongue's word. */
    String secret = "";
    /** What was taken, in words, and coins. */
    String goods = "";
    int coins;
    /** Where it hid what it took or used ("the woodshed", "the chest by the bed"), and the spot. */
    String loot = "";
    @Nullable BlockPos lootAt;
    /** The cause of death or the wound, for the coroner. */
    String cause = "";
    EvidencePlan.Profile profile = EvidencePlan.Profile.MEDIUM;
    /** The culprit as it looked at the deed, and the accomplice. */
    Facts truth;
    @Nullable Facts accomplice;
    /** Every grown folk of the town as they were at the hour: the suspects the board filters. */
    final List<Facts> suspects = new ArrayList<>();
    final List<Clue> clues = new ArrayList<>();
    final List<Sighting> sightings = new ArrayList<>();

    // ------------------------------------------------------------------ the case

    Status status = Status.OPEN;
    boolean reported;
    long reportedAt = -1, closedAt = -1;
    @Nullable UUID investigator;
    String investigatorName = "";
    boolean investigatorPlayer;
    final List<Note> notes = new ArrayList<>();
    /** Evidence bagged: "kind|text|found where|by whom|when". */
    final List<String> evidence = new ArrayList<>();
    int bounty;
    final Set<UUID> followers = new LinkedHashSet<>();
    @Nullable UUID accused;
    String accusedName = "";
    @Nullable UUID accusedBy;
    boolean confessed;
    /** How often each suspect has been questioned on it, and pressed. */
    final Map<UUID, Integer> asked = new HashMap<>();
    final Map<UUID, Integer> pressed = new HashMap<>();
    String verdict = "";
    /** The watch's own work: how far it has got, and when it looks again. */
    int watchStep;
    long watchNext;
    /** The scene: taped, its tape and markers, the body, onlookers wanted till. */
    boolean taped;
    final List<BlockPos> tape = new ArrayList<>();
    final List<BlockPos> markers = new ArrayList<>();
    @Nullable UUID body;
    boolean coronerDone;
    String coroner = "";
    long cleanAt = -1;
    /** Cold, and when it went cold; reopened. */
    boolean reopened;
    /** The player who cracked it (the bounty is theirs once the court convicts). */
    @Nullable UUID solver;
    String solverName = "";
    /** Who said they were with whom at the hour (suspect -> the friend it named), and which of those are lies. */
    final Map<UUID, UUID> alibis = new HashMap<>();
    final java.util.Set<UUID> falseAlibis = new java.util.HashSet<>();
    /** The traces laid in the world (a block's position, packed) and the clue each belongs to. */
    final Map<Long, Integer> traces = new HashMap<>();
    /** What a vandal broke, to be mended when the case closes (the block as it stood, written out), and where. */
    String broke = "";
    @Nullable BlockPos brokeAt;
    /**
     * [crimescene] Every cell the crime and its scene changed (a trace on the grass, the tape, a marker, a lantern, a door
     * forced open, a barrel left open, a window broken), packed, with what stood there before and what was put there:
     * "before|put", each a block state written out. The scene is put back from it when it is cleaned up (Scene.clean).
     */
    final Map<Long, String> was = new java.util.LinkedHashMap<>();
    /** [crimescene] Where each grown folk stood at the hour (packed), so an alibi holds only where folk really were. */
    final Map<UUID, Long> stood = new HashMap<>();
    /** [crimescene] The door forced for a break-in, and the container left open (its lid kept up while the scene stands). */
    @Nullable BlockPos forced, opened;
    /** [crimescene] Folk have tramped through it before the tape went up (said once); the rain or the days have thinned the prints. */
    boolean trampled, weathered;
    /** [crimescene] The game time it was reported and when its scene is due to be cleaned (the day clock may be frozen). */
    long reportedGame = -1, cleanGame = -1;
    /**
     * [crimefix] The named suspect gave itself away under the watch's questioning (a slip of the tongue): evidence the
     * court weighs. How often the court has let a suspect go on this case (twice and the case goes cold).
     */
    boolean slipped;
    int acquittals;
    /** [crimefix] A player investigator's last work on the case (game time and day time), and when it was last seen offline. */
    long activeGame = Long.MIN_VALUE, activeDay = Long.MIN_VALUE, offlineSince = -1;   // MIN_VALUE: not yet
    /** [crimefix] Who put coins on the bounty, and how many: paid back if the watch solves it or it goes cold. */
    final Map<UUID, Integer> posted = new java.util.LinkedHashMap<>();
    /** [crimefix] Clues lying in the world, still unfound, whose traces were taken up when the case closed (found on a reopening). */
    final Set<Integer> lost = new java.util.TreeSet<>();

    // ------------------------------------------------------------------ [suspects] players on the books

    /** The players among its suspects (and its culprit, if a player did it). */
    final Set<UUID> players = new java.util.HashSet<>();
    /** Players whose alibi a witness bore out: off the list the clues leave. */
    final Set<UUID> cleared = new java.util.HashSet<>();
    /** Players caught out in questioning (a lie a witness gave the lie to, or owning to being at the scene at the hour). */
    final Set<UUID> slips = new java.util.HashSet<>();
    /** Each player's answer to "where were you?": "kind|what|how it stood" (the board's, and the watch's). */
    final Map<UUID, String> answers = new java.util.LinkedHashMap<>();
    /** Players who refused to be searched (how often), declined to say where they were, or were searched. */
    final Map<UUID, Integer> refused = new HashMap<>();
    final Set<UUID> declined = new java.util.HashSet<>(), searched = new java.util.HashSet<>();
    /** Who each player present was with at the hour (the nearest within eight blocks), and one folk who saw it there. */
    final Map<UUID, UUID> with = new HashMap<>(), seenBy = new HashMap<>();
    /** The court's case (Justice) this one went to when a player was named; marks of intent in a killing. */
    int jcase, intent;
    /** Things taken from a player in a search, held as evidence: {"owner", "stack"}; back to it if it is cleared. */
    final List<CompoundTag> kept = new ArrayList<>();

    public boolean isPlayer(UUID who) { return players.contains(who); }
    public boolean playerCulprit() { return culprit() != null && players.contains(culprit()); }
    public Set<UUID> players() { return Set.copyOf(players); }
    public Set<UUID> cleared() { return Set.copyOf(cleared); }
    public Set<UUID> slips() { return Set.copyOf(slips); }
    public Map<UUID, String> answers() { return Map.copyOf(answers); }
    public Map<UUID, Integer> refused() { return Map.copyOf(refused); }
    public int jcase() { return jcase; }

    Mystery(int id, UUID village, Kind kind, long time, BlockPos where, String place, @Nullable UUID victim, String victimName) {
        this.id = id;
        this.village = village;
        this.kind = kind;
        this.time = time;
        this.where = where;
        this.place = place;
        this.victim = victim;
        this.victimName = victimName;
    }

    // ------------------------------------------------------------------ reading it

    public Status status() { return status; }
    public UUID culprit() { return culprits.isEmpty() ? null : culprits.get(0); }
    public List<UUID> culprits() { return List.copyOf(culprits); }
    public String culpritName() { return culpritNames.isEmpty() ? "" : culpritNames.get(0); }
    public EvidencePlan.Profile profile() { return profile; }
    public Facts truth() { return truth; }
    public List<Facts> suspects() { return List.copyOf(suspects); }
    public List<Clue> clues() { return List.copyOf(clues); }
    public List<Sighting> sightings() { return List.copyOf(sightings); }
    public List<Note> notes() { return List.copyOf(notes); }
    public List<String> evidence() { return List.copyOf(evidence); }
    public Motive motive() { return motive; }
    public String secret() { return secret; }
    public String loot() { return loot; }
    @Nullable public BlockPos lootAt() { return lootAt; }
    @Nullable public UUID accused() { return accused; }
    public boolean confessed() { return confessed; }
    public boolean slipped() { return slipped; }
    public int acquittals() { return acquittals; }
    public Map<UUID, Integer> posted() { return Map.copyOf(posted); }
    @Nullable public UUID investigator() { return investigator; }
    public String investigatorName() { return investigatorName; }
    public String verdict() { return verdict; }
    public int bounty() { return bounty; }
    public boolean taped() { return taped; }
    public List<BlockPos> tape() { return List.copyOf(tape); }
    public String cause() { return cause; }
    public String coroner() { return coroner; }
    public boolean coronerDone() { return coronerDone; }

    /** [crimescene] For the tests: closed (cold) by the watch's own book, as the round closes a case; its scene due for clean-up. */
    public void closeForTests(net.minecraft.server.level.ServerLevel level) { Casework.cold(level, this, "Closed for a test."); }
    @Nullable public UUID body() { return body; }

    public boolean guilty(UUID who) { return culprits.contains(who); }
    public List<BlockPos> markers() { return List.copyOf(markers); }
    @Nullable public BlockPos forced() { return forced; }
    @Nullable public BlockPos opened() { return opened; }
    /** The cells the scene changed (packed positions), for the tests and the clean-up. */
    public java.util.Set<Long> changedCells() { return java.util.Set.copyOf(was.keySet()); }
    /** The traces laid (packed position, and the clue each belongs to: 0 for the scene's own marks). */
    public Map<Long, Integer> traces() { return Map.copyOf(traces); }
    @Nullable public BlockPos stoodAt(UUID who) { Long l = stood.get(who); return l == null ? null : BlockPos.of(l); }

    /** "Murder at the bakery". */
    public String title() {
        return kind.headline + " at " + place;
    }

    /** What happened, as the town knows it. */
    public String what() {
        return switch (kind) {
            case SHOPLIFTING -> (goods.isEmpty() ? "goods" : goods) + " taken from " + (victimName.isEmpty() ? "a stall" : victimName + "'s stall");
            case PICKPOCKET -> coins + (coins == 1 ? " coin" : " coins") + " lifted from " + victimName + "'s purse";
            case BURGLARY -> (goods.isEmpty() ? "things" : goods) + " taken from " + victimName + "'s house";
            case VANDALISM -> (goods.isEmpty() ? "property" : goods) + " smashed" + (victimName.isEmpty() ? "" : ", " + victimName + "'s");
            case FRAUD -> victimName + " cheated of " + coins + (coins == 1 ? " coin" : " coins");
            case ASSAULT -> victimName + " attacked";
            case MURDER -> victimName + " found dead";
        };
    }

    public List<Clue> found() {
        List<Clue> out = new ArrayList<>();
        for (Clue c : clues) if (c.found) out.add(c);
        return out;
    }

    /** The leads found so far. */
    public List<Lead> foundLeads() {
        List<Lead> out = new ArrayList<>();
        for (Clue c : clues) if (c.found) out.addAll(c.leads);
        return out;
    }

    /** Who the found clues leave. */
    public List<Facts> left() {
        List<Facts> out = Lead.narrow(suspects, foundLeads());
        if (!cleared.isEmpty()) out.removeIf(f -> cleared.contains(f.id()));   // [suspects] an alibi a witness bore out
        return out;
    }

    /** Who all its clues leave, found or not (the planner's promise: the culprit among a few). */
    public List<Facts> leftByAll() {
        List<Lead> all = new ArrayList<>();
        for (Clue c : clues) all.addAll(c.leads);
        return Lead.narrow(suspects, all);
    }

    public String strength() {
        boolean named = false;
        for (Clue c : clues) if (c.found && c.strong) named = true;
        return EvidencePlan.strength(found().size(), left().size(), named);
    }

    @Nullable
    public Clue clue(int n) {
        for (Clue c : clues) if (c.n == n) return c;
        return null;
    }

    @Nullable
    Sighting sighting(UUID who) {
        for (Sighting s : sightings) if (s.who.equals(who)) return s;
        return null;
    }

    @Nullable
    Facts suspect(UUID who) {
        for (Facts f : suspects) if (f.id().equals(who)) return f;
        return null;
    }

    /** Evidence weight for the court: found clues, a strong one counting double, a confession most of all. */
    public double weight() {
        double w = 0;
        for (Clue c : clues) if (c.found) w += c.strong ? 3.0 : 1.0;
        if (confessed) w += 4.0;
        if (slipped) w += 2.0;                                        // [crimefix] the watch's slip of the tongue
        // [suspects] The accused refused to be searched, or to say where it was: it counts, a little; never enough alone.
        if (accused != null && (refused.getOrDefault(accused, 0) > 0 || declined.contains(accused))) w += refused.getOrDefault(accused, 0) > 0 ? 1.0 : 0.5;
        return w;
    }

    // ------------------------------------------------------------------ kept

    CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("id", id);
        t.putUUID("village", village);
        t.putString("kind", kind.name());
        t.putLong("time", time);
        t.put("where", NbtUtils.writeBlockPos(where));
        t.putString("place", place);
        if (victim != null) t.putUUID("victim", victim);
        t.putString("victimName", victimName);
        if (victimLook != 0) t.putLong("victimLook", victimLook);
        t.putInt("victimMarks", victimMarks);
        ListTag l = new ListTag();
        for (int i = 0; i < culprits.size(); i++) {
            CompoundTag c = new CompoundTag();
            c.putUUID("id", culprits.get(i));
            c.putString("name", culpritNames.get(i));
            l.add(c);
        }
        t.put("culprits", l);
        t.putString("motive", motive.name());
        t.putString("method", method);
        t.putString("secret", secret);
        t.putString("goods", goods);
        t.putInt("coins", coins);
        t.putString("loot", loot);
        if (lootAt != null) t.put("lootAt", NbtUtils.writeBlockPos(lootAt));
        t.putString("cause", cause);
        t.putString("profile", profile.name());
        if (truth != null) t.put("truth", Detective.saveFacts(truth));
        if (accomplice != null) t.put("accomplice", Detective.saveFacts(accomplice));
        l = new ListTag();
        for (Facts f : suspects) l.add(Detective.saveFacts(f));
        t.put("suspects", l);
        l = new ListTag();
        for (Clue c : clues) l.add(c.save());
        t.put("clues", l);
        l = new ListTag();
        for (Sighting s : sightings) l.add(s.save());
        t.put("sightings", l);
        t.putString("status", status.name());
        t.putBoolean("reported", reported);
        t.putLong("reportedAt", reportedAt);
        t.putLong("closedAt", closedAt);
        if (investigator != null) t.putUUID("investigator", investigator);
        t.putString("investigatorName", investigatorName);
        t.putBoolean("investigatorPlayer", investigatorPlayer);
        l = new ListTag();
        for (Note n : notes) l.add(n.save());
        t.put("notes", l);
        l = new ListTag();
        for (String e : evidence) l.add(StringTag.valueOf(e));
        t.put("evidence", l);
        t.putInt("bounty", bounty);
        l = new ListTag();
        for (UUID u : followers) l.add(NbtUtils.createUUID(u));
        t.put("followers", l);
        if (accused != null) t.putUUID("accused", accused);
        t.putString("accusedName", accusedName);
        if (accusedBy != null) t.putUUID("accusedBy", accusedBy);
        t.putBoolean("confessed", confessed);
        CompoundTag a = new CompoundTag();
        for (Map.Entry<UUID, Integer> e : asked.entrySet()) a.putInt(e.getKey().toString(), e.getValue());
        t.put("asked", a);
        CompoundTag pr = new CompoundTag();
        for (Map.Entry<UUID, Integer> e : pressed.entrySet()) pr.putInt(e.getKey().toString(), e.getValue());
        t.put("pressed", pr);
        t.putString("verdict", verdict);
        t.putInt("watchStep", watchStep);
        t.putLong("watchNext", watchNext);
        t.putBoolean("taped", taped);
        l = new ListTag();
        for (BlockPos p : tape) l.add(NbtUtils.writeBlockPos(p));
        t.put("tape", l);
        l = new ListTag();
        for (BlockPos p : markers) l.add(NbtUtils.writeBlockPos(p));
        t.put("markers", l);
        if (body != null) t.putUUID("body", body);
        t.putBoolean("coronerDone", coronerDone);
        t.putString("coroner", coroner);
        t.putLong("cleanAt", cleanAt);
        t.putBoolean("reopened", reopened);
        long[] tr = new long[traces.size() * 2];
        int i = 0;
        for (Map.Entry<Long, Integer> e : traces.entrySet()) { tr[i++] = e.getKey(); tr[i++] = e.getValue(); }
        t.putLongArray("traces", tr);
        t.putString("broke", broke);
        CompoundTag al = new CompoundTag();
        for (Map.Entry<UUID, UUID> e : alibis.entrySet()) al.putUUID(e.getKey().toString(), e.getValue());
        t.put("alibis", al);
        ListTag fa = new ListTag();
        for (UUID u : falseAlibis) fa.add(NbtUtils.createUUID(u));
        t.put("falseAlibis", fa);
        if (solver != null) t.putUUID("solver", solver);
        t.putString("solverName", solverName);
        if (brokeAt != null) t.put("brokeAt", NbtUtils.writeBlockPos(brokeAt));
        ListTag w = new ListTag();
        for (Map.Entry<Long, String> e : was.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putLong("p", e.getKey());
            c.putString("s", e.getValue());
            w.add(c);
        }
        t.put("was", w);
        CompoundTag st = new CompoundTag();
        for (Map.Entry<UUID, Long> e : stood.entrySet()) st.putLong(e.getKey().toString(), e.getValue());
        t.put("stood", st);
        if (forced != null) t.put("forced", NbtUtils.writeBlockPos(forced));
        if (opened != null) t.put("opened", NbtUtils.writeBlockPos(opened));
        t.putBoolean("trampled", trampled);
        t.putBoolean("weathered", weathered);
        t.putLong("reportedGame", reportedGame);
        t.putLong("cleanGame", cleanGame);
        t.putBoolean("slipped", slipped);
        t.putInt("acquittals", acquittals);
        t.putLong("activeGame", activeGame);
        t.putLong("activeDay", activeDay);
        t.putLong("offlineSince", offlineSince);
        CompoundTag po = new CompoundTag();
        for (Map.Entry<UUID, Integer> e : posted.entrySet()) po.putInt(e.getKey().toString(), e.getValue());
        t.put("posted", po);
        t.putIntArray("lost", lost.stream().mapToInt(Integer::intValue).toArray());
        // [suspects]
        t.put("players", uuids(players));
        t.put("cleared", uuids(cleared));
        t.put("slips", uuids(slips));
        t.put("declined", uuids(declined));
        t.put("searched", uuids(searched));
        CompoundTag an = new CompoundTag();
        for (Map.Entry<UUID, String> e : answers.entrySet()) an.putString(e.getKey().toString(), e.getValue());
        t.put("answers", an);
        CompoundTag rf = new CompoundTag();
        for (Map.Entry<UUID, Integer> e : refused.entrySet()) rf.putInt(e.getKey().toString(), e.getValue());
        t.put("refused", rf);
        CompoundTag wi = new CompoundTag();
        for (Map.Entry<UUID, UUID> e : with.entrySet()) wi.putUUID(e.getKey().toString(), e.getValue());
        t.put("with", wi);
        CompoundTag sb = new CompoundTag();
        for (Map.Entry<UUID, UUID> e : seenBy.entrySet()) sb.putUUID(e.getKey().toString(), e.getValue());
        t.put("seenBy", sb);
        t.putInt("jcase", jcase);
        t.putInt("intent", intent);
        ListTag kp = new ListTag();
        kp.addAll(kept);
        t.put("kept", kp);
        return t;
    }

    static Mystery load(CompoundTag t) {
        Mystery m = new Mystery(t.getInt("id"), t.getUUID("village"), Kind.named(t.getString("kind")), t.getLong("time"),
            NbtUtils.readBlockPos(t, "where").orElse(BlockPos.ZERO), t.getString("place"), t.hasUUID("victim") ? t.getUUID("victim") : null,
            t.getString("victimName"));
        m.victimLook = t.getLong("victimLook");
        m.victimMarks = t.getInt("victimMarks");
        for (Tag x : t.getList("culprits", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            if (!c.hasUUID("id")) continue;
            m.culprits.add(c.getUUID("id"));
            m.culpritNames.add(c.getString("name"));
        }
        m.motive = Motive.named(t.getString("motive"));
        m.method = t.getString("method");
        m.secret = t.getString("secret");
        m.goods = t.getString("goods");
        m.coins = t.getInt("coins");
        m.loot = t.getString("loot");
        m.lootAt = NbtUtils.readBlockPos(t, "lootAt").orElse(null);
        m.cause = t.getString("cause");
        try { m.profile = EvidencePlan.Profile.valueOf(t.getString("profile")); } catch (IllegalArgumentException e) { m.profile = EvidencePlan.Profile.MEDIUM; }
        if (t.contains("truth")) m.truth = Detective.loadFacts(t.getCompound("truth"));
        if (t.contains("accomplice")) m.accomplice = Detective.loadFacts(t.getCompound("accomplice"));
        for (Tag x : t.getList("suspects", Tag.TAG_COMPOUND)) m.suspects.add(Detective.loadFacts((CompoundTag) x));
        for (Tag x : t.getList("clues", Tag.TAG_COMPOUND)) m.clues.add(Clue.load((CompoundTag) x));
        for (Tag x : t.getList("sightings", Tag.TAG_COMPOUND)) {
            Sighting s = Sighting.load((CompoundTag) x);
            if (s != null) m.sightings.add(s);
        }
        m.status = Status.named(t.getString("status"));
        m.reported = t.getBoolean("reported");
        m.reportedAt = t.getLong("reportedAt");
        m.closedAt = t.getLong("closedAt");
        m.investigator = t.hasUUID("investigator") ? t.getUUID("investigator") : null;
        m.investigatorName = t.getString("investigatorName");
        m.investigatorPlayer = t.getBoolean("investigatorPlayer");
        for (Tag x : t.getList("notes", Tag.TAG_COMPOUND)) m.notes.add(Note.load((CompoundTag) x));
        for (Tag x : t.getList("evidence", Tag.TAG_STRING)) m.evidence.add(x.getAsString());
        m.bounty = t.getInt("bounty");
        for (Tag x : t.getList("followers", Tag.TAG_INT_ARRAY)) m.followers.add(NbtUtils.loadUUID(x));
        m.accused = t.hasUUID("accused") ? t.getUUID("accused") : null;
        m.accusedName = t.getString("accusedName");
        m.accusedBy = t.hasUUID("accusedBy") ? t.getUUID("accusedBy") : null;
        m.confessed = t.getBoolean("confessed");
        CompoundTag a = t.getCompound("asked");
        for (String k : a.getAllKeys()) try { m.asked.put(UUID.fromString(k), a.getInt(k)); } catch (IllegalArgumentException ignored) { }
        CompoundTag pr = t.getCompound("pressed");
        for (String k : pr.getAllKeys()) try { m.pressed.put(UUID.fromString(k), pr.getInt(k)); } catch (IllegalArgumentException ignored) { }
        m.verdict = t.getString("verdict");
        m.watchStep = t.getInt("watchStep");
        m.watchNext = t.getLong("watchNext");
        m.taped = t.getBoolean("taped");
        for (Tag x : t.getList("tape", Tag.TAG_INT_ARRAY)) m.tape.add(readPos(x));
        for (Tag x : t.getList("markers", Tag.TAG_INT_ARRAY)) m.markers.add(readPos(x));
        m.body = t.hasUUID("body") ? t.getUUID("body") : null;
        m.coronerDone = t.getBoolean("coronerDone");
        m.coroner = t.getString("coroner");
        m.cleanAt = t.getLong("cleanAt");
        m.reopened = t.getBoolean("reopened");
        long[] tr = t.getLongArray("traces");
        for (int i = 0; i + 1 < tr.length; i += 2) m.traces.put(tr[i], (int) tr[i + 1]);
        m.broke = t.getString("broke");
        CompoundTag al = t.getCompound("alibis");
        for (String k : al.getAllKeys()) try { m.alibis.put(UUID.fromString(k), al.getUUID(k)); } catch (IllegalArgumentException ignored) { }
        for (Tag x : t.getList("falseAlibis", Tag.TAG_INT_ARRAY)) m.falseAlibis.add(NbtUtils.loadUUID(x));
        m.solver = t.hasUUID("solver") ? t.getUUID("solver") : null;
        m.solverName = t.getString("solverName");
        m.brokeAt = NbtUtils.readBlockPos(t, "brokeAt").orElse(null);
        for (Tag x : t.getList("was", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            m.was.put(c.getLong("p"), c.getString("s"));
        }
        CompoundTag st = t.getCompound("stood");
        for (String k : st.getAllKeys()) try { m.stood.put(UUID.fromString(k), st.getLong(k)); } catch (IllegalArgumentException ignored) { }
        m.forced = NbtUtils.readBlockPos(t, "forced").orElse(null);
        m.opened = NbtUtils.readBlockPos(t, "opened").orElse(null);
        m.trampled = t.getBoolean("trampled");
        m.weathered = t.getBoolean("weathered");
        m.reportedGame = t.contains("reportedGame") ? t.getLong("reportedGame") : -1;
        m.cleanGame = t.contains("cleanGame") ? t.getLong("cleanGame") : -1;
        m.slipped = t.getBoolean("slipped");
        m.acquittals = t.getInt("acquittals");
        m.activeGame = t.contains("activeGame") ? t.getLong("activeGame") : Long.MIN_VALUE;
        m.activeDay = t.contains("activeDay") ? t.getLong("activeDay") : Long.MIN_VALUE;
        m.offlineSince = t.contains("offlineSince") ? t.getLong("offlineSince") : -1;
        CompoundTag po = t.getCompound("posted");
        for (String k : po.getAllKeys()) try { m.posted.put(UUID.fromString(k), po.getInt(k)); } catch (IllegalArgumentException ignored) { }
        for (int n : t.getIntArray("lost")) m.lost.add(n);
        // [suspects]
        readUuids(t, "players", m.players);
        readUuids(t, "cleared", m.cleared);
        readUuids(t, "slips", m.slips);
        readUuids(t, "declined", m.declined);
        readUuids(t, "searched", m.searched);
        CompoundTag an = t.getCompound("answers");
        for (String k : an.getAllKeys()) try { m.answers.put(UUID.fromString(k), an.getString(k)); } catch (IllegalArgumentException ignored) { }
        CompoundTag rf = t.getCompound("refused");
        for (String k : rf.getAllKeys()) try { m.refused.put(UUID.fromString(k), rf.getInt(k)); } catch (IllegalArgumentException ignored) { }
        CompoundTag wi = t.getCompound("with");
        for (String k : wi.getAllKeys()) try { m.with.put(UUID.fromString(k), wi.getUUID(k)); } catch (IllegalArgumentException ignored) { }
        CompoundTag sb = t.getCompound("seenBy");
        for (String k : sb.getAllKeys()) try { m.seenBy.put(UUID.fromString(k), sb.getUUID(k)); } catch (IllegalArgumentException ignored) { }
        m.jcase = t.getInt("jcase");
        m.intent = t.getInt("intent");
        for (Tag x : t.getList("kept", Tag.TAG_COMPOUND)) m.kept.add((CompoundTag) x);
        return m;
    }

    private static ListTag uuids(Set<UUID> set) {
        ListTag l = new ListTag();
        for (UUID u : set) l.add(NbtUtils.createUUID(u));
        return l;
    }

    private static void readUuids(CompoundTag t, String key, Set<UUID> into) {
        for (Tag x : t.getList(key, Tag.TAG_INT_ARRAY)) into.add(NbtUtils.loadUUID(x));
    }

    private static BlockPos readPos(Tag x) {
        int[] a = ((net.minecraft.nbt.IntArrayTag) x).getAsIntArray();
        return a.length == 3 ? new BlockPos(a[0], a[1], a[2]) : BlockPos.ZERO;
    }
}
