package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import com.jrpetty.mcassistant.village.TownPlan;
import net.minecraft.core.BlockPos;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [ground3] Every site a town has chosen, in the one register: the ground it stands on claimed the moment it is chosen,
 * and every site chosen after looks here first and goes elsewhere.
 *
 * <p>A town's sites were chosen each by its own system, each asking only about the few others it knew of: the mine's way
 * cut its stair up the bank straight through the pithead, under the headframe (the stair and the mine in the one slot);
 * the founding's borrow pits opened wherever the ground was high. Now each asks {@link #meets}, which answers for all of
 * them: the registers the sites already keep (the mine's ground, MineGround; the quarry, the stone yard; the lots going
 * up and the buildings standing, Villages and the Ledger; the square) and the claims made here for the rest (the mine
 * way's stairs, the borrow pit, a harbour or a park that registers its ground), each with its margin. Kept with the world
 * (the ledger's "site.claims").
 */
public final class SiteClaims {

    private SiteClaims() {}

    /** The ledger's note of the claims made here: "kind:x0,z0,x1,z1" each, ";" between. */
    static final String NOTE = "site.claims";

    /** Claimed ground: a kind and a box (inclusive). */
    public record Claim(String kind, int x0, int z0, int x1, int z1) {
        boolean meets(int ax0, int az0, int ax1, int az1, int margin) {
            return ax1 + margin >= x0 && ax0 - margin <= x1 && az1 + margin >= z0 && az0 - margin <= z1;
        }
    }

    private static final Map<UUID, List<Claim>> CLAIMS = new ConcurrentHashMap<>();

    /** Forget what was read from the ledger (tests, a load). */
    public static void forgetCache() {
        CLAIMS.clear();
    }

    /** The claims made here for this town (not those the other registers keep). */
    public static List<Claim> own(UUID village) {
        return CLAIMS.computeIfAbsent(village, SiteClaims::read);
    }

    private static List<Claim> read(UUID village) {
        List<Claim> out = new java.util.concurrent.CopyOnWriteArrayList<>();
        String s = Ledger.note(village, NOTE);
        if (s == null || s.isEmpty()) return out;
        for (String one : s.split(";")) {
            int c = one.indexOf(':');
            if (c <= 0) continue;
            String[] p = one.substring(c + 1).split(",");
            if (p.length != 4) continue;
            try {
                out.add(new Claim(one.substring(0, c), Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3])));
            } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    private static void write(UUID village, List<Claim> claims) {
        StringBuilder sb = new StringBuilder();
        for (Claim c : claims) {
            if (sb.length() > 0) sb.append(';');
            sb.append(c.kind()).append(':').append(c.x0()).append(',').append(c.z0()).append(',').append(c.x1()).append(',').append(c.z1());
        }
        Ledger.note(village, NOTE, sb.toString());
    }

    /** Claim a box of ground for one of the town's sites (the same kind and box again is no second claim). */
    public static void claim(UUID village, String kind, int x0, int z0, int x1, int z1) {
        List<Claim> l = own(village);
        Claim c = new Claim(kind, Math.min(x0, x1), Math.min(z0, z1), Math.max(x0, x1), Math.max(z0, z1));
        if (l.contains(c)) return;
        l.add(c);
        write(village, l);
    }

    /** [claims439] As many claims at once, written down once. */
    static void claimAll(UUID village, List<Claim> claims) {
        List<Claim> l = own(village);
        boolean any = false;
        for (Claim c : new java.util.LinkedHashSet<>(claims)) if (!l.contains(c)) any |= l.add(c);
        if (any) write(village, l);
    }

    static void releaseAll(UUID village, java.util.Collection<Claim> claims) {
        List<Claim> l = own(village);
        java.util.Set<Claim> gone = new java.util.HashSet<>(claims);
        if (l.removeIf(gone::contains)) write(village, l);
    }

    /** Let go every claim of this kind (a site given up). */
    public static void release(UUID village, String kind) {
        List<Claim> l = own(village);
        if (l.removeIf(c -> c.kind().equals(kind))) write(village, l);
    }

    /**
     * What a box of ground (inclusive) would meet, kept {@code margin} off: the kind of the first site it meets, or null
     * if it is clear. {@code village} null asks of every town; the kinds named in {@code except} are not asked about (a
     * site is never in its own way). The kinds: "mine" (its faces and the way out to it), "quarry", "stone yard", "plot"
     * (a lot going up or a building standing), "plaza", and whatever was claimed here ("mineway stair", "borrow pit"...).
     */
    @Nullable
    public static String meets(@Nullable UUID village, int x0, int z0, int x1, int z1, int margin, String... except) {
        java.util.Set<String> not = java.util.Set.of(except);
        for (Villages.Village v : Villages.every()) {
            if (village != null && !v.id().equals(village)) continue;
            String k = meetsOne(v, x0, z0, x1, z1, margin, not);
            if (k != null) return k;
        }
        return null;
    }

    private static String meetsOne(Villages.Village v, int x0, int z0, int x1, int z1, int m, java.util.Set<String> not) {
        UUID id = v.id();
        for (Claim c : own(id)) if (!not.contains(c.kind()) && c.meets(x0, z0, x1, z1, m)) return c.kind();
        if (!not.contains("mine") && MineGround.meets(id, x0 - m, z0 - m, x1 + m, z1 + m)) return "mine";
        if (!not.contains("quarry")) {
            Quarry.Site q = Quarry.site(id);
            if (q != null) {
                int[] b = Quarry.boxForTests(q);
                if (new Claim("quarry", b[0], b[1], b[2], b[3]).meets(x0, z0, x1, z1, m + 2)) return "quarry";
            }
        }
        if (!not.contains("stone yard")) {
            StoneYard.Site y = StoneYard.site(id);
            if (y != null) {
                int[] b = StoneYard.box(y);
                if (new Claim("stone yard", b[0], b[1], b[2], b[3]).meets(x0, z0, x1, z1, m + 1)) return "stone yard";
            }
        }
        if (!not.contains("plaza")) {
            BlockPos c = v.centre();
            int r = TownPlan.PLAZA;
            if (new Claim("plaza", c.getX() - r, c.getZ() - r, c.getX() + r, c.getZ() + r).meets(x0, z0, x1, z1, m)) return "plaza";
        }
        if (!not.contains("plot")) {
            for (Map.Entry<String, Villages.Site> e : Villages.sitesOf(id).entrySet()) {
                int[] h = com.jrpetty.mcassistant.entity.goal.BuildGoal.footprint(e.getKey());
                int r = Math.max(Math.max(h[0], h[1]), e.getValue().radius());
                BlockPos a = e.getValue().anchor();
                if (new Claim("plot", a.getX() - r, a.getZ() - r, a.getX() + r, a.getZ() + r).meets(x0, z0, x1, z1, m)) return "plot";
            }
            for (com.jrpetty.mcassistant.village.Ledger.Building b : Ledger.buildings(id)) {
                if (b.structure().equals("fortify")) continue;                  // the wall's ring is the town's edge, not a plot
                int[] h = com.jrpetty.mcassistant.entity.goal.BuildGoal.footprint(b.structure());
                int r = Math.max(h[0], h[1]);
                BlockPos a = b.anchor();
                if (new Claim("plot", a.getX() - r, a.getZ() - r, a.getX() + r, a.getZ() + r).meets(x0, z0, x1, z1, m)) return "plot";
            }
        }
        return null;
    }

    /** Every claim this town's sites hold, as kind and box, the registers' included (the tests, the operators' list). */
    public static List<Claim> all(UUID village) {
        List<Claim> out = new ArrayList<>(own(village));
        Quarry.Site q = Quarry.site(village);
        if (q != null) { int[] b = Quarry.boxForTests(q); out.add(new Claim("quarry", b[0], b[1], b[2], b[3])); }
        StoneYard.Site y = StoneYard.site(village);
        if (y != null) { int[] b = StoneYard.box(y); out.add(new Claim("stone yard", b[0], b[1], b[2], b[3])); }
        BlockPos site = TownMine.siteOf(village);
        if (site != null) {
            int r = TownMine.PITCH / 2;
            out.add(new Claim("mine", site.getX() - r, site.getZ() - r, site.getX() + r, site.getZ() + r));
        }
        return out;
    }

    /** For the log and the operators: each claim, "kind x0,z0..x1,z1". */
    public static String line(UUID village) {
        StringBuilder sb = new StringBuilder();
        for (Claim c : all(village)) {
            if (sb.length() > 0) sb.append("; ");
            sb.append(c.kind()).append(' ').append(c.x0()).append(',').append(c.z0()).append("..").append(c.x1()).append(',').append(c.z1());
        }
        return sb.length() == 0 ? "none" : sb.toString();
    }
}
