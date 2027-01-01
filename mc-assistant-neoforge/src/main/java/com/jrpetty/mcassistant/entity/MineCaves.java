package com.jrpetty.mcassistant.entity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

/**
 * [caves437] The caves the town's miners break into, and the cave team's way down to them.
 *
 * <p>A drift that meets a cave turns away from it, and nobody was told: a city's team went out over the land every other day for a month
 * looking for a hole in the ground, and came home with some wheat, while twenty of its mine's tunnels stood open onto caves nobody had
 * set foot in. Now a drift's end that opens on a cave of any size goes on the team's report, and the team goes to it as the miners go to
 * work: over the land to the pithead, down the stair of the main shaft and along the drift. From the cave on it is a cave like any
 * other: mapped, its veins listed and dug, and home by the marks the leader made on the way in.
 */
final class MineCaves {

    /** The least open blocks round the hole (CaveDwellers.measure) that make a cave of it, and not a pocket or a crossing of tunnels. */
    static final int OPEN = 110;
    /** So many put on the report in one look, at most. */
    static final int A_LOOK = 6;
    /** Two spots nearer than this are the one cave. */
    static final int SAME = 24;
    /** By the pithead: near enough to be there. */
    private static final double THERE = 7;
    /** How long the first of them there wait for the last. */
    private static final long LATE = 1200L;

    private static final Map<UUID, Long> LOOKED = new ConcurrentHashMap<>();

    private MineCaves() {}

    static void resetForTests() { LOOKED.clear(); }

    /** Once a day, with the mine's land loaded: the ends of its drifts looked at, and any cave they open on told to the team. How many. */
    static int look(ServerLevel level, Villages.Village v) {
        long day = level.getDayTime() / 24000L;
        Long last = LOOKED.get(v.id());
        if (last != null && last == day) return 0;
        MineWorks.Works w = MineWorks.works(level, v.id());
        if (w == null) return 0;
        List<MineWorks.Lvl> plan = MineWorks.plan(level, w);
        List<CaveDwellers.Find> known = CaveDwellers.report(v.id());
        Set<Long> dug = null;
        int seen = 0, far = 0, added = 0;
        List<BlockPos> ends = new ArrayList<>(CaveCrossing.met(v.id()));       // [cross438] the caves drifts have gone out over, and those they ended at
        for (MineWorks.Drift d : w.drifts) {
            BlockPos e = end(plan, d);
            if (e != null) ends.add(e);
        }
        for (BlockPos end : ends) {
            if (!Arrived.round(level, end, 4)) { far++; continue; }              // [wait461] (the cells beside it, and lava by those)
            seen++;
            if (dug == null) dug = tunnels(plan, w, null);
            BlockPos in = opening(level, end, dug);
            if (in == null || known(known, in)) continue;
            int[] size = CaveDwellers.measure(level, in);
            if (size[0] < OPEN) continue;
            CaveDwellers.Find f = new CaveDwellers.Find(CaveDwellers.Kind.CAVE, "a cave off the mine", in, day, "the miners", CaveDwellers.depth(level, in), size[0]);
            CaveDwellers.record(v.id(), f);
            known.add(f);
            if (++added >= A_LOOK) break;
        }
        if (seen > 0 && seen >= far) LOOKED.put(v.id(), day);
        if (added > 0) {
            Villages.tell(v.id(), day, added == 1 ? "the miners broke into a cave down the mine, and told the cave team"
                : "the miners have broken into " + CaveTrips.numberWord(added) + " caves down the mine, and told the cave team");
            CaveDwellers.LOG.info("[MCA-CAVES] {}: {} cave(s) off the mine put on the report ({} drifts end at one, {} out of sight)",
                Villages.name(v.id()), added, seen, far);
        }
        return added;
    }

    /** Where a drift that ended at a cave ends (its last cell); null for any other. */
    @javax.annotation.Nullable
    private static BlockPos end(List<MineWorks.Lvl> plan, MineWorks.Drift d) {
        if (d.closed != 'c' || d.path.length() == 0) return null;
        MineWorks.Lvl l = MineWorks.lvl(plan, d.level);
        return l == null ? null : d.cell(d.path.length() - 1, l.y());
    }

    private static boolean known(List<CaveDwellers.Find> all, BlockPos at) {
        for (CaveDwellers.Find x : all) {
            if (x.kind() != CaveDwellers.Kind.CAVE && x.kind() != CaveDwellers.Kind.RAVINE) continue;
            if (x.at().distSqr(at) <= (double) SAME * SAME || CaveDwellers.key(x.at()) == CaveDwellers.key(at)) return true;
        }
        return false;
    }

    /** Somewhere to stand in the cave beside a drift's end (a floor no more than three blocks down, no lava by it), or null. */
    @javax.annotation.Nullable
    private static BlockPos opening(ServerLevel level, BlockPos end, Set<Long> dug) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos q = end.relative(d);
            if (dug.contains(q.asLong()) || !level.getBlockState(q).isAir() || !level.getBlockState(q.above()).isAir()) continue;
            for (int k = 0; k <= 3 && level.getBlockState(q).isAir(); k++, q = q.below()) {
                if (!CaveDwellers.standable(level, q)) continue;
                if (!CaveDwellers.lavaNear(level, q, 2)) return q.immutable();
                break;
            }
        }
        return null;
    }

    /** The cells of the works' tunnels (those within a cave's reach of this spot, or all of them): no part of any cave. */
    private static Set<Long> tunnels(List<MineWorks.Lvl> plan, MineWorks.Works w, @javax.annotation.Nullable BlockPos near) {
        Set<Long> out = new HashSet<>();
        for (MineWorks.Drift d : w.drifts) {
            MineWorks.Lvl l = MineWorks.lvl(plan, d.level);
            if (l == null || near != null && Math.abs(l.y() - near.getY()) > CaveDwellers.DEEPEST) continue;
            List<BlockPos> cells = d.cells(l.y());
            for (BlockPos c : cells) out.add(c.asLong());
            for (int[] b : d.branches) {
                if (b[0] >= cells.size()) continue;
                Direction along = MineWorks.dirOf(d.path.charAt(b[0]));
                Direction side = b[1] > 0 ? along.getClockWise() : along.getCounterClockWise();
                for (int j = 1; j <= b[2]; j++) out.add(cells.get(b[0]).relative(side, j).asLong());
            }
        }
        return out;
    }

    /**
     * The way down to a cave off the mine, from the pithead to the cave's floor; null for a cave the mine does not lead to. ([cross438] By
     * whichever cell of a drift is nearest it: a drift that ended there may have gone on over it since.)
     */
    @javax.annotation.Nullable
    static List<BlockPos> way(ServerLevel level, UUID village, BlockPos cave) {
        MineWorks.Works w = MineWorks.works(level, village);
        if (w == null) return null;
        List<MineWorks.Lvl> plan = MineWorks.plan(level, w);
        MineWorks.Drift by = null;
        MineWorks.Lvl on = null;
        int at = 0;
        double best = 20.5;
        for (MineWorks.Drift d : w.drifts) {
            MineWorks.Lvl l = MineWorks.lvl(plan, d.level);
            if (l == null || Math.abs(l.y() - cave.getY()) > 4) continue;
            List<BlockPos> cells = d.cells(l.y());
            for (int i = 0; i < cells.size(); i++) {
                double far = cells.get(i).distSqr(cave);
                if (far >= best) continue;
                best = far;
                by = d;
                on = l;
                at = i;
            }
        }
        if (by == null) return null;
        List<BlockPos> out = new ArrayList<>(MineWorks.driftUp(w, on, by, at));
        Collections.reverse(out);
        out.add(cave);
        return out;
    }

    /** The party's way to the cave it is making for, found out once for each cave: down the mine, or (null) over the land as before. */
    static void find(ServerLevel level, VillageFolkEntity lead, CaveDwellers.Party p) {
        if (p.cave == null || p.cave.equals(p.downFor)) return;
        p.downFor = p.cave;
        p.downAt = p.downStuck = 0;
        p.down = way(level, p.village, p.cave);
        p.tunnels = null;
        if (p.down == null) return;
        p.down = MineWorks.route(level, lead, p.down);
        p.byMine = true;
        MineWorks.Works w = MineWorks.works(level, p.village);
        if (w != null) p.tunnels = tunnels(MineWorks.plan(level, w), w, p.cave);
        // [landing460] And the landings of the shaft and the room either side of the way down: dug by hand, and no cave. (A leader went back to
        // the stair's foot to see what there was of it.)
        if (p.tunnels != null) for (BlockPos c : p.down) {
            if (c.distSqr(p.cave) <= 6 * 6) continue;
            for (BlockPos q : BlockPos.betweenClosed(c.offset(-2, -1, -2), c.offset(2, 1, 2))) p.tunnels.add(q.asLong());
        }
        CaveDwellers.LOG.info("[MCA-CAVES] the team of {} makes for the cave at {} by the mine: {} marks down from {}", Villages.name(p.village),
            p.cave.toShortString(), p.down.size(), p.down.get(0).toShortString());
    }

    /** On the way down from the pithead, all of them having come to it. */
    static boolean onTheWay(CaveDwellers.Party p) { return p.down != null && p.gathered; }

    /**
     * Out to the pithead, each of them by its own feet and the miners' road, as the miners go to work of a morning, and nobody down till
     * the rest are there. (They went in file, the leader standing still for whoever fell behind: a team of four had made a hundred and
     * thirty blocks of the three hundred by the time it was due to turn for home.) True while this one is on its way there or waiting.
     */
    static boolean toThePithead(ServerLevel level, VillageFolkEntity f, Scouts.Expedition e, CaveDwellers.Party p, boolean leading) {
        if (p.phase != CaveDwellers.Party.Phase.OUT || p.homeward) return false;
        if (leading) find(level, f, p);
        if (p.down == null || p.gathered) return false;
        BlockPos head = p.down.get(0);
        long now = level.getGameTime();
        if (f.blockPosition().distSqr(head) <= THERE * THERE) {
            f.getNavigation().stop();
            if (p.headTick < 0) p.headTick = now;
            if (leading) {
                VillageFolkEntity late = null;
                for (VillageFolkEntity m : CaveDwellers.members(level, p)) if (m.blockPosition().distSqr(head) > (THERE + 4) * (THERE + 4)) late = m;
                if (late == null || now - p.headTick > LATE) {
                    p.gathered = true;
                    e.gainedTick = f.tickCount;
                    e.walkTick = -1000;
                    p.trail.add(f.blockPosition().immutable());
                    FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), "That's everybody. Down we go.", "All here? Mind the stair.", "Torches up. After me.",
                        "Miners say it opens off the end of the drift. Let's see it.", "Down, then along, then quiet.", "Right. Keep to the wall side."));
                    return false;
                }
                f.hobbyNow = "waiting at the pithead for " + late.displayNameCap();
                return true;
            }
            f.hobbyNow = "at the pithead with the cave dwellers, waiting to go down";
            return true;
        }
        if (leading && f.tickCount - e.startedTick > 4500) {
            CaveDwellers.turnBack(level, f, p, "the way to the mine was blocked");
            return true;
        }
        stride(f, e, head);
        f.hobbyNow = "walking out to the mine with the cave dwellers";
        return true;
    }

    /** Up out of the mine: home the same way, each by its own feet, to the lodge or the square. True while this one is on its way. */
    static boolean homeFromThePithead(ServerLevel level, VillageFolkEntity f, Scouts.Expedition e, CaveDwellers.Party p, boolean leading) {
        if (!p.homeward || !p.byMine || p.phase == CaveDwellers.Party.Phase.STORE || p.phase == CaveDwellers.Party.Phase.CAMP) return false;
        if (!p.up) {
            for (VillageFolkEntity m : CaveDwellers.members(level, p)) if (MineStairs.underground(level, m.blockPosition())) return false;
            p.up = true;
            p.crumb = -1;
        }
        BlockPos lodge = Lodge.door(p.village);
        BlockPos home = lodge != null && Scouts.flat(lodge, e.home) <= 96 * 96 ? lodge : e.home;
        if (Scouts.flat(f.blockPosition(), home) <= 12 * 12) {
            if (leading) return false;                                   // (home: its own way in and the haul put by, as ever)
            f.getNavigation().stop();
            f.hobbyNow = "home from the caves, waiting for the others";
            return true;
        }
        stride(f, e, home);
        f.hobbyNow = "on the way home from the mine with the cave dwellers";
        return true;
    }

    /** A stretch of a long walk; one that has got no nearer in half a minute is set down by the end of it, where nobody sees. */
    private static void stride(VillageFolkEntity f, Scouts.Expedition e, BlockPos to) {
        double flat = Scouts.flat(f.blockPosition(), to);
        if (!to.equals(e.waypoint)) {
            e.waypoint = to.immutable();
            e.best = Double.MAX_VALUE;
            e.walkTick = -1000;
            e.gainedTick = f.tickCount;
        }
        if (flat < e.best - 4.0) {
            e.best = flat;
            e.gainedTick = f.tickCount;
        } else if (f.tickCount - e.gainedTick > 600) {
            e.gainedTick = f.tickCount;
            if (f.putBeside(to, "the cave team: no headway to the mine or home, put beside")) return;
        }
        if (f.getNavigation().isDone() || f.tickCount - e.walkTick > 200) {
            f.walkTo(to, 1.0D);
            e.walkTick = f.tickCount;
        }
    }

    /** Down the stair and along the drift a few marks at a time, the others behind; in at the end of it. True while it goes. */
    static boolean walkDown(ServerLevel level, VillageFolkEntity f, Scouts.Expedition e, CaveDwellers.Party p) {
        List<BlockPos> way = p.down;
        BlockPos feet = f.blockPosition();
        for (int i = Math.min(way.size() - 1, p.downAt + 6); i >= p.downAt; i--) {
            if (feet.distSqr(way.get(i)) > 2.5 * 2.5) continue;
            p.downAt = i + 1;
            p.downStuck = 0;
            e.gainedTick = f.tickCount;
            e.walkTick = -1000;
            break;
        }
        if (p.downAt >= way.size()) {
            p.down = null;
            CaveDwellers.enter(level, f, e, p);
            return true;
        }
        if (f.tickCount - e.gainedTick > 200) {
            e.gainedTick = f.tickCount;
            e.walkTick = -1000;
            if (++p.downStuck > 5) {
                CaveDwellers.LOG.info("[MCA-CAVES] {} could not get on down the mine from {} (mark {} of {}, {})", f.displayNameCap(), feet.toShortString(),
                    p.downAt, way.size(), way.get(p.downAt).toShortString());
                CaveDwellers.turnBack(level, f, p, "the way down the mine was shut");
                return true;
            }
            if (p.downAt < way.size() - 1) p.downAt++;                 // the next mark along
        }
        if (f.getNavigation().isDone() || f.tickCount - e.walkTick > 40) {
            BlockPos to = way.get(Math.min(way.size() - 1, p.downAt + 3));
            if (!f.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1.0D)) {
                BlockPos next = way.get(p.downAt);
                f.getNavigation().moveTo(next.getX() + 0.5, next.getY(), next.getZ() + 0.5, 1.0D);
            }
            e.walkTick = f.tickCount;
        }
        f.hobbyNow = "leading the cave dwellers down the mine, to a cave the miners broke into";
        return true;
    }
}
