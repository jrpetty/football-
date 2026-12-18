package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.net.BattleAskPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * [battle] The War Banner's screen: the field and your orders, and the town's past wars.
 *
 * <p><b>The field.</b> On the left the map of the ground round the fight (the land's own colours, shaded by height), every
 * company on it as a marker in its town's colour with its kind's letter, the way it faces, and a line to where it is
 * going; a routed one blinks. On the right the companies, yours first: men standing out of mustered, morale, what it is
 * doing and who said so. Choose one of yours, then an order: Hold, Charge, Rejoin, Deploy at once; Move, Volley, Fall back
 * and Fire at want a place, clicked on the map (the banner remembers the company: point it in the world and use it to send
 * them there). "Fire arrows" lights the archers' next volleys. A button that cannot be used is greyed and says why; the
 * status line at the foot says what was done. The news of the fight under the list.
 *
 * <p><b>Past wars.</b> The town's totals, then every war it has fought, newest first, as a card: the enemy and the days,
 * the outcome, the lives and the coin. Click one for its after-action report: the timeline, the map of its biggest battle,
 * casualties by kind of company (ours against theirs), each battle, the terms, the commanders, the heroes, the fallen, the
 * money, the land, the memorial.
 */
public final class WarBannerScreen extends Screen {

    private static CompoundTag data = new CompoundTag();
    @Nullable private static WarBannerScreen open;

    private int tab;                    // 0 the field, 1 past wars, 2 rivals, 3 command, 4 the pay chest
    @Nullable private String armedCommand, armedFor;   // [warcommand] a commander's order waiting for its place on the map
    @Nullable private String selected;
    @Nullable private String armed;     // an order waiting for its place on the map
    private boolean fire;
    private int report = -1;
    private int listScroll, warScroll, reportScroll;
    private long lastAsk;
    private final List<int[]> boxes = new ArrayList<>();
    private final List<Runnable> acts = new ArrayList<>();
    private int mapX, mapY, mapS;

    static final String[] ORDERS = { "HOLD", "MOVE", "VOLLEY", "CHARGE", "FALL_BACK", "DEPLOY", "FIRE_AT", "REJOIN" };
    static final String[] ORDER_WORDS = { "Hold", "Move here…", "Volley at…", "Charge!", "Fall back…", "Deploy works", "Fire engines at…", "Rejoin line" };
    static final boolean[] PLACED = { false, true, true, false, true, false, true, false };

    private WarBannerScreen() {
        super(Component.literal("War Banner"));
    }

    /** A page from the server: the screen opened, or brought up to date. */
    public static void heard(CompoundTag t) {
        data = t;
        Minecraft mc = Minecraft.getInstance();
        if (open == null || mc.screen != open) {
            open = new WarBannerScreen();
            mc.setScreen(open);
        }
        if (t.contains("report")) {
            open.tab = 1;
            open.report = t.getInt("report");
        }
    }

    static void ask(String action, String company, String arg, int x, int z, boolean fire) {
        PacketDistributor.sendToServer(new BattleAskPayload(action, company == null ? "" : company, arg, x, z, fire));
    }

    @Override
    public void tick() {
        long now = System.currentTimeMillis();
        if (now - lastAsk > 1500) {
            lastAsk = now;
            ask("open", "", "", 0, 0, false);
        }
    }

    @Override
    public void removed() {
        open = null;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderTransparentBackground(g);
        boxes.clear();
        acts.clear();
        int x = 8, y = 8, w = width - 16, h = height - 16;
        UiStyle.shadow(g, x, y, w, h);
        UiStyle.panel(g, x, y, w, h);
        UiStyle.headerBand(g, x, y, w, 20);
        String mine = data.getString("mineName");
        UiStyle.title(g, font, mine.isEmpty() ? "War Banner" : "War Banner — " + mine + "'s army", x + UiStyle.S2, y + 6);
        int tx = x + w - UiStyle.S2;
        String[] tabs = { "Field", "Past wars", "Rivals", "Command", "Pay chest" };
        int[] order = { 0, 3, 4, 2, 1 };
        for (int oi = order.length - 1; oi >= 0; oi--) {
            int i = order[oi];
            int tw = font.width(tabs[i]) + 14;
            tx -= tw;
            boolean over = in(mx, my, tx, y + 2, tw, 18);
            UiStyle.topTab(g, tx, y + 2, tw, 18, UiStyle.State.of(true, tab == i, over));
            g.drawString(font, tabs[i], tx + 7, y + 7, UiStyle.TEXT, false);
            final int k = i;
            zone(tx, y + 2, tw, 18, () -> { tab = k; report = -1; });
            tx -= 2;
        }
        {                                                                   // [commissions] the war's orders: engines, arms, shot
            int ow = font.width("War orders") + 14;
            tx -= ow + 6;
            boolean over = in(mx, my, tx, y + 2, ow, 16);
            UiStyle.button(g, font, "War orders", tx, y + 2, ow, 16, UiStyle.State.of(true, false, over));
            if (over) hoverTip = "Commission siege engines, arms, armour, arrows and shot for the war, out of the treasury.";
            zone(tx, y + 2, ow, 16, () -> {
                net.minecraft.nbt.CompoundTag a = new net.minecraft.nbt.CompoundTag();
                a.putString("tab", "war");
                com.jrpetty.mcassistant.net.LifeNetwork.act("commission", "open", a);
            });
        }
        int bodyY = y + 24, bodyH = h - 24 - 16;
        if (tab == 0) field(g, x + UiStyle.S1, bodyY, w - 2 * UiStyle.S1, bodyH, mx, my);
        else if (tab == 2) rivals(g, x + UiStyle.S1, bodyY, w - 2 * UiStyle.S1, bodyH, mx, my);
        else if (tab == 3) WarCommandPages.command(this, g, font, data, x + UiStyle.S1, bodyY, w - 2 * UiStyle.S1, bodyH, mx, my);
        else if (tab == 4) WarCommandPages.chest(this, g, font, data, x + UiStyle.S1, bodyY, w - 2 * UiStyle.S1, bodyH, mx, my);
        else if (report >= 0) report(g, x + UiStyle.S1, bodyY, w - 2 * UiStyle.S1, bodyH, mx, my);
        else past(g, x + UiStyle.S1, bodyY, w - 2 * UiStyle.S1, bodyH, mx, my);
        // The status line.
        String said = data.getString("said");
        String status = armedCommand != null ? "Click the map to choose " + WarCommandPages.armedWords(armedCommand) + "; right-click to cancel."
            : armed != null ? "Click the map to choose where (" + words(armed) + "); right-click to cancel." : !said.isEmpty() ? said : data.getString("status");
        g.fill(x + 1, y + h - 14, x + w - 1, y + h - 1, UiStyle.PANEL_HEADER);
        UiStyle.text(g, font, status, x + UiStyle.S2, y + h - 11, w - 2 * UiStyle.S2, armed != null || armedCommand != null ? UiStyle.INFO : UiStyle.TEXT_MUTED);
        super.render(g, mx, my, pt);
        if (hoverTip != null) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 400);
            UiStyle.tooltip(g, font, hoverTip, mx, my, 220);
            g.pose().popPose();
        }
        hoverTip = null;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
    }

    @Nullable private String hoverTip;

    /** [warcommand] A tooltip from a page drawn by another class. */
    void tip(String s) {
        hoverTip = s;
    }

    /** [warcommand] A commander's order that wants a place: to the Field page, to click it on the map. */
    void armCommand(String order, String company) {
        armedCommand = order;
        armedFor = company;
        armed = null;
        tab = 0;
    }

    static String words(String order) {
        for (int i = 0; i < ORDERS.length; i++) if (ORDERS[i].equals(order)) return ORDER_WORDS[i].replace("…", "");
        return order.toLowerCase(Locale.ROOT);
    }

    // ------------------------------------------------------------------ the field

    void field(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        int s = Math.min(h, (int) (w * 0.56));
        mapX = x;
        mapY = y;
        mapS = s;
        String tip = drawMap(g, font, data, x, y, s, selected, mx, my);
        if (tip != null) hoverTip = tip;
        zone(x, y, s, s, () -> mapClick(mx(), my()));
        int rx = x + s + UiStyle.S2, rw = w - s - UiStyle.S2;
        list(g, rx, y, rw, h, mx, my);
    }

    private double lastMx, lastMy;

    double mx() { return lastMx; }

    double my() { return lastMy; }

    /** The map: the ground, the companies. Returns the hovered company's tooltip, if any. Shared with the board's War room. */
    @Nullable
    static String drawMap(GuiGraphics g, Font font, CompoundTag d, int x, int y, int s, @Nullable String selected, int mx, int my) {
        UiStyle.well(g, x, y, s, s);
        CompoundTag ground = d.getCompound("ground");
        int[] rgb = ground.getIntArray("rgb");
        int n = Math.max(1, ground.getInt("n"));
        if (rgb.length == n * n) {
            for (int j = 0; j < n; j++) {
                int y0 = y + 1 + j * (s - 2) / n, y1 = y + 1 + (j + 1) * (s - 2) / n;
                for (int i = 0; i < n; i++) {
                    int x0 = x + 1 + i * (s - 2) / n, x1 = x + 1 + (i + 1) * (s - 2) / n;
                    g.fill(x0, y0, x1, y1, 0xFF000000 | rgb[j * n + i]);
                }
            }
        }
        g.fill(x + 1, y + 1, x + s - 1, y + s - 1, 0x22000000);
        int cx = d.getInt("cx"), cz = d.getInt("cz"), half = Math.max(1, d.getInt("half"));
        // A compass rose and a scale.
        g.drawString(font, "N", x + s - 10, y + 4, 0xFFFFFFFF, true);
        int bar = Math.round((s - 2) * 16f / (2 * half));
        g.fill(x + 6, y + s - 8, x + 6 + bar, y + s - 6, 0xFFFFFFFF);
        g.drawString(font, "16", x + 8 + bar, y + s - 12, 0xFFFFFFFF, true);
        String tip = null;
        long blink = System.currentTimeMillis() / 300;
        // The siege works and the engines, under the companies: an engine a small round-cornered block in its side's colour with
        // its letter (t, m, b, c, r), a broken one greyed; the tower, the ladders, the mine; a breach a red gap in the wall.
        ListTag works = d.getList("works", Tag.TAG_COMPOUND);
        for (int i = 0; i < works.size(); i++) {
            CompoundTag w = works.getCompound(i);
            int px = x + (int) Math.round((w.getDouble("x") - cx + half) / (2.0 * half) * s);
            int pz = y + (int) Math.round((w.getDouble("z") - cz + half) / (2.0 * half) * s);
            if (px < x + 4 || pz < y + 4 || px > x + s - 4 || pz > y + s - 4) continue;
            String type = w.getString("type");
            int colour = 0xFF000000 | w.getInt("colour");
            int r = 4;
            switch (type) {
                case "breach" -> {
                    boolean on = blink % 4 != 0;
                    for (int k = -4; k <= 4; k++) {                                // a jagged red tear
                        int dy = (k & 1) == 0 ? -2 : 2;
                        g.fill(px + k, pz + dy - 1, px + k + 1, pz + dy + 2, on ? 0xFFE02020 : 0xFF801010);
                    }
                    g.fill(px - 1, pz - 1, px + 2, pz + 2, 0xFF200000);
                    r = 5;
                }
                case "ladder" -> {
                    g.fill(px - 3, pz - 4, px - 2, pz + 5, 0xFF6B4A2A);
                    g.fill(px + 2, pz - 4, px + 3, pz + 5, 0xFF6B4A2A);
                    for (int k = -3; k <= 3; k += 2) g.fill(px - 2, pz + k, px + 2, pz + k + 1, 0xFF8B6A3A);
                }
                case "mine" -> {
                    g.fill(px - 3, pz - 3, px + 4, pz + 4, 0xFF2A1A0A);
                    g.fill(px - 2, pz - 2, px + 3, pz + 3, 0xFF5A3A1A);
                }
                case "tower" -> {
                    g.fill(px - 4, pz - 5, px + 5, pz + 6, w.getBoolean("ours") ? 0xFF101010 : 0xFF600000);
                    g.fill(px - 3, pz - 4, px + 4, pz + 5, 0xFF7A5230);
                    g.fill(px - 3, pz - 4, px + 4, pz - 2, colour);
                    g.drawString(font, "T", px - 2, pz - 1, 0xFFFFFFFF, false);
                    r = 5;
                }
                default -> {                                                   // an engine
                    boolean broken = w.getString("state").equals("BROKEN");
                    int body = broken ? 0xFF606060 : 0xFF8A5A2A;
                    g.fill(px - 4, pz - 3, px + 5, pz + 4, w.getBoolean("ours") ? 0xFF101010 : 0xFF600000);
                    g.fill(px - 3, pz - 4, px + 4, pz + 5, w.getBoolean("ours") ? 0xFF101010 : 0xFF600000);
                    g.fill(px - 3, pz - 2, px + 4, pz + 3, broken ? 0xFF808080 : colour);
                    g.fill(px - 2, pz - 3, px + 3, pz + 4, broken ? 0xFF808080 : colour);
                    g.fill(px - 3, pz + 3, px + 4, pz + 4, body);
                    String m = w.getString("mark");
                    g.drawString(font, m, px - font.width(m) / 2 + 1, pz - 4, light(colour) && !broken ? 0xFF101010 : 0xFFFFFFFF, false);
                }
            }
            if (Math.abs(mx - px) <= r && Math.abs(my - pz) <= r) tip = w.getString("name");
        }
        ListTag cos = d.getList("companies", Tag.TAG_COMPOUND);
        for (int i = 0; i < cos.size(); i++) {
            CompoundTag c = cos.getCompound(i);
            int px = x + (int) Math.round((c.getDouble("x") - cx + half) / (2.0 * half) * s);
            int pz = y + (int) Math.round((c.getDouble("z") - cz + half) / (2.0 * half) * s);
            if (px < x + 4 || pz < y + 4 || px > x + s - 4 || pz > y + s - 4) continue;
            int colour = 0xFF000000 | c.getInt("colour");
            boolean routed = c.getString("spirit").equals("ROUTED");
            // The way it is going.
            int gx = x + (int) Math.round((c.getDouble("gx") - cx + half) / (2.0 * half) * s), gz = y + (int) Math.round((c.getDouble("gz") - cz + half) / (2.0 * half) * s);
            if (Math.abs(gx - px) + Math.abs(gz - pz) > 4) dotted(g, px, pz, gx, gz, c.getBoolean("ours") ? 0xC0FFFFFF : 0x80FFB0A0);
            // Its facing.
            int fx = px + (int) Math.round(c.getDouble("fx") * 8), fz = pz + (int) Math.round(c.getDouble("fz") * 8);
            dotted(g, px, pz, fx, fz, 0xFFFFFFFF);
            int bw = 11, bh = 8;
            boolean sel = c.getString("id").equals(selected);
            if (sel) g.fill(px - bw / 2 - 2, pz - bh / 2 - 2, px + bw / 2 + 3, pz + bh / 2 + 3, 0xFFFFE070);
            if (!routed || blink % 2 == 0) {
                g.fill(px - bw / 2 - 1, pz - bh / 2 - 1, px + bw / 2 + 2, pz + bh / 2 + 2, c.getBoolean("ours") ? 0xFF101010 : 0xFF600000);
                g.fill(px - bw / 2, pz - bh / 2, px + bw / 2 + 1, pz + bh / 2 + 1, colour);
                String m = c.getString("mark");
                g.drawString(font, m, px - font.width(m) / 2 + 1, pz - 3, light(colour) ? 0xFF101010 : 0xFFFFFFFF, false);
            }
            if (Math.abs(mx - px) <= bw / 2 + 2 && Math.abs(my - pz) <= bh / 2 + 2) {
                tip = c.getString("name") + ": " + c.getInt("men") + "/" + c.getInt("start") + " men, " + c.getString("shape") + ", morale " + c.getInt("morale")
                    + (routed ? " — ROUTED" : c.getString("spirit").equals("SHAKEN") ? " — shaken" : "") + ". Orders: " + c.getString("order") + " (" + c.getString("by") + ").";
            }
        }
        if (cos.isEmpty()) {
            String e = "No companies in the field";
            g.drawString(font, e, x + (s - font.width(e)) / 2, y + s / 2 - 4, 0xFFFFFFFF, true);
        }
        return tip;
    }

    /** A light colour (dark ink on it). */
    static boolean light(int argb) {
        int r = argb >> 16 & 255, gr = argb >> 8 & 255, b = argb & 255;
        return r * 299 + gr * 587 + b * 114 > 150000;
    }

    static void dotted(GuiGraphics g, int x0, int y0, int x1, int y1, int c) {
        int n = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int k = 0; k <= n; k += 2) {
            int px = x0 + (x1 - x0) * k / Math.max(1, n), py = y0 + (y1 - y0) * k / Math.max(1, n);
            g.fill(px, py, px + 1, py + 1, c);
        }
    }

    /** A click on the map: a company chosen; or, with an order waiting for its place, the order sent there. */
    void mapClick(double mx, double my) {
        int cx = data.getInt("cx"), cz = data.getInt("cz"), half = Math.max(1, data.getInt("half"));
        int wx = (int) Math.floor(cx - half + (mx - mapX) / mapS * 2 * half), wz = (int) Math.floor(cz - half + (my - mapY) / mapS * 2 * half);
        if (armedCommand != null) {
            ask("command", armedFor == null ? "" : armedFor, armedCommand, wx, wz, false);
            armedCommand = null;
            UiStyle.click();
            return;
        }
        if (armed != null && selected != null) {
            ask("order", selected, armed, wx, wz, fire);
            armed = null;
            UiStyle.click();
            return;
        }
        ListTag cos = data.getList("companies", Tag.TAG_COMPOUND);
        double best = 64;
        for (int i = 0; i < cos.size(); i++) {
            CompoundTag c = cos.getCompound(i);
            double px = mapX + (c.getDouble("x") - cx + half) / (2.0 * half) * mapS, pz = mapY + (c.getDouble("z") - cz + half) / (2.0 * half) * mapS;
            double d = (px - mx) * (px - mx) + (pz - my) * (pz - my);
            if (d < best) { best = d; selected = c.getString("id"); }
        }
        if (selected != null) ask("choose", selected, "", 0, 0, fire);
    }

    /** The companies, yours first, and the orders for the one chosen. */
    void list(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        ListTag cos = data.getList("companies", Tag.TAG_COMPOUND);
        List<CompoundTag> ours = new ArrayList<>(), theirs = new ArrayList<>();
        for (int i = 0; i < cos.size(); i++) (cos.getCompound(i).getBoolean("ours") ? ours : theirs).add(cos.getCompound(i));
        List<CompoundTag> all = new ArrayList<>(ours);
        all.addAll(theirs);
        int ordersH = 3 * 20 + 14, newsH = 4 * 10 + 4;
        int listH = h - ordersH - newsH - 8;
        UiStyle.well(g, x, y, w, listH);
        int row = 24, rows = Math.max(1, (listH - 2) / row);
        listScroll = Math.max(0, Math.min(listScroll, Math.max(0, all.size() - rows)));
        CompoundTag sel = null;
        for (CompoundTag c : all) if (c.getString("id").equals(selected)) sel = c;
        for (int k = 0; k < rows && k + listScroll < all.size(); k++) {
            CompoundTag c = all.get(k + listScroll);
            int ry = y + 1 + k * row;
            boolean over = in(mx, my, x + 1, ry, w - 6, row - 1);
            boolean isSel = c.getString("id").equals(selected);
            UiStyle.tile(g, x + 1, ry, w - 6, row - 1, UiStyle.State.of(true, isSel, over));
            int colour = 0xFF000000 | c.getInt("colour");
            g.fill(x + 4, ry + 3, x + 14, ry + 13, colour);
            g.drawString(font, c.getString("mark"), x + 7, ry + 4, light(colour) ? 0xFF101010 : 0xFFFFFFFF, false);
            boolean isOurs = c.getBoolean("ours");
            String spirit = c.getString("spirit");
            UiStyle.text(g, font, c.getString("name") + (c.getBoolean("joined") ? " (you)" : ""), x + 18, ry + 3, w - 90, isOurs ? UiStyle.TEXT : UiStyle.TEXT_FAINT);
            String sub = c.getString("order") + " · " + c.getString("shape") + " · " + c.getString("by");
            UiStyle.text(g, font, sub, x + 18, ry + 13, w - 90, UiStyle.TEXT_FAINT);
            int bx = x + w - 70;
            String men = c.getInt("men") + "/" + c.getInt("start");
            g.drawString(font, men, bx + 62 - font.width(men), ry + 3, UiStyle.TEXT_MUTED, false);
            int m = c.getInt("morale");
            UiStyle.bar(g, bx, ry + 14, 62, 4, m / 100F, spirit.equals("ROUTED") ? UiStyle.DANGER_FILL : spirit.equals("SHAKEN") ? UiStyle.WARNING_FILL : UiStyle.SUCCESS_FILL);
            final String id = c.getString("id");
            zone(x + 1, ry, w - 6, row - 1, () -> { selected = id; armed = null; ask("choose", id, "", 0, 0, fire); });
        }
        UiStyle.scrollBar(g, x + w - 4, y + 1, listH - 2, listScroll, Math.max(0, all.size() - rows), rows);
        if (all.isEmpty()) UiStyle.empty(g, font, "No army in the field", "Companies show here when your town musters.", x, y, w, listH);
        // The orders.
        int oy = y + listH + 4;
        String head = sel == null ? "Choose a company" : "Orders for " + sel.getString("name");
        UiStyle.text(g, font, head, x, oy, w, UiStyle.TEXT);
        int bw = (w - 6) / 4;
        for (int i = 0; i < ORDERS.length; i++) {
            int bx = x + (i % 4) * (bw + 2), by = oy + 11 + (i / 4) * 20;
            String why = sel == null ? "Choose one of your companies first (click it on the map or in the list)." : unfit(sel, i);
            boolean ok = why.isEmpty();
            boolean over = in(mx, my, bx, by, bw, 18);
            UiStyle.button(g, font, ORDER_WORDS[i], bx, by, bw, 18, UiStyle.State.of(ok, ORDERS[i].equals(armed), over));
            if (over && !ok) hoverTip = why;
            else if (over) hoverTip = PLACED[i] ? ORDER_WORDS[i].replace("…", "") + ": then click the map where." : ORDER_WORDS[i];
            final int k = i;
            final CompoundTag fsel = sel;
            if (ok) zone(bx, by, bw, 18, () -> {
                UiStyle.click();
                if (PLACED[k]) armed = ORDERS[k];
                else ask("order", fsel.getString("id"), ORDERS[k], 0, 0, fire);
            });
        }
        // Fire arrows and Join.
        int ry = oy + 11 + 40;
        boolean archers = sel != null && sel.getString("kind").equals("ARCHERS");
        boolean overF = in(mx, my, x, ry, 90, 14);
        UiStyle.tile(g, x, ry + 2, 10, 10, UiStyle.State.of(archers, fire, overF));
        if (fire) g.fill(x + 2, ry + 4, x + 8, ry + 10, UiStyle.DANGER_FILL);
        g.drawString(font, "Fire arrows", x + 14, ry + 3, archers ? UiStyle.TEXT : UiStyle.TEXT_DISABLED, false);
        if (overF && !archers) hoverTip = "Only an archer company looses fire arrows.";
        if (archers) zone(x, ry, 90, 14, () -> { fire = !fire; ask("choose", selected, "", 0, 0, fire); });
        if (sel != null) {
            boolean joined = sel.getBoolean("joined"), mineSide = sel.getBoolean("ours") || data.getString("mine").isEmpty();
            int jw = 110, jx = x + w - jw;
            boolean overJ = in(mx, my, jx, ry, jw, 14);
            UiStyle.button(g, font, joined ? "You fight in it" : "Join this company", jx, ry, jw, 14, UiStyle.State.of(!joined && mineSide, joined, overJ));
            if (overJ) hoverTip = joined ? "You march and fight with " + sel.getString("name") + ", and may give it orders."
                : !mineSide ? "That is the enemy's company." : "Fight in its ranks in person (a citizen of its town), and lead it.";
            final String id = sel.getString("id");
            if (!joined && mineSide) zone(jx, ry, jw, 14, () -> ask("join", id, "", 0, 0, false));
        }
        // The news.
        int ny = y + h - newsH;
        UiStyle.well(g, x, ny, w, newsH, UiStyle.CARD);
        ListTag news = data.getList("news", Tag.TAG_STRING);
        for (int k = 0; k < 4 && k < news.size(); k++) {
            String line = news.getString(news.size() - 1 - k);
            UiStyle.text(g, font, "» " + line, x + 3, ny + 3 + k * 10, w - 6, k == 0 ? UiStyle.TEXT : UiStyle.TEXT_FAINT);
        }
        if (news.isEmpty()) UiStyle.text(g, font, "No news of the fight yet.", x + 3, ny + 3, w - 6, UiStyle.TEXT_FAINT);
    }

    /** Why this order cannot go to this company, from the server (empty: it can). */
    static String unfit(CompoundTag c, int i) {
        ListTag l = c.getList("unfit", Tag.TAG_STRING);
        return i < l.size() ? l.getString(i) : c.getString("may");
    }

    // ------------------------------------------------------------------ rivals

    /** The towns near, how they stand with yours, and (for a town's leader) a council of war to call on one. */
    void rivals(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        ListTag l = data.getList("rivals", Tag.TAG_COMPOUND);
        UiStyle.text(g, font, "Your neighbours. A town's leader may put a war to its council; the town's own way (its vote, its herald) decides it.", x, y + 2, w, UiStyle.TEXT_MUTED);
        int ry = y + 16;
        for (int i = 0; i < l.size() && ry + 26 <= y + h; i++) {
            CompoundTag r = l.getCompound(i);
            int rel = r.getInt("relation");
            UiStyle.card(g, x, ry, w, 24, rel <= -50 ? 0xFFC2452F : rel < 0 ? 0xFFD39B2A : 0xFF4E9A3A);
            UiStyle.text(g, font, r.getString("name") + (r.getBoolean("war") ? " — at war" : ""), x + 8, ry + 3, w / 2, UiStyle.TEXT);
            UiStyle.text(g, font, r.getString("gov") + " · relations " + rel, x + 8, ry + 13, w / 2, UiStyle.TEXT_FAINT);
            String why = r.getString("why");
            boolean ok = why.isEmpty() && !r.getBoolean("war");
            int bw = 150, bx = x + w - bw - 6;
            boolean over = in(mx, my, bx, ry + 3, bw, 18);
            UiStyle.button(g, font, "Call a council of war", bx, ry + 3, bw, 18, UiStyle.State.of(ok, false, over));
            if (over) hoverTip = ok ? "Put a war with " + r.getString("name") + " to the town's council: it votes, then the herald and the ultimatum."
                : r.getBoolean("war") ? "Already at war." : "Not now: " + why + ".";
            final String id = r.getString("id");
            if (ok) zone(bx, ry + 3, bw, 18, () -> ask("council", "", id, 0, 0, false));
            ry += 26;
        }
        if (l.isEmpty()) UiStyle.empty(g, font, "No neighbours", "Towns near yours show here, with how you stand.", x, ry, w, h - (ry - y));
    }

    // ------------------------------------------------------------------ past wars

    void past(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        CompoundTag p = data.getCompound("past");
        int ty = drawTotals(g, font, p, x, y, w);
        ListTag wars = p.getList("wars", Tag.TAG_COMPOUND);
        int cardH = 44, rows = Math.max(1, (h - (ty - y) - 2) / (cardH + 2));
        warScroll = Math.max(0, Math.min(warScroll, Math.max(0, wars.size() - rows)));
        for (int k = 0; k < rows && k + warScroll < wars.size(); k++) {
            CompoundTag r = wars.getCompound(k + warScroll);
            int cy = ty + k * (cardH + 2);
            boolean over = in(mx, my, x, cy, w - 6, cardH);
            warCard(g, font, r, x, cy, w - 6, cardH, over);
            final int idx = k + warScroll;
            zone(x, cy, w - 6, cardH, () -> { report = idx; reportScroll = 0; });
        }
        UiStyle.scrollBar(g, x + w - 4, ty, h - (ty - y), warScroll, Math.max(0, wars.size() - rows), rows);
        if (wars.isEmpty()) UiStyle.empty(g, font, "No wars yet", "Every war the town fights is written up here: its battles, its cost and its treaty.", x, ty, w, h - (ty - y));
    }

    /** The town's totals across its wars, as chips; returns where the list begins. Shared with the board's War room. */
    static int drawTotals(GuiGraphics g, Font font, CompoundTag p, int x, int y, int w) {
        int cx = x;
        cx += UiStyle.chip(g, font, "Wars fought " + p.getInt("fought"), cx, y + 2, 0xFF6F7C8A) + 4;
        cx += UiStyle.chip(g, font, "Won " + p.getInt("won"), cx, y + 2, 0xFF4E9A3A) + 4;
        cx += UiStyle.chip(g, font, "Lost " + p.getInt("lost"), cx, y + 2, 0xFFC2452F) + 4;
        cx += UiStyle.chip(g, font, "Lives lost " + p.getInt("lives"), cx, y + 2, 0xFF7A5200) + 4;
        int net = p.getInt("net");
        UiStyle.chip(g, font, "Net " + (net >= 0 ? "+" : "") + UiStyle.number(net) + "c", cx, y + 2, net >= 0 ? 0xFF4E9A3A : 0xFFC2452F);
        return y + 18;
    }

    static int outcomeColour(String o) {
        return switch (o) {
            case "VICTORY" -> 0xFF4E9A3A;
            case "DEFEAT" -> 0xFFC2452F;
            case "TREATY" -> 0xFF4A82C8;
            case "ONGOING" -> 0xFFD39B2A;
            default -> 0xFF8B8B8B;
        };
    }

    /** One war as a card. Shared with the board's War room. */
    static void warCard(GuiGraphics g, Font font, CompoundTag r, int x, int y, int w, int h, boolean over) {
        String o = r.getString("outcome");
        UiStyle.card(g, x, y, w, h, outcomeColour(o));
        if (over) g.renderOutline(x, y, w, h, UiStyle.EDGE);
        String title = "The war with " + r.getString("enemyName");
        UiStyle.text(g, font, title, x + 8, y + 4, w - 90, UiStyle.TEXT);
        UiStyle.chip(g, font, o.equals("ONGOING") ? "Going on" : o.charAt(0) + o.substring(1).toLowerCase(Locale.ROOT), x + w - 70, y + 3, outcomeColour(o));
        String days = "day " + r.getLong("began") + (r.contains("ended") ? " to " + r.getLong("ended") : "") + " (" + r.getLong("days") + " days)";
        UiStyle.text(g, font, days + (r.getString("cause").isEmpty() ? "" : " · " + r.getString("cause")), x + 8, y + 15, w - 16, UiStyle.TEXT_MUTED);
        String lives = r.getInt("killed") + " killed, " + r.getInt("wounded") + " wounded, " + r.getInt("taken") + " taken (theirs " + r.getInt("killedThem") + ", "
            + r.getInt("woundedThem") + ", " + r.getInt("takenThem") + ")";
        int net = r.getInt("received") + r.getInt("plunder") - r.getInt("paid") - r.getInt("spending") - r.getInt("wages") - r.getInt("kit") - r.getInt("rations") - r.getInt("mercs");
        UiStyle.text(g, font, lives + " · net " + (net >= 0 ? "+" : "") + net + "c · " + r.getList("battles", Tag.TAG_COMPOUND).size() + " battles", x + 8, y + 25, w - 16,
            UiStyle.TEXT_FAINT);
        String terms = r.getString("terms");
        if (!terms.isEmpty()) UiStyle.text(g, font, "Terms: " + terms, x + 8, y + 34, w - 16, UiStyle.TEXT_FAINT);
    }

    // ------------------------------------------------------------------ the after-action report

    void report(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        ListTag wars = data.getCompound("past").getList("wars", Tag.TAG_COMPOUND);
        if (report >= wars.size()) { report = -1; return; }
        CompoundTag r = wars.getCompound(report);
        boolean overB = in(mx, my, x, y, 60, 16);
        UiStyle.button(g, font, "« Past wars", x, y, 60, 16, UiStyle.State.of(true, false, overB));
        zone(x, y, 60, 16, () -> report = -1);
        String o = r.getString("outcome");
        UiStyle.text(g, font, "After-action report: the war with " + r.getString("enemyName"), x + 66, y + 4, w - 140, UiStyle.TEXT);
        UiStyle.chip(g, font, o, x + w - 70, y + 3, outcomeColour(o));
        int top = y + 20, colW = (w - 8) / 2;
        // Left: the battle map and the casualties by kind.
        int ms = Math.min(colW, (h - 20) / 2 - 4);
        drawSnapshot(g, font, r.getCompound("map"), x, top, ms);
        drawKinds(g, font, r, x + ms + 6, top, colW - ms - 6, ms);
        // The timeline under them.
        int ly = top + ms + 6;
        UiStyle.heading(g, font, "Timeline", x, ly, colW);
        ListTag tl = r.getList("timeline", Tag.TAG_STRING);
        int lines = Math.max(1, (y + h - ly - 14) / 10);
        reportScroll = Math.max(0, Math.min(reportScroll, Math.max(0, tl.size() - lines)));
        for (int k = 0; k < lines && k + reportScroll < tl.size(); k++) UiStyle.text(g, font, tl.getString(k + reportScroll), x + 2, ly + 12 + k * 10, colW - 8, UiStyle.TEXT_MUTED);
        // Right: the facts.
        int rx = x + colW + 8, ry = top;
        List<String[]> facts = new ArrayList<>();
        facts.add(new String[]{ "Days", "day " + r.getLong("began") + " to " + (r.contains("ended") ? r.getLong("ended") : "now") + " (" + r.getLong("days") + " days)" });
        facts.add(new String[]{ "Cause", r.getString("cause") });
        facts.add(new String[]{ "Terms", r.getString("terms") });
        facts.add(new String[]{ "Lives", r.getInt("killed") + " killed, " + r.getInt("wounded") + " wounded, " + r.getInt("taken") + " taken; theirs " + r.getInt("killedThem")
            + ", " + r.getInt("woundedThem") + ", " + r.getInt("takenThem") });
        facts.add(new String[]{ "The fallen", join(r.getList("fallen", Tag.TAG_STRING), "none") });
        facts.add(new String[]{ "Money", "war footing " + r.getInt("spending") + "c; received " + r.getInt("received") + "c; paid " + r.getInt("paid") + "c" });
        facts.add(new String[]{ "The army", "pay " + r.getInt("wages") + "c, kit " + r.getInt("kit") + "c, bread " + r.getInt("rations") + "c, sellswords " + r.getInt("mercs")
            + "c; plunder taken " + r.getInt("plunder") + "c" });           // [warcommand] the army's own bill
        facts.add(new String[]{ "Damage", r.getInt("broken") + " blocks broken, " + r.getInt("fires") + " fires; " + r.getInt("mended") + " mended" });
        facts.add(new String[]{ "Land", r.getString("land").isEmpty() ? "no change" : r.getString("land") });
        facts.add(new String[]{ "Commanders", join(r.getList("commanders", Tag.TAG_STRING), "—") });
        facts.add(new String[]{ "Heroes", join(r.getList("heroes", Tag.TAG_STRING), "—") });
        facts.add(new String[]{ "Memorial", r.getString("memorial").isEmpty() ? "—" : r.getString("memorial") });
        for (String[] f : facts) {
            if (ry > y + h - 40) break;
            g.drawString(font, f[0], rx, ry, UiStyle.TEXT, false);
            List<net.minecraft.util.FormattedCharSequence> wrap = font.split(Component.literal(f[1].isEmpty() ? "—" : f[1]), colW - 70);
            int most = f[0].equals("Terms") ? 4 : 2;                           // a treaty's clauses run long
            for (int k = 0; k < Math.min(most, wrap.size()); k++) g.drawString(font, wrap.get(k), rx + 66, ry + k * 10, UiStyle.TEXT_MUTED, false);
            ry += Math.min(most, Math.max(1, wrap.size())) * 10 + 2;
        }
        UiStyle.heading(g, font, "Battles", rx, ry, colW);
        ry += 12;
        ListTag bl = r.getList("battles", Tag.TAG_COMPOUND);
        for (int k = 0; k < bl.size() && ry < y + h - 10; k++) {
            CompoundTag b = bl.getCompound(k);
            int[] u = b.getIntArray("ours"), t = b.getIntArray("theirs");
            String line = b.getString("name") + ", day " + b.getLong("day") + ": " + b.getString("result") + " (ours " + sum(u) + " down, theirs " + sum(t) + ")";
            UiStyle.text(g, font, line, rx, ry, colW - 4, b.getString("result").equals("won") ? UiStyle.SUCCESS : b.getString("result").equals("lost") ? UiStyle.DANGER : UiStyle.TEXT_MUTED);
            if (in(mx, my, rx, ry, colW - 4, 10)) hoverTip = b.getString("summary");
            ry += 10;
        }
        if (bl.isEmpty()) UiStyle.text(g, font, "No battle in the field.", rx, ry, colW, UiStyle.TEXT_FAINT);
    }

    static int sum(int[] a) {
        int n = 0;
        for (int v : a) n += v;
        return n;
    }

    static String join(ListTag l, String none) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < l.size(); i++) out.add(l.getString(i));
        return out.isEmpty() ? none : String.join(", ", out);
    }

    /** The biggest battle's map: each company where it stood, ours in green, theirs in red. */
    static void drawSnapshot(GuiGraphics g, Font font, CompoundTag m, int x, int y, int s) {
        UiStyle.well(g, x, y, s, s, 0xFF6F8F4E);
        ListTag l = m.getList("companies", Tag.TAG_COMPOUND);
        boolean flip = m.getBoolean("flip");
        float reach = 8;
        for (int i = 0; i < l.size(); i++) reach = Math.max(reach, Math.max(Math.abs(l.getCompound(i).getFloat("x")), Math.abs(l.getCompound(i).getFloat("z"))));
        reach *= 1.2F;
        for (int i = 0; i < l.size(); i++) {
            CompoundTag c = l.getCompound(i);
            int px = x + s / 2 + Math.round(c.getFloat("x") / reach * (s / 2F)), pz = y + s / 2 + Math.round(c.getFloat("z") / reach * (s / 2F));
            boolean ours = (c.getInt("side") == 0) != flip;
            int col = ours ? 0xFF2E7D32 : 0xFFB71C1C;
            int r = 3 + Math.min(4, c.getInt("men") / 3);
            g.fill(px - r, pz - r / 2, px + r, pz + r / 2 + 1, 0xFF101010);
            g.fill(px - r + 1, pz - r / 2 + 1, px + r - 1, pz + r / 2, col);
            g.drawString(font, c.getString("mark"), px - 2, pz - 3, 0xFFFFFFFF, false);
        }
        String name = m.getString("name");
        g.drawString(font, name.isEmpty() ? "No battle map" : UiStyle.clip(font, name, s - 6), x + 3, y + s - 10, 0xFFFFFFFF, true);
    }

    /** Casualties by kind of company: ours against theirs, killed and wounded. */
    static void drawKinds(GuiGraphics g, Font font, CompoundTag r, int x, int y, int w, int h) {
        UiStyle.heading(g, font, "Casualties by company", x, y, w);
        CompoundTag ours = r.getCompound("kinds"), theirs = r.getCompound("kindsThem");
        java.util.Set<String> kinds = new java.util.TreeSet<>(ours.getAllKeys());
        kinds.addAll(theirs.getAllKeys());
        int most = 1;
        for (String k : kinds) most = Math.max(most, Math.max(down(ours.getCompound(k)), down(theirs.getCompound(k))));
        int ry = y + 14, bw = Math.max(10, w - 60);
        for (String k : kinds) {
            if (ry > y + h - 12) break;
            g.drawString(font, k.charAt(0) + k.substring(1).toLowerCase(Locale.ROOT), x, ry, UiStyle.TEXT_MUTED, false);
            int a = down(ours.getCompound(k)), b = down(theirs.getCompound(k));
            g.fill(x + 56, ry, x + 56 + bw * a / most, ry + 4, 0xFF2E7D32);
            g.fill(x + 56, ry + 5, x + 56 + bw * b / most, ry + 9, 0xFFB71C1C);
            ry += 12;
        }
        if (kinds.isEmpty()) g.drawString(font, "None counted", x, ry, UiStyle.TEXT_FAINT, false);
        else g.drawString(font, "■ ours  ■ theirs", x, y + h - 9, UiStyle.TEXT_FAINT, false);
    }

    static int down(CompoundTag k) {
        return k.getInt("killed") + k.getInt("wounded") + k.getInt("taken");
    }

    // ------------------------------------------------------------------ input

    void zone(int x, int y, int w, int h, Runnable r) {
        boxes.add(new int[]{ x, y, w, h });
        acts.add(r);
    }

    static boolean in(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        lastMx = mx;
        lastMy = my;
        if (button == 1 && (armed != null || armedCommand != null)) {
            armed = null;
            armedCommand = null;
            return true;
        }
        if (button != 0) return super.mouseClicked(mx, my, button);
        for (int i = boxes.size() - 1; i >= 0; i--) {
            int[] b = boxes.get(i);
            if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) {
                acts.get(i).run();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        int d = sy > 0 ? -1 : 1;
        if (tab == 0) listScroll += d;
        else if (report >= 0) reportScroll += d;
        else warScroll += d;
        return true;
    }

    /** Pictures: the screen opened on its own with this page. */
    public static void openForPictures(CompoundTag t, int tabNo, int reportNo) {
        heard(t);
        if (open != null) {
            open.tab = tabNo;
            open.report = reportNo;
        }
    }
}
