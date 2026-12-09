package com.jrpetty.mcassistant.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.jrpetty.mcassistant.client.UiStyle.*;

/**
 * [eras] The town's economy (entity/EconomyEra, entity/EraDesk), opened from the town's books' header: the header band
 * with the town's name and its stage and road as a badge; down the left the road so far (the commons, barter, coin,
 * capital, each with the day it was reached and the one it stands at now), the banner, what the next stage wants as bars
 * and what is locked at this stage; on the right the plan board (a collective's lines of work, yesterday's output against
 * each target, set by the leader in steps) and the town's lean between the market and the collective, with the leader's
 * proposal to the council. The foot: the stage's own line and what the player has given to the commons. Esc back.
 */
public class EraScreen extends Screen {

    /** [econ7] The header holds the title and two lines of what the stage is; the foot three lines of its own news. */
    private static final int HEAD = 36, FOOT = 40;
    private static final String[] STAGES = { "COMMONS", "BARTER", "COIN", "CAPITAL" };
    private static final String[] STAGE_WORDS = { "Commons", "Barter", "Coin", "Capital" };
    private static final String[] STAGE_WHAT = {
        "No coin: everything shared out of the stores, by need.",
        "Folk keep a share of their work and swap it, goods for goods.",
        "Struck coin: wages, shops, stalls, the market, rent and taxes.",
        "The bank lends; shares, insurance, landlords, firms with hands." };

    @Nullable private final Screen parent;
    private CompoundTag data = new CompoundTag();
    private int left, top, w, h;
    private String said = "";
    private final List<Zone> zones = new ArrayList<>();
    @Nullable private String tip;
    private int tipX, tipY;

    private record Zone(int x, int y, int w, int h, Runnable run) {}

    EraScreen(@Nullable Screen parent) {
        super(Component.literal("The town's economy"));
        this.parent = parent;
    }

    void receive(CompoundTag t) {
        data = t;
        if (t.contains("said")) said = t.getString("said");
    }

    @Override
    protected void init() {
        w = Math.min(460, width - S4);
        h = Math.min(320, height - S4);
        left = (width - w) / 2;
        top = (height - h) / 2;
    }

    /**
     * [econ7] Nothing here: the backdrop is drawn once, under the panel, by render. Screen.render draws the background again
     * before its widgets, and drew the dim over the finished panel (the whole screen read grey but the Close button).
     */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }

    /** Lines of words wrapped to the width, so many at most (the last clipped if there is more): the y under them. */
    private int wrap(GuiGraphics g, String s, int x, int y, int w, int colour, int most) {
        if (s == null || s.isEmpty()) return y;
        List<FormattedCharSequence> lines = font.split(Component.literal(s), Math.max(20, w));
        for (int i = 0; i < lines.size() && i < most; i++) {
            if (i == most - 1 && lines.size() > most) {
                StringBuilder rest = new StringBuilder();
                lines.get(i).accept((idx, style, cp) -> { rest.appendCodePoint(cp); return true; });
                g.drawString(font, clip(font, rest + " …", w), x, y, colour, false);
            } else {
                g.drawString(font, lines.get(i), x, y, colour, false);
            }
            y += LINE;
        }
        return y;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partialTick) {
        g.fill(0, 0, width, height, BACKDROP);
        zones.clear();
        tip = null;
        shadow(g, left, top, w, h);
        panel(g, left, top, w, h);
        header(g, mx, my);
        int bodyTop = top + HEAD + S1, bodyBottom = top + h - FOOT;
        boolean wide = w >= 380;
        int lw = wide ? (w - 2 * S2 - S3) * 11 / 20 : w - 2 * S2;
        int lx = left + S2, rx = lx + lw + S3, rw = left + w - S2 - rx;
        well(g, lx, bodyTop, lw, bodyBottom - bodyTop);
        int y = road(g, lx + S1, bodyTop + S1, lw - S2, mx, my);
        y = wants(g, lx + S1, y + S1, lw - S2, bodyBottom - S1);
        locked(g, lx + S1, y + S1, lw - S2, bodyBottom - S1);
        if (wide) {
            well(g, rx, bodyTop, rw, bodyBottom - bodyTop);
            int py = plan(g, rx + S1, bodyTop + S1, rw - S2, mx, my);
            lean(g, rx + S1, py + S2, rw - S2, bodyBottom - S1, mx, my);
        }
        foot(g, mx, my);
        super.render(g, mx, my, partialTick);
        if (tip != null) UiStyle.tooltip(g, font, tip, tipX, tipY, 220);
    }

    private void tipAt(String t, int mx, int my) {
        tip = t;
        tipX = mx;
        tipY = my;
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ------------------------------------------------------------------ the header

    private void header(GuiGraphics g, int mx, int my) {
        headerBand(g, left, top, w, HEAD);
        String name = data.getString("name");
        title(g, font, clip(font, (name.isEmpty() ? "The town" : name) + "'s economy", w / 2), left + S2, top + 5);
        String sub = data.getString("what");
        int cw = font.width("Close") + 10, cx = left + w - S2 - cw;
        String label0 = data.getString("label");
        int subW = cx - S2 - (label0.isEmpty() ? 0 : font.width(label0) + 6 + S2) - (left + S2);
        wrap(g, sub, left + S2, top + 15, subW, TEXT_MUTED, 2);
        if (in(mx, my, left + S2, top + 15, subW, 20) && font.width(sub) > subW * 2) tipAt(sub, mx, my);
        boolean over = in(mx, my, cx, top + 4, cw, 18);
        button(g, font, "Close", cx, top + 4, cw, 18, State.of(true, false, over));
        zones.add(new Zone(cx, top + 4, cw, 18, this::onClose));
        String label = data.getString("label");
        if (!label.isEmpty()) {
            int bw = font.width(label) + 6, bx = cx - S2 - bw;
            badge(g, font, label, bx, top + 8, EraClient.fill(data));
            if (in(mx, my, bx, top + 8, bw, 11)) tipAt(data.getString("banner"), mx, my);
        }
    }

    // ------------------------------------------------------------------ the left: the road, the wants, what is locked

    private int road(GuiGraphics g, int x, int y, int w, int mx, int my) {
        heading(g, font, "The road so far", x, y, w);
        y += 12;
        String now = data.getString("stage");
        String days = data.getString("days");
        String route = data.getString("route");
        int at = 0;
        for (int i = 0; i < STAGES.length; i++) if (STAGES[i].equals(now)) at = i;
        int cell = (w - 3 * 6) / 4;
        for (int i = 0; i < STAGES.length; i++) {
            int cx = x + i * (cell + 6);
            boolean reached = i <= at, here = i == at;
            g.fill(cx, y, cx + cell, y + 30, here ? HIGHLIGHT : reached ? TILE_SELECTED : TILE);
            g.renderOutline(cx, y, cell, 30, here ? HIGHLIGHT_SPINE : EDGE_SOFT);
            String word = STAGE_WORDS[i] + (i >= 2 && here && !route.isEmpty() ? "" : "");
            g.drawString(font, clip(font, word, cell - 6), cx + 4, y + 4, reached ? TEXT : TEXT_FAINT, false);
            String when = dayOf(days, STAGE_WORDS[i].toLowerCase(Locale.ROOT));
            String second = here ? (i >= 2 && !route.isEmpty() ? cap(route) : "now") : reached ? when : "—";
            g.drawString(font, clip(font, second, cell - 6), cx + 4, y + 16, here ? ACCENT : TEXT_MUTED, false);
            if (i < STAGES.length - 1) g.drawString(font, "›", cx + cell + 1, y + 11, TEXT_FAINT, false);
            if (in(mx, my, cx, y, cell, 30)) tipAt(STAGE_WORDS[i] + ": " + STAGE_WHAT[i] + (reached && !when.isEmpty() ? " Reached " + when + "." : ""), mx, my);
        }
        y += 34;
        String banner = data.getString("banner");
        for (FormattedCharSequence l : font.split(Component.literal(banner + "."), w)) {
            g.drawString(font, l, x, y, "MARKET".equals(route) ? WARNING : "COLLECTIVE".equals(route) ? DANGER : SUCCESS, false);
            y += LINE;
        }
        return y;
    }

    /** The day a stage was reached, out of the days line ("commons day 1, barter day 9"), or "". */
    private static String dayOf(String days, String stage) {
        for (String part : days.split(", ")) {
            if (part.startsWith(stage + " ")) return part.substring(stage.length() + 1);
        }
        return "";
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : s.charAt(0) + s.substring(1).toLowerCase(Locale.ROOT);
    }

    private int wants(GuiGraphics g, int x, int y, int w, int bottom) {
        ListTag next = data.getList("next", Tag.TAG_COMPOUND);
        if (next.isEmpty()) return y;
        String now = data.getString("stage");
        String to = switch (now) {
            case "COMMONS" -> "barter";
            case "BARTER" -> "coin";
            default -> "capital";
        };
        heading(g, font, "To come to " + to, x, y, w);
        y += 12;
        for (int i = 0; i < next.size() && y + 11 <= bottom; i++) {
            CompoundTag n = next.getCompound(i);
            int have = n.getInt("have"), need = Math.max(1, n.getInt("need"));
            boolean done = have >= need;
            // [econ7] The number wide enough for the mint's reserve ("1240/2000"), the bar after the label, the label wrapped.
            String num = Math.max(0, have) + "/" + need;
            int numW = Math.max(28, font.width(num) + 4);
            int labelW = (w - numW) * 11 / 20;
            int bx = x + labelW, bw = w - labelW - numW - 2;
            bar(g, bx, y + 2, bw, 6, Math.min(1F, Math.max(0, have) / (float) need), done ? SUCCESS_FILL : WARNING_FILL);
            g.drawString(font, num, x + w - font.width(num), y + 1, done ? SUCCESS : TEXT_MUTED, false);
            int below = wrap(g, n.getString("what"), x, y + 1, labelW - 4, done ? SUCCESS : TEXT, 2);
            y = Math.max(y + 11, below + 1);
        }
        return y;
    }

    private void locked(GuiGraphics g, int x, int y, int w, int bottom) {
        ListTag locked = data.getList("locked", Tag.TAG_STRING);
        if (locked.isEmpty() || y + 22 > bottom) return;
        heading(g, font, "Locked at this stage", x, y, w);
        y += 12;
        int bullet = font.width("• ");
        for (int i = 0; i < locked.size() && y + LINE <= bottom; i++) {
            g.drawString(font, "•", x, y, TEXT_MUTED, false);
            y = wrap(g, locked.getString(i), x + bullet, y, w - bullet, TEXT_MUTED, Math.max(1, Math.min(2, (bottom - y) / LINE)));
        }
    }

    // ------------------------------------------------------------------ the right: the plan board, the lean

    private int plan(GuiGraphics g, int x, int y, int w, int mx, int my) {
        heading(g, font, "The plan board", x, y, w);
        y += 12;
        CompoundTag plan = data.getCompound("plan");
        boolean planned = data.getBoolean("planned"), leads = data.getBoolean("leads");
        if (!planned) {
            String why = data.getString("route").equals("MARKET") ? "This town runs on the market: prices set the work."
                : "This town has no plan yet: it is not past the market switch.";
            for (FormattedCharSequence l : font.split(Component.literal("Targets for each line of work are a collective's: the council sets them, "
                    + "the leader can step them. " + why), w)) {
                g.drawString(font, l, x, y, TEXT_MUTED, false);
                y += LINE;
            }
            return y;
        }
        ListTag lines = plan.getList("lines", Tag.TAG_COMPOUND);
        for (int i = 0; i < lines.size(); i++) {
            CompoundTag l = lines.getCompound(i);
            int target = Math.max(1, l.getInt("target")), made = l.getInt("made");
            float frac = made / (float) target;
            g.drawString(font, l.getString("words"), x, y + 1, TEXT, false);
            int bx = x + 44, bw = w - 44 - (leads ? 64 : 34);
            bar(g, bx, y + 2, bw, 6, Math.min(1F, frac), frac >= 0.9F ? SUCCESS_FILL : frac >= 0.6F ? WARNING_FILL : DANGER_FILL);
            String num = made + "/" + target + (l.getBoolean("set") ? "*" : "");
            g.drawString(font, num, bx + bw + 3, y + 1, TEXT_MUTED, false);
            if (in(mx, my, x, y, w - (leads ? 30 : 0), 11)) tipAt(l.getString("words") + ": " + made + " made yesterday of a target of " + target
                + " a day" + (l.getBoolean("set") ? " (the leader's)" : " (the council's: last week a tenth up)") + ".", mx, my);
            if (leads) {
                String line = l.getString("line");
                int px = x + w - 28;
                stepButton(g, "-", px, y, mx, my, () -> setTarget(line, Math.max(1, (int) Math.round(target * 0.9))));
                stepButton(g, "+", px + 14, y, mx, my, () -> setTarget(line, Math.max(target + 1, (int) Math.round(target * 1.1))));
            }
            y += 12;
        }
        String p = plan.getString("plan");
        if (!p.isEmpty()) {
            y += 2;
            for (FormattedCharSequence l : font.split(Component.literal(p), w)) {
                g.drawString(font, l, x, y, TEXT_MUTED, false);
                y += LINE;
            }
        }
        return y;
    }

    private void stepButton(GuiGraphics g, String label, int x, int y, int mx, int my, Runnable run) {
        boolean over = in(mx, my, x, y - 1, 12, 11);
        tile(g, x, y - 1, 12, 11, over ? State.HOVER : State.NORMAL);
        g.drawString(font, label, x + (12 - font.width(label)) / 2, y + 1, ACCENT, false);
        zones.add(new Zone(x, y - 1, 12, 11, run));
    }

    private void setTarget(String line, int target) {
        CompoundTag args = args();
        args.putString("line", line);
        args.putInt("target", target);
        EraClient.ask("target", args);
    }

    private CompoundTag args() {
        CompoundTag a = new CompoundTag();
        if (data.hasUUID("village")) a.putUUID("village", data.getUUID("village"));
        return a;
    }

    private void lean(GuiGraphics g, int x, int y, int w, int bottom, int mx, int my) {
        if (y + 40 > bottom) return;
        CompoundTag plan = data.getCompound("plan");
        int lean = plan.getInt("lean"), push = plan.getInt("push");
        heading(g, font, "The town's road", x, y, w);
        y += 12;
        g.drawString(font, "Market", x, y, TEXT_MUTED, false);
        String c = "Collective";
        g.drawString(font, c, x + w - font.width(c), y, TEXT_MUTED, false);
        int gx = x, gw = w, gy = y + 11;
        g.fill(gx, gy, gx + gw / 2, gy + 5, 0xFFD3A02A);
        g.fill(gx + gw / 2, gy, gx + gw, gy + 5, 0xFFC0503E);
        g.renderOutline(gx, gy, gw, 5, EDGE_SOFT);
        int at = gx + (int) Math.round((lean + 100) / 200.0 * (gw - 2));
        g.fill(at, gy - 2, at + 2, gy + 7, EDGE);
        if (in(mx, my, gx, gy - 2, gw, 9)) tipAt("The town's lean: " + lean + " (from -100, all for markets, to 100, all for the stores in common): its "
            + "government (" + plan.getString("gov") + "), its character, its governing parties, its folk's values, how each road has gone, and the leader's push ("
            + (push > 0 ? "for the collective" : push < 0 ? "for markets" : "none") + "). The council weighs it each week.", mx, my);
        y = gy + 10;
        if (!data.getBoolean("leads")) {
            wrap(g, "Only the town's leader puts its road to the council.", x, y, w, TEXT_FAINT, Math.max(1, (bottom - y) / LINE));
            return;
        }
        String[] labels = { "For markets", "Neither", "For the collective" };
        int[] ways = { -1, 0, 1 };
        int bw = (w - 2 * S1) / 3;
        for (int i = 0; i < 3; i++) {
            int bx = x + i * (bw + S1);
            boolean on = Integer.signum(push) == ways[i], over = in(mx, my, bx, y, bw, 16);
            button(g, font, clip(font, labels[i], bw - 4), bx, y, bw, 16, State.of(true, on, over));
            int way = ways[i];
            zones.add(new Zone(bx, y, bw, 16, () -> {
                CompoundTag a = args();
                a.putInt("way", way);
                EraClient.ask("propose", a);
            }));
        }
    }

    // ------------------------------------------------------------------ the foot

    private void foot(GuiGraphics g, int mx, int my) {
        int y = top + h - FOOT + S1;
        String own = data.getString("own");
        double given = data.getDouble("given");
        String line = own.isEmpty() ? "" : own;
        if (!data.getString("route").isEmpty() || data.getString("stage").equals("BARTER") || data.getString("stage").equals("COMMONS")) {
            if (given > 0.05) line = (line.isEmpty() ? "" : line + "  ") + String.format(Locale.ROOT, "You have given %.1f worth to the commons.", given);
        }
        int lines = said.isEmpty() ? 3 : 2;
        int under = wrap(g, line, left + S2, y, w - 2 * S2, TEXT_MUTED, lines);
        if (font.width(line) > (w - 2 * S2) * lines && in(mx, my, left + S2, y, w - 2 * S2, lines * LINE)) tipAt(line, mx, my);
        if (!said.isEmpty()) wrap(g, said, left + S2, Math.max(y + LINE, under), w - 2 * S2, ACCENT, 1);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            for (Zone z : zones) {
                if (in(mx, my, z.x(), z.y(), z.w(), z.h())) {
                    UiStyle.click();
                    z.run().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
