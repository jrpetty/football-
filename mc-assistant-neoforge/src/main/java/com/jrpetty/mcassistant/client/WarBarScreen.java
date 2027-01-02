package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.net.BattleAskPayload;
import com.jrpetty.mcassistant.village.BattleModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * [warcommand] The war bar, opened to click on (the War bar key, B): the war HUD stays where it is at the top, and under it
 * a compact strip of quick options over the game, which goes on underneath (nothing pauses).
 *
 * <p>First the readout: our strength against theirs as one split bar, the war chest's days left at this burn, the war's
 * score, the wall's breaches in a siege, the battle's clock, and what the army is under (its formation, its order, quarter or
 * none); a ceasefire or an ultimatum with its timer. An offer waiting on our answer (they yield, they name terms, they ask a
 * ceasefire) stands over the rest in gold with Accept and Refuse and its seconds left. Then the options in three rows: the
 * army (sound the retreat, rally, the home guard sent up, the allies called), conduct and shape (quarter, no prisoners, the
 * formation stepped left and right, its name between), and talking (a truce for the dead, a ceasefire, sue for peace, demand
 * their surrender, surrender the battle, surrender the war). A shut option is greyed and says why on hover; the two
 * surrenders want a second click to confirm. The answer comes back over the hotbar. Esc or the key closes it.
 */
public final class WarBarScreen extends Screen {

    private final List<int[]> boxes = new ArrayList<>();
    private final List<Runnable> acts = new ArrayList<>();
    @Nullable private String tip;
    @Nullable private String confirm;
    private long confirmAt;

    public WarBarScreen() {
        super(Component.literal("War bar"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
    }

    static void send(String action, String arg) {
        PacketDistributor.sendToServer(new BattleAskPayload("bar", action, arg, 0, 0, false));
    }

    @Override
    public void tick() {
        if (!WarHud.showing()) onClose();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        boxes.clear();
        acts.clear();
        tip = null;
        long now = System.currentTimeMillis();
        WarHud.draw(g, font, width, height, now);
        CompoundTag d = WarHud.data(), bar = d.getCompound("bar");
        int[] p = WarHudLayout.panel(width, height, WarHud.slim());
        int x = p[0], w = p[2], y = p[1] + p[3] + 3;
        if (confirm != null && now - confirmAt > 4000) confirm = null;
        int rowH = 16, h = 8 + 14 + (bar.contains("offer") ? 30 : 0) + 3 * (rowH + 4) + 22;
        g.pose().pushPose();
        g.pose().translate(0, 0, 320);
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, WarHud.BED_EDGE);
        g.fill(x, y, x + w, y + h, 0xE0101418);
        int cy = y + 4;
        if (!bar.contains("enemy")) {
            g.drawString(font, UiStyle.clip(font, bar.contains("town") ? bar.getString("town") + " is at war with nobody here." : "You lead no town at war.", w - 8), x + 4, cy, WarHud.FAINT, false);
            g.pose().popPose();
            super.render(g, mx, my, pt);
            return;
        }
        // The readout: strength, chest, score, breaches, the clock.
        int ours = bar.getInt("ours"), theirs = bar.getInt("theirs");
        int sbw = Math.min(140, w / 3);
        float frac = ours + theirs <= 0 ? 0.5F : ours / (float) (ours + theirs);
        g.fill(x + 4, cy + 2, x + 4 + sbw, cy + 9, 0xFF2A2F36);
        g.fill(x + 5, cy + 3, x + 5 + Math.round((sbw - 2) * frac), cy + 8, WarHud.GREEN);
        g.fill(x + 5 + Math.round((sbw - 2) * frac), cy + 3, x + 3 + sbw, cy + 8, WarHud.RED);
        String sv = ours + " : " + theirs;
        g.drawString(font, sv, x + 4 + (sbw - font.width(sv)) / 2, cy + 1, WarHud.INK, true);
        if (in(mx, my, x + 4, cy, sbw, 10)) tip = "Our strength against " + bar.getString("enemy") + "'s (what each has in the field, or could put there).";
        List<String[]> chips = new ArrayList<>();
        int days = bar.getInt("chestDays");
        chips.add(new String[]{ days < 0 ? "Chest: no burn" : "Chest " + days + "d", days >= 0 && days < 3 ? "r" : "", "Days of pay left in the war chest and treasury at this burn." });
        int score = bar.getInt("score");
        chips.add(new String[]{ "Score " + (score > 0 ? "+" : "") + score, score < 0 ? "r" : score > 0 ? "g" : "", "The war's score: battles and sieges won, less lost." });
        if (bar.contains("breaches")) chips.add(new String[]{ "Breaches " + bar.getInt("breaches") + (bar.getInt("breachPercent") > 0 ? " (" + bar.getInt("breachPercent") + "%)" : ""), "",
            "The wall's breaches in the siege." });
        if (d.getLong("elapsed") > 0) chips.add(new String[]{ WarHud.clock(d.getLong("elapsed")), "", "How long the fight has gone on." });
        if (bar.getInt("cease") > 0) chips.add(new String[]{ (bar.getBoolean("truce") ? "Truce " : "Ceasefire ") + bar.getInt("cease") + "s", "g", "No blow lands until it runs out." });
        if (bar.contains("ultimatum")) chips.add(new String[]{ (bar.getBoolean("ultimatumOurs") ? "Our ultimatum " : "Their ultimatum ") + bar.getInt("ultimatum") + "s", "r",
            "When it runs out they yield, or refuse." });
        int cx = x + 10 + sbw;
        for (String[] c : chips) {
            int cw = font.width(c[0]) + 8;
            if (cx + cw > x + w - 4) break;
            int bed = c[1].equals("r") ? 0xFF5A2018 : c[1].equals("g") ? 0xFF1F4A1A : 0xFF2A2F36;
            g.fill(cx, cy, cx + cw, cy + 11, bed);
            g.drawString(font, c[0], cx + 4, cy + 2, WarHud.INK, false);
            if (in(mx, my, cx, cy, cw, 11)) tip = c[2];
            cx += cw + 3;
        }
        cy += 14;
        String under = (bar.getString("formationWords").isEmpty() ? "" : "In " + bar.getString("formationWords")) + (bar.getString("order").isEmpty() ? "" : " · " + bar.getString("order"))
            + " · " + switch (bar.getString("quarter")) { case "NONE" -> "no prisoners"; case "QUARTER" -> "quarter given"; default -> "quarter as the Captain sees fit"; };
        g.drawString(font, UiStyle.clip(font, under.startsWith(" · ") ? under.substring(3) : under, w - 8), x + 4, cy, WarHud.FAINT, false);
        cy += 12;
        // An offer waiting on us.
        if (bar.contains("offer")) {
            CompoundTag o = bar.getCompound("offer");
            g.fill(x + 2, cy, x + w - 2, cy + 27, 0xE0503A10);
            g.fill(x + 2, cy, x + 4, cy + 27, WarHud.GOLD);
            List<net.minecraft.util.FormattedCharSequence> lines = font.split(Component.literal(o.getString("words")), w - 140);
            for (int k = 0; k < Math.min(2, lines.size()); k++) g.drawString(font, lines.get(k), x + 8, cy + 3 + k * 11, WarHud.GOLD, true);
            String left = o.getInt("left") + "s";
            g.drawString(font, left, x + w - 130 - font.width(left), cy + 9, WarHud.FAINT, false);
            button(g, "Accept", x + w - 124, cy + 6, 58, mx, my, "", "Take the offer as it stands.", () -> send("accept", ""));
            button(g, "Refuse", x + w - 62, cy + 6, 58, mx, my, "", "Turn it down: the war goes on.", () -> send("refuse", ""));
            cy += 30;
        }
        CompoundTag why = bar.getCompound("why");
        boolean leader = bar.getBoolean("leader");
        // The army.
        int bw = (w - 8 - 3 * 3) / 4;
        cy = row(g, "Army", cy, x, mx, my);
        button(g, "Sound the retreat", x + 4, cy, bw, mx, my, why.getString("retreat"), "In battle, an orderly retreat off the field; before a wall or on the march, the campaign given up and the army home.",
            () -> send("retreat", ""));
        button(g, bar.getInt("rallyIn") > 0 ? "Rally (" + bar.getInt("rallyIn") + "s)" : "Rally", x + 4 + (bw + 3), cy, bw, mx, my, why.getString("rally"),
            "The Captain and the horn: spirit back up, if he is on his feet. Once a minute or so.", () -> send("rally", ""));
        button(g, "Reinforcements", x + 4 + 2 * (bw + 3), cy, bw, mx, my, why.getString("reinforce"), "Send up the home guard (once a campaign), paid as the rest, as far as the town can field and pay.",
            () -> send("reinforce", ""));
        button(g, "Call allies", x + 4 + 3 * (bw + 3), cy, bw, mx, my, why.getString("allies"), "Envoys to every ally under a pact: they decide whether to come.", () -> send("allies", ""));
        cy += rowH + 4;
        // Conduct and shape.
        cy = row(g, "Conduct", cy, x, mx, my);
        String q = bar.getString("quarter");
        button(g, "Grant quarter", x + 4, cy, bw, mx, my, q.equals("QUARTER") ? "Quarter is given already." : why.getString("quarter"),
            "Every man who yields is taken, the townsfolk let be: the region thinks the better of us.", () -> send("quarter", ""));
        button(g, "No prisoners", x + 4 + (bw + 3), cy, bw, mx, my, q.equals("NONE") ? "No prisoners already." : why.getString("noprisoners"),
            "The yielded disarmed and sent off, nobody taken or ransomed. Infamy for it, and they fight on rather than yield.", () -> send("noprisoners", ""));
        String f = bar.getString("formation");
        BattleModel.Formation[] all = BattleModel.Formation.values();
        int fi = 0;
        for (int k = 0; k < all.length; k++) if (all[k].name().equals(f)) fi = k;
        String fwhy = why.getString("formation");
        int fx = x + 4 + 2 * (bw + 3), fw = 2 * bw + 3;
        final BattleModel.Formation prev = all[Math.floorMod(fi - 1, all.length)], next = all[Math.floorMod(fi + 1, all.length)];
        button(g, "<", fx, cy, 16, mx, my, fwhy, "Re-form in " + prev.words + ": " + prev.why + ".", () -> send("formation", prev.name()));
        button(g, ">", fx + fw - 16, cy, 16, mx, my, fwhy, "Re-form in " + next.words + ": " + next.why + ".", () -> send("formation", next.name()));
        String fname = f.isEmpty() ? "No army" : cap(all[fi].words);
        g.drawString(font, UiStyle.clip(font, fname, fw - 40), fx + (fw - Math.min(font.width(fname), fw - 40)) / 2, cy + 4, fwhy.isEmpty() ? WarHud.INK : WarHud.FAINT, false);
        if (in(mx, my, fx + 18, cy, fw - 36, rowH) && !f.isEmpty()) tip = cap(all[fi].words) + ": " + all[fi].how + ". Good for: " + all[fi].why + ". Beaten by: " + all[fi].beatenBy + ".";
        cy += rowH + 4;
        // Talking.
        cy = row(g, "Talks", cy, x, mx, my);
        int tw = (w - 8 - 5 * 3) / 6;
        String[][] talk = {
            { "Truce for dead", "truce", "A short truce to carry off the dead and wounded on both sides." },
            { "Ceasefire", "ceasefire", "The fighting stopped for a while; a side winning big will not have it." },
            { "Sue for peace", "peace", "The stronger side names the terms: ours if we are winning, theirs if not, nothing if about even." },
            { "Demand surrender", "ultimatum", "An ultimatum with a timer: when it runs out they yield on our terms, if beaten enough, or refuse." },
            { "Surrender battle", "surrender_battle", "The army lays down its arms on this field: they take captives; the war goes on." },
            { "Surrender war", "surrender_war", "Give up the war on their terms: reparations, land, tribute, prisoners. Our approval and name suffer." } };
        for (int k = 0; k < talk.length; k++) {
            String[] t = talk[k];
            boolean big = t[1].startsWith("surrender");
            boolean armed = t[1].equals(confirm);
            String label = armed ? "Confirm?" : t[0];
            button(g, label, x + 4 + k * (tw + 3), cy, tw, mx, my, why.getString(t[1]), t[2] + (big ? " (click twice)" : ""), () -> {
                if (big && !t[1].equals(confirm)) { confirm = t[1]; confirmAt = System.currentTimeMillis(); return; }
                confirm = null;
                send(t[1], "");
            }, big ? (armed ? 0xFFC2452F : 0xFF6E2A20) : 0);
        }
        cy += rowH + 4;
        String foot = leader ? "Answers come over the hotbar. [Esc] closes." : "Only " + bar.getString("town") + "'s leader can give these. [Esc] closes.";
        g.drawString(font, UiStyle.clip(font, foot, w - 8), x + 4, cy + 2, 0xFF7A828C, false);
        g.pose().popPose();
        super.render(g, mx, my, pt);
        if (tip != null) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 400);
            UiStyle.tooltip(g, font, tip, mx, my, 220);
            g.pose().popPose();
        }
    }

    int row(GuiGraphics g, String label, int y, int x, int mx, int my) {
        g.drawString(font, label.toUpperCase(java.util.Locale.ROOT), x + 4, y, 0xFF7A828C, false);
        return y + 9;
    }

    void button(GuiGraphics g, String label, int x, int y, int w, int mx, int my, String why, String what, Runnable act) {
        button(g, label, x, y, w, mx, my, why, what, act, 0);
    }

    void button(GuiGraphics g, String label, int x, int y, int w, int mx, int my, String why, String what, Runnable act, int tint) {
        boolean ok = why == null || why.isEmpty();
        boolean over = in(mx, my, x, y, w, 16);
        int bed = !ok ? 0xFF22262C : tint != 0 ? tint : over ? 0xFF3E4652 : 0xFF2E343C;
        g.fill(x, y, x + w, y + 16, ok && over ? WarHud.GOLD : 0xFF4A525C);
        g.fill(x + 1, y + 1, x + w - 1, y + 15, bed);
        String s = UiStyle.clip(font, label, w - 4);
        g.drawString(font, s, x + (w - font.width(s)) / 2, y + 4, ok ? WarHud.INK : 0xFF6E747C, false);
        if (over) tip = ok ? what : what + " Not now: " + why;
        if (ok) {
            boxes.add(new int[]{ x, y, w, 16 });
            acts.add(act);
        }
    }

    static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static boolean in(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            for (int i = boxes.size() - 1; i >= 0; i--) {
                int[] b = boxes.get(i);
                if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) {
                    UiStyle.click();
                    acts.get(i).run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (WarHud.BAR.matches(key, scan) || key == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(null);
    }
}
