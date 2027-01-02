package com.jrpetty.mcassistant.entity;

import com.jrpetty.mcassistant.village.Ledger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * [soak40] A sleeping town is on the map again after a restart. The towns' register lives in memory, and its folk carry
 * it: the first of a town's folk to load puts the town back (Villages.restore). A town asleep when the server stopped
 * has every one of its folk in chunks nobody holds, so after a restart nobody put it back: it was gone from every list
 * (the soak's colony Hartthorpe, "3 villages in the world" where there were four), never stepped and never woken (its
 * level is reckoned only for the towns on the register), till something chanced to load one of its folk. So a town
 * going to sleep writes where it is and how far it has got into its books, which are saved with the world, and the
 * first tick after a world opens puts every sleeping town back from them; it is forgotten again when it wakes.
 */
public final class TownRoll {

    private TownRoll() {}

    private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();

    /** The ledger's note: "v1;dimension;centre;age;roll;built,built,...". */
    static final String NOTE = "lod.where";

    /** The town goes to sleep: where it is and how far it has got, into its books. */
    static void keep(Villages.Village v) {
        Ledger.note(v.id(), NOTE, String.join(";", "v1", v.dim().location().toString(), Long.toString(v.centre().asLong()),
            Villages.ageOf(v.id()).name(), Integer.toString(Villages.headcount(v.id())), String.join(",", Villages.builtList(v.id()))));
    }

    /** The town is awake (its folk loaded carry it again). */
    static void forget(UUID village) {
        Ledger.forget(village, NOTE);
    }

    /** A world opened: every town asleep in its books and not on the register put back on it. Returns how many. */
    static int restore(MinecraftServer server) {
        int n = 0;
        List<String> names = new ArrayList<>();
        for (UUID id : Ledger.notedTowns(NOTE)) {
            if (Villages.get(id) != null) continue;
            String s = Ledger.note(id, NOTE);
            if (s == null || !s.startsWith("v1;")) continue;
            try {
                String[] p = s.split(";", -1);
                ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(p[1])));
                if (level == null) continue;
                BlockPos centre = BlockPos.of(Long.parseLong(p[2]));
                Villages.Age age = Villages.Age.valueOf(p[3]);
                int roll = Integer.parseInt(p[4]);
                List<String> built = new ArrayList<>();
                for (String b : p[5].split(",")) if (!b.isEmpty()) built.add(b);
                Villages.restore(level, id, centre, age, built, roll);
                names.add(Villages.name(id) + " (" + roll + ")");
                n++;
            } catch (RuntimeException e) {
                LOG.warn("[MCA-LOD] {}: where it sleeps could not be read ({})", id, e.toString());
            }
        }
        if (n > 0) LOG.info("[MCA-LOD] {} sleeping town(s) put back on the map from their books: {}", n, String.join(", ", names));
        return n;
    }

    // ------------------------------------------------------------------ [books457] how far a town has got, in its own books

    /** The ledger's note: "v1;age;built,built,...;structure@where,...;heart". */
    static final String BOOK = "town.far";
    /** Between looks at whether it has got any further (ticks). */
    private static final int EVERY = 100;
    /** The towns whose books have been read (or that were founded) since the world opened: what its folk remember counts for nothing after. */
    private static final java.util.Set<UUID> READ = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final java.util.Map<UUID, Integer> TOLD = new java.util.concurrent.ConcurrentHashMap<>();

    static boolean read(UUID village) { return READ.contains(village); }

    /** A town founded now: nothing in its books yet, and nothing to be read. */
    static void opened(UUID village) { READ.add(village); }

    static void closed(UUID village) {
        READ.remove(village);
        Ledger.forget(village, BOOK);
    }

    static void unread(UUID village) { READ.remove(village); }

    static void resetForTests() {
        READ.clear();
        TOLD.clear();
    }

    /**
     * A town put back on the map by its folk, put right by its books: its age as written down, and its buildings. One with nothing written yet (a
     * world from before) has the register of its buildings to go by: every one standing there that its folk do not remember is its own all the
     * same, and it is of the age its arms were last seen at.
     */
    static void settle(UUID village) {
        if (!READ.add(village)) return;
        Villages.Age had = Villages.ageOf(village), age = had;
        List<String> knew = Villages.builtList(village), built = new ArrayList<>(knew);
        java.util.Map<String, BlockPos> at = new java.util.HashMap<>();
        BlockPos heart = null;
        String s = Ledger.note(village, BOOK);
        try {
            if (s != null && s.startsWith("v1;")) {
                String[] p = s.split(";", -1);
                age = Villages.Age.valueOf(p[1]);
                List<String> wrote = new ArrayList<>();
                for (String b : p[2].split(",")) if (!b.isEmpty()) wrote.add(b);
                if (wrote.size() >= built.size()) built = wrote;
                for (String w : p[3].split(",")) {
                    int k = w.indexOf('@');
                    if (k > 0) at.put(w.substring(0, k), BlockPos.of(Long.parseLong(w.substring(k + 1))));
                }
                heart = BlockPos.of(Long.parseLong(p[4]));
            } else {
                java.util.Map<String, Integer> left = new java.util.HashMap<>();
                for (String b : knew) left.merge(b, 1, Integer::sum);
                for (Ledger.Building b : Ledger.buildings(village)) {
                    if (Ledger.raising(village, b.anchor())) continue;
                    if (left.merge(b.structure(), -1, Integer::sum) < 0) built.add(b.structure());
                }
                String seen = Ledger.note(village, "culture.arms.age");
                if (built.size() > knew.size() && seen != null && !seen.isEmpty()) {
                    int o = Integer.parseInt(seen.trim());
                    if (o > age.ordinal() && o < Villages.Age.values().length) age = Villages.Age.values()[o];
                }
            }
        } catch (RuntimeException e) {
            LOG.warn("[MCA-TOWNBOOK] {}: how far it had got could not be read ({})", village, e.toString());
            return;
        }
        if (age == had && built.size() == knew.size() && heart == null) return;
        Villages.asTheBooksHaveIt(village, age, built, at, heart);
        if (age != had || built.size() != knew.size()) {
            LOG.info("[MCA-TOWNBOOK] {}: its folk had it in {} with {} buildings; by its books, {} with {}", Villages.name(village), had.label, knew.size(), age.label, built.size());
        }
    }

    /** One of its folk come in, remembering the town so (the log: the first few behind the times). */
    static void remembered(UUID village, Villages.Age age, int built) {
        if (age.ordinal() >= Villages.ageOf(village).ordinal()) return;
        if (TOLD.merge(village, 1, Integer::sum) > 5) return;
        LOG.info("[MCA-TOWNBOOK] {}: one of its folk remembers it in {} with {} buildings, and is behind the times", Villages.name(village), age.label, built);
    }

    /** How far it has got now, written down where it has changed. */
    static void write(UUID village) {
        if (!read(village)) return;
        StringBuilder w = new StringBuilder("v1;").append(Villages.ageOf(village).name()).append(';').append(String.join(",", Villages.builtList(village))).append(';');
        boolean first = true;
        for (java.util.Map.Entry<String, BlockPos> e : Villages.builtAtAll(village).entrySet()) {
            if (!first) w.append(',');
            first = false;
            w.append(e.getKey()).append('@').append(e.getValue().asLong());
        }
        Villages.Village v = Villages.get(village);
        if (v == null) return;
        String now = w.append(';').append(v.centre().asLong()).toString();
        if (!now.equals(Ledger.note(village, BOOK))) Ledger.note(village, BOOK, now);
    }

    /** From the towns' tick. */
    static void tick(long tick) {
        for (Villages.Village v : Villages.every()) {
            settle(v.id());
            if (Math.floorMod(v.id().hashCode(), EVERY) == tick % EVERY) write(v.id());
        }
    }

    /** The world closing: every town's, before it is saved. */
    static void writeAll() {
        for (Villages.Village v : Villages.every()) write(v.id());
    }

    /** Tests: written down now, as the towns' tick does; and its books read, as when a world opens. */
    public static void writeForTests(UUID village) { write(village); }

    /** Tests: the restore run now, as the first tick after a world opens runs it. */
    public static int restoreForTests(MinecraftServer server) {
        return restore(server);
    }
}
