package com.jrpetty.mcassistant.village;

import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import com.jrpetty.mcassistant.village.SiegeSpec.Line;
import com.jrpetty.mcassistant.village.SiegeSpec.Part;
import com.jrpetty.mcassistant.village.SiegeSpec.Stuff;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [siegecraft] The engines' parts, every one whole: a recipe that makes it of the makings SiegeSpec says (the same counts
 * a town's hands take out of the stores), an unlock in the recipe book, a maker (Makers), a worth (BaseWorth), a model and
 * a sixteen-pixel texture, a name and a tooltip saying what it is part of; each engine's recipe lays out exactly its bill;
 * the advancements are there; and a wreck never gives back more than went into it. Read off the resources as they are.
 */
class SiegecraftTest {

    private static final String RES = "src/main/resources/";
    private static final String DATA = RES + "data/mc_assistant/";
    private static final String ASSETS = RES + "assets/mc_assistant/";

    private static Path project() {
        Path p = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        return Files.isDirectory(p.resolve("src/main/java")) ? p : p.resolve("mc-assistant-neoforge");
    }

    private static String read(String rel) {
        try {
            return Files.readString(project().resolve(rel), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean exists(String rel) {
        return Files.isRegularFile(project().resolve(rel));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    private static Map<String, Object> json(String rel) {
        return map(ThemeJson.parse(read(rel)));
    }

    /** What each key of a shaped recipe stands for ("tag:minecraft:logs", "item:mc_assistant:axle"), counted over its pattern. */
    private static Map<String, Integer> counted(Map<String, Object> recipe) {
        Map<String, String> key = new HashMap<>();
        map(recipe.get("key")).forEach((k, v) -> {
            Map<String, Object> i = map(v);
            key.put(k, i.containsKey("tag") ? "tag:" + i.get("tag") : "item:" + i.get("item"));
        });
        Map<String, Integer> out = new HashMap<>();
        for (Object row : (List<?>) recipe.get("pattern")) {
            for (char c : String.valueOf(row).toCharArray()) if (c != ' ') out.merge(key.get(String.valueOf(c)), 1, Integer::sum);
        }
        return out;
    }

    private static String ingredient(Stuff s) {
        return switch (s) {
            case LOGS -> "tag:minecraft:logs";
            case PLANKS -> "tag:minecraft:planks";
            case STICKS -> "item:minecraft:stick";
            case IRON -> "item:minecraft:iron_ingot";
            case NUGGETS -> "item:minecraft:iron_nugget";
            case IRON_BLOCK -> "item:minecraft:iron_block";
            case STRING -> "item:minecraft:string";
            case LEATHER -> "item:minecraft:leather";
            case WOOL -> "tag:minecraft:wool";
            case COBBLESTONE -> "item:minecraft:cobblestone";
        };
    }

    private static int resultCount(Map<String, Object> recipe) {
        Object c = map(recipe.get("result")).get("count");
        return c == null ? 1 : ((Number) c).intValue();
    }

    @Test
    @DisplayName("every part has a recipe of its makings, an unlock, a maker, a worth, a model, a texture, a name and a tooltip")
    void everyPartIsWhole() throws IOException {
        String lang = read(ASSETS + "lang/en_us.json");
        Map<String, Object> names = map(ThemeJson.parse(lang));
        String worth = String.join("\n", BaseWorth.LIST);
        String makers = read("src/main/java/com/jrpetty/mcassistant/entity/Makers.java");
        String tag = read(DATA + "tags/item/siege_parts.json");
        boolean declaredAll = Pattern.compile("for \\([^)]*SiegeSpec\\.Part p : [^)]*SiegeSpec\\.Part\\.values\\(\\)\\) \\{\\s*declare\\(p\\.id\\(\\)")
            .matcher(makers).find();
        assertTrue(declaredAll, "Makers declares every part (the loop over SiegeSpec.Part)");
        List<String> wanting = new ArrayList<>();
        for (Part p : Part.values()) {
            String id = p.id();
            String r = DATA + "recipe/" + id + ".json";
            if (!exists(r)) wanting.add(id + ": no recipe");
            else {
                Map<String, Object> recipe = json(r);
                if (!("mc_assistant:" + id).equals(map(recipe.get("result")).get("id"))) wanting.add(id + ": its recipe makes something else");
                if (resultCount(recipe) != p.made) wanting.add(id + ": its recipe makes " + resultCount(recipe) + ", SiegeSpec says " + p.made);
                Map<String, Integer> want = new HashMap<>();
                for (Line<Stuff> l : p.makings()) want.merge(ingredient(l.what()), l.n(), Integer::sum);
                if (!want.equals(counted(recipe))) wanting.add(id + ": its recipe takes " + counted(recipe) + ", SiegeSpec says " + want);
            }
            String a = DATA + "advancement/recipes/misc/" + id + ".json";
            if (!exists(a) || !read(a).contains("\"mc_assistant:" + id + "\"") || !read(a).contains("minecraft:tick")) wanting.add(id + ": no unlock in the recipe book");
            if (!Pattern.compile("(?m)^mc_assistant:" + id + " [0-9.]+ [A-Z]$").matcher(worth).find()) wanting.add(id + ": no worth in BaseWorth");
            String model = ASSETS + "models/item/" + id + ".json";
            if (!exists(model) || !read(model).contains("\"mc_assistant:item/" + id + "\"")) wanting.add(id + ": no model");
            Path png = project().resolve(ASSETS + "textures/item/" + id + ".png");
            if (!Files.isRegularFile(png)) wanting.add(id + ": no texture");
            else {
                byte[] b = Files.readAllBytes(png);
                int w = ((b[16] & 0xff) << 24) | ((b[17] & 0xff) << 16) | ((b[18] & 0xff) << 8) | (b[19] & 0xff);
                int h = ((b[20] & 0xff) << 24) | ((b[21] & 0xff) << 16) | ((b[22] & 0xff) << 8) | (b[23] & 0xff);
                if (b[1] != 'P' || w != 16 || h != 16) wanting.add(id + ": its texture is not a 16x16 PNG (" + w + "x" + h + ")");
            }
            if (!p.title.equals(names.get("item.mc_assistant." + id))) wanting.add(id + ": its name is not " + p.title);
            if (!p.partOf().equals(names.get("item.mc_assistant." + id + ".desc"))) {
                wanting.add(id + ": its tooltip is not \"" + p.partOf() + "\": " + names.get("item.mc_assistant." + id + ".desc"));
            }
            if (!tag.contains("\"mc_assistant:" + id + "\"")) wanting.add(id + ": not in the siege_parts tag");
            if (p.usedIn().isEmpty()) wanting.add(id + ": no engine wants it");
        }
        assertTrue(wanting.isEmpty(), "parts wanting: " + wanting);
    }

    @Test
    @DisplayName("each engine's recipe lays out exactly its bill of parts, and its parts only")
    void enginesAreTheirBills() {
        List<String> wrong = new ArrayList<>();
        for (Engine k : Engine.values()) {
            String id = k == Engine.RAM ? "battering_ram" : k.id();
            Map<String, Object> recipe = json(DATA + "recipe/" + id + ".json");
            Map<String, Integer> want = new HashMap<>();
            for (Line<Part> l : k.bill()) want.merge("item:mc_assistant:" + l.what().id(), l.n(), Integer::sum);
            if (!want.equals(counted(recipe))) wrong.add(id + ": " + counted(recipe) + ", its bill " + want);
            if (!("mc_assistant:" + id).equals(map(recipe.get("result")).get("id")) || resultCount(recipe) != 1) wrong.add(id + ": makes something else");
            if (!read(DATA + "tags/item/siege_engines.json").contains("\"mc_assistant:" + id + "\"")) wrong.add(id + ": not in the siege_engines tag");
            if (!read(DATA + "advancement/recipes/misc/" + id + ".json").contains("minecraft:tick")) wrong.add(id + ": not in the recipe book");
            if (k.bill().size() < 4 || k.bill().size() > 7) wrong.add(id + ": " + k.bill().size() + " kinds of part (four to seven, not too many to make)");
        }
        assertTrue(wrong.isEmpty(), "engines wrong: " + wrong);
    }

    @Test
    @DisplayName("an engine costs a survival session's makings: a trebuchet the dearest in timber, the cannon in iron")
    void costsAreFair() {
        Map<Engine, Map<Stuff, Double>> raw = new EnumMap<>(Engine.class);
        for (Engine k : Engine.values()) raw.put(k, SiegeSpec.raw(k));
        double trebWood = wood(raw.get(Engine.TREBUCHET)), trebIron = iron(raw.get(Engine.TREBUCHET));
        assertTrue(trebWood >= 12 && trebWood <= 24, "a trebuchet's timber, in logs: " + trebWood);
        assertTrue(trebIron >= 3 && trebIron <= 8, "a trebuchet's iron: " + trebIron);
        for (Engine k : Engine.values()) {
            if (k != Engine.TREBUCHET) assertTrue(wood(raw.get(k)) < trebWood, k + " cheaper in timber than a trebuchet");
            if (k != Engine.CANNON) assertTrue(iron(raw.get(k)) < iron(raw.get(Engine.CANNON)), k + " cheaper in iron than a cannon");
        }
        assertTrue(iron(raw.get(Engine.CANNON)) <= 20, "a cannon within a survival player's iron: " + iron(raw.get(Engine.CANNON)));
    }

    private static double wood(Map<Stuff, Double> raw) {
        double w = 0;
        for (Map.Entry<Stuff, Double> e : raw.entrySet()) w += e.getKey().wood * e.getValue() / 16.0;
        return w;
    }

    private static double iron(Map<Stuff, Double> raw) {
        double w = 0;
        for (Map.Entry<Stuff, Double> e : raw.entrySet()) w += e.getKey().iron * e.getValue() / 9.0;
        return w;
    }

    @Test
    @DisplayName("a wreck leaves some of what went in, never more")
    void wreckNeverMoreThanWentIn() {
        Random r = new Random(7);
        for (Engine k : Engine.values()) {
            int wood = 0, iron = 0, string = 0;
            for (Line<Part> l : k.bill()) {
                wood += l.what().wood() * l.n();
                iron += l.what().iron() * l.n();
                string += l.what().string() * l.n();
            }
            for (boolean burnt : new boolean[]{ false, true }) {
                for (int i = 0; i < 400; i++) {
                    SiegeSpec.Salvage s = SiegeSpec.salvage(k, burnt, n -> n <= 1 ? 0 : r.nextInt(n));
                    int w = s.planks() * 4 + s.charcoal() * 16, fe = s.nuggets(), st = s.string();
                    for (Map.Entry<Part, Integer> e : s.parts().entrySet()) {
                        w += e.getKey().wood() * e.getValue();
                        fe += e.getKey().iron() * e.getValue();
                        st += e.getKey().string() * e.getValue();
                        int had = k.bill().stream().filter(l -> l.what() == e.getKey()).mapToInt(Line::n).sum();
                        assertTrue(e.getValue() <= had, k + ": more " + e.getKey() + "s than it had");
                        if (burnt) assertTrue(e.getKey().fireproof(), k + ": a " + e.getKey() + " came through a fire");
                    }
                    assertTrue(w <= wood && fe <= iron && st <= string, k + (burnt ? " burnt" : "") + ": gave back " + w + "/" + wood
                        + " wood, " + fe + "/" + iron + " iron, " + st + "/" + string + " string");
                }
            }
        }
        // And something is left of a smashed engine more often than not.
        int empty = 0;
        for (int i = 0; i < 200; i++) {
            SiegeSpec.Salvage s = SiegeSpec.salvage(Engine.MANGONEL, false, n -> n <= 1 ? 0 : r.nextInt(n));
            if (s.parts().isEmpty() && s.planks() == 0 && s.nuggets() == 0) empty++;
        }
        assertEquals(0, empty, "a smashed mangonel always leaves something");
    }

    @Test
    @DisplayName("the Siegecraft advancements: a first part, a first engine, all five")
    void advancements() {
        String root = read(DATA + "advancement/siegecraft/root.json");
        assertTrue(root.contains("#mc_assistant:siege_parts") && root.contains("\"Siegecraft\"") && root.contains("background"), "the root: any part");
        String first = read(DATA + "advancement/siegecraft/bring_down_the_walls.json");
        String all = read(DATA + "advancement/siegecraft/master_engineer.json");
        for (Engine k : Engine.values()) {
            String id = "mc_assistant:" + (k == Engine.RAM ? "battering_ram" : k.id());
            assertTrue(first.contains(id) && all.contains(id), "both name " + id);
        }
        Map<String, Object> a = json(DATA + "advancement/siegecraft/master_engineer.json");
        assertEquals(5, ((List<?>) a.get("requirements")).size(), "all five wanted, each its own requirement");
        Map<String, Object> b = json(DATA + "advancement/siegecraft/bring_down_the_walls.json");
        assertEquals(1, ((List<?>) b.get("requirements")).size(), "any one will do");
    }
}
