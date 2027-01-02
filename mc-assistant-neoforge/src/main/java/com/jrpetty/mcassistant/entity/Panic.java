package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.detective.Lines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [detective] What folk do when they see a crime happen, and after.
 *
 * <p><b>In the moment</b>, by the crime and the folk: the timid scream and run from the culprit (a sprint, always walked,
 * never a jump), or bolt indoors, or run for the nearest guard or the watch house to tell; the brave shout "Oi! Stop!"
 * and go after it a few steps before thinking better of it and fetching the watch; a guard gives chase, and catches a
 * culprit it reaches; a parent grabs its children and takes them off (the little ones nearby follow it); a shopkeeper
 * robbed shouts "Thief!". Whoever hears the scream turns to look, and the nervous run too. A murder or an assault
 * scatters the street; once it is safe the curious creep back and gather at the tape (Casework). A pickpocketing nobody
 * noticed has no reaction at all: nobody saw it.
 *
 * <p><b>After</b>, a witness is shaken for a while (a shaky line when you talk to it; it won't stay out after dark), and
 * remembers no more than it saw: panic made it vaguer (Recall), never wrong.
 */
final class Panic {

    private Panic() {}

    enum Mode { FLEE, HIDE, REPORT, BRAVE, CHASE, PARENT, LOOK }

    static final class State {
        Mode mode;
        final int caseId;
        @Nullable final UUID from;
        final BlockPos scene;
        @Nullable BlockPos target;
        int until;
        int step;

        State(Mode mode, int caseId, @Nullable UUID from, BlockPos scene, int until) {
            this.mode = mode;
            this.caseId = caseId;
            this.from = from;
            this.scene = scene;
            this.until = until;
        }
    }

    static final Map<UUID, State> STATES = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> PATHED = new ConcurrentHashMap<>();

    static void resetForTests() {
        STATES.clear();
        PATHED.clear();
    }

    /** The moment: each who saw it reacts by its nature; those who hear it turn and look. */
    static void react(ServerLevel level, Mystery m, VillageFolkEntity culprit, @Nullable VillageFolkEntity victim) {
        Random r = new Random(level.getRandom().nextLong());
        boolean loud = false;
        long now = level.getGameTime();
        for (Mystery.Sighting s : m.sightings) {
            if (s.player) continue;
            if (m.kind == Mystery.Kind.PICKPOCKET && s.recall.certainty < 50) continue;       // it barely registered
            VillageFolkEntity w = Civics.find(level, s.who);
            if (w == null || !w.isAlive()) continue;
            s.shakenUntil = now + (m.kind.violent() ? 24000L * 3 : 24000L);
            Mode mode = modeFor(w, m, r);
            State st = new State(mode, m.id, culprit.getUUID(), m.where, w.tickCount + (mode == Mode.CHASE ? 400 : mode == Mode.HIDE ? 900 : 360));
            STATES.put(w.getUUID(), st);
            Crime.takeOver(w);
            w.getNavigation().stop();
            String line = switch (mode) {
                case CHASE -> Lines.pick(r, Lines.CHASE);
                case BRAVE -> m.kind == Mystery.Kind.SHOPLIFTING && trader(w) ? Lines.pick(r, Lines.THIEF) : Lines.pick(r, Lines.BRAVE);
                case PARENT -> Lines.pick(r, Lines.PARENT);
                case REPORT -> Lines.pick(r, Lines.REPORT);
                case HIDE -> Lines.pick(r, Lines.HIDE);
                default -> Lines.pick(r, Lines.SCREAM);
            };
            if (m.kind == Mystery.Kind.SHOPLIFTING && trader(w) && mode != Mode.CHASE) line = Lines.pick(r, Lines.THIEF);
            FolkTalk.speak(w, line);
            FolkAction.mark(w, FolkAction.Mark.EXCLAIM);
            if (mode == Mode.FLEE || mode == Mode.HIDE || mode == Mode.PARENT || mode == Mode.REPORT) {
                loud = true;
                level.playSound(null, w.blockPosition(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 1.0F, 1.35F);
            } else {
                level.playSound(null, w.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 0.9F);
            }
            if (mode == Mode.BRAVE) FolkAction.play(w, FolkAction.Act.POINT, 30);
            if (mode == Mode.PARENT || mode == Mode.FLEE) children(level, w, m, culprit);
        }
        // The victim of an assault, if it can, gets away.
        if (victim != null && victim.isAlive() && m.kind == Mystery.Kind.ASSAULT) {
            STATES.put(victim.getUUID(), new State(Mode.REPORT, m.id, culprit.getUUID(), m.where, victim.tickCount + 500));
            FolkTalk.speak(victim, Lines.pick(r, Lines.SCREAM));
            loud = true;
        }
        // Those who hear it: a look, and the nervous run too.
        if (loud || m.kind.violent()) {
            for (VillageFolkEntity o : level.getEntitiesOfClass(VillageFolkEntity.class, culprit.getBoundingBox().inflate(m.kind.violent() ? 20 : 12),
                    o -> o != culprit && o != victim && o.isAlive() && !o.isSleeping() && !o.isShowcase() && !STATES.containsKey(o.getUUID()))) {
                if (m.culprits.contains(o.getUUID())) continue;
                boolean nervous = Temperament.marks(o).contains(Temperament.Mark.TIMID) || o.life().has(Social.Trait.SHY) || o.isBaby();
                Mode mode = nervous && (m.kind.violent() || r.nextInt(3) == 0) ? Mode.FLEE : Mode.LOOK;
                STATES.put(o.getUUID(), new State(mode, m.id, culprit.getUUID(), m.where, o.tickCount + (mode == Mode.FLEE ? 260 : 80)));
                if (r.nextInt(3) == 0) FolkTalk.speak(o, Lines.pick(r, Lines.HEARD));
                FolkAction.mark(o, mode == Mode.FLEE ? FolkAction.Mark.EXCLAIM : FolkAction.Mark.QUESTION);
            }
        }
    }

    static boolean trader(VillageFolkEntity w) {
        return w.stationTask() == AssistantEntity.StationTask.SHOP || w.stationTask() == AssistantEntity.StationTask.STORE;
    }

    static Mode modeFor(VillageFolkEntity w, Mystery m, Random r) {
        if (w.stationTask() == AssistantEntity.StationTask.GUARD) return Mode.CHASE;
        var marks = Temperament.marks(w);
        boolean timid = marks.contains(Temperament.Mark.TIMID) || w.life().has(Social.Trait.SHY);
        boolean brave = !timid && (marks.contains(Temperament.Mark.RECKLESS) || marks.contains(Temperament.Mark.QUARRELSOME)
            || w.life().has(Social.Trait.GRUMPY) || w.life().has(Social.Trait.HARDWORKING));
        if (w.life().children() > 0 && (m.kind.violent() || timid)) return Mode.PARENT;
        if (m.kind == Mystery.Kind.SHOPLIFTING && trader(w)) return Mode.BRAVE;
        if (brave && m.kind != Mystery.Kind.MURDER) return Mode.BRAVE;
        if (!m.kind.violent() && !timid) return r.nextBoolean() ? Mode.REPORT : Mode.BRAVE;
        int roll = r.nextInt(100);
        return roll < 45 ? Mode.FLEE : roll < 75 ? Mode.HIDE : Mode.REPORT;
    }

    /** The little ones near a fleeing grown-up go with it. */
    static void children(ServerLevel level, VillageFolkEntity w, Mystery m, VillageFolkEntity culprit) {
        for (VillageFolkEntity c : level.getEntitiesOfClass(VillageFolkEntity.class, w.getBoundingBox().inflate(8),
                o -> o.isBaby() && o.isAlive() && !STATES.containsKey(o.getUUID()))) {
            STATES.put(c.getUUID(), new State(Mode.FLEE, m.id, culprit.getUUID(), m.where, c.tickCount + 300));
        }
    }

    // ------------------------------------------------------------------ its part (Detective's hold)

    @Nullable
    static String hold(VillageFolkEntity f, ServerLevel level) {
        State s = STATES.get(f.getUUID());
        if (s == null) return shaken(f, level);
        if (f.tickCount > s.until) {
            STATES.remove(f.getUUID());
            f.setSprinting(false);
            return null;
        }
        VillageFolkEntity from = s.from == null ? null : Civics.find(level, s.from);
        s.step++;
        switch (s.mode) {
            case FLEE, PARENT -> {
                if (s.target == null) s.target = away(level, f, from != null ? from.position() : Vec3.atCenterOf(s.scene), 16);
                f.setSprinting(true);
                walk(f, s.target, 1.25);
                if (s.step % 40 == 0) sweat(level, f);
                if (f.blockPosition().distSqr(s.target) <= 4) s.until = Math.min(s.until, f.tickCount + 60);
                return "running from trouble";
            }
            case HIDE -> {
                BlockPos home = f.getHome();
                Vec3 danger = from != null ? from.position() : Vec3.atCenterOf(s.scene);
                // Indoors only if indoors is away from the trouble; else just away.
                if (home == null || s.step == 1 && Vec3.atCenterOf(home).distanceTo(danger) < f.position().distanceTo(danger) + 4) {
                    s.mode = Mode.FLEE;
                    return "running from trouble";
                }
                if (f.blockPosition().distSqr(home) > 4) {
                    f.setSprinting(true);
                    walk(f, home, 1.2);
                } else {
                    f.setSprinting(false);
                    f.getNavigation().stop();
                }
                if (s.step % 60 == 0) sweat(level, f);
                return "hiding indoors";
            }
            case REPORT -> {
                // [reporting] Walked up to the police (a guard, a player of the watch, the desk) and told, face to face.
                if (s.step % 20 == 1 && Reporting.fromPanic(level, f, s.caseId)) {
                    STATES.remove(f.getUUID());
                    return null;
                }
                BlockPos to = reportTo(level, f);
                if (to == null && s.step < 200) {                           // no watch to run to: away first, and tell later
                    if (s.target == null) s.target = away(level, f, from != null ? from.position() : Vec3.atCenterOf(s.scene), 16);
                    f.setSprinting(true);
                    walk(f, s.target, 1.25);
                    if (f.blockPosition().distSqr(s.target) > 4) return "running to tell somebody";
                }
                if (to == null || f.blockPosition().distSqr(to) <= 9) {
                    Mystery m = Detective.get(s.caseId);
                    if (m != null) {
                        Mystery.Sighting sg = m.sighting(f.getUUID());
                        if (sg != null) sg.told = true;
                        Villages.Village v = Villages.get(m.village);
                        if (v != null) Casework.report(level, v, m, f.displayNameCap());
                        Casework.witnessTold(level, m, f);
                    }
                    STATES.remove(f.getUUID());
                    f.setSprinting(false);
                    return null;
                }
                f.setSprinting(true);
                walk(f, to, 1.2);
                return "running to the watch";
            }
            case BRAVE -> {
                if (from != null && s.step < 30) {
                    f.getLookControl().setLookAt(from, 30F, 30F);
                    walk(f, from.blockPosition(), 0.9);
                    return "shouting after somebody";
                }
                s.mode = Mode.REPORT;
                return "going for the watch";
            }
            case CHASE -> {
                if (from == null || !from.isAlive()) { STATES.remove(f.getUUID()); return null; }
                f.setSprinting(true);
                walk(f, from.blockPosition(), 1.3);
                if (f.distanceTo(from) < 1.8) {
                    STATES.remove(f.getUUID());
                    f.setSprinting(false);
                    Mystery m = Detective.get(s.caseId);
                    if (m != null) Casework.caught(level, m, f, from);
                    return null;
                }
                return "giving chase";
            }
            case LOOK -> {
                f.getNavigation().stop();
                f.getLookControl().setLookAt(s.scene.getX() + 0.5, s.scene.getY() + 1.2, s.scene.getZ() + 0.5);
                return "staring";
            }
        }
        return null;
    }

    /** A witness still shaken stays in after dark (not the watch). */
    @Nullable
    static String shaken(VillageFolkEntity f, ServerLevel level) {
        if (f.tickCount % 20 != 0 || f.stationTask() == AssistantEntity.StationTask.GUARD) return null;
        long t = Math.floorMod(level.getDayTime(), 24000L);
        if (t < 13000 || t > 23000 || !shakenNow(f, level)) return null;
        BlockPos home = f.getHome();
        if (home == null || f.blockPosition().distSqr(home) <= 9) return null;
        walk(f, home, 0.8);
        return "keeping indoors after what happened";
    }

    /** Still shaken by a crime it saw. */
    static boolean shakenNow(VillageFolkEntity f, ServerLevel level) {
        long now = level.getGameTime();
        for (Mystery m : Detective.all()) {
            if (m.time / 24000L < level.getDayTime() / 24000L - 4) continue;
            Mystery.Sighting s = m.sighting(f.getUUID());
            if (s != null && s.shakenUntil > now) return true;
        }
        return false;
    }

    static boolean panicking(VillageFolkEntity f) {
        return STATES.containsKey(f.getUUID());
    }

    private static void sweat(ServerLevel level, VillageFolkEntity f) {
        FolkAction.mark(f, FolkAction.Mark.SWEAT);
        level.sendParticles(ParticleTypes.SPLASH, f.getX(), f.getEyeY() + 0.2, f.getZ(), 6, 0.25, 0.1, 0.25, 0.05);
    }

    /** Where to run: away from the trouble, on open ground. */
    static BlockPos away(ServerLevel level, VillageFolkEntity f, Vec3 from, double far) {
        Vec3 d = f.position().subtract(from);
        if (d.horizontalDistanceSqr() < 0.25) d = new Vec3(f.getRandom().nextDouble() - 0.5, 0, f.getRandom().nextDouble() - 0.5);
        d = new Vec3(d.x, 0, d.z).normalize().scale(far);
        int x = (int) Math.floor(f.getX() + d.x), z = (int) Math.floor(f.getZ() + d.z);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (Math.abs(y - f.getY()) > 6) y = (int) Math.floor(f.getY());
        return new BlockPos(x, y, z);
    }

    /** The nearest guard on duty, else the watch house, else the square. */
    @Nullable
    static BlockPos reportTo(ServerLevel level, VillageFolkEntity f) {
        UUID village = f.ownerId();
        if (village == null) return null;
        VillageFolkEntity best = null;
        for (VillageFolkEntity g : Patrols.watch(village)) {
            if (g == f || !g.isAlive() || g.level() != level) continue;
            if (best == null || g.distanceToSqr(f) < best.distanceToSqr(f)) best = g;
        }
        if (best != null && best.distanceTo(f) < 48) return best.blockPosition();
        return Villages.builtAt(village, WatchHouse.STRUCTURE);
    }

    private static void walk(VillageFolkEntity f, BlockPos to, double speed) {
        Integer last = PATHED.get(f.getUUID());
        if (last == null || f.tickCount - last > 30 || f.tickCount < last || f.getNavigation().isDone()) {
            f.walkTo(to, speed);
            PATHED.put(f.getUUID(), f.tickCount);
        }
    }
}
