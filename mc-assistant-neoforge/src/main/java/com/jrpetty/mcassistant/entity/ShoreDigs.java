package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [dig448] The town's sand for its glass and clay for its bricks, dug where they lie by a hand that walks there. The smelter used to have them out of the
 * river's bed from where it stood at its furnace, a hundred blocks off and round two corners: a hole in the beach, and nobody there. Now somebody
 * goes, digs a load at the water's edge (the water closes over the hole; dry sand is shaved a layer at a time, never a pit), and carries it home to
 * the stores, where the smelter finds it (Links.sand, Links.clay).
 */
public final class ShoreDigs {

    private ShoreDigs() {}

    /** What is dug for: how many blocks of it to a load, and how much of it lying in the stores is enough to be going on with. */
    enum Kind {
        SAND(16, 16), CLAY(8, 16),
        /** [earth477] Earth for the town's holes and its square's floor: shaved off a rise outside the town, one layer, over more earth. */
        EARTH(16, 24);

        final int load, enough;

        Kind(int load, int enough) { this.load = load; this.enough = enough; }

        String works() { return "shore/" + name().toLowerCase(java.util.Locale.ROOT); }

        boolean is(BlockState s) {
            return switch (this) {
                case CLAY -> s.is(Blocks.CLAY);
                case EARTH -> s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT);
                case SAND -> s.is(Blocks.SAND) || s.is(Blocks.RED_SAND);
            };
        }

        boolean is(ItemStack s) {
            return switch (this) {
                case CLAY -> s.is(Items.CLAY_BALL);
                case EARTH -> s.is(Items.DIRT);
                case SAND -> s.is(Items.SAND) || s.is(Items.RED_SAND);
            };
        }

        /** What one block of it gives. */
        ItemStack gives(BlockState s) {
            return this == CLAY ? new ItemStack(Items.CLAY_BALL, 4) : new ItemStack(this == EARTH ? Items.DIRT : s.getBlock().asItem());
        }
    }

    /** With a load brought, or none to be found: this long before the next is thought of. */
    private static final long NEXT = 600L, NONE = 6000L;
    /** From the bank: this far to a side, and so deep under the water, can a shovel get it. */
    private static final int ARM = 5, DEEP = 3;

    private record Want(UUID town, Kind kind) {}

    private static final Map<Want, BlockPos> AT = new ConcurrentHashMap<>();
    private static final Map<Want, Long> AGAIN = new ConcurrentHashMap<>();
    /** [glass456] What the hand at the bank has dug of its load so far. */
    private static final Map<Want, Integer> DUG = new ConcurrentHashMap<>();
    /** [glass456] The load when the town wants a deal of it: dug sixteen after sixteen, not sixteen for a day's walk. */
    private static final int BIG_LOAD = 64, A_DEAL = 32;

    /** How much more of it the town wants than it has, sand and glass both counted. */
    private static int lack(ServerLevel level, UUID id, Kind k) {
        if (k == Kind.EARTH) return InputWants.wanted(id, Items.DIRT) - Market.stock(level, id, k::is);      // [earth477]
        return k == Kind.CLAY ? 0 : Masonry.glassWanted(level, id) - Market.stock(level, id, k::is);
    }

    public static void resetForTests() {
        AT.clear();
        AGAIN.clear();
        DUG.clear();
    }

    /** From the town's round, by day. */
    static void tick(ServerLevel level, Villages.Village v) {
        long t = level.getDayTime() % 24000L;
        if (t < 1000L || t > 10000L || !com.jrpetty.mcassistant.AssistantConfig.villageReshapeLand()) return;      // the land may be the player's
        for (Kind k : Kind.values()) tick(level, v, k);
    }

    private static void tick(ServerLevel level, Villages.Village v, Kind k) {
        UUID id = v.id();
        long now = level.getGameTime();
        Want w = new Want(id, k);
        BlockPos at = AT.get(w);
        if (at == null) {
            long again = AGAIN.getOrDefault(w, 0L);
            if (now < again && again - now <= NONE) return;
            AGAIN.put(w, now + NEXT);
            if (!wanted(level, v, k)) return;
            Reach walk = Reach.of(level, id, v.centre());
            if (walk == null) return;                                           // [sand457] its ground still coming in: soon again, not in half a day
            at = bank(level, v, k, walk);
            com.mojang.logging.LogUtils.getLogger().info("[MCA-SHORE] {}: {} wanted ({} short): {}", Villages.name(id), k.name().toLowerCase(java.util.Locale.ROOT),
                lack(level, id, k), at == null ? "none to be got at" : "to be dug at " + at.toShortString());
            if (at == null) { AGAIN.put(w, now + NONE); return; }
            AT.put(w, at);
        }
        if (!Arrived.at(level, at)) return;
        if (!TownJobs.atWork(level, v, k.works(), at, switch (k) {
                case CLAY -> "digging clay out of the bank";
                case EARTH -> "digging earth for the town's holes";
                case SAND -> "digging sand by the water";
            })) {
            if (TownJobs.outOfTheWay(id, k.works(), at, now)) { AT.remove(w); DUG.remove(w); }
            return;
        }
        int dug = 0;
        ItemStack got = ItemStack.EMPTY;
        for (BlockPos q : BlockPos.withinManhattan(at, ARM, DEEP + 2, ARM)) {
            if (dug >= k.load) break;
            BlockPos p = q.immutable();
            BlockState st = level.getBlockState(p);
            if (!k.is(st) || !mayDig(level, v, p, at.getY())) continue;
            ItemStack one = k.gives(st);
            level.setBlock(p, level.getBlockState(p.above()).is(Blocks.WATER) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
            if (got.isEmpty()) got = Mint.make(Mint.Reason.HARVEST, one);
            else if (ItemStack.isSameItemSameComponents(got, one)) got.grow(Mint.make(Mint.Reason.HARVEST, one).getCount());
            else Crafts.store(level, v, Mint.make(Mint.Reason.HARVEST, one));
            dug++;
        }
        // [glass456] On with it till the load is made up, or the bank has no more; then the next, sooner while the town wants a deal of it.
        int all = DUG.merge(w, dug, Integer::sum), lack = lack(level, id, k);
        if (dug < k.load || all >= (lack > A_DEAL || all > k.load ? BIG_LOAD : k.load)) {
            com.mojang.logging.LogUtils.getLogger().info("[MCA-SHORE] {}: {} blocks of {} dug at {}", Villages.name(id), all, k.name().toLowerCase(java.util.Locale.ROOT), at.toShortString());
            AT.remove(w);
            DUG.remove(w);
            AGAIN.put(w, now + (lack - dug > A_DEAL ? NEXT / 6 : NEXT));
        }
        if (dug == 0) return;
        int n = got.getCount();
        Crafts.store(level, v, got);
        VillageFolkEntity f = TownJobs.handAt(level, id, k.works());
        if (f == null) return;
        f.swing(InteractionHand.MAIN_HAND);
        f.brain("dug " + n + (k == Kind.CLAY ? " clay out of the bank for bricks" : k == Kind.EARTH ? " earth for the town's holes" : " sand by the water for glass"));
        if (level.getRandom().nextInt(3) != 0) return;
        FolkTalk.speak(f, k == Kind.EARTH
            ? FolkTalk.pick(level.getRandom(), "Digging one hole to fill another. Somebody thought of that.", "This goes under the square. Nobody'll ever thank me for it.",
                "Good soil, this. Wasted on a pothole.", "The hill won't miss it.", "You'd think a town would have more earth in it.",
                "A barrowload at a time. That's how you move a hill.")
            : k == Kind.CLAY
            ? FolkTalk.pick(level.getRandom(), "Good clay down there. That's bricks, that is.", "Muddy work, but the builders want their bricks.",
                "I'll be finding this under my nails till spring.", "It lets go in the end. You just have to want it more.",
                "Grey, wet and heavy. And the clay's no better.", "One day this is a chimney.")
            : FolkTalk.pick(level.getRandom(), "Somebody's window, this.", "Half of it's in my boots.", "You dig a beach once and it's in the bread for a week.",
                "The smelter wants it. The smelter can come and help, next time.", "Sand. There's always more of it than you thought, till you need it.",
                "That'll do for a pane or two."));
    }

    /** Is the town short of what this is fired into, or a firm of it short of the stuff itself, with little of it in the stores? */
    private static boolean wanted(ServerLevel level, Villages.Village v, Kind k) {
        UUID id = v.id();
        int there = Market.stock(level, id, k::is);
        if (k == Kind.EARTH) return there < k.enough && InputWants.wanted(id, Items.DIRT) > there;            // [earth477]
        if (InputWants.wanted(id, k == Kind.CLAY ? Items.CLAY_BALL : Items.SAND) > there) return true;       // [supply] a glassworks' or a potter's
        if (k == Kind.SAND && there < 2 * BIG_LOAD && lack(level, id, k) > A_DEAL) return true;                 // [glass456]
        return there < k.enough && (k == Kind.CLAY ? Masonry.shortOf(level, v, Items.BRICKS) > 0 : Masonry.glassShort(level, id));
    }

    /** May this block of it be dug: out past the town's own ground, nobody's building or placing, and no hole left where it was. */
    private static boolean mayDig(ServerLevel level, Villages.Village v, BlockPos p, int stand) {
        return cant(level, v, p, stand) == null;
    }

    /** [why486] Why this block may not be dug (null: it may), for the log: a town that could walk to five hundred columns of sand had "none to be got at". */
    @Nullable
    private static String cant(ServerLevel level, Villages.Village v, BlockPos p, int stand) {
        UUID id = v.id();
        if (p.getY() < stand - DEEP - 1 || p.getY() > stand) return "too high or too deep to reach";
        if (!level.getBlockState(p.below()).isSolid()) return "nothing under it";
        BlockState over = level.getBlockState(p.above());
        if (EARTHY.is(level.getBlockState(p))) {
            // [earth477] Open to the sky (or under no more than grass), over more earth, so no rock is laid bare; off the top of the ground only,
            // dry, out of no hollow, and by no water, road, tilled field or anything built.
            if (!over.isAir() && !(over.canBeReplaced() && over.getFluidState().isEmpty()) || p.getY() < stand - 1
                || !EARTHY.is(level.getBlockState(p.below())) || p.getY() < level.getChunkSource().getGenerator().getSeaLevel() || sunk(level, p)) return "no spare earth";
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-2, -1, -2), p.offset(2, 1, 2))) {
                BlockState s = level.getBlockState(q);
                if (!s.getFluidState().isEmpty() || s.is(Blocks.DIRT_PATH) || s.is(Blocks.FARMLAND) || s.hasBlockEntity()
                    || !s.isAir() && !s.canBeReplaced() && !Terraform.natural(s)) return "by something";
            }
        } else if (over.is(Blocks.WATER)) {
            // A bed with water over it and nothing open beside it: the water only fills the hole.
            for (Direction d : Direction.Plane.HORIZONTAL) if (level.getBlockState(p.relative(d)).isAir()) return "water would run off";
        } else {
            // Dry sand only, open to the sky, and only what is as high as the ground the hand stands on: one layer off the beach, all over.
            // [sand457] (It went by the columns beside, the wrong way about: a cell next to one dug was left and the hole itself dug deeper, and a
            // beach was done with after a dozen narrow pits.)
            if (!over.isAir() || level.getBlockState(p).is(Blocks.CLAY) || p.getY() < stand - 1) return "covered, or below the stand";
            // [sand458] Nor below the line of the water, nor out of a hollow: the next load was dug standing in the last one's place, a layer
            // lower each time, and one spot on the beach went down four deep while the sand beside it lay untouched.
            if (p.getY() < level.getChunkSource().getGenerator().getSeaLevel()) return "below the water line";
            if (hollow(level, p)) return "in a hollow";
        }
        return PlayerBlocks.placed(level, p) ? "a player's" : Land.inABuilding(id, p) ? "under a building" : TownDigs.inTownGround(level, id, v.centre(), p, 0) ? "the town's ground"
            : VanillaVillages.theirs(level, p) ? "a villagers' village's" : Borders.theirs(id, level, p) ? "another town's" : null;
    }

    private static final Kind EARTHY = Kind.EARTH;

    /** [earth477] Would the ground be a pit without this: does it stand higher right beside it, or somewhere within a few steps on three sides or all four? */
    private static boolean sunk(ServerLevel level, BlockPos p) {
        int up = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (int i = 1; i <= ARM + 2; i++) {
                int x = p.getX() + d.getStepX() * i, z = p.getZ() + d.getStepZ() * i;
                LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                if (chunk == null || chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x & 15, z & 15) <= p.getY()) continue;
                if (i == 1) return true;
                up++;
                break;
            }
        }
        return up >= 3;
    }

    /** [earth477] Earth is fetched this much further for a rise to take it off, before a level meadow is dug. */
    private static final int FOR_A_RISE = 48;

    /** [earth477] Does the ground fall away from here on some side, a few steps off? */
    private static boolean rise(ServerLevel level, BlockPos p) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos q = p.relative(d, ARM + 2);
            LevelChunk chunk = level.getChunkSource().getChunkNow(q.getX() >> 4, q.getZ() >> 4);
            if (chunk != null && chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, q.getX() & 15, q.getZ() & 15) < p.getY()) return true;
        }
        return false;
    }

    /** [sand458] Does the ground stand higher than this on three sides of it or all four, a few steps off? */
    private static boolean hollow(ServerLevel level, BlockPos p) {
        int up = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos q = p.relative(d, ARM + 2);
            LevelChunk chunk = level.getChunkSource().getChunkNow(q.getX() >> 4, q.getZ() >> 4);
            if (chunk != null && chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, q.getX() & 15, q.getZ() & 15) > p.getY()) up++;
        }
        return up >= 3;
    }

    /** The nearest bank the town can walk to with some of it in reach of a shovel, out past the ground the town will build on. */
    @Nullable
    private static BlockPos bank(ServerLevel level, Villages.Village v, Kind k, Reach walk) {
        BlockPos c = v.centre(), best = null;
        int from = TownDigs.PLAN_REACH + TownDigs.MARGIN + 1, to = Math.max(Villages.townReach(v.id()), from) + PAST;
        int seen = 0, far = 0;                                                  // [sand457] for the log: what there is of it, and what nobody can walk to
        double near = Double.MAX_VALUE;
        Map<String, Integer> why = new java.util.TreeMap<>();                   // [why486]
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int cx = c.getX() - to >> 4; cx <= c.getX() + to >> 4; cx++) {
            for (int cz = c.getZ() - to >> 4; cz <= c.getZ() + to >> 4; cz++) {
                double mx = (cx << 4) + 8 - c.getX(), mz = (cz << 4) + 8 - c.getZ();
                if (Math.sqrt(mx * mx + mz * mz) - 12 > near) continue;
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (int i = 0; i < 128; i++) {                                 // every other column, as on a chessboard: a pond a block across is found
                    int lx = i >> 3, lz = (i & 7) * 2 + (lx & 1), x = (cx << 4) + lx, z = (cz << 4) + lz;
                    int out = Math.max(Math.abs(x - c.getX()), Math.abs(z - c.getZ()));
                    if (out < from || out > to) continue;
                    m.set(x, chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, lx, lz), z);
                    if (!k.is(chunk.getBlockState(m))) continue;
                    double d = Math.sqrt(Visitors.flat(m, c)) + (k == Kind.EARTH && !rise(level, m) ? FOR_A_RISE : 0);
                    seen++;
                    if (d >= near) continue;
                    if (!walk.reaches(m, ARM - 1)) { far++; continue; }
                    BlockPos stand = walk.nearest(m, 0, ARM - 1);
                    String not = stand == null ? "nowhere to stand" : cant(level, v, m.immutable(), stand.getY());
                    if (not != null) { why.merge(not, 1, Integer::sum); continue; }
                    near = d;
                    best = stand;
                }
            }
        }
        if (best == null) com.mojang.logging.LogUtils.getLogger().info("[MCA-SHORE] {}: {} columns of {} looked at from {} to {} out, {} past any walk{}",
            Villages.name(v.id()), seen, k.name().toLowerCase(java.util.Locale.ROOT), from, to, far, why.isEmpty() ? "" : ", the others " + why);
        return best;
    }

    /** [sand457] Looked for this far past the town's own ground. */
    private static final int PAST = 112;

    /** Tests: this town's round now, whatever the hour. */
    public static void tickForTests(ServerLevel level, Villages.Village v) { for (Kind k : Kind.values()) tick(level, v, k); }
}
