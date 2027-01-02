package com.jrpetty.mcassistant.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * [wpd] A newspaper, open: laid out as a paper is. Newsprint, the masthead across the top in heavy type between a thick
 * rule and a thin one, the issue's number, date and price on the folio line, its motto and its line; the day's headline
 * in large type over its standfirst; then three columns of small type flowed down and across: the editor's leader in a
 * box, the sections, "Seen about town", letters, situations vacant, classifieds and adverts boxed with a heavy rule. A
 * paper too long for one sheet turns its pages. Everything in it is the server's (entity/Press.compose).
 */
public class NewspaperScreen extends Screen {

    private static final int PAPER = 0xFFF1E9D2, PAPER_EDGE = 0xFFD9CCA8, INK = 0xFF1C1914, INK_SOFT = 0xFF4A4436, RULE = 0xFF2A251C,
        FAINT = 0xFF7D735E, BOX = 0xFFE6DCBF, SHADOW = 0x60000000;
    private static final float BODY = 0.75F;
    private static final int LINE = 8, GUTTER = 8, COLS = 3;

    private final CompoundTag issue;
    @Nullable private final Screen back;
    private final String none;
    private int left, top, w, h, page, pages = 1;
    /** The laid-out pages: each a list of placed lines. */
    private final List<List<Placed>> laid = new ArrayList<>();

    private record Placed(int col, int y, String text, int kind) {}
    private record Block(String head, List<String> lines, int kind) {}

    /** Kinds of line: body, heading, boxed body, advert name, rule. */
    private static final int K_BODY = 0, K_HEAD = 1, K_BOX = 2, K_AD = 3, K_RULE = 4, K_ITALIC = 5;

    public NewspaperScreen(CompoundTag page, @Nullable Screen back) {
        super(Component.literal("Newspaper"));
        this.issue = page.getCompound("issue");
        this.none = page.getString("none");
        this.back = back;
    }

    @Override
    protected void init() {
        w = Math.min(460, width - 12);
        h = Math.min(320, height - 10);
        left = (width - w) / 2;
        top = (height - h) / 2;
        layout();
        int by = top + h - 18;
        addRenderableWidget(Button.builder(Component.literal(back != null ? "Back" : "Fold it up"), b -> onClose()).bounds(left + w - 70, by, 62, 14).build(UiButton::new));
        if (pages > 1) {
            addRenderableWidget(Button.builder(Component.literal("< Page"), b -> { page = Math.max(0, page - 1); }).bounds(left + 8, by, 50, 14).build(UiButton::new));
            addRenderableWidget(Button.builder(Component.literal("Page >"), b -> { page = Math.min(pages - 1, page + 1); }).bounds(left + 62, by, 50, 14).build(UiButton::new));
        }
    }

    @Override
    public void onClose() {
        if (back != null && minecraft != null) minecraft.setScreen(back);
        else super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ layout

    private int colWidth() {
        return (w - 16 - GUTTER * (COLS - 1)) / COLS;
    }

    /** Where the columns start on the first page (under the masthead and headline) and on the rest. */
    private int firstTop() {
        return top + 87 + headlineLines() * 13 + standLines() * LINE + 6;
    }

    private int restTop() {
        return top + 26;
    }

    private int bottom() {
        return top + h - 24;
    }

    private List<FormattedCharSequence> headlineWrap() {
        return font.split(Component.literal(issue.getString("headline")).withStyle(ChatFormatting.BOLD), (int) ((w - 16) / 1.5F));
    }

    private int headlineLines() {
        return Math.min(2, headlineWrap().size());
    }

    private int standLines() {
        return Math.min(2, font.split(Component.literal(issue.getString("standfirst")), (int) ((w - 16) / BODY)).size());
    }

    private static List<String> strings(CompoundTag t, String key) {
        List<String> out = new ArrayList<>();
        for (Tag x : t.getList(key, Tag.TAG_STRING)) out.add(x.getAsString());
        return out;
    }

    private List<Block> blocks() {
        List<Block> out = new ArrayList<>();
        out.add(new Block("The Editor", List.of(issue.getString("leader"), "— " + issue.getString("editor")), K_BOX));
        List<String> seen = strings(issue, "seen");
        if (!seen.isEmpty()) out.add(new Block("Seen about town", seen, K_BODY));
        for (Tag x : issue.getList("cols", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) x;
            out.add(new Block(c.getString("t"), strings(c, "l"), K_BODY));
        }
        ListTag letters = issue.getList("letters", Tag.TAG_COMPOUND);
        if (!letters.isEmpty()) {
            List<String> l = new ArrayList<>();
            for (Tag x : letters) {
                CompoundTag c = (CompoundTag) x;
                l.add("\u0001" + c.getString("heading"));
                l.add(c.getString("text"));
                l.add("\u0002" + c.getString("from") + (c.getBoolean("player") ? "" : ", of this town"));
            }
            out.add(new Block("Letters to the Editor", l, K_BODY));
        }
        List<String> jobs = strings(issue, "jobs");
        if (!jobs.isEmpty()) out.add(new Block("Situations Vacant", jobs, K_BODY));
        ListTag cls = issue.getList("classifieds", Tag.TAG_COMPOUND);
        if (!cls.isEmpty()) {
            List<String> l = new ArrayList<>();
            for (Tag x : cls) {
                CompoundTag c = (CompoundTag) x;
                String k = switch (c.getString("kind")) { case "house" -> "TO LET."; case "job" -> "WANTED."; case "partner" -> "PARTNER SOUGHT."; default -> "FOR SALE."; };
                l.add(k + " " + c.getString("text") + " Apply " + c.getString("who") + ".");
            }
            out.add(new Block("Classified", l, K_BODY));
        }
        ListTag ads = issue.getList("ads", Tag.TAG_COMPOUND);
        for (Tag x : ads) {
            CompoundTag c = (CompoundTag) x;
            out.add(new Block(c.getString("name"), List.of(c.getString("line")), K_AD));
        }
        out.add(new Block("Weather", List.of(issue.getString("weather")), K_BODY));
        return out;
    }

    /** Flow the blocks down the columns and across the pages, a line at a time. */
    private void layout() {
        laid.clear();
        if (issue.isEmpty()) { pages = 1; return; }
        int cw = (int) (colWidth() / BODY);
        List<Placed> cur = new ArrayList<>();
        laid.add(cur);
        int col = 0, y = firstTop(), floor = bottom();
        for (Block b : blocks()) {
            List<Object[]> lines = new ArrayList<>();
            lines.add(new Object[]{ b.head, b.kind == K_AD ? K_AD : K_HEAD });
            for (String s : b.lines) {
                int kind = b.kind == K_BOX || b.kind == K_AD ? K_BOX : K_BODY;
                String text = s;
                if (s.startsWith("\u0001")) { kind = K_HEAD; text = s.substring(1); }
                else if (s.startsWith("\u0002")) { kind = K_ITALIC; text = s.substring(1); }
                for (FormattedCharSequence f : font.split(Component.literal(text), cw)) lines.add(new Object[]{ seq(f), kind });
            }
            lines.add(new Object[]{ "", K_RULE });
            // Keep a heading with its first line.
            for (int i = 0; i < lines.size(); i++) {
                int need = i == 0 ? LINE * 2 + 2 : LINE;
                if (y + need > floor) {
                    col++;
                    if (col >= COLS) {
                        cur = new ArrayList<>();
                        laid.add(cur);
                        col = 0;
                        y = restTop();
                    } else y = laid.size() == 1 ? firstTop() : restTop();
                    if ((int) lines.get(i)[1] == K_RULE) continue;
                }
                Object[] l = lines.get(i);
                int kind = (int) l[1];
                cur.add(new Placed(col, y, (String) l[0], kind));
                y += kind == K_HEAD || kind == K_AD ? LINE + 2 : kind == K_RULE ? 5 : LINE;
            }
        }
        pages = laid.size();
        page = Math.min(page, pages - 1);
    }

    private static String seq(FormattedCharSequence f) {
        StringBuilder sb = new StringBuilder();
        f.accept((i, style, cp) -> { sb.appendCodePoint(cp); return true; });
        return sb.toString();
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderTransparentBackground(g);
        g.fill(left + 4, top + 4, left + w + 4, top + h + 4, SHADOW);
        g.fill(left, top, left + w, top + h, PAPER);
        g.fill(left, top, left + w, top + 1, PAPER_EDGE);
        g.fill(left, top + h - 1, left + w, top + h, PAPER_EDGE);
        g.fill(left, top, left + 1, top + h, PAPER_EDGE);
        g.fill(left + w - 1, top, left + w, top + h, PAPER_EDGE);
        if (issue.isEmpty()) {
            centred(g, "Yesterday's news", left + w / 2, top + h / 2 - 16, 2.0F, INK, true);
            centred(g, none.isEmpty() ? "Nothing in it." : none, left + w / 2, top + h / 2 + 8, 1.0F, INK_SOFT, false);
            super.render(g, mx, my, pt);
            return;
        }
        if (page == 0) masthead(g);
        else running(g);
        drawColumns(g);
        // The folio at the foot.
        small(g, issue.getString("name") + "  ·  page " + (page + 1) + " of " + pages, left + 120, top + h - 14, FAINT);
        super.render(g, mx, my, pt);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        // drawn in render (the paper itself)
    }

    private void masthead(GuiGraphics g) {
        int x = left + 8, inner = w - 16;
        // The folio line: issue, date, price.
        small(g, "No. " + issue.getInt("issue") + "  ·  " + issue.getString("town"), x, top + 6, INK_SOFT);
        rightSmall(g, (issue.getInt("price") == 1 ? "One coin" : issue.getInt("price") + " coins"), left + w - 8, top + 6, INK_SOFT);
        centredSmall(g, issue.getString("date").replace("\n", "  ·  "), left + w / 2, top + 6, INK_SOFT);
        g.fill(x, top + 14, x + inner, top + 16, RULE);
        g.fill(x, top + 17, x + inner, top + 18, RULE);
        // The name, in heavy type.
        String name = issue.getString("name");
        float scale = Math.min(2.6F, (inner - 8) / (float) Math.max(1, font.width(Component.literal(name).withStyle(ChatFormatting.BOLD))));
        centred(g, name, left + w / 2, top + 22, scale, INK, true);
        int under = top + 22 + (int) (9 * scale) + 3;
        centredItalic(g, "“" + issue.getString("motto") + "”", left + w / 2, under, INK_SOFT);
        g.fill(x, under + 10, x + inner, under + 11, RULE);
        g.fill(x, under + 12, x + inner, under + 14, RULE);
        small(g, "Edited by " + issue.getString("editor") + (issue.getString("reporter").isEmpty() ? "" : "; our reporter, " + issue.getString("reporter")), x, under + 16, FAINT);
        rightSmall(g, issue.getString("lean") + "  ·  " + issue.getInt("circ") + " readers", left + w - 8, under + 16, FAINT);
        // The headline and its standfirst.
        int hy = top + 86;
        List<FormattedCharSequence> hl = headlineWrap();
        for (int i = 0; i < Math.min(2, hl.size()); i++) {
            g.pose().pushPose();
            g.pose().translate(left + w / 2F - font.width(hl.get(i)) * 1.5F / 2F, hy + i * 13, 0);
            g.pose().scale(1.5F, 1.5F, 1F);
            g.drawString(font, hl.get(i), 0, 0, INK, false);
            g.pose().popPose();
        }
        int sy = hy + headlineLines() * 13 + 1;
        List<FormattedCharSequence> st = font.split(Component.literal(issue.getString("standfirst")).withStyle(ChatFormatting.ITALIC), (int) ((w - 16) / BODY));
        for (int i = 0; i < Math.min(2, st.size()); i++) {
            g.pose().pushPose();
            g.pose().translate(left + w / 2F - font.width(st.get(i)) * BODY / 2F, sy + i * LINE, 0);
            g.pose().scale(BODY, BODY, 1F);
            g.drawString(font, st.get(i), 0, 0, INK_SOFT, false);
            g.pose().popPose();
        }
        g.fill(x, firstTop() - 4, x + inner, firstTop() - 3, RULE);
    }

    private void running(GuiGraphics g) {
        int x = left + 8, inner = w - 16;
        small(g, issue.getString("name").toUpperCase(java.util.Locale.ROOT), x, top + 8, INK);
        rightSmall(g, issue.getString("date").replace("\n", "  ·  "), left + w - 8, top + 8, INK_SOFT);
        g.fill(x, top + 17, x + inner, top + 19, RULE);
        g.fill(x, top + 20, x + inner, top + 21, RULE);
    }

    private void drawColumns(GuiGraphics g) {
        if (page >= laid.size()) return;
        int cw = colWidth();
        int colTop = page == 0 ? firstTop() : restTop();
        for (int c = 1; c < COLS; c++) {
            int rx = left + 8 + c * (cw + GUTTER) - GUTTER / 2;
            g.fill(rx, colTop, rx + 1, bottom(), PAPER_EDGE);
        }
        // Boxes behind boxed runs (the leader, the adverts).
        Placed boxStart = null;
        int lastY = 0;
        for (Placed p : laid.get(page)) {
            boolean boxed = p.kind == K_BOX || p.kind == K_AD;
            if (boxed && boxStart == null) boxStart = p;
            if (!boxed && boxStart != null) {
                drawBox(g, boxStart, lastY + LINE);
                boxStart = null;
            }
            if (boxStart != null && p.col != boxStart.col) {
                drawBox(g, boxStart, lastY + LINE);
                boxStart = p;
            }
            lastY = p.y;
        }
        if (boxStart != null) drawBox(g, boxStart, lastY + LINE);
        for (Placed p : laid.get(page)) {
            int x = left + 8 + p.col * (cw + GUTTER);
            switch (p.kind) {
                case K_HEAD -> {
                    g.pose().pushPose();
                    g.pose().translate(x, p.y, 0);
                    g.pose().scale(0.85F, 0.85F, 1F);
                    g.drawString(font, Component.literal(UiStyle.clip(font, p.text, (int) (cw / 0.85F))).withStyle(ChatFormatting.BOLD), 0, 0, INK, false);
                    g.pose().popPose();
                }
                case K_AD -> {
                    String t = p.text.toUpperCase(java.util.Locale.ROOT);
                    g.pose().pushPose();
                    g.pose().translate(x + cw / 2F - font.width(t) * 0.85F / 2F, p.y + 1, 0);
                    g.pose().scale(0.85F, 0.85F, 1F);
                    g.drawString(font, Component.literal(t).withStyle(ChatFormatting.BOLD), 0, 0, INK, false);
                    g.pose().popPose();
                }
                case K_RULE -> g.fill(x + cw / 3, p.y + 1, x + cw * 2 / 3, p.y + 2, INK_SOFT);
                case K_ITALIC -> body(g, Component.literal("— " + p.text).withStyle(ChatFormatting.ITALIC), x + 4, p.y, INK_SOFT);
                case K_BOX -> body(g, Component.literal(p.text), x + 3, p.y, INK);
                default -> body(g, Component.literal(p.text), x, p.y, INK);
            }
        }
    }

    private void drawBox(GuiGraphics g, Placed from, int toY) {
        int cw = colWidth();
        int x = left + 8 + from.col * (cw + GUTTER);
        g.fill(x - 1, from.y - 2, x + cw + 1, toY, BOX);
        g.fill(x - 1, from.y - 2, x + cw + 1, from.y - 1, RULE);
        g.fill(x - 1, toY - 1, x + cw + 1, toY, RULE);
        g.fill(x - 1, from.y - 2, x, toY, RULE);
        g.fill(x + cw, from.y - 2, x + cw + 1, toY, RULE);
    }

    private void body(GuiGraphics g, Component c, int x, int y, int colour) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(BODY, BODY, 1F);
        g.drawString(font, c, 0, 0, colour, false);
        g.pose().popPose();
    }

    private void small(GuiGraphics g, String s, int x, int y, int colour) {
        body(g, Component.literal(s), x, y, colour);
    }

    private void rightSmall(GuiGraphics g, String s, int right, int y, int colour) {
        body(g, Component.literal(s), right - (int) (font.width(s) * BODY), y, colour);
    }

    private void centredSmall(GuiGraphics g, String s, int cx, int y, int colour) {
        body(g, Component.literal(s), cx - (int) (font.width(s) * BODY / 2), y, colour);
    }

    private void centredItalic(GuiGraphics g, String s, int cx, int y, int colour) {
        Component c = Component.literal(s).withStyle(ChatFormatting.ITALIC);
        body(g, c, cx - (int) (font.width(c) * BODY / 2), y, colour);
    }

    private void centred(GuiGraphics g, String s, int cx, int y, float scale, int colour, boolean bold) {
        Component c = bold ? Component.literal(s).withStyle(ChatFormatting.BOLD) : Component.literal(s);
        g.pose().pushPose();
        g.pose().translate(cx - font.width(c) * scale / 2F, y, 0);
        g.pose().scale(scale, scale, 1F);
        g.drawString(font, c, 0, 0, colour, false);
        g.pose().popPose();
    }
}
