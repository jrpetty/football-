package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.AssistantConfig;
import com.jrpetty.mcassistant.Guard;
import com.jrpetty.mcassistant.village.Chronicle;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Trouble, and how a village meets it.
 * <ul>
 * <li><b>The alarm.</b> When monsters get inside the wall (four or more), when a raid comes
 *     to the village, or when a raiding party is sighted, the alarm bell on the square
 *     rings (and the chapel's with it). The gates are shut.</li>
 * <li><b>The watch.</b> Every guard turns out, whichever watch it keeps. A guard with a
 *     bow (from its pack, or the village's stores) climbs to its post on the wall and
 *     shoots from between the battlements; one without holds the nearest gate.</li>
 * <li><b>Everybody else</b> drops what they are doing and gets indoors: home to their
 *     own bed, or into the nearest of the village's buildings.</li>
 * <li><b>Raiding parties.</b> About one night in five a walled village with a watch is
 *     raided: a band comes at one of its gates after dark (zombies and skeletons in the
 *     Stone Age, spiders with them in the Iron Age, pillagers and vindicators from the
 *     Diamond Age), bigger the stronger the watch there is to meet it. What is left of it
 *     slinks off at dawn.</li>
 * <li><b>The gates</b> are shut every night at dusk and opened in the morning; folk let
 *     themselves through, monsters can't.</li>
 * <li>When it is over the bell stops, the guards come down, and the night goes into the
 *     village's history: how many came, how many fell, and who stood with the village.</li>
 * </ul>
 */
public final class Raids {

    private Raids() {}

    /** How often the watch looks round (ticks). */
    static final int EVERY = 20;
    /** A raiding party comes about one night in this many. */
    static final int NIGHTS = 5;
    /** Monsters inside the wall that ring the bell by themselves. */
    static final int TOO_MANY = 4;

    /** A village's alarm: why, since when, the band if it is a raid, and how it went. */
    public static final class Alarm {
        final long since;
        final String why;
        @Nullable final Direction from;
        final List<UUID> band = new ArrayList<>();
        final Set<UUID> armed = new HashSet<>();
        final Set<UUID> helpers = new HashSet<>();
        boolean raid;
        int size, killed, lost;
        /** [strays421] The nearest each raider has come to the heart, and when it last came nearer or was in a fight; how many gave up. */
        final Map<UUID, long[]> pace = new java.util.HashMap<>();
        int gaveUp;
        long lastRing = -100000L;
        long quietSince = -1L;
        /** [war-scouting] A war alarm (warAlarm) is kept up till then, monsters or none. */
        long holdUntil = -1L;

        Alarm(long since, String why, @Nullable Direction from) {
            this.since = since;
            this.why = why;
            this.from = from;
        }
    }

    private static final Map<UUID, Alarm> ALARMS = new ConcurrentHashMap<>();
    @Nullable static Direction alarmFrom(UUID village) { Alarm a = ALARMS.get(village); return a == null ? null : a.from; }   // [defence] the muster's tests
    private static final Map<UUID, Long> RAIDED = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> KEPT = new ConcurrentHashMap<>();
    /** The day a monster alarm last ended by daylight: no more ringing for monsters until dusk. */
    private static final Map<UUID, Long> QUIETED = new ConcurrentHashMap<>();
    /** When each guard started up its ladder. */
    private static final Map<UUID, Long> CLIMB = new ConcurrentHashMap<>();

    public static void resetForTests() {
        ALARMS.clear();
        givesUp = 2400L;
        RAIDED.clear();
        KEPT.clear();
        QUIETED.clear();
        CLIMB.clear();
        Watch.resetForTests();
        CastleWall.resetForTests(); Muster.resetForTests();   // [defence]
        Patrols.resetForTests();
        WatchClears.resetForTests();                       // [watch-clears]
    }

    /** Is the bell ringing in this village? */
    public static boolean underAlarm(@Nullable UUID village) {
        return village != null && ALARMS.containsKey(village);
    }

    /** Is the village being raided (a band, not a few stray monsters)? */
    public static boolean raided(@Nullable UUID village) {
        Alarm a = village == null ? null : ALARMS.get(village);
        return a != null && a.raid;
    }

    /** The last day a raiding band came at this village (-100 if never): the leader's research looks to the watch after it (CityTree). */
    public static long raidedOn(@Nullable UUID village) {
        return village == null ? -100L : RAIDED.getOrDefault(village, -100L);
    }

    /** Why the bell is ringing, for the status line; null when it is not. */
    @Nullable
    public static String why(@Nullable UUID village) {
        Alarm a = village == null ? null : ALARMS.get(village);
        return a == null ? null : a.why;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % EVERY != 13) return;
        Guard.run("raids", () -> {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                for (Villages.Village v : Villages.every()) {
                    if (v.dim().equals(level.dimension())) tick(level, v);
                }
            }
        });
        // Between the bells: a monster near the village's people draws a guard (Patrols).
        Guard.run("patrols", () -> {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                for (Villages.Village v : Villages.every()) {
                    if (v.dim().equals(level.dimension())) Patrols.tick(level, v);
                }
            }
        });
        // [watch-clears] And every monster about the town the watch's business, by night and by day, bell or none.
        Guard.run("watch clears", () -> {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                for (Villages.Village v : Villages.every()) {
                    if (v.dim().equals(level.dimension())) WatchClears.tick(level, v);
                }
            }
        });
        // [featbuild] The quarry and its stone yard, and the statues and gardens to the town's notable folk.
        Guard.run("featbuild works", () -> {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                for (Villages.Village v : Villages.every()) {
                    if (!v.dim().equals(level.dimension())) continue;
                    Quarry.tick(level, v);
                    StoneYard.tick(level, v);
                    Monuments.tick(level, v);
                    GreatParks.tick(level, v);
                }
            }
        });
        // [golems] The town's golems kept to their posts, back from a fight to the gate or the square (Golems).
        Guard.run("golems", () -> {
            for (ServerLevel level : event.getServer().getAllLevels()) {
                for (Villages.Village v : Villages.every()) {
                    if (v.dim().equals(level.dimension())) Golems.tick(level, v);
                }
            }
        });
    }

    /** The watch's look round one village. */
    public static void tick(ServerLevel level, Villages.Village v) {
        if (!Arrived.at(level, v.centre())) return;
        UUID id = v.id();
        long now = level.getGameTime();
        long t = level.getDayTime() % 24000L;
        long day = level.getDayTime() / 24000L;
        WarWorks.keep(level, v);                           // [war-prep] the works on the wall and the armoury, on a war footing
        CastleWall.keep(level, v);                         // [defence] the town wall: its gates, its works, its repairs
        Muster.tick(level, v);                             // [defence] the ring kept, whatever the guards' own brains are at
        // The wall's gates, the posts' ladders and the bell, seen to every minute.
        if (now - KEPT.getOrDefault(id, -100000L) >= 1200L) {
            KEPT.put(id, now);
            if (Watch.wall(id) != null) {
                Watch.keep(level, v, false);
                Watch.bell(level, v, false);
            }
        }
        Alarm a = ALARMS.get(id);
        // The gates: shut at dusk and whenever the bell rings, open again in the morning. Only on
        // the change, so a folk who opens a door to go through isn't fought by the watch.
        boolean shut = (t >= Ethos.gatesShut(id) && t < Ethos.gatesOpen(id)) || a != null;   // [identity] a closed town at sunset
        if (!Watch.knows(id) || Watch.isShut(id) != shut) Watch.shut(level, id, shut);
        // Trouble? Monsters only ring the bell inside a wall: a village without one has no
        // bell to ring and nowhere to shut itself in, and its folk are indoors at night anyway.
        // Rung for monsters about an open village, the bell rang the first night in every
        // new village, and in one it never stopped: a creeper and a skeleton in the shade kept
        // the whole village indoors for three days, with nobody working at all.
        int inside = threatsInside(level, v);
        boolean walled = Watch.wall(id) != null;
        Raid vanilla = level.getRaidAt(v.centre());
        boolean bigRaid = vanilla != null && vanilla.isActive();
        boolean daylight = t >= 0L && t < 12500L;
        // Once the day has called off a monster alarm, monsters in the shade don't start it again before dusk.
        boolean quieted = daylight && QUIETED.getOrDefault(id, -1L) == day;
        if (a == null && ((walled && inside >= TOO_MANY && !quieted) || bigRaid)) {
            a = raise(level, v, bigRaid ? "a raid" : "monsters inside the wall", null);
        }
        if (a == null && raidTonight(level, v, day, t)) a = band(level, v, day);
        if (a == null) return;
        drive(level, v, a);
        // The bell: hard at first, then every so often while it lasts.
        long gap = now - a.since < 200L ? 40L : 300L;
        if (now - a.lastRing >= gap) {
            Watch.ring(level, v);
            a.lastRing = now;
        }
        int left = bandLeft(level, a);
        // At dawn (or after a long night) what is left of a band slinks off.
        if (a.raid && left > 0 && (t >= 23000L || t < 1000L || now - a.since > 9000L)) {
            withdraw(level, a);
            left = 0;
        }
        // Over when the band is gone and the monsters with it — or, by day, when there are only
        // a stray one or two left (the watch deals with those on its rounds, and the day's work
        // does not wait on a creeper in the shade), or when the bell has rung for five minutes
        // of daylight without a band to fight.
        // [strays421] By night the same, two minutes on: fewer than would have set it ringing are the watch's to find, and the town goes to bed.
        // (A raid's band gone, the monsters it leaves behind are the same as any others.)
        boolean quiet = left == 0 && !bigRaid && now >= a.holdUntil         // [war-scouting] (a war alarm's least length)
            && (inside == 0 || ((daylight || now - a.since > givesUp) && inside < TOO_MANY) || (daylight && now - a.since > 6000L));
        if (!quiet) { a.quietSince = -1L; return; }
        if (a.quietSince < 0) a.quietSince = now;
        else if (now - a.quietSince >= 200L) {
            if (daylight && inside > 0) QUIETED.put(id, day);
            end(level, v, a);
        }
    }

    /** Hostile things inside the wall (or near the heart of a village without one), up where the
     *  folk are: one in a cave under the town is no danger to anybody, and can't be got at. */
    static int threatsInside(ServerLevel level, Villages.Village v) {
        int r = Watch.R + 2;
        BlockPos c = v.centre();
        AABB box = new AABB(c.getX() - r, c.getY() - 12, c.getZ() - r, c.getX() + r + 1, c.getY() + 16, c.getZ() + r + 1);
        return level.getEntitiesOfClass(Mob.class, box, m -> m.isAlive() && hostile(m)
            && (m.getY() >= c.getY() - 4 || level.canSeeSky(m.blockPosition()))).size();
    }

    static boolean hostile(Entity e) {
        return (e instanceof Monster || e instanceof Raider) && !(e instanceof net.minecraft.world.entity.monster.EnderMan)
            && !(e instanceof net.minecraft.world.entity.monster.ZombifiedPiglin);
    }

    // ------------------------------------------------------------------ raising the alarm

    static Alarm raise(ServerLevel level, Villages.Village v, String why, @Nullable Direction from) {
        Alarm a = new Alarm(level.getGameTime(), why, from);
        ALARMS.put(v.id(), a);
        TownDanger.alarm(v.id(), why, level.getDayTime() / 24000L);   // [featbuild] counted toward the town's danger
        Watch.shut(level, v.id(), true);
        Watch.ring(level, v);
        WarHorn.alarm(level, v);                                   // [war] the town's war horn, if it has one
        a.lastRing = level.getGameTime();
        String name = Villages.name(v.id());
        tellNear(level, v.centre(), 160, Component.literal("The bell is ringing in " + name + ": " + why + "!")
            .withStyle(ChatFormatting.RED), false);
        // The first to hear it shout it on.
        for (AssistantEntity f : Villages.folkOf(v.id())) {
            if (!(f instanceof VillageFolkEntity folk) || folk.isSleeping()) continue;
            if (folk.getRandom().nextInt(3) != 0) continue;
            FolkTalk.speak(folk, folk.stationTask() == AssistantEntity.StationTask.GUARD
                ? FolkTalk.pick(folk.getRandom(), "To the walls!", "The bell! Bows, everyone!", "Watch, with me!")
                : Muster.on() ? FolkTalk.pick(folk.getRandom(), "To the square, quick!", "The bell — everybody to the square!", "Leave it — to the square!")   // [defence]
                : FolkTalk.pick(folk.getRandom(), "Inside, quick!", "Get indoors!", "The bell — everybody in!"));
        }
        Muster.raised(level, v);                           // [defence] everybody up and to the square
        return a;
    }

    /** Raiders come at a walled village with a watch, some nights, after dark. */
    static boolean raidTonight(ServerLevel level, Villages.Village v, long day, long t) {
        if (!AssistantConfig.villageRaids() || level.getDifficulty() == Difficulty.PEACEFUL) return false;
        if (t < 13600L || t > 15500L) return false;
        UUID id = v.id();
        if (RAIDED.getOrDefault(id, -10L) >= day) return false;
        if (Math.floorMod(day * 31L + id.hashCode(), NIGHTS) != 0) return false;
        if (Villages.ageOf(id).ordinal() < Villages.Age.STONE.ordinal() || Watch.wall(id) == null) return false;
        if (Villages.headcount(id) < 10 || guards(id) == 0) return false;
        long founded = Chronicle.foundedOn(id);
        return founded < 0 || day - founded >= 3;
    }

    static int guards(UUID village) {
        int n = 0;
        for (AssistantEntity a : Villages.folkOf(village)) if (a.stationTask() == AssistantEntity.StationTask.GUARD) n++;
        return n;
    }

    /** A raiding party, outside one of the gates. Returns the alarm, or null if none could come. */
    @Nullable
    public static Alarm band(ServerLevel level, Villages.Village v, long day) {
        UUID id = v.id();
        RAIDED.put(id, day);
        Direction from = quietSide(level, v, Math.floorMod((int) day + id.hashCode(), 4));               // [raid88]
        Villages.Age age = Villages.ageOf(id);
        int n = AdminTools.raidSize(id, bandFor(strength(id)));                                          // [admin] a band's size by decree
        // [watch-clears] At the town's edge, not thirty blocks from the heart: in a town of ninety that was among its
        // houses, and the band was in the streets before the bell had stopped its first peal.
        BlockPos base = edge(level, v, from);
        Direction across = from.getClockWise();
        List<UUID> band = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            BlockPos at = base.relative(across, (i - n / 2) * 2).relative(from, level.getRandom().nextInt(3));
            if (!Arrived.at(level, at)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
            Mob m = raider(level, age, i);
            if (m == null) continue;
            m.moveTo(at.getX() + 0.5, y, at.getZ() + 0.5, from.getOpposite().toYRot(), 0.0F);
            m.setPersistenceRequired();
            m.addTag("mca_raider");
            if (level.addFreshEntity(m)) band.add(m.getUUID());
        }
        if (band.isEmpty()) return null;
        Alarm a = raise(level, v, "raiders at the " + from.getName() + " gate", from);
        a.raid = true;
        a.band.addAll(band);
        a.size = band.size();
        return a;
    }

    /**
     * [raid88] What the watch comes to in a fight, in raiders it can meet: half a one for a guard in its shirt, up to one and a half
     * for one in diamond, a little more for a bow and for the years.
     */
    static double strength(UUID village) {
        double s = 0;
        for (AssistantEntity a : Villages.folkOf(village)) {
            if (!(a instanceof VillageFolkEntity g) || !g.isAlive() || g.stationTask() != AssistantEntity.StationTask.GUARD) continue;
            s += worthInAFight(g.getArmorValue(), g.countCarried(AssistantEntity.RANGED_WEAPON) > 0, g.veteranLevel());
        }
        return s;
    }

    public static double worthInAFight(int armour, boolean bow, int years) {
        return 0.5 + Math.min(20, Math.max(0, armour)) / 20.0 + (bow ? 0.25 : 0.0) + Math.min(10, Math.max(0, years)) * 0.025;
    }

    /**
     * [raid88] How many come: as many as the watch can meet, and a couple besides; three at the least, ten at the most. (Two for
     * every guard whatever it wore, and one more for each age: a town of two hundred and fifty with five guards and not a breastplate
     * among them had ten, seven of them vindicators, every fifth night, and lost nine folk to each.)
     */
    public static int bandFor(double strength) {
        return Math.max(3, Math.min(10, 2 + (int) Math.floor(strength)));
    }

    /** [raid88] How near a folk out of doors a band will not gather, if there is another side of the town to do it on. */
    private static final double UNSEEN = 48.0;

    /**
     * [raid88] The side a band comes from: the night's own, unless there are folk about there, when it is the next with nobody (or
     * with the fewest). A band gathers out of sight. It was set down on the road the miners were walking home along, and
     * three of them were dead before the bell had rung once.
     */
    static Direction quietSide(ServerLevel level, Villages.Village v, int first) {
        Direction best = Watch.SIDES[first];
        int fewest = Integer.MAX_VALUE;
        for (int k = 0; k < 4 && fewest > 0; k++) {
            Direction d = Watch.SIDES[(first + k) % 4];
            BlockPos base = edge(level, v, d);
            BlockPos heart = v.centre();
            // (A small town's edge is nearer its square than that: those at home in the middle of it are not on any one road.)
            double unseen = Math.max(24.0, Math.min(UNSEEN, Math.sqrt(heart.distToCenterSqr(base.getX() + 0.5, heart.getY() + 0.5, base.getZ() + 0.5)) - 10.0));
            int about = 0;
            for (AssistantEntity a : Villages.folkOf(v.id())) {
                if (!a.isAlive() || a.level() != level || MineWorks.below(a)) continue;
                double dx = a.getX() - base.getX(), dz = a.getZ() - base.getZ();
                if (dx * dx + dz * dz < unseen * unseen) about++;
            }
            if (about < fewest) { fewest = about; best = d; }
        }
        return best;
    }

    /** Tests: where a band would gather tonight, coming from this side by turn. */
    public static BlockPos gathersForTests(ServerLevel level, Villages.Village v, int first, boolean quiet) {
        return edge(level, v, quiet ? quietSide(level, v, first) : Watch.SIDES[first]);
    }

    /** [watch-clears] Where a band gathers: out past the town's last houses on that side, or as near that as the
     *  ground is loaded; never nearer the heart than just outside the wall. */
    static BlockPos edge(ServerLevel level, Villages.Village v, Direction from) {
        int near = Watch.R + 18;
        near = CastleWall.outside(v.id(), near);              // [defence] out past the town wall, where it stands
        for (int out = Math.max(near, Villages.townReach(v.id()) + 8); out > near; out -= 8) {
            BlockPos at = v.centre().relative(from, out);
            if (Arrived.at(level, at) && Arrived.at(level, at.relative(from.getClockWise(), 10))
                && Arrived.at(level, at.relative(from.getCounterClockWise(), 10))) return at;
        }
        return v.centre().relative(from, near);
    }

    /** One of a band: what comes depends on how far the village has come. */
    @Nullable
    static Mob raider(ServerLevel level, Villages.Age age, int i) {
        Mob m;
        if (age.ordinal() >= Villages.Age.DIAMOND.ordinal()) {
            if (i % 3 == 0) {
                m = EntityType.PILLAGER.create(level);
                if (m != null) m.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
            } else {
                m = EntityType.VINDICATOR.create(level);
                if (m != null) m.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
            }
        } else if (age.ordinal() >= Villages.Age.IRON.ordinal()) {
            m = switch (i % 3) {
                case 0 -> EntityType.SKELETON.create(level);
                case 1 -> EntityType.SPIDER.create(level);
                default -> EntityType.ZOMBIE.create(level);
            };
            if (m instanceof net.minecraft.world.entity.monster.AbstractSkeleton) m.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        } else {
            m = i % 4 == 0 ? EntityType.SKELETON.create(level) : EntityType.ZOMBIE.create(level);
            if (m instanceof net.minecraft.world.entity.monster.AbstractSkeleton) m.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        }
        if (m != null) m.setDropChance(EquipmentSlot.MAINHAND, 0.05F);
        return m;
    }

    /** [strays421] So long with no way nearer and nobody to fight, and a raider gives it up. */
    private static volatile long givesUp = 2400L;

    /** Tests: how long that is (0: as it is). */
    public static void givesUpForTests(long ticks) { givesUp = ticks > 0 ? ticks : 2400L; }

    /**
     * [strays421] A raider that gets no nearer the town and is in no fight for two minutes slinks off, as what is left of a band does at dawn.
     * (The last of a band, a skeleton, went down a hole into a cave under the hill on its way in; the bell rang on for it till daylight
     * and sixty-nine folk stood in the square all night.)
     */
    static void strays(ServerLevel level, Villages.Village v, Alarm a) {
        long now = level.getGameTime();
        for (UUID u : a.band) {
            if (!(level.getEntity(u) instanceof Mob m) || !m.isAlive()) continue;
            long d = (long) Math.sqrt(m.blockPosition().distSqr(v.centre()));
            long[] p = a.pace.get(u);
            LivingEntity t = m.getTarget();
            boolean fighting = m.hurtTime > 0 || t != null && t.isAlive() && t.distanceToSqr(m) < 24 * 24 && m.getSensing().hasLineOfSight(t);
            if (p == null || d <= p[0] - 2 || fighting) {
                a.pace.put(u, new long[]{ p == null ? d : Math.min(d, p[0]), now });
                continue;
            }
            if (now - p[1] < givesUp) continue;
            level.sendParticles(ParticleTypes.POOF, m.getX(), m.getY() + 0.8, m.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
            m.discard();
            a.gaveUp++;
        }
    }

    /** The band goes for the nearest of the village's people, or makes for the heart. */
    static void drive(ServerLevel level, Villages.Village v, Alarm a) {
        strays(level, v, a);
        for (UUID u : a.band) {
            if (!(level.getEntity(u) instanceof Mob m) || !m.isAlive()) continue;
            LivingEntity target = m.getTarget();
            if (target != null && target.isAlive() && target.distanceToSqr(m) < 24 * 24) continue;
            VillageFolkEntity prey = WatchClears.preyFor(v, m, 20.0);    // [watch-clears] a guard near it before a folk
            if (prey != null) {
                m.setTarget(prey);
            } else if (m.getNavigation().isDone()) {
                BlockPos c = v.centre();
                m.getNavigation().moveTo(c.getX() + 0.5, c.getY(), c.getZ() + 0.5, 1.0D);
            }
        }
        // A real raid's raiders go for the folk too, not only for players.
        if (!a.raid) {
            BlockPos c = v.centre();
            AABB box = new AABB(c).inflate(Watch.R + 16, 12, Watch.R + 16);
            for (Raider r : level.getEntitiesOfClass(Raider.class, box, Raider::isAlive)) {
                if (r.getTarget() != null && r.getTarget().isAlive()) continue;
                VillageFolkEntity prey = nearestFolk(v, r, 16.0);
                if (prey != null) r.setTarget(prey);
            }
        }
    }

    @Nullable
    static VillageFolkEntity nearestFolk(Villages.Village v, Entity from, double reach) {
        VillageFolkEntity best = null;
        double bd = reach * reach;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || !f.isAlive()) continue;
            double d = f.distanceToSqr(from);
            if (d < bd) { bd = d; best = f; }
        }
        return best;
    }

    static int bandLeft(ServerLevel level, Alarm a) {
        int n = 0;
        for (UUID u : a.band) if (level.getEntity(u) instanceof Mob m && m.isAlive()) n++;
        return n;
    }

    static void withdraw(ServerLevel level, Alarm a) {
        for (UUID u : a.band) {
            if (!(level.getEntity(u) instanceof Mob m) || !m.isAlive()) continue;
            level.sendParticles(ParticleTypes.POOF, m.getX(), m.getY() + 0.8, m.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
            m.discard();
        }
    }

    static void end(ServerLevel level, Villages.Village v, Alarm a) {
        ALARMS.remove(v.id());
        long day = level.getDayTime() / 24000L;
        String name = Villages.name(v.id());
        if (a.raid) {
            String line = a.size + " raiders came at the " + (a.from == null ? "" : a.from.getName() + " ")
                + "gate in the night; the watch " + (a.killed > 0 ? "killed " + a.killed + " of them" : "held them off")
                + (a.gaveUp > 0 ? " (" + (a.gaveUp == 1 ? "one" : Integer.toString(a.gaveUp)) + " never found a way in)" : "")
                + (a.lost > 0 ? ", and " + a.lost + " of the village fell" : " and nobody was lost");
            Villages.tell(v.id(), day, line);
            for (AssistantEntity f : Villages.folkOf(v.id())) {
                if (f instanceof VillageFolkEntity folk) folk.persona().remember(day, "the night the raiders came", a.lost > 0 ? 8 : 6);
            }
        } else if (level.getGameTime() - a.since > 600L) {
            Villages.tell(v.id(), day, "the bell rang for " + a.why);
        }
        tellNear(level, v.centre(), 160, Component.literal("The bell has stopped in " + name + ".")
            .withStyle(ChatFormatting.GRAY), true);
        // The watch comes down off the wall.
        for (AssistantEntity f : Villages.folkOf(v.id())) {
            if (f instanceof VillageFolkEntity folk && folk.post() != null) leavePost(folk);
        }
        // A bad raid: homes lost, or the place too few to keep: its homeless go to a neighbour (JobMarket).
        if (a.raid) JobMarket.raided(level, v, a.lost);
        Muster.end(level, v);                                // [defence] the muster stood down, into the history
        Fletchers.raidOver(level, v, a.raid);                // [fletcher] every quiver filled, and the reserve made good
        Golems.raidOver(level, v, a.raid || "a raid".equals(a.why));   // [golems] the raids counted, for the keeper and the gates
    }

    /** A folk of this village fell (Raids counts the night's losses). */
    public static void fell(@Nullable UUID village) {
        Alarm a = village == null ? null : ALARMS.get(village);
        if (a != null) a.lost++;
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level) || !event.getEntity().getTags().contains("mca_raider")) return;
        UUID dead = event.getEntity().getUUID();
        for (Map.Entry<UUID, Alarm> e : ALARMS.entrySet()) {
            Alarm a = e.getValue();
            if (!a.band.contains(dead)) continue;
            a.killed++;
            Entity killer = event.getSource().getEntity();
            if (killer instanceof VillageFolkEntity guard) {
                guard.note(AssistantEntity.Deed.MOBS_KILLED, 1);
                if (guard.getRandom().nextInt(3) == 0) FolkTalk.speak(guard, FolkTalk.pick(guard.getRandom(), "Got one!", "That's one fewer.", "Next!"));
            } else if (killer instanceof Player p) {
                long day = level.getDayTime() / 24000L;
                boolean first = a.helpers.add(p.getUUID());
                for (AssistantEntity f : Villages.folkOf(e.getKey())) {
                    if (!(f instanceof VillageFolkEntity folk)) continue;
                    folk.persona().feelFor(p.getUUID(), p.getName().getString(), 3);
                    if (first) folk.persona().remember(day, p.getName().getString() + " stood with us when the raiders came", 7);
                }
                if (first) Villages.tell(e.getKey(), day, p.getName().getString() + " stood with the village against the raiders");
                Standing.stir(e.getKey(), p.getUUID());
            }
            return;
        }
    }

    // ------------------------------------------------------------------ the watch

    /**
     * A guard's part when the bell rings: to its post on the wall with a bow, or to the nearest
     * gate without one. Returns whether the guard has its orders (the station brain does
     * nothing else while it does).
     */
    public static boolean guardDuty(VillageFolkEntity g) {
        UUID id = g.ownerId();
        Alarm a = id == null ? null : ALARMS.get(id);
        if (a == null) {
            if (g.post() != null && !Beats.onTheWall(g)) leavePost(g);   // [police] the roster's night watch keeps its post
            SENT.remove(g.getUUID());
            if (NightWatch.guard(g)) return true;              // [featbuild] the night watch's rounds on the town wall and its gates
            return Militia.yard(g) || CastleWall.warden(g);   // [war-prep] between the bells, a turn at the training yard; [defence] or a gate kept
        }
        if (!(g.level() instanceof ServerLevel level)) return false;
        Villages.Village v = Villages.get(id);
        if (v == null) return false;
        if (a.armed.add(g.getUUID())) arm(level, v, g);
        if (WatchClears.hunting(g)) return true;              // [watch-clears] out among the houses after one
        Boolean ring = Muster.guard(level, v, g, a.from); if (ring != null) return ring;   // [defence] the ring round the square
        boolean archer = g.countCarried(s -> s.is(Items.BOW) || s.is(Items.CROSSBOW)) > 0 && g.hasArrows();
        if (archer) {
            Watch.Post p = postFor(level, v, g, a);
            if (p != null) return man(level, g, p);
        }
        if (g.post() != null) leavePost(g);
        return holdGate(level, v, g);
    }

    /** Is this guard, with the bell ringing, on its way up to a post on the wall? */
    public static boolean headingForPost(VillageFolkEntity g) {
        UUID id = g.ownerId();
        if (id == null || !ALARMS.containsKey(id) || !(g.level() instanceof ServerLevel level)) return false;
        if (g.countCarried(s -> s.is(Items.BOW) || s.is(Items.CROSSBOW)) == 0 || !g.hasArrows()) return false;
        if (Muster.inRing(g)) return false;                    // [defence] its place is in the ring round the square
        return !Watch.posts(level, id).isEmpty();
    }

    /** Bow and arrows out of the village's stores, if the guard has none of its own. */
    static void arm(ServerLevel level, Villages.Village v, VillageFolkEntity g) {
        if (Armies.inLine(g)) return;                                          // out in the field with an army, not on the walls
        // [war-bows] From the Iron Age, a crossbow for the wall where the stores have one (flat and hard from the parapet), else a bow.
        if (g.countCarried(s -> s.is(Items.BOW) || s.is(Items.CROSSBOW)) == 0) {
            boolean iron = Villages.ageOf(v.id()).ordinal() >= Villages.Age.IRON.ordinal();
            net.minecraft.world.item.Item w = iron && TownWork.take(level, v, s -> s.is(Items.CROSSBOW), 1) ? Items.CROSSBOW
                : TownWork.take(level, v, s -> s.is(Items.BOW), 1) ? Items.BOW : null;
            if (w != null) {
                ItemStack left = g.insertItem(new ItemStack(w));
                if (!left.isEmpty()) g.spawnAtLocation(left);
            }
        }
        // A healing potion from the brewer, drunk if the fight goes badly (Links.drinkIfHurt).
        if (g.countCarried(Links::healing) == 0) {
            ItemStack potion = Crafts.takeOne(level, v, Links::healing);
            if (!potion.isEmpty()) {
                ItemStack left = g.insertItem(potion);
                if (!left.isEmpty()) g.spawnAtLocation(left);
            }
        }
        int arrows = g.countCarried(s -> s.is(Items.ARROW));
        for (int want : new int[]{ 32, 16, 8 }) {
            if (arrows >= 16) break;
            if (TownWork.take(level, v, s -> s.is(Items.ARROW), want)) {
                ItemStack left = g.insertItem(new ItemStack(Items.ARROW, want));
                if (!left.isEmpty()) g.spawnAtLocation(left);
                break;
            }
        }
    }

    /** Which post this guard takes: the threatened side's first, in a fixed order of guards. */
    @Nullable
    static Watch.Post postFor(ServerLevel level, Villages.Village v, VillageFolkEntity g, Alarm a) {
        List<Watch.Post> posts = new ArrayList<>(Watch.posts(level, v.id()));
        posts.addAll(CastleWall.posts(level, v.id()));         // [defence] the town wall's gatehouse towers
        if (posts.isEmpty()) return null;
        Direction from = a.from;
        posts.sort(Comparator.comparingInt((Watch.Post p) -> from != null && p.out() == from ? 0 : 1));
        List<UUID> watch = new ArrayList<>();
        for (AssistantEntity f : Villages.folkOf(v.id())) {
            if (f.stationTask() == AssistantEntity.StationTask.GUARD) watch.add(f.getUUID());
        }
        watch.sort(Comparator.naturalOrder());
        int i = Math.max(0, watch.indexOf(g.getUUID()));
        return posts.get(i % posts.size());
    }

    /** When each guard was sent to its post, this alarm. */
    private static final Map<UUID, Long> SENT = new ConcurrentHashMap<>();

    /**
     * To the post: up the ladder, onto the wall, and shoot from there. [featbuild] Always on its own feet: the way-finder
     * plans the climb up the tower's ladder (FolkWays) and the stairs as any other way, and a guard is never put on its
     * post (nor back on the middle of it): it walks there. One that cannot get up in a minute holds the gate inside
     * instead, and says why.
     */
    static boolean man(ServerLevel level, VillageFolkEntity g, Watch.Post p) {
        BlockPos stand = p.stand();
        double sx = stand.getX() + 0.5, sz = stand.getZ() + 0.5;
        double dx = g.getX() - sx, dz = g.getZ() - sz, dy = g.getY() - stand.getY();
        boolean level0 = dy > -0.4 && dy < 1.5;
        boolean up = dx * dx + dz * dz < 0.9 && level0;
        long sent = SENT.computeIfAbsent(g.getUUID(), k -> level.getGameTime());
        if (up) {
            // On the post: a small step back to its middle if it has drifted, walked, never set there.
            if (dx * dx + dz * dz > 0.12) g.getMoveControl().setWantedPosition(sx, stand.getY(), sz, 0.5D);
            else g.setDeltaMovement(0.0, Math.min(0.0, g.getDeltaMovement().y), 0.0);
            g.holdPost(stand);
            CLIMB.remove(g.getUUID());
            g.getNavigation().stop();
            Mob m = targetFrom(level, g, 28.0 + FolkSkills.sightBonus(g));     // Sharp Eyes: a longer look
            if (m != null) {
                g.setTarget(m);
            } else {
                BlockPos out = stand.relative(p.out(), 10);
                g.getLookControl().setLookAt(out.getX() + 0.5, out.getY() + 0.5, out.getZ() + 0.5);
            }
            return true;
        }
        g.holdPost(null);
        // A step from it, on its level: onto it.
        if (dx * dx + dz * dz < 4.0 && level0) {
            g.getNavigation().stop();
            g.getMoveControl().setWantedPosition(sx, stand.getY(), sz, 0.8D);
            return true;
        }
        // A minute and no nearer the top: no way up from here (a crowd on the ladder, the stair not built): the gate.
        if (level.getGameTime() - sent > 1200L) {
            if (CLIMB.putIfAbsent(g.getUUID(), level.getGameTime()) == null) {
                g.brain("could not get up to its post on the wall: holding the gate below instead");
                com.mojang.logging.LogUtils.getLogger().info("[featbuild] {} could not reach its wall post at {}: holds the gate", g.getAssistantName(), stand.toShortString());
            }
            Villages.Village v = g.ownerId() == null ? null : Villages.get(g.ownerId());
            return v != null && holdGate(level, v, g);
        }
        if (g.getNavigation().isDone() || g.tickCount % 40 == 0) {
            g.getNavigation().moveTo(sx, stand.getY(), sz, 1.2D);
        }
        return true;
    }

    /** Something to shoot at from the wall: the band first, then anything hostile near the village. */
    @Nullable
    static Mob targetFrom(ServerLevel level, VillageFolkEntity g, double reach) {
        Mob best = null;
        double bd = reach * reach;
        for (Mob m : level.getEntitiesOfClass(Mob.class, g.getBoundingBox().inflate(reach), x -> x.isAlive() && hostile(x))) {
            double d = m.distanceToSqr(g) * (m.getTags().contains("mca_raider") ? 0.5 : 1.0);
            if (d < bd && g.hasLineOfSight(m)) { bd = d; best = m; }
        }
        return best;
    }

    /** Down off the wall when it is over. */
    static void leavePost(VillageFolkEntity g) {
        SENT.remove(g.getUUID());
        BlockPos at = g.post();
        g.holdPost(null);
        CLIMB.remove(g.getUUID());
        if (at == null || !(g.level() instanceof ServerLevel level)) return;
        UUID id = g.ownerId();
        if (id == null) return;
        for (Watch.Post p : Watch.posts(level, id)) {
            if (!p.stand().equals(at)) continue;
            if (g.distanceToSqr(at.getX() + 0.5, at.getY(), at.getZ() + 0.5) < 4.0) {
                // [featbuild] Down the ladder on its own hands and feet, seen or not: never put at its foot.
                g.getNavigation().moveTo(p.foot().getX() + 0.5, p.foot().getY(), p.foot().getZ() + 0.5, 1.0D);
            }
            return;
        }
    }

    /** No bow: hold the nearest gate from inside, and fight whatever comes through. */
    static boolean holdGate(ServerLevel level, Villages.Village v, VillageFolkEntity g) {
        Watch.Gate gate = Watch.nearestGate(level, v.id(), g.blockPosition());
        BlockPos spot = gate != null ? gate.inside() : v.centre();
        for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(spot).inflate(8, 4, 8), x -> x.isAlive() && hostile(x))) {
            g.setTarget(m);
            return true;
        }
        if (g.blockPosition().distSqr(spot) > 4.0 && (g.getNavigation().isDone() || g.tickCount % 40 == 0)) {
            g.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 1.2D);
        }
        return true;
    }

    // ------------------------------------------------------------------ everybody else

    /** Where a folk without a bed goes when the bell rings: the nearest of the village's buildings. */
    public static BlockPos shelterFor(VillageFolkEntity f) {
        UUID id = f.ownerId();
        BlockPos best = f.villageCentre() != null ? f.villageCentre() : f.blockPosition();
        if (id == null) return best;
        double bd = Double.MAX_VALUE;
        for (com.jrpetty.mcassistant.village.Ledger.Building b : com.jrpetty.mcassistant.village.Ledger.buildings(id)) {
            if (!WatchClears.shelters(b.structure())) continue;   // [watch-clears] any building with a roof and a door
            double d = b.anchor().distSqr(f.blockPosition());
            if (d < bd) { bd = d; best = b.anchor(); }
        }
        return best;
    }

    /** [raid88] Raiders this near the way in are in the way; and this near a folk out there, it backs off from them. */
    private static final double IN_THE_WAY = 20.0, TOO_NEAR = 36.0;

    /**
     * [raid88] Out beyond the town with the band between it and the door it would make for: where it waits instead, out of their sight
     * (where it stands, or further off if they are near), or null when the way in is clear. The bell sent a day shift coming home from
     * the mine straight through ten raiders to get indoors: six dead of nine.
     */
    @Nullable
    static BlockPos holdOff(ServerLevel level, VillageFolkEntity f, BlockPos to) {
        UUID id = f.ownerId();
        Alarm a = id == null ? null : ALARMS.get(id);
        Villages.Village v = id == null ? null : Villages.get(id);
        if (a == null || a.band.isEmpty() || v == null) return null;
        double hx = f.getX() - v.centre().getX(), hz = f.getZ() - v.centre().getZ();
        int reach = Villages.townReach(id);
        if (hx * hx + hz * hz < (double) reach * reach) return null;          // in the town already: a door near by is better
        double wx = to.getX() + 0.5 - f.getX(), wz = to.getZ() + 0.5 - f.getZ(), way = Math.sqrt(wx * wx + wz * wz);
        if (way < 24.0) return null;
        Mob near = null;
        double nd = Double.MAX_VALUE;
        boolean across = false;
        for (UUID u : a.band) {
            if (!(level.getEntity(u) instanceof Mob m) || !m.isAlive()) continue;
            double mx = m.getX() - f.getX(), mz = m.getZ() - f.getZ(), d = Math.sqrt(mx * mx + mz * mz);
            if (d < nd) { nd = d; near = m; }
            double along = (mx * wx + mz * wz) / way, off = Math.abs(mx * wz - mz * wx) / way;
            if (along > -IN_THE_WAY / 2 && along < way && off < IN_THE_WAY) across = true;
        }
        if (!across || near == null) return null;
        BlockPos here = f.blockPosition();
        if (nd > TOO_NEAR || MineWorks.below(f)) return here;
        double ax = f.getX() - near.getX(), az = f.getZ() - near.getZ(), l = Math.max(0.01, Math.sqrt(ax * ax + az * az));
        for (double turn : new double[]{ 0, 0.6, -0.6, 1.2, -1.2 }) {
            double c = Math.cos(turn), s = Math.sin(turn);
            int x = (int) Math.floor(f.getX() + (ax * c - az * s) / l * 24), z = (int) Math.floor(f.getZ() + (ax * s + az * c) / l * 24);
            if (!Arrived.here(level, x >> 4, z >> 4)) continue;
            BlockPos p = new BlockPos(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (level.getFluidState(p.below()).isEmpty() && Math.abs(p.getY() - here.getY()) <= 12) return p;
        }
        return here;
    }

    public static BlockPos holdOffForTests(ServerLevel level, VillageFolkEntity f) {
        return holdOff(level, f, shelterFor(f));
    }

    /** Off to shelter (no bed of its own to go to). Returns true while it is going or there. */
    public static boolean shelter(VillageFolkEntity f) {
        BlockPos to = shelterFor(f);
        BlockPos off = f.level() instanceof ServerLevel level ? holdOff(level, f, to) : null;   // [raid88] not through the band to get to it
        if (off != null) {
            to = off;
            if (f.tickCount % 100 == 0) f.brain("raiders between here and home: keeping out of their sight");
        }
        if (f.blockPosition().distSqr(to) > 4.0) {
            if (f.getNavigation().isDone() || f.tickCount % 60 == 0) f.walkTo(to, 1.25D);
        } else {
            f.getNavigation().stop();
        }
        return true;
    }

    // ------------------------------------------------------------------ [war-scouting] the war alarm

    /**
     * Word of an enemy on the approach (a picket come running, Pickets): the bell rung early, the gates
     * shut and the watch on the walls, as for raiders, and kept up for at least {@code holdTicks} with
     * nobody yet in sight. Already ringing, it is kept up the longer. Returns whether it was rung now.
     */
    public static boolean warAlarm(ServerLevel level, Villages.Village v, String why, @Nullable Direction from, long holdTicks) {
        Alarm a = ALARMS.get(v.id());
        long until = level.getGameTime() + Math.max(0L, holdTicks);
        if (a != null) {
            a.holdUntil = Math.max(a.holdUntil, until);
            return false;
        }
        a = raise(level, v, why, from);
        a.holdUntil = until;
        return true;
    }

    // ------------------------------------------------------------------ [defence] for an army at the gates

    /**
     * [defence] The bell rung for something on the town (an enemy army, a siege): the gates shut, the town mustered on
     * the square and the watch ringed round it (Muster), kept up until {@link #allClear}. Already ringing, it is kept
     * up. Returns whether it was rung now.
     */
    public static boolean alarm(ServerLevel level, Villages.Village v, String why, @Nullable Direction from) {
        return warAlarm(level, v, why, from, Long.MAX_VALUE / 4);
    }

    /** [defence] The all-clear: the bell stops now, whatever it rang for; the town goes back to its day. */
    public static void allClear(ServerLevel level, Villages.Village v) {
        Alarm a = ALARMS.get(v.id());
        if (a != null) end(level, v, a);
    }

    // ------------------------------------------------------------------ the tests

    /** Raise a raiding party now (the tests, the showcase). */
    @Nullable
    public static Alarm raidNow(ServerLevel level, Villages.Village v) {
        return band(level, v, level.getDayTime() / 24000L);
    }

    public static int bandSize(UUID village) {
        Alarm a = ALARMS.get(village);
        return a == null ? 0 : a.band.size();
    }

    public static List<UUID> band(UUID village) {
        Alarm a = ALARMS.get(village);
        return a == null ? List.of() : List.copyOf(a.band);
    }

    // ------------------------------------------------------------------ telling people

    static void tellNear(ServerLevel level, BlockPos at, int reach, Component line, boolean bar) {
        for (ServerPlayer p : level.players()) {
            if (p.blockPosition().closerThan(at, reach)) {
                if (bar) p.displayClientMessage(line, true);
                else p.sendSystemMessage(line);
            }
        }
    }
}
