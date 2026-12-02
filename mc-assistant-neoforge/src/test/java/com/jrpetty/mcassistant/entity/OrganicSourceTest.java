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
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [organic] Nothing out of nothing, kept so: every place in the main code that hands a {@code new ItemStack} straight to a
 * folk, the stores, a player or a container must go through {@code Mint.make(reason, ...)} or be on the reviewed list
 * (src/test/resources/organic/conjure-baseline.txt) with the reason it is not conjured. A new such place fails here until
 * it says where its thing comes from. Staging and command files (operator only) and the client are exempt.
 */
class OrganicSourceTest {

    static final Pattern SINK = Pattern.compile("(insertItem|insertGiven|intoStores|intoStoresForTests|TownWork\\.give|Crafts\\.store|\\bstore"
        + "|\\bgive|getInventory\\(\\)\\.add|spawnAtLocation|setItemSlot|setItemInHand|putInto|Stacking\\.insert|TownLod\\.store|giveBack)"
        + "\\(\\s*(?:[^(),]*,\\s*)*(?:WatchKit\\.mark\\()?new (?:net\\.minecraft\\.world\\.item\\.)?ItemStack\\(");
    static final Pattern EXEMPT = Pattern.compile("(Stage\\.java|Commands\\.java|/Showcase\\.java|/Gallery\\.java|/client/)");
    static final Set<String> REASONS = Set.of("CRAFT_FROM_INPUTS", "HARVEST", "DROP", "RETURN", "STARTING_GEAR", "BOUGHT", "VISITOR",
        "OPERATOR", "TEST", "CREATIVE", "COIN", "MOB", "RECORD");

    private static Path project() {
        Path p = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        return Files.isDirectory(p.resolve("src/main/java")) ? p : p.resolve("mc-assistant-neoforge");
    }

    @Test
    void everyNewThingSaysWhereItComesFrom() throws IOException {
        Path root = project().resolve("src/main/java");
        Set<String> listed = new HashSet<>();
        List<String> badReasons = new ArrayList<>();
        for (String line : Files.readAllLines(project().resolve("src/test/resources/organic/conjure-baseline.txt"), StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) continue;
            String[] q = line.split("\\|", 3);
            if (q.length < 3 || !REASONS.contains(q[0])) badReasons.add(line);
            else listed.add(q[1] + "|" + q[2]);
        }
        assertTrue(badReasons.isEmpty(), "baseline lines with no allowed reason: " + badReasons);
        List<String> unlisted = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path f : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".java"))::iterator) {
                String rel = root.relativize(f).toString().replace('\\', '/');
                if (EXEMPT.matcher("/" + rel).find()) continue;
                List<String> lines = Files.readAllLines(f, StandardCharsets.UTF_8);
                for (int i = 0; i < lines.size(); i++) {
                    String l = lines.get(i);
                    if (!SINK.matcher(l).find() || l.contains("Mint.")) continue;
                    String norm = String.join(" ", l.trim().split("\\s+"));
                    if (!listed.contains(rel + "|" + norm)) unlisted.add(rel + ":" + (i + 1) + ": " + norm);
                }
            }
        }
        assertTrue(unlisted.isEmpty(), unlisted.size() + " new thing(s) handed out with no source: route through Mint.make(reason, ...) "
            + "or list in conjure-baseline.txt with a reason:\n" + String.join("\n", unlisted));
    }

    @Test
    void theMintKnowsEveryAllowedReason() throws IOException {
        String mint = Files.readString(project().resolve("src/main/java/com/jrpetty/mcassistant/entity/Mint.java"), StandardCharsets.UTF_8);
        for (String r : List.of("CRAFT_FROM_INPUTS", "HARVEST", "DROP", "STARTING_GEAR", "BOUGHT", "VISITOR", "OPERATOR", "TEST", "CREATIVE", "CONJURED")) {
            assertTrue(Pattern.compile("\\b" + r + "\\b").matcher(mint).find(), "Mint.Reason has " + r);
        }
    }
}
