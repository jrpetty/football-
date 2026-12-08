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
            addRenderableWidget(Button.builder(Component.literal("Accept " + inv.f[1]), b -> send("accept|" + inv.f[0]))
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
            boolean captain = "1".equals(t.f[4]);
            int my = y + 54;
            String game = t.f[3];
            List<String> positions = game.equals("basketball") ? List.of("", "Guard", "Forward", "Centre") : List.of("", "Keeper", "Defence", "Midfield", "Attack");
            for (Line m : of("M")) {
                if (my > y + 200) break;
                if (captain) {
                    String pos = m.f[3];
                    int i = Math.max(0, positions.indexOf(pos));
                    String next = positions.get((i + 1) % positions.size());
                    addRenderableWidget(Button.builder(Component.literal(pos.isEmpty() ? "-" : pos), b -> send("pos|" + m.f[0] + "|" + next + "|" + m.f[4]))
                        .bounds(x + 120, my, 62, 14).build());
                    addRenderableWidget(Button.builder(Component.literal("1".equals(m.f[4]) ? "Starts" : "Bench"),
                        b -> send("pos|" + m.f[0] + "|" + m.f[3] + "|" + ("1".equals(m.f[4]) ? "0" : "1"))).bounds(x + 184, my, 40, 14).build());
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
                    addRenderableWidget(Button.builder(Component.literal("Ask"), b -> send("folk|" + f.f[0])).bounds(x + 352, ry, 40, 14).build());
                    ry += 15;
                }
                for (Line p : of("P")) {
                    if (ry > y + 200) break;
                    addRenderableWidget(Button.builder(Component.literal("Invite"), b -> send("player|" + p.f[0])).bounds(x + 352, ry, 40, 14).build());
                    ry += 15;
                }
            } else if (tab.equals("play")) {
                for (Line s : of("S")) {
                    if (ry > y + 200) break;
                    addRenderableWidget(Button.builder(Component.literal("Football"), b -> send("challenge|" + s.f[0] + "|football")).bounds(x + 300, ry, 50, 14).build());
                    addRenderableWidget(Button.builder(Component.literal("Hoops"), b -> send("challenge|" + s.f[0] + "|basketball")).bounds(x + 352, ry, 40, 14).build());
                    ry += 15;
                }
            }
        }
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x + 340, y + 204, 52, 16).build());
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        int x = left(), y = top();
        g.fill(x - 4, y - 4, x + 400, y + 226, 0xE0141A14);
        g.fill(x - 4, y - 4, x + 400, y + 12, 0xFF2E4A2E);
        g.drawString(font, "Team Sheet", x + 2, y, 0xFFFFFFFF, false);
        List<Line> team = of("T");
        if (team.isEmpty()) {
            g.drawString(font, "Start a team: a name, a colour, a game.", x + 8, y + 24, 0xFFE0E0D0, false);
            super.render(g, mx, my, pt);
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
            super.render(g, mx, my, pt);
            Line t = team.get(0);
            int c = parse(t.f[2]);
            g.fill(x + 8, y + 18, x + 20, y + 30, 0xFF000000 | c);
            g.drawString(font, t.f[1] + " (" + t.f[3] + ")", x + 26, y + 20, 0xFFFFFFFF, false);
            g.drawString(font, clip(t.f[5], 210), x + 8, y + 36, 0xFFA0C0A0, false);
            int ry = y + 54;
            for (Line m : of("M")) {
                if (ry > y + 200) break;
                g.drawString(font, m.f[5] + ". " + clip(m.f[1], 92) + ("1".equals(m.f[2]) ? " *" : ""), x + 8, ry + 3, "1".equals(m.f[4]) ? 0xFFFFFFFF : 0xFF909090, false);
                if (!"1".equals(t.f[4])) g.drawString(font, m.f[3], x + 120, ry + 3, 0xFFB0B0A0, false);
                ry += 15;
            }
            ry = y + 58;
            int rx = x + 230;
            switch (tab) {
                case "ask" -> {
                    for (Line f : of("F")) {
                        if (ry > y + 200) break;
                        int like = parse(f.f[2]);
                        g.drawString(font, clip(f.f[1], 96) + " (" + (like >= 8 ? "a friend" : like >= 0 ? "knows you" : "cool") + ")", rx, ry + 3,
                            like >= 8 ? 0xFFB0E0A0 : 0xFFC0C0B0, false);
                        ry += 15;
                    }
                    for (Line p : of("P")) {
                        if (ry > y + 200) break;
                        g.drawString(font, clip(p.f[1], 96) + " (a player)", rx, ry + 3, 0xFFE0D0A0, false);
                        ry += 15;
                    }
                    if (of("F").isEmpty() && of("P").isEmpty()) g.drawString(font, "Nobody near to ask.", rx, ry + 3, 0xFF909090, false);
                }
                case "league" -> {
                    g.drawString(font, "Team          P  W  D  L   Pts", rx, ry, 0xFFB8E0A0, false);
                    ry += 12;
                    for (Line l : of("L")) {
                        if (ry > y + 200) break;
                        g.fill(rx, ry, rx + 6, ry + 7, 0xFF000000 | parse(l.f[9]));
                        g.drawString(font, clip(l.f[0], 70), rx + 9, ry, 0xFFFFFFFF, false);
                        g.drawString(font, l.f[1] + "  " + l.f[2] + "  " + l.f[3] + "  " + l.f[4] + "   " + l.f[8], rx + 84, ry, 0xFFFFFFFF, false);
                        ry += 11;
                    }
                }
                default -> {
                    String have = "";
                    for (Line v : of("V")) have = v.f[0];
                    g.drawString(font, have.isEmpty() ? "The town has nowhere to play yet." : "Grounds: " + have, rx, y + 200, 0xFF909090, false);
                    for (Line s : of("S")) {
                        if (ry > y + 200) break;
                        g.fill(rx, ry + 2, rx + 6, ry + 10, 0xFF000000 | parse(s.f[2]));
                        g.drawString(font, clip(s.f[1], 60), rx + 9, ry + 3, 0xFFFFFFFF, false);
                        ry += 15;
                    }
                }
            }
            if (!of("R").isEmpty()) g.drawString(font, "Last: " + clip(of("R").get(0).f[0], 150), x + 64, y + 208, 0xFFA0A090, false);
        }
        int iy = y + 18;
        for (Line inv : of("I")) {
            g.drawString(font, "Asked by:", x + 230, iy - 9, 0xFFE0D0A0, false);
            iy += 18;
        }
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
