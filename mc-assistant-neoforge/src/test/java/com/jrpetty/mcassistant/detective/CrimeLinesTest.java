package com.jrpetty.mcassistant.detective;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [crimelines] A child's report fits the crime, for every kind there is; and every line pool in the crime, police, justice,
 * court, jail and watch code has six ways or more.
 */
class CrimeLinesTest {

    /** The files whose enums name the kinds of crime: the petty one's, the detective's, the court's. */
    private static final String[][] ENUMS = {{"entity/Crime.java", "Kind"}, {"entity/Mystery.java", "Kind"}, {"entity/Justice.java", "Charge"}};
    /** Only these have anybody hurt in them. */
    private static final Set<String> HURT = Set.of("ASSAULT", "MURDER", "MANSLAUGHTER");
    private static final String[] BODY_WORDS = {"lying", "won't get up", "won't wake", "hurt", "scary", "not moving", "very still", "on the ground",
        "dead", "fell over"};
    private static final String[] GRIM = {"blood", "gore", "guts", "suicide", "kill myself", "hang myself", "corpse", "stab", "slit", "knife"};

    private static Path project() {
        Path p = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        return Files.isDirectory(p.resolve("src/main/java")) ? p : p.resolve("mc-assistant-neoforge");
    }

    private static Path code() {
        return project().resolve("src/main/java/com/jrpetty/mcassistant");
    }

    /** Every kind of crime the code knows, read from the enums themselves so a new kind can't slip past. */
    static Set<String> kinds() throws IOException {
        Set<String> out = new LinkedHashSet<>();
        for (String[] e : ENUMS) {
            String src = Files.readString(code().resolve(e[0]), StandardCharsets.UTF_8);
            Matcher m = Pattern.compile("enum " + e[1] + "\\s*\\{(.*?);", Pattern.DOTALL).matcher(src);
            assertTrue(m.find(), "no enum " + e[1] + " in " + e[0]);
            Matcher c = Pattern.compile("(?m)^\\s*([A-Z_]+)\\s*\\(").matcher(m.group(1));
            while (c.find()) out.add(c.group(1));
        }
        assertTrue(out.size() >= 15, "kinds read: " + out);
        return out;
    }

    @Test
    @DisplayName("every kind of crime has a child's report and a child's account of its own, six ways or more, nothing grim")
    void childLinesByKind() throws IOException {
        for (String kind : kinds()) {
            String[] report = ReportLines.childPool(kind), saw = ReportLines.childSawPool(kind);
            assertNotSame(ReportLines.CHILD, report, kind + " has no child's report of its own");
            assertTrue(report.length >= 6, kind + " child report lines: " + report.length);
            assertTrue(saw.length >= 6, kind + " child account lines: " + saw.length);
            if (!HURT.contains(kind)) assertNotSame(ReportLines.CHILD_SAW, saw, kind + " has no child's account of its own");
            for (String l : report) {
                assertTrue(l.contains("{place}"), kind + ": a child's report says where: " + l);
                String said = Lines.fill(l, "place", "the well", "thing", ReportLines.childThing(kind, "a window"));
                assertFalse(said.contains("{"), kind + ": a placeholder left: " + said);
                assertFalse(l.contains("{what}") || l.contains("{victim}") || l.contains("{name}"), kind + ": a child gives no names: " + l);
                assertTrue(said.length() <= 170, kind + ": too long for a bubble: " + said);
            }
            for (String l : saw) assertFalse(l.contains("{"), kind + ": a child's account has no placeholders: " + l);
            for (String l : concat(report, saw)) {
                String low = l.toLowerCase(Locale.ROOT);
                for (String g : GRIM) assertFalse(low.matches("(?s).*\\b" + g + "\\b.*"), kind + " says \"" + g + "\": " + l);
                if (HURT.contains(kind)) continue;
                for (String w : BODY_WORDS) assertFalse(low.matches("(?s).*\\b" + Pattern.quote(w) + "\\b.*"), kind + ": a child speaks of somebody hurt: " + l);
            }
        }
        // A lifted purse is a lifted purse.
        String purse = String.join(" ", ReportLines.childPool("PICKPOCKET")).toLowerCase(Locale.ROOT);
        assertTrue(purse.contains("pocket") || purse.contains("purse"), purse);
        assertTrue(String.join(" ", ReportLines.childPool("VANDALISM")).contains("{thing}"), "vandalism says what was broken");
        assertTrue(ReportLines.childThing("VANDALISM", "a lamp").equals("a lamp"), ReportLines.childThing("VANDALISM", "a lamp"));
        assertTrue(ReportLines.childThing("SHOPLIFTING", "a bread").equals("a loaf of bread"), ReportLines.childThing("SHOPLIFTING", "a bread"));
        assertTrue(ReportLines.childThing("SHOPLIFTING", "").equals("something"), ReportLines.childThing("SHOPLIFTING", ""));
    }

    private static String[] concat(String[] a, String[] b) {
        String[] out = new String[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    // ------------------------------------------------------------------ six ways or more, everywhere in the area

    /** The crime, police, justice, court, jail and watch files (with the whole of detective/). */
    static final String[] AREA = ("Accusations Arrests Assize Bailiff Bench Bodies BodyEntity Breadcrumbs Casework Court Crime CrimeBoard Detective "
        + "Docket FolkCrimes Incidents Inquiry Jail Jury Justice LawBook Laws Misdeeds Mischief Mystery NightWatch Outlaws Panic Patrols "
        + "PlayerCases PlayerLaw PlayerSuspects PlayerTrail Police Prisoners Questioning Reporting Restraint Roster Scene SearchParties Trial "
        + "Watch WatchClears WatchDogs WatchHouse WatchKit WatchRanks Witness").split(" ");
    private static final Pattern PICK = Pattern.compile("(?<![\\w.])(?:(?:FolkTalk|Lines|ReportLines|Recall)\\.)?pick\\s*\\(");
    private static final Pattern DECL = Pattern.compile("(?:static|private|public)[\\w\\s.<>\\[\\]]*String\\s+$");

    @Test
    @DisplayName("every pick of lines in the crime and justice code has six options or more")
    void sixWaysEverywhere() throws IOException {
        List<Path> files = new ArrayList<>();
        try (var s = Files.list(code().resolve("detective"))) {
            s.filter(p -> p.toString().endsWith(".java")).sorted().forEach(files::add);
        }
        for (String n : AREA) {
            Path p = code().resolve("entity/" + n + ".java");
            if (Files.exists(p)) files.add(p);
        }
        List<String> shortOnes = new ArrayList<>();
        int pools = 0;
        for (Path f : files) {
            String src = blankComments(Files.readString(f, StandardCharsets.UTF_8));
            Matcher m = PICK.matcher(src);
            while (m.find()) {
                if (DECL.matcher(src.substring(Math.max(0, m.start() - 80), m.start())).find()) continue;
                List<String> args = args(src, m.end());
                List<String> opts = args.subList(Math.min(1, args.size()), args.size());
                if (opts.stream().noneMatch(o -> o.contains("\""))) continue;          // pick(r, SOME_POOL): counted where it's declared
                pools++;
                if (opts.size() < 6) {
                    int line = (int) src.substring(0, m.start()).chars().filter(c -> c == '\n').count() + 1;
                    shortOnes.add(code().relativize(f) + ":" + line + " (" + opts.size() + ")");
                }
            }
        }
        assertTrue(pools > 200, "picks found: " + pools);
        assertTrue(shortOnes.isEmpty(), shortOnes.size() + " picks with fewer than six lines: " + shortOnes);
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
    static String blankComments(String s) {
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
