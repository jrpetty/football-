package com.jrpetty.mcassistant.gametest;

import com.jrpetty.mcassistant.entity.AssistantEntity;
import com.jrpetty.mcassistant.entity.Eyesores;
import com.jrpetty.mcassistant.entity.PlayerBlocks;
import com.jrpetty.mcassistant.entity.TownMine;
import com.jrpetty.mcassistant.entity.VillageBoards;
import com.jrpetty.mcassistant.entity.VillageFolkEntity;
import com.jrpetty.mcassistant.entity.Villages;
import com.jrpetty.mcassistant.entity.WorkZone;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.VanillaGameEvent;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [tidy6] A town's mess counted by an onlooker, independent of the town's own eyesore walk (Eyesores): every column
 * of its ground within its reach looked at, building lots and sites going up, the fields, the mine and the square's
 * fittings left out, and what it finds set down by kind, with where (the core, a street, a worker's ground) and who
 * last broke or set a block there (the folk's block events, heard as the game hears them).
 */
final class MessCensus {

    private MessCensus() {}

    enum Cat {
        HOLE("holes 1-3 deep"), PIT("open pits 4+ deep"), BARE("bare dirt in the turf"), PILLAR("pillars"), FLOATING("floating blocks"),
        STRAY("stray single blocks"), SCAFFOLD("scaffolding"), ITEMS("items lying 2+ min"), TORCH("torches on the ground"),
        LEAVES("floating leaves"), STUMP("stumps and crownless trunks"), SAPLING("saplings in streets"), WATER("water spills"),
        LAVA("lava"), WORN("worn mud paths");

        final String words;

        Cat(String words) {
            this.words = words;
        }
    }

    record Find(Cat cat, BlockPos pos, boolean core, String where, String who) {
        /** On ground the town's plain is still levelling (its cuts and fills under way: work in hand, not left). */
        boolean levelling() {
            return where.contains("levelling");
        }
    }

    static final class Result {
        final List<Find> finds = new ArrayList<>();
        final Map<Cat, Integer> all = new EnumMap<>(Cat.class), core = new EnumMap<>(Cat.class), fringe = new EnumMap<>(Cat.class);

        void add(Find f) {
            finds.add(f);
            all.merge(f.cat(), 1, Integer::sum);
            if (f.core()) core.merge(f.cat(), 1, Integer::sum);
            if (f.where().startsWith("fringe")) fringe.merge(f.cat(), 1, Integer::sum);
        }

        /** Within the town as it stands (the growth line's fringe left out). */
        int town(Cat c) {
            return all(c) - fringe.getOrDefault(c, 0);
        }

        /** Finds in the core left by nobody at work on them (the plain's ground still being levelled aside). */
        int coreLeft(Cat c) {
            int n = 0;
            for (Find f : finds) if (f.cat() == c && f.core() && !f.levelling()) n++;
            return n;
        }

        int levelling() {
            int n = 0;
            for (Find f : finds) if (f.levelling()) n++;
            return n;
        }

        int all(Cat c) {
            return all.getOrDefault(c, 0);
        }

        int core(Cat c) {
            return core.getOrDefault(c, 0);
        }

        String line() {
            StringBuilder sb = new StringBuilder();
            for (Cat c : Cat.values()) sb.append(c.name().toLowerCase()).append(' ').append(all(c)).append('/').append(town(c)).append('/').append(core(c)).append("  ");
            return sb.toString().trim();
        }
    }

    // ------------------------------------------------------------------ who broke what

    /** The last folk block events by column: "task: what it was doing" and when. */
    private static final Map<Long, String> WHO = new HashMap<>();
    private static UUID listening;
    /** Water and lava the ground had when the town was founded (its ponds, running off the slopes): the world's, not a spill. */
    private static final java.util.Set<Long> NATURAL = new java.util.HashSet<>();

    /** The water and lava in this count, and all the ground's for so far round, are the world's own: never counted again. */
    static void natural(ServerLevel level, BlockPos c, int far, Result r) {
        for (int x = c.getX() - far; x <= c.getX() + far; x++) {
            for (int z = c.getZ() - far; z <= c.getZ() + far; z++) {
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                BlockPos t = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
                if (!level.getFluidState(t).isEmpty()) NATURAL.add(col(x, z));
            }
        }
        for (Find f : r.finds) if (f.cat() == Cat.WATER || f.cat() == Cat.LAVA) NATURAL.add(col(f.pos().getX(), f.pos().getZ()));
        r.finds.removeIf(f -> f.cat() == Cat.WATER || f.cat() == Cat.LAVA);
        r.all.remove(Cat.WATER); r.all.remove(Cat.LAVA); r.core.remove(Cat.WATER); r.core.remove(Cat.LAVA);
        r.fringe.remove(Cat.WATER); r.fringe.remove(Cat.LAVA);
    }

    /** Within a few blocks of the world's own water (a pond's water runs on down the slope it was laid on). */
    private static boolean natural(int x, int z) {
        for (int ox = -4; ox <= 4; ox++) for (int oz = -4; oz <= 4; oz++) if (NATURAL.contains(col(x + ox, z + oz))) return true;
        return false;
    }

    static void listen(UUID village) {
        WHO.clear();
        TORCHES.clear();
        SET.clear();
        NATURAL.clear();
        listening = village;
    }

    static void stop() {
        listening = null;
        WHO.clear();
        SET.clear();
    }

    /** From the game event bus: a folk breaking or setting a block (destroyBlock, the game's own placing). */
    static void heard(VanillaGameEvent e) {
        if (listening == null) return;
        if (!(e.getContext().sourceEntity() instanceof VillageFolkEntity f)) return;
        String ev = e.getVanillaEvent().unwrapKey().map(k -> k.location().getPath()).orElse("?");
        if (!ev.equals("block_destroy") && !ev.equals("block_place")) return;
        BlockPos p = BlockPos.containing(e.getEventPosition());
        WHO.put(col(p.getX(), p.getZ()), (ev.equals("block_destroy") ? "broke" : "set") + " by " + f.stationTask() + " ("
            + trim(f.brainNoteForBooks()) + ") @" + e.getLevel().getGameTime());
    }

    /** Who set the torches, and who took blocks out of the ground, by the code that did it (the first of the mod's frames). */
    private static final Map<String, Integer> TORCHES = new HashMap<>();
    private static final Map<Long, String> SET = new HashMap<>();
    private static BlockPos heart;
    private static int far;

    static void place(BlockPos heartAt, int reach) {
        heart = heartAt;
        far = reach;
    }

    /** From the game's neighbour notices (any block set with its neighbours told): a torch set, or a block taken out. */
    static void noticed(net.neoforged.neoforge.event.level.BlockEvent.NeighborNotifyEvent e) {
        if (listening == null || heart == null) return;
        BlockPos p = e.getPos();
        if (Math.max(Math.abs(p.getX() - heart.getX()), Math.abs(p.getZ() - heart.getZ())) > far) return;
        BlockState st = e.getState();
        boolean torch = st.is(Blocks.TORCH);
        if (!torch && !st.isAir()) return;
        String by = caller();
        if (torch) TORCHES.merge(by, 1, Integer::sum);
        SET.put(col(p.getX(), p.getZ()), (torch ? "torch set by " : "block taken out by ") + by);
    }

    private static String caller() {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (StackTraceElement f : Thread.currentThread().getStackTrace()) {
            String c = f.getClassName();
            if (!c.startsWith("com.jrpetty.mcassistant") || c.contains("gametest")) continue;
            if (n > 0) sb.append(" < ");
            sb.append(c.substring(c.lastIndexOf('.') + 1)).append('.').append(f.getMethodName());
            if (++n >= 3) break;
        }
        return n == 0 ? "the game" : sb.toString();
    }

    /** The torch setters so far, most first. */
    static String torchSetters() {
        List<Map.Entry<String, Integer>> l = new ArrayList<>(TORCHES.entrySet());
        l.sort((a, b) -> b.getValue() - a.getValue());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < l.size() && i < 6; i++) sb.append(l.get(i).getValue()).append("x ").append(l.get(i).getKey()).append("; ");
        return sb.toString();
    }

    private static String trim(String s) {
        if (s == null) return "";
        return s.length() > 70 ? s.substring(0, 70) : s;
    }

    private static long col(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private static String who(BlockPos p) {
        for (int r = 0; r <= 1; r++) {
            for (int ox = -r; ox <= r; ox++) {
                for (int oz = -r; oz <= r; oz++) {
                    String w = WHO.get(col(p.getX() + ox, p.getZ() + oz));
                    if (w != null) return w;
                }
            }
        }
        for (int r = 0; r <= 1; r++) {
            for (int ox = -r; ox <= r; ox++) {
                for (int oz = -r; oz <= r; oz++) {
                    String w = SET.get(col(p.getX() + ox, p.getZ() + oz));
                    if (w != null) return w;
                }
            }
        }
        return "nobody heard";
    }

    // ------------------------------------------------------------------ the count

    static Result count(ServerLevel level, Villages.Village v) {
        UUID id = v.id();
        BlockPos c = v.centre();
        int built = Villages.townReach(id);
        int reach = Math.max(built, com.jrpetty.mcassistant.entity.Quarry.growthReach(id));   // out to the growth line
        int side = 2 * reach + 1;
        boolean[] kept = new boolean[side * side];
        boolean[] work = new boolean[side * side];
        for (Ledger.Building b : Ledger.buildings(id)) {
            int[] h = Eyesores.half(b.structure(), b.facing());
            box(kept, reach, b.anchor().getX() - c.getX(), b.anchor().getZ() - c.getZ(), h[0] + 1, h[1] + 1);
        }
        for (Map.Entry<String, Villages.Site> e : Villages.sitesOf(id).entrySet()) {
            int[] h = Eyesores.half(e.getKey(), e.getValue().facing());
            BlockPos a = e.getValue().anchor();
            box(kept, reach, a.getX() - c.getX(), a.getZ() - c.getZ(), h[0] + 2, h[1] + 2);
        }
        for (TownPlan.Lot l : TownPlan.squareSpots()) box(kept, reach, l.x(), l.z(), l.halfAcross() + 1, l.halfDeep() + 1);
        BlockPos board = VillageBoards.boardOf(id);
        if (board != null) box(kept, reach, board.getX() - c.getX(), board.getZ() - c.getZ(), 2, 2);
        box(kept, reach, 0, 0, 1, 1);
        // [sports6] The games' grounds as the town claimed them (a goal's bar over its mouth is no floating block).
        for (com.jrpetty.mcassistant.entity.SiteClaims.Claim cl : com.jrpetty.mcassistant.entity.SportVenues.claimsOf(id)) {
            box(kept, reach, (cl.x0() + cl.x1()) / 2 - c.getX(), (cl.z0() + cl.z1()) / 2 - c.getZ(), (cl.x1() - cl.x0() + 1) / 2, (cl.z1() - cl.z0() + 1) / 2);
        }
        Map<Integer, String> zoneTask = new HashMap<>();
        for (AssistantEntity a : Villages.folkOf(id)) {
            WorkZone z = a.workZone();
            if (z == null || !(a instanceof VillageFolkEntity f)) continue;
            for (int x = z.min().getX(); x <= z.max().getX(); x++) {
                for (int zz = z.min().getZ(); zz <= z.max().getZ(); zz++) {
                    int dx = x - c.getX(), dz = zz - c.getZ();
                    if (Math.abs(dx) > reach || Math.abs(dz) > reach) continue;
                    int i = (dz + reach) * side + dx + reach;
                    work[i] = true;
                    zoneTask.putIfAbsent(i, f.stationTask().name());
                }
            }
        }
        Eyesores.walkNow(level, v);                                   // the town's own walk, to say whether it sees the spot
        Eyesores.step(level, v, 1);                                   // (and its ground marked off again for the asking)
        Result r = new Result();
        int coreR = TownPlan.RING + TownPlan.PERIOD;
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                int i = (dz + reach) * side + dx + reach;
                if (kept[i] || Villages.onFarmland(id, dx, dz, 0, 0)) continue;
                int x = c.getX() + dx, z = c.getZ() + dz;
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                int y = top(level, x, z);
                if (Math.abs(y - c.getY()) > 16) continue;
                BlockPos at = new BlockPos(x, y, z);
                if (TownMine.inMine(id, at)) continue;
                boolean street = TownPlan.isStreet(dx, dz) || TownPlan.isSquare(dx, dz);
                boolean core = Math.max(Math.abs(dx), Math.abs(dz)) <= coreR;
                Cat cat = classify(level, at, street);
                if (cat == null) continue;
                if ((cat == Cat.WATER || cat == Cat.LAVA) && natural(x, z)) continue;
                // A torch on ground the town keeps for something (the square's lamps where its dressing stands, a
                // building's own by its door) is a fitting, not litter.
                if (cat == Cat.TORCH && !Eyesores.open(id, dx, dz)) continue;
                if (cat == Cat.SAPLING && (TownPlan.isSquare(dx, dz) || !Eyesores.open(id, dx, dz))) continue;   // the square's greens are its own
                String where = (Math.max(Math.abs(dx), Math.abs(dz)) > built ? "fringe " : "") + (street ? "street" : "open") + (work[i] ? ", " + zoneTask.get(i) + "'s ground" : "") + " d" + Math.max(Math.abs(dx), Math.abs(dz))
                    + (Eyesores.open(id, dx, dz) ? "" : ", kept off the tidy walk") + ", on " + name(level.getBlockState(at))
                    + (com.jrpetty.mcassistant.entity.TownPlain.waits(id, x, z, x, z, false) ? ", the plain still levelling" : "");
                r.add(new Find(cat, cat == Cat.LEAVES ? leavesAt(level, x, z) : at, core, where, who(at)));
            }
        }
        // Items lying two minutes and more on the town's open ground.
        AABB box = new AABB(c.getX() - reach, c.getY() - 16, c.getZ() - reach, c.getX() + reach + 1, c.getY() + 24, c.getZ() + reach + 1);
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, box, e -> e.getAge() >= 2400)) {
            int dx = e.getBlockX() - c.getX(), dz = e.getBlockZ() - c.getZ();
            boolean core = Math.max(Math.abs(dx), Math.abs(dz)) <= coreR;
            r.add(new Find(Cat.ITEMS, e.blockPosition(), core, e.getItem().getHoverName().getString() + " x" + e.getItem().getCount()
                + " age " + e.getAge() / 20 + "s d" + Math.max(Math.abs(dx), Math.abs(dz)), who(e.blockPosition())));
        }
        return r;
    }

    private static void box(boolean[] kept, int reach, int cx, int cz, int hx, int hz) {
        int side = 2 * reach + 1;
        for (int x = cx - hx; x <= cx + hx; x++) {
            for (int z = cz - hz; z <= cz + hz; z++) {
                if (Math.abs(x) > reach || Math.abs(z) > reach) continue;
                kept[(z + reach) * side + x + reach] = true;
            }
        }
    }

    private static String name(BlockState st) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
    }

    static int top(ServerLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
    }

    private static BlockPos leavesAt(ServerLevel level, int x, int z) {
        return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
    }

    private static boolean rough(BlockState st) {
        return Eyesores.rough(st) || st.is(BlockTags.PLANKS) || st.is(Blocks.SANDSTONE) || st.is(Blocks.CLAY);
    }

    private static Cat classify(ServerLevel level, BlockPos at, boolean street) {
        int x = at.getX(), y = at.getY(), z = at.getZ();
        int withLeaves = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
        if (withLeaves > y) {
            BlockState l = level.getBlockState(new BlockPos(x, withLeaves, z));
            if (l.getBlock() instanceof LeavesBlock && !l.getValue(LeavesBlock.PERSISTENT) && l.getValue(LeavesBlock.DISTANCE) >= 7) return Cat.LEAVES;
        }
        if (PlayerBlocks.placed(level, at)) return null;
        BlockState st = level.getBlockState(at), above = level.getBlockState(at.above());
        if (!st.getFluidState().isEmpty()) {
            if (st.getFluidState().is(FluidTags.LAVA)) return Cat.LAVA;
            if (st.is(Blocks.WATER)) {
                if (!st.getFluidState().isSource()) return Cat.WATER;                     // running water: a spill
                int wet = 0;
                for (Direction d : Direction.Plane.HORIZONTAL) if (level.getFluidState(at.relative(d)).is(FluidTags.WATER)) wet++;
                if (wet <= 1 && !level.getFluidState(at.below()).is(FluidTags.WATER)) return Cat.WATER;
            }
            return null;
        }
        if (st.is(Blocks.SCAFFOLDING)) return Cat.SCAFFOLD;
        if (street && above.is(BlockTags.SAPLINGS)) return Cat.SAPLING;
        if (st.is(BlockTags.LOGS) && st.hasProperty(RotatedPillarBlock.AXIS) && st.getValue(RotatedPillarBlock.AXIS) == Direction.Axis.Y) {
            int base = y;
            while (base > y - 12 && level.getBlockState(new BlockPos(x, base - 1, z)).is(BlockTags.LOGS)) base--;
            BlockState ground = level.getBlockState(new BlockPos(x, base - 1, z));
            if (ground.is(BlockTags.DIRT) || Eyesores.bare(ground)) {
                boolean crown = false, built = false;
                for (BlockPos p : BlockPos.betweenClosed(x - 2, y - 1, z - 2, x + 2, y + 3, z + 2)) {
                    if (level.getBlockState(p).getBlock() instanceof LeavesBlock) { crown = true; break; }
                }
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockState side = level.getBlockState(at.relative(d));
                    if (!side.isAir() && !side.canBeReplaced() && !(side.getBlock() instanceof LeavesBlock)) built = true;
                }
                if (!crown && !built) return Cat.STUMP;
            }
            return null;
        }
        if (above.is(Blocks.TORCH) && !st.is(BlockTags.FENCES) && !st.is(BlockTags.WALLS) && !PlayerBlocks.placed(level, at.above())) return Cat.TORCH;
        int max4 = Integer.MIN_VALUE, min4 = Integer.MAX_VALUE, below4 = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int t = top(level, x + d.getStepX(), z + d.getStepZ());
            max4 = Math.max(max4, t);
            min4 = Math.min(min4, t);
            if (t == y - 1) below4++;
        }
        if (rough(st)) {
            if (y - max4 >= 2) {
                int h = y;
                while (h > max4 && rough(level.getBlockState(new BlockPos(x, h, z)))) h--;
                if (h <= max4) return Cat.PILLAR;
            }
            if (level.getBlockState(at.below()).canBeReplaced() && y - max4 >= 1) return Cat.FLOATING;
            if (below4 == 4 && !st.is(Blocks.GRASS_BLOCK)) return Cat.STRAY;
        } else if (!st.isAir() && level.getBlockState(at.below()).isAir() && level.getBlockState(at.below(2)).isAir() && y - max4 >= 2
                && !st.is(BlockTags.LEAVES)) {
            return Cat.FLOATING;
        }
        int[] h8 = new int[8];
        int k = 0;
        for (int ox = -1; ox <= 1; ox++) for (int oz = -1; oz <= 1; oz++) if (ox != 0 || oz != 0) h8[k++] = top(level, x + ox, z + oz);
        java.util.Arrays.sort(h8);
        int depth = Math.min(h8[3], min4) - y;
        if (depth >= 4) return Cat.PIT;
        if (depth >= 1) return Cat.HOLE;
        if (!street && (st.is(Blocks.COARSE_DIRT) || st.is(Blocks.MUD) || st.is(Blocks.PACKED_MUD))) return Cat.WORN;
        if (!street && (st.is(Blocks.DIRT) || st.is(Blocks.ROOTED_DIRT)) && above.isAir()) return Cat.BARE;
        return null;
    }

    /** Why the town's crew has not seen to the core's finds: whether its walk lists them, and whether its gate lets it. */
    static void why(ServerLevel level, Villages.Village v, Result r, String tag) {
        Eyesores.Walk w = Eyesores.last(v.id());
        int shown = 0;
        for (Find f : r.finds) {
            if (!f.core() || f.cat() == Cat.ITEMS || shown++ >= 6) continue;
            String listed = "not on the walk";
            if (w != null) {
                for (Eyesores.Spot s : w.spots) {
                    if (s.pos().getX() == f.pos().getX() && s.pos().getZ() == f.pos().getZ()) { listed = "on the walk as " + s.kind() + " (still " + Eyesores.still(level, v, s) + ")"; break; }
                }
            }
            BlockPos up = f.pos().above();
            Kit.log(tag + "   WHY " + f.cat() + " " + f.pos().toShortString() + ": " + listed + "; gate " + com.jrpetty.mcassistant.entity.TownBlocks.zone(level, v, up)
                + " tidy " + com.jrpetty.mcassistant.entity.TownBlocks.allows(level, v, up, com.jrpetty.mcassistant.entity.TownBlocks.Why.TIDY)
                + ", plain waits " + com.jrpetty.mcassistant.entity.TownPlain.waits(v.id(), f.pos().getX(), f.pos().getZ(), f.pos().getX(), f.pos().getZ(), false));
        }
    }

    /** The census into the log: the counts, then the first so many of each kind with where and who. */
    static void log(String tag, String label, Result r) {
        Kit.log(tag + " " + label + " MESS growth-line/town/core: " + r.line());
        Map<Cat, Integer> shown = new EnumMap<>(Cat.class);
        List<Find> order = new ArrayList<>(r.finds);
        order.sort(java.util.Comparator.comparingInt((Find f) -> f.core() ? 0 : f.where().startsWith("fringe") ? 2 : 1));   // the core first
        for (Find f : order) {
            int n = shown.merge(f.cat(), 1, Integer::sum);
            if (n > 5) continue;
            Kit.log(tag + " " + label + "   " + f.cat() + " " + f.pos().toShortString() + " [" + f.where() + "] " + f.who());
        }
    }
}
