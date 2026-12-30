package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.entity.siege.SiegeApi;
import com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity;
import com.jrpetty.mcassistant.village.BattleModel;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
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
 * [warcommand] The commander's orders: what an army (or one company of it) is told to do in the field, before a wall and in
 * the enemy's country, and whether it does it.
 *
 * <p><b>Battle.</b> Attack their army (the line goes at them wherever they stand), hold the line (it stands and lets them
 * come), advance (in step), charge (at a run, from further out), fall back (giving ground, facing them), flank left or right
 * (the reserve and the riders sent round that side, early), go for their archers (the line picks the bows out first),
 * guard the engines, guard the camp, retreat and regroup (an orderly retreat off the field, at the rally point if one is
 * set, before the line breaks of itself), pursue (a long chase after a broken enemy, retreating or running) or let them
 * flee (no chase at all), and scout ahead (a company sent to look the enemy over: how it draws up, and so what beats it).
 * The battle's conductor (Battles) reads the army's order on every beat; a company given an order of its own carries it out
 * itself (its duty), and its Captain leaves it be.
 *
 * <p><b>The formation</b> may be changed before the battle and in it (BattleModel.Formation: each with what it is good for
 * and what beats it), the shout and the horn going down the line.
 *
 * <p><b>Siege.</b> Man the engines (every thrower laid on a chosen stretch of wall, or the gate, and firing at will), bring
 * down the wall (the engines on it, the sappers' mine moved under it, a company to cover them at its foot), storm the
 * breach (every company up whatever way in there is: a breach, the tower's bridge, a ladder), scale the walls (more
 * ladders, seven sticks each out of the stores, at the chosen stretch, and up them as soon as they stand), blockade (no
 * assault: the town is starved out, its caravans cut, while the besiegers' own pay and bread run), dig in (a ditch and a
 * bank round the camp, the companies standing to in it).
 *
 * <p><b>Raid and sack.</b> Raid the countryside (Plunder.country, once a day), raid the town (its stores, once a day, through a
 * way in), sack it (its stores, treasury and houses: Plunder, Ruins), put its folk to the sword (the soldiers turn on the
 * townsfolk: never a child, never a player), or spare them and give quarter. The last three are the commander's
 * <b>conduct</b>, and stand for the taking of the town too. Each is real, and each has its price (WarCrimes): infamy, every
 * town the colder, the coalition, the harsher peace, the town's own folk ashamed and its soldiers disheartened; mercy the
 * other way. Presented as the town's chronicles would put it.
 *
 * <p><b>Obedience.</b> A company does what it is told by its spirit and its discipline: its morale, a sergeant at its head,
 * its veterans, whether it has been paid. Shaken, it will not charge or storm; low, it will not sack; and putting townsfolk
 * to the sword wants a company in high spirits and hard hearts (the kind-hearted among it make it harder still), and even
 * then the softest of them may desert over it. A refusal says which company and why.
 *
 * <p><b>The enemy.</b> A town no player commands has its Captain choose the same orders by its character and its town's
 * temper (a prickly town sacks, a kindly one spares, a reckless Captain charges, a cautious one holds, a cunning one goes
 * round the flank; before a wall: the engines on the wall if it has them, a blockade when the town's bread is short, the
 * storm when there is a way in, foraging when its own bread runs low), and pays the same costs (WarChest).
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class WarOrders {

    private WarOrders() {}

    public enum Group { BATTLE, SIEGE, RAID }

    /** An order: its group, its words, what it does, how dangerous and how abhorrent it is to carry out, and whether it wants a stretch of wall. */
    public enum Order {
        ATTACK(Group.BATTLE, "Attack their army", "the line goes at their field army wherever it stands", 1, 0, false, "Forward! At them!"),
        HOLD(Group.BATTLE, "Hold the line", "stand where it is and let them come on", 0, 0, false, "Hold! Nobody moves!"),
        ADVANCE(Group.BATTLE, "Advance", "come on at a steady walk, in step", 1, 0, false, "Advance! In step!"),
        CHARGE(Group.BATTLE, "Charge", "come on at a run from further out: shock, but ragged", 2, 0, false, "Charge!"),
        FALL_BACK(Group.BATTLE, "Fall back", "give ground facing them, a step at a time", 0, 0, false, "Fall back! Face them!"),
        FLANK_LEFT(Group.BATTLE, "Flank left", "the reserve and the riders round their left, early", 2, 0, false, "Reserve, round their left!"),
        FLANK_RIGHT(Group.BATTLE, "Flank right", "the reserve and the riders round their right, early", 2, 0, false, "Reserve, round their right!"),
        FOCUS_ARCHERS(Group.BATTLE, "Go for their archers", "the line picks out their bows first", 2, 0, false, "Get at their bowmen!"),
        GUARD_ENGINES(Group.BATTLE, "Guard the engines", "stand by our engines and see off anybody who comes at them", 1, 0, false, "To the engines! Guard them!"),
        GUARD_CAMP(Group.BATTLE, "Guard the camp", "stand to in the camp", 0, 0, false, "Back to the camp! Stand to!"),
        REGROUP(Group.BATTLE, "Retreat and regroup", "an orderly retreat off the field, to the rally point, before the line breaks of itself", 0, 0, false, "Fall back to the rally point! In order!"),
        PURSUE(Group.BATTLE, "Pursue", "chase a broken enemy hard, retreating or running", 1, 0, false, "After them! Don't let them form again!"),
        LET_FLEE(Group.BATTLE, "Let them flee", "no chase: the field is enough", 0, 0, false, "Let them go! Back to the banner!"),
        SCOUT(Group.BATTLE, "Scout ahead", "a company out to look the enemy over: how it draws up, and so what beats it", 1, 0, false, "Out you go. Eyes open, come back alive."),
        BOMBARD(Group.SIEGE, "Man the engines", "every thrower laid on the chosen stretch of wall and firing at will", 1, 0, true, "Engines! Lay on the wall — loose at will!"),
        DESTROY_WALLS(Group.SIEGE, "Bring down the wall", "the engines on it, the sappers' mine under it, a company to cover them", 2, 0, true, "Sappers, under the wall! Engines, keep their heads down!"),
        STORM(Group.SIEGE, "Storm the breach", "every company up whatever way in there is", 3, 0, false, "Into the breach! Now!"),
        ESCALADE(Group.SIEGE, "Scale the walls", "more ladders at the chosen stretch, and up them as soon as they stand", 3, 0, true, "Ladders up! Over the wall!"),
        BLOCKADE(Group.SIEGE, "Blockade", "no assault: starve them out and cut their caravans, while our own pay and bread run", 0, 0, false, "Nobody in, nobody out. We wait."),
        DIG_IN(Group.SIEGE, "Dig in", "a ditch and a bank round the camp, the companies standing to in it", 0, 0, false, "Spades out! Ditch and bank!"),
        RAID_COUNTRY(Group.RAID, "Raid the countryside", "strip their fields and drive off their beasts: bread for us, hunger for them", 1, 0, false, "Out to the farms. Take what's ripe and the beasts with it."),
        RAID_TOWN(Group.RAID, "Raid the town", "in through the way in, and out with what the stores hold", 2, 1, false, "Into their stores — and out again quick!"),
        SACK(Group.RAID, "Sack the town", "its stores, its treasury and its houses: rich, and remembered", 2, 2, false, "The town is ours. Take what you can carry."),
        KILL_CIVILIANS(Group.RAID, "Put the townsfolk to the sword", "the soldiers turn on folk who cannot fight back: the worst thing an army does", 1, 3, false, "No quarter. None."),
        SPARE(Group.RAID, "Spare the townsfolk", "quarter given; the townsfolk let be, whatever happens to the town", 0, 0, false, "Nobody touches the townsfolk. Nobody.");

        public final Group group;
        public final String words, does, shout;
        public final int danger, abhorrent;
        public final boolean section;

        Order(Group group, String words, String does, int danger, int abhorrent, boolean section, String shout) {
            this.group = group;
            this.words = words;
            this.does = does;
            this.danger = danger;
            this.abhorrent = abhorrent;
            this.section = section;
            this.shout = shout;
        }

        /** An order of conduct: it stands for the taking of the town too. */
        public boolean conduct() { return this == SACK || this == KILL_CIVILIANS || this == SPARE; }
    }

    /** A stretch of the wall before the camp, by the gate. */
    public enum Section {
        GATE("the gate", 0), LEFT("the wall left of the gate", 9), FAR_LEFT("the far left of the wall", 18), RIGHT("the wall right of the gate", -9),
        FAR_RIGHT("the far right of the wall", -18);

        public final String words;
        public final int along;
        Section(String words, int along) { this.words = words; this.along = along; }
    }

    /** How the army is to treat the townsfolk: as its Captain sees fit, spared, sacked, put to the sword. */
    public enum Conduct { CAPTAIN, SPARE, SACK, SLAUGHTER }

    /** What an army has been told. */
    public static final class Command {
        Order battle = Order.ATTACK;
        @Nullable Order siege;
        Conduct conduct = Conduct.CAPTAIN;
        Section section = Section.GATE;
        @Nullable BlockPos rally, camp;
        final Map<String, Order> duty = new LinkedHashMap<>();
        final Map<String, Section> dutySection = new LinkedHashMap<>();
        final Set<String> refused = new HashSet<>();
        String by = "the Captain";
        boolean player;
        long raidedCountry = -100, raidedTown = -100, slaughtered = -100, planned = -100;
        boolean dugIn;

        public Order battle() { return battle; }
        @Nullable public Order siege() { return siege; }
        public Conduct conduct() { return conduct; }
        public Section section() { return section; }
        @Nullable public BlockPos rally() { return rally; }
        public Map<String, Order> duty() { return duty; }
        public Set<String> refused() { return refused; }
        public String by() { return by; }
        public boolean dugIn() { return dugIn; }
    }

    private static final Map<UUID, Command> COMMANDS = new ConcurrentHashMap<>();
    /** Townsfolk who were struck and cowered: let be from then on. */
    private static final Set<UUID> SPARED = ConcurrentHashMap.newKeySet();

    public static void resetForTests() {
        COMMANDS.clear();
        SPARED.clear();
    }

    public static Command of(UUID town) {
        return COMMANDS.computeIfAbsent(town, WarOrders::load);
    }

    /** The army's battle order (ATTACK if it has none). */
    public static Order battle(@Nullable UUID town) {
        if (town == null) return Order.ATTACK;
        Command c = COMMANDS.get(town);
        return c == null ? Order.ATTACK : c.battle;
    }

    /** The campaign over: the army's orders forgotten (the next muster starts afresh). */
    static void forget(UUID town) {
        COMMANDS.remove(town);
        Ledger.forget(town, "war.cmd");
    }

    // ------------------------------------------------------------------ giving an order

    /** What an order came to: who obeyed, who refused and why, and its words. */
    public record Given(boolean done, List<String> obeyed, List<String> refused, String words) {}

    /** The army in the field for this town, and its campaign. */
    @Nullable
    static Armies.Army army(UUID town) {
        Campaigns.Campaign c = Campaigns.ofTown(town);
        return c == null ? null : c.armies[c.a.equals(town) ? 0 : 1];
    }

    static int sideOf(Campaigns.Campaign c, UUID town) {
        return c.a.equals(town) ? 0 : 1;
    }

    /**
     * An order given to the town's army ({@code company} null: all of it) by {@code by} (a player's name, or "the Captain"):
     * checked, put to each company's obedience, and carried out by those that obey. {@code section}: the stretch of wall;
     * {@code at}: a place (a rally point, the camp).
     */
    public static Given give(ServerLevel level, UUID town, Order o, @Nullable String company, @Nullable Section section, @Nullable BlockPos at, String by, boolean player) {
        Campaigns.Campaign c = Campaigns.ofTown(town);
        Armies.Army a = army(town);
        if (c == null || a == null) return new Given(false, List.of(), List.of(), "No army in the field.");
        String why = unfit(level, c, sideOf(c, town), o);
        if (why != null) return new Given(false, List.of(), List.of(), why);
        Command cmd = of(town);
        List<Companies.Company> cos = new ArrayList<>();
        for (Companies.Company co : Companies.of(town)) if (company == null || company.isEmpty() || co.id.equals(company)) cos.add(co);
        if (company != null && !company.isEmpty() && cos.isEmpty()) return new Given(false, List.of(), List.of(), "No company " + company + " in the field.");
        List<String> obeyed = new ArrayList<>(), refused = new ArrayList<>();
        List<Companies.Company> doing = new ArrayList<>();
        for (Companies.Company co : cos) {
            String no = refuses(level, co, o, a);
            if (no == null) { obeyed.add(co.name()); doing.add(co); cmd.refused.remove(co.id); }
            else { refused.add(co.name() + " (" + no + ")"); cmd.refused.add(co.id); }
        }
        // An army with no companies (on paper, or drawn up before they are told off) obeys by its own spirit.
        boolean whole = cos.isEmpty();
        if (whole && (o.abhorrent >= 2 && a.morale < 55 || o.danger >= 3 && a.morale < 25)) {
            return new Given(false, List.of(), List.of(Villages.name(town) + "'s army (" + (o.abhorrent >= 2 ? "will not do it" : "too shaken") + ")"),
                Villages.name(town) + "'s army refuses: " + (o.abhorrent >= 2 ? "its spirit is too low for that" : "it is too shaken") + ".");
        }
        if (!whole && doing.isEmpty()) {
            String w = "Refused: " + String.join("; ", refused) + ".";
            WarCommand.note(town, "refused", w);
            deserters(level, a, cos, o);
            return new Given(false, obeyed, refused, w);
        }
        cmd.by = by;
        cmd.player = cmd.player || player;
        if (section != null) cmd.section = section;
        boolean armyWide = company == null || company.isEmpty();
        if (o.group == Group.BATTLE && armyWide) {
            cmd.battle = o;
            a.tactic = tacticFor(o, a.tactic);
            // The army's order over every company's own: back under the battle's line and its Captain.
            for (Companies.Company co : doing) {
                cmd.duty.remove(co.id);
                cmd.dutySection.remove(co.id);
                if (co.orderedBy.startsWith("duty:")) { co.orderedBy = ""; co.commanded = false; }
            }
        }
        if (o == Order.REGROUP && at != null) cmd.rally = at;                    // the rally point, the whole army's or one company's
        if (o.group == Group.SIEGE && armyWide) cmd.siege = o;
        if (o.conduct()) cmd.conduct = o == Order.SPARE ? Conduct.SPARE : o == Order.SACK ? Conduct.SACK : Conduct.SLAUGHTER;
        if (o == Order.GUARD_CAMP && at != null) cmd.camp = at;
        if (!armyWide || o.group != Group.BATTLE) {
            for (Companies.Company co : doing) {
                cmd.duty.put(co.id, o);
                if (section != null) cmd.dutySection.put(co.id, section);
            }
        }
        String done = carryOut(level, c, sideOf(c, town), o, doing, cmd, at);
        shout(level, a, o, doing);
        save(town, cmd);
        String w = (armyWide ? Villages.name(town) + "'s army" : obeyed.get(0)) + ": " + o.words.toLowerCase(Locale.ROOT)
            + (o.section ? " (" + cmd.section.words + ")" : "") + (done.isEmpty() ? "" : ". " + done)
            + (refused.isEmpty() ? "" : ". Refused: " + String.join("; ", refused));
        WarCommand.note(town, "order", by + ": " + o.words.toLowerCase(Locale.ROOT) + (refused.isEmpty() ? "" : " (" + refused.size() + " refused)"));
        if (o.abhorrent > 0) deserters(level, a, doing, o);
        return new Given(true, obeyed, refused, w.endsWith(".") ? w : w + ".");
    }

    /** Why this army cannot be given that order where it stands (null: it can). */
    @Nullable
    public static String unfit(ServerLevel level, Campaigns.Campaign c, int i, Order o) {
        boolean besieging = i == 0 && (c.stage == Campaigns.Stage.SIEGE_CAMP || c.stage == Campaigns.Stage.ASSAULT || c.stage == Campaigns.Stage.SIEGE_MARCH);
        SiegeWorks.Siege s = SiegeWorks.of(c.armies[i].town);
        boolean inside = s != null && (!SiegeWorks.climbs(s).isEmpty() || SiegeWorks.ramGaveGate(c.armies[i].town));
        switch (o.group) {
            case SIEGE -> {
                if (!besieging) return "That is a siege order: the army must be before the enemy's wall.";
                if (o == Order.BOMBARD && (s == null || s.engines.isEmpty())) return "No engines in the field: the town had none built for this war.";
                if (o == Order.STORM && (s == null || SiegeWorks.climbs(s).isEmpty()) && !SiegeWorks.ramGaveGate(c.armies[i].town))
                    return "No way in yet: no breach, no ladder up, no tower at the wall.";
            }
            case RAID -> {
                boolean country = besieging || c.won == i && c.stage == Campaigns.Stage.AFTER;
                if (o == Order.SPARE) return null;
                if (!country) return "The army must be in the enemy's country for that: before its wall, or with the field won.";
                if ((o == Order.RAID_TOWN || o == Order.SACK || o == Order.KILL_CIVILIANS) && !inside && c.stage != Campaigns.Stage.ASSAULT)
                    return "There is no way into the town yet: a breach, a ladder up or the gate down first. (It stands as the army's conduct when the town is taken.)";
            }
            default -> {
                if ((o == Order.GUARD_ENGINES) && (s == null || s.engines.isEmpty())) return "No engines of ours in the field to guard.";
            }
        }
        return null;
    }

    /** A paper battle's tactic for the order (the model fights on paper by its tactic). */
    static BattleModel.Tactic tacticFor(Order o, BattleModel.Tactic was) {
        return switch (o) {
            case HOLD, GUARD_CAMP, GUARD_ENGINES -> BattleModel.Tactic.SHIELD_WALL;
            case FLANK_LEFT, FLANK_RIGHT -> was == BattleModel.Tactic.CAVALRY ? was : BattleModel.Tactic.HIDDEN_RESERVE;
            case FALL_BACK -> BattleModel.Tactic.FEIGNED_RETREAT;
            case ATTACK, ADVANCE, CHARGE, FOCUS_ARCHERS -> was.holds() || was == BattleModel.Tactic.FEIGNED_RETREAT ? BattleModel.Tactic.STRAIGHT : was;
            default -> was;
        };
    }

    // ------------------------------------------------------------------ obedience

    /** Why this company will not do it (null: it will). */
    @Nullable
    public static String refuses(ServerLevel level, Companies.Company co, Order o, Armies.Army a) {
        if (co.spirit == Companies.Spirit.ROUTED) return "running, and hears nothing";
        int discipline = discipline(level, co, a);
        if (o.danger >= 2 && co.morale < 25 - discipline / 4) return "too shaken to go forward";
        if (o.danger >= 3 && co.morale < 35 - discipline / 4) return "will not go up the wall in this state";
        if (o.abhorrent > 0) {
            int hearts = hearts(level, co);
            int need = 30 + 12 * o.abhorrent + Math.max(0, hearts - 10) * 2 - discipline / 2;
            if (co.morale < need) return o.abhorrent >= 3 ? "its men will not turn on townsfolk" : o.abhorrent == 2 ? "its men will not sack a town in this spirit" : "will not loot";
        }
        return null;
    }

    /** A company's discipline (about 0 to 40): a sergeant at its head, its veterans, its pay. */
    static int discipline(ServerLevel level, Companies.Company co, Armies.Army a) {
        int n = co.leader != null ? 12 : 0, vets = 0, men = 0, owed = 0;
        for (UUID m : co.men) {
            Armies.Fighter f = Armies.fighter(m);
            if (f == null) continue;
            men++;
            if (f.veteran) vets++;
            if (WarChest.owedDays(a.town, f.id) > 0) owed++;
        }
        if (men > 0) n += 20 * vets / men - 15 * owed / men;
        if (Ethos.lean(a.town, Ethos.Axis.RANK) < -Ethos.POLE) n += 6;                // a hierarchical town drills obedience
        return Math.max(0, Math.min(40, n));
    }

    /** The company's softest hearts: its men's conscience, on the average (10 if none of them can be seen). */
    static int hearts(ServerLevel level, Companies.Company co) {
        int n = 0, sum = 0;
        for (UUID m : co.men) if (level.getEntity(m) instanceof VillageFolkEntity e) { sum += WarCrimes.conscience(e); n++; }
        return n == 0 ? 10 : sum / n;
    }

    /** An abhorrent order: the softest-hearted of those told it walk away over it, one in four of them. */
    static void deserters(ServerLevel level, Armies.Army a, List<Companies.Company> cos, Order o) {
        if (o.abhorrent < 2) return;
        long day = level.getDayTime() / 24000L;
        Random rng = new Random(Campaigns.seed(a.town, day) + o.ordinal());
        List<Armies.Fighter> gone = new ArrayList<>();
        for (Companies.Company co : cos) {
            for (UUID m : co.men) {
                Armies.Fighter f = Armies.fighter(m);
                if (f == null || f.down() || f.rank == Armies.Rank.CAPTAIN || !(level.getEntity(m) instanceof VillageFolkEntity e)) continue;
                if (WarCrimes.conscience(e) >= 16 && rng.nextInt(4) == 0) gone.add(f);
            }
        }
        for (Armies.Fighter f : gone) Armies.dismiss(level, a, f, "walked away rather than " + o.words.toLowerCase(Locale.ROOT));
        if (!gone.isEmpty()) {
            String who = gone.size() == 1 ? gone.get(0).name : gone.size() + " soldiers";
            Villages.tell(a.town, day, who + " threw down their arms and walked home rather than " + o.words.toLowerCase(Locale.ROOT));
            WarCommand.note(a.town, "desert", who + " walked away over the order");
        }
    }

    // ------------------------------------------------------------------ carrying it out

    static String carryOut(ServerLevel level, Campaigns.Campaign c, int i, Order o, List<Companies.Company> doing, Command cmd, @Nullable BlockPos at) {
        Armies.Army a = c.armies[i];
        long day = level.getDayTime() / 24000L;
        switch (o) {
            case BOMBARD -> { return bombard(level, c, i, cmd.section); }
            case DESTROY_WALLS -> { return destroyWalls(level, c, i, cmd.section, doing); }
            case STORM -> { return storm(level, c, i, doing); }
            case ESCALADE -> { return escalade(level, c, i, cmd.section, doing); }
            case BLOCKADE -> {
                for (Companies.Company co : doing) if (co.kind.melee()) Companies.order(level, co, Companies.Order.HOLD, null, null, "duty:" + cmd.by);
                return "The army settles down to starve them out: " + String.format(Locale.ROOT, "%.1f", Blockades.foodDays(level, c.b)) + " days of bread in the town by our reckoning.";
            }
            case DIG_IN -> {
                if (!cmd.dugIn) a.morale = Math.min(100, a.morale + 6);
                cmd.dugIn = true;
                for (Companies.Company co : doing) Companies.order(level, co, Companies.Order.HOLD, null, null, "duty:" + cmd.by);
                return "A ditch and a bank thrown up round the camp.";
            }
            case RAID_COUNTRY -> {
                if (cmd.raidedCountry == day) return "The countryside was raided today already.";
                cmd.raidedCountry = day;
                Plunder.Haul h = Plunder.country(level, c, i);
                return h.words().isEmpty() ? "Nothing to take." : capital(h.words()) + ".";
            }
            case RAID_TOWN -> {
                if (cmd.raidedTown == day) return "The town was raided today already.";
                cmd.raidedTown = day;
                return capital(Plunder.town(level, c, i, Plunder.RAID_SHARE).words()) + ".";
            }
            case SACK -> {
                if (cmd.raidedTown == day) return "Sacked already.";
                cmd.raidedTown = day;
                Plunder.Haul h = Plunder.town(level, c, i, Plunder.SACK_SHARE);
                int coin = Plunder.sackCoin(level, a.town, c.town(1 - i).id());
                WarCrimes.atrocity(level, a.town, a.enemy, WarCrimes.Kind.SACK, h.goods() / 8 + coin / 20, "");
                return capital(h.words()) + (coin > 0 ? ", " + coin + " coin out of its treasury and houses" : "") + ".";
            }
            case KILL_CIVILIANS -> {
                int n = slaughter(level, a, doing);
                if (cmd.slaughtered != day) {
                    cmd.slaughtered = day;
                    WarCrimes.atrocity(level, a.town, a.enemy, WarCrimes.Kind.SLAUGHTER, n, "");
                }
                return n > 0 ? "The soldiers turned on the townsfolk." : "There are no townsfolk within reach; the order stands.";
            }
            case SPARE -> {
                for (Companies.Company co : Companies.of(a.town)) for (UUID m : co.men) {
                    Armies.Fighter f = Armies.fighter(m);
                    if (f != null && f.order == Armies.Order.ENGAGE && f.foe != null && Armies.fighter(f.foe) == null) { f.order = Armies.Order.PLACE; f.foe = null; }
                }
                return "Quarter is given: the townsfolk are let be.";
            }
            case GUARD_ENGINES -> {
                SiegeWorks.Siege s = SiegeWorks.of(a.town);
                List<SiegeEngineEntity> es = s == null ? List.of() : SiegeWorks.engines(level, s);
                if (es.isEmpty()) return "";
                for (int k = 0; k < doing.size(); k++) {
                    SiegeEngineEntity e = es.get(k % es.size());
                    Companies.order(level, doing.get(k), Companies.Order.MOVE, BlockPos.containing(e.getX() + 3, e.getY(), e.getZ()), null, "duty:" + cmd.by);
                }
                return "";
            }
            case GUARD_CAMP -> {
                BlockPos camp = cmd.camp != null ? cmd.camp : campOf(c, i);
                if (camp != null) for (Companies.Company co : doing) Companies.order(level, co, Companies.Order.MOVE, camp, null, "duty:" + cmd.by);
                return "";
            }
            case SCOUT -> {
                for (Companies.Company co : doing) {
                    Companies.Company foe = Companies.nearestEnemy(co);
                    Villages.Village them = Villages.get(a.enemy);
                    BlockPos to = foe != null ? BlockPos.containing(foe.x, 0, foe.z) : them == null ? null : them.centre();
                    if (to != null) Companies.order(level, co, Companies.Order.MOVE, to, null, "duty:" + cmd.by);
                }
                return "";
            }
            default -> {
                for (Companies.Company co : doing) if (cmd.duty.get(co.id) == o) duty(level, c, i, co, o, cmd);
                return "";
            }
        }
    }

    /** The camp army i pitched (its head, where its road ended). */
    @Nullable
    static BlockPos campOf(Campaigns.Campaign c, int i) {
        Battlefields.Camp camp = c.camps[i];
        if (camp != null && camp.fire != null) return camp.fire;
        return c.ways.get(i).isEmpty() ? null : c.ways.get(i).get(c.ways.get(i).size() - 1);
    }

    /** The mark on a stretch of the wall before the siege: its outer face where it stands, else the reckoning by the gate. */
    @Nullable
    public static BlockPos mark(ServerLevel level, Campaigns.Campaign c, int i, Section sec) {
        SiegeWorks.Siege s = SiegeWorks.of(c.armies[i].town);
        BlockPos gate = s != null && s.gate != null ? s.gate : c.gate;
        Direction out = s != null ? s.gateOut : c.gateOut;
        if (gate == null) return null;
        Direction along = out.getClockWise();
        BlockPos from = gate.relative(out, 24).relative(along, sec.along), toward = gate.relative(along, sec.along).relative(out.getOpposite(), 6);
        SiegeWorks.Face f = SiegeWorks.findFace(level, from, toward);
        if (f != null) return new BlockPos(f.column().getX(), (f.ground() + f.top()) / 2, f.column().getZ());
        return gate.relative(along, sec.along).above(2);
    }

    /** Every thrower laid on the stretch, firing at will; the engineers to their engines. */
    static String bombard(ServerLevel level, Campaigns.Campaign c, int i, Section sec) {
        Armies.Army a = c.armies[i];
        SiegeWorks.Siege s = SiegeWorks.of(a.town);
        BlockPos m = mark(level, c, i, sec);
        if (s == null || m == null) return "No wall to lay on.";
        Vec3 at = Vec3.atCenterOf(m);
        int laid = 0;
        for (SiegeEngineEntity e : SiegeWorks.engines(level, s)) {
            if (e.kind() == com.jrpetty.mcassistant.village.SiegeSpec.Engine.RAM) continue;
            if (!SiegeApi.aim(e, at)) {
                Vec3 stand = SiegeApi.hauling(e) ? null : SiegeApi.standFor(e, at);
                if (stand != null) SiegeApi.haul(e, stand);
            }
            SiegeApi.target(e, at);
            SiegeApi.fireAtWill(e);
            laid++;
        }
        for (Companies.Company co : Companies.of(a.town)) {
            if (co.kind == Companies.Kind.ENGINEERS) Companies.order(level, co, Companies.Order.FIRE_AT, m, null, "duty:" + of(a.town).by);
        }
        String why = SiegeApi.whyNotStrike(level, m, a.town, null);
        return laid == 0 ? "No thrower to lay (the rams go to the gate)." : laid + (laid == 1 ? " engine" : " engines") + " laid on " + sec.words
            + (why == null ? "" : " (the shot will break nothing there: " + why + ")");
    }

    /** The engines on the stretch, the mine moved under it (if the sappers have not begun), a company to cover them at its foot. */
    static String destroyWalls(ServerLevel level, Campaigns.Campaign c, int i, Section sec, List<Companies.Company> doing) {
        Armies.Army a = c.armies[i];
        SiegeWorks.Siege s = SiegeWorks.of(a.town);
        BlockPos m = mark(level, c, i, sec);
        if (s == null || m == null) return "No wall to bring down.";
        String words = s.engines.isEmpty() ? "" : bombard(level, c, i, sec) + "; ";
        String mine = "";
        if (WarSafety.whyNot(a.enemy) == null) {
            Direction out = s.gateOut, along = out.getClockWise();
            BlockPos gate = s.gate != null ? s.gate : m;
            SiegeWorks.Face f = SiegeWorks.findFace(level, gate.relative(out, 24).relative(along, sec.along), gate.relative(along, sec.along).relative(out.getOpposite(), 6));
            if (f != null && (s.mine == null || s.mine.dug == 0 && !s.mine.fired)) {
                s.mine = new SiegeWorks.Mine(f);
                mine = "the sappers begin a mine under " + sec.words;
            } else if (s.mine != null && !s.mine.fired) mine = "the sappers' mine is " + s.mine.dug + " blocks in";
        } else mine = "no mine: " + WarSafety.whyNot(a.enemy);
        for (Companies.Company co : Companies.of(a.town)) {
            if (co.kind == Companies.Kind.ENGINEERS && !s.engines.isEmpty() && s.mine != null && !s.mine.fired) {
                Companies.order(level, co, Companies.Order.DEPLOY, null, null, "duty:" + of(a.town).by);
            }
        }
        Direction out = s.gateOut;
        BlockPos cover = m.relative(out, 6);
        for (Companies.Company co : doing) {
            if (!co.kind.melee() || co.kind == Companies.Kind.CAVALRY) continue;
            Companies.order(level, co, Companies.Order.MOVE, cover, null, "duty:" + of(a.town).by);
            break;
        }
        return words + mine;
    }

    /** Up every way in: each company that will go, up the works. */
    static String storm(ServerLevel level, Campaigns.Campaign c, int i, List<Companies.Company> doing) {
        Armies.Army a = c.armies[i];
        SiegeWorks.Siege s = SiegeWorks.of(a.town);
        int sent = 0;
        if (s != null && !SiegeWorks.climbs(s).isEmpty()) {
            for (Companies.Company co : doing) {
                if (!co.kind.melee() || co.kind == Companies.Kind.CAVALRY) continue;
                int n = SiegeWorks.assault(level, s, co);
                if (n > 0) { sent += n; co.orderedBy = "duty:" + of(a.town).by; }
            }
        }
        if (c.stage == Campaigns.Stage.SIEGE_CAMP) c.nextAt = level.getGameTime();     // the assault at the gate now, not at the Captain's hour
        WarCommand.note(c.b, "assault", "the enemy is storming the wall");
        return sent > 0 ? sent + " men up the works" : "the assault goes in at the gate";
    }

    /** More ladders at the stretch (seven sticks each out of the stores, two at most), the engineers to carry them. */
    static String escalade(ServerLevel level, Campaigns.Campaign c, int i, Section sec, List<Companies.Company> doing) {
        Armies.Army a = c.armies[i];
        SiegeWorks.Siege s = SiegeWorks.of(a.town);
        Villages.Village home = Villages.get(a.town);
        if (s == null || home == null) return "No wall to scale.";
        Direction out = s.gateOut, along = out.getClockWise();
        BlockPos gate = s.gate != null ? s.gate : c.gate;
        if (gate == null) return "No wall to scale.";
        int made = 0;
        for (int k = 0; k < 2 && s.ladders.size() < 4; k++) {
            int off = sec.along + (k == 0 ? -2 : 2);
            SiegeWorks.Face f = SiegeWorks.findFace(level, gate.relative(out, 24).relative(along, off), gate.relative(along, off).relative(out.getOpposite(), 6));
            if (f == null) continue;
            boolean sticks = a.use(Items.STICK, 7) || TownWork.take(level, home, x -> x.is(Items.STICK), 7);
            if (!sticks) break;
            s.ladders.add(new SiegeWorks.Ladder(f));
            made++;
        }
        for (Companies.Company co : Companies.of(a.town)) if (co.kind == Companies.Kind.ENGINEERS) Companies.order(level, co, Companies.Order.DEPLOY, null, null, "duty:" + of(a.town).by);
        return made == 0 ? "No sticks for ladders (seven a ladder), or no wall there to set them against." : made + (made == 1 ? " ladder" : " ladders")
            + " made and carried up to " + sec.words + "; the assault goes up them as they stand";
    }

    /** Each obeying company's men at the nearest townsfolk within reach (never a child, a player or a fighter). How many folk are in reach. */
    static int slaughter(ServerLevel level, Armies.Army a, List<Companies.Company> cos) {
        Set<UUID> marks = new HashSet<>();
        for (Companies.Company co : cos) {
            co.commanded = false;
            co.orderedBy = "duty:" + of(a.town).by;
            for (UUID m : co.men) {
                Armies.Fighter f = Armies.fighter(m);
                if (f == null || f.down() || !(level.getEntity(m) instanceof VillageFolkEntity e)) continue;
                VillageFolkEntity best = null;
                double bd = 48 * 48;
                for (VillageFolkEntity t : level.getEntitiesOfClass(VillageFolkEntity.class, new AABB(e.blockPosition()).inflate(48, 16, 48), x -> civilian(x, a.enemy))) {
                    double d = t.distanceToSqr(e);
                    if (d < bd) { bd = d; best = t; }
                }
                if (best == null) continue;
                f.order = Armies.Order.ENGAGE;
                f.foe = best.getUUID();
                f.speed = 1.2;
                marks.add(best.getUUID());
            }
        }
        return marks.size();
    }

    /** Townsfolk of that town who are fair game under a slaughter order: grown, not under arms, not already struck and cowering. */
    static boolean civilian(VillageFolkEntity x, UUID town) {
        return x.isAlive() && !x.isBaby() && town.equals(x.ownerId()) && !Armies.inLine(x) && !SPARED.contains(x.getUUID()) && !x.isShowcase();
    }

    /** [Armies.fair] May a blow from this town's army land on this townsfolk (its army is under a slaughter order against its town)? */
    static boolean slaughterOn(@Nullable UUID town, Entity victim) {
        return town != null && !COMMANDS.isEmpty() && slaughterOn(army(town), victim);
    }

    static boolean slaughterOn(@Nullable Armies.Army a, Entity victim) {
        if (a == null || !(victim instanceof VillageFolkEntity f)) return false;
        Command cmd = COMMANDS.get(a.town);
        return cmd != null && cmd.conduct == Conduct.SLAUGHTER && civilian(f, a.enemy);
    }

    /** A townsfolk struck down to its last hearts: most cower and are let be; some are not so lucky (the config's deaths, a third at least). */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onDamage(LivingDamageEvent.Pre e) {
        if (COMMANDS.isEmpty() || !(e.getEntity() instanceof VillageFolkEntity f) || f.level().isClientSide || Armies.inLine(f)) return;
        Entity by = e.getSource().getEntity();
        Armies.Fighter x = by == null ? null : Armies.fighter(by.getUUID());
        if (x == null || x.army == null || !slaughterOn(x.army, f)) return;
        if (f.getHealth() - e.getNewDamage() > Armies.YIELD_HEALTH) return;
        if (f.getRandom().nextInt(100) < Math.max(33, Campaigns.deathPercent())) {
            Contentment.loss(f.ownerId(), f.level().getDayTime() / 24000L);
            return;                                                                  // struck down
        }
        e.setNewDamage(Math.max(0.0F, f.getHealth() - Armies.YIELD_HEALTH));
        SPARED.add(f.getUUID());
        f.setPose(Pose.CROUCHING);
        x.order = Armies.Order.PLACE;
        x.foe = null;
    }

    // ------------------------------------------------------------------ a company's duty

    /** A company's own order, carried out on the Captain's look (every two seconds). */
    static void duty(ServerLevel level, Campaigns.Campaign c, int i, Companies.Company co, Order o, Command cmd) {
        if (co.spirit == Companies.Spirit.ROUTED) return;
        String by = "duty:" + cmd.by;
        Companies.Company foe = Companies.nearestEnemy(co);
        double d = foe == null ? Double.MAX_VALUE : Math.hypot(foe.x - co.x, foe.z - co.z);
        switch (o) {
            case HOLD -> { if (co.order != Companies.Order.HOLD) Companies.order(level, co, Companies.Order.HOLD, null, null, by); }
            case ATTACK, ADVANCE -> {
                if (foe == null) return;
                if (d > 12 && co.order != Companies.Order.MOVE) {
                    double ux = (foe.x - co.x) / d, uz = (foe.z - co.z) / d;
                    Companies.order(level, co, Companies.Order.MOVE, BlockPos.containing(foe.x - ux * 8, 0, foe.z - uz * 8), null, by);
                } else if (d <= 12 && co.order != Companies.Order.CHARGE) Companies.order(level, co, Companies.Order.CHARGE, null, foe.id, by);
            }
            case CHARGE -> { if (foe != null && co.order != Companies.Order.CHARGE) Companies.order(level, co, Companies.Order.CHARGE, null, foe.id, by); }
            case FALL_BACK -> {
                if (co.order != Companies.Order.FALL_BACK) Companies.order(level, co, Companies.Order.FALL_BACK,
                    cmd.rally != null ? cmd.rally : BlockPos.containing(co.x - co.fx * 12, 0, co.z - co.fz * 12), null, by);
            }
            case REGROUP -> {
                BlockPos to = cmd.rally != null ? cmd.rally : campOf(c, i);
                if (to != null && co.order != Companies.Order.MOVE) Companies.order(level, co, Companies.Order.MOVE, to, null, by);
            }
            case FLANK_LEFT, FLANK_RIGHT -> {
                if (foe == null) return;
                double sign = o == Order.FLANK_RIGHT ? 1 : -1, rx = -foe.fz * sign, rz = foe.fx * sign;
                BlockPos flank = BlockPos.containing(foe.x + rx * 14 - foe.fx * 4, 0, foe.z + rz * 14 - foe.fz * 4);
                double fx = flank.getX() - co.x, fz = flank.getZ() - co.z;
                if (fx * fx + fz * fz > 16 && co.order != Companies.Order.CHARGE) Companies.order(level, co, Companies.Order.MOVE, flank, null, by);
                else if (co.order != Companies.Order.CHARGE) Companies.order(level, co, Companies.Order.CHARGE, null, foe.id, by);
            }
            case FOCUS_ARCHERS -> {
                Companies.Company bows = null;
                double bd = Double.MAX_VALUE;
                for (Companies.Company x : Companies.all()) {
                    if (x.town.equals(co.town) || x.kind != Companies.Kind.ARCHERS || x.spirit == Companies.Spirit.ROUTED || !Wars.atWar(x.town, co.town)) continue;
                    double dd = Math.hypot(x.x - co.x, x.z - co.z);
                    if (dd < bd) { bd = dd; bows = x; }
                }
                Companies.Company t = bows != null ? bows : foe;
                if (t != null && (co.order != Companies.Order.CHARGE || !t.id.equals(co.targetCompany))) {
                    if (co.kind == Companies.Kind.ARCHERS) Companies.order(level, co, Companies.Order.VOLLEY, BlockPos.containing(t.x, Companies.groundY(level, t.x, t.z), t.z), null, by);
                    else Companies.order(level, co, Companies.Order.CHARGE, null, t.id, by);
                }
            }
            case GUARD_ENGINES, GUARD_CAMP -> {
                if (foe != null && d < 14 && co.kind.melee() && co.order != Companies.Order.CHARGE) Companies.order(level, co, Companies.Order.CHARGE, null, foe.id, by);
                else if (co.order == Companies.Order.CHARGE && (foe == null || d > 24)) carryOut(level, c, i, o, List.of(co), cmd, null);
            }
            case SCOUT -> {
                if (foe != null && d < 40 && co.order == Companies.Order.MOVE) {
                    Armies.Army them = Companies.army(foe);
                    if (them != null) {
                        Ledger.note(co.town, "war.formation/" + them.town, them.formation.name());
                        WarCommand.note(co.town, "scouts", co.name() + " saw " + Villages.name(them.town) + "'s army: " + them.size() + " men in " + them.formation.words
                            + ", " + Companies.of(them.town).size() + " companies (beaten by " + them.formation.beatenBy + ")");
                    }
                    BlockPos back = campOf(c, i);
                    Companies.order(level, co, back == null ? Companies.Order.HOLD : Companies.Order.MOVE, back, null, by);
                }
            }
            case STORM -> {
                SiegeWorks.Siege s = SiegeWorks.of(co.town);
                if (s != null && !SiegeWorks.climbs(s).isEmpty() && co.order != Companies.Order.DEPLOY && co.kind.melee() && co.kind != Companies.Kind.CAVALRY) {
                    if (SiegeWorks.assault(level, s, co) > 0) co.orderedBy = by;
                }
            }
            case ESCALADE -> {
                SiegeWorks.Siege s = SiegeWorks.of(co.town);
                if (s != null && co.kind.melee() && co.kind != Companies.Kind.CAVALRY && co.order != Companies.Order.DEPLOY) {
                    boolean up = false;
                    for (SiegeWorks.Ladder l : s.ladders) up |= l.up();
                    if (up && SiegeWorks.assault(level, s, co) > 0) co.orderedBy = by;
                }
            }
            case KILL_CIVILIANS -> {
                Armies.Army a = c.armies[i];
                if (a != null) slaughter(level, a, List.of(co));
            }
            default -> { }
        }
    }

    // ------------------------------------------------------------------ the beat

    /**
     * [WarCommand.captain] The army's orders kept up, every two seconds: each company's duty, the standing siege order, the
     * slaughter (or the quarter); and, for a town no player commands, its Captain's own choice of orders.
     */
    static void beat(ServerLevel level, UUID town, List<Companies.Company> cos) {
        Campaigns.Campaign c = Campaigns.ofTown(town);
        if (c == null) return;
        int i = sideOf(c, town);
        Armies.Army a = c.armies[i];
        if (a == null) return;
        Command cmd = of(town);
        if (!cmd.player) captain(level, c, i, cmd);
        for (Companies.Company co : cos) {
            Order o = cmd.duty.get(co.id);
            if (o != null && !cmd.refused.contains(co.id)) duty(level, c, i, co, o, cmd);
        }
        if (cmd.conduct == Conduct.SLAUGHTER && level.getGameTime() % 200 < 40) {
            // Each company asked again as it comes to it (spirits change): the unwilling stand aside.
            List<Companies.Company> doing = new ArrayList<>();
            for (Companies.Company co : cos) if (!cmd.refused.contains(co.id) && co.kind.melee() && refuses(level, co, Order.KILL_CIVILIANS, a) == null) doing.add(co);
            if (!doing.isEmpty() && unfit(level, c, i, Order.KILL_CIVILIANS) == null) {
                int n = slaughter(level, a, doing);
                long day = level.getDayTime() / 24000L;
                if (n > 0 && cmd.slaughtered != day) {
                    cmd.slaughtered = day;
                    WarCrimes.atrocity(level, a.town, a.enemy, WarCrimes.Kind.SLAUGHTER, n, "");
                }
            }
        }
        if (cmd.siege == Order.STORM && c.stage == Campaigns.Stage.SIEGE_CAMP) {
            SiegeWorks.Siege s = SiegeWorks.of(town);
            if (s != null && !SiegeWorks.climbs(s).isEmpty()) for (Companies.Company co : cos) if (cmd.duty.get(co.id) == null) duty(level, c, i, co, Order.STORM, cmd);
        }
    }

    /**
     * The Captain's own orders, for a town no player commands: its battle order and its conduct at the muster, by its
     * character and its town's temper; before a wall, the siege order by what it has and how the town stands; foraging when
     * its own bread runs short.
     */
    static void captain(ServerLevel level, Campaigns.Campaign c, int i, Command cmd) {
        Armies.Army a = c.armies[i];
        long day = level.getDayTime() / 24000L;
        if (cmd.planned < 0) {
            cmd.planned = day;
            // Its battle orders are its tactics and its companies' ways already (Campaigns.choose, Companies.Style, WarCommand.captain):
            // a reckless Captain charges, a cautious one holds, a cunning one goes round the flank. Here, its conduct.
            Companies.Style style = Companies.styleOf(level, a);
            Envoys.Temper t = Envoys.temper(a.town);
            boolean martial = Ethos.lean(a.town, Ethos.Axis.WAR) > Ethos.POLE;
            WarBooks.Book book = WarBooks.book(a.town, a.enemy);
            boolean vengeful = book != null && book.goal == WarAndPeace.Goal.REVENGE;
            cmd.conduct = conductFor(t, martial, vengeful, style == Companies.Style.RECKLESS);
            cmd.by = "the Captain";
            save(a.town, cmd);
        }
        if (c.stage != Campaigns.Stage.SIEGE_CAMP || i != 0) return;
        SiegeWorks.Siege s = SiegeWorks.of(a.town);
        if (s == null) return;
        // The storm when there is a way in is its own already (WarCommand.siege), and a town with no ram and no works is starved
        // out or let be by the reckoning (Campaigns.assault). Its engines it lays on a stretch of its choosing, if nobody has.
        Order want = null;
        if (!s.engines.isEmpty() && cmd.siege == null) {
            boolean idle = false;                                            // [siege408] a thrower with no mark; a ram has its gate
            for (SiegeEngineEntity e : SiegeWorks.engines(level, s)) if (e.kind() != com.jrpetty.mcassistant.village.SiegeSpec.Engine.RAM && e.target() == null) idle = true;
            if (idle) want = Order.BOMBARD;
        }
        // No engines and no way in, and the town's bread is short: sit down and starve it out rather than throw men at the wall.
        if (want == null && cmd.siege == null && s.engines.isEmpty() && SiegeWorks.climbs(s).isEmpty() && !SiegeWorks.ramGaveGate(a.town)
            && Blockades.foodDays(level, c.b) <= Blockades.TALK_AT + 3) want = Order.BLOCKADE;
        if (want != null && want != cmd.siege && unfit(level, c, i, want) == null) {
            cmd.siege = want;
            cmd.section = Section.values()[Math.floorMod(a.town.hashCode() >> 3, 3) == 0 ? 0 : Math.floorMod(a.town.hashCode() >> 3, 3) == 1 ? 1 : 3];
            List<Companies.Company> all = new ArrayList<>(Companies.of(a.town));
            carryOut(level, c, i, want, all, cmd, null);
            WarCommand.note(a.town, "order", "the Captain: " + want.words.toLowerCase(Locale.ROOT) + (want.section ? " (" + cmd.section.words + ")" : ""));
            save(a.town, cmd);
        }
        // Short of bread before the wall: out to forage the countryside, once a day (a brutal Captain whether or no).
        boolean brutal = cmd.conduct == Conduct.SACK || cmd.conduct == Conduct.SLAUGHTER;
        if (cmd.raidedCountry != day && (WarChest.carried(a) < WarChest.mouths(a) * WarChest.RATIONS || brutal && Envoys.temper(a.town) == Envoys.Temper.PRICKLY)) {
            cmd.raidedCountry = day;
            Plunder.country(level, c, i);
        }
    }

    /**
     * A Captain's conduct by its town's temper: a kindly town spares, a prickly one sacks (and, martial, out for revenge and
     * under a reckless Captain, puts the townsfolk to the sword), a shrewd and martial one sacks; the rest as it sees fit.
     */
    public static Conduct conductFor(Envoys.Temper t, boolean martial, boolean vengeful, boolean reckless) {
        return t.kindly() ? Conduct.SPARE
            : t == Envoys.Temper.PRICKLY && martial && vengeful && reckless ? Conduct.SLAUGHTER
            : t == Envoys.Temper.PRICKLY || t == Envoys.Temper.SHREWD && martial ? Conduct.SACK : Conduct.CAPTAIN;
    }

    // ------------------------------------------------------------------ the formation

    /** The army told to draw up in this shape (before the battle, or in it): its words. */
    public static String formation(ServerLevel level, UUID town, BattleModel.Formation f, String by) {
        Armies.Army a = army(town);
        if (a == null) return "No army in the field.";
        if (a.formation == f) return Villages.name(town) + "'s army is in " + f.words + " already.";
        a.formation = f;
        Ledger.note(town, "war.prefers", f.name());
        Campaigns.Campaign c = Campaigns.ofTown(town);
        Villages.Village v = Villages.get(town);
        BlockPos at = v == null ? BlockPos.ZERO : v.centre();
        Armies.Fighter cap = a.officer(Armies.Rank.CAPTAIN);
        if (cap != null && level.getEntity(cap.id) instanceof VillageFolkEntity e) {
            at = e.blockPosition();
            Armies.shout(e, FolkTalk.pick(e.getRandom(), "Form " + f.words + "!", "On me — " + f.words + "! Move!", capital(f.words) + ", now! Dress your ranks!",
                "Re-form! " + capital(f.words) + "!", "Sergeants! " + capital(f.words) + "!", "Into " + f.words + ", and look sharp!"));
        }
        WarHorn.signal(level, a, at, WarHorn.Signal.FORM);
        echo(level, a, "Form " + f.words + "!");
        WarCommand.note(town, "order", by + ": the army forms " + f.words);
        if (c != null && c.battle != null) c.battle.story.add(Villages.name(town) + " re-formed in " + f.words + ".");
        return Villages.name(town) + "'s army forms " + f.words + ": " + f.why + "; beaten by " + f.beatenBy + ".";
    }

    /** The order shouted down the line: the Captain, then the sergeants, and the horn. */
    static void shout(ServerLevel level, Armies.Army a, Order o, List<Companies.Company> cos) {
        Armies.Fighter cap = a.officer(Armies.Rank.CAPTAIN);
        BlockPos at = null;
        if (cap != null && level.getEntity(cap.id) instanceof VillageFolkEntity e) {
            Armies.shout(e, o.shout);
            at = e.blockPosition();
        }
        echo(level, a, o.shout);
        WarHorn.Signal s = switch (o) {
            case CHARGE, ATTACK, STORM, ESCALADE, FLANK_LEFT, FLANK_RIGHT, FOCUS_ARCHERS -> WarHorn.Signal.CHARGE;
            case FALL_BACK, REGROUP, LET_FLEE -> WarHorn.Signal.RETREAT;
            case HOLD, DIG_IN, GUARD_CAMP, GUARD_ENGINES -> WarHorn.Signal.FORM;
            default -> WarHorn.Signal.BEGIN;
        };
        Villages.Village v = Villages.get(a.town);
        WarHorn.signal(level, a, at != null ? at : v == null ? BlockPos.ZERO : v.centre(), s);
    }

    /** The sergeants take it up, each to its own men. */
    static void echo(ServerLevel level, Armies.Army a, String words) {
        int n = 0;
        for (Armies.Fighter f : a.fighters) {
            if (n >= 3 || f.rank != Armies.Rank.SERGEANT || f.down()) continue;
            if (level.getEntity(f.id) instanceof VillageFolkEntity e) {
                Armies.shout(e, FolkTalk.pick(e.getRandom(), "You heard! " + words, words + " Move!", "Come on, you lot — " + words.toLowerCase(Locale.ROOT),
                    words + " Now!", "Look lively! " + words, words + " Together!"));
                n++;
            }
        }
    }

    // ------------------------------------------------------------------ the battle's reading

    /** [Battles.comesOn] Does the line come on (true), stand (false), or leave it to its tactics (null)? */
    @Nullable
    static Boolean comesOn(UUID town) {
        return switch (battle(town)) {
            case HOLD, GUARD_CAMP, GUARD_ENGINES, FALL_BACK, REGROUP -> false;
            case ADVANCE, CHARGE, FLANK_LEFT, FLANK_RIGHT, FOCUS_ARCHERS -> true;
            default -> null;
        };
    }

    /** [Battles.advance] Its line's step a beat (blocks), by its order and its shape. */
    static double step(UUID town, BattleModel.Formation f) {
        Order o = battle(town);
        boolean slowOrQuick = f == BattleModel.Formation.COLUMN || f == BattleModel.Formation.TESTUDO;
        double s = 0.5 * (o == Order.ATTACK && !slowOrQuick ? 1.0 : BattleModel.pace(f));
        if (o == Order.CHARGE) s *= 2.0;
        if (o == Order.FALL_BACK) s = -0.4;
        return s;
    }

    /** [Battles.clash] Giving ground in the clash. */
    static boolean fallingBack(UUID town) {
        return battle(town) == Order.FALL_BACK;
    }

    /** [Battles] An orderly retreat off the field, ordered. */
    static boolean regroup(UUID town) {
        return battle(town) == Order.REGROUP;
    }

    /** [Battles] Which way the reserve goes round: +1 their right... as the army faces, -1 the other, 0 its own choice. */
    static int flank(UUID town) {
        Order o = battle(town);
        return o == Order.FLANK_RIGHT ? 1 : o == Order.FLANK_LEFT ? -1 : 0;
    }

    /** [Battles.clash] The reserve sent round early. */
    static boolean flankEarly(UUID town) {
        return flank(town) != 0;
    }

    /** [Battles.engage] The line after their archers first. */
    static boolean focusArchers(UUID town) {
        return battle(town) == Order.FOCUS_ARCHERS;
    }

    /** [Battles.pursuit] 1 a hard chase, -1 none, 0 as the Captain sees fit. */
    static int pursuit(UUID town) {
        Order o = battle(town);
        return o == Order.PURSUE ? 1 : o == Order.LET_FLEE ? -1 : 0;
    }

    // ------------------------------------------------------------------ the town taken

    /**
     * [Campaigns.taken] The town's gate taken: what the army does to it by its conduct. Sparing it gives quarter (no sack);
     * a sack goes through the treasury and the houses as well as the stores; the sword is the sword. Whether the stores are
     * to be sacked as of old (Ruins.sack).
     */
    static boolean taken(ServerLevel level, Campaigns.Campaign c) {
        Armies.Army a = c.armies[0];
        if (a == null) return true;
        Command cmd = of(a.town);
        UUID victim = c.b;
        switch (cmd.conduct) {
            case SPARE -> {
                WarCrimes.mercyShown(level, a.town, victim, "took the town and spared it: quarter given, not a house touched");
                return false;
            }
            case SACK -> {
                int coin = Plunder.sackCoin(level, a.town, victim);
                WarCrimes.atrocity(level, a.town, victim, WarCrimes.Kind.SACK, coin / 20, " when the town was taken");
                return true;
            }
            case SLAUGHTER -> {
                int coin = Plunder.sackCoin(level, a.town, victim);
                int struck = massacre(level, c, a, victim);
                WarCrimes.atrocity(level, a.town, victim, WarCrimes.Kind.SLAUGHTER, struck, " when the town was taken");
                if (coin > 0) WarCrimes.addInfamy(a.town, 3);
                return true;
            }
            default -> { return true; }
        }
    }

    /**
     * The sword in a taken town, where nobody is looking (the battle is over and the army goes home): those of the townsfolk in
     * reach of the army's soldiers struck down, one for every three of them on their feet, at most; the rest flee indoors.
     * Where the soldiers are in the world, they go at them themselves. How many were struck.
     */
    static int massacre(ServerLevel level, Campaigns.Campaign c, Armies.Army a, UUID victim) {
        int standing = a.standing();
        List<VillageFolkEntity> folk = new ArrayList<>();
        for (AssistantEntity x : Villages.folkOf(victim)) if (x instanceof VillageFolkEntity f && civilian(f, victim)) folk.add(f);
        int n = Math.min(folk.size() / 2, Math.max(0, standing / 3));
        folk.sort((p, q) -> Integer.compare(p.getUUID().hashCode(), q.getUUID().hashCode()));
        int struck = 0;
        for (int k = 0; k < n; k++) {
            VillageFolkEntity f = folk.get(k);
            if (level.getRandom().nextInt(100) < Math.max(33, Campaigns.deathPercent())) {
                f.hurt(level.damageSources().generic(), f.getHealth() + 20.0F);
                Contentment.loss(victim, level.getDayTime() / 24000L);
            } else {
                f.hurt(level.damageSources().generic(), Math.max(0.0F, f.getHealth() - Armies.YIELD_HEALTH));
                SPARED.add(f.getUUID());
            }
            struck++;
        }
        return struck;
    }

    // ------------------------------------------------------------------ the books

    static void save(UUID town, Command c) {
        StringBuilder s = new StringBuilder();
        s.append(c.battle.name()).append(';').append(c.siege == null ? "" : c.siege.name()).append(';').append(c.conduct.name()).append(';')
            .append(c.section.name()).append(';').append(c.player ? 1 : 0).append(';').append(WarBooks.clean(c.by).replace(";", " ")).append(';');
        List<String> d = new ArrayList<>();
        for (Map.Entry<String, Order> e : c.duty.entrySet()) d.add(e.getKey() + "=" + e.getValue().name());
        s.append(String.join(",", d)).append(';').append(c.rally == null ? "" : Long.toString(c.rally.asLong())).append(';').append(c.dugIn ? 1 : 0)
            .append(';').append(c.planned);
        Ledger.note(town, "war.cmd", s.toString());
    }

    static Command load(UUID town) {
        Command c = new Command();
        String s = Ledger.note(town, "war.cmd");
        if (s == null || s.isEmpty()) return c;
        String[] p = s.split(";", -1);
        try {
            c.battle = Order.valueOf(p[0]);
            c.siege = p[1].isEmpty() ? null : Order.valueOf(p[1]);
            c.conduct = Conduct.valueOf(p[2]);
            c.section = Section.valueOf(p[3]);
            c.player = "1".equals(p[4]);
            c.by = p[5];
            if (p.length > 6 && !p[6].isEmpty()) for (String d : p[6].split(",")) {
                String[] kv = d.split("=");
                if (kv.length == 2) c.duty.put(kv[0], Order.valueOf(kv[1]));
            }
            if (p.length > 7 && !p[7].isEmpty()) c.rally = BlockPos.of(Long.parseLong(p[7]));
            if (p.length > 8) c.dugIn = "1".equals(p[8]);
            if (p.length > 9) c.planned = Long.parseLong(p[9]);
        } catch (RuntimeException e) {
            return new Command();
        }
        return c;
    }

    // ------------------------------------------------------------------ the page

    /** The War Banner's Command page: the army's orders, its formation, each company's duty, and what may be ordered now. */
    public static CompoundTag page(ServerLevel level, @Nullable UUID town) {
        CompoundTag t = new CompoundTag();
        ListTag forms = new ListTag();
        for (BattleModel.Formation f : BattleModel.Formation.values()) {
            CompoundTag k = new CompoundTag();
            k.putString("id", f.name());
            k.putString("words", capital(f.words));
            k.putString("how", f.how);
            k.putString("why", f.why);
            k.putString("beaten", f.beatenBy);
            k.putInt("arrows", (int) Math.round(BattleModel.underArrows(f) * 100));
            k.putInt("pace", (int) Math.round(BattleModel.pace(f) * 100));
            forms.add(k);
        }
        t.put("formations", forms);
        ListTag orders = new ListTag();
        Campaigns.Campaign c = town == null ? null : Campaigns.ofTown(town);
        Armies.Army a = town == null ? null : army(town);
        for (Order o : Order.values()) {
            CompoundTag k = new CompoundTag();
            k.putString("id", o.name());
            k.putString("group", o.group.name());
            k.putString("words", o.words);
            k.putString("does", o.does);
            k.putInt("abhorrent", o.abhorrent);
            k.putInt("danger", o.danger);
            k.putBoolean("section", o.section);
            String why = c == null || a == null ? "No army in the field." : unfit(level, c, sideOf(c, town), o);
            k.putString("why", why == null ? "" : why);
            orders.add(k);
        }
        t.put("orders", orders);
        ListTag secs = new ListTag();
        for (Section s : Section.values()) secs.add(StringTag.valueOf(s.name() + "|" + capital(s.words)));
        t.put("sections", secs);
        if (town == null || a == null || c == null) {
            t.putBoolean("field", false);
            return t;
        }
        Command cmd = of(town);
        t.putBoolean("field", true);
        t.putString("formation", a.formation.name());
        t.putString("formationWords", capital(a.formation.words));
        t.putString("battle", cmd.battle.name());
        t.putString("siege", cmd.siege == null ? "" : cmd.siege.name());
        t.putString("conduct", cmd.conduct.name());
        t.putString("section", cmd.section.name());
        t.putString("by", cmd.by);
        t.putInt("morale", a.morale);
        t.putString("stage", c.stage.name());
        t.putInt("infamy", WarCrimes.infamy(town));
        t.putInt("mercy", WarCrimes.mercy(town));
        t.putString("name", WarCrimes.name(town));
        t.putBoolean("dugIn", cmd.dugIn);
        ListTag cos = new ListTag();
        for (Companies.Company co : Companies.of(town)) {
            CompoundTag k = new CompoundTag();
            k.putString("id", co.id);
            k.putString("name", co.name());
            k.putString("kind", co.kind.name());
            k.putInt("morale", co.morale);
            k.putInt("men", co.standing());
            k.putInt("start", co.start);
            Order d = cmd.duty.get(co.id);
            k.putString("duty", d == null ? "" : d.words);
            k.putBoolean("refused", cmd.refused.contains(co.id));
            k.putInt("discipline", discipline(level, co, a));
            k.putString("captain", co.leader == null ? "" : nameOf(co.leader));
            cos.add(k);
        }
        t.put("companies", cos);
        return t;
    }

    static String nameOf(UUID id) {
        Armies.Fighter f = Armies.fighter(id);
        return f == null ? "" : f.what();
    }

    /** [BattleHud] The army's order in a few words: "Charge; conduct: sack". */
    public static String hudWords(UUID town) {
        Command cmd = COMMANDS.get(town);
        if (cmd == null) return "";
        String s = cmd.battle.words;
        if (cmd.siege != null) s = cmd.siege.words;
        if (cmd.conduct == Conduct.SPARE) s += " · quarter";
        if (cmd.conduct == Conduct.SACK) s += " · sack";
        if (cmd.conduct == Conduct.SLAUGHTER) s += " · no quarter";
        return s;
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ tests

    public static Set<UUID> sparedForTests() {
        return SPARED;
    }

    /** Tests: the campaign put at this stage (a siege camp, the assault) without the march. */
    public static void stageForTests(Campaigns.Campaign c, Campaigns.Stage st) {
        c.stage = st;
    }

    /** Tests: the besieger's works before this gate, the wall's outside that way. */
    public static SiegeWorks.Siege gateForTests(UUID attacker, UUID defender, BlockPos gate, Direction out) {
        SiegeWorks.Siege s = SiegeWorks.of(attacker);
        if (s == null) s = SiegeWorks.begin(attacker, defender);
        s.gate = gate;
        s.gateOut = out;
        return s;
    }

    /** Tests: the orders kept up now (the Captain's look). */
    public static void beatForTests(ServerLevel level, UUID town) {
        beat(level, town, Companies.of(town));
    }

    /** Tests: so many of an item into the army's carts; what the carts hold of it. */
    public static void supplyForTests(Armies.Army a, net.minecraft.world.item.Item it, int n) {
        a.supply.merge(it, n, Integer::sum);
    }

    public static int carriedForTests(Armies.Army a, net.minecraft.world.item.Item it) {
        return a.supply.getOrDefault(it, 0);
    }

    /** Tests: the army home with what it carried: the beasts let go, the carts into the stores. */
    public static void homeForTests(ServerLevel level, Armies.Army a) {
        Plunder.home(level, a);
        WarChest.home(level, a);
        Armies.unload(level, a);
    }

    /** Tests: the town's gate taken, by the army's conduct; whether its stores are sacked. */
    public static boolean takenForTests(ServerLevel level, Campaigns.Campaign c) {
        return taken(level, c);
    }

    /** Tests: a fighter's man (in the clash, or under a slaughter order). */
    @Nullable
    public static UUID foeForTests(Armies.Fighter f) {
        return f.foe;
    }
}
