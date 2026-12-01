package com.jrpetty.mcassistant.entity.siege;

import com.jrpetty.mcassistant.entity.SiegeTown;
import com.jrpetty.mcassistant.entity.Wars;
import com.jrpetty.mcassistant.village.InventionTree.Invention;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * [siege] A town at war builds its siege train (from WarWorks.keep, the town's works on a war footing): its carpenters make
 * the engines its army will want, a piece of work at a time, at the bench by the stores, out of the stores' own logs, iron,
 * rope and stone (each engine's recipe, the same counts a player's bench takes), and its masons, fletchers and smith make
 * the shot. Only at war, and only what the town knows: a ram any town can make (a log and some iron); the trebuchet, the
 * mangonel and the ballista once it knows Siege Engines; the cannon once it knows Black Powder. What is made goes into the
 * stores, and an army bringing engines to the field (SiegeApi.deploy) takes them out of there (or the armoury).
 *
 * <p>A hand walks to the bench to do it (TownJobs), so the work is seen; a town short of the makings goes without, and says so
 * in its chronicle once.
 */
public final class SiegeWorks {

    private SiegeWorks() {}

    /** How often the siege works are seen to (ticks). */
    static final long EVERY = 1200L;
    /** The engines a town at war wants in its stores, and the shot. */
    static final Map<Engine, Integer> WANT = Map.of(Engine.RAM, 1, Engine.TREBUCHET, 1, Engine.MANGONEL, 1, Engine.BALLISTA, 2, Engine.CANNON, 2);
    static final Map<Ammo, Integer> SHOT_WANT = Map.of(Ammo.STONE, 16, Ammo.BOLT, 16, Ammo.CANNONBALL, 12, Ammo.FIRE_POT, 8);

    private static final Map<UUID, Long> LAST = new ConcurrentHashMap<>();

    public static void resetForTests() {
        LAST.clear();
    }

    /** One of a recipe's makings: what, how many. */
    record Making(String what, Predicate<ItemStack> is, int n) {}

    /** An engine's makings: its recipe's (data/mc_assistant/recipe), counted. */
    static List<Making> makings(Engine k) {
        return switch (k) {
            case TREBUCHET -> List.of(m("logs", s -> s.is(ItemTags.LOGS), 4), m("iron", Items.IRON_INGOT, 2), m("string", Items.STRING, 2), m("cobblestone", Items.COBBLESTONE, 1));
            case MANGONEL -> List.of(m("logs", s -> s.is(ItemTags.LOGS), 2), m("string", Items.STRING, 2), m("planks", s -> s.is(ItemTags.PLANKS), 2), m("iron", Items.IRON_INGOT, 1));
            case BALLISTA -> List.of(m("iron", Items.IRON_INGOT, 2), m("string", Items.STRING, 3), m("logs", s -> s.is(ItemTags.LOGS), 1), m("planks", s -> s.is(ItemTags.PLANKS), 2));
            case CANNON -> List.of(m("iron", Items.IRON_INGOT, 5), m("gunpowder", Items.GUNPOWDER, 1), m("logs", s -> s.is(ItemTags.LOGS), 2), m("planks", s -> s.is(ItemTags.PLANKS), 1));
            case RAM -> List.of(m("planks", s -> s.is(ItemTags.PLANKS), 4), m("leather", Items.LEATHER, 1), m("logs", s -> s.is(ItemTags.LOGS), 2), m("iron", Items.IRON_INGOT, 1));
        };
    }

    /** A kind of shot's makings, and how many a batch makes. */
    static List<Making> makings(Ammo a) {
        return switch (a) {
            case STONE -> List.of(m("cobblestone", Items.COBBLESTONE, 4));
            case BOLT -> List.of(m("iron nugget", Items.IRON_NUGGET, 1), m("stick", Items.STICK, 1), m("feather", Items.FEATHER, 1));
            case CANNONBALL -> List.of(m("iron", Items.IRON_INGOT, 4), m("coal", Items.COAL, 1));
            case FIRE_POT -> List.of(m("brick", Items.BRICK, 2), m("coal", Items.COAL, 1), m("string", Items.STRING, 1));
        };
    }

    static int batch(Ammo a) {
        return switch (a) {
            case STONE, BOLT -> 2;
            case CANNONBALL -> 4;
            case FIRE_POT -> 1;
        };
    }

    static Making m(String what, Item item, int n) {
        return new Making(what, s -> s.is(item), n);
    }

    static Making m(String what, Predicate<ItemStack> is, int n) {
        return new Making(what, is, n);
    }

    /** May the town make this engine (it knows how)? */
    static boolean knows(UUID town, Engine k) {
        return switch (k) {
            case RAM -> true;
            case CANNON -> SiegeTown.knows(town, Invention.BLACK_POWDER);
            default -> SiegeTown.knows(town, Invention.SIEGE_ENGINES);
        };
    }

    /** Does the town's army want this kind of shot (it has, or will have, an engine that takes it)? */
    static boolean wanted(UUID town, Ammo a) {
        for (Engine k : Engine.values()) if (k.takes(a) && knows(town, k)) return true;
        return false;
    }

    /** [WarWorks.keep] At war, every minute or so: an engine (or a batch of shot) made, if the town wants one and can. */
    public static void keep(ServerLevel level, UUID town) {
        com.jrpetty.mcassistant.Guard.run("siege works", () -> keepNow(level, town));
    }

    /** What was made, or why not ("" for nothing wanted). */
    static String keepNow(ServerLevel level, UUID town) {
        if (Wars.enemies(town).isEmpty()) return "";
        long now = level.getGameTime();
        Long last = LAST.get(town);
        if (last != null && now - last < EVERY && now >= last) return "";
        LAST.put(town, now);
        return makeOne(level, town);
    }

    /** The first thing wanted that the stores run to, made (the tests call this straight). */
    public static String makeOne(ServerLevel level, UUID town) {
        BlockPos bench = SiegeTown.heart(town);
        if (bench == null) return "";
        for (Engine k : new Engine[]{ Engine.RAM, Engine.TREBUCHET, Engine.BALLISTA, Engine.MANGONEL, Engine.CANNON }) {
            if (!knows(town, k)) continue;
            Item it = SiegeRegistry.engineItem(k);
            int have = SiegeTown.stock(level, town, s -> s.is(it)) + SiegeApi.engines(level, town, null).stream().filter(e -> e.kind() == k).toList().size();
            if (have >= WANT.get(k)) continue;
            if (!runsTo(level, town, makings(k), 1)) continue;
            String what = "making a " + k.title.toLowerCase(Locale.ROOT);
            if (!SiegeTown.atWork(level, town, "siege works", bench, what)) return "a hand on the way to the bench";
            for (Making m : makings(k)) SiegeTown.takeMakings(level, town, m.is(), m.n());
            SiegeTown.store(level, town, new ItemStack(it));
            SiegeTown.tell(level, town, "our carpenters built a " + k.title.toLowerCase(Locale.ROOT) + " for the war");
            return "built a " + k.title.toLowerCase(Locale.ROOT);
        }
        for (Ammo a : Ammo.values()) {
            if (!wanted(town, a)) continue;
            Item it = SiegeRegistry.ammoItem(a);
            if (SiegeTown.stock(level, town, s -> s.is(it)) >= SHOT_WANT.get(a)) continue;
            if (!runsTo(level, town, makings(a), 1)) continue;
            if (!SiegeTown.atWork(level, town, "siege works", bench, "making " + a.word + "s")) return "a hand on the way to the bench";
            for (Making m : makings(a)) SiegeTown.takeMakings(level, town, m.is(), m.n());
            SiegeTown.store(level, town, new ItemStack(it, batch(a)));
            return "made " + batch(a) + " " + a.word + (batch(a) == 1 ? "" : "s");
        }
        return "";
    }

    /** Do the stores hold {@code times} of these makings, keeping back a little stone and timber for the builders? */
    static boolean runsTo(ServerLevel level, UUID town, List<Making> makings, int times) {
        for (Making m : makings) {
            int keep = m.what().equals("cobblestone") || m.what().equals("logs") || m.what().equals("planks") ? 16 : 0;
            if (SiegeTown.stores(level, town, m.is()) < m.n() * times + keep) return false;
        }
        return true;
    }
}
