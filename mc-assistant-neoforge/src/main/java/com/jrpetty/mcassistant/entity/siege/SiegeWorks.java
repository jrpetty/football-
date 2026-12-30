package com.jrpetty.mcassistant.entity.siege;

import com.jrpetty.mcassistant.entity.SiegeTown;
import com.jrpetty.mcassistant.entity.Wars;
import com.jrpetty.mcassistant.village.InventionTree.Invention;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import com.jrpetty.mcassistant.village.SiegeSpec.Line;
import com.jrpetty.mcassistant.village.SiegeSpec.Part;
import com.jrpetty.mcassistant.village.SiegeSpec.Stuff;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * [siege] A town at war builds its siege train (from WarWorks.keep, the town's works on a war footing): its carpenters make
 * the engines its army will want, a piece of work at a time, at the bench by the stores, out of the stores' own logs, iron,
 * rope and stone, and its masons, fletchers and smith make the shot. [siegecraft] An engine is made as a player makes one:
 * its parts first, one making a visit (a frame, a pair of wheels, a windlass; each part's recipe, the same counts a
 * player's bench takes), each into the stores, and once its whole bill is there the parts are put together into it. A town
 * starts on an engine only when the stores run to every part it still wants, so nothing is left half made for want of
 * makings (a part already made waits in the stores for the next). Only at war, and only what the town knows: a ram any
 * town can make (a frame, an iron head, a hide roof and wheels); the trebuchet, the mangonel and the ballista once it knows
 * Siege Engines; the cannon once it knows Black Powder. What is made goes into the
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

    /** [siegecraft] A part's makings: its recipe's (data/mc_assistant/recipe), counted; a barrel's iron block as its nine bars. */
    static List<Making> makings(Part p) {
        List<Making> out = new ArrayList<>();
        for (Line<Stuff> l : p.makings()) {
            out.add(switch (l.what()) {
                case LOGS -> m("logs", s -> s.is(ItemTags.LOGS), l.n());
                case PLANKS -> m("planks", s -> s.is(ItemTags.PLANKS), l.n());
                case STICKS -> m("sticks", Items.STICK, l.n());
                case IRON -> m("iron", Items.IRON_INGOT, l.n());
                case NUGGETS -> m("iron nuggets", Items.IRON_NUGGET, l.n());
                case IRON_BLOCK -> m("iron", Items.IRON_INGOT, 9 * l.n());
                case STRING -> m("string", Items.STRING, l.n());
                case LEATHER -> m("leather", Items.LEATHER, l.n());
                case WOOL -> m("wool", s -> s.is(ItemTags.WOOL), l.n());
                case COBBLESTONE -> m("cobblestone", Items.COBBLESTONE, l.n());
            });
        }
        return merged(out);
    }

    /** The makings of these makings lists together, a kind's counts summed (two parts' iron one count). */
    static List<Making> merged(List<Making> all) {
        Map<String, Making> by = new LinkedHashMap<>();
        for (Making x : all) by.merge(x.what(), x, (a, b) -> new Making(a.what(), a.is(), a.n() + b.n()));
        return new ArrayList<>(by.values());
    }

    /**
     * The makings as the stores can give them: sticks the stores are short of cut from their planks (two planks four
     * sticks), nuggets struck from a bar (one bar nine), what is over going back into {@code over} (null: only asking).
     */
    static List<Making> cut(ServerLevel level, UUID town, List<Making> makings, @javax.annotation.Nullable List<ItemStack> over) {
        List<Making> out = new ArrayList<>();
        for (Making x : makings) {
            boolean sticks = x.what().equals("sticks"), nuggets = x.what().equals("iron nuggets");
            if ((!sticks && !nuggets) || SiegeTown.stores(level, town, x.is()) >= x.n()) {
                out.add(x);
                continue;
            }
            int each = sticks ? 4 : 9, times = (x.n() + each - 1) / each;
            out.add(sticks ? m("planks", s -> s.is(ItemTags.PLANKS), 2 * times) : m("iron", Items.IRON_INGOT, times));
            if (over != null && times * each > x.n()) over.add(new ItemStack(sticks ? Items.STICK : Items.IRON_NUGGET, times * each - x.n()));
        }
        return merged(out);
    }

    /** The parts of an engine's bill the stores do not hold yet, and how many of each. */
    static Map<Part, Integer> wanting(ServerLevel level, UUID town, Engine k) {
        Map<Part, Integer> out = new LinkedHashMap<>();
        for (Line<Part> l : k.bill()) {
            Item it = SiegeRegistry.partItem(l.what());
            int short_ = l.n() - SiegeTown.stores(level, town, s -> s.is(it));
            if (short_ > 0) out.put(l.what(), short_);
        }
        return out;
    }

    /** The raw makings of every part still wanting (a part made two at a making counted by its makings). */
    static List<Making> makings(Map<Part, Integer> wanting) {
        List<Making> all = new ArrayList<>();
        wanting.forEach((p, n) -> {
            int times = (n + p.made - 1) / p.made;
            for (Making x : makings(p)) all.add(new Making(x.what(), x.is(), x.n() * times));
        });
        return merged(all);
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
        if (Wars.enemies(town).isEmpty() && SiegeTown.footing(town) == Wars.Footing.PEACE) return "";      // [siege408] on its guard too: a quarrel is not the day to begin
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
            int have = SiegeTown.stock(level, town, s -> s.is(it)) + SiegeApi.engines(level, town, null).stream().filter(e -> e.kind() == k).toList().size()
                + com.jrpetty.mcassistant.entity.Commissions.onOrder(town, it);   // [commissions] one on order is coming
            if (have >= WANT.get(k)) continue;
            String name = k.title.toLowerCase(Locale.ROOT);
            Map<Part, Integer> wanting = wanting(level, town, k);
            if (wanting.isEmpty()) {
                // Its whole bill in the stores: put together at the bench.
                if (!SiegeTown.atWork(level, town, "siege works", bench, "putting together a " + name)) return "a hand on the way to the bench";
                for (Line<Part> l : k.bill()) {
                    Item part = SiegeRegistry.partItem(l.what());
                    SiegeTown.takeMakings(level, town, s -> s.is(part), l.n());
                }
                SiegeTown.store(level, town, new ItemStack(it));
                SiegeTown.tell(level, town, "our carpenters built a " + name + " for the war");
                return "built a " + name;
            }
            if (!runsTo(level, town, cut(level, town, makings(wanting), null), 1)) continue;
            Part p = wanting.keySet().iterator().next();
            String part = p.made == 1 ? p.one() : p.made + " " + p.title.toLowerCase(Locale.ROOT) + "s";
            if (!SiegeTown.atWork(level, town, "siege works", bench, "making " + part + " for a " + name)) return "a hand on the way to the bench";
            List<ItemStack> over = new ArrayList<>();
            for (Making m : cut(level, town, makings(p), over)) SiegeTown.takeMakings(level, town, m.is(), m.n());
            for (ItemStack o : over) SiegeTown.store(level, town, o);
            SiegeTown.store(level, town, new ItemStack(SiegeRegistry.partItem(p), p.made));
            return "made " + part + " for a " + name;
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

    /** [siege408] An engine it knows, has not got, and has the parts or the makings of (so one is coming, a making a visit)? */
    static boolean coming(ServerLevel level, UUID town) {
        for (Engine k : Engine.values()) {
            if (!knows(town, k) || SiegeTown.stock(level, town, s -> s.is(SiegeRegistry.engineItem(k))) >= WANT.get(k)) continue;
            Map<Part, Integer> wanting = wanting(level, town, k);
            if (wanting.isEmpty() || runsTo(level, town, cut(level, town, makings(wanting), null), 1)) return true;
        }
        return false;
    }

    /** Do the stores hold {@code times} of these makings, keeping back a little stone and timber for the builders? */
    static boolean runsTo(ServerLevel level, UUID town, List<Making> makings, int times) {
        for (Making m : makings) {
            int keep = m.what().equals("cobblestone") || m.what().equals("logs") || m.what().equals("planks") ? 16 : m.what().equals("wool") ? 3 : 0;
            if (SiegeTown.stores(level, town, m.is()) < m.n() * times + keep) return false;
        }
        return true;
    }
}
