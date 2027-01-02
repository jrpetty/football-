package com.jrpetty.mcassistant.entity;

import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * [econ32b] Why a building's look for a lot found none: every lot of the plan passed over, counted by the reason it was
 * passed over (Villages.siteFor). The status's "no lot" line counted only the lots turned down for wet, cliff or height
 * ground, and a Diamond Age town's lighthouse and chapel read "no lot, turned down: wet 0, cliff 0, too high or low 0" for
 * days with every lot passed over for some other reason nobody could see. The last look's reasons are kept for each
 * building (the tests, the status); with {@code -Dmcassistant.sitewhy=true} each look that finds nothing is logged
 * ("[MCA-SITEWHY]").
 */
public final class SiteWhy {

    private SiteWhy() {}

    static final boolean LOG = Boolean.getBoolean("mcassistant.sitewhy");

    /** The look under way (the server's one thread looks for one lot at a time). */
    private static Map<String, Integer> now = new TreeMap<>();
    /** Each town's last look that found nothing, by building. */
    private static final Map<UUID, Map<String, String>> LAST = new ConcurrentHashMap<>();
    /** Towns whose walk has been put in the log once (sitewhy). */
    private static final Map<UUID, Long> WALKED = new ConcurrentHashMap<>();      // when its walk was last written out: once a day

    public static void resetForTests() {
        LAST.clear();
        now = new TreeMap<>();
    }

    /** [econ32d] Is the lot being looked at big enough for the building? Its reasons are counted again under "big enough". */
    private static boolean big;
    private static Map<String, Integer> bigNow = new TreeMap<>();

    /** A look begins. */
    static void begin() {
        now = new TreeMap<>();
        bigNow = new TreeMap<>();
        big = false;
        MAP.clear();
    }

    /** [econ32d] The next lot looked at, and whether the building fits it (Villages.siteFor). */
    static void lot(boolean fits, int x, int z) {
        big = fits;
        atX = x;
        atZ = z;
    }

    /** [rings490] Where the lot being looked at lies from the heart; and, with the log on, the reason by place, for a map of them. */
    private static int atX, atZ;
    private static final Map<Long, String> MAP = new java.util.HashMap<>();

    /** The reasons drawn as a map, north at the top, the heart an @: a letter a dozen blocks. */
    private static String map() {
        int r = 0;
        for (long l : MAP.keySet()) r = Math.max(r, Math.max(Math.abs((int) (l >> 32)), Math.abs((int) l)));
        if (r > 24) return "";
        StringBuilder out = new StringBuilder();
        for (int z = -r; z <= r; z++) {
            out.append('\n');
            for (int x = -r; x <= r; x++) {
                String why = MAP.get(((long) x << 32) | (z & 0xFFFFFFFFL));
                out.append(x == 0 && z == 0 ? '@' : why == null ? ' ' : why.startsWith("the next") ? 'N' : why.startsWith("the farm") ? 'F' : why.startsWith("the mine") ? 'M'
                    : why.startsWith("the wall") ? 'W' : why.startsWith("ground") ? '^' : why.startsWith("street") ? 's' : why.startsWith("ring") ? '.' : why.startsWith("not") ? '?' : why.charAt(0));
            }
        }
        return out.toString();
    }

    /** A lot passed over, for this reason. */
    static void count(String why) {
        now.merge(why, 1, Integer::sum);
        if (big) bigNow.merge(why, 1, Integer::sum);
        if (LOG) MAP.put(((long) Math.round(atX / 12f) << 32) | (Math.round(atZ / 12f) & 0xFFFFFFFFL), why);
    }

    /** The look is over: kept (and logged) if it found nothing. */
    static void end(UUID village, String project, boolean found, int candidates) {
        String line = "of " + candidates + " lots: " + now + (bigNow.isEmpty() ? "" : "; of the lots big enough for it: " + bigNow);
        if (found) {
            Map<String, String> m = LAST.get(village);
            if (m != null) m.remove(project);
            return;
        }
        LAST.computeIfAbsent(village, k -> new ConcurrentHashMap<>()).put(project, line);
        if (LOG) com.mojang.logging.LogUtils.getLogger().info("[MCA-SITEWHY] {}: no lot for the {} {}", Villages.name(village), project, line + (HomeSites.isHouse(project) ? map() : ""));
        if (LOG && now.containsKey("street not walked")) {
            net.minecraft.server.MinecraftServer server = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
            long at = server == null ? 0L : server.overworld().getGameTime();
            Long last = WALKED.get(village);
            if (last != null && at >= last && at - last < 24000L) return;
            WALKED.put(village, at);
            Villages.Village v = Villages.get(village);
            if (server != null && v != null) com.mojang.logging.LogUtils.getLogger().info("[MCA-SITEWHY] {}: {}", Villages.name(village),
                CityPlan.walkWords(server.overworld(), v));
        }
    }

    /** [home420] Did the last look for a house (the first, or one of those beside it) find no lot, for want of ground levelled for it? */
    public static boolean homesWaitOnGround(UUID village) {
        return homesWait(village, "still being levelled");
    }

    /** [street421] The same, for want of a street anybody can walk up to it? */
    public static boolean homesWaitOnStreets(UUID village) {
        return homesWait(village, "street not walked");
    }

    private static boolean homesWait(UUID village, String on) {
        Map<String, String> m = LAST.get(village);
        if (m == null) return false;
        for (Map.Entry<String, String> e : m.entrySet()) if (HomeSites.isHouse(e.getKey()) && e.getValue().contains(on)) return true;
        return false;
    }

    /** Why the last look for this building found nothing, or null. */
    public static String last(UUID village, String project) {
        Map<String, String> m = LAST.get(village);
        return m == null ? null : m.get(project);
    }
}
