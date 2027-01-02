package com.jrpetty.mcassistant.entity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.jrpetty.mcassistant.village.VillageMath;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * [pools437] The gateway's obsidian out of the caves' lava pools, by the cave team.
 *
 * <p>The gateway wants ten obsidian, and the miners were to make them of the lava they dig into: but a city's mine two hundred steps deep
 * never came within eight blocks of lava open to the air. The pools are in the caves. So while the town gathers for its gateway, a
 * member with a diamond pick takes a bucket of water down with the team, and at a pool they can stand beside it does what a player does:
 * water over the lava, the obsidian it leaves dug out a block at a time, and a stone from its pack in the hole where there is lava still.
 */
final class CavePools {

    /** How far off the leader makes for a pool it sees. */
    private static final int SEEN = 10;
    /** How far from the pour the water runs. */
    private static final int RUNS = 5;

    /** A pool in hand: where to stand to pour, what the water made of it still to dig, and who digs which. */
    static final class Pour {
        BlockPos lava, stand;
        final List<BlockPos> cells = new ArrayList<>();
        final Map<UUID, BlockPos> hand = new HashMap<>();
        final Map<UUID, Integer> dug = new HashMap<>();
        boolean poured;
        int got;
        double best = Double.MAX_VALUE;
        long tick;
    }

    private CavePools() {}

    private static boolean water(ItemStack s) { return s.is(Items.WATER_BUCKET); }
    private static boolean rough(ItemStack s) { return s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE); }

    /** How many obsidian the town is still short of for its gateway, over what it has and what its folk carry home; 0 when it wants none. */
    static int wanted(ServerLevel level, UUID village) {
        Villages.Village v = Villages.get(village);
        if (v == null || !Villages.gatheringForTheGateway(village)) return 0;
        int have = Villages.stock(level, v.centre(), Villages.Task.OBSIDIAN, Villages.storesRadius(village));
        for (AssistantEntity f : Villages.folkOf(village)) {
            if (f.stationTask() == AssistantEntity.StationTask.MINE || f.stationTask() == AssistantEntity.StationTask.CAVE)
                have += f.countCarried(s -> s.is(Items.OBSIDIAN));
        }
        return Math.max(0, VillageMath.obsidianWanted(Villages.headcount(village)) - have);
    }

    /** Before they go: a bucket of water for the member with the diamond pick (one made of the stores' diamonds if none of them has one). */
    static void fit(ServerLevel level, Villages.Village v, List<VillageFolkEntity> team) {
        if (wanted(level, v.id()) <= 0 || team.isEmpty()) return;
        VillageFolkEntity hand = null;
        for (VillageFolkEntity m : team) if (m.pickTierCarried() >= 4) { hand = m; break; }
        if (hand == null && Crafts.stock(level, v, s -> s.is(Items.DIAMOND)) >= 6 && Crafts.stock(level, v, s -> s.is(Items.STICK)) >= 2) {
            hand = team.get(0);
            try (Accounts.Scope towns = Accounts.as(Accounts.Dept.WORKS, Accounts.Purpose.KIT)) {
                // (The tools of its trade: past the town's debt brake, as a miner's own are.)
                if (!TownBudget.earning(() -> Crafts.take(level, v, s -> s.is(Items.DIAMOND), 3))
                    || !TownBudget.earning(() -> Crafts.take(level, v, s -> s.is(Items.STICK), 2))) {
                    CaveDwellers.LOG.info("[MCA-LAVA] {}: no diamonds to be had out of the stores for a pick for the cave team", Villages.name(v.id()));
                    return;
                }
            }
            hand.insertGiven(WatchKit.mark(Mint.make(Mint.Reason.CRAFT_FROM_INPUTS, new ItemStack(Items.DIAMOND_PICKAXE))));
        }
        if (hand == null || !hand.bucketForLava(level)) return;
        CaveDwellers.LOG.info("[MCA-LAVA] {}: {} takes a bucket of water down with the cave team, for the gateway's obsidian",
            Villages.name(v.id()), hand.displayNameCap());
    }

    /** The leader's part: a pool by it that the town wants, gone to, poured on, and waited at while it is dug. True while it has one in hand. */
    static boolean lead(ServerLevel level, VillageFolkEntity f, Scouts.Expedition e, CaveDwellers.Party p) {
        long now = level.getGameTime();
        if (p.pour == null) {
            if (now < p.pourLook) return false;
            p.pourLook = now + 60;
            VillageFolkEntity hand = hand(level, p);
            if (hand == null || level.dimensionType().ultraWarm() || wanted(level, p.village) <= 0) {
                p.pourLook = now + 600;
                return false;
            }
            p.pour = pool(level, f, p);
            if (p.pour == null) return false;
            p.pour.tick = now;
            FolkTalk.speak(f, FolkTalk.pick(f.getRandom(), "Lava. Good. Who's got the water?", "There's the gateway's obsidian, once it's had a bucket over it.",
                "A pool. Keep behind me till the water's on it.", "That'll do for the gateway. Bucket up here.", "Water on that, and we've obsidian.",
                "Careful round this one. We want it cold before we want it close."));
        }
        CavePools.Pour o = p.pour;
        if (o.poured) {
            if (o.cells.isEmpty() || now - o.tick > 900) {
                done(level, p);
                return true;
            }
            if (digs(level, f, e, p)) return true;
            f.getNavigation().stop();
            f.getLookControl().setLookAt(o.lava.getX() + 0.5, o.lava.getY() + 0.5, o.lava.getZ() + 0.5);
            f.hobbyNow = "seeing to the obsidian for the gateway";
            return true;
        }
        double reach = f.position().distanceToSqr(Vec3.atBottomCenterOf(o.stand));
        if (reach <= 1.2 * 1.2) {
            pour(level, f, p);
            return true;
        }
        if (reach < o.best - 0.5) {
            o.best = reach;
            o.tick = now;
        } else if (now - o.tick > 200) {
            p.passed.add(o.lava.asLong());
            f.brain("no way to the lava pool at " + o.lava.toShortString());
            p.pour = null;
            return true;
        }
        if (f.getNavigation().isDone() || f.tickCount - e.walkTick > 60) {
            f.getNavigation().moveTo(o.stand.getX() + 0.5, o.stand.getY(), o.stand.getZ() + 0.5, 1.0D);
            e.walkTick = f.tickCount;
        }
        f.hobbyNow = "leading the cave dwellers to a lava pool, for the gateway's obsidian";
        return true;
    }

    /** Who of the team has the water and a pick that takes obsidian. */
    @javax.annotation.Nullable
    private static VillageFolkEntity hand(ServerLevel level, CaveDwellers.Party p) {
        for (VillageFolkEntity m : CaveDwellers.members(level, p)) if (m.pickTierCarried() >= 4 && m.countCarried(CavePools::water) > 0) return m;
        return null;
    }

    private static boolean open(ServerLevel level, BlockPos q) {
        FluidState fl = level.getFluidState(q);
        return fl.is(FluidTags.LAVA) && fl.isSource() && level.getBlockState(q).is(Blocks.LAVA) && level.getBlockState(q.above()).isAir();
    }

    /** A pool in sight with somewhere safe to stand by it (no lava at its feet) that can be walked to; null for none. */
    @javax.annotation.Nullable
    private static Pour pool(ServerLevel level, VillageFolkEntity f, CaveDwellers.Party p) {
        BlockPos at = f.blockPosition();
        List<BlockPos> seen = new ArrayList<>();
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-SEEN, -5, -SEEN), at.offset(SEEN, 2, SEEN))) {
            if (Arrived.at(level, q) && open(level, q) && !p.passed.contains(q.asLong())) seen.add(q.immutable());
        }
        seen.sort(Comparator.comparingDouble(q -> q.distSqr(at)));
        int tries = 0;
        for (BlockPos q : seen) {
            BlockPos stand = stand(level, q, at);
            if (stand == null) continue;
            if (++tries > 3) break;
            Path path = f.getNavigation().createPath(stand, 0);
            if (path == null || !path.canReach()) {
                p.passed.add(q.asLong());
                continue;
            }
            Pour o = new Pour();
            o.lava = q;
            o.stand = stand;
            return o;
        }
        return null;
    }

    /** The nearest footing within a throw of the pool with no lava against it. */
    @javax.annotation.Nullable
    private static BlockPos stand(ServerLevel level, BlockPos lava, BlockPos from) {
        BlockPos best = null;
        for (BlockPos q : BlockPos.betweenClosed(lava.offset(-3, 0, -3), lava.offset(3, 3, 3))) {
            if (!Arrived.at(level, q) || !CaveDwellers.standable(level, q) || CaveDwellers.lavaNear(level, q, 1)) continue;
            if (Vec3.atBottomCenterOf(q).add(0, 1.62, 0).distanceToSqr(Vec3.atCenterOf(lava)) > 4.5 * 4.5) continue;
            if (best == null || q.distSqr(from) < best.distSqr(from)) best = q.immutable();
        }
        return best;
    }

    /** The water over the pool from where the leader stands: as much of its top as is wanted, the nearest first, gone to obsidian. */
    private static void pour(ServerLevel level, VillageFolkEntity f, CaveDwellers.Party p) {
        Pour o = p.pour;
        VillageFolkEntity hand = hand(level, p);
        int want = Math.min(VillageMath.obsidianWanted(Villages.headcount(p.village)), wanted(level, p.village));
        if (hand == null || want <= 0) {
            p.pour = null;
            p.pourLook = level.getGameTime() + 600;
            return;
        }
        List<BlockPos> top = new ArrayList<>();
        Set<Long> gone = new HashSet<>();
        if (open(level, o.lava)) { top.add(o.lava); gone.add(o.lava.asLong()); }
        for (int i = 0; i < top.size() && top.size() < 80; i++) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = top.get(i).relative(d);
                if (Math.abs(n.getX() - o.lava.getX()) > RUNS || Math.abs(n.getZ() - o.lava.getZ()) > RUNS) continue;
                if (gone.add(n.asLong()) && Arrived.at(level, n) && open(level, n)) top.add(n);
            }
        }
        top.sort(Comparator.comparingDouble(q -> q.distSqr(o.stand)));
        for (BlockPos q : top) {
            if (o.cells.size() >= want) break;
            level.setBlockAndUpdate(q, Blocks.OBSIDIAN.defaultBlockState());                // (what water makes of a lava source)
            level.sendParticles(ParticleTypes.LARGE_SMOKE, q.getX() + 0.5, q.getY() + 1.1, q.getZ() + 0.5, 4, 0.3, 0.1, 0.3, 0.0);
            o.cells.add(q);
        }
        hand.swing(InteractionHand.MAIN_HAND);
        level.playSound(null, o.lava, SoundEvents.BUCKET_EMPTY, SoundSource.NEUTRAL, 1.0F, 1.0F);
        level.playSound(null, o.lava, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.7F, 2.4F);
        o.poured = true;
        o.tick = level.getGameTime();
        CaveDwellers.LOG.info("[MCA-LAVA] {}: {} poured water on the lava pool at {}: {} obsidian to dig", Villages.name(p.village),
            hand.displayNameCap(), o.lava.toShortString(), o.cells.size());
    }

    /** A block of it for this one, if its pick takes obsidian: gone to, dug at its pick's pace, and the hole stopped where there is lava by it. */
    static boolean digs(ServerLevel level, VillageFolkEntity f, Scouts.Expedition e, CaveDwellers.Party p) {
        Pour o = p.pour;
        if (o == null || !o.poured || o.cells.isEmpty() || f.pickTierCarried() < 4) return false;
        BlockPos b = o.hand.get(f.getUUID());
        if (b == null || !o.cells.contains(b)) {
            b = null;
            BlockPos under = f.blockPosition().below();
            for (BlockPos q : o.cells) {
                if (o.hand.containsValue(q)) continue;
                if (b == null || score(q, under) < score(b, under)) b = q;
            }
            if (b == null) return false;
            o.hand.put(f.getUUID(), b);
            o.dug.put(f.getUUID(), 0);
        }
        BlockState st = level.getBlockState(b);
        boolean lava = CaveDwellers.wetBeside(level, b);
        if (!st.is(Blocks.OBSIDIAN) || lava && f.countCarried(CavePools::rough) == 0) {
            o.cells.remove(b);
            o.hand.remove(f.getUUID());
            return true;
        }
        if (f.getEyePosition().distanceToSqr(Vec3.atCenterOf(b)) > 4.3 * 4.3) {
            if (f.getNavigation().isDone() || f.tickCount - e.walkTick > 60) {
                BlockPos to = CaveDwellers.standBy(level, f, b);
                if (to == null) to = o.stand;
                f.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1.0D);
                e.walkTick = f.tickCount;
            }
            f.hobbyNow = "going after the obsidian";
            return true;
        }
        f.getNavigation().stop();
        CaveDwellers.equipPick(f);
        f.getLookControl().setLookAt(b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5);
        int dug = o.dug.merge(f.getUUID(), 5, Integer::sum);
        if (dug % 10 == 0) {
            f.swing(InteractionHand.MAIN_HAND);
            f.workHit(b);
        }
        f.hobbyNow = "digging obsidian for the gateway";
        if (dug < (CaveDwellers.quick ? 10 : Math.max(10, f.workTicksFor(st)))) return true;
        CaveDwellers.breakOre(level, f, p, b, st, "obsidian");
        if (lava) {
            f.removeMatching(CavePools::rough, 1);
            level.setBlockAndUpdate(b, Blocks.COBBLESTONE.defaultBlockState());
        }
        o.got++;
        o.tick = level.getGameTime();
        o.cells.remove(b);
        o.hand.remove(f.getUUID());
        return true;
    }

    /** The nearest first, and the one under its own feet last. */
    private static double score(BlockPos q, BlockPos under) { return q.distSqr(under) + (q.equals(under) ? 1000 : 0); }

    private static void done(ServerLevel level, CaveDwellers.Party p) {
        Pour o = p.pour;
        p.pour = null;
        p.pourLook = level.getGameTime() + 40;
        p.passed.add(o.lava.asLong());
        if (o.got <= 0) return;
        CaveDwellers.LOG.info("[MCA-LAVA] {}: the cave team has {} obsidian out of the lava pool at {}", Villages.name(p.village), o.got, o.lava.toShortString());
        Villages.tell(p.village, level.getDayTime() / 24000L, "the cave team put water on a lava pool and dug " + o.got + " obsidian out of it, for the gateway");
    }
}
