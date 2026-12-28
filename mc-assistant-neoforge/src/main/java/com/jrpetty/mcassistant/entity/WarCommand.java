package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.BattleModel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [battle] Who gives a company its orders, and the war's running news.
 *
 * <p><b>A player.</b> The player who leads a town commands its whole army in the field; a player fighting in one of its
 * companies (joined from the War Banner) commands that company; an operator commands anybody (for staging). The orders
 * go through the War Banner (its screen, or pointing it: a sneaking use on a block sends the chosen company there, a use
 * at a place has the archers loose at it) and come to {@link #order}: move here, hold, volley (fire arrows too), charge,
 * fall back, deploy the engineers, fire the engines at a place, rejoin the line. Every refusal says why.
 *
 * <p><b>The Captain.</b> A company no player has ordered is its Captain's, who orders it by its own character
 * (Companies.Style): the <b>reckless</b> sends the cavalry in at once and its foot at a run as soon as the enemy is in
 * reach; the <b>cautious</b> holds its shields locked and its archers loosing, and falls back when its men waver; the
 * <b>cunning</b> sends the cavalry wide round a flank before it charges and keeps its reserve back; the <b>steady</b>
 * advances in step to a stone's throw and then charges. In a field battle the conductor (Battles) fights the line; the
 * Captain only has the cavalry. Before a wall, the Captain sends the assault up the works once a ladder, the tower or a
 * breach is ready; a garrison's Captain sallies out at the engineers if it has the men for it (never a cautious one).
 *
 * <p><b>The news.</b> Every turn of a fight worth telling ("Cavalry charge broke Brook's militia", "the siege tower
 * reached the wall") goes on a short list for each side (the HUD's ticker and the War Banner's), and the big ones into
 * the war's books.
 */
public final class WarCommand {

    private WarCommand() {}

    /** The Captain looks its companies over this often (ticks). */
    static final long CAPTAIN_EVERY = 40L;
    /** How near an enemy company is before a Captain does anything about it. */
    static final double IN_REACH = 64.0;
    /** The news kept per town. */
    static final int NEWS = 12;

    @Nullable static Boolean captainsForTests;

    public static void captainsForTests(@Nullable Boolean on) {
        captainsForTests = on;
    }

    public static void resetForTests() {
        captainsForTests = null;
        NEWS_OF.clear();
        LAST_LOOK.clear();
    }

    // ------------------------------------------------------------------ the news

    /** One piece of news: when (game time), what kind, the words. */
    public record News(long at, String kind, String text) {}

    private static final Map<UUID, List<News>> NEWS_OF = new ConcurrentHashMap<>();
    private static volatile long clock;

    /** Something worth telling, on this town's side's news. */
    public static void note(@Nullable UUID town, String kind, String text) {
        if (town == null) return;
        List<News> l = NEWS_OF.computeIfAbsent(town, k -> new ArrayList<>());
        synchronized (l) {
            if (!l.isEmpty() && l.get(l.size() - 1).text.equals(text)) return;
            l.add(new News(clock, kind, text));
            while (l.size() > NEWS) l.remove(0);
        }
        PastWars.event(town, kind, text);
    }

    /** The town's latest news, newest last. */
    public static List<News> news(UUID town) {
        List<News> l = NEWS_OF.get(town);
        if (l == null) return List.of();
        synchronized (l) {
            return new ArrayList<>(l);
        }
    }

    static void tick(long now) {
        clock = now;
    }

    // ------------------------------------------------------------------ a player's orders

    /** Why this player may not command this company (null: it may). */
    @Nullable
    public static String mayCommand(ServerPlayer p, Companies.Company c) {
        if (p.hasPermissions(2)) return null;
        if (PlayerLeader.leads(c.town, p.getUUID())) return null;
        if (c.players.contains(p.getUUID())) return null;
        UUID side = Armies.sideOf(p);
        if (side != null && side.equals(c.town)) return "you fight for " + Villages.name(c.town) + " but not in " + c.name() + ": join it first, or be its leader";
        return "only " + Villages.name(c.town) + "'s leader, or a player fighting in " + c.name() + ", gives it orders";
    }

    /** Whose war record the War Banner's Past wars page shows: the side it fights for, the town it leads, else the town it stands in. */
    @Nullable
    static UUID pastTown(ServerPlayer p, @Nullable UUID mine) {
        if (mine != null) return mine;
        UUID led = PlayerLeader.townLedBy(p.getUUID());
        if (led != null) return led;
        Villages.Village v = Villages.nearest(p.serverLevel(), p.blockPosition(), Villages.VILLAGE_RANGE);
        return v == null ? null : v.id();
    }

    /** The town whose army this player commands (it leads it, or fights for it), or null. */
    @Nullable
    public static UUID commandsFor(ServerPlayer p) {
        UUID led = PlayerLeader.townLedBy(p.getUUID());
        if (led != null && !Companies.of(led).isEmpty()) return led;
        UUID side = Armies.sideOf(p);
        if (side != null) return side;
        if (led != null) return led;
        return null;
    }

    /** A player's order to a company: checked, given, and its words (or why not). */
    public static String order(ServerPlayer p, String companyId, Companies.Order o, @Nullable BlockPos at, boolean fire) {
        Companies.Company c = Companies.byId(companyId);
        if (c == null) return "No company " + companyId + " in the field.";
        String why = mayCommand(p, c);
        if (why != null) return "Not yours: " + why + ".";
        String bad = unfit(c, o, at);
        if (bad != null) return bad;
        ServerLevel level = p.serverLevel();
        c.fireArrows = o == Companies.Order.VOLLEY && fire;
        if (c.fireArrows && !WarSafety.fire()) {
            c.fireArrows = false;
        }
        String said = Companies.order(level, c, o, at, null, "player:" + p.getGameProfile().getName());
        note(c.town, "order", p.getGameProfile().getName() + " ordered " + c.name() + " to " + o.words);
        return said + (o == Companies.Order.VOLLEY && fire && !c.fireArrows ? " (unlit: fire arrows are off in the config)" : "");
    }

    /** Why this company cannot take this order (null: it can). */
    @Nullable
    public static String unfit(Companies.Company c, Companies.Order o, @Nullable BlockPos at) {
        if (c.spirit == Companies.Spirit.ROUTED) return c.name() + " is running for home and hears no orders.";
        boolean needsPlace = o == Companies.Order.MOVE || o == Companies.Order.VOLLEY || o == Companies.Order.FALL_BACK || o == Companies.Order.FIRE_AT;
        if (needsPlace && at == null) return "That order wants a place: point the War Banner at it, or pick it on the map.";
        if (o == Companies.Order.VOLLEY && c.kind != Companies.Kind.ARCHERS) return "Only archers loose volleys; " + c.name() + " are " + c.kind.words + ".";
        if ((o == Companies.Order.DEPLOY || o == Companies.Order.FIRE_AT) && c.kind != Companies.Kind.ENGINEERS) return "Only the engineers deploy siege works and engines.";
        if (o == Companies.Order.FIRE_AT && SiegeWorks.of(c.town) == null) return "No siege in hand: the engines are deployed before a wall.";
        if (o == Companies.Order.FIRE_AT && SiegeWorks.of(c.town).engines.isEmpty()) return "No engines in the field: the town had none built for this war (its carpenters build them at war, once it knows Siege Engines).";
        if (o == Companies.Order.DEPLOY && SiegeWorks.of(c.town) == null) return "Nothing to deploy to: the engineers' works are for a siege.";
        if (o == Companies.Order.VOLLEY && at != null) {
            double dx = at.getX() + 0.5 - c.x, dz = at.getZ() + 0.5 - c.z;
            if (dx * dx + dz * dz > 110 * 110) return "Out of bowshot: " + (int) Math.sqrt(dx * dx + dz * dz) + " blocks, and a war bow carries a hundred and ten.";
        }
        return null;
    }

    /** A player joins a company to fight in its ranks (and lead it): a citizen of its town, or hired. */
    public static String join(ServerPlayer p, String companyId) {
        Companies.Company c = Companies.byId(companyId);
        if (c == null) return "No company " + companyId + " in the field.";
        UUID side = Armies.sideOf(p);
        if (side != null && !side.equals(c.town)) return "You fight for " + Villages.name(side) + ".";
        if (side == null && !com.jrpetty.mcassistant.village.Ledger.citizen(c.town, p.getUUID()) && !p.hasPermissions(2)
            && !PlayerLeader.leads(c.town, p.getUUID())) {
            return "Only a citizen of " + Villages.name(c.town) + " (or one hired by its Captain) may join its ranks.";
        }
        for (Companies.Company o : Companies.all()) o.players.remove(p.getUUID());
        Armies.volunteer(p, c.town);
        c.players.add(p.getUUID());
        note(c.town, "join", p.getGameProfile().getName() + " joined " + c.name());
        return "You fall in with " + c.name() + ". You may give it orders, and you fight beside it.";
    }

    // ------------------------------------------------------------------ a player leader's council of war

    /** Why this player may not put a war with that town to its council (null: it may), and the decision it would put. */
    @Nullable
    static String whyNoCouncil(ServerLevel level, ServerPlayer p, UUID rival) {
        UUID town = PlayerLeader.townLedBy(p.getUUID());
        if (town == null) return "only a town's leader calls a council of war";
        Villages.Village us = Villages.get(town), them = Villages.get(rival);
        if (us == null || them == null) return "no such town";
        WarAndPeace.Decision d = WarAndPeace.weigh(level, us, them, level.getDayTime() / 24000L);
        if (d.go()) return null;
        // The leader's own word stands in for the elder's temper and its reading of the odds; nothing else is waived.
        String why = d.why();
        if (why.contains("a dove does not go to war") || why.contains("the odds are against us") || why.contains("much the stronger")) return null;
        return why;
    }

    /**
     * The leader puts a war with that town to the council: the council of war called to the hall (WarAndPeace), where the
     * town's own way decides it (the vote, the ultimatum, the herald). The leader's word stands in for the elder's temper;
     * a real grievance, a feud and no treaty in force are still wanted. Its words.
     */
    public static String council(ServerPlayer p, String rivalId) {
        ServerLevel level = p.serverLevel();
        UUID rival;
        try {
            rival = UUID.fromString(rivalId);
        } catch (IllegalArgumentException e) {
            return "No such town.";
        }
        String why = whyNoCouncil(level, p, rival);
        if (why != null) return "No council: " + why + ".";
        UUID town = PlayerLeader.townLedBy(p.getUUID());
        Villages.Village us = Villages.get(town), them = Villages.get(rival);
        long day = level.getDayTime() / 24000L;
        WarAndPeace.Decision d = WarAndPeace.weigh(level, us, them, day);
        WarAndPeace.Pick g = WarAndPeace.goalFor(level, us, them, day);
        WarAndPeace.Decision put = new WarAndPeace.Decision(true, p.getGameProfile().getName() + ", the leader, put it to the council: " + d.why(), d.hawk(),
            d.ours(), d.theirs(), d.allies(), g.goal(), g.amount(), g.text());
        WarAndPeace.callCouncil(level, us, them, day, put, Boolean.TRUE);
        note(town, "council", p.getGameProfile().getName() + " called a council of war on " + Villages.name(rival));
        return "The council of war is called to the hall on " + Villages.name(rival) + ": the town's own way decides it. The bill, if it comes to it: "
            + WarChest.bill(level, us, WarChest.musterSize(town)).line() + ".";              // [warcommand] the cost before the muster
    }

    /** The leader's rivals for the War Banner's page: each town near, how they stand, whether a council may be called. */
    static ListTag rivals(ServerPlayer p) {
        ListTag out = new ListTag();
        UUID town = PlayerLeader.townLedBy(p.getUUID());
        if (town == null) town = commandsFor(p);
        if (town == null) return out;
        for (Villages.Village o : Diplomacy.neighboursOf(town)) {
            CompoundTag k = new CompoundTag();
            k.putString("id", o.id().toString());
            k.putString("name", Villages.name(o.id()));
            k.putInt("relation", com.jrpetty.mcassistant.village.Ledger.relation(town, o.id()));
            k.putString("gov", Government.of(o.id()).words);
            k.putBoolean("war", Wars.atWar(town, o.id()));
            String why = whyNoCouncil(p.serverLevel(), p, o.id());
            k.putString("why", why == null ? "" : why);
            out.add(k);
            if (out.size() >= 8) break;
        }
        return out;
    }

    // ------------------------------------------------------------------ the Captain

    private static final Map<UUID, Long> LAST_LOOK = new ConcurrentHashMap<>();

    /** The army's Captain looks its companies over, and orders those no player has, by its own character. */
    static void captain(ServerLevel level, UUID town, List<Companies.Company> cos) {
        long now = level.getGameTime();
        tick(now);
        Long last = LAST_LOOK.get(town);
        if (last != null && now - last < CAPTAIN_EVERY) return;
        LAST_LOOK.put(town, now);
        UUID foeTown = WarBar.enemyOf(town);
        if (foeTown != null && WarBar.ceasefire(town, foeTown, now)) return;     // [warcommand] a ceasefire: nobody ordered at anybody
        WarOrders.beat(level, town, cos);                                          // [warcommand] the commander's orders kept up first
        if (Boolean.FALSE.equals(captainsForTests)) return;
        Campaigns.Campaign cp = Campaigns.ofTown(town);
        boolean battle = Companies.inBattle(town);
        BattleModel.Phase phase = battle ? cp.battle.phase() : null;
        boolean assault = cp != null && (cp.stage == Campaigns.Stage.SIEGE_CAMP || cp.stage == Campaigns.Stage.ASSAULT);
        boolean free = cp == null || cp.staged >= 0 || assault;                   // no conductor and no march: the Captain has all of them
        for (Companies.Company c : cos) {
            if (c.spirit == Companies.Spirit.ROUTED || c.orderedBy.startsWith("player:") || c.orderedBy.startsWith("duty:")) continue;   // [warcommand] a duty of its own
            Companies.Company foe = Companies.nearestEnemy(c);
            if (foe == null) continue;
            double dx = foe.x - c.x, dz = foe.z - c.z, d = Math.sqrt(dx * dx + dz * dz);
            if (d > IN_REACH) continue;
            if (battle) {
                if (c.kind == Companies.Kind.CAVALRY) cavalry(level, c, foe, d, phase);
                continue;
            }
            if (!free) continue;
            switch (c.kind) {
                case ARCHERS -> {
                    if (c.order != Companies.Order.VOLLEY || c.target == null || c.target.distSqr(BlockPos.containing(foe.x, c.target.getY(), foe.z)) > 36) {
                        BlockPos at = BlockPos.containing(foe.x, Companies.groundY(level, foe.x, foe.z), foe.z);
                        Companies.order(level, c, Companies.Order.VOLLEY, at, null, "the Captain");
                        c.fireArrows = assault && c.style != Companies.Style.CAUTIOUS && WarSafety.fire() && SiegeWorks.of(c.town) != null;
                    }
                }
                case CAVALRY -> cavalry(level, c, foe, d, BattleModel.Phase.ADVANCE);
                case SHIELDS, PIKES, MILITIA -> foot(level, c, foe, d);
                default -> { }
            }
        }
        if (assault && WarOrders.of(town).siege() != WarOrders.Order.BLOCKADE) siege(level, town, cos);   // [warcommand] a blockade sends nobody up the wall
    }

    /** The cavalry: the reckless charge at once; the cunning go wide round the flank first; the rest wait for the lines to meet. */
    static void cavalry(ServerLevel level, Companies.Company c, Companies.Company foe, double d, @Nullable BattleModel.Phase phase) {
        if (c.order == Companies.Order.CHARGE) return;
        boolean met = phase != null && phase.ordinal() >= BattleModel.Phase.CLASH.ordinal();
        switch (c.style) {
            case RECKLESS -> {
                if (phase == null || phase.ordinal() >= BattleModel.Phase.ADVANCE.ordinal()) {
                    Companies.order(level, c, Companies.Order.CHARGE, null, foe.id, "the Captain");
                    note(c.town, "charge", c.name() + " charged " + foe.name());
                }
            }
            case CUNNING -> {
                double rx = -foe.fz, rz = foe.fx;
                BlockPos flank = BlockPos.containing(foe.x + rx * 14 - foe.fx * 6, 0, foe.z + rz * 14 - foe.fz * 6);
                double fx = flank.getX() - c.x, fz = flank.getZ() - c.z;
                if (c.order != Companies.Order.MOVE && fx * fx + fz * fz > 16) Companies.order(level, c, Companies.Order.MOVE, flank, null, "the Captain");
                else if (fx * fx + fz * fz <= 16 || met) {
                    Companies.order(level, c, Companies.Order.CHARGE, null, foe.id, "the Captain");
                    note(c.town, "charge", c.name() + " came round the flank and charged " + foe.name());
                }
            }
            default -> {
                if (met || phase == null && d < 24) {
                    Companies.order(level, c, Companies.Order.CHARGE, null, foe.id, "the Captain");
                    note(c.town, "charge", c.name() + " charged " + foe.name());
                }
            }
        }
    }

    /** The foot, by the Captain's character. */
    static void foot(ServerLevel level, Companies.Company c, Companies.Company foe, double d) {
        if (c.reserve && c.style == Companies.Style.CUNNING && c.morale > 30) return;     // kept back
        switch (c.style) {
            case RECKLESS -> {
                if (d < 36 && c.order != Companies.Order.CHARGE) Companies.order(level, c, Companies.Order.CHARGE, null, foe.id, "the Captain");
            }
            case CAUTIOUS -> {
                if (c.spirit == Companies.Spirit.SHAKEN && c.order != Companies.Order.FALL_BACK) {
                    BlockPos back = BlockPos.containing(c.x - c.fx * 10, 0, c.z - c.fz * 10);
                    Companies.order(level, c, Companies.Order.FALL_BACK, back, null, "the Captain");
                } else if (c.order != Companies.Order.HOLD && c.order != Companies.Order.FALL_BACK) {
                    Companies.order(level, c, Companies.Order.HOLD, null, null, "the Captain");
                } else if (d < 6 && c.order == Companies.Order.HOLD && c.kind != Companies.Kind.SHIELDS) {
                    Companies.order(level, c, Companies.Order.CHARGE, null, foe.id, "the Captain");
                }
            }
            default -> {
                if (d > 14 && c.order != Companies.Order.MOVE) {
                    double ux = (foe.x - c.x) / d, uz = (foe.z - c.z) / d;
                    BlockPos to = BlockPos.containing(foe.x - ux * 12, 0, foe.z - uz * 12);
                    Companies.order(level, c, Companies.Order.MOVE, to, null, "the Captain");
                } else if (d <= 14 && c.order != Companies.Order.CHARGE) {
                    Companies.order(level, c, Companies.Order.CHARGE, null, foe.id, "the Captain");
                }
            }
        }
    }

    /** Before a wall: the assault up the works once they are ready; the garrison's sally. */
    static void siege(ServerLevel level, UUID town, List<Companies.Company> cos) {
        SiegeWorks.Siege s = SiegeWorks.of(town);
        if (s != null && !SiegeWorks.climbs(s).isEmpty()) {
            for (Companies.Company c : cos) {
                if (!c.kind.melee() || c.kind == Companies.Kind.CAVALRY || c.order == Companies.Order.DEPLOY || c.orderedBy.startsWith("player:") || c.orderedBy.startsWith("duty:")) continue;
                if (SiegeWorks.assault(level, s, c) > 0) {
                    note(town, "assault", c.name() + " went up the siege works");
                    note(s.defender, "assault", "the enemy is coming up the wall");
                    break;
                }
            }
        }
        SiegeWorks.Siege against = SiegeWorks.against(town);
        if (against != null && against.sallyAt < 0) {
            Companies.Company best = null;
            for (Companies.Company c : cos) if (c.kind.melee() && c.kind != Companies.Kind.CAVALRY && c.style != Companies.Style.CAUTIOUS && (best == null || c.standing() > best.standing())) best = c;
            Companies.Company eng = null;
            for (Companies.Company c : Companies.of(against.attacker)) if (c.kind == Companies.Kind.ENGINEERS) eng = c;
            if (best != null && eng != null && best.standing() >= eng.standing() + 2) {
                SiegeWorks.sally(level, against, best, BlockPos.containing(eng.x, 0, eng.z));
            }
        }
    }

    // ------------------------------------------------------------------ the War Banner's screen

    /** The War Banner's page for this player: the field round it, every company on it, and what it may order. */
    public static CompoundTag screen(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        CompoundTag t = new CompoundTag();
        UUID mine = commandsFor(p);
        List<Companies.Company> cos = new ArrayList<>();
        double cx = p.getX(), cz = p.getZ();
        Companies.Company nearest = null;
        double nd = Double.MAX_VALUE;
        for (Companies.Company c : Companies.all()) {
            double dx = c.x - p.getX(), dz = c.z - p.getZ(), d = dx * dx + dz * dz;
            if (d > 200 * 200) continue;
            cos.add(c);
            if (d < nd && (mine == null || c.town.equals(mine))) { nd = d; nearest = c; }
        }
        if (nearest != null) {
            // The map's middle: between our companies and theirs.
            double sx = 0, sz = 0;
            for (Companies.Company c : cos) { sx += c.x; sz += c.z; }
            cx = sx / cos.size();
            cz = sz / cos.size();
        }
        int half = 48;
        t.putInt("cx", (int) Math.floor(cx));
        t.putInt("cz", (int) Math.floor(cz));
        t.putInt("half", half);
        t.put("ground", ground(level, (int) Math.floor(cx), (int) Math.floor(cz), half, 2));
        t.putString("mine", mine == null ? "" : mine.toString());
        t.putString("mineName", mine == null ? "" : Villages.name(mine));
        String status;
        if (cos.isEmpty()) status = "No army in the field near you. Companies appear here when a town you lead or fight for musters.";
        else if (mine == null) status = "You command no army here: lead a town, or join one of its companies, to give orders.";
        else status = Villages.name(mine) + "'s army: " + (int) cos.stream().filter(c -> c.town.equals(mine)).count() + " companies. Pick one, then an order.";
        t.putString("status", status);
        ListTag list = new ListTag();
        for (Companies.Company c : cos) {
            CompoundTag k = new CompoundTag();
            k.putString("id", c.id);
            k.putString("name", c.name());
            k.putString("kind", c.kind.name());
            k.putString("mark", c.kind.mark);
            k.putBoolean("ours", c.town.equals(mine));
            k.putDouble("x", c.x);
            k.putDouble("z", c.z);
            k.putDouble("fx", c.fx);
            k.putDouble("fz", c.fz);
            k.putDouble("gx", c.gx);
            k.putDouble("gz", c.gz);
            k.putInt("men", c.standing());
            k.putInt("start", c.start);
            k.putInt("morale", c.morale);
            k.putString("spirit", c.spirit.name());
            k.putString("order", c.order.words);
            k.putString("shape", c.shape.words);
            k.putString("by", c.orderedBy.startsWith("player:") ? c.orderedBy.substring(7) : c.commanded ? c.orderedBy : "the battle's line");
            k.putString("style", c.style.words);
            k.putInt("colour", colourOf(c.town));
            k.putBoolean("joined", c.players.contains(p.getUUID()));
            String why = mayCommand(p, c);
            k.putString("may", why == null ? "" : why);
            ListTag no = new ListTag();
            for (Companies.Order o : Companies.Order.values()) {
                String u = why != null ? why : unfit(c, o, o == Companies.Order.HOLD || o == Companies.Order.CHARGE || o == Companies.Order.REJOIN || o == Companies.Order.DEPLOY
                    ? null : BlockPos.containing(c.x, 64, c.z));
                no.add(StringTag.valueOf(u == null ? "" : u));
            }
            k.put("unfit", no);
            list.add(k);
        }
        t.put("companies", list);
        t.put("works", works(level, cx, cz, half, mine));
        ListTag news = new ListTag();
        if (mine != null) for (News n : news(mine)) news.add(StringTag.valueOf(n.text));
        t.put("news", news);
        t.put("past", PastWars.page(pastTown(p, mine)));
        // [warcommand] The commander's page and the pay chest: the army's orders, and what the war costs the town.
        UUID led = PlayerLeader.townLedBy(p.getUUID());
        t.put("command", WarOrders.page(level, mine != null ? mine : led));
        t.put("chest", WarChest.page(level, led != null ? led : mine, p.getUUID()));
        t.put("rivals", rivals(p));
        return t;
    }

    /** The board's War room page for a town: its army's companies and its enemies' on the map, the news, its past wars. */
    public static CompoundTag boardPage(ServerLevel level, Villages.Village v) {
        CompoundTag t = new CompoundTag();
        UUID town = v.id();
        List<Companies.Company> cos = new ArrayList<>(Companies.of(town));
        for (UUID e : Wars.enemies(town)) cos.addAll(Companies.of(e));
        double cx = v.centre().getX(), cz = v.centre().getZ();
        if (!cos.isEmpty()) {
            double sx = 0, sz = 0;
            for (Companies.Company c : cos) { sx += c.x; sz += c.z; }
            cx = sx / cos.size();
            cz = sz / cos.size();
        }
        int half = 48;
        t.putInt("cx", (int) Math.floor(cx));
        t.putInt("cz", (int) Math.floor(cz));
        t.putInt("half", half);
        t.put("ground", ground(level, (int) Math.floor(cx), (int) Math.floor(cz), half, 3));
        t.putString("mine", town.toString());
        t.putString("mineName", Villages.name(town));
        ListTag list = new ListTag();
        for (Companies.Company c : cos) {
            CompoundTag k = new CompoundTag();
            k.putString("id", c.id);
            k.putString("name", c.name());
            k.putString("kind", c.kind.name());
            k.putString("mark", c.kind.mark);
            k.putBoolean("ours", c.town.equals(town));
            k.putDouble("x", c.x);
            k.putDouble("z", c.z);
            k.putDouble("fx", c.fx);
            k.putDouble("fz", c.fz);
            k.putDouble("gx", c.gx);
            k.putDouble("gz", c.gz);
            k.putInt("men", c.standing());
            k.putInt("start", c.start);
            k.putInt("morale", c.morale);
            k.putString("spirit", c.spirit.name());
            k.putString("order", c.order.words);
            k.putString("shape", c.shape.words);
            k.putString("by", c.orderedBy.startsWith("player:") ? c.orderedBy.substring(7) : c.commanded ? c.orderedBy : "the battle's line");
            k.putInt("colour", colourOf(c.town));
            list.add(k);
        }
        t.put("companies", list);
        t.put("works", works(level, cx, cz, half, town));
        ListTag news = new ListTag();
        for (News n : news(town)) news.add(StringTag.valueOf(n.text));
        t.put("news", news);
        t.putString("status", cos.isEmpty() ? "No army in the field. When the town musters, its companies show here, with the enemy's; the War Banner gives them orders."
            : Villages.name(town) + "'s army in the field: " + Companies.of(town).size() + " companies. A War Banner gives them orders.");
        t.put("past", PastWars.page(town));
        return t;
    }

    /**
     * The siege engines and the siege works on the map: every engine in the field near (whose, which, how it stands, its
     * shot and its crew), each siege's tower, ladders up, its mine, and the breaches in the wall.
     */
    static ListTag works(ServerLevel level, double cx, double cz, int half, @Nullable UUID mine) {
        ListTag out = new ListTag();
        double reach = half * 1.5;
        for (com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity e : com.jrpetty.mcassistant.entity.siege.SiegeApi.near(level, new net.minecraft.world.phys.Vec3(cx, 64, cz), reach * 4)) {
            if (Math.abs(e.getX() - cx) > reach || Math.abs(e.getZ() - cz) > reach) continue;
            CompoundTag k = new CompoundTag();
            var kind = e.kind();
            k.putString("type", "engine");
            k.putString("mark", switch (kind) { case TREBUCHET -> "t"; case MANGONEL -> "m"; case BALLISTA -> "b"; case CANNON -> "c"; default -> "r"; });
            UUID town = e.town();
            k.putBoolean("ours", town != null && town.equals(mine));
            k.putInt("colour", town == null ? 0x8A6A3A : colourOf(town));
            k.putDouble("x", e.getX());
            k.putDouble("z", e.getZ());
            var st = com.jrpetty.mcassistant.entity.siege.SiegeApi.state(e);
            k.putString("state", st.name());
            k.putString("name", (town == null ? "" : Villages.name(town) + "'s ") + kind.title.toLowerCase(java.util.Locale.ROOT) + ": "
                + st.name().toLowerCase(java.util.Locale.ROOT) + ", " + com.jrpetty.mcassistant.entity.siege.SiegeApi.crewOf(e).size() + " crew"
                + (kind.throwsShot() ? ", " + com.jrpetty.mcassistant.entity.siege.SiegeApi.ammo(e) + " shot" : "")
                + (com.jrpetty.mcassistant.entity.siege.SiegeApi.status(e).isEmpty() ? "" : ". " + com.jrpetty.mcassistant.entity.siege.SiegeApi.status(e)));
            out.add(k);
        }
        for (SiegeWorks.Siege s : SiegeWorks.all()) {
            boolean ours = s.attacker.equals(mine);
            int colour = colourOf(s.attacker);
            String whose = Villages.name(s.attacker) + "'s ";
            if (s.tower != null) {
                double[] o = s.tower.origin();
                out.add(work("tower", "T", o[0], o[1], ours, colour, whose + "siege tower: " + (s.tower.bridgeDown ? "at the wall, its bridge down"
                    : s.tower.docked() ? "at the wall" : String.format(java.util.Locale.ROOT, "%.0f blocks out", s.tower.distance()))));
            }
            for (SiegeWorks.Ladder l : s.ladders) {
                BlockPos f = l.face.out(1);
                out.add(work("ladder", "H", f.getX() + 0.5, f.getZ() + 0.5, ours, colour, whose + "scaling ladder: " + (l.up() ? "up against the wall" : "being carried up")));
            }
            if (s.mine != null) {
                BlockPos f = s.mine.face.out(1);
                out.add(work(s.mine.fired ? "breach" : "mine", s.mine.fired ? "" : "o", f.getX() + 0.5, f.getZ() + 0.5, ours, colour,
                    s.mine.fired ? "a breach where the mine was fired: " + s.breachPercent + "% of the wall down" : whose + "mine: the sappers digging under the wall"));
            }
            for (BlockPos[] b : s.breaches) {
                double bx = (b[0].getX() + b[1].getX()) / 2.0 + 0.5, bz = (b[0].getZ() + b[1].getZ()) / 2.0 + 0.5;
                out.add(work("breach", "", bx, bz, ours, colour, "a breach in the wall, knocked in by the engines: a way in"));
            }
        }
        return out;
    }

    /** Tests: the works on the map round a spot. */
    public static ListTag worksForTests(ServerLevel level, double cx, double cz, int half, @Nullable UUID mine) {
        return works(level, cx, cz, half, mine);
    }

    static CompoundTag work(String type, String mark, double x, double z, boolean ours, int colour, String name) {
        CompoundTag k = new CompoundTag();
        k.putString("type", type);
        k.putString("mark", mark);
        k.putDouble("x", x);
        k.putDouble("z", z);
        k.putBoolean("ours", ours);
        k.putInt("colour", colour);
        k.putString("name", name);
        return k;
    }

    /** The town's colour (its army's field), as rgb. */
    static int colourOf(UUID town) {
        for (Companies.Company c : Companies.of(town)) {
            Armies.Army a = Companies.army(c);
            if (a != null) return WarDress.fieldOf(a).getTextureDiffuseColor() & 0xFFFFFF;   // as the army is dressed
        }
        Heraldry.Design d = Heraldry.design(town);
        net.minecraft.world.item.DyeColor c = d == null ? net.minecraft.world.item.DyeColor.BLUE : d.field();
        return c.getTextureDiffuseColor() & 0xFFFFFF;
    }

    /** The ground round a point as map colours, {@code 2*half/step} square, row by row (for the War Banner's map). */
    static int[] groundColours(ServerLevel level, int cx, int cz, int half, int step) {
        int n = 2 * half / step;
        int[] out = new int[n * n];
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int x = cx - half + i * step, z = cz - half + j * step;
                if (!Arrived.here(level, x >> 4, z >> 4)) { out[j * n + i] = 0x404040; continue; }
                int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
                BlockPos p = new BlockPos(x, y, z);
                MapColor mc = level.getBlockState(p).getMapColor(level, p);
                int rgb = mc == null ? 0x404040 : mc.col;
                // A little shading by height against the middle, as a map is shaded.
                int shade = Math.max(-24, Math.min(24, (y - 64) * 2));
                out[j * n + i] = shadeRgb(rgb, shade);
            }
        }
        return out;
    }

    static int shadeRgb(int rgb, int by) {
        int r = Math.max(0, Math.min(255, (rgb >> 16 & 255) + by)), g = Math.max(0, Math.min(255, (rgb >> 8 & 255) + by)), b = Math.max(0, Math.min(255, (rgb & 255) + by));
        return r << 16 | g << 8 | b;
    }

    static CompoundTag ground(ServerLevel level, int cx, int cz, int half, int step) {
        CompoundTag t = new CompoundTag();
        t.putIntArray("rgb", groundColours(level, cx, cz, half, step));
        t.putInt("n", 2 * half / step);
        return t;
    }
}
