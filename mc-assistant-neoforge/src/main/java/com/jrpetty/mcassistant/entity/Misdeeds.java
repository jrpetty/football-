package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.DetectiveConfig;
import com.jrpetty.mcassistant.detective.Facts;
import com.jrpetty.mcassistant.detective.Lead;
import com.jrpetty.mcassistant.detective.Recall;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [detective] Folk who turn to crime of their own accord, and the deed itself.
 *
 * <p><b>Who.</b> Each morning a town is looked at: rarely (the config's crimeRate), more in a poor, unhappy or badly
 * policed town, less in a contented one with a watch for its size, one of its folk who is tempted (Mischief's reckoning:
 * poor, in debt, hungry, low, bitter, greedy, against its honesty) makes a plan. What it plans follows from why: the
 * desperate shoplift or pick a purse, the greedy and the indebted burgle or forge a demand for payment, the bitter break
 * things or, if quarrelsome, come to blows; murder only from a deep grudge in the least honest, and only if the config
 * allows. Sometimes a friend as crooked as itself comes along to keep watch.
 *
 * <p><b>The deed.</b> In its window (by day for a purse, after dark for a house or worse) it walks there, waits till
 * nobody is near enough to see clearly, and does it for real: the coins move, the goods go in its sack, the window
 * breaks, the blow lands. Then it hurries home by its own way, the thing in its hand, and hides it. Whoever was in sight
 * saw what they could (Recall), and reacts (Panic); the crime leaves its clues (Breadcrumbs) by its evidence profile; and
 * the case is on the books (Mystery), noticed at once if it was seen or violent, else when the victim misses its things.
 */
final class Misdeeds {

    private Misdeeds() {}

    /** The case's own mark on a thing taken or used: its case number. */
    static final String MARK = "mca_dt_case";

    static final class Plan {
        final UUID village;
        final Mystery.Kind kind;
        final Mystery.Motive motive;
        @Nullable final UUID victim;
        @Nullable final BlockPos target;
        @Nullable final UUID accomplice;
        final long from, until;

        Plan(UUID village, Mystery.Kind kind, Mystery.Motive motive, @Nullable UUID victim, @Nullable BlockPos target,
             @Nullable UUID accomplice, long from, long until) {
            this.village = village;
            this.kind = kind;
            this.motive = motive;
            this.victim = victim;
            this.target = target;
            this.accomplice = accomplice;
            this.from = from;
            this.until = until;
        }
    }

    /** On its way home after: where to, until when, and what its hand held before. */
    record Flight(int caseId, BlockPos to, int until, ItemStack before) {}

    static final Map<UUID, Plan> PLANS = new ConcurrentHashMap<>();
    static final Map<UUID, Flight> FLEEING = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LOOKED = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> PATHED = new ConcurrentHashMap<>();

    static void resetForTests() {
        PLANS.clear();
        FLEEING.clear();
        LOOKED.clear();
        PATHED.clear();
    }

    // ------------------------------------------------------------------ the morning's temptations

    /** The other features' game tests stand natural crime down (Kit.reset); the detective's own stand it up. */
    static volatile boolean stoodDown;

    static void round(ServerLevel level) {
        if (stoodDown) return;
        for (Villages.Village v : Villages.every()) {
            if (!v.dim().equals(level.dimension())) continue;
            daily(level, v);
        }
        long now = level.getDayTime();
        PLANS.entrySet().removeIf(e -> now > e.getValue().until + 400);
    }

    /** Once a morning a town: perhaps one of its folk makes a plan. */
    static void daily(ServerLevel level, Villages.Village v) {
        long day = level.getDayTime() / 24000L, t = Math.floorMod(level.getDayTime(), 24000L);
        if (t < 1000 || t > 4000) return;
        Long last = LOOKED.get(v.id());
        if (last != null && last == day) return;
        LOOKED.put(v.id(), day);
        if (Villages.headcount(v.id()) < 4) return;
        RandomSource r = level.getRandom();
        double chance = 0.05 * DetectiveConfig.rate() * Mischief.prevention(v);
        int content = Contentment.score(v.id());
        if (content < 30) chance *= 1.8;                            // unrest
        else if (content < 50) chance *= 1.3;
        if (Patrols.watch(v.id()).isEmpty()) chance *= 1.3;         // nobody to catch them
        chance *= Appropriations.crimeFactor(v.id());               // [services] the watch, the lamps and the relief as paid for
        if (r.nextDouble() >= chance) return;
        VillageFolkEntity best = null;
        int bestT = Mischief.TEMPTED - 1;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || !Mischief.eligible(f, day) || PLANS.containsKey(f.getUUID())) continue;
            int temp = Mischief.temptation(level, f) + r.nextInt(10);
            if (temp > bestT) { bestT = temp; best = f; }
        }
        if (best != null) plan(level, v, best, null, null, false);
    }

    /**
     * What it means to do and to whom, and when. {@code kind} and {@code victim} for the tests and the stage; null to choose
     * by its reasons. False if there is nothing of the kind to be had.
     */
    static boolean plan(ServerLevel level, Villages.Village v, VillageFolkEntity f, @Nullable Mystery.Kind kind, @Nullable VillageFolkEntity victim,
                        boolean now) {
        Mischief.Motive m = Mischief.motive(level, f);
        RandomSource r = level.getRandom();
        if (kind == null) kind = choose(f, m, r);
        Mystery.Motive why = motiveOf(m, kind, r);
        if (victim == null) victim = victimFor(level, v, f, kind, m);
        if (victim == null && kind != Mystery.Kind.VANDALISM && kind != Mystery.Kind.SHOPLIFTING) return false;
        BlockPos target = null;
        if (kind == Mystery.Kind.BURGLARY) {
            // [pack36] In by whichever of the house's boxes it comes to; it rummages from there (deed).
            Homes.Home h = victim == null ? null : Homes.homeOf(v.id(), victim.getUUID());
            target = h == null ? null : Possessions.firstBox(level, v.id(), h, r);
            if (target == null) return false;
        } else if (kind == Mystery.Kind.VANDALISM) {
            target = Mischief.toBreak(level, v, f, victim);
            if (target == null) return false;
        } else if (kind == Mystery.Kind.SHOPLIFTING) {
            target = shopNear(level, v, f);
            if (target == null) return false;
        }
        long t = level.getDayTime(), base = (t / 24000L) * 24000L;
        boolean dark = kind.night();
        long from = now ? t : dark ? base + 13500L : Math.max(t, base + 3000L);
        long until = now ? t + 24000L : dark ? base + 22000L : base + 11500L;
        UUID accomplice = null;
        if ((kind == Mystery.Kind.BURGLARY || kind == Mystery.Kind.SHOPLIFTING) && r.nextInt(6) == 0) {
            for (AssistantEntity a : Villages.folkOf(v.id())) {
                if (a instanceof VillageFolkEntity o && o != f && o != victim && Mischief.eligible(o, t / 24000L) && Mischief.honesty(o) < 35
                    && f.life().affinity(o.getUUID()) >= Social.FRIEND) { accomplice = o.getUUID(); break; }
            }
        }
        PLANS.put(f.getUUID(), new Plan(v.id(), kind, why, victim == null ? null : victim.getUUID(), target, accomplice, from, until));
        f.brain("has something on its mind");
        return true;
    }

    static Mystery.Kind choose(VillageFolkEntity f, Mischief.Motive m, RandomSource r) {
        Map<Mystery.Kind, Integer> w = new EnumMap<>(Mystery.Kind.class);
        w.put(Mystery.Kind.PICKPOCKET, 2);
        w.put(Mystery.Kind.SHOPLIFTING, 2);
        boolean poor = m.has("poor") || m.has("in debt") || m.has("short of coin");
        if (poor || m.has("hungry")) { w.merge(Mystery.Kind.SHOPLIFTING, 4, Integer::sum); w.merge(Mystery.Kind.PICKPOCKET, 3, Integer::sum); }
        if (m.has("in debt") || m.has("greedy")) { w.merge(Mystery.Kind.BURGLARY, 3, Integer::sum); w.merge(Mystery.Kind.FRAUD, 2, Integer::sum); }
        if (m.has("low") || m.has("the town's low")) w.merge(Mystery.Kind.VANDALISM, 2, Integer::sum);
        // [wpd] A fence in town: goods turn into coin, and a greedy or a desperate hand looks at a house's things the harder.
        if ((m.has("greedy") || poor) && f.ownerId() != null && Fences.fenceOf(f.ownerId()) != null && !Fences.isFence(f)) w.merge(Mystery.Kind.BURGLARY, 2, Integer::sum);
        if (m.grudge() != null) {
            w.merge(Mystery.Kind.VANDALISM, 3, Integer::sum);
            boolean hot = f.life().has(Social.Trait.GRUMPY) || Temperament.marks(f).contains(Temperament.Mark.QUARRELSOME);
            if (DetectiveConfig.assault() && hot) w.merge(Mystery.Kind.ASSAULT, 3, Integer::sum);
            if (DetectiveConfig.murder() && Mischief.honesty(f) < 15 && f.life().affinity(m.grudge().getUUID()) <= -70) w.merge(Mystery.Kind.MURDER, 1, Integer::sum);
        }
        int total = 0;
        for (int n : w.values()) total += n;
        int pick = r.nextInt(Math.max(1, total));
        for (Map.Entry<Mystery.Kind, Integer> e : w.entrySet()) {
            pick -= e.getValue();
            if (pick < 0) return e.getKey();
        }
        return Mystery.Kind.PICKPOCKET;
    }

    static Mystery.Motive motiveOf(Mischief.Motive m, Mystery.Kind kind, RandomSource r) {
        if (kind.violent() || kind == Mystery.Kind.VANDALISM && m.grudge() != null) return r.nextInt(3) == 0 ? Mystery.Motive.JEALOUSY : Mystery.Motive.GRUDGE;
        if (m.has("in debt")) return Mystery.Motive.DEBT;
        if (m.has("hungry") || m.has("poor") || m.has("short of coin")) return Mystery.Motive.DESPERATION;
        if (m.has("greedy")) return Mystery.Motive.GREED;
        return Mystery.Motive.THRILL;
    }

    @Nullable
    static VillageFolkEntity victimFor(ServerLevel level, Villages.Village v, VillageFolkEntity f, Mystery.Kind kind, Mischief.Motive m) {
        if (kind.violent() || kind == Mystery.Kind.VANDALISM) return m.grudge();
        if (kind == Mystery.Kind.BURGLARY) return Mischief.neighbour(level, v, f);
        VillageFolkEntity best = null;
        int purse = 2;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity o) || o == f || o.isBaby() || o.isShowcase() || !o.isAlive()) continue;
            if (o.getUUID().equals(f.life().partner()) || f.life().affinity(o.getUUID()) >= Social.CLOSE) continue;
            if (kind == Mystery.Kind.FRAUD && o.stationTask() != AssistantEntity.StationTask.SHOP && o.stationTask() != AssistantEntity.StationTask.STORE
                && o.purse() < 8) continue;
            if (o.purse() > purse) { purse = o.purse(); best = o; }
        }
        return best;
    }

    /** A stall, a till, a kiosk or a shop's shelves: a container of goods near where the town trades. */
    @Nullable
    static BlockPos shopNear(ServerLevel level, Villages.Village v, VillageFolkEntity f) {
        BlockPos market = Villages.builtAt(v.id(), "market");
        BlockPos from = market != null ? market : v.centre();
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(from.offset(-14, -3, -14), from.offset(14, 4, 14))) {
            if (!Arrived.at(level, p)) continue;
            BlockEntity be = level.getBlockEntity(p);
            if (!(be instanceof Container c) || be instanceof net.minecraft.world.level.block.entity.HopperBlockEntity) continue;
            boolean any = false;
            for (int i = 0; i < c.getContainerSize() && !any; i++) any = worth(c.getItem(i));
            if (!any) continue;
            double d = p.distSqr(from);
            if (d < bd) { bd = d; best = p.immutable(); }
        }
        return best;
    }

    /** A chest or barrel in or by a house (for a household with none on the town's books). */
    @Nullable
    static BlockPos boxNear(ServerLevel level, BlockPos home) {
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(home.offset(-6, -2, -6), home.offset(6, 3, 6))) {
            BlockEntity be = level.getBlockEntity(p);
            if (!(be instanceof Container) || be instanceof net.minecraft.world.level.block.entity.HopperBlockEntity) continue;
            double d = p.distSqr(home);
            if (d < bd) { bd = d; best = p.immutable(); }
        }
        return best;
    }

    private static boolean worth(ItemStack s) {
        return !s.isEmpty() && !Market.isCoin(s) && Prices.of(s.copyWithCount(1)) > 0.05 && !s.has(DataComponents.CUSTOM_DATA);
    }

    // ------------------------------------------------------------------ in its own time

    /** From Detective's hold: a folk about its plan, or hurrying home after. What it seems to be doing, or null. */
    @Nullable
    static String hold(VillageFolkEntity f, ServerLevel level) {
        Flight fl = FLEEING.get(f.getUUID());
        if (fl == null && (f.tickCount & 31) == 0) stashLeftover(level, f);
        if (fl != null) {
            if (f.tickCount > fl.until() || f.blockPosition().distSqr(fl.to()) <= 4) {
                home(level, f, fl);
                return null;
            }
            f.setSprinting(true);
            walk(f, fl.to(), 1.15);
            return "hurrying home";
        }
        Plan p = PLANS.get(f.getUUID());
        if (p == null) return null;
        long now = level.getDayTime();
        if (now < p.from) return null;
        if (now > p.until) { PLANS.remove(f.getUUID()); return null; }
        Villages.Village v = Villages.get(p.village);
        VillageFolkEntity victim = p.victim == null ? null : Civics.find(level, p.victim);
        if (v == null || p.victim != null && (victim == null || !victim.isAlive())) { PLANS.remove(f.getUUID()); return null; }
        if (f.isSleeping()) f.stopSleeping();                       // it went to bed as usual, and gets up when the house is quiet
        BlockPos to = p.target != null ? p.target : victim.blockPosition();
        double d = Math.sqrt(f.blockPosition().distSqr(to));
        if (d > 2.5) {
            walk(f, to, d > 12 ? 0.75 : 0.55);
            return "about the town";
        }
        // Not with somebody stood right by (the victim aside, and a culprit who means harm minds less).
        int about = 0;
        for (VillageFolkEntity o : level.getEntitiesOfClass(VillageFolkEntity.class, f.getBoundingBox().inflate(p.kind.violent() ? 4 : 6),
                o -> o != f && o != victim && o.isAlive() && !o.isSleeping())) about++;
        for (Player pl : level.players()) if (pl.distanceTo(f) < 5 && !pl.isSpectator()) about++;
        if (about > 0 && now < p.until - 1500) {
            f.getNavigation().stop();
            return "loitering";
        }
        PLANS.remove(f.getUUID());
        VillageFolkEntity acc = p.accomplice == null ? null : Civics.find(level, p.accomplice);
        commit(level, v, f, p.kind, victim, p.target, p.motive, acc);
        return "about the town";
    }

    private static void walk(VillageFolkEntity f, BlockPos to, double speed) {
        Integer last = PATHED.get(f.getUUID());
        if (last == null || f.tickCount - last > 40 || f.tickCount < last || f.getNavigation().isDone()) {
            f.walkTo(to, speed);
            PATHED.put(f.getUUID(), f.tickCount);
        }
    }

    /**
     * Home: what it carried put away (into its chest, where the search will find it), its own tool back in its hand. The
     * thing is never lost: the chest full, it goes in another box of the house; none with room, it is hidden in a barrel
     * set down beside the house (still a house search's find). With no chest planned for it (the fence has it, or it was
     * ditched on the way: Breadcrumbs), it is gone from the culprit's hand as the plan says.
     */
    static void home(ServerLevel level, VillageFolkEntity f, Flight fl) {
        FLEEING.remove(f.getUUID());
        f.setSprinting(false);
        ItemStack held = f.getItemInHand(InteractionHand.MAIN_HAND);
        if (!held.isEmpty() && held.has(DataComponents.CUSTOM_DATA) && caseOf(held) > 0) {
            Mystery m = Detective.get(fl.caseId() > 0 ? fl.caseId() : caseOf(held));
            BlockPos at = m == null ? null : m.lootAt;
            if (at != null && stash(level, f, at, held.copy())) f.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            else if (at != null) return;                                     // nowhere at all (unloaded): it keeps it till it can
        }
        if (f.getItemInHand(InteractionHand.MAIN_HAND).isEmpty() || caseOf(f.getItemInHand(InteractionHand.MAIN_HAND)) > 0) {
            f.setItemSlot(EquipmentSlot.MAINHAND, fl.before());
        }
    }

    /** Into the chest planned for it; else any box of the house with room; else a barrel set down by the house. */
    static boolean stash(ServerLevel level, VillageFolkEntity f, BlockPos chest, ItemStack s) {
        if (!Arrived.at(level, chest)) return false;
        if (level.getBlockEntity(chest) instanceof Container c && put(c, s)) return true;
        BlockPos home = f.getHome() != null ? f.getHome() : chest;
        // The house search looks within seven blocks of home, three down and four up: somewhere it will look.
        for (BlockPos q : BlockPos.betweenClosed(home.offset(-6, -2, -6), home.offset(6, 3, 6))) {
            if (q.equals(chest)) continue;
            BlockEntity be = level.getBlockEntity(q);
            if (be instanceof Container c && !(be instanceof net.minecraft.world.level.block.entity.HopperBlockEntity) && put(c, s)) return true;
        }
        for (BlockPos q : BlockPos.betweenClosed(home.offset(-4, -1, -4), home.offset(4, 1, 4))) {
            if (!level.getBlockState(q).isAir() || !level.getBlockState(q.above()).isAir()) continue;
            if (!level.getBlockState(q.below()).isFaceSturdy(level, q.below(), net.minecraft.core.Direction.UP)) continue;
            BlockPos spot = q.immutable();
            // [organic4] The barrel is the stores' (one put by, or made of their planks): none, no stash.
            Villages.Village v = Villages.get(f.ownerId());
            if (v == null || !Crafts.wooden(level, v, st -> st.is(net.minecraft.world.item.Items.BARREL), 7)) return false;
            level.setBlock(spot, net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState(), 3);
            if (level.getBlockEntity(spot) instanceof Container c && put(c, s)) return true;
            level.setBlock(spot, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            Crafts.store(level, v, new ItemStack(net.minecraft.world.item.Items.BARREL));
            return false;
        }
        return false;
    }

    /**
     * [crimefix] A case's thing still in a culprit's hand with no flight home on the books (the server restarted on the
     * way): put away now, as it would have been.
     */
    static void stashLeftover(ServerLevel level, VillageFolkEntity f) {
        ItemStack held = f.getItemInHand(InteractionHand.MAIN_HAND);
        if (held.isEmpty() || !held.has(DataComponents.CUSTOM_DATA)) return;
        int id = caseOf(held);
        if (id <= 0) return;
        home(level, f, new Flight(id, f.blockPosition(), 0, ItemStack.EMPTY));
    }

    static boolean put(Container c, ItemStack s) {
        for (int i = 0; i < c.getContainerSize(); i++) {
            if (c.getItem(i).isEmpty()) {
                c.setItem(i, s);
                c.setChanged();
                return true;
            }
        }
        return false;
    }

    static int caseOf(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d == null ? 0 : d.copyTag().getInt(MARK);
    }

    static void mark(ItemStack s, int caseId, String name) {
        CompoundTag t = s.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        t.putInt(MARK, caseId);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        if (!name.isEmpty()) s.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal(name));
    }

    // ------------------------------------------------------------------ the deed

    /**
     * Done, now, for real; the case is on the books. Every grown folk of the town is written down as it was at the hour
     * (the suspects), whoever saw it as much as it saw, and the clues are laid by the evidence profile.
     */
    static Mystery commit(ServerLevel level, Villages.Village v, VillageFolkEntity f, Mystery.Kind kind, @Nullable VillageFolkEntity victim,
                          @Nullable BlockPos target, @Nullable Mystery.Motive motive, @Nullable VillageFolkEntity accomplice) {
        RandomSource r = level.getRandom();
        long now = level.getDayTime();
        BlockPos where = target != null ? target : victim != null ? victim.blockPosition() : f.blockPosition();
        Mystery m = new Mystery(Detective.nextId(), v.id(), kind, now, where, Justice.placeOf(level, v, where),
            victim == null ? null : victim.getUUID(), victim == null ? "" : victim.displayNameCap());
        m.motive = motive != null ? motive : motiveOf(Mischief.motive(level, f), kind, r);
        if (victim != null) { m.victimLook = victim.clientLook(); m.victimMarks = victim.clientMarks(); }
        m.culprits.add(f.getUUID());
        m.culpritNames.add(f.displayNameCap());
        if (accomplice != null) {
            m.culprits.add(accomplice.getUUID());
            m.culpritNames.add(accomplice.displayNameCap());
        }
        Detective.add(m);                                                   // on the books at once (a body laid now finds its case)
        BlockPos home = f.getHome();
        BlockPos homeChest = Mischief.chestOf(level, f);
        if (homeChest == null && home != null) homeChest = boxNear(level, home);
        m.lootAt = homeChest;
        m.loot = homeChest != null ? "the chest at home" : "";
        ItemStack carried = deed(level, v, m, f, victim, where, r);
        // [fix78] Empty-handed (no stick of its own and none in the stores, nothing worth lifting), it hides nothing: the case told
        // the player of a cudgel in the culprit's chest that nobody had ever put there.
        if (carried.isEmpty()) { m.lootAt = null; m.loot = ""; }
        // A body falls where the victim stood; the town will know it was murder when the body is found (Casework).
        String carrying = carried.isEmpty() ? "" : kind.violent() ? "something wrapped in a cloth" : carried.getCount() > 1 ? "a bundle" : "something under their arm";
        if (kind == Mystery.Kind.PICKPOCKET || kind == Mystery.Kind.FRAUD) carrying = "";
        m.truth = Detective.factsOf(f, false, carrying);
        if (accomplice != null) m.accomplice = Detective.factsOf(accomplice, false, "");
        // The suspects: every grown folk as it was at the hour.
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity o) || o.isBaby() || o.isShowcase() || !o.isAlive() && o != f) continue;
            if (victim != null && o.getUUID().equals(victim.getUUID())) continue;
            m.stood.put(o.getUUID(), o.blockPosition().asLong());             // [crimescene] where it was, for its alibi
            if (o == f) { m.suspects.add(m.truth); continue; }
            if (accomplice != null && o == accomplice) { m.suspects.add(m.accomplice); continue; }
            boolean accounted = o.isSleeping() || o.distanceToSqr(Vec3.atCenterOf(where)) > 64 * 64;
            m.suspects.add(Detective.factsOf(o, accounted, ""));
        }
        if (m.suspect(f.getUUID()) == null) m.suspects.add(m.truth);
        PlayerCases.addPlayers(level, v, m, where, victim);                   // [suspects] the players about at the hour are on the list too
        // Off home, carrying it; the way it goes is the way the trail runs.
        BlockPos to = home != null ? home : away(f, where);
        double heading = Lead.headingOf(where.getX(), where.getZ(), to.getX(), to.getZ());
        sightings(level, v, m, f, victim, heading);
        Panic.react(level, m, f, victim);
        Scene.before(level, m);                                             // [crimescene] the door forced, the box left open
        Breadcrumbs.lay(level, v, m, f, victim, to, heading, r);
        Scene.after(level, m);                                              // [crimescene] scuffs, spilt things, broken glass
        // The case: seen or violent, reported at once; else when the victim misses its things.
        boolean noticed = kind.violent() && kind != Mystery.Kind.MURDER || !m.sightings.isEmpty() && m.sightings.stream().anyMatch(s -> s.recall.certainty >= 35);
        if (noticed) Casework.report(level, v, m, m.sightings.isEmpty() ? m.victimName : m.sightings.get(0).name);
        else m.watchNext = level.getGameTime() + (kind == Mystery.Kind.MURDER ? 1200 : 1600 + r.nextInt(2400));
        Crime.folk(f.getUUID()).putLong("lastDeed", now / 24000L);
        Crime.changed();
        if (!carried.isEmpty() && kind != Mystery.Kind.PICKPOCKET) {
            ItemStack before = f.getItemInHand(InteractionHand.MAIN_HAND).copy();
            f.setItemSlot(EquipmentSlot.MAINHAND, carried);
            FLEEING.put(f.getUUID(), new Flight(m.id, to, f.tickCount + 600, before));
        } else {
            FLEEING.put(f.getUUID(), new Flight(m.id, to, f.tickCount + 400, f.getItemInHand(InteractionHand.MAIN_HAND).copy()));
        }
        Detective.changed();
        return m;
    }

    /** Somewhere off the way it came, for a folk with no home to run to. */
    private static BlockPos away(VillageFolkEntity f, BlockPos from) {
        Vec3 d = f.position().subtract(Vec3.atCenterOf(from));
        if (d.lengthSqr() < 0.5) d = new Vec3(1, 0, 0);
        d = d.normalize().scale(20);
        return BlockPos.containing(f.getX() + d.x, f.getY(), f.getZ() + d.z);
    }

    /**
     * [organic] One of these things the culprit really has: out of its own pack or hands first, else out of the town's stores
     * (taken, as a thief takes); the first of {@code kinds} found. EMPTY if it has none and the stores have none: then the deed
     * leaves no such thing behind.
     */
    static ItemStack owned(ServerLevel level, @javax.annotation.Nullable Villages.Village v, VillageFolkEntity f, net.minecraft.world.item.Item... kinds) {
        for (net.minecraft.world.item.Item k : kinds) {
            for (ItemStack s : f.getInventoryItems()) {
                if (!s.isEmpty() && s.is(k) && !Leisure.isProp(s) && caseOf(s) == 0) return s.split(1);
            }
            ItemStack hand = f.getMainHandItem();
            if (!hand.isEmpty() && hand.is(k) && !Leisure.isProp(hand) && caseOf(hand) == 0) return hand.split(1);
        }
        if (v != null) {
            for (net.minecraft.world.item.Item k : kinds) {
                if (TownWork.take(level, v, s -> s.is(k) && s.isComponentsPatchEmpty(), 1)) return new ItemStack(k);
            }
        }
        return ItemStack.EMPTY;
    }

    /** What it does, by the kind: what it takes, breaks or does, and what it goes home holding (the evidence of it). */
    static ItemStack deed(ServerLevel level, Villages.Village v, Mystery m, VillageFolkEntity f, @Nullable VillageFolkEntity victim, BlockPos where,
                          RandomSource r) {
        f.swing(InteractionHand.MAIN_HAND);
        switch (m.kind) {
            case PICKPOCKET -> {
                int coins = victim == null ? 0 : Math.min(victim.purse(), 1 + r.nextInt(5));
                if (victim != null && coins > 0 && victim.spend(coins)) f.earn(coins);
                m.coins = coins;
                m.goods = coins + (coins == 1 ? " coin" : " coins");
                m.secret = coins + (coins == 1 ? " coin" : " coins");
                m.method = "lifted from a purse in passing";
                m.loot = "";
                return ItemStack.EMPTY;
            }
            case SHOPLIFTING, BURGLARY -> {
                ItemStack took = ItemStack.EMPTY;
                Homes.Home house = m.kind == Mystery.Kind.BURGLARY ? Homes.homeAt(v.id(), where) : null;
                String fromBox = "";
                if (house != null) {
                    // [pack36] It rummages the house's boxes as they come to hand, from the one it came in by, till it finds
                    // something or its nerve goes (Possessions.rummage): not straight to the best of them.
                    for (BlockPos b : Possessions.rummage(level, v.id(), house, where, r)) {
                        if (!(level.getBlockEntity(b) instanceof Container c)) continue;
                        took = lift(c, 16);
                        if (!took.isEmpty()) { fromBox = Possessions.boxName(level, v.id(), b); break; }
                    }
                } else if (level.getBlockEntity(where) instanceof Container c) took = lift(c, m.kind == Mystery.Kind.BURGLARY ? 16 : 8);
                if (took.isEmpty() && victim != null && victim.purse() > 0) {
                    int coins = Math.min(victim.purse(), 2 + r.nextInt(4));
                    if (victim.spend(coins)) f.earn(coins);
                    m.coins = coins;
                    m.goods = coins + " coins";
                    m.secret = "the coin box";
                    m.method = m.kind == Mystery.Kind.BURGLARY ? "broke in and emptied a money box" : "helped themselves from the till";
                    // [organic] The coins it took, in hand (out of the purse they went into), or a nugget it has: real, not made.
                    took = owned(level, v, f, Items.GOLD_NUGGET);
                    if (took.isEmpty() && coins > 0 && f.spend(coins)) {
                        took = Mint.make(Mint.Reason.COIN, new ItemStack(com.jrpetty.mcassistant.McAssistantMod.VILLAGE_COIN.get(), coins));
                        CoinCensus.flow(v.id(), CoinCensus.Flow.BY_HAND, coins);   // [census100]
                    }
                    if (!took.isEmpty()) mark(took, m.id, "Coin box takings");
                    return took;
                }
                if (took.isEmpty()) {
                    m.goods = "nothing much";
                    m.secret = "the latch";
                    return ItemStack.EMPTY;
                }
                String name = took.getHoverName().getString().toLowerCase(java.util.Locale.ROOT);
                m.goods = (took.getCount() > 1 ? took.getCount() + " " : "a ") + name;
                m.secret = "the " + name;
                m.method = m.kind == Mystery.Kind.BURGLARY ? "forced the lock while the house was empty" + (fromBox.isEmpty() ? "" : " and went through " + fromBox)
                    : "slipped it off the stall while nobody looked";
                mark(took, m.id, "");
                if (m.kind == Mystery.Kind.SHOPLIFTING && victim == null) {
                    VillageFolkEntity keeper = null;
                    for (VillageFolkEntity o : level.getEntitiesOfClass(VillageFolkEntity.class, new net.minecraft.world.phys.AABB(where).inflate(16),
                            o -> o != f && (o.stationTask() == AssistantEntity.StationTask.SHOP || o.stationTask() == AssistantEntity.StationTask.STORE))) keeper = o;
                    if (keeper != null) m.victimName = keeper.displayNameCap();
                }
                return took;
            }
            case VANDALISM -> {
                var st = level.getBlockState(where);
                m.broke = NbtUtils.writeBlockState(st).toString();
                m.brokeAt = where.immutable();
                String what = Mischief.isLight(st) ? "a lamp" : st.getBlock() instanceof net.minecraft.world.level.block.FenceBlock ? "a fence" : "a window";
                m.goods = what;
                m.secret = "the stone";
                m.method = "smashed " + what + " with a stone";
                Scene.note(m, where, st, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());   // [crimescene] put back after
                level.destroyBlock(where, false);
                return ItemStack.EMPTY;
            }
            case FRAUD -> {
                int coins = victim == null ? 0 : Math.min(victim.purse(), 3 + r.nextInt(6));
                if (victim != null && coins > 0 && victim.spend(coins)) f.earn(coins);
                m.coins = coins;
                m.goods = coins + " coins";
                m.secret = "the council's seal";
                m.method = "a forged demand for a council fee, with a seal copied from the hall's";
                m.loot = "";
                return ItemStack.EMPTY;
            }
            case ASSAULT -> {
                m.secret = "the cudgel";
                m.method = "struck from behind with a cudgel";
                m.cause = "a beating";
                if (victim != null) {
                    f.getLookControl().setLookAt(victim, 30F, 30F);
                    float hit = Math.max(1.0F, Math.min(6.0F, victim.getHealth() - 4.0F));
                    if (victim.getHealth() > hit + 0.5F) victim.hurt(level.damageSources().mobAttack(f), hit);   // [watch87] a beating, not a murder
                    if (!Temperament.marks(victim).contains(Temperament.Mark.TIMID) && r.nextInt(5) < 2) {
                        victim.swing(InteractionHand.MAIN_HAND);
                        f.hurt(level.damageSources().mobAttack(victim), Math.min(f.getHealth() * 0.4F, 7.0F));
                    }
                }
                // [organic] A stick it has, or one out of the woodpile (a plank split, the other half back), not a stick out of nothing.
                ItemStack club = owned(level, v, f, Items.STICK);
                if (club.isEmpty() && v != null && TownWork.take(level, v, s -> s.is(net.minecraft.tags.ItemTags.PLANKS), 1)) {
                    TownWork.give(level, v, Mint.make(Mint.Reason.CRAFT_FROM_INPUTS, new ItemStack(Items.STICK, 3)));
                    club = Mint.make(Mint.Reason.CRAFT_FROM_INPUTS, new ItemStack(Items.STICK));
                }
                if (!club.isEmpty()) mark(club, m.id, "Cudgel");
                else { m.secret = "bare hands"; m.method = "set upon from behind, with bare hands"; }     // [fix78]
                return club;
            }
            case MURDER -> {
                AssistantEntity.StationTask t = f.stationTask();
                String weapon, cause;
                ItemStack item;
                // [organic] The weapon is a thing of its own (its pack, its hands) or one taken out of the stores, never one made.
                if (t == AssistantEntity.StationTask.COOK || t == AssistantEntity.StationTask.SHOP || t == AssistantEntity.StationTask.HUNT) {
                    weapon = "the knife"; cause = "a single stab wound";
                    item = owned(level, v, f, Items.IRON_SWORD, Items.STONE_SWORD, Items.WOODEN_SWORD, Items.GOLDEN_SWORD, Items.DIAMOND_SWORD);
                } else if (t == AssistantEntity.StationTask.BREW || t == AssistantEntity.StationTask.HEAL || t == AssistantEntity.StationTask.BEEKEEP) {
                    weapon = "the little bottle"; cause = "poison"; item = owned(level, v, f, Items.GLASS_BOTTLE);
                } else if (t == AssistantEntity.StationTask.SMITH || t == AssistantEntity.StationTask.SMELT) {
                    weapon = "the hammer"; cause = "a heavy blow to the head (blunt)";
                    item = owned(level, v, f, Items.IRON_AXE, Items.STONE_AXE, Items.WOODEN_AXE, Items.IRON_PICKAXE, Items.STONE_PICKAXE);
                } else {
                    weapon = "the spade"; cause = "a heavy blow to the head (blunt)";
                    item = owned(level, v, f, Items.IRON_SHOVEL, Items.STONE_SHOVEL, Items.WOODEN_SHOVEL, Items.IRON_AXE, Items.STONE_AXE,
                        Items.STONE_PICKAXE, Items.IRON_PICKAXE, Items.WOODEN_AXE, Items.STONE_HOE, Items.IRON_HOE);
                }
                // Nothing of the kind to hand: whatever tool it carries does (a heavy blow), else bare hands.
                if (item.isEmpty() && !cause.equals("poison")) {
                    item = owned(level, null, f, Items.IRON_AXE, Items.STONE_AXE, Items.IRON_PICKAXE, Items.STONE_PICKAXE, Items.STONE_SWORD,
                        Items.WOODEN_SWORD, Items.STONE_SHOVEL, Items.WOODEN_PICKAXE, Items.WOODEN_AXE, Items.STONE_HOE, Items.STICK);
                }
                if (item.isEmpty() && !cause.equals("poison")) weapon = "bare hands";                        // [fix78] as it was
                m.secret = weapon;
                m.cause = cause;
                m.method = cause.equals("poison") ? "poison in a drink" : "attacked when they were alone";
                if (!item.isEmpty()) mark(item, m.id, cause.equals("poison") ? "Small bottle, a bitter smell" : "Stained " + weapon.substring(4));
                if (victim != null) {
                    Bodies.expect(victim.getUUID(), cause, m.id);
                    victim.hurt(level.damageSources().generic(), 1000.0F);
                }
                return item;
            }
        }
        return ItemStack.EMPTY;
    }

    /** The dearest thing in a container worth a few coins, a few of it at most. */
    static ItemStack lift(Container c, int most) {
        int best = -1;
        double bestEach = -1;
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (!worth(s)) continue;
            double each = Prices.of(s.copyWithCount(1));
            if (each > most) continue;
            if (each > bestEach) { bestEach = each; best = i; }
        }
        if (best < 0) return ItemStack.EMPTY;
        ItemStack s = c.getItem(best);
        int n = (int) Math.max(1, Math.min(s.getCount(), Math.min(4, Math.floor(most / Math.max(0.05, bestEach)))));
        ItemStack took = s.split(n);
        if (s.isEmpty()) c.setItem(best, ItemStack.EMPTY);
        c.setChanged();
        return took;
    }

    // ------------------------------------------------------------------ who saw

    /** Whoever had it in sight: each takes in what it could (Recall), from where it stood, in that light. */
    static void sightings(ServerLevel level, Villages.Village v, Mystery m, VillageFolkEntity f, @Nullable VillageFolkEntity victim, double heading) {
        int light = level.getMaxLocalRawBrightness(f.blockPosition());
        double seconds = switch (m.kind) {
            case PICKPOCKET -> 1.0;
            case BURGLARY -> 1.5;
            case MURDER -> 2.0;
            case FRAUD -> 0.5;
            case ASSAULT -> 4.0;
            default -> 2.5;
        };
        String fled = "to the " + Lead.compass(heading);
        boolean small = Villages.headcount(v.id()) <= 25;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity w) || w == f || w.isSleeping() || !w.isAlive() || w.isShowcase()) continue;
            // [crimefix] A child's fright is not a witness's account: nobody questions a child, so its sighting would be a clue
            // nobody could collect. (A child that finds a body still runs to a grown-up: Reporting.)
            if (w.isBaby()) continue;
            if (victim != null && w == victim && m.kind != Mystery.Kind.ASSAULT && m.kind != Mystery.Kind.SHOPLIFTING) continue;
            if (m.culprits.contains(w.getUUID())) continue;
            double d = w.distanceTo(f);
            if (d > Witness.SIGHT || !w.hasLineOfSight(f)) continue;
            Vec3 look = w.getViewVector(1.0F).normalize();
            Vec3 to = f.getEyePosition().subtract(w.getEyePosition()).normalize();
            boolean facing = look.dot(to) >= 0.3;
            if (w == victim) {
                facing = level.getRandom().nextInt(10) < (light >= 8 ? 7 : 4);
                d = Math.min(d, 1.5);
            }
            if (m.kind == Mystery.Kind.PICKPOCKET && (!facing || d > 12)) continue;    // a purse lifted is easily missed
            boolean panicked = m.kind.violent() || Temperament.marks(w).contains(Temperament.Mark.TIMID) || w.life().has(Social.Trait.SHY);
            boolean knows = small || w.life().affinity(f.getUUID()) != 0;
            Recall rc = Recall.perceive(m.truth, new Recall.Seeing(d, light, seconds, facing, panicked, knows));
            if (rc == null) continue;
            rc.fled = fled;
            m.sightings.add(new Mystery.Sighting(w.getUUID(), w.displayNameCap(), false, rc));
            w.persona().remember(m.time / 24000L, "I saw something at " + m.place + ": " + m.kind.word, 4);
        }
        for (Player p : level.players()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            double d = p.distanceTo(f);
            if (d > Witness.SIGHT || !p.hasLineOfSight(f)) continue;
            Vec3 look = p.getViewVector(1.0F).normalize();
            Vec3 to = f.getEyePosition().subtract(p.getEyePosition()).normalize();
            boolean facing = look.dot(to) >= 0.5;
            Recall rc = Recall.perceive(m.truth, new Recall.Seeing(d, light, seconds, facing, false, true));
            if (rc == null) continue;
            rc.fled = fled;
            Mystery.Sighting s = new Mystery.Sighting(p.getUUID(), p.getName().getString(), true, rc);
            s.told = true;
            m.sightings.add(s);
            Crime.tellPlayer(p, "You saw " + m.kind.word + " at " + m.place + ": " + rc.describe(new java.util.Random(p.getUUID().hashCode())));
        }
    }

    // ------------------------------------------------------------------ for the tests and the stage

    static Mystery commitNow(ServerLevel level, VillageFolkEntity f, Mystery.Kind kind, @Nullable VillageFolkEntity victim, @Nullable BlockPos target) {
        Villages.Village v = f.ownerId() == null ? null : Villages.get(f.ownerId());
        if (v == null) return null;
        if (target == null && kind == Mystery.Kind.SHOPLIFTING) target = shopNear(level, v, f);
        if (target == null && kind == Mystery.Kind.BURGLARY && victim != null) target = Mischief.chestOf(level, victim);
        if (target == null && kind == Mystery.Kind.VANDALISM) target = Mischief.toBreak(level, v, f, victim);
        return commit(level, v, f, kind, victim, target, null, null);
    }
}
