package com.jrpetty.mcassistant.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [social] What folk say on their outings (OutingLines, Outings, StreetAmenities) is said six ways at least: every pick
 * of lines, and the young's exchanges.
 */
class SocialLinesTest {

    private static Path code() {
        Path p = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        Path root = Files.isDirectory(p.resolve("src/main/java")) ? p : p.resolve("mc-assistant-neoforge");
        return root.resolve("src/main/java/com/jrpetty/mcassistant");
    }

    private static final Pattern PICK = Pattern.compile("(?<![\\w.])(?:(?:FolkTalk|OutingLines)\\.)?pick\\s*\\(");

    @Test
    @DisplayName("every pick of the outings' lines has six options or more")
    void sixWays() throws IOException {
        List<String> shortOnes = new ArrayList<>();
        int pools = 0;
        for (String n : new String[]{ "OutingLines", "Outings", "StreetAmenities", "Seating", "Attractiveness" }) {
            String src = blank(Files.readString(code().resolve("entity/" + n + ".java"), StandardCharsets.UTF_8));
            Matcher m = PICK.matcher(src);
            while (m.find()) {
                if (src.substring(Math.max(0, m.start() - 40), m.start()).contains("static String")) continue;   // its own declaration
                List<String> args = args(src, m.end());
                List<String> opts = args.subList(Math.min(1, args.size()), args.size());
                if (opts.stream().noneMatch(o -> o.contains("\""))) continue;
                pools++;
                if (opts.size() < 6) shortOnes.add(n + ":" + (src.substring(0, m.start()).chars().filter(c -> c == '\n').count() + 1) + " (" + opts.size() + ")");
            }
        }
        assertTrue(pools >= 40, "picks found: " + pools);
        assertTrue(shortOnes.isEmpty(), "picks with fewer than six lines: " + shortOnes);
        // The young's exchanges at the edge of the green: six pairs or more.
        String lines = Files.readString(code().resolve("entity/OutingLines.java"), StandardCharsets.UTF_8);
        int at = lines.indexOf("static String[] teens(");
        String body = lines.substring(at, lines.indexOf("return t[", at));
        int pairs = body.split("\\{ \"", -1).length - 1;
        assertTrue(pairs >= 6, "the young's exchanges: " + pairs);
    }

    /** The top-level, comma-separated arguments from just after an opening bracket to its close. */
    static List<String> args(String s, int from) {
        List<String> out = new ArrayList<>();
        int depth = 0, cur = from;
        for (int i = from; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\'') {
                int j = i + 1;
                while (s.charAt(j) != c) j += s.charAt(j) == '\\' ? 2 : 1;
                i = j;
            } else if (c == '(' || c == '[' || c == '{') {
                depth++;
            } else if (c == ')' || c == ']' || c == '}') {
                if (depth == 0) {
                    String last = s.substring(cur, i).trim();
                    if (!last.isEmpty()) out.add(last);
                    return out;
                }
                depth--;
            } else if (c == ',' && depth == 0) {
                out.add(s.substring(cur, i).trim());
                cur = i + 1;
            }
        }
        return out;
    }

    /** Comments blanked, strings kept. */
    static String blank(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\'') {
                int j = i + 1;
                while (s.charAt(j) != c) j += s.charAt(j) == '\\' ? 2 : 1;
                b.append(s, i, j + 1);
                i = j;
            } else if (s.startsWith("//", i)) {
                int j = s.indexOf('\n', i);
                if (j < 0) j = s.length();
                b.append(" ".repeat(j - i));
                i = j - 1;
            } else if (s.startsWith("/*", i)) {
                int j = s.indexOf("*/", i) + 2;
                for (int k = i; k < j; k++) b.append(s.charAt(k) == '\n' ? '\n' : ' ');
                i = j - 1;
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }
}
