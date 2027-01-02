package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.resources.ResourceKey;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The village register: which settlement a folk belongs to, where its heart is,
 * and — the part that makes a village a village rather than ten strangers —
 * which trade it is currently short of.
 *
 * <p>A village's id doubles as the "owner" every folk in it shares. That is not
 * a trick for its own sake: every piece of crew machinery in this mod is keyed
 * on the owner — the claim book so two hands never walk to the same block, the
 * field-banding, the shared finds, the worn paths, the shift handover. Giving a
 * village one id hands all of it to the folk for free, and keeps one village's
 * business out of the next one's.
 *
 * <p>Nothing here is saved. It does not need to be: every folk persists its own
 * village id and centre, and the first one to load re-registers the settlement.
 */
public final class Villages {

    private Villages() {}

    public record Village(UUID id, BlockPos centre,
                          net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim) {}

    private static final Map<UUID, Village> ALL = new ConcurrentHashMap<>();

    /** How far apart two settlements have to be to be two settlements. */
    public static final int VILLAGE_RANGE = 96;

    /** A full village, and the trades it wants in it, the weights reckoned
     *  against ten: the farmers first and most (seven in ten before the later
     *  trades take their shares), three miners for stone and metal, two
     *  woodcutters for every build, one smelter to turn the ore into tools. */
    public static final int VILLAGE_SIZE = 10;

    /**
     * What a settlement wants, and when it starts wanting it. The first ten
     * are the village proper — farmers most of all to feed it, miners for stone
     * and metal, woodcutters to supply every build, a smelter to turn ore into
     * tools, a fisher and a hunter. Past ten a settlement can afford specialists:
     * someone to carry things between the trades, someone to keep the stores,
     * then a pen and a watch.
     *
     * <p>{@code from} is the headcount at which the trade becomes worth having
     * at all — a village of four has no business keeping a guard.
     */
    private record Slot(AssistantEntity.StationTask trade, int weight, int from, Age age, int max) {
        Slot(AssistantEntity.StationTask trade, int weight, int from) { this(trade, weight, from, Age.WOOD, Integer.MAX_VALUE); }

        /** Does a village of this many, in this age, want the trade at all? */
        boolean wanted(int total, Age at) { return total >= from && at.ordinal() >= age.ordinal(); }

        /** Its share of a village this size, never past the most the village wants of it. */
        double target(int total) { return Math.min(max, weight * total / (double) VILLAGE_SIZE); }
    }

    private static final List<Slot> SLOTS = List.of(
        // [farms] Seven in ten, up from four: once the fishers, hunters, couriers, the watch and the crafts
        // took their shares, four in ten came out as three farmers in a town of ten and five in a town of
        // thirty, and the long game's larder emptied every few weeks. Now nearly two in five of a working
        // town farm (four or five at ten, eight at thirty), and the food trades together about half.
        new Slot(AssistantEntity.StationTask.FARM, 7, 1),
        new Slot(AssistantEntity.StationTask.MINE, 3, 2),
        new Slot(AssistantEntity.StationTask.WOOD, 2, 3),
        new Slot(AssistantEntity.StationTask.SMELT, 1, 6),
        // The watch comes BEFORE the carrier and the storekeeper. Settlements
        // are founded at eight to twelve and there is no way for one to grow,
        // so a guard at sixteen was a guard no village was ever going to have
        // — which made the armour, the priority and the whole watch a thing
        // that only existed on paper. A village of ten has no watch at all.
        new Slot(AssistantEntity.StationTask.GUARD, 1, 11),
        // The couriers: every worker's output waits in its production chest at its plot for one of
        // them to bring it in to the storehouse, so the first comes early, and more with the plots.
        new Slot(AssistantEntity.StationTask.HAUL, 1, 6),
        // [keepers90] Three at the most: there is one counter. (One to every twenty folk was nine storekeepers in a town of a hundred and
        // seventy, one of them at the counter and the rest about the storehouse three hours in four.)
        new Slot(AssistantEntity.StationTask.STORE, 1, 13, Age.WOOD, 3),
        new Slot(AssistantEntity.StationTask.RANCH, 1, 14),
        // [economy] Fishers from eight (a town of fifteen had none, and no fish), and more when the larder is short (Leader).
        new Slot(AssistantEntity.StationTask.FISH, 1, 8),
        // The crafts, as a village grows into them: each wants its age and its building (Crafts, Cafe). The max is the
        // first hand's: [roles-b] the smith, tailor, beekeeper, brewer, enchanter and banker grow by a hand each sixty
        // folk, held to the benches their workshops have (CraftScale.most).
        new Slot(AssistantEntity.StationTask.COOK, 1, 14, Age.STONE, 2),
        new Slot(AssistantEntity.StationTask.SMITH, 1, 16, Age.IRON, 1),
        new Slot(AssistantEntity.StationTask.TAILOR, 1, 18, Age.STONE, 1),
        new Slot(AssistantEntity.StationTask.SHOP, 1, 18, Age.IRON, 1),
        new Slot(AssistantEntity.StationTask.BEEKEEP, 1, 20, Age.STONE, 1),
        // The brewer and the enchanter an age sooner than they were: a town of seventy-four in
        // the Iron Age had neither, and few villages ever saw the Nether Age at all.
        new Slot(AssistantEntity.StationTask.BREW, 1, 22, Age.IRON, 1),
        new Slot(AssistantEntity.StationTask.ENCHANT, 1, 24, Age.DIAMOND, 1),
        // Scouts once the village is a town of forty: one or two, out every morning (Scouts).
        new Slot(AssistantEntity.StationTask.SCOUT, 1, Scouts.FROM, Age.WOOD, 2),
        // Hunters, out past the fields after game (VillageFolkEntity.huntWork).
        // [economy] From ten, one to every ten, up to four (more when the larder is short: Leader), while there is game.
        new Slot(AssistantEntity.StationTask.HUNT, 1, 10, Age.WOOD, 4),
        // The banker, once the bank stands: one, and chosen for its nature (Bank.appoint), not by who asks first.
        new Slot(AssistantEntity.StationTask.BANK, 1, Bank.FROM, Age.IRON, 1),
        // [caves] The cave dwellers: a team of two from twenty-five in the Iron Age, three at sixty, four at a hundred,
        // chosen by the town from its most skilled (CaveDwellers.team, appoint).
        new Slot(AssistantEntity.StationTask.CAVE, 1, CaveDwellers.FROM, Age.IRON, CaveDwellers.MOST),
        // [transport] The ferryman: one, while the town's ferry runs (Ferries), whatever its size and age.
        new Slot(AssistantEntity.StationTask.FERRY, 1, 1, Age.WOOD, 1),
        // [fletcher] The fletcher: from the Stone Age, once the watch carries bows (or the range stands); one, two at sixty (Fletchers).
        new Slot(AssistantEntity.StationTask.FLETCHER, 1, 1, Age.STONE, 2),
        // [golems] The golem keeper: from the Iron Age, after two raids in a fortnight or at sixty folk; one (Golems).
        new Slot(AssistantEntity.StationTask.GOLEMS, 1, 1, Age.IRON, 1),
        // [fireworks] The fireworks maker: one, in a Stone Age town of eight that has kept its festivals and has gunpowder
        // put by, once its powder hut stands; chosen by the town for its nature (FireworksMaker.appoint).
        new Slot(AssistantEntity.StationTask.FIREWORKS, 1, FireworksMaker.FROM, Age.STONE, 1),
        // [cartographer] The cartographer: one, from the Stone Age once the town has scouts or thirty folk, at its map room;
        // chosen by the town for its nature (Cartographers.appoint), not taken by whoever asks first.
        new Slot(AssistantEntity.StationTask.CARTOGRAPHER, 1, Cartographers.FROM, Age.STONE, 1),
        // [emerald] The emerald trader: one from the Stone Age once the town knows of a village of villagers within reach and
        // has goods to spare, two when it trades with several (EmeraldTrader.wanted, traders).
        new Slot(AssistantEntity.StationTask.EMERALD, 1, EmeraldTrader.FROM, Age.STONE, EmeraldTrader.MOST),
        // [diver] The kelp farmer and diver: one from fifteen in a town with a river, a lake or the sea close by, two at
        // fifty, from the Wood Age (Divers); none at all in a town with no water.
        new Slot(AssistantEntity.StationTask.DIVER, 1, Divers.FROM, Age.WOOD, Divers.MOST),
        // [nether] The Nether runners: once the gateway is lit in the Nether Age, one; two at sixty folk, three at a hundred,
        // picked by the town from its veterans (NetherRunners.team, appoint).
        new Slot(AssistantEntity.StationTask.NETHER, 1, NetherRunners.FROM, Age.NETHER, NetherRunners.MOST),
        // [redstone] The redstone engineer: one from sixteen in the Diamond Age once the stores hold redstone and quartz,
        // two at a hundred (Engineers.wanted), chosen by the town from the hands it can spare (Engineers.appoint).
        new Slot(AssistantEntity.StationTask.REDSTONE, 1, Engineers.FROM, Age.DIAMOND, 2),
        // [roles-a] The healer: from the Stone Age once the infirmary stands, one to every forty folk, three at most
        // (Healers.wanted), chosen by the town from the hands it can spare, at interview (Healers.appoint).
        new Slot(AssistantEntity.StationTask.HEAL, 1, Infirmary.FROM_FOLK, Age.STONE, Healers.MOST));

    /** Forget every settlement. For tests, which share one JVM and would
     *  otherwise inherit each other's villages. */
    /** Tests only: put a village straight into an age. */
    public static void ageForTests(UUID id, Age age) { AGE.put(id, age); }

    /** [admin] The age set by decree (AdminTools): kept, dated and told as coming of age is; the rest is AdminTools'. */
    public static void decreeAge(net.minecraft.server.level.ServerLevel level, UUID id, Age age) {
        if (AGE.put(id, age) == age) return;
        long day = level.getDayTime() / 24000L;
        AGED_ON.put(id, day);
        tell(id, day, "the village came into " + age.label);
    }

    /** Tests: the stores counted afresh on the next look. */
    public static void resetStockForTests() { STOCK_TICK.clear(); STEADY.clear(); }

    // ------------------------------ the village's news ------------------------
    //
    // What everybody is talking about: who had a child, who took up with whom, what
    // went up, what age the place has come to. Folk pass it on when you ask them.

    public record News(long day, String text) {}

    private static final Map<UUID, java.util.Deque<News>> NEWS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> AGED_ON = new ConcurrentHashMap<>();

    public static void tell(UUID villageId, long day, String text) {
        text = com.jrpetty.mcassistant.village.Wording.tidy(Belonging.asKnown(text, true));                               // [belong94] a player by the name they gave the town
        java.util.Deque<News> d = NEWS.computeIfAbsent(villageId, k -> new java.util.concurrent.ConcurrentLinkedDeque<>());
        d.addFirst(new News(day, text));
        while (d.size() > 12) d.pollLast();
        com.jrpetty.mcassistant.village.Chronicle.record(villageId, day, text);
        Identity.heard(villageId, day, text);                      // [identity] what happened to it, toward its traits and its ethos
        TownMind.heard(villageId, day, text);                      // [mayormind] the hall's doings, for the leader's style
    }

    /** Is this line of the news a building that went up (its street told after it, for a home)? Not a notice, a stall or an experiment. */
    static boolean toldRaised(String line) {
        String low = line.toLowerCase(java.util.Locale.ROOT);
        return low.endsWith("went up") || low.contains(" went up on ") && !low.contains("stall went up") && !low.contains("notice went up");
    }

    private record Together(long day, java.util.List<String> who, String text) {}

    private static final Map<String, Together> TOGETHER = new ConcurrentHashMap<>();

    /**
     * [news429] The same thing told of one folk after another, as one line that grows with them: "Willow, Dune and Calla were set to building ...".
     * Told apart they were 59 of the last 400 lines of a town's history, and the news of the day was all of it that. The words are what comes
     * after the name of one, and after the names of more.
     */
    public static void tellTogether(UUID villageId, long day, String who, String one, String more) {
        String key = villageId + "/" + one;
        Together had = TOGETHER.get(key);
        if (had == null || had.day() != day || had.who().contains(who)) {
            if (had != null && had.day() == day) return;
            String text = who + " " + one;
            TOGETHER.put(key, new Together(day, java.util.List.of(who), text));
            tell(villageId, day, text);
            return;
        }
        java.util.List<String> all = new ArrayList<>(had.who());
        all.add(who);
        java.util.List<String> named = all.size() <= 4 ? all : new ArrayList<>(all.subList(0, 3));
        if (all.size() > 4) named.add((all.size() - 3) + " others");
        named = new ArrayList<>(named);                                    // ("The woodcutters, The miners and The hunters")
        for (int i = 1; i < named.size(); i++) if (named.get(i).startsWith("The ")) named.set(i, "the " + named.get(i).substring(4));
        String text = com.jrpetty.mcassistant.village.Quill.list(named) + " " + more;
        TOGETHER.put(key, new Together(day, all, text));
        java.util.Deque<News> d = NEWS.get(villageId);
        if (d != null && d.remove(new News(day, had.text()))) d.addFirst(new News(day, text));
        if (!com.jrpetty.mcassistant.village.Chronicle.retell(villageId, day, had.text(), text)) tell(villageId, day, text);
    }

    // ------------------------------ a village's name --------------------------

    private static final String[] NAME_HEADS = {
        "Oak", "Ash", "Elm", "Birch", "Willow", "Thorn", "Stone", "Brook", "Mill", "Hollow",
        "Fern", "Moss", "Red", "Green", "Black", "White", "High", "Low", "Fox", "Wolf",
        "Raven", "Hart", "Bramble", "Cold", "Wind", "Sun", "Mead", "Heather", "Clay", "Iron",
        "Alder", "Hazel", "Rush", "Swan", "Linden", "Rowan", "Marsh", "Dun", "Kings", "Bell",
    };
    private static final String[] NAME_TAILS = {
        "hollow", "ford", "brook", "field", "stead", "wick", "ton", "bury", "dale", "holm",
        "mere", "cross", "well", "combe", "ridge", "haven", "moor", "gate", "thorpe", "leigh",
        "worth", "by", "hurst", "den", "fold",
    };

    /** A village's name: its own, the same for ever, worked out from who it is. */
    public static String name(@Nullable UUID villageId) {
        if (villageId == null) return "no town";                       // [guest486] a traveller's: one at the inn failed every tick finding its bed taken
        String given = com.jrpetty.mcassistant.village.Ledger.note(villageId, "name");
        if (given != null && !given.isEmpty()) return given;
        long a = villageId.getMostSignificantBits(), b = villageId.getLeastSignificantBits();
        String head = NAME_HEADS[(int) Math.floorMod(a ^ (a >>> 29), (long) NAME_HEADS.length)];
        String tail = NAME_TAILS[(int) Math.floorMod(b ^ (b >>> 31), (long) NAME_TAILS.length)];
        if (head.toLowerCase(java.util.Locale.ROOT).endsWith(tail)) tail = "ton";
        return head + tail;
    }

    public static List<News> news(UUID villageId) {
        java.util.Deque<News> d = NEWS.get(villageId);
        return d == null ? List.of() : new ArrayList<>(d);
    }

    /** The game day this village last came of age, or -100. */
    public static long agedOn(UUID villageId) {
        return AGED_ON.getOrDefault(villageId, -100L);
    }

    /** Is this spot inside a house the village built for a player? */
    public static boolean inAGuestHouse(UUID villageId, BlockPos pos) {
        for (com.jrpetty.mcassistant.village.Chronicle.Guest g : com.jrpetty.mcassistant.village.Chronicle.guests(villageId)) {
            if (!g.built) continue;
            if (Math.abs(pos.getX() - g.x) <= 6 && Math.abs(pos.getZ() - g.z) <= 6 && Math.abs(pos.getY() - g.y) <= 4) return true;
        }
        return KnightManors.inAManor(villageId, pos);                   // [civic-land] a knight's manor is the knight's own
    }

    // ------------------------------ the village elder -------------------------
    //
    // The one the others look up to: chosen afresh each day from what everybody in
    // the village feels for everybody else. It speaks for the village.

    private record Elder(UUID id, String name, long day) {}

    private static final Map<UUID, Elder> ELDERS = new ConcurrentHashMap<>();

    @Nullable
    public static UUID elder(UUID villageId) {
        Elder e = ELDERS.get(villageId);
        return e == null ? null : e.id();
    }

    /** The leader is dead: nobody leads until the village looks for someone to stand in (chooseElder). */
    public static void elderGone(UUID villageId, UUID who) {
        Elder e = ELDERS.get(villageId);
        if (e != null && e.id().equals(who)) ELDERS.remove(villageId);
    }

    public static String elderName(UUID villageId) {
        Elder e = ELDERS.get(villageId);
        return e == null ? "" : e.name();
    }

    /** Once a day: who does the village look up to? */
    /** The day each village last held an election (Assemblies). */
    private static final Map<UUID, Long> ELECTED_ON = new ConcurrentHashMap<>();

    /** Elected: the elder until the next election, or until it is gone. */
    public static void electElder(UUID villageId, VillageFolkEntity f, long day) {
        electElder(villageId, f.getUUID(), f.displayNameCap(), day, f);
    }

    /** Elected (Elections): kept in the Ledger, so the one the village chose leads its whole term, restarts and all. */
    public static void electElder(UUID villageId, UUID who, String name, long day, @Nullable VillageFolkEntity f) {
        Elder was = ELDERS.get(villageId);
        ELDERS.put(villageId, new Elder(who, name, day));
        ELECTED_ON.put(villageId, day);
        com.jrpetty.mcassistant.village.Ledger.note(villageId, "elder", who + "|" + name + "|" + day);
        if (was == null || !was.id().equals(who)) {
            tell(villageId, day, Government.installedLine(villageId, name));   // [identity] elected, or a lord's heir succeeding
            if (f != null) f.persona().remember(day, "the village elected me its " + Homeland.leaderTitle(villageId), 9);
        }
    }

    /** The one the village elected, if it still holds office (the Ledger, after a restart). */
    @Nullable
    private static Elder elected(UUID villageId) {
        String saved = com.jrpetty.mcassistant.village.Ledger.note(villageId, "elder");
        if (saved == null || saved.isEmpty()) return null;
        String[] p = saved.split("\\|", 3);
        try {
            return new Elder(UUID.fromString(p[0]), p.length > 1 ? p[1] : "", p.length > 2 ? Long.parseLong(p[2]) : -1L);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static long electedOn(UUID villageId) {
        return ELECTED_ON.getOrDefault(villageId, -100L);
    }

    /**
     * An election: the three the village thinks most of stand, and every grown folk votes for
     * the one it likes best (itself, if it stands). Returns the votes, most first.
     */
    public static java.util.LinkedHashMap<VillageFolkEntity, Integer> election(UUID villageId, long day) {
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (AssistantEntity a : folkOf(villageId)) {
            if (a instanceof VillageFolkEntity f && !f.isBaby() && f.persona().rolled()) folk.add(f);
        }
        Map<VillageFolkEntity, Integer> esteem = new java.util.HashMap<>();
        for (VillageFolkEntity c : folk) {
            int score = (int) Math.min(30, Math.max(0, day - c.persona().since()));
            for (VillageFolkEntity o : folk) if (o != c) score += o.life().affinity(c.getUUID());
            score += Homeland.leaderFit(villageId, c);                    // the nature the land asks for in a leader
            esteem.put(c, score);
        }
        List<VillageFolkEntity> standing = new ArrayList<>(folk);
        standing.sort((a, b) -> Integer.compare(esteem.get(b), esteem.get(a)));
        if (standing.size() > 3) standing = new ArrayList<>(standing.subList(0, 3));
        Map<VillageFolkEntity, Integer> votes = new java.util.HashMap<>();
        for (VillageFolkEntity c : standing) votes.put(c, 0);
        for (VillageFolkEntity voter : folk) {
            VillageFolkEntity pick = null;
            int best = Integer.MIN_VALUE;
            for (VillageFolkEntity c : standing) {
                int like = (c == voter ? 60 : voter.life().affinity(c.getUUID())) + Homeland.leaderFit(villageId, c) / 2;
                if (like > best) { best = like; pick = c; }
            }
            if (pick != null) votes.merge(pick, 1, Integer::sum);
        }
        List<VillageFolkEntity> order = new ArrayList<>(votes.keySet());
        order.sort((a, b) -> votes.get(b).equals(votes.get(a))
            ? Integer.compare(esteem.get(b), esteem.get(a)) : Integer.compare(votes.get(b), votes.get(a)));
        java.util.LinkedHashMap<VillageFolkEntity, Integer> out = new java.util.LinkedHashMap<>();
        for (VillageFolkEntity c : order) out.put(c, votes.get(c));
        return out;
    }

    public static void chooseElder(UUID villageId, long day) {
        Elder now = ELDERS.get(villageId);
        if (now != null && now.day() == day) return;
        // An elected leader serves its whole term (Elections), whether or not it happens to be about
        // just now; only its death (Elections.vacancy) ends it early.
        Elder office = elected(villageId);
        if (office != null) {
            ELDERS.put(villageId, new Elder(office.id(), office.name(), day));
            if (office.day() >= 0) ELECTED_ON.putIfAbsent(villageId, office.day());
            return;
        }
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (AssistantEntity a : folkOf(villageId)) {
            if (a instanceof VillageFolkEntity f && f.persona().rolled()) folk.add(f);
        }
        VillageFolkEntity best = null;
        int bestScore = Integer.MIN_VALUE;
        for (VillageFolkEntity c : folk) {
            if (c.isBaby()) continue;
            int score = (int) Math.min(30, Math.max(0, day - c.persona().since()));     // years count
            for (VillageFolkEntity o : folk) if (o != c) score += o.life().affinity(c.getUUID());
            score += Homeland.leaderFit(villageId, c);                                // the nature the land asks for
            if (score > bestScore) { bestScore = score; best = c; }
        }
        if (best == null) return;
        boolean changed = now == null || !now.id().equals(best.getUUID());
        ELDERS.put(villageId, new Elder(best.getUUID(), best.displayNameCap(), day));
        if (changed && folk.size() >= 4) {
            tell(villageId, day, best.displayNameCap() + " was chosen as the village elder");
            best.persona().remember(day, "the village chose me as its elder", 9);
        }
    }

    /** "the meeting hall", "a new house": a building as folk would speak of it. */
    public static String spoken(String structure) {
        structure = HomeSites.drawing(structure);                 // [homes97]
        Wonders.Wonder wonder = Wonders.byStructure(structure);    // [perks] "the Great Forge"
        if (wonder != null) return wonder.name;
        String invented = InventionWorks.spoken(structure);       // [tech-tree] "the academy", "the watermill"
        if (invented != null) return invented;
        return switch (structure) {
            case "fortify" -> "the wall";
            case "storage" -> "the storehouse";
            case "storehouse" -> "the Village Storehouse";
            case "house" -> "a new house";
            case "hall" -> "the meeting hall";
            case "townhall" -> "the leader's hall";
            case "court" -> "the courtyard before the board";
            case "pen" -> "the animal pen";
            case "guesthouse" -> "a house for the village's honoured guest";
            case "knightmanor" -> "a knight's manor";                    // [civic-land]
            case "knighthall" -> "a knight's hall";                      // [civic-land]
            case "fountain" -> "the fountain on the square";
            case "manor" -> "a manor house";
            case "belltower" -> "the bell tower";
            case "flats", "flats4", "flats_old", "flats4_old" -> "a block of flats";   // [flats]
            case "terrace" -> "a workers' terrace";               // [house34] (TerraceRows)
            case "terrace2" -> "a bay-fronted terrace";           // [house34]
            case "terrace3" -> "a grand terrace";                 // [house34]
            case "terrace4" -> "a corner terrace";                // [house34c]
            case "terrace5" -> "a crescent";                      // [house34c]
            case "pitch" -> "the football pitch";                 // [batchC]
            case "range" -> "the archery range";                  // [batchC]
            case "fullpitch" -> "the full-size football pitch";   // [sportfix]
            case "ballcourt" -> "the basketball court";           // [sportfix]
            case "golfhole" -> "a hole of the golf course";       // [sportfix]
            case "postoffice" -> "the post office";               // [batchF]
            case "townlibrary" -> "the town library";             // [library]
            case "statue" -> "the statue on the square";          // [batchF]
            case "garden" -> "a statue garden";                   // [featbuild] (Monuments)
            case "trainingyard" -> "the training yard";            // [war-prep]
            case "firestation" -> "the fire station";              // [disasters]
            case "lodge" -> "the Delvers' Lodge";                 // [caves]
            case "fletcher" -> "the fletcher's hut";              // [fletcher]
            case "golemyard" -> "the golem yard";                 // [golems]
            case "watchhouse" -> "the watch house";               // [police]
            case "stockade" -> "the stockade";                    // [war-after]
            case "jailhouse" -> "the jailhouse";                  // [wpe]
            case "courthouse" -> "the courthouse";                // [wpe]
            case "powderhut" -> "the powder hut";                // [fireworks]
            case "maproom" -> "the map room";                     // [cartographer]
            case "tradingpost" -> "the Trading Post";             // [emerald]
            case "divershed" -> "the diver's shed";               // [diver]
            case "redstoneworks" -> "the redstone workshop";      // [redstone]
            case "enchanter" -> "the enchanter's tower";          // [roles-b]
            case "huntlodge" -> "the hunter's lodge";             // [roles-d]
            case "barn" -> "the barn";                            // [roles-d]
            case "wheelwright" -> "the wheelwright's shed";       // [roles-e]
            case "minster", "belfry", "amphitheatre" -> TownWonders.Kind.of(structure).name;   // [culture-wonders]
            case "harbour" -> "the harbour office";               // [trade-world]
            case "seamark" -> "the lighthouse";                   // [trade-world]
            default -> "the " + structure;
        };
    }

    public static void resetForTests() {
        MADE_UP.clear();
        HOMES_FIRST.clear();                                             // [tents]
        TIMBER_SHORT.clear();                                            // [timber78]
        STONE_SHORT.clear();                                             // [stone91]
        AHEAD.clear();                                                   // [ahead80]
        OutdoorTalk.resetForTests(); OutdoorBases.resetForTests(); OutdoorWeather.resetForTests();   // [roles-d]
        Wheelwrights.resetForTests(); Carters.resetForTests(); TownPlanner.resetForTests(); PostStints.resetForTests();   // [roles-e]
        Perks.resetForTests();                                     // [perks] quiet between the tests; the wonders forgotten
        Bank.resetForTests();
        Businesses.resetForTests();                       // [business-books] every town's businesses and the coin census
        Accounts.resetForTests(); MarketMaker.resetForTests();   // [econ-1a] the accounts, the market's books, the scope stack
        EconomyEra.resetForTests();                              // [eras] the tests' plain towns: in capital unless a test sets their stage
        Culture.resetForTests();                                   // [batchD] the banner's works, the customs, the theatre, the band
        TownWonders.resetForTests();                               // [culture-wonders] the town's own wonders
        Identity.resetForTests();                                  // [identity] every town plain again till a test asks for it live
        Museum.resetForTests();
        Library.resetForTests();                                   // [library] the writing, the readers, the seats
        Storehouses.resetForTests();
        Storekeeping.resetForTests();
        Couriers.resetForTests();
        Toolrack.resetForTests();
        Workshop.resetForTests();
        Store.resetForTests();                                     // [econ-store]
        Sweepers.resetForTests();
        Tidy.resetForTests();                                      // [tidy]
        Meals.resetForTests();
        Stables.resetForTests();
        TownLook.resetForTests();           // [batchE] the town's look
        VillageBoards.resetForTests();
        Retiring.resetForTests();
        HAS_STORES.clear();
        REQUESTED.clear();
        ELECTED_ON.clear();
        Assemblies.resetForTests();
        TownCalendar.resetForTests();       // the town bell, birthdays, Founding Day
        GLUT.clear();
        GLUT_AT.clear();
        GREW.clear();
        Standing.resetForTests();
        Gatherings.resetForTests();
        Families.resetForTests();           // pets, games, suppers, stories, gardens, remembrance
        ELDERS.clear();
        NEWS.clear();
        AGED_ON.clear();
        ALL.clear();
        TownRoll.resetForTests();
        AGE.clear();
        BUILT.clear();
        BUILT_AT.clear();
        TownLife.resetForTests();
        Crafts.resetForTests();
        CraftScale.resetForTests();         // [roles-b] the benches counted, the apiary's errands, the potion orders
        Apiary.resetForTests();
        CraftServices.resetForTests();
        Raids.resetForTests();
        Contentment.resetForTests();
        RestDay.resetForTests();
        LifeTick.resetForTests();                  // [featlife] the week's life
        Sport.resetForTests();              // [batchC] the pitch, the matches, the league, the contests, the range
        Tavern.resetForTests();
        Council.resetForTests();
        Referendums.resetForTests();        // [civic] the town's votes, great works and newcomers
        WarAndPeace.resetForTests();        // [war-peace]
        Laws.resetForTests();
        Diplomacy.resetForTests();
        Envoys.resetForTests();
        TownJobs.resetForTests();
        HomeBuilders.resetForTests();                                    // [homes79]
        HomeSites.resetForTests();                                       // [homes97]
        WorksBegun.resetForTests();                                      // [restart432]
        JobMarket.resetForTests();
        Interviews.resetForTests();         // [interviews] the interviews, set and held
        Market.resetForTests();
        PriceIndex.resetForTests();         // [econ-prices] the towns' prices
        Purchases.resetForTests();          // [econ-prices] the folk's accounts at the counter
        JobWorth.resetForTests();           // [econ-wages] the day's pay scales
        Homeland.resetForTests();
        Economy.resetForTests();
        Scouts.resetForTests();
        CaveDwellers.resetForTests();       // [caves]
        Fletchers.resetForTests();          // [fletcher]
        Golems.resetForTests();             // [golems]
        FireworksMaker.resetForTests();     // [fireworks]
        FireworkShows.resetForTests();      // [fireworks]
        Cartographers.resetForTests();      // [cartographer]
        EmeraldTrader.resetForTests();      // [emerald] the trader, the villagers' villages, the two peoples' sweep
        Divers.resetForTests();             // [diver]
        Engineers.resetForTests();          // [redstone]
        Healers.resetForTests();            // [roles-a]
        Sexton.resetForTests();             // [roles-a]
        Offices.resetForTests();            // [roles-a]
        Lamplighter.resetForTests();        // [roles-a]
        Fashion.resetForTests();            // [fashion] the season's looks, the tailor's book, the shows
        Quests.resetForTests();
        Services.resetForTests();
        PlayerServices.resetForTests();     // [players] the nights' bounties, the milestones' looks
        Land.resetForTests();
        Grow.resetForTests();
        Waterfront.resetForTests();
        Orders.resetForTests();
        Leader.resetForTests();
        LandUse.resetForTests();            // [land100]
        Chores.resetForTests();             // [chores101]
        Larder.resetForTests();             // [economy] the mouths the books were made up for
        Strays.resetForTests();             // [economy] stock carried about that is the village's
        PackedLunch.resetForTests();        // [economy] the far hands' meals
        PutAway.resetForTests();            // [economy] the day's work put away twice a day
        Fields.resetForTests();             // [economy] the tended fields, and folk stuck fast
        Mishap.resetForTests();             // [economy] the deaths, for the books and the watch
        Ages.resetForTests();
        Interiors.resetForTests();
        Decor.resetForTests();
        Luxuries.resetForTests();
        ShopsHomes.resetAllForTests();                              // [shops-homes] counters, queues, lists, trips, homes' and workshops' stores
        Dining.resetForTests();                                     // [dining] the orders, the hands at work, the diners, the wash
        Palettes.resetForTests();
        CityPlan.resetForTests();                                   // [city9] the walked streets
        CityGreen.resetForTests();                                  // [city9] the square's greens
        CityWater.resetForTests();                                  // [city9] the water swept
        CityDress.resetForTests();                                  // [city9] the houses dressed
        CityStreets.resetForTests();                                // [city9] the paving's waits
        StreetGrades.resetForTests();                               // [grades85] the streets' slopes
        BankFace.resetForTests();                                   // [face90] the square's bank
        Overhangs.resetForTests();                                  // [hang427] the ground left hanging
        EdgeRails.resetForTests();                                  // [edge96] the rails along its drops
        Court.resetForTests();
        School.resetForTests();
        Annals.resetForTests();
        Trades.resetForTests();
        Links.resetForTests();
        WildCane.resetForTests();
        ClearFloor.resetForTests();
        ShoreDigs.resetForTests();
        Asks.resetForTests();
        Nether.resetForTests();
        Drover.resetForTests();
        Cafe.resetForTests();
        LoneTrees.resetForTests();          // [lone111] whose tree is whose
        TimberGang.resetForTests();         // [gang112] and who is out for them
        Woods.resetForTests();              // [wf] the woodcutters' stumps and errands
        FireBrigade.resetForTests();        // [wf] the fires and the hands at them
        Weather.resetForTests();            // [wf] the storm (and a test's storm let go), the rods looked at
        Civics.resetForTests();             // [batchF] the post, petitions, the meeting, wardens, the fund, searches, favours
        Crime.resetForTests();              // [crime] the cases, the folk's records, the plans, the court
        Justice.resetForTests();            // [wpe] the hurts, the warrants, the sittings (the books are the world's)
        Restraint.resetForTests();          // [wpe]
        com.jrpetty.mcassistant.JusticeConfig.resetForTests();   // [wpe]
        Police.resetForTests();             // [police] the watch's incidents, chases, beats, cells and players in hand
        AfterWar.resetForTests();           // [war-after] the prisoners, the ruins and the outlaws; the decay and the hunts stood down
        Weave.resetForTests();              // [weave] the homeless waiting to go, the day's looks; the round off again
        CivicLand.resetForTests();          // [civic-land] the taxes, the unrest, the knights and their manors
        Roads.reset();
        LAST_PROJECT.clear();
        POP.clear();
        LAST_BIRTH.clear();
        SITES.clear();
        LOT_TAKEN.clear();
        LOT_BOOKS.clear();
        Layouts.reset();                                                              // [layout409]
        BAD_LOTS.clear();
        WHY_NOT.clear();
        LAPS.clear(); FAR_LAND.clear();
        DEFERRED.clear();
        DEFER_WHY.clear();
        Elections.resetForTests();
        Homes.resetForTests();
        FOUNDED.clear();
        CREWS.clear();
        LAST_BAKE.clear();
        STOCK.clear();
        STOCK_TICK.clear();
        NO_WATER.clear();                   // [sf] the water no fisher could fish
        STEADY.clear();                     // [sf] the stores' last good morning reading
        TownLod.reset();                    // [scale] every town's level of detail, and a test's forced level
    }

    /** Every settlement this session knows about. */
    public static java.util.List<Village> every() {
        return new ArrayList<>(ALL.values());
    }

    @Nullable
    public static Village get(@Nullable UUID id) {
        return id == null ? null : ALL.get(id);
    }

    /** The settlement whose heart is nearest this spot, if there is one close
     *  enough to walk to. */
    @Nullable
    public static Village nearest(Level level, BlockPos pos) {
        return nearest(level, pos, VILLAGE_RANGE);
    }

    /** The same, out to a range of the caller's choosing. A vanilla village
     *  routinely spans more than the ninety-six blocks a founded one does, so
     *  the takeover asks further out than anybody else. */
    @Nullable
    public static Village nearest(Level level, BlockPos pos, int range) {
        Village best = null;
        double bestDist = Double.MAX_VALUE;
        for (Village v : ALL.values()) {
            if (!v.dim().equals(level.dimension())) continue;   // not our world
            double d = v.centre().distSqr(pos);
            if (d > (double) range * range || d >= bestDist) continue;
            bestDist = d;
            best = v;
        }
        return best;
    }



    /**
     * [heart78] The town's heart stands on its square: once the plain is level there, its height is the plain's. It was kept
     * at the height of the ground the founders set down on, and a town that raised or cut its square by more than three or
     * four blocks went on looking for its square's things where the ground used to be: the camp's beds were never taken up
     * (forty-eight on the square at day ten, and the count said none), and the greens, the stalls and the court under the
     * sky found no ground. Its folk are told too, for they carry it with them. True if it moved.
     */
    public static boolean heartAt(UUID villageId, int y) {
        Village v = ALL.get(villageId);
        if (v == null) return false;
        boolean moved = v.centre().getY() != y;
        if (moved) ALL.put(villageId, v = new Village(villageId, v.centre().atY(y), v.dim()));
        for (AssistantEntity a : folkOf(villageId)) if (a instanceof VillageFolkEntity f) f.heartAt(v.centre());
        return moved;
    }

    public static Village found(Level level, BlockPos centre) {
        Village v = new Village(UUID.randomUUID(), centre.immutable(), level.dimension());
        ALL.put(v.id(), v);
        TownRoll.opened(v.id());                                     // [books457]
        FOUNDED.put(v.id(), level.getGameTime());
        // The land it stands in, looked over now, and a name that fits it (Homeland).
        if (level instanceof net.minecraft.server.level.ServerLevel land) {
            Homeland.Land l = Homeland.survey(land, v);
            if (Homeland.known(v.id()) != null) {
                long a = v.id().getMostSignificantBits();
                String head = NAME_HEADS[(int) Math.floorMod(a ^ (a >>> 29), (long) NAME_HEADS.length)];
                String named = Homeland.nameFor(v.id(), head, l);
                if (named != null) com.jrpetty.mcassistant.village.Ledger.note(v.id(), "name", named);
            }
        }
        com.jrpetty.mcassistant.village.Chronicle.record(v.id(), level.getDayTime() / 24000L,
            name(v.id()) + " was founded");
        // The founders' notice board, on the square: what the village is doing, how it is
        // getting on, and what it is working towards (VillageBoards).
        if (level instanceof net.minecraft.server.level.ServerLevel server) {
            com.jrpetty.mcassistant.Guard.run("village board", () -> VillageBoards.raiseAtFounding(server, v));   // [organic] on the founders' posts
            com.jrpetty.mcassistant.Guard.run("the town's streets", () -> Layouts.soon(server, v));   // [layout409] its ground walked, however it was founded
            com.jrpetty.mcassistant.Guard.run("a ruin taken up", () -> Ruins.founded(server, v));   // [war-after] Ashford rises again
        }
        return v;
    }

    /** The settlement is gone. Drops its register entry and everything hung
     *  off it, so nothing keeps pointing at a village nobody lives in. */
    public static void forget(UUID villageId) {
        Ruins.fall(villageId);              // [war-after] its ruin written while its register still stands; nothing left pointing at it
        com.jrpetty.mcassistant.Guard.run("borders release", () -> Borders.release(villageId));   // [borders-map] its lands let go
        POP.remove(villageId);
        LAST_BIRTH.remove(villageId);
        SITES.remove(villageId);
        LOT_TAKEN.remove(villageId);
        HomeSites.forget(villageId);                                                  // [homes97]
        BAD_LOTS.remove(villageId);
        WHY_NOT.remove(villageId);
        LAPS.remove(villageId);
        FOUNDED.remove(villageId);
        CREWS.remove(villageId);
        LAST_BAKE.remove(villageId);
        Layouts.forget(villageId);                                                    // [layout409]
        ALL.remove(villageId);
        AGE.remove(villageId);
        BUILT.remove(villageId);
        BUILT_AT.remove(villageId);
        com.jrpetty.mcassistant.village.Ledger.forget(villageId);
        TownRoll.closed(villageId);                                                   // [books457]
        LAST_PROJECT.remove(villageId);
        CivicLand.townGone(villageId);      // [civic-land] its knighthoods lapse, its books shut
    }

    /** Restore a settlement from what one of its folk remembers. Village
     *  state lives in memory only, so the folk carry it: the first one to
     *  load puts its village — and how far it had got — back on the map. */
    /** [soak40] Tests: the town off the register as a restart leaves a town none of whose folk have loaded (its books kept). */
    public static void offTheRegisterForTests(UUID id) {
        ALL.remove(id);
        AGE.remove(id);
        BUILT.remove(id);
        POP.remove(id);
        TownRoll.unread(id);
    }

    // ------------------------------ a world opening ----------------
    //
    // The server fires ServerAboutToStart, loads its levels (the spawn chunks brought up and waited on, the chunks held
    // by a ticket put back), and only then fires ServerStarting, where the session's reset runs (SessionReset: it needs
    // the levels, some of its books are kept in them). A chunk's entities are read on the entity-deserializer worker as
    // soon as its file is in, so the folk of a town in the spawn chunks, or in chunks it held, put their town back on
    // the register during the level load, and the reset took it off again; those chunks never unload, so nobody put it
    // back: "No village within reach" in a town full of its own folk. So what the folk put back while the world loads
    // is written down too, and put back again straight after the reset.

    private static volatile boolean opening;
    private static final java.util.concurrent.ConcurrentLinkedQueue<Runnable> PUT_BACK = new java.util.concurrent.ConcurrentLinkedQueue<>();

    /** ServerAboutToStart: the world's levels are about to load; what its folk put back is written down. */
    public static void worldLoading() {
        PUT_BACK.clear();
        opening = true;
    }

    /** ServerStarting, after the session's reset: what the folk put back while the world loaded, put back again. */
    public static void worldLoaded() {
        Runnable r;
        while ((r = PUT_BACK.poll()) != null) r.run();
        opening = false;
        while ((r = PUT_BACK.poll()) != null) r.run();       // any read while the last were being put back
        for (Village v : every()) TownRoll.settle(v.id());   // [books457]
    }

    /** ServerStopped: nothing carried over. */
    public static void worldClosed() {
        opening = false;
        PUT_BACK.clear();
    }

    public static void restore(Level level, UUID id, BlockPos centre, Age age,
                               List<String> built, int population) {
        if (opening) {
            ResourceKey<Level> dim = level.dimension();
            List<String> kept = List.copyOf(built);
            PUT_BACK.add(() -> put(dim, id, centre, age, kept, population));
        }
        put(level.dimension(), id, centre, age, built, population);
        if (!opening && level instanceof net.minecraft.server.level.ServerLevel server && server.getServer().isSameThread()) TownRoll.settle(id);   // [books457]
    }

    /** [ci460] Tests: a town raised on the spot made one that has got so far already, whatever its own (new) books say. */
    public static void gotSoFarForTests(Level level, UUID id, BlockPos centre, Age age, List<String> built, int population) {
        TownRoll.unread(id);
        put(level.dimension(), id, centre, age, built, population);
        TownRoll.opened(id);
    }

    private static void put(ResourceKey<Level> dim, UUID id, BlockPos centre, Age age, List<String> built, int population) {
        ALL.putIfAbsent(id, new Village(id, centre, dim));
        // [books457] The furthest any of them remembers it, and then what its own books say (TownRoll.settle): the first folk to load had the last
        // word, and one not loaded since the town was young put a city of three hundred back in the Wood Age with nothing built. It set about
        // its storehouse and its well again, and its works stood idle.
        if (!TownRoll.read(id)) {
            Age was = AGE.get(id);
            if (was == null || was.ordinal() < age.ordinal()) AGE.put(id, age);
            List<String> had = BUILT.get(id);
            if (had == null || had.size() < built.size()) BUILT.put(id, new ArrayList<>(built));
        } else {
            TownRoll.remembered(id, age, built.size());
        }
        if (population > 0) POP.merge(id, population, Math::max);
    }

    /** [books457] How far the town has got, as its books have it ({@link TownRoll}). */
    static void asTheBooksHaveIt(UUID id, Age age, List<String> built, Map<String, BlockPos> at, @Nullable BlockPos heart) {
        Village v = ALL.get(id);
        if (v != null && heart != null && !heart.equals(v.centre())) ALL.put(id, new Village(id, heart, v.dim()));   // (heartAt: its heart as it was last set down)
        AGE.put(id, age);
        BUILT.put(id, new ArrayList<>(built));
        Map<String, BlockPos> known = BUILT_AT.computeIfAbsent(id, k -> new ConcurrentHashMap<>());
        known.putAll(at);
    }

    /** [books457] Where the first of each of its buildings stands, as far as it is remembered (a copy). */
    static Map<String, BlockPos> builtAtAll(UUID id) {
        return new java.util.TreeMap<>(BUILT_AT.getOrDefault(id, Map.of()));
    }

    // ------------------------------ how many people live here ----------------
    //
    // Counting the folk that happen to be LOADED is not counting the folk who
    // live here, and every number this settlement runs on is worked out from
    // the answer: how much food it needs, how much iron, how far its people
    // search for ground, how much of it stays awake, and whether it is allowed
    // to raise another child. A town of a hundred keeps eight chunks ticking
    // and spreads over fifteen, so with nobody nearby it would have reported
    // about thirty people, decided thirty people's rations were plenty, and
    // gone on breeding past its own cap because thirty is under it.
    //
    // The roll is kept instead: written down when folk are seen, carried on
    // their save data so it survives a restart, and it only ever comes down
    // when somebody actually dies.

    private static final Map<UUID, Integer> POP = new ConcurrentHashMap<>();

    /** Somebody was born here. */
    public static void recordBirth(UUID villageId) {
        POP.merge(villageId, 1, Integer::sum);
    }

    private static final Map<UUID, Long> LAST_BIRTH = new ConcurrentHashMap<>();

    /** As mayBirth, with the gap between births stretched this many times (lean times). */
    public static boolean mayBirth(UUID villageId, long gameTime, int stretch) {
        int folk = Math.max(1, headcount(villageId));
        long gap = Math.max(600L, Math.min(6000L, 12000L / (folk / 4 + 1))) * Math.max(1, stretch);
        // A sociable, cheerful or generous leader's village has its children sooner (Leader.family).
        gap = (long) (gap * Leader.family(villageId));
        gap = (long) (gap * Attractiveness.birthScale(villageId));   // [social] a town folk want to live in has its children sooner
        gap = GrowthPace.ticks(gap);                                // [growth5] the pace
        return gameTime - LAST_BIRTH.getOrDefault(villageId, -gap) >= gap;
    }

    /** A child was raised here just now (starts the village's clock). */
    public static void noteBirth(UUID villageId, long gameTime) {
        LAST_BIRTH.put(villageId, gameTime);
    }

    /** Somebody died here — the one thing that makes a village smaller. */
    public static void recordDeath(UUID villageId) {
        POP.computeIfPresent(villageId, (k, n) -> Math.max(0, n - 1));
    }

    /** What this village should be saving as its roll. */
    public static int recordedPopulation(@Nullable UUID villageId) {
        if (villageId == null) return 0;
        return POP.getOrDefault(villageId, 0);
    }

    public static Age ageOf(UUID id) { return age(id); }

    public static List<String> builtList(UUID id) {
        return new ArrayList<>(BUILT.getOrDefault(id, List.of()));
    }

    /**
     * [ages7] The village's buildings in words, each kind once with how many, in the order the first of each went up:
     * "storage, storehouse, shelter, terrace \u00d737, well". The journal's Village page listed "terrace" thirty-seven times.
     */
    public static String builtWords(UUID id) {
        Map<String, Integer> n = new java.util.LinkedHashMap<>();
        for (String s : BUILT.getOrDefault(id, List.of())) n.merge(s, 1, Integer::sum);
        if (n.isEmpty()) return "nothing yet";
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : n.entrySet()) out.add(e.getValue() > 1 ? e.getKey() + " \u00d7" + e.getValue() : e.getKey());
        return String.join(", ", out);
    }

    /** Everyone alive who belongs to this settlement. */
    public static List<AssistantEntity> folkOf(@Nullable UUID villageId) {
        if (villageId == null) return List.of();
        List<AssistantEntity> out = AssistantEntity.allFor(villageId);          // [lag478] (the living only, and a list of the asker's own already)
        return out.isEmpty() ? new ArrayList<>() : out;
    }

    /** The beds this settlement's folk call their own (the heads). */
    public static java.util.Set<BlockPos> bedsClaimed(@Nullable UUID villageId) {
        java.util.Set<BlockPos> out = new java.util.HashSet<>();
        for (AssistantEntity a : folkOf(villageId)) if (a.bedPos() != null) out.add(a.bedPos());
        out.addAll(CaveDwellers.awayBeds(villageId));          // [caves] the cave team's, away on a trip, stay theirs
        out.addAll(NetherRuns.awayBeds(villageId));            // [nether] and the Nether runners', away through the gateway
        out.addAll(Wagons.awayBeds(villageId));                // [wagons] and a wagon's crew's, out of sight on the road
        return out;
    }

    /**
     * How many people live here — not how many are loaded. The roll is the
     * higher of the two, and seeing more than the roll says is itself proof
     * the roll was low, so it is corrected on the spot.
     */
    public static int headcount(@Nullable UUID villageId) {
        int live = loadedCount(villageId);
        if (villageId == null) return live;
        Integer roll = POP.get(villageId);
        if (roll == null || live > roll) {
            if (live > 0) POP.put(villageId, live);
            return live;
        }
        return Math.max(live, roll);
    }

    /** Everybody who is actually here to be given a job right now. */
    public static int loadedCount(@Nullable UUID villageId) {
        // Counted, not listed: asked many times a second (every board, every folk's mood), and folkOf's list was made
        // only to be measured.
        return villageId == null ? 0 : AssistantEntity.countFor(villageId);
    }

    /**
     * The trade this settlement most needs the next pair of hands to take up.
     * Whichever trade is furthest below its share of the village gets the
     * newcomer — so ten folk settle into farmers first and most, then miners,
     * woodcutters, a smelter, a fisher and a hunter without anyone being told,
     * and a village that loses its smelter replaces it with the next one to
     * look for work.
     */
    public static AssistantEntity.StationTask needed(@Nullable UUID villageId) {
        List<AssistantEntity> folk = folkOf(villageId);
        Map<AssistantEntity.StationTask, Integer> have =
            new EnumMap<>(AssistantEntity.StationTask.class);
        for (AssistantEntity a : folk) {
            if (a.stationTask() != AssistantEntity.StationTask.NONE) {
                have.merge(a.stationTask(), 1, Integer::sum);
            }
        }
        // Count the newcomer itself, so the very first folk in an empty village
        // works out its share against a village of one and takes the farm —
        // and count against the ROLL, not the room: a newborn in a town of a
        // hundred with thirty loaded must not size its village at thirty.
        int total = Math.max(1, Math.max(folk.size(), headcount(villageId)));
        Age at = villageId == null ? Age.WOOD : ageOf(villageId);
        double fit = fit(villageId, total, hands(folk, total), at);
        AssistantEntity.StationTask best = AssistantEntity.StationTask.FARM;
        double bestDeficit = -Double.MAX_VALUE;
        int bestWeight = 0;
        for (Slot slot : SLOTS) {
            if (!wantedHere(slot, villageId, total, at)) continue;      // too small (or too young) to want one yet
            if (!craftReady(villageId, slot.trade())) continue;   // a smith with no smithy has nothing to work at
            if (slot.trade() == AssistantEntity.StationTask.BANK) continue;   // the banker is appointed (Bank.appoint)
            if (slot.trade() == AssistantEntity.StationTask.CAVE) continue;   // [caves] the team is chosen (CaveDwellers.appoint)
            if (slot.trade() == AssistantEntity.StationTask.FIREWORKS) continue;   // [fireworks] the maker is chosen (FireworksMaker.appoint)
            if (slot.trade() == AssistantEntity.StationTask.CARTOGRAPHER) continue;   // [cartographer] appointed (Cartographers.appoint)
            if (slot.trade() == AssistantEntity.StationTask.DIVER) continue;          // [diver] appointed (Divers.appoint)
            if (slot.trade() == AssistantEntity.StationTask.NETHER) continue;   // [nether] the runners are picked (NetherRunners.appoint)
            if (slot.trade() == AssistantEntity.StationTask.REDSTONE) continue;   // [redstone] the engineer is chosen (Engineers.appoint)
            if (slot.trade() == AssistantEntity.StationTask.HEAL) continue;       // [roles-a] the healer is chosen (Healers.appoint)
            double target = target(villageId, slot, total) * fit;
            double deficit = target - have.getOrDefault(slot.trade(), 0);
            // The first hand of a craft the village has grown into comes before one more of a trade
            // it already has plenty of: a craft is a few hands at most (CraftScale), and its
            // share never outweighed the farms' and the mines', which grow with every newcomer.
            if (slot.trade().isCraft() && have.getOrDefault(slot.trade(), 0) == 0) deficit += 2.0;
            // Ties break toward the trade the village wants most of, which
            // keeps a young settlement growing food before it grows anything
            // else.
            if (deficit > bestDeficit || (deficit == bestDeficit && slot.weight() > bestWeight)) {
                bestDeficit = deficit;
                bestWeight = slot.weight();
                best = slot.trade();
            }
        }
        return best;
    }

    /** [homes79] The fewest hands at the axes, and in the pits, while the homes wait: one in seven folk, and one in twelve. */
    static int axesForHomes(int folk) { return Math.max(2, folk / 7); }
    static int picksForHomes(int folk) { return Math.max(1, folk / 12); }
    /** [stone91] As many in the pits as at the axes while the stores are out of stone and the larder is full. */
    static int picksWanted(UUID villageId, int folk) { return STONE_SHORT.contains(villageId) ? axesForHomes(folk) : picksForHomes(folk); }

    /**
     * [homes79] What the homes are short of hands for, before any other trade is filled, or null. A trade with nobody at it was
     * always filled first: a town of thirty, twenty-three of them in tents and its stores bare of logs and stone, took on a
     * tailor, a beekeeper and a ferryman, with one woodcutter and one miner to its name.
     */
    @Nullable
    private static AssistantEntity.StationTask handsForHomes(@Nullable UUID villageId, int total, Map<AssistantEntity.StationTask, Integer> have) {
        if (villageId == null || total < 12 || !homesFirst(villageId)) return null;
        if (timberForHomes(villageId) && have.getOrDefault(AssistantEntity.StationTask.WOOD, 0) < axesForHomes(total)) return AssistantEntity.StationTask.WOOD;
        if (have.getOrDefault(AssistantEntity.StationTask.MINE, 0) < picksWanted(villageId, total)
            && craftReady(villageId, AssistantEntity.StationTask.MINE)) return AssistantEntity.StationTask.MINE;
        return null;
    }

    /**
     * A trade this settlement has NOBODY left doing and is big enough to want.
     * The one case worth asking a working hand to change trade over: a village
     * whose only smelter died has a cold forge for ever otherwise, because the
     * ten who founded the place are the ten it has.
     */
    @Nullable
    public static AssistantEntity.StationTask vacancy(@Nullable UUID villageId) {
        List<AssistantEntity> folk = folkOf(villageId);
        int total = folk.size();
        if (total <= 1) return null;                 // one pair of hands is not a shortage
        Map<AssistantEntity.StationTask, Integer> have =
            new EnumMap<>(AssistantEntity.StationTask.class);
        for (AssistantEntity a : folk) {
            if (a.stationTask() != AssistantEntity.StationTask.NONE) {
                have.merge(a.stationTask(), 1, Integer::sum);
            }
        }
        AssistantEntity.StationTask homes = handsForHomes(villageId, total, have);
        if (homes != null) return homes;
        Age at = villageId == null ? Age.WOOD : ageOf(villageId);
        for (Slot slot : SLOTS) {
            if (!wantedHere(slot, villageId, total, at)) continue;   // too small (or too young) to want one yet
            if (slot.age() != Age.WOOD) continue;    // crafts below, once the trades have their hands
            if (slot.trade() == AssistantEntity.StationTask.DIVER) continue;          // [diver] appointed (Divers.appoint)
            if (!craftReady(villageId, slot.trade())) continue;   // nowhere to work at it yet
            if (have.getOrDefault(slot.trade(), 0) == 0) return slot.trade();
        }
        // The watch down to a handful: in the long game the guards fell one by one (old age, the
        // night's fights) from fourteen to one in a village of eighty, and nobody new took it up.
        double fit = fit(villageId, total, hands(folk, total), at);
        for (Slot slot : SLOTS) {
            if (slot.trade() != AssistantEntity.StationTask.GUARD || !wantedHere(slot, villageId, total, at)) continue;
            double want = target(villageId, slot, total);
            if (want >= 2.0 && have.getOrDefault(slot.trade(), 0) < Math.max(2.0, want * fit)) return slot.trade();
        }
        // A craft the village has grown into and has the building for, with nobody at it: a hand
        // from a trade with more than its share takes it up. Crafts were only ever taken by
        // newcomers, and newcomers always found the fields or the mines shorter — a village of
        // eighty had no beekeeper and no brewer in fifty days, and its first cook came at day 35.
        for (Slot slot : SLOTS) {
            if (slot.age() == Age.WOOD || !wantedHere(slot, villageId, total, at)) continue;
            if (slot.trade() == AssistantEntity.StationTask.BANK) continue;   // the banker is appointed (Bank.appoint)
            if (slot.trade() == AssistantEntity.StationTask.CAVE) continue;   // [caves] the team is chosen (CaveDwellers.appoint)
            if (slot.trade() == AssistantEntity.StationTask.FIREWORKS) continue;   // [fireworks] the maker is chosen (FireworksMaker.appoint)
            if (slot.trade() == AssistantEntity.StationTask.CARTOGRAPHER) continue;   // [cartographer] appointed (Cartographers.appoint)
            if (slot.trade() == AssistantEntity.StationTask.DIVER) continue;          // [diver] appointed (Divers.appoint)
            if (slot.trade() == AssistantEntity.StationTask.NETHER) continue;   // [nether] the runners are picked (NetherRunners.appoint)
            if (slot.trade() == AssistantEntity.StationTask.REDSTONE) continue;   // [redstone] the engineer is chosen (Engineers.appoint)
            if (slot.trade() == AssistantEntity.StationTask.HEAL) continue;       // [roles-a] the healer is chosen (Healers.appoint)
            if (have.getOrDefault(slot.trade(), 0) > 0) continue;
            if (craftReady(villageId, slot.trade())) return slot.trade();
        }
        // A trade well short while others have hands to spare — the farms cut back over a full
        // larder (weighGluts), the mines short of hands for the iron. Only a hand and a half
        // short, and only ever from a trade over its own share (changedTrade asks overStaffed),
        // so nobody is shuffled back and forth.
        AssistantEntity.StationTask most = null;
        double worst = 1.5;
        for (Slot slot : SLOTS) {
            if (!wantedHere(slot, villageId, total, at) || slot.trade().isCraft() || slot.trade() == AssistantEntity.StationTask.GUARD) continue;
            if (slot.trade() == AssistantEntity.StationTask.CAVE) continue;   // [caves] the team is chosen (CaveDwellers.appoint)
            if (slot.trade() == AssistantEntity.StationTask.CARTOGRAPHER) continue;   // [cartographer] appointed (Cartographers.appoint)
            if (slot.trade() == AssistantEntity.StationTask.DIVER) continue;          // [diver] appointed (Divers.appoint)
            if (slot.trade() == AssistantEntity.StationTask.NETHER) continue;   // [nether] the runners are picked (NetherRunners.appoint)
            if (slot.trade() == AssistantEntity.StationTask.REDSTONE) continue;   // [redstone] the engineer is chosen (Engineers.appoint)
            if (slot.trade() == AssistantEntity.StationTask.HEAL) continue;       // [roles-a] the healer is chosen (Healers.appoint)
            if (!craftReady(villageId, slot.trade())) continue;
            double short_ = target(villageId, slot, total) * fit - have.getOrDefault(slot.trade(), 0);
            if (short_ > worst) { worst = short_; most = slot.trade(); }
        }
        return most;
    }

    /**
     * Every trade well short of hands (a hand and a half under its share, as vacancy's last look
     * reckons it), the shortest first: where a hand from a trade over its share goes when the
     * shortest has no ground to be had. Vacancy names only the one, and a village of a hundred whose
     * shortest was the fishers, with no water within reach of the town, moved nobody anywhere — not
     * to the couriers four hands short, nor the pen — while its woodcutters stood idle by the score.
     */
    public static List<AssistantEntity.StationTask> shortOfHands(@Nullable UUID villageId) {
        List<AssistantEntity> folk = folkOf(villageId);
        int total = folk.size();
        List<AssistantEntity.StationTask> out = new ArrayList<>();
        if (total <= 1) return out;
        Map<AssistantEntity.StationTask, Integer> have = new EnumMap<>(AssistantEntity.StationTask.class);
        for (AssistantEntity a : folk) {
            if (a.stationTask() != AssistantEntity.StationTask.NONE) have.merge(a.stationTask(), 1, Integer::sum);
        }
        Age at = villageId == null ? Age.WOOD : ageOf(villageId);
        double fit = fit(villageId, total, hands(folk, total), at);
        Map<AssistantEntity.StationTask, Double> by = new EnumMap<>(AssistantEntity.StationTask.class);
        for (Slot slot : SLOTS) {
            if (!wantedHere(slot, villageId, total, at) || slot.trade().isCraft() || slot.trade() == AssistantEntity.StationTask.GUARD) continue;
            if (slot.trade() == AssistantEntity.StationTask.CAVE) continue;   // [caves] the team is chosen (CaveDwellers.appoint)
            if (slot.trade() == AssistantEntity.StationTask.CARTOGRAPHER) continue;   // [cartographer] appointed (Cartographers.appoint)
            if (slot.trade() == AssistantEntity.StationTask.DIVER) continue;          // [diver] appointed (Divers.appoint)
            if (slot.trade() == AssistantEntity.StationTask.NETHER) continue;   // [nether] the runners are picked (NetherRunners.appoint)
            if (slot.trade() == AssistantEntity.StationTask.REDSTONE) continue;   // [redstone] the engineer is chosen (Engineers.appoint)
            if (slot.trade() == AssistantEntity.StationTask.HEAL) continue;       // [roles-a] the healer is chosen (Healers.appoint)
            if (!craftReady(villageId, slot.trade())) continue;
            double short_ = target(villageId, slot, total) * fit - have.getOrDefault(slot.trade(), 0);
            if (short_ > 1.5) { by.put(slot.trade(), short_); out.add(slot.trade()); }
        }
        out.sort((a, b) -> Double.compare(by.get(b), by.get(a)));
        return out;
    }

    /**
     * What every trade's share is scaled by so that the shares add up to the hands the village
     * has. Each trade's weight is reckoned against a village of ten, and once a village has grown
     * into the later trades they add up to more than it has — half as many again at thirty — and
     * its children count toward its size but work at nothing. Then every trade read as short and
     * none as over: nobody could ever move to the watch or a craft, every child that grew up
     * went to its parent's fields or mine, and a village of thirty had one guard and no tailor.
     */
    static double fit(@Nullable UUID villageId, int total, int hands, Age at) {
        double sum = 0;
        for (Slot slot : SLOTS) {
            if (wantedHere(slot, villageId, total, at) && craftReady(villageId, slot.trade())) sum += target(villageId, slot, total);
        }
        return sum <= hands || sum <= 0 ? 1.0 : hands / sum;
    }

    /** The hands a village of this size has to work: everybody but the children. */
    static int hands(List<AssistantEntity> folk, int total) {
        int children = 0;
        for (AssistantEntity a : folk) if (a.isBaby()) children++;
        return Math.max(1, total - children);
    }

    /**
     * Has the trade somewhere to work yet? No shopkeeper before there is a shop, no cook
     * before the café, no brewer before the brewery, no smith before the smithy; no
     * storekeeper and no carrier before there is a storehouse to keep and carry to. (The
     * fields, the woods, the mines, the forge, the pasture, the pond and the hives a hand
     * makes for itself, so those want nothing built first.)
     */
    static boolean craftReady(@Nullable UUID villageId, AssistantEntity.StationTask trade) {
        // [sf] A fisher needs water it can get a line into and walk to. Where its fishers found none within reach
        // of the town, the village wants none for a few days: the mountain town kept one fisher on "0 fish" for
        // good, and every newcomer it sent to the trade looked for the water that was not there.
        if (trade == AssistantEntity.StationTask.FISH) return !dryForFishers(villageId);
        if (trade == AssistantEntity.StationTask.CAVE) return CaveDwellers.ready(villageId);   // [caves] a few miners and a watch first
        if (trade == AssistantEntity.StationTask.NETHER) return NetherRunners.ready(villageId);   // [nether] the gateway lit, and veterans to send
        if (trade == AssistantEntity.StationTask.FERRY) return Ferries.wanted(villageId);      // [transport] while the ferry runs
        if (trade == AssistantEntity.StationTask.FLETCHER) return Fletchers.wanted(villageId); // [fletcher] a watch with bows, or the range
        if (trade == AssistantEntity.StationTask.GOLEMS) return Golems.wanted(villageId);      // [golems] the raids, or sixty folk
        if (trade == AssistantEntity.StationTask.FIREWORKS) return FireworksMaker.ready(villageId);   // [fireworks] opened, and its hut up
        if (trade == AssistantEntity.StationTask.CARTOGRAPHER) return Cartographers.ready(villageId);   // [cartographer] its map room stands
        if (trade == AssistantEntity.StationTask.EMERALD) return EmeraldTrader.wanted(villageId);   // [emerald] villagers to trade with, goods to spare
        if (trade == AssistantEntity.StationTask.DIVER) return Divers.ready(villageId);        // [diver] water near enough to dive in
        if (trade == AssistantEntity.StationTask.REDSTONE) return Engineers.ready(villageId);  // [redstone] redstone and quartz in the stores
        if (trade == AssistantEntity.StationTask.HEAL) return Healers.ready(villageId);        // [roles-a] the infirmary standing
        if (trade == AssistantEntity.StationTask.ENCHANT) return CraftScale.enchanterReady(villageId);   // [roles-b] its tower, or the library
        if (trade == AssistantEntity.StationTask.STORE || trade == AssistantEntity.StationTask.HAUL) {
            return villageId != null && (Storehouses.stands(villageId) || hasBuilt(villageId, "storage")
                || builtAt(villageId, "storage") != null);
        }
        if (!trade.isCraft() || trade == AssistantEntity.StationTask.BEEKEEP) return true;
        if (WatchKit.beforeItsBuilding(villageId, trade)) return true;     // [guard-kit] the watch's makers, before their buildings
        // [cooks440] A cook wants a kitchen, and a café is not the only one: a city with a tavern and a bakery and no café yet laid off
        // each cook its tavern took on, morning after morning ("there is no café to work at any more"), and baked no bread of its wheat.
        if (trade == AssistantEntity.StationTask.COOK) return Hospitality.kitchenStands(villageId);
        if (trade == AssistantEntity.StationTask.SHOP && villageId != null && hasBuilt(villageId, Store.STRUCTURE)) return true;
        String building = VillageFolkEntity.buildingFor(trade);
        return building == null || (villageId != null && (hasBuilt(villageId, building) || builtAt(villageId, building) != null));
    }

    /** [sf] How long a village wants no fisher after its fishers found no water within reach of the town. */
    public static final long NO_WATER_FOR = 3 * 24000L;
    /** [sf] When each village's fishers last found no water within reach (game time); kept in the ledger too. */
    private static final Map<UUID, Long> NO_WATER = new ConcurrentHashMap<>();

    /** [sf] No open water the town can walk to, as its fisher found (VillageFolkEntity.newWaters): no fisher wanted for now. */
    public static void noWaterForFishers(@Nullable UUID villageId, long gameTime) {
        if (villageId == null) return;
        if (gameTime > CLOCK) CLOCK = gameTime;
        NO_WATER.put(villageId, gameTime);
        com.jrpetty.mcassistant.village.Ledger.note(villageId, "fish.dry", Long.toString(gameTime));
    }

    /** [hot] How many of the village's hands at this trade have ground of their own to work. */
    static int placed(UUID villageId, AssistantEntity.StationTask trade) {
        int n = 0;
        for (AssistantEntity a : folkOf(villageId)) if (a.stationTask() == trade && !a.isBaby() && a.workZone() != null) n++;
        return n;
    }

    /** [sf] Has the village found no water for a fisher in the last few days? */
    public static boolean dryForFishers(@Nullable UUID villageId) {
        if (villageId == null) return false;
        Long at = NO_WATER.get(villageId);
        if (at == null) {
            String kept = com.jrpetty.mcassistant.village.Ledger.note(villageId, "fish.dry");
            try {
                at = kept == null || kept.isEmpty() ? Long.MIN_VALUE : Long.parseLong(kept);
            } catch (NumberFormatException e) {
                at = Long.MIN_VALUE;
            }
            NO_WATER.put(villageId, at);
        }
        if (at == Long.MIN_VALUE) return false;
        long since = CLOCK - at;
        return since >= 0 && since < NO_WATER_FOR;
    }

    /** Is this village big enough (and far enough on) to want this trade at all? */
    public static boolean wants(@Nullable UUID villageId, AssistantEntity.StationTask trade) {
        // [scale] The headcount is never below the folk loaded (it is the higher of them and the roll): the list of
        // them was made only to be measured, and this is asked for every trade of every share a folk reckons.
        int total = Math.max(1, headcount(villageId));
        Age at = villageId == null ? Age.WOOD : ageOf(villageId);
        for (Slot slot : SLOTS) if (slot.trade() == trade) return wantedHere(slot, villageId, total, at);
        return false;
    }

    /** A trade's share of a village this size, as the elder's order shapes it (Orders): the order's
     *  trades a little more, every other a little less. */
    /**
     * Does a village this size, in this age, want the trade? Sooner than anywhere else if its land
     * lives by it (Homeland): a coast town fishes from its first days.
     */
    static boolean wantedHere(Slot slot, @Nullable UUID villageId, int total, Age at) {
        // [cartographer] A Stone Age town with scouts out wants its maps drawn before it is thirty (Cartographers.wanted).
        if (slot.trade() == AssistantEntity.StationTask.CARTOGRAPHER) return Cartographers.wanted(villageId);
        if (slot.wanted(total, at)) return true;
        int sooner = Homeland.sooner(villageId, slot.trade());
        return sooner > 0 && total >= sooner && at.ordinal() >= slot.age().ordinal();
    }

    /**
     * [timber78] A new town of five or more with its storehouse or its shelter still to go up: its hands go to the trees first,
     * as any party's do on its first day. Its larder (empty: there are no stores yet) used to call them to the fields instead,
     * and an awake town of thirty stood four days with fifteen farmers, two woodcutters, seven logs and nothing built, waiting
     * for wheat that had days to grow. Not once more than a quarter of its grown folk have nothing left to eat on them, and never
     * past the Wood Age. (Not the leader's word for it: with no stores yet the books call a famine on the first morning.)
     */
    static boolean settingUp(@Nullable UUID villageId) {
        if (villageId == null || !Settlers.live() || ageOf(villageId) != Age.WOOD || headcount(villageId) < 5) return false;
        if (built(villageId, "storage") >= 1 && built(villageId, "shelter") + built(villageId, "house") >= 1) return false;
        return !outOfBread(villageId);
    }

    /** [timber78] Each town's last look at its folk's own food: when, and whether they are out of it (1). */
    private static final Map<UUID, long[]> BREAD = new ConcurrentHashMap<>();

    /** [timber78] Do more than a quarter of the grown folk here carry nothing to eat? Looked at every ten seconds. */
    private static boolean outOfBread(UUID villageId) {
        List<AssistantEntity> folk = folkOf(villageId);
        if (folk.isEmpty()) return false;
        long now = folk.get(0).level().getGameTime();
        long[] last = BREAD.get(villageId);
        if (last == null || now - last[0] >= 200L || now < last[0]) {
            int grown = 0, out = 0;
            for (AssistantEntity a : folk) {
                if (a.isBaby()) continue;
                grown++;
                if (a.countFood() == 0) out++;
            }
            BREAD.put(villageId, last = new long[]{ now, out * 4 > grown ? 1 : 0 });
        }
        return last[1] == 1;
    }

    static double target(@Nullable UUID villageId, Slot slot, int total) {
        int boost = Orders.boost(villageId, slot.trade());
        // The land leans the village to the trades it lives by (Homeland): more fishers on the
        // coast, more woodcutters and hunters in the forest, more miners in the hills.
        boolean start = settingUp(villageId);                            // [timber78] the first roofs still to go up
        double glut = glut(villageId, slot.trade());
        if (start && slot.trade() == AssistantEntity.StationTask.WOOD) glut = Math.max(glut, 3.0);
        if (start && slot.trade() == AssistantEntity.StationTask.FARM) glut *= 0.6;
        double t = (slot.weight() + boost) * total / (double) VILLAGE_SIZE * Orders.scale(villageId)
            * glut * Homeland.lean(villageId, slot.trade());
        if (slot.trade() == AssistantEntity.StationTask.CAVE) t = CaveDwellers.team(total);   // [caves] two, three at sixty, four at a hundred
        if (slot.trade() == AssistantEntity.StationTask.NETHER) t = NetherRunners.team(total);   // [nether] one, two at sixty, three at a hundred
        if (slot.trade() == AssistantEntity.StationTask.FERRY) t = Ferries.wanted(villageId) ? 1.0 : 0.0;  // [transport] one ferryman
        if (slot.trade() == AssistantEntity.StationTask.FLETCHER) t = Fletchers.wanted(villageId) ? Fletchers.hands(villageId) : 0.0;   // [fletcher]
        if (slot.trade() == AssistantEntity.StationTask.GOLEMS) t = Golems.wanted(villageId) ? 1.0 : 0.0;   // [golems] one keeper
        if (slot.trade() == AssistantEntity.StationTask.FIREWORKS) t = FireworksMaker.ready(villageId) ? 1.0 : 0.0;   // [fireworks] one maker
        if (slot.trade() == AssistantEntity.StationTask.CARTOGRAPHER) t = Cartographers.ready(villageId) ? 1.0 : 0.0;   // [cartographer] one
        if (slot.trade() == AssistantEntity.StationTask.EMERALD) t = EmeraldTrader.traders(villageId);     // [emerald] one, two with several villages
        if (slot.trade() == AssistantEntity.StationTask.DIVER) t = Divers.team(villageId);      // [diver] one, two at fifty
        if (slot.trade() == AssistantEntity.StationTask.REDSTONE) t = Engineers.wanted(villageId);          // [redstone] one, two at a hundred
        if (slot.trade() == AssistantEntity.StationTask.HEAL) t = Healers.wanted(villageId);                // [roles-a] one to every forty
        // A courier for every five workers out on plots of their own (their production chests).
        if (slot.trade() == AssistantEntity.StationTask.HAUL && villageId != null) {
            int producers = 0;
            for (AssistantEntity a : folkOf(villageId)) if (VillageFolkEntity.producer(a.stationTask())) producers++;
            t = Couriers.wanted(villageId, producers) < Math.ceil(producers / 5.0) ? Couriers.wanted(villageId, producers) : Math.max(t, Math.ceil(producers / 5.0));   // [carry106]
        }
        // And the street sweeper (Sweepers): one of the couriers takes up the broom in a town of sixteen with a
        // storehouse, one more for every sixteen after, so a hand more for each, and the runs not left short.
        if (slot.trade() == AssistantEntity.StationTask.HAUL && villageId != null) t += Sweepers.wanted(villageId);
        // A hungry village wants its food-makers: half as many farmers and fishers again while
        // the larder is low. It is fed by its own fields and waters, and nothing else.
        // And the leader, reading its books, wants more again in a famine (Leader.foodFactor).
        double leader = start && slot.trade() == AssistantEntity.StationTask.FARM ? 1.0 : Leader.foodFactor(villageId, slot.trade());
        if ((slot.trade() == AssistantEntity.StationTask.FARM || slot.trade() == AssistantEntity.StationTask.FISH)
                && villageId != null && Market.hungry(villageId)
                && !(start && slot.trade() == AssistantEntity.StationTask.FARM)) leader = Math.max(leader, 1.5);   // [timber78] its settlers eat what they brought
        t *= leader;
        // [econ-trade] A standing trade deal leans the shares (TradeDeals.lean): fewer farmers where the bread comes in
        // reliably from a partner, more miners where stone is promised to one; back at once if the deliveries stop.
        t *= TradeDeals.lean(villageId, slot.trade());
        t *= MarketLean.lean(villageId, slot.trade());     // [market] production follows prices: dear goods want hands
        t *= Collective.shareLean(villageId, slot.trade());   // [eras] a collective's plan: hands to the lines behind their targets
        t = t * SupplyLean.lean(villageId, slot.trade()) + SupplyLean.extra(villageId, slot.trade());   // [econ32] the supply chains' shortfalls
        // [hot] No more fishers than have found water, and two to look for more: a hungry town kept on taking them till seventeen had none.
        if (slot.trade() == AssistantEntity.StationTask.FISH && villageId != null) t = Math.min(t, placed(villageId, slot.trade()) + 2);
        // [woods2] Nor, in a town of sixty and more, more woodcutters than have a wood, and three to look for one or plant one.
        // [gang112] But while its homes wait on logs, one in ten more: they need no wood of their own to go round the odd trees (LoneTrees).
        if (slot.trade() == AssistantEntity.StationTask.WOOD && villageId != null && total >= 60) t = Math.min(t, placed(villageId, slot.trade()) + 3 + (timberForHomes(villageId) ? total / 10 : 0));
        // [fleet] A town with a fishing fleet wants a fisher for every one of its boats (Fleet).
        if (slot.trade() == AssistantEntity.StationTask.FISH) t = Math.max(t, Fleet.handsWanted(villageId));
        // Houses waiting on beds want the wool: twice the ranchers (their sheep) till they are made up.
        if (slot.trade() == AssistantEntity.StationTask.RANCH && villageId != null && Market.bedsShort(villageId) >= 6) t *= 2.0;
        if (slot.trade() == AssistantEntity.StationTask.RANCH) t = Math.min(t, Drover.room(villageId));      // [work97] no more than there are herds for
        // [economy] The watch grows with the town, and by half again when monsters have been killing its folk (Mishap.watch).
        if (slot.trade() == AssistantEntity.StationTask.GUARD) t = Mishap.watch(villageId, t, total, CLOCK);
        // [identity] The town's character, laws and history lean the shares: a martial town's watch, a reserved hunt (Ethos).
        double ways = Ethos.extraHands(villageId, slot.trade());
        t = t * Ethos.shareLean(villageId, slot.trade()) + ways;
        int max = slot.max() == Integer.MAX_VALUE ? Integer.MAX_VALUE
            : CraftScale.most(villageId, slot.trade(), total, slot.max())       // [roles-b] the crafts grow with the town
                + Math.max(0, boost) + Homeland.extraMost(villageId, slot.trade()) + (int) Math.ceil(ways);
        // [econ32d] While the age waits on the mine, a fifth of the town at it (MineHands.share): never spare for another trade.
        if (slot.trade() == AssistantEntity.StationTask.MINE) {
            t = Math.min(t, MineLevels.room(villageId));                    // [mine96] seventy sent to a mine with room for a score: the rest stood about it
            double kept = Math.min(MineHands.share(villageId, total), MineLevels.room(villageId));
            if (kept > t) { t = kept; max = Math.max(max, (int) Math.ceil(kept)); }
        }
        if (slot.trade() == AssistantEntity.StationTask.SMELT && villageId != null)
            t = Math.min(t, Smelteries.room(villageId, CLOCK / 24000L));       // [open98] no more than there is smelting for
        // And the shop's hands at its bench (Workshop): the shop's share is its keeper and the hands it wants.
        double hands = slot.trade() == AssistantEntity.StationTask.SHOP && villageId != null
            ? Workshop.handsWanted(villageId) + ShopRoles.staffWanted(villageId)        // [econ-store] and its assistants and stock keeper
            : slot.trade() == AssistantEntity.StationTask.COOK ? Hospitality.staffWanted(villageId) : 0;   // [dining] the kitchens' and dining rooms' jobs
        // [war-prep] On a war footing the watch's share rises to meet the enemy, out of the trades a town can spare (WarFooting).
        // [perks] The Standing Army and a Guardian in office a guard more, the Militia one fewer (Perks.share).
        return WarFooting.share(villageId, slot.trade(), Perks.share(villageId, slot.trade(), Math.max(0.0, Math.min(max + hands, t + hands))));
    }

    /** How many hands a trade has over (positive) or under (negative) its share, as the order has
     *  it; a trade the village has no use for yet counts as having none to spare and none short. */
    public static double share(@Nullable UUID villageId, AssistantEntity.StationTask trade) {
        List<AssistantEntity> folk = folkOf(villageId);
        int total = Math.max(1, Math.max(folk.size(), headcount(villageId)));
        Age at = villageId == null ? Age.WOOD : ageOf(villageId);
        int have = 0;
        for (AssistantEntity a : folk) if (a.stationTask() == trade) have++;
        if (trade == AssistantEntity.StationTask.CAVE) return have - CaveDwellers.wanted(villageId);   // [caves] the team, whole
        if (trade == AssistantEntity.StationTask.NETHER) return have - NetherRunners.wanted(villageId);   // [nether] the team, whole
        if (trade == AssistantEntity.StationTask.REDSTONE) return have - Engineers.wanted(villageId);  // [redstone] the engineers, whole
        if (trade == AssistantEntity.StationTask.HEAL) return have - Healers.wanted(villageId);        // [roles-a] the healers, whole
        for (Slot slot : SLOTS) {
            if (slot.trade() != trade) continue;
            if (!wantedHere(slot, villageId, total, at) || !craftReady(villageId, trade)) return 0.0;
            return have - target(villageId, slot, total) * fit(villageId, total, hands(folk, total), at);
        }
        return 0.0;
    }

    /**
     * Is this trade carrying more hands than the village's shape calls for?
     * The guard on re-badging: a village must never strip a trade that is
     * merely busy to staff one that is empty.
     */
    public static boolean overStaffed(@Nullable UUID villageId, AssistantEntity.StationTask trade) {
        if (trade == AssistantEntity.StationTask.NONE) return true;
        // A trade with nowhere to work at it (a shopkeeper with no shop) has nobody it needs.
        if (!craftReady(villageId, trade)) return true;
        List<AssistantEntity> folk = folkOf(villageId);
        int total = folk.size();
        if (total <= 0) return false;
        int have = 0;
        for (AssistantEntity a : folk) if (a.stationTask() == trade) have++;
        if (trade == AssistantEntity.StationTask.CAVE) return have > CaveDwellers.wanted(villageId);   // [caves] the team, whole
        if (trade == AssistantEntity.StationTask.NETHER) return have > NetherRunners.wanted(villageId);   // [nether] the team, whole
        if (trade == AssistantEntity.StationTask.REDSTONE) return have > Engineers.wanted(villageId);  // [redstone] the engineers, whole
        if (trade == AssistantEntity.StationTask.HEAL) return have > Healers.wanted(villageId);        // [roles-a] the healers, whole
        Age at = villageId == null ? Age.WOOD : ageOf(villageId);
        for (Slot slot : SLOTS) {
            if (slot.trade() != trade) continue;
            double target = target(villageId, slot, total) * fit(villageId, total, hands(folk, total), at);
            // One over the share, and never below one: the last farmer in a
            // village is not spare however the arithmetic reads.
            return have > Math.max(1, (int) Math.ceil(target));
        }
        return have > 0;      // a trade the shape does not ask for at all
    }

    /**
     * Who speaks for the settlement. Not an election — the longest-serving,
     * most experienced pair of hands is simply the one everybody defers to,
     * and it is recomputed from scratch whenever anybody asks, so a leader
     * that dies is replaced by the next-best that same moment. The leader
     * does no different work; it just keeps the plan and says it out loud.
     */
    @Nullable
    public static AssistantEntity leader(@Nullable UUID villageId) {
        AssistantEntity best = null;
        int bestXp = -1;
        for (AssistantEntity a : folkOf(villageId)) {
            int xp = a.lifetimeXp();
            if (xp > bestXp || (xp == bestXp && best != null && a.getId() < best.getId())) {
                bestXp = xp;
                best = a;
            }
        }
        return best;
    }

    // ======================= what the village is FOR ==========================
    // A settlement with no plan is ten people standing in a field. The plan is
    // a ladder of stages, each with plain requirements, and every hand with a
    // spare moment works on whichever requirement is not met yet. It is the
    // same mechanism that answers "why build a village?", "what should I do
    // when my own trade has nothing for me?" and "what is this place FOR?".

    /**
     * The ages of a settlement. Every one is named for the material that
     * defines it, because that is what actually changes: a village in the Wood
     * Age is felling and building in timber, a village in the Stone Age is
     * quarrying and walling itself in, and a village in the Iron Age is
     * running a forge. What they gather, what they build and what they arm
     * themselves with all follow from which age they are in.
     */
    public enum Age {
        WOOD("the Wood Age"),
        STONE("the Stone Age"),
        IRON("the Iron Age"),
        DIAMOND("the Diamond Age"),
        NETHER("the Nether Age");

        public final String label;
        Age(String label) { this.label = label; }

        Age next() {
            return this == NETHER ? NETHER : values()[ordinal() + 1];
        }
    }

    /** A thing the village still wants, and the kind of work that gets it. */
    public record Need(String what, Task task, int amount) {}

    public enum Task { FOOD, LOGS, STONE, COAL, IRON, DIAMOND, OBSIDIAN, BUILD, HANDS, NONE }

    private static final Map<UUID, Age> AGE = new ConcurrentHashMap<>();

    public static Age age(UUID villageId) {
        return AGE.getOrDefault(villageId, Age.WOOD);
    }

    /**
     * What the settlement still needs before it comes of age. Returns null
     * when this age's list is complete — at which point it advances, says so,
     * and a longer list appears.
     */
    /** The whole list, in order. Callers take the first one they can actually
     *  do something about — a building nobody has the timber for must never
     *  hide the timber-cutting behind it. */
    public static List<Need> needs(net.minecraft.server.level.ServerLevel level, UUID villageId) {
        List<Need> all = wantsFor(level, villageId);
        if (all.isEmpty()) advance(level, villageId, age(villageId));
        else aheadOfTheAge(level, villageId, all);
        weighGluts(level, villageId, all);
        return all;
    }

    /** [ahead80] The Diamond Age towns gathering for their gateway while their builders finish the age (aheadOfTheAge). */
    private static final java.util.Set<UUID> AHEAD = ConcurrentHashMap.newKeySet();

    /**
     * [ahead80] A Diamond Age town whose age waits on nothing but its builders (beds for its folk, a chapel still going up)
     * gets on meanwhile with what the Nether Age will ask of its stores: the obsidian and the rest of the diamonds. The age is
     * no easier to come by and the homes are built as before; but the miners had nothing to dig for till the last bed was made
     * up, and a town whose folk came in as fast as its houses went up never cut a block of obsidian. A younger town puts its
     * spare hands to its homes, as ever. Added after the age's own wants, so whoever takes the first of them takes the age's;
     * not on the age's own list (ageTrack), for the age does not wait on them.
     */
    private static void aheadOfTheAge(net.minecraft.server.level.ServerLevel level, UUID villageId, List<Need> all) {
        boolean ahead = age(villageId) == Age.DIAMOND;
        for (Need n : all) if (n.task() != Task.BUILD) { ahead = false; break; }
        if (!ahead) { AHEAD.remove(villageId); return; }
        AHEAD.add(villageId);
        for (AgeWant w : ageWants(level, villageId, Age.NETHER)) {
            if ((w.task() == Task.OBSIDIAN || w.task() == Task.DIAMOND) && !w.row().met()) all.add(w.need());
        }
    }

    /** [ahead80] Is the town gathering for its gateway: the Nether Age till it stands, or a Diamond Age town waiting only on its builders? */
    static boolean gatheringForTheGateway(UUID villageId) {
        if (hasBuilt(villageId, "gateway")) return false;
        Age at = age(villageId);
        return at == Age.NETHER || at == Age.DIAMOND && AHEAD.contains(villageId);
    }

    /** How much each trade's share is cut for what its stores are drowning in (1: not at all). */
    private static final Map<UUID, Map<AssistantEntity.StationTask, Double>> GLUT = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> GLUT_AT = new ConcurrentHashMap<>();

    /**
     * A trade whose stores are piled far past anything the village can use gets a smaller share,
     * and the hands go where they are wanted: the long game's village had twenty-three farmers on
     * 1,115 food and six miners on fourteen iron. Food over four larders halves the farms (over
     * two, three quarters); logs and stone likewise past their marks — but the mines are never cut
     * while the age is short of iron or diamonds, which come out of the same holes.
     */
    private static void weighGluts(net.minecraft.server.level.ServerLevel level, UUID villageId, List<Need> wants) {
        long now = level.getGameTime();
        if (now - GLUT_AT.getOrDefault(villageId, -100000L) < 1200L) return;
        GLUT_AT.put(villageId, now);
        Village v = get(villageId);
        if (v == null) return;
        bedsMadeUp(level, villageId);                                  // [wood416] its tents counted before it is asked whether homes come first
        int folk = Math.max(1, headcount(villageId));
        int radius = storesRadius(villageId);
        Map<AssistantEntity.StationTask, Double> cut = new java.util.EnumMap<>(AssistantEntity.StationTask.class);
        int food = stock(level, v.centre(), Task.FOOD, radius);
        food -= TradeDeals.spokenFor(villageId, Task.FOOD);              // [econ-trade] promised to a partner: no glut
        int larder = Math.max(64, larderForBirth(villageId));
        // [cooks440] And past four and twenty, a fifth: a city held a hundred thousand carrots and potatoes, and fifty-nine farmers.
        // [0.380.0] And past eight, a third: a town with ten thousand logs and fourteen thousand meals put by kept half of each at it.
        cut.put(AssistantEntity.StationTask.FARM, food > 24 * larder ? 0.2 : food > 8 * larder ? 0.35 : food > 4 * larder ? 0.5 : food > 2 * larder ? 0.75 : 1.0);
        int logs = stock(level, v.centre(), Task.LOGS, radius);
        logs -= TradeDeals.spokenFor(villageId, Task.LOGS);              // [econ-trade]
        int timber = com.jrpetty.mcassistant.village.VillageMath.timberMark(folk);   // [work97] no more with every folk of a city
        // [organic4] And the other way: a town with next to no timber put by (its first days, nothing in the stores but what its
        // own axes bring) sends more hands to the woods, as a survival party fells trees before anything else: every
        // table, tool, plank, chest and roof waits on logs.
        cut.put(AssistantEntity.StationTask.WOOD, logs > 8 * timber ? 0.3 : logs > 4 * timber ? 0.5 : logs > 2 * timber ? 0.75
            : logs < timber / 8 ? 2.0 : logs < timber / 4 ? 1.5 : 1.0);
        boolean deepShort = false;
        for (Need n : wants) if (n.task() == Task.IRON || n.task() == Task.DIAMOND || n.task() == Task.OBSIDIAN) deepShort = true;
        int stone = stock(level, v.centre(), Task.STONE, radius);
        stone -= TradeDeals.spokenFor(villageId, Task.STONE);            // [econ-trade]
        int stoneMark = Math.max(384, com.jrpetty.mcassistant.village.VillageMath.stoneWanted(folk));
        // [pits440] And past eight and sixteen marks of stone fewer still, as with the logs; a city drowning in it (a hundred and thirty
        // thousand, twenty-seven marks) keeps three in five of them even while its age waits on the mine: seventy-four were at it, one in four.
        double pits = stone > 16 * stoneMark ? 0.3 : stone > 8 * stoneMark ? 0.4 : stone > 4 * stoneMark ? 0.6 : 1.0;
        if (deepShort) pits = folk >= 120 && stone > 8 * stoneMark ? 0.6 : 1.0;
        cut.put(AssistantEntity.StationTask.MINE, TownWonders.underWay(villageId) ? 1.0 : pits);   // [culture-wonders] the wonder's stone
        // [soak6] The builders waiting on stone and timber: a home set aside for want of them, or grown folk with no bed, sends
        // hands to the woods and the pits (and, the larder full, a few from the fields). A real town of thirty on rolling
        // ground kept sixteen at its fields and three at its axes while its first house waited two days at "45 of 220".
        int unbedded = folk - housing(villageId);
        boolean waiting = false;
        for (String home : new String[]{ "storage", "shelter", "house", "storehouse" }) {
            if (setAsideNow(villageId, home) && "cannot afford it yet".equals(DEFER_WHY.getOrDefault(villageId, Map.of()).get(home))) waiting = true;
        }
        // [stone91] And a building its next age asks for, set aside the same way: a hall of four hundred and fifty blocks waited
        // from the fifth day to past the twelfth on stone that came in at eighty a day, four miners to two thousand meals put by.
        for (String own : AGE_BUILDINGS) {
            if (!waiting && setAsideNow(villageId, own) && "cannot afford it yet".equals(DEFER_WHY.getOrDefault(villageId, Map.of()).get(own))) waiting = true;
        }
        // Never while the larder is short: food first, as ever (a town's first night, everybody without a bed, is no call for axes).
        // Only for a home the builders have set aside for want of them: a town with no building under way (a harness's camp of
        // eight with nowhere yet to build) keeps its shares as they were.
        // [homes79] And the axes sooner than that, once homes come first and the leader's books call the larder steady: the birth
        // larder (what a family wants put by) was asked for before one hand more went to the woods.
        Leader.Plan plan = Leader.plan(villageId);
        boolean fed = plan == Leader.Plan.STEADY || plan == Leader.Plan.PLENTY;
        if (logs < timber && food < larder && fed && homesFirst(villageId) && !Market.hungry(villageId)) {
            cut.put(AssistantEntity.StationTask.WOOD, Math.max(2.5, cut.get(AssistantEntity.StationTask.WOOD)));
        }
        if (waiting && food >= larder && !Market.hungry(villageId)) {
            double more = 1.0 + Math.min(1.0, Math.max(unbedded, 6) / 8.0);
            if (logs <= 2 * timber) cut.put(AssistantEntity.StationTask.WOOD, Math.min(2.5, cut.get(AssistantEntity.StationTask.WOOD) * more));
            if (stone <= 2 * stoneMark) cut.put(AssistantEntity.StationTask.MINE, Math.min(2.0, cut.get(AssistantEntity.StationTask.MINE) * Math.min(1.6, more)));
            if (food > 3 * larder / 2 && cut.get(AssistantEntity.StationTask.FARM) >= 1.0) cut.put(AssistantEntity.StationTask.FARM, 0.85);
        }
        // [gang112] Homes first and no logs to raise them with, on two larders and more of food: fewer at the fields than that.
        if (logs < timber && food > 2 * larder && homesFirst(villageId) && !Market.hungry(villageId)) cut.put(AssistantEntity.StationTask.FARM, Math.min(0.55, cut.get(AssistantEntity.StationTask.FARM)));
        // [stone91] The pits as the woods are: next to no stone put by, past the Wood Age and with a full larder, half as many hands
        // again go to them, or twice as many.
        boolean stoneShort = age(villageId) != Age.WOOD && food >= 2 * larder && !Market.hungry(villageId) && stone < stoneMark / 4;
        if (stoneShort) {
            cut.put(AssistantEntity.StationTask.MINE, Math.max(stone < stoneMark / 8 ? 2.0 : 1.5, cut.get(AssistantEntity.StationTask.MINE)));
        }
        if (stoneShort) STONE_SHORT.add(villageId); else STONE_SHORT.remove(villageId);
        GLUT.put(villageId, cut);
        // [sets463] And a town of any size with a tenth of its folk in no house of their own, and not half its mark of logs, is short of them whatever is
        // set aside today: one of three hundred with seventy-five households waiting, and no logs at all some mornings, was not.
        boolean many = folk >= 60 && logs * 2 < timber && unbedded * 10 >= folk;
        if (logs < timber && (waiting || many || homesFirst(villageId))) TIMBER_SHORT.add(villageId); else TIMBER_SHORT.remove(villageId);   // [timber78]
        boolean ironShort = false;
        for (Need n : wants) if (n.task() == Task.IRON) ironShort = true;
        SupplyLean.weigh(level, villageId, ironShort);                     // [econ32] fuel and timber lean the shares
    }

    /** [raise466] Do its homes wait on stone: next to none put by, a full larder, and folk with no house yet? */
    static boolean stoneForHomes(UUID villageId) {
        return STONE_SHORT.contains(villageId) && homesFirst(villageId);
    }

    /** [raise466] The tests: short of stone, or not. */
    public static void stoneShortForTests(UUID villageId, boolean on) {
        if (on) STONE_SHORT.add(villageId); else STONE_SHORT.remove(villageId);
    }

    /** [stone91] Towns past the Wood Age with next to no stone put by and a full larder, at the same look. */
    private static final java.util.Set<UUID> STONE_SHORT = ConcurrentHashMap.newKeySet();

    /** [timber78] Towns whose homes wait on logs, at the last look at their stores (weighGluts). */
    private static final java.util.Set<UUID> TIMBER_SHORT = ConcurrentHashMap.newKeySet();

    /**
     * [timber78] Do this town's homes wait on logs? Then its woodcutters are kept at the woods: not called to the street lights,
     * the gazebo or a lute at the bench (TownJobs.choose), which took a fifth of an awake town's woodcutters' day.
     */
    public static boolean timberShort(@Nullable UUID villageId) {
        return villageId != null && (TIMBER_SHORT.contains(villageId) || settingUp(villageId));
    }

    /** [wood416] Has the town had its stores looked over since the server started? Till then nobody knows what it is short of. */
    static boolean storesLookedAt(@Nullable UUID villageId) {
        return villageId != null && GLUT_AT.containsKey(villageId);
    }

    /** [stone91] Tests: the hands the pits want for the homes now. */
    public static int picksWantedForTests(UUID villageId) { return picksWanted(villageId, headcount(villageId)); }

    /** [timber78] Tests: the town's homes waiting on logs, or not. */
    /** [homes79] Do the homes come first, and wait on logs? Then nothing that is only for show is made of the town's timber. */
    static boolean timberForHomes(@Nullable UUID villageId) {
        return villageId != null && TIMBER_SHORT.contains(villageId) && homesFirst(villageId);
    }

    public static void timberShortForTests(UUID villageId, boolean on) {
        GLUT_AT.putIfAbsent(villageId, -100000L);                      // [wood416] (its stores looked over: storesLookedAt)
        if (on) TIMBER_SHORT.add(villageId); else TIMBER_SHORT.remove(villageId);
    }

    /** [fix4] Tests: the shares' look at the stores taken again on the next ask (stores stocked after the town was founded). */
    public static void forgetGlutForTests(UUID villageId) {
        GLUT.remove(villageId);
        GLUT_AT.remove(villageId);
    }

    /** [harvest440] Tests: a trade's cut for a glut, as if the stores had just been looked over. */
    public static void glutForTests(net.minecraft.server.level.ServerLevel level, UUID villageId, AssistantEntity.StationTask trade, double cut) {
        GLUT_AT.put(villageId, level.getGameTime());
        GLUT.computeIfAbsent(villageId, k -> new java.util.EnumMap<>(AssistantEntity.StationTask.class)).put(trade, cut);
    }

    /** The cut a trade's share takes for a glut (Villages.weighGluts). */
    static double glut(@Nullable UUID villageId, AssistantEntity.StationTask trade) {
        Map<AssistantEntity.StationTask, Double> cut = villageId == null ? null : GLUT.get(villageId);
        return cut == null ? 1.0 : cut.getOrDefault(trade, 1.0);
    }

    private static List<Need> wantsFor(net.minecraft.server.level.ServerLevel level, UUID villageId) {
        List<Need> wants = new ArrayList<>();
        for (AgeWant w : ageWants(level, villageId)) if (!w.row().met()) wants.add(w.need());
        return wants;
    }

    /**
     * [ages7] One thing the age asks for before the next, met or not, and the kind of work that gets it: the row the screens
     * show (com.jrpetty.mcassistant.village.AgeTrack) and, while it is unmet, the Need the village works on.
     */
    public record AgeWant(com.jrpetty.mcassistant.village.AgeTrack.Row row, Task task) {
        /** The Need it is while unmet: the shortfall of a stock, one for anything to build. */
        public Need need() {
            return new Need(row.what(), task, task == Task.BUILD ? 1 : row.shortBy());
        }
    }

    /**
     * [ages7] Everything the age asks for before the next, met or not, in the age's own order: what wantsFor works from and
     * what advance waits on, and the one list the journal, the town's books and the board read (ageTrack). The unmet are
     * the village's needs (and past them what a Diamond Age town gathers ahead for its gateway: aheadOfTheAge).
     *
     * <p>Everything is worked out from the mouths and hands the place has (VillageMath), and the stock an age asks for is
     * sized to a village of up to AGE_FOLK: past that, a village growing faster than it gathers chased a mark that moved
     * away from it (a hamlet of forty-six, still in the Wood Age at day sixteen, wanted five hundred and twenty-eight logs
     * put by). The larder grows with the town past that at half the rate (VillageMath.ageFood).
     */
    public static List<AgeWant> ageWants(net.minecraft.server.level.ServerLevel level, UUID villageId) {
        return ageWants(level, villageId, age(villageId));
    }

    /** [ahead80] What this age asks of the town, whichever it is in. */
    private static List<AgeWant> ageWants(net.minecraft.server.level.ServerLevel level, UUID villageId, Age at) {
        Village v = get(villageId);
        List<AgeWant> out = new ArrayList<>();
        if (v == null) return out;
        int folk = headcount(villageId);
        int ageFolk = Math.min(folk, AGE_FOLK);
        int food = com.jrpetty.mcassistant.village.VillageMath.ageFood(folk);
        switch (at) {
            case WOOD -> {
                // Timber, a roof, and food coming in. Everything a place needs
                // before it can afford to think about stone.
                stockWant(out, level, v, "Food in the stores", "food in the stores", Task.FOOD, food);
                buildingWant(out, villageId, "storage", "Somewhere to store things", "somewhere to store things");
                stockWant(out, level, v, "Timber", "timber", Task.LOGS,
                    com.jrpetty.mcassistant.village.VillageMath.woodAgeTimber(folk, homesBuilt(villageId)));   // [ages7] less what stands in its homes
                buildingWant(out, villageId, "shelter", "A shelter", "a shelter");
                // [ages7] Houses, and a bed for everybody. It asked for room for everybody and three to spare (folk >= room - 2),
                // and a town drawing households faster than it builds never had it: every newcomer laid a bed in a tent and
                // took it, every child took a spare, and a real-ground town of two hundred and fifty with nine houses was still
                // in the Wood Age on its eighteenth day. Now: its first house standing (VillageMath.woodAgeHouses), and a
                // quarter of its folk with a bed ([beds78] VillageMath.bedsForAge: more with each age). A bed in a tent at
                // the edge is a bed (Settlers slows the road while too many sleep in tents).
                int houses = Math.min(homesBuilt(villageId), com.jrpetty.mcassistant.village.VillageMath.woodAgeHouses(folk));
                boolean houseUp = houses < com.jrpetty.mcassistant.village.VillageMath.woodAgeHouses(folk) && sitesOf(villageId).containsKey("house");
                out.add(new AgeWant(new com.jrpetty.mcassistant.village.AgeTrack.Row("Houses", "houses",
                    com.jrpetty.mcassistant.village.AgeTrack.Kind.COUNT, houses, com.jrpetty.mcassistant.village.VillageMath.woodAgeHouses(folk), folk,
                    houseUp ? "going up" : ""), Task.BUILD));
                bedsWant(out, villageId, at, folk);
                buildingWant(out, villageId, "well", "A well", "a well");
            }
            case STONE -> {
                // Quarry, wall, and a fire to work by.
                stockWant(out, level, v, "Stone", "stone", Task.STONE, com.jrpetty.mcassistant.village.VillageMath.stoneWanted(ageFolk));
                stockWant(out, level, v, "Coal", "coal", Task.COAL, com.jrpetty.mcassistant.village.VillageMath.coalWanted(ageFolk));
                // [ages7] The ring round the square, or the town's own castle wall round all of it, standing (CastleWall.stands).
                if (built(villageId, "fortify") < 1 && CastleWall.stands(villageId)) out.add(new AgeWant(new com.jrpetty.mcassistant.village.AgeTrack.Row(
                    "A wall round the square", "a wall round the square", com.jrpetty.mcassistant.village.AgeTrack.Kind.BUILDING, 1, 1, 0, "built"), Task.BUILD));
                else buildingWant(out, villageId, "fortify", "A wall round the square", "a wall round the square");
                // A growing town is always a few beds behind its births, and its houses are planned for them all the
                // same (projectsWantedInOrder). Asking for five beds to spare before the Iron Age held a town of sixty,
                // with its wall, smeltery and hall built and stone and coal enough, in the Stone Age from day 23 to
                // day 44 and on: every new house filled before the next one went up. The age waits on houses only
                // while fewer than two in five have a bed ([beds78] VillageMath.bedsForAge).
                bedsWant(out, villageId, at, folk);
                buildingWant(out, villageId, "smeltery", "A smeltery", "a smeltery");
                buildingWant(out, villageId, "hall", "A meeting hall", "a meeting hall");
                stockWant(out, level, v, "Food in the stores", "food in the stores", Task.FOOD, food);
            }
            case IRON -> {
                // Enough metal to put the watch in armour and a decent tool in
                // every hand — which is what "the Iron Age" is FOR, rather
                // than a round number somebody picked.
                // [econ32d] Sized to a town of AGE_FOLK, as the timber and the stone are: the watch of a town of twenty-four in
                // armour and the smith's stock (sixty-four bars at most). Sized to the whole town it climbed away from the
                // miners as the town grew (a Diamond Age town of fifty-five wanted 208, of sixty-two 234).
                stockWant(out, level, v, "Iron", "iron", Task.IRON, com.jrpetty.mcassistant.village.VillageMath.ironWanted(ageFolk));
                buildingWant(out, villageId, "workshop", "A workshop", "a workshop");
                buildingWant(out, villageId, "watchtower", "A watchtower", "a watchtower");
                buildingWant(out, villageId, "market", "A market", "a market");
                bedsWant(out, villageId, at, folk);                                  // [beds78]
                stockWant(out, level, v, "Food in the stores", "food in the stores", Task.FOOD, food);
            }
            case DIAMOND -> {
                // [ages7] Sized to a town of AGE_FOLK as the iron is: a pickaxe for each crew of a town of twenty-four (eight).
                stockWant(out, level, v, "Diamonds", "diamonds", Task.DIAMOND, com.jrpetty.mcassistant.village.VillageMath.diamondsWanted(ageFolk));
                // Twice the Iron Age's metal. It asked for armour for EVERYBODY (twenty-four
                // a head, nine hundred and sixty for a village of forty), which is a wall and
                // not a goal: the best real-terrain village held nine.
                stockWant(out, level, v, "Iron", "iron", Task.IRON, 2 * com.jrpetty.mcassistant.village.VillageMath.ironWanted(ageFolk));   // [econ32d] 128 bars at most
                buildingWant(out, villageId, "lighthouse", "A lighthouse", "a lighthouse");
                buildingWant(out, villageId, "chapel", "A chapel", "a chapel");
                bedsWant(out, villageId, at, folk);                                  // [beds78]
                stockWant(out, level, v, "Food in the stores", "food in the stores", Task.FOOD, food);
            }
            case NETHER -> {
                // The last thing a settlement builds for itself is a way out
                // of the world it started in...
                if (built(villageId, "gateway") < 1) {
                    stockWant(out, level, v, "Obsidian", "obsidian", Task.OBSIDIAN, com.jrpetty.mcassistant.village.VillageMath.obsidianWanted(folk));
                    stockWant(out, level, v, "Diamonds", "diamonds", Task.DIAMOND, 2 * com.jrpetty.mcassistant.village.VillageMath.diamondsWanted(ageFolk));
                    buildingWant(out, villageId, "gateway", "A gateway", "a gateway");
                    stockWant(out, level, v, "Food in the stores", "food in the stores", Task.FOOD, food);
                    break;
                }
                // ...and after that it never stops: every great work raised asks the
                // stores for a quarter more of everything before the next.
                int r = greatWorks(villageId);
                int more = 4 + r;                        // in quarters
                stockWant(out, level, v, "Food in the stores", "food in the stores", Task.FOOD,
                    com.jrpetty.mcassistant.village.VillageMath.foodWanted(folk) * more / 4);
                stockWant(out, level, v, "Stone", "stone", Task.STONE, com.jrpetty.mcassistant.village.VillageMath.stoneWanted(folk) * more / 4);
                stockWant(out, level, v, "Iron", "iron", Task.IRON, com.jrpetty.mcassistant.village.VillageMath.ironWanted(folk) * more / 4);
                String work = nextGreatWork(villageId);
                out.add(new AgeWant(new com.jrpetty.mcassistant.village.AgeTrack.Row(capitalised(spoken(work)), "a " + work,
                    com.jrpetty.mcassistant.village.AgeTrack.Kind.BUILDING, 0, 1, 0, sitesOf(villageId).containsKey(work) ? "going up" : "not begun"), Task.BUILD));
            }
        }
        return out;
    }

    /** [ages7] A stock the age asks for, met or not: counted as the age counts it (the iron with the watch's armour and the ore at the smelters). */
    private static void stockWant(List<AgeWant> out, net.minecraft.server.level.ServerLevel level, Village v, String label, String what, Task task, int amount) {
        int have = stock(level, v.centre(), task, storesRadius(v.id()));
        if (task == Task.IRON) have += WatchKit.ironCredit(level, v.id());   // [guard-kit] the watch's armour is iron the age asked for
        if (task == Task.IRON) have += IronInHand.held(level, v.id());       // [growth24] and the ore at its smelters
        out.add(new AgeWant(new com.jrpetty.mcassistant.village.AgeTrack.Row(label, what, com.jrpetty.mcassistant.village.AgeTrack.Kind.STOCK,
            have, amount, 0, ""), task));
    }

    /** [ages7] A building the age asks for: standing, going up, or not begun. */
    private static void buildingWant(List<AgeWant> out, UUID villageId, String structure, String label, String what) {
        boolean up = built(villageId, structure) > 0;
        String state = up ? "built" : sitesOf(villageId).containsKey(structure) ? "going up" : "not begun";
        out.add(new AgeWant(new com.jrpetty.mcassistant.village.AgeTrack.Row(label, what, com.jrpetty.mcassistant.village.AgeTrack.Kind.BUILDING,
            up ? 1 : 0, 1, 0, state), Task.BUILD));
    }

    /** [beds78] A share of the folk with a bed, more with each age (VillageMath.bedsForAge): the beds made up, at the camp and the tents too (housing). */
    private static void bedsWant(List<AgeWant> out, UUID villageId, Age at, int folk) {
        out.add(new AgeWant(new com.jrpetty.mcassistant.village.AgeTrack.Row("Beds", "more houses", com.jrpetty.mcassistant.village.AgeTrack.Kind.SHARE,
            Math.min(folk, housing(villageId)), com.jrpetty.mcassistant.village.VillageMath.bedsForAge(at.ordinal(), folk), folk, ""), Task.BUILD));
    }

    /** [ages7] The homes the village has built: houses, manors, blocks of flats and terraces. */
    public static int homesBuilt(UUID villageId) {
        int n = 0;
        for (String s : BUILT.getOrDefault(villageId, List.of())) {
            if (isHome(s)) n++;
        }
        return n;
    }

    private static String capitalised(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /**
     * [ages7] What the village's next age is waiting on, every want met or not, for the screens and the board: the same list
     * advance waits on (ageWants). In the Nether Age with its gateway lit, the great work it is gathering for.
     */
    public static com.jrpetty.mcassistant.village.AgeTrack.Track ageTrack(net.minecraft.server.level.ServerLevel level, UUID villageId) {
        Age at = age(villageId);
        List<com.jrpetty.mcassistant.village.AgeTrack.Row> rows = new ArrayList<>();
        for (AgeWant w : ageWants(level, villageId)) rows.add(w.row());
        String work = at == Age.NETHER && built(villageId, "gateway") > 0 ? spoken(nextGreatWork(villageId)) : "";
        return new com.jrpetty.mcassistant.village.AgeTrack.Track(at.label, at == Age.NETHER ? "" : at.next().label, rows, work);
    }

    /**
     * Coming of age. This is the ONE thing a settlement says out loud — the
     * folk themselves never speak, but a village reaching its next age is a
     * thing worth being told about wherever you are.
     */
    private static void advance(net.minecraft.server.level.ServerLevel level, UUID villageId, Age from) {
        Age next = from.next();
        if (next == from) return;
        AGE.put(villageId, next);
        long day = level.getDayTime() / 24000L;
        AGED_ON.put(villageId, day);
        tell(villageId, day, "the village came into " + next.label);
        for (AssistantEntity a : folkOf(villageId)) {
            if (a instanceof VillageFolkEntity f) f.persona().remember(day, "I saw the village come into " + next.label, 7);
        }
        Village v = get(villageId);
        String where = v == null ? "" : " (" + v.centre().getX() + ", " + v.centre().getZ() + ")";
        net.minecraft.network.chat.Component line = net.minecraft.network.chat.Component.literal(
            name(villageId) + " has entered " + next.label + where + ".")
            .withStyle(net.minecraft.ChatFormatting.GOLD);
        for (net.minecraft.server.level.ServerPlayer p : level.players()) {
            p.sendSystemMessage(line);
        }
    }

    /** What the settlement holds, counted from the chests around its heart —
     *  which is what a "storage area" actually means here: the stores are
     *  wherever the village keeps them, near the middle, and every count of
     *  what the place owns reads from exactly that. Cached briefly, because
     *  every hand with a spare moment asks. */
    private static final Map<UUID, long[]> STOCK_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, int[]> STOCK = new ConcurrentHashMap<>();

    /** Count the stores afresh at the next asking (tests, and anything that just filled them). */
    public static void forgetStock() {
        STOCK_TICK.clear();
        TownWork.forgetNotMade();                                // [till444] and what could not be made of what was in them before
    }

    public static int stock(net.minecraft.server.level.ServerLevel level, BlockPos centre, Task task) {
        return stock(level, centre, task, 32);
    }

    /**
     * How far above and below the heart the village's stores reach: the one height every count
     * of them and every draw on them uses. The plan counted sixty-four up and down while the
     * builder looked thirty-two (and only a hundred and twelve out, against the plan's two
     * hundred and twenty): a mountain town of sixty-six whose heart stands at ninety-five, its
     * plots down the slopes and its mines more than a hundred and fifty blocks off, counted 921
     * logs and 1,245 stone and had been told by its builders, within the two minutes before, that
     * it could not afford a meeting hall whose start wants at most 1,367 of them — and it sat in
     * the Stone Age for forty days.
     */
    public static final int STORES_TALL = 64;

    /**
     * What the settlement holds, counted from the chests within {@code radius}
     * of its heart.
     *
     * <p>THE RADIUS HAS TO GROW WITH THE VILLAGE, and this is the rung that
     * quietly broke everything above it when it did not. The stores were read
     * from thirty-two blocks around the middle while plots are staked sixty
     * and more out — and further the bigger the place gets — so the harvest
     * went into a field chest the village's own plan could not see. The plan
     * therefore read "short of food" no matter how much was grown, the ages
     * never advanced because their thresholds were never met, and every hand
     * spent its life lending itself out to gather more of what the settlement
     * already had piles of.
     *
     * <p>One sweep fills every counter, rather than one sweep per thing asked
     * about: a grown village's ring is a couple of hundred chunks, and asking
     * ten separate questions about it ten times a minute is how you make a
     * settlement cost more than the rest of the world put together.
     */
    public static int stock(net.minecraft.server.level.ServerLevel level, BlockPos centre,
                            Task task, int radius) {
        // [sf] Kept by the reach it was counted over as well as the heart: one count over thirty-two blocks
        // (stock(level, centre, task)) answered every count over the whole of a big town's reach for the next
        // ten seconds, the field chests out past thirty-two missing from it.
        UUID key = UUID.nameUUIDFromBytes(("v" + centre.asLong() + "r" + radius).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        long[] when = STOCK_TICK.computeIfAbsent(key, k -> new long[1]);
        int[] cache = STOCK.computeIfAbsent(key, k -> new int[Task.values().length]);
        long now = level.getGameTime();
        if (now - when[0] >= 200L || when[0] == 0L) {
            when[0] = now;
            java.util.Arrays.fill(cache, 0);
            Task[] all = Task.values();
            // What the VILLAGE holds is what carries the village's name, whoever
            // happens to be asking (the command, a test, a folk).
            boolean before = ZoneChests.askAs(true);
            java.util.List<ZoneChests.Found> stores;
            try {
                stores = new java.util.ArrayList<>(ZoneChests.around(level, centre, radius, STORES_TALL));
            } finally {
                ZoneChests.askAs(before);
            }
            // [sf] And the goods waiting in the door of a storehouse that has come apart (a unit out of its
            // cube, being laid again): still the village's, and still counted. Skipped as "not a store",
            // the whole storehouse went out of the count for as long as the cube stood broken, which is
            // what one morning in the mountain town looked like: "food 185 stone 151 iron 0" against
            // 1,235, 1,658 and 31 the day before and back to 1,200 the day after, and eight hands sent to
            // the fields for the day.
            // (Only round the heart, where a storehouse stands: Storehouses.REACH.)
            stores.addAll(ZoneChests.waitingGoods(level, centre, Storehouses.REACH, STORES_TALL));
            for (ZoneChests.Found f : stores) {
                if (!f.stillThere() || !ZoneChests.isStashable(f)) continue;
                net.minecraft.world.Container c = f.container();
                for (int i = 0; i < c.getContainerSize(); i++) {
                    net.minecraft.world.item.ItemStack st = c.getItem(i);
                    if (st.isEmpty()) continue;
                    for (Task t : all) {
                        if (matches(t, st)) cache[t.ordinal()] += st.getCount();
                    }
                    // Wheat is not food, but it is three to a loaf and every
                    // field grows it. A larder that ignored it read "short of
                    // food" beside chests of it, and the ages never turned.
                    if (st.is(net.minecraft.world.item.Items.WHEAT)) {
                        cache[Task.FOOD.ordinal()] += st.getCount() / 3;
                    }
                }
            }
        }
        return cache[task.ordinal()];
    }

    /**
     * [fix78] What the stores hold, for saying so (the status line): the count as it stands, or for a town asleep with nobody
     * near what its books kept when it slept, and what came and went since (TownLod). Its chests are not loaded then, and the
     * count of them read "food 0" for weeks of a run over a town with thousands put by.
     */
    public static int stockSaid(net.minecraft.server.level.ServerLevel level, Village v, Task task) {
        if (!TownLod.away(v.id())) return stock(level, v.centre(), task, storesRadius(v.id()));
        int n = TownLod.stock(v.id(), st -> matches(task, st));
        return task == Task.FOOD ? n + TownLod.stock(v.id(), st -> st.is(net.minecraft.world.item.Items.WHEAT)) / 3 : n;
    }

    /** [sf] The stores' last good morning reading, by village: what each count read, and the morning it was last doubted. */
    private static final class Steady {
        final int[] good = new int[Task.values().length];
        final long[] doubted = new long[Task.values().length];
        /** As it was written down, and no count of this session's own to go by yet. */
        final boolean[] written = new boolean[Task.values().length];

        Steady() {
            java.util.Arrays.fill(doubted, Long.MIN_VALUE);
        }

        /**
         * [hands102] As the town last wrote it down. A world opened at first light had nothing to check its first count against:
         * the storehouse wasn't back from the disk yet, a town with eleven thousand meals put by read two thousand, and its
         * leader called a famine, sent every hand to the fields and put off the children.
         */
        static Steady kept(UUID village) {
            Steady s = new Steady();
            String was = com.jrpetty.mcassistant.village.Ledger.note(village, STORES_READ);
            if (was == null) {
                // A town from before it wrote them down: by its leader's own books, less what its folk had in their packs (Leader.morning).
                Leader.Books b = Leader.books(village);
                int i = Task.FOOD.ordinal();
                s.good[i] = b == null ? 0 : Math.max(0, b.stock() - 16 * headcount(village));
                s.written[i] = s.good[i] > 0;
                return s;
            }
            for (String part : was.split(",")) {
                int eq = part.indexOf('=');
                if (eq <= 0) continue;
                try {
                    int i = Task.valueOf(part.substring(0, eq)).ordinal();
                    s.good[i] = Integer.parseInt(part.substring(eq + 1));
                    s.written[i] = true;
                } catch (IllegalArgumentException e) { /* a count this version hasn't got */ }
            }
            return s;
        }

        void keep(UUID village) {
            StringBuilder b = new StringBuilder();
            for (Task t : Task.values()) if (good[t.ordinal()] > 0) b.append(b.length() == 0 ? "" : ",").append(t.name()).append('=').append(good[t.ordinal()]);
            com.jrpetty.mcassistant.village.Ledger.note(village, STORES_READ, b.toString());
        }
    }

    private static final String STORES_READ = "stores.read";

    private static final Map<UUID, Steady> STEADY = new ConcurrentHashMap<>();
    /** [sf] A good reading under this is too small to doubt a fall from: a few loaves either way. */
    static final int STEADY_FLOOR = 48;

    /**
     * [sf] The stores as the morning's decisions read them (Market's hungry village, the leader's books and
     * plan): the count as it stands, unless it has fallen by more than three quarters since the last good one
     * while the storehouse stands. A storehouse does not empty itself overnight; a count that missed it does
     * (a cube come apart and being laid again, a chunk half come back from the disk), and the mountain town
     * read "food 185" against 1,235 the day before and 1,200 the day after, and sent eight hands to the
     * fields for a day. Then the last good reading is used for the day, and the books say so. Only one morning
     * in a row: a second low morning is believed.
     */
    public static int steadyStock(net.minecraft.server.level.ServerLevel level, Village v, Task task, long day) {
        Steady s = STEADY.computeIfAbsent(v.id(), Steady::kept);
        int i = task.ordinal();
        synchronized (s) {
            int now = stock(level, v.centre(), task, storesRadius(v.id()));
            int good = s.good[i];
            // (The first count since the world was opened: a storehouse still on the disk isn't known to stand, and half the chests
            // may be back and half not. A quarter gone is doubted.)
            boolean low = good >= STEADY_FLOOR && (s.written[i] ? now * 4L < good * 3L : now * 4L < good && Storehouses.stands(v.id()));
            if (low && s.doubted[i] == day) return good;               // doubted already this morning
            if (low && s.doubted[i] != day - 1) {
                s.doubted[i] = day;
                com.mojang.logging.LogUtils.getLogger().info("[MCA-STORES] {}: the stores read {} {} this morning against {} at the last good count, "
                    + "with the storehouse standing: the day is planned on the last good count", name(v.id()), now, task, good);
                return good;
            }
            s.written[i] = false;
            if (now != good) {
                s.good[i] = now;
                s.keep(v.id());
            }
            return now;
        }
    }

    /** [hands102] Are the stores in off the disk since the world was opened: near what the town last wrote down? */
    static boolean storesBack(net.minecraft.server.level.ServerLevel level, Village v) {
        Steady s = STEADY.computeIfAbsent(v.id(), Steady::kept);
        int i = Task.FOOD.ordinal();
        synchronized (s) {
            return !s.written[i] || s.good[i] < STEADY_FLOOR || stock(level, v.centre(), Task.FOOD, storesRadius(v.id())) * 4L >= s.good[i] * 3L;
        }
    }

    /** [sf] Tests: the morning's read of the stores on this day. */
    public static int steadyStockForTests(net.minecraft.server.level.ServerLevel level, Village v, Task task, long day) {
        forgetStock();
        return steadyStock(level, v, task, day);
    }

    /**
     * How far out the stores reach, which is however far the plots do. Kept in
     * step with the fan-out a growing village searches on, so a village never
     * loses sight of its own output by getting bigger.
     */
    public static int storesRadius(@Nullable UUID villageId) {
        // [soak6] And never short of the town's own storehouse, wherever its plan put the shed (Storehouses.reach).
        return Math.max(com.jrpetty.mcassistant.village.VillageMath.storesRadius(headcount(villageId)), Storehouses.reach(villageId));
    }

    private static boolean matches(Task task, net.minecraft.world.item.ItemStack st) {
        return switch (task) {
            case FOOD -> st.get(net.minecraft.core.component.DataComponents.FOOD) != null;
            case LOGS -> st.is(net.minecraft.tags.ItemTags.LOGS) || st.is(net.minecraft.tags.ItemTags.PLANKS);
            case STONE -> st.is(net.minecraft.world.item.Items.COBBLESTONE)
                || st.is(net.minecraft.world.item.Items.STONE)
                || st.is(net.minecraft.world.item.Items.COBBLED_DEEPSLATE);
            case COAL -> st.is(net.minecraft.world.item.Items.COAL)
                || st.is(net.minecraft.world.item.Items.CHARCOAL);
            case IRON -> st.is(net.minecraft.world.item.Items.IRON_INGOT)
                || st.is(net.minecraft.world.item.Items.RAW_IRON)
                || st.is(net.minecraft.world.item.Items.IRON_ORE)
                || st.is(net.minecraft.world.item.Items.DEEPSLATE_IRON_ORE);
            case DIAMOND -> st.is(net.minecraft.world.item.Items.DIAMOND);
            case OBSIDIAN -> st.is(net.minecraft.world.item.Items.OBSIDIAN);
            default -> false;
        };
    }

    // ---- the settlement's own building work, kept to one project at a time ----

    private static final Map<UUID, Long> LAST_PROJECT = new ConcurrentHashMap<>();
    private static final Map<UUID, List<String>> BUILT = new ConcurrentHashMap<>();

    /** Long enough that a village grows over days rather than minutes. A
     *  settlement that threw up every building the hour it was founded would
     *  not feel like one — but eight minutes between one and the next meant that
     *  a player who watched a village for half an hour saw two buildings go up. */
    private static final long PROJECT_GAP = 4800L;   // four minutes

    /** The wait between one project and the next. Four minutes for the twelve a village
     *  is founded with, shorter as it grows: fifty folk have more hands to spare and
     *  a great deal more to put up, and waiting the same four minutes between houses
     *  left a big village standing in front of the list. */
    private static long gapFor(UUID villageId) {
        long gap = Math.max(1200L, PROJECT_GAP * 12L / Math.max(12, headcount(villageId)));
        // A town with food to spare and a bed for nearly everyone does not stand about between one building
        // and the next: half a minute, and the next crew is at it (thriving).
        return buildsFast(villageId) ? Math.min(gap, THRIVING_GAP) : gap;
    }

    /**
     * [growth5] Builds at the thriving pace: thriving, or with food to spare and folk short of a bed (its houses are
     * what it is short of, and a town that slowed to one careful crew the moment its newcomers outran its beds never
     * caught up: a soak's town of sixty-six put up three houses in ten days, thirteen sleeping on their feet).
     */
    static boolean buildsFast(UUID villageId) {
        if (thriving(villageId)) return true;
        if (homesFirst(villageId) && headcount(villageId) > 0 && !Raids.underAlarm(villageId)) return true;   // [tents]
        return headcount(villageId) > 0 && Leader.plan(villageId) == Leader.Plan.PLENTY && !Raids.underAlarm(villageId);
    }

    /** The wait between projects in a thriving town. */
    static final long THRIVING_GAP = 600L;

    /**
     * [tents] Does the town put its homes first: a sixth of it or more sleeping in tents at the edge (VillageMath.homesFirst).
     * Then its builders work at the thriving pace with every crew it may have, the homes (a house, the row of terraces, the
     * block of flats once its age allows them) go ahead of everything but the age's own buildings, and its amenities wait:
     * the soak's town of a hundred and eighty-five raised a café, a tavern, a bakery, a school, a park, a restaurant and a
     * dozen more while three in four of its folk slept in tents, and seven houses.
     */
    public static boolean homesFirst(UUID villageId) {
        int tents = shortOfHomes(villageId), folk = headcount(villageId);
        boolean on = com.jrpetty.mcassistant.village.VillageMath.homesFirst(tents, folk)
            || HOMES_FIRST.containsKey(villageId) && tents > 0
                && com.jrpetty.mcassistant.village.VillageMath.tentShare(tents, folk) > com.jrpetty.mcassistant.village.VillageMath.HOMES_FIRST_OFF;
        if (on) HOMES_FIRST.put(villageId, Boolean.TRUE); else HOMES_FIRST.remove(villageId);
        return on;
    }

    /** [tents] Towns whose builders have their homes first: kept so till the tents are down to a tenth (no flapping at the line). */
    private static final Map<UUID, Boolean> HOMES_FIRST = new ConcurrentHashMap<>();

    /**
     * [tents] With homes first, the house ahead of a row of terraces or a block of flats: the house is a quarter of a row's
     * stone and timber for half its homes, and goes up in a day; the row gets the next crew. A soak's terrace lead sat on two
     * hundred blocks in its pack, a quarter of the row, while the house before it waited on a hundred and forty.
     */
    static List<String> houseBeforeTheRows(UUID villageId, List<String> out) {
        if (!homesFirst(villageId)) return out;
        int house = out.indexOf("house");
        if (house < 0) return out;
        for (int i = 0; i < house; i++) {
            String p = out.get(i);
            if (p.startsWith("terrace") || p.equals(Flats.BLOCK)) { out.add(i, out.remove(house)); return out; }
        }
        return out;
    }

    /**
     * Can the town afford to build as fast as it has hands and materials: food to spare (the leader's
     * plan is plenty), a bed for all but a few, and no raid at the gates. Building is what a town does
     * with what it has over; a town short of any of these builds at the old, careful pace.
     */
    public static boolean thriving(UUID villageId) {
        int folk = headcount(villageId);
        if (folk == 0) return false;
        if (Leader.plan(villageId) != Leader.Plan.PLENTY) return false;
        if (folk - housing(villageId) > 4) return false;
        return !Raids.underAlarm(villageId);
    }

    /** How many buildings a town may have going up at once: one; two in a thriving town of twelve or more;
     *  three in a thriving town of forty or more. Each crew raises a different building. */
    public static int crewsAllowed(UUID villageId) {
        int folk = headcount(villageId);
        // [econ-1d] a town short of money: one building at a time. [0.381.0] Two in a town of forty with folk in tents: its homes
        // go up out of what it has cut and dug, and the hall its next age waits on is not kept behind them.
        // [homes97] And one for each house it has the timber and stone to put up beside the first (HomeSites.atOnce).
        // [due431] And one for the building it has coming to it (townsDue).
        // [raise466] And in a new town of two dozen and more, two: a house and its age's hall, or two houses when it has the timber for both.
        if (TownBudget.oneCrew(villageId)) return (folk >= 40 && homesFirst(villageId) ? 1 + HomeSites.atOnce(villageId)
                : folk >= com.jrpetty.mcassistant.village.VillageMath.HOMES_BESIDE_FOLK && homesFirst(villageId) ? 2 : 1)
            + (folk >= 40 && DUE.containsKey(villageId) ? 1 : 0);
        if (folk < 12 || !buildsFast(villageId)) return 1;
        // [growth5] And a crew more for every thirty past forty, six at most: a town of a hundred and twenty growing by
        // a family a day kept three crews at its houses and fell further behind every week.
        return folk >= 40 ? Math.max(1 + HomeSites.atOnce(villageId), Math.min(6, 3 + (folk - 40) / 30)) : 2;
    }

    public static boolean projectDue(UUID villageId, long gameTime) {
        if (gameTime > CLOCK) CLOCK = gameTime;
        long gap = gapFor(villageId);
        return gameTime - LAST_PROJECT.getOrDefault(villageId, -gap) >= gap;
    }

    /** Somebody has set off to build something. Paces the next project;
     *  says nothing about whether this one succeeds. */
    public static void noteAttempt(UUID villageId, long gameTime) {
        LAST_PROJECT.put(villageId, gameTime);
    }

    /** [far435] By the town and the building: when its looks for a lot first found land still loading, and the last that did. */
    private static final Map<String, long[]> FAR_LAND = new ConcurrentHashMap<>();
    /** How long a lot's land is waited for, and how long between looks before the waiting starts again (the town left and come back to). */
    private static final long LAND_WAIT = 3600L, LAND_AGAIN = 9600L;

    /** [far435] Has this building's look for a lot found land still loading for minutes on end: land that isn't coming? */
    static boolean notComing(UUID village, String project, long now) {
        long[] t = FAR_LAND.computeIfAbsent(farLand(village, project), k -> new long[]{ now, now });
        if (now - t[1] > LAND_AGAIN || now < t[1]) t[0] = now;
        t[1] = now;
        return now - t[0] >= LAND_WAIT;
    }

    /** [rings490] (Every house on the one clock: each of four wanted at once waited its own three minutes on the same far lot, and not one look of theirs counted.) */
    private static String farLand(UUID village, String project) {
        return village + "|" + (HomeSites.isHouse(project) ? "house" : project);
    }

    /** Somebody looked, and the stores were not yet up to it. That is not a
     *  project started, so it must not cost the village its whole eight-minute
     *  gap: look again in two. (The very first look, seconds after founding,
     *  always finds an almost empty larder — and used to cost eight minutes.) */
    public static void retrySoon(UUID villageId, long gameTime) {
        long gap = gapFor(villageId);
        LAST_PROJECT.put(villageId, gameTime - gap + Math.min(2400L, gap / 2));
    }

    /** Look again in this many ticks (the lead has set about making a fixture, which takes seconds,
     *  not the minutes a wait for stone does). */
    public static void retryIn(UUID villageId, long gameTime, long delay) {
        long gap = gapFor(villageId);
        LAST_PROJECT.put(villageId, gameTime - gap + Math.min(delay, gap));
    }

    /** Somebody looked for a lot and there was none to be had yet (the ground
     *  still arriving, or all of it rough): look again in a minute. */
    public static void retryShortly(UUID villageId, long gameTime) {
        long gap = gapFor(villageId);
        LAST_PROJECT.put(villageId, gameTime - gap + Math.min(1200L, gap / 4));
    }

    /** This village sent out a founding party. Written down beside its buildings, so it
     *  is carried by the folk across a restart like everything else the village has done. */
    public static void noteColony(UUID villageId) {
        BUILT.computeIfAbsent(villageId, k -> new ArrayList<>()).add("colony");
    }

    /** Something actually went up. Only finished buildings count toward the
     *  village's ages — a village that could not find the timber has not got
     *  a storehouse, however many times it tried. */
    public static void noteProject(UUID villageId, String project, long gameTime) {
        String structure = HomeSites.drawing(project);                // [homes97] a second house beside the first: a house, on its own lot
        HomeSites.letGo(villageId, project);
        WorksBegun.letGo(villageId, project);                         // [restart432]
        REQUESTED.remove(villageId, structure);                       // what was asked for is up
        if (!"colony".equals(structure) && !"guesthouse".equals(structure)) {
            Map<String, Site> sites = SITES.get(villageId);
            Site on = sites == null ? null : sites.get(project);
            String street = on == null || !Homes.isHome(structure) ? null : TownLife.streetBy(villageId, on.anchor());   // [news429] which street a home is on
            tell(villageId, gameTime / 24000L, spoken(structure) + " went up" + (street == null ? "" : " on " + street));
        }
        LAST_PROJECT.put(villageId, gameTime);
        BUILT.computeIfAbsent(villageId, k -> new ArrayList<>()).add(structure);
        AgeSites.forget(villageId, structure);                        // [econ32c] up: its ground's note let go
        Council.built(villageId, structure);
        Map<String, Site> pending = SITES.get(villageId);
        Site raised = pending == null ? null : pending.get(project);
        if (raised != null) {
            BUILT_AT.computeIfAbsent(villageId, k -> new ConcurrentHashMap<>()).putIfAbsent(structure, raised.anchor());
            // And into the register of the town's buildings, kept with the world (TownLife hangs on it).
            com.jrpetty.mcassistant.village.Ledger.built(villageId, structure, raised.anchor(), raised.facing());
            // And opened: the village gathers in front of it this evening (Assemblies).
            Assemblies.opening(villageId, structure, raised.anchor(), raised.facing(), gameTime);
            MayorDuty.raised(villageId, structure, raised.anchor());            // [mayorduty] an opening for the leader to perform
        }
        Perks.raised(villageId, structure, gameTime);               // [perks] a wonder claimed for the world (where it stands); a deed of the reign
        if (KnightManors.STRUCTURE.equals(structure) || KnightManors.GRAND.equals(structure)) {
            KnightManors.raised(villageId, structure, raised == null ? null : raised.anchor(), gameTime);   // [civic-land] the knight's own now
        }
        if ("guesthouse".equals(structure)) {
            com.jrpetty.mcassistant.village.Chronicle.Guest g = com.jrpetty.mcassistant.village.Chronicle.awaitingAHouse(villageId);
            Site site = pending == null ? null : pending.get(structure);
            Village v = get(villageId);
            BlockPos at = site != null ? site.anchor() : v != null ? v.centre() : BlockPos.ZERO;
            if (g != null) {
                g.built = true;
                g.x = at.getX();
                g.y = at.getY();
                g.z = at.getZ();
                com.jrpetty.mcassistant.village.Chronicle.touch();
                tell(villageId, gameTime / 24000L, g.name + "'s house went up");
            }
        }
        if (pending != null) pending.remove(project);        // its ground is spoken for now
        crewDone(villageId, project);                        // and its crew starts fresh on the next
    }

    private static int built(UUID villageId, String structure) {
        int n = 0;
        for (String s : BUILT.getOrDefault(villageId, List.of())) {
            if (s.equals(structure)) n++;
        }
        return n;
    }

    /** Has the village got one of these standing? */
    public static boolean hasBuilt(UUID villageId, String structure) {
        return built(villageId, structure) > 0;
    }

    private static final Map<UUID, Long> FOUNDED = new ConcurrentHashMap<>();

    /**
     * How long the storehouse has first call on a new village's planks, stone and chests. [ages7] Three game days (it was a
     * day and a half): the storehouse guard's town of twenty on rolling ground, its shed "cannot afford 86 of 162" on its
     * second day, watched its logs go from forty-two to none the day the reservation ran out, every hand making itself
     * spares out of the shed's timber, and its shed was not raised till its fourth day.
     */
    private static final long STOREHOUSE_FIRST = 72000L;       // an hour

    /**
     * Is the storehouse still to be raised, in a village young enough that the
     * stock it was founded with belongs to the storehouse?
     *
     * <p>Every hand came out of the founding with a chest to set down, a
     * bench and tools — and then, each one, went back to the stores for spares:
     * planks for a pick, a chest for its plot. Twelve hands drained forty-eight
     * planks and four chests in the first minutes, and the building that was
     * meant to be made of them (four chests, seventy blocks) could then not be
     * afforded for three game days on a map with few trees. The builder draws
     * on the stores directly and is not asked to wait; everyone else leaves the
     * timber, the stone and the chests alone until the storehouse stands — or
     * STOREHOUSE_FIRST goes by (three game days), so that a village which cannot
     * build one is not starved of planks for ever.
     */
    /** [fixes14] Tests: this town founded long enough ago that its stores are no longer kept for the storehouse. */
    public static void storehouseFirstDoneForTests(UUID villageId) {
        FOUNDED.put(villageId, -STOREHOUSE_FIRST - 1);
    }

    public static boolean storehouseFirst(UUID villageId, long gameTime) {
        if (built(villageId, "storage") > 0) return false;
        long since = FOUNDED.computeIfAbsent(villageId, k -> gameTime);
        return gameTime - since < STOREHOUSE_FIRST;
    }

    /**
     * Projects set aside for now, and until when. A building with no ground for it, or
     * one the stores cannot pay for yet, used to stand at the head of the list and hold
     * up everything behind it: every Stone Age village on four real maps had "no lot for
     * the fortify" for days, and the smeltery and the meeting hall waited behind the
     * wall, so not one of them came of age. Set aside, it gets another look later and
     * the next thing on the list goes up meanwhile.
     */
    private static final Map<UUID, Map<String, Long>> DEFERRED = new ConcurrentHashMap<>();
    /** The latest game time any village has been asked about (see projectDue). */
    private static volatile long CLOCK;

    public static void defer(UUID villageId, String project, long until) {
        DEFERRED.computeIfAbsent(villageId, k -> new ConcurrentHashMap<>()).put(project, until);
    }

    /** Set aside, and why (the status line says it: "Set aside: the meeting hall (no lot ...)"). */
    public static void defer(UUID villageId, String project, long until, String why) {
        defer(villageId, project, until);
        DEFER_WHY.computeIfAbsent(villageId, k -> new ConcurrentHashMap<>()).put(project, why);
    }

    private static final Map<UUID, Map<String, String>> DEFER_WHY = new ConcurrentHashMap<>();

    /** The projects the village wants that are set aside just now, each with why; "" if none. */
    /** [ages7] Why this project is set aside just now, in the builders' words ("cannot afford it yet"), or "waiting its turn". */
    public static String setAsideWhy(UUID villageId, String project) {
        String why = DEFER_WHY.getOrDefault(villageId, Map.of()).get(project);
        return why == null || why.isEmpty() ? "waiting its turn" : why;
    }

    public static String setAside(UUID villageId) {
        Map<String, Long> d = DEFERRED.get(villageId);
        if (d == null) return "";
        List<String> out = new ArrayList<>();
        for (String p : projectsWanted(villageId)) {
            if (open(villageId, p)) continue;
            String why = DEFER_WHY.getOrDefault(villageId, Map.of()).get(p);
            out.add(p + (why == null ? "" : " (" + why + ")"));
        }
        return String.join("; ", out);
    }

    /** Not set aside: the village may take this project on now. */
    /** [house34c] Is this project set aside just now (no lot, cannot afford it...)? */
    public static boolean setAsideNow(UUID villageId, String project) {
        return !open(villageId, project);
    }

    /** [house34c] Is this lot of the plan (TownPlan.cellKey) spoken for by something going up or put up since the start? */
    public static boolean lotTaken(UUID villageId, long cell) {
        java.util.Set<Long> taken = LOT_TAKEN.get(villageId);
        return taken != null && taken.contains(cell);
    }

    private static boolean open(UUID villageId, String project) {
        Map<String, Long> d = DEFERRED.get(villageId);
        if (d == null) return true;
        Long until = d.get(project);
        return until == null || CLOCK >= until;
    }

    /**
     * What the settlement should put up next, or null when it is content for
     * now. Buildings follow the age: a village in the Wood Age puts up timber
     * — a store, a shelter, houses — and only once it is quarrying does it
     * wall itself in and light a smeltery. Parts are placed from whatever the
     * builder is carrying, so what the village gathered for its age is what
     * its buildings come out of.
     *
     * <p>Earlier ages' buildings are still wanted if they were never built: a
     * settlement does not skip its storehouse because it found iron.
     */
    @Nullable
    public static String nextProject(UUID villageId) {
        for (String p : projectsWanted(villageId)) {
            if (open(villageId, p)) return p;
        }
        return null;
    }

    /** The amenities in the order the council voted for (a graveyard that is wanted for the dead
     *  stays first: that is not a question for a vote). */
    static List<String> voted(UUID villageId, List<String> extras) {
        if (extras.size() < 2) return extras;
        boolean yard = extras.get(0).equals("graveyard");
        List<String> rest = new ArrayList<>(yard ? extras.subList(1, extras.size()) : extras);
        List<String> out = new ArrayList<>();
        if (yard) out.add("graveyard");
        out.addAll(Council.order(villageId, rest));
        return out;
    }

    /**
     * Everything the village would build now, most pressing first. The first one not
     * set aside is the next project (see {@link #defer}); the rest wait their turn.
     */
    public static List<String> projectsWanted(UUID villageId) {
        // [flats] a block of flats ahead of the next house, in the Iron Age when the town wants one (Flats)
        // [batchF] and, after everything else, the post office and the statue its own people paid for (Civics.wanted);
        // [war-prep] and on a war footing, the defences at the head of the list (WarWorks)
        // [perks] and a wonder whose dues are laid by, before the next great work (Wonders.wanted)
        return storehouseFirst(villageId, requestedFirst(villageId, WarWorks.wanted(villageId,
            KnightManors.wanted(villageId, Civics.wanted(villageId, Wonders.wanted(villageId, dueFirst(villageId, houseBeforeTheRows(villageId, Flats.wanted(villageId,   // [civic-land] a knight's manor
                TerraceRows.wanted(villageId,                                                                       // [house34] a terrace before the house
                ageBeforeTheHouse(villageId, projectsWantedInOrder(villageId))))))))))));
    }

    /**
     * [due432] The building a town in debt has coming to it (townsDue) ahead of its homes, behind only what its age still asks for.
     * On the list after the terraces, the flats and the nine houses beside each other it never had its turn: its two crews each
     * took a home, which the day's money would not pay for, and began again, and the shop's lot stood empty.
     */
    private static List<String> dueFirst(UUID villageId, List<String> out) {
        String due = DUE.get(villageId);
        if (due == null || !out.remove(due)) return out;
        int at = 0;
        while (at < out.size() && ("graveyard".equals(out.get(at)) || agesOwn(villageId, out.get(at)))) at++;
        out.add(at, due);
        return out;
    }

    /**
     * [ages7] The storehouse shed and its units at the head of the list while either is still to come, whatever else was
     * asked for: every party come for the work asked for a house, and the house asked for went ahead of the shed (a real-
     * ground town's list read "house, storage, shelter, well" on its first day, and its storehouse stood on its sixth). Set
     * aside for want of a lot, the next on the list goes up meanwhile; set aside for want of its timber and stone, nothing
     * else is offered till it looks again, so nothing else draws on them and the idle hands go and fetch more (a party of
     * twelve read "cannot afford the storage: 104 of 114" and then 87 of it, its builders raising the shelter and a house
     * out of the shed's timber), nor for want of a part to make for it. And once begun (its lot taken) in the town's first
     * days (storehouseFirst), it is offered alone till it stands: the hillside and lakeside guards' sheds, four parts in five
     * laid, had their lead taken off them for the night, and by morning a second hand had the shelter going with the two
     * hundred stone come in for the shed; the shed stood "going up" on the fourth morning.
     */
    static List<String> storehouseFirst(UUID villageId, List<String> out) {
        for (String s : new String[]{ "storehouse", "storage" }) {
            int i = out.indexOf(s);
            if (i > 0) out.add(0, out.remove(i));
        }
        for (String s : new String[]{ "storage", "storehouse" }) {
            if (!out.contains(s)) continue;
            String why = DEFER_WHY.getOrDefault(villageId, Map.of()).get(s);
            boolean aside = setAsideNow(villageId, s);
            boolean wanting = aside && ("cannot afford it yet".equals(why) || "a part nobody can make yet".equals(why));
            Map<String, Site> pending = SITES.get(villageId);
            boolean begun = !aside && pending != null && pending.containsKey(s) && storehouseFirst(villageId, CLOCK);
            if (wanting || begun) {
                List<String> only = new ArrayList<>();
                only.add(s);
                return only;
            }
        }
        return out;
    }

    /** [ages7] The buildings the Wood Age asks for, in the order they go up. */
    private static final List<String> WOOD_BUILDINGS = List.of("storage", "shelter", "well");

    /**
     * [ages7] Do the age's own buildings go up before another house: while as many of the folk have a bed as the next age
     * asks for ([beds78] VillageMath.bedsForAge: a quarter in the Wood Age, more with each age). A bed in a tent at the edge
     * is a bed: a town of twenty in tents wanted a house every day and, with one crew, never got to its wall.
     */
    static boolean ageBuildingsFirst(UUID villageId) {
        int folk = headcount(villageId);
        return housing(villageId) >= com.jrpetty.mcassistant.village.VillageMath.bedsForAge(Math.min(age(villageId).ordinal(), Age.DIAMOND.ordinal()), folk);
    }

    /** [ahead80] A town grown past its first two ages: its other work goes on beside its homes. */
    private static boolean grown(UUID villageId) { return age(villageId).ordinal() >= Age.IRON.ordinal(); }

    /** What the town put up last (its colonies aside), or "". */
    private static String lastBuilt(UUID villageId) {
        List<String> built = BUILT.getOrDefault(villageId, List.of());
        for (int i = built.size() - 1; i >= 0; i--) if (!"colony".equals(built.get(i))) return built.get(i);
        return "";
    }

    /** [high92] With homes first and a quarter or more in tents: how many homes go up for each of the town's other buildings. */
    static final int HOMES_TO_ONE = 4;

    /** [high92] How many homes the town has put up since anything else (its age's own buildings and its colonies aside). */
    private static int homesInARow(UUID villageId) {
        List<String> built = BUILT.getOrDefault(villageId, List.of());
        int n = 0;
        for (int i = built.size() - 1; i >= 0; i--) {
            String s = built.get(i);
            if (isHome(s)) n++;
            else if (!"colony".equals(s) && !AGE_BUILDINGS.contains(s)) break;
        }
        return n;
    }

    /** A home: a house, a manor, a block of flats or a row of terraces. */
    public static boolean homeFor(String s) { return isHome(s); }

    static boolean isHome(String s) {
        return HomeSites.isHouse(s) || s.equals("manor") || s.startsWith(Flats.BLOCK) || TerraceRows.isRow(s);
    }

    /** The buildings an age asks for before the next (Villages.needs): the wall, the smeltery and the hall;
     *  the workshop, the watchtower and the market; the lighthouse and the chapel; the gateway. */
    private static final java.util.Set<String> AGE_BUILDINGS = java.util.Set.of(
        "fortify", "smeltery", "hall", "workshop", "watchtower", "market", "lighthouse", "chapel", "gateway");

    /** [0.381.0] Is this one of the buildings the town's next age asks for, and not up yet? */
    static boolean agesOwn(UUID villageId, @Nullable String project) {
        return project != null && AGE_BUILDINGS.contains(project) && built(villageId, project) == 0;
    }

    /** [0.381.0] Is this hand leading one of them just now? */
    static boolean raisingForTheAge(UUID villageId, UUID me, long now) {
        Map<UUID, Crew> m = CREWS.get(villageId);
        Crew c = m == null ? null : m.get(me);
        return c != null && now - c.since < LEAD_TERM && agesOwn(villageId, c.project);
    }

    /**
     * [0.382.0] While a sixth of a town's folk sleep in tents, one home at a time goes up on credit, as the hall its next age asks for
     * does: booked, owed and paid down like the rest. One, so that the debt it makes is bounded: any other waits on the day's money.
     * (Held to that alone, a town of a hundred and thirty-four with forty in tents and a thousand logs in its stores had forty-six
     * coins a day for everything it built, and no house went up in three days.) True for the hand that has that home, or that would
     * have it if it took one up now. [homes97] As many as it has the timber and stone lying in its stores for (HomeSites.atOnce):
     * they are let from the day they stand, and what they are made of was earning nothing.
     */
    static boolean homeOnCredit(UUID villageId, UUID me, long now) {
        if (!homesFirst(villageId)) return false;
        Map<UUID, Crew> m = CREWS.get(villageId);
        if (m == null) return true;
        Crew mine = m.get(me);
        if (mine != null && (now - mine.since >= LEAD_TERM || mine.project == null || !isHome(mine.project))) mine = null;
        int before = 0;
        for (Crew c : m.values()) {
            if (c.folk.equals(me) || c.project == null || now - c.since >= LEAD_TERM || !isHome(c.project)) continue;
            if (mine == null || c.started < mine.started || c.started == mine.started && c.folk.compareTo(me) < 0) before++;
        }
        return before < HomeSites.atOnce(villageId);
    }

    /** [0.382.0] Is this hand leading the town's one home on credit just now? */
    static boolean raisingOnCredit(UUID villageId, UUID me, long now) {
        if (raisingForTheAge(villageId, me, now)) return true;
        Map<UUID, Crew> m = CREWS.get(villageId);
        Crew c = m == null ? null : m.get(me);
        if (c == null || c.project == null || now - c.since >= LEAD_TERM) return false;
        return due(villageId, c.project) || isHome(c.project) && homeOnCredit(villageId, me, now);
    }

    /** [0.382.0] Tests: this hand leading this project, begun then. */
    public static void crewForTests(UUID villageId, UUID folk, String project, long started) {
        Crew c = new Crew(folk, started);
        c.project = project;
        CREWS.computeIfAbsent(villageId, k -> new ConcurrentHashMap<>()).put(folk, c);
    }

    /** [0.382.0] Tests: is this hand's building on credit? */
    public static boolean onCreditForTests(UUID villageId, UUID me, long now) { return raisingOnCredit(villageId, me, now); }

    /** [0.381.0] Tests: this building stands. */
    public static void upForTests(UUID villageId, String structure) {
        BUILT.computeIfAbsent(villageId, k -> new ArrayList<>()).add(structure);
    }

    /** [0.381.0] Tests: this hand leads the crew on this building. */
    public static boolean leadForTests(UUID villageId, UUID me, String project, long now) {
        if (!isLead(villageId, me, now)) return false;
        leadOn(villageId, me, project);
        return raisingForTheAge(villageId, me, now);
    }

    /**
     * In a town where as many have a bed as its next age asks for, the age's own buildings go up before the next house.
     * A town having children faster than it can house them always wants one more: a mountain town of
     * seventy-seven, every day of its third week with "a new house, the meeting hall" at the head of its
     * list, was nineteen days in the Stone Age for want of a hall. Short of beds for more than a few,
     * the house still comes first (nobody sleeps on the ground for a hall).
     *
     * <p>[ages7] One of the age's buildings at a time, then the house: the next of them, then the house, then the rest. All of
     * them ahead of it, a real-ground town with one crew and its wall and smeltery at "cannot afford" by turns raised no
     * house for six days and put fifty-seven of its hundred and seven in tents. With the one ahead set aside, or a second
     * crew, the house goes up meanwhile. In the Wood Age the storehouse, shelter and well count as the age's (the house for
     * the tents at the edge was wanted every day the town drew a household, asked for first by every party that came, and a
     * real-ground town of forty-four with one crew had not begun its well by its ninth day).
     *
     * <p>[beds78] With homes first (a sixth of the town in tents) too: the next of the age's buildings, then the house, turn
     * about. The house stood ahead of the wall for as long as anybody was in a tent, and a long game's town, in tents all
     * through its growth, was thirty days in the Stone Age.
     *
     * <p>[ahead80] And from the Iron Age on turn about whatever the beds: a home up, the next of the age's buildings goes ahead of
     * the one after it. A grown town that drew its folk as fast as it housed them, with one crew, had a house at the head of its
     * list for good, and its lighthouse and chapel behind it. And with homes first the turn is a strict one: anything but a home
     * up last, the house is next, though there is a bed (in a tent) for everybody. In the Wood and Stone Ages a town short of
     * beds houses its folk first.
     */
    static List<String> ageBeforeTheHouse(UUID villageId, List<String> out) {
        boolean homeLast = isHome(lastBuilt(villageId));
        if (!ageBuildingsFirst(villageId) && !(grown(villageId) && homeLast)) return out;
        if (grown(villageId) && !homeLast && homesFirst(villageId)) return out;             // [ahead80] the homes' turn
        // [homes79] But the first four houses before the wall, while more than half the town is in tents: the wall's stone (four
        // hundred blocks of it) was asked for with two houses up and twenty-two of thirty folk under canvas.
        if (age(villageId) != Age.WOOD && built(villageId, "house") < 4 && 2 * tented(villageId) > headcount(villageId)) return out;
        java.util.Set<String> own = age(villageId) == Age.WOOD ? new java.util.HashSet<>(WOOD_BUILDINGS) : AGE_BUILDINGS;
        int house = out.indexOf("house");
        if (house < 0) return out;
        for (int i = 0; i < house; i++) if (own.contains(out.get(i))) return out;      // one of them ahead of it already
        for (int i = house + 1; i < out.size(); i++) {
            if (own.contains(out.get(i))) { out.add(i, out.remove(house)); return out; }   // just after the next of them
        }
        return out;
    }

    private static List<String> projectsWantedInOrder(UUID villageId) {
        List<String> out = new ArrayList<>();
        int folk = headcount(villageId);
        if (folk == 0) return out;
        Age at = age(villageId);

        if (built(villageId, "storage") < 1) out.add("storage");
        // A storehouse shed built before there were storehouse units has none in it: the
        // builders lay the twenty-seven units in it, one by one.
        // (A village that took over a vanilla one counts the vanilla stores as its shed: its
        // storehouse goes up on a lot of its own on the square.)
        else if (built(villageId, "storehouse") < 1 && !Storehouses.stands(villageId)) out.add("storehouse");
        if (built(villageId, "shelter") < 1) out.add("shelter");
        // Room before anything else: a village with every home full stops growing, and
        // growing is the whole of how it gets the hands for everything after this. A leader
        // elected for homes (Elections) keeps more spare.
        int spare = Elections.mandate(villageId) == Values.Value.HOMES ? 6 : 2;
        // A thriving town builds its houses ahead of the folk who will want them, so a town with the timber
        // and the food is not putting up one house a day as the children come (thriving).
        if (thriving(villageId)) spare = Math.max(spare, Math.min(10, 2 + folk / 6));
        boolean house = folk >= housing(villageId) - spare || built(villageId, "house") < 1 || HOUSE_WANTED.getOrDefault(villageId, false)
            || TENTED.getOrDefault(villageId, 0) > 0;                   // [growth5] folk in tents at the edge want houses
        if (house) out.add("house");
        if (built(villageId, "well") < 1) out.add("well");
        // [war-after] Prisoners of war the cells will not take (or no cells at all): a stockade, from the Wood Age (Prisoners).
        if (Prisoners.stockadeWanted(villageId)) out.add(Prisoners.STOCKADE);
        // [wpe] The jailhouse and the courthouse, late: the Iron Age, and a constable or folk enough (Jail, Assize).
        if (Jail.wanted(villageId)) out.add(Jail.STRUCTURE);
        if (Assize.courthouseWanted(villageId)) out.add(Assize.COURTHOUSE);
        // A house for the player the village has taken to its heart.
        if (com.jrpetty.mcassistant.village.Chronicle.awaitingAHouse(villageId) != null
                && built(villageId, "storage") > 0) out.add("guesthouse");
        // [diver] The diver's shed by the water, once the town keeps a diver (Divers): the Wood Age's after its homes.
        if (at == Age.WOOD && Divers.shedWanted(villageId)) out.add(Divers.SHED);
        if (at == Age.WOOD) { housesForBeds(villageId, folk, out); return out; }

        if (built(villageId, "fortify") < 1) out.add("fortify");        // the wall
        if (built(villageId, "smeltery") < 1) out.add("smeltery");
        if (built(villageId, "hall") < 1) out.add("hall");
        // A Stone Age village keeps a few homes spare, not just one — but after the buildings the
        // age asks for once. A house kept spare stood in front of the meeting hall, and a growing
        // village nearly always wants one: a mountain town that spent forty days in the Stone Age
        // had a house at the head of its list on twenty-five of the days it was looked at (ten of
        // them only a house kept spare) and its hall on five. A house for somebody with no bed
        // (the first house rule, above) still comes before all of it.
        if (!house && folk >= housing(villageId) - 5) out.add("house");
        // The amenities (a café, the crafts' buildings) go on a list of their own, built
        // after everything the age asks for and its homes: they never hold an age back.
        List<String> extras = new ArrayList<>();
        if (folk >= 14 && built(villageId, "cafe") < 1) extras.add("cafe");
        if (folk >= 12 && built(villageId, "tavern") < 1) extras.add("tavern");
        // [dining] A restaurant, once the town has its café, a cook and two dozen folk (DiningPlaces).
        if (DiningPlaces.wanted(villageId, folk) && built(villageId, DiningPlaces.RESTAURANT) < 1) extras.add(DiningPlaces.RESTAURANT);
        // A Stone Age village's square gets a fountain.
        if (folk >= 10 && built(villageId, "fountain") < 1) extras.add("fountain");
        // A schoolhouse, once there are children enough to fill one (School).
        if (School.wanted(villageId, folk) && built(villageId, "school") < 1) extras.add("school");
        // [fleet] An auction house, once an Iron Age town of twenty-five has held a few auctions on its square (Auctions).
        if (Auctions.wanted(villageId, folk) && built(villageId, "auction") < 1) extras.add("auction");
        // And a park among the homes, once the town is big enough to want one (Park).
        if (Park.wanted(villageId, folk)) extras.add(Park.STRUCTURE);
        // [featbuild] And a statue garden by the square to its most notable folk, more of them as the town grows and prospers (Monuments).
        if (Monuments.wanted(villageId, folk)) extras.add(Park.GARDEN);
        // [batchC] A football pitch by the park, for the rest day's match (Pitch).
        if (Pitch.wanted(villageId, folk)) extras.add(Pitch.STRUCTURE);
        // A stable, once the village has horses of its own (or, in the Iron Age, a rancher and a saddle: Stables).
        if (built(villageId, "stable") < 1 && Stables.wanted(villageId)) extras.add("stable");
        // [batchA] An infirmary once the town is twenty and its meeting hall stands (Infirmary).
        if (Infirmary.wanted(villageId, folk)) extras.add(Infirmary.STRUCTURE);
        // The courtyard before the board, where the village gathers; and, once the town is big enough
        // to want governing, a hall for whoever leads it, on the great lot behind the board.
        if (VillageBoards.boardOf(villageId) != null && built(villageId, "hall") > 0 && built(villageId, "court") < 1) extras.add("court");
        if (folk >= 16 && built(villageId, "hall") > 0 && built(villageId, "townhall") < 1) extras.add("townhall");
        // [diver] The diver's shed by the water, from the Stone Age with the other trades' buildings (Divers).
        if (Divers.shedWanted(villageId)) extras.add(Divers.SHED);
        // Somewhere to lay the dead, once there are any; another when it is full.
        if (com.jrpetty.mcassistant.village.Ledger.graves(villageId).size() > Graves.room(villageId)) extras.add(0, "graveyard");
        // [batchE] The town's look: the windmill, the bakery, the orchard, the allotments and (Iron Age, or thirty folk) the inn.
        TownLook.wanted(villageId, folk, at, extras, s -> built(villageId, s) < 1);
        // [tech-tree] The academy once the town keeps a scholar; the watermill, the foundry, the clocktower and the aqueduct
        // once its scholars have worked them out (InventionWorks).
        InventionWorks.wanted(villageId, folk, at, extras, s -> built(villageId, s) < 1);
        // [fireworks] The powder hut, out at the edge of the town, once the town takes up fireworks (FireworksMaker): from the
        // Stone Age on, so it is asked for wherever the list stops.
        if (FireworksMaker.hutWanted(villageId)) extras.add(FireworksMaker.STRUCTURE);
        // [library] A library for the town's books, once it is twelve strong (Library).
        if (Library.wanted(villageId, folk) && built(villageId, Library.STRUCTURE) < 1) extras.add(Library.STRUCTURE);
        // [fletcher] The fletcher's hut, once the town keeps a fletcher (Fletchers).
        if (Fletchers.hutWanted(villageId)) extras.add(Fletchers.STRUCTURE);
        // [police] The watch house, once the watch is three strong (WatchHouse): from the Stone Age on.
        if (Police.active() && WatchHouse.wanted(villageId)) extras.add(WatchHouse.STRUCTURE);
        // [identity] What its character wants early, and first: a devout town's chapel, a worldly one's tavern (Ethos.extras).
        Ethos.extras(villageId, folk, at, extras, s -> built(villageId, s) < 1);
        // [cartographer] The map room, once a Stone Age town has scouts or thirty folk: the cartographer's (Cartographers).
        if (Cartographers.wantsMapRoom(villageId) && built(villageId, Cartographers.STRUCTURE) < 1) extras.add(Cartographers.STRUCTURE);
        // [emerald] The Trading Post, once the town trades with the villagers (EmeraldTrader).
        if (EmeraldTrader.postWanted(villageId)) extras.add(EmeraldTrader.POST);
        // [roles-b] The apiary, once a town of twenty keeps a beekeeper (Apiary): out at the edge, its hives brought over.
        if (Apiary.wanted(villageId, folk)) extras.add(Apiary.STRUCTURE);
        // [roles-d] The hunter's lodge, once a town of ten keeps a hunter; the barn, once a town of twelve has its pen and a rancher.
        if (OutdoorBases.lodgeWanted(villageId)) extras.add(OutdoorBases.LODGE);
        if (OutdoorBases.barnWanted(villageId)) extras.add(OutdoorBases.BARN);
        // [roles-e] The wheelwright's shed, once a town of ten has a wagon (or one on the bench).
        if (Wheelwrights.shedWanted(villageId)) extras.add(Wheelwrights.SHED);
        // [trade-world] The harbour office on the bank, and the lighthouse after the pier is out (Harbours).
        Harbours.wanted(villageId, folk, extras);
        if (at == Age.STONE) { homesAndAmenities(villageId, folk, out, extras); return out; }

        if (built(villageId, "workshop") < 1) out.add("workshop");
        // Whatever the headcount: the Iron Age asks for it, and a village
        // that has lost people must still be able to finish its list.
        if (built(villageId, "watchtower") < 1) out.add("watchtower");
        if (built(villageId, "market") < 1) out.add("market");
        String pen = penIfWanted(villageId, folk);
        if (pen != null) out.add(pen);
        // [guard-kit] A smith at work for the watch with no smithy: the smithy with what the age asks for.
        if (built(villageId, "smithy") < 1 && WatchKit.smithWithoutASmithy(villageId)) out.add("smithy");
        // The crafts' buildings come after everything the age itself asks for: a smithy and a
        // shop are what a big Iron Age town has, not what makes it one.
        if (folk >= 16 && built(villageId, "smithy") < 1 && !out.contains("smithy")) extras.add("smithy");
        if (folk >= 18 && built(villageId, "shop") < 1) extras.add("shop");
        // [econ-store] The town store, once the town has outgrown its shop (Store).
        if (built(villageId, Store.STRUCTURE) < 1 && Store.wanted(villageId, folk)) extras.add(Store.STRUCTURE);
        if (folk >= 22 && built(villageId, "brewery") < 1) extras.add("brewery");
        // A town of thirty keeps its savings somewhere safe and lends them to its home-buyers: a bank (Bank).
        if (folk >= Bank.FROM && built(villageId, "bank") < 1 && builtStructure(villageId, "bank") == null && EconomyEra.wantsBank(villageId)) extras.add("bank");   // [eras] from coin, on the market road
        // A museum, once the town has finds worth showing (Museum): its diamonds, fossils, the sea's treasure.
        if (folk >= Museum.FROM_FOLK && built(villageId, "museum") < 1 && Museum.worthAMuseum(villageId)) extras.add("museum");
        // [batchD] A theatre, once the town has players enough to fill its stage (Theatre).
        if (Theatre.wanted(villageId, folk) && built(villageId, Theatre.STRUCTURE) < 1) extras.add(Theatre.STRUCTURE);
        if (Theatre.playhouseWanted(villageId)) extras.add(Theatre.PLAYHOUSE);   // [culture-wonders] the theatre under a roof
        // The Iron Age's best homes: a manor house on a long lot by the square, one for every
        // thirty folk past twenty — six beds each.
        if (folk >= 20 && built(villageId, "manor") < 1 + (folk - 20) / 30 || Homes.wantsAManor(villageId)) extras.add("manor");
        // [batchC] An archery range by the wall, once the town keeps a watch of two or more (Archery).
        if (Archery.wanted(villageId)) extras.add(Archery.STRUCTURE);
        // [disasters] A fire station, once an Iron Age town has had two fires (FireSafety).
        if (FireSafety.wanted(villageId)) extras.add(FireSafety.STATION);
        // [caves] The Delvers' Lodge, once the town keeps a cave team (Lodge).
        if (Lodge.wanted(villageId)) extras.add(Lodge.STRUCTURE);
        // [golems] The golem yard, once the town keeps a golem keeper (Golems).
        if (Golems.yardWanted(villageId)) extras.add(Golems.STRUCTURE);
        // [redstone] The redstone workshop, once the stores hold redstone and quartz (Diamond Age on: Engineers).
        if (Engineers.wantsWorkshop(villageId)) extras.add(Engineers.WORKSHOP);
        if (Smelteries.anotherWanted(villageId)) extras.add("smeltery");          // [second459]
        if (at == Age.IRON) { homesAndAmenities(villageId, folk, out, extras); return out; }

        if (built(villageId, "lighthouse") < 1) out.add("lighthouse");
        if (built(villageId, "chapel") < 1) out.add("chapel");
        if (folk >= 24 && built(villageId, "library") < 1) extras.add("library");
        // [roles-b] The enchanter's own tower, so it no longer shares the library (CraftScale).
        if (folk >= 24 && built(villageId, CraftScale.TOWER) < 1) extras.add(CraftScale.TOWER);
        // And a bell tower on the square, to ring the town's hours.
        if (folk >= 24 && built(villageId, "belltower") < 1) extras.add("belltower");
        if (at == Age.DIAMOND) { homesAndAmenities(villageId, folk, out, extras); return out; }

        if (built(villageId, "gateway") < 1) out.add("gateway");
        homesAndAmenities(villageId, folk, out, extras);   // (the Nether Age: before the great works)
        // And then the great works, one after another for as long as the village stands:
        // a town that has been everywhere its ages lead goes on building.
        out.add(nextGreatWork(villageId));
        return out;
    }

    /** A household waiting for a house and none empty (Homes.wantsAHouse), refreshed with the homes. */
    static final Map<UUID, Boolean> HOUSE_WANTED = new ConcurrentHashMap<>();

    /** What a player asked the elder to build next (Asks.build), until it goes up. */
    private static final Map<UUID, String> REQUESTED = new ConcurrentHashMap<>();

    public static void request(UUID villageId, String structure) {
        REQUESTED.put(villageId, structure);
    }

    /** The building asked for, to the front of the list, if the village would build it at all. */
    private static List<String> requestedFirst(UUID villageId, List<String> out) {
        String asked = REQUESTED.get(villageId);
        // [ages7] A house asked for (a party come for the work, a petition) waits behind the age's own buildings while all but
        // a few have a bed (ageBeforeTheHouse put it there): asked for by every party, it stood at the head of the list for good.
        if ("house".equals(asked) && ageBuildingsFirst(villageId) && ageBuildingBefore(out, "house")) return out;
        if (asked != null && out.remove(asked)) out.add(0, asked);
        return out;
    }

    /** [ages7] Does a building the age asks for stand on the list ahead of this one? */
    private static boolean ageBuildingBefore(List<String> out, String project) {
        int at = out.indexOf(project);
        for (int i = 0; i < at; i++) if (AGE_BUILDINGS.contains(out.get(i)) || WOOD_BUILDINGS.contains(out.get(i))) return true;
        return false;
    }

    /**
     * A bed for everybody. Once what this age asks for is built, the village goes on
     * raising houses for as long as it has more people than its homes have beds. It
     * comes after the age's own buildings, so it never holds the village back, and it
     * means a village always has a home in hand for whoever has none.
     */
    /**
     * The homes it is short of and the amenities it has grown into (the café, the tavern, the
     * crafts' buildings), turn about: a house, then an amenity, then a house. Houses for beds
     * used to come first every time, and a village that grew faster than it built — the long
     * game's, at seventy-four — never got past them to its smithy, café or tavern at all.
     */
    private static void homesAndAmenities(UUID villageId, int folk, List<String> out, List<String> extras) {
        String due = townsDue(villageId, extras);                      // [due431]
        // [tents] With a sixth of the town in tents the homes come first and the amenities wait (a graveyard wanted for the
        // dead excepted): every one of them drew on the timber and stone the next house waited for.
        if (homesFirst(villageId)) {
            boolean yard = !extras.isEmpty() && "graveyard".equals(extras.get(0));
            // [ahead80] But a grown town with fewer than a quarter in tents has one of them going too, the next the council chose:
            // a home, then that. Such a town takes in a household for every house it raises and was never under the line for long,
            // so its smithy, its bank and its library waited for good.
            // [high92] And one with more than that in tents has its turn too, after every four homes: a town of two hundred and
            // twenty, a third of it in tents for two months, had put up forty-three houses and not one shop, tavern or bakery,
            // and the plots kept for them round its square stood empty.
            boolean few = com.jrpetty.mcassistant.village.VillageMath.tentShare(tented(villageId), folk)
                < com.jrpetty.mcassistant.village.VillageMath.DRAW_TENTS_MOST;
            String next = due != null ? due : grown(villageId) && (few || homesInARow(villageId) >= HOMES_TO_ONE)
                ? nextAmenity(villageId, yard ? extras.subList(1, extras.size()) : extras) : null;
            if (next != null && isHome(lastBuilt(villageId)) && crewsAllowed(villageId) == 1) { out.add(next); next = null; }
            housesForBeds(villageId, folk, out);
            if (yard) out.add("graveyard");
            if (next != null) out.add(next);
            return;
        }
        List<String> amenities = voted(villageId, extras);
        if (due != null) { out.add(due); amenities.remove(due); }
        if (!amenities.isEmpty() && "house".equals(lastBuilt(villageId))) {
            out.addAll(amenities);
            housesForBeds(villageId, folk, out);
        } else {
            housesForBeds(villageId, folk, out);
            out.addAll(amenities);
        }
    }

    /** [due431] What a town in debt puts up first when its turn comes: what gives folk work and pays the town its rents and taxes back. */
    private static final List<String> DUE_FIRST = List.of("shop", "tavern", Store.STRUCTURE, "smithy", "bakery", "school", "inn", "cafe", "library", "bank", "townhall", "infirmary");

    /** [due431] The one building each town in debt has coming to it now (townsDue). */
    private static final Map<UUID, String> DUE = new ConcurrentHashMap<>();

    /** [due431] Is this the building a town in debt has coming to it: put up on credit, as its homes are, and not put off for what it owes? */
    static boolean due(@Nullable UUID villageId, @Nullable String project) {
        return villageId != null && project != null && project.equals(DUE.get(villageId));
    }

    /**
     * [due431] The one building of its own a town in debt puts up after every four homes, whatever it owes: booked, owed and paid down
     * like them, and one at a time, so the debt it makes is bounded. A town that borrows to house its folk is never out of debt, and
     * all that was not a home was put off for as long as it owed: a city of three hundred with eighty-six houses had no shop, no
     * tavern, no school and no inn. The kept lots round its square stood empty.
     */
    @Nullable
    private static String townsDue(UUID villageId, List<String> extras) {
        String was = DUE.get(villageId), now = null;
        if (was != null && built(villageId, was) >= 1) dueUp(villageId, CLOCK);                 // [due432] it is up: when
        if (grown(villageId) && TownBudget.pressure(villageId) >= 1 && (homesInARow(villageId) >= HOMES_TO_ONE || dueAgain(villageId))) {
            if (was != null && extras.contains(was) && mayBeDue(villageId, was)) now = was;
            for (String s : DUE_FIRST) if (now == null && extras.contains(s) && mayBeDue(villageId, s)) now = s;
            if (now == null) for (String s : voted(villageId, extras)) if (now == null && mayBeDue(villageId, s)) now = s;
        }
        if (now == null) { DUE.remove(villageId); return null; }
        if (!now.equals(was)) DUE.put(villageId, now);
        if (!open(villageId, now)) DEFERRED.getOrDefault(villageId, Map.of()).remove(now);      // put off for the debt alone
        return now;
    }

    /** [due432] When the last building that was due went up (the world's clock), and how long till the next with nobody in tents. */
    private static final String DUE_UP = "due.up";
    private static final long DUE_EVERY = 2 * 24000L;
    /** [builders439] A big town's is due the day after: a city of three hundred with ten of its own buildings still to come had three weeks of it before it. */
    private static final int BIG_TOWN = 120;

    private static void dueUp(UUID villageId, long at) {
        com.jrpetty.mcassistant.village.Ledger.note(villageId, DUE_UP, Long.toString(at));
    }

    /**
     * [due432] Everybody has a home, and the last building that was due went up two days ago or more: another. A town in debt puts
     * homes up on credit only while folk sleep in tents, so once they were all housed there were no more homes to count four of,
     * and a city of three hundred with a hundred hands to spare would not have laid another block.
     */
    private static boolean dueAgain(UUID villageId) {
        if (homesFirst(villageId)) return false;
        String raw = com.jrpetty.mcassistant.village.Ledger.note(villageId, DUE_UP);
        if (raw == null || raw.isEmpty()) return true;
        try {
            return CLOCK - Long.parseLong(raw) >= (headcount(villageId) >= BIG_TOWN ? DUE_EVERY / 2 : DUE_EVERY);
        } catch (NumberFormatException e) {
            return true;
        }
    }

    /** Tests: the last building that was due went up so long ago. */
    public static void dueUpForTests(UUID villageId, long now, long ago) {
        CLOCK = Math.max(CLOCK, now);
        DUE.remove(villageId);
        dueUp(villageId, CLOCK - ago);
    }

    /** [due431] Not set aside, or only for what the town owes. */
    private static boolean mayBeDue(UUID villageId, String project) {
        return open(villageId, project) || DEFER_WHY.getOrDefault(villageId, Map.of()).getOrDefault(project, "").startsWith(TownBudget.PUT_OFF);
    }

    /** [ahead80] The next amenity the town would put up, of these, in the council's order: the first not set aside; or null. */
    @Nullable
    private static String nextAmenity(UUID villageId, List<String> extras) {
        for (String s : voted(villageId, extras)) if (open(villageId, s)) return s;
        return null;
    }

    private static void housesForBeds(UUID villageId, int folk, List<String> out) {
        // Two children to a bed's worth (they sleep by their family's), and a house started two
        // beds before the last one is taken, not after: a house takes days to go up, and in the
        // long game the village was always a house behind its births.
        int children = 0;
        for (AssistantEntity a : folkOf(villageId)) if (a.isBaby()) children++;
        int need = Math.max(0, folk - children) + (children + 1) / 2;
        if (need + 2 > bedsPlanned(villageId) && !out.contains("house")) out.add("house");
    }

    private static final Map<UUID, long[]> MADE_UP = new ConcurrentHashMap<>();

    /**
     * Plain stone kept back from the village's looks (a building made over, a house rebuilt in
     * stone): in the Stone Age, what the age itself asks for before the Iron Age. A town of sixty
     * spent its stone on new walls as fast as it was quarried and sat a few dozen short of the
     * Iron Age for a fortnight. Stone bricks put by are not held back, and after the Stone Age
     * nothing is.
     */
    public static int stoneHeldBack(UUID villageId) {
        return age(villageId) == Age.STONE
            ? com.jrpetty.mcassistant.village.VillageMath.stoneWanted(Math.min(headcount(villageId), AGE_FOLK)) : 0;
    }

    /** The headcount the ages' stock is sized to, at most (wantsFor). */
    public static final int AGE_FOLK = com.jrpetty.mcassistant.village.VillageMath.AGE_FOLK;

    /** Count the beds afresh next time (a house just made up, or a test that has just built one). */
    public static void recountBeds(UUID villageId) { MADE_UP.remove(villageId); }

    /** [growth5] The tents at the edge of town at the last count of its beds (bedsMadeUp). */
    private static final Map<UUID, Integer> TENTED = new java.util.concurrent.ConcurrentHashMap<>();

    /** [ages7] The tents at the edge of town at the last count of its beds (bedsMadeUp): a bed each, its folk not yet housed. */
    public static int tented(UUID villageId) { return TENTED.getOrDefault(villageId, 0); }

    /** [share103] Folk with no home on the books who have the loan of a bed under somebody else's roof, at the same count. */
    private static final Map<UUID, Integer> LODGING = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * [share103] How many beds' worth of homes the town is short of: its tents, and in a town of forty or more half of the folk
     * who lodge. Once its tents were gone a town of three hundred was short of nothing, by its own count: one crew, a house now
     * and then between a gazebo and a bandstand, and more than half of its folk with no home, some of them sixty days a lodger.
     * (Half: a house takes in up to four friends who'd have waited for one apiece, HouseShares.)
     */
    public static int shortOfHomes(UUID villageId) {
        return tented(villageId) + (headcount(villageId) >= com.jrpetty.mcassistant.village.VillageMath.HOMES_BESIDE_FOLK
            ? LODGING.getOrDefault(villageId, 0) / 2 : 0);
    }

    /** [share103] Tests: so many lodging, as if just counted. */
    public static void lodgingForTests(UUID villageId, int lodging) { LODGING.put(villageId, lodging); }

    /** [tents] Tests: so many tents at the edge, as if just counted. */
    public static void tentedForTests(UUID villageId, int tents) { TENTED.put(villageId, tents); }

    /** Tests: so many beds made up, as if just counted. */
    public static void bedsForTests(UUID villageId, long now, int beds) { MADE_UP.put(villageId, new long[]{ now, beds, 0 }); }

    /**
     * The beds actually made up in the village's houses and barracks, counted from the world (the
     * camp's round the heart and the guest house's left out): "homes for" used to be four a house
     * on paper, whether the house had a bed in it or not. Counted at most once a minute.
     */
    public static int bedsMadeUp(net.minecraft.server.level.ServerLevel level, UUID villageId) {
        long now = level.getGameTime();
        long[] seen = MADE_UP.get(villageId);
        if (seen != null && now - seen[0] < 1200L) return (int) seen[1];
        Village v = get(villageId);
        if (v == null) return 0;
        BlockPos guest = builtAt(villageId, "guesthouse");
        int reach = Math.min(6, Math.max(3, storesRadius(villageId) / 16));
        int cx = v.centre().getX() >> 4, cz = v.centre().getZ() >> 4;
        int n = 0, camp = 0;
        java.util.Set<Long> ground = new java.util.LinkedHashSet<>();
        for (int x = cx - reach; x <= cx + reach; x++) {
            for (int z = cz - reach; z <= cz + reach; z++) ground.add(net.minecraft.world.level.ChunkPos.asLong(x, z));
        }
        // [beds433] And the ground of every home it has built, however far out: six chunks from the heart was all that was looked at, and a
        // city of three hundred with three hundred and ninety-four beds made up counted two hundred, made beds all day that nobody wanted,
        // and thought it had no room for a child. A home on ground not awake yet is counted by its drawing.
        for (com.jrpetty.mcassistant.village.Ledger.Building b : com.jrpetty.mcassistant.village.Ledger.buildings(villageId)) {
            boolean house = b.structure().equals("house");
            if (!house && !b.structure().equals("barracks") && !b.structure().equals("manor") && !b.structure().equals("terrace")
                && !b.structure().equals("flats")) continue;
            int bx = b.anchor().getX() >> 4, bz = b.anchor().getZ() >> 4;
            if (level.getChunkSource().getChunkNow(bx, bz) == null) {
                if (house) n += com.jrpetty.mcassistant.village.VillageMath.BEDS_PER_HOUSE;
                continue;
            }
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) ground.add(net.minecraft.world.level.ChunkPos.asLong(bx + dx, bz + dz));
        }
        {
            for (long c : ground) {
                net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunkSource().getChunkNow(
                    net.minecraft.world.level.ChunkPos.getX(c), net.minecraft.world.level.ChunkPos.getZ(c));
                if (chunk == null) continue;
                for (net.minecraft.world.level.block.entity.BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof net.minecraft.world.level.block.entity.BedBlockEntity)) continue;
                    BlockPos p = be.getBlockPos();
                    net.minecraft.world.level.block.state.BlockState st = level.getBlockState(p);
                    if (!st.hasProperty(net.minecraft.world.level.block.BedBlock.PART)
                        || st.getValue(net.minecraft.world.level.block.BedBlock.PART) != net.minecraft.world.level.block.state.properties.BedPart.HEAD) continue;
                    if (Math.max(Math.abs(p.getX() - v.centre().getX()), Math.abs(p.getZ() - v.centre().getZ()))
                            <= com.jrpetty.mcassistant.VillageSpawner.CAMP_REACH
                            || Settlers.isTent(villageId, p)) {          // [growth5] a tent at the edge: room, not a home either
                        camp++;                                // the camp: room, but not a home
                        continue;
                    }
                    if (guest != null && p.distSqr(guest) <= 100) continue;
                    if (Inn.isInnBed(villageId, p)) continue;     // [batchE] the inn's rooms are the travellers', not a home
                    if (VanillaVillages.theirs(level, p)) continue;   // [emerald] a villager's bed is the villagers'
                    // A bed buried in the ground (a ruin's, a vault's) is nobody's home and nobody sleeps
                    // in it (VillageFolkEntity.bedFit): counted, a mountain town of twenty-five thought
                    // it had four beds more than it had, and built and bought for four fewer.
                    if (buriedBed(level, villageId, p)) continue;
                    n++;
                }
            }
        }
        MADE_UP.put(villageId, new long[]{ now, n, camp });
        TENTED.put(villageId, Settlers.tents(level, villageId));         // [growth5]
        LODGING.put(villageId, Math.max(0, Lodgers.homeless(villageId) - tented(villageId)));   // [share103]
        return n;
    }

    /**
     * A bed down in the ground (a buried ruin's, a vault's), not one in a home: more than eight
     * under the surface over it, and not in anything the village built. The village's own roofs are
     * no ground: under the eaves of a two-storey house, or the ridge of a cottage, a bed is ten or
     * eleven below the top of the roof, and every bed in every house was passed over as buried (a
     * town of fifty-eight with thirty-five beds made up had sixteen folk in them).
     */
    public static boolean buriedBed(net.minecraft.world.level.LevelReader level, UUID villageId, BlockPos p) {
        if (p.getY() >= level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                p.getX(), p.getZ()) - 8) return false;
        Village v = get(villageId);
        if (v != null && Math.max(Math.abs(p.getX() - v.centre().getX()), Math.abs(p.getZ() - v.centre().getZ()))
                    <= com.jrpetty.mcassistant.VillageSpawner.CAMP_REACH
                && Math.abs(p.getY() - v.centre().getY()) <= 3) return false;          // the camp
        return !Land.inABuilding(villageId, p);
    }

    /** Beds the village's homes hold: four a house, six a barracks (the guest house is the player's). */
    public static int bedsPlanned(UUID villageId) {
        return com.jrpetty.mcassistant.village.VillageMath.BEDS_PER_HOUSE * built(villageId, "house")
            + 6 * built(villageId, "barracks") + 6 * built(villageId, "manor")
            + Flats.bedsPlanned(villageId)                          // [flats] nine a block of flats
            + TerraceRows.bedsPlanned(villageId);                   // [house34] every bed of its terraces
    }

    /**
     * What a village builds once it has come through every age: a granary, barracks and
     * a monument, round and round, each on new ground and each asking the stores for more
     * than the last (see {@link #renown}). It is what keeps a finished village growing.
     */
    public static final List<String> GREAT_WORKS = List.of("granary", "barracks", "monument");

    /**
     * Its renown: ten for every great work it has raised, and what its museum has on show, the
     * rarer the more (Museum). It is what the ranks ask for past the Town.
     */
    public static int renown(UUID villageId) {
        return Museum.GREAT_WORK_RENOWN * greatWorks(villageId) + Museum.renown(villageId)
            + Fame.renown(villageId)                                   // [identity] its deeds, its fame, its masters, its traits
            + Perks.renown(villageId)                               // [perks] its wonders of the world, its legacies of glory
            + TownWonders.renown(villageId);                        // [culture-wonders] its own wonders
    }

    /** How many great works this village has raised. */
    public static int greatWorks(UUID villageId) {
        int n = 0;
        for (String g : GREAT_WORKS) n += built(villageId, g);
        return n;
    }

    /**
     * What a place has made of itself, beyond its age: a hamlet, a village, a town, a city, a
     * capital. The ages end at the Nether; the ranks go on asking for more — people, great works,
     * colonies of its own — so a village always has somewhere further to get to.
     */
    public enum Rank {
        HAMLET("a hamlet"), VILLAGE("a village"), TOWN("a town"), CITY("a city"), CAPITAL("a capital");
        public final String label;
        Rank(String label) { this.label = label; }
    }

    public static Rank rank(UUID villageId) {
        int folk = headcount(villageId);
        int renown = renown(villageId);
        int colonies = 0;
        for (String s : BUILT.getOrDefault(villageId, List.of())) if ("colony".equals(s)) colonies++;
        Age age = ageOf(villageId);
        Rank by;
        if (age == Age.NETHER && renown >= 6 * Museum.GREAT_WORK_RENOWN && folk >= 80 && colonies >= 2) by = Rank.CAPITAL;
        else if (age.ordinal() >= Age.DIAMOND.ordinal() && renown >= 2 * Museum.GREAT_WORK_RENOWN && folk >= 50) by = Rank.CITY;
        else if (age.ordinal() >= Age.IRON.ordinal() && folk >= 30) by = Rank.TOWN;
        else if (age.ordinal() >= Age.STONE.ordinal() && folk >= 12) by = Rank.VILLAGE;
        else by = Rank.HAMLET;
        return Fame.lift(villageId, by, age, folk, renown, colonies);   // [identity] renown raises the title too
    }

    /** What the next rank asks for, in words (for the status and the journal). */
    public static String nextRankNote(UUID villageId) {
        return switch (rank(villageId)) {
            case HAMLET -> "a village: the Stone Age and twelve folk";
            case VILLAGE -> "a town: the Iron Age and thirty folk";
            case TOWN -> "a city: the Diamond Age, renown 20 (two great works, or the finds in a museum) and fifty folk";
            case CITY -> "a capital: the Nether Age, renown 60 (six great works, or fewer and a museum), eighty folk and two colonies";
            case CAPITAL -> "nothing higher — every great work adds to its renown";
        };
    }

    /**
     * Once a morning: has the place risen in rank? A rise is told everywhere, the treasury is
     * given a purse for it by the traders who now come further to its market, and the folk
     * remember the day. Kept in the ledger, so it is told once.
     */
    public static void checkRank(net.minecraft.server.level.ServerLevel level, Village v, long day) {
        Rank now = rank(v.id());
        String was = com.jrpetty.mcassistant.village.Ledger.note(v.id(), "rank");
        Rank before = Rank.HAMLET;
        try { if (was != null) before = Rank.valueOf(was); } catch (IllegalArgumentException ignored) { }
        if (now.ordinal() <= before.ordinal()) return;
        com.jrpetty.mcassistant.village.Ledger.note(v.id(), "rank", now.name());
        if (was == null && now.ordinal() <= Rank.VILLAGE.ordinal()) return;   // a new or restored place: nothing to tell
        tell(v.id(), day, name(v.id()) + " has grown into " + now.label);
        for (AssistantEntity a : folkOf(v.id())) {
            if (a instanceof VillageFolkEntity f) f.persona().remember(day, "I saw " + name(v.id()) + " become " + now.label, 6);
        }
        net.minecraft.network.chat.Component line = net.minecraft.network.chat.Component.literal(
            name(v.id()) + " has grown into " + now.label + "!").withStyle(net.minecraft.ChatFormatting.GOLD);
        for (net.minecraft.server.level.ServerPlayer p : level.players()) p.sendSystemMessage(line);
    }

    /** The great work this village raises next. */
    public static String nextGreatWork(UUID villageId) {
        return GREAT_WORKS.get(greatWorks(villageId) % GREAT_WORKS.size());
    }

    /**
     * How many people this village has room for. A village is founded with room for
     * twelve — the founders sleep rough round the heart — and every home it builds is
     * room for five more: the shelter three, the meeting hall six. Two fed folk in work
     * raise a child only while there is room for one, so a village grows exactly as
     * fast as it builds homes, and that is the reason it builds them.
     */
    public static int housing(UUID villageId) {
        // The beds actually made up, in the houses and still at the camp, once they have been counted
        // (bedsMadeUp): the reckoning by buildings said a mountain town of eighty-three had room for
        // eighty-three when it had forty-five beds, so it built no houses and went on having children.
        long[] seen = MADE_UP.get(villageId);
        if (seen != null && seen.length > 2) return (int) (seen[1] + seen[2]);
        return 12 + 5 * built(villageId, "house") + 3 * built(villageId, "shelter") + 6 * built(villageId, "hall")
            + 6 * built(villageId, "barracks") + 6 * built(villageId, "manor")
            + 2 * com.jrpetty.mcassistant.village.Ledger.grownCount(villageId)
            + Flats.bedsPlanned(villageId)                          // [flats]
            + TerraceRows.bedsPlanned(villageId);                   // [house34]
    }

    /**
     * Food the stores must hold before anybody raises a child: a day's meals for
     * everybody already here. Children are raised out of what is put by, not out
     * of the last loaf. Three real-terrain villages grew from twelve to twenty-five
     * and thirty while their stores fell from a hundred and twenty to eight: every
     * surplus became a child, the stores never reached what the Wood Age asks for,
     * and a forest village of forty-one with eight buildings never left it.
     */
    public static int larderForBirth(UUID villageId) {
        return com.jrpetty.mcassistant.village.VillageMath.larderForBirth(headcount(villageId));
    }

    /** Every village's folk, together: what the whole world holds. */
    public static int worldHeadcount() {
        int n = 0;
        for (Village v : every()) n += headcount(v.id());
        return n;
    }

    /** Whether the village is growing and, if not, what it is waiting for. */
    public static String growthNote(net.minecraft.server.level.ServerLevel level, UUID villageId) {
        int folk = headcount(villageId);
        if (folk >= com.jrpetty.mcassistant.AssistantConfig.villageGrowthCap()) return "no — at the cap";
        if (worldHeadcount() >= com.jrpetty.mcassistant.AssistantConfig.villageWorldCap()) {
            return "no — the world holds as many folk as it may (villageWorldCap)";
        }
        double tents = Settlers.tentShare(villageId);                      // [tents]
        if (tents > com.jrpetty.mcassistant.village.VillageMath.DRAW_TENTS_MOST) {
            return "no — " + tented(villageId) + " of its " + folk + " folk are in tents at the edge, and houses come first"
                + (tents > com.jrpetty.mcassistant.village.VillageMath.TRICKLE_TENTS_MOST ? "" : " (a lone newcomer now and then, a child only to a household with a house)");
        }
        if (folk >= housing(villageId)) return "no — every home is full, a house comes first";
        Village v = get(villageId);
        if (v == null) return "no";
        int food = stock(level, v.centre(), Task.FOOD, storesRadius(villageId));
        int want = larderForBirth(villageId);
        int content = Contentment.score(villageId);
        int plenty = want * (content >= 70 ? 3 : content >= 50 ? 4 : 5) / 5;
        // [economy] The fields against the mouths (Larder): a full larder is not enough if less is grown than eaten.
        Larder.Verdict fed = Larder.oneMore(villageId, food);
        if (!fed.yes() && food >= Math.max(4, want * 2 / 5)) return "no — " + fed.why();
        if (food >= plenty) return "yes, the village being " + Contentment.word(content);
        int lean = Math.max(4, want * 2 / 5);
        if (food >= lean) return "slowly — lean times: " + food + " food put by, " + plenty + " would be plenty";
        return "no — the stores hold " + food + " food and even lean times need " + lean + " put by";
    }

    /** Why the village wants the building it wants next, in a line a player can read. */
    public static String whyBuild(UUID villageId, @Nullable String project) {
        if (project == null) return "nothing for now — the village is gathering what its age asks for";
        String war = WarWorks.whyBuild(villageId, project);        // [war-prep] the defences, on a war footing
        if (war != null) return war;
        String wonder = Wonders.why(project);                      // [perks] a wonder of the world
        if (wonder != null) return wonder;
        String invented = InventionWorks.why(villageId, project);  // [tech-tree] the academy, and what the scholars worked out
        if (invented != null) return invented;
        int folk = headcount(villageId);
        return switch (project) {
            case "guesthouse" -> {
                com.jrpetty.mcassistant.village.Chronicle.Guest g = com.jrpetty.mcassistant.village.Chronicle.awaitingAHouse(villageId);
                yield "a house for " + (g == null ? "an honoured guest" : g.name) + ", the village's honoured guest";
            }
            case "knightmanor", "knighthall" -> KnightManors.why(villageId, project);   // [civic-land] the land it granted a knight
            case "storage" -> "a storehouse, so what is gathered has somewhere to go";
            case "storehouse" -> "the Village Storehouse in the storehouse shed, so the whole village keeps its goods in one place";
            case "shelter" -> "a shelter, somewhere to wait out the first nights";
            case "house" -> "a house: " + folk + " live here and there is room for " + housing(villageId)
                + ", and nobody is born without room";
            case "well" -> "a well at the heart, the mark of a village rather than a camp";
            case "fortify" -> "a low wall round the square and an arch over each road into it: somewhere to stand together when the bell rings";
            case "smeltery" -> "a smeltery, three furnaces for the ore the mines bring up";
            case "hall" -> "a meeting hall, which a village must have before the Iron Age";
            case "townhall" -> "a hall for whoever leads us: the best and biggest building in the town, where the leader lives and the council sits";
            case "court" -> "a paved courtyard before the board, where the village gathers: the morning assembly, weddings, elections";
            case "workshop" -> "a workshop, where iron becomes tools";
            case "watchtower" -> "a watchtower, to see trouble coming";
            case "lighthouse" -> "a lighthouse, so anyone out after dark can find the way home";
            case "pen" -> "a pen, for the rancher's herd";
            case "stable" -> "a stable for the village's horses: four stalls, hay and water, so the couriers and scouts can ride";
            case "market" -> "a market, stalls under one roof for what the village makes";
            case "chapel" -> "a chapel, which the Diamond Age asks for";
            case "cafe" -> "a café, where folk can sit down to a drink and a bite on their break";
            case "restaurant" -> DiningPlaces.why(villageId);      // [dining]
            case "tavern" -> "a tavern, for the evenings: a fire, a tune and a story";
            case "graveyard" -> "a graveyard, to lay our dead to rest";
            case "smithy" -> "a smithy, for the watch's armour and the miners' picks";
            case "shop" -> "a shop, to sell what the village's crafts make";
            case "store" -> Store.why(villageId);                  // [econ-store]
            case "bank" -> "a bank, " + folk + " folk's savings kept safe behind iron bars, and lent to households buying their houses";
            case "brewery" -> "a brewery, for the brewer's potions";
            case "library" -> "a library, where the enchanter keeps its books";
            case "school" -> School.why(villageId);
            case "auction" -> Auctions.why(villageId);             // [fleet]
            case "fountain" -> "a fountain on the square, now that the village builds in stone";
            case "park" -> "a park among the homes, a fountain and benches: somewhere to sit of an evening, now the town has "
                + folk + " folk";
            case "manor" -> "a manor house, six beds under a slate roof: the best homes a town of the Iron Age has";
            case "flats" -> Flats.why(villageId);                  // [flats]
            case "terrace", "terrace2", "terrace3", "terrace4", "terrace5" -> TerraceRows.why(villageId, project);   // [house34]
            case "pitch" -> Pitch.why(villageId);                  // [batchC]
            case "garden" -> Monuments.why(villageId);             // [featbuild] a statue garden to its notable folk
            case "range" -> Archery.why(villageId);                // [batchC]
            case "belltower" -> "a bell tower on the square, to ring the hours of a Diamond Age town";
            case "gateway" -> "a gateway of obsidian, the way out of the world the Nether Age is named for";
            case "granary" -> "a granary (great work " + (greatWorks(villageId) + 1) + "): a town that has come through every age goes on building";
            case "barracks" -> "barracks (great work " + (greatWorks(villageId) + 1) + "), room for six more and a home for the watch";
            case "monument" -> "a monument (great work " + (greatWorks(villageId) + 1) + ") to how far the village has come";
            case "museum" -> "a museum, to put the town's rare finds on show and keep its chronicle as books";
            case "infirmary" -> Infirmary.why(villageId);          // [batchA]
            case "lodge" -> Lodge.why(villageId);                  // [caves]
            case "fletcher" -> Fletchers.why(villageId);           // [fletcher]
            case "golemyard" -> Golems.why(villageId);             // [golems]
            case "watchhouse" -> WatchHouse.why(villageId);        // [police]
            case "stockade" -> Prisoners.stockadeWhy(villageId);   // [war-after]
            case "jailhouse" -> Jail.why(villageId);               // [wpe]
            case "courthouse" -> Assize.courthouseWhy(villageId);  // [wpe]
            case "powderhut" -> FireworksMaker.why(villageId);     // [fireworks]
            case "maproom" -> Cartographers.why(villageId);        // [cartographer]
            case "tradingpost" -> EmeraldTrader.why(villageId);    // [emerald]
            case "divershed" -> Divers.shedWhy(villageId);         // [diver]
            case "redstoneworks" -> Engineers.why(villageId);      // [redstone]
            case "huntlodge", "barn" -> OutdoorBases.why(project);   // [roles-d]
            case "wheelwright" -> Wheelwrights.why();                // [roles-e]
            case "harbour", "seamark" -> Harbours.why(villageId, project);   // [trade-world]
            case "theatre" -> Theatre.why(villageId);             // [batchD]
            case "playhouse" -> Theatre.playhouseWhy(villageId);  // [culture-wonders]
            case "minster", "belfry", "amphitheatre" -> TownWonders.Kind.of(project).name + ", the town's own wonder";   // [culture-wonders]
            case "windmill", "bakery", "inn", "orchard", "allotments" -> TownLook.why(villageId, project);   // [batchE]
            case "postoffice" -> Post.why(villageId);                     // [batchF]
            case "statue" -> PublicFund.why(villageId);                   // [batchF]
            case "firestation" -> FireSafety.why(villageId);              // [disasters]
            case "townlibrary" -> Library.why(villageId);                 // [library]
            case "apiary" -> "an apiary out at the edge of the town: the beekeeper's hives in a fenced garden, and a honey house "
                + "where the spare comb is dipped into candles";                  // [roles-b]
            case "enchanter" -> "a tower for the enchanter: its table in a ring of bookshelves, so it no longer shares the library";   // [roles-b]
            default -> "the " + project;
        };
    }

    /** A pen, once the place is big enough to keep a rancher — but LAST, after
     *  everything an age actually asks for. It used to sit ahead of the
     *  workshop and the watchtower, and its fences were never made, so a
     *  village of fourteen could never finish the Iron Age. */
    @Nullable
    private static String penIfWanted(UUID villageId, int folk) {
        return folk >= 14 && built(villageId, "pen") < 1 ? "pen" : null;
    }

    // ---- who is baking ----

    private static final Map<UUID, Long> LAST_BAKE = new ConcurrentHashMap<>();

    /** One bread errand at a time for the whole village: a dozen idle hands at
     *  the heart at dusk would otherwise all walk to the same chest for the
     *  same wheat. */
    public static boolean mayBake(UUID villageId, long gameTime) {
        return gameTime - LAST_BAKE.getOrDefault(villageId, -1200L) >= 1200L;
    }

    public static void noteBake(UUID villageId, long gameTime) {
        LAST_BAKE.put(villageId, gameTime);
    }

    // ---- who is raising the town's buildings ----

    /** A hand raising one of the town's buildings: the project it is on (null till it settles on one),
     *  when it took the post, and when it last got anywhere. */
    private static final class Crew {
        final UUID folk;
        final long started;
        volatile String project;
        volatile long since;

        Crew(UUID folk, long now) {
            this.folk = folk;
            this.started = now;
            this.since = now;
        }
    }

    /** Each town's building crews, by the hand leading each. */
    private static final Map<UUID, Map<UUID, Crew>> CREWS = new ConcurrentHashMap<>();
    private static final long LEAD_TERM = 6000L;      // five minutes without progress

    /** The town's crews still at it: a lead five minutes without progress, dead or gone gives its post up. */
    private static Map<UUID, Crew> crews(UUID villageId, long now) {
        Map<UUID, Crew> m = CREWS.computeIfAbsent(villageId, k -> new ConcurrentHashMap<>());
        m.values().removeIf(c -> now - c.since >= LEAD_TERM || !livesHere(villageId, c.folk));
        return m;
    }

    /**
     * Is this hand one of those raising the village's buildings? A hand that leads a crew stays its
     * lead: its pack is where the timber, the chests and the ladders pile up over several visits, so
     * the next volunteer must not start again from nothing with a pack of its own. While the town has
     * a crew to spare (crewsAllowed) the first to ask takes one. The post passes on when the lead dies,
     * is nowhere to be found, or five minutes go by without it getting anywhere.
     */
    public static boolean isLead(UUID villageId, UUID me, long now) {
        Map<UUID, Crew> m = crews(villageId, now);
        if (m.containsKey(me)) return true;
        if (m.size() >= crewsAllowed(villageId)) return false;
        m.put(me, new Crew(me, now));
        return true;
    }

    /** The hand that has led a building longest just now, or null (the one idle hands go to help). */
    @Nullable
    public static UUID currentLead(UUID villageId, long now) {
        Crew best = null;
        for (Crew c : crews(villageId, now).values()) if (best == null || c.started < best.started) best = c;
        return best == null ? null : best.folk;
    }

    /** Every crew is in other living hands just now, and none is this one's. */
    public static boolean ledByAnother(UUID villageId, UUID me, long now) {
        Map<UUID, Crew> m = crews(villageId, now);
        return !m.containsKey(me) && m.size() >= crewsAllowed(villageId);
    }

    /** Is this hand leading one of the town's buildings right now (without taking a post if one is free)? */
    public static boolean holdsTheLead(UUID villageId, UUID me, long now) {
        Map<UUID, Crew> m = CREWS.get(villageId);
        Crew c = m == null ? null : m.get(me);
        return c != null && now - c.since < LEAD_TERM;
    }

    /** [became99] What this hand leads the building of, said plainly without its article ("smithy", "Great Forge"); "" for nothing. */
    static String buildingOf(UUID villageId, UUID me) {
        Map<UUID, Crew> m = CREWS.get(villageId);
        Crew c = m == null ? null : m.get(me);
        if (c == null || c.project == null || c.project.isEmpty()) return "";
        String s = FireBrigade.named(c.project);
        return s.startsWith("the ") ? s.substring(4) : s;
    }

    /** [minersdry] This hand gives its post as a lead up (called back to its own work): the building passes to the next hand. */
    public static void leaveTheLead(UUID villageId, UUID me) {
        Map<UUID, Crew> m = CREWS.get(villageId);
        if (m != null) m.remove(me);
    }

    /** [restart432] Tests: the world closed and opened again, as far as this town's buildings under way go. */
    public static void closedForTests(UUID villageId) {
        SITES.remove(villageId);
        LOT_TAKEN.remove(villageId);
        CREWS.remove(villageId);
    }

    /** Is it leading one of its town's buildings just now? */
    static boolean holdsTheLeadOf(AssistantEntity f) {
        return f.ownerId() != null && holdsTheLead(f.ownerId(), f.getUUID(), f.level().getGameTime());
    }

    /** [restart432] What this hand's crew is on, or "". */
    static String leading(UUID villageId, UUID me) {
        Map<UUID, Crew> m = CREWS.get(villageId);
        Crew c = m == null ? null : m.get(me);
        return c == null || c.project == null ? "" : c.project;
    }

    /** [restart432] The world open again: a hand that was raising a building when it closed has its post back, unless another has it by now. */
    static boolean leadAgain(UUID villageId, UUID me, String project, long now) {
        if (project.isEmpty() || built(villageId, project) > 0 && !HomeSites.isHouse(project) && !TerraceRows.isRow(project)) return false;
        Map<UUID, Crew> m = CREWS.computeIfAbsent(villageId, k -> new ConcurrentHashMap<>());
        for (Crew c : m.values()) if (!c.folk.equals(me) && project.equals(c.project)) return false;
        Crew c = new Crew(me, now);
        c.project = project;
        m.put(me, c);
        return true;
    }

    /** [restart432] Who is raising what just now, for the town's books: "Sage on the shop; Hazel on the house". */
    public static String raisingNow(UUID villageId, long now) {
        StringBuilder sb = new StringBuilder();
        for (Crew c : new ArrayList<>(crews(villageId, now).values())) {
            if (c.project == null) continue;
            String who = null;
            for (AssistantEntity a : folkOf(villageId)) if (a.getUUID().equals(c.folk)) who = a.displayNameCap();
            if (who != null) sb.append(sb.length() == 0 ? "" : "; ").append(who).append(" on ").append(spoken(HomeSites.drawing(c.project)));
        }
        return sb.toString();
    }

    /** The lead got somewhere — a load drawn, a fixture crafted: the term restarts. */
    public static void leadProgress(UUID villageId, UUID me, long now) {
        Map<UUID, Crew> m = CREWS.get(villageId);
        Crew c = m == null ? null : m.get(me);
        if (c != null) c.since = now;
    }

    /**
     * The building this hand is to raise: the one its crew is on, while the town still wants it and it
     * is not set aside; else the first the town wants that no other crew is raising. Two crews never
     * raise the same building.
     */
    @Nullable
    public static String projectFor(UUID villageId, UUID me) {
        Map<UUID, Crew> m = CREWS.get(villageId);
        Crew mine = m == null ? null : m.get(me);
        List<String> wanted = HomeSites.beside(villageId, projectsWanted(villageId));   // [homes97] the houses beside the first
        if (mine != null && mine.project != null && wanted.contains(mine.project) && open(villageId, mine.project)) return mine.project;
        java.util.Set<String> taken = new java.util.HashSet<>();
        if (m != null) for (Crew c : m.values()) if (!c.folk.equals(me) && c.project != null) taken.add(c.project);
        for (String p : wanted) if (open(villageId, p) && !taken.contains(p)) return p;
        return null;
    }

    /**
     * [growth22] Is this hand back at a building its crew has begun (its lot kept, the lead still its own)? Coming back to it
     * is no new project, and waits for no gap between projects: a lead taken off its building (its rations, a fight, a new
     * trade) stood "not due yet" for the town's whole gap every time, and a hill house, with the earth under its floor and its
     * footing to lay as well, went up over days.
     */
    public static boolean resuming(UUID villageId, UUID me, long now) {
        Map<UUID, Crew> m = CREWS.get(villageId);
        Crew c = m == null ? null : m.get(me);
        if (c == null || c.project == null || now - c.since >= LEAD_TERM) return false;
        Map<String, Site> pending = SITES.get(villageId);
        return pending != null && pending.containsKey(c.project) && open(villageId, c.project);
    }

    /**
     * [growth22] Is this hand raising one of the town's buildings: a build in hand, or the lead of a crew on one? The bell,
     * the crier's round and the like pass it over: a builder sent to cry the news had its building taken out of its hands
     * (its jobs cleared), and the hill house it was raising stood two thirds done until the town's gap brought it back.
     */
    public static boolean raising(AssistantEntity f) {
        Job j = f.peekJob();
        if (j != null && j.type() == Job.Type.BUILD) return true;
        UUID v = f.ownerId();
        return v != null && holdsTheLead(v, f.getUUID(), f.level().getGameTime());
    }

    /** This hand's crew is on this building now. */
    public static void leadOn(UUID villageId, UUID me, String project) {
        Map<UUID, Crew> m = CREWS.get(villageId);
        Crew c = m == null ? null : m.get(me);
        if (c != null) c.project = project;
    }

    /** The building is up, or its lot given up: the crew on it is free for the next. */
    static void crewDone(UUID villageId, String project) {               // [admin] package: AdminTools.unstick resets crews
        Map<UUID, Crew> m = CREWS.get(villageId);
        if (m == null) return;
        boolean any = m.values().removeIf(c -> project.equals(c.project));
        if (!any && m.size() == 1) m.clear();          // the one crew there was, whatever it called its building
    }

    /** Tests and the books: the buildings going up now, a line each. */
    public static List<String> crewsReport(UUID villageId, long now) {
        List<String> out = new ArrayList<>();
        for (Crew c : crews(villageId, now).values()) out.add(c.folk + " on " + c.project);
        return out;
    }

    private static boolean livesHere(UUID villageId, UUID folk) {
        for (AssistantEntity a : AssistantEntity.allFor(villageId)) {
            if (a.isAlive() && a.getUUID().equals(folk)) return true;
        }
        return false;
    }

    // ---- where the buildings go ----

    /** Where a building goes: the spot it is centred on, which way it faces
     *  (its door is on the heart's side), and — for a wall — how big a ring. */
    public record Site(BlockPos anchor, net.minecraft.core.Direction facing, int radius) {}

    private static final Map<UUID, Map<String, Site>> SITES = new ConcurrentHashMap<>();

    /** The buildings this village is putting up now: their sites, by structure. */
    public static Map<String, Site> sitesOf(UUID villageId) {
        Map<String, Site> s = SITES.get(villageId);
        return s == null ? Map.of() : Map.copyOf(s);
    }
    /** Which squares of the town plan are spoken for (TownPlan.cellKey): chosen for a project or built on. */
    private static final Map<UUID, java.util.Set<Long>> LOT_TAKEN = new ConcurrentHashMap<>();
    /** Lots the builders found they could not get to, as the column of the lot's middle. */
    private static final Map<UUID, java.util.Set<Long>> BAD_LOTS = new ConcurrentHashMap<>();
    /** The most a lot's ground may stand above or below the ground at the heart. */
    private static final int LOT_RISE = 12;
    /** How many times round its lots a village has been without finding one. Each
     *  lap lets the ground be a little rougher, so a village founded on a
     *  mountainside is not left without a storehouse for ever. */
    private static final Map<UUID, Integer> LAPS = new ConcurrentHashMap<>();

    /** [ages7] Since when the storehouse shed has looked for a lot and found none (siteFor): half a day, then it takes its
     *  lot by the heart whose ground the plain is still levelling, and waits on that ground there. */
    private static final Map<UUID, Long> SHED_LOOKING = new ConcurrentHashMap<>();
    static final long SHED_PATIENCE = 12000L;

    /** [ages7] How much earth the plain has still to move on a box: each other column's distance from the plain's level. */
    /** [home420] How far before a house's door its street's ground is levelled with its lot's. */
    private static final int HOME_FRONT = 5;

    private static int plainWork(net.minecraft.server.level.ServerLevel level, UUID villageId, int x0, int z0, int x1, int z1) {
        int work = 0;
        for (int x = x0; x <= x1; x += 2) for (int z = z0; z <= z1; z += 2) {
            int t = TownPlain.targetAt(villageId, x, z);
            if (t == Integer.MIN_VALUE || !Arrived.here(level, x >> 4, z >> 4)) continue;
            work += Math.abs(com.jrpetty.mcassistant.entity.goal.BuildGoal.groundTop(level, x, z) - 1 - t);
        }
        return work;
    }

    // ---- the stores ----

    /** Where the first of each kind of building went up (the storehouse, the smeltery). Memory
     *  only, like the rest of the register: the folk carry it over a restart. */
    private static final Map<UUID, Map<String, BlockPos>> BUILT_AT = new ConcurrentHashMap<>();

    @Nullable
    public static BlockPos builtAt(UUID villageId, String structure) {
        Map<String, BlockPos> m = BUILT_AT.get(villageId);
        BlockPos at = m == null ? null : m.get(structure);
        if (at != null) return at;
        // After a restart: the ledger (which the world keeps) knows where everything stands.
        for (com.jrpetty.mcassistant.village.Ledger.Building b : com.jrpetty.mcassistant.village.Ledger.buildings(villageId)) {
            if (b.structure().equals(structure)) return b.anchor();
        }
        return null;
    }

    /** Where a building of this kind stands and which way round, from the ledger, or null. */
    @Nullable
    public static com.jrpetty.mcassistant.village.Ledger.Building builtStructure(UUID villageId, String structure) {
        for (com.jrpetty.mcassistant.village.Ledger.Building b : com.jrpetty.mcassistant.village.Ledger.buildings(villageId)) {
            if (b.structure().equals(structure)) return b;
        }
        return null;
    }

    /** Put back where a building stands, from what a folk remembers (the first to load wins). */
    public static void rememberBuiltAt(UUID villageId, String structure, BlockPos at) {
        BlockPos kept = at.immutable();
        if (opening) PUT_BACK.add(() -> BUILT_AT.computeIfAbsent(villageId, k -> new ConcurrentHashMap<>()).putIfAbsent(structure, kept));
        BUILT_AT.computeIfAbsent(villageId, k -> new ConcurrentHashMap<>()).putIfAbsent(structure, kept);
    }

    /** [econ32c] Tests: the sites of the buildings going up forgotten, as a restart forgets them. */
    public static void forgetSitesForTests(UUID villageId) {
        SITES.remove(villageId);
        LOT_TAKEN.remove(villageId);
    }

    /** [biggrow] A business moved into new premises of its kind (entity/BigPremises): they are where its kind stands now. */
    public static void movedTo(UUID villageId, String structure, BlockPos at) {
        BUILT_AT.computeIfAbsent(villageId, k -> new ConcurrentHashMap<>()).put(structure, at.immutable());
    }

    /** [next467] One of its buildings given up, to be taken down ({@link NextTown}): off what it has built, and it may want another. */
    static void unbuilt(UUID villageId, String structure, BlockPos at) {
        List<String> built = BUILT.get(villageId);
        int i = built == null ? -1 : built.lastIndexOf(structure);
        if (i >= 0) built.remove(i);
        Map<String, BlockPos> where = BUILT_AT.get(villageId);
        if (where == null || !at.equals(where.get(structure))) return;
        where.remove(structure);
        for (com.jrpetty.mcassistant.village.Ledger.Building b : com.jrpetty.mcassistant.village.Ledger.buildings(villageId)) if (b.structure().equals(structure) && !b.anchor().equals(at)) { where.put(structure, b.anchor()); return; }
    }

    /** Tests: say where a building stands. */
    public static void builtAtForTests(UUID villageId, String structure, BlockPos at) {
        BUILT_AT.computeIfAbsent(villageId, k -> new ConcurrentHashMap<>()).put(structure, at.immutable());
    }

    /** How far round the heart the village's own stores are: the square, and the storehouse,
     *  granary, market and workshop that face it (village/TownPlan). */
    public static final int STORE_AREA = 30;

    /** Is this one of the stores at the heart (not a field's chest, not a mine's)? */
    public static boolean inStoreArea(UUID villageId, BlockPos pos) {
        Village v = get(villageId);
        if (v == null) return false;
        return Math.max(Math.abs(pos.getX() - v.centre().getX()), Math.abs(pos.getZ() - v.centre().getZ())) <= STORE_AREA
            && Math.abs(pos.getY() - v.centre().getY()) <= 16;
    }

    /**
     * The village's stores at its heart, in the order they are filled: the storehouse's own
     * chests first, then the founding chest at the heart, then the other stores round the
     * square (the granary, the market, the workshop). Never the player's guest house.
     */
    public static List<BlockPos> storeChests(net.minecraft.server.level.ServerLevel level, UUID villageId) {
        Village v = get(villageId);
        if (v == null) return List.of();
        BlockPos house = builtAt(villageId, "storage");
        List<BlockPos> out = new ArrayList<>();
        // A worker's production chest near the heart is its own, not the stores': the couriers empty
        // it, and nothing of the stores' is put into it.
        java.util.Set<Long> inUse = VillageFolkEntity.chestsInUse(villageId);
        boolean before = ZoneChests.askAs(true);
        try {
            for (ZoneChests.Found f : ZoneChests.around(level, v.centre(), STORE_AREA, 16)) {
                if (!f.stillThere() || !ZoneChests.isStashable(f)) continue;
                if (inAGuestHouse(villageId, f.pos())) continue;
                if (Homes.inAHome(villageId, f.pos())) continue;          // a household's own chest (Homes)
                if (WarWorks.inArmoury(villageId, f.pos())) continue;     // [war-prep] the armoury's racks are not the stores
                if (inUse.contains(f.pos().asLong())) continue;
                out.add(f.pos().immutable());
            }
        } finally {
            ZoneChests.askAs(before);
        }
        // [redstone] The engineer's sorter's chests are the stores wherever its line runs (it may reach past the store area).
        for (BlockPos p : Engineers.sortedChests(level, villageId)) if (!out.contains(p)) out.add(p);
        BlockPos heart = v.centre();
        BlockPos store = Storehouses.doorFor(level, villageId);
        // [soak6] The town's storehouse is its stores wherever its plan put the shed: one sixty blocks out was passed over (the
        // store area is thirty), and the market's goods in it were nobody's to sell to the traders or to take for the works.
        if (store != null && !out.contains(store) && Arrived.at(level, store)) out.add(store);
        out.sort(java.util.Comparator.<BlockPos>comparingInt(p -> p.equals(store) ? -1 : house != null && p.distSqr(house) <= 36 ? 0 : 1)
            .thenComparingDouble(p -> p.distSqr(heart)));
        return out;
    }

    private static final Map<UUID, long[]> HAS_STORES = new ConcurrentHashMap<>();

    /** The stores have just changed (a first chest set down): ask again next time. */
    public static void forgetStores(UUID villageId) {
        HAS_STORES.remove(villageId);
    }

    /**
     * Has the village any stores at all — its Village Storehouse, or chests at its heart?
     * Once it has, its folk keep everything there and set no chest of their own on their
     * plots (JobSpec). Looked at once in ten seconds.
     */
    public static boolean hasStores(net.minecraft.server.level.ServerLevel level, UUID villageId) {
        if (Storehouses.stands(villageId)) return true;
        long now = level.getGameTime();
        long[] seen = HAS_STORES.get(villageId);
        if (seen != null && now - seen[0] < 200L && now >= seen[0]) return seen[1] != 0L;
        boolean has = !storeChests(level, villageId).isEmpty();
        HAS_STORES.put(villageId, new long[]{ now, has ? 1L : 0L });
        return has;
    }

    /** Where a load for the stores goes: the first store with an empty slot, or null if every one is full. */
    @Nullable
    public static BlockPos depot(net.minecraft.server.level.ServerLevel level, UUID villageId) {
        for (BlockPos p : storeChests(level, villageId)) {
            if (!(level.getBlockEntity(p) instanceof net.minecraft.world.Container c)) continue;
            for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).isEmpty()) return p;
        }
        BlockPos grown = growStores(level, villageId);
        if (grown != null || !clearRubbish(level, villageId)) return grown;
        for (BlockPos p : storeChests(level, villageId)) {
            if (!(level.getBlockEntity(p) instanceof net.minecraft.world.Container c)) continue;
            for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).isEmpty()) return p;
        }
        return null;
    }

    private static final Map<UUID, Long> CLEARED = new ConcurrentHashMap<>();

    /** What the stores keep of the rubbish (any more goes out): dirt, gravel, rough stone and the like. */
    private static final Map<net.minecraft.world.item.Item, Integer> RUBBISH = Map.ofEntries(
        Map.entry(net.minecraft.world.item.Items.DIRT, 16), Map.entry(net.minecraft.world.item.Items.COARSE_DIRT, 0),
        Map.entry(net.minecraft.world.item.Items.ROOTED_DIRT, 0), Map.entry(net.minecraft.world.item.Items.GRAVEL, 32),
        Map.entry(net.minecraft.world.item.Items.ANDESITE, 64), Map.entry(net.minecraft.world.item.Items.DIORITE, 64),
        Map.entry(net.minecraft.world.item.Items.GRANITE, 64), Map.entry(net.minecraft.world.item.Items.TUFF, 0),
        Map.entry(net.minecraft.world.item.Items.CALCITE, 0), Map.entry(net.minecraft.world.item.Items.COBBLED_DEEPSLATE, 64),
        Map.entry(net.minecraft.world.item.Items.ROTTEN_FLESH, 0), Map.entry(net.minecraft.world.item.Items.POISONOUS_POTATO, 0),
        Map.entry(net.minecraft.world.item.Items.SPIDER_EYE, 8), Map.entry(net.minecraft.world.item.Items.STICK, 64));

    /**
     * Every store full and no timber for another chest: the rubbish goes out (dirt, gravel, spare
     * rough stone, rotten flesh), past a handful of each, so the harvest has somewhere to go. A
     * town's stores filled with what the miners and levellers brought in, the farmers had nowhere to
     * put their crops, and the village starved with full packs. Returns whether room was made.
     */
    static boolean clearRubbish(net.minecraft.server.level.ServerLevel level, UUID villageId) {
        long now = level.getGameTime();
        if (now - CLEARED.getOrDefault(villageId, -100000L) < 600L) return false;
        CLEARED.put(villageId, now);
        Map<net.minecraft.world.item.Item, Integer> seen = new HashMap<>();
        int freed = 0;
        for (BlockPos p : storeChests(level, villageId)) {
            if (!(level.getBlockEntity(p) instanceof net.minecraft.world.Container c)) continue;
            for (int i = 0; i < c.getContainerSize(); i++) {
                net.minecraft.world.item.ItemStack st = c.getItem(i);
                Integer keep = st.isEmpty() ? null : RUBBISH.get(st.getItem());
                if (keep == null) continue;
                int had = seen.merge(st.getItem(), st.getCount(), Integer::sum);
                int over = Math.min(st.getCount(), had - keep);
                if (over <= 0) continue;
                st.shrink(over);
                if (st.isEmpty()) { c.setItem(i, net.minecraft.world.item.ItemStack.EMPTY); freed++; }
            }
            c.setChanged();
        }
        if (freed > 0) tell(villageId, now / 24000L, "the stores were full: the rubbish went out to make room for the harvest");
        return freed > 0;
    }

    /** The village's colour (its guards' tabards, the tailor's boots): the client's banner colours. */
    private static final int[] COLOURS = { 0x324C9C, 0x9C2A2E, 0x2E7044, 0x5E3A86, 0x2A2A32, 0x22777E, 0xA65A22 };

    public static int colour(UUID villageId) {
        return COLOURS[Math.floorMod(Math.floorMod(villageId.hashCode(), 64), COLOURS.length)];
    }

    private static final Map<UUID, Long> GREW = new ConcurrentHashMap<>();

    /**
     * Every store full: another chest, set down beside the others in the storehouse (or by the
     * heart while there is none), of eight planks or two logs out of the stores themselves. The
     * carriers used to stand by a full storehouse saying it needed another chest, and the stores
     * dropped what would not fit on the ground at the heart. Returns the new chest, or null.
     */
    @Nullable
    public static BlockPos growStores(net.minecraft.server.level.ServerLevel level, UUID villageId) {
        long now = level.getGameTime();
        if (now - GREW.getOrDefault(villageId, -100000L) < 200L) return null;
        GREW.put(villageId, now);
        Village v = get(villageId);
        if (v == null) return null;
        List<BlockPos> chests = storeChests(level, villageId);
        if (chests.size() >= 64) return null;
        BlockPos spot = null;
        for (BlockPos c : chests) {
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos p = c.relative(d);
                if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()
                        && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)
                        && CivicSites.chestSpotOk(level, p)) {                       // [convert] never in a doorway or on a path
                    spot = p;
                    break;
                }
            }
            if (spot != null) break;
        }
        if (spot == null) {
            BlockPos house = builtAt(villageId, "storage");
            spot = Trades.floorSpot(level, house != null ? house : v.centre(), 6);
            if (spot != null && !CivicSites.chestSpotOk(level, spot)) spot = null;
            if (spot == null && house == null) {                               // [convert] by the heart, on a good plot
                CivicSites.Plot p = CivicSites.storesPlot(level, v);
                if (p != null && p.ready()) spot = p.origin();
            }
        }
        if (spot == null || !inStoreArea(villageId, spot)) return null;
        // Knocked together and set down by a hand from the village (TownJobs). (Unpaid hands
        // are the rule for this one: whatever needed the room waits a moment at the door.)
        if (!TownJobs.atWork(level, v, "stores", spot, "setting down another store chest")) return null;
        if (!TownWork.take(level, v, s -> s.is(net.minecraft.tags.ItemTags.PLANKS), 8)
                && !TownWork.take(level, v, s -> s.is(net.minecraft.tags.ItemTags.LOGS), 2)) return null;
        level.setBlock(spot, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState(), 3);
        ZoneChests.mark(level, spot);
        return spot;
    }

    /** The wall rings the square (village/TownPlan). */
    private static final int WALL_RADIUS = com.jrpetty.mcassistant.village.TownPlan.PLAZA;

    /**
     * How far out the town's buildings reach, a block of the plan beyond the last one
     * built on: the streets are laid that far, and fields, woods, mines and pens are
     * staked outside it, so the town has its ground to grow into.
     */
    public static int townReach(UUID villageId) {
        int b = 0;
        for (String s : BUILT.getOrDefault(villageId, List.of())) if (!"colony".equals(s)) b++;
        int rings = b <= 14 ? 1 : b <= 44 ? 2 : CityGrowth.rings(villageId);   // [city26] and on, as it lays out more
        return com.jrpetty.mcassistant.village.TownPlan.RING + rings * com.jrpetty.mcassistant.village.TownPlan.PERIOD + 2;
    }

    // ------------------------------------------------------------------ the farmland

    /**
     * The town's own ground, never farmed: the square, its first block of lots and the street
     * round them (village/TownPlan), forty-one blocks out.
     */
    public static final int FIRST_BLOCK = com.jrpetty.mcassistant.village.TownPlan.RING
        + com.jrpetty.mcassistant.village.TownPlan.PERIOD + 2;

    /** From one field to the next: a full-grown field and a two-block lane between. */
    public static final int FIELD_STEP = 2 * VillageFolkEntity.FIELD_MOST + 3;

    /** How far out the farmland's squares are laid (they go on past the town's plan). */
    private static final int FIELD_ROWS = 9;                                  // [econ51] (six, before: the farmland moves out as the town grows: LandUse)

    /**
     * Which side of the town is its farmland (TownPlan.NORTH..WEST), or -1 before the village
     * has chosen. The village chooses once, by the ground (VillageFolkEntity.chooseFieldsSide):
     * its fields go out that way, side by side, and the town grows the other three ways.
     */
    public static int fieldsSide(@Nullable UUID villageId) {
        if (villageId == null) return -1;
        String note = com.jrpetty.mcassistant.village.Ledger.note(villageId, "fields.side");
        if (note == null || note.isEmpty()) return -1;
        try {
            int side = Integer.parseInt(note.trim());
            return side >= 0 && side <= 3 ? side : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static void setFieldsSide(UUID villageId, int side) {
        com.jrpetty.mcassistant.village.Ledger.note(villageId, "fields.side", Integer.toString(side));
    }

    /** How far out this offset from the heart is, toward the given side. */
    public static int along(int side, int dx, int dz) {
        return switch (side) {
            case com.jrpetty.mcassistant.village.TownPlan.EAST -> dx;
            case com.jrpetty.mcassistant.village.TownPlan.WEST -> -dx;
            case com.jrpetty.mcassistant.village.TownPlan.SOUTH -> dz;
            default -> -dz;
        };
    }

    /** How far this offset is to one side of the line out to the given side. */
    public static int across(int side, int dx, int dz) {
        return side == com.jrpetty.mcassistant.village.TownPlan.EAST || side == com.jrpetty.mcassistant.village.TownPlan.WEST ? dz : dx;
    }

    /** The offset (dx, dz) from the heart that is this far out toward the side and this far across. */
    public static int[] offset(int side, int along, int across) {
        return switch (side) {
            case com.jrpetty.mcassistant.village.TownPlan.EAST -> new int[]{ along, across };
            case com.jrpetty.mcassistant.village.TownPlan.WEST -> new int[]{ -along, across };
            case com.jrpetty.mcassistant.village.TownPlan.SOUTH -> new int[]{ across, along };
            default -> new int[]{ across, -along };
        };
    }

    /**
     * The village's farmland, laid out before a furrow is cut: full-grown fields (twenty-seven
     * across) side by side on one side of the town, a two-block lane between each and the next,
     * starting just past the town's first block (FIRST_BLOCK) and going on out — the nearest
     * first. The lane up the middle is the avenue, carried on out as a farm track. Each is an
     * offset (dx, dz) from the heart to the field's middle. The fields widen as they go out (each
     * row keeps inside the diagonals from the heart), so the town can grow round the other three
     * sides without ever coming up against them.
     */
    public static java.util.List<int[]> fieldSquares(int side) {
        return FIELD_SQUARES.get(Math.floorMod(side, 4));
    }

    /** The farmland's squares for each side, worked out once (they are the same for every village). */
    private static final java.util.List<java.util.List<int[]>> FIELD_SQUARES = java.util.List.of(
        layFieldSquares(0), layFieldSquares(1), layFieldSquares(2), layFieldSquares(3));

    private static java.util.List<int[]> layFieldSquares(int side) {
        int most = VillageFolkEntity.FIELD_MOST;
        int first = FIRST_BLOCK + most + 1;
        int lane = com.jrpetty.mcassistant.village.TownPlan.AVENUE + 1 + most;
        java.util.List<int[]> out = new java.util.ArrayList<>();
        for (int row = 0; row < FIELD_ROWS; row++) {
            int far = first + row * FIELD_STEP;
            for (int k = 0; ; k++) {
                int across = lane + k * FIELD_STEP;
                if (across > far - most) break;
                out.add(offset(side, far, across));
                out.add(offset(side, far, -across));
            }
        }
        return java.util.List.copyOf(out);
    }

    /** Do two boxes, each a centre and a half-width each way, overlap (with a gap of this many blocks wanted between)? */
    static boolean boxesMeet(int ax, int az, int ahx, int ahz, int bx, int bz, int bhx, int bhz, int gap) {
        return Math.abs(ax - bx) <= ahx + bhx + gap && Math.abs(az - bz) <= ahz + bhz + gap;
    }

    /**
     * Is this box (an offset from the heart and its half-widths) on the village's farmland — on
     * any of its fields, sown or still to be? Nothing but fields goes there: not the town's
     * houses, not a mine, not a wood.
     */
    public static boolean onFarmland(@Nullable UUID villageId, int dx, int dz, int hx, int hz) {
        int side = fieldsSide(villageId);
        if (side < 0) return false;
        int most = VillageFolkEntity.FIELD_MOST;
        // Nowhere near the farmland's side of the town: no need to look at its squares one by one.
        int al = along(side, dx, dz), ac = Math.abs(across(side, dx, dz));
        int reachOut = Math.max(hx, hz);
        if (al + reachOut < FIRST_BLOCK || ac - reachOut > al + reachOut + most) return false;
        int from = Integer.MIN_VALUE;
        for (int[] f : fieldSquares(side)) {
            if (!boxesMeet(dx, dz, hx, hz, f[0], f[1], most, most, 0)) continue;
            if (from == Integer.MIN_VALUE) from = LandUse.farmFrom(villageId);
            if (!LandUse.given(villageId, side, f, from)) return true;   // [econ51] (given over to the town as it grew)
        }
        return false;
    }

    /** The same, for a plot this big round a spot. */
    public static boolean onFarmland(@Nullable UUID villageId, BlockPos heart, BlockPos spot, int plotRadius) {
        return onFarmland(villageId, spot.getX() - heart.getX(), spot.getZ() - heart.getZ(), plotRadius, plotRadius);
    }

    /**
     * Is this lot of the town's plan kept off? It is if it lies on the farmland, or on ground
     * somebody already works for good — a field (sown before the village chose its farmland),
     * a pen or the hives: the town builds round its fields and pastures, never over them.
     */
    public static boolean lotKeptOff(UUID villageId, BlockPos heart, com.jrpetty.mcassistant.village.TownPlan.Lot lot) {
        return keptOffBy(villageId, heart, lot) != null;
    }

    /** [street426] What keeps this lot off the plan, in a word or two (null: nothing does). The report of why a building found no lot
     *  said "fields or mine" for seven different things. */
    @Nullable
    static String keptOffBy(UUID villageId, BlockPos heart, com.jrpetty.mcassistant.village.TownPlan.Lot lot) {
        return keptOffBy(villageId, heart, lot, fieldsOf(villageId, heart));
    }

    /**
     * [patches490] The town's fields, pens and hives as boxes from its heart, four numbers each (x, z, radius, a field or not): gathered once for a whole
     * look for a lot. Every one of twelve hundred lots went round all the folk of the town for them, half a second of a big town's look.
     */
    private static int[] fieldsOf(UUID villageId, BlockPos heart) {
        List<AssistantEntity> folk = folkOf(villageId);
        int[] out = new int[folk.size() * 4];
        int n = 0;
        for (AssistantEntity a : folk) {
            AssistantEntity.StationTask t = a.stationTask();
            if (t != AssistantEntity.StationTask.FARM && t != AssistantEntity.StationTask.RANCH && t != AssistantEntity.StationTask.BEEKEEP) continue;
            WorkZone z = a.workZone();
            if (z == null) continue;
            out[n++] = z.center().getX() - heart.getX();
            out[n++] = z.center().getZ() - heart.getZ();
            out[n++] = z.radius();
            out[n++] = t == AssistantEntity.StationTask.FARM ? 1 : 0;
        }
        return java.util.Arrays.copyOf(out, n);
    }

    @Nullable
    private static String keptOffBy(UUID villageId, BlockPos heart, com.jrpetty.mcassistant.village.TownPlan.Lot lot, int[] fields) {
        boolean turned = lot.back() == com.jrpetty.mcassistant.village.TownPlan.EAST
            || lot.back() == com.jrpetty.mcassistant.village.TownPlan.WEST;
        int hx = turned ? lot.halfDeep() : lot.halfAcross();
        int hz = turned ? lot.halfAcross() : lot.halfDeep();
        if (lot.kind() == com.jrpetty.mcassistant.village.TownPlan.Kind.SQUARE) return null;
        if (GreatParks.reserved(villageId, heart, lot)) return "kept for a park";   // [featbuild] set aside for a park
        if (MarketPlace.reserved(villageId, heart, lot)) return "kept for the market place";  // [square6] the market place's ground
        if (SportVenues.reserved(villageId, heart, lot)) return "kept for sport";  // [sports6] the big pitch, the court, the golf course
        // [mine7] The mine's ground, this town's or a neighbour's: set aside for the mine for good.
        if (MineGround.anyMeets(heart.getX() + lot.x() - hx, heart.getZ() + lot.z() - hz, heart.getX() + lot.x() + hx, heart.getZ() + lot.z() + hz)) return "the mine's ground";
        if (CastleWall.nextDoors(villageId, lot.x(), lot.z(), hx, hz)) return "the next town's ground";     // [walls463]
        if (onFarmland(villageId, lot.x(), lot.z(), hx, hz)) return "the farmland";
        if (Railways.crosses(villageId, heart.getX() + lot.x() - hx, heart.getZ() + lot.z() - hz,
                heart.getX() + lot.x() + hx, heart.getZ() + lot.z() + hz)) return "a railway";   // [transport] a railway runs there
        for (int i = 0; i < fields.length; i += 4) {
            if (boxesMeet(lot.x(), lot.z(), hx, hz, fields[i], fields[i + 1], fields[i + 2], fields[i + 2], 1)) return fields[i + 3] == 1 ? "a farmer's field" : "pens or hives";
        }
        return null;
    }

    /** [econ51] Is this lot of the plan built on or spoken for? */
    public static boolean lotTaken(UUID villageId, com.jrpetty.mcassistant.village.TownPlan.Lot lot) {
        java.util.Set<Long> taken = LOT_TAKEN.get(villageId);
        if (taken == null) return false;
        for (long cell : lot.cells()) if (taken.contains(cell)) return true;
        return false;
    }

    /** Has the town built (or claimed for building) any lot this box would overlap? */
    public static boolean builtOver(UUID villageId, int dx, int dz, int hx, int hz) {
        java.util.Set<Long> taken = LOT_TAKEN.get(villageId);
        if (taken == null || taken.isEmpty()) return false;
        int half = com.jrpetty.mcassistant.village.TownPlan.LOT / 2;
        // [smooth113] The taken lots looked up, not every lot of the plan tried: a green's place was looked for among a thousand lots, a thousand times over.
        java.util.Map<Long, com.jrpetty.mcassistant.village.TownPlan.Lot> byKey = lotsByKey(villageId);
        for (Long key : taken) {
            com.jrpetty.mcassistant.village.TownPlan.Lot lot = byKey.get(key);
            if (lot != null && boxesMeet(dx, dz, hx, hz, lot.x(), lot.z(), half, half, 1)) return true;
        }
        return false;
    }

    private record LotBook(List<com.jrpetty.mcassistant.village.TownPlan.Lot> of, java.util.Map<Long, com.jrpetty.mcassistant.village.TownPlan.Lot> byKey) {}
    private static final Map<UUID, LotBook> LOT_BOOKS = new ConcurrentHashMap<>();

    /** The ordinary lots of the town's plan by their key; made again when the plan is another. */
    private static java.util.Map<Long, com.jrpetty.mcassistant.village.TownPlan.Lot> lotsByKey(UUID villageId) {
        List<com.jrpetty.mcassistant.village.TownPlan.Lot> lots = Layouts.lots(villageId);
        LotBook b = LOT_BOOKS.get(villageId);
        if (b == null || b.of() != lots) {
            java.util.Map<Long, com.jrpetty.mcassistant.village.TownPlan.Lot> m = new java.util.HashMap<>();
            for (com.jrpetty.mcassistant.village.TownPlan.Lot lot : lots) if (lot.kind() == com.jrpetty.mcassistant.village.TownPlan.Kind.LOT) m.putIfAbsent(lot.key(), lot);
            b = new LotBook(lots, m);
            LOT_BOOKS.put(villageId, b);
        }
        return b.byKey();
    }

    /** Is this spot, with a plot this big round it, clear of the town's ground? */
    public static boolean outsideTown(UUID villageId, BlockPos centre, BlockPos spot, int plotRadius) {
        int d = Math.max(Math.abs(spot.getX() - centre.getX()), Math.abs(spot.getZ() - centre.getZ()));
        return d - plotRadius > townReach(villageId);
    }

    /**
     * [land100] The same for a field, a pen or hives: clear of the line they keep to (LandUse.fieldLine), not as far as the town's plan
     * was ever run out. The lots built on past that are kept clear of one by one (builtOver, buildingNear).
     */
    static boolean outsideBuilt(UUID villageId, BlockPos centre, BlockPos spot, int plotRadius) {
        int d = Math.max(Math.abs(spot.getX() - centre.getX()), Math.abs(spot.getZ() - centre.getZ()));
        return d - plotRadius > Math.min(townReach(villageId), LandUse.fieldLine(villageId));
    }

    /** A direction for the plan's numbering of them. */
    public static net.minecraft.core.Direction direction(int back) {
        return switch (back) {
            case com.jrpetty.mcassistant.village.TownPlan.EAST -> net.minecraft.core.Direction.EAST;
            case com.jrpetty.mcassistant.village.TownPlan.SOUTH -> net.minecraft.core.Direction.SOUTH;
            case com.jrpetty.mcassistant.village.TownPlan.WEST -> net.minecraft.core.Direction.WEST;
            default -> net.minecraft.core.Direction.NORTH;
        };
    }

    /**
     * Where this project goes up — chosen ONCE and kept until it stands.
     *
     * <p>Buildings used to go up wherever the volunteer happened to be
     * standing, four blocks in front of it. Any interruption — a fight, a
     * shelter, the end of the day — and the retry laid the blueprint out again
     * somewhere else, leaving the first attempt half-built behind and never
     * finishing the second. A lot is claimed on the village's own grid, flat
     * and clear, and the job is anchored to it, so a build picks up where it
     * left off.
     */
    @Nullable
    public static Site siteFor(net.minecraft.server.level.ServerLevel level, UUID villageId, String project) {
        Village v = get(villageId);
        if (v == null) return null;
        // The Village Storehouse goes into the storehouse shed that already stands: the same
        // ground, the same way round, so its units fill the middle of the shed.
        if (project.equals("storehouse")) {
            com.jrpetty.mcassistant.village.Ledger.Building shed = builtStructure(villageId, "storage");
            if (shed != null) return new Site(shed.anchor(), shed.facing(), 0);
        }
        Map<String, Site> pending = SITES.computeIfAbsent(villageId, k -> new ConcurrentHashMap<>());
        Site have = pending.get(project);
        if (have != null && AgeSites.cutOff(level, v, project, have)) {               // [0.381.0] nobody can walk to it
            giveUpSite(villageId, project, level.getGameTime());
            have = null;
        }
        if (have != null && onTheirs(level, villageId, project, have)) have = null;       // [theirs432]
        if (have != null) return have;
        // [econ32c] An age's building begun before a restart: its ground again, not a new lot.
        Site kept = AgeSites.kept(villageId, project);
        if (kept != null && built(villageId, project) < 1) {
            holdPrivateSite(villageId, project, kept);
            if (!onTheirs(level, villageId, project, kept)) return kept;
        }
        Site row = TerraceRows.kept(level, villageId, project);                    // [house34b] a row begun before a restart: its lot again
        if (row != null) {
            pending.put(project, row);
            if (!onTheirs(level, villageId, project, row)) return row;
        }
        Site begun = HomeSites.kept(level, villageId, project);                    // [homes97] and a house
        if (begun != null) {
            holdPrivateSite(villageId, project, begun);
            if (!onTheirs(level, villageId, project, begun)) return begun;
        }
        if (HomeSites.waits(villageId, project, level.getGameTime())) return null;
        Site works = WorksBegun.kept(level, villageId, project);                   // [restart432] and a shop, a tavern, a school
        if (works != null) {
            holdPrivateSite(villageId, project, works);
            if (!onTheirs(level, villageId, project, works)) return works;
        }
        if (WorksBegun.waits(villageId, project, level.getGameTime())) return null;
        if (Layouts.walking(villageId)) return null;                               // [layout409] its streets are not drawn yet
        // [city26] No lot is chosen while the founding is still making the town's ground: a site claimed then stood on the
        // ground as it was (its floor measured from it), and the way in to its door kept the levelling off that street.
        if (Founding.shaping(level, v.centre(), 16)) return null;

        Site site = null;
        if (project.equals("fortify")) {
            // The wall rings the heart and follows the ground wherever it goes (BuildGoal), so
            // it needs no lot, only the height of the heart to measure from. It used to be
            // given one only where the heart itself would do for a house — dry, flat to four
            // blocks, nothing standing — and every Stone Age village on four real maps had
            // something at its heart (the founding stores, a building, a slope), had "no lot
            // for the fortify" for days, and never came of age.
            BlockPos ground = groundFor(level, v.centre().getX(), v.centre().getZ(), false, Integer.MIN_VALUE, 0, null);
            if (ground == null) {
                int y = heartGround(level, v.centre());
                if (y != Integer.MIN_VALUE) ground = new BlockPos(v.centre().getX(), y, v.centre().getZ());
            }
            if (ground != null) site = new Site(ground, net.minecraft.core.Direction.NORTH, WALL_RADIUS);
            // [emerald] No wall round a town whose ring would come within the margin of a village of villagers' ground.
            if (site != null && VanillaVillages.meets(level, v.centre().getX() - WALL_RADIUS, v.centre().getZ() - WALL_RADIUS,
                    v.centre().getX() + WALL_RADIUS, v.centre().getZ() + WALL_RADIUS, VanillaVillages.margin(level, villageId))) site = null;
        } else if (project.equals("court")) {
            // The courtyard lies before the board, its back along the board's foot: no lot of its own.
            site = courtSite(level, villageId);
        } else if (KnightManors.STRUCTURE.equals(project) || KnightManors.GRAND.equals(project)) {
            // [civic-land] A knight's manor goes on the land the town granted it, at its edge: no lot in the plan.
            site = KnightManors.site(level, villageId, project);
        } else if (project.equals(Divers.SHED)) {
            // [diver] The diver's shed goes on the bank of its water, its door to it (Divers.shedPlace): no lot in the plan.
            site = Divers.shedSite(level, villageId);
        } else if (project.equals(Harbours.OFFICE) || project.equals(Harbours.LIGHT)) {
            // [trade-world] The harbour office and its light go on the bank where the shore was found (Harbours.survey).
            site = Harbours.site(villageId, project);
        } else {
            java.util.Set<Long> bad = BAD_LOTS.computeIfAbsent(villageId, k -> ConcurrentHashMap.newKeySet());
            java.util.Set<Long> taken = LOT_TAKEN.computeIfAbsent(villageId, k -> ConcurrentHashMap.newKeySet());
            int heartGround = heartGround(level, v.centre());
            int laps = LAPS.getOrDefault(villageId, 0);
            int[] half = com.jrpetty.mcassistant.entity.goal.BuildGoal.footprint(project);
            boolean great = "great".equals(com.jrpetty.mcassistant.village.TownPlan.placeFor(HomeSites.drawing(project)));
            // The town plan's places for this kind of building, best first; of the first few
            // that will do, the one that costs least to build on — a flat lot a little further
            // down the list beats a slope that wants fifty blocks of stone under its floor.
            com.jrpetty.mcassistant.village.TownPlan.Lot best = null;
            int bestScore = Integer.MAX_VALUE;
            int valid = 0;
            int free = 0;
            int index = 0;
            boolean waiting = false, arriving = false;                  // (arriving: [home421] a lot's land still loading)
            boolean levelling = false;                                  // [far435] (a lot's ground still being levelled)
            // The great lot behind the board is the leader's hall's: kept for it, and offered it first.
            com.jrpetty.mcassistant.village.TownPlan.Lot seat = built(villageId, "townhall") < 1 ? seatLot(villageId) : null;
            // The plan's lots for it, its own quarter's first (Quarters: the market round the square,
            // the crafts on their side, the homes on theirs).
            List<com.jrpetty.mcassistant.village.TownPlan.Lot> places = new ArrayList<>(Quarters.candidates(villageId, HomeSites.drawing(project)));
            if (seat != null) {
                places.remove(seat);
                if (project.equals("townhall")) places.add(0, seat);
            }
            // [restart432] Its walls left standing by a restart of an older world: those finished, not another begun.
            Site lost = WorksBegun.lost(level, v, project, places);
            if (lost != null) {
                holdPrivateSite(villageId, project, lost);
                WorksBegun.keep(villageId, project, lost);
                return lost;
            }
            int[] court = courtRect(villageId);
            Map<String, Site> begunBefore = HomeSites.begun(villageId);   // [homes97] clear of what a restart left half built
            boolean offWalk = false;                                    // [city9] a lot passed over for its street (CityPlan)
            SiteWhy.begin();                                            // [econ32b] why each lot is passed over
            int enough = project.equals("lighthouse") ? 24 : 6;         // [econ32b] the lighthouse looks further for the water's edge
            boolean takenOver = CivicSites.takenOver(villageId);        // [convert]
            int[] shedWaits = null;                                     // [ages7] the storehouse's lot by the heart, its ground still to level
            com.jrpetty.mcassistant.village.TownPlan.Lot shedLot = null;  // (the one wanting least earth moved)
            net.minecraft.core.Direction shedBack = null;
            int shedWork = Integer.MAX_VALUE;
            int[] homeWaits = null;                                     // [home420] a house's lot on the plain, its ground still to level
            int homeWork = Integer.MAX_VALUE;
            boolean home = HomeSites.isHouse(project);
            int[] fields = fieldsOf(villageId, v.centre());             // [patches490]
            for (com.jrpetty.mcassistant.village.TownPlan.Lot lot : places) {
                if (valid >= enough) break;
                SiteWhy.lot(half[0] <= lot.halfAcross() && half[1] <= lot.halfDeep(), lot.x(), lot.z());   // [econ32d] the big enough lots' reasons too
                if (!CityGrowth.laidOut(villageId, lot)) { SiteWhy.count("ring not laid out"); continue; }     // [city26] only the rings of the plan laid out so far
                index++;
                boolean spoken = false;
                for (long cell : lot.cells()) if (taken.contains(cell)) { spoken = true; break; }
                if (spoken) { SiteWhy.count("spoken for"); continue; }
                // Nothing on the square where the courtyard goes.
                if (court != null && lot.kind() == com.jrpetty.mcassistant.village.TownPlan.Kind.SQUARE
                        && overlaps(court, v.centre().getX() + lot.x(), v.centre().getZ() + lot.z(), lot.halfAcross(), lot.halfDeep())) { SiteWhy.count("courtyard"); continue; }
                // The farmland and the pastures are kept off: the town grows round them.
                String keptOff = keptOffBy(villageId, v.centre(), lot, fields);
                if (keptOff != null) { SiteWhy.count(keptOff); continue; }
                if (CastleWall.keptOff(villageId, lot)) { SiteWhy.count("the wall's ring"); continue; }      // [defence] the town wall's ring
                int x = v.centre().getX() + lot.x();
                int z = v.centre().getZ() + lot.z();
                // [emerald] Never on a village of villagers' ground, nor within its margin (VanillaVillages).
                int lh = Math.max(lot.halfAcross(), lot.halfDeep());
                if (VanillaVillages.meets(level, x - lh, z - lh, x + lh, z + lh, VanillaVillages.margin(level, villageId))) { SiteWhy.count("villagers' ground"); continue; }
                if (bad.contains(BlockPos.asLong(x, 0, z))) { SiteWhy.count("bad lot"); continue; }
                // Too big for the lot (a hall on an ordinary lot): not this one.
                if (half[0] > lot.halfAcross() || half[1] > lot.halfDeep()) { SiteWhy.count("too big for it"); continue; }
                if (Footways.crowds(villageId, project, x, z, direction(lot.back()), begunBefore)) { SiteWhy.count("crowds a neighbour"); continue; }   // [paths] never wall to wall with a neighbour
                free++;
                net.minecraft.core.Direction back = direction(lot.back());
                boolean turned = back.getAxis() == net.minecraft.core.Direction.Axis.X;
                int hx = turned ? half[1] : half[0], hz = turned ? half[0] : half[1];
                // A lot whose ground has not arrived yet has not been found wanting. The ring
                // of chunks round a new village comes in over its first minute, and every lot
                // looked at before that used to be written off for good.
                if (!lotLoaded(level, x, z, hx, hz)) { waiting = true; arriving = true; SiteWhy.count("not loaded"); continue; }
                // [ages7] The storehouse shed's lots by the heart, on the plain still to be levelled there, are judged by the level
                // the plain cuts them to, not by the slope they lie on today: on a hillside every lot by the heart big enough for
                // the shed read "built on or rocky" (the hill's earth above the floor) before the plain's hands got to it, and the
                // shed found no lot for three days while the shelter, a house and the well went up sixty and seventy blocks out.
                // The one wanting least earth moved, for how near the heart it is, is waited on and its columns asked for next
                // (below): by earth alone the lakeside guard's shed went forty blocks out, where its builder, back to finish it,
                // was "too far from the heart" to take it up again.
                if (project.equals("storage") && Math.max(Math.abs(lot.x()), Math.abs(lot.z())) <= Storehouses.REACH
                        && !TownPlain.onSlope(villageId, x - hx - 1, z - hz - 1, x + hx + 1, z + hz + 1)
                        && TownPlain.waits(villageId, x - hx - 1, z - hz - 1, x + hx + 1, z + hz + 1, false)) {
                    waiting = levelling = true;
                    SiteWhy.count("its ground still being levelled");
                    int work = plainWork(level, villageId, x - hx - 1, z - hz - 1, x + hx + 1, z + hz + 1)
                        + 4 * Math.max(Math.abs(lot.x()), Math.abs(lot.z()));
                    if (work < shedWork) {
                        shedWork = work;
                        shedWaits = new int[]{ x - hx - 1, z - hz - 1, x + hx + 1, z + hz + 1, x, z };
                        shedLot = lot;
                        shedBack = back;
                    }
                    continue;
                }
                // [home420] A house's lot on the plain likewise: the ground and the street before its door are the plain's to make, so it
                // is waited on, not turned down for the hillside it lies on today, and if nothing else will do the one nearest the
                // heart wanting least earth has its ground levelled next. (Sixty founders on a hillside had six hundred logs and
                // a thousand stone put by on their second evening and not one house begun: the levelling went round the heart ring
                // by ring, and no lot was anybody's to finish.)
                if (home && !TownPlain.onSlope(villageId, x - hx - 1, z - hz - 1, x + hx + 1, z + hz + 1)
                        && TownPlain.waits(villageId, x - hx - 1, z - hz - 1, x + hx + 1, z + hz + 1, false)) {
                    waiting = levelling = true;
                    SiteWhy.count("its ground still being levelled");
                    int work = plainWork(level, villageId, x - hx - 1, z - hz - 1, x + hx + 1, z + hz + 1)
                        + 4 * Math.max(Math.abs(lot.x()), Math.abs(lot.z()));
                    if (work < homeWork) {
                        homeWork = work;
                        net.minecraft.core.Direction front = back.getOpposite();
                        int fx = front.getStepX() * HOME_FRONT, fz = front.getStepZ() * HOME_FRONT;
                        homeWaits = new int[]{ Math.min(x - hx - 1, x - hx - 1 + fx), Math.min(z - hz - 1, z - hz - 1 + fz),
                            Math.max(x + hx + 1, x + hx + 1 + fx), Math.max(z + hz + 1, z + hz + 1 + fz) };
                    }
                    continue;
                }
                // [city9] Only where the street before its door is walked from the heart (CityPlan): never a lot over the
                // water or up a cliff from the town, until a few looks have found nothing else (an island town).
                // [fixes14] And never over the water, however hungry: a lot there waits for its street's crossing (CityCrossings).
                // [econ32b] Or an age's building that has gone hungry on its own (AgeSites.hungry).
                if (!CityPlan.reaches(level, v, lot) && !((CityPlan.hungry(villageId) || AgeSites.hungry(villageId, project)) && CityPlan.reachesDry(level, v, lot))) { offWalk = true; SiteWhy.count("street not walked"); continue; }
                // The great buildings (the hall above all: no Iron Age without one) want the most
                // ground of anything, and on a mountainside found none flat to six blocks across
                // twenty: a town of fifty-eight sat in the Stone Age for want of one. Missed on
                // look after look, they are let onto steeper ground, terraced up under the floor.
                // [city26] A lot whose street the town walks to is not too high or low for it, however far above the
                // heart it stands (a hill town's terraces); the height rule is for a plateau nobody walks to.
                boolean walked = CityPlan.reaches(level, v, lot);
                BlockPos ground = TerraceRows.isRow(project) ? TerraceRows.ground(level, villageId, project, x, z, back)   // [house34] each house at its street's height
                    : groundFor(level, x, z, hx, hz, true, walked ? Integer.MIN_VALUE : heartGround, laps,
                    great || homesClimb(villageId, project) ? 4 : 2, whyNot(villageId));
                if (ground == null) { SiteWhy.count("ground (wet, cliff, height, built)"); continue; }
                // [ground3] Never on the plain's graded edge; on the plain itself, not till its patch is levelled (asked for next).
                if (TownPlain.onSlope(villageId, x - hx - 1, z - hz - 1, x + hx + 1, z + hz + 1)) { SiteWhy.count("the plain's graded edge"); continue; }
                if (TownPlain.waits(villageId, x - hx - 1, z - hz - 1, x + hx + 1, z + hz + 1, false)) {
                    waiting = levelling = true;
                    SiteWhy.count("its ground still being levelled");
                    continue;
                }
                // [convert] In a village taken over from the villagers: never on their houses, paths or fields, nor against them.
                if (takenOver && CivicSites.lotOnTheirGround(level, x, z, hx + 1, hz + 1) != null) { SiteWhy.count("the villagers' houses or fields"); continue; }
                if (Floods.lowGround(villageId, ground)) { SiteWhy.count("flood ground"); continue; }     // [disasters] not on the low ground the river came over
                if (PlayerGap.crowds(level, villageId, ground, hx, hz)) { SiteWhy.count("a player's building"); continue; }   // [join21] never on or against a player's building
                // [districts] A park's lawn at the middle height of its lot, cut and filled to it (ParkGround).
                ground = ParkGround.floorFor(level, project, ground);
                valid++;
                int score = com.jrpetty.mcassistant.entity.goal.BuildGoal.fillCells(level, ground,
                        com.jrpetty.mcassistant.entity.goal.BuildGoal.box(project, ground, back, false)).size()   // [house34b] its own ground, not one past an even drawing's end
                    + 6 * index + Quarters.misfit(villageId, HomeSites.drawing(project), lot)      // out of its own quarter: the worse
                    + ParkGround.roughness(level, project, ground)              // [districts] a park: earth to cut, a drop's edge
                    - AgeSites.shore(level, project, x, z);                     // [econ32b] the lighthouse by the water where there is any
                if (score < bestScore) {
                    bestScore = score;
                    best = lot;
                    site = new Site(ground, back, 0);
                }
            }
            // [ages7] The storehouse waits for its ground by the heart rather than going up past the town's reach: a lot on the
            // plain still being levelled by hand was passed over, and a small party's shed went up sixty-six blocks out on its
            // first day, out of the stores' reach. Its columns are asked for next, and the shed goes there once they are level.
            // Not for ever: half a day on, that lot is the shed's all the same, at the plain's level, and its builder waits on its
            // ground (GroundCrew.lotReady asks for it again) instead of the shed finding no lot day after day.
            if (shedWaits != null && (best == null || Math.max(Math.abs(best.x()), Math.abs(best.z())) > Storehouses.REACH)) {
                TownPlain.waits(villageId, shedWaits[0], shedWaits[1], shedWaits[2], shedWaits[3], true);
                int floor = TownPlain.targetAt(villageId, shedWaits[4], shedWaits[5]);
                long since = SHED_LOOKING.computeIfAbsent(villageId, k -> level.getGameTime());
                if (level.getGameTime() - since < SHED_PATIENCE || floor == Integer.MIN_VALUE) {
                    SiteWhy.count("waiting for its ground by the heart");
                    site = null;
                    best = null;
                } else {
                    site = new Site(new BlockPos(shedWaits[4], floor + 1, shedWaits[5]), shedBack, 0);
                    best = shedLot;
                }
            }
            if (homeWaits != null && site == null && !TownPlain.campWaits(villageId)) TownPlain.waits(villageId, homeWaits[0], homeWaits[1], homeWaits[2], homeWaits[3], true);   // [home420] its ground next (everybody's beds before it)
            if (project.equals("storage") && site == null) SHED_LOOKING.putIfAbsent(villageId, level.getGameTime());
            SiteWhy.end(villageId, project, site != null, places.size());     // [econ32b]
            // [home421] A look for a house counts though some lot's ground is still to be levelled (that takes days): it counted for nothing,
            // so nobody was let onto the lots a few steps cut in a bank would open, nor the next ring laid out, and sixty folk with
            // five houses waited on six lots of the plain.
            // [far435] And land that has been loading for minutes isn't on its way: it lies past what the world keeps awake. (Two lots of a
            // city's twelve hundred always did, so not one look for its chapel ever counted, and it stood in its Iron Age for good.)
            if (arriving && notComing(villageId, project, level.getGameTime())) {
                arriving = false;
                waiting = levelling;
            } else if (!arriving) FAR_LAND.remove(farLand(villageId, project));
            boolean uncounted = home ? arriving : waiting;
            CityPlan.looked(villageId, site != null, offWalk && !uncounted);   // [city9]
            // [econ32b] an age's building keeps its own count; [econ32d] a look with a lot still loading counts all the same (a
            // Diamond Age town's far lots were forever loading, and its chapel looked forty times without its count moving)
            AgeSites.looked(villageId, project, site != null, offWalk);
            CityGrowth.looked(level, v, project, site != null, uncounted);       // [city26] full: the next ring laid out
            if (site != null) {
                for (long cell : best.cells()) taken.add(cell);
            } else if (!waiting && free > 0) {
                LAPS.merge(villageId, 1, Integer::sum);         // a whole look and nothing: less particular next time
            }
            // [econ32d] An age's building no lot of the plan will take (too big for the lots on its streets, the great lots under
            // fields, the mine, the wall's ring or over the water) goes up at the town's edge after a while (AgeSites.edge).
            if (site == null && valid == 0 && !waiting) site = AgeSites.edge(level, v, project);
        }
        // [mine7] Nothing goes up on a mine's ground (a manor's land, a shed or an office by the water, out past the plan).
        if (site != null && !project.equals("fortify")) {
            int[] fh = com.jrpetty.mcassistant.entity.goal.BuildGoal.footprint(project);
            int fr = Math.max(fh[0], fh[1]) + 1;
            BlockPos a = site.anchor();
            if (MineGround.anyMeets(a.getX() - fr, a.getZ() - fr, a.getX() + fr, a.getZ() + fr)) {
                site = null;
                SiteWhy.count("the chosen lot on a mine's ground");                   // [econ32b]
                SiteWhy.end(villageId, project, false, 1);
            }
        }
        if (site != null) pending.put(project, site);
        if (site != null) TerraceRows.chosen(villageId, project, site);   // [house34] a row's steps kept with its lot
        if (site != null) HomeSites.keep(villageId, project, site);       // [homes97]
        if (site != null) WorksBegun.keep(villageId, project, site);      // [restart432]
        if (site != null) AgeSites.keep(villageId, project, site);   // [econ32c] kept over a restart
        return site;
    }

    /**
     * [econ51] A home in a town that has spread its plan out past its fifth ring: once looks for a lot have gone hungry it
     * takes ground as steep as the great buildings do (two blocks more of fall across the lot, terraced up under its floor),
     * not only the level lots, which on a hillside are long taken (a hill town's plan was three in ten cliff).
     */
    static boolean homesClimb(UUID villageId, String project) {
        if (project == null || CityGrowth.rings(villageId) < com.jrpetty.mcassistant.village.TownPlan.RINGS + 2) return false;
        return project.startsWith("house") || project.equals("flats") || TerraceRows.isRow(project);
    }

    /**
     * The great lot behind the board (the nearest to it of the long lots by the square): the leader's
     * hall's, so that it stands at the back of the courtyard where the village gathers. Null if the
     * village has no board.
     */
    @Nullable
    static com.jrpetty.mcassistant.village.TownPlan.Lot seatLot(UUID villageId) {
        Village v = get(villageId);
        BlockPos board = VillageBoards.boardOf(villageId);
        net.minecraft.core.Direction f = VillageBoards.facingOf(villageId);
        if (v == null || board == null || f == null) return null;
        BlockPos mid = board.relative(com.jrpetty.mcassistant.block.VillageBoardBlock.right(f), com.jrpetty.mcassistant.block.VillageBoardBlock.WIDE / 2);
        int bx = mid.getX() - v.centre().getX(), bz = mid.getZ() - v.centre().getZ();
        com.jrpetty.mcassistant.village.TownPlan.Lot best = null;
        long bestD = Long.MAX_VALUE;
        for (com.jrpetty.mcassistant.village.TownPlan.Lot l : Layouts.lots(villageId)) {
            if (!l.use().equals("great")) continue;
            long d = (long) (l.x() - bx) * (l.x() - bx) + (long) (l.z() - bz) * (l.z() - bz);
            if (d < bestD) { bestD = d; best = l; }
        }
        return best;
    }

    /** Where the courtyard goes: before the board, its back along the board's foot, its middle four blocks out. */
    @Nullable
    static Site courtSite(net.minecraft.server.level.ServerLevel level, UUID villageId) {
        Village town = get(villageId);
        if (town != null && VillageBoards.comingUp(level, town)) return null;     // [colony485] the board first, up onto the square
        BlockPos board = VillageBoards.boardOf(villageId);
        net.minecraft.core.Direction f = VillageBoards.facingOf(villageId);
        if (board == null || f == null) return null;
        BlockPos c = board.relative(com.jrpetty.mcassistant.block.VillageBoardBlock.right(f), com.jrpetty.mcassistant.block.VillageBoardBlock.WIDE / 2)
            .relative(f, 4);
        if (!Arrived.here(level, c.getX() >> 4, c.getZ() >> 4)) return null;
        int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX(), c.getZ());
        // [colony485] At the square's own level, not that of a pit dug there, nor of the lower ground a board on the square's edge looks over.
        String noted = com.jrpetty.mcassistant.village.Ledger.note(villageId, SquareMend.LEVEL);
        if (town != null && noted != null && !noted.isEmpty()) {
            int floor = SquareMend.level(town) + 1;
            if (Math.abs(y - floor) <= 6 && board.getY() >= floor) y = floor;
        }
        return new Site(new BlockPos(c.getX(), Math.min(y, board.getY()), c.getZ()), f.getOpposite(), 0);
    }

    /** The courtyard's ground, as {minX, maxX, minZ, maxZ}, or null if there is no board. */
    @Nullable
    static int[] courtRect(UUID villageId) {
        BlockPos board = VillageBoards.boardOf(villageId);
        net.minecraft.core.Direction f = VillageBoards.facingOf(villageId);
        if (board == null || f == null) return null;
        BlockPos c = board.relative(com.jrpetty.mcassistant.block.VillageBoardBlock.right(f), com.jrpetty.mcassistant.block.VillageBoardBlock.WIDE / 2)
            .relative(f, 4);
        int across = 5, deep = 3;
        boolean alongX = f.getAxis() == net.minecraft.core.Direction.Axis.X;
        int hx = alongX ? deep : across, hz = alongX ? across : deep;
        return new int[]{ c.getX() - hx, c.getX() + hx, c.getZ() - hz, c.getZ() + hz };
    }

    /** Tests: the centre of the lot kept for the leader's hall, as an offset from the heart, or null. */
    @Nullable
    public static int[] seatLotForTests(UUID villageId) {
        com.jrpetty.mcassistant.village.TownPlan.Lot l = seatLot(villageId);
        return l == null ? null : new int[]{ l.x(), l.z() };
    }

    /** Tests: where the courtyard goes now, or null (none, or its board is being moved first). */
    @Nullable
    public static BlockPos courtSiteForTests(net.minecraft.server.level.ServerLevel level, UUID villageId) {
        Site s = courtSite(level, villageId);
        return s == null ? null : s.anchor();
    }

    /** Tests: the courtyard's ground {minX, maxX, minZ, maxZ}, or null. */
    @Nullable
    public static int[] courtRectForTests(UUID villageId) {
        return courtRect(villageId);
    }

    private static boolean overlaps(int[] r, int x, int z, int hx, int hz) {
        return x + hx >= r[0] && x - hx <= r[1] && z + hz >= r[2] && z - hz <= r[3];
    }

    /**
     * [econ-housing] A folk's own house (HousingMarket) holds its lot as a project does (siteFor, under its drawing's
     * name, so the gardens, the woods and the sweepers keep off it while it goes up): a lot the household found for itself
     * (steeper or wetter than the council builds on, the made ground at its own cost), or its site again after a restart,
     * its plan lot spoken for.
     */
    public static void holdPrivateSite(UUID villageId, String key, Site site) {
        SITES.computeIfAbsent(villageId, k -> new ConcurrentHashMap<>()).put(key, site);
        Village v = get(villageId);
        if (v == null) return;
        java.util.Set<Long> taken = LOT_TAKEN.computeIfAbsent(villageId, k -> ConcurrentHashMap.newKeySet());
        for (com.jrpetty.mcassistant.village.TownPlan.Lot lot : Layouts.lots(villageId)) {
            if (v.centre().getX() + lot.x() != site.anchor().getX() || v.centre().getZ() + lot.z() != site.anchor().getZ()) continue;
            for (long cell : lot.cells()) taken.add(cell);
        }
    }

    /**
     * [orders17] A player's commissioned building (BuildOrders) or its property (PropertyMarket): every lot of the plan its
     * footprint touches is spoken for, so the town builds round it; freed again if the order is called off unbuilt.
     */
    public static void holdLot(UUID villageId, BlockPos anchor, int hw, int hd, net.minecraft.core.Direction facing) {
        lotCells(villageId, anchor, hw, hd, facing, true);
    }

    public static void freeLot(UUID villageId, BlockPos anchor, int hw, int hd, net.minecraft.core.Direction facing) {
        lotCells(villageId, anchor, hw, hd, facing, false);
    }

    private static void lotCells(UUID villageId, BlockPos anchor, int hw, int hd, net.minecraft.core.Direction facing, boolean hold) {
        Village v = get(villageId);
        if (v == null) return;
        boolean turned = facing.getAxis() == net.minecraft.core.Direction.Axis.X;
        int wx = turned ? hd : hw, wz = turned ? hw : hd;
        java.util.Set<Long> taken = LOT_TAKEN.computeIfAbsent(villageId, k -> ConcurrentHashMap.newKeySet());
        for (com.jrpetty.mcassistant.village.TownPlan.Lot lot : Layouts.lots(villageId)) {
            int lh = Math.max(lot.halfAcross(), lot.halfDeep());
            int x = v.centre().getX() + lot.x(), z = v.centre().getZ() + lot.z();
            if (Math.abs(x - anchor.getX()) > lh + wx || Math.abs(z - anchor.getZ()) > lh + wz) continue;
            for (long cell : lot.cells()) { if (hold) taken.add(cell); else taken.remove(cell); }
        }
    }

    /**
     * [econ-housing] A folk's own house stands: its site comes off the list of what is going up, its lot spoken for as any
     * built on; given up before a block is laid (the household could not pay after all), the lot is free again.
     */
    public static void privateSiteDone(UUID villageId, String key, boolean free) {
        Map<String, Site> pending = SITES.get(villageId);
        Site gone = pending == null ? null : pending.remove(key);
        Village v = get(villageId);
        if (!free || gone == null || v == null) return;
        java.util.Set<Long> taken = LOT_TAKEN.get(villageId);
        if (taken == null) return;
        for (com.jrpetty.mcassistant.village.TownPlan.Lot lot : Layouts.lots(villageId)) {
            if (v.centre().getX() + lot.x() != gone.anchor().getX() || v.centre().getZ() + lot.z() != gone.anchor().getZ()) continue;
            for (long cell : lot.cells()) taken.remove(cell);
        }
    }

    /** The builders could not get to this lot: give it up, never pick it again,
     *  and have another look in half a minute. */
    public static void rejectSite(UUID villageId, String project, long gameTime) {
        // [econ32c] An age's building begun on its ground is not given up for a builder that could not get to it once (its
        // own walls in the way of a path from where a restart left the builder): set aside a few minutes, its ground kept,
        // up to a few times.
        if (AgeSites.holdGround(villageId, project)) {
            crewDone(villageId, project);
            defer(villageId, project, gameTime + 2400L, "the builders could not get to its ground just now");
            return;
        }
        // [econ51] A building with no lot of its own to change for (the wall round the heart, the courtyard, a manor on its
        // granted land, a shed or an office on its bank) gets the same ground again on the next look: it was taken up again
        // and again, its lead loading four hundred blocks of the stores' stone each time and handing them back, while the
        // houses behind it on the list read "cannot afford the house" against the stone in the lead's pack (grow-54's
        // thirty-five-folk town stood at four buildings from its third day). Set aside half a day, the list goes on.
        if (!usesALot(project)) {
            crewDone(villageId, project);
            defer(villageId, project, gameTime + 12000L, "the builders could not get to its ground; the next thing on the list first");
            LAST_PROJECT.put(villageId, gameTime - gapFor(villageId));
            return;
        }
        giveUpSite(villageId, project, gameTime);
        crewDone(villageId, project);
        long gap = gapFor(villageId);
        LAST_PROJECT.put(villageId, gameTime - gap + Math.min(600L, gap / 8));
    }

    /**
     * [theirs432] Is the ground set out for this building a village of villagers'? Then it is given up, for a lot of the town's own.
     * (A town that had grown up to its neighbours' doors set its chapel out on top of one of their houses, and its hands carried
     * earth there for six days, up over the roof, while every other building waited behind it.)
     */
    private static boolean onTheirs(net.minecraft.server.level.ServerLevel level, UUID villageId, String project, Site site) {
        if (site.radius() > 0 || !usesALot(project)) return false;
        if (WorksBegun.tooDeep(level, site.anchor().getY())) {                       // [deep433] (set out so by 0.432.0: another lot, nothing to put back)
            com.mojang.logging.LogUtils.getLogger().info("[MCA-BUILD] {}: the ground for the {} at {} is the bottom of the world: another lot for it",
                name(villageId), project, site.anchor().toShortString());
            Map<String, Site> set = SITES.get(villageId);
            if (set != null) set.remove(project);
            giveUpSite(villageId, project, level.getGameTime());
            return true;
        }
        Village here = get(villageId);
        if (here != null && NextTown.onTheirSquare(here, HomeSites.drawing(project), site.anchor(), site.facing())) {      // [square475] (set out so by 0.474.0)
            com.mojang.logging.LogUtils.getLogger().info("[MCA-BUILD] {}: the ground for the {} at {} is another town's square: another lot for it",
                name(villageId), project, site.anchor().toShortString());
            Map<String, Site> set = SITES.computeIfAbsent(villageId, k -> new ConcurrentHashMap<>());
            set.put(project, site);                                                   // (what was laid of it is taken up again with it)
            giveUpSite(villageId, project, level.getGameTime());
            return true;
        }
        int[] half = com.jrpetty.mcassistant.entity.goal.BuildGoal.footprint(HomeSites.drawing(project));
        boolean turned = site.facing().getAxis() == net.minecraft.core.Direction.Axis.X;
        if (!VanillaVillages.crowded(level, villageId, site.anchor(), turned ? half[1] : half[0], turned ? half[0] : half[1],
                () -> AgeSites.begun(HomeSites.drawing(project), site))) return false;
        com.mojang.logging.LogUtils.getLogger().info("[MCA-BUILD] {}: the ground for the {} at {}, {} is the villagers' own: another lot for it",
            name(villageId), project, site.anchor().getX(), site.anchor().getZ());
        giveUpSite(villageId, project, level.getGameTime());
        return true;
    }

    /** The ground set out for this building given up, and never picked again: what was laid of it taken up again, the digging for it called off. */
    private static void giveUpSite(UUID villageId, String project, long gameTime) {
        Map<String, Site> pending = SITES.get(villageId);
        Site gone = pending == null ? null : pending.remove(project);
        AgeSites.forget(villageId, project);                          // [econ32c] its ground given up
        HomeSites.letGo(villageId, project);                          // [homes97]
        WorksBegun.letGo(villageId, project);                         // [restart432]
        GroundCrew.callOff(villageId, project);                       // [0.381.0] (a plot nobody got to kept its lane's hand from every other)
        if (gone != null) {
            Restore.abandoned(villageId, new com.jrpetty.mcassistant.village.Ledger.Building(HomeSites.drawing(project), gone.anchor(), gone.facing()), gameTime);   // [integrity] what was laid of it comes down
            why(whyNot(villageId), TAKEN);
            BAD_LOTS.computeIfAbsent(villageId, k -> ConcurrentHashMap.newKeySet())
                .add(BlockPos.asLong(gone.anchor().getX(), 0, gone.anchor().getZ()));
        }
    }

    /** [econ51] Does this building go on a lot of the plan (another can be picked when one is given up)? */
    static boolean usesALot(String project) {
        return !(project.equals("fortify") || project.equals("court") || KnightManors.STRUCTURE.equals(project) || KnightManors.GRAND.equals(project)
            || project.equals(Divers.SHED) || project.equals(Harbours.OFFICE) || project.equals(Harbours.LIGHT));
    }

    private static final int WET = 0, CLIFF = 1, HEIGHT = 2, TRUNK = 3, BLOCKED = 4, TAKEN = 5;

    /** What a village's lot search turned down, and the last cliff it saw (where, and how high). */
    private static final class Why {
        final int[] n = new int[6];
        String lastCliff = "";
    }

    private static final Map<UUID, Why> WHY_NOT = new ConcurrentHashMap<>();

    private static Why whyNot(UUID villageId) {
        return WHY_NOT.computeIfAbsent(villageId, k -> new Why());
    }

    private static void why(@Nullable Why why, int reason) {
        if (why != null) why.n[reason]++;
    }

    /** Where the lot search has got to and what it has turned down, for the log:
     *  a village that cannot build has a reason, and it is one of these. */
    public static String lotReport(UUID villageId) {
        Why why = WHY_NOT.get(villageId);
        int[] w = why == null ? new int[6] : why.n;
        return "lap " + LAPS.getOrDefault(villageId, 0) + ", " + LOT_TAKEN.getOrDefault(villageId, java.util.Set.of()).size() + " of "
            + Layouts.lots(villageId).size() + " lots spoken for"
            + "; turned down: wet " + w[WET] + ", cliff " + w[CLIFF] + ", too high or low " + w[HEIGHT]
            + ", built on or rocky " + w[BLOCKED] + ", given up " + w[TAKEN]
            + (why == null || why.lastCliff.isEmpty() ? "" : "; last cliff " + why.lastCliff)
            + "; " + CityGrowth.report(villageId);                                                    // [city26]
    }

    /** Is the ground a lot here would stand on all in the world yet? */
    private static boolean lotLoaded(net.minecraft.server.level.ServerLevel level, int x, int z, int hx, int hz) {
        for (int dx : new int[]{ -hx, 0, hx }) {
            for (int dz : new int[]{ -hz, 0, hz }) {
                if (!Arrived.here(level, (x + dx) >> 4, (z + dz) >> 4)) return false;
            }
        }
        return true;
    }

    /** The height of the ground at the heart, or MIN_VALUE if it is not loaded. */
    private static int heartGround(net.minecraft.server.level.ServerLevel level, BlockPos centre) {
        if (!Arrived.here(level, centre.getX() >> 4, centre.getZ() >> 4)) return Integer.MIN_VALUE;
        return level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
            centre.getX(), centre.getZ());
    }


    /**
     * Level-enough, dry, clear-enough ground for a five-by-five building
     * centred here — or null. The anchor is the first free block above the
     * ground, which is the floor level every blueprint is measured from.
     *
     * <p>Ground that is nearly flat is built on where it lies. Ground that is
     * not — a hillside, a bank — is built UP to: the anchor is the highest of
     * the nine heights sampled, and the builder fills the columns that stop short
     * of the floor and takes down the tree leaves in the way (BuildGoal). The
     * first version insisted on ground flat to two blocks across seven, and on
     * rolling country found none within sixty-three blocks of the heart: a
     * village that never built a thing.
     */
    @Nullable
    private static BlockPos groundFor(net.minecraft.server.level.ServerLevel level, int x, int z,
                                      boolean needsClearance, int heartGround, int laps, @Nullable Why why) {
        return groundFor(level, x, z, 3, 3, needsClearance, heartGround, laps, 2, why);
    }

    /** [streetup423] Would a house go up on this lot, were there a street to it anybody could walk? (siteFor's own questions, the street aside.) */
    static boolean takesAHouse(net.minecraft.server.level.ServerLevel level, Village v, com.jrpetty.mcassistant.village.TownPlan.Lot lot) {
        UUID id = v.id();
        if (!CityGrowth.laidOut(id, lot) || lotKeptOff(id, v.centre(), lot) || CastleWall.keptOff(id, lot)) return false;
        int[] half = com.jrpetty.mcassistant.entity.goal.BuildGoal.footprint("house");
        if (half[0] > lot.halfAcross() || half[1] > lot.halfDeep()) return false;
        int x = v.centre().getX() + lot.x(), z = v.centre().getZ() + lot.z(), lh = Math.max(lot.halfAcross(), lot.halfDeep());
        if (VanillaVillages.meets(level, x - lh, z - lh, x + lh, z + lh, VanillaVillages.margin(level, id))) return false;
        net.minecraft.core.Direction back = direction(lot.back());
        if (Footways.crowds(id, "house", x, z, back, HomeSites.begun(id))) return false;
        boolean turned = back.getAxis() == net.minecraft.core.Direction.Axis.X;
        int hx = turned ? half[1] : half[0], hz = turned ? half[0] : half[1];
        if (!lotLoaded(level, x, z, hx, hz) || TownPlain.onSlope(id, x - hx - 1, z - hz - 1, x + hx + 1, z + hz + 1)) return false;
        BlockPos ground = groundFor(level, x, z, hx, hz, true, Integer.MIN_VALUE, LAPS.getOrDefault(id, 0), homesClimb(id, "house") ? 4 : 2, null);
        return ground != null && !Floods.lowGround(id, ground);
    }

    /** As above, for a footprint {@code hx} blocks each side across x and {@code hz} across z. */
    @Nullable
    private static BlockPos groundFor(net.minecraft.server.level.ServerLevel level, int x, int z, int hx, int hz,
                                      boolean needsClearance, int heartGround, int laps, int mostLaps, @Nullable Why why) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int dx : new int[]{ -hx, 0, hx }) {
            for (int dz : new int[]{ -hz, 0, hz }) {
                if (!Arrived.here(level, (x + dx) >> 4, (z + dz) >> 4)) return null;
                int h = com.jrpetty.mcassistant.entity.goal.BuildGoal.groundTop(level, x + dx, z + dz);
                // The ground itself has to be dry and something a wall can stand on.
                net.minecraft.world.level.block.state.BlockState top =
                    level.getBlockState(new BlockPos(x + dx, h - 1, z + dz));
                if (!top.getFluidState().isEmpty() || !top.isSolid()) { why(why, WET); return null; }
                lo = Math.min(lo, h);
                hi = Math.max(hi, h);
            }
        }
        int slope = hi - lo;
        if (slope > 4 + Math.min(laps, mostLaps)) {          // a cliff, not a lot
            why(why, CLIFF);
            if (why != null) why.lastCliff = x + "," + z + " from " + lo + " to " + hi;
            return null;
        }
        int y = slope <= 2 ? (lo + hi) / 2 : hi;
        // Level ground is not enough: it has to be ground the heart's people can walk to.
        // A plateau forty blocks above the village is flat and is nobody's lot.
        if (heartGround != Integer.MIN_VALUE && Math.abs(y - heartGround) > LOT_RISE + 8 * Math.min(laps, 2)) { why(why, HEIGHT); return null; }
        BlockPos at = new BlockPos(x, y, z);
        if (!needsClearance) return at;
        // Something already stands here — a house, a field, a rock — if much of the
        // footprint is not open air or something soft. A tree is not counted: the
        // builder takes its leaves and trunk down (BuildGoal), and gets the wood.
        int blocked = 0;
        for (int dx = -hx; dx <= hx; dx++) {
            for (int dz = -hz; dz <= hz; dz++) {
                for (int dy = 0; dy <= 1; dy++) {
                    BlockPos c = at.offset(dx, dy, dz);
                    net.minecraft.world.level.block.state.BlockState st = level.getBlockState(c);
                    if (com.jrpetty.mcassistant.entity.goal.BuildGoal.soft(st) || st.is(net.minecraft.tags.BlockTags.LEAVES)) continue;
                    if (st.is(net.minecraft.tags.BlockTags.LOGS)
                            && com.jrpetty.mcassistant.entity.goal.BuildGoal.isTreeLog(level, c)) continue;
                    blocked++;
                }
            }
        }
        int area = (2 * hx + 1) * (2 * hz + 1);
        if (blocked > Math.max(10, area / 5) + 12 * Math.min(laps, mostLaps)) { why(why, BLOCKED); return null; }
        return at;
    }

}
