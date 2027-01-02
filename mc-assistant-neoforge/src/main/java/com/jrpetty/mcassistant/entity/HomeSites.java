package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.goal.BuildGoal;
import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.VillageMath;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [homes97] The town's houses going up side by side.
 *
 * <p>A town had one house going up at a time, however many hands it had and whatever lay in its stores: its crews never raise the
 * same building, and "house" was one building. A city of two hundred and twenty-six with ninety-one households waiting for a home
 * had four thousand seven hundred logs and eighteen thousand stone lying there, and put up a house a day.
 *
 * <ul>
 * <li><b>How many at once.</b> While a sixth of a town of forty or more sleeps in tents: one, and another for every two houses'
 *     worth of timber and stone its stores hold past that, four at most (eight in a city), and never more than there are tents to empty
 *     (VillageMath.homesAtOnce). All of it is out of what the town has cut and dug; each is a lot, a crew and a pack of its own.</li>
 * <li><b>Their names.</b> The first is the "house" it always was. The others are held under "house+2", "house+3" and so on
 *     among the town's sites (Villages.SITES), its crews' projects and its ground crew's jobs; what they are drawn from, spoken of
 *     and entered in the town's books as is a house ({@link #drawing}).</li>
 * <li><b>Finished, whatever happens.</b> The lot of each is noted with the world. A town's chosen lots lived only in memory: a
 *     house half up when the server stopped was left standing half built, and the town began again on another lot. One that was
 *     begun (half its footing laid) is taken up again, and is finished though the stores have run down since.</li>
 * </ul>
 */
public final class HomeSites {
    private HomeSites() {}

    static final String HOUSE = "house";
    /** Between a building and which of its kind going up it is: "house+2". */
    static final char MARK = '+';
    /** A begun house's lot, kept over a restart (Ledger note): x,y,z,facing. */
    private static final String NOTE = "home/site/";
    /** How often the stores are counted for it. */
    private static final long COUNT = 1200L;

    /** What this site is a drawing of: "house" for "house+2"; anything else, itself. */
    public static String drawing(String key) {
        int i = key == null ? -1 : key.indexOf(MARK);
        return i > 0 ? key.substring(0, i) : key;
    }

    /** One of the town's houses going up: the first, or one beside it. */
    public static boolean isHouse(@Nullable String key) {
        return key != null && HOUSE.equals(drawing(key));
    }

    private static String key(int n) {
        return n <= 1 ? HOUSE : HOUSE + MARK + n;
    }

    /** Each town's timber and stone at the last count, in blocks (a log four of them), and when it was. */
    private static final Map<UUID, long[]> STOCK = new ConcurrentHashMap<>();

    /** The stores counted, now and then, while homes are what the town is short of (HomeBuilders.look). */
    static void count(ServerLevel level, UUID village) {
        if (Villages.headcount(village) < VillageMath.HOMES_BESIDE_FOLK || !Villages.homesFirst(village)) { STOCK.remove(village); return; }
        long now = level.getGameTime();
        long[] last = STOCK.get(village);
        if (last != null && now >= last[0] && now - last[0] < COUNT) return;
        int blocks = Market.stock(level, village, VillageFolkEntity.BUILT_OF);
        int logs = Market.stock(level, village, s -> s.is(ItemTags.LOGS));
        STOCK.put(village, new long[]{ now, blocks + 3L * logs });
    }

    /** Tests: this much in the stores, as if just counted. */
    public static void stockForTests(UUID village, long now, long blocks) {
        STOCK.put(village, new long[]{ now, blocks });
    }

    public static void resetForTests() {
        STOCK.clear();
        ASKED.clear();
    }

    /** How many houses the town may have going up at once just now. */
    public static int atOnce(UUID village) {
        long[] s = STOCK.get(village);
        if (s == null || !Villages.homesFirst(village)) return 1;
        return VillageMath.homesAtOnce(Villages.headcount(village), Villages.shortOfHomes(village), s[1]);
    }

    /** What the town wants built, with the houses beside the first: each that may be begun now, and each begun already. */
    static List<String> beside(UUID village, List<String> wanted) {
        int may = wanted.contains(HOUSE) ? atOnce(village) : 1;
        List<String> more = null;
        for (int n = 2; n <= VillageMath.HOMES_AT_ONCE; n++) {
            String k = key(n);
            if (n > may && !Villages.sitesOf(village).containsKey(k) && Ledger.note(village, NOTE + k) == null) continue;
            if (more == null) more = new ArrayList<>();
            more.add(k);
        }
        if (more == null) return wanted;
        List<String> out = new ArrayList<>(wanted);
        int at = out.indexOf(HOUSE);
        out.addAll(at < 0 ? out.size() : at + 1, more);
        return out;
    }

    // ------------------------------------------------------------------ over a restart

    /** A lot chosen for one of the houses: noted. */
    static void keep(UUID village, String key, Villages.Site site) {
        if (!isHouse(key)) return;
        BlockPos a = site.anchor();
        Ledger.note(village, NOTE + key, a.getX() + "," + a.getY() + "," + a.getZ() + "," + site.facing().get3DDataValue());
    }

    /** It is up, or its lot given up. */
    static void letGo(UUID village, String key) {
        if (!isHouse(key)) return;
        ASKED.remove(village + key);
        if (Ledger.note(village, NOTE + key) != null) Ledger.forget(village, NOTE + key);
    }

    /** The town is gone. */
    static void forget(UUID village) {
        STOCK.remove(village);
        for (int n = 1; n <= VillageMath.HOMES_AT_ONCE; n++) ASKED.remove(village + key(n));
    }

    /** When a noted lot whose ground had not come in yet was first asked for, and how long it is waited on before another is looked for. */
    private static final Map<String, Long> ASKED = new ConcurrentHashMap<>();
    private static final long PATIENCE = 2400L;

    /** Is there a house begun whose ground is still coming in after a restart (no other lot for it meanwhile)? */
    static boolean waits(UUID village, String key, long now) {
        if (!isHouse(key) || Ledger.note(village, NOTE + key) == null) return false;
        long since = ASKED.computeIfAbsent(village + key, k -> now);
        return now >= since && now - since < PATIENCE;
    }

    /** The lot of a house begun before a restart: its ground again. One whose footing was not half laid is let go. */
    @Nullable
    static Villages.Site kept(ServerLevel level, UUID village, String key) {
        if (!isHouse(key)) return null;
        Villages.Site site = noted(village, key);
        if (site == null) return null;
        BlockPos at = site.anchor();
        Direction facing = site.facing();
        for (Ledger.Building b : Ledger.buildings(village)) if (b.anchor().equals(at)) { Ledger.forget(village, NOTE + key); return null; }
        if (!Arrived.at(level, at)) return null;                             // its ground not here yet: asked again
        int footing = 0, laid = 0;
        for (BuildGoal.Placement pl : BuildGoal.plan(HOUSE, at, facing, 13)) {
            if (pl.part() != BuildGoal.Part.BLOCK || pl.pos().getY() > at.getY()) continue;
            footing++;
            if (!level.getBlockState(pl.pos()).isAir() && !BuildGoal.soft(level.getBlockState(pl.pos()))) laid++;
        }
        if (footing == 0 || laid * 2 < footing) {
            Ledger.forget(village, NOTE + key);
            if (laid > 0) Restore.abandoned(village, new Ledger.Building(HOUSE, at, facing), level.getGameTime());      // [rubble453] taken up again
            return null;
        }
        return site;
    }

    /** The lot noted for one of the houses, as it was written down. */
    @Nullable
    private static Villages.Site noted(UUID village, String key) {
        String raw = Ledger.note(village, NOTE + key);
        if (raw == null || raw.isEmpty()) return null;
        try {
            String[] p = raw.split(",");
            return new Villages.Site(new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])),
                Direction.from3DDataValue(Integer.parseInt(p[3])), 0);
        } catch (RuntimeException e) {
            Ledger.forget(village, NOTE + key);
            return null;
        }
    }

    /**
     * The ground of every building begun before a restart: its age's buildings (AgeSites), a row (TerraceRows) and the houses. The
     * town's sites are not kept over a restart, only these notes, each looked up when its own building is next asked for: a lot
     * chosen for something else before that could go on top of it, and a town had its hall built over a house and a terrace over
     * another. A lot is looked for clear of all of them.
     */
    static Map<String, Villages.Site> begun(UUID village) {
        Map<String, Villages.Site> out = new java.util.HashMap<>();
        AgeSites.noted(village, out);
        TerraceRows.noted(village, out);
        WorksBegun.noted(village, out);                                    // [restart432]
        for (int n = 1; n <= VillageMath.HOMES_AT_ONCE; n++) {
            Villages.Site s = noted(village, key(n));
            if (s != null) out.put(key(n), s);
        }
        out.keySet().removeAll(Villages.sitesOf(village).keySet());        // (held already)
        return out;
    }
}
