package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.block.ClueBlock;
import com.jrpetty.mcassistant.block.CrimeTapeBlock;
import com.jrpetty.mcassistant.block.EvidenceMarkerBlock;
import com.jrpetty.mcassistant.item.DetectiveItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * [crimescene] The scene of a crime as it looks: what the deed left besides its clues, the watch's cordon, the scene as it
 * lives on, and the scene put back as it was.
 * <ul>
 * <li><b>Dressed by the deed.</b> A break-in forces the house's door (it stands open, the lock's splinters inside it) and
 *     leaves the chest or barrel open with things spilt in front of it; a stall robbed has its goods knocked about; a
 *     struggle (an assault, a killing) scuffs the ground and knocks the victim's basket out of its hands; a window or a
 *     lamp smashed leaves glass on the ground under it. A purse lifted or a forged demand leaves nothing to see.</li>
 * <li><b>The cordon.</b> Out of doors: tape round the spot on whatever ground there is (slope, steps, never over water,
 *     never in a wall), a lantern on each corner post so it reads by night; indoors: tape across the way in, outside the
 *     door, and not through the rooms and walls. A numbered marker by each trace, the clues first.</li>
 * <li><b>Living.</b> Before the tape is up folk walk through it and smear the prints (never the last of a trail: the clue
 *     can always still be found); the rain and the days thin a trail out of doors the same way; once it is taped they
 *     keep out (the tape is in their way), all but the watch on the case.</li>
 * <li><b>Put back.</b> Every cell the crime and the scene changed is written down first (what stood there, what was put
 *     there), with the case, so it survives a restart; when the scene is cleaned up each is put back as it was, unless
 *     somebody has since put something else there. Nothing a player built is ever taken: the tape, the markers, the
 *     lanterns and the traces go only into open air (or over a tuft of grass, which comes back).</li>
 * </ul>
 */
final class Scene {

    private Scene() {}

    /** A scene the case has not closed is let go after this many days anyway (the tape down, everything put back). */
    static final int RELEASE_DAYS = 5;

    // ------------------------------------------------------------------ the book of what was changed

    /** Set a block for the crime or its scene, writing down first what stood there (once: the first is the original). */
    static void set(ServerLevel level, Mystery m, BlockPos p, BlockState st, int flags) {
        // A path or a tilled field under it turns to dirt under anything solid: written down first, to come back after.
        // It is set without telling the path (a path under anything solid turns to dirt); written down all the same.
        BlockState under = level.getBlockState(p.below());
        if (soft(under)) {
            if (!m.was.containsKey(p.below().asLong())) note(m, p.below(), under, Blocks.DIRT.defaultBlockState());
            flags |= 16;
        }
        note(m, p, level.getBlockState(p), st);
        level.setBlock(p, st, flags);
    }

    /** A path or a tilled field: it turns to dirt under anything solid set on it with the usual neighbour updates. */
    static boolean soft(BlockState s) {
        return s.getBlock() instanceof net.minecraft.world.level.block.DirtPathBlock || s.getBlock() instanceof net.minecraft.world.level.block.FarmBlock;
    }

    /** Write a change down without making it (the deed makes it its own way: a window smashed, a door forced). */
    static void note(Mystery m, BlockPos p, BlockState before, BlockState put) {
        long k = p.asLong();
        String old = m.was.get(k);
        String first = old != null ? old.substring(0, old.indexOf('|')) : write(before);
        m.was.put(k, first + "|" + write(put));
        Detective.changed();
    }

    static String write(BlockState s) {
        return NbtUtils.writeBlockState(s).toString().replace('|', '/');
    }

    @Nullable
    static BlockState read(ServerLevel level, String s) {
        try {
            return NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), TagParser.parseTag(s));
        } catch (Exception e) {
            return null;
        }
    }

    /** May a trace (or the tape) go here: open air, or a tuft of grass, a flower or a little snow that can come back. */
    static boolean open(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.isAir()) return true;
        return s.canBeReplaced() && s.getFluidState().isEmpty() && !(s.getBlock() instanceof DoublePlantBlock) && !s.hasBlockEntity()
            && !(s.getBlock() instanceof ClueBlock);
    }

    /** Out under the sky (by the heightmap, which knows a roof the moment it is up; leaves are no roof to the rain either). */
    static boolean open(ServerLevel level, BlockPos p, boolean sky) {
        return level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()) <= p.getY() + 1;
    }

    /** One cell put back as it was (a trace taken up, smeared, washed out): if what is there is still what was put there. */
    static void unset(ServerLevel level, Mystery m, BlockPos p) {
        String e = m.was.remove(p.asLong());
        if (e == null) {
            if (level.getBlockState(p).getBlock() instanceof ClueBlock) level.removeBlock(p, false);
            return;
        }
        putBack(level, p, e);
        Detective.changed();
    }

    private static void putBack(ServerLevel level, BlockPos p, String e) {
        int bar = e.indexOf('|');
        BlockState before = read(level, e.substring(0, bar)), put = read(level, e.substring(bar + 1));
        if (before == null || put == null || !Arrived.at(level, p)) return;
        BlockState now = level.getBlockState(p);
        boolean ours = now.getBlock() == put.getBlock();
        boolean gone = now.isAir() && (put.isAir() || before.canBeReplaced() || before.isAir());
        if (!ours && !gone) return;                                 // somebody has put something else there since: theirs
        if (now.equals(before)) return;
        if (before.getBlock() instanceof DoorBlock && now.getBlock() instanceof DoorBlock d && before.hasProperty(DoorBlock.OPEN)) {
            d.setOpen(null, level, now, p, before.getValue(DoorBlock.OPEN));
            return;
        }
        level.setBlock(p, before, 3);
    }

    /** Everything put back, the last change first (a lantern before the post it stands on). */
    static void clean(ServerLevel level, Mystery m) {
        List<Map.Entry<Long, String>> all = new ArrayList<>(m.was.entrySet());
        for (int i = all.size() - 1; i >= 0; i--) putBack(level, BlockPos.of(all.get(i).getKey()), all.get(i).getValue());
        m.was.clear();
        m.opened = null;
        Detective.changed();
    }

    // ------------------------------------------------------------------ dressed by the deed

    /** Before the clues are laid: a break-in's door forced, the box left open (the lock's clue then lies at the door). */
    static void before(ServerLevel level, Mystery m) {
        if (m.kind == Mystery.Kind.BURGLARY) {
            BlockPos door = doorNear(level, m.where, 9);
            if (door != null) force(level, m, door);
        }
        if (m.kind == Mystery.Kind.BURGLARY || m.kind == Mystery.Kind.SHOPLIFTING) openBox(level, m, m.where);
    }

    /** After: the marks of what happened, round the spot. */
    static void after(ServerLevel level, Mystery m) {
        Random r = new Random(m.id * 7919L + m.where.asLong());
        switch (m.kind) {
            case MURDER, ASSAULT -> {
                int n = 0;
                for (int i = 0; i < 12 && n < (m.kind == Mystery.Kind.MURDER ? 3 : 2); i++) {
                    BlockPos p = m.where.offset(r.nextInt(5) - 2, 1, r.nextInt(5) - 2);
                    if (p.distSqr(m.where) < 1) continue;
                    if (Breadcrumbs.trace(level, m, p, ClueBlock.Trace.SCUFF, Direction.from2DDataValue(r.nextInt(4)), 0)) n++;
                }
                for (int i = 0; i < 8; i++) {
                    BlockPos p = m.where.offset(r.nextInt(3) - 1, 1, r.nextInt(3) - 1);
                    if (!p.equals(m.where) && Breadcrumbs.trace(level, m, p, ClueBlock.Trace.SPILL, Direction.from2DDataValue(r.nextInt(4)), 0)) break;
                }
            }
            case BURGLARY, SHOPLIFTING -> {
                BlockPos front = frontOf(level, m.where);
                if (front != null) Breadcrumbs.trace(level, m, front.above(), ClueBlock.Trace.SPILL, Direction.from2DDataValue(r.nextInt(4)), 0);
                if (m.forced != null) {
                    BlockPos in = inside(level, m.forced, m.where);
                    if (in != null) Breadcrumbs.trace(level, m, in.relative(Direction.Plane.HORIZONTAL.getRandomDirection(
                        net.minecraft.util.RandomSource.create(m.id))).above(), ClueBlock.Trace.SCUFF, Direction.NORTH, 0);
                }
            }
            case VANDALISM -> {
                if (m.brokeAt == null) return;
                int n = 0;
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    if (n >= 2) break;
                    BlockPos side = m.brokeAt.relative(d);
                    if (!level.getBlockState(side).isAir()) continue;
                    if (Breadcrumbs.trace(level, m, side, ClueBlock.Trace.SHARDS, d, 0)) n++;
                }
                if (n == 0) Breadcrumbs.trace(level, m, m.brokeAt, ClueBlock.Trace.SHARDS, Direction.NORTH, 0);
            }
            default -> { }
        }
    }

    /** The door of the house this box is in (its lower half), the nearest within reach that a way in goes through. */
    @Nullable
    static BlockPos doorNear(ServerLevel level, BlockPos at, int r) {
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -3, -r), at.offset(r, 3, r))) {
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof DoorBlock) || s.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) continue;
            double d = p.distSqr(at);
            if (d < bd) { bd = d; best = p.immutable(); }
        }
        return best;
    }

    /** Forced: the door stands open, written down so it is shut again after. */
    static void force(ServerLevel level, Mystery m, BlockPos door) {
        BlockState s = level.getBlockState(door);
        if (!(s.getBlock() instanceof DoorBlock d)) return;
        m.forced = door.immutable();
        if (s.getValue(DoorBlock.OPEN)) return;
        note(m, door, s, s.setValue(DoorBlock.OPEN, true));
        d.setOpen(null, level, s, door, true);
        level.playSound(null, door, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 0.5F, 0.8F);
    }

    /** A barrel left open; a chest's lid kept up while the scene stands (Scene.tick). */
    static void openBox(ServerLevel level, Mystery m, BlockPos box) {
        BlockState s = level.getBlockState(box);
        if (s.getBlock() instanceof BarrelBlock && !s.getValue(BarrelBlock.OPEN)) set(level, m, box, s.setValue(BarrelBlock.OPEN, true), 3);
        else if (s.getBlock() instanceof ChestBlock) m.opened = box.immutable();
    }

    /** The open ground in front of a box (the side with room to stand), or null. */
    @Nullable
    static BlockPos frontOf(ServerLevel level, BlockPos box) {
        BlockState s = level.getBlockState(box);
        List<Direction> ways = new ArrayList<>();
        if (s.hasProperty(ChestBlock.FACING)) ways.add(s.getValue(ChestBlock.FACING));
        for (Direction d : Direction.Plane.HORIZONTAL) if (!ways.contains(d)) ways.add(d);
        for (Direction d : ways) {
            BlockPos q = box.relative(d);
            if (open(level, q) && ClueBlock.firm(level, q.below())) return q.below().immutable();
        }
        return null;
    }

    /** The cell inside a door: of the two cells across its threshold, the one nearer the scene (in the house). */
    @Nullable
    static BlockPos inside(ServerLevel level, BlockPos door, BlockPos scene) {
        BlockState s = level.getBlockState(door);
        Direction f = s.hasProperty(DoorBlock.FACING) ? s.getValue(DoorBlock.FACING) : Direction.NORTH;
        BlockPos a = door.relative(f), b = door.relative(f.getOpposite());
        BlockPos in = a.distSqr(scene) <= b.distSqr(scene) ? a : b;
        return level.getBlockState(in).getCollisionShape(level, in).isEmpty() ? in.immutable() : null;
    }

    /** The cell outside a door (the other side from the scene). */
    @Nullable
    static Direction outward(ServerLevel level, BlockPos door, BlockPos scene) {
        BlockState s = level.getBlockState(door);
        Direction f = s.hasProperty(DoorBlock.FACING) ? s.getValue(DoorBlock.FACING) : Direction.NORTH;
        return door.relative(f).distSqr(scene) > door.relative(f.getOpposite()).distSqr(scene) ? f : f.getOpposite();
    }

    // ------------------------------------------------------------------ the cordon

    /** Under a roof (a tree's leaves are no roof): a scene indoors is taped across its way in, not through its rooms. */
    static boolean indoors(ServerLevel level, BlockPos at) {
        return level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) > at.getY() + 1;
    }

    /** The tape (out of doors round the spot, indoors across the way in), its corner lanterns, and a marker by each trace. */
    static void cordon(ServerLevel level, Mystery m) {
        m.taped = true;
        BlockPos c = m.where;
        if (m.kind == Mystery.Kind.VANDALISM && m.brokeAt != null) {
            // A window smashed from outside: the scene is the ground outside it, where the glass and the thrower were.
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos o = m.brokeAt.relative(d);
                if (level.getBlockState(o).isAir() && !indoors(level, o)) { c = o; break; }
            }
        }
        BlockPos door = m.forced != null ? m.forced : indoors(level, c) ? doorNear(level, c, 9) : null;
        if (door != null && indoors(level, c)) {
            Direction out = outward(level, door, c);
            if (out != null) {
                BlockPos mid = door.relative(out, 2);
                Direction side = out.getClockWise();
                for (int k = -1; k <= 1; k++) tapeAt(level, m, mid.relative(side, k));
                BlockPos post = Casework.ground(level, mid.relative(side, 2));
                if (post != null && open(level, post)) {
                    tapeAt(level, m, mid.relative(side, 2));
                    lantern(level, m, post);
                }
            }
        }
        if (m.tape.isEmpty()) {
            int r = m.kind == Mystery.Kind.MURDER ? 4 : m.kind == Mystery.Kind.VANDALISM ? 2 : 3;
            boolean out = !indoors(level, c);
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) continue;
                    if (out && indoors(level, c.offset(dx, 0, dz))) continue;   // an open-air ring never runs through a house
                    BlockPos p = tapeAt(level, m, c.offset(dx, 0, dz));
                    if (p != null && Math.abs(dx) == r && Math.abs(dz) == r) lantern(level, m, p);
                }
            }
        }
        joinTape(level, m);
        markers(level, m);
    }

    /** A length of tape on the ground at or near this spot (open air over firm ground, never in a wall or over water). */
    @Nullable
    static BlockPos tapeAt(ServerLevel level, Mystery m, BlockPos at) {
        BlockPos p = Casework.ground(level, at);
        if (p == null || !open(level, p) || level.getBlockState(p).getBlock() instanceof CrimeTapeBlock) return null;
        set(level, m, p, DetectiveItems.CRIME_TAPE.get().defaultBlockState(), 3);
        m.tape.add(p);
        return p;
    }

    /** A lantern on a corner post, so the scene reads at night. */
    static void lantern(ServerLevel level, Mystery m, BlockPos post) {
        BlockPos up = post.above();
        if (!level.getBlockState(up).isAir()) return;
        BlockState l = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false);
        if (!l.canSurvive(level, up)) return;
        set(level, m, up, l, 3);
    }

    /** The tape joins up with its neighbours, as a pane does. */
    static void joinTape(ServerLevel level, Mystery m) {
        for (BlockPos p : m.tape) {
            BlockState s = level.getBlockState(p);
            if (s.getBlock() instanceof CrimeTapeBlock) level.setBlock(p, s.updateShape(Direction.NORTH, level.getBlockState(p.north()), level, p, p.north())
                .updateShape(Direction.SOUTH, level.getBlockState(p.south()), level, p, p.south())
                .updateShape(Direction.EAST, level.getBlockState(p.east()), level, p, p.east())
                .updateShape(Direction.WEST, level.getBlockState(p.west()), level, p, p.west()), soft(level.getBlockState(p.below())) ? 2 | 16 : 2);
        }
    }

    /** A numbered marker by each trace near the spot: the clues' traces first, in their order, then the scene's own marks. */
    static void markers(ServerLevel level, Mystery m) {
        List<Map.Entry<Long, Integer>> traces = new ArrayList<>(m.traces.entrySet());
        traces.sort(Comparator.<Map.Entry<Long, Integer>>comparingInt(e -> e.getValue() <= 0 ? 1000 : e.getValue())
            .thenComparingDouble(e -> BlockPos.of(e.getKey()).distSqr(m.where)));
        int n = 1;
        BlockPos near = m.forced != null ? m.forced : m.where;
        for (Map.Entry<Long, Integer> e : traces) {
            if (n > 9) break;
            BlockPos t = BlockPos.of(e.getKey());
            if (t.distSqr(m.where) > 6 * 6 && t.distSqr(near) > 6 * 6) continue;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos q = t.relative(d);
                if (level.getBlockState(q).isAir() && ClueBlock.firm(level, q.below())) {
                    set(level, m, q, DetectiveItems.EVIDENCE_MARKER.get().defaultBlockState().setValue(EvidenceMarkerBlock.NUMBER, n++)
                        .setValue(EvidenceMarkerBlock.FACING, d), 3);
                    m.markers.add(q);
                    break;
                }
            }
        }
    }

    // ------------------------------------------------------------------ living

    /** From the watch's round, every second: the lid kept up, the prints smeared by folk walking through, the weather. */
    static void tick(ServerLevel level, Mystery m) {
        if (m.opened != null && Arrived.at(level, m.opened)) {
            BlockState s = level.getBlockState(m.opened);
            if (s.getBlock() instanceof ChestBlock) {
                if (level.getNearestPlayer(m.opened.getX() + 0.5, m.opened.getY(), m.opened.getZ() + 0.5, 64, false) != null) {
                    level.blockEvent(m.opened, s.getBlock(), 1, 1);
                }
            } else m.opened = null;
        }
        // A forced door stays as it was found (folk going in and out shut doors behind them) till the scene is cleaned up.
        if (m.forced != null && m.was.containsKey(m.forced.asLong()) && Arrived.at(level, m.forced)) {
            BlockState d = level.getBlockState(m.forced);
            if (d.getBlock() instanceof DoorBlock door && !d.getValue(DoorBlock.OPEN)) door.setOpen(null, level, d, m.forced, true);
        }
        if (!m.taped && !m.traces.isEmpty() && Arrived.at(level, m.where)) trample(level, m);
        long days = level.getDayTime() / 24000L - m.time / 24000L;
        if (!m.weathered && (days >= 2 || level.isRaining() && level.getRandom().nextInt(40) == 0)) weather(level, m, days >= 2 ? "days" : "rain");
    }

    /** The one trace of each clue that is always left (the nearest the spot): the clue can always still be found. */
    static boolean kept(Mystery m, BlockPos p) {
        Integer n = m.traces.get(p.asLong());
        if (n == null || n <= 0) return true;
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (Map.Entry<Long, Integer> e : m.traces.entrySet()) {
            if (!e.getValue().equals(n)) continue;
            double d = BlockPos.of(e.getKey()).distSqr(m.where);
            if (d < bd) { bd = d; best = BlockPos.of(e.getKey()); }
        }
        return p.equals(best);
    }

    /** Folk walking through a scene nobody has taped smear the boot prints they tread on. */
    static void trample(ServerLevel level, Mystery m) {
        List<VillageFolkEntity> walkers = level.getEntitiesOfClass(VillageFolkEntity.class, new AABB(m.where).inflate(32, 6, 32),
            f -> f.isAlive() && !f.isShowcase() && !f.getUUID().equals(m.investigator));
        boolean any = false;
        for (VillageFolkEntity f : walkers) {
            BlockPos p = f.blockPosition();
            if (!m.traces.containsKey(p.asLong())) continue;
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof ClueBlock) || s.getValue(ClueBlock.TRACE) != ClueBlock.Trace.FOOTPRINT || kept(m, p)) continue;
            m.traces.remove(p.asLong());
            unset(level, m, p);
            any = true;
        }
        if (any && !m.trampled && m.reported) {
            m.trampled = true;
            Detective.note(m, null, "Folk have tramped through the scene before it could be taped. Some of the prints are smeared.", true);
        }
    }

    /** The rain, or two days, thin the prints out of doors: all but the last of each trail. */
    static void weather(ServerLevel level, Mystery m, String why) {
        int took = 0;
        for (Long l : new ArrayList<>(m.traces.keySet())) {
            BlockPos p = BlockPos.of(l);
            if (!Arrived.at(level, p)) continue;
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof ClueBlock) || s.getValue(ClueBlock.TRACE) != ClueBlock.Trace.FOOTPRINT) continue;
            if (!open(level, p, true) || kept(m, p)) continue;
            m.traces.remove(l);
            unset(level, m, p);
            took++;
        }
        m.weathered = true;
        if (took > 0 && m.reported) {
            Detective.note(m, null, why.equals("rain") ? "The rain has washed out most of the boot prints. What's left is under cover, or right by the spot."
                : "Two days on, the trail has mostly faded. A print or two is left near the spot.", true);
        }
        Detective.changed();
    }

    // ------------------------------------------------------------------ the curious

    /** What one of the curious says at the tape: what it saw, if it saw anything, and nothing it didn't. */
    static String onlooker(Mystery m, VillageFolkEntity f, Random r) {
        Mystery.Sighting s = m.sighting(f.getUUID());
        if (s != null && !s.player) {
            String saw = s.recall.describe(new Random(f.getUUID().hashCode() ^ m.id));
            return com.jrpetty.mcassistant.detective.Lines.pick(r, com.jrpetty.mcassistant.detective.Lines.ONLOOKER_SAW) + " " + saw;
        }
        return com.jrpetty.mcassistant.detective.Lines.pick(r, com.jrpetty.mcassistant.detective.Lines.ONLOOKER);
    }
}
