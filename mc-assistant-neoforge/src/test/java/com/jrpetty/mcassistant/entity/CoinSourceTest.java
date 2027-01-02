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
 * [soak6] No coin out of nothing, kept so: every line of the main code that puts coin into a purse ({@code earn}, {@code paid}),
 * the treasury ({@code Ledger.addCoins}, {@code Businesses.toTreasury}), a till, the bank's vault, a household's savings or
 * a trip's purse must be on the reviewed list (src/test/resources/organic/coin-baseline.txt) with its class: struck from
 * real metal (MINT), from outside the town and booked in the census (INFLOW), out of a player's coin (PLAYER), out of
 * another counted holder (TRANSFER), or staging (TEST). A new such line fails here until it says where its coin comes from.
 * The runtime half is the daily census (CoinCensus.morning: drift is coin no booked flow explains; EconSoakGameTests).
 * Staging and command files (operator only), the admin tools and the client are exempt.
 */
class CoinSourceTest {

    static final Pattern CREDIT = Pattern.compile("(\\.earn\\((?!\")|\\.paid\\((?!\\))|Ledger\\.addCoins\\(|Businesses\\.toTreasury\\("
        + "|\\btill\\s*\\+=|\\bcash\\s*\\+=|\\.saved\\s*\\+=|\\.purse\\s*\\+=|\\bpence\\s*\\+=)");
    static final Pattern DECL = Pattern.compile("(public|static|private|protected)[^=]*\\b(earn|paid|addCoins|toTreasury)\\s*\\(");
    static final Pattern EXEMPT = Pattern.compile("(Stage\\.java|Commands\\.java|/client/|/admin/|/Showcase\\.java|/Gallery\\.java|/WorkDemo\\.java)");
    static final Set<String> CLASSES = Set.of("MINT", "INFLOW", "PLAYER", "TRANSFER", "TEST");

    private static Path project() {
        Path p = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        return Files.isDirectory(p.resolve("src/main/java")) ? p : p.resolve("mc-assistant-neoforge");
    }

    @Test
    void everyCoinSaysWhereItComesFrom() throws IOException {
        Path root = project().resolve("src/main/java");
        Set<String> listed = new HashSet<>();
        List<String> bad = new ArrayList<>();
        for (String line : Files.readAllLines(project().resolve("src/test/resources/organic/coin-baseline.txt"), StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) continue;
            // CLASS|file|line|reason: the line may hold bars of its own ("||"), the reason none.
            int a = line.indexOf('|'), b = a < 0 ? -1 : line.indexOf('|', a + 1), z = line.lastIndexOf('|');
            if (a < 0 || b < 0 || z <= b || !CLASSES.contains(line.substring(0, a)) || line.substring(z + 1).isBlank()) bad.add(line);
            else listed.add(line.substring(a + 1, z));
        }
        assertTrue(bad.isEmpty(), "coin baseline lines with no class or reason: " + bad);
        List<String> unlisted = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path f : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".java"))::iterator) {
                String rel = root.relativize(f).toString().replace('\\', '/');
                if (EXEMPT.matcher("/" + rel).find()) continue;
                List<String> lines = Files.readAllLines(f, StandardCharsets.UTF_8);
                for (int i = 0; i < lines.size(); i++) {
                    String l = lines.get(i), t = l.trim();
                    if (!CREDIT.matcher(l).find() || t.startsWith("*") || t.startsWith("//") || t.startsWith("/*") || DECL.matcher(l).find()) continue;
                    String norm = String.join(" ", t.split("\\s+"));
                    if (!listed.contains(rel + "|" + norm)) unlisted.add(rel + ":" + (i + 1) + ": " + norm);
                }
            }
        }
        assertTrue(unlisted.isEmpty(), unlisted.size() + " new line(s) putting coin somewhere with no source: take it from a counted "
            + "holder (or strike it from metal, or book it as an inflow) and list it in coin-baseline.txt with its class and reason:\n"
            + String.join("\n", unlisted));
    }

    @Test
    void theCensusKnowsEveryWayIn() throws IOException {
        String census = Files.readString(project().resolve("src/main/java/com/jrpetty/mcassistant/entity/CoinCensus.java"), StandardCharsets.UTF_8);
        for (String f : List.of("MINT", "FOUNDERS", "EXPORT", "VISITOR_IN", "MIGRANT_IN", "PLAYER_IN")) {
            assertTrue(Pattern.compile("\\b" + f + "\\(").matcher(census).find(), "CoinCensus.Flow has " + f);
        }
    }
}
