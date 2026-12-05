package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.entity.Shifts.Shift;
import com.jrpetty.mcassistant.entity.Shifts.Task;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [harbour] The deckhand's paid shift (ShiftRole.DECK), signed on from the jobs board or the able seaman's card:
 * <ul>
 * <li><b>At her berth</b>: a job about a moored ship of the town's is marked (the lines coiled down at a mast's foot, the
 *     hatch's battens, the wheel's lashing, an anchor cleared at the cathead); right-clicking the marked part does it (the
 *     part itself is not worked: the wheel does not take her out, the grating does not open).</li>
 * <li><b>At sea</b>: a hand who sails with her (aboard her as she goes, walking her deck: DeckWalk) is called to a station
 *     (the bow, the braces at a mast, the helm, the hatch, below); standing at it is the job done. He does not leave his
 *     post by sailing: his shift goes with the ship.</li>
 * </ul>
 * Paid by the job out of the harbour's purse (the treasury, as every shift is).
 */
public final class DeckShifts {

    private DeckShifts() {}

    /** A hand's station aboard a ship under way: which ship (her entity), where in her frame, what it is called. */
    private record Station(int ship, Vec3 local, String name) {}

    private static final Map<UUID, Station> CALLED = new ConcurrentHashMap<>();

    /** The town's ship at her berth that the shift is worked aboard, or null. */
    @Nullable
    static Ships.Ship moored(ServerLevel level, UUID town, @Nullable BlockPos near) {
        Ships.Ship best = null;
        for (Ships.Ship s : Ships.at(level, town)) {
            if (s.state != Ships.State.MOORED) continue;
            if (best == null || near != null && s.origin.distSqr(near) < best.origin.distSqr(near)) best = s;
        }
        return best;
    }

    @Nullable
    static ShiftTasks.Post post(ServerLevel level, Villages.Village v) {
        Ships.Ship s = moored(level, v.id(), null);
        if (s == null) return null;
        int[] d = s.plan().stands.getOrDefault("deck", new int[]{ s.plan().gangway[0], 0, s.plan().mainDeck + 1 });
        return new ShiftTasks.Post(Ships.place(s, d[0], d[1], d[2]), null, true, "");
    }

    /** Is the hand aboard a ship of his shift's town under way (he has not left his post)? */
    static boolean aboard(ServerLevel level, ServerPlayer p, Shift s) {
        if (!(p.getVehicle() instanceof ShipEntity e)) return false;
        Ships.Ship ship = Ships.get(level, e.shipId());
        return ship != null && (s.village.equals(ship.home) || s.village.equals(ship.port));
    }

    @Nullable
    static Task task(ServerLevel level, ServerPlayer p, Shift s, Villages.Village v, long now) {
        if (p.getVehicle() instanceof ShipEntity e && aboard(level, p, s)) return station(level, p, e, now);
        Ships.Ship ship = moored(level, v.id(), p.blockPosition());
        if (ship == null) return null;
        ShipDesign.Plan plan = ship.plan();
        List<Object[]> jobs = new ArrayList<>();
        String[] mastNames = masts(plan);
        List<ShipDesign.Cell> feet = feet(plan);
        for (int m = 0; m < feet.size() && m < mastNames.length; m++) {
            ShipDesign.Cell c = feet.get(m);
            jobs.add(new Object[]{ Ships.place(ship, c.a(), c.b(), c.y()), "Coil down the lines at the foot of the " + mastNames[m] + ": right-click the mast." });
        }
        int[] w = plan.wheel;
        jobs.add(new Object[]{ Ships.place(ship, w[0], w[1], w[2]), "Lash the wheel amidships: right-click the wheel." });
        if (ship.kind != ShipClass.SMACK) {
            int[] h = plan.hatch;
            jobs.add(new Object[]{ Ships.place(ship, h[0], 0, plan.mainDeck), "See to the battens on the cargo hatch: right-click the grating." });
        }
        if (plan.portAnchor != null) {
            int[] a = plan.portAnchor;
            jobs.add(new Object[]{ Ships.place(ship, a[0], a[1], a[2]), "Clear the anchor at the port cathead: right-click it." });
        }
        if (jobs.isEmpty()) return null;
        Object[] j = jobs.get(Math.floorMod((int) (now / 20) + s.tasks * 7, jobs.size()));
        BlockPos at = (BlockPos) j[0];
        Task t = new Task("done", (String) j[1], at, now, (long) (Math.sqrt(p.blockPosition().distSqr(at)) / ShiftTasks.WALK * 20) + 160L);
        t.marks.add(at);
        return t;
    }

    /** The mate calls a station aboard her under way. */
    @Nullable
    private static Task station(ServerLevel level, ServerPlayer p, ShipEntity e, long now) {
        ShipDesign.Plan plan = e.plan();
        DeckWalk.Hull hull = DeckWalk.hull(e.plan());
        List<Object[]> spots = new ArrayList<>();
        String[] mastNames = masts(plan);
        List<ShipDesign.Cell> feet = feet(plan);
        for (int m = 0; m < feet.size() && m < mastNames.length; m++) {
            ShipDesign.Cell c = feet.get(m);
            for (Vec3 v : new Vec3[]{ new Vec3(c.a() - 1, c.y(), c.b()), new Vec3(c.a() + 1, c.y(), c.b()), new Vec3(c.a(), c.y(), c.b() + 1) }) {
                if (DeckWalk.clear(hull, v)) {
                    spots.add(new Object[]{ v, "the braces at the " + mastNames[m] });
                    break;
                }
            }
        }
        String[][] named = { { "quarterdeck", "the helm" }, { "deck", "the waist" }, { "galley", "the galley" }, { "lower", "the lower deck" }, { "hold", "the hold" } };
        for (String[] n : named) {
            int[] st = plan.stands.get(n[0]);
            if (st == null) continue;
            Vec3 v = new Vec3(st[0], st[2], st[1]);
            if (DeckWalk.clear(hull, v)) spots.add(new Object[]{ v, n[1] });
        }
        Vec3 bow = new Vec3(plan.maxA - 4, plan.mainDeck + 1, 0);
        for (int dy = 0; dy <= 5; dy++) {
            Vec3 v = bow.add(0, dy, 0);
            if (DeckWalk.clear(hull, v) && !DeckWalk.clear(hull, v.add(0, -0.5, 0))) {
                spots.add(new Object[]{ v, "the bow, as lookout" });
                break;
            }
        }
        if (spots.isEmpty()) return null;
        Vec3 here = e.riderSpot(p);
        Object[] pick = null;
        for (int i = 0; i < spots.size(); i++) {
            Object[] o = spots.get(Math.floorMod((int) (now / 20) + i, spots.size()));
            if (here == null || ((Vec3) o[0]).distanceToSqr(here) > 9) { pick = o; break; }
        }
        if (pick == null) pick = spots.get(0);
        Vec3 local = (Vec3) pick[0];
        String name = (String) pick[1];
        CALLED.put(p.getUUID(), new Station(e.getId(), local, name));
        BlockPos at = BlockPos.containing(DeckWalk.toWorld(e.getX(), e.getY(), e.getZ(), e.heading(), local));
        double walk = here == null ? 20 : Math.sqrt(here.distanceToSqr(local));
        Task t = new Task("stood by", "The mate calls you to " + name + ": go there and stand by.", at, now, (long) (walk / ShiftTasks.WALK * 20) + 140L);
        t.who = name;
        t.marks.add(at);
        return t;
    }

    /** Each second of a task: a station reached aboard her (and its mark kept on her as she moves). */
    static void watch(ServerLevel level, ServerPlayer p, Shift s, Task t) {
        Station st = CALLED.get(p.getUUID());
        if (st == null || !t.kind.equals("stood by")) return;
        if (!(p.getVehicle() instanceof ShipEntity e) || e.getId() != st.ship()) {
            CALLED.remove(p.getUUID());
            s.task = null;                                                      // she came in meanwhile: no fault
            return;
        }
        BlockPos at = BlockPos.containing(DeckWalk.toWorld(e.getX(), e.getY(), e.getZ(), e.heading(), st.local()));
        t.target = at;
        t.marks.clear();
        t.marks.add(at);
        Vec3 here = e.riderSpot(p);
        if (here != null && here.distanceToSqr(st.local()) <= 1.6 * 1.6) {
            CALLED.remove(p.getUUID());
            Shifts.done(level, p, s, t, 0, 1, "standing by at " + st.name(), null);
        }
    }

    /** A right-click at work: the marked part of her, at her berth. */
    static boolean use(ServerLevel level, ServerPlayer p, Shift s, Task t, BlockPos at) {
        if (!t.kind.equals("done") || t.target == null) return false;
        if (Math.abs(at.getX() - t.target.getX()) > 1 || Math.abs(at.getY() - t.target.getY()) > 1 || Math.abs(at.getZ() - t.target.getZ()) > 1) return false;
        String what = t.text.contains("mast") ? "coiling down a mast's lines" : t.text.contains("wheel") ? "lashing the wheel"
            : t.text.contains("hatch") ? "the hatch's battens" : "clearing the anchor";
        Shifts.done(level, p, s, t, 0, 1, what, null);
        return true;
    }

    /** Her masts' feet on her main deck, aft to forward. */
    static List<ShipDesign.Cell> feet(ShipDesign.Plan plan) {
        List<ShipDesign.Cell> out = new ArrayList<>();
        for (ShipDesign.Cell c : plan.cells) if (c.role() == ShipDesign.Role.MAST && c.y() == plan.mainDeck + 1) out.add(c);
        out.sort((x, y) -> Integer.compare(x.a(), y.a()));
        return out;
    }

    private static String[] masts(ShipDesign.Plan plan) {
        return switch (plan.kind.masts) {
            case 3 -> new String[]{ "mizzen", "mainmast", "foremast" };
            case 2 -> new String[]{ "mainmast", "foremast" };
            default -> new String[]{ "mast" };
        };
    }
}
