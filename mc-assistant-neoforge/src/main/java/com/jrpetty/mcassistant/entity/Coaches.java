package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.item.CoachTicketItem;
import com.jrpetty.mcassistant.item.PressItems;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * [wpd] Getting about: the coach between two towns, the fares on the town's railway and ferry, and folk who live in one
 * town and work in the next.
 *
 * <ul>
 * <li><b>The coach line</b> is a firm (Enterprise, FeeFirms) whose takings are its fares. Its road runs to the nearest town
 *     it is joined to and at peace with (EconRegion.partners). Before its first run it has a coach built of real makings
 *     (planks, iron, leather, bought at the market in the firm's name and used) and two of the town's horses bought
 *     for it (out of the treasury's stables: their owner the firm's owner from then on, so the town's wagon leaves them
 *     be). A coach stop stands at its end of the road, and at the other once that town is about.</li>
 * <li><b>The timetable.</b> Out at eight in the morning, back at five. Each day it runs, its horses eat (wheat bought and
 *     used); unfed, it does not run, nor at war, nor without a driver (its founder or a hand, at the horses' trade).</li>
 * <li><b>Who rides.</b> Commuters (below), folk with a friend in the other town going to see them, and players with a
 *     ticket bought at the stop. Each pays its fare, out of a real purse into the line's till.</li>
 * <li><b>Commuting.</b> A grown folk of this town without work its own town needs, while the other town has a post open
 *     nobody has taken, takes it and rides out to it each day: the post filled, its wage paid by its employer there (a
 *     firm's till, or that town's treasury), two fares a day to the line. A few at most a line.</li>
 * <li><b>Fares.</b> The ferry's fare goes to its ferryman, the railway's to the town (its transport book). Both are the
 *     town's to set: its leader at the stop's page, else the council by the treasury (dearer when it is short, free when
 *     it is flush and the governing party would rather; free shows as a subsidy).</li>
 * </ul>
 */
public final class Coaches {

    private Coaches() {}

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    public static final String KIND = "coachline";
    /** A seat two coins; the coach's kit (its makings and its horses) at the town's price level, pennies. */
    public static final FeeFirms.Service SERVICE = new FeeFirms.Service("seat", "seats", 2, 2000, new Line());
    /** The timetable: out at, back at (the clock's hour). */
    public static final int OUT_HOUR = 8, BACK_HOUR = 17;
    /** Commuters a line carries at the most; horses a coach wants; a horse's price to the town, coins. */
    static final int MOST_COMMUTERS = 3, HORSES = 2, HORSE_COINS = 6;
    /** The persistent mark on a coach's horse: its line. */
    public static final String HORSE_TAG = "mca_coach_line";

    static final class Line implements FeeFirms.Kind {
        @Override
        public double wanted(ServerLevel level, Villages.Village v) {
            Villages.Village to = route(v.id());
            if (to == null) return 0;
            int ties = visitorsWanting(v.id(), to.id()).size();
            int jobs = Math.min(MOST_COMMUTERS, Math.min(openPosts(to.id()).size(), idle(v.id()).size()));
            return ties * 0.7 * 2 + jobs * 12 + Villages.headcount(v.id()) / 15.0 * 2;
        }

        @Override
        public double unitCost(ServerLevel level, UUID village) {
            return CostBook.atMarket(level, village, new ItemStack(Items.WHEAT)) * 0.5;
        }

        @Override
        public String lacks(ServerLevel level, Villages.Village v, @Nullable CompoundTag r) {
            return Coaches.lacks(level, v, r);
        }

        @Override
        public boolean everRan(CompoundTag r) {
            return r.getInt("runs") > 0;
        }

        @Override
        public void opened(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day) {
            Villages.Village to = route(v.id());
            if (to != null) {
                r.putUUID("to", to.id());
                r.putString("toName", Villages.name(to.id()));
            }
            Villages.tell(v.id(), day, b.name + " was founded: a coach to " + (to == null ? "the next town, when there is a road" : Villages.name(to.id())));
        }

        @Override
        public void morning(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day) {
            Coaches.morning(level, v, b, r, day);
        }

        @Override
        public String signLine(UUID village, Business b, CompoundTag r) {
            String to = r.getString("toName");
            return (to.isEmpty() ? "A seat " : "To " + (to.length() > 8 ? to.substring(0, 8) : to) + " ") + FeeFirms.feeOf(village, b) + "c";
        }
    }

    // ------------------------------------------------------------------ the road

    /** The town a line from here runs to: the nearest it is joined to and at peace with. */
    @Nullable
    static Villages.Village route(UUID village) {
        Villages.Village best = null;
        double near = Double.MAX_VALUE;
        for (Villages.Village o : EconRegion.partners(village)) {
            double d = EconRegion.roadBlocks(village, o.id());
            if (d < near) { near = d; best = o; }
        }
        return best;
    }

    // ------------------------------------------------------------------ the coach and its horses

    /** [fit88] What a coach line would want for that this town cannot sell it: the horses out of its stables, the coach's makings. */
    @Nullable
    static String lacks(ServerLevel level, Villages.Village v, @Nullable CompoundTag r) {
        UUID id = v.id();
        int has = r == null ? 0 : r.getList("horses", Tag.TAG_INT_ARRAY).size();
        if (has < HORSES && has + toSpare(level, v).size() < HORSES) return "two horses to pull a coach";
        if (r == null || !r.getBoolean("coach")) {
            Item planks = Press.plankAtMarket(level, id);
            if (planks == null || !FeeFirms.forSale(level, id, planks, 6)) return "the planks for a coach";
            if (!FeeFirms.forSale(level, id, Items.IRON_INGOT, 2)) return "the iron for a coach";
            if (!FeeFirms.forSale(level, id, Items.LEATHER, 2)) return "the leather for a coach";
        }
        return null;
    }

    /** The town's own horses about, grown, standing idle and no coach line's yet. */
    static List<AbstractHorse> toSpare(ServerLevel level, Villages.Village v) {
        return level.getEntitiesOfClass(AbstractHorse.class, new AABB(v.centre()).inflate(64, 16, 64),
            x -> Stables.kind(x) && Stables.ours(x, v.id()) && !x.isBaby() && !x.isVehicle() && !x.getPersistentData().contains(HORSE_TAG));
    }

    /** The coach: built of its makings (bought, used) and two horses bought of the town. True once it has both. */
    static boolean ready(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day) {
        UUID id = v.id();
        if (!r.getBoolean("coach")) {
            Item planks = Press.plankAtMarket(level, id);
            if (planks == null) { r.putString("short", "planks for the coach"); return false; }
            FeeFirms.restock(level, id, b, planks, 6);
            FeeFirms.restock(level, id, b, Items.IRON_INGOT, 2);
            FeeFirms.restock(level, id, b, Items.LEATHER, 2);
            if (FeeFirms.held(b, planks) < 6 || FeeFirms.held(b, Items.IRON_INGOT) < 2 || FeeFirms.held(b, Items.LEATHER) < 2) {
                r.putString("short", "six planks, two iron and two leather for the coach");
                return false;
            }
            FeeFirms.use(level, v, b, planks, 6);
            FeeFirms.use(level, v, b, Items.IRON_INGOT, 2);
            FeeFirms.use(level, v, b, Items.LEATHER, 2);
            r.putBoolean("coach", true);
            b.note(day, "its coach built: six planks, two iron and two leather");
            Accounts.dirty();
        }
        List<AbstractHorse> mine = horses(level, v, b);
        if (mine.size() < HORSES) {
            UUID owner = ownerOf(b);
            for (AbstractHorse h : toSpare(level, v)) {
                if (mine.size() >= HORSES) break;
                long price = Math.round(HORSE_COINS * 100L * MarketMaker.priceLevel(id));
                long paid = Businesses.payOut(level, id, b, price, day);
                Businesses.toTreasury(id, paid);
                TownBudget.in(id, "sales", paid);
                Business.Day d = b.today(day);
                d.other += price;
                b.allTime.other += price;
                h.getPersistentData().putString(HORSE_TAG, b.id);
                if (owner != null) h.setOwnerUUID(owner);
                mine.add(h);
                b.note(day, "a horse bought of the town's stables for the coach: " + Businesses.pence(price));
            }
            ListTag l = new ListTag();
            for (AbstractHorse h : mine) l.add(NbtUtils.createUUID(h.getUUID()));
            r.put("horses", l);
            Accounts.dirty();
            if (mine.size() < HORSES) { r.putString("short", HORSES + " horses (the town's stables have " + mine.size() + " to spare)"); return false; }
        }
        if (!r.contains("stop")) {
            BlockPos spot = Press.spotFor(level, b.at != null ? b.at : v.centre());
            if (spot != null) {
                level.setBlock(spot, PressItems.COACH_STOP.get().defaultBlockState(), 3);
                r.putLong("stop", spot.asLong());
            }
        }
        r.remove("short");
        return true;
    }

    /** The coach's horses, about now. */
    static List<AbstractHorse> horses(ServerLevel level, Villages.Village v, Business b) {
        return level.getEntitiesOfClass(AbstractHorse.class, new AABB(v.centre()).inflate(96, 24, 96),
            x -> x.isAlive() && b.id.equals(x.getPersistentData().getString(HORSE_TAG)));
    }

    /** Is this one of a coach line's horses (the town's wagon leaves it be)? */
    public static boolean owns(AbstractHorse h) {
        return h.getPersistentData().contains(HORSE_TAG);
    }

    @Nullable
    static UUID ownerOf(Business b) {
        for (Business.Stake s : b.owners) if (s.who() != null) return s.who();
        return null;
    }

    /** The driver: its founder at the horses' trade, else a hand. */
    @Nullable
    static VillageFolkEntity driver(UUID village, Business b, CompoundTag r) {
        if (r.hasUUID("founder")) {
            VillageFolkEntity f = Homes.loaded(village, r.getUUID("founder"));
            if (f != null && f.isAlive() && Enterprise.employerOf(village, f) == b) return f;
        }
        for (VillageFolkEntity h : Enterprise.hands(village, b)) return h;
        return null;
    }

    // ------------------------------------------------------------------ the day

    /** The line's day: fed, driven, its commuters out and back (and paid), its visitors carried, all at the fare. */
    static void morning(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day) {
        UUID id = v.id();
        if (r.getLong("ranDay") == day) return;
        if (!ready(level, v, b, r, day)) return;
        Villages.Village to = r.hasUUID("to") ? Villages.get(r.getUUID("to")) : null;
        if (to == null) {
            to = route(id);
            if (to == null) { r.putString("state", "no road to run on"); return; }
            r.putUUID("to", to.id());
            r.putString("toName", Villages.name(to.id()));
        }
        if (Wars.atWar(id, to.id())) { r.putString("state", "stopped: the towns are at war"); endCommutes(level, v, b, r, day, "the coach stopped for the war"); return; }
        VillageFolkEntity driver = driver(id, b, r);
        if (driver == null) { r.putString("state", "no driver"); return; }
        FeeFirms.restock(level, id, b, Items.WHEAT, 4);
        if (FeeFirms.use(level, v, b, Items.WHEAT, 2) < 1) { r.putString("state", "the horses unfed: no run"); b.note(day, "no run: nothing to feed the horses"); return; }
        r.putLong("ranDay", day);
        int fare = FeeFirms.feeOf(id, b);
        // Yesterday's commuters paid for their day's work; new ones taken on.
        payCommuters(level, v, to, b, r, day);
        takeCommuters(level, v, to, b, r, day);
        int out = 0, back = 0, coins = 0;
        List<String> who = new ArrayList<>();
        for (Tag x : r.getList("commuters", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            VillageFolkEntity f = Homes.loaded(id, c.getUUID("folk"));
            if (f == null || !f.isAlive()) continue;
            if (FeeFirms.chargeFolk(level, b, f, fare, "seat", 1)) { out++; coins += fare; who.add(f.displayNameCap()); }
            if (FeeFirms.chargeFolk(level, b, f, fare, "seat", 1)) { back++; coins += fare; }
            c.putLong("rode", day);
        }
        int visitors = 0;
        for (VillageFolkEntity f : visitorsWanting(id, to.id())) {
            if (visitors >= 4) break;
            if (Math.floorMod(f.getUUID().hashCode() + day * 13, 3) != 0 || f.purse() < 2 * fare + 2) continue;
            if (!FeeFirms.chargeFolk(level, b, f, fare, "seat", 1)) continue;
            FeeFirms.chargeFolk(level, b, f, fare, "seat", 1);
            visitors++;
            out++;
            back++;
            coins += 2 * fare;
            who.add(f.displayNameCap());
            f.brain("rode the coach to " + Villages.name(to.id()) + " to see a friend, and back");
            f.persona().remember(day, "I took the coach to " + Villages.name(to.id()) + " to see a friend", 1);
        }
        Accounts.add(r, "runs", 2);
        Accounts.add(r, "riders", out + back);
        CompoundTag log = new CompoundTag();
        log.putLong("day", day);
        log.putInt("out", out);
        log.putInt("back", back);
        log.putInt("coins", coins);
        log.putInt("visitors", visitors);
        log.putString("who", String.join(", ", who.subList(0, Math.min(4, who.size()))));
        r.put("last", log);
        r.putString("state", "running: out at " + OUT_HOUR + ", back at " + BACK_HOUR);
        driver.brain("drove the coach to " + Villages.name(to.id()) + " and back: " + (out + back) + " fares");
        LOG.info("[MCA-COACH] {}: {} to {}: {} out, {} back, {}c ({} commuters, {} visitors)", Villages.name(id), b.name, Villages.name(to.id()), out, back, coins,
            r.getList("commuters", Tag.TAG_COMPOUND).size(), visitors);
        Accounts.dirty();
    }

    /** Folk of here with a friend there (one they are fond of), who might ride out to see them. */
    static List<VillageFolkEntity> visitorsWanting(UUID here, UUID there) {
        Set<UUID> theirs = new HashSet<>();
        for (AssistantEntity a : Villages.folkOf(there)) if (a instanceof VillageFolkEntity f && f.isAlive()) theirs.add(f.getUUID());
        List<VillageFolkEntity> out = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(here)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || !f.isAlive()) continue;
            for (Map.Entry<UUID, Social.Bond> e : f.life().bonds.entrySet()) {
                if (e.getValue().affinity >= Social.FRIEND && theirs.contains(e.getKey())) { out.add(f); break; }
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ commuting

    /** The other town's open posts nobody has taken. */
    static List<LabourBook.Vacancy> openPosts(UUID there) {
        List<LabourBook.Vacancy> out = new ArrayList<>();
        LabourBook.Town tw = LabourBook.peek(there);
        if (tw == null) return out;
        for (LabourBook.Vacancy vac : tw.vacancies) if (vac.state == LabourBook.State.OPEN && vac.openings > 0) out.add(vac);
        return out;
    }

    /** Grown folk of this town its own work can spare: no trade, or one with hands over; not already commuting. */
    static List<VillageFolkEntity> idle(UUID here) {
        List<VillageFolkEntity> out = new ArrayList<>();
        for (AssistantEntity a : Villages.folkOf(here)) {
            if (!(a instanceof VillageFolkEntity f) || f.isBaby() || !f.isAlive() || f.isHired() || f.isShowcase() || f.isElder()) continue;
            if (f.ageYears() < 16 || f.ageYears() > 64 || Enterprise.employerOf(here, f) != null || Enterprise.ownsAny(here, f.getUUID())) continue;
            AssistantEntity.StationTask t = f.stationTask();
            if (t == AssistantEntity.StationTask.NONE || Villages.overStaffed(here, t)) out.add(f);
        }
        return out;
    }

    static boolean commutes(UUID here, UUID folk) {
        for (Business b : FeeFirms.firms(here, KIND)) {
            CompoundTag r = FeeFirms.record(here, b);
            if (r == null) continue;
            for (Tag x : r.getList("commuters", Tag.TAG_COMPOUND)) if (((CompoundTag) x).getUUID("folk").equals(folk)) return true;
        }
        return false;
    }

    /** Is this folk a commuter on some line of its town? (Its card, the tests.) */
    public static boolean commuter(VillageFolkEntity f) {
        return f.ownerId() != null && commutes(f.ownerId(), f.getUUID());
    }

    /** A folk of here takes an open post there, as long as the line has room: the post filled, its rides from tomorrow. */
    static void takeCommuters(ServerLevel level, Villages.Village v, Villages.Village to, Business b, CompoundTag r, long day) {
        ListTag l = r.getList("commuters", Tag.TAG_COMPOUND);
        if (l.size() >= MOST_COMMUTERS) return;
        List<LabourBook.Vacancy> posts = openPosts(to.id());
        if (posts.isEmpty()) return;
        int fare = FeeFirms.feeOf(v.id(), b);
        LabourBook.Town tw = LabourBook.town(to.id());
        for (VillageFolkEntity f : idle(v.id())) {
            if (l.size() >= MOST_COMMUTERS || posts.isEmpty()) break;
            if (commutes(v.id(), f.getUUID())) continue;
            LabourBook.Vacancy vac = posts.get(0);
            if (vac.wage <= 2 * fare) { posts.remove(0); continue; }        // not worth the fares
            CompoundTag c = new CompoundTag();
            c.putUUID("folk", f.getUUID());
            c.putString("name", f.displayNameCap());
            c.putString("employer", vac.employer);
            c.putString("employerName", vac.employerName.isEmpty() ? "the town" : vac.employerName);
            c.putString("trade", vac.trade);
            c.putInt("wage", vac.wage);
            c.putLong("since", day);
            c.putLong("rode", day);
            l.add(c);
            vac.openings--;
            if (vac.openings <= 0) LabourMarket.close(tw, vac, day, LabourBook.State.FILLED, "a commuter from " + Villages.name(v.id()));
            LabourBook.changed();
            if (vac.openings <= 0) posts.remove(0);
            f.brain("took a post at " + c.getString("employerName") + " in " + Villages.name(to.id()) + ": " + vac.wage + "c a day, the coach both ways");
            f.persona().remember(day, "I took work in " + Villages.name(to.id()) + ", riding the coach there each day", 3);
            FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), "Work in " + Villages.name(to.id()) + ". The coach leaves at eight. So do I.",
                "I've a post in " + Villages.name(to.id()) + ". Two fares a day, but it pays.", "There's work in " + Villages.name(to.id()) + " and none here for me. I'll ride.",
                "Commuting. That's what they call it, apparently.", "Eight o'clock coach to " + Villages.name(to.id()) + ". Every day. Wish me luck.",
                "The pay's better over the road. The bench on the coach is not."));
            Villages.tell(v.id(), day, f.displayNameCap() + " took work in " + Villages.name(to.id()) + ", riding " + b.name + " each day");
        }
        r.put("commuters", l);
        Accounts.dirty();
    }

    /** Each commuter's wage for the day it rode, paid by its employer there (a firm's till, or that town's treasury). */
    static void payCommuters(ServerLevel level, Villages.Village v, Villages.Village to, Business b, CompoundTag r, long day) {
        ListTag l = r.getList("commuters", Tag.TAG_COMPOUND);
        ListTag keep = new ListTag();
        for (Tag x : l) {
            CompoundTag c = (CompoundTag) x;
            VillageFolkEntity f = Homes.loaded(v.id(), c.getUUID("folk"));
            if (f == null || !f.isAlive()) continue;
            if (c.getLong("rode") >= day || c.getLong("paid") >= c.getLong("rode")) { keep.add(c); continue; }
            int wage = c.getInt("wage");
            long got = 0;
            String emp = c.getString("employer");
            Business eb = emp.startsWith("firm:") ? Businesses.of(to.id(), emp.substring(5)) : null;
            if (eb != null && eb.open && !eb.town()) {
                got = Businesses.payOut(level, to.id(), eb, wage * 100L, day);
                Business.Day d = eb.today(day);
                d.wages += got;
                eb.allTime.wages += got;
            } else if (eb == null && !emp.startsWith("firm:")) {
                got = Businesses.fromTreasury(to.id(), wage * 100L);
                TownBudget.spent(to.id(), Accounts.Dept.HALL, got, 0);        // the town's own post, paid out of its treasury
            }
            int coins = (int) (got / 100);
            if (got % 100 > 0) {
                if (eb != null) eb.till += got % 100; else Businesses.toTreasury(to.id(), got % 100);
            }
            if (coins > 0) {
                f.earn(coins);
                CoinCensus.flow(to.id(), CoinCensus.Flow.VISITOR_OUT, coins);
                CoinCensus.flow(v.id(), CoinCensus.Flow.VISITOR_IN, coins);
                Accounts.add(c, "earned", coins);
            }
            c.putLong("paid", c.getLong("rode"));
            if (eb == null && emp.startsWith("firm:")) {
                f.brain("its post in " + Villages.name(to.id()) + " went with the firm: no more commuting");
                continue;
            }
            keep.add(c);
        }
        r.put("commuters", keep);
        Accounts.dirty();
    }

    static void endCommutes(ServerLevel level, Villages.Village v, Business b, CompoundTag r, long day, String why) {
        ListTag l = r.getList("commuters", Tag.TAG_COMPOUND);
        if (l.isEmpty()) return;
        for (Tag x : l) {
            VillageFolkEntity f = Homes.loaded(v.id(), ((CompoundTag) x).getUUID("folk"));
            if (f != null) f.brain("lost its post over the road: " + why);
        }
        r.put("commuters", new ListTag());
        Accounts.dirty();
    }

    // ------------------------------------------------------------------ players: the ticket and the ride

    /** The line whose stop stands here (either end), with the town it belongs to, or null. */
    @Nullable
    public static Object[] lineAt(ServerLevel level, BlockPos at) {
        for (Villages.Village v : Villages.every()) {
            for (Business b : FeeFirms.firms(v.id(), KIND)) {
                CompoundTag r = FeeFirms.record(v.id(), b);
                if (r == null) continue;
                if (r.getLong("stop") == at.asLong() && r.contains("stop")) return new Object[]{ v, b, Boolean.TRUE };
                if (r.getLong("farStop") == at.asLong() && r.contains("farStop")) return new Object[]{ v, b, Boolean.FALSE };
            }
        }
        return null;
    }

    /** A ticket at the stop: the fare out of the player's pocket into the line's till, the ticket in hand. */
    public static String ticket(ServerLevel level, ServerPlayer p, UUID village, Business b, boolean outbound) {
        CompoundTag r = FeeFirms.record(village, b);
        if (r == null || !r.hasUUID("to")) return "!This line has no road to run on yet.";
        int fare = FeeFirms.feeOf(village, b);
        String here = Villages.name(village), there = r.getString("toName");
        if (FeeFirms.chargePlayer(level, b, p, fare, "seat", 1, "a coach ticket on " + b.name) <= 0) return "!A ticket is " + fare + "c.";
        ItemStack t = CoachTicketItem.of(b.id, b.name, outbound ? here : there, outbound ? there : here, Businesses.today(level));
        if (!p.getInventory().add(t)) p.drop(t, false);
        return "One to " + (outbound ? there : here) + ". " + fare + "c. The coach goes out at " + OUT_HOUR + " and back at " + BACK_HOUR + ".";
    }

    /**
     * Aboard with a ticket for this line: the ticket handed over, the ride (a few hours on a hard bench, told), and off at
     * the far stop (that town's heart when its stop is not up yet). What the player is told.
     */
    public static String board(ServerLevel level, ServerPlayer p, UUID village, Business b, boolean outbound) {
        CompoundTag r = FeeFirms.record(village, b);
        if (r == null || !r.hasUUID("to")) return "!No coach on this line yet.";
        if (!r.getString("state").startsWith("running")) return "!The coach isn't running: " + (r.getString("state").isEmpty() ? r.getString("short") : r.getString("state")) + ".";
        int slot = -1;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(PressItems.COACH_TICKET.get()) && b.id.equals(CoachTicketItem.ticketOf(s).getString("line"))) { slot = i; break; }
        }
        if (slot < 0) return "!You'll want a ticket first.";
        Villages.Village dest = outbound ? Villages.get(r.getUUID("to")) : Villages.get(village);
        if (dest == null) return "!The other end of the line is not there any more.";
        p.getInventory().getItem(slot).shrink(1);
        BlockPos to;
        if (outbound && r.contains("farStop")) to = BlockPos.of(r.getLong("farStop")).above();
        else if (!outbound && r.contains("stop")) to = BlockPos.of(r.getLong("stop")).above();
        else to = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, dest.centre().offset(2, 0, 2));
        Accounts.add(r, "riders", 1);
        Accounts.add(r, "playerRides", 1);
        Accounts.dirty();
        p.teleportTo(level, to.getX() + 0.5, to.getY(), to.getZ() + 0.5, p.getYRot(), p.getXRot());
        Advancements.grant(p, Advancements.COACH);
        RoadWorks.travelled(village, r.getUUID("to"));
        int far = (int) EconRegion.roadBlocks(village, r.getUUID("to"));
        return "Aboard " + b.name + ". " + Math.max(1, far / 400) + (far / 400 <= 1 ? " hour" : " hours") + " on a hard bench later, you're in " + Villages.name(dest.id()) + ".";
    }

    /** The far end's stop put up when that town is about (the line's own morning, or a player at its page). */
    static void farStop(ServerLevel level, Business b, CompoundTag r) {
        if (r.contains("farStop") || !r.hasUUID("to")) return;
        Villages.Village to = Villages.get(r.getUUID("to"));
        if (to == null || !Arrived.at(level, to.centre())) return;
        BlockPos spot = Press.spotFor(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, to.centre().offset(3, 0, 3)));
        if (spot == null) return;
        level.setBlock(spot, PressItems.COACH_STOP.get().defaultBlockState(), 3);
        r.putLong("farStop", spot.asLong());
        Accounts.dirty();
    }

    // ------------------------------------------------------------------ fares on the railway and the ferry

    static CompoundTag fares(UUID village) {
        return Accounts.sub(Accounts.town(village), "fares");
    }

    /** The railway's fare here, coins (nought: free, the town's subsidy). */
    public static int railFare(@Nullable UUID village) {
        if (village == null) return 0;
        CompoundTag f = fares(village);
        return f.contains("rail") ? f.getInt("rail") : 1;
    }

    /** The ferry's fare here, coins. */
    public static int ferryFare(@Nullable UUID village) {
        if (village == null) return Ferries.FARE;
        CompoundTag f = fares(village);
        return f.contains("ferry") ? f.getInt("ferry") : Ferries.FARE;
    }

    /** The leader sets a fare (nought to three). What it is told. */
    public static String setFare(UUID village, ServerPlayer p, String which, int coins) {
        if (!PlayerLeader.leads(village, p.getUUID())) return "!Only the town's leader sets its fares.";
        int c = Math.max(0, Math.min(3, coins));
        CompoundTag f = fares(village);
        f.putInt(which.equals("ferry") ? "ferry" : "rail", c);
        f.putBoolean("byLeader", true);
        Accounts.dirty();
        return "The " + (which.equals("ferry") ? "ferry" : "railway") + "'s fare is " + (c == 0 ? "nothing: the town pays for it" : c + "c") + ".";
    }

    /**
     * The council's fares, when no leader has set them (each morning): the railway dearer at two while the treasury is short
     * (under twenty coins), free while it is flush (over two hundred) and the party in power would rather (the Hearth, the
     * Greenwood), a coin otherwise.
     */
    public static void reckonFares(UUID village) {
        CompoundTag f = fares(village);
        if (f.getBoolean("byLeader")) return;
        int coins = com.jrpetty.mcassistant.village.Ledger.coins(village);
        boolean generous = false;
        for (Factions.Party p : Factions.governing(village)) if (p == Factions.Party.HEARTH || p == Factions.Party.GREENWOOD) generous = true;
        int rail = coins < 20 ? 2 : coins > 200 && generous ? 0 : 1;
        if (!f.contains("rail") || f.getInt("rail") != rail) {
            f.putInt("rail", rail);
            Accounts.dirty();
        }
    }

    /** A rider's fare on the railway: out of its purse to the town (its transport book). Free: the town's subsidy, booked. */
    public static boolean railRide(ServerLevel level, UUID village, VillageFolkEntity f) {
        int fare = railFare(village);
        if (fare <= 0) { Accounts.add(fares(village), "subsidised", 1); Accounts.dirty(); return true; }
        if (f.purse() < fare || !f.spend(fare)) { Accounts.add(fares(village), "unpaid", 1); Accounts.dirty(); return false; }
        UUID home = CoinCensus.purseTown(f);
        if (home != null && !home.equals(village)) {
            CoinCensus.flow(village, CoinCensus.Flow.VISITOR_IN, fare);
            CoinCensus.flow(home, CoinCensus.Flow.VISITOR_OUT, fare);
        }
        Businesses.toTreasury(village, fare * 100L);
        TownBudget.in(village, "fares", fare * 100L);
        Accounts.add(fares(village), "railCoins", fare);
        Accounts.add(fares(village), "railRides", 1);
        Accounts.dirty();
        return true;
    }

    /** A player's fare on the railway (setting a cart off from a station): out of its pack into the treasury. */
    public static boolean railRide(ServerLevel level, UUID village, ServerPlayer p) {
        int fare = railFare(village);
        if (fare <= 0) { Accounts.add(fares(village), "subsidised", 1); Accounts.dirty(); return true; }
        int paid = PropertyBook.pay(p, village, fare, PlayerFinance.Cat.FEES, "a railway fare", true);
        if (paid <= 0) { Accounts.add(fares(village), "unpaid", 1); Accounts.dirty(); return false; }
        TownBudget.in(village, "fares", paid * 100L);
        Accounts.add(fares(village), "railCoins", paid);
        Accounts.add(fares(village), "railRides", 1);
        Accounts.dirty();
        p.displayClientMessage(Component.literal("Railway fare: " + paid + "c to " + Villages.name(village) + "."), true);
        return true;
    }

    // ------------------------------------------------------------------ in words

    /** The Gazette's "The coach" section: yesterday's runs of each line of the town. */
    @Nullable
    public static String gazette(ServerLevel level, UUID village, long day) {
        StringBuilder sb = new StringBuilder();
        for (Business b : FeeFirms.firms(village, KIND)) {
            CompoundTag r = FeeFirms.record(village, b);
            if (r == null) continue;
            CompoundTag l = r.getCompound("last");
            if (l.getLong("day") != day - 1 && l.getLong("day") != day) continue;
            sb.append('\n').append(b.name).append(" to ").append(r.getString("toName")).append(": ").append(l.getInt("out")).append(" out, ")
                .append(l.getInt("back")).append(" back, ").append(l.getInt("coins")).append("c in fares.");
            int commuters = r.getList("commuters", Tag.TAG_COMPOUND).size();
            if (commuters > 0) sb.append(' ').append(commuters).append(commuters == 1 ? " commuter." : " commuters.");
        }
        return sb.length() == 0 ? null : "§lThe coach§r" + sb;
    }

    /** The coach lines and fares for the Transport page (Transport.report). */
    public static void report(ServerLevel level, UUID village, CompoundTag m) {
        ListTag lines = new ListTag();
        for (Business b : FeeFirms.firms(village, KIND)) {
            CompoundTag r = FeeFirms.record(village, b);
            if (r == null) continue;
            lines.add(lineTag(level, village, b, r));
        }
        if (!lines.isEmpty()) m.put("coaches", lines);
        CompoundTag f = new CompoundTag();
        f.putInt("rail", railFare(village));
        f.putInt("ferry", ferryFare(village));
        CompoundTag fb = fares(village);
        f.putInt("railCoins", fb.getInt("railCoins"));
        f.putInt("railRides", fb.getInt("railRides"));
        f.putInt("subsidised", fb.getInt("subsidised"));
        f.putBoolean("byLeader", fb.getBoolean("byLeader"));
        m.put("fares", f);
    }

    static CompoundTag lineTag(ServerLevel level, UUID village, Business b, CompoundTag r) {
        CompoundTag t = new CompoundTag();
        t.putString("firm", b.id);
        t.putString("name", b.name);
        t.putString("to", r.getString("toName"));
        t.putInt("fare", FeeFirms.feeOf(village, b));
        t.putInt("out", OUT_HOUR);
        t.putInt("back", BACK_HOUR);
        t.putString("state", r.getString("state").isEmpty() ? (r.getString("short").isEmpty() ? "setting up" : "waiting on " + r.getString("short")) : r.getString("state"));
        t.putInt("runs", r.getInt("runs"));
        t.putInt("riders", r.getInt("riders"));
        t.putLong("week", FeeFirms.units7(level, village, b));
        t.putInt("road", r.hasUUID("to") ? (int) EconRegion.roadBlocks(village, r.getUUID("to")) : 0);
        VillageFolkEntity d = driver(village, b, r);
        t.putString("driver", d == null ? "" : d.displayNameCap());
        ListTag cs = new ListTag();
        for (Tag x : r.getList("commuters", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            cs.add(StringTag.valueOf(c.getString("name") + " (" + c.getString("employerName") + ", " + c.getInt("wage") + "c a day)"));
        }
        t.put("commuters", cs);
        CompoundTag l = r.getCompound("last");
        t.putString("last", l.isEmpty() ? "" : "day " + l.getLong("day") + ": " + l.getInt("out") + " out, " + l.getInt("back") + " back, " + l.getInt("coins") + "c"
            + (l.getString("who").isEmpty() ? "" : " (" + l.getString("who") + ")"));
        return t;
    }

    /** The stop's page for a player: the line's timetable and fares, a ticket to buy, a seat to take; the town's fares. */
    public static CompoundTag page(ServerLevel level, ServerPlayer p, UUID village, @Nullable Business b, boolean outbound) {
        CompoundTag t = new CompoundTag();
        t.putString("kind", "coach");
        t.putString("town", Villages.name(village));
        t.putString("townId", village.toString());
        t.putBoolean("outbound", outbound);
        t.putBoolean("leader", PlayerLeader.leads(village, p.getUUID()));
        CompoundTag fares = new CompoundTag();
        report(level, village, fares);
        t.put("fares", fares.getCompound("fares"));
        if (b == null) {
            t.putString("none", "No coach runs from " + Villages.name(village) + " yet. A town joined by road to another, and at peace, gets one when somebody opens a line.");
            return t;
        }
        CompoundTag r = FeeFirms.record(village, b);
        if (r == null) r = new CompoundTag();
        farStop(level, b, r);
        t.put("line", lineTag(level, village, b, r));
        int tickets = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(PressItems.COACH_TICKET.get()) && b.id.equals(CoachTicketItem.ticketOf(s).getString("line"))) tickets += s.getCount();
        }
        t.putInt("tickets", tickets);
        t.putBoolean("owner", b.ownedBy(p.getUUID()));
        return t;
    }

    // ------------------------------------------------------------------ tests

    public static void morningForTests(ServerLevel level, Villages.Village v, Business b) {
        CompoundTag r = FeeFirms.record(v.id(), b);
        if (r != null) {
            r.remove("ranDay");
            morning(level, v, b, r, Businesses.today(level));
        }
    }

    public static List<String> commutersForTests(UUID village, Business b) {
        List<String> out = new ArrayList<>();
        CompoundTag r = FeeFirms.record(village, b);
        if (r == null) return out;
        for (Tag x : r.getList("commuters", Tag.TAG_COMPOUND)) out.add(((CompoundTag) x).getString("name") + "|" + ((CompoundTag) x).getInt("earned"));
        return out;
    }

    public static String stateForTests(UUID village, Business b) {
        CompoundTag r = FeeFirms.record(village, b);
        return r == null ? "" : r.getString("state") + " / " + r.getString("short") + " / runs " + r.getInt("runs") + " riders " + r.getInt("riders");
    }

    /** Tests: an opening posted in a town (as the labour market posts one), for a commuter to take. */
    public static void openPostForTests(UUID village, String employer, String employerName, AssistantEntity.StationTask trade, int wage, long day) {
        LabourBook.Town tw = LabourBook.town(village);
        LabourBook.Vacancy vac = new LabourBook.Vacancy();
        vac.id = ++tw.seq;
        vac.employer = employer;
        vac.employerName = employerName;
        vac.trade = trade.name();
        vac.openings = 1;
        vac.wage = wage;
        vac.posted = day;
        tw.vacancies.add(vac);
        LabourBook.changed();
    }

    /** Tests: the state of a town's openings, as "trade:state" each. */
    public static List<String> postsForTests(UUID village) {
        List<String> out = new ArrayList<>();
        LabourBook.Town tw = LabourBook.peek(village);
        if (tw != null) for (LabourBook.Vacancy vac : tw.vacancies) out.add(vac.trade + ":" + vac.state.name() + ":" + vac.by + vac.note);
        return out;
    }

    /** Tests: a fare set as the leader would set it. */
    public static void fareForTests(UUID village, String which, int coins) {
        CompoundTag f = fares(village);
        f.putInt(which, coins);
        f.putBoolean("byLeader", true);
        Accounts.dirty();
    }

    public static int[] fareBooksForTests(UUID village) {
        CompoundTag f = fares(village);
        return new int[]{ f.getInt("railRides"), f.getInt("railCoins"), f.getInt("subsidised"), f.getInt("unpaid") };
    }

    public static void routeForTests(UUID village, Business b, UUID to) {
        CompoundTag r = FeeFirms.record(village, b);
        if (r == null) return;
        r.putUUID("to", to);
        r.putString("toName", Villages.name(to));
        Accounts.dirty();
    }
}
