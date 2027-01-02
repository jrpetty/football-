package com.jrpetty.mcassistant.entity;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [organic3] Nothing laid out of nothing, kept so: every place in the main code that sets a block of building stuff
 * straight into the world (a setBlock of a {@code Blocks.X} that is not air, water, fire, light or a turn of the
 * ground) must pay for it through {@code TownWood} (pay, lay, local) or be on the reviewed list
 * (src/test/resources/organic/place-baseline.txt) with the reason it is not conjured. A new such place fails here until
 * it says where its block comes from. Staging and command files (operator only) and the client are exempt.
 */
class OrganicBlockTest {

    static final Pattern SET = Pattern.compile("\\.(setBlock|setBlockAndUpdate)\\(");
    static final Pattern BLOCK = Pattern.compile("Blocks\\.([A-Z_0-9]+)");
    static final Set<String> FREE = Set.of("AIR", "CAVE_AIR", "VOID_AIR", "WATER", "LAVA", "FIRE", "SOUL_FIRE", "LIGHT", "FARMLAND",
        "DIRT_PATH", "WHEAT", "CARROTS", "POTATOES", "BEETROOTS", "NETHER_PORTAL", "SNOW");
    static final Pattern EXEMPT = Pattern.compile("(Stage\\.java|Commands\\.java|/Showcase\\.java|/Gallery\\.java|/client/)");
    /** PAID: out of the stores just before; MOVED: the same block taken up and set again, or a block's own state turned;
     *  EARTH: the ground's own earth turned (turf on earth, earth under a field); OPERATOR: a staging or test helper in a
     *  file of its own; CARRIED: an outsider's own supply (an army's camp); GAP: known unpaid, listed in the audit. */
    static final Set<String> REASONS = Set.of("PAID", "MOVED", "EARTH", "OPERATOR", "TEST", "CARRIED", "GAP");

    private static Path project() {
        Path p = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        return Files.isDirectory(p.resolve("src/main/java")) ? p : p.resolve("mc-assistant-neoforge");
    }

    static final Pattern ASKED = Pattern.compile("is\\((?:net\\.minecraft\\.world\\.level\\.block\\.)?Blocks\\.[A-Z_0-9]+\\)");

    /** Does this line set a block of building stuff (what it sets, not what it asks the world about)? */
    static boolean material(String line) {
        Matcher s = SET.matcher(line);
        if (!s.find() || line.contains("TownWood.")) return false;
        Matcher m = BLOCK.matcher(ASKED.matcher(line.substring(s.start())).replaceAll(""));
        while (m.find()) if (!FREE.contains(m.group(1))) return true;
        return false;
    }

    @Test
    void everyBlockLaidSaysWhereItComesFrom() throws IOException {
        Path root = project().resolve("src/main/java");
        Set<String> listed = new HashSet<>();
        List<String> bad = new ArrayList<>();
        for (String line : Files.readAllLines(project().resolve("src/test/resources/organic/place-baseline.txt"), StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] q = line.split("\\|", 3);
            if (q.length < 3 || !REASONS.contains(q[0])) bad.add(line);
            else listed.add(q[1] + "|" + q[2]);
        }
        assertTrue(bad.isEmpty(), "baseline lines with no allowed reason: " + bad);
        List<String> unlisted = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path f : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".java"))::iterator) {
                String rel = root.relativize(f).toString().replace('\\', '/');
                if (EXEMPT.matcher("/" + rel).find()) continue;
                List<String> lines = Files.readAllLines(f, StandardCharsets.UTF_8);
                for (int i = 0; i < lines.size(); i++) {
                    String l = lines.get(i);
                    if (!material(l)) continue;
                    String norm = String.join(" ", l.trim().split("\\s+"));
                    if (!listed.contains(rel + "|" + norm)) unlisted.add(rel + ":" + (i + 1) + ": " + norm);
                }
            }
        }
        assertTrue(unlisted.isEmpty(), unlisted.size() + " block(s) laid with no source: pay through TownWood.pay/lay "
            + "(or TownWood.local after a Crafts payment), or list in place-baseline.txt with a reason:\n" + String.join("\n", unlisted));
    }

    @Test
    void theStartingPackIsCapped() throws IOException {
        String mint = Files.readString(project().resolve("src/main/java/com/jrpetty/mcassistant/entity/Mint.java"), StandardCharsets.UTF_8);
        assertTrue(mint.contains("PACK_TOOLS = 1, PACK_VESSELS = 2"), "a pack holds one of each tool and two vessels");
        String spawner = Files.readString(project().resolve("src/main/java/com/jrpetty/mcassistant/VillageSpawner.java"), StandardCharsets.UTF_8);
        int a = spawner.indexOf("public static void starterKit("), b = spawner.indexOf("\n    }\n", a);
        String kit = spawner.substring(a, b);
        assertTrue(!kit.contains("insertGiven(") && !kit.contains("insertItem("), "the founder's kit goes through Mint.kit only");
        assertTrue(!kit.contains("SWORD") && !kit.contains("SAPLING"), "no blade and no saplings in a founder's kit");
    }
}
