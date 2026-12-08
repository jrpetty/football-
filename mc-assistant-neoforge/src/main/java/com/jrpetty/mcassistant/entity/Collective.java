package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * [eras] The other road at the market switch: a town that keeps its stores in common after it could have taken up
 * markets (EconomyEra.Route.COLLECTIVE). Neither road is the better one; each costs what the other does not.
 *
 * <ul>
 * <li><b>Which towns.</b> Its mind leans it ({@link #lean}): a planned state or a commune for its government, an
 *     egalitarian and self-reliant character, Hearth and Greenwood in office rather than the Ledger League, folk who value
 *     the larder and the hearth over wages and trade, a market town's poor, a collective's empty shelves; and a leader who
 *     pushes (the plan board's proposal). At the switch it decides; afterwards the council weighs it each week, and two
 *     sittings in a row past the line turn it (a collective reforms to markets, a market town collectivises). A planned
 *     state or a commune taking power collectivises at once; one losing it puts the question at once.</li>
 * <li><b>Rations and work points.</b> No wages: every folk eats out of the stores by need (the commons' way), and each
 *     working folk earns a point for each coin's worth of yesterday's work (two for the trades that make nothing to count:
 *     the watch, the carriers, the storekeepers), spent on extras out of the stores at their worth: a cake, a pie, honey,
 *     mead. Rent and the housing market stand down (homes by allotment); no private firm is chartered; no landlord lets;
 *     the bank lends nothing. Coin is struck for the treasury alone, for its dealings with other towns.</li>
 * <li><b>The plan.</b> Targets for each line of the town's work (food, timber, stone, ore, crafts), a day's worth each,
 *     set by the council from last week's output and what the town is short of, or by the leader on the plan board. Hands
 *     lean to the lines behind their target (Villages.share); a line far over it sheds a few. A town short of what the plan
 *     did not ask for has misjudged it: a shortage day, the rations thin, and the town's mind moves against the plan.</li>
 * <li><b>The cost and the gain.</b> Equal shares: the egalitarian are the happier, the merchants grumble and are the
 *     readier to leave; no firm of anybody's own, so fewer new ventures; the committees approve new learning slowly (a
 *     fifth off the day's research). Wealth is measured in goods (Wealth: a folk's fair share of the stores), so a
 *     well-stocked collective has nobody poor and an empty one has everybody so.</li>
 * </ul>
 */
public final class Collective {

    private Collective() {}

    /** The lean at which a town takes the collective at the switch, and the lines a later vote must pass twice. */
    public static final int CHOOSE_AT = 30, COLLECTIVISE_AT = 45, REFORM_AT = 10;
    /** The research the committees cost, in the hundred. */
    static final int RESEARCH_COST = 20;
    /** Points a working folk earns for showing up at a trade that makes nothing to count. */
    static final int POINTS_FOR_DUTY = 2;

    /** The plan's lines of work. */
    public enum Line {
        FOOD("food", "Food"), TIMBER("timber", "Timber"), STONE("stone", "Stone"), ORE("ore and metal", "Ore"), CRAFT("crafts", "Crafts");

        public final String words, cap;

        Line(String words, String cap) {
            this.words = words;
            this.cap = cap;
        }

        @Nullable
        public static Line named(@Nullable String s) {
            if (s == null) return null;
            try { return valueOf(s.trim().toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { return null; }
        }
    }

    static void resetForTests() { }

    // ------------------------------------------------------------------ the mind

    /**
     * How far the town leans to keeping its economy in common, -100 to 100: its government, its character, its governing
     * parties, its folk's values, how each road has gone for it, and the leader's push. Kept in its notes for the board.
     */
    public static int lean(UUID village) {
        double n = 0;
        Government.Form form = Government.of(village);
        n += switch (form) {
            case PLANNED -> 55;
            case COMMUNE -> 45;
            case CHAPLAIN, COUNCIL -> 5;
            case GUILD -> -20;
            case LORD -> -10;
            case DEMOCRACY -> -5;
            default -> 0;
        };
        n += 0.5 * Ethos.lean(village, Ethos.Axis.RANK) - 0.4 * Ethos.lean(village, Ethos.Axis.TRADE) + 0.1 * Ethos.lean(village, Ethos.Axis.WAYS);
        double parties = 0;
        try {
            for (Factions.Party p : Factions.governing(village)) {
                parties += switch (p) {
                    case HEARTH -> 6;
                    case GREENWOOD -> 8;
                    case OLD_ROAD -> 3;
                    case LEDGER -> -12;
                    case LANTERN -> -5;
                    default -> 0;
                };
            }
        } catch (RuntimeException ignored) { }
        n += Math.max(-20, Math.min(20, parties));
        int common = 0, market = 0, folk = 0;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || !f.persona().rolled()) continue;
            folk++;
            Values.Value top = Values.top(f);
            if (top == Values.Value.FOOD || top == Values.Value.HOMES) common++;
            else if (top == Values.Value.WEALTH || top == Values.Value.PROGRESS) market++;
        }
        if (folk > 0) n += 15.0 * (common - market) / folk;
        n -= 3 * Math.min(7, shortageDays(village, EconomyEra.today()));
        if (EconomyEra.market(village)) n += 20.0 * poorShare(village);
        n += push(village);
        int out = (int) Math.round(Math.max(-100, Math.min(100, n)));
        return out;
    }

    /** At the switch: does the town take the collective road? */
    static boolean decide(UUID village) {
        int l = lean(village);
        Ledger.note(village, EconomyEra.LEAN, Integer.toString(l));
        return l >= CHOOSE_AT;
    }

    /** An old save's town: collective only if a planned state or a commune governs it. */
    static boolean mindedAtConversion(UUID village) {
        Government.Form f = Government.of(village);
        return f == Government.Form.PLANNED || f == Government.Form.COMMUNE;
    }

    /** The share of a market town's grown folk that are poor (0 to 1). */
    static double poorShare(UUID village) {
        int poor = 0, n = 0;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby()) continue;
            n++;
            if (Wealth.tier(f) == Wealth.Tier.POOR) poor++;
        }
        return n == 0 ? 0 : poor / (double) n;
    }

    /** The leader's push on the plan board: -25 (toward markets), 0, or 25 (toward the collective). */
    public static int push(UUID village) {
        String n = Ledger.note(village, "plan.push");
        try { return n == null || n.isEmpty() ? 0 : Math.max(-25, Math.min(25, Integer.parseInt(n))); } catch (NumberFormatException e) { return 0; }
    }

    /** The leader pushes the town one way (-1 markets, 0 neither, 1 the collective): the plan board's proposal. */
    public static String propose(UUID village, int way, String by) {
        int p = Integer.signum(way) * 25;
        Ledger.note(village, "plan.push", Integer.toString(p));
        String town = Villages.name(village);
        if (p == 0) return "You withdrew your proposal. The council will weigh " + town + "'s road on its own.";
        Villages.tell(village, EconomyEra.today(), by + " put it to the council that " + town
            + (p > 0 ? " should keep its stores in common" : " should take up markets"));
        return "You put it to the council: " + (p > 0 ? "the stores held in common, the plan on the hall door" : "markets, wages and private trade")
            + ". It weighs the town's road at its weekly sitting.";
    }

    // ------------------------------------------------------------------ the weekly weighing

    /**
     * The council weighs the town's road (EconomyEra.morning, every morning in a coin town; the vote at its weekly sitting):
     * a planned state or commune newly in power collectivises at once, one out of power puts the question at once; else
     * two sittings in a row past the line turn it.
     */
    static void weigh(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        String gov = Government.of(id).name();
        String was = Ledger.note(id, "era.gov");
        Ledger.note(id, "era.gov", gov);
        boolean planned = mindedAtConversion(id);
        EconomyEra.Route route = EconomyEra.route(id);
        if (was != null && !was.isEmpty() && !was.equals(gov)) {
            if (planned && route == EconomyEra.Route.MARKET) {
                turn(level, v, EconomyEra.Route.COLLECTIVE, day, "the new " + (gov.equals("PLANNED") ? "committee" : "commune") + " took the workshops and the stores into common hands");
                return;
            }
            if (!planned && route == EconomyEra.Route.COLLECTIVE && lean(id) < CHOOSE_AT) {
                turn(level, v, EconomyEra.Route.MARKET, day, "the new government put the stores up for trade again");
                return;
            }
        }
        if (day % 7 != 3) return;                                      // the council sits this evening (VillageBoards)
        int l = lean(id);
        Ledger.note(id, EconomyEra.LEAN, Integer.toString(l));
        int run = parseInt(Ledger.note(id, "era.leanrun"));
        boolean past = route == EconomyEra.Route.MARKET ? l >= COLLECTIVISE_AT : l <= REFORM_AT;
        run = past ? run + 1 : 0;
        Ledger.note(id, "era.leanrun", Integer.toString(run));
        if (run < 2) return;
        Ledger.note(id, "era.leanrun", "0");
        int seats = Math.max(5, Math.min(15, Villages.headcount(id) / 4));
        int yes = (int) Math.round(seats * Math.max(0.51, Math.min(0.95, route == EconomyEra.Route.MARKET ? 0.5 + l / 200.0 : 0.5 + (CHOOSE_AT - l) / 200.0)));
        String vote = " (" + yes + " to " + (seats - yes) + ")";
        if (route == EconomyEra.Route.MARKET) turn(level, v, EconomyEra.Route.COLLECTIVE, day, "the council voted to hold the stores in common" + vote);
        else turn(level, v, EconomyEra.Route.MARKET, day, "the council voted to reform to markets" + vote);
    }

    /** The town turns its road: written, told, and what changes said. */
    static void turn(ServerLevel level, Villages.Village v, EconomyEra.Route to, long day, String why) {
        UUID id = v.id();
        if (EconomyEra.route(id) == to) return;
        EconomyEra.Stage s = EconomyEra.stage(id);
        if (to == EconomyEra.Route.COLLECTIVE && s == EconomyEra.Stage.CAPITAL) s = EconomyEra.Stage.COIN;   // the bank's lending stops
        EconomyEra.advance(level, v, s, to, day);
        String town = Villages.name(id);
        String line = to == EconomyEra.Route.COLLECTIVE
            ? town + " collectivised: " + why + "; wages give way to rations and work points, rents to allotment, and the plan goes up on the hall door"
            : town + " reformed to markets: " + why + "; wages, shops and rents come back, and the plan comes down";
        Villages.tell(id, day, line);
        Market.assemblyNews(id, "Hear this: " + EconomyEra.capital(line) + ".");
        Ledger.note(id, EconomyEra.NEWS, day + "|" + to.name() + "|" + line);
    }

    private static int parseInt(@Nullable String s) {
        try { return s == null || s.isEmpty() ? 0 : Integer.parseInt(s); } catch (NumberFormatException e) { return 0; }
    }

    // ------------------------------------------------------------------ the collective's morning

    /** The collective's morning: yesterday's work points, the extras drawn on them, the plan's targets and how it did. */
    static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        long earned = 0, spent = 0;
        int extras = 0;
        for (AssistantEntity a : Villages.folkOf(id)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || f.stationTask() == AssistantEntity.StationTask.NONE) continue;
            int made = Economy.madeYesterday(f);
            int pts = made > 0 ? made : producer(f.stationTask()) ? 0 : POINTS_FOR_DUTY;
            if (pts > 0) {
                points(id, f.getUUID(), pts);
                earned += pts;
            }
            int[] got = extra(level, v, f);
            if (got[0] > 0) { extras++; spent += got[1]; }
        }
        Map<Line, Integer> target = targets(level, id);
        Map<Line, Integer> made = made(id);
        StringBuilder sb = new StringBuilder();
        for (Line l : Line.values()) {
            int t = target.getOrDefault(l, 0), m = made.getOrDefault(l, 0);
            if (sb.length() > 0) sb.append(';');
            sb.append(l.name()).append('=').append(m).append('/').append(t);
        }
        Ledger.note(id, "plan.day", day + "|" + earned + "|" + spent + "|" + extras + "|" + sb);
        // A shortage the plan did not ask for: the plan misjudged it.
        boolean shortFood = Market.hungry(id) || Villages.steadyStock(level, v, Villages.Task.FOOD, day) * 2 < Villages.larderForBirth(id);
        if (shortFood && target.getOrDefault(Line.FOOD, 0) <= made.getOrDefault(Line.FOOD, 0)) {
            Ledger.note(id, "plan.short", Long.toString(day));
            int days = parseInt(Ledger.note(id, "plan.shortdays")) + 1;
            Ledger.note(id, "plan.shortdays", Integer.toString(days));
            if (days % 3 == 1) Villages.tell(id, day, "the plan misjudged the larder: food short, and the rations thin");
        } else if (!shortFood) {
            Ledger.note(id, "plan.shortdays", Integer.toString(Math.max(0, parseInt(Ledger.note(id, "plan.shortdays")) - 1)));
        }
    }

    /** A trade whose work is counted in what it makes. */
    static boolean producer(AssistantEntity.StationTask t) {
        return switch (t) {
            case GUARD, HAUL, STORE, SCOUT, BANK, FERRY -> false;
            default -> true;
        };
    }

    /** A folk's work points, all told. */
    public static int points(UUID village, UUID folk) {
        return parseInt(Ledger.note(village, "plan.pts/" + folk));
    }

    static void points(UUID village, UUID folk, int delta) {
        Ledger.note(village, "plan.pts/" + folk, Integer.toString(Math.max(0, points(village, folk) + delta)));
    }

    /** The extras a folk may draw on its points: what is on the board's list of treats. */
    private static final List<net.minecraft.world.item.Item> EXTRAS = List.of(Items.CAKE, Items.PUMPKIN_PIE, Items.HONEY_BOTTLE, Items.COOKIE,
        Items.APPLE, Items.BAKED_POTATO);

    /** One extra out of the stores on a folk's points (the dearest it can afford): {drawn, points spent}. */
    static int[] extra(ServerLevel level, Villages.Village v, VillageFolkEntity f) {
        UUID id = v.id();
        int pts = points(id, f.getUUID());
        if (pts <= 0 || f.countCarried(s -> EXTRAS.contains(s.getItem())) >= 2) return new int[2];
        for (net.minecraft.world.item.Item it : EXTRAS) {
            int cost = (int) Math.max(1, Math.ceil(Barter.worth(new ItemStack(it))));
            if (cost > pts) continue;
            Predicate<ItemStack> same = s -> s.is(it);
            if (Market.stock(level, id, same) < 2) continue;
            List<ItemStack> got = Barter.fromStores(level, v, same, 1);
            if (got.isEmpty()) continue;
            for (ItemStack s : got) {
                ItemStack left = f.insertGiven(s);
                if (!left.isEmpty()) { Market.intoStores(level, id, left); return new int[2]; }
            }
            points(id, f.getUUID(), -cost);
            return new int[]{ 1, cost };
        }
        return new int[2];
    }

    /** The plan's line for a trade. */
    @Nullable
    static Line lineOf(AssistantEntity.StationTask t) {
        return switch (t) {
            case FARM, FISH, HUNT, RANCH, BEEKEEP, COOK -> Line.FOOD;
            case WOOD -> Line.TIMBER;
            case MINE -> Line.STONE;
            case SMELT, CAVE -> Line.ORE;
            case SMITH, TAILOR, BREW, ENCHANT, SHOP, FLETCHER, GOLEMS -> Line.CRAFT;
            default -> null;
        };
    }

    /** Yesterday's output by the plan's lines, coins' worth. */
    static Map<Line, Integer> made(UUID village) {
        Map<Line, Integer> out = new EnumMap<>(Line.class);
        double[] k = Economy.kindsYesterday(village);
        if (k == null) return out;
        out.put(Line.FOOD, (int) Math.round(k[Economy.Kind.FOOD.ordinal()] + k[Economy.Kind.ANIMAL.ordinal()] + k[Economy.Kind.PLANT.ordinal()]));
        out.put(Line.TIMBER, (int) Math.round(k[Economy.Kind.TIMBER.ordinal()]));
        out.put(Line.STONE, (int) Math.round(k[Economy.Kind.STONE.ordinal()]));
        out.put(Line.ORE, (int) Math.round(k[Economy.Kind.ORE.ordinal()]));
        out.put(Line.CRAFT, (int) Math.round(k[Economy.Kind.CRAFT.ordinal()]));
        return out;
    }

    /**
     * The plan's targets, a day's worth for each line: the leader's where it set them on the plan board, else the
     * council's: last week's output a tenth up, and food a quarter up while the town is short of it.
     */
    public static Map<Line, Integer> targets(ServerLevel level, UUID village) {
        Map<Line, Integer> out = new EnumMap<>(Line.class);
        Map<Line, Integer> made = made(village);
        boolean shortFood = Market.hungry(village);
        for (Line l : Line.values()) {
            String set = Ledger.note(village, "plan.target/" + l.name());
            int t = parseInt(set);
            if (set == null || set.isEmpty() || t <= 0) {
                int m = made.getOrDefault(l, 0);
                t = (int) Math.round(Math.max(1, m) * (l == Line.FOOD && shortFood ? 1.25 : 1.1));
            }
            out.put(l, t);
        }
        return out;
    }

    /** The leader sets a line's target (0: back to the council's). Returns what to tell it. */
    public static String setTarget(UUID village, Line l, int target, String by) {
        if (target <= 0) {
            Ledger.forget(village, "plan.target/" + l.name());
            return "The " + l.words + " target is the council's again.";
        }
        int t = Math.max(1, Math.min(999, target));
        Ledger.note(village, "plan.target/" + l.name(), Integer.toString(t));
        Villages.tell(village, EconomyEra.today(), by + " set the plan's " + l.words + " target at " + t + " a day");
        return "The plan's " + l.words + " target is " + t + " a day now.";
    }

    /** Hands lean to the plan's lines behind their target, and away from a line far over (Villages.share). */
    public static double shareLean(@Nullable UUID village, AssistantEntity.StationTask t) {
        if (village == null || !EconomyEra.collective(village)) return 1.0;
        Line l = lineOf(t);
        if (l == null) return 1.0;
        int[] mt = dayOf(village, l);
        if (mt == null || mt[1] <= 0) return 1.0;
        double f = mt[0] / (double) mt[1];
        return f < 0.9 ? 1.25 : f > 1.3 ? 0.85 : 1.0;
    }

    /** Yesterday's {made, target} for a line, from the plan's morning, or null. */
    @Nullable
    static int[] dayOf(UUID village, Line l) {
        String n = Ledger.note(village, "plan.day");
        if (n == null || n.isEmpty()) return null;
        String[] p = n.split("\\|");
        if (p.length < 5) return null;
        for (String part : p[4].split(";")) {
            int eq = part.indexOf('='), sl = part.indexOf('/');
            if (eq <= 0 || sl <= eq || !part.substring(0, eq).equals(l.name())) continue;
            return new int[]{ parseInt(part.substring(eq + 1, sl)), parseInt(part.substring(sl + 1)) };
        }
        return null;
    }

    /** Days of misjudged shortage lately. */
    static int shortageDays(UUID village, long day) {
        return parseInt(Ledger.note(village, "plan.shortdays"));
    }

    /** The committees' slowness with new learning (CityTree.rate): a fifth off in a collective. */
    public static int researchPercent(UUID village, List<String> why) {
        if (!EconomyEra.collective(village)) return 0;
        why.add("the plan's committees approve new work slowly -" + RESEARCH_COST + "%");
        return -RESEARCH_COST;
    }

    /** A merchant's heart in a planned town: what pushes it to leave (Migration.push). */
    public static int push(VillageFolkEntity f) {
        UUID id = f.ownerId();
        if (id == null || !EconomyEra.collective(id) || !f.persona().rolled()) return 0;
        Values.Value top = Values.top(f);
        return top == Values.Value.WEALTH ? 12 : top == Values.Value.PROGRESS ? 5 : 0;
    }

    /** Why no private business may be opened in a collective (Regimes.businessBarred), or null. */
    @Nullable
    public static String businessBarred(@Nullable UUID village) {
        if (village == null) return null;
        if (EconomyEra.collective(village)) return Villages.name(village) + " keeps its economy in common: no private business is chartered. "
            + "Work a shift for the town instead, or wait for a reform to markets.";
        if (!EconomyEra.market(village) && EconomyEra.tracked(village)) return "There's no coin in " + Villages.name(village)
            + " yet, so nothing to run a business for: the town works for its stores. A business opens once it strikes coin.";
        return null;
    }

    // ------------------------------------------------------------------ the folk, the board, the press

    /** Equal shares, by what a folk values; thin rations for all. */
    static int mood(VillageFolkEntity f, long day, int m, List<Object[]> why) {
        UUID id = f.ownerId();
        if (id == null || !EconomyEra.collective(id) || !f.persona().rolled()) return m;
        Values.Value top = Values.top(f);
        if (top == Values.Value.FOOD || top == Values.Value.HOMES) { m += 3; why.add(new Object[]{"equalshare", 3}); }
        else if (top == Values.Value.WEALTH) { m -= 4; why.add(new Object[]{"planwage", 4}); }
        long shortOn = parseLong(Ledger.note(id, "plan.short"));
        if (shortOn >= 0 && day - shortOn <= 1) { m -= 5; why.add(new Object[]{"rations", 5}); }
        return m;
    }

    private static long parseLong(@Nullable String s) {
        try { return s == null || s.isEmpty() ? -10 : Long.parseLong(s); } catch (NumberFormatException e) { return -10; }
    }

    @Nullable
    static String reason(VillageFolkEntity f, String why, RandomSource r) {
        return switch (why) {
            case "equalshare" -> EconomyEra.pick(r, "Everybody eats from the same stores here. Suits me.",
                "Nobody goes without while the stores are full. That's how it should be.",
                "My neighbour's no better off than me, and no worse. I sleep sound.",
                "Points for the work, bread for everyone. Fair enough.",
                "No landlord at the door. The council gave us the house and that's that.",
                "We all pull the same rope. You feel it, in a town like this.");
            case "planwage" -> EconomyEra.pick(r, "I work twice as hard as some and draw the same bread.",
                "Points. You can't build a life on points.",
                "There's a town down the road where your work's your own. I think about it.",
                "The plan says how many loaves. The plan's never baked a loaf.",
                "I'd open a shop if they'd let me. They won't.",
                "Equal shares is fine until you're the one doing the work.");
            case "rations" -> EconomyEra.pick(r, "The rations were thin this morning. The plan got it wrong again.",
                "Half a loaf and a speech about the harvest. Wonderful.",
                "Somebody on the committee can't count sacks of wheat.",
                "We're short, and the target was met. Make that make sense.",
                "The stores are bare and the plan's still on the hall door, cheerful as you like.",
                "Thin rations. The council says next week. The council always says next week.");
            default -> null;
        };
    }

    /** The board's line in a collective: the plan's lines against their targets, yesterday's points and extras. */
    @Nullable
    public static String boardLine(ServerLevel level, UUID village) {
        String n = Ledger.note(village, "plan.day");
        if (n == null || n.isEmpty()) return "The plan: its first targets go up on the hall door tomorrow morning.";
        String[] p = n.split("\\|");
        if (p.length < 5) return null;
        List<String> lines = new ArrayList<>();
        for (Line l : Line.values()) {
            int[] mt = dayOf(village, l);
            if (mt == null || mt[1] <= 0) continue;
            lines.add(l.words + " " + (int) Math.round(100.0 * mt[0] / mt[1]) + "%");
        }
        return "The plan: " + (lines.isEmpty() ? "no targets yet" : String.join(", ", lines)) + " of target yesterday; "
            + p[1] + " work points earned, " + p[3] + " extras drawn on them" + (shortageDays(village, 0) > 0 ? "; rations short lately" : "") + ".";
    }

    @Nullable
    static String gazette(UUID village, long day) {
        net.minecraft.server.MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        return server == null ? null : boardLine(server.overworld(), village);
    }

    /** The plan board's page (EraScreen): the lines, their targets and yesterday's output, the points and the lean. */
    public static net.minecraft.nbt.CompoundTag page(ServerLevel level, UUID village) {
        net.minecraft.nbt.CompoundTag t = new net.minecraft.nbt.CompoundTag();
        Map<Line, Integer> target = targets(level, village);
        Map<Line, Integer> made = made(village);
        net.minecraft.nbt.ListTag lines = new net.minecraft.nbt.ListTag();
        for (Line l : Line.values()) {
            net.minecraft.nbt.CompoundTag x = new net.minecraft.nbt.CompoundTag();
            x.putString("line", l.name());
            x.putString("words", l.cap);
            x.putInt("target", target.getOrDefault(l, 0));
            x.putInt("made", made.getOrDefault(l, 0));
            String set = Ledger.note(village, "plan.target/" + l.name());
            x.putBoolean("set", set != null && !set.isEmpty());
            lines.add(x);
        }
        t.put("lines", lines);
        t.putInt("lean", lean(village));
        t.putInt("push", push(village));
        t.putString("gov", Government.of(village).words);
        String own = boardLine(level, village);
        t.putString("plan", own == null ? "" : own);
        return t;
    }
}
