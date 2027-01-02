package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.net.DetectiveNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * [detective] The Crime Board, drawn as one: a cork board in a wooden frame, every current case pinned down the left as a
 * paper note with its status pin and how strong its leads are, and the case picked opened up on the right:
 * <ul>
 * <li><b>Board</b>: the case's own note (what, where, when, the victim's face, who is on it, the status stamp, the
 *     bounty), and the clues found as index cards joined by red string in the order they lead, with a faded card for each
 *     one still out there;</li>
 * <li><b>Suspects</b>: the faces of the folk the clues leave, filtered by what the witnesses said (man or woman, build,
 *     height, the clothes of a trade, a colour, the hair), every chip true of somebody, so a filter never hides the
 *     culprit unless a player picks one the clues don't support;</li>
 * <li><b>Evidence</b>: what is bagged, with its chain of custody;</li>
 * <li><b>Notes</b>: the timeline of everybody's notes, players' and the watch's, each with its author's face, name and
 *     hour, and a box to pin your own.</li>
 * </ul>
 * Across the foot: follow the case, take it on (the watch steps back), make it the case your questions go to, put coins
 * on the bounty, reopen a cold one. The Archive tab holds the solved and the cold.
 */
public final class CrimeBoardScreen extends Screen {

    private static final int CORK = 0xFFB4895A, CORK_DARK = 0xFF8E6A42, CORK_LIGHT = 0xFFC9A274, FRAME = 0xFF5A3A1E, FRAME_LIGHT = 0xFF7A5230;
    private static final int PAPER = 0xFFF3EEDB, PAPER_EDGE = 0xFFD6CDB0, CARD = 0xFFFBF8EE, INK = 0xFF2A2420, INK_SOFT = 0xFF5E544A, INK_FAINT = 0xFF8C8170;
    private static final int STRING = 0xFFB3201C, PIN_RED = 0xFFD23A2E, PIN_YELLOW = 0xFFE3B42A, PIN_GREEN = 0xFF3E9A48, PIN_BLUE = 0xFF3A6FC4, PIN_GREY = 0xFF8A8A8A;

    private CompoundTag data;
    private int pick = -1;
    private boolean archive;
    private String tab = "board";
    private int listScroll, noteScroll;
    private final Set<String> filters = new HashSet<>();
    private EditBox noteBox;
    private int left, top, w, h;
    private final List<Runnable> clicks = new ArrayList<>();
    private final List<int[]> zones = new ArrayList<>();
    private final List<String> tipLines = new ArrayList<>();

    private CrimeBoardScreen(CompoundTag data) {
        super(Component.literal("Crime Board"));
        this.data = data;
        int want = data.getInt("pick");
        if (want > 0) pick = want;
    }

    /** The server's board: opened, or the open one brought up to date (its pick, tab and filters kept). */
    public static void show(CompoundTag data) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (mc.screen instanceof CrimeBoardScreen open) {
            open.data = data;
            int want = data.getInt("pick");
            if (want > 0) open.pick = want;
            return;
        }
        if (data.getBoolean("open")) mc.setScreen(new CrimeBoardScreen(data));
    }

    @Override
    protected void init() {
        w = Math.min(480, width - 12);
        h = Math.min(300, height - 12);
        left = (width - w) / 2;
        top = (height - h) / 2;
        String keep = noteBox == null ? "" : noteBox.getValue();
        noteBox = new EditBox(font, 0, 0, 200, 14, Component.literal("note"));
        noteBox.setMaxLength(200);
        noteBox.setHint(Component.literal("Pin a note to this case..."));
        noteBox.setValue(keep);
        noteBox.visible = false;
        addRenderableWidget(noteBox);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        DetectiveNetwork.act("close", new CompoundTag());
        super.onClose();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, UiStyle.BACKDROP);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        clicks.clear();
        zones.clear();
        tipLines.clear();
        // The frame and the cork.
        UiStyle.shadow(g, left, top, w, h);
        g.fill(left, top, left + w, top + h, FRAME);
        g.fill(left + 2, top + 2, left + w - 2, top + 4, FRAME_LIGHT);
        g.fill(left + 6, top + 6, left + w - 6, top + h - 6, CORK);
        speckle(g, left + 6, top + 6, w - 12, h - 12);
        // The header: a brass plate.
        int px = left + 10, py = top + 9;
        g.fill(px, py, px + 150, py + 15, 0xFFB8933A);
        g.renderOutline(px, py, 150, 15, 0xFF6E5420);
        g.drawString(font, "CRIME BOARD", px + 5, py + 4, 0xFF3A2A08, false);
        small(g, data.getString("town"), px + 80, py + 5, 0xFF3A2A08, 68);
        tabButton(g, "Current", left + 168, py, !archive, mx, my, () -> { archive = false; pick = -1; listScroll = 0; });
        tabButton(g, "Archive", left + 216, py, archive, mx, my, () -> { archive = true; pick = -1; listScroll = 0; });
        paperButton(g, "Close", left + w - 50, py, 38, mx, my, true, this::onClose);
        // The cases.
        List<CompoundTag> cases = cases();
        if (pick < 0 || find(cases, pick) == null) pick = cases.isEmpty() ? -1 : cases.get(0).getInt("id");
        int lx = left + 10, ly = top + 30, lw = 118, lh = h - 40;
        drawList(g, cases, lx, ly, lw, lh, mx, my);
        CompoundTag c = find(cases, pick);
        int cx = lx + lw + 8, cy = ly, cw = w - (cx - left) - 10, ch = lh;
        noteBox.visible = false;
        if (c != null && c.getBoolean("notices")) {
            drawNotices(g, cx, cy, cw, ch);
        } else if (c != null && c.getBoolean("petty")) {
            drawPetty(g, c, cx, cy, cw, ch, mx, my);
        } else if (c == null) {
            note(g, cx + 20, cy + 30, cw - 40, 70, PAPER);
            pin(g, cx + cw / 2, cy + 33, PIN_GREY);
            centred(g, archive ? "No closed cases yet." : "Nothing on the board.", cx + cw / 2, cy + 50, INK);
            centred(g, archive ? "Solved and cold cases end up here." : "A quiet town. For now.", cx + cw / 2, cy + 64, INK_SOFT);
            List<String> other = strings(data.getList("other", Tag.TAG_STRING));
            int oy = cy + 112;
            if (!other.isEmpty()) {
                small(g, "The watch's other business:", cx + 20, oy, 0xFF2A1A08, cw - 40);
                for (int i = 0; i < Math.min(8, other.size()); i++) small(g, "- " + other.get(i), cx + 24, oy + 10 + i * 9, 0xFF2A1A08, cw - 44);
            }
        } else {
            drawCase(g, c, cx, cy, cw, ch, mx, my);
        }
        if (!tipLines.isEmpty()) {
            List<Component> lines = new ArrayList<>();
            for (String s : tipLines) lines.add(Component.literal(s));
            g.renderComponentTooltip(font, lines, mx, my);
        }
    }

    /** [crimefix] The pick of the watch's other business (the stocks, the month's crime, warrants): always last on the Current tab. */
    private static final int NOTICES = Integer.MAX_VALUE;

    private List<CompoundTag> cases() {
        List<CompoundTag> out = new ArrayList<>();
        for (Tag t : data.getList("cases", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (c.getBoolean("current") != archive) out.add(c);
        }
        List<String> other = strings(data.getList("other", Tag.TAG_STRING));
        if (!archive && !other.isEmpty()) {
            CompoundTag n = new CompoundTag();
            n.putInt("id", NOTICES);
            n.putBoolean("notices", true);
            n.putString("kind", "NOTICES");
            n.putString("headline", "Notices");
            n.putString("title", "The watch's other business");
            n.putString("what", other.size() + (other.size() == 1 ? " notice" : " notices"));
            n.putString("place", "The watch's other business");
            n.putString("when", other.size() + (other.size() == 1 ? " notice" : " notices"));
            n.putString("status", "NOTICE");
            n.putString("statusWords", "Notices");
            n.putString("strength", "");
            out.add(n);
        }
        return out;
    }

    /** [crimefix] The watch's other business, as a notice sheet. */
    private void drawNotices(GuiGraphics g, int x, int y, int w, int h) {
        note(g, x, y, w, h - 2, PAPER);
        pin(g, x + w / 2, y + 3, PIN_GREY);
        g.drawString(font, "The watch's other business", x + 6, y + 8, INK, false);
        g.fill(x + 6, y + 18, x + w - 6, y + 19, PAPER_EDGE);
        int ly = y + 24;
        for (String s : strings(data.getList("other", Tag.TAG_STRING))) {
            List<FormattedCharSequence> lines = font.split(FormattedText.of("- " + s), (int) ((w - 14) / 0.75F));
            for (FormattedCharSequence l : lines) {
                if (ly > y + h - 12) return;
                smallSeq(g, l, x + 7, ly, INK);
                ly += 8;
            }
            ly += 3;
        }
    }

    private String pettyTab = "clues";

    /** [crimefix] A petty case the watch works (Crime): its note, and its clues, statements and notes as written in the watch's book. */
    private void drawPetty(GuiGraphics g, CompoundTag c, int x, int y, int w, int h, int mx, int my) {
        int nh = 58;
        note(g, x, y, w, nh, PAPER);
        pin(g, x + 6, y + 3, pinColour(c.getString("status")));
        pin(g, x + w - 6, y + 3, pinColour(c.getString("status")));
        int fx = x + 6;
        if (c.contains("victimFace")) {
            face(g, c.getCompound("victimFace"), fx, y + 8, 30, mx, my);
            small(g, "Victim", fx, y + 40, INK_FAINT, 30);
            fx += 36;
        }
        g.drawString(font, clip("Case " + c.getInt("id") + ": " + c.getString("title"), w - (fx - x) - 90), fx, y + 7, INK, false);
        small(g, c.getString("what") + ".", fx, y + 19, INK_SOFT, w - (fx - x) - 90);
        small(g, c.getString("when") + " · " + c.getString("place"), fx, y + 28, INK_SOFT, w - (fx - x) - 90);
        small(g, "On the case: " + c.getString("investigator"), fx, y + 43, INK, w - (fx - x) - 110);
        stamp(g, c.getString("statusWords"), x + w - 84, y + 8, pinColour(c.getString("status")));
        small(g, c.getString("strength"), x + w - 84, y + 28, INK, 80);
        if (!c.getString("accused").isEmpty()) small(g, "Accused: " + c.getString("accused"), x + w - 84, y + 49, UiStyle.DANGER, 80);
        int ty = y + nh + 4;
        String[][] tabs = { { "clues", "Clues" }, { "statements", "Statements" }, { "suspects", "Suspects" }, { "notes", "Notes" } };
        int tx = x;
        for (String[] t : tabs) {
            int tw = font.width(t[1]) + 12;
            tabButton(g, t[1], tx, ty, pettyTab.equals(t[0]), mx, my, () -> pettyTab = t[0]);
            tx += tw + 3;
        }
        int by = ty + 18, bh = h - (by - y) - 22;
        String key = switch (pettyTab) { case "statements" -> "statements"; case "suspects" -> "suspectLines"; case "notes" -> "plainNotes"; default -> "lines"; };
        List<String> rows = strings(c.getList(key, Tag.TAG_STRING));
        note(g, x, by, w, bh - 2, PAPER);
        int ly = by + 5;
        if (rows.isEmpty()) small(g, switch (pettyTab) {
            case "statements" -> "Nobody has said anything to the watch yet.";
            case "suspects" -> "The watch hasn't narrowed it down yet.";
            case "notes" -> "Nothing written up yet.";
            default -> "Nothing turned up yet.";
        }, x + 6, ly, INK_SOFT, w - 12);
        for (String s : pettyTab.equals("notes") ? reversed(rows) : rows) {
            for (FormattedCharSequence l : font.split(FormattedText.of(s), (int) ((w - 14) / 0.75F))) {
                if (ly > by + bh - 12) break;
                smallSeq(g, l, x + 7, ly, INK);
                ly += 8;
            }
            ly += 2;
        }
        int fy = y + h - 16;
        String foot = !c.getString("verdict").isEmpty() ? "Verdict: " + c.getString("verdict")
            : "The watch's own case. If you saw something, tell the watch; ask folk what they saw.";
        small(g, foot, x + 2, fy + 4, 0xFF1E140A, w - 4);
    }

    private static List<String> reversed(List<String> l) {
        List<String> out = new ArrayList<>(l);
        java.util.Collections.reverse(out);
        return out;
    }

    @Nullable
    private static CompoundTag find(List<CompoundTag> cases, int id) {
        for (CompoundTag c : cases) if (c.getInt("id") == id) return c;
        return null;
    }

    private void drawList(GuiGraphics g, List<CompoundTag> cases, int x, int y, int w, int h, int mx, int my) {
        int rowH = 38, rows = Math.max(1, h / rowH);
        listScroll = Math.max(0, Math.min(listScroll, Math.max(0, cases.size() - rows)));
        g.enableScissor(x - 2, y, x + w + 4, y + h);
        for (int i = listScroll; i < cases.size() && i < listScroll + rows; i++) {
            CompoundTag c = cases.get(i);
            int ry = y + (i - listScroll) * rowH;
            boolean on = c.getInt("id") == pick;
            boolean hover = in(mx, my, x, ry, w, rowH - 4);
            int tilt = (c.getInt("id") % 3) - 1;
            g.pose().pushPose();
            g.pose().translate(x + w / 2F, ry + rowH / 2F, 0);
            g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(on ? 0 : tilt * 1.2F));
            g.pose().translate(-(x + w / 2F), -(ry + rowH / 2F), 0);
            note(g, x, ry, w, rowH - 5, on ? 0xFFFFFBEA : hover ? 0xFFF8F3E2 : PAPER);
            if (on) g.renderOutline(x - 1, ry - 1, w + 2, rowH - 3, STRING);
            pin(g, x + w / 2, ry + 2, pinColour(c.getString("status")));
            g.drawString(font, clip(c.getString("headline"), w - 8), x + 4, ry + 5, kindColour(c.getString("kind")), false);
            small(g, c.getString("place"), x + 4, ry + 15, INK_SOFT, w - 8);
            small(g, c.getString("when"), x + 4, ry + 23, INK_FAINT, w / 2 + 6);
            if (!c.getBoolean("notices")) strengthPips(g, c.getString("strength"), x + w - 26, ry + 24);
            g.pose().popPose();
            final int id = c.getInt("id");
            click(x, ry, w, rowH - 4, () -> { pick = id; noteScroll = 0; filters.clear(); });
            if (hover) tip(c.getString("title"), c.getString("what"), c.getString("statusWords") + " · " + c.getString("strength"));
        }
        g.disableScissor();
        if (cases.size() > rows) small(g, (listScroll + 1) + "-" + Math.min(cases.size(), listScroll + rows) + " of " + cases.size() + " (scroll)",
            x + 2, y + h - 8, 0xFF2A1A08, w);
    }

    private void drawCase(GuiGraphics g, CompoundTag c, int x, int y, int w, int h, int mx, int my) {
        // The case's own note.
        int nh = 58;
        note(g, x, y, w, nh, PAPER);
        pin(g, x + 6, y + 3, pinColour(c.getString("status")));
        pin(g, x + w - 6, y + 3, pinColour(c.getString("status")));
        int fx = x + 6;
        if (c.contains("victimFace")) {
            face(g, c.getCompound("victimFace"), fx, y + 8, 30, mx, my);
            small(g, "Victim", fx, y + 40, INK_FAINT, 30);
            fx += 36;
        }
        g.drawString(font, clip("Case " + c.getInt("id") + ": " + c.getString("title"), w - (fx - x) - 90), fx, y + 7, INK, false);
        small(g, c.getString("what") + ".", fx, y + 19, INK_SOFT, w - (fx - x) - 90);
        small(g, c.getString("when") + " · " + c.getString("place"), fx, y + 28, INK_SOFT, w - (fx - x) - 90);
        String inv = c.getString("investigator");
        if (c.contains("investigatorFace")) {
            face(g, c.getCompound("investigatorFace"), fx, y + 38, 16, mx, my);
            small(g, "On the case: " + inv, fx + 20, y + 43, INK, w - (fx - x) - 110);
        } else small(g, "On the case: " + inv, fx, y + 43, INK, w - (fx - x) - 110);
        // The stamp and the leads.
        stamp(g, c.getString("statusWords"), x + w - 84, y + 8, pinColour(c.getString("status")));
        small(g, c.getString("strength"), x + w - 84, y + 28, INK, 80);
        strengthPips(g, c.getString("strength"), x + w - 30, y + 28);
        if (c.getInt("bounty") > 0) UiStyle.badge(g, font, "Bounty " + c.getInt("bounty"), x + w - 84, y + 38, UiStyle.STAR);
        if (!c.getString("accused").isEmpty()) small(g, "Accused: " + c.getString("accused"), x + w - 84, y + 49, UiStyle.DANGER, 80);
        // The tabs.
        int ty = y + nh + 4;
        String[][] tabs = { { "board", "Clues" }, { "suspects", "Suspects" }, { "evidence", "Evidence" }, { "notes", "Notes (" + c.getList("notes", Tag.TAG_COMPOUND).size() + ")" } };
        int tx = x;
        for (String[] t : tabs) {
            int tw = font.width(t[1]) + 12;
            tabButton(g, t[1], tx, ty, tab.equals(t[0]), mx, my, () -> tab = t[0]);
            tx += tw + 3;
        }
        int by = ty + 18, bh = h - (by - y) - 22;
        switch (tab) {
            case "suspects" -> drawSuspects(g, c, x, by, w, bh, mx, my);
            case "evidence" -> drawEvidence(g, c, x, by, w, bh);
            case "notes" -> drawNotes(g, c, x, by, w, bh, mx, my);
            default -> drawClues(g, c, x, by, w, bh, mx, my);
        }
        // The foot: what a player can do.
        int fy = y + h - 16, bx = x;
        final int id = c.getInt("id");
        bx += paperButton(g, c.getBoolean("followed") ? "Unfollow" : "Follow", bx, fy, 0, mx, my, true, () -> act("follow", id)) + 4;
        if (c.getBoolean("current")) {
            if (c.contains("takenBy")) bx += paperButton(g, "Taken by " + c.getString("takenBy"), bx, fy, 0, mx, my, false, () -> { }) + 4;
            else bx += paperButton(g, c.getBoolean("mine") ? "Hand back to the watch" : "Take the case", bx, fy, 0, mx, my, true, () -> act("take", id)) + 4;
            if (data.getInt("working") != id) bx += paperButton(g, "Ask about this case", bx, fy, 0, mx, my, true, () -> act("work", id)) + 4;
            if (c.getString("status").equals("ARREST") && c.getBoolean("mayPresent")) bx += paperButton(g, "Present at court", bx, fy, 0, mx, my, true, () -> act("court", id)) + 4;
            bx += paperButton(g, "Bounty +5", bx, fy, 0, mx, my, true, () -> {
                CompoundTag a = new CompoundTag();
                a.putInt("case", id);
                a.putInt("coins", 5);
                DetectiveNetwork.act("bounty", a);
            }) + 4;
        } else if (c.getString("status").equals("COLD")) {
            paperButton(g, "Reopen the case", bx, fy, 0, mx, my, true, () -> act("reopen", id));
        }
        if (!c.getString("verdict").isEmpty()) small(g, "Verdict: " + c.getString("verdict"), bx + 4, fy + 4, 0xFF1E140A, x + w - bx - 4);
    }

    private void drawClues(GuiGraphics g, CompoundTag c, int x, int y, int w, int h, int mx, int my) {
        ListTag clues = c.getList("clues", Tag.TAG_COMPOUND);
        int unfound = c.getInt("unfound");
        int n = clues.size() + Math.min(unfound, 4);
        if (n == 0) {
            note(g, x + 20, y + 10, w - 40, 40, CARD);
            centred(g, "No clues yet. Look round the scene: a magnifying glass helps.", x + w / 2, y + 26, INK_SOFT);
            return;
        }
        int cols = Math.max(1, Math.min(4, (w + 6) / 92)), cw = (w - (cols - 1) * 8) / cols, chh = 56;
        int rows = Math.max(1, (h - 16) / (chh + 10));
        List<int[]> centres = new ArrayList<>();
        int shown = Math.min(n, cols * rows);
        for (int i = 0; i < shown; i++) {
            int col = i % cols, row = i / cols;
            int ox = x + col * (cw + 8) + (row % 2 == 1 ? 6 : 0) - (row % 2 == 1 && col == cols - 1 ? 6 : 0);
            int oy = y + 4 + row * (chh + 10) + ((i * 7) % 5);
            centres.add(new int[]{ ox + cw / 2, oy + 4 });
        }
        // The red string first, under the cards: clue to clue, in the order they lead.
        for (int i = 1; i < Math.min(clues.size(), shown); i++) line(g, centres.get(i - 1)[0], centres.get(i - 1)[1], centres.get(i)[0], centres.get(i)[1], STRING);
        for (int i = 0; i < shown; i++) {
            int[] ctr = centres.get(i);
            int ox = ctr[0] - cw / 2, oy = ctr[1] - 4;
            if (i < clues.size()) {
                CompoundTag k = clues.getCompound(i);
                boolean hover = in(mx, my, ox, oy, cw, chh);
                note(g, ox, oy, cw, chh, hover ? 0xFFFFFDF4 : CARD);
                g.fill(ox, oy + 9, ox + cw, oy + 10, 0xFFE3A0A0);   // the index card's red rule
                pin(g, ctr[0], ctr[1], PIN_RED);
                small(g, (k.getInt("n")) + ". " + label(k.getString("kind")), ox + 3, oy + 2, kindInk(k.getString("kind")), cw - 6);
                List<FormattedCharSequence> lines = font.split(FormattedText.of(k.getString("text")), (int) ((cw - 6) / 0.75F));
                for (int l = 0; l < Math.min(4, lines.size()); l++) smallSeq(g, lines.get(l), ox + 3, oy + 12 + l * 8, INK);
                ListTag leads = k.getList("leads", Tag.TAG_STRING);
                if (!leads.isEmpty()) small(g, "→ " + leads.getString(0), ox + 3, oy + chh - 9, 0xFF2A5A9A, cw - 6);
                if (hover) {
                    tip(label(k.getString("kind")) + " (clue " + k.getInt("n") + ")", k.getString("text"));
                    if (!k.getString("hint").isEmpty()) tip(k.getString("hint"));
                    tip("Found by " + k.getString("by") + ", " + k.getString("when"));
                    List<String> ls = strings(leads);
                    if (!ls.isEmpty()) tip("Points to: " + String.join(", ", ls));
                }
            } else {
                note(g, ox, oy, cw, chh, 0x88F3EEDB);
                pin(g, ctr[0], ctr[1], PIN_GREY);
                centred(g, "?", ctr[0], oy + 20, INK_FAINT);
                small(g, "Still out there", ox + 6, oy + chh - 12, INK_FAINT, cw - 8);
            }
        }
        if (n > shown) small(g, "+" + (n - shown) + " more", x + w - 50, y + h - 8, 0xFF2A1A08, 50);
        // The witnesses who have spoken, as chips under the cards.
        ListTag wit = c.getList("witnesses", Tag.TAG_COMPOUND);
        int wy = y + h - 10, wx = x;
        for (int i = 0; i < wit.size() && wx < x + w - 60; i++) {
            CompoundTag wt = wit.getCompound(i);
            wx += UiStyle.chip(g, font, wt.getString("name") + " (" + wt.getInt("sure") + "% sure)", wx, wy - 2, 0xFF5A7FB0) + 4;
        }
        if (!c.getString("coroner").isEmpty() && wit.isEmpty()) small(g, c.getString("coroner"), x, wy, 0xFF1E140A, w);
    }

    /** The suspects: faces of the folk the found clues leave, filtered by what was said of the culprit. */
    private void drawSuspects(GuiGraphics g, CompoundTag c, int x, int y, int w, int h, int mx, int my) {
        ListTag all = c.getList("suspects", Tag.TAG_COMPOUND);
        // The chips: every value somebody left by the clues has (so a chip never empties the list on its own).
        List<String[]> chips = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < all.size(); i++) {
            CompoundTag s = all.getCompound(i);
            if (!s.getBoolean("left")) continue;
            for (String[] ch : chipsOf(s)) if (seen.add(ch[0])) chips.add(ch);
        }
        int cx = x, cy = y;
        small(g, "Filter by what was seen:", x, cy + 2, 0xFF1E140A, 110);
        cx += 112;
        for (String[] ch : chips) {
            int cw = font.width(ch[1]) * 3 / 4 + 10;
            if (cx + cw > x + w) { cx = x; cy += 12; }
            boolean on = filters.contains(ch[0]);
            g.fill(cx, cy, cx + cw, cy + 10, on ? 0xFFB3201C : 0xFFEDE5CC);
            g.renderOutline(cx, cy, cw, 10, on ? 0xFF6A100E : PAPER_EDGE);
            small(g, ch[1], cx + 5, cy + 2, on ? 0xFFFFF4E8 : INK, cw);
            click(cx, cy, cw, 10, () -> { if (!filters.remove(ch[0])) filters.add(ch[0]); });
            cx += cw + 3;
            if (cy > y + 24) break;
        }
        int gy = cy + 14;
        List<CompoundTag> list = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            CompoundTag s = all.getCompound(i);
            if (!s.getBoolean("left")) continue;
            boolean ok = true;
            for (String f : filters) if (!has(s, f)) { ok = false; break; }
            if (ok) list.add(s);
        }
        int left0 = c.getInt("left");
        small(g, list.size() + " of " + left0 + " the clues leave" + (filters.isEmpty() ? "" : " (filtered)") + "  ·  " + all.size() + " grown folk in all",
            x, gy, 0xFF1E140A, w);
        int fs = 30, cell = 46, cols = Math.max(1, w / cell);
        int rows = Math.max(1, (y + h - gy - 12) / 44);
        for (int i = 0; i < list.size() && i < cols * rows; i++) {
            CompoundTag s = list.get(i);
            int fx = x + (i % cols) * cell, fy = gy + 10 + (i / cols) * 44;
            note(g, fx, fy, cell - 4, 42, s.getBoolean("accused") ? 0xFFF4D6CF : CARD);
            CompoundTag face = new CompoundTag();
            face.putUUID("u", s.getUUID("id"));
            face.putString("n", s.getString("name"));
            face.putInt("id", s.getInt("eid"));
            face.putLong("look", s.getLong("look"));
            face.putInt("marks", s.getInt("marks"));
            face.putBoolean("p", s.getBoolean("player"));                    // [suspects] a player: its own skin
            face(g, face, fx + (cell - 4 - fs) / 2, fy + 2, fs, mx, my);
            small(g, s.getString("name"), fx + 2, fy + 33, s.getBoolean("player") ? 0xFF2A4A7A : INK, cell - 6);
            if (s.getBoolean("player")) {
                final java.util.UUID pid = s.getUUID("id");
                final int caseId = c.getInt("id");
                click(fx, fy, cell - 4, 42, () -> {
                    CompoundTag a = new CompoundTag();
                    a.putInt("case", caseId);
                    a.putString("who", pid.toString());
                    DetectiveNetwork.act("suspect", a);
                });
            }
            if (in(mx, my, fx, fy, cell - 4, 42) && s.getBoolean("player")) {
                tip(s.getString("name"), "A player" + (s.getBoolean("cleared") ? ", cleared: their alibi held" : ", in town at the hour"),
                    "Wears " + s.getString("outfit") + (s.getInt("col") >= 0 ? " (" + COLOURS[clampI(s.getInt("col"), 0, 15)] + ")" : ""),
                    "Click: question, search or accuse them (face to face)");
            } else if (in(mx, my, fx, fy, cell - 4, 42)) {
                tip(s.getString("name"), (s.getBoolean("male") ? "Man" : "Woman") + ", " + new String[]{ "shortish", "middling height", "tallish" }[clampI(s.getInt("h"), 0, 2)]
                    + ", " + new String[]{ "slim", "medium-built", "broad" }[clampI(s.getInt("b"), 0, 2)], "Wears " + s.getString("outfit")
                    + (s.getInt("col") >= 0 ? " (" + COLOURS[clampI(s.getInt("col"), 0, 15)] + ")" : ""));
            }
        }
        if (list.isEmpty()) small(g, "Nobody fits all of that. Take a filter off.", x, gy + 16, 0xFF1E140A, w);
    }

    private static final String[] COLOURS = {"white", "orange", "magenta", "light blue", "yellow", "lime", "pink", "grey", "light grey", "cyan",
        "purple", "blue", "brown", "green", "red", "black"};
    private static final String[] HAIRS = {"black", "dark brown", "brown", "chestnut", "auburn", "red", "ginger", "blonde", "ash", "flaxen", "grey"};

    private static List<String[]> chipsOf(CompoundTag s) {
        List<String[]> out = new ArrayList<>();
        if (s.getBoolean("player")) out.add(new String[]{ "player", "Player" });
        else out.add(new String[]{ "sex:" + s.getBoolean("male"), s.getBoolean("male") ? "Man" : "Woman" });
        out.add(new String[]{ "h:" + s.getInt("h"), new String[]{ "Shortish", "Middling", "Tallish" }[clampI(s.getInt("h"), 0, 2)] });
        out.add(new String[]{ "b:" + s.getInt("b"), new String[]{ "Slim", "Medium", "Broad" }[clampI(s.getInt("b"), 0, 2)] });
        if (!s.getString("trade").isEmpty()) out.add(new String[]{ "t:" + s.getString("trade"), cap(tradeWord(s.getString("outfit"))) });
        if (s.getInt("col") >= 0) out.add(new String[]{ "c:" + s.getInt("col"), cap(COLOURS[clampI(s.getInt("col"), 0, 15)]) });
        if (s.getInt("hair") >= 0) out.add(new String[]{ "hair:" + s.getInt("hair"), cap(HAIRS[clampI(s.getInt("hair"), 0, 10)]) + " hair" });
        return out;
    }

    private static boolean has(CompoundTag s, String f) {
        for (String[] ch : chipsOf(s)) if (ch[0].equals(f)) return true;
        // [suspects] What the town can't tell of a player (its sex, its hair) never rules it out.
        if (s.getBoolean("player") && (f.startsWith("sex:") || f.startsWith("hair:"))) return true;
        // A chip of another kind than any this suspect has (no colour of its own): it can't be ruled in.
        return false;
    }

    private static String tradeWord(String outfit) {
        String o = outfit.startsWith("a ") ? outfit.substring(2) : outfit.startsWith("an ") ? outfit.substring(3) : outfit;
        int i = o.indexOf(" and ");
        return i > 0 ? o.substring(0, i) : o;
    }

    private void drawEvidence(GuiGraphics g, CompoundTag c, int x, int y, int w, int h) {
        ListTag ev = c.getList("evidence", Tag.TAG_STRING);
        note(g, x, y, w, h - 2, PAPER);
        g.drawString(font, "Evidence log", x + 6, y + 4, INK, false);
        g.fill(x + 6, y + 14, x + w - 6, y + 15, PAPER_EDGE);
        if (ev.isEmpty()) {
            small(g, "Nothing bagged yet. Right-click a clue to bag it; a police search bags what's hidden in a house.", x + 6, y + 20, INK_SOFT, w - 12);
            return;
        }
        int ly = y + 19;
        for (int i = 0; i < ev.size() && ly < y + h - 10; i++) {
            String[] p = ev.getString(i).split("\\|", -1);
            if (p.length < 5) continue;
            g.fill(x + 6, ly + 1, x + 10, ly + 5, PIN_RED);
            small(g, cap(p[1]), x + 14, ly, INK, w / 2);
            small(g, "found " + p[2] + " by " + p[3] + ", " + p[4], x + 14, ly + 8, INK_FAINT, w - 20);
            ly += 19;
        }
    }

    private void drawNotes(GuiGraphics g, CompoundTag c, int x, int y, int w, int h, int mx, int my) {
        ListTag notes = c.getList("notes", Tag.TAG_COMPOUND);
        note(g, x, y, w, h - 2, PAPER);
        int boxY = y + h - 20;
        int rows = Math.max(1, (boxY - y - 6) / 22);
        noteScroll = Math.max(0, Math.min(noteScroll, Math.max(0, notes.size() - rows)));
        int start = Math.max(0, notes.size() - rows - noteScroll);
        int ny = y + 4;
        for (int i = start; i < notes.size() && i < start + rows; i++) {
            CompoundTag n = notes.getCompound(i);
            boolean auto = n.getBoolean("auto");
            if (n.hasUUID("u")) {
                CompoundTag face = new CompoundTag();
                face.putUUID("u", n.getUUID("u"));
                face.putString("n", n.getString("name"));
                face.putBoolean("p", n.getBoolean("player"));
                face.putInt("id", -1);
                if (n.getLong("look") != 0) face.putLong("look", n.getLong("look"));
                face.putInt("marks", n.getInt("marks"));
                face(g, face, x + 4, ny + 1, 18, mx, my);
            } else {
                g.fill(x + 4, ny + 1, x + 22, ny + 19, 0xFF4A3A2A);
                centred(g, "W", x + 13, ny + 6, 0xFFE8D8B0);
            }
            small(g, n.getString("name") + (auto ? " (the watch)" : "") + " · " + n.getString("when"), x + 26, ny + 1, auto ? 0xFF2A4A7A : INK_SOFT, w - 32);
            List<FormattedCharSequence> lines = font.split(FormattedText.of(n.getString("text")), (int) ((w - 32) / 0.75F));
            for (int l = 0; l < Math.min(2, lines.size()); l++) smallSeq(g, lines.get(l), x + 26, ny + 9 + l * 7, INK);
            if (lines.size() > 2 && in(mx, my, x, ny, w, 20)) tip(n.getString("text"));
            ny += 22;
        }
        if (notes.isEmpty()) small(g, "No notes yet. The watch writes as it works; write your own below.", x + 6, y + 6, INK_SOFT, w - 12);
        noteBox.visible = true;
        noteBox.setX(x + 4);
        noteBox.setY(boxY);
        noteBox.setWidth(w - 50);
        noteBox.render(g, mx, my, 0);
        final int id = c.getInt("id");
        paperButton(g, "Pin", x + w - 42, boxY + 1, 36, mx, my, !noteBox.getValue().isBlank(), () -> pinNote(id));
    }

    private void pinNote(int id) {
        String t = noteBox.getValue().trim();
        if (t.isEmpty()) return;
        CompoundTag a = new CompoundTag();
        a.putInt("case", id);
        a.putString("text", t);
        DetectiveNetwork.act("note", a);
        noteBox.setValue("");
        noteScroll = 0;
    }

    private void act(String action, int id) {
        CompoundTag a = new CompoundTag();
        a.putInt("case", id);
        DetectiveNetwork.act(action, a);
    }

    // ------------------------------------------------------------------ the look

    /** Cork's speckle: the same dots every frame (from the spot), cheap. */
    private void speckle(GuiGraphics g, int x, int y, int w, int h) {
        long seed = 1234567L;
        for (int i = 0; i < (w * h) / 90; i++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            int dx = (int) ((seed >>> 33) % w), dy = (int) ((seed >>> 17) % h);
            int col = (seed & 3) == 0 ? CORK_DARK : (seed & 3) == 1 ? CORK_LIGHT : 0xFFA27A4C;
            g.fill(x + Math.abs(dx), y + Math.abs(dy), x + Math.abs(dx) + 1, y + Math.abs(dy) + 1, col);
        }
    }

    private static void note(GuiGraphics g, int x, int y, int w, int h, int fill) {
        g.fill(x + 2, y + 2, x + w + 2, y + h + 2, 0x55000000);
        g.fill(x, y, x + w, y + h, fill);
        g.renderOutline(x, y, w, h, PAPER_EDGE);
    }

    private static void pin(GuiGraphics g, int x, int y, int colour) {
        g.fill(x - 2, y - 1, x + 3, y + 3, 0xFF2A1A10);
        g.fill(x - 1, y - 2, x + 2, y + 2, colour);
        g.fill(x - 1, y - 2, x, y - 1, 0xFFFFFFFF);
    }

    private void stamp(GuiGraphics g, String words, int x, int y, int colour) {
        g.pose().pushPose();
        g.pose().translate(x + 40, y + 8, 0);
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-6F));
        String t = words.toUpperCase(Locale.ROOT);
        int tw = font.width(t);
        g.renderOutline(-tw / 2 - 4, -7, tw + 8, 15, colour);
        g.renderOutline(-tw / 2 - 3, -6, tw + 6, 13, colour);
        g.drawString(font, t, -tw / 2, -3, colour, false);
        g.pose().popPose();
    }

    private static void strengthPips(GuiGraphics g, String strength, int x, int y) {
        int n = strength.startsWith("Strong") ? 3 : strength.startsWith("A few") ? 2 : 1;
        int col = n == 3 ? 0xFF2E8B3A : n == 2 ? 0xFFD08A1A : 0xFF7A8BA0;
        for (int i = 0; i < 3; i++) g.fill(x + i * 7, y, x + i * 7 + 5, y + 5, i < n ? col : 0x40000000);
    }

    /** A line of red string from (x1, y1) to (x2, y2), with a little sag. */
    private static void line(GuiGraphics g, int x1, int y1, int x2, int y2, int colour) {
        double dx = x2 - x1, dy = y2 - y1, len = Math.sqrt(dx * dx + dy * dy);
        if (len < 1) return;
        int steps = (int) Math.max(2, len / 3);
        double px = x1, py = y1;
        for (int i = 1; i <= steps; i++) {
            double t = i / (double) steps;
            double sx = x1 + dx * t, sy = y1 + dy * t + Math.sin(Math.PI * t) * Math.min(10, len / 12);
            seg(g, px, py, sx, sy, colour);
            px = sx;
            py = sy;
        }
    }

    private static void seg(GuiGraphics g, double x1, double y1, double x2, double y2, int colour) {
        double dx = x2 - x1, dy = y2 - y1, len = Math.sqrt(dx * dx + dy * dy);
        g.pose().pushPose();
        g.pose().translate((float) x1, (float) y1, 0);
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotation((float) Math.atan2(dy, dx)));
        g.fill(0, 0, (int) Math.ceil(len) + 1, 1, colour);
        g.pose().popPose();
    }

    private void tabButton(GuiGraphics g, String label, int x, int y, boolean on, int mx, int my, Runnable r) {
        int tw = font.width(label) + 12;
        boolean hover = in(mx, my, x, y, tw, 14);
        g.fill(x, y, x + tw, y + 14, on ? 0xFFFBF6E2 : hover ? 0xFFE9DFC2 : 0xFFD8CBA6);
        g.renderOutline(x, y, tw, 14, on ? FRAME : 0xFF9A8460);
        g.drawString(font, label, x + 6, y + 3, on ? INK : INK_SOFT, false);
        click(x, y, tw, 14, r);
    }

    private int paperButton(GuiGraphics g, String label, int x, int y, int w, int mx, int my, boolean enabled, Runnable r) {
        int bw = w > 0 ? w : font.width(label) + 12;
        boolean hover = enabled && in(mx, my, x, y, bw, 14);
        g.fill(x, y, x + bw, y + 14, !enabled ? 0xFFBDB4A0 : hover ? 0xFFFFF6D8 : 0xFFEFE4C4);
        g.renderOutline(x, y, bw, 14, enabled ? 0xFF6E5420 : 0xFF9A9080);
        g.drawString(font, label, x + (bw - font.width(label)) / 2, y + 3, enabled ? INK : INK_FAINT, false);
        if (enabled) click(x, y, bw, 14, r);
        return bw;
    }

    /** A person's face in a frame: a folk's likeness (live in sight, else painted from its look), a player's skin. */
    private void face(GuiGraphics g, CompoundTag f, int x, int y, int size, int mx, int my) {
        UUID who = f.hasUUID("u") ? f.getUUID("u") : null;
        String name = f.getString("n");
        if (f.getBoolean("p") && who != null) {
            var conn = Minecraft.getInstance().getConnection();
            var info = conn == null ? null : conn.getPlayerInfo(who);
            var skin = info != null ? info.getSkin() : net.minecraft.client.resources.DefaultPlayerSkin.get(who);
            g.fill(x, y, x + size, y + size, 0xFF3A2A1A);
            net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g, skin, x + 1, y + 1, size - 2);
            g.renderOutline(x, y, size, size, FRAME);
            return;
        }
        LivingEntity e = FolkPortrait.find(f.getInt("id"), who);
        int rgb = who == null ? 0 : 0xFF000000 | (int) (who.getLeastSignificantBits() & 0xFFFFFF);
        ResourceLocation pic = e == null && f.contains("look") ? FolkFaces.pictureOf(f.getLong("look"), f.getInt("marks")) : null;
        if (pic != null) {
            g.fill(x, y, x + size, y + size, rgb == 0 ? 0xFF8FA3B5 : UiStyle.accentWash(rgb));
            int fw = size * 13 / 18, fh = size * 16 / 18;
            g.blit(pic, x + (size - fw) / 2, y + 1, fw, fh, 8F, 8F, 8, 10, 128, 128);
            g.blit(pic, x + (size - fw) / 2, y + 1, fw, fh, 40F, 8F, 8, 10, 128, 128);
            g.renderOutline(x, y, size, size, FRAME);
            return;
        }
        FolkPortrait.draw(g, font, e, name, rgb, 0xFF8FA3B5, x, y, size, size, true, mx, my);
    }

    private void small(GuiGraphics g, String s, int x, int y, int colour, int max) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75F, 0.75F, 1F);
        g.drawString(font, clip(s, (int) (max / 0.75F)), 0, 0, colour, false);
        g.pose().popPose();
    }

    private void smallSeq(GuiGraphics g, FormattedCharSequence s, int x, int y, int colour) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75F, 0.75F, 1F);
        g.drawString(font, s, 0, 0, colour, false);
        g.pose().popPose();
    }

    private void centred(GuiGraphics g, String s, int cx, int y, int colour) {
        g.drawString(font, s, cx - font.width(s) / 2, y, colour, false);
    }

    private String clip(String s, int max) {
        return UiStyle.clip(font, s, max);
    }

    private static int pinColour(String status) {
        return switch (status) {
            case "OPEN" -> PIN_YELLOW;
            case "SUSPECT" -> 0xFFE07A1A;
            case "ARREST", "COURT" -> PIN_BLUE;
            case "SOLVED" -> PIN_GREEN;
            default -> PIN_GREY;
        };
    }

    private static int kindColour(String kind) {
        return switch (kind) {
            case "MURDER" -> 0xFF8E1C14;
            case "ASSAULT" -> 0xFFA2401A;
            default -> INK;
        };
    }

    private static String label(String kind) {
        return switch (kind) {
            case "witness" -> "Witness";
            case "footprints" -> "Boot prints";
            case "trail" -> "A trail";
            case "cloth" -> "Torn cloth";
            case "hair" -> "Hairs";
            case "note" -> "A note";
            case "lock" -> "Forced lock";
            case "blood" -> "Blood";
            case "weapon" -> "The weapon";
            case "goods_home" -> "Stolen goods";
            case "goods_fence" -> "At the fence";
            case "boast" -> "Overheard";
            case "spending" -> "Spending";
            case "hour" -> "The hour";
            case "tool" -> "Dropped";
            case "ditched" -> "Ditched clothes";
            default -> cap(kind);
        };
    }

    private static int kindInk(String kind) {
        return switch (kind) {
            case "witness", "boast", "goods_fence", "spending" -> 0xFF2A4A7A;
            case "blood", "weapon" -> 0xFF8E1C14;
            default -> 0xFF5A3A12;
        };
    }

    private static List<String> strings(ListTag l) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < l.size(); i++) out.add(l.getString(i));
        return out;
    }

    private static String cap(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static int clampI(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private void tip(String... lines) {
        for (String l : lines) if (l != null && !l.isEmpty()) tipLines.add(l);
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private void click(int x, int y, int w, int h, Runnable r) {
        zones.add(new int[]{ x, y, w, h });
        clicks.add(r);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (noteBox.visible && noteBox.isMouseOver(mx, my)) return super.mouseClicked(mx, my, button);
        for (int i = zones.size() - 1; i >= 0; i--) {
            int[] z = zones.get(i);
            if (in(mx, my, z[0], z[1], z[2], z[3])) {
                UiStyle.click();
                clicks.get(i).run();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (mx < left + 132) listScroll = Math.max(0, listScroll - (int) Math.signum(dy));
        else noteScroll = Math.max(0, noteScroll + (int) Math.signum(dy));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (noteBox.visible && noteBox.isFocused()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                pinNote(pick);
                return true;
            }
            if (key != GLFW.GLFW_KEY_ESCAPE) return noteBox.keyPressed(key, scan, mods);
        }
        return super.keyPressed(key, scan, mods);
    }
}
