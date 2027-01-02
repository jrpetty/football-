package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.McAssistantMod;
import com.jrpetty.mcassistant.village.BattleModel;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [warcommand] The war bar's quick options, on the server: what a town's leader can do about a battle or a war in a click,
 * and what the other side answers.
 *
 * <p><b>Giving up.</b> Surrender the battle (the line lays down its arms where it stands: the enemy takes its captives, the
 * campaign goes on to its end), or the whole war: the enemy writes the terms by how it stands (Treaties: reparations, land,
 * tribute), the peace is signed for real (the prisoners exchanged or held for ransom, the coin paid over, the war closed in
 * both books), and the town that gave in is the smaller for it: its leader's approval falls, its folk are sore, every town
 * marks it down a little.
 *
 * <p><b>Talking.</b> Sue for peace (the stronger side names the terms: if we are the stronger, they sign ours; about even,
 * a peace with nothing changing hands, if their temper allows it; if we are the weaker, they send back their terms for us to
 * take or leave), a ceasefire (the fighting stops for a while: the battle broken off, no blow lands between the two, the
 * campaign waits; a side winning big will not have it), or a truce to carry off the dead and wounded (shorter, and refused
 * only by a side that holds blood against us). Demand their surrender: an ultimatum with a timer; when it runs out they
 * yield, if they are beaten enough to (on our terms), or refuse, and say so.
 *
 * <p><b>The army.</b> Sound the retreat (an orderly retreat off the field; before a wall, the siege lifted), rally (the
 * Captain and the horn: spirit back up, once in a minute or so), grant quarter or take no prisoners (no captives taken: the
 * yielded are stripped of their arms and sent off, nobody to ransom, and the region holds it against us, and a side that
 * knows it gets no quarter fights on rather than offer to yield), the home guard sent up as reinforcements (once a campaign,
 * paid as the rest), the allies called under their pacts (their envoys go), and the formation changed.
 *
 * <p><b>The enemy.</b> A town no player leads that is beaten in earnest (its army a third of ours in a battle going on, routed,
 * its wall breached, or the war's tally against it, with half our strength or less) offers to yield the war, once a day: to a player, as a prompt in the bar to accept or refuse; to
 * another such town, which takes it unless it holds blood against it. Everything is chronicled.
 *
 * <p>The peace itself goes through {@link #TALKS}, which the diplomacy desk replaces at the merge with its own (its offers,
 * its ceasefire, its surrender); until then, Treaties.draft and Treaties.sign.
 */
@EventBusSubscriber(modid = McAssistantMod.MODID)
public final class WarBar {

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private WarBar() {}

    /** Ticks a ceasefire lasts; a truce for the dead; an ultimatum's timer; between rallies; an offer stands. */
    public static final long CEASEFIRE = 3000, TRUCE = 1200, ULTIMATUM = 1800, RALLY_EVERY = 1200, OFFER_STANDS = 2400;

    /** What the other side can put to a player's town, to take or leave. */
    public enum Talk {
        SURRENDER("offers to yield the war"), TERMS("names its terms for peace"), CEASEFIRE("asks for a ceasefire");

        public final String words;
        Talk(String words) { this.words = words; }
    }

    /** An offer waiting on a player's answer. */
    public record Offer(UUID from, UUID to, Talk kind, String words, long until, @Nullable Treaties.Treaty treaty) {}

    /** An ultimatum: from, to, when it runs out. */
    public record Ultimatum(UUID from, UUID to, long until) {}

    private static final Map<UUID, Offer> OFFERS = new ConcurrentHashMap<>();
    private static final Map<String, long[]> CEASE = new ConcurrentHashMap<>();
    private static final Map<String, Ultimatum> ULTIMATA = new ConcurrentHashMap<>();

    public static void resetForTests() {
        OFFERS.clear();
        CEASE.clear();
        ULTIMATA.clear();
        aiForTests = null;
    }

    /** Tests: the losers' offers left to the test. */
    @Nullable static Boolean aiForTests;

    public static void aiForTests(@Nullable Boolean on) {
        aiForTests = on;
    }

    // ------------------------------------------------------------------ the hook

    /** How a peace, a ceasefire and a surrender are made: the diplomacy desk plugs its own in here. */
    public interface Talks {
        /** Peace on this treaty; its words. */
        String peace(ServerLevel level, Treaties.Treaty t, long day, String how);

        /** The terms the winner writes for the loser. */
        Treaties.Treaty terms(ServerLevel level, UUID winner, UUID loser, boolean drawn);
    }

    public static volatile Talks TALKS = new Talks() {                  // [r5] the diplomacy desk's peace and terms
        @Override
        public String peace(ServerLevel level, Treaties.Treaty t, long day, String how) {
            return Treaties.talksPeace(level, t, day, how);
        }

        @Override
        public Treaties.Treaty terms(ServerLevel level, UUID winner, UUID loser, boolean drawn) {
            return Treaties.talksTerms(level, winner, loser, drawn);
        }
    };

    // ------------------------------------------------------------------ reading

    static String pair(UUID a, UUID b) {
        return Ledger.pair(a, b);
    }

    /** Is there a ceasefire (or a truce for the dead) between them now? */
    public static boolean ceasefire(UUID a, UUID b, long now) {
        if (CEASE.isEmpty()) return false;
        long[] c = CEASE.get(pair(a, b));
        return c != null && now < c[0];
    }

    /** [Armies.fair] May a blow pass between these towns (no ceasefire)? */
    static boolean holds(@Nullable UUID a, @Nullable UUID b, long now) {
        return a != null && b != null && ceasefire(a, b, now);
    }

    public static long ceasefireLeft(UUID a, UUID b, long now) {
        long[] c = CEASE.get(pair(a, b));
        return c == null ? 0 : Math.max(0, c[0] - now);
    }

    @Nullable
    public static Offer offer(UUID to) {
        return OFFERS.get(to);
    }

    @Nullable
    public static Ultimatum ultimatum(UUID a, UUID b) {
        return ULTIMATA.get(pair(a, b));
    }

    /** Does this town take no prisoners? */
    public static boolean noPrisoners(@Nullable UUID town) {
        return town != null && "1".equals(Ledger.note(town, "war.noquarter"));
    }

    /** A town's strength for the talking: its army in the field, else what it could put out. */
    public static int strength(ServerLevel level, UUID town) {
        Armies.Army a = WarOrders.army(town);
        if (a != null) return Math.max(0, a.power());
        return Math.max(0, WarAndPeace.own(level, town).strength());
    }

    /** The other side of the town's war: its campaign's enemy, else its first enemy. */
    @Nullable
    static UUID enemyOf(UUID town) {
        Campaigns.Campaign c = Campaigns.ofTown(town);
        if (c != null) return c.a.equals(town) ? c.b : c.a;
        List<UUID> e = Wars.enemies(town);
        return e.isEmpty() ? null : e.get(0);
    }

    static boolean playerLed(UUID town) {
        return PlayerLeader.leaderId(town) != null;
    }

    static long day(ServerLevel level) {
        return level.getDayTime() / 24000L;
    }

    // ------------------------------------------------------------------ the player's click

    /** A click on the war bar: done, and its words (or why not). */
    public static String act(ServerPlayer p, String action, String arg) {
        ServerLevel level = p.serverLevel();
        UUID led = PlayerLeader.townLedBy(p.getUUID());
        UUID town = led != null ? led : WarCommand.commandsFor(p);
        if (town == null) return "You lead no town at war.";
        if (led == null && !p.hasPermissions(2)) return "Only " + Villages.name(town) + "'s leader speaks for it in the war.";
        return act(level, town, action, arg, p.getGameProfile().getName());
    }

    /** The same, for a town (tests, and a leader's own word). */
    public static String act(ServerLevel level, UUID town, String action, String arg, String by) {
        UUID enemy = enemyOf(town);
        if (enemy == null || !Wars.atWar(town, enemy)) {
            if (action.equals("accept") || action.equals("refuse")) return answer(level, town, action.equals("accept"), by);
            return Villages.name(town) + " is at war with nobody.";
        }
        long now = level.getGameTime();
        Campaigns.Campaign c = Campaigns.ofTown(town);
        Armies.Army a = WarOrders.army(town);
        return switch (action) {
            case "retreat" -> retreat(level, c, town, by);
            case "rally" -> rally(level, a, town, now);
            case "quarter" -> {
                Ledger.forget(town, "war.noquarter");
                if (a != null) WarOrders.give(level, town, WarOrders.Order.SPARE, null, null, null, by, true);
                WarCommand.note(town, "order", by + ": quarter to all who yield");
                yield "Quarter: every man who yields is taken, and the townsfolk let be.";
            }
            case "noprisoners" -> noQuarter(level, town, enemy, by);
            case "reinforce" -> reinforce(level, c, a, town);
            case "allies" -> allies(level, town, enemy);
            case "formation" -> {
                if (a == null) yield "No army in the field.";
                try {
                    yield WarOrders.formation(level, town, BattleModel.Formation.valueOf(arg.toUpperCase(Locale.ROOT)), by);
                } catch (IllegalArgumentException e) {
                    yield "No such formation.";
                }
            }
            case "truce" -> askCease(level, town, enemy, true, by);
            case "ceasefire" -> askCease(level, town, enemy, false, by);
            case "peace" -> suePeace(level, town, enemy, by);
            case "ultimatum" -> demand(level, town, enemy, by);
            case "surrender_battle" -> surrenderBattle(level, c, town, by);
            case "surrender_war" -> surrenderWar(level, town, enemy, by);
            case "accept", "refuse" -> answer(level, town, action.equals("accept"), by);
            default -> "";
        };
    }

    // ------------------------------------------------------------------ the army

    static String retreat(ServerLevel level, @Nullable Campaigns.Campaign c, UUID town, String by) {
        if (c == null || c.armies[c.a.equals(town) ? 0 : 1] == null) return "No army in the field to call back.";
        int i = c.a.equals(town) ? 0 : 1;
        if (c.battle != null && !c.battle.over()) {
            WarOrders.Given g = WarOrders.give(level, town, WarOrders.Order.REGROUP, null, null, null, by, true);
            return "The retreat sounded: " + g.words();
        }
        if (i == 0 && (c.stage == Campaigns.Stage.SIEGE_CAMP || c.stage == Campaigns.Stage.ASSAULT || c.stage == Campaigns.Stage.SIEGE_MARCH
            || c.stage == Campaigns.Stage.MARCH || c.stage == Campaigns.Stage.CAMP)) {
            WarHorn.signal(level, c.armies[i], hornAt(c.armies[i]), WarHorn.Signal.RETREAT);
            WarBooks.course(town, i == 0 ? c.b : c.a, day(level), "we called the army home: the campaign given up");
            Campaigns.goHome(level, c, "the retreat was sounded");
            return "The retreat sounded: the army marches home, the campaign given up.";
        }
        return "Nothing to retreat from: the army is not in the field against them.";
    }

    static BlockPos hornAt(Armies.Army a) {
        Villages.Village v = Villages.get(a.town);
        return v == null ? BlockPos.ZERO : v.centre();
    }

    static String rally(ServerLevel level, @Nullable Armies.Army a, UUID town, long now) {
        if (a == null) return "No army in the field to rally.";
        Armies.Fighter cap = a.officer(Armies.Rank.CAPTAIN);
        if (cap == null || cap.down()) return "The Captain is down: nobody to rally them to.";
        long last = WarBooks.num(Ledger.note(town, "war.rallied"), -RALLY_EVERY);
        if (now - last < RALLY_EVERY) return "Rallied a moment ago: " + (RALLY_EVERY - (now - last)) / 20 + "s before they will answer again.";
        Ledger.note(town, "war.rallied", Long.toString(now));
        int was = a.morale;
        a.morale = Math.min(100, a.morale + 12);
        for (Companies.Company co : Companies.of(town)) {
            co.morale = Math.min(100, co.morale + 12);
            if (co.spirit == Companies.Spirit.SHAKEN && co.morale >= 40) co.spirit = Companies.Spirit.STEADY;
        }
        if (level.getEntity(cap.id) instanceof VillageFolkEntity e) {
            Armies.shout(e, FolkTalk.pick(e.getRandom(), "On me! On me! Form on the banner!", "Steady! Look at me — we're not done yet!", "Rally! To the colours!",
                "Stand fast, you lot! Shoulder to shoulder!", "Back on your feet! We hold here!", "Eyes on the banner! Rally!"));
            WarHorn.signal(level, a, e.blockPosition(), WarHorn.Signal.RALLY);
        } else WarHorn.signal(level, a, hornAt(a), WarHorn.Signal.RALLY);
        WarCommand.note(town, "rally", "the army rallied on the banner (" + was + " -> " + a.morale + ")");
        return "Rallied: spirit " + was + " to " + a.morale + ".";
    }

    static String noQuarter(ServerLevel level, UUID town, UUID enemy, String by) {
        if (noPrisoners(town)) return "The army takes no prisoners already.";
        Ledger.note(town, "war.noquarter", "1");
        WarCrimes.harm(level, town, enemy, 3, "swore to take no prisoners");
        WarOrders.Command cmd = WarOrders.of(town);
        if (cmd.conduct == WarOrders.Conduct.SPARE) cmd.conduct = WarOrders.Conduct.CAPTAIN;
        WarBooks.course(town, enemy, day(level), by + " gave the word: no prisoners");
        WarCommand.note(town, "order", by + ": no prisoners");
        WarCommand.note(enemy, "order", "the enemy gives no quarter: we fight on");
        Armies.Army theirs = WarOrders.army(enemy);
        if (theirs != null) theirs.morale = Math.min(100, theirs.morale + 5);            // nothing to gain by yielding
        return "No prisoners: the yielded are disarmed and sent off, nobody taken. The region will hear of it, and they will fight harder.";
    }

    /** [Battles.capture] No prisoners: the man who yielded is disarmed and sent off, not taken. Whether it was so. */
    static boolean turnedAway(ServerLevel level, Armies.Fighter f, Armies.Army winner) {
        if (!noPrisoners(winner.town)) return false;
        f.order = Armies.Order.YIELDED;
        f.foe = null;
        if (level.getEntity(f.id) instanceof VillageFolkEntity e) {
            net.minecraft.world.item.ItemStack blade = e.getMainHandItem();
            if (!blade.isEmpty()) {                                              // the blade into the victors' carts
                winner.supply.merge(blade.getItem(), 1, Integer::sum);
                e.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.item.ItemStack.EMPTY);
            }
            Armies.shout(e, FolkTalk.pick(e.getRandom(), "No quarter, then. I'm going.", "They took my blade and kicked me off the field.",
                "Not even worth a ransom, am I?", "Fine. I'll walk.", "They won't take prisoners. Run!", "Home, then, with nothing."));
        }
        WarCrimes.addInfamy(winner.town, 1);
        return true;
    }

    static String reinforce(ServerLevel level, @Nullable Campaigns.Campaign c, @Nullable Armies.Army a, UUID town) {
        if (c == null || a == null) return "No army in the field to send help to.";
        if (Ledger.note(town, "war.reinforced") != null) return "The home guard was sent up already: there is nobody left to send.";
        Villages.Village v = Villages.get(town);
        if (v == null) return "";
        List<VillageFolkEntity> pool = Armies.pool(level, v, true);
        int room = Math.max(0, WarChest.most(level, v) - a.size());
        int n = Math.min(pool.size(), Math.min(room, Math.max(1, pool.size() / 2)));
        if (n <= 0) return pool.isEmpty() ? "Nobody left at home who can fight." : "The town cannot pay for more men in the field.";
        int power = 0;
        for (int k = 0; k < n; k++) power += Armies.power(pool.get(k), Armies.veteran(town, pool.get(k).getUUID()));
        a.behind += n;
        a.behindPower += power;
        Ledger.note(town, "war.reinforced", Long.toString(day(level)));
        Villages.tell(town, day(level), n + " of the home guard marched to join the army in the field");
        WarCommand.note(town, "hire", n + " of the home guard sent up to the army");
        return n + " of the home guard sent up to the army (paid with the rest).";
    }

    static String allies(ServerLevel level, UUID town, UUID enemy) {
        int n = 0;
        for (Villages.Village o : Villages.every()) {
            UUID l = o.id();
            if (l.equals(town) || l.equals(enemy) || !Envoys.allied(town, l) || Envoys.allied(l, enemy)) continue;
            if (Ledger.note(town, "wp.calling/" + l) != null) continue;
            n++;
        }
        if (n == 0) return "No ally under a pact to call (or they are called already).";
        WarAndPeace.callAllies(town, enemy, day(level));
        WarCommand.note(town, "allies", "envoys sent to " + n + (n == 1 ? " ally" : " allies") + " under our pacts");
        return "Envoys go to " + n + (n == 1 ? " ally" : " allies") + " to call them to arms under our pacts.";
    }

    // ------------------------------------------------------------------ talking

    static boolean vengeful(UUID us, UUID them, long day) {
        if (WarAndPeace.brokenFaith(us, them, day)) return true;
        for (WarBooks.Grievance g : WarBooks.wrongs(us, them)) if (g.kind() == WarAndPeace.Wrong.BLOOD) return true;
        return false;
    }

    static String askCease(ServerLevel level, UUID town, UUID enemy, boolean truce, String by) {
        long now = level.getGameTime(), day = day(level);
        if (ceasefire(town, enemy, now)) return "There is a " + (truce ? "truce" : "ceasefire") + " already: " + ceasefireLeft(town, enemy, now) / 20 + "s left.";
        String en = Villages.name(enemy), un = Villages.name(town);
        boolean yes;
        if (playerLed(enemy)) {
            OFFERS.put(enemy, new Offer(town, enemy, Talk.CEASEFIRE, un + " asks for " + (truce ? "a truce to carry off the dead and wounded" : "a ceasefire"), now + OFFER_STANDS, null));
            return "Your herald rides to " + en + ": they have the offer to take or leave.";
        }
        double theirEdge = strength(level, enemy) / (double) Math.max(1, strength(level, town));
        yes = truce ? !vengeful(enemy, town, day) : theirEdge < 1.3 || Envoys.temper(enemy).kindly();
        if (!yes) {
            WarBooks.course(town, enemy, day, en + " refused us " + (truce ? "a truce for the dead" : "a ceasefire"));
            return en + " refuses: " + (truce ? "it holds blood against us." : "it is winning, and will not stop now.");
        }
        cease(level, town, enemy, truce ? TRUCE : CEASEFIRE, truce, by);
        return truce ? "A truce: both sides carry off their dead and wounded. " + TRUCE / 20 + "s." : "Ceasefire agreed with " + en + ": " + CEASEFIRE / 20 + "s.";
    }

    /** The fighting stopped between them for so long: the battle broken off, the campaign waiting, a truce's wounded carried off. */
    public static void cease(ServerLevel level, UUID a, UUID b, long ticks, boolean truce, String by) {
        long now = level.getGameTime(), day = day(level);
        CEASE.put(pair(a, b), new long[]{ now + ticks, truce ? 1 : 0 });
        Campaigns.Campaign c = Campaigns.of(a, b);
        if (c != null) {
            if (c.battle != null && !c.battle.over()) {
                c.battle.story.add("The fighting stopped: " + (truce ? "a truce to carry off the dead and wounded." : "a ceasefire."));
                c.battle.abandon(level);
                c.battle = null;
            }
            c.nextAt = Math.max(c.nextAt, now + ticks);
            for (Armies.Army x : c.armies) {
                if (x == null) continue;
                for (Armies.Fighter f : x.fighters) {
                    if (f.order == Armies.Order.ENGAGE) { f.order = Armies.Order.PLACE; f.foe = null; }
                    if (truce && f.order == Armies.Order.YIELDED && !f.dead) f.tended = true;
                }
                if (truce) x.morale = Math.min(100, x.morale + 3);
                WarHorn.signal(level, x, hornAt(x), WarHorn.Signal.FORM);
            }
        }
        String what = truce ? "a truce to carry off the dead and wounded" : "a ceasefire";
        for (UUID t : new UUID[]{ a, b }) {
            UUID o = t.equals(a) ? b : a;
            WarBooks.course(t, o, day, what + " with " + Villages.name(o) + " (" + by + ")");
            PastWars.event(t, "truce", what + " with " + Villages.name(o));
            WarCommand.note(t, "truce", what + ": the fighting stops");
            Villages.tell(t, day, what + " with " + Villages.name(o));
        }
    }

    static String suePeace(ServerLevel level, UUID town, UUID enemy, String by) {
        long now = level.getGameTime(), day = day(level);
        String en = Villages.name(enemy);
        double edge = strength(level, town) / (double) Math.max(1, strength(level, enemy));
        if (playerLed(enemy)) {
            Treaties.Treaty t = TALKS.terms(level, edge >= 1.2 ? town : enemy, edge >= 1.2 ? enemy : town, edge < 1.2 && edge > 0.8);
            OFFERS.put(enemy, new Offer(town, enemy, Talk.TERMS, Villages.name(town) + " sues for peace: " + t.words(), now + OFFER_STANDS, t));
            return "Your terms go to " + en + ": " + t.words() + ".";
        }
        if (edge >= 1.2) {
            Treaties.Treaty t = TALKS.terms(level, town, enemy, false);
            String w = TALKS.peace(level, t, day, "on " + by + "'s terms, sued for and taken");
            return en + " takes our terms: " + w + ".";
        }
        if (edge > 0.8) {
            if (Envoys.temper(enemy) == Envoys.Temper.PRICKLY || vengeful(enemy, town, day)) {
                WarBooks.course(town, enemy, day, en + " would not make peace with us");
                return en + " will not make peace: it means to see the war out.";
            }
            Treaties.Treaty t = TALKS.terms(level, enemy, town, true);
            String w = TALKS.peace(level, t, day, "a peace between equals");
            return "Peace with " + en + ", nothing changing hands: " + w + ".";
        }
        Treaties.Treaty t = TALKS.terms(level, enemy, town, false);
        OFFERS.put(town, new Offer(enemy, town, Talk.TERMS, en + " names its terms: " + t.words(), now + OFFER_STANDS, t));
        return en + " is the stronger, and names its terms: " + t.words() + ". Accept or refuse on the bar.";
    }

    static String demand(ServerLevel level, UUID town, UUID enemy, String by) {
        long now = level.getGameTime();
        Ultimatum u = ULTIMATA.get(pair(town, enemy));
        if (u != null && u.from().equals(town)) return "Our ultimatum stands: " + Math.max(0, u.until() - now) / 20 + "s left.";
        ULTIMATA.put(pair(town, enemy), new Ultimatum(town, enemy, now + ULTIMATUM));
        String en = Villages.name(enemy);
        WarBooks.course(town, enemy, day(level), by + " demanded " + en + "'s surrender: an ultimatum");
        WarCommand.note(town, "ultimatum", "we demanded their surrender: " + ULTIMATUM / 20 + "s");
        WarCommand.note(enemy, "ultimatum", Villages.name(town) + " demands our surrender: " + ULTIMATUM / 20 + "s");
        if (playerLed(enemy)) {
            Treaties.Treaty t = TALKS.terms(level, town, enemy, false);
            OFFERS.put(enemy, new Offer(town, enemy, Talk.TERMS, Villages.name(town) + " demands your surrender on these terms: " + t.words(), now + ULTIMATUM, t));
        }
        return "An ultimatum to " + en + ": surrender within " + ULTIMATUM / 20 + "s.";
    }

    /** The ultimatum run out: they yield if beaten enough (on our terms), else they refuse. Whether they yielded. */
    static boolean resolve(ServerLevel level, Ultimatum u) {
        ULTIMATA.remove(pair(u.from(), u.to()));
        if (!Wars.atWar(u.from(), u.to())) return false;
        long day = day(level);
        String fn = Villages.name(u.from()), tn = Villages.name(u.to());
        if (playerLed(u.to())) {
            Offer o = OFFERS.get(u.to());
            if (o != null && o.from().equals(u.from())) OFFERS.remove(u.to());
            WarBooks.course(u.from(), u.to(), day, tn + " let our ultimatum run out");
            WarCommand.note(u.from(), "ultimatum", tn + " let the ultimatum run out");
            return false;
        }
        double theirs = strength(level, u.to()) / (double) Math.max(1, strength(level, u.from()));
        Armies.Army ta = WarOrders.army(u.to());
        boolean yields = !noPrisoners(u.from()) && (theirs < 0.5 || theirs < 0.8 && ta != null && ta.morale < 30) && !(WarAndPeace.great(u.to()) && theirs > 0.3);
        if (!yields) {
            WarBooks.course(u.from(), u.to(), day, tn + " refused our ultimatum");
            WarBooks.course(u.to(), u.from(), day, "we refused " + fn + "'s ultimatum");
            WarCommand.note(u.from(), "ultimatum", tn + " refused: it will fight");
            Villages.tell(u.to(), day, "we would not yield to " + fn + "'s ultimatum");
            if (ta != null) ta.morale = Math.min(100, ta.morale + 3);
            return false;
        }
        Treaties.Treaty t = TALKS.terms(level, u.from(), u.to(), false);
        fieldLost(level, u.to(), u.from());
        TALKS.peace(level, t, day, "under " + fn + "'s ultimatum");
        gaveIn(level, u.to(), u.from(), "yielded to " + fn + "'s ultimatum");
        return true;
    }

    static String surrenderBattle(ServerLevel level, @Nullable Campaigns.Campaign c, UUID town, String by) {
        if (c == null || c.battle == null || c.battle.over()) return "No battle being fought: surrender the war, or sound the retreat.";
        Battles.Battle b = c.battle;
        int i = b.side[0] != null && b.side[0].town.equals(town) ? 0 : 1;
        b.breakSide(level, i, BattleModel.Outcome.SURRENDER);
        UUID enemy = b.side[1 - i] == null ? enemyOf(town) : b.side[1 - i].town;
        long day = day(level);
        WarBooks.course(town, enemy, day, by + " surrendered the field at " + (c.ground == null ? "the battle" : c.ground.name()));
        PastWars.event(town, "surrender", "we laid down our arms on the field");
        if (playerLed(town)) PlayerLeader.approval(town, Math.max(0, PlayerLeader.approval(town) - 4));
        return "The army lays down its arms: the field is theirs, and they take their captives.";
    }

    static String surrenderWar(ServerLevel level, UUID town, UUID enemy, String by) {
        long day = day(level);
        Treaties.Treaty t = TALKS.terms(level, enemy, town, false);
        fieldLost(level, town, enemy);
        String w = TALKS.peace(level, t, day, "on " + by + "'s surrender");
        gaveIn(level, town, enemy, "surrendered the war");
        return "We surrender to " + Villages.name(enemy) + ": " + w + ".";
    }

    /**
     * [health380] The war yielded with a battle still going on: the field is the other side's, and the battle goes into both
     * towns' books as won and lost before the treaty does. It used to be given up with nothing said of it: half an army beaten
     * down and no battle in the chronicle, no veterans, and nobody the winner.
     */
    static void fieldLost(ServerLevel level, UUID loser, UUID winner) {
        Campaigns.Campaign c = Campaigns.of(loser, winner);
        if (c == null || c.battle == null) return;
        c.battle.concede(level, loser);
        if (c.battle.over()) Campaigns.fighting(level, c);
    }

    /** A town that gave in: its leader's approval down, its folk sore, every other town marks it down a little; chronicled. */
    static void gaveIn(ServerLevel level, UUID loser, UUID winner, String what) {
        long day = day(level);
        if (playerLed(loser)) PlayerLeader.approval(loser, Math.max(0, PlayerLeader.approval(loser) - 10));
        Contentment.loss(loser, day);
        Ledger.note(loser, "war.yielded", Long.toString(day));
        for (Villages.Village o : Villages.every()) if (!o.id().equals(loser) && !o.id().equals(winner) && Ledger.knowEachOther(o.id(), loser)) Ledger.relate(o.id(), loser, -2);
        Bonds.remember(winner, loser, day, 2, Villages.name(loser) + " " + what + " to us");
        Villages.tell(loser, day, "we " + what + " to " + Villages.name(winner));
        Villages.tell(winner, day, Villages.name(loser) + " " + what + " to us");
        WarCommand.note(loser, "surrender", "we " + what);
        WarCommand.note(winner, "surrender", Villages.name(loser) + " " + what);
    }

    /** A player's answer to the offer waiting on its town. */
    static String answer(ServerLevel level, UUID town, boolean yes, String by) {
        Offer o = OFFERS.remove(town);
        if (o == null) return "Nothing is waiting on an answer.";
        long day = day(level);
        String fn = Villages.name(o.from());
        if (!Wars.atWar(o.from(), o.to())) return "Too late: the war is over.";
        if (!yes) {
            WarBooks.course(town, o.from(), day, by + " refused " + fn + "'s offer: " + o.kind().words);
            WarCommand.note(o.from(), "talks", Villages.name(town) + " refused");
            Ultimatum u = ULTIMATA.get(pair(town, o.from()));
            if (u != null && u.from().equals(o.from())) ULTIMATA.remove(pair(town, o.from()));
            return "Refused: the war goes on.";
        }
        return switch (o.kind()) {
            case CEASEFIRE -> {
                boolean truce = o.words().contains("truce");
                cease(level, town, o.from(), truce ? TRUCE : CEASEFIRE, truce, by);
                yield truce ? "A truce to carry off the dead and wounded." : "Ceasefire agreed.";
            }
            case SURRENDER, TERMS -> {
                Treaties.Treaty t = o.treaty() != null ? o.treaty() : TALKS.terms(level, town, o.from(), false);
                UUID loser = t.loser();
                if (!t.drawn()) fieldLost(level, loser, t.winner());
                String w = TALKS.peace(level, t, day, "on terms accepted by " + by);
                if (!t.drawn()) gaveIn(level, loser, t.winner(), o.kind() == Talk.SURRENDER ? "yielded the war" : "accepted the victor's terms");
                yield "Peace: " + w + ".";
            }
        };
    }

    // ------------------------------------------------------------------ the beat

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 40 != 21) return;
        com.jrpetty.mcassistant.Guard.run("war bar", () -> {
            for (ServerLevel level : event.getServer().getAllLevels()) beat(level);
        });
    }

    /** Offers and ultimata run out, ceasefires end, and the beaten offer to yield. */
    public static void beat(ServerLevel level) {
        long now = level.getGameTime();
        OFFERS.values().removeIf(o -> now > o.until());
        for (Ultimatum u : List.copyOf(ULTIMATA.values())) if (now >= u.until()) resolve(level, u);
        for (Map.Entry<String, long[]> e : List.copyOf(CEASE.entrySet())) {
            if (now < e.getValue()[0]) continue;
            CEASE.remove(e.getKey());
        }
        if (Boolean.FALSE.equals(aiForTests)) return;
        for (Campaigns.Campaign c : Campaigns.active()) {
            if (!Wars.atWar(c.a, c.b) || ceasefire(c.a, c.b, now)) continue;
            for (int i = 0; i < 2; i++) beaten(level, c, i);
        }
    }

    /**
     * Side i, led by nobody, beaten in earnest: a third of the other's strength in a battle going on, routed on the field, its
     * wall breached or two battles down with half the other's strength: it offers to yield the war, once a day. A player gets it on the bar; a town led by
     * nobody takes it unless it holds blood against it. Whether it offered.
     */
    public static boolean beaten(ServerLevel level, Campaigns.Campaign c, int i) {
        UUID us = i == 0 ? c.a : c.b, them = i == 0 ? c.b : c.a;
        if (playerLed(us) || c.armies[1 - i] == null || noPrisoners(them)) return false;
        long day = day(level), now = level.getGameTime();
        if (String.valueOf(day).equals(Ledger.note(us, "war.offered/" + them))) return false;
        Armies.Army ours = c.armies[i], theirs = c.armies[1 - i];
        int mine = ours == null ? 0 : ours.power(), other = theirs.power();
        boolean routed = c.battle != null && c.battle.over() && c.battle.winner() == 1 - i && c.battle.outcome() == BattleModel.Outcome.ROUT;
        SiegeWorks.Siege s = i == 1 ? SiegeWorks.of(them) : null;
        boolean breached = s != null && (!s.breaches().isEmpty() || s.breachPercent > 0) && mine * 2 < other;
        // [siege408] A breach is not the end of every siege: a prickly town, and one in two of the rest, mans it and fights there.
        if (breached && (Envoys.temper(us) == Envoys.Temper.PRICKLY || Dice.of(Ledger.pair(us, them).hashCode(), day).nextInt(2) == 0)) breached = false;
        double need = WarAndPeace.great(us) ? 5 : 3;
        // Only once it has been beaten in earnest: on the field, at the wall, or in the war's tally; never before a blow.
        boolean fighting = c.battle != null && !c.battle.over() && c.battle.joined() && mine * need <= other;
        boolean losing = Campaigns.score(us, them) <= -2 && mine * 2 < other;
        if (c.stage == Campaigns.Stage.ASSAULT) return false;                    // the storm going in: no herald crosses it; it ends at the gate
        if (!(fighting || routed || breached || losing)) return false;
        Ledger.note(us, "war.offered/" + them, Long.toString(day));
        Treaties.Treaty t = TALKS.terms(level, them, us, false);
        String un = Villages.name(us);
        LOG.info("[MCA-WAR] {} offers to yield to {}: strength {} against {}{}{}{}{}", un, Villages.name(them), mine, other, fighting ? ", on the field" : "", routed ? ", routed" : "",
            breached ? ", its wall breached" : "", losing ? ", losing the war" : "");
        WarCommand.note(us, "talks", "we offered to yield the war to " + Villages.name(them));
        if (playerLed(them)) {
            OFFERS.put(them, new Offer(us, them, Talk.SURRENDER, un + " offers to yield: " + t.words(), now + OFFER_STANDS, t));
            WarCommand.note(them, "talks", un + " offers to yield the war");
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(PlayerLeader.leaderId(them));
            if (p != null) p.displayClientMessage(Component.literal(un + " offers to yield the war. Open the war bar to answer.").withStyle(ChatFormatting.GOLD), false);
            return true;
        }
        if (vengeful(them, us, day)) {
            WarBooks.course(us, them, day, Villages.name(them) + " would not take our surrender");
            return true;
        }
        fieldLost(level, us, them);
        TALKS.peace(level, t, day, "yielded when beaten");
        gaveIn(level, us, them, "yielded the war");
        return true;
    }

    // ------------------------------------------------------------------ the bar's page

    /** The bar's part for this player: who it speaks for, what is waiting, the readouts, and why any option is shut. */
    public static CompoundTag page(ServerLevel level, ServerPlayer p) {
        UUID led = PlayerLeader.townLedBy(p.getUUID());
        UUID town = led != null ? led : WarCommand.commandsFor(p);
        CompoundTag t = new CompoundTag();
        if (town == null) return t;
        UUID enemy = enemyOf(town);
        long now = level.getGameTime();
        t.putString("town", Villages.name(town));
        t.putBoolean("leader", led != null || p.hasPermissions(2));
        Offer o = OFFERS.get(town);
        if (o != null) {
            CompoundTag k = new CompoundTag();
            k.putString("kind", o.kind().name());
            k.putString("from", Villages.name(o.from()));
            k.putString("words", o.words());
            k.putInt("left", (int) Math.max(0, (o.until() - now) / 20));
            t.put("offer", k);
        }
        if (enemy == null) return t;
        t.putString("enemy", Villages.name(enemy));
        t.putInt("ours", strength(level, town));
        t.putInt("theirs", strength(level, enemy));
        Campaigns.Campaign c = Campaigns.ofTown(town);
        Armies.Army a = WarOrders.army(town);
        t.putBoolean("field", a != null);
        t.putBoolean("battle", c != null && c.battle != null && !c.battle.over());
        CompoundTag chest = new CompoundTag();
        int burn = a == null ? 0 : WarChest.dailyWages(a) + WarChest.standingUpkeep(town);
        t.putInt("chestDays", burn <= 0 ? -1 : (WarChest.chest(town) + Ledger.coins(town)) / burn);
        t.putInt("score", Campaigns.score(town, enemy));
        SiegeWorks.Siege s = SiegeWorks.of(town);
        if (s == null) s = SiegeWorks.of(enemy);
        if (s != null) {
            t.putInt("breaches", s.breaches().size() + (s.wallTop != null ? 1 : 0) + (s.mine != null && s.mine.fired ? 1 : 0));
            t.putInt("breachPercent", s.breachPercent);
        }
        t.putString("formation", a == null ? "" : a.formation.name());
        t.putString("formationWords", a == null ? "" : a.formation.words);
        t.putString("order", WarOrders.hudWords(town));
        t.putString("quarter", noPrisoners(town) ? "NONE" : WarOrders.of(town).conduct == WarOrders.Conduct.SPARE ? "QUARTER" : "CAPTAIN");
        t.putInt("cease", (int) (ceasefireLeft(town, enemy, now) / 20));
        long[] cf = CEASE.get(pair(town, enemy));
        t.putBoolean("truce", cf != null && cf[1] == 1);
        Ultimatum u = ULTIMATA.get(pair(town, enemy));
        if (u != null) {
            t.putInt("ultimatum", (int) Math.max(0, (u.until() - now) / 20));
            t.putBoolean("ultimatumOurs", u.from().equals(town));
        }
        long rallied = WarBooks.num(Ledger.note(town, "war.rallied"), -RALLY_EVERY);
        t.putInt("rallyIn", (int) Math.max(0, (RALLY_EVERY - (now - rallied)) / 20));
        t.putBoolean("reinforced", Ledger.note(town, "war.reinforced") != null);
        CompoundTag why = new CompoundTag();
        boolean battle = t.getBoolean("battle");
        if (!t.getBoolean("leader")) for (String k : new String[]{ "retreat", "rally", "quarter", "noprisoners", "reinforce", "allies", "formation", "truce", "ceasefire",
            "peace", "ultimatum", "surrender_battle", "surrender_war" }) why.putString(k, "Only the town's leader speaks for it.");
        else {
            if (a == null) for (String k : new String[]{ "retreat", "rally", "reinforce", "formation" }) why.putString(k, "No army in the field.");
            if (!battle) why.putString("surrender_battle", "No battle being fought.");
            if (t.getInt("cease") > 0) { why.putString("ceasefire", "A ceasefire holds."); why.putString("truce", "A truce holds."); }
            if (t.getInt("rallyIn") > 0 && a != null) why.putString("rally", "They rallied a moment ago: " + t.getInt("rallyIn") + "s.");
            if (t.getBoolean("reinforced")) why.putString("reinforce", "The home guard was sent up already.");
            if (u != null && u.from().equals(town)) why.putString("ultimatum", "Our ultimatum stands.");
            if (!Wars.atWar(town, enemy)) for (String k : new String[]{ "truce", "ceasefire", "peace", "ultimatum", "surrender_war", "allies" }) why.putString(k, "Not at war.");
        }
        t.put("why", why);
        return t;
    }

    // ------------------------------------------------------------------ tests

    public static void ultimatumForTests(UUID from, UUID to, long until) {
        ULTIMATA.put(pair(from, to), new Ultimatum(from, to, until));
    }
}
