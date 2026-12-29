package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BedBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * [home95] A house a player built with their own hands, put on the town's books.
 *
 * <p>Stand in it and register it: walls, a roof, a door and a bed are what make it a house. It is then the player's as one
 * bought from the town is ({@link Homes.Tenure#PLAYER}): their family lives in it, it can be let or sold, and it counts. It
 * is no drawing of the town's, so nothing is ever built, grown or put right in it: what it is, is the space inside its walls
 * (kept with the town's books, PropertyBook "ownhomes").
 */
public final class OwnHomes {

    private OwnHomes() {}

    /** What it is on the homes' books. */
    static final String HOUSE = "ownhouse";
    /** The most room a house may have (cells of air), the least floor, and how far it may run from where the player stands. */
    static final int MOST = 6000, LEAST_FLOOR = 6, REACH = 28;

    static CompoundTag book(UUID village) {
        return PropertyBook.town(village, "ownhomes");
    }

    static boolean isOwn(Homes.Home h) {
        return h.structure.equals(HOUSE);
    }

    @Nullable
    private static CompoundTag of(UUID village, long anchor) {
        String k = Long.toString(anchor);
        CompoundTag b = book(village);
        return b.contains(k) ? b.getCompound(k) : null;
    }

    @Nullable
    static Ledger.Building building(UUID village, long anchor) {
        CompoundTag t = of(village, anchor);
        return t == null ? null : new Ledger.Building(HOUSE, BlockPos.of(anchor), Direction.from2DDataValue(t.getInt("facing")));
    }

    /** As above, for the homes' books' key (the anchor written out). */
    @Nullable
    static Ledger.Building building(UUID village, String key) {
        try {
            return building(village, Long.parseLong(key));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Within its walls (and the walls)? */
    static boolean inside(UUID village, Homes.Home h, BlockPos p) {
        CompoundTag t = of(village, h.anchor.asLong());
        if (t == null) return false;
        int[] b = t.getIntArray("box");
        return b.length == 6 && p.getX() >= b[0] - 1 && p.getX() <= b[3] + 1 && p.getY() >= b[1] - 1 && p.getY() <= b[4] + 1
            && p.getZ() >= b[2] - 1 && p.getZ() <= b[5] + 1;
    }

    /** The heads of the beds in it now, off the chunks' own lists. */
    static List<BlockPos> bedsIn(ServerLevel level, UUID village, Homes.Home h) {
        CompoundTag t = of(village, h.anchor.asLong());
        List<BlockPos> out = new ArrayList<>();
        if (t == null) return out;
        int[] b = t.getIntArray("box");
        if (b.length != 6) return out;
        for (int cx = b[0] >> 4; cx <= b[3] >> 4; cx++) for (int cz = b[2] >> 4; cz <= b[5] >> 4; cz++) {
            LevelChunk c = level.getChunkSource().getChunkNow(cx, cz);
            if (c == null) continue;
            for (BlockEntity be : c.getBlockEntities().values()) {
                if (be instanceof BedBlockEntity && Homes.isBedHead(level, be.getBlockPos()) && inside(village, h, be.getBlockPos())) out.add(be.getBlockPos().immutable());
            }
        }
        out.sort(java.util.Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ));
        return out;
    }

    /** How it compares with a cottage of the town's, for its worth: by its floor, half of one at the least and three times at the most. */
    static double size(UUID village, Homes.Home h) {
        CompoundTag t = of(village, h.anchor.asLong());
        return t == null ? 1 : Math.max(0.5, Math.min(3.0, t.getInt("floor") / 40.0));
    }

    /** Its half breadth and depth, for the property register. */
    static int[] half(UUID village, Homes.Home h) {
        CompoundTag t = of(village, h.anchor.asLong());
        int[] b = t == null ? new int[0] : t.getIntArray("box");
        return b.length != 6 ? new int[]{ 3, 3 } : new int[]{ (b[3] - b[0]) / 2 + 1, (b[5] - b[2]) / 2 + 1 };
    }

    // ------------------------------------------------------------------ looking it over

    /** What is inside the walls the player stands in: its cells, its floor, its beds, a door to the outside; or what is wrong. */
    static final class Look {
        final Set<BlockPos> cells = new HashSet<>();
        final List<BlockPos> beds = new ArrayList<>();
        int floor;
        @Nullable BlockPos door;
        Direction out = Direction.SOUTH;
        String wrong = "";
        int[] box = new int[0];
    }

    /** The space round this spot, through its inside doors; open to the sky or run on too far, it is no house. */
    static Look look(ServerLevel level, BlockPos at) {
        Look l = new Look();
        String leak = flood(level, at, at, l.cells, l);
        if (!leak.isEmpty()) { l.wrong = leak; return l; }
        // Every door found: what is past it is another room, or outside.
        ArrayDeque<BlockPos> doors = new ArrayDeque<>(doorsOf(level, l.cells));
        Set<BlockPos> been = new HashSet<>();
        while (!doors.isEmpty()) {
            BlockPos d = doors.poll();
            if (!been.add(d)) continue;
            Direction f = level.getBlockState(d).getValue(DoorBlock.FACING);
            for (Direction way : new Direction[]{ f, f.getOpposite() }) {
                BlockPos past = d.relative(way);
                if (l.cells.contains(past) || !Arrived.at(level, past)) continue;
                Set<BlockPos> room = new HashSet<>();
                if (!open(level, past)) continue;
                if (flood(level, past, at, room, l).isEmpty() && l.cells.size() + room.size() <= MOST) {
                    l.cells.addAll(room);
                    doors.addAll(doorsOf(level, room));
                } else if (l.door == null) {
                    l.door = d;
                    l.out = way;
                }
            }
        }
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos p : l.cells) {
            x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
            x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
            BlockState st = level.getBlockState(p);
            if (st.getBlock() instanceof BedBlock && st.getValue(BedBlock.PART) == BedPart.HEAD) l.beds.add(p.immutable());
            if (!l.cells.contains(p.below()) && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP) && l.cells.contains(p.above())) l.floor++;
        }
        l.box = new int[]{ x0, y0, z0, x1, y1, z1 };
        if (l.floor < LEAST_FLOOR) l.wrong = "It's a cupboard: a house wants a bit of floor.";
        else if (l.door == null) l.wrong = "It has no door to the outside. Hang one.";
        else if (l.beds.isEmpty()) l.wrong = "There's no bed in it. Nobody lives in a house without one.";
        return l;
    }

    /** One room's cells from here; "" if it is closed in and roofed, or what is wrong with it. */
    private static String flood(ServerLevel level, BlockPos from, BlockPos centre, Set<BlockPos> into, Look l) {
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        todo.add(from.immutable());
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            if (!into.add(p)) continue;
            if (into.size() > MOST || Math.abs(p.getX() - centre.getX()) > REACH || Math.abs(p.getZ() - centre.getZ()) > REACH || Math.abs(p.getY() - centre.getY()) > REACH)
                return "It runs on out past " + p.getX() + ", " + p.getY() + ", " + p.getZ() + ": close its walls (doors count as wall).";
            if (level.getHeight(Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ()) <= p.getY())
                return "It's open to the sky at " + p.getX() + ", " + p.getY() + ", " + p.getZ() + ": it wants walls and a roof.";
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (into.contains(n) || !Arrived.at(level, n) || !open(level, n)) continue;
                todo.add(n);
            }
        }
        return "";
    }

    /** Room, as a house has it: air, or what stands in a room and does not wall it off (a bed, a carpet, a torch, a chest). */
    private static boolean open(ServerLevel level, BlockPos p) {
        BlockState st = level.getBlockState(p);
        if (st.getBlock() instanceof DoorBlock) return false;
        if (st.getBlock() instanceof BedBlock) return true;
        return !st.isCollisionShapeFullBlock(level, p) && ShopNeeds.open(level, p, st);
    }

    private static List<BlockPos> doorsOf(ServerLevel level, Set<BlockPos> room) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : room) for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos n = p.relative(d);
            BlockState st = level.getBlockState(n);
            if (st.getBlock() instanceof DoorBlock) {
                BlockPos low = st.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? n : n.below();
                if (level.getBlockState(low).getBlock() instanceof DoorBlock && !out.contains(low)) out.add(low);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ on the books

    /** The house the player stands in, put on the town's books as theirs. What to say; "!" first if it isn't to be. */
    static String register(ServerPlayer p, Villages.Village v) {
        ServerLevel level = p.serverLevel();
        UUID id = v.id(), me = p.getUUID();
        BlockPos at = p.blockPosition();
        if (level.getBlockState(at).getBlock() instanceof BedBlock) at = at.above();
        Homes.enrol(id);
        Homes.Home here = Homes.homeAt(id, at);
        if (here != null) return me.equals(here.landlord) ? "!This one's on the books already, and it's yours." : "!That's " + Homes.address(id, v, here) + ", on the town's books already. Stand in the house you built.";
        for (Ledger.Building b : Ledger.buildings(id)) {
            int[] f = com.jrpetty.mcassistant.entity.goal.BuildGoal.footprint(b.structure());
            int r = Math.max(f[0], f[1]);
            if (Math.abs(b.anchor().getX() - at.getX()) <= r && Math.abs(b.anchor().getZ() - at.getZ()) <= r) return "!That's the town's own building. Stand in the house you built.";
        }
        if (at.distSqr(v.centre()) > (double) Villages.VILLAGE_RANGE * Villages.VILLAGE_RANGE) return "!It's too far out for the town's books.";
        LandPlots.Title land = LandPlots.at(id, at.getX(), at.getZ());
        if (land != null && !me.equals(land.owner())) return "!That land is " + land.ownerName() + "'s.";
        Look l = look(level, at);
        if (!l.wrong.isEmpty()) return "!" + l.wrong;
        BlockPos anchor = l.door;
        CompoundTag t = new CompoundTag();
        t.putUUID("owner", me);
        t.putIntArray("box", l.box);
        t.putInt("floor", l.floor);
        t.putInt("facing", l.out.getOpposite().get2DDataValue());
        t.putLong("since", PropertyBook.day(level));
        book(id).put(Long.toString(anchor.asLong()), t);
        PropertyBook.dirty();
        Homes.Home h = new Homes.Home(anchor, HOUSE);
        h.tenure = Homes.Tenure.PLAYER;
        h.landlord = me;
        h.landlordName = Belonging.called(p);
        h.since = PropertyBook.day(level);
        Homes.homes(id).put(anchor.asLong(), h);
        h.price = Homes.price(id, h);
        Homes.save(id, h);
        LandPlots.markUsed(id, at.getX(), at.getZ(), false);
        HomePage.onMarket(level, id, h);
        String where = Homes.address(id, v, h);
        PropertyItems.deed(p, id, "house", Long.toString(anchor.asLong()), where);
        FirstWeek.check(p);
        Villages.tell(id, h.since, p.getGameProfile().getName() + " built a house of their own: " + where);
        PlayerFamily.roof(level, v, p);
        return "On the books: " + where + ", yours, " + l.beds.size() + (l.beds.size() == 1 ? " bed" : " beds") + ", worth about " + h.price + ". The deed is in your pack.";
    }

    /** Tests: the house the player stands in, looked over: "" if it is one, or what is wrong with it. */
    public static String lookForTests(ServerLevel level, BlockPos at) { return look(level, at).wrong; }

    public static String registerForTests(ServerPlayer p, Villages.Village v) { return register(p, v); }
}
