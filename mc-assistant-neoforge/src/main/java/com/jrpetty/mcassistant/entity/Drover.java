package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.AssistantEntity.StationTask;
import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Animals for the pen. A rancher whose pen has no pair to breed goes out and fetches a wild sheep,
 * cow, pig or chicken home, as a player would: it holds out what the animal eats (wheat for sheep
 * and cows, a carrot for a pig, seeds for a hen) and walks slowly home with the animal following
 * its hand; or, with no feed to hand, it puts one of its leads on it. Then another of the same
 * kind, until there is a pair. Only if there is nothing
 * wild for fifty blocks round does the village buy a drover's pair (two sheep and two hens) —
 * once, and in the chronicle.
 */
public final class Drover {

    /** The tag on an animal that is the village's own (brought home or bought): not game for the hunters. */
    public static final String HERD = "mca_herd";

    /** What a drover asks for a pair of sheep and a pair of hens. */
    static final int DROVER_PRICE = 12;

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();

    private Drover() {}

    /** One animal being fetched. */
    static final class Drive {
        final UUID animal;
        final BlockPos pen;
        final long started;
        boolean leading;
        /** [goods469] The town it is being bought of (paid for when it is home), or null. */
        @Nullable UUID of;
        /** [flock472] The others of the same flock coming along with it after the feed: bought with it, each paid for when it is home. */
        final List<UUID> also = new java.util.ArrayList<>();
        /** [flock472] Since when it has stood waiting for one of those to catch up (game time), or -1. */
        long waiting = -1L;
        /** Fetched by its feed held out, not on a lead: what it is holding, and what it held before. */
        @Nullable ItemStack lure;
        ItemStack heldBefore = ItemStack.EMPTY;
        int walked = -1000;
        /** [work97] A roundabout leg being walked, till when; the side it bears off to, and how far off the straight way it last did. */
        @Nullable BlockPos leg;
        int legUntil, side = 1, turn;
        /** [work97] The nearest it has come to the animal, and the animal to the pen, and when either last got nearer. */
        double toAnimal = Double.MAX_VALUE, toPen = Double.MAX_VALUE;
        long gained;
        /** Where the animal was last seen, for the lead if it dies or wanders off loaded ground. */
        BlockPos seen;

        Drive(UUID animal, BlockPos pen, long started) {
            this.animal = animal;
            this.pen = pen;
            this.started = started;
            this.gained = started;
            this.seen = pen;
        }
    }

    private static final Map<UUID, Drive> DRIVES = new ConcurrentHashMap<>();
    /** The day each rancher last went looking and found nothing to fetch. */
    private static final Map<UUID, Long> LOOKED = new ConcurrentHashMap<>();
    /** Animals a fetch failed on, and the day: not tried again that day. */
    private static final Map<UUID, Long> GAVE_UP = new ConcurrentHashMap<>();

    public static void resetForTests() {
        DRIVES.clear();
        LOOKED.clear();
        GAVE_UP.clear();
        PENS.clear();
        PEN_LOOKED.clear();
        OPENED.clear();
        KEPT.clear();
    }

    // ------------------------------------------------------------------ the herd kept to its ground [work97]

    /** How far from the middle of an open pasture its herd grazes. */
    private static final double GRAZES = 5.0;
    /** How far out one of the town's own is still fetched back to an open pasture. */
    private static final int STRAYS = 40;
    /** Whether each rancher's ground had a breeding pair on it when it last looked it over. */
    private static final Map<UUID, Boolean> KEPT = new ConcurrentHashMap<>();

    /**
     * [work97] The herd keeps to its ground, as one with somebody minding it does. Only one pasture in a town has a fence round it, and
     * whatever was led home to the others had wandered off by the evening: a city's fourteen ranchers brought animals in for sixty
     * days and had eleven to show for it. The town's own animals about a pasture (those brought home, bought, or born to them) graze
     * within a few steps of its middle, and one that has strayed a little way is called back.
     */
    static void keep(ServerLevel level, BlockPos pasture, double grazes) {
        java.util.Set<EntityType<?>> own = new java.util.HashSet<>();
        List<Animal> about = level.getEntitiesOfClass(Animal.class, new AABB(pasture).inflate(20, 8, 20),
            a -> a.isAlive() && farmed(a) && !a.isLeashed());
        for (Animal a : about) if (a.getTags().contains(HERD)) own.add(a.getType());
        for (Animal a : about) {
            // Its own young, born on the ground: the town's as their dams are.
            if (a.isBaby() && !a.hasCustomName() && own.contains(a.getType()) && a.distanceToSqr(pasture.getCenter()) < 12.0 * 12.0) a.addTag(HERD);
            if (!a.getTags().contains(HERD)) continue;
            if (a.hasRestriction() && !a.getRestrictCenter().equals(pasture) && a.getRestrictCenter().distSqr(a.blockPosition()) < pasture.distSqr(a.blockPosition())) continue;
            a.restrictTo(pasture, (int) grazes);
            // Out past where they graze: called back (a beast with no player about stands where it is, and would stand there for good).
            if (a.distanceToSqr(pasture.getCenter()) > (grazes + 2.0) * (grazes + 2.0) && a.getNavigation().isDone()) {
                a.getNavigation().moveTo(pasture.getX() + 0.5, pasture.getY(), pasture.getZ() + 0.5, 1.0D);
            }
        }
    }

    /** How its herd's ground is kept: the fenced pen's animals inside the fence, an open pasture's about its middle. */
    private static double grazes(UUID village, BlockPos pasture) {
        Pen p = pen(village);
        return p != null && p.centre().equals(pasture) ? 3.0 : GRAZES;
    }

    /**
     * [work97] The most ranchers a town has a use for: those with a herd on their ground, and two more getting one together (a rancher
     * not seen at its ground yet counts as having one). A trade's share goes by the town's size alone, and a city whose country has few
     * animals left had fourteen hands out looking for a pair.
     */
    public static int room(@Nullable UUID village) {
        if (village == null) return 2;
        int kept = 0, penned = 0;
        Pen p = pen(village);
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (a.stationTask() != StationTask.RANCH || !KEPT.getOrDefault(a.getUUID(), true)) continue;
            // [pen461] (However many stand about the one pen, it is work for two.)
            if (p != null && a.workZone() != null && a.workZone().center().equals(p.centre()) && ++penned > PEN_HANDS) continue;
            kept++;
        }
        return kept + 2;
    }

    /**
     * [pen461] The most hands the fenced pen has work for: five blocks by five of it. (Every rancher of the town moved into it the day it was built:
     * sixteen of them, after the same hen.)
     */
    static final int PEN_HANDS = 2;

    /** [pen461] Is this one of the pen's own hands? Those on it already first, and then whoever comes first: two of them, and the same two each day. */
    static boolean keepsThePen(VillageFolkEntity f, Pen p) {
        int before = 0;
        boolean on = f.workZone() != null && f.workZone().center().equals(p.centre());
        for (AssistantEntity a : Villages.folkOf(f.ownerId())) {
            if (a == f || a.stationTask() != StationTask.RANCH) continue;
            boolean theirs = a.workZone() != null && a.workZone().center().equals(p.centre());
            if (theirs != on ? theirs : a.getUUID().compareTo(f.getUUID()) < 0) before++;
        }
        return before < PEN_HANDS;
    }

    /** [pen461] Tests: is it one of the pen's hands? */
    public static boolean keepsThePenForTests(VillageFolkEntity f) {
        Pen p = pen(f.ownerId());
        return p != null && keepsThePen(f, p);
    }

    /** [pen461] Is somebody else after this animal already? */
    private static boolean spokenFor(@Nullable VillageFolkEntity f, Animal a) {
        for (Map.Entry<UUID, Drive> d : DRIVES.entrySet()) if ((d.getValue().animal.equals(a.getUUID()) || d.getValue().also.contains(a.getUUID())) && (f == null || !d.getKey().equals(f.getUUID()))) return true;
        return false;
    }

    /** Tests: whether this rancher's ground had a herd when it last looked. */
    public static void keptForTests(UUID rancher, boolean herd) { KEPT.put(rancher, herd); }

    // ------------------------------------------------------------------ the pen

    /**
     * The village's pen, once it is built (a fenced square with a gate): its middle and its gate.
     * The rancher's ground is the pen from then on, every animal brought home goes in through the
     * gate, and strays from the herd are fetched back.
     */
    public record Pen(BlockPos centre, BlockPos gate) {
        public boolean inside(BlockPos p) {
            return Math.abs(p.getX() - centre.getX()) <= 2 && Math.abs(p.getZ() - centre.getZ()) <= 2;
        }
        /** In, and clear of the gate's mouth: an animal standing just inside the gate walks out
         *  again the moment it opens for the folk going back out. */
        public boolean settled(BlockPos p) {
            return inside(p) && Math.abs(p.getX() - gate.getX()) + Math.abs(p.getZ() - gate.getZ()) > 2;
        }
        /** [gate455] Just outside the gate. */
        public BlockPos mouth() {
            return gate.offset(Integer.signum(gate.getX() - centre.getX()) * (Math.abs(gate.getX() - centre.getX()) >= 3 ? 2 : 0), 0,
                Integer.signum(gate.getZ() - centre.getZ()) * (Math.abs(gate.getZ() - centre.getZ()) >= 3 ? 2 : 0));
        }
        /** [gate455] In the gateway or out in front of it, with no fence between it and the way in. */
        public boolean atTheGate(BlockPos p) {
            int dx = p.getX() - gate.getX(), dz = p.getZ() - gate.getZ();
            if (Math.abs(dx) > 4 || Math.abs(dz) > 4 || Math.abs(p.getY() - gate.getY()) > 2) return false;
            BlockPos m = mouth();
            return dx * (m.getX() - gate.getX()) + dz * (m.getZ() - gate.getZ()) >= 0;
        }
        /** The far side of the pen from the gate: where a folk leads an animal, so it ends up well in. */
        public BlockPos farSide() {
            int dx = Integer.signum(centre.getX() - gate.getX()), dz = Integer.signum(centre.getZ() - gate.getZ());
            return centre.offset(dx * 2, 0, dz * 2);
        }
    }

    private static final Map<UUID, Pen> PENS = new ConcurrentHashMap<>();
    /** When each village's pen was last looked for (the gate is minded every half-second by every folk). */
    private static final Map<UUID, Long> PEN_LOOKED = new ConcurrentHashMap<>();

    /** The pen, looked for at most every half-minute. */
    @Nullable
    static Pen penNow(UUID village, long now) {
        Long at = PEN_LOOKED.get(village);
        if (at != null && now - at < 600) return PENS.get(village);
        PEN_LOOKED.put(village, now);
        Pen p = pen(village);
        if (p == null) PENS.remove(village);
        return p;
    }
    /** Gates the folk opened, and when: they shut them behind them. */
    private static final Map<Long, Long> OPENED = new ConcurrentHashMap<>();

    /** The village's pen, or null before it has one. */
    @Nullable
    public static Pen pen(UUID village) {
        Pen cached = PENS.get(village);
        for (Ledger.Building b : Ledger.buildings(village)) {
            if (!"pen".equals(b.structure())) continue;
            if (cached != null && cached.centre().equals(b.anchor())) return cached;
            BlockPos gate = null;
            for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p
                    : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan("pen", b.anchor(), b.facing(), 13)) {
                if (p.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.GATE) gate = p.pos();
            }
            if (gate == null) continue;
            Pen pen = new Pen(b.anchor().immutable(), gate.immutable());
            PENS.put(village, pen);
            return pen;
        }
        return null;
    }

    /**
     * From a folk's tick: the pen's gate opens for a folk of the village passing through it (or
     * bringing an animal in), and is shut behind them — so the herd stays in. A gate a player
     * opened is the player's to shut.
     */
    public static void gate(VillageFolkEntity f, ServerLevel level) {
        UUID village = f.ownerId();
        if (village == null) return;
        Pen p = penNow(village, level.getGameTime());
        if (p == null || !Arrived.at(level, p.gate())) return;
        BlockPos g = p.gate();
        net.minecraft.world.level.block.state.BlockState st = level.getBlockState(g);
        if (!(st.getBlock() instanceof net.minecraft.world.level.block.FenceGateBlock)) return;
        boolean open = st.getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN);
        long now = level.getGameTime();
        if (!open && passing(f, p, g)) {
            level.setBlock(g, st.setValue(net.minecraft.world.level.block.FenceGateBlock.OPEN, true), 10);
            FolkAction.play(f, FolkAction.Act.OPEN_GATE, 20);                  // [anim]
            level.playSound(null, g, net.minecraft.sounds.SoundEvents.FENCE_GATE_OPEN, net.minecraft.sounds.SoundSource.BLOCKS, 0.8F, 1.0F);
            OPENED.put(g.asLong(), now);
            return;
        }
        Long since = OPENED.get(g.asLong());
        if (open && since != null) keepBack(level, p);
        if (open && since != null && now - since > 30) {
            for (VillageFolkEntity x : level.getEntitiesOfClass(VillageFolkEntity.class, new AABB(g).inflate(7),
                    x -> village.equals(x.ownerId()))) {
                if (passing(x, p, g)) return;                                  // somebody still on the way through
            }
            level.setBlock(g, st.setValue(net.minecraft.world.level.block.FenceGateBlock.OPEN, false), 10);
            level.playSound(null, g, net.minecraft.sounds.SoundEvents.FENCE_GATE_CLOSE, net.minecraft.sounds.SoundSource.BLOCKS, 0.8F, 1.0F);
            OPENED.remove(g.asLong());
        }
    }

    /**
     * [pen92] With the gate open, whatever is loose in the pen and near the gate is turned back from it, as anybody going
     * through a gate keeps the beasts back. The rancher's ground is the pen itself, and on each of its ways in and out the
     * sheep it had brought home walked out past it.
     */
    private static void keepBack(ServerLevel level, Pen p) {
        BlockPos far = p.farSide(), g = p.gate();
        for (Animal a : level.getEntitiesOfClass(Animal.class, new AABB(p.centre()).inflate(3, 2, 3),
                x -> x.isAlive() && !x.isLeashed() && p.inside(x.blockPosition()))) {
            if (Math.abs(a.getBlockX() - g.getX()) + Math.abs(a.getBlockZ() - g.getZ()) > 3) continue;
            boolean led = false;
            for (Drive d : DRIVES.values()) if (d.animal.equals(a.getUUID()) || d.also.contains(a.getUUID())) { led = true; break; }
            if (!led) a.getNavigation().moveTo(far.getX() + 0.5, far.getY(), far.getZ() + 0.5, 1.2D);
        }
    }

    /** On its way through this pen's gate: going in or out, or bringing an animal home to it. */
    private static boolean passing(VillageFolkEntity f, Pen p, BlockPos g) {
        double off = f.distanceToSqr(g.getX() + 0.5, g.getY(), g.getZ() + 0.5);
        if (off > 6.0 * 6.0) return false;
        Drive d = DRIVES.get(f.getUUID());
        if (d != null && d.pen.equals(p.centre())) return true;
        // [gate86] With no animal to bring in, a step or two from it and no sooner: the pen is five across, and one at its far side
        // with somewhere else to be held the gate open on the sheep it had just brought home, which walked out past it.
        if (off > 3.2 * 3.2) return false;
        BlockPos to = f.getNavigation().getTargetPos();
        return to != null && !f.getNavigation().isDone() && p.inside(to) != p.inside(f.blockPosition());
    }

    /** One of the village's own animals got out: back into the pen with it. Returns whether it set off. */
    static boolean fetchStray(VillageFolkEntity f, ServerLevel level, Pen p) {
        UUID village = f.ownerId();
        if (village == null || busy(f) || tooFar(f, p.centre())) return false;
        Animal stray = null;
        double best = Double.MAX_VALUE;
        for (Animal a : level.getEntitiesOfClass(Animal.class, new AABB(p.centre()).inflate(32, 8, 32),
                a -> a.isAlive() && a.getTags().contains(HERD) && !a.isLeashed() && !p.inside(a.blockPosition())
                    && GAVE_UP.getOrDefault(a.getUUID(), -1L) != level.getDayTime() / 24000L)) {
            double dd = a.distanceToSqr(f);
            if (dd < best && !spokenFor(f, a)) { best = dd; stray = a; }
        }
        return stray != null && bringBack(f, level, stray, p.centre(), "one of the herd got out: bringing it back to the pen");
    }

    /** [work97] The same for an open pasture: one of the town's own that has wandered too far to walk back by itself, and is on nobody's ground. */
    private static boolean fetchStray(VillageFolkEntity f, ServerLevel level, BlockPos pasture) {
        if (f.ownerId() == null || busy(f)) return false;
        long today = level.getDayTime() / 24000L;
        Animal stray = null;
        double best = Double.MAX_VALUE;
        for (Animal a : level.getEntitiesOfClass(Animal.class, new AABB(pasture).inflate(STRAYS, 12, STRAYS),
                a -> a.isAlive() && farmed(a) && a.getTags().contains(HERD) && !a.isLeashed() && !a.hasCustomName()
                    && GAVE_UP.getOrDefault(a.getUUID(), -1L) != today)) {
            double dd = a.distanceToSqr(pasture.getCenter());
            if (dd < 16.0 * 16.0 || dd >= best || penned(level, a) || spokenFor(f, a)) continue;
            best = dd;
            stray = a;
        }
        return stray != null && bringBack(f, level, stray, pasture, "one of the herd has strayed: bringing it back");
    }

    private static boolean bringBack(VillageFolkEntity f, ServerLevel level, Animal stray, BlockPos to, String word) {
        UUID village = f.ownerId();
        java.util.function.Predicate<ItemStack> feed = feedFor(stray);
        if (feed != null && f.countCarried(feed) < 1 && f.villageCentre() != null) {
            f.drawFrom(f.villageCentre(), feed, 2, Villages.storesRadius(village));
        }
        Drive d = new Drive(stray.getUUID(), to, level.getGameTime());
        if (feed != null && f.countCarried(feed) > 0) {
            d.lure = held(f, feed);
        } else if (f.countCarried(s -> s.is(Items.LEAD)) < 1) {
            return false;
        }
        DRIVES.put(f.getUUID(), d);
        f.clearQueue();
        f.brain(word);
        return true;
    }

    /** [work97] Too far from its ground to be going after anything there: it goes to its ground first. */
    private static boolean tooFar(VillageFolkEntity f, BlockPos pasture) {
        return pasture.distSqr(f.blockPosition()) > (RANGE + 16.0) * (RANGE + 16.0);
    }

    /** [work97] What a rancher out after an animal is doing, in a few words ("" when it is not): its day read "on a break". */
    static String doing(VillageFolkEntity f) {
        Drive d = DRIVES.get(f.getUUID());
        if (d == null) return "";
        Animal a = f.level() instanceof ServerLevel level && level.getEntity(d.animal) instanceof Animal x ? x : null;
        if (a == null) return "off after an animal for the pens";
        boolean leading = d.leading || d.lure != null && f.distanceToSqr(a) < 9.0 * 9.0;
        return leading ? "leading a " + kind(a) + " home to the pens" : "off to fetch a " + kind(a) + " for the pens";
    }

    /** [work97] Is it coaxing this animal home with its feed (not on a lead)? [flock472] Any of those coming along, too. */
    static boolean following(VillageFolkEntity f, UUID animal) {
        Drive d = DRIVES.get(f.getUUID());
        return d != null && d.lure != null && (d.animal.equals(animal) || d.also.contains(animal));
    }

    /** [idle419] Has it the animal with it now, on the lead or coming after its feed? On its way out to one it has not. */
    static boolean leads(VillageFolkEntity f) {
        Drive d = DRIVES.get(f.getUUID());
        if (d == null) return false;
        if (d.leading) return true;
        return d.lure != null && f.level() instanceof ServerLevel level && level.getEntity(d.animal) instanceof Animal a && f.distanceToSqr(a) < 9.0 * 9.0;
    }

    /** Out fetching an animal: the day's work waits. */
    public static boolean busy(VillageFolkEntity f) {
        return DRIVES.containsKey(f.getUUID());
    }

    /** [flock465] The sheep kept to a pasture while the town wants wool, and the fewest a pasture keeps back when one of them goes to start another flock. */
    static final int WOOL_KEPT = 10, FLOCK = 4;

    /**
     * [flock465] How many sheep a pasture keeps before the rest are mutton: four, as of anything, and ten while the town has beds to make and is not
     * going hungry. Fernshaw, with seventy thousand meals in its stores and sixty beds to make, killed every fifth sheep for the larder.
     */
    static int sheepKept(@Nullable UUID village) {
        return village != null && Market.bedsShort(village) > 0 && !Market.hungry(village) ? WOOL_KEPT : VillageFolkEntity.HERD_KEPT;
    }

    /**
     * [flock465] A sheep a neighbour's pasture can spare, for a rancher with none: one of the town's own, off the nearest pasture with half a dozen of
     * them or more. Sixteen ranchers kept one flock of fifteen sheep between four of them, and the other dozen went out every morning after wild ones
     * there were none of.
     */
    @Nullable
    private static Animal spareSheep(VillageFolkEntity f, ServerLevel level, BlockPos pen, int within) {
        return spareSheep(f, level, pen, within, f.ownerId(), FLOCK + 2);
    }

    /** As above, off the pastures of this town (its own, or the next), where there are so many sheep or more. */
    @Nullable
    private static Animal spareSheep(VillageFolkEntity f, ServerLevel level, BlockPos pen, int within, UUID of, int enough) {
        long today = level.getDayTime() / 24000L;
        Animal best = null;
        double nearest = Double.MAX_VALUE;
        java.util.Set<BlockPos> looked = new java.util.HashSet<>();
        for (AssistantEntity x : Villages.folkOf(of)) {
            if (x == f || x.stationTask() != StationTask.RANCH || x.workZone() == null) continue;
            BlockPos c = x.workZone().center();
            double way = Math.sqrt(c.distSqr(pen));
            if (way < 12.0 || way > within || way >= nearest || !looked.add(c) || !Land.areaLoaded(level, c, 8)) continue;
            List<Sheep> flock = level.getEntitiesOfClass(Sheep.class, new AABB(c).inflate(8, 6, 8), a -> a.isAlive() && !a.isBaby());
            if (flock.size() < enough) continue;
            Sheep one = null;
            for (Sheep a : flock) {
                if (!a.getTags().contains(HERD) || a.hasCustomName() || a.isLeashed() || a.isInLove() || spokenFor(f, a)
                    || GAVE_UP.getOrDefault(a.getUUID(), -1L) == today) continue;
                if (one == null || a.distanceToSqr(pen.getCenter()) < one.distanceToSqr(pen.getCenter())) one = a;
            }
            if (one != null) { best = one; nearest = way; }
        }
        return best;
    }

    /** [goods469] How far off the next town's pasture may lie for a sheep to be bought there and walked home, and what one costs (coin, or its worth in goods). */
    static final int DROVE = 220, SHEEP_PRICE = 5;
    /** And how far when it sets out by the middle of the morning: a good quarter of a day there and back, and home well before dark. */
    private static final int FAR_DROVE = 300;
    private static final long FAR_DROVE_BY = 4000L;

    /**
     * [goods469] Nothing wild and nothing to spare in its own town: a sheep bought of the next. A town of three hundred had six ranchers and four sheep,
     * everything wild for a hundred blocks round long since in somebody's pen, and thirty beds wanting for the wool; its neighbour kept eighty-five.
     * Not of a town it is at war with or has shut its trade to; and a town that wants wool itself keeps its ten to a pasture.
     */
    private static boolean buySheep(VillageFolkEntity f, ServerLevel level, BlockPos pen) {
        Villages.Village v = Villages.get(f.ownerId());
        if (v == null) return false;
        Animal best = null;
        Villages.Village of = null;
        for (Villages.Village o : Villages.every()) {
            if (o.id().equals(v.id()) || !o.dim().equals(level.dimension()) || Wars.atWar(v.id(), o.id()) || Rivalry.embargoed(v.id(), o.id())) continue;
            if (!TownImports.couldPay(level, v, o.id(), SHEEP_PRICE)) continue;
            Animal a = spareSheep(f, level, pen, Math.floorMod(level.getDayTime(), 24000L) < FAR_DROVE_BY ? FAR_DROVE : DROVE, o.id(), Math.max(FLOCK + 2, sheepKept(o.id()) + 1));
            if (a == null || best != null && a.distanceToSqr(pen.getCenter()) >= best.distanceToSqr(pen.getCenter())) continue;
            best = a;
            of = o;
        }
        if (best == null || !bringBack(f, level, best, pen, "off to buy a sheep of " + Villages.name(of.id()))) return false;
        Drive d = DRIVES.get(f.getUUID());
        d.of = of.id();
        if (d.lure != null) alsoOf(f, level, v, d, best, Math.max(FLOCK + 1, sheepKept(of.id())));
        if (!d.also.isEmpty()) f.brain("off to buy " + Decor.number(1 + d.also.size()) + " sheep of " + Villages.name(of.id()));
        String town = Villages.name(of.id());
        FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), town + " has more sheep than it can count. I'm off to buy one.",
            "Empty pen, full pens at " + town + ". I know where I'm going.",
            "I'll walk to " + town + " and come back with a sheep.",
            "No wool without a sheep. " + town + " will sell me one.",
            "Off to " + town + " for a sheep. Keep the gate shut behind me.",
            "There's nothing wild left round here. I'll buy from " + town + ".",
            "A sheep from " + town + " today, a flock by spring."));
        return true;
    }

    /** [flock472] The most sheep one rancher walks home at a time. */
    static final int DROVE_HEADS = 3;

    /**
     * [flock472] The others it buys with the first: two more of the same flock, if the pasture keeps its own and the town can pay for them. A rancher
     * walked four hundred blocks for one sheep, when a sheaf of wheat brings three along as well as one.
     */
    private static void alsoOf(VillageFolkEntity f, ServerLevel level, Villages.Village v, Drive d, Animal first, int keep) {
        List<Sheep> flock = level.getEntitiesOfClass(Sheep.class, first.getBoundingBox().inflate(10, 6, 10), a -> a.isAlive() && !a.isBaby());
        int over = flock.size() - 1 - keep;
        flock.removeIf(a -> a == first || !a.getTags().contains(HERD) || a.hasCustomName() || a.isLeashed() || a.isInLove() || spokenFor(f, a));
        flock.sort(java.util.Comparator.comparingDouble(a -> a.distanceToSqr(first)));
        for (Sheep a : flock) {
            if (d.also.size() >= DROVE_HEADS - 1 || d.also.size() >= over || !TownImports.couldPay(level, v, d.of, SHEEP_PRICE * (d.also.size() + 2))) return;
            d.also.add(a.getUUID());
        }
    }

    /** [flock472] Those coming along, and near enough to be: each after the hand; whether one of them is to be waited for. */
    private static boolean bringAlong(VillageFolkEntity f, Drive d) {
        if (d.also.isEmpty() || !(f.level() instanceof ServerLevel level)) return false;
        List<UUID> behind = new java.util.ArrayList<>();
        for (UUID id : List.copyOf(d.also)) {
            if (!(level.getEntity(id) instanceof Animal a) || !a.isAlive()) { d.also.remove(id); continue; }
            double gap = f.distanceToSqr(a);
            if (gap > 2.5 * 2.5) a.getNavigation().moveTo(f, 1.15D);
            if (gap > 5.0 * 5.0) behind.add(id);
        }
        long now = level.getGameTime();
        if (behind.isEmpty()) { d.waiting = -1L; return false; }
        if (d.waiting < 0) d.waiting = now;
        if (now - d.waiting < 200L) return true;
        // Ten seconds, and it is not coming (stuck behind a rock, or gone back to its grass): left, and the other town's still.
        d.also.removeAll(behind);
        d.waiting = -1L;
        return false;
    }

    /** [goods469] So many beds short, and two sheep to a pasture will not do. */
    private static final int BEDS_MANY = 8;
    /** How far the rancher looks for wild animals. */
    static final int RANGE = 48;
    /**
     * [wool424] How far it goes when there is nothing nearer, and how far up or down the ground may lie. A hill town had a dozen sheep in the
     * country round it, the nearest fifty and seventy blocks from its two pastures or a bank below them, two ranchers with empty
     * ground, and a bed wanting in two dozen places of its new houses for want of wool.
     */
    static final int FAR = 112, RISE = 40;
    /** A long fetch sets out by the early afternoon, so it is home by dark. */
    private static final long FAR_BY = 7000L;

    /**
     * The rancher's look round: if the pen has no breeding pair, go and fetch an animal (with a
     * lead), or — nothing wild anywhere near — have the drover's pair brought in. Returns whether
     * it set off (or the pair came).
     */
    public static boolean consider(VillageFolkEntity f, ServerLevel level) {
        if (f.stationTask() != StationTask.RANCH || busy(f) || f.workZone() == null) return false;
        UUID village = f.ownerId();
        if (village == null || !Clock.day(level) || Raids.underAlarm(village)) return false;
        BlockPos pen = f.workZone().center();
        if (!Land.areaLoaded(level, pen, RANGE)) return false;
        Pen built = pen(village);
        // [work97] From its ground, and not from its bed: a city's pastures lie two and three hundred blocks out, and a rancher that saw
        // (from the square) that its pen was empty set off across the whole country after a pig out there, on a walk no path went the
        // length of. It stood three minutes at it, five times a day, and never once got to its ground.
        if (tooFar(f, pen)) {
            Links.again(f);                                               // asked again on the way, and as soon as it is there
            return false;
        }
        boolean fenced = built != null && built.centre().equals(pen);
        keep(level, pen, fenced ? 3.0 : GRAZES);
        if (fenced ? fetchStray(f, level, built) : fetchStray(f, level, pen)) return true;
        Map<EntityType<?>, Integer> herd = herd(level, pen, Math.max(8, Math.min(16, f.workZone().radius())));
        boolean pair = false;
        for (int n : herd.values()) if (n >= 2) pair = true;
        KEPT.put(f.getUUID(), pair);
        // A pair to breed is enough — unless none of it is sheep: the wool is the village's beds.
        // [fletcher] And a pair of hens where the town keeps a fletcher: the coop's feathers are its arrows' flights.
        boolean hens = Fletchers.keeps(village) && herd.getOrDefault(EntityType.CHICKEN, 0) < 2;
        // [goods469] And a flock of six while a town is many beds short: two to a pasture is what four sheep and thirty folk on the floor had come of.
        int flock = Market.bedsShort(village) >= BEDS_MANY ? 6 : 2;
        if (pair && herd.getOrDefault(EntityType.SHEEP, 0) >= flock && !hens) return false;
        long today = level.getDayTime() / 24000L;
        boolean sheep = herd.getOrDefault(EntityType.SHEEP, 0) < flock;
        EntityType<?> only = !pair ? null : sheep ? EntityType.SHEEP : EntityType.CHICKEN;
        // [wool424] Sheep before anything else while the town has folk with no bed of their own.
        boolean woolFirst = sheep && (only == null || only == EntityType.SHEEP) && (Settlers.unhoused(village) > 0 || Market.bedsShort(village) > 0);
        Animal wild = woolFirst ? wild(f, level, pen, herd, today, EntityType.SHEEP, RANGE) : null;
        boolean longWay = Math.floorMod(level.getDayTime(), 24000L) < FAR_BY;
        // [flock465] Then one a neighbour can spare, before the far side of the country.
        Animal spare = wild == null && woolFirst ? spareSheep(f, level, pen, longWay ? FAR : RANGE) : null;
        if (spare != null && bringBack(f, level, spare, pen, "bringing a sheep over from a neighbour's pasture to start a flock")) return true;
        if (wild == null && woolFirst && longWay) wild = wild(f, level, pen, herd, today, EntityType.SHEEP, FAR);
        if (wild == null && woolFirst && longWay && buySheep(f, level, pen)) return true;
        if (wild == null) wild = wild(f, level, pen, herd, today, only, RANGE);
        if (wild == null && longWay && !pair) wild = wild(f, level, pen, herd, today, null, FAR);
        // Feed held out is how anybody fetches a sheep home: a lead only when there is none to hand.
        if (wild != null) {
            java.util.function.Predicate<ItemStack> feed = feedFor(wild);
            if (feed != null && f.countCarried(feed) < 1 && f.villageCentre() != null) {
                f.drawFrom(f.villageCentre(), feed, 2, Villages.storesRadius(village));
            }
            if (feed != null && f.countCarried(feed) > 0) {
                Drive d = new Drive(wild.getUUID(), pen, level.getGameTime());
                d.lure = held(f, feed);
                DRIVES.put(f.getUUID(), d);
                f.clearQueue();
                f.brain("off to coax a wild " + kind(wild) + " home with " + feed(d.lure));
                FolkTalk.speak(f, "There's a " + kind(wild) + " out there with no home. " + upper(feed(d.lure))
                    + " and it'll follow me in.");
                return true;
            }
        }
        if (wild != null && f.countCarried(s -> s.is(Items.LEAD)) < 1) {
            // A lead from the stores (the market sells them, and players bring them).
            Villages.Village v = Villages.get(village);
            if (v != null && Crafts.take(level, v, s -> s.is(Items.LEAD), 1)) {
                ItemStack back = f.insertItem(new ItemStack(Items.LEAD));
                if (!back.isEmpty()) Crafts.store(level, v, back);
            }
        }
        if (wild != null && f.countCarried(s -> s.is(Items.LEAD)) > 0) {
            DRIVES.put(f.getUUID(), new Drive(wild.getUUID(), pen, level.getGameTime()));
            f.clearQueue();
            f.brain("off to fetch a wild " + kind(wild) + " home");
            FolkTalk.speak(f, "There's a " + kind(wild) + " out there with no home. I'll fetch it in.");
            return true;
        }
        if (wild != null) return false;                                  // animals, but no lead: the stores may send one
        if (pair) return false;                                          // the drover's pair is for an empty pen
        if (LOOKED.getOrDefault(f.getUUID(), -1L) == today) return false;
        LOOKED.put(f.getUUID(), today);
        // Nothing wild for fifty blocks: the drover's pair, once — bought out of the treasury.
        if (Ledger.note(village, "kit.drove") != null) return false;
        String paidIn = null;
        if (EconomyEra.moneyless(village) && EconomyEra.tracked(village)) {
            // [econ7] No coin in the town: the drover takes goods for the pair, out of the stores.
            Villages.Village v = Villages.get(village);
            paidIn = v == null ? null : Barter.payPedlar(level, v, DROVER_PRICE);
            if (paidIn == null) return false;
        } else if (Ledger.coins(village) < DROVER_PRICE) {
            Market.saveFor(village, "drover", DROVER_PRICE, level.getGameTime());       // the wages leave it put by
            return false;
        }
        Market.bought(village, "drover");
        if (paidIn == null) {
            CoinCensus.flow(village, CoinCensus.Flow.IMPORT, Ledger.takeCoins(village, DROVER_PRICE));   // [econ-1a] the drover's coin leaves town
            Economy.spent(village, DROVER_PRICE);
        }
        Ledger.note(village, "kit.drove", Long.toString(today));
        int put = 0;
        for (EntityType<? extends Animal> type : List.<EntityType<? extends Animal>>of(EntityType.SHEEP, EntityType.SHEEP,
                EntityType.CHICKEN, EntityType.CHICKEN)) {
            Animal a = type.create(level);
            if (a == null) continue;
            int x = pen.getX() + level.getRandom().nextInt(5) - 2, z = pen.getZ() + level.getRandom().nextInt(5) - 2;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            a.moveTo(x + 0.5, y, z + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
            a.setPersistenceRequired();
            a.addTag(HERD);
            if (level.addFreshEntity(a)) put++;
        }
        if (put == 0) return false;
        Villages.tell(village, today, "A drover came by and sold " + Villages.name(village)
            + " a pair of sheep and a pair of hens for " + (paidIn != null ? paidIn + " out of the stores" : DROVER_PRICE + " coin")
            + ": there was nothing wild to be had for miles.");
        FolkTalk.speak(f, "No wild animals for miles, so I bought a drover's pair. Sheep and hens!");
        f.brain("bought the drover's pair");
        return true;
    }

    /** How far a leg of a roundabout way is. */
    private static final double LEG = 16.0;

    /**
     * [work97] On its way to the animal, or home with it. Out in the country the straight way often stops short, at a cliff's foot or a
     * pond: a rancher stood there with a cow at its elbow, forty blocks from its pasture, till the cow was let go again. Where no path
     * goes the length of it, nor much of the way, it bears off to one side or the other, a leg at a time, the way anybody leading a beast
     * goes round, and keeps to the side it took.
     */
    private static void walk(VillageFolkEntity f, ServerLevel level, Drive d, BlockPos to, double speed, int every) {
        boolean stood = f.getNavigation().isDone();
        if (d.leg != null && f.tickCount < d.legUntil && d.leg.distSqr(f.blockPosition()) > 2.0 * 2.0 && !f.blockPosition().closerThan(to, LEG / 2)) {
            // Part way along a leg (it stops for the animal to catch up, and goes on).
            if (stood) f.getNavigation().moveTo(d.leg.getX() + 0.5, d.leg.getY(), d.leg.getZ() + 0.5, speed);
            return;
        }
        if (!stood && f.tickCount - d.walked <= every) return;
        d.walked = f.tickCount;
        d.leg = null;
        f.walkByStops(to, speed);
        double left = Math.sqrt(to.distSqr(f.blockPosition()));
        if (left < 12.0) return;
        net.minecraft.world.level.pathfinder.Path p = f.getNavigation().getPath();
        if (p != null && (p.canReach() || p.getEndNode() != null && Math.sqrt(p.getEndNode().asBlockPos().distSqr(to)) < left - 10.0)) {
            d.turn = 0;
            return;
        }
        // Along whatever is in the way: as near the straight way as it can, from the bearing it was on.
        double dir = Math.atan2(to.getZ() - f.getZ(), to.getX() - f.getX());
        for (int look = 0; look < 2; look++) {
            for (int turn = look == 0 ? Math.max(0, d.turn - 35) : 35; turn <= 140; turn += 35) {
                double a = dir + Math.toRadians(d.side * turn);
                BlockPos at = f.surfaceAt((int) Math.round(f.getX() + Math.cos(a) * LEG), (int) Math.round(f.getZ() + Math.sin(a) * LEG));
                if (at == null || !level.getFluidState(at.below()).isEmpty()) continue;
                net.minecraft.world.level.pathfinder.Path leg = f.getNavigation().createPath(at, 1);
                if (leg == null || !leg.canReach()) continue;
                f.getNavigation().moveTo(leg, speed);
                d.leg = at.immutable();
                d.turn = turn;
                d.legUntil = f.tickCount + 300;
                return;
            }
            d.side = -d.side;                                             // no way on that side: the other
            d.turn = 0;
        }
    }

    /** Walk the fetch a step: to the animal, the lead on, and home with it. Called every half-second. */
    public static void drive(VillageFolkEntity f, ServerLevel level) {
        Drive d = DRIVES.get(f.getUUID());
        if (d == null) return;
        Entity e = level.getEntity(d.animal);
        Animal a = e instanceof Animal an && an.isAlive() ? an : null;
        if (a != null) d.seen = a.blockPosition();
        // [work97] Given up when neither the folk nor the animal has got any nearer for half a minute or a minute (it is over water, or up a bank
        // there is no way up), and not at three minutes whatever came of them: a long way home was let go of a few steps short, and one
        // that could not be reached had the whole three minutes, five times over, till the day was gone.
        long now = level.getGameTime();
        if (a != null) {
            double near = Math.sqrt(f.distanceToSqr(a)), left = Math.sqrt(a.distanceToSqr(d.pen.getCenter()));
            if (near > 7.0 ? near < d.toAnimal - 2.0 : left < d.toPen - 1.5) {
                if (near > 7.0) d.toAnimal = near; else { d.toPen = left; d.toAnimal = Double.MAX_VALUE; }
                d.gained = now;
            }
        }
        // (Longer with it in hand, for the way round; and longer the further there is to go: a walk nobody sees shows no step nearer till it ends.)
        long patience = a == null ? 0L : d.toPen < Double.MAX_VALUE ? 1200L + (long) (Math.sqrt(a.distanceToSqr(d.pen.getCenter())) * 20.0)
            : 600L + (long) (f.distanceTo(a) * 10.0);
        boolean tooLong = now - d.gained > patience || now - d.started > 9000L;
        if (a == null || tooLong || !Clock.day(level) || Raids.underAlarm(f.ownerId())) {
            if (a == null && d.leading) pickUpLeads(f, level, d.seen);   // it died on the lead: the lead lies there
            if (tooLong || a == null) GAVE_UP.put(d.animal, level.getDayTime() / 24000L);   // one it couldn't get home: not again today
            LOG.info("[MCA-HERD] {}: {} let {} go after {}s: {} from it, it {} from the pasture at {}; {}", Villages.name(f.ownerId()), f.displayNameCap(),
                a == null ? "an animal" : "a " + kind(a), (now - d.started) / 20, a == null ? "?" : Math.round(f.distanceTo(a)),
                a == null ? "?" : Math.round(Math.sqrt(a.distanceToSqr(d.pen.getCenter()))), d.pen.toShortString(),
                a == null ? "it is gone (last at " + d.seen.toShortString() + ")" : tooLong ? "no nearer; it stands at " + a.blockPosition().toShortString()
                    + ", the folk at " + f.blockPosition().toShortString() : "the day over, or the alarm");
            Links.again(f);
            stop(f, a, d, false);
            return;
        }
        if (d.lure != null) {
            lure(f, a, d);
            return;
        }
        if (!d.leading) {
            if (f.distanceToSqr(a) < 3.0 * 3.0) {
                if (f.removeMatching(s -> s.is(Items.LEAD), 1) != 1) { stop(f, a, d, false); return; }
                a.setLeashedTo(f, true);
                d.leading = true;
                f.brain("the lead on a " + kind(a) + ", walking it home");
                return;
            }
            walk(f, level, d, a.blockPosition(), 0.8D, 60);
            return;
        }
        if (!a.isLeashed()) {                                            // it slipped the lead: pick it up, after it again
            pickUpLeads(f, level, a.blockPosition());
            d.leading = false;
            return;
        }
        // Not too far ahead: a lead pulled taut snaps. Wait for it to come up.
        if (f.distanceToSqr(a) > 5.0 * 5.0) {
            f.getNavigation().stop();
            f.getLookControl().setLookAt(a);
            return;
        }
        // Home: the animal inside the pen's ground (a led animal hangs back a few blocks on its lead).
        if (home(f, a, d)) {
            stop(f, a, d, true);
            return;
        }
        walk(f, level, d, goal(f, d, a), 0.6D, 60);
    }

    /**
     * An animal still on this folk's lead with no fetch under way — the server restarted mid-fetch
     * (the fetch is not saved, the lead is): let it off where it stands and put the lead away.
     */
    public static void tidy(VillageFolkEntity f, ServerLevel level) {
        if (busy(f) || Riding.leading(f)) return;                       // (a caravan's donkey on its lead: Riding)
        for (Animal a : level.getEntitiesOfClass(Animal.class, f.getBoundingBox().inflate(12),
                x -> x.isLeashed() && x.getLeashHolder() == f)) {
            a.dropLeash(true, false);
            ItemStack left = f.insertItem(new ItemStack(Items.LEAD));
            if (!left.isEmpty()) f.spawnAtLocation(left);
        }
    }

    /** The leads lying about a spot, back into the pack. */
    private static void pickUpLeads(VillageFolkEntity f, ServerLevel level, BlockPos at) {
        for (net.minecraft.world.entity.item.ItemEntity lead : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new AABB(at).inflate(12), i -> i.isAlive() && i.getItem().is(Items.LEAD))) {
            ItemStack left = f.insertItem(lead.getItem().copy());
            if (left.isEmpty()) lead.discard();
            else lead.setItem(left);
        }
    }

    /** The fetch is over: the lead off (and back in the pack), home or not. */
    /**
     * Coaxing an animal home with its feed held out: up to it, and then slowly home with it
     * following the hand; a step back for it when it lags, as anybody leading a sheep with a sheaf
     * of wheat does. In the pen it is given the feed, and the hand put away.
     */
    private static void lure(VillageFolkEntity f, Animal a, Drive d) {
        if (!d.lure.isEmpty() && !f.getMainHandItem().is(d.lure.getItem())) {
            d.heldBefore = f.getMainHandItem().copy();
            f.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, d.lure.copy());
        }
        double gap = f.distanceToSqr(a);
        if (home(f, a, d)) {
            // Home: it gets what it followed.
            f.removeMatching(s -> s.is(d.lure.getItem()), 1);
            if (a.getAge() == 0 && !a.isBaby()) a.setInLove(null);
            f.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            stop(f, a, d, true);
            return;
        }
        if (gap > 7.0 * 7.0) {
            // Too far for it to smell the feed: walk up to it again ([work97] a long way off, by the town's walk map, a stop at a time).
            walk(f, (ServerLevel) f.level(), d, a.blockPosition(), 0.8D, 40);
            return;
        }
        // Near enough: it follows the hand.
        // [rails461] If it can: with the pen's back fence between them it stood with its beak to the rails and the folk stood waiting for it, till it was
        // let go. Round to its side of the fence, then, and up to it; from there it follows, round to the gate and in.
        net.minecraft.world.level.pathfinder.Path way = a.getNavigation().createPath(f, 0);
        if ((way == null || !way.canReach()) && gap > 1.6 * 1.6) {
            walk(f, (ServerLevel) f.level(), d, itsSide(f, a, d), 0.8D, 40);
            f.getLookControl().setLookAt(a);
            return;
        }
        a.getNavigation().moveTo(way, 1.1D);
        a.getLookControl().setLookAt(f, 30.0F, 30.0F);
        f.getLookControl().setLookAt(a);
        boolean wait = bringAlong(f, d);
        if (gap > 4.0 * 4.0 || wait) {
            f.getNavigation().stop();                                    // let it catch up
            return;
        }
        walk(f, (ServerLevel) f.level(), d, goal(f, d, a), 0.5D, 40);
    }

    /**
     * A hunter (or anybody) who has come on an animal the village's pens are short of brings it
     * home alive instead: with its feed held out, or on a lead. Returns whether it set off.
     */
    public static boolean fetchHome(VillageFolkEntity f, ServerLevel level, Animal a) {
        if (busy(f) || f.ownerId() == null) return false;
        BlockPos pen = penShortOf(level, f.ownerId(), a.getType());
        if (pen == null) return false;
        java.util.function.Predicate<ItemStack> feed = feedFor(a);
        Drive d = new Drive(a.getUUID(), pen, level.getGameTime());
        if (feed != null && f.countCarried(feed) > 0) {
            d.lure = held(f, feed);
        } else if (f.countCarried(s -> s.is(Items.LEAD)) < 1) {
            return false;
        }
        DRIVES.put(f.getUUID(), d);
        f.clearQueue();
        f.brain("bringing a wild " + kind(a) + " home alive for the pens");
        FolkTalk.speak(f, "The pens are short of " + kind(a) + "s. This one's coming home with me, alive.");
        return true;
    }

    /** A rancher's pen in the village with fewer than a breeding pair of this kind, or null. */
    @Nullable
    static BlockPos penShortOf(ServerLevel level, UUID village, EntityType<?> type) {
        for (AssistantEntity x : Villages.folkOf(village)) {
            if (x.stationTask() != StationTask.RANCH || x.workZone() == null) continue;
            BlockPos pen = x.workZone().center();
            if (!Land.areaLoaded(level, pen, 8)) continue;
            Map<EntityType<?>, Integer> herd = herd(level, pen, Math.max(8, Math.min(16, x.workZone().radius())));
            if (herd.getOrDefault(type, 0) < 2) return pen;
        }
        return null;
    }

    /**
     * Is it home? Inside the fence, when the village has built its pen and this is where it is
     * going; otherwise on the pen's ground (a led animal hangs back a few blocks on its lead).
     */
    private static boolean home(VillageFolkEntity f, Animal a, Drive d) {
        Pen p = f.ownerId() == null ? null : pen(f.ownerId());
        if (p != null && p.centre().equals(d.pen)) return p.settled(a.blockPosition());
        double dx = a.getX() - (d.pen.getX() + 0.5), dz = a.getZ() - (d.pen.getZ() + 0.5);
        return dx * dx + dz * dz < (d.lure != null ? 5.0 * 5.0 : 6.0 * 6.0);
    }

    /** [rails461] The ground the animal stands on; pressed up to the pen's fence from outside, the cell it stands in is the fence's: the one beyond it. */
    private static BlockPos itsSide(VillageFolkEntity f, Animal a, Drive d) {
        BlockPos at = a.blockPosition();
        Pen p = f.ownerId() == null ? null : pen(f.ownerId());
        if (p == null || !p.centre().equals(d.pen)) return at;
        int dx = at.getX() - p.centre().getX(), dz = at.getZ() - p.centre().getZ();
        if (Math.max(Math.abs(dx), Math.abs(dz)) != 3) return at;
        return at.offset(Math.abs(dx) == 3 ? Integer.signum(dx) : 0, 0, Math.abs(dz) == 3 ? Integer.signum(dz) : 0);
    }

    /** Where the fetch walks to: the far side of the built pen (the animal following ends up well
     *  in, not in the gate's mouth), or the pen's ground. */
    private static BlockPos goal(VillageFolkEntity f, Drive d, Animal a) {
        Pen p = f.ownerId() == null ? null : pen(f.ownerId());
        if (p == null || !p.centre().equals(d.pen)) return d.pen;
        // [gate455] The beast to the gate first, and then in. Straight for the far side, a rancher was in by the gate with the pig still coming
        // up behind the back fence: nose to nose through the rails, two blocks apart, till it was let go; and then the same again.
        return p.inside(a.blockPosition()) || p.atTheGate(a.blockPosition()) ? p.farSide() : p.mouth();
    }

    /**
     * [lure454] One of the feed it has on it, out of its pack or out of its hand. (Only the pack was looked through, for feed counted in
     * both: a rancher with the wheat in its hand set out with nothing to show the sheep, and its whole turn failed there and then.)
     */
    @Nullable
    private static ItemStack held(VillageFolkEntity f, java.util.function.Predicate<ItemStack> feed) {
        for (ItemStack s : f.getInventoryItems()) if (!s.isEmpty() && feed.test(s)) return s.copyWithCount(1);
        for (ItemStack s : List.of(f.getMainHandItem(), f.getOffhandItem())) if (!s.isEmpty() && feed.test(s)) return s.copyWithCount(1);
        return null;
    }

    /** Tests: the feed it would hold out. */
    @Nullable
    public static ItemStack heldForTests(VillageFolkEntity f, java.util.function.Predicate<ItemStack> feed) { return held(f, feed); }

    /** The feed it holds out, in words ("some wheat", "a handful of seeds", "a carrot"). */
    private static String feed(@Nullable ItemStack lure) {
        if (lure == null) return "a bit of feed";
        if (lure.is(Items.WHEAT)) return "some wheat";
        if (lure.is(Items.WHEAT_SEEDS) || lure.is(Items.BEETROOT_SEEDS) || lure.is(Items.MELON_SEEDS) || lure.is(Items.PUMPKIN_SEEDS)) return "a handful of seeds";
        return Crafts.named(lure);
    }

    private static String upper(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** What an animal will follow, or null if it follows nothing a village grows. */
    @Nullable
    static java.util.function.Predicate<ItemStack> feedFor(Animal a) {
        if (a instanceof net.minecraft.world.entity.animal.Sheep || a instanceof net.minecraft.world.entity.animal.Cow) {
            return s -> s.is(Items.WHEAT);
        }
        if (a instanceof net.minecraft.world.entity.animal.Pig) return s -> s.is(Items.CARROT) || s.is(Items.POTATO) || s.is(Items.BEETROOT);
        if (a instanceof net.minecraft.world.entity.animal.Chicken) {
            return s -> s.is(Items.WHEAT_SEEDS) || s.is(Items.BEETROOT_SEEDS) || s.is(Items.MELON_SEEDS) || s.is(Items.PUMPKIN_SEEDS);
        }
        if (a instanceof net.minecraft.world.entity.animal.Rabbit) return s -> s.is(Items.CARROT) || s.is(Items.DANDELION);
        return null;
    }

    private static void stop(VillageFolkEntity f, @Nullable Animal a, Drive d, boolean home) {
        DRIVES.remove(f.getUUID());
        if (d.lure != null && f.getMainHandItem().is(d.lure.getItem())) {
            f.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, d.heldBefore);   // the feed put away
        }
        if (a != null && a.isLeashed() && a.getLeashHolder() == f) {
            a.dropLeash(true, false);
            ItemStack left = f.insertItem(new ItemStack(Items.LEAD));
            if (!left.isEmpty()) f.spawnAtLocation(left);
        }
        if (home && a != null) {
            // It was walking to the folk; the folk is about to walk off. It stays where it was brought
            // (the last path it had led back to wherever the folk stood, which could be the gate).
            a.getNavigation().stop();
            boolean ours = a.getTags().contains(HERD);
            a.setPersistenceRequired();
            a.addTag(HERD);
            a.restrictTo(d.pen, (int) grazes(f.ownerId(), d.pen));        // [work97] it grazes here now
            f.brain(ours ? "brought the stray " + kind(a) + " back" : "brought a wild " + kind(a) + " home to the pen");
            Links.again(f);                                               // and off for the next, without waiting its two minutes
            UUID village = f.ownerId();
            if (d.of != null && village != null && f.level() instanceof ServerLevel level) {
                int heads = 1;
                for (UUID id : d.also) {                                  // [flock472] and those that came along with it
                    if (!(level.getEntity(id) instanceof Animal x) || !x.isAlive() || x.distanceToSqr(d.pen.getCenter()) > 14.0 * 14.0) continue;
                    x.getNavigation().moveTo(d.pen.getX() + 0.5, d.pen.getY(), d.pen.getZ() + 0.5, 1.1D);
                    x.setPersistenceRequired();
                    x.addTag(HERD);
                    x.restrictTo(d.pen, (int) grazes(village, d.pen));
                    heads++;
                }
                bought(f, level, village, d, heads);
                return;
            }
            LOG.info("[MCA-HERD] {}: {} brought {} {} to the pasture at {} in {}s", Villages.name(village), f.displayNameCap(), ours ? "back the" : "home a wild",
                kind(a), d.pen.toShortString(), (f.level().getGameTime() - d.started) / 20);
            if (village != null && !ours) {
                Villages.tell(village, f.level().getDayTime() / 24000L,
                    f.displayNameCap() + " brought a wild " + kind(a) + " home to the pen" + (d.lure != null ? ", coaxed with "
                        + feed(d.lure) : " on a lead") + ".");
            }
        }
    }

    /** [goods469] The sheep is home: the town it was bought of has its price. */
    private static void bought(VillageFolkEntity f, ServerLevel level, UUID village, Drive d, int heads) {
        Villages.Village v = Villages.get(village);
        String paid = v == null ? null : TownImports.pay(level, v, d.of, SHEEP_PRICE * heads);
        String sheep = heads == 1 ? "a sheep" : Decor.number(heads) + " sheep";
        long day = level.getDayTime() / 24000L;
        f.brain("home with " + sheep + " from " + Villages.name(d.of));
        LOG.info("[MCA-HERD] {}: {} bought {} of {} for {} and walked home to the pasture at {} in {}s", Villages.name(village), f.displayNameCap(), sheep,
            Villages.name(d.of), paid == null ? "nothing (it had nothing left to give)" : paid, d.pen.toShortString(), (level.getGameTime() - d.started) / 20);
        Villages.tell(village, day, f.displayNameCap() + " walked home " + sheep + " bought of " + Villages.name(d.of) + (paid == null ? "" : " for " + paid) + ".");
        Villages.tell(d.of, day, "sold " + sheep + " to " + Villages.name(village) + (paid == null ? "" : " for " + paid));
    }

    /** The adult animals in the pen, by kind. */
    static Map<EntityType<?>, Integer> herd(ServerLevel level, BlockPos pen, int r) {
        Map<EntityType<?>, Integer> out = new HashMap<>();
        for (Animal a : level.getEntitiesOfClass(Animal.class, new AABB(pen).inflate(r, 6, r),
                a -> a.isAlive() && !a.isBaby() && farmed(a))) {
            out.merge(a.getType(), 1, Integer::sum);
        }
        return out;
    }

    /** [fletcher] The same, a kind first if it has any past the herd kept (the hens, while the fletcher is short of feathers). */
    @Nullable
    static Animal surplus(ServerLevel level, BlockPos pen, int r, int keep, @Nullable EntityType<?> first) {
        return surplus(level, pen, r, keep, keep, first);
    }

    /** [flock465] The same, with so many sheep kept. */
    @Nullable
    static Animal surplus(ServerLevel level, BlockPos pen, int r, int keep, int sheep, @Nullable EntityType<?> first) {
        int kept = Math.max(2, keep);
        Map<EntityType<?>, Integer> herd = herd(level, pen, r);
        EntityType<?> most = null;
        int over = 0;
        for (Map.Entry<EntityType<?>, Integer> e : herd.entrySet()) {
            int past = e.getValue() - (e.getKey() == EntityType.SHEEP ? Math.max(kept, sheep) : kept);
            if (past > over) { over = past; most = e.getKey(); }
        }
        if (first != null && herd.getOrDefault(first, 0) > kept) most = first;
        if (most == null) return null;
        final EntityType<?> kind = most;
        Animal pick = null;
        for (Animal a : level.getEntitiesOfClass(Animal.class, new AABB(pen).inflate(r, 6, r),
                a -> a.isAlive() && !a.isBaby() && a.getType() == kind && !a.hasCustomName() && !a.isLeashed())) {
            if (a.isInLove()) continue;
            // A sheep with its wool on gives it with the meat; otherwise the oldest goes first.
            boolean woolly = a instanceof Sheep sh && !sh.isSheared();
            boolean pickWoolly = pick instanceof Sheep ps && !ps.isSheared();
            if (pick == null || woolly && !pickWoolly || woolly == pickWoolly && a.tickCount > pick.tickCount) pick = a;
        }
        return pick;
    }

    static boolean farmed(Animal a) {
        return a instanceof Sheep || a instanceof Cow || a instanceof Pig || a instanceof Chicken;
    }

    /**
     * The wild animal to fetch: one to make a pair with what the pen has, else the kind most about.
     * Never one with a name or kept on purpose, nor one in somebody's pen (a ranch's ground, or
     * inside fences): a player's animals stay a player's.
     */
    @Nullable
    static Animal wild(ServerLevel level, BlockPos pen, Map<EntityType<?>, Integer> herd, long today,
                       @Nullable EntityType<?> only) {
        return wild(null, level, pen, herd, today, only, RANGE);
    }

    @Nullable
    private static Animal wild(@Nullable VillageFolkEntity f, ServerLevel level, BlockPos pen, Map<EntityType<?>, Integer> herd, long today, @Nullable EntityType<?> only,
                               int range) {
        List<Animal> about = level.getEntitiesOfClass(Animal.class, new AABB(pen).inflate(range, RISE, range),
            a -> a.isAlive() && !a.isBaby() && farmed(a) && !a.isLeashed() && (only == null || a.getType() == only)
                && !a.hasCustomName() && !a.isPersistenceRequired()
                && GAVE_UP.getOrDefault(a.getUUID(), -1L) != today && !spokenFor(f, a)
                && a.distanceToSqr(pen.getX() + 0.5, a.getY(), pen.getZ() + 0.5) > 12.0 * 12.0
                && !penned(level, a));
        if (about.isEmpty()) return null;
        Map<EntityType<?>, Integer> counts = new HashMap<>();
        for (Animal a : about) counts.merge(a.getType(), 1, Integer::sum);
        EntityType<?> best = null;
        int bestScore = -1;
        for (Map.Entry<EntityType<?>, Integer> c : counts.entrySet()) {
            int score = c.getValue() + (herd.containsKey(c.getKey()) ? 100 : 0);
            if (score > bestScore) { bestScore = score; best = c.getKey(); }
        }
        Animal nearest = null;
        double nd = Double.MAX_VALUE;
        for (Animal a : about) {
            if (a.getType() != best) continue;
            double dd = a.distanceToSqr(pen.getX() + 0.5, a.getY(), pen.getZ() + 0.5);
            if (dd < nd) { nd = dd; nearest = a; }
        }
        return nearest;
    }

    /** Is this animal in somebody's pen: on any village's ranch, or with fencing close about it? */
    static boolean penned(ServerLevel level, Animal a) {
        BlockPos at = a.blockPosition();
        for (Villages.Village v : Villages.every()) {
            if (!v.dim().equals(level.dimension())) continue;
            for (AssistantEntity f : Villages.folkOf(v.id())) {
                if (f.stationTask() != StationTask.RANCH || f.workZone() == null) continue;
                BlockPos c = f.workZone().center();
                if (Math.max(Math.abs(c.getX() - at.getX()), Math.abs(c.getZ() - at.getZ())) <= f.workZone().radius() + 2) return true;
            }
        }
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-4, -1, -4), at.offset(4, 1, 4))) {
            net.minecraft.world.level.block.state.BlockState st = level.getBlockState(p);
            if (st.is(net.minecraft.tags.BlockTags.FENCES) || st.is(net.minecraft.tags.BlockTags.FENCE_GATES)) return true;
        }
        return false;
    }

    static String kind(Animal a) {
        if (a instanceof Sheep) return "sheep";
        if (a instanceof Cow) return "cow";
        if (a instanceof Pig) return "pig";
        if (a instanceof Chicken) return "hen";
        return a.getType().getDescription().getString().toLowerCase();
    }
}
