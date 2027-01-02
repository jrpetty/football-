package com.jrpetty.mcassistant.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [econ32b] Where the buildings the ages ask for go.
 *
 * <p>The buildings an age asks for before the next (Villages.needs): the storage, the shelter, the houses and the well; the
 * wall, the smeltery and the hall; the workshop, the watchtower and the market; the lighthouse and the chapel; the gateway.
 * A lighthouse is a light for the folk out after dark to find their way home by: on a town by the water it goes on the edge
 * lot nearest the water ({@link #shore}: the water's edge counts for it as forty blocks of building work saved); a town with
 * no water near it puts it on its edge lot all the same, as a beacon over the fields, rather than waiting for a coast it
 * will never have.
 */
public final class AgeSites {

    private AgeSites() {}

    /** Every building an age asks for (Villages.wantsFor), the wall aside (it rings the heart, no lot). */
    public static final List<String> ASKED = List.of("storage", "shelter", "house", "well", "smeltery", "hall", "workshop", "watchtower",
        "market", "lighthouse", "chapel", "gateway");

    /** How far round a lot's middle the lighthouse looks for water. */
    static final int SHORE = 20;

    /** What water near a lot is worth to this building, in blocks of building work (taken off its score; 0 for most). */
    static int shore(ServerLevel level, String project, int x, int z) {
        if (!"lighthouse".equals(project)) return 0;
        for (int dx = -SHORE; dx <= SHORE; dx += 4) {
            for (int dz = -SHORE; dz <= SHORE; dz += 4) {
                int cx = x + dx, cz = z + dz;
                if (!Arrived.here(level, cx >> 4, cz >> 4)) continue;
                BlockPos top = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, new BlockPos(cx, 0, cz)).below();
                if (!level.getFluidState(top).isEmpty() && level.getFluidState(top).is(net.minecraft.tags.FluidTags.WATER)) return 400;
            }
        }
        return 0;
    }

    /**
     * Looks in a row that found nothing but lots off the walked streets, by town and building. The town's own count
     * (CityPlan.hungry) starts again at every lot found for anything: a busy Diamond Age town set out a library, a tavern
     * and a cafe while its chapel, too big for every lot on its walked streets, waited a hundred looks for a turn at the
     * lots up the hill. An age's building that has missed so many looks of its own takes a lot whose street is walked dry
     * (steps cut into the bank, never across the water) as an island town does.
     */
    private static final Map<String, Integer> MISSES = new ConcurrentHashMap<>();
    static final int PATIENCE = 4;

    public static void resetForTests() {
        MISSES.clear();
        HELD.clear();
        BARE.clear();
        SINCE.clear();
        CUT_OFF.clear();
    }

    /** Has this age's building missed so many looks for its street that it may take a lot walked dry? */
    static boolean hungry(UUID village, String project) {
        // [econ32d] Four looks, not the town's twelve: an age's building that finds no lot is set aside five minutes between
        // looks (Villages.defer), and twelve of them were an hour of the age standing still (and a restart began them again).
        return ASKED.contains(project) && MISSES.getOrDefault(village + "|" + project, 0) >= PATIENCE;
    }

    /** A look for this building is over (Villages.siteFor). */
    static void looked(UUID village, String project, boolean found, boolean passedOver) {
        if (!ASKED.contains(project)) return;
        String k = village + "|" + project;
        if (found) MISSES.remove(k);
        else if (passedOver) MISSES.merge(k, 1, Integer::sum);
    }

    // ------------------------------------------------------------------ [econ32c] the age's building's ground kept

    private static final String SITE = "age.site.";

    /**
     * The ground an age's building was set out on, kept with the town (a restart forgot the sites of the buildings going
     * up, and a Diamond Age town's chapel, 523 blocks of it laid, was begun again on another lot, and again after the next).
     */
    static void keep(UUID village, String project, Villages.Site site) {
        if (!ASKED.contains(project) || project.equals("house")) return;
        com.jrpetty.mcassistant.village.Ledger.note(village, SITE + project, site.anchor().getX() + "," + site.anchor().getY() + "," + site.anchor().getZ()
            + "," + site.facing().get3DDataValue() + "," + site.radius());
    }

    /** The ground kept for this building, or null. */
    @javax.annotation.Nullable
    static Villages.Site kept(UUID village, String project) {
        if (!ASKED.contains(project)) return null;
        String raw = com.jrpetty.mcassistant.village.Ledger.note(village, SITE + project);
        if (raw == null || raw.isEmpty()) return null;
        try {
            String[] p = raw.split(",");
            return new Villages.Site(new net.minecraft.core.BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])),
                net.minecraft.core.Direction.from3DDataValue(Integer.parseInt(p[3])), Integer.parseInt(p[4]));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** [homes97] The ground of every building of these begun before a restart and not up yet. */
    static void noted(UUID village, Map<String, Villages.Site> out) {
        for (String project : ASKED) {
            Villages.Site s = kept(village, project);
            if (s != null && Villages.builtStructure(village, project) == null) out.put(project, s);
        }
    }

    /** Built, or its ground given up: the note let go. */
    static void forget(UUID village, String project) {
        com.jrpetty.mcassistant.village.Ledger.forget(village, SITE + project);
    }

    private static final Map<String, Integer> HELD = new ConcurrentHashMap<>();

    /** Keep an age's building's ground through a builder's failure to reach it (Villages.rejectSite): true, five times. */
    static boolean holdGround(UUID village, String project) {
        Villages.Site site = kept(village, project);
        if (site == null || !begun(project, site)) return false;      // nothing laid yet: another lot, as ever
        return HELD.merge(village + "|" + project, 1, Integer::sum) <= 5;
    }

    /** Has a good part of it been laid on its ground (a score of its blocks standing where its drawing puts them)? */
    static boolean begun(String project, Villages.Site site) {
        net.minecraft.server.MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server == null) return false;
        net.minecraft.server.level.ServerLevel level = server.overworld();
        int laid = 0;
        for (com.jrpetty.mcassistant.entity.goal.BuildGoal.Placement p
                : com.jrpetty.mcassistant.entity.goal.BuildGoal.plan(project, site.anchor(), site.facing(), Math.max(site.radius(), 13))) {
            if (p.part() == com.jrpetty.mcassistant.entity.goal.BuildGoal.Part.CLEAR || p.pos().getY() <= site.anchor().getY()
                || !Arrived.here(level, p.pos())) continue;                // its walls, not the ground it stands on
            net.minecraft.world.level.block.state.BlockState st = level.getBlockState(p.pos());
            if (st.isAir() || !st.getFluidState().isEmpty() || st.canBeReplaced() || Terraform.earth(st) || st.is(net.minecraft.tags.BlockTags.DIRT)
                || st.is(net.minecraft.world.level.block.Blocks.FARMLAND) || st.getBlock() instanceof net.minecraft.world.level.block.BushBlock   // [doors474] nor a field
                || st.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || st.is(net.minecraft.tags.BlockTags.SAND)
                || st.is(net.minecraft.tags.BlockTags.LOGS) || st.is(net.minecraft.tags.BlockTags.LEAVES)
                || st.is(net.minecraft.world.level.block.Blocks.GRAVEL)) continue;   // the world's own, not a wall
            if (++laid >= 20) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ [econ32d] the town's edge

    /**
     * [flats436] What a grown city sets out on ground of its own when no lot of its plan will take it: its flats, and its other big
     * buildings. (A city of three hundred with eighty-four households waiting for a home had twelve hundred lots, sixty of them big
     * enough for a block of flats, and every one of those under a field, the mine, the wall's ring or a villagers' house: no block
     * ever went up. Its jailhouse found no lot either.)
     */
    private static final java.util.Set<String> CITYS_OWN = java.util.Set.of(Flats.BLOCK, Store.STRUCTURE, "jailhouse", "courthouse", "townhall", "inn", "bank", "museum",
        "theatre", "townlibrary", "academy");

    /** May this building go up on ground off the plan's lots: an age's, or in a grown city its flats and its big buildings? */
    static boolean asksForGround(UUID village, String project) {
        if (project.equals("house") || project.equals("well")) return false;
        return ASKED.contains(project) || CITYS_OWN.contains(project) && com.jrpetty.mcassistant.village.Ledger.buildings(village).size() >= CITY;
    }

    /** Looks with no lot of the plan that would do before an age's building goes up at the town's edge. */
    static final int EDGE_AFTER = 3;
    /** [near435] As many buildings as this, and a gap among them is looked for before the ground past the last of them. */
    private static final int CITY = 40;
    private static final String LOOKED = "age.looked.";
    private static final Map<String, Integer> BARE = new ConcurrentHashMap<>();
    /** [landed439] By town and building: when ground for it was first looked for since the world was opened; how long its land is waited for. */
    private static final Map<String, Long> SINCE = new ConcurrentHashMap<>();
    private static final long LAND_WAIT = 2400L;

    /** [landed439] Is the ground for this one only waited for till its land is in (looked for again in a minute, not a quarter of a day on)? */
    static boolean landComing(UUID village, String project, long now) {
        Long first = SINCE.get(village + "|" + project);
        return first != null && now >= first && now - first < LAND_WAIT;
    }
    /** [landed439] Places passed over in the last look (nearer in than the one found) because their land was not there yet. */
    private static final int[] UNSEEN = { 0 };

    /**
     * An age's building that no lot of the plan will take, look after look, set out at the town's edge, its door to the town
     * (as a knight's manor is: KnightManors.find). A Diamond Age river town of seventy had forty-four lots big enough for its
     * chapel, every one under its fields or its mine, on the wall's ring, across the river, against a neighbour or on a cliff;
     * without the chapel the age could never come. Null until it has missed {@link #EDGE_AFTER} looks, or with no ground.
     */
    @javax.annotation.Nullable
    static Villages.Site edge(ServerLevel level, Villages.Village v, String project) {
        if (!asksForGround(v.id(), project)) return null;
        String k = v.id() + "|" + project;
        // [restart432] The count kept with the town: a world opened for half an hour an evening began it again every time, and a city of three
        // hundred stood in its Iron Age for weeks for want of a lot for its chapel, always five looks short of the edge of the town.
        if (!BARE.containsKey(k)) BARE.put(k, (int) WarBooks.num(com.jrpetty.mcassistant.village.Ledger.note(v.id(), LOOKED + project), 0));
        int looks = BARE.merge(k, 1, Integer::sum);
        if (looks <= EDGE_AFTER) com.jrpetty.mcassistant.village.Ledger.note(v.id(), LOOKED + project, Integer.toString(looks));
        if (looks < EDGE_AFTER) return null;
        UNSEEN[0] = 0;
        Villages.Site s = edgeGround(level, v, project);
        // [landed439] Not while the land nearer in is still loading: a city chose three seconds after its world was opened, out of the little
        // that was there, and somewhere else again each time it was opened. A few minutes, then with what there is.
        long now = level.getGameTime(), first = SINCE.computeIfAbsent(k, x -> now);
        if (UNSEEN[0] > 0 && now >= first && now - first < LAND_WAIT) return null;
        if (s == null && SiteWhy.LOG) com.mojang.logging.LogUtils.getLogger().info("[MCA-SITEWHY] {}: no ground at the town's edge for the {} either",
            Villages.name(v.id()), project);
        if (s != null) {
            BARE.remove(k);
            SINCE.remove(k);
            com.jrpetty.mcassistant.village.Ledger.forget(v.id(), LOOKED + project);
            com.mojang.logging.LogUtils.getLogger().info("[MCA-BUILD] {}: the {} goes up at the town's edge, at {}, {} (no lot of the plan would take it)",
                Villages.name(v.id()), project, s.anchor().getX(), s.anchor().getZ());
        }
        return s;
    }

    /** Ground at the town's edge for it: rings out past its buildings (its colonies aside) in sixteen directions, the nearest
     *  first; level and dry (KnightManors.level), clear of its buildings and the ground set out for others, off its fields,
     *  its mine, its wall's ring, its railways, the flood's ground, a player's building and any other town's. */
    @javax.annotation.Nullable
    static Villages.Site edgeGround(ServerLevel level, Villages.Village v, String project) {
        Villages.Site flat = edgeGround(level, v, project, false);
        if (flat != null && (com.jrpetty.mcassistant.village.Ledger.buildings(v.id()).size() < CITY || out(v, flat) <= WALK)) return flat;
        Villages.Site slope = edgeGround(level, v, project, true);
        if (flat == null || slope == null) return flat != null ? flat : slope;
        // [near439] A slope nearer in that a few hands can level, before level ground out past everybody: weighed by the earth to move and by
        // everybody's walk to it ever after. (A city's hall was set out three hundred blocks from its square, half its houses inside a hundred
        // and fifteen, for the first level place there was.)
        return earth(level, project, slope) + EACH_BLOCK * out(v, slope) < EACH_BLOCK * out(v, flat) ? slope : flat;
    }

    /** [near439] As far as this from the square and level ground is near enough; and what a block of the way is worth in blocks of earth. */
    private static final int WALK = 130, EACH_BLOCK = 6;

    private static int out(Villages.Village v, Villages.Site s) {
        return (int) Math.hypot(s.anchor().getX() - v.centre().getX(), s.anchor().getZ() - v.centre().getZ());
    }

    private static int earth(ServerLevel level, String project, Villages.Site s) {
        int[] half = com.jrpetty.mcassistant.entity.goal.Blueprints.has(project)
            ? com.jrpetty.mcassistant.entity.goal.Blueprints.fullHalf(project) : com.jrpetty.mcassistant.entity.goal.BuildGoal.footprint(project);
        boolean turned = s.facing().getAxis() == net.minecraft.core.Direction.Axis.X;
        int[] w = sloping(level, s.anchor().getX(), s.anchor().getZ(), turned ? half[1] : half[0], turned ? half[0] : half[1]);
        return w == null ? MOST_EARTH : w[1];
    }

    /**
     * [strait483] Is a place past the edge of the town's walking map joined to what it shows by dry land? Straight in from it: no more than a brook to
     * cross, no cliff, and the first ground the map shows walked to. (Past that edge anything went: an island town, its island full, set its hall out two
     * hundred and thirty blocks from its square, on the far shore.)
     */
    private static boolean overland(ServerLevel level, Reach walk, BlockPos c, int x, int z) {
        double dx = c.getX() - x, dz = c.getZ() - z, far = Math.hypot(dx, dz);
        int wet = 0, last = Integer.MIN_VALUE;
        for (int d = 0; d < far; d += 2) {
            int px = x + (int) Math.round(dx * d / far), pz = z + (int) Math.round(dz * d / far);
            if (walk.covers(px, pz)) return walk.reaches(px, pz, 4);
            if (!Arrived.here(level, px >> 4, pz >> 4)) return false;
            int y = Terraform.groundY(level, px, pz);
            if (y == Integer.MIN_VALUE || last != Integer.MIN_VALUE && Math.abs(y - last) > 4) return false;
            last = y;
            wet = level.getFluidState(new BlockPos(px, y, pz)).isEmpty() ? 0 : wet + 1;
            if (wet > 2) return false;
        }
        return false;
    }

    /** Tests: is this place joined to the town dry (overland)? */
    public static boolean overlandForTests(ServerLevel level, Villages.Village v, int x, int z) {
        Reach walk = Reach.again(level, v.id(), v.centre());
        return walk != null && !walk.covers(x, z) && overland(level, walk, v.centre(), x, z);
    }

    /** @param sloping no level ground anywhere: a slope the town's hands can level instead, the least earth to move there is. */
    @javax.annotation.Nullable
    private static Villages.Site edgeGround(ServerLevel level, Villages.Village v, String project, boolean sloping) {
        java.util.UUID id = v.id();
        Villages.Site best = null;
        int least = Integer.MAX_VALUE;
        BlockPos c = v.centre();
        int[] half = com.jrpetty.mcassistant.entity.goal.Blueprints.has(project)
            ? com.jrpetty.mcassistant.entity.goal.Blueprints.fullHalf(project) : com.jrpetty.mcassistant.entity.goal.BuildGoal.footprint(project);
        int mine = Math.max(half[0], half[1]);
        int reach = 16;
        List<Integer> off = new java.util.ArrayList<>();
        List<com.jrpetty.mcassistant.village.Ledger.Building> built = com.jrpetty.mcassistant.village.Ledger.buildings(id);
        for (com.jrpetty.mcassistant.village.Ledger.Building b : built) {
            if (Footways.skip(b.structure())) continue;                   // the wall, the storehouse in its shed, the colonies far off
            int[] h = com.jrpetty.mcassistant.entity.goal.BuildGoal.footprint(BigPremises.drawingOf(b));
            double d = Math.sqrt(b.anchor().distSqr(new BlockPos(c.getX(), b.anchor().getY(), c.getZ())));
            if (d > 3 * Villages.VILLAGE_RANGE) continue;
            off.add((int) d);
            reach = Math.max(reach, (int) Math.ceil(d) + Math.max(h[0], h[1]));
        }
        // [begun484] And what a closed world left half up and nobody has gone back to yet: in the first minutes after one was opened a chapel was set out
        // across a corner terrace with its walls standing, and the two of them went up through each other.
        Map<String, Villages.Site> others = new java.util.HashMap<>(HomeSites.begun(id));
        others.putAll(Villages.sitesOf(id));
        // [0.381.0] Only ground the town walks to. The nearest level ground past its last building was the far shore for a town on
        // a lake: its hall was set out there on its eighteenth day, its builders walked up and down their own bank with the load in
        // their packs, and a hundred and twenty folk sat in the Stone Age. Nothing out there to walk to: a gap inside the town, off
        // its square and its streets.
        Reach walk = Reach.again(level, id, c);
        List<Integer> rings = new java.util.ArrayList<>();
        // [near435] A city: a gap among its buildings first, from the half of them outwards, the nearest the square of all. (The last house of a
        // city of three hundred stood two hundred and twenty blocks out, and its chapel went up past it: five minutes' walk of a Sunday.)
        if (off.size() >= CITY) {
            java.util.Collections.sort(off);
            for (int ring = Math.max(mine + 28, off.get(off.size() / 2)); ring < reach + mine + 4; ring += 6) rings.add(ring);
        }
        int among = rings.size();
        for (int ring = reach + mine + 4; ring <= reach + mine + 40; ring += 6) rings.add(ring);
        int outer = rings.size();
        for (int ring = mine + 28; ring < reach + mine + 4; ring += 6) rings.add(ring);
        for (int n = 0; n < rings.size(); n++) {
            boolean past = n >= among && n < outer;
            // [gaps440] In a city a place every ten blocks round the ring: at two hundred blocks out, thirty-two of them left forty blocks between
            // one and the next, and a gap that would have taken the store was never looked at.
            int ring = rings.get(n), ways = Math.max(past ? 16 : 32, off.size() >= CITY ? Math.min(128, (int) (Math.PI * 2 * ring / 10)) : 0);
            for (int i = 0; i < ways; i++) {
                double ang = Math.PI * 2 * i / ways;
                int x = c.getX() + (int) Math.round(Math.cos(ang) * ring), z = c.getZ() + (int) Math.round(Math.sin(ang) * ring);
                if (!Arrived.here(level, x >> 4, z >> 4)) { UNSEEN[0]++; continue; }
                // [edge489] What is quickly told first, and the looks over the ground itself (the street under it, the dry way in from it) only for a place
                // nothing else rules out: four thousand places, asked the long way round, were a third of a second in one tick.
                if (walk != null && walk.covers(x, z) && !walk.reaches(x, z, mine + 2)) continue;
                net.minecraft.core.Direction back = Math.abs(Math.cos(ang)) >= Math.abs(Math.sin(ang))
                    ? (Math.cos(ang) > 0 ? net.minecraft.core.Direction.EAST : net.minecraft.core.Direction.WEST)
                    : (Math.sin(ang) > 0 ? net.minecraft.core.Direction.SOUTH : net.minecraft.core.Direction.NORTH);
                boolean turned = back.getAxis() == net.minecraft.core.Direction.Axis.X;
                int hx = turned ? half[1] : half[0], hz = turned ? half[0] : half[1];
                if (sloping && EACH_BLOCK * ring >= least) continue;
                boolean clear = true;
                for (com.jrpetty.mcassistant.village.Ledger.Building b : built) {
                    if (Footways.skip(b.structure())) continue;
                    int[] h = com.jrpetty.mcassistant.entity.goal.BuildGoal.footprint(BigPremises.drawingOf(b));
                    if (Math.abs(b.anchor().getX() - x) <= h[0] + hx + 4 && Math.abs(b.anchor().getZ() - z) <= h[1] + hz + 4) { clear = false; break; }
                }
                for (Map.Entry<String, Villages.Site> o : others.entrySet()) {
                    if (o.getKey().equals(project)) continue;
                    BlockPos a = o.getValue().anchor();
                    int[] h = com.jrpetty.mcassistant.entity.goal.BuildGoal.footprint(HomeSites.drawing(o.getKey()));
                    int off2 = Math.max(2 * mine + 6, mine + Math.max(h[0], h[1]) + 4);          // (it may be the bigger of the two)
                    if (Math.abs(a.getX() - x) <= off2 && Math.abs(a.getZ() - z) <= off2) { clear = false; break; }
                }
                if (!clear) continue;
                int dx = x - c.getX(), dz = z - c.getZ();
                if (Villages.onFarmland(id, dx, dz, hx, hz) || MineGround.anyMeets(x - hx - 1, z - hz - 1, x + hx + 1, z + hz + 1)
                    || CastleWall.onRing(id, dx, dz, hx, hz) || Railways.crosses(id, x - hx, z - hz, x + hx, z + hz)) continue;
                if (setAside(id, x - hx, z - hz, x + hx, z + hz)) continue;
                if (!past && onAStreet(v, x, z, mine)) continue;
                if (walk != null && !walk.covers(x, z) && !overland(level, walk, c, x, z)) continue;
                int[] slope = sloping ? sloping(level, x, z, hx, hz) : null;
                BlockPos ground = !sloping ? KnightManors.level(level, x, z, hx, hz) : slope == null ? null : new BlockPos(x, slope[0], z);
                if (ground == null || sloping && slope[1] + EACH_BLOCK * ring >= least) continue;
                if (Floods.lowGround(id, ground) || PlayerGap.crowds(level, id, ground, hx, hz)) continue;
                Villages.Village other = Villages.nearest(level, ground, Villages.VILLAGE_RANGE);
                if (other != null && !other.id().equals(id)) continue;
                if (VanillaVillages.meets(level, x - hx, z - hz, x + hx, z + hz, VanillaVillages.margin(level, id))) continue;
                if (!sloping) return new Villages.Site(ground, back, 0);
                least = slope[1] + EACH_BLOCK * ring;
                best = new Villages.Site(ground, back, 0);
            }
        }
        return best;
    }

    /**
     * [aside484] Ground the town has set aside for something of its own: a park, the market place, a sports ground, the quarry, the harbour, a way down to
     * the mine. The plan's lots have always asked; out here nobody did, and a town put its jailhouse down in the middle of its big park, half laid out.
     */
    public static boolean setAside(java.util.UUID id, int x0, int z0, int x1, int z1) {
        return SiteClaims.meets(id, x0, z0, x1, z1, 1, "plot", "plaza", "mine", "wall", "field") != null;
    }

    /** The most earth moved for a building set on a slope, and the most its ground may rise across it. */
    private static final int MOST_EARTH = 1200, MOST_RISE = 9;

    /**
     * [0.381.0] A slope that can be levelled for a footprint so many each way: the floor's height (the middle of its columns) and the
     * blocks to cut and fill; null for ground that is wet, too steep, or has anything on it but earth, stone, plants and trees. A hill
     * town had not a level place big enough for its hall inside its walk, and stood in the Stone Age with hands to spare.
     */
    @javax.annotation.Nullable
    private static int[] sloping(ServerLevel level, int x, int z, int hx, int hz) {
        int[] tops = new int[(2 * hx + 1) * (2 * hz + 1)];
        int n = 0, lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int dx = -hx; dx <= hx; dx++) {
            for (int dz = -hz; dz <= hz; dz++) {
                if (!Arrived.here(level, (x + dx) >> 4, (z + dz) >> 4)) return null;
                int h = com.jrpetty.mcassistant.entity.goal.BuildGoal.groundTop(level, x + dx, z + dz);
                BlockPos top = new BlockPos(x + dx, h - 1, z + dz);
                net.minecraft.world.level.block.state.BlockState s = level.getBlockState(top);
                if (!s.getFluidState().isEmpty() || !Terraform.natural(s) && !s.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD)
                    || PlayerBlocks.placed(level, top)) return null;
                lo = Math.min(lo, h);
                hi = Math.max(hi, h);
                if (hi - lo > MOST_RISE) return null;
                tops[n++] = h;
            }
        }
        java.util.Arrays.sort(tops);
        int floor = tops[n / 2], work = 0;
        for (int h : tops) work += Math.abs(h - floor);
        return work > MOST_EARTH ? null : new int[]{ floor, work };
    }

    /** [0.381.0] Does a building this big here lie on the town's square or a street of its plan? */
    private static boolean onAStreet(Villages.Village v, int x, int z, int half) {
        for (int dx = -half; dx <= half; dx += 3) {
            for (int dz = -half; dz <= half; dz += 3) if (Footways.street(v, x + dx, z + dz) || Footways.square(v, x + dx, z + dz)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ [0.381.0] ground nobody can walk to

    /** Looks running, a while apart, that find a building's ground cut off from the town before it is given up. */
    static final int CUT_OFF_LOOKS = 3;
    private static final long CUT_OFF_EVERY = 2000L;
    /** By town and building: when last looked, and how many looks running found it cut off. */
    private static final Map<String, long[]> CUT_OFF = new ConcurrentHashMap<>();

    /**
     * [0.381.0] Is the ground set out for this age's building cut off from the town: loaded, inside its survey, and not to be walked
     * to on look after look? Its crossing gone, the land cut since, or never to be walked to at all: another lot, then, begun or not.
     */
    static boolean cutOff(ServerLevel level, Villages.Village v, String project, Villages.Site site) {
        if (site.radius() > 0 || !asksForGround(v.id(), project) || !Villages.usesALot(project)) return false;
        long now = level.getGameTime();
        long[] c = CUT_OFF.computeIfAbsent(v.id() + "|" + project, k -> new long[]{ now - CUT_OFF_EVERY, 0 });
        if (now >= c[0] && now - c[0] < CUT_OFF_EVERY) return false;
        c[0] = now;
        int x = site.anchor().getX(), z = site.anchor().getZ();
        if (!Arrived.here(level, site.anchor())) return false;
        Reach walk = Reach.again(level, v.id(), v.centre());
        if (walk == null || !walk.covers(x, z)) return false;
        int[] half = com.jrpetty.mcassistant.entity.goal.BuildGoal.footprint(project);
        if (walk.reaches(x, z, Math.max(half[0], half[1]) + 4)) { c[1] = 0; return false; }
        if (++c[1] < CUT_OFF_LOOKS) return false;
        CUT_OFF.remove(v.id() + "|" + project);
        BARE.put(v.id() + "|" + project, EDGE_AFTER);                       // no lot of the plan either: the town's edge at once
        com.mojang.logging.LogUtils.getLogger().info("[MCA-BUILD] {}: the ground for the {} at {}, {} is cut off from the town: another lot for it",
            Villages.name(v.id()), project, x, z);
        return true;
    }

    /** Tests: a look with no lot of the plan for it (edge). */
    @javax.annotation.Nullable
    public static Villages.Site edgeForTests(ServerLevel level, Villages.Village v, String project) {
        return edge(level, v, project);
    }

    /** Tests: the edge's count for this building, as if it had missed so many looks. */
    public static void bareForTests(java.util.UUID village, String project, int looks) {
        BARE.put(village + "|" + project, looks);
    }
}
