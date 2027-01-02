package com.jrpetty.mcassistant.entity.siege;

import com.jrpetty.mcassistant.entity.SiegeTown;
import com.jrpetty.mcassistant.entity.WarCommand;
import com.jrpetty.mcassistant.entity.WarDamage;
import com.jrpetty.mcassistant.entity.Wars;
import com.jrpetty.mcassistant.net.SiegeNetwork;
import com.jrpetty.mcassistant.village.SiegeSpec;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * [siege] Walls wear down, and then they give. Every stretch of wall a shot strikes (three blocks along it, its whole height
 * and thickness) keeps what it has taken, with the world: a cannonball into dressed stone does most, a trebuchet's stone
 * a little less, a mangonel's half that, a ballista bolt hardly anything; a softer wall takes more of it, a harder one
 * less; obsidian and bedrock none at all, and a town at peace none (a wall of nobody's wears as the server allows).
 *
 * <p>It shows as it goes. A quarter worn, hairline cracks run over the stretch (the game's own cracks, on a growing share
 * of its stones); at half, they spread and its dressed stones crack through (cracked stone bricks), and chips are knocked
 * out of its face; past seven-tenths, loose stones fall from its top and the dust sifts down it. At all of it, the stretch
 * gives way as a whole: a breach a few blocks wide (breachWidth), the courses above toppling outward into a slope of
 * rubble at its foot, its bottom course left as broken stone to climb over. A gate struck often enough goes the same way.
 *
 * <p>The war hears of it ("the east wall is breaking (70%)", then "a breach in the east wall!"), the players near see it
 * across their screen, and the battle (SiegeApi.onBreach) sends its assault through the gap. Whatever came down is
 * written down as it stood (WarDamage) for the town's mason to rebuild after the peace, course by course (WallMasons).
 */
public final class WallSections extends com.jrpetty.mcassistant.SavedBook {

    private static final String ID = "mc_assistant_wall_sections";
    /** A stretch of wall: this many blocks along it. */
    static final int ALONG = 3;
    /** A wall is no thicker than this (thicker is a hill), no lower than this over the ground before it. */
    static final int THICKEST = 6, LOWEST = 3;
    /** What a shot does to a stretch, for each point of its power (and what of it spills into the stretch beside). */
    static final double PER_POWER = 2.0, SPILL = 0.35;
    /** The most falling blocks thrown by one breach (the rest come down as dust). */
    static final int FALL_MOST = 48;
    /** The news told as a stretch passes these shares worn. */
    static final double[] TOLD_AT = { 0.4, 0.7, 0.9 };

    /** One stretch of wall: what it has taken, when it was last struck, what the war has heard of it, whose it is. */
    static final class Sect {
        float dmg;
        long when, centre;
        int told;
        boolean breached, gate;
        @Nullable UUID town;
        String side = "";
    }

    private final Long2ObjectOpenHashMap<Sect> sects = new Long2ObjectOpenHashMap<>();

    /** The key of this stretch as remembered: a hole in its face moves the face, so a block or two across is the same wall. */
    long find(Shape sh) {
        long k = sh.key();
        if (sects.containsKey(k)) return k;
        for (int dc : new int[]{ -1, 1, -2, 2 }) {
            long k2 = sh.acrossAt(sh.acrossMid() + dc).key();
            if (sects.containsKey(k2)) return k2;
        }
        return k;
    }

    static WallSections of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(WallSections::new, WallSections::load, null), ID);
    }

    // ------------------------------------------------------------------ the listeners

    /** A wall (or a gate) given way: where, the way in from outside (foot) to inside (top), whose, by whom, which side. */
    public record Breach(ServerLevel level, BlockPos centre, BlockPos foot, BlockPos top, @Nullable UUID town, @Nullable UUID attacker,
                         String side, int width, boolean gate) {}

    /** The worst-worn stretch of a town's wall still standing, and how many breaches it has. */
    public record Wear(int percent, String side, int breaches, @Nullable BlockPos centre) {}

    static final List<Consumer<Breach>> HEARD = new CopyOnWriteArrayList<>();
    /** The last shot at a town's wall (for its mason, who waits till they stop). */
    static final Map<UUID, Long> LAST_HIT = new ConcurrentHashMap<>();
    /** Tests: the last breaches. */
    static final List<Breach> LAST = new CopyOnWriteArrayList<>();

    public static void resetForTests(ServerLevel level) {
        WallSections w = of(level);
        w.sects.clear();
        w.setDirty();
        HEARD.clear();
        LAST_HIT.clear();
        LAST.clear();
    }

    public static List<Breach> lastBreaches() {
        return List.copyOf(LAST);
    }

    // ------------------------------------------------------------------ the shape of a wall

    /** A wall where a shot struck: which way its face looks (to the shot), along it, its ground and top, its two faces. */
    record Shape(Direction out, Direction along, int gOut, int gIn, int top, int outer, int inner, int alongIdx, int acrossMid) {
        /** The key of this stretch: which way the wall runs, the stretch along it, the wall's middle across. */
        long key() {
            long axis = along.getAxis() == Direction.Axis.X ? 0L : 1L;
            return axis << 62 | ((long) alongIdx & 0x7FFFFFFFL) << 31 | ((long) acrossMid & 0x7FFFFFFFL);
        }

        int alongMid() { return alongIdx * ALONG + 1; }

        /** The same wall, its middle across reckoned at {@code mid} (a hole knocked in its face moves the face a block in). */
        Shape acrossAt(int mid) {
            return new Shape(out, along, gOut, gIn, top, outer, inner, alongIdx, mid);
        }

        /** The stretch beside, {@code by} along. */
        Shape beside(int by) {
            return new Shape(out, along, gOut, gIn, top, outer, inner, alongIdx + by, acrossMid);
        }

        /** A block of the wall: along it at {@code a}, across at {@code c}, at height {@code y}. */
        BlockPos at(int a, int c, int y) {
            return along.getAxis() == Direction.Axis.X ? new BlockPos(a, y, c) : new BlockPos(c, y, a);
        }

        BlockPos centre() {
            return at(alongMid(), acrossMid, (gOut + top) / 2);
        }

        int thickness() { return Math.abs(outer - inner) + 1; }

        /** Across coordinates from the outer face inward. */
        int across(int d) { return outer - d * step(out); }
    }

    static int step(Direction d) {
        return d.getAxis() == Direction.Axis.X ? d.getStepX() : d.getStepZ();
    }

    static int coord(BlockPos p, Direction.Axis axis) {
        return axis == Direction.Axis.X ? p.getX() : p.getZ();
    }

    static boolean solid(ServerLevel level, BlockPos p) {
        BlockState st = level.getBlockState(p);
        return !st.isAir() && !st.canBeReplaced() && st.getFluidState().isEmpty() && !(st.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock);
    }

    static boolean gateBlock(BlockState st) {
        return st.getBlock() instanceof DoorBlock || st.getBlock() instanceof FenceGateBlock;
    }

    /** Solid blocks in a row from p (not counting p) this way, up to {@code most}; gates count as wall. */
    static int run(ServerLevel level, BlockPos p, Direction d, int most) {
        int n = 0;
        for (int i = 1; i <= most; i++) {
            BlockPos q = p.relative(d, i);
            if (!solid(level, q) && !gateBlock(level.getBlockState(q))) break;
            n++;
        }
        return n;
    }

    /** The ground's walking height in the column at p, looking down from p's height (null: none near). */
    @Nullable
    static Integer ground(ServerLevel level, BlockPos p) {
        for (int y = p.getY(); y >= p.getY() - 24; y--) if (solid(level, p.atY(y))) return y + 1;
        return null;
    }

    /** The wall at this block, struck from {@code from} (the way back toward the shot): null if it is no wall. */
    @Nullable
    static Shape shape(ServerLevel level, BlockPos hit, Vec3 from) {
        BlockState st = level.getBlockState(hit);
        if (!solid(level, hit) && !gateBlock(st)) return null;
        int rx = 1 + run(level, hit, Direction.EAST, 8) + run(level, hit, Direction.WEST, 8);
        int rz = 1 + run(level, hit, Direction.SOUTH, 8) + run(level, hit, Direction.NORTH, 8);
        // Thin across, long along: the across way is the thinner.
        Direction.Axis acrossAxis = rx <= rz ? Direction.Axis.X : Direction.Axis.Z;
        if (Math.min(rx, rz) > THICKEST) return null;
        double fa = acrossAxis == Direction.Axis.X ? from.x : from.z;
        Direction out = acrossAxis == Direction.Axis.X ? (fa >= 0 ? Direction.EAST : Direction.WEST) : (fa >= 0 ? Direction.SOUTH : Direction.NORTH);
        int ro = run(level, hit, out, THICKEST), ri = run(level, hit, out.getOpposite(), THICKEST);
        BlockPos outerP = hit.relative(out, ro), innerP = hit.relative(out.getOpposite(), ri);
        // The ground before it: the lowest a few blocks out (a hole knocked in its face leaves the face's foot standing, and
        // the chips knocked off it lie at its foot).
        Integer gOut = null, gIn = null;
        for (int k = 1; k <= 6; k++) {
            Integer g = ground(level, outerP.relative(out, k).atY(hit.getY()));
            if (g != null && (gOut == null || g < gOut)) gOut = g;
            Integer h = ground(level, innerP.relative(out.getOpposite(), k).atY(hit.getY()));
            if (h != null && (gIn == null || h < gIn)) gIn = h;
        }
        if (gOut == null) return null;
        int top = hit.getY();
        while (top < hit.getY() + 24 && (solid(level, hit.atY(top + 1)) || gateBlock(level.getBlockState(hit.atY(top + 1))))) top++;
        if (top - gOut + 1 < LOWEST) return null;
        Direction along = out.getClockWise();
        int alongC = coord(hit, along.getAxis());
        int outer = coord(outerP, acrossAxis), inner = coord(innerP, acrossAxis);
        return new Shape(out, along, gOut, gIn == null ? gOut : gIn, top, outer, inner, Math.floorDiv(alongC, ALONG), Math.floorDiv(outer + inner, 2));
    }

    // ------------------------------------------------------------------ whose wall

    /** Whether a wall here wears under the shots of {@code attacker}'s side, and whose wall it then is (null: nobody's). */
    record Whose(boolean wears, @Nullable UUID town) {}

    /**
     * Whose wall this is, for a shot from {@code attacker}'s side (a town; null for a side of no town): it wears if it is
     * nobody's, if any town whose ground it is stands at war with that side (that town's wall, then), or if it is the wall
     * of a town under siege by that side. Only when every town whose ground it is is at peace with the shooter does it hold
     * (a neutral camp founding a town over a castle under siege does not stop the siege). With no side, a town at war with
     * anybody (or under siege) has a wall that wears.
     */
    static Whose whose(ServerLevel level, BlockPos p, @Nullable UUID attacker) {
        List<UUID> owners = SiegeTown.ownersAt(level, p);
        if (owners.isEmpty()) return new Whose(true, null);
        for (UUID o : owners) {
            if (attacker != null ? Wars.atWar(attacker, o) : !Wars.enemies(o).isEmpty()) return new Whose(true, o);
        }
        for (UUID o : owners) {
            UUID by = SiegeTown.besiegedBy(o);
            if (by != null && (attacker == null || attacker.equals(by))) return new Whose(true, o);
        }
        return new Whose(false, owners.get(0));
    }

    // ------------------------------------------------------------------ a hit

    /** The stone a shot into dressed stone bricks is reckoned against (a stronger wall takes less of it, a weaker more). */
    static final double REFERENCE = SiegeSpec.blockHealth(1.5F, 6.0F, false, true, false, false);

    /** What this shot does to a stretch of this wall (0: nothing, as obsidian). */
    static double points(ServerLevel level, BlockPos hit, Ammo ammo, Engine eng) {
        double sum = 0;
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(hit.offset(-1, -1, -1), hit.offset(1, 1, 1))) {
            BlockState st = level.getBlockState(p);
            if (st.isAir()) continue;
            double hp = SiegeDamage.health(level, p, st);
            if (Double.isInfinite(hp)) {
                if (p.equals(hit)) return 0;                          // obsidian, bedrock: it never wears
                continue;
            }
            if (hp <= 0) continue;
            sum += hp;
            n++;
        }
        if (n == 0) return 0;
        double mat = Math.max(0.35, Math.min(2.5, REFERENCE / (sum / n)));
        return PER_POWER * ammo.power * eng.impact * mat;
    }

    /**
     * [SiegeImpact.land] A shot came down on this block of what may be a wall: the stretch it struck wears (and the one
     * beside, a little, if it struck near the join), shows it, the war hears, and at all of it, it gives way.
     */
    static void hit(ServerLevel level, BlockPos centre, Vec3 at, Vec3 velocity, Ammo ammo, Engine eng, @Nullable UUID attacker, List<BlockPos> gone) {
        if (!SiegeConfig.damage() || !SiegeConfig.walls()) return;
        Whose whose = whose(level, centre, attacker);
        if (!whose.wears()) return;                                   // every town whose wall it is at peace with the shooter
        UUID town = whose.town();
        Vec3 from = velocity.lengthSqr() < 1e-6 ? new Vec3(-1, 0, 0) : velocity.scale(-1);
        Shape sh = shape(level, centre, from);
        if (sh == null) {
            // Through a hole already knocked in it (or just over its top): the wall beside where it came down takes it.
            BlockPos near = nearestWall(level, centre, from);
            if (near == null) return;
            centre = near;
            sh = shape(level, centre, from);
            if (sh == null) return;
        }
        double pts = points(level, centre, ammo, eng);
        if (pts <= 0) return;
        if (town != null) LAST_HIT.put(town, level.getGameTime());
        WallSections w = of(level);
        Sect s = w.sects.computeIfAbsent(w.find(sh), k -> new Sect());
        rebuilt(level, s);
        s.town = town;
        s.when = level.getGameTime();
        s.centre = sh.centre().asLong();
        if (s.side.isEmpty()) s.side = side(level, town, sh);
        boolean gateHit = gateBlock(level.getBlockState(centre));
        for (BlockPos g : gone) if (gateBlock(level.getBlockState(g))) gateHit = true;
        if (gateHit) s.gate = true;
        if (s.breached) {
            w.setDirty();
            gateFell(level, sh, s, centre, gone, attacker);
            return;
        }
        s.dmg += (float) pts;
        // Struck near the join: the stretch beside takes some of it.
        int inSect = coord(centre, sh.along().getAxis()) - sh.alongIdx() * ALONG;
        if (inSect == 0 || inSect == ALONG - 1) {
            int side = inSect == 0 ? -1 : 1;
            Shape next = sh.beside(side);
            Sect n = w.sects.computeIfAbsent(w.find(next), k -> new Sect());
            if (!n.breached) {
                n.dmg = (float) Math.min(n.dmg + pts * SPILL, SiegeConfig.sectionStrength() * 0.95);
                n.town = town;
                n.when = s.when;
                n.centre = next.centre().asLong();
                if (n.side.isEmpty()) n.side = s.side;
            }
        }
        w.setDirty();
        double frac = s.dmg / SiegeConfig.sectionStrength();
        show(level, sh, frac, at, velocity, town);
        tell(level, s, frac, town, attacker);
        if (frac >= 1.0) {
            if (s.gate) gateDown(level, sh, s, centre, attacker);
            else breach(level, sh, s, at, attacker, town);
        } else {
            gateFell(level, sh, s, centre, gone, attacker);
        }
    }

    /** A breached stretch built up again (by a player, or a town's own works): whole again, worn from nothing. */
    static void rebuilt(ServerLevel level, Sect s) {
        if (!s.breached || s.centre == 0) return;
        BlockPos c = BlockPos.of(s.centre);
        if (!solid(level, c) && !(s.gate && gateBlock(level.getBlockState(c)))) return;
        if (s.gate && gateNear(level, c, null) == null) return;
        s.breached = false;
        s.dmg = 0;
        s.told = 0;
    }

    /**
     * The block of a wall within two blocks of where a shot came down (null: none): of a stretch already worn first (the
     * one whose hole it came through), else the nearest.
     */
    @Nullable
    static BlockPos nearestWall(ServerLevel level, BlockPos at, Vec3 from) {
        WallSections w = of(level);
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-2, -2, -2), at.offset(2, 2, 2))) {
            double d = p.distSqr(at);
            if (d >= bd || !solid(level, p) && !gateBlock(level.getBlockState(p))) continue;
            Shape sh = shape(level, p, from);
            if (sh == null) continue;
            if (!w.sects.containsKey(w.find(sh))) d += 100;
            if (d >= bd) continue;
            bd = d;
            best = p.immutable();
        }
        return best;
    }

    /** [SiegeEngines.blow] A ram's blow on a gate: the gate's stretch takes it too. */
    static void rammed(ServerLevel level, BlockPos gate, float yaw, int blows, @Nullable UUID attacker) {
        if (!SiegeConfig.damage() || !SiegeConfig.walls()) return;
        Whose whose = whose(level, gate, attacker);
        if (!whose.wears()) return;
        UUID town = whose.town();
        double r = Math.toRadians(yaw);
        Shape sh = shape(level, gate, new Vec3(Math.sin(r), 0, -Math.cos(r)));
        if (sh == null) return;
        WallSections w = of(level);
        Sect s = w.sects.computeIfAbsent(w.find(sh), k -> new Sect());
        rebuilt(level, s);
        if (s.breached) return;
        s.town = town;
        s.gate = true;
        s.when = level.getGameTime();
        s.centre = sh.centre().asLong();
        if (s.side.isEmpty()) s.side = side(level, town, sh);
        s.dmg = (float) Math.min(SiegeConfig.sectionStrength() * 0.99, s.dmg + SiegeConfig.sectionStrength() / Math.max(1, blows));
        if (town != null) LAST_HIT.put(town, s.when);
        w.setDirty();
        tell(level, s, s.dmg / SiegeConfig.sectionStrength(), town, attacker);
    }

    /** Which side of its town this stretch is (seen from the town's heart), else the way its face looks. */
    static String side(ServerLevel level, @Nullable UUID town, Shape sh) {
        BlockPos heart = SiegeTown.heart(town);
        BlockPos c = sh.centre();
        if (heart != null) {
            int dx = c.getX() - heart.getX(), dz = c.getZ() - heart.getZ();
            if (Math.abs(dx) >= Math.abs(dz)) return dx >= 0 ? "east" : "west";
            return dz >= 0 ? "south" : "north";
        }
        return sh.out().getName();
    }

    // ------------------------------------------------------------------ the look of it

    /** A block's lot, the same every time: which stones of a stretch crack first. */
    static double lot(BlockPos p) {
        long h = p.asLong() * 0x9E3779B97F4A7C15L;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (h >>> 11) * 0x1.0p-53;
    }

    /** The stones of this stretch (and how far each is from where the shot struck). */
    static List<BlockPos> stones(ServerLevel level, Shape sh) {
        List<BlockPos> out = new ArrayList<>();
        int t = sh.thickness();
        for (int a = sh.alongIdx() * ALONG; a < sh.alongIdx() * ALONG + ALONG; a++) {
            for (int d = 0; d < t; d++) {
                for (int y = sh.gOut(); y <= sh.top() + 2; y++) {
                    BlockPos p = sh.at(a, sh.across(d), y);
                    if (solid(level, p)) out.add(p);
                }
            }
        }
        return out;
    }

    /** The stretch shows what it has taken: cracks spreading over it, chips out of it, loose stones off its top. */
    static void show(ServerLevel level, Shape sh, double frac, Vec3 at, Vec3 velocity, @Nullable UUID town) {
        if (frac < 0.15) return;
        var rnd = level.random;
        List<BlockPos> stones = stones(level, sh);
        for (BlockPos p : stones) {
            double lot = lot(p);
            double near = 1.0 - Math.min(1.0, Math.sqrt(p.distToCenterSqr(at)) / 6.0);
            if (lot > frac * 1.25 + near * 0.3) continue;
            SiegeDamage.settle(level, p, Math.min(0.9, frac * (0.5 + 0.45 * near + 0.25 * (1 - lot))));
        }
        BlockState face = stones.isEmpty() ? Blocks.STONE.defaultBlockState() : level.getBlockState(stones.get(stones.size() / 2));
        // Half gone: chips knocked out of its face, and the face stones' grit.
        if (frac >= 0.45) {
            int chips = frac >= 0.7 ? 2 : 1;
            List<BlockPos> faceStones = new ArrayList<>();
            for (BlockPos p : stones) if (coord(p, sh.out().getAxis()) == sh.outer() && !solid(level, p.relative(sh.out())) && p.getY() > sh.gOut() + 1) faceStones.add(p);
            for (int i = 0; i < chips && !faceStones.isEmpty(); i++) {
                BlockPos p = faceStones.remove(rnd.nextInt(faceStones.size()));
                knockOut(level, p, sh.out(), town, 0.25);
            }
            SiegeImpact.chips(level, at, face, velocity, 3);
        }
        // Loose: stones off its top, and the dust sifting down its face.
        if (frac >= 0.7) {
            List<BlockPos> tops = new ArrayList<>();
            for (BlockPos p : stones) if (!solid(level, p.above()) && p.getY() >= sh.top() - 1) tops.add(p);
            int loose = frac >= 0.9 ? 3 : 1 + rnd.nextInt(2);
            for (int i = 0; i < loose && !tops.isEmpty(); i++) {
                BlockPos p = tops.remove(rnd.nextInt(tops.size()));
                knockOut(level, p, sh.out(), town, 0.18);
            }
            BlockPos c = sh.at(sh.alongMid(), sh.outer(), sh.top()).relative(sh.out());
            SiegeImpact.linger(level, c.getX() + 0.5, c.getY() - 1.0, c.getZ() + 0.5, face, 0.7F);
            level.playSound(null, c, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 2.0F, 0.5F);
            level.playSound(null, c, SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 2.0F, 0.45F);
        }
        if (frac >= 0.25) {
            // The fine dust off the face, falling, along the whole stretch.
            BlockPos c = sh.at(sh.alongMid(), sh.outer(), (sh.gOut() + sh.top()) / 2).relative(sh.out());
            SiegeImpact.burst(level, new BlockParticleOption(ParticleTypes.FALLING_DUST, face), c.getX() + 0.5, sh.top() + 0.5, c.getZ() + 0.5,
                (int) (12 * frac) + 4, 1.4, 0.4, 1.4, 0);
        }
    }

    /** A stone of the wall knocked out and falling (written down for the mason first, if it is a town's). */
    static void knockOut(ServerLevel level, BlockPos p, Direction out, @Nullable UUID town, double kick) {
        BlockState st = level.getBlockState(p);
        if (!solid(level, p) || Double.isInfinite(SiegeDamage.health(level, p, st)) || st.hasBlockEntity()) return;
        if (town != null) WarDamage.note(level, town, p);
        BlockState falls = SiegeTown.rubble(st, false);
        SiegeDamage.forget(level, p);
        FallingBlockEntity f = FallingBlockEntity.fall(level, p, falls);
        f.dropItem = false;
        var rnd = level.random;
        f.setDeltaMovement(out.getStepX() * (kick + rnd.nextDouble() * 0.1) + rnd.nextGaussian() * 0.04, 0.12 + rnd.nextDouble() * 0.1,
            out.getStepZ() * (kick + rnd.nextDouble() * 0.1) + rnd.nextGaussian() * 0.04);
        f.hurtMarked = true;
    }

    // ------------------------------------------------------------------ the news

    static void tell(ServerLevel level, Sect s, double frac, @Nullable UUID town, @Nullable UUID attacker) {
        int step = 0;
        for (int i = 0; i < TOLD_AT.length; i++) if (frac >= TOLD_AT[i]) step = i + 1;
        if (step <= s.told || frac >= 1.0) return;
        s.told = step;
        int pct = (int) Math.min(99, Math.round(frac * 100));
        String what = s.gate ? "gate" : s.side + " wall";
        String line = (s.gate ? "the " + s.side + " gate" : "the " + what) + " is breaking (" + pct + "%)";
        if (town != null) WarCommand.note(town, "wall", line);
        if (attacker != null) WarCommand.note(attacker, "wall", (town != null ? SiegeTown.name(town) + ": " : "") + line);
        announce(level, BlockPos.of(s.centre), capital(line), false);
    }

    static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Every player near sees it across the screen. */
    static void announce(ServerLevel level, BlockPos at, String line, boolean loud) {
        for (ServerPlayer p : level.players()) {
            if (p.blockPosition().closerThan(at, loud ? 256 : 160)) p.displayClientMessage(Component.literal(line), true);
        }
    }

    // ------------------------------------------------------------------ it gives way

    /** The stretch gives way: a breach a few blocks wide, the courses over it toppling out into a slope of rubble. */
    static void breach(ServerLevel level, Shape sh, Sect s, Vec3 at, @Nullable UUID attacker, @Nullable UUID town) {
        s.breached = true;
        int width = SiegeConfig.breachWidth();
        int lo = -(width - 1) / 2, hi = width / 2;
        int mid = sh.alongMid();
        int t = sh.thickness();
        var rnd = level.random;
        int fell = 0, gone = 0;
        Direction out = sh.out();
        for (int a = lo - 1; a <= hi + 1; a++) {
            boolean edge = a < lo || a > hi;
            // From two blocks before its face (what is left of a face already holed) to its back.
            for (int d = -2; d < t; d++) {
                int ac = sh.across(d);
                int colTop = sh.gOut();
                // Its own top, looked for well over the stretch's (a shot into a holed face reckons the top short).
                for (int y = Math.max(sh.top(), sh.gOut() + 20) + 3; y > sh.gOut(); y--) {
                    if (solid(level, sh.at(mid + a, ac, y))) { colTop = y; break; }
                }
                // The edges ragged: their top courses only, a few each.
                int from = edge ? Math.max(sh.gOut() + 1, colTop - rnd.nextInt(Math.max(1, (colTop - sh.gOut()) / 2)) ) : sh.gOut() + 1;
                for (int y = colTop; y >= from; y--) {
                    BlockPos p = sh.at(mid + a, ac, y);
                    BlockState st = level.getBlockState(p);
                    if (st.isAir() || st.hasBlockEntity() && !gateBlock(st)) continue;
                    if (Double.isInfinite(SiegeDamage.health(level, p, st))) continue;
                    if (SiegeEngines.forbid(level, p, attacker, null) != null) continue;
                    if (town != null) WarDamage.note(level, town, p);
                    SiegeDamage.forget(level, p);
                    gone++;
                    if (fell < FALL_MOST && solid(level, p) && !gateBlock(st)) {
                        FallingBlockEntity f = FallingBlockEntity.fall(level, p, SiegeTown.rubble(st, rnd.nextInt(5) == 0));
                        f.dropItem = false;
                        // The higher it stood, the further out it goes: a slope of rubble out from the foot of the breach.
                        double outward = 0.28 + 0.05 * (y - sh.gOut()) + 0.06 * d + rnd.nextDouble() * 0.08;
                        f.setDeltaMovement(out.getStepX() * outward + rnd.nextGaussian() * 0.05, 0.18 + rnd.nextDouble() * 0.12,
                            out.getStepZ() * outward + rnd.nextGaussian() * 0.05);
                        f.hurtMarked = true;
                        fell++;
                    } else {
                        level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                        if (rnd.nextInt(3) == 0) level.levelEvent(2001, p, net.minecraft.world.level.block.Block.getId(st));
                    }
                }
                // The bottom course broken where it stands: rubble to climb over.
                if (!edge) {
                    BlockPos b = sh.at(mid + a, ac, sh.gOut());
                    BlockState st = level.getBlockState(b);
                    if (solid(level, b) && !Double.isInfinite(SiegeDamage.health(level, b, st)) && SiegeEngines.forbid(level, b, attacker, null) == null) {
                        BlockState r = SiegeTown.rubble(st, false);
                        if (!r.equals(st)) {
                            if (town != null) WarDamage.note(level, town, b);
                            SiegeDamage.forget(level, b);
                            level.setBlock(b, r, 3);
                        }
                    }
                }
            }
        }
        // Where the rubble lands is the war's too: written down so the mason clears it again.
        if (town != null) {
            for (int a = lo - 3; a <= hi + 3; a++) {
                for (int d = 1; d <= 9; d++) {
                    for (int y = sh.gOut() - 1; y <= sh.gOut() + 3; y++) {
                        BlockPos p = sh.at(mid + a, sh.outer() + d * step(out), y);
                        if (level.getBlockState(p).isAir()) WarDamage.note(level, town, p);
                    }
                }
            }
        }
        BlockPos c = sh.at(mid, sh.acrossMid(), (sh.gOut() + sh.top()) / 2);
        Vec3 cv = Vec3.atCenterOf(c);
        BlockState dust = Blocks.STONE.defaultBlockState();
        level.playSound(null, c, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 5.0F, 0.55F);
        level.playSound(null, c, SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 4.0F, 0.4F);
        level.playSound(null, c, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 4.0F, 0.5F);
        SiegeImpact.burst(level, ParticleTypes.EXPLOSION_EMITTER, cv.x, cv.y, cv.z, 1, 0, 0, 0, 0);
        SiegeImpact.burst(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, cv.x, cv.y, cv.z, 70, 2.5, 2.0, 2.5, 0.03);
        SiegeImpact.burst(level, ParticleTypes.CLOUD, cv.x, sh.gOut() + 0.5, cv.z, 50, 3.0, 0.6, 3.0, 0.08);
        SiegeImpact.burst(level, new BlockParticleOption(ParticleTypes.BLOCK, dust), cv.x, cv.y, cv.z, 80, 2.0, 2.0, 2.0, 0.2);
        for (int i = 0; i < 3; i++) SiegeImpact.linger(level, cv.x + rnd.nextGaussian() * 2, sh.gOut(), cv.z + rnd.nextGaussian() * 2, dust, 1.0F);
        CompoundTag tag = new CompoundTag();
        tag.putString("op", "impact");
        tag.putDouble("x", cv.x);
        tag.putDouble("y", cv.y);
        tag.putDouble("z", cv.z);
        tag.putFloat("w", 1.0F);
        tag.putInt("ammo", Ammo.CANNONBALL.ordinal());
        for (ServerPlayer p : level.players()) if (p.distanceToSqr(cv) < 256 * 256) SiegeNetwork.tell(p, tag);
        SiegeCrews.duck(level, cv);
        BlockPos foot = sh.at(mid, sh.outer() + 3 * step(out), sh.gOut());
        BlockPos top = sh.at(mid, sh.inner() - 2 * step(out), Math.max(sh.gIn(), sh.gOut()));
        String side = s.side;
        String line = "a breach in the " + side + " wall!";
        if (town != null) {
            WarCommand.note(town, "breach", line);
            SiegeTown.tell(level, town, "the enemy's engines brought down a stretch of our " + side + " wall (" + gone + " blocks)");
        }
        if (attacker != null) WarCommand.note(attacker, "breach", (town != null ? SiegeTown.name(town) + ": " : "") + line);
        announce(level, c, capital(line), true);
        of(level).setDirty();
        heard(new Breach(level, c, foot, top, town, attacker, side, width, false));
    }

    /** The gate's stretch worn through: the gate itself gives (its leaves broken out of the frame). */
    static void gateDown(ServerLevel level, Shape sh, Sect s, BlockPos struck, @Nullable UUID attacker) {
        s.breached = true;
        BlockPos g = gateNear(level, struck, sh);
        if (g != null) {
            for (BlockPos p : SiegeEngines.gateBlocks(level, g)) {
                BlockState st = level.getBlockState(p);
                if (Double.isInfinite(SiegeDamage.health(level, p, st)) || SiegeEngines.forbid(level, p, attacker, null) != null) continue;
                if (s.town != null) WarDamage.note(level, s.town, p);
                SiegeDamage.forget(level, p);
                level.levelEvent(2001, p, net.minecraft.world.level.block.Block.getId(st));
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
        }
        gateBroken(level, sh, s, g != null ? g : struck, attacker);
    }

    /** A gate's leaves all broken out by the shots themselves (not its stretch worn through): the gate is down all the same. */
    static void gateFell(ServerLevel level, Shape sh, Sect s, BlockPos struck, List<BlockPos> gone, @Nullable UUID attacker) {
        if (!s.gate || gone.isEmpty()) return;
        boolean any = false;
        for (BlockPos p : gone) if (gateBlock(level.getBlockState(p))) any = true;
        if (!any) return;
        BlockPos g = gateNear(level, struck, sh);
        if (g == null) return;
        for (BlockPos p : SiegeEngines.gateBlocks(level, g)) if (!gone.contains(p)) return;
        s.breached = true;
        gateBroken(level, sh, s, g, attacker);
    }

    static void gateBroken(ServerLevel level, Shape sh, Sect s, BlockPos g, @Nullable UUID attacker) {
        Vec3 h = Vec3.atCenterOf(g);
        level.playSound(null, h.x, h.y, h.z, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 5.0F, 0.6F);
        SiegeImpact.burst(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.defaultBlockState()), h.x, h.y, h.z, 50, 0.8, 1.0, 0.8, 0.25);
        String line = "the " + s.side + " gate is down!";
        if (s.town != null) WarCommand.note(s.town, "breach", line);
        if (attacker != null) WarCommand.note(attacker, "breach", (s.town != null ? SiegeTown.name(s.town) + ": " : "") + line);
        announce(level, g, capital(line), true);
        of(level).setDirty();
        BlockPos foot = g.relative(sh.out(), sh.thickness() + 3).atY(sh.gOut());
        BlockPos top = g.relative(sh.out().getOpposite(), 2).atY(Math.max(sh.gIn(), sh.gOut()));
        heard(new Breach(level, g, foot, top, s.town, attacker, s.side, 1, true));
    }

    @Nullable
    static BlockPos gateNear(ServerLevel level, BlockPos struck, Shape sh) {
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(struck.offset(-3, -3, -3), struck.offset(3, 3, 3))) {
            if (!gateBlock(level.getBlockState(p))) continue;
            double d = p.distSqr(struck);
            if (d < bd) { bd = d; best = p.immutable(); }
        }
        return best;
    }

    static void heard(Breach b) {
        LAST.add(b);
        while (LAST.size() > 16) LAST.remove(0);
        for (Consumer<Breach> c : HEARD) com.jrpetty.mcassistant.Guard.run("siege breach heard", () -> c.accept(b));
    }

    // ------------------------------------------------------------------ asked

    /**
     * How worn the stretch of wall at this block is, struck from {@code from}: 0-99, 100 for a breach, -1 for no wall, -2
     * for a wall that will not wear (a town at peace's, obsidian, or walls wearing switched off).
     */
    public static int wearAt(ServerLevel level, BlockPos p, Vec3 from) {
        return wearAt(level, p, from, null);
    }

    /** As above, for the shots of {@code attacker}'s side (whose wall it is, and whether it wears for them). */
    public static int wearAt(ServerLevel level, BlockPos p, Vec3 from, @Nullable UUID attacker) {
        BlockPos q = solid(level, p) || gateBlock(level.getBlockState(p)) ? p : p.below();
        Shape sh = shape(level, q, from);
        if (sh == null) return -1;
        WallSections w = of(level);
        Sect s = w.sects.get(w.find(sh));
        if (s != null && s.breached) return 100;
        if (!SiegeConfig.walls() || !whose(level, q, attacker).wears() || Double.isInfinite(SiegeDamage.health(level, q, level.getBlockState(q)))) return -2;
        if (s == null) return 0;
        return (int) Math.min(99, Math.floor(s.dmg * 100 / SiegeConfig.sectionStrength()));
    }

    /** The worst-worn stretch of this town's wall, and its breaches (null: none struck). */
    @Nullable
    public static Wear wear(ServerLevel level, UUID town) {
        WallSections w = of(level);
        Sect worst = null;
        int breaches = 0;
        for (Sect s : w.sects.values()) {
            if (!town.equals(s.town)) continue;
            if (s.breached) { breaches++; continue; }
            if (worst == null || s.dmg > worst.dmg) worst = s;
        }
        if (worst == null && breaches == 0) return null;
        int pct = worst == null ? 0 : (int) Math.min(99, Math.floor(worst.dmg * 100 / SiegeConfig.sectionStrength()));
        return new Wear(pct, worst == null ? "" : worst.side, breaches, worst == null ? null : BlockPos.of(worst.centre));
    }

    /** Tests: what the stretch at this block has taken (struck from {@code from}), or -1 for no wall. */
    public static float takenAt(ServerLevel level, BlockPos p, Vec3 from) {
        Shape sh = shape(level, p, from);
        if (sh == null) return -1;
        WallSections w = of(level);
        Sect s = w.sects.get(w.find(sh));
        return s == null ? 0 : s.dmg;
    }

    /** [WallMasons] The town's wall rebuilt: its stretches whole again. */
    static void mended(ServerLevel level, UUID town) {
        WallSections w = of(level);
        if (w.sects.values().removeIf(s -> town.equals(s.town))) w.setDirty();
    }

    /** How many stretches are remembered (tests). */
    public static int count(ServerLevel level) {
        return of(level).sects.size();
    }

    // ------------------------------------------------------------------ kept with the world

    static WallSections load(CompoundTag t, HolderLookup.Provider registries) {
        WallSections w = new WallSections();
        ListTag l = t.getList("s", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag c = l.getCompound(i);
            Sect s = new Sect();
            s.dmg = c.getFloat("d");
            s.when = c.getLong("w");
            s.centre = c.getLong("c");
            s.told = c.getInt("t");
            s.breached = c.getBoolean("b");
            s.gate = c.getBoolean("g");
            s.side = c.getString("side");
            if (c.hasUUID("town")) s.town = c.getUUID("town");
            w.sects.put(c.getLong("k"), s);
        }
        return w;
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider registries) {
        ListTag l = new ListTag();
        for (var e : sects.long2ObjectEntrySet()) {
            Sect s = e.getValue();
            CompoundTag c = new CompoundTag();
            c.putLong("k", e.getLongKey());
            c.putFloat("d", s.dmg);
            c.putLong("w", s.when);
            c.putLong("c", s.centre);
            c.putInt("t", s.told);
            c.putBoolean("b", s.breached);
            c.putBoolean("g", s.gate);
            c.putString("side", s.side);
            if (s.town != null) c.putUUID("town", s.town);
            l.add(c);
        }
        t.put("s", l);
        return t;
    }

    /** Tests: written out and read back in as a restart would, the read one put in the level's place. */
    public static void reloadForTests(ServerLevel level) {
        CompoundTag t = of(level).save(new CompoundTag(), level.registryAccess());
        WallSections back = load(t, level.registryAccess());
        level.getDataStorage().set(ID, back);
    }
}
