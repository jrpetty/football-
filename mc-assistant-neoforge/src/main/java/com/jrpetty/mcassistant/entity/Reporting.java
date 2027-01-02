package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.detective.Lines;
import com.jrpetty.mcassistant.detective.ReportLines;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import com.jrpetty.mcassistant.village.Ledger;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;

/**
 * [reporting] Folk walk up to the police to report a crime: the victim, a witness, the one who found a body.
 *
 * <p>Who it goes to: the nearest of a free guard of the watch and a player of the watch (sworn in as a special constable
 * or detective, or carrying the town's badge) who is about (online, in the same world, within {@link #PLAYER_REACH});
 * else the front desk of the watch house. It walks (a run while it is far), stops at talking distance, faces the one it
 * tells, and tells it; the case's notes have it ("Bree walked up to Hob of the watch and reported it").
 * <ul>
 * <li><b>To a guard</b>: the guard runs to the scene of a petty case with it (Incidents.respondTo); a detective case is
 *     the watch's to work.</li>
 * <li><b>To a player</b>: it says its piece, in its bubble and in the player's chat, and waits. Right-clicked, the talk
 *     screen opens on its report with three answers at the top: <i>take the report</i> (the case opened on the crime board,
 *     the player its investigator if no other player is, and its statement on the case), <i>ask what it saw</i> (what it
 *     saw itself and nothing more), or <i>send it to the watch house</i>. Ignored for twenty seconds, or walked away from,
 *     it goes to the desk instead, with a word. It never asks twice.</li>
 * <li><b>At the desk</b>: it stands at the counter and says it; the desk's guard writes it down (or, nobody on, it writes
 *     it in the casebook itself), the pages turn, and the case's notes have it.</li>
 * <li><b>A child</b> runs to a parent if one is near, else to the watch, and says only that something is wrong; the
 *     parent tells the watch in its place.</li>
 * </ul>
 * The culprit never reports its own crime. One report per case per folk. A folk asleep, or still running from what it
 * saw, reports once it is up and calm (the morning, for a sleeper): kept with the watch's books, so a restart keeps it.
 * A report under way (a walk) is memory only, and dropped cleanly by a restart: the case itself was put on the books
 * when it was reported, by the same timings as ever, whether anybody walks or not.
 */
public final class Reporting {

    private Reporting() {}

    /** How far off a player of the watch is looked for; how close the teller stands; how long it waits on a player. */
    static final double PLAYER_REACH = 64.0, TALK = 3.0, WALKED_OFF = 10.0;
    static final int WAIT = 400, WALK_MOST = 900, LINGER = 400, DESK_REACH = 160;
    /** For the operators' staging (/village crime mystery report): who the next report goes to ("player", "guard", "desk"). */
    static volatile String forceTo = "";

    static void resetForTests() {
        forceTo = "";
    }

    // ------------------------------------------------------------------ the cases: who reports

    /** A petty case reported (Incidents.reported): the victim, or the witness who told, walks to the police with it. */
    static void crime(ServerLevel level, Villages.Village v, Crime.Case c, String by) {
        VillageFolkEntity reporter = null;
        String role = "victim";
        for (Crime.Witness w : c.witnesses) {
            if (w.player || !w.name.equals(by) || w.id.equals(c.culprit) || w.id.equals(c.victim)) continue;
            reporter = Civics.find(level, w.id);
            role = "witness";
            break;
        }
        if (reporter == null && c.victim != null && !c.victim.equals(c.culprit)) {
            reporter = Civics.find(level, c.victim);
            role = "victim";
        }
        if (reporter == null || !reporter.isAlive() || reporter.stationTask() == AssistantEntity.StationTask.GUARD) return;
        begin(level, v, reporter, c.id, false, reporter.isBaby() ? "child" : role, false);
    }

    /**
     * A detective case reported (Casework.report): a real folk to tell it. A body found (a murder nobody saw) is found by
     * the grown folk nearest it who is up and about, and reported by name; an assault by its victim; anything else by the
     * victim if it knows, else the witness who told. Returns who the case says reported it.
     */
    static String mystery(ServerLevel level, Villages.Village v, Mystery m, String by) {
        if (!Police.active()) return by;
        if (m.kind == Mystery.Kind.MURDER) {
            if (!"a passer-by".equals(by)) {
                VillageFolkEntity w = witnessNamed(level, m, by);
                if (w != null) begin(level, v, w, m.id, true, w.isBaby() ? "child" : "witness", false);
                return by;
            }
            VillageFolkEntity finder = finder(level, v, m);
            if (finder == null) return by;
            begin(level, v, finder, m.id, true, finder.isBaby() ? "child" : "finder", false);
            return finder.isSleeping() ? by : finder.displayNameCap();
        }
        VillageFolkEntity victim = m.victim == null ? null : Civics.find(level, m.victim);
        if (victim != null && victim.isAlive() && !m.culprits.contains(victim.getUUID()) && victim.stationTask() != AssistantEntity.StationTask.GUARD
                && (m.kind == Mystery.Kind.ASSAULT || by.equals(m.victimName) || witnessNamed(level, m, by) == null)) {
            begin(level, v, victim, m.id, true, victim.isBaby() ? "child" : "victim", false);
            return by;
        }
        VillageFolkEntity w = witnessNamed(level, m, by);
        if (w != null) begin(level, v, w, m.id, true, w.isBaby() ? "child" : "witness", false);
        return by;
    }

    @Nullable
    private static VillageFolkEntity witnessNamed(ServerLevel level, Mystery m, String by) {
        for (Mystery.Sighting s : m.sightings) {
            if (s.player || !s.name.equals(by) || m.culprits.contains(s.who)) continue;
            VillageFolkEntity f = Civics.find(level, s.who);
            if (f != null && f.isAlive() && f.stationTask() != AssistantEntity.StationTask.GUARD) return f;
        }
        return null;
    }

    /** Who finds a body: the nearest grown folk up and about (not the culprit, not the watch); else a child; else a sleeper near. */
    @Nullable
    static VillageFolkEntity finder(ServerLevel level, Villages.Village v, Mystery m) {
        VillageFolkEntity best = null, child = null, sleeper = null;
        double bd = 96 * 96, cd = 40 * 40, sd = 40 * 40;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || !f.isAlive() || f.isShowcase() || f.level() != level) continue;
            if (m.culprits.contains(f.getUUID()) || f.getUUID().equals(m.victim) || f.stationTask() == AssistantEntity.StationTask.GUARD) continue;
            if (f.isHired() || WatchHouse.custodyOf(f.getUUID()) != null || f.trip() != null) continue;
            double d = f.blockPosition().distSqr(m.where);
            if (f.isSleeping()) { if (!f.isBaby() && d < sd) { sd = d; sleeper = f; } continue; }
            if (f.isBaby()) { if (d < cd) { cd = d; child = f; } continue; }
            if (d < bd) { bd = d; best = f; }
        }
        return best != null ? best : child != null ? child : sleeper;
    }

    /** Panic's run to the watch (a witness in the moment) handed to a walk-up report. True if it has one now. */
    static boolean fromPanic(ServerLevel level, VillageFolkEntity f, int caseId) {
        if (!Police.active()) return false;
        Mystery m = Detective.get(caseId);
        Villages.Village v = m == null ? null : Villages.get(m.village);
        if (v == null || m.culprits.contains(f.getUUID())) return false;
        if (made(v.id(), f.getUUID(), caseId)) return true;              // told already, or on its way: no second run
        dropLater(v.id(), f.getUUID(), caseId);
        begin(level, v, f, caseId, true, f.isBaby() ? "child" : f.getUUID().equals(m.victim) ? "victim" : "witness", true);
        return made(v.id(), f.getUUID(), caseId);
    }

    // ------------------------------------------------------------------ setting off

    /**
     * This folk goes to tell the police of this case, now if it can; asleep or still panicking, once it is up and calm.
     * Never the culprit; once per case per folk.
     */
    static void begin(ServerLevel level, Villages.Village v, VillageFolkEntity f, int caseId, boolean mystery, String role, boolean now) {
        if (!Police.active() || !f.isAlive() || culprit(f.getUUID(), caseId, mystery) || !open(caseId, mystery)) return;
        if (made(v.id(), f.getUUID(), caseId)) return;
        boolean busy = f.isSleeping() || !now && Panic.panicking(f) || Incidents.task(f) != null || f.isHired()
            || WatchHouse.custodyOf(f.getUUID()) != null || f.trip() != null;
        if (busy) {
            later(v.id(), f.getUUID(), caseId, mystery, role, level.getGameTime());
            return;
        }
        if (now) Panic.STATES.remove(f.getUUID());
        Incidents.Task t = Incidents.newTask(Incidents.Kind.REPORT, v.id(), level.getGameTime());
        t.caseId = caseId;
        t.mystery = mystery;
        t.role = role;
        t.to = where(caseId, mystery);
        t.step = level.getGameTime();
        if (!aim(level, v, f, t, null)) return;
        made(v.id(), f.getUUID(), caseId, true);
        Incidents.putTask(f, t);
        f.setSprinting(true);
        Random r = new Random(f.getRandom().nextLong());
        FolkTalk.speak(f, role.equals("child") ? ReportLines.pick(r, ReportLines.CHILD_SET_OFF)
            : t.target.equals("player") ? ReportLines.pick(r, ReportLines.SET_OFF) : setOff(f, t, r));
        if (t.target.equals("player")) incoming(level, f, t);
    }

    private static String setOff(VillageFolkEntity f, Incidents.Task t, Random r) {
        if (t.target.equals("guard")) return FolkTalk.pick(f.getRandom(), "Watch! I need the watch!", "Guard! Wait there!", "Watch! Over here!",
            "Hold on — watch!", "Guard! A word!", "Watch! Don't go anywhere!");
        return FolkTalk.pick(f.getRandom(), "Right. The watch house.", "Somebody needs to write this down.", "The desk. They'll want this at the desk.",
            "Watch house. Now.", "I'm telling the watch.", "I know where the watch house is. More or less.");
    }

    /**
     * Who it goes to, written on the task: the nearer of a free guard and a player of the watch, else the desk; a child
     * to its parent first. False if there is nobody and nowhere (the case stands on the books without a walk).
     */
    static boolean aim(ServerLevel level, Villages.Village v, VillageFolkEntity f, Incidents.Task t, @Nullable UUID notPlayer) {
        t.other = null;
        t.player = null;
        t.desk = null;
        t.target = "";
        if (t.role.equals("child") && notPlayer == null) {
            VillageFolkEntity parent = parent(level, f);
            if (parent != null) {
                t.other = parent.getUUID();
                t.target = "parent";
                return true;
            }
        }
        boolean deskOnly = notPlayer != null;
        VillageFolkEntity g = deskOnly ? null : WatchHouse.nearestGuard(level, v, f.blockPosition(), Incidents.CALL * 1.5, null);
        ServerPlayer p = deskOnly ? null : policePlayer(level, v, f, notPlayer);
        String force = forceTo;
        if (!force.isEmpty()) {
            forceTo = "";
            if (force.equals("player")) {
                ServerPlayer any = nearestPlayer(level, f);
                if (any != null) p = any;
                g = p != null ? null : g;
            } else if (force.equals("guard")) {
                p = null;
            } else if (force.equals("desk")) {
                p = null;
                g = null;
            }
        }
        if (p != null && (g == null || p.distanceToSqr(f) <= g.distanceToSqr(f))) {
            t.player = p.getUUID();
            t.target = "player";
            return true;
        }
        if (g != null) {
            t.other = g.getUUID();
            t.target = "guard";
            return true;
        }
        BlockPos desk = deskSpot(level, v);
        if (desk != null && desk.distSqr(f.blockPosition()) <= (double) DESK_REACH * DESK_REACH) {
            t.desk = desk;
            t.target = "desk";
            return true;
        }
        if (notPlayer != null) {
            // Sent away from a player with no desk to go to: the nearest guard after all, wherever it is.
            VillageFolkEntity any = WatchHouse.nearestGuard(level, v, f.blockPosition(), 200.0, null);
            if (any != null) {
                t.other = any.getUUID();
                t.target = "guard";
                return true;
            }
        }
        return false;
    }

    /** A player of the watch about: sworn in, or carrying the town's badge; online, in this world, within reach, not watching. */
    @Nullable
    static ServerPlayer policePlayer(ServerLevel level, Villages.Village v, VillageFolkEntity f, @Nullable UUID not) {
        ServerPlayer best = null;
        double bd = PLAYER_REACH * PLAYER_REACH;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !p.isAlive() || p.getUUID().equals(not) || !Accusations.police(v.id(), p)) continue;
            double d = p.distanceToSqr(f);
            if (d < bd) { bd = d; best = p; }
        }
        return best;
    }

    @Nullable
    private static ServerPlayer nearestPlayer(ServerLevel level, VillageFolkEntity f) {
        ServerPlayer best = null;
        double bd = PLAYER_REACH * PLAYER_REACH * 4;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            double d = p.distanceToSqr(f);
            if (d < bd) { bd = d; best = p; }
        }
        return best;
    }

    @Nullable
    private static VillageFolkEntity parent(ServerLevel level, VillageFolkEntity child) {
        VillageFolkEntity best = null;
        for (UUID id : child.parentIds()) {
            VillageFolkEntity p = Civics.find(level, id);
            if (p == null || !p.isAlive() || p.isSleeping() || p.distanceTo(child) > 48) continue;
            if (best == null || p.distanceToSqr(child) < best.distanceToSqr(child)) best = p;
        }
        return best;
    }

    /** Where a visitor stands at the front desk: before the counter, inside the door. Null with no watch house. */
    @Nullable
    static BlockPos deskSpot(ServerLevel level, Villages.Village v) {
        Ledger.Building b = WatchHouse.of(v.id());
        if (b == null || !Arrived.at(level, b.anchor())) return null;
        return WatchHouse.at(b, 2, 0, -3);
    }

    /** The player told one is coming: a line over the hotbar, and a chime. */
    private static void incoming(ServerLevel level, VillageFolkEntity f, Incidents.Task t) {
        ServerPlayer p = Incidents.serverPlayer(level, t.player);
        if (p == null) return;
        p.displayClientMessage(Component.literal(Lines.fill(ReportLines.pick(new Random(), ReportLines.INCOMING), "who", f.displayNameCap()))
            .withStyle(ChatFormatting.GOLD), true);
        p.playNotifySound(SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.NEUTRAL, 0.6F, 1.5F);
    }

    // ------------------------------------------------------------------ the walk and the telling (Incidents.hold)

    /** The reporter's part, from Incidents.hold. What it is doing, or null when done. */
    @Nullable
    static String step(ServerLevel level, Villages.Village v, VillageFolkEntity f, Incidents.Task t, long gt) {
        if (!open(t.caseId, t.mystery)) {
            Incidents.endTask(f);
            return null;
        }
        return switch (t.stage) {
            case 0 -> walk(level, v, f, t, gt);
            case 1 -> waitOnPlayer(level, v, f, t, gt);
            case 2 -> tellGuard(level, v, f, t, gt);
            case 3 -> linger(level, f, t, gt);
            case 4 -> atDesk(level, v, f, t, gt);
            case 5 -> showTheWay(f, t, gt);
            default -> { Incidents.endTask(f); yield null; }
        };
    }

    private static String walk(ServerLevel level, Villages.Village v, VillageFolkEntity f, Incidents.Task t, long gt) {
        if (gt - t.step > WALK_MOST) {
            if (!t.target.equals("desk") && retarget(level, v, f, t, gt, t.player)) return "on its way to the watch house";
            Incidents.endTask(f);
            return null;
        }
        switch (t.target) {
            case "guard", "parent" -> {
                VillageFolkEntity g = Civics.find(level, t.other);
                if (g == null || !g.isAlive() || g.isSleeping()) {
                    if (retarget(level, v, f, t, gt, null)) return "looking for the watch";
                    Incidents.endTask(f);
                    return null;
                }
                double d = f.distanceTo(g);
                if (d > TALK) {
                    go(f, g.blockPosition(), d);
                    if (d < 12 && Incidents.task(g) == null && !g.isSleeping()) {
                        g.getNavigation().stop();
                        g.getLookControl().setLookAt(f, 30.0F, 30.0F);
                    }
                    return t.target.equals("parent") ? "running to their parent" : "running to the watch";
                }
                arrive(f, g);
                g.getLookControl().setLookAt(f, 30.0F, 30.0F);
                Random r = new Random(f.getRandom().nextLong());
                if (t.target.equals("parent")) return toParent(level, v, f, g, t, r);
                FolkTalk.speak(f, t.role.equals("child") ? report(level, f, t, r)
                    : Lines.fill(ReportLines.pick(r, ReportLines.TO_GUARD), "name", g.displayNameCap()));
                t.stage = 2;
                t.step = gt;
                return "telling the watch what happened";
            }
            case "player" -> {
                ServerPlayer p = Incidents.serverPlayer(level, t.player);
                if (p == null || p.level() != level || !p.isAlive() || p.isSpectator() || p.distanceTo(f) > PLAYER_REACH * 1.5) {
                    if (retarget(level, v, f, t, gt, t.player)) return "on its way to the watch house";
                    Incidents.endTask(f);
                    return null;
                }
                double d = f.distanceTo(p);
                if (d > TALK) {
                    go(f, p.blockPosition(), d);
                    return "coming to " + p.getName().getString() + " with a report";
                }
                arrive(f, p);
                Random r = new Random(f.getRandom().nextLong());
                t.said = report(level, f, t, r);
                String opener = t.role.equals("child") ? "" : ReportLines.pick(r, ReportLines.TO_PLAYER);
                FolkTalk.speak(f, opener.isEmpty() ? t.said : opener);
                p.sendSystemMessage(Component.literal(f.displayNameCap() + ": ").withStyle(ChatFormatting.YELLOW)
                    .append(Component.literal((opener.isEmpty() ? "" : opener + " ") + t.said).withStyle(ChatFormatting.WHITE)));
                p.sendSystemMessage(Component.literal("Right-click " + f.displayNameCap() + " to take the report, ask what they saw, or send them to the watch house.")
                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                p.displayClientMessage(Component.literal(f.displayNameCap() + " has a report for you. Right-click them to answer.").withStyle(ChatFormatting.GOLD), true);
                noted(level, f, t, playerWords(level, p, t));
                t.stage = 1;
                t.step = gt;
                t.best = opener.isEmpty() ? 1 : 0;                      // the report itself is said out loud after the opener
                return "reporting to " + p.getName().getString();
            }
            case "desk" -> {
                if (t.desk == null) { Incidents.endTask(f); return null; }
                double d = Math.sqrt(f.blockPosition().distSqr(t.desk));
                if (!Mischief.near(f, t.desk, 1.6) && !(d < 3.5 && f.getNavigation().isDone())) {
                    go(f, t.desk, d);
                    return "on its way to the watch house";
                }
                f.getNavigation().stop();
                f.setSprinting(false);
                Ledger.Building b = WatchHouse.of(v.id());
                if (b != null) {
                    BlockPos lectern = WatchHouse.at(b, WatchHouse.LECTERN);
                    f.getLookControl().setLookAt(lectern.getX() + 0.5, lectern.getY() + 1.4, lectern.getZ() + 0.5);
                }
                FolkTalk.speak(f, ReportLines.pick(new Random(f.getRandom().nextLong()), ReportLines.TO_DESK));
                t.stage = 4;
                t.step = gt;
                t.best = 0;
                return "reporting at the watch house desk";
            }
            default -> {
                Incidents.endTask(f);
                return null;
            }
        }
    }

    /** Walked, at a run while it is far, at a walk the last few steps. */
    private static void go(VillageFolkEntity f, BlockPos to, double d) {
        f.setSprinting(d > 8);
        Incidents.walk(f, to, d > 8 ? 1.15D : 0.8D);
    }

    private static void arrive(VillageFolkEntity f, net.minecraft.world.entity.Entity who) {
        f.getNavigation().stop();
        f.setSprinting(false);
        f.getLookControl().setLookAt(who, 30.0F, 30.0F);
    }

    /** A child at its parent's side: it says what it saw done (never who); the parent takes it to the watch. */
    private static String toParent(ServerLevel level, Villages.Village v, VillageFolkEntity f, VillageFolkEntity parent, Incidents.Task t, Random r) {
        FolkTalk.speak(f, report(level, f, t, r));
        FolkTalk.speak(parent, ReportLines.pick(r, ReportLines.PARENT_TAKES));
        note(level, t, f.displayNameCap() + " (a child) ran to " + parent.displayNameCap() + " and told them what it saw at " + place(t) + ".");
        Incidents.endTask(f);
        BlockPos home = f.getHome();
        if (home != null) f.walkTo(home, 0.8D);
        if (!made(v.id(), parent.getUUID(), t.caseId) && !culprit(parent.getUUID(), t.caseId, t.mystery)) {
            begin(level, v, parent, t.caseId, t.mystery, "parent", false);
        }
        return null;
    }

    /** Told a guard: it hears it; a petty case it runs to; the teller shows the way. */
    private static String tellGuard(ServerLevel level, Villages.Village v, VillageFolkEntity f, Incidents.Task t, long gt) {
        VillageFolkEntity g = Civics.find(level, t.other);
        if (g == null) { Incidents.endTask(f); return null; }
        f.getNavigation().stop();
        f.getLookControl().setLookAt(g, 30.0F, 30.0F);
        if (g.isAlive() && !g.isSleeping() && Incidents.task(g) == null) {     // [watch87] it hears it out, not walking off on its round
            g.getNavigation().stop();
            g.getLookControl().setLookAt(f, 30.0F, 30.0F);
        }
        if (gt - t.step < 30) return "telling the watch what happened";
        Random r = new Random(f.getRandom().nextLong());
        if (!t.role.equals("child")) FolkTalk.speak(f, report(level, f, t, r));
        noted(level, f, t, g.displayNameCap() + " of the watch");
        toldWatch(level, f, t);
        if (!t.mystery) {
            Crime.Case c = Crime.get(t.caseId);
            if (c != null) Incidents.respondTo(level, v, g, c, f);
            t.stage = 5;
            t.step = gt;
            return "telling the watch what happened";
        }
        Mystery m = Detective.get(t.caseId);
        if (m != null && Incidents.task(g) == null) {
            FolkTalk.speak(g, ReportLines.pick(r, ReportLines.GUARD_HEARS));
            if (m.investigator == null) {
                m.investigator = g.getUUID();
                m.investigatorName = g.displayNameCap();
                m.investigatorPlayer = false;
                Detective.note(m, g, Lines.fill(Lines.pick(new Random(m.id), Lines.WATCH_TAKES), "by", g.displayNameCap()), true);
            }
        }
        Incidents.endTask(f);
        return null;
    }

    /** A petty case told to a guard: the teller walks back to the scene with it a little way. */
    private static String showTheWay(VillageFolkEntity f, Incidents.Task t, long gt) {
        if (t.to == null || gt - t.step > 300 || Mischief.near(f, t.to, 3.0)) {
            Incidents.endTask(f);
            return null;
        }
        Incidents.walk(f, t.to, 0.9D);
        return "showing the watch where it happened";
    }

    /** Told a player: it waits for an answer, facing it. Twenty seconds ignored, or walked away from: the desk. */
    private static String waitOnPlayer(ServerLevel level, Villages.Village v, VillageFolkEntity f, Incidents.Task t, long gt) {
        ServerPlayer p = Incidents.serverPlayer(level, t.player);
        Random r = new Random(f.getRandom().nextLong());
        if (p == null || p.level() != level || !p.isAlive()) {
            if (retarget(level, v, f, t, gt, t.player)) return "on its way to the watch house";
            Incidents.endTask(f);
            return null;
        }
        f.getNavigation().stop();
        f.getLookControl().setLookAt(p, 30.0F, 30.0F);
        if (f.distanceTo(p) > WALKED_OFF) {
            FolkTalk.speak(f, ReportLines.pick(r, ReportLines.WALKED_OFF));
            note(level, t, p.getName().getString() + " walked off; " + f.displayNameCap() + " took it to the watch house instead.");
            if (retarget(level, v, f, t, gt, t.player)) return "on its way to the watch house";
            Incidents.endTask(f);
            return null;
        }
        if (t.best == 0 && gt - t.step >= 50 && !t.said.isEmpty()) {
            t.best = 1;
            FolkTalk.speak(f, t.said);
        }
        if (gt - t.step > WAIT) {
            FolkTalk.speak(f, ReportLines.pick(r, ReportLines.IGNORED));
            note(level, t, p.getName().getString() + " didn't take it; " + f.displayNameCap() + " took it to the watch house instead.");
            if (retarget(level, v, f, t, gt, t.player)) return "on its way to the watch house";
            Incidents.endTask(f);
            return null;
        }
        return "waiting for " + p.getName().getString() + " to take its report";
    }

    /** Taken by a player: about a while, for its questions, then back to its day. */
    private static String linger(ServerLevel level, VillageFolkEntity f, Incidents.Task t, long gt) {
        ServerPlayer p = Incidents.serverPlayer(level, t.player);
        if (p == null || p.level() != level || f.distanceTo(p) > 12 || gt - t.step > LINGER) {
            Incidents.endTask(f);
            return null;
        }
        f.getNavigation().stop();
        f.getLookControl().setLookAt(p, 30.0F, 30.0F);
        return "answering " + p.getName().getString() + "'s questions";
    }

    /** At the counter: said; the desk's guard writes it (or it writes it in the casebook), the pages turn; then off. */
    private static String atDesk(ServerLevel level, Villages.Village v, VillageFolkEntity f, Incidents.Task t, long gt) {
        f.getNavigation().stop();
        Ledger.Building b = WatchHouse.of(v.id());
        BlockPos lectern = b == null ? f.blockPosition() : WatchHouse.at(b, WatchHouse.LECTERN);
        f.getLookControl().setLookAt(lectern.getX() + 0.5, lectern.getY() + 1.4, lectern.getZ() + 0.5);
        long in = gt - t.step;
        if (in >= 40 && t.best == 0) {
            t.best = 1;
            Random r = new Random(f.getRandom().nextLong());
            FolkTalk.speak(f, report(level, f, t, r));
            VillageFolkEntity desk = deskGuard(level, v, lectern);
            level.playSound(null, lectern, SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 1.0F, 1.0F);
            level.sendParticles(ParticleTypes.ENCHANT, lectern.getX() + 0.5, lectern.getY() + 1.2, lectern.getZ() + 0.5, 14, 0.3, 0.2, 0.3, 0.4);
            if (desk != null) {
                desk.getLookControl().setLookAt(f, 30.0F, 30.0F);
                FolkAction.play(desk, FolkAction.Act.WRITE, 60);
                t.other = desk.getUUID();
            } else {
                FolkAction.play(f, FolkAction.Act.WRITE, 60);
            }
            noted(level, f, t, "the desk at the watch house");
            note(level, t, desk != null ? desk.displayNameCap() + ", on the desk, wrote it down." : "Nobody was on the desk; it went in the casebook.");
            casebook(level, v, f, t, desk);                                    // [crimefix] and it really is in the casebook
            toldWatch(level, f, t);
            if (!t.mystery && desk != null) {
                Crime.Case c = Crime.get(t.caseId);
                if (c != null) Incidents.respondTo(level, v, desk, c, f);
            }
        }
        if (in >= 80 && t.best == 1) {
            t.best = 2;
            VillageFolkEntity desk = Civics.find(level, t.other);
            Random r = new Random(f.getRandom().nextLong());
            if (desk != null && desk.isAlive() && desk.distanceTo(f) < 8) FolkTalk.speak(desk, ReportLines.pick(r, ReportLines.DESK_ANSWERS));
            else FolkTalk.speak(f, ReportLines.pick(r, ReportLines.DESK_EMPTY));
        }
        if (in >= 140) {
            Incidents.endTask(f);
            return null;
        }
        return "reporting at the watch house desk";
    }

    @Nullable
    private static VillageFolkEntity deskGuard(ServerLevel level, Villages.Village v, BlockPos lectern) {
        for (VillageFolkEntity g : Roster.on(level, v, Roster.Duty.DESK)) {
            if (g.isAlive() && !g.isSleeping() && g.blockPosition().distSqr(lectern) <= 36) return g;
        }
        for (VillageFolkEntity g : Patrols.watch(v.id())) {
            if (g.isAlive() && !g.isSleeping() && g.level() == level && g.blockPosition().distSqr(lectern) <= 25) return g;
        }
        return null;
    }

    /** To the desk instead (or, with none, a guard): false if there is nowhere to go. */
    private static boolean retarget(ServerLevel level, Villages.Village v, VillageFolkEntity f, Incidents.Task t, long gt, @Nullable UUID notPlayer) {
        UUID player = t.player;
        String was = t.target;
        if (!aim(level, v, f, t, notPlayer != null ? notPlayer : player != null ? player : new UUID(0, 0))) return false;
        if (t.target.equals(was) && "desk".equals(was)) return false;
        t.stage = 0;
        t.step = gt;
        return true;
    }

    // ------------------------------------------------------------------ what it says

    /** Its report, by who it is to the case and what was done. */
    static String report(ServerLevel level, VillageFolkEntity f, Incidents.Task t, Random r) {
        String place = place(t);
        if (t.mystery) {
            Mystery m = Detective.get(t.caseId);
            if (m == null) return "Something's happened.";
            String what = Casework.cap(m.what());
            return switch (t.role) {
                case "finder" -> Lines.fill(ReportLines.pick(r, ReportLines.FINDER), "victim", m.victimName, "place", place);
                // [crimelines] What it saw done, by the kind: a lifted purse is not somebody lying down.
                case "child" -> Lines.fill(ReportLines.pick(r, ReportLines.childPool(m.kind.name())), "place", place,
                    "thing", ReportLines.childThing(m.kind.name(), m.goods));
                case "parent" -> Lines.fill(ReportLines.pick(r, ReportLines.PARENT_REPORT), "place", place, "what", m.kind == Mystery.Kind.MURDER
                    ? "Somebody's been hurt, badly" : what);
                // [crimefix] In its own words: "my window", "3 coins", never "Bree's" of itself.
                case "victim" -> Lines.fill(ReportLines.pick(r, ReportLines.victimPool(m.kind.name())), "thing",
                    ReportLines.thing(m.kind.name(), m.goods, m.coins), "place", place);
                default -> Lines.fill(ReportLines.pick(r, ReportLines.WITNESS), "what", what, "place", place);
            };
        }
        Crime.Case c = Crime.get(t.caseId);
        if (c == null) return "Something's happened.";
        String what = Mischief.capital(c.what());
        return switch (t.role) {
            case "child" -> Lines.fill(ReportLines.pick(r, ReportLines.childPool(c.kind.name())), "place", place,
                "thing", ReportLines.childThing(c.kind.name(), c.kind == Crime.Kind.VANDALISM ? c.brokeWhat : c.goods));
            case "parent" -> Lines.fill(ReportLines.pick(r, ReportLines.PARENT_REPORT), "place", place, "what", what);
            case "victim" -> Lines.fill(ReportLines.pick(r, ReportLines.victimPool(c.kind.name())), "thing",
                ReportLines.thing(c.kind.name(), c.kind == Crime.Kind.VANDALISM ? c.brokeWhat : c.goods, c.coins), "place", place);
            default -> Lines.fill(ReportLines.pick(r, ReportLines.WITNESS), "what", what, "place", place);
        };
    }

    /** "Ask what they saw": what it saw itself, and nothing it heard (the gossip is witness-only). */
    static String account(ServerLevel level, VillageFolkEntity f, Incidents.Task t) {
        Random r = new Random(f.getUUID().getLeastSignificantBits() ^ t.caseId);
        if (t.role.equals("child")) {
            // [crimelines] How it was done, by the kind; of a body, nothing it should have to say.
            Mystery cm = t.mystery ? Detective.get(t.caseId) : null;
            Crime.Case cc = t.mystery ? null : Crime.get(t.caseId);
            String kind = cm != null ? cm.kind.name() : cc != null ? cc.kind.name() : "";
            return ReportLines.pick(r, ReportLines.childSawPool(kind));
        }
        String place = place(t);
        boolean victim = t.role.equals("victim");
        if (t.mystery) {
            Mystery m = Detective.get(t.caseId);
            if (m == null) return ReportLines.pick(r, ReportLines.SAW_NOTHING);
            if (t.role.equals("finder")) {
                return Lines.fill(ReportLines.pick(r, ReportLines.FINDER_SAW), "victim", m.victimName, "place", place,
                    "hour", Crime.hour(m.reportedAt > 0 ? m.reportedAt : level.getDayTime()));
            }
            Mystery.Sighting s = m.sighting(f.getUUID());
            // [crimelines] The victim has said what it lost in its own words already: not again, and never by its own name.
            if (s == null) return ReportLines.pick(r, ReportLines.SAW_NOTHING) + (victim ? "" : " " + Casework.cap(m.what()) + ".");
            return "At " + place + ", " + Crime.hour(m.time) + ". " + s.recall.describe(new Random(m.id * 31L + f.getUUID().hashCode()));
        }
        Crime.Case c = Crime.get(t.caseId);
        if (c == null) return ReportLines.pick(r, ReportLines.SAW_NOTHING);
        Crime.Witness w = c.witness(f.getUUID());
        if (w == null) return ReportLines.pick(r, ReportLines.SAW_NOTHING) + (victim ? "" : " " + Mischief.capital(c.what()) + ".");
        String who = w.thinks != null && w.certainty >= 60 ? " Looked like " + w.thinksName + " to me, and I had a good look."
            : w.thinks != null ? " I think it was " + w.thinksName + ", but I wouldn't swear to it."
            : !w.outfit.isEmpty() ? " Somebody in " + w.outfit.toLowerCase(Locale.ROOT).replace('_', ' ') + "'s clothes. That's all I got."
            : " I didn't get a look at the face.";
        return "I saw " + w.saw + " at " + c.place + "." + who;
    }

    private static String playerWords(ServerLevel level, ServerPlayer p, Incidents.Task t) {
        UUID village = t.village;
        boolean sworn = PlayerLaw.sworn(village, p.getUUID());
        return p.getName().getString() + (sworn ? ", special constable," : ", who carries the watch's badge,");
    }

    // ------------------------------------------------------------------ the player's answers (FolkTalk.answer)

    /**
     * Said to a folk with a report for this player: right-clicked, its report; "I'll take the report", "What did you see?",
     * "Take it to the watch house". Null for anything else (or a folk with nothing for this player).
     */
    @Nullable
    static String talk(VillageFolkEntity f, ServerPlayer p, TalkTopic topic, String text) {
        Incidents.Task t = Incidents.task(f);
        if (t == null || t.kind != Incidents.Kind.REPORT || !p.getUUID().equals(t.player) || !(f.level() instanceof ServerLevel level)) return null;
        Villages.Village v = Villages.get(t.village);
        if (v == null) return null;
        boolean waiting = t.stage == 1 || t.stage == 0 && f.distanceTo(p) <= 6;
        boolean taken = t.stage == 3;
        if (!waiting && !taken) return null;
        long gt = level.getGameTime();
        t.step = gt;                                             // talked to: the wait starts again
        String lower = text == null ? "" : text.toLowerCase(Locale.ROOT);
        if (topic == TalkTopic.OPEN) {
            if (t.said.isEmpty()) t.said = report(level, f, t, new Random(f.getRandom().nextLong()));
            if (t.stage <= 1) t.best = 1;                                // said now, in the talk screen: not again out loud
            if (t.stage == 0) {
                t.stage = 1;
                arrive(f, p);
                noted(level, f, t, playerWords(level, p, t));
            }
            return taken ? "Anything else you need from me?" : t.said + " Will you take it?";
        }
        if (topic != TalkTopic.SAY) return null;
        if (lower.contains("what did you see") || lower.contains("what you saw") || lower.contains("what they saw") || lower.contains("what happened")) {
            return account(level, f, t);
        }
        if (taken) return null;
        if (lower.contains("take the report") || lower.contains("take your report") || lower.contains("i'll take it") || lower.contains("take it from here")) {
            return take(level, v, f, p, t, gt);
        }
        if (lower.contains("watch house") || lower.contains("the desk")) {
            String said = ReportLines.pick(new Random(f.getRandom().nextLong()), ReportLines.TO_DESK_SENT);
            note(level, t, p.getName().getString() + " sent " + f.displayNameCap() + " on to the watch house.");
            if (!retarget(level, v, f, t, gt, p.getUUID())) Incidents.endTask(f);
            return said;
        }
        return null;
    }

    /** "I'll take the report": the case is the player's (if no other player has it), its statement on it, the board opened at it. */
    static String take(ServerLevel level, Villages.Village v, VillageFolkEntity f, ServerPlayer p, Incidents.Task t, long gt) {
        String name = p.getName().getString();
        Random r = new Random(f.getRandom().nextLong());
        String extra = "";
        if (t.mystery) {
            Mystery m = Detective.get(t.caseId);
            if (m == null) return "Never mind. It's been seen to.";
            if (m.status.current() && (m.investigator == null || !m.investigatorPlayer || p.getUUID().equals(m.investigator))
                    && PlayerSuspects.mayTake(m, p.getUUID())) {                 // [suspects] never a case with the player on its list
                boolean was = p.getUUID().equals(m.investigator);
                m.investigator = p.getUUID();
                m.investigatorName = name;
                m.investigatorPlayer = true;
                m.followers.add(p.getUUID());
                Detective.player(p.getUUID()).putInt("working", m.id);
                if (!was) Detective.note(m, p, name + " took the report from " + f.displayNameCap() + " and has the case. The watch steps back.", false);
                extra = " It's your case now.";
            } else {
                m.followers.add(p.getUUID());
                Detective.note(m, p, name + " took the report from " + f.displayNameCap() + "; the case stays with " + m.investigatorName + ".", false);
            }
            // Its statement on the case: what it saw (a witness's clue, found), or its words.
            boolean clue = false;
            for (Mystery.Clue c : m.clues) {
                if (f.getUUID().equals(c.holder) && c.kind.equals("witness") && !c.found) { Breadcrumbs.found(level, m, c, p); clue = true; }
            }
            Mystery.Sighting s = m.sighting(f.getUUID());
            if (s != null) s.told = true;
            if (!clue) Detective.note(m, p, "Statement from " + f.displayNameCap() + ": \"" + account(level, f, t) + "\"", false);
            Detective.changed();
            CrimeBoard.open(p, f.blockPosition(), m.id);
        } else {
            Crime.Case c = Crime.get(t.caseId);
            if (c == null) return "Never mind. It's been seen to.";
            c.helped(p);
            String st = Inquiry.answerPlayer(level, v, c, f, p);
            if (st == null) c.note(level.getDayTime() / 24000L, "Statement from " + f.displayNameCap() + ": \"" + account(level, f, t) + "\"");
            c.note(level.getDayTime() / 24000L, name + " took the report from " + f.displayNameCap() + ".");
            Crime.listeners(l -> l.helped(p, v.id(), c.id, "took a report"));
            Crime.changed();
            CrimeBoard.open(p, f.blockPosition(), c.id);                     // [crimefix] the board opens at this case (a card of its own)
        }
        t.stage = 3;
        t.step = gt;
        return ReportLines.pick(r, ReportLines.TAKEN) + extra;
    }

    /** The talk screen's flags (FolkTalk.talkContext): " reporting" while it waits on this player, " reported" once taken. */
    static String contextFlags(VillageFolkEntity f, ServerPlayer p) {
        Incidents.Task t = Incidents.task(f);
        if (t == null || t.kind != Incidents.Kind.REPORT || !p.getUUID().equals(t.player)) return "";
        if (t.stage == 1 || t.stage == 0 && f.distanceTo(p) <= 6) return " reporting";
        return t.stage == 3 ? " reported" : "";
    }

    /** Is this folk bringing a report to this player (the badge shown to it then answers it, never arrests it)? */
    static boolean reportingTo(VillageFolkEntity f, Player p) {
        Incidents.Task t = Incidents.task(f);
        return t != null && t.kind == Incidents.Kind.REPORT && p.getUUID().equals(t.player) && t.stage <= 3;
    }

    // ------------------------------------------------------------------ the books

    /**
     * [crimefix] A report made at the desk, written in the watch's casebook: its log has the line, and the book on the
     * lectern is written up again now so the page is there to read.
     */
    private static void casebook(ServerLevel level, Villages.Village v, VillageFolkEntity f, Incidents.Task t, @Nullable VillageFolkEntity desk) {
        String what;
        if (t.mystery) {
            Mystery m = Detective.get(t.caseId);
            what = m == null ? "a crime" : m.kind.word + " at " + m.place + " (case " + m.id + ")";
        } else {
            Crime.Case c = Crime.get(t.caseId);
            what = c == null ? "a crime" : c.kind.word + " at " + c.place + " (case " + c.id + ")";
        }
        Police.log(v.id(), level.getDayTime(), "report", f.displayNameCap() + " reported " + what + " at the desk", desk, 0);
        Ledger.Building b = WatchHouse.of(v.id());
        if (b == null) return;
        Police.town(v.id()).remove("casebookDay");
        WatchHouse.casebook(level, v, b);
    }

    /** "Bree walked up to Hob of the watch and reported it." */
    private static void noted(ServerLevel level, VillageFolkEntity f, Incidents.Task t, String who) {
        String when = t.queued >= 0 && level.getGameTime() - t.queued > 6000 ? " (the next morning)" : t.queued >= 0 ? " (once it had calmed down)" : "";
        note(level, t, f.displayNameCap() + " walked up to " + who + " and reported it" + when + ".");
    }

    private static void note(ServerLevel level, Incidents.Task t, String text) {
        if (t.mystery) {
            Mystery m = Detective.get(t.caseId);
            if (m != null) {
                Detective.note(m, null, text, true);
                Detective.changed();
            }
        } else {
            Crime.Case c = Crime.get(t.caseId);
            if (c != null) {
                c.note(level.getDayTime() / 24000L, text);
                Crime.changed();
            }
        }
    }

    /** Told the watch (a guard, the desk): a witness's account goes on the case as if the watch had asked. */
    private static void toldWatch(ServerLevel level, VillageFolkEntity f, Incidents.Task t) {
        if (!t.mystery) return;
        Mystery m = Detective.get(t.caseId);
        if (m == null) return;
        Mystery.Sighting s = m.sighting(f.getUUID());
        if (s != null) s.told = true;
        Casework.witnessTold(level, m, f);
        Detective.changed();
    }

    static String place(Incidents.Task t) {
        if (t.mystery) {
            Mystery m = Detective.get(t.caseId);
            return m == null ? "the square" : m.place;
        }
        Crime.Case c = Crime.get(t.caseId);
        return c == null ? "the square" : c.place;
    }

    @Nullable
    private static BlockPos where(int caseId, boolean mystery) {
        if (mystery) {
            Mystery m = Detective.get(caseId);
            return m == null ? null : m.where;
        }
        Crime.Case c = Crime.get(caseId);
        return c == null ? null : c.where;
    }

    private static boolean open(int caseId, boolean mystery) {
        if (mystery) {
            Mystery m = Detective.get(caseId);
            return m != null && m.status.current();
        }
        Crime.Case c = Crime.get(caseId);
        return c != null && c.stage.open();
    }

    private static boolean culprit(UUID who, int caseId, boolean mystery) {
        if (mystery) {
            Mystery m = Detective.get(caseId);
            return m == null || m.culprits.contains(who);
        }
        Crime.Case c = Crime.get(caseId);
        return c == null || who.equals(c.culprit);
    }

    // ------------------------------------------------------------------ kept with the watch's books: once each, and later

    private static boolean made(UUID village, UUID folk, int caseId) {
        String key = caseId + ":" + folk;
        for (Tag x : Police.town(village).getList("reportsMade", Tag.TAG_STRING)) if (x.getAsString().equals(key)) return true;
        return false;
    }

    private static void made(UUID village, UUID folk, int caseId, boolean yes) {
        CompoundTag town = Police.town(village);
        ListTag l = town.getList("reportsMade", Tag.TAG_STRING);
        l.add(StringTag.valueOf(caseId + ":" + folk));
        while (l.size() > 300) l.remove(0);
        town.put("reportsMade", l);
        Police.changed();
    }

    private static void later(UUID village, UUID folk, int caseId, boolean mystery, String role, long gt) {
        CompoundTag town = Police.town(village);
        ListTag l = town.getList("reportsLater", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag e = l.getCompound(i);
            if (e.getInt("case") == caseId && e.getString("folk").equals(folk.toString())) return;
        }
        CompoundTag e = new CompoundTag();
        e.putString("folk", folk.toString());
        e.putInt("case", caseId);
        e.putBoolean("mystery", mystery);
        e.putString("role", role);
        e.putLong("since", gt);
        l.add(e);
        while (l.size() > 40) l.remove(0);
        town.put("reportsLater", l);
        Police.changed();
    }

    private static void dropLater(UUID village, UUID folk, int caseId) {
        CompoundTag town = Police.town(village);
        if (!town.contains("reportsLater")) return;
        ListTag l = town.getList("reportsLater", Tag.TAG_COMPOUND);
        for (int i = l.size() - 1; i >= 0; i--) {
            CompoundTag e = l.getCompound(i);
            if (e.getInt("case") == caseId && e.getString("folk").equals(folk.toString())) l.remove(i);
        }
        town.put("reportsLater", l);
    }

    /** Every second (Incidents.tick): the folk who could not go when it happened go once they are up and calm. */
    static void round(ServerLevel level, Villages.Village v) {
        CompoundTag town = Police.town(v.id());
        if (!town.contains("reportsLater")) return;
        ListTag l = town.getList("reportsLater", Tag.TAG_COMPOUND);
        if (l.isEmpty()) return;
        long gt = level.getGameTime();
        boolean changed = false;
        for (int i = l.size() - 1; i >= 0; i--) {
            CompoundTag e = l.getCompound(i);
            UUID folk = PlayerLaw.uuid(e.getString("folk"));
            int caseId = e.getInt("case");
            boolean mystery = e.getBoolean("mystery");
            long since = e.getLong("since");
            if (folk == null || !open(caseId, mystery) || gt - since > 24000L * 2 || gt < since) {
                l.remove(i);
                changed = true;
                continue;
            }
            VillageFolkEntity f = Civics.find(level, folk);
            if (f == null || !f.isAlive()) continue;
            if (f.isSleeping() || Panic.panicking(f) || Incidents.task(f) != null || f.isHired() || WatchHouse.custodyOf(folk) != null || f.trip() != null) continue;
            l.remove(i);
            changed = true;
            begin(level, v, f, caseId, mystery, e.getString("role"), false);
            Incidents.Task t = Incidents.task(f);
            if (t != null && t.kind == Incidents.Kind.REPORT) t.queued = since;
        }
        if (changed) {
            town.put("reportsLater", l);
            Police.changed();
        }
    }

    // ------------------------------------------------------------------ the operators' staging (for the camera)

    /**
     * {@code /village crime mystery report <kind> [player|guard|desk]}: a crime of that kind done now among the folk near
     * the operator (as {@code mystery <kind> now}), and its victim, witness or finder walks up to the nearest player (the
     * operator, sworn or not), the nearest guard, or the watch house desk to report it. Merged into the mystery command.
     */
    public static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> stageCommand() {
        com.mojang.brigadier.suggestion.SuggestionProvider<net.minecraft.commands.CommandSourceStack> kinds = (ctx, b) -> {
            for (Mystery.Kind k : Mystery.Kind.values()) b.suggest(k.name().toLowerCase(Locale.ROOT));
            return b.buildFuture();
        };
        com.mojang.brigadier.suggestion.SuggestionProvider<net.minecraft.commands.CommandSourceStack> tos = (ctx, b) -> {
            for (String s : new String[]{"player", "guard", "desk"}) b.suggest(s);
            return b.buildFuture();
        };
        var kind = net.minecraft.commands.Commands.argument("kind", com.mojang.brigadier.arguments.StringArgumentType.word()).suggests(kinds)
            .executes(ctx -> stage(ctx, "player"))
            .then(net.minecraft.commands.Commands.argument("to", com.mojang.brigadier.arguments.StringArgumentType.word()).suggests(tos)
                .executes(ctx -> stage(ctx, com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "to"))));
        return net.minecraft.commands.Commands.literal("mystery").requires(src -> src.hasPermission(2))
            .then(net.minecraft.commands.Commands.literal("report").then(kind));
    }

    private static int stage(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> ctx, String to) {
        var src = ctx.getSource();
        ServerLevel level = src.getLevel();
        BlockPos at = BlockPos.containing(src.getPosition());
        Villages.Village v = Villages.nearest(level, at, 128);
        if (v == null) { src.sendFailure(Component.literal("No town near here.")); return 0; }
        Mystery.Kind kind;
        try { kind = Mystery.Kind.valueOf(com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "kind").toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException e) { src.sendFailure(Component.literal("No such crime.")); return 0; }
        String target = to.toLowerCase(Locale.ROOT);
        if (!target.equals("player") && !target.equals("guard") && !target.equals("desk")) { src.sendFailure(Component.literal("To player, guard or desk.")); return 0; }
        String said = stageNow(level, v, at, kind, target);
        if (said.startsWith("!")) { src.sendFailure(Component.literal(said.substring(1))); return 0; }
        src.sendSuccess(() -> Component.literal(said), false);
        return 1;
    }

    /** The staging itself (the command's, and the tests'): the line it answers, "!" first on a failure. */
    public static String stageNow(ServerLevel level, Villages.Village v, BlockPos at, Mystery.Kind kind, String to) {
        long day = level.getDayTime() / 24000L;
        VillageFolkEntity culprit = null, victim = null;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || f.blockPosition().distSqr(at) > 64 * 64 || !Mischief.eligible(f, day)) continue;
            if (f.stationTask() == AssistantEntity.StationTask.GUARD) continue;
            if (culprit == null || Mischief.honesty(f) < Mischief.honesty(culprit)) culprit = f;
        }
        if (culprit == null) return "!Nobody near enough could be tempted.";
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (!(a instanceof VillageFolkEntity f) || f == culprit || f.isBaby() || !f.isAlive() || f.isSleeping()) continue;
            if (f.stationTask() == AssistantEntity.StationTask.GUARD || f.blockPosition().distSqr(at) > 64 * 64) continue;
            if (victim == null || f.blockPosition().distSqr(at) < victim.blockPosition().distSqr(at)) victim = f;
        }
        boolean wantsVictim = kind != Mystery.Kind.SHOPLIFTING && kind != Mystery.Kind.VANDALISM;
        if (wantsVictim && victim == null) return "!Nobody near enough to be the victim.";
        if (wantsVictim && victim.purse() < 4) victim.earn(6);                // something in the purse to lift, for the camera
        forceTo = to;
        Mystery m = Misdeeds.commitNow(level, culprit, kind, wantsVictim ? victim : null, null);
        if (m == null) { forceTo = ""; return "!It couldn't be done here."; }
        if (!m.reported) Casework.report(level, v, m, kind == Mystery.Kind.MURDER ? "a passer-by" : m.victimName.isEmpty() ? "the stallholder" : m.victimName);
        // Whoever reports goes now, panic or no (for the camera); and forceTo is spent.
        VillageFolkEntity who = null;
        for (AssistantEntity a : Villages.folkOf(v.id())) {
            if (a instanceof VillageFolkEntity f) {
                Incidents.Task t = Incidents.task(f);
                if (t != null && t.kind == Incidents.Kind.REPORT && t.caseId == m.id) who = f;
            }
        }
        if (who == null) {
            CompoundTag town = Police.town(v.id());
            ListTag l = town.getList("reportsLater", Tag.TAG_COMPOUND);
            for (int i = l.size() - 1; i >= 0; i--) {
                CompoundTag e = l.getCompound(i);
                if (e.getInt("case") != m.id) continue;
                VillageFolkEntity f = Civics.find(level, PlayerLaw.uuid(e.getString("folk")));
                if (f == null || f.isSleeping()) continue;
                l.remove(i);
                town.put("reportsLater", l);
                forceTo = to;
                begin(level, v, f, m.id, true, e.getString("role"), true);
                if (Incidents.task(f) != null) who = f;
                break;
            }
        }
        forceTo = "";
        return "REPORT case " + m.id + ": " + m.title() + " by " + m.culpritName() + "; "
            + (who == null ? "nobody could walk to report it (it is on the books)." : who.displayNameCap() + " is on the way to "
            + targetWords(level, Incidents.task(who)) + ".");
    }

    private static String targetWords(ServerLevel level, @Nullable Incidents.Task t) {
        if (t == null) return "the watch";
        return switch (t.target) {
            case "player" -> {
                ServerPlayer p = Incidents.serverPlayer(level, t.player);
                yield p == null ? "a player" : p.getName().getString();
            }
            case "guard", "parent" -> {
                VillageFolkEntity g = Civics.find(level, t.other);
                yield g == null ? "the watch" : g.displayNameCap();
            }
            default -> "the watch house desk";
        };
    }

    // ------------------------------------------------------------------ for the tests

    /** "player:Name", "guard:Name", "desk", "parent:Name", or "" with no report under way; then ":stage". */
    public static String targetForTests(VillageFolkEntity f) {
        Incidents.Task t = Incidents.task(f);
        if (t == null || t.kind != Incidents.Kind.REPORT || !(f.level() instanceof ServerLevel level)) return "";
        return t.target + ":" + targetWords(level, t) + ":" + t.stage;
    }

    public static boolean reportingForTests(VillageFolkEntity f) {
        Incidents.Task t = Incidents.task(f);
        return t != null && t.kind == Incidents.Kind.REPORT;
    }

    public static void mysteryReportForTests(ServerLevel level, Mystery m, String by) {
        Villages.Village v = Villages.get(m.village);
        if (v != null) Casework.report(level, v, m, by);
    }

    public static String talkForTests(VillageFolkEntity f, ServerPlayer p, String text) {
        return talk(f, p, text == null ? TalkTopic.OPEN : TalkTopic.SAY, text == null ? "" : text);
    }

    public static String contextForTests(VillageFolkEntity f, ServerPlayer p) {
        return contextFlags(f, p);
    }

    public static int laterForTests(UUID village) {
        return Police.town(village).getList("reportsLater", Tag.TAG_COMPOUND).size();
    }

    public static void roundForTests(ServerLevel level, UUID village) {
        Villages.Village v = Villages.get(village);
        if (v != null) round(level, v);
    }

    /** This folk sets off to report this case now (as Casework or Crime would have it), whoever it is: the culprit is refused. */
    public static void beginForTests(VillageFolkEntity f, int caseId, boolean mystery, String role) {
        if (!(f.level() instanceof ServerLevel level) || f.ownerId() == null) return;
        Villages.Village v = Villages.get(f.ownerId());
        if (v != null) begin(level, v, f, caseId, mystery, role, false);
    }

    /** The case's notes, a detective case's or a petty one's. */
    public static java.util.List<String> notesForTests(int caseId, boolean mystery) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (mystery) {
            Mystery m = Detective.get(caseId);
            if (m != null) for (Mystery.Note n : m.notes) out.add(n.text);
        } else {
            Crime.Case c = Crime.get(caseId);
            if (c != null) out.addAll(c.notes);
        }
        return out;
    }

    public static void forceForTests(String to) {
        forceTo = to == null ? "" : to;
    }
}
