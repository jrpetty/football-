package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.net.TeamActionPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * [sports6] The team sheet's page (item/TeamSheetItem; entity/SportTeams): with no team, a form to start one (its name, its
 * colour of the sixteen dyes, its game); with one, the team: its record, each player with where it plays (click to change)
 * and whether it starts (click to bench it), and three tabs: <b>Ask</b> (the folk friends near, with how well each likes
 * you, to ask onto the team; the players near, to invite), <b>League</b> (the town's table), <b>Play</b> (a side to take on,
 * at football or basketball, now). Invitations from other teams wait at the top, to accept.
 */
public class TeamScreen extends Screen {

    private final String page;
    private String tab = "ask";
    private int colour = 0x3352C0;
    private String sport = "football";
    private EditBox name;

    private record Line(String kind, String[] f) {}

    private final List<Line> lines = new ArrayList<>();

    public TeamScreen(String page) {
        super(Component.literal("Team Sheet"));
        this.page = page;
        for (String l : page.split("\n")) {
            if (l.length() < 2 || l.charAt(1) != '|') continue;
            lines.add(new Line(l.substring(0, 1), l.substring(2).split("\\|", -1)));
        }
    }

    /** The page from the server: opened, or the open one refreshed (its tab kept). */
    public static void show(String page) {
        Minecraft mc = Minecraft.getInstance();
        TeamScreen open = mc.screen instanceof TeamScreen t ? t : null;
        TeamScreen s = new TeamScreen(page);
        if (open != null) { s.tab = open.tab; s.sport = open.sport; s.colour = open.colour; }
        mc.setScreen(s);
    }

    private List<Line> of(String kind) {
        List<Line> out = new ArrayList<>();
        for (Line l : lines) if (l.kind.equals(kind)) out.add(l);
        return out;
    }

    private static void send(String action) {
        try {
            PacketDistributor.sendToServer(new TeamActionPayload(action));
        } catch (RuntimeException e) {
            // a server without the mod
        }
    }

    private int left() { return Math.max(4, width / 2 - 200); }

    private int top() { return Math.max(4, height / 2 - 112); }

    @Override
    protected void init() {
        int x = left(), y = top();
        List<Line> team = of("T");
        int iy = y + 18;
        for (Line inv : of("I")) {
            addRenderableWidget(Button.builder(Component.literal(clip("Accept " + f(inv, 1), 150)), b -> send("accept|" + f(inv, 0)))
                .bounds(x + 230, iy, 160, 16).build());
            iy += 18;
        }
        if (team.isEmpty()) {
            name = new EditBox(font, x + 8, y + 40, 200, 18, Component.literal("Team name"));
            name.setMaxLength(28);
            name.setHint(Component.literal("Your team's name"));
            addRenderableWidget(name);
            DyeColor[] dyes = DyeColor.values();
            for (int i = 0; i < dyes.length; i++) {
                int c = dyes[i].getTextureDiffuseColor() & 0xFFFFFF;
                int col = i % 8, row = i / 8;
                addRenderableWidget(Button.builder(Component.literal(""), b -> colour = c).bounds(x + 8 + col * 25, y + 72 + row * 22, 22, 18).build());
            }
            addRenderableWidget(Button.builder(Component.literal("Game: " + sport), b -> {
                sport = sport.equals("football") ? "basketball" : sport.equals("basketball") ? "any" : "football";
                b.setMessage(Component.literal("Game: " + sport));
            }).bounds(x + 8, y + 122, 120, 18).build());
            addRenderableWidget(Button.builder(Component.literal("Start the team"), b -> send("create|" + name.getValue() + "|" + colour + "|" + sport))
                .bounds(x + 8, y + 146, 120, 20).build());
        } else {
            Line t = team.get(0);
            boolean captain = "1".equals(f(t, 4));
            int my = y + 54;
            String game = f(t, 3);
            List<String> positions = game.equals("basketball") ? List.of("", "Guard", "Forward", "Centre") : List.of("", "Keeper", "Defence", "Midfield", "Attack");
            for (Line m : of("M")) {
                if (my > y + 200) break;
                if (captain) {
                    String pos = f(m, 3);
                    int i = Math.max(0, positions.indexOf(pos));
                    String next = positions.get((i + 1) % positions.size());
                    String starts = f(m, 4);
                    addRenderableWidget(Button.builder(Component.literal(pos.isEmpty() ? "-" : pos), b -> send("pos|" + f(m, 0) + "|" + next + "|" + starts))
                        .bounds(x + 120, my, 62, 14).build());
                    addRenderableWidget(Button.builder(Component.literal("1".equals(starts) ? "Starts" : "Bench"),
                        b -> send("pos|" + f(m, 0) + "|" + pos + "|" + ("1".equals(starts) ? "0" : "1"))).bounds(x + 184, my, 40, 14).build());
                }
                my += 15;
            }
            addRenderableWidget(Button.builder(Component.literal("Leave"), b -> send("leave")).bounds(x + 8, y + 204, 50, 16).build());
            int tx = x + 230;
            for (String tb : new String[]{ "ask", "league", "play" }) {
                addRenderableWidget(Button.builder(Component.literal(tb.equals("ask") ? "Ask" : tb.equals("league") ? "League" : "Play"), b -> {
                    tab = tb;
                    rebuildWidgets();
                }).bounds(tx, y + 36, 52, 16).build());
                tx += 54;
            }
            int ry = y + 58;
            if (tab.equals("ask") && captain) {
                for (Line f : of("F")) {
                    if (ry > y + 200) break;
                    addRenderableWidget(Button.builder(Component.literal("Ask"), b -> send("folk|" + f(f, 0))).bounds(x + BUTTONS, ry, 40, 14).build());
                    ry += 15;
                }
                for (Line p : of("P")) {
                    if (ry > y + 200) break;
                    addRenderableWidget(Button.builder(Component.literal("Invite"), b -> send("player|" + f(p, 0))).bounds(x + BUTTONS, ry, 40, 14).build());
                    ry += 15;
                }
            } else if (tab.equals("play")) {
                for (Line s : of("S")) {
                    if (ry > y + 180) break;
                    addRenderableWidget(Button.builder(Component.literal("Football"), b -> send("challenge|" + f(s, 0) + "|football")).bounds(x + 300, ry, 50, 14).build());
                    addRenderableWidget(Button.builder(Component.literal("Hoops"), b -> send("challenge|" + f(s, 0) + "|basketball")).bounds(x + BUTTONS, ry, 40, 14).build());
                    ry += 15;
                }
            }
        }
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x + 340, y + 204, 52, 16).build());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        // [sportfix] drawn in render, under the panel: the game's own background drawn over the panel after it (as before)
        // washed the title out to dark on dark
    }

    /** [sportfix] The right-hand column's left edge, and the left edge of its buttons (Ask, Invite). */
    private static final int RIGHT = 230, BUTTONS = 352;

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderTransparentBackground(g);
        int x = left(), y = top();
        g.fill(x - 4, y - 4, x + 400, y + 226, 0xF0141A14);
        g.renderOutline(x - 4, y - 4, 404, 230, 0xFF4E6E4E);
        g.fill(x - 3, y - 3, x + 399, y + 12, 0xFF2E5A2E);
        g.drawString(font, "Team Sheet", x + 2, y, 0xFFFFFFFF, true);
        super.render(g, mx, my, pt);
        List<Line> team = of("T");
        if (team.isEmpty()) {
            g.drawString(font, "Start a team: a name, a colour, a game.", x + 8, y + 24, 0xFFE0E0D0, false);
            DyeColor[] dyes = DyeColor.values();
            for (int i = 0; i < dyes.length; i++) {
                int c = dyes[i].getTextureDiffuseColor() & 0xFFFFFF;
                int col = i % 8, row = i / 8;
                int bx = x + 8 + col * 25, by = y + 72 + row * 22;
                g.fill(bx + 3, by + 3, bx + 19, by + 15, 0xFF000000 | c);
                if (c == colour) g.renderOutline(bx, by, 22, 18, 0xFFFFFFFF);
            }
            g.fill(x + 140, y + 122, x + 160, y + 140, 0xFF000000 | colour);
            g.drawString(font, "Ask folk friends and players onto it after.", x + 8, y + 176, 0xFFA0A090, false);
        } else {
            Line t = team.get(0);
            int c = parse(f(t, 2));
            g.fill(x + 8, y + 18, x + 20, y + 30, 0xFF000000 | c);
            g.drawString(font, clip(f(t, 1) + " (" + f(t, 3) + ")", 200), x + 26, y + 20, 0xFFFFFFFF, false);
            // The record over two lines if it wants them, never cut off.
            List<net.minecraft.util.FormattedCharSequence> rec = font.split(Component.literal(f(t, 5)), 214);
            for (int i = 0; i < Math.min(2, rec.size()); i++) g.drawString(font, rec.get(i), x + 8, y + 33 + i * 9, 0xFFA0C0A0, false);
            int ry = y + 54;
            for (Line m : of("M")) {
                if (ry > y + 200) break;
                g.drawString(font, f(m, 5) + ". " + clip(f(m, 1), 92) + ("1".equals(f(m, 2)) ? " *" : ""), x + 8, ry + 3, "1".equals(f(m, 4)) ? 0xFFFFFFFF : 0xFF909090, false);
                if (!"1".equals(f(t, 4))) g.drawString(font, f(m, 3), x + 120, ry + 3, 0xFFB0B0A0, false);
                ry += 15;
            }
            ry = y + 58;
            int rx = x + RIGHT;
            switch (tab) {
                case "ask" -> {
                    boolean buttons = "1".equals(f(t, 4));
                    int room = (buttons ? BUTTONS - RIGHT - 4 : 400 - RIGHT - 8);
                    for (Line fl : of("F")) {
                        if (ry > y + 200) break;
                        int like = parse(f(fl, 2));
                        String how = " (" + (like >= 8 ? "a friend" : like >= 0 ? "knows you" : "cool") + ")";
                        g.drawString(font, label(f(fl, 1), how, room), rx, ry + 3, like >= 8 ? 0xFFB0E0A0 : 0xFFC0C0B0, false);
                        ry += 15;
                    }
                    for (Line p : of("P")) {
                        if (ry > y + 200) break;
                        g.drawString(font, label(f(p, 1), " (a player)", room), rx, ry + 3, 0xFFE0D0A0, false);
                        ry += 15;
                    }
                    if (of("F").isEmpty() && of("P").isEmpty()) g.drawString(font, "Nobody of the town near to ask.", rx, ry + 3, 0xFF909090, false);
                }
                case "league" -> {
                    // Each figure in its own column (the font is not monospaced: spaces never lined them up).
                    int[] col = { rx + 82, rx + 98, rx + 114, rx + 130, rx + 150 };
                    String[] head = { "P", "W", "D", "L", "Pts" };
                    g.drawString(font, "Team", rx + 9, ry, 0xFFB8E0A0, false);
                    for (int i = 0; i < head.length; i++) g.drawString(font, head[i], col[i], ry, 0xFFB8E0A0, false);
                    ry += 12;
                    for (Line l : of("L")) {
                        if (ry > y + 200) break;
                        com.jrpetty.mcassistant.sport.TeamRows.League row = com.jrpetty.mcassistant.sport.TeamRows.league(l.f);
                        g.fill(rx, ry, rx + 6, ry + 7, 0xFF000000 | row.colour());
                        g.drawString(font, clip(row.name(), 70), rx + 9, ry, 0xFFFFFFFF, false);
                        int[] n = { row.played(), row.won(), row.drawn(), row.lost(), row.points() };
                        for (int i = 0; i < n.length; i++) g.drawString(font, Integer.toString(n[i]), col[i], ry, 0xFFFFFFFF, false);
                        ry += 11;
                    }
                    if (of("L").isEmpty()) g.drawString(font, "No results yet.", rx, ry, 0xFF909090, false);
                }
                default -> {
                    String have = "";
                    for (Line v : of("V")) have = f(v, 0);
                    g.drawString(font, clip(have.isEmpty() ? "The town has nowhere to play yet." : "Grounds: " + have, 166), rx, y + 190, 0xFF909090, false);
                    for (Line s : of("S")) {
                        if (ry > y + 180) break;
                        g.fill(rx, ry + 2, rx + 6, ry + 10, 0xFF000000 | parse(f(s, 2)));
                        g.drawString(font, clip(f(s, 1), 60), rx + 9, ry + 3, 0xFFFFFFFF, false);
                        ry += 15;
                    }
                }
            }
            if (!of("R").isEmpty()) g.drawString(font, "Last: " + clip(f(of("R").get(0), 0), 150), x + 64, y + 208, 0xFFA0A090, false);
        }
        int iy = y + 18;
        for (Line inv : of("I")) {
            g.drawString(font, "Asked by:", x + RIGHT, iy - 9, 0xFFE0D0A0, false);
            iy += 18;
        }
    }

    /** [sportfix] A field of a row, or blank if the row is short (never an error). */
    private static String f(Line l, int i) {
        return com.jrpetty.mcassistant.sport.TeamRows.str(l.f, i);
    }

    /** [sportfix] A name and what follows it in so much room: the name cut short with an ellipsis, the rest kept whole. */
    private String label(String name, String after, int room) {
        int left = room - font.width(after);
        if (left < 24) return clip(name + after, room);
        return clip(name, left) + after;
    }

    private String clip(String s, int w) {
        if (font.width(s) <= w) return s;
        while (s.length() > 1 && font.width(s + "…") > w) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
