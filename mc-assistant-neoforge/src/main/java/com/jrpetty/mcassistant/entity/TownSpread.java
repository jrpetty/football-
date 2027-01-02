package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [edge449] How far the town really goes: its streets as laid out (Villages.townReach), and the ground round every building that stands
 * past them. The streets' reach was all most of the town's services went by. Willowplain's came to sixty-six blocks with three in
 * four of its hundred and fifty buildings further out than that, a hundred to two hundred blocks off: no guard walked by those doors or came to a
 * zombie at them, no fire there was the brigade's, nothing was swept up, no window box watered, and a player at home there was "not in town".
 */
public final class TownSpread {

    private TownSpread() {}

    /** The ground round a building that is the town's with it. */
    static final int NEAR = 24;
    /** A building further out than this is out in the country on its own (a mine's head, a lodge). */
    static final int MOST = 240;
    /** Sixty-four blocks to a square of the index. */
    private static final int BITS = 6;

    private record Book(BlockPos centre, int out, Map<Long, List<BlockPos>> by, List<Ledger.Building> far, long at) {}

    private static final Map<UUID, Book> BOOKS = new ConcurrentHashMap<>();

    /** The town's buildings are not what they were (TownBlocks.ledgerChanged). */
    static void changed(@Nullable UUID village) {
        if (village != null) BOOKS.remove(village);
    }

    private static Book book(Villages.Village v) {
        long now = System.nanoTime() / 1_000_000_000L;
        Book b = BOOKS.get(v.id());
        if (b != null && b.centre().equals(v.centre()) && now - b.at() < 60) return b;
        int reach = Villages.townReach(v.id()), out = 0;
        Map<Long, List<BlockPos>> by = new java.util.HashMap<>();
        List<Ledger.Building> far = new ArrayList<>();
        for (Ledger.Building q : Ledger.buildings(v.id())) {
            String s = q.structure();
            if (s.equals("colony") || s.equals("fortify") || s.equals("road")) continue;
            int d = off(v.centre(), q.anchor().getX(), q.anchor().getZ());
            if (d > MOST) continue;
            out = Math.max(out, d);
            by.computeIfAbsent(key(q.anchor().getX() >> BITS, q.anchor().getZ() >> BITS), k -> new ArrayList<>()).add(q.anchor());
            if (d > reach + 8) far.add(q);
        }
        b = new Book(v.centre(), out, by, List.copyOf(far), now);
        BOOKS.put(v.id(), b);
        return b;
    }

    private static long key(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    private static int off(BlockPos c, double x, double z) {
        return (int) Math.floor(Math.max(Math.abs(x - c.getX()), Math.abs(z - c.getZ())));
    }

    /** How far out from the heart the town goes: its streets, or its furthest building and the ground round it. */
    public static int edge(@Nullable UUID village) {
        Villages.Village v = village == null ? null : Villages.get(village);
        if (v == null) return Villages.townReach(village);
        int out = book(v).out();
        return Math.max(Villages.townReach(village), out == 0 ? 0 : out + NEAR);
    }

    /** Is this place in the town, or within so many blocks past it? */
    public static boolean in(@Nullable Villages.Village v, double x, double z, int past) {
        if (v == null) return false;
        if (off(v.centre(), x, z) <= Villages.townReach(v.id()) + past) return true;
        int near = NEAR + past;
        if (near < 0) return false;
        Book b = book(v);
        if (off(v.centre(), x, z) > b.out() + near) return false;
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        for (int i = (bx - near) >> BITS; i <= (bx + near) >> BITS; i++) {
            for (int j = (bz - near) >> BITS; j <= (bz + near) >> BITS; j++) {
                List<BlockPos> here = b.by().get(key(i, j));
                if (here == null) continue;
                for (BlockPos p : here) if (Math.max(Math.abs(p.getX() - x), Math.abs(p.getZ() - z)) <= near) return true;
            }
        }
        return false;
    }

    public static boolean in(@Nullable Villages.Village v, BlockPos p, int past) {
        return in(v, p.getX(), p.getZ(), past);
    }

    /** The town's buildings out past its streets' reach. */
    static List<Ledger.Building> far(Villages.Village v) {
        return book(v).far();
    }
}
