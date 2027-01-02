package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.entity.siege.SiegeEngineEntity;
import com.jrpetty.mcassistant.entity.siege.SiegeLoading;
import com.jrpetty.mcassistant.net.SiegeNetwork;
import com.jrpetty.mcassistant.village.SiegeSpec;
import com.jrpetty.mcassistant.village.SiegeSpec.Ammo;
import com.jrpetty.mcassistant.village.SiegeSpec.Engine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * [siege] The aim screen: a panel at the side, the world left in full view behind it so the arc the shot will fly can be
 * seen in it (SiegeClient draws it, from this screen's settings, as they move). Its two controls (the trebuchet's
 * counterweight and sling; elevation and torsion, draw or charge for the others) and its bearing, each on a slider with
 * a step either side; where that lands, how far and how long in the air, and whether the shot may break anything there
 * (and why not); the shot to load, out of its pile or your pack; how far it is wound; Wind, Load and Fire, each switched
 * off with its reason when it can't be done; watch the shot; the crew's orders; and a line saying what happened last and
 * why. A ram's: set it on the gate ahead, and lend a hand pushing.
 */
public class SiegeAimScreen extends Screen {

    static final int W = 236;
    @Nullable private static SiegeAimScreen last;
    private static long lastClosed;
    private static boolean tipSeen;

    private CompoundTag s;
    private final int id;
    private double a, b;
    private float yaw, baseYaw;
    private int touched = -100, sent = -100, ticks;
    private boolean dirty;
    private int dragging = -1;
    private int px, py, ph;
    private final List<Hit> hits = new ArrayList<>();

    /** A clickable part of the panel, and why it is switched off (null: on). */
    private record Hit(int x, int y, int w, int h, String act, @Nullable String why, @Nullable String tip) {
        boolean in(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    SiegeAimScreen(CompoundTag first) {
        super(Component.literal("Siege engine"));
        this.s = first;
        this.id = first.getInt("id");
        this.a = first.getDouble("a");
        this.b = first.getDouble("b");
        this.yaw = first.getFloat("yaw");
        this.baseYaw = yaw;
        if (SiegeClientConfig.watch() && !first.getBoolean("watching")) send("watch", t -> t.putBoolean("on", true));
    }

    int engineId() { return id; }
    double a() { return a; }
    double b() { return b; }
    float yaw() { return yaw; }

    @Nullable
    Ammo ammo() {
        int l = s.getInt("loaded");
        return l >= 0 ? Ammo.of(l) : Ammo.of(s.getInt("next"));
    }

    @Nullable
    String protectedWhy() {
        return s.contains("protected") ? s.getString("protected") : null;
    }

    Engine kind() {
        return Engine.of(s.getInt("kind"));
    }

    /** The screen just closed, still drawn in the world for a moment (its arc fading out). */
    @Nullable
    static SiegeAimScreen lingering() {
        Minecraft mc = Minecraft.getInstance();
        if (last == null || mc.level == null || mc.level.getGameTime() - lastClosed > 40 || SiegeClient.watching()) return null;
        return last;
    }

    /** The server's word on the engine. */
    void heard(CompoundTag t) {
        this.s = t;
        if (ticks - touched > 30 && dragging < 0) {
            a = t.getDouble("a");
            b = t.getDouble("b");
            yaw = t.getFloat("yaw");
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        // Nothing: the world stays in full view behind the panel, the arc drawn in it.
    }

    @Override
    public void tick() {
        ticks++;
        if (dirty && ticks - sent >= 3) {
            send("aim", t -> {
                t.putDouble("a", a);
                t.putDouble("b", b);
                t.putFloat("yaw", yaw);
            });
            dirty = false;
            sent = ticks;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getEntity(id) instanceof SiegeEngineEntity e) || !e.isAlive()) onClose();
    }

    @Override
    public void onClose() {
        send("close", t -> { });
        last = this;
        lastClosed = minecraft != null && minecraft.level != null ? minecraft.level.getGameTime() : 0;
        super.onClose();
    }

    private interface Fill {
        void put(CompoundTag t);
    }

    private void send(String op, Fill f) {
        CompoundTag t = new CompoundTag();
        t.putString("op", op);
        t.putInt("id", id);
        f.put(t);
        SiegeNetwork.ask(t);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        if (SiegeClient.watching()) return;                    // the camera is out with the shot
        hits.clear();
        Engine k = kind();
        px = UiStyle.S2;
        py = UiStyle.S2;
        ph = Math.min(height - UiStyle.S4, k.throwsShot() ? 318 : 200);
        UiStyle.shadow(g, px, py, W, ph);
        UiStyle.panel(g, px, py, W, ph);
        UiStyle.headerBand(g, px, py, W, 22);
        int x = px + UiStyle.S2, w = W - UiStyle.S4;
        UiStyle.title(g, font, k.title, x, py + 7);
        String badge = stateWords();
        UiStyle.badge(g, font, badge, px + W - UiStyle.S2 - font.width(badge) - 8, py + 5, stateFill());
        int y = py + 28;
        // Health and crew.
        float hp = s.getFloat("health") / k.health;
        UiStyle.bar(g, x, y, 60, 6, hp, hp > 0.5F ? UiStyle.SUCCESS_FILL : hp > 0.25F ? UiStyle.WARNING_FILL : UiStyle.DANGER_FILL);
        int crew = s.getInt("crew"), hands = s.getInt("hands");
        String crewLine = String.format(Locale.ROOT, "Hands %d of %d%s · skill %d%%", hands, k.crew, crew > 0 ? " (" + crew + " folk)" : "",
            (int) Math.round(s.getDouble("skill") * 100));
        UiStyle.text(g, font, crewLine, x + 66, y - 1, w - 66, UiStyle.TEXT_MUTED);
        y += 12;
        if (!k.throwsShot()) {
            renderRam(g, mx, my, x, y, w);
            renderStatus(g, x, w);
            tooltips(g, mx, my);
            return;
        }
        // The two controls and the bearing.
        y = slider(g, mx, my, 0, x, y, w, k.a.name(), value(k.a, a), (a - k.a.min()) / Math.max(1e-9, k.a.max() - k.a.min()));
        y = slider(g, mx, my, 1, x, y, w, k.b.name(), value(k.b, b), (b - k.b.min()) / Math.max(1e-9, k.b.max() - k.b.min()));
        float rel = Mth.wrapDegrees(yaw - baseYaw);
        y = slider(g, mx, my, 2, x, y, w, "Bearing", bearing(yaw), (rel + 90) / 180.0);
        if (k == Engine.TREBUCHET) {
            UiStyle.text(g, font, String.format(Locale.ROOT, "Release angle %.0f° (a longer sling throws flatter)", k.pitch(a, b)), x, y, w, UiStyle.TEXT_FAINT);
            y += UiStyle.LINE + 2;
        }
        // Where it lands.
        UiStyle.well(g, x, y, w, 40);
        int wy = y + 4;
        if (s.contains("lx")) {
            Minecraft mc = Minecraft.getInstance();
            com.jrpetty.mcassistant.entity.siege.SiegeAim.Arc arc = mc.level != null && mc.level.getEntity(id) instanceof SiegeEngineEntity e
                ? com.jrpetty.mcassistant.entity.siege.SiegeAim.predict(mc.level, e, a, b, yaw, ammo()) : null;
            double range = arc != null && arc.landing() != null ? arc.range() : s.getDouble("range");
            int tks = arc != null && arc.landing() != null ? arc.ticks() : s.getInt("ticks");
            UiStyle.text(g, font, String.format(Locale.ROOT, "Lands %.0f blocks off · %.1f s in the air", range, tks / 20.0), x + 4, wy, w - 8, UiStyle.TEXT);
            if (arc != null && arc.landing() != null) {
                UiStyle.text(g, font, String.format(Locale.ROOT, "at %d, %d, %d · rises %.0f", (int) Math.floor(arc.landing().x),
                    (int) Math.floor(arc.landing().y), (int) Math.floor(arc.landing().z), arc.apex()), x + 4, wy + 10, w - 8, UiStyle.TEXT_FAINT);
            }
        } else {
            UiStyle.text(g, font, "No landing found within its flight", x + 4, wy, w - 8, UiStyle.WARNING);
        }
        String prot = protectedWhy();
        if (prot != null) UiStyle.text(g, font, "No block damage there: " + prot, x + 4, wy + 20, w - 8, UiStyle.DANGER);
        else if (s.contains("wall") && s.getInt("wall") == -2) {
            UiStyle.text(g, font, "Wall there: it will not wear (a town at peace, or too hard)", x + 4, wy + 20, w - 8, UiStyle.TEXT_FAINT);
        }
        else if (s.contains("wall")) {
            // [walls] The stretch of wall it lands on: how much it has taken, as a bar.
            int wear = s.getInt("wall");
            String line = wear >= 100 ? "Wall there: breached" : "Wall there: " + wear + "% worn";
            UiStyle.text(g, font, line, x + 4, wy + 20, w - 70, wear >= 70 ? UiStyle.DANGER : wear >= 40 ? UiStyle.WARNING : UiStyle.SUCCESS);
            int bx = x + w - 64, by = wy + 21, bw = 58;
            g.fill(bx, by, bx + bw, by + 6, UiStyle.WELL_SHADOW);
            int left = (int) Math.round(bw * (1.0 - Math.min(100, wear) / 100.0));
            g.fill(bx, by, bx + left, by + 6, wear >= 70 ? UiStyle.DANGER_FILL : wear >= 40 ? UiStyle.WARNING_FILL : UiStyle.SUCCESS_FILL);
        }
        else UiStyle.text(g, font, String.format(Locale.ROOT, "May strike there · reach %.0f-%.0f blocks", s.getDouble("reachLo"), s.getDouble("reachHi")),
            x + 4, wy + 20, w - 8, UiStyle.SUCCESS);
        y += 44;
        // The shot.
        int[] pile = s.getIntArray("pile");
        int cx = x;
        for (Ammo am : Ammo.values()) {
            if (!k.takes(am)) continue;
            int n = am.ordinal() < pile.length ? pile[am.ordinal()] : 0;
            String label = cap(am.word) + " " + n;
            int cw = font.width(label) + 10;
            boolean sel = s.getInt("next") == am.ordinal();
            boolean hov = mx >= cx && mx < cx + cw && my >= y && my < y + 14;
            UiStyle.tile(g, cx, y, cw, 14, UiStyle.State.of(true, sel, hov));
            g.drawString(font, label, cx + 5, y + 3, sel ? UiStyle.ACCENT : UiStyle.TEXT, false);
            hits.add(new Hit(cx, y, cw, 14, "next:" + am.ordinal(), null, "Load " + am.word + "s next (" + n + " on its pile)"));
            cx += cw + 4;
        }
        String pack = "in your pack: " + s.getInt("mine") + (k == Engine.CANNON ? " · powder " + s.getInt("powder") : "");
        UiStyle.text(g, font, pack, cx + 2, y + 3, x + w - cx - 2, UiStyle.TEXT_FAINT);
        y += 18;
        // [loading] Its drill: each step, the one it is at lit, how far through it, what comes next, and what a hand needs.
        SiegeLoading.Step[] drill = SiegeLoading.cycle(k);
        SiegeLoading.Step now = SiegeLoading.Step.of(s.getInt("step"));
        SiegeEngineEntity.State st = SiegeEngineEntity.State.values()[Mth.clamp(s.getInt("state"), 0, SiegeEngineEntity.State.values().length - 1)];
        boolean done = st == SiegeEngineEntity.State.READY || st == SiegeEngineEntity.State.FIRING;
        int at = done ? drill.length : 0;
        for (int i = 0; i < drill.length; i++) if (drill[i] == now) at = i;
        int chipX = x;
        for (int i = 0; i < drill.length; i++) {
            String word = (i + 1) + " " + shortWord(drill[i]);
            int cw = font.width(word) + 6;
            if (chipX + cw > x + w) {
                y += 13;                                                       // a second row for a long drill (the cannon's eight)
                chipX = x;
            }
            int fill = i < at ? UiStyle.SUCCESS_FILL : i == at && st == SiegeEngineEntity.State.WINDING ? UiStyle.INFO_FILL : UiStyle.WELL;
            g.fill(chipX, y, chipX + cw, y + 11, fill);
            g.drawString(font, word, chipX + 3, y + 2, i <= at && fill != UiStyle.WELL ? UiStyle.TEXT_ON_DARK : UiStyle.TEXT_MUTED, false);
            hits.add(new Hit(chipX, y, cw, 11, "none", null, drill[i].label + " (" + drill[i].needWords(k) + ")"));
            chipX += cw + 2;
        }
        y += 14;
        float prog = done ? 1.0F : now == null ? 0.0F : s.getFloat("prog");
        UiStyle.bar(g, x, y, w, 7, prog, done ? UiStyle.SUCCESS_FILL : UiStyle.INFO_FILL);
        y += 10;
        String line;
        if (done) {
            String loaded = s.getInt("loaded") >= 0 ? Ammo.of(s.getInt("loaded")).word : "nothing";
            line = (st == SiegeEngineEntity.State.FIRING ? "Firing" : "Loaded (" + loaded + (k == Engine.CANNON ? ", " + s.getInt("charged") + " measures" : "")
                + "): ready to fire") + " · " + s.getInt("shots") + " shots fired";
        } else if (now != null) {
            SiegeLoading.Step after = SiegeLoading.after(k, now);
            line = "Now: " + now.label + " " + Math.round(prog * 100) + "%" + (after != null ? " · next: " + after.label.toLowerCase(Locale.ROOT) : " · then fire");
        } else {
            line = "Not loaded · first: " + (drill.length > 0 ? drill[0].label.toLowerCase(Locale.ROOT) : "-");
        }
        UiStyle.text(g, font, line, x, y, w, UiStyle.TEXT_MUTED);
        y += 13;
        // Do the step (by hand: the winch lent a hand, any other with what your pack has, else its own store), and Fire.
        int bw = (w - 4) / 2;
        String doWhy = s.contains("noWind") && now == null && !done && st != SiegeEngineEntity.State.IDLE ? s.getString("noWind") : done ? "it is loaded" : null;
        String doTip = now != null ? now.label + ": " + (now.crank ? "lend a hand at it (stay close)" : s.getString("needs") + ", from your pack or its own store")
            : "Begin its drill: " + (drill.length > 0 ? drill[0].label.toLowerCase(Locale.ROOT) : "");
        y = buttons(g, mx, my, x, y, bw, new String[]{ now != null ? shortWord(now) + (now.crank ? " (lend a hand)" : " (by hand)") : "Load it", "Fire!" },
            new String[]{ "wind", "fire" }, new String[]{ doWhy, s.contains("noFire") ? s.getString("noFire") : null },
            new String[]{ doTip, k == Engine.CANNON ? "Put the linstock to the touch-hole" : "Pull the pin" });
        // Watch, and the crew's orders.
        boolean watching = s.getBoolean("watching");
        int hw = (w - 4) / 2;
        UiStyle.button(g, font, (watching ? "[x] " : "[ ] ") + "Watch the shot", x, y, hw, UiStyle.ROW, UiStyle.State.of(true, watching, in(mx, my, x, y, hw, UiStyle.ROW)));
        hits.add(new Hit(x, y, hw, UiStyle.ROW, "watch", null, "The camera follows your shots in flight, then comes back"));
        boolean atWill = s.getInt("order") == SiegeEngineEntity.Order.AT_WILL.ordinal();
        String why = crew == 0 ? "no folk crew to give orders to" : null;
        UiStyle.button(g, font, atWill ? "Hold fire" : "Fire at will", x + hw + 4, y, hw, UiStyle.ROW,
            UiStyle.State.of(why == null, atWill, in(mx, my, x + hw + 4, y, hw, UiStyle.ROW)));
        hits.add(new Hit(x + hw + 4, y, hw, UiStyle.ROW, atWill ? "hold" : "atwill", why,
            atWill ? "The crew holds, wound, till told" : "The crew winds, loads and fires on the landing point by itself"));
        y += UiStyle.ROW + 4;
        if (!tipSeen) {
            UiStyle.text(g, font, "Tip: drag the sliders and watch the arc move in the world.", x, y, w, UiStyle.INFO);
        }
        renderStatus(g, x, w);
        tooltips(g, mx, my);
    }

    private void renderRam(GuiGraphics g, int mx, int my, int x, int y, int w) {
        UiStyle.well(g, x, y, w, 40);
        boolean has = s.contains("gate");
        UiStyle.text(g, font, has ? (s.getBoolean("gateDown") ? "The gate is down." : "Set on a gate: its crew pushes it there and swings.")
            : "Not set on a gate yet.", x + 4, y + 4, w - 8, UiStyle.TEXT);
        UiStyle.text(g, font, "Defenders can burn or break it: keep it covered.", x + 4, y + 16, w - 8, UiStyle.TEXT_FAINT);
        y += 46;
        int hw = (w - 4) / 2;
        y = buttons(g, mx, my, x, y, hw, new String[]{ "Set on the gate ahead", "Lend a hand" }, new String[]{ "ram", "wind" },
            new String[]{ null, null }, new String[]{ "The nearest door or gate ahead of it, within sixteen blocks", "Push it and swing it (stay close)" });
    }

    private void renderStatus(GuiGraphics g, int x, int w) {
        int y = py + ph - 30;
        UiStyle.well(g, x, y, w, 24, UiStyle.PAGE);
        String st = s.getString("status");
        List<net.minecraft.util.FormattedCharSequence> lines = font.split(Component.literal(st.isEmpty() ? "Ready." : st), w - 8);
        for (int i = 0; i < Math.min(2, lines.size()); i++) g.drawString(font, lines.get(i), x + 4, y + 3 + i * 10, UiStyle.TEXT_MUTED, false);
        // [tow] How it is moved, under a one-line status.
        if (lines.size() < 2) UiStyle.text(g, font, "Tie a lead to pull it; hitch horses to haul faster.", x + 4, y + 13, w - 8, UiStyle.TEXT_FAINT);
    }

    private void tooltips(GuiGraphics g, int mx, int my) {
        for (Hit h : hits) {
            if (!h.in(mx, my)) continue;
            String tip = h.why() != null ? "Can't: " + h.why() : h.tip();
            if (tip != null) UiStyle.tooltip(g, font, tip, mx, my, 200);
            return;
        }
    }

    private int slider(GuiGraphics g, int mx, int my, int idx, int x, int y, int w, String label, String value, double frac) {
        UiStyle.text(g, font, label, x, y, w / 2, UiStyle.TEXT);
        g.drawString(font, value, x + w - font.width(value), y, UiStyle.ACCENT, false);
        y += UiStyle.LINE + 1;
        int bw = 16, tx = x + bw + 2, tw = w - 2 * bw - 4;
        UiStyle.button(g, font, "-", x, y, bw, 12, UiStyle.State.of(true, false, in(mx, my, x, y, bw, 12)));
        UiStyle.button(g, font, "+", x + w - bw, y, bw, 12, UiStyle.State.of(true, false, in(mx, my, x + w - bw, y, bw, 12)));
        hits.add(new Hit(x, y, bw, 12, "dec:" + idx, null, "A step less (shift: five)"));
        hits.add(new Hit(x + w - bw, y, bw, 12, "inc:" + idx, null, "A step more (shift: five)"));
        UiStyle.well(g, tx, y + 4, tw, 4);
        int kx = tx + (int) Math.round(Mth.clamp(frac, 0, 1) * (tw - 6));
        UiStyle.tile(g, kx, y, 6, 12, UiStyle.State.of(true, dragging == idx, in(mx, my, kx, y, 6, 12)));
        hits.add(new Hit(tx, y, tw, 12, "drag:" + idx, null, null));
        return y + 16;
    }

    private int buttons(GuiGraphics g, int mx, int my, int x, int y, int bw, String[] labels, String[] acts, String[] whys, String[] tips) {
        for (int i = 0; i < labels.length; i++) {
            int bx = x + i * (bw + 4);
            boolean on = whys[i] == null;
            UiStyle.button(g, font, labels[i], bx, y, bw, UiStyle.ROW, UiStyle.State.of(on, acts[i].equals("fire") && on, in(mx, my, bx, y, bw, UiStyle.ROW)));
            hits.add(new Hit(bx, y, bw, UiStyle.ROW, acts[i], whys[i], tips[i]));
        }
        return y + UiStyle.ROW + 4;
    }

    private static boolean in(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    /** [loading] A step in a word or two, for its chip. */
    static String shortWord(SiegeLoading.Step st) {
        return switch (st) {
            case SWAB -> "Swab";
            case CHARGE -> "Charge";
            case WAD -> "Wad";
            case BALL -> "Ball";
            case RAM_HOME -> "Ram";
            case RUN_OUT -> "Run out";
            case PRIME -> "Prime";
            case LAY -> "Lay";
            case WIND_ARM -> "Wind";
            case HOOK -> "Hook";
            case LOAD_SLING -> "Stone";
            case LAY_SLING -> "Sling";
            case TWIST -> "Twist";
            case LATCH -> "Latch";
            case LOAD_CUP -> "Cup";
            case SPAN -> "Span";
            case NOCK -> "Bolt";
        };
    }

    private String stateWords() {
        SiegeEngineEntity.State st = SiegeEngineEntity.State.values()[Mth.clamp(s.getInt("state"), 0, SiegeEngineEntity.State.values().length - 1)];
        return switch (st) {
            case BUILDING -> "Building " + (int) (s.getFloat("build") * 100) + "%";
            case IDLE -> kind().throwsShot() ? "Slack" : "Standing";
            case WINDING -> {
                SiegeLoading.Step now = SiegeLoading.Step.of(s.getInt("step"));
                yield now == null ? "Loading" : shortWord(now) + " " + (int) (s.getFloat("prog") * 100) + "%";
            }
            case READY -> kind().throwsShot() ? (s.getInt("loaded") >= 0 ? "Ready" : "Wound") : "Battering";
            case FIRING -> "Firing";
            case BROKEN -> "Broken";
            case PACKING -> "Packing up " + (int) ((1 - s.getFloat("build")) * 100) + "%";
        };
    }

    private int stateFill() {
        return switch (SiegeEngineEntity.State.values()[Mth.clamp(s.getInt("state"), 0, SiegeEngineEntity.State.values().length - 1)]) {
            case READY -> UiStyle.SUCCESS_FILL;
            case FIRING -> UiStyle.DANGER_FILL;
            case WINDING, BUILDING, PACKING -> UiStyle.INFO_FILL;
            default -> UiStyle.WARNING_FILL;
        };
    }

    static String value(SiegeSpec.Control c, double v) {
        if (c.step() >= 1) return String.format(Locale.ROOT, "%.0f %s", v, c.unit());
        if (c.unit().equals("°")) return String.format(Locale.ROOT, "%.1f°", v);
        return String.format(Locale.ROOT, "%.2f %s", v, c.unit());
    }

    static String bearing(float yaw) {
        double compass = Mth.positiveModulo(yaw + 180.0, 360.0);
        String[] names = { "N", "NE", "E", "SE", "S", "SW", "W", "NW" };
        return String.format(Locale.ROOT, "%.0f° %s", compass, names[(int) Math.round(compass / 45.0) % 8]);
    }

    static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (Hit h : hits) {
            if (!h.in(mx, my)) continue;
            if (h.why() != null) {
                UiStyle.click();
                return true;
            }
            act(h, mx);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging >= 0) {
            for (Hit h : hits) if (h.act().equals("drag:" + dragging)) setFrac(dragging, (mx - h.x()) / Math.max(1, h.w()));
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = -1;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        for (Hit h : hits) {
            if (h.in(mx, my) && h.act().startsWith("drag:")) {
                step(Integer.parseInt(h.act().substring(5)), sy > 0 ? 1 : -1);
                return true;
            }
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    private void act(Hit h, double mx) {
        String act = h.act();
        UiStyle.click();
        tipSeen = true;
        if (act.startsWith("drag:")) {
            dragging = Integer.parseInt(act.substring(5));
            setFrac(dragging, (mx - h.x()) / Math.max(1, h.w()));
            return;
        }
        if (act.startsWith("dec:") || act.startsWith("inc:")) {
            step(Integer.parseInt(act.substring(4)), (act.startsWith("inc:") ? 1 : -1) * (hasShiftDown() ? 5 : 1));
            return;
        }
        if (act.startsWith("next:")) {
            int am = Integer.parseInt(act.substring(5));
            send("next", t -> t.putInt("ammo", am));
            return;
        }
        switch (act) {
            case "wind" -> send("wind", t -> { });
            case "load" -> send("load", t -> { });
            case "fire" -> send("fire", t -> { });
            case "watch" -> send("watch", t -> t.putBoolean("on", !s.getBoolean("watching")));
            case "atwill" -> {
                Minecraft mc = Minecraft.getInstance();
                send("order", t -> {
                    t.putInt("order", SiegeEngineEntity.Order.AT_WILL.ordinal());
                    if (mc.level != null && mc.level.getEntity(id) instanceof SiegeEngineEntity e) {
                        var arc = com.jrpetty.mcassistant.entity.siege.SiegeAim.predict(mc.level, e, a, b, yaw, ammo());
                        if (arc.landing() != null) {
                            t.putDouble("tx", arc.landing().x);
                            t.putDouble("ty", arc.landing().y);
                            t.putDouble("tz", arc.landing().z);
                        }
                    }
                });
            }
            case "hold" -> send("order", t -> t.putInt("order", SiegeEngineEntity.Order.HOLD.ordinal()));
            case "ram" -> send("ram", t -> { });
            default -> { }
        }
    }

    private void step(int idx, int n) {
        Engine k = kind();
        if (idx == 0) a = k.a.snap(a + n * k.a.step());
        else if (idx == 1) b = k.b.snap(b + n * k.b.step());
        else yaw = baseYaw + Mth.clamp(Mth.wrapDegrees(yaw - baseYaw) + n * 0.5F, -90, 90);
        changed();
    }

    private void setFrac(int idx, double f) {
        Engine k = kind();
        f = Mth.clamp(f, 0, 1);
        if (idx == 0) a = k.a.snap(k.a.min() + f * (k.a.max() - k.a.min()));
        else if (idx == 1) b = k.b.snap(k.b.min() + f * (k.b.max() - k.b.min()));
        else yaw = baseYaw + (float) (f * 180 - 90);
        changed();
    }

    private void changed() {
        dirty = true;
        touched = ticks;
    }
}
