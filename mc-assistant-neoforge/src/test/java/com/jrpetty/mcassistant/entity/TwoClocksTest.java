package com.jrpetty.mcassistant.entity;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [0.382.0] No round that asks two clocks for an exact tick. A handler kept by the server's tick count ({@code getTickCount() % 20
 * == 13}) that calls something kept by one exact tick of the world's age ({@code getGameTime() % 1200 == 77}) runs in one loaded
 * world in twenty, and never in the rest: the two start apart. The ground crew's round was one, and in every other world nobody dug
 * any ground. Ask the inner one for a stretch as long as the outer one's step ({@link Turns#now}).
 */
class TwoClocksTest {

    private static final Pattern METHOD = Pattern.compile(
        "^    (?:@\\w+(?:\\([^)]*\\))? )*(?:(?:public|private|protected|static|final|synchronized) )*[\\w<>\\[\\], .?]+ (\\w+)\\(.*$");
    private static final Pattern SERVER = Pattern.compile("getTickCount\\(\\) % (\\w+) (?:!=|==) \\d+");
    private static final Pattern SERVER_VAR = Pattern.compile("\\btick % (\\w+) (?:!=|==) \\d+");
    private static final Pattern WORLD = Pattern.compile("(?:getGameTime\\(\\)|\\bnow\\b|\\bgt\\b) % (\\w+) (?:!=|==) \\d+");
    private static final Pattern NUMBER = Pattern.compile("static final (?:int|long) (\\w+) = ([\\d_]+)L?;");
    private static final Pattern NAME = Pattern.compile("(?:\\b(\\w+)(?:\\.|::))?\\b(\\w+)\\b(?=\\(|\\))");

    private record Method(String file, String name, List<String> lines, int at) {}

    private final Map<String, List<Method>> methods = new HashMap<>();
    private final Map<String, Long> numbers = new HashMap<>();

    @Test
    void everyRoundKeepsToOneClock() throws IOException {
        Path root = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        if (!Files.isDirectory(root.resolve("src/main/java"))) root = root.resolve("mc-assistant-neoforge");
        try (Stream<Path> files = Files.walk(root.resolve("src/main/java"))) {
            for (Path f : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".java"))::iterator) {
                read(f.getFileName().toString().replace(".java", ""), Files.readAllLines(f, StandardCharsets.UTF_8));
            }
        }
        assertTrue(methods.size() > 5000, "the methods read: " + methods.size());
        assertEquals(Set.of(), missing(), "rounds that ask two clocks for an exact tick (Turns)");
    }

    /** The two clocks caught where they are asked for, straight or a call or two down. */
    @Test
    void aRoundThatAsksTwoClocksIsFound() {
        read("Ditch", List.of("    static void onServerTick(Event e) {", "        if (e.getServer().getTickCount() % 2 != 0) return;", "        look(level);", "    }",
            "    static void look(ServerLevel level) {", "        if (level.getGameTime() % 8 != 0) return;", "    }"));
        read("Fair", List.of("    static void onServerTick(Event e) {", "        int tick = e.getServer().getTickCount();", "        if (tick % 20 != 13) return;", "        Stall.open(level);", "    }"));
        read("Stall", List.of("    static void open(ServerLevel level) {", "        if (level.getGameTime() % 1200L == 77L) lay(level);", "        if (level.getGameTime() % 1200L < 20L) sweep(level);", "    }"));
        read("Pitch", List.of("    static void onServerTick(Event e) {", "        int tick = e.getServer().getTickCount();", "        Ball.roll(level);",
            "        if (tick % 20 == 9) Fair.rest(level);", "    }"));
        read("Ball", List.of("    static void roll(ServerLevel level) {", "        if (level.getGameTime() % 5 == 0) kick(level);", "    }"));
        assertEquals(2, missing().size(), missing().toString());          // the ditch and the stall; not the ball, rolled every tick
    }

    private void read(String file, List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            Matcher n = NUMBER.matcher(lines.get(i));
            if (n.find()) numbers.put(file + "." + n.group(1), Long.parseLong(n.group(2).replace("_", "")));
            Matcher m = METHOD.matcher(lines.get(i));
            if (!m.matches() || lines.get(i).stripTrailing().endsWith(";")) continue;
            int end = i;
            while (end < lines.size() - 1 && !lines.get(end).startsWith("    }")) end++;
            methods.computeIfAbsent(file + "." + m.group(1), k -> new ArrayList<>()).add(new Method(file, m.group(1), lines.subList(i, end + 1), i + 1));
        }
    }

    private Set<String> missing() {
        Set<String> out = new TreeSet<>();
        for (Map.Entry<String, List<Method>> e : methods.entrySet()) {
            for (Method m : e.getValue()) {
                boolean kept = m.lines.stream().anyMatch(l -> l.contains("int tick = ") && l.contains("getTickCount()"));
                for (int i = 0; i < m.lines.size(); i++) {
                    String l = m.lines.get(i);
                    Matcher s = SERVER.matcher(l), v = SERVER_VAR.matcher(l);
                    long step = s.find() ? value(m.file, s.group(1)) : kept && v.find() ? value(m.file, v.group(1)) : 0;
                    if (step <= 1) continue;
                    // What it keeps: all that comes after it ("% 20 != 13) return"), its block ("% 20 == 13) {"), or its own line.
                    int to = m.lines.size();
                    if (!l.contains("return") && !l.contains("continue")) {
                        to = i + 1;
                        if (l.stripTrailing().endsWith("{")) {
                            String close = l.substring(0, l.length() - l.stripLeading().length()) + "}";
                            while (to < m.lines.size() && !m.lines.get(to).startsWith(close)) to++;
                        }
                    }
                    kept(new Method(m.file, m.name, m.lines.subList(i, to), m.at + i), step, 0, new HashSet<>(), e.getKey(), out);
                }
            }
        }
        return out;
    }

    private void below(String at, long step, int deep, Set<String> seen, String from, Set<String> out) {
        if (deep > 4 || !seen.add(at)) return;
        for (Method m : methods.getOrDefault(at, List.of())) kept(m, step, deep, seen, from, out);
    }

    private void kept(Method m, long step, int deep, Set<String> seen, String from, Set<String> out) {
        for (int i = 0; i < m.lines.size(); i++) {
            String l = m.lines.get(i);
            Matcher w = WORLD.matcher(l);
            while (w.find()) {
                long every = value(m.file, w.group(1));
                if (every > 1 && gcd(every, step) > 1) out.add(from + " (every " + step + ") -> " + m.file + "." + m.name + ":" + (m.at + i) + " (one tick in " + every + ")");
            }
            Matcher c = NAME.matcher(l);
            while (c.find()) {
                String next = (c.group(1) == null ? m.file : c.group(1)) + "." + c.group(2);
                if (methods.containsKey(next)) below(next, step, deep + 1, seen, from, out);
            }
        }
    }

    private long value(String file, String s) {
        String n = s.replace("_", "").replaceAll("[lL]$", "");
        return n.chars().allMatch(Character::isDigit) ? Long.parseLong(n) : numbers.getOrDefault(file + "." + s, 0L);
    }

    private static long gcd(long a, long b) { return b == 0 ? a : gcd(b, a % b); }
}
