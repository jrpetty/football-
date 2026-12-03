package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.net.ParleyAskPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * [diplomacy] The negotiating table (entity/Parley): a council table drawn on parchment in a dark wood frame.
 *
 * <p><b>The table.</b> Their leader on the left (its likeness, its town, what kind of leader it is, its mood, its
 * patience running down, the relations meter, and what it thinks of you with each reason weighed); you on the right
 * (your likeness, your town's treasury, the tones you can take); between you the talk, line by line, and under it the
 * terms: each clause with who gives it, how much and for how long, a term added from the full list (those that make no
 * sense just now greyed with the reason), and the read of how they are leaning as you change them, its reasons on the
 * bar's tooltip. Propose, haggle over their counter, take it, or walk out. At the desk the same terms go by letter:
 * by the town's envoy, or sealed for a courier.
 *
 * <p><b>Treaties</b>: every treaty of your town's, in force or not, with renewal and tearing up for its leader.
 * <b>The web</b>: every town known, placed as on the map, joined by their relations (green to red), pacts doubled,
 * trade dotted gold, wars dashed, and the diplomatic news. <b>Letters</b>: the desk's post, the towns to write to, and
 * the envoys a leader names.
 */
public class ParleyScreen extends Screen {

    private static final int WOOD = 0xFF4A2F1B, WOOD_LIGHT = 0xFF6E4A2C, PAPER = 0xFFEADFBF, PAPER_DARK = 0xFFD6C79F, INK = 0xFF2B2418,
        MUTED = 0xFF5E5240, FAINT = 0xFF8A7B60, GOOD = 0xFF2E6B1E, BAD = 0xFF962F1F, GOLD = 0xFFB8891E, WAX = 0xFF8E2A22;
    private static final String[] TABS = { "The table", "Treaties", "Web of relations", "Letters" };
    private static final String[] TAB_IDS = { "talk", "treaties", "web", "letters" };

    private static CompoundTag data = new CompoundTag();
    /** The terms as you are writing them (the server's echo replaces them). */
    private static final List<CompoundTag> draft = new ArrayList<>();

    private String tab = "talk";
    private int left, top, w, h;
    private int logScroll, listScroll;
    private boolean picking;
    private final List<Hit> hits = new ArrayList<>();
    @Nullable private List<Component> tip;

    private record Hit(int x, int y, int w, int h, Runnable act) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    public ParleyScreen() {
        super(Component.literal("The negotiating table"));
    }

    /** The server's table: opens the screen if it asks to, or updates the one open. */
    public static void heard(CompoundTag d) {
        Minecraft mc = Minecraft.getInstance();
        boolean open = mc.screen instanceof ParleyScreen;
        if (!open && !d.getBoolean("open")) return;
        data = d;
        draft.clear();
        ListTag l = d.getList("draft", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) draft.add(l.getCompound(i).copy());
        if (!open) {
            ParleyScreen s = new ParleyScreen();
            s.tab = d.getString("tab").isEmpty() ? "talk" : d.getString("tab");
            if (s.tab.equals("talk") && !d.contains("them")) s.tab = "letters";
            mc.setScreen(s);
        } else {
            ParleyScreen s = (ParleyScreen) mc.screen;
            String t = d.getString("tab");
            if (!t.isEmpty() && !(t.equals("talk") && !d.contains("them"))) s.tab = t;
            s.logScroll = 0;
        }
    }

    static void ask(CompoundTag a) {
        a.putString("tab", Minecraft.getInstance().screen instanceof ParleyScreen s ? s.tab : "talk");
        PacketDistributor.sendToServer(new ParleyAskPayload(a));
    }

    static void ask(String act) {
        CompoundTag a = new CompoundTag();
        a.putString("act", act);
        ask(a);
    }

    static ListTag draftTag() {
        ListTag l = new ListTag();
        for (CompoundTag c : draft) l.add(c.copy());
        return l;
    }

    void draftChanged() {
        CompoundTag a = new CompoundTag();
        a.putString("act", "draft");
        a.put("clauses", draftTag());
        ask(a);
    }

    @Override
    protected void init() {
        w = Math.min(width - 12, 500);
        h = Math.min(height - 12, 310);
        left = (width - w) / 2;
        top = (height - h) / 2;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        ask("close");
        super.onClose();
    }

    // ------------------------------------------------------------------ painting

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        hits.clear();
        tip = null;
        // The frame: dark wood, a lighter bevel, the parchment inside.
        g.fill(left - 3, top - 3, left + w + 3, top + h + 3, 0xFF1E140C);
        g.fill(left - 2, top - 2, left + w + 2, top + h + 2, WOOD);
        g.fill(left - 2, top - 2, left + w + 2, top - 1, WOOD_LIGHT);
        g.fill(left + 2, top + 18, left + w - 2, top + h - 2, PAPER);
        g.fill(left + 2, top + h - 4, left + w - 2, top + h - 2, PAPER_DARK);
        // Tabs on the wood.
        int tx = left + 4;
        for (int i = 0; i < TABS.length; i++) {
            int tw = font.width(TABS[i]) + 14;
            boolean on = TAB_IDS[i].equals(tab), hover = mx >= tx && mx < tx + tw && my >= top && my < top + 17;
            boolean enabled = !TAB_IDS[i].equals("talk") || data.contains("them");
            g.fill(tx, top + 2, tx + tw, top + 18, on ? PAPER : hover && enabled ? WOOD_LIGHT : 0xFF5A3A22);
            g.drawString(font, TABS[i], tx + 7, top + 6, on ? INK : enabled ? 0xFFEADFBF : 0xFF8F7A62, false);
            final String id = TAB_IDS[i];
            if (enabled) hits.add(new Hit(tx, top, tw, 18, () -> { tab = id; listScroll = 0; picking = false; }));
            tx += tw + 2;
        }
        String day = "Day " + (data.getInt("day") + 1) + " · " + data.getString("mineName");
        g.drawString(font, day, left + w - 6 - font.width(day), top + 6, 0xFFD8C8A0, false);
        int x = left + 6, y = top + 22, cw = w - 12, ch = h - 28;
        switch (tab) {
            case "treaties" -> treaties(g, x, y, cw, ch, mx, my);
            case "web" -> web(g, x, y, cw, ch, mx, my);
            case "letters" -> letters(g, x, y, cw, ch, mx, my);
            default -> table(g, x, y, cw, ch, mx, my);
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        if (tip != null) UiStyle.componentTooltip(g, font, tip, mx, my);
    }

    // ------------------------------------------------------------------ the table

    private void table(GuiGraphics g, int x, int y, int cw, int ch, int mx, int my) {
        CompoundTag th = data.getCompound("them");
        if (th.isEmpty()) {
            text(g, "No talks open. Talk to a town's leader in person (\"Let's talk terms\"), or write from the Letters page.", x + 4, y + 4, cw - 8, MUTED);
            return;
        }
        int side = Math.max(96, Math.min(118, cw / 4));
        int midX = x + side + 6, midW = cw - 2 * side - 12;
        leftColumn(g, th, x, y, side, ch, mx, my);
        rightColumn(g, x + cw - side, y, side, ch, mx, my);
        // The talk.
        int termsH = Math.min(118, ch / 2 + 6);
        int logH = ch - termsH - 4;
        talk(g, midX, y, midW, logH, mx, my);
        terms(g, midX, y + logH + 4, midW, termsH, mx, my);
        if (picking) picker(g, midX, y, midW, ch, mx, my);
    }

    private void leftColumn(GuiGraphics g, CompoundTag th, int x, int y, int w, int h, int mx, int my) {
        card(g, x, y, w, h);
        LivingEntity e = null;
        try {
            String u = th.getString("uuid");
            e = FolkPortrait.find(th.getInt("entity"), u.isEmpty() ? null : UUID.fromString(u));
        } catch (IllegalArgumentException ignored) { }
        int ph = Math.min(64, h / 4);
        FolkPortrait.draw(g, font, e, th.getString("leader"), th.getInt("colour") & 0xFFFFFF, 0xFF7A5230, x + 4, y + 4, w - 8, ph, true, mx, my);
        int cy = y + ph + 7;
        g.drawString(font, clip(th.getString("leader"), w - 8), x + 4, cy, INK, false);
        cy += 10;
        small(g, clip(th.getString("town") + " · " + th.getString("gov"), (int) ((w - 8) / 0.75F)), x + 4, cy, MUTED);
        cy += 9;
        chip(g, th.getString("char"), x + 4, cy, 0xFF6B4E2E);
        int moodX = x + 8 + font.width(th.getString("char")) + 6;
        chip(g, th.getString("mood"), moodX, cy, moodColour(th.getString("mood")));
        if (mx >= x + 4 && mx < x + w && my >= cy && my < cy + 10) tip = List.of(Component.literal("A " + th.getString("char") + " leader: it " + th.getString("how") + "."));
        cy += 13;
        // Patience.
        small(g, "Patience", x + 4, cy, MUTED);
        float pat = th.getInt("patience") / (float) Math.max(1, th.getInt("patienceMax"));
        bar(g, x + 40, cy + 1, w - 46, 4, pat, pat > 0.5F ? GOOD : pat > 0.2F ? GOLD : BAD);
        cy += 9;
        // Relations: -100 to 100 about the middle.
        int rel = th.getInt("relation");
        small(g, "Relations " + (rel > 0 ? "+" : "") + rel + " · " + th.getString("terms"), x + 4, cy, MUTED);
        cy += 8;
        int bx = x + 4, bw = w - 8, mid = bx + bw / 2;
        g.fill(bx, cy, bx + bw, cy + 5, 0xFFBFAF88);
        int len = Math.round(bw / 2F * Math.abs(rel) / 100F);
        g.fill(rel >= 0 ? mid : mid - len, cy, rel >= 0 ? mid + len : mid, cy + 5, rel >= 20 ? GOOD : rel > -20 ? GOLD : BAD);
        g.fill(mid, cy - 1, mid + 1, cy + 6, INK);
        cy += 9;
        if (!th.getString("treaties").isEmpty()) {
            for (FormattedCharSequence s : font.split(Component.literal("In force: " + th.getString("treaties")), (int) ((w - 8) / 0.75F))) {
                smallSeq(g, s, x + 4, cy, GOOD);
                cy += 7;
            }
            cy += 2;
        }
        g.fill(x + 4, cy, x + w - 4, cy + 1, PAPER_DARK);
        cy += 3;
        small(g, "What they think of you", x + 4, cy, INK);
        cy += 9;
        ListTag rs = th.getList("reasons", Tag.TAG_COMPOUND);
        for (int i = 0; i < rs.size() && cy < y + h - 8; i++) {
            CompoundTag r = rs.getCompound(i);
            int wgt = r.getInt("w");
            String sign = (wgt > 0 ? "+" : "") + wgt;
            small(g, sign, x + 4, cy, wgt > 0 ? GOOD : BAD);
            List<FormattedCharSequence> lines = font.split(Component.literal(r.getString("t")), (int) ((w - 26) / 0.75F));
            for (FormattedCharSequence s : lines) {
                if (cy >= y + h - 8) break;
                smallSeq(g, s, x + 20, cy, INK);
                cy += 7;
            }
            cy += 1;
        }
    }

    private void rightColumn(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        card(g, x, y, w, h);
        Minecraft mc = Minecraft.getInstance();
        int ph = Math.min(64, h / 4);
        FolkPortrait.draw(g, font, mc.player, data.getString("playerName"), 0x6E8FB0, 0xFF2B4E7A, x + 4, y + 4, w - 8, ph, true, mx, my);
        int cy = y + ph + 7;
        g.drawString(font, clip(data.getString("playerName"), w - 8), x + 4, cy, INK, false);
        cy += 10;
        small(g, clip(data.getString("mineName") + " · treasury " + data.getInt("coins"), (int) ((w - 8) / 0.75F)), x + 4, cy, MUTED);
        cy += 9;
        if (!data.getBoolean("leader")) {
            for (FormattedCharSequence s : font.split(Component.literal("You don't lead a town: you can talk, and carry letters, but not sign."), (int) ((w - 8) / 0.75F))) {
                smallSeq(g, s, x + 4, cy, BAD);
                cy += 7;
            }
        }
        cy += 3;
        boolean live = !data.getBoolean("ended") && !data.getBoolean("letterMode");
        small(g, "Your tone", x + 4, cy, INK);
        cy += 9;
        String[][] tones = { { "COURTEOUS", "Courteous", "Kind words and good manners: everybody likes them, nobody much." },
            { "FLATTER", "Flatter", "Praise the town and its leader. Works on the proud; wears thin; a cunning one sees through it." },
            { "BLUNT", "Speak plainly", "No dressing it up. A blunt leader respects it; a proud or timid one doesn't." },
            { "THREAT", "Threaten", "Remind them of your strength. Cows the timid, angers the proud, and is remembered." },
            { "GENEROUS", "A gift", "Coin from your treasury (or purse) to theirs, before you ask for anything." } };
        for (String[] t : tones) {
            final String id = t[0];
            button(g, t[1], x + 4, cy, w - 8, 14, live, mx, my, () -> {
                CompoundTag a = new CompoundTag();
                a.putString("act", "tone");
                a.putString("tone", id);
                ask(a);
            }, t[2]);
            cy += 16;
        }
        cy += 3;
        button(g, "Small talk", x + 4, cy, w - 8, 14, live, mx, my, () -> ask("small"), "Pass the time of day. A genial leader warms to it; a blunt one wants you to get on.");
        cy += 16;
        button(g, "Ask their view of us", x + 4, cy, w - 8, 14, live, mx, my, () -> ask("opinion"), "What stands between your towns, in their words.");
        cy += 16;
        button(g, data.getBoolean("ended") ? "Leave the table" : "Walk out", x + 4, Math.max(cy + 4, y + h - 18), w - 8, 14, true, mx, my, () -> {
            if (data.getBoolean("ended") || data.getBoolean("letterMode")) onClose();
            else ask("walk");
        }, "End the talks. Walking out is remembered.");
    }

    private void talk(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        g.fill(x, y, x + w, y + h, 0xFFF3EAD0);
        g.renderOutline(x, y, w, h, PAPER_DARK);
        ListTag log = data.getList("log", Tag.TAG_COMPOUND);
        String them = data.getCompound("them").getString("leader");
        // Lay out from the bottom up.
        List<Object[]> rows = new ArrayList<>();
        int bw = w - 30;
        for (int i = 0; i < log.size(); i++) {
            CompoundTag e = log.getCompound(i);
            String who = e.getString("who");
            List<FormattedCharSequence> lines = font.split(Component.literal(e.getString("text")), who.equals("note") ? w - 16 : bw - 8);
            rows.add(new Object[]{ who, lines });
        }
        int total = 0;
        for (Object[] r : rows) total += ((List<?>) r[1]).size() * 9 + (r[0].equals("note") ? 4 : 14);
        int max = Math.max(0, total - (h - 6));
        logScroll = Math.max(0, Math.min(logScroll, max));
        int cy = y + h - 4 + logScroll;
        g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
        for (int i = rows.size() - 1; i >= 0; i--) {
            String who = (String) rows.get(i)[0];
            @SuppressWarnings("unchecked") List<FormattedCharSequence> lines = (List<FormattedCharSequence>) rows.get(i)[1];
            int bh = lines.size() * 9 + 4;
            if (who.equals("note")) {
                cy -= bh;
                for (int k = 0; k < lines.size(); k++) g.drawString(font, lines.get(k), x + 8, cy + 2 + k * 9, FAINT, false);
                continue;
            }
            int lw = 0;
            for (FormattedCharSequence s : lines) lw = Math.max(lw, font.width(s));
            boolean mine = who.equals("me");
            int bx = mine ? x + w - lw - 14 : x + 6;
            cy -= bh + 10;
            small(g, mine ? "You" : them, mine ? x + w - 8 - (int) (font.width("You") * 0.75F) : bx + 2, cy, MUTED);
            int by = cy + 8;
            g.fill(bx, by, bx + lw + 8, by + bh, mine ? 0xFFDCE6C4 : 0xFFFFF8E4);
            g.renderOutline(bx, by, lw + 8, bh, mine ? 0xFF9DB07A : 0xFFC9B88E);
            for (int k = 0; k < lines.size(); k++) g.drawString(font, lines.get(k), bx + 4, by + 3 + k * 9, INK, false);
            cy -= 2;
            if (cy < y - 40) break;
        }
        g.disableScissor();
        if (max > 0) {
            int track = h - 4, thumb = Math.max(10, track * (h - 6) / Math.max(1, total));
            int ty = y + 2 + (int) ((track - thumb) * (1 - logScroll / (double) max));
            g.fill(x + w - 3, ty, x + w - 1, ty + thumb, FAINT);
        }
        hits.add(new Hit(x, y, w, h, () -> { }));
    }

    private void terms(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        g.fill(x, y, x + w, y + h, 0xFFF0E5C6);
        g.renderOutline(x, y, w, h, 0xFF9C8A64);
        boolean letter = data.getBoolean("letterMode"), ended = data.getBoolean("ended");
        g.drawString(font, letter ? "The letter's terms" : "The terms on the table", x + 4, y + 3, INK, false);
        button(g, "+ Add a term", x + w - 70, y + 2, 66, 12, !ended && draft.size() < 8, mx, my, () -> picking = !picking, "Choose a clause to add.");
        int cy = y + 16;
        int rowsH = h - 16 - (data.contains("counter") ? 40 : 0) - 36;
        int shown = 0;
        Map<String, CompoundTag> kinds = kinds();
        for (int i = 0; i < draft.size(); i++) {
            if (cy + 12 > y + 16 + rowsH) break;
            CompoundTag c = draft.get(i);
            CompoundTag k = kinds.getOrDefault(c.getString("kind"), new CompoundTag());
            final int idx = i;
            boolean mine = !"them".equals(c.getString("giver"));
            int rx = x + 4;
            if (!k.getBoolean("mutual")) {
                String who = mine ? "We give" : "They give";
                int bw = font.width(who) + 6;
                button(g, who, rx, cy, bw, 11, !ended, mx, my, () -> { c.putString("giver", mine ? "them" : "me"); draftChanged(); }, "Who gives it: click to turn it round.");
                rx += bw + 3;
            }
            String words = words(c, k);
            int controls = (k.getBoolean("counted") ? 38 : 0) + (k.getInt("weeks") > 0 ? 38 : 0) + (k.getBoolean("third") ? 14 : 0)
                + (k.getBoolean("ware") ? 14 : 0) + 12;
            small(g, clip(words, (int) ((x + w - controls - rx - 4) / 0.75F)), rx, cy + 2, INK);
            if (mx >= rx && mx < x + w - controls && my >= cy && my < cy + 11) tip = List.of(Component.literal(words), Component.literal(k.getString("effect")).withStyle(net.minecraft.ChatFormatting.GRAY));
            int bx = x + w - controls - 2;
            if (k.getBoolean("counted")) {
                int step = c.getInt("amount") >= 100 ? 10 : c.getInt("amount") >= 20 ? 5 : 1;
                button(g, "-", bx, cy, 12, 11, !ended, mx, my, () -> { c.putInt("amount", Math.max(0, c.getInt("amount") - step)); draftChanged(); }, "Less");
                button(g, "+", bx + 24, cy, 12, 11, !ended, mx, my, () -> { c.putInt("amount", c.getInt("amount") + step); draftChanged(); }, "More");
                small(g, Integer.toString(c.getInt("amount")), bx + 13, cy + 2, INK);
                bx += 38;
            }
            if (k.getInt("weeks") > 0) {
                button(g, "<", bx, cy, 12, 11, !ended, mx, my, () -> { c.putInt("weeks", Math.max(1, weeks(c, k) - 4)); draftChanged(); }, "Shorter");
                button(g, ">", bx + 24, cy, 12, 11, !ended, mx, my, () -> { c.putInt("weeks", Math.min(104, weeks(c, k) + 4)); draftChanged(); }, "Longer");
                small(g, weeks(c, k) + "w", bx + 13, cy + 2, INK);
                bx += 38;
            }
            if (k.getBoolean("third")) {
                button(g, "@", bx, cy, 12, 11, !ended, mx, my, () -> { cycleThird(c); draftChanged(); }, "The town it is aimed at: click to change.");
                bx += 14;
            }
            if (k.getBoolean("ware")) {
                button(g, "#", bx, cy, 12, 11, !ended, mx, my, () -> { cycleWare(c); draftChanged(); }, "The ware: click to change.");
                bx += 14;
            }
            button(g, "x", bx, cy, 12, 11, !ended, mx, my, () -> { draft.remove(idx); draftChanged(); }, "Strike it out");
            cy += 13;
            shown++;
        }
        if (draft.isEmpty()) small(g, "Nothing yet. Add a term: a pact, a trade agreement, coin, goods...", x + 6, cy + 2, FAINT);
        // Their counter.
        int by = y + h - 36 - (data.contains("counter") ? 40 : 0);
        if (data.contains("counter")) {
            g.fill(x + 3, by, x + w - 3, by + 38, 0xFFF7E2C8);
            g.renderOutline(x + 3, by, w - 6, 38, WAX);
            small(g, "Their counter:", x + 7, by + 3, WAX);
            int ly = by + 11;
            for (FormattedCharSequence s : font.split(Component.literal(data.getString("counterWhy")), (int) ((w - 14) / 0.75F))) {
                if (ly > by + 30) break;
                smallSeq(g, s, x + 7, ly, INK);
                ly += 7;
            }
        }
        // The read, and the buttons.
        int ry = y + h - 34;
        int lean = data.getInt("lean");
        small(g, draft.isEmpty() ? "How they lean: —" : "How they lean: " + lean + "%" + (data.getBoolean("needsCouncil") ? " (the council must vote)" : ""), x + 4, ry, INK);
        bar(g, x + 4, ry + 8, w - 8, 5, draft.isEmpty() ? 0 : lean / 100F, lean >= 60 ? GOOD : lean >= 35 ? GOLD : BAD);
        if (mx >= x + 4 && mx < x + w - 4 && my >= ry && my < ry + 14) {
            List<Component> t = new ArrayList<>();
            t.add(Component.literal("Your clerk's read of how they'll take these terms"));
            ListTag why = data.getList("leanWhy", Tag.TAG_COMPOUND);
            for (int i = 0; i < why.size(); i++) {
                int wgt = why.getCompound(i).getInt("w");
                t.add(Component.literal((wgt > 0 ? "+" : "") + wgt + "  " + why.getCompound(i).getString("t"))
                    .withStyle(wgt > 0 ? net.minecraft.ChatFormatting.DARK_GREEN : net.minecraft.ChatFormatting.DARK_RED));
            }
            tip = t;
        }
        int bty = y + h - 17;
        boolean leader = data.getBoolean("leader");
        if (letter) {
            int bw = (w - 12) / 2;
            button(g, "Send by our envoy", x + 4, bty, bw, 14, leader && !draft.isEmpty(), mx, my, () -> propose(false), "A rider takes it; the answer comes back the same way.");
            button(g, "Seal for a courier", x + 8 + bw, bty, bw, 14, leader && !draft.isEmpty(), mx, my, () -> propose(true), "A sealed letter in your pack: anybody can carry it there, faster than you'd think.");
        } else {
            boolean counter = data.contains("counter");
            int n = counter ? 3 : 1, bw = (w - 8 - (n - 1) * 4) / n;
            button(g, "Propose", x + 4, bty, bw, 14, leader && !ended && !draft.isEmpty(), mx, my, () -> propose(false), "Put these terms to them.");
            if (counter) {
                button(g, "Haggle", x + 8 + bw, bty, bw, 14, !ended, mx, my, () -> ask("haggle"), "Ask them to meet you halfway. Costs patience.");
                button(g, "Take their terms", x + 12 + 2 * bw, bty, bw, 14, leader && !ended, mx, my, () -> ask("take"), "Sign on their counter.");
            }
        }
    }

    private void propose(boolean courier) {
        CompoundTag a = new CompoundTag();
        a.putString("act", "propose");
        a.put("clauses", draftTag());
        a.putBoolean("courier", courier);
        ask(a);
    }

    private Map<String, CompoundTag> kinds() {
        Map<String, CompoundTag> out = new HashMap<>();
        ListTag l = data.getList("kinds", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) out.put(l.getCompound(i).getString("id"), l.getCompound(i));
        return out;
    }

    private static int weeks(CompoundTag c, CompoundTag k) {
        return c.getInt("weeks") != 0 ? c.getInt("weeks") : k.getInt("weeks");
    }

    /** The clause in words, as the client can say it (the server's own words when it has sent them back). */
    private String words(CompoundTag c, CompoundTag k) {
        if (c.contains("words") && !c.getBoolean("dirty")) return c.getString("words");
        return k.getString("words");
    }

    private void cycleThird(CompoundTag c) {
        ListTag towns = data.getList("towns", Tag.TAG_COMPOUND);
        String mine = data.getString("mine"), them = data.getCompound("them").getString("id");
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < towns.size(); i++) {
            String id = towns.getCompound(i).getString("id");
            if (!id.equals(mine) && !id.equals(them) && towns.getCompound(i).getBoolean("known")) ids.add(id);
        }
        if (ids.isEmpty()) return;
        int at = ids.indexOf(c.getString("third"));
        c.putString("third", ids.get((at + 1) % ids.size()));
        c.putBoolean("dirty", true);
    }

    private void cycleWare(CompoundTag c) {
        ListTag wares = data.getList("them".equals(c.getString("giver")) ? "hostWares" : "wares", Tag.TAG_COMPOUND);
        if (wares.isEmpty()) return;
        int at = -1;
        for (int i = 0; i < wares.size(); i++) if (wares.getCompound(i).getString("id").equals(c.getString("item"))) at = i;
        CompoundTag next = wares.getCompound((at + 1) % wares.size());
        c.putString("item", next.getString("id"));
        if (c.getInt("amount") <= 0) c.putInt("amount", Math.min(16, next.getInt("n")));
        c.putBoolean("dirty", true);
    }

    /** The full list of clauses, two columns, greyed where they make no sense now. */
    private void picker(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        g.fill(x, y, x + w, y + h, 0xF2EADFBF);
        g.renderOutline(x, y, w, h, WOOD);
        g.drawString(font, "Add a term", x + 5, y + 4, INK, false);
        button(g, "Close", x + w - 40, y + 2, 36, 12, true, mx, my, () -> picking = false, "Back to the terms");
        ListTag l = data.getList("kinds", Tag.TAG_COMPOUND);
        int cols = 2, colW = (w - 12) / cols, rowH = 13;
        int perCol = (l.size() + cols - 1) / cols;
        for (int i = 0; i < l.size(); i++) {
            CompoundTag k = l.getCompound(i);
            int cx = x + 4 + (i / perCol) * (colW + 4), cy = y + 17 + (i % perCol) * rowH;
            if (cy + 12 > y + h) continue;
            String no = k.getString("no");
            button(g, k.getString("words"), cx, cy, colW, 12, no.isEmpty(), mx, my, () -> add(k),
                k.getString("effect") + (no.isEmpty() ? "" : " — not now: " + no));
        }
    }

    private void add(CompoundTag k) {
        CompoundTag c = new CompoundTag();
        c.putString("kind", k.getString("id"));
        c.putString("giver", "me");
        c.putInt("amount", switch (k.getString("id")) {
            case "TRIBUTE" -> 5;
            case "SUPPLY", "GOODS" -> 16;
            case "FOOD_AID" -> 16;
            case "MILITARY_AID" -> 2;
            case "JOINT_WORKS" -> 60;
            case "LOAN" -> 50;
            case "COINS", "REPARATIONS", "RANSOM", "ULTIMATUM" -> 20;
            default -> 0;
        });
        c.putInt("weeks", 0);
        c.putString("item", "");
        c.putString("third", "");
        c.putBoolean("dirty", true);
        if (k.getBoolean("ware")) cycleWare(c);
        if (k.getBoolean("third")) cycleThird(c);
        if (k.getString("id").equals("ULTIMATUM") || k.getString("id").equals("VASSALAGE")) c.putString("giver", "them");
        draft.add(c);
        picking = false;
        draftChanged();
    }

    // ------------------------------------------------------------------ treaties

    private void treaties(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        g.drawString(font, "The treaties of " + data.getString("mineName"), x + 2, y + 2, INK, false);
        ListTag l = data.getList("treaties", Tag.TAG_COMPOUND);
        if (l.isEmpty()) {
            text(g, "None yet. A treaty signed at the table or by letter is written here, and a copy put in your pack.", x + 2, y + 16, w - 4, MUTED);
            return;
        }
        int rowH = 26, fit = (h - 16) / rowH;
        listScroll = Math.max(0, Math.min(listScroll, Math.max(0, l.size() - fit)));
        boolean leader = data.getBoolean("leader");
        int cy = y + 14;
        for (int i = listScroll; i < l.size() && cy + rowH <= y + h; i++) {
            CompoundTag t = l.getCompound(i);
            boolean on = t.getBoolean("active");
            g.fill(x, cy, x + w, cy + rowH - 2, i % 2 == 0 ? 0xFFF1E7CB : 0xFFE9DDBC);
            String status = t.getString("status");
            int col = status.equals("active") ? GOOD : status.equals("broken") ? BAD : FAINT;
            chip(g, status, x + 3, cy + 3, col);
            int tx = x + 8 + font.width(status) + 8;
            g.drawString(font, clip(t.getString("kind") + " — " + t.getString("other"), w - (tx - x) - 110), tx, cy + 3, INK, false);
            String when = "signed day " + t.getInt("signed") + (t.getInt("until") < 0 ? ", for good" : ", until day " + t.getInt("until"))
                + (t.getString("breaker").isEmpty() ? "" : ", broken by " + t.getString("breaker"));
            small(g, clip(t.getString("words") + " · " + when, (int) ((w - 120) / 0.75F)), x + 4, cy + 14, MUTED);
            if (mx >= x && mx < x + w - 110 && my >= cy && my < cy + rowH) tip = List.of(Component.literal(t.getString("words")), Component.literal(when));
            final String id = t.getString("id");
            if (on && leader) {
                if (t.getBoolean("renew")) button(g, "Renew", x + w - 104, cy + 5, 48, 13, true, mx, my, () -> act("renew", id), "Ask them to renew it for its term again.");
                button(g, "Tear up", x + w - 52, cy + 5, 48, 13, true, mx, my, () -> act("repudiate", id),
                    "Break it. Every town will hear of it; the injured party may go to war over it.");
            }
            cy += rowH;
        }
    }

    private void act(String act, String id) {
        CompoundTag a = new CompoundTag();
        a.putString("act", act);
        a.putString("id", id);
        ask(a);
    }

    // ------------------------------------------------------------------ the web

    private void web(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        int mapW = w * 2 / 3, mapH = h;
        g.fill(x, y, x + mapW, y + mapH, 0xFFE4D6B0);
        g.renderOutline(x, y, mapW, mapH, 0xFF9C8A64);
        ListTag towns = data.getList("towns", Tag.TAG_COMPOUND);
        Map<String, int[]> at = new HashMap<>();
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        for (int i = 0; i < towns.size(); i++) {
            CompoundTag t = towns.getCompound(i);
            minX = Math.min(minX, t.getInt("x")); maxX = Math.max(maxX, t.getInt("x"));
            minZ = Math.min(minZ, t.getInt("z")); maxZ = Math.max(maxZ, t.getInt("z"));
        }
        double span = Math.max(1, Math.max(maxX - minX, maxZ - minZ));
        int pad = 22;
        for (int i = 0; i < towns.size(); i++) {
            CompoundTag t = towns.getCompound(i);
            int px = x + pad + (int) ((t.getInt("x") - minX) / span * (mapW - 2 * pad));
            int pz = y + pad + (int) ((t.getInt("z") - minZ) / span * (mapH - 2 * pad));
            if (towns.size() == 1) { px = x + mapW / 2; pz = y + mapH / 2; }
            at.put(t.getString("id"), new int[]{ px, pz });
        }
        ListTag edges = data.getList("edges", Tag.TAG_COMPOUND);
        String hoverEdge = null;
        for (int i = 0; i < edges.size(); i++) {
            CompoundTag e = edges.getCompound(i);
            int[] a = at.get(e.getString("a")), b = at.get(e.getString("b"));
            if (a == null || b == null) continue;
            int rel = e.getInt("rel");
            int col = e.getBoolean("war") ? 0xFFB01E14 : rel >= 60 ? 0xFF1F6A1A : rel >= 20 ? 0xFF5E9E34 : rel > -20 ? 0xFF9A8E74 : rel > -50 ? 0xFFC77A22 : 0xFFB83227;
            if (e.getBoolean("war")) dashed(g, a[0], a[1], b[0], b[1], col);
            else line(g, a[0], a[1], b[0], b[1], col);
            if (e.getBoolean("pact")) line(g, a[0] + 2, a[1] + 2, b[0] + 2, b[1] + 2, col);
            if (e.getBoolean("trade")) dots(g, a[0] - 2, a[1] - 2, b[0] - 2, b[1] - 2, GOLD);
            int cx = (a[0] + b[0]) / 2, cz = (a[1] + b[1]) / 2;
            if (Math.abs(mx - cx) < 6 && Math.abs(my - cz) < 6) {
                String nameA = name(towns, e.getString("a")), nameB = name(towns, e.getString("b"));
                tip = List.of(Component.literal(nameA + " & " + nameB + ": " + (rel > 0 ? "+" : "") + rel + (e.getBoolean("war") ? ", at war" : "")),
                    Component.literal(e.getString("pacts").isEmpty() ? "No treaties known." : e.getString("pacts")));
            }
        }
        for (int i = 0; i < towns.size(); i++) {
            CompoundTag t = towns.getCompound(i);
            int[] p = at.get(t.getString("id"));
            boolean mine = t.getString("id").equals(data.getString("mine"));
            int r = 3 + Math.min(4, t.getInt("folk") / 12);
            g.fill(p[0] - r - 1, p[1] - r - 1, p[0] + r + 1, p[1] + r + 1, mine ? GOLD : INK);
            g.fill(p[0] - r, p[1] - r, p[0] + r, p[1] + r, 0xFF000000 | t.getInt("colour"));
            String n = t.getString("name");
            small(g, n, p[0] - (int) (font.width(n) * 0.375F), p[1] + r + 2, t.getBoolean("known") ? INK : FAINT);
            if (Math.abs(mx - p[0]) <= r + 2 && Math.abs(my - p[1]) <= r + 2) {
                List<Component> tt = new ArrayList<>();
                tt.add(Component.literal(n + (mine ? " (yours)" : "")));
                tt.add(Component.literal(t.getString("leader") + ", a " + t.getString("char") + " leader").withStyle(net.minecraft.ChatFormatting.GRAY));
                tt.add(Component.literal(t.getInt("folk") + " folk" + (t.getBoolean("atWar") ? ", at war" : "")).withStyle(net.minecraft.ChatFormatting.GRAY));
                if (t.getInt("perfidy") > 0) tt.add(Component.literal("Known to break its treaties").withStyle(net.minecraft.ChatFormatting.DARK_RED));
                tip = tt;
                if (!mine && t.getBoolean("known") && data.getBoolean("leader")) {
                    final String id = t.getString("id");
                    hits.add(new Hit(p[0] - r - 2, p[1] - r - 2, 2 * r + 4, 2 * r + 4, () -> write(id)));
                    tt.add(Component.literal("Click to write to them").withStyle(net.minecraft.ChatFormatting.GOLD));
                }
            }
        }
        // The legend and the news.
        int lx = x + mapW + 6, lw = w - mapW - 6, ly = y;
        g.drawString(font, "Legend", lx, ly, INK, false);
        ly += 11;
        Object[][] legend = { { 0xFF1F6A1A, "allies (60+)" }, { 0xFF5E9E34, "friends (20+)" }, { 0xFF9A8E74, "neither" }, { 0xFFC77A22, "uneasy" },
            { 0xFFB83227, "feud" } };
        for (Object[] row : legend) {
            g.fill(lx, ly + 3, lx + 12, ly + 5, (int) row[0]);
            small(g, (String) row[1], lx + 16, ly + 1, MUTED);
            ly += 8;
        }
        dashed(g, lx, ly + 4, lx + 12, ly + 4, 0xFFB01E14);
        small(g, "at war", lx + 16, ly + 1, MUTED);
        ly += 8;
        line(g, lx, ly + 3, lx + 12, ly + 3, INK);
        line(g, lx, ly + 5, lx + 12, ly + 5, INK);
        small(g, "pact or alliance", lx + 16, ly + 1, MUTED);
        ly += 8;
        dots(g, lx, ly + 4, lx + 12, ly + 4, GOLD);
        small(g, "trade agreement", lx + 16, ly + 1, MUTED);
        ly += 12;
        g.drawString(font, "Diplomatic news", lx, ly, INK, false);
        ly += 11;
        ListTag news = data.getList("news", Tag.TAG_STRING);
        if (news.isEmpty()) small(g, "Nothing signed yet.", lx, ly, FAINT);
        for (int i = 0; i < news.size() && ly < y + h - 7; i++) {
            for (FormattedCharSequence s : font.split(Component.literal(news.getString(i)), (int) (lw / 0.75F))) {
                if (ly >= y + h - 7) break;
                smallSeq(g, s, lx, ly, MUTED);
                ly += 7;
            }
            ly += 2;
        }
    }

    private static String name(ListTag towns, String id) {
        for (int i = 0; i < towns.size(); i++) if (towns.getCompound(i).getString("id").equals(id)) return towns.getCompound(i).getString("name");
        return "?";
    }

    private void write(String id) {
        CompoundTag a = new CompoundTag();
        a.putString("act", "write");
        a.putString("town", id);
        tab = "talk";
        ask(a);
    }

    // ------------------------------------------------------------------ letters

    private void letters(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        boolean leader = data.getBoolean("leader");
        int colW = Math.max(110, w / 3);
        g.drawString(font, "Write to", x + 2, y + 2, INK, false);
        int cy = y + 14;
        ListTag towns = data.getList("towns", Tag.TAG_COMPOUND);
        String mine = data.getString("mine");
        int listed = 0;
        for (int i = 0; i < towns.size(); i++) {
            CompoundTag t = towns.getCompound(i);
            if (t.getString("id").equals(mine) || !t.getBoolean("known")) continue;
            final String id = t.getString("id");
            button(g, t.getString("name") + " · " + t.getString("char"), x + 2, cy, colW - 6, 13, leader, mx, my, () -> write(id),
                leader ? "Set terms and send them to " + t.getString("leader") : "Only a town's leader, or its envoy, writes terms.");
            cy += 15;
            listed++;
            if (cy > y + h / 2) break;
        }
        if (listed == 0) small(g, "No town known yet.", x + 4, cy, FAINT);
        ListTag envoys = data.getList("envoys", Tag.TAG_COMPOUND);
        if (!envoys.isEmpty()) {
            cy = Math.max(cy + 8, y + h / 2 + 8);
            g.drawString(font, "Envoys", x + 2, cy, INK, false);
            cy += 12;
            for (int i = 0; i < envoys.size() && cy < y + h - 14; i++) {
                CompoundTag e = envoys.getCompound(i);
                final String n = e.getString("name");
                button(g, (e.getBoolean("on") ? "[envoy] " : "") + n, x + 2, cy, colW - 6, 13, true, mx, my, () -> {
                    CompoundTag a = new CompoundTag();
                    a.putString("act", "appoint");
                    a.putString("player", n);
                    ask(a);
                }, e.getBoolean("on") ? "Un-name them as envoy" : "Name them envoy: they may sign treaties for your town");
                cy += 15;
            }
        }
        int lx = x + colW + 4, lw = w - colW - 4;
        g.drawString(font, "The post", lx, y + 2, INK, false);
        ListTag l = data.getList("letters", Tag.TAG_COMPOUND);
        if (l.isEmpty()) {
            text(g, "No letters. Terms sent by envoy arrive after the ride; a sealed letter can be carried by anybody, and is read the moment it's handed over.", lx, y + 16, lw - 4, MUTED);
            return;
        }
        int rowH = 30, fit = (h - 16) / rowH;
        listScroll = Math.max(0, Math.min(listScroll, Math.max(0, l.size() - fit)));
        int ry = y + 14;
        for (int i = listScroll; i < l.size() && ry + rowH <= y + h; i++) {
            CompoundTag e = l.getCompound(i);
            g.fill(lx, ry, lx + lw, ry + rowH - 2, i % 2 == 0 ? 0xFFF1E7CB : 0xFFE9DDBC);
            String head = (e.getBoolean("in") ? "From " : "To ") + e.getString("other") + " · " + e.getString("sort") + " · " + e.getString("state");
            g.drawString(font, clip(head, lw - (e.getBoolean("answer") ? 96 : 6)), lx + 3, ry + 3, e.getBoolean("in") ? WAX : INK, false);
            String body = e.getString("terms") + (e.getString("note").isEmpty() ? "" : " — " + e.getString("note"));
            small(g, clip(body, (int) ((lw - 8) / 0.75F)), lx + 3, ry + 15, MUTED);
            if (mx >= lx && mx < lx + lw - 96 && my >= ry && my < ry + rowH) tip = List.of(Component.literal(head), Component.literal(body));
            if (e.getBoolean("answer")) {
                final String id = e.getString("id");
                button(g, "Accept", lx + lw - 92, ry + 3, 44, 12, true, mx, my, () -> answer(id, true), "Sign on these terms");
                button(g, "Decline", lx + lw - 46, ry + 3, 44, 12, true, mx, my, () -> answer(id, false), "Send back a no");
            }
            ry += rowH;
        }
    }

    private void answer(String id, boolean yes) {
        CompoundTag a = new CompoundTag();
        a.putString("act", "letter");
        a.putString("id", id);
        a.putBoolean("yes", yes);
        ask(a);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit hit = hits.get(i);
                if (hit.in(mx, my)) {
                    UiStyle.click();
                    hit.act().run();
                    return true;
                }
            }
            if (picking) {
                picking = false;
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (tab.equals("talk")) logScroll = Math.max(0, logScroll + (int) Math.round(dy * 18));
        else listScroll = Math.max(0, listScroll - (int) Math.signum(dy));
        return true;
    }

    // ------------------------------------------------------------------ drawing bits

    private void card(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xFFF3EAD0);
        g.renderOutline(x, y, w, h, 0xFF9C8A64);
    }

    private void button(GuiGraphics g, String label, int x, int y, int w, int h, boolean enabled, int mx, int my, Runnable act, String hint) {
        boolean hover = enabled && mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, !enabled ? 0xFFCFC3A2 : hover ? 0xFFF6E7B8 : 0xFFE2D09C);
        g.renderOutline(x, y, w, h, enabled ? 0xFF7A5A2E : 0xFFA89A7A);
        if (enabled) g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x30000000);
        String shown = clip(label, w - 6);
        g.drawString(font, shown, x + (w - font.width(shown)) / 2, y + (h - 8) / 2, enabled ? INK : 0xFF8F826A, false);
        if (mx >= x && mx < x + w && my >= y && my < y + h && hint != null && !hint.isEmpty()) tip = List.of(Component.literal(hint));
        if (enabled) hits.add(new Hit(x, y, w, h, act));
    }

    private void chip(GuiGraphics g, String s, int x, int y, int fill) {
        int w = (int) (font.width(s) * 0.75F) + 6;
        g.fill(x, y, x + w, y + 9, fill);
        small(g, s, x + 3, y + 1, 0xFFF6EED8);
    }

    private static int moodColour(String m) {
        return switch (m) {
            case "warm" -> GOOD;
            case "agreeable" -> 0xFF5E9E34;
            case "guarded" -> 0xFF8A7B60;
            case "uneasy" -> GOLD;
            default -> BAD;
        };
    }

    private void bar(GuiGraphics g, int x, int y, int w, int h, float frac, int fill) {
        g.fill(x, y, x + w, y + h, 0xFFBFAF88);
        int n = Math.round(w * Math.max(0F, Math.min(1F, frac)));
        if (n > 0) g.fill(x, y, x + n, y + h, fill);
    }

    private void small(GuiGraphics g, String s, int x, int y, int colour) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75F, 0.75F, 1F);
        g.drawString(font, s, 0, 0, colour, false);
        g.pose().popPose();
    }

    private void smallSeq(GuiGraphics g, FormattedCharSequence s, int x, int y, int colour) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75F, 0.75F, 1F);
        g.drawString(font, s, 0, 0, colour, false);
        g.pose().popPose();
    }

    private void text(GuiGraphics g, String s, int x, int y, int w, int colour) {
        int cy = y;
        for (FormattedCharSequence line : font.split(Component.literal(s), w)) {
            g.drawString(font, line, x, cy, colour, false);
            cy += 10;
        }
    }

    private String clip(String s, int max) {
        if (font.width(s) <= max) return s;
        return font.plainSubstrByWidth(s, Math.max(0, max - font.width("..."))) + "...";
    }

    private static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int colour) {
        int n = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int i = 0; i <= n; i++) {
            int x = x0 + (n == 0 ? 0 : (x1 - x0) * i / n), y = y0 + (n == 0 ? 0 : (y1 - y0) * i / n);
            g.fill(x, y, x + 1, y + 1, colour);
        }
    }

    private static void dashed(GuiGraphics g, int x0, int y0, int x1, int y1, int colour) {
        int n = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int i = 0; i <= n; i++) {
            if ((i / 4) % 2 == 1) continue;
            int x = x0 + (n == 0 ? 0 : (x1 - x0) * i / n), y = y0 + (n == 0 ? 0 : (y1 - y0) * i / n);
            g.fill(x, y, x + 2, y + 2, colour);
        }
    }

    private static void dots(GuiGraphics g, int x0, int y0, int x1, int y1, int colour) {
        int n = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int i = 0; i <= n; i += 4) {
            int x = x0 + (n == 0 ? 0 : (x1 - x0) * i / n), y = y0 + (n == 0 ? 0 : (y1 - y0) * i / n);
            g.fill(x, y, x + 1, y + 1, colour);
        }
    }
}
