package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.TownMindConfig;
import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * [mayormind] Wages by industry (page "industry"): the leader sets each of the town's industries' pay, from seventy to a
 * hundred and forty in the hundred of its going rate, looking at how each is doing: its hands and their spirits, what it
 * made since the morning, its goods in the stores against what the town wants of them (short, tight, enough, plenty), and
 * what its pay costs the treasury.
 *
 * <p>The pay does what it says. The town's hands at an industry are paid at its rate out of the treasury (Market.payWages);
 * a good wage lifts their spirits and their pace (VillageFolkEntity.refreshMood, skillWorkPercent), a poor one sinks both;
 * a rise or a cut is felt for three days, and the hands think the better or worse of the leader for it. A hand is drawn to
 * a trade paying a tenth more that is short of hands or goods, out of one with enough (one a morning). Cut a trade that is
 * short, and its hands grumble; cut hard and leave it, and they down tools for a day. Raise one drowning in its goods, and
 * the coin is thrown away (the page says how much a day). The folk of each trade say what they make of it, and the others
 * say what they make of that.
 *
 * <p>The chapel's stipend and the school's purse are paid here too, out of the treasury, to the chaplain and the teacher.
 *
 * <p>A folk leader uses the same pay, by simple sums each morning (IndustryMath.aiTarget): short and wanting goes up, a glut
 * comes down, a thin treasury comes down, and the town's mind leans it (a martial town's watch, a mercantile town's trade).
 */
public final class IndustryWages implements PlayerLife.Page {

    /** The town's industries: the trades each covers, as the job model has them. */
    public enum Industry {
        FARMING("Farming", "the farmers", Items.WHEAT, StationTask.FARM, StationTask.RANCH, StationTask.BEEKEEP),
        FISHING("Fishing", "the fishers", Items.COD, StationTask.FISH, StationTask.DIVER),
        FORESTRY("Forestry", "the woodcutters", Items.OAK_LOG, StationTask.WOOD),
        MINING("Mining", "the miners", Items.IRON_PICKAXE, StationTask.MINE, StationTask.SMELT, StationTask.CAVE),
        SMITHING("Smithing", "the smiths", Items.ANVIL, StationTask.SMITH, StationTask.FLETCHER),
        HUNTING("Hunting", "the hunters", Items.BOW, StationTask.HUNT),
        KITCHENS("Kitchens", "the cooks and brewers", Items.BREAD, StationTask.COOK, StationTask.BREW),
        CLOTH("Cloth", "the tailors", Items.WHITE_WOOL, StationTask.TAILOR),
        TRADE("Trade", "the traders", Items.EMERALD, StationTask.SHOP, StationTask.STORE, StationTask.HAUL, StationTask.EMERALD,
            StationTask.BANK),
        WATCH("The watch", "the watch", Items.IRON_SWORD, StationTask.GUARD, StationTask.GOLEMS),
        CRAFTS("Learned crafts", "the craftsfolk", Items.ENCHANTED_BOOK, StationTask.ENCHANT, StationTask.CARTOGRAPHER, StationTask.REDSTONE,
            StationTask.FIREWORKS, StationTask.SCOUT, StationTask.NETHER),
        CARE("Healing and the ferry", "the healers", Items.GLISTERING_MELON_SLICE, StationTask.HEAL, StationTask.FERRY);

        public final String label, hands;
        public final Item icon;
        public final StationTask[] trades;

        Industry(String label, String hands, Item icon, StationTask... trades) {
            this.label = label;
            this.hands = hands;
            this.icon = icon;
            this.trades = trades;
        }

        public boolean covers(StationTask t) {
            for (StationTask x : trades) if (x == t) return true;
            return false;
        }

        /** "farming", "the watch". */
        public String word() {
            return this == WATCH ? "the watch" : label.toLowerCase(Locale.ROOT);
        }
    }

    /** The industry of a trade, or null (no trade). */
    @Nullable
    public static Industry of(StationTask t) {
        if (t == null || t == StationTask.NONE) return null;
        for (Industry i : Industry.values()) if (i.covers(t)) return i;
        return null;
    }

    /** The stipends the treasury pays: the chapel's and the school's, nought, two or four coins a day. */
    public enum Stipend {
        CHAPEL("The chapel's stipend", "chapel", Items.BELL), SCHOOL("The school's purse", "school", Items.BOOK);

        public final String label, building;
        public final Item icon;

        Stipend(String label, String building, Item icon) {
            this.label = label;
            this.building = building;
            this.icon = icon;
        }
    }

    /** How an industry is doing, as the page and the morning see it. */
    public record Perf(Industry ind, int workers, int pct, int bill, int extra, int morale, double ratio, IndustryMath.Supply supply,
                       String stores, int output, int pace, boolean strike, int grumbled, int wasted) {}

    // ------------------------------------------------------------------ what is kept

    /** The day's state of each town's industries, not worth a save: the deeds at the morning, the last morning's output. */
    private static final Map<UUID, Integer> SNAP = new ConcurrentHashMap<>();
    private static final Map<String, Integer> OUTPUT = new ConcurrentHashMap<>();
    /** Whose mind a change of pay is on (folk to {day, delta}), for its spirits. */
    private static final Map<UUID, long[]> FELT = new ConcurrentHashMap<>();
    /** The last movers and lines, for the tests: "Bree: FARM>GUARD". */
    private static final List<String> NEWS = new java.util.concurrent.CopyOnWriteArrayList<>();

    public static void resetForTests() {
        SNAP.clear();
        OUTPUT.clear();
        FELT.clear();
        NEWS.clear();
    }

    static Map<String, String> notes(UUID village, String key) {
        Map<String, String> m = new LinkedHashMap<>();
        String s = Ledger.note(village, key);
        if (s == null || s.isEmpty()) return m;
        for (String one : s.split(";")) {
            int eq = one.indexOf('=');
            if (eq > 0) m.put(one.substring(0, eq), one.substring(eq + 1));
        }
        return m;
    }

    static void notes(UUID village, String key, Map<String, String> m) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) {
            if (sb.length() > 0) sb.append(';');
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        Ledger.note(village, key, sb.toString());
    }

    static int num(@Nullable String s, int fallback) {
        if (s == null || s.isEmpty()) return fallback;
        try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return fallback; }
    }

    /** An industry's pay, in the hundred of its going rate (100 till the leader sets it). */
    public static int pay(@Nullable UUID village, Industry ind) {
        if (village == null) return IndustryMath.USUAL;
        return IndustryMath.clampPay(num(notes(village, "mind.wages").get(ind.name()), IndustryMath.USUAL));
    }

    /** Every industry's pay. */
    public static Map<Industry, Integer> pays(UUID village) {
        Map<Industry, Integer> out = new EnumMap<>(Industry.class);
        Map<String, String> m = notes(village, "mind.wages");
        for (Industry i : Industry.values()) out.put(i, IndustryMath.clampPay(num(m.get(i.name()), IndustryMath.USUAL)));
        return out;
    }

    static void putPay(UUID village, Industry ind, int pct) {
        Map<String, String> m = notes(village, "mind.wages");
        if (pct == IndustryMath.USUAL) m.remove(ind.name());
        else m.put(ind.name(), Integer.toString(pct));
        notes(village, "mind.wages", m);
    }

    /** What the state of an industry is kept as: "grumble=2;strike=14;chg=12;delta=10". */
    static Map<String, String> state(UUID village, Industry ind) {
        return notes(village, "mind.ind." + ind.name());
    }

    static void state(UUID village, Industry ind, Map<String, String> m) {
        notes(village, "mind.ind." + ind.name(), m);
    }

    public static int stipend(@Nullable UUID village, Stipend s) {
        return village == null ? 0 : Math.max(0, Math.min(4, num(notes(village, "mind.stipend").get(s.name()), 0)));
    }

    static void putStipend(UUID village, Stipend s, int n) {
        Map<String, String> m = notes(village, "mind.stipend");
        if (n <= 0) m.remove(s.name());
        else m.put(s.name(), Integer.toString(n));
        notes(village, "mind.stipend", m);
    }

    /** Is an industry on strike today? */
    public static boolean onStrike(@Nullable UUID village, Industry ind, long day) {
        return village != null && num(state(village, ind).get("strike"), -10) == day;
    }

    // ------------------------------------------------------------------ the hooks: pay, spirits, pace

    /** Is this folk paid by the town for its work (not a private firm's hand)? */
    static boolean townPaid(UUID village, VillageFolkEntity f) {
        return Enterprise.employerOf(village, f) == null;
    }

    /** A town-paid hand's wage at its industry's pay (Market.payWages). */
    public static int payFor(UUID village, VillageFolkEntity f, int wage) {
        Industry ind = of(f.stationTask());
        if (ind == null || wage <= 0) return wage;
        int pct = pay(village, ind);
        if (pct == IndustryMath.USUAL) return wage;
        if (onStrike(village, ind, f.level().getDayTime() / 24000L)) return wage / 2;     // a striker draws half: the strike fund, as it were
        return Math.max(IndustryMath.pay(wage, pct), LabourMarket.minimumWage(village));   // [glue5] a cut never under the minimum wage
    }

    /** Its spirits, by its pay (VillageFolkEntity.refreshMood): paid well or poorly, a rise or a cut lately, a strike. */
    public static int mood(VillageFolkEntity f, long day, int m, List<Object[]> why) {
        UUID village = f.ownerId();
        if (village == null || f.isBaby()) return m;
        Industry ind = of(f.stationTask());
        if (ind == null) return m;
        int pct = pay(village, ind);
        if (pct != IndustryMath.USUAL && townPaid(village, f)) {
            int d = IndustryMath.mood(pct);
            if (d != 0) { m += d; why.add(new Object[]{ d > 0 ? "wellpaid" : "underpaid", Math.abs(d) }); }
        }
        long[] felt = FELT.get(f.getUUID());
        if (felt == null) {
            Map<String, String> st = state(village, ind);
            long chg = num(st.get("chg"), -100);
            if (chg >= 0) felt = new long[]{ chg, num(st.get("delta"), 0) };
        }
        if (felt != null && day - felt[0] <= 2 && day >= felt[0] && felt[1] != 0) {
            int d = IndustryMath.changeMood((int) felt[1]);
            m += d;
            why.add(new Object[]{ d > 0 ? "wagerise" : "wagecut", Math.abs(d) });
        }
        if (onStrike(village, ind, day)) { m -= 6; why.add(new Object[]{ "strike", 6 }); }
        return m;
    }

    /** Its pace, by its pay (VillageFolkEntity.skillWorkPercent); a striker does next to nothing. */
    public static int workPercent(VillageFolkEntity f) {
        UUID village = f.ownerId();
        if (village == null || f.isBaby()) return 0;
        Industry ind = of(f.stationTask());
        if (ind == null) return 0;
        int pct = pay(village, ind);
        boolean strike = onStrike(village, ind, f.level().getDayTime() / 24000L);
        if (pct == IndustryMath.USUAL && !strike) return 0;
        return townPaid(village, f) ? IndustryMath.workPercent(pct, strike) : 0;
    }

    /** What its spirits' reasons sound like (FolkTalk.reason). */
    public static String moodWords(VillageFolkEntity f, String why) {
        Industry ind = of(f.stationTask());
        String hands = ind == null ? "us" : ind.hands;
        String title = f.ownerId() == null ? "" : Government.title(f.ownerId());
        return switch (why) {
            case "wellpaid" -> MindLines.pay(f.getRandom(), MindLines.Kind.WELL_PAID, hands, title, "");
            case "underpaid" -> MindLines.pay(f.getRandom(), MindLines.Kind.UNDER_PAID, hands, title, "");
            case "wagerise" -> MindLines.pay(f.getRandom(), MindLines.Kind.WAGE_RISE_MOOD, hands, title, "");
            case "wagecut" -> MindLines.pay(f.getRandom(), MindLines.Kind.WAGE_CUT_MOOD, hands, title, "");
            case "strike" -> MindLines.pay(f.getRandom(), MindLines.Kind.STRIKE_MOOD, hands, title, "");
            default -> "";
        };
    }

    // ------------------------------------------------------------------ how each is doing

    static List<VillageFolkEntity> hands(UUID village, Industry ind) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (a instanceof VillageFolkEntity f && !f.isBaby() && f.isAlive() && ind.covers(f.stationTask())) out.add(f);
        }
        return out;
    }

    /** Does the town want this industry at all yet (any of its trades wanted, with somewhere to work)? */
    static boolean wanted(UUID village, Industry ind) {
        for (StationTask t : ind.trades) if (Villages.wants(village, t) && Villages.craftReady(village, t)) return true;
        return false;
    }

    /** Its hands against the town's shape for it: how many it has, and how many it should. */
    static double[] handsVsShape(UUID village, Industry ind, int have) {
        double target = 0;
        for (StationTask t : ind.trades) {
            int at = 0;
            for (AssistantEntity a : Villages.folkOf(village)) if (a.stationTask() == t && !a.isBaby()) at++;
            target += Math.max(0, at - Villages.share(village, t));
        }
        return new double[]{ have, target };
    }

    private static final Predicate<ItemStack> FISH = s -> s.is(Items.COD) || s.is(Items.SALMON) || s.is(Items.COOKED_COD) || s.is(Items.COOKED_SALMON)
        || s.is(Items.TROPICAL_FISH) || s.is(Items.PUFFERFISH) || s.is(Items.DRIED_KELP) || s.is(Items.KELP);
    private static final Predicate<ItemStack> MEAT = s -> s.is(Items.BEEF) || s.is(Items.PORKCHOP) || s.is(Items.MUTTON) || s.is(Items.CHICKEN)
        || s.is(Items.RABBIT) || s.is(Items.LEATHER) || s.is(Items.RABBIT_HIDE) || s.is(Items.FEATHER);
    private static final Predicate<ItemStack> COOKED = s -> s.is(Items.BREAD) || s.is(Items.COOKED_BEEF) || s.is(Items.COOKED_PORKCHOP)
        || s.is(Items.COOKED_MUTTON) || s.is(Items.COOKED_CHICKEN) || s.is(Items.COOKED_RABBIT) || s.is(Items.BAKED_POTATO)
        || s.is(Items.PUMPKIN_PIE) || s.is(Items.MUSHROOM_STEW) || s.is(Items.RABBIT_STEW) || s.is(Items.BEETROOT_SOUP) || s.is(Items.CAKE)
        || s.is(Items.COOKIE) || s.is(Items.HONEY_BOTTLE) || s.is(Items.POTION);
    private static final Predicate<ItemStack> CLOTH = s -> s.is(ItemTags.WOOL) || s.is(Items.LEATHER) || s.is(Items.STRING)
        || s.is(Items.LEATHER_HELMET) || s.is(Items.LEATHER_CHESTPLATE) || s.is(Items.LEATHER_LEGGINGS) || s.is(Items.LEATHER_BOOTS);
    private static final Predicate<ItemStack> FORGED = s -> s.has(DataComponents.MAX_DAMAGE) && !s.is(Items.FISHING_ROD) && !s.is(Items.SHEARS)
        && !s.is(Items.FLINT_AND_STEEL);
    static final Predicate<ItemStack> ARMS = s -> s.is(ItemTags.SWORDS) || s.is(Items.BOW) || s.is(Items.CROSSBOW) || s.is(Items.TRIDENT)
        || s.is(Items.SHIELD) || s.is(Items.MACE) || s.is(ItemTags.AXES) && s.is(Items.IRON_AXE);

    /** How an industry is doing now. */
    public static Perf perf(ServerLevel level, UUID village, Industry ind) {
        List<VillageFolkEntity> hs = hands(village, ind);
        int pct = pay(village, ind);
        int bill = 0, base = 0, moodSum = 0, out = 0;
        for (VillageFolkEntity f : hs) {
            int w = JobWorth.atLeadersRate(village, Wealth.wage(f));
            if (townPaid(village, f)) { base += w; bill += IndustryMath.pay(w, pct); }
            moodSum += f.persona().mood();
            Integer snap = SNAP.get(f.getUUID());
            if (snap != null) out += Math.max(0, f.deedsTotal() - snap);
        }
        int morale = hs.isEmpty() ? 0 : moodSum / hs.size();
        boolean wanted = wanted(village, ind) || !hs.isEmpty();
        Villages.Village v = Villages.get(village);
        int head = Math.max(1, Villages.headcount(village));
        double ratio;
        String stores;
        double[] hv = handsVsShape(village, ind, hs.size());
        double handsRatio = hv[1] <= 0.25 ? (hs.isEmpty() ? 1.0 : 1.5) : hs.size() / hv[1];
        String handsWords = hs.size() + " of " + Math.max(1, (int) Math.round(hv[1])) + " hands wanted";
        switch (ind) {
            case FARMING -> {
                int food = v == null ? 0 : Villages.stock(level, v.centre(), Villages.Task.FOOD, Villages.storesRadius(village));
                int want = Math.max(24, Villages.larderForBirth(village));
                ratio = food / (double) want;
                stores = food + " food in the stores, " + want + " wanted";
            }
            case FISHING -> {
                int n = Market.stock(level, village, FISH);
                int want = 8 + head / 2;
                ratio = n / (double) want;
                stores = n + " fish and kelp, " + want + " wanted";
            }
            case FORESTRY -> {
                int n = v == null ? 0 : Villages.stock(level, v.centre(), Villages.Task.LOGS, Villages.storesRadius(village));
                int want = 64 + 4 * head;
                ratio = n / (double) want;
                stores = n + " timber, " + want + " wanted";
            }
            case MINING -> {
                int stone = v == null ? 0 : Villages.stock(level, v.centre(), Villages.Task.STONE, Villages.storesRadius(village));
                int coal = v == null ? 0 : Villages.stock(level, v.centre(), Villages.Task.COAL, Villages.storesRadius(village));
                int iron = v == null ? 0 : Villages.stock(level, v.centre(), Villages.Task.IRON, Villages.storesRadius(village));
                int ws = 96 + 4 * head, wc = 16 + head, wi = 8 + head / 2;
                boolean late = Villages.ageOf(village).ordinal() >= Villages.Age.STONE.ordinal();
                ratio = late ? (Math.min(2.5, stone / (double) ws) + Math.min(2.5, coal / (double) wc) + Math.min(2.5, iron / (double) wi)) / 3.0
                    : stone / (double) ws;
                stores = stone + " stone" + (late ? ", " + coal + " coal, " + iron + " iron" : "") + " (" + ws + (late ? "/" + wc + "/" + wi : "") + " wanted)";
            }
            case SMITHING -> {
                int n = Market.stock(level, village, FORGED);
                int want = 4 + head / 3;
                ratio = n / (double) want;
                stores = n + " tools and arms, " + want + " wanted";
            }
            case HUNTING -> {
                int n = Market.stock(level, village, MEAT);
                int want = 8 + head / 3;
                ratio = n / (double) want;
                stores = n + " meat, hides and feathers, " + want + " wanted";
            }
            case KITCHENS -> {
                int n = Market.stock(level, village, COOKED);
                int want = 6 + head;
                ratio = n / (double) want;
                stores = n + " cooked and brewed, " + want + " wanted";
            }
            case CLOTH -> {
                int n = Market.stock(level, village, CLOTH);
                int want = 12 + head / 2;
                ratio = n / (double) want;
                stores = n + " wool, leather and cloth, " + want + " wanted";
            }
            case TRADE -> {
                int coins = Ledger.coins(village), bills = Math.max(1, Market.wageBill(village));
                ratio = coins / (5.0 * bills);
                stores = coins + " coins in the treasury, " + (coins / bills) + " days' wages";
            }
            case WATCH -> {
                ratio = handsRatio;
                if (Raids.underAlarm(village)) ratio *= 0.6;
                stores = handsWords + ", " + Market.stock(level, village, ARMS) + " arms in the stores";
            }
            default -> {
                ratio = handsRatio;
                stores = handsWords;
            }
        }
        // A trade with hardly anybody at it is short of hands, whatever its stores.
        if (wanted && hv[1] >= 1 && hs.size() < hv[1] * 0.5) ratio = Math.min(ratio, handsRatio);
        IndustryMath.Supply supply = IndustryMath.supply(ratio, wanted);
        long day = level.getDayTime() / 24000L;
        Map<String, String> st = state(village, ind);
        boolean strike = num(st.get("strike"), -10) == day;
        int pace = hs.isEmpty() ? 0 : IndustryMath.workPercent(pct, strike) + paceOfMood(morale);
        int last = OUTPUT.getOrDefault(village + "/" + ind.name(), -1);
        return new Perf(ind, hs.size(), pct, bill, bill - base, morale, ratio, supply, stores, last >= 0 && out == 0 ? last : out,
            pace, strike, num(st.get("grumble"), 0), IndustryMath.wasted(bill, pct, supply));
    }

    /** What spirits do to the pace (VillageFolkEntity.moodWorkPercent, as a town's average). */
    static int paceOfMood(int m) {
        return m >= 80 ? 8 : m >= 65 ? 4 : m < 30 ? -10 : m < 45 ? -4 : 0;
    }

    /** Every industry the town has hands at or wants. */
    public static List<Perf> all(ServerLevel level, UUID village) {
        List<Perf> out = new ArrayList<>();
        for (Industry i : Industry.values()) {
            Perf p = perf(level, village, i);
            if (p.workers() > 0 || p.supply() != IndustryMath.Supply.IDLE) out.add(p);
        }
        return out;
    }

    // ------------------------------------------------------------------ setting the pay

    /** Who leads: the player, or the folk (by its uuid), and its name; null if nobody. */
    @Nullable
    static UUID leaderOf(UUID village) {
        UUID p = PlayerLeader.leaderId(village);
        return p != null ? p : Villages.elder(village);
    }

    /**
     * The pay of an industry set, by the leader (a player, or a folk by its own sums). Its hands feel it and say so, the
     * others say what they make of it, the leader's standing moves, and the town's mind weighs it. What is said.
     */
    public static String set(ServerLevel level, Villages.Village v, Industry ind, int to, String by, boolean player) {
        UUID id = v.id();
        int was = pay(id, ind), now = IndustryMath.clampPay(to);
        if (now == was) return "!" + ind.label + " is paid " + was + " in the hundred already.";
        long day = level.getDayTime() / 24000L;
        int fitBefore = MindPolicy.score(level, id);
        Perf before = perf(level, id, ind);
        putPay(id, ind, now);
        int delta = now - was;
        Map<String, String> st = state(id, ind);
        st.put("chg", Long.toString(day));
        st.put("delta", Integer.toString(delta));
        if (delta > 0) st.remove("grumble");
        state(id, ind, st);
        List<VillageFolkEntity> hs = hands(id, ind);
        UUID leader = leaderOf(id);
        String leaderName = player ? by : Villages.elderName(id);
        String title = Government.title(id);
        int said = 0;
        for (VillageFolkEntity f : hs) {
            FELT.put(f.getUUID(), new long[]{ day, delta });
            if (leader != null && !leader.equals(f.getUUID())) {
                int feel = Math.max(-6, Math.min(5, delta / 4));
                if (feel == 0) feel = Integer.signum(delta);
                if (player) f.persona().feelFor(leader, leaderName, feel);
                else f.life().feel(leader, leaderName, feel);
            }
            f.refreshMood();
            if (said < 2 && !f.isSleeping()) {
                FolkTalk.speak(f, MindLines.pay(level.getRandom(), delta > 0 ? MindLines.Kind.WAGE_UP : MindLines.Kind.WAGE_DOWN, ind.hands, title, ""));
                level.sendParticles(delta > 0 ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.ANGRY_VILLAGER, f.getX(), f.getY() + 2.1, f.getZ(), 4, 0.3, 0.2, 0.3, 0.02);
                said++;
            }
        }
        // The rest of the town: a rise for one is a grievance for another; a rise for a glut is coin thrown away.
        if (delta > 0) {
            int others = 0;
            for (VillageFolkEntity f : Elections.voters(id)) {
                if (others >= 1 || f.isSleeping() || ind.covers(f.stationTask())) continue;
                if (level.getRandom().nextInt(3) != 0) continue;
                Industry mine = of(f.stationTask());
                boolean glut = before.supply() == IndustryMath.Supply.PLENTY;
                if (glut) FolkTalk.speak(f, MindLines.pay(level.getRandom(), MindLines.Kind.WAGE_WASTE, ind.hands, title, goodsWord(ind)));
                else if (mine != null && pay(id, mine) < now) FolkTalk.speak(f, MindLines.pay(level.getRandom(), MindLines.Kind.WAGE_ENVY, ind.hands, title, ind.word()));
                else continue;
                others++;
            }
        }
        String line = (player ? capital(title) + " " + by : by) + (delta > 0 ? " raised " : " cut ") + possessive(ind.hands) + " pay to " + now + " in the hundred";
        Villages.tell(id, day, line);
        NEWS.add(line);
        // The leader's standing: the hands' share of the town, and the town's mind.
        if (player) {
            int total = Math.max(1, Elections.voters(id).size());
            double share = hs.size() / (double) total;
            int base = (int) Math.round(delta / 10.0 * (1.5 + 6 * share) * (delta < 0 && before.supply().wanting() ? 1.5 : 1.0));
            int fitAfter = MindPolicy.score(level, id);
            int mind = Math.max(-8, Math.min(8, fitAfter - fitBefore));
            PlayerLeader.approval(id, PlayerLeader.approval(id) + base + mind);
            TownMind.reactToPolicy(level, id, fitBefore, fitAfter, ind.word() + (delta > 0 ? " paid more" : " paid less"));
            Influence.stir(id, leader);
        }
        String verdict = delta > 0 ? (before.supply() == IndustryMath.Supply.PLENTY ? " The stores are full of what they make: much of that coin buys nothing."
            : before.supply().wanting() ? " The town is short of what they make: it should draw hands." : "")
            : before.supply().wanting() ? " The town is short of what they make. Expect grumbling." : "";
        return ind.label + ": pay " + was + " to " + now + " in the hundred, about " + Math.abs(perf(level, id, ind).bill() - before.bill())
            + " coins a day " + (delta > 0 ? "more" : "less") + " from the treasury." + verdict;
    }

    static String goodsWord(Industry ind) {
        return switch (ind) {
            case FARMING -> "food";
            case FISHING -> "fish";
            case FORESTRY -> "timber";
            case MINING -> "stone and ore";
            case SMITHING -> "tools";
            case HUNTING -> "meat and hides";
            case KITCHENS -> "bread and ale";
            case CLOTH -> "wool";
            case TRADE -> "coin";
            case WATCH -> "guards";
            default -> "goods";
        };
    }

    /** The chapel's stipend or the school's purse set: nought, two or four a day. */
    public static String stipend(ServerLevel level, Villages.Village v, Stipend s, int n, String by, boolean player) {
        UUID id = v.id();
        int was = stipend(id, s), now = Math.max(0, Math.min(4, n));
        if (was == now) return "!It's " + (now == 0 ? "not paid" : now + " a day") + " already.";
        if (now > 0 && !Villages.hasBuilt(id, s.building)) return "!There's no " + s.building + " to pay yet: it has to be built first.";
        int fitBefore = MindPolicy.score(level, id);
        putStipend(id, s, now);
        long day = level.getDayTime() / 24000L;
        String line = (player ? capital(Government.title(id)) + " " + by : by) + (now > was ? " paid " : " cut ") + "the " + s.building
            + (now > 0 ? (s == Stipend.CHAPEL ? "'s stipend to " : "'s purse to ") + now + " coins a day" : "'s " + (s == Stipend.CHAPEL ? "stipend" : "purse"));
        Villages.tell(id, day, line);
        int said = 0;
        for (VillageFolkEntity f : Elections.voters(id)) {
            if (said >= 1 || f.isSleeping() || level.getRandom().nextInt(2) != 0) continue;
            FolkTalk.speak(f, MindLines.say(level.getRandom(), now > was ? (s == Stipend.CHAPEL ? MindLines.Kind.STIPEND_CHAPEL : MindLines.Kind.STIPEND_SCHOOL)
                : MindLines.Kind.STIPEND_CUT, by, Government.title(id), Villages.name(id), ""));
            said++;
        }
        if (player) {
            int fitAfter = MindPolicy.score(level, id);
            int mind = Math.max(-8, Math.min(8, fitAfter - fitBefore));
            PlayerLeader.approval(id, PlayerLeader.approval(id) + mind);
            TownMind.reactToPolicy(level, id, fitBefore, fitAfter, s.label.toLowerCase(Locale.ROOT).replace("the ", "the ") + (now > was ? " paid" : " cut"));
        }
        return s.label + ": " + (now == 0 ? "no longer paid" : now + " coins a day from the treasury") + ".";
    }

    // ------------------------------------------------------------------ for the leader's job (Duties, Troubles)

    /** What the industries' pay adds to (or takes off) a day's wage bill at the going rate (Duties' budget). */
    public static int extraBill(UUID village) {
        Map<Industry, Integer> pays = pays(village);
        boolean any = false;
        for (int p : pays.values()) if (p != IndustryMath.USUAL) { any = true; break; }
        if (!any) return 0;
        int extra = 0;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby()) continue;
            Industry ind = of(f.stationTask());
            if (ind == null || pays.get(ind) == IndustryMath.USUAL || !townPaid(village, f)) continue;
            int w = JobWorth.atLeadersRate(village, Wealth.wage(f));
            extra += IndustryMath.pay(w, pays.get(ind)) - w;
        }
        return extra;
    }

    /** The worst-paid industry with hands at it, under its going rate (96 or less), or null (Troubles: a cause of a strike). */
    @Nullable
    public static Industry underpaid(UUID village) {
        Industry worst = null;
        int lo = IndustryMath.USUAL - 4;
        for (Map.Entry<Industry, Integer> e : pays(village).entrySet()) {
            if (e.getValue() >= lo || hands(village, e.getKey()).size() < 2) continue;
            lo = e.getValue();
            worst = e.getKey();
        }
        return worst;
    }

    /** Of the trades that could walk out, the one of the worst-paid industry with the most hands (Troubles.strike), or null. */
    @Nullable
    public static StationTask strikeTrade(UUID village, Map<StationTask, List<VillageFolkEntity>> by) {
        Industry low = underpaid(village);
        if (low == null) return null;
        StationTask best = null;
        for (Map.Entry<StationTask, List<VillageFolkEntity>> e : by.entrySet()) {
            if (!low.covers(e.getKey()) || e.getValue().size() < 2) continue;
            if (best == null || e.getValue().size() > by.get(best).size()) best = e.getKey();
        }
        return best;
    }

    /** A strike settled (Troubles: the demand met, or halfway): the striking trade's industry back to its going rate at least. */
    public static void settle(ServerLevel level, Villages.Village v, String trade) {
        StationTask t;
        try { t = StationTask.valueOf(trade); } catch (IllegalArgumentException e) { return; }
        Industry ind = of(t);
        if (ind == null || pay(v.id(), ind) >= IndustryMath.USUAL) return;
        putPay(v.id(), ind, IndustryMath.USUAL);
        Map<String, String> st = state(v.id(), ind);
        st.remove("grumble");
        st.remove("strike");
        state(v.id(), ind, st);
        Villages.tell(v.id(), level.getDayTime() / 24000L, capital(possessive(ind.hands)) + " pay went back to the going rate, to end the strike");
    }

    // ------------------------------------------------------------------ the morning

    /**
     * Once a morning (TownMind.morning): the output counted, the stipends paid, the hands drawn to better-paid trades, the
     * grumbling and the strikes, and a folk leader's look at the pay.
     */
    static void morning(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        // Yesterday's work, counted, and the count started again.
        for (Industry ind : Industry.values()) {
            int out = 0;
            for (VillageFolkEntity f : hands(id, ind)) {
                Integer snap = SNAP.get(f.getUUID());
                if (snap != null) out += Math.max(0, f.deedsTotal() - snap);
                SNAP.put(f.getUUID(), f.deedsTotal());
            }
            OUTPUT.put(id + "/" + ind.name(), out);
        }
        if (SNAP.size() > 20000) SNAP.clear();
        if (!EconomyEra.market(id)) return;                                 // [eras] no wages, no stipends, nothing to grumble at the pay over
        payStipends(level, v, day);
        boolean set = false;
        for (Industry ind : Industry.values()) if (pay(id, ind) != IndustryMath.USUAL) { set = true; break; }
        if (set) {
            List<Perf> all = all(level, id);
            unrest(level, v, all, day);
            draw(level, v, all, day);
        }
        if (PlayerLeader.leaderId(id) == null && !Identity.neutral() && TownMindConfig.aiWages()) aiPay(level, v, day);
    }

    /** The stipends out of the treasury, to the chaplain and the teacher. */
    static void payStipends(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        for (Stipend s : Stipend.values()) {
            int n = stipend(id, s);
            if (n <= 0) continue;
            VillageFolkEntity to = s == Stipend.CHAPEL ? Church.chaplain(id) : School.teacher(level, id, false);
            if (to == null || Ledger.coins(id) < n) continue;
            Ledger.takeCoins(id, n);
            to.earn(n);
            Ledger.note(id, "mind.stipend.paid." + s.name(), Long.toString(day));
        }
    }

    /** A trade cut, and short, or low: it grumbles; cut hard and left so, it downs tools for a day. Back at the old pay, it goes back. */
    static void unrest(ServerLevel level, Villages.Village v, List<Perf> all, long day) {
        UUID id = v.id();
        String title = Government.title(id);
        for (Perf p : all) {
            Map<String, String> st = state(id, p.ind());
            int grumbled = num(st.get("grumble"), 0);
            int struck = num(st.get("strike"), -10);
            if (struck == day - 1 && p.pct() > 85) {
                for (VillageFolkEntity f : hands(id, p.ind())) { FolkTalk.speak(f, MindLines.pay(level.getRandom(), MindLines.Kind.STRIKE_END, p.ind().hands, title, "")); break; }
            }
            if (IndustryMath.strikes(p.pct(), p.morale(), p.supply(), grumbled) && struck != day && struck != day - 1
                    && MayorDuty.up() && PlayerLeader.leaderId(id) != null) {
                // The leader's job is running: the strike is one of its troubles, the hands at the hall with their demand.
                if (Troubles.of(id, Troubles.Kind.STRIKE) == null && Troubles.trigger(level, v, Troubles.Kind.STRIKE, day, true)) {
                    st.put("grumble", "0");
                    NEWS.add("strike:" + p.ind().name());
                }
            } else if (IndustryMath.strikes(p.pct(), p.morale(), p.supply(), grumbled) && struck != day && struck != day - 1) {
                st.put("strike", Long.toString(day));
                Villages.tell(id, day, capital(p.ind().hands) + " downed tools over their pay");
                NEWS.add("strike:" + p.ind().name());
                int said = 0;
                for (VillageFolkEntity f : hands(id, p.ind())) {
                    if (said++ >= 2) break;
                    FolkTalk.speak(f, MindLines.pay(level.getRandom(), MindLines.Kind.STRIKE_START, p.ind().hands, title, ""));
                    f.refreshMood();
                }
                if (PlayerLeader.leaderId(id) != null) PlayerLeader.approval(id, PlayerLeader.approval(id) - 4);
                Market.assemblyNews(id, capital(p.ind().hands) + " are out on strike over their pay.");
            } else if (IndustryMath.grumbles(p.pct(), p.morale(), p.supply())) {
                st.put("grumble", Integer.toString(grumbled + 1));
                Villages.tellTogether(id, day, capital(p.ind().hands), "grumbled at their pay", "grumbled at their pay");
                NEWS.add("grumble:" + p.ind().name());
                for (VillageFolkEntity f : hands(id, p.ind())) {
                    if (f.isSleeping()) continue;
                    FolkTalk.speak(f, MindLines.pay(level.getRandom(), MindLines.Kind.GRUMBLE, p.ind().hands, title, ""));
                    UUID leader = leaderOf(id);
                    if (leader != null && PlayerLeader.leaderId(id) != null) f.persona().feelFor(leader, PlayerLeader.leaderName(id), -1);
                    break;
                }
                if (PlayerLeader.leaderId(id) != null && (p.supply().wanting() || grumbled >= 1)) PlayerLeader.approval(id, PlayerLeader.approval(id) - 1);
            } else if (grumbled > 0) {
                st.remove("grumble");
            }
            state(id, p.ind(), st);
        }
    }

    /** One hand a morning drawn to a better-paid trade that is short, out of one with enough. */
    static void draw(ServerLevel level, Villages.Village v, List<Perf> all, long day) {
        UUID id = v.id();
        int moves = TownMindConfig.moversADay();
        for (int n = 0; n < moves; n++) {
            Perf to = null;
            for (Perf p : all) {
                if (!p.supply().wanting() || !wanted(id, p.ind())) continue;
                if (to == null || p.pct() > to.pct() || p.pct() == to.pct() && p.ratio() < to.ratio()) to = p;
            }
            if (to == null) return;
            VillageFolkEntity best = null;
            StationTask into = null;
            for (Perf from : all) {
                if (from.ind() == to.ind() || !IndustryMath.drawn(from.pct(), from.supply(), to.pct(), to.supply()) || from.workers() <= 1) continue;
                for (VillageFolkEntity f : hands(id, from.ind())) {
                    if (f.isElder() || LabourMarket.APPOINTED.contains(f.stationTask()) || !townPaid(id, f) || Enterprise.keepsTrade(f)) continue;
                    StationTask t = tradeFor(id, to.ind(), f);
                    if (t == null) continue;
                    if (best == null || f.tradeLevel(t) > best.tradeLevel(into)) { best = f; into = t; }
                }
            }
            if (best == null) return;
            StationTask was = best.stationTask();
            boolean moved = best.takeUpTrade(into);
            if (!moved && (into == StationTask.GUARD || into == StationTask.HAUL || into == StationTask.STORE)) { best.setJob(into); moved = true; }
            if (!moved) return;
            String trade = into.title.toLowerCase(Locale.ROOT);
            Villages.tell(id, day, best.displayNameCap() + " left " + was.label + " for " + into.label + ", for the better pay");
            best.persona().remember(day, "I left " + was.label + " for " + into.label + ": the pay was better", 3);
            FolkTalk.speak(best, MindLines.pay(level.getRandom(), MindLines.Kind.MOVED, "", Government.title(id), into.label));
            NEWS.add(best.displayNameCap() + ": " + was.name() + ">" + into.name());
            best.refreshMood();
            all = all(level, id);
        }
    }

    /** The trade of an industry this folk would take up: the one it knows best that the town wants. */
    @Nullable
    static StationTask tradeFor(UUID village, Industry ind, VillageFolkEntity f) {
        StationTask best = null;
        for (StationTask t : ind.trades) {
            if (!Villages.wants(village, t) || !Villages.craftReady(village, t) || LabourMarket.APPOINTED.contains(t) && t != StationTask.GUARD) continue;
            if (Villages.share(village, t) >= 0) continue;
            if (best == null || f.tradeLevel(t) > f.tradeLevel(best)) best = t;
        }
        return best;
    }

    /** A folk leader's look at the pay, an industry a morning: the most pressing first. */
    static void aiPay(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        if (Villages.elder(id) == null) return;
        int bill = Math.max(1, Market.wageBill(id));
        int days = Ledger.coins(id) / bill;
        Policy.Stance stance = Policy.of(id);
        int generous = stance == null ? 0 : stance.wage();
        Perf pick = null;
        int pickTo = 0, urgency = -1;
        for (Perf p : all(level, id)) {
            if (p.workers() == 0 && !p.supply().wanting()) continue;
            int to = IndustryMath.aiTarget(p.pct(), p.supply(), days, TownMind.industryLean(id, p.ind()), generous);
            if (to == p.pct()) continue;
            double lean = TownMind.industryLean(id, p.ind());
            int u = (p.supply() == IndustryMath.Supply.SHORT ? 30 : p.supply() == IndustryMath.Supply.PLENTY ? 20 : p.supply().wanting() ? 20 : 10)
                + (int) Math.round(8 * Math.abs(lean)) + Math.min(5, p.workers());   // the trades the town's mind cares for, and the big ones, first
            if (u > urgency) { urgency = u; pick = p; pickTo = to; }
        }
        if (pick != null) set(level, v, pick.ind(), pickTo, capital(Government.title(id)) + " " + Villages.elderName(id), false);
        // The stipends a folk leader pays: a devout town's chapel, a learned town's school, while the treasury can stand it.
        if (days >= 6) {
            if (TownMind.lean(id, Ethos.Axis.FAITH) >= Ethos.POLE && Villages.hasBuilt(id, "chapel") && stipend(id, Stipend.CHAPEL) == 0) {
                stipend(level, v, Stipend.CHAPEL, 2, capital(Government.title(id)) + " " + Villages.elderName(id), false);
            }
            if (TownMind.lean(id, Ethos.Axis.LEARNING) >= Ethos.POLE && Villages.hasBuilt(id, "school") && stipend(id, Stipend.SCHOOL) == 0) {
                stipend(level, v, Stipend.SCHOOL, 2, capital(Government.title(id)) + " " + Villages.elderName(id), false);
            }
        } else if (days < 2) {
            for (Stipend s : Stipend.values()) if (stipend(id, s) > 0) stipend(level, v, s, 0, capital(Government.title(id)) + " " + Villages.elderName(id), false);
        }
    }

    // ------------------------------------------------------------------ the page

    @Override
    public LifePage build(ServerPlayer p, PlayerLife.Ctx c) {
        ServerLevel level = p.serverLevel();
        Villages.Village v = PlayerLife.here(p);
        UUID led = PlayerLeader.townLedBy(p.getUUID());
        if (led != null && Villages.get(led) != null) v = Villages.get(led);
        if (v == null) {
            LifePage page = new LifePage("industry", "Wages by trade", "No town near: walk into one", p.registryAccess());
            page.text("Each town pays its trades as its leader sees fit. Walk into one and come back here.", 4);
            return page;
        }
        UUID id = v.id();
        boolean mine = PlayerLeader.leads(id, p.getUUID());
        String title = Government.title(id);
        int coins = Ledger.coins(id), bill = 0, extra = 0;
        List<Perf> all = all(level, id);
        for (Perf x : all) { bill += x.bill(); extra += x.extra(); }
        LifePage page = new LifePage("industry", "Wages by trade · " + Villages.name(id), (mine ? "Your town" : capital(title) + " " + leaderWord(id))
            + " · treasury " + coins + " · pay about " + bill + " a day" + (extra != 0 ? " (" + MannersMath.signed(extra) + " on the going rate)" : ""),
            p.registryAccess());
        TownHall.hint(p, page, "mind.industry", "Set each trade's pay against how it's doing. A rise lifts its hands' spirits and pace and draws "
            + "hands from trades with enough; a cut sinks both, and a trade cut while it's short grumbles, then downs tools. Paying over the odds for "
            + "a glut is coin thrown away. The town's mind has its say too: a martial town wants its watch paid.");
        if (!mine) page.text(PlayerLeader.leaderId(id) == null ? "The " + title + " sets the pay here. You can see how each trade does."
            : "Only the " + title + " sets the pay. You can see how each trade does.", 4);
        page.heading("The trades");
        long day = level.getDayTime() / 24000L;
        for (Perf x : all) {
            String right = x.bill() > 0 ? x.bill() + "c/day" : "";
            String sub = capital(x.supply().word) + ": " + x.stores() + ". Morale " + (x.workers() == 0 ? "-" : x.morale())
                + ", work since dawn " + x.output() + ", pace " + MannersMath.signed(x.pace()) + "%.";
            LifePage.Row row = page.row(new ItemStack(x.ind().icon), x.ind().label + " · " + x.workers() + (x.workers() == 1 ? " hand" : " hands")
                + " · pay " + x.pct(), sub, right);
            if (mine) {
                row.button("-" + IndustryMath.STEP, "pay", LifePage.args("ind", x.ind().name(), "d", -IndustryMath.STEP), x.pct() > IndustryMath.LEAST, "As low as it goes")
                    .button("+" + IndustryMath.STEP, "pay", LifePage.args("ind", x.ind().name(), "d", IndustryMath.STEP), x.pct() < IndustryMath.MOST, "As high as it goes");
                if (x.pct() != IndustryMath.USUAL) row.button("Going rate", "pay", LifePage.args("ind", x.ind().name(), "to", IndustryMath.USUAL));
            }
            page.bar("Stores against need", Math.min(1.0, x.ratio() / 2.0), String.format(Locale.ROOT, "%.0f%%", x.ratio() * 100));
            if (x.strike()) page.text(capital(x.ind().hands) + " are out on strike today over their pay.", 3);
            else if (x.grumbled() > 0) page.text(capital(x.ind().hands) + " have grumbled at their pay " + x.grumbled() + (x.grumbled() == 1 ? " morning" : " mornings")
                + (x.pct() <= 85 && x.supply().wanting() ? ". Leave it and they'll down tools." : "."), 2);
            if (x.wasted() > 0) page.text("About " + x.wasted() + " coins a day go on " + x.ind().hands + " for " + goodsWord(x.ind())
                + " the town is drowning in.", 2);
            if (onStrike(id, x.ind(), day) && !x.strike()) page.text("Strike today.", 3);
        }
        page.heading("What the treasury pays for");
        for (Stipend s : Stipend.values()) {
            int n = stipend(id, s);
            boolean built = Villages.hasBuilt(id, s.building);
            LifePage.Row row = page.row(new ItemStack(s.icon), s.label + (n > 0 ? ": " + n + " a day" : ": not paid"),
                built ? (s == Stipend.CHAPEL ? "Paid to the chaplain each morning." : "Paid to the teacher each morning: books, slates and a fire.")
                    : "No " + s.building + " yet.", n > 0 ? n + "c/day" : "");
            if (mine) {
                row.button("None", "stipend", LifePage.args("s", s.name(), "n", 0), n != 0, "Not paid now")
                    .button("2 a day", "stipend", LifePage.args("s", s.name(), "n", 2), built && n != 2, built ? "Paid so now" : "Build it first")
                    .button("4 a day", "stipend", LifePage.args("s", s.name(), "n", 4), built && n != 4, built ? "Paid so now" : "Build it first");
            }
        }
        List<MindPolicy.Factor> pay = new ArrayList<>();
        for (MindPolicy.Factor f : MindPolicy.of(level, id).factors()) if (f.pay()) pay.add(f);
        if (!pay.isEmpty()) {
            page.heading("How the pay sits with " + Villages.name(id));
            for (MindPolicy.Factor f : pay) page.row(new ItemStack(f.points() >= 0 ? Items.LIME_DYE : Items.RED_DYE), capital(f.why()), "", MannersMath.signed(f.points()));
        }
        page.buttons().button("The town's mind", "open", LifePage.args("p", "mind"))
            .button(mine ? "Mayor's desk" : "Your influence", "open", LifePage.args("p", mine ? "desk" : "influence"));
        return page;
    }

    static String leaderWord(UUID village) {
        String n = Villages.elderName(village);
        return n == null || n.isEmpty() ? "(none)" : n;
    }

    @Nullable
    @Override
    public String act(ServerPlayer p, PlayerLife.Ctx c, String action, CompoundTag args) {
        switch (action) {
            case "hint" -> { Belonging.dismissHint(p.getUUID(), args.getString("id")); return ""; }
            case "open" -> { PlayerLife.open(p, args.getString("p"), null); return "#open:"; }
            default -> { }
        }
        UUID id = PlayerLeader.townLedBy(p.getUUID());
        Villages.Village v = id == null ? null : Villages.get(id);
        if (v == null) return "!Only a town's leader sets its pay.";
        ServerLevel level = p.serverLevel();
        return switch (action) {
            case "pay" -> {
                Industry ind;
                try { ind = Industry.valueOf(args.getString("ind")); } catch (IllegalArgumentException e) { yield "!No such trade."; }
                int to = args.contains("to") ? MayorDesk.num(args, "to") : pay(id, ind) + MayorDesk.num(args, "d");
                yield set(level, v, ind, to, p.getName().getString(), true);
            }
            case "stipend" -> {
                Stipend s;
                try { s = Stipend.valueOf(args.getString("s")); } catch (IllegalArgumentException e) { yield "!No such stipend."; }
                yield stipend(level, v, s, MayorDesk.num(args, "n"), p.getName().getString(), true);
            }
            default -> null;
        };
    }

    /** "the miners'", "the watch's". */
    static String possessive(String s) {
        return s.endsWith("s") ? s + "'" : s + "'s";
    }

    static String capital(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ tests

    public static List<String> newsForTests() {
        return new ArrayList<>(NEWS);
    }

    public static void morningForTests(ServerLevel level, Villages.Village v, long day) {
        morning(level, v, day);
    }

    public static String setForTests(ServerLevel level, Villages.Village v, Industry ind, int to, Player by) {
        return set(level, v, ind, to, by.getName().getString(), PlayerLeader.leads(v.id(), by.getUUID()));
    }

    public static void snapForTests(VillageFolkEntity f) {
        SNAP.put(f.getUUID(), f.deedsTotal());
    }
}
