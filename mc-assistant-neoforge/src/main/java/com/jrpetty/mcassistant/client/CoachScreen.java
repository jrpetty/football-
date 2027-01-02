package com.jrpetty.mcassistant.client;

import com.jrpetty.mcassistant.net.PressActionPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * [wpd] The coach stop's page (right-click a coach stop): the line's timetable as a station's board has it (out from
 * here at eight, in there by the road's hours; back from there at five), its fare, whether it is running and why not,
 * its last run, its driver and its commuters; a ticket to buy and a seat to take. Below, the town's own fares on its
 * railway and ferry, which its leader may set here. The server answers each button with the page again.
 */
public class CoachScreen extends Screen {

    private static final int BOARD = 0xFF1E2A22, BOARD_INK = 0xFFE8E2C8, BOARD_DIM = 0xFFA9A386, BOARD_GOLD = 0xFFE0B54A;

    private CompoundTag page;
    private int left, top, w, h;

    public CoachScreen(CompoundTag page) {
        super(Component.literal("Coach stop"));
        this.page = page;
    }

    public void update(CompoundTag page) {
        this.page = page;
        rebuildWidgets();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static CompoundTag act(String what) {
        CompoundTag a = new CompoundTag();
        a.putString("act", what);
        return a;
    }

    private void send(CompoundTag a) {
        PacketDistributor.sendToServer(new PressActionPayload(a));
    }

    @Override
    protected void init() {
        w = Math.min(380, width - 12);
        h = Math.min(250, height - 10);
        left = (width - w) / 2;
        top = (height - h) / 2;
        int x = left + 8, bottom = top + h - 22;
        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose()).bounds(left + w - 58, top + 6, 50, 14).build(UiButton::new));
        CompoundTag line = page.getCompound("line");
        if (!line.isEmpty()) {
            addRenderableWidget(Button.builder(Component.literal("Buy a ticket (" + line.getInt("fare") + "c)"), b -> send(act("ticket"))).bounds(x, bottom, 110, 16).build(UiButton::new));
            Button board = UiButton.primary(Button.builder(Component.literal("Take a seat"), b -> send(act("board"))).bounds(x + 114, bottom, 90, 16));
            board.active = page.getInt("tickets") > 0 && line.getString("state").startsWith("running");
            addRenderableWidget(board);
        }
        if (page.getBoolean("leader")) {
            CompoundTag f = page.getCompound("fares");
            int fy = top + h - 44;
            addRenderableWidget(Button.builder(Component.literal("Rail -"), b -> fare("rail", f.getInt("rail") - 1)).bounds(left + w - 140, fy, 32, 14).build(UiButton::new));
            addRenderableWidget(Button.builder(Component.literal("Rail +"), b -> fare("rail", f.getInt("rail") + 1)).bounds(left + w - 106, fy, 32, 14).build(UiButton::new));
            addRenderableWidget(Button.builder(Component.literal("Ferry -"), b -> fare("ferry", f.getInt("ferry") - 1)).bounds(left + w - 72, fy, 32, 14).build(UiButton::new));
            addRenderableWidget(Button.builder(Component.literal("Ferry +"), b -> fare("ferry", f.getInt("ferry") + 1)).bounds(left + w - 38, fy, 32, 14).build(UiButton::new));
        }
    }

    private void fare(String which, int coins) {
        CompoundTag a = act("fare");
        a.putString("which", which);
        a.putInt("coins", coins);
        send(a);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g, mx, my, pt);
        UiStyle.shadow(g, left, top, w, h);
        UiStyle.panel(g, left, top, w, h);
        UiStyle.headerBand(g, left, top, w, 22);
        int x = left + 8, inner = w - 16;
        CompoundTag line = page.getCompound("line");
        UiStyle.title(g, font, UiStyle.clip(font, line.isEmpty() ? "Coach stop, " + page.getString("town") : line.getString("name"), inner - 60), x, top + 7);
        int y = top + 28;
        if (line.isEmpty()) {
            y = text(g, page.getString("none"), x, y, inner, UiStyle.TEXT_MUTED);
        } else {
            boolean out = page.getBoolean("outbound");
            String here = out ? page.getString("town") : line.getString("to"), there = out ? line.getString("to") : page.getString("town");
            int hours = Math.max(1, line.getInt("road") / 400);
            // The board: a station's departures, chalk on green.
            int bh = 58;
            g.fill(x, y, x + inner, y + bh, BOARD);
            g.fill(x, y, x + inner, y + 1, BOARD_GOLD);
            g.fill(x, y + bh - 1, x + inner, y + bh, BOARD_GOLD);
            g.drawString(font, "DEPARTURES", x + 6, y + 4, BOARD_GOLD, false);
            g.drawString(font, "FARE " + line.getInt("fare") + "c", x + inner - 6 - font.width("FARE " + line.getInt("fare") + "c"), y + 4, BOARD_GOLD, false);
            int outAt = out ? line.getInt("out") : line.getInt("back");
            int backAt = out ? line.getInt("back") : line.getInt("out");
            row(g, x + 6, y + 18, inner - 12, clock(outAt), "to " + there, "arr. " + clock(outAt + hours));
            row(g, x + 6, y + 30, inner - 12, clock(backAt + (out ? 0 : 0)), "from " + there + " (return)", "arr. " + clock(backAt + hours));
            g.drawString(font, UiStyle.clip(font, line.getString("state"), inner - 12), x + 6, y + 44, line.getString("state").startsWith("running") ? BOARD_DIM : 0xFFE07A5F, false);
            y += bh + 6;
            y = text(g, "From " + here + " to " + there + ": " + line.getInt("road") + " blocks of road, about " + hours + (hours == 1 ? " hour" : " hours")
                + " on the bench. Driven by " + (line.getString("driver").isEmpty() ? "nobody yet" : line.getString("driver")) + ".", x, y, inner, UiStyle.TEXT_MUTED);
            y = text(g, line.getInt("runs") + " runs, " + line.getInt("riders") + " fares; " + line.getLong("week") + " seats this week."
                + (line.getString("last").isEmpty() ? "" : " Last: " + line.getString("last") + "."), x, y + 2, inner, UiStyle.TEXT_FAINT);
            List<Tag> cs = line.getList("commuters", Tag.TAG_STRING);
            if (!cs.isEmpty()) {
                StringBuilder sb = new StringBuilder("Commuters: ");
                for (int i = 0; i < cs.size(); i++) sb.append(i > 0 ? "; " : "").append(cs.get(i).getAsString());
                y = text(g, sb.toString(), x, y + 2, inner, UiStyle.TEXT_FAINT);
            }
            text(g, page.getInt("tickets") > 0 ? "You hold " + page.getInt("tickets") + (page.getInt("tickets") == 1 ? " ticket" : " tickets") + " for this line."
                : "You hold no ticket for this line.", x, y + 2, inner, UiStyle.INFO);
        }
        CompoundTag f = page.getCompound("fares");
        int fy = top + h - 44;
        UiStyle.heading(g, font, "The town's fares", x, fy - 12, inner);
        g.drawString(font, "Railway " + (f.getInt("rail") == 0 ? "free (the town pays)" : f.getInt("rail") + "c") + " · ferry " + f.getInt("ferry") + "c"
            + (f.getBoolean("byLeader") ? " · set by the leader" : " · set by the council"), x, fy + 3, UiStyle.TEXT_MUTED, false);
        if (page.contains("said")) {
            String s = page.getString("said");
            boolean bad = s.startsWith("!");
            text(g, bad ? s.substring(1) : s, x, fy - 26, inner, bad ? UiStyle.DANGER : UiStyle.SUCCESS);
        }
        for (net.minecraft.client.gui.components.Renderable r : renderables) r.render(g, mx, my, pt);
    }

    private void row(GuiGraphics g, int x, int y, int w, String when, String where, String arrives) {
        g.drawString(font, when, x, y, BOARD_INK, false);
        g.drawString(font, UiStyle.clip(font, where, w - 110), x + 40, y, BOARD_INK, false);
        g.drawString(font, arrives, x + w - font.width(arrives), y, BOARD_DIM, false);
    }

    private static String clock(int hour) {
        return String.format(java.util.Locale.ROOT, "%02d:00", ((hour % 24) + 24) % 24);
    }

    private int text(GuiGraphics g, String s, int x, int y, int w, int colour) {
        for (FormattedCharSequence l : font.split(Component.literal(s), w)) {
            g.drawString(font, l, x, y, colour, false);
            y += 10;
        }
        return y;
    }
}
